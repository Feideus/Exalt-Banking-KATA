package com.bank.common.events;

import java.time.Instant;
import java.util.UUID;

/**
 * Base interface for all domain events published to Kafka.
 * Using records in Java 21 for immutability by default.
 */
public interface DomainEvent {
    UUID eventId();
    String aggregateId();
    String eventType();
    Instant occurredAt();
    int eventVersion(); // for schema evolution
}
