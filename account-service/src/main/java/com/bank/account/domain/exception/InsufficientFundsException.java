package com.bank.account.domain.exception;

import com.bank.account.domain.model.Money;

public class InsufficientFundsException extends DomainException {
    public InsufficientFundsException(String accountId, Money requested, Money available) {
        super("Insufficient funds on account %s. Requested: %s, Available: %s"
                .formatted(accountId, requested, available));
    }
}
