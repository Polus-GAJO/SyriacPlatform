# Private read-only commerce fixture service (MO.6.4D.5)

This service is a runtime identity and read-only adapter checkpoint, not a
public app API. It replaces the operator's gcloud access token with the
dedicated Cloud Run runtime account's metadata credential. IAM Credentials
mints a 600-second Android Publisher-scoped token for the already existing
fixture verifier account. The verified classifier remains package/product/
purchase-option/test-card scoped. No new actual store order is necessary
for deploying or checking readiness.

Only deploy in the existing Google Cloud test project
`syriacplatform-commerce-test` (region europe-west1). Keep Google Play
Manage orders and subscriptions disabled. No Google service-account JSON
keys, no Cloudflare API credentials, no D1 writes in the original read-only
checkpoint, no R2 writes, no public invoker,
no real entitlement or downloads. Cloud Run IAM is the external access
boundary; this Node HTTP server itself does not authenticate callers.
Never expose it on a public port outside IAM or disable the invoker check.
The Google Cloud test project is separate from production apps. The build
identity is separate from the runtime identity. The runtime account only
gets token creation on the existing test verifier, not a project-wide role.
The test builder uses Google's documented project-scoped Cloud Run Builder
role. No operator account identifier or credential is checked into git.

## Preparation and deployment

Billing may cost money (Cloud Build, Artifact Registry, Cloud Run even
with zero minimum instances). Do not link/enable billing automatically.
Check billing independently in Cloud Shell:

    gcloud billing projects describe syriacplatform-commerce-test --format='value(billingEnabled)'

If true, run the script from a checked-out immutable repository commit:

    bash tools/play-commerce-proof/cloud-run-fixture/deploy-private-fixture.sh

The script rechecks the test project and billing, requires explicit
confirmation, creates only the named identities and service in this test
project, enables needed APIs, grants narrowly scoped roles, stages only the explicitly listed
source files for the build, enforces private IAM and checks that
anonymous invocation is rejected. The authenticated smoke then gets a new
read-only scoped runtime credential without contacting the Play Purchases
API, returns only the readiness result and discards all credentials.
It does not repeat a purchase, create a new D1 record or require copied
JSON. Deploy only once; if there is an error or partial deployment,
inspect existing resources before retrying. Do not overwrite.

Expected:
- ANONYMOUS INVOCATION BLOCKED HTTP 401 or 403
- AUTHENTICATED KEYLESS SCOPED RUNTIME OK
- PRIVATE CLOUD RUN FIXTURE DEPLOYED / NO PURCHASE OR PLAY WRITE

The `POST /verify` operation accepts only a purchaseToken in a bounded
JSON request, through IAM-authenticated service invocation. It returns a
sanitized read-only classification. An IAM operator may later run a
single actual read against the existing already-acknowledged fixture;
this is not a public device restoration service and is not part of
deployment readiness. In particular, never give ordinary app users or
the Android app Cloud Run IAM credentials or this private URL as an
authorization solution. Do not attach authority to the classification
alone. Next wire an authenticated app-facing request protocol with
installation proof, store purchase binding and a separately approved
service-to-service authentication design for D1, then durable rights,
acknowledgement and isolated grant/download. No production restore or
cross-store identity policy changes; residual bearer-token risk must be
explicitly reviewed before public restore.

The base image tag is a test-only Node 24 image; production must review
image digest/updates, logging, cost controls, IAM, abuse/rate limits and
retention. Scale-to-zero is not a hard spending limit; the built image
may remain in Artifact Registry and incur storage costs. Do not expose
purchase tokens in URL, CLI arguments, logs, git or chat.

Local test:
    node --test tools/play-commerce-proof/*.test.mjs tools/play-commerce-proof/cloud-run-fixture/*.test.mjs

References:
- https://cloud.google.com/run/docs/securing/service-identity
- https://cloud.google.com/run/docs/authenticating/service-to-service
- https://cloud.google.com/run/docs/configuring/services/build-service-account
- https://cloud.google.com/iam/docs/reference/credentials/rest/v1/projects.serviceAccounts/generateAccessToken

## Resume existing deployed fixture after a readiness interruption

If Cloud Run reported deployment success but the readiness step stopped,
do not rerun deployment or change IAM. Use:

    bash tools/play-commerce-proof/cloud-run-fixture/check-private-fixture.sh

The script verifies the exact deterministic service URL
`https://SERVICE-PROJECT_NUMBER.REGION.run.app` from the authenticated project number, service name and region (the
status.url may be a hash-based alias), checks service readiness, runtime
identity and public IAM bindings, refuses
disabled invoker IAM checks, probes unauthenticated access, and uses the
existing operator identity for the read-only readiness request. No deploy,
IAM edit, purchase token or database write. If anonymous invocation is not
blocked, stop and restrict service ingress before proceeding. If authenticated
readiness fails, report only its sanitized status.

On 2026-12-23 the author reported the first build failed with a source-object
permission error; the second build completed successfully with the same
scoped builder role. The subsequent old URL guard incorrectly rejected the
valid regional URL; use the resume script above instead of rebuilding.

On 2026-12-23 the author ran the anonymous and authenticated readiness
probes against the deterministic deployment URL after the old equality
guard stopped. Reported ANONYMOUS HTTP 403 and AUTHENTICATED KEYLESS SCOPED
RUNTIME OK. Accept private runtime readiness; no repeat deployment or
purchase. The permanent check now derives the deterministic URL instead
of requiring Google's alternative status.url to be identical. It still
checks exact named service, runtime identity, Ready status and IAM, then
tests the HTTPS endpoint before invoking authenticated readiness. The
deployed container is unchanged. This is live scoped credential issuance,
not yet an actual Play purchase lookup from Cloud Run or an automated D1
bridge.


## MO.6.4D.6 — automated isolated runtime evidence bridge

After author approval, deploy the dedicated Google-authenticated Worker in
the existing live-proof D1 sandbox. Never deploy this as a public app API.
The URL is network-reachable, but every valid write requires a Google-signed
ID token from the pinned numeric runtime account with an audience containing
the exact destination and SHA-256 of the canonical evidence. No static
shared secret or service-account key. The original read-only verifier role
and private Cloud Run IAM boundary remain unchanged.

1. In Cloud Shell obtain the public numeric identity (not a token):
   `gcloud iam service-accounts describe syriac-commerce-runtime@syriacplatform-commerce-test.iam.gserviceaccount.com --project=syriacplatform-commerce-test --format='value(uniqueId)'`
2. From the updated Windows repository run
   `.\tools\Deploy-RuntimeD1Fixture.ps1` and provide the numeric identity.
   This checks the known live-proof D1 name and UUID before deploying only
   `syriac-commerce-runtime-proof`. Expect anonymous HTTP 401 and a
   WORKER_ENDPOINT line; do not rerun deployment if the URL parsing fails.
3. From the same updated repository in Cloud Shell, run
   `bash tools/play-commerce-proof/cloud-run-fixture/deploy-runtime-bridge.sh`
   and paste the Worker endpoint. The script checks existing private IAM,
   deploys a new revision only of the named test service, and checks the
   new revision's keyless runtime readiness.
4. Once the new revision is ready, copy the purchase token of the previously
   acknowledged test transaction (not a new order). Run
   `bash tools/play-commerce-proof/cloud-run-fixture/run-runtime-bridge.sh`
   in Cloud Shell and paste the token into the hidden prompt. A successful
   result is RUNTIME_TEST_EVIDENCE_RECORDED with ACKNOWLEDGED_TEST,
   playHttpStatus 200 and all three rights flags false. No manually copied
   proof JSON or persistent purchase/access token.
5. Independently query the two new diagnostic tables in the known D1; do
   not alter previous tables or production entitlements. Use
   `SELECT state,evidence_count FROM runtime_d1_fixture_observation WHERE id=1;`

The new route only forwards acknowledged or cancelled verified test evidence.
It pins one source using a domain-separated SHA-256 of the high entropy store
token, a test-only pseudonym (not an app account binding). One atomic D1
batch records/checks the isolated metadata and observation; exact replay is
idempotent, stale/conflicting sources rejected, cancellation terminal.
Uncertain, pending or unacknowledged reads do not write D1. No authorization,
Play write or R2 grant. Google-signed token audience includes the digest of
the proof to prevent substitution. Runtime and identity credentials never
appear in D1. Worker logging disabled in this deployment; production rate
limits, operational costs, account/install binding, retention and support
for multiple sources are separate design gates. Workers.dev and Cloud Run
may incur usage charges. Do not change billing or Play permissions here.

Local tests use actual RSA signature verification with a local test key and
SQLite transactional statements with mocked D1 and Google network endpoints,
including an HTTP route round trip. Live deployment and platform behavior
must be independently confirmed; not a production release.
