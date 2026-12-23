package com.bharat.payflow.payment.outbox;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;

/**
 * Transactional outbox. Instead of sending to Kafka directly (which could succeed while the DB commit
 * fails, or the other way round), we insert the message into outbox_events in the SAME transaction
 * as the state change. Either both are saved or neither is. OutboxRelay sends it to Kafka afterwards.
 */
@Component
@RequiredArgsConstructor
public class OutboxWriter {

    private final OutboxRepository repository;
    private final ObjectMapper objectMapper;

    @Transactional(propagation = Propagation.MANDATORY) // must be called inside the caller's transaction
    public void write(String topic, String key, Object message) {
        OutboxEvent event = new OutboxEvent();
        event.setTopic(topic);
        event.setMessageKey(key);
        event.setPayload(objectMapper.writeValueAsString(message));
        event.setCreatedAt(Instant.now());
        repository.save(event);
    }
}
