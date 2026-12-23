package com.bharat.payflow.payment.config;

import com.bharat.payflow.payment.events.Topics;
import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.listener.CommonErrorHandler;
import org.springframework.kafka.listener.DefaultErrorHandler;
import org.springframework.util.backoff.FixedBackOff;

@Configuration
public class KafkaConfig {

    // 3 partitions each. Messages are keyed by payment/refund id, so all events for one payment
    // land on the same partition and stay in order.
    @Bean
    public NewTopic paymentEventsTopic() {
        return TopicBuilder.name(Topics.PAYMENT_EVENTS).partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic ledgerCommandsTopic() {
        return TopicBuilder.name(Topics.LEDGER_COMMANDS).partitions(3).replicas(1).build();
    }

    @Bean
    public NewTopic ledgerRepliesTopic() {
        return TopicBuilder.name(Topics.LEDGER_REPLIES).partitions(3).replicas(1).build();
    }

    /** If handling a message throws, retry it 5 times, 1 second apart, before logging and moving on. */
    @Bean
    public CommonErrorHandler kafkaErrorHandler() {
        return new DefaultErrorHandler(new FixedBackOff(1000L, 5));
    }
}
