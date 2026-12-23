package com.bharat.payflow.payment.payment;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;

import java.time.Instant;

public final class PaymentDtos {

    private PaymentDtos() {
    }

    public record CardDetails(
            @NotBlank String number,
            @Min(1) @Max(12) int expMonth,
            @Min(2000) @Max(2100) int expYear,
            @NotBlank @Pattern(regexp = "\\d{3,4}", message = "must be 3 or 4 digits") String cvv) {

        /** Never let a card number or CVV end up in a log line. */
        @Override
        public String toString() {
            return "CardDetails[number=**** " + CardUtils.last4(number) + ", cvv=***]";
        }
    }

    public record CreatePaymentRequest(
            @Positive long amount,
            @NotBlank @Pattern(regexp = "INR", message = "only INR is supported") String currency,
            @Size(max = 64) String orderReference,
            @NotNull @Valid CardDetails card,
            boolean capture) {
    }

    public record CreateRefundRequest(@Positive long amount, @Size(max = 255) String reason) {
    }

    public record PaymentResponse(String id, String status, long amount, String currency, String orderReference,
                                  String cardBrand, String cardLast4, long capturedAmount, long refundedAmount,
                                  String failureReason, Instant createdAt) {

        public static PaymentResponse from(Payment p) {
            return new PaymentResponse(p.getId(), p.getStatus().name(), p.getAmount(), p.getCurrency(),
                    p.getOrderReference(), p.getCardBrand(), p.getCardLast4(), p.getCapturedAmount(),
                    p.getRefundedAmount(), p.getFailureReason(), p.getCreatedAt());
        }
    }

    public record RefundResponse(String id, String paymentId, long amount, String status, String failureReason,
                                 Instant createdAt) {

        public static RefundResponse from(Refund r) {
            return new RefundResponse(r.getId(), r.getPaymentId(), r.getAmount(), r.getStatus().name(),
                    r.getFailureReason(), r.getCreatedAt());
        }
    }
}
