package com.bank.account.infrastructure.persistence.repository;

import com.bank.account.infrastructure.persistence.entity.AccountJpaEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Optional;
import java.util.UUID;

/**
 * Spring Data JPA repository — infrastructure concern only.
 * The domain layer never touches this interface directly.
 */
public interface AccountJpaRepository extends JpaRepository<AccountJpaEntity, UUID> {

    /**
     * SELECT ... FOR UPDATE — PostgreSQL row-level exclusive lock.
     *
     * This is the PESSIMISTIC WRITE LOCK used during transfers.
     * The row is locked until the enclosing @Transactional method commits/rolls back.
     *
     * IMPORTANT: To prevent deadlocks in transfers between two accounts,
     * always acquire locks in ascending order of account ID. This is enforced
     * in AccountCommandHandler where we sort accounts before locking.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT a FROM AccountJpaEntity a WHERE a.id = :id")
    Optional<AccountJpaEntity> findByIdWithPessimisticLock(@Param("id") UUID id);

    @Query("SELECT COUNT(p) > 0 FROM ProcessedTransactionEntity p WHERE p.transactionId = :txId")
    boolean existsByTransactionId(@Param("txId") String transactionId);
}
