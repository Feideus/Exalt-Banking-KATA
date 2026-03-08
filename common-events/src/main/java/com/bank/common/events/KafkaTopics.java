package com.bank.common.events;

/**
 * Centralized Kafka topic registry.
 * Having topics as constants avoids typos and enables refactoring across services.
 *
 * Naming convention: {domain}.{entity}.{event-category}
 * Partitioning strategy: key = accountId or transferId for ordering guarantees
 *                        within a partition (critical for account state consistency).
 */
public final class KafkaTopics {

    private KafkaTopics() {}

    // ── Account Service Topics ──────────────────────────────────────────
    /** All account lifecycle and balance events. Partitioned by accountId. */
    public static final String ACCOUNT_EVENTS        = "bank.account.events";

    // ── Transfer Saga Topics ────────────────────────────────────────────
    /** Transfer saga events. Partitioned by transferId for saga ordering. */
    public static final String TRANSFER_EVENTS       = "bank.transfer.events";

    /** Dead Letter Queue for unprocessable transfer events. */
    public static final String TRANSFER_EVENTS_DLQ   = "bank.transfer.events.dlq";

    // ── Notification Topics ─────────────────────────────────────────────
    /** Outbound notifications (email, SMS, push). Partitioned by userId. */
    public static final String NOTIFICATION_EVENTS   = "bank.notification.events";

    // ── Audit Topics ────────────────────────────────────────────────────
    /** Append-only audit log. All financial events mirrored here.
     *  Retention: infinite (compacted + retention = -1 in production). */
    public static final String AUDIT_LOG             = "bank.audit.log";

    // ── Consumer Groups ─────────────────────────────────────────────────
    public static final String ACCOUNT_SERVICE_GROUP        = "account-service-group";
    public static final String TRANSACTION_SERVICE_GROUP    = "transaction-service-group";
    public static final String NOTIFICATION_SERVICE_GROUP   = "notification-service-group";
    public static final String AUDIT_SERVICE_GROUP          = "audit-service-group";
}
