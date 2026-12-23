package com.bharat.payflow.payment.idempotency;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * One row per (merchant, Idempotency-Key). The UNIQUE constraint is the real guard:
 * if 50 identical requests arrive at the same moment, the database lets exactly one INSERT win.
 */
@Entity
@Table(name = "idempotency_records",
        uniqueConstraints = @UniqueConstraint(name = "uk_idem_merchant_key", columnNames = {"merchantId", "idempotencyKey"}),
        indexes = @Index(name = "idx_idem_created", columnList = "createdAt"))
@Getter
@NoArgsConstructor
public class IdempotencyRecord {

    public enum Status { IN_PROGRESS, COMPLETED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private String merchantId;

    @Column(nullable = false)
    private String idempotencyKey;

    /** SHA-256 of method + path + body. Same key with a different body is a client bug -> 422. */
    @Column(nullable = false, length = 64)
    private String requestFingerprint;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private Status status;

    private Integer responseStatus;

    @Column(columnDefinition = "TEXT")
    private String responseBody;

    @Column(nullable = false)
    private Instant createdAt;

    public IdempotencyRecord(String merchantId, String idempotencyKey, String requestFingerprint) {
        this.merchantId = merchantId;
        this.idempotencyKey = idempotencyKey;
        this.requestFingerprint = requestFingerprint;
        this.status = Status.IN_PROGRESS;
        this.createdAt = Instant.now();
    }

    public void complete(int responseStatus, String responseBody) {
        this.status = Status.COMPLETED;
        this.responseStatus = responseStatus;
        this.responseBody = responseBody;
    }
}
