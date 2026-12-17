# Field Notes 38 — Trust issues

Reconstruction of the failure from Field Notes 35 in a flat arena. No survival replay or natural-route claim. Start (9.466, -53, 0.5), command @goto 16 -54 0. The supported variant retains the foundation directly under the gravel. The rest of the course is shared.

| Course | Control | Retest |
| --- | --- | --- |
| nav_gravel_floor | 0/2. One and two lava end ticks, minimum 2 HP both. Fell to Y -60 and recovered to -56. | 2/2. The six-block cut at Z 2 left the gravel and the lowest block of the straight cut intact. |
| nav_gravel_supported | 2/2 direct | 2/2 direct. Three-block cut at Z 0. |

No bench deaths. All six arrivals had 20 HP and zero lava ticks. Each control course had one invalid staging start. The two fresh-client replacements are included and the invalid starts excluded. The runner now drains lava after judgement.

## Evidence and cut

Run python audit.py from here with reserveGravel.log, gravelPair.log, gravelPair-client.log and the trace roots listed on line two of the runner logs. The overhead chart uses positions from the first new trial on each floor, normalized to equal display length. The two supported recordings play side by side at normal speed with separate source clocks. Neither comparison measures speed.

Reviewed silent reserveGravel-play.mp4 at 41.5–47.5 for the failed shortcut. Reviewed reserveGravelRest-play.mp4 at 84–88 and 149–155.5. Chose 150.5–154.5 for the supported control. Reviewed gravelPair-play.mp4 at 41–49, 89–93, 126–130 and 163–167. Used 42–49 for the side passage and 126–130 for the supported retest. Rounded path joins and rechecked the turn and both supported cuts after preview. Run python build.py preview, python build.py render, python verify.py and python playback.py with the shared series tools. Score generated in export.js.

Reviewed out/Field-Notes-38.mp4 from 0 to 32 seconds in consecutive windows with complete audio and visual samples once per second. Checked the two paths at 17–21, supported cuts at 22–25 and results from 26 onward. No audible clipping or truncated ending detected. Unmuted Chromium playback at 1x reported 1,920 frames without drops or stalls. Continuous personal motion inspection remains unavailable. SHA256 ec0832949ab5cea7fa71230cb9e9a1489cefee382e7e1b109fa6648997cb362c.
