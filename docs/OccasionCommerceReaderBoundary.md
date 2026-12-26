# Occasion commerce reader boundary — integration checkpoint

Branch: `feature/occasions-library`. Parent: `30abb9388ad69591f14f0253f428cf51042d2d21` (operator acceptance of corrected end-to-end network sandbox).

The operator confirmed the free and paid synthetic rites persist offline after
one approved test purchase, and removed Manage orders and subscriptions. This
checkpoint neither repeats that purchase nor uses the sandbox's credentials,
keys, database, receipts, app identity or archive as production authority.

## First change in the actual reader path

- The remote library publishes a repository guarded by exact current session
  membership and the current local access decision. Checking occurs before
  returning even a cached validated snapshot. The original validated data is
  reused rather than loaded again; raw installer sessions remain internal to
  the admission process. The ordinary authored/local preview is unchanged in
  its policy.
- The actual Occasions preview reader checks current membership before creating
  a native backend. Its one-reader media resolver and notation callback are
  retired on withdrawal or ViewModel disposal. Retirement rejects subsequent
  resolutions and results of a resolution that was retired during the call.
  An already delivered URI or already rendered content cannot be recalled by
  this fence; the host must close reader, search, favorites and native playback
  before any entitlement refresh, replacement, or removal.
- Extend the existing signed free/paid integration test to check retained
  repository and media callbacks, denial, preservation of free access and
  installed files, verified restoration, and explicit removal. Add a local
  media-lease test. No provider, purchase route, production host or automatic
  startup changes in this checkpoint.

## Verification gate (not yet operator-verified)

From the platform directory of this branch, run:

```powershell
.\gradlew.bat :shared:testAndroidHostTest :androidApp:compileDebugKotlin -PremoteCatalogContractTest=true -PoccasionReaderCompileCheck=true
```

The host test filter already includes LocalOccasionLibraryTest and
RemoteOccasionInstallerIntegrationTest. The expected new markers are
`OCCASION READER MEDIA LEASE RETIREMENT / IN-FLIGHT REFUSAL OK` and
`GUARDED COMMERCE LIBRARY / FREE / PAID OFFLINE / DENIAL / RESTORATION / RETAINED READER REFUSED OK`.
The explicit compile-only flag disables author-content generation only for these exact two tasks; ordinary builds are unchanged. No phone, Google Play upload or Cloud Shell required for this checkpoint.
The Android host test/build must complete before further production wiring.

## Next increment

Bind the guarded library owner and its management port into the real
Occasions library surface, with an explicit staged startup choice and no
sandbox key reuse. Before any production download/checkout: review the
actual catalog/free-paid mapping, production identifiers, signing and
decision trust, private storage, account-free restore, and cancellation
handling independently. No production entitlement or purchase is enabled
by this reader checkpoint.

Keep `feature/content-display-improvements` (Shhimo/content work) separate.
Do not merge, stash, reset or switch that branch as part of this checkpoint.
Use a dedicated clean worktree if the ordinary working directory is in use.
