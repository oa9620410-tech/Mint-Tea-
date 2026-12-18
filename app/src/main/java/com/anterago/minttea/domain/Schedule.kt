package com.anterago.minttea.domain

/** فحص تعارض المواعيد واقتراح أوقات بديلة. دوال نقية بلا اعتماد على أندرويد. */
data class ScheduleItem(
    val id: String,
    val startAt: Long,
    val endAt: Long,
    val title: String = "",
)

object Schedule {
    const val MINUTE_MS = 60_000L
    const val DAY_MS = 24 * 60 * MINUTE_MS

    /** وقت النهاية المحسوب تلقائيًا من وقت البداية والمدة المتوقعة. */
    fun endAt(startAt: Long?, plannedMinutes: Int?): Long? {
        if (startAt == null) return null
        val minutes = plannedMinutes ?: return null
        if (minutes <= 0) return null
        return startAt + minutes * MINUTE_MS
    }

    fun overlaps(aStart: Long, aEnd: Long, bStart: Long, bEnd: Long): Boolean =
        aStart < bEnd && bStart < aEnd

    fun findConflicts(candidate: ScheduleItem, others: List<ScheduleItem>): List<ScheduleItem> {
        if (candidate.endAt <= candidate.startAt) return emptyList()
        return others
            .filter { it.id != candidate.id && it.endAt > it.startAt }
            .filter { overlaps(candidate.startAt, candidate.endAt, it.startAt, it.endAt) }
            .sortedBy { it.startAt }
    }

    /**
     * أقرب أوقات بديلة متاحة بعد [desiredStart]. يفحص بخطوة 15 دقيقة حتى [searchDays] أيام.
     * يعيد قائمة أوقات بداية بالملي ثانية.
     */
    fun suggestSlots(
        desiredStart: Long,
        durationMinutes: Int,
        others: List<ScheduleItem>,
        count: Int = 3,
        stepMinutes: Int = 15,
        searchDays: Int = 14,
    ): List<Long> {
        if (durationMinutes <= 0 || count <= 0) return emptyList()
        val durationMs = durationMinutes * MINUTE_MS
        val stepMs = stepMinutes.coerceAtLeast(5) * MINUTE_MS
        val limit = desiredStart + searchDays * DAY_MS
        val busy = others.filter { it.endAt > it.startAt }.sortedBy { it.startAt }
        val result = mutableListOf<Long>()
        var cursor = desiredStart
        while (cursor < limit && result.size < count) {
            val candidate = ScheduleItem("candidate", cursor, cursor + durationMs)
            if (findConflicts(candidate, busy).isEmpty()) {
                result += cursor
                // اقتراحات متباعدة بما يكفي حتى تكون بدائل حقيقية.
                cursor += maxOf(durationMs, stepMs, 30 * MINUTE_MS)
            } else {
                cursor += stepMs
            }
        }
        return result
    }
}
