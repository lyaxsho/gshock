# Steady CNCT change for izivkov/GShockAPI

`0001-steady-cnct.patch` is the change Ivo (GShockAPI's author) asked for: on connect, GA watches read the
BLE settings (0x11) and write them back unchanged, so the watch shows OK and then a steady CNCT with seconds.

The workflow `gshockapi-test.yml` applies it to GShockAPI's sample app and publishes a test APK as a
pre-release here, so it can be tried on a GA-B2100 before the pull request goes upstream.

`0002-test-only-sample-app.patch` is for the test build only and never goes upstream: it stops the sample app
from running its own test commands (which change alarms, time zones and settings) and from disconnecting.
