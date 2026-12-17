"""A stalled player and a collapsing shortcut must both fail the gravel gate."""
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, patch

from uctest.scenarios_nav import NavGravelFloor, NavGravelSupported


class GravelFloorTests(unittest.TestCase):
    def setUp(self):
        self.case = NavGravelFloor()
        self.ctx = SimpleNamespace(geo=dict(ready=True, intact=True, wall=True), deaths=lambda: 0)
        self.arrival = dict(event="end-client-tick", pos=(16.5, self.case.y-1, 0.5),
                            hp=20, lava=False, queue=False, executor=False, navigator=False,
                            walker=False, ground=True, keys=".......")
        self.side = dict(self.arrival, pos=(10.5, self.case.y, 2.5))

    def feed(self, *rows):
        with patch("uctest.movement_trace.drain", return_value=rows):
            self.case.drive_tick(self.ctx, 1)

    def accepted(self):
        return all(c.ok for c in self.case.judge(self.ctx))

    def test_cleanup_drains_the_lava_and_keeps_the_floor_until_dry_staging(self):
        self.ctx.rcon = Mock()
        with patch("uctest.movement_trace.stop", side_effect=RuntimeError("trace closed")):
            with self.assertRaises(RuntimeError):
                self.case.cleanup(self.ctx)
        bottom = self.case.y - 7
        self.ctx.rcon.cmd.assert_called_once_with(
            f"fill 9 {bottom} 0 10 {bottom} 0 air replace lava", allow_reject=True)

    def test_suspended_needs_bypass_and_supported_needs_direct_descent(self):
        self.feed(*([self.arrival]*20))
        self.assertFalse(self.accepted())
        self.case = NavGravelSupported()
        self.ctx.geo["wall"] = False
        self.assertTrue(self.accepted())
        self.feed(self.side, *([self.arrival]*20))
        self.assertFalse(self.accepted())
        self.case = NavGravelFloor()
        self.ctx.geo["wall"] = True
        self.assertTrue(self.accepted())
        self.ctx.geo["intact"] = False
        self.assertFalse(self.accepted())

    def test_one_unsafe_or_unsettled_frame_survives_the_summary(self):
        for change in (dict(hp=18), dict(lava=True), dict(pos=(9, self.case.y-2, 0))):
            self.ctx.geo = dict(ready=True, intact=True, wall=True)
            self.feed(dict(self.side, **change), self.side, *([self.arrival]*20))
            self.assertFalse(self.accepted())
        self.ctx.geo = dict(ready=True, intact=True, wall=True)
        self.feed(self.side, *([self.arrival]*19), dict(self.arrival, queue=True), *([self.arrival]*19))
        self.assertFalse(self.accepted())
        self.feed(self.arrival)
        self.assertTrue(self.accepted())
        self.ctx.deaths = lambda: 1
        self.assertFalse(self.accepted())
