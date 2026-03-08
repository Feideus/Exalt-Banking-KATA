-- PostgreSQL initialization script
-- Creates both databases needed by the microservices

CREATE DATABASE bank_accounts;
CREATE DATABASE bank_transactions;

-- Grant permissions
GRANT ALL PRIVILEGES ON DATABASE bank_accounts    TO bank;
GRANT ALL PRIVILEGES ON DATABASE bank_transactions TO bank;
