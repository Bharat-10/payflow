package com.bharat.payflow.bank;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicLong;

/**
 * A pretend merchant server that receives webhooks. It fails a share of deliveries on purpose
 * (test-merchant.failure-rate) so you can watch the webhook-service retry, and it counts duplicates
 * so you can prove at-least-once delivery: received >= unique, and every event arrives eventually.
 */
@RestController
@RequestMapping("/test-merchant")
public class TestMerchantController {

    private final AtomicLong received = new AtomicLong();
    private final AtomicLong rejectedOnPurpose = new AtomicLong();
    private final Set<String> uniqueEvents = ConcurrentHashMap.newKeySet();

    @Value("${test-merchant.failure-rate:0.3}")
    private double failureRate;

    @PostMapping("/webhook")
    public ResponseEntity<String> receive(@RequestHeader(value = "X-PayFlow-Event-Id", required = false) String eventId,
                                          @RequestBody String body) {
        received.incrementAndGet();
        if (ThreadLocalRandom.current().nextDouble() < failureRate) {
            rejectedOnPurpose.incrementAndGet();
            return ResponseEntity.status(503).body("temporarily unavailable");
        }
        if (eventId != null) {
            uniqueEvents.add(eventId);   // a real merchant de-duplicates by event id, exactly like this
        }
        return ResponseEntity.ok("ok");
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return Map.of(
                "deliveryAttemptsReceived", received.get(),
                "rejectedOnPurpose", rejectedOnPurpose.get(),
                "uniqueEventsAccepted", uniqueEvents.size(),
                "failureRate", failureRate);
    }

    @PostMapping("/stats/reset")
    public Map<String, Object> reset() {
        received.set(0);
        rejectedOnPurpose.set(0);
        uniqueEvents.clear();
        return stats();
    }
}
