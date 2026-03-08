package com.bank.account.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Currency;
import java.util.Objects;

/**
 * Value Object representing a monetary amount.
 *
 * Key design decisions:
 * - BigDecimal for precision (NEVER use double/float for money)
 * - Always stored with scale=2 (bank standard; can be extended for crypto)
 * - Immutable — all operations return new instances
 * - Currency-aware to prevent accidental EUR + USD additions
 */
public record Money(BigDecimal amount, Currency currency) {

    // ── Canonical Constructor (validation) ─────────────────────────────
    public Money {
        Objects.requireNonNull(amount, "Amount must not be null");
        Objects.requireNonNull(currency, "Currency must not be null");
        if (amount.scale() > 2) {
            throw new IllegalArgumentException(
                "Monetary amounts cannot have more than 2 decimal places. Got: " + amount);
        }
        amount = amount.setScale(2, RoundingMode.HALF_EVEN); // Banker's rounding
    }

    // ── Factory Methods ─────────────────────────────────────────────────
    public static Money of(BigDecimal amount, String currencyCode) {
        return new Money(amount, Currency.getInstance(currencyCode));
    }

    public static Money of(BigDecimal amount, Currency currency) {
        return new Money(amount, currency);
    }

    public static Money zero(String currencyCode) {
        return new Money(BigDecimal.ZERO, Currency.getInstance(currencyCode));
    }

    // ── Arithmetic (always returns new Money) ───────────────────────────
    public Money add(Money other) {
        assertSameCurrency(other);
        return new Money(this.amount.add(other.amount), this.currency);
    }

    public Money subtract(Money other) {
        assertSameCurrency(other);
        return new Money(this.amount.subtract(other.amount), this.currency);
    }

    // ── Comparisons ─────────────────────────────────────────────────────
    public boolean isGreaterThan(Money other) {
        assertSameCurrency(other);
        return this.amount.compareTo(other.amount) > 0;
    }

    public boolean isGreaterThanOrEqualTo(Money other) {
        assertSameCurrency(other);
        return this.amount.compareTo(other.amount) >= 0;
    }

    public boolean isNegative() {
        return this.amount.compareTo(BigDecimal.ZERO) < 0;
    }

    public boolean isZero() {
        return this.amount.compareTo(BigDecimal.ZERO) == 0;
    }

    public boolean isPositive() {
        return this.amount.compareTo(BigDecimal.ZERO) > 0;
    }

    // ── Private Helpers ─────────────────────────────────────────────────
    private void assertSameCurrency(Money other) {
        if (!this.currency.equals(other.currency)) {
            throw new IllegalArgumentException(
                "Cannot operate on different currencies: %s and %s"
                    .formatted(this.currency, other.currency));
        }
    }

    @Override
    public String toString() {
        return amount.toPlainString() + " " + currency.getCurrencyCode();
    }
}
