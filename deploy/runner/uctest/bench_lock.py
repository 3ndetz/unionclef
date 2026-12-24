"""One runner on the bench at a time, whichever script it is.

2026-12-23: a second gamer_smoke process logged the shared client out two minutes into another
run, and an hour was spent polling a title screen. run_suite had a lock file of its own,
gamer_smoke never looked at it, and that lock was judged by age, so a suite longer than twenty
minutes lost it while still running. The operating system holds this one: it goes away with the
process, killed or not, and never before.

`python -m uctest.bench_lock` exits 1 and names the holder when the bench is taken.
"""
import os
import sys
import tempfile

# The survival world with a client of its own is a second bench.
PATH = os.path.join(tempfile.gettempdir(), "uctest_bench%s.lock"
                    % ("_" + os.environ["UC_GAMER_CLIENT"] if os.environ.get("UC_GAMER_CLIENT") else ""))
_AT = 1 << 20     # Windows locks are mandatory: lock past the text so the holder stays readable
_held = None


def _lock(fh):
    if os.name == "nt":
        import msvcrt
        fh.seek(_AT)
        msvcrt.locking(fh.fileno(), msvcrt.LK_NBLCK, 1)
    else:
        import fcntl
        fcntl.flock(fh.fileno(), fcntl.LOCK_EX | fcntl.LOCK_NB)


def take(who, path=PATH):
    """None when the lock is ours until this process ends, otherwise the holder's description."""
    global _held
    fh = open(path, "a+b")
    try:
        _lock(fh)
    except OSError:
        fh.seek(0)
        holder = fh.read(400).decode("utf-8", "replace").strip()
        fh.close()
        return holder or "unknown holder"
    fh.truncate(0)
    fh.write(f"pid {os.getpid()}: {who}".encode("utf-8"))
    fh.flush()
    _held = fh
    return None


def release():
    global _held
    if _held is not None:
        _held.close()
        _held = None


if __name__ == "__main__":
    busy = take("check")
    if busy:
        print(f"bench is taken by {busy}")
    sys.exit(1 if busy else 0)
