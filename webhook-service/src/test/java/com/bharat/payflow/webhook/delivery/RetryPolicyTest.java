package com.bharat.payflow.webhook.delivery;

import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;

class RetryPolicyTest {

    // random() = 0.5 -> jitter factor exactly 1.0, so the numbers are predictable
    private final RetryPolicy policy = new RetryPolicy(6, Duration.ofSeconds(2), Duration.ofSeconds(20), () -> 0.5);

    @Test
    void delays_doubleEachAttempt() {
        assertThat(policy.delayBeforeAttempt(1)).isEqualTo(Duration.ZERO);
        assertThat(policy.delayBeforeAttempt(2)).isEqualTo(Duration.ofSeconds(2));
        assertThat(policy.delayBeforeAttempt(3)).isEqualTo(Duration.ofSeconds(4));
        assertThat(policy.delayBeforeAttempt(4)).isEqualTo(Duration.ofSeconds(8));
        assertThat(policy.delayBeforeAttempt(5)).isEqualTo(Duration.ofSeconds(16));
    }

    @Test
    void delay_isCappedAtMax() {
        assertThat(policy.delayBeforeAttempt(10)).isEqualTo(Duration.ofSeconds(20));
    }

    @Test
    void jitter_staysWithin20Percent() {
        RetryPolicy low = new RetryPolicy(6, Duration.ofSeconds(10), Duration.ofMinutes(10), () -> 0.0);
        RetryPolicy high = new RetryPolicy(6, Duration.ofSeconds(10), Duration.ofMinutes(10), () -> 0.999);
        assertThat(low.delayBeforeAttempt(2)).isEqualTo(Duration.ofSeconds(8));
        assertThat(high.delayBeforeAttempt(2).toMillis()).isBetween(11_900L, 12_000L);
    }

    @Test
    void delivery_goesDead_afterMaxAttempts() {
        WebhookDelivery d = new WebhookDelivery("evt_1", "mer_1", "payment.captured", "{}");
        Instant now = Instant.now();
        for (int i = 1; i < 6; i++) {
            assertThat(d.markFailed(503, "HTTP 503", policy, now)).isFalse();
            assertThat(d.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        }
        assertThat(d.markFailed(503, "HTTP 503", policy, now)).isTrue();
        assertThat(d.getStatus()).isEqualTo(DeliveryStatus.DEAD);
        assertThat(d.getAttempts()).isEqualTo(6);
    }

    @Test
    void replay_resetsADeadDelivery() {
        WebhookDelivery d = new WebhookDelivery("evt_1", "mer_1", "payment.captured", "{}");
        for (int i = 0; i < 6; i++) {
            d.markFailed(500, "HTTP 500", policy, Instant.now());
        }
        d.replay();
        assertThat(d.getStatus()).isEqualTo(DeliveryStatus.PENDING);
        assertThat(d.getAttempts()).isZero();
    }
}
