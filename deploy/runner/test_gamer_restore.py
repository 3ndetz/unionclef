"""Checkpoint replacement must not inherit the menu's automatic reconnect."""
import ast
from pathlib import Path
from types import SimpleNamespace
import unittest
from unittest.mock import Mock, call, patch


class SnapshotMetadataTests(unittest.TestCase):
    def test_records_the_restore_mode_without_command_text(self):
        tree = ast.parse(Path(__file__).with_name("gamer_smoke.py").read_text(encoding="utf-8"))
        function = next(node for node in tree.body
                        if isinstance(node, ast.FunctionDef) and node.name == "cp_save")
        ns = {"_cp": SimpleNamespace(save=lambda name, **kw: kw["extra"]),
              "DAYLOCK": False, "WEATHER": None, "GRCON": ["test command"],
              "FROM_CP": "start", "RAW_RESUME": True}
        exec(compile(ast.Module(body=[function], type_ignores=[]), "gamer_smoke.py", "exec"), ns)
        result = ns["cp_save"]("after", portals={"NETHER": "1,2,3"})
        self.assertEqual(result["portals"], {"NETHER": "1,2,3"})
        self.assertEqual(result["observation"], {"parent": "start", "raw_resume": True,
                                                "daylock": False, "forced_weather": False,
                                                "extra_commands": 1})
        ns["FROM_CP"] = None
        self.assertFalse(ns["cp_save"]("after", portals={})["observation"]["raw_resume"])


class SearchHistoryTests(unittest.TestCase):
    def setUp(self):
        source = Path(__file__).with_name("gamer_smoke.py").read_text(encoding="utf-8")
        tree = ast.parse(source)
        funcs = [n for n in tree.body if isinstance(n, ast.FunctionDef)
                 and n.name in {"cp_save", "_restore_client_memory"}]
        self.api = Mock()
        self.context = dict(py4j=self.api, _cp=SimpleNamespace(save=lambda name, **kw: kw["extra"]),
                            DAYLOCK=False, WEATHER=None, GRCON=[], FROM_CP="start", RAW_RESUME=True)
        exec(compile(ast.Module(body=funcs, type_ignores=[]), "gamer_smoke.py", "exec"), self.context)
        self.save = self.context["cp_save"]
        self.restore = self.context["_restore_client_memory"]

    def test_paged_round_trip_includes_negative_chunks_and_separate_dimensions(self):
        nether = [[i - 256, -i] for i in range(514)]
        history = {"NETHER": nether, "END": [[-256, 0]]}
        self.api.return_value = {"portals": {"NETHER": "1,2,-3"}, "exploration": history}
        saved = self.save("new")
        self.api.assert_called_once_with("client-memory", t=15)
        self.api.reset_mock()
        self.api.return_value = {"ok": True}
        with patch("builtins.print"):
            self.restore(saved)
        self.assertEqual(self.api.call_args_list, [
            call("setportal", dim="NETHER", x=1, y=2, z=-3, t=15),
            call("setexplored", dim="NETHER", pairs=nether[:256], t=15),
            call("setexplored", dim="NETHER", pairs=nether[256:512], t=15),
            call("setexplored", dim="NETHER", pairs=nether[512:], t=15),
            call("setexplored", dim="END", pairs=[[-256, 0]], t=15)])

    def test_final_capture_never_reads_an_empty_tracker_after_logout(self):
        history = {"NETHER": [[23, 12]]}
        saved = self.save("final", portals={}, exploration=history)
        self.api.assert_not_called()
        self.assertEqual(history, saved["exploration"])

    def test_old_saves_malformed_chunks_and_rejected_pages(self):
        with patch("builtins.print") as report:
            self.restore({"portals": {}})
            for bad in (None, [], {"OTHER": [[0, 0]]}, {"END": [[1.5, 0]]},
                        {"NETHER": [[0, 0], [1]]}, {"NETHER": [[True, 1]]},
                        {"NETHER": [[1875000, 0]]}):
                self.restore({"exploration": bad})
            self.api.assert_not_called()
            self.api.return_value = {"ok": False}
            self.restore({"exploration": {"NETHER": [[i, 1] for i in range(300)]}})
            self.api.assert_called_once()
            report.assert_called_with("  NETHER search history restored 0/300 chunks")


class RestoreBoundaryTests(unittest.TestCase):
    def setUp(self):
        # Load the production boundary without CLI/import-time game side effects.
        tree = ast.parse(Path(__file__).with_name("gamer_smoke.py").read_text())
        function = next(node for node in tree.body
                        if isinstance(node, ast.FunctionDef)
                        and node.name == "restore_checkpoint")
        self.namespace = {"StandDown": RuntimeError}
        exec(compile(ast.Module(body=[function], type_ignores=[]),
                     "gamer_smoke.py", "exec"), self.namespace)
        self.restore = self.namespace["restore_checkpoint"]

    def test_deliberate_logout_prevents_restore_rejoin(self):
        events = []
        state = {"online": True, "reconnect": True}
        metadata = {"source": "saved-world"}

        def logout(op, **kwargs):
            self.assertEqual(op, "disconnect-confirmed")
            state.update(online=False, reconnect=False)
            events.append("logout")
            return {"inGame": False, "runner": "active=false"}

        def replace_world(name):
            # Model server restart: a pending menu retry would rejoin here.
            state["online"] = state["reconnect"]
            self.assertFalse(state["online"])
            self.assertEqual(name, "saved")
            events.append("restore")
            return metadata

        self.namespace.update(py4j=logout, _cp=SimpleNamespace(restore=replace_world))
        self.assertIs(self.restore("saved"), metadata)
        self.assertEqual(events, ["logout", "restore"])

    def test_unconfirmed_or_active_boundary_never_swaps_world(self):
        for boundary in ({}, {"inGame": True, "runner": "active=false"},
                         {"inGame": False, "runner": "active=true"},
                         {"inGame": False}):
            with self.subTest(boundary=boundary):
                swaps = []
                self.namespace.update(py4j=lambda *a, **k: boundary,
                    _cp=SimpleNamespace(restore=lambda name: swaps.append(name)))
                with self.assertRaisesRegex(RuntimeError, "logout was not confirmed"):
                    self.restore("saved")
                self.assertEqual(swaps, [])

    def test_transport_failure_never_swaps_world(self):
        swaps = []
        def fail(*args, **kwargs):
            raise OSError("gateway unavailable")
        self.namespace.update(py4j=fail,
            _cp=SimpleNamespace(restore=lambda name: swaps.append(name)))
        with self.assertRaisesRegex(OSError, "gateway unavailable"):
            self.restore("saved")
        self.assertEqual(swaps, [])

    def test_restore_failure_remains_failure(self):
        def fail(name):
            raise OSError("server restore failed")
        self.namespace.update(py4j=lambda *a, **k: {"inGame": False, "runner": "active=false"},
            _cp=SimpleNamespace(restore=fail))
        with self.assertRaisesRegex(OSError, "server restore failed"):
            self.restore("saved")


if __name__ == "__main__":
    unittest.main()
