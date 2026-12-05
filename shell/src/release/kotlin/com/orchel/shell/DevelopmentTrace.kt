package com.orchel.shell

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.orchel.core.action.DeclaredAction
import com.orchel.core.diagnostics.DiagnosticsSink
import kotlinx.serialization.json.JsonObject

@Suppress("UNUSED_PARAMETER")
internal fun developmentSink(sink:DiagnosticsSink, declarations:()->Map<String,DeclaredAction>):DiagnosticsSink = sink
@Suppress("UNUSED_PARAMETER")
internal fun developmentEvents(sink:DiagnosticsSink):JsonObject? = null
@Composable @Suppress("UNUSED_PARAMETER")
internal fun developmentDraw(shell:FlowShell,surface:String):Modifier = Modifier
