package com.bharat.payflow.merchant.service;

import com.bharat.payflow.merchant.dto.MerchantDtos.*;
import com.bharat.payflow.merchant.entity.ApiKey;
import com.bharat.payflow.merchant.entity.Merchant;
import com.bharat.payflow.merchant.repository.ApiKeyRepository;
import com.bharat.payflow.merchant.repository.MerchantRepository;
import com.bharat.payflow.merchant.web.ApiException;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

@Service
@RequiredArgsConstructor
public class MerchantService {

    private final MerchantRepository merchantRepository;
    private final ApiKeyRepository apiKeyRepository;

    @Transactional
    public SignupResponse signup(SignupRequest request) {
        String email = request.email().trim().toLowerCase();
        if (merchantRepository.existsByEmail(email)) {
            throw new ApiException(HttpStatus.CONFLICT, "email_taken", "A merchant with this email already exists");
        }
        Merchant merchant = new Merchant();
        merchant.setId(ApiKeyGenerator.newId("mer_"));
        merchant.setName(request.name().trim());
        merchant.setEmail(email);
        merchant.setCreatedAt(Instant.now());
        merchantRepository.save(merchant);

        String rawKey = createKey(merchant.getId()).apiKey();
        return new SignupResponse(merchant.getId(), merchant.getName(), merchant.getEmail(), rawKey,
                "Store this API key now. It is shown only once.");
    }

    public MerchantResponse get(String merchantId) {
        Merchant m = load(merchantId);
        return new MerchantResponse(m.getId(), m.getName(), m.getEmail(), m.getWebhookUrl(), m.getCreatedAt());
    }

    @Transactional
    public NewApiKeyResponse createKey(String merchantId) {
        String rawKey = ApiKeyGenerator.newApiKey();
        ApiKey key = new ApiKey();
        key.setId(ApiKeyGenerator.newId("key_"));
        key.setMerchantId(merchantId);
        key.setKeyHash(ApiKeyGenerator.sha256Hex(rawKey));
        key.setPrefix(ApiKeyGenerator.displayPrefix(rawKey));
        key.setActive(true);
        key.setCreatedAt(Instant.now());
        apiKeyRepository.save(key);
        return new NewApiKeyResponse(key.getId(), rawKey, "Store this API key now. It is shown only once.");
    }

    public List<ApiKeySummary> listKeys(String merchantId) {
        return apiKeyRepository.findByMerchantId(merchantId).stream()
                .map(k -> new ApiKeySummary(k.getId(), k.getPrefix(), k.isActive(), k.getCreatedAt()))
                .toList();
    }

    @Transactional
    public void revokeKey(String merchantId, String keyId) {
        ApiKey key = apiKeyRepository.findById(keyId)
                .filter(k -> k.getMerchantId().equals(merchantId))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "key_not_found", "No such API key"));
        key.setActive(false);
        // Note: payment-service caches verified keys in Redis for up to 5 minutes,
        // so a revoked key can keep working for at most that long.
    }

    @Transactional
    public WebhookResponse setWebhook(String merchantId, WebhookRequest request) {
        Merchant m = load(merchantId);
        m.setWebhookUrl(request.url());
        if (m.getWebhookSecret() == null) {
            m.setWebhookSecret(ApiKeyGenerator.newWebhookSecret());
        }
        return new WebhookResponse(m.getWebhookUrl(), m.getWebhookSecret(),
                "Verify every webhook: HMAC-SHA256(secret, timestamp + '.' + body) must equal the X-PayFlow-Signature header.");
    }

    /** Returns the merchant id for a valid, active key. Used by other services. */
    public Optional<String> verify(String rawKey) {
        if (rawKey == null || !rawKey.startsWith(ApiKeyGenerator.KEY_PREFIX)) {
            return Optional.empty();
        }
        return apiKeyRepository.findByKeyHash(ApiKeyGenerator.sha256Hex(rawKey))
                .filter(ApiKey::isActive)
                .map(ApiKey::getMerchantId);
    }

    public WebhookConfig webhookConfig(String merchantId) {
        Merchant m = load(merchantId);
        if (m.getWebhookUrl() == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "webhook_not_configured", "Merchant has no webhook URL");
        }
        return new WebhookConfig(m.getId(), m.getWebhookUrl(), m.getWebhookSecret());
    }

    private Merchant load(String merchantId) {
        return merchantRepository.findById(merchantId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "merchant_not_found", "No such merchant"));
    }
}
