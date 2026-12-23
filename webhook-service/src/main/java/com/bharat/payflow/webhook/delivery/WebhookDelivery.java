package com.bharat.payflow.webhook.delivery;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;

import java.time.Instant;

/**
 * One webhook to send. Retries are stored in the database (status + nextAttemptAt) rather than in memory,
 * so a restart never loses a pending webhook, and the schedule survives crashes.
 */
@Entity
@Table(name = "webhook_deliveries", indexes = {
        @Index(name = "idx_deliveries_due", columnList = "status,nextAttemptAt"),
        @Index(name = "idx_deliveries_merchant", columnList = "merchantId,createdAt")
})
@Getter
@NoArgsConstructor
public class WebhookDelivery {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** UNIQUE: if Kafka hands us the same event twice, only one delivery row is ever created. */
    @Column(nullable = false, unique = true)
    private String eventId;

    @Column(nullable = false)
    private String merchantId;

    @Column(nullable = false)
    private String eventType;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String payload;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private DeliveryStatus status;

    private int attempts;

    @Column(nullable = false)
    private Instant nextAttemptAt;

    private Integer lastStatusCode;

    @Column(length = 500)
    private String lastError;

    @Column(nullable = false)
    private Instant createdAt;

    private Instant deliveredAt;

    public WebhookDelivery(String eventId, String merchantId, String eventType, String payload) {
        this.eventId = eventId;
        this.merchantId = merchantId;
        this.eventType = eventType;
        this.payload = payload;
        this.status = DeliveryStatus.PENDING;
        this.createdAt = Instant.now();
        this.nextAttemptAt = this.createdAt;
    }

    /** Lease: while we are sending, push nextAttemptAt forward so no other instance picks it up. */
    public void lease(Instant until) {
        this.nextAttemptAt = until;
    }

    public void markDelivered(int statusCode) {
        this.attempts++;
        this.status = DeliveryStatus.DELIVERED;
        this.lastStatusCode = statusCode;
        this.lastError = null;
        this.deliveredAt = Instant.now();
    }

    public void markSkipped(String reason) {
        this.status = DeliveryStatus.SKIPPED;
        this.lastError = reason;
    }

    /** Records a failed attempt. Returns true if this was the last allowed attempt (now DEAD). */
    public boolean markFailed(Integer statusCode, String error, RetryPolicy policy, Instant now) {
        this.attempts++;
        this.lastStatusCode = statusCode;
        this.lastError = error == null ? null : error.substring(0, Math.min(error.length(), 500));
        if (attempts >= policy.maxAttempts()) {
            this.status = DeliveryStatus.DEAD;
            return true;
        }
        this.nextAttemptAt = now.plus(policy.delayBeforeAttempt(attempts + 1));
        return false;
    }

    public void replay() {
        this.status = DeliveryStatus.PENDING;
        this.attempts = 0;
        this.nextAttemptAt = Instant.now();
        this.lastError = null;
    }
}
