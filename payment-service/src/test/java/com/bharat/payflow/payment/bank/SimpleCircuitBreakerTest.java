package com.bharat.payflow.payment.bank;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

class SimpleCircuitBreakerTest {

    /** A clock we can move forward by hand. */
    static class MutableClock extends Clock {
        Instant now = Instant.parse("2027-01-01T00:00:00Z");

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }

    @Test
    void opensAfterThresholdFailures_thenFailsFast() {
        MutableClock clock = new MutableClock();
        SimpleCircuitBreaker breaker = new SimpleCircuitBreaker(3, Duration.ofSeconds(10), clock);
        for (int i = 0; i < 3; i++) {
            assertThat(breaker.allowRequest()).isTrue();
            breaker.recordFailure();
        }
        assertThat(breaker.state()).isEqualTo(SimpleCircuitBreaker.State.OPEN);
        assertThat(breaker.allowRequest()).isFalse();
    }

    @Test
    void halfOpen_allowsOneTrial_andClosesOnSuccess() {
        MutableClock clock = new MutableClock();
        SimpleCircuitBreaker breaker = new SimpleCircuitBreaker(1, Duration.ofSeconds(10), clock);
        breaker.recordFailure();
        clock.now = clock.now.plusSeconds(11);

        assertThat(breaker.allowRequest()).isTrue();   // the single trial call
        assertThat(breaker.allowRequest()).isFalse();  // everyone else still waits
        breaker.recordSuccess();
        assertThat(breaker.state()).isEqualTo(SimpleCircuitBreaker.State.CLOSED);
        assertThat(breaker.allowRequest()).isTrue();
    }

    @Test
    void failedTrial_reopensTheCircuit() {
        MutableClock clock = new MutableClock();
        SimpleCircuitBreaker breaker = new SimpleCircuitBreaker(1, Duration.ofSeconds(10), clock);
        breaker.recordFailure();
        clock.now = clock.now.plusSeconds(11);
        assertThat(breaker.allowRequest()).isTrue();
        breaker.recordFailure();
        assertThat(breaker.state()).isEqualTo(SimpleCircuitBreaker.State.OPEN);
        assertThat(breaker.allowRequest()).isFalse();
    }

    @Test
    void successResetsTheFailureCount() {
        SimpleCircuitBreaker breaker = new SimpleCircuitBreaker(3, Duration.ofSeconds(10), new MutableClock());
        breaker.recordFailure();
        breaker.recordFailure();
        breaker.recordSuccess();
        breaker.recordFailure();
        breaker.recordFailure();
        assertThat(breaker.state()).isEqualTo(SimpleCircuitBreaker.State.CLOSED);
    }
}
