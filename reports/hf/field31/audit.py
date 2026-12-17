"""Verify the inventory and crafting records shown in Field Notes 31."""
from pathlib import Path
import json
import re

root = Path(__file__).resolve().parents[3] / "deploy/runner/artifacts/survival-20261215"


def read(name):
    path = root / (name + ".log")
    with path.open("rb") as stream:
        encoding = "utf-16" if stream.read(2) in (b"\xff\xfe", b"\xfe\xff") else "utf-8-sig"
    return path.read_text(encoding=encoding)


def evidence():
    results = []
    for name in ("latchCraft", "sillCraft", "stepCraft"):
        text = read(name)
        for part in text.split("--- craft_keep_sticks (gate,")[1:]:
            run, tail = part.split("=> craft_keep_sticks: ", 1)
            assert "[PASS] made the stone pick from a full pack at a table" in run
            sticks = int(re.search(r"sticks=(\d+) expected/actual=", run)[1])
            if sticks == 0:
                assert "'minecraft:sand': (0, 1)" in run
                sand = 1
            else:
                assert "sticks=2 expected/actual={}" in run
                sand = 0
            results.append([sticks, sand, tail.split()[0]])
    assert results == [[0, 1, "FAIL"]] * 2 + [[2, 0, "PASS"]] * 2
    assert "'ucBirchTable': 1, 'ucBirchSticks': 4, 'ucBirchPick': 1, 'ucBirchStone': 1" in text
    assert "[PASS] two new picks cost six cobble and four sticks, only sand discarded  picks=3" in text
    assert "10/10 ok, gate failures: 0, invalid runs: 0" in text
    gates = re.findall(r"^  => (\w+): PASS$", text, flags=re.M)
    assert len(set(gates)) == 10
    return results


if __name__ == "__main__":
    chart = Path(__file__).with_name("film.js").read_text(encoding="utf-8-sig")
    assert evidence() == json.loads(chart.split("const stock=")[1].splitlines()[0])
    print("Four stock trials, birch opener, two new picks and ten distinct gates verified.")
