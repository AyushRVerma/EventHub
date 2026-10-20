# EventHub 🎟️

[![Java](https://img.shields.io/badge/Java-21-orange.svg?style=flat&logo=openjdk)](https://www.oracle.com/java/)
[![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5-brightgreen.svg?style=flat&logo=springboot)](https://spring.io/projects/spring-boot)
[![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-blue.svg?style=flat&logo=postgresql)](https://www.postgresql.org/)
[![Redis](https://img.shields.io/badge/Redis-7-red.svg?style=flat&logo=redis)](https://redis.io/)
[![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3-orange.svg?style=flat&logo=rabbitmq)](https://www.rabbitmq.com/)
[![Keycloak](https://img.shields.io/badge/Keycloak-OAuth2%20%2F%20JWT-informational.svg?style=flat&logo=keycloak)](https://www.keycloak.org/)
[![Docker](https://img.shields.io/badge/Docker-Compose-2496ED.svg?style=flat&logo=docker)](https://www.docker.com/)
[![Tests](https://img.shields.io/badge/Tests-43%20Passed-success.svg?style=flat&logo=junit5)](https://junit.org/)

> **A scalable, event-driven distributed event ticketing and gate validation platform built with Java 21 and Spring Boot 3.**

EventHub solves the complex real-world distributed systems challenges behind flash ticket sales: **preventing inventory overselling under high concurrency**, **handling asynchronous payment reconciliation with Razorpay webhooks**, **guaranteeing reliable message dispatch with the Transactional Outbox Pattern and RabbitMQ**, and **securing physical gate entry using anti-passback QR codes**.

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
- [Testing & Quality Assurance](#-testing--quality-assurance)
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
[ Client / Web / App ] ───► [ Redis Token Bucket Rate Limiter ]
                                                 │
                                                 ▼
                                     ┌───────────────────────┐
                                     │  Spring Boot REST API │
                                     │     (Resource Server) │
                                     └───────────┬───────────┘
                                                 │
                ┌────────────────────────────────┼────────────────────────────────┐
                │                                │                                │
                ▼                                ▼                                ▼
     ┌───────────────────────┐       ┌───────────────────────┐        ┌──────────────────────┐
     │      PostgreSQL       │       │    Razorpay Gateway   │        │     Google ZXing     │
     │  - Pessimistic Locks  │       │  - Orders API         │        │  - 2D QR Generation  │
     │  - Atomic Inventory   │       │  - Signed Webhooks    │        │  - Base64 / PNG Pass │
     │  - Outbox Table       │       └───────────┬───────────┘        └──────────────────────┘
     └──────────┬────────────┘                   │ Webhook (HMAC-SHA256)
                │                                ▼
                │ Outbox Publisher   ┌───────────────────────┐
                └───────────────────►│       RabbitMQ        │
                                     │    Topic Exchange     │
                                     └───────────┬───────────┘
                                                 │
                       ┌─────────────────────────┴─────────────────────────┐
                       ▼                                                   ▼
         ┌───────────────────────────┐                       ┌───────────────────────────┐
         │     Email Worker Queue    │                       │   Waitlist Worker Queue   │
         │  Asynchronous HTML passes │                       │  Auto-promotes attendees  │
         │     dispatched via SMTP   │                       │   on cancelled tickets    │
         └───────────────────────────┘                       └───────────────────────────┘
```

---

## 💡 Key Engineering Highlights

### 1. High-Concurrency Ticket Drops (Zero Overselling)
- **Pessimistic Locking (`PESSIMISTIC_WRITE`):** Prevents double-booking and race conditions when hundreds of requests compete for the last available ticket.
- **Reservation Hold (15-Minute Window):** Atomically deducts inventory into a temporary `PENDING_PAYMENT` reservation state with a snapshot of checkout pricing. Expired reservations are automatically released.
- **Idempotency Protection:** Enforces `Idempotency-Key` headers on ticket reservation to eliminate accidental duplicate charges from network retries.

### 2. Resilient Payments with Razorpay Webhooks
- **HMAC SHA-256 Verification:** Verifies incoming `X-Razorpay-Signature` payloads before executing any order state mutations.
- **Asynchronous Fulfillment:** Tickets transition to `PURCHASED` only upon receiving trusted `payment.captured` or `order.paid` webhooks.
- **Automated Refund Reconciliations:** Processing cancellations triggers Razorpay refunds, releasing inventory back to the pool once `refund.processed` confirms.

### 3. Transactional Outbox Pattern with RabbitMQ
- **Guaranteed At-Least-Once Delivery:** Avoids distributed 2-phase commit (2PC) anti-patterns by writing domain events to a local `outbox_messages` table within the same database transaction as the ticket purchase.
- **Decoupled Heavy Processing:** RabbitMQ workers asynchronously handle email delivery (SMTP) and waitlist re-allocation without degrading HTTP response times (< 100ms).

### 4. Distributed Caching & Rate Limiting (Redis)
- **Token-Bucket Rate Limiter:** Employs a Redis-backed token bucket on checkout endpoints (5 requests/user with automated refill) to protect against ticket scalpers and automated bots.
- **Public Catalog Caching:** Fast read-through cache for high-traffic published event listings with automated cache eviction on organizer updates.

### 5. Tamper-Proof QR Ticketing & Anti-Passback Validation (Google ZXing)
- **Decoupled Security Tokens:** Generates cryptographically secure, non-sequential UUIDs for QR codes rather than predictable database IDs, preventing enumeration attacks.
- **Reed-Solomon Error Correction:** Guarantees scannability at physical venue gates even on cracked screens or under harsh lighting.
- **Atomic Gate Check-in:** Real-time state transition (`ACTIVE` $\to$ `USED`) with anti-passback protection, rejecting duplicate scans or screenshot sharing.

### 6. Enterprise Role-Based Access Control (RBAC)
- Integrated as a Spring Security **OAuth2 Resource Server** backed by **Keycloak**.
- Fine-grained role segregation across:
  - `ROLE_ATTENDEE`: Browse catalog, reserve tickets, join waitlists.
  - `ROLE_ORGANIZER`: Create/edit events, upload photos, inspect revenue & sales analytics.
  - `ROLE_STAFF`: High-throughput gate ticket scanning and pass validation.
  - `ROLE_ADMIN`: Platform-wide governance and role assignments.

---

## 🛠️ Technology Stack

| Category | Technology | Purpose |
| :--- | :--- | :--- |
| **Language** | **Java 21 (LTS)** | Modern Java features (Records, Pattern Matching, Virtual Threads ready) |
| **Framework** | **Spring Boot 3.5** | Core application runtime and dependency injection |
| **Security** | **Spring Security & Keycloak** | OAuth2 Resource Server, JWT claim mapping, RBAC |
| **Database** | **PostgreSQL 16** | ACID persistence, pessimistic row locking, Flyway migrations |
| **Caching & Limiting** | **Redis 7** | Token-bucket rate limiting and high-speed catalog caching |
| **Message Broker** | **RabbitMQ 3** | Topic exchange for asynchronous email and waitlist processing |
| **Payment Gateway** | **Razorpay Java SDK** | Order creation, checkout integration, signed webhook verification |
| **QR Generation** | **Google ZXing 3.5** | 2D matrix encoding, Reed-Solomon error correction, Base64/PNG rendering |
| **Object Mapping** | **MapStruct & Lombok** | Compile-time type-safe entity-DTO conversions and boilerplate reduction |
| **Documentation** | **SpringDoc OpenAPI / Swagger UI** | Interactive API testing and OpenAPI 3.0 specification |
| **Containerization** | **Docker & Docker Compose** | Reproducible multi-service local and production orchestration |
| **Testing** | **JUnit 5, Mockito, MockMvc** | Comprehensive unit, service, and security integration testing |

---

## 🔄 System Flow & Lifecycle

```text
1. Attendee initiates checkout ──► Atomically hold inventory (Pessimistic Lock)
                                   └──► Create PENDING_PAYMENT ticket reservation (15-min TTL)
                                   └──► Return Razorpay Order ID & checkout parameters
                                              │
2. Attendee completes payment on Razorpay ────┤
                                              ▼
3. Razorpay webhook received ────► Verify HMAC-SHA256 signature
                                   ├──► Update Ticket Status: PURCHASED
                                   ├──► Generate ZXing QR Pass (Base64)
                                   └──► Insert event into outbox_messages table
                                              │
4. Outbox Publisher ─────────────► Publish ticket.purchased to RabbitMQ topic exchange
                                              ├──► Queue 1: Email Worker sends branded pass
                                              └──► Queue 2: Updates Organizer real-time analytics
                                              │
5. Gate Arrival ─────────────────► Staff scans attendee QR pass with camera
                                   └──► POST /api/v1/ticket-validations
                                   └──► Check ACTIVE status ──► Mark USED (Anti-passback)
```

---

## 📂 Project Structure

```text
EventHub/
├── docker-compose.yml             # Local infrastructure: Postgres, Redis, RabbitMQ, Keycloak, Adminer
├── compose.production.yml         # Production multi-container orchestration
├── pom.xml                        # Maven dependencies & build configuration
├── mvnw / mvnw.cmd                # Maven wrapper scripts
└── src/
    ├── main/
    │   ├── java/com/eventbook/EventHub/
    │   │   ├── Config/            # Security, JWT, JPA, Redis, RabbitMQ, ZXing & Swagger configs
    │   │   ├── controller/        # REST controllers (Events, Tickets, Validation, Webhooks, Analytics)
    │   │   ├── domain/
    │   │   │   ├── DTOs/          # Request & Response Data Transfer Objects
    │   │   │   ├── entity/        # JPA Entities (Event, Ticket, QrCode, Waitlist, Outbox)
    │   │   │   ├── events/        # RabbitMQ domain event records
    │   │   │   └── models/        # Internal domain models
    │   │   ├── exceptions/        # Custom domain exceptions and GlobalExceptionHandler
    │   │   ├── filters/           # User auto-provisioning and Redis rate-limiting filters
    │   │   ├── mappers/           # MapStruct mapper interfaces
    │   │   ├── messaging/         # RabbitMQ Producer, Outbox Publisher, and Consumer listeners
    │   │   ├── repositories/      # Spring Data JPA repositories with custom queries & locks
    │   │   └── services/          # Business logic interfaces and implementations
    │   └── resources/
    │       ├── application.properties
    │       └── db/migration/      # Flyway database schema versioning scripts
    └── test/                      # Comprehensive unit, integration, and security test suites
```

---

## 🚀 Getting Started

### Prerequisites

- **Java Development Kit (JDK) 21**
- **Docker Desktop** (or Docker Engine + Docker Compose)
- **Git**
- A free **Razorpay Test Account** (for payment flow testing)
- An **SMTP service** or Gmail App Password (for email delivery)

### 1. Clone the Repository

```bash
git clone https://github.com/AyushRVerma/EventHub.git
cd EventHub
```

### 2. Start Infrastructure via Docker Compose

```bash
docker compose up -d
```

This starts all backing services:

| Service | Port | Default Credentials | Purpose |
| :--- | :--- | :--- | :--- |
| **PostgreSQL** | `5432` | `postgres` / `ayush` | Primary relational database |
| **Redis** | `6379` | None | Distributed cache & rate limiter |
| **RabbitMQ** | `5672` / `15672` | `guest` / `guest` | AMQP broker & Management UI (`http://localhost:15672`) |
| **Keycloak** | `9090` | `admin` / `admin` | Identity provider (`http://localhost:9090`) |
| **Adminer** | `8888` | (Use Postgres creds) | Lightweight database web manager (`http://localhost:8888`) |

### 3. Configure Secrets & Environment Variables

Set environment variables in your terminal (or create a local `.env` file):

**Windows PowerShell:**
```powershell
$env:KEYCLOAK_REALM = "event-ticket-platform"
$env:RAZORPAY_KEY_ID = "rzp_test_xxxxxxxxxx"
$env:RAZORPAY_KEY_SECRET = "your-razorpay-secret"
$env:RAZORPAY_WEBHOOK_SECRET = "your-webhook-secret"
$env:MAIL_USERNAME = "your-email@gmail.com"
$env:MAIL_PASSWORD = "your-gmail-app-password"
```

**macOS / Linux:**
```bash
export KEYCLOAK_REALM="event-ticket-platform"
export RAZORPAY_KEY_ID="rzp_test_xxxxxxxxxx"
export RAZORPAY_KEY_SECRET="your-razorpay-secret"
export RAZORPAY_WEBHOOK_SECRET="your-webhook-secret"
export MAIL_USERNAME="your-email@gmail.com"
export MAIL_PASSWORD="your-gmail-app-password"
```

### 4. Build and Run the Application

**Windows:**
```powershell
.\mvnw.cmd spring-boot:run
```

**macOS / Linux:**
```bash
./mvnw spring-boot:run
```

The application will start on **`http://localhost:8080`**.

- **Swagger UI:** `http://localhost:8080/swagger-ui/index.html`
- **OpenAPI JSON Docs:** `http://localhost:8080/v3/api-docs`

---

## 🔐 Authentication & Role-Based Access (RBAC)

All protected endpoints require an HTTP Authorization header:
```http
Authorization: Bearer <JWT_ACCESS_TOKEN>
```

Tokens issued by Keycloak are parsed into Spring Security authorities (`ROLE_*`):

| Role | Permissions & Endpoints |
| :--- | :--- |
| `ROLE_ATTENDEE` | Purchase tickets, view personal tickets, download QR codes, cancel tickets, join waitlists. |
| `ROLE_ORGANIZER` | Create and manage own events/ticket tiers, upload event photos, access revenue analytics. |
| `ROLE_STAFF` | Access physical venue validation endpoints (`POST /api/v1/ticket-validations`). |
| `ROLE_ADMIN` | Platform administration, user role governance, cross-event access. |

---

## 📡 API Reference

### Public Endpoints

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `POST` | `/api/v1/auth/register` | Register a new attendee or organizer |
| `GET` | `/api/v1/published-events` | Paginated search of published events (supports `q`, `page`, `size`, `sort`) |
| `GET` | `/api/v1/published-events/{eventId}` | Fetch single published event details & ticket tiers |
| `GET` | `/api/v1/config/razorpay-key` | Retrieve public Razorpay Key ID for client checkout |
| `POST` | `/api/v1/webhooks/razorpay` | Verified webhook endpoint for Razorpay payment notifications |
| `GET` | `/api/v1/events/{eventId}/photos` | List photos for an event |
| `GET` | `/api/v1/events/photos/{photoId}` | Stream an uploaded event photo |

### Attendee Ticketing & Waitlist (`ROLE_ATTENDEE`)

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `POST` | `/api/v1/events/{id}/ticket-types/{typeId}/tickets` | Reserve ticket & create Razorpay order (`Idempotency-Key` required) |
| `GET` | `/api/v1/tickets` | List authenticated user's tickets |
| `GET` | `/api/v1/tickets/{ticketId}` | Get ticket details |
| `GET` | `/api/v1/tickets/{ticketId}/qr-codes` | Download Base64-decoded QR pass as PNG image |
| `POST` | `/api/v1/tickets/{ticketId}/cancel` | Cancel ticket, release inventory, initiate refund |
| `POST` | `/api/v1/ticket-types/{ticketTypeId}/waitlist` | Join waitlist for a sold-out tier |

### Organizer Event Management (`ROLE_ORGANIZER`)

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `POST` | `/api/v1/events` | Create a new event with ticket tiers |
| `GET` | `/api/v1/events` | List all events owned by organizer |
| `GET` | `/api/v1/events/{eventId}` | Get details of organizer's event |
| `PUT` | `/api/v1/events/{eventId}` | Update event metadata and ticket tiers |
| `DELETE` | `/api/v1/events/{eventId}` | Delete an event |
| `POST` | `/api/v1/events/{eventId}/photos` | Upload event banner / showcase photos |
| `GET` | `/api/v1/organizer/analytics` | Real-time aggregate revenue, attendance, and ticket analytics |

### Venue Gate Validation (`ROLE_STAFF`, `ROLE_ORGANIZER`, `ROLE_ADMIN`)

| Method | Endpoint | Description |
| :--- | :--- | :--- |
| `POST` | `/api/v1/ticket-validations` | Validate ticket via QR code UUID or manual ticket ID (anti-passback enforced) |

---

## 🧪 Testing & Quality Assurance

The codebase includes an automated test suite covering unit logic, transactional database behavior, security rules, and MVC controllers:

```bash
# Run all automated tests
./mvnw test
```

- **Security Tests (`TicketControllerSecurityTest`):** Verifies that forbidden roles cannot access unauthorized endpoints.
- **Transactional Tests:** Validates rollback behavior during payment or inventory exceptions.
- **In-Memory H2 Profile:** Tests run independently without requiring external Docker dependencies running during CI.

---

## 👨‍💻 Author & Acknowledgments

**Ayush Raj Verma**
- **GitHub:** [@AyushRVerma](https://github.com/AyushRVerma)
- **Repository:** [AyushRVerma/EventHub](https://github.com/AyushRVerma/EventHub)

---
*Distributed under the MIT License. Contributions and feedback are welcome!*
