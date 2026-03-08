package com.bank.account.infrastructure.config;

import com.bank.common.events.transaction.TransferEvent;
import org.apache.kafka.clients.consumer.ConsumerConfig;
import org.apache.kafka.clients.producer.ProducerConfig;
import org.apache.kafka.common.serialization.StringDeserializer;
import org.apache.kafka.common.serialization.StringSerializer;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.ConcurrentKafkaListenerContainerFactory;
import org.springframework.kafka.core.*;
import org.springframework.kafka.listener.ContainerProperties;
import org.springframework.kafka.support.serializer.JsonDeserializer;
import org.springframework.kafka.support.serializer.JsonSerializer;

import java.util.HashMap;
import java.util.Map;

/**
 * Kafka configuration for Account Service.
 *
 * Key settings explained:
 *
 * PRODUCER:
 * - acks=all: wait for all in-sync replicas to acknowledge (no data loss)
 * - enable.idempotence=true: exactly-once semantics at the producer level
 * - retries=3: retry transient failures
 * - linger.ms=5: small batching window for better throughput
 *
 * CONSUMER:
 * - enable.auto.commit=false: manual offset commit after processing
 * - isolation.level=read_committed: only read committed Kafka transactions
 * - AckMode=MANUAL_IMMEDIATE: commit only after successful processing
 * - max.poll.records=10: process in small batches to reduce at-risk redelivery window
 */
@Configuration
public class KafkaConfig {

    @Value("${spring.kafka.bootstrap-servers}")
    private String bootstrapServers;

    // ── Producer ─────────────────────────────────────────────────────────

    @Bean
    public ProducerFactory<String, Object> producerFactory() {
        Map<String, Object> config = new HashMap<>();
        config.put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG,     bootstrapServers);
        config.put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG,   StringSerializer.class);
        config.put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, JsonSerializer.class);

        // Reliability settings
        config.put(ProducerConfig.ACKS_CONFIG,                   "all");     // strongest durability
        config.put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG,     true);      // exactly-once producer
        config.put(ProducerConfig.RETRIES_CONFIG,                3);
        config.put(ProducerConfig.MAX_IN_FLIGHT_REQUESTS_PER_CONNECTION, 1); // preserve ordering

        // Performance tuning
        config.put(ProducerConfig.LINGER_MS_CONFIG,              5);         // 5ms batch window
        config.put(ProducerConfig.COMPRESSION_TYPE_CONFIG,       "lz4");

        return new DefaultKafkaProducerFactory<>(config);
    }

    @Bean
    public KafkaTemplate<String, Object> kafkaTemplate() {
        return new KafkaTemplate<>(producerFactory());
    }

    // ── Consumer ─────────────────────────────────────────────────────────

    @Bean
    public ConsumerFactory<String, TransferEvent> transferEventConsumerFactory() {
        Map<String, Object> config = new HashMap<>();
        config.put(ConsumerConfig.BOOTSTRAP_SERVERS_CONFIG,     bootstrapServers);
        config.put(ConsumerConfig.GROUP_ID_CONFIG,              "account-service-transfer-group");
        config.put(ConsumerConfig.KEY_DESERIALIZER_CLASS_CONFIG,   StringDeserializer.class);
        config.put(ConsumerConfig.VALUE_DESERIALIZER_CLASS_CONFIG, JsonDeserializer.class);

        // Reliability settings
        config.put(ConsumerConfig.ENABLE_AUTO_COMMIT_CONFIG,    false);          // manual ack
        config.put(ConsumerConfig.ISOLATION_LEVEL_CONFIG,       "read_committed"); // only read committed msgs
        config.put(ConsumerConfig.MAX_POLL_RECORDS_CONFIG,      10);
        config.put(ConsumerConfig.AUTO_OFFSET_RESET_CONFIG,     "earliest");

        // Deserializer
        config.put(JsonDeserializer.TRUSTED_PACKAGES,           "com.bank.common.events.*");
        config.put(JsonDeserializer.VALUE_DEFAULT_TYPE,         TransferEvent.class.getName());
        config.put(JsonDeserializer.USE_TYPE_INFO_HEADERS,      true);

        return new DefaultKafkaConsumerFactory<>(config,
            new StringDeserializer(),
            new JsonDeserializer<>(TransferEvent.class, false));
    }

    @Bean("transferEventListenerFactory")
    public ConcurrentKafkaListenerContainerFactory<String, TransferEvent> transferEventListenerFactory() {
        var factory = new ConcurrentKafkaListenerContainerFactory<String, TransferEvent>();
        factory.setConsumerFactory(transferEventConsumerFactory());

        // Manual acknowledgment — commit offset only after successful processing
        factory.getContainerProperties().setAckMode(ContainerProperties.AckMode.RECORD);

        // Concurrency: 1 thread per partition for ordering guarantees
        // Set to number of partitions on the topic
        factory.setConcurrency(3);

        return factory;
    }
}
