# Shhimo home — HP.1–HP.3 first implementation trial

Date: 2026-12-17. Branch: `feature/shared-navigation-ui`.
Baseline: accepted internal UI `fd5ccc7`, documentation `e76bc5a`.

## Author-approved direction

The Shhimo opening page evokes a traditional Syriac liturgical book bound in
flat, matte, dark wine-colored velvet. The original supplied circular cross
medallion is centered in the composition; seven fixed Syriac-only weekday
labels radiate around it, four on the right and three on the left. No animation,
visible day buttons, additional rays, fabric folds or ornamental borders.
Moderate gold (#C5A05D), wine gradient (#702638 / #4D1121 / #280910).
The exact supplied Syriac title is above the wheel and the smaller church
inscription is below when there is space. The approved interior parchment
and Liquid Glass controls remain unchanged.

## Implementation trial

- Shared commonMain Compose home component and pure wheel geometry; existing
  Shhimo data loading, day/sequence identities, callbacks and qinto selection
  remain in ShhimoDailyScreen. Existing Occasion home and internal pages
  are outside this change.
- Source artwork: author-supplied WhatsApp Image 2026-12-16 at 8.26.00 PM(2).webp
  (1528 × 1525, transparent). Render-sized PNG derivative (512 px, same artwork,
  no redraw/recolor); static procedural matte velvet JPEG. Both live in shared
  Compose resources; no Android-only copy or background blur.
- Sunday begins upper right, clockwise, with all seven labels upright and
  tilted; chronological accessibility order independent of interface direction.
  The layout uses measured Serto text and nonoverlapping rotated touch targets,
  at least 48 dp. Adaptive size on standard fonts; ordered linear fallback on
  very narrow or enlarged-text displays. Scrolling preserves access on short
  windows. Hidden optional subtitle only when it does not fit. Localized
  accessibility day descriptions (AR/EN/FR/DE); visible day text only Syriac.
- Existing qinto, service and search controls are presented via shared glass
  components. Android-specific light native system icons for the dark cover,
  scoped and restored when leaving it. Existing parchment mechanism unchanged.
- Current-day highlighting is deferred: do not introduce a civil-calendar
  assumption for the author's liturgical day or change the day navigation domain.
- A geometry test is included for bounds, order, slot identity and fallback.

## Verification pending

The first code and artwork trial is not author-approved on-device yet. Run on
the user's Windows development workstation (with existing local content,
development-content.properties and Android SDK):

```powershell
cd D:\SyriacPlatform\platform
.\gradlew.bat :shared:testAndroidHostTest :androidApp:assembleDebug :shhimoApp:assembleDebug
```

Test portrait, rotation, enlarged text, Arabic and non-Arabic interface direction,
all seven day selections, back navigation, qinto, search, service/favorites,
system bar contrast and the unchanged internal pages in both applications.
Record actual build output, screenshots and device observations before acceptance.
No iOS build or device verification claimed; Phase 13 remains deferred.
No version, branch merge, content package, signing or release changes.
