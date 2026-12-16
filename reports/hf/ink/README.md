# Some Disassembly Required

Independent Unionclef fan commercial for 3ndetz Laboratories. The studio belongs to a universe where Valve made a game about it. UC-02 is an illustration of the software. The exploded view, flying test subjects and warranty jokes are fictional.

## What the demonstration means

The agent sets the goal. CombatPathfinder uses breadth-first search in pursuit. FastPlanner uses a costed A* search. PathFinder explores simulated states and PathExecutor replays inputs. The rotor diagram and the jump arcs illustrate those ideas. Their points are illustrative, rather than a replay of measured coordinates.

The eighteen courses line comes from the v0.95.53 archive. The only capture from the game here is elytra-goto.mp4 in deploy/runner/artifacts/survival-20261215. The flat-world test issued equipment and used a single @goto 500 -60 0 command. Three rockets, final position (500.785, -60, 0.299), target block reached. Starting at source frame 21 each subsequent captured frame plays once at 60 fps, approximately four times normal speed. Neither a survival elytra acquisition nor an End victory is claimed.

## Local build

Reserve resources through Filmsmith first. Keep work, voice, promo and out local. Use Blender 5.2.5, Chrome, PyAV, ModernGL, OpenCV, SciPy, Pillow, Playwright, FFmpeg and HyperFrames 0.9.100. Run the scripts here, with the original project directories in place.

1. For the two ACE cues, use the audio of the supplied ad compilation bSQ-fLQ0MeM at 44.1 kHz stereo as work/advert.wav. Run separate.py in the Demucs environment. From work/bed.wav make work/spot.wav (start 1.2 s, duration 44 s) and work/branch.wav (start 125 s, duration 93 s) with highpass=49,lowpass=13000. Run score.py using C:/Repos/pet/ace-lab/sheets/.venv. The resulting SheetSage2 scores guide fresh instrumental generations. The mix reads only generated FLACs for music.
2. With the local ACE Music PyTorch service, 8-bit models and vllm, run bin/acemusic.exe run with the contents of score-brief.txt and --seed 869712 --duration 44 --score work/spot/score.abc -o work/factory.flac. Use branch-brief.txt and --seed 5120617 --duration 93 --score work/branch/score.abc -o work/orbit.flac for the other. Resolve paths from here before switching directories. Keep source permissions in mind for outside distribution.
3. Preserve the selected voice takes locally. voice.py contains the new directed performances. cut.py also reads l03, l04 and l06 from the pitch archive. Run cut.py and mix.py for the timeline, press mechanisms, spring returns, rotor, impacts, rockets and music. Regenerating takes changes timing. Review the cut before rendering.
4. Use blender -b -t 2 --python-exit-code 1 -P mesh.py -- cpu to export the drawing geometry. Run save_scene.py the same way for the separate 600-frame editable turntable. The film uses the exported geometry and custom shaders. Run action.py test for blocking, then action.py for the 1920 × 1080 plate.
5. Run project.py with the local GSAP distribution in ../multiverse/work/node_modules and the pitch fonts. In promo run hyperframes render --workers 1 --fps 60 --quality high --crf 16 --output ../out/Disassembly.mp4. Return here for verify.py and logo.py. The latter builds the Blender and transparent ident package.
6. Review the contact sheet and compare decoded AAC with the stereo mix. Verify the frame count and timestamps as well as the actual motion. The compact preview keeps the 60 fps cadence.

## Master check

The 74.317 s master decoded to 4,459 frames with uniform 60 Hz presentation intervals. No consecutive identical luma frames were found at preview resolution. The 48 kHz AAC track decoded to 74.316 s with a sample peak of -2.51 dBFS and 0.99939 correlation against the left channel of the mix. Visual checks used 32 frames across the delivered cut.
