# Third-party code in catalog-base: group G2 (actions and inputs)

## Compose Unstyled

- Library: Compose Unstyled, https://github.com/composablehorizons/compose-unstyled
- Version: 2.10.2 (tag `2.10.2`, commit `a87ffd36ed5c45529155f71054cfa3a4104c71a3`)
- Licence: MIT, Copyright (c) 2026 Composable Horizons; the licence header is kept in every copied file.
- Copied: 3 November 2026, for the `catalog-base-components` change, group G2 (the Orchel pack's CheckBox and Switch).
- Where: `src/main/kotlin/com/orchel/catalog/unstyled/g2/`

| File | From |
|---|---|
| `TriStateCheckBox.kt` (`UnstyledTriStateCheckbox`, `StateIndicator`) | `composeunstyled-tri-state-checkbox/src/commonMain/kotlin/com/composeunstyled/TriStateCheckBox.kt` |
| `ToggleSwitch.kt` (`UnstyledSwitch`, `Track`, `Thumb`, `SwitchThumb`) | `composeunstyled-toggle-switch/src/commonMain/kotlin/com/composeunstyled/ToggleSwitch.kt` |

Changes: the package is `com.orchel.catalog.unstyled.g2`, every top-level declaration is `internal`, and `buildModifier` is imported from the copy already in `com.orchel.catalog.unstyled`; nothing else. Not copied: Compose Unstyled's `RadioGroup` (its radio buttons are toggleable, announcing checked; the ChoicePicker's radio options are foundation `selectable` rows announcing selected, as Material's are), its `Slider` (single-thumb only; the Orchel pack's Slider, single or range, is drawn on Compose foundation) and its dropdown menu (the Orchel pack's dropdown opens through the overlay host). No `com.composables` artifact is a dependency. Orchel owns these files from the copy date; upstream changes are not tracked.
