# Auto Loan Queue & Rule Management System

Routes auto loan applications to the right work queue, gives agents only work they are qualified for, and lets supervisors manage queues, rules and rebalancing.

![One-minute captioned tour: dashboard, queues, rules, rebalancing and agent work](docs/demo.webp)

> **Local use only.** There is no login: access is decided by the `X-Role` and `X-User` headers, which anyone can set. All data is synthetic.

## What it does, in plain English
When someone applies for a car loan, people often have to do something before the money is paid out: check proof of income, confirm an address, call the customer, or look into possible fraud. This application decides **which pile each application goes into, who may work on it, and what to do when a pile gets too big.**

### Sorting applications into queues
A queue is a pile of similar work. When an application is new or has changed, the system fetches its latest details and goes through a list of rules from top to bottom. The first rule that fits decides the queue. For example:

| If the application is... | it goes to... |
|---|---|
| under fraud review, or has a fraud alert | the fraud queue, checked before any other queue |
| in review and missing proof of income | the proof of income queue |
| being funded, with a customer call still to make | the outbound call queue |
| being funded, with nothing left to do | the clean funding queue |
| already funded | no queue: the work is finished |
| not covered by any rule | the exception queue, so that nothing gets lost |

### Giving work to the right people
Each agent has a location and a set of skills, and each queue says which ones it needs. An agent asks for work and gets **one item at a time**: from the most important queue they qualify for, the item that has waited longest. Two agents never get the same item. An agent either completes the item or hands it back.

### Handling a pile that gets too big
Each queue has a limit. When more items are waiting than that, the dashboard marks it as a **spike**. A supervisor can then move waiting work in four ways:

- **Skill relaxation:** hand extra income or residence work to cross-trained generalists.
- **Overflow spillover:** move what is over the limit to another suitable queue.
- **Least loaded:** even out queues of the same kind.
- **Manual transfer:** move a chosen number of items.

In the web app, supervisors see a preview before anything moves. Every real move is recorded with who did it and when.

### What it will not do
- Move an item to another queue as part of rebalancing while an agent is working on it.
- Give work from the fraud or outbound call queue to someone without that skill, even when queues are overflowing.
- Let a supervisor change or delete the built-in rules for funded, fraud and outbound-call applications.

One thing to watch: a supervisor can add a new rule *ahead of* the outbound-call rule, and it may send those applications to a different queue. Nothing can be placed ahead of the funded and fraud rules.

### What supervisors can do in the web app
- **Dashboard:** see how full each queue is, and which ones are spiking.
- **Queues:** create and change queues, and see which agents qualify.
- **Rules:** build sorting rules without writing code, and try them on an application before saving.
- **Rebalance:** preview and move work, manage the relaxation policies, and read the history.

Agents have no screen yet: they ask for and finish work through the API.

## What you need
- Docker with Compose
- Java 21 and Maven 3.9
- Node 24.4 or later 24.x
- Free ports: 5433 (PostgreSQL), 8089 (WireMock), 4566 (Floci, local SQS), 8080 (backend), 5173 (UI), and 5174 for the test host

## Run it
```sh
make up          # PostgreSQL, WireMock and Floci
make install-ui  # once, and after dependency changes
make run         # backend on http://localhost:8080, keeps running
make run-ui      # in a second terminal: UI on http://localhost:5173
```

Open http://localhost:5173 and enter a name to make changes; without one the UI is read-only. The backend creates 25 test agents and sends 260 test applications through SQS every time it starts. "Seed 260 Test Events" on the dashboard sends the applications again, which is safe to repeat.

On a new database, 245 of the 260 applications end up in queues; the other 15 are `FUNDED`, which is terminal. The income (60 over 40) and residence (35 over 25) queues spike on purpose.

Stop with Ctrl+C and `make down`, which keeps the data. To erase the local database and start fresh, run `docker compose down -v`.

## Test it
| Command | What it runs | Needs |
|---|---|---|
| `make test-unit` | Backend unit tests | |
| `make test-functional` | Backend functional tests, in their own database | `make up` |
| `make test-ui` | UI type check, tests and coverage gate | `make install-ui` |
| `make verify-coverage` | Everything, with all 90% coverage gates | `make up`, `make install-ui` |
| `make run-test-host` | The built UI inside a minimal host, on http://localhost:5174 | `make install-ui`, `make run` for data, port 5173 free |

`make verify-coverage` rebuilds the backend, so stop `make run` first. Some `ERROR` log lines are expected: those tests cause failures on purpose.

`make generate-data` rewrites the WireMock test data (needs `make up`).

## How it is built
Events with an application ID arrive on SQS. The backend fetches the application from the external API (WireMock locally), evaluates the rules stored in PostgreSQL, and saves the result there. The web app uses the backend's REST API.

| Folder | Content |
|---|---|
| `backend` | `queue-orchestrator-service`: Java 21, Spring Boot, Flyway |
| `frontend` | `queue-admin-mfe`: React, TypeScript, Vite; exposes `./QueueAdminApp` through Module Federation |
| `wiremock` | Generated external API responses |
| `specifications` | Constitution, and the spec, plan and tasks of each feature |

## API
All paths start with `/api/v1`. Reads are open. Changes by supervisors, simulation and rebalance previews need `X-Role: SUPERVISOR`; changes and rebalancing also need `X-User`. Agent calls need `X-Role: AGENT` and the agent's own code as `X-User`.

| Path | Purpose |
|---|---|
| `/queues`, `/queues/{id}/eligible-agents` | Manage queues, see who qualifies |
| `/queues/metrics` | Depths, spikes and eligible agents |
| `/queues/rebalance`, `/rebalance-audit-logs` | Move work (`dryRun` previews), see history |
| `/skill-relaxation-policies` | Manage relaxation policies |
| `/rules`, `/rules/simulate` | Manage and try out rules |
| `/agents`, `/agents/{id}/next-work` | List agents, pull work |
| `/agents/{id}/work/{assignmentId}/complete` or `/release` | Finish or hand back work |
| `/admin/seed-test-data` | Send the 260 test events (`local` and `dev` only) |

## Changing it
Code follows an approved spec: constitution, spec, plan, tasks, then code. Start with [the constitution](specifications/constitution.md); it takes precedence over `my_spec.md`, the original brief.

## Contributors

- [Sunil Kothireddy](https://github.com/sreddyiitr)
