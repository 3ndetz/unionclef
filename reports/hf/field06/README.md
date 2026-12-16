# Field Notes 06 — Off the bridge

Both runs start at `dec15-step-threeNearC` in the Nether with 128 cobblestone, five pearls, 20 HP and food level 15. The bridge was visible in episode 05. This episode uses only new captures.

## Evidence

Under `deploy/runner/artifacts/survival-20261215`, count client lines containing `movement returns status UNREACHABLE`, including muted repeats. Restrict to step 0 of MovementTraverse starting at X 144, Y 38, Z 101 or 105 for the bridge subset. These are counts of logged failures over different observation lengths. The control was invalid for performance at a median of 8 fps. The candidate median was 9 fps. This pair provides no speed or acceptance result.

| Observation | packControl | packRaw |
| --- | ---: | ---: |
| First-step rejections at the bridge | 289 | 0 |
| All rejected steps | 311 | 1 |
| Scaffold counters | 0/0 | 5/0 |
| Final cobblestone | 128 | 95 |
| Final food level | 11 | 20 |
| Final pearls | 5 | 5 |
| Final dimension | Nether | Overworld |

The remaining failure was MovementDiagonal at 96, 48, 103. Player NBT in `dec15-step-packRaw` also contains one cooked porkchop. The candidate took 4.9 damage, recovered to 20 HP and recorded zero deaths. The 118 s poll shows 15.08 HP and five pearls. The portal encounter and the health drop are visible in sequence.

## Selection

| Film (s) | Capture (s) | Reason |
| --- | --- | --- |
| 0–9 | packControl-play 35–38, 51–54, 101–104 | Empty hand, repeated failed path and same lava edge, with the capture time visible. |
| 9–12 | packRaw-play 0–3 | Reset to the same starting problem. |
| 12–19 | 6.5–13.5 | Cobblestone appears in hand and the bridge advances. |
| 19–22 | 45–48 | Red bank in reach. |
| 22–26 | 90–94 | Piglin and damage at the portal. |
| 26–36 | 94–104 | Preserve the continuous transition into daylight. |
| 36–40 | 165–169 | Smoker interface. |
| 40–44 | 178–182 | Eating on the snowy ridge. |
| 44–50 | Logs and saved inventory | Separate bridge failures from total failures. |

The silent sources are 480 × 270. The control is 6 fps and the candidate 24 fps. Each interval was inspected at six images per second with continuation pages. Native continuous motion review remains open. The edit uses the source time base at 1× and 60 fps graphics. No dialogue takes. The previously auditioned local Orbit cue at 42.85–92.85 s returns with new percussion.

## Reproduction

Use the local sibling workspaces for GSAP, fonts, Mediabunny and Orbit. Run `python build.py` for layouts, `python build.py render` for the export, followed by `python verify.py` and `python playback.py`. The preview led to clearer wording at 0 s for the empty hand and at 19 s for the subset of first-step failures.

Export `out/Field-Notes-06.mp4`, SHA-256 `819224748201044a94cea49519b418a31af65bac6d2f1e4f95f5ff36357a1124`. 3,000 frames, peak −3.66 dBFS. Five consecutive ten-second audio windows covered the final track with 60 sampled images. Corrected labels were visible at 0 and 19 s. The health gauge falls during the encounter around 25 s. The final music accent lands on the results. At 100% CPU Chrome reported 11 display drops, zero stalls and 61.2 s elapsed at the 1× setting for 50.005 s of media. Continuous native motion and real-time smoothness remain unverified.
