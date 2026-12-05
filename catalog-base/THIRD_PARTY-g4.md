# Third-party code in catalog-base, group G4

Added by `catalog-base-components` (group G4: in-content navigation, media, data and chrome), beside `THIRD_PARTY.md`.

## Compose Unstyled

- Library: Compose Unstyled, https://github.com/composablehorizons/compose-unstyled
- Version: 2.10.2 (tag `2.10.2`, commit `a87ffd36ed5c45529155f71054cfa3a4104c71a3`)
- Licence: MIT, Copyright (c) 2026 Composable Horizons; the licence header is kept in the copied file.
- Copied: 3 November 2026, for the Orchel pack's `Tabs` (decision 5 of `catalog-contracts`: copy, do not depend).
- Where: `src/main/kotlin/com/orchel/catalog/unstyled/g4/`

| File | From |
|---|---|
| `unstyled/g4/TabGroup.kt` (`UnstyledTabGroup`, `TabList`, `Tab`, `TabPanel`) | `composeunstyled-tab-group/src/commonMain/kotlin/com/composeunstyled/TabGroup.kt` |

Changes: the package is `com.orchel.catalog.unstyled.g4` and every top-level declaration is `internal`; nothing else. Orchel owns the file from the copy date; upstream changes are not tracked.
