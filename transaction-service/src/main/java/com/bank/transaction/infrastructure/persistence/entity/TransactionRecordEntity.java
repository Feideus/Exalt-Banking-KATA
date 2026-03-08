package com.bank.transaction.infrastructure.persistence.entity;

import com.bank.transaction.domain.model.TransactionStatus;
import com.bank.transaction.domain.model.TransactionType;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "transaction_records", indexes = {
    @Index(name = "idx_tx_account_id",   columnList = "account_id, occurred_at"),
    @Index(name = "idx_tx_reference_id", columnList = "reference_id")
})
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class TransactionRecordEntity {

    @Id
    @Column(name = "id")
    private String id;

    @Column(name = "account_id", nullable = false)
    private String accountId;

    @Column(name = "counterparty_account_id")
    private String counterpartyAccountId;

    @Enumerated(EnumType.STRING)
    @Column(name = "type", nullable = false)
    private TransactionType type;

    /** Positive = credit, Negative = debit (signed amount) */
    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "balance_after", nullable = false, precision = 19, scale = 2)
    private BigDecimal balanceAfter;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "reference_id")
    private String referenceId;  // transactionId or transferId

    @Column(name = "description")
    private String description;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private TransactionStatus status;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;
}
