# SyriacPlatform — shared visual design

Date: 2026-12-16  
Branch: `feature/hymn-liquid-glass`  
Accepted hymn UI code checkpoint: `3054567e4f900bb7c3abe2b47b3ccdca927e8d32` (author's visual and functional observation; full cross-application regression pending).

## 1. Agreed visual identity

Shhimo and Occasions should share the design of their internal liturgical pages wherever their functionality is common. The applications retain their separate content and navigation semantics.

| Page type | Agreed direction | Implementation status |
|---|---|---|
| First / home page | App-specific background and content composition, including a meaningful icon representing the application's content. Do not force the shared parchment treatment on this page. | Design to be developed and approved separately. |
| Prayer list | Use the same approved parchment background as the hymn details page. Extend the glass design to the list contents and controls, using circular or capsule-shaped surfaces sized to their content. | Agreed direction; not yet migrated. |
| Hymn / liturgical item list | Same parchment and glass design as the prayer list and hymn details page. | Agreed direction; not yet migrated. |
| Hymn details | Parchment reading surface, fully transparent toolbar gaps, floating glass controls, transparent system navigation background and compact glass audio player. | Implemented and author-approved in the trial. |

List presentation must preserve authored ordering, titles, hierarchy, navigation, qinto selection, search/favorites and queue behavior. Group related controls in shared capsules; keep independent controls circular where appropriate. The precise arrangement, sizes and treatment of longer list items will be reviewed on-device. Do not wrap the actual continuous reading text in decorative glass containers.

Reuse a single approved parchment asset and a shared background mechanism, rather than duplicating the image or independently tuning each application. Extend the Android background wrapper to internal list pages when those pages are migrated. The current background asset is local development content at `platform/shared/src/androidMain/assets/shhimo-parchment.jpg`; preserve local assets and do not assume the image is committed to GitHub.

## 2. Accepted hymn visual baseline

The following commits implement the trial:

- `1f8006f`: shared glass components and transparent floating hymn toolbar.
- `0d8db21`: denser glass core to maintain control legibility over scrolling text.
- `e6f47f5`: shadow elevation increased from 3 dp to 5 dp; author approved the visual result.
- `6a36776`: removed the app-drawn dark navigation scrim; parchment continues behind the native navigation area. Request dark navigation icons for the current light parchment and restore the prior setting on exit; author approved.
- `3054567`: two glass capsules for the hymn audio player, circular musical notation icon drawn independently of system fonts, localized accessibility description, and measured player clearance for translation and reading content. Author reported the result was beautiful and everything worked well.

Shared reusable components live in `platform/shared/src/commonMain/kotlin/org/syriacplatform/presentation/components/glass/` (GlassDesignTokens and GlassComponents). Current glass tokens: top/middle/bottom tint alpha 0.74/0.86/0.72; reflected rim; shadow 5 dp. Toolbar gaps have no continuous surface. Keep the accepted balance between translucency and legibility.

The musical notation symbol is language-neutral; retain its localized accessibility description and existing single/multiple/unavailable notation behavior. The audio player's glass style is currently enabled only by `HymnDetailsScreen`; other player call sites retain the original visual style. Apply the same shared styling to the list-page player when that page is migrated.

The glass look is simulated by alpha gradients, rim highlights and shadows, with no backdrop sampling, live blur or optical refraction. The author accepted the current result and prefers performance preservation over a true backdrop blur if it costs speed or resources. A real blur remains deferred; consider it only with measured rendering/memory impact and a safe fallback.

Android native navigation icons remain system-owned; do not draw replacement controls or assume their geometry. The current app treatment is scoped to the parchment page.

## 3. Verification and next work

The author progressively approved spacing, operation of the toolbar controls, landscape, smooth scrolling during audio playback, readability after tint tuning, shadow refinement, transparent navigation area and the final audio/notation icon trial. The instructed device test path was Shhimo Android; no independent device test, quantitative profiling, full regression logs, equivalent post-change Occasions test or iOS validation have been supplied in this trial.

Before accepting LG.7 and integrating this branch:
- Run `:shared:testAndroidHostTest`, `:androidApp:assembleDebug` and `:shhimoApp:assembleDebug` using the existing local packages.
- Verify both Android applications on-device in portrait and landscape: toolbar/notation, translation while playing, seeking including verse intervals, favorites/search/back navigation, system icon legibility and restoration outside parchment pages.
- Retain the existing Phase 13 iOS Foundation and Phase 12B roadmap; this is an isolated visual-design trial, not an iOS or distribution acceptance.

The list-page migration and individual home-page design are a distinct next UI scope. Reuse the approved components rather than creating different effects for each screen. No change to content source, package format, application version, signing or release policy is implied.

This direction supersedes the earlier hymn-only parchment and full-width translucent toolbar design restriction in `shhimo-ui-baseline-and-eight-qine-2026-11-23.md` for future visual migrations. Preserve its functional and data decisions.
