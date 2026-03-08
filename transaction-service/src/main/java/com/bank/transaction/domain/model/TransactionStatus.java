package com.bank.transaction.domain.model;

public enum TransactionStatus {
    PENDING,    // In-progress (e.g. transfer awaiting credit)
    COMPLETED,
    FAILED,
    REFUNDED    // Compensated by saga
}
