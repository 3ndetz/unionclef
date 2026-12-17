# Field Notes 26 — Wrong dimension

Staged end_walk followed by nav_bridge_goal. Same order on both builds. A previous End destination returned after switching dimensions. This is separate from the final placement check in episode 24. No clips from that episode were used.

| Film time (s) | Source | Editorial decision |
| --- | --- | --- |
| 0–3 | Animated overview | Contrast the requested bridge with the unexpected tower. |
| 3–5 | firmGoal-play 34.50–36.50 | Show the climb in control 01. |
| 5–11 | firmGoal-play 40.50–46.50 | Keep the 31-block pillar message, fall, lava and reload together. |
| 11–16 | firmGoal.log and client traces | Separate the requested target (16.5, -52, 0.5) from the stale (32.5, 65, 0.5). |
| 16–23 | latchEndWalk-play 42–49 | Establish the preceding walk on the new build. The End was prepared by the test. |
| 23–36 | latchGoal-play 27.50–40.50 | Keep all 14 blocks, finish and subsequent rest in one continuous shot. |
| 36–44 | Height by record sequence | Both controls through first lava contact and all 278 records from the new attempt. The horizontal axis is sequence number, independent of clip time. |

## Validation

Run `python audit.py` against the sibling unionclef-survival-main traces under 20261217-030258 and 20261217-055936. Control 01 saw the stale goal at record 37 and lava at 417. Control 02 saw them at 34 and 168. Both reached zero HP and died. New trial saw only the requested destination, held Y at -52 and never dropped below 20 HP. latchGoal.log confirms floor present, 43 resting ticks, no deaths, no lava and final X 16.298. One new passing trial. No repeatability, speed or survival claim. Game FPS 26.1, 29.0 and 26.5 respectively.

The three silent 480×270 recordings in deploy/runner/artifacts/survival-20261215 run at 6 fps. Reviewed visual samples across each selected source interval. The diagram and score are original animation and synthesized audio. Run `python build.py preview`, `python build.py render`, `python verify.py`, then `python playback.py`. The output is 1280×720 at 60 fps.

Field-Notes-26.mp4 SHA256 021fa51293c4fb70c976175d3380f59c3ad9d24fdd871216ff55c41d71ef5d27. Moved the tower up for caption clearance before export. Reviewed visuals at 1 fps across the full duration and listened to 0–44.011 s. The fall cue at 6.14 s, bridge accent at 34.1 s and final graph from 36 s match the edit. Unmuted 1× playback dropped two frames without stalling. ffprobe independently confirmed all 2640 packet timestamps with uniform intervals. Continuous personal visual inspection remains open.
