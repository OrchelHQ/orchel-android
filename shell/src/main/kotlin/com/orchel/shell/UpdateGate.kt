package com.orchel.shell

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.play.core.appupdate.AppUpdateInfo
import com.google.android.play.core.appupdate.AppUpdateManagerFactory
import com.google.android.play.core.appupdate.AppUpdateOptions
import com.google.android.play.core.install.model.AppUpdateType
import com.google.android.play.core.install.model.UpdateAvailability
import com.orchel.catalog.LocalOrchelColors
import com.orchel.catalog.LocalOrchelTokens
import com.orchel.catalog.recipe
import com.orchel.core.update.MinimumAppVersion
import com.orchel.core.update.UpdateDecision

/** The platform name the Registry keys an environment's minimum app version by. */
internal const val UPDATE_PLATFORM = "android"

object UpdateGateTags {
    /** The screen over the app while the installed version is below the environment's minimum. */
    const val SCREEN = "orchel.shell.updateRequired"
    const val UPDATE = "orchel.shell.update"
}

/**
 * The minimum app version (store-release): when the installed version code is below the one the
 * environment's serving document names ([FlowShell.minimumAppVersion]), Play's immediate in-app update
 * starts if Play offers one, and the app is covered either way by a screen that only updates it: a
 * cancelled update comes back to it, and its button starts the update again or opens the app's own
 * store page. With no minimum, or at or above it, nothing is drawn. It names no app: the words are the
 * host's [ShellCopy], the store page the installed package's.
 */
@Composable
internal fun UpdateGate(shell: FlowShell, copy: ShellCopy, modifier: Modifier = Modifier) {
    val minimum by shell.minimumAppVersion.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val installed = remember(context) { installedVersionCode(context) }
    if (minimum == null || installed == null || installed >= minimum!!) return

    val manager = remember(context) { AppUpdateManagerFactory.create(context) }
    var offered by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var started by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        // Play restarts the app once it is updated; anything else (cancelled, failed) leaves the gate up.
    }
    // Asked again each time the app comes back: an update Play has in progress is resumed (Play's guidance).
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        manager.appUpdateInfo
            .addOnSuccessListener { info -> offered = info.takeIf(::immediate); if (info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS) started = false }
            .addOnFailureListener { offered = null }
    }
    val decision = MinimumAppVersion.decide(installed, minimum, offered != null)
    val start = {
        val info = offered
        if (info != null) {
            started = manager.startUpdateFlowForResult(info, launcher, AppUpdateOptions.defaultOptions(AppUpdateType.IMMEDIATE))
        } else {
            openStorePage(context)
        }
    }
    LaunchedEffect(decision, offered) {
        if (decision == UpdateDecision.UpdateNow && !started) start()
    }
    // Back leaves the app rather than reaching the screens under the gate.
    BackHandler { (context as? Activity)?.finish() }
    UpdateRequiredScreen(copy, onUpdate = { start() }, modifier)
}

/** Play offers an update the app may start at once: available and allowed as immediate, or one already under way. */
private fun immediate(info: AppUpdateInfo): Boolean =
    (info.updateAvailability() == UpdateAvailability.UPDATE_AVAILABLE && info.isUpdateTypeAllowed(AppUpdateType.IMMEDIATE)) ||
        info.updateAvailability() == UpdateAvailability.DEVELOPER_TRIGGERED_UPDATE_IN_PROGRESS

@Composable
private fun UpdateRequiredScreen(copy: ShellCopy, onUpdate: () -> Unit, modifier: Modifier) {
    val tokens = LocalOrchelTokens.current
    val colors = LocalOrchelColors.current
    val button = recipe("Button")
    Surface(modifier.fillMaxSize().testTag(UpdateGateTags.SCREEN), color = colors.surface.base, contentColor = colors.text.strong) {
        Column(
            Modifier.fillMaxSize().padding(horizontal = tokens.layout.gutter),
            verticalArrangement = Arrangement.spacedBy(tokens.space.space200, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(copy.updateRequired, style = tokens.wire.h3, modifier = Modifier.semantics { heading() })
            Text(copy.updateRequiredWhy, style = tokens.wire.body, color = colors.text.sub)
            Button(
                onClick = onUpdate,
                modifier = Modifier.fillMaxWidth().heightIn(min = tokens.size.target).testTag(UpdateGateTags.UPDATE),
                shape = button.part("container").shape,
                colors = ButtonDefaults.buttonColors(containerColor = button.part("container").background, contentColor = button.part("label").content),
            ) { Text(copy.update) }
        }
    }
}

/** The installed version code, or null when the package manager can't say (never blocks then). */
private fun installedVersionCode(context: Context): Long? = try {
    val info = context.packageManager.getPackageInfo(context.packageName, 0)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) info.longVersionCode else @Suppress("DEPRECATION") info.versionCode.toLong()
} catch (_: Exception) {
    null
}

/** The installed package's own store page: Play's app, else its web page. */
internal fun openStorePage(context: Context) {
    val id = context.packageName
    val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    try {
        context.startActivity(market)
    } catch (_: ActivityNotFoundException) {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$id")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
