package com.orchel.catalog.material.g3

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.takeOrElse
import com.orchel.catalog.icons.OrchelIcons
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.recipe

/*
 * Small Material parts the Material pack's group G3 shares: a catalog icon in Material's `Icon`, and
 * Material's `IconButton` around one (40 dp drawn, 48 dp target).
 */

/** A catalog icon in Material's `Icon`; decorative unless it has a [description]. */
@Composable
internal fun CatalogIcon(name: String, description: String? = null, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, filled: Boolean = false) {
    val vector = catalogIcon(name, filled = filled) ?: return Box(modifier)
    Icon(vector, contentDescription = description, modifier = modifier, tint = tint)
}

/** Material's `IconButton` with a catalog icon, named [description]. */
@Composable
internal fun CatalogIconButton(icon: String, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, tint: Color = LocalContentColor.current) {
    IconButton(onClick = onClick, modifier = modifier, enabled = enabled) { CatalogIcon(icon, description, tint = if (enabled) tint else tint.copy(alpha = 0.38f)) }
}

/**
 * A menu row's icon size: [named] when its recipe part names one, else the size a ListItem's leading
 * icon takes in this pack (the recipe's `leadingIcon`), which the Menu's own rows also draw at.
 */
@Composable
internal fun menuIconSize(named: Dp): Dp = named.takeOrElse { recipe("ListItem").part("leadingIcon").iconSize }
