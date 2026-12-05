package com.orchel.catalog

import com.orchel.catalog.material.MaterialG1
import com.orchel.catalog.material.MaterialG2
import com.orchel.catalog.material.MaterialG3
import com.orchel.catalog.material.MaterialG4

/**
 * `com.orchel/material3@1`, the Android default and the fallback before any bundle: the catalog's 51
 * components on Material 3 Expressive composables (Material 3 1.5.0-beta02; Row, Column and the
 * outlined Card keep the AndroidX Material A2UI defaults). Its tokens and recipes are the resolved
 * golden, compiled in. The components are registered per build group in `material/G1Components.kt`
 * to `G4Components.kt`, each drawing from `material/g1` to `g4` and the pack-neutral behaviour in
 * `g1` to `g4`.
 */
object Material3Pack : CatalogPack() {
    override val resolved by lazy { compiled("material3") }
    override val groups = listOf(MaterialG1, MaterialG2, MaterialG3, MaterialG4)
}
