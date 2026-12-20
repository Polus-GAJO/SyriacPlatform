# MO.6.3E.2 — R2 sandbox grant issuer (local only)

This is the author-only Cloudflare Worker module for the already approved
370 sandbox artifact. It does not contain, upload, fetch or publish the
archive or catalog. It has no production route, store account, purchase
integration or Android integration. No deployment configuration is supplied
in this checkpoint, deliberately: obtain author approval before creating
or deploying a Worker or setting live secrets.

## Local verification

From the repository root, use Node.js 22+ (tested with 24.24.0):

```powershell
node --test workers/r2-sandbox-grants/worker.test.mjs
```

No npm install, network access, real cloud credentials, or local media
files are required. The test checks the exact approved anchor in
`tools/R2SandboxOccasion370.json`, the public AWS signature vector and
an independent Node HMAC calculation. Only simulated HTTP requests
are made to the handler; the actual Workers runtime and R2 response
remain untested by this suite.

## Request and response contract (schema 1)

HTTPS POST /v1/download-grants, Content-Type application/json (UTF-8).
Authorization: Bearer plus a temporary operator-provisioned random
32-byte value encoded as 64 lowercase hex characters. This is not an
account or purchase receipt. Never put it in the request URL, build,
repository, logs or screenshots. The service compares the SHA-256
digest of this ASCII/UTF-8 encoded token to its configured digest.

The request is an object with exactly these fields:
- schemaVersion: 1 (integer).
- target: the exact RemoteOccasionDownloadTarget shape from the shared
  Kotlin contract: channel SANDBOX, catalogSequence 2, revision with
  packageId, occasionId, contentVersion (from the anchor), entitlementId
  sandbox-preview-370, releaseNumber 1, archiveSha256 (from the anchor).

Unknown, duplicate and mismatching fields are denied. The Worker derives
the object key/bucket from its independent pinned allowlist, NEVER from
the client. A client claim of payment or entitlement is not trusted;
only the pinned AVAILABLE/FREE sandbox target can receive a grant.
The body is limited to 2048 bytes, including streaming bodies without
Content-Length. Do not send compressed request bodies.

A successful 200 JSON response contains schemaVersion, the unchanged
authorized target, url (an HTTPS presigned GET to the exact S3 object),
expiresAt (UTC ISO 8601 string) and expiresInSeconds (300).
A client must match the returned target against its authenticated local
selection and retain the existing exact-host/path and full archive,
content and installation checks. The 300-second expiry limits URL use,
not already installed content; R2 URLs remain reusable bearer
capabilities during their validity, not one-time server tickets.

Failure JSON contains schemaVersion and an error code only:
404 NOT_FOUND, 405 METHOD_NOT_ALLOWED, 503 SANDBOX_UNAVAILABLE,
401 UNAUTHORIZED, 415 UNSUPPORTED_MEDIA_TYPE, 400 INVALID_REQUEST,
413 REQUEST_TOO_LARGE, or 403 TARGET_NOT_ALLOWED.
There is no caching, redirect, CORS access, request/secret logging or
exception detail in the code. Do not log response bodies or URLs in clients.

## Configuration — only after author explicitly approves deployment

| Name | Type / purpose |
|---|---|
| SANDBOX_ENABLED | Nonsecret configuration, exact string true to enable; otherwise fail closed |
| R2_ACCOUNT_ID | Nonsecret, 32 lowercase hex characters, the intended sandbox R2 account |
| R2_ACCESS_KEY_ID | Secret, separate dedicated R2 S3 access key, Object Read only on the sandbox bucket |
| R2_SECRET_ACCESS_KEY | Secret, matching 64 lowercase hex S3 secret |
| SANDBOX_TOKEN_SHA256 | Secret, 64 lowercase hex SHA-256 of the temporary random operator token's hex text |

Generate the operator token securely only at deployment time, distribute it
out of band, store its digest as a Worker secret, enable only for the
controlled test, then disable/rotate when finished. Do not paste actual
values into this file or chat. Do not reuse the operator token for production.
The Worker derives a path-style R2 S3 endpoint using region auto and the
fixed bucket/object. The user-created bucket must remain private.
Before activating the endpoint, confirm token scoping, disable request/body
logging and preview/version routes, keep configuration secret, and review
rate-limit/abuse protection. No DNS or custom domain changes are needed
for the optional later workers.dev test. This gate is not a hardened
production entitlement service; production rate limiting, device and
purchase verification, revocation, remote catalog publication, and client
integration remain separate work. Removing/rotating a sandbox token
stops new grants; already issued presigned URLs can remain usable until
expiry. A real R2 GET and expiry/refusal test are required before adoption.

References:
- https://developers.cloudflare.com/r2/api/s3/presigned-urls/
- https://developers.cloudflare.com/workers/configuration/secrets/
- https://docs.aws.amazon.com/AmazonS3/latest/developerguide/sigv4-query-string-auth.html


## Controlled deployment checkpoint — 2026-12-20

The author approved and manually deployed the sandbox module. A disabled
live POST returned 503 SANDBOX_UNAVAILABLE; after author configuration
and temporary enablement, an unauthenticated POST returned 401
UNAUTHORIZED. No authorized grant or real archive retrieval has yet
been recorded for this Worker. The initial local test commands above
remain independent of the deployment.

For the controlled live test use `tools/Test-R2SandboxWorkerGrant.ps1`
from the repository root, with the exact intended Worker and R2 account
base URLs and the local operator token converted to a SecureString
from memory. It does not need the R2 S3 credentials. The test checks
missing/wrong token, wrong/stale/production target, unsigned and
tampered GET, exact scope/size/digest, reuse after expiry (waits up to
310 seconds) and runs the existing isolated downloaded-archive host
verification. No grant, operator token or credential is printed. It
retains a fresh local download under the ignored build directory.
PowerShell/runtime and live test execution are pending author verification.
Disable the temporary service when the controlled test is finished.
No additional deployment configuration, DNS or public content is implied.
