# Field Notes 35 — The floor resigned

One raw survival resume from dec15-step-stepA, with earlier assistance in the lineage. The Nether search restored 405 known chunks and reported 456. No fortress or new stage. One death by lava. Player NBT shows 14 pearls before and zero in dec15-step-reserveA, zero rods in both.

## Evidence

Run python audit.py with nbtlib installed. It decodes the target chunk in both DIM-1/region/r.0.0.mca files, reads player inventory, and checks reserveA.log, reserveA-client.log and reserveA-ticks.jsonl in deploy/runner/artifacts/survival-20261215.

- X 392, Z 132 had gravel at Y 37 and 36, air at 35 through 32 and lava at 31. The later save has air where the gravel was. These are endpoint observations. The precise update chain remains unverified.
- FastNavigator logged a dig in the adjacent column at 393, 39, 132. Walker refused the waypoint at 393, 37, 132 with feet still at 392, 38, 132.
- The last grounded end tick is sequence 3489. The next falls from Y 38 to 37.922. Through 3495 the keys stay up and X and Z hold at 392.466 and 132.501. Movement input resumes during the fall. First client lava flag at 3504, zero health at 3555, 53 lava end ticks overall. Sequence IDs include non-tick events. The diagram uses end ticks only.

No verified fix, deliberate step into lava, direct underfoot dig or prediction of a future route.

## Cut and review

Silent reserveA-play.mp4 reviewed across 165–175 seconds at 2 fps with extra detail at 169.5–170.5 and 174. Cut 165–170 for the tunnel and refusal, 170–175 for immersion, loading and respawn. The two diagrams separate checkpoint geology from the slower client trajectory. After preview corrected the upper lava boundary and reduced the robot to clear the header. Rechecked the revised layout. Run python build.py preview, python build.py render, python verify.py and python playback.py with the shared series tools. Instrumental generated in export.js.

Reviewed out/Field-Notes-35.mp4 in consecutive windows from 0 to 32 seconds with full audio and one visual sample per second. Checked section labels at 10–14, trajectory at 15–20 and respawn at 25. No audible clipping or truncated ending detected. Unmuted Chromium playback at 1x reported 1,920 frames without drops or stalls. Continuous personal motion inspection remains unavailable. SHA256 8acfa598bef58849042163da86d784bc324a902ec9ba392c7d4945a2aefb8045.
