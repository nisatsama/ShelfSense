# Recruiter Live Demo Mode — Implementation Progress

**Current Branch:** `feature/recruiter-demo-access`  
**Base Commit:** `eead159` (`origin/main` — `Merge pull request #8 from nisatsama/fix/shelfsense-engineering-hardening`)  
**Last Updated:** 2026-11-29

---

## 1. Repository Audit Summary

- Local `main` (`e8082dd`) was preserved untouched along with untracked `.env`, `frontend/node_modules`, `frontend/dist`, `ml/.venv`, and `ml/data/`.
- `feature/recruiter-demo-access` was branched cleanly from `origin/main` (`eead159`).
- `V6__create_accounts.sql` enforces `CHECK (role IN ('ADMIN', 'USER'))`. Keeping `demo@shelfsense.local` as a standard `USER` account and identifying demo sessions via a server-signed HS256 `demo: true` JWT claim preserves full schema compatibility and RBAC integrity.

---

## 2. Completed Milestones

| Milestone | Scope | Status | Commit SHA |
|---|---|---|---|
| **M0** | Repository audit, branch setup, and implementation plan | **COMPLETED** | `d1c8b92` |
| **M1** | Backend demo authentication (`POST /api/v1/auth/demo`), config (`SHELF_SENSE_DEMO_ENABLED`), `JwtTokenService` `demo=true` claim, `/auth/me` `demo` flag | **COMPLETED** | `9b3f385` |
| **M2** | Backend read-only security enforcement filter (`DemoReadOnlyFilter`) blocking `POST`/`PUT`/`PATCH`/`DELETE` and `/api/v1/accounts/**` for `demo=true` JWTs | **COMPLETED** | `f9d83f2` |
| **M3** | Idempotent demo account (`demo@shelfsense.local`) and realistic sample data provisioning (`DemoDataSeeder`, `DemoSeedRunner`) preserving invariants & ledger | **COMPLETED** | `df44158` |
| **M4** | Frontend `AuthContext` demo integration, `LoginPage` `Explore Live Demo →` button, `Layout` `DEMO MODE` banner/badge & `Exit Demo`, read-only guards on all pages | **COMPLETED** | `6fb5f77` |
| **M5 (Tests & Config)** | Expanded HTTP security & tamper/header-forgery tests, `.env.example` & `docker-compose.yml` demo configuration, full-stack verification | **COMPLETED** | `cd6e082` |
| **M5 (Docs)** | Added `docs/RECRUITER_DEMO.md`, updated `README.md`, `docs/API.md`, `docs/ARCHITECTURE.md`, and finalized progress report | **COMPLETED** | `c5c7447` |
| **Pre-Merge Fixes** | Guarded demo transfer/seeder against pre-existing stock, blocked password login for `demo@shelfsense.local`, restored `frontend/tsconfig.tsbuildinfo` to `origin/main`, added 5 backend integration tests | **COMPLETED** | `d6aae50` |
| **Option A (Backend)** | Added `demo` Spring profile (`application-demo.yml`), fail-fast `DemoProfileDatasourceValidator`, `DashboardController` user-scoped reservation count, and `RecruiterDemoProfileIsolationTests` | **COMPLETED** | `d6d8c36` |
| **Option A (Frontend)** | Routed normal sessions via `VITE_API_BASE_URL` (`shelfsense_token`) and demo sessions via `VITE_DEMO_API_BASE_URL` (`shelfsense_demo_token`, `shelfsense_auth_mode`) with Vitest isolation tests | **COMPLETED** | `c935931` |
| **Option A (Docs)** | Added `docs/DEMO_DEPLOYMENT.md`, updated `.env.example`, `docs/RECRUITER_DEMO.md`, `docs/RECRUITER_DEMO_PROGRESS.md`, and `README.md` | **COMPLETED** | Pending commit |

---

## 3. Files Changed Across Branch

### Backend
- `src/main/resources/application.yml`
- `src/main/resources/application-demo.yml`
- `src/main/java/com/nisatsama/shelfsense/auth/AccountUserDetailsService.java`
- `src/main/java/com/nisatsama/shelfsense/auth/DemoProperties.java`
- `src/main/java/com/nisatsama/shelfsense/auth/DemoAuthService.java`
- `src/main/java/com/nisatsama/shelfsense/auth/JwtTokenService.java`
- `src/main/java/com/nisatsama/shelfsense/auth/AuthController.java`
- `src/main/java/com/nisatsama/shelfsense/account/dto/AccountResponse.java`
- `src/main/java/com/nisatsama/shelfsense/dashboard/DashboardController.java`
- `src/main/java/com/nisatsama/shelfsense/security/CurrentAccountProvider.java`
- `src/main/java/com/nisatsama/shelfsense/security/SecurityConfiguration.java`
- `src/main/java/com/nisatsama/shelfsense/demo/DemoDataSeeder.java`
- `src/main/java/com/nisatsama/shelfsense/demo/DemoProfileDatasourceValidator.java`
- `src/main/java/com/nisatsama/shelfsense/demo/DemoSeedRunner.java`
- `src/main/java/com/nisatsama/shelfsense/reservation/ReservationRepository.java`
- `src/main/java/com/nisatsama/shelfsense/transfer/InventoryTransferRepository.java`
- `src/main/java/com/nisatsama/shelfsense/procurement/PurchaseOrderRepository.java`
- `src/main/java/com/nisatsama/shelfsense/forecast/DemandForecastRepository.java`
- `src/main/java/com/nisatsama/shelfsense/replenishment/ReplenishmentRecommendationRepository.java`
- `src/test/java/com/nisatsama/shelfsense/RecruiterDemoDisabledIntegrationTests.java`
- `src/test/java/com/nisatsama/shelfsense/RecruiterDemoAuthIntegrationTests.java`
- `src/test/java/com/nisatsama/shelfsense/RecruiterDemoReadOnlySecurityIntegrationTests.java`
- `src/test/java/com/nisatsama/shelfsense/RecruiterDemoProvisioningIntegrationTests.java`
- `src/test/java/com/nisatsama/shelfsense/RecruiterDemoProfileIsolationTests.java`

### Frontend
- `frontend/src/vite-env.d.ts`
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

### Infrastructure & Documentation
- `.env.example`
- `docker-compose.yml`
- `docs/DEMO_DEPLOYMENT.md`
- `docs/RECRUITER_DEMO.md`
- `docs/RECRUITER_DEMO_PROGRESS.md`
- `docs/API.md`
- `docs/ARCHITECTURE.md`
- `README.md`

---

## 4. Verification Results

All automated test suites were executed after the final code/test edit:

| Layer | Command | Result |
|---|---|---|
| **Backend (Java 21 / Spring Boot 4.1.1 / PostgreSQL 16)** | `.\mvnw.cmd clean test` | **83/83 PASSED** (`0` failures, `0` errors, `0` skipped) |
| **Frontend Unit & Workflow Tests (Vitest)** | `cd frontend && npm test` | **21/21 PASSED** (`App.test.tsx`: 3, `Workflows.test.tsx`: 9, `RecruiterDemo.test.tsx`: 9) |
| **Frontend Production Build (TypeScript + Vite)** | `cd frontend && npm run build` | **PASSED** (`tsc -b && vite build`, bundle generated in `frontend/dist/`) |
| **ML Service (Python / FastAPI / Pytest)** | `cd ml && .\.venv\Scripts\python.exe -m pytest tests -v` | **14/14 PASSED** (`test_unit.py`: 11, `test_integration.py`: 3) |
| **Total Automated Tests** | — | **118/118 PASSED** |

---

## 5. Known Issues & Deployment Readiness

- **Local vs Production Deployment:** All Option A isolation code, tests, and documentation are implemented and committed on `feature/recruiter-demo-access`. Live production infrastructure on Vercel (`https://shelf-sense-wine.vercel.app`) and Render (`https://shelfsense-3icj.onrender.com`) has **not** been modified.
- **Exact Next Steps for Option A Deployment (see `docs/DEMO_DEPLOYMENT.md`):**
  1. Review `feature/recruiter-demo-access` and merge into `main` via Pull Request.
  2. Provision a separate PostgreSQL database (`shelfsense-demo-db`) and separate Render Web Service (`SPRING_PROFILES_ACTIVE=demo`) with isolated `SHELF_SENSE_DEMO_DATASOURCE_*`, `SHELF_SENSE_DEMO_JWT_SECRET`, and `SHELF_SENSE_DEMO_ENABLED=true`, while keeping the operational backend at `SHELF_SENSE_DEMO_ENABLED=false`.
  3. Set `VITE_API_BASE_URL` and `VITE_DEMO_API_BASE_URL` in Vercel and redeploy the frontend.
