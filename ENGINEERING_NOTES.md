# Engineering Notes
**Multi-Tenant Notification & Campaign Platform**  
Appfuxion Technical Assessment — Backend Engineer (Internship)  
Teo Jia Yao | 29 December 2026

## 1. Scope and engineering approach

The implementation prioritises correctness, recoverability and practical deployment over distributed infrastructure. It is a functional backend assessment prototype built with Java 21, Spring Boot 4.2.1, Spring MVC, Spring Data JPA, PostgreSQL, Flyway and Apache Commons CSV. The submission covers the core campaign API, database-backed asynchronous processing, simulated EMAIL/SMS/PUSH delivery, retry handling and compliance checks. It implements the batch-worker option described in Part 4, and has now been benchmarked locally with 100, 250 and 1,000 synthetic recipients. The two-million-recipient scenario remains a design target, not a demonstrated capacity.

These notes address all six Part 0 questions in the assessment brief (p. 2), with explicit comparisons to Parts 3–5 (pp. 5–11). Statements about implemented behaviour are grounded in the submitted source; production proposals and capacity estimates are not claims of delivered functionality.

## 2. Architecture decisions and trade-offs

### 2.1 Modular monolith and persistent job queue

The application separates HTTP controllers, services, repositories, entities, compliance rules, worker orchestration and provider simulation within one deployable Spring Boot application. Campaign management and notification delivery are distinct functional responsibilities, but share a database and deployment. This is a pragmatic modular monolith, not independently deployable microservices or a complete rich Domain-Driven Design (DDD) implementation. Domain transitions are mainly concentrated in service classes; entities are largely mutable persistence models.

The campaign and notification jobs are written together using a database transaction. The notification_jobs table doubles as the durable work queue. This avoids the dual-write problem between a database and a separate message broker in the current design, reduces setup complexity and makes local testing straightforward. The trade-off is that polling and delivery-related writes compete with application queries for database resources. There is no event broker, transactional event outbox or event-based domain integration implemented.

| Decision | Benefit | Trade-off |
|---|---|---|
| Spring MVC, JPA and PostgreSQL | Familiar HTTP and relational transaction model; simple setup | Blocking I/O; ORM overhead and database contention |
| Database-backed polling | Durable jobs; no external queue infrastructure | Polling delay; queue traffic shares the database |
| Single transaction per import | Atomic campaign, recipient and job creation | Long transactions for large uploads; no partial progress |
| Simulated provider in the application | Repeatable local environment without external messaging or cost | Not evidence of external provider reliability or delivery |
| Flyway migrations; Hibernate validate | Reproducible schema and constraints | Schema changes require coordinated migration planning |

### 2.2 Request and processing flow

1. POST /campaigns receives multipart campaign metadata and a CSV file, with X-Tenant-Id identifying the tenant. CampaignService validates the tenant, persists the campaign, streams recipient rows and creates one job per distinct recipient in that campaign, using the key campaignId:recipient UUID.
2. Suppression and quiet-hour checks run before enqueuing. Eligible jobs are PENDING; suppressed jobs are SKIPPED; quiet-hour jobs are PENDING with a later next_attempt_at.
3. The import commits before HTTP 202 Accepted is returned. The delivery itself is asynchronous; CSV ingestion is not. GET /campaigns and GET /campaigns/{id} return tenant-scoped campaign details and job counts.
4. NotificationWorker polls every two seconds after the previous run completes, claims up to 20 due jobs, and processes them sequentially. NotificationProcessingService reloads the campaign and recipient and rechecks compliance before invoking the simulator.
5. The simulator persists a successful delivery receipt independently of worker completion. NotificationResultService records attempts and updates job status. CampaignStatusService periodically derives campaign status from the underlying jobs. POST /campaigns/{id}/retry-failures requeues terminal failures.

**Source anchors:** controller/CampaignController.java, controller/CampaignRetryController.java, service/CampaignService.java, worker/NotificationWorker.java, worker/NotificationClaimService.java, worker/NotificationProcessingService.java, provider/SimulatedProviderService.java, worker/NotificationResultService.java and repository/CampaignRepository.java.

### 2.3 Data model and integrity

Flyway V1 creates tenants, campaigns, recipients, notification_jobs, delivery_attempts and suppression_list; V2 seeds two demo tenants; V3 adds provider_deliveries. Composite foreign keys bind child records to their parent within the same tenant. Unique constraints protect tenant-specific recipient identifiers, job idempotency keys, campaign-recipient pairs, attempt numbers and successful provider receipts. Status checks, non-negative retry counts and latency constraints enforce basic integrity. Partial indexes support due PENDING jobs and stale PROCESSING jobs; tenant/campaign/status indexes support lookups and statistics.

The model separates a work item (notification job), its processing history (attempts) and its simulated delivery receipt. A repeated attempt is not necessarily a duplicate delivery. Flyway owns schema changes and Hibernate validates mappings rather than generating the schema. The shared-schema approach is inexpensive and convenient for a small system but requires explicit tenant filtering and makes noisy-neighbour contention possible.

**Source anchors:** resources/db/migration/V1__create_initial_schema.sql through V3__create_provider_deliveries.sql; resources/application.properties; entity and repository packages.

## 3. Reliability and failure handling

### 3.1 Claim, delivery and result transactions

NotificationClaimService selects due PENDING jobs using PostgreSQL FOR UPDATE SKIP LOCKED, orders by next_attempt_at and id, limits the batch to 20 and marks the rows PROCESSING in a transaction. Locks are released at commit, before normal worker processing. This prevents simultaneous claims of the same locked row, although multi-instance behaviour has not been load-tested.

SimulatedProviderService uses a separate REQUIRES_NEW transaction, obtains a pessimistic job lock, validates tenant/job/campaign/key/channel consistency and checks for an existing receipt. A new successful simulation writes a unique receipt, with a provider message ID and latency. NotificationResultService then acquires the job lock in another transaction and checks that its status and processing_started_at still match the original claim. It writes the attempt and updates the job atomically. Claim timestamps are truncated to microseconds to avoid precision mismatch with PostgreSQL.

If a receipt commits but completion fails, a later processing attempt can reuse the same receipt and message ID. Unique constraints enforce at most one successful simulated receipt per job/key. This is strong database-level deduplication for the simulator, not a guarantee of exactly-once external delivery. The simulator's receipt lookup follows rate admission, so even a replay may temporarily be rate-limited. An external provider could accept a request before the application records the outcome; production requires provider-side idempotency or reconciliation.

### 3.2 Failure scenarios and current behaviour

| Scenario | Implemented response | Residual limitation |
|---|---|---|
| Invalid CSV / unknown tenant | Validation error; campaign import rolls back on unchecked exceptions | Entire large upload must be retried |
| Simulated transient failure | Backoff at 5, 10 and 20 seconds; default three retries after the initial attempt | Fixed exponential schedule without jitter |
| Retry budget exhausted | Job becomes FAILED; operator can requeue via retry-failures | Manual retry resets budget; no DLQ or approval control |
| Channel limit reached | RATE_LIMITED attempt; PENDING for 60 seconds, no retry-count increase | Can defer indefinitely; retries may synchronise |
| Worker exception / crash before completion | PROCESSING remains; recovery resets claims older than 120 seconds, on a 30-second fixed-delay schedule | No heartbeat or unique lease token; scheduling and DB delays extend recovery |
| Crash after receipt commit | Reuse stored receipt on reprocessing; no second successful receipt | External side effects are not covered |
| Stale worker result | Reject completion if status or claim timestamp differs | Timestamp fencing protects result writes, not every dispatch side effect |
| Database outage | Transaction failure prevents partial commit; persisted jobs remain available when DB returns | No HA database, outage drill, or explicit connection/circuit-breaker policy |
| Provider outage / retry storm | Individual failed attempts and backoff; rate limiter constrains admitted requests | No circuit breaker, jitter, retry budget across campaigns or outage isolation |

Campaign status is synchronised every three seconds after the preceding run finishes. All newly pending jobs with no retries produce PENDING; outstanding pending/processing jobs otherwise produce PROCESSING; once all jobs are terminal, any FAILED job makes the campaign FAILED, otherwise it is COMPLETED (including SKIPPED). API counts and status can momentarily differ while workers are running; five separate status counts are not an atomic snapshot under READ COMMITTED.

**Source anchors:** repository/NotificationJobRepository.java, worker/NotificationRecoveryService.java, worker/NotificationResultService.java, worker/CampaignStatusService.java, service/CampaignRetryService.java and provider/SimulatedProviderService.java.

## 4. Scalability and throughput

### 4.1 Existing scaling mechanisms

- Streaming CSV: CsvImportService iterates Apache Commons CSV records using a UTF-8 Reader rather than materialising the whole file into a collection. CampaignService flushes and clears the JPA persistence context every 500 rows. The 50 MB file and 51 MB request caps, with a 0-byte multipart disk threshold, constrain upload size and memory pressure. Flush/clear reduces retained entities but does not commit each batch; there are per-row reads and writes.
- Batch worker: a bounded claim of 20 avoids loading the entire backlog. SKIP LOCKED permits competing claim transactions to take different rows. The current worker is sequential and sleeps during simulation; no explicit worker pool, virtual-thread executor or per-tenant scheduling is configured.
- Throttling: ChannelRateLimiter uses synchronised, per-channel sliding windows of monotonic timestamps (100 accepted requests per 60 seconds). The three channels have independent budgets within one JVM. Simulation targets 50–200 ms latency and 20% random failure probability, matching the assessment's requested ranges. The limiter resets on restart and is not shared across JVMs.
- Back-pressure is partial: fixed batch size, upload limits and rate-limit deferral bound some resource use, but there is no admission control based on backlog, per-tenant quota, bounded persistent queue, adaptive throttling or dedicated saturation response. Quiet-hour release can concentrate demand at 08:00.

### 4.2 Capacity estimates — not benchmark results

| Scenario | Theoretical capacity / required rate |
|---|---|
| One channel at 100 attempts/minute | 144,000 attempts/day; 1.67 attempts/sec |
| All three channels at full rate | 432,000 attempts/day; 5 attempts/sec |
| Two million recipients, one channel | At least 20,000 minutes (13.9 days), without retries |
| Ten million notifications/day | 115.7 successful deliveries/sec on average |
| At 20% independent transient failures | About 144.7 admitted attempts/sec to sustain 115.7 successes/sec, assuming retries eventually succeed |

These are optimistic arithmetic estimates assuming uninterrupted operation, sufficient ready jobs and full provider utilisation. The real throughput is lower with polling delays, database overhead, exhausted retries, quiet hours, suppression, duplicate receipt checks and traffic skew. More worker instances cannot legitimately raise a shared provider quota. With a hard cap of 100 requests/minute per channel, the ten-million-per-day target is impossible without additional approved provider capacity, accounts or routes. At 20% failures, the target needs roughly 8,681 attempts/minute across qualified capacity pools, before peak headroom. The actual service has not been demonstrated against two million recipients or ten million daily deliveries.

### 4.3 Measured local benchmarks (Part 4)

Three sequential EMAIL campaigns were run on 29 December 2026 using Java 21, Spring Boot 4.2.1, PostgreSQL 18.6 and the local simulator. A separate database (notification_platform_benchmark) was migrated through V3 and the service ran on localhost:8081. The standard-library Python scripts generate synthetic CSV rows, submit multipart requests to POST /campaigns, poll the campaign by ID approximately every five seconds, and write JSON samples and terminal statistics. The 100-request/minute channel limit was retained. No real email was sent; no parallel tenant load was introduced.

| Metric | Run 1 | Run 2 | Run 3 |
|---|---:|---:|---:|
| CSV recipients | 100 | 250 | 1,000 |
| Submission (s) | 0.468 | 2.469 | 2.219 |
| After acceptance (s) | 100.297 | 271.000 | 867.297 |
| End-to-end (s) | 100.765 | 273.469 | 869.516 |
| Sent | 100 | 250 | 995 |
| Failed / skipped | 0 / 0 | 0 / 0 | 5 / 0 |
| Pending / processing at finish | 0 / 0 | 0 / 0 | 0 / 0 |
| Success rate | 100.0% | 100.0% | 99.5% |
| Sent/min (end-to-end) | 59.54 | 54.85 | 68.66 |
| Campaign status | COMPLETED | COMPLETED | FAILED |
| Peak observed pending | 100 | 250 | 1,000 |

Across the three runs, 1,345 of 1,350 jobs were SENT (99.63%); five were recorded as FAILED in the 1,000-recipient run. All campaigns reached a terminal status and no jobs remained PENDING or PROCESSING. The last campaign's FAILED status is consistent with the aggregation rule that any terminal failed job makes a campaign FAILED. The benchmark's outcome of finished means the script observed completion, not that every delivery succeeded. There were no skipped jobs.

**Benchmark progress:** the sampled successful-delivery curves show bursts followed by flat periods. In the 100-recipient run, 79 deliveries had succeeded by about 25 seconds and delivery resumed at about 85 seconds. In the 250-recipient run, the count plateaued at 80, 156 and 233. This is consistent with the 100-per-minute sliding window, the 60-second rate-limit deferral and retries. It demonstrates backlog retention and eventual processing in these runs, but the exact cause of each pause, admitted attempt rate and retry exhaustion require delivery-attempt records; the JSON does not contain those records.

The end-to-end successful throughput was 59.54, 54.85 and 68.66 deliveries/minute. These are observed rates from the POST start through the final status poll, not provider-request rates or rolling-window compliance checks. The 1,000-recipient import was faster than the 250-recipient import in this sample; one run per size cannot establish an ingestion scaling trend. JVM warm-up, database caching, random outcomes, poll timing and resource contention may explain variation, but were not controlled or measured.

**Reproduction:** use the local simulator, an isolated database and synthetic data. From the repository root, run python scripts/generate_recipients.py --count 1000 --output benchmark-results/recipients-1000.csv, then python scripts/load_test.py --csv benchmark-results/recipients-1000.csv --output benchmark-results/result-1000.json --timeout 2400. Configure the script's local BASE URL to the actual Spring Boot port (8081 for these runs). Use new filenames for repeat runs; the scripts intentionally do not overwrite results or cancel an outstanding campaign. Repeat with 100 and 250 rows and suitable timeouts.

**Evidence:** benchmark-results/result-100.json, result-250.json and result-1000.json (21, 55 and 174 status samples respectively); candidate-supplied startup and test-console output; scripts/generate_recipients.py and scripts/load_test.py prepared with AI assistance and executed locally by the candidate. These JSON files were inspected, not regenerated in the review environment.

### 4.4 Bottlenecks and proposed scale-out path

The major bottlenecks are per-row import SQL and the single import transaction; sequential blocking delivery; global due-job polling and shared provider quota; repeated per-campaign count queries; and a status synchronisation query aggregating the jobs table. The simulator also holds a database lock/transaction during simulated latency. These patterns will be costly as history and tenant traffic grow.

For production, first decouple ingestion from the API: accept an authenticated upload, persist metadata and enqueue an import task; stream from object storage into staging tables, validate in bounded chunks and use bulk inserts/upserts. Return 202 after durable acceptance, with import progress and failure reporting. Use bounded parallel consumers partitioned by channel and tenant, fair scheduling, short database transactions and per-provider concurrency controls. A broker plus transactional outbox would support reliable asynchronous events; consumers must remain idempotent. Use a shared distributed rate limiter, aligned with provider quotas, and avoid launching work that cannot obtain permits. Apply per-tenant admission limits and queue-age thresholds (reject or delay excess traffic).

For storage, use indexed active-job tables and archive old attempts/receipts under a thought-through retention policy. Consider time-based partitions for high-volume history and tenant-based sharding only after measuring contention. Preserve the uniqueness/deduplication guarantee across partition and retention boundaries. Maintain incremental campaign counters or projections for efficient, paginated reads; reconcile counters with durable job state.

**Source anchors:** service/CsvImportService.java, service/CampaignService.java, provider/ChannelRateLimiter.java, worker/NotificationWorker.java, repository/NotificationJobRepository.java, repository/CampaignRepository.java and application.properties.

## 5. Security, privacy and business-rule compliance

### 5.1 Tenant isolation and API protection

Campaign read and retry operations filter by tenant ID; campaign creation validates tenant existence. Worker and provider lookups include tenant context, while composite foreign keys prevent cross-tenant relationship creation. Parameter binding and bean/CSV validation are used; upload size is bounded. GlobalExceptionHandler maps common validation, not-found and upload-size errors to 400, 404 and 413 respectively. PUSH uses the external recipient identifier as a simulated destination rather than a device token. No actual email, SMS or push message is transmitted. The simulator exposes channel endpoints with HTTP 200, 503 and 429 for SENT, FAILED and RATE_LIMITED.

However, X-Tenant-Id is a caller-supplied UUID, not authentication. A client that knows another tenant ID can impersonate that tenant. The provider simulation endpoints accept identifiers in a request body, and the simulator does not require a valid PROCESSING claim or independently enforce suppression and quiet hours. Direct calls can bypass worker rules; request destination/message are not checked against canonical job data. These endpoints must be restricted to trusted internal callers before production. The existing cross-tenant integration test verifies tenant filtering, not authenticated authorisation.

Production priorities are to derive tenant identity from verified credentials, enforce role-based authorisation and tenant membership, restrict provider endpoints, use least-privilege database accounts and transport encryption, and consider PostgreSQL row-level security as defence in depth. Database credentials use the DB_PASSWORD environment variable in both main and test configuration, but the local database username is postgres. Rotate any credentials exposed during development and keep secrets out of source, logs and reports.

### 5.2 Compliance rules and scope

| Rule | Implementation and boundaries |
|---|---|
| Opt-out (SKIP) | ComplianceService checks suppression at creation and again before worker delivery. SKIPPED is terminal and does not count as failure. The current list is per tenant and recipient, not per channel as specified in the brief. Transactional sends also respect suppression on the worker path. |
| Quiet hours (DELAY) | SMS/PUSH are deferred from 22:00 inclusive to 08:00 exclusive in recipient local time. Java ZoneId converts to an Instant for the next permitted time; EMAIL and transactional campaigns bypass quiet hours. Worker rechecks before delivery. |
| Privacy-aware logs | Main provider/result/worker logs use identifiers, status and retry count rather than full addresses or message bodies. This is data minimisation by omission, not a general masking/redaction system. |
| Tenant credits and five-minute deduplication | Not implemented; these are optional junior business rules. Same-campaign job deduplication is implemented, not cross-campaign content/time deduplication. |

The business rules are centralised in ComplianceService with explicit service calls; this is a lightweight rule mechanism rather than a configurable rule-engine framework. CSV permits a timezone column, defaults missing/blank values to Asia/Kuala_Lumpur and rejects invalid zone IDs. A production implementation needs verified timezone/consent provenance, channel-specific opt-out with auditable changes, stricter transactional-message privileges, policy versions and an agreed rule for consent changes during dispatch. The recipient record is mutable across campaign imports, so pending jobs can inherit changed destination or timezone information; versioned or immutable destination snapshots would improve determinism.

Email, phone and campaign message data are stored in the database. There is no dedicated encryption-at-rest configuration, retention/deletion workflow, access audit, central redaction filter or formal compliance assessment in the submission. These controls are necessary before handling real personal data; the current implementation should not be described as GDPR- or SOC 2-compliant.

**Source anchors:** compliance/ComplianceService.java, service/CampaignService.java, worker/NotificationProcessingService.java, controller/ProviderController.java, dto/ProviderRequest.java, exception/GlobalExceptionHandler.java, application properties and V1 schema.

## 6. Observability and operational support

SLF4J logs provide key-value-style context, including tenantId, campaignId, notificationId, retryCount and status across worker/result logs (not every event includes all fields). Provider logs record channel and status. Recovery and campaign synchronisation report affected row counts. Delivery attempts retain status, latency, provider response reference and error information; provider_deliveries records successful simulated receipts. Campaign API statistics expose pending, processing, sent, failed and skipped totals. Actuator exposes health and info endpoints.

There are no custom throughput dashboards, distributed correlation IDs, tracing spans, queue-age alerts, or measured SLOs. Proposed production instrumentation includes delivery requests/successes per minute by channel, failure and retry rates, throttled attempts, queue depth and oldest due job, processing and end-to-end latency percentiles, recovery counts, database lock/connection utilisation and import progress. Use structured JSON logs, redaction, correlation IDs and OpenTelemetry tracing. Avoid raw tenant or recipient IDs as unbounded metric labels; use controlled dimensions and tenant-specific dashboards where appropriate.

## 7. Verification and test evidence

The latest supplied local full-suite run finished on 29 December 2026 at 22:37:14 MYT in 16.166 seconds with BUILD SUCCESS. Review of the six archived Surefire XML and text reports in demo.zip independently confirms the reported counts below. The uploaded reports show all 54 tests passed, with zero failures, errors or skipped tests. This is verification of saved execution evidence, not a fresh test run in the review environment.

| Test class | Passed | Coverage demonstrated |
|---|---:|---|
| ComplianceServiceTest | 10 | Opt-out, SMS/PUSH windows, boundaries, email/transactional exemption |
| ChannelRateLimiterTest | 7 | Per-channel caps, rejection above 100, independent budgets |
| NotificationResultServiceTest | 11 | Sent/failed outcomes, backoff, max retries, rate-limit deferral, skip/defer, stale claim and attempt recording |
| CsvImportServiceTest | 15 | Header/row validation, trimming, timezone/defaults, length and empty-file checks |
| CampaignIntegrationTest | 10 | Create/list/detail, missing header, unknown/cross-tenant lookup, invalid CSV, retry, duplicates and rollback scenario |
| DemoApplicationTests | 1 | Spring application context loads |
| Total | 54 | 0 failures; 0 errors; 0 skipped |

The integration tests use Spring Boot, MockMvc and a separate local PostgreSQL database (notification_platform_test), with the test profile disabling scheduling. This provides more realistic SQL coverage than an in-memory database, but the suite does not run an automated end-to-end worker crash/recovery test. Testcontainers is not configured. Mockito's dynamic-agent warnings in the local log did not prevent the tests from passing.

The candidate's manual local SQL/API checks also recorded five completed job deliveries; a deliberately aged PROCESSING row recovered to SENT while the receipt count stayed at five and attempt count increased by one. A manual failed-job requeue likewise preserved the five receipts. The suppression campaign had one skipped recipient and zero receipts for skipped jobs. SMS/PUSH jobs in Los Angeles quiet hours were PENDING at inspection, scheduled for local 08:00, with no premature receipts, while transactional SMS completed during the window. These are useful scenario checks but not an actual process-kill test, a full quiet-hours release test, or a load benchmark.

Remaining verification priorities: concurrent workers and duplicate dispatch across restarts; limiter window expiration and multi-instance coordination; deterministic provider failure injection; worker-side suppression races; authenticated tenant isolation; actual upload-size limits; large CSV rollback and memory profile; long-running outage, retry storm and database failover tests. The result-service mock fixtures may log null job IDs; strengthen identity assertions against persisted rows.

**Evidence:** target/surefire-reports/TEST-*.xml and corresponding .txt reports in the uploaded archive; src/test/java/com/example/demo; src/test/resources/application-test.properties; config/SchedulingConfig.java; candidate-supplied local console and SQL outputs. Tests can be rerun using the Maven Wrapper with Java 21, a freshly prepared test database and DB_PASSWORD set (mvnw.cmd test on Windows or ./mvnw test on Unix-like systems).

## 8. Known limitations and production roadmap

The following items are intentionally separated from implemented features. The prototype is not a production deployment and does not claim full senior-level DDD/EDA or scale compliance.

| Priority | Gap / risk | Proposed improvement |
|---|---|---|
| P0 | Unauthenticated tenant header and unauthenticated simulation endpoints | Verified identity, tenant membership, RBAC, internal-only provider paths and least-privilege DB roles |
| P0 | Recipient-wide suppression (not channel-specific); direct dispatch bypass; mutable recipients | Channel-specific consent and enforced dispatch policy; canonical destination snapshot, consent audit |
| P1 | Local-only rate limit; fixed retry delay; no outage isolation | Distributed provider-aligned limits, jitter, capped backoff, retry budgets, circuit breaker, dead-letter handling and controlled replay |
| P1 | Timestamp claim guard and incomplete crash/concurrency tests | Lease token and renewal, fencing at dispatch, provider idempotency, reconciliation and concurrent/fault-injection tests |
| P1 | Large import transaction; repeated queries; no request-level deduplication | Durable asynchronous staged import, bulk writes, API idempotency key, pagination and incremental aggregates |
| P2 | Single-instance scheduling and shared database | Bounded worker pools, tenant fairness, broker/outbox, HA database, partitioning, backup/restore and failover drills |
| P2 | Limited production telemetry and deployment automation | SLOs, distributed monitoring and tracing, Testcontainers, dependency scanning and production CD |

Part 4 now includes the batch-worker implementation, basic back-pressure, the documented rate-limiting strategy, bottleneck analysis and a reproducible benchmark script with three local results. Validation remains limited to single-instance, single-tenant, sequential synthetic EMAIL campaigns of up to 1,000 recipients. Further work should repeat trials under controlled conditions, test concurrent tenants and channels, measure peak heap, database writes, queue age, per-job latency, duplicate receipts and rolling-minute admitted attempts, and exercise injected failures, worker restarts and sustained overload. Test two-million-recipient ingestion and dispatch separately after introducing bounded staged ingestion and obtaining adequate approved provider capacity. Do not disable quota protection to claim higher throughput.

Part 5 is documented in the accompanying System Design document, covering the proposed architecture for ten million notifications per day, concurrent tenant workloads, reliability, database scaling, partitioning, retention, observability and security. These proposals represent future production improvements rather than currently implemented distributed infrastructure.

## 9. AI assistance disclosure

OpenAI ChatGPT was used substantially during development for architecture planning, implementation guidance, debugging, automated test design and documentation. AI assistance included suggestions for database schema/migrations, campaign and CSV workflows, provider simulation, rate limiting, worker claim/recovery, retries, compliance rules and test cases. Suggestions were incorporated incrementally while the candidate ran the application, inspected build feedback, tested REST endpoints, checked PostgreSQL data and ran automated tests locally. ChatGPT also generated the Python benchmark scripts and helped interpret results. The candidate ran the benchmarks locally and supplied the original JSON outputs. This Engineering Notes document was drafted and revised with ChatGPT assistance using the source, archived test reports and benchmark evidence.

This disclosure covers both AI-assisted code generation and documentation; it does not represent every line as independently written. I take responsibility for reviewing the submitted implementation and explaining its design, trade-offs and test evidence during the interview.

## 10. Evidence and submission checks

This review used demo.zip and the updated demo(1).zip (source, migrations, configuration, sample CSVs and archived Surefire reports), the Appfuxion Take Home Assessment v1 brief, candidate-supplied local results, and three original benchmark JSON outputs. Java paths in the source anchors are relative to src/main/java/com/example/demo/ unless a resources path is specified. The updated archive has README.md and ENGINEERING_NOTES.md at the repository root. Replace the notes with this revision; include the two scripts and three benchmark result JSON files. Retain the Word version for review, and exclude target/ (already listed in .gitignore), local secrets and unnecessary generated CSV files from the public repository. The live GitHub repository has not been reverified. Keep the documented limits and test evidence consistent with the final source revision.

## DevOps and Continuous Integration Verification

The project implements a production-style delivery workflow using Docker, Docker Compose and GitHub Actions.

Docker Compose manages the Spring Boot application and PostgreSQL services, including database readiness checks, persistent storage and environment-based database credentials.

The CI pipeline successfully completed the application build, automated testing, basic Checkstyle linting, Docker image build, container startup and smoke testing in approximately 122 seconds.

The application health endpoint and campaign retrieval API were successfully exercised in the smoke test.

The initial Docker build failed because the Dockerfile was empty. After correcting the file, the complete pipeline passed. This demonstrates how continuous integration detects delivery configuration problems before deployment.

Docker execution was verified on a GitHub-hosted runner. Local Docker execution, production deployment, distributed infrastructure and disaster recovery testing remain outside the verified implementation scope.