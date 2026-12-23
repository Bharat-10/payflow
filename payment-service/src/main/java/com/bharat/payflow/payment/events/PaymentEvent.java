package com.bharat.payflow.payment.events;

import com.bharat.payflow.payment.payment.Payment;
import com.bharat.payflow.payment.payment.Refund;

import java.time.Instant;
import java.util.UUID;

/** Published to payment.events. eventId lets every consumer de-duplicate (Kafka delivers at least once). */
public record PaymentEvent(String eventId, String type, String merchantId, String paymentId, String refundId,
                           long amount, String currency, String status, String reason, String occurredAt) {

    public static PaymentEvent of(String type, Payment p) {
        return new PaymentEvent("evt_" + UUID.randomUUID(), type, p.getMerchantId(), p.getId(), null,
                p.getAmount(), p.getCurrency(), p.getStatus().name(), p.getFailureReason(), Instant.now().toString());
    }

    public static PaymentEvent ofRefund(String type, Refund r, Payment p) {
        return new PaymentEvent("evt_" + UUID.randomUUID(), type, r.getMerchantId(), r.getPaymentId(), r.getId(),
                r.getAmount(), p.getCurrency(), r.getStatus().name(), r.getFailureReason(), Instant.now().toString());
    }
}
