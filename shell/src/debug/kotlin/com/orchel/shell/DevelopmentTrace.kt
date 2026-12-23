package com.orchel.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import com.orchel.core.action.DeclaredAction
import com.orchel.core.bundle.BundleFinding
import com.orchel.core.bundle.BundleRefusal
import com.orchel.core.channel.ChannelFinding
import com.orchel.core.diagnostics.*
import com.orchel.core.profile.Finding
import com.orchel.core.transport.FailureCode
import java.util.UUID
import kotlinx.serialization.json.*

/** Only a fixed code, a declared action name and a local load ordinal enter this ring. */
internal class DevelopmentTrace(
    private val delegate: DiagnosticsSink,
    private val declarations: () -> Map<String, DeclaredAction>,
) : DevelopmentCheckpoints {
    private val epoch = UUID.randomUUID().toString().replace("-", "")
    private val events = ArrayDeque<JsonObject>()
    private var lastBundle: JsonObject? = null
    private var lastRejection: JsonObject? = null
    private val loads = linkedMapOf<String, Int>()
    private var seq = 0
    private var loadCounter = 0
    private val approved = Finding.entries.map { it.name }.toSet() + BundleFinding.entries.map { it.name } +
        FailureCode.entries.map { it.name } + ApprovedCodes.renderer + ChannelFinding.entries.map { it.name } +
        setOf("ARGUMENT_REQUIRED", "STATE_UNDECLARED", "UNRECOGNIZED", "VALUE_SHAPE", "TICKET_EXPIRED", "STATE_CHANGED")

    override fun emit(event: AppEvent, code: String?, loadId: String?) {
        delegate.emit(event, code, loadId)
        note(event.name, code, loadId, null)
    }
    /** catalog-reach: a refused bundle's rule and pointer join its record, so the trace says which rule broke where. */
    override fun emitRefusal(event: AppEvent, code: String, detail: BundleRefusal?) {
        delegate.emitRefusal(event, code, detail)
        note(event.name, code, null, null, detail)
    }
    override fun checkpoint(stage: DevelopmentStage, code: String?, loadId: String?, action: String?) =
        note(stage.name, code, loadId, action)

    @Synchronized private fun note(name: String, code: String?, loadId: String?, action: String?, detail: BundleRefusal? = null) {
        val declared = declarations()
        val safeCode = code?.let { candidate ->
            if (candidate in approved || declared.values.any { candidate in it.refused }) candidate else ApprovedCodes.UNRECOGNIZED
        }
        val ordinal = loadId?.let { loads.getOrPut(it) { ++loadCounter } }
        if (loads.size > 64) loads.remove(loads.keys.first())
        val record = buildJsonObject {
            put("seq", ++seq); put("atMs", System.currentTimeMillis()); put("event", name)
            safeCode?.let { put("code",it) }; ordinal?.let { put("load",it) }
            action?.takeIf { it in declared }?.let { put("action",it) }
            detail?.let {
                put("rule", it.rule.name); put("path", it.path)
                it.limit?.let { limit -> put("limit", limit.wire) }; it.most?.let { most -> put("most", most) }; it.has?.let { has -> put("has", has) }
            }
        }
        events.addLast(record)
        if (name.startsWith("BUNDLE_")) lastBundle = record
        if (name == "ACTION_REJECTED") lastRejection = record
        if (events.size > 64) events.removeFirst()
    }
    @Synchronized fun snapshot() = buildJsonObject { put("epoch",epoch);put("events",JsonArray(events.toList())); lastBundle?.let {put("lastBundle",it)}; lastRejection?.let {put("lastRejection",it)} }
}

internal fun developmentSink(sink:DiagnosticsSink, declarations:()->Map<String,DeclaredAction>):DiagnosticsSink = DevelopmentTrace(sink,declarations)
internal fun developmentEvents(sink:DiagnosticsSink):JsonObject? = (sink as? DevelopmentTrace)?.snapshot()

@Composable internal fun developmentDraw(shell: FlowShell, surface: String): Modifier {
    val seen = remember(shell, surface) { arrayOfNulls<String>(1) }
    return Modifier.drawWithContent {
        drawContent()
        val load = shell.developmentLoad(surface)
        if (load != null && seen[0] != load) {
            seen[0] = load
            (shell.diagnostics as? DevelopmentCheckpoints)?.checkpoint(DevelopmentStage.RENDER_DRAWN, loadId = load)
        }
    }
}
