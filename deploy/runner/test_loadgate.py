import unittest
from unittest import mock

import loadgate


class Meter:
    def __init__(self, *values):
        self.values = list(values)

    def read(self):
        return self.values.pop(0)


class LoadGate(unittest.TestCase):
    def test_every_resource_is_named(self):
        self.assertEqual("", loadgate.shortage(30, 64, 200))
        why = loadgate.shortage(99, 4, 10)
        for word in ("cpu", "RAM", "disk"):
            self.assertIn(word, why)

    def test_cpu_is_measured_since_the_previous_read(self):
        ticks = iter([(0, 0), (50, 100), (50, 200)])
        c = loadgate.Cpu(lambda: next(ticks))
        self.assertEqual([50.0, 100.0], [c.read(), c.read()])

    def test_a_spike_does_not_end_the_run(self):
        o = loadgate.Overload(Meter(99, 99, 99, 99, 99, 50, 99), lambda: 64)
        self.assertEqual([""] * 7, [o.poll() for _ in range(7)])

    def test_sustained_load_or_low_memory_ends_it(self):
        n = loadgate.OVERLOAD_POLLS
        busy = loadgate.Overload(Meter(*[99] * n), lambda: 64)
        full = loadgate.Overload(Meter(*[20] * n), lambda: 4)
        for o in (busy, full):
            said = [o.poll() for _ in range(n)]
            self.assertEqual([""] * (n - 1), said[:-1])
            self.assertTrue(said[-1])

    def test_wait_gives_up_and_says_so(self):
        with mock.patch.object(loadgate.time, "sleep"):
            self.assertFalse(loadgate.wait(-1, lambda: (99, 64, 200)))
            self.assertTrue(loadgate.wait(-1, lambda: (10, 64, 200)))


if __name__ == "__main__":
    unittest.main()
