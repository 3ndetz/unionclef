"""Credit one real kill with the stowed pick. A barehanded win is a failure."""
import unittest
from unittest.mock import Mock, patch

from uctest.scenarios_mob import MobLastTool, MobMelee


class LastToolTests(unittest.TestCase):
    def setUp(self):
        self.trial = MobLastTool()
        self.ctx = Mock(geo={})
        self.ctx.bot.name = "tester"
        self.ctx.rcon.held_item.return_value = None
        self.ctx.rcon.cmd.return_value = "Found 1 matching item(s) on player tester"

    def test_require_the_pick_to_be_in_the_pack(self):
        with patch.object(MobMelee, "drive_start") as start:
            self.trial.drive_start(self.ctx)
            start.assert_called_once_with(self.ctx)
            self.ctx.rcon.cmd.assert_any_call("clear tester stone_pickaxe 0")
            self.ctx.rcon.held_item.return_value = "stone_pickaxe"
            with self.assertRaises(RuntimeError):
                self.trial.drive_start(self.ctx)
            self.ctx.rcon.held_item.return_value = None
            self.ctx.rcon.cmd.return_value = "Found 11 matching items on player tester"
            with self.assertRaises(RuntimeError):
                self.trial.drive_start(self.ctx)
            start.assert_called_once()

    def test_both_stats_required_in_addition_to_the_melee_gates(self):
        for uses, kills, expected in ((7, 1, True), (0, 1, False), (None, 1, False),
                                      (3, None, False), (3, 0, False), (3, 2, False)):
            with self.subTest(uses=uses, kills=kills):
                self.ctx.rcon.score.side_effect = lambda name, key: {
                    "ucToolUse": uses, "ucToolKills": kills
                }[key]
                with patch.object(MobMelee, "judge", return_value=[Mock(ok=True)]) as base:
                    checks = list(self.trial.judge(self.ctx))
                    base.assert_called_once_with(self.ctx)
                    self.assertEqual(len(checks), 3)
                    self.assertEqual(all(c.ok for c in checks), expected)
