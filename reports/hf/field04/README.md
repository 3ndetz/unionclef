# Field Notes 04 — The third pearl

A 50-second survival log for Telegram topic 715. The two clips follow a single save lineage. The counter is the hunt task's progress, not an End visit.

## Edit decisions

Both captures are silent 480 × 270 at 6 fps. Selected intervals were examined through consecutive source frames. There are no speech takes. The 60 fps composition preserves the capture cadence. Music reuses the locally generated Orbit cue from Field Notes 03, 42.85–92.85 s, with new percussion timed to the cut.

| Film (s) | Capture (s) | Reason |
| --- | --- | --- |
| 0–5 | wroof 51–56 | Preview the pickup and counter change. |
| 5–15 | wfood 33–53 at 2× | Follow the snowy approach into the portal and the Nether. |
| 15–20 | wfood 47–52 | Replay the transition under the food comparison. No healing, fire resistance or mob clearing commands on this crossing. Earlier crossings had intervention. |
| 20–30 | wroof 47–57 | Keep the enemy, pickup task and 2/14 to 3/14 at normal speed. |
| 30–34 | wroof 72–76 | Establish the lava underneath the waiting spot. |
| 34–44 | wroof 84–94 | Show the next attack, death and respawn. |
| 44–50 | Player data | Distinguish the saved inventory from the respawn. |

## Evidence

Local inputs under `deploy/runner/artifacts/survival-20261215` include wfood.mp4, wroof.mp4, shelterW.log and shelterW-client.log. Player NBT for tester1 shows 20 HP at each snapshot.

| Save | Pearls | Raw pork | Cooked pork |
| --- | ---: | ---: | ---: |
| dec15-pre-shelterW-ready | 2 | 1 | 0 |
| nether-raw | 2 | 3 | 6 |
| death341-1216-1630-t321 | 3 | 3 | 5 |

The server recorded the death at 13:36:16 UTC. The client received the chat message a second later. The snapshot precedes the death.

## Build and review

Use the local sibling workspaces for the fonts, GSAP, Mediabunny and Orbit FLAC. Run `python build.py` for the layout sheet, `python build.py render` for the MP4, then `python verify.py` and `python playback.py`. The output is `out/Field-Notes-04.mp4`.

The preview showed a flush-left first frame at 0 s and a redundant pickup replay at 44 s. The export moves the opening label inward and ends with a pearl diagram.

Export SHA-256 `fddbfe67b091f00069a79920e9ccfbe6468811704caf6ee4f9b14da0a04f1396`. Chrome played 3,000 frames at 1× with audio enabled, zero drops and zero stalls. Decoded peak −3.80 dBFS. Five consecutive ten-second windows delivered audio and sampled frames from 0 to 50 s. The opening inset and final diagram are visible. The 26.33 s counter and 39 s death labels coincide with the corresponding events at sample resolution. The music resolves on the final card. Continuous native motion inspection remains open because the viewer exposes stills and audio only.
