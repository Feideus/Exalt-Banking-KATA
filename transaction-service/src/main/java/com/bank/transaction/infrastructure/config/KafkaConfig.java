package com.bank.transaction.infrastructure.config;

import com.bank.common.events.account.AccountEvent;
import com.bank.common.events.transaction.TransferEvent;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.*;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.support.serializer.JsonDeserializer;

import java.util.HashMap;
import java.util.Map;

@Configuration
public class KafkaConfig {

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    // ── Transfer Event Consumer ───────────────────────────────────────────

    @Bean
    public ConsumerFactory<String, TransferEvent> transferEventConsumerFactory() {
        Map<String, Object> config = new HashMap<>();
        config.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,      bootstrapServers);
        config.put(ConsumerConfig.GROUP_ID_CONFIG,               "transaction-service-transfer-group");
        config.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG,   StringDeserializer.class);
        config.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, JsonDeserializer.class);
        config.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG,     false);
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,      "earliest");
        config.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG,        "read_committed");
        config.put(JsonDeserializer.TRUSTED_PACKAGES,            "com.bank.common.events.*");
        config.put(JsonDeserializer.USE_TYPE_INFO_HEADERS,       true);
        return new DefaultKafkaConsumerFactory<>(config,
            new StringDeserializer(),
            new JsonDeserializer<>(TransferEvent.class, false));
    }

    @Bean("transferEventListenerFactory")
    public ConcurrentKafkaListenerContainerFactory<String, TransferEvent> transferEventListenerFactory() {
        var factory = new ConcurrentKafkaListenerContainerFactory<String, TransferEvent>();
        factory.setConsumerFactory(transferEventConsumerFactory());
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        factory.setConcurrency(3);
        return factory;
    }

    // ── Account Event Consumer ────────────────────────────────────────────

    @Bean
    public ConsumerFactory<String, AccountEvent> accountEventConsumerFactory() {
        Map<String, Object> config = new HashMap<>();
        config.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,      bootstrapServers);
        config.put(ConsumerConfig.GROUP_ID_CONFIG,               "transaction-service-account-group");
        config.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG,   StringDeserializer.class);
        config.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, JsonDeserializer.class);
        config.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG,     false);
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,      "earliest");
        config.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG,        "read_committed");
        config.put(JsonDeserializer.TRUSTED_PACKAGES,            "com.bank.common.events.*");
        config.put(JsonDeserializer.USE_TYPE_INFO_HEADERS,       true);
        return new DefaultKafkaConsumerFactory<>(config,
            new StringDeserializer(),
            new JsonDeserializer<>(AccountEvent.class, false));
    }

    @Bean("accountEventListenerFactory")
    public ConcurrentKafkaListenerContainerFactory<String, AccountEvent> accountEventListenerFactory() {
        var factory = new ConcurrentKafkaListenerContainerFactory<String, AccountEvent>();
        factory.setConsumerFactory(accountEventConsumerFactory());
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);
        factory.setConcurrency(3);
        return factory;
    }
}
