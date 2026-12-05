# Jnapanam Security Review & BuildPro Parity Plan

**Review date:** 2026-12-05  
**Reviewed ref:** `main` at `e947b0ba348e7e829b94097ac80bc7547961f152`  
**Implementation branch:** `security/buildpro-parity-hardening-20261205`  
**Review type:** repository/source and CI metadata review. This is not a penetration test, production infrastructure inspection, database audit, or security certification.

## Development status snapshot

The repository contains substantial application functionality and security foundations. The backend Maven build is configured with JaCoCo thresholds of 55% line and 35% branch coverage; web and mobile CI run build/type/test checks. A recent Application CI run for PR #141 completed successfully, but that is a PR-head run, not proof that every main-branch release gate or production control is green. The repository's current main head is the SHA above. The earlier November security review is historical and must not be treated as a current certification.

**Requirement completion percentage: not yet defensibly measurable.** There is no single approved, traceable requirements baseline with weighted acceptance criteria and evidence for every BE/web/mobile/integration requirement. A percentage such as 98% would therefore be misleading. The security work below is tracked independently by implementation status and release evidence.

## Executive summary

Already present in source:
- BCrypt password hashing (cost 12), stateless JWT resource-server validation, method security, CORS allow-list configuration and public/private route separation.
- Production rejection of the known source-controlled JWT signing key.
- 60-minute default access-token lifetime, hashed refresh-token persistence, refresh-token expiry/revocation fields and device metadata.
- Login/password reset rate limiting using the socket peer address rather than trusting caller-supplied X-Forwarded-For. The limiter is in-process and explicitly not distributed.
- Fixed test OTP is disabled by default; test profile enables it only for automated tests.
- Payment webhook endpoint requires Razorpay event ID/signature headers; webhook event metadata is persisted with a unique provider event ID and payload hash. Payment lifecycle tests exist.
- Backend/web/mobile CI workflows and backend JaCoCo report/check.

## BuildPro parity comparison

| Security control | BuildPro hardening baseline | Jnapanam source status | Remaining action |
|---|---|---|---|
| JWT issuer + audience | Implemented | Issuer is present; explicit audience validation not observed in reviewed Jnapanam token code | Add audience claim/validator and negative tests |
| Short access token | 10-minute default, bounded | 60-minute default | Reduce to 10–15 minutes; validate maximum in prod |
| Immediate access-token revocation | User token version + DB-authoritative account/role checks | Not observed in reviewed Jnapanam user/token model | Add token version, current active/role check and reset/role-change revocation |
| Refresh-token lifecycle | Hashed storage, rotation/replay protection, revocation | Hash helper and revocation fields exist; full rotation/replay guarantees need tests and code trace | Test concurrent refresh, reuse detection, logout-all, password-reset invalidation |
| Distributed auth throttling | Atomic PostgreSQL buckets | In-memory map per application instance | Replace with atomic DB-backed limiter; keep edge/WAF limits |
| Proxy trust | Explicit trusted proxy handling | Caller X-Forwarded-For ignored; remoteAddr may be ingress address | Configure trusted proxy chain and edge/WAF policy; test multi-replica behavior |
| File upload security | Signature, length, ownership, ClamAV fail-closed | Multipart limits exist; full signature/ownership/malware scan not established by this review | Inventory every upload path; enforce content signatures, authorization, private storage and malware scan |
| Browser token storage | BuildPro review identifies localStorage as open | Exact web auth storage path not yet verified in this pass | Verify web storage and migrate to HttpOnly Secure SameSite cookies/BFF if bearer tokens are in localStorage |
| CORS/security headers | Exact HTTPS production origins, security headers/CSP/HSTS | Configurable origins; wildcard/HTTP production enforcement not established | Fail-fast prod validation; add CSP/HSTS/frame/nosniff/referrer policy at app/edge |
| Secrets/config | Production validation, separate encryption key | Known JWT default rejected; mock payment and dev DB defaults remain in shared config | Fail-fast prod guard for managed DB/JWT/payment secrets, OTP flags and HTTPS CORS |
| Payment/webhooks | Signed webhook, idempotency and lifecycle validation | Signature headers and event dedupe metadata present | Validate raw-body signature path, event replay, amount/order binding, secret rotation and reconciliation |
| CI supply-chain security | Security hardening includes security regression tooling | Main workflow lacks an evidenced dedicated SAST/SCA/secret scan gate in this review | Add/enable secret scan, dependency audit, SAST and container scan; retain artifacts/results |
| Audit/logging | Redaction and audit expectations | Correlation/audit work exists; comprehensive redaction not verified | Assert no OTP/JWT/password/payment secrets/PII in logs and traces |
| Actuator/API docs | Restricted actuator and API docs | Swagger admin-only; health endpoints public | Confirm all non-health actuator endpoints and metrics are role/network restricted |

## Remediation committed in this branch

- Add a production startup gate that refuses the mock payment provider, missing Razorpay credentials/webhook secret, development JWT secret, access-token lifetime above 15 minutes, refresh-token lifetime above 30 days, fixed test OTP, development reset-token exposure, default development DB password, and wildcard/non-HTTPS CORS origins.
- Add focused unit tests for valid and invalid production configuration combinations.
- Add this review and update the UAT/production gate and operations runbook.

These changes are source-level controls. CI must run on this branch before merge. The guard deliberately does not create or rotate secrets; operators must provision managed secrets.

## Security release checklist

### Must pass before production
- [ ] Production profile starts with managed JWT secret (unique, randomly generated, >= 256 bits), <=15-minute access token and <=30-day refresh lifetime.
- [ ] Production startup rejects mock payments, missing Razorpay key ID/secret/webhook secret, development DB password, fixed OTP/reset-token exposure and non-HTTPS/wildcard CORS.
- [ ] Exact deployed HTTPS origins and trusted ingress peer addresses are configured.
- [ ] Edge/WAF and shared DB rate limits protect login, registration OTP, MFA, resend, forgot/reset password and refresh endpoints.
- [ ] JWT issuer/audience validation, account-active/role revalidation and token-version revocation are implemented and negative-tested.
- [ ] Refresh-token rotation, replay detection, logout and password-reset revocation are tested.
- [ ] Razorpay raw-body HMAC verification, event ID dedupe, amount/order binding, replay handling and reconciliation pass sandbox and controlled live tests.
- [ ] Upload paths have authorization/ownership, size limits, signature validation, malware scanning and private object storage; scanner outage fails closed for sensitive documents.
- [ ] Browser auth storage, XSS defenses, CSP, HSTS, clickjacking, MIME sniffing and referrer policy are verified.
- [ ] Logs redact passwords, OTPs, tokens, secrets, authorization headers, presigned URLs, payment data and sensitive customer records.
- [ ] SAST, SCA, secret scan, container scan, DAST and independent penetration test have recorded results.
- [ ] Encrypted backup and restore rehearsal, incident response, key rotation and rollback are documented and exercised.
- [ ] External QA completes role/tenant/IDOR, auth abuse, payment, upload, mobile storage/network and API negative tests.

## QA security regression matrix

| ID | Scenario | Expected |
|---|---|---|
| SEC-QA-01 | Anonymous request to protected endpoint | 401 structured error; no sensitive detail |
| SEC-QA-02 | Authenticated user with wrong role | 403; no cross-role data leakage |
| SEC-QA-03 | Expired, tampered, wrong issuer/audience JWT | 401 |
| SEC-QA-04 | Disable user or remove role, replay existing JWT | Rejected on next request after revocation implementation |
| SEC-QA-05 | Password reset then replay old access/refresh tokens | Both rejected |
| SEC-QA-06 | Replay rotated refresh token or concurrent refresh | Replay rejected; at most one valid successor |
| SEC-QA-07 | Spoof X-Forwarded-For | Cannot bypass rate limit |
| SEC-QA-08 | Attack across multiple backend replicas | Shared limit/edge WAF enforces configured threshold |
| SEC-QA-09 | Test OTP enabled or dev reset exposure in production | Startup fails |
| SEC-QA-10 | Mock provider/missing Razorpay secrets in production | Startup fails |
| SEC-QA-11 | Invalid signature, duplicate event, altered amount/order webhook | Rejected or safely idempotent; no duplicate fulfillment |
| SEC-QA-12 | Cross-customer document/profile upload/download | 403/404 owner-safe; no data exposure |
| SEC-QA-13 | MIME spoof, oversized, malformed or malware fixture | Rejected; never published/available |
| SEC-QA-14 | Wildcard, HTTP or unapproved CORS origin | Browser request blocked; prod startup rejects invalid config |
| SEC-QA-15 | Non-admin actuator/Swagger access | 403/404; health-only public |
| SEC-QA-16 | Inspect application, proxy and crash logs | No credentials, OTPs, JWTs, secrets or sensitive payloads |
| SEC-QA-17 | Android backup, rooted-device and local-storage inspection | No plaintext long-lived credentials; secure storage used |
| SEC-QA-18 | TLS interception / invalid certificate / cleartext HTTP | Requests fail; no cleartext credentials |
| SEC-QA-19 | Dependency with known critical/high CVE | CI blocks or creates explicit reviewed exception |
| SEC-QA-20 | Backup restore and key rotation drill | Recoverable data; old key/session invalidation understood |

## Release decision

**Not security-certified / not approved for unrestricted production based on this source review.** The production guard and tests in this branch are an initial hardening slice. Distributed rate limiting, token versioning/current-role checks, issuer/audience validation, browser storage, secure upload scanning, full webhook verification evidence, security scanning and external penetration testing remain open until implemented and evidenced.

Every closure requires: owner, code commit, automated test, CI run, staging evidence and independent QA retest. Do not mark a control closed solely because documentation exists.


## Follow-up source audit — 2026-12-05

A second source inspection confirmed that refresh tokens are already stored as SHA-256 hashes, have expiry/revocation timestamps, and are selected under a pessimistic database write lock during refresh. Device-signature hashes are also supported. This is a useful baseline; it is not sufficient evidence of refresh-token family replay containment, logout-all-devices, or password-reset invalidation. Those remain open until the corresponding lifecycle tests and implementation are verified.

The current authentication throttling filter is process-local and uses the servlet remote address. It does not trust caller-supplied X-Forwarded-For, which is preferable to blindly trusting that header, but a multi-replica deployment still needs an edge or shared-store limiter. Current web configuration inspected in this pass does not establish a Content Security Policy or a complete security-header policy. Mobile session code persists the refresh token through the app storage abstraction; the exact native storage backend and Android backup exclusions must be verified before declaring secure-at-rest storage closed.

The webhook controller requires Razorpay event ID and signature headers and passes the body to the payment service. Controller-level inspection alone does not prove raw-byte signature verification, amount/order binding, or safe replay behavior; service implementation and sandbox evidence remain required.

### Verified vs. pending from this pass
- [x] Refresh token values are hashed at rest; single-token refresh lookup uses a pessimistic write lock.
- [x] Device signature binding is supported for refresh tokens.
- [x] Auth rate limiting does not accept arbitrary caller-provided X-Forwarded-For as identity.
- [ ] Refresh token family replay containment and session-wide revocation.
- [ ] Shared/distributed rate limiting for multiple replicas and all OTP/MFA endpoints.
- [ ] Native mobile secure-storage backend and backup exclusion verification.
- [ ] Browser CSP and complete response-header policy.
- [ ] End-to-end Razorpay signature, order/amount binding and replay tests.
- [ ] File upload authorization, content-signature and malware scanning evidence.

This is a source review update, not a claim that the open controls have been implemented or that a penetration test has been completed.


## Implemented hardening additions — PR continuation

The following implementation slices have now been added to this PR branch. They are pending the latest CI run and staging verification; do not mark them production-verified until those gates pass.

- JWTs now carry the expected API audience and the decoder validates issuer, timestamps and audience.
- Each authenticated API request resolves the JWT subject against the current user record, rejects missing/inactive accounts, and derives authorities from current database roles rather than stale JWT role claims.
- A persisted user token version is included in newly issued access tokens. Password changes, account status changes, role changes, logout-all and detected refresh-token replay increment that version; the next request rejects stale access tokens.
- Reuse of a revoked/rotated refresh token revokes all remaining refresh sessions for that account. An authenticated `POST /api/v1/auth/logout-all` endpoint revokes refresh sessions and invalidates access tokens.
- Authentication throttling now uses a PostgreSQL atomic upsert bucket shared by backend replicas. It covers POST routes under `/api/v1/auth/**`, excluding logout endpoints, ignores caller-supplied forwarding headers, and fails closed with 503 if the limiter table is unavailable. Migration: V63.
- Migration V64 adds `users.token_version`.
- Cloudflare Pages response headers now include HSTS, MIME sniffing protection, clickjacking protection, referrer policy, permissions policy, COOP and CORP. The policy preserves same-origin camera access and payment popups.
- Trivy filesystem dependency/configuration scanning has been added alongside CodeQL and Gitleaks.

### Evidence and remaining boundaries

New automated tests cover current-role lookup, inactive accounts, token-version invalidation, expected JWT audience, refresh-token replay containment, logout-all, shared auth throttling across endpoint changes, spoofed X-Forwarded-For and fail-closed limiter-store failure. These tests still require a green backend CI run.

The existing profile-photo endpoint already limits size to 5 MB, checks JPG/PNG/WebP magic bytes and stores bytes in PostgreSQL. It does not yet demonstrate malware scanning or image re-encoding, and other upload paths require separate review.

The Razorpay service already verifies webhook HMAC before deduplication, stores a unique provider event ID, binds captured payment amount/currency/order, and routes late or duplicate captures to reconciliation. The existing webhook lifecycle tests cover several replay and mismatch cases. Full staging evidence and concurrency testing are still required.

Web refresh-token storage has now been changed to HttpOnly, Secure (non-localhost), SameSite=Lax cookies for browser clients. Native clients continue to receive refresh tokens in JSON and persist them through the existing Expo SecureStore implementation. A one-time legacy localStorage token is submitted to the refresh endpoint and exchanged for the cookie, then removed from localStorage. CI and cross-origin production browser verification are still pending. CSP is in report-only mode and must be tuned before enforcement; edge/WAF controls and per-account/device OTP abuse controls need staging tuning; container scanning and authenticated DAST need green CI/staging evidence; independent penetration testing remains mandatory. The source default is now 10 minutes. Keep `JWT_ACCESS_MINUTES` at 10 in production and never above 15; the production guard rejects values outside 1–15.


The shared auth limiter now resolves client IPs through `TrustedClientAddressResolver`: X-Forwarded-For is used only when the immediate peer belongs to an explicitly configured trusted ingress CIDR. CIDRs are validated and overly broad ranges are rejected. In production the startup guard requires `APP_SECURITY_TRUSTED_PROXY_CIDRS`; without it, the service will not start under the production profile. Configure only the actual Northflank ingress/proxy ranges, and confirm the ingress overwrites/appends the forwarding chain correctly.


Razorpay webhook fulfillment now takes pessimistic database row locks for the matched provider order and refund before applying capture/refund state transitions. This serializes concurrent event deliveries for the same financial object and reduces double-fulfilment/double-refund notification races. CI and PostgreSQL concurrency tests remain required before closing this control.

Non-health actuator endpoints are now restricted to ADMIN/SUPER_ADMIN; only health/liveness/readiness endpoints remain public. Swagger/OpenAPI endpoints remain administrator-only.


## Follow-up remediation — 2026-12-05 (CI findings and browser CSRF)

The next-head CI run exposed two source compilation issues and one JWT converter test-fixture issue. These were corrected:
- Use the portable numeric HTTP status value 429 for throttling responses.
- Read `tokenVersion` as a typed numeric JWT claim and reject missing/non-numeric/mismatched values.
- Include the token-version claim in converter test fixtures, including the stale-version rejection case.

A further browser-session control was added: `WebAuthOriginFilter` requires the `Origin` header on browser-auth requests (`X-Jnapanam-Platform: web`) to match an exact configured `app.cors.allowed-origins` entry. Missing or untrusted origins receive HTTP 403 with `WEB_AUTH_ORIGIN_REJECTED`. This protects cookie-backed auth routes from same-site sibling-subdomain CSRF that SameSite=Lax alone does not prevent. Native clients and CORS preflight are not subject to this browser-only check. Request telemetry is ordered ahead of the origin guard so rejected requests can be correlated and audited without recording credentials or request bodies.

### Dependency remediation

The Trivy scan of the earlier PR head found high/critical npm advisories. The lockfiles now pin patched versions for the affected production dependency trees:
- Web: Next.js 16.4.1, fast-uri 3.1.7, nanoid 3.3.18, PostCSS 8.5.18, sharp 0.35.5 and source-map-js 1.2.2.
- Mobile: brace-expansion 5.0.11, compression 1.8.2, cross-spawn 7.1.0, decode-uri-component 0.5.1, js-yaml 4.3.2, node-forge 1.4.1, shell-quote 1.11.0, source-map-js 1.2.2 and ws 7.5.14 for the v7 dependency branch.
- Web development transitive dependencies also pin patched brace-expansion, cross-spawn and js-yaml versions.

The dependency-refresh workflow regenerated the package lockfiles and ran npm CI dry-run validation successfully. The backend BOM now overrides Spring Boot 4.1.1's vulnerable Tomcat 11.0.24, Jackson 2.21.5 and Jackson 3.1.5 with patched Tomcat 11.0.25, Jackson 2.21.7 and Jackson 3.1.7; the Docker image scan must confirm the resolved runtime artifacts are clean. This is not a substitute for a fresh Trivy scan on the final PR head; the scan must be green before merge.

### Validation status

The browser Origin filter has focused tests for missing/untrusted origins, allowed origins, native-client bypass and OPTIONS preflight. Backend, Docker, CodeQL and Trivy validation must be checked against the final PR head after all commits; cancelled/superseded runs are not evidence of success.

Remaining operator/release gates are unchanged: configure exact Northflank trusted proxy CIDRs; apply Flyway V63/V64; use a same-site HTTPS API hostname; verify browser cookie/Origin behavior and payment concurrency in PostgreSQL staging; run ZAP and authenticated IDOR/role tests; review CSP reports; and obtain independent penetration-test evidence. No merge or production deployment is authorized by source changes alone.


### Raster upload hardening

Profile-photo and event-image uploads now validate image container headers and declared dimensions before database persistence. The validator caps width and height at 4096 pixels and total pixels at 16,777,216, checks PNG IHDR length and JPEG frame headers, validates WebP RIFF/chunk boundaries and dimensions, and rejects animated WebP. Existing file-size ceilings and magic-byte checks remain. Public profile-photo responses now include `X-Content-Type-Options: nosniff`; event images already set this header.

This is a bounded-header validation control, not malware scanning or full decode/re-encode. Those remain release follow-ups if the product requires arbitrary user-supplied images at scale; keep strict size/pixel limits and monitor storage/decoder behavior.


### MFA challenge abuse controls

MFA challenge rows are now locked during verification. A persistent per-challenge counter allows at most five incorrect code attempts; the fifth failure consumes the challenge, and the failed-attempt update is configured to commit rather than roll back with the authentication error. Re-sending a challenge is subject to a 60-second per-account cooldown. Migration V65 adds the counter and challenge-send timestamp. These controls complement the shared per-IP authentication throttle; staging must verify concurrent attempts and challenge reissue behavior.
