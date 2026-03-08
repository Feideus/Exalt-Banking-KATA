package com.bank.account.domain.model;

import com.bank.account.domain.event.AccountDomainEvent;
import com.bank.account.domain.exception.AccountFrozenException;
import com.bank.account.domain.exception.InsufficientFundsException;
import com.bank.account.domain.exception.InvalidOperationException;
import lombok.Getter;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Account — DDD Aggregate Root.
 *
 * Design principles:
 * 1. RICH DOMAIN MODEL: Business logic lives here, not in services.
 * 2. INVARIANT PROTECTION: The aggregate ensures balance never goes negative
 *    (unless overdraft is enabled), account is open, etc.
 * 3. DOMAIN EVENTS: Operations record events internally; the application
 *    layer publishes them after committing the transaction (Outbox pattern).
 * 4. NO DIRECT JPA ANNOTATIONS HERE: The domain is infrastructure-agnostic.
 *    The JPA entity is a separate class in the infrastructure layer.
 *
 * Concurrency note:
 * - This class is NOT thread-safe by itself.
 * - Thread safety is guaranteed at the infrastructure layer via:
 *   a) Optimistic locking (@Version) for normal reads/writes
 *   b) Pessimistic locking (SELECT FOR UPDATE) for transfers
 */
@Getter
public class Account {

    private final AccountId id;
    private final String ownerId;
    private final AccountType accountType;
    private Money balance;
    private AccountStatus status;
    private final String currency;
    private boolean overdraftEnabled;
    private Money overdraftLimit;
    private final Instant createdAt;
    private Instant updatedAt;

    // Domain events accumulated during this operation — published after commit
    private final List<AccountDomainEvent> domainEvents = new ArrayList<>();

    // ── Constructor (used by factory method and reconstitution) ─────────
    private Account(AccountId id, String ownerId, AccountType accountType,
                    Money initialBalance, boolean overdraftEnabled,
                    Money overdraftLimit, Instant createdAt) {
        this.id               = id;
        this.ownerId          = ownerId;
        this.accountType      = accountType;
        this.balance          = initialBalance;
        this.currency         = initialBalance.currency().getCurrencyCode();
        this.status           = AccountStatus.ACTIVE;
        this.overdraftEnabled = overdraftEnabled;
        this.overdraftLimit   = overdraftLimit;
        this.createdAt        = createdAt;
        this.updatedAt        = createdAt;
    }

    // ── Factory Method (creation raises a domain event) ─────────────────
    public static Account open(String ownerId, AccountType accountType,
                               Money initialBalance, boolean overdraftEnabled,
                               Money overdraftLimit) {
        if (initialBalance.isNegative()) {
            throw new InvalidOperationException("Initial balance cannot be negative");
        }
        var account = new Account(
            new AccountId(UUID.randomUUID()),
            ownerId,
            accountType,
            initialBalance,
            overdraftEnabled,
            overdraftLimit,
            Instant.now()
        );
        account.registerEvent(AccountDomainEvent.AccountOpened.of(account));
        return account;
    }

    // ── Reconstitution (from persistence — NO events raised) ────────────
    public static Account reconstitute(AccountId id, String ownerId,
                                       AccountType accountType, Money balance,
                                       AccountStatus status, boolean overdraftEnabled,
                                       Money overdraftLimit, Instant createdAt,
                                       Instant updatedAt) {
        var account = new Account(id, ownerId, accountType, balance,
                                  overdraftEnabled, overdraftLimit, createdAt);
        account.status    = status;
        account.updatedAt = updatedAt;
        return account;
    }

    // ── Business Operations ─────────────────────────────────────────────

    /**
     * Deposit money into the account.
     * Always succeeds for an ACTIVE account (no upper limit by default).
     */
    public void deposit(Money amount, String transactionId, String description) {
        assertActive();
        assertPositiveAmount(amount);
        assertSameCurrency(amount);

        this.balance   = this.balance.add(amount);
        this.updatedAt = Instant.now();
        registerEvent(AccountDomainEvent.MoneyDeposited.of(this, amount, transactionId, description));
    }

    /**
     * Withdraw money from the account.
     * Checks available balance including overdraft limit if enabled.
     * This is a CRITICAL section — callers must hold a pessimistic lock
     * when this is part of a transfer to prevent concurrent over-withdrawal.
     */
    public void withdraw(Money amount, String transactionId, String description) {
        assertActive();
        assertPositiveAmount(amount);
        assertSameCurrency(amount);
        assertSufficientFunds(amount);

        this.balance   = this.balance.subtract(amount);
        this.updatedAt = Instant.now();
        registerEvent(AccountDomainEvent.MoneyWithdrawn.of(this, amount, transactionId, description));
    }

    /**
     * Reserve (debit) funds as part of a transfer saga.
     * Semantically identical to withdraw but raises a different event,
     * allowing the saga to track reservation state separately.
     */
    public void reserveForTransfer(Money amount, String transferId) {
        assertActive();
        assertPositiveAmount(amount);
        assertSameCurrency(amount);
        assertSufficientFunds(amount);

        this.balance   = this.balance.subtract(amount);
        this.updatedAt = Instant.now();
        registerEvent(AccountDomainEvent.FundsReserved.of(this, amount, transferId));
    }

    /**
     * Credit funds as the receiving end of a transfer.
     */
    public void creditFromTransfer(Money amount, String transferId) {
        assertActive();
        assertPositiveAmount(amount);
        assertSameCurrency(amount);

        this.balance   = this.balance.add(amount);
        this.updatedAt = Instant.now();
        registerEvent(AccountDomainEvent.FundsCredited.of(this, amount, transferId));
    }

    /**
     * Refund a previously reserved amount (compensating transaction in saga).
     */
    public void refundReservation(Money amount, String transferId) {
        // We allow refunds even on FROZEN accounts to restore balance
        assertNotClosed();
        assertSameCurrency(amount);

        this.balance   = this.balance.add(amount);
        this.updatedAt = Instant.now();
        registerEvent(AccountDomainEvent.FundsRefunded.of(this, amount, transferId));
    }

    public void freeze(String reason, String frozenBy) {
        if (this.status == AccountStatus.CLOSED) {
            throw new InvalidOperationException("Cannot freeze a closed account");
        }
        this.status    = AccountStatus.FROZEN;
        this.updatedAt = Instant.now();
        registerEvent(AccountDomainEvent.AccountFrozen.of(this, reason, frozenBy));
    }

    public void unfreeze() {
        if (this.status != AccountStatus.FROZEN) {
            throw new InvalidOperationException("Account is not frozen");
        }
        this.status    = AccountStatus.ACTIVE;
        this.updatedAt = Instant.now();
        registerEvent(AccountDomainEvent.AccountUnfrozen.of(this));
    }

    public void close(String reason) {
        assertActive();
        if (!this.balance.isZero()) {
            throw new InvalidOperationException(
                "Cannot close account with non-zero balance: " + this.balance);
        }
        this.status    = AccountStatus.CLOSED;
        this.updatedAt = Instant.now();
        registerEvent(AccountDomainEvent.AccountClosed.of(this, reason));
    }

    // ── Available Balance (considers overdraft) ─────────────────────────
    public Money availableBalance() {
        if (overdraftEnabled) {
            return balance.add(overdraftLimit);
        }
        return balance;
    }

    // ── Domain Event Management ─────────────────────────────────────────
    private void registerEvent(AccountDomainEvent event) {
        this.domainEvents.add(event);
    }

    /** Called by application layer after successful persistence. */
    public List<AccountDomainEvent> pullDomainEvents() {
        var events = Collections.unmodifiableList(new ArrayList<>(domainEvents));
        domainEvents.clear();
        return events;
    }

    // ── Invariant Guards ────────────────────────────────────────────────
    private void assertActive() {
        if (status == AccountStatus.FROZEN) throw new AccountFrozenException(id.value().toString());
        if (status == AccountStatus.CLOSED) throw new InvalidOperationException("Account is closed: " + id.value());
    }

    private void assertNotClosed() {
        if (status == AccountStatus.CLOSED) throw new InvalidOperationException("Account is closed: " + id.value());
    }

    private void assertPositiveAmount(Money amount) {
        if (!amount.isPositive()) {
            throw new InvalidOperationException("Amount must be positive. Got: " + amount);
        }
    }

    private void assertSameCurrency(Money amount) {
        if (!amount.currency().getCurrencyCode().equals(this.currency)) {
            throw new InvalidOperationException(
                "Currency mismatch. Account currency: %s, requested: %s"
                    .formatted(this.currency, amount.currency().getCurrencyCode()));
        }
    }

    private void assertSufficientFunds(Money amount) {
        if (amount.isGreaterThan(availableBalance())) {
            throw new InsufficientFundsException(
                id.value().toString(), amount, balance);
        }
    }
}
