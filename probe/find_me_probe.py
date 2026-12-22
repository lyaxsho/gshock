"""One-command probe: does the GA-B2100 beep on Casio code 0x01 ("find me")?

It sends exactly two frames, both to the Casio settings characteristic 26eb002d:
  01 02  "find me, high"  (the test)
  01 00  "find me, off"   (switches it off again)
Nothing else is ever written to the watch, apart from switching on notifications
for 26eb002d so the watch's answer can be read. It stops at the first error.

Run it on a PC with Bluetooth:  python find_me_probe.py
Show what it would send, without Bluetooth:  python find_me_probe.py --dry-run
"""

from __future__ import annotations

import argparse
import asyncio
import datetime as dt
import sys
from pathlib import Path

SERVICE_UUID = "26eb000d-b012-49a8-b1f8-394fb2032b0f"
SETTINGS_CHAR = "26eb002d-b012-49a8-b1f8-394fb2032b0f"
WATCH_NAME = "CASIO GA-B2100"

# The only two frames this script may ever send.
FIND_ME_ON = bytes([0x01, 0x02])
FIND_ME_OFF = bytes([0x01, 0x00])
ALLOWED = {FIND_ME_ON, FIND_ME_OFF}

ANSWER_WAIT_S = 10.0
LOG = Path(__file__).with_name(f"probe-{dt.datetime.now():%Y%m%d-%H%M%S}.log")


class ProbeRefused(Exception):
    """A write that is not one of the two allowed frames to 26eb002d."""


def log(text: str) -> None:
    line = f"{dt.datetime.now():%H:%M:%S.%f}"[:-3] + "  " + text
    print(line)
    with LOG.open("a", encoding="utf-8") as f:
        f.write(line + "\n")


def hexs(data: bytes) -> str:
    return " ".join(f"{b:02X}" for b in data)


def explain(frame: bytes) -> str:
    """What a frame from the watch means for this test."""
    if not frame:
        return "empty frame"
    if frame[0] == 0xFF:
        return "ERROR: the watch rejected the command (code 0x01 is not supported)"
    if frame[0] == 0x01:
        return "the watch answered on code 0x01 (it knows this code)"
    return "an unrelated frame the watch sends on its own; ignored"


async def checked_write(client, char_uuid: str, payload: bytes) -> None:
    """Every write goes through here, and only the two allowed frames to 26eb002d pass."""
    if char_uuid.lower() != SETTINGS_CHAR or payload not in ALLOWED:
        raise ProbeRefused(f"refused: {hexs(payload)} to {char_uuid}")
    log(f"SEND  {hexs(payload)}  -> 26eb002d")
    await client.write_gatt_char(char_uuid, payload, response=True)


async def run_probe(client, ask=input, wait=ANSWER_WAIT_S) -> str:
    """The test itself, on a connected client. Returns a one-word result."""
    frames: asyncio.Queue[bytes] = asyncio.Queue()

    def on_frame(_sender, data: bytearray) -> None:
        frame = bytes(data)
        log(f"RECV  {hexs(frame)}  ({explain(frame)})")
        frames.put_nowait(frame)

    await client.start_notify(SETTINGS_CHAR, on_frame)
    await asyncio.sleep(2)  # let the watch's own connection frames pass first
    while not frames.empty():
        frames.get_nowait()

    try:
        await checked_write(client, SETTINGS_CHAR, FIND_ME_ON)
    except ProbeRefused:
        raise
    except Exception as e:  # GATT error on the write itself
        log(f"STOP  the write failed: {e!r}")
        return "write-failed"

    deadline = asyncio.get_running_loop().time() + wait
    while True:
        left = deadline - asyncio.get_running_loop().time()
        if left <= 0:
            break
        try:
            frame = await asyncio.wait_for(frames.get(), timeout=left)
        except asyncio.TimeoutError:
            break
        if frame[:1] == b"\xff":
            log("STOP  the watch rejected 0x01. Nothing more is sent.")
            return "rejected"
        if not client.is_connected:
            break

    if not client.is_connected:
        log("STOP  the watch disconnected. Nothing more is sent.")
        return "disconnected"

    beeped = ask("Did the watch beep or show anything? [y/n] ").strip().lower().startswith("y")
    log(f"USER  beeped = {beeped}")
    await checked_write(client, SETTINGS_CHAR, FIND_ME_OFF)
    await asyncio.sleep(2)
    return "beeped" if beeped else "silent"


async def main_ble() -> int:
    from bleak import BleakClient, BleakScanner  # pip install bleak

    log("Hold the watch's lower-left button until CNCT flashes. Scanning for 60 s...")
    device = await BleakScanner.find_device_by_filter(
        lambda d, ad: (d.name or ad.local_name or "").startswith(WATCH_NAME), timeout=60
    )
    if device is None:
        log("STOP  watch not found. Close CASIO WATCHES on the phone and try again.")
        return 1
    log(f"FOUND {device.name} {device.address}")
    async with BleakClient(device) as client:
        chars = {c.uuid.lower(): c for s in client.services for c in s.characteristics
                 if s.uuid.lower() == SERVICE_UUID}
        if SETTINGS_CHAR not in chars:
            log("STOP  26eb002d not found on this watch. Nothing was sent.")
            return 1
        result = await run_probe(client)
    log(f"RESULT {result}. Log saved to {LOG.name}")
    return 0


class DryRunClient:
    """Prints the writes instead of sending them."""
    is_connected = True

    async def start_notify(self, uuid, cb):
        log(f"(dry run) notifications on {uuid}")

    async def write_gatt_char(self, uuid, payload, response=True):
        log(f"(dry run) would write {hexs(payload)} to {uuid}")


def main() -> int:
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument("--dry-run", action="store_true", help="show the two writes without Bluetooth")
    args = p.parse_args()
    if args.dry_run:
        result = asyncio.run(run_probe(DryRunClient(), ask=lambda _q: "n", wait=0.1))
        log(f"RESULT {result} (dry run)")
        return 0
    return asyncio.run(main_ble())


if __name__ == "__main__":
    sys.exit(main())
