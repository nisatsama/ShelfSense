# ShelfSense Recruiter Live Demo Mode

This document describes the architecture, security model, provisioning strategy, testing, and deployment configuration for ShelfSense's one-click Recruiter Live Demo Mode.

---

## 1. Architecture Overview (Option A — Isolated Demo Deployment)

Recruiter Live Demo Mode allows visitors to explore the deployed ShelfSense platform (`https://shelf-sense-wine.vercel.app/login`) with a single click (**Explore Live Demo →**) without registering, entering credentials, or touching operational data. Production uses **Option A: a dedicated demo backend (`SPRING_PROFILES_ACTIVE=demo`) backed by an isolated PostgreSQL database**, while sharing only the stateless FastAPI ML inference service.

```text
Browser (/login)
  ├─ Normal Login / Register ──▶ VITE_API_BASE_URL (Operational Backend + Prod DB, DEMO_ENABLED=false)
  └─ Explore Live Demo →     ──▶ VITE_DEMO_API_BASE_URL (Demo Profile Backend + Isolated Demo DB)
       │
       │  POST /api/v1/auth/demo (no credentials, no client-supplied identity)
       ▼
AuthController#demo -> DemoAuthService
  ├─ Checks SHELF_SENSE_DEMO_ENABLED=true (default: false)
  ├─ Verifies demo@shelfsense.local exists, enabled=true, role=USER
  └─ JwtTokenService#issueDemo -> HS256 JWT (iss=shelfsense-demo, role=USER, demo=true, exp=45m)
       │
       ▼
Frontend AuthContext
  ├─ Stores token in localStorage ('shelfsense_demo_token') + mode ('shelfsense_auth_mode'='demo')
  ├─ Calls GET /api/v1/auth/me -> { role: "USER", demo: true, ... }
  ├─ Navigates to Dashboard with visible DEMO MODE banner & read-only UI
  │
  ▼
Every Subsequent Demo API Request (routed to VITE_DEMO_API_BASE_URL)
  ├─ BearerTokenAuthenticationFilter: verifies HS256 signature, demo issuer, expiry
  ├─ EnabledAccountFilter: verifies account exists & enabled=true in Demo PostgreSQL
  └─ DemoReadOnlyFilter:
       ├─ Allows GET, HEAD, OPTIONS (except /api/v1/accounts/** -> 403)
       └─ Rejects POST, PUT, PATCH, DELETE -> HTTP 403 FORBIDDEN (ApiError)
```

---

## 2. Demo Authentication Flow & JWT Claims

1. **Endpoint:** `POST /api/v1/auth/demo` (`permitAll` in `SecurityConfiguration`).
2. **Zero Client Trust:** The endpoint takes no request body and ignores any client-supplied identifiers, roles, or headers.
3. **Server-Side Validation (`DemoAuthService`):**
   - Rejects with `403 FORBIDDEN` when `shelfsense.demo.enabled` (`SHELF_SENSE_DEMO_ENABLED`) is `false` (default).
   - Loads `demo@shelfsense.local` (configured via `shelfsense.demo.account-identifier`) from PostgreSQL.
   - Rejects with `403 FORBIDDEN` if the account is missing, `enabled == false`, or `role != USER`.
   - Never exposes passwords or BCrypt password hashes.
4. **JWT Claims (`JwtTokenService#issueDemo`):**
   Uses the existing HS256 signing key (`SHELF_SENSE_JWT_SECRET`) and Nimbus `JwtEncoder`/`JwtDecoder`:
   ```json
   {
     "iss": "shelfsense",
     "sub": "demo@shelfsense.local",
     "role": "USER",
     "demo": true,
     "iat": "...",
     "exp": "..."
   }
   ```
   Default demo token lifetime is `PT45M` (configurable via `SHELF_SENSE_DEMO_TOKEN_EXPIRATION`).
5. **Session Introspection (`GET /api/v1/auth/me`):**
   `CurrentAccountProvider#isDemoSession()` inspects the verified `Jwt` principal's `demo` claim and returns `demo: true` in `AccountResponse` strictly for server-signed demo tokens (`demo: false` for all normal `USER`/`ADMIN` logins).

---

## 3. Read-Only Security Enforcement

Frontend UI hiding is purely a usability aid; **backend enforcement is authoritative**:

- **`DemoReadOnlyFilter`** (`OncePerRequestFilter`) runs in the Spring Security filter chain immediately after `EnabledAccountFilter` (after JWT signature, issuer, expiration, and database account-enabled verification have all succeeded).
- When `Boolean.TRUE.equals(jwt.getClaim("demo"))`:
  - Only `GET`, `HEAD`, and `OPTIONS` HTTP methods are permitted.
  - All `POST`, `PUT`, `PATCH`, and `DELETE` requests—including ordinary `USER`-accessible mutations such as `POST /api/v1/reservations`, `PUT /api/v1/reservations/{id}/confirm`, `PUT /api/v1/reservations/{id}/release`, and `POST /api/v1/forecasts/generate`—are rejected with HTTP `403 FORBIDDEN` and a standard `ApiError` JSON body.
  - Requests to `/api/v1/accounts` and `/api/v1/accounts/**` are also explicitly blocked with `403 FORBIDDEN` (in addition to `role=USER` failing `hasRole('ADMIN')`).
- Spoofed `X-Demo` headers, `?demo=true` query parameters, or tampered/unsigned JWTs cannot grant or coerce demo state.

---

## 4. Demo Account & Enterprise Sample Data Provisioning

### Provisioning Strategy
- Implemented across `DemoCatalogData`, `DemoDataSeeder`, `DemoHistoricalDemandSeeder`, `DemoForecastProvisioningService`, and `DemoSeedRunner` (`ApplicationRunner`), executing automatically on startup only when `shelfsense.demo.enabled=true` and `shelfsense.demo.seed-on-startup=true`.
- Adds additive Flyway migration `V13__historical_demand_and_demo_enrichment.sql` (`demand_observations`, `forecast_provisioning_runs`, `preferred_supplier_id`, and `incoming_po_quantity`/`incoming_transfer_quantity`) without altering `V1`–`V12` invariants.
- **Enterprise Dataset Scope:**
  - **120 Products** across 6 retail categories (`GROCERY`, `BEVERAGES`, `PERSONAL_CARE`, `HOUSEHOLD`, `ELECTRONICS`, `STATIONERY`) mapped to **15 Suppliers** (`lead_time_days` 4–11d).
  - **7 Locations**: 2 regional warehouses (`WH_WEST_01`, `WH_CENTRAL_01`), 1 distribution center (`DC_CA_01`), and 4 M5-aligned retail stores (`CA_1`, `CA_2`, `CA_3`, `TX_1`).
  - **500+ Inventory Records** spanning healthy, low-stock (`≤ 20`), critical (`≤ 5`), and out-of-stock (`0`) store items, reconciled 100% with immutable `inventory_transactions` ledger entries (`INITIAL_STOCK`, `ADJUSTMENT`, `SALE`, `RESERVATION_*`, `TRANSFER_*`, `PURCHASE_RECEIVED`).
  - **48 Demo Reservations**, **24 Multi-Location Transfers**, **30 Multi-Line Purchase Orders**, and **18 Goods Receipts**.
  - **29,400 Historical Demand Observations** (`140` store SKU-location series × `210` daily observations / 7 months) bulk-loaded idempotently into `demand_observations`.
- **Real FastAPI ML Forecasting & Honest Fallbacks:**
  - `DemoForecastProvisioningService` batches trailing 60-day historical windows for 60 store SKU-location series through `MlServiceClient.predictBatch(...)` (`POST /api/v1/forecast/batch`), validating finite non-negative outputs and persisting 28-day daily predictions (`source = "ML_SERVICE"`, `model_version = "shelfsense-m5-hgbr-1.0.0"`), plus 8 explicit statistical baselines (`source = "STATISTICAL_BASELINE"`, `ma28-baseline`).
  - Held-out test evaluation metrics (`MAE`, `RMSE`, `WAPE`, `Bias`) come strictly from `/api/v1/forecasts/model-info` when the ML service is `READY`. If ML inference is unavailable during provisioning, zero ML predictions are fabricated, failures are audited in `forecast_provisioning_runs`, and `ADMIN` operators can retry via `POST /api/v1/forecasts/provision-demo` (strictly blocked for demo sessions).
- **Idempotency & Isolation Guarantees:**
  - Looks up `demo@shelfsense.local` by `login_identifier`. If already present, it is never overwritten.
  - Never modifies existing real users, administrator accounts, or pre-existing non-demo operational inventory.
  - Pre-existing reservations owned by real users remain strictly isolated via `account_id`.

### Ownership & Visibility Rules
- **User-Scoped Tables (`reservations`):** All seeded demo reservations have `account_id = demoAccount.id`. Ordinary `USER` accounts never see demo reservations, and the demo session gets `403 FORBIDDEN` if requesting another user's reservation ID.
- **Physical Option A Isolation:** Because the recruiter demo deploys against its own `demo`-profile backend and PostgreSQL database, catalog, historical demand, forecast, and replenishment records seeded for demonstration never mix with live operational records.

### Four-Stage Recruiter Walkthrough (UI)
1. **Stage 1 — Executive Overview (`/`):** Business KPIs (total products, locations, inventory valuation, units/available/reserved, low/out-of-stock, pending transfers/POs, active reservations, forecast coverage %, replenishment alerts) and 6 Recharts visualizations (Category valuation, Stock health distribution, Inventory across locations, 30-day demand velocity, Forecast overview by category, Replenishment pipeline status).
2. **Stage 2 — Historical Demand (`/demand-history`):** Interactive category, SKU, store, date range (`30D`/`90D`/`6M`/`Full History`), and `Daily`/`Weekly` aggregation explorer over the 210-day `demand_observations` series with category comparison.
3. **Stage 3 — ML Forecasting (`/forecasting`):** Combined timeline comparing trailing historical observations against persisted 28-day FastAPI HGBR predictions (`7d`/`14d`/`28d` horizon views) and a 28-day moving average reference, paired with M5 held-out test metrics (`MAE`, `RMSE`, `WAPE`, `Bias`), provisioning status, and `UNAVAILABLE` safeguards.
4. **Stage 4 — Intelligent Replenishment (`/replenishment`):** Forecast-driven reorder recommendations displaying on-hand/reserved/available stock, incoming PO & transfer quantities, predicted daily demand, safety stock, reorder threshold, suggested order quantity, preferred supplier, recommendation status / linked PO number, and an interactive calculation breakdown panel.

---

## 5. Configuration Reference

| Environment Variable | Default / Profile Default | Description |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | *(default)* | Set to `demo` on the dedicated recruiter demo backend deployment. |
| `SHELF_SENSE_DEMO_DATASOURCE_URL` | *(empty — required in `demo`)* | Dedicated demo PostgreSQL JDBC URL (never falls back to operational DB). |
| `SHELF_SENSE_DEMO_DATASOURCE_USERNAME` | *(empty — required in `demo`)* | Dedicated demo PostgreSQL username. |
| `SHELF_SENSE_DEMO_DATASOURCE_PASSWORD` | *(empty — required in `demo`)* | Dedicated demo PostgreSQL password. |
| `SHELF_SENSE_DEMO_JWT_SECRET` | *(empty — required in `demo`)* | Separate HS256 Base64 signing key for demo backend tokens. |
| `SHELF_SENSE_DEMO_JWT_ISSUER` | `shelfsense-demo` *(in `demo`)* | Distinct JWT `iss` claim isolating demo tokens from operational tokens (`shelfsense`). |
| `SHELF_SENSE_DEMO_ENABLED` | `false` (`true` in `demo`) | Enables `POST /api/v1/auth/demo` and startup demo seeding when `true`. |
| `SHELF_SENSE_DEMO_ACCOUNT_IDENTIFIER` | `demo@shelfsense.local` | Normalized login identifier for the demo `USER` account. |
| `SHELF_SENSE_DEMO_TOKEN_EXPIRATION` | `PT45M` | ISO-8601 duration for short-lived demo JWTs (30–60 min recommended). |
| `SHELF_SENSE_DEMO_SEED_ON_STARTUP` | `true` | Runs idempotent `DemoDataSeeder` on startup when demo mode is enabled. |
| `SHELF_SENSE_CORS_ALLOWED_ORIGINS` | `http://localhost:5173,http://localhost:3000` | Must include `https://shelf-sense-wine.vercel.app` in production. |
| `VITE_API_BASE_URL` | *(empty proxy)* | Operational backend URL for normal sign-in/register flows. |
| `VITE_DEMO_API_BASE_URL` | *(empty)* | Dedicated demo backend URL for recruiter demo traffic (required whenever `VITE_API_BASE_URL` is set). |

---

## 6. Deployment Instructions (Option A: Isolated Render Services + Vercel)

See **[DEMO_DEPLOYMENT.md](DEMO_DEPLOYMENT.md)** for complete step-by-step Render PostgreSQL, Render `demo`-profile web service, shared stateless ML service, and Vercel environment setup plus post-deploy verification checks.

---

## 7. Security & Operational Notes

- **Physical Option A Isolation:** Running the dedicated `demo` Spring profile (`application-demo.yml` + `DemoProfileDatasourceValidator`) against its own PostgreSQL database eliminates cross-account visibility of shared operational tables (`products`, `locations`, `inventory`, `transfers`, `purchase_orders`, `demand_forecasts`, `replenishment_recommendations`) and rejects operational/demo JWT reuse across services.
- **Dashboard Summary Scoping:** `DashboardController#summary` also scopes `activeReservations` via `countByAccountIdAndStatus` for standard `USER` sessions while returning global counts for `ADMIN` users.
- **No Rate Limiting in Application Layer:** Render/edge rate limiting should be relied upon (or added at reverse proxy) if public abuse of `POST /api/v1/auth/demo` becomes a concern; demo tokens themselves are stateless and read-only.
- **ML Cold Start / Outage Safety:** If the Render ML service (`https://shelfsense-ml-api.onrender.com`) is asleep or unreachable, `GET /api/v1/forecasts/model-info` reports `UNAVAILABLE` without fabricating metrics, `DemoForecastProvisioningService` logs an `UNAVAILABLE` `forecast_provisioning_runs` record instead of synthesizing fake ML predictions, previously persisted forecasts remain explorable, and an `ADMIN` operator can retry via `POST /api/v1/forecasts/provision-demo`.
