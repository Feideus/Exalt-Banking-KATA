package com.bank.transaction.infrastructure.persistence.repository;

import com.bank.transaction.infrastructure.persistence.entity.SagaJpaEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SagaJpaRepository extends JpaRepository<SagaJpaEntity, String> {
    List<SagaJpaEntity> findBySourceAccountIdOrTargetAccountId(String sourceId, String targetId);
    boolean existsByIdempotencyKey(String idempotencyKey);
}
