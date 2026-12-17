# Field Notes 19 — One block south

The original run passed through dec15-fort-east and subsequently died in lava. The raw replay restored the saved player, then followed a parallel line one block lower and one south. This is one survival crossing. No claim of identical routing, speed, repeatability or fortress discovery.

## Cut and evidence

Silent sources under deploy/runner/artifacts/survival-20261215. Reviewed contiguous source windows using Video Understanding at four samples per second with continuation. The control interval was covered in the earlier full window review of archA-fort, 265–278 s, for episode 16. The original 6 and 36 fps recordings retain their timing. Graphics run at 60 fps. Music and cues are synthesised in code.

- 00–05. The original line in section. At X 532, Y 33, Z 98 the floor is missing. The original player save during the fall is death336-1217-0331-t322.
- 05–16. archA-fort.mp4, 267–278 s. Broken pick, pillar, four-step queue, fire and respawn.
- 16–22. Replay section. The animation illustrates the saved geometry. The robot appears only once the first block is in view.
- 22–41. spanA-play.mp4, 167–186 s. Mining through the task change, climb, backward crossing above lava, warped stem and far side. The diagram beside the verbose HUD identifies the new line.
- 41–50. Occupied inventory slots and counter changes through the save. Later events are outside this cut.

## Save checks

Read player NBT, server stats and block palettes in DIM-1/region/r.1.0.mca, chunk (33, 6). In dec15-span-pick all five cells at X 531–535, Y 32, Z 99 are air. In dec15-span-stem all five are netherrack. The layer below is lava in both. The earlier failed line at Z 98 also has lava at Y 31. The different rows are labelled throughout.

Player cb8367e9-7b5a-367c-a805-35160ec93aba. dec15-fort-east (e7abfa2275) had damage_taken 1071924. At dec15-span-pick (83d3906988) and dec15-span-stem (87de9f6c6e) the total was 1071934, deaths were 3327, health was 20 and inventory contained 14 pearls. The earlier approach cost 1 HP, recovered before the crossing. The last position was (536.51, 32, 91.58). Slots 0–35 were occupied. Warped stem mining increased from 1 to 6 while pickups stayed at 1.

## Export review

out/Field-Notes-19.mp4, SHA-256 531d12bf8471ecc026747a2bdf96698c83054aaea639869b3244ea90ed503ef8. Duration 50.005333 s, 3,000 frames at 60 fps, 1280 × 720. Peak −2.54 dB, RMS −20.68 dB.

The preview showed the diagram robot before the first block appeared. Delayed the robot and checked that sequence again in the export. Reviewed the poster and one-second samples across the file. Listened through contiguous windows including the tail. The falling cue at 12.26 s and the five pulses accompanying the bridge diagram are intentional. No audible clipping or abrupt end. Unmuted Chromium playback at 1× took 50.24 s with zero dropped frames and zero stalls. The interface provides discrete frames, so continuous visual motion inspection remains open.
