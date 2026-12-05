package com.orchel.core.transport

/** iOS's ledger: the call-level steps [RecordedExchange] records around Swift's stack. */
actual class EgressLedger actual constructor(capacity: Int) {
    private val events = EgressEvents(capacity)

    actual val snapshot: List<EgressEvent> get() = events.snapshot

    actual fun calls(): List<EgressEvent> = events.calls()

    actual fun authorities(): Set<String> = events.authorities()

    actual fun clear() = events.clear()

    actual fun record(event: EgressEvent) = events.record(event)
}
