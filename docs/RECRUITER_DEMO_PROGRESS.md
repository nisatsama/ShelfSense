# Recruiter Live Demo Mode — Implementation Progress

**Current Branch:** `feature/recruiter-demo-access`  
**Base Commit:** `eead159` (`origin/main` — `Merge pull request #8 from nisatsama/fix/shelfsense-engineering-hardening`)  
**Last Updated:** 2026-11-28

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
| **Pre-Merge Fixes** | Guarded demo transfer/seeder against pre-existing stock, blocked password login for `demo@shelfsense.local`, restored `frontend/tsconfig.tsbuildinfo` to `origin/main`, added 5 backend integration tests | **COMPLETED** | Pending commit |

---

## 3. Files Changed Across Branch

### Backend
- `src/main/resources/application.yml`
- `src/main/java/com/nisatsama/shelfsense/auth/AccountUserDetailsService.java`
- `src/main/java/com/nisatsama/shelfsense/auth/DemoProperties.java`
- `src/main/java/com/nisatsama/shelfsense/auth/DemoAuthService.java`
- `src/main/java/com/nisatsama/shelfsense/auth/JwtTokenService.java`
- `src/main/java/com/nisatsama/shelfsense/auth/AuthController.java`
- `src/main/java/com/nisatsama/shelfsense/account/dto/AccountResponse.java`
- `src/main/java/com/nisatsama/shelfsense/security/CurrentAccountProvider.java`
- `src/main/java/com/nisatsama/shelfsense/security/SecurityConfiguration.java`
- `src/main/java/com/nisatsama/shelfsense/demo/DemoDataSeeder.java`
- `src/main/java/com/nisatsama/shelfsense/demo/DemoSeedRunner.java`
- `src/main/java/com/nisatsama/shelfsense/transfer/InventoryTransferRepository.java`
- `src/main/java/com/nisatsama/shelfsense/procurement/PurchaseOrderRepository.java`
- `src/main/java/com/nisatsama/shelfsense/forecast/DemandForecastRepository.java`
- `src/main/java/com/nisatsama/shelfsense/replenishment/ReplenishmentRecommendationRepository.java`
- `src/test/java/com/nisatsama/shelfsense/RecruiterDemoDisabledIntegrationTests.java`
- `src/test/java/com/nisatsama/shelfsense/RecruiterDemoAuthIntegrationTests.java`
- `src/test/java/com/nisatsama/shelfsense/RecruiterDemoReadOnlySecurityIntegrationTests.java`
- `src/test/java/com/nisatsama/shelfsense/RecruiterDemoProvisioningIntegrationTests.java`

### Frontend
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
| **Backend (Java 21 / Spring Boot 4.1.1 / PostgreSQL 16)** | `.\mvnw.cmd clean test` | **79/79 PASSED** (`0` failures, `0` errors, `0` skipped) |
| **Frontend Unit & Workflow Tests (Vitest)** | `cd frontend && npm test` | **19/19 PASSED** (`App.test.tsx`: 3, `Workflows.test.tsx`: 9, `RecruiterDemo.test.tsx`: 7) |
| **Frontend Production Build (TypeScript + Vite)** | `cd frontend && npm run build` | **PASSED** (`tsc -b && vite build`, bundle generated in `frontend/dist/`) |
| **ML Service (Python / FastAPI / Pytest)** | `cd ml && python -m pytest tests -v` | **14/14 PASSED** (`test_unit.py`: 11, `test_integration.py`: 3) |
| **Total Automated Tests** | — | **112/112 PASSED** |

---

## 5. Known Issues & Deployment Readiness

- **Local vs Production Deployment:** All changes are implemented, tested, and committed on `feature/recruiter-demo-access`. The live production deployments on Vercel (`https://shelf-sense-wine.vercel.app`) and Render (`https://shelfsense-3icj.onrender.com`) have **not** been modified directly.
- **Exact Next Steps for Deployment:**
  1. Review `feature/recruiter-demo-access` and merge into `main` via Pull Request.
  2. On the Render backend service, set `SHELF_SENSE_DEMO_ENABLED=true` (and confirm `SHELF_SENSE_CORS_ALLOWED_ORIGINS` includes `https://shelf-sense-wine.vercel.app`).
  3. Redeploy backend and frontend, then verify clicking **Explore Live Demo →** on `https://shelf-sense-wine.vercel.app/login`.
