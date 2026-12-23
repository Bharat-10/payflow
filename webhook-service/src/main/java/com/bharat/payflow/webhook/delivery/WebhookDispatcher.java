package com.bharat.payflow.webhook.delivery;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Every second: claim due deliveries (short transaction), send them over HTTP in parallel on virtual
 * threads (no transaction held), record each outcome (short transaction), and repeat until nothing is due. Failures are rescheduled with exponential backoff;
 * after the last attempt the delivery goes DEAD and a copy is published to the webhook.dlq topic.
 */
@Slf4j
@Component
public class WebhookDispatcher {

    public static final String DLQ_TOPIC = "webhook.dlq";
    private static final int BATCH_SIZE = 50;
    private static final Duration LEASE = Duration.ofSeconds(60);

    private final WebhookDeliveryRepository deliveries;
    private final MerchantDirectory merchants;
    private final KafkaTemplate<String, String> kafkaTemplate;
    private final TransactionTemplate tx;
    private final RestClient http;
    private final RetryPolicy policy;
    private final ExecutorService workers = Executors.newVirtualThreadPerTaskExecutor();

    public WebhookDispatcher(WebhookDeliveryRepository deliveries, MerchantDirectory merchants,
                             KafkaTemplate<String, String> kafkaTemplate, PlatformTransactionManager transactionManager,
                             @Value("${payflow.webhooks.max-attempts:6}") int maxAttempts,
                             @Value("${payflow.webhooks.base-delay-ms:2000}") long baseDelayMs,
                             @Value("${payflow.webhooks.max-delay-ms:600000}") long maxDelayMs) {
        this.deliveries = deliveries;
        this.merchants = merchants;
        this.kafkaTemplate = kafkaTemplate;
        this.tx = new TransactionTemplate(transactionManager);
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(5)); // a slow merchant server must not block our workers
        this.http = RestClient.builder().requestFactory(factory).build();
        this.policy = new RetryPolicy(maxAttempts, Duration.ofMillis(baseDelayMs), Duration.ofMillis(maxDelayMs),
                () -> ThreadLocalRandom.current().nextDouble());
    }

    @Scheduled(fixedDelayString = "${payflow.webhooks.poll-ms:1000}")
    public void dispatchDue() {
        // Keep draining while there is a full batch of due work, instead of 50 per tick.
        while (true) {
            List<WebhookDelivery> batch = tx.execute(s -> {
                List<WebhookDelivery> due = deliveries.lockDue(Instant.now(), BATCH_SIZE);
                Instant leaseUntil = Instant.now().plus(LEASE);
                due.forEach(d -> d.lease(leaseUntil));
                return deliveries.saveAll(due);
            });
            if (batch == null || batch.isEmpty()) {
                return;
            }
            // Send the batch in parallel. Each delivery is mostly waiting on the network, which is
            // exactly what virtual threads are cheap for: one slow merchant no longer delays the rest.
            List<CompletableFuture<Void>> inFlight = batch.stream()
                    .map(d -> CompletableFuture.runAsync(() -> deliver(d), workers))
                    .toList();
            CompletableFuture.allOf(inFlight.toArray(new CompletableFuture[0])).join();
            if (batch.size() < BATCH_SIZE) {
                return;
            }
        }
    }

    private void deliver(WebhookDelivery delivery) {
        Optional<MerchantDirectory.WebhookConfig> config;
        try {
            config = merchants.webhookConfig(delivery.getMerchantId());
        } catch (RuntimeException e) {
            recordFailure(delivery.getId(), null, "merchant-service unavailable: " + e.getMessage());
            return;
        }
        if (config.isEmpty()) {
            update(delivery.getId(), d -> d.markSkipped("merchant has no webhook URL"));
            return;
        }

        long timestamp = Instant.now().getEpochSecond();
        String signature = WebhookSigner.sign(config.get().secret(), timestamp, delivery.getPayload());
        try {
            ResponseEntity<Void> response = http.post().uri(config.get().url())
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("X-PayFlow-Event-Id", delivery.getEventId())
                    .header("X-PayFlow-Event-Type", delivery.getEventType())
                    .header("X-PayFlow-Timestamp", String.valueOf(timestamp))
                    .header("X-PayFlow-Signature", signature)
                    .body(delivery.getPayload())
                    .retrieve()
                    .toBodilessEntity();
            int code = response.getStatusCode().value();
            update(delivery.getId(), d -> d.markDelivered(code));
        } catch (RestClientResponseException e) {
            recordFailure(delivery.getId(), e.getStatusCode().value(), "HTTP " + e.getStatusCode().value());
        } catch (RuntimeException e) {
            recordFailure(delivery.getId(), null, e.getMessage());
        }
    }

    private void recordFailure(Long deliveryId, Integer statusCode, String error) {
        WebhookDelivery result = update(deliveryId, d -> d.markFailed(statusCode, error, policy, Instant.now()));
        if (result != null && result.getStatus() == DeliveryStatus.DEAD) {
            log.warn("Webhook {} for event {} is DEAD after {} attempts", deliveryId, result.getEventId(), result.getAttempts());
            try {
                kafkaTemplate.send(DLQ_TOPIC, result.getMerchantId(), result.getPayload());
            } catch (RuntimeException e) {
                log.warn("Could not publish to {}: {}", DLQ_TOPIC, e.getMessage());
            }
        }
    }

    private WebhookDelivery update(Long id, java.util.function.Consumer<WebhookDelivery> change) {
        return tx.execute(s -> {
            WebhookDelivery d = deliveries.findById(id).orElseThrow();
            change.accept(d);
            return deliveries.save(d);
        });
    }
}
