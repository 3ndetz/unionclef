# Field Notes 34 — Back by a whisker

Follow-up to Field Notes 29. Staged mob_endermen_return under a 3 by 3 roof. The harness corrects X from 0.50 to -0.08 during a fight. Both builds passed five trials with two kills and zero damage per trial. This measures a one-cell response. Client frame rates differed (25.2–29.1 vs 29.2–29.7 fps). No general speed or survival claim.

## Measurements

Run python audit.py from this directory. The raw traces are under the paths on line two of sillReturn.log and stowReturn.log in deploy/runner/artifacts/survival-20261215. Use client age from the first corrected end tick at (-0.08, -60, 0.5). Sequence numbers include extra events. The centre cell requires both X and Z in [0, 1).

| Client ticks | Control | Retest |
| --- | --- | --- |
| First directional input | 57, 52, 53, 51, 52 | 1, 1, 1, 1, 1 |
| Grounded in cell with EndermanShelterTask innermost | 60, 55, 56, 54, 55 | 5, 5, 7, 7, 7 |
| Start of 20 consecutive grounded ticks in cell with directional keys up | 59, 54, 115, 53, 54 | 17, 17, 6, 6, 6 |

The final measure does not require the shelter task. It can start before task control returns. The first two retests exceeded X = 1, peaking at 1.006 rounded to three decimals. The 21–26 second chart draws the first retest. The extra jump remains under investigation.

## Cut and review

Reviewed the silent 6 fps source windows from sillReturn-play.mp4 at 66.83–70 and 243.17–246.17 and stowReturn-play.mp4 at 51–54.5 and 188–191.5. Chose trials 1 and 3 for the visible turn and hits. Corrections are 176.274 and 136.892 seconds apart in the respective traces. The control cut begins at 67 and uses a brightness lift. The opening roof is schematic. Run python build.py preview, python build.py render, python verify.py and python playback.py with the shared series tooling. The score is generated in export.js.

Reviewed out/Field-Notes-34.mp4 in consecutive windows from 0 to 32 seconds with full audio and one visual sample per second. Checked the overshoot at 23–25 and the final results at 26–32. No audible clipping or truncated ending detected. Unmuted Chromium playback at 1x reported 1,920 frames without drops or stalls. Continuous personal motion inspection remains unavailable. SHA256 bfbf8b8a5043d0f1078a3c0b7a4dd70ac8c57b14dc606a55af0d022526a79884.
