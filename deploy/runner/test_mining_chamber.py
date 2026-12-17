"""The chamber must show ore progress as well as a readable, quiet drop ledger."""
from pathlib import Path
from types import SimpleNamespace
import sys
import unittest
from unittest.mock import Mock

sys.path.insert(0, str(Path(__file__).resolve().parent))
from uctest.scenarios_craft import GamerMineChamber, GamerMineIron, GamerMineWorn, MineBridgeLog, _read_score


class ChamberTest(unittest.TestCase):
    def setUp(self):
        self.items = {"minecraft:wooden_pickaxe": 1, "minecraft:stone_pickaxe": 2,
                      "minecraft:sand": 2, "minecraft:coal": 4}
        self.scores = dict.fromkeys(GamerMineChamber.objectives, 0)
        self.scores.update(ucOreMined=4, ucPickMade=1)
        self.ctx = SimpleNamespace(geo={"ready": True, "final": self.items, "scores": self.scores,
                                        "mining": {"dbTick": "124", "dbUnreachMove": "0"}},
                                   rcon=Mock(), bot=Mock(), chat_lines=lambda: [])

    def ok(self, course=GamerMineChamber):
        checks = list(course().judge(self.ctx))
        return len(checks) == (4 if course.wear else 2) and all(c.ok for c in checks)

    def test_healthy_iron_pick_must_be_used_without_making_a_spare(self):
        def accepted():
            checks = list(GamerMineIron().judge(self.ctx))
            return len(checks) == 3 and all(c.ok for c in checks)
        self.items.pop("minecraft:stone_pickaxe")
        self.items["minecraft:iron_pickaxe"] = 1
        self.scores.update(ucPickMade=0, ucIronUsed=4)
        self.assertTrue(accepted())
        for field, value in (("ucPickMade", 1), ("ucPickMade", None), ("ucIronUsed", 3), ("ucIronUsed", None)):
            prior = self.scores[field]
            self.scores[field] = value
            self.assertFalse(accepted(), field)
            self.scores[field] = prior
        self.items["minecraft:stone_pickaxe"] = 1
        self.assertFalse(accepted())

    def test_reach_route_disappears_before_task_selection(self):
        for fall in (False, True):
            g = {}
            rows = [
                dict(seq=43, queue=True, queueSafeToCancel=False,
                     queueMovement="MovementTraverse", pos=[3.192, -57, 0.5], ground=True),
                dict(seq=44, queue=False, pos=[3.305, -57, 0.5], ground=True),
                dict(seq=45, queue=False, event="select DestroyBlockTask: GetAdjacentToBlockTask -> null"),
                dict(seq=46, queue=False, event="drive-stop"),
                dict(seq=47, queue=False, pos=[3.366, -57.078 if fall else -57, 0.5], ground=not fall)]
            for row in rows:
                row.setdefault("event", "end-client-tick")
                MineBridgeLog.check_handoff(g, row)
            self.assertEqual(g["committed"], 1)
            self.assertEqual(g.get("interruption"), 44 if fall else None)

    def test_bridge_needs_a_real_start_placed_blocks_loot_and_no_lava(self):
        c = MineBridgeLog()
        self.ctx.geo = dict(start=c.start, kit=(32, 0, 1), blocks=28, logs=1, committed=18,
                            moves={"mqSteps": "4", "dbTick": "10"}, entries0="0", entries1="0")
        self.ctx.samples = [{"bot_hp": 20}]
        self.ctx.deaths = lambda: 0

        def accepted():
            checks = list(c.judge(self.ctx))
            return len(checks) == 5 and all(check.ok for check in checks)

        self.assertTrue(accepted())
        for key in list(self.ctx.geo):
            value = self.ctx.geo.pop(key)
            self.assertFalse(accepted(), key)
            self.ctx.geo[key] = value
        for key, wrong in (("kit", (32, 1, 1)), ("start", (4.5, -57, 0.5)), ("blocks", 0),
                           ("moves", {"mqSteps": 0, "dbTick": 27}), ("blocks", 32),
                           ("entries1", "1"), ("logs", 0)):
            prior = self.ctx.geo[key]
            self.ctx.geo[key] = wrong
            self.assertFalse(accepted(), key)
            self.ctx.geo[key] = prior
        self.ctx.geo["interruption"] = 42
        self.assertFalse(accepted())
        self.ctx.geo.pop("interruption")
        self.ctx.samples = []
        self.assertFalse(accepted())

    def test_loose_items_stay_in_the_pack(self):
        self.assertTrue(self.ok())
        for field in ("ucSandDrop", "ucSandPick", "ucToolDrop"):
            for value in (1, 200, None):
                self.scores[field] = value
                self.assertFalse(self.ok())
            self.scores[field] = 0

    def test_missing_or_unearned_progress_fails(self):
        for item in self.items.copy():
            qty = self.items.pop(item)
            self.assertFalse(self.ok(GamerMineWorn), item)
            self.items[item] = qty
        for field in ("ucOreMined", "ucPickMade"):
            value = self.scores[field]
            for bad in (None, 0):
                self.scores[field] = bad
                self.assertFalse(self.ok(GamerMineWorn))
            self.scores[field] = value
        self.assertTrue(self.ok(GamerMineWorn))
        self.ctx.geo["ready"] = False
        self.assertFalse(self.ok())

    def test_replacing_only_after_the_tool_broke_does_not_count(self):
        for loss in (1, None):
            self.scores["ucPickGone"] = loss
            self.assertFalse(self.ok(GamerMineWorn))
        self.scores["ucPickGone"] = 0
        self.scores["ucPickMade"] = 2
        self.assertFalse(self.ok(GamerMineWorn))
        self.scores["ucPickMade"] = 1
        self.items["minecraft:stone_pickaxe"] = 1
        self.assertFalse(self.ok(GamerMineWorn))

    def test_crafting_then_waiting_for_a_rescue_is_not_a_pass(self):
        for counters in ({}, {"dbTick": "0", "dbUnreachMove": "0"}, {"dbTick": "40"},
                         {"dbTick": "304", "dbUnreachMove": "1"}):
            self.ctx.geo["mining"] = counters
            self.assertFalse(self.ok(GamerMineWorn))

    def test_parent_rejection_is_counted_even_if_destroy_does_not_time_out(self):
        self.ctx.chat_lines = lambda: ["[Alto Clef] Failed to mine block. Suggesting it may be unreachable."]
        self.assertFalse(self.ok(GamerMineWorn))

    def test_ledger_errors_are_not_zero(self):
        for response, expected in (("", None), ("Objective not found", None),
                                   ("tester1 has 0 [ucSandDrop]", 0),
                                   ("tester1 has 25 [ucSandDrop]", 25)):
            self.ctx.rcon.cmd.return_value = response
            self.assertEqual(_read_score(self.ctx, "ucSandDrop"), expected)
