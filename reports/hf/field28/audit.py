"""Verify the survival clip's server counters and the client health graph."""
from pathlib import Path
import json
import nbtlib

runner = Path(__file__).resolve().parents[3] / "deploy/runner"
source = runner / "artifacts/survival-20261215"
player = "cb8367e9-7b5a-367c-a805-35160ec93aba"
fields = [("mined", "warped_stem"), ("picked_up", "warped_stem"),
          ("crafted", "crafting_table"), ("crafted", "stick"),
          ("crafted", "stone_pickaxe"), ("broken", "stone_sword"),
          ("killed", "enderman"), ("custom", "deaths")]


def save(name):
    world = runner / "checkpoints" / name / "world"
    stats = json.loads((world / "stats" / (player + ".json")).read_text())["stats"]
    nbt = nbtlib.load(world / "playerdata" / (player + ".dat"))
    inventory = {}
    for item in nbt["Inventory"]:
        key = str(item["id"]).removeprefix("minecraft:")
        inventory[key] = inventory.get(key, 0) + int(item.get("count", 1))
    counts = [stats["minecraft:" + k].get("minecraft:" + v, 0) for k, v in fields]
    return nbt, inventory, counts


def evidence():
    start, pack, a = save("dec15-step-latchA")
    end, after, b = save("dec15-step-sillA")
    assert start["Dimension"] == "minecraft:the_nether" and end["Dimension"] == "minecraft:overworld"
    assert start["Health"] == 20 and start["foodLevel"] == 20
    assert not any(key.endswith("_pickaxe") or key in ("stick", "blaze_rod") for key in pack)
    assert pack["ender_pearl"] == 14 and after.get("ender_pearl", 0) == 0
    assert [y - x for x, y in zip(a, b)] == [4, 3, 1, 4, 1, 1, 1, 1]
    with (source / "sillA-ticks.jsonl").open(encoding="utf-8") as stream:
        samples = [[r["seq"], round(r["hp"], 2), r["lava"]]
                   for r in map(json.loads, stream) if 2452 <= r["seq"] <= 2477]
    assert len(samples) == 26 and samples[0] == [2452, 7.72, False]
    assert samples[12] == [2464, 3.78, True] and samples[-1] == [2477, 0, True]
    return samples


if __name__ == "__main__":
    chart = Path(__file__).with_name("film.js").read_text(encoding="utf-8-sig")
    assert evidence() == json.loads(chart.split("const trace=")[1].splitlines()[0])
    print("Both saves, inventory, eight counter deltas and 26 trace records verified.")
