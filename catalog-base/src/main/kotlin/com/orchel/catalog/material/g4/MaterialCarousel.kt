package com.orchel.catalog.material.g4

import com.orchel.catalog.icons.orBlank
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
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.CollectionInfo
import androidx.compose.ui.semantics.CollectionItemInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.collectionInfo
import androidx.compose.ui.semantics.collectionItemInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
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
import com.orchel.catalog.icons.catalogIcon
import com.orchel.catalog.icons.iconRole
import com.orchel.catalog.recipe
import kotlinx.coroutines.launch

/**
 * [com.orchel.catalog.Material3Pack]'s `Carousel` (parts `viewport`, `slides`, `indicator`): Compose
 * foundation's `HorizontalPager` with every slide composed, snapping by item (the next slide peeks
 * in) or by page, slides clipped to the recipe's shape; Material tonal icon buttons for the previous
 * and next slide (the single-pointer alternative to the swipe, in Material's own colours and target),
 * the same as accessibility actions on the viewport, and "Slide n of m" announced politely, drawn as
 * dots when `showIndicator`. Material 3's carousels are not used: they are experimental, mask each
 * item to keyline sizes and expose no slide position (decided while building).
 */
internal object MaterialCarousel : CarouselComponent() {
    @Composable
    override fun A2uiComponentScope.DrawCarousel(model: CarouselModel, modifier: Modifier) {
        val recipe = recipe("Carousel")
        val slides = recipe.part("slides")
        val dot = recipe.part("indicator")
        val currentDot = recipe.part("indicatorCurrent")
        val status = recipe.part("viewportStatus")
        val count = model.slides.size
        val state = rememberPagerState { count }
        val scope = rememberCoroutineScope()
        val go: (Int) -> Unit = { page -> scope.launch { state.animateScrollToPage(page) } }
        val current = state.currentPage
        Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(recipe.part("viewport").gap)) {
            Box(Modifier.fillMaxWidth()) {
                HorizontalPager(
                    state = state,
                    modifier = Modifier.fillMaxWidth().semantics {
                        role = Role.Carousel
                        collectionInfo = CollectionInfo(1, count)
                        customActions = carouselActions(state, go)
                    },
                    pageSize = if (model.snapPage) PageSize.Fill else PeekPageSize,
                    // A carousel bleeds (design-foundations): its slides scroll under the edge, the first on the gutter.
                    contentPadding = PaddingValues(horizontal = LocalBled.current),
                    pageSpacing = slides.gap,
                    beyondViewportPageCount = count,
                ) { page ->
                    Box(
                        Modifier.fillMaxWidth().clip(slides.shape).semantics {
                            isTraversalGroup = true
                            collectionItemInfo = CollectionItemInfo(0, 1, page, 1)
                        },
                    ) { ChildRef(model.slides[page]) }
                }
                if (!model.controls && !model.showIndicator) CarouselQuietAnnouncement(current, count)
            }
            if (model.controls) {
                Row(Modifier.fillMaxWidth().padding(horizontal = LocalBled.current), verticalAlignment = Alignment.CenterVertically) {
                    FilledTonalIconButton(onClick = { go(current - 1) }, enabled = current > 0) {
                        Icon(catalogIcon(iconRole("chevronLeft")).orBlank(), contentDescription = G4Strings.PREVIOUS_SLIDE)
                    }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                        if (model.showIndicator) {
                            Row(
                                Modifier.semantics { contentDescription = G4Strings.slide(current, count); liveRegion = LiveRegionMode.Polite },
                                horizontalArrangement = Arrangement.spacedBy(dot.gap),
                            ) {
                                repeat(count) { i ->
                                    val style = if (i == current) currentDot else dot
                                    Box(Modifier.size(style.width, style.height).clearAndSetSemantics { }.background(style.background, style.shape))
                                }
                            }
                        } else {
                            Text(G4Strings.slide(current, count), Modifier.politeStatus(), style = status.type, color = status.content)
                        }
                    }
                    FilledTonalIconButton(onClick = { go(current + 1) }, enabled = current < count - 1) {
                        Icon(catalogIcon(iconRole("chevronRight")).orBlank(), contentDescription = G4Strings.NEXT_SLIDE)
                    }
                }
            } else if (model.showIndicator) {
                // catalog-reach `controls: false`: no buttons and no slide line; the dots where shown (the announcement is over the viewport otherwise).
                CarouselQuietStatus {
                    Row(
                        Modifier.semantics { contentDescription = G4Strings.slide(current, count); liveRegion = LiveRegionMode.Polite },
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
