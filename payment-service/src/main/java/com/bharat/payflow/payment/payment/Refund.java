package com.bharat.payflow.payment.payment;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

@Entity
@Table(name = "refunds", indexes = {
        @Index(name = "idx_refunds_payment", columnList = "paymentId"),
        @Index(name = "idx_refunds_status_updated", columnList = "status,updatedAt")
})
@Getter
@NoArgsConstructor
public class Refund {

    @Id
    private String id;

    @Version
    private Long version;

    @Column(nullable = false)
    private String paymentId;

    @Column(nullable = false)
    private String merchantId;

    @Column(nullable = false)
    private long amount;

    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 32)
    private RefundStatus status;

    private String failureReason;

    @Column(nullable = false)
    private Instant createdAt;

    @Column(nullable = false)
    private Instant updatedAt;

    public static Refund pending(String id, Payment payment, long amount, String reason) {
        Refund r = new Refund();
        r.id = id;
        r.paymentId = payment.getId();
        r.merchantId = payment.getMerchantId();
        r.amount = amount;
        r.reason = reason;
        r.status = RefundStatus.PENDING_LEDGER;
        r.createdAt = Instant.now();
        r.updatedAt = r.createdAt;
        return r;
    }

    public boolean is(RefundStatus s) {
        return status == s;
    }

    public void moveTo(RefundStatus next) {
        this.status = next;
        this.updatedAt = Instant.now();
    }

    public void fail(String reason) {
        this.failureReason = reason;
        moveTo(RefundStatus.FAILED);
    }
}
