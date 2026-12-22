package io.github.pringless01.ailesaglik

import com.google.common.truth.Truth.assertThat
import io.github.pringless01.ailesaglik.sync.SyncCursor
import org.junit.Test

class SyncCursorTest {

    private val now = 1_800_000_000L

    @Test
    fun advancesToNewerEvent() {
        assertThat(SyncCursor.advance(now - 600, now - 60, now)).isEqualTo(now - 60)
    }

    @Test
    fun neverMovesBackwards() {
        assertThat(SyncCursor.advance(now - 60, now - 600, now)).isEqualTo(now - 60)
    }

    @Test
    fun farFutureEventIsCappedAtClockPlusTolerance() {
        val forged = now + 10L * 365 * 24 * 3600
        assertThat(SyncCursor.advance(now - 60, forged, now))
            .isEqualTo(now + SyncCursor.CLOCK_SKEW_TOLERANCE_SEC)
    }

    @Test
    fun smallClockSkewIsAccepted() {
        assertThat(SyncCursor.advance(0L, now + 30, now)).isEqualTo(now + 30)
    }

    @Test
    fun plausibleCreatedAtRejectsFutureAndZero() {
        assertThat(SyncCursor.isPlausibleCreatedAt(now, now)).isTrue()
        assertThat(SyncCursor.isPlausibleCreatedAt(0L, now)).isFalse()
        assertThat(SyncCursor.isPlausibleCreatedAt(now + 3600, now)).isFalse()
    }
}
