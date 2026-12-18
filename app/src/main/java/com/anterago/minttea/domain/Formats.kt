package com.anterago.minttea.domain

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** تنسيق عربي ثابت للتواريخ والأوقات (أرقام لاتينية لتفادي اختلاف الأجهزة). */
object Formats {
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    private val weekdayNames = arrayOf(
        "الاثنين", "الثلاثاء", "الأربعاء", "الخميس", "الجمعة", "السبت", "الأحد",
    )
    private val monthNames = arrayOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر",
    )

    fun weekdayAr(day: DayOfWeek): String = weekdayNames[day.value - 1]
    fun monthAr(month: Int): String = monthNames[(month - 1).coerceIn(0, 11)]

    fun dateAr(date: LocalDate): String = "${weekdayAr(date.dayOfWeek)} ${date.dayOfMonth} ${monthAr(date.monthValue)}"
    fun shortDateAr(date: LocalDate): String = "${date.dayOfMonth} ${monthAr(date.monthValue)}"
    fun timeAr(time: LocalTime): String = time.format(timeFmt)

    fun toLocalDate(millis: Long, zone: ZoneId): LocalDate =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

    fun toLocalDateTime(millis: Long, zone: ZoneId): LocalDateTime =
        Instant.ofEpochMilli(millis).atZone(zone).toLocalDateTime()

    fun toMillis(date: LocalDate, time: LocalTime, zone: ZoneId): Long =
        date.atTime(time).atZone(zone).toInstant().toEpochMilli()

    fun toMillis(dateTime: LocalDateTime, zone: ZoneId): Long =
        dateTime.atZone(zone).toInstant().toEpochMilli()

    /** 90 → "ساعة و30 د"، 45 → "45 د". */
    fun durationAr(minutes: Int): String {
        if (minutes <= 0) return "0 د"
        val h = minutes / 60
        val m = minutes % 60
        return when {
            h == 0 -> "$m د"
            m == 0 -> "$h س"
            else -> "$h س و$m د"
        }
    }
}
