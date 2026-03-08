package com.bank.account.domain.exception;

public class AccountFrozenException extends DomainException {
    public AccountFrozenException(String accountId) {
        super("Account is frozen and cannot process transactions: " + accountId);
    }
}
