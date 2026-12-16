"""Exercise the actual line protocol with a local stand-in for the Java entry point."""
from pathlib import Path
import sys
import unittest
from unittest.mock import patch

sys.path.insert(0, str(Path(__file__).resolve().parent))
from uctest import harness

_FAKE_GATEWAY = """
import os, sys, time, types
class Entry:
    def echo(self, value):
        return value
    def pid(self):
        return os.getpid()
    def fail(self):
        raise ValueError("fixture error")
    def close_pipe(self):
        sys.exit(1)
    def delayed(self):
        time.sleep(0.35)
        return "late"
    def short_batch(self):
        print("[]", flush=True)
        return "late batch"
    def wrong_item(self):
        print("[42]", flush=True)
        return "late item"
    def garbled(self):
        print("not JSON", flush=True)
        return "wrong"
class Gateway:
    def __init__(self, **kw):
        self.entry_point = Entry()
    def close(self):
        pass
sys.modules["py4j.java_gateway"] = types.SimpleNamespace(
    JavaGateway=Gateway, GatewayParameters=lambda **kw: kw)
"""


class BridgeTest(unittest.TestCase):
    def setUp(self):
        self.children = []
        popen = harness.subprocess.Popen

        def fake(cmd, **kwargs):
            self.assertEqual(cmd[:3], ["docker", "exec", "-i"])
            p = popen([sys.executable, "-u", "-c", _FAKE_GATEWAY + cmd[-1]], **kwargs)
            self.children.append(p)
            return p

        replacement = patch.object(harness.subprocess, "Popen", fake)
        replacement.start()
        self.addCleanup(replacement.stop)
        self.bot = harness.Py4jClient("one")

    def tearDown(self):
        for p in self.children:
            self.assertIsNotNone(p.poll())
            self.assertTrue(p.stdin.closed and p.stdout.closed)

    def test_multiple_calls_and_errors_do_not_cross_actors(self):
        with harness.reuse_bridges():
            before = self.bot.call("pid")
            other = harness.Py4jClient("two")
            self.assertNotEqual(before, other.call("pid"))
            self.assertFalse(self.bot.try_call("fail")[0])
            self.assertEqual(self.bot.batch([("echo", "a\nb"), ("pid",)]), ["a\nb", before])
            self.assertEqual(harness.Py4jClient("one").call("pid"), before)
        self.assertEqual(len(self.children), 2)

    def test_timeout_or_broken_pipe_discards_reply_without_retry(self):
        with harness.reuse_bridges():
            for n, method in enumerate(("delayed", "close_pipe", "garbled", "short_batch", "wrong_item"), 1):
                self.bot.call("pid")
                ok, _ = self.bot.try_call(method, timeout=0.05 if method == "delayed" else 2)
                self.assertFalse(ok)
                self.assertEqual(len(self.children), n)
                self.assertIsNotNone(self.children[-1].poll())
            self.assertEqual(self.bot.call("echo", 123), 123)

    def test_scope_ends_on_error_and_default_stays_one_shot(self):
        with self.assertRaises(RuntimeError), harness.reuse_bridges():
            self.bot.call("pid")
            raise RuntimeError("suite stopped")
        with patch.object(harness, "sh") as sh:
            sh.return_value.returncode = 0
            sh.return_value.stdout = '[]'
            with harness.reuse_bridges(False), self.assertRaises(harness.Py4jError):
                self.bot.call("echo", 1)
            sh.assert_called_once()
        self.assertEqual(len(self.children), 1)


if __name__ == "__main__":
    unittest.main()
