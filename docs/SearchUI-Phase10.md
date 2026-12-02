# Phase 10.8 — Shared Search UI
Status: user-approved UX requirements; implementation pending.

## Entry and layout
Shared standalone search page. Search icon in the upper toolbar on applicable application pages, excluding the musical notation image viewer. Return to the originating page and reading position when leaving search without selecting a result. Preserve ongoing audio during search.
Search input, explicit search action, language selector (all by default), content scope selector (all by default), collapsed advanced options, and results below the controls.
Support whole word, substring, contiguous phrase (default), all words; normal precision by default, precise mode optional. Support contextual results by default and canonical results as an alternative. Page size 50.

## Results and navigation
Contextual results retain authored sequence, item and occurrence identities and ordered positions. Canonical results allow exploration of their liturgical uses. Opening a result should navigate to the correct content and verse where applicable. Returning to search restores query, filters, results and scroll position; leaving search restores the originating page. Weekly tone resolution must be application-aware, not hard-coded into the shared UI.
Highlight matching spans in original text with a subtle background, preserving original letters, diacritics and punctuation. Normalized offsets cannot be assumed to equal original offsets; design and test explicit mapping before implementation.

## Presentation
Reuse platform typography, locale, RTL behavior, user font size and portrait/landscape behavior. Shared UI must support future applications, not just Occasions and Shhimo.

## Next work
Inspect current toolbar, screen navigation, scroll state and playback ownership. Design search session state, original-text match mapping and result navigation adapters before modifying application screens. Verify device behavior and audio continuity. No application UI implementation yet.
