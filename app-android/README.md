# ShockPing: GA-B2100 beeps on phone notifications

When a notification arrives from an app you picked, ShockPing makes your Casio G-Shock GA-B2100 chirp.

## How it works

- Casio code `0x01` ("find me"), written as `01 02` to the watch's `26eb002d` characteristic, makes the GA-B2100 chirp.
  This was tested by hand in nRF Connect on 2026-12-22. `01 00` switches it off and is silent.
- The app keeps one Bluetooth link to the watch and sends a keep-alive read (`28`, "watch condition",
  the same read Casio's app makes) once a minute, so the watch doesn't drop the link after its idle timeout.
- When the link drops, Android reconnects by itself the next time the watch shows up: a button hold
  (CNCT) or one of its 4 daily auto-syncs (about 12:30 and 6:30, AM and PM).

## What it sends to the watch, and nothing else

| Characteristic | Bytes | Why |
|---|---|---|
| `26eb002d` | `01 02`, then `01 00` | the beep, then off |
| `26eb002c` | `28` | keep-alive read, once a minute |
| `26eb002d` | `09` + date and time (11 bytes) | only if "Sync time on connect" is on: once per connection, the same write Casio's app ends every connection with |
| `26eb002c` | `11` | read the connection settings (button, and before plan B writes) |
| `26eb002d` | `11` + 14 bytes | only from "Watch screen while linked": the block the watch just reported, either unchanged (Finish handshake) or with byte 4 changed 06 to 02 (Steady screen) or 02 to 06 (restore). Nothing else in it may differ. |
| `26eb002d` CCCD | notifications on | to read the watch's answers |

Every write goes through `WatchProtocol.isAllowed`. It refuses anything else, and the unit tests check that.
Outside those rows it writes no time or settings, and it never touches `26eb0023` / `26eb0024`, which carry
firmware updates and settings restores.

## Build and install

1. Open the `app-android` folder in Android Studio (Ladybug or newer) and let it sync. The Gradle wrapper
   jar isn't committed, so Studio downloads Gradle 8.11.1 itself.
2. Plug in your phone with USB debugging on and press Run. The phone needs Android 13 or newer.
3. Run the unit tests from `app/src/test` (right-click > Run).

## First run

1. Force-stop CASIO WATCHES while you pair (afterwards both apps can share the link).
2. **Pair:** hold the watch's lower-left button until CNCT flashes, then tap **Pair** and pick `CASIO GA-B2100`.
3. **Notification access:** tap **Turn on** and allow ShockPing. It only reads which app a notification came from.
4. **Apps tab:** tick the apps that should beep, for example WhatsApp or Phone.
5. **Keep the watch linked:** switch it on. If it says "Waiting for the watch", hold the button until CNCT and tap **Connect now**.
   To end the link, use **Disconnect**, not a force-stop. If the watch shows ERR, its CNCT window ran out before an
   app finished connecting; it's harmless, just hold the button again and tap **Connect now**.
6. **Test beep:** once the dot is green, tap it. The watch should chirp.
7. Send yourself a message from a ticked app.

## Rules built in

- At most one beep every 10 seconds, so group chats can't spam the watch.
- Ongoing notifications (music, calls in progress, downloads) and group summaries don't beep.
- Night mode is on by default. The link drops from 11 PM to 6:25 AM and is ready again before the watch's 6:30 AM auto-sync.

## Battery bar

The Home screen shows 5 segments like CASIO WATCHES. It's an estimate from byte 1 of the keep-alive reply (`28 xx …`):
`10` = 1 bar … `14` = 5 bars, the scale in skuare's battery research. The watch reports `0F` at both 1 and 2 bars,
so that shows as "1-2/5 (low)". Casio's app reads its bars from the watch status, which goes over `0023`/`0024`,
and ShockPing never touches those.

## Sync time on connect

Off by default. When it's on, ShockPing writes the phone's time once per connection. When you switch it on, it
also writes the time straight away if the watch is linked. Check whether CNCT stops blinking, or changes to
something else, after that write. If the time ever looks wrong, one sync in CASIO WATCHES puts it right.

## CNCT test (plan B)

The GA-B2100 reported `11 0F 0F 0F 06 00 00 00 00 00 01 00 00 1E 03`. Bit 0x04 of byte 4 is what GShockAPI calls
the link-end flag; its app clears it on every connect for the always-connected DW-H5600. **Try always-connected**
reads the block fresh, saves it, and writes it back with only that bit cleared (06 to 02), then reads it back.
**Restore original** writes 06 back. If the fresh read isn't exactly what the step expects, nothing is written.
Low odds: the GA-B2100 isn't an always-connected model, and CNCT may show whenever the link is up.

Byte 12 bit 0x80 set means auto time sync is off (00 here, so it's on). Byte 13 is the minute past the hour it runs (0x1E = 30).

Test results (2026-12-22): with byte 4 = 02 the watch showed OK, then a steady CNCT with a seconds counter while
linked (normally CNCT blinks). A button press still ends the link. Then the same screen came from writing the block
back **unchanged** (06), so changing byte 4 isn't needed:
- **Steady CNCT with seconds** (on by default): after every connect, ShockPing reads the block and writes it back
  exactly as it is, as Casio's app does. The watch shows OK, then a steady CNCT with a seconds counter.
- The 02 switch is gone. A build that had it on puts 06 back on the next connect.

## Apps: beep patterns and VIP filter

Tick an app on the Apps tab, then pick how it beeps: 1, 2 or 3 chirps, or Ring for calls (a chirp every 2 seconds
until the call is answered or ends, at most 15 chirps). A ringing call is spotted by its call category plus its
full-screen ring screen. With **Only beep for VIPs** on, the app beeps only when the notification's title or text
contains one of your names or words. That check happens on the phone; the text is never saved, sent or logged.
The 10-second spam cap still applies to messages, not to calls.

## Look

True dark theme with one teal accent. Fonts: Space Grotesk (headings), Inter (text), JetBrains Mono (Log), all
SIL Open Font License, fetched once by CI into `app/src/main/res/font` (licences in `fonts/`). For a local build
before that, run the "Fonts" step of the workflow by hand. The app icon is an original eight-sided bezel with a ping.

## Updates

Builds are signed with a fixed key when the repo secret `SHOCKPING_KEY_PASSWORD` exists. The first such build makes
the key (encrypted with that password) and commits it, and every signed build is published as a GitHub pre-release
named `shockping-v0.3.N` with `ShockPing-v0.3.N-debug.apk` attached, which installs over the previous signed build.

## Still unproven

- **How long the keep-alive holds the link.** An earlier test held it past the 10-minute idle cutoff, but not for hours.
  The Log tab shows every connect and drop with how many minutes the link lasted.
- **Battery cost on the watch.** Nobody has measured it on a GA-B2100. Check the bars in CASIO WATCHES each day for a few days.
  The Log also shows the raw charge value from the watch (not the bars). At LOW, the watch switches Bluetooth off by itself.
- **Whether the time write stops CNCT blinking.** Casio's app ends every connection with it, and that's the only lead.
- **Missed beeps while disconnected.** A notification that arrives while the watch is away is logged as a missed beep, not saved for later.
