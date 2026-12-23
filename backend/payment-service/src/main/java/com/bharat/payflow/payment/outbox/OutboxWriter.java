package com.bharat.payflow.payment.outbox;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;

/** Transactional outbox: the event row is written in the same transaction as the state change. */
@Component
@RequiredArgsConstructor
public class OutboxWriter {

    private final OutboxRepository repository;
    private final ObjectMapper objectMapper;

    @Transactional(propagation = Propagation.MANDATORY) 
    public void write(String topic, String key, Object message) {
        OutboxEvent event = new OutboxEvent();
        event.setTopic(topic);
        event.setMessageKey(key);
        event.setPayload(objectMapper.writeValueAsString(message));
        event.setCreatedAt(Instant.now());
        repository.save(event);
    }
}
