package com.bank.account.domain.model;

import java.util.UUID;

/**
 * Strongly-typed Account identifier.
 * Using a record wrapping UUID avoids primitive obsession
 * and prevents passing a raw UUID where an AccountId is expected.
 */
public record AccountId(UUID value) {
    public AccountId {
        if (value == null) throw new IllegalArgumentException("AccountId cannot be null");
    }

    public static AccountId of(String uuid) {
        return new AccountId(UUID.fromString(uuid));
    }

    @Override
    public String toString() {
        return value.toString();
    }
}
