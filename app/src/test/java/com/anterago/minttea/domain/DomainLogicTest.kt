package com.anterago.minttea.domain

import com.anterago.minttea.data.local.HabitFrequency
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

class DomainLogicTest {

    // ------------------------------------------------------------ Recurrence

    @Test fun dailyEveryTwoDays() {
        val rule = RecurrenceRule.parse("FREQ=DAILY;INTERVAL=2")!!
        val anchor = LocalDate.of(2026, 12, 17)
        assertEquals(LocalDate.of(2026, 12, 19), rule.nextDate(anchor))
        assertEquals(LocalDate.of(2026, 12, 21), rule.nextDate(anchor, LocalDate.of(2026, 12, 19)))
    }

    @Test fun weeklyByDay() {
        // 17 ديسمبر 2026 = الخميس
        val rule = RecurrenceRule.parse("FREQ=WEEKLY;INTERVAL=1;BYDAY=MO,WE,FR")!!
        val anchor = LocalDate.of(2026, 12, 17)
        assertEquals(LocalDate.of(2026, 12, 18), rule.nextDate(anchor)) // الجمعة
        assertEquals(LocalDate.of(2026, 12, 21), rule.nextDate(anchor, LocalDate.of(2026, 12, 18))) // الاثنين
        assertEquals(LocalDate.of(2026, 12, 23), rule.nextDate(anchor, LocalDate.of(2026, 12, 21))) // الأربعاء
    }

    @Test fun weeklyEveryTwoWeeks() {
        // 5 يناير 2026 = الاثنين
        val rule = RecurrenceRule(RecurFreq.WEEKLY, 2, setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY))
        val anchor = LocalDate.of(2026, 1, 5)
        assertEquals(LocalDate.of(2026, 1, 7), rule.nextDate(anchor))
        // بعد الأربعاء 7 يناير: الأسبوع التالي مستبعد (فردي)، ثم الاثنين 19 يناير
        assertEquals(LocalDate.of(2026, 1, 19), rule.nextDate(anchor, LocalDate.of(2026, 1, 7)))
    }

    @Test fun weeklyWithoutByDayUsesAnchorWeekday() {
        val rule = RecurrenceRule.parse("FREQ=WEEKLY;INTERVAL=1")!!
        val anchor = LocalDate.of(2026, 12, 17) // خميس
        assertEquals(LocalDate.of(2026, 12, 24), rule.nextDate(anchor))
    }

    @Test fun monthlyAnchorDay31ClampsToShortMonthsAndKeepsAnchor() {
        val rule = RecurrenceRule.parse("FREQ=MONTHLY;INTERVAL=1")!!
        val anchor = LocalDate.of(2026, 1, 31)
        assertEquals(LocalDate.of(2026, 2, 28), rule.nextDate(anchor))
        assertEquals(LocalDate.of(2026, 3, 31), rule.nextDate(anchor, LocalDate.of(2026, 2, 28)))
        assertEquals(LocalDate.of(2026, 4, 30), rule.nextDate(anchor, LocalDate.of(2026, 3, 31)))
    }

    @Test fun parseAndFormatRoundTrip() {
        val original = RecurrenceRule(RecurFreq.WEEKLY, 2, setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY))
        val raw = original.toRuleString()
        assertEquals("FREQ=WEEKLY;INTERVAL=2;BYDAY=MO,FR", raw)
        assertEquals(original, RecurrenceRule.parse(raw))
        assertNull(RecurrenceRule.parse(null))
        assertNull(RecurrenceRule.parse(""))
        assertNull(RecurrenceRule.parse("FREQ=NOPE"))
        assertNull(RecurrenceRule.parse("INTERVAL=2"))
    }

    @Test fun nextOccurrenceKeepsTimeOfDay() {
        val rule = RecurrenceRule(RecurFreq.DAILY)
        val next = rule.nextOccurrence(
            anchor = LocalDate.of(2026, 12, 17),
            after = LocalDate.of(2026, 12, 17),
            time = LocalTime.of(9, 30),
        )!!
        assertEquals("2026-12-18T09:30", next.toString())
    }

    @Test fun describeArabic() {
        assertEquals("كل يوم", RecurrenceRule(RecurFreq.DAILY, 1).describe())
        assertEquals("كل 3 أيام", RecurrenceRule(RecurFreq.DAILY, 3).describe())
        assertEquals("كل شهر", RecurrenceRule(RecurFreq.MONTHLY, 1).describe())
        assertTrue(RecurrenceRule(RecurFreq.WEEKLY, 1, setOf(DayOfWeek.MONDAY)).describe().contains("الاثنين"))
    }

    // -------------------------------------------------------------- Schedule

    @Test fun endTimeComputedFromStartAndDuration() {
        val start = 1_000_000L
        assertEquals(start + 30 * 60_000L, Schedule.endAt(start, 30))
        assertNull(Schedule.endAt(null, 30))
        assertNull(Schedule.endAt(start, null))
        assertNull(Schedule.endAt(start, 0))
    }

    private fun hm(hour: Int, minute: Int = 0): Long = (hour * 60L + minute) * 60_000L

    @Test fun conflictDetection() {
        val busy = ScheduleItem("a", hm(9), hm(10))
        val overlapping = ScheduleItem("b", hm(9, 30), hm(10, 30))
        val touching = ScheduleItem("c", hm(10), hm(11))
        assertEquals(listOf(busy), Schedule.findConflicts(overlapping, listOf(busy)))
        assertTrue(Schedule.findConflicts(touching, listOf(busy)).isEmpty())
        // المهمة لا تتعارض مع نفسها
        assertTrue(Schedule.findConflicts(busy, listOf(busy)).isEmpty())
    }

    @Test fun suggestSlotsSkipsBusyTimes() {
        val busy = ScheduleItem("a", hm(9), hm(10))
        val slots = Schedule.suggestSlots(
            desiredStart = hm(9),
            durationMinutes = 30,
            others = listOf(busy),
            count = 3,
        )
        assertEquals(listOf(hm(10), hm(10, 30), hm(11)), slots)
    }

    @Test fun suggestSlotsEmptyForZeroDuration() {
        assertTrue(Schedule.suggestSlots(0L, 0, emptyList()).isEmpty())
    }

    // ------------------------------------------------------------ HabitLogic

    @Test fun dailyCurrentStreak() {
        val today = LocalDate.of(2026, 12, 17)
        val scheduled: (LocalDate) -> Boolean = { true }
        val logged = setOf(15L, 16L, 17L).map { LocalDate.of(2026, 12, it.toInt()).toEpochDay() }.toSet()
        assertEquals(3, HabitLogic.currentStreak(logged, today, scheduled))
        // اليوم لم يُسجّل بعد: لا يُقطع الستريك
        assertEquals(2, HabitLogic.currentStreak(logged - today.toEpochDay(), today, scheduled))
        // يوم أمس مفقود: ينقطع
        val missed = setOf(14L, 15L, 17L).map { LocalDate.of(2026, 12, it.toInt()).toEpochDay() }.toSet()
        assertEquals(1, HabitLogic.currentStreak(missed, today, scheduled))
    }

    @Test fun weeklyCurrentStreakCountsOnlyScheduledDays() {
        // 14 ديسمبر 2026 اثنين، 16 أربعاء، 18 جمعة، 19 سبت
        val days = setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY, DayOfWeek.FRIDAY)
        val mask = HabitLogic.maskOf(days)
        val scheduled: (LocalDate) -> Boolean = { HabitLogic.isScheduled(HabitFrequency.WEEKLY, mask, it) }
        val logged = setOf(14, 16, 18).map { LocalDate.of(2026, 12, it).toEpochDay() }.toSet()
        // اليوم السبت غير مجدول: الستريك 3
        assertEquals(3, HabitLogic.currentStreak(logged, LocalDate.of(2026, 12, 19), scheduled))
        // اليوم الجمعة وقد سُجّل: 3
        assertEquals(3, HabitLogic.currentStreak(logged, LocalDate.of(2026, 12, 18), scheduled))
        // اليوم الجمعة ولم يُسجّل بعد (18 غير موجود): 2
        assertEquals(2, HabitLogic.currentStreak(logged - LocalDate.of(2026, 12, 18).toEpochDay(), LocalDate.of(2026, 12, 18), scheduled))
    }

    @Test fun longestStreakAndCompletionRate() {
        val from = LocalDate.of(2026, 12, 10)
        val today = LocalDate.of(2026, 12, 17)
        val logged = setOf(10, 11, 12, 15, 16, 17).map { LocalDate.of(2026, 12, it).toEpochDay() }.toSet()
        assertEquals(3, HabitLogic.longestStreak(logged, from, today) { true })
        assertEquals(3, HabitLogic.currentStreak(logged, today) { true })
        assertEquals(6 * 100 / 8, HabitLogic.completionRate(logged, today, 8) { true })
        assertFalse(HabitLogic.isScheduled(HabitFrequency.WEEKLY, 0, today))
    }
}
