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
