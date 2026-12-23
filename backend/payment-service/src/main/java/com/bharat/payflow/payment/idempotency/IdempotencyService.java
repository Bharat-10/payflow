package com.bharat.payflow.payment.idempotency;

import com.bharat.payflow.payment.common.ApiException;
import com.bharat.payflow.payment.common.Hashing;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Idempotency-Key handling. The first request runs and its response is stored; retries get the
 * stored response (409 while the first is still running, 422 if the body differs).
 * A failed request releases the key so it can be retried.
 */
@Slf4j
@Service
public class IdempotencyService {

    public static final String HEADER = "Idempotency-Key";
    public static final String REPLAYED_HEADER = "Idempotent-Replayed";

    private final IdempotencyRepository repository;
    private final TransactionTemplate newTransaction;
    private final ObjectMapper objectMapper;

    public IdempotencyService(IdempotencyRepository repository, PlatformTransactionManager transactionManager,
                              ObjectMapper objectMapper) {
        this.repository = repository;
        this.objectMapper = objectMapper;
        this.newTransaction = new TransactionTemplate(transactionManager);
        this.newTransaction.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public String fingerprint(String methodAndPath, Object body) {
        String json = body == null ? "" : objectMapper.writeValueAsString(body);
        return Hashing.sha256Hex(methodAndPath + "\n" + json);
    }

    public ResponseEntity<?> execute(String merchantId, String key, String fingerprint, Supplier<ResponseEntity<?>> action) {
        if (key == null || key.isBlank()) {
            return action.get();
        }
        if (key.length() > 255) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "invalid_idempotency_key", "Idempotency-Key is too long");
        }

        IdempotencyRecord record = new IdempotencyRecord(merchantId, key, fingerprint);
        try {
            newTransaction.executeWithoutResult(status -> repository.saveAndFlush(record));
        } catch (DataIntegrityViolationException duplicate) {
            return replayOrReject(merchantId, key, fingerprint);
        }

        ResponseEntity<?> response;
        try {
            response = action.get();
        } catch (RuntimeException e) {
            deleteQuietly(record);
            throw e;
        }

        if (response.getStatusCode().is2xxSuccessful()) {
            String json = objectMapper.writeValueAsString(response.getBody());
            int code = response.getStatusCode().value();
            newTransaction.executeWithoutResult(status -> {
                record.complete(code, json);
                repository.save(record);
            });
        } else {
            deleteQuietly(record);
        }
        return response;
    }

    private ResponseEntity<?> replayOrReject(String merchantId, String key, String fingerprint) {
        Optional<IdempotencyRecord> existing = repository.findByMerchantIdAndIdempotencyKey(merchantId, key);
        if (existing.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "request_in_progress",
                    "A request with this Idempotency-Key is being retried. Try again.");
        }
        IdempotencyRecord record = existing.get();
        if (!record.getRequestFingerprint().equals(fingerprint)) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "idempotency_key_reused",
                    "This Idempotency-Key was already used with a different request body");
        }
        if (record.getStatus() == IdempotencyRecord.Status.IN_PROGRESS) {
            throw new ApiException(HttpStatus.CONFLICT, "request_in_progress",
                    "A request with this Idempotency-Key is still being processed");
        }
        return ResponseEntity.status(record.getResponseStatus())
                .contentType(MediaType.APPLICATION_JSON)
                .header(REPLAYED_HEADER, "true")
                .body(record.getResponseBody());
    }

    private void deleteQuietly(IdempotencyRecord record) {
        try {
            newTransaction.executeWithoutResult(status -> repository.deleteById(record.getId()));
        } catch (RuntimeException e) {
            log.warn("Could not delete idempotency record {}: {}", record.getId(), e.getMessage());
        }
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 60_000)
    public void expireOldKeys() {
        Instant cutoff = Instant.now().minus(Duration.ofHours(24));
        newTransaction.executeWithoutResult(status -> repository.deleteCreatedBefore(cutoff));
    }
}
