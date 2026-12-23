package com.bharat.payflow.merchant.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

@Entity
@Table(name = "merchants")
@Getter
@Setter
@NoArgsConstructor
public class Merchant {

    @Id
    private String id;              // e.g. mer_8f3k2...

    @Column(nullable = false)
    private String name;

    @Column(nullable = false, unique = true)
    private String email;

    private String webhookUrl;

    // Shared secret used to sign webhooks (HMAC-SHA256). The merchant verifies signatures with it.
    private String webhookSecret;

    @Column(nullable = false)
    private Instant createdAt;
}
