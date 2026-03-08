package com.bank.transaction.interfaces.rest;

import com.bank.transaction.domain.model.SagaStatus;
import com.bank.transaction.infrastructure.persistence.entity.SagaJpaEntity;
import com.bank.transaction.infrastructure.persistence.entity.TransactionRecordEntity;
import com.bank.transaction.infrastructure.persistence.repository.SagaJpaRepository;
import com.bank.transaction.infrastructure.persistence.repository.TransactionRecordJpaRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Transaction History & Transfer Status API.
 *
 * Query-side of the CQRS pattern.
 * Read from the transaction-service's own read model (materialized from Kafka events).
 *
 * These are READ-ONLY endpoints — no state mutations happen here.
 */
@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class TransactionController {

    private final TransactionRecordJpaRepository txRepository;
    private final SagaJpaRepository             sagaRepository;

    /**
     * GET /api/v1/accounts/{accountId}/transactions
     * Paginated transaction history for an account.
     */
    @GetMapping("/accounts/{accountId}/transactions")
    public ResponseEntity<Page<TransactionRecordEntity>> getTransactions(
            @PathVariable String accountId,
            @RequestParam(defaultValue = "0")  int page,
            @RequestParam(defaultValue = "20") int size) {

        var pageable = PageRequest.of(page, size, Sort.by("occurredAt").descending());
        return ResponseEntity.ok(txRepository.findByAccountId(accountId, pageable));
    }

    /**
     * GET /api/v1/transfers/{transferId}
     * Get transfer status — polled by clients after initiating a transfer.
     */
    @GetMapping("/transfers/{transferId}")
    public ResponseEntity<TransferStatusResponse> getTransferStatus(
            @PathVariable String transferId) {

        return sagaRepository.findById(transferId)
            .map(saga -> ResponseEntity.ok(TransferStatusResponse.from(saga)))
            .orElse(ResponseEntity.notFound().build());
    }

    /**
     * GET /api/v1/accounts/{accountId}/transfers
     * All transfers (as source or target) for an account.
     */
    @GetMapping("/accounts/{accountId}/transfers")
    public ResponseEntity<List<SagaJpaEntity>> getAccountTransfers(
            @PathVariable String accountId) {

        return ResponseEntity.ok(
            sagaRepository.findBySourceAccountIdOrTargetAccountId(accountId, accountId)
        );
    }

    // ── Response DTO ─────────────────────────────────────────────────────
    public record TransferStatusResponse(
        String transferId,
        String sourceAccountId,
        String targetAccountId,
        java.math.BigDecimal amount,
        String currency,
        String status,
        String failureReason,
        java.time.Instant createdAt,
        java.time.Instant completedAt
    ) {
        public static TransferStatusResponse from(SagaJpaEntity saga) {
            return new TransferStatusResponse(
                saga.getTransferId(),
                saga.getSourceAccountId(),
                saga.getTargetAccountId(),
                saga.getAmount(),
                saga.getCurrency(),
                saga.getStatus().name(),
                saga.getFailureReason(),
                saga.getCreatedAt(),
                saga.getCompletedAt()
            );
        }
    }
}
