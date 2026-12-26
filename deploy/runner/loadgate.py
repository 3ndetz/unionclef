"""Keep the bench from choking the PC it shares (docs/CHECKLIST.md, section 0b).

    python loadgate.py            one 5 s reading; exit 0 when there is room
    python loadgate.py wait [MIN] block until there is room for a run or a build (default 60 min)

gamer_smoke.py and run_suite.py call wait() themselves, and gamer_smoke.py ends a run early, with its
usual checkpoint, when Overload says the PC has been saturated for about two minutes.

The readings come from GetSystemTimes / GlobalMemoryStatusEx, so watching costs nothing. Do not replace
them with Get-CimInstance polling: the WMI provider alone took 1.6 cores on 2026-12-26.
Pausing the containers instead of ending the run does not work: the server's watchdog kills a world
whose tick took over 60 s, and the runner's calls into a paused client fail.
"""
import ctypes
import shutil
import sys
import time

START_CPU = 70.0      # one lane adds about 20% of the 24 cores
OVERLOAD_CPU = 95.0
OVERLOAD_POLLS = 6    # polls of about 20 s
MIN_RAM_GB = 16.0
MIN_DISK_GB = 40.0


class _Memory(ctypes.Structure):
    _fields_ = [("length", ctypes.c_ulong), ("load", ctypes.c_ulong)] + [
        (n, ctypes.c_ulonglong) for n in ("total", "avail", "pageTotal", "pageAvail", "virtTotal", "virtAvail", "ext")]


def _times():
    idle, kernel, user = (ctypes.c_ulonglong() for _ in range(3))
    if not ctypes.windll.kernel32.GetSystemTimes(ctypes.byref(idle), ctypes.byref(kernel), ctypes.byref(user)):
        raise ctypes.WinError()
    return idle.value, kernel.value + user.value      # kernel time includes idle time


class Cpu:
    """The whole PC's CPU use in percent since the previous read()."""

    def __init__(self, times=_times):
        self.times = times
        self.last = times()

    def read(self):
        now = self.times()
        idle, total = now[0] - self.last[0], now[1] - self.last[1]
        self.last = now
        return 100.0 * (1.0 - idle / total) if total > 0 else 0.0


def cpu(seconds):
    c = Cpu()
    time.sleep(seconds)
    return c.read()


def ram_gb():
    m = _Memory()
    m.length = ctypes.sizeof(m)
    ctypes.windll.kernel32.GlobalMemoryStatusEx(ctypes.byref(m))
    return m.avail / 2 ** 30


def disk_gb():
    return shutil.disk_usage("C:\\").free / 2 ** 30


def shortage(cpu_pct, ram, disk):
    """Why the PC has no room, or an empty string."""
    out = []
    if cpu_pct > START_CPU:
        out.append(f"cpu {cpu_pct:.0f}% > {START_CPU:.0f}%")
    if ram < MIN_RAM_GB:
        out.append(f"free RAM {ram:.1f} GB < {MIN_RAM_GB:.0f}")
    if disk < MIN_DISK_GB:
        out.append(f"free disk {disk:.0f} GB < {MIN_DISK_GB:.0f}")
    return ", ".join(out)


def say(text):
    print(f"[loadgate {time.strftime('%H:%M:%S')}] {text}", flush=True)


def wait(max_min=60.0, read=lambda: (cpu(20), ram_gb(), disk_gb())):
    """True once a 20 s average has room. The first miss is said at once, then every 5 minutes."""
    end, told = time.time() + max_min * 60, 0.0
    while True:
        why = shortage(*read())
        if not why:
            return True
        if time.time() > end:
            say(f"still no room after {max_min:g} min: {why}")
            return False
        if time.time() - told > 300:
            say(f"waiting: {why}")
            told = time.time()
        time.sleep(10)


class Overload:
    """Fed once per poll. Says why the run has to give the PC back, or an empty string."""

    def __init__(self, meter=None, ram=ram_gb):
        self.meter, self.ram, self.streak = meter or Cpu(), ram, 0

    def poll(self):
        c, r = self.meter.read(), self.ram()
        self.streak = self.streak + 1 if c > OVERLOAD_CPU or r < MIN_RAM_GB / 2 else 0
        return f"cpu {c:.0f}%, free RAM {r:.1f} GB for {self.streak} polls" if self.streak >= OVERLOAD_POLLS else ""


if __name__ == "__main__":
    if sys.argv[1:2] == ["wait"]:
        ok = wait(float(sys.argv[2]) if len(sys.argv) > 2 else 60.0)
        say("room for a run" if ok else "no room")
        sys.exit(0 if ok else 1)
    _c, _r, _d = cpu(5), ram_gb(), disk_gb()
    _why = shortage(_c, _r, _d)
    say(f"cpu {_c:.0f}%, free RAM {_r:.1f} GB, free disk {_d:.0f} GB: {_why or 'room for a run'}")
    sys.exit(1 if _why else 0)
