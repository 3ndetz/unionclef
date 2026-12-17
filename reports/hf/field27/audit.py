"""Verify the old attempt, its immediate retry and the separate five-run series."""
from pathlib import Path
import re
import json

root = Path(__file__).resolve().parents[3] / "deploy/runner/artifacts/survival-20261215"


def trials(name):
    text = (root / (name + ".log")).read_text(encoding="utf-16")
    chunks = re.split(r"^--- mob_endermen_post_edge \(gate,.*$", text, flags=re.M)[1:]
    result = []
    for chunk in chunks:
        match = re.search(r"=> mob_endermen_post_edge: (FAIL|PASS)\b", chunk)
        data = chunk[:match.start()]
        result.append([match[1], int(re.search(r"roofTargets=(\d+)", data)[1]),
                       float(re.search(r"dmgTaken=([\d.]+)", data)[1]),
                       int(re.search(r"deaths=(\d+)", data)[1]),
                       float(re.search(r"avg_fps=([\d.]+)", data)[1])])
    return result


def evidence():
    old, new = trials("firmMixed"), trials("latchPost")
    assert len(old) == 2 and old[0] == ["FAIL", 1, 15.3, 1, 28.3]
    assert old[1][0] == "PASS"
    assert len(new) == 5 and all(r[:4] == ["PASS", 2, 0, 0] for r in new)
    return old + new


if __name__ == "__main__":
    print(evidence())
    js = Path(__file__).with_name("film.js")
    if js.exists():
        assert json.loads(js.read_text(encoding="utf-8-sig").split("const trials=")[1].splitlines()[0]) == evidence()
