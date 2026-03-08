package com.bank.account.interfaces.rest.dto;

import com.bank.account.domain.model.Account;
import com.fasterxml.jackson.annotation.JsonInclude;

import java.math.BigDecimal;
import java.time.Instant;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record AccountResponse(
        String id,
        String ownerId,
        String accountType,
        BigDecimal balance,
        BigDecimal availableBalance,
        String currency,
        String status,
        boolean overdraftEnabled,
        BigDecimal overdraftLimit,
        Instant createdAt,
        Instant updatedAt
) {
    public static AccountResponse from(Account account) {
        return new AccountResponse(
                account.getId().toString(),
                account.getOwnerId(),
                account.getAccountType().name(),
                account.getBalance().amount(),
                account.availableBalance().amount(),
                account.getCurrency(),
                account.getStatus().name(),
                account.isOverdraftEnabled(),
                account.getOverdraftLimit().amount(),
                account.getCreatedAt(),
                account.getUpdatedAt()
        );
    }
}
