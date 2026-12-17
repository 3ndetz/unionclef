"""An incomplete client trace or a retry must not stand in for the measured event."""
import json
from pathlib import Path
import sys
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, call, patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
from uctest import movement_trace


class MovementTraceTests(unittest.TestCase):
    def setUp(self):
        folder = tempfile.TemporaryDirectory()
        self.addCleanup(folder.cleanup)
        self.ctx = SimpleNamespace(geo={}, bot=Mock(),
                                   art=SimpleNamespace(path=lambda n: str(Path(folder.name) / n)))

    def test_trace_pages_are_consecutive_and_a_retry_keeps_both_files(self):
        rows = [json.dumps({"seq": i}) for i in (1, 2)]
        bridge = self.ctx.bot.py.call
        paths = []
        for attempt in range(2):
            bridge.side_effect = [True, rows[:1], rows[1:], True]
            with patch.object(movement_trace.time, "time_ns", return_value=12345):
                movement_trace.start(self.ctx, "gateway")
            paths.append(Path(self.ctx.geo["trace_path"]))
            self.assertEqual(list(movement_trace.drain(self.ctx)), [{"seq": 1}])
            self.assertEqual(list(movement_trace.drain(self.ctx)), [{"seq": 2}])
            movement_trace.stop(self.ctx)
            movement_trace.stop(self.ctx)
            self.assertFalse(self.ctx.geo["trace_enabled"])
            self.assertEqual(bridge.call_count, (attempt + 1) * 4)
            self.assertEqual(bridge.call_args_list[-4:], [
                call("setMovementTrace", True), call("getMovementTrace", 0),
                call("getMovementTrace", 1), call("setMovementTrace", False)])
        self.assertNotEqual(*paths)
        for path in paths:
            self.assertEqual(path.read_text().splitlines(), rows)

    def test_reject_gap_and_recording_error(self):
        for row in ({"seq": 2}, {"seq": 1, "error": "no player"}):
            self.ctx.bot.py.call.side_effect = [True, [json.dumps(row)], True]
            movement_trace.start(self.ctx, "bridge")
            with self.assertRaisesRegex(RuntimeError, "incomplete"):
                list(movement_trace.drain(self.ctx))
            movement_trace.stop(self.ctx)


if __name__ == "__main__":
    unittest.main()
