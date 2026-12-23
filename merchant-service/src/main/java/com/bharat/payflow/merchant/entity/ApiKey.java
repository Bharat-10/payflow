package com.bharat.payflow.merchant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

/**
 * We never store the raw API key, only its SHA-256 hash (like a password).
 * If the database leaks, the keys still can't be used.
 */
@Entity
@Table(name = "api_keys", indexes = @Index(name = "idx_api_keys_merchant", columnList = "merchantId"))
@Getter
@Setter
@NoArgsConstructor
public class ApiKey {

    @Id
    private String id;              // e.g. key_...

    @Column(nullable = false)
    private String merchantId;

    @Column(nullable = false, unique = true, length = 64)
    private String keyHash;

    // First characters of the key (e.g. "sk_test_AbC1"), so a merchant can tell keys apart in a dashboard.
    @Column(nullable = false)
    private String prefix;

    @Column(nullable = false)
    private boolean active;

    @Column(nullable = false)
    private Instant createdAt;
}
