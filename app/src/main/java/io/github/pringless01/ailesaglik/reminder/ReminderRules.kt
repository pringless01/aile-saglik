// SPDX-License-Identifier: MIT — Copyright (c) 2026 Musa Su
package io.github.pringless01.ailesaglik.reminder

import java.util.Calendar
import java.util.TimeZone

/** Pure scheduling and "missed measurement" rules (JVM unit-testable, no Android APIs). */
object ReminderRules {

    const val DEFAULT_MORNING_MINUTE = 9 * 60
    const val DEFAULT_EVENING_MINUTE = 20 * 60

    /** A reminder is skipped if the user already measured this recently. */
    const val RECENT_MEASUREMENT_SKIP_MS = 3L * 60 * 60 * 1000

    /** Family "no measurement today" alerts are only evaluated from this local hour on. */
    const val MISSED_ALERT_FROM_HOUR = 20

    /** A member counts as a regular measurer after measuring on this many of the previous 7 days. */
    const val REGULAR_DAYS_THRESHOLD = 4

    private const val DAY_MS = 24L * 60 * 60 * 1000

    fun nextTriggerMillis(nowMillis: Long, minuteOfDay: Int, timeZone: TimeZone = TimeZone.getDefault()): Long {
        val minute = minuteOfDay.coerceIn(0, 24 * 60 - 1)
        val cal = Calendar.getInstance(timeZone).apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, minute / 60)
            set(Calendar.MINUTE, minute % 60)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (cal.timeInMillis <= nowMillis) cal.add(Calendar.DAY_OF_YEAR, 1)
        return cal.timeInMillis
    }

    fun shouldSkipReminder(lastOwnMeasurementMillis: Long?, nowMillis: Long): Boolean =
        lastOwnMeasurementMillis != null && nowMillis - lastOwnMeasurementMillis in 0..RECENT_MEASUREMENT_SKIP_MS

    /** Local calendar day index (days since epoch in [timeZone]), DST-safe. */
    fun localDay(millis: Long, timeZone: TimeZone = TimeZone.getDefault()): Long =
        Math.floorDiv(millis + timeZone.getOffset(millis), DAY_MS)

    data class MemberReading(val authorPubKey: String, val authorName: String, val timestampMillis: Long)

    data class MissedMember(val authorPubKey: String, val authorName: String, val dedupeKey: String)

    /**
     * Members (other than me) who measured on at least [REGULAR_DAYS_THRESHOLD] of the previous 7
     * days but have no reading today, once it is [MISSED_ALERT_FROM_HOUR]:00 or later.
     * Members already alerted today (by `dedupeKey`) are excluded.
     */
    fun findMissedMembers(
        readings: List<MemberReading>,
        myPubKey: String,
        nowMillis: Long,
        alreadyNotified: Set<String>,
        timeZone: TimeZone = TimeZone.getDefault()
    ): List<MissedMember> {
        val hour = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }.get(Calendar.HOUR_OF_DAY)
        if (hour < MISSED_ALERT_FROM_HOUR) return emptyList()

        val today = localDay(nowMillis, timeZone)
        return readings
            .filter { it.authorPubKey.isNotBlank() && it.authorPubKey != myPubKey }
            .groupBy { it.authorPubKey }
            .mapNotNull { (pubKey, items) ->
                val days = items.map { localDay(it.timestampMillis, timeZone) }.toSet()
                if (today in days) return@mapNotNull null
                val regularDays = (1..7).count { (today - it) in days }
                if (regularDays < REGULAR_DAYS_THRESHOLD) return@mapNotNull null
                val key = "$pubKey|$today"
                if (key in alreadyNotified) return@mapNotNull null
                val name = items.maxBy { it.timestampMillis }.authorName
                MissedMember(pubKey, name, key)
            }
    }
}
