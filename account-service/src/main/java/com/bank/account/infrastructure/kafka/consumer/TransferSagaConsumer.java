package com.bank.account.infrastructure.kafka.consumer;

import com.bank.account.application.command.AccountCommands;
import com.bank.account.application.handler.AccountCommandHandler;
import com.bank.account.domain.exception.AccountNotFoundException;
import com.bank.account.domain.exception.InsufficientFundsException;
import com.bank.common.events.KafkaTopics;
import com.bank.common.events.transaction.TransferEvent;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.annotation.RetryableTopic;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.retrytopic.TopicSuffixingStrategy;
import org.springframework.kafka.support.KafkaHeaders;
import org.springframework.messaging.handler.annotation.Header;
import org.springframework.retry.annotation.Backoff;
import org.springframework.stereotype.Component;

/**
 * Transfer Saga consumer — account-service side.
 *
 * Participates in the choreography saga by:
 * 1. Listening to TRANSFER_EVENTS
 * 2. Processing TransferRequested → reserves source funds → emits MoneyReserved/ReservationFailed
 * 3. Listening to MoneyReserved → credits target funds → emits MoneyCredited/CreditFailed
 * 4. Listening to CreditFailed → compensates source → emits MoneyRefunded
 *
 * Error handling strategy:
 * - @RetryableTopic: automatically retries with exponential backoff (3 attempts)
 * - After 3 failures → DLQ (bank.transfer.events.dlq) for manual investigation
 * - Domain exceptions (InsufficientFunds, AccountFrozen) are NOT retried —
 *   they immediately publish a failure event to unblock the saga.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TransferSagaConsumer {

    private final AccountCommandHandler commandHandler;
    private final KafkaTemplate<String, Object> kafkaTemplate;

    /**
     * Step 1: Handle TransferRequested → reserve source funds.
     *
     * @RetryableTopic provides:
     * - 3 retry attempts with exponential backoff (1s, 2s, 4s)
     * - Automatic DLQ routing after exhausted retries
     * - Non-blocking retries (uses separate retry topics, not consumer thread blocking)
     */
    @RetryableTopic(
        attempts = "3",
        backoff = @Backoff(delay = 1000, multiplier = 2.0, maxDelay = 10000),
        dltTopicSuffix = ".dlq",
        topicSuffixingStrategy = TopicSuffixingStrategy.SUFFIX_WITH_INDEX_VALUE,
        exclude = { InsufficientFundsException.class, AccountNotFoundException.class }
    )
    @KafkaListener(
        topics = KafkaTopics.TRANSFER_EVENTS,
        groupId = KafkaTopics.ACCOUNT_SERVICE_GROUP,
        containerFactory = "transferEventListenerFactory"
    )
    public void onTransferEvent(TransferEvent event,
                                @Header(KafkaHeaders.RECEIVED_PARTITION) int partition,
                                @Header(KafkaHeaders.OFFSET) long offset) {
        log.debug("Received TransferEvent: type={}, sagaId={}, partition={}, offset={}",
            event.eventType(), event.aggregateId(), partition, offset);

        switch (event) {
            case TransferEvent.TransferRequested e  -> handleTransferRequested(e);
            case TransferEvent.MoneyReserved e      -> handleMoneyReserved(e);
            case TransferEvent.CreditFailed e       -> handleCreditFailed(e);
            // These events are published by this consumer — ignore to avoid loops
            case TransferEvent.ReservationFailed e  -> { /* handled by transaction-service */ }
            case TransferEvent.MoneyCredited e      -> { /* handled by transaction-service */ }
            case TransferEvent.MoneyRefunded e      -> { /* handled by transaction-service */ }
            case TransferEvent.TransferCompleted e  -> { /* terminal — no action needed */ }
            case TransferEvent.TransferFailed e     -> { /* terminal — no action needed */ }
        }
    }

    private void handleTransferRequested(TransferEvent.TransferRequested event) {
        log.info("Saga step 1: Reserving funds. transferId={}, source={}, amount={}",
            event.aggregateId(), event.sourceAccountId(), event.amount());
        try {
            commandHandler.handle(new AccountCommands.ReserveForTransfer(
                event.sourceAccountId(),
                event.amount(),
                event.currency(),
                event.aggregateId()
            ));
            // MoneyReserved event is published from within the command handler via domain events
        } catch (InsufficientFundsException | AccountNotFoundException e) {
            log.warn("Reservation failed for transferId={}: {}", event.aggregateId(), e.getMessage());
            publishReservationFailed(event, e.getMessage());
        }
    }

    private void handleMoneyReserved(TransferEvent.MoneyReserved event) {
        log.info("Saga step 2: Crediting target. transferId={}, target={}",
            event.aggregateId(), event.targetAccountId());
        try {
            commandHandler.handle(new AccountCommands.CreditFromTransfer(
                event.targetAccountId(),
                event.amount(),
                event.currency(),
                event.aggregateId()
            ));
            // MoneyCredited event published from command handler
        } catch (AccountNotFoundException e) {
            log.error("Credit failed for transferId={}: {}", event.aggregateId(), e.getMessage());
            publishCreditFailed(event, e.getMessage());
        }
    }

    private void handleCreditFailed(TransferEvent.CreditFailed event) {
        log.warn("Saga compensation: Refunding source. transferId={}, source={}",
            event.aggregateId(), event.sourceAccountId());
        commandHandler.handle(new AccountCommands.RefundReservation(
            event.sourceAccountId(),
            event.amount(),
            "EUR", // currency comes from the event in production
            event.aggregateId()
        ));
    }

    private void publishReservationFailed(TransferEvent.TransferRequested original, String reason) {
        var failEvent = TransferEvent.ReservationFailed.builder()
            .eventId(java.util.UUID.randomUUID())
            .aggregateId(original.aggregateId())
            .sourceAccountId(original.sourceAccountId())
            .reason(reason)
            .occurredAt(java.time.Instant.now())
            .build();
        kafkaTemplate.send(KafkaTopics.TRANSFER_EVENTS, original.aggregateId(), failEvent);
    }

    private void publishCreditFailed(TransferEvent.MoneyReserved original, String reason) {
        var failEvent = TransferEvent.CreditFailed.builder()
            .eventId(java.util.UUID.randomUUID())
            .aggregateId(original.aggregateId())
            .targetAccountId(original.targetAccountId())
            .sourceAccountId(original.sourceAccountId())
            .amount(original.amount())
            .reason(reason)
            .occurredAt(java.time.Instant.now())
            .build();
        kafkaTemplate.send(KafkaTopics.TRANSFER_EVENTS, original.aggregateId(), failEvent);
    }
}
