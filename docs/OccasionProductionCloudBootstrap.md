# MO.6.11a — separate production cloud bootstrap (held)

Operator accepted separate production resources in the existing Cloudflare and Google
accounts. This bootstrap creates empty storage and a new Google project using the
existing billing account, not the previously validated synthetic commerce resources.

| Resource | Exact new identity |
| --- | --- |
| Cloudflare D1 | syriacplatform-commerce-production |
| Cloudflare R2 | syriacplatform-occasions-production |
| Google Cloud project (proposed globally unique ID) | syriacplatform-commerce-prod |
| Google Cloud location for the eventual service and authority replication | europe-west1 |
| Separate service identities (no explicit role grants yet) | syriac-occasion-runtime, syriac-occasion-builder, syriac-occasion-play-read, syriac-occasion-play-ack |
| Secret Manager | syriac-occasion-production-authority-v1, version 1 |

The Cloudflare resources request the Western Europe *location hint*, not strict
jurisdiction enforcement. The R2 bucket is created with default private access;
verify that r2.dev and custom public domains are disabled before publishing
anything. No public ACL or network access is enabled by this bootstrap.
The Google project is explicitly scoped, and the default gcloud project is
unchanged. Enabling APIs is not the same as granting Play Console permissions
or deploying a live service. Cloud usage can incur charges.

## Operator steps

On Windows, use the established isolated detached worktree, not the author /
Shhimo worktree.

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
node .\tools\prepare-occasion-production-cloudflare.mjs
```

The command checks known sandbox D1 IDs and bucket name under the exact account,
refuses collisions, and asks for `CREATE PRODUCTION CF`. Wrangler is pinned to the
operator's previously observed 4.177.0. Configuration files are not modified.
A local nonsecret receipt under LocalAppData records the new database and bucket.
If the script refuses a partial creation, preserve the receipt and cloud objects.
Do not delete, rename or recreate resources to bypass the refusal.

In the existing authenticated Cloud Shell:

```bash
cd ~/syriac-network-library-src
git pull --ff-only origin feature/occasions-library
bash tools/occasion-production/prepare-google.sh
```

Type `CREATE PRODUCTION GOOGLE` only after checking the target. The known test
project number and existing linked billing account are verified before any
production resource creation. A globally unavailable project ID or unrecorded
existing resource stops execution. Keep the two local nonsecret receipts; they
guard against accidental identity changes. If the script fails after a cloud
operation, report its STOP result before attempting a fresh create.

The fresh receipt authority is P-256 and the source identity HMAC key is an
independent random 32-byte secret. Both remain server-side in Secret Manager;
the public SPKI and its SHA-256 alone are printed. The author publisher key and
its verified offline backup are not used or modified. The production receipt
authority is not yet trusted by the app. Independent backup/recovery of this
authority, retention and controlled rotation require separate review before
live entitlements.

## Holds and verification

- No database schema, Worker or Cloud Run service deployment yet; no explicit IAM
  role grants, service-account JSON keys or Google Play Console permissions.
- No catalog signing, archive transfer, product creation, payment, entitlement,
  app upload, phone data change or Shhimo worktree/branch change.
- 370 FREE / 379 PAID (occasion_379) unchanged. Final author and translation
  review still required before publication.
- Local verification includes a mock CLI account/identity/collision/confirmation
  test, resume and no-duplicate-creation test, simulated Google provisioning and
  repeat verification, and authority secret/public separation. Real cloud
  provisioning and CLI output remain operator-side and unverified until the
  receipts are returned. No Android changes; no additional Gradle build needed.
- Next: inspect actual private R2 settings; bind production D1 with a restricted
  transport and separately scoped workload credentials, review runtime startup
  and no-sale deployment. Production catalog and checkout remain held.

## Operator checkpoint — 28 December 2026

The operator reported successful creation of production D1
`18dd4f4c-20a6-414a-ac5e-e46c6085c18d` and the new R2 bucket, with no Worker
or upload. Google project `syriacplatform-commerce-prod` (number
`879756913301`) and all four identities were created successfully. Secret
Manager explicitly reported creation of authority version 1, but the old
text-formatted version inventory guard refused the subsequent verification.
The actual list output was not supplied; the likely incompatibility is the
CLI text rendering. No public authority pin has been reported yet.

Do not recreate or rotate that secret. This narrowly scoped recovery requires
the existing local project receipt, exact project number and all four reported
service-account subjects. It rejects missing resources, changed billing or APIs,
unexpected secret metadata, extra/disabled/destroyed versions and changed
public key. It validates structured JSON instead of CLI value rendering. The
only persistent write is the local nonsecret public pin after confirmation.
Never show or export the secret payload.

```bash
cd ~/syriac-network-library-src
git pull --ff-only origin feature/occasions-library
bash tools/occasion-production/prepare-google.sh recover-authority
```

At the prompt type `VERIFY EXISTING AUTHORITY`. Return the public-only terminal
result. No new key, service account, billing link, API enablement or deployment
is allowed by recovery mode. No publication or Play permission changes.

## MO.6.11b — operator pin accepted; held connection proof

The operator successfully recovered version 1 of the dedicated authority.
The 91-byte DER P-256 SPKI recomputes to the reported SHA-256
`f70adb3d0e7def5e0be86f980ba9fe4b03c525da96b9b4c495aef528777dd3cd`.
The exact nonsecret cloud identities and public pin are recorded in
`tools/occasion-production/deployment-identity.mjs`. This is **not** client
trust activation, and does not grant any right. No private key is copied.

Provision the bridge first (Windows detached occasions worktree):

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
node .\tools\occasion-production\deploy-held-bridge.mjs
```

Type `DEPLOY HELD PRODUCTION BRIDGE`. The script uses the existing Wrangler
session in memory only, reads exact known D1 identities and new R2 managed/custom
domain metadata, refuses public access, checks the Worker inventory, and creates
one fixed non-commerce identity table in the new D1. No arbitrary SQL is accepted
from HTTP clients. The new Worker
`syriac-occasion-production-bridge` exposes only a fixed, canonical, body-bound,
short-lived Google-authenticated storage probe. Its token is verified against
Google's fixed JWKS endpoint, the exact production runtime subject and audience.
It reads the exact D1 sentinel and confirms the R2 binding is empty; it cannot
download an object or modify data. Deployed binding metadata is re-read and
checked. Anonymous requests must return 401. No archive transfer. If a partial
write was performed, preserve the recorded state and report the refusal.

Only after the bridge reports READY:

```bash
cd ~/syriac-network-library-src
git pull --ff-only origin feature/occasions-library
bash tools/occasion-production/deploy-held-google.sh
```

Type `DEPLOY HELD PRODUCTION HOST`. This creates a new private Cloud Run service
`syriac-occasion-production` in europe-west1, without public invoker and with
zero minimum / one maximum instance. Two separately scoped role grants are
necessary: Cloud Run Builder to the dedicated builder account in this project,
Secret Manager Secret Accessor for the dedicated runtime on **only** the existing
authority secret. The play-read and play-ack accounts receive no roles. Source-only
container upload excludes author files, ZIPs, credentials and local receipts.
The mounted version 1 is checked against the public pin without signing any
receipt. The service only responds to authenticated operator health checks;
the cloud platform must refuse anonymous access and the application must refuse
checkout. No Play API calls are made. Costs of cloud execution/build may apply.
Subsequent runs with a verified local service receipt verify without redeploying.

Acceptance output is `PRODUCTION HELD HOST READY / D1 IDENTITY VERIFIED / R2 EMPTY /
AUTHORITY VERIFIED` and `PRIVATE CLOUD RUN / CHECKOUT CLOSED / NO PLAY WRITE /
NO REAL ENTITLEMENT`. Actual cloud command output and deployment are still
operator-side; local tests use synthetic Google signatures/mock providers, not
the actual secret or cloud service. No Android build or install in this stage.
All commerce and publication remain held. Next: reviewed production SQL transport,
real catalog and archive publication authorization, separate narrowly scoped Play
and R2 credentials, then release-intended internal testing. No changes to Shhimo.

## MO.6.11c — held cloud deployment accepted; typed ledger transport (local candidate)

Operator acceptance: `PRODUCTION HELD HOST READY / D1 IDENTITY VERIFIED / R2 EMPTY /
AUTHORITY VERIFIED`; `PRIVATE CLOUD RUN / CHECKOUT CLOSED / NO PLAY WRITE /
NO REAL ENTITLEMENT`. The live bridge and private Cloud Run service are
unchanged. This confirms real infrastructure connectivity, not publication,
production purchase, or a signed catalog.

The new production-only RPC candidate translates exactly the SQL used by the
reviewed server modules into a generated vocabulary of named operations. The
vocabulary is checked against the source modules; raw SQL, sandbox-only
authority/acknowledgement statements, arbitrary batch permutations, foreign
prepared handles and malformed parameters are refused. Cross-statement IDs,
states and timestamps are checked where the batch requires correlation. Only
the exact selected columns and change counts are returned. The service-side
adapter has the fixed production database ID and obtains body-bound Google
identity tokens from metadata; the Worker checks the exact runtime subject,
signature, audience, freshness and target resource. It uses a first-primary
D1 session and a single atomic D1 batch. Before any commerce statement,
that same transaction checks the exact existing sentinel and a separate
operator-controlled gate, retains a nonce briefly and enforces replay/cap
constraints. A missing gate or nonce schema, disabled gate, wrong identity
or duplicate nonce aborts the batch. The runtime never initializes the gate.
The cap is 8192 concurrent retained nonces; the first launch traffic limits
must be reviewed before activation. No token, source key or private catalog
data is printed. The candidate is **not deployed**; no D1 gate, commerce table,
archive, credential or entitlement has been created remotely by this step.

Local tests use in-memory SQLite for atomic D1 semantics and synthetic Google
JWTs. The existing full production-shaped paid and free composition tests now
exercise the typed client + Worker path in their positive cases, including
installation integrity, checkout readiness, acknowledgement retry/refund,
private download and restore. This is not a real D1/Google end-to-end test.
The deployed held Worker remains healthy and refuses all commerce.

Next: review production configuration (including narrowly scoped R2 credentials
and source-key storage), establish a deliberate migration/validation procedure
for the new gate, and stage author-approved signed content only after translation
review. 370 remains FREE and 379 remains PAID (occasion_379). Preserve the
author worktree and already-released Shhimo application; no Android build is
necessary for this server-only change.

## MO.6.11d — prepare read-only R2 runtime credentials; host remains held

In Cloudflare R2 Overview > Manage API tokens, create a **new Account API
token**, name e.g. `Syriac Occasions Production Runtime`, select **Object
Read only** and **Apply to specific buckets only**: select only
`syriacplatform-occasions-production`. Do not reuse the sandbox token or
give the runtime Object Read & Write. Copy the Access Key ID and Secret
Access Key securely; never paste them into chat, Git, or command arguments.
The provider token settings must be checked by the operator; an empty-bucket
GET alone cannot prove write permission was withheld or the bucket scope
is exclusive.

In the existing Cloud Shell directory:

```bash
cd ~/syriac-network-library-src
git pull --ff-only origin feature/occasions-library
bash tools/occasion-production/prepare-runtime-config.sh
```

Enter each credential at the hidden prompt and type
`SAVE PRODUCTION READ ONLY R2`. The script verifies the production project and
held service receipts, signs a fixed R2 ListObjectsV2 GET (max one object),
requires an empty production bucket, then creates only the new regional
Secret Manager secret `syriac-occasion-production-runtime-v1`. It contains
the production-bound read-only R2 credential and a newly generated independent
32-byte purchase-source HMAC key. Private bytes travel via stdin, not command
arguments or terminal output. Exact secret version 1, location, and readback
are verified. The local receipt contains only a digest; later runs verify
the existing secret without rotating either key. If the script stops after
a partial creation, preserve the secret and request review; do not delete
or recreate it. The source key must remain stable across later R2 updates.

The acceptance line is `PRODUCTION RUNTIME SECRET VERSION 1 VERIFIED /
R2 EMPTY READ OK / SOURCE KEY RETAINED`. The second line confirms no Cloud
Run deployment, IAM grant, R2 write or Play write. No access to the runtime
secret is granted yet. The publication uploader will use a **separate**
operator credential only after author approval; the deployed runtime must
never get that write credential. Storage/Secret Manager use may incur costs.
Local checks cover signing inputs, exact empty bucket, rejected responses
and metadata/version guards with mocked providers. Actual cloud access and
secret creation are operator-side only.

## MO.6.11e — closed production ledger schema and private archive read adapter

Operator acceptance: runtime secret version 1 verified, private R2 empty GET
passed and source HMAC key retained. No deployment, IAM grant, R2 or Play
write. The existing held service and all test resources remain unchanged.

On the existing isolated Windows worktree only, with the current Wrangler
login and Node 22.13+ (Node 24 recommended):

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
node .\tools\occasion-production\prepare-closed-ledger.mjs
```

Review the prompt and enter `PREPARE CLOSED PRODUCTION LEDGER`. This
operator-only migration verifies the existing production receipts, exact
D1 identities, private bucket domain settings, held Worker bindings and
anonymous HTTP 401. It creates only the gate table, a single immutable-in-
this-script gate row with `enabled=0`, an empty nonce table and its expiry
index. The sentinel is unchanged. The script has no SQL for opening the
gate or initializing commerce tables. The only accepted intermediate database
states are exact schema prefixes with the closed identity row and zero nonces.
A local migration receipt is recorded before the first remote write; each
fixed statement is read back. An interrupted, recorded migration can resume
only from a recognized prefix; an unrecorded partial migration, an open gate,
extra schema, inconsistent identity or changed receipt is refused. A completed
rerun is read-only. These are sequential D1 operations, not a claim of an
atomic remote schema migration. If a lock or unexpected state is reported,
preserve it for review.

Expected acceptance:
`PRODUCTION LEDGER GATE CLOSED / D1 SCHEMA VERIFIED / ZERO NONCES / NO COMMERCE TABLES`.
No new Worker, Cloud Run, IAM, archive upload or Play change is made.

A separate runtime adapter now signs only GET requests to exact
content-addressed ZIP keys in the fixed private production bucket, validates
response length and encoding, rejects redirects and partial responses, and
honors cancellation. Its streaming response integrates with the existing
full SHA-256 archive readback verification. The runtime secret is never
printed and no publisher write credential is involved. Local tests exercise
the adapter with synthetic bytes and the migration with in-memory SQLite;
no real production archive has been uploaded or verified remotely.

The typed RPC candidate is still not deployed, the host remains private and
held, and the production gate must remain closed. Do not run the earlier
held-bridge provisioning script again after this schema migration; its
original sentinel-only check intentionally refuses the new schema. The
next deployment must review both the closed gate and the production runtime
configuration. No Android rebuild is needed for this server-only stage.
Author content remains local: 370 FREE and 379 PAID (`occasion_379`).
Final translation review/author publication approval precedes signing or
upload of real archives.

## MO.6.11f — connect the closed production bridge and private runtime

Operator acceptance: `PRODUCTION LEDGER GATE CLOSED / D1 SCHEMA VERIFIED /
ZERO NONCES / NO COMMERCE TABLES`. No cloud deployment or IAM/R2/Play write
was made by the migration.

The existing production Worker gains an authenticated, body-bound `/closed`
read-only probe, keeps the previous `/probe` compatible with the original
private Cloud Run revision, and hosts the reviewed typed `/batch` route.
The exact database gate stays at zero. Typed commerce batches are rejected
atomically by that gate, including their nonce write. The new operator
preflight and readback require the exact closed schema and all existing
storage/identity bindings, disabled public R2 access and anonymous refusal.
No gate-opening SQL is included in this operation.

On the isolated Windows worktree:

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
node .\tools\occasion-production\deploy-closed-bridge.mjs
```

Confirm `DEPLOY CLOSED PRODUCTION BRIDGE`. Expected
`PRODUCTION CLOSED BRIDGE READY / GATE CLOSED / ANONYMOUS HTTP 401 /
NO COMMERCE TABLES`. The original test Workers and D1 databases are not
updated. If deployment is interrupted, the recorded intent is verified
against the live new phase; it is never blindly redeployed.

Then in the existing Google Cloud Shell checkout:

```bash
cd ~/syriac-network-library-src
git pull --ff-only origin feature/occasions-library
bash tools/occasion-production/deploy-closed-google.sh
```

Confirm `DEPLOY CLOSED PRODUCTION HOST`. The script validates the existing
operator receipts, dedicated service accounts, existing project/secret IAM,
authority version and runtime secret digest/version, old private service
identity and new Worker route refusals. It grants only the runtime service
account access to the individual runtime config secret if not already granted
and deploys one private revision of the existing production service named
`syriac-occasion-production-closed-v1`. This replaces traffic on the existing
private readiness-only service, retaining the preceding revision. No public
invoker is added. The host mounts both exact secret version-1 files; it
validates the production authority key pin, authenticates to the closed
bridge using its Google runtime identity, checks that the gate is disabled and
the replay table empty, and independently checks the actual read-only R2
credential on the exact empty production bucket. Anonymous access and
authenticated catalog/download/purchase routes are refused. No purchase
authority, content or entitlement is served, and no Play permissions or R2
write credentials are granted. The previous revision remains available for
review/rollback; failed or ambiguous deployments must be inspected rather
than blindly retried. The private service update serves only readiness
traffic, not any production customers. Cloud usage may incur charges.

Acceptance:
`PRODUCTION CLOSED HOST READY / GATE CLOSED / RUNTIME R2 READ VERIFIED /
AUTHORITY VERIFIED` and `PRIVATE CLOUD RUN / DOWNLOAD AND CHECKOUT CLOSED /
NO PLAY WRITE / NO REAL ENTITLEMENT`.

Local tests simulate authenticated Google tokens, D1 transactions, provider
responses and the operator CLI. They do not verify the actual cloud deploy.
Real content still requires the final author-approved translation/content
review, signed catalog and private archive readback. No mobile build or
changes to Shhimo are needed at this stage.

## MO.6.12a — production private staging tools; author approval still required

Operator reported that `syriac-occasion-production-closed-v1` is serving
100% of traffic. Confirmed exact production D1 identity, authority pin,
empty R2, gate disabled, zero nonces, real runtime read-only R2 credential,
private Cloud Run and all commerce routes closed. No real entitlement or
Play write. The cloud readiness layer has passed; this is not a public
library or working real Play product.

The final author archives must be rebuilt from the updated local exports
once editorial/translation and rights review is complete. Preserve Draft
translations as the author requested; the draft status is not a rights
determination. Retain Sebastian Brock's translations locally pending the
author's planned written confirmation before release. No source content
modification is made by the following tools.

A single **local-only** Windows command now builds both real draft packages,
fully verifies both archives, creates the unsigned catalog review and
prepares the exact unsigned signing request:

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
.\tools\Prepare-OccasionPublicationDrafts.ps1 -SourceRoot D:\SyriacPlatform -PrepareSigningRequest
```

Run only when the author wants to review the current exports. It does not
access the publisher private key, sign, install an APK, upload, or change
the source checkout. Return the short DRAFT lines, exact run ID and catalog
payload SHA-256. A different final export must produce a new verified run;
do not sign an earlier draft. The current selected mapping is 370 FREE,
379 PAID (`occasion_379`), catalog sequence and release number 1. Actual
Windows execution has not been verified by the agent.

**Later, only after the author's exact content and rights approval and
confirmation of no prior production publication**, the existing interactive
Windows signing command will consume the run ID, both archive hashes and
payload SHA-256. The preserved signing reservation prevents silently
changing the first signed payload; do not sign prematurely. The new staging
tool is intentionally not invoked now. The following documents its interface
for the later reviewed operation:

- `node .\tools\occasion-production\stage-publication.mjs --inspect RUN_ID SHA370 SHA379 PAYLOAD_SHA256`
  reconstructs the local review and authenticates the signed envelope with
  the fixed backed-up publisher pin; it reads only exact archive bytes and
  reports the private object names, size and catalog payload/envelope
  digests, no cloud access.
- `--upload` with the same exact arguments requires the signatures and
  existing production resource receipts, Wrangler authentication, exact
  closed D1 schema, current Worker bindings and private R2 access. It uses a
  **separate temporary** account R2 Object Read & Write token scoped only to
  the production bucket, entered without echo. The runtime's read-only
  credential and source key are not reused or changed. The author must
  confirm `STAGE APPROVED PRODUCTION ARCHIVES`. Actual author content is
  transferred to private R2, not published. The two content-addressed ZIPs
  are created first, then the signed envelope under
  `catalog-v1-<payload-sha256>-<envelope-sha256>.json`. Each PUT uses an
  authenticated If-None-Match: * condition; a 412 requires full byte
  readback before acceptance. No overwrite or delete is implemented.
  Local intent receipt precedes any PUT; only exact existing bytes can
  resume a recorded partial stage. Unexpected/unrecorded content refuses
  staging. Verify exact object inventory and full SHA-256 on all three
  objects. The write credential is not persisted; revoke it after staging
  verification. The provider token itself may allow other writes/deletes,
  so its dashboard scope and short lifetime are essential.
- The read-only Cloud Shell audit
  `node tools/occasion-production/audit-staged-publication.mjs PAYLOAD_SHA256 ENVELOPE_SHA256`
  verifies the exact original runtime secret version and local digest,
  authenticates the catalog using the real publisher pin, checks the full
  SHA-256 of both archived packages using the production private GET
  adapter and confirms exact three-object inventory. This uses the same
  read-only storage credentials as the service, in an operator process;
  it does not deploy or claim that the live service has read the archives.
  No private key or credential is printed.

Important transition: the currently deployed private `/health` contract
requires an EMPTY bucket. It will deliberately refuse after the first object
is staged. That is an expected maintenance hold, not a reason to delete
objects or reopen the gate. Do not run the old empty-bucket initialization
or credential setup after staging. Review and deploy the subsequent
catalog-bound readiness/runtime revision before making any content
available. No customer is using the private readiness service. Staged
bytes alone grant no license, do not change D1 and cannot serve catalog,
downloads or checkout. No Play product or app publication implied.

Local automated tests use synthetic bytes, a disposable test-only publisher
pin/module copy and mocked R2. They cover create-once conditional writes,
partial recovery, wrong object/key/bucket, all-byte digests, signing and
mapping, and independent runtime-credential audit. No real author file,
cloud credential or actual R2 object was accessed by the agent.

### MO.6.12a recovery — interrupted private staging

The author reported successful local signature verification for the first
catalog, followed by a generic refusal after the first upload confirmation.
The original staging CLI intentionally suppressed arbitrary exception
messages, so the actual failing step and remote inventory are not known.
Do not repeat PUT, delete objects, regenerate signing keys or erase either
local receipt. The first-production signature reservation and original
verified run must be retained.

Run the same `stage-publication.mjs` command with `--diagnose` instead of
`--upload` using the exact original run and three digests. This mode uses
existing operator authentication and the already-created temporary publisher
R2 credentials, entered without echo. It checks the fixed closed resources,
local receipt phase and optional temporary receipt, then lists and fully
hashes any existing exact prefix of the three expected objects. It never
invokes a PUT, changes the local staging receipt, or writes to D1/Play.
Missing objects are not an error in an empty or recorded partial stage;
unrecorded, changed or out-of-order bytes and a missing completed stage
remain refused. An orphan temporary receipt must be preserved for review.
`OBJECT 370`, `OBJECT 379`, `OBJECT CATALOG`, `LOCAL STAGING RECEIPT`,
`LOCAL TEMPORARY RECEIPT` and `VERIFIED OBJECTS` are safe diagnostic output.
The staging uploader now reports fixed step labels and allowlisted HTTP
status/S3 error codes or local filesystem error codes only; it never prints
provider bodies, tokens, full error messages or stacks. Do not retry merely
because the diagnostic completed; review the result first. Test coverage
uses synthetic bytes and mocked transport, not actual cloud storage.

### MO.6.12a recovery — successful GET with streamed object response

The operator's read-only diagnostic reached the authenticated private R2
object read with an exact `STAGING` receipt, then refused an HTTP 200 response
on the original strict header/body check. This confirms an expected object
was found, not that its bytes are verified. The original error did not say
which header or body condition failed. Both the staging GET and independent
runtime reader now request `Accept-Encoding: identity`. An omitted
Content-Length is accepted for a full response, because the signed catalog
and recorded inventory specify the exact length and the streaming readback
must still check the number of bytes and the entire SHA-256. A supplied
mismatching length, range, non-identity encoding or absent body still refuses
with a fixed safe reason code. No key, SQL, authorization, conditional-write
or receipt policy changes. The diagnostic prints which known object is being
read and only marks it verified after the complete digest match.

Resume the same `--upload` command after updating the isolated worktree.
The known receipt and all existing objects must pass full verification before
confirmation is offered or any missing object is conditionally created. Do
not regenerate the signature, delete the previous object, or bypass the
check. If any header condition or digest still refuses, retain everything
and report the bounded diagnostic. The isolated tests simulate a lost PUT
response, a fully valid 200 stream without Content-Length, missing/extra or
corrupt bytes, and refused conflicting headers. The actual cloud transport
has not yet been retested.

### MO.6.12b — pinned private staging readiness (2026-12-29)

Operator evidence: first staging completed, all three object digests were
read back, and the independent Cloud Shell audit using the original scoped
runtime R2 credentials returned `PRODUCTION PRIVATE STAGING VERIFIED`.
The paid/free mapping remains 370 FREE, 379 PAID. Pin this exact first
candidate (sequence 1; run `fabd846d09ff4f45a0e7d8c141cc1902`) to both
readiness components, not to a public catalog serving endpoint:

- Payload SHA-256: `88a1a0ab46f2a6d9c66ba71eb064db76f6f933b05cefc4e79d9d53f049836b8b`
- Envelope SHA-256: `b318353e5b4f01e0dea2c1d57bed27e8ccaf6757c8a37f7968387f0a56adda84`
- 370: 51,789,468 bytes, SHA-256 `b81e1fdf4548339097e80f20c33fa328933b55156a222fb2f4e43ebaeb5c7672`
- 379: 76,775,490 bytes, SHA-256 `193d3a20b0682e60268aabacb799f5cabfc4206bcc85c613ade2542ec5f7bd9b`

Revoke the temporary publisher R2 write token once verification is complete;
keep the existing production read-only runtime token, secret versions,
authority/source keys and offline publisher backup. Do not rerun any
empty-bucket setup or upload, rotate credentials, or publish the content.

1. On the isolated Windows occasions worktree, run
   `node .\tools\occasion-production\deploy-staged-bridge.mjs`.
   Its exact staging receipt, existing production resources, read-only D1
   schema/zero nonces/closed gate and original anonymous refusals must
   match. Confirm `DEPLOY STAGED PRODUCTION BRIDGE`. It updates only the
   existing Worker, introducing the body-bound runtime-authenticated
   `/staged` read-only probe. No D1 mutation, no object upload. Expect
   `PRODUCTION STAGED BRIDGE READY / ANONYMOUS HTTP 401 / GATE CLOSED`.
2. In the existing Cloud Shell occasions clone, run
   `bash tools/occasion-production/deploy-staged-google.sh`. It checks the
   existing project, service, private IAM, both v1 secrets and prior closed
   revision before confirmation `DEPLOY STAGED PRODUCTION HOST`. It creates
   only the new private Cloud Run revision, preserving old revision and
   existing permissions. Longer request timeout (900 seconds) and
   concurrency 1 bound the heavy full-archive readiness audit. The Worker
   confirms the exact inventory and still-closed D1 before and after the
   runtime independently streams and verifies the signature and full bytes
   of all three objects. Expect `PRODUCTION STAGED HOST READY / FULL ARCHIVE
   READBACK / GATE CLOSED`. Anonymous access and authenticated business
   routes must refuse.

The old empty-bucket readiness routes remain deliberately restrictive;
do not treat their refusal with staged objects as a storage error.
This revision is private readiness only, not the final content delivery
runtime. No checkout, download, app publication, Play writes or genuine
entitlement. Actual cloud deployment and live authenticated readback
are operator acceptance steps. If a guard refuses, preserve previous
resources and receipts; do not blindly redeploy or create replacements.
The pin is candidate-specific; later reviewed updates require their own
signed version and explicit transition, without altering existing objects.

#### MO.6.12b — local pre-deployment acceptance (2026-12-29)

The author confirmed that the temporary publisher R2 write token used for
staging was revoked. Preserve the original read-only runtime credential and
all existing receipts; do not request a replacement publisher token.

From code commit `bfe45383d5d84fba75e415ab7cf3b939008541b0`, the assistant
retrieved and checked the Git blob identity of 63 relevant source/test files,
then ran `node --test tools/occasion-production-staged-host.test.mjs` on
Linux with Node.js v24.24.0 and Bash: **5 passed, 0 failed, 0 skipped**.
This verifies the staged Worker/host contracts and deployment guards with
local synthetic fixtures, including the mocked Cloud Shell operator flow.
It does not verify the live Worker, actual Cloud Run deployment, IAM, or
real archive access by the newly deployed revision. No cloud service was
modified during this check.

Next operator action: synchronize the clean isolated Windows occasions
worktree and execute the staged bridge deployment in step 1 above. Only
continue to step 2 after reviewing its actual acceptance output. Keep the
production commerce gate closed; no D1, R2 or Play write, public release,
checkout, download or genuine entitlement is authorized by this step.

#### MO.6.12b — live staged bridge acceptance (2026-12-29)

The operator confirmed the explicit `DEPLOY STAGED PRODUCTION BRIDGE`
operation from the isolated Windows worktree and returned:

```text
PRODUCTION STAGED BRIDGE READY / ANONYMOUS HTTP 401 / GATE CLOSED
OLD CLOSED ROUTES RETAINED / NO D1 WRITE / NO R2 WRITE / NO PLAY WRITE
```

This satisfies the live Worker acceptance step: the exact staging receipt,
existing resource identities and closed D1 schema passed the deployment
checks; the existing Worker was updated and all four anonymous routes
refused. No stage upload or new credential is needed. The new live Cloud Run
revision and its authenticated full archive readback are not yet verified.
Next: synchronize the existing Cloud Shell occasions clone and run step 2
(`bash tools/occasion-production/deploy-staged-google.sh`), preserving the
closed gate, previous revision, private IAM and both version-1 secrets.

#### MO.6.12b — live staged host acceptance and closeout (2026-12-29)

The operator returned the exact final success lines from the guarded Cloud
Shell staged-host deployment:

```text
PRODUCTION STAGED HOST READY / FULL ARCHIVE READBACK / GATE CLOSED
PRIVATE CLOUD RUN / DOWNLOAD AND CHECKOUT CLOSED / NO PLAY WRITE / NO REAL ENTITLEMENT
```

Accept MO.6.12b for private production staging readiness. The successful
operator path verifies the existing private Cloud Run service and its new
`staged-v1` revision, retained `closed-v1` revision, existing restricted IAM
and both pinned version-1 secrets, anonymous refusal, and live authenticated
health. The host checks the exact signed sequence-1 catalog and streams
all bytes of both private archives using the original read-only R2 runtime
credential, with the staged Worker confirming the exact three-object
inventory and disabled D1 gate before and after. Authenticated catalog,
checkout and download business routes still refuse. This is operator-reported
acceptance, not independent access to the live dashboard by the assistant.
Together with the prior bridge acceptance and publisher-token revocation,
the current private readiness baseline is now complete and must be preserved.

**Next engineering checkpoint (proposed MO.6.13):** finish the production
runtime composition and activation design, initially held and tested locally.
The repository already contains a typed primary D1 RPC adapter, pinned
catalog-history and archive-publication policies, production authority,
Android installation and paid/free integration candidates. The live staged
host is intentionally only a readiness service. Prepare a reviewed transition
for the production commerce schema and gate, exact first signed catalog
binding, runtime configuration and separate read/acknowledgement permissions;
verify fail-closed startup and keep public catalog, free/paid download, native
release packaging and purchase routes disabled until separately approved.
Do not reuse the sandbox resources or perform another staging upload.
Before actual distribution, resolve any remaining content/translation rights
hold and real Play app/product and Integrity configuration; then use an
explicit controlled internal-app acceptance plan. No authorization to open
the D1 gate, distribute author archives, change IAM, write Play, publish the
app or create real entitlements is implied by this closeout. No other branch
or author data changed.

## MO.6.13a — held runtime composition preflight and empty schema rehearsal (2026-12-29)

Source engineering only, from the accepted live staged baseline `54f822b`.
The existing private Cloud Run revision, Worker, private R2 objects, D1,
version-1 credentials and all operator receipts remain unchanged.

- Factor the previously accepted full readback into a trusted internal
  `readVerifiedPrivatePublication` input; `auditPublication` preserves its
  exact nonsecret health summary and CLI output. The temporary branded archive
  policy stays inside the private verification and is not returned.
- The new `held-runtime-preflight.mjs` uses only the fixed first-candidate
  payload/envelope and archive pins, original scoped read-only R2 credentials,
  full signature and streamed byte verification, exact inventory before and
  after, and exact catalog mapping (370 FREE, 379 PAID / `occasion_379`). It
  constructs the existing Android-compatible SOC1 catalog-history framing
  privately and returns only its SHA-256, byte count and nonsecret pin/mapping
  summary. It does not create a catalog-serving handler or activate a
  production paid policy. Purchase option ID and real Play admission certificate
  and version must be reviewed separately; no guesses or Play calls.
- `held-commerce-schema.mjs` derives exactly 23 reviewed DDL statements
  (14 tables and 9 indexes) from the current typed RPC vocabulary and checks
  that vocabulary against the actual authority/gate source modules. Rehearsal
  occurs exclusively in a fresh in-memory SQLite DB constructed from the
  accepted closed gate baseline. Verify the exact schema, unchanged identity,
  gate disabled, zero nonces, every commerce table empty (including mode and
  authority pin), and no additional table/index. No SQL is sent to D1. The
  normalized full local schema digest is
  `46793874e9391f54203c3bcb4e464d4a888085ec2f80b30f583b92e4b9d8ef90`
  on the tested Node/SQLite version. A later live migration must be separately
  designed and reviewed (exact baseline, recorded intent, partial recovery,
  verification and no gate opening). Do not invoke the old closed-ledger
  initializer after commerce schemas have been created.
- New tests model authenticated typed RPC refusal even after the commerce
  schema rehearsal, unexpected schema/identity/rows/gate/nonce and mid-check
  mutation, exact SOC1 bytes with disposable synthetic signature and publication
  pins, genuine-pin refusal, wrong configuration, catalog/archive tampering,
  exact inventory and read-only transport. Production pins remain unchanged.

Local verification on Linux, Node.js v24.24.0:

```bash
node --test services/occasion-commerce/*.test.mjs tools/occasion-production-{held-runtime,publication-stage,r2-reader,rpc,closed-ledger,closed-host,runtime-config,staged-host}.test.mjs
```

**118 passed, 0 failed, 0 skipped**, including all four new tests. This is
local synthetic coverage, not a live commerce schema migration or an Android
release build. The initial selected test run lacked two dependency groups in
its scratch checkout; after retrieving their exact repository bytes the full
selected run passed. No actual provider token or real author file was used.

Operator preflight (read only, existing Cloud Shell checkout):

```bash
cd ~/syriac-network-library-src
git pull --ff-only origin feature/occasions-library
node tools/occasion-production/held-runtime-preflight.mjs
```

It requires the original staged host receipt and verified runtime secret v1
(using the original locally recorded digest). It reads the private objects
again to bind the exact real catalog history wire and runs the local schema
rehearsal. The output is a nonsecret JSON summary followed by
`PRODUCTION HELD RUNTIME PREFLIGHT VERIFIED / EXACT CATALOG HISTORY / LOCAL EMPTY COMMERCE SCHEMA`
and `NO D1 CHANGE / NO R2 WRITE / NO DEPLOY / NO PLAY ACCESS / NO PUBLICATION / NO REAL ENTITLEMENT`.
The command does not claim actual D1 schema verification or re-deploy the
already accepted host. Preserve all receipts if it refuses. Cloud reads
may incur usage costs. Continue with a separately reviewed closed schema
migration and real Play configuration only after this operator result.

#### MO.6.13a — operator preflight acceptance (2026-12-29)

The author ran the Cloud Shell preflight at code checkpoint `300a1d3` and
reported the exact successful held result. The first publication remains
sequence 1, payload/envelope equal to the staged pins, archived objects 2,
370 FREE, 379 PAID, product `occasion_379`, app `org.syriacplatform`.
The exact SOC1 history is **1395 bytes**, SHA-256
`47069ccd5c5dbb6ae297957048857ae5ef7942209661f45f0f461e22cf3df76d`.
The actual Cloud Shell in-memory schema rehearsal returned 23 DDL statements,
14 tables, 9 indexes, schema SHA-256
`46793874e9391f54203c3bcb4e464d4a888085ec2f80b30f583b92e4b9d8ef90`,
matching the assistant's local run exactly; gate disabled, zero nonces and
zero commerce rows. Purchase option and Play admission reviews remain false.
Publication and commerce flags remain false. The operator confirmed:

```text
PRODUCTION HELD RUNTIME PREFLIGHT VERIFIED / EXACT CATALOG HISTORY / LOCAL EMPTY COMMERCE SCHEMA
NO D1 CHANGE / NO R2 WRITE / NO DEPLOY / NO PLAY ACCESS / NO PUBLICATION / NO REAL ENTITLEMENT
```

Accept the private read-only/locally rehearsed preflight only. No remote D1
schema has been prepared by this acceptance. Next prepare a separately
reviewed closed-gate migration of the exact 23 DDL statements (no mode or
authority pin, business rows or gate changes); retain all existing receipts
and staged host/Worker. Real Play app/product/purchase option, permission and
Integrity admission reviews and eventual publication remain separate gates.

## MO.6.13b — operator-held commerce schema migration (2026-12-29)

This source checkpoint prepares the next explicit operator change to the
already accepted production D1 only. It is not itself a cloud write or an
authorization to activate the runtime. Pin the accepted operator preflight
history (1395 bytes and exact history SHA-256), catalog pair, authority and
database, and exact local schema digest from MO.6.13a. Preserve the prior
private staged host, staged Worker, original closed gate and R2 objects.

- Extend the in-memory rehearsal to derive every exact schema prefix from
  the fixed existing closed baseline through 23 reviewed DDL statements.
  Verify the unchanged sentinel, disabled RPC gate, zero nonces, exact
  prefix and zero rows in **every** newly created commerce table. Reject
  unknown/missing/out-of-order objects and nonempty data. Repeat control and
  schema checks; these remote SELECTs are not one transactional snapshot, so
  keep the migration window isolated and do not run other operator changes.
- New Windows operator command `prepare-held-commerce-ledger.mjs` requires
  all original Cloudflare resource, held/closed ledger/bridge, staging and
  staged bridge READY receipts. It independently rechecks the production
  database identity, unchanged Worker bindings and existing test resources,
  private bucket configuration, the four anonymous HTTP 401 refusals, and
  the accepted local schema hash before requesting explicit confirmation.
  Uses existing Wrangler authentication in memory, not the revoked publisher
  write key. The fixed D1 API allowlist accepts only exact prefix SELECTs
  and the 23 reviewed DDL statements; no UPDATE, INSERT, DELETE, DROP, gate
  change, authority/mode pin insert or other request is available.
- Record a new local migration receipt `held-commerce-schema.json` with a
  flushed per-step pending intent before each individual DDL; verify the
  exact next empty prefix after it. A lost response may be resumed only from
  the corresponding recorded prefix or its one verified next step, after
  another explicit confirmation. Reject unrecorded partials, differing
  receipts, orphan temporary receipt, unexpected live state, or other
  operation locks. READY is recorded and confirmed before success output;
  subsequent READY runs are read-only. Never delete the lock/receipt, revert
  schema, execute earlier initializers or blindly retry a refusal.

Local verification on Linux, Node.js v24.24.0:

```bash
node --test services/occasion-commerce/*.test.mjs tools/occasion-production-{held-ledger,held-runtime,publication-stage,r2-reader,rpc,closed-ledger,closed-host,runtime-config,staged-host}.test.mjs
```

**124 passed, 0 failed, 0 skipped** (six new tests). The five operator tests
also passed after adding bounded CLI progress messages. Synthetic SQLite/D1
and provider mocks verify complete migration, READY rerun, lost response both
before and after a DDL, unexpected state, malformed receipts, cancellation,
no premature READY and fixed read/write allowlists. The existing staged
Worker probe stays healthy with the empty commerce schema while authenticated
RPC is refused and no modes, pins or nonces are written. Not a live D1 result.

Operator action, isolated Windows worktree only (first confirm clean status):

```powershell
cd D:\SyriacPlatform-Occasions
git status --short
git fetch origin
git switch --detach origin/feature/occasions-library
node .\tools\occasion-production\prepare-held-commerce-ledger.mjs
```

After the preflight passes, confirm exactly
`PREPARE HELD PRODUCTION COMMERCE SCHEMA`. The command creates only the 14
empty commerce tables and 9 indexes in the pinned production D1, leaving the
existing schema and closed gate unchanged. It performs many bounded readback
checks so allow time; usage may incur charges. Expect the accepted schema
SHA-256 and the following success lines:

```text
PRODUCTION HELD COMMERCE SCHEMA READY / 14 EMPTY TABLES / 9 INDEXES / GATE CLOSED / ZERO NONCES
NO AUTHORITY PIN OR MODE / NO ENTITLEMENT ROWS / NO DEPLOY / NO R2 WRITE / NO PLAY ACCESS
```

After actual acceptance, independently recheck the live private staged host
using its existing READY deployment receipt (no new deployment). Do not run
old empty/closed schema initializers or open the gate. Prepare the next
explicit configuration/authority initialization plan only after the empty
schema and live readiness are accepted. No production Play app/product or
purchase-option registration, permission or receipt signing, public catalog,
package download, app release, or real entitlement is authorized by this
step. Shhimo, sandbox/test resources and author data remain unchanged.

#### MO.6.13b — interrupted eighth DDL, read-only diagnostic (2026-12-29)

Operator reported successful exact prefix checks 1/23 through 7/23, after
explicit confirmation. The next logged operation was `HELD SCHEMA 8/23
authority_schema`, followed by the generic STOP before a verified prefix 8.
The last confirmed prefix is 7; whether the eighth DDL was applied and
whether its verification failed are not yet known. Do not claim READY,
execute another DDL, open the gate, delete receipts, or blindly retry.

Add `--diagnose` to the same Windows operator script. The diagnostic has
no write/receipt-save/confirmation callback, and its D1 adapter explicitly
refuses every DDL. It reports the validated main and temporary receipts
(or absent/invalid), actual exact remote schema prefix, presence and exact
local-definition match of the recorded pending object, then independently
checks existing staged resources, closed gate, zero nonces and all empty
commerce tables. `PENDING_NOT_APPLIED` or `PENDING_APPLIED_AND_VERIFIED`
reflects only the read-only actual result; unrecognized prefixes, mismatched
receipts or orphan temporary files require review. No continuation is
authorized by diagnosis alone. If it refuses, preserve every receipt/file.
The normal operation now separates accepted DDL response from subsequent
prefix verification in progress logs and emits only fixed safe failure
reasons, bounded HTTP status/numeric API codes and allowlisted transport
codes; never provider error messages, secrets or arbitrary schema SQL.
No reviewed DDL, baseline, receipt contract or pin was changed.

Local verification: the same selected Node suite plus three diagnostic
tests passed (**127 passed, 0 failed, 0 skipped**, Node v24.24.0 on Linux).
Tests reproduce a lost eighth DDL response before and after creation with
no diagnostic writes or receipt changes; wrong pending definition or orphan
receipt is not adopted; diagnostic transport refuses DDL and never prints
raw provider/body information. This is synthetic coverage; the exact reason
for the operator's real interruption remains undetermined.

From the isolated Windows worktree, synchronize the clean checkout and run
only:

```powershell
node .\tools\occasion-production\prepare-held-commerce-ledger.mjs --diagnose
```

Return all diagnostic lines. Do not execute the unqualified migration until
review of this read-only result. No cloud change by this source checkpoint.

#### MO.6.13b — actual eighth object readback; individual SELECT recovery (2026-12-29)

Operator read-only diagnosis returned:

```text
LOCAL SCHEMA RECEIPT: MIGRATING / COMPLETED 7/23 / PENDING 8
TEMPORARY SCHEMA RECEIPT: ABSENT
REMOTE SCHEMA PREFIX: 8/23
PENDING OBJECT occasion_commerce_v1_production_authority_pin: PRESENT / EXACT DEFINITION
STOP: D1 SELECT refused (HTTP 400). Preserve receipts and existing resources; do not retry blindly.
```

The exact eighth DDL object exists; the local intent remains pending, with no
temporary receipt. The live control and empty-table verification did not
complete. Do not treat the eighth prefix as fully accepted, advance the
receipt, or resume migration yet. The failing SELECT category and exact
provider reason were not determined by that report.

Replace the compound UNION ALL count query with a fixed, individual
`SELECT count(*) AS n FROM <reviewed table>` for each table in the exact
verified prefix, using at most three simultaneous count requests. Require
one exact numeric zero row per table; retain the before/after sentinel,
closed gate, zero nonce and exact inventory checks and the isolated
operator window. The SELECT allowlist derives only from the locally
reviewed schema, not remote names or arbitrary SQL. Failure reports the
fixed SELECT category (identity, gate, nonces, inventory or reviewed table
count), without provider bodies or secret material. The compound query is
no longer accepted by the adapter. This avoids a potential compound-query
restriction without claiming it was the confirmed cause of HTTP 400; if a
read still fails, the new label identifies the category. Individual count
requests may increase the time and number of D1 API requests. No DDL,
receipt format, schema digest, pinned identity, gate or permission changed.

Local verification: the selected Node v24.24.0 suite above passed
**129 tests, 0 failed, 0 skipped**. Two new regressions reproduce an exact
eight-object prefix with six empty tables through the read-only adapter,
refuse compound queries, and reproduce a single authority-table count
HTTP 400 without any receipt/schema change or recovery-success output.
These are local simulated provider tests, not a live D1 acceptance.

Synchronize the clean isolated Windows worktree and run only
`node .\tools\occasion-production\prepare-held-commerce-ledger.mjs --diagnose`.
If the actual readback passes, expect exact prefix 8/23, closed gate,
zero nonces, empty commerce tables, and
`RECOVERY STATUS: PENDING_APPLIED_AND_VERIFIED`, followed by
`DIAGNOSTIC COMPLETE / NO D1 WRITE / NO RECEIPT CHANGE / DO NOT RESUME WITHOUT REVIEW`.
Return the actual lines for review; no unqualified migration or other
production operation is authorized by this checkpoint. Preserve all
receipts. No cloud write, deploy, R2 write, Play access, public distribution
or real entitlement was performed by this source correction.

#### MO.6.13b — recovered exact eighth prefix accepted; guarded resume (2026-12-29)

Actual operator read-only result with source `2aca0a7`:

```text
HELD SCHEMA: CHECKING ACCEPTED LOCAL PREFLIGHT
LOCAL SCHEMA RECEIPT: MIGRATING / COMPLETED 7/23 / PENDING 8
TEMPORARY SCHEMA RECEIPT: ABSENT
HELD SCHEMA DIAGNOSTIC: READING EXACT OBJECT INVENTORY
REMOTE SCHEMA PREFIX: 8/23
PENDING OBJECT occasion_commerce_v1_production_authority_pin: PRESENT / EXACT DEFINITION
CLOSED GATE VERIFIED / ZERO NONCES / EMPTY COMMERCE TABLES
RECOVERY STATUS: PENDING_APPLIED_AND_VERIFIED
DIAGNOSTIC COMPLETE / NO D1 WRITE / NO RECEIPT CHANGE / DO NOT RESUME WITHOUT REVIEW
```

Reviewed and accepted: actual exact remote prefix 8/23 (six empty commerce
tables and two indexes), matching pending intent, no temporary receipt,
unchanged production controls, closed gate, zero nonces, empty commerce
tables. The current read-only diagnostic passed. This demonstrates the
individual SELECT remedy works for the observed state; it does not establish
the original provider's precise HTTP 400 cause. The persistent local receipt
intentionally remains completed 7/23 with eighth intent pending.

The next operator action is the previously reviewed schema-only migration,
now authorized to be offered for explicit operator confirmation. From the
clean isolated Windows worktree (no simultaneous operator changes):

```powershell
node .\tools\occasion-production\prepare-held-commerce-ledger.mjs
```

Require precheck `EXACT PREFIX 8/23 / GATE CLOSED`, then enter exactly
`PREPARE HELD PRODUCTION COMMERCE SCHEMA` only if that precheck passes.
The script rechecks all existing resources and exact closed, empty prefix after
confirmation, adopts only the verified eighth pending intent into its local
receipt, and should begin new DDL at step 9/23, `purchaseChallengeSchema`.
Do not manually edit receipts, replay step 8, use earlier initializers,
or continue after a refusal. The remaining 15 exact reviewed DDL objects
are the only permitted remote changes. Each is journaled and read back.
Individual SELECT requests may take time and incur cloud usage charges.

Return the full result, including the accepted schema SHA-256 and
`PRODUCTION HELD COMMERCE SCHEMA READY / 14 EMPTY TABLES / 9 INDEXES / GATE CLOSED / ZERO NONCES`
if successful, or the full safe STOP/progress lines if not. This checkpoint
records evidence and permits the guarded schema-only operator action;
it is not final schema READY. No deploy, mode or authority pin INSERT,
commerce data or entitlement rows, gate opening, R2 write, Play access,
public release, or real entitlement. No cloud mutation by this
documentation-only commit.

#### MO.6.13b — live held commerce schema READY (2026-12-29)

Operator returned successful DDL response and exact verified-prefix results
for each remaining step from 9/23 (`purchaseChallengeSchema`) through
23/23 (`checkout_index`), then the final resource and empty-schema check:

```text
HELD SCHEMA: FINAL RESOURCE AND EMPTY SCHEMA CHECK
SCHEMA_SHA256=46793874e9391f54203c3bcb4e464d4a888085ec2f80b30f583b92e4b9d8ef90
PRODUCTION HELD COMMERCE SCHEMA READY / 14 EMPTY TABLES / 9 INDEXES / GATE CLOSED / ZERO NONCES
NO AUTHORITY PIN OR MODE / NO ENTITLEMENT ROWS / NO DEPLOY / NO R2 WRITE / NO PLAY ACCESS
```

Accept MO.6.13b: actual pinned production D1 has the complete exact 23-object
held schema, including 14 empty commerce tables and 9 indexes, matching the
accepted normalized local schema SHA-256 exactly. The existing sentinel,
gate and nonce controls remain unchanged. The eighth pending intent was
recovered, and only the missing 15 DDLs followed. The success path confirms
the durable local READY receipt completed 23/23 with no pending intent.
This is operator-reported live evidence, not independent dashboard access.
No mode or authority pin row, business data, entitlement, gate opening,
R2 write, Play access, deployment or publication. Do not rerun old
initializers or delete any receipts. This is schema acceptance only, not
launch readiness or runtime activation.

Next independent post-DDL check: in the existing Cloud Shell occasions
checkout, synchronize the clean branch and reuse the already-recorded private
staged-host receipt. The existing guarded staged-host operator script
has an idempotent verification-only READY-receipt path, previously tested
with synthetic provider mocks. Do not authorize its deployment branch.
Require the exact recorded receipt before invoking it:

```bash
cd ~/syriac-network-library-src
git pull --ff-only origin feature/occasions-library
if [[ "$(cat "$HOME/.syriac-occasion-production-v1/staged-host-deploy-v1" 2>/dev/null)" == "syriac-occasion-production-staged-v1" ]]; then
  bash tools/occasion-production/deploy-staged-google.sh
else
  echo 'STOP: exact existing staged host receipt required; no deployment.'
fi
```

The script independently rechecks the pinned project, service, revision,
private IAM, existing secret versions and Worker anonymous refusals.
The private authenticated host reads the exact signed catalog and both
archives in full, checks the gate remains closed, and refuses the held
catalog, purchase challenge and download routes. There should be no
deployment confirmation prompt and no deployment. If any prompt, unexpected
state or refusal occurs, stop and preserve all resources and receipts. The
full readback can take time and may incur usage charges. Return the two
actual staged-host READY lines or the refusal. Do not initialize pins,
enable commerce, access Play or activate runtime/publication until this
independent post-DDL acceptance and a separate held transition review.

#### MO.6.13b — independent post-DDL staged host acceptance and closeout (2026-12-29)

Operator returned the two success lines from the guarded existing staged
Cloud Run revision verification after the complete live D1 schema migration:

```text
PRODUCTION STAGED HOST READY / FULL ARCHIVE READBACK / GATE CLOSED
PRIVATE CLOUD RUN / DOWNLOAD AND CHECKOUT CLOSED / NO PLAY WRITE / NO REAL ENTITLEMENT
```

Accept the independent post-DDL check and close MO.6.13b. In addition to the
exact local READY receipt and previously verified live 23-object D1 schema,
the existing private staged host and authenticated Worker probe remain
healthy with the new empty commerce schema. The exact signed sequence-1
catalog and both author archive objects (370 FREE, 379 PAID) have passed
full byte readback again. The private host continues refusing business
routes, the D1 gate remains closed, the runtime R2 credential is read-only,
and the revoked staging uploader is not needed. These are operator-reported
results from the existing verification path, not direct assistant access to
the cloud dashboards. No new deployment, Play write, entitlement, mode or
authority pin insertion, or public distribution is accepted by this closeout.

## MO.6.13c — held runtime integration inputs and transition review (2026-12-29)

The production configuration must be reviewed before computing or storing
the immutable authority configuration pin. The existing
`createProductionCommerceAuthority` in
`services/occasion-commerce/production-authority.mjs` derives this pin from
the actual authority hostname, dedicated D1/account/bucket identities,
reviewed paid-policy digest, receipt public key, persistent source HMAC key,
Play app-signing certificate digest set and allowed version codes. It
initializes the ledger/mode, authority pin and gate modules via typed RPC.
It must not be invoked against the live primary database when merely
reviewing configuration: its initializer is not a read-only operation,
and the currently closed RPC gate correctly refuses it.
The configuration review must therefore remain separate from invocation,
pin INSERTs, commerce activation and rollout.

Known, pinned facts to retain:

- `org.syriacplatform` is the intended production Google Play package
  (not the separate commerce fixture or Shhimo); catalog mapping 370 FREE,
  379 PAID / `occasion_379` and the exact signed first catalog/history are
  already verified. No actual production app existence, product registration
  or option ID has been established by these cloud checks.
- The pinned receipt public key and the version-1 Secret Manager receipts
  remain unchanged. The runtime-config version 1 contains the designated
  persistent purchase-source HMAC key from MO.6.11d. The separate authority
  secret also contains source-key material from the original bootstrap;
  explicitly freeze/review the runtime key selection before pin calculation,
  never silently switch or rotate either secret, and never expose secret values.
- The distinct read and acknowledgement service identities were bootstrapped.
  No real Play permissions or calls are implied; acknowledgement approval
  and checkout readiness remain disabled.
- Existing private staged Cloud Run hostname is not automatically the final
  public authority endpoint; review endpoint, host admission, bounded traffic,
  provider credentials and Android trust together before any immutable pin
  or deployment. Do not enable public access to the staged service.

First operator review, strictly read-only: open Google Play Console and
inspect the app inventory. Determine whether the intended production app
`org.syriacplatform` exists, distinguish it from the test/fixture app, and
record its current status (draft/internal test/other track, or absent).
Do not create the app, upload a bundle, create a product, change permissions,
link a project, or publish anything in this review. If present, next review
the exact product and purchase-option identity (if any), current actual
app-signing certificate rather than upload certificate, intended approved
real version code(s), and Play Integrity project/admission configuration.
No guessing from sandbox values. If absent, separately plan its held
registration and internal test setup with explicit operator authorization.
No passwords, private keys, purchase tokens, access tokens or service account
JSON are needed for this inventory check.

This checkpoint is documentation and requirements review only, not a
configuration change or cloud operation. Prepare a separately reviewed held
configuration/composition test once the real identities and missing inputs
are known; any production pin insertion, gate change, IAM or Play write,
deployment, product activation, publication and real entitlement remain held.

#### MO.6.13c — production Play app inventory review (2026-12-29)

The operator reported that the intended production Google Play app is absent
and provided a Play Console app inventory screenshot. It shows the two
separate internal-test applications `org.syriacplatform.sandbox.commerce`
(Syriac Commerce Network Test) and `org.syriacplatform.commerce.fixture`
(SyriacPlatform Commerce Test), and the unrelated published Tahra Baghdede
app `com.polusgajo.tahra`. The operator confirmed that
`org.syriacplatform` is not present in this account. This is operator
evidence, not a global package-availability query. Do not reuse the existing
test or Tahra applications for Occasions.

Read-only source review at `4b041b3` confirms
`platform/androidApp/build.gradle.kts` applicationId and namespace
`org.syriacplatform`, versionCode 1 / versionName 1.0;
`platform/androidApp/src/main/res/values/strings.xml` launcher name
`ܡܥܕܥܕܢܐ`. The existing production APK/AAB packaging guard deliberately
refuses release assembly. Do not bypass it, upload a fixture bundle under
the real ID, or reuse the debug signing key.

Proposed next explicit operator action: create only the new real app
**draft** (no release), using the fixed package ID if the form requests it,
App (not Game), Free download with individual paid in-app occasions
(the previously approved business model, 370 FREE / 379 PAID).
The author's final store display name, default listing language and contact
email are to be confirmed on the Create app form before submission.
Use truthful declarations after operator review. The store display name
need not be identical to the launcher title; proposed bilingual label
`ܡܥܕܥܕܢܐ - Ma'da'dono` is a suggestion, not accepted metadata.
Package IDs are unique and permanent, and an app already offered free
cannot later be converted to a paid-download app under the same ID;
the chosen model is a free app with optional digital in-app purchases.
Official Play Console references reviewed:
https://support.google.com/googleplay/android-developer/answer/9859152
and https://support.google.com/googleplay/android-developer/answer/6334373.

Registration is a distinct Play Console write, not included in the earlier
read-only review or cloud schema acceptance. Obtain the author's decision
on draft creation and review the form first. No app bundle, Play signing
key decision, product, price, release track, public listing, project link,
Play permission, live D1 pin/gate, deployment, R2 write, or real entitlement
is authorized by this documentation checkpoint.

#### MO.6.13c — real app draft created; author-approved name (2026-12-29)

Operator's create-app form showed the exact package `org.syriacplatform`,
App (not Game), Free, and English (United Kingdom), en-GB. Subsequent
screenshots show the new real app dashboard, Play Console app ID
`4976406718028530194`, with the initial internal-testing, setup and
closed-testing tasks. Accept the real app registration as a draft;
no bundle or active release is evidenced by these screenshots. Do not
create another app or reuse the two internal-test fixtures.

The author explicitly corrected the Latin transliteration and confirmed
the final display name **ܡܥܕܥܕܢܐ - M'ad'dono**. In the author's Syriac
explanation, ܥܰܕܥܶܕ is the verb associated with celebrating/participating
in a feast, and ܡܥܰܕܥܕܳܢܳܐ is that which is used in the feast. The vowel
belongs to the ayin, not the initial mim. The older suggested spelling
`Ma'da'dono` is superseded, not an alternate accepted brand spelling.
Use `M'ad'dono` in all new documentation and store metadata; the existing
Syriac launcher label and package ID are unchanged.

The dashboard explicitly requires a closed-testing release, at least 12
continuously opted-in testers for at least 14 days, and a subsequent
application/review for production access. Current screenshot counts zero
opted-in testers. Internal testing remains an available separate step;
it does not satisfy the closed-test requirement. Recruit genuine intended
testers and plan meaningful feedback after a suitable verified build and
app setup; no test release or public production access has been authorized.
Official reference:
https://support.google.com/googleplay/android-developer/answer/14151465

The automatic installer protection choice was discussed because the agreed
offline policy has no time limit; the actual selected setting is not shown
in the post-creation screenshots and remains to be checked. It is separate
from the app's signed catalog, purchase entitlement, and Play Integrity
admission. Do not assume a setting or alter it during an inventory check.

Next read-only operator review: in the new app, inspect Protected with Play
/ Play App Signing (or the equivalent App integrity screen) and determine
whether the actual Play app-signing certificate inventory is already
available or requires first bundle upload. Record all distinct applicable
public app-signing SHA-256 fingerprints including classical/hybrid where
shown, distinguishing the upload certificate; do not change or reuse keys,
enroll/link a new project, accept new signing choices, add products or
upload a bundle during this inventory. Official reference:
https://support.google.com/googleplay/android-developer/answer/9842756

Prepare a separately reviewed dedicated production upload-key process and
held, content-free, non-commerce internal build plan if needed. The release
packaging hold, exact staged archives, private host, and closed D1 gate
remain in effect. No changes to server runtime, payments, entitlement,
R2, source code or author data by this documentation-only checkpoint.

#### MO.6.13c — protected-with-Play app settings inventory (2026-12-29)

The operator's screenshots confirm the actual registered display name
`ܡܥܕܥܕܢܐ - M'ad'dono` and package `org.syriacplatform` in the new
app's Protected with Play page. Actual displayed initial state:
Automatic protection OFF (0/1); Play Integrity API not integrated (0/7);
Play Store protection 6/7 active; Play Billing protection 0/4 active.
Keep automatic installer protection OFF for the accepted offline-use
policy, pending release-specific review; this is not a waiver of the
independent Play Integrity admission, signed content or purchase controls.
No evidence yet of any app-signing fingerprint or upload certificate.
Next expand Play Store protection and inspect Manage Play app signing /
equivalent read-only certificate details; do not start other integrations,
change signing, upload, or grant permissions. This checkpoint records
operator-reported settings only. No further Play or cloud changes.

#### MO.6.13c — Play-generated signing keys exist; fingerprint inventory pending (2026-12-29)

The operator's App signing page screenshots for the new `org.syriacplatform`
app show App signing key In use / Quantum-ready (beta), classical and
post-quantum cryptography key columns, and a previous app signing key
entry dated 29 Dec 2026 with 0% install base (current install base 0.0%).
Thus the signing-key inventory UI exists before our first bundle upload.
No change key operation is needed. The displayed Digital Asset Links
JSON for the exact package currently contains a single public SHA-256
fingerprint `c18ca002d0ef12c5eecee3271cb9b382664cb71061256b7dd35b790228aabf93`
(transcribed from the screenshot, pending clipboard cross-check). This
is not sufficient to classify all applicable signing certificates, and
does not establish the exact certificate set in a real Integrity verdict.
Do not publish the Digital Asset Links snippet or treat it as a source
of runtime authorization.

Next copy (not change) the individual SHA-256 fingerprints from the
current classical and post-quantum key columns and the SHA-256-only
complete list using Copy all certificate fingerprints, including previous
keys. Review deduplicated identities, differentiate upload key, and
later validate the actual Play-delivered build and observed Integrity
certificate set before an immutable configuration pin. No private key,
password, SHA-1, app bundle, link change, Play permission, runtime
activation, or entitlement is needed by this step. No further provider
changes; screenshots/evidence only.

#### MO.6.13c — accepted production signing certificate inventory (2026-12-29)

The operator copied the two current SHA-256 fingerprints separately from
the new app's signing page and the complete SHA-256-only list. Exactly
three distinct well-formed 32-byte public certificate digests were
reported (normalized lower-case hex):

| Console source | SHA-256 |
| --- | --- |
| Current classical | `734da7a5684ad2838a228ce02232614f8157c9575aef56000f36dd2afc6a10c6` |
| Current post-quantum | `67d09e9e0fc712590f19ed7a1da629e68f5af3994d5384b8a4ae85c3c3d76fae` |
| Additional digest in complete list (also Digital Asset Links) | `c18ca002d0ef12c5eecee3271cb9b382664cb71061256b7dd35b790228aabf93` |

The current two values repeat in the complete list; the third matches the
previous screenshot transcription exactly. Accept the inventory, not an
active trusted certificate set. No upload certificate was supplied or
inferred. Do not change Google's keys. As with the sandbox review, the
admission implementation currently compares an exact returned certificate
set. Do not provide the union of all three as if all were simultaneously
observed. The first genuine Play-delivered, approved-version test build
and a securely decoded fresh standard Integrity verdict must establish
the exact applicable set(s), with no entitlement. If multiple sets are
needed, separately review explicit alternatives before configuration pin;
no arbitrary subset or client-selected key. The production pin is still
absent in D1, and no version or certificate is enabled in runtime by this
documentation change.

Next inspect the Play Integrity API setup for `org.syriacplatform`:
Protected with Play > Play Integrity API > Get started, then review the
existing-project linking form. Exact intended project is the separately
bootstrapped `syriacplatform-commerce-prod`, project number
`879756913301`; never select the sandbox project or create a new one.
Do not confirm Link cloud project until the target is verified and the
operator separately approves that configuration change. Linking is
independent of Play purchase/acknowledgement permissions and public app
release. Preserve normal default integrity signals and do not configure
simulated verdicts. Official references:
https://support.google.com/googleplay/android-developer/answer/11395166
and https://developer.android.com/google/play/integrity/setup .
No provider write or access-token request by this inventory checkpoint;
the gate, staged host and private R2 remain unchanged.

#### MO.6.13c — exact Play Integrity project linked (2026-12-29)

Operator pre-confirmation screenshot distinguished the intended
SyriacPlatform Commerce Prod project, number `879756913301`, from the
test project `686953482788`. After the operator confirmed the reviewed
Link project action, the Play Integrity API settings screenshot shows
only `879756913301` listed, daily usage limit 10,000. Accept the real app's
link to `syriacplatform-commerce-prod`. The three required default
responses are ON: App licensing (including LICENSED), Application integrity
(including PLAY_RECOGNIZED), Device integrity (MEETS_DEVICE_INTEGRITY).
Recent device activity, device attributes, Play Protect status and app
access risk are OFF; keep the observed response configuration. Classic
request encryption is managed by Google. No test entry was evidenced;
do not create simulated verdicts. The link is a specific operator-approved
Play configuration change, not a provider purchase call, authentication
proof, entitlement, quota increase, permission grant or publication.
The first genuine Standard Integrity request/decode and applicable signing
certificate set still require a separately reviewed internal build.
No server or D1 gate change was made by this acceptance.

#### MO.6.13d — dedicated local production upload identity (held)

Add `tools/occasion-production/initialize-production-upload-key.mjs` and
`tools/occasion-production-upload-key.test.mjs`. One Windows-only interactive
operator command creates a separate RSA-3072 PKCS12 upload identity with
SHA256withRSA and 10000-day validity. It uses only the native local JDK
keytool password prompt; no password in arguments, environment, log, Git,
or chat. The exact identity is scoped to `org.syriacplatform`, independent
from the already provisioned Google Play distribution signing keys,
debug keys, fixture keys, server receipt authority, and offline content
publisher. Keep the release packaging prohibition unchanged. The utility
has no network or AAB/APK signing/upload capability, and uses
`%LOCALAPPDATA%\SyriacPlatform\OccasionsProductionUpload` only, outside
the repository; no arbitrary external path on its CLI. Require explicit
confirmation, refuse overwrite, unexpected file types, redirected
directories, concurrent/stale lock or unexpected existing state.
Export the public DER certificate, check expected self-signed subject/RSA
key identity and exact file readback, then report the public SHA-256.
If interrupted after key generation and before certificate export, preserve
the existing key; `--resume-public-certificate` exclusively exports the
certificate from the existing key after review. `--verify` re-exports a
temporary public certificate and compares it byte-for-byte to the existing
public file, without creating/replacing a key. Preserve the existing
files/lock on an unexpected failure; do not run a blind retry.

Local verification on Linux Node v24.24.0, OpenJDK 21.0.13.1:
the previous 129-test selected regression suite plus these three new tests
passed (**132 passed, 0 failed, 0 skipped**). The new tests exercise an
actual disposable synthetic RSA key and certificate with real local
keytool, verified equality, refused overwrite, cancelled confirmation,
stale-lock refusal, partial certificate export recovery, mismatch and
redirected directory refusal. Synthetic password is passed only within
the test as a disposable process-environment value; production invocation
uses the native interactive password prompt. Actual Windows prompt
behavior and operator-local key creation are not yet verified; no production
key or real AAB was created by the assistant.

Next operator action, from the clean isolated Windows occasions worktree:

```powershell
cd D:\SyriacPlatform-Occasions
git status --short
git fetch origin
git switch --detach origin/feature/occasions-library
node .\tools\occasion-production\initialize-production-upload-key.mjs
```

Confirm `CREATE MADDONO PRODUCTION UPLOAD KEY` only after checking the
exact app ID. Choose a strong password privately, store it securely,
and preserve a separate encrypted/offline backup of the PKCS12 key; never
upload the private key or send it/password to the assistant or repository.
Enter the same password for the public export. Return only the nonsecret
public SHA-256 and the success/STOP lines:
`MADDONO PRODUCTION UPLOAD KEY READY / AAB NOT SIGNED / NOT UPLOADED / NO PLAY OR CLOUD CHANGE`.
No real release bundle, Play upload/signing change, purchase registration,
D1 pin or mode, gate opening, new provider permissions, R2 change or real
entitlement. The separate held internal-build candidate must be reviewed
before the first legitimate Play-signed app/Integrity observation.

#### MO.6.13d — Windows interactive keytool prompt interruption (2026-12-29)

The operator synchronized source `6a66612`, confirmed
`CREATE MADDONO PRODUCTION UPLOAD KEY` in the Android Studio integrated
Windows PowerShell terminal, and reported that keytool displayed
`Enter keystore password:` but no re-entry prompt/progress after Enter.
Windows interactive handling is not yet accepted. A Node/readline/native
keytool terminal-input interaction is a possibility, not a proven cause.
Do not send the password, type it again without a new explicit prompt,
run another key creation, remove a lock, or replace a potentially created
keystore/certificate. If still stalled, interrupt once with Ctrl+C and
wait for the shell prompt; if not returned, use a separate ordinary
Windows PowerShell window for the read-only inventory. No forced process
termination or local-file deletion is authorized.

Inspect only filenames/metadata and process names/IDs, never key bytes,
password or command-line content:

```powershell
$dir = Join-Path $env:LOCALAPPDATA 'SyriacPlatform\OccasionsProductionUpload'
Get-ChildItem -LiteralPath $dir -Force -ErrorAction SilentlyContinue |
    Select-Object Name,Length,LastWriteTime
Get-CimInstance Win32_Process |
    Where-Object {
        $_.Name -in @('node.exe','keytool.exe','java.exe') -and
        ($_.CommandLine -like '*initialize-production-upload-key.mjs*' -or
         $_.CommandLine -like '*occasions-production-upload.p12*')
    } | Select-Object Name,ProcessId
```

Review whether the key, public certificate, temporary certificate or stale
lock exists and whether the specific operation is still running before any
recovery. If no key was produced, consider a separately reviewed direct
native PowerShell keytool prompt (the prior fixture workflow used that
pattern successfully), retaining the exact new local identity and
no-overwrite behavior. If a key exists, verify/preserve it and never
regenerate it blindly. No completed key creation, AAB signature, Play
upload, provider call or remote change is evidenced by this report.


#### MO.6.13d — accepted lock-only interruption; native prompt recovery (2026-12-29)

The operator's separate Windows PowerShell inventory returned exactly
`.upload-key.lock` (directory, no file length, last write 29 Dec 2026
11:02:53 AM local), no PKCS12, final public certificate or temporary
export, and no matching node/keytool/java process. Accept this evidence
as a stopped lock-only attempt, not a completed identity. The cause of
the integrated terminal's stalled prompt is not proven. Recovery must
recheck the empty lock itself and active operations before changing
anything.

Add `tools/occasion-production/Recover-NativeProductionUploadKey.ps1`.
Run only in a separate ordinary Windows PowerShell 5.1 console, never
under Node's interactive readline or the Android Studio integrated
terminal. It refuses anything other than the exact empty stale-lock
inventory and no matching active process. After explicit operator
confirmation, preserve the old lock by moving its empty directory to
a unique sibling archive; acquire a recovery guard and a fresh exclusive
local lock. The original Node CLI also refuses a recovery guard. No
concurrent key operations are permitted. The native PowerShell call to
keytool uses the same direct invocation pattern that succeeded for
the separate fixture upload identity. Never delete or replace any
existing key or certificate. Only the exact production upload identity
may be generated. The native certificate export is checked by a
bounded noninteractive public-only Node verifier (no keytool/password
prompt under Node, no alternate file/path, no directory creation),
then the canonical public file is read back by SHA-256. Remove the
new empty owned locks only after successful completion; on interruption,
preserve all generated files and recovery locks for review. Preserve
the prior archived lock even on success.

Selected local Linux regression: 132 tests passed, 0 failed, 0 skipped
(Node v24.24.0, OpenJDK 21.0.13.1); the three upload-identity tests also
passed after adding a read-only-path refusal assertion. Coverage includes
real disposable RSA certificate verification, exact temporary public
export name and digest, refusal of arbitrary/oversized files and absent
read-only directory creation. Windows PowerShell 5.1 is unavailable in
the test environment; the native orchestration and prompts remain
unverified until the operator completes them.

Operator next step, only if the isolated Windows worktree is clean:

```powershell
cd D:\SyriacPlatform-Occasions
git status --short
git fetch origin
git switch --detach origin/feature/occasions-library
.\tools\occasion-production\Recover-NativeProductionUploadKey.ps1
```

Require `MADDONO PRODUCTION UPLOAD RECOVERY PRECHECK / EMPTY LEGACY LOCK ONLY / NO ACTIVE KEY OPERATION`
and confirm `RECOVER EMPTY MADDONO UPLOAD KEY`. Enter the strong private
password only at native keytool prompts, re-enter for confirmation and
again for the public certificate export. If there is another unexpected
stall or refusal, stop and preserve the files; do not retry, remove locks,
or switch to the original interactive Node command. Only return the
public fingerprint and success/STOP lines. Expected:
`MADDONO PRODUCTION UPLOAD KEY READY / AAB NOT SIGNED / NOT UPLOADED / NO PLAY OR CLOUD CHANGE`.
No production key creation claimed yet, no release bundle, publication,
D1/R2 mutation, Play call, or real entitlement.


#### MO.6.13d — dedicated production upload identity READY (2026-12-29)

Operator synchronized `38f9e27` in the isolated Windows occasions
worktree. The first direct script launch was refused by the Windows
PowerShell execution policy before the script executed; no recovery
action was evidenced by that refusal. The operator subsequently ran the
reviewed script in an ordinary Windows PowerShell console with a
process-scoped `RemoteSigned` policy, not a persistent user or machine
policy change:

```powershell
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File ".\tools\occasion-production\Recover-NativeProductionUploadKey.ps1"
```

The operator's complete success output shows the exact empty-lock
precheck, no matching active process, explicit recovery confirmation,
prior empty lock preserved, native password and confirmation prompts,
RSA-3072 key generation (SHA256withRSA, 10000 days, reviewed subject),
separate public DER export and successful canonical certificate readback.

- App ID: `org.syriacplatform`
- Store display name: **ܡܥܕܥܕܢܐ - M'ad'dono**
- Public upload certificate SHA-256:
  `99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd`
- Local-only PKCS12: `%LOCALAPPDATA%\SyriacPlatform\OccasionsProductionUpload\occasions-production-upload.p12`
- Public DER: `%LOCALAPPDATA%\SyriacPlatform\OccasionsProductionUpload\occasions-production-upload.cer`
- Alias: `occasionsproductionupload`
- Subject: `CN=SyriacPlatform Occasions Production Upload`

Accept the dedicated local upload identity and this successful actual
Windows PowerShell 5.1 prompt path, based on operator output, not independent
assistant access to the private key. The upload certificate is distinct
from all three recorded Google Play app-signing fingerprints. It is not
a Play Integrity app-signing certificate, a publisher key, a receipt
authority, or evidence of upload-key registration at Google Play. No
password or private-key material was requested or received. Do not
regenerate the identity or rerun recovery after success. Keep an
encrypted, independently protected local/offline backup and securely
retain the password; backup completion has not yet been evidenced.

`MADDONO PRODUCTION UPLOAD KEY READY / AAB NOT SIGNED / NOT UPLOADED / NO PLAY OR CLOUD CHANGE`

#### MO.6.13e — first internal candidate review (held, no bundle yet)

Read-only source review at `38f9e27`:
`platform/androidApp/build.gradle.kts` uses the exact package
`org.syriacplatform`, versionCode 1 and versionName 1.0, and retains the
explicit fail-closed dependency on `refuseOccasionsReleasePackaging` for
release APK/AAB tasks. The release-only MainActivity is a held screen
("The library is not available yet.") which does not inspect author
preview markers or sandbox credentials. The isolated
`occasionProductionCompileCheck` path in `platform/settings.gradle.kts`
allows only `:androidApp:compileReleaseKotlin` and refuses conflicting
author/fixture inputs.

Next prepare a separately reviewed, narrowly gated internal-test
candidate for the actual registered package, without author packages,
real download/purchase/restore routes, test credentials, private keys,
real entitlements or public host activation. Preserve the ordinary
release packaging prohibition; do not bypass it or upload a fixture
under the real ID. Review version, manifest, permissions, dependencies,
asset inventory, release task boundaries, actual signing identity, and
the genuine Integrity test path before a separately confirmed first
local bundle/signing step. Verify the bundle's exact package, version,
public upload signer and absent production content before a separately
confirmed internal Play upload. Any genuine Play-distributed app signing
certificate set and observed Integrity response must be reviewed as
evidence, distinct from the local upload fingerprint; no simulated
production verdict or union of unobserved signing keys. No store
publication, price/product activation, permission grant, D1 pin or
mode, gate opening, R2 change, remote deployment or real entitlement
is authorized by this documentation-only checkpoint.


#### MO.6.13e — held production release compilation accepted (2026-12-29)

The operator reported executing the isolated compile-only check from
the Windows occasions worktree's platform directory:

```powershell
.\gradlew.bat :androidApp:compileReleaseKotlin -PoccasionProductionCompileCheck=true
```

Result: `BUILD SUCCESSFUL in 18s`; 21 actionable tasks, 2 executed,
1 from cache, 18 up-to-date, configuration cache entry reused. Gradle
started a compatible daemon; this is not a failure. Accept the operator's
successful compile-only baseline, not a clean uncached build, package,
signature, installed-device run or verification of actual Play Integrity.
The exact local synchronized commit was not reprinted in this result.
Existing release packaging prohibition remains in effect.

The operator asked where to find the dedicated PKCS12 for backup. Open
`%LOCALAPPDATA%\SyriacPlatform\OccasionsProductionUpload` directly via
the Windows Run dialog; AppData is normally hidden. Copy (do not move)
the PKCS12 and optionally its public DER certificate to independently
protected encrypted offline storage; retain the original and keep the
password securely separate. No backup completion is claimed; never
share the private key or password.

Next narrowly gated internal candidate review remains held as specified
above. No release assembly, signing, publication, Play write, cloud
deployment, D1 or R2 change, gate opening or real entitlement.


#### MO.6.13e — owner reports secure upload-key backup; first held identity candidate (2026-12-29)

The owner confirmed copying both the production PKCS12 and public DER to
a safe place. Accept the operator-reported backup; do not request the
backup path, private key, password or any copy of the files. The precise
backup encryption and restore capability were not independently verified.

Implement a standalone Android Gradle project
`platform/occasionProductionInternal`, isolated from the normal
`:androidApp`, Shhimo, shared engine, author exports and all fixture
modules. The established ordinary production APK/AAB refusal, existing
compile-only path and cloud routes remain unchanged. The separate
project reuses the repository's pinned AGP/SDK versions, but has no
application dependencies (built-in Kotlin explicitly disabled for this
Java-only module), no generated content, permissions, network or
checkout/restore/download functionality, no private key, runtime
configuration, SDK token, or secret. No debug variant. The release
candidate has the real registered app ID `org.syriacplatform`,
versionCode 1, diagnostic versionName `1.0-internal-identity`, minSdk
26 and targetSdk 36. Version 1 is a proposed first internal identity
candidate, not an approved or pinned production commerce version.
If this version is later uploaded to Play it is consumed for release
versioning; genuine subsequent diagnostic/release builds must use a
separately reviewed higher version code if required.

The single local launcher displays M'ad'dono, package/version,
installer source and current installed APK signer public SHA-256
digest(s) obtained from the platform PackageManager. No actual verdict
is requested and no token is created or exposed. This local evidence
does not establish Play licensing or an Integrity app-signing verdict.
Do not treat it as authority configuration, ownership or access.
The first candidate is deliberately an identity/install diagnostic
instead of a stub with guessed backend URL or unsafe token export.
A genuine fresh Standard Integrity request/decode will require a
separately reviewed follow-on diagnostic build and secure authenticated
backend path before a real runtime pin. No verdict simulations or
server-side writes are enabled now.

The only accepted standalone Gradle invocation is
`:bundleRelease -PoccasionProductionInternalCandidate=held-v1`
with cache disabled and rerun tasks, with no injected signing properties
and no conflicting project mode. The distinct release signing config is
null, not a fallback to debug or upload credentials. The Windows wrapper
requires a clean worktree and absent isolated build output and local
project settings, explicit operator approval, fresh output, checks
source commit/readback and prints the exact local result. No keys are
accessed. The new Java source-mode auditor uses standard ZipFile and
a bounded AAPT2 protobuf XML reader, checks the actual archived manifest
for exact package/version/SDK, no permissions, single launcher,
nondebuggable/backup disabled/cleartext disabled, and reads complete
bounded ZIP entries with size/CRC checks and exact paths. It refuses
other modules, assets, native libraries, signature entries and
unexpected file inventory; verifies the identity activity descriptor
in DEX and reports exact file SHA-256/size. This is an artifact boundary
check, not a full DEX security audit or a cryptographic signing proof.
It deliberately fails closed upon unfamiliar AGP entries; preserve and
review unexpected outputs instead of weakening it or retrying blindly.
AAPT2 schema reference:
https://android.googlesource.com/platform/frameworks/base/+/master/tools/aapt2/Resources.proto
AGP 9.0 Java-only option reference:
https://developer.android.com/reference/tools/gradle-api/9.0/com/android/build/api/dsl/ApplicationExtension

Local selected tests: 10/10 passed with OpenJDK 21 source-mode audit and
Node v24, including a **synthetic** proto/ZIP positive fixture and
wrong-package/version, permission, debug, component, raw/compiled
mismatch, asset and signature refusals. The standalone Gradle source
guard test also passed after explicitly disabling built-in Kotlin.
No Android SDK/Gradle installation or Windows PowerShell runtime is
available here; the actual Gradle build, PowerShell wrapper, real AAPT2
manifest and device behavior are not yet validated. The prior ordinary
app code and release hold were not changed.

Next, operator local unsigned build only, from ordinary Windows
PowerShell in the isolated repository, if clean:

```powershell
cd D:\SyriacPlatform-Occasions
git status --short
git fetch origin
git switch --detach origin/feature/occasions-library
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File ".\tools\occasion-production\Build-HeldProductionInternalCandidate.ps1"
```

Confirm only `BUILD HELD MADDONO INTERNAL CANDIDATE` after reviewing
the package/version and source. Do not provide any password. Return
the local source commit, actual auditor result, unsigned digest/size
and success or STOP. Expected final marker:
`HELD MADDONO INTERNAL AAB VERIFIED / UNSIGNED / NOT UPLOADED`.
The next separately approved action after review of the exact unsigned
bundle is dedicated local upload-key signing; no Play upload, access
change or release is implied. No publication / D1 or R2 write /
provider purchase call / real entitlement / gate change.


#### MO.6.13e — first unsigned AAB built, narrow metadata audit STOP (2026-12-29)

The operator reported the reviewed standalone Android build succeeded in
1m 15s, 46 actionable tasks, all 46 executed. The post-build exact-name
and source checks reached the independent AAB auditor, which refused
the previously unlisted ZIP entry
`BUNDLE-METADATA/com.android.tools/d8.json`. No success marker or final
unsigned digest/manifest acceptance was printed. Preserve the existing
unsigned candidate and build outputs. Do not rerun Gradle, sign, upload,
edit the ZIP, or remove build files. No production release, Play write,
D1/R2 mutation, gate opening or real entitlement is evidenced.

Read-only upstream review confirms that this path is a recognized D8
compiler metadata item in Google's bundletool and Android build tests:
https://github.com/google/bundletool/blob/master/src/main/java/com/android/tools/build/bundletool/model/BundleMetadata.java
https://android.googlesource.com/platform/tools/base/+/154a6576ba07befb69dc9e9e8fdf42fbffcbb081/build-system/integration-test/application/src/test/java/com/android/build/gradle/integration/r8/R8FromMavenD8MergingTest.kt
The filename alone does not establish the actual bytes or establish the
rest of the AAB inventory. The conservative refusal is intentional.
Next inspect the exact existing bundle read-only: size and SHA-256,
all ZIP entry names and lengths, and only the bounded D8 compiler
metadata text. Review its actual options (release, min API) and
inventory before narrowly accepting that specific compiler metadata.
Do not accept an unrestricted metadata directory or relax the manifest,
assets, signing and module checks. Re-audit the identical retained
unsigned bytes, no rebuild. Actual AAPT2 manifest acceptance still
pending. User's backup remains reported, and all earlier held cloud and
Play checkpoints are unchanged.


#### MO.6.13e — retained unsigned AAB inventory accepted; exact read-only re-audit pending (2026-12-29)

The operator's read-only archive inventory reports the actual retained
`occasionProductionInternal-release.aab` is 6,710 bytes, SHA-256
`63eb599f0d7ff63d9b0f736d3c52b28084df93f1182e84e2b0ab97645251af79`.
Exactly these nine paths and uncompressed lengths were reported:

| Entry | Bytes |
| --- | ---: |
| `BundleConfig.pb` | 628 |
| `BUNDLE-METADATA/com.android.tools.build.libraries/dependencies.pb` | 97 |
| `BUNDLE-METADATA/com.android.tools.build.gradle/app-metadata.properties` | 56 |
| `BUNDLE-METADATA/com.android.tools/d8.json` | 78 |
| `base/dex/classes.dex` | 6532 |
| `base/root/META-INF/com/android/build/gradle/app-metadata.properties` | 56 |
| `base/root/META-INF/version-control-info.textproto` | 46 |
| `base/manifest/AndroidManifest.xml` | 2000 |
| `base/resources.pb` | 148 |

Exact operator-reported D8 text (78 UTF-8 bytes):
`{"options":{"minApiLevel":"26","isDebugModeEnabled":false},"version":"9.0.32"}`.
This is consistent with the reviewed minSdk 26 and release mode, not a
cryptographic signature or Play Integrity verdict. Android upstream
identifies the two root META-INF files as AGP app and VCS metadata:
https://android.googlesource.com/platform/tools/base/+/719b3d9d01b419786f3411dd8f6b4fc4f73b92f5/build-system/builder/src/main/java/com/android/builder/internal/packaging/IncrementalPackager.java
https://android.googlesource.com/platform/frameworks/support/+/df7f4fe259f69830f0b4b29173bb0d86bbcc8e68/development/aabReport/src/main/kotlin/androidx/aab/AppMetadataPropsInfo.kt
Inventory and D8 text are operator evidence; the full actual bundle,
other entries and protobuf manifest have not been independently
read by the assistant. Do not treat inventory alone as full acceptance.

Narrowly extend the auditor with only these three exact known extra
entry names. Check literal D8 bytes, strict bounded AGP 9.0.1 app
metadata, matching root/bundle app metadata, and bounded nonempty UTF-8
VCS text. No broad root/META-INF or BUNDLE-METADATA prefix permission;
retain the CRC, DEX, manifest, no permissions/assets/signatures/modules
and all other original refusal checks. Add `--review-retained` with
the fixed operator-reported SHA-256, file length, and exact 9-entry
names/lengths. Hash before/after read. Only that mode is requested for
this existing candidate. The newly added read-only
`Verify-RetainedProductionInternalCandidate.ps1` also checks unchanged
physical file and digest before/after invoking the auditor, with no
Gradle, signature, key access, upload, ZIP extraction or output mutation.

Selected Java source-mode/Node synthetic audit tests: 16 passed, 0 failed,
including the 10 original cases, accepted exact observed compiler
metadata fixture, refused debug/min API changes, inconsistent duplicate
app metadata, unrelated root metadata and a nonmatching retained bundle.
The test metadata other than the D8 value is synthetic; tests do not
claim inspection of actual operator bytes or acceptance of the actual
protobuf manifest. Windows PowerShell runtime remains unavailable
here. Normal standalone build and ordinary app packaging guards stay
unchanged.

Next from the clean isolated worktree (preserve the ignored build
directory and existing AAB):

```powershell
cd D:\SyriacPlatform-Occasions
git status --short
git fetch origin
git switch --detach origin/feature/occasions-library
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File ".\tools\occasion-production\Verify-RetainedProductionInternalCandidate.ps1"
```

Expected first precheck, then actual manifest/base/entry and unchanged
digest acceptance:
`RETAINED EXACT SHA-256 / 6710 BYTES / 9 FILES / D8 RELEASE METADATA VERIFIED`
and `HELD MADDONO INTERNAL AAB VERIFIED / UNSIGNED / NOT UPLOADED`,
then `RETAINED AAB UNCHANGED / NO BUILD / NO SIGNING / NO PLAY WRITE / NO CLOUD CHANGE`.
If any unexpected result occurs, preserve the bundle, do not retry
blindly or rebuild. Signing is a separate reviewed and approved action
only after the actual audit succeeds. No publication, real entitlement,
Play write, D1/R2 change or production gate activation.


#### MO.6.13e — retained AAB hash/ZIP review reached manifest parser; text-node STOP (2026-12-29)

The operator synchronized audit commit `50ea110111d1525d035eb22ba07bca95f740938f`.
The read-only retained precheck of the 6,710-byte AAB completed and
the Java auditor reached the protobuf manifest parsing stage; there it
refused with `Unexpected manifest text`. By the audited control flow
the exact hash/size precheck, nine-entry inventory, bounded CRC
readback, D8/AGP metadata checks and identity DEX check have passed
before the parser refusal. The final re-read and full acceptance
marker have not yet been emitted. The AAPT2 XmlNode schema explicitly
permits text nodes:
https://android.googlesource.com/platform/frameworks/base/+/master/tools/aapt2/Resources.proto
Whitespace formatting is a plausible explanation but is not proven
until the actual 2,000-byte compiled manifest is reviewed. Do not
blindly suppress text-node errors or relax permission/component/identity
checks. No new build, signing, Play upload, publication, gate/D1/R2
change or entitlement was made. Preserve the exact existing AAB,
not a recreated file.

Next obtain the actual compiled manifest bytes via a bounded read-only
ZipFile read of `base/manifest/AndroidManifest.xml` (size exactly 2000),
encoded as Base64 for transfer, or if the operator chooses, the small
unsigned content-free diagnostic AAB as a private chat attachment.
Never request the PKCS12, password or any signing material. Verify
the manifest byte count, and if the actual AAB is provided, the full
previously reported SHA-256 before local analysis. Inspect the actual
protobuf structure and test any narrowly scoped whitespace-node
handling, retaining refusal for non-whitespace text, mixed
element/text, unknown permission/component and all previous checks.
Do not change the audit source or claim final acceptance until
the actual data has been reviewed.


#### MO.6.13e — actual retained unsigned production identity AAB independently verified (2026-12-29)

The operator supplied the actual previously retained content-free unsigned
AAB through the private conversation, not the signing key. Before any
analysis, the assistant independently matched the complete file length
(6,710 bytes) and SHA-256
`63eb599f0d7ff63d9b0f736d3c52b28084df93f1182e84e2b0ab97645251af79`.
The 2,000-byte archived protobuf manifest has SHA-256
`3fedaca73849a8906d3763911bd0446ec7ed05bb619d93cb9bd6995526e7a0dd`.
Read-only field inspection identified the exact parser refusal: AAPT2
retains indentation/newline child text nodes (direct field 2 with optional
source-position field 3), not unexpected manifest content. The original
auditor reproduced the operator STOP on the identical AAB.

Amend only the manifest tree reader to ignore child nodes containing
exclusively XML whitespace (ASCII space, tab, CR, LF) and no element or
unknown fields; a text root, mixed text/element, malformed or duplicate
field, and non-whitespace bytes remain refused. No identity, permission,
SDK, component, entry allowlist, CRC, metadata, or retained digest
restriction is removed. The whitespace fixtures reproduce the actual
AAPT2 text-node structure with a synthetic source position.

The amended auditor ran in `--review-retained` mode on the complete
operator-provided AAB with OpenJDK 21; it returned exit code 0:

```text
RETAINED EXACT SHA-256 / 6710 BYTES / 9 FILES / D8 RELEASE METADATA VERIFIED
APP_ID=org.syriacplatform
VERSION_CODE=1
VERSION_NAME=1.0-internal-identity
MIN_SDK=26 / TARGET_SDK=36
MANIFEST: SINGLE LAUNCHER / NO PERMISSIONS / NO BACKUP / NONDEBUGGABLE
BUNDLE: BASE ONLY / NO ASSETS OR NATIVE LIBRARIES / NO SIGNATURE ENTRIES
UNSIGNED_AAB_SHA256=63eb599f0d7ff63d9b0f736d3c52b28084df93f1182e84e2b0ab97645251af79
UNSIGNED_AAB_BYTES=6710
HELD MADDONO INTERNAL AAB VERIFIED / UNSIGNED / NOT UPLOADED
```

Independent SHA-256 readback after the audit also matched. The actual
unsigned artifact is independently accepted at the defined audit
boundary; no full DEX security analysis, official bundletool validation,
Android installation, Play licensing, or Integrity verdict is claimed.
No AAB or private-key bytes are committed to GitHub. The Windows wrapper
is unchanged and not executed here. Next, synchronize the corrected
auditor in the clean isolated worktree and run only the read-only
`Verify-RetainedProductionInternalCandidate.ps1` again on the existing
original AAB to confirm the local copy. No Gradle rebuild. On the
operator's successful unchanged-file marker, proceed to a separately
reviewed local signing action using the dedicated upload key, preserving
the unsigned file. No signing or Play upload has been performed; no
production publication, Cloud Run, D1/R2 mutation, gate activation,
commerce provider call, or real entitlement.

Regression suite: **26 passed, 0 failed** (Node v24.24.0, OpenJDK
21.0.13.1). Includes the original 16 tests plus the new positive
whitespace/source-position case and nine negative cases (ordinary and
non-XML whitespace distinctions, invalid UTF-8, mixed element/text,
unknown and duplicate fields, text root, permission and component
amid formatting). These synthetic tests complement, not replace, the
completed actual retained-AAB audit above.


#### MO.6.13e — retained AAB accepted on the operator's Windows machine (2026-12-29)

Operator ran the corrected read-only wrapper at commit
`a2fdca8b86f35c189a09ef9e26c25cbb73a81102` and reported both final markers:
`HELD MADDONO INTERNAL AAB VERIFIED / UNSIGNED / NOT UPLOADED` and
`RETAINED AAB UNCHANGED / NO BUILD / NO SIGNING / NO PLAY WRITE / NO CLOUD CHANGE`.
All nine exact entries and the full SHA-256
`63eb599f0d7ff63d9b0f736d3c52b28084df93f1182e84e2b0ab97645251af79`
(6,710 bytes) matched the independently verified actual attachment.
Accept the held unsigned identity candidate on both machines. No real
app installation, Play signer evidence or runtime admission is claimed.

#### MO.6.13f — prepare dedicated local upload signing, still held (2026-12-29)

The next narrowly guarded action is to use the previously created
dedicated production upload PKCS12 (alias `occasionsproductionupload`)
only on the exact retained unsigned version 1, not the production
ordinary app, a sandbox fixture, or a Play app-signing key. The approved
public upload certificate DER SHA-256 is
`99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd`.
It remains distinct from the Play-managed APK signing certificate(s).
No credential is provided to the assistant or stored in Git.

New `tools/occasion-production/Sign-HeldProductionInternalCandidate.ps1`
runs the existing retained audit, requires a clean worktree descending
from the accepted audit source, checks the pinned local public DER, the
unchanged original AAB and absence of any prior signing output/active
key operation, and requests exact operator confirmation. It creates an
exclusive ignored build subdirectory only after consent, then uses
native keytool and jarsigner prompts directly from Windows PowerShell
(no password in script, arguments, environment or pipeline). It
readbacks the public certificate from the actual keystore before using
the alias. Enter the same existing keystore password at each prompt.
Jarsigner explicitly uses SHA-256 and SHA256withRSA, writes only the
separate pending file, and never rewrites the unsigned AAB. The
self-signed upload certificate and no timestamp are intentional for
this local upload artifact; no public CA or timestamp service is used.
Official Java reference:
https://docs.oracle.com/en/java/javase/21/docs/specs/man/jarsigner.html

New `HeldProductionInternalSignedBundleAudit.java` verifies the whole
signed archive independently with Java JarFile verification, matching
each of the nine original entry bytes, size, CRC and SHA-256 manifest
digest and requiring exactly one verified CodeSigner per payload entry,
its exact pinned public DER certificate and no timestamp, plus exactly
three expected root META-INF signature files. No unsigned extra files
or modified payload permitted. Signed and unsigned files must be
distinct; hash/length readback plus unchanged key/certificate and
source are checked. Only then move the pending file (no overwrite)
to `platform/occasionProductionInternal/build/held-signed-v1/occasionProductionInternal-v1-upload-signed.aab`.
Never retry over an existing signing directory; preserve partial files.
The wrapper intentionally does not have upload, build, key generation,
permission, real purchase or remote operations.

Next, operator in ordinary Windows PowerShell (not an IDE terminal if
native password input previously stalled), clean isolated worktree:

```powershell
cd D:\SyriacPlatform-Occasions
git status --short
git fetch origin
git switch --detach origin/feature/occasions-library
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File ".\tools\occasion-production\Sign-HeldProductionInternalCandidate.ps1"
```

Confirm only `SIGN HELD MADDONO INTERNAL AAB`, after review, and enter
the password at native prompts only. Expected final marker:
`HELD MADDONO INTERNAL SIGNED AAB READY / ORIGINAL UNCHANGED / PINNED UPLOAD SIGNER / NOT UPLOADED`.
Report the signed file digest/bytes/path and final marker, or STOP.
No Play submission or publishing is implied. Upload to the internal
test track of the correct app remains a separate reviewed and approved
step; production gate remains closed.


Signing rehearsal results: **11/11 passed** with a synthetic nine-entry
ZIP, and **11/11 passed** again using a temporary copy of the actual
operator-supplied exact retained AAB (OpenJDK 21.0.13.1, Node 24.24.0).
Both runs used two disposable local RSA-3072 test identities and the
JDK jarsigner module, not the real production key. The Java signed-audit
CLI's production pins rejected the disposable identity. Tests covered
correct signature, public DER mismatch, wrong signer, absent signature,
changed original, modified signed bytes, extra file, missing signature
block, and a valid signature on different payload; also wrapper source
guards. The actual supplied original SHA-256 matched after the rehearsal.
Temporary signed specimens and test keys were removed, never uploaded.
Windows PowerShell and the real production keystore were not available
here; the actual native prompt flow and actual production signing
remain operator actions. No Play access, production-signer artifact
creation, deployment or production state change has occurred.


#### MO.6.13f — actual dedicated production upload signature READY (2026-12-29)

The operator ran the native Windows signing wrapper at
`667b38bc0ee4735f3d134b8afb400949ed20b6df` and explicitly confirmed
`SIGN HELD MADDONO INTERNAL AAB`. The retained unsigned audit passed
again with the same 6,710-byte digest. Native keytool exported the
public certificate from the actual keystore, native jarsigner returned
`jar signed.` with the expected self-signed certificate warning,
and the independent signed-AAB audit and final unchanged readback
succeeded. Operator reported:

- App: `org.syriacplatform`, version code 1,
  version name `1.0-internal-identity`, min SDK 26 / target SDK 36.
- Original unsigned SHA-256:
  `63eb599f0d7ff63d9b0f736d3c52b28084df93f1182e84e2b0ab97645251af79`
  (6,710 bytes), unchanged.
- Public upload certificate SHA-256:
  `99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd`.
- Exact signed AAB SHA-256:
  `d79cd9fa71f2c6112327f1506d70ac4cae0c83b47f132309b08b7298fd1f6be7`
  (9,958 bytes).
- Signed artifact:
  `platform/occasionProductionInternal/build/held-signed-v1/occasionProductionInternal-v1-upload-signed.aab`.
- `SIGNED AAB: EXACT 9 PAYLOAD ENTRIES / 3 SIGNATURE ENTRIES / VERIFIED SINGLE UPLOAD SIGNER`.
- `HELD MADDONO INTERNAL SIGNED AAB READY / ORIGINAL UNCHANGED / PINNED UPLOAD SIGNER / NOT UPLOADED`.
- `NO PLAY WRITE / NO CLOUD CHANGE / NO PUBLICATION / NO REAL ENTITLEMENT`.

Accept the actual local signing checkpoint based on the operator's
verified output. The assistant independently audited the unsigned
attachment and previously rehearsed with temporary test keys, but has
not received or independently read the actual signed artifact bytes
(fingerprint reported by the operator's audited script). Do not rebuild,
sign again, reuse the password, or upload the unsigned candidate.
No real Play upload or registration, Play-distributed APK signer,
Integrity response, licensing evidence, purchase or entitlement is
established. Keep the dedicated private key and backups local.

#### MO.6.13g — bounded next action: internal testing draft only (2026-12-29)

The next operator-approved Play change is intentionally limited to
creating/saving the first internal testing release draft for the exact
existing M'ad'dono app (`org.syriacplatform`, Play Console app ID
`4976406718028530194`) and uploading ONLY the above 9,958-byte
upload-signed AAB after read-only hash verification. This can register
the uploaded artifact/version and, for the first upload, the upload
identity/package with Google Play, so it is a real Play Console write,
not publication; do not re-upload or change keys if any issue is shown.
Use Test and release > Testing > Internal testing > Create new release
(or edit its known draft) > App bundles; retain the existing Play-managed
app-signing configuration. If asked to change a signing key, configure a
new identity, accept unexpected terms, or complete unrelated setup,
stop and review the screen before proceeding. Use the version name as
release name and minimal factual diagnostic-only notes if required.
Save as draft only; no Next/rollout/Publish/Send for review action,
no other track, no testers or service-account permission changes, no
products, no policy declarations beyond existing setup. If the draft
option or upload validation is unclear, stop and report screenshots.
Official workflow:
https://support.google.com/googleplay/android-developer/answer/9859348?hl=en
https://support.google.com/googleplay/android-developer/answer/9845334?hl=en

After the draft is accepted, separately review the console artifact
and upload certificate; do not infer that a draft is installed or
published. The actual internal distribution to the operator's test
account and Play-installed signer/installer observation require a
separate approved step. The identity launcher intentionally does not
request real Integrity verdicts or enable any commerce functionality.
Gate closed; no publication, D1/R2/Cloud Run change, product change,
real entitlement, or production runtime admission. No Play operation
has been performed by the assistant.


#### MO.6.13g — signed identity AAB accepted into saved internal testing draft (2026-12-29)

The operator supplied screenshots of the intended M'ad'dono Play Console
app `4976406718028530194`, internal track `4701471269401723394`,
release `1` on its prepare page. The single app-bundle row shows:
version code 1 (`1.0-internal-identity`), API levels 26+, target SDK 36,
four screen layouts, all ABIs, one required feature; the UI marks the
bundle "Enhanced" with 1 of 4 enhancements active. No conclusion is
drawn about the specific enhancement from this view alone. The release
name and en-GB diagnostic-only release notes match the planned values.
The UI shows saved changes, the draft-discard control and the enabled
preview/Next control; the Save as draft control is disabled because
there are no outstanding changes. Acceptance of this uploaded bundle
into the internal draft is evidenced; there is no rollout, public
release, tester installation, or proof of Play Integrity/licensing from
these screenshots. The exact local signed digest was recorded in the
previous checkpoint, not independently read back from Google's UI.

Preserve the draft and both local AABs; do not re-upload, rebuild or
change signing keys. Next read the App signing page of the same app
(Protected with Play > Play Store protection > Manage Play app signing)
without any settings change. Obtain the registered **upload key
certificate** SHA-256 and compare with
`99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd`.
Reconfirm the distinct Play-managed app-signing key inventory against
the previously documented classical, PQC, and previous certificate
fingerprints. Source:
https://support.google.com/googleplay/android-developer/answer/9842756?hl=en-GB
The upload-key and app-signing identities must not be conflated.
If registration has not yet appeared, or any mismatch or new signing
configuration prompt is shown, stop and review. After certificate
review, inspect the internal release preview and any errors/warnings
without clicking rollout, Publish or Send for review; a narrowly
scoped internal test distribution would require a separate decision.
No production publication, D1/R2/Cloud Run change, commerce product
activation, real entitlement or gate change. Operator performed only
the bounded Play draft upload/save; assistant performed documentation
only, not any direct Play Console action.


#### MO.6.13g — production upload certificate registration MATCHED (2026-12-29)

Following the accepted version-1 internal draft upload, the operator
copied the SHA-256 of the Play Console Upload key certificate:
`99:CC:F9:6B:E9:92:F2:55:BA:3F:E7:2B:C5:02:FD:46:FC:FA:B1:98:C0:C1:32:5A:B9:15:BC:0D:59:48:8A:CD`.
Normalize case and remove colon separators; exact equality to the
previously verified dedicated local DER/signature fingerprint
`99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd`
confirmed. Accept Console registration of the upload certificate on the
basis of operator-provided fingerprint, not as an independently obtained
Console API response or evidence of the installed APK signer. The
previously inventoried Play-managed signing certificates remain
separate; no fresh signing-key inventory or device evidence is supplied
in this message. Do not change any key or authority configuration.

Next revisit the existing saved internal release draft and select
Next (preview and confirm only); review all errors/warnings, bundle
version and target track. No rollout, Publish, Send for review or
tester change at this checkpoint. Reconfirm the existing distinct
Play-managed signing certificate inventory before trusting any future
installed APK signer; no production pin yet. Gate closed; no Play
write in this read-only certificate check, no production publication,
D1/R2/Cloud Run change, product enablement or real entitlement.


#### MO.6.13g — internal release preview reviewed; single tester needed (2026-12-29)

The operator supplied preview-and-confirm screenshots for the same
internal release 1 (track `4701471269401723394`). The console shows
two warnings and no displayed blocking errors: no testers specified,
and no deobfuscation mapping for version code 1. Release delivery
estimate for new installations is 22 KB; exact bundle table shows
version 1 (`1.0-internal-identity`), API 26+, target SDK 36, four
screen layouts, all ABIs, one required feature, Enhanced. Diagnostic
en-GB notes are unchanged. The visible "Save and publish" action
would publish immediately to the selected testing track; it has not
been taken. Do not click it yet.

The mapping warning is accepted for this diagnostic candidate only:
verified `platform/occasionProductionInternal/build.gradle.kts` at
`e2f252d02603fb944cb58887c7c9b3b1c5b0e483` explicitly sets
`isMinifyEnabled = false` for release and uses no obfuscation
configuration. No mapping file is expected; do not rebuild or generate
a fictitious mapping. Before actual internal distribution, authorize
only the operator's own Google account used on the intended test
phone, through Internal testing > Testers. A dedicated email list
(e.g. `Maddono Internal Identity`) containing only that account limits
the initial scope; do not select a shared fixture list or add other
people. Use the official required feedback email if prompted, chosen
by the operator. Save tester configuration only, then review the
existing draft preview to confirm the no-testers warning is resolved.
No credentials or tester email need be shared with assistant.
Official procedure:
https://support.google.com/googleplay/android-developer/answer/9845334?hl=en

No other track, no public release, no license tester or billing
permission change. Actual internal rollout remains a separate review
and explicit decision. Reconfirm previously documented Play-managed
signing fingerprints before trusting installed signer evidence. No
D1/R2/Cloud Run change, gate activation, provider calls, real
entitlement or production admission is requested or evidenced.


#### MO.6.13g — dedicated single-tester list visible; track save pending (2026-12-29)

Operator screenshots of the correct internal testing track show
`Inactive / Draft release: 1.0-internal-identity`, 1 of 3 setup tasks
complete. The newly created `Maddono Internal Identity` list contains
one user and is the only selected list; other available email lists
remain unselected. The blue Save button is still visible, so the
track selection has not been verified as persisted. No individual
email address is recorded. The console's temporary-name notice is
expected until app setup and review are complete. Test opt-in link
is not available while the release is unpublished.

Next save only the tester selection on the Testers tab, verify it
persists, and revisit the existing internal draft preview. Confirm
only the previously accepted deobfuscation warning remains. No
publication, no test link sharing, no production authority/commerce
or cloud mutation. Do not describe the internal release as active
until its separately approved rollout is actually observed.


#### MO.6.13g — one-account internal testing selection saved (2026-12-29)

The operator's latest screenshot of the existing M'ad'dono Internal
testing Releases tab shows 2 of 3 setup tasks complete, with
Select testers and Create a new release checked. The preceding
screenshot showed only the one-user `Maddono Internal Identity` list
selected; the saved-task indicator now confirms tester selection.
Release `1.0-internal-identity` remains Draft, version code 1,
18,551 supported Android devices displayed. This is compatibility
information, not distribution to that many devices. No active release
or installation is evidenced.

The next operator decision is expressly limited to internal
distribution of the existing content-free diagnostic version 1 to
the sole chosen test account. Reopen Preview and confirm the release
and verify that only the already accepted no-mapping warning remains
and no new warnings/errors or alternate track is present. If the
operator chooses to proceed under this narrow scope, Save and publish
on this internal track only is the intended real Play release action;
otherwise preserve the draft. The release action does not authorize
public production publication, other tracks, new testers, a product
or authority change, or opening the production gate. If any other
prompt, warning or problem appears, stop for review. Report the actual
Console state after confirmation; no opt-in or installed signer is
claimed yet. Once internal distribution is available, use the
operator's eligible Play account and its opt-in link, verify package,
installer and installed signer from the diagnostic; do not sideload
or uninstall an existing app without separate review. The historic
Play-managed signer inventory must be rechecked before trusting
installed identity, distinct from the verified upload certificate.
No D1/R2/Cloud Run changes, real entitlement, Integrity request or
production runtime admission at this stage.


#### MO.6.13g — first identity release ACTIVE on internal testing only (2026-12-29)

The operator supplied Play Console screenshot after the bounded
internal rollout decision. The same app and Internal testing track
`4701471269401723394` now show `Active`, latest release
`1.0-internal-identity`, `Available to internal testers`, one version
code (1), `Not reviewed` and 18,551 supported devices. Console displays
release date 29 Dec, 16:36 (displayed time; timezone not asserted).
Temporary app name `org.syriacplatform (unreviewed)` is expected.
Accept the actual internal test publication on the selected track
only, not public Production publication, review approval, installation
or real Integrity/commerce validation. The prior selected dedicated
one-user list limits intended availability; no broader tester list
or track promotion is requested. Preserve the release and both AABs.

Next go to the Testers tab and use the displayed opt-in link from the
same Google account authorized on the phone; join the test then
install through Google Play. Do not sideload, create a new release,
promote this release or remove an existing conflicting installed app
without separate review (uninstall may delete local data). If link
availability/installation fails, wait for processing or report the
actual message. Official procedure:
https://support.google.com/googleplay/android-developer/answer/9845334

Open the installed identity diagnostic and report its selectable
public Package, Version code, Version, Installer and Current installed
APK signer SHA-256 fields. Expected package `org.syriacplatform`,
version code 1, version `1.0-internal-identity`, Play installer
`com.android.vending`. Compare current installed signer(s) with the
previous Play-managed app-signing certificate inventory, rechecking
that inventory in Play Console; do not compare against the local
upload-key certificate as an authority. This screen is local evidence
only, not an Integrity or licensing verdict. No real content,
download, purchase or restore enabled, no production gate or
authority mode/pin change, no real entitlement, D1/R2/Cloud Run
write or public publication. No assistant-side Play action.


#### MO.6.13g — initial internal test link not yet usable (2026-12-29)

After confirmed active internal release, operator reports opening the
copied link on the phone still shows `Item not found`. No successful
opt-in or installation is evidenced; the exact destination (web opt-in
versus store listing), account used in browser and Play Store, and
elapsed propagation time are not yet established. Do not infer build,
certificate or backend failure from this alone. Google documents that
the first test link may take several hours to reach testers:
https://support.google.com/googleplay/android-developer/answer/9845334

Next check the dedicated list remains selected, use the actual
`Join on the web` opt-in URL from the Testers tab in the phone browser
with the authorized Google account, confirm the opt-in state before
following the Play Store link, and ensure the same account is selected
in Play Store. If opt-in itself is unavailable, allow first-release
propagation and report the exact screen and elapsed time. No rebuild,
resigning, re-upload, key or tester-list change, store policy change or
uninstall is indicated. Production gate, cloud resources, downloads,
purchases and entitlements remain held.


#### MO.6.13g — Play listing reachable; existing non-Play installation blocks installation (2026-12-29)

Operator phone screenshot now shows Google Play listing
`org.syriacplatform (unreviewed)`; prior Item not found resolved at
least to listing visibility. Play shows Uninstall rather than Install
and states that the app currently installed on this device did not
come from Google Play. This is consistent with a prior development
installation of the same package. Its specific installed version,
signer, local content, installer source details and update
compatibility are not independently established yet; do not infer
successful installation of the Play identity build.

Preferred data-safe route: use a separate compatible Android test
device with the authorized tester account and no existing
`org.syriacplatform` installation, then install the internal
diagnostic directly from Play. If using this phone, establish whether
the current app and its local content/settings are disposable or
safely preserved before operator explicitly chooses to uninstall.
Uninstall removes app-specific data; the new identity diagnostic is
not the full content app and is not a data migration.
https://developer.android.com/training/data-storage/app-specific

No uninstall, clear-data, sideload, key change, re-upload or other
action has been performed by assistant. Original diagnostic release
remains available to internal testers only; production gate and
commerce remain held. Actual Play-installed identity still pending.


#### MO.6.13g — Play-delivered v1 installation identity observed (2026-12-29)

The operator confirms the previous installation was the disposable
Occasions development build generated directly onto the phone by
Android Studio over USB. The operator intentionally removed it and
installed the internal identity release from Google Play, reporting
no issue. The new running diagnostic screenshot reports:

| Local diagnostic field | Observed value |
| --- | --- |
| Package | `org.syriacplatform` |
| Version code | `1` |
| Version | `1.0-internal-identity` |
| Installer | `com.android.vending` |
| Current installed APK signer SHA-256 | `67d09e9e0fc712590f19ed7a1da629e68f5af3994d5384b8a4ae85c3c3d76fae` |

The installed signer digest exactly matches the current post-quantum
certificate fingerprint previously reported from Play Console in
MO.6.13c; it is distinct from the classical and additional app-signing
digests and the locally held upload certificate
`99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd`.
Accept the observed local installation identity for the actual
Play-delivered internal v1 diagnostic. Do not infer an Integrity
certificate set, signature algorithm used by a specific device,
app licensing, device integrity, server-side admission, or ownership
from this screen. The diagnostic explicitly states local evidence
only, not a Play Integrity verdict; content, download, purchase and
restore remain disabled. The current complete Play-managed certificate
inventory has not been freshly reread since installation.

Preserve v1 installed on the test phone and the retained AABs and
upload key. Do not overwrite it through Android Studio/USB. Before
any future admission configuration, reconfirm the complete SHA-256
app-signing inventory (public fingerprints only, not the upload
certificate), then separately review a content-free next-version
internal diagnostic for a genuine fresh Standard Play Integrity
request and secure server-side decode. No automatic trust in the
union of certificates or local installer evidence, and no production
authority pin or mode change. No provider response, live admission,
real purchase or entitlement is evidenced. No new Play write,
deployment, D1/R2/Cloud Run mutation or public production publication
is performed by this documentation checkpoint; the existing production
gate remains held.

PLAY INTERNAL V1 INSTALLATION IDENTITY OBSERVED / PLAY INSTALLER /
MATCHES PREVIOUSLY RECORDED POST-QUANTUM SIGNER / LOCAL EVIDENCE ONLY /
INTEGRITY VERDICT PENDING / GATE HELD


#### MO.6.13h — post-install Play signing inventory reconfirmed (2026-12-29)

After the successful Play-installed v1 identity observation, the operator
reopened App signing and copied the complete SHA-256-only certificate
fingerprint list again. Exactly three distinct 32-byte digests were
reported, normalized here without colons:

| Previously identified console certificate | SHA-256 |
| --- | --- |
| Classical | `734da7a5684ad2838a228ce02232614f8157c9575aef56000f36dd2afc6a10c6` |
| Post-quantum | `67d09e9e0fc712590f19ed7a1da629e68f5af3994d5384b8a4ae85c3c3d76fae` |
| Additional/previous | `c18ca002d0ef12c5eecee3271cb9b382664cb71061256b7dd35b790228aabf93` |

All three exactly match MO.6.13c, with no additions, omissions or
differences in the reported complete inventory. The installed v1 local
signer matches only the previously identified post-quantum digest.
The separate upload certificate is not in this list. Accept this
fresh post-install inventory check, not any runtime authority pin or
actual Integrity certificate set. No new key or Play setting changes.

Next milestone: design and review a held, content-free version-code-2
internal diagnostic for a genuine fresh Standard Play Integrity
request and secure server-side decode, using the already linked
production Cloud project, without enabling any content, download,
purchase, restore, production admission or entitlement. Exact returned
certificate set(s) and other provider claims remain to be established
by live evidence; do not substitute a local signer check or the union
of these three digests. Preserve v1 and both AABs. No deploy, Play
write, D1/R2/Cloud Run mutation, production authority mode or pin
change, gate activation or public publication is authorized by this
checkpoint.

PLAY SIGNING INVENTORY RECONFIRMED / EXACT THREE DIGESTS /
V1 PLAY INSTALLER AND LOCAL SIGNER OBSERVED / REAL INTEGRITY VERDICT PENDING /
GATE HELD


#### MO.6.13h — isolated held v2 Integrity diagnostic source candidate (2026-12-29)

After the exact three-certificate inventory was reconfirmed, prepare a
separate standalone Android Gradle build
`platform/occasionProductionIntegrityInternal`. The existing v1 project,
unsigned and signed bundles, installed internal release, production bridge,
Cloud Run, D1 and R2 remain unchanged. The v2 source declares
`org.syriacplatform`, version code 2, `1.0-internal-integrity`, min 26 /
target 36, nondebuggable unsigned release, no backup or cleartext traffic.
It uses only the existing catalog-pinned Play Integrity 1.6.0 dependency;
its merged SDK manifest/dependencies and actual bundle remain to be
reviewed, not assumed identical to v1. No billing, shared app code, author
assets, receipt issuance, API endpoint for production commerce or real
admission. The ordinary application is not modified.

Design decision: run the one-off verifier in the operator's existing Cloud
Shell, not the deployed production service. There is no new public or
private HTTP endpoint or Cloud Run deployment. The operator manually
selects a public challenge on the Play-installed v2 diagnostic, obtains a
fresh Standard Integrity token using the already linked project
879756913301 and a SHA-256 digest of the exact original challenge bytes,
and exports only a receiver-encrypted envelope. The ephemeral RSA-3072
public key is carried in the challenge; RSA-OAEP SHA-256/MGF1-SHA-256 wraps
a fresh AES-256-GCM key and the request hash is authenticated as AAD.
Google's token is never displayed, logged or placed in a plaintext file.
Only this diagnostic's ephemeral receiver private key is in a mode-0600
file in the original private Cloud Shell session directory; never
download/share it. Ordinary SAF file selection cannot guarantee the user
chooses a local provider, so select only local device storage and
private operator transfers, never synced drives or chat.

The isolated verifier validates the challenge (20 minutes), one-time local
attempt lock, receiver key, encrypted envelope, original request hash,
package, version, provider timestamp (5 minutes, limited clock skew),
recognition, licensing, device verdict, exact returned certificate
digests and any reported test override. It records a diagnostic
observation, NOT an admission or trust-set pin. A positive observation
requires known certificates and the expected verdicts; even if more than
one known certificate is returned, the exact set is reported and must
be reviewed separately. The tool uses the fixed production project
and existing play-read service-account identity only, requesting a
short-lived token scoped to Play Integrity via IAM Credentials and
the fixed Google decode endpoint. No service account keys, permission
grants, Play Console settings, purchases, ledger operations or new
resources. Existing impersonation permission is NOT established yet;
a refusal is a blocker requiring review, never a reason to widen IAM
blindly. API/quota usage may occur in the later authorized test.

Local rehearsal: 11/11 Node tests pass, including executing the actual
pure Java envelope helper on JDK 21 with a synthetic token and decrypting
with Node; changed/malformed/expired input, wrong receiver, wrong
request, replay-stripped response, unknown/duplicate certificates,
negative verdicts, testing override, fixed mocked IAM and decode calls,
and source-isolation checks. No live provider access; Android Gradle
compilation, Android crypto/provider interoperability, actual merged
manifest, actual AAB and Windows PowerShell execution were NOT verified
in this environment. References:
https://developer.android.com/google/play/integrity/standard
https://developer.android.com/google/play/integrity/verdicts
https://developer.android.com/google/play/integrity/setup
https://cloud.google.com/iam/docs/reference/credentials/rest/v1/projects.serviceAccounts/generateAccessToken

**Next operator action — unsigned inventory only.** In the existing
isolated Windows worktree, confirm `git status --short` is empty,
then:

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File ".\tools\occasion-production\Build-HeldProductionInternalIntegrityCandidate.ps1"
```

Type `BUILD HELD MADDONO INTERNAL INTEGRITY CANDIDATE`. The script
preserves v1, requires a clean source/fresh v2 build folder, prints
the v2 unsigned ZIP entry inventory, merged manifest(s), exact SHA-256
and byte length. A build or inventory refusal must preserve the outputs;
do not retry blindly or use v1 signing tooling. Success at this checkpoint
is only `HELD MADDONO V2 UNSIGNED INVENTORY READY`, not a complete
signed-bundle audit. Return the full nonsecret inventory/manifest/summary
or exact STOP. Do not sign, upload or replace v1 on the phone until
separate audit/review.

In the existing Cloud Shell checkout, after syncing the same branch,
an independent later operator preflight is available:
```bash
cd ~/syriac-network-library-src
git pull --ff-only origin feature/occasions-library
node tools/occasion-production/integrity-diagnostic.mjs preflight
```
It checks exact project, service-account subject and enabled API
inventory, then asks `CHECK HELD INTEGRITY READ ACCESS` before
attempting ephemeral Play Integrity-only impersonation. No decode,
Play call or IAM modification. Expected `HELD INTEGRITY READ ACCESS READY`;
if HTTP 403 or other refusal occurs, stop for review. Do not create a
key or grant permissions. This preflight can wait until the v2 bundle
inventory is accepted.

Later, only after the v2 exact bundle audit, separate signing/internal
rollout, Play installation and confirmation that no Play Integrity test
override is configured, the same Cloud Shell tool supports `prepare`
and `decode SESSION_ID`. Prepare stores the original challenge and
ephemeral private key locally, after access precheck. Download ONLY
challenge.json to the PC and transfer via USB to local phone storage;
load it in the v2 app, save encrypted proof to local phone storage,
transfer via USB back to PC and upload only that envelope as proof.json
in the session directory under the original Cloud Shell home. Request
and decode promptly within the five-minute verdict window. Never send
the private key, encrypted proof, raw token or access credentials to
chat. Decode requires explicit confirmation, creates an exclusive
attempt lock before provider submission, and removes the ephemeral
private key after the attempt. Only the sanitized public observation
and status are shareable. No blind retry after a refusal; unused or
expired session keys and transport files require local cleanup after
review. These later operations have not been performed.

HELD MADDONO V2 SOURCE READY / 11 SYNTHETIC TESTS PASSED /
UNSIGNED ANDROID BUILD AND INVENTORY PENDING / NO IAM OR PLAY CHANGE /
NO DEPLOY / NO PUBLICATION / GATE HELD / NO REAL ENTITLEMENT


#### MO.6.13h — actual Windows v2 unsigned build and inventory observed (2026-12-29)

Operator executed the guarded v2 build at exact source commit
`4b8545b9247464ca69bd3312f7ba2536f544861a`. Gradle reports BUILD
SUCCESSFUL (1m 12s, 46/46 tasks executed). The deprecation notices
relate to Gradle compatibility, not a current build failure.
The reported retained unsigned bundle:

- Path: `platform/occasionProductionIntegrityInternal/build/outputs/bundle/release/occasionProductionIntegrityInternal-release.aab`
- SHA-256: `6018ecf97b41b5a957c6e2c82a274fb567b42f70cb915afdf23e0d547b114194`
- File length: 582823 bytes
- One base dex (1335268 bytes uncompressed), no signature entries,
  assets, native libraries, additional modules or author content
  identified in the reported ZIP inventory.
- SDK support metadata: integrity.properties (54 bytes),
  play-services-basement.properties (82), play-services-tasks.properties
  (76), core-common.properties (58), AndroidX version markers and
  notification layouts/drawables; dependency protobuf 2050 bytes.
  These names are consistent with the intended dependency, but their
  contents, actual dex and binary manifest have NOT been independently
  read from the v2 AAB.

Both printed merged manifests agree: app `org.syriacplatform`,
version 2, `1.0-internal-integrity`, min 26 / target 36; the only
declared permission is INTERNET. Backup and cleartext disabled,
no debug attribute, native extraction false. The only exported
activity is the intended diagnostic launcher, with
`androidx.core.app.CoreComponentFactory`, Google Play Services version
metadata, and one additional `PlayCoreDialogWrapperActivity`
explicitly non-exported. No service, receiver, provider, other intent
filter or billing permission appears in the supplied text.

Accept successful Android compilation and the reported manifest and
archive inventory checkpoint; this is not yet an independent audit of
the actual retained AAB. Preserve this exact file, the v1 artifacts
and the installed v1 release. Next supply the retained v2 UNSIGNED
AAB itself for independent hash, ZIP, encoded manifest and dependency
inspection; the AAB contains the diagnostic, not the upload private
key. Do not send any key, password, access token, proof envelope,
authority secret or content archive. Do not rebuild, sign, upload or
run v1 signing tooling. A subsequent exact-v2 audit and local signing
step require separate review. No new Play write, gate or admission
change, D1/R2/Cloud Run change, publication or entitlement.

HELD MADDONO V2 UNSIGNED BUILD SUCCESSFUL / REPORTED INVENTORY AND
MERGED MANIFEST REVIEWED / RETAINED EXACT AAB AUDIT PENDING /
NO SIGNING / NO PLAY WRITE / GATE HELD

#### MO.6.13i — exact retained unsigned v2 AAB independently inspected; guarded signing prepared (2026-12-29)

The operator provided only the unsigned v2 AAB for review. The actual
file independently matches 582823 bytes and SHA-256
`6018ecf97b41b5a957c6e2c82a274fb567b42f70cb915afdf23e0d547b114194`.
53 distinct ZIP entries, 1389123 expanded bytes, CRC readback and
per-entry SHA-256 pins; base only, no assets, native libraries, additional
modules or signature entries. The file was not rebuilt, repaired or
modified. Neither the AAB nor any key is added to Git.

The encoded AAPT2 manifest (SHA-256
`e8bc4ca66acd383b0ce136fdf98b96d20e5a3387ed5418f186d27ec64a02fe63`)
was decoded and checked against exact attributes and element structure:
org.syriacplatform, version code 2, 1.0-internal-integrity, min 26 /
target 36, only INTERNET, one exported diagnostic launcher and one
non-exported SDK dialog, one Google SDK metadata entry, backup and
cleartext false, no debuggable attribute, no service/receiver/provider
or billing permission. The ZIP contains one DEX with 1335268 bytes,
valid header hashes, 1400 class definitions and exactly 12 own-package
definitions in the diagnostic namespace (including generated lambdas
and resource classes). No Billing SDK class definition. DEX SHA-256
`4005956a85393bf8307085a2509d8eacf32c3734c6eca32513e8a79ef5a7a9fc`.
The embedded dependency protobuf contains 21 records (17 AndroidX,
4 Google): Integrity 1.6.0, core-common 2.0.4, basement 18.9.0,
tasks 18.2.0. Metadata indicates AGP 9.0.1 and D8 9.0.32 release.
This is an exact artifact/structure/metadata review, not a complete
semantic audit of every dependency instruction, independent upstream
provenance certification, genuine Play verdict or device test.

Add dependency-free JDK source-mode exact v2 audit
`HeldProductionIntegrityV2BundleAudit.java`, plus read-only verification
and separate guarded signing wrappers. Whole-file and per-entry pins
fail closed. The signed audit permits exactly the same 53 payload
entries plus 3 expected JAR signing entries; all payload bytes and
manifest digests must match, and each completely read payload entry
must have exactly one verified CodeSigner with the registered RSA3072
upload leaf certificate, no timestamp or other signer. The actual
CLI only accepts the production upload pin
`99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd`.
This is not the Google-managed APK signing certificate.

Rehearsal in assistant environment on actual retained v2 bytes:
unsigned Java CLI passed; locally generated disposable RSA3072 key
signed an isolated copy with SHA256withRSA/SHA-256 and MADDONO signature
file names; internal signed-audit test with disposable certificate
passed; changed DEX, extra asset, missing signature entries and wrong
production certificate were refused. Actual production CLI separately
refused the disposable signed artifact with its disposable certificate.
Disposable key/output removed, original hash reconfirmed. Native Windows
PowerShell execution and actual production key signing have not yet been
tested. No production key material, Play API access, Cloud Run, D1, R2,
or gate/authority change.

**Next operator action — local signing only.** Preserve v1, the original
unsigned v2 and local key backup. Confirm isolated worktree is clean
(`git status --short` has no output). Then:

```powershell
cd D:\SyriacPlatform-Occasions
git fetch origin
git switch --detach origin/feature/occasions-library
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File ".\tools\occasion-production\Sign-HeldProductionIntegrityV2Candidate.ps1"
```

The script first rechecks the exact retained unsigned v2, source
checkpoint and pinned local public upload certificate. Only after
`SIGN HELD MADDONO V2 INTERNAL AAB` may it create the fresh
`platform/occasionProductionIntegrityInternal/build/held-signed-v2`
directory, export the public certificate from the existing local
keystore, sign a new copy through native jarsigner and run the
independent signed-bundle audit. Existing password at native keytool
and jarsigner prompts only. No passwords in command, files or chat.
No concurrent build or key operation. Existing output or a refusal:
preserve all evidence and stop; no blind retry, rebuild, overwrite or
key regeneration. Expect `HELD MADDONO V2 INTERNAL SIGNED AAB READY`
and the signed SHA-256/bytes/path. Return nonsecret terminal summary.
Do not upload or roll out v2 until separate review. Keep v1 installed.

HELD MADDONO V2 EXACT UNSIGNED AAB VERIFIED / SIGNING AUDIT REHEARSED /
LOCAL SIGNING ONLY NEXT / NO PRODUCTION SIGNING YET / NO PLAY WRITE /
NO CLOUD CHANGE / NO PUBLICATION / GATE HELD / NO REAL ENTITLEMENT

#### MO.6.13j — actual guarded Windows v2 signing completed (2026-12-29)

Operator supplied the successful native Windows signing/audit receipt at
exact source commit `16904549cc9064a4c4f62fc3a082155e3fcf29d2`.
The original retained unsigned AAB passed the exact whole-file and
53-entry audit again: 582823 bytes, SHA-256
`6018ecf97b41b5a957c6e2c82a274fb567b42f70cb915afdf23e0d547b114194`.
After explicit confirmation, native keytool exported only the public
certificate and jarsigner generated a separate local signed copy.
The self-signed certificate notice is expected for the registered
upload identity; the independent per-entry signature audit reported
53 unchanged payload entries, 3 expected signature entries and the
single pinned upload signer:
`99ccf96be992f255ba3fe72bc502fd46fcfab198c0c1325ab915bc0d59488acd`.

Accepted operator receipt for the exact local signed v2 candidate:

- Path: `platform/occasionProductionIntegrityInternal/build/held-signed-v2/occasionProductionIntegrityInternal-v2-upload-signed.aab`
- SHA-256: `22221d5541be1b66aa3b66f6098fd70dd7518e209311b6d5bc6d9464ef55c1c4`
- Size: 589922 bytes
- Package: org.syriacplatform; version code 2, 1.0-internal-integrity,
  min 26 / target 36.
- Original unsigned AAB unchanged; no rebuild, Play write, cloud change,
  publication or real entitlement reported by the script.

This is acceptance of the actual local guarded audit receipt, not a
second independent examination of the signed file by the assistant or
a Play acceptance/delivery/Integrity verdict. Preserve both v2 bundles,
all v1 evidence and the original local upload identity.

Next operator action: prepare only an Internal testing **draft** in
the existing M'ad'dono Play Console app (org.syriacplatform), not
either sandbox, using the existing active internal track and the
existing dedicated one-person tester list. Recheck the local signed
file length and SHA-256 immediately before selecting the exact above
file. Do not rebuild, change the signing key, alter tester lists,
modify Integrity options, add products, or promote to another track.
Release name: 1.0-internal-integrity. Proposed en-GB release notes:
"Internal Play Integrity diagnostic. No content, downloads, purchases
or restore enabled." Save draft and inspect Preview and confirm;
stop before Save and publish, Start rollout or any equivalent release
activation. Report version/track, bundle inventory and any warnings
or errors for review. This limited manual draft upload is a Play
write, not a public release or authorization for internal rollout yet.
Keep v1 installed pending review. No production gate, authority,
admission, entitlement, ledger, D1/R2/Cloud Run changes.

HELD MADDONO V2 LOCAL SIGNED AAB READY / EXACT PINNED UPLOAD SIGNER /
ORIGINAL UNCHANGED / INTERNAL DRAFT UPLOAD NEXT / NO ROLLOUT YET /
GATE HELD / NO PUBLICATION / NO REAL ENTITLEMENT

#### MO.6.13k — Play v2 internal draft preview accepted (2026-12-29)

Operator supplied four screenshots of the existing production app's
Internal testing release review (app console ID 4976406718028530194,
internal track ID 4701471269401723394, release 2). Observed draft
preview contains exactly one new bundle, version code 2
(1.0-internal-integrity), API 26+, target SDK 36, all ABIs,
four screen layouts, one required feature. Prior code 1
(1.0-internal-identity) is explicitly not included, as intended for the
replacement release. Play reports 613 KB for new installations and
608 KB for updates (+591 KB versus the identity-only release).
These are Play delivery estimates, not the unsigned/signed archive
byte length. The current device comparison shows zero losses and
zero gains in every displayed form factor (phone, tablet, TV,
wearable, car, desktop, Android XR). The en-GB release notes match the
reviewed content-free diagnostic description.

One nonblocking warning is shown for the missing deobfuscation file;
no errors or additional warnings appear in the preview. The v2
standalone source at the current checkpoint explicitly sets
`isMinifyEnabled = false` in the release build type; no app-generated
R8 mapping file is expected. Do not rebuild or enable minification
for this warning. Official reference:
https://support.google.com/googleplay/android-developer/answer/9848633
https://developer.android.com/blog/posts/use-r8-to-shrink-optimize-and-fast-track-your-app

Accept the operator's draft-preview evidence, not proof of active
delivery, the exact uploaded archive SHA-256 from Play, installed v2
identity or a real Integrity response. The existing dedicated
one-person internal tester list was established at v1; these screenshots
do not re-show that list. Manual next action is limited to Save and
publish **on this Internal testing track only**, conditional on the
same dedicated tester list remaining unchanged and the reviewed
version/track being correct. No public publication, promotion, tester
expansion, new Play settings, signing changes or production gate work.
If any new error, unexpected track, tester-list change or different
bundle appears, stop for review. After confirmation, verify the
internal track reports version 2 available to internal testers and
update v1 via Google Play on the same enrolled phone, without sideload
or uninstall. If no update appears, wait for Play propagation rather
than rebuilding; report exact state. Supply release-track status and
the initial v2 diagnostic screen; do not create or transmit a proof
yet. Independent scoped Cloud Shell access preflight and absence of
Integrity overrides remain pending before the real verdict test.

HELD MADDONO V2 PLAY INTERNAL DRAFT REVIEWED / ONE NONBLOCKING
WARNING / PRIVATE INTERNAL ROLLOUT ONLY NEXT / NO ROLLOUT OBSERVED YET /
NO PUBLIC RELEASE / NO D1 OR R2 OR CLOUD RUN CHANGE / GATE HELD /
NO REAL ENTITLEMENT

#### MO.6.13l — v2 installed on operator phone; local identity accepted (2026-12-29)

Operator supplied the initial M'ad'dono diagnostic screen after the
internal update. Observed local evidence exactly agrees with the
reviewed v2: package org.syriacplatform, version 2
(1.0-internal-integrity), installer com.android.vending, installed APK
signer SHA-256
`67d09e9e0fc712590f19ed7a1da629e68f5af3994d5384b8a4ae85c3c3d76fae`.
The signer exactly matches the previously confirmed post-quantum
Play App Signing certificate and the v1 local observation, not the
separate upload certificate. Screen confirms no content, download,
purchase or restore, and displays the challenge selection control with
no server verdict established. Accept the updated Play installer and
local APK identity observation. The separate active-track console
status was not supplied at this checkpoint; no assertion of a fresh
server verdict or exact returned certificate set follows from the
local installer/signature display. Keep both bundles and all prior
receipts. No re-signing or reinstall required.

Next operator action: independent read-access preflight in the
existing private Cloud Shell. Confirm clean checkout before sync:

```bash
cd ~/syriac-network-library-src
git status --short
git pull --ff-only origin feature/occasions-library
node tools/occasion-production/integrity-diagnostic.mjs preflight
```

Run pull/preflight only when status is empty. The examined existing
tool checks project ID/number, active service-account email/unique
ID and enabled Play Integrity/IAM Credentials APIs, then requires
`CHECK HELD INTEGRITY READ ACCESS` and attempts short-lived
Play Integrity-scoped impersonation. Access tokens are not printed
or persisted. Expect `HELD INTEGRITY READ ACCESS READY / SHORT-LIVED
SCOPE ONLY / NO PLAY ACCESS / NO IAM CHANGE`. Report sanitized
status or exact STOP, never credentials. Do not repair permissions
or enable APIs on a refusal. This is a scoped credential minting
check, not a Play API decode request. Also inspect the existing
production app's Play Integrity Testing section for any configured
test response override; report its current state without changes.
Only after both checks are accepted, prepare a time-limited public
challenge and obtain/decode one genuine encrypted diagnostic export.
Until then do not press the phone's challenge button.

HELD MADDONO V2 PLAY INSTALLER AND LOCAL APK SIGNER OBSERVED /
SCOPED ACCESS PREFLIGHT NEXT / REAL INTEGRITY VERDICT PENDING /
NO PRODUCTION GATE OR AUTHORITY CHANGE / NO PUBLIC RELEASE /
NO REAL ENTITLEMENT

#### MO.6.13m — scoped impersonation refused (HTTP 403); read-only diagnosis (2026-12-29)

Operator's actual Cloud Shell preflight verified exact production
project, the required enabled APIs and exact play-read service account.
After the explicit `CHECK HELD INTEGRITY READ ACCESS` confirmation,
the IAM Credentials `generateAccessToken` call returned HTTP 403.
The operator properly stopped; no successful scoped token mint, Play
Integrity request/decode, challenge/session creation, policy mutation
or production gate/authority change was reported. The local v2 APK
identity checkpoint remains accepted, but no genuine verdict exists.

The earlier bootstrap deliberately left play-read/play-ack ungranted
(MO.6.11a/b). Missing effective
`iam.serviceAccounts.getAccessToken` on the existing play-read resource
is a plausible reason, not established from HTTP 403 alone. The new
`diagnose-access` mode uses the same existing Cloud Shell credential
and resource checks as preflight, but instead of calling
generateAccessToken, queries only that permission using the fixed
IAM service account testIamPermissions endpoint for
`syriac-occasion-play-read@syriacplatform-commerce-prod.iam.gserviceaccount.com`
(subject 107253850214374860027). It prints only GRANTED or NOT_GRANTED
and sanitized status, not credentials, provider bodies, principal
email or policy bindings. No token mint for the service account,
no Play requests, no local challenge files, no API enabling,
IAM modifications or new resources. A further 403 or unexpected
response remains a blocker. The existing active gcloud authentication
is reused, not changed. This is an effective permission check, not
proof of why a particular policy allows/denies it, or of the eventual
Play scope/decode succeeding.

Official references:
https://docs.cloud.google.com/iam/docs/reference/rest/v1/projects.serviceAccounts/testIamPermissions
https://docs.cloud.google.com/iam/docs/service-account-impersonation
https://docs.cloud.google.com/docs/authentication/use-service-account-impersonation

Local tests: 12/12 existing plus new test cases passed using actual
pure Java helper and mock service responses, exact endpoint and
single permission assertions, granted/empty/omitted, unexpected
permission/shape rejection and sanitized HTTP 403. No live IAM test
was executed by the assistant. No Android change or rebuild.

Next operator action (existing clean private Cloud Shell checkout):

```bash
cd ~/syriac-network-library-src
git status --short
# Only if clean:
git pull --ff-only origin feature/occasions-library
node tools/occasion-production/integrity-diagnostic.mjs diagnose-access
```

Type `DIAGNOSE HELD INTEGRITY READ ACCESS`. Return only the permission
status and diagnostic summary or exact STOP. Do not repeat preflight,
grant permissions, change project, configure service account keys or
press the phone challenge button. If NOT_GRANTED, review a separately
authorized narrowly scoped, time-limited permission for the exact
operator on this single account; no project-wide grant. If GRANTED,
diagnose the original 403 further before any remediation. No change
to Play Console permissions or other service identities is implied.
No production gate, mode, purchase, download or entitlement change.

HELD INTEGRITY PREFLIGHT REFUSED HTTP 403 / EXACT RESOURCE CHECK PASSED /
READ-ONLY IAM PERMISSION DIAGNOSTIC READY / NO IAM CHANGE /
NO PLAY ACCESS / GATE HELD / REAL VERDICT PENDING

#### MO.6.13n — missing mint permission confirmed; expiring single-permission access prepared (2026-12-29)

Operator supplied actual read-only diagnostic result
`IAM_GET_ACCESS_TOKEN_PERMISSION=NOT_GRANTED` and the diagnostic-complete
receipt. Accept missing effective mint permission for the existing
Cloud Shell credential on the exact dedicated play-read service account.
No IAM change, service-account token or Play request occurred. The
original 403 is consistent with this established blocker; other
authorization/API checks may still be needed after addressing it.

**Design decision:** use one dedicated project custom role definition,
`maddonoHeldIntegrityTokenMintV2`, containing only
`iam.serviceAccounts.getAccessToken`, instead of the broader
predefined Service Account Token Creator role (which also contains
signing/other permissions). Grant this role to the confirmed existing
human operator only on the exact play-read service account resource,
never at project/folder/organization level; 90-minute expiration
using a server-enforced request.time condition. This is an IAM write
that requires the operator's explicit confirmation. The role definition
itself is a project resource, not a project-level grant; it remains
defined after cleanup for separate review. IAM permission to mint access
tokens is not intrinsically limited to the Play Integrity OAuth scope.
The reviewed diagnostic requests only that scope and 600-second token
lifetime; the time condition limits mint authorization, not tokens
already issued. No service account keys, new service accounts, Play
Console permissions, changes to other account policies or the production
runtime are authorized. The temporary binding is not an admission or
entitlement. Revoke the binding explicitly as soon as the diagnostic
is complete; expiry is a fallback, not a substitute for cleanup.

The separate new `held-integrity-temporary-access.mjs` verifies the
known project/API/account/subject identities, active local human
Cloud Shell identity and absence of credential/impersonation overrides;
the actual operator must inspect the displayed email locally. It
rechecks the effective permission is absent, requires an empty direct
service-account policy with etag and absent exact custom role, and
checks provider-reported support for the custom-role permission.
Unexpected existing resources, nonempty policy, existing receipt or
refusal stop rather than widen scope. After explicit confirmation it
rechecks the same orchestrator identity, policy and role absence,
preserves a private local nonsecret grant plan (principal and binding,
no credentials) in `~/.syriac-occasion-integrity-v2-access`, creates
only the reviewed role, reads it back, then sends a conditional version
3 service-account allow policy preserving the existing etag. The exact
single binding and role are independently read back. No retries,
overwrite, broadening, policy repair or implicit token mint. On partial
failure preserve the role, policy and grant-plan evidence and report
STOP. The permission may take time to propagate even after a successful
policy readback. The separate revoke mode removes only the exact
recorded single binding with fresh etag and verifies the direct policy
is empty. It refuses changed/extra bindings and never silently deletes
the role definition or other state.

References:
https://docs.cloud.google.com/iam/docs/manage-access-service-accounts
https://docs.cloud.google.com/iam/docs/conditions-attribute-reference
https://docs.cloud.google.com/iam/docs/custom-roles-permissions-support
https://docs.cloud.google.com/iam/docs/reference/rest/v1/projects.roles/create
https://docs.cloud.google.com/iam/docs/reference/rest/v1/projects.serviceAccounts/setIamPolicy

Local rehearsal: 17/17 tests passed (12 existing diagnostic tests,
5 new tests for exact role/member/expiry, policy/etag and extra-binding
refusal, custom role support, fixed REST endpoints/request bodies,
and sanitized provider refusals). Actual IAM creation/binding,
propagation and cleanup have not been exercised by the assistant.

Next operator action once ready for the diagnostic within 90 minutes,
in the existing clean authenticated Cloud Shell:

```bash
cd ~/syriac-network-library-src
git status --short
# Only if clean:
git pull --ff-only origin feature/occasions-library
node tools/occasion-production/held-integrity-temporary-access.mjs grant
```

Verify the displayed email is the intended human account and target
is the existing play-read account. If accepting the exact IAM role
creation and expiring grant, type
`GRANT TEMPORARY MADDONO INTEGRITY TOKEN MINT`.
Report only the final sanitized receipt and expiration or exact STOP,
not the local operator email, access tokens or receipt contents.
Expect `HELD INTEGRITY TEMPORARY ACCESS GRANTED / EXACT CONDITIONAL
SINGLE-ACCOUNT BINDING VERIFIED`. Then wait for separate review
before preflight/prepare, do not press challenge on phone yet.
After the diagnostic (or if cancelling), the reviewed explicit cleanup
command is `node tools/occasion-production/held-integrity-temporary-access.mjs revoke`
with confirmation `REVOKE TEMPORARY MADDONO INTEGRITY TOKEN MINT`.
No Android rebuild, public publication, Play API calls, D1/R2/Cloud Run
modifications or gate changes in this operation.

HELD INTEGRITY MINT PERMISSION NOT_GRANTED VERIFIED /
SINGLE-PERMISSION EXPIRING GRANT PREPARED / NO IAM CHANGE YET /
NO PLAY ACCESS / GATE HELD / REAL VERDICT PENDING

#### MO.6.13o — actual temporary single-account IAM grant verified (2026-12-29)

The operator reported successful guarded grant precheck, exact human
operator confirmation, creation and readback of the single-permission
custom role `maddonoHeldIntegrityTokenMintV2`, and exact conditional
binding on the dedicated production play-read service account alone.
Private local grant plan and receipt are retained; do not commit or
share the operator email/receipt contents. The recorded server condition
expires at `2026-12-29T19:05:02.901Z` (20:05:02.901 Zurich local time).
The role contains only `iam.serviceAccounts.getAccessToken`; no
project-wide binding, keys or changes to other service accounts were
authorized. Operator receipt confirms no service-account scoped token
mint, Play request or gate change yet. Accept this actual local
readback, not independent live policy inspection by the assistant,
successful eventual permission propagation or a genuine Integrity
verdict. Do not create another role or extend the binding blindly.

Next, while the grant is still valid, repeat only the approved scoped
access preflight in the same Cloud Shell checkout:

```bash
cd ~/syriac-network-library-src
node tools/occasion-production/integrity-diagnostic.mjs preflight
```

Confirm `CHECK HELD INTEGRITY READ ACCESS`. Expect
`HELD INTEGRITY READ ACCESS READY / SHORT-LIVED SCOPE ONLY / NO PLAY
ACCESS / NO IAM CHANGE`. A refusal may reflect propagation or another
blocker; report exact STOP, do not mint additional permissions or
repeat blindly. In parallel with the preflight observation, inspect
the existing production app's Play Integrity API settings > Testing
section for any configured test override, without changing it. Report
the current status/screenshot. No challenge, phone request, proof
transfer or Play API decode until both preflight and absence of
test overrides are reviewed. Do not share credentials, private keys
or tokens.

After the test or if cancelling/expiring, explicitly remove the
conditional binding using the already reviewed `revoke` mode and
verify the empty direct policy; expiration is a fallback, not a
substitute for cleanup. No reauthorization/extension without new
review. No public release, D1/R2/Cloud Run modification,
authority/mode/gate activation or real entitlement.

HELD INTEGRITY TEMPORARY SINGLE-ACCOUNT BINDING VERIFIED /
EXPIRES 2026-12-29T19:05:02.901Z / SCOPED PREFLIGHT NEXT /
NO PLAY REQUEST YET / GATE HELD / REAL VERDICT PENDING

#### MO.6.13p — scoped access ready; genuine v2 diagnostic next (2026-12-29)

Operator reported `HELD INTEGRITY READ ACCESS READY / SHORT-LIVED
SCOPE ONLY / NO PLAY ACCESS / NO IAM CHANGE`. Accept successful
short-lived scoped token mint preflight following the conditional
grant; this is not a Play Integrity decode or a provider verdict.
The supplied production Play Integrity API settings screenshot shows
the Testing section with the Create new test action and no configured
test override visible. Classic response encryption remains managed
by Google. Do not create test overrides or change encryption/settings.
Actual decoded testing verdicts remain prohibited by the diagnostic.

Next: one genuine held diagnostic in the same private Cloud Shell,
using the already installed v2 from the internal track. The existing
integrity-diagnostic.mjs prepare mode requires
`PREPARE HELD INTEGRITY CHALLENGE`, checks scoped access and generates
the ephemeral private receiver and public challenge under
`~/.syriac-occasion-integrity-v2/<SESSION_ID>`. Challenge expires
after 20 minutes; the decoded token must be fresh (maximum five
minutes). Prepare USB/local transfer before generating the challenge.
Download only the exact session challenge.json via Cloud Shell and
transfer it locally to the phone. Select it using the app's
SELECT CHALLENGE AND REQUEST control. Save the encrypted proof locally,
transfer it back via USB and Cloud Shell upload, and place it as
proof.json in the same private session directory without overwriting
any evidence. Do not share either the proof, private receiver key,
access tokens, or raw provider responses through chat or unrelated
storage; do not use cloud-synced phone/PC folders. Decode once with
`node tools/occasion-production/integrity-diagnostic.mjs decode <SESSION_ID>`
and confirmation `DECODE HELD INTEGRITY PROOF ONCE`. A STOP must be
preserved and reviewed, not retried blindly. The sanitized observation
only is to be reported; no admission or entitlement follows.

The temporary IAM grant expires at the recorded 19:05:02.901 UTC
(20:05:02.901 Zurich). Explicitly revoke the exact conditional binding
after the diagnostic or cancellation with the existing reviewed revoke
mode and confirmation; require empty direct policy readback. No
automatic extension, new role, APK rebuild, Play Console setting
change, public release, D1/R2/Cloud Run change, gate opening or real
entitlement. Only a one-time diagnostic provider decode request is next.

HELD INTEGRITY SCOPED ACCESS READY / NO CONFIGURED TEST OVERRIDE VISIBLE /
GENUINE V2 DIAGNOSTIC NEXT / REAL VERDICT PENDING / GATE HELD /
NO PUBLIC RELEASE / NO REAL ENTITLEMENT

#### MO.6.13q — shorten last-mile transfer; retain v2 and stop redundant builds (2026-12-29)

Operator prepared and downloaded the public challenge, selected it from
the v2 diagnostic on the enrolled phone, and reported difficulty
locating the newly named saved proof via the phone/Windows file UI.
No recoverable proof, freshness or decoded verdict has yet been
confirmed; do not infer a successful Google response from the report.
User requested the shortest practical path and no further succession
of diagnostic app builds. Retain the already installed Play v2; do not
rebuild, re-sign, re-upload, change the Play Integrity configuration or
open the production gate. Use the existing USB ADB connection to
locate the named encrypted proof in local shared phone storage and
pull it to an isolated local folder. Only the encrypted proof, never
the private receiver, is transferred back to the existing Cloud Shell.
Use the exact challenge session and check expiration and envelope
requestHash before initiating the single guarded decode. If evidence
is missing, stale or mismatched, do not consume the session blindly.
A fresh challenge with the same installed v2 is sufficient if the
temporary grant remains valid; otherwise explicitly clean up the prior
binding and review any narrowly scoped reauthorization separately.

No new application or runtime code required for the ADB transfer.
Retain the previously verified app identity, signing, staging and IAM
receipts; no repeat of completed tests. Following the actual verdict
(or cancellation), revoke the exact temporary grant and confirm empty
direct policy. Combine remaining functional checks into the real
application's private test workflow wherever practical; production
admission, public release, downloads, purchases and entitlement remain
held pending their distinct acceptance criteria.

HELD MADDONO V2 TRANSFER ISSUE / ADB USB RECOVERY NEXT /
REAL INTEGRITY VERDICT NOT YET ESTABLISHED / NO NEW BUILD /
NO GATE OR CLOUD CHANGE / NO REAL ENTITLEMENT

#### MO.6.13r — transfer confirmed; provider rejected later request HTTP 400 (2026-12-29)

The earlier session was diagnosed read-only by the operator:
CHALLENGE_EXPIRED=true, PROOF_MATCH=true, DECODE_ATTEMPT=false,
RECEIVER_KEY_PRESENT=true, TEMP_ACCESS_EXPIRED=false. ADB located
the previously saved encrypted proofs; no successful remote decode
for the expired challenge was observed. Preserve the private evidence;
do not retry that session or expose its key.

A fresh challenge was prepared using the existing Play-installed v2.
After addressing the ambiguity between Download/Downloads and
selecting the encrypted proof by its challenge hash, the operator
reached the explicit DECODE HELD INTEGRITY PROOF ONCE confirmation
and reported STOP: Provider HTTP 400. The current implementation
uses the same sanitized HTTP error for both IAM token mint and Play
Integrity decode. The HTTP code alone cannot establish which call
failed, the provider-specific reason, a successful verdict or an
admission. The exact stage can be distinguished without another
request using the session's decode-attempt.lock and receiver-private.pem
presence: the lock is written only after successful scoped mint;
the receiver key is removed in the decode attempt's finally block.
No raw provider response or secret was retained by the tool.
Preserve evidence and stop standalone retry attempts; explicitly
remove the exact temporary conditional binding and verify empty
direct policy using the existing revoke mode, even if it has expired.

The reviewed request uses the documented standard Play Integrity
endpoint and integrity_token JSON field:
https://developer.android.com/google/play/integrity/standard
No evidence justifies new signing keys, tester expansion, settings
changes, a fresh app build, a policy relaxation or public rollout.
Any future diagnostic must distinguish mint from decode and retain
only bounded, allowlisted nonsecret provider error classification
instead of undifferentiated HTTP status; do not log raw response
bodies or tokens. Prefer convergence into the real application's
private test workflow rather than more standalone diagnostic builds.
No production admission, commerce, content publication, entitlement
or gate change has been established.

HELD MADDONO V2 MATCHED PROOF TRANSFER CONFIRMED /
PROVIDER HTTP 400 AFTER CONFIRMATION / EXACT PROVIDER STAGE PENDING /
NO REAL VERDICT / TEMPORARY BINDING CLEANUP NEXT / GATE HELD

#### MO.6.13s — temporary access removed; close standalone diagnostic round (2026-12-29)

Operator reported `HELD INTEGRITY TEMPORARY BINDING REMOVED / EMPTY
DIRECT POLICY VERIFIED / ROLE DEFINITION RETAINED / NO PLAY ACCESS`.
Accept the actual reported cleanup of the exact temporary single-account
binding, with its custom role definition retained and no Play access in
the cleanup operation. This is not an independent live IAM query by
the assistant, and does not erase the earlier provider HTTP 400.
The requested decode-attempt file-presence status was not supplied;
the exact failing provider operation remains unconfirmed. Do not
reopen the grant, repeat the diagnostic, delete the role, or alter
Play settings solely to resolve that ambiguity. Preserve prior
session evidence locally and keep all previously accepted milestones.

The operator's requested simplification supersedes the earlier
standalone diagnostic sequence. Close this *round*, not the genuine
Integrity acceptance criterion. The next engineering target is the
actual Occasions app's existing `platform/androidApp` module, not a
third isolated diagnostic app. Source review confirms its ordinary
application ID remains `org.syriacplatform`, current source versionCode
1, and an explicit production APK/AAB release hold. The internal Play
track already used version codes 1 and 2: review a real-app internal
candidate using a new version code (at least 3) and the existing dedicated
upload certificate, without bypassing the release hold. Reuse the
accepted reader UI, content distribution, purchase-state and offline
contracts; no unrelated Shhimo or author-database changes.

Before any such rollout, review the actual release composition,
content/secret exclusion, the held server trust boundary and direct
client-to-server verification. Design an authenticated narrow
verification-only path for the real application's internal test, with
bounded sanitized error classification distinguishing IAM mint vs Play
decode, no manual proof-file transport, no raw token logging, no real
purchases or downloads and no production admission. The private staged
Cloud Run host must not be made publicly invokable as a shortcut.
The final authority/config pin, exact applicable certificate verdict
set, reviewed real app version, product registration, content approval,
server runtime authorization, closed-test requirements and production
availability remain separate acceptance criteria. No new app build,
IAM grant, cloud deployment, gate change, or Play write in this
checkpoint.

HELD INTEGRITY TEMPORARY ACCESS CLOSED / EMPTY DIRECT POLICY VERIFIED /
STANDALONE ROUND CLOSED / GENUINE SERVER VERDICT STILL PENDING /
REAL APP INTEGRATION NEXT / NO PUBLIC RELEASE / NO REAL ENTITLEMENT


#### MO.6.13t — real-app direct Integrity source checkpoint (2026-12-29)

See [OccasionRealAppInternalIntegrity.md](OccasionRealAppInternalIntegrity.md).
The real app reserves release version 3 and has a direct verification client,
source-only authenticated handler and stage-separated decoder. 23 synthetic
Node and source-contract tests passed. Actual Android compile, launcher and
reviewed ingress composition, deployment and genuine Play verdict remain pending.
All release and production gates remain closed; no IAM, cloud or Play write.


### MO.6.13u — real app compile accepted / direct verification composition held (2026-12-29)

Operator's Windows compile of 8710739ffe2140d2b90ebcb114c0818f480a9a6e succeeded. Next source increment prepares the actual-app explicit verification action and isolated, scoped verification-only HTTPS host; 28 source/synthetic tests pass. No deployment or network authorization, no packaging or Play upload, and no commerce gate change. Temporary human IAM binding remains removed; no new grant. See [real-app checkpoint](OccasionRealAppInternalIntegrity.md#mo613u--accepted-real-app-compile-isolated-direct-verification-transport) for exact next review and limitations. A real server verdict remains pending.


### MO.6.13v — actual verification launcher compile accepted; unsigned real-app V3 packaging guard (2026-12-29)

Operator reported BUILD SUCCESSFUL in 30s at 4babb14db3cd149c2ba883c26066b145b7c0d490. The exact internal unsigned bundle path and fresh detached-worktree build/inventory script are prepared; 30 source/synthetic tests pass. Ordinary release/installation stays held. No new bundle has been built, signed or uploaded by this increment. Inspect exact retained V3 bundle before signing; verifier deployment and live Play verdict are still pending. See [real-app checkpoint](OccasionRealAppInternalIntegrity.md#mo613v--real-app-verification-launcher-compile-accepted-held-v3-build). No cloud/IAM/Play/commerce change.


V3 first build at 3af7e307 stopped on the Android manifest allowBackup conflict. The internal overlay explicitly replaces only allowBackup, retaining false; attempt 2 uses a fresh numbered worktree without deleting the failed first attempt. Source/synthetic checks 30/30; live Windows packaging still pending. No signing or upload.


V3 attempt 2 built successfully from 7b5fa176763446885bb984cd58efef7c030ff373. Retained unsigned real-app AAB is 15,025,022 bytes, SHA-256 95e32d00d2316d80cbc488e9c5080d8a74c1d0e197c09a9145ff1e1c3d8932fa. Exact read-only binary/asset/dependency review tool prepared; Java parser rehearsed on accepted V2, 30 existing Node checks pass. Await actual V3 review prior to signing; no rebuild, Play, IAM, cloud or commerce change.


#### Retained real-app V3 accepted for local upload signing (29 Dec 2026)

The operator supplied the complete actual retained AAB review. See
[OccasionRealAppInternalIntegrity.md](OccasionRealAppInternalIntegrity.md)
for the reviewed exact asset, dependency, binary manifest and component
inventory. SHA-256 95e32d00d2316d80cbc488e9c5080d8a74c1d0e197c09a9145ff1e1c3d8932fa,
15,025,022 bytes, 240 entries; inventory SHA-256
e4c068d2276436c7c2b3d6c9b55bbec7152fc9684dd2adfe6c87abb44128953b.
The retained original is accepted for local signing only using
`tools/occasion-production/Sign-HeldRealAppV3.ps1` and the existing pinned
upload identity. Independent exact-entry and signer verification required.
32/32 source/host tests pass, and a disposable 240-entry signature rehearsal
accepted the valid pair, refused modified signed payload and refused
unreviewed data under the original production pins. No rebuild, cloud
or Play change, public release, commerce or production admission.
Actual signing still requires the operator's native local password prompts.
