package com.orchel.catalog.material.g1

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g1.ListLook
import com.orchel.catalog.g1.LocalSurfaceScroll
import com.orchel.catalog.g1.pullGesture
import com.orchel.catalog.orchel.PackListDrawer
import com.orchel.catalog.recipe

/**
 * [com.orchel.catalog.Material3Pack]'s `List`: the shared eager list ([PackListDrawer]), its pull to
 * refresh (catalog-range) Material's `PullToRefreshBox` with Material's indicator in the `List`
 * recipe's `refresh` colour, at Material's positional threshold. The list does not scroll itself (it
 * is laid out eagerly inside the surface), so the box's nested-scroll pull is never offered; the
 * shared pull gesture drives the box's state instead, and the indicator stays while the action waits.
 */
internal object MaterialList : PackListDrawer() {
    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    override fun Refreshing(look: ListLook, modifier: Modifier, content: @Composable (Modifier) -> Unit) {
        val refresh = look.refresh ?: return content(modifier)
        val state = rememberPullToRefreshState()
        val threshold = with(LocalDensity.current) { PullToRefreshDefaults.PositionalThreshold.toPx() }
        val pull = refresh.pull
        LaunchedEffect(pull, refresh.refreshing) { if (!refresh.refreshing) state.snapTo(pull) }
        val color = recipe("List").part("refresh").content
        PullToRefreshBox(
            isRefreshing = refresh.refreshing,
            onRefresh = refresh.refresh,
            modifier = modifier.pullGesture(look.pull, LocalSurfaceScroll.current, threshold, enabled = !refresh.refreshing, onRefresh = refresh.refresh).semantics { customActions = refresh.customActions },
            state = state,
            contentAlignment = Alignment.TopStart,
            indicator = { PullToRefreshDefaults.Indicator(state, refresh.refreshing, Modifier.align(Alignment.TopCenter), color = color) },
        ) { Box { content(Modifier) } }
    }
}
