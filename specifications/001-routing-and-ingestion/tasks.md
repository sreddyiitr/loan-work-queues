# Tasks 001: Routing and Ingestion

Status: DRAFT, awaiting approval. Do in order. A task is done when its tests pass.

- [ ] **T01 Local stack:** `docker-compose.yml`, `Makefile`, `.gitignore`. Done: `make up` reports all three services healthy.
- [ ] **T02 Backend skeleton:** Maven project, profiles, profile guard, JaCoCo setup, SQS round-trip IT. Done: app starts on Boot 4.1.3 and `@SqsListener` receives a message from Floci. (FR-20)
- [ ] **T03 Schema:** Flyway tables, indexes, default queues and rules. Done: IT checks migration and the one-active-assignment index. (Data, FR-6)
- [ ] **T04 Rule engine:** predicate model, validator, evaluator, trace. Done: unit tests cover all operators and the default rules. (FR-6, FR-13)
- [ ] **T05 Test data:** generator and committed WireMock mappings. Done: counts match `my_spec.md`; the drift test passes. (FR-21, FR-22)
- [ ] **T06 Routing and assignment:** rule cache, queue availability, all transitions. Done: AC-3 and AC-4 pass at service level. (FR-7, FR-9 to FR-12, FR-15, FR-17)
- [ ] **T07 Ingestion:** API client, listener, locking, dead-letter queue. Done: AC-3 to AC-6 and AC-10 pass end to end. (FR-1 to FR-5, FR-8)
- [ ] **T08 Rules API:** CRUD, protected rules, role header, cache refresh. Done: AC-7 and AC-9 pass. (FR-14 to FR-16, FR-19)
- [ ] **T09 Simulation:** Done: AC-8 passes. (FR-18)
- [ ] **T10 Seeder:** startup and endpoint. Done: AC-1 and AC-2 pass. (FR-23)
- [ ] **T11 Coverage gates:** Done: `make verify-coverage` passes. (AC-11)
