# M'ad'dono V7 paid test — 31 December 2026 pause checkpoint

This is an operator-observed checkpoint, not a production release or proof of ownership.

## Retained accepted state
- Real app package org.syriacplatform, V7 source 4ce1c5b7f9a21c27fedf377c7ccd2b0c1a02ba73, signed AAB SHA-256 647090d456d215151ebfaa886bf5dfaaa9398fdc53e0b74e25fa23ee48006f70. Installed on the existing internal track.
- Free occasion 370 retained on the V7 test device; exact paid candidate 379 visible. CHF 1 Swiss-only product occasion_379, option occasion-379-buy, activated for the test. Test card and no-charge notice observed in Google Play. No permanent entitlement.
- One completed test checkout was automatically cancelled because acknowledgement was not received. Do not repeat the checkout until the read-access issue is diagnosed.
- Host test-v2 logs: checkout challenge/check and three purchase challenge/reconcile pairs returned HTTP 200. A successful HTTP response is not an ownership decision. Isolated ledger readback: CHALLENGES (4,4), SOURCES [], DECISION []. No recorded purchase source or decision.
- Read-only diagnostic from commit 4b0820cf03c4f604d9497830480d5c82471bae3c minted a short-lived Android Publisher token but orders.get returned HTTP 401 before ProductPurchaseV2 could be read. Exact temporary operator binding removed; original runtime binding unchanged. This suggests access/scope/permission trouble but does not by itself establish the precise cause.

## Before pausing
As of this checkpoint the paid host may still be open and the purchase option may still be active; closure is NOT yet observed. Close only isolated test ingress using the existing operator-confirmed command:
```
node tools/occasion-production/deploy-internal-paid-test.mjs --close
```
Confirm `CLOSE MADDONO INTERNAL PAID TEST`. Deactivate the single test purchase option in Play Console, retaining product and app. Do not delete the app, test ledger, receipt, archive, signing files or existing test resources. The test lease and scoped grants expire 2027-01-01T08:03:44.732Z. Do not reuse the expired configuration, blindly extend the lease, or activate the primary gate. Min instances are zero; retained cloud resources may still incur costs.

## Resume
1. Verify test ingress closure (or expiry), inactive purchase option, and retained receipts.
2. Review app-specific and account permissions for the existing syriac-occasion-play-read and syriac-occasion-play-ack service accounts in Play Console. Do not grant global admin, broaden production permissions or combine the accounts merely to diagnose HTTP 401. Read API and acknowledgement capabilities require separately reviewed authorization.
3. Identify and correct the provider access issue, and verify the old order read if authorized; record only safe diagnostic outcomes. If a new test is required, prepare a reviewed fresh finite lease and matching public client config; V7's embedded expiry/key pin prevents silent lease renewal. Evaluate the smallest safe release change rather than assuming V7 can reuse a new lease.
4. Complete paid test acknowledgement, download, offline read during test lease; later production permanent ownership/restore and gifts remain distinct acceptance tasks.

No order IDs, purchase tokens, private credentials, secret or personal addresses are recorded here.
