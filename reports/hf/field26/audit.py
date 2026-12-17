"""Reproduce the three height curves from the staged bridge telemetry."""
from pathlib import Path
import json

root = Path(__file__).resolve().parents[4] / "unionclef-survival-main/deploy/runner/artifacts"


def curves():
    result = []
    for run in ('030258', '055936'):
        folder = root / ('20261217-' + run) / 'nav_bridge_goal'
        for path in sorted(folder.glob('bridge-goal-ticks*.jsonl')):
            rows = list(map(json.loads, path.read_text().splitlines()))
            i = len(result)
            assert len(rows) == [496, 209, 278][i]
            assert min(r['hp'] for r in rows) == [0, 0, 20][i]
            lava = next((r['seq'] for r in rows if r['lava']), None)
            assert lava == [417, 168, None][i]
            stale = next((r['seq'] for r in rows if r['navigatorGoal'] == '(32.5, 65.0, 0.5)'), None)
            assert stale == [37, 34, None][i]
            if i == 2:
                assert max(r['pos'][1] for r in rows) == -52
                assert {r['navigatorGoal'] for r in rows} == {'null', '(16.5, -52.0, 0.5)'}
            result.append([round(r['pos'][1], 3) for r in rows if not lava or r['seq'] <= lava])
    assert len(result) == 3
    return result


if __name__ == '__main__':
    js = Path(__file__).with_name('film.js').read_text(encoding='utf-8-sig')
    assert json.loads(js.split('const heights=')[1].splitlines()[0]) == curves()
    print('All three bridge traces matched.')
