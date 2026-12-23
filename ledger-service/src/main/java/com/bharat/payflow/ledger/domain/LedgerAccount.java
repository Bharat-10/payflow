package com.bharat.payflow.ledger.domain;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * balance = credits - debits, in paise. With double-entry bookkeeping the balances of ALL accounts
 * always add up to exactly 0, which gives us a cheap, provable consistency check (GET /ledger/verify).
 */
@Entity
@Table(name = "ledger_accounts")
@Getter
@NoArgsConstructor
public class LedgerAccount {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true)
    private String name;

    @Column(nullable = false)
    private long balance;

    @Version
    private Long version;

    public LedgerAccount(String name) {
        this.name = name;
        this.balance = 0;
    }

    public void apply(Direction direction, long amount) {
        if (amount <= 0) {
            throw new IllegalArgumentException("posting amount must be positive");
        }
        balance += direction == Direction.CREDIT ? amount : -amount;
    }
}
