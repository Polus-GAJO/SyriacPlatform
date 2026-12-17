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

## HP.4 — Second visual trial (2026-12-17)

The author reported that the first portrait cover looked excellent, but asked
for a slightly larger medallion, tighter ray spacing and a prominent
ܫܚܝܡܐ book title above the existing inscription. The supplied landscape
screenshot showed the original square composition extending below the viewport.

- Portrait target medallion diameter grows from 41% to 45% of the wheel width
  (subject to label fit), radial gap reduced from 6 to 2 dp; measured labels
  retain 48 dp minimum touch targets. A 44sp Syriac book name precedes the
  existing exact inscription. The lower inscription remains optional in portrait.
- Dedicated shared landscape geometry places four days right and three left,
  with shallow 2–12 degree rotations. The first visible lazy-list item is the
  complete center composition; title and lower inscription are scrollable
  before and after it. The automatic landscape reading-font multiplier is not
  applied to the standalone Shhimo cover, but user and system font settings are
  respected; internal reading and hymn behavior are unchanged. Extremely short
  or enlarged-text windows retain the accessible list fallback.
- In the Shhimo day/prayer lists and the Occasion/prayer lists, replace the
  fixed-height header/list split with one full scrolling viewport and floating
  back/search/(when present) qinto controls. Initial content clearance is based
  on measured controls; scrolling exposes text in the gaps between capsules.
  The page title is a larger scrollable heading with a fine warm divider;
  descriptions, notes and prayer playback controls scroll with content.
  Existing queue callbacks, authored item order and search arrival are retained
  (Occasion prayer search index accounts for the new heading item).
- This is a separate pending UI trial; the hymn reader and artwork assets are
  unchanged. Occasion home design remains a later scope. No release, merge,
  version, signing, package or domain changes.
- Added shared geometry test cases for wide/compact landscape and accessibility
  fallback. The previous first-trial Android screenshots are author evidence;
  this second trial requires a fresh Android build and device validation of
  both orientations, all controls, search navigation and playback. No iOS or
  device acceptance claimed.

## HP.4 author verification and HP.5 spacing refinement (2026-12-17)

The author reported that the Shhimo cover in both orientations and the day
and prayer pages were thoroughly tested and looked excellent. Portrait and
landscape screenshots confirmed the new compositions. Code checkpoint
`9439a82`. The only further cover request was more separation between
ܫܚܝܡܐ and the following inscription.

HP.5 adds 14 dp of extra spacing below the book name in the shared heading
and includes that space in the optional footer fit calculation. All other
visual proportions, text, assets, navigation, and playback behavior remain
unchanged. The author test report pertains to HP.4; verify the small HP.5
adjustment on Android before final home-page acceptance. No independent
Gradle log, Occasions device verification of HP.4, iOS test, merge, or
version change is claimed.

## HP.5 author acceptance and HP.6 current-day distinction (2026-12-17)

The author confirmed that the HP.5 spacing and cover looked excellent
after checkpoint `d70e1be` and requested the previously discussed
current-day visual emphasis before moving to Occasions.

- The weekday matching the device's local civil date (Sunday = 1,
  Saturday = 7, matching authored day IDs) receives brighter warm gold
  (#F1D79E) and a restrained glyph glow (3 dp blur); all other names
  remain #C5A05D. No changes to size, position, hit targets, artwork,
  title, or navigation. This works in both orientations and the linear
  fallback, and screen readers receive a localized "Today" description.
- Shared presentation observes the weekday immediately on entry and when
  the lifecycle is started, then refreshes every 30 seconds while started
  and the cover is composed. Android supplies only the local date from
  Calendar; a corresponding date binding will be needed for iOS. No new
  dependency, animation, network request, or background service.
- This is deliberately a civil-calendar visual hint, not liturgical
  evening rollover, automatic prayer or qinto selection. A missing day
  is not fabricated. Android host tests cover weekday ordering, weekly
  wrap and timezone boundary. HP.6 needs a fresh build and device check;
  HP.5 visual acceptance is author-reported, not an independent test log.
- Occasions home design is the next visual scope after author confirmation.

## HP.6 acceptance and search visual finishing (2026-12-17)

The author explicitly confirmed that the current-day highlight at
`67c85c2` looked excellent on the Shhimo cover. The final request before
moving to Occasions is to replace the search screen's textual Back
button with the existing direction-aware BackNavigationButton and use
a warm yellow-ivory paper background (#F8F0D9, ink #30271B). Apply
the palette only inside shared SearchScreen, preserving accent and
match-highlight colors, saved scroll state, search controller and
navigation callbacks. This shared screen is used by both applications.
No new texture or image is required. The search visual change needs
Android visual/functional confirmation; no independent Gradle log or
iOS validation is claimed.

## Search visual approval and Shhimo launcher artwork trial (2026-12-17)

The author confirmed the search visual finish at `37b0a62` and requested
a final Shhimo-specific launcher icon: only ܫܚܝܡܐ above ܣܘܪܝܝܐ,
on the same burgundy velvet as the cover. Use the bundled Serto
Jerusalem font and the accepted normal gold (#C5A05D), without a frame,
medallion, or decoration. The book name is slightly larger.

- Source: commonMain Compose resource `drawable/shhimo_home_velvet.jpg`,
  center square crop, and `font/serto_jerusalem.otf`. Both lines are
  shaped right-to-left using the original Syriac strings rather than
  mechanically reversed text. Static artwork, no runtime UI logic.
- Android adaptive artwork has a 108 dp canvas with separate velvet
  and transparent lettering layers. All ink fits inside the central
  66 dp circular safe area; the measured greatest ink radius is 28.9 dp.
  The existing adaptive and themed icon declarations are retained.
  Legacy square/round launcher images use the centered 72 dp composition
  at mdpi through xxxhdpi; the opaque 512 px PNG is the store artwork
  candidate, not a store upload.
- Verified generated image decoding, dimensions, alpha where needed,
  safe-area bounds, and preview at 512/240/120/48 px. Android install,
  launcher masks, themed icons and final author acceptance are pending.
  No Occasions artwork, app versions, identifiers, package contents,
  navigation, or release/merge changes. A future iOS asset can use
  the same visual source and typography; iOS has not been built.

## Final author visual acceptance — 2026-12-17

Following launcher artwork checkpoint `3233524`, the author explicitly
confirmed that the Shhimo visual design is complete and asked to begin
the Occasions design. This supersedes pending author visual approval
statements in the preceding trials; it does not supply a new independent
Gradle log, detailed Android launcher-mask/device checks, or iOS
verification. The Shhimo visual scope is closed unless the author later
requests a change. Keep shared UI, navigation and liturgical behavior
unchanged. No merge, version increment, tag, or release.
