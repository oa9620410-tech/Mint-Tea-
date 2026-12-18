package com.anterago.minttea.domain

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

enum class RecurFreq { DAILY, WEEKLY, MONTHLY }

/**
 * قاعدة تكرار المهام. الصيغة النصية المخزّنة: FREQ=DAILY;INTERVAL=1;BYDAY=MO,WE
 * BYDAY يُستخدم مع WEEKLY فقط. التاريخ المرجعي (anchor) يُحفظ في المهمة نفسها.
 */
data class RecurrenceRule(
    val freq: RecurFreq,
    val interval: Int = 1,
    val byDay: Set<DayOfWeek> = emptySet(),
) {
    fun toRuleString(): String {
        val parts = mutableListOf("FREQ=${freq.name}", "INTERVAL=${interval.coerceAtLeast(1)}")
        if (freq == RecurFreq.WEEKLY && byDay.isNotEmpty()) {
            parts += "BYDAY=" + byDay.sortedBy { it.value }.joinToString(",") { code(it) }
        }
        return parts.joinToString(";")
    }

    /** هل التاريخ يوم تكرار بالنظر إلى التاريخ المرجعي؟ */
    fun matches(date: LocalDate, anchor: LocalDate): Boolean {
        if (!date.isAfter(anchor)) return false
        val step = interval.coerceAtLeast(1).toLong()
        return when (freq) {
            RecurFreq.DAILY -> ChronoUnit.DAYS.between(anchor, date) % step == 0L
            RecurFreq.WEEKLY -> {
                val days = byDay.ifEmpty { setOf(anchor.dayOfWeek) }
                val deltaWeeks = weekIndex(date) - weekIndex(anchor)
                date.dayOfWeek in days && deltaWeeks >= 0 && deltaWeeks % step == 0L
            }
            RecurFreq.MONTHLY -> {
                val months = ChronoUnit.MONTHS.between(anchor.withDayOfMonth(1), date.withDayOfMonth(1))
                months > 0 && months % step == 0L &&
                    date.dayOfMonth == anchor.dayOfMonth.coerceAtMost(date.lengthOfMonth())
            }
        }
    }

    /** أول يوم تكرار بعد [after] (وإلا بعد anchor). null إن لم يوجد خلال 5 سنوات. */
    fun nextDate(anchor: LocalDate, after: LocalDate = anchor): LocalDate? {
        var day = after.plusDays(1)
        val limit = after.plusDays(366L * 5)
        while (!day.isAfter(limit)) {
            if (matches(day, anchor)) return day
            day = day.plusDays(1)
        }
        return null
    }

    fun nextOccurrence(anchor: LocalDate, after: LocalDate, time: LocalTime): LocalDateTime? =
        nextDate(anchor, after)?.let { LocalDateTime.of(it, time) }

    fun describe(): String {
        val n = interval.coerceAtLeast(1)
        return when (freq) {
            RecurFreq.DAILY -> if (n == 1) "كل يوم" else "كل $n أيام"
            RecurFreq.WEEKLY -> {
                val base = if (n == 1) "كل أسبوع" else "كل $n أسابيع"
                if (byDay.isEmpty()) base
                else base + " — " + byDay.sortedBy { it.value }.joinToString("، ") { arabicDay(it) }
            }
            RecurFreq.MONTHLY -> if (n == 1) "كل شهر" else "كل $n أشهر"
        }
    }

    companion object {
        private fun weekIndex(date: LocalDate): Long {
            val monday = date.with(java.time.temporal.TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            return Math.floorDiv(monday.toEpochDay(), 7L)
        }

        private fun code(day: DayOfWeek): String = when (day) {
            DayOfWeek.MONDAY -> "MO"
            DayOfWeek.TUESDAY -> "TU"
            DayOfWeek.WEDNESDAY -> "WE"
            DayOfWeek.THURSDAY -> "TH"
            DayOfWeek.FRIDAY -> "FR"
            DayOfWeek.SATURDAY -> "SA"
            DayOfWeek.SUNDAY -> "SU"
        }

        private fun arabicDay(day: DayOfWeek): String = when (day) {
            DayOfWeek.MONDAY -> "الاثنين"
            DayOfWeek.TUESDAY -> "الثلاثاء"
            DayOfWeek.WEDNESDAY -> "الأربعاء"
            DayOfWeek.THURSDAY -> "الخميس"
            DayOfWeek.FRIDAY -> "الجمعة"
            DayOfWeek.SATURDAY -> "السبت"
            DayOfWeek.SUNDAY -> "الأحد"
        }

        fun parse(raw: String?): RecurrenceRule? {
            if (raw.isNullOrBlank()) return null
            val parts = raw.split(';').mapNotNull { part ->
                val idx = part.indexOf('=')
                if (idx <= 0) null else part.substring(0, idx).trim().uppercase() to part.substring(idx + 1).trim().uppercase()
            }.toMap()
            val freq = when (parts["FREQ"]) {
                "DAILY" -> RecurFreq.DAILY
                "WEEKLY" -> RecurFreq.WEEKLY
                "MONTHLY" -> RecurFreq.MONTHLY
                else -> return null
            }
            val interval = parts["INTERVAL"]?.toIntOrNull()?.coerceIn(1, 999) ?: 1
            val byDay = parts["BYDAY"]?.split(',')?.mapNotNull { token ->
                when (token.trim()) {
                    "MO" -> DayOfWeek.MONDAY
                    "TU" -> DayOfWeek.TUESDAY
                    "WE" -> DayOfWeek.WEDNESDAY
                    "TH" -> DayOfWeek.THURSDAY
                    "FR" -> DayOfWeek.FRIDAY
                    "SA" -> DayOfWeek.SATURDAY
                    "SU" -> DayOfWeek.SUNDAY
                    else -> null
                }
            }?.toSet() ?: emptySet()
            return RecurrenceRule(freq, interval, byDay)
        }
    }
}
