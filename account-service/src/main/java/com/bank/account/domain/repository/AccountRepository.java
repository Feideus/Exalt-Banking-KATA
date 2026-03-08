package com.bank.account.domain.repository;

import com.bank.account.domain.model.Account;
import com.bank.account.domain.model.AccountId;

import java.util.Optional;

/**
 * Repository port — a domain interface.
 * The actual implementation (JPA, in-memory for tests) is in the infrastructure layer.
 *
 * This follows the Dependency Inversion Principle:
 * the domain depends on the abstraction (this interface),
 * not on JPA or any other persistence technology.
 */
public interface AccountRepository {

    Account save(Account account);

    Optional<Account> findById(AccountId accountId);

    /**
     * Load account with a pessimistic write lock.
     * Used during transfer operations where we must prevent concurrent modifications.
     * The lock is held for the duration of the calling transaction.
     */
    Optional<Account> findByIdWithLock(AccountId accountId);

    /**
     * Check idempotency: has this transactionId already been processed?
     * Critical for at-least-once Kafka delivery guarantees.
     */
    boolean existsByTransactionId(String transactionId);

    void delete(AccountId accountId);
}
