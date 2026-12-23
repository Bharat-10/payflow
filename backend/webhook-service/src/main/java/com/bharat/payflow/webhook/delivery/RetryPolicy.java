package com.bharat.payflow.webhook.delivery;

import java.time.Duration;
import java.util.function.DoubleSupplier;

/** Exponential backoff (base * 2^(n-2), capped) with +/-20% jitter. */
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
