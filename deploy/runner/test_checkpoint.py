import unittest
from unittest.mock import patch

import checkpoint


class RestoreTests(unittest.TestCase):
    def test_slow_spawn(self):
        with patch.object(checkpoint, "server_running", return_value=True), \
                patch.object(checkpoint.time, "monotonic", side_effect=[0, 1, 321]), \
                patch.object(checkpoint.time, "sleep"), \
                patch.object(checkpoint, "rcon", side_effect=["", "There are 0 players"]):
            self.assertTrue(checkpoint.wait_rcon())

    def test_stopped_server(self):
        with patch.object(checkpoint, "server_running", return_value=False), \
                patch.object(checkpoint, "rcon") as command:
            self.assertFalse(checkpoint.wait_rcon())
            command.assert_not_called()


class InventoryTests(unittest.TestCase):
    def summary(self, body):
        response = "tester1 has the following entity data: " + body
        with patch.object(checkpoint, "rcon", side_effect=[None] * 5 + [response]):
            return checkpoint.bot_summary()

    def test_stack_count_and_unique_ids(self):
        body = """[{count: 1, Slot: 0b, id: "minecraft:ender_pearl"},
                   {id: "minecraft:cobblestone", count: 64, Slot: 10b},
                   {count: 2, Slot: 19b, id: "minecraft:cobblestone"}]"""
        self.assertEqual(self.summary(body), {
            "inventory_stacks": 3,
            "inventory_ids": ["minecraft:cobblestone", "minecraft:ender_pearl"],
        })

    def test_component_contents_are_not_available_stacks(self):
        body = """[{components: {"minecraft:container": [{item: {id: "minecraft:stone"}}],
                    "minecraft:custom_name": '} id: "minecraft:dirt"'},
                    id: "minecraft:shulker_box", Slot: 0b}]"""
        self.assertEqual(self.summary(body), {
            "inventory_stacks": 1, "inventory_ids": ["minecraft:shulker_box"],
        })

    def test_empty(self):
        self.assertEqual(self.summary("[]"), {"inventory_stacks": 0, "inventory_ids": []})
