# EventHub 🎟️

[![Java](https://img.shields.io/badge/Java-21-orange.svg?style=flat&logo=openjdk)](https://www.oracle.com/java/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5-brightgreen.svg?style=flat&logo=springboot)](https://spring.io/projects/spring-boot)
[![Spring Cloud](https://img.shields.io/badge/Spring%20Cloud-Eureka-brightgreen.svg?style=flat&logo=spring)](https://spring.io/projects/spring-cloud)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-Primary%20%2B%20Replica-blue.svg?style=flat&logo=postgresql)](https://www.postgresql.org/)
[![Redis](https://img.shields.io/badge/Redis-7-red.svg?style=flat&logo=redis)](https://redis.io/)
[![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3-orange.svg?style=flat&logo=rabbitmq)](https://www.rabbitmq.com/)
[![Keycloak](https://img.shields.io/badge/Keycloak-OAuth2%20%2F%20JWT-informational.svg?style=flat&logo=keycloak)](https://www.keycloak.org/)
[![Docker](https://img.shields.io/badge/Docker-Compose-2496ED.svg?style=flat&logo=docker)](https://www.docker.com/)
[![EventHub CI](https://github.com/AyushRVerma/EventHub/actions/workflows/ci.yml/badge.svg)](https://github.com/AyushRVerma/EventHub/actions/workflows/ci.yml)
[![Tests](https://img.shields.io/badge/Tests-65%20Passed-success.svg?style=flat&logo=junit5)](https://junit.org/)

> **A scalable, event-driven distributed event ticketing and gate validation platform built with Java 21, Spring Boot 3.5, and Spring Cloud.**

EventHub solves the real-world distributed systems challenges behind flash ticket sales: **protecting the database with a Redis Virtual Waiting Room and Lua Inventory Gate**, **preventing overselling with atomic PostgreSQL locking**, **scaling reads with PostgreSQL Read Replica routing**, **coordinating multi-instance timers with ShedLock**, **processing Razorpay payments with HMAC webhook verification**, and **guaranteeing reliable async messaging with the Transactional Outbox Pattern and RabbitMQ**.

---

## 📑 Table of Contents

- [Architectural Overview](#-architectural-overview)
- [Key Engineering Highlights](#-key-engineering-highlights)
- [Technology Stack](#-technology-stack)
- [System Flow & Lifecycle](#-system-flow--lifecycle)
- [Project Structure](#-project-structure)
- [Getting Started](#-getting-started)
- [Configuration & Environment Variables](#-configuration--environment-variables)
- [Authentication & Role-Based Access (RBAC)](#-authentication--role-based-access-rbac)
- [API Reference](#-api-reference)
- [Testing & CI/CD](#-testing--cicd)
- [Author & Acknowledgments](#-author--acknowledgments)

---

## 🏛️ Architectural Overview

```text
                                  ┌─────────────────────────────┐
                                  │      Keycloak (OAuth2)      │
                                  │     Identity & JWT Roles    │
                                  └──────────────┬──────────────┘
                                                 │ Bearer Token
                                                 ▼
[ Clients ] ──► [ API Gateway / Load Balancer ] ──► [ Spring Cloud Eureka (Discovery) ]
                             │
                             ▼
             ┌───────────────────────────────┐
             │   EventHub API (Instances)    │
             │  - Redis Rate Limiter (Lua)   │
             │  - Redis Waiting Room (ZSET)  │
             │  - Redis Inventory Gate (Lua) │
             │  - Redis Catalog Cache        │
             └───────────────┬───────────────┘
                             │
         ┌───────────────────┼───────────────────┬────────────────────┐
         │                   │                   │                    │
         ▼                   ▼                   ▼                    ▼
┌──────────────────┐ ┌──────────────────┐ ┌──────────────┐ ┌───────────────────┐
│  PostgreSQL      │ │  PostgreSQL      │ │   Razorpay   │ │   Google ZXing    │
│  PRIMARY (5432)  │ │  REPLICA (5433)  │ │  - Orders    │ │  - 2D QR Pass     │
│  - Writes/Locks  │ │  - Search        │ │  - Signed    │ │  - Reed-Solomon   │
│  - ShedLock      │ │  - Analytics     │ │    Webhooks  │ │  - Anti-Passback  │
│  - Outbox Table  │ │  - Ticket Reads  │ └──────┬───────┘ └───────────────────┘
└────────┬─────────┘ └────────▲─────────┘        │
         │                    │ Streaming        │ HMAC-SHA256
         │ Outbox + ShedLock  │ Replication      │
         └────────────────────┴──────────────────┘
                              │
                              ▼
                   ┌─────────────────────┐
                   │      RabbitMQ       │
                   │   Topic Exchange    │
                   └──────────┬──────────┘
                              │
            ┌─────────────────┴─────────────────┐
            ▼                                   ▼
┌───────────────────────┐           ┌───────────────────────┐
│  Email Worker Queue   │           │ Waitlist Worker Queue │
│  HTML pass via SMTP   │           │  Auto-notifies next   │
└───────────────────────┘           └───────────────────────┘
```

---

## 💡 Key Engineering Highlights

### 1. Flash-Sale Protection (Redis Waiting Room + Inventory Gate)
- **Virtual Waiting Room (`WaitingRoomService`):** Queues high-traffic attendees per event in an atomic Redis `ZSET` using sequence numbers (`INCR`) and admits steady batches (e.g., 200 users every 5 seconds) with 5-minute checkout passes.
- **Redis Inventory Gate (`RedisInventoryGateService`):** Executes an atomic Lua script (`DECR`) to block sold-out requests in memory before they compete for a PostgreSQL row lock, with automatic rollback on failed validations and graceful fallback if Redis is unavailable.
- **Zero-Overselling Database Truth (`TicketReservationService`):** Performs atomic conditional inventory updates (`availableQuantity > 0`) in PostgreSQL, 15-minute `PENDING_PAYMENT` reservation holds, and `Idempotency-Key` enforcement.

### 2. PostgreSQL Primary & Read Replica Routing
- **Dynamic DataSource Switch (`ReadReplicaRoutingDataSource` & `JpaConfiguration`):** Wraps `AbstractRoutingDataSource` in `LazyConnectionDataSourceProxy` to automatically route `@Transactional(readOnly = true)` queries (event search, cache misses, organizer analytics, ticket/QR reads) to the read replica while keeping mutations, locks, and Flyway migrations on the primary database.
- **Docker Streaming Replication:** Includes both `db` (primary on `5432`) and `db-replica` (hot-standby replica on `5433`) in `docker-compose.yml`.

### 3. Multi-Instance Scaling (`ShedLock` + Spring Cloud Eureka + Actuator)
- **Distributed Scheduler Locking (`ShedLockConfig`):** Coordinates all `@Scheduled` background jobs (`OutboxService`, `TicketReservationExpiryService`, and `WaitingRoomService`) via the `shedlock` table on the primary database so only one server instance runs each timer at a time.
- **Service Discovery & Health Checks:** Registers horizontally scaled instances (`eventhub-service`) with Spring Cloud Eureka and exposes `/actuator/health` and `/actuator/info` publicly while keeping sensitive actuator endpoints secured.

### 4. Resilient Payments & Transactional Outbox Pattern
- **Razorpay Reconciliation (`RazorpayWebhookService`):** Verifies `X-Razorpay-Signature` (HMAC SHA-256) before confirming tickets (`PURCHASED`), triggering refunds (`REFUND_PENDING` $\rightarrow$ `CANCELLED`), or auto-refunding late payments on expired holds.
- **Transactional Outbox (`OutboxService`) + RabbitMQ:** Persists domain events in `outbox_messages` inside the business transaction and publishes reliably to RabbitMQ topic exchanges for SMTP confirmation emails and waitlist reallocation.

### 5. Distributed Caching & Bot Protection (Redis)
- **Token-Bucket Rate Limiter (`RateLimiterFilter`):** Atomic Redis Lua script limiting checkout calls per authenticated user (`5` requests, `Retry-After: 12`).
- **Sort-Safe Catalog Caching (`PublishedEventCacheService` & `CachedPublishedEventsPage`):** Caches paginated published event listings (including `page`, `size`, and `sort` in the key) and event details in Redis with automatic eviction on organizer updates.

### 6. Tamper-Proof QR Ticketing & Enterprise RBAC
- **Google ZXing QR Passes (`QrCodeServiceImpl`) & Anti-Passback (`TicketValidationImpl`):** Generates 2D QR passes backed by decoupled random UUIDs and validates gate entries atomically (`VALID` once only).
- **Keycloak OAuth2 / JWT & JIT Provisioning:** Enforces `ROLE_ATTENDEE`, `ROLE_ORGANIZER`, `ROLE_STAFF`, and `ROLE_ADMIN`, with automatic local user provisioning (`UserProvisioningFilter`).

---

## 🛠️ Technology Stack

| Category | Technology | Purpose |
| :--- | :--- | :--- |
| **Language** | **Java 21 (LTS)** | Core backend language with virtual-thread-ready concurrency |
| **Framework** | **Spring Boot 3.5 & Spring Cloud 2025.0** | REST APIs, Eureka Discovery Client, Actuator health/info |
| **Security** | **Spring Security & Keycloak** | OAuth2 Resource Server, JWT claim mapping, RBAC |
| **Database** | **PostgreSQL (Primary + Replica) & Flyway** | ACID persistence, streaming read replica, schema migrations (`V1`–`V3`) |
| **Caching & Locking** | **Redis 7 & ShedLock 6.9** | Waiting room, Lua stock gate, rate limiter, catalog cache, distributed timer locks |
| **Message Broker** | **RabbitMQ 3** | Topic exchange for asynchronous email and waitlist processing |
| **Payment Gateway** | **Razorpay Java SDK** | Order creation, checkout integration, signed webhook verification, refunds |
| **QR Generation** | **Google ZXing 3.5** | 2D matrix encoding, Reed-Solomon error correction, Base64/PNG rendering |
| **Mapping & Docs** | **MapStruct, Lombok, SpringDoc OpenAPI** | Compile-time DTO mapping and Swagger UI |
| **Frontend (Optional UI)** | **React 19, TypeScript, Vite, `@zxing/browser`** | Client app + browser camera QR validator |
| **CI/CD & Testing** | **GitHub Actions, JUnit 5, Mockito, k6** | Automated CI test pipeline (57 tests) and k6 burst/ramp load tests |

---

## 🔄 System Flow & Lifecycle

```text
1. Attendee enters Waiting Room  ──► POST /api/v1/events/{eventId}/waiting-room/join (Redis ZSET)
2. Scheduler admits batch        ──► ShedLock runs on 1 instance -> grants 5-min Redis Entry Pass
3. Attendee clicks Buy           ──► Rate Limiter -> Waiting Room Pass -> Redis Stock Gate (Lua DECR)
                                     └──► PostgreSQL atomic reserveOne() + 15-min PENDING_PAYMENT hold
                                     └──► Returns Razorpay Order ID & checkout parameters
4. Razorpay Webhook arrives      ──► Verify HMAC-SHA256 -> Mark PURCHASED -> ZXing QR -> Outbox table
5. Outbox Publisher (ShedLock)   ──► Sends event to RabbitMQ -> Email Worker & Waitlist Worker
6. Venue Gate Scan               ──► Staff scans QR -> Atomic check-in (anti-passback enforced)
```

---

## 📂 Project Structure

```text
EventHub/
├── .github/workflows/ci.yml       # GitHub Actions CI pipeline (runs all 57 tests on Java 21)
├── docker-compose.yml             # Local stack: Postgres Primary (5432), Replica (5433), Redis, RabbitMQ, Keycloak
├── compose.production.yml         # Production multi-container orchestration
├── load-tests/                    # k6 burst and ramp load-test scripts
├── pom.xml                        # Maven dependencies & build configuration
└── src/
    ├── main/
    │   ├── java/com/eventbook/EventHub/
    │   │   ├── Config/            # Security, JPA Primary/Replica Router, ShedLock, Redis, RabbitMQ, ZXing, Swagger
    │   │   ├── controller/        # REST endpoints (Events, Waiting Room, Tickets, Validation, Webhooks, Analytics)
    │   │   ├── domain/            # Entities, DTOs (including CachedPublishedEventsPage & WaitingRoomStatusDto), Events
    │   │   ├── exceptions/        # Domain exceptions & GlobalExceptionHandler
    │   │   ├── filters/           # UserProvisioningFilter & Redis Lua RateLimiterFilter
    │   │   ├── mappers/           # MapStruct mappers
    │   │   ├── messaging/         # RabbitMQ Producer & Consumers
    │   │   ├── repositories/      # Spring Data JPA repositories with atomic updates & pessimistic locks
    │   │   └── services/impl/     # WaitingRoom, RedisInventoryGate, Outbox, Reservation, Razorpay, Analytics, QR
    │   └── resources/
    │       ├── application.properties
    │       └── db/migration/      # Flyway migrations (V1 baseline, V2 indexes, V3 shedlock)
    └── test/                      # 57 automated unit, security, concurrency, replica routing, and ShedLock tests
```

---

## 🚀 Getting Started

### Prerequisites

- **Java Development Kit (JDK) 21**
- **Docker Desktop** (or Docker Engine + Docker Compose)
- **Git**
- A **Razorpay Test Account** and **SMTP credentials** (optional for full checkout/email testing)

### 1. Clone the Repository

```bash
git clone https://github.com/AyushRVerma/EventHub.git
cd EventHub
```

### 2. Start Infrastructure via Docker Compose

```bash
docker compose up -d
```

This starts:

| Service | Address | Default Credentials | Purpose |
| :--- | :--- | :--- | :--- |
| **PostgreSQL Primary** | `localhost:5432` | `postgres` / `ayush` | Writes, locks, Flyway, ShedLock, Outbox |
| **PostgreSQL Replica** | `localhost:5433` | `postgres` / `ayush` | Hot-standby read replica for search & analytics |
| **Redis** | `localhost:6379` | None | Waiting room, stock gate, rate limiter, cache |
| **RabbitMQ** | `localhost:5672` / `15672` | `guest` / `guest` | AMQP broker & Management UI (`http://localhost:15672`) |
| **Keycloak** | `localhost:9090` | `admin` / `admin` | Identity provider (`http://localhost:9090`) |
| **Adminer** | `localhost:8888` | (Postgres creds) | Database web UI |

### 3. Configure Environment Variables (Optional)

**Windows PowerShell:**
```powershell
$env:SERVER_PORT = "8081"
$env:REPLICA_DATASOURCE_URL = "jdbc:postgresql://localhost:5433/postgres"
$env:KEYCLOAK_REALM = "event-ticket-platform"
$env:RAZORPAY_KEY_ID = "rzp_test_xxxxxxxxxx"
$env:RAZORPAY_KEY_SECRET = "your-razorpay-secret"
$env:RAZORPAY_WEBHOOK_SECRET = "your-webhook-secret"
$env:MAIL_USERNAME = "your-email@gmail.com"
$env:MAIL_PASSWORD = "your-gmail-app-password"
```

*(If `REPLICA_DATASOURCE_URL` is omitted, EventHub safely routes reads to the primary database automatically.)*

### 4. Build and Run the Application

**Windows:**
```powershell
.\mvnw.cmd spring-boot:run
```

**macOS / Linux:**
```bash
./mvnw spring-boot:run
```

By default, EventHub starts on **`http://localhost:8081`** (ready to run multiple instances such as `8081`, `8082`, `8083` behind a Spring Cloud API Gateway on `8080` and Eureka on `8761`).

- **Health Check:** `http://localhost:8081/actuator/health`
- **App Info:** `http://localhost:8081/actuator/info`
- **Swagger UI:** `http://localhost:8081/swagger-ui/index.html`

---

## ⚙️ Configuration & Environment Variables

| Environment Variable | Default | Description |
| :--- | :--- | :--- |
| `SERVER_PORT` | `8081` | HTTP server port (supports multi-instance scaling) |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/postgres` | Primary PostgreSQL JDBC URL |
| `REPLICA_DATASOURCE_URL` | *(Empty — uses primary)* | Optional read-replica JDBC URL (e.g., `localhost:5433`) |
| `DB_POOL_MAX_SIZE` | `10` | HikariCP max connection pool size |
| `REDIS_INVENTORY_GATE_ENABLED` | `true` | Enables Redis Lua flash-sale stock gate |
| `WAITING_ROOM_ENABLED` | `true` | Enables Redis virtual waiting room queue |
| `WAITING_ROOM_REQUIRE_PASS` | `true` | Requires an admitted waiting-room pass for ticket checkout |
| `WAITING_ROOM_BATCH_SIZE` | `200` | Number of waiting users admitted per scheduled batch |
| `WAITING_ROOM_PASS_TTL_SECONDS` | `300` | Lifetime of an admitted checkout pass (seconds) |
| `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI` | `http://localhost:9090/realms/event-ticket-platform` | Keycloak JWT issuer |
| `RAZORPAY_KEY_ID` / `RAZORPAY_KEY_SECRET` / `RAZORPAY_WEBHOOK_SECRET` | Placeholders | Razorpay checkout & HMAC webhook verification |
| `MAIL_USERNAME` / `MAIL_PASSWORD` | Placeholders | Gmail SMTP credentials |

---

## 🔐 Authentication & Role-Based Access (RBAC)

Protected endpoints require `Authorization: Bearer <JWT_ACCESS_TOKEN>`.

| Role | Capabilities |
| :--- | :--- |
| `ROLE_ATTENDEE` | Join waiting room, purchase tickets, view/cancel tickets, download QR passes, join waitlists |
| `ROLE_ORGANIZER` | Create/update/delete events, manage ticket tiers, view organizer analytics, validate own event tickets |
| `ROLE_STAFF` | Scan and validate tickets at physical event gates |
| `ROLE_ADMIN` | Platform governance, user role updates, cross-event analytics & validation |

---

## 📡 API Reference

### Public & Operations Endpoints

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `POST` | `/api/v1/auth/register` | Register a new attendee or organizer |
| `GET` | `/api/v1/published-events` | Paginated search/list of published events (Redis cached & replica routed) |
| `GET` | `/api/v1/published-events/{eventId}` | Get published event details & ticket tiers |
| `GET` | `/api/v1/config/razorpay-key` | Retrieve public Razorpay Key ID |
| `POST` | `/api/v1/webhooks/razorpay` | Verified Razorpay webhook handler (HMAC SHA-256) |
| `GET` | `/api/v1/events/{eventId}/photos` | List uploaded event photos |
| `GET` | `/api/v1/events/photos/{photoId}` | Download/view an event photo |
| `GET` | `/actuator/health` | Public service health status (`UP` / `DOWN`) |
| `GET` | `/actuator/info` | Public application metadata (used by Eureka dashboard links) |

### Waiting Room, Ticketing & Waitlist (`ROLE_ATTENDEE`)

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `POST` | `/api/v1/events/{eventId}/waiting-room/join` | Join event virtual waiting room and receive queue position |
| `GET` | `/api/v1/events/{eventId}/waiting-room/status` | Poll queue position or retrieve active checkout pass status |
| `POST` | `/api/v1/events/{id}/ticket-types/{typeId}/tickets` | Reserve ticket & create Razorpay order (`Idempotency-Key` required) |
| `GET` | `/api/v1/tickets` | List authenticated user's tickets |
| `GET` | `/api/v1/tickets/{ticketId}` | Get ticket details |
| `GET` | `/api/v1/tickets/{ticketId}/qr-codes` | Download Base64-decoded QR pass as PNG image |
| `POST` | `/api/v1/tickets/{ticketId}/cancel` | Cancel ticket (blocks post-scan/post-start refunds), trigger refund, and release inventory |
| `POST` | `/api/v1/payments/verify` | Verify Razorpay Checkout signature & confirm ticket immediately |
| `POST` | `/api/v1/ticket-types/{ticketTypeId}/waitlist` | Join waitlist for a sold-out ticket tier |

### Organizer Event Management (`ROLE_ORGANIZER`)

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `POST` | `/api/v1/events` | Create an event with ticket tiers |
| `GET` | `/api/v1/events` | List all events owned by organizer |
| `GET` | `/api/v1/events/{eventId}` | Get organizer event details |
| `PUT` | `/api/v1/events/{eventId}` | Update event metadata and ticket tiers |
| `DELETE` | `/api/v1/events/{eventId}` | Delete an organizer event |
| `POST` | `/api/v1/events/{eventId}/photos` | Upload event photos (max 5/user/event, 1 MB, magic-byte verified) |
| `GET` | `/api/v1/organizer/analytics` | Aggregate revenue, sales, waitlist, and check-in metrics (replica routed) |

### Venue Gate Validation (`ROLE_STAFF`, `ROLE_ORGANIZER`, `ROLE_ADMIN`)

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `POST` | `/api/v1/ticket-validations` | Validate ticket via QR code UUID or manual ticket ID (anti-passback enforced) |

---

## 🧪 Testing & CI/CD

EventHub includes **65 automated backend tests** (plus Vitest frontend unit tests) covering concurrency, read-replica routing, ShedLock coordination, Redis Lua gates, waiting room batching, Razorpay checkout/webhooks, Keycloak compensating cleanup, RabbitMQ flows, Actuator endpoints, and Spring Security RBAC:

```bash
# Windows
.\mvnw.cmd test

# macOS / Linux
./mvnw test
```

Every push and pull request to `main` automatically runs all 65 backend tests on Java 21 via **GitHub Actions** ([`.github/workflows/ci.yml`](.github/workflows/ci.yml)).

---

## 👨‍💻 Author & Acknowledgments

**Ayush Raj Verma**
- **GitHub:** [@AyushRVerma](https://github.com/AyushRVerma)
- **Repository:** [AyushRVerma/EventHub](https://github.com/AyushRVerma/EventHub)

---
*Distributed under the MIT License. Contributions and feedback are welcome!*
