"""Verify the specific checkpoint counters and tick windows used for episode 25."""
import json
import math
from pathlib import Path

import nbtlib

runner = Path(__file__).resolve().parents[3] / "deploy/runner"
source = runner / "artifacts/survival-20261215"
player = "cb8367e9-7b5a-367c-a805-35160ec93aba"


def read_save(name):
    world = runner / "checkpoints" / name / "world"
    stats = json.loads((world / "stats" / (player + ".json")).read_text())["stats"]
    nbt = nbtlib.load(world / "playerdata" / (player + ".dat"))

    def count(item):
        return sum(int(s.get("count", 1)) for s in nbt["Inventory"]
                   if s["id"] == "minecraft:" + item)

    return (stats["minecraft:crafted"]["minecraft:stone_pickaxe"],
            stats["minecraft:broken"]["minecraft:stone_pickaxe"],
            stats["minecraft:custom"]["minecraft:damage_taken"],
            stats["minecraft:custom"]["minecraft:deaths"],
            float(nbt["Health"]), count("ender_pearl"), count("blaze_rod"))


def trace():
    with (source / "latchA-ticks.jsonl").open(encoding="utf-8") as stream:
        rows = {r["seq"]: r for r in map(json.loads, stream)
                if 3047 <= r["seq"] <= 3062 or 5464 <= r["seq"] <= 5478}
    result = []
    for first, last, expected in [(3050, 3062, 579), (5467, 5478, 555)]:
        start = rows[first]
        assert not start["tableOpen"]
        assert any(rows[j]["tableOpen"] for j in range(first - 3, first))
        points = [[r["epochMs"] - start["epochMs"],
                   round(math.dist(start["pos"], r["pos"]), 4)]
                  for r in (rows[j] for j in range(first, last + 1))
                  if r["event"] == "end-client-tick"]
        assert all(distance <= 1 for _, distance in points[:-1])
        assert points[-1][0] == expected and points[-1][1] > 1
        result.append(points)
    return result


if __name__ == "__main__":
    saves = [read_save(n) for n in ("dec15-tunnel-pick", "cp1217-0838-t300",
                                    "dec15-step-latchA")]
    print(saves)
    first, middle, last = saves
    assert last[0] == middle[0] == first[0] + 2
    assert last[1] == first[1] + 3
    assert last[2:4] == first[2:4]
    assert last[4:] == (20, 14, 0)
    film = Path(__file__).with_name("film.js").read_text(encoding="utf-8-sig")
    assert json.loads(film.split("const data=")[1].splitlines()[0]) == trace()
    print("Checkpoint and trace checks passed.")
