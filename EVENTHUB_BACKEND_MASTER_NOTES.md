# EventHub: Complete Architectural, Theoretical & Interview Master Notes

---

## 📌 Document Overview & Purpose
This document provides an exhaustive, theoretical, and architectural breakdown of the **EventHub** distributed event ticketing and gate validation platform. It is crafted specifically for:
1. **Deep System Understanding**: Gaining a crystal-clear conceptual mental model of how every sub-system interacts under real-world conditions.
2. **Rapid & Thorough Revision**: Reviewing distributed systems patterns, database transaction lifecycles, and security paradigms before technical reviews.
3. **High-Level Technical Interviews**: Articulating engineering trade-offs, concurrency control models, failure recovery strategies, and distributed transaction solutions without resorting to brief or superficial answers.

> [!NOTE]
> This guide focuses primarily on the **Backend Distributed Architecture, Database Design, Concurrency Control, Security, Messaging, and Scaling Subsystems**, along with critical end-to-end fixes across payment, queue, and deployment boundaries.

## 🔥 Recent Architecture & Bug-Fix Highlights (Highlighted Updates)

> [!IMPORTANT]
> **Recently Added & Fixed — Review These Before Interviews!**
> - **✨ Virtual Waiting Room (`WaitingRoomService` + Frontend Integration):** Redis-backed FIFO queue (`ZADD` / `ZPOPMIN`) admits flash-sale attendees in batches (`batch-size: 200` every `5s`) with a `300s` checkout pass (`require-pass: true`). Fixed [EventDetailsPage.tsx](file:///d:/SPRINGBOOT/EventHub/frontend/src/pages/EventDetailsPage.tsx) and added [waitingRoom.ts](file:///d:/SPRINGBOOT/EventHub/frontend/src/lib/waitingRoom.ts) so the UI joins `/waiting-room/join` and polls `/waiting-room/status` until `ADMITTED` before creating an order.
> - **✨ Redis Inventory Gate (`RedisInventoryGateService`):** Atomic Redis Lua check rejects sold-out requests in memory before acquiring any PostgreSQL connection or row lock.
> - **✨ PostgreSQL Read Replica Routing (`ReadReplicaRoutingDataSource`):** Automatically routes `@Transactional(readOnly = true)` reads (public catalog browsing, organizer analytics) to the read replica (`5433`), keeping the primary DB (`5432`) free for ticket locks and writes.
> - **✨ Distributed Scheduler Locking (`ShedLockConfig`):** Uses JDBC `@SchedulerLock` on the reservation expiry reaper, outbox publisher, and waiting-room batch admitter so multiple backend instances never run duplicate cron jobs.
> - **🛠️ Payment Retry Auto-Refund Fix (`RazorpayWebhookService`):** `payment.failed` no longer marks reservations `EXPIRED` immediately. Keeping status `PENDING_PAYMENT` lets users retry on the same Razorpay order without triggering `refundLatePayment`; abandoned checkouts still expire cleanly after 15 minutes.
> - **🛠️ Used-Ticket & Started-Event Refund Block (`TicketServiceImpl`):** `cancelTicket` now blocks cancellation/refund if the ticket already has a `VALID` gate scan or if `event.getStart()` has passed, preventing post-entry refund abuse.
> - **🛠️ Half-Registered Keycloak Cleanup (`KeycloakAdminService`):** `registerUser` wraps password setup, role mapping, and PostgreSQL save in a compensating `catch` block (`deleteUserInKeycloak`) so failed sign-ups delete the orphan Keycloak account cleanly and don't block future registration.
> - **🛠️ RabbitMQ Retry Limit & Dead-Letter Queues (`RabbitMQConfig`):** Configured `eventhub.dlx` + `email.ticket.confirmation.dlq` / `waitlist.ticket.released.dlq` and 3-attempt exponential backoff retries (`default-requeue-rejected=false`) to prevent infinite SMTP retry loops.
> - **🛠️ Client Checkout Signature Verification (`PaymentVerificationController`):** Added `POST /api/v1/payments/verify` verifying `razorpay_order_id`, `razorpay_payment_id`, and `razorpay_signature` directly after Razorpay checkout on localhost.
> - **🛠️ Docker `502` & Local Proxy Port Fix (`compose.production.yml` & `vite.config.ts`):** Set `SERVER_PORT: 8080` on the Docker `backend` service so `nginx.conf` (`proxy_pass http://backend:8080`) connects cleanly, and set `vite.config.ts` default `/api` target to `http://localhost:8081`.
> - **✨ Local Razorpay Demo Mode (`DemoPaymentController`):** Added `app.razorpay.demo-mode` toggle to simulate Razorpay `payment.captured` webhooks locally end-to-end.

---

# 1. Executive Summary & System Philosophy

### 1.1 The Core Problem Domain: High-Concurrency Flash Ticket Sales
Online ticketing platforms operate under extreme operational asymmetry. During normal operations, the platform experiences low-to-moderate read and write traffic. However, during a **flash ticket sale** (e.g., high-demand concerts, major sports tournaments):
- Tens of thousands of concurrent users attempt to reserve a strictly limited pool of tickets (e.g., 500 VIP passes) within the span of seconds.
- Every write operation contends for the exact same database records (inventory counters).
- Network instability causes users to repeatedly click "Buy Now", sending duplicate requests.
- Payment processing introduces high asynchronous latency (5 to 15 seconds for users to authenticate OTPs on external payment gateways).
- Physical venue gates present fraud risks, including screenshot sharing, barcode spoofing, and duplicate gate check-in attempts (the "passback" attack).

### 1.2 EventHub Architectural Objectives
EventHub addresses these challenges through five foundational distributed systems principles:
1. **Zero Overselling Guarantee (ACID Compliance):** Under arbitrary concurrency, not a single ticket beyond the configured inventory quota may ever be reserved or sold.
2. **Decoupled Asynchronous Payment Reconciliation:** Checkout initiates an atomic reservation hold (15 minutes), decoupling inventory deduction from external banking network latency.
3. **Transactional Integrity Across Service Boundaries (Transactional Outbox Pattern):** Eliminates distributed 2-Phase Commit (2PC) overhead while guaranteeing at-least-once message delivery to message brokers without lost events or dual-write inconsistencies.
4. **Resilient Rate Limiting & Scalper Mitigation:** Employs an in-memory, distributed Token Bucket algorithm executed atomically in Redis via Lua scripts to thwart automated bot scrapers.
5. **Physical Venue Fraud Prevention:** Features cryptographically decoupled QR tokens and an atomic anti-passback state engine ensuring each issued ticket is admitted strictly once.

---

# 2. End-to-End System Architecture & Data Flow

### 2.1 High-Level Architecture Topology

```
                              ┌─────────────────────────────────────────┐
                              │      Keycloak Identity Provider         │
                              │    (OAuth2 / OpenID Connect / JWT)      │
                              └────────────────────┬────────────────────┘
                                                   │ Bearer Token
                                                   ▼
┌─────────────────────────┐       ┌─────────────────────────────────────────┐
│     Client Requests     │ ────► │       Spring Security Filter Chain      │
│  (REST / HTTPS Calls)   │       │  - OAuth2 Resource Server Verification  │
└─────────────────────────┘       │  - Custom JwtAuthenticationConverter    │
                                  │  - JIT UserProvisioningFilter           │
                                  │  - Distributed Redis RateLimiterFilter  │
                                  └────────────────────┬────────────────────┘
                                                       │
                                                       ▼
                                  ┌─────────────────────────────────────────┐
                                  │        Spring Boot Core Services        │
                                  │           (Java 21 / Spring 3)          │
                                  └───────┬────────────┬────────────┬───────┘
                                          │            │            │
                     ┌────────────────────┘            │            └───────────────────┐
                     ▼                                 ▼                                ▼
       ┌──────────────────────────┐       ┌─────────────────────────┐      ┌─────────────────────────┐
       │   PostgreSQL 16 (ACID)   │       │  Razorpay Payment API   │      │    Google ZXing Engine  │
       │ - Atomic Row Locking     │       │ - Order Initialization  │      │ - Cryptographic QR Gen  │
       │ - 15-Minute TTL Holds    │       │ - Webhook Notifications │      │ - Reed-Solomon Codec    │
       │ - Outbox Event Records   │       │ - Refund Processing     │      │ - Base64 PNG Streaming  │
       └─────────────┬────────────┘       └────────────┬────────────┘      └─────────────────────────┘
                     │                                 │ HMAC-SHA256
                     │ Outbox Table Poller             ▼ Webhook Event
                     │ (findPendingForUpdate) ┌─────────────────────────┐
                     └───────────────────────►│        RabbitMQ         │
                                              │     Topic Exchange      │
                                              └────────────┬────────────┘
                                                           │
                                ┌──────────────────────────┴──────────────────────────┐
                                ▼                                                     ▼
                  ┌───────────────────────────┐                         ┌───────────────────────────┐
                  │    Email Worker Queue     │                         │   Waitlist Worker Queue   │
                  │ Sends rich HTML receipts  │                         │ Auto-promotes attendees   │
                  │     via SMTP relay        │                         │  on cancelled tickets     │
                  └───────────────────────────┘                         └───────────────────────────┘
```

### 2.2 The 5-Stage Life Cycle of a Flash Sale Purchase

```mermaid
sequenceDiagram
    autonumber
    actor Attendee
    participant Filter as Security & Rate Limiter
    participant TicketSvc as TicketReservationService
    participant DB as PostgreSQL 16
    participant RZP as Razorpay Gateway
    participant Webhook as RazorpayWebhookService
    participant Outbox as Outbox Table & Publisher
    participant MQ as RabbitMQ Broker
    participant Workers as Email & Waitlist Workers

    Attendee->>Filter: POST /events/{eId}/ticket-types/{tId}/tickets (Idempotency-Key)
    Filter->>Filter: Check Redis Token Bucket (Lua) & Verify JWT
    Filter->>TicketSvc: Forward validated request
    TicketSvc->>DB: Atomic Decrement (available_quantity > 0)
    Note over TicketSvc,DB: Holds inventory for 15 minutes in PENDING_PAYMENT state
    TicketSvc->>RZP: Create payment order with exact amount (in paise)
    TicketSvc-->>Attendee: Return Razorpay Order ID & Key ID
    
    Attendee->>RZP: Submits Payment on Payment Modal
    RZP->>Webhook: Asynchronous Webhook (X-Razorpay-Signature: HMAC-SHA256)
    Webhook->>Webhook: Validate HMAC-SHA256 Signature
    Webhook->>DB: Atomically Transition Ticket to PURCHASED & Generate QR Pass
    Webhook->>DB: Insert TICKET_PURCHASED into outbox_messages (Same DB Transaction)
    
    Outbox->>DB: Poll pending outbox entries (PESSIMISTIC_WRITE lock)
    Outbox->>MQ: Publish to eventhub.exchange (routingKey: ticket.purchased)
    MQ->>Workers: Route to email.ticket.confirmation.queue
    Workers->>Attendee: Dispatch HTML Pass via SMTP
```

---

# 3. Domain Model & Relational Database Architecture

### 3.1 Relational Schema Blueprint

The database architecture is designed with strict Third Normal Form (3NF) relational constraints, foreign keys with referential integrity, and dedicated composite indexing for high-frequency queries.

```
┌─────────────────────────────────┐                ┌─────────────────────────────────┐
│              users              │                │             events              │
├─────────────────────────────────┤                ├─────────────────────────────────┤
│ PK  id            : UUID        │ 1            * │ PK  id            : UUID        │
│     name          : VARCHAR     │◄───────────────┤ FK  organizer_id  : UUID        │
│     email         : VARCHAR(UQ) │                │     name          : VARCHAR     │
│     role          : VARCHAR     │                │     venue         : VARCHAR     │
│     auth_provider : VARCHAR     │                │     event_start   : TIMESTAMP   │
│     provider_id   : VARCHAR     │                │     event_end     : TIMESTAMP   │
│     created_at    : TIMESTAMP   │                │     sales_start   : TIMESTAMP   │
│     updated_at    : TIMESTAMP   │                │     sales_end     : TIMESTAMP   │
└────────────────┬────────────────┘                │     status        : VARCHAR     │
                 │ 1                               └────────────────┬────────────────┘
                 │                                                  │ 1
                 │                                                  │
                 │                                                  │ *
                 │                                 ┌────────────────┴────────────────┐
                 │                                 │          ticket_types           │
                 │                                 ├─────────────────────────────────┤
                 │                                 │ PK  id                 : UUID   │
                 │                                 │ FK  event_id           : UUID   │
                 │                                 │     name               : VARCHAR│
                 │                                 │     price              : FLOAT  │
                 │                                 │     total_available    : INT    │
                 │                                 │     available_quantity : INT    │
                 │                                 │     version            : BIGINT │
                 │                                 └────────────────┬────────────────┘
                 │                                                  │ 1
                 │ *                                                │ *
┌────────────────┴────────────────┐                ┌────────────────┴────────────────┐
│       ticket_reservations       │                │             tickets             │
├─────────────────────────────────┤                ├─────────────────────────────────┤
│ PK  id              : UUID      │ 1            1 │ PK  id                  : UUID  │
│ FK  ticket_id       : UUID (UQ) ├────────────────┤ FK  ticket_type_id      : UUID  │
│ FK  ticket_type_id  : UUID      │                │ FK  purchaser_id        : UUID  │
│ FK  purchaser_id    : UUID      │                │     status              : VARCHAR
│     idempotency_key : VARCHAR   │                │     razorpay_order_id   : VARCHAR(UQ)
│     amount_paise    : BIGINT    │                │     razorpay_payment_id : VARCHAR(UQ)
│     status          : VARCHAR   │                │     created_at          : TIMESTAMP
│     expires_at      : TIMESTAMP │                │     updated_at          : TIMESTAMP
│     inventory_held  : BOOLEAN   │                └───────┬───────────────────┬─────┘
└─────────────────────────────────┘                        │ 1                 │ 1
                                                           │                   │
                                                           │ *                 │ *
                                          ┌────────────────┴───────┐   ┌───────┴────────────────┐
                                          │        qr_codes        │   │   ticket_validations   │
                                          ├────────────────────────┤   ├────────────────────────┤
                                          │ PK  id         : UUID  │   │ PK  id          : UUID │
                                          │ FK  ticket_id  : UUID  │   │ FK  ticket_id   : UUID │
                                          │     status     : VARCHAR   │     status      : VARCHAR
                                          │     value      : TEXT  │   │     method      : VARCHAR
                                          │     created_at : TIME  │   │     created_at  : TIME │
                                          └────────────────────────┘   └────────────────────────┘
```

#### Additional Supporting Relational Tables:
- **`waitlist_entries`**: Maintains a chronological FIFO waiting queue linked to `ticket_type_id` and `user_id`, tracking queue position and status (`WAITING`, `NOTIFIED`).
- **`outbox_messages`**: Transactional Outbox record queue storing payload, domain event type (`TICKET_PURCHASED`, `TICKET_RELEASED`), execution attempts, and lock status.
- **`event_photos`**: Manages event image metadata, file sizes, MIME types, and physical file paths with user-to-event quota constraints.
- **`user_attending_events` & `user_staffing_events`**: Junction tables for many-to-many role relationships (Attendees attending events and Staff authorized to validate tickets at specific events).

---

### 3.2 State Machines & Entity Lifecycles

#### A. Ticket & Reservation State Machine
Every ticket begins in an unconfirmed holding pattern and transitions deterministically based on payment events, cancellations, or timer expirations:

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT: Hold Inventory (Atomic Decrement)
    
    PENDING_PAYMENT --> PURCHASED: Webhook (payment.captured / order.paid)
    PENDING_PAYMENT --> EXPIRED: Background Scanner (Timeout > 15 mins) OR payment.failed
    PENDING_PAYMENT --> CANCELLED: Attendee manual cancellation
    
    PURCHASED --> REFUND_PENDING: Attendee requests cancellation & refund
    REFUND_PENDING --> CANCELLED: Webhook (refund.processed)
    
    EXPIRED --> [*]: Inventory Released to Pool & Outbox Notified
    CANCELLED --> [*]: Inventory Released to Pool & Outbox Notified
    PURCHASED --> [*]: Attendee checks in at venue gate
```

#### B. QR Code State Machine
The QR code governs physical access at the venue entrance:
- **`ACTIVE`**: The ticket is confirmed, purchased, and eligible for venue admission.
- **`USED`**: The ticket has been presented at the gate and validated by staff. Any subsequent presentation is marked **`INVALID`** to prevent passback fraud.

#### C. Waitlist State Machine
- **`WAITING`**: The attendee joined the waitlist after a tier sold out. They maintain a strict FIFO position based on `created_at`.
- **`NOTIFIED`**: A previously reserved or purchased ticket was cancelled or expired. The worker dequeued the user and dispatched an email notification alerting them that a slot opened up.

---

### 3.3 Database Indexing Strategy & Performance Rationales

In high-concurrency systems, table scans under high query volume lead to thread exhaustion and database connection pool starvation. EventHub enforces specific composite and unique B-Tree indexes:

| Table | Index Columns | Index Type | Engineering Justification |
| :--- | :--- | :--- | :--- |
| `tickets` | `(razorpay_order_id)` | **Unique Index** | Guarantees instant sub-millisecond lookup when Razorpay sends webhook callbacks; prevents double-linking an order. |
| `tickets` | `(razorpay_payment_id)`| **Unique Index** | Ensures idempotent webhook processing; prevents re-crediting the same transaction. |
| `tickets` | `(purchaser_id, created_at)` | **Composite B-Tree** | Optimizes attendee dashboard query: "Show my tickets, ordered by most recent purchase" with zero file sorts. |
| `ticket_reservations`| `(purchaser_id, idempotency_key)` | **Unique Index** | Enforces database-level idempotency; guarantees two simultaneous clicks cannot create two distinct holds. |
| `ticket_reservations`| `(status, expires_at)` | **Composite B-Tree** | Powers the background reservation reaper; allows the scanner to fetch abandoned carts (`status = 'PENDING_PAYMENT' AND expires_at <= NOW()`) instantly without scanning active rows. |
| `waitlist_entries` | `(ticket_type_id, status, created_at)` | **Composite B-Tree** | Enables $O(1)$ FIFO retrieval of the exact next attendee in line (`ORDER BY created_at ASC LIMIT 1`). |
| `outbox_messages` | `(processed_at, created_at)` | **Composite B-Tree** | Allows the message dispatcher to scan only un-published events (`processed_at IS NULL`) ordered chronologically. |
| `events` | `(status)` and `(organizer_id, status)` | **B-Tree** | Accelerates the public catalog display and organizer management listings. |

---

# 4. Concurrency Control & The Zero-Overselling Inventory Engine

### 4.1 The Concurrency Hotspot Problem
Consider a concert where exactly **1 VIP ticket** remains. At 10:00:00.000 AM, User A and User B both submit a purchase request simultaneously:
1. Under traditional read-then-write logic:
   - Thread A queries: `SELECT available_quantity FROM ticket_types WHERE id = ?` $\to$ Returns `1`.
   - Thread B queries: `SELECT available_quantity FROM ticket_types WHERE id = ?` $\to$ Returns `1`.
   - Thread A evaluates: `1 > 0`, decrements to `0`, saves to DB.
   - Thread B evaluates: `1 > 0`, decrements to `0`, saves to DB.
2. **Outcome:** Two tickets were sold, but only one existed in physical inventory. This is the classic **Lost Update Problem** resulting in **inventory overselling**.

### 4.2 Optimistic vs. Pessimistic Concurrency Control

In software engineering, two primary concurrency strategies exist:

```
┌────────────────────────────────────────────────────────┐
│             Optimistic Concurrency Control             │
│                (Application-Level @Version)            │
├────────────────────────────────────────────────────────┤
│ • Assumption: Collisions are rare.                     │
│ • Mechanics: Each row has a version integer. Updates   │
│   check WHERE version = expectedVersion.               │
│ • Behavior under Hotspots: In a flash sale with 1,000  │
│   requests competing for 1 item, 1 request succeeds;   │
│   the other 999 fail immediately with                  │
│   OptimisticLockException, requiring complex retries.  │
│ • Evaluation: High CPU waste, connection churning,     │
│   and poor user experience under flash sale load.      │
└────────────────────────────────────────────────────────┘

                           VS

┌────────────────────────────────────────────────────────┐
│             Pessimistic Concurrency Control            │
│              (Database-Level Atomic Locks)             │
├────────────────────────────────────────────────────────┤
│ • Assumption: Collisions are guaranteed and frequent.  │
│ • Mechanics: Acquires explicit row-level locks         │
│   (SELECT ... FOR UPDATE) or executes single-statement │
│   atomic UPDATE operations in PostgreSQL.              │
│ • Behavior under Hotspots: Database engine serializes  │
│   writes at the row level; requests queue in order,    │
│   safely decrementing available count until 0.         │
│ • Evaluation: Absolute ACID guarantee, zero lost       │
│   updates, deterministic throughput.                   │
└────────────────────────────────────────────────────────┘
```

### 4.3 EventHub's Hybrid Implementation: Atomic Conditional Decrement
Rather than holding long-running coarse-grained database locks that block readers, EventHub utilizes an **Atomic Conditional Decrement** inside `TicketTypeRepository`:

```sql
UPDATE ticket_types
SET available_quantity = available_quantity - 1,
    version = version + 1
WHERE id = :ticketTypeId
  AND available_quantity > 0;
```

#### Why is this theoretically invincible against overselling?
1. **PostgreSQL Row-Level Write Locks:** The moment PostgreSQL evaluates an `UPDATE` statement targeting a specific primary key (`id = :ticketTypeId`), it automatically acquires an exclusive write lock (`RowExclusiveLock`) on that exact row for the duration of the statement.
2. **Atomic Condition Check:** The predicate `AND available_quantity > 0` is evaluated by PostgreSQL's execution engine *while holding the lock*. 
3. **Deterministic Row Count Feedback:**
   - If a row had `available_quantity = 1`, the row is decremented and PostgreSQL returns an update count of `1`.
   - If the row had `available_quantity = 0`, the predicate fails, the update does not modify the row, and PostgreSQL returns an update count of `0`.
4. **Zero Dirty Reads:** The application inspects the returned integer. If the count is `0`, it immediately throws `TicketSoldOutException`, preventing the creation of any ticket or reservation records.

### 4.4 The 15-Minute Reservation Hold Pattern
When a user begins checkout, the application does not mark the ticket as `PURCHASED` immediately because payment has not been collected. However, it cannot leave the inventory unreserved, or another user will grab it before payment completes.

**The Solution:**
1. Atomically decrement `available_quantity`.
2. Create a `Ticket` entity with status `PENDING_PAYMENT`.
3. Create a `TicketReservation` entity with `expires_at = NOW() + 15 MINUTES` and `inventory_held = true`.
4. Snapshot the checkout price (`amount_paise`) inside the reservation to protect the buyer from organizer price changes mid-checkout.
5. If the buyer completes payment on Razorpay within 15 minutes, the webhook confirms the reservation.
6. If the buyer abandons checkout or their card is declined, the reservation expires and the inventory is reclaimed.

### 4.5 The Background Reservation Reaper
What happens when a user reserves a ticket and closes their browser tab? Without active intervention, that seat would remain blocked forever ("inventory leakage").

EventHub solves this using `TicketReservationExpiryService`:
- Runs on a scheduled background cadence (`@Scheduled(fixedDelayString = "${app.ticket-reservation.scan-delay-ms:60000}")`).
- Queries expired reservations in batches using a pessimistic lock:
  ```sql
  SELECT r FROM TicketReservation r
  JOIN FETCH r.ticket t
  JOIN FETCH r.ticketType tt
  WHERE r.status = 'PENDING_PAYMENT'
    AND r.expiresAt <= :now
  ORDER BY r.expiresAt
  ```
- Marked with `@Lock(LockModeType.PESSIMISTIC_WRITE)` (`SELECT ... FOR UPDATE`), and guarded across scaled instances with **`@SchedulerLock`** (`ShedLockConfig` backed by `shedlock` table in PostgreSQL), ensuring multiple backend nodes neither execute duplicate cron runs nor process the same reservation twice.
- For every expired record:
  1. Transitions `reservation.status` to `EXPIRED`.
  2. Transitions `ticket.status` to `EXPIRED`.
  3. Increments inventory back to the pool (`ticketTypeRepository.releaseOne(ticketTypeId)` and `redisInventoryGate.releaseSeat(...)`).
  4. Enqueues a `TICKET_RELEASED` event into the Outbox table so waiting attendees can be notified.

### 4.6 Flash-Sale Crowd Control & Scaling Layers (`Waiting Room`, `Redis Gate`, `Read Replicas`, `ShedLock`)
To keep PostgreSQL responsive when thousands of users hit checkout simultaneously:
1. **Virtual Waiting Room (`WaitingRoomService`):** Users join a Redis sorted-set FIFO queue (`POST /api/v1/events/{eventId}/waiting-room/join`). A ShedLock-guarded scheduler pops batches (`ZPOPMIN`, default 200 every 5s) and issues short-lived Redis checkout passes (`pass-ttl-seconds: 300`). `TicketReservationService.reserve` rejects checkout unless `hasValidCheckoutPass` succeeds (`app.waiting-room.require-pass=true`), and the frontend polls `/waiting-room/status` until `ADMITTED`.
2. **Redis Inventory Gate (`RedisInventoryGateService`):** Before touching PostgreSQL, an atomic Lua script decrements cached ticket stock in Redis (and rolls back via `TransactionSynchronization` if the DB transaction fails). Sold-out bursts fail immediately in memory without wasting DB pool connections.
3. **Read/Write Split (`ReadReplicaRoutingDataSource`):** Extends Spring's `AbstractRoutingDataSource` using `TransactionSynchronizationManager.isCurrentTransactionReadOnly()` to send `@Transactional(readOnly = true)` queries to a PostgreSQL read replica (`REPLICA_DATASOURCE_URL`), keeping primary connections dedicated to reservations and payments.
4. **Multi-Instance Cron Coordination (`ShedLock`):** `WaitingRoomService`, `TicketReservationExpiryService`, and `OutboxService` use `@SchedulerLock` so horizontal scaling (multiple ports behind Eureka + API Gateway) never double-admits batches or double-publishes outbox rows.

---

# 5. Distributed Idempotency: Eliminating Duplicate Transactions

### 5.1 The Idempotency Problem in Network Communication
In distributed systems, networks are inherently unreliable. When a client sends a purchase request:
- The request reaches the server, inventory is reserved, and the payment gateway order is created.
- However, during the response transit back to the client, the network drops or experiences a timeout.
- The client receives a network error or the user panics and clicks "Pay Now" a second time.
- Without idempotency, a second purchase transaction would be created, deducting another ticket and charging the user twice.

### 5.2 The `Idempotency-Key` Protocol in EventHub
EventHub implements the standard distributed idempotency pattern:
1. Every purchase request requires a client-generated UUID header: `Idempotency-Key: <unique-uuid>`.
2. **Application Level Check:**
   `TicketReservationService` checks if `(purchaser_id, idempotency_key)` already exists:
   - If found: It validates that the parameters (event ID, ticket type ID) match the original request. If they match, it returns the existing reservation without decrementing inventory again.
   - If the same key is reused for a *different* ticket type, it throws `IdempotencyConflictException` (HTTP 409 Conflict).
3. **Database Level Guarantee:**
   A unique database constraint guarantees that even if two identical requests arrive in parallel on two separate server threads at the exact same microsecond:
   ```sql
   CONSTRAINT uk_reservation_user_idempotency UNIQUE (purchaser_id, idempotency_key);
   ```
   One thread succeeds; the second thread triggers a `DataIntegrityViolationException`.
4. **Graceful Collision Recovery:**
   `TicketTypeServiceImpl` catches `DataIntegrityViolationException` and seamlessly falls back to retrieving the existing reservation created by the winning thread, ensuring the caller receives the expected order ID without error.

---

# 6. Payment Architecture & Razorpay Webhook Reconciliation

### 6.1 The Two-Phase Payment Model
A fundamental law of secure web development: **Never trust the frontend to confirm payments.**
If a system marks tickets as purchased based on a redirect from the browser (e.g., `GET /checkout/success?payment_id=xxx`), malicious users can spoof the URL or alter payment payloads.

EventHub relies strictly on **Asynchronous Webhook Reconciliation**:
1. Spring Boot creates the order on Razorpay (`RazorpayService.createOrder`) specifying the exact price in paise (INR).
2. The client completes the transaction with their bank on Razorpay's checkout interface.
3. Razorpay’s secure servers make a direct server-to-server HTTP POST request to EventHub's webhook endpoint (`/api/v1/webhooks/razorpay`).

### 6.2 HMAC-SHA256 Cryptographic Verification
To ensure that incoming webhook payloads originate exclusively from Razorpay and have not been tampered with by an attacker, EventHub verifies the cryptographic signature:

$$\text{Signature} = \text{HMAC-SHA256}(\text{Raw Webhook Payload}, \text{Shared Webhook Secret})$$

1. Razorpay generates an HMAC-SHA256 hash using the secret key configured in the dashboard and transmits it via the `X-Razorpay-Signature` HTTP header.
2. EventHub recalculates the HMAC-SHA256 hash using the exact byte stream of the incoming raw request body.
3. If the computed hash matches the header, the payload is authentic.
4. If the signature is missing or does not match, EventHub immediately rejects the request with **HTTP 400 Bad Request** before executing any application logic.

### 6.3 Webhook Event Dispatching & Edge Cases

| Webhook Event | System Reaction & State Mutations |
| :--- | :--- |
| **`payment.captured`** or **`order.paid`** | 1. Locks the reservation record via `findByRazorpayOrderIdWithLock`.<br>2. Verifies that the amount paid and currency (`INR`) match the reservation.<br>3. Transitions Ticket to `PURCHASED` and Reservation to `CONFIRMED`.<br>4. Generates a ZXing QR Code entity linked to the ticket.<br>5. Inserts a `TICKET_PURCHASED` event into the Outbox table for email notification. |
| **`payment.failed`** | 1. Logs the failed attempt via `recordFailedPaymentAttempt` **without** marking the ticket/reservation `EXPIRED`.<br>2. Keeps the hold `PENDING_PAYMENT` so the user can retry payment on the same Razorpay order without triggering a false late-payment refund.<br>3. If the user abandons checkout completely, `TicketReservationExpiryService` expires the reservation and releases inventory after 15 minutes. |
| **`refund.processed`** | 1. Identifies the reservation via `findByRazorpayPaymentIdWithLock`.<br>2. Transitions status from `REFUND_PENDING` to `CANCELLED`.<br>3. Restores inventory count and notifies waitlist. |

#### Edge Case: Cancellation & Refund Abuse Prevention (`TicketServiceImpl.cancelTicket`)
What happens if an attendee enters the venue, scans their QR code, and then tries to cancel their ticket for a refund?
- `TicketServiceImpl.cancelTicket` acquires a lock on the reservation and checks **both**:
  1. `ticketValidationRepository.existsByTicketIdAndStatus(ticket.getId(), TicketValidationStatusEnum.VALID)` — rejects cancellation if the ticket was already scanned at the gate.
  2. `!LocalDateTime.now().isBefore(event.getStart())` — rejects cancellation once the event has started.
- Both checks run **before** `razorpayService.refundPayment(...)` is invoked, preventing post-entry or post-start refunds.

#### Edge Case: The "Late Payment" Race Condition
What happens if a user begins checkout, waits 14 minutes and 59 seconds, the reservation expires at 15:00:00, but the bank confirms the payment at 15:00:05?
- By the time `payment.captured` arrives, the reservation is already marked `EXPIRED` and the ticket inventory was returned to the pool (or bought by someone else).
- If EventHub accepted this payment, an oversell would occur.
- **The EventHub Safety Net:** `RazorpayWebhookService.refundLatePayment` detects that the ticket status is `EXPIRED`. Instead of activating the ticket, it immediately invokes Razorpay's Refund API (`razorpayService.refundPayment(paymentId)`), returning the user's funds automatically while logging an audit warning.

---

# 7. Transactional Outbox Pattern & RabbitMQ Architecture

### 7.1 The Dual-Write Problem & Why Direct Message Publishing Fails
A common anti-pattern in distributed architectures is publishing directly to a message broker inside a database transaction:

```
// ANTI-PATTERN EXAMPLE:
@Transactional
public void confirmPurchase(Ticket ticket) {
    ticketRepository.save(ticket);               // Write to PostgreSQL
    rabbitTemplate.send("ticket.purchased", event); // Write to RabbitMQ
}
```

#### Why is this dangerous?
1. **Scenario A (Broker Fails):** PostgreSQL saves the ticket, but RabbitMQ is temporarily down or network drops. The transaction rolls back, but the user's payment was captured on Razorpay!
2. **Scenario B (Database Fails):** The RabbitMQ message is dispatched, but the database transaction fails to commit (e.g., deadlock, connection failure). The email worker sends a "Ticket Confirmed" email to the customer, but no ticket exists in the database!
3. **Distributed 2-Phase Commit (2PC):** Coordinating transactions across heterogeneous systems (PostgreSQL and RabbitMQ) requires distributed locking coordinators (XA transactions), which destroy performance, introduce high latency, and create single points of failure.

### 7.2 The Solution: The Transactional Outbox Pattern

The Transactional Outbox Pattern guarantees **At-Least-Once Delivery** using only local database ACID transactions:

```mermaid
flowchart TD
    subgraph Local_ACID_Transaction ["Single PostgreSQL ACID Transaction"]
        A[Update Ticket to PURCHASED] --> B[Generate QR Code Record]
        B --> C["Insert Event into outbox_messages table<br>(event_key, event_type, payload)"]
    end
    
    C -.->|Commit Transaction| D[(PostgreSQL Persistence)]
    
    subgraph Background_Worker ["Outbox Polling Service (@Scheduled)"]
        E["Scan pending messages<br>(SELECT FOR UPDATE SKIP LOCKED)"] --> F["Publish message to RabbitMQ<br>(convertAndSend)"]
        F --> G["Mark processed_at = NOW()<br>in outbox_messages"]
    end
    
    D --> E
    F --> H{RabbitMQ Topic Exchange}
    H --> I[Email Worker Queue]
    H --> J[Waitlist Worker Queue]
```

#### How EventHub Implements the Outbox:
1. When a webhook confirms a payment, it saves the ticket and inserts a row into `outbox_messages` in the **exact same database transaction**. If the transaction rolls back, neither the ticket nor the outbox row is saved.
2. `OutboxService.publishPendingMessages()` runs every 5 seconds (`@Scheduled(fixedDelayString = "${app.outbox.publish-delay-ms:5000}")`).
3. It fetches up to 50 pending records using pessimistic locking (`findPendingForUpdate`), ensuring high-volume multi-node scalability without duplicate dispatch.
4. It publishes the event to RabbitMQ.
5. Upon successful broker acknowledgment, it marks `processed_at = LocalDateTime.now()`.
6. If publishing fails, it increments `attempts`, stores `last_error`, and retries on the next cycle.

### 7.3 RabbitMQ Topology & Queues

EventHub configures an enterprise **Topic Exchange** topology:

```
Exchange: eventhub.exchange (Topic Exchange, Durable)
   │
   ├── Routing Key: "ticket.purchased" ──► Queue: email.ticket.confirmation.queue (Durable)
   │                                              └── Worker: EmailService (HTML confirmation pass)
   │
   └── Routing Key: "ticket.released"  ──► Queue: waitlist.ticket.released.queue (Durable)
                                                  └── Worker: WaitlistService (Auto-promotes next in queue)
```

- **Jackson2JsonMessageConverter:** All Java domain event objects (`TicketPurchasedEvent`, `TicketReleasedEvent`) are serialized into standard JSON payloads across AMQP channels, enabling language-agnostic polyglot worker consumption.
- **Worker Decoupling:** Heavy operations like generating HTML emails and connecting to external SMTP servers never block user-facing HTTP request threads.

---

# 8. Fair Waitlist System & Automated Queue Promotion

### 8.1 Waitlist Queue Mechanics
When all tickets in a given tier are reserved or purchased (`reservedCount >= totalAvailable`), attendees can opt into a waitlist.
- Handled by `WaitlistServiceImpl.joinWaitlist`.
- **Pre-Conditions:**
  1. The tier must be completely sold out. If tickets are still available, joining the waitlist is rejected.
  2. Users cannot join the waitlist twice for the same tier (`WaitlistStatusEnum.WAITING`).
- The user is placed in a strict FIFO queue with a dynamic queue position calculation:
  ```java
  int position = waitlistRepository.countByTicketTypeIdAndStatus(ticketTypeId, WaitlistStatusEnum.WAITING);
  ```

### 8.2 Asynchronous Event-Driven Promotion
When a ticket is released (via reservation expiry, failed payment, or manual attendee cancellation):
1. The releasing transaction enqueues a `TICKET_RELEASED` event into the Outbox.
2. RabbitMQ dispatches the event to `waitlist.ticket.released.queue`.
3. `RabbitMQConsumer` invokes `WaitlistService.processWaitlistOnTicketRelease`:
   - Retrieves the first attendee in line:
     ```java
     waitlistRepository.findFirstByTicketTypeIdAndStatusOrderByCreatedAtAsc(
         ticketTypeId, WaitlistStatusEnum.WAITING);
     ```
   - Transitions their status from `WAITING` to `NOTIFIED`.
   - Records `notified_at = LocalDateTime.now()`.
   - Dispatches a personalized notification email via `EmailService`, alerting the user that a ticket has opened up.

---

# 9. Tamper-Proof QR Ticketing & Venue Anti-Passback Engine

### 9.1 The Physical Access Fraud Problem
Traditional ticketing systems that encode sequential database IDs (e.g., `https://eventhub.com/tickets/1042`) suffer from three major vulnerabilities:
1. **Enumeration Attacks:** A fraudster can easily deduce the URL of ticket `1043` or `1044` and forge a valid barcode.
2. **Screenshot Sharing (Passback Fraud):** Attendee A enters the concert hall, takes a screenshot of their QR pass, and texts it to Attendee B waiting outside, allowing two people to enter on one ticket.
3. **Scanning Failures:** Poor ambient lighting, glare, and cracked smartphone screens at venue gates cause barcode reader timeouts, creating massive security bottlenecks at venue entrances.

### 9.2 EventHub's Three-Tier QR Defense

#### 1. Cryptographically Secure Tokenization
EventHub completely decouples the QR code from the ticket's database ID:
- When a ticket is confirmed, `QrCodeServiceImpl` generates a completely random, non-sequential `UUID.randomUUID()` as the QR token.
- Only this random UUID is encoded into the QR matrix.
- Even if an attacker inspects their own QR code, they cannot predict any other valid pass.

#### 2. Google ZXing with Reed-Solomon Error Correction
- The QR matrix is generated as a $300 \times 300$ pixel high-density image using **Google ZXing**.
- Utilizes **Reed-Solomon Error Correction**, which embeds mathematical redundancy into the matrix geometry.
- The QR pass remains readable even if up to **15% to 30%** of the image area is damaged, obscured by cracked glass, or distorted by display glare.
- The raw image bytes are Base64-encoded and stored in PostgreSQL, and streamed directly to clients as `image/png` attachments.

#### 3. Venue Gate Anti-Passback Algorithm
At the venue entrance, staff members scan attendee QR passes via `TicketValidationController` (`POST /api/v1/ticket-validations`):

```mermaid
flowchart TD
    Scan[Staff Scans QR Code at Gate] --> Query[Look up QR Code & Lock Ticket Record]
    Query --> CheckAuth{Is Validator Staff or Organizer for this Event?}
    CheckAuth -- No --> Deny[HTTP 403 Forbidden Access Denied]
    CheckAuth -- Yes --> CheckStatus{Is Ticket Status == PURCHASED?}
    CheckStatus -- No --> Invalid[Mark Validation Status: INVALID]
    CheckStatus -- Yes --> CheckPassback{Has Ticket ALREADY been validated as VALID?}
    CheckPassback -- Yes --> PassbackDetected[Mark Validation Status: INVALID<br>Anti-Passback Triggered]
    CheckPassback -- No --> Admit[Mark Validation Status: VALID<br>Admit Attendee into Venue]
```

- **Pessimistic Locking on Validation:** `ticketRepository.findByIdWithLock(ticketId)` locks the ticket row during validation. If two gates scan the same barcode within milliseconds of each other, one validation request will be processed first and marked `VALID`, while the second will immediately detect the existing `VALID` record and evaluate to `INVALID`.
- **Immutable Audit Trail:** Every scan attempt—whether successful or fraudulent—is permanently recorded in `ticket_validations` with the timestamp, validation method (`QR_SCAN` or `MANUAL`), and validator ID.

---

# 10. Security Architecture, Keycloak OAuth2 & Role-Based Access Control (RBAC)

### 10.1 OAuth2 Resource Server Model
EventHub does not manage raw passwords or salt hashes in its application database. Instead, it delegates identity management, session lifecycles, and credential storage to **Keycloak**, operating as an **OAuth2 / OIDC Resource Server**.

Clients authenticate with Keycloak, receive a signed JSON Web Token (JWT), and supply it in the standard HTTP header:
```http
Authorization: Bearer <JWT_ACCESS_TOKEN>
```

### 10.2 Custom JWT Claim Mapping (`JwtAuthenticationConverter`)
Keycloak embeds role assignments inside nested JSON structures within the JWT token:
```json
{
  "sub": "a1b2c3d4-e5f6-7890-abcd-ef1234567890",
  "preferred_username": "john_doe",
  "email": "john@example.com",
  "realm_access": {
    "roles": ["ROLE_ATTENDEE", "default-roles-eventhub"]
  }
}
```
Standard Spring Security configurations look for flat `SCOPE_` claims. EventHub implements `JwtAuthenticationConverter`:
- Inspects both top-level `roles` claims and nested `realm_access.roles` structures.
- Normalizes role names, ensuring the mandatory Spring Security `ROLE_` prefix is present.
- Converts role strings into `SimpleGrantedAuthority` collections, enabling method security annotations like `@PreAuthorize("hasRole('ADMIN')")` and filter-level path matching.

### 10.3 Role-Based Access Matrix

| System Role | Scope of Authority & Accessible Endpoints |
| :--- | :--- |
| **`ROLE_ATTENDEE`** | • Browse published event catalog (`GET /api/v1/published-events`)<br>• Reserve tickets (`POST /api/v1/events/{id}/ticket-types/{id}/tickets`)<br>• View personal tickets & download QR passes (`GET /api/v1/tickets/**`)<br>• Cancel reservations & initiate refunds (`POST /api/v1/tickets/{id}/cancel`)<br>• Join tier waitlists (`POST /api/v1/ticket-types/{id}/waitlist`) |
| **`ROLE_ORGANIZER`**| • Create, modify, and delete events (`/api/v1/events/**`)<br>• Upload event showcase photos (`POST /api/v1/events/{id}/photos`)<br>• Inspect real-time revenue and sales analytics (`GET /api/v1/organizer/analytics`)<br>• Validate tickets at physical venue gates |
| **`ROLE_STAFF`**    | • Scan and validate attendee tickets at venue turnstiles (`POST /api/v1/ticket-validations`) |
| **`ROLE_ADMIN`**    | • Platform-wide governance and user role promotion (`PUT /api/v1/users/{id}/role`)<br>• Cross-event validation and administrative visibility |

### 10.4 Just-In-Time (JIT) User Provisioning (`UserProvisioningFilter`)
When a user authenticates through Keycloak for the first time and accesses EventHub:
- Keycloak holds their identity, but EventHub's PostgreSQL database requires a local `User` record to enforce foreign keys (e.g., ticket purchases, event ownership).
- EventHub solves this via `UserProvisioningFilter`, positioned immediately after `BearerTokenAuthenticationFilter` in the security chain.
- It extracts the `sub` claim (Keycloak User UUID) and checks if the user exists in PostgreSQL:
  - If missing: It creates a new `User` record on-the-fly, populating `id`, `name`, and `email` directly from the token claims.
  - This guarantees seamless synchronization across identity provider and application database with zero manual registration synchronization routines.

### 10.5 Distributed Role Synchronization & Compensating Transactions
When an Administrator promotes a user from `ROLE_ATTENDEE` to `ROLE_ORGANIZER` via `UserController`:
- The role must be updated in **two distinct systems**: Keycloak (the identity authority) and PostgreSQL (the local record).
- Since Keycloak REST API and PostgreSQL cannot participate in a shared XA transaction, `KeycloakAdminService.updateUserRole` implements a **Compensating Transaction Pattern**:
  1. Calls Keycloak Admin REST API to add the new role and remove old roles.
  2. Updates the local PostgreSQL user table.
  3. If PostgreSQL or network fails during this operation, a `catch` block executes compensating REST calls back to Keycloak to roll back the role mapping to its original state, eliminating split-brain role drift.
- **Compensating Registration Rollback (`KeycloakAdminService.registerUser`):**
  1. Creates the user in Keycloak first (`createUserInKeycloak`) to obtain their UUID.
  2. Wraps password setup (`setUserPasswordInKeycloak`), realm role mapping (`assignRealmRole`), and local `userRepository.save` inside a `try/catch` block.
  3. On any failure, `deleteUserInKeycloak` sends `DELETE /admin/realms/{realm}/users/{userId}` (attaching any cleanup error via `addSuppressed`) so half-registered accounts never linger in Keycloak and block re-registration.

---

# 11. Distributed Caching & Redis Token Bucket Rate Limiting

### 11.1 Public Catalog Caching & Eviction Strategy
High-profile event listings receive massive read traffic. Hitting PostgreSQL for every catalog query would exhaust database connections:
- `EventServiceImpl.getPublishedEvents(id)` is annotated with `@Cacheable(value = "published_event_details", key = "#id")`.
- Reads are served directly from Redis in under 2 milliseconds.
- **Cache Invalidation:** When an organizer modifies an event, updates ticket capacities, or deletes an event, `@CacheEvict(value = {"published_events", "published_event_details"}, allEntries = true)` purges the stale Redis cache immediately, guaranteeing strict read-your-writes consistency.

### 11.2 Rate Limiting Algorithms: Why Token Bucket?

Ticketing platforms must prevent automated bot scripts from overwhelming ticket drops. Several algorithms exist:

```
┌────────────────────────────────────────────────────────┐
│                   Fixed Window Counter                 │
├────────────────────────────────────────────────────────┤
│ • Counts requests per fixed minute (e.g., max 5/min).  │
│ • Flaw: Vulnerable to boundary bursts (5 requests at   │
│   00:59 + 5 requests at 01:00 = 10 requests within     │
│   2 seconds, crashing downstream services).            │
└────────────────────────────────────────────────────────┘

                           VS

┌────────────────────────────────────────────────────────┐
│                   Sliding Window Log                   │
├────────────────────────────────────────────────────────┤
│ • Tracks timestamps of every request in sorted set.    │
│ • Flaw: High Redis memory consumption under massive    │
│   bot assaults (storing millions of timestamp keys).   │
└────────────────────────────────────────────────────────┘

                           VS

┌────────────────────────────────────────────────────────┐
│                       Token Bucket                     │
│                  (EventHub Implementation)             │
├────────────────────────────────────────────────────────┤
│ • Maintains a bucket with maximum capacity (5 tokens)  │
│   and refills at a constant rate (1 token per 12 sec). │
│ • Benefits: Smoothly accommodates short legitimate     │
│   bursts while strictly throttling sustained spam.     │
│ • Minimal Memory: Only stores token count and last     │
│   refill timestamp per user in a Redis Hash.           │
└────────────────────────────────────────────────────────┘
```

### 11.3 Atomic Lua Script Execution in Redis
In a multi-threaded or distributed environment, reading a token count from Redis, decrementing it, and writing it back creates a race condition. Two requests from the same user processed concurrently could both read `tokens = 1` and bypass the rate limit.

EventHub guarantees atomicity by executing the entire algorithm inside a **Redis Lua Script**:
- Redis executes Lua scripts as a single atomic operation; no other Redis command can run concurrently while the script executes.
- **The Algorithm:**
  1. Calculates elapsed time since `lastRefill`.
  2. Adds newly accumulated tokens: `refilledTokens = min(capacity, tokens + (elapsed * refillRate))`.
  3. If `refilledTokens < 1`: Denies the request, updates Redis state, sets an expiry TTL of 2 minutes on the bucket, and returns `0`.
  4. If `refilledTokens >= 1`: Decrements by 1 token, updates Redis state, and returns `1`.
- When denied, `RateLimiterFilter` intercepts the request before it reaches the controller, returning **HTTP 429 Too Many Requests** with a `Retry-After: 12` header.

---

# 12. Secure Media Management & Binary Magic Byte Validation

### 12.1 The File Upload Attack Vector
Event platforms that allow organizers to upload banners and photos are prime targets for malicious exploits:
1. **MIME-Type Spoofing:** An attacker uploads an executable script (`exploit.php` or `shell.sh`) while spoofing the HTTP header to `Content-Type: image/jpeg`.
2. **Double Extension Exploits:** Files named `image.png.exe` bypassing naive string checks.
3. **Storage Exhaustion:** Uploading multi-gigabyte files to crash server storage.

### 12.2 Deep Binary Validation in EventPhotoService
EventHub does not trust file extensions or client-provided `Content-Type` headers. Instead, `EventPhotoServiceImpl` inspects the **magic bytes** (the actual binary file signature) directly from the input stream:

```java
// Inspects first 12 bytes of the raw binary payload:
byte[] header = file.getInputStream().readNBytes(12);

// JPEG: Must start with FF D8 FF
if ((header[0] & 0xff) == 0xff && (header[1] & 0xff) == 0xd8 && (header[2] & 0xff) == 0xff) -> .jpg

// PNG: Must match 89 50 4E 47 0D 0A 1A 0A
if ((header[0] & 0xff) == 0x89 && header[1] == 'P' && header[2] == 'N' && header[3] == 'G') -> .png

// WEBP: Must contain 'RIFF' at index 0 and 'WEBP' at index 8
if (header[0] == 'R' && header[1] == 'I' && header[8] == 'W' && header[11] == 'P') -> .webp
```

#### Additional Safeguards:
- **Strict Size Limitation:** Files exceeding 1 Megabyte (1,048,576 bytes) are rejected immediately.
- **Quota Enforcement:** Enforces a maximum of 5 photos per user per event.
- **Path Traversal Elimination:** The file is saved using a freshly minted `UUID.randomUUID()` filename, stripping any dangerous directory traversal sequences (`../../etc/passwd`).

---

# 13. High-Performance Real-Time Analytics Engine

### 13.1 Single-Pass Database Aggregations
Organizers require instantaneous visibility into event performance (gross revenue, tickets sold, waitlist volume, gate admissions). Naive applications achieve this by loading collections into memory and iterating in Java, resulting in huge memory footprints and slow execution times.

EventHub offloads calculations to PostgreSQL via optimized **JPQL Single-Query Aggregations**:
- **Total Revenue Calculation:**
  ```sql
  SELECT COALESCE(SUM(t.ticketType.price), 0.0)
  FROM Ticket t
  WHERE t.ticketType.event.organizer.id = :organizerId
    AND t.status = 'PURCHASED';
  ```
- **Gate Check-in Conversion:**
  ```sql
  SELECT COUNT(DISTINCT t)
  FROM Ticket t
  JOIN t.validation v
  WHERE t.ticketType.event.organizer.id = :organizerId
    AND t.status = 'PURCHASED'
    AND v.status = 'VALID';
  ```
- By combining indexing on `(organizer_id, status)` with database-level aggregation, analytics queries run in single-digit milliseconds even with hundreds of thousands of ticket records.

---

# 14. System Failure Modes & High-Availability Resilience

| Failure Scenario | Impact | EventHub Automated Recovery / Mitigation Strategy |
| :--- | :--- | :--- |
| **RabbitMQ Broker Crashes** | Asynchronous email and waitlist notifications are blocked. | **Zero Data Loss:** Due to the Transactional Outbox pattern, events remain safely stored in the `outbox_messages` table in PostgreSQL. The moment RabbitMQ reconnects, the scheduled publisher resumes delivery. |
| **Payment Gateway Webhook Timeout** | EventHub does not receive immediate payment confirmation. | **Guaranteed Reconciliation:** Razorpay automatically retries webhook delivery with exponential backoff. In addition, when the webhook eventually arrives, EventHub processes it idempotently using unique constraints on `razorpay_order_id`. |
| **Customer Pays After 15-Minute Expiration** | Customer completed payment, but inventory was already reclaimed and sold to another attendee. | **Automated Refund:** `RazorpayWebhookService.refundLatePayment` intercepts the expired order and immediately invokes Razorpay's refund API, preventing double-booking and refunding the attendee without human intervention. |
| **Redis Cache Failure** | Catalog caching and token bucket rate limiting become unavailable. | **Graceful Degradation:** Read requests fall back to direct PostgreSQL queries. Rate limiting can fail open or return controlled error messages while the Redis cluster restarts. |
| **Database Network Partition During Checkout** | Attendee attempts to purchase during a database partition. | **Fail-Safe Integrity:** The atomic decrement query fails or times out. No order is created on Razorpay, and the user receives a clean HTTP error. System favors **Consistency over Availability** (CP in CAP Theorem), preventing overselling at all costs. |

---

# 15. The Interview Masterclass: Top 25 Architectural Questions & In-Depth Answers

### Q1: What is the primary architectural challenge in high-demand event ticketing systems?
**Answer:** The primary challenge is managing extreme write contention on a single shared resource (the ticket inventory counter) under high concurrency while coordinating with slow, asynchronous third-party payment gateways. Without specialized patterns, platforms suffer from the lost update problem (overselling tickets), double-charging users due to network retries, and distributed transaction failures when external payment networks or message brokers experience latency or partitions.

---

### Q2: Why did EventHub choose Pessimistic Atomic Decrement over Optimistic Locking (`@Version`) for inventory control?
**Answer:** In flash ticket sales, contention is guaranteed and extreme—thousands of requests compete for a limited pool of tickets simultaneously. With Optimistic Locking, all concurrent transactions read the same version number; the first one to commit succeeds, while the other 999 transactions fail with an `OptimisticLockException`. Implementing application-level retries causes massive CPU spikes, connection pool starvation, and repeated database churning. In contrast, an atomic conditional decrement (`UPDATE ticket_types SET available_quantity = available_quantity - 1 WHERE id = :id AND available_quantity > 0`) leverages PostgreSQL's internal row-level write locks to serialize transactions at the database engine level. It is deterministic, consumes minimal resources, and eliminates optimistic lock retry storms.

---

### Q3: What is the Transactional Outbox Pattern and why is it superior to publishing directly to RabbitMQ inside a `@Transactional` method?
**Answer:** Publishing to a message broker inside a database transaction creates the "Dual-Write Problem". If the broker publishes the message but the database transaction fails to commit, an event is sent for an action that never happened. Conversely, if the message broker drops connection while the database commits, the event is permanently lost. Distributed two-phase commit (2PC/XA) solutions are too slow and introduce single points of failure. The Transactional Outbox Pattern solves this by writing the domain event to a local `outbox_messages` table within the exact same database transaction as the business entity. Because both writes occur in the same ACID transaction, they either commit together or roll back together. A separate decoupled poller then reads from the outbox and publishes to RabbitMQ with guaranteed at-least-once delivery.

---

### Q4: How does EventHub handle idempotent ticket purchases?
**Answer:** EventHub enforces a mandatory `Idempotency-Key` HTTP header. It operates in two layers:
1. **Application Layer:** `TicketReservationService` looks up existing reservations for that user and idempotency key. If found, it validates that the request parameters match and returns the existing reservation without decrementing inventory again.
2. **Database Layer:** A unique constraint on `(purchaser_id, idempotency_key)` guarantees that even if two identical requests bypass application checks simultaneously, PostgreSQL rejects the second insertion with a unique constraint violation. The application catches this exception and recovers by returning the winning transaction's reservation.

---

### Q5: How does the 15-minute reservation hold work, and what prevents inventory leakage when users abandon checkout?
**Answer:** When an attendee clicks "Buy", inventory is atomically decremented, and a `TicketReservation` is created with status `PENDING_PAYMENT` and an expiration timestamp 15 minutes in the future. If the user completes payment, the webhook confirms the reservation. To prevent inventory leakage if the user abandons the session, a scheduled service (`TicketReservationExpiryService`) periodically scans for expired reservations using pessimistic write locks (`findExpiredForUpdate`). Any expired reservation is marked `EXPIRED`, the held inventory is atomically incremented back into `available_quantity`, and a `TICKET_RELEASED` event is published to RabbitMQ to notify waitlisted attendees.

---

### Q6: Why must payment verification rely on webhooks rather than client-side redirects?
**Answer:** Client-side redirects (such as returning from a checkout iframe to a `/success` page) are inherently untrusted. A malicious user can forge requests to the success URL without ever making a payment, or a network disruption could close the browser before the redirect finishes even though payment was deducted. In contrast, Razorpay webhooks are asynchronous, cryptographically signed (HMAC-SHA256) server-to-server notifications sent directly from Razorpay’s infrastructure to EventHub, ensuring that payment status transitions occur strictly based on verified banking confirmation.

---

### Q7: Explain how HMAC-SHA256 signature verification works in the webhook controller.
**Answer:** When Razorpay dispatches a webhook, it computes an HMAC-SHA256 hash using the raw JSON request body as the message and the pre-shared secret as the cryptographic key, passing the result in the `X-Razorpay-Signature` header. When EventHub receives the payload, it computes the identical hash using its local secret. If the computed hash matches the header, it mathematically proves that the payload was generated by Razorpay and was not intercepted or modified in transit. If they do not match, the request is immediately rejected with HTTP 400.

---

### Q8: What happens if a webhook notification is received more than once (at-least-once delivery)?
**Answer:** Webhook delivery mechanisms guarantee at-least-once delivery, meaning duplicate callbacks can and do happen. EventHub handles this idempotently in `RazorpayWebhookService.processSuccessfulPayment`: before making any state mutations, it locks the reservation and inspects the ticket's status. If the ticket is already marked `PURCHASED` and the `razorpay_payment_id` matches the webhook, it recognizes the duplicate and exits gracefully without modifying data, generating duplicate QR passes, or sending duplicate confirmation emails.

---

### Q9: How does EventHub handle the "Late Payment" scenario where a customer pays after the 15-minute hold expired?
**Answer:** If the 15-minute hold expires, the background reaper releases the inventory back to the pool, where another user may immediately purchase it. If the original customer's bank belatedly approves the payment, accepting it would result in overselling. EventHub checks the ticket status upon receiving the webhook: if the status is `EXPIRED`, it immediately calls `razorpayService.refundPayment(paymentId)`. This automatically initiates a refund back to the customer's payment method and logs an audit record, maintaining inventory integrity.

---

### Q10: Why is Redis Token Bucket rate limiting executed via a Lua script instead of individual Redis commands?
**Answer:** A standard rate limiting check requires multiple Redis operations: reading the current token balance and timestamp (`HGET`), computing token refills, decrementing a token, and updating the state (`HSET`). If executed as separate commands across a network, two concurrent requests from the same user could execute interleaved reads before either writes, seeing the same token balance and bypassing the limit. Executing the algorithm inside a Redis Lua script guarantees atomicity because Redis executes the entire script sequentially without interruption from other commands.

---

### Q11: What is the difference between Token Bucket and Fixed Window rate limiting?
**Answer:** Fixed Window counts requests within a fixed calendar window (e.g., 5 requests per minute). Its fatal flaw is boundary bursting: a client can send 5 requests at 11:59 AM and 5 requests at 12:00 PM, resulting in 10 requests within a 2-second span. Token Bucket smooths traffic: tokens accumulate at a fixed refill rate up to a maximum bucket capacity. It allows controlled bursts (up to bucket capacity) while strictly capping the long-term request rate to the refill rate.

---

### Q12: How does EventHub prevent physical gate fraud like screenshot sharing (anti-passback)?
**Answer:** When a ticket is validated at the venue turnstile via `TicketValidationService`:
1. It looks up the ticket using pessimistic row locking to prevent simultaneous multi-gate scans.
2. It queries the `ticket_validations` repository to check if a `VALID` scan already exists for this ticket.
3. If an existing `VALID` check-in is found, the new scan is marked `INVALID` and rejected.
4. Each ticket can transition from `ACTIVE` to admitted status strictly once, preventing screenshot sharing and passback attacks.

---

### Q13: Why are QR codes generated using random UUIDs rather than sequential ticket database IDs?
**Answer:** Sequential IDs (e.g., `ticket_id = 1001, 1002`) are vulnerable to enumeration attacks. An attendee could look at their QR payload, increment the ID, and forge a valid ticket for another attendee. EventHub generates a cryptographically random `UUID.randomUUID()` as the QR token, storing it in the `qr_codes` table. Because the UUID namespace is vast ($2^{128}$ possibilities), it is computationally impossible to guess or forge a valid pass.

---

### Q14: How does Reed-Solomon Error Correction in ZXing benefit physical gate validation?
**Answer:** Reed-Solomon Error Correction embeds mathematical redundancy (parity blocks) into the 2D QR matrix. This ensures that even if up to 15–30% of the QR barcode is obscured, dirty, displayed on a shattered phone screen, or subjected to intense glare at outdoor venue entrances, the scanner can mathematically reconstruct the missing data and successfully read the pass without delays.

---

### Q15: How does Keycloak integrate with Spring Security as an OAuth2 Resource Server?
**Answer:** Keycloak acts as the Centralized Authorization Server (OIDC Provider). When an attendee authenticates, Keycloak signs an asymmetric JWT containing their user claims and roles. The Spring Boot backend acts as a stateless Resource Server. For every incoming request, Spring Security validates the JWT signature against Keycloak's public JSON Web Key Set (JWKS), decodes the claims, and converts realm roles into Spring `GrantedAuthority` objects via `JwtAuthenticationConverter`.

---

### Q16: What is Just-In-Time (JIT) user provisioning and why does EventHub implement it?
**Answer:** JIT provisioning occurs via `UserProvisioningFilter`. In an OAuth2 architecture, authentication is externalized to Keycloak, meaning the local PostgreSQL database might not have a record of a newly authenticated user. Rather than running manual background synchronization jobs, EventHub inspects incoming authenticated requests: if the user's Keycloak UUID is missing from the local `users` table, it extracts the name and email from the JWT claims and persists a local `User` record on-the-fly, satisfying relational database constraints without friction.

---

### Q17: What is the purpose of compensating transactions in `KeycloakAdminService`?
**Answer:** When an administrator updates a user's role, the change must be reflected in both Keycloak and PostgreSQL. Because these two systems cannot share a distributed transaction, a network failure or database error could leave them in an inconsistent state (e.g., role updated in Keycloak but failed in PostgreSQL). `KeycloakAdminService` catches runtime exceptions and initiates a compensating transaction that reverts the Keycloak role mapping back to its previous state, preventing authorization drift.

---

### Q18: Why does `EventServiceImpl` evict the public cache on event updates?
**Answer:** EventHub caches public event listings in Redis (`@Cacheable(value = "published_event_details")`) to deliver sub-2ms read responses. When an organizer changes ticket prices, updates capacities, or publishes new schedules, serving stale cached data could result in users buying tickets under outdated conditions. By annotating mutating methods with `@CacheEvict(allEntries = true)`, the Redis cache is purged immediately, ensuring strict cache coherence and read consistency.

---

### Q19: Why does EventHub inspect magic bytes rather than file extensions for photo uploads?
**Answer:** File extensions (like `.jpg` or `.png`) and the HTTP `Content-Type` header are entirely controlled by the client and can be trivial to spoof. An attacker could upload an executable PHP script or binary payload disguised as `avatar.jpg`. `EventPhotoServiceImpl` reads the first 12 raw bytes of the file stream to verify the unique binary signature (magic bytes: `FF D8 FF` for JPEG, `89 50 4E 47` for PNG, `RIFF...WEBP` for WEBP), guaranteeing that only authentic image formats are written to disk.

---

### Q20: How does EventHub prevent path traversal attacks during file storage?
**Answer:** When saving an uploaded file, attackers can inject filenames containing traversal sequences (e.g., `../../../../etc/shadow`). EventHub ignores the client-provided filename for disk storage, generating an internal `UUID.randomUUID()` combined with a verified image extension. The file is placed strictly inside a sandboxed directory (`uploads/photos/{eventId}/`), completely neutralizing path traversal attempts.

---

### Q21: What database isolation level does EventHub rely on, and why?
**Answer:** EventHub runs on PostgreSQL's default **Read Committed** isolation level supplemented with explicit **Pessimistic Locking (`SELECT ... FOR UPDATE`)** and **Atomic Single-Statement Decrements**. While **Serializable** isolation theoretically prevents all concurrency anomalies, it does so by aborting transactions on serialization failures, which creates massive retry overhead during flash sales. Combining Read Committed with targeted row-level locking provides 100% ACID consistency for inventory without the overhead of serialization rollbacks.

---

### Q22: How does the FIFO waitlist auto-promotion work when a ticket is released?
**Answer:** When a ticket reservation is cancelled or expires, the system records a `TICKET_RELEASED` event in the Outbox. When RabbitMQ delivers this event to `waitlist.ticket.released.queue`, `WaitlistServiceImpl` queries the oldest waiting attendee for that ticket type (`findFirstByTicketTypeIdAndStatusOrderByCreatedAtAsc`). It atomically transitions their status from `WAITING` to `NOTIFIED`, records the notification timestamp, and triggers `EmailService` to send a private alert giving them the opportunity to purchase the open ticket.

---

### Q23: Why does `OutboxMessageRepository.findPendingForUpdate` use a `PESSIMISTIC_WRITE` lock?
**Answer:** In a horizontally scaled production deployment, multiple instances of the Spring Boot application run simultaneously. If the scheduled outbox publisher runs on all nodes at the same time, they could all query the same pending messages and publish duplicate events to RabbitMQ. Using `@Lock(LockModeType.PESSIMISTIC_WRITE)` instructs PostgreSQL to lock the selected rows with `FOR UPDATE`. When Node A begins reading, Node B is blocked or skips those rows, ensuring each outbox event is processed by exactly one publisher instance.

---

### Q24: How does EventHub handle CAP Theorem trade-offs during a network partition?
**Answer:** Under the CAP Theorem, a distributed system must choose between **Consistency (C)** and **Availability (A)** during a network partition (P). EventHub firmly chooses **Consistency over Availability (CP)** for inventory management. If the database or payment confirmation channel experiences a partition, the system rejects new purchase attempts rather than accepting unverified reservations that could lead to overselling. For public event browsing, however, the system behaves as **Available (AP)** by serving cached listings from Redis even if the database is temporarily unreachable.

---

### Q25: Walk through the complete lifecycle of a ticket from creation to venue check-in.
**Answer:**
1. **Creation:** An organizer (`ROLE_ORGANIZER`) creates an event with ticket tiers; tiers are initialized with total and available quantities.
2. **Hold:** An attendee (`ROLE_ATTENDEE`) initiates checkout with an `Idempotency-Key`. The system executes an atomic decrement on inventory, holds the seat in `PENDING_PAYMENT` status with a 15-minute expiration, and returns a Razorpay Order ID.
3. **Capture:** The attendee pays on Razorpay. Razorpay dispatches an HMAC-signed webhook (`payment.captured`). EventHub verifies the signature, marks the ticket `PURCHASED`, generates a cryptographically decoupled ZXing QR code, and writes a `TICKET_PURCHASED` event to the Outbox table in the same transaction.
4. **Outbox & Notification:** The scheduled Outbox service reads the event and publishes it to RabbitMQ. The Email Worker consumes the message and dispatches a rich HTML confirmation pass with the QR pass via SMTP.
5. **Validation:** At the venue gate, staff (`ROLE_STAFF`) scans the QR code. The system checks permissions, executes a pessimistic lock on the ticket, verifies `PURCHASED` status, ensures no prior `VALID` check-in exists (anti-passback), marks the validation `VALID`, and admits the attendee.

---

# 16. Technical Glossary & Architecture Reference

| Term | Engineering Definition in EventHub |
| :--- | :--- |
| **ACID** | Atomicity, Consistency, Isolation, Durability — Relational database properties guaranteed by PostgreSQL throughout ticket reservations and state transitions. |
| **Idempotency** | The property where an operation can be applied multiple times without changing the result beyond the initial application, enforced via `Idempotency-Key` and database constraints. |
| **Pessimistic Locking** | Concurrency control mechanism where a database row is locked exclusively (`SELECT FOR UPDATE`), blocking other transactions until the lock is released. |
| **Optimistic Locking** | Concurrency control mechanism relying on a version field (`@Version`) that detects conflicting concurrent modifications at commit time. |
| **Transactional Outbox** | A design pattern that solves dual-write inconsistency by storing outgoing messages in a database table within the same transaction as the domain entities. |
| **Token Bucket** | A rate limiting algorithm that stores tokens up to a maximum capacity, refilling them at a fixed rate; implemented in Redis via Lua scripts. |
| **HMAC-SHA256** | Keyed-Hash Message Authentication Code using SHA-256, employed to verify the authenticity and integrity of incoming payment webhooks. |
| **Anti-Passback** | A security protocol ensuring that a physical ticket or QR code cannot be passed to another individual for multiple admissions at a venue gate. |
| **JIT Provisioning** | Just-In-Time user creation in PostgreSQL triggered dynamically on the first authenticated request containing a valid Keycloak JWT. |
| **Compensating Transaction** | An operational pattern where failure in a distributed workflow triggers a series of reversing actions to restore system consistency across non-transactional boundaries. |
| **Magic Bytes** | Specific binary signature constants located at the beginning of a file stream used to reliably identify the authentic file format. |
