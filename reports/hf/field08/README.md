# Field Notes 08 — Nine in the Nether

## What the saves show

The survival comparison starts at `dec15-step-campRaw`. Under `deploy/runner/checkpoints`, read player data and the matching world stats JSON for cb8367e9-7b5a-367c-a805-35160ec93aba. Counts below are cumulative server values except the inventory column.

| Snapshot | Pearls in inventory | Enderman kills | Pearls picked up | Deaths | HP | Food |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| dec15-step-campRaw | 6 | 31 | 16 | 3327 | 20 | 20 |
| dec15-step-hillA | 0 | 31 | 16 | 3328 | 20 | 20 |
| cp1216-2158-t300 | 8 | 34 | 18 | 3327 | 20 | 18 |
| dec15-step-hillB | 9 | 37 | 19 | 3327 | 20 | 20 |

The control respawned in the Overworld. The client chat records an Enderman death. The control log reports 20 damage and its saved damage counter increased by 220 tenths. The film omits that disputed total. Hill B stayed in the Nether. Its damage counter was unchanged at eight pearls and rose by 44 tenths by the end, matching 4.4 in hillB.log. Five targets registered under cover. The server credited six kills overall. The generic ladder check still failed with no new item class. Different durations (6 and 9 minutes) and median client rates (10 and 18 fps) preclude a speed comparison.

## Edit decisions

Local captures under `deploy/runner/artifacts/survival-20261215` are silent at 480 × 270. Source frames were examined in adjacent windows for each selection. Night arena footage is brightened for readability. All footage plays at 1×. The diagrams illustrate the tactics.

| Film (s) | Capture (s) | Selection |
| --- | --- | --- |
| 0–2 | pocketFlat-repeat 90.6–92.6 | Return hit knocks the bot off a three-block column. |
| 2–11 | campFlat-pillar 79–82, 90–92, 103–107 | Fourth block, first approach and second fight. One passing arena attempt with two server kills, zero damage and zero pearls. |
| 11–21 | hillA-play 131–135, 155.5–158.5, 162–165 | Climb, exposed contact and empty hotbar. |
| 21–35 | hillB-play 8–10, 60–63, 108–112, 126–128, 137–140 | Same start, climb, shelter, approach and hit. |
| 35–42 | 216.5–219.5, 221–223, 228.5–230.5 | Seventh pearl and the visitor carrying a block. |
| 42–48 | 255–259, 455–457 | Eighth pearl, intermediate save annotation and later inventory still at eight. |
| 48–58 | 462–469, 470.3–473.3 | Outside encounter and nine pearls visible. |
| 58–64 | Saved data | Compare the three points in the candidate run. |

## Build

Run `python build.py`, `python build.py render`, `python verify.py`, then `python playback.py`. Local sibling workspaces supply fonts, GSAP and Mediabunny. The original 32-bar score in export.js uses Web Audio synthesis, seeded percussion and three pickup accents. No external soundtrack or speech takes. Preview changes reduced the inventory ring radius, contained the falling robot and delayed the control counter reset.

Export `out/Field-Notes-08.mp4`, SHA-256 `e54624fbf0bc58ceace809a1f9d7284ee5322a707fcfc885778eceee4b6175b3`. Peak −2.57 dBFS. Chrome at 1× with sound played 3,840 frames in 64.28 s with one display drop and zero stalls. The audio review covered 0–30 s in three ten-second windows and 30–64 s in adjacent shorter windows after a timeout. The accents at 36.75, 44.82 and 55 s accompany the counter changes. Frame samples confirmed the revised robot position at 1.67 s, the counter at 20 s and the slot enlargement at 37, 45 and 56 s. The viewer supplied sampled frames and audio. Continuous native movement review remains open.
