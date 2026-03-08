-- V1__create_accounts_schema.sql
-- ============================================================
-- Bank Account Service - Initial Schema
-- ============================================================
-- Design principles:
-- 1. All monetary values as DECIMAL(19,2) — NEVER FLOAT
-- 2. All IDs as UUID — avoids sequential ID enumeration attacks
-- 3. Explicit CHECK constraints enforce business invariants at DB level
-- 4. Indexes on all foreign keys and common query predicates
-- ============================================================

-- ── Accounts ────────────────────────────────────────────────────────────
CREATE TABLE accounts (
    id                UUID            PRIMARY KEY,
    owner_id          VARCHAR(100)    NOT NULL,
    account_type      VARCHAR(20)     NOT NULL,
    balance           DECIMAL(19, 2)  NOT NULL DEFAULT 0.00,
    currency          CHAR(3)         NOT NULL,
    status            VARCHAR(20)     NOT NULL DEFAULT 'ACTIVE',
    overdraft_enabled BOOLEAN         NOT NULL DEFAULT FALSE,
    overdraft_limit   DECIMAL(19, 2)  NOT NULL DEFAULT 0.00,
    version           BIGINT          NOT NULL DEFAULT 0,   -- optimistic locking
    created_at        TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    -- Business invariants enforced at DB level (defense in depth)
    CONSTRAINT chk_balance_with_overdraft
        CHECK (balance >= -overdraft_limit),
    CONSTRAINT chk_overdraft_limit_positive
        CHECK (overdraft_limit >= 0),
    CONSTRAINT chk_account_type
        CHECK (account_type IN ('CHECKING', 'SAVINGS', 'BUSINESS', 'INVESTMENT')),
    CONSTRAINT chk_account_status
        CHECK (status IN ('ACTIVE', 'FROZEN', 'CLOSED')),
    CONSTRAINT chk_currency_format
        CHECK (currency ~ '^[A-Z]{3}$')
);

-- ── Indexes ─────────────────────────────────────────────────────────────
CREATE INDEX idx_accounts_owner_id ON accounts (owner_id);
CREATE INDEX idx_accounts_status   ON accounts (status);
-- Composite index for "find all active accounts of owner" query
CREATE INDEX idx_accounts_owner_status ON accounts (owner_id, status);

-- ── Idempotency Table ────────────────────────────────────────────────────
-- Stores processed transaction IDs to prevent duplicate processing
-- from Kafka at-least-once delivery
CREATE TABLE processed_transactions (
    transaction_id  VARCHAR(100)    PRIMARY KEY,
    account_id      UUID            NOT NULL REFERENCES accounts(id),
    processed_at    TIMESTAMPTZ     NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_processed_tx_account ON processed_transactions (account_id);
-- Auto-purge old idempotency records after 7 days (run via pg_cron in production)
-- CREATE INDEX idx_processed_tx_time ON processed_transactions (processed_at);

-- ── Outbox Table (for reliable event publishing) ─────────────────────────
-- In production, replace the direct Kafka publish with the Outbox pattern:
-- 1. Write event to this table in the same DB transaction as the balance update
-- 2. A separate outbox poller reads pending events and publishes to Kafka
-- 3. Once confirmed published, mark as PUBLISHED
-- This guarantees no event is lost even if the app crashes after DB commit
CREATE TABLE outbox_events (
    id              UUID            PRIMARY KEY DEFAULT gen_random_uuid(),
    aggregate_type  VARCHAR(50)     NOT NULL,   -- e.g. 'Account'
    aggregate_id    VARCHAR(100)    NOT NULL,
    event_type      VARCHAR(100)    NOT NULL,
    payload         JSONB           NOT NULL,
    status          VARCHAR(20)     NOT NULL DEFAULT 'PENDING',
    created_at      TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    published_at    TIMESTAMPTZ,

    CONSTRAINT chk_outbox_status CHECK (status IN ('PENDING', 'PUBLISHED', 'FAILED'))
);

CREATE INDEX idx_outbox_pending ON outbox_events (status, created_at)
    WHERE status = 'PENDING';

-- ── Trigger: update updated_at automatically ─────────────────────────────
CREATE OR REPLACE FUNCTION update_updated_at_column()
RETURNS TRIGGER AS $$
BEGIN
    NEW.updated_at = NOW();
    RETURN NEW;
END;
$$ language 'plpgsql';

CREATE TRIGGER trg_accounts_updated_at
    BEFORE UPDATE ON accounts
    FOR EACH ROW EXECUTE FUNCTION update_updated_at_column();

COMMENT ON TABLE accounts IS 'Core bank accounts aggregate storage';
COMMENT ON COLUMN accounts.version IS 'Optimistic locking version — incremented by Hibernate on each UPDATE';
COMMENT ON COLUMN accounts.balance IS 'Current account balance in the account currency. Never stored as float.';
COMMENT ON TABLE processed_transactions IS 'Idempotency table for Kafka at-least-once delivery deduplication';
COMMENT ON TABLE outbox_events IS 'Transactional outbox for reliable Kafka event publishing';
