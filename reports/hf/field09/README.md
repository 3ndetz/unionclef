# Field Notes 09 — Eleven home

Two 14-minute survival runs start from `dec15-step-hillB`. The control falls and loses all nine pearls. The candidate goes out for supplies, returns to the Nether, collects two pearls and reaches the Overworld again. Both saves show full health at the end but the control has respawned. The candidate recovered from damage.

## Evidence

Player data and world stats for cb8367e9-7b5a-367c-a805-35160ec93aba. Server counters in this table are cumulative.

| Snapshot | Pearls | Kills | Pickups | Deaths | HP | Food |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| dec15-step-hillB | 9 | 37 | 19 | 3327 | 20 | 20 |
| dec15-step-hillC | 0 | 37 | 19 | 3328 | 20 | 20 |
| cp1216-2245-t604 | 10 | 38 | 20 | 3327 | 20 | 12 |
| cp1216-2245-t688 | 11 | 39 | 21 | 3327 | 16.07 | 20 |
| dec15-step-foodA | 11 | 39 | 21 | 3327 | 20 | 17 |

The first component of goalLeft in the final queue stats fell from 133 to 11. CustomBaritoneGoalTask increments pdGoalLeft when the active navigation target no longer satisfies the goal and navigation is stopped. MovementQueue increments qNullRoute when the start and end cells coincide. These refusals (mqNull) fell from 7,100 to 39. Total mqRefused counts differ. These figures cover the whole runs. The median client rates were 17 and 22 fps. No speed conclusion. The foodA client reported 28.4 damage while the change in the server counter was 29.4. The film only reports recovery.

## Selection

Root `deploy/runner/artifacts/survival-20261215`. The 480 × 270 clips are silent. No speech takes. Samples across each selected interval and separate full-size frames at 583 and 682.8 s established the pickup labels. The 6 and 42 fps files play at 1× in the 60 fps composition.

| Film (s) | Capture (s) | What to watch |
| --- | --- | --- |
| 0–9 | hillC-play 9–12, 600–603, 641–644 | The search stalls on the terrace. |
| 9–16 | hillC-play 657–664 | Gap, fall and empty hotbar. |
| 16–26 | foodA-play 71–77, 80–84 | Approach and portal to the snow. |
| 26–32 | 514–517, 521–524 | Back into the Nether with nine pearls. The runner poll at 533 s shows 18 berries. |
| 32–40 | 577–585 | Shelter and tenth pearl. |
| 40–49 | 645–650, 655–659 | Pillar and the view over lava. |
| 49–54 | 679–684 | Mob Defense and eleventh pearl in slot four. |
| 54–60 | 715–721 | Final crossing into the Overworld. |
| 60–68 | Full-run logs and saves | Navigation and inventory outcomes. |

## Build

Run `python build.py`, `python build.py render`, `python verify.py`, then `python playback.py`. Local sibling workspaces supply fonts, GSAP and Mediabunny. The 34-bar Web Audio score rearranges episode 08 with a new chord sequence, melody and pickup accents. The layout check prompted more clearance below the pillar at 40–49 s and delayed checkpoint captions until the inventory changes.

Export `out/Field-Notes-09.mp4`, SHA-256 `c3adb4a229cf0f953bad51c284a5eba06e6016db3f19873f6b1d681bb0a73d25`. Peak −2.64 dBFS. Chrome ran 4,080 frames at 1× with sound, zero drops and zero stalls in 68.37 s. Reviewed audio across adjacent windows from 0 to 68 seconds and images sampled throughout. The counter changes at 38 and 52.8 s have corresponding musical accents. The revised diagram clears its label at 40–49 s. The last crossing reaches daylight before the summary. Continuous native motion inspection remains open because the viewer supplies frames and audio.
