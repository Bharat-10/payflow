package com.bharat.payflow.ledger.messaging;

import com.bharat.payflow.ledger.domain.LedgerService;
import com.bharat.payflow.ledger.messaging.Messages.LedgerCommand;
import com.bharat.payflow.ledger.messaging.Messages.PaymentEvent;
import lombok.RequiredArgsConstructor;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
@RequiredArgsConstructor
public class LedgerListeners {

    private final LedgerService ledger;
    private final ObjectMapper objectMapper;

    @KafkaListener(topics = Messages.PAYMENT_EVENTS, groupId = "ledger-service")
    public void onPaymentEvent(String message) {
        PaymentEvent event = objectMapper.readValue(message, PaymentEvent.class);
        if ("payment.captured".equals(event.type())) {
            ledger.recordCapture(event);
        }
    }

    @KafkaListener(topics = Messages.LEDGER_COMMANDS, groupId = "ledger-service")
    public void onCommand(String message) {
        ledger.handle(objectMapper.readValue(message, LedgerCommand.class));
    }
}
