"""End an owned survival observation before stopping its defence.

The world keeps ticking during diagnostics and checkpoint copying. Disconnect
first, confirm it, then stop tasks; a failed disconnect must leave defence live.
No container, server, inventory, health or game rules are changed.
"""
import inspect
import json
import re

from . import process


class DeathCounters:
    """Compare each death source with its last available reading."""

    def __init__(self):
        self.client = None
        self.server = None
        self.server_observed = False

    def observe(self, client, reply):
        match = re.search(r"has (\d+) \[", reply or "")
        server = int(match.group(1)) if match else None
        if (reply or "").endswith("none is set"):
            server = 0  # A fresh scoreboard before the first death.
        self.server_observed = server is not None
        if client is not None:
            client = int(client)
        died = ((client is not None and self.client is not None and client > self.client)
                or (server is not None and self.server is not None and server > self.server))
        # A timed-out RCON request is a gap. A counter reset starts a new baseline.
        if client is not None:
            self.client = client
        if server is not None:
            self.server = server
        return died


def watchdog_crashed(lines):
    return any("Server Watchdog/ERROR" in line and "server will forcibly shutdown" in line
               for line in lines)


def rejoined_during_run(lines, bot):
    """Match the server's own join after activation, even between two online polls."""
    marker = re.compile(r"\[Server thread/INFO\]: " + re.escape(bot) + r" joined the game\s*$")
    return any(marker.search(line) for line in lines)


class PositionSamples:
    """Longest span of matching position samples, irrespective of the ladder.

    A pair of equal samples does not rule out movement between them. The
    readings guide video review and never change the gameplay verdict.
    """

    def __init__(self):
        self.current = None
        self.longest = None
        self.samples = 0

    def observe(self, seconds, dimension, position):
        if not position or not dimension:
            self.current = None
            self.samples = 0
            return
        key = (dimension, position)
        if key != self.current:
            self.current = key
            self.since = seconds
            self.samples = 1
            return
        self.samples += 1
        span = seconds - self.since
        if self.longest is None or span > self.longest[0]:
            self.longest = (span, self.since, seconds, self.samples, dimension, position)

    def report(self):
        if self.longest is None:
            return "no repeated position observed"
        span, start, end, n, dim, pos = self.longest
        return (f"longest repeated position: {span:.1f}s at {dim} {pos} "
                f"({n} samples, t={start:.1f}s to {end:.1f}s)")


class ObjectiveSnapshots:
    """Track inventory peaks and live End crossings independently of the ladder."""

    def __init__(self, initial, dimension=None):
        self.peak = self._counts(initial)
        self.dimension = self._dimension(dimension)
        self.saved_crossings = set()

    @staticmethod
    def _dimension(value):
        return {"overworld": "overworld", "end": "end", "the_end": "end",
                "nether": "nether", "the_nether": "nether"}.get(
                    str(value).strip().lower().removeprefix("minecraft:"))

    @staticmethod
    def _counts(inv):
        items = inv.get("objectives") if isinstance(inv, dict) else None
        if not isinstance(items, dict) or any(type(n) is not int or n < 0 for n in items.values()):
            return None
        return dict(items)

    def capture(self, inv, *, alive, rung_saved, save, dimension=None):
        """One snapshot per poll. A failed save can be retried on the next reading."""
        if not alive:
            return False
        current = self._counts(inv)
        if self.peak is None and current is not None:
            self.peak = current
        gains = {key: n for key, n in (current or {}).items() if n > self.peak.get(key, 0)}
        changes = [f"{key}={n}" for key, n in sorted(gains.items())]
        here = self._dimension(dimension)
        crossing = (self.dimension, here)
        if crossing in (("overworld", "end"), ("end", "overworld")) and crossing not in self.saved_crossings:
            # Crossing is an observation. Neither a dragon kill nor credits
            # can be inferred from the dimension alone.
            changes.append(" -> ".join(crossing))
        else:
            crossing = None
        if changes and not rung_saved and not save("observed " + ", ".join(changes)):
            return False
        if gains:
            self.peak.update(gains)
        if crossing:
            self.saved_crossings.add(crossing)
        if here:
            self.dimension = here
        return bool(changes) and not rung_saved


def save_in_series(series, keep, name, note, *, save, drop):
    """Only rotate after a real save. A disk budget refusal returns empty metadata."""
    if not save(name, note=note):
        return False
    series.append(name)
    while len(series) > keep:
        drop(series.pop(0))
    return True


class NetherEntry:
    """Report one observed Overworld to Nether transition per playthrough."""
    def __init__(self, saved_dimension=""):
        self.started_in_nether = "NETHER" in str(saved_dimension).upper()
        self.seen_nether = self.started_in_nether
        self.seen_overworld = False

    @classmethod
    def from_checkpoint(cls, meta):
        # End saves disconnect first, so the live RCON player can be absent.
        meta = meta or {}
        dim = (meta.get("bot") or {}).get("Dimension")
        offline = meta.get("bot_offline_pos")
        if not dim and isinstance(offline, (list, tuple)) and offline:
            dim = offline[0]
        return cls(dim)

    def observe(self, dimension):
        if self.seen_nether:
            return False
        name = str(dimension).upper()
        if "NETHER" in name:
            self.seen_nether = True
            return self.seen_overworld
        if "OVERWORLD" in name:
            self.seen_overworld = True
        elif "END" in name:
            self.seen_overworld = False
        return False


def ladder_advances(order, initial, observed):
    """Keep actual advances in observation order. Pearls and rods can come in either order."""
    def stage(rung):
        return order.index("blaze" if rung == "ender" and "blaze" in order else rung)

    frontier = max((stage(r) for r in initial), default=-1)
    return [r for r in observed if r not in initial and stage(r) >= frontier]


def ladder_credit(order, initial, observed, wanted=None):
    """Return the new stage that earns credit, or None.

    An explicitly requested craft can be measured with a late kit. A default
    survival run cannot pass by rebuilding the same kit. Neither of the two
    ingredients for eyes proves that the other one has been obtained.
    """
    if wanted is not None and wanted not in order:
        return None
    if wanted is not None and wanted in observed and wanted not in initial:
        return wanted
    newer = ladder_advances(order, initial, observed)
    if wanted is not None:
        newer = [r for r in newer if order.index(r) > order.index(wanted)
                 and {r, wanted} != {"blaze", "ender"}]
    return max(newer, key=order.index, default=None)


def inventory_counts(inv):
    """Count the player's slots once. heldItem mirrors the selected hotbar slot."""
    if not isinstance(inv, dict) or inv.get("ok") is not True:
        return None
    slots = inv.get("slots")
    # 1.21.11 returns 43 slots including the two extra equipment indices.
    if not isinstance(slots, list) or len(slots) != 43:
        return None
    totals = {}
    for index, slot in enumerate(slots):
        if not isinstance(slot, dict) or slot.get("index") != index:
            return None
        if slot.get("empty") is True:
            continue
        item, count = slot.get("item"), slot.get("count")
        if (slot.get("empty") is not False or not isinstance(item, str) or not item
                or type(count) is not int or count < 1):
            return None
        totals[item] = totals.get(item, 0) + count
    return totals


def objective_counts(inv):
    """Report quantities even when the ladder already saw the item on resume."""
    totals = inventory_counts(inv)
    if totals is None:
        return None
    return {item: totals["minecraft:" + item]
            for item in ("ender_pearl", "blaze_rod", "blaze_powder", "ender_eye", "elytra")
            if "minecraft:" + item in totals}


INVENTORY_SOURCE = inspect.getsource(inventory_counts) + "\n" + inspect.getsource(objective_counts)


def objective_delta(start, end):
    """Describe the two observed inventories. A count change never scores a rung."""
    if not isinstance(start, dict) or not isinstance(end, dict):
        return "unavailable"
    before, after = start.get("objectives"), end.get("objectives")
    if not isinstance(before, dict) or not isinstance(after, dict):
        return "unavailable"
    changes = []
    for item in sorted(before.keys() | after.keys()):
        old, new = before.get(item, 0), after.get(item, 0)
        if type(old) is not int or type(new) is not int or min(old, new) < 0:
            return "unavailable"
        if old != new:
            changes.append(f"{item} {old} -> {new} ({new-old:+d})")
    return ", ".join(changes) or "unchanged"


def save_nether_entry(*, raw, bot, run, command, save):
    """Keep the live playthrough independent of the assisted Nether drill."""
    if raw:
        print("  NETHER ENTERED -- saving nether-raw without intervention", flush=True)
        return save("nether-raw", note=f"unassisted portal crossing, run {run}")

    print("  NETHER ENTERED -- clearing nearby hostiles + healing, then saving nether-fresh", flush=True)
    for mob in ("zombie", "skeleton", "enderman", "ghast", "blaze", "piglin", "hoglin",
                "zombified_piglin", "magma_cube", "wither_skeleton", "creeper"):
        try:
            command(f"kill @e[type=minecraft:{mob},distance=..80]")
        except Exception:
            pass
    try:
        command(f"effect give {bot} minecraft:instant_health 1 20 true")
        command(f"effect give {bot} minecraft:regeneration 10 4 true")
        command(f"effect give {bot} minecraft:fire_resistance 30 0 true")
    except Exception:
        pass
    return save("nether-fresh", note=f"assisted Nether entry, run {run}")


def disconnect_before_stop(in_game, disconnect, stop, *, timeout=5.0,
                           clock=None, sleep=None):
    """Confirm world exit before calling stop; raise without stop on timeout."""
    import time
    clock = clock or time.monotonic
    sleep = sleep or time.sleep
    # An offline menu can still own a pending reconnect. Cancel that intent
    # even when the world is already absent before confirming the boundary.
    disconnect()
    deadline = clock() + timeout
    while in_game():
        if clock() >= deadline:
            raise RuntimeError('Disconnect not confirmed; keeping survival active')
        sleep(0.1)
    result = stop()
    if in_game():
        raise RuntimeError('Client rejoined during survival teardown')
    return result


def disconnect_gateway(gateway):
    """Cancel menu reconnects through the public logout primitive, then stop."""
    import time
    mc, j = gateway.entry_point, gateway.jvm
    client = j.net.minecraft.class_310.method_1551()

    def disconnect():
        if not mc.disconnectFromServer():
            raise RuntimeError('Deliberate logout failed; keeping survival active')

    def stop():
        # stopPathing queues @stop even after logout. Its return is only an
        # enqueue acknowledgement; the following client-thread barrier is proof.
        mc.stopPathing()
        method = next(m for m in mc.getClass().getMethods()
                      if m.getName() == 'getRunnerStatus' and m.getParameterCount() == 0)
        handle = j.java.lang.invoke.MethodHandles.lookup().unreflect(method).bindTo(mc)
        handle = handle.asType(j.java.lang.invoke.MethodType.methodType(
            j.java.lang.Class.forName('java.lang.Object')))
        work = j.java.lang.invoke.MethodHandleProxies.asInterfaceInstance(
            j.java.lang.Class.forName('java.util.concurrent.Callable'), handle)
        future = j.java.util.concurrent.FutureTask(work)
        client.execute(future)
        runner = str(future.get(20, j.java.util.concurrent.TimeUnit.SECONDS))
        if not runner.startswith('active=false'):
            raise RuntimeError('Gamer stop not confirmed: ' + runner)
        return {'runner': runner, 'inGame': False, 'epochMs': int(time.time() * 1000)}

    return disconnect_before_stop(mc.inGame, disconnect, stop)


# Containers have py4j, not the host runner package. Ship these exact functions
# rather than maintaining a second copy of the safety sequence in each wrapper.
GATEWAY_SOURCE = (inspect.getsource(disconnect_before_stop) + '\n' +
                  inspect.getsource(disconnect_gateway))


def disconnect_and_stop(container, port=25333):
    """Disconnect one owned client and return its confirmed inactive status."""
    code = GATEWAY_SOURCE + """
import json, sys
from py4j.java_gateway import JavaGateway, GatewayParameters
gateway = JavaGateway(gateway_parameters=GatewayParameters(
    port=int(sys.argv[1]), auto_convert=True))
try:
    print(json.dumps(disconnect_gateway(gateway)))
finally:
    gateway.close()
"""
    result = process.run(['docker', 'exec', container, 'python3', '-c', code, str(port)],
                         capture_output=True, text=True, check=True, timeout=35)
    return json.loads(result.stdout.strip().splitlines()[-1])
