package com.anterago.minttea.domain

import com.anterago.minttea.data.local.HabitFrequency
import java.time.DayOfWeek
import java.time.LocalDate

/** حساب أيام العادات والستريك. دوال نقية قابلة للاختبار. */
object HabitLogic {
    const val ALL_DAYS_MASK = 0x7F

    fun dayBit(day: DayOfWeek): Int = 1 shl (day.value - 1) // الاثنين = 1 → البت 0

    fun dayBitForEpochDay(epochDay: Long): Int =
        dayBit(LocalDate.ofEpochDay(epochDay).dayOfWeek)

    fun maskOf(days: Set<DayOfWeek>): Int = days.fold(0) { acc, d -> acc or dayBit(d) }

    fun isScheduled(frequency: HabitFrequency, daysOfWeek: Int, date: LocalDate): Boolean =
        when (frequency) {
            HabitFrequency.DAILY -> true
            HabitFrequency.WEEKLY -> (daysOfWeek and ALL_DAYS_MASK and dayBit(date.dayOfWeek)) != 0
        }

    /** الستريك الحالي: يوم اليوم يُحسب إن أُنجز، وإن لم يُنجز بعد لا يُقطع حتى نهاية اليوم. */
    fun currentStreak(loggedDays: Set<Long>, today: LocalDate, scheduled: (LocalDate) -> Boolean): Int {
        var day = today
        if (scheduled(day) && day.toEpochDay() !in loggedDays) day = day.minusDays(1)
        var streak = 0
        var guard = 0
        while (guard++ < 3660) {
            if (scheduled(day)) {
                if (day.toEpochDay() in loggedDays) streak++ else break
            }
            day = day.minusDays(1)
        }
        return streak
    }

    /** أطول سلسلة إنجاز خلال الفترة من [from] إلى [today]. */
    fun longestStreak(
        loggedDays: Set<Long>,
        from: LocalDate,
        today: LocalDate,
        scheduled: (LocalDate) -> Boolean,
    ): Int {
        if (loggedDays.isEmpty() || from.isAfter(today)) return 0
        var best = 0
        var run = 0
        var day = from
        var guard = 0
        while (!day.isAfter(today) && guard++ < 36600) {
            if (scheduled(day)) {
                if (day.toEpochDay() in loggedDays) {
                    run++
                    if (run > best) best = run
                } else {
                    run = 0
                }
            }
            day = day.plusDays(1)
        }
        return best
    }

    /** نسبة الإنجاز خلال آخر [days] يومًا مجدولًا. */
    fun completionRate(loggedDays: Set<Long>, today: LocalDate, days: Int, scheduled: (LocalDate) -> Boolean): Int {
        var total = 0
        var done = 0
        for (i in 0 until days) {
            val d = today.minusDays(i.toLong())
            if (scheduled(d)) {
                total++
                if (d.toEpochDay() in loggedDays) done++
            }
        }
        return if (total == 0) 0 else done * 100 / total
    }
}
