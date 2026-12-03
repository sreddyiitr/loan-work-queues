### Key Business Logic & Testing Updates Baked Into the Prompt

To handle the expanded auto loan domain rules, agent-capability constraints, and automated testing requirements, the updated Claude Code prompt incorporates five critical upgrades:

1. **Full Application Lifecycle & Queue Routing Matrix:**
* **Terminal Status (`FUNDED`):** Closes any open queue assignment (`COMPLETED`) and skips queue routing.
* **Unfunded Status (`UNFUNDED`):** Routes directly to a dedicated `UNFUNDED_REVIEW_QUEUE` for dealer follow-up / cancellation processing.
* **Fraud Flag / Status (`FRAUD_REVIEW`):** Routes strictly to `FRAUD_SPECIALIST_QUEUE`, restricted exclusively to fraud-certified specialists.
* **Funding Status (`FUNDING`):** Evaluates open stipulations (`NO_STIPS` -> `FUNDING_READY_QUEUE`, `GAP_STIP` -> `GAP_VERIFICATION_QUEUE`, `INCOME_STIP` -> `PROOF_OF_INCOME_QUEUE`, `ID_VERIFICATION_STIP` -> `ID_VERIFICATION_QUEUE`, `OUTBOUND_CALL_STIP` -> `OUTBOUND_CALL_QUEUE`).
* **In-Review Status (`IN_REVIEW`):** Routes `PROOF_OF_INCOME` and `PROOF_OF_RESIDENCE` stips to their respective specialist queues.
* **Approved Status (`APPROVED`):** Routes to `APPROVED_PRE_FUNDING_QUEUE` (or state-specific approval queues).


2. **Agent Entitlements, Geography & Capability Constraints:**
* Models `agents` and `queue_entitlements` (agent country/geography, allowed US states, permitted stip/task skills such as `OUTBOUND_CALL`, `FRAUD_INVESTIGATION`, `PROOF_OF_INCOME`, `PROOF_OF_RESIDENCE`, `GAP_WAIVER`, `ID_VERIFICATION`).
* **Skill-Relaxation Rebalancing** respects geography and capability guardrails—when `PROOF_OF_RESIDENCE` or `PROOF_OF_INCOME` spikes, excess `READY` items spill over to cross-trained generalist queues only within approved geographies, while `FRAUD` and `OUTBOUND_CALL` items never relax to uncertified agents.


3. **WireMock Server & 250+ Deterministic Test Dataset:**
* Generates a standalone WireMock configuration (`wiremock/mappings` + programmatic seed generator) serving **250+ distinct auto loan applications** across all 11 lifecycle/stip scenarios, distributed across US states (`TX`, `CA`, `NY`, `FL`, `IL`, `OH`, `GA`, `PA`, `NC`, `AZ`), plus agent profiles across multiple geographies.
* Includes an **automated startup/CLI seeder** that publishes all 250+ `applicationId` events into **AWS Emulator** (`ghcr.io/xsavikx/aws-emulator:latest` on port `9297`) SQS so the system populates itself end-to-end on boot in local/dev profiles.


4. **Enforced 90%+ Unit & Functional Coverage:**
* Configures **JaCoCo** (`jacoco-maven-plugin` or Gradle `jacocoTestReport` / `jacocoTestCoverageVerification`) to enforce **>= 90% line and branch coverage** across both unit tests (`*Test.java`) and functional/integration tests (`*IT.java` running against PostgreSQL, WireMock, and AWS Emulator), plus Vitest (`>= 90%` coverage) on the React microfrontend.



---

### Updated Claude Code Prompt

Copy and paste the complete prompt below into Claude Code:

```markdown
Build a full-stack Auto Loan Queue & Rule Management System consisting of:
1. A Java 21 / Spring Boot 3.x backend service (`queue-orchestrator-service`) using PostgreSQL, AWS SQS (tested locally via **AWS Emulator**), **WireMock**, and **KRules** as the reactive rules engine.
2. A React + TypeScript microfrontend (`queue-admin-mfe`) designed for Module Federation.
3. A Docker Compose local stack + automated 250+ scenario seeder + enforced >= 90% unit and functional test coverage.

---

### 1. Domain & Business Logic Requirements

#### A. Application Lifecycle & Queue Routing Rules
When an `{ "applicationId": "..." }` event arrives on SQS, the backend fetches Application Details and Open Stipulations/Tasks from external APIs (mocked via WireMock) and executes **KRules** rules in priority order:
- **`FUNDED` (Terminal Status):** Marks any active `queue_assignments` row as `COMPLETED`, removes it from active queues, and stops routing.
- **`UNFUNDED`:** Routes to `UNFUNDED_DISPOSITION_QUEUE` (separate from active funding queues).
- **`FRAUD_REVIEW` (or `FRAUD_ALERT` open task):** Routes strictly to `FRAUD_SPECIALIST_QUEUE`. Never eligible for skill-relaxation rebalancing.
- **`IN_REVIEW`:**
  - Open stip `PROOF_OF_INCOME` -> `PROOF_OF_INCOME_QUEUE`
  - Open stip `PROOF_OF_RESIDENCE` -> `PROOF_OF_RESIDENCE_QUEUE`
- **`FUNDING`:**
  - `NO_STIPS` (empty open tasks) -> `FUNDING_CLEAN_QUEUE`
  - Open stip `GAP_STIP` -> `GAP_VERIFICATION_QUEUE`
  - Open stip `INCOME_STIP` -> `PROOF_OF_INCOME_QUEUE`
  - Open stip `ID_VERIFICATION_STIP` -> `ID_VERIFICATION_QUEUE`
  - Open stip `OUTBOUND_CALL_STIP` -> `OUTBOUND_CALL_QUEUE` (restricted strictly to outbound-call-certified agents)
- **`APPROVED`:** Routes to `APPROVED_QUEUE` (with state-specific sub-queues for high-volume states like `TX`, `CA`, `NY`, `FL`).
- **Fallback:** Any unmatched active application routes to `DEFAULT_EXCEPTION_QUEUE`.

#### B. Agent Capabilities, Geographies & Queue Priority
- Agents belong to specific geographies (`US_CENTRAL`, `US_EAST`, `US_WEST`, `LATAM_NEARSHORE`, `APAC_OPS`) and hold explicit skill certifications (`PROOF_OF_INCOME`, `PROOF_OF_RESIDENCE`, `GAP_STIP`, `ID_VERIFICATION`, `OUTBOUND_CALL`, `FRAUD_INVESTIGATION`, `CLEAN_FUNDING`).
- Queues enforce:
  - `priority` (integer rank; when an agent has access to multiple queues, work is pulled from the highest-priority active queue matching their geography and skill certifications).
  - `allowed_agent_geographies` (TEXT[]) & `required_skills` (TEXT[]).
  - `effective_start_at` and `effective_end_at` (TIMESTAMPTZ).
  - `max_depth_threshold` (INT).

#### C. Queue Rebalancing & Skill-Relaxation Rules
Support four rebalance strategies via `POST /api/v1/queues/rebalance` using PostgreSQL `SELECT ... FOR UPDATE SKIP LOCKED` so `IN_PROGRESS` applications locked by agents are never moved:
1. **`SKILL_RELAXATION`:** Triggered manually by a supervisor (or via threshold alert) when specialist queues—specifically `PROOF_OF_RESIDENCE_QUEUE` or `PROOF_OF_INCOME_QUEUE`—spike above `max_depth_threshold`. Moves excess `READY` applications to a configured cross-trained generalist fallback queue (`GENERAL_STIPULATIONS_QUEUE`), sets `is_skill_relaxed = true`, and respects geography restrictions. Guardrail: `FRAUD_SPECIALIST_QUEUE` and `OUTBOUND_CALL_QUEUE` items cannot be relaxed to uncertified pools.
2. **`OVERFLOW_SPILLOVER`:** Transfers excess `READY` items above `max_depth_threshold` to a designated sibling queue.
3. **`LEAST_LOADED`:** Balances `READY` items evenly across a list of compatible active queues.
4. **`MANUAL_TRANSFER`:** Moves `N` `READY` items (with optional US state filter) from Source Queue to Target Queue.

---

### 2. PostgreSQL Schema (Flyway Migrations)
Create normalized tables with indexes and audit columns (`created_at`, `updated_at`, `created_by`):
- `queues`: `id` (UUID), `name`, `queue_type` (`SPECIALIST`, `GENERALIST`, `FRAUD`, `UNFUNDED`, `EXCEPTION`), `priority` (INT), `status` (`ACTIVE`, `INACTIVE`, `EXPIRED`), `effective_start_at`, `effective_end_at`, `max_depth_threshold` (INT), `allowed_agent_geographies` (TEXT[]), `required_skills` (TEXT[]), `is_relaxable` (BOOLEAN).
- `routing_rules`: `id` (UUID), `queue_id` (FK), `name`, `evaluation_order` (INT), `is_active` (BOOLEAN), `krules_definition` (JSONB), `effective_start_at`, `effective_end_at`.
- `agents`: `id` (UUID), `agent_code`, `full_name`, `geography` (VARCHAR), `certified_skills` (TEXT[]), `is_active` (BOOLEAN).
- `applications`: `application_id` (VARCHAR PK), `state` (VARCHAR(2)), `app_status` (VARCHAR), `open_tasks` (TEXT[]), `loan_amount` (NUMERIC), `customer_country` (VARCHAR), `raw_payload` (JSONB), `last_synced_at` (TIMESTAMPTZ).
- `queue_assignments`: `id` (UUID), `application_id` (FK, UNIQUE active), `queue_id` (FK), `assignment_status` (`READY`, `IN_PROGRESS`, `COMPLETED`), `assigned_agent_id` (FK, nullable), `matched_rule_id` (FK, nullable), `is_skill_relaxed` (BOOLEAN), `assigned_at` (TIMESTAMPTZ), `version` (INT).
- `skill_relaxation_policies`: `id` (UUID), `source_queue_id` (FK), `target_fallback_queue_id` (FK), `allowed_geographies` (TEXT[]), `trigger_depth_threshold` (INT), `is_active` (BOOLEAN).
- `rebalance_audit_logs`: `id` (UUID), `source_queue_id`, `target_queue_id`, `strategy`, `moved_count` (INT), `triggered_by`, `notes`, `created_at`.

---

### 3. WireMock Server, AWS Emulator & Automated 250+ Data Seeding

#### A. WireMock Server (`/wiremock`)
- Create a standalone WireMock configuration (`wiremock/wiremock:latest` in `docker-compose.yml` + Java programmatic WireMock stub generator for tests).
- Expose realistic REST endpoints consumed by `queue-orchestrator-service`:
  - `GET /external-api/applications/{applicationId}` (returns `applicationId`, `state`, `appStatus`, `loanAmount`, `customerCountry`, `applicantName`, `dealerState`)
  - `GET /external-api/applications/{applicationId}/tasks` (returns `openTasks` array and `riskFlags`)
- Generate **at least 260 deterministic test applications (`APP-1001` through `APP-1260`)** distributed across US states (`TX`, `CA`, `NY`, `FL`, `IL`, `OH`, `GA`, `PA`, `NC`, `AZ`, `WA`, `VA`) covering all required scenarios:
  - `30` apps: `APPROVED` (various US states)
  - `35` apps: `IN_REVIEW` with `PROOF_OF_INCOME` stip (intentionally sized to trigger a spike alert)
  - `35` apps: `IN_REVIEW` with `PROOF_OF_RESIDENCE` stip (intentionally sized to trigger a spike alert)
  - `30` apps: `FUNDING` with `NO_STIPS`
  - `25` apps: `FUNDING` with `GAP_STIP`
  - `25` apps: `FUNDING` with `INCOME_STIP`
  - `20` apps: `FUNDING` with `ID_VERIFICATION_STIP`
  - `20` apps: `FUNDING` with `OUTBOUND_CALL_STIP`
  - `15` apps: `FRAUD_REVIEW` (fraud queue)
  - `15` apps: `FUNDED` (terminal status—verify terminal state transition on previously queued apps too)
  - `10` apps: `UNFUNDED` (routes to unfunded disposition queue)
- Also seed **25 diverse agents** across geographies (`US_CENTRAL`, `US_EAST`, `US_WEST`, `LATAM_NEARSHORE`, `APAC_OPS`) with realistic subsets of skills (e.g., outbound-only US agents, fraud-only US specialists, offshore POR/POI verifiers).

#### B. Local AWS Emulator & Auto-Seeder
- Configure **AWS Emulator** (`ghcr.io/xsavikx/aws-emulator:latest`, port `9297`, `AWS_ENDPOINT_URL=https://127.0.0.1:9297` or HTTP equivalent configured in Spring Cloud AWS `SqsAsyncClient`) in `docker-compose.yml` alongside PostgreSQL and WireMock.
- Implement an `ApplicationStartupSeeder` (`@Profile({"local", "dev"})` + callable via `POST /api/v1/admin/seed-test-data`):
  - Automatically creates the SQS queue (`auto-loan-events-queue`) in AWS Emulator if absent.
  - Publishes all **260 application IDs** as SQS messages in batches so the live `@SqsListener` + KRules pipeline automatically ingests, calls WireMock, evaluates rules, and populates the queues on startup.

---

### 4. Backend Service (`queue-orchestrator-service`) & KRules Integration
- Integrate **KRules** (`RuleEngine`) with a `DatabaseRuleLoader` that loads active `routing_rules` from PostgreSQL, caches them in memory, and refreshes immediately whenever rules are created, updated, or toggled via the Admin API.
- Expose Admin & Operational REST APIs:
  - `GET/POST/PUT/DELETE /api/v1/queues` (priority updates, geography/skill rules, `effective_start_at`/`effective_end_at`, threshold config)
  - `GET/POST/PUT/DELETE /api/v1/rules` & `POST /api/v1/rules/simulate` (dry-run rule test against any `applicationId` or custom payload)
  - `GET/POST/PUT /api/v1/skill-relaxation-policies`
  - `POST /api/v1/queues/rebalance`
  - `GET /api/v1/queues/metrics` (live `READY`, `IN_PROGRESS`, `COMPLETED` counts, spike warnings, agent eligibility counts by geography/skill)
  - `GET /api/v1/agents/{agentId}/next-work` (pulls the highest-priority `READY` item matching that agent's geography & skills using `FOR UPDATE SKIP LOCKED`).

---

### 5. React Microfrontend (`queue-admin-mfe`)
- Scaffold with Vite + React + TypeScript + `@originjs/vite-plugin-federation` exposing `./QueueAdminApp`.
- Implement four cohesive views:
  1. **Queue Operations & Spike Dashboard:** Live counts across all queues (`PROOF_OF_INCOME`, `PROOF_OF_RESIDENCE`, `FUNDING_CLEAN`, `GAP`, `ID_VERIFICATION`, `OUTBOUND_CALL`, `FRAUD_SPECIALIST`, `UNFUNDED_DISPOSITION`), visual spike badges when depth exceeds threshold, and one-click **"Seed 260 Test Events"** and **"Rebalance"** triggers.
  2. **Queue & Agent Eligibility Manager:** Create/edit queues, set priority rank, configure allowed geographies & required skills, set `effective_start_at`/`effective_end_at`, and inspect which agents qualify for each queue.
  3. **KRules Visual Rule Builder & Simulator:** Build `AND/OR` rule predicates (`state`, `appStatus`, `openTasks`, `loanAmount`, `customerCountry`), inspect generated KRules JSON, and simulate routing against any of the 260 seeded applications.
  4. **Rebalance & Skill-Relaxation Wizard:** Trigger `SKILL_RELAXATION` (for `PROOF_OF_INCOME` / `PROOF_OF_RESIDENCE` spikes), `OVERFLOW_SPILLOVER`, `LEAST_LOADED`, or `MANUAL_TRANSFER` with live before/after depth preview and audit log history.

---

### 6. Testing & >= 90% Coverage Enforcement
- **Backend Unit Tests (`*Test.java`):** Comprehensive JUnit 5 + Mockito tests covering KRules evaluation for all 11 application statuses/stips, terminal `FUNDED` handling, agent geography/skill matching, priority tie-breaking, and all 4 rebalance strategies.
- **Backend Functional / Integration Tests (`*IT.java`):** End-to-end tests using PostgreSQL + WireMock + AWS Emulator verifying:
  - All 260 WireMock application scenarios ingested via SQS and routed to the exact expected queues.
  - Spike detection on `PROOF_OF_INCOME` and `PROOF_OF_RESIDENCE` followed by `SKILL_RELAXATION` rebalance, verifying `IN_PROGRESS` items remain untouched under concurrent agent pulls while `FRAUD` and `OUTBOUND_CALL` items never relax to uncertified pools.
- **Coverage Gates:**
  - Configure **JaCoCo** in Maven/Gradle with separate execution reports and `check` rules enforcing **>= 90% line and branch coverage** across both unit tests (`jacoco:check`) and functional/integration tests (`failsafe` + merged/functional JaCoCo verification).
  - Configure **Vitest** (`@vitest/coverage-v8`) in `queue-admin-mfe` enforcing **>= 90% statement/branch coverage** across React components and API hooks.

### Execution Instructions
1. Create `/docker-compose.yml` (PostgreSQL 16, WireMock with generated 260-app dataset, and AWS Emulator on port `9297`) plus a top-level `Makefile` (`make up`, `make test-unit`, `make test-functional`, `make verify-coverage`).
2. Build `/backend` (`queue-orchestrator-service`) completely with Flyway migrations, KRules engine, WireMock generator, auto-seeder, and full unit + functional test suites passing the 90% JaCoCo gate.
3. Build `/frontend` (`queue-admin-mfe`) with Module Federation, full API integration, and Vitest suite passing the 90% coverage gate.

```