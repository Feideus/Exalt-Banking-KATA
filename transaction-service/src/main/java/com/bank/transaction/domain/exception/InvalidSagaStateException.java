package com.bank.transaction.domain.exception;

import com.bank.transaction.domain.model.SagaStatus;

public class InvalidSagaStateException extends RuntimeException {
    public InvalidSagaStateException(String transferId, SagaStatus current, SagaStatus expected) {
        super("Invalid saga transition for transfer %s: current=%s, expected=%s"
                .formatted(transferId, current, expected));
    }
}
