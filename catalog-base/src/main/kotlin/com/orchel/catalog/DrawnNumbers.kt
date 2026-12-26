package com.orchel.catalog

/*
 * A number a component draws may come from data, so it may be any size. These take it as the
 * drawing can hold it, never past it: the nearest value that fits.
 */

/** This number without its fraction; past what an `Int` holds, the nearest one it does (`Long.toInt()` would wrap round). */
internal fun Number.whole(): Int = toDouble().toInt()

/** This number as a `Float` a drawing can still subtract and divide: never infinite, and no two so far apart that their difference is. */
internal fun Number.drawn(): Float = toDouble().coerceIn(-MOST_DRAWN, MOST_DRAWN).toFloat()

/** A share of a range too narrow for its own numbers (0 over 0) is none of it: a drawing cannot round what is not a number. */
internal fun Float.orZero(): Float = if (isNaN()) 0f else this

private const val MOST_DRAWN = 1e30
