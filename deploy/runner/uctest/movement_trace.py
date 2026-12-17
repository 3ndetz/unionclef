"""Persist the bounded client tick trace without conflating retries."""
import json
from pathlib import Path
import time


def start(ctx, name):
    ctx.geo["trace_enabled"] = True
    if ctx.bot.py.call("setMovementTrace", True) is not True:
        raise RuntimeError("movement trace could not start")
    ctx.geo["sequence"] = 0
    ctx.geo["trace_path"] = ctx.art.path(f"{name}-ticks-{time.time_ns()}.jsonl")


def drain(ctx):
    """Read each tick once. A missing page cannot establish an uninterrupted approach."""
    rows = ctx.bot.py.call("getMovementTrace", ctx.geo["sequence"])
    with Path(ctx.geo["trace_path"]).open("a", encoding="utf-8") as output:
        for raw in rows:
            row = json.loads(raw)
            if "error" in row or row.get("seq") != ctx.geo["sequence"] + 1:
                raise RuntimeError("incomplete movement trace")
            ctx.geo["sequence"] = row["seq"]
            output.write(raw + "\n")
            yield row


def stop(ctx):
    if ctx.geo.get("trace_enabled"):
        if ctx.bot.py.call("setMovementTrace", False) is not True:
            raise RuntimeError("movement trace could not stop")
        ctx.geo["trace_enabled"] = False
