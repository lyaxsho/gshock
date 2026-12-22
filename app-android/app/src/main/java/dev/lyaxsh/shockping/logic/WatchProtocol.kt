package dev.lyaxsh.shockping.logic

import java.time.LocalDateTime
import java.util.UUID

/**
 * Everything this app may send to the GA-B2100, in one place.
 *
 * Writes allowed:
 *  - `01 02` and `01 00` to 26eb002d (Casio code 0x01, "find me" high / off). Tested by hand on a GA-B2100: quick chirp.
 *  - `28` to 26eb002c (the read request for "watch condition", the same read Casio's app makes). Used as keep-alive.
 *  - `11` to 26eb002c (the read request for the connection settings, which Casio's app makes on every connect).
 *    Read only: the reply is logged, nothing is written back.
 *  - `09` + date and time, to 26eb002d, only when "Sync time on connect" is on. The same 11-byte time write
 *    Casio's app ends every connection with (layout from skuare's Clock.kt and Gadgetbridge's writeCurrentTime,
 *    both tested on the GA-B2100 or its family).
 *  - One connection-settings block (`11` + 14 bytes) to 26eb002d, only from the "Try always-connected" /
 *    "Restore original" buttons. It must match the block the watch reported on this link except bit 0x04 of
 *    byte 4 (the link-end flag GShockAPI clears on the always-connected DW-H5600). Nothing else in it can change.
 *    "Finish handshake" writes the block back exactly as reported, as Casio's app does on every connect.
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
    val READ_CONNECTION_SETTINGS = byteArrayOf(0x11)
    const val CONNECTION_SETTINGS_CODE = 0x11
    const val CONDITION_CODE = 0x28
    const val TIME_CODE = 0x09
    const val ERROR_CODE = 0xFF
    const val SETTINGS_SIZE = 15
    const val LINK_END_BIT = 0x04
    /** Byte 4 as Laksh's GA-B2100 reported it (06) and with the link-end bit cleared (02). */
    const val LINK_END_ON_VALUE = 0x06
    const val LINK_END_OFF_VALUE = 0x02

    /** The connection settings the watch reported on this link (cleared on every drop). A `11` write must match it. */
    @Volatile var lastSettingsRead: ByteArray? = null

    /** The single gate every characteristic write goes through. */
    fun isAllowed(characteristic: UUID, value: ByteArray): Boolean = when (characteristic) {
        SETTINGS -> value.contentEquals(FIND_ME_ON) || value.contentEquals(FIND_ME_OFF) || isTimeFrame(value) ||
            lastSettingsRead?.let { isLinkEndToggle(it, value) || isSettingsRewrite(it, value) } == true
        READ_REQUEST -> value.contentEquals(KEEP_ALIVE) || value.contentEquals(READ_CONNECTION_SETTINGS)
        else -> false
    }

    /**
     * `09`, year (2 bytes, little-endian), month, day, hour, minute, second, ISO weekday (Mon = 1),
     * fraction of a second (0-255), adjust reason `01`.
     */
    fun timeFrame(t: LocalDateTime): ByteArray = byteArrayOf(
        TIME_CODE.toByte(),
        (t.year and 0xFF).toByte(), (t.year shr 8).toByte(),
        t.monthValue.toByte(), t.dayOfMonth.toByte(),
        t.hour.toByte(), t.minute.toByte(), t.second.toByte(),
        t.dayOfWeek.value.toByte(),
        ((t.nano / 1_000_000) * 255 / 999).toByte(),
        0x01,
    )

    /** Only a well-formed time frame passes: right length, code and every field in range. */
    fun isTimeFrame(v: ByteArray): Boolean {
        if (v.size != 11 || (v[0].toInt() and 0xFF) != TIME_CODE) return false
        fun u(i: Int) = v[i].toInt() and 0xFF
        val year = u(1) or (u(2) shl 8)
        return year in 2020..2099 && u(3) in 1..12 && u(4) in 1..31 && u(5) in 0..23 &&
            u(6) in 0..59 && u(7) in 0..59 && u(8) in 1..7 && u(10) == 0x01
    }

    fun isSettingsFrame(v: ByteArray?): Boolean =
        v != null && v.size == SETTINGS_SIZE && (v[0].toInt() and 0xFF) == CONNECTION_SETTINGS_CODE

    /** True when [next] is [read] with only bit 0x04 of byte 4 flipped, and both are settings blocks. */
    fun isLinkEndToggle(read: ByteArray, next: ByteArray): Boolean {
        if (!isSettingsFrame(read) || !isSettingsFrame(next)) return false
        for (i in 0 until SETTINGS_SIZE) {
            if (i == 4) continue
            if (read[i] != next[i]) return false
        }
        return ((read[4].toInt() xor next[4].toInt()) and 0xFF) == LINK_END_BIT
    }

    /** True when [next] is exactly the settings block the watch just reported (a write that changes nothing). */
    fun isSettingsRewrite(read: ByteArray, next: ByteArray): Boolean =
        isSettingsFrame(read) && read.contentEquals(next)

    /** "Try always-connected": the fresh read with byte 4 06 -> 02, or null if the read isn't the expected 06. */
    fun alwaysConnectedFrame(fresh: ByteArray): ByteArray? {
        if (!isSettingsFrame(fresh) || (fresh[4].toInt() and 0xFF) != LINK_END_ON_VALUE) return null
        return fresh.copyOf().also { it[4] = LINK_END_OFF_VALUE.toByte() }
    }

    /**
     * "Restore original": the fresh read with byte 4 02 -> 06. When nothing else changed since the try, that is
     * exactly the saved original. Null if the read isn't the expected 02.
     */
    fun restoreFrame(fresh: ByteArray): ByteArray? {
        if (!isSettingsFrame(fresh) || (fresh[4].toInt() and 0xFF) != LINK_END_OFF_VALUE) return null
        return fresh.copyOf().also { it[4] = LINK_END_ON_VALUE.toByte() }
    }

    /**
     * The connection settings reply, `11` + 14 bytes. Known fields (Gadgetbridge Casio2C2DSupport,
     * GShockAPI ConnectionSetup, skuare's GA-B2100 capture `11 0f 0f 0f 06 00 00 00 00 00 01 00 00 26 03`):
     * byte 4 bit 0x04 = what GShockAPI calls the "link-end flag" on the DW-H5600; byte 12 bit 0x80 SET = auto time
     * sync OFF; byte 13 = the minute past the hour the auto-sync runs (GShockAPI TimeAdjustmentIO).
     */
    fun describeConnectionSettings(f: ByteArray): String {
        fun u(i: Int) = f.getOrNull(i)?.let { it.toInt() and 0xFF }
        val b4 = u(4)
        val b12 = u(12)
        return buildString {
            append("connection settings")
            if (b4 != null) append(", byte 4 = %02X (link-end bit %s)".format(b4, if (b4 and 0x04 != 0) "SET" else "clear"))
            // Byte 12 bit 7 SET means auto time sync is OFF (GShockAPI TimeAdjustmentIO). Byte 13 = minutes past the hour it syncs.
            if (b12 != null) append(", auto time sync %s".format(if (b12 and 0x80 != 0) "off" else "on"))
            u(13)?.let { append(", syncs at :%02d past the hour".format(it)) }
        }
    }

    fun hex(bytes: ByteArray): String = bytes.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) }

    /** What a frame from the watch means, for the log. */
    fun describe(frame: ByteArray): String {
        if (frame.isEmpty()) return "empty"
        return when (frame[0].toInt() and 0xFF) {
            CONDITION_CODE -> "watch condition, charge value ${frame.getOrNull(1)?.let { it.toInt() and 0xFF } ?: "?"} (raw, not bars)"
            ERROR_CODE -> "ERROR from watch"
            0x01 -> "answer on find me"
            TIME_CODE -> "time"
            CONNECTION_SETTINGS_CODE -> describeConnectionSettings(frame)
            else -> "frame the watch sent on its own"
        }
    }
}
