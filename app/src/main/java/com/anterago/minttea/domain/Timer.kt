package com.anterago.minttea.domain

data class TimerState(
    val active: Boolean = false,
    val startedAtWall: Long = 0L,
    val startedAtElapsed: Long = 0L,
    val durationMs: Long = 0L,
) {
    fun remainingMs(nowElapsed: Long, nowWall: Long): Long {
        if (!active) return 0L
        // elapsedRealtime يرجع إلى الصفر بعد إعادة التشغيل: عندها استخدم ساعة الحائط.
        val elapsed = if (nowElapsed >= startedAtElapsed) {
            nowElapsed - startedAtElapsed
        } else {
            nowWall - startedAtWall
        }
        return (durationMs - elapsed).coerceAtLeast(0L)
    }
}
