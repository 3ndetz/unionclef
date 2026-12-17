"""Read the ten independent shelter trials and check the report totals."""
import json
import re
from pathlib import Path

root = Path(__file__).resolve().parents[3] / "deploy/runner/artifacts/survival-20261215"


def check(name):
    p = root / (name + ".log")
    text = p.read_text(encoding="utf-16" if p.read_bytes()[:2] in (b'\xff\xfe', b'\xfe\xff') else 'utf-8')
    results = []
    for chunk in re.split(r"^--- mob_endermen_return \(gate,.*$", text, flags=re.M)[1:]:
        verdict = re.search(r"=> mob_endermen_return: (PASS|FAIL)\b", chunk)
        data = chunk[:verdict.start()]
        assert "[PASS] correction reached the client under the roof" in data
        results.append([verdict[1], int(re.search(r"remaining=\d+ kills=(\d+)", data)[1]),
                        float(re.search(r"no damage taken  dmgTaken=([\d.]+)", data)[1]),
                        'handoffs=None' in data, float(re.search(r'avg_fps=([\d.]+)', data)[1])])
    return results


def evidence():
    old, new = check("latchReturn"), check("sillReturn")
    assert len(old) == len(new) == 5
    assert [r[0] for r in old] == ["FAIL", "PASS", "FAIL", "PASS", "PASS"]
    assert old[0][1:4] == [1, 4.8, False] and old[2][1:4] == [1, 3.8, False]
    assert all(r[:4] == ["PASS", 2, 0, True] for r in new)
    return old + new



def timings():
    artifacts = root.parents[4] / "unionclef-survival-main/deploy/runner/artifacts"
    out = []
    for run, name in [("063225", "latchReturn"), ("070440", "sillReturn")]:
        p = root / (name + ".log")
        text = p.read_text(encoding="utf-16" if p.read_bytes()[:2] in (b'\xff\xfe',b'\xfe\xff') else 'utf8')
        for j, chunk in enumerate(text.split("--- mob_endermen_return (gate,")[1:]):
            seq = int(re.search(r"edge=\((\d+)", chunk)[1])
            dest = re.search(r"returned=\((\d+)", chunk)
            folder = artifacts / ("20261217-" + run) / ("mob_endermen_return" + ("" if not j else "-attempt-" + str(j+1)))
            rows = list(map(json.loads, next(folder.glob("roof-return*.jsonl")).read_text().splitlines()))
            ticks = [r for r in rows if r["event"] == "end-client-tick"]
            edge = next(r for r in ticks if r["pos"][0] < 0 and r["seq"] >= seq-10)
            count = sum("KillEntitiesTask" in r["tasks"] for r in ticks)
            if dest:
                end = next(r for r in rows if r["seq"] == int(dest[1]))
                out.append([count, end["age"]-edge["age"], end["epochMs"]-edge["epochMs"]])
            else:
                out.append([count, None, None])
    assert [r[0] for r in out] == [52,0,52,0,0,0,0,0,0,0]
    assert [r[1] for r in out[5:]] == [60,55,56,54,55]
    return out

if __name__ == "__main__":
    chart = Path(__file__).with_name("film.js").read_text(encoding="utf-8-sig")
    assert evidence() == json.loads(chart.split("const trials=")[1].splitlines()[0])
    assert timings() == json.loads(chart.split("const times=")[1].splitlines()[0])
    print("Both sets of five trials verified.")
