# Field Notes 28 — The last step

A raw survival resume of dec15-step-latchA from an older assisted lineage. No staged shelter material or paired comparison. The resume started in the Nether at (472.48, 27, 243.50), with full health, full hunger, 14 pearls and no pick, sticks or blaze rods. The five performance samples had a median of 14 FPS. The run failed.

## Edit decisions

* 0–5 s. A schematic of the starting inventory and lava shelf. The robot is illustrative.
* 5–26 s. One uninterrupted 1× excerpt from sillA-play.mp4, 99–120 s. The crafting output leads into the resumed fortress search, contact at the lava, Mob Defense, a broken sword and an axe. The search briefly returns before the lava escape attempt, reload and empty hotbar in the Overworld.
* 26–34 s. The client trace uses sequence IDs, independent of the recording clock. Health was 7.72 at record 2452, 3.78 in lava at 2464 and zero at 2477. The graph contains all 26 records in this range.
* 34–40 s. Hold the respawn hotbar from source 119 s and compare the two saves. The pearl count is the player's inventory at the start and at respawn. No inference about a drop.

## Evidence

Run `python audit.py` with nbtlib installed. It compares player files and server statistics for dec15-step-latchA and dec15-step-sillA and checks the chart against sillA-ticks.jsonl. Four warped stems mined and three picked up. Crafted one table, four sticks and one stone pick. One broken stone sword, one Enderman kill and one player death. Inventory fell from 14 pearls to zero. No claim of an unassisted playthrough or a combat fix.

## Production

Silent source under deploy/runner/artifacts/survival-20261215. Inspected all 126 frames in the selected interval at 6 fps and enlarged the weapon and lava transitions. Preserved the native gameplay cadence. Canvas graphics run at 60 fps. Music and effects synthesized in export.js. Run `python build.py preview`, `python build.py render`, `python verify.py`, then `python playback.py`.

Field-Notes-28.mp4 SHA256 ae31d007cd1167df6896544b4270f74769b8b9c7da63da7579d7f69f1e9a34d7. Corrected the weapon transition before export. Inspected sampled visuals across the timeline at 1 fps, including the return to search around 22 s, and listened from 0 to 40 s. Lava cue at 22.28 s, graph at 26 s and inventory loss at 34 s. Chrome unmuted playback at 1× reported 2400 frames, zero drops and zero stalls. Continuous personal visual inspection remains open.
