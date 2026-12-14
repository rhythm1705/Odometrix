package app.odometrix.android.notifications

/**
 * Decision produced by [LiveUpdateCoalescer] for a telemetry update tick.
 */
enum class LiveUpdateAction {
    POST,
    CANCEL,
    SKIP,
}

/**
 * Pure, deterministic coalescer/throttler for live ongoing notifications.
 *
 * - Always emits [LiveUpdateAction.CANCEL] when no session is active (even after process restart
 *   when in-memory [lastModeKey] is null) so stale notifications never get stuck in the shade.
 * - Always emits [LiveUpdateAction.POST] immediately on mode transitions (start, charge<->drive).
 * - Deduplicates identical payload signatures and throttles rapid same-mode ticks within
 *   [minIntervalMs] so Android's system notification rate limiter never drops updates.
 */
class LiveUpdateCoalescer(
    private val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
) {
    private var lastModeKey: String? = null
    private var lastSignature: String? = null
    private var lastPostedAtMs: Long = Long.MIN_VALUE

    fun evaluate(
        modeKey: String?,
        signature: String?,
        nowMs: Long,
        forceImmediate: Boolean = false,
    ): LiveUpdateAction {
        if (modeKey == null) {
            lastModeKey = null
            lastSignature = null
            lastPostedAtMs = Long.MIN_VALUE
            return LiveUpdateAction.CANCEL
        }

        val modeChanged = modeKey != lastModeKey
        if (!forceImmediate && !modeChanged) {
            if (signature == lastSignature) return LiveUpdateAction.SKIP
            val elapsed = nowMs - lastPostedAtMs
            if (lastPostedAtMs != Long.MIN_VALUE && elapsed in 0 until minIntervalMs) {
                return LiveUpdateAction.SKIP
            }
        }

        lastModeKey = modeKey
        lastSignature = signature
        lastPostedAtMs = nowMs
        return LiveUpdateAction.POST
    }

    fun reset() {
        lastModeKey = null
        lastSignature = null
        lastPostedAtMs = Long.MIN_VALUE
    }

    companion object {
        const val DEFAULT_MIN_INTERVAL_MS = 4_000L
    }
}

/**
 * Pure coalescer/throttler for home screen Glance widget pushes so rapid foreground WebSocket
 * ticks do not exhaust AppWidgetManager update quotas while critical state transitions
 * (charging/driving start or stop, lock state changes) flush immediately.
 */
class WidgetPublishThrottler(
    private val minIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
) {
    private var lastContentSignature: String? = null
    private var lastStateSignature: String? = null
    private var lastPublishedAtMs: Long = Long.MIN_VALUE

    fun shouldPublish(
        contentSignature: String,
        stateSignature: String,
        nowMs: Long,
        forceImmediate: Boolean = false,
    ): Boolean {
        val stateChanged = stateSignature != lastStateSignature
        if (!forceImmediate && !stateChanged) {
            if (contentSignature == lastContentSignature) return false
            val elapsed = nowMs - lastPublishedAtMs
            if (lastPublishedAtMs != Long.MIN_VALUE && elapsed in 0 until minIntervalMs) {
                return false
            }
        }
        lastContentSignature = contentSignature
        lastStateSignature = stateSignature
        lastPublishedAtMs = nowMs
        return true
    }

    fun reset() {
        lastContentSignature = null
        lastStateSignature = null
        lastPublishedAtMs = Long.MIN_VALUE
    }

    companion object {
        const val DEFAULT_MIN_INTERVAL_MS = 3_000L
    }
}
