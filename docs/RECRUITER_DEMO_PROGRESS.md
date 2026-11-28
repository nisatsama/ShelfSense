# Recruiter Live Demo Mode — Implementation Progress

**Current Branch:** `feature/recruiter-demo-access`  
**Base Commit:** `eead159` (`origin/main` — `Merge pull request #8 from nisatsama/fix/shelfsense-engineering-hardening`)  
**Last Updated:** 2026-11-28

---

## 1. Repository Audit Summary

### Git State & Preservation
- Local `main` was at `e8082dd` (39 commits behind `origin/main`) with untracked `.env`, `frontend/node_modules`, `frontend/dist`, `ml/.venv`, `ml/.pytest_cache`, and `ml/data/`.
- `origin/main` (`eead159`) was fetched cleanly; `feature/recruiter-demo-access` was created directly from `origin/main` without modifying or discarding any local `main` commits or `.env` / data files.

### Backend Architecture Findings
- **Authentication (`auth` & `security`)**:
  - `JwtTokenService` issues HS256 JWTs with `iss`, `sub`, `iat`, `exp`, and `role` (`USER` or `ADMIN`).
  - `SecurityConfiguration` validates JWT signature, issuer, and expiry via Nimbus `JwtDecoder`, extracts `ROLE_<role>` via `JwtGrantedAuthoritiesConverter`, and runs `EnabledAccountFilter` after `AnonymousAuthenticationFilter` to verify account existence and `enabled = true` on every request.
  - `V6__create_accounts.sql` enforces `CHECK (role IN ('ADMIN', 'USER'))`. Keeping the demo account (`demo@shelfsense.local`) as `USER` and identifying demo sessions via a server-signed `demo: true` JWT claim avoids breaking `V6` or role-based authorization.
- **Endpoint Mutation Audit**:
  - Public endpoints: `POST /api/v1/auth/login`, `POST /api/v1/auth/register`, `GET /actuator/health/**`.
  - Ordinary `USER` write endpoints (MUST be blocked for demo JWTs):
    - `POST /api/v1/reservations`
    - `PUT /api/v1/reservations/{id}/confirm`
    - `PUT /api/v1/reservations/{id}/release`
    - `POST /api/v1/forecasts/generate`
  - `ADMIN`-only endpoints (already require `ADMIN`, and will also be blocked for demo JWTs by method/path filter):
    - `/api/v1/accounts/**` (all methods)
    - `POST`/`PUT`/`PATCH`/`DELETE` on `/api/v1/products/**`, `/api/v1/locations/**`, `/api/v1/inventory/**`, `/api/v1/transfers/**`, `/api/v1/suppliers/**`, `/api/v1/purchase-orders/**`, `/api/v1/replenishment/**`.

### Frontend Architecture Findings
- `AuthContext` manages `shelfsense_token` in `localStorage`, calls `GET /api/v1/auth/me` on boot/login, exposes `user`, `token`, `loading`, `isAdmin`, `login`, `register`, `logout`, and listens to `shelfsense:unauthorized`.
- `LoginPage` supports Sign In / Create Account tabs and redirects to `/` upon authentication.
- `Layout` renders sidebar navigation (`Administration` hidden unless `isAdmin`) and `ProtectedRoute` guards `/` and `/admin` (`requireAdmin`).
- `ReservationsPage` and `ForecastingPage` currently render mutation controls (`Reserve Stock`, `Confirm`, `Release`, `Generate Forecast`) for all users, including `USER`; the remaining pages gate admin buttons with `isAdmin`. All mutation controls must be hidden/disabled cleanly in demo mode.

### Baseline Verification
- **Frontend (`frontend`, Vitest):** `12/12` tests passed (`App.test.tsx`, `Workflows.test.tsx`).
- **ML (`ml/tests`, Pytest):** `14/14` tests passed (`test_unit.py`, `test_integration.py`).
- **Backend (`AuthenticationIntegrationTests`):** `5/5` tests passed against local Docker PostgreSQL (`localhost:5432`).

---

## 2. Milestone Plan

| Milestone | Scope | Status | Commit SHA |
|---|---|---|---|
| **M0** | Repository audit, branch setup, and implementation plan | **COMPLETED** | `d1c8b92` |
| **M1** | Backend demo authentication (`POST /api/v1/auth/demo`), config (`SHELF_SENSE_DEMO_ENABLED`), `JwtTokenService` `demo=true` claim, `/auth/me` `demo` flag | **COMPLETED** | `9b3f385` |
| **M2** | Backend read-only security enforcement filter (`DemoReadOnlyFilter`) blocking `POST`/`PUT`/`PATCH`/`DELETE` and `/api/v1/accounts/**` for `demo=true` JWTs | **COMPLETED** | `f9d83f2` |
| **M3** | Idempotent demo account (`demo@shelfsense.local`) and realistic sample data provisioning (`DemoDataSeeder`) preserving invariants & ledger | **COMPLETED** | `df44158` |
| **M4** | Frontend `AuthContext` demo integration, `LoginPage` "Explore Live Demo →" button, `Layout` DEMO MODE banner/badge & Exit Demo, read-only guards on all pages | **COMPLETED** | Pending commit |
| **M5** | Comprehensive backend & frontend tests, full suite verification (Backend, Frontend, ML), deployment readiness & documentation (`docs/RECRUITER_DEMO.md`, `README.md`, `docs/API.md`) | **PENDING** | — |

---

## 3. Files Changed (So Far)
- `docs/RECRUITER_DEMO_PROGRESS.md`
- `src/main/resources/application.yml`
- `src/main/java/com/nisatsama/shelfsense/auth/DemoProperties.java`
- `src/main/java/com/nisatsama/shelfsense/auth/DemoAuthService.java`
- `src/main/java/com/nisatsama/shelfsense/auth/JwtTokenService.java`
- `src/main/java/com/nisatsama/shelfsense/auth/AuthController.java`
- `src/main/java/com/nisatsama/shelfsense/account/dto/AccountResponse.java`
- `src/main/java/com/nisatsama/shelfsense/security/CurrentAccountProvider.java`
- `src/main/java/com/nisatsama/shelfsense/security/SecurityConfiguration.java`
- `src/test/java/com/nisatsama/shelfsense/RecruiterDemoAuthIntegrationTests.java`
- `src/test/java/com/nisatsama/shelfsense/RecruiterDemoDisabledIntegrationTests.java`
- `src/test/java/com/nisatsama/shelfsense/RecruiterDemoReadOnlySecurityIntegrationTests.java`
- `src/main/java/com/nisatsama/shelfsense/demo/DemoDataSeeder.java`
- `src/main/java/com/nisatsama/shelfsense/demo/DemoSeedRunner.java`
- `src/main/java/com/nisatsama/shelfsense/transfer/InventoryTransferRepository.java`
- `src/main/java/com/nisatsama/shelfsense/procurement/PurchaseOrderRepository.java`
- `src/main/java/com/nisatsama/shelfsense/forecast/DemandForecastRepository.java`
- `src/main/java/com/nisatsama/shelfsense/replenishment/ReplenishmentRecommendationRepository.java`
- `src/test/java/com/nisatsama/shelfsense/RecruiterDemoProvisioningIntegrationTests.java`
- `frontend/src/api/types.ts`
- `frontend/src/api/client.ts`
- `frontend/src/context/AuthContext.tsx`
- `frontend/src/components/ProtectedRoute.tsx`
- `frontend/src/components/Layout.tsx`
- `frontend/src/components/UiPrimitives.tsx`
- `frontend/src/pages/LoginPage.tsx`
- `frontend/src/pages/ReservationsPage.tsx`
- `frontend/src/pages/ForecastingPage.tsx`
- `frontend/src/pages/ProductsPage.tsx`
- `frontend/src/pages/LocationsPage.tsx`
- `frontend/src/pages/InventoryPage.tsx`
- `frontend/src/pages/TransfersPage.tsx`
- `frontend/src/pages/ProcurementPage.tsx`
- `frontend/src/pages/ReplenishmentPage.tsx`
- `frontend/src/test/RecruiterDemo.test.tsx`

## 4. Tests Executed
- **M1 Targeted Backend Suite:** **15/15 PASSED** (`0` failures, `0` errors, `0` skipped).
- **M2 Targeted Backend Suite:** **19/19 PASSED** (`0` failures, `0` errors, `0` skipped).
- **M3 Demo Suite:** **11/11 PASSED** (`0` failures, `0` errors, `0` skipped).
- **M4 Frontend Suite & Build** (`npm test` + `npm run build`): **19/19 Vitest PASSED**, `tsc -b && vite build` succeeded.

## 5. Known Issues & Next Steps
- **Next Step:** Commit M4 (`feat(frontend): add one-click recruiter demo experience`), then execute **M5** (deployment config, documentation, and full end-to-end verification across Backend, Frontend, and ML).
