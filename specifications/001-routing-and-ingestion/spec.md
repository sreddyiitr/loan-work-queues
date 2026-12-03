# Spec 001: Routing and Ingestion

Status: APPROVED 2026-12-02 (FR-11 and AC-4 amended the same day: geography check added; FR-19 amended: `updated_by` added) | Constitution: 1.0.0

## 1. Goal
When an application ID arrives on SQS, fetch the application's current data and place it in exactly one correct queue, or close it if funded.

**In scope:** SQS ingestion, external API calls, rules engine, rules API and simulation, assignments, test data and seeder.
**Out of scope:** queue management, agent API and work pull (002), rebalancing and metrics (003), UI (004).

## 2. User stories
- **Operations:** every incoming application lands in the right queue without manual sorting.
- **Supervisor:** I can change a routing rule and it applies to the next event.
- **Supervisor:** I can test a rule against an application without moving any work.
- **Developer:** I can fill a local system with 260 known applications in one step.

## 3. Requirements

### Ingestion
- **FR-1** Consume `{ "applicationId": "..." }` from `auto-loan-events-queue`.
- **FR-2** For each event, call `GET /external-api/applications/{id}` and `GET /external-api/applications/{id}/tasks`, then upsert `applications`. Always route on this fetched data.
- **FR-3** Processing is idempotent: a duplicate event with unchanged data changes no assignment.
- **FR-4** Concurrent events for one application are serialized by a database lock.
- **FR-5** A failed event is retried. After 3 receives it moves to `auto-loan-events-dlq`. This covers malformed messages, unknown applications and external API failures. A failure never leaves a partial assignment.

### Default routing
- **FR-6** Evaluate rules by ascending `evaluation_order`. First match wins.

| Order | Condition | Result |
|---|---|---|
| 10 | `FUNDED` | Complete active assignment; no queue |
| 20 | `FRAUD_REVIEW`, or open task `FRAUD_ALERT` | `FRAUD_SPECIALIST_QUEUE` |
| 30 | `UNFUNDED` | `UNFUNDED_DISPOSITION_QUEUE` |
| 40 | `IN_REVIEW` + `PROOF_OF_INCOME` | `PROOF_OF_INCOME_QUEUE` |
| 50 | `IN_REVIEW` + `PROOF_OF_RESIDENCE` | `PROOF_OF_RESIDENCE_QUEUE` |
| 60 | `FUNDING` + `GAP_STIP` | `GAP_VERIFICATION_QUEUE` |
| 70 | `FUNDING` + `INCOME_STIP` | `PROOF_OF_INCOME_QUEUE` |
| 80 | `FUNDING` + `ID_VERIFICATION_STIP` | `ID_VERIFICATION_QUEUE` |
| 90 | `FUNDING` + `OUTBOUND_CALL_STIP` | `OUTBOUND_CALL_QUEUE` |
| 100 | `FUNDING` + no open tasks | `FUNDING_CLEAN_QUEUE` |
| 110-140 | `APPROVED` + state `TX`, `CA`, `NY`, `FL` | `APPROVED_TX_QUEUE`, `APPROVED_CA_QUEUE`, `APPROVED_NY_QUEUE`, `APPROVED_FL_QUEUE` |
| 150 | `APPROVED` | `APPROVED_QUEUE` |
| last | No match | `DEFAULT_EXCEPTION_QUEUE` |

- **FR-7** With several open stips, an application is worked one stip at a time. When a stip clears, the next event re-routes it. A queue's agents work only that queue's stip.
- **FR-8** `riskFlags` is stored in `raw_payload` but does not affect routing.

### Assignments
- **FR-9** New assignments are `READY` and record the matched rule (null for fallback).
- **FR-10** If a `READY` application now matches another queue, move it. If it matches the same queue, keep its original `assigned_at`.
- **FR-11** An `IN_PROGRESS` application stays with its agent when its data changes, except:
  - `FUNDED`: complete the assignment.
  - New target is the fraud or outbound-call queue and the agent lacks `FRAUD_INVESTIGATION` or `OUTBOUND_CALL` respectively, or is outside the queue's allowed geographies: return it to `READY` in the new queue with no agent.
- **FR-12** An application reopened after `FUNDED` gets a new assignment. The completed one is kept as history.

### Rules
- **FR-13** Rules are JSON predicates with nested `AND`/`OR` over `state`, `appStatus`, `openTasks`, `loanAmount` and `customerCountry`. Operators: `EQ`, `NEQ`, `IN`, `GT`, `GTE`, `LT`, `LTE`, `CONTAINS`, `IS_EMPTY`.
- **FR-14** `GET/POST/PUT/DELETE /api/v1/rules`. Invalid fields, operators, value types, or duplicate active `evaluation_order` values return 400.
- **FR-15** Active rules are cached in memory and refreshed once a change commits. Effective dates are checked at evaluation time.
- **FR-16** The `FUNDED` and fraud steps (10, 20) are protected: they cannot be edited, disabled, deleted or preceded by another rule. The outbound-call rule (90) is locked: it cannot be edited, disabled or deleted, but other rules may precede it (added with 002).
- **FR-17** If the matched queue is inactive or outside its effective dates, use `DEFAULT_EXCEPTION_QUEUE`. Fraud and outbound-call applications instead wait in their own queue.
- **FR-18** `POST /api/v1/rules/simulate` accepts an `applicationId` or a custom payload, plus an optional unsaved rule. It returns the matched rule, target queue and evaluation trace, and writes nothing.

### Access
- **FR-19** Rule changes, simulation and seeding require header `X-Role: SUPERVISOR`; otherwise 403. `X-User` is required for rule changes. It fills `created_by` on creation and `updated_by` on every change, including deletion. Event processing uses `system`.
- **FR-20** Header roles are not real security. The service must refuse to start outside the `local`, `dev` and `test` profiles until real authentication is specified.

### Test data
- **FR-21** WireMock serves `APP-1001` to `APP-1260` using the scenario counts and states in `my_spec.md` section 3A. The same seed always gives the same data.
- **FR-22** Extra applications from `APP-2001` cover fallback, multiple stips and `FRAUD_ALERT` on a non-fraud status. They are used by tests and not published by the seeder.
- **FR-23** The seeder creates the SQS queues if absent and publishes the 260 IDs in batches at startup and through `POST /api/v1/admin/seed-test-data`. It exists only in `local` and `dev`.

## 4. Data
Flyway creates `queues`, `routing_rules`, `agents`, `applications` and `queue_assignments` with the columns in `my_spec.md` section 2, plus:
- Partial unique index on `queue_assignments(application_id)` where status is not `COMPLETED`.
- `routing_rules.updated_by`.
- `routing_rules.is_protected`, and `queue_id` nullable for the `FUNDED` rule only.
- `queue_type` gains `STANDARD`, for approved and clean-funding queues.
- `created_at`, `updated_at` and `created_by` on every table.

The `agents` table is needed by FR-11. Its 25 seeded agents come in 002.

## 5. Acceptance criteria
- **AC-1** After seeding an empty system there are 245 active assignments and 15 `FUNDED` applications with none:

| Queue | Count |
|---|---|
| `PROOF_OF_INCOME_QUEUE` | 60 |
| `PROOF_OF_RESIDENCE_QUEUE` | 35 |
| `FUNDING_CLEAN_QUEUE` | 30 |
| `APPROVED_QUEUE` and state sub-queues, combined | 30 |
| `GAP_VERIFICATION_QUEUE` | 25 |
| `ID_VERIFICATION_QUEUE` | 20 |
| `OUTBOUND_CALL_QUEUE` | 20 |
| `FRAUD_SPECIALIST_QUEUE` | 15 |
| `UNFUNDED_DISPOSITION_QUEUE` | 10 |

- **AC-2** Seeding twice gives the same counts and unchanged `assigned_at` values.
- **AC-3** A queued application that becomes `FUNDED` has its assignment completed, whether `READY` or `IN_PROGRESS`.
- **AC-4** An `IN_PROGRESS` application that becomes `FRAUD_REVIEW` leaves an agent who lacks the skill or is outside the allowed geographies, and stays with an agent who meets both.
- **AC-5** Two concurrent events for one application leave one active assignment.
- **AC-6** An unknown application ID reaches the dead-letter queue and creates no assignment.
- **AC-7** A rule change applies to the next event without a restart.
- **AC-8** Simulation leaves all tables unchanged.
- **AC-9** Attempts to change or precede a protected rule are rejected.
- **AC-10** Each FR-22 case reaches its expected queue.
- **AC-11** Backend unit and functional coverage each meet the 90% gates.

## 6. Constitution check
No exceptions. II: FR-11, FR-16, FR-17. III: FR-6, FR-13 to FR-18. IV: FR-4, FR-11, partial unique index. V: FR-9, FR-19. VI: AC-11. VII: FR-21 to FR-23.

## 7. Open for the plan
Versions and image tags, Floci port and SQS behaviour (including redrive to the dead-letter queue), retry timing.
