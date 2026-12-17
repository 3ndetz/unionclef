"""A pickup in a full inventory must account for the original stacks."""
import sys
import unittest
from pathlib import Path
from types import SimpleNamespace

sys.path.insert(0, str(Path(__file__).resolve().parent))
from uctest.scenarios_craft import PickupExactWood, PickupPackedWood


class PackedPickupTests(unittest.TestCase):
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
