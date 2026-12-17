# Field Notes 21 — Make room

The original continuation of dec15-span-stem and a raw reload of the same player both begin with 36 occupied slots, 14 pearls, 20 HP and no pickaxe. The inventory comparison ends at dec15-room-pick. A later bridge attempt in the replay ended in a lava death. That crossing remains unresolved.

## Cut and evidence

Silent sources under deploy/runner/artifacts/survival-20261215. Reviewed all selected intervals at the recording cadence of 6 fps, including continuation pages. Clips play at original speed except the labelled 9.00 s hold. Motion graphics run at 60 fps. Music and cues are synthesised in code.

- 00–05. Starting inventory diagram showing occupancy only.
- 05–13. spanA-east.mp4, 3–5, 121.5–123.5, 179–181 and 297–299 s. Unstuck by lava and repeated drop pursuit.
- 13–25. roomA-play.mp4, 1–10 s followed by a magnified view of the crafting output at 9.00 s. The source player hash was verified on restore in roomA.log.
- 25–38. Same recording, 12.5–16.5, 20–25 and 35–39 s. Pick in hand and bridge building.
- 38–48. Inventory and server counter changes through the two different observation windows. No speed comparison.
- 48–58. roomA-east.mp4, 18–28 s. A later bridge, fire, loading and respawn.
- 58–64. Terrain from dec15-step-roomA, Nether region r.1.0.mca. At X 529, Y 32, Z 159 is netherrack and Z 160 is air. Below both at Y 31 is lava. The final player inventory has no pearls and one additional death is recorded.

## Save checks

Player cb8367e9-7b5a-367c-a805-35160ec93aba. The source player hash begins 87de9f6c6e. Relative to that save, dec15-step-spanA records 13,716 ticks, nine further warped stems mined, zero collected and no stone pick crafted. dec15-room-pick (f4d29ff038) records 731 ticks, one stem mined, six collected, four planks, one crafting table and one stone pick made. The replay dropped 14 granite and 22 dirt and collected 22 dirt. Player position (527.50, 33, 121.27). Damage taken 1071934 and deaths 3327 are unchanged through this save. The later dec15-step-roomA (6771e5487c) records 3328 deaths. The inventory is empty after respawn.

## Export review

out/Field-Notes-21.mp4, SHA-256 31bd453e2c0c6101a336b4e89dcfbd6591f2c597ba7ffd56f04e99da45c45e46. Duration 64 s, 3,840 frames at 60 fps, 1280 × 720. Peak −2.62 dB, RMS −22.95 dB.

Moved the lava labels onto the lighter top faces at 58–64 s and rechecked the exported scene. Reviewed preview, poster and one-second samples across the export. Listened through contiguous windows including the tail. The crafting cue at 21 s and drop at 53 s are intentional. No audible clipping or abrupt end. Unmuted Chromium playback at 1× took 64.26 s with zero dropped frames and zero stalls. The interface provides discrete frames, so continuous visual motion inspection remains open.
