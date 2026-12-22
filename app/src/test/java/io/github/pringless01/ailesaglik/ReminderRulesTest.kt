package io.github.pringless01.ailesaglik

import com.google.common.truth.Truth.assertThat
import io.github.pringless01.ailesaglik.reminder.ReminderRules
import io.github.pringless01.ailesaglik.reminder.ReminderRules.MemberReading
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class ReminderRulesTest {

    private val tz: TimeZone = TimeZone.getTimeZone("Europe/Istanbul")

    private fun at(day: Int, hour: Int, minute: Int = 0): Long =
        Calendar.getInstance(tz).apply {
            clear()
            set(2026, Calendar.DECEMBER, day, hour, minute, 0)
        }.timeInMillis

    @Test
    fun nextTriggerLaterToday() {
        assertThat(ReminderRules.nextTriggerMillis(at(22, 7), 9 * 60, tz)).isEqualTo(at(22, 9))
    }

    @Test
    fun nextTriggerTomorrowWhenPassed() {
        assertThat(ReminderRules.nextTriggerMillis(at(22, 9), 9 * 60, tz)).isEqualTo(at(23, 9))
        assertThat(ReminderRules.nextTriggerMillis(at(22, 21), 20 * 60 + 30, tz)).isEqualTo(at(23, 20, 30))
    }

    @Test
    fun skipsReminderAfterRecentMeasurement() {
        val now = at(22, 9)
        assertThat(ReminderRules.shouldSkipReminder(at(22, 8), now)).isTrue()
        assertThat(ReminderRules.shouldSkipReminder(at(22, 5), now)).isFalse()
        assertThat(ReminderRules.shouldSkipReminder(null, now)).isFalse()
    }

    private fun regularMother(vararg days: Int) = days.map { MemberReading("mom", "Annem", at(it, 9)) }

    @Test
    fun alertsWhenRegularMemberMissedToday() {
        val readings = regularMother(15, 16, 17, 18, 19, 20, 21)
        val missed = ReminderRules.findMissedMembers(readings, "me", at(22, 20, 15), emptySet(), tz)
        assertThat(missed.map { it.authorName }).containsExactly("Annem")
    }

    @Test
    fun noAlertBeforeEvening() {
        val readings = regularMother(15, 16, 17, 18, 19, 20, 21)
        assertThat(ReminderRules.findMissedMembers(readings, "me", at(22, 19, 59), emptySet(), tz)).isEmpty()
    }

    @Test
    fun noAlertWhenMeasuredToday() {
        val readings = regularMother(18, 19, 20, 21) + MemberReading("mom", "Annem", at(22, 8))
        assertThat(ReminderRules.findMissedMembers(readings, "me", at(22, 21), emptySet(), tz)).isEmpty()
    }

    @Test
    fun noAlertForIrregularMember() {
        val readings = regularMother(16, 19, 21)
        assertThat(ReminderRules.findMissedMembers(readings, "me", at(22, 21), emptySet(), tz)).isEmpty()
    }

    @Test
    fun noAlertForMyselfOrTwiceADay() {
        val mine = (15..21).map { MemberReading("me", "Ben", at(it, 9)) }
        assertThat(ReminderRules.findMissedMembers(mine, "me", at(22, 21), emptySet(), tz)).isEmpty()

        val readings = regularMother(15, 16, 17, 18, 19, 20, 21)
        val first = ReminderRules.findMissedMembers(readings, "me", at(22, 20, 15), emptySet(), tz)
        val again = ReminderRules.findMissedMembers(
            readings, "me", at(22, 22), first.map { it.dedupeKey }.toSet(), tz
        )
        assertThat(again).isEmpty()
    }
}
