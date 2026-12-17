# Field Notes 29 — A small shove

Staged mob_endermen_return. After the first attack the server shifted the player from X 0.50 to -0.08, a displacement of 0.58 blocks still within the 3×3 roof. The top view illustrates the correction and is independent of the client clock. This is separate from the intermittent post-edge observation in Field Notes 27.

| Film time (s) | Selection | Reason |
| --- | --- | --- |
| 0–5 | Animated roof plan | Locate the offset inside the shelter. |
| 5–13 | latchReturn-play 53–61 | First failed control. The HUD hands control to Mob Defense. |
| 13–19 | latchReturn-play 339.833–345.833 | Third control. The same handoff follows the strike. |
| 19–24 | Controls | All five outcomes, including the three successes. |
| 24–44.5 | sillReturn-play 64.5–85 | Keep the first strike, return, renewed attack and second fight together. |
| 44.5–54 | Protected return | Show the remaining delay alongside the five successes. |

The two failed controls each logged 52 end-of-tick observations of KillEntitiesTask. Control 1 took 4.8 damage, control 3 took 3.8, with one kill each. Five protected trials logged no chase or retreat, zero damage and two credited kills per attempt. New client rates were 25.2–29.1 FPS. No survival result or speed comparison.

Run `python audit.py` against latchReturn.log and sillReturn.log in deploy/runner/artifacts/survival-20261215 and the sibling unionclef-survival-main traces under 20261217-063225 and 20261217-070440. Timing starts at the first displaced client tick near the logged edge and ends on the logged return row. New trial age deltas were 60, 55, 56, 54 and 55 ticks. Corresponding elapsed milliseconds were 2951, 2722, 2812, 2729 and 2748.

Run `python build.py preview`, `python build.py render`, `python verify.py`, then `python playback.py`. Source recordings were silent at 480×270 and 6 fps. Reviewed visual samples across all source intervals, then enlarged the control handoffs to check timing. The gameplay panels use a brightness lift. The score and effects are synthesized in export.js.

Field-Notes-29.mp4 SHA256 91365cab7d19efe19b6c9ad6b7271a26d5c480494358bb9c19e684eb87389188. Checked the offset diagram, adjusted the control handoff captions before rendering, reviewed visual samples at 1 fps over the full edit and listened to 0–54.016 s. Control table at 19 s, protected trial at 24 s, return table at 44.5 s. All 3240 encoded timestamps are uniformly spaced. Unmuted Chrome playback at 1× reported no dropped frames or stalls. Continuous personal visual inspection remains open.
