"""Distinguish a defended pursuit from killing just one of the two mobs."""
import unittest
from unittest.mock import Mock

from uctest.scenarios_mob import MobWitherContact, MobWitherInterception


class WitherInterceptionTests(unittest.TestCase):
    def setUp(self):
        self.trial = MobWitherInterception()
        self.ctx = Mock(geo={"active": False})
        self.ctx.bot.py.call.return_value = "active=true"
        self.ctx.deaths.return_value = 0

    def observe(self, blocker, target, damage=0):
        self.ctx.rcon.score.side_effect = lambda name, key: {
            "ucBlocker": blocker, "ucPursued": target, "ucHit": damage
        }[key]
        self.trial.drive_tick(self.ctx, 1)
        return all(c.ok for c in self.trial.judge(self.ctx))

    def test_require_the_second_kill_and_no_damage(self):
        self.assertFalse(self.observe(1, 0))
        self.assertFalse(self.trial.early_stop(self.ctx))
        self.assertTrue(self.observe(1, 1))
        self.assertTrue(self.trial.early_stop(self.ctx))
        self.assertFalse(self.observe(1, 1, 1))
        self.assertFalse(self.observe(1, 1, None))
        self.ctx.deaths.return_value = 1
        self.assertFalse(self.observe(1, 1))

    def test_missing_order_or_inactive_runner_cannot_pass(self):
        self.assertFalse(self.observe(1, 1))
        self.ctx.geo = {"active": False}
        self.assertFalse(self.observe(0, 1))
        self.assertFalse(self.observe(1, 1))
        self.ctx.geo = {"active": False}
        self.ctx.bot.py.call.return_value = "active=false"
        self.assertFalse(self.observe(1, 0))
        self.assertFalse(self.observe(1, 1))


class WitherContactTests(WitherInterceptionTests):
    def setUp(self):
        super().setUp()
        self.trial = MobWitherContact()

    def test_require_the_second_kill_and_no_damage(self):
        # Damage is reported, not gated: one hit lands before anybody can answer it.
        self.assertTrue(self.observe(1, 0, 80))
        self.assertTrue(self.trial.early_stop(self.ctx))
        self.ctx.deaths.return_value = 1
        self.assertFalse(self.observe(1, 0, 80))

    def test_missing_order_or_inactive_runner_cannot_pass(self):
        self.assertFalse(self.observe(0, 1))
        self.assertFalse(self.observe(1, 1))
        self.ctx.geo = {"active": False}
        self.ctx.bot.py.call.return_value = "active=false"
        self.assertFalse(self.observe(1, 0))
