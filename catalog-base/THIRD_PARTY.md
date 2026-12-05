# Third-party code in catalog-base

## Compose Unstyled

- Library: Compose Unstyled, https://github.com/composablehorizons/compose-unstyled
- Version: 2.10.2 (tag `2.10.2`, commit `a87ffd36ed5c45529155f71054cfa3a4104c71a3`)
- Licence: MIT, Copyright (c) 2026 Composable Horizons; the licence header is kept in every copied file.
- Copied: 3 November 2026, for the `catalog-contracts` change (decision 5: copy, do not depend).
- Where: `src/main/kotlin/com/orchel/catalog/unstyled/`

| File | From |
|---|---|
| `Button.kt` (`UnstyledButton`) | `composeunstyled-button/src/commonMain/kotlin/com/composeunstyled/Button.kt` |
| `TextField.kt` (`UnstyledTextField`, `TextInput`) | `composeunstyled-text-field/src/commonMain/kotlin/com/composeunstyled/TextField.kt` |
| `BuildModifier.kt` | `composeunstyled-build-modifier/src/commonMain/kotlin/com/composeunstyled/BuildModifier.kt` |
| `ColoredIndication.kt` | `composeunstyled-colored-indication/src/commonMain/kotlin/com/composeunstyled/theme/ColoredIndication.kt` |
| `FocusRing.kt` | `composeunstyled-focus-ring/src/commonMain/kotlin/com/composeunstyled/FocusRing.kt` |
| `Outline.kt` (used by the focus ring) | `composeunstyled-outline/src/commonMain/kotlin/com/composeunstyled/Outline.kt` |

Changes: the package is `com.orchel.catalog.unstyled` and every top-level declaration is `internal`; nothing else. Not copied: the theming module (`buildThemeV2`, `ThemeProperty`, `minimumInteractiveComponentSize`); the pack's tokens are `OrchelTokens` and the interaction size is applied by the pack from `OrchelTokens.interactiveSize`. No `com.composables` artifact is a dependency. Orchel owns these files from the copy date; upstream changes are not tracked.

## Material Symbols

- Source: Material Symbols, https://github.com/google/material-design-icons (`symbols/web/<name>/materialsymbolsoutlined/<name>_24px.svg` and `<name>_fill1_24px.svg`)
- Version: branch `master` as fetched on 3 November 2026 (head `10ecc14790612ca8fd164e3f4ffe9c16fc50d5b7`, 23 October 2026)
- Licence: Apache License 2.0, Copyright Google LLC; https://www.apache.org/licenses/LICENSE-2.0. No NOTICE file ships with the repository.
- Used: the path data of 120 symbols (outlined, weight 400, grade 0, optical size 24; unfilled and filled), for the catalog's `$defs.IconName`, generated into `src/main/kotlin/com/orchel/catalog/icons/MaterialSymbols.kt` and drawn by `OrchelIcons`.
- Changes: the path strings are unchanged; they are wrapped in Compose `ImageVector`s (a 960 unit viewport translated by the SVG's `viewBox` offset). Six catalog names draw a differently named symbol (`payment` as `payments`, `phone` as `phone_enabled`, `play` as `play_arrow`, `rewind` as `fast_rewind`, `removeCircle` as `do_not_disturb_on`, `localOffer` as `sell`), and `favoriteOff` and `starOff` draw the unfilled `favorite` and `star`, since Material Symbols has no symbols by those names.

## Lucide

- Source: Lucide, https://lucide.dev (the `lucide-static` package's SVGs), as the platform's contracts pin them: `packages/contracts/icons/lucide.json` maps each catalog icon name to a glyph, and the platform's `lucide.glyphs.json` holds those glyphs' path data
- Version: `lucide-static` 1.66.0, published 31 October 2026
- Licence: ISC License, Copyright (c) 2026 Lucide Icons and Contributors (the glyphs derived from Feather under the MIT License, Copyright (c) 2013-present Cole Bemis); the full text ships in every binary at `src/main/assets/orchel/icons/lucide.LICENSE.txt`, synced by `scripts/sync-contracts.sh`.
- Used: the path data of the 120 glyphs the catalog's `$defs.IconName` maps to (core-components), for the packs whose `icons` is `lucide`, generated into `src/main/kotlin/com/orchel/catalog/icons/LucideGlyphs.kt` by `scripts/generate-lucide-icons.py` and drawn by `LucideIcons`.
- Changes: the path data is unchanged; each SVG path is compiled into Compose `PathData` calls on Lucide's 24 unit box, stroked with round caps and joins and no fill, at a stroke width that follows the drawn size (the design brief, 4.10) instead of Lucide's fixed 2.
