# Tasks 004: Admin UI

Status: APPROVED 2026-12-02. Do in order. A task is done when its tests pass.

- [x] **T01 Skeleton:** pinned packages, Vite, federation, test host, Vitest gate, `make` targets. Done: an empty `QueueAdminApp` runs standalone and in the test host, and the gate runs. (FR-1, FR-21, FR-22, AC-1)
- [x] **T02 App shell:** API client, `useLoad`, navigation, user name, error display. Done: AC-3 passes for the shell. (FR-2 to FR-6)
- [x] **T03 Dashboard:** Done: AC-2 passes with seeded-like data, and polling and seeding are tested. (FR-7 to FR-9)
- [x] **T04 Queues:** Done: AC-4 passes. (FR-10, FR-11)
- [x] **T05 Rule model and builder:** Done: the default rules survive a round trip. (FR-13, FR-14)
- [x] **T06 Rules view and simulator:** Done: AC-5 passes. (FR-12, FR-15)
- [x] **T07 Rebalance and audit log:** Done: AC-6 passes. (FR-16 to FR-19)
- [x] **T08 Policies:** Done: AC-7 passes. (FR-20)
- [x] **T09 Gates and manual check:** Done: `make verify-coverage` passes, and AC-1, AC-3 and AC-9 are checked by hand on the real stack and recorded here. (AC-8, AC-9)

## T09 results, 2026-12-03
- **AC-8:** `make verify-coverage` passed, run by the user. UI: 35 tests, 100% statements and branches.
- **AC-1, AC-3, AC-9:** passed on the real local stack. At the user's request the assistant checked them instead of the user, with a throwaway script driving headless Chrome, plus a look at screenshots. The script is not part of the project.
- **Real stack:** seeding, the two spikes, queue create/edit/delete, a refused change (409), saving "Funding: GAP" unchanged, simulating a nested unsaved rule, previews of all four strategies, one relaxation (20 items), the audit log, and switching a policy off and on. No browser exceptions.
- **AC-5:** one default rule was saved unchanged on the real stack. All 15 are covered by the Vitest round trip.
- **AC-1:** port 5173 was in use, so the built remote was served on another port and remapped inside Chrome. The test host's own configuration was used. Later, with the port free, `make run-test-host` itself was run: the built remote loaded with its styles, and Ctrl+C stopped both servers. The backend was stopped then, so live data in the host was checked only in the first run.
