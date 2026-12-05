package com.orchel.catalog.orchel

import com.orchel.catalog.CatalogPack

/**
 * `com.orchel/orchel@1`, the neutral pack on the headless base (catalog-contracts), and the drawer set
 * a brand pack runs on. Button and TextField are drawn on Compose Unstyled's `UnstyledButton` and
 * `UnstyledTextField`, copied into `com.orchel.catalog.unstyled`; Text, Row, Column, List and Card on
 * Compose foundation. Its tokens and recipes are the resolved golden, compiled in; nothing in this
 * package imports Material. The components are registered per build group in `G1Components.kt` to
 * `G4Components.kt`.
 */
object OrchelPack : CatalogPack() {
    override val resolved by lazy { compiled("orchel") }
    override val groups = listOf(OrchelG1, OrchelG2, OrchelG3, OrchelG4)
}
