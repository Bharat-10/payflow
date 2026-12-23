package com.bharat.payflow.ledger.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * One business event = one journal entry = several postings whose debits equal their credits.
 * sourceId is the Kafka event/command id and is UNIQUE: processing the same message twice is impossible.
 */
@Entity
@Table(name = "ledger_entries", indexes = @Index(name = "idx_entries_payment", columnList = "paymentId,type"))
@Getter
@NoArgsConstructor
public class JournalEntry {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String sourceId;

    @Column(nullable = false, length = 32)
    private String type;

    @Column(nullable = false)
    private String merchantId;

    private String paymentId;
    private String refundId;

    @Column(nullable = false)
    private Instant createdAt;

    public JournalEntry(String sourceId, String type, String merchantId, String paymentId, String refundId) {
        this.sourceId = sourceId;
        this.type = type;
        this.merchantId = merchantId;
        this.paymentId = paymentId;
        this.refundId = refundId;
        this.createdAt = Instant.now();
    }
}
