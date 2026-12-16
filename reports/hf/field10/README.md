# Field Notes 10 — One short

Two independent stories. The End ship footage is a controlled fixture and the Nether footage is a survival replay from `cp1216-2245-t688`. The latter starts with eleven pearls and records two loose pickups. The footage predates any follow-up fix.

## Evidence

Local source folder `deploy/runner/artifacts/survival-20261215`. In foodShip.log the runner reports the End dimension, one pair of wings in inventory at the 4.29 s poll, an empty treasure frame and an intact display. No survival End access is implied.

Player data and stats under `deploy/runner/checkpoints` for cb8367e9-7b5a-367c-a805-35160ec93aba. The last three columns are cumulative server statistics.

| Save | Player SHA-256 prefix | Pearls | Pickups | Enderman kills | Deaths |
| --- | --- | ---: | ---: | ---: | ---: |
| cp1216-2245-t688 | 62f05d169e | 11 | 21 | 39 | 3327 |
| death272-1216-2347-t27 | b4bbd95dde | 12 | 22 | 39 | 3327 |
| death272-1216-2347-t87 | 309ad04610 | 13 | 23 | 39 | 3327 |
| cp1216-2347-t412 | d58d5cfe6f | 0 | 23 | 39 | 3328 |

Through t87 damage_taken stayed at 1071924. Stone pickaxe breaks rose from 36 to 37 and crafts from 451 to 452. The later Enderman death appears in gateA-live.log at 20:52:04 UTC. The Overworld snapshot at t412 is a post-respawn measurement. The run continued after that snapshot.

## Selection

| Film (s) | Capture (s) | Selection |
| --- | --- | --- |
| 0–8 | foodShip-play 38–46 | Bypass the display, approach the two chests and take the wings. |
| 8–12 | Fixture evidence | Separate display, treasure and inventory outcomes. |
| 12–15 | gateA-play 12.5–15.5 | Slot four and the task show the twelfth pearl. |
| 15–19 | 63.5–67.5 | Descend beside lava. Slot four changes before the HUD updates. |
| 19–25 | Server data | Inventory, cumulative pickup and kill totals. |
| 25–32 | 218–222, 223–226 | Pillar and first contact. |
| 32–39 | 237–244 | Wait and departure from cover. |
| 39–48 | 246–255 | Defense and rebuilding alternate. |
| 48–54 | 259–265 | Final contact and empty hotbar. |
| 54–60 | Two saves | Distinguish the saved 13 from zero after respawn. |

The silent files are 480 × 270 at 6 and 60 fps respectively. Reviewed consecutive arena frames and samples across the selected survival intervals. No dialogue takes. A 30-bar variation of the previous Web Audio arrangement marks the wings and both pickups. Preview fixes added a landing block to the diagram and changed the event labels for the wing pickup and departure from cover.

## Build

Run `python build.py`, `python build.py render`, `python verify.py`, then `python playback.py`. Local sibling workspaces supply fonts, GSAP and Mediabunny.

The initial mix measured −26.04 dBFS RMS and failed the local audio gate. Soft saturation before normalization brought the revised mix to −22.63 dBFS RMS and −2.59 dBFS peak. Export `out/Field-Notes-10.mp4`, SHA-256 `51150c976bfdc3c09ffa63da7afc2d7cbef6fd8b8825c6a32e8b6a6c1f3509e7`. Chrome at 1× with sound reported 3,600 frames, one display drop and zero stalls over 60.24 s. Six consecutive ten-second windows supplied audio and sampled images. The wing pickup at 7 s, both pearl cues at 13.5 and 16.75 s, landing diagram at 38–39 s and the final two snapshots were checked. Continuous native motion inspection remains open because the viewer supplied frames and audio.
