import gzip
import io
import struct
from pathlib import Path
import tarfile
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch

import checkpoint
from test_saved_progress import sample, field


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


class TerrainTests(unittest.TestCase):
    def test_small_overworld_survives_nether_save(self):
        sizes = dict(region=12, entities=3, poi=4, DIM1=1)
        sizes["DIM-1"] = 20
        picks = checkpoint._terrain_files("minecraft:the_nether", (80, 90), {}, sizes)
        self.assertEqual(set(picks), set(sizes))

    def test_large_world_keeps_player_and_known_portal_regions_once(self):
        sizes = dict(region=checkpoint.SMALL_DIM_BYTES, entities=1, poi=1)
        portals = {"OVERWORLD": "-15,54,1024", "NETHER": "87,38,90"}
        picks = checkpoint._terrain_files("minecraft:the_nether", (80, 90), portals, sizes)
        self.assertEqual(len(picks), 54)
        self.assertIn("region/r.-1.2.mca", picks)
        self.assertIn("DIM-1/entities/r.0.0.mca", picks)
        self.assertNotIn("region", picks)

    def test_missing_size_and_malformed_portal_keep_nearby_terrain(self):
        picks = checkpoint._terrain_files("minecraft:overworld", (513, -1), {"NETHER": "bad"}, {})
        self.assertEqual(len(picks), 27)
        self.assertIn("poi/r.1.-1.mca", picks)


class CheckpointWriteTests(unittest.TestCase):
    def setUp(self):
        temp = tempfile.TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.root = Path(temp.name)
        self.old = self.root / "last"
        self.old.mkdir()
        (self.old / "marker").write_text("good")
        self.commands = []
        self.failure = None
        self.include_playerdata = True
        self.include_bot = True
        self.player = gzip.compress(sample(field(2, "Fire", struct.pack(">h", 296))))
        self.enterContext(patch.object(checkpoint, "ROOT", self.root))
        self.enterContext(patch.object(checkpoint, "disk_free_gb", return_value=80))
        self.enterContext(patch.object(checkpoint, "bot_summary", return_value={
            "Pos": "[1.0d, 70.0d, 0.0d]", "Dimension": '"minecraft:overworld"'}))
        self.enterContext(patch.object(checkpoint, "rcon", side_effect=self.rcon))
        self.enterContext(patch.object(checkpoint, "sh", side_effect=self.sh))
        self.enterContext(patch.object(checkpoint.time, "sleep"))

    def rcon(self, command, *args):
        self.commands.append(command)
        if self.failure == "watchdog" and command in ("save-all flush", "save-on"):
            return ""
        if command == self.failure:
            raise TimeoutError("slow server")
        if command == "save-all flush":
            return "" if self.failure == "no confirmation" else "Saved the game"
        return "ok"

    def sh(self, args, *unused, **kwargs):
        if args[:2] == ["docker", "cp"]:
            if self.failure == "copy":
                raise OSError("copy failed")
            if str(args[-1]).endswith("origin.dat"):
                Path(args[-1]).write_bytes(self.player)
                return SimpleNamespace(stdout="")
            with tarfile.open(args[-1], "w") as archive:
                level = tarfile.TarInfo("level.dat")
                level.size = 3
                archive.addfile(level, io.BytesIO(b"abc"))
                if self.include_playerdata:
                    data = tarfile.TarInfo("playerdata")
                    data.type = tarfile.DIRTYPE
                    archive.addfile(data)
                    if self.include_bot:
                        save = tarfile.TarInfo("playerdata/" + checkpoint.offline_id(checkpoint.BOT) + ".dat")
                        save.size = len(self.player)
                        archive.addfile(save, io.BytesIO(self.player))
        return SimpleNamespace(stdout="")

    def test_failed_flush_and_copy_preserve_last_and_resume_saving(self):
        for self.failure in ("save-off", "save-all flush", "no confirmation", "copy", "save-on"):
            with self.subTest(self.failure):
                self.commands.clear()
                with self.assertRaises((OSError, RuntimeError)):
                    checkpoint.save("last")
                self.assertEqual(self.commands[-1], "save-on")
                self.assertEqual((self.old / "marker").read_text(), "good")
                self.assertEqual(list(self.root.iterdir()), [self.old])

    def test_watchdog_preserves_original_flush_error(self):
        self.failure = "watchdog"
        with self.assertRaisesRegex(RuntimeError, "confirm the world flush"):
            checkpoint.save("last")
        self.assertEqual(self.commands[-1], "save-on")
        self.assertTrue((self.old / "marker").exists())

    def test_life_check_rejects_respawn_or_dead_player_before_install(self):
        for deaths, hp in ((3328, 20.0), (3327, 0), (3326, 20.0)):
            with self.subTest(deaths=deaths, hp=hp), patch.object(
                    checkpoint, "saved_progress", return_value={"deaths": deaths, "health": hp}) as reader:
                self.assertEqual(checkpoint.save("last", expected_deaths=3327), {})
                self.assertEqual((self.old / "marker").read_text(), "good")
                self.assertNotEqual(reader.call_args.args[0], self.old)
                self.assertEqual(list(self.root.iterdir()), [self.old])
                self.assertEqual(self.commands[-1], "save-on")

    def test_life_check_allows_survivor_but_end_save_is_unconditional(self):
        with patch.object(checkpoint, "saved_progress",
                          return_value={"deaths": 0, "health": 1.0}) as reader:
            self.assertTrue(checkpoint.save("last", expected_deaths=0))
            reader.assert_called_once()
            self.assertFalse((self.old / "marker").exists())
            reader.reset_mock()
            self.assertTrue(checkpoint.save("end"))
            reader.assert_not_called()

    def test_incomplete_archive_cannot_displace_last(self):
        self.include_playerdata = False
        with self.assertRaisesRegex(RuntimeError, "missing"):
            checkpoint.save("last")
        self.assertTrue((self.old / "marker").is_file())

    def test_missing_bot_cannot_replace_the_last_checkpoint(self):
        self.include_bot = False
        with self.assertRaisesRegex(RuntimeError, "missing the player"):
            checkpoint.save("last")
        self.assertEqual(self.commands[-1], "save-on")
        self.assertTrue((self.old / "marker").exists())

    def test_summary_and_regions_come_from_saved_player(self):
        with patch.object(checkpoint, "_terrain_files", wraps=checkpoint._terrain_files) as terrain:
            meta = checkpoint.save("last")
        self.assertEqual(terrain.call_args_list[0].args[:2], ("minecraft:the_nether", (135.5, 127.1)))
        self.assertEqual(meta["bot_source"], "playerdata")
        self.assertEqual(meta["bot"]["Health"], "18.50f")
        self.assertEqual(meta["bot"]["Fire"], "296")
        self.assertEqual(meta["bot"]["Dimension"], '"minecraft:the_nether"')
        self.assertEqual(meta["bot"]["inventory_stacks"], 2)
        self.assertEqual(meta["bot"]["inventory_ids"], ["minecraft:ender_pearl"])
        self.assertFalse((self.old / "origin.dat").exists())

    def test_older_metadata_cannot_hide_a_burning_player(self):
        save = self.old / "world" / "playerdata" / (checkpoint.offline_id(checkpoint.BOT) + ".dat")
        save.parent.mkdir(parents=True)
        save.write_bytes(self.player)
        (self.old / "meta.json").write_text('{"bot":{"Health":"20.0f"}}')
        with patch("sys.stdout", new_callable=io.StringIO) as output:
            checkpoint.list_()
        self.assertIn("hp=18.50f", output.getvalue())
        self.assertIn("fireTicks=296", output.getvalue())

    def test_install_failure_rolls_back_original(self):
        rename = Path.rename

        def fail_install(src, dst):
            if src.name == "new":
                raise OSError("destination busy")
            return rename(src, dst)
        with patch.object(Path, "rename", fail_install):
            with self.assertRaisesRegex(OSError, "busy"):
                checkpoint.save("last")
        self.assertTrue((self.old / "marker").is_file())
        self.assertEqual(list(self.root.iterdir()), [self.old])

    def test_replacement_publishes_only_complete_snapshot(self):
        meta = checkpoint.save("last", extra={"portals": {"NETHER": "1,2,3"}})
        self.assertEqual(meta["portals"], {"NETHER": "1,2,3"})
        self.assertEqual((self.old / "world" / "level.dat").read_bytes(), b"abc")
        self.assertTrue((self.old / "meta.json").is_file())
        self.assertFalse((self.old / "marker").exists())
        self.assertEqual(list(self.root.iterdir()), [self.old])

    def test_name_must_stay_inside_checkpoint_directory(self):
        for name in ("..", "../outside", "dir/last", ".previous-last"):
            with self.assertRaises(ValueError):
                checkpoint.save(name)
        self.assertFalse(self.commands)
