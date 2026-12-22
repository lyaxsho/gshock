package dev.lyaxsh.shockping.logic

/** How the watch beeps for one app. Pure Kotlin, unit tested. */
enum class BeepPattern(val label: String, val chirps: Int) {
    ONE("1 chirp", 1),
    TWO("2 chirps", 2),
    THREE("3 chirps", 3),

    /** For calls: a chirp every 2 seconds until the call notification goes away, at most 15 chirps. */
    RING("Ring until answered", 0),
}

/**
 * One app's settings: its beep pattern and an optional VIP filter. With [vipOnly] on, the app beeps only when the
 * notification's title or text contains one of [keywords] (a contact name, "urgent", …). Matching happens on the
 * phone; the text is never saved or logged.
 */
data class AppRule(
    val pattern: BeepPattern = BeepPattern.ONE,
    val vipOnly: Boolean = false,
    val keywords: List<String> = emptyList(),
) {
    /** True when the VIP filter lets this notification through. */
    fun passes(title: CharSequence?, text: CharSequence?): Boolean {
        if (!vipOnly) return true
        val words = keywords.map { it.trim() }.filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        val hay = listOfNotNull(title?.toString(), text?.toString())
        return words.any { w -> hay.any { it.contains(w, ignoreCase = true) } }
    }

    /** One line for the Apps list, e.g. "2 chirps · only: Mom, urgent". */
    fun summary(): String = buildString {
        append(pattern.label)
        if (vipOnly) append(" · only: ").append(keywords.ifEmpty { listOf("(nobody yet)") }.joinToString(", "))
    }

    fun encode(): String = listOf(pattern.name, if (vipOnly) "1" else "0", keywords.joinToString(SEP))
        .joinToString(FIELD)

    companion object {
        private const val FIELD = "\u001e"
        private const val SEP = "\u001f"

        fun decode(s: String?): AppRule {
            if (s.isNullOrEmpty()) return AppRule()
            val f = s.split(FIELD)
            val pattern = runCatching { BeepPattern.valueOf(f[0]) }.getOrDefault(BeepPattern.ONE)
            val vip = f.getOrNull(1) == "1"
            val words = f.getOrNull(2)?.split(SEP)?.map { it.trim() }?.filter { it.isNotEmpty() } ?: emptyList()
            return AppRule(pattern, vip, words)
        }

        /** "Mom, urgent ,  Riya" -> [Mom, urgent, Riya] */
        fun parseKeywords(typed: String): List<String> =
            typed.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
    }
}
