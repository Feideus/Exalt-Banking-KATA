package com.bank.transaction.infrastructure.persistence.entity;

import com.bank.transaction.domain.model.SagaStatus;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Table(name = "transfer_sagas", indexes = {
    @Index(name = "idx_saga_source", columnList = "source_account_id"),
    @Index(name = "idx_saga_target", columnList = "target_account_id"),
    @Index(name = "idx_saga_idempotency", columnList = "idempotency_key", unique = true)
})
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class SagaJpaEntity {

    @Id
    @Column(name = "transfer_id")
    private String transferId;

    @Column(name = "source_account_id", nullable = false)
    private String sourceAccountId;

    @Column(name = "target_account_id", nullable = false)
    private String targetAccountId;

    @Column(name = "amount", nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Column(name = "currency", nullable = false, length = 3)
    private String currency;

    @Column(name = "description")
    private String description;

    @Column(name = "idempotency_key", nullable = false, unique = true, length = 200)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    private SagaStatus status;

    @Column(name = "failure_reason")
    private String failureReason;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Column(name = "completed_at")
    private Instant completedAt;
}
