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

The app-side key class is not invoked by v3. The app checkout, binding
client, release v4 build/inspect/sign scripts, deployment configuration,
signed local right and download integration
must be finished BEFORE asking the author to make the single test purchase.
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
cloud deployment have NOT been performed. A lost/ambiguous external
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
require review before use; do not grant yet.

Official references:
https://developer.android.com/google/play/billing/developer-payload
https://developer.android.com/reference/com/android/billingclient/api/BillingFlowParams.Builder
https://developers.google.com/android-publisher/api-ref/rest/v3/purchases.productsv2
