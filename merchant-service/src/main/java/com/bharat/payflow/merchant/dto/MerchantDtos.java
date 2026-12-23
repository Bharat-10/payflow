package com.bharat.payflow.merchant.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

import java.time.Instant;

public final class MerchantDtos {

    private MerchantDtos() {
    }

    public record SignupRequest(@NotBlank String name, @NotBlank @Email String email) {
    }

    /** The API key is shown exactly once, at creation time. */
    public record SignupResponse(String merchantId, String name, String email, String apiKey, String note) {
    }

    public record MerchantResponse(String merchantId, String name, String email, String webhookUrl, Instant createdAt) {
    }

    public record NewApiKeyResponse(String keyId, String apiKey, String note) {
    }

    public record ApiKeySummary(String keyId, String prefix, boolean active, Instant createdAt) {
    }

    public record WebhookRequest(@NotBlank @Pattern(regexp = "^https?://.+", message = "must be an http(s) URL") String url) {
    }

    public record WebhookResponse(String url, String secret, String note) {
    }

    // ---- internal (service-to-service) ----

    public record VerifyKeyRequest(@NotBlank String apiKey) {
    }

    public record VerifyKeyResponse(boolean valid, String merchantId) {
    }

    public record WebhookConfig(String merchantId, String url, String secret) {
    }

    public record ErrorResponse(String error, String message) {
    }
}
