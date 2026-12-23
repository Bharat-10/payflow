package com.bharat.payflow.webhook.delivery;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

/** Turns every payment/refund event into a pending webhook delivery. Duplicate events are ignored. */
@Slf4j
@Component
@RequiredArgsConstructor
public class PaymentEventListener {

    public record PaymentEvent(String eventId, String type, String merchantId, String paymentId, String refundId,
                        long amount, String currency, String status, String reason, String occurredAt) {
    }

    private final WebhookDeliveryRepository deliveries;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = "payment.events", groupId = "webhook-service")
    public void onEvent(String message) {
        PaymentEvent event = objectMapper.readValue(message, PaymentEvent.class);
        if (deliveries.existsByEventId(event.eventId())) {
            return;
        }
        try {
            deliveries.save(new WebhookDelivery(event.eventId(), event.merchantId(), event.type(), message));
        } catch (DataIntegrityViolationException duplicate) {
            log.debug("Event {} already queued", event.eventId());
        }
    }
}
