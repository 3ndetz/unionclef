"""An empty ship frame matters only when the survival inventory and the other frame agree."""
import sys
import unittest
from pathlib import Path
from types import SimpleNamespace
from unittest.mock import Mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
from uctest.scenarios_end import EndShipWings


class ShipObservationTests(unittest.TestCase):
    def setUp(self):
        self.course = EndShipWings()
        self.ctx = SimpleNamespace(geo=dict(dim_at_start="minecraft:the_end", frames_ready=True,
                                            start_wings=0, end_wings=1, end_frames=(False, True)),
                                   rcon=Mock(), bot=SimpleNamespace(py=Mock()))

    def accepted(self):
        checks = list(self.course.judge(self.ctx))
        return len(checks) == 3 and all(c.ok for c in checks)

    def test_only_the_ship_frame_emptied(self):
        self.assertTrue(self.accepted())
        for wrong in [(True, False), (False, False), (None, True), (False, None), (True, True)]:
            self.ctx.geo["end_frames"] = wrong
            self.assertFalse(self.accepted(), wrong)

    def test_dimension_must_be_the_end(self):
        for dim in ("END", "minecraft:the_end", "the_end"):
            self.ctx.geo["dim_at_start"] = dim
            self.assertTrue(self.accepted(), dim)
        for dim in (None, "minecraft:overworld", "endless", "mod:outer_end"):
            self.ctx.geo["dim_at_start"] = dim
            self.assertFalse(self.accepted(), dim)

    def test_setup_and_end_observations_required(self):
        for key in ["dim_at_start", "frames_ready", "start_wings", "end_wings", "end_frames"]:
            original = self.ctx.geo.pop(key)
            self.assertFalse(self.accepted(), key)
            self.ctx.geo[key] = original

    def test_missing_frame_does_not_count_as_an_empty_frame(self):
        tag = self.course.target
        read = self.ctx.rcon.cmd
        read.return_value = "No entity was found"
        self.assertIsNone(self.course.frame(self.ctx, tag))
        read.return_value = 'Item Frame has the following entity data: {Tags: ["' + tag + '"]}'
        self.assertIs(self.course.frame(self.ctx, tag), False)
        read.return_value = read.return_value[:-1] + ', Item: {count: 1, id: "minecraft:elytra"}}'
        self.assertIs(self.course.frame(self.ctx, tag), True)

    def test_both_equipped_and_packed_wings_count(self):
        for slot in (1, 38):
            slots = [dict(index=i, empty=True) for i in range(43)]
            slots[slot].update(empty=False, item="minecraft:elytra", count=1)
            self.ctx.bot.py.try_call.return_value = True, dict(ok=True, slots=slots)
            self.assertEqual(self.course.wings(self.ctx), 1)
        self.ctx.bot.py.try_call.return_value = False, None
        self.assertIsNone(self.course.wings(self.ctx))
