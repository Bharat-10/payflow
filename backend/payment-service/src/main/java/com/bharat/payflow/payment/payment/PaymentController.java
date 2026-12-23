package com.bharat.payflow.payment.payment;

import com.bharat.payflow.payment.auth.ApiKeyAuthFilter;
import com.bharat.payflow.payment.idempotency.IdempotencyService;
import com.bharat.payflow.payment.payment.PaymentDtos.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@RestController
@RequestMapping("/v1")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;
    private final IdempotencyService idempotency;

    /** 202 when the bank timed out and the payment is still PROCESSING. */
    @PostMapping("/payments")
    public ResponseEntity<?> create(@RequestAttribute(ApiKeyAuthFilter.MERCHANT_ID_ATTR) String merchantId,
                                    @RequestHeader(value = IdempotencyService.HEADER, required = false) String key,
                                    @Valid @RequestBody CreatePaymentRequest request) {
        String fingerprint = idempotency.fingerprint("POST /v1/payments", request);
        return idempotency.execute(merchantId, key, fingerprint, () -> {
            PaymentResponse response = paymentService.create(merchantId, request);
            return ResponseEntity.status("PROCESSING".equals(response.status()) ? 202 : 201).body(response);
        });
    }

    @PostMapping("/payments/{paymentId}/capture")
    public ResponseEntity<?> capture(@RequestAttribute(ApiKeyAuthFilter.MERCHANT_ID_ATTR) String merchantId,
                                     @RequestHeader(value = IdempotencyService.HEADER, required = false) String key,
                                     @PathVariable String paymentId) {
        String fingerprint = idempotency.fingerprint("POST /v1/payments/" + paymentId + "/capture", null);
        return idempotency.execute(merchantId, key, fingerprint,
                () -> ResponseEntity.ok(paymentService.capture(merchantId, paymentId)));
    }

    /** 202: the refund saga runs asynchronously. */
    @PostMapping("/payments/{paymentId}/refunds")
    public ResponseEntity<?> refund(@RequestAttribute(ApiKeyAuthFilter.MERCHANT_ID_ATTR) String merchantId,
                                    @RequestHeader(value = IdempotencyService.HEADER, required = false) String key,
                                    @PathVariable String paymentId,
                                    @Valid @RequestBody CreateRefundRequest request) {
        String fingerprint = idempotency.fingerprint("POST /v1/payments/" + paymentId + "/refunds", request);
        return idempotency.execute(merchantId, key, fingerprint,
                () -> ResponseEntity.accepted().body(paymentService.refund(merchantId, paymentId, request)));
    }

    @GetMapping("/payments")
    public List<PaymentResponse> recent(@RequestAttribute(ApiKeyAuthFilter.MERCHANT_ID_ATTR) String merchantId) {
        return paymentService.recent(merchantId);
    }

    @GetMapping("/payments/{paymentId}")
    public PaymentResponse get(@RequestAttribute(ApiKeyAuthFilter.MERCHANT_ID_ATTR) String merchantId,
                               @PathVariable String paymentId) {
        return paymentService.get(merchantId, paymentId);
    }

    @GetMapping("/payments/{paymentId}/refunds")
    public List<RefundResponse> refunds(@RequestAttribute(ApiKeyAuthFilter.MERCHANT_ID_ATTR) String merchantId,
                                        @PathVariable String paymentId) {
        return paymentService.refundsOf(merchantId, paymentId);
    }

    @GetMapping("/refunds/{refundId}")
    public RefundResponse getRefund(@RequestAttribute(ApiKeyAuthFilter.MERCHANT_ID_ATTR) String merchantId,
                                    @PathVariable String refundId) {
        return paymentService.getRefund(merchantId, refundId);
    }
}
