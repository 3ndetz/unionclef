"""Send real inventory input to the test client's own virtual display.

The host sends one script to python inside the client. A docker exec per
read can take longer than the result stays on screen. Only read state
through Py4J here. The two clicks must go through the window manager.
"""
import inspect
import json
from pathlib import Path
import re
import time

from . import process


def run(client):
    result = process.run(
        ["docker", "exec", "-i", "-e", "DISPLAY=:0", client.container,
         "python3", "-u", "-", str(client.port)],
        input=client_script().encode("utf-8"), capture_output=True, timeout=30)
    if result.returncode:
        raise RuntimeError("inventory input failed: " + result.stderr.decode(errors="replace")[-350:])
    return json.loads(result.stdout)


def output_position(width, height, scale):
    # PlayerScreenHandler's personal output is at (154,28) relative to
    # the standard 176 by 166 background with the recipe book closed.
    factor = 1
    while ((not scale or factor < scale) and width // (factor+1) >= 320
           and height // (factor+1) >= 240):
        factor += 1
    w = (width + factor-1) // factor
    h = (height + factor-1) // factor
    if w < 176 or h < 166:
        raise ValueError("inventory would be clipped")
    return ((w-176)//2 + 162)*factor, ((h-166)//2 + 36)*factor


def ready_to_click(mc, after, expected, inputs):
    """Use the most recent complete client tick. A visible result can
    precede putting the remaining planks back into the inventory.
    """
    latest = None
    for raw in mc.getMovementTrace(after):
        row = json.loads(raw)
        if "error" in row or row.get("seq") != after + 1:
            raise RuntimeError("trace gap before inventory click")
        after = row["seq"]
        if row["event"] == "end-client-tick":
            latest = row
    return after, bool(latest and latest.get("personalResult") == expected
                       and latest.get("personalGrid") == inputs and latest["cursorEmpty"]
                       and "BeatMinecraftTask" in latest.get("tasks", []))


def collect(mc, check_output):
    def xdo(*args):
        return check_output(["xdotool", *map(str, args)], text=True, timeout=2).strip()

    opts = dict(line.split(":", 1) for line in Path("/mc-data/options.txt").read_text().splitlines()
                if line.startswith(("key_key.inventory:", "guiScale:")))
    binding = opts["key_key.inventory"]
    if not re.fullmatch(r"key\.keyboard\.[a-z]", binding):
        raise ValueError("test needs a letter bound to inventory")
    key = binding[-1]
    win = xdo("getwindowfocus")
    geom = dict(line.split("=", 1) for line in xdo("getwindowgeometry", "--shell", win).splitlines())
    x, y = output_position(int(geom["WIDTH"]), int(geom["HEIGHT"]), int(opts["guiScale"]))
    result = dict(position=[x, y], clicks=[])

    def issued():
        return int(re.search(r"\bshIssued=(\d+)", mc.placeStats()).group(1))

    def slot():
        return mc.getOpenScreenTooltip(0, 0)

    if mc.getOpenScreen().get("open"):
        return dict(result, error="another screen already open")
    xdo("key", key)
    try:
        # Keep the pointer over the output before watching for a match.
        time.sleep(0.18)
        xdo("mousemove", "--window", win, x, y)
        sequence = 0
        for expected, count, inputs in (("minecraft:stick", 4, 2), ("minecraft:crafting_table", 1, 4)):
            deadline = time.monotonic() + 10
            while time.monotonic() < deadline:
                sequence, ready = ready_to_click(mc, sequence, expected, inputs)
                if ready:
                    break
                time.sleep(0.015)
            else:
                return dict(result, error="no free cursor and output for " + expected)
            if xdo("getwindowfocus") != win:
                return dict(result, error="lost focus before click")
            visible = slot()
            if not visible.get("ok"):
                return dict(result, error=visible.get("reason") or "inventory closed")
            if visible.get("item") != expected or visible.get("count") != count:
                return dict(result, error="changed output before click")
            before = issued()
            start = time.time_ns() // 1_000_000
            try:
                xdo("keydown", "Shift_L", "mousedown", "1", "sleep", "0.035")
            finally:
                xdo("mouseup", "1", "keyup", "Shift_L")
            view = slot()
            stop = time.time_ns() // 1_000_000
            after = issued()
            result["clicks"].append(dict(item=expected, count=count, start=start, stop=stop,
                                         cleared=view.get("empty"), before=before, after=after))
            if before != after or not view.get("empty"):
                return dict(result, error="worker interfered or output remained")
        return result
    finally:
        if slot().get("ok") and xdo("getwindowfocus") == win:
            xdo("key", key)


def client_script():
    # The client image has Py4J and xdotool but no checkout of the runner.
    return """
import json
from pathlib import Path
import re
import subprocess
import sys
import time
from py4j.java_gateway import JavaGateway, GatewayParameters
""" + inspect.getsource(output_position) + inspect.getsource(ready_to_click) + inspect.getsource(collect) + """
gateway = JavaGateway(gateway_parameters=GatewayParameters(
    address="127.0.0.1", port=int(sys.argv[1]), auto_convert=True, read_timeout=3))
try:
    print(json.dumps(collect(gateway.entry_point, subprocess.check_output)))
finally:
    gateway.close()
"""
