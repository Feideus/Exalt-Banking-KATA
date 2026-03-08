package com.bank.transaction.domain.model;

public enum TransactionType {
    DEPOSIT,
    WITHDRAWAL,
    TRANSFER_DEBIT,    // Outgoing transfer leg
    TRANSFER_CREDIT,   // Incoming transfer leg
    REFUND,            // Saga compensation
    FEE,               // Bank charges
    INTEREST           // Interest payment
}
