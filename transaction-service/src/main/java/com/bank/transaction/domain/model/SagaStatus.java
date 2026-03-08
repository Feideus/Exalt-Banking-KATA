package com.bank.transaction.domain.model;

public enum SagaStatus {
    INITIATED,           // Transfer request received
    FUNDS_RESERVED,      // Source account debited
    FUNDS_CREDITED,      // Target account credited (= COMPLETED)
    RESERVATION_FAILED,  // Source debit failed (terminal — no compensation needed)
    CREDIT_FAILED,       // Target credit failed — compensation in progress
    REFUNDING,           // Compensating transaction in progress
    FAILED               // Compensation complete — money back to source (terminal)
}
