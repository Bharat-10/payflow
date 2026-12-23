package com.bharat.payflow.payment.payment;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;
import java.util.EnumSet;

/**
 * A payment and its state machine. Every state change goes through a method here, so an illegal
 * transition (e.g. capturing a FAILED payment) is impossible no matter which code path calls it.
 *
 * @Version gives optimistic locking: if two requests load the same payment and both try to change it,
 * the second save fails instead of silently overwriting the first. That is what stops a double capture
 * or two refunds together exceeding the captured amount.
 */
@Entity
@Table(name = "payments", indexes = {
        @Index(name = "idx_payments_merchant", columnList = "merchantId"),
        @Index(name = "idx_payments_status_created", columnList = "status,createdAt")
})
@Getter
@NoArgsConstructor
public class Payment {

    @Id
    private String id;

    @Version
    private Long version;

    @Column(nullable = false)
    private String merchantId;

    /** Amount in the smallest unit (paise). Never use double for money. */
    @Column(nullable = false)
    private long amount;

    @Column(nullable = false, length = 3)
    private String currency;

    private String orderReference;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private PaymentStatus status;

    // Only the brand and last 4 digits are stored. The full card number and CVV are never persisted.
    private String cardBrand;
    private String cardLast4;

    private String authCode;
    private String failureReason;

    private long capturedAmount;
    private long refundedAmount;
    /** Money held for refunds that are still in progress. Counted against what can still be refunded. */
    private long refundReservedAmount;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    public static Payment newProcessing(String id, String merchantId, long amount, String currency,
                                        String orderReference, String cardBrand, String cardLast4) {
        if (amount <= 0) {
            throw new IllegalArgumentException("amount must be positive");
        }
        Payment p = new Payment();
        p.id = id;
        p.merchantId = merchantId;
        p.amount = amount;
        p.currency = currency;
        p.orderReference = orderReference;
        p.cardBrand = cardBrand;
        p.cardLast4 = cardLast4;
        p.status = PaymentStatus.PROCESSING;
        p.createdAt = Instant.now();
        p.updatedAt = p.createdAt;
        return p;
    }

    public void markAuthorized(String authCode) {
        require(PaymentStatus.PROCESSING, "authorize");
        this.authCode = authCode;
        moveTo(PaymentStatus.AUTHORIZED);
    }

    public void markFailed(String reason) {
        require(PaymentStatus.PROCESSING, "fail");
        this.failureReason = reason;
        moveTo(PaymentStatus.FAILED);
    }

    public void startCapture() {
        require(PaymentStatus.AUTHORIZED, "capture");
        moveTo(PaymentStatus.CAPTURING);
    }

    public void cancelCapture() {
        require(PaymentStatus.CAPTURING, "cancel capture of");
        moveTo(PaymentStatus.AUTHORIZED);
    }

    public void markCaptured() {
        require(PaymentStatus.CAPTURING, "complete capture of");
        this.capturedAmount = amount;
        moveTo(PaymentStatus.CAPTURED);
    }

    public long refundableAmount() {
        return capturedAmount - refundedAmount - refundReservedAmount;
    }

    public void reserveRefund(long refundAmount) {
        if (!EnumSet.of(PaymentStatus.CAPTURED, PaymentStatus.PARTIALLY_REFUNDED).contains(status)) {
            throw new IllegalStateException("Cannot refund a payment in status " + status);
        }
        if (refundAmount <= 0) {
            throw new IllegalArgumentException("refund amount must be positive");
        }
        if (refundAmount > refundableAmount()) {
            throw new IllegalArgumentException("refund amount " + refundAmount
                    + " exceeds refundable amount " + refundableAmount());
        }
        refundReservedAmount += refundAmount;
        updatedAt = Instant.now();
    }

    public void releaseRefund(long refundAmount) {
        refundReservedAmount = Math.max(0, refundReservedAmount - refundAmount);
        updatedAt = Instant.now();
    }

    public void completeRefund(long refundAmount) {
        refundReservedAmount = Math.max(0, refundReservedAmount - refundAmount);
        refundedAmount += refundAmount;
        moveTo(refundedAmount >= capturedAmount ? PaymentStatus.REFUNDED : PaymentStatus.PARTIALLY_REFUNDED);
    }

    private void require(PaymentStatus expected, String action) {
        if (status != expected) {
            throw new IllegalStateException("Cannot " + action + " a payment in status " + status);
        }
    }

    private void moveTo(PaymentStatus next) {
        this.status = next;
        this.updatedAt = Instant.now();
    }
}
