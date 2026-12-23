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

/** Only a SHA-256 hash of the key is stored. */
@Entity
@Table(name = "api_keys", indexes = @Index(name = "idx_api_keys_merchant", columnList = "merchantId"))
@Getter
@Setter
@NoArgsConstructor
public class ApiKey {

    @Id
    private String id;

    @Column(nullable = false)
    private String merchantId;

    @Column(nullable = false, unique = true, length = 64)
    private String keyHash;

    // e.g. "sk_test_AbC1", for listings
    @Column(nullable = false)
    private String prefix;

    @Column(nullable = false)
    private boolean active;

    @Column(nullable = false)
    private Instant createdAt;
}
