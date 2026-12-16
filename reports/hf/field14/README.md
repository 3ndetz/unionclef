# Field Notes 14 — Around the bend

The original run stalled above lava. A raw replay of the stalled checkpoint crossed the bridge after the FastPlanner change. Search history differed after restore. The planner checks both corner columns down to lava as Walker does. This is one crossing. No speed, general lava safety, fortress or completion claim.

## Edit and evidence

Silent sources in deploy/runner/artifacts/survival-20261215. Reviewed contiguous selected intervals via Video Understanding at 3 samples/s for the early original, 2 samples/s for the five late views and all 6 frames/s for the replay, including continuations. Footage runs at original speed. Scoring and cues are synthesised in code.

- 00–16. horizonA-fort.mp4 at 23–26, 30–34, 38–41, 46–49 and 53–56 s. Approach, refusal, lack of progress, recovery and another refusal.
- 16–21. One second each from 143, 238.27, 333.50, 428.73 and 523.97 s in that video. Similar framing of the lava fall shows the lack of progress.
- 21–26. All 23 consecutive samples in horizonA.log between 539 and 1099 s have position (120.5, 38.0, 82.6). Chart spacing follows the run clock. The video clock is separate.
- 26–30. Diagram only. In cornerA-underway.log at 23:20:55 UTC, Walker changes waypoint from (120, 38, 80) to (122, 38, 80) as Z drops and X starts increasing. The first turn began before capture.
- 30–45. cornerA-play.mp4 at 0–15 s without cuts. Bridge, canopy, mining and warped forest. At the separate 26 s poll in cornerA.log the position was (188.5, 33.0, 83.6), 68 blocks east of the start.
- 45–52. The retained save and later death appear together. The same run subsequently ended in lava near X 186, Z 222. The benchmark logged confirmation at 203 s. That poll does not date the death. The later cornerA-route.mp4 is outside this cut.

## Checkpoint verification

Read player NBT and server stats for cb8367e9-7b5a-367c-a805-35160ec93aba. Both cp1217-0150-t634 and dec15-return-bend have player SHA-256 prefix 7852fa918a. The end of the reported interval is dec15-over-bend, aa5fa523ae at (189.56, 43.00, 144.30). All three have 14 pearls and 20 HP. Damage taken and deaths stayed at 1071924 and 3327 through that save only. The later death is confirmed in cornerA.log.

## Export review

out/Field-Notes-14.mp4, SHA-256 de90f433846cbf69678e10314cf327f039ead77555c809e21d67bf2866ac5f63. Duration 52.010667 s, 3,120 frames at 60 fps, 1280 × 720. Peak −2.47 dB, RMS −22.08 dB.

Reviewed the preview, poster and export frames at one-second intervals. The final save and later death appear together for seven seconds. Listened through the soundtrack in contiguous windows including the tail. The repeating pulses at 21–24 s accompany the observation chart. The descending cue at 48 s accompanies the death notice. No audible clipping or truncated ending. Unmuted Chromium playback at 1× took 52.24 s with zero dropped frames and zero stalls. The interface provides discrete frames, so continuous visual motion inspection remains open.
