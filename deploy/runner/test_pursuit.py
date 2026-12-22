"""A stationary catch, a slow target or stale keys cannot pass the pursuit gate."""
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, patch

from uctest.arena import STAND_Y
from uctest.scenarios_nav import NavFollowLava, NavFollowLoaded, NavFollowRidges, NavNearCell


class NearCellTests(unittest.TestCase):
    @patch("uctest.movement_trace.drain")
    def test_exact_arrival_needs_a_key_then_a_full_idle_window(self, drain):
        test = NavNearCell()
        idle = dict(event="end-client-tick", pos=(0.35, STAND_Y, 0.5), tasks=[], ground=True,
                    keys=".......", navigator=False, walker=False, queue=False, executor=False)
        active = dict(idle, age=41, pos=(-0.08, STAND_Y, 0.5), tasks=["GetToBlockTask"])
        for delay, expected in ((None, False), (0, True), (1, True), (51, False)):
            ctx = SimpleNamespace(geo={}, deaths=lambda: 0)
            drain.return_value = [idle, active]
            if delay is not None:
                drain.return_value.append(dict(active, age=41 + delay, keys="F......"))
            drain.return_value.extend([idle] * 19)
            test.observe(ctx)
            self.assertFalse(test.early_stop(ctx))
            drain.return_value = [idle]
            test.observe(ctx)
            self.assertEqual(expected, all(c.ok for c in test.judge(ctx)))
            for dirty in (dict(walker=True), dict(ground=False), dict(pos=(-0.01, STAND_Y, 0.5))):
                drain.return_value = [dict(idle, **dirty)]
                test.observe(ctx)
                self.assertEqual(0, ctx.geo["rest"])


class PursuitTests(unittest.TestCase):
    def setUp(self):
        self.case = NavFollowLoaded()
        g = dict(initial=[0.5, STAND_Y, 0.5], request=dict(id=7, ok=True), target=7,
                 active=dict(active=True, seen=True, id=7))
        self.ctx = SimpleNamespace(geo=g, deaths=lambda: 0)
        self.case.measure(g, dict(event="follow-loaded-start", epochMs=100))
        self.base = dict(event="end-client-tick", followId=7, follow=True, keys="F...S..",
                         navigator=True, epochMs=108, ground=True, followBlockSearches=2,
                         followPhysicsSearches=1, followSteer=7)
        for i in range(200):
            x = 9 + i * 0.28
            gap = max(2, 6 - i * 0.026)
            self.case.measure(g, dict(self.base, age=10+i, followSteer=7+i, pos=[x-gap, STAND_Y, 0.5],
                                      followPos=[x, STAND_Y, 0.5]))
        g.update(finish=[62.2, STAND_Y, 0.5], removed=True, status=dict(active=False))
        self.idle = dict(self.base, follow=False, navigator=False, keys=".......")
        for _ in range(20):
            self.case.measure(g, self.idle)

    def passed(self):
        return all(c.ok for c in self.case.judge(self.ctx))

    def test_requires_moving_samples_and_closure_before_the_finish(self):
        g = self.ctx.geo
        self.assertTrue(self.passed())
        self.assertEqual(g["first_key_ms"], 8)
        rows = g["running"]
        for invalid in ([], rows[:80], [(2*a, x, bx, d) for a, x, bx, d in rows],
                        [(a, x, x-3, 3) for a, x, _, _ in rows]):
            g["running"] = invalid
            self.assertFalse(self.passed())

    def test_replanning_missing_evidence_and_late_keys_fail(self):
        g = self.ctx.geo
        self.assertTrue(self.passed())
        original = g["plans"]
        for invalid in [[], original[:-1], original[:-1] + [(3, 1, 179)],
                        original[:-1] + [(2, 2, 179)], [original[0]] * len(original),
                        original[:20] + [(3, 2, 37)] + original[21:]]:
            g["plans"] = invalid
            self.assertFalse(self.passed())
        g["plans"] = original
        g["first_key_ms"] = 10
        self.assertFalse(self.passed())

    def test_ridges_need_ground_contact_and_a_moving_stand_on_both(self):
        self.case = NavFollowRidges()
        self.assertFalse(self.passed())
        heights = self.ctx.geo["heights"]
        def surface(x):
            return STAND_Y + int(any(l <= x < r+1 for l, r in self.case.ridges))

        for grounded, lifted in [(False, True), (True, False), (True, True)]:
            self.ctx.geo["heights"] = [(x, surface(x), grounded, tx, surface(tx) if lifted else ty)
                                       for x, _, _, tx, ty in heights]
            self.assertEqual(self.passed(), grounded and lifted)

    def test_trench_requires_separate_safe_columns_and_all_health(self):
        trial = NavFollowLava()
        g = self.ctx.geo
        def safe():
            return list(trial.judge(self.ctx))[-1].ok
        def sample(x, z, **changes):
            row = dict(self.idle, hp=20, lava=False, pos=[x, STAND_Y, z])
            trial.measure(g, {**row, **changes})
        sample(27.5, 0.5)
        sample(28.3, 2.5)
        sample(28.7, 2.5)
        sample(29.1, 2.5, ground=False)
        self.assertFalse(safe())
        sample(29.2, 2.5)
        self.assertTrue(safe())
        sample(30, 2.5, lava=True)
        self.assertFalse(safe())
        g["lava"] = 0
        sample(31, 2.5, hp=19)
        self.assertFalse(safe())

    def test_after_removal_require_twenty_consecutive_idle_ticks(self):
        self.assertTrue(self.case.early_stop(self.ctx))
        for change in (dict(keys=".B....."), dict(follow=True, followId=None), dict(navigator=True)):
            self.case.measure(self.ctx.geo, dict(self.idle, **change))
            for _ in range(19):
                self.case.measure(self.ctx.geo, self.idle)
            self.assertFalse(self.case.early_stop(self.ctx))
            self.assertFalse(self.passed())
            self.case.measure(self.ctx.geo, self.idle)
            self.assertTrue(self.passed())

    def test_missing_identity_and_timeout_are_not_success(self):
        g = self.ctx.geo
        for key in ("initial", "active", "request", "finish", "status", "target", "first_key_ms"):
            value = g.pop(key)
            self.assertFalse(self.passed())
            g[key] = value
        g["status"] = dict(active=False, reason="timeout")
        self.assertFalse(self.passed())

    def test_cleanup_releases_motor_and_stand_on_trace_error(self):
        self.ctx.rcon = Mock()
        with patch("uctest.movement_trace.stop", side_effect=RuntimeError):
            with self.assertRaises(RuntimeError):
                self.case.cleanup(self.ctx)
        calls = [call.args[0] for call in self.ctx.rcon.cmd.call_args_list]
        self.assertEqual(calls, [f"setblock {self.case.motor} air", f"kill {self.case.selector}"])
