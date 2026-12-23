package com.bharat.payflow.ledger.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Entity
@Table(name = "ledger_postings", indexes = @Index(name = "idx_postings_entry", columnList = "entryId"))
@Getter
@NoArgsConstructor
public class Posting {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false)
    private Long entryId;

    @Column(nullable = false)
    private String accountName;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 8)
    private Direction direction;

    @Column(nullable = false)
    private long amount;

    public Posting(Long entryId, String accountName, Direction direction, long amount) {
        this.entryId = entryId;
        this.accountName = accountName;
        this.direction = direction;
        this.amount = amount;
    }
}
