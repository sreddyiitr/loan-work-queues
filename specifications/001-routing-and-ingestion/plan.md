# Plan 001: Routing and Ingestion

Status: APPROVED 2026-12-02 | Spec: 001 (approved) | Constitution: 1.0.0

## 1. Versions

| Component | Pin |
|---|---|
| Java / Maven | 21 / 3.9 |
| Spring Boot | 4.1.3 |
| Spring Cloud AWS | 4.2.2 |
| PostgreSQL | `postgres:16.16-alpine` |
| WireMock | `wiremock/wiremock:3.13.2`; test client `org.wiremock:wiremock-standalone:3.13.2` |
| Floci | `floci/floci@sha256:8e4febf54c41f18b68d7970e81143fea68ed5f50c54688fae0f23a122587a7b5` |
| JaCoCo | 0.8.16 |

`my_spec.md` says Boot 3.x, whose open-source support has ended. T02 verified Spring Cloud AWS 4.2.2 on Boot 4.1.3 with Floci.

## 2. Runtime
- Docker Compose runs PostgreSQL (5433, as 5432 is often taken by a local install), WireMock (8089) and Floci (4566), bound to 127.0.0.1. The backend runs on the laptop (8080).
- Floci must stay on 4566, because its queue URLs contain `localhost:4566`.
- Functional tests use the same Compose stack, with their own database (`queue_it`) and SQS queues (`it-` prefix). No Testcontainers: random ports conflict with Floci's queue URLs.

## 3. Code layout
`/backend`, package `com.loanqueues.orchestrator`:

| Package | Responsibility |
|---|---|
| `ingestion` | SQS listener, external API client, `IngestionService` |
| `rules` | Predicate model, parser/validator, `RuleEngine`, `DatabaseRuleLoader` cache, rules API, simulation |
| `routing` | `RoutingService` (picks target), `AssignmentService` (applies it), repositories |
| `seed` | `ApplicationStartupSeeder`, seed endpoint |
| `config` | Profile guard, role check, SQS and HTTP settings |

Data access is Spring `JdbcClient` with plain SQL, which suits `TEXT[]`, `JSONB` and row locks. No JPA.

## 4. Key decisions
1. **Event flow:** in one transaction, take `pg_advisory_xact_lock` on the application ID, fetch both APIs, upsert, route, assign. Fetching inside the lock stops an older response overwriting a newer one. HTTP timeouts are 2s connect and 3s read; listener concurrency is 10 and the connection pool is 20.
2. **Retries:** any exception leaves the message unacknowledged. Visibility timeout 30s (2s in tests), `maxReceiveCount` 3, then the dead-letter queue.
3. **Rule engine:** pure Java with no Spring or database access, so simulation and live routing share the same code. It returns the match and the trace.
4. **Rule refresh:** reload the cache after commit, before the API responds. This assumes one service instance; more would need `LISTEN/NOTIFY`.
5. **Rule deletion:** soft delete (`deleted_at`, and inactive), so `matched_rule_id` history survives.
6. **Rule order:** partial unique index on active `evaluation_order`. Unprotected rules must be above the highest protected order.
7. **Restricted queues:** FR-11 and FR-17 apply to queues whose `required_skills` include `FRAUD_INVESTIGATION` or `OUTBOUND_CALL`, rather than to hard-coded names.
8. **Profile guard:** startup fails unless at least one profile is active and all are `local`, `dev` or `test`.
9. **Test data:** a generator in test sources writes `wiremock/mappings/*.json`, which are committed. A unit test fails if they differ from the generator's output.

## 5. Tests
- **Unit (`*Test`, Surefire):** every operator, every default rule, assignment transitions, validation, guards.
- **Functional (`*IT`, Failsafe):** AC-1 to AC-10. Tests that change application data use `APP-9xxx` stubs created through WireMock's admin API.
- **Coverage:** separate JaCoCo data files and `check` executions for unit and functional, each at 90% line and branch. The `main` class is excluded from both gates, and `*Repository` classes from the unit gate only (section 7).

## 6. Make targets
`up`, `down`, `run`, `generate-data`, `test-unit`, `test-functional`, `verify-coverage`. Maven runs with `-q` to keep output short.

## 7. Constitution check
One exception, approved by the user on 2026-12-02: `*Repository` classes are excluded from the unit coverage gate. They hold only SQL and row mapping, and stay in the 90% functional gate, which runs them against real PostgreSQL. Business logic must not be placed in a class with that name.

New dependencies: Spring Boot, Spring Cloud AWS, Flyway and the PostgreSQL driver are required by the constitution; the WireMock client is for tests only.

## 8. Risks
- Reaching 90% branch coverage with functional tests alone is demanding. Each task adds its functional tests as it goes.
- The outbound-call rule is not protected. If a supervisor disables it, those applications go to `DEFAULT_EXCEPTION_QUEUE`. Spec 002 must decide who may work that queue.
- A slow external API holds database connections. The timeouts and the pool size limit this.
