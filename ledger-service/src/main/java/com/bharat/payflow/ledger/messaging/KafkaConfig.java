package com.bharat.payflow.ledger.messaging;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class KafkaConfig {

    @Bean
    public NewTopic ledgerRepliesTopic() {
        return TopicBuilder.name(Messages.LEDGER_REPLIES).partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic ledgerCommandsTopic() {
        return TopicBuilder.name(Messages.LEDGER_COMMANDS).partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic paymentEventsTopic() {
        return TopicBuilder.name(Messages.PAYMENT_EVENTS).partitions(3).replicas(1).build();
    }

    /** Retries cover optimistic-lock clashes and "capture not recorded yet". 10 tries, 1 s apart. */
    @Bean
    public CommonErrorHandler kafkaErrorHandler() {
        return new DefaultErrorHandler(new FixedBackOff(1000L, 10));
    }
}
