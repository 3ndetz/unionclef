# Field Notes 27 — Who took over?

One intermittent failure in mob_endermen_post_edge, its immediate retry and a separate instrumented series on the same staged layout. No combat fix, survival result, or causal attribution. The two consecutive HUD frames identify who was driving before the exit. Neither frame establishes why the player died.

| Film time (s) | Record | Reason |
| --- | --- | --- |
| 0–4 | firmMixed-play 131.833 and 132.000 | Magnify the shelter task and the Mob Defense header from adjacent 6 fps frames. |
| 4–18 | firmMixed-play 130.5–144.5 | Keep the takeover, departure from the roof, flight, low health and respawn in order. |
| 18–23 | firmMixed.log | Show the initial failure and its immediate passing retry together. |
| 23–44 | latchPost-play 53–74 | Continuous excerpt including the roof, waiting, two fights and aftermath. One excerpt illustrates the separate series. |
| 44–52 | latchPost.log | One row per trial. Each recorded attacks on two targets from shelter with zero damage and zero deaths. No observed switch to chase in that series. |

The initial failure had one covered target, 15.3 damage and one death. The immediate retry had two covered targets, no damage and no deaths. Their client rates were 28.3 and 29.5 FPS. Separate trials ran at 28.5, 29.7, 29.8, 29.4 and 29.1 FPS. No speed comparison. Target counts describe attacks from shelter, not drops or kill credit.

## Reproduction and review

Run `python audit.py` to check the seven rows against the UTF-16 logs in deploy/runner/artifacts/survival-20261215. Then run `python build.py preview`, `python build.py render`, `python verify.py` and `python playback.py`. The two silent recordings are 480×270 at 6 and 48 fps. Previewed visual samples throughout both intervals and inspected the adjacent HUD frames at source size. The gameplay panels use a brightness lift for the night scenes. The robot diagram illustrates the change of cover. Music and effects are synthesized in export.js.

Field-Notes-27.mp4 SHA256 5043c7c37f74811ecd3e6ccb5393480d28a780d80cb1ff91ad76b8ebda7fc6e1. Tightened the HUD crops at 0–4 s and moved the diagram markers clear of the robot before final export. Checked the resulting opening, sampled visuals at 1 fps throughout and listened across 0–52.011 s. The takeover at 5.5 s, defeat cue near 16 s, retry at 18 s and five-run recap at 44 s match the edit. Chrome played all 3120 frames unmuted at 1× with zero drops or stalls. Packet timestamps are uniformly spaced. Continuous personal visual inspection remains open.
