package dev.lyaxsh.shockping.logic

import java.time.LocalTime

/**
 * Decides whether a notification turns into a beep.
 * Pure Kotlin, no Android, so it is unit tested.
 */
class BeepPolicy(
    private val minGapMillis: Long = 10_000,
) {
    private var lastBeepAt: Long? = null

    enum class Verdict { BEEP, NOT_SELECTED, ONGOING, TOO_SOON, NIGHT }

    fun decide(
        packageName: String,
        selected: Set<String>,
        isOngoingOrSummary: Boolean,
        nowMillis: Long,
        night: Boolean,
    ): Verdict {
        if (packageName !in selected) return Verdict.NOT_SELECTED
        if (isOngoingOrSummary) return Verdict.ONGOING
        if (night) return Verdict.NIGHT
        val last = lastBeepAt
        if (last != null && nowMillis - last < minGapMillis) return Verdict.TOO_SOON
        lastBeepAt = nowMillis
        return Verdict.BEEP
    }
}

/** Night window, which may cross midnight (23:00 to 06:25 by default). */
data class NightWindow(val start: LocalTime, val end: LocalTime) {
    fun contains(t: LocalTime): Boolean =
        if (start <= end) t >= start && t < end else t >= start || t < end

    companion object {
        /** Ends at 06:25 so the link is ready before the watch's own 06:30 auto-sync. */
        val DEFAULT = NightWindow(LocalTime.of(23, 0), LocalTime.of(6, 25))
    }
}
