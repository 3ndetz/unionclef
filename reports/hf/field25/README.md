# Field Notes 25 — Table for one

Survival in the Nether. Original run firmA and a resume of its five-minute checkpoint dec15-tunnel-pick on 84e1aa611479. Same save lineage, different routes. The two crafting events show the bot leaving the table and moving again. Neither route equivalence nor a general crafting fix has been established.

## Edit decisions

| Film time (s) | Source time (s) | Reason |
| --- | --- | --- |
| 0–3 | firmA-play 421–424 | Show the original mining context. |
| 3–7 | firmA-play 444.5–446.5 and 478–480 | Two separated observations of the open table, with the jump visible on the source clock. |
| 7–11 | firmA.log | Position repeated across 19 polls, 463.6–916.3 s. This does not measure continuous menu time. |
| 11–20 | latchA-play 145–152 | First craft, output enlarged at 147.50 s for two seconds, then return to mining. |
| 20–28 | latchA-play 259–267 | Keep the second craft and walk together. |
| 28–34 | latchA-ticks.jsonl | Plot actual end-of-tick displacement against elapsed client milliseconds. |
| 34–38 | latchA-play 856–858 and 897–899 | Later digging without a pick. The source clock marks both excerpts. |
| 38–44 | Saved player and server stats | Two picks made, three broken. No new stage. |

## Checks

From this directory run `python audit.py` with nbtlib installed. It compares all three player saves, the cumulative server counters and the two traces embedded in film.js. Raw inputs live under deploy/runner/artifacts/survival-20261215. Closing samples 3050 and 5467 are the first closed end-of-tick observations. The first displacements greater than one block came at sequences 3062 and 5478, after 579 and 555 ms. Both reached 1.2784 blocks. The clock starts on the client and is independent of video timestamps.

| Save | Stone picks crafted | Broken | Damage counter | Death counter | HP | Pearls | Rods |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| dec15-tunnel-pick | 457 | 42 | 1071934 | 3327 | 20 | 14 | 0 |
| cp1217-0838-t300 | 459 | 44 | 1071934 | 3327 | 20 | 14 | 0 |
| dec15-step-latchA | 459 | 45 | 1071934 | 3327 | 20 | 14 | 0 |

latchA-loose-sticks.log records a stack of two sticks under the second table. Median game rates were 25 and 26 FPS. The original runner logged PASS with crafting as a rung. The resumed trial logged FAIL with no new stage. No speed comparison.

## Production

Run `python build.py preview`, `python build.py render`, `python verify.py`, then `python playback.py`. The two silent recordings are 480×270 at 12 and 30 fps. The compositor uses separate sampling intervals and draws the graphics at 60 fps. Music and effects are synthesized in export.js. Reviewed samples across all selected source intervals using Video Understanding, with additional checks of the crafting output. No recorded speech or game audio.

Field-Notes-25.mp4 SHA256 136807163df807c38b98d02f1cccb7df2b99c9f391a2cae501632bfa9f300799. Trimmed the bottom of the enlarged output crop before rendering. Reviewed sampled visuals at 1 fps over the full edit and listened to 0–44.011 s. The clock enters at 3 s, the pick cue at 13.5 s, and the graph cues around 30 and 32 s. No clipping heard. Unmuted 1× Chrome playback showed 2640 frames with no drops or stalls. Continuous personal visual inspection remains open.
