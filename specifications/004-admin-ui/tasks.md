# Tasks 004: Admin UI

Status: APPROVED 2026-12-02. Do in order. A task is done when its tests pass.

- [x] **T01 Skeleton:** pinned packages, Vite, federation, test host, Vitest gate, `make` targets. Done: an empty `QueueAdminApp` runs standalone and in the test host, and the gate runs. (FR-1, FR-21, FR-22, AC-1)
- [x] **T02 App shell:** API client, `useLoad`, navigation, user name, error display. Done: AC-3 passes for the shell. (FR-2 to FR-6)
- [x] **T03 Dashboard:** Done: AC-2 passes with seeded-like data, and polling and seeding are tested. (FR-7 to FR-9)
- [x] **T04 Queues:** Done: AC-4 passes. (FR-10, FR-11)
- [x] **T05 Rule model and builder:** Done: the default rules survive a round trip. (FR-13, FR-14)
- [ ] **T06 Rules view and simulator:** Done: AC-5 passes. (FR-12, FR-15)
- [ ] **T07 Rebalance and audit log:** Done: AC-6 passes. (FR-16 to FR-19)
- [ ] **T08 Policies:** Done: AC-7 passes. (FR-20)
- [ ] **T09 Gates and manual check:** Done: `make verify-coverage` passes, and AC-1, AC-3 and AC-9 are checked by hand on the real stack and recorded here. (AC-8, AC-9)
