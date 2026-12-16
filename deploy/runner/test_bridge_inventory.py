"""Check the inventory evidence independently of movement and the server floor."""
import sys
import unittest
from pathlib import Path
from unittest.mock import Mock, patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
from uctest.scenarios_nav import NavLavaBridge, NavLavaRestock


def inventory(stacks):
    slots = [dict(index=i, empty=True) for i in range(43)]
    for index, count in stacks.items():
        slots[index].update(empty=False, item="minecraft:cobblestone", count=count)
    return dict(ok=True, slots=slots, heldItem=slots[0])


class BridgeInventoryTests(unittest.TestCase):
    def setUp(self):
        self.ctx = Mock(geo={})
        self.course = NavLavaRestock()

    def test_bad_preparation_stops_before_goto(self):
        with patch.object(NavLavaBridge, "drive_start") as drive:
            for stacks in ({0: 64}, {0: 2, 34: 62}, {0: 2, 35: 62, 40: 1}):
                self.ctx.bot.py.try_call.return_value = True, inventory(stacks)
                with self.assertRaises(RuntimeError):
                    self.course.drive_start(self.ctx)
            drive.assert_not_called()

    def test_missing_slots_and_failed_reads_do_not_count(self):
        broken = inventory({3: 58})
        broken["slots"].pop()
        for result in ((True, broken), (False, inventory({3: 58})), (True, None)):
            self.ctx.bot.py.try_call.return_value = result
            self.assertIsNone(self.course.stacks(self.ctx))

    def test_restock_requires_the_spent_stack_in_the_hotbar(self):
        self.ctx.bot.py.try_call.return_value = True, inventory({0: 2, 35: 62})
        with patch.object(NavLavaBridge, "drive_start"):
            self.course.drive_start(self.ctx)
        with patch.object(NavLavaBridge, "judge", return_value=()):
            for stacks in ({35: 62}, {}, {9: 58}, {0: 59}, {2: 3, 35: 55}, {40: 58}, {8: 58}):
                with self.subTest(stacks=stacks):
                    self.ctx.bot.py.try_call.return_value = True, inventory(stacks)
                    gate, = self.course.judge(self.ctx)
                    self.assertEqual(gate.ok, stacks == {8: 58})
