"""Check the evidence kept after the bot leaves the server."""
import gzip
import json
from pathlib import Path
import struct
import tempfile
import unittest

from uctest.saved_progress import offline_id, read_player, saved_change, saved_progress


def text(s):
    data = s.encode()
    return struct.pack(">H", len(data)) + data


def field(kind, name, body):
    return bytes([kind]) + text(name) + body


def stack(item, count):
    return field(8, "id", text("minecraft:" + item)) + field(3, "count", struct.pack(">i", count)) + b"\0"


def sample(extra=b""):
    nested = field(8, "Dimension", text("minecraft:overworld")) + b"\0"
    inventory = stack("ender_pearl", 11) + stack("ender_pearl", 2)
    return (b"\x0a\0\0" + field(10, "Other", nested)
            + field(11, "UUID", struct.pack(">iiiii", 4, 0, 0, 0, 0))
            + field(8, "Dimension", text("minecraft:the_nether"))
            + field(9, "Pos", struct.pack(">B iddd", 6, 3, 135.5, 38, 127.1))
            + field(5, "Health", struct.pack(">f", 18.5))
            + field(3, "foodLevel", struct.pack(">i", 15))
            + field(9, "Inventory", struct.pack(">Bi", 10, 2) + inventory)
            + field(10, "equipment", field(10, "chest", stack("elytra", 1)) + b"\0")
            + extra + b"\0")


class SavedProgressTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.folder = Path(tmp.name)
        identity = offline_id("tester1")
        self.assertEqual(identity, "cb8367e9-7b5a-367c-a805-35160ec93aba")
        root = self.folder / "world"
        for section in ("playerdata", "stats", "advancements"):
            (root / section).mkdir(parents=True)
        self.save = root / "playerdata" / (identity + ".dat")
        (root / "stats" / (identity + ".json")).write_text(json.dumps({"stats": {
            "minecraft:custom": {"minecraft:damage_taken": 240, "minecraft:aviate_one_cm": 2587},
            "minecraft:picked_up": {"minecraft:ender_pearl": 23, "minecraft:blaze_rod": 4}}}))
        (root / "advancements" / (identity + ".json")).write_text(json.dumps({
            "minecraft:end/kill_dragon": {"done": False},
            "minecraft:nether/find_fortress": {"done": True}}))

    def test_reads_inventory_and_equipment_separately_from_history(self):
        self.save.write_bytes(gzip.compress(sample()))
        report = saved_progress(self.folder, "tester1")
        self.assertEqual(report["pos"], [135.5, 38, 127.1])
        self.assertEqual(report["dimension"], "minecraft:the_nether")
        self.assertEqual(report["carried"]["ender_pearl"], 13)
        self.assertEqual(report["carried"]["elytra"], 1)
        self.assertEqual(report["pearlPickups"], 23)
        self.assertEqual(report["blazeRodPickups"], 4)
        self.assertEqual(report["damageTenths"], 240)
        self.assertEqual(report["glideCm"], 2587)
        self.assertEqual(report["kills"]["ender_dragon"], 0)
        self.assertEqual(report["completed"], ["nether/find_fortress"])
        self.assertIsNone(report["seenCredits"])
        with self.assertRaises(FileNotFoundError):
            saved_progress(self.folder, "tester2")

    def test_unchanged_history_and_earlier_deaths_are_not_new_events(self):
        self.save.write_bytes(gzip.compress(sample()))
        start = dict(saved_progress(self.folder, "tester1"), deaths=3327)
        link = {"parent": start["save"], "raw_resume": True}
        end = dict(start, observation=link, save="end",
                   completed=start["completed"] + ["end/kill_dragon"],
                   pearlPickups=24, blazeRodPickups=5, carried=dict(start["carried"], ender_pearl=12),
                   kills=dict(start["kills"], ender_dragon=1))
        report = saved_change(start, end)
        self.assertEqual(["end/kill_dragon"], report["newAdvancements"])
        self.assertIsNone(report["firstCredits"])
        self.assertEqual(0, report["deaths"])
        self.assertEqual(0, report["glideCm"])
        self.assertEqual(1, report["kills"]["ender_dragon"])
        self.assertEqual(1, report["pearlPickups"])
        # A pickup followed by crafting or death need not increase the inventory.
        self.assertEqual(1, report["blazeRodPickups"])
        self.assertEqual(0, report["carriedChange"]["blaze_rod"])
        self.assertEqual(-1, report["carriedChange"]["ender_pearl"])
        for old, new, first in ((False, True, True), (True, True, False), (False, False, False)):
            self.assertIs(first, saved_change(dict(start, seenCredits=old),
                                              dict(end, seenCredits=new))["firstCredits"])

    def test_changed_player_wrong_parent_and_cleared_history_are_rejected(self):
        self.save.write_bytes(gzip.compress(sample()))
        start = dict(saved_progress(self.folder, "tester1"), seenCredits=True)
        end = dict(start, observation={"parent": start["save"]}, save="end")
        for changed in (dict(player="tester2"), dict(observation={"parent": "elsewhere"}),
                        dict(observation=None), dict(completed=[]), dict(glideCm=0),
                        dict(damageTenths=239), dict(blazeRodPickups=3), dict(seenCredits=False)):
            with self.subTest(changed=changed), self.assertRaises(ValueError):
                saved_change(start, dict(end, **changed))

    def test_credits_flag_and_invalid_records(self):
        for flag in (0, 1):
            self.save.write_bytes(gzip.compress(sample(field(1, "seenCredits", bytes([flag])))))
            self.assertIs(saved_progress(self.folder, "tester1")["seenCredits"], bool(flag))
        for bad in [sample()[:-1], sample() + b"bad", b"\x04", sample(field(9, "items", b"\x01\xff\xff\xff\xff"))]:
            self.save.write_bytes(gzip.compress(bad))
            with self.assertRaises(ValueError):
                read_player(self.save)
