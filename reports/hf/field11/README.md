# Field Notes 11 — Mind the gap

Controlled tests only. No playthrough, ship, speed comparison or open-terrain result.

## Cut and evidence

Sources are silent, 480 × 270, in deploy/runner/artifacts/survival-20261215. Reviewed selected source frames at recording cadence through adjacent windows. The 60 fps graphics run over the original 5 or 6 fps captures. The score and cues are synthesised in code. There is no speech.

- 00–08. foodGate-control.mp4, 120–124 and 166–170. Two views of the stalled approach. The two distances come from foodEnd.log, not individual frame estimates.
- 08–22. gateEnd-play.mp4, 39–48. The throw and Remote Getaway are visible together. The chart compares closest approaches of 5.1, 4.5 and 2.0 blocks on the same flat 26-block approach. The candidate had a controlled exit. See gateEnd.log and gateEnd-client.log.
- 22–34. gateEnd-play.mp4, 170–177. This separate transit shows the frame, pearl consumption and exit floor. Prepared destination and resistance. One pearl consumed, zero deaths. The diagram connects the measured endpoints. The runner poll at 8.70 s is not the task duration.
- 34–44. foodVineSecond-play.mp4, 33–37 and 95–101. Both falls show the lower floor. See foodVineSecond.log for the drop from Y = −51 to −60 and the health change from 20 to 16.
- 44–52. gateEnd-play.mp4, 236–244. The jump and task completion are visible. Earlier samples ended in the air.
- 52–60. gateJump.log records a separate check through landing at (14.62, −51, 0.34), minimum Y = −51 and 20 HP. The course reproduces the gap from hillC.

## Export review

out/Field-Notes-11.mp4, SHA-256 740d52d8e4188a0ac20d9827d2bcafb9e2e83887439f455cc3e417613fc51c34. Duration 60.010667 s, 3,600 frames, 1280 × 720 at 60 fps. Peak −2.54 dB, RMS −21.41 dB.

Listened through the entire file in adjacent ten-second windows and checked the audio tail. The breaks before the approach, transit and jump cues are intentional. No audible clipping or cut-off ending. Reviewed sampled export frames at one-second intervals, the final frame, poster and preview sheet. The brief colour panels at cuts mark changes of trial. No caption collisions seen. Unmuted Chromium playback at 1× took 60.23 s with two dropped frames and zero stalls. Continuous visual motion inspection remains open because the media interface supplies discrete frames.
