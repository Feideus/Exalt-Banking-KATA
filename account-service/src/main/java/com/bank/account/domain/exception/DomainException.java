package com.bank.account.domain.exception;

/** Base class for all domain-level exceptions. Unchecked by design. */
public abstract class DomainException extends RuntimeException {
    protected DomainException(String message) { super(message); }
    protected DomainException(String message, Throwable cause) { super(message, cause); }
}
