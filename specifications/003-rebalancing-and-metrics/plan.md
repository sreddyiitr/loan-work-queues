# Plan 003: Rebalancing and Metrics

Status: DRAFT, awaiting approval | Spec: 003 (approved) | Constitution: 1.2.0

No new dependencies or versions. Test setup and coverage gates are as in plan 001.

## 1. Code layout
New package `com.loanqueues.orchestrator.rebalance`:

| Class | Responsibility |
|---|---|
| `RebalancePlanner` | Pure calculation: depths and limits in, list of moves out |
| `RebalanceGuard` | FR-9 to FR-13, pure checks on queues and policy |
| `RebalanceService` | Locks, checks, plans, moves, logs |
| `PolicyService` | Relaxation policies |
| `RebalanceRepository`, `PolicyRepository`, `MetricsRepository` | SQL only |
| Controllers | Rebalance, policies, audit log, metrics |

Changed: `AssignmentService` (FR-15), `WorkService` (FR-16), `QueueService` (FR-1), `AgentSeeder` (FR-2).

## 2. Key decisions
1. **Dry run:** runs the real code in a transaction, then rolls it back. The preview therefore cannot drift from the real behaviour. It briefly locks the rows it looks at, so a pull at that moment skips them.
2. **One at a time:** every run first takes a fixed advisory transaction lock, then reads depths.
3. **Stable guardrails:** the queues involved are locked with `FOR SHARE`, so a supervisor cannot change their skills or geographies between the check and the move.
4. **No deadlocks:** assignment rows are only taken with `SKIP LOCKED`, so a rebalance never waits for an agent or an event.
5. **Moved counts** come from the rows actually updated. Locked rows are skipped, so a run may move fewer than planned and reports the true number.
6. **Staying put:** `rebalanced_at` is set on a move and cleared when routing moves the item again. An item stays if `rebalanced_at` is later than `facts_changed_at` and its queue is available. Both use `clock_timestamp()`.
7. **Outbound work in exception queues (FR-14)** is filtered in the query that selects rows, as it depends on each application.
8. **Metrics** come from grouped queries over `queue_assignments` and `agent_queue_eligibility`, with no caching.

## 3. API shapes
- Rebalance request: `strategy`, `sourceQueueId`, `targetQueueId`, `queueIds`, `count`, `state`, `notes`, `dryRun`. Inputs a strategy does not use are rejected with 400.
- Rebalance response: `runId`, `dryRun`, `movedCount`, `moves` (source, target, count), `depths` (queue, before, after).

## 4. Tests
- **AC-4:** agents pull and complete in a loop while rebalances run. Afterwards every application has exactly one assignment, and no item held by an agent has changed queue.
- **AC-5:** every strategy is tried with the fraud and outbound-call queues as source, against each kind of target.
- **AC-9:** a snapshot of all tables is compared around a dry run, as in 001 AC-8.
- **AC-10:** two threads start together. Total moved must equal the excess.
- `RebalancePlanner` and `RebalanceGuard` have exhaustive unit tests.

## 5. Constitution check
Carried over: the `*Repository` exception (plan 001, section 7). The 1.2.0 amendment and the reading of II are recorded in the spec.

## 6. Risks
- A rebalance while ingestion is busy may see depths that change straight afterwards. This is inherent, and running it again is safe.
- Changing the general queue's skills alters eligibility for existing tests. They are updated to match FR-1 and FR-2, not loosened.
