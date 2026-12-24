# Rentador Backend — Resume Notes

_Last updated: 2026-12-24 (rebranded from Matador → Rentador; on-disk folder still `matador_be`). Companion file: `matador_fe/docs/RESUME.md`._

This is a "pick up tomorrow" brief for `matador_be` (Spring Boot 3.3.5 modular
monolith, Java 21, Gradle, Spring Modulith). It captures **what works**, **what's
left (external integrations)**, and the **gotchas** that will bite if forgotten.

---

## 1. Current state — what's done & verified

The full dev rental loop runs end-to-end on seed data:

- **Auth**: customer JWT (bearer) + admin session-cookie/CSRF chains.
- **Browse → quote → book → deposit hold → confirm → live trip → end trip → completed.**
- **Admin operations surface**: dispatch (assign-vehicle → activate → cancel),
  fleet CRUD, vehicle-class CRUD, incidents, customers (suspend/reactivate/
  deactivate), trip close, and all "Group B" screens — rates, promos, ledger,
  staff, inspections.
- **Security hardening**: prod fail-fast secret validation, SPA CSRF fix,
  same-origin requirement documented.

### Security chains (`shared/security/SecurityConfig.java`)
- **webhook chain** — CSRF off (Stripe/Smartcar signature-verified instead).
- **customer chain** — JWT bearer, CSRF off, CORS on.
- **admin chain** — session cookie + CSRF (`CookieCsrfTokenRepository` +
  `SpaCsrfTokenRequestHandler` + eager `CsrfCookieFilter`), CORS on.
- **public chain** — denyAll fallback.

### Dev seeders (all `@Profile("dev")`)
- `VehicleSeeder` — 50 vehicles (30 Economy / 10 SUV / 5 Luxury / 5 EV), all
  Triangle zone, 5 class-accurate photos each (slot 0 = primary).
- `StaffUserSeeder` — `admin@rentador.local` / `matador-dev-admin` (ADMIN).
- `CustomerSeeder` — `customer@rentador.local` / `MatadorDev123!` (VERIFIED+ACTIVE).
- `PaymentMethodSeeder` — mock Visa ••4242.
- `DevBookingAutoActivator` — `@Scheduled(PT10S)` poller; ~30s after confirm it
  assigns a vehicle + activates the CONFIRMED booking → IN_PROGRESS trip. **This
  is dev-only; in prod staff dispatch via the admin UI (no auto-dispatcher).**

### Prod provisioning (all `@Profile("prod")`)
- `StaffUserBootstrap` — creates ONE admin from `RENTADOR_BOOTSTRAP_ADMIN_EMAIL`/
  `_PASSWORD` if the staff table is empty (non-fatal warn if unset).
- `ProductionSecretsValidator` — `InitializingBean` aggregating ~15 required
  secrets; throws to abort startup if any are missing.
- JWT key + field-cipher providers fail-fast if keys absent.

### Rebrand note (2026-12-24)
The full `com.matador.*` → `com.rentador.*` rename landed in one coordinated BE+FE
pass: Java package namespace (~228 files), config keys (`rentador.*`), env var
prefixes (`RENTADOR_*`), Gradle group + project name (`rentador-backend`),
docker-compose container/DB/user names (`rentador-postgres`, `rentador-mailpit`,
DB `rentador`), OpenAPI metadata, seed emails (`*@rentador.local`), and error
docs. **Dev user passwords were intentionally left unchanged** (`matador-dev-admin`,
`MatadorDev123!`). The on-disk folder `matador_be/` was not renamed. `./gradlew
check` (Modulith + all tests) passes against the new namespace.

---

## 2. What's left — external integrations only

These are the only remaining items for launch. Tackle each in its own focused
session. **Priority order** (Stripe is the #1 blocker):

| # | Integration | BE work | Env keys (`application.yml`) |
|---|-------------|---------|------------------------------|
| 1 | **Stripe payments** | Replace mock gateway with real Stripe SDK calls (PaymentIntent for deposit hold/capture/refund); wire the webhook controller signature verification. Dev currently uses a mock gateway. | `rentador.stripe.secret-key`, `rentador.stripe.webhook-secret` |
| 2 | **Mapbox** | Geocoding / distance for delivery location (if BE-side; may be FE-only token). | (token likely FE) |
| 3 | **Cloudflare R2 storage** | Presigned upload for inspection photos; **trip CLOSED depends on inspection photo upload**. | `rentador.storage.r2-*` |
| 4 | **Stripe Identity** | `StripeIdentityWebhookController` — prod now **fails closed** (was: unauth mock VERIFIED accepted when secret blank). Wire real verification session + webhook. | `rentador.stripe.identity-webhook-secret` |
| 5 | **Postmark / Twilio** | Transactional email + SMS (currently Mailpit for dev). | `rentador.postmark.*`, `rentador.twilio.*` |
| 6 | **Prod Postgres + deploy** | Real DB; **admin SPA must be served same-origin with API** (see gotcha #3). | `SPRING_DATASOURCE_*` |

**Also deferred (pre-launch strategy, see PO discussion 2026-12-24):** commercial
fleet partner onboarding — new `fleet-partner/` and `payout/` Modulith modules,
`Vehicle.fleetPartnerId`, Stripe Connect Standard, COI storage on R2, admin review
queue. Phased plan: concierge (admin-only, 2-3 weeks) → MVP (automated statements
+ Connect, 4-6 weeks) → portal (`partner-web`, 8-10 weeks). Peer-host marketplace
comes AFTER an insurance underwriter is signed.

---

## 3. Gotchas (read before editing)

1. **snake_case wire vs camelCase spec.** Jackson global `SNAKE_CASE` strategy →
   BE serializes/expects snake_case JSON (`first_name`, `vehicle_id`). OpenAPI
   schemas are camelCase; the FE bridges via a case interceptor. When testing BE
   directly (curl), use **snake_case** bodies — but note query params are
   camelCase (`pickupAt`, `pickupLat`) because `@RequestParam` names are not
   touched by the case interceptor.

2. **springdoc media-type.** `springdoc.default-produces-media-type:
   application/json` is REQUIRED — without it springdoc emits `*/*` which makes
   ng-openapi-gen generate `responseType:'blob'` and silently breaks FE parsing.

3. **Admin must be served SAME-ORIGIN with the API.** JS can't read a
   cross-origin `XSRF-TOKEN` cookie → CSRF header never attaches → 403. Dev uses
   an ng-serve proxy + `cookieDomainRewrite`. Prod must reverse-proxy `/api` on
   one domain. Do NOT point prod admin at a separate cross-origin API host.

4. **Stable operationIds.** Backend operations without an explicit `operationId`
   get index-named by ng-openapi-gen (`list6`, `create4`…). **Adding endpoints
   renumbers these and silently breaks existing FE consumers** (compiles, but
   points at the wrong fn). After ANY new endpoint: regen client, rebuild BOTH
   apps, re-verify runtime. Long-term fix: give all operations explicit
   `operationId`s.

5. **Modulith verification.** `./gradlew check` runs Modulith module-boundary
   verification + tests (Testcontainers). Cross-module access must go through
   published APIs / events, not internal packages.

6. **Rates are immutable versioned snapshots.** `PATCH /rates/{id}` only expires
   (sets `effectiveTo`); to change a price you create a NEW rate.

7. **`npm run api:generate` reads from local `openapi.json`.** It does NOT fetch
   from the live BE. After BE contract changes, refresh the spec first:
   `curl -s http://localhost:8080/v3/api-docs -o openapi.json`, then regen.

---

## 4. Run commands (dev)

```bash
# Infra (from matador_be where docker-compose.yml lives)
docker compose up -d postgres mailpit

# Backend (dev profile, port 8080)
./gradlew bootRun --args='--spring.profiles.active=dev'

# Verify
curl http://localhost:8080/actuator/health   # expect UP
```

**Dev logins:**
- Customer — `customer@rentador.local` / `MatadorDev123!`
- Admin — `admin@rentador.local` / `matador-dev-admin`

**Health gotcha:** health is DOWN (503) if Mailpit isn't running — start it.

**Containers:** `rentador-postgres` (DB `rentador`, user `rentador`, password
`rentador`), `rentador-mailpit`.

---

## 5. Suggested first move tomorrow

Stripe payments (#1). Open a focused session, get test+secret keys, replace the
mock gateway, and verify deposit hold/capture/refund end-to-end against the
existing booking flow. Everything downstream of payment already works on the mock.
