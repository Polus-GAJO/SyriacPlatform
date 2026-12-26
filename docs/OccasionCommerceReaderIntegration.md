# Real Occasions reader integration — isolated device checkpoint

The operator reported BUILD SUCCESSFUL for the reader-boundary checkpoint
`3e8374d`: remote contract host tests and actual Android debug reader compilation.
This increment connects the real Occasions cover, library management, reader,
search and favorites to the exact guarded runtime-owned library. It does not
duplicate sessions in a separate unguarded library.

## Isolated mode

- Explicit `-PoccasionCommerceReaderIntegration=true`, only
  `:androidApp:assembleDebug`; build output is isolated from regular apps.
- Use only the default Android debug signing configuration. An inherited
  `occasionsDebugKeystore` property is deliberately ignored without reading its
  path. Other conflicting property names are reported, never their values.
- Package `org.syriacplatform.commerceintegration`; no network, billing,
  backup, production keys/SKU or Play upload. The alternate debug launcher
  is not registered in ordinary builds. Ordinary application ID and startup
  are unchanged. The existing offline signed synthetic public catalog + free
  archive are reused as fixtures, not as production trust.
- A new AndroidKeyStore key belongs only to the isolated test app UID. First
  enrollment is explicit; no automatic replacement of missing or inconsistent
  keys/history. No paid ZIP, decision authority or checkout port.
- The single runtime owns its registry/history and exposes the guarded
  library directly to the existing reader model. The model closes search,
  withdraws index rows and refuses management while a reader, search or
  favorites is active. The dialog checks runtime action availability and the
  model reopens only fresh entries/search after dismissal. Process restart
  returns to the actual cover, not management.
- The native media resolver is deliberately restricted to verified FREE
  entries of the isolated reader test host. It is not a production paid media
  resolver; the reader lifetime lease and playback shutdown remain required.

## Operator check (no cloud or new Play release)

From the separate worktree, run the existing compile-only host test gate if
desired, then connect one authorized phone and run:

```powershell
.\tools\Test-OccasionCommerceReaderIntegration.ps1
```

The script checks package, debug launcher, permissions, and exact fixture
inventory before installing only the isolated APK. No uninstall or state
clearing. The marker is
`READER INTEGRATION INSTALLED AND STARTED / NORMAL APPS UNCHANGED`.

1. Initialize once if prompted. The green book cover/index opens. Open
   Manage library; Download **Free test rite**, but **Paid test rite —
   locked** must remain locked.
2. Close management; the free rite must appear in the real cover/index.
   Open its Synthetic test prayer and see the Syriac text ܫܠܡܐ. Return to
   index. If practical, search for ܫܠܡܐ and open the result.
3. Fully close the app, turn off internet, reopen. The free rite should still
   appear and open. No paid rite in the actual index or search.
4. If removal is tested, remove the free rite, dismiss management; the index
   and search must no longer expose it. Reinstall locally if desired.

The fixture has only synthetic text and a small declared test image; it is
not a comprehensive audio/notation or real author-content test. Production
catalog/publisher identity, authoritative runtime, paid media and account-free
restoration remain separate gates. Do not enable purchase or deploy services
as part of this checkpoint. Keep Shhimo's separate branch and worktree untouched.

## Device acceptance — 26 December 2026

The operator confirmed the Android device test after `3025859`: the free
synthetic rite downloads/installs, opens from the actual Occasions index,
and remains available after closing the application and disconnecting the
internet. This accepts the reported free-reader/offline path. Search,
favorites, removal and the paid lock were not explicitly reported in this
acceptance; do not claim those as additional device observations.

The corrected isolated network fixture's paid-path acceptance remains in
NetworkCommerceCorrectedTransition.md; no repeat purchase is needed.
The reader remains isolated, with no production trust or access enabled.
Proceed to OccasionPublicationPreflight.md for actual author-content planning.

