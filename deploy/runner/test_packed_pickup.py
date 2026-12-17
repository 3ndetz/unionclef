"""A pickup in a full inventory must account for the original stacks."""
import sys
import unittest
from pathlib import Path
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).resolve().parent))
from uctest.scenario import Ctx
from uctest.scenarios_craft import GamerPackedTable, PickupExactWood, PickupPackedWood, PickupShaftWood


class PackedPickupTests(unittest.TestCase):
    def test_survival_reclaim_requires_contact_disposal_and_server_credit(self):
        case = GamerPackedTable()
        items = case.starting_items()
        items.pop("minecraft:sand")
        items["minecraft:crafting_table"] = 1
        scores = dict(ucTableGot=1, ucTableMade=0, ucSandOut=1, ucStoneOut=0)
        ctx = SimpleNamespace(geo=dict(final=items, scores=scores, packed=True, played=True, made_room=True))
        self.assertTrue(all(c.ok for c in case.judge(ctx)))
        for data in (scores, ctx.geo, items):
            for key in list(data):
                value = data.pop(key)
                self.assertFalse(all(c.ok for c in case.judge(ctx)), key)
                data[key] = value

    def test_shaft_requires_a_loaded_drop_route_and_a_quiet_finish(self):
        case = PickupShaftWood()
        items = {"minecraft:warped_stem": 1, "minecraft:ender_pearl": 14, "minecraft:netherrack": 47}
        g = dict(final=items, staged=True, taken=1, start_age=113, up_age=137, rest=20, used=1, rungs=1)
        ctx = SimpleNamespace(geo=g, deaths=lambda: 0)
        self.assertTrue(all(c.ok for c in case.judge(ctx)))
        for key in list(g):
            value = g.pop(key)
            self.assertFalse(all(c.ok for c in case.judge(ctx)), key)
            g[key] = value
        g["up_age"] = 113
        self.assertFalse(all(c.ok for c in case.judge(ctx)))
        g["up_age"] = 137
        g["rest"] = 19
        self.assertFalse(all(c.ok for c in case.judge(ctx)))

    def test_rejected_catalogue_order_is_a_command_error(self):
        message = "[Alto Clef] No catalogued item named 'warped_stem'"
        ctx = SimpleNamespace(BAD_CHAT=Ctx.BAD_CHAT, chat_lines=lambda: ["Got a log", message])
        self.assertEqual(Ctx.chat_errors(ctx), [message])

    def test_packed_and_exact(self):
        for case in (PickupPackedWood(), PickupExactWood()):
            with self.subTest(case=case.id):
                items = case.starting_items()
                self.assertEqual(sum((n+63)//64 for n in items.values()), 36)
                scores = dict(ucWoodGot=1, ucStoneOut=0, ucSandOut=int(not case.carried))
                if not case.carried:
                    items.pop("minecraft:sand")
                items["minecraft:oak_log"] = case.carried + 1
                ctx = SimpleNamespace(geo=dict(final=items, scores=scores, packed=True))
                self.assertTrue(all(c.ok for c in case.judge(ctx)))
                for key in scores:
                    old = scores[key]
                    scores[key] = None
                    self.assertFalse(all(c.ok for c in case.judge(ctx)))
                    scores[key] = old
                items["minecraft:ender_pearl"] -= 1
                self.assertFalse(all(c.ok for c in case.judge(ctx)))


if __name__ == "__main__":
    unittest.main()
