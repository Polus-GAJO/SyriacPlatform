# Optional prayer-index titles (improvement 5)

## Authoring contract

Add an optional **Short Text (255)** field named `IndexTitle` to the author database's `ExistsIn` table, with Required = No and no default value. This is an occurrence-level editorial title, not a change to `LocationN`, `Location`, `QoloN` or the identity of any prayer/text. The same ExistsIn occurrence retains the same custom title wherever it is reused.

After backing up the live Access database, close open forms/tables that use ExistsIn and use table Design View, or execute once in the Access VBA Immediate window:

```vb
CurrentDb.Execute "ALTER TABLE [ExistsIn] ADD COLUMN [IndexTitle] TEXT(255);", dbFailOnError
```

Do not run that statement if the field already exists. Enter a short Syriac or Arabic label in the desired ExistsIn record; leave other records Null. Regenerate the author schema snapshot with `ExportAuthorDatabaseSchema` after making the real database change. The repository schema snapshot must reflect the actual Access database, not a manually fabricated export.

## Export/package/runtime behavior

Both existing Access exporters already select every ExistsIn column: occasion uses SELECT DISTINCT E.*, and book/Shhimo uses SELECT E.*. No VBA exporter edit is needed. Existing exports without the new header continue to load. Leading/trailing whitespace is trimmed; Null, missing, empty and whitespace-only values are treated as absent. The field is written as optional `indexTitle` on text and resolved-Qolo liturgical items in `liturgical-items.json`. It is separate from `locationTitle`; the package schema version is unchanged and old packages remain readable. Older readers that ignore unknown JSON keys retain their old labels.

- Non-melodic item: when IndexTitle is present, use it in the prayer index; otherwise show the existing location (or the existing generic fallback).
- Resolved Qolo: an explicitly entered IndexTitle replaces the displayed list label. When absent, retain the existing location and Qolo name combination.
- Unresolved Qolo and legacy inline Text retain their existing export/display behavior.
- Both Occasions and Shhimo apply the same index-label selection and the accepted Arabic/Syriac title size ratio.
- No changes to reader headings, notes, search, favorites, audio, navigation, identities, library installation or commerce.

## Acceptance

1. Update the live database schema, fill one non-melodic item title, leave a comparable item empty, optionally set a Qolo title, and export the changed occasion or book.
2. Confirm `ExistsIn.csv` contains the `IndexTitle` column and the authored value.
3. For an occasion, rebuild only the changed occasion(s), with all four test occasions still in the author-preview APK, for example from the repository root:
   ```powershell
   .\occasions-preview.ps1 -OccasionIds 370,378,379,380 -RefreshIds 370
   ```
   Replace 370 with the actual changed occasion ID(s). For Shhimo, export the book and media from Access, then run:
   ```powershell
   .\shhimo-preview.ps1
   ```
4. Confirm the custom label appears, the empty record still displays the old title, and the item opens the same content. Re-export after clearing a title to verify the fallback again.
5. Run relevant buildtools and shared host tests.

## Author acceptance (2026-12-26)

The author confirmed successful testing of improvement 5 after entering an IndexTitle for a record and leaving other titles empty. The entered title appeared in the prayer index; records without a title retained their liturgical location. The author explicitly accepted this result as exactly requested. Implementation: `bf10b8c`.

Pending administrative closeout: regenerate and commit the authoritative Access schema export. Separate Shhimo device verification, the optional Qolo override, clearing a previously populated title, and the host-test suite were not separately reported in this acceptance; do not record them as executed.
