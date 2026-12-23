package com.bharat.payflow.payment.idempotency;

import com.bharat.payflow.payment.common.ApiException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.PlatformTransactionManager;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class IdempotencyServiceTest {

    @Mock
    IdempotencyRepository repository;
    @Mock
    PlatformTransactionManager transactionManager;

    IdempotencyService service;
    final AtomicInteger actionRuns = new AtomicInteger();

    @BeforeEach
    void setUp() {
        service = new IdempotencyService(repository, transactionManager, JsonMapper.builder().build());
    }

    private ResponseEntity<?> charge() {
        actionRuns.incrementAndGet();
        return ResponseEntity.status(201).body(Map.of("id", "pay_1", "status", "AUTHORIZED"));
    }

    @Test
    void withoutKey_justRunsTheAction() {
        service.execute("mer_1", null, "fp", this::charge);
        assertThat(actionRuns).hasValue(1);
        verifyNoInteractions(repository);
    }

    @Test
    void firstRequest_runsAction_andStoresResponse() {
        ResponseEntity<?> response = service.execute("mer_1", "key-1", "fp", this::charge);

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        assertThat(actionRuns).hasValue(1);
        verify(repository).saveAndFlush(any(IdempotencyRecord.class));
        verify(repository).save(argThatCompleted());
    }

    @Test
    void retryWithSameKey_replaysStoredResponse_withoutChargingAgain() {
        IdempotencyRecord done = new IdempotencyRecord("mer_1", "key-1", "fp");
        done.complete(201, "{\"id\":\"pay_1\"}");
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));
        when(repository.findByMerchantIdAndIdempotencyKey("mer_1", "key-1")).thenReturn(Optional.of(done));

        ResponseEntity<?> response = service.execute("mer_1", "key-1", "fp", this::charge);

        assertThat(actionRuns).hasValue(0);
        assertThat(response.getStatusCode().value()).isEqualTo(201);
        assertThat(response.getBody()).isEqualTo("{\"id\":\"pay_1\"}");
        assertThat(response.getHeaders().getFirst(IdempotencyService.REPLAYED_HEADER)).isEqualTo("true");
    }

    @Test
    void sameKey_differentBody_isRejected() {
        IdempotencyRecord done = new IdempotencyRecord("mer_1", "key-1", "fp-original");
        done.complete(201, "{}");
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));
        when(repository.findByMerchantIdAndIdempotencyKey("mer_1", "key-1")).thenReturn(Optional.of(done));

        assertThatThrownBy(() -> service.execute("mer_1", "key-1", "fp-different", this::charge))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.UNPROCESSABLE_ENTITY);
        assertThat(actionRuns).hasValue(0);
    }

    @Test
    void sameKey_whileFirstStillRunning_returnsConflict() {
        IdempotencyRecord running = new IdempotencyRecord("mer_1", "key-1", "fp");
        when(repository.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("duplicate"));
        when(repository.findByMerchantIdAndIdempotencyKey("mer_1", "key-1")).thenReturn(Optional.of(running));

        assertThatThrownBy(() -> service.execute("mer_1", "key-1", "fp", this::charge))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).getStatus())
                .isEqualTo(HttpStatus.CONFLICT);
    }

    @Test
    void failedAction_releasesTheKey_soTheClientCanRetry() {
        assertThatThrownBy(() -> service.execute("mer_1", "key-1", "fp", () -> {
            throw new IllegalStateException("bank exploded");
        })).isInstanceOf(IllegalStateException.class);
        verify(repository).deleteById(any());
    }

    @Test
    void fingerprint_changesWithBody() {
        String a = service.fingerprint("POST /v1/payments", Map.of("amount", 100));
        String b = service.fingerprint("POST /v1/payments", Map.of("amount", 200));
        assertThat(a).isNotEqualTo(b).hasSize(64);
    }

    private static IdempotencyRecord argThatCompleted() {
        return org.mockito.ArgumentMatchers.argThat(r -> r.getStatus() == IdempotencyRecord.Status.COMPLETED
                && r.getResponseStatus() == 201);
    }
}
