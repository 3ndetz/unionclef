"""An activated End portal can be a destination or a hazard on a different route."""
from types import SimpleNamespace
import unittest
from unittest.mock import Mock

from uctest.arena import STAND_Y
from uctest.scenario import Ctx
from uctest.scenarios_end import EndPortalAvoid, EndPortalEntry


class EndPortalGate(unittest.TestCase):
    def passes(self, *, enter=True, destination="the_end", pos=(100.5, 50, 0.5),
               start="overworld", active=True, initial=1, final=1, hp=20, deaths=0):
        s = EndPortalEntry() if enter else EndPortalAvoid()
        ctx = SimpleNamespace(geo={}, bot=Mock(), rcon=Mock(), samples=[dict(bot=pos, bot_hp=hp)],
                              deaths=lambda: deaths)
        ctx.bot.pos.return_value = (0.5, STAND_Y, 0.5)
        ctx.bot.py.call.side_effect = [{"entries": initial}, {"entries": final}]
        ctx.rcon.cmd.side_effect = [f'"minecraft:{start}"', '"minecraft:end_portal"' if active else "",
                                    f'"minecraft:{destination}"', f'"minecraft:{destination}"']
        s.drive_start(ctx)
        ctx.bot.cmd.assert_called_once_with("@goto END" if enter else f"@goto 19 {STAND_Y} 0")
        s.drive_tick(ctx, 10)
        return all(c.ok for c in s.judge(ctx))

    def test_dimension_syntax_failure_is_a_command_error(self):
        message = "[Alto Clef] Expected coordinates and/or dimension"
        ctx = SimpleNamespace(BAD_CHAT=Ctx.BAD_CHAT, chat_lines=lambda: ["Going to dimension END", message])
        self.assertEqual(Ctx.chat_errors(ctx), [message])

    def test_requires_an_observed_dimension_change_and_live_health(self):
        self.assertTrue(self.passes())
        for kw in [dict(destination="overworld"), dict(start="the_end"), dict(active=False),
                   dict(pos=None), dict(pos=(0, STAND_Y, 0)), dict(initial=None, final=None),
                   dict(final=2), dict(hp=None), dict(hp=18), dict(deaths=1)]:
            self.assertFalse(self.passes(**kw), kw)

    def test_bypass_must_reach_the_other_side_in_the_same_world(self):
        far = (19.5, STAND_Y, 0.5)
        self.assertTrue(self.passes(enter=False, destination="overworld", pos=far))
        self.assertFalse(self.passes(enter=False, destination="overworld", pos=(0, STAND_Y, 0)))
        self.assertFalse(self.passes(enter=False, destination="the_end", pos=far))
