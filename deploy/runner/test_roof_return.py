"""Reconstruct shelter handoffs from a paged client trace."""
from types import SimpleNamespace
import unittest
from unittest.mock import patch

from uctest.arena import STAND_Y
from uctest.scenarios_mob import MobEndermenReturn


class RoofReturnTests(unittest.TestCase):
    def setUp(self):
        self.trial = MobEndermenReturn()
        self.ctx = SimpleNamespace(geo={"correction": 40})
        self.hold = dict(event="end-client-tick", pos=(0.5, STAND_Y, 0.5), ground=True,
                         seq=43, hp=15, tasks=["KillEndermanTask", "EndermanShelterTask"])
        self.edge = dict(self.hold, pos=(-0.08, STAND_Y, 0.5), ground=False, seq=41,
                         tasks=self.hold["tasks"] + ["GetToBlockTask"])

    def feed(self, *rows):
        with patch("uctest.movement_trace.drain", return_value=rows):
            self.trial.observe(self.ctx)

    def test_require_the_actual_correction_then_a_grounded_hold(self):
        self.feed(dict(self.edge, seq=40), dict(self.edge, pos=(-0.4, STAND_Y, 0.5), ground=True))
        self.assertNotIn("at_edge", self.ctx.geo)
        self.feed(self.edge, dict(self.hold, seq=42, ground=False))
        self.assertEqual(self.ctx.geo["at_edge"][0], 41)
        self.assertNotIn("returned", self.ctx.geo)
        self.feed(self.hold)
        self.assertEqual(self.ctx.geo["returned"][0], 43)

    def test_one_chase_tick_remains_visible_after_recovery(self):
        self.feed(self.edge, dict(self.hold, seq=42, tasks=["KillEntitiesTask", "KillEntityTask"]))
        self.feed(self.hold, dict(self.hold, seq=44, tasks=[]))
        first = self.ctx.geo["handoffs"]["KillEntitiesTask"]
        self.assertEqual([r[0] for r in first], [41, 41, 42])
        self.assertEqual(self.ctx.geo["returned"][0], 43)

    def test_settling_uses_age_and_needs_twenty_unbroken_ticks(self):
        def row(age, **extra):
            return dict(dict(self.hold, keys=".......", seq=age*3, age=age), **extra)
        self.feed(dict(self.edge, age=100, keys="......."), row(101, keys="F...S.."))
        self.feed(*(row(age) for age in range(102, 110)))
        self.feed(row(110, pos=(1.006, STAND_Y, 0.5)))
        self.feed(*(row(age) for age in range(111, 130)))
        self.feed(*(row(age) for age in range(131, 150)))
        self.assertNotIn("settled_ticks", self.ctx.geo)
        self.feed(row(150))
        self.assertEqual(self.ctx.geo["first_key_ticks"], 1)
        self.assertEqual(self.ctx.geo["settled_ticks"], 31)

    def test_building_and_approaching_do_not_count_as_holding(self):
        self.feed(self.edge, dict(self.hold, tasks=self.edge["tasks"]),
                  dict(self.hold, seq=44, tasks=self.hold["tasks"] + ["PlaceBlockTask"]))
        self.assertNotIn("returned", self.ctx.geo)
