# Field Notes 07 — The sixth pearl

This report separates the controlled lava course from the survival save. Local source root is `deploy/runner/artifacts/survival-20261215`.

## Selection

| Film (s) | Capture (s) | What to watch |
| --- | --- | --- |
| 0–5 | packedBase-edge 6–9, 24–26 | The hand stays empty. Both 120 s control attempts timed out with the first two cells paved. |
| 5–17 | packedFlat-edge 42–46, 47–50, 51–56 | The first two blocks run out. The hotbar refills and the remaining four go down. |
| 17–23 | packRaw-play 98–104 | In the previous survival run the portal took the bot home for food. |
| 23–26 | campRaw-play 105–108 | Same start, now placing a furnace in the Nether. |
| 26–32 | 113–119 | The furnace burns and cooked pork appears. |
| 32–36 | 136–140 | The hunt resumes at 5/14. |
| 36–40 | 151–155 | Warped forest. |
| 40–46 | 209–215 | At 211 s the pickup task and five pearls are visible. At 212 s the task reads 6/14. The enlarged fourth slot and counter change together. |
| 46–50 | Saved player and stats | Six pearls, two cooked porkchops left. |

## Checks

The server confirmed all six contiguous bridge blocks, 58 cobblestone in the hotbar, minimum 20 HP, no lava entries and zero freezes. The two reserve JSON files record three trials each. All protected trials retained both blocks and all unprotected trials spent both.

From the repository root run `python deploy/runner/artifacts/survival-20261215/progress_check.py dec15-step-threeNearC dec15-step-campRaw`. The two saves are in the Nether. The pearl count rose from five to six and food from 15 to 20. Both show 20 HP, the same death total and the same Enderman kill count. Server deltas show one furnace crafted, three porkchops cooked, one eaten and one pearl picked up. The player file SHA-256 starts with `97b509e810`. The candidate recorded zero damage. Survival windows differ in length and client FPS. No speed claim. The hunt still doubles back.

## Media

The silent test clips run at 6 fps, the previous survival capture at 24 and the new capture at 60. Each selected interval was inspected using sampled frames and continuation pages, with separate full-size checks at 211 and 212 s. The portal interval was reviewed during episode 06. No speech takes. A seven-second synthesized introduction leads into the locally generated Factory cue, auditioned in adjacent windows through 43.04 s. The mix uses the original FLAC with custom percussion.

Use the local sibling workspaces for GSAP, fonts, Mediabunny and music. Run `python build.py`, `python build.py render`, `python verify.py`, then `python playback.py`. The preview caught a floating figure before the first block and a premature completion heading at 12 s. Both were changed before export.

Export `out/Field-Notes-07.mp4`, SHA-256 `a797e3401b01a77ea9bddfb272c08c3ba73448904b575412c7ca4b4ce782110f`. Chrome at 1× with sound reported 3,000 frames, no drops or stalls, 50.29 seconds elapsed. Peak −2.57 dBFS. Five consecutive ten-second audio windows covered the final mix. Sampled images confirmed the corrected start at 5 s, refill at 12 s, pickup at 42 s and counter at 43 s. The last musical accent resolves on the inventory summary. The viewer supplies frames and audio only. Continuous native motion inspection remains open.
