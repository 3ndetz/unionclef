"""An approach, a lost pearl or a stale position cannot prove a gateway crossing."""
import sys
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
from uctest.scenarios_end import EndGatewaySearch, EndGatewayTransit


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

    def test_tick_trace_fills_a_gap_between_polls_without_accepting_a_lateral_miss(self):
        course = EndGatewaySearch()
        def row(seq, x, z):
            return dict(seq=seq, event="end-client-tick", pos=[x, 74, z])

        with patch("uctest.movement_trace.drain", return_value=[
                row(1, 84, 0), row(2, 94, 10), row(3, 840.5, 8.5)]):
            course.observe_approach(self.ctx)
        self.assertNotIn("near_gate", self.ctx.geo)
        with patch("uctest.movement_trace.drain", return_value=[
                row(4, 92.4, 0.5), row(5, 93, 0.5), row(6, 840.5, 8.5)]):
            course.observe_approach(self.ctx)
        self.assertEqual(self.ctx.geo["near_gate"], dict(seq=4, pos=[92.4, 74, 0.5]))

    def test_surfaces_cleared_even_if_final_trace_is_incomplete(self):
        c = EndGatewaySearch()
        self.ctx.geo["live_search_surfaces"] = True
        with patch.object(c, "observe_approach", side_effect=RuntimeError("gap")), \
                patch.object(EndGatewayTransit, "drive_stop") as release:
            with self.assertRaisesRegex(RuntimeError, "gap"):
                c.drive_stop(self.ctx)
        c.clear_surfaces(self.ctx)
        self.assertEqual(self.ctx.rcon.cmd.call_count, 2)
        release.assert_called_once_with(self.ctx)

    def test_gateway_search_arms_on_a_real_exit_and_a_hidden_gateway(self):
        c = EndGatewaySearch()
        self.ctx.geo.update(start_pos=(-47.5, 74, 0.5), exit_view="minecraft:end_portal",
                            gate_view="minecraft:air", gate_exists=True, near_gate=34)
        def passed():
            checks = list(c.judge(self.ctx))
            return len(checks) == 6 and all(item.ok for item in checks)
        self.assertTrue(passed())
        for key, wrong in (("gate_view", "minecraft:end_gateway"), ("gate_view", None),
                           ("exit_view", "minecraft:air"), ("gate_exists", False), ("near_gate", None)):
            saved = self.ctx.geo[key]
            self.ctx.geo[key] = wrong
            self.assertFalse(passed(), key)
            self.ctx.geo[key] = saved
        self.ctx.geo["went_home"] = 20
        self.assertFalse(passed())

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
