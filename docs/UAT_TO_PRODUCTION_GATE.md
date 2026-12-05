# UAT to Production Release Gate — Jnapanam Sports Zone

This document is the operational release gate. Configuration values and deployment claims must be re-verified against the exact Northflank service and release SHA before every launch.

## Current evidence status (2026-12-05)

- Repository main: `e947b0ba348e7e829b94097ac80bc7547961f152`.
- Backend, web and mobile CI workflows exist. A recent Application CI run for PR #141 passed; this is not a substitute for a green run on the final release SHA.
- Backend tests use Testcontainers/PostgreSQL and JaCoCo gates (55% line / 35% branch at bundle level).
- SMTP, SMS OTP delivery, live Razorpay settlement/refund, production database restore and signed mobile distribution require independent provider/device evidence.
- See [Security Review & BuildPro Parity](SECURITY_REVIEW_BUILDPRO_PARITY_2026-12-05.md) for control-by-control status.

## Production configuration gate

| Setting | Required production state |
|---|---|
| `SPRING_PROFILES_ACTIVE` | `prod` or `production` |
| `JWT_SECRET` | Unique managed secret; never source-controlled/default |
| `JWT_ACCESS_MINUTES` | 1–15 (prefer 10) |
| `JWT_REFRESH_DAYS` | 1–30 |
| `PAYMENT_PROVIDER` | `razorpay`; never `mock` |
| `RAZORPAY_KEY_ID`, `RAZORPAY_KEY_SECRET`, `RAZORPAY_WEBHOOK_SECRET` | Managed secrets; distinct sandbox/live values |
| `DB_PASSWORD` | Unique managed secret; never `jnapanam_dev` |
| `CORS_ALLOWED_ORIGINS` | Exact approved HTTPS origins only; no wildcard |
| `TEST_OTP_ENABLED` | `false`; remove fixed OTP and allowed test mobile values |
| `EXPOSE_DEVELOPMENT_RESET_TOKEN` | `false` |
| SMTP/SMS provider credentials | Managed secrets; delivery and failure handling tested |
| Actuator | Health only public; details/metrics restricted |
| TLS/proxy | HTTPS end-to-end; trusted ingress peers explicit; forwarded headers sanitized |

The production startup guard on the security hardening branch enforces JWT lifetime, mock-payment/secret, test OTP/reset exposure, DB development password and CORS constraints. Merge and verify that branch before relying on these checks.

## Release sequence

1. Freeze exact release SHA; require backend, web, mobile and container CI green.
2. Review the current security register and close all P0/P1 findings with test evidence.
3. Take encrypted database backup and restore it into an isolated database; validate Flyway history and schema.
4. Apply configuration from managed secret storage; verify effective runtime values without printing secrets.
5. Verify TLS, exact CORS, edge rate limits, application readiness and restricted actuator endpoints.
6. Test email/SMS OTP, MFA, booking, membership, shop, Razorpay order/capture/refund/webhooks and reconciliation in sandbox/UAT.
7. Execute route/role/tenant/API negative tests and physical Android device tests.
8. Deploy backend then web; verify smoke tests and monitoring; distribute only a properly signed production APK/AAB.
9. Record deployment SHA, database migration version, backup ID, approver, QA evidence and rollback point.

## Stop-ship conditions

- Mock payment provider or missing/incorrect webhook secret in production.
- Development JWT/database secret, fixed test OTP or reset-token exposure enabled.
- Wildcard/non-HTTPS CORS, public actuator details, or untrusted proxy forwarding.
- Auth/session revocation, cross-customer access, payment signature/idempotency or refund reconciliation defects.
- Unscanned or publicly accessible sensitive uploads.
- Failed backup restore, critical/high unreviewed dependency/security findings, or untested rollback.

Passing source tests or a successful health check alone does not authorize production release.


## Security hardening PR continuation (2026-12-05)

The security branch now includes JWT audience validation, per-request active-user/current-role resolution, token-version revocation, refresh-token replay containment, authenticated logout-all, a PostgreSQL shared atomic authentication throttle (V63), token-version migration (V64), Cloudflare Pages security headers and Trivy filesystem scanning.

**Before deploying this branch:**
- Apply Flyway migrations V63 and V64 through the normal deployment pipeline.
- Verify `JWT_ACCESS_MINUTES=10` (the source fallback is now 10) and never configure it above 15.
- Confirm the production database role can create/read/update/delete the auth rate-limit bucket table.
- Verify auth endpoints return 429 after the configured threshold and 503 (fail closed) if the limiter table is unavailable.
- Verify logout-all and refresh-token replay invalidate both refresh sessions and already-issued access tokens.
- Expect existing access tokens without the token-version claim to be rejected after deployment; plan a controlled re-authentication window.
- Confirm Cloudflare Pages actually serves the new `public/_headers` rules on the deployed custom domain.
- Do not approve production until browser refresh-token storage is migrated from localStorage to HttpOnly Secure SameSite cookies (or an equivalent BFF), CSP is validated, and the remaining staging security checks are recorded.

The PR is not a penetration-test certification. Trivy, CodeQL and Gitleaks must all pass, and an authenticated DAST / independent security review remains a release requirement.


### Browser refresh-cookie verification
The browser now identifies itself with `X-Jnapanam-Platform: web`. Login and verified registration return the access token in JSON but set the refresh token as an HttpOnly, Secure (outside localhost), SameSite=Lax cookie scoped to `/api/v1/auth`. Refresh and logout can consume that cookie. Verify the cookie is not readable by JavaScript, is sent on credentialed same-site API calls, rotates on refresh, clears on logout/logout-all, and is never returned in the web JSON response. Native Android/iOS clients retain the JSON refresh-token contract and Expo SecureStore storage. The browser performs a one-time migration of an existing localStorage refresh token to the cookie and removes the old localStorage value.


- Configure `APP_SECURITY_TRUSTED_PROXY_CIDRS` with the exact trusted Northflank ingress/proxy CIDRs. Do not use `0.0.0.0/0` or `::/0`. The production guard now refuses to start without this setting.
- Test that a spoofed X-Forwarded-For from an untrusted peer is ignored and that the real client IP is resolved only through the trusted proxy chain.


### DAST execution
A manual OWASP ZAP baseline workflow is available at `.github/workflows/dast-zap-baseline.yml`. Run it against the HTTPS UAT/staging URL after each release candidate; do not scan production without explicit change approval. The workflow rejects non-HTTPS targets, produces an artifact report and fails on configured baseline findings. This is passive unauthenticated DAST only; it does not replace authenticated role/IDOR testing or an independent penetration test.


- Run concurrent duplicate capture and refund webhook deliveries against PostgreSQL staging. Verify row locks serialize state transitions, event IDs remain unique, fulfilment/refund notifications occur once, and mismatched amount/order/payment IDs never alter financial state.

- Verify `/actuator/health/**` is reachable for platform probes while `/actuator/env`, `/actuator/configprops`, `/actuator/metrics` and other non-health actuator routes require ADMIN/SUPER_ADMIN.

- The Cloudflare Pages `_headers` file now sends a report-only CSP baseline. Inspect browser console/reporting behavior across login, checkout, maps, image upload and admin screens; tighten external origins and move to enforced CSP only after all legitimate resources are allow-listed.

- Verify the default shared auth limit is 10 POST requests/minute per resolved client IP and that tuning AUTH_RATE_LIMIT_PER_MINUTE does not remove the lower safety floor.


### Additional security verification — browser auth and dependency remediation

- Confirm every browser `POST /api/v1/auth/**` request carries the exact configured `Origin`; missing or unapproved origins must return 403 / `WEB_AUTH_ORIGIN_REJECTED`. Verify legitimate web origin passes and mobile requests remain unaffected.
- Verify rejected browser-origin requests are correlated/audited without logging passwords, OTPs, refresh tokens, authorization headers or request bodies.
- Re-run Application CI, Docker build, CodeQL, Gitleaks and Trivy on the final PR head. The npm lockfile refresh passed `npm ci --dry-run`; this does not replace the required final Trivy result.
- Confirm Next.js and affected npm transitive dependencies resolve to the patched versions recorded in `SECURITY_REVIEW_BUILDPRO_PARITY_2026-12-05.md`.


- Upload tests must reject malformed PNG/JPEG/WebP headers, dimensions above 4096 or 16 MP, animated WebP, and oversized files; valid static images must continue to upload. Confirm public profile-photo and event-image responses include `X-Content-Type-Options: nosniff`. Malware scanning and full decode/re-encode are not claimed as implemented and require a separate decision before broad untrusted uploads.


- Verify MFA brute-force protection: five incorrect codes consume a challenge, failed-attempt counters persist, parallel verification requests serialize, and resend requests are blocked for 60 seconds per account. Confirm V65 is applied before rollout.
