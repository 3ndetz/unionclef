"""An empty crafting grid is still a blocking screen."""
import sys
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
from uctest.scenarios_craft import (CraftBirchGrid, CraftKeepSticks, CraftLeaveTable,
                                    CraftPackPicks, CraftSplitSticks, CraftTightSticks, GamerBirchStart)


class PersonalGridTests(unittest.TestCase):
    @patch("uctest.movement_trace.drain")
    def test_gamer_birch_needs_the_grid_real_outputs_and_play_after_the_table(self, drain):
        test = GamerBirchStart()
        scores = {obj: 1 for obj in test.objectives}
        ctx = SimpleNamespace(geo=dict(ready=True, scores=scores), deaths=lambda: 0)
        row = dict(seq=1, event="end-client-tick", tableOpen=False, personalGrid=4,
                   cursorEmpty=True)
        drain.return_value = [row, dict(row, seq=2, tableOpen=True),
                              dict(row, seq=3, personalGrid=0, cursorEmpty=False)]
        test.drive_tick(ctx, 1)
        self.assertFalse(all(c.ok for c in test.judge(ctx)))
        drain.return_value = [dict(row, seq=4, personalGrid=0)]
        test.drive_tick(ctx, 2)
        self.assertTrue(all(c.ok for c in test.judge(ctx)))
        for key in scores:
            with self.subTest(key=key):
                ctx.geo["scores"] = dict(scores, **{key: None})
                self.assertFalse(all(c.ok for c in test.judge(ctx)))
        ctx.geo["scores"] = scores
        ctx.geo["grid"] = 3
        self.assertFalse(all(c.ok for c in test.judge(ctx)))

    @patch("uctest.scenarios_craft.inventory_counts")
    @patch("uctest.movement_trace.drain")
    def test_wait_for_idle_with_no_ingredients_or_cursor_before_second_order(self, drain, counts):
        test = CraftBirchGrid()
        ctx = SimpleNamespace(geo=dict(orders=list(test.orders()), completed=[], initial=True),
                              bot=Mock(), deaths=lambda: 0)
        row = dict(seq=1, event="end-client-tick", tableOpen=False, personalGrid=4,
                   tasks=["CraftInInventoryTask"], cursorEmpty=True)
        idle = dict(row, personalGrid=0, tasks=[])
        drain.return_value = [row, dict(row, seq=2, personalGrid=0), dict(idle, seq=3, cursorEmpty=False)]
        counts.return_value = {"minecraft:crafting_table": 1}
        test.drive_tick(ctx, 1)
        ctx.bot.cmd.assert_not_called()
        drain.return_value = [dict(idle, seq=4)]
        test.drive_tick(ctx, 2)
        ctx.bot.cmd.assert_called_once_with("@get stick 4")
        self.assertFalse(test.early_stop(ctx))
        counts.return_value = test.expected()
        drain.return_value = [dict(row, seq=5, personalGrid=2), dict(idle, seq=6)]
        test.drive_tick(ctx, 3)
        self.assertTrue(test.early_stop(ctx))
        self.assertTrue(all(c.ok for c in test.judge(ctx)))
        ctx.geo["used_table"] = True
        self.assertFalse(all(c.ok for c in test.judge(ctx)))

    def test_only_the_overflow_case_may_free_a_slot(self):
        for test, sticks, sand in [(CraftSplitSticks(), 128, True), (CraftTightSticks(), 130, False)]:
            items = test.expected()
            self.assertEqual(sticks, items["minecraft:stick"])
            self.assertEqual(sand, "minecraft:sand" in items)
            self.assertEqual(4, items["minecraft:birch_planks"])
            self.assertEqual(sum((n+63)//64 for n in items.values()), 36)


class LeaveTableTests(unittest.TestCase):
    def setUp(self):
        self.case = CraftLeaveTable()
        self.ctx = SimpleNamespace(geo={"ready": True, "table": True}, bot=Mock(), deaths=lambda: 0)
        self.items = {"minecraft:stone_pickaxe": 1, "minecraft:cobblestone": 308, "minecraft:ender_pearl": 14}

    def passed(self):
        return all(c.ok for c in self.case.judge(self.ctx))

    def test_exactly_full_before_the_craft(self):
        self.assertEqual(sum((n+63)//64 for n in self.case.starting_items().values()), 36)

    def test_batch_waits_for_both_picks_and_rejects_lost_pearls(self):
        self.case = CraftPackPicks()
        items = self.case.starting_items()
        self.assertEqual(sum((n+63)//64 for n in items.values()), 36)
        with patch("uctest.movement_trace.drain", return_value=[]), \
                patch("uctest.scenarios_craft.inventory_counts", return_value=items):
            self.ctx.bot.py.call.return_value = {"open": False}
            for n in (1, 2):
                items["minecraft:stone_pickaxe"] = n
                self.case.drive_tick(self.ctx, float(n))
                self.ctx.bot.cmd.assert_not_called()
            items["minecraft:stone_pickaxe"] = 3
            items["minecraft:cobblestone"] -= 6
            del items["minecraft:stick"], items["minecraft:sand"]
            self.case.drive_tick(self.ctx, 3.0)
            self.ctx.bot.cmd.assert_called_once_with("@goto 10 -60 0")
            self.ctx.geo.update(table_open=True, arrival=True)
            self.assertTrue(self.passed())
            items["minecraft:ender_pearl"] -= 1
            self.assertFalse(self.passed())

    def test_two_sticks_left_on_the_ground_fail_the_craft_gate(self):
        self.case = CraftKeepSticks()
        items = self.case.starting_items()
        self.assertEqual(sum((n+63)//64 for n in items.values()), 36)
        items.update(self.items)
        self.ctx.geo.update(table_open=True, pick=4, walk=5, arrival=True, items=items)
        del items["minecraft:stick"]
        self.assertFalse(self.passed())
        items["minecraft:stick"] = 2
        del items["minecraft:sand"]
        self.assertTrue(self.passed())
        items["minecraft:netherrack"] -= 64
        self.assertFalse(self.passed())
        items["minecraft:netherrack"] += 64
        del self.ctx.geo["table_open"]
        self.assertFalse(self.passed())

    def test_do_not_dismiss_the_grid_by_sending_a_replacement_command(self):
        ctx = self.ctx
        with patch("uctest.scenarios_craft.inventory_counts", return_value=self.items), \
                patch("uctest.movement_trace.drain") as trace:
            trace.return_value = []
            ctx.bot.py.call.return_value = {"open": True, "title": "Crafting"}
            self.case.drive_tick(ctx, 3.0)
            self.assertFalse(self.passed())
            ctx.bot.cmd.assert_not_called()
            ctx.bot.py.call.return_value = {"open": False}
            self.case.drive_tick(ctx, 5.0)
            self.assertFalse(self.passed())
            trace.return_value = [dict(event="end-client-tick", pos=[10.2, -60, 0.6], ground=True)]
            self.case.drive_tick(ctx, 8.0)
            ctx.bot.cmd.assert_called_once_with("@goto 10 -60 0")
            self.assertTrue(self.passed())
            for key in ("ready", "table", "pick", "walk", "arrival", "items"):
                value = ctx.geo.pop(key)
                self.assertFalse(self.passed())
                ctx.geo[key] = value
            self.items["minecraft:ender_pearl"] = 13
            self.assertFalse(self.passed())
