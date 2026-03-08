package com.bank.account.infrastructure.persistence.repository;

import com.bank.account.domain.model.*;
import com.bank.account.domain.repository.AccountRepository;
import com.bank.account.infrastructure.persistence.entity.AccountJpaEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Repository;

import java.util.Currency;
import java.util.Optional;

/**
 * Repository adapter — implements the domain port using JPA.
 *
 * This class performs the mapping between:
 * - Domain objects (Account, Money, AccountId)
 * - JPA entities (AccountJpaEntity)
 *
 * Keeping this mapping here (not in a separate mapper class) is intentional:
 * the mapping logic is simple and tightly coupled to the persistence strategy.
 */
@Repository
@RequiredArgsConstructor
public class AccountRepositoryImpl implements AccountRepository {

    private final AccountJpaRepository jpaRepository;

    @Override
    public Account save(Account account) {
        var entity = toEntity(account);
        jpaRepository.save(entity);
        return account;
    }

    @Override
    public Optional<Account> findById(AccountId accountId) {
        return jpaRepository.findById(accountId.value()).map(this::toDomain);
    }

    @Override
    public Optional<Account> findByIdWithLock(AccountId accountId) {
        return jpaRepository.findByIdWithPessimisticLock(accountId.value())
            .map(this::toDomain);
    }

    @Override
    public boolean existsByTransactionId(String transactionId) {
        return jpaRepository.existsByTransactionId(transactionId);
    }

    @Override
    public void delete(AccountId accountId) {
        jpaRepository.deleteById(accountId.value());
    }

    // ── Mapping ─────────────────────────────────────────────────────────

    private AccountJpaEntity toEntity(Account account) {
        return AccountJpaEntity.builder()
            .id(account.getId().value())
            .ownerId(account.getOwnerId())
            .accountType(account.getAccountType())
            .balance(account.getBalance().amount())
            .currency(account.getCurrency())
            .status(account.getStatus())
            .overdraftEnabled(account.isOverdraftEnabled())
            .overdraftLimit(account.getOverdraftLimit().amount())
            .createdAt(account.getCreatedAt())
            .updatedAt(account.getUpdatedAt())
            .build();
    }

    private Account toDomain(AccountJpaEntity entity) {
        var currency  = Currency.getInstance(entity.getCurrency());
        var balance   = Money.of(entity.getBalance(), entity.getCurrency());
        var overdraft = Money.of(entity.getOverdraftLimit(), entity.getCurrency());

        return Account.reconstitute(
            new AccountId(entity.getId()),
            entity.getOwnerId(),
            entity.getAccountType(),
            balance,
            entity.getStatus(),
            entity.isOverdraftEnabled(),
            overdraft,
            entity.getCreatedAt(),
            entity.getUpdatedAt()
        );
    }
}
