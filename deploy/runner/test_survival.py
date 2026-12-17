"""Safety boundaries: a living client never loses defence before world exit."""
import unittest
from types import SimpleNamespace

from uctest.survival import (disconnect_before_stop, disconnect_gateway, GATEWAY_SOURCE,
                             INVENTORY_SOURCE, NetherEntry, DeathCounters, watchdog_crashed,
                             save_nether_entry, rejoined_during_run, objective_delta,
                             ObjectiveSnapshots, PositionSamples, save_in_series,
                             ladder_advances, ladder_credit)


class SurvivalLadderTests(unittest.TestCase):
    order = ["wood", "crafting", "stone tools", "nether", "blaze", "ender"]

    def test_table_in_the_nether_does_not_pass_a_survival_run(self):
        initial = {"stone tools", "nether", "ender"}
        observed = {"crafting": 442.0}
        self.assertIsNone(ladder_credit(self.order, initial, observed))
        self.assertEqual(ladder_credit(self.order, initial, observed, "crafting"), "crafting")
        self.assertIsNone(ladder_credit(self.order, initial, observed, "wood"))
        self.assertEqual(ladder_advances(self.order, initial, observed), [])

    def test_pearl_and_rod_are_independent(self):
        for first, second in (("ender", "blaze"), ("blaze", "ender")):
            self.assertEqual(ladder_credit(self.order, {first}, [second]), second)
            self.assertIsNone(ladder_credit(self.order, set(), [first], second))
            self.assertEqual(ladder_advances(self.order, {first}, [first, second]), [second])

    def test_consumed_wood_and_unrecognised_requests(self):
        self.assertEqual(ladder_credit(self.order, set(), ["crafting"], "wood"), "crafting")
        self.assertEqual(ladder_credit(self.order, set(), ["crafting", "wood"]), "crafting")
        self.assertIsNone(ladder_credit(self.order, set(), ["stone tools"], "typo"))
        self.assertIsNone(ladder_credit(self.order, {"stone tools"}, ["stone tools"]))
        self.assertIsNone(ladder_credit(self.order, set(), []))


class PositionSampleTests(unittest.TestCase):
    def test_equal_rounded_positions_are_observations_only(self):
        p = PositionSamples()
        for t in (539, 562, 586, 614):
            p.observe(t, "NETHER", "120.5,38.0,82.6")
        self.assertEqual(p.samples, 4)
        self.assertEqual(p.longest, (75, 539, 614, 4, "NETHER", "120.5,38.0,82.6"))
        p.observe(633, "NETHER", "120.5,38.0,81.4")
        p.observe(658, "NETHER", "120.5,38.0,81.4")
        self.assertIn("75.0s", p.report())
        self.assertIn("4 samples", p.report())

    def test_dimension_changes_and_missing_polls_break_a_span(self):
        p = PositionSamples()
        for t, (dim, pos) in enumerate([("END", "a"), ("NETHER", "a"), (None, "a"),
                                        ("NETHER", "a"), ("NETHER", None), ("NETHER", "a")]):
            p.observe(t, dim, pos)
        self.assertEqual(p.samples, 1)
        self.assertIsNone(p.longest)
        self.assertIn("no repeated position", p.report())


class ObjectiveSnapshotTests(unittest.TestCase):
    def test_existing_stock_and_recovered_drops_do_not_trigger(self):
        old = {"objectives": {"ender_pearl": 6}}
        peaks = ObjectiveSnapshots(old)
        notes = []
        for inv in [old, None, {}, {"objectives": {}}, {"objectives": {"ender_pearl": 3}}, old,
                    {"objectives": {"ender_eye": True}}, {"objectives": {"elytra": -1}}]:
            self.assertFalse(peaks.capture(inv, alive=True, rung_saved=False, save=notes.append))
        self.assertEqual(notes, [])

    def test_lost_baseline_and_unconfirmed_life(self):
        peaks = ObjectiveSnapshots({})
        for inv, alive in [({"objectives": {"ender_pearl": 6}}, True),
                           ({"objectives": {"ender_pearl": 7}}, False)]:
            self.assertFalse(peaks.capture(inv, alive=alive, rung_saved=False, save=self.fail))
        self.assertEqual(peaks.peak, {"ender_pearl": 6})

    def test_failed_save_can_retry_and_combines_gains(self):
        peaks = ObjectiveSnapshots({"objectives": {"ender_pearl": 6}})
        now = {"objectives": {"ender_pearl": 7, "blaze_rod": 1}}
        notes = []
        self.assertFalse(peaks.capture(now, alive=True, rung_saved=False, save=lambda _: {}))
        self.assertTrue(peaks.capture(now, alive=True, rung_saved=False,
                                      save=lambda note: notes.append(note) or True))
        self.assertEqual(notes, ["observed blaze_rod=1, ender_pearl=7"])
        self.assertFalse(peaks.capture(now, alive=True, rung_saved=False, save=self.fail))

    def test_rung_snapshot_already_covers_this_observation(self):
        peaks = ObjectiveSnapshots({"objectives": {}})
        for rung_saved in (True, False):
            self.assertFalse(peaks.capture({"objectives": {"elytra": 1}}, alive=True,
                                           rung_saved=rung_saved, save=self.fail))

    def test_end_crossings_merge_item_gains_once_and_retry_failed_writes(self):
        inv = {"objectives": {}}
        peaks = ObjectiveSnapshots(inv, "OVERWORLD")
        result = []
        def observe(dimension, save=lambda note: result.append(note) or True, alive=True):
            return peaks.capture(inv, dimension=dimension, alive=alive, rung_saved=False, save=save)
        self.assertFalse(observe("end", alive=False))
        self.assertFalse(observe("minecraft:the_end", save=lambda _: False))
        self.assertTrue(observe("END"))
        self.assertFalse(observe(None))
        self.assertFalse(observe("end"))
        inv["objectives"]["elytra"] = 1
        self.assertTrue(observe("minecraft:overworld"))
        self.assertFalse(observe("the_end"))
        self.assertFalse(observe("overworld"))
        self.assertEqual(result, ["observed overworld -> end", "observed elytra=1, end -> overworld"])

    def test_no_end_entry_for_resumed_unobserved_or_unrelated_world(self):
        inv = {"objectives": {}}
        for start in ("minecraft:the_end", "NETHER", "custom:end", None):
            peaks = ObjectiveSnapshots(inv, start)
            self.assertFalse(peaks.capture(inv, dimension="END", alive=True, rung_saved=False, save=self.fail))
            self.assertFalse(peaks.capture(inv, dimension="OVERWORLD", alive=True, rung_saved=True, save=self.fail))
            self.assertFalse(peaks.capture(inv, dimension="OVERWORLD", alive=True, rung_saved=False, save=self.fail))

    def test_only_successful_saves_rotate(self):
        series, dropped = ["cp-1", "cp-2"], []
        for result in ({}, {"world_bytes": 64}):
            self.assertEqual(save_in_series(series, 2, "cp-3", "periodic",
                                            save=lambda name, note: result, drop=dropped.append),
                             bool(result))
            if not result:
                self.assertEqual(series, ["cp-1", "cp-2"])
        self.assertEqual(series, ["cp-2", "cp-3"])
        self.assertEqual(dropped, ["cp-1"])


class DeathCounterTests(unittest.TestCase):
    def test_disconnect_and_recovery_preserve_the_score(self):
        counts = DeathCounters()
        self.assertFalse(counts.observe(0, "tester1 has 9 [ucDeaths]"))
        self.assertTrue(counts.server_observed)
        self.assertFalse(counts.observe(0, ""))
        self.assertFalse(counts.server_observed)
        self.assertFalse(counts.observe(None, "connection refused"))
        self.assertFalse(counts.observe(0, "tester1 has 9 [ucDeaths]"))
        self.assertFalse(counts.observe(0, ""))
        self.assertTrue(counts.observe(0, "tester1 has 10 [ucDeaths]"))

    def test_first_server_death_without_client_tick(self):
        counts = DeathCounters()
        self.assertFalse(counts.observe(0, "Can't get value of ucDeaths for tester1; none is set"))
        self.assertTrue(counts.observe(0, "tester1 has 1 [ucDeaths]"))

    def test_reset_and_independent_client_signal(self):
        counts = DeathCounters()
        self.assertFalse(counts.observe("3", "tester1 has 9 [ucDeaths]"))
        self.assertFalse(counts.observe(0, "tester1 has 0 [ucDeaths]"))
        self.assertTrue(counts.observe(1, ""))
        self.assertFalse(counts.observe(None, "tester1 has 0 [ucDeaths]"))

    def test_watchdog_requires_server_shutdown(self):
        self.assertFalse(watchdog_crashed(["[Server thread/WARN]: Can't keep up!"]))
        self.assertFalse(watchdog_crashed(["[Server thread/INFO]: <tester1> server will forcibly shutdown"]))
        self.assertTrue(watchdog_crashed([
            "[15:08:10] [Server Watchdog/ERROR]: Considering it to be crashed, server will forcibly shutdown."]))


class ObservationWindowTests(unittest.TestCase):
    def test_server_join_between_online_polls_invalidates_run(self):
        lines = ["[07:37:44] [Server thread/INFO]: tester1 lost connection: Timed out",
                 "[07:38:01] [Server thread/INFO]: tester1 joined the game"]
        self.assertTrue(rejoined_during_run(lines, "tester1"))
        self.assertFalse(rejoined_during_run(lines, "tester"))

    def test_ignore_chat_other_players_and_deliberate_logout(self):
        lines = ["[12:08:15] [Server thread/INFO]: <tester2> tester1 joined the game",
                 "[12:08:16] [Server thread/INFO]: tester12 joined the game",
                 "[12:11:20] [Server thread/INFO]: tester1 lost connection: Disconnected",
                 "[12:11:20] [Server thread/INFO]: tester1 left the game"]
        self.assertFalse(rejoined_during_run(lines, "tester1"))


class ObjectiveCountTests(unittest.TestCase):
    def test_gateway_counts_exact_stacks_and_distinguishes_missing_inventory(self):
        gateway = {}
        exec(INVENTORY_SOURCE, gateway)
        count = gateway["objective_counts"]
        slots = [dict(index=i, empty=True) for i in range(43)]
        snapshot = dict(ok=True, slots=slots, heldItem=slots[2])
        self.assertEqual(count(snapshot), {})
        slots[1].update(empty=False, item="mod:ender_pearl", count=9)
        slots[2].update(empty=False, item="minecraft:ender_pearl", count=2)
        slots[40].update(empty=False, item="minecraft:ender_pearl", count=1)
        slots[3].update(empty=False, item="minecraft:ender_eye", count=2)
        slots[4].update(empty=False, item="minecraft:blaze_rod", count=5)
        slots[5].update(empty=False, item="minecraft:blaze_powder", count=3)
        slots[38].update(empty=False, item="minecraft:elytra", count=1)
        self.assertEqual(count(snapshot), dict(ender_pearl=3, ender_eye=2, blaze_rod=5,
                                              blaze_powder=3, elytra=1))
        slots.pop()
        self.assertIsNone(count(snapshot))


class ObjectiveDeltaTests(unittest.TestCase):
    def test_existing_objective_can_increase_without_a_new_rung(self):
        self.assertEqual(objective_delta(dict(objectives=dict(ender_pearl=3)),
                                         dict(objectives=dict(ender_pearl=5))),
                         "ender_pearl 3 -> 5 (+2)")

    def test_spent_and_crafted_items_remain_separate(self):
        self.assertEqual(objective_delta(dict(objectives=dict(ender_pearl=2, blaze_rod=1)),
                                         dict(objectives=dict(ender_eye=2))),
                         "blaze_rod 1 -> 0 (-1), ender_eye 0 -> 2 (+2), ender_pearl 2 -> 0 (-2)")

    def test_absence_is_not_an_empty_pack(self):
        valid = dict(objectives={})
        self.assertEqual(objective_delta(valid, valid), "unchanged")
        for missing in (None, {}, dict(objectives=None), dict(objectives=dict(ender_eye=-1)),
                        dict(objectives=dict(ender_pearl="three"))):
            self.assertEqual(objective_delta(missing, valid), "unavailable")
            self.assertEqual(objective_delta(valid, missing), "unavailable")


class NetherEntryTests(unittest.TestCase):
    def test_raw_entry_changes_no_mobs_or_effects(self):
        actions = []
        save_nether_entry(raw=True, bot="tester", run=3, command=actions.append,
                          save=lambda name, note: actions.append(name))
        self.assertEqual(actions, ["nether-raw"])

    def test_assisted_drill_keeps_its_own_checkpoint(self):
        actions = []
        save_nether_entry(raw=False, bot="tester", run=4, command=actions.append,
                          save=lambda name, note: actions.append(name))
        self.assertIn("kill @e[type=minecraft:hoglin,distance=..80]", actions)
        self.assertIn("effect give tester minecraft:instant_health 1 20 true", actions)
        self.assertIn("effect give tester minecraft:fire_resistance 30 0 true", actions)
        self.assertEqual(actions[-1], "nether-fresh")

    def test_logout_save_recovers_dimension_without_live_rcon(self):
        meta = dict(bot={}, bot_offline_pos=["minecraft:the_nether", [45, 98]])
        entry = NetherEntry.from_checkpoint(meta)
        self.assertTrue(entry.seen_nether)
        self.assertFalse(entry.observe("OVERWORLD"))
        self.assertFalse(entry.observe("NETHER"))
        self.assertFalse(NetherEntry.from_checkpoint(None).seen_nether)
        self.assertFalse(NetherEntry.from_checkpoint(dict(bot_offline_pos=[])).seen_nether)

    def test_resume_never_replaces_entry_after_missing_poll(self):
        for saved in ('"minecraft:the_nether"', ""):
            entry = NetherEntry(saved)
            for sample in (None, "", "NETHER", "OVERWORLD", "NETHER"):
                self.assertFalse(entry.observe(sample))

    def test_crossing_once_even_with_missing_poll(self):
        entry = NetherEntry()
        samples = ["OVERWORLD", None, "minecraft:the_nether", "OVERWORLD", "NETHER"]
        self.assertEqual([entry.observe(d) for d in samples], [False, False, True, False, False])


class SurvivalBoundaryTests(unittest.TestCase):
    def run_boundary(self, *, initially_online=True, exits_after=2,
                     disconnect_error=False, stop_error=False, rejoin=False):
        elapsed, checks, events = [0.0], [0], []
        online = [initially_online]

        def in_game():
            if 'disconnect' in events and 'stop' not in events and online[0]:
                checks[0] += 1
                if exits_after is not None and checks[0] >= exits_after:
                    online[0] = False
            return online[0]

        def disconnect():
            events.append('disconnect')
            if disconnect_error:
                raise ValueError('transport failed')

        def stop():
            self.assertFalse(online[0], 'Defence stopped while exposed')
            events.append('stop')
            if stop_error:
                raise ValueError('stop failed')
            online[0] = rejoin
            return 'inactive'

        def sleep(seconds):
            elapsed[0] += seconds

        try:
            result = disconnect_before_stop(in_game, disconnect, stop,
                timeout=0.3, clock=lambda: elapsed[0], sleep=sleep)
            return result, events
        except Exception as error:
            error.events = events
            raise

    def test_delayed_logout_precedes_stop(self):
        self.assertEqual(self.run_boundary(), ('inactive', ['disconnect', 'stop']))

    def test_already_offline_is_idempotent(self):
        self.assertEqual(self.run_boundary(initially_online=False), ('inactive', ['disconnect', 'stop']))

    def test_offline_cancel_failure_does_not_stop(self):
        with self.assertRaisesRegex(ValueError, 'transport failed') as caught:
            self.run_boundary(initially_online=False, disconnect_error=True)
        self.assertEqual(caught.exception.events, ['disconnect'])

    def test_gateway_declined_offline_logout_keeps_defence_active(self):
        events = []
        gateway = SimpleNamespace(
            entry_point=SimpleNamespace(inGame=lambda: False,
                disconnectFromServer=lambda: False,
                stopPathing=lambda: events.append('stop')),
            jvm=SimpleNamespace(net=SimpleNamespace(minecraft=SimpleNamespace(
                class_310=SimpleNamespace(method_1551=lambda: None)))))
        with self.assertRaisesRegex(RuntimeError, 'keeping survival active'):
            disconnect_gateway(gateway)
        self.assertEqual(events, [])

    def test_timeout_keeps_defence_active(self):
        with self.assertRaisesRegex(RuntimeError, 'keeping survival active') as caught:
            self.run_boundary(exits_after=None)
        self.assertEqual(caught.exception.events, ['disconnect'])

    def test_transport_error_keeps_defence_active(self):
        with self.assertRaisesRegex(ValueError, 'transport failed') as caught:
            self.run_boundary(disconnect_error=True)
        self.assertEqual(caught.exception.events, ['disconnect'])

    def test_stop_failure_is_not_success(self):
        with self.assertRaisesRegex(ValueError, 'stop failed'):
            self.run_boundary(stop_error=True)

    def test_rejoin_is_not_a_confirmed_boundary(self):
        with self.assertRaisesRegex(RuntimeError, 'rejoined'):
            self.run_boundary(rejoin=True)

    def test_container_source_uses_the_same_function(self):
        namespace = {}
        exec(GATEWAY_SOURCE, namespace)
        events = []
        namespace['disconnect_before_stop'](lambda: False,
            lambda: events.append('cancel'), lambda: events.append('stop'))
        self.assertEqual(events, ['cancel', 'stop'])


if __name__ == '__main__':
    unittest.main()
