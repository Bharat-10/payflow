package com.bharat.payflow.payment.auth;

import com.bharat.payflow.payment.common.Hashing;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Optional;

/** Resolves an API key to a merchant id via merchant-service, cached in Redis under the key's hash. */
@Slf4j
@Component
public class ApiKeyVerifier {

    public record VerifyKeyRequest(String apiKey) {
    }

    public record VerifyKeyResponse(boolean valid, String merchantId) {
    }

    private static final String INVALID = "INVALID";
    private final StringRedisTemplate redis;
    private final RestClient merchantClient;

    public ApiKeyVerifier(StringRedisTemplate redis, @Value("${payflow.merchant.base-url}") String merchantBaseUrl) {
        this.redis = redis;
        this.merchantClient = RestClient.builder().baseUrl(merchantBaseUrl).build();
    }

    public Optional<String> verify(String rawKey) {
        if (rawKey == null || !rawKey.startsWith("sk_test_")) {
            return Optional.empty();
        }
        String cacheKey = "apikey:" + Hashing.sha256Hex(rawKey);
        String cached = readCache(cacheKey);
        if (cached != null) {
            return INVALID.equals(cached) ? Optional.empty() : Optional.of(cached);
        }
        VerifyKeyResponse response = merchantClient.post().uri("/internal/api-keys/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new VerifyKeyRequest(rawKey))
                .retrieve()
                .body(VerifyKeyResponse.class);
        if (response != null && response.valid()) {
            writeCache(cacheKey, response.merchantId(), Duration.ofMinutes(5));
            return Optional.of(response.merchantId());
        }
        writeCache(cacheKey, INVALID, Duration.ofSeconds(30)); // short negative cache
        return Optional.empty();
    }

    private String readCache(String key) {
        try {
            return redis.opsForValue().get(key);
        } catch (RuntimeException e) {
            log.warn("Redis unavailable for API key cache, asking merchant-service directly: {}", e.getMessage());
            return null;
        }
    }

    private void writeCache(String key, String value, Duration ttl) {
        try {
            redis.opsForValue().set(key, value, ttl);
        } catch (RuntimeException e) {
            log.warn("Could not cache API key lookup: {}", e.getMessage());
        }
    }
}
