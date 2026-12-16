"""An approach, a lost pearl or a stale position cannot prove a gateway crossing."""
import sys
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
from uctest.scenarios_end import EndGatewayTransit


class GatewayObservationTests(unittest.TestCase):
    def setUp(self):
        self.course = EndGatewayTransit()
        self.ctx = SimpleNamespace(geo=dict(dim_at_start="END", start_pearls=1,
                                            start_pos=(0.5, 78, 0.5), end_pearls=0,
                                            end_dim="minecraft:the_end", reached_at=6.5,
                                            end_pos=(840.5, 90, 8.5)),
                                   samples=[], deaths=Mock(return_value=0),
                                   bot=Mock(name="tester"), rcon=Mock())

    def accepted(self):
        checks = list(self.course.judge(self.ctx))
        return len(checks) == 4 and all(c.ok for c in checks)

    def test_each_observation_required(self):
        self.assertTrue(self.accepted())
        for key in list(self.ctx.geo):
            value = self.ctx.geo.pop(key)
            self.assertFalse(self.accepted(), key)
            self.ctx.geo[key] = value

    def test_wrong_entrance_exit_dimension_count_or_death(self):
        for key, wrong in (("start_pearls", 2), ("end_pearls", 1), ("start_pos", (840, 90, 8)),
                           ("end_dim", "minecraft:overworld"), ("dim_at_start", "friend"),
                           ("end_pos", (24.5, 78, 0.5)), ("end_pos", (840, 60, 8)),
                           ("end_pos", (840, 90, 17)), ("end_pos", (923, 90, 8))):
            original = self.ctx.geo[key]
            self.ctx.geo[key] = wrong
            self.assertFalse(self.accepted(), (key, wrong))
            self.ctx.geo[key] = original
        self.ctx.deaths.return_value = 1
        self.assertFalse(self.accepted())

    def test_approach_is_not_a_crossing(self):
        self.ctx.geo.pop("reached_at")
        for pos in (None, (23, 78, 0.5), (26, 79, 0), (841, 105, 8)):
            self.ctx.samples.append(dict(bot=pos))
            self.course.drive_tick(self.ctx, 5)
            self.assertFalse(self.course.early_stop(self.ctx), pos)
        self.ctx.samples.append(dict(bot=(840.5, 90, 8.5)))
        self.course.drive_tick(self.ctx, 8)
        self.assertTrue(self.course.early_stop(self.ctx))

    @patch("uctest.scenarios_end.time.sleep")
    def test_cannot_start_without_known_pearl_count(self, sleep):
        self.ctx.bot.py.try_call.return_value = False, None
        self.ctx.bot.pos.return_value = (0.5, 78, 0.5)
        with patch.object(self.course, "_dimension", return_value="END"):
            with self.assertRaises(RuntimeError):
                self.course.drive_start(self.ctx)
        self.ctx.bot.cmd.assert_not_called()
