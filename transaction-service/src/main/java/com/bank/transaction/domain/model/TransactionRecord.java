package com.bank.transaction.domain.model;

import lombok.Builder;
import lombok.Getter;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * TransactionRecord — immutable ledger entry.
 *
 * In double-entry bookkeeping, every transfer creates TWO records:
 * one debit (source) and one credit (target).
 * This gives a complete audit trail per account.
 */
@Getter
@Builder
public class TransactionRecord {

    private final String id;
    private final String accountId;
    private final TransactionType type;
    private final BigDecimal amount;
    private final BigDecimal balanceAfter;
    private final String currency;
    private final String referenceId;     // transactionId or transferId
    private final String counterpartyAccountId; // for transfers
    private final String description;
    private final TransactionStatus status;
    private final Instant occurredAt;

    public static TransactionRecord deposit(String accountId, BigDecimal amount,
                                             BigDecimal balanceAfter, String currency,
                                             String transactionId, String description) {
        return TransactionRecord.builder()
            .id(UUID.randomUUID().toString())
            .accountId(accountId)
            .type(TransactionType.DEPOSIT)
            .amount(amount)
            .balanceAfter(balanceAfter)
            .currency(currency)
            .referenceId(transactionId)
            .description(description)
            .status(TransactionStatus.COMPLETED)
            .occurredAt(Instant.now())
            .build();
    }

    public static TransactionRecord withdrawal(String accountId, BigDecimal amount,
                                                BigDecimal balanceAfter, String currency,
                                                String transactionId, String description) {
        return TransactionRecord.builder()
            .id(UUID.randomUUID().toString())
            .accountId(accountId)
            .type(TransactionType.WITHDRAWAL)
            .amount(amount.negate())      // withdrawals are negative in ledger
            .balanceAfter(balanceAfter)
            .currency(currency)
            .referenceId(transactionId)
            .description(description)
            .status(TransactionStatus.COMPLETED)
            .occurredAt(Instant.now())
            .build();
    }

    public static TransactionRecord transferDebit(String sourceAccountId, String targetAccountId,
                                                   BigDecimal amount, BigDecimal balanceAfter,
                                                   String currency, String transferId) {
        return TransactionRecord.builder()
            .id(UUID.randomUUID().toString())
            .accountId(sourceAccountId)
            .counterpartyAccountId(targetAccountId)
            .type(TransactionType.TRANSFER_DEBIT)
            .amount(amount.negate())
            .balanceAfter(balanceAfter)
            .currency(currency)
            .referenceId(transferId)
            .status(TransactionStatus.COMPLETED)
            .occurredAt(Instant.now())
            .build();
    }

    public static TransactionRecord transferCredit(String targetAccountId, String sourceAccountId,
                                                    BigDecimal amount, BigDecimal balanceAfter,
                                                    String currency, String transferId) {
        return TransactionRecord.builder()
            .id(UUID.randomUUID().toString())
            .accountId(targetAccountId)
            .counterpartyAccountId(sourceAccountId)
            .type(TransactionType.TRANSFER_CREDIT)
            .amount(amount)
            .balanceAfter(balanceAfter)
            .currency(currency)
            .referenceId(transferId)
            .status(TransactionStatus.COMPLETED)
            .occurredAt(Instant.now())
            .build();
    }
}
