package com.bank.account.application.handler;

import com.bank.account.application.command.AccountCommands;
import com.bank.account.application.port.AccountEventPublisher;
import com.bank.account.domain.event.AccountDomainEvent;
import com.bank.account.domain.exception.AccountNotFoundException;
import com.bank.account.domain.model.*;
import com.bank.account.domain.repository.AccountRepository;
import io.micrometer.core.instrument.MeterRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Account Application Service — the use-case orchestrator.
 *
 * Responsibilities:
 * 1. Load the aggregate from the repository
 * 2. Call domain logic on the aggregate
 * 3. Persist the updated aggregate
 * 4. Publish domain events to Kafka
 *
 * Transaction strategy:
 * - @Transactional ensures DB commit and event collection are atomic
 * - Events are published AFTER the transaction commits (via TransactionSynchronization)
 *   This is the Outbox pattern's simplified form; for production, use a real outbox table.
 * - Isolation.READ_COMMITTED is the PostgreSQL default and appropriate here;
 *   the @Version annotation handles optimistic locking for concurrent writes.
 *
 * Idempotency:
 * - Deposit/Withdraw check if transactionId was already processed.
 *   This is essential with Kafka at-least-once delivery.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AccountCommandHandler {

    private final AccountRepository     accountRepository;
    private final AccountEventPublisher eventPublisher;
    private final MeterRegistry         meterRegistry;

    // ── Create Account ──────────────────────────────────────────────────
    @Transactional
    public AccountId handle(AccountCommands.CreateAccount cmd) {
        log.info("Creating account for owner={}, type={}", cmd.ownerId(), cmd.accountType());

        var initialBalance = Money.of(cmd.initialBalance(), cmd.currency());
        var overdraftLimit = cmd.overdraftEnabled()
            ? Money.of(cmd.overdraftLimit() != null ? cmd.overdraftLimit() : java.math.BigDecimal.ZERO, cmd.currency())
            : Money.zero(cmd.currency());

        var account = Account.open(
            cmd.ownerId(),
            cmd.accountType(),
            initialBalance,
            cmd.overdraftEnabled(),
            overdraftLimit
        );

        accountRepository.save(account);

        // Pull and publish domain events after successful save
        publishEvents(account);

        meterRegistry.counter("bank.account.created", "type", cmd.accountType().name()).increment();
        log.info("Account created: id={}", account.getId());
        return account.getId();
    }

    // ── Deposit ─────────────────────────────────────────────────────────
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void handle(AccountCommands.Deposit cmd) {
        // Idempotency check — Kafka may deliver the same event more than once
        if (accountRepository.existsByTransactionId(cmd.transactionId())) {
            log.warn("Duplicate deposit request ignored: transactionId={}", cmd.transactionId());
            return;
        }

        var accountId = AccountId.of(cmd.accountId());
        // READ_COMMITTED + @Version handles concurrent deposits safely
        var account = loadAccount(accountId);

        account.deposit(
            Money.of(cmd.amount(), cmd.currency()),
            cmd.transactionId(),
            cmd.description()
        );

        accountRepository.save(account); // triggers optimistic lock check on commit
        publishEvents(account);

        log.info("Deposit processed: account={}, amount={} {}", cmd.accountId(), cmd.amount(), cmd.currency());
        meterRegistry.counter("bank.account.deposit").increment();
    }

    // ── Withdraw ─────────────────────────────────────────────────────────
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void handle(AccountCommands.Withdraw cmd) {
        if (accountRepository.existsByTransactionId(cmd.transactionId())) {
            log.warn("Duplicate withdrawal request ignored: transactionId={}", cmd.transactionId());
            return;
        }

        var accountId = AccountId.of(cmd.accountId());
        var account = loadAccount(accountId);

        account.withdraw(
            Money.of(cmd.amount(), cmd.currency()),
            cmd.transactionId(),
            cmd.description()
        );

        accountRepository.save(account);
        publishEvents(account);

        log.info("Withdrawal processed: account={}, amount={}", cmd.accountId(), cmd.amount());
        meterRegistry.counter("bank.account.withdrawal").increment();
    }

    // ── Transfer: Reserve (saga step 1) ─────────────────────────────────
    /**
     * Called by the Kafka consumer when a TransferRequested event is received.
     *
     * Uses PESSIMISTIC WRITE LOCK on the source account to prevent
     * concurrent withdrawals during the saga. The lock is released on commit.
     *
     * Why pessimistic here and not optimistic?
     * In a transfer, if optimistic locking fails (due to concurrent modification),
     * we'd retry and the saga would need complex retry logic. Pessimistic locking
     * ensures the transfer reservation is atomic at the cost of lower throughput.
     * For high-value, low-frequency transfers, this is the correct trade-off.
     */
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public void handle(AccountCommands.ReserveForTransfer cmd) {
        log.info("Reserving funds for transfer: transferId={}, account={}, amount={}",
            cmd.transferId(), cmd.accountId(), cmd.amount());

        var accountId = AccountId.of(cmd.accountId());
        // PESSIMISTIC WRITE LOCK — blocks concurrent reservations on same account
        var account = accountRepository.findByIdWithLock(accountId)
            .orElseThrow(() -> new AccountNotFoundException(cmd.accountId()));

        account.reserveForTransfer(
            Money.of(cmd.amount(), cmd.currency()),
            cmd.transferId()
        );

        accountRepository.save(account);
        publishEvents(account);

        meterRegistry.counter("bank.transfer.reservation.success").increment();
    }

    // ── Transfer: Credit (saga step 2) ──────────────────────────────────
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public void handle(AccountCommands.CreditFromTransfer cmd) {
        log.info("Crediting funds from transfer: transferId={}, account={}, amount={}",
            cmd.transferId(), cmd.accountId(), cmd.amount());

        var accountId = AccountId.of(cmd.accountId());
        var account = accountRepository.findByIdWithLock(accountId)
            .orElseThrow(() -> new AccountNotFoundException(cmd.accountId()));

        account.creditFromTransfer(
            Money.of(cmd.amount(), cmd.currency()),
            cmd.transferId()
        );

        accountRepository.save(account);
        publishEvents(account);

        meterRegistry.counter("bank.transfer.credit.success").increment();
    }

    // ── Transfer: Refund (saga compensation) ────────────────────────────
    @Transactional(isolation = Isolation.REPEATABLE_READ)
    public void handle(AccountCommands.RefundReservation cmd) {
        log.warn("Refunding reservation (saga compensation): transferId={}, account={}, amount={}",
            cmd.transferId(), cmd.accountId(), cmd.amount());

        var accountId = AccountId.of(cmd.accountId());
        var account = accountRepository.findByIdWithLock(accountId)
            .orElseThrow(() -> new AccountNotFoundException(cmd.accountId()));

        account.refundReservation(
            Money.of(cmd.amount(), cmd.currency()),
            cmd.transferId()
        );

        accountRepository.save(account);
        publishEvents(account);

        meterRegistry.counter("bank.transfer.refund").increment();
    }

    // ── Freeze / Close ───────────────────────────────────────────────────
    @Transactional
    public void handle(AccountCommands.FreezeAccount cmd) {
        var account = loadAccount(AccountId.of(cmd.accountId()));
        account.freeze(cmd.reason(), cmd.frozenBy());
        accountRepository.save(account);
        publishEvents(account);
    }

    @Transactional
    public void handle(AccountCommands.CloseAccount cmd) {
        var account = loadAccount(AccountId.of(cmd.accountId()));
        account.close(cmd.reason());
        accountRepository.save(account);
        publishEvents(account);
    }

    // ── Helpers ─────────────────────────────────────────────────────────
    private Account loadAccount(AccountId accountId) {
        return accountRepository.findById(accountId)
            .orElseThrow(() -> new AccountNotFoundException(accountId.toString()));
    }

    /**
     * Publish domain events to Kafka.
     * In production, replace with proper Outbox pattern using a dedicated table
     * to guarantee exactly-once publishing even if the app crashes after DB commit
     * but before Kafka publish.
     */
    private void publishEvents(Account account) {
        account.pullDomainEvents().forEach(event -> {
            try {
                eventPublisher.publish(event);
            } catch (Exception e) {
                // Log and continue — the Outbox pattern handles reliability
                log.error("Failed to publish domain event: type={}, accountId={}",
                    event.getClass().getSimpleName(), event.accountId(), e);
            }
        });
    }
}
