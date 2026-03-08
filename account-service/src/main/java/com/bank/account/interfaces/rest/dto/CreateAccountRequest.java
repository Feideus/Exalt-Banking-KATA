package com.bank.account.interfaces.rest.dto;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateAccountRequest(
        @NotBlank String ownerId,
        @NotBlank String accountType,
        @NotNull @DecimalMin("0.00") BigDecimal initialBalance,
        @NotBlank @Size(min = 3, max = 3) String currency,
        boolean overdraftEnabled,
        @DecimalMin("0.00") BigDecimal overdraftLimit
) {}
