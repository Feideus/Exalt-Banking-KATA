package com.bank.transaction.domain.model;

import com.bank.transaction.domain.exception.InvalidSagaStateException;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Transfer Saga — aggregate root tracking the state of a distributed transfer.
 *
 * The saga acts as the single source of truth for a transfer's lifecycle.
 * It enforces valid state transitions and prevents illegal operations.
 *
 * State machine:
 *
 *   INITIATED
 *       │
 *       ▼
 *   FUNDS_RESERVED ────────────► RESERVATION_FAILED (terminal)
 *       │
 *       ▼
 *   FUNDS_CREDITED ────────────► CREDIT_FAILED
 *       │                              │
 *       ▼                              ▼
 *   COMPLETED (terminal)         REFUNDING
 *                                      │
 *                                      ▼
 *                                FAILED (terminal)
 *
 * This class is persisted by the transaction-service to track saga state.
 * It is NOT shared with account-service (bounded context isolation).
 */
@Getter
public class TransferSaga {

    private final String transferId;           // saga correlation ID
    private final String sourceAccountId;
    private final String targetAccountId;
    private final BigDecimal amount;
    private final String currency;
    private final String description;
    private final String idempotencyKey;
    private SagaStatus status;
    private String failureReason;
    private final Instant createdAt;
    private Instant updatedAt;
    private Instant completedAt;

    // ── Factory ─────────────────────────────────────────────────────────
    public static TransferSaga initiate(String sourceAccountId, String targetAccountId,
                                         BigDecimal amount, String currency,
                                         String description, String idempotencyKey) {
        return new TransferSaga(
            UUID.randomUUID().toString(),
            sourceAccountId,
            targetAccountId,
            amount,
            currency,
            description,
            idempotencyKey,
            SagaStatus.INITIATED,
            Instant.now()
        );
    }

    private TransferSaga(String transferId, String sourceAccountId, String targetAccountId,
                          BigDecimal amount, String currency, String description,
                          String idempotencyKey, SagaStatus status, Instant createdAt) {
        this.transferId      = transferId;
        this.sourceAccountId = sourceAccountId;
        this.targetAccountId = targetAccountId;
        this.amount          = amount;
        this.currency        = currency;
        this.description     = description;
        this.idempotencyKey  = idempotencyKey;
        this.status          = status;
        this.createdAt       = createdAt;
        this.updatedAt       = createdAt;
    }

    // ── State Transitions ────────────────────────────────────────────────

    public void markFundsReserved() {
        assertStatus(SagaStatus.INITIATED);
        transition(SagaStatus.FUNDS_RESERVED);
    }

    public void markReservationFailed(String reason) {
        assertStatus(SagaStatus.INITIATED);
        this.failureReason = reason;
        transition(SagaStatus.RESERVATION_FAILED);
        this.completedAt = Instant.now();
    }

    public void markFundsCredited() {
        assertStatus(SagaStatus.FUNDS_RESERVED);
        transition(SagaStatus.FUNDS_CREDITED);
        this.completedAt = Instant.now();
    }

    public void markCreditFailed(String reason) {
        assertStatus(SagaStatus.FUNDS_RESERVED);
        this.failureReason = reason;
        transition(SagaStatus.CREDIT_FAILED);
    }

    public void markRefunding() {
        assertStatus(SagaStatus.CREDIT_FAILED);
        transition(SagaStatus.REFUNDING);
    }

    public void markFailed() {
        if (status != SagaStatus.REFUNDING && status != SagaStatus.CREDIT_FAILED) {
            throw new InvalidSagaStateException(transferId, status, SagaStatus.FAILED);
        }
        transition(SagaStatus.FAILED);
        this.completedAt = Instant.now();
    }

    public boolean isTerminal() {
        return status == SagaStatus.FUNDS_CREDITED    // = COMPLETED
            || status == SagaStatus.RESERVATION_FAILED
            || status == SagaStatus.FAILED;
    }

    // ── Helpers ──────────────────────────────────────────────────────────
    private void transition(SagaStatus newStatus) {
        this.status    = newStatus;
        this.updatedAt = Instant.now();
    }

    private void assertStatus(SagaStatus expected) {
        if (this.status != expected) {
            throw new InvalidSagaStateException(transferId, status, expected);
        }
    }
}
