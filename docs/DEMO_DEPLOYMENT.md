# ShelfSense Option A Deployment Guide — Isolated Recruiter Live Demo

This guide explains how to deploy **Option A: Dedicated Recruiter Demo Backend + Isolated Demo PostgreSQL Database** alongside your existing production ShelfSense environment without sharing operational data, credentials, or JWT signing keys.

---

## 1. Architecture Overview

```text
Vercel Frontend (https://shelf-sense-wine.vercel.app)
  ├─ Normal Sign In / Register / User & Admin Sessions
  │    └─ VITE_API_BASE_URL ──▶ Operational Backend (default Spring profile)
  │                               ├─ Operational PostgreSQL DB (SPRING_DATASOURCE_*)
  │                               ├─ SHELF_SENSE_DEMO_ENABLED=false
  │                               └─ Production JWT secret (iss="shelfsense")
  │
  └─ Explore Live Demo →
       └─ VITE_DEMO_API_BASE_URL ─▶ Dedicated Demo Backend (SPRING_PROFILES_ACTIVE=demo)
                                    ├─ Dedicated Demo PostgreSQL DB (SHELF_SENSE_DEMO_DATASOURCE_*)
                                    ├─ SHELF_SENSE_DEMO_ENABLED=true, PT45M JWTs
                                    └─ Separate Demo JWT secret (iss="shelfsense-demo")

Shared Stateless Inference:
  Both backends ──▶ SHELF_SENSE_ML_URL (https://shelfsense-ml-api.onrender.com)
                      └─ ml/src/api/main.py reads ml/artifacts/* only (zero database access)
```

### Key Isolation Guarantees
- **Physical Database Isolation:** The demo backend connects strictly to `SHELF_SENSE_DEMO_DATASOURCE_URL` (separate PostgreSQL instance/database) and never touches operational customer, reservation, inventory, or procurement tables.
- **Fail-Fast Startup Validation (`DemoProfileDatasourceValidator`):** When `SPRING_PROFILES_ACTIVE=demo` is active, Spring Boot aborts startup immediately if `SHELF_SENSE_DEMO_DATASOURCE_URL`, `SHELF_SENSE_DEMO_DATASOURCE_USERNAME`, `SHELF_SENSE_DEMO_DATASOURCE_PASSWORD`, or `SHELF_SENSE_DEMO_JWT_SECRET` is blank, or if the demo datasource URL points to `SPRING_DATASOURCE_URL`. There is **no fallback** to the operational database.
- **Cryptographic Token Separation:** The demo backend uses its own `SHELF_SENSE_DEMO_JWT_SECRET` and `SHELF_SENSE_DEMO_JWT_ISSUER=shelfsense-demo`. Operational and demo JWTs cannot validate across backends.
- **Dedicated Frontend Routing:** `AuthContext` + `api` client store demo tokens (`shelfsense_demo_token`) separately from normal tokens (`shelfsense_token`) and persist `shelfsense_auth_mode` (`normal` vs `demo`) across page refreshes. When `VITE_API_BASE_URL` is configured without `VITE_DEMO_API_BASE_URL`, clicking **Explore Live Demo →** fails cleanly with a configuration error rather than contacting the operational backend.

---

## 2. Step-by-Step Render Setup

### Step 2.1 — Create Dedicated Demo PostgreSQL Database
1. In the **Render Dashboard**, create a **new PostgreSQL** service (e.g., `shelfsense-demo-db`) separate from your production database.
2. Wait for provisioning and record:
   - Internal Database URL / host & port
   - Database name
   - Username & password
3. Build the JDBC URL:
   ```text
   jdbc:postgresql://<DEMO_DB_HOST>:5432/<DEMO_DB_NAME>?sslmode=require
   ```

### Step 2.2 — Create Dedicated Demo Backend Web Service
1. Create a **new Web Service** in Render (e.g., `shelfsense-demo`) using the repository `Dockerfile` (Java 21 / Spring Boot).
2. Configure the environment variables below (**use generated secrets; never copy production DB URLs or production JWT secrets**):

| Variable | Required Value |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `demo` |
| `SHELF_SENSE_DEMO_DATASOURCE_URL` | `jdbc:postgresql://<DEMO_DB_HOST>:5432/<DEMO_DB_NAME>?sslmode=require` |
| `SHELF_SENSE_DEMO_DATASOURCE_USERNAME` | `<DEMO_DB_USERNAME>` |
| `SHELF_SENSE_DEMO_DATASOURCE_PASSWORD` | `<DEMO_DB_PASSWORD>` |
| `SHELF_SENSE_DEMO_JWT_SECRET` | `<BASE64_ENCODED_256_BIT_SECRET>` |
| `SHELF_SENSE_DEMO_JWT_ISSUER` | `shelfsense-demo` |
| `SHELF_SENSE_JWT_EXPIRATION` | `PT1H` |
| `SHELF_SENSE_DEMO_ENABLED` | `true` |
| `SHELF_SENSE_DEMO_SEED_ON_STARTUP` | `true` |
| `SHELF_SENSE_DEMO_TOKEN_EXPIRATION` | `PT45M` |
| `SHELF_SENSE_DEMO_ACCOUNT_IDENTIFIER` | `demo@shelfsense.local` |
| `SHELF_SENSE_CORS_ALLOWED_ORIGINS` | `https://shelf-sense-wine.vercel.app,http://localhost:5173,http://localhost:3000` |
| `SHELF_SENSE_ML_URL` | `https://shelfsense-ml-api.onrender.com` |

> [!CAUTION]
> Do **not** set `SPRING_DATASOURCE_URL` to your operational database, and do **not** configure `SHELF_SENSE_ADMIN_*` bootstrap credentials on the demo backend service.

To generate a fresh 256-bit Base64 secret for `SHELF_SENSE_DEMO_JWT_SECRET`:
```powershell
[Convert]::ToBase64String((1..32 | ForEach-Object { Get-Random -Maximum 256 } | ForEach-Object { [byte]$_ }))
```
*(Or `openssl rand -base64 32` on Linux/macOS.)*

### Step 2.3 — Keep Operational Backend Locked Down
On your existing production Render backend (`https://shelfsense-3icj.onrender.com`):
- Ensure `SPRING_PROFILES_ACTIVE` does **not** include `demo`.
- Ensure `SHELF_SENSE_DEMO_ENABLED=false` (or omitted, since `false` is the default in `application.yml`).
- Keep your production `SPRING_DATASOURCE_*` and production `SHELF_SENSE_JWT_SECRET` unchanged.

### Step 2.4 — Shared FastAPI ML Service
No duplicate ML service is required:
- `ml/src/api/main.py` loads `model.joblib`, `preprocessor.joblib`, `model_metadata.json`, and `evaluation_report.json` strictly from `ARTIFACTS_DIR` and has zero database connections or writes.
- Point `SHELF_SENSE_ML_URL=https://shelfsense-ml-api.onrender.com` on both backends so `/api/v1/forecasts/model-info` stays live in both environments while write endpoints like `/api/v1/forecasts/generate` remain blocked for demo JWTs by `DemoReadOnlyFilter`.

---

## 3. Vercel Frontend Configuration

In **Vercel Project Settings → Environment Variables**, configure:

| Variable | Value | Purpose |
|---|---|---|
| `VITE_API_BASE_URL` | `https://shelfsense-3icj.onrender.com` | Normal authentication and operational API calls |
| `VITE_DEMO_API_BASE_URL` | `https://<YOUR_DEMO_SERVICE>.onrender.com` | Dedicated recruiter demo authentication and read-only calls |

Redeploy the Vercel frontend after setting both variables so Vite embeds them into the production bundle.

---

## 4. First Deployment & Migration Sequence

1. **Provision `shelfsense-demo-db` first** and verify it accepts TLS connections (`sslmode=require`).
2. **Deploy `shelfsense-demo` backend** with `SPRING_PROFILES_ACTIVE=demo`:
   - `DemoProfileDatasourceValidator` verifies isolated datasource and demo JWT settings before connecting.
   - Flyway automatically executes migrations `V1`–`V13` on the clean demo database.
   - `DemoSeedRunner` (`DemoDataSeeder`, `DemoHistoricalDemandSeeder`, `DemoForecastProvisioningService`) idempotently seeds `demo@shelfsense.local` (`role=USER`, random 72-char BCrypt password) plus 120 products across 6 categories, 7 locations, 15 suppliers, 500+ inventory records, 48 reservations, 24 transfers, 30 purchase orders, 18 goods receipts, 29,400 daily historical demand observations (210 days × 140 series), 60 real FastAPI `ML_SERVICE` forecasts (plus 8 explicit statistical baselines), and ~40 forecast-driven replenishment recommendations.
3. **Update Vercel environment variables** (`VITE_API_BASE_URL` and `VITE_DEMO_API_BASE_URL`) and trigger a frontend redeploy.

---

## 5. Post-Deploy Verification Checklist

1. **Confirm DB Target in Demo Service Logs:** Check Hikari/Flyway startup logs on `shelfsense-demo` to confirm migration target matches only `<DEMO_DB_HOST>/<DEMO_DB_NAME>`.
2. **Verify Production Demo Endpoint Disabled:**
   ```bash
   curl -i -X POST https://shelfsense-3icj.onrender.com/api/v1/auth/demo
   # Expected: HTTP 403 Forbidden
   ```
3. **Verify Demo Backend Issues Scoped Read-Only JWT:**
   ```bash
   curl -s -X POST https://<YOUR_DEMO_SERVICE>.onrender.com/api/v1/auth/demo
   # Expected: HTTP 200 JSON with accessToken (decode payload: iss="shelfsense-demo", demo=true, role="USER")
   ```
4. **Verify Cross-Backend Rejection:** Send the demo JWT to production `GET https://shelfsense-3icj.onrender.com/api/v1/auth/me` -> must return `HTTP 401 Unauthorized`.
5. **Verify Browser Flows on Vercel (`https://shelf-sense-wine.vercel.app/login`):**
   - Click **Explore Live Demo →**: Network requests go exclusively to `VITE_DEMO_API_BASE_URL`, `DEMO MODE` banner renders, mutations are disabled, and `/admin` redirects to `/`.
   - Reload the browser tab (`F5`): session stays in `DEMO MODE` and `/api/v1/auth/me` still hits `VITE_DEMO_API_BASE_URL`.
   - Click **Exit Demo**, then sign in with normal credentials: requests route exclusively to `VITE_API_BASE_URL` and `shelfsense_demo_token` is absent from `localStorage`.
