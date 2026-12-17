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
    import itertools
    start, pack, a = save("dec15-step-latchA")
    control, previous, b = save("dec15-step-sillA")
    end, after, c = save("dec15-step-stepA")
    assert start["Dimension"] == end["Dimension"] == "minecraft:the_nether"
    assert control["Dimension"] == "minecraft:overworld"
    assert [r.get("ender_pearl", 0) for r in (pack, previous, after)] == [14, 0, 14]
    assert not after.get("blaze_rod") and round(float(end["Health"]), 2) == 19.69
    assert [y-x for x,y in zip(a,b)][-3:] == [1,1,1]
    assert [y-x for x,y in zip(a,c)][-3:] == [1,1,0]
    with (source / "stepA-ticks.jsonl").open(encoding="utf-8") as stream:
        ticks = [r for r in map(json.loads, stream) if r["event"] == "end-client-tick"]
    assert len(ticks) == 18127 and not any(r["lava"] for r in ticks)
    assert round(min(r["hp"] for r in ticks),2) == 8.62
    windows = [list(g) for k,g in itertools.groupby(ticks,key=lambda r:r["meleeGuard"]) if k]
    assert [len(g) for g in windows] == [104,108]
    assert [sum(r["sneaking"] for r in g) for g in windows] == [0,15]
    return [[round(r["hp"],2),int(r["sneaking"])] for r in windows[1]]


if __name__ == "__main__":
    chart = Path(__file__).with_name("film.js").read_text(encoding="utf-8-sig")
    assert evidence() == json.loads(chart.split("const trace=")[1].splitlines()[0])
    print("Three saves and both guard intervals verified.")
