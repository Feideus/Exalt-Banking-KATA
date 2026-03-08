package com.bank.account.infrastructure.persistence.entity;

import com.bank.account.domain.model.AccountStatus;
import com.bank.account.domain.model.AccountType;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * JPA persistence entity for Account.
 *
 * Key design decisions:
 *
 * 1. SEPARATE from the domain model (Account.java).
 *    The domain model is a pure business object; this class handles DB concerns.
 *
 * 2. @Version for OPTIMISTIC LOCKING.
 *    On every UPDATE, Hibernate adds "WHERE version = ?" to the query.
 *    If another transaction has already incremented the version, a
 *    OptimisticLockingFailureException is thrown — the caller should retry.
 *    This is the default strategy for concurrent reads/deposits.
 *
 * 3. Money stored as DECIMAL(19,2) — never FLOAT/DOUBLE.
 *    DECIMAL(19,2) can store up to 999,999,999,999,999,999.99 — more than enough.
 *
 * 4. Processed transaction IDs stored in a separate table for idempotency.
 */
@Entity
@Table(
    name = "accounts",
    indexes = {
        @Index(name = "idx_accounts_owner_id",  columnList = "owner_id"),
        @Index(name = "idx_accounts_status",    columnList = "status")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AccountJpaEntity {

    @Id
    @Column(name = "id", updatable = false, nullable = false)
    private UUID id;

    @Column(name = "owner_id", nullable = false)
    private String ownerId;

    @Enumerated(EnumType.STRING)
    @Column(name = "account_type", nullable = false, length = 20)
    private AccountType accountType;

    /**
     * DECIMAL(19,2): 17 digits before decimal, 2 after.
     * precision=19, scale=2 is the banking standard for fiat currencies.
     */
    @Column(name = "balance", nullable = false, precision = 19, scale = 2)
    private BigDecimal balance;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private AccountStatus status;

    @Column(name = "overdraft_enabled", nullable = false)
    private boolean overdraftEnabled;

    @Column(name = "overdraft_limit", nullable = false, precision = 19, scale = 2)
    private BigDecimal overdraftLimit;

    /**
     * @Version — Hibernate optimistic locking.
     * Incremented automatically on every update.
     * Concurrent writes result in OptimisticLockingFailureException for the loser.
     */
    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
}
