"""Keep the vine crossing verdict tied to observations on both shelves."""

import unittest
from unittest.mock import Mock

from uctest.scenarios_nav import NavVineGap


class VineGapTests(unittest.TestCase):
    def setUp(self):
        self.course = NavVineGap()
        self.y = self.course.start_y
        self.ctx = Mock(geo={"goal": (14, self.y, 0), "reached_at": 4.0},
                        freeze_windows=0, self_falls=0, samples=[])

    def test_bad_gap_stops_before_moving(self):
        self.ctx.rcon.cmd.side_effect = ["Test passed", "Test passed", "Test failed"]
        with self.assertRaises(RuntimeError):
            self.course.drive_start(self.ctx)
        self.ctx.bot.cmd.assert_not_called()

    def passed(self, points, hp=20):
        self.ctx.samples = [{"bot": (x, y, 0.5), "bot_hp": hp} for x, y in points]
        return all(c.ok for c in self.course.judge(self.ctx))

    def test_goal_radius_alone_does_not_end_the_observation(self):
        for pos, stop in ((None, False), ((14.4, self.y + 1.15, 0.5), False),
                          ((14.4, self.y, 0.5), True), ((5.2, self.y - 6, 0.5), True)):
            self.ctx.samples.append({"bot": pos})
            self.assertEqual(self.course.early_stop(self.ctx), stop)
        self.ctx.geo.pop("reached_at")
        self.ctx.samples.append({"bot": (8.5, self.y, 0.5)})
        self.assertFalse(self.course.early_stop(self.ctx))

    def test_require_the_far_shelf_without_a_drop(self):
        lip, goal = (3.5, self.y), (14.5, self.y)
        self.assertFalse(self.passed([lip, goal]))
        self.ctx.bot.pos.return_value = (4.5, self.y - 9, 0.5)
        self.ctx.rcon.cmd.return_value = "Test passed"
        with self.assertRaises(RuntimeError):
            self.course.drive_start(self.ctx)
        self.ctx.bot.cmd.assert_not_called()
        self.ctx.bot.pos.return_value = (0.5, self.y, 0.5)
        self.course.drive_start(self.ctx)
        self.assertTrue(self.passed([lip, goal]))
        self.assertTrue(self.passed([goal]))
        self.assertFalse(self.passed([]))
        self.assertFalse(self.passed([lip, (8.5, self.y + 1)]))
        self.assertFalse(self.passed([lip, (6.5, self.y - 3), goal]))
        self.assertFalse(self.passed([lip, goal], hp=None))
        self.assertFalse(self.passed([lip, goal], hp=16))
        self.ctx.geo.pop("reached_at")
        self.assertFalse(self.passed([lip, goal]))
        self.assertFalse(self.course.early_stop(self.ctx))
        self.assertFalse(self.passed([lip, (6.5, self.y - 3)]))
        self.assertTrue(self.course.early_stop(self.ctx))
