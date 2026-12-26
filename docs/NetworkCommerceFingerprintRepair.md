# Network commerce fixture repair — 2026-12-26


### Network fixture: free installation refused — confirmed package fingerprint defect

On 2026-12-26, operator's Play-installed v2 displayed `Request not completed`
for the free synthetic archive. This does not use R2 or Play billing.
Reproduced the exact original public catalog SHA-256
`6a000a49e525af09bda36437a0c0408528f2d85dc9873b24c286d4b1bd749791` locally.
Both archives have valid transport SHA-256 but the generator used a JSON
list of file digests as `contentVersion` rather than the platform's sorted,
big-endian name-length/name/file-length/raw-bytes framing. Independent
Python ZIP extraction confirmed both advertised revisions mismatch.
`LocalOccasionInstaller.validate` correctly refuses them before publication.

The generator now uses the exact PackageTraceability framing. Public
preflight inspects both small fixture ZIPs and checks each manifest and
signed catalog revision against their expanded content. Regression tests
pin independently calculated good fingerprints and reject the original
ones. Selected network and commerce tests: 27/27.
The prior catalog is no longer acceptable for a new build. The corrected
catalog SHA-256 is `6c2297ceeff5d97c5986eb6f96c196fa0bd23b5ce1a5f43d52398ac9f22834fc`.

`prepare-corrected-public.sh` prepares a separate corrected public archive
locally in Cloud Shell using the retained authority public key, preserving
original assets, decision key, source key and R2 credentials. Locally
exercised first preparation and rerun with synthetic private keys and the
reproduced original catalog. It performs no cloud changes. The app's
existing public config/history and D1 authority pin deliberately refuse
changed catalog trust; a new catalog cannot simply be swapped in. STOP
before uploading/building until a separately reviewed test-only transition
is ready. No clearing data, uninstalling, modifying D1 pins, R2 permissions,
Play acknowledgment, or real-entitlement issuance. Android device acceptance
remains outstanding; no Android build in this workspace.
