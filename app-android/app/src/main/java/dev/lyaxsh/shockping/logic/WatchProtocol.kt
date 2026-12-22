package dev.lyaxsh.shockping.logic

import java.util.UUID

/**
 * Everything this app may send to the GA-B2100, in one place.
 *
 * Writes allowed:
 *  - `01 02` and `01 00` to 26eb002d (Casio code 0x01, "find me" high / off). Tested by hand on a GA-B2100: quick chirp.
 *  - `28` to 26eb002c (the read request for "watch condition", the same read Casio's app makes). Used as keep-alive.
 *  - The standard "notifications on" value to 26eb002d's CCCD descriptor, so the watch's answers can be read.
 *
 * Nothing else. 26eb0023 / 26eb0024 carry the firmware update and settings restore sessions: never touched.
 */
object WatchProtocol {
    val SERVICE: UUID = UUID.fromString("26eb000d-b012-49a8-b1f8-394fb2032b0f")
    val READ_REQUEST: UUID = UUID.fromString("26eb002c-b012-49a8-b1f8-394fb2032b0f")
    val SETTINGS: UUID = UUID.fromString("26eb002d-b012-49a8-b1f8-394fb2032b0f")
    val CCCD: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val WATCH_NAME_PREFIX = "CASIO GA-B2100"

    val FIND_ME_ON = byteArrayOf(0x01, 0x02)
    val FIND_ME_OFF = byteArrayOf(0x01, 0x00)
    val KEEP_ALIVE = byteArrayOf(0x28)
    const val CONDITION_CODE = 0x28
    const val ERROR_CODE = 0xFF

    /** The single gate every characteristic write goes through. */
    fun isAllowed(characteristic: UUID, value: ByteArray): Boolean = when (characteristic) {
        SETTINGS -> value.contentEquals(FIND_ME_ON) || value.contentEquals(FIND_ME_OFF)
        READ_REQUEST -> value.contentEquals(KEEP_ALIVE)
        else -> false
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    /** What a frame from the watch means, for the log. */
    fun describe(frame: ByteArray): String {
        if (frame.isEmpty()) return "empty"
        return when (frame[0].toInt() and 0xFF) {
            CONDITION_CODE -> "watch condition, charge value ${frame.getOrNull(1)?.let { it.toInt() and 0xFF } ?: "?"} (raw, not bars)"
            ERROR_CODE -> "ERROR from watch"
            0x01 -> "answer on find me"
            else -> "frame the watch sent on its own"
        }
    }
}
