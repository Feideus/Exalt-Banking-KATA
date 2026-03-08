package com.bank.account.domain;

import com.bank.account.domain.event.AccountDomainEvent;
import com.bank.account.domain.exception.AccountFrozenException;
import com.bank.account.domain.exception.InsufficientFundsException;
import com.bank.account.domain.exception.InvalidOperationException;
import com.bank.account.domain.model.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.*;

/**
 * Pure domain unit test — NO Spring, NO database, NO Kafka.
 * Tests the business logic of the Account aggregate in isolation.
 *
 * This is the fastest and most valuable layer of tests.
 * A banking domain test suite should have hundreds of these.
 */
@DisplayName("Account Domain Tests")
class AccountTest {

    private Account account;

    @BeforeEach
    void setUp() {
        account = Account.open(
            "owner-123",
            AccountType.CHECKING,
            Money.of(new BigDecimal("1000.00"), "EUR"),
            false,
            Money.zero("EUR")
        );
        account.pullDomainEvents(); // clear creation event
    }

    // ── Deposit Tests ─────────────────────────────────────────────────────
    @Nested
    @DisplayName("Deposit")
    class DepositTests {

        @Test
        @DisplayName("Should increase balance by deposited amount")
        void depositIncreasesBalance() {
            account.deposit(Money.of(new BigDecimal("500.00"), "EUR"), "tx-001", "Test deposit");

            assertThat(account.getBalance().amount()).isEqualByComparingTo("1500.00");
        }

        @Test
        @DisplayName("Should raise MoneyDeposited domain event")
        void depositRaisesEvent() {
            account.deposit(Money.of(new BigDecimal("500.00"), "EUR"), "tx-001", "Test");

            List<AccountDomainEvent> events = account.pullDomainEvents();
            assertThat(events).hasSize(1);
            assertThat(events.get(0)).isInstanceOf(AccountDomainEvent.MoneyDeposited.class);
        }

        @Test
        @DisplayName("Should reject zero deposit")
        void rejectsZeroDeposit() {
            assertThatThrownBy(() ->
                account.deposit(Money.of(BigDecimal.ZERO, "EUR"), "tx-002", "Zero"))
                .isInstanceOf(InvalidOperationException.class);
        }

        @Test
        @DisplayName("Should reject deposit on frozen account")
        void rejectsDepositOnFrozenAccount() {
            account.freeze("Fraud detected", "SYSTEM");
            account.pullDomainEvents();

            assertThatThrownBy(() ->
                account.deposit(Money.of(new BigDecimal("100.00"), "EUR"), "tx-003", "Test"))
                .isInstanceOf(AccountFrozenException.class);
        }
    }

    // ── Withdrawal Tests ──────────────────────────────────────────────────
    @Nested
    @DisplayName("Withdrawal")
    class WithdrawalTests {

        @Test
        @DisplayName("Should decrease balance by withdrawn amount")
        void withdrawalDecreasesBalance() {
            account.withdraw(Money.of(new BigDecimal("300.00"), "EUR"), "tx-004", "ATM");

            assertThat(account.getBalance().amount()).isEqualByComparingTo("700.00");
        }

        @Test
        @DisplayName("Should raise MoneyWithdrawn domain event")
        void withdrawalRaisesEvent() {
            account.withdraw(Money.of(new BigDecimal("100.00"), "EUR"), "tx-004", "ATM");

            var events = account.pullDomainEvents();
            assertThat(events.get(0)).isInstanceOf(AccountDomainEvent.MoneyWithdrawn.class);
        }

        @Test
        @DisplayName("Should reject withdrawal exceeding balance")
        void rejectsInsufficientFunds() {
            assertThatThrownBy(() ->
                account.withdraw(Money.of(new BigDecimal("1500.00"), "EUR"), "tx-005", "Test"))
                .isInstanceOf(InsufficientFundsException.class)
                .hasMessageContaining("Insufficient funds");
        }

        @Test
        @DisplayName("Should allow withdrawal up to exact balance")
        void allowsExactBalanceWithdrawal() {
            assertThatNoException().isThrownBy(() ->
                account.withdraw(Money.of(new BigDecimal("1000.00"), "EUR"), "tx-006", "Close"));

            assertThat(account.getBalance().isZero()).isTrue();
        }
    }

    // ── Overdraft Tests ───────────────────────────────────────────────────
    @Nested
    @DisplayName("Overdraft")
    class OverdraftTests {

        @Test
        @DisplayName("Should allow withdrawal within overdraft limit")
        void allowsWithdrawalWithinOverdraft() {
            var overdraftAccount = Account.open(
                "owner-456",
                AccountType.CHECKING,
                Money.of(new BigDecimal("100.00"), "EUR"),
                true,
                Money.of(new BigDecimal("500.00"), "EUR")  // €500 overdraft
            );
            overdraftAccount.pullDomainEvents();

            // Should succeed: total exposure = 100 + 500 = 600
            assertThatNoException().isThrownBy(() ->
                overdraftAccount.withdraw(
                    Money.of(new BigDecimal("550.00"), "EUR"), "tx-007", "Overdraft draw"));
        }

        @Test
        @DisplayName("Should reject withdrawal exceeding overdraft limit")
        void rejectsExceedingOverdraftLimit() {
            var overdraftAccount = Account.open(
                "owner-456",
                AccountType.CHECKING,
                Money.of(new BigDecimal("100.00"), "EUR"),
                true,
                Money.of(new BigDecimal("500.00"), "EUR")
            );

            assertThatThrownBy(() ->
                overdraftAccount.withdraw(
                    Money.of(new BigDecimal("700.00"), "EUR"), "tx-008", "Over limit"))
                .isInstanceOf(InsufficientFundsException.class);
        }
    }

    // ── Transfer Tests ────────────────────────────────────────────────────
    @Nested
    @DisplayName("Transfer (Saga Steps)")
    class TransferTests {

        @Test
        @DisplayName("Should reserve funds and reduce balance")
        void reserveForTransfer() {
            account.reserveForTransfer(
                Money.of(new BigDecimal("400.00"), "EUR"), "transfer-001");

            assertThat(account.getBalance().amount()).isEqualByComparingTo("600.00");

            var events = account.pullDomainEvents();
            assertThat(events.get(0)).isInstanceOf(AccountDomainEvent.FundsReserved.class);
        }

        @Test
        @DisplayName("Should credit funds and increase balance")
        void creditFromTransfer() {
            account.creditFromTransfer(
                Money.of(new BigDecimal("200.00"), "EUR"), "transfer-002");

            assertThat(account.getBalance().amount()).isEqualByComparingTo("1200.00");

            var events = account.pullDomainEvents();
            assertThat(events.get(0)).isInstanceOf(AccountDomainEvent.FundsCredited.class);
        }

        @Test
        @DisplayName("Should refund reservation on saga compensation")
        void refundReservation() {
            account.reserveForTransfer(
                Money.of(new BigDecimal("400.00"), "EUR"), "transfer-003");
            account.pullDomainEvents();

            account.refundReservation(
                Money.of(new BigDecimal("400.00"), "EUR"), "transfer-003");

            assertThat(account.getBalance().amount()).isEqualByComparingTo("1000.00");

            var events = account.pullDomainEvents();
            assertThat(events.get(0)).isInstanceOf(AccountDomainEvent.FundsRefunded.class);
        }
    }

    // ── Money Value Object Tests ──────────────────────────────────────────
    @Nested
    @DisplayName("Money Value Object")
    class MoneyTests {

        @Test
        @DisplayName("Should prevent adding different currencies")
        void preventsCurrencyMismatch() {
            var eur = Money.of(new BigDecimal("100.00"), "EUR");
            var usd = Money.of(new BigDecimal("100.00"), "USD");

            assertThatThrownBy(() -> eur.add(usd))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("different currencies");
        }

        @Test
        @DisplayName("Should reject more than 2 decimal places")
        void rejectsMoreThanTwoDecimalPlaces() {
            assertThatThrownBy(() -> Money.of(new BigDecimal("1.001"), "EUR"))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("Money equality is value-based")
        void moneyEquality() {
            var m1 = Money.of(new BigDecimal("100.00"), "EUR");
            var m2 = Money.of(new BigDecimal("100.00"), "EUR");

            assertThat(m1).isEqualTo(m2);
        }
    }

    // ── Account Lifecycle Tests ───────────────────────────────────────────
    @Nested
    @DisplayName("Account Lifecycle")
    class LifecycleTests {

        @Test
        @DisplayName("Should not close account with non-zero balance")
        void cannotCloseWithBalance() {
            assertThatThrownBy(() -> account.close("Test"))
                .isInstanceOf(InvalidOperationException.class)
                .hasMessageContaining("non-zero balance");
        }

        @Test
        @DisplayName("Should close account with zero balance")
        void closesWithZeroBalance() {
            account.withdraw(Money.of(new BigDecimal("1000.00"), "EUR"), "tx-drain", "Drain");
            account.pullDomainEvents();

            assertThatNoException().isThrownBy(() -> account.close("Closing"));
            assertThat(account.getStatus()).isEqualTo(AccountStatus.CLOSED);
        }

        @Test
        @DisplayName("Should allow refund even on frozen account")
        void allowsRefundOnFrozenAccount() {
            account.freeze("Fraud", "SYSTEM");
            account.pullDomainEvents();

            // Saga compensation must work even on frozen accounts
            assertThatNoException().isThrownBy(() ->
                account.refundReservation(
                    Money.of(new BigDecimal("100.00"), "EUR"), "transfer-999"));
        }
    }
}
