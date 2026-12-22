# Code 0x01 ("find me") probe for the GA-B2100

One question: does the watch beep when it gets Casio code `0x01`?

GShockAPI's command table lists `0x01` as "find me, app to watch", but no app sends it
and nothing shows it working on any model. Odds are low. This probe sends it once.

## What gets sent

Only these, and only to the Casio settings characteristic `26eb002d`:

| Frame   | Meaning                 |
|---------|-------------------------|
| `01 02` | find me, high (the test) |
| `01 00` | find me, off             |

Plus the standard "switch notifications on" for `26eb002d`, so the watch's answer can be read.
The script refuses any other frame or characteristic. It never touches `26eb0023` / `26eb0024`
(firmware update and settings restore sessions) or any other code.

## Way 1: by hand in nRF Connect (fastest, phone only)

1. Force-stop CASIO WATCHES (and any other G-Shock app) so it doesn't grab the watch.
2. In nRF Connect, open **Scanner**. Hold the watch's lower-left button (C) for about 3 s until **CNCT** flashes, then tap **CONNECT** on `CASIO GA-B2100`.
3. Open the service `26eb000d…`. On `26eb002d…` tap the triple-arrow icon to switch notifications on.
4. Tap the **up-arrow** on `26eb002d…` (only that one). Pick **BYTE ARRAY**, type `0102`, keep write type **Request**, tap **SEND**.
5. Watch and listen for 10 seconds, and note any new value shown under `26eb002d`.
6. Unless step 5 showed an error, send `0100` the same way. Then tap **DISCONNECT**.

Don't use the up-arrow on any other characteristic.

## Way 2: the script (PC with Bluetooth)

```
pip install bleak
python find_me_probe.py --dry-run   # shows the two writes, no Bluetooth
python find_me_probe.py             # the real test; asks you whether it beeped
```

Close CASIO WATCHES on the phone first. Every frame sent and received goes to a `probe-*.log` file.

## What each answer means

| What you see | Meaning | Next |
|---|---|---|
| Beep, or anything on the display | `0x01` works | Send `01 00` (the script does this), then tell Claude |
| Notification `FF 81 …` | The watch rejected the code | Stop. Nothing was stored |
| No answer, no beep | The watch ignored it | Send `01 00` anyway, stop |
| nRF shows a write error | Refused at the Bluetooth level | Stop. Nothing was stored |
| Watch disconnects / shows ERR | It dropped the link | Nothing was stored. Reconnect normally |
| Beep that keeps going | Alert stuck on | Press any watch button, send `01 00` |

## If anything looks off afterwards

Open CASIO WATCHES and connect as usual (hold the button until CNCT). That resyncs the time and
shows your alarms and settings. If a setting looks wrong, save it again from the app.

## Tests

```
python -m unittest discover -s tests
```

The tests check that only `01 02` then `01 00` go out, that an `FF` answer or a disconnect stops
everything, and that any other frame or characteristic is refused.
