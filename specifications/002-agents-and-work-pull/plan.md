# Plan 002: Agents and Work Pull

Status: DRAFT, awaiting approval | Spec: 002 (approved) | Constitution: 1.1.0

No new dependencies or versions. Test setup and coverage gates are as in plan 001.

## 1. Code layout
Added to `com.loanqueues.orchestrator`:

| Package | Responsibility |
|---|---|
| `agents` | Agent reads, `WorkService` (pull, complete, release), agent endpoints |
| `queues` | Queue management service and endpoints, guardrails, eligible agents |
| `seed` | `AgentSeeder`, run before the application seeder |

Changed: `AssignmentService`, `AssignmentRepository`, `ApplicationRepository`, `RoleCheck`.

## 2. Key decisions
1. **One eligibility definition:** a database view, `agent_queue_eligibility (agent_id, queue_id)`, joins active agents to queues by skills and geography. The pull query and the eligible-agents endpoint both use it. `WorkQueue.accepts` stays for event processing; a test checks that both agree for every seeded agent and queue.
2. **Pull:** one transaction locks the agent row, returns any item already held, otherwise picks one item with `FOR UPDATE SKIP LOCKED`. Order: items this agent last released go last, then `priority`, `assigned_at`, `id`.
3. **Lock order:** ingestion, complete and release take the application's advisory lock, then the assignment row. A pull takes the agent row, then skips locked assignments. No path waits in the opposite order, so they cannot deadlock.
4. **Finished work (FR-15):** `facts_changed_at` and `completed_at` use `clock_timestamp()`, taken while holding the application lock. `now()` is the transaction's start time and could put them in the wrong order. With no active assignment, an event creates one only if `facts_changed_at` is later than the last `completed_at`.
5. **Stale reads (FR-16):** lock the assignment in one statement, then read the agent in a second.
6. **Re-routing on complete and release:** uses the stored application data and the same `RoutingService`. There is no external call, so agents are not blocked by a slow API.
7. **Identity:** `RoleCheck` handles roles. `WorkService` compares `X-User` with the agent's code and returns 403 if they differ.
8. **Queue deletion:** a real delete, allowed only for unreferenced, non-seeded queues. Foreign keys are the final guard.
9. **Seeded queues** are marked by a new `queues.is_system` column, instead of a list of names in code.

## 3. API shapes
- Work item: `assignmentId`, `applicationId`, `queueName`, `state`, `appStatus`, `openTasks`, `loanAmount`, `assignedAt`. It excludes `raw_payload`.
- Queue request: `name`, `queueType`, `priority`, `status`, `effectiveStartAt`, `effectiveEndAt`, `maxDepthThreshold`, `allowedAgentGeographies`, `requiredSkills`, `relaxable`. `PUT` replaces all of them.

## 4. Tests
- **Reproduce first:** the FR-15 and FR-16 tests are written and seen to fail before the fixes.
- **FR-16:** one thread pulls and holds its transaction open. A second processes an event. The test waits until PostgreSQL reports the second as blocked, commits the first, then checks the agent still holds the item. No fixed sleeps.
- **AC-3:** all 25 agents pull and complete until nothing is left, and every pull is checked against the agent's skills and geography.

## 5. Constitution check
One exception carried over from plan 001 section 7 (`*Repository` classes and the unit gate). The reading of VII is recorded in the spec.

## 6. Risks
- `agent_queue_eligibility` is SQL, so only functional tests cover it. The agreement test in decision 1 is the main safeguard.
- An agent can hold an item forever until a supervisor releases it. This is accepted for now.
