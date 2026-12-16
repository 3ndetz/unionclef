# Field Notes 03 / A roof from scratch

A 50-second English update on the open-field shelter. This is a fixed arena with mobile targets. Survival is still in progress. The server verifies both kills, both attacks from cover, the full roof and the side post. The film shows postB only. The repeat is labelled as an audit log. The eight-block canopy is a separate case.

## Edit decisions

* postB.mp4 is a silent 640 × 360 capture at 15 fps. The edit raises shadows to show the dark underside. Titles, diagrams and camera motion run at 60 fps. No intermediate gameplay frames were invented.
* 00:00–00:05.5 opens on the encounter from 31.7–37.2 s. 00:05.5–00:11 uses a graph from the two mob_endermen_shelter trials in rangeB.log. No matching control footage was available. The bot took 11.3 damage in the first attempt and 15.5 on the retry, which ended in death.
* 00:11–00:15 shows the empty field and first post from 10–14 s. 00:15–00:23 compresses 14–30 s into eight seconds. 00:23–00:26 revisits the underside at normal speed from 26–29 s. A rotating schematic clarifies the geometry and does not claim per-block telemetry.
* 00:26–00:44 shows the two encounters at 30–38.5 and 39.5–49 s, both at normal speed. The final six seconds compare the recorded mob_endermen_post in postB.log with the independent postAudit.log. Both passed with two kills and zero damage. The earlier scenario also passed on the updated build.
* The music is the final 50 seconds starting at 42.85 s in the existing ACE Music generation orbit.flac. Its change of pace carries the second encounter and the ending sting. The source and soundtrack contain no spoken takes.

## Build and verification

Reserve CPU, Chromium, HyperFrames and WebCodecs through Filmsmith. Use the same local setup as ../field02, including its Mediabunny dependency, the original pitch fonts, GSAP distribution and the ink music directory. Keep postB.mp4 in deploy/runner/artifacts/survival-20261215. Run build.py to examine the composition, build.py render to encode, verify.py to check levels and streams, and playback.py for an independent timed Chrome run.

Final file out/Field-Notes-03.mp4, SHA-256 e373a173f582fa24e3d70a712cde55db2d5c420f45170b4be5403ddc86f8d05f. The side post disappeared at 00:15 in the draft and was fixed before export. The final review used adjacent frame and audio windows covering 00:00–00:50, with the transition checked again. AAC peak was −3.80 dBFS. Chrome playback at 1× reported no stalls and one dropped presentation frame on the first pass. Frame sequences and real-time browser playback are separate checks. Continuous first-person motion review remains open because the media tool returns sampled frames and audio.


The repeat at 1x played all 3,000 frames in 50.21 seconds with sound enabled, zero dropped frames and zero stalls.
