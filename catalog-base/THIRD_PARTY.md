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

## Icons

None are compiled in (sdk-icons-from-data). A release carries the icons its screens name, from its
project's set, as path data with that set's notice (`icons` part, `notice`); the platform pins the
sets and their licences (`packages/contracts/icons/library/`).

## Taffy (open-pencil's fork)

- Library: Taffy, https://github.com/open-pencil/taffy (a fork of https://github.com/DioxusLabs/taffy)
- Version: commit `15f262bc037c8d91ec6b6cebdb1a736e65d68389`, the one the design canvas pins (`layout-engine/PIN`)
- Licence: MIT, Copyright (c) 2018 Visly Inc. and (c) 2026 Taffy Authors (its LICENSE); version 0.16.1 of the crate.
- Built from source, not copied: `layout-engine/build.sh` fetches the fork at the commit, applies `layout-engine/binding.patch` (a C ABI for the batched interface) and compiles `liborchel_layout.so` into this library (one-layout-engine, 21 December 2026). Its Rust dependencies are pinned by `layout-engine/Cargo.lock`.
