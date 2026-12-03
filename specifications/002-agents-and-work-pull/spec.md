# Spec 002: Agents and Work Pull

Status: APPROVED 2026-12-02 | Constitution: 1.1.0

## 1. Goal
Give each agent the most important work they are qualified for, one item at a time, and let supervisors manage queues.

**In scope:** seeded agents, pulling, completing and releasing work, queue management, eligibility lookup.
**Out of scope:** rebalancing and metrics (003), UI (004), creating or editing agents through the API, automatic release of abandoned work.

## 2. User stories
- **Agent:** I ask for work and get the highest-priority item I am qualified for.
- **Agent:** I can complete my item, or release it if I cannot finish.
- **Supervisor:** I can release an item an agent has abandoned.
- **Supervisor:** I can change a queue's priority, skills, locations, dates and threshold, and see which agents qualify.

## 3. Requirements

### Agents
- **FR-1** 25 deterministic, synthetic agents, 5 per geography, are created at startup in `local` and `dev`. Every queue has at least two eligible agents. They include US outbound-only agents, US fraud-only agents, and offshore income and residence verifiers.
- **FR-2** `GET /api/v1/agents` and `GET /api/v1/agents/{agentId}`.
- **FR-3** The approved, unfunded and exception queues require the skill `GENERAL_OPS`.

### Pulling work
- **FR-4** `POST /api/v1/agents/{agentId}/next-work` assigns one `READY` item and returns it, or returns 204 if there is none. (`my_spec.md` says `GET`, but the call changes state.)
- **FR-5** An agent is eligible for a queue if it is active and within its dates, the agent's geography is allowed, and the agent holds all required skills.
- **FR-6** Among eligible queues, take the lowest `priority` number first, then the oldest `assigned_at`.
- **FR-7** An agent holds at most one `IN_PROGRESS` item, enforced by the database. Asking again returns the item they hold.
- **FR-8** Pulls use `FOR UPDATE SKIP LOCKED`. Two agents never get the same item.
- **FR-9** An item in `DEFAULT_EXCEPTION_QUEUE` with open task `OUTBOUND_CALL_STIP` also requires `OUTBOUND_CALL`. This covers outbound-call work that reaches an exception queue for any reason.
- **FR-10** An inactive agent gets 409, an unknown agent 404.

### Finishing work
- **FR-11** `POST /api/v1/agents/{agentId}/work/{assignmentId}/complete` sets the item to `COMPLETED` and keeps the agent on it for history. If the application's data changed while the agent held the item and now routes to a different queue, a new `READY` assignment is created there.
- **FR-12** `POST /api/v1/agents/{agentId}/work/{assignmentId}/release` re-routes the item from its stored data and returns it to `READY`. It keeps its waiting time if the queue is unchanged.
- **FR-13** A released item is offered to the agent who held it only when they have no other eligible work.
- **FR-14** Completing or releasing an item the agent does not hold returns 409.

### Changes to feature 001
- **FR-15** After work is completed, an event with unchanged application data does not create a new assignment. Today it would, so re-seeding would bring back finished work. A new assignment is created only if the application's data changed after the completion. This refines 001 FR-3 and FR-12.
- **FR-16** Event processing locks the assignment before it reads the agent. Today both happen in one query, so an event that waits on a concurrent pull may see the item as in progress but with no agent skills, and wrongly take it from a qualified agent.
- **FR-25** The outbound-call rule is locked: changing, disabling or deleting it returns 409. A supervisor can still place another rule before it, which can send such an application to another queue first (001 FR-7).

### Queue management
- **FR-17** `GET/POST/PUT/DELETE /api/v1/queues`. Validates type, positive priority and threshold, known skills and geographies, at least one geography, unique name, and date order.
- **FR-18** Clients set `ACTIVE` or `INACTIVE`. A queue past its end date is reported as `EXPIRED`.
- **FR-19** Guardrails, each returning 409:
  - `FRAUD_SPECIALIST_QUEUE` must keep `FRAUD_INVESTIGATION`, and `OUTBOUND_CALL_QUEUE` must keep `OUTBOUND_CALL`.
  - A queue requiring either skill cannot be relaxable.
  - `DEFAULT_EXCEPTION_QUEUE` cannot be deactivated or given dates.
  - The seeded queues cannot be renamed, deleted or given another type.
- **FR-20** A queue referenced by any rule or assignment cannot be deleted (409). Deactivate it instead.
- **FR-21** `GET /api/v1/queues/{queueId}/eligible-agents` lists active agents who meet its skills and geographies.
- **FR-22** Queue changes apply to the next pull and the next event.

### Access
- **FR-23** Agent endpoints that change state need `X-Role: AGENT` and an `X-User` equal to that agent's code. Release also accepts `X-Role: SUPERVISOR`. Queue changes need `SUPERVISOR`. Reads are open. This remains local-only and is not real security (001 FR-20).
- **FR-24** `updated_by` on queues and assignments records who made each change; event processing records `system`.

## 4. Data
A new migration adds:
- `GENERAL_OPS` to the queues in FR-3.
- `queue_assignments`: `started_at`, `completed_at`, `last_released_by` (agent), `updated_by`.
- `queues.updated_by`.
- `routing_rules.is_locked`, set for the protected rules and the outbound-call rule.
- `applications.facts_changed_at`, set when routing data changes, not on every sync.
- Partial unique index on `queue_assignments(assigned_agent_id)` where status is `IN_PROGRESS`.

## 5. Acceptance criteria
- **AC-1** After seeding there are 25 agents, 5 per geography, and every queue has at least two eligible agents.
- **AC-2** A multi-skilled agent receives work by queue priority, then age.
- **AC-3** No agent receives work outside their skills or geography, checked by draining all 245 seeded items with all 25 agents.
- **AC-4** 25 agents pulling at the same time each get a different item. One agent pulling several times at once gets a single item.
- **AC-5** Work completed by an agent does not return when seeding runs again, but does when the application's data changes.
- **AC-6** An item whose data changed while in progress goes to its new queue on completion or release.
- **AC-7** A released item goes to another eligible agent, or back to the same agent only if they have nothing else.
- **AC-8** A supervisor can release another person's item; another agent cannot.
- **AC-9** An outbound-call item in the exception queue is not given to an agent without `OUTBOUND_CALL`.
- **AC-10** An event that waits on a concurrent pull leaves the item with a qualified agent.
- **AC-11** Each FR-19 and FR-20 guardrail is rejected, and a priority change affects the next pull.
- **AC-12** All 001 acceptance criteria still pass, and both coverage gates pass.
- **AC-13** The outbound-call rule cannot be edited, disabled or deleted.

## 6. Constitution check
- II: FR-5, FR-9, FR-16, FR-19, FR-25. III: FR-11, FR-12. IV: FR-7, FR-8, FR-16. V: FR-24. VI: AC-12.
- **VII, reading approved by the user on 2026-12-02:** "Seeding MUST go through the real SQS pipeline" is read as applying to applications. Agents have no event, so they are written directly to the database.

## 7. Open for the plan
Request and response shapes, where the shared eligibility SQL lives, and how to test FR-16 reliably.
