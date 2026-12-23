import os
import subprocess
import sys
import tempfile
import unittest

from uctest import bench_lock

HERE = os.path.dirname(os.path.abspath(__file__))
HOLD = ("import sys; from uctest import bench_lock as b; "
        "print(b.take('other', sys.argv[1]), flush=True); sys.stdin.read()")


class BenchLockTest(unittest.TestCase):
    def test_second_process_is_refused_until_the_first_is_killed(self):
        path = os.path.join(tempfile.mkdtemp(), "bench.lock")
        other = subprocess.Popen([sys.executable, "-c", HOLD, path], cwd=HERE, text=True,
                                 stdin=subprocess.PIPE, stdout=subprocess.PIPE,
                                 creationflags=getattr(subprocess, "CREATE_NO_WINDOW", 0))
        try:
            self.assertEqual(other.stdout.readline().strip(), "None")
            self.assertIn(": other", bench_lock.take("me", path))
        finally:
            other.kill()
            other.communicate()
        self.assertIsNone(bench_lock.take("me", path))
        bench_lock.release()


if __name__ == "__main__":
    unittest.main()
