# Field Notes 30 — Fourteen in, fourteen out

Follow-up to episode 28. A raw resume of dec15-step-latchA in the Nether, from a lineage with earlier assistance. Same checkpoint, different routes and different encounters. Only stepA footage is used. No staged test, speed comparison, repeatability or causal ledge claim.

| Film time (s) | Selection | Reason |
| --- | --- | --- |
| 0–5 | Starting inventory | Establish 14 pearls and full HP. |
| 5–24 | stepA-play.mp4 843–862 s | One continuous passage from forest to first sword contact, the axe, the rim, particles, return to fortress search and digging. The robot at left illustrates the terrain. |
| 24–32 | Second melee guard interval | Show measured health and sneak state at each client tick on their own timeline. |
| 32–39 | Server stats and saved inventories | Compare outcomes with sillA without replaying episode 28. |
| 39–44 | dec15-step-stepA | 14 pearls, 19.69 HP, zero deaths and zero blaze rods. The ladder still failed. |

## Validation

Run `python audit.py` with nbtlib installed. It checks all three player files and server statistics. Both runs added one Enderman kill and one broken stone sword. Only sillA added a death and ended with no pearls. The stepA client reported zero lava ticks across 18,127 end-of-tick records. Guard intervals contained 104 and 108 ticks. In the second, 15 sneaking ticks occurred in groups of ten and five. Lowest health was 8.62 HP. The final logged search reported 405 known chunks. stepA.log reported 35 distinct locations across 35 polls. Median client rates were 14 FPS on sillA and 22 FPS on stepA.

## Production

Run `python build.py preview`, `python build.py render`, `python verify.py`, then `python playback.py`. Silent 480×270 source under deploy/runner/artifacts/survival-20261215. The recording uses 107/6 fps. The compositor maps its native cadence onto 60 fps. Inspected samples across 843–862 s at 4 fps and enlarged 846.25–847.25 and 856.5–858 s to confirm the sword and the return to search. Score and effects synthesized in export.js.

Field-Notes-30.mp4 SHA256 a9d44c44e5f740c72afa26b3f8ac3ab47a3fbcc0ab7fc9d2a61f208de62f8f43. Adjusted the weapon and digging captions after preview. Listened across 0–44.011 s and inspected visual samples at 1 fps throughout. The cue near 19.5 s marks the return to search. Two sets of ticks accompany the graph at 24–32 s. Both outcomes appear at 32 s. All 2640 timestamps are uniformly spaced. Unmuted Chrome playback at 1× reported no dropped frames or stalls. Continuous personal visual inspection remains open.
