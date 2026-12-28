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
