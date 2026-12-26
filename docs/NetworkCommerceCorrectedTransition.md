# Network commerce corrected test transition (v3)

The broken v2 Android fixture signed an incorrect manifest fingerprint. The
corrected deterministic synthetic catalog is
`6c2297ceeff5d97c5986eb6f96c196fa0bd23b5ce1a5f43d52398ac9f22834fc`.
Do not clear phone data, rotate the installation or decision key, reset the
old ledger, or publish this test package to production. The new publisher is
limited to this synthetic test. The existing phone installation must have no
installed rite, pending removal, checkout-attempt marker or decision history.
The original ledger must have no commerce activity or acknowledgement attempt.

1. In Cloud Shell, download only the prepared corrected public ZIP:
   `cp ~/.syriac-network-library-v1/corrected-public-v2/public-fixture.zip ~/syriac-network-public-corrected-v2.zip`
   then `cloudshell download ~/syriac-network-public-corrected-v2.zip`.
2. On Windows, synchronize the branch and run
   `tools/Prepare-NetworkCommerceInternalRelease.ps1` (PowerShell).
   The import checks the exact old and new signed catalogs and stable pins.
   Host tests, including the actual corrected free and paid synthetic ZIP
   installer, must pass before the AAB is built and signed. No paid ZIP goes
   into the AAB. Use the existing dedicated test upload key.
3. Once the signed v3 AAB is verified, run
   `tools/Deploy-CorrectedNetworkCommerceLedger.ps1`. This creates only a new
   D1/Worker and uploads the new content-addressed synthetic ZIP. The original
   D1 and Worker are retained. Save the new D1 ID from the output.
4. After synchronizing Cloud Shell, run
   `bash tools/play-commerce-proof/network-library/deploy-corrected-readonly.sh NEW_D1_UUID`.
   This verifies the original revision and installation key, secret version 2
   and exact corrected R2 digest; deploys the existing Cloud Run test service
   against the new isolated ledger. Acknowledgement remains disabled.
5. Only after successful deployment, upload the signed v3 AAB to the existing
   internal testing track. Update the installed app through Google Play; do
   not uninstall or clear app data. Prove the free download and offline
   reopen before any further paid test. No real rights or production changes.

The Windows/Android build and actual remote deployment require operator
verification. The previous debug APK and old release artifacts are retained;
the old debug build procedure is superseded by the corrected internal AAB.

## Device acceptance and one limited checkout

The operator reported successful internal v3 free rite installation, app close,
network disconnection and offline reopen. The corrected Worker/D1 and Cloud
Run revision `syriac-commerce-network-library-00003-tn9` were deployed,
and the operator approved one additional synthetic license-tester purchase.
Only the sandbox app `org.syriacplatform.sandbox.commerce` may receive temporary
app-level Play order-management permission for the verifier service account.
Keep existing read access and do not grant account-wide permissions.

In Cloud Shell, synchronize the branch and run
`bash tools/play-commerce-proof/network-library/checkout-window.sh open`.
This stages the existing image with only a one-hour acknowledgement deadline
and verifies the revision before routing traffic. The server independently
enforces one durable acknowledgement attempt. Test with the CHF 1.00 approved
Google test instrument only. Cancel if actual payment is displayed. After the
checkout returns, use Verify ownership, then Download for the paid test rite.
Never repeat checkout if the outcome is uncertain.

After the test or any refusal, run
`bash tools/play-commerce-proof/network-library/checkout-window.sh close`,
then revoke temporary order-management permission in Play Console.
The original corrected read-only revision becomes active again. The deadline
is a fail-safe, not a replacement for closing and removing permission. Verify
both installed test rites after closing the app and going offline. No real
purchase rights are created. The revision guard was tested on synthetic
revision objects; actual Cloud Run changes require operator verification.

## MO.6.4D.8 — corrected end-to-end Android network fixture ACCEPTED

Operator-reported acceptance (26 December 2026), after the checkout health
phase correction `cec0d15`:

- Signed internal AAB version 3 (1.2-network-internal), retained SHA-256
  `bafd89043257acb010c802465b248f75d4d4ec112e29de57f57e840119bd46dc`.
  Installed as a Google Play internal update, preserving the phone installation.
- Corrected isolated D1 `syriacplatform-commerce-network-fixture-v2`,
  UUID `445d1ac4-8d31-4160-96bc-540cf79015b6`, Worker
  `syriac-commerce-network-ledger-v2`; operator deployment output confirmed
  anonymous HTTP 401 and synthetic R2 archive upload. Corrected read-only
  Cloud Run revision `syriac-commerce-network-library-00003-tn9` reported
  healthy, R2 digest verified, anonymous purchase challenge HTTP 403.
- The operator first confirmed free rite installation and offline reopen.
  After opening the one approved temporary test checkout, the operator
  reported completing the paid test steps successfully (mock checkout,
  verification of ownership and installation). Both synthetic rites remained
  available after closing the app, disconnecting the network and reopening.
  The operator confirmed removal of temporary Play order-management
  permission and completion of the instructed test procedure.
- This is device acceptance of the isolated shared library network fixture,
  not a production purchase or entitlement. No purchase tokens, payment
  credentials, installation keys or secret values are recorded. The close
  script was instructed and the operator reports the whole procedure
  completed; its exact output, final Cloud Run traffic and aggregate D1
  acknowledgement count were not independently retrieved in this turn.
  Do not reopen checkout or reset any data to repeat the accepted scenario.
  If cloud closure is ever uncertain, check the traffic and restore the
  pinned read-only revision; keep Play write permission removed.

### Next boundary

MO.6.4D.8 sandbox end-to-end acceptance is complete. The next implementation
work is ordinary Android Occasions integration in a separate gated staging
configuration, preserving the accepted UI and free/local behavior. Review
existing app/runtime composition and catalog/SKU mapping first. Keep this
synthetic app, test authority, keys, D1 and R2 namespace isolated; no
synthetic receipt may unlock real content. Production needs its own reviewed
publication/key/identity mapping, account-free legitimate restoration across
installations, cancellation/refund reconciliation and security/operational
review plus ordinary app regression. No production deployment, purchase,
permission, real content publication or branch merge is authorized by this
acceptance. iOS remains a separate subsequent gate.
