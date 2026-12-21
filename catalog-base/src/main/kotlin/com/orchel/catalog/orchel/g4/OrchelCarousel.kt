package com.orchel.catalog.orchel.g4

import com.orchel.catalog.surfaceLook
import com.orchel.catalog.reportLooks
import com.orchel.catalog.icons.iconRole
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import com.orchel.catalog.g1.LocalBled
import androidx.a2ui.compose.runtime.A2uiComponentScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import com.orchel.catalog.g4.CarouselComponent
import com.orchel.catalog.g4.CarouselQuietStatus
import com.orchel.catalog.g4.CarouselQuietAnnouncement
import com.orchel.catalog.g4.CarouselModel
import com.orchel.catalog.g4.ChildRef
import com.orchel.catalog.g4.G4Strings
import com.orchel.catalog.g4.PeekPageSize
import com.orchel.catalog.g4.carouselActions
import com.orchel.catalog.g4.politeStatus
import com.orchel.catalog.recipe
import kotlinx.coroutines.launch

/**
 * [com.orchel.catalog.orchel.OrchelPack]'s `Carousel` (parts `viewport`, `slides`, `indicator`) on
 * Compose foundation's `HorizontalPager`, every slide composed, snapping by item (the next slide
 * peeks in) or page, slides clipped to the recipe's shape; previous and next as Unstyled icon
 * buttons (the single-pointer alternative to the swipe) and as accessibility actions; "Slide n of m"
 * announced politely, drawn as dots when `showIndicator`. It never advances by itself.
 */
internal object OrchelCarousel : CarouselComponent() {
    @Composable
    override fun A2uiComponentScope.DrawCarousel(model: CarouselModel, modifier: Modifier) {
        val recipe = recipe("Carousel")
        val slides = recipe.part("slides")
        val dot = recipe.part("indicator")
        val currentDot = recipe.part("indicatorCurrent")
        val status = recipe.part("viewportStatus")
        val navDisabled = recipe.part("viewportNavDisabled").opacity ?: 1f
        val count = model.slides.size
        val state = rememberPagerState { count }
        val scope = rememberCoroutineScope()
        val go: (Int) -> Unit = { page -> scope.launch { state.animateScrollToPage(page) } }
        val current = state.currentPage
        // A carousel bleeds (design-foundations): its slides scroll under the edge, the first on the gutter.
        val bled = LocalBled.current
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(recipe.part("viewport").gap)) {
            Box(Modifier.fillMaxWidth()) {
                HorizontalPager(
                    state = state,
                    modifier = Modifier.fillMaxWidth().reportLooks { listOf(recipe.part("viewport").surfaceLook("viewport")) }.semantics {
                        role = Role.Carousel
                        collectionInfo = CollectionInfo(1, count)
                        customActions = carouselActions(state, go)
                    },
                    pageSize = if (model.snapPage) PageSize.Fill else PeekPageSize,
                    contentPadding = PaddingValues(horizontal = bled),
                    pageSpacing = slides.gap,
                    beyondViewportPageCount = count,
                ) { page ->
                    Box(
                        Modifier.fillMaxWidth().clip(slides.shape).reportLooks { listOf(slides.surfaceLook("slides")) }.semantics {
                            isTraversalGroup = true
                            collectionItemInfo = CollectionItemInfo(0, 1, page, 1)
                        },
                    ) { ChildRef(model.slides[page]) }
                }
                if (!model.controls && !model.showIndicator) CarouselQuietAnnouncement(current, count)
            }
            if (model.controls) {
                Row(Modifier.fillMaxWidth().padding(horizontal = bled), verticalAlignment = Alignment.CenterVertically) {
                    OrchelG4IconButton(iconRole("chevronLeft"), G4Strings.PREVIOUS_SLIDE, { go(current - 1) }, recipe, "viewportNav", enabled = current > 0, disabledAlpha = navDisabled)
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (model.showIndicator) {
                            Row(
                                Modifier.semantics { contentDescription = G4Strings.slide(current, count); liveRegion = LiveRegionMode.Polite }
                                    .reportLooks { listOf(currentDot.surfaceLook("indicator")) },
                                horizontalArrangement = Arrangement.spacedBy(dot.gap),
                            ) {
                                repeat(count) { i ->
                                    val style = if (i == current) currentDot else dot
                                    Box(Modifier.size(style.width, style.height).clearAndSetSemantics { }.background(style.background, style.shape))
                                }
                            }
                        } else {
                            OrchelG4Text(G4Strings.slide(current, count), status.type, status.content, Modifier.politeStatus())
                        }
                    }
                    OrchelG4IconButton(iconRole("chevronRight"), G4Strings.NEXT_SLIDE, { go(current + 1) }, recipe, "viewportNav", enabled = current < count - 1, disabledAlpha = navDisabled)
                }
            } else if (model.showIndicator) {
                // catalog-reach `controls: false`: no buttons and no slide line; the dots where shown (the announcement is over the viewport otherwise).
                CarouselQuietStatus {
                    Row(
                        Modifier.semantics { contentDescription = G4Strings.slide(current, count); liveRegion = LiveRegionMode.Polite }
                            .reportLooks { listOf(currentDot.surfaceLook("indicator")) },
                        horizontalArrangement = Arrangement.spacedBy(dot.gap),
                    ) {
                        repeat(count) { i ->
                            val style = if (i == current) currentDot else dot
                            Box(Modifier.size(style.width, style.height).clearAndSetSemantics { }.background(style.background, style.shape))
                        }
                    }
                }
            }
        }
    }
}
