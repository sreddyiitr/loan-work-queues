# Tasks 002: Agents and Work Pull

Status: DRAFT, awaiting approval. Do in order. A task is done when its tests pass.

- [ ] **T01 Schema:** V4 migration (columns, one-item index, `is_system`, eligibility view, `GENERAL_OPS`). Done: IT checks the index and view; all 001 tests still pass. (Data, FR-3)
- [ ] **T02 Fix 001 behaviour:** FR-16 locking and FR-15 finished work, each with a failing test first. Done: AC-10 passes; AC-5 passes at service level. (FR-15, FR-16)
- [ ] **T03 Agents:** seeder and read endpoints. Done: AC-1 passes; SQL and Java eligibility agree. (FR-1, FR-2, FR-5)
- [ ] **T04 Pull:** Done: AC-2, AC-4 and AC-9 pass. (FR-4 to FR-10)
- [ ] **T05 Complete and release:** Done: AC-5 to AC-8 pass over HTTP. (FR-11 to FR-14, FR-23, FR-24)
- [ ] **T06 Queue management:** Done: AC-11 passes. (FR-17 to FR-22, FR-24)
- [ ] **T07 Full drain and gates:** Done: AC-3 passes and `make verify-coverage` passes. (AC-12)
