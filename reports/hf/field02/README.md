# Field Notes 02

This 61-second, English-language report compares two matched fixtures and two separate survival recordings. It uses 1280 × 720 H.264 at 60 fps for titles and motion. The recordings were captured at roughly 15 fps. Playback rates refer to source timestamps and are printed on each moving shot.

## Reading the results

* The low-roof fixture spawned two Endermen with matched equipment. The two baseline attempts in roofA.log recorded 7.6 and 3.8 damage and finished outside. The roofC recording and log show two targets engaged from cover, zero damage, no deaths, 20 HP and a final position of (0.5, −60, 0.5). The two targets do not establish the quantity of pearls. Repeatability across fixtures was still under test. The shadows in roofC alone were lifted to make the night scene legible.
* In netherD, a separate restored survival run from dec15-step-foodD, the server death count rose from 9 to 10. The isolated test does not reverse that result.
* In cook_protected_smoker the original bot kept its furnace and cooked zero porkchops. The candidate consumed the furnace and cooked three. Both left the protected smoker intact. Read porkA.log and porkB2.log. The similarly named porkB.log records a refused bench start. Compare the inventory only because the candidate ran below the performance floor.
* foodD, from cp1215-1622-t319, shows an assisted restore with healing and removal of nearby mobs. The subsequent Nether save retained nine cooked porkchops and 20 HP. A server save failure and a 2 fps median invalidate the overall run. No claim of completing survival is made.

## Local build

Reserve CPU, Chromium, HyperFrames and WebCodecs through Filmsmith. Keep the six MP4 files under deploy/runner/artifacts/survival-20261215. Reuse the two ACE Music cues in ../ink/work, the GSAP distribution under ../multiverse/work and the pitch fonts. Install mediabunny@1.66.7 with npm under work. Python requires Playwright, Chrome and Pillow. Use build.py for a contact sheet, build.py render to encode and verify.py to inspect the streams, levels and thumbnail. The HyperFrames timeline is sampled by a custom browser exporter with software AVC, native AAC and MP4 muxing via Mediabunny. No audio or game captures are tracked in Git.
