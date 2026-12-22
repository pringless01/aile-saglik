package io.github.pringless01.ailesaglik.sync

/**
 * Pure rules for the incremental sync cursor (`lastSyncEpochSec`) used as the relay `since` filter.
 *
 * The cursor must only advance on events we could actually decrypt, and never past the local clock
 * (plus a small skew tolerance). Otherwise anyone who observes a circle's public topic tag could
 * publish a far-future event and permanently push the cursor forward, hiding real measurements.
 */
object SyncCursor {
    const val CLOCK_SKEW_TOLERANCE_SEC = 300L

    fun advance(currentCursorSec: Long, eventCreatedAtSec: Long, nowSec: Long): Long {
        val capped = minOf(eventCreatedAtSec, nowSec + CLOCK_SKEW_TOLERANCE_SEC)
        return maxOf(currentCursorSec, capped)
    }

    fun isPlausibleCreatedAt(eventCreatedAtSec: Long, nowSec: Long): Boolean =
        eventCreatedAtSec in 1L..(nowSec + CLOCK_SKEW_TOLERANCE_SEC)
}
