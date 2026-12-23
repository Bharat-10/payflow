package com.bharat.payflow.webhook.delivery;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Looks up a merchant's webhook URL + secret (from merchant-service) and verifies API keys. Cached for 60 s. */
@Component
public class MerchantDirectory {

    public record WebhookConfig(String merchantId, String url, String secret) {
    }

    public record VerifyKeyRequest(String apiKey) {
    }

    public record VerifyKeyResponse(boolean valid, String merchantId) {
    }

    private record Cached(Optional<WebhookConfig> config, Instant expiresAt) {
    }

    private static final Duration TTL = Duration.ofSeconds(60);
    private final RestClient client;
    private final Map<String, Cached> cache = new ConcurrentHashMap<>();

    public MerchantDirectory(@Value("${payflow.merchant.base-url}") String baseUrl) {
        this.client = RestClient.builder().baseUrl(baseUrl).build();
    }

    public Optional<WebhookConfig> webhookConfig(String merchantId) {
        Cached cached = cache.get(merchantId);
        if (cached != null && cached.expiresAt().isAfter(Instant.now())) {
            return cached.config();
        }
        Optional<WebhookConfig> config;
        try {
            config = Optional.ofNullable(client.get().uri("/internal/merchants/{id}/webhook", merchantId)
                    .retrieve().body(WebhookConfig.class));
        } catch (HttpClientErrorException.NotFound e) {
            config = Optional.empty();
        }
        cache.put(merchantId, new Cached(config, Instant.now().plus(TTL)));
        return config;
    }

    public Optional<String> verifyApiKey(String rawKey) {
        if (rawKey == null || rawKey.isBlank()) {
            return Optional.empty();
        }
        VerifyKeyResponse response = client.post().uri("/internal/api-keys/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .body(new VerifyKeyRequest(rawKey))
                .retrieve()
                .body(VerifyKeyResponse.class);
        return response != null && response.valid() ? Optional.of(response.merchantId()) : Optional.empty();
    }
}
