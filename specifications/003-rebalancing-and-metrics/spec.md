# Spec 003: Rebalancing and Metrics

Status: APPROVED 2026-12-02 | Constitution: 1.2.0

## 1. Goal
Show supervisors where work is piling up, and let them move waiting work safely between queues.

**In scope:** four rebalance strategies, preview, relaxation policies, audit log, queue metrics with spike warnings.
**Out of scope:** automatic rebalancing, UI (004).

## 2. User stories
- **Supervisor:** I see which queues are over their threshold and how many agents can work each one.
- **Supervisor:** I can preview a move before making it.
- **Supervisor:** when income or residence work spikes, I can hand the excess to generalists.
- **Auditor:** I can see who moved what, when, and why.

## 3. Requirements

### Generalists
- **FR-1** New skill `STIPULATIONS_GENERALIST`. `GENERAL_STIPULATIONS_QUEUE` requires only this skill, and must keep it (409).
  - Today it requires `PROOF_OF_INCOME` and `PROOF_OF_RESIDENCE`. Agents with both can already work both specialist queues, so relaxation would add no capacity.
- **FR-2** These seeded agents also get the skill: `AG-USC-3`, `AG-USE-3`, `AG-USE-5`, `AG-USW-4`, `AG-LAT-4`, `AG-APC-4`. All but `AG-USE-5` lack the income and residence skills, so they are new capacity.

### Rebalancing
- **FR-3** `POST /api/v1/queues/rebalance` takes a `strategy`, its inputs, optional `notes`, and `dryRun`. It returns moved counts and the depth of each affected queue before and after.
- **FR-4** Depth means the number of `READY` items. Only `READY` items move, the newest `assigned_at` first. A moved item keeps its `assigned_at`.
- **FR-5** Rows are selected with `FOR UPDATE SKIP LOCKED`. Rebalances run one at a time, so two cannot both move the same excess.
- **FR-6** Strategies:

| Strategy | Inputs | Moves |
|---|---|---|
| `SKILL_RELAXATION` | source | Excess over the policy's trigger threshold, to the policy's fallback queue. Sets `is_skill_relaxed`. |
| `OVERFLOW_SPILLOVER` | source, target | Excess over the source's `max_depth_threshold` |
| `LEAST_LOADED` | two or more queues | Evens out depths until they differ by at most 1 |
| `MANUAL_TRANSFER` | source, target, count, optional US state | Up to `count` items |

- **FR-7** `SKILL_RELAXATION` and `OVERFLOW_SPILLOVER` never fill the target above its own threshold.
- **FR-8** `dryRun` returns the same result as a real run would at that moment. It changes nothing and is not logged.

### Guardrails (409, nothing moves)
- **FR-9** All strategies: every target is available, and source and target differ.
- **FR-10** All strategies: a target's allowed geographies are all allowed by the source.
- **FR-11** All strategies except `SKILL_RELAXATION`: the target requires every skill the source requires. This keeps fraud and outbound-call work with certified agents.
- **FR-12** `LEAST_LOADED`: all queues have the same type, skills and geographies.
- **FR-13** `SKILL_RELAXATION`: the source is relaxable, has an active policy and requires neither `FRAUD_INVESTIGATION` nor `OUTBOUND_CALL`. The target is a `GENERALIST` queue requiring `STIPULATIONS_GENERALIST`, and allows no geography outside the policy.
- **FR-14** An item with `OUTBOUND_CALL_STIP` in an exception queue is skipped unless the target requires `OUTBOUND_CALL` or is also an exception queue. Otherwise moving it would bypass 002 FR-9.

### Moved work stays where it was put
- **FR-15** A repeated event leaves a rebalanced `READY` item in its queue until the application's data changes, or that queue becomes unavailable. This refines 001 FR-10.
- **FR-16** Releasing a rebalanced item returns it to the queue it was pulled from, under the same two conditions. This refines 002 FR-12.
- **FR-17** Closing on `FUNDED`, and pulling fraud and outbound-call work back from unqualified agents, are unaffected. If a rule change turns a rebalanced item into fraud or outbound-call work, it moves unless its current queue is at least as strict on skills and geographies. (Clarified 2026-12-02, approved by the user.)

### Policies
- **FR-18** `GET/POST/PUT /api/v1/skill-relaxation-policies`: source queue, fallback queue, allowed geographies, trigger threshold, active flag. At most one active policy per source. FR-10 and FR-13 are checked on save and again on use. Inactive policies are not checked on save, so that one that became unsafe can be switched off. (Clarified 2026-12-02, approved by the user.)
- **FR-19** Two policies are seeded, both to `GENERAL_STIPULATIONS_QUEUE` and for all geographies: `PROOF_OF_INCOME_QUEUE` (trigger 40) and `PROOF_OF_RESIDENCE_QUEUE` (trigger 25).

### Audit and metrics
- **FR-20** Every real run is logged with source, target, strategy, moved count, `triggered_by`, notes and time, including runs that move nothing. `LEAST_LOADED` writes one row per source and target pair, sharing a run ID.
- **FR-21** `GET /api/v1/rebalance-audit-logs` returns the latest 100 entries.
- **FR-22** `GET /api/v1/queues/metrics` returns for each queue: `READY`, `IN_PROGRESS` and `COMPLETED` counts, relaxed count, threshold, `spike` (depth above threshold), and eligible agents in total, by geography and by skill.

### Access
- **FR-23** Rebalancing (including preview) and policy changes need `X-Role: SUPERVISOR` and `X-User`. Reads are open. Local only, as before.

## 4. Data
A new migration adds:
- `skill_relaxation_policies` and `rebalance_audit_logs` as in `my_spec.md` section 2, plus audit columns and `run_id`.
- A partial unique index for one active policy per source.
- `queue_assignments.rebalanced_at`.
- The FR-1, FR-2 and FR-19 data. Agents already in a local database are updated too.

## 5. Acceptance criteria
- **AC-1** After seeding, metrics show spikes on exactly the income (60 over 40) and residence (35 over 25) queues.
- **AC-2** Relaxing both moves 20 and 10 items to the general queue, flags them, and clears both spikes.
- **AC-3** An agent without the income skill, but with `STIPULATIONS_GENERALIST`, then receives relaxed income work.
- **AC-4** While agents pull at the same time as a rebalance, no `IN_PROGRESS` item moves, and no item is lost or duplicated.
- **AC-5** No strategy moves fraud or outbound-call work to a queue that does not require that skill, tried with every strategy.
- **AC-6** Each remaining guardrail in FR-9 to FR-14 is enforced.
- **AC-7** Spillover stops at the target's threshold. Manual transfer respects count and state. Least-loaded evens out the approved queues.
- **AC-8** Re-seeding and releasing leave rebalanced items in place; a data change re-routes them.
- **AC-9** A dry run matches the real run that follows it and changes no table.
- **AC-10** Two simultaneous relaxations of one queue move the excess only once.
- **AC-11** Real runs, including empty ones, appear in the audit log with the right user.
- **AC-12** All 001 and 002 criteria still pass, except that eligibility expectations follow FR-1 and FR-2. Both coverage gates pass.

## 6. Constitution check
- II: FR-10 to FR-14, FR-17. IV: FR-4, FR-5. V: FR-20. VI: AC-12.
- **Amendment 1.2.0, approved by the user on 2026-12-02:** adds skill `STIPULATIONS_GENERALIST`.
- **Reading of II, approved by the user on 2026-12-02:** "work matching their certified skills" means the skills required by the queue the work is in. Relaxed income and residence work may therefore go to generalists without those two skills. Fraud and outbound-call work never can.

## 7. Open for the plan
Response shapes and how the dry run shares code with the real run.
