-- V1__create_transaction_schema.sql
-- ============================================================
-- Transaction Service - Schema
-- ============================================================

-- Transfer Sagas (saga state tracking)
CREATE TABLE transfer_sagas (
    transfer_id         VARCHAR(100)    PRIMARY KEY,
    source_account_id   VARCHAR(100)    NOT NULL,
    target_account_id   VARCHAR(100)    NOT NULL,
    amount              DECIMAL(19, 2)  NOT NULL,
    currency            CHAR(3)         NOT NULL,
    description         VARCHAR(500),
    idempotency_key     VARCHAR(200)    NOT NULL UNIQUE,
    status              VARCHAR(30)     NOT NULL,
    failure_reason      TEXT,
    created_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    updated_at          TIMESTAMPTZ     NOT NULL DEFAULT NOW(),
    completed_at        TIMESTAMPTZ,

    CONSTRAINT chk_saga_status CHECK (status IN (
        'INITIATED', 'FUNDS_RESERVED', 'FUNDS_CREDITED',
        'RESERVATION_FAILED', 'CREDIT_FAILED', 'REFUNDING', 'FAILED'
    )),
    CONSTRAINT chk_saga_amount CHECK (amount > 0)
);

CREATE INDEX idx_saga_source      ON transfer_sagas (source_account_id);
CREATE INDEX idx_saga_target      ON transfer_sagas (target_account_id);
CREATE INDEX idx_saga_status      ON transfer_sagas (status);
CREATE INDEX idx_saga_created     ON transfer_sagas (created_at DESC);

-- Transaction Records (double-entry ledger)
CREATE TABLE transaction_records (
    id                      VARCHAR(100)    PRIMARY KEY,
    account_id              VARCHAR(100)    NOT NULL,
    counterparty_account_id VARCHAR(100),
    type                    VARCHAR(30)     NOT NULL,
    amount                  DECIMAL(19, 2)  NOT NULL,    -- signed: positive=credit, negative=debit
    balance_after           DECIMAL(19, 2)  NOT NULL,
    currency                CHAR(3)         NOT NULL,
    reference_id            VARCHAR(100),
    description             VARCHAR(500),
    status                  VARCHAR(20)     NOT NULL DEFAULT 'COMPLETED',
    occurred_at             TIMESTAMPTZ     NOT NULL DEFAULT NOW(),

    CONSTRAINT chk_tx_type CHECK (type IN (
        'DEPOSIT', 'WITHDRAWAL', 'TRANSFER_DEBIT', 'TRANSFER_CREDIT',
        'REFUND', 'FEE', 'INTEREST'
    )),
    CONSTRAINT chk_tx_status CHECK (status IN (
        'PENDING', 'COMPLETED', 'FAILED', 'REFUNDED'
    ))
);

-- Compound index: account + time (most common query pattern)
CREATE INDEX idx_tx_account_time    ON transaction_records (account_id, occurred_at DESC);
CREATE INDEX idx_tx_reference       ON transaction_records (reference_id);
CREATE INDEX idx_tx_type            ON transaction_records (type);

COMMENT ON COLUMN transaction_records.amount IS
    'Signed amount: positive for credits (deposits, incoming transfers), negative for debits';
COMMENT ON TABLE transfer_sagas IS
    'Tracks the state of distributed transfer sagas across account-service operations';
