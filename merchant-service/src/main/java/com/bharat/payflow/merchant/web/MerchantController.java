package com.bharat.payflow.merchant.web;

import com.bharat.payflow.merchant.dto.MerchantDtos.*;
import com.bharat.payflow.merchant.service.MerchantService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/v1/merchants")
@RequiredArgsConstructor
public class MerchantController {

    private final MerchantService merchantService;

    @PostMapping("/signup")
    public ResponseEntity<SignupResponse> signup(@Valid @RequestBody SignupRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(merchantService.signup(request));
    }

    @GetMapping("/me")
    public MerchantResponse me(@RequestAttribute(ApiKeyAuthFilter.MERCHANT_ID_ATTR) String merchantId) {
        return merchantService.get(merchantId);
    }

    @GetMapping("/me/api-keys")
    public List<ApiKeySummary> keys(@RequestAttribute(ApiKeyAuthFilter.MERCHANT_ID_ATTR) String merchantId) {
        return merchantService.listKeys(merchantId);
    }

    @PostMapping("/me/api-keys")
    public ResponseEntity<NewApiKeyResponse> newKey(@RequestAttribute(ApiKeyAuthFilter.MERCHANT_ID_ATTR) String merchantId) {
        return ResponseEntity.status(HttpStatus.CREATED).body(merchantService.createKey(merchantId));
    }

    @DeleteMapping("/me/api-keys/{keyId}")
    public ResponseEntity<Void> revoke(@RequestAttribute(ApiKeyAuthFilter.MERCHANT_ID_ATTR) String merchantId,
                                       @PathVariable String keyId) {
        merchantService.revokeKey(merchantId, keyId);
        return ResponseEntity.noContent().build();
    }

    @PutMapping("/me/webhook")
    public WebhookResponse setWebhook(@RequestAttribute(ApiKeyAuthFilter.MERCHANT_ID_ATTR) String merchantId,
                                      @Valid @RequestBody WebhookRequest request) {
        return merchantService.setWebhook(merchantId, request);
    }
}
