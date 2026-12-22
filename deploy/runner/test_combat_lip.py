"""Guard against a missing challenge or an unobserved fall passing as edge protection."""
import unittest
from unittest.mock import Mock, patch

from uctest.arena import STAND_Y
from uctest.scenarios_mob import MobMeleeLip


class CombatLipTests(unittest.TestCase):
    def setUp(self):
        self.trial = MobMeleeLip()
        self.initial = dict(spawned=1, issued=20, pressed=True, released=True, delay=0.3)
        self.ctx = Mock(geo=self.initial.copy())
        self.ctx.rcon.score.return_value = 1
        self.ctx.deaths.return_value = 0
        self.contact = dict(event="end-client-tick", pos=(6.115, STAND_Y, 0.5),
                            hp=20, ground=True, lava=False, keys="F.....C",
                            yaw=-90, age=11, seq=21)

    def feed(self, *rows):
        with patch("uctest.movement_trace.drain", return_value=rows):
            self.trial.observe(self.ctx)

    def finish(self, keys="......."):
        self.feed(*(dict(self.contact, age=t, seq=t+10, keys=keys) for t in range(12, 82)))

    def passed(self):
        return all(c.ok for c in self.trial.judge(self.ctx))

    def test_last_look_back_at_the_target_is_not_an_outward_step(self):
        for i, yaw in enumerate((-90.0, -72.0, -40.95, 46.5, -91.07, -90.87)):
            self.feed(dict(self.contact, age=11+i, seq=21+i, yaw=yaw,
                           keys="F.....C" if i == 3 else "......."))
            self.assertEqual(self.ctx.geo["aligned"] >= 2, i == 5)
        self.assertNotIn("outward", self.ctx.geo)

    def test_require_grounded_outward_step_and_release(self):
        self.feed(self.contact)
        self.assertFalse(self.trial.early_stop(self.ctx))
        self.finish()
        self.assertTrue(self.passed())
        self.ctx.rcon.score.return_value = 0
        self.assertFalse(self.passed())
        self.ctx.rcon.score.return_value = 1
        self.ctx.deaths.return_value = 1
        self.assertFalse(self.passed())

    def test_no_contact_or_steering_away_cannot_pass(self):
        for change in (dict(seq=20), dict(yaw=90), dict(ground=False),
                       dict(keys="......C"), dict(pos=(5.9, STAND_Y, 0.5))):
            with self.subTest(change=change):
                self.ctx.geo = self.initial.copy()
                self.feed(dict(self.contact, **change))
                self.finish()
                self.assertFalse(self.passed())

    def test_even_one_unprotected_tick_or_lost_contact_fails(self):
        for change in (dict(ground=False), dict(lava=True), dict(hp=0),
                       dict(pos=(6.31, STAND_Y, 0.5)), dict(keys="F......")):
            with self.subTest(change=change):
                self.ctx.geo = self.initial.copy()
                self.feed(self.contact, dict(self.contact, seq=22, age=12, **change))
                self.finish()
                self.assertFalse(self.passed())

    def test_sticky_sneak_fails(self):
        self.feed(self.contact)
        self.finish("......C")
        self.assertFalse(self.passed())
