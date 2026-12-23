# MO.6.4D.7 initial acquisition — isolated candidate, NOT deployed

Second product, in the existing **SyriacPlatform Commerce Test** app only:
- package: org.syriacplatform.commerce.fixture
- product: fixture_bound_occasion_370
- name: Bound Commerce Test Item
- purchase option: fixture-bound-buy (Buy, non-consumable)
- CHF 1.00, same region/test setup as the first product

Do not remove or change fixture_occasion_370 or use a real payment method.
**Do not buy the new item yet.** The existing version 3 still targets the
old product. The server candidate now includes test-only fulfillment, but
is not deployed or wired to Android v3.

## Isolated implementation

The protected AndroidKeyStore P-256 candidate derives a 64-character
domain-separated installation correlation for the second product. Google
must return that exact developer-provided obfuscated account identifier
from its authoritative ProductPurchaseV2 API. It is neither a Google
account identifier nor a general user identity. Require exact test card,
package, SKU, purchase option, quantity, unconsumed/unrefunded completed
purchase and recognized payment/acknowledgement state. The server verifies
the canonical DER P-256 signature over operation, fixed scope, single-use
nonce, installation fingerprint and SHA-256 of the presented opaque token.
The app never needs a Google access token, Cloudflare token or signing key.

The candidate service takes an expiring high-entropy operator pairing
secret (the environment contains its SHA-256, not the actual code), and
checks it before cryptography, external requests or D1. A separate Worker
accepts only Google-signed, exact-command-body-bound runtime ID tokens
with the previously verified numeric service account identity. D1 pins one
installation and one source, consumes challenges atomically, records only
verified correlated test observations and preserves terminal cancellation.
It uses new bound_fixture_* tables and DOES NOT modify the existing runtime
or operator records. Already-acknowledged evidence alone cannot create
the initial observation. Pending/uncertain evidence does not create a
positive observation. The explicit first input is a per-installation key,
not a verified identity for a different device. No copied-token restore,
account enrollment, production entitlement or real Occasion download.

The app-side key class is not invoked by v3. Version 4 now wires checkout correlation, signed proof, server verification,
synthetic download and an atomic no-backup local receipt to the dedicated
diagnostic UI. Read downloaded test offline verifies the pinned signature,
exact bytes and current installation key possession without network.
An empty successful inventory read suspends an existing test receipt
locally; it is not a signed revocation. No raw purchase token is stored;
full server-side refund reconciliation after inventory removal is deferred.
An existing local receipt blocks another checkout in this one-source test.
The v4 prepare/inspect/sign scripts preserve the previous accepted bundles.
The Android build and manifest inspection must pass on the author's PC
before upload or purchase.
No deployment or IAM permission was changed in this checkpoint.

## Server fulfillment candidate

The operator reports the second SKU is activated. Keep the existing v3
and its acknowledged order untouched. A synthetic test-only receipt
must be committed in D1 before the server records an acknowledgement
attempt and invokes Play. A separate fresh authoritative read must show
acknowledgement confirmed before a one-use, short-lived grant is issued.
The signed test license includes the installation fingerprint and exact
sandbox object/hash. Download requires the same installation signature
and a matching confirmed receipt; only the exact synthetic text object
may be returned from the private R2 binding. No real entitlement,
Occasion archive, or production payment is authorized by this service.

The full local integration test uses real cryptographic signatures,
SQLite transactions, mock provider operations, and a simulated R2
binding to demonstrate ordering, single-use download, recheck without
duplicate acknowledgement, terminal cancellation and preservation of
the old proof table. All 165 local Node tests passed. Android build and
cloud deployment have NOT been performed. Java/Node canonical digest and signing input vectors match on the local JVM using Android key API stubs; this does NOT establish Android SDK compilation. A lost/ambiguous external
write requires a new verified observation; never retry from an HTTP
status alone.

Run local test matrix:
    node --test tools/play-commerce-proof/*.test.mjs tools/play-commerce-proof/cloud-run-fixture/*.test.mjs tools/play-commerce-proof/runtime-d1-fixture/*.test.mjs tools/play-commerce-proof/bound-fixture/*.test.mjs

The developer uses actual ephemeral cryptographic keys plus local SQLite;
Google and Worker transport are injected in the local HTTP end-to-end
test. This is not live provider evidence. Actual Android compilation and
protected key on device require the author's build. Any new externally
reachable service must be explicitly approved, with app-level pairing,
cost controls, TLS, bounded requests, revocation and no real rights.
A temporary Play write permission and test-only signing identity/secret
were approved by the author. Use only for the new fixture test. The public
authority SPKI is pinned in the client and checked against the existing
Cloud Shell private key and Secret Manager version before deploy.
The actual private key stays outside the repository. The pairing code
stays outside the repository, is valid for 8 hours, and must not be sent
in chat. Cloud Run is network-accessible, with application-layer pairing
and signature checks; the old private Cloud Run service remains unchanged.
Costs are possible; max instances is not a budget cap.

## Operator sequence (no new purchase until ready)

1. Windows: pull feature/occasions-library, build with
   tools/Prepare-PlayCommerceInternalBundle.ps1, inspect and sign exactly
   the v4 artifact with the previous dedicated upload key, upload to
   Internal testing only, update the existing test app without uninstalling.
2. Windows: tools/Deploy-BoundCommerceFixture.ps1 creates only the dedicated
   Worker and fixed synthetic R2 object. Anonymous request must return 401.
3. Cloud Shell: pull the same branch, run with Bash
   tools/play-commerce-proof/bound-fixture/deploy-bound-fixture.sh.
   This stages an explicit source directory without secrets, checks
   the runtime identity, deploys the new instance, and checks health and
   anonymous challenge rejection. The code expires after 8 hours.
4. Only when the operator and app are ready, temporarily grant Manage
   orders and subscriptions to the existing verifier on the fixture app
   only. Read the code locally using cat ~/.syriac-bound-fixture/pairing-code.txt.
   Enter the code in the app, read inventory, select one test checkout
   with the always-approves test card. The app itself sends the token;
   no manual copying. Verify saved test receipt offline after closing
   and reopening the app. Do not buy another test order if uncertain.
5. Remove temporary Play order-management permission immediately after
   the test. Take the new Cloud Run service offline after proof is accepted
   (do not delete the previous private service or D1 data). The signed
   synthetic receipt remains verifiable offline; this is not production
   refund reconciliation or customer ownership.

Official references:
https://developer.android.com/google/play/billing/developer-payload
https://developer.android.com/reference/com/android/billingclient/api/BillingFlowParams.Builder
https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2


## Live acceptance — 2026-12-23

Author reported v4 one mock acquisition successfully verified, Play
acknowledged, private synthetic R2 object downloaded and signed local test
receipt saved. After app close, network disconnection and reopen, offline
receipt/key proof and the fixed text were verified. Temporary app-scoped
Manage orders and subscriptions permission was removed. D.7 is accepted;
do not perform another checkout or redeploy. Swiss Play Billing Lab country
settings needed renewal (two-hour lifetime); an expired or mismatched
pairing was cleared by renewing only the Cloud Run pairing variables.
Preserve the proof. Close public invocation of this specific bound test
service before further integration; do not delete other services or D1.
The test authority and synthetic receipts must not be used as real rights.
See docs/CommerceEntitlements-MO64.md for the next integration boundary.
