# EventHub

> A Spring Boot REST API for creating events, selling tickets, processing payments, managing waitlists, and validating attendees at the venue.

EventHub provides the backend for a role-based event ticketing platform. Organizers can publish events and monitor sales, attendees can reserve and pay for tickets, and venue teams can validate QR codes at entry. The application combines PostgreSQL persistence, Keycloak/JWT authentication, Razorpay payments, Redis rate limiting, RabbitMQ workflows, email notifications, and local event-photo storage.

## Table of contents

- [Features](#features)
- [How it works](#how-it-works)
- [Technology stack](#technology-stack)
- [Project structure](#project-structure)
- [Prerequisites](#prerequisites)
- [Getting started](#getting-started)
- [Configuration](#configuration)
- [Authentication and roles](#authentication-and-roles)
- [API reference](#api-reference)
- [Example requests](#example-requests)
- [Payment, messaging, and waitlist flow](#payment-messaging-and-waitlist-flow)
- [Rate limiting](#rate-limiting)
- [Event photos](#event-photos)
- [Testing](#testing)
- [Current implementation notes](#current-implementation-notes)
- [Contributing](#contributing)
- [Author](#author)

## Features

### Event management

- Create, read, update, list, and delete organizer-owned events.
- Define multiple ticket tiers with independent prices, descriptions, and capacities.
- Manage the event lifecycle with `DRAFT`, `PUBLISHED`, `CANCELLED`, and `COMPLETED` states.
- Validate event dates and ticket-sales windows.
- Browse and search paginated public events.
- Upload and display event photos.

### Ticketing and payments

- Reserve inventory while a payment is pending.
- Create Razorpay orders in INR and return the checkout data required by a frontend.
- Verify Razorpay webhook signatures.
- Confirm tickets only after `payment.captured` or `order.paid` webhook events.
- Generate a QR code after successful payment.
- List, inspect, download, and cancel a user's tickets.
- Prevent overselling with a pessimistic database lock and reserved-ticket counting.

### Waitlists and notifications

- Join a ticket-type waitlist when inventory is unavailable.
- Publish ticket-release events to RabbitMQ after cancellation or failed payment.
- Process the next waiting attendee asynchronously.
- Publish successful purchases to an email queue.
- Send HTML ticket-confirmation emails through SMTP.

### Operations and security

- Authenticate bearer tokens as an OAuth2 resource server.
- Support Keycloak realm roles and a custom `roles` JWT claim.
- Register password users through the Keycloak Admin API.
- Provision authenticated users into PostgreSQL automatically.
- Restrict operations by attendee, organizer, admin, and venue-validation roles.
- Apply Redis-backed token-bucket rate limiting to ticket purchases.
- Expose Swagger UI and an OpenAPI document.
- Report organizer totals for events, tickets sold, revenue, waitlists, and validations.

## How it works

```text
Client
  |
  v
Spring Security -> JWT role conversion -> local user provisioning
  |
  v
REST controllers -> services -> Spring Data repositories -> PostgreSQL
                       |                    |
                       |                    +-> atomic ticket inventory updates
                       |
                       +-> Redis token bucket
                       +-> Razorpay order and webhook APIs
                       +-> QR-code generation
                       +-> local photo storage
                       +-> RabbitMQ
                              |-> waitlist processing
                              +-> SMTP confirmation email
```

The ticket purchase lifecycle is deliberately asynchronous:

1. An attendee requests a ticket.
2. EventHub atomically decrements inventory and creates a `PENDING_PAYMENT` reservation with a 15-minute expiry and a snapshot of the checkout amount.
3. EventHub creates a Razorpay order and returns its ID, amount, currency, public key, and internal ticket ID.
4. The frontend completes Razorpay Checkout.
5. Razorpay calls the webhook endpoint with a signed event.
6. EventHub verifies the signature, changes the ticket to `PURCHASED`, generates its QR code, and queues a confirmation email.
7. A failed payment expires the reservation and queues waitlist processing.

## Technology stack

| Area | Technology |
| --- | --- |
| Language | Java 21 |
| Framework | Spring Boot 3.5 |
| API | Spring Web MVC, Jakarta Validation |
| Security | Spring Security, OAuth2 Resource Server, JWT |
| Identity | Keycloak |
| Persistence | Spring Data JPA, Hibernate, PostgreSQL |
| Cache / rate limiting | Redis |
| Messaging | RabbitMQ / Spring AMQP |
| Payments | Razorpay Java SDK |
| Email | Spring Mail / SMTP |
| QR codes | ZXing |
| Mapping | MapStruct |
| API documentation | springdoc-openapi / Swagger UI |
| Build and tests | Maven Wrapper, JUnit 5, Mockito, Spring Security Test |
| Local infrastructure | Docker Compose |

## Project structure

```text
EventHub/
├── docker-compose.yml
├── pom.xml
├── mvnw
├── mvnw.cmd
└── src/
    ├── main/
    │   ├── java/com/eventbook/EventHub/
    │   │   ├── Config/          # Security, JWT, JPA, Redis, RabbitMQ and OpenAPI
    │   │   ├── controller/      # REST endpoints and global exception handling
    │   │   ├── domain/
    │   │   │   ├── DTOs/        # API payloads
    │   │   │   ├── entity/      # JPA entities and status enums
    │   │   │   ├── events/      # RabbitMQ message payloads
    │   │   │   └── models/      # Internal service request models
    │   │   ├── exceptions/      # Domain-specific exceptions
    │   │   ├── filters/         # User provisioning and purchase rate limiting
    │   │   ├── mappers/         # MapStruct mappers
    │   │   ├── messaging/       # RabbitMQ producer and consumers
    │   │   ├── repositories/    # Spring Data repositories
    │   │   ├── services/        # Interfaces and external integrations
    │   │   └── services/impl/   # Business workflows
    │   └── resources/
    │       └── application.properties
    └── test/                     # Context, controller, and service tests
```

Runtime photo uploads are written beneath `uploads/photos/{eventId}/` relative to the application working directory.

## Prerequisites

- Java Development Kit 21
- Docker Desktop or Docker Engine with Docker Compose
- Git
- A Razorpay test account for the payment flow
- An SMTP account or Gmail app password for confirmation emails

Maven does not need to be installed globally; the repository includes Maven Wrapper scripts.

## Getting started

### 1. Clone the repository

```bash
git clone https://github.com/AyushRVerma/EventHub.git
cd EventHub
```

### 2. Start the infrastructure

```bash
docker compose up -d
```

The compose stack contains:

| Service | Address | Default credentials | Purpose |
| --- | --- | --- | --- |
| PostgreSQL | `localhost:5432` | `postgres` / `ayush` | Application database |
| Redis | `localhost:6379` | None | Cache and purchase rate limiter |
| RabbitMQ | `localhost:5672` | `guest` / `guest` | Application messaging |
| RabbitMQ UI | `http://localhost:15672` | `guest` / `guest` | Queue administration |
| Adminer | `http://localhost:8888` | Use PostgreSQL credentials | Database administration |
| Keycloak | `http://localhost:9090` | `admin` / `admin` | Local identity provider |

These credentials are for local development only.

### 3. Initialize the database

The committed configuration uses Flyway migrations followed by Hibernate validation:

```properties
spring.jpa.hibernate.ddl-auto=validate
```

On startup, Flyway applies scripts from `src/main/resources/db/migration`. It initializes a clean database and can baseline the existing development schema at version `0` before applying the first migration. Keep `ddl-auto=validate`; add a new migration for every future schema change.

### 4. Configure Keycloak

1. Open `http://localhost:9090` and sign in to the administration console.
2. Create a realm named `event-ticket-platform`.
3. Create an OpenID Connect client for your frontend or API client.
4. Add realm roles such as `ROLE_ATTENDEE`, `ROLE_ORGANIZER`, `ROLE_ADMIN`, and, if validation users are needed, `ROLE_STAFF`.
5. Ensure access tokens include roles in `realm_access.roles`. Role names must start with `ROLE_`.
6. Ensure each token's `sub` claim is a UUID and its `email` and `preferred_username` claims are present so automatic local provisioning can succeed.

The JWT issuer is configured as:

```properties
spring.security.oauth2.resourceserver.jwt.issuer-uri=http://localhost:9090/realms/event-ticket-platform
```

The registration service currently defaults its target realm to uppercase `EVENT-TICKET-PLATFORM`. Override it so registration and token validation use the same realm:

Windows PowerShell:

```powershell
$env:KEYCLOAK_REALM = "event-ticket-platform"
```

macOS / Linux:

```bash
export KEYCLOAK_REALM=event-ticket-platform
```

### 5. Configure application secrets

Set at least the payment and mail variables before exercising those features. PowerShell example:

```powershell
$env:RAZORPAY_KEY_ID = "rzp_test_xxxxxxxxxx"
$env:RAZORPAY_KEY_SECRET = "your-razorpay-secret"
$env:RAZORPAY_WEBHOOK_SECRET = "your-webhook-secret"
$env:MAIL_USERNAME = "your-address@gmail.com"
$env:MAIL_PASSWORD = "your-gmail-app-password"
```

Bash example:

```bash
export RAZORPAY_KEY_ID='rzp_test_xxxxxxxxxx'
export RAZORPAY_KEY_SECRET='your-razorpay-secret'
export RAZORPAY_WEBHOOK_SECRET='your-webhook-secret'
export MAIL_USERNAME='your-address@gmail.com'
export MAIL_PASSWORD='your-gmail-app-password'
```

Never commit real credentials to `application.properties`.

### 6. Run the API

Windows:

```powershell
.\mvnw.cmd spring-boot:run
```

macOS / Linux:

```bash
./mvnw spring-boot:run
```

The API starts at `http://localhost:8080`.

Useful development URLs:

- Swagger UI: `http://localhost:8080/swagger-ui/index.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`
- Keycloak: `http://localhost:9090`
- RabbitMQ management: `http://localhost:15672`
- Adminer: `http://localhost:8888`

### 7. Run the frontend

The React application lives in `frontend/` and uses the API at `/api/v1` through Vite's local proxy.

```powershell
cd frontend
Copy-Item .env.example .env
npm install
npm run dev
```

Open `http://localhost:5173`. The default Keycloak client is `eventhub-frontend`; its redirect URLs must include `http://localhost:5173/*` and its web origin must include `http://localhost:5173`.

Frontend environment variables are documented in `frontend/.env.example`. Set `VITE_API_URL`, `VITE_KEYCLOAK_URL`, `VITE_KEYCLOAK_REALM`, and `VITE_KEYCLOAK_CLIENT_ID` before building when the services are hosted at different public URLs.

## Production deployment

`compose.production.yml` packages the React/Nginx frontend, Spring Boot API, PostgreSQL, Redis, RabbitMQ, and Keycloak. It also imports a ready-to-use realm containing the frontend client and all four application roles.

1. Copy `.env.production.example` to `.env.production`.
2. Replace every placeholder password and payment/mail secret.
3. Set `PUBLIC_FRONTEND_URL` and `PUBLIC_KEYCLOAK_URL` to the externally reachable HTTPS origins before building.
4. Add those production origins to `deployment/keycloak/event-ticket-platform-realm.json` under `redirectUris` and `webOrigins`.
5. Start the stack:

```bash
docker compose --env-file .env.production -f compose.production.yml up -d --build
```

The frontend is available on port `3000` and proxies `/api/*` to the backend, so production does not need a separate browser-visible API origin. Event photos are stored in a named volume. Terminate TLS at a reverse proxy or load balancer and route the frontend and Keycloak public origins to ports `3000` and `9090` respectively.

For Razorpay, configure the signed webhook URL as `https://<frontend-origin>/api/v1/webhooks/razorpay`. Keycloak imports the realm only when it does not already exist; delete or migrate an existing development realm deliberately rather than expecting import to overwrite it.

## Configuration

Spring Boot environment variables can override every property. Standard property-to-variable conversion uses uppercase names with dots and hyphens replaced by underscores.

| Environment variable | Default | Description |
| --- | --- | --- |
| `SPRING_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/postgres` | PostgreSQL JDBC URL |
| `SPRING_DATASOURCE_USERNAME` | `postgres` | Database user |
| `SPRING_DATASOURCE_PASSWORD` | `ayush` | Database password |
| `SPRING_JPA_HIBERNATE_DDL_AUTO` | `validate` | Hibernate schema action |
| `SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI` | Local Keycloak realm | Accepted JWT issuer |
| `KEYCLOAK_SERVER_URL` | `http://localhost:9090` | Keycloak base URL used for registration |
| `KEYCLOAK_ADMIN_USERNAME` | `admin` | Keycloak admin username |
| `KEYCLOAK_ADMIN_PASSWORD` | `admin` | Keycloak admin password |
| `KEYCLOAK_REALM` | `EVENT-TICKET-PLATFORM` | Keycloak registration target realm |
| `RAZORPAY_KEY_ID` | Placeholder | Public Razorpay key returned to the frontend |
| `RAZORPAY_KEY_SECRET` | Placeholder | Razorpay API secret |
| `RAZORPAY_WEBHOOK_SECRET` | Placeholder | HMAC webhook verification secret |
| `SPRING_DATA_REDIS_HOST` | `localhost` | Redis host |
| `SPRING_DATA_REDIS_PORT` | `6379` | Redis port |
| `SPRING_RABBITMQ_HOST` | `localhost` | RabbitMQ host |
| `SPRING_RABBITMQ_PORT` | `5672` | RabbitMQ AMQP port |
| `SPRING_RABBITMQ_USERNAME` | `guest` | RabbitMQ user |
| `SPRING_RABBITMQ_PASSWORD` | `guest` | RabbitMQ password |
| `MAIL_USERNAME` | Placeholder Gmail address | SMTP username |
| `MAIL_PASSWORD` | Placeholder app password | SMTP password |

The mail client is configured for Gmail SMTP on port `587` with STARTTLS. Override the `SPRING_MAIL_*` properties to use another provider.

## Authentication and roles

Protected requests require:

```http
Authorization: Bearer <access-token>
```

The JWT converter reads authorities from either:

- a top-level string-array claim named `roles`; values without `ROLE_` are prefixed automatically, or
- Keycloak's `realm_access.roles`; only values already starting with `ROLE_` are accepted.

| Authority | Main capabilities |
| --- | --- |
| `ROLE_ATTENDEE` | Purchase tickets and use authenticated attendee APIs |
| `ROLE_ORGANIZER` | Create events and access organizer analytics |
| `ROLE_ADMIN` | Organizer analytics, user-role updates, and validation access |
| `ROLE_STAFF` | Ticket validation access in the security rules |

Public registration accepts `ROLE_ATTENDEE` or `ROLE_ORGANIZER`. A request for `ROLE_ADMIN` is deliberately downgraded to attendee. Registration stores the selected role locally and assigns the matching Keycloak realm role. The persisted `Role` enum currently contains attendee, organizer, and admin only; `ROLE_STAFF` exists in the HTTP security rules but not in that enum.

### Route authorization summary

- Swagger, OpenAPI, registration, Razorpay configuration, webhook, published-event reads, and event-photo reads are public.
- `POST /api/v1/events` requires `ROLE_ORGANIZER`.
- `/api/v1/organizer/**` accepts `ROLE_ORGANIZER` or `ROLE_ADMIN`.
- Ticket validation accepts `ROLE_STAFF`, `ROLE_ORGANIZER`, or `ROLE_ADMIN`.
- Ticket purchase requires `ROLE_ATTENDEE`.
- All other routes require an authenticated token; services additionally enforce user and organizer ownership where implemented.

## API reference

All pageable endpoints accept Spring Data pagination parameters such as `page`, `size`, and `sort`. See Swagger UI for generated request and response schemas.

### Public APIs

| Method | Endpoint | Description |
| --- | --- | --- |
| `POST` | `/api/v1/auth/register` | Create a Keycloak user and local user record |
| `GET` | `/api/v1/published-events` | List published events; supports `q`, pagination, and sorting |
| `GET` | `/api/v1/published-events/{eventId}` | Get a published event with ticket types |
| `GET` | `/api/v1/config/razorpay-key` | Return the public Razorpay key ID |
| `POST` | `/api/v1/webhooks/razorpay` | Receive and verify Razorpay payment events |
| `GET` | `/api/v1/events/{eventId}/photos` | List event photo metadata |
| `GET` | `/api/v1/events/photos/{photoId}` | Read an uploaded image |

### Organizer event APIs

| Method | Endpoint | Description |
| --- | --- | --- |
| `POST` | `/api/v1/events` | Create an event with initial ticket types |
| `GET` | `/api/v1/events` | List the authenticated organizer's events |
| `GET` | `/api/v1/events/{eventId}` | Get an organizer-owned event |
| `PUT` | `/api/v1/events/{eventId}` | Update an event and its ticket types |
| `DELETE` | `/api/v1/events/{eventId}` | Delete an organizer-owned event |
| `GET` | `/api/v1/organizer/analytics` | Get aggregate organizer metrics |

### Ticket and waitlist APIs

| Method | Endpoint | Description |
| --- | --- | --- |
| `POST` | `/api/v1/events/{eventId}/ticket-types/{ticketTypeId}/tickets` | Atomically reserve a ticket and create a Razorpay order; requires `Idempotency-Key` |
| `POST` | `/api/v1/ticket-types/{ticketTypeId}/waitlist` | Join a ticket-type waitlist |
| `GET` | `/api/v1/tickets` | List tickets owned by the current user |
| `GET` | `/api/v1/tickets/{ticketId}` | Get an owned ticket |
| `GET` | `/api/v1/tickets/{ticketId}/qr-codes` | Download an owned ticket's QR code as PNG |
| `POST` | `/api/v1/tickets/{ticketId}/cancel` | Cancel an owned ticket and release inventory |

### Photos, validation, and administration

| Method | Endpoint | Description |
| --- | --- | --- |
| `POST` | `/api/v1/events/{eventId}/photos` | Upload an authenticated user's event photo |
| `POST` | `/api/v1/ticket-validations` | Validate a ticket manually or by QR-code ID |
| `PUT` | `/api/v1/users/{userId}/role?role={role}` | Change a local user's role; admin only |

## Example requests

Set a convenience variable first:

```bash
API_URL=http://localhost:8080
TOKEN='<access-token>'
```

### Register a user

```bash
curl -X POST "$API_URL/api/v1/auth/register" \
  -H 'Content-Type: application/json' \
  -d '{
    "name": "Aarav Sharma",
    "email": "aarav@example.com",
    "password": "change-me",
    "role": "ROLE_ATTENDEE"
  }'
```

### Create an event

```bash
curl -X POST "$API_URL/api/v1/events" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{
    "name": "Spring Music Festival",
    "start": "2026-12-05T18:00:00",
    "end": "2026-12-05T23:30:00",
    "venue": "City Arena",
    "salesStart": "2026-10-01T00:00:00",
    "salesEnd": "2026-12-04T23:59:59",
    "status": "PUBLISHED",
    "ticketTypes": [
      {
        "name": "General Admission",
        "price": 999.0,
        "description": "Standard entry",
        "totalAvailable": 500
      },
      {
        "name": "VIP",
        "price": 2499.0,
        "description": "Priority entry and VIP area access",
        "totalAvailable": 50
      }
    ]
  }'
```

### Search published events

```bash
curl "$API_URL/api/v1/published-events?q=music&page=0&size=10&sort=start,asc"
```

### Start ticket checkout

```bash
curl -X POST \
  "$API_URL/api/v1/events/{eventId}/ticket-types/{ticketTypeId}/tickets" \
  -H "Authorization: Bearer $TOKEN" \
  -H "Idempotency-Key: checkout-123"
```

Example response:

```json
{
  "ticketId": "11111111-1111-1111-1111-111111111111",
  "orderId": "order_RazorpayOrderId",
  "amount": 99900,
  "currency": "INR",
  "keyId": "rzp_test_xxxxxxxxxx"
}
```

`amount` is expressed in paise. Reuse the same `Idempotency-Key` when retrying the same checkout operation; using it for a different ticket type returns `409 Conflict`. Each new checkout needs a new key. The frontend should pass the returned order information to Razorpay Checkout; it must not mark the ticket as paid itself.

### Join a waitlist

```bash
curl -X POST "$API_URL/api/v1/ticket-types/{ticketTypeId}/waitlist" \
  -H "Authorization: Bearer $TOKEN"
```

### Validate a ticket

For a manual check, `id` is the ticket ID:

```bash
curl -X POST "$API_URL/api/v1/ticket-validations" \
  -H "Authorization: Bearer $TOKEN" \
  -H 'Content-Type: application/json' \
  -d '{
    "id": "11111111-1111-1111-1111-111111111111",
    "method": "MANUAL"
  }'
```

For a scan, set `method` to `QR_SCAN` and send the QR-code record ID.

### Upload an event photo

```bash
curl -X POST "$API_URL/api/v1/events/{eventId}/photos" \
  -H "Authorization: Bearer $TOKEN" \
  -F "file=@/path/to/photo.jpg"
```

## Payment, messaging, and waitlist flow

### Razorpay webhooks

Configure Razorpay to send events to a publicly reachable version of:

```text
POST /api/v1/webhooks/razorpay
```

Subscribe to at least:

- `payment.captured`
- `order.paid`
- `payment.failed`
- `refund.processed`

The handler requires the `X-Razorpay-Signature` header and checks it with `RAZORPAY_WEBHOOK_SECRET`.

For local webhook development, expose port `8080` through a trusted tunneling tool and configure the resulting HTTPS URL in the Razorpay dashboard.

### RabbitMQ topology

| Resource | Name / routing key | Purpose |
| --- | --- | --- |
| Topic exchange | `eventhub.exchange` | Routes EventHub domain messages |
| Durable queue | `waitlist.ticket.released.queue` | Processes freed ticket inventory |
| Durable queue | `email.ticket.confirmation.queue` | Sends ticket confirmation email |
| Routing key | `ticket.released` | Published after cancellation or payment failure |
| Routing key | `ticket.purchased` | Published after payment confirmation |

Purchased-ticket cancellation initiates a Razorpay refund and moves the ticket to `REFUND_PENDING`. Inventory is released only after the signed `refund.processed` webhook confirms the refund. RabbitMQ notifications are persisted in the database outbox before asynchronous delivery.

Email delivery runs inside the RabbitMQ listener call. If SMTP delivery fails, the listener throws so RabbitMQ can redeliver the message; successful listener completion happens only after the mail sender returns.

## Rate limiting

The purchase endpoint uses a Redis-backed token bucket:

- Bucket capacity: 5 requests per authenticated user.
- Refill rate: 1 token every 12 seconds.
- Redis key lifetime after inactivity: 2 minutes.
- Rejected response: `429 Too Many Requests` with `Retry-After: 12`.
- Scope: only `POST /api/v1/events/{eventId}/ticket-types/{ticketTypeId}/tickets`.

The bucket is shared across all ticket purchase paths for the same user.

## Event photos

- Authenticated users can upload image MIME types.
- The service limits each user to five photos per event.
- Metadata is stored in PostgreSQL.
- Image bytes are stored on the local filesystem under `uploads/photos/`.
- Photo listing and viewing are public.

For production, add file-size limits, validate file signatures in addition to MIME types, sanitize extensions, and move storage to durable object storage.

## Testing

Run the test suite with:

Windows:

```powershell
.\mvnw.cmd test
```

macOS / Linux:

```bash
./mvnw test
```

The repository includes an application-context test, MVC coverage for event retrieval, and unit tests for published-event lookup.

The context test activates the committed `application-test.properties` profile and uses an in-memory H2 database with RabbitMQ listeners disabled.

## Current implementation notes

These details are important when extending or deploying the project:

- The default PostgreSQL and Keycloak admin passwords are development values and must be replaced.
- CORS currently accepts every origin pattern while allowing credentials. Restrict it to trusted frontend origins before deployment.
- Database schema changes are managed by Flyway and Hibernate runs in `validate` mode.
- The admin role-update endpoint changes the local PostgreSQL role only; it does not synchronize Keycloak realm-role assignments.
- Local user provisioning requires a UUID JWT subject plus `email` and `preferred_username` claims.
- `ROLE_STAFF` is referenced in security rules but is absent from the persisted `Role` enum.
- Pending payment reservations expire after 15 minutes by default; the timeout and scan interval are configurable.
- Event photos use instance-local disk and are not suitable for ephemeral or horizontally scaled deployments without shared storage.
- The included Compose services use floating `latest` image tags for PostgreSQL, Adminer, and Keycloak. Pin versions for reproducible environments.

## Contributing

1. Fork the repository and create a focused feature branch.
2. Keep controllers thin and place business rules in services.
3. Add or update tests for behavioral changes.
4. Run `./mvnw test` (or `.\mvnw.cmd test` on Windows).
5. Open a pull request describing the behavior, schema impact, configuration changes, and verification performed.

## Author

Ayush Raj Verma

- GitHub: [@AyushRVerma](https://github.com/AyushRVerma)
- Repository: [AyushRVerma/EventHub](https://github.com/AyushRVerma/EventHub)
