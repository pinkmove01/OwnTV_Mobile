package tv.own.owntv.mobile.hud

/**
 * Custom 버전26: the flicker guard ("한번씩 꺼졌다 들어왔다 하네") in front of the overlay.
 *
 * One missed poll — a Wi-Fi hiccup, a timeout, an HTML error page — must never blank the route
 * line. The guard therefore:
 *  - remembers the last live `active == true` snapshot and keeps showing it for a generous
 *    [graceWindowMs] (20 s) while polls fail or time out;
 *  - drops back to the idle clock only after [inactiveDropCount] (2) `active == false` answers in
 *    a row, so a single transitional/empty tree from DroidPod does not flash the clock;
 *  - treats a payload whose `updated_at_ms` is older than [MiniHudContract.FRESH_WINDOW_MS] the same
 *    as a missed poll (the phone may still be alive while its navigation feed froze).
 *
 * Plain Kotlin, no Android imports: the service feeds it every poll result and renders whatever it
 * returns (null / inactive → the small quiet clock, or hidden when the user chose to hide it).
 */
class MiniHudStabilizer(
    private val graceWindowMs: Long = MiniHudContract.GRACE_WINDOW_MS,
    private val inactiveDropCount: Int = MiniHudContract.INACTIVE_DROP_COUNT,
) {
    private var held: HudSnapshot? = null
    private var heldAtMs: Long = 0L
    private var consecutiveInactive: Int = 0

    /** The snapshot currently being held (for tests / diagnostics). */
    val heldSnapshot: HudSnapshot? get() = held

    /**
     * Feed one poll result ([snapshot] is null when the HTTP call failed or the body was invalid)
     * and get the snapshot the HUD should show now: a snapshot to display, or null for idle.
     */
    fun onPoll(snapshot: HudSnapshot?, nowMs: Long): HudSnapshot? {
        // A live, fresh active reading is the new truth.
        if (snapshot != null && snapshot.active && MiniHudContract.isFresh(snapshot, nowMs)) {
            held = snapshot
            heldAtMs = nowMs
            consecutiveInactive = 0
            return snapshot
        }

        // No usable reading this tick: a failed poll (null) or an active flag whose payload is stale.
        if (snapshot == null || snapshot.active) {
            return holdOrDrop(nowMs) ?: null
        }

        // A real `active == false` answer: only drop after enough of them in a row.
        consecutiveInactive++
        if (consecutiveInactive >= inactiveDropCount) {
            clear()
            return snapshot
        }
        // The first inactive answer — keep the route line while the grace window allows.
        return holdOrDrop(nowMs) ?: snapshot
    }

    /** Clears the held state (e.g. when the overlay service restarts). */
    fun clear() {
        held = null
        heldAtMs = 0L
        consecutiveInactive = 0
    }

    /** The held snapshot while it is still inside the grace window, else null (and the hold is dropped). */
    private fun holdOrDrop(nowMs: Long): HudSnapshot? {
        val h = held ?: return null
        if (nowMs - heldAtMs <= graceWindowMs) return h
        clear()
        return null
    }
}
