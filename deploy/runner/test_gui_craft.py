"""An automated slot action is not evidence of a click in the inventory window."""
from copy import deepcopy
import json
import unittest
from types import SimpleNamespace
from unittest.mock import patch

from uctest.gui_craft import output_position, ready_to_click, run
from uctest.scenarios_craft import GamerWindowCraft


class InventoryWindowTests(unittest.TestCase):
    def test_wait_for_the_real_result_with_a_free_cursor(self):
        item = "minecraft:stick"
        event = dict(seq=1, event="end-client-tick", personalResult=item,
                     personalGrid=2, cursorEmpty=True, tasks=["BeatMinecraftTask"])

        def read(*rows):
            mc = SimpleNamespace(getMovementTrace=lambda _: list(map(json.dumps, rows)))
            return ready_to_click(mc, 0, item, 2)

        self.assertEqual((1, True), read(event))
        for change in (dict(cursorEmpty=False), dict(personalGrid=1), dict(tasks=[]),
                       dict(personalResult="minecraft:birch_button")):
            self.assertEqual((2, False), read(event, dict(event, seq=2, **change)))
        self.assertRaises(RuntimeError, read, dict(event, seq=2))

    @patch("uctest.gui_craft.process.run")
    def test_single_process_runs_the_driver_in_the_named_client(self, launch):
        launch.return_value = SimpleNamespace(returncode=0, stdout=b'{"clicks":[]}')
        self.assertEqual({"clicks": []}, run(SimpleNamespace(container="tester", port=25123)))
        launch.assert_called_once()
        self.assertEqual(["docker", "exec", "-i", "-e", "DISPLAY=:0", "tester",
                          "python3", "-u", "-", "25123"], launch.call_args.args[0])
        program = launch.call_args.kwargs["input"].decode()
        compile(program, "virtual-display", "exec")
        self.assertIn("def collect(", program)
        self.assertIn("def output_position(", program)
        self.assertNotIn("from . import process", program)

    def test_pixel_position_in_the_small_client_and_scaled_window(self):
        self.assertEqual((314, 87), output_position(480, 269, 2))
        self.assertEqual((394, 132), output_position(640, 359, 2))
        self.assertEqual((628, 176), output_position(960, 540, 2))
        self.assertRaises(ValueError, output_position, 140, 180, 1)

    def test_both_recipes_must_be_taken_between_worker_clicks(self):
        sticks, table = "minecraft:stick", "minecraft:crafting_table"
        clicks = [dict(item=sticks, count=4, start=1010, stop=1100, cleared=True, before=4, after=4),
                  dict(item=table, count=1, start=2010, stop=2100, cleared=True, before=13, after=13)]
        events = [(1000, sticks, 2, True), (1050, None, 0, True),
                  (2000, table, 4, True), (2100, None, 0, True)]
        g = dict(window=dict(clicks=clicks), grid_events=events)
        self.assertTrue(GamerWindowCraft.qualified(g))
        for index in range(len(events)):
            bad = deepcopy(g)
            bad["grid_events"].pop(index)
            self.assertFalse(GamerWindowCraft.qualified(bad))
        for index in (0, 1):
            for change in (dict(cleared=False), dict(start=201), dict(after=100), dict(count=3)):
                bad = deepcopy(g)
                bad["window"]["clicks"][index].update(change)
                self.assertFalse(GamerWindowCraft.qualified(bad))
        g["window"]["error"] = "output disappeared"
        self.assertFalse(GamerWindowCraft.qualified(g))
