package com.bank.account.domain.model;

public enum AccountStatus {
    ACTIVE,   // Normal operating state
    FROZEN,   // Temporarily suspended (e.g. fraud detection, court order)
    CLOSED    // Permanently closed — terminal state, no transitions out
}
