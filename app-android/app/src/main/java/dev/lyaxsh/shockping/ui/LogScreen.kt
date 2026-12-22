package dev.lyaxsh.shockping.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Colour for a log line: beeps teal, links green, problems red, misses amber. */
fun logColor(line: String): Color = when {
    listOf("FAILED", "ERROR", "REFUSED", "Dropped", "not what").any { line.contains(it) } -> Palette.Red
    listOf("Missed", "Skipped", "Night mode", "nothing written").any { line.contains(it) } -> Palette.Amber
    listOf("Beep", "Ring").any { line.contains(it) } -> Palette.Accent
    listOf("READY", "Connected", "Paired", "access on").any { line.contains(it) } -> Palette.Green
    else -> Palette.TextDim
}

@Composable
fun LogContent(lines: List<String>, onClear: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Log", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            TextButton(onClick = onClear) { Text("Clear", color = Palette.Accent) }
        }
        Text(
            "Every link, drop and beep, newest first. Send a screenshot of this when something looks off.",
            style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim,
        )
        Spacer(Modifier.size(12.dp))
        if (lines.isEmpty()) {
            SectionCard { Text("Nothing yet. Connect your watch and it fills up.", style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim) }
        }
        LazyColumn(
            Modifier.fillMaxSize().background(Palette.Surface, CardShape),
            contentPadding = PaddingValues(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(lines.asReversed()) { line ->
                val time = line.substringBefore("  ", "")
                val text = line.substringAfter("  ", line)
                Row(verticalAlignment = Alignment.Top) {
                    Box(Modifier.padding(top = 6.dp).size(7.dp).background(logColor(text), CircleShape))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        if (time.isNotEmpty()) Text(time, fontFamily = Mono, fontSize = 10.5.sp, color = Palette.TextDim)
                        Text(text, fontFamily = Mono, fontSize = 12.sp, lineHeight = 17.sp, color = Palette.Text)
                    }
                }
            }
        }
    }
}
