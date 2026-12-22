package dev.lyaxsh.shockping.ui

import android.content.Intent
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import dev.lyaxsh.shockping.LogBook
import dev.lyaxsh.shockping.MainActivity
import dev.lyaxsh.shockping.Prefs
import dev.lyaxsh.shockping.ble.WatchLink
import dev.lyaxsh.shockping.logic.BatteryBars
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private enum class Tab(val label: String) { HOME("Home"), APPS("Apps"), LOG("Log") }

@Composable
fun ShockPingApp(activity: MainActivity, prefs: Prefs) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val colors = if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    MaterialTheme(colorScheme = colors) {
        var tab by remember { mutableStateOf(Tab.HOME) }
        Scaffold(
            bottomBar = {
                NavigationBar {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Text(t.label.take(1), fontSize = 18.sp) },
                            label = { Text(t.label) },
                        )
                    }
                }
            },
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (tab) {
                    Tab.HOME -> HomeScreen(activity, prefs)
                    Tab.APPS -> AppsScreen(prefs)
                    Tab.LOG -> LogScreen()
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(activity: MainActivity, prefs: Prefs) {
    val state by WatchLink.state.collectAsState()
    val charge by WatchLink.lastCharge.collectAsState()
    var linkOn by remember { mutableStateOf(prefs.linkWanted) }
    var night by remember { mutableStateOf(prefs.nightMode) }
    var timeSync by remember { mutableStateOf(prefs.timeSync) }
    val address = activity.watchAddress.value
    val listenerOn = activity.listenerOn.value

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val version = remember {
            runCatching { activity.packageManager.getPackageInfo(activity.packageName, 0).versionName }.getOrNull()
        }
        Row(verticalAlignment = Alignment.Bottom) {
            Text("ShockPing", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.width(8.dp))
            Text("v${version ?: "?"}", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(bottom = 6.dp))
        }

        Card(Modifier.fillMaxWidth()) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                val (dot, text) = when (state) {
                    WatchLink.State.READY -> Color(0xFF2E7D32) to "Connected. Beeps go through."
                    WatchLink.State.SETTING_UP -> Color(0xFFF9A825) to "Connecting…"
                    WatchLink.State.WAITING_FOR_WATCH -> Color(0xFFF9A825) to "Waiting for the watch. Hold its button until CNCT, or wait for an auto-sync."
                    WatchLink.State.SLEEPING -> Color(0xFF5C6BC0) to "Night mode until 6:25 AM."
                    WatchLink.State.OFF -> Color(0xFF9E9E9E) to "Link is off."
                }
                Box(Modifier.size(14.dp).background(dot, CircleShape))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(text, style = MaterialTheme.typography.bodyLarge)
                    charge?.let { BatteryRow(BatteryBars.fromCondition(it)) }
                }
            }
        }

        Step(
            title = "1. Pair the watch",
            body = address?.let { "Paired: $it" } ?: "Hold the watch's lower-left button until CNCT flashes, then tap Pair.",
            action = if (address == null) "Pair" else "Change",
            onAction = { linkOn = false; activity.pairWatch() },
        )
        Step(
            title = "2. Notification access",
            body = if (listenerOn) "On. ShockPing only reads which app a notification came from." else "Needed so ShockPing sees notifications arrive.",
            action = if (listenerOn) null else "Turn on",
            onAction = { activity.openNotificationAccess() },
        )
        Step(
            title = "3. Pick apps",
            body = "${prefs.selectedApps.size} app(s) picked. Change them on the Apps tab.",
            action = null,
            onAction = {},
        )

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ToggleRow("Keep the watch linked", "Runs in the background with a small notification.", linkOn) {
                    linkOn = it
                    activity.setLink(it)
                }
                ToggleRow("Night mode", "Drops the link 11 PM to 6:25 AM to save the watch's battery.", night) {
                    night = it
                    prefs.nightMode = it
                }
                ToggleRow(
                    "Sync time on connect",
                    "Writes the phone's time once per connection, the same write Casio's app sends. May stop CNCT blinking.",
                    timeSync,
                ) {
                    timeSync = it
                    prefs.timeSync = it
                    if (it) WatchLink.syncTime("switched on")
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
                onClick = { linkOn = true; activity.connectNow() },
                enabled = address != null && state != WatchLink.State.READY && state != WatchLink.State.SETTING_UP,
                modifier = Modifier.weight(1f).height(48.dp),
            ) { Text("Connect now") }
            OutlinedButton(
                onClick = { linkOn = false; activity.setLink(false) },
                enabled = state != WatchLink.State.OFF,
                modifier = Modifier.weight(1f).height(48.dp),
            ) { Text("Disconnect") }
        }
        Text(
            "Connect now: hold the watch button until CNCT, then tap. Disconnect ends the link cleanly; don't force-stop the app.",
            style = MaterialTheme.typography.bodySmall,
        )

        Button(
            onClick = { activity.testBeep() },
            enabled = state == WatchLink.State.READY,
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) { Text("Test beep") }
        Text(
            "Max one beep every 10 seconds, so a busy group chat can't spam the watch.",
            style = MaterialTheme.typography.bodySmall,
        )
        OutlinedButton(
            onClick = { WatchLink.readConnectionSettings() },
            enabled = state == WatchLink.State.READY,
            modifier = Modifier.fillMaxWidth(),
        ) { Text("Read connection settings (read-only)") }

        PlanBSection(prefs, state)
    }
}

/** The watch screen while linked: a no-change handshake test, and the steady screen switch (byte 4 = 02). */
@Composable
private fun PlanBSection(prefs: Prefs, state: WatchLink.State) {
    var steady by remember { mutableStateOf(prefs.steadyScreen) }
    var confirmOn by remember { mutableStateOf(false) }
    val ready = state == WatchLink.State.READY
    Text("Watch screen while linked", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))

    OutlinedButton(
        onClick = { WatchLink.finishHandshake() },
        enabled = ready,
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Finish handshake (no change)") }
    Text(
        "Test: sends the watch its own settings back, exactly as they are. Look at the watch: " +
            "does CNCT stop blinking? Nothing on the watch changes.",
        style = MaterialTheme.typography.bodySmall,
    )

    ToggleRow(
        "Steady screen on connect",
        "Each time it links, ShockPing changes one watch setting (byte 4: 06 to 02). That gave you steady CNCT " +
            "with seconds. Switching this off puts 06 back.",
        steady,
    ) { on ->
        if (on) {
            confirmOn = true
        } else {
            steady = false
            prefs.steadyScreen = false
            if (ready) WatchLink.setLinkEnd(false) { ok -> if (!ok) prefs.restorePending = true }
            else {
                prefs.restorePending = true
            }
        }
    }
    OutlinedButton(
        onClick = { WatchLink.setLinkEnd(false) },
        enabled = ready && !steady,
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Restore original (06)") }
    prefs.settingsOriginal?.let {
        Text("Saved original: $it", style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
    }

    if (confirmOn) {
        AlertDialog(
            onDismissRequest = { confirmOn = false },
            title = { Text("Turn on steady screen?") },
            text = {
                Text(
                    "On every connect, ShockPing reads the watch's settings, saves them, and changes only byte 4 " +
                        "from 06 to 02. Battery effect isn't known yet. Switch it off to put 06 back."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmOn = false
                    steady = true
                    prefs.steadyScreen = true
                    prefs.restorePending = false
                    if (ready) WatchLink.setLinkEnd(true)
                }) { Text("Turn on") }
            },
            dismissButton = { TextButton(onClick = { confirmOn = false }) { Text("Cancel") } },
        )
    }
}

/** Five segments, like the battery level in CASIO WATCHES. */
@Composable
private fun BatteryRow(estimate: BatteryBars.Estimate) {
    val fill = when (estimate.bars) {
        1 -> Color(0xFFC62828)
        2 -> Color(0xFFF9A825)
        else -> Color(0xFF2E7D32)
    }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        Text("Watch battery ", style = MaterialTheme.typography.bodySmall)
        Row(
            Modifier.background(MaterialTheme.colorScheme.outline, RoundedCornerShape(3.dp)).padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (i in 1..5) {
                Box(
                    Modifier.size(width = 10.dp, height = 14.dp).background(
                        if (i <= estimate.bars) fill else MaterialTheme.colorScheme.surface,
                        RoundedCornerShape(1.dp),
                    )
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (estimate.exact) "${estimate.bars}/5" else "1-2/5 (low)",
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun Step(title: String, body: String, action: String?, onAction: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(body, style = MaterialTheme.typography.bodyMedium)
            }
            if (action != null) OutlinedButton(onClick = onAction) { Text(action) }
        }
    }
}

@Composable
private fun ToggleRow(title: String, body: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodySmall)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

private data class AppRow(val pkg: String, val label: String, val icon: Drawable?)

@Composable
private fun AppsScreen(prefs: Prefs) {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf<List<AppRow>>(emptyList()) }
    var selected by remember { mutableStateOf(prefs.selectedApps) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        apps = withContext(Dispatchers.IO) {
            val pm = ctx.packageManager
            val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            pm.queryIntentActivities(launcher, 0)
                .map { it.activityInfo.packageName }
                .distinct()
                .filter { it != ctx.packageName }
                .map { pkg ->
                    val info = pm.getApplicationInfo(pkg, 0)
                    AppRow(pkg, pm.getApplicationLabel(info).toString(), runCatching { pm.getApplicationIcon(pkg) }.getOrNull())
                }
                .sortedBy { it.label.lowercase() }
        }
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        Spacer(Modifier.height(16.dp))
        Text("Which apps beep the watch?", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = query, onValueChange = { query = it },
            label = { Text("Search") }, singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        )
        val shown = apps
            .filter { query.isBlank() || it.label.contains(query, ignoreCase = true) }
            .sortedByDescending { it.pkg in selected }
        LazyColumn(Modifier.fillMaxSize()) {
            items(shown, key = { it.pkg }) { app ->
                val on = app.pkg in selected
                Row(
                    Modifier.fillMaxWidth().clickable {
                        selected = if (on) selected - app.pkg else selected + app.pkg
                        prefs.selectedApps = selected
                    }.padding(vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    app.icon?.let {
                        Image(it.toBitmap(96, 96).asImageBitmap(), null, Modifier.size(36.dp))
                    }
                    Spacer(Modifier.width(12.dp))
                    Text(app.label, Modifier.weight(1f))
                    Checkbox(checked = on, onCheckedChange = {
                        selected = if (it) selected + app.pkg else selected - app.pkg
                        prefs.selectedApps = selected
                    })
                }
            }
        }
    }
}

@Composable
private fun LogScreen() {
    val lines by LogBook.lines.collectAsState()
    Column(Modifier.fillMaxSize().padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Log", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            TextButton(onClick = { LogBook.clear() }) { Text("Clear") }
        }
        Text(
            "Connects, drops (with how long the link lasted and the watch's raw charge value) and every beep.",
            style = MaterialTheme.typography.bodySmall,
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(Modifier.fillMaxSize(), reverseLayout = true) {
            items(lines.reversed()) { line ->
                Text(line, fontFamily = FontFamily.Monospace, fontSize = 12.sp, modifier = Modifier.padding(vertical = 2.dp))
            }
        }
    }
}
