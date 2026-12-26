package com.orchel.core.flow

import com.orchel.core.protocol.BundleDocument
import com.orchel.core.protocol.FlowDocument
import com.orchel.core.protocol.RuleWhen
import com.orchel.core.protocol.SurfaceAvailability
import com.orchel.core.protocol.SurfaceRules

/**
 * What a rule of the signed release is judged by, all of it on the phone (device-composes): the
 * [flags] of the kept channel, the device's [locale] (one BCP 47 tag, read here and sent nowhere) and
 * the [catalogId] the build compiles.
 */
data class RuleFacts(val flags: Map<String, Boolean> = emptyMap(), val locale: String? = null, val catalogId: String? = null)

/**
 * Which layout a screen takes and whether it is on (screen-selectors, screen-availability; FR-F-01,
 * FR-F-03, FR-T-04): a pure function of the rules a release was signed with ([BundleDocument.rules])
 * and of [RuleFacts], with no model and no server on its path. The Python half is
 * `orchel_contracts.selection`; `ReleaseChannelConformanceTest` runs both over the same cases.
 */
object ScreenRules {
    /** A screen not yet released: off until its condition holds. */
    const val ON_WHEN = "onWhen"

    /** A live screen that can be stopped: on until its condition holds. */
    const val OFF_WHEN = "offWhen"

    /** The values a route's `availability` may hold in the signed flow. */
    val FORMS: Set<String> = setOf(ON_WHEN, OFF_WHEN)

    /**
     * Whether [condition] holds: a flag that is on, a locale that is the device's or the language of it,
     * or a compiled catalog whose version is in range. A condition of a kind this build does not know
     * holds for nobody.
     */
    fun holds(condition: RuleWhen, facts: RuleFacts): Boolean = when {
        condition.flag != null -> facts.flags[condition.flag] == true
        condition.locale != null -> speaks(condition.locale, facts.locale)
        condition.catalog != null -> inRange(condition.catalog, facts.catalogId)
        else -> false
    }

    /** The template [surface] takes: its first alternate that holds, else its default; null when the release carries no rules for it. */
    fun template(rules: Map<String, SurfaceRules>, surface: String, facts: RuleFacts): String? {
        val ruled = rules[surface] ?: return null
        return ruled.alternates.firstOrNull { holds(it.condition, facts) }?.template ?: ruled.default
    }

    /** Whether a screen under [rule] is off now. */
    fun off(rule: SurfaceAvailability, facts: RuleFacts): Boolean {
        rule.onWhen?.let { return !holds(it, facts) }
        return rule.offWhen?.let { holds(it, facts) } ?: false
    }

    /**
     * Every route that is off now, with the form of its rule ([ON_WHEN] or [OFF_WHEN]). With no channel
     * ever heard ([facts] null) nothing is judged: a screen not yet released stays closed and a live one
     * stays open.
     */
    fun offRoutes(rules: Map<String, SurfaceRules>, facts: RuleFacts?): Map<String, String> = buildMap {
        for (ruled in rules.values) {
            val rule = ruled.availability ?: continue
            val form = if (rule.onWhen != null) ON_WHEN else OFF_WHEN
            if (if (facts == null) form == ON_WHEN else off(rule, facts)) rule.routes.forEach { put(it, form) }
        }
    }

    /** Every route a flag can stop (its rule's `offWhen` names one): what a phone that cannot hear its channel cannot judge. */
    fun stoppable(rules: Map<String, SurfaceRules>): Set<String> =
        rules.values.mapNotNull { it.availability }.filter { it.offWhen?.flag != null }.flatMap { it.routes }.toSet()

    /**
     * The surface whose [rules] contradict the [flow] they were signed with, or null when they agree
     * (`selection.rules_problem`): a surface no route or empty pane composes, a default that is not the
     * route's first template, an alternate its route does not list, or an availability rule that is not on
     * exactly the routes that carry its form.
     */
    fun problem(rules: Map<String, SurfaceRules>, flow: FlowDocument?): String? {
        val templates = LinkedHashMap<String, List<String>>()
        val composing = HashMap<String, MutableList<String>>()
        val forms = LinkedHashMap<String, MutableSet<String?>>()
        val routes = flow?.routes.orEmpty()
        for ((name, route) in routes) {
            if (route.surface !in templates) templates[route.surface] = route.templates
            composing.getOrPut(route.surface, ::mutableListOf) += name
            forms.getOrPut(route.surface, ::mutableSetOf) += route.availability
        }
        for (route in routes.values) {
            val empty = route.emptyPane ?: continue
            if (empty.surface !in templates) templates[empty.surface] = empty.templates
        }
        for ((surface, ruled) in rules) {
            val listed = templates[surface]?.takeIf { it.isNotEmpty() } ?: return surface
            if (ruled.default != listed.first()) return surface
            if (ruled.alternates.any { it.template !in listed }) return surface
            val availability = ruled.availability ?: continue
            val form = if (availability.onWhen != null) ON_WHEN else OFF_WHEN
            if (availability.routes != composing[surface].orEmpty().sorted()) return surface
            if (forms[surface] != setOf<String?>(form)) return surface
        }
        return forms.entries.firstOrNull { (surface, held) -> held != setOf<String?>(null) && rules[surface]?.availability == null }?.key
    }

    private fun speaks(wanted: String, locale: String?): Boolean {
        if (locale.isNullOrEmpty()) return false
        return locale.equals(wanted, ignoreCase = true) || locale.startsWith("$wanted-", ignoreCase = true)
    }

    private val RANGE = Regex("^(=|>=|<=|>|<)?(0|[1-9][0-9]{0,8})$")
    private val CATALOG_VERSION = Regex("@(0|[1-9][0-9]*)$")

    private fun inRange(range: String, catalogId: String?): Boolean {
        val version = catalogId?.let { CATALOG_VERSION.find(it) }?.groupValues?.get(1)?.toLongOrNull() ?: return false
        val (operator, bound) = (RANGE.matchEntire(range) ?: return false).destructured
        val limit = bound.toLong()
        return when (operator) {
            ">=" -> version >= limit
            "<=" -> version <= limit
            ">" -> version > limit
            "<" -> version < limit
            else -> version == limit
        }
    }
}
