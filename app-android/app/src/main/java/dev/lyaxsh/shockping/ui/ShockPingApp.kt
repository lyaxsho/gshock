package dev.lyaxsh.shockping.ui

import android.content.Intent
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.core.graphics.drawable.toBitmap
import dev.lyaxsh.shockping.LogBook
import dev.lyaxsh.shockping.MainActivity
import dev.lyaxsh.shockping.Prefs
import dev.lyaxsh.shockping.ble.WatchLink
import dev.lyaxsh.shockping.logic.AppRule
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class Tab(val label: String, val icon: ImageVector) {
    HOME("Home", Icons.Filled.Home),
    APPS("Apps", Icons.Filled.Notifications),
    LOG("Log", Icons.AutoMirrored.Filled.List),
}

@Composable
fun ShockPingApp(activity: MainActivity, prefs: Prefs) {
    ShockPingTheme {
        var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
        val snack = remember { SnackbarHostState() }
        val scope = rememberCoroutineScope()
        val say: (String) -> Unit = { msg -> scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(msg) } }
        Scaffold(
            containerColor = Palette.Bg,
            snackbarHost = {
                SnackbarHost(snack) { Snackbar(it, containerColor = Palette.SurfaceHigh, contentColor = Palette.Text) }
            },
            bottomBar = {
                NavigationBar(containerColor = Palette.Surface) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(
                            selected = tab == t,
                            onClick = { tab = t },
                            icon = { Icon(t.icon, null) },
                            label = { Text(t.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = Palette.OnAccent, indicatorColor = Palette.Accent,
                                selectedTextColor = Palette.Text, unselectedIconColor = Palette.TextDim, unselectedTextColor = Palette.TextDim,
                            ),
                        )
                    }
                }
            },
        ) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                Crossfade(tab, label = "tab") { t ->
                    when (t) {
                        Tab.HOME -> HomeScreen(activity, prefs, say) { tab = Tab.APPS }
                        Tab.APPS -> AppsScreen(prefs)
                        Tab.LOG -> {
                            val lines by LogBook.lines.collectAsState()
                            LogContent(lines) { LogBook.clear() }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(activity: MainActivity, prefs: Prefs, say: (String) -> Unit, goToApps: () -> Unit) {
    val state by WatchLink.state.collectAsState()
    val since by WatchLink.connectedSince.collectAsState()
    val charge by WatchLink.lastCharge.collectAsState()
    val lastBeep by WatchLink.lastBeep.collectAsState()
    var keepLinked by remember { mutableStateOf(prefs.linkWanted) }
    var night by remember { mutableStateOf(prefs.nightMode) }
    var steady by remember { mutableStateOf(prefs.autoHandshake) }
    var timeSync by remember { mutableStateOf(prefs.timeSync) }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { now = System.currentTimeMillis(); delay(1_000) } }
    val haptics = LocalHapticFeedback.current
    val version = remember {
        runCatching { activity.packageManager.getPackageInfo(activity.packageName, 0).versionName }.getOrNull() ?: "?"
    }
    val ready = state == WatchLink.State.READY

    HomeContent(
        HomeUi(
            version = version, state = state, connectedSince = since, now = now, chargeRaw = charge,
            lastBeep = lastBeep, paired = activity.watchAddress.value != null, listenerOn = activity.listenerOn.value,
            appsPicked = prefs.selectedApps.size, keepLinked = keepLinked, nightMode = night,
            steadyScreen = steady, timeSync = timeSync,
        ),
        HomeActions(
            pair = { keepLinked = false; activity.pairWatch() },
            openAccess = { activity.openNotificationAccess() },
            goToApps = goToApps,
            connect = { keepLinked = true; activity.connectNow() },
            disconnect = { keepLinked = false; activity.setLink(false); say("Link turned off") },
            testBeep = {
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                activity.testBeep()
                say("Beep sent to the watch")
            },
            setKeepLinked = { keepLinked = it; activity.setLink(it) },
            setNight = { night = it; prefs.nightMode = it },
            setSteady = {
                steady = it; prefs.autoHandshake = it
                if (it && ready) WatchLink.finishHandshake()
            },
            setTimeSync = {
                timeSync = it; prefs.timeSync = it
                if (it) WatchLink.syncTime("switched on")
            },
            readSettings = { WatchLink.readConnectionSettings(); say("Asked the watch. The answer is in the Log.") },
            handshakeNow = { WatchLink.finishHandshake(); say("Sent. The watch should show OK, then a steady CNCT.") },
            restore06 = { WatchLink.setLinkEnd(false); say("Checking the setting. The result is in the Log.") },
        ),
    )
}

@Composable
private fun AppsScreen(prefs: Prefs) {
    val ctx = LocalContext.current
    var apps by remember { mutableStateOf<List<AppItem>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var selected by remember { mutableStateOf(prefs.selectedApps) }
    var rules by remember { mutableStateOf(prefs.selectedApps.associateWith { prefs.rule(it) }) }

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
                    AppItem(
                        pkg, pm.getApplicationLabel(info).toString(),
                        runCatching { pm.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull(),
                        prefs.seen(pkg),
                    )
                }
        }
        loading = false
    }

    AppsContent(
        apps = apps, loading = loading, selected = selected, rules = rules,
        onToggle = { pkg, on ->
            selected = if (on) selected + pkg else selected - pkg
            prefs.selectedApps = selected
            if (on) rules = rules + (pkg to prefs.rule(pkg))
        },
        onRule = { pkg, rule: AppRule ->
            prefs.setRule(pkg, rule)
            rules = rules + (pkg to rule)
        },
    )
}
