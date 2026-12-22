"""An exploration pass needs a real route and a measured displacement."""
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, patch

from uctest.arena import STAND_Y
from uctest.scenarios_nav import NavBridgeGoal, NavExploreBend, NavExploreChunks, NavLavaLip, NavLavaRejoin


START = (0.5, STAND_Y, 0.5)
GOAL = (32.5, STAND_Y, 0.5)


class ExplorationTests(unittest.TestCase):
    def passes(self, positions, *, departure=START, chat=("Chunk search from [0, 0]",)):
        course = NavExploreChunks()
        ctx = SimpleNamespace(geo={}, bot=Mock(), samples=[], chat_lines=lambda: chat)
        ctx.bot.pos.return_value = departure
        course.drive_start(ctx)
        ctx.bot.cmd.assert_called_once_with("@test explorechunks")
        for t, pos in enumerate(positions):
            ctx.samples.append({"bot": pos})
            course.drive_tick(ctx, t)
            if course.early_stop(ctx):
                break
        return all(c.ok for c in course.judge(ctx))

    def test_last_bridge_cell_needs_support_release_and_a_committed_traverse(self):
        c = NavBridgeGoal()
        g = dict(ready=True, entries0=1, entries1=1, floor=True)
        ctx = SimpleNamespace(geo=g, deaths=lambda: 0)
        base = dict(event="end-client-tick", pos=[16.2, c.y, 0.5], seq=21, ground=True,
                    hp=20, lava=False, queue=False, navigator=False, keys=".......")
        edge = dict(base, queue=True, queueSafeToCancel=False, navigator=True,
                    navigatorGoal=f"(16.5, {float(c.y)}, 0.5)",
                    queueMovement="MovementTraverse", queueTo=f"16, {c.y}, 0", keys="......C")
        with patch("uctest.movement_trace.drain", return_value=[edge] + [base] * 19):
            c.observe(ctx)
        self.assertFalse(c.early_stop(ctx))
        with patch("uctest.movement_trace.drain", return_value=[base]):
            c.observe(ctx)
        self.assertTrue(c.early_stop(ctx))
        self.assertTrue(all(k.ok for k in c.judge(ctx)))
        g["foreign"] = (78, "(32.5, 65.0, 0.5)")
        self.assertFalse(all(k.ok for k in c.judge(ctx)))
        g.pop("foreign")
        for key in ("floor", "rest", "ready", "entries0", "entries1", "committed", "seen_goal"):
            old = g.pop(key)
            self.assertFalse(all(k.ok for k in c.judge(ctx)))
            g[key] = old
        with patch("uctest.movement_trace.drain", return_value=[dict(base, lava=True)]):
            c.observe(ctx)
        self.assertFalse(all(k.ok for k in c.judge(ctx)))

    def test_radius_requires_progress_in_the_arena(self):
        self.assertFalse(self.passes([GOAL], departure=(1, STAND_Y, 0.5)))
        for pos in (GOAL, (-31.5, STAND_Y, 0.5), (24, STAND_Y, -24)):
            self.assertTrue(self.passes([START, pos]))
        for pos in (None, (32.4, STAND_Y, 0.5), (38, STAND_Y + 1, 0.5),
                    (52, STAND_Y, 0.5), (5, STAND_Y, -9)):
            self.assertFalse(self.passes([START, pos]))

    def test_rejects_bad_spawn_fall_or_missing_route(self):
        for start in (None, (0.5, STAND_Y + 1, 0.5), (-40, STAND_Y, 0.5)):
            self.assertFalse(self.passes([GOAL], departure=start))
        self.assertFalse(self.passes([(20, STAND_Y - 1, 0), GOAL]))
        self.assertFalse(self.passes([GOAL], chat=("@test explorechunks",)))

    def test_descent_requires_both_the_last_support_and_a_new_guard_observation(self):
        course = NavLavaLip()
        y = course.start_y - 1
        landing = (-1.6, y, 4.2)
        for pos, held, lava, expected in ((landing, 5, 0, True), (landing, 3, 0, False),
                                         (landing, None, 0, False), (None, 5, 0, False),
                                         (landing, 5, 1, False), ((-1.6, y + 0.4, 4), 5, 0, False),
                                         ((-1.6, y, 3.9), 5, 0, False)):
            ctx = SimpleNamespace(geo={}, bot=Mock(), self_falls=0, freeze_windows=0,
                                  samples=[{"bot": landing, "bot_hp": 20}])
            course.build(Mock(), ctx)
            ctx.bot.pos.side_effect = [(-0.65, course.start_y, 1.3), pos]
            ctx.bot.py.call.side_effect = [{"landingsHeld": 3}, {"landingsHeld": held}]
            ctx.bot.py.try_call.side_effect = [(True, {"entries": 0}), (True, {"entries": lava})]
            course.drive_start(ctx)
            ctx.bot.cmd.assert_called_once_with(f"@goto -2 {y} 4")
            course.drive_tick(ctx, 3)
            self.assertEqual(all(c.ok for c in course.judge(ctx)), expected, (pos, held, lava))

    def test_rejoin_rejects_a_dry_start_or_a_missing_recovery(self):
        course = NavLavaRejoin()
        for start, ticks, expected in ((course.edge, 4, True), (None, 4, False),
                                       ((1.5, STAND_Y, .5), 4, False),
                                       (course.edge, None, False), (course.edge, 2, False)):
            ctx = SimpleNamespace(geo={}, bot=Mock(), self_falls=0, freeze_windows=0, rcon=Mock(),
                                  samples=[{"bot": (-5, STAND_Y + 1, 1), "bot_hp": 20}])
            course.build(Mock(), ctx)
            ctx.bot.pos.return_value = start
            ctx.bot.py.call.side_effect = [{"supportRecoveryTicks": 2}, {"supportRecoveryTicks": ticks}]
            ctx.bot.py.try_call.return_value = (True, {"entries": 3})
            course.drive_start(ctx)
            course.drive_tick(ctx, 3)
            self.assertEqual(all(c.ok for c in course.judge(ctx)), expected, (start, ticks))

    def test_bend_needs_observed_lava_entries_and_health(self):
        course = NavExploreBend()
        for initial, final, hp, expected in ((2, 2, 20, True), (2, 3, 20, False),
                                             (None, None, 20, False), (2, 2, None, False),
                                             (2, 2, 18, False)):
            ctx = SimpleNamespace(geo={}, bot=Mock(), samples=[], chat_lines=lambda: ["Chunk search from "])
            ctx.bot.pos.return_value = (0.5, course.start_y, 0.59)
            ctx.bot.py.call.side_effect = [{"entries": initial}, {"entries": final}]
            course.drive_start(ctx)
            ctx.samples.append({"bot": (34.5, course.start_y, -1.5), "bot_hp": hp})
            course.drive_tick(ctx, 10)
            self.assertEqual(expected, all(c.ok for c in course.judge(ctx)))
