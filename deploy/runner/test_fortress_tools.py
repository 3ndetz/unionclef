"""Check both the material balance and the order of the two crafting grids."""
import unittest
from unittest.mock import Mock, patch

from uctest.scenarios_craft import CraftFortressTools


class FortressToolsTests(unittest.TestCase):
    def setUp(self):
        self.trial = CraftFortressTools()
        self.ctx = Mock(geo={})
        self.ctx.deaths.return_value = 0

    def feed(self, rows):
        with patch("uctest.movement_trace.drain", return_value=rows), patch(
                "uctest.scenarios_craft.inventory_counts", return_value=self.trial.expected()):
            self.trial.drive_tick(self.ctx, 1)
        return all(c.ok for c in self.trial.judge(self.ctx))

    def test_exact_balance(self):
        self.assertEqual(self.trial.expected(), {
            "minecraft:warped_planks": 1, "minecraft:cobblestone": 56,
            "minecraft:ender_pearl": 14, "minecraft:stone_axe": 1,
            "minecraft:netherrack": 1792, "minecraft:stone_pickaxe": 2,
            "minecraft:stone_sword": 1, "minecraft:stick": 3,
        })

    def test_order_and_release(self):
        tick = dict(event="end-client-tick", tableOpen=False, cursorEmpty=True, tasks=[])
        grid = dict(tick, personalGrid=1, seq=8)
        table = dict(tick, tableOpen=True, seq=56)
        done = dict(tick, personalGrid=0, seq=122)
        self.assertFalse(self.feed([grid, table, dict(done, cursorEmpty=False)]))
        self.assertFalse(self.trial.early_stop(self.ctx))
        self.assertTrue(self.feed([done]))
        self.assertTrue(self.trial.early_stop(self.ctx))
        self.ctx.geo["items"]["minecraft:ender_pearl"] -= 1
        self.assertFalse(all(c.ok for c in self.trial.judge(self.ctx)))
        self.ctx.geo = {}
        self.assertFalse(self.feed([table, dict(grid, seq=60), done]))
        self.ctx.geo = {}
        self.assertFalse(self.feed([grid, done]))
