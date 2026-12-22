"""Bounds for the shelf and local crafting judgements. No gameplay claims."""
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, patch

from uctest.arena import STAND_Y
from uctest.scenarios_craft import CraftSpareTable
from uctest.scenarios_mob import (MobEndermenForestShelf, MobEndermenLowRoof,
                                  MobEndermenNeighbour, MobEndermenPostEdge, MobEndermenReturn)


class PostEdgeTests(unittest.TestCase):
    def observe(self, ctx, *rows):
        with patch("uctest.scenarios_mob.movement_trace.drain", return_value=rows):
            MobEndermenPostEdge.observe(ctx)

    def test_records_the_first_chase_and_flight_across_pages(self):
        ctx = SimpleNamespace(geo={})
        step = dict(event="end-client-tick", pos=[-0.8, STAND_Y, 0.4], hp=16,
                    tasks=["KillEndermanTask", "EndermanShelterTask", "GetToBlockTask"], ground=True)
        chase = dict(step, tasks=["KillEntitiesTask", "KillEntityTask"])
        self.observe(ctx, dict(chase, seq=1), dict(step, seq=2, event="drive-stop"),
                     dict(step, seq=3, ground=False), dict(step, seq=4, pos=[0.1, STAND_Y, 0.5]))
        self.assertNotIn("centres", ctx.geo)
        self.assertNotIn("handoffs", ctx.geo)
        self.observe(ctx, dict(step, seq=5))
        self.assertNotIn("centres", ctx.geo)
        self.observe(ctx, dict(step, seq=6, tasks=["EndermanShelterTask"]),
                     dict(chase, seq=7), dict(chase, seq=8),
                     dict(step, seq=9, hp=4, tasks=["RunAwayFromHostilesTask"]))
        self.assertEqual(ctx.geo["centres"][(-1, 0)][0], 6)
        entry, last, first = ctx.geo["handoffs"]["KillEntitiesTask"]
        self.assertEqual((entry[0], last[0], first[0]), (5, 6, 7))
        self.assertEqual(ctx.geo["handoffs"]["RunAwayFromHostilesTask"][-1][-1], 4)

    @patch.object(MobEndermenLowRoof, "judge", return_value=())
    def test_return_needs_a_displacement_then_a_grounded_hold_without_a_chase(self, _):
        test = MobEndermenReturn()
        ctx = SimpleNamespace(geo={})
        edge = dict(seq=1, event="end-client-tick", pos=[-0.08, STAND_Y, 0.5], hp=16,
                    ground=True, tasks=["EndermanShelterTask"])
        hold = dict(edge, pos=[0.1, STAND_Y, 0.5])
        self.observe(ctx, edge, dict(hold, seq=2))
        self.assertNotIn("at_edge", ctx.geo)
        self.observe(ctx, dict(edge, seq=3, tasks=["EndermanShelterTask", "PlaceBlockTask"]))
        self.assertNotIn("centres", ctx.geo)
        ctx.geo["correction"] = 3
        self.observe(ctx, dict(edge, seq=4, age=201, keys="......."),
                     dict(hold, seq=5, age=202, keys="F...S..", ground=False))
        self.assertEqual([True, False, False], [c.ok for c in test.judge(ctx)])
        self.observe(ctx, dict(hold, seq=6, age=203, keys="......."))
        self.assertEqual([True, True, False], [c.ok for c in test.judge(ctx)])
        self.observe(ctx, *(dict(hold, seq=i, age=i+197, keys=".......") for i in range(7, 26)))
        self.assertTrue(all(c.ok for c in test.judge(ctx)))
        self.observe(ctx, dict(hold, seq=26, age=223, keys=".......", tasks=["KillEntitiesTask"]))
        self.assertFalse(all(c.ok for c in test.judge(ctx)))

    def test_spawn_is_not_the_verified_neighbour(self):
        ctx = SimpleNamespace(geo={}, rcon=Mock())
        ctx.rcon.cmd.side_effect = ["Test passed"] * 2
        step = dict(seq=1, event="end-client-tick", pos=[0.5, STAND_Y, 1.5], hp=16,
                    ground=True, tasks=["EndermanShelterTask"])
        self.observe(ctx, step)
        with patch.object(MobEndermenLowRoof, "judge", return_value=[]):
            self.assertFalse(all(c.ok for c in MobEndermenPostEdge().judge(ctx)))
            self.observe(ctx, dict(step, seq=2, pos=[-0.999, STAND_Y, 0.0]))
            self.assertTrue(all(c.ok for c in MobEndermenPostEdge().judge(ctx)))


class ShelfTests(unittest.TestCase):
    def criteria(self, positions, stats="dmgTaken=0.0 dw=0/0.0/0/0/0/0", spawned=1):
        bot = Mock()
        bot.pos.return_value = positions[-1] if positions else None
        bot.py.try_call.return_value = (True, stats)
        ctx = SimpleNamespace(geo={"spawned": spawned}, bot=bot, samples=[{"bot": p} for p in positions])
        return [c.ok for c in MobEndermenForestShelf().judge(ctx)]

    def test_requires_an_observed_landing_and_live_counters(self):
        shelf = (12.5, STAND_Y + 7, 0.5)
        self.assertTrue(all(self.criteria([shelf])))
        for samples in ([], [None], [(12, STAND_Y, 0)], [(9, STAND_Y + 7, 0)],
                        [(12, STAND_Y + 7, 8)], [(-25, STAND_Y, 0), shelf]):
            self.assertFalse(all(self.criteria(samples)))
        self.assertFalse(all(self.criteria([shelf], spawned=0)))
        self.assertFalse(all(self.criteria([shelf], stats="dmgTaken=0.0")))
        self.assertFalse(all(self.criteria([shelf], stats="dmgTaken=0.0 dw=1/3.0/0/0/0/0")))


class NeighbourTests(unittest.TestCase):
    def test_requires_a_real_health_reading(self):
        ctx = Mock()
        scenario = MobEndermenNeighbour()
        for value, expected in (("Health: 20.0f", 20), ("Health: 19.5f", 19.5),
                                ("No entity was found", None), (None, None)):
            ctx.rcon.cmd.return_value = value
            self.assertEqual(expected, scenario.health(ctx))

    @patch.object(MobEndermenLowRoof, "judge", return_value=())
    def test_requires_an_observed_switch_and_unhurt_neighbour(self, _):
        ctx = Mock()
        ctx.geo = {"neutral_before": 20}
        for hp, axe, expected in ((20, 1, True), (20, 0, False), (20, None, False),
                                  (19, 1, False), (None, 1, False)):
            ctx.rcon.cmd.return_value = f"Health: {hp}f"
            ctx.rcon.score.side_effect = [8, axe]
            self.assertEqual(expected, all(c.ok for c in MobEndermenNeighbour().judge(ctx)))


class TableTests(unittest.TestCase):
    def criteria(self, item="furnace", coal="coal", fuel=16, stats="tblLocal=1", tables=1, far=False):
        slots = [dict(index=i, empty=True) for i in range(43)]
        slots[0].update(empty=False, item="minecraft:" + item, count=1)
        slots[1].update(empty=False, item="minecraft:" + coal, count=2)
        replies = {"getInventoryFull": {"ok": True, "slots": slots},
                   "inventoryFuelSmelts": fuel, "placeStats": stats}
        bot, rcon = Mock(), Mock()
        bot.pos.return_value = (0.5, STAND_Y, 0.5)
        bot.py.try_call.side_effect = lambda method: (True, replies[method])
        rcon.cmd.side_effect = ["Test passed", f"Successfully filled {tables} blocks"]
        samples = [{"bot": (0.5, STAND_Y, 26.5)}] if far else []
        ctx = SimpleNamespace(bot=bot, rcon=rcon, samples=samples)
        return [c.ok for c in CraftSpareTable().judge(ctx)]

    def test_local_table_needs_the_expected_kit_and_a_real_choice(self):
        self.assertTrue(all(self.criteria()))
        for kwargs in (dict(item="blast_furnace"), dict(coal="charcoal"), dict(fuel=32),
                       dict(stats="tblLocal=0"), dict(stats=""), dict(tables=11), dict(far=True)):
            self.assertFalse(all(self.criteria(**kwargs)), kwargs)


if __name__ == "__main__":
    unittest.main()
