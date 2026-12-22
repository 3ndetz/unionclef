# Cave Johnson progress report, 22 December 2026

What was done since the 0.95.66 film and what Unionclef can do. English, 1080p30, burned-in subtitles. The game is not
beaten and the film says so.

Build: `python tts_wrap.py gen`, `python tts_wrap.py words l01=5 ...`, `python build_cj.py`, `python add_subs.py --render`.

## Clips and numbers

| Film | Source | What it may claim |
| --- | --- | --- |
| Rings | `artifacts/20261123-081533/elytra_rings` | Bench. All 6 rings, 3 rockets, `phase=done`. 2/2 runs (`docs/ai/progress.md`, PR #35 review) |
| Ship | `artifacts/survival-20261215/foodShip-play.mp4` | Bench, staged ship. Chat on screen: task finished in 3.3 s. Field Notes 10 |
| Pearl ten, portal | `survival-20261215/foodA-play.mp4`, 577-583 and 712-719 s | Survival, resumed save. Field Notes 09 |
| 14 pearls, fortress | `survival-20261215/gravelA-play.mp4`, from 741 s | Survival, 17 Dec. One blaze killed, no rod. The run then died in lava. Field Notes 40 |
| Wither skeleton | worktree `20261222-114709` (before), `20261222-120314` (after), attempt 1 of each | Before 32.6 / 19.8 / 7.9 HP of damage, 0/3. After 0 / 0 / 0, 3/3 |
| Crossfire | `20261222-123136` attempt 1 (before), `20261222-131733` attempt 3 (after) | Before 0/3: two deaths, one run ended on 1 HP. After 3/3, best health 18.3 / 19.0 / 18.9. Natural regeneration was off in the before set and on in the after set; the card says so |
| Four entries | `survexp-20261222/play1..4.mp4` | Resumed `dec15-step-brickC`, 22 Dec, four builds of that day. Four `find_fortress`, four deaths. Causes from the death messages |

Zero of 7 blaze rods: the goal is on the HUD ("Collect blaze rods - 0/7"). The `mob_fortress_crowd` course and the runs
with iron armour given by command are not in the film.
