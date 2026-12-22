package dev.lyaxsh.shockping

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import dev.lyaxsh.shockping.ble.WatchLink
import dev.lyaxsh.shockping.logic.AppRule
import dev.lyaxsh.shockping.logic.BeepPattern
import dev.lyaxsh.shockping.ui.AppItem
import dev.lyaxsh.shockping.ui.AppsContent
import dev.lyaxsh.shockping.ui.HomeActions
import dev.lyaxsh.shockping.ui.HomeContent
import dev.lyaxsh.shockping.ui.HomeUi
import dev.lyaxsh.shockping.ui.LogContent
import dev.lyaxsh.shockping.ui.Palette
import dev.lyaxsh.shockping.ui.ShockPingTheme
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Pictures of the main screens with sample data, attached to each release. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h880dp-night-xxhdpi")
class ScreenshotTest {
    private fun shot(name: String, content: @Composable () -> Unit) =
        captureRoboImage("build/screens/$name.png") {
            ShockPingTheme { Box(Modifier.fillMaxSize().background(Palette.Bg)) { content() } }
        }

    private val now = 1_766_400_000_000L

    @Test fun home() = shot("1-home") {
        HomeContent(
            HomeUi(
                version = "0.4.0", state = WatchLink.State.READY, connectedSince = now - 32 * 60_000L - 10_000,
                now = now, chargeRaw = 0x13, lastBeep = "WhatsApp" to now - 120_000,
                paired = true, listenerOn = true, appsPicked = 3,
                keepLinked = true, nightMode = true, steadyScreen = true, timeSync = false,
            ),
            HomeActions(),
        )
    }

    @Test fun homeSetup() = shot("2-first-run") {
        HomeContent(
            HomeUi(
                version = "0.4.0", state = WatchLink.State.OFF, connectedSince = null, now = now, chargeRaw = null,
                lastBeep = null, paired = true, listenerOn = false, appsPicked = 0,
                keepLinked = false, nightMode = true, steadyScreen = true, timeSync = false,
            ),
            HomeActions(),
        )
    }

    @Test fun apps() = shot("3-apps") {
        AppsContent(
            apps = listOf(
                AppItem("com.whatsapp", "WhatsApp", null, 120),
                AppItem("com.instagram.android", "Instagram", null, 64),
                AppItem("com.google.android.dialer", "Phone", null, 12),
                AppItem("com.google.android.gm", "Gmail", null, 40),
                AppItem("com.spotify.music", "Spotify", null, 5),
            ),
            loading = false,
            selected = setOf("com.whatsapp", "com.instagram.android", "com.google.android.dialer"),
            rules = mapOf(
                "com.whatsapp" to AppRule(BeepPattern.ONE, true, listOf("Mom", "urgent")),
                "com.instagram.android" to AppRule(BeepPattern.TWO),
                "com.google.android.dialer" to AppRule(BeepPattern.RING),
            ),
            onToggle = { _, _ -> }, onRule = { _, _ -> },
        )
    }

    @Test fun log() = shot("4-log") {
        LogContent(
            listOf(
                "12-22 14:02:11  Connected (status 0)",
                "12-22 14:02:12  READY: beeps go through now",
                "12-22 14:02:13  Finish handshake (on connect, no change): 11 0F 0F 0F 06 00 00 00 00 00 01 00 00 1E 03 written back",
                "12-22 14:05:40  Beep (WhatsApp): 1 of 1 chirp sent",
                "12-22 14:07:02  Skipped (WhatsApp): not from a VIP name or word",
                "12-22 14:09:15  Ring (Phone): started",
                "12-22 14:09:21  Ring stopped: the call was answered or ended",
                "12-22 14:41:30  Dropped after 39 min (status 19), last charge value 19",
            ),
        ) {}
    }
}
