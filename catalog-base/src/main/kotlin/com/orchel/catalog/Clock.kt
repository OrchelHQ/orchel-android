package com.orchel.catalog

import androidx.compose.runtime.staticCompositionLocalOf
import java.time.Clock

/**
 * The clock the catalog reads "today" and "now" from: where a date picker opens without a value,
 * which day its grid rings as today, and the time a time picker starts at. The device's own clock
 * in its own zone; a screenshot gallery provides a fixed one so its images do not move with the date.
 */
val LocalCatalogClock = staticCompositionLocalOf<Clock> { Clock.systemDefaultZone() }
