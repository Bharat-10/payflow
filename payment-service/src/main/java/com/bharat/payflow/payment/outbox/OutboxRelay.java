package com.bharat.payflow.payment.outbox;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Moves rows from outbox_events to Kafka. If Kafka is down, rows simply wait and are sent later.
 * Delivery is at-least-once (a crash after sending but before marking can resend), so every consumer
 * de-duplicates by event/command id.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class OutboxRelay {

    private static final int BATCH_SIZE = 100;
    private final OutboxRepository repository;
    private final KafkaTemplate<String, String> kafkaTemplate;

    @Scheduled(fixedDelayString = "${payflow.outbox.poll-ms:200}")
    @Transactional
    public void publishBatch() {
        List<OutboxEvent> batch = repository.lockNextBatch(BATCH_SIZE);
        if (batch.isEmpty()) {
            return;
        }
        // Send the whole batch at once, then wait for the acks: one network round trip per batch,
        // not per event. Kafka keeps per-partition order for sends from one producer.
        List<CompletableFuture<?>> sends = new ArrayList<>(batch.size());
        for (OutboxEvent event : batch) {
            sends.add(kafkaTemplate.send(event.getTopic(), event.getMessageKey(), event.getPayload()));
        }
        Instant now = Instant.now();
        for (int i = 0; i < batch.size(); i++) {
            try {
                sends.get(i).get(5, TimeUnit.SECONDS);
                batch.get(i).setPublishedAt(now);
            } catch (Exception e) {
                log.warn("Outbox publish failed for event {}; will retry: {}", batch.get(i).getId(), e.getMessage());
                break; // keep order: everything after the first failure is retried on the next tick
            }
        }
    }

    @Scheduled(fixedDelay = 3_600_000, initialDelay = 60_000)
    @Transactional
    public void cleanUp() {
        int deleted = repository.deletePublishedBefore(Instant.now().minus(Duration.ofDays(1)));
        if (deleted > 0) {
            log.info("Deleted {} published outbox rows", deleted);
        }
    }
}
