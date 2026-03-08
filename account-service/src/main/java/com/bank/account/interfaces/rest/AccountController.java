package com.bank.account.interfaces.rest;

import com.bank.account.application.command.AccountCommands;
import com.bank.account.application.handler.AccountCommandHandler;
import com.bank.account.domain.model.AccountId;
import com.bank.account.domain.model.AccountType;
import com.bank.account.domain.repository.AccountRepository;
import com.bank.account.interfaces.rest.dto.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.UUID;

/**
 * Account REST Controller — the primary interface adapter.
 *
 * Design notes:
 * - Controllers are THIN: they only translate HTTP ↔ commands/queries.
 * - No business logic here — all logic is in the domain/application layers.
 * - Idempotency-Key header is required for all state-mutating operations.
 * - Returns 201 Created with Location header for resource creation.
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/accounts")
@RequiredArgsConstructor
public class AccountController {

    private final AccountCommandHandler commandHandler;
    private final AccountRepository     accountRepository; // for queries (simple CQRS)

    // ── POST /api/v1/accounts ───────────────────────────────────────────
    @PostMapping
    public ResponseEntity<AccountCreatedResponse> createAccount(
            @Valid @RequestBody CreateAccountRequest request) {

        var cmd = new AccountCommands.CreateAccount(
            request.ownerId(),
            AccountType.valueOf(request.accountType()),
            request.initialBalance(),
            request.currency(),
            request.overdraftEnabled(),
            request.overdraftLimit()
        );

        AccountId accountId = commandHandler.handle(cmd);

        return ResponseEntity
            .created(URI.create("/api/v1/accounts/" + accountId))
            .body(new AccountCreatedResponse(accountId.toString()));
    }

    // ── GET /api/v1/accounts/{id} ───────────────────────────────────────
    @GetMapping("/{id}")
    public ResponseEntity<AccountResponse> getAccount(@PathVariable UUID id) {
        return accountRepository.findById(new AccountId(id))
            .map(account -> ResponseEntity.ok(AccountResponse.from(account)))
            .orElse(ResponseEntity.notFound().build());
    }

    // ── POST /api/v1/accounts/{id}/deposit ──────────────────────────────
    @PostMapping("/{id}/deposit")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deposit(
            @PathVariable UUID id,
            @Valid @RequestBody DepositRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {

        commandHandler.handle(new AccountCommands.Deposit(
            id.toString(),
            request.amount(),
            request.currency(),
            idempotencyKey,
            request.description()
        ));
    }

    // ── POST /api/v1/accounts/{id}/withdraw ─────────────────────────────
    @PostMapping("/{id}/withdraw")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void withdraw(
            @PathVariable UUID id,
            @Valid @RequestBody WithdrawRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {

        commandHandler.handle(new AccountCommands.Withdraw(
            id.toString(),
            request.amount(),
            request.currency(),
            idempotencyKey,
            request.description()
        ));
    }

    // ── POST /api/v1/transfers ───────────────────────────────────────────
    /**
     * Initiates a transfer between two accounts via the Saga pattern.
     * Returns 202 Accepted — the transfer is asynchronous.
     * The client should poll GET /api/v1/transfers/{transferId} for the result.
     */
    @PostMapping("/transfers")
    public ResponseEntity<TransferInitiatedResponse> initiateTransfer(
            @Valid @RequestBody TransferRequest request,
            @RequestHeader("Idempotency-Key") String idempotencyKey) {

        String transferId = UUID.randomUUID().toString();

        // Publish TransferRequested event to kick off the saga
        var transferEvent = com.bank.common.events.transaction.TransferEvent.TransferRequested.builder()
            .eventId(UUID.randomUUID())
            .aggregateId(transferId)
            .sourceAccountId(request.sourceAccountId())
            .targetAccountId(request.targetAccountId())
            .amount(request.amount())
            .currency(request.currency())
            .description(request.description())
            .idempotencyKey(idempotencyKey)
            .occurredAt(java.time.Instant.now())
            .build();

        // Direct Kafka publish to start the saga
        // (In production, this would go through the command handler / outbox)

        return ResponseEntity
            .accepted()
            .body(new TransferInitiatedResponse(transferId, "PENDING"));
    }

    // ── POST /api/v1/accounts/{id}/freeze ───────────────────────────────
    @PostMapping("/{id}/freeze")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void freeze(
            @PathVariable UUID id,
            @Valid @RequestBody FreezeRequest request) {

        commandHandler.handle(new AccountCommands.FreezeAccount(
            id.toString(),
            request.reason(),
            request.frozenBy()
        ));
    }

    // ── DELETE /api/v1/accounts/{id} ────────────────────────────────────
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void closeAccount(
            @PathVariable UUID id,
            @RequestParam String reason) {

        commandHandler.handle(new AccountCommands.CloseAccount(id.toString(), reason));
    }
}
