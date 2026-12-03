# Spec 004: Admin UI

Status: APPROVED 2026-12-02 | Constitution: 1.2.0

## 1. Goal
Give supervisors one web app to watch queues, manage queues and rules, and rebalance work.

**In scope:** `queue-admin-mfe` in `/frontend`, with four views, loadable as a microfrontend or on its own.
**Out of scope:** a screen for agents to pull work, real login, editing agents, a production host application, browser end-to-end tests.

## 2. User stories
- **Supervisor:** I see at a glance which queues are spiking, and can act from there.
- **Supervisor:** I can create and edit queues, and see which agents qualify for each.
- **Supervisor:** I can build a rule without writing JSON, and test it before saving.
- **Supervisor:** I can preview a rebalance, confirm it, and see it in the history.

## 3. Requirements

### App
- **FR-1** Module Federation exposes `./QueueAdminApp`. The same component also runs standalone for local use.
- **FR-2** Four views, each with its own URL: Dashboard, Queues, Rules, Rebalance.
- **FR-3** The user enters a name, sent as `X-User` with `X-Role: SUPERVISOR`. It is remembered in the browser. Without a name the app is read-only. This is local-only and not real security (001 FR-20).
- **FR-4** Server errors show the server's own message next to the action that failed, and entered data is kept. Loading and empty states are shown.
- **FR-5** The UI never decides whether a change is safe: guardrails stay in the backend. It may hide or disable what the backend would refuse.
- **FR-6** Every control works by keyboard and has a label. Spikes are shown by text as well as colour.

### Dashboard
- **FR-7** Shows every queue in priority order: `READY`, `IN_PROGRESS`, `COMPLETED`, relaxed count, threshold, eligible agents, and a spike badge. Refreshes every 5 seconds while the page is visible.
- **FR-8** "Seed 260 Test Events" calls the seed endpoint and reports how many events were published. The counts then update by refreshing.
- **FR-9** "Rebalance" on a queue opens the Rebalance view with that queue as source. It does not move anything by itself.

### Queues
- **FR-10** List, create, edit and delete queues with all fields of 002 FR-17. Dates are entered in local time and sent as UTC.
- **FR-11** Shows the eligible agents of a saved queue, with geography and skills.

### Rules
- **FR-12** List rules in evaluation order; create, edit, switch on or off, and delete. Protected and locked rules are marked, and what the backend refuses is disabled.
- **FR-13** The builder supports nested AND/OR groups and offers only the operators each field supports. The generated JSON is shown read-only.
- **FR-14** An existing rule opened and saved without changes sends the same definition.
- **FR-15** The simulator takes an application ID, optionally with the unsaved rule, and shows facts, matched rule, target queue and trace.

### Rebalance
- **FR-16** The user picks a strategy and sees only its inputs (003 FR-6).
- **FR-17** A preview (`dryRun`) is required before running. Changing any input discards it. It shows moves and depth before and after.
- **FR-18** The result shows what really moved, which may differ from the preview.
- **FR-19** Shows the latest audit log entries, refreshed after each run.
- **FR-20** List, create, edit and switch on or off relaxation policies.

### Backend and build
- **FR-21** No new endpoints. In development, the Vite server forwards `/api` to the backend, so no CORS setting is needed.
- **FR-22** New `make` targets install, run and test the frontend. `make verify-coverage` also runs the Vitest gate.

## 4. Acceptance criteria
- **AC-1** `./QueueAdminApp` is built as a remote, and a minimal test host loads it. The app also runs standalone.
- **AC-2** With seeded data the dashboard marks exactly the income and residence queues as spikes.
- **AC-3** Without a name, no control that changes data can be used. With one, both headers are sent.
- **AC-4** Queues can be created, edited and deleted. A 409 shows the server's message and keeps the form.
- **AC-5** All default rules survive opening and saving unchanged. A nested AND/OR rule can be built and simulated before saving.
- **AC-6** Each strategy sends exactly its own inputs, and cannot run without a current preview.
- **AC-7** The audit log shows a run straight after it finishes. Policies can be changed and switched off.
- **AC-8** Vitest passes at 90% statements and branches. Both backend gates still pass.
- **AC-9** All four views are checked by hand against the real local stack, including seeding and one relaxation.

## 5. Constitution check
- II: FR-5. III: FR-12 to FR-15. V: FR-3, FR-19. VI: AC-8. VII: FR-8, FR-22. VIII: FR-21.
- VI requires functional tests against the real stack for the backend. UI tests use a mocked API; AC-9 covers the real one by hand.

## 6. Decisions, approved by the user on 2026-12-02
1. **Federation plugin:** the plan checks `@originjs/vite-plugin-federation` against the current Vite version and its maintenance, and proposes `@module-federation/vite` if it falls short.
2. **Agent screen:** left out.
3. **Browser tests:** no automated ones. AC-9 is done by hand.

## 7. Open for the plan
Exact versions, component and API client structure, and styling.
