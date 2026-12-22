package dev.lyaxsh.shockping.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import dev.lyaxsh.shockping.ble.WatchLink
import dev.lyaxsh.shockping.logic.BatteryBars

/** Everything Home shows. Plain data, so the screen can be drawn in a preview or a screenshot test. */
data class HomeUi(
    val version: String,
    val state: WatchLink.State,
    val connectedSince: Long?,
    val now: Long,
    val chargeRaw: Int?,
    val lastBeep: Pair<String, Long>?,
    val paired: Boolean,
    val listenerOn: Boolean,
    val appsPicked: Int,
    val keepLinked: Boolean,
    val nightMode: Boolean,
    val steadyScreen: Boolean,
    val timeSync: Boolean,
)

class HomeActions(
    val pair: () -> Unit = {},
    val openAccess: () -> Unit = {},
    val goToApps: () -> Unit = {},
    val connect: () -> Unit = {},
    val disconnect: () -> Unit = {},
    val testBeep: () -> Unit = {},
    val setKeepLinked: (Boolean) -> Unit = {},
    val setNight: (Boolean) -> Unit = {},
    val setSteady: (Boolean) -> Unit = {},
    val setTimeSync: (Boolean) -> Unit = {},
    val readSettings: () -> Unit = {},
    val handshakeNow: () -> Unit = {},
    val restore06: () -> Unit = {},
)

@Composable
fun HomeContent(ui: HomeUi, on: HomeActions) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("ShockPing", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            Pill("v${ui.version}", Palette.TextDim)
        }

        val setupDone = ui.paired && ui.listenerOn && ui.appsPicked > 0
        AnimatedVisibility(!setupDone) { SetupCard(ui, on) }

        HeroCard(ui, on)

        SectionCard(title = "Settings") {
            SettingRow("Keep the watch linked", "Runs in the background with a small notification.", ui.keepLinked, onChange = on.setKeepLinked)
            HorizontalDivider(color = Palette.Outline.copy(alpha = 0.5f))
            SettingRow("Night mode", "No link from 11 PM to 6:25 AM, to save the watch battery.", ui.nightMode, onChange = on.setNight)
            HorizontalDivider(color = Palette.Outline.copy(alpha = 0.5f))
            SettingRow(
                "Steady CNCT with seconds",
                "After each connect the watch shows OK, then a steady CNCT with seconds instead of blinking. Changes nothing on the watch.",
                ui.steadyScreen, onChange = on.setSteady,
            )
            HorizontalDivider(color = Palette.Outline.copy(alpha = 0.5f))
            SettingRow("Sync the time on connect", "Sets the watch to your phone's time once per link.", ui.timeSync, onChange = on.setTimeSync)
        }

        AdvancedCard(ui, on)
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SetupCard(ui: HomeUi, on: HomeActions) {
    SectionCard(title = "Get set up") {
        SetupStep(1, "Pair your watch", "Hold the watch's bottom-left button until CNCT blinks, then tap Pair.", ui.paired, "Pair", on.pair)
        SetupStep(2, "Allow notification access", "So ShockPing knows when a notification arrives.", ui.listenerOn, "Allow", on.openAccess)
        SetupStep(3, "Pick your apps", "Choose which apps make the watch beep.", ui.appsPicked > 0, "Pick", on.goToApps)
    }
}

@Composable
private fun SetupStep(n: Int, title: String, body: String, done: Boolean, action: String, onClick: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            Modifier.size(30.dp).background(if (done) Palette.Accent else Palette.SurfaceHigh, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (done) Icon(Icons.Filled.Check, null, tint = Palette.OnAccent, modifier = Modifier.size(18.dp))
            else Text("$n", style = MaterialTheme.typography.labelLarge, color = Palette.Text)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = if (done) Palette.TextDim else Palette.Text)
            if (!done) Text(body, style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
        }
        if (!done) {
            Spacer(Modifier.width(8.dp))
            QuietButton(action, onClick = onClick)
        }
    }
}

private fun stateLook(s: WatchLink.State): Triple<String, Color, Boolean> = when (s) {
    WatchLink.State.READY -> Triple("Linked", Palette.Green, true)
    WatchLink.State.SETTING_UP -> Triple("Connecting…", Palette.Amber, true)
    WatchLink.State.WAITING_FOR_WATCH -> Triple("Waiting for your watch", Palette.Amber, false)
    WatchLink.State.SLEEPING -> Triple("Night mode", Palette.Blue, false)
    WatchLink.State.OFF -> Triple("Not linked", Palette.TextDim, false)
}

private fun duration(ms: Long): String {
    val s = ms / 1000
    val h = s / 3600
    val m = (s % 3600) / 60
    return when {
        h > 0 -> "${h} h ${m} min"
        m > 0 -> "${m} min ${s % 60} s"
        else -> "${s % 60} s"
    }
}

@Composable
private fun HeroCard(ui: HomeUi, on: HomeActions) {
    val (label, color, pulsing) = stateLook(ui.state)
    val dot by animateColorAsState(color, label = "dot")
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusDot(dot, pulsing)
            Spacer(Modifier.width(8.dp))
            Column(Modifier.weight(1f)) {
                Text(label, style = MaterialTheme.typography.headlineSmall)
                val sub = when (ui.state) {
                    WatchLink.State.READY -> ui.connectedSince?.let { "for ${duration(ui.now - it)}" } ?: "Beeps go through"
                    WatchLink.State.WAITING_FOR_WATCH -> "Links by itself at the next auto-sync"
                    WatchLink.State.SLEEPING -> "Beeps start again at 6:25 AM"
                    WatchLink.State.SETTING_UP -> "Almost there"
                    WatchLink.State.OFF -> if (ui.paired) "Tap Connect to start" else "Pair your watch first"
                }
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = Palette.TextDim)
            }
        }

        val est = ui.chargeRaw?.let { BatteryBars.fromCondition(it) }
        BatteryBar(
            est?.bars,
            when {
                est == null -> "Watch battery shows once linked"
                !est.exact -> "Watch battery: low (1-2 bars)"
                else -> "Watch battery: ${est.bars} of 5"
            },
        )
        ui.lastBeep?.let { (what, at) ->
            Text("Last beep: $what, ${duration(ui.now - at)} ago", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
        }

        when (ui.state) {
            WatchLink.State.READY -> {
                PrimaryButton("Test beep", onClick = on.testBeep)
                QuietButton("Disconnect", modifier = Modifier.fillMaxWidth(), onClick = on.disconnect)
            }
            WatchLink.State.SETTING_UP -> PrimaryButton("Connecting…", enabled = false) {}
            WatchLink.State.SLEEPING -> QuietButton("Turn the link off", modifier = Modifier.fillMaxWidth(), onClick = on.disconnect)
            WatchLink.State.WAITING_FOR_WATCH, WatchLink.State.OFF -> {
                if (ui.paired) {
                    Text(
                        "Hold the watch's bottom-left button until CNCT blinks, then tap Connect.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                PrimaryButton("Connect", enabled = ui.paired, onClick = on.connect)
                if (ui.state == WatchLink.State.WAITING_FOR_WATCH) {
                    QuietButton("Stop waiting", modifier = Modifier.fillMaxWidth(), onClick = on.disconnect)
                }
            }
        }
    }
}

@Composable
private fun AdvancedCard(ui: HomeUi, on: HomeActions) {
    var open by rememberSaveable { mutableStateOf(false) }
    val turn by animateFloatAsState(if (open) 180f else 0f, label = "chevron")
    SectionCard {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Advanced", style = MaterialTheme.typography.titleMedium)
                Text("Tests and fixes. You won't need these day to day.", style = MaterialTheme.typography.bodySmall, color = Palette.TextDim)
            }
            Icon(Icons.Filled.KeyboardArrowDown, null, tint = Palette.TextDim, modifier = Modifier.rotate(turn))
        }
        AnimatedVisibility(open) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val ready = ui.state == WatchLink.State.READY
                QuietButton("Read watch settings", ready, Modifier.fillMaxWidth(), on.readSettings)
                QuietButton("Steady screen now", ready, Modifier.fillMaxWidth(), on.handshakeNow)
                QuietButton("Restore original setting (06)", ready, Modifier.fillMaxWidth(), on.restore06)
                QuietButton(if (ui.paired) "Change watch" else "Pair watch", true, Modifier.fillMaxWidth(), on.pair)
                Text(
                    "Results show in the Log tab. Restore only matters if an old test build changed the watch to 02.",
                    style = MaterialTheme.typography.bodySmall, color = Palette.TextDim,
                )
            }
        }
    }
}
