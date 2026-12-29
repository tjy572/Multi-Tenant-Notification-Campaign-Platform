
# Multi-Tenant Notification Platform

A backend notification management platform developed for the Appfuxion technical assessment.

The platform allows multiple tenants to create notification campaigns, import recipients through CSV files, and deliver notifications asynchronously through simulated Email, SMS and Push providers.

## 1. Features

- Multi-tenant campaign management
- RESTful API endpoints
- Streaming CSV recipient import
- Asynchronous notification processing
- Email, SMS and Push notification simulation
- Automatic retry with exponential backoff
- Manual retry for failed notifications
- Idempotency and duplicate delivery prevention
- Channel-based rate limiting
- Stuck notification job recovery
- Recipient suppression and opt-out management
- Timezone-based quiet hours
- Transactional notification exceptions
- Structured logging without recipient contact information
- Database version control using Flyway
- Automated unit and integration testing

## 2. Technology Stack

| Technology | Purpose |
|---|---|
| Java 21 | Programming language |
| Spring Boot | Backend application framework |
| Spring MVC | REST API development |
| Spring Data JPA | Database access |
| PostgreSQL | Relational database and persistent job queue |
| Flyway | Database schema migration |
| Apache Commons CSV | Streaming CSV processing |
| Maven | Dependency and build management |
| JUnit 5 | Automated testing |
| Mockito | Unit testing and mocking |
| MockMvc | REST API integration testing |
| Spring Boot Actuator | Application health monitoring |

## 3. System Architecture

The application follows a layered modular monolith architecture.

```mermaid
flowchart TD
    Client[API Client] --> Controller[REST Controllers]
    Controller --> Service[Business Services]
    Service --> CSV[CSV Import Service]
    Service --> Compliance[Compliance Service]
    Service --> Repository[JPA Repositories]
    Repository --> DB[(PostgreSQL)]

    Worker[Scheduled Notification Worker] --> DB
    Worker --> Compliance
    Worker --> Provider[Simulated Provider Service]
    Provider --> Limiter[Channel Rate Limiter]
    Provider --> DB
    Worker --> Result[Notification Result Service]
    Result --> DB
```

PostgreSQL acts as both the application database and persistent notification job queue.

Campaign creation and notification delivery are separated to prevent provider latency from blocking API requests.

## 4. Project Structure

```text
src/
├── main/
│   ├── java/com/example/demo/
│   │   ├── compliance/
│   │   ├── config/
│   │   ├── controller/
│   │   ├── dto/
│   │   ├── entity/
│   │   ├── enums/
│   │   ├── exception/
│   │   ├── provider/
│   │   ├── repository/
│   │   ├── service/
│   │   ├── worker/
│   │   └── DemoApplication.java
│   └── resources/
│       ├── db/migration/
│       └── application.properties
└── test/
    ├── java/com/example/demo/
    └── resources/
        └── application-test.properties
```

## 5. Prerequisites

- Java Development Kit (JDK) 21
- PostgreSQL
- Git

The Maven Wrapper is included in the repository. A separate Maven installation is not required.

## 6. Installation and Setup

### Step 1: Clone the repository

```bash
git clone https://github.com/tjy572/Multi-Tenant-Notification-Campaign-Platform.git
cd Multi-Tenant-Notification-Campaign-Platform
```

### Step 2: Create the PostgreSQL databases

Execute the following commands in PostgreSQL:

```sql
CREATE DATABASE notification_platform;
CREATE DATABASE notification_platform_test;
```

The second database is used exclusively for automated integration testing.

### Step 3: Configure the database

The default database configuration is:

| Property | Value |
|---|---|
| Host | localhost |
| Port | 5432 |
| Database | notification_platform |
| Username | postgres |
| Password | DB_PASSWORD environment variable |

If your PostgreSQL configuration is different, update the datasource properties accordingly.

For Windows Command Prompt:

```cmd
set "DB_PASSWORD=your_postgresql_password"
```

For PowerShell:

```powershell
$env:DB_PASSWORD="your_postgresql_password"
```

For Linux or macOS:

```bash
export DB_PASSWORD="your_postgresql_password"
```

Do not commit database passwords or other credentials to the repository.

### Step 4: Run the application

Windows:

```cmd
mvnw.cmd spring-boot:run
```

Linux or macOS:

```bash
./mvnw spring-boot:run
```

Flyway automatically creates the database schema and inserts demonstration tenants during application startup.

### Step 5: Verify application health

Open:

```text
http://localhost:8080/actuator/health
```

Expected response:

```json
{
  "status": "UP"
}
```

## 7. API Documentation

Base URL:

```text
http://localhost:8080
```

### Tenant Identification

Campaign API requests require the following HTTP header:

```text
X-Tenant-Id: 11111111-1111-1111-1111-111111111111
```

Two demonstration tenants are provided through Flyway migrations:

| Tenant | Tenant ID |
|---|---|
| Tenant A | 11111111-1111-1111-1111-111111111111 |
| Tenant B | 22222222-2222-2222-2222-222222222222 |

The tenant header is used for demonstration purposes and does not provide production-grade authentication.

### Available Endpoints

| Method | Endpoint | Description |
|---|---|---|
| POST | /campaigns | Create a notification campaign |
| GET | /campaigns | Retrieve campaigns for a tenant |
| GET | /campaigns/{id} | Retrieve campaign details and statistics |
| POST | /campaigns/{id}/retry-failures | Retry failed notifications |
| POST | /provider/email/send | Simulate email delivery |
| POST | /provider/sms/send | Simulate SMS delivery |
| POST | /provider/push/send | Simulate push notification delivery |
| GET | /actuator/health | Check application health |

### 7.1 Create Campaign

Endpoint:

```http
POST /campaigns
```

Content-Type:

```text
multipart/form-data
```

Required header:

```text
X-Tenant-Id: 11111111-1111-1111-1111-111111111111
```

Form data:

| Field | Type | Example |
|---|---|---|
| name | Text | Welcome Campaign |
| channel | Text | EMAIL |
| message | Text | Welcome to our platform! |
| transactional | Boolean | false |
| file | File | recipients.csv |

Supported channels:

- EMAIL
- SMS
- PUSH

Example CSV file:

```csv
recipientId,email,phone,timezone
R001,alice@example.com,+60123456781,Asia/Kuala_Lumpur
R002,bob@example.com,+60123456782,Asia/Kuala_Lumpur
```

The recipientId, email and phone headers are required.

The timezone column is optional. If omitted or empty, Asia/Kuala_Lumpur is used.

Email campaigns require a valid email destination. SMS campaigns require a valid phone destination. Push notifications use the recipient identifier as a simulated destination.

Successful requests return HTTP 202 Accepted.

Example response excerpt:

```json
{
  "name": "Welcome Campaign",
  "channel": "EMAIL",
  "status": "PENDING",
  "statistics": {
    "total": 2,
    "pending": 2,
    "processing": 0,
    "sent": 0,
    "failed": 0,
    "skipped": 0
  }
}
```

### 7.2 Retrieve Campaigns

```http
GET /campaigns
```

Returns campaigns belonging to the specified tenant.

Successful response: HTTP 200 OK.

### 7.3 Retrieve Campaign Details

```http
GET /campaigns/{id}
```

Returns campaign information and notification statistics.

Successful response: HTTP 200 OK.

A nonexistent campaign or a campaign belonging to another tenant returns HTTP 404 Not Found.

### 7.4 Retry Failed Notifications

```http
POST /campaigns/{id}/retry-failures
```

No request body is required.

Only failed notification jobs belonging to the specified tenant and campaign are requeued.

Example response excerpt:

```json
{
  "retriedCount": 2
}
```

Successful response: HTTP 202 Accepted.

### 7.5 Simulated Notification Providers

The application provides three simulated provider endpoints:

```http
POST /provider/email/send
POST /provider/sms/send
POST /provider/push/send
```

Example request body:

```json
{
  "tenantId": "<tenant-uuid>",
  "campaignId": "<campaign-uuid>",
  "notificationId": "<notification-job-uuid>",
  "idempotencyKey": "<existing-job-idempotency-key>",
  "destination": "alice@example.com",
  "message": "Welcome to our platform!"
}
```

Provider requests must reference an existing notification job and its associated campaign and idempotency key.

The providers simulate:

- Random latency between 50 and 200 milliseconds
- Approximately 20% delivery failure probability
- A maximum of 100 requests per minute per channel
- Persistent successful delivery receipts

| HTTP Status | Meaning |
|---|---|
| 200 | Notification delivered |
| 429 | Channel rate limit exceeded |
| 503 | Simulated provider failure |

No actual emails, SMS messages or push notifications are sent.

## 8. Notification Processing Workflow

```mermaid
stateDiagram-v2
    [*] --> PENDING
    [*] --> SKIPPED: Suppressed recipient
    PENDING --> PROCESSING: Worker claims job
    PROCESSING --> SENT: Successful delivery
    PROCESSING --> PENDING: Retry or rate limit
    PROCESSING --> PENDING: Quiet hours or stale recovery
    PROCESSING --> FAILED: Retry limit reached
    PROCESSING --> SKIPPED: Recipient opted out
    FAILED --> PENDING: Manual retry
    SENT --> [*]
    SKIPPED --> [*]
```

The scheduled worker claims eligible notification jobs in batches of up to 20 using PostgreSQL row-level locking and SKIP LOCKED.

The worker runs with a two-second fixed delay between processing cycles.

Job claiming is committed before provider execution.

Stale processing jobs can be recovered and returned to the pending queue.

## 9. Retry and Failure Handling

Failed deliveries are retried using exponential backoff.

| Retry | Delay |
|---|---|
| First retry | 5 seconds |
| Second retry | 10 seconds |
| Third retry | 20 seconds |

Each notification supports three automatic retries after its initial delivery attempt.

If the retry limit is reached, the notification is marked as FAILED.

Rate-limited notifications are deferred for 60 seconds without consuming an automatic retry.

Failed notifications can also be requeued through the manual retry endpoint.

## 10. Idempotency

Each notification job uses a deterministic idempotency key based on its campaign ID and internal recipient ID.

```text
campaignId:recipientId
```

Database unique constraints prevent duplicate notification jobs within the same campaign.

Successful simulated provider deliveries are persisted in the provider_deliveries table.

When a previously delivered notification is processed again, the provider returns the existing delivery receipt instead of creating another delivery.

This supports safe reprocessing in the simulated provider environment.

## 11. Compliance Rules

### Recipient Suppression

Recipients recorded in the suppression list are excluded from delivery.

Suppression applies across campaigns and notification channels within the same tenant.

Suppressed notifications are recorded as SKIPPED for auditing purposes.

### Quiet Hours

Non-transactional SMS and Push notifications are restricted between 10:00 PM and 8:00 AM in the recipient's local timezone.

Notifications during quiet hours are deferred until 8:00 AM.

Email notifications are not subject to this restriction.

Transactional notifications are exempt from quiet hours but remain subject to recipient suppression.

### Privacy

Application-generated structured delivery logs use identifiers and processing statuses instead of recipient email addresses, phone numbers or message contents.

## 12. Database Design

The database contains seven main tables:

| Table | Purpose |
|---|---|
| tenants | Stores tenant information |
| campaigns | Stores notification campaigns |
| recipients | Stores tenant-scoped recipient information |
| notification_jobs | Stores persistent notification jobs |
| delivery_attempts | Records provider delivery attempts |
| suppression_list | Stores recipient opt-out information |
| provider_deliveries | Stores successful provider delivery receipts |

Database integrity is supported through:

- Primary keys and foreign keys
- Tenant-scoped relationships
- Unique constraints
- Status check constraints
- Database indexes
- Transactional campaign creation

### Flyway Migrations

```text
V1__create_initial_schema.sql
V2__seed_demo_tenants.sql
V3__create_provider_deliveries.sql
```

Database schema changes are managed through versioned migrations rather than manual table creation.

## 13. Automated Testing

The project contains 54 automated tests.

| Test Class | Tests | Result |
|---|---:|---|
| ComplianceServiceTest | 10 | Passed |
| ChannelRateLimiterTest | 7 | Passed |
| NotificationResultServiceTest | 11 | Passed |
| CsvImportServiceTest | 15 | Passed |
| CampaignIntegrationTest | 10 | Passed |
| DemoApplicationTests | 1 | Passed |
| Total | 54 | Passed |

Latest verified test results:

```text
Tests run: 54
Failures: 0
Errors: 0
Skipped: 0
BUILD SUCCESS
```

Verified on 29 December 2026.

### Run All Tests

Ensure PostgreSQL is running, the test database exists and the DB_PASSWORD environment variable is configured.

Windows:

```cmd
mvnw.cmd test
```

Linux or macOS:

```bash
./mvnw test
```

Integration tests use a separate PostgreSQL database named notification_platform_test.

Scheduled notification processing is disabled under the test profile to provide predictable test results.

## 14. Design Decisions

### Modular Monolith

A modular monolith was selected to reduce deployment complexity while maintaining separation between campaign management, compliance, notification processing and provider simulation.

### Database-Backed Job Queue

PostgreSQL was selected as a persistent job queue to reduce infrastructure requirements and support transactional consistency.

Campaigns and their notification jobs are created within the same database transaction.

### Streaming CSV Processing

CSV records are processed incrementally instead of loading the entire file into a collection.

The persistence context is flushed and cleared every 500 processed records to reduce memory usage.

### Asynchronous Processing

Campaign creation returns HTTP 202 Accepted without waiting for notification delivery.

Scheduled workers process notification jobs independently.

## 15. Current Limitations and Future Improvements

This implementation is a technical assessment prototype rather than a production-ready notification platform.

Current limitations include:

- Tenant identification uses an HTTP header instead of authenticated tenant identities.
- Rate limiting is maintained in memory and is limited to a single application instance.
- Provider endpoints are intended for local simulation and require stronger access controls before production use.
- Notification providers are simulated rather than connected to external services.
- Recipient information can be updated by subsequent campaign imports.
- Large CSV imports use a single database transaction.
- High-volume throughput and concurrent worker behaviour have not been fully load-tested.
- Push notification destinations use simulated recipient identifiers instead of device tokens.

Potential production improvements include:

- JWT authentication and role-based access control
- Redis-based distributed rate limiting
- Dedicated message brokers and transactional outbox
- Circuit breakers for external providers
- Dead-letter queues
- Batch database operations
- Immutable notification destination snapshots
- Distributed tracing and correlation IDs
- Centralised monitoring and alerting
- Load testing and horizontal scaling
- Production deployment automation and continuous delivery

## 16. AI Assistance Disclosure

OpenAI ChatGPT was used during development to assist with architecture planning, implementation guidance, debugging, automated test design and documentation.

The implementation was developed incrementally and verified locally through application execution, REST API testing, PostgreSQL queries and automated tests.

AI-assisted suggestions were evaluated and adjusted during implementation.

## 17. Docker and Continuous Integration

The application supports containerized deployment using Docker and Docker Compose. A multi-stage Dockerfile separates the Java 21 build environment from the runtime environment.

### Running with Docker

Prerequisites:
- Docker
- Docker Compose

For Windows Command Prompt, configure the database password:

```cmd
set "DB_PASSWORD=your_database_password"
```

For Linux or macOS:

```bash
export DB_PASSWORD='your_database_password'
```

Start the application and PostgreSQL containers:

```bash
docker compose up --build -d
```

Application URL: http://localhost:8081

Health check: http://localhost:8081/actuator/health

Stop the containers while preserving database data:

```bash
docker compose down
```

### GitHub Actions CI Pipeline

The automated CI pipeline includes:

- Java 21 application build
- Automated unit and integration testing
- Checkstyle source code validation
- Docker Compose configuration validation
- Multi-stage Docker image build
- Container startup
- Application health and API smoke testing
- Automatic container cleanup

The complete pipeline successfully passed on 29 December 2026 in approximately 2 minutes and 2 seconds. Docker execution was verified using a GitHub-hosted runner rather than a local Docker installation.

## 18. Performance Benchmark

The platform was benchmarked locally using synthetic recipients and simulated notification providers.

| Recipients | Successful | Failed | End-to-End Duration | Success Rate |
|---:|---:|---:|---:|---:|
| 100 | 100 | 0 | 100.765s | 100% |
| 250 | 250 | 0 | 273.469s | 100% |
| 1,000 | 995 | 5 | 869.516s | 99.5% |

Overall, 1,345 out of 1,350 notifications were successfully processed, achieving a combined success rate of 99.63%.

Benchmark scripts are available in the `scripts/` directory, and the original benchmark results are stored in `benchmark-results/`.

These results demonstrate the behaviour of the current application under local simulated workloads. They do not represent verified production capacity for two million recipients or ten million daily notifications.

## 19. Author

Teo Jia Yao
Bachelor of Software Engineering (Honours)
Tunku Abdul Rahman University of Management and Technology (TAR UMT)
Developed for the Appfuxion Technical Assessment.

