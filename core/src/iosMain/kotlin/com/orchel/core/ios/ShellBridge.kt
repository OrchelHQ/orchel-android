@file:OptIn(ExperimentalForeignApi::class, ExperimentalCoroutinesApi::class)

package com.orchel.core.ios

import com.orchel.core.account.AccountKeeping
import com.orchel.core.account.AccountOrigin
import com.orchel.core.account.AccountSession
import com.orchel.core.account.HttpAccountClient
import com.orchel.core.account.KeptAccount
import com.orchel.core.account.PeopleSource
import com.orchel.core.account.ProviderAnswer
import com.orchel.core.account.ProviderSignIn
import com.orchel.core.account.SilentGuests
import com.orchel.core.action.ActionNotice
import com.orchel.core.action.ActionView
import com.orchel.core.action.Approval
import com.orchel.core.action.SheetWords
import com.orchel.core.bundle.BundleManager
import com.orchel.core.bundle.BundleBaseline
import com.orchel.core.bundle.BundleStore
import com.orchel.core.platform.OrchelStorage
import com.orchel.core.bundle.BundleTrust
import com.orchel.core.bundle.ReleaseFit
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.development.DevelopmentOnly
import com.orchel.core.development.DevelopmentPeople
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.files.AppFiles
import com.orchel.core.files.FileNames
import com.orchel.core.files.JpegLocation
import com.orchel.core.files.PickedFile
import com.orchel.core.files.PickedFiles
import com.orchel.core.files.StoredFile
import com.orchel.core.files.StoredFiles
import com.orchel.core.files.picksInUse
import com.orchel.core.icons.ReleaseIcons
import com.orchel.core.pack.ResolvedPack
import com.orchel.core.platform.PlatformFile
import com.orchel.core.plugin.PluginName
import com.orchel.core.shell.AccountView
import com.orchel.core.shell.FlowController
import com.orchel.core.shell.InvocationWait
import com.orchel.core.shell.PaneLayout
import com.orchel.core.shell.RootScroll
import com.orchel.core.shell.RouteStatus
import com.orchel.core.shell.SavedStateStore
import com.orchel.core.shell.Selection
import com.orchel.core.shell.SendingWords
import com.orchel.core.shell.ShellStatus
import com.orchel.core.shell.ShellUiState
import com.orchel.core.shell.StackEntry
import com.orchel.core.shell.SurfaceSink
import com.orchel.core.state.SizeClass
import com.orchel.core.state.WindowClasses
import com.orchel.core.state.WindowSize
import com.orchel.core.transport.FailureCode
import com.orchel.core.transport.HttpCall
import com.orchel.core.transport.HttpExchange
import com.orchel.core.transport.HttpAppTransport
import com.orchel.core.transport.HttpOutcome
import com.orchel.core.transport.EgressLedger
import com.orchel.core.transport.RecordedExchange
import kotlin.concurrent.AtomicInt
import kotlin.coroutines.resume
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.nanoseconds
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import platform.Foundation.NSData
import platform.Foundation.create
import platform.posix.CLOCK_MONOTONIC
import platform.posix.clock_gettime_nsec_np
import platform.posix.memcpy

/*
 * The Swift face of the core's flow shell (ios-shell): a Swift `FlowShell` builds a [ShellBridge] and
 * drives the same [FlowController] Android's view model does. As in [SwiftBridge], Swift cannot build
 * a `JsonElement`, so JSON crosses as text, and Kotlin's sealed types reach Swift flattened into plain
 * snapshots with string codes. Every call is made on the main thread.
 */

/** The renderer, as Swift implements it: what [FlowController] presents, hydrates and clears. */
interface ShellSink {
    /** Creates the surfaces the A2UI messages open; [messages] is a JSON array of message objects. */
    fun present(messages: String)

    /** Replaces [surfaceId]'s definition in place; [messages] is a JSON array. */
    fun replace(surfaceId: String, messages: String)

    fun clear(surfaceId: String)

    /** Writes [value] (JSON text) at [path] of [surfaceId]'s data model. */
    fun hydrate(surfaceId: String, path: String, value: String)

    /** [surfaceId] is drawn in a pane of width class [pane] (`compact`, `medium`, `expanded`), or full width when null. */
    fun pane(surfaceId: String, pane: String?)

    /** The list [surfaceId] marks the item at [position] for [route]'s detail; a null [route] marks none. */
    fun select(surfaceId: String, route: String?, position: Int)

    /** The window's size classes (`compact`, `medium`, `expanded`). */
    fun window(width: String, height: String)

    /**
     * The pack [packId] is in effect from the next frame: [packJson] is it as resolved-pack JSON
     * (`orchel.pack/2`), for `OrchelTokens(resolvedPack:)`. The fallback pack, or the active bundle's
     * pack for this platform; never a pack that does not serve iOS.
     */
    fun activate(packId: String, packJson: String)

    /**
     * [icons] (the active release's icons, sdk-icons-from-data) draw from the next surface presented,
     * and the shell's chrome draws with them; null with no release, and then no icon draws. Unlike
     * [SurfaceSink.icons], required: Swift sees no Kotlin default method.
     */
    fun icons(icons: ReleaseIcons?)
}

/**
 * The HTTP stack, as Swift implements it over `URLSession`: never follows a redirect, reads at most
 * [readLimit] bytes of a body, and answers [done] exactly once, on any thread. The returned handle
 * cancels the call; the core cancels it when it no longer wants the answer.
 *
 * Files (app-files): with [idleMs] above 0 a call with nothing sent or received for that long fails as
 * `DEADLINE` (`URLRequest.timeoutInterval`). With [saveTo], a path, a 200's body is written there as it
 * arrives, created or replaced, never whole in memory, to no more than [saveLimit] bytes and one, and
 * [ShellHttpDone.answered] is given an empty body; any other status is answered in memory. A failed or
 * cancelled call leaves no file at [saveTo].
 */
interface ShellHttp {
    fun send(
        method: String, url: String, headers: Map<String, String>, body: NSData?, deadlineMs: Long, readLimit: Int,
        idleMs: Long, saveTo: String?, saveLimit: Long, done: ShellHttpDone,
    ): ShellCancellable
}

/** The answer of one [ShellHttp] call. */
interface ShellHttpDone {
    /** The server answered; header names in any case. */
    fun answered(status: Int, headers: Map<String, String>, body: NSData)

    /** Nothing answered: `NETWORK`, `DEADLINE` or `EGRESS_BLOCKED`. */
    fun failed(code: String)

    /** [bytes] of the request's body have gone so far; optional, any number of times before the answer. */
    fun sent(bytes: Long)
}

interface ShellCancellable {
    fun cancel()
}

/** The saved state, as Swift keeps it (a file in Application Support, excluded from backup): strings by key. */
interface ShellSavedState {
    fun read(key: String): String?

    /** Keeps [value] at [key]; null removes it. */
    fun write(key: String, value: String?)
}

/**
 * One device capability Swift installed (device-capabilities), as the core's
 * [com.orchel.core.plugin.DevicePlugin] in JSON text: [name] is the plugin's wire name, a [PluginName]
 * (`files`, `photos`, `share` and so on). [run] is given the request as
 * `{"event":"device.location","context":{...}}` (or `"confirmation.authenticate"` with
 * `{"reason":...}`; a `device.open` has beside its context the file to show,
 * `"file":{"path":...,"name":...,"contentType":...}`, the phone's private copy, to be read at once) and calls [done] once, on any thread, with `{"status":"ok","values":{...}}`: status
 * `ok`, `denied`, `cancelled`, `unavailable` or `failed`, values scalars by child name. Anything else is
 * read as `failed`.
 */
interface ShellPlugin {
    val name: String
    fun run(requestJson: String, done: (String) -> Unit)
}

/**
 * The files the person picked, as Swift keeps them (app-files; the core's
 * [com.orchel.core.plugin.DeviceFiles]): each call may come on any thread but the main one, except
 * [clear], which comes on the main thread at sign-out.
 */
interface ShellPickedFiles {
    /** Where the file [id] is, or null when it is not kept any more. */
    fun path(id: String): String?

    /** The name a document was picked by; null for a photo. */
    fun name(id: String): String?

    /** Removes every file: whoever picked them is gone. */
    fun clear()
}

private class SwiftPickedFiles(private val swift: ShellPickedFiles?) : PickedFiles {
    override fun find(id: String): PickedFile? = swift?.path(id)?.let { PickedFile(PlatformFile(it), PickedFiles.nameOf(it, swift.name(id))) }
    override fun signedOut() = swift?.clear() ?: Unit
}

/**
 * What Swift asks about files without a shell (app-files). [directory] is the one [ShellBridge] was
 * given, null for the SDK's own.
 */
object ShellFiles {
    /** The ids an unfinished upload still reads: Swift's store of picked files never removes one of them to make room. Reads a file. */
    fun inUse(directory: String?): Set<String> = AppFiles.uploadStore(folder(directory)).picksInUse()

    /**
     * Takes the place a photo was taken out of the JPEG at [path], in the file itself and without making
     * the picture again; a file that is no JPEG is left as it is. False when it could not be read through
     * or written: it is then not to be kept. Reads and writes a file.
     */
    fun removeLocation(path: String): Boolean = JpegLocation.remove(PlatformFile(path))

    /** [name] as it may be shown and sent: no folder, no control character, at most 200 characters; null when nothing is left. */
    fun cleanName(name: String): String? = FileNames.clean(name)

    /** The type of a file named [name], by its extension, or null for one no file field takes. */
    fun typeOf(name: String): String? = FileNames.typeOf(name)

    /**
     * The file an `orchel-stored-file://` [value] names, the same whichever load gave the value: a picture
     * drawn from it is known by this, so a new load of the same record draws nothing again. Null for
     * anything else.
     */
    fun storedId(value: String): String? = StoredFiles.idOf(value)

    internal fun folder(directory: String?): PlatformFile = directory?.let(::PlatformFile) ?: OrchelStorage.directory("orchel-app-files")
}

/**
 * What a record's file came to. [status] is `READY`, with where the phone's private copy is ([path], to
 * be read now and asked for again another time), its [name], [contentType] and [bytes]; `GONE`, nothing by
 * that value for this person; `UNAVAILABLE`, not now, for a transport's [code], and another ask may have
 * it; or `NOT_A_FILE`.
 */
class ShellStoredFile(val status: String, val path: String?, val name: String?, val contentType: String?, val bytes: Long, val code: String?)

/** How far the files of a pressed action have got, in bytes over all of them; [total] is 0 until they were found. [id] is its [InvocationWait.id]. */
class ShellSending(val id: Long, val action: String, val sent: Long, val total: Long)

/**
 * What the shell draws while files are sent, over every press on its way: [fraction] from 0 to 1, and
 * [amount], "3.2 of 12 MB" in the phone's number format, empty until the files were found.
 * [sentAmount] ("3.2") and [totalAmount] ("12 MB") are its two halves, for a host with words of its own.
 */
class ShellSendingBar(val fraction: Double, val amount: String, val sentAmount: String, val totalAmount: String)

/**
 * What the device keeps of a signed-in account, as Swift keeps it in the Keychain
 * (`kSecAttrAccessibleAfterFirstUnlockThisDeviceOnly`): one opaque text, written whole and read whole.
 */
interface ShellAccountKeeping {
    fun read(): String?

    /** False when the Keychain refused it; nothing is then kept. */
    fun write(account: String): Boolean

    fun clear()
}

/** Swift's Keychain item as the core's [AccountKeeping]: what it holds is [KeptAccount]'s own encoding, and anything else reads as nobody. */
class SwiftAccountKeeping(private val swift: ShellAccountKeeping) : AccountKeeping {
    override fun read(): KeptAccount? = swift.read()?.let { KeptAccount.decode(it.encodeToByteArray()) }
    override fun write(account: KeptAccount): Boolean = swift.write(account.encode().decodeToString())
    override fun clear() = swift.clear()
}

/**
 * Where the app's people come from (device-composes; the core's [PeopleSource]): the app's own accounts
 * ([ShellAccounts]), or a test person of a development runtime ([ShellDevelopmentPeople]).
 */
sealed class ShellPeople

/**
 * An app with accounts (backend-sign-in): where they are, `https` or, in a debug build ([local]),
 * `http` at a loopback name, and the Keychain item that keeps the device's token. With [silentGuests]
 * the first screen that has data makes one guest, and a restart finds the same one, unless the app's
 * release has a sign-in screen (its flow's `signedOut`), which then opens instead: so a host may give
 * it for any app with accounts. [apple] is Apple's sheet, null for an app that does not offer it: asking for
 * it then answers `PROVIDER_UNAVAILABLE`, as Google always does on iOS.
 */
class ShellAccounts(
    val origin: String,
    val local: Boolean,
    val keeping: ShellAccountKeeping,
    val silentGuests: Boolean,
    val apple: ShellProviderSignIn?,
) : ShellPeople()

/** A provider's sheet, as Swift shows it: called on the main thread with the sign-in service's [signIn] nonce, and answers `done` once, on any thread. */
interface ShellProviderSignIn {
    fun signIn(nonce: String, done: ShellProviderDone)
}

/** How a provider's sheet ended. What [token] is given is a credential: it is never kept, logged or shown. */
interface ShellProviderDone {
    /** The person signed in: the provider's token and its one-use authorization code. */
    fun token(idToken: String, authorizationCode: String)

    /** The person closed the sheet. */
    fun cancelled()

    /** The sheet could not be shown, or it failed. */
    fun unavailable()
}

/** Swift's sheet as the core's [ProviderSignIn]. A second answer, or one after the shell went, changes nothing. */
private class SwiftProviderSignIn(private val swift: ShellProviderSignIn) : ProviderSignIn {
    override suspend fun signIn(nonce: String): ProviderAnswer = suspendCancellableCoroutine { waiting ->
        swift.signIn(
            nonce,
            object : ShellProviderDone {
                private val answered = AtomicInt(0)
                private fun answer(answer: ProviderAnswer) {
                    if (answered.compareAndSet(0, 1) && waiting.isActive) waiting.resume(answer)
                }

                override fun token(idToken: String, authorizationCode: String) = answer(ProviderAnswer.Token(idToken, authorizationCode))
                override fun cancelled() = answer(ProviderAnswer.Cancelled)
                override fun unavailable() = answer(ProviderAnswer.Unavailable)
            },
        )
    }
}

/**
 * **Development only; never in an app that ships.** A named test person of a runtime started for
 * development on this computer ([DevelopmentPeople]): [origin] is the app's backend at a loopback name,
 * and any other is refused with an exception. Keep it inside `#if DEBUG`. [signIn] says who is signed
 * in, before the shell starts or at any time after.
 */
@OptIn(DevelopmentOnly::class)
class ShellDevelopmentPeople(origin: String, http: ShellHttp) : ShellPeople() {
    /** What it asked for, by destination and path. */
    val egress = EgressLedger()
    internal val source = DevelopmentPeople(origin, RecordedExchange(Exchange(http), egress))

    /** [subject], a test person of the runtime's own data, is signed in from now on. */
    fun signIn(subject: String) = source.signIn(subject)
}

/** Value-free events, as Swift counts them: an approved event code, and a code or load id when the event has one. */
interface ShellDiagnostics {
    fun emit(event: String, code: String?, loadId: String?)
}

/** A watch; [close] stops it. */
interface ShellSubscription {
    fun close()
}

/**
 * The clock and timer the shell reads its channel by, as Android's `FlowShell` takes `now` and `wait`:
 * by default the device's continuous time and the main dispatcher's delay. A test gives its own, so the
 * next reading comes when the test says.
 */
interface ShellClock {
    /** Milliseconds on a clock that keeps counting in deep sleep; only differences are read. */
    fun nowMillis(): Long

    /** Calls [fire] once [millis] have passed on this clock. A wait the shell no longer needs may still fire; it is ignored. */
    fun wait(millis: Long, fire: () -> Unit)
}

/** A project's signing pins (`signing/keys.json`) as [BundleTrust.fromPins] judges them. */
object ShellTrust {
    /** Why [pins] cannot be the shell's trust (not a pins document, no key, an id not its key's); null when they can. */
    fun check(pins: String): String? = try {
        BundleTrust.fromPins(pins)
        null
    } catch (refused: IllegalArgumentException) {
        refused.message ?: "not a pins document"
    }
}

/**
 * A picture the active release carries (release-pictures): its [type] (`image/png`, `image/jpeg` or
 * `image/webp`), its [scale] in pixels per point, and the whole picture's [sha256], which keys a cache
 * and asks for its bytes ([ShellBridge.pictureBytes]).
 */
class ShellPictureView(val type: String, val scale: Int, val sha256: String)

/**
 * The root's status and whom the shell is open for, flattened. [status] is `SESSION_REQUIRED`, `LOADING`,
 * `READY`, `FAILURE`, `UNSUPPORTED` or `UNAVAILABLE` (screen-availability: the root's route is off; the
 * shell draws its "not available right now" state and asks no load); [code] the failure's. An `UNAVAILABLE`
 * whose [code] is `update-required` (native-components, D5) is a root screen naming components this build
 * lacks: the shell draws "Update the app to use this" with the App Store link; the core has already
 * reported `SCREEN_UPDATE_REQUIRED`, so the shell does not again.
 *
 * With [rootVisible] the root's surface is in the renderer, whole or its layout alone: any [status] but
 * `UNAVAILABLE` is then said over it, never in its place (device-composes): a layout shows while its data
 * is `LOADING`, and after a `FAILURE`, with a message and retry.
 */
class ShellStateView(
    val status: String,
    val code: String?,
    /** Whom the shell is open for: an account's opaque id; null for nobody. */
    val subject: String?,
    val bundle: String?,
    val rootVisible: Boolean,
    val depth: Int,
)

/**
 * One stack entry, flattened. [status] is `ROOT` for the root (its status is the shell's), else `LOADING`,
 * `READY`, `FAILURE`, `UNSUPPORTED` or `UNAVAILABLE` (screen-availability: the entry's route is off; the
 * shell draws its "not available right now" state with back, and no load is asked). An `UNAVAILABLE` whose
 * [code] is `update-required` (native-components, D5) is a screen naming components this build lacks:
 * "Update the app to use this" with the App Store link and back, no load, already reported by the core.
 * With [visible] the entry's surface is in the renderer, whole or its layout alone, and [status] is said
 * over it, as the root's is.
 */
class ShellEntryView(
    val id: String,
    val route: String,
    val surfaceId: String,
    val status: String,
    val code: String?,
    val visible: Boolean,
    val reloading: Boolean,
    val stale: Boolean,
)

/** How the top of the stack is drawn: entry ids, the kind (`DETAIL`, `SUPPORTING`) and the pane width classes. */
class ShellPanesView(
    val mainId: String?,
    val besideId: String?,
    val kind: String?,
    val emptyPane: Boolean,
    val mainPane: String?,
    val besidePane: String?,
)

/** One line of the approval sheet: the label from the signed declaration, the value from the trust zone. */
class ShellSheetLine(val label: String, val value: String)

/**
 * What the actions show, flattened. [approval] is null, `PREPARING`, `SHEET`, `CONFIRMING`, or after a
 * confirm nothing answered `UNKNOWN_OUTCOME` (`CHECKING` while Check again asks); the sheet's
 * [title], [confirmText] and line labels come from the signed declaration, its values from the trust zone.
 * [noticeKind] is an [ActionNotice.Kind] name (`NOT_SENT` and `NOT_SENT_CONNECTION` with no
 * [noticeCopy] say [SendingWords]' lines of the same names); [noticeSeq] names it to [ShellBridge.acknowledge].
 */
class ShellActionsView(
    val idle: Boolean,
    val pending: Int,
    val approval: String?,
    val approvalAction: String?,
    val title: String?,
    val confirmText: String?,
    val lines: List<ShellSheetLine>,
    val changed: Boolean,
    val undoId: Long,
    val undoCopy: String?,
    val noticeKind: String?,
    val noticeSeq: Long,
    val noticeCopy: String?,
    /** The sheet asks the device's owner check before it confirms (device-capabilities). */
    val authenticate: Boolean = false,
    /** Where that check stands: null, `CHECKING`, `NOT_CONFIRMED` or `UNAVAILABLE` (Confirm off), a [com.orchel.core.action.SheetCheck] name. */
    val check: String? = null,
    /** The SDK's fixed words under the title for [check], or null. */
    val checkCopy: String? = null,
)

/** The account, flattened; [code] is an account code name. */
class ShellAccountView(
    val busy: Boolean,
    val code: String?,
    val signedIn: Boolean,
    val guest: Boolean,
    val waitSeconds: Int,
    val confirmingDelete: Boolean,
)

/**
 * One flow on iOS: the [FlowController] over the core's one way out ([HttpAppTransport]) through Swift's
 * [http], drawing into Swift's [sink]. Construct it, watch what the screen draws, then [start]; tell it
 * when the app comes to the front and leaves it ([onForeground], [onBackground]). An app that signs
 * people in gives [ShellPeople]: with [ShellAccounts] the core's account flow runs as on Android (sign-in
 * by emailed code, with Apple or as a guest, renewal, sign-out, deletion), its token kept in Swift's Keychain item.
 */
class ShellBridge internal constructor(
    /** The app's backend, `scheme://host[:port]`; null for an app without one, whose screens with data say so. */
    backend: String?,
    /** The Registry's origin, where the app's channel and releases come from; null runs the app on its baseline alone. */
    registry: String?,
    /** The environment whose channel the app follows: `development`, `staging` or `production`. */
    environment: String,
    /** The project's release profile, as the Registry names it; null takes the baseline's. */
    profile: String?,
    http: ShellHttp,
    sink: ShellSink,
    saved: ShellSavedState,
    /**
     * Where releases are kept: null for the SDK's own folder, `Application Support/Orchel/bundles/`,
     * excluded from backup ([OrchelStorage.bundles]); a test gives a temporary one. A host passes null.
     */
    bundleDirectory: String?,
    /**
     * The release the app carries, read in place: null for the app bundle's `orchel/baseline/`
     * (`index.json`, `index.sig`, `parts/<sha256>`), as the "Orchel seed and pins" build phase copies it;
     * a test gives its own folder. A host passes null.
     */
    baselineDirectory: String?,
    /** The pack drawn before a bundle with one is active. */
    fallbackPack: ResolvedPack,
    /** The device's locale as one BCP 47 tag, by which a release may choose a screen's layout; never sent. Null matches no rule on it. */
    locale: String?,
    diagnostics: ShellDiagnostics?,
    /** Told when an activated bundle changes the theme (FR-K-18): the new pack's id and resolved JSON, as [ShellSink.activate] gives them. */
    onThemeChanged: (String, String) -> Unit,
    /** Where the app's people come from; null for an app that signs nobody in. */
    people: ShellPeople?,
    /**
     * The project's signing pins, the text of its `signing/keys.json` ([BundleTrust.fromPins], checked
     * first with [ShellTrust.check]): channels and releases then verify under those keys only. Null trusts
     * the development key, which anyone can sign with: the Swift shell passes null in a debug build
     * only, and refuses to start a release build that has no pins or whose pins list that key.
     */
    signingPins: String?,
    /** The shell's clock and timer; null for the device's own. */
    clock: ShellClock?,
    /** The device capabilities Swift installed (device-capabilities); one per name, a second of a name is ignored. */
    plugins: List<ShellPlugin>,
    /** The files the person picked, which an action's file argument sends (app-files); null for an app that installed no plugin that picks one. */
    pickedFiles: ShellPickedFiles?,
    /**
     * Where uploads under way and the backend's files are kept: null for the SDK's own folder,
     * `Application Support/orchel-app-files/`, excluded from backup; a test gives its own. A host passes null.
     */
    filesDirectory: String?,
    /** Where the shell runs: the main thread, dispatching at once when already on it, as Android's `viewModelScope`. A test gives its own. */
    main: CoroutineDispatcher,
    /** Where the bundle is read and verified, off the main thread. A test gives its own. */
    bundleWork: CoroutineDispatcher,
) {
    constructor(
        backend: String?,
        registry: String?,
        environment: String,
        profile: String?,
        http: ShellHttp,
        sink: ShellSink,
        saved: ShellSavedState,
        bundleDirectory: String?,
        baselineDirectory: String?,
        fallbackPack: ResolvedPack,
        locale: String?,
        diagnostics: ShellDiagnostics?,
        onThemeChanged: (String, String) -> Unit,
        people: ShellPeople?,
        signingPins: String?,
        clock: ShellClock?,
        plugins: List<ShellPlugin>,
        pickedFiles: ShellPickedFiles?,
        filesDirectory: String?,
    ) : this(
        backend, registry, environment, profile, http, sink, saved, bundleDirectory, baselineDirectory, fallbackPack, locale, diagnostics,
        onThemeChanged, people, signingPins, clock, plugins, pickedFiles, filesDirectory, Dispatchers.Main.immediate, Dispatchers.Default,
    )

    /** [dispose] cancels it. */
    private val scope = CoroutineScope(SupervisorJob() + main)
    private val scroll = RootScroll.Memory()
    private val now: () -> Duration = clock?.let { given -> { given.nowMillis().milliseconds } } ?: ::continuousTime
    private val wait: suspend (Duration) -> Unit = clock?.let { given ->
        { time: Duration ->
            suspendCancellableCoroutine<Unit> { waiting ->
                given.wait(time.inWholeMilliseconds) { if (waiting.isActive) waiting.resume(Unit) }
            }
        }
    } ?: { time: Duration -> delay(time) }
    private val events = diagnostics?.let { DiagnosticsAdapter(it) } ?: com.orchel.core.diagnostics.NoopDiagnostics

    /**
     * Attempt-level record of everything this shell tried to reach (started, answered, failed or
     * blocked), destinations and paths only, as the JVM's ledger: what the privacy canaries read.
     */
    val egress = EgressLedger()
    private val exchange = RecordedExchange(Exchange(http), egress)
    @OptIn(DevelopmentOnly::class)
    private val source: PeopleSource? = when (people) {
        null -> null
        is ShellDevelopmentPeople -> people.source
        is ShellAccounts -> AccountSession(
            HttpAccountClient(AccountOrigin.of(people.origin, people.local), exchange, events, egress = egress),
            SwiftAccountKeeping(people.keeping),
            now = now,
            scope = scope,
            io = bundleWork,
        ).let { if (people.silentGuests) SilentGuests(it, scope) { bundles.hasSignInScreen() } else it }
    }
    private val transport = HttpAppTransport(backend, registry, environment, exchange, events, source, checkIns = scope, egress = egress)
    private val bundles = BundleManager(
        transport, BundleStore(bundleDirectory?.let(::PlatformFile) ?: OrchelStorage.bundles()), events,
        dispatcher = bundleWork,
        // No pins is a debug build's alone: Swift's `FlowShell` refuses a release build before it gets here.
        trust = signingPins?.let(BundleTrust::fromPins) ?: BundleTrust.development(),
        baseline = BundleBaseline.folder(PlatformFile(baselineDirectory ?: OrchelStorage.baseline())),
        profile = profile,
        locale = { locale },
    )

    /**
     * The picture `orchel-asset://[name]` the active release carries (release-pictures), from its index
     * alone, or null when it carries none by that name (the component then draws its placeholder).
     */
    fun picture(name: String): ShellPictureView? =
        bundles.activePicture(name)?.let { ShellPictureView(type = it.type, scale = it.scale, sha256 = it.sha256) }

    /**
     * The bytes of the active release's picture [name] whose whole hash is [sha256] ([picture]): read
     * from the store or the baseline, its chunks joined and checked against the whole's hash and its
     * type; null when the active release no longer carries that picture or it fails. It reads files:
     * call it off the main thread.
     */
    fun pictureBytes(name: String, sha256: String): NSData? = bundles.pictureBytes(name, sha256)?.data()

    val controller: FlowController = FlowController(
        transport, bundles, events,
        sink = SinkAdapter(sink),
        scope = scope,
        saved = SavedAdapter(saved),
        wait = wait,
        now = now,
        fallbackPack = fallbackPack,
        onThemeChanged = { pack -> onThemeChanged(pack.id, PackText.of(pack)) },
        people = source,
        apple = (people as? ShellAccounts)?.apple?.let(::SwiftProviderSignIn),
        plugins = SwiftPlugins.of(plugins),
        rootScroll = scroll,
        files = AppFiles(transport, SwiftPickedFiles(pickedFiles), ShellFiles.folder(filesDirectory), scope),
    )

    /**
     * The lowest `CFBundleVersion` the environment still serves, or null when it asks for none
     * (store-release; native-components, D5): what the last good channel says, also with no network.
     * Swift compares it with the installed build number and shows "Update this app" with the App Store link.
     */
    fun watchMinimumAppVersion(callback: (Long?) -> Unit): ShellSubscription = watch(controller.minimumAppVersion, callback)

    /** Starts the shell: verifies the stored bundle and restores what was saved. Call once, after the first watches. */
    fun start() = controller.start()

    /** The app is in front of the person again (the scene became active): after 4 minutes or more away, its channel is read and its backend woken. */
    fun onForeground() = controller.onForeground()

    /** The person left the app (the scene went to the background). */
    fun onBackground() = controller.onBackground()

    /** Ends the shell: all of its work stops, and nothing is called on Swift's side again. */
    fun dispose() = scope.cancel()

    // -- watches: each calls back at once with the current value, then on every change ------------

    fun watchState(callback: (ShellStateView) -> Unit): ShellSubscription = watch(controller.state) { callback(it.flat()) }

    fun watchEntries(callback: (List<ShellEntryView>) -> Unit): ShellSubscription =
        watch(controller.entries.flatMapLatest(::entryViews), callback)

    fun watchPanes(callback: (ShellPanesView) -> Unit): ShellSubscription = watch(controller.panes) { callback(it.flat()) }

    fun watchActions(callback: (ShellActionsView) -> Unit): ShellSubscription = watch(controller.actionView) { callback(it.flat()) }

    /** The pressed actions whose files are on their way, oldest first; the wait each was raised with says its button is busy. */
    fun watchSending(callback: (List<ShellSending>) -> Unit): ShellSubscription =
        watch(controller.sending) { all -> callback(all.map { ShellSending(it.id, it.action, it.sent, it.total) }) }

    /**
     * What to draw while files are sent, null for nothing: the core decides when it appears (after a
     * second) and goes (after half a second at least). The words beside it are [SendingWords].
     */
    fun watchSendingBar(callback: (ShellSendingBar?) -> Unit): ShellSubscription = watch(controller.sendingBar) { bar ->
        callback(bar?.let {
            val sent = if (it.total > 0) it.sentAmount else ""
            val total = if (it.total > 0) it.totalAmount else ""
            ShellSendingBar(it.fraction.toDouble(), if (it.total > 0) SendingWords.amount(sent, total) else "", sent, total)
        })
    }

    fun watchAccount(callback: (ShellAccountView) -> Unit): ShellSubscription = watch(controller.account) { callback(it.flat()) }

    /**
     * The routes whose controls are not drawn (screen-availability), sorted: every route of the active
     * flow that is off and not yet released. The Swift renderer leaves out a `Button`, `SplitButton` or
     * `Chip`, and an item of a `NavigationBar`, `NavigationDrawer`, `Menu` or `ActionSheet`, whose action
     * is `flow.navigate` to one of them, draws any other component without that action, and does not
     * draw a bar or drawer left under its minimum of items.
     */
    fun watchHiddenRoutes(callback: (List<String>) -> Unit): ShellSubscription = watch(controller.hiddenRoutes) { callback(it.sorted()) }

    /** The pack in effect, as its id and resolved JSON ([ShellSink.activate]). */
    fun watchPack(callback: (String, String) -> Unit): ShellSubscription = watch(controller.activePack) { callback(it.id, PackText.of(it)) }

    /** The root's scroll starts again at a position (a pop, a restore, the session ending). */
    fun watchRootScroll(callback: (Int) -> Unit): ShellSubscription {
        val stop = scroll.onReset(callback)
        return object : ShellSubscription {
            override fun close() = stop()
        }
    }

    /**
     * Whether a screen now drawn holds something private ([FlowController.screenIsPrivate]): Swift covers
     * the window with it out of the app switcher's picture. Main thread.
     */
    fun screenIsPrivate(): Boolean = controller.screenIsPrivate()

    // -- commands --------------------------------------------------------------------------------

    /** Signs out through the app's own accounts, or ends the development test person. */
    fun signOut() = controller.signOut()
    fun load() = controller.load()
    fun retry() = controller.retry()

    /**
     * Loads the route above the root whose entry is [entryId] again, after a transient failure
     * (Android's per-route Retry). False when no such entry is on the stack, or it is the root,
     * whose retry is [retry].
     */
    fun retryRoute(entryId: String): Boolean {
        val view = controller.entries.value.firstOrNull { it.id == entryId }?.view ?: return false
        view.retry()
        return true
    }
    fun refresh() = controller.refresh()

    /** A navigate from [surfaceId]; [position] is the tapped item's, or -1 for none. */
    fun navigate(surfaceId: String, route: String, position: Int) = controller.navigate(surfaceId, route, position.takeIf { it >= 0 })

    /** System back: false at the root, where it is the host's. */
    fun back(): Boolean = controller.back()

    fun backFrom(surfaceId: String) = controller.backFrom(surfaceId)

    /** A declared action from [surfaceId]; [position] is the item's, or -1 for the surface's load. The wait ties it to the control that raised it. */
    fun raiseAction(surfaceId: String, name: String, position: Int): InvocationWait? =
        controller.raiseAction(surfaceId, name, position.takeIf { it >= 0 })

    /** The person gave up on the files of the invocation [id] ([ShellSending.id]): the action does not run. */
    fun cancelSending(id: Long) = controller.cancelSending(id)

    /** The sending bar's Cancel: gives up on the press made last of those on their way. */
    fun cancelNewestSending() = controller.cancelNewestSending()

    /**
     * The file a record's [value] names, for a picture to draw: from the phone's copy, or the backend.
     * [done] is called once on the main thread, and not at all once the ask was cancelled, which a picture
     * that left the screen does.
     */
    fun openStored(value: String, done: (ShellStoredFile) -> Unit): ShellCancellable {
        val job = scope.launch {
            val found = when (val stored = controller.openStored(value)) {
                is StoredFile.Ready -> ShellStoredFile("READY", stored.file.path, stored.name, stored.contentType, stored.bytes, null)
                is StoredFile.Unavailable -> ShellStoredFile("UNAVAILABLE", null, null, null, 0, stored.code.name)
                StoredFile.Gone -> ShellStoredFile("GONE", null, null, null, 0, null)
                StoredFile.NotAFile -> ShellStoredFile("NOT_A_FILE", null, null, null, 0, null)
            }
            done(found)
        }
        return object : ShellCancellable {
            override fun cancel() = job.cancel()
        }
    }

    /** A local action or a typed value from [surfaceId], as the JSON text of its call; false when the text is not a call. */
    fun localAction(surfaceId: String, call: String): Boolean {
        val parsed = parse(call) as? JsonObject ?: return false
        controller.localAction(surfaceId, parsed)
        return true
    }

    /** A built-in account event from [surfaceId], its context as a JSON object's text; false when the text is not one. */
    fun accountEvent(surfaceId: String, name: String, context: String): Boolean {
        val parsed = parse(context) as? JsonObject ?: return false
        controller.accountEvent(surfaceId, name, parsed.mapValues { (_, value) -> (value as? JsonPrimitive)?.takeIf { it.isString }?.content ?: value })
        return true
    }

    /** A built-in device event from [surfaceId], its context as a JSON object's text; false when the text is not one. */
    fun deviceEvent(surfaceId: String, name: String, context: String): Boolean {
        val parsed = parse(context) as? JsonObject ?: return false
        controller.deviceEvent(surfaceId, name, parsed)
        return true
    }

    fun confirm() = controller.confirm()
    fun cancelApproval() = controller.cancelApproval()
    fun checkAgain() = controller.checkAgain()
    fun undo(id: Long) = controller.undo(id)
    fun dismissUndo(id: Long) = controller.dismissUndo(id)
    fun undoShown(id: Long, timed: Boolean) = controller.undoShown(id, timed)

    /** The notice [seq] was read; a later notice is not. */
    fun acknowledge(seq: Long) = noticeOf(seq)?.let(controller::acknowledge) ?: Unit

    fun noticeShown(seq: Long, timed: Boolean) = noticeOf(seq)?.let { controller.noticeShown(it, timed) } ?: Unit

    fun confirmAccountDelete() = controller.confirmAccountDelete()
    fun cancelAccountDelete() = controller.cancelAccountDelete()

    /** The window measured in points, Android's dp: its size classes and the width the panes are laid out on. */
    fun setWindow(widthPoints: Float, heightPoints: Float) = controller.onWindow(WindowSize.of(widthPoints, heightPoints), widthPoints)

    /** The root settled at [value] points while on top. */
    fun onRootScrolled(value: Int) {
        scroll.scrolled(value)
        controller.onRootScrolled(value)
    }

    /** The type the active scopes declare at [path] of [surfaceId]: `STRING`, `STRING_LIST`, or null. */
    fun declaredInput(surfaceId: String, path: String): String? = controller.declaredInput(surfaceId, path)?.name

    fun routeOf(surfaceId: String): String? = controller.routeOf(surfaceId)

    private fun noticeOf(seq: Long): ActionNotice? = controller.actionView.value.notice?.takeIf { it.seq == seq }

    private fun <T> watch(flow: Flow<T>, callback: (T) -> Unit): ShellSubscription {
        val job = scope.launch { flow.collect { callback(it) } }
        return object : ShellSubscription {
            override fun close() = job.cancel()
        }
    }

    /** The stack's entries with each one's own status, again whenever a status or a reload changes. */
    private fun entryViews(list: List<StackEntry>): Flow<List<ShellEntryView>> {
        if (list.isEmpty()) return flowOf(emptyList())
        return combine(list.map { entry ->
            val view = entry.view ?: return@map controller.state.map { it.rootVisible }.distinctUntilChanged().map { entry.flat("ROOT", null, it, false) }
            combine(view.status, view.visible, view.reloading) { status, visible, reloading -> entry.flat(status.code(), status.failure(), visible, reloading) }
        }) { it.toList() }
    }
}

private val json = Json { ignoreUnknownKeys = false; explicitNulls = false }

private fun parse(text: String): JsonElement? = try {
    json.parseToJsonElement(text)
} catch (_: SerializationException) {
    null
} catch (_: IllegalArgumentException) {
    null
}

/** Continuous time: keeps counting while the device sleeps, as the time away must (Darwin's `CLOCK_MONOTONIC`). */
private fun continuousTime(): Duration = clock_gettime_nsec_np(CLOCK_MONOTONIC.toUInt()).toLong().nanoseconds

private fun NSData.copied(): ByteArray {
    val size = length.toInt()
    if (size == 0) return ByteArray(0)
    return ByteArray(size).also { out -> out.usePinned { memcpy(it.addressOf(0), this.bytes, length) } }
}

private fun ByteArray.data(): NSData = if (isEmpty()) NSData() else usePinned { NSData.create(bytes = it.addressOf(0), length = size.toULong()) }

private class SinkAdapter(private val swift: ShellSink) : SurfaceSink {
    override fun present(messages: List<JsonObject>) = swift.present(JsonArray(messages).toString())
    override fun replace(surfaceId: String, messages: List<JsonObject>) = swift.replace(surfaceId, JsonArray(messages).toString())
    override fun clear(surfaceId: String) = swift.clear(surfaceId)
    override fun hydrate(surfaceId: String, path: String, value: JsonElement) = swift.hydrate(surfaceId, path, value.toString())
    override fun pane(surfaceId: String, pane: SizeClass?) = swift.pane(surfaceId, pane?.wire)
    override fun select(surfaceId: String, selection: Selection?) = swift.select(surfaceId, selection?.route, selection?.position ?: -1)
    override fun window(classes: WindowClasses) = swift.window(classes.width.wire, classes.height.wire)
    override fun activate(pack: ResolvedPack) = swift.activate(pack.id, PackText.of(pack))
    override fun icons(icons: ReleaseIcons?) = swift.icons(icons)
}

/** A pack as resolved-pack JSON for Swift, encoded once per pack: the shell hands the same pack over several times. */
internal object PackText {
    private val json = Json { encodeDefaults = false; explicitNulls = false }
    private var last: Pair<ResolvedPack, String>? = null

    fun of(pack: ResolvedPack): String {
        last?.let { (held, text) -> if (held === pack) return text }
        return json.encodeToString(ResolvedPack.serializer(), pack).also { last = pack to it }
    }
}

/** Swift's string store as the controller's saved state; a number is kept as its decimal text. */
private class SavedAdapter(private val swift: ShellSavedState) : SavedStateStore {
    override fun string(key: String): String? = swift.read(key)
    override fun int(key: String): Int? = swift.read(key)?.toIntOrNull()
    override fun putString(key: String, value: String?) = swift.write(key, value)
    override fun putInt(key: String, value: Int) = swift.write(key, value.toString())
    override fun remove(key: String) = swift.write(key, null)
}

private class DiagnosticsAdapter(private val swift: ShellDiagnostics) : DiagnosticsSink {
    override fun emit(event: AppEvent, code: String?, loadId: String?) = swift.emit(event.name, code, loadId)
}

/** Swift's callback HTTP stack as the core's [HttpExchange]: the coroutine waits for [ShellHttpDone], and cancelling it cancels the call. */
private class Exchange(private val swift: ShellHttp) : HttpExchange {
    override suspend fun exchange(call: HttpCall): HttpOutcome = suspendCancellableCoroutine { continuation ->
        val done = object : ShellHttpDone {
            override fun answered(status: Int, headers: Map<String, String>, body: NSData) {
                if (continuation.isActive) continuation.resume(HttpOutcome.Answered(status, headers, body.copied()))
            }

            override fun failed(code: String) {
                val known = FailureCode.entries.firstOrNull { it.name == code }?.takeIf { it in TRANSPORT_FAILURES } ?: FailureCode.NETWORK
                if (continuation.isActive) continuation.resume(HttpOutcome.Failed(known))
            }

            override fun sent(bytes: Long) {
                call.onSent?.invoke(bytes)
            }
        }
        val handle = swift.send(
            call.method, call.url, call.headers, call.body?.data(), call.deadlineMs, call.readLimit,
            call.idleMs ?: 0, call.save?.file?.path, call.save?.most ?: 0, done,
        )
        continuation.invokeOnCancellation { handle.cancel() }
    }

    private companion object {
        val TRANSPORT_FAILURES = setOf(FailureCode.NETWORK, FailureCode.DEADLINE, FailureCode.EGRESS_BLOCKED)
    }
}

private fun ShellStatus.code(): String = when (this) {
    ShellStatus.SessionRequired -> "SESSION_REQUIRED"
    ShellStatus.Loading -> "LOADING"
    ShellStatus.Ready -> "READY"
    is ShellStatus.Failure -> "FAILURE"
    is ShellStatus.Unsupported -> "UNSUPPORTED"
    ShellStatus.Unavailable -> "UNAVAILABLE"
    is ShellStatus.UpdateRequired -> "UNAVAILABLE"
}

private fun ShellStatus.failure(): String? = when (this) {
    is ShellStatus.Failure -> code
    is ShellStatus.Unsupported -> code
    is ShellStatus.UpdateRequired -> ReleaseFit.UPDATE_REQUIRED
    else -> null
}

private fun ShellUiState.flat() = ShellStateView(status.code(), status.failure(), subject, bundle, rootVisible, depth)

private fun RouteStatus.code(): String = when (this) {
    RouteStatus.Loading -> "LOADING"
    RouteStatus.Ready -> "READY"
    is RouteStatus.Failure -> "FAILURE"
    is RouteStatus.Unsupported -> "UNSUPPORTED"
    RouteStatus.Unavailable -> "UNAVAILABLE"
    is RouteStatus.UpdateRequired -> "UNAVAILABLE"
}

private fun RouteStatus.failure(): String? = when (this) {
    is RouteStatus.Failure -> code
    is RouteStatus.Unsupported -> code
    is RouteStatus.UpdateRequired -> ReleaseFit.UPDATE_REQUIRED
    else -> null
}

private fun StackEntry.flat(status: String, code: String?, visible: Boolean, reloading: Boolean) =
    ShellEntryView(id, route, surfaceId, status, code, visible, reloading, stale)

private fun PaneLayout.flat() = ShellPanesView(main?.id, beside?.id, kind?.name, emptyPane, mainPane?.wire, besidePane?.wire)

private fun ActionView.flat(): ShellActionsView {
    val sheet = when (val a = approval) {
        is Approval.Sheet -> a
        is Approval.Confirming -> a.sheet
        else -> null
    }
    val state = when (approval) {
        null -> null
        is Approval.Preparing -> "PREPARING"
        is Approval.Sheet -> "SHEET"
        is Approval.Confirming -> "CONFIRMING"
        is Approval.UnknownOutcome -> if (approval.checking) "CHECKING" else "UNKNOWN_OUTCOME"
    }
    return ShellActionsView(
        idle = idle,
        pending = pending.size,
        approval = state,
        approvalAction = approval?.action,
        title = sheet?.title,
        confirmText = sheet?.confirm,
        lines = sheet?.lines.orEmpty().map { ShellSheetLine(it.label, it.value) },
        changed = sheet?.changed == true,
        undoId = offer?.id ?: -1,
        undoCopy = offer?.copy,
        noticeKind = notice?.kind?.name,
        noticeSeq = notice?.seq ?: -1,
        noticeCopy = notice?.copy,
        authenticate = sheet?.authenticate == true,
        check = sheet?.check?.name,
        checkCopy = SheetWords.of(sheet?.check),
    )
}

private fun AccountView.flat() = ShellAccountView(busy, code?.name, signedIn, guest, waitSeconds, confirmingDelete)
