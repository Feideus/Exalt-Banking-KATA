package com.bank.account.domain.event;

import com.bank.account.domain.model.Account;
import com.bank.account.domain.model.Money;

import java.time.Instant;
import java.util.UUID;

/**
 * Internal domain events raised by the Account aggregate.
 *
 * These are DIFFERENT from the Kafka events in common-events:
 * - Domain events: internal, rich objects, used within the bounded context
 * - Kafka events: serializable DTOs, shared across services
 *
 * The application layer maps domain events → Kafka events before publishing.
 * This separation allows the domain model to evolve independently of the
 * messaging contract.
 */
public sealed interface AccountDomainEvent
        permits AccountDomainEvent.AccountOpened,
                AccountDomainEvent.MoneyDeposited,
                AccountDomainEvent.MoneyWithdrawn,
                AccountDomainEvent.FundsReserved,
                AccountDomainEvent.FundsCredited,
                AccountDomainEvent.FundsRefunded,
                AccountDomainEvent.AccountFrozen,
                AccountDomainEvent.AccountUnfrozen,
                AccountDomainEvent.AccountClosed {

    UUID eventId();
    String accountId();
    Instant occurredAt();

    record AccountOpened(UUID eventId, String accountId, String ownerId,
                         String accountType, Money initialBalance,
                         Instant occurredAt) implements AccountDomainEvent {
        public static AccountOpened of(Account a) {
            return new AccountOpened(UUID.randomUUID(), a.getId().toString(),
                a.getOwnerId(), a.getAccountType().name(),
                a.getBalance(), Instant.now());
        }
    }

    record MoneyDeposited(UUID eventId, String accountId, Money amount,
                          Money balanceAfter, String transactionId,
                          String description, Instant occurredAt) implements AccountDomainEvent {
        public static MoneyDeposited of(Account a, Money amount,
                                        String txId, String desc) {
            return new MoneyDeposited(UUID.randomUUID(), a.getId().toString(),
                amount, a.getBalance(), txId, desc, Instant.now());
        }
    }

    record MoneyWithdrawn(UUID eventId, String accountId, Money amount,
                          Money balanceAfter, String transactionId,
                          String description, Instant occurredAt) implements AccountDomainEvent {
        public static MoneyWithdrawn of(Account a, Money amount,
                                        String txId, String desc) {
            return new MoneyWithdrawn(UUID.randomUUID(), a.getId().toString(),
                amount, a.getBalance(), txId, desc, Instant.now());
        }
    }

    record FundsReserved(UUID eventId, String accountId, Money amount,
                         Money balanceAfter, String transferId,
                         Instant occurredAt) implements AccountDomainEvent {
        public static FundsReserved of(Account a, Money amount, String transferId) {
            return new FundsReserved(UUID.randomUUID(), a.getId().toString(),
                amount, a.getBalance(), transferId, Instant.now());
        }
    }

    record FundsCredited(UUID eventId, String accountId, Money amount,
                         Money balanceAfter, String transferId,
                         Instant occurredAt) implements AccountDomainEvent {
        public static FundsCredited of(Account a, Money amount, String transferId) {
            return new FundsCredited(UUID.randomUUID(), a.getId().toString(),
                amount, a.getBalance(), transferId, Instant.now());
        }
    }

    record FundsRefunded(UUID eventId, String accountId, Money amount,
                         Money balanceAfter, String transferId,
                         Instant occurredAt) implements AccountDomainEvent {
        public static FundsRefunded of(Account a, Money amount, String transferId) {
            return new FundsRefunded(UUID.randomUUID(), a.getId().toString(),
                amount, a.getBalance(), transferId, Instant.now());
        }
    }

    record AccountFrozen(UUID eventId, String accountId, String reason,
                         String frozenBy, Instant occurredAt) implements AccountDomainEvent {
        public static AccountFrozen of(Account a, String reason, String frozenBy) {
            return new AccountFrozen(UUID.randomUUID(), a.getId().toString(),
                reason, frozenBy, Instant.now());
        }
    }

    record AccountUnfrozen(UUID eventId, String accountId,
                           Instant occurredAt) implements AccountDomainEvent {
        public static AccountUnfrozen of(Account a) {
            return new AccountUnfrozen(UUID.randomUUID(), a.getId().toString(), Instant.now());
        }
    }

    record AccountClosed(UUID eventId, String accountId, String reason,
                         Instant occurredAt) implements AccountDomainEvent {
        public static AccountClosed of(Account a, String reason) {
            return new AccountClosed(UUID.randomUUID(), a.getId().toString(), reason, Instant.now());
        }
    }
}
