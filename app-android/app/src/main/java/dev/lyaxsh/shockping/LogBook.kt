package dev.lyaxsh.shockping

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Every connect, drop, beep and watch answer, shown on the Log screen and kept in
 * files/shockping.log so a few days of wearing it show what the link and battery do.
 */
object LogBook {
    private const val KEEP = 400
    private val fmt = DateTimeFormatter.ofPattern("MM-dd HH:mm:ss")
    private val _lines = MutableStateFlow<List<String>>(emptyList())
    val lines: StateFlow<List<String>> = _lines
    private var file: File? = null

    fun init(context: Context) {
        if (file != null) return
        file = File(context.applicationContext.filesDir, "shockping.log")
        runCatching { _lines.value = file!!.readLines().takeLast(KEEP) }
    }

    @Synchronized
    fun add(text: String) {
        val line = "${LocalDateTime.now().format(fmt)}  $text"
        _lines.value = (_lines.value + line).takeLast(KEEP)
        runCatching { file?.appendText(line + "\n") }
        android.util.Log.i("ShockPing", text)
    }

    @Synchronized
    fun clear() {
        _lines.value = emptyList()
        runCatching { file?.writeText("") }
    }
}
