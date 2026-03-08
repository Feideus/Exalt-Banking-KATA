package com.bank.account.infrastructure.persistence.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.Instant;

/**
 * Idempotency table — stores processed transaction IDs.
 *
 * When Kafka delivers a message at-least-once, we must ensure that
 * re-processing the same message has no side effects.
 *
 * Before processing any financial operation, we:
 * 1. Check if transactionId exists in this table
 * 2. If yes → skip (already processed)
 * 3. If no → process + insert into this table (same DB transaction)
 *
 * This is safe because the insert is inside the same @Transactional block
 * as the balance update. If the transaction rolls back, the idempotency
 * record is also rolled back.
 */
@Entity
@Table(
    name = "processed_transactions",
    indexes = {
        @Index(name = "idx_processed_tx_account", columnList = "account_id")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProcessedTransactionEntity {

    @Id
    @Column(name = "transaction_id", length = 100)
    private String transactionId;  // unique idempotency key

    @Column(name = "account_id", nullable = false)
    private String accountId;

    @Column(name = "processed_at", nullable = false)
    private Instant processedAt;
}
