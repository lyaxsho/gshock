import asyncio
import sys
import unittest
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
import find_me_probe as p  # noqa: E402


class FakeWatch:
    def __init__(self, answer=None, disconnect=False):
        self.writes = []
        self.answer = answer
        self.disconnect = disconnect
        self.is_connected = True
        self.cb = None

    async def start_notify(self, uuid, cb):
        assert uuid == p.SETTINGS_CHAR
        self.cb = cb

    async def write_gatt_char(self, uuid, payload, response=True):
        self.writes.append((uuid, bytes(payload)))
        if payload == p.FIND_ME_ON:
            if self.answer is not None:
                self.cb(None, bytearray(self.answer))
            if self.disconnect:
                self.is_connected = False


def run(watch, said="n"):
    return asyncio.run(p.run_probe(watch, ask=lambda _q: said, wait=0.05))


class ProbeTest(unittest.TestCase):
    def test_silent_watch_gets_on_then_off_and_nothing_else(self):
        w = FakeWatch()
        self.assertEqual(run(w), "silent")
        self.assertEqual(w.writes, [(p.SETTINGS_CHAR, b"\x01\x02"), (p.SETTINGS_CHAR, b"\x01\x00")])

    def test_beep_is_reported_and_switched_off(self):
        w = FakeWatch()
        self.assertEqual(run(w, said="y"), "beeped")
        self.assertEqual(w.writes[-1], (p.SETTINGS_CHAR, b"\x01\x00"))

    def test_error_answer_stops_with_no_more_writes(self):
        w = FakeWatch(answer=b"\xff\x81\x01")
        self.assertEqual(run(w), "rejected")
        self.assertEqual(len(w.writes), 1)

    def test_disconnect_stops_with_no_more_writes(self):
        w = FakeWatch(disconnect=True)
        self.assertEqual(run(w), "disconnected")
        self.assertEqual(len(w.writes), 1)

    def test_any_other_frame_or_characteristic_is_refused(self):
        w = FakeWatch()
        for uuid, payload in [
            (p.SETTINGS_CHAR, b"\x01\x01"),
            (p.SETTINGS_CHAR, b"\x1a\x00"),
            ("26eb0023-b012-49a8-b1f8-394fb2032b0f", b"\x01\x02"),
            ("26eb0024-b012-49a8-b1f8-394fb2032b0f", b"\x01\x00"),
        ]:
            with self.assertRaises(p.ProbeRefused):
                asyncio.run(p.checked_write(w, uuid, payload))
        self.assertEqual(w.writes, [])


if __name__ == "__main__":
    unittest.main()
