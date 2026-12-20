# SyriacPlatform — shared visual design

Date: 2026-12-16  
Branch: `feature/shared-navigation-ui`  
Accepted internal-page UI code checkpoint: `fd5ccc70f7cf744f944e62156e55f8782c427be4` (SN.4; author acceptance in the Android visual/device scope).  
Historical accepted hymn UI code checkpoint: `3054567e4f900bb7c3abe2b47b3ccdca927e8d32` (branch `feature/hymn-liquid-glass`; LG.7 documentation checkpoint `1e77920`). Separate automated logs and quantitative profiling not supplied.

> **Latest visual acceptance (2026-12-17):** both book covers and launcher artwork are author-approved in the Android visual scope; see section 7 for the final Occasions label-only checkpoint and verification limits. The internal-page baseline metadata above is historical.

## 1. Agreed visual identity

Shhimo and Occasions should share the design of their internal liturgical pages wherever their functionality is common. The applications retain their separate content and navigation semantics.

| Page type | Agreed direction | Implementation status |
|---|---|---|
| First / home page | App-specific background and content composition, including a meaningful icon representing the application's content. Do not force the shared parchment treatment on this page. | Implemented and author-approved separately in the Android visual scope; see section 7. |
| Prayer list | Shared parchment; centered, directly clickable titles and descriptions, a subtle warm glyph shadow, no visible list-item surface; floating glass navigation and other controls. | Implemented and accepted in the Android visual scope. |
| Hymn / liturgical item list | Same parchment and clickable text treatment; continuous prayer text remains directly on the page; glass controls for navigation and playback. | Implemented and accepted in the Android visual scope. |
| Hymn details | Parchment reading surface, fully transparent toolbar gaps, floating glass controls, transparent system navigation background and compact glass audio player. | Implemented and accepted by the author in both Android applications. |

List presentation must preserve authored ordering, titles, hierarchy, navigation, qinto selection, search/favorites and queue behavior. Group related controls in shared capsules; keep independent controls circular where appropriate. Glass surfaces are reserved for controls, not clickable list text or continuous reading text. Longer list items wrap naturally; their accessible touch targets retain a minimum size.

Reuse a single approved parchment asset and a shared background mechanism, rather than duplicating the image or independently tuning each application. The Android background wrapper now covers the internal prayer and hymn-list pages as well as hymn details. The current background asset is local development content at `platform/shared/src/androidMain/assets/shhimo-parchment.jpg`; preserve local assets and do not assume the image is committed to GitHub.

## 2. Accepted hymn visual baseline

The following commits implement the trial:

- `1f8006f`: shared glass components and transparent floating hymn toolbar.
- `0d8db21`: denser glass core to maintain control legibility over scrolling text.
- `e6f47f5`: shadow elevation increased from 3 dp to 5 dp; author approved the visual result.
- `6a36776`: removed the app-drawn dark navigation scrim; parchment continues behind the native navigation area. Request dark navigation icons for the current light parchment and restore the prior setting on exit; author approved.
- `3054567`: two glass capsules for the hymn audio player, circular musical notation icon drawn independently of system fonts, localized accessibility description, and measured player clearance for translation and reading content. Author reported the result was beautiful and everything worked well.

Shared reusable components live in `platform/shared/src/commonMain/kotlin/org/syriacplatform/presentation/components/glass/` (GlassDesignTokens and GlassComponents). Current glass tokens: top/middle/bottom tint alpha 0.74/0.86/0.72; reflected rim; shadow 5 dp. Toolbar gaps have no continuous surface. Keep the accepted balance between translucency and legibility.

The musical notation symbol is language-neutral; retain its localized accessibility description and existing single/multiple/unavailable notation behavior. The glass compact player is enabled on hymn details and on the internal Shhimo prayer-queue player after SN.1. Prayer-list playback controls in both apps use shared glass controls. Keep app-specific home-page presentation separate.

The glass look is simulated by alpha gradients, rim highlights and shadows, with no backdrop sampling, live blur or optical refraction. The author accepted the current result and prefers performance preservation over a true backdrop blur if it costs speed or resources. A real blur remains deferred; consider it only with measured rendering/memory impact and a safe fallback.

Android native navigation icons remain system-owned; do not draw replacement controls or assume their geometry. The current app treatment is scoped to the parchment page.

## 3. Verification and next work

The author progressively approved spacing, operation of the toolbar controls, landscape, smooth scrolling during audio playback, readability after tint tuning, shadow refinement, transparent navigation area and the final audio/notation icon trial.

**LG.7 acceptance — 2026-12-16:** the author reported testing both Android applications, confirmed that the changes are good and do not adversely affect application operation, and explicitly accepted the design. LG.1–LG.7 are accepted within that reported device-functional and visual scope. Code checkpoint remains `3054567e4f900bb7c3abe2b47b3ccdca927e8d32`.

The requested regression command was `./gradlew.bat :shared:testAndroidHostTest :androidApp:assembleDebug :shhimoApp:assembleDebug`. Separate Gradle output and individual test reports were not supplied; do not record an independently verified automated regression result. The author's device observation is not quantitative performance or memory profiling, exhaustive regression coverage, or iOS validation. Retain those checks as separate verification items before broader production acceptance.

The hymn trial was accepted on its isolated branch; the subsequent internal list-page migration is recorded in section 4. No branch merge, release, version increment or tag. The individual home-page designs remain a distinct future UI scope. No change to content source, package format, application version, signing or release policy is implied.

This direction supersedes the earlier hymn-only parchment and full-width translucent toolbar design restriction in `shhimo-ui-baseline-and-eight-qine-2026-11-23.md` for future visual migrations. Preserve its functional and data decisions.

## 4. Shared navigation visual baseline — SN.1–SN.4

The list migration is a follow-on to LG.7, not a numbered platform phase. The branch `feature/shared-navigation-ui` descends from the hymn acceptance documentation checkpoint `1e77920`.

| Step | Code checkpoint | Decision and evidence |
|---|---|---|
| SN.1 | `abf5632` | Extend shared parchment, floating glass header and playback controls to the internal list pages in both Android apps. Full-width glass list items worked in the author's tests of both applications, but appeared visually too busy. |
| SN.2 | `329ba54` | Center content-sized translucent capsules, preserve minimum touch targets and reduce opacity/elevation. The author reported much better sizing but an unattractive gray fill. |
| SN.3 | `7901b08` | Trial a warm, highly translucent tint with no elevation and a soft rim. The author concluded that even this treatment was not harmonious with the bare manuscript background. |
| SN.4 | `fd5ccc7` | Remove list capsules entirely. Render clickable text directly on the parchment with a subtle warm glyph shadow. Retain accepted glass control surfaces. The author explicitly accepted the final visual design on 2026-12-16. |

### Implementation and visual rules

- Android `ParchmentHymnBackground` is reused for Occasions occasion/prayer/hymn details and for Shhimo selected-day/prayer/hymn pages. First/home pages are not included in this migration. The asset remains local (`platform/shared/src/androidMain/assets/shhimo-parchment.jpg`); it is not in the Git tree at this checkpoint. Preserve it locally and transfer it when preparing another workstation.
- `GlassNavigationHeader` provides transparent header gaps, centered localized titles, back/search controls and the existing Shhimo qinto selector where applicable. The approved LG control appearance remains unchanged: tint alpha 0.74/0.86/0.72 with rim and 5 dp elevation.
- `LiturgicalNavigationItem` in `GlassNavigationComponents.kt` is a shared, centered, content-sized clickable column with no visible background, border or elevation. It retains click feedback, button semantics, minimum 48 dp touch dimensions, 18 dp horizontal padding and wrapping. List spacing is 8 dp; vertical item padding is 8 dp or 10 dp for prayer names.
- `withNavigationItemShadow()` applies a text glyph shadow, not a shadow beneath a rectangle. Shared tokens: warm brown ARGB `0x405A3B29` (approximately 25% opacity), x/y offsets 0.4/0.8 dp, blur radius 1.2 dp, converted to pixels via local density. Existing fonts, language direction, title colors and text hierarchy are retained. Occasions prayer descriptions receive the same restrained shadow. Continuous reading text and first/home page text are not changed by this list treatment.
- Glass remains for actions (back, search, qinto, play all, queue navigation, hymn toolbar, notation and player controls); list entries are textual navigation, not decorative buttons. No true backdrop blur or optical refraction; no new rendering dependency.
- Preserve authored content, ordering, selection, search, favorites, queue/audio behavior and navigation identities. Do not reinterpret the SN.1–SN.3 trials as the accepted list style.

### Acceptance and handoff

**SN.4 accepted — 2026-12-16.** The author reported functional list testing of both applications earlier in SN, gave screenshot-based visual feedback on capsule size and color, requested their complete removal, and expressly accepted the resulting visual milestone. Final separate build/test logs, detailed final per-device coverage, quantitative rendering/memory measurements and iOS validation were not supplied. This is an author-approved visual baseline, not a claim of independent automated or production regression completion.

The current code checkpoint is `fd5ccc70f7cf744f944e62156e55f8782c427be4`. Documentation of this acceptance is separate and changes no Kotlin code. Retain both visual branches and the Phase 12A accepted base; do not silently merge into main or the Phase 13 working branch. Resume the existing Phase 13 iOS Foundation and then Phase 12B as planned; reconcile the accepted shared UI branch with the active iOS work explicitly before integrating. Individually designed Home pages remain open. No package/content migration, release, version increment, tag or signing changes.

## 5. Independent home-page design — Shhimo (first trial; pending acceptance)

2026-12-17: the author approved the artistic direction (flat burgundy velvet,
original circular cross medallion, seven static radially tilted Syriac day
labels, moderate gold, exact Syriac title above and optional smaller
inscription below) and authorized the first implementation. See
[ShhimoHomeVisualTrial.md](ShhimoHomeVisualTrial.md) for the implementation
scope, resource provenance, adaptive layout and pending verification.
This is not an accepted Android device checkpoint yet. Keep the accepted
SN.4/LG.7 internal pages and existing navigation/data contracts. The
Occasions home remains open; Phase 13 is temporarily deferred by the author.

### Shhimo HP.4 verification and HP.5 refinement (2026-12-17)

The author reported successful practical testing of the Shhimo home in
portrait and landscape, day and prayer pages at `9439a82`, with screenshots
of both home orientations. The only remaining requested adjustment was
additional spacing between the large Syriac book name and the following
inscription. HP.5 adds 14 dp of spacing in that shared heading; final
visual confirmation remains pending. See ShhimoHomeVisualTrial.md.
The Occasions home is still a separate future design scope; no iOS
verification or branch integration is implied.

### HP.5 acceptance and HP.6 weekday highlight (2026-12-17)

The author confirmed the HP.5 Shhimo cover spacing at `d70e1be` and
asked to highlight the current weekday before beginning the Occasions
home. Keep the accepted composition fixed; use brighter gold and a
subtle glyph glow for the device's local civil weekday only. This is not
a calendar-service or qinto change. The shared presentation owns the
visual rule; the Android date adapter is platform-specific. See
ShhimoHomeVisualTrial.md. HP.6 build and device verification are pending.

### HP.6 author acceptance and shared search refinement (2026-12-17)

The author confirmed the current-day highlight at `67c85c2` and
requested a final shared search refinement: direction-aware back arrow
instead of the visible Back label, warm pale yellow paper background
(#F8F0D9) and readable warm dark ink (#30271B). Preserve search session,
scroll, results and accent/highlight colors; scope the palette to the
search screen. This refinement applies to both apps through commonMain,
without changing the approved home or hymn artwork. Device verification
of the search styling remains pending.

### Shhimo launcher artwork (2026-12-17; pending author verification)

The author confirmed the search visual refinement at `37b0a62` and
requested the final Shhimo visual asset: simple gold Syriac lettering
(ܫܚܝܡܐ above ܣܘܪܝܝܐ) over the exact approved burgundy velvet
source, with no medallion, border or extra text. Use Serto Jerusalem and
normal cover gold #C5A05D, with the title slightly larger.
Android adaptive, round, legacy and 512 px store-candidate artworks are
provided only for Shhimo. See ShhimoHomeVisualTrial.md for generation
and verification details. Pending Android device confirmation; no
iOS, release, or Occasions icon acceptance implied.

### Final Shhimo visual acceptance — 2026-12-17

At launcher checkpoint `3233524` the author explicitly confirmed that
the Shhimo visual design has no remaining deficiencies and requested
the transition to Occasions. This closes the Shhimo visual design scope
(including HP.5/HP.6, shared search finish and launcher artwork) as the
author-approved baseline. Preserve that baseline; a separate Android
regression log and iOS verification are not implied. Occasions home
requires an independently agreed visual identity before implementation.

## 6. Occasions home — agreed concept; deferred to MO.4 (2026-12-17)

The author approved flat dark-green velvet and a book title with a
table of contents plus the shared internal visual style. The author
then selected a downloadable library of independently installed
occasions. Do not mock a fixed or false list as actual content. Develop
the local multi-package library foundation first, then implement the
visual home against installed occasions and an addition/catalog entry.
Exact Syriac title, ordered list and final artwork remain pending.
See `OccasionsLibrary-MO.md`. Shhimo remains accepted and unchanged.

### Occasions library menu trial — 2026-12-17

Following author-reported acceptance of unified library favorites at
`56ab50c`, reuse the Shhimo shared service menu (Favorites, Settings,
Contact, About) and the approved glass capsule for the menu/search
controls in the neutral Occasions index. The existing shared settings
UI updates the library-wide preference store. No final Occasions cover,
title, catalog ordering, menu placement or green texture approved by
this trial; MO.4 remains a separate visual design task. New Android
menu device/build and ordinary baseline regression pending. Preserve
the accepted Shhimo visuals and internal reading pages.

## MO.3.4 device acceptance and MO.4.1 green library cover trial — 2026-12-17

At corrected checkpoint `7ed0a09`, the author reported that everything
was verified and worked, and requested the green home page. Accept
MO.3.4 in that reported Android functional scope; no separate new build
log, full ordinary single-preview/Shhimo regression or iOS verification
was supplied. The Material 3 progress UI fix is documented in
OccasionsLibrary-MO.md.

MO.4.1 makes the admitted library index an independent dark-green
book-cover presentation in commonMain. Reuse the actual approved
Shhimo flat velvet image with a static color-matrix mapping of its
red-channel luminance into forest green (R=0.26R+1, G=0.79R+3,
B=0.54R+2 in 8-bit channels); no additional bitmap or alteration of the
Shhimo asset. The background continues beneath native system bars.
Use the same cover gold #C5A05D, the bundled Syriac font, a provisional
Syriac title ܛܟܣ̈ܐ (pending the author's exact wording), and a thin gold
divider plus localized Contents / الفهرست / Sommaire / Inhaltsverzeichnis.
Only the actual admitted entries are shown, in their existing registry
order, with original names and optional descriptions. OccSort is not
currently carried in the runtime Occasion model; canonical catalogue
ordering is a separate future task, not inferred from IDs.

Use a single adaptive scrolling LazyColumn with a compact landscape
heading and bounded reading width, minimum 48 dp tappable rows, wrapping
names and no cards, numbering or simulated download actions. Reuse the
accepted floating search/menu glass capsule over the content, measure
its clearance and allow content to scroll through the transparent gaps.
Honor saved user font scale and system accessibility scale without the
extra landscape reading magnification on the cover; search/reader
presentation retains that magnification. Generalize the existing Android
light-system-bar adapter for dark covers while preserving the Shhimo
call site and parchment policy. No new domain, preference, audio, search,
favorites, catalogue/install or navigation logic. The downloadable
catalogue/add action awaits a real implementation; do not imply that
this opt-in packaged preview already supports downloading.

The first green variant and exact book title await author visual approval
in both orientations. Verify long/short names, scrolling, menu/search,
font/language settings, opening both existing packages and returning,
status/navigation icon contrast on dark cover and on internal parchment.
Static code/resource review only; Windows build, device verification,
full regression and future iOS verification pending. No version change,
merge, release, local file deletion or modification of authored packages.

## MO.4.1 visual feedback and MO.4.2 final heading / launcher trial — 2026-12-17

At `88e83a1` the author supplied portrait and landscape screenshots
and confirmed the green cover, layout and remaining visual details
looked excellent. The requested changes are exact title
`ܡܥܰܕܥܕܳܢܳܐ` (replacing the provisional title), the index label
`الرتب الطقسية` (localized equivalents: Liturgical rites, Rites
liturgiques, Liturgische Riten), and moving the thin gold line beneath
that label to introduce the actual contents. Keep all other cover
layout, texture, navigation, and reading behavior unchanged.

The author also requested the Occasions phone launcher to follow the
accepted Shhimo model: the unvocalized text `ܡܥܕܥܕܢܐ` above
`ܣܘܪܝܝܐ`, in cover gold #C5A05D over the same green cloth.
Use the shared original velvet source and the exact green-cover
channel mapping from MO.4.1, center square crop, and the bundled
Serto Jerusalem OTF. Shape each logical-order Syriac string RTL using
RAQM; no manually reversed glyphs. Static Android-only launcher
resources use an opaque texture and transparent lettering on a 108 dp
adaptive canvas, a central 72 dp legacy/store composition, and a
monochrome lettering layer for themed launchers. The lines are centered
at 43.5 and 64.4 dp, both 22 dp font size; measured ink radius 29.5 dp
within the 33 dp central safe circle. Legacy and round icons are
provided at the existing five density levels. The 512 px opaque PNG
in androidApp/src/main is the store artwork candidate, not a store
submission. Existing manifest resource names remain unchanged.

Verified icon decoding, pixel dimensions, transparency, safe-area
measurement and square/round small-size visual previews. New artwork
and heading require an Android build and author device verification;
the previous screenshots confirm MO.4.1 visually, not a complete
regression or iOS result. No Shhimo artwork, content, app identifiers,
versions, release or merge changes; no package or local file deletion.

## 7. Final visual milestone — both book covers accepted (2026-12-17)

The author explicitly accepted the Shhimo book cover and launcher
at `3233524` (acceptance docs `23f2ecb`), then affirmed the
Occasions final green cover and launcher at `97cee8c6617236caab5287b2bef6e7be3b65bd25`. The only
remaining requested alteration was the launcher label, completed
as resource-only code checkpoint `4d6fb7290530957d1e7d558acc900de24f80056e` on
`feature/occasions-library`; final on-device label confirmation
remains pending.

| Element | Shhimo | Occasions |
|---|---|---|
| Book surface | Flat burgundy velvet | Same cloth texture, forest-green color matrix |
| Book title | `ܫܚܝܡܐ`, Syriac inscriptions | `ܡܥܰܕܥܕܳܢܳܐ` |
| Navigation | Fixed seven Syriac radial day labels around cross medallion; brighter current civil weekday; adaptive landscape arrangement | Scrollable real admitted liturgical rites; localized contents heading with thin gold divider underneath |
| Palette | Warm gold #C5A05D | Warm gold #C5A05D |
| Launcher artwork | `ܫܚܝܡܐ` above `ܣܘܪܝܝܐ` | `ܡܥܕܥܕܢܐ` above `ܣܘܪܝܝܐ` |
| Android launcher label | `ܫܚܝܡܐ` | `ܡܥܕܥܕܢܐ` (label-only change pending device check) |

Both covers continue beneath native system bars and use light native
icons on dark cloth. Shared floating glass navigation, parchment lists,
hymn reading/playback and yellow-paper search/back arrow are preserved;
no independent Android/iOS UI reimplementation. Home list/reading
data and favorite identities remain independent of appearance.
Android launcher artwork is static and the 512 px images are candidate
store resources only. No iOS launcher or store submission is implied.

This closes the author-approved visual design scope, not a complete
automated/device regression or production release. The local Occasions
prototype displays 378/379 only; catalog, actual download, canonical
catalogue order and durable package lifecycle remain future scope.
See [OccasionsLibrary-MO.md](OccasionsLibrary-MO.md) for the complete
verification ledger and handoff. Preserve all accepted branches;
no versions, IDs, merges, releases, or local data deletion.

## 2026-12-19 — Shared hymn UI icon refinement (discussion / pending)

Author proposes replacing the visually heavy black play triangle in the
hymn reader with the supplied ear-and-sound-wave reference; also asks for a
more elegant previous/next hymn control, suggesting monochrome pointing hands
(up/down) rather than the current stiff arrows. Suggested direction for
review: simplified monochrome line-art ear with discreet sound waves in
keeping with manuscript/approved glass palette, distinct pause/playing and
disabled states; compare small elegant hand/manicule outlines against soft
rounded chevrons for previous/next. Keep accessibility labels, hit areas,
direction semantics, RTL and contrast, and the shared existing behaviors
including verse and full-hymn playback. Confirm icon artwork and where it
applies before implementation. Both apps share the hymn reader; no separate
platform-dependent icon logic. Not an approval of a new icon design, and no
changes to approved cover, release or shared navigation in this checkpoint.

The accepted Shhimo visual baseline was included in the author's beta.3 export
and general fresh-install verification (see CurrentState.md); this does not
assert a new comprehensive visual regression or approve the proposed icons.

## 2026-12-19 — Shared hymn-reader icon refinement, implementation pending Android verification

The author approved the suggested monochrome listening ear with two sound
waves, distinct rounded pause bars, and outline pointing hands (manicule)
for previous/next hymns. Draw these in common Compose Canvas, not emoji,
platform fonts or duplicated Android/iOS resources. Use warm dark-brown
ink for dark inherited content colors, retain a light inherited color and
disabled alpha when required for contrast. Localized accessibility descriptions
(EN/AR/FR/DE) distinguish listening/pause and previous/next liturgical items;
vertical hand direction does not mirror in RTL. Keep 48dp minimum navigation
height and original placement, playback decisions, availability, verse taps,
seek/close and adjacent-item callbacks. The shared compact player opts into
this icon set only on the hymn screen. No change to prayer-list playback,
notation, book-cover or launcher appearance. The author-approved drawings
are implemented as line art; no Android rendering/build or iOS test has
been performed by the coding agent. Check both apps on the phone before
final visual acceptance, including disabled, playing/paused, rotation,
first/last hymn, notation and translation. No version increment or release.

## 2026-12-19 — Shared hymn icon device acceptance

The author reported the new shared icons for listening/pause and previous/next
hymn navigation at checkpoint 18ea8ee were tested on the phone and are good.
Accept within that author-tested scope. No comprehensive automated regression,
iOS verification or new beta export reported. Continue MO.5.4 library lifecycle
work without changing the accepted visuals.

## 2026-12-20 — MO.6.3E.1 remote library management integration, verification pending

Retain the accepted personal-library dialog/menu, cover, reader, search,
favorites and settings designs. In the isolated R2 sandbox only, reuse
the existing management screen with explicit Download action, catalog
download size, actual byte progress while transferring, and verification
status after the transfer. Keep the existing manual update/removal
confirmation pattern. Ordinary local management retains its existing
Add label, indeterminate progress and previous messages. No visual
redesign, release or author device acceptance yet.

### MO.6.3E.1 initial phone observation — catalog title

Author confirmed the library management dialog is available and the
installed row is visible. Screenshot revealed the technical manifest
packageName instead of the authored rite name. Correct the metadata
at the isolated catalog publisher/signer; retain the existing dialog,
style, layout and ordinary library appearance. Corrected device
rendering and full download flow still pending.

### MO.6.3E.1 — controlled Android management visual acceptance

Author observed the corrected authored Syriac title and package size
in the management screen and explicitly approved the appearance of
the real download progress percentage. Retain the shared dialog,
reader, cover and navigation baseline. Acceptance concerns the
author-tested isolated Android UI, not a comprehensive visual
regression, production release or iOS verification.
