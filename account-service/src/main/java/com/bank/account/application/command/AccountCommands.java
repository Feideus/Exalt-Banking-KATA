package com.bank.account.application.command;

import com.bank.account.domain.model.AccountType;
import jakarta.validation.constraints.*;

import java.math.BigDecimal;

/**
 * Command objects for the Account application layer.
 *
 * Commands represent the INTENT to change state (CQS/CQRS write side).
 * They carry validated input from the interface layer.
 *
 * Using records for commands gives us:
 * - Immutability (commands should not be mutated after creation)
 * - Value-based equality
 * - Compact syntax
 */
public final class AccountCommands {

    private AccountCommands() {}

    public record CreateAccount(
        @NotBlank String ownerId,
        @NotNull  AccountType accountType,
        @NotNull @DecimalMin("0.00") BigDecimal initialBalance,
        @NotBlank @Size(min=3, max=3) String currency,
        boolean overdraftEnabled,
        @DecimalMin("0.00") BigDecimal overdraftLimit
    ) {}

    public record Deposit(
        @NotBlank String accountId,
        @NotNull @DecimalMin("0.01") BigDecimal amount,
        @NotBlank String currency,
        @NotBlank String transactionId,   // idempotency key
        String description
    ) {}

    public record Withdraw(
        @NotBlank String accountId,
        @NotNull @DecimalMin("0.01") BigDecimal amount,
        @NotBlank String currency,
        @NotBlank String transactionId,
        String description
    ) {}

    public record InitiateTransfer(
        @NotBlank String sourceAccountId,
        @NotBlank String targetAccountId,
        @NotNull @DecimalMin("0.01") BigDecimal amount,
        @NotBlank String currency,
        @NotBlank String idempotencyKey,  // client-supplied, must be unique per transfer attempt
        String description
    ) {}

    public record ReserveForTransfer(
        @NotBlank String accountId,
        @NotNull @DecimalMin("0.01") BigDecimal amount,
        @NotBlank String currency,
        @NotBlank String transferId
    ) {}

    public record CreditFromTransfer(
        @NotBlank String accountId,
        @NotNull @DecimalMin("0.01") BigDecimal amount,
        @NotBlank String currency,
        @NotBlank String transferId
    ) {}

    public record RefundReservation(
        @NotBlank String accountId,
        @NotNull @DecimalMin("0.01") BigDecimal amount,
        @NotBlank String currency,
        @NotBlank String transferId
    ) {}

    public record FreezeAccount(
        @NotBlank String accountId,
        @NotBlank String reason,
        @NotBlank String frozenBy
    ) {}

    public record CloseAccount(
        @NotBlank String accountId,
        @NotBlank String reason
    ) {}
}
