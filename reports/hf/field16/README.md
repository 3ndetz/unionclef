# Field Notes 16 — A narrow margin

Nether fortress search. The original run continued to stall. The raw replay resumed from the retained position with a fresh exploration list. It cleared this shelf but later ended in a lava death. No route equivalence, speed, fortress or portal claim.

## Source decisions

Silent 480 × 270 captures in deploy/runner/artifacts/survival-20261215. Reviewed contiguous intervals with continuation at three samples/s for the approach and climb, two for the drift views, four for the later crossing. The original recordings run at 36, 36, 30 and 6 fps respectively. Graphics run at 60 fps. Music and cues are synthesised in code.

- 00–08. rimA-play.mp4, 28–36 s. Approach beside lava, trunk and stop.
- 08–14. rimA-drift.mp4, 1.5 s each from 0, 222.22, 444.44 and 611.11 s. The clock here belongs to the clip.
- 14–20. rimA.log reports 33 samples at (190.7, 32, 84.7) over 804.6 s, from 46.8 to 851.4 s. The marks show sample order. All 1,402 Walker lethal-route refusal messages in rimA-client.log are counted across the full original run.
- 20–26. Schematic. The saved position is X 190.7217156. The player extends 0.3 blocks to the right. At Y 31 and Z 84 the saved Nether chunk contains lava at X 190 and warped nylium at X 191. The overlap is 0.0217156 blocks. The 29-tick steering duration comes from the bench operator. archA-early.log shows the movement towards waypoint (191, 32, 84).
- 26–42. archA-play.mp4 at 0–5, 6–10 and 35.5–42.5 s. Recording started during the climb, about 2.66 s into the run. The later windows show cutting beside lava and reaching the forest.
- 42–48. Checkpoint comparison and separate X sample at 77 s. The two saves share a starting state across original and replay.
- 48–61. archA-fort.mp4 at 265–278 s. Same replay further east. The pick breaks, the task changes, a pillar and four-step queue appear, then burning and respawn.
- 61–68. Player NBT and cumulative server deaths clarify the difference between the intermediate and final inventories.

## Save checks

Player cb8367e9-7b5a-367c-a805-35160ec93aba. Read NBT and server stats directly. dec15-north-lip (7700d46c8f), dec15-over-lip (f3f15ebd72) and dec15-fort-east (e7abfa2275) all show 20 HP and 14 pearls. Damage taken and deaths stayed at 1071924 and 3327 through the east save. At t = 302 s the poll still showed 20 HP. In death336-1217-0331-t322 (5e199a382e) the saved player had 12.328 HP, Fire 296 and vertical velocity −0.4281. The NBT value supersedes stale log health. dec15-step-archA (b1c0b310ed) shows 20 HP after respawn, zero pearls and 3328 deaths. archA.log confirms 13 distinct sampled positions and a lava death near X 532, Z 99.

## Export review

out/Field-Notes-16.mp4, SHA-256 ea64c8e9e97b5930383d4d0e022e05a90799f90f768cd03a029f3028658a6354. Duration 68.010667 s, 4,080 frames at 60 fps, 1280 × 720. Peak −2.57 dB, RMS −22.97 dB.

Moved the pearls clear of the coordinate headings at 42–48 s and rechecked the preview. Reviewed the poster, one-second samples across the export and the final frame. Listened to the full soundtrack including the audio tail. Sample pulses at 14 s, the climb at 24–26 s and the drop at 57.26 s are intentional. No audible clipping or abrupt end. Unmuted Chromium playback at 1× took 68.41 s with zero dropped frames and zero stalls. The interface provides discrete frames, so continuous visual motion inspection remains open.
