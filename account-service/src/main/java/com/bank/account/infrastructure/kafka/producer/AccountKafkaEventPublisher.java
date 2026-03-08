package com.bank.account.infrastructure.kafka.producer;

import com.bank.account.application.port.AccountEventPublisher;
import com.bank.account.domain.event.AccountDomainEvent;
import com.bank.common.events.KafkaTopics;
import com.bank.common.events.account.AccountEvent;
import com.bank.common.events.transaction.TransferEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;
import org.springframework.stereotype.Component;

import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Kafka implementation of AccountEventPublisher.
 *
 * Key decisions:
 * 1. Message KEY = accountId → guarantees ordering per account within a partition.
 *    All events for the same account go to the same partition (same consumer thread).
 *
 * 2. Async send with callback — we don't block the calling thread.
 *    In production, use the Outbox pattern to guarantee delivery.
 *
 * 3. Maps internal domain events → shared Kafka DTOs.
 *    This prevents leaking domain internals into the event contract.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AccountKafkaEventPublisher implements AccountEventPublisher {

    private final KafkaTemplate<String, Object> kafkaTemplate;

    @Override
    public void publish(AccountDomainEvent domainEvent) {
        switch (domainEvent) {
            case AccountDomainEvent.AccountOpened e    -> publishAccountEvent(e.accountId(), toKafka(e));
            case AccountDomainEvent.MoneyDeposited e   -> publishAccountEvent(e.accountId(), toKafka(e));
            case AccountDomainEvent.MoneyWithdrawn e   -> publishAccountEvent(e.accountId(), toKafka(e));
            case AccountDomainEvent.FundsReserved e    -> publishTransferEvent(e.transferId(), toKafkaReserved(e));
            case AccountDomainEvent.FundsCredited e    -> publishTransferEvent(e.transferId(), toKafkaCredited(e));
            case AccountDomainEvent.FundsRefunded e    -> publishTransferEvent(e.transferId(), toKafkaRefunded(e));
            case AccountDomainEvent.AccountFrozen e    -> publishAccountEvent(e.accountId(), toKafka(e));
            case AccountDomainEvent.AccountUnfrozen e  -> { /* no external event needed */ }
            case AccountDomainEvent.AccountClosed e    -> publishAccountEvent(e.accountId(), toKafka(e));
        }
    }

    private void publishAccountEvent(String key, AccountEvent event) {
        send(KafkaTopics.ACCOUNT_EVENTS, key, event);
    }

    private void publishTransferEvent(String key, TransferEvent event) {
        send(KafkaTopics.TRANSFER_EVENTS, key, event);
    }

    private <T> void send(String topic, String key, T event) {
        CompletableFuture<SendResult<String, Object>> future =
            kafkaTemplate.send(topic, key, event);

        future.whenComplete((result, ex) -> {
            if (ex != null) {
                log.error("Failed to publish event to topic={}, key={}: {}",
                    topic, key, ex.getMessage(), ex);
                // In production: save to outbox for retry
            } else {
                log.debug("Event published: topic={}, partition={}, offset={}",
                    topic,
                    result.getRecordMetadata().partition(),
                    result.getRecordMetadata().offset());
            }
        });
    }

    // ── Domain → Kafka Event Mapping ─────────────────────────────────────

    private AccountEvent.AccountCreated toKafka(AccountDomainEvent.AccountOpened e) {
        return AccountEvent.AccountCreated.builder()
            .eventId(e.eventId())
            .aggregateId(e.accountId())
            .ownerId(e.ownerId())
            .accountType(e.accountType())
            .initialBalance(e.initialBalance().amount())
            .currency(e.initialBalance().currency().getCurrencyCode())
            .occurredAt(e.occurredAt())
            .build();
    }

    private AccountEvent.MoneyDeposited toKafka(AccountDomainEvent.MoneyDeposited e) {
        return AccountEvent.MoneyDeposited.builder()
            .eventId(e.eventId())
            .aggregateId(e.accountId())
            .amount(e.amount().amount())
            .balanceAfter(e.balanceAfter().amount())
            .currency(e.amount().currency().getCurrencyCode())
            .transactionId(e.transactionId())
            .description(e.description())
            .occurredAt(e.occurredAt())
            .build();
    }

    private AccountEvent.MoneyWithdrawn toKafka(AccountDomainEvent.MoneyWithdrawn e) {
        return AccountEvent.MoneyWithdrawn.builder()
            .eventId(e.eventId())
            .aggregateId(e.accountId())
            .amount(e.amount().amount())
            .balanceAfter(e.balanceAfter().amount())
            .currency(e.amount().currency().getCurrencyCode())
            .transactionId(e.transactionId())
            .description(e.description())
            .occurredAt(e.occurredAt())
            .build();
    }

    private TransferEvent.MoneyReserved toKafkaReserved(AccountDomainEvent.FundsReserved e) {
        return TransferEvent.MoneyReserved.builder()
            .eventId(e.eventId())
            .aggregateId(e.transferId())
            .sourceAccountId(e.accountId())
            .amount(e.amount().amount())
            .currency(e.amount().currency().getCurrencyCode())
            .sourceBalanceAfterReservation(e.balanceAfter().amount())
            .occurredAt(e.occurredAt())
            .build();
    }

    private TransferEvent.MoneyCredited toKafkaCredited(AccountDomainEvent.FundsCredited e) {
        return TransferEvent.MoneyCredited.builder()
            .eventId(e.eventId())
            .aggregateId(e.transferId())
            .targetAccountId(e.accountId())
            .amount(e.amount().amount())
            .currency(e.amount().currency().getCurrencyCode())
            .targetBalanceAfterCredit(e.balanceAfter().amount())
            .occurredAt(e.occurredAt())
            .build();
    }

    private TransferEvent.MoneyRefunded toKafkaRefunded(AccountDomainEvent.FundsRefunded e) {
        return TransferEvent.MoneyRefunded.builder()
            .eventId(e.eventId())
            .aggregateId(e.transferId())
            .sourceAccountId(e.accountId())
            .amount(e.amount().amount())
            .currency(e.amount().currency().getCurrencyCode())
            .occurredAt(e.occurredAt())
            .build();
    }

    private AccountEvent.AccountFrozen toKafka(AccountDomainEvent.AccountFrozen e) {
        return AccountEvent.AccountFrozen.builder()
            .eventId(e.eventId())
            .aggregateId(e.accountId())
            .reason(e.reason())
            .frozenBy(e.frozenBy())
            .occurredAt(e.occurredAt())
            .build();
    }

    private AccountEvent.AccountClosed toKafka(AccountDomainEvent.AccountClosed e) {
        return AccountEvent.AccountClosed.builder()
            .eventId(e.eventId())
            .aggregateId(e.accountId())
            .reason(e.reason())
            .occurredAt(e.occurredAt())
            .build();
    }
}
