# Plan 004: Admin UI

Status: APPROVED 2026-12-02 | Spec: 004 (approved) | Constitution: 1.2.0

## 1. Versions
Exact pins in `package.json`, plus a committed `package-lock.json`. Looked up in the npm registry on 2026-12-02; T01 verifies that they work together.

| Package | Pin | Why |
|---|---|---|
| Node | 24.4.0 or later 24.x | already installed |
| `react`, `react-dom` | 19.3.1 | constitution |
| `vite` / `@vitejs/plugin-react` | 8.4.1 / 6.3.1 | constitution |
| `typescript` | 7.0.2 | constitution |
| `@types/react` / `@types/react-dom` / `@types/node` | 19.3.3 / 19.3.0 / 24.19.4 | types |
| `@module-federation/vite` | 1.25.2 | Module Federation, see 2.1 |
| `vitest`, `@vitest/coverage-v8` | 5.1.2 | constitution |
| `@testing-library/react` / `dom` / `user-event` / `jest-dom` | 16.3.3 / 10.4.2 / 14.6.14 / 8.0.0 | tests through labels and roles, which also covers FR-6 |
| `jsdom` | 29.1.1 | 30 and later need Node 24.15 |

No router, state, form, data-fetching or UI library (constitution VIII).

## 2. Key decisions
1. **Federation plugin:** `@module-federation/vite`. `@originjs/vite-plugin-federation` had its last release in April 2025 and declares no supported Vite versions. `@module-federation/vite` was released on 2026-12-01 and declares support for Vite 8. `react` and `react-dom` are shared singletons. Remote type generation is off.
2. **URLs:** hash routes (`#/queues`), read by a small hook. They work inside any host without its router. "Rebalance" on the dashboard opens `#/rebalance?source=<id>`.
3. **API client:** one typed `fetch` wrapper adds the headers and turns an error response into its `detail` text. The API base path is a prop of `QueueAdminApp`, default `/api/v1`.
4. **Loading data:** one `useLoad` hook with optional polling. It pauses while the page is hidden, ignores answers that arrive out of order, and keeps the last data if a refresh fails.
5. **Forms are never overwritten by polling:** they copy their data when opened.
6. **Rule builder:** an immutable predicate tree, with pure functions to edit, parse and print it. The field and operator table mirrors the backend's `Field`. The backend still validates every rule.
7. **Preview (FR-17):** the preview is stored with the exact request it was made for. "Run" is enabled only while the current form gives the same request.
8. **Styling:** one plain CSS file, every class prefixed `qa-` so it cannot affect a host.

## 3. Code layout
`/frontend/src`:

| Folder | Content |
|---|---|
| `api` | types, client, `useLoad` |
| `app` | `QueueAdminApp`, navigation, user name, hash routes |
| `dashboard`, `queues`, `rules`, `rebalance` | one view each; `rules` also holds the predicate functions |
| `shared` | error message, badge, check-box list, date conversion |

`/frontend/test-host` is a minimal host that loads the built remote (AC-1). It is not a product.

## 4. Build
- `make install-ui`, `make run-ui` (port 5173, forwards `/api` to 8080), `make test-ui` (type check and coverage gate), `make run-test-host`.
- `make verify-coverage` runs the frontend gate after the backend gates.

## 5. Tests
- Vitest with `fetch` replaced by a small fake that records requests. Components are tested through the whole `QueueAdminApp`.
- Gate: 90% statements and branches over `src/**`. Only the standalone entry file `main.tsx`, test files and type-only files are excluded.
- **AC-5:** the default rules are read from `V2__default_queues_and_rules.sql`, parsed and printed, and must be equal.
- **AC-1 and AC-9** are checked by hand and the result is recorded in `tasks.md`.

## 6. Constitution check
No exceptions. VI: the exclusions above contain no business logic. VII: dependencies come from npm at install time, and nothing is loaded from outside at run time. VIII: every dependency is listed in section 1.

## 7. Risks
- Several packages are recent major versions. T01 proves the toolchain before any view is written. If a pin fails, the change is recorded here.
- The field and operator table exists in both backend and UI. If they drift, the backend rejects the rule and its message is shown.
