package dev.lyaxsh.shockping.logic

/**
 * Estimates the 1-5 bars Casio's app shows from byte 1 of the watch-condition reply (`28 xx …`).
 *
 * Casio's app reads its bars from the watch status, which travels over 26eb0023/0024. ShockPing never
 * touches those, so this is an estimate. skuare's captures (research/battery-research.md) show the
 * watch-status scale is 0x10 = 1 bar … 0x14 = 5 bars, and that byte 1 of `28` matches it at higher
 * levels but reads 0x0F at both 1 and 2 bars on a GA-B2100.
 */
object BatteryBars {
    data class Estimate(val bars: Int, val exact: Boolean)

    fun fromCondition(raw: Int): Estimate = when {
        raw <= 0x0F -> Estimate(bars = 1, exact = false) // 1 or 2 bars: the watch reads 0F for both
        raw >= 0x14 -> Estimate(bars = 5, exact = true)
        else -> Estimate(bars = raw - 0x0F, exact = true)
    }
}
