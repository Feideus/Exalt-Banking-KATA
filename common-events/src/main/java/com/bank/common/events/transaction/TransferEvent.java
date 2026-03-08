package com.bank.common.events.transaction;

import com.bank.common.events.DomainEvent;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Transfer Saga Events - choreography-based distributed transaction.
 *
 * The Saga flow:
 *  1. TransferRequested       → published by account-service REST handler
 *  2. MoneyReserved           → published by account-service (debit source, hold funds)
 *     OR ReservationFailed    → compensate (nothing to undo yet)
 *  3. MoneyCredited           → published by account-service (credit target)
 *     OR CreditFailed         → compensate (refund source via MoneyRefunded)
 *  4. TransferCompleted       → final success event (notifications, audit)
 *     OR TransferFailed       → final failure event
 *
 * This choreography avoids a central orchestrator and keeps services loosely coupled.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "eventType")
@JsonSubTypes({
    @JsonSubTypes.Type(value = TransferEvent.TransferRequested.class,    name = "TRANSFER_REQUESTED"),
    @JsonSubTypes.Type(value = TransferEvent.MoneyReserved.class,        name = "MONEY_RESERVED"),
    @JsonSubTypes.Type(value = TransferEvent.ReservationFailed.class,    name = "RESERVATION_FAILED"),
    @JsonSubTypes.Type(value = TransferEvent.MoneyCredited.class,        name = "MONEY_CREDITED"),
    @JsonSubTypes.Type(value = TransferEvent.CreditFailed.class,         name = "CREDIT_FAILED"),
    @JsonSubTypes.Type(value = TransferEvent.MoneyRefunded.class,        name = "MONEY_REFUNDED"),
    @JsonSubTypes.Type(value = TransferEvent.TransferCompleted.class,    name = "TRANSFER_COMPLETED"),
    @JsonSubTypes.Type(value = TransferEvent.TransferFailed.class,       name = "TRANSFER_FAILED"),
})
public sealed interface TransferEvent extends DomainEvent
        permits TransferEvent.TransferRequested,
                TransferEvent.MoneyReserved,
                TransferEvent.ReservationFailed,
                TransferEvent.MoneyCredited,
                TransferEvent.CreditFailed,
                TransferEvent.MoneyRefunded,
                TransferEvent.TransferCompleted,
                TransferEvent.TransferFailed {

    @Builder
    record TransferRequested(
            UUID eventId,
            String aggregateId,      // transferId (saga correlation ID)
            String sourceAccountId,
            String targetAccountId,
            BigDecimal amount,
            String currency,
            String description,
            String idempotencyKey,   // client-provided for deduplication
            Instant occurredAt
    ) implements TransferEvent {
        @Override public String eventType()    { return "TRANSFER_REQUESTED"; }
        @Override public int    eventVersion() { return 1; }
    }

    @Builder
    record MoneyReserved(
            UUID eventId,
            String aggregateId,       // transferId
            String sourceAccountId,
            String targetAccountId,
            BigDecimal amount,
            String currency,
            BigDecimal sourceBalanceAfterReservation,
            Instant occurredAt
    ) implements TransferEvent {
        @Override public String eventType()    { return "MONEY_RESERVED"; }
        @Override public int    eventVersion() { return 1; }
    }

    @Builder
    record ReservationFailed(
            UUID eventId,
            String aggregateId,       // transferId
            String sourceAccountId,
            String reason,
            Instant occurredAt
    ) implements TransferEvent {
        @Override public String eventType()    { return "RESERVATION_FAILED"; }
        @Override public int    eventVersion() { return 1; }
    }

    @Builder
    record MoneyCredited(
            UUID eventId,
            String aggregateId,
            String targetAccountId,
            BigDecimal amount,
            String currency,
            BigDecimal targetBalanceAfterCredit,
            Instant occurredAt
    ) implements TransferEvent {
        @Override public String eventType()    { return "MONEY_CREDITED"; }
        @Override public int    eventVersion() { return 1; }
    }

    @Builder
    record CreditFailed(
            UUID eventId,
            String aggregateId,
            String targetAccountId,
            String sourceAccountId,  // needed for compensation
            BigDecimal amount,
            String reason,
            Instant occurredAt
    ) implements TransferEvent {
        @Override public String eventType()    { return "CREDIT_FAILED"; }
        @Override public int    eventVersion() { return 1; }
    }

    @Builder
    record MoneyRefunded(
            UUID eventId,
            String aggregateId,
            String sourceAccountId,
            BigDecimal amount,
            String currency,
            Instant occurredAt
    ) implements TransferEvent {
        @Override public String eventType()    { return "MONEY_REFUNDED"; }
        @Override public int    eventVersion() { return 1; }
    }

    @Builder
    record TransferCompleted(
            UUID eventId,
            String aggregateId,
            String sourceAccountId,
            String targetAccountId,
            BigDecimal amount,
            String currency,
            Instant occurredAt
    ) implements TransferEvent {
        @Override public String eventType()    { return "TRANSFER_COMPLETED"; }
        @Override public int    eventVersion() { return 1; }
    }

    @Builder
    record TransferFailed(
            UUID eventId,
            String aggregateId,
            String sourceAccountId,
            String targetAccountId,
            BigDecimal amount,
            String reason,
            Instant occurredAt
    ) implements TransferEvent {
        @Override public String eventType()    { return "TRANSFER_FAILED"; }
        @Override public int    eventVersion() { return 1; }
    }
}
