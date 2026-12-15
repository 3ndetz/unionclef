# Unionclef / The Brochure

Independent fan commercial for a laboratory that put a video game in a robot. The employee in the other universe gets the brochure.

The cut reunites the original UC-01 rig, boardroom, archival plots and sonnet with illustrated materials and mechanical presses. It adds a computer hall, two outdoor sets, jump shaft, miniature search board, accounting desk and printed brochure. All 3D movement is drawn at 60 Hz. The screen holds during the presentation. Artwork, grain, fonts, weekly history and original English takes are local pitch assets.

## Evidence

The investor slides cover the weeks from 16 March through 28 September 2026. The cumulative total is 3,763 commits and 131 releases. The hours of sleep line is a joke. The archived navigation result of 18 out of 18 is from docs/releases/0.95.53.md.

The agent picks the goal. The search board uses an actual four-neighbour breadth-first expansion, then an A* search with a unit step, two extra units for mining and a Manhattan heuristic. The searches find 18 and 10 moves respectively. Those costs and the jump arcs are illustrative. See CombatPathfinder, FastPlanner, PathFinder and PathExecutor for the actual implementation.

The native flight is a flat-world test with issued equipment, a single @goto 500 -60 0 command, three rockets and a landing in the target block at (500.785, -60, 0.299). Starting at frame 21 of elytra-goto.mp4, the edit shows each successive source frame once, around four times normal speed. It makes no claim to a survival elytra or a dragon kill.

## Build locally

1. Claim the equipment on the Filmsmith board before starting. Keep local material in pitch, multiverse and ink. Use Blender 5.2.5, ModernGL, NumPy, OpenCV, SciPy, Pillow, PyAV with NVENC, Chrome, Playwright, FFmpeg and HyperFrames 0.9.100. Create work and out here.
2. Keep the chosen dry voice files. Run takes.py rack-4 only to regenerate the corrected line if needed. Run cut.py and mix.py. The two instrumentals are the new ACE Music generations documented in ../ink/README.md. They were guided by the supplied commercial. Changes to the performances require retiming.
3. Run blender -b -t 2 --python-exit-code 1 -P mesh.py -- cpu. Repeat with save_scene.py for the standalone 600-frame model. The illustrated lighting in the film is in the shaders.
4. Run action.py test for blocking. Run action.py for the main plate and accounts.py for the separate 12-second desk shot. Run project.py, then review.py. In promo run hyperframes render --workers 1 --fps 60 --quality high --crf 17 --output ../out/The-Brochure.mp4.
5. Run verify.py in this directory to check cadence and audio. Inspect the final file and listen across the joins. Run subtitles.py and logo.py to package the English sidecar, model and reusable transparent ident.

Video files, generated audio, render caches, delivery receipts and local tool credentials remain outside version control.


## Master verification

The delivered H.264 file has 6,152 frames at 1920 × 1080 with uniform 60 Hz presentation intervals. The decoded 48 kHz AAC lasts 102.533 seconds and peaks at -1.81 dBFS. Its left channel correlates with the mix at 0.99934. No adjacent frames had identical luminance at preview resolution. The low-motion intervals were confined to the projector and the archive chart. Review covered the full soundtrack, 40 sampled compositions and short sequences at the first piston impact, search, archive cut and tree punch.
