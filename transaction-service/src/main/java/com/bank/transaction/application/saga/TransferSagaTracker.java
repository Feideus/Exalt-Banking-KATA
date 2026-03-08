package com.bank.transaction.application.saga;

import com.bank.common.events.KafkaTopics;
import com.bank.common.events.account.AccountEvent;
import com.bank.common.events.transaction.TransferEvent;
import com.bank.transaction.domain.model.*;
import com.bank.transaction.infrastructure.persistence.repository.SagaJpaRepository;
import com.bank.transaction.infrastructure.persistence.repository.TransactionRecordJpaRepository;
import com.bank.transaction.infrastructure.persistence.entity.SagaJpaEntity;
import com.bank.transaction.infrastructure.persistence.entity.TransactionRecordEntity;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

/**
 * Saga State Tracker — the "coordinator" of the choreography saga.
 *
 * This service listens to ALL transfer events and:
 * 1. Updates the saga state machine
 * 2. Records transaction history (double-entry ledger entries)
 * 3. Provides the query endpoint for transfer status
 *
 * It does NOT perform any account operations — that's account-service's job.
 * It is the "observer" of the saga, maintaining consistency of the read model.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TransferSagaTracker {

    private final SagaJpaRepository            sagaRepository;
    private final TransactionRecordJpaRepository txRepository;

    // ── Listen to Transfer Events ────────────────────────────────────────

    @Transactional
    @KafkaListener(
        topics = KafkaTopics.TRANSFER_EVENTS,
        groupId = KafkaTopics.TRANSACTION_SERVICE_GROUP,
        containerFactory = "transferEventListenerFactory"
    )
    public void onTransferEvent(TransferEvent event) {
        log.debug("SagaTracker received: type={}, sagaId={}", event.eventType(), event.aggregateId());

        switch (event) {
            case TransferEvent.TransferRequested e   -> onTransferRequested(e);
            case TransferEvent.MoneyReserved e       -> onMoneyReserved(e);
            case TransferEvent.ReservationFailed e   -> onReservationFailed(e);
            case TransferEvent.MoneyCredited e       -> onMoneyCredited(e);
            case TransferEvent.CreditFailed e        -> onCreditFailed(e);
            case TransferEvent.MoneyRefunded e       -> onMoneyRefunded(e);
            case TransferEvent.TransferCompleted e   -> { /* already tracked via MoneyCredited */ }
            case TransferEvent.TransferFailed e      -> { /* already tracked via MoneyRefunded */ }
        }
    }

    // ── Listen to Account Events (for deposit/withdrawal history) ────────

    @Transactional
    @KafkaListener(
        topics = KafkaTopics.ACCOUNT_EVENTS,
        groupId = KafkaTopics.TRANSACTION_SERVICE_GROUP,
        containerFactory = "accountEventListenerFactory"
    )
    public void onAccountEvent(AccountEvent event) {
        switch (event) {
            case AccountEvent.MoneyDeposited e  -> recordDeposit(e);
            case AccountEvent.MoneyWithdrawn e  -> recordWithdrawal(e);
            default -> { /* other account events don't generate transaction records */ }
        }
    }

    // ── Event Handlers ───────────────────────────────────────────────────

    private void onTransferRequested(TransferEvent.TransferRequested e) {
        // Create the saga tracking record
        var saga = SagaJpaEntity.builder()
            .transferId(e.aggregateId())
            .sourceAccountId(e.sourceAccountId())
            .targetAccountId(e.targetAccountId())
            .amount(e.amount())
            .currency(e.currency())
            .description(e.description())
            .idempotencyKey(e.idempotencyKey())
            .status(SagaStatus.INITIATED)
            .createdAt(e.occurredAt())
            .updatedAt(e.occurredAt())
            .build();
        sagaRepository.save(saga);
        log.info("Saga initiated: transferId={}", e.aggregateId());
    }

    private void onMoneyReserved(TransferEvent.MoneyReserved e) {
        sagaRepository.findById(e.aggregateId()).ifPresent(saga -> {
            saga.setStatus(SagaStatus.FUNDS_RESERVED);
            saga.setUpdatedAt(Instant.now());
            sagaRepository.save(saga);

            // Record the debit side of the transfer
            txRepository.save(TransactionRecordEntity.builder()
                .id(UUID.randomUUID().toString())
                .accountId(e.sourceAccountId())
                .counterpartyAccountId(e.targetAccountId())
                .type(TransactionType.TRANSFER_DEBIT)
                .amount(e.amount().negate())
                .balanceAfter(e.sourceBalanceAfterReservation())
                .currency(e.currency())
                .referenceId(e.aggregateId())
                .status(TransactionStatus.PENDING)       // pending until credit confirms
                .occurredAt(e.occurredAt())
                .build());
        });
    }

    private void onReservationFailed(TransferEvent.ReservationFailed e) {
        sagaRepository.findById(e.aggregateId()).ifPresent(saga -> {
            saga.setStatus(SagaStatus.RESERVATION_FAILED);
            saga.setFailureReason(e.reason());
            saga.setUpdatedAt(Instant.now());
            saga.setCompletedAt(Instant.now());
            sagaRepository.save(saga);
            log.warn("Saga reservation failed: transferId={}, reason={}", e.aggregateId(), e.reason());
        });
    }

    private void onMoneyCredited(TransferEvent.MoneyCredited e) {
        sagaRepository.findById(e.aggregateId()).ifPresent(saga -> {
            saga.setStatus(SagaStatus.FUNDS_CREDITED);
            saga.setUpdatedAt(Instant.now());
            saga.setCompletedAt(Instant.now());
            sagaRepository.save(saga);

            // Mark the debit record as COMPLETED
            txRepository.findByReferenceIdAndAccountId(e.aggregateId(), saga.getSourceAccountId())
                .ifPresent(tx -> {
                    tx.setStatus(TransactionStatus.COMPLETED);
                    txRepository.save(tx);
                });

            // Record the credit side
            txRepository.save(TransactionRecordEntity.builder()
                .id(UUID.randomUUID().toString())
                .accountId(e.targetAccountId())
                .counterpartyAccountId(saga.getSourceAccountId())
                .type(TransactionType.TRANSFER_CREDIT)
                .amount(e.amount())
                .balanceAfter(e.targetBalanceAfterCredit())
                .currency(e.currency())
                .referenceId(e.aggregateId())
                .status(TransactionStatus.COMPLETED)
                .occurredAt(e.occurredAt())
                .build());

            log.info("Transfer completed: transferId={}", e.aggregateId());
        });
    }

    private void onCreditFailed(TransferEvent.CreditFailed e) {
        sagaRepository.findById(e.aggregateId()).ifPresent(saga -> {
            saga.setStatus(SagaStatus.CREDIT_FAILED);
            saga.setFailureReason(e.reason());
            saga.setUpdatedAt(Instant.now());
            sagaRepository.save(saga);
            log.error("Transfer credit failed, compensation in progress: transferId={}", e.aggregateId());
        });
    }

    private void onMoneyRefunded(TransferEvent.MoneyRefunded e) {
        sagaRepository.findById(e.aggregateId()).ifPresent(saga -> {
            saga.setStatus(SagaStatus.FAILED);
            saga.setUpdatedAt(Instant.now());
            saga.setCompletedAt(Instant.now());
            sagaRepository.save(saga);

            // Mark the pending debit as REFUNDED
            txRepository.findByReferenceIdAndAccountId(e.aggregateId(), saga.getSourceAccountId())
                .ifPresent(tx -> {
                    tx.setStatus(TransactionStatus.REFUNDED);
                    txRepository.save(tx);
                });

            log.warn("Transfer failed and refunded: transferId={}", e.aggregateId());
        });
    }

    private void recordDeposit(AccountEvent.MoneyDeposited e) {
        txRepository.save(TransactionRecordEntity.builder()
            .id(UUID.randomUUID().toString())
            .accountId(e.aggregateId())
            .type(TransactionType.DEPOSIT)
            .amount(e.amount())
            .balanceAfter(e.balanceAfter())
            .currency(e.currency())
            .referenceId(e.transactionId())
            .description(e.description())
            .status(TransactionStatus.COMPLETED)
            .occurredAt(e.occurredAt())
            .build());
    }

    private void recordWithdrawal(AccountEvent.MoneyWithdrawn e) {
        txRepository.save(TransactionRecordEntity.builder()
            .id(UUID.randomUUID().toString())
            .accountId(e.aggregateId())
            .type(TransactionType.WITHDRAWAL)
            .amount(e.amount().negate())
            .balanceAfter(e.balanceAfter())
            .currency(e.currency())
            .referenceId(e.transactionId())
            .description(e.description())
            .status(TransactionStatus.COMPLETED)
            .occurredAt(e.occurredAt())
            .build());
    }
}
