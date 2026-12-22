"""Mark pre-command damage separately without excusing it from the fight gate."""
import unittest
from unittest.mock import Mock, patch

from uctest.scenarios_mob import MobTrioNoDamage


class TrioTimingTests(unittest.TestCase):
    def test_timing_is_relative_to_submission_and_survives_another_page(self):
        trial = MobTrioNoDamage()
        ctx = Mock(geo={"issued_ms": 1000})
        base = dict(event="end-client-tick", hp=20, tasks=[], epochMs=900)
        with patch("uctest.movement_trace.drain", return_value=[
            base, dict(base, hp=17, epochMs=950),
            dict(base, hp=17, epochMs=1050, tasks=["KillEntityTask"]),
        ]):
            trial.drive_tick(ctx, 1)
        with patch("uctest.movement_trace.drain", return_value=[
            dict(base, hp=14, epochMs=1200, tasks=["KillEntityTask"], meleeGuard=True)
        ]):
            trial.drive_tick(ctx, 2)
        self.assertEqual(ctx.geo["hp_before_command"], 17)
        self.assertEqual(ctx.geo["first_damage_ms"], -50)
        self.assertEqual(ctx.geo["first_task_ms"], 50)
        self.assertEqual(ctx.geo["first_swing_ms"], 200)
