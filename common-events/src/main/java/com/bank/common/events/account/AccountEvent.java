package com.bank.common.events.account;

import com.bank.common.events.DomainEvent;
import com.fasterxml.jackson.annotation.JsonSubTypes;
import com.fasterxml.jackson.annotation.JsonTypeInfo;
import lombok.Builder;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Sealed interface hierarchy for all Account-related events.
 * Sealed classes (Java 17+) give us exhaustive pattern matching
 * and enforce a closed event hierarchy — crucial in banking for auditability.
 */
@JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "eventType")
@JsonSubTypes({
    @JsonSubTypes.Type(value = AccountEvent.AccountCreated.class,  name = "ACCOUNT_CREATED"),
    @JsonSubTypes.Type(value = AccountEvent.MoneyDeposited.class,  name = "MONEY_DEPOSITED"),
    @JsonSubTypes.Type(value = AccountEvent.MoneyWithdrawn.class,  name = "MONEY_WITHDRAWN"),
    @JsonSubTypes.Type(value = AccountEvent.AccountFrozen.class,   name = "ACCOUNT_FROZEN"),
    @JsonSubTypes.Type(value = AccountEvent.AccountClosed.class,   name = "ACCOUNT_CLOSED"),
})
public sealed interface AccountEvent extends DomainEvent
        permits AccountEvent.AccountCreated,
                AccountEvent.MoneyDeposited,
                AccountEvent.MoneyWithdrawn,
                AccountEvent.AccountFrozen,
                AccountEvent.AccountClosed {

    // ------------------------------------------------------------------ //
    //  Account Created
    // ------------------------------------------------------------------ //
    @Builder
    record AccountCreated(
            UUID eventId,
            String aggregateId,      // accountId
            String ownerId,
            String accountType,
            BigDecimal initialBalance,
            String currency,
            Instant occurredAt
    ) implements AccountEvent {
        @Override public String eventType()    { return "ACCOUNT_CREATED"; }
        @Override public int    eventVersion() { return 1; }
    }

    // ------------------------------------------------------------------ //
    //  Money Deposited
    // ------------------------------------------------------------------ //
    @Builder
    record MoneyDeposited(
            UUID eventId,
            String aggregateId,
            BigDecimal amount,
            BigDecimal balanceAfter,
            String currency,
            String transactionId,    // idempotency reference
            String description,
            Instant occurredAt
    ) implements AccountEvent {
        @Override public String eventType()    { return "MONEY_DEPOSITED"; }
        @Override public int    eventVersion() { return 1; }
    }

    // ------------------------------------------------------------------ //
    //  Money Withdrawn
    // ------------------------------------------------------------------ //
    @Builder
    record MoneyWithdrawn(
            UUID eventId,
            String aggregateId,
            BigDecimal amount,
            BigDecimal balanceAfter,
            String currency,
            String transactionId,
            String description,
            Instant occurredAt
    ) implements AccountEvent {
        @Override public String eventType()    { return "MONEY_WITHDRAWN"; }
        @Override public int    eventVersion() { return 1; }
    }

    // ------------------------------------------------------------------ //
    //  Account Frozen (e.g. fraud detection)
    // ------------------------------------------------------------------ //
    @Builder
    record AccountFrozen(
            UUID eventId,
            String aggregateId,
            String reason,
            String frozenBy,
            Instant occurredAt
    ) implements AccountEvent {
        @Override public String eventType()    { return "ACCOUNT_FROZEN"; }
        @Override public int    eventVersion() { return 1; }
    }

    // ------------------------------------------------------------------ //
    //  Account Closed
    // ------------------------------------------------------------------ //
    @Builder
    record AccountClosed(
            UUID eventId,
            String aggregateId,
            String reason,
            Instant occurredAt
    ) implements AccountEvent {
        @Override public String eventType()    { return "ACCOUNT_CLOSED"; }
        @Override public int    eventVersion() { return 1; }
    }
}
