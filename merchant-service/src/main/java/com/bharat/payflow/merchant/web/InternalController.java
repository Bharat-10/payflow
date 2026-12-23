package com.bharat.payflow.merchant.web;

import com.bharat.payflow.merchant.dto.MerchantDtos.*;
import com.bharat.payflow.merchant.service.MerchantService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

/**
 * Service-to-service endpoints (payment-service and webhook-service call these).
 * In production these would only be reachable inside the private network (or behind mTLS),
 * never from the public internet.
 */
@RestController
@RequestMapping("/internal")
@RequiredArgsConstructor
public class InternalController {

    private final MerchantService merchantService;

    @PostMapping("/api-keys/verify")
    public VerifyKeyResponse verify(@Valid @RequestBody VerifyKeyRequest request) {
        return merchantService.verify(request.apiKey())
                .map(id -> new VerifyKeyResponse(true, id))
                .orElse(new VerifyKeyResponse(false, null));
    }

    @GetMapping("/merchants/{merchantId}/webhook")
    public WebhookConfig webhook(@PathVariable String merchantId) {
        return merchantService.webhookConfig(merchantId);
    }
}
