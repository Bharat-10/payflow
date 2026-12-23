package com.bharat.payflow.webhook.delivery;

import java.time.Duration;
import java.util.function.DoubleSupplier;

/**
 * Exponential backoff with jitter: attempt 2 waits ~base, attempt 3 ~2x base, then 4x, 8x... capped at max.
 * Jitter (a random +-20%) spreads retries out, so 10,000 failed webhooks don't all retry in the same second
 * and knock the merchant's server over again (the "thundering herd" problem).
 */
public record RetryPolicy(int maxAttempts, Duration baseDelay, Duration maxDelay, DoubleSupplier random) {

    public Duration delayBeforeAttempt(int attemptNumber) {
        if (attemptNumber <= 1) {
            return Duration.ZERO;
        }
        long exponent = Math.min(attemptNumber - 2, 20);
        long millis = Math.min(baseDelay.toMillis() * (1L << exponent), maxDelay.toMillis());
        double jitter = 0.8 + 0.4 * random.getAsDouble(); // 0.8 .. 1.2
        return Duration.ofMillis((long) (millis * jitter));
    }
}
