package com.bank.account.interfaces.rest.dto;

import jakarta.validation.constraints.NotBlank;

public record FreezeRequest(
        @NotBlank String reason,
        @NotBlank String frozenBy
) {}
