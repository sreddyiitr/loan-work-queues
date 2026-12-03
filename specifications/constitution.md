# Constitution: Auto Loan Queue & Rule Management System

Version 1.2.0 | Ratified 2026-12-02 | 1.1.0: added skill `GENERAL_OPS` | 1.2.0: added skill `STIPULATIONS_GENERALIST` | Source: `my_spec.md`

Every spec, plan, task and code change must comply. MUST is non-negotiable. Where this file and `my_spec.md` conflict, this file wins.

## 1. Purpose
Route auto loan applications to the right work queue, give agents only work they are qualified for, and let supervisors manage queues, rules and rebalancing.

## 2. Principles

### I. Spec first
- Code MUST trace to an approved spec. Order: constitution -> spec -> plan -> tasks -> code.
- Ambiguities MUST be resolved in the spec, not guessed in code.

### II. Certification and geography are never bypassed
- Agents MUST only receive work matching their geography and certified skills.
- Fraud and outbound-call items MUST NOT reach uncertified agents through any path, including all four rebalance strategies.
- `FRAUD_SPECIALIST_QUEUE` items are never eligible for skill relaxation.

### III. Routing is deterministic and data-driven
- Routing rules MUST live in PostgreSQL and be evaluated in explicit priority order. The same input and rules give the same queue.
- Rule changes through the Admin API MUST take effect immediately, without a redeploy.
- Every rule MUST be testable by dry run (simulation) with no side effects.
- `FUNDED` is terminal: complete any active assignment and stop routing.
- Unmatched active applications MUST go to `DEFAULT_EXCEPTION_QUEUE`, never be dropped.

### IV. Work in progress is protected
- An application MUST have at most one active assignment, enforced by the database.
- Rebalancing moves only `READY` items. `IN_PROGRESS` items MUST NOT be moved by it.
- Work pulls and rebalancing MUST use `SELECT ... FOR UPDATE SKIP LOCKED`.

### V. Changes are auditable
- Tables MUST carry `created_at`, `updated_at` and `created_by`.
- Every rebalance MUST record source, target, strategy, count and who triggered it.
- Skill-relaxed assignments MUST be flagged.

### VI. Tests gate completion
- Backend: >= 90% line and branch coverage, enforced by JaCoCo separately for unit (`*Test`) and functional (`*IT`) tests.
- Frontend: >= 90% statement and branch coverage, enforced by Vitest.
- Functional tests MUST run against PostgreSQL, WireMock and Floci.
- Gates MUST NOT be met by lowering thresholds or excluding business logic.

### VII. Local and reproducible
- The full stack MUST run locally with Docker Compose and `make`, with no real AWS account or external API.
- Test data MUST be deterministic and synthetic: at least 260 applications and 25 agents. No real customer data.
- Seeding MUST go through the real SQS pipeline, and be limited to `local` and `dev` profiles.

### VIII. Simplicity
- Prefer the smallest design that satisfies the spec. New dependencies need a reason in the plan.

## 3. Technology constraints

| Area | Choice |
|---|---|
| Backend | Java 21, Spring Boot (`queue-orchestrator-service`, in `/backend`) |
| Rules engine | Small in-house Java engine evaluating AND/OR JSON predicates; replaces KRules |
| Database | PostgreSQL 16; schema changes only through Flyway |
| Messaging | AWS SQS; Floci for local and test (replaces AWS Emulator) |
| External APIs | WireMock in local and test |
| Frontend | React, TypeScript, Vite, Module Federation (`queue-admin-mfe`, in `/frontend`) |
| API | REST under `/api/v1` |

Exact versions and image tags are pinned in the plan.

## 4. Canonical vocabulary
- **Statuses:** `APPROVED`, `IN_REVIEW`, `FUNDING`, `FRAUD_REVIEW`, `FUNDED`, `UNFUNDED`
- **Assignment states:** `READY`, `IN_PROGRESS`, `COMPLETED`
- **Queues:** `PROOF_OF_INCOME_QUEUE`, `PROOF_OF_RESIDENCE_QUEUE`, `FUNDING_CLEAN_QUEUE`, `GAP_VERIFICATION_QUEUE`, `ID_VERIFICATION_QUEUE`, `OUTBOUND_CALL_QUEUE`, `FRAUD_SPECIALIST_QUEUE`, `UNFUNDED_DISPOSITION_QUEUE`, `APPROVED_QUEUE` (plus state sub-queues), `GENERAL_STIPULATIONS_QUEUE`, `DEFAULT_EXCEPTION_QUEUE`
- **Skills:** `PROOF_OF_INCOME`, `PROOF_OF_RESIDENCE`, `GAP_STIP`, `ID_VERIFICATION`, `OUTBOUND_CALL`, `FRAUD_INVESTIGATION`, `CLEAN_FUNDING`, `GENERAL_OPS`, `STIPULATIONS_GENERALIST`
- **Geographies:** `US_CENTRAL`, `US_EAST`, `US_WEST`, `LATAM_NEARSHORE`, `APAC_OPS`
- **Rebalance strategies:** `SKILL_RELAXATION`, `OVERFLOW_SPILLOVER`, `LEAST_LOADED`, `MANUAL_TRANSFER`

Other names in the preamble of `my_spec.md` are superseded.

## 5. Working agreement
- Work in small, reviewable increments, one feature spec at a time.
- Keep token use low: read only what is needed and keep output short.
- The assistant asks the user to run long or noisy commands (builds, installs, full test suites) in shell mode (`! <command>`), with output trimmed.

## 6. Governance
- Amendments need user approval and a version bump: major for changed or removed principles, minor for additions, patch for wording.
- Each plan MUST include a constitution check. Exceptions MUST be written down and approved.
