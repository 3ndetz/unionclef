# Field Notes 37 — Catch the stand

Staged nav_follow_lava with a moving armour stand, a raised lane, a lava trench occupying X 27–31 and Z −1 through 1 and two dry bypasses. No survival result or general latency claim.

| Trial | Late mean 3D distance in blocks | First directional key sample | Overall |
| --- | ---: | ---: | --- |
| stowTerrain 1 | 29.78 | 2 ms | FAIL |
| stowTerrain 2 | 30.08 | 2 ms | FAIL |
| reserveTerrain 1 | 2.79 | 44 ms | FAIL |
| reserveTerrain 2 | 2.81 | 2 ms | PASS |

Run python audit.py from here with the local source logs and their linked follow-ticks traces. Measurements follow scenarios_nav.py. Late mean uses moving target X from 50 through 60. The key delay is measured from follow-loaded-start and must be below 10 ms. It is local to the client. No fresh block or physics search in either retest in the measured window X 9–60. All four stayed dry at 20 HP and released movement after the catch.

## Edit and review

The opening and 16.5–21.5 second overhead view use retest two client positions. The height step is projected onto the plane. At the first X of at least 27, both controls see a stopped stand at 62.5. Retest two sees it moving at 29.927. The reserveTerrain camera clips the bottom and right edges, so the trace supplies the bypass evidence.

Inspected silent stowTerrain-play.mp4 across 438–441 and 448–452 for the approach and late crossing. Reviewed reserveTerrain-play.mp4 at 28.5–31.5, 68.5–74 and 75.5–79 at 6 fps. Used the second retest for the detour and catch. Enlarged the plotted extent and separated the lava label from the stand after preview, then rechecked both and the highlighted failed input sample. Music generated in export.js. Use python build.py preview, python build.py render, python verify.py and python playback.py with the shared series tools.

Reviewed out/Field-Notes-37.mp4 in consecutive windows from 0 to 32 seconds with complete audio and visual samples once per second. Checked the trace at 17–21, catch at 22–24 and four verdicts from 25 onward. No audible clipping or truncated ending detected. Unmuted Chromium playback at 1x reported 1,920 frames without drops or stalls. Continuous personal motion inspection remains unavailable. SHA256 9ee5b6d107cd3ea605c4d1a142434feb0bb248f22131934550b163e2151dc40a.
