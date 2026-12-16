"""Both spawn points must use the same block as the actual teleport."""
import unittest
from unittest.mock import Mock, patch

from uctest.actors import Bot
from uctest.arena import ArenaBuilder, spawn_block


class RespawnPositionTests(unittest.TestCase):
    def test_floor_on_either_side_of_zero(self):
        self.assertEqual(spawn_block(0.9, -60, -0.01), "0 -60 -1")
        self.assertEqual(spawn_block(-1.2, 1.05, 2), "-2 1 2")

    @patch("uctest.actors.time.sleep")
    def test_world_and_personal_respawns_share_the_upper_lip(self, _sleep):
        rcon = Mock()
        ArenaBuilder(rcon).set_spawn(-0.65, -56, 1.3)
        rcon.cmd.assert_called_once_with("setworldspawn -1 -56 1")
        bot = Bot("fixture", "tester", rcon, log=Mock())
        bot.health = Mock(return_value=20)
        bot.ensure_alive = Mock()
        bot.ensure_grounded = Mock()
        bot.fresh_reset("-0.65 -56 1.3 -9 0", [], True)
        rcon.cmd.assert_any_call("spawnpoint tester -1 -56 1")
        rcon.cmd.assert_any_call("tp tester -0.65 -56 1.3 -9 0")
