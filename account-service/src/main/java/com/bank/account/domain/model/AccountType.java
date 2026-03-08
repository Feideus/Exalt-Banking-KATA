package com.bank.account.domain.model;

public enum AccountType {
    CHECKING,    // Standard checking account
    SAVINGS,     // Savings account (may have withdrawal limits)
    BUSINESS,    // Business/corporate account
    INVESTMENT   // Investment account (read-only balance from this service)
}
