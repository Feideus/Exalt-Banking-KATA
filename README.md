# 🏦 Bank Account Management — Microservices Architecture

A production-grade banking backend built with **Spring Boot 3**, **DDD**, **Kafka**, and the **Saga pattern**.

---

## Architecture Overview

```
┌─────────────────────────────────────────────────────────────────────┐
│                         API Gateway :8080                           │
│   (Rate Limiting · Circuit Breaker · Routing · CORS)                │
└───────────────┬─────────────────────────┬───────────────────────────┘
                │                         │
                ▼                         ▼
┌───────────────────────┐    ┌─────────────────────────┐
│   Account Service     │    │  Transaction Service     │
│         :8081         │    │         :8082            │
│                       │    │                          │
│  ● Create Account     │    │  ● Transaction History   │
│  ● Deposit            │    │  ● Transfer Status       │
│  ● Withdraw           │    │  ● Saga State Tracker    │
│  ● Transfer (Saga)    │    │                          │
│  ● Freeze/Close       │    │  PostgreSQL              │
│                       │    │  (bank_transactions)     │
│  PostgreSQL           │    └────────────┬─────────────┘
│  (bank_accounts)      │                 │
└──────────┬────────────┘                 │
           │                             │
           │      ┌──────────────────────┘
           │      │
           ▼      ▼
┌──────────────────────────────────────────┐
│                  KAFKA                   │
│                                          │
│  Topics:                                 │
│  ├── bank.account.events       (6 part.) │
│  ├── bank.transfer.events      (6 part.) │
│  ├── bank.transfer.events.dlq  (1 part.) │
│  ├── bank.notification.events  (3 part.) │
│  └── bank.audit.log            (3 part.) │
└──────────────────────────────────────────┘
                    │
                    ▼
     ┌─────────────────────────┐
     │   Notification Service  │
     │  ● Email / SMS / Push   │
     │  ● Fraud Alerts         │
     └─────────────────────────┘
```

---

## Module Structure

```
bank-microservices/
├── common-events/           # Shared Kafka event contracts
│   └── com.bank.common.events/
│       ├── DomainEvent.java        # Base interface
│       ├── KafkaTopics.java        # Topic name constants
│       ├── account/AccountEvent.java     # Sealed hierarchy
│       └── transaction/TransferEvent.java # Sealed hierarchy
│
├── account-service/         # Core banking aggregate (DDD)
│   └── com.bank.account/
│       ├── domain/          # ← Pure business logic (no Spring)
│       │   ├── model/
│       │   │   ├── Account.java       # Aggregate Root ⭐
│       │   │   ├── Money.java         # Value Object
│       │   │   ├── AccountId.java     # Value Object
│       │   │   ├── AccountType.java
│       │   │   └── AccountStatus.java
│       │   ├── event/
│       │   │   └── AccountDomainEvent.java  # Internal events (sealed)
│       │   ├── repository/
│       │   │   └── AccountRepository.java   # Port (interface)
│       │   └── exception/
│       ├── application/     # ← Use cases / Command handlers
│       │   ├── command/AccountCommands.java
│       │   ├── handler/AccountCommandHandler.java  # ⭐
│       │   └── port/AccountEventPublisher.java
│       ├── infrastructure/  # ← JPA, Kafka implementations
│       │   ├── persistence/
│       │   │   ├── entity/AccountJpaEntity.java    # @Version here
│       │   │   └── repository/AccountRepositoryImpl.java
│       │   ├── kafka/
│       │   │   ├── producer/AccountKafkaEventPublisher.java
│       │   │   └── consumer/TransferSagaConsumer.java  # ⭐
│       │   └── config/KafkaConfig.java
│       └── interfaces/rest/
│           ├── AccountController.java
│           ├── GlobalExceptionHandler.java
│           └── dto/
│
├── transaction-service/     # History + Saga state tracking
│   └── com.bank.transaction/
│       ├── domain/
│       │   └── model/
│       │       ├── TransferSaga.java     # Saga state machine ⭐
│       │       ├── SagaStatus.java
│       │       └── TransactionRecord.java
│       ├── application/saga/
│       │   └── TransferSagaTracker.java  # Kafka consumer ⭐
│       └── interfaces/rest/
│           └── TransactionController.java
│
├── notification-service/    # Event-driven notifications
├── api-gateway/             # Spring Cloud Gateway
└── docker-compose.yml
```

---

## Key Design Decisions

### 1. Domain-Driven Design (DDD)

**Aggregate Root — `Account`**
- All state changes go through the aggregate, which enforces invariants.
- No public setters. State changes only via domain methods (`deposit()`, `withdraw()`, etc.)
- Domain events are accumulated inside the aggregate and pulled after successful persistence.

**Value Objects — `Money`, `AccountId`**
- `Money` wraps `BigDecimal + Currency`. Never use `double` or `float` for money.
- Operations on `Money` return new instances (immutability).
- `AccountId` wraps `UUID` to prevent primitive obsession.

**Layered Architecture (per service)**
```
interfaces/rest   → thin HTTP adapters
application/      → use-case orchestration, transactions
domain/           → business logic (no framework dependencies)
infrastructure/   → JPA, Kafka, external APIs
```

---

### 2. Concurrency Strategy

**Optimistic Locking (`@Version`)** — Default for all account operations.
```java
@Version
private Long version;  // Hibernate adds WHERE version=? to every UPDATE
```
- Concurrent deposits/withdrawals are serialized at DB level.
- The "loser" gets `OptimisticLockingFailureException` → client retries.
- Low contention = high throughput (no blocking).

**Pessimistic Locking (`SELECT FOR UPDATE`)** — Used for transfers.
```java
@Lock(LockModeType.PESSIMISTIC_WRITE)
Optional<Account> findByIdWithPessimisticLock(UUID id);
```
- During a transfer, the source account is locked for the entire saga step.
- Prevents two concurrent transfers from over-drawing the same account.
- **Deadlock prevention**: always lock accounts in ascending ID order.

**Why different strategies?**

| Operation | Strategy | Reason |
|-----------|----------|--------|
| Deposit   | Optimistic | Low conflict — many deposits rarely collide |
| Withdraw  | Optimistic | Same |
| Transfer  | Pessimistic | MUST guarantee fund availability atomically |
| Read      | None | Eventual consistency acceptable for balance reads |

---

### 3. Transfer Saga (Choreography)

The Saga pattern handles distributed transactions across service boundaries without a 2PC (two-phase commit).

```
Client                account-service            kafka              transaction-service
  │                        │                       │                      │
  │──POST /transfers───────►│                       │                      │
  │◄─202 Accepted──────────│                       │                      │
  │                        │──TransferRequested────►│──────────────────────►│ (records INITIATED)
  │                        │◄─TransferRequested─────│                      │
  │                        │ (debit source)         │                      │
  │                        │──MoneyReserved─────────►│──────────────────────►│ (records FUNDS_RESERVED)
  │                        │◄─MoneyReserved──────────│                      │
  │                        │ (credit target)         │                      │
  │                        │──MoneyCredited──────────►│──────────────────────►│ (records FUNDS_CREDITED)
  │                        │                         │                      │
  │──GET /transfers/{id}───────────────────────────────────────────────────►│
  │◄─{status: "FUNDS_CREDITED"}─────────────────────────────────────────────│
```

**Compensation (on credit failure):**
```
account-service: debit source ──► MoneyReserved
account-service: credit target FAILS ──► CreditFailed (published)
account-service: consumes CreditFailed ──► refunds source ──► MoneyRefunded
transaction-service: marks saga FAILED, marks debit REFUNDED
```

---

### 4. Idempotency

Kafka guarantees **at-least-once** delivery. Every financial operation uses an idempotency key:

```java
// Before processing any deposit/withdrawal:
if (accountRepository.existsByTransactionId(cmd.transactionId())) {
    return; // already processed — skip safely
}
// Process + store transactionId in same DB transaction
```

The `processed_transactions` table stores seen IDs. This is **inside the same `@Transactional` block** as the balance update, so it's atomic.

For the REST API, clients send `Idempotency-Key: <uuid>` header with every mutating request.

---

### 5. Event Publishing — Outbox Pattern

```
PROBLEM: App crashes after DB commit, before Kafka publish → event lost.

SOLUTION (implemented as outbox_events table):
┌───────────────────────────────────────────────────────┐
│  @Transactional                                       │
│  1. UPDATE accounts SET balance = balance - amount    │
│  2. INSERT INTO outbox_events (payload, status=PENDING│
│  COMMIT                                               │
└───────────────────────────────────────────────────────┘
                 ↓  (separate process / scheduler)
┌───────────────────────────────────────────────────────┐
│  SELECT * FROM outbox_events WHERE status = 'PENDING' │
│  kafka.send(event)                                    │
│  UPDATE outbox_events SET status = 'PUBLISHED'        │
└───────────────────────────────────────────────────────┘
```
The `outbox_events` table is defined in the migration. The full polling scheduler is a TODO — currently events are published directly (simplified version).

---

### 6. Kafka Configuration Rationale

| Setting | Value | Why |
|---------|-------|-----|
| `acks=all` | Producer | No data loss — all replicas must confirm |
| `enable.idempotence=true` | Producer | Exactly-once at producer level |
| `max.in.flight.requests.per.connection=1` | Producer | Preserve message ordering |
| `isolation.level=read_committed` | Consumer | Only read committed messages |
| `enable.auto.commit=false` | Consumer | Manual commit after processing |
| Message key = accountId | Topic | Ordering per account within partition |

---

## API Reference

### Account Service (via gateway at :8080)

| Method | Path | Description | Idempotency-Key |
|--------|------|-------------|-----------------|
| `POST` | `/api/v1/accounts` | Create account | No |
| `GET` | `/api/v1/accounts/{id}` | Get account details | No |
| `POST` | `/api/v1/accounts/{id}/deposit` | Deposit money | Required |
| `POST` | `/api/v1/accounts/{id}/withdraw` | Withdraw money | Required |
| `POST` | `/api/v1/transfers` | Initiate transfer (async) | Required |
| `POST` | `/api/v1/accounts/{id}/freeze` | Freeze account | No |
| `DELETE` | `/api/v1/accounts/{id}` | Close account | No |

### Transaction Service

| Method | Path | Description |
|--------|------|-------------|
| `GET` | `/api/v1/accounts/{id}/transactions` | Paginated history |
| `GET` | `/api/v1/transfers/{transferId}` | Transfer status |
| `GET` | `/api/v1/accounts/{id}/transfers` | Account transfers |

### Example Requests

```bash
# Create account
curl -X POST http://localhost:8080/api/v1/accounts \
  -H "Content-Type: application/json" \
  -d '{"ownerId":"user-1","accountType":"CHECKING","initialBalance":1000.00,"currency":"EUR"}'

# Deposit
curl -X POST http://localhost:8080/api/v1/accounts/{id}/deposit \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"amount":500.00,"currency":"EUR","description":"Salary"}'

# Transfer
curl -X POST http://localhost:8080/api/v1/transfers \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: $(uuidgen)" \
  -d '{"sourceAccountId":"acc-1","targetAccountId":"acc-2","amount":200.00,"currency":"EUR"}'

# Check transfer status (poll until terminal)
curl http://localhost:8080/api/v1/transfers/{transferId}
```

---

## Getting Started

```bash
# 1. Start infrastructure
docker-compose up -d

# 2. Wait for Kafka topics to be created
docker-compose logs -f kafka-init

# 3. Build all modules
./mvnw clean install -DskipTests

# 4. Start services (each in a separate terminal)
./mvnw spring-boot:run -pl account-service
./mvnw spring-boot:run -pl transaction-service
./mvnw spring-boot:run -pl notification-service
./mvnw spring-boot:run -pl api-gateway

# 5. View Kafka messages
open http://localhost:8090  # Kafka UI

# 6. Run tests
./mvnw test -pl account-service
```

---

## Technology Stack

| Component | Technology | Version |
|-----------|-----------|---------|
| Language | Java 21 | LTS |
| Framework | Spring Boot | 3.2.x |
| Messaging | Apache Kafka | 7.6 (CP) |
| Database | PostgreSQL | 16 |
| Migrations | Flyway | 10.x |
| Gateway | Spring Cloud Gateway | 2023.0 |
| Rate Limiting | Redis | 7 |
| Observability | Prometheus + Grafana | latest |
| Testing | JUnit 5 + Testcontainers | - |

---

## Production Checklist

- [ ] Replace direct Kafka publish with full Outbox pattern + poller
- [ ] Add JWT authentication (Spring Security + Keycloak)
- [ ] Add distributed tracing (Micrometer Tracing + Zipkin/Jaeger)
- [ ] Add per-user rate limiting (JWT sub instead of IP)
- [ ] Scale Kafka to 3+ brokers with replication-factor=3
- [ ] Configure Kafka Schema Registry (Avro/Protobuf instead of JSON)
- [ ] Add database read replicas for transaction history queries
- [ ] Implement account statement generation (PDF export)
- [ ] Add fraud detection service subscribing to `bank.account.events`
- [ ] Implement CQRS read model with Elasticsearch for advanced account search
