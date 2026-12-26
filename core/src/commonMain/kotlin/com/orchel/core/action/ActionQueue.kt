package com.orchel.core.action

import com.orchel.core.account.Person
import com.orchel.core.diagnostics.AppEvent
import com.orchel.core.diagnostics.DevelopmentCheckpoints
import com.orchel.core.diagnostics.DevelopmentStage
import com.orchel.core.diagnostics.DiagnosticsSink
import com.orchel.core.diagnostics.NoopDiagnostics
import com.orchel.core.files.FileProblem
import com.orchel.core.profile.BaseProfile
import com.orchel.core.protocol.ActionAnswer
import com.orchel.core.protocol.ActionConfirmRequest
import com.orchel.core.protocol.ActionInvokeRequest
import com.orchel.core.protocol.ActionPrepareAnswer
import com.orchel.core.protocol.ActionPrepareRequest
import com.orchel.core.protocol.ActionUndoRequest
import com.orchel.core.state.ScopeSchema
import com.orchel.core.state.StatePaths
import com.orchel.core.state.Writer
import com.orchel.core.state.leafValid
import com.orchel.core.transport.ActionClient
import com.orchel.core.transport.FailureCode
import com.orchel.core.transport.Fetched
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.longOrNull
import com.orchel.core.platform.CoreLock
import com.orchel.core.platform.withLock
import com.orchel.core.platform.Base64UrlNoPadding
import com.orchel.core.platform.fillSecureRandom

/** An effect on the session's values, resolved for one invocation. Derived from the pending invocations, never stored. */
sealed interface SessionEffect {
    val path: String

    fun inverse(): SessionEffect

    data class Adjust(override val path: String, val by: Long) : SessionEffect {
        override fun inverse() = Adjust(path, -by)
    }

    /** Puts [value] at [path], or takes it away when null; [prior] is what the path showed before, which undo restores. */
    data class Put(override val path: String, val value: JsonPrimitive?, val prior: JsonPrimitive?) : SessionEffect {
        override fun inverse() = Put(path, prior, value)
    }
}

/** An effect on one item of one load. Applied at once, and it stays after confirmation: a load's list is not recomposed. */
sealed interface ItemEffect {
    fun inverse(): ItemEffect

    data object Hide : ItemEffect {
        override fun inverse() = Show
    }

    data object Show : ItemEffect {
        override fun inverse() = Hide
    }

    /** Sets [field] to [value], unless a later invocation already moved it off [prior]; null takes the overlay away. */
    data class SetField(val field: String, val value: JsonPrimitive?, val prior: JsonPrimitive?) : ItemEffect {
        override fun inverse() = SetField(field, prior, value)
    }
}

/** One declared list of one committed load: what an item action's position counts in. */
data class LoadList(val loadId: String, val list: String)

/**
 * What the person did to the items of one list of a committed load: the positions left out and the
 * fields set. A list reads [apply]; each item keeps the position the SDK gave it, so an action still
 * names its place in the load.
 */
data class ItemOverlay(val hidden: Set<Int> = emptySet(), val fields: Map<Int, Map<String, JsonPrimitive>> = emptyMap()) {
    val isEmpty: Boolean get() = hidden.isEmpty() && fields.isEmpty()

    /** [items], a list of this load as its scope holds it, as the surface shows it. */
    fun apply(items: JsonArray): JsonArray {
        if (isEmpty) return items
        return JsonArray(
            items.mapNotNull { item ->
                val position = ((item as? JsonObject)?.get(POSITION) as? JsonPrimitive)?.intOrNull ?: return@mapNotNull item
                if (position in hidden) return@mapNotNull null
                fields[position]?.let { JsonObject(item + it) } ?: item
            },
        )
    }

    private companion object {
        const val POSITION = "position"
    }
}

/**
 * One action the person invoked that the trust zone has not confirmed. Held by the SDK only: never
 * serialized, never persisted; only its own request is sent.
 */
class PendingInvocation internal constructor(
    val id: Long,
    val action: DeclaredAction,
    val kind: Kind,
    internal val key: String,
    val loadId: String,
    val position: Int?,
    val session: List<SessionEffect>,
    val item: List<ItemEffect>,
    /** An undo's invocation: the local id of the one it reverses. */
    val target: Long? = null,
    val inFlight: Boolean = false,
    /** What the person typed, for this call's body only. */
    internal val arguments: Map<String, JsonPrimitive>? = null,
    /** What the host does once the trust zone took it: clear the arguments, open the declared route. */
    internal val onSucceeded: (() -> Unit)? = null,
    /** A prepare's or a confirm's approval; a confirm's ticket is in it. */
    internal val approval: PendingApproval? = null,
    /** What the host does once the trust zone took this invocation's undo; the undo's [onSucceeded]. */
    internal val onUndone: (() -> Unit)? = null,
    /** What the host does when the load it names is gone, instead of failing: see [ActionQueue.invoke]. */
    internal val onLoadGone: (() -> Unit)? = null,
) {
    enum class Kind { INVOKE, UNDO, PREPARE, CONFIRM }

    internal fun sent() = PendingInvocation(id, action, kind, key, loadId, position, session, item, target, inFlight = true, arguments, onSucceeded, approval, onUndone, onLoadGone)

    override fun toString(): String = "PendingInvocation(id=$id, kind=$kind, inFlight=$inFlight)"
}

/**
 * One consequential action from the tap to its answer. Held by the queue, in memory only: its ticket,
 * key and arguments are never serialized, kept or logged. One key per ticket, minted when the person
 * first confirms it; a new ticket needs a new one.
 */
internal class PendingApproval(
    val action: DeclaredAction,
    val confirmation: DeclaredConfirmation,
    val loadId: String,
    val position: Int?,
    val arguments: Map<String, JsonPrimitive>?,
    val onSucceeded: () -> Unit,
    val onLoadGone: (() -> Unit)? = null,
) {
    var ticket: String? = null
    var key: String? = null
    /** The stale or expired answer already led to a second prepare; another ends it. */
    var preparedAgain = false

    override fun toString(): String = "PendingApproval(action=${action.name})"
}

/** One row of the sheet: the declaration's [label] and the trust zone's [value]. No [toString] says the value. */
data class SheetLine(val label: String, val value: String) {
    override fun toString(): String = "SheetLine(label=$label)"
}

/**
 * Where a consequential action stands (consequential-actions). In the shell's view model only: never
 * in a scope, saved or logged, so process death loses it and sends nothing, and a configuration change
 * keeps it.
 */
sealed interface Approval {
    val action: String

    /** Waiting for the trust zone's values, after every pending action's answer. */
    data class Preparing(override val action: String) : Approval

    /**
     * What the person approves: the declaration's words with the trust zone's values. [changed] says a
     * stale or expired ticket was replaced. With [authenticate] (device-capabilities) Confirm first asks
     * the device's owner check, and [check] says where that stands.
     */
    data class Sheet(
        override val action: String,
        val title: String,
        val confirm: String,
        val lines: List<SheetLine>,
        val changed: Boolean = false,
        val authenticate: Boolean = false,
        val check: SheetCheck? = null,
    ) : Approval

    /** The person confirmed [sheet]; it stays up until the answer. */
    data class Confirming(val sheet: Sheet) : Approval {
        override val action: String get() = sheet.action
    }

    /** A confirm got no answer: it may or may not have happened. Only the same ticket and key can tell ([checking] while they are sent). */
    data class UnknownOutcome(override val action: String, val checking: Boolean = false) : Approval
}

/**
 * Where a sheet's owner check stands (device-capabilities). [NOT_CONFIRMED] and [UNAVAILABLE] are said
 * under the title in the SDK's fixed words ([SheetWords]); while [UNAVAILABLE], Confirm is off.
 */
enum class SheetCheck {
    /** The owner check is on screen; the sheet waits. */
    CHECKING,
    /** The check failed or was cancelled: nothing was sent, and the person may try again or cancel. */
    NOT_CONFIRMED,
    /** The device has no screen lock (`AUTHENTICATION_UNAVAILABLE`): this action cannot be confirmed here. */
    UNAVAILABLE,
}

/** The SDK's fixed words for a sheet's owner check; a host may give its own through its copy. */
object SheetWords {
    const val NOT_CONFIRMED = "Not confirmed. Try again."
    const val AUTHENTICATION_UNAVAILABLE = "Set a screen lock on this device to confirm."

    /** The line under the title for [check], or null for none. */
    fun of(check: SheetCheck?): String? = when (check) {
        SheetCheck.NOT_CONFIRMED -> NOT_CONFIRMED
        SheetCheck.UNAVAILABLE -> AUTHENTICATION_UNAVAILABLE
        else -> null
    }
}

/** What the undo bar offers to reverse: invocation [id], and the action's own words for it. */
data class UndoOffer(val id: Long, val copy: String)

/** Why the native notice is shown; value-free. [seq] tells two notices of one kind apart, [copy] is the declaration's, if it has words for this. */
data class ActionNotice(val kind: Kind, val seq: Long, val copy: String? = null) {
    enum class Kind {
        /** The trust zone refused the action with a code the declaration has copy for. */
        REFUSED,
        /** An undo came too late: another operation superseded it (`UNDO_UNAVAILABLE`). */
        UNDO_UNAVAILABLE,
        /** Any other refusal, or a second failure: the change was not made. */
        NOT_MADE,
        /** The files of a press did not go, and nothing was asked (app-files). What was picked is still there. */
        NOT_SENT,
        /** [NOT_SENT], for want of a connection: the same press goes on where it stopped. */
        NOT_SENT_CONNECTION,
        /** The service no longer knows the session; the host signs out. */
        SESSION_LOST,
        /** A required argument is empty; nothing was sent. */
        INCOMPLETE,
        /** An action with no undo succeeded; [copy] is the declaration's words for it. */
        APPLIED,
    }
}

/** The values the trust zone last gave, with their revision. */
data class ConfirmedValues(val revision: Long, val values: Map<String, JsonPrimitive>)

/**
 * An action the person pressed whose files are on their way first (app-files): nothing of it is asked of
 * the trust zone yet, and its effects show only once it is. [id] is the invocation's from the press on.
 */
class SendingAction internal constructor(val id: Long, val action: DeclaredAction) {
    override fun toString(): String = "SendingAction(id=$id)"
}

/**
 * What every surface shows of the session's server-written values and of its loads: the trust zone's
 * [confirmed] values with the [pending] effects applied over them ([values], by session pointer), the
 * overlay of each list of a load ([overlays]), the invocation the undo bar offers to reverse ([offer]), and the
 * notice to show.
 */
data class ActionView(
    val confirmed: ConfirmedValues? = null,
    val pending: List<PendingInvocation> = emptyList(),
    val values: Map<String, JsonPrimitive> = emptyMap(),
    val overlays: Map<LoadList, ItemOverlay> = emptyMap(),
    val offer: UndoOffer? = null,
    val notice: ActionNotice? = null,
    /** The consequential action in progress; one at a time. */
    val approval: Approval? = null,
    /** The actions whose files are being sent, or whose screen is loading again for them, oldest first. */
    val sending: List<SendingAction> = emptyList(),
) {
    /** Nothing waits on the load an action named: nothing is queued or in flight, and no approval is open. */
    val idle: Boolean get() = pending.isEmpty() && approval == null

    /** [items], the list [list] of load [loadId] as its scope holds it, as the surface shows it. */
    fun shown(loadId: String, list: String, items: JsonArray): JsonArray = overlays[LoadList(loadId, list)]?.apply(items) ?: items
}

/**
 * The declared actions on the device (generic-actions). Each invocation is applied to [view] at once
 * and, if its action says so, offered undo; the requests go one at a time in the order the person made
 * them, each with an idempotency key it keeps on its one retry after a failure with no answer. A
 * refusal or a second failure drops the invocation (and an undo queued behind it), reads the session's
 * values to reconcile and raises a notice. A confirmation replaces the pending invocation in the same
 * update that takes the trust zone's values, so a value never flickers; values older than those held
 * are dropped, and only paths the session scope declares as server-written are taken. [clear]
 * (sign-out, session loss) forgets everything, and an answer that arrives after it is discarded.
 * Nothing is persisted.
 *
 * A consequential action (consequential-actions) changes nothing until the person approves it: its
 * prepare takes its place in the same queue, so it goes after every pending action's answer and prices
 * what they did, and its answer opens [Approval.Sheet] and closes the undo offer. Confirm is queued the
 * same way, once, with one key per ticket. A stale or expired ticket is replaced by one more prepare
 * and needs a new Confirm; no answer gets one retry with the same key, and then the outcome is unknown,
 * never failed: only [checkAgain], the same ticket and key, can settle it, and until then no
 * consequential action starts. A value the sheet was not declared to show, or a declared one missing,
 * shows no sheet and reports [CONFIRMATION_VALUES] with no value.
 *
 * Diagnostics are `ACTION_APPLIED`, `ACTION_UNDONE`, `ACTION_REFUSED` (with the refusal or failure
 * code), `ACTION_PREPARED`, `ACTION_CANCELLED`, `ACTION_OUTCOME_UNKNOWN`, `ACTION_RECONCILED` and
 * `SESSION_VALUE_DROPPED`; none carries a value, position, revision, key, ticket, path or operation id.
 */
class ActionQueue(
    private val client: ActionClient,
    /** Whom the actions are for: the sign-in the shell is open for. */
    private val person: () -> Person,
    private val scope: CoroutineScope,
    /** The session scope: which paths the trust zone writes, and their bounds. */
    private val sessionScope: () -> ScopeSchema?,
    private val diagnostics: DiagnosticsSink = NoopDiagnostics,
    private val mintKey: () -> String = ::idempotencyKey,
) {
    private val lock = CoreLock()
    private val _view = MutableStateFlow(ActionView())
    val view: StateFlow<ActionView> = _view.asStateFlow()

    private var nextId = 1L
    private var noticeSeq = 0L
    /** Bumped by [clear]; an answer for an older generation is discarded. */
    private var generation = 0
    private var worker: Job? = null
    /** What the offered invocation does, so its undo can be applied at once. */
    private var offered: PendingInvocation? = null
    /** Operation ids the trust zone returned, kept only for the offered invocation and undos queued behind it. */
    private val operations = mutableMapOf<Long, String>()
    /** The consequential action in progress; [ActionView.approval] says where it stands. */
    private var approval: PendingApproval? = null
    private var hostAnswering = false

    /**
     * An answer was published and the host's callback for it is still to run. [view] may read as
     * [ActionView.idle] by then, and a host that waits for that must leave this answer to its callback.
     */
    val answering: Boolean get() = lock.withLock { hostAnswering }

    /** Reads the trust zone's values (after session open, and to reconcile). */
    fun refresh() {
        val gen = lock.withLock { generation }
        scope.launch { reconcile(gen, emitReconciled = false) }
    }

    /**
     * Invokes [action] on the committed load [loadId], for an item action on the item at [position],
     * as its scope holds [item], with what the person typed in [arguments] ([ActionArguments.read]).
     * Returns the invocation's id, or null when nothing happens: the item is already hidden or lacks a
     * field the action's effects read, a required argument is empty (a notice says so), or a
     * consequential action is already in progress. [onSucceeded] runs once the trust zone took it, and
     * [onUndone] once it took its undo; an undo cancelled while still queued sends nothing and runs neither.
     *
     * [sending] is the id [startSending] gave an action whose files went first: the invocation takes its
     * place and its id, or nothing happens when it was [stopSending]. With [onLoadGone], a trust zone that
     * no longer knows [loadId] (`HANDLE_INVALID`) is not a failure yet: what the action did is taken back,
     * it is among [ActionView.sending] again, and [onLoadGone] decides.
     */
    fun invoke(
        action: DeclaredAction,
        loadId: String,
        position: Int? = null,
        item: JsonObject? = null,
        arguments: Map<String, JsonPrimitive> = emptyMap(),
        onUndone: () -> Unit = {},
        sending: Long? = null,
        onLoadGone: (() -> Unit)? = null,
        onSucceeded: () -> Unit = {},
    ): Long? {
        val id = lock.withLock {
            if (sending != null && _view.value.sending.none { it.id == sending }) return null
            if (!startable(action, loadId, position, arguments, sending)) return null
            val v = _view.value.let { held -> held.copy(sending = held.sending.filterNot { it.id == sending }) }
            val own = action.list?.let { v.overlays[LoadList(loadId, it)] }
            val body = arguments.takeIf { it.isNotEmpty() }
            if (action.effect == BaseProfile.Effect.CONSEQUENTIAL) {
                val confirmation = action.confirmation ?: return null
                val started = PendingApproval(action, confirmation, loadId, position, body, onSucceeded, onLoadGone)
                approval = started
                val prepare = prepareOf(started, sending ?: nextId++)
                publish(v.copy(pending = v.pending + prepare, approval = Approval.Preparing(action.name)))
                prepare.id
            } else {
                val resolved = resolve(action, v, own, position, item) ?: return null
                val op = PendingInvocation(sending ?: nextId++, action, PendingInvocation.Kind.INVOKE, mintKey(), loadId, position, resolved.first, resolved.second, arguments = body, onSucceeded = onSucceeded, onUndone = onUndone, onLoadGone = onLoadGone)
                offered?.let { previous -> if (v.pending.none { it.target == previous.id }) operations.remove(previous.id) }
                offered = op.takeIf { action.undo }
                publish(v.copy(pending = v.pending + op, overlays = v.overlays.with(op), offer = action.applied?.takeIf { action.undo }?.let { UndoOffer(op.id, it) }))
                op.id
            }
        }
        kick()
        return id
    }

    /**
     * The person pressed [action], whose files go first (app-files): it is among [ActionView.sending] from
     * now until [invoke] or [stopSending] is given the id this answers. Null when nothing happens, for the
     * reasons [invoke] has, so no file is sent for an action that could not follow it.
     */
    fun startSending(action: DeclaredAction, loadId: String, position: Int?, arguments: Map<String, JsonPrimitive>): Long? = lock.withLock {
        if (!startable(action, loadId, position, arguments, null)) return null
        val v = _view.value
        val started = SendingAction(nextId++, action)
        publish(v.copy(sending = v.sending + started))
        started.id
    }

    /** The action [id] does not follow its files; with [code] a notice says so, as [notSent] does. */
    fun stopSending(id: Long, code: String? = null) = lock.withLock {
        val v = _view.value
        val stopped = v.sending.firstOrNull { it.id == id } ?: return@withLock
        publish(v.copy(sending = v.sending - stopped))
        if (code != null) notSent(stopped.action, code)
    }

    /** Under [lock]: whether [action] may start now, or go on as [sending]; a notice says when a required argument is empty. */
    private fun startable(action: DeclaredAction, loadId: String, position: Int?, arguments: Map<String, JsonPrimitive>, sending: Long?): Boolean {
        val v = _view.value
        val own = action.list?.let { v.overlays[LoadList(loadId, it)] }
        if (position != null && own != null && position in own.hidden) return false
        if (action.effect == BaseProfile.Effect.CONSEQUENTIAL) {
            if (approval != null || v.sending.any { it.id != sending && it.action.effect == BaseProfile.Effect.CONSEQUENTIAL }) return false
        }
        if (ActionArguments.complete(action, arguments)) return true
        publish(v.copy(notice = ActionNotice(ActionNotice.Kind.INCOMPLETE, ++noticeSeq, action.incomplete)))
        (diagnostics as? DevelopmentCheckpoints)?.checkpoint(DevelopmentStage.ACTION_REJECTED, ARGUMENT_REQUIRED, loadId, action.name)
        diagnostics.emit(AppEvent.ACTION_REFUSED, code = ARGUMENT_REQUIRED)
        return false
    }

    /**
     * The person confirmed the sheet. Sent once: a second tap finds it confirming. A sheet that asks the
     * owner check is confirmed only through [checked] once the check passed.
     */
    fun confirm() {
        lock.withLock {
            val v = _view.value
            val sheet = v.approval as? Approval.Sheet ?: return
            if (sheet.authenticate) return
            val started = approval ?: return
            publish(v.copy(pending = v.pending + confirmOf(started), approval = Approval.Confirming(sheet)))
        }
        kick()
    }

    /**
     * The open sheet's owner check starts (device-capabilities): the sheet as it now stands, or null when
     * none is open, it asks no check, one is on screen already, or this device cannot run one.
     */
    fun startCheck(): Approval.Sheet? = lock.withLock {
        val v = _view.value
        val sheet = v.approval as? Approval.Sheet ?: return@withLock null
        if (!sheet.authenticate || sheet.check == SheetCheck.CHECKING || sheet.check == SheetCheck.UNAVAILABLE) return@withLock null
        sheet.copy(check = SheetCheck.CHECKING).also { publish(v.copy(approval = it)) }
    }

    /**
     * The owner check [startCheck] began on [sheet] ended: passed ([outcome] null) confirms exactly that
     * sheet; otherwise the sheet stays open and says [outcome]. Nothing happens when the sheet is no
     * longer the one checked (it was cancelled, or a new ticket replaced it).
     */
    fun checked(sheet: Approval.Sheet, outcome: SheetCheck?) {
        lock.withLock {
            val v = _view.value
            if (v.approval != sheet) return
            val started = approval ?: return
            if (outcome != null) return publish(v.copy(approval = sheet.copy(check = outcome)))
            publish(v.copy(pending = v.pending + confirmOf(started), approval = Approval.Confirming(sheet.copy(check = null))))
        }
        kick()
    }

    /** Nothing further is sent: the person closed the sheet, or left before it opened. A confirming action has gone already. */
    fun cancel() = lock.withLock {
        val v = _view.value
        if (v.approval !is Approval.Sheet && v.approval !is Approval.Preparing) return@withLock
        val started = approval ?: return@withLock
        approval = null
        publish(v.copy(pending = v.pending.filterNot { it.approval === started }, approval = null))
        diagnostics.emit(AppEvent.ACTION_CANCELLED)
    }

    /** The outcome is unknown: the same ticket and key again, and the first answer decides. */
    fun checkAgain() {
        lock.withLock {
            val v = _view.value
            val unknown = (v.approval as? Approval.UnknownOutcome)?.takeIf { !it.checking } ?: return
            val started = approval ?: return
            publish(v.copy(pending = v.pending + confirmOf(started), approval = unknown.copy(checking = true)))
        }
        kick()
    }

    private fun prepareOf(started: PendingApproval, id: Long = nextId++) = PendingInvocation(
        id, started.action, PendingInvocation.Kind.PREPARE, "", started.loadId, started.position, emptyList(), emptyList(),
        arguments = started.arguments, approval = started, onLoadGone = started.onLoadGone,
    )

    /** One key per ticket: minted the first time it is confirmed, and kept for every retry and check of it. */
    private fun confirmOf(started: PendingApproval): PendingInvocation {
        val key = started.key ?: mintKey().also { started.key = it }
        return PendingInvocation(nextId++, started.action, PendingInvocation.Kind.CONFIRM, key, started.loadId, started.position, emptyList(), emptyList(), approval = started)
    }

    /** The action's declared effects for this invocation, with what undo needs captured; null when an item field it reads is missing. */
    private fun resolve(action: DeclaredAction, v: ActionView, own: ItemOverlay?, position: Int?, item: JsonObject?): Pair<List<SessionEffect>, List<ItemEffect>>? {
        val session = mutableListOf<SessionEffect>()
        val items = mutableListOf<ItemEffect>()
        for (effect in action.optimistic) {
            when (effect) {
                is DeclaredEffect.Adjust -> session += SessionEffect.Adjust(effect.path, effect.by.toLong())
                is DeclaredEffect.AdjustByItem -> {
                    val by = (item?.get(effect.field) as? JsonPrimitive)?.takeIf { !it.isString }?.longOrNull ?: return null
                    session += SessionEffect.Adjust(effect.path, if (effect.negate) -by else by)
                }
                is DeclaredEffect.Set -> session += SessionEffect.Put(effect.path, effect.value, v.values[effect.path])
                DeclaredEffect.HideItem -> items += ItemEffect.Hide
                is DeclaredEffect.SetItem -> items += ItemEffect.SetField(effect.field, effect.value, position?.let { own?.fields?.get(it)?.get(effect.field) })
            }
        }
        return session to items
    }

    /**
     * A load was replaced or left the stack: what the person did to it no longer shows anywhere, and
     * an approval not yet given is dropped. One already sent stays, since only its answer can end it.
     */
    fun forgetLoad(loadId: String) = lock.withLock {
        if (approval?.loadId == loadId) cancel()
        val v = _view.value
        if (v.overlays.keys.any { it.loadId == loadId }) publish(v.copy(overlays = v.overlays.filterKeys { it.loadId != loadId }))
    }

    /**
     * Reverses the offered invocation [id]. Still queued, it is cancelled and nothing is sent;
     * otherwise its reversal is applied at once and the undo is sent after it has an answer.
     */
    fun undo(id: Long) {
        lock.withLock {
            val original = offered?.takeIf { it.id == id } ?: return
            offered = null
            val v = _view.value
            val queued = v.pending.firstOrNull { it.id == id && !it.inFlight }
            val inverse = PendingInvocation(
                nextId++, original.action, PendingInvocation.Kind.UNDO, mintKey(), original.loadId, original.position,
                original.session.map { it.inverse() }, original.item.map { it.inverse() }, target = id, onSucceeded = original.onUndone,
            )
            if (queued != null) {
                operations.remove(id)
                publish(v.copy(pending = v.pending - queued, overlays = v.overlays.with(inverse), offer = null))
                diagnostics.emit(AppEvent.ACTION_UNDONE)
                return
            }
            publish(v.copy(pending = v.pending + inverse, overlays = v.overlays.with(inverse), offer = null))
        }
        kick()
    }

    /** The undo bar closed (timed out or dismissed): the invocation can no longer be undone from it. */
    fun dismissOffer(id: Long) = lock.withLock {
        if (offered?.id != id) return@withLock
        offered = null
        if (_view.value.pending.none { it.target == id }) operations.remove(id)
        publish(_view.value.copy(offer = null))
    }

    /**
     * [action] was not sent, for a reason found before its request (app-files: a file of it did not
     * arrive): a notice says so, in the declaration's words for [code] when it has some. Nothing pending
     * changes. `HANDLE_INVALID` is the one reason found after it: the screen it was pressed on is gone.
     */
    fun notSent(action: DeclaredAction, code: String) = lock.withLock {
        require(REFUSAL_CODE.matches(code)) { "not a refusal code" }
        val declared = action.refused[code]
        val kind = when {
            declared != null -> ActionNotice.Kind.REFUSED
            code == FileProblem.CONNECTION_LOST.name -> ActionNotice.Kind.NOT_SENT_CONNECTION
            code == FailureCode.HANDLE_INVALID.name -> ActionNotice.Kind.NOT_MADE
            else -> ActionNotice.Kind.NOT_SENT
        }
        publish(_view.value.copy(notice = ActionNotice(kind, ++noticeSeq, declared)))
        diagnostics.emit(AppEvent.ACTION_REFUSED, code = code)
    }

    /** The host showed [notice]. */
    fun acknowledge(notice: ActionNotice) = lock.withLock {
        if (_view.value.notice == notice) publish(_view.value.copy(notice = null))
    }

    /** Sign-out or session loss: the values, the queue, the offer and any approval go, and late answers are discarded. */
    fun clear() = lock.withLock {
        generation++
        worker?.cancel()
        worker = null
        offered = null
        approval = null
        hostAnswering = false
        operations.clear()
        publish(ActionView())
    }

    private fun kick() = lock.withLock {
        if (worker?.isActive == true) return@withLock
        val gen = generation
        worker = scope.launch { drain(gen) }
    }

    private suspend fun drain(gen: Int) {
        while (true) {
            val op = lock.withLock {
                if (gen != generation) return
                val v = _view.value
                val next = v.pending.firstOrNull() ?: run { worker = null; return }
                val sent = next.sent()
                publish(v.copy(pending = listOf(sent) + v.pending.drop(1)))
                sent
            }
            val person = person()
            when (op.kind) {
                PendingInvocation.Kind.PREPARE -> {
                    runPrepare(gen, person, op)
                    continue
                }
                PendingInvocation.Kind.CONFIRM -> {
                    runConfirm(gen, person, op)
                    continue
                }
                else -> Unit
            }
            if (op.kind == PendingInvocation.Kind.UNDO && lock.withLock { operations[op.target] } == null) {
                // The invocation it reverses was never confirmed; its failure already reconciled.
                lock.withLock { if (gen == generation) dropUndo(op) }
                continue
            }
            var result = send(person, op)
            if (result is Fetched.Failed && result.code in RETRIED) result = send(person, op)
            var again: (() -> Unit)? = null
            val code = lock.withLock {
                if (gen != generation) return
                when (result) {
                    is Fetched.Ok -> {
                        hostAnswering = true
                        confirmed(op, result.value)
                        null
                    }
                    is Fetched.Failed ->
                        if (loadGone(op, result)) {
                            again = op.onLoadGone
                            null
                        } else {
                            result.code.also { code -> failed(op, code, result.refusal) }
                        }
                }
            }
            if (again != null) {
                again()
                continue
            }
            if (code == null) answered(op.onSucceeded)
            if (code != null && !code.nobody) reconcile(gen, emitReconciled = true)
        }
    }

    /** The host's part of an answer, last, so what it does sees the queue as the answer left it. */
    private fun answered(callback: (() -> Unit)?) {
        callback?.invoke()
        lock.withLock { hostAnswering = false }
    }

    private suspend fun send(person: Person, op: PendingInvocation): Fetched<ActionAnswer> = when (op.kind) {
        PendingInvocation.Kind.UNDO -> client.undo(person, ActionUndoRequest(lock.withLock { operations.getValue(op.target!!) }, op.key))
        else -> client.invoke(person, ActionInvokeRequest(op.action.name, op.loadId, op.position, op.key, op.arguments))
    }

    /** Prepare changes nothing, so a failure with no answer is simply asked once more. */
    private suspend fun runPrepare(gen: Int, person: Person, op: PendingInvocation) {
        val request = ActionPrepareRequest(op.action.name, op.loadId, op.position, op.arguments)
        var result = client.prepare(person, request)
        if (result is Fetched.Failed && result.code in RETRIED) result = client.prepare(person, request)
        val started = op.approval
        var failedCode: FailureCode? = null
        var again: (() -> Unit)? = null
        lock.withLock {
            if (gen != generation) return
            if (approval !== started || started == null) {
                // Cancelled while it was answered: the ticket, if any, is never used.
                publish(_view.value.copy(pending = _view.value.pending.filterNot { it.id == op.id }))
                return
            }
            when (result) {
                is Fetched.Ok -> prepared(op, started, result.value)
                is Fetched.Failed ->
                    if (loadGone(op, result)) {
                        again = op.onLoadGone
                    } else {
                        failedCode = result.code
                        failed(op, result.code, result.refusal)
                    }
            }
        }
        again?.invoke()
        val code = failedCode
        if (code != null && !code.nobody) reconcile(gen, emitReconciled = true)
    }

    /**
     * Under [lock]: [answer] opens the sheet, unless it cannot: every declared value and no
     * other, within the contract's bounds, or the person would approve something the declaration does
     * not say.
     */
    private fun prepared(op: PendingInvocation, started: PendingApproval, answer: ActionPrepareAnswer) {
        val v = _view.value
        val lines = started.confirmation.lines
        val whole = answer.values.keys == lines.mapTo(mutableSetOf()) { it.value } &&
            answer.values.values.all { it.length <= VALUE_LENGTH } && TICKET.matches(answer.confirmation)
        if (!whole) {
            return failed(op, FailureCode.REFUSED, CONFIRMATION_VALUES)
        }
        started.ticket = answer.confirmation
        started.key = null
        offered?.id?.let { id -> if (v.pending.none { it.target == id }) operations.remove(id) }
        offered = null
        publish(
            v.copy(
                pending = v.pending.filterNot { it.id == op.id },
                offer = null,
                approval = Approval.Sheet(
                    started.action.name,
                    started.confirmation.title,
                    started.confirmation.confirm,
                    lines.map { SheetLine(it.label, answer.values.getValue(it.value)) },
                    changed = started.preparedAgain,
                    authenticate = started.confirmation.authenticate,
                ),
            ),
        )
        diagnostics.emit(AppEvent.ACTION_PREPARED)
    }

    /** The approved transaction, sent with its ticket and key; only a check of an unknown outcome is not repeated by itself. */
    private suspend fun runConfirm(gen: Int, person: Person, op: PendingInvocation) {
        val started = checkNotNull(op.approval)
        val ticket = lock.withLock { started.ticket } ?: return dropConfirm(gen, op)
        val request = ActionConfirmRequest(op.action.name, op.loadId, ticket, op.key)
        val checking = lock.withLock { _view.value.approval is Approval.UnknownOutcome }
        var result = client.confirm(person, request)
        if (!checking && result is Fetched.Failed && result.code !in ANSWERED) result = client.confirm(person, request)
        var succeeded = false
        var reconciles = false
        lock.withLock {
            if (gen != generation) return
            when (result) {
                is Fetched.Ok -> {
                    hostAnswering = true
                    confirmed(op, result.value)
                    approval = null
                    val notice = op.action.applied?.let { ActionNotice(ActionNotice.Kind.APPLIED, ++noticeSeq, it) }
                    publish(_view.value.copy(approval = null, notice = notice ?: _view.value.notice))
                    succeeded = true
                }
                is Fetched.Failed -> when {
                    result.code.nobody -> failed(op, result.code, result.refusal)
                    result.code !in ANSWERED -> {
                        // It may have happened. Never reported as failed, and nothing else may settle it.
                        val v = _view.value
                        publish(v.copy(pending = v.pending.filterNot { it.id == op.id }, approval = Approval.UnknownOutcome(op.action.name)))
                        diagnostics.emit(AppEvent.ACTION_OUTCOME_UNKNOWN, code = result.code.name)
                    }
                    result.refusal in REPLACEABLE && !started.preparedAgain -> {
                        started.preparedAgain = true
                        started.ticket = null
                        started.key = null
                        val v = _view.value
                        publish(v.copy(pending = v.pending.filterNot { it.id == op.id } + prepareOf(started)))
                        (diagnostics as? DevelopmentCheckpoints)?.checkpoint(DevelopmentStage.ACTION_REJECTED, result.refusal, op.loadId, op.action.name)
                        diagnostics.emit(AppEvent.ACTION_REFUSED, code = result.refusal)
                        reconciles = true
                    }
                    else -> {
                        failed(op, result.code, result.refusal)
                        reconciles = true
                    }
                }
            }
        }
        if (succeeded) answered(started.onSucceeded)
        if (reconciles) reconcile(gen, emitReconciled = true)
    }

    /** Under no lock: a confirm with no ticket left has nothing to send. */
    private fun dropConfirm(gen: Int, op: PendingInvocation) = lock.withLock {
        if (gen == generation) publish(_view.value.copy(pending = _view.value.pending.filterNot { it.id == op.id }))
    }

    /** Under [lock]: the trust zone took [op]; its values replace the pending invocation in one update. */
    private fun confirmed(op: PendingInvocation, answer: ActionAnswer) {
        val v = _view.value
        val held = v.confirmed
        val next = when {
            held == null -> ConfirmedValues(answer.revision, taken(answer.values))
            answer.revision > held.revision -> ConfirmedValues(answer.revision, held.values + taken(answer.values))
            else -> held
        }
        publish(v.copy(confirmed = next, pending = v.pending.filterNot { it.id == op.id }))
        if (op.kind == PendingInvocation.Kind.UNDO) {
            operations.remove(op.target)
            diagnostics.emit(AppEvent.ACTION_UNDONE)
        } else {
            if (offered?.id == op.id || v.pending.any { it.target == op.id }) operations[op.id] = answer.operation
            // An undoable action's words are its bar's; with no undo they are the notice. A confirm's, its caller shows.
            if (op.kind == PendingInvocation.Kind.INVOKE && !op.action.undo && op.action.applied != null) {
                publish(_view.value.copy(notice = ActionNotice(ActionNotice.Kind.APPLIED, ++noticeSeq, op.action.applied)))
            }
            diagnostics.emit(AppEvent.ACTION_APPLIED)
        }
    }

    /** Under [lock]: [op] was refused or failed twice. It is dropped with any undo behind it, what it did to its item is taken back, and an approval it belongs to ends. */
    private fun failed(op: PendingInvocation, code: FailureCode, refusal: String?) {
        if (op.approval != null && op.approval === approval) approval = null
        val signedOut = code.nobody
        if (signedOut) approval = null
        val v = _view.value
        val pending = if (signedOut) emptyList() else v.pending.filterNot { it.id == op.id || it.target == op.id }
        val overlays = v.overlays.with(op, reversed = true)
        if (offered?.id == op.id) offered = null
        operations.remove(op.id)
        if (op.kind == PendingInvocation.Kind.UNDO) operations.remove(op.target)
        val named = refusal?.takeIf(REFUSAL_CODE::matches)
        val declared = op.action.refused[named ?: code.name]
        val kind = when {
            signedOut -> ActionNotice.Kind.SESSION_LOST
            code == FailureCode.UNDO_UNAVAILABLE -> ActionNotice.Kind.UNDO_UNAVAILABLE
            declared != null -> ActionNotice.Kind.REFUSED
            else -> ActionNotice.Kind.NOT_MADE
        }
        publish(
            v.copy(
                pending = pending,
                overlays = overlays,
                offer = v.offer.takeIf { it?.id != op.id && !signedOut },
                notice = ActionNotice(kind, ++noticeSeq, declared),
                approval = v.approval.takeIf { approval != null },
            ),
        )
        (diagnostics as? DevelopmentCheckpoints)?.checkpoint(DevelopmentStage.ACTION_REJECTED, named ?: code.name, op.loadId, op.action.name)
        diagnostics.emit(AppEvent.ACTION_REFUSED, code = named ?: code.name)
    }

    /**
     * Under [lock]: whether [failure] says only that the load [op] names is gone, and the host asked to be
     * told. Then [op] is not pending any more but waiting to be sent again, unless its undo is queued behind
     * it: a person who took it back wants no second try.
     */
    private fun loadGone(op: PendingInvocation, failure: Fetched.Failed): Boolean {
        val v = _view.value
        if (op.onLoadGone == null || failure.code != FailureCode.HANDLE_INVALID || v.pending.any { it.target == op.id }) return false
        if (op.approval != null && op.approval === approval) approval = null
        if (offered?.id == op.id) offered = null
        publish(
            v.copy(
                pending = v.pending.filterNot { it.id == op.id },
                overlays = v.overlays.with(op, reversed = true),
                offer = v.offer.takeIf { it?.id != op.id },
                approval = v.approval.takeIf { approval != null },
                sending = v.sending + SendingAction(op.id, op.action),
            ),
        )
        return true
    }

    /** Under [lock]: an undo whose invocation never got an answer goes quietly; the reversal it applied goes with it. */
    private fun dropUndo(op: PendingInvocation) {
        val v = _view.value
        publish(v.copy(pending = v.pending.filterNot { it.id == op.id }))
    }

    /** Reads the values and takes them unless the device already holds newer ones. */
    private suspend fun reconcile(gen: Int, emitReconciled: Boolean) {
        val fetched = client.sessionState(person())
        lock.withLock {
            if (gen != generation || fetched !is Fetched.Ok) return
            val v = _view.value
            val held = v.confirmed
            if (held == null || fetched.value.revision >= held.revision) {
                publish(v.copy(confirmed = ConfirmedValues(fetched.value.revision, taken(fetched.value.values))))
            }
            if (emitReconciled) diagnostics.emit(AppEvent.ACTION_RECONCILED)
        }
    }

    /**
     * The answer's values the session scope declares as server-written, of their declared type and
     * bounds; the rest are dropped, value-free. With no session scope yet (no bundle is active) none
     * can be judged: none is kept and none is counted as dropped, and the shell reads them again
     * once a bundle is active.
     */
    private fun taken(values: Map<String, JsonPrimitive>): Map<String, JsonPrimitive> {
        val schema = sessionScope()?.schema ?: return emptyMap()
        val kept = values.filter { (path, value) ->
            val node = StatePaths.nodeAt(schema, path)
            node != null && StatePaths.writerOf(node) == Writer.SERVER && leafValid(node, value)
        }
        if (kept.size != values.size) diagnostics.emit(AppEvent.SESSION_VALUE_DROPPED, code = "STATE_UNDECLARED")
        return kept
    }

    /** Under [lock]: [next], with what surfaces read computed from it. */
    private fun publish(next: ActionView) {
        _view.value = next.copy(values = shown(next))
    }

    /** The confirmed values with the pending effects applied, in order; a number an effect touched is clamped to its scope's bounds. */
    private fun shown(v: ActionView): Map<String, JsonPrimitive> {
        val confirmed = v.confirmed ?: return emptyMap()
        val out = LinkedHashMap(confirmed.values)
        val adjusted = mutableSetOf<String>()
        for (op in v.pending) for (effect in op.session) {
            when (effect) {
                is SessionEffect.Adjust -> out[effect.path]?.let { held ->
                    add(held, effect.by)?.let { out[effect.path] = it; adjusted += effect.path }
                }
                is SessionEffect.Put -> if (effect.value == null) out.remove(effect.path) else out[effect.path] = effect.value
            }
        }
        val schema = sessionScope()?.schema
        for (path in adjusted) {
            val node = StatePaths.nodeAt(schema, path) ?: continue
            out[path] = clamp(out.getValue(path), bound(node, "minimum"), bound(node, "maximum"))
        }
        return out
    }

    private fun add(held: JsonPrimitive, by: Long): JsonPrimitive? {
        if (held.isString) return null
        return held.longOrNull?.let { JsonPrimitive(it + by) } ?: held.doubleOrNull?.let { JsonPrimitive(it + by) }
    }

    private fun bound(node: JsonObject, key: String): Double? = (node[key] as? JsonPrimitive)?.doubleOrNull

    private fun clamp(value: JsonPrimitive, min: Double?, max: Double?): JsonPrimitive {
        val number = value.doubleOrNull ?: return value
        return when {
            min != null && number < min -> whole(min, value)
            max != null && number > max -> whole(max, value)
            else -> value
        }
    }

    private fun whole(bound: Double, like: JsonPrimitive): JsonPrimitive = if (like.longOrNull != null) JsonPrimitive(bound.toLong()) else JsonPrimitive(bound)

    /** These overlays with [op]'s item effects applied, or taken back when [reversed]. */
    private fun Map<LoadList, ItemOverlay>.with(op: PendingInvocation, reversed: Boolean = false): Map<LoadList, ItemOverlay> {
        val position = op.position ?: return this
        val key = LoadList(op.loadId, op.action.list ?: return this)
        if (op.item.isEmpty()) return this
        var overlay = this[key] ?: ItemOverlay()
        for (effect in if (reversed) op.item.map { it.inverse() } else op.item) overlay = overlay.apply(position, effect)
        return if (overlay.isEmpty) this - key else this + (key to overlay)
    }

    private fun ItemOverlay.apply(position: Int, effect: ItemEffect): ItemOverlay = when (effect) {
        ItemEffect.Hide -> copy(hidden = hidden + position)
        ItemEffect.Show -> copy(hidden = hidden - position)
        is ItemEffect.SetField -> {
            val own = fields[position].orEmpty()
            if (own[effect.field] != effect.prior) {
                // A later invocation moved it; that one's own effect stands.
                this
            } else {
                val next = if (effect.value == null) own - effect.field else own + (effect.field to effect.value)
                copy(fields = if (next.isEmpty()) fields - position else fields + (position to next))
            }
        }
    }

    companion object {
        /** Failures with no answer: retried once with the same key, which the trust zone answers idempotently. */
        val RETRIED: Set<FailureCode> = setOf(FailureCode.DEADLINE, FailureCode.NETWORK, FailureCode.SERVER_ERROR)

        /** What a refusal code looks like (`action-invoke.schema.json`); anything else never reaches diagnostics. */
        val REFUSAL_CODE = Regex("^[A-Z][A-Z0-9_]{0,47}$")

        /**
         * A confirm's failures that are the trust zone's answer, or that nothing was sent: it did not
         * happen. Any other failure leaves the outcome unknown.
         */
        private val ANSWERED: Set<FailureCode> = setOf(
            FailureCode.REFUSED, FailureCode.HANDLE_INVALID, FailureCode.UNDO_UNAVAILABLE,
            FailureCode.UNAUTHORIZED, FailureCode.EGRESS_BLOCKED, FailureCode.NO_BACKEND, FailureCode.SIGN_IN_REQUIRED,
        )

        /** A ticket the trust zone voided: one more prepare, and a new Confirm from the person. */
        private val REPLACEABLE = setOf("CONFIRMATION_STALE", "CONFIRMATION_EXPIRED")

        /** A prepare's answer did not hold exactly the declared values. Also the trust zone's own code for it. */
        const val CONFIRMATION_VALUES = "CONFIRMATION_VALUES"

        /** A required argument was empty; nothing was sent. */
        const val ARGUMENT_REQUIRED = "ARGUMENT_REQUIRED"

        private val TICKET = Regex("^cf_[A-Za-z0-9_-]{16,64}$")
        private const val VALUE_LENGTH = 200

        /** `ik_` and 22 random URL-safe characters: opaque, derived from nothing. */
        fun idempotencyKey(): String {
            val bytes = ByteArray(16).also(::fillSecureRandom)
            return "ik_" + Base64UrlNoPadding.encode(bytes)
        }
    }
}

/** The sign-in the request was for is over, or there was none. */
private val FailureCode.nobody: Boolean get() = this == FailureCode.UNAUTHORIZED || this == FailureCode.SIGN_IN_REQUIRED
