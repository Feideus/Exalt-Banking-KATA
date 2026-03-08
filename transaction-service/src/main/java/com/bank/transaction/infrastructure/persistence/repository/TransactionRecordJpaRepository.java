package com.bank.transaction.infrastructure.persistence.repository;

import com.bank.transaction.infrastructure.persistence.entity.TransactionRecordEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface TransactionRecordJpaRepository extends JpaRepository<TransactionRecordEntity, String> {

    Page<TransactionRecordEntity> findByAccountId(String accountId, Pageable pageable);

    Optional<TransactionRecordEntity> findByReferenceIdAndAccountId(
        String referenceId, String accountId);
}
