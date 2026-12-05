# Production operations runbook — Jnapanam Sports Zone

## Required production configuration

Use managed secrets for JWT signing, PostgreSQL, Razorpay, SMTP, SMS and any external provider. Never commit credentials or print secret values in deployment logs. Run only with `SPRING_PROFILES_ACTIVE=prod` (or `production`) after the production configuration guard is merged and verified.

Required controls:
- Unique JWT secret (at least 256 bits), access token 10 minutes preferred (maximum 15), refresh lifetime maximum 30 days.
- Razorpay provider only, with key ID, key secret and webhook secret configured from the correct environment.
- Unique database password; exact HTTPS CORS origins; no wildcard.
- Fixed test OTP and development reset-token exposure disabled.
- Health details and all non-health actuator endpoints restricted.
- Trusted proxy addresses explicitly configured; edge/WAF rate limits enabled for login, OTP, MFA and password reset.
- Do not enable live recurring mandates/refunds until provider permissions, webhook delivery and ledger reconciliation have been verified.

## Monitoring and alerting

Probe readiness and liveness separately. Alert on repeated health failures, elevated 5xx/429 rates, auth abuse, DB pool exhaustion, payment webhook signature failures/retries, uncertain refunds, OTP/email/SMS delivery failures, backup failures and dependency/security alerts.

Log correlation ID, route template, method, status, duration and safe error class. Never log passwords, OTPs, access/refresh tokens, Authorization headers, signing/provider secrets, payment card data, customer document contents or presigned URLs. Restrict log access and define retention.

## Database backups

Run an encrypted logical backup at least daily and before every production migration:
```bash
pg_dump --format=custom --no-owner --dbname="$DB_URL" --file="jnapanam-$(date +%Y%m%d-%H%M).dump"
```

Store encrypted backups off-host with least-privilege access and retention policy. Test restoration monthly and after material schema changes:
```bash
pg_restore --clean --if-exists --no-owner --dbname="$RESTORE_DB_URL" jnapanam-YYYYMMDD-HHMM.dump
```

## Deployment gate

1. Exact release SHA has green backend, web, mobile and container CI.
2. Security review register has no open P0/P1 issues.
3. Backup and restore rehearsal completed; Flyway migration validated on restored/staging DB.
4. Production startup guard passes without exposing secret values.
5. HTTPS, CORS, rate limits, actuator access and health checks verified.
6. OTP/MFA, booking, membership, payment capture/refund/webhook and notification smoke tests pass.
7. Record deployment SHA, migration version, backup ID, approver, monitoring links and rollback SHA.

## Incident response

1. Triage severity and preserve relevant audit/correlation IDs.
2. Revoke affected user sessions; rotate JWT/provider/database credentials as appropriate.
3. Disable compromised integration keys and suspend payment/OTP flows if integrity is uncertain.
4. Preserve forensic logs without copying secrets or customer payloads into tickets.
5. Restore only from verified clean backups; validate payment and booking reconciliation.
6. Record timeline, impact, containment, recovery and follow-up actions.

## Rollback

Application rollback uses the previous known-good image/SHA. Database migrations are forward-only unless the migration explicitly documents a safe rollback; restore from the pre-deployment backup when a forward fix is unsafe. Confirm booking/payment reconciliation after rollback.

## Automated backup job

Schedule `scripts/production-backup.sh` daily with DB_URL and credentials injected as secrets. Retain at least 14 days, copy to durable off-host/object storage and perform monthly restore rehearsals.


## Authentication hardening rollout notes

- Apply Flyway V63 (shared auth rate-limit buckets) and V64 (user token version) before routing traffic to the new application revision.
- The source default is 10 minutes. Keep `JWT_ACCESS_MINUTES=10`; values above 15 are rejected by the production guard.
- Verify the database account can maintain `auth_rate_limit_buckets`. Auth requests fail closed with HTTP 503 if the shared limiter cannot be updated.
- Watch for `AUTH_RATE_LIMITED` (429) and `AUTH_LIMITER_UNAVAILABLE` (503) rates after rollout.
- Existing access tokens without `tokenVersion` will be rejected; communicate that users may need to sign in again.
- Refresh-token reuse revokes all sessions and increments the account token version. Treat this as a possible credential compromise and ask the user to re-authenticate on trusted devices.
- The new logout-all endpoint requires a valid bearer token and revokes all refresh sessions plus current access tokens.
- Confirm the Cloudflare Pages `_headers` file is present in the deployed output and test HSTS, X-Frame-Options, nosniff, referrer and permissions policies from the public site.


## Browser session cookie operations

Browser clients send `X-Jnapanam-Platform: web`; their refresh token is delivered only as an HttpOnly Secure SameSite=Lax cookie scoped to `/api/v1/auth`. Keep the frontend and API on the same registrable domain (for example, `jnapanam.in` and `api.jnapanam.in`) so SameSite=Lax works without weakening the cookie to SameSite=None. The web client sends credentialed requests and does not persist refresh tokens in localStorage. Native clients are not classified as web and continue using the JSON refresh-token response with Expo SecureStore.

After deployment, verify browser login, reload/session restore, token rotation, logout, logout-all and legacy-token migration on the real HTTPS domain. Do not change the cookie to non-HttpOnly or SameSite=None to work around CORS; configure exact CORS origins and credentials instead.


## Trusted ingress address configuration

Set `APP_SECURITY_TRUSTED_PROXY_CIDRS` to the narrow, current CIDR ranges of the Northflank ingress peers that connect to the backend. Never use world-wide CIDRs. The application ignores X-Forwarded-For unless the immediate peer is trusted, then walks the forwarded chain from the right. Confirm the ingress sanitizes/appends X-Forwarded-For before enabling the production profile; missing configuration intentionally blocks startup.

The shared auth limiter defaults to 10 POST attempts per minute per resolved client IP across auth/OTP/MFA/password endpoints (AUTH_RATE_LIMIT_PER_MINUTE can tune it). Standard logout remains available when throttled; logout-all is throttled.


## Browser auth origin / CSRF control

For browser requests marked `X-Jnapanam-Platform: web`, every `/api/v1/auth/**` request must carry an `Origin` that exactly matches one of `CORS_ALLOWED_ORIGINS`. The backend returns 403 (`WEB_AUTH_ORIGIN_REJECTED`) for a missing or unapproved origin. Keep the web app origin explicit; do not use wildcard CORS. Native clients use their existing secure token-storage flow and are not subject to this browser-only Origin filter. Validate login, OTP verification, refresh, logout and logout-all on the deployed HTTPS domains.

## Dependency remediation

The security branch updates the web and mobile npm lockfiles to patched dependency versions and overrides vulnerable backend Jackson 2/Jackson 3/Tomcat BOM versions. Confirm the resolved packaged JAR versions with the final Trivy image scan. Run the final Trivy filesystem scan and verify the final lockfile versions before release. The lockfile refresh automation is scoped to the security branch and must not be used to bypass dependency review or the CI quality gates.


## Image upload constraints

Profile photos remain limited to 5 MB and event images to 2 MB. Both endpoints validate file signatures and image headers; dimensions are capped at 4096 × 4096 and 16,777,216 total pixels, and animated WebP is rejected. Keep these limits in place. Public image responses must retain `X-Content-Type-Options: nosniff`. Current validation does not include malware scanning or full decode/re-encode.


- Apply Flyway V63 (shared auth rate-limit buckets), V64 (user token version), and V65 (MFA attempt/resend limits) before routing traffic to the new application revision.
