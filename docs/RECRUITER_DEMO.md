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

## 4. Demo Account & Sample Data Provisioning

### Provisioning Strategy
- Implemented in `DemoDataSeeder` and `DemoSeedRunner` (`ApplicationRunner`), executing automatically on startup only when `shelfsense.demo.enabled=true` and `shelfsense.demo.seed-on-startup=true`.
- Keeps `V6__create_accounts.sql` (`CHECK (role IN ('ADMIN', 'USER'))`) and all existing Flyway migrations (`V1`–`V12`) untouched.
- **Idempotency & Isolation Guarantees:**
  - Looks up `demo@shelfsense.local` by `login_identifier`. If already present, it is never overwritten (preserving any administrator disablement). When created, it receives a random 72-character BCrypt-hashed password that is never logged or exposed.
  - Never modifies existing real users or administrator accounts.
  - Seeds products, locations, inventory, adjustments, transfers, suppliers, purchase orders, goods receipts, forecasts, and replenishment recommendations only if their unique business keys (`sku`, `code`, `idempotency_key`, `transfer_number`, `po_number`, etc.) do not yet exist.
  - Maintains all PostgreSQL `CHECK` constraints and immutable `inventory_transactions` ledger invariants (`INITIAL_STOCK`, `ADJUSTMENT`, `RESERVATION_*`, `TRANSFER_OUT`/`TRANSFER_IN`, `PURCHASE_RECEIVED`).

### Ownership & Visibility Rules
- **User-Scoped Tables (`reservations`):** All seeded demo reservations have `account_id = demoAccount.id`. Ordinary `USER` accounts never see demo reservations, and the demo session gets `403 FORBIDDEN` if requesting another user's reservation ID.
- **Shared Operational Catalog (`products`, `locations`, `inventory`, `transfers`, `suppliers`, `purchase_orders`, `demand_forecasts`, `replenishment_recommendations`):** ShelfSense's relational schema models catalog and warehouse operations globally across authenticated operators rather than multi-tenant per account. Seeded demo forecasts explicitly use `source = "DEMO_SEED"` and `model_version = "demo-sample-v1"` to distinguish demonstration rows from genuine `ML_SERVICE` runs and real M5 held-out evaluation metrics (`/api/v1/forecasts/model-info`).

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
- **ML Cold Start:** If the Render ML service (`https://shelfsense-ml-api.onrender.com`) is asleep on first load, `GET /api/v1/forecasts/model-info` gracefully reports `UNAVAILABLE` while persisted `DEMO_SEED` forecasts and horizon charts remain fully explorable.
