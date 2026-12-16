# The Original Branch

Two English-language 1920 × 1080 HyperFrames compositions. The product film runs for 77.46 seconds. The accompanying field report runs for 59 seconds. This is an independent fan production. The UC-01 robot, the parallel branches, the studio ident and the test chamber are original illustrations. The robot is a visual metaphor for the software.

## What the camera shows

* The agent chooses a goal. CombatPathfinder has a grid BFS for pursuit. FastPlanner uses a costed A* search on cells and marks segments that need physics. The jumping diagram illustrates alternative inputs. Its dots are schematic, not telemetry. PathFinder searches simulated states and PathExecutor replays inputs.
* Only the nested Tungsten RouteHazards class changed in the two measured jars. At cp1215-1532-t321 on seed 12345 the player was restored, healed and fed, with nearby hostiles cleared. The initial position was (43.7, 53, 142.5) with 470 items. The landing check now accounts for the solid step over a lava pocket. Commit 9ce45876 describes the change.
* The two client logs contain 51 and 0 matching Walker hazard refusals. Six samples in each run show one versus six distinct positions. At 27 seconds the candidate had advanced nine blocks on X. There were no deaths and all samples showed 20 HP. The medians of 19 and 10 FPS preclude a speed claim. Both trials failed to advance the inventory ladder. The invalid 5 FPS diagnostic film is excluded.
* Food collection resumes from dec15-step-candidate. The rabbit freeze is at 41 seconds of hunt.mp4. The follow-up added cooked rabbit and pork. No new milestone was reached.
* Automatic elytra use is a separate equipped flat-world trial with one @goto 500 -60 0 command. The recorded flight used three rockets and landed in the target cell. This is not a survival acquisition claim. The combined code was pushed at c93d54f7.

## Production

The visual reference was the supplied compilation at https://www.youtube.com/watch?v=bSQ-fLQ0MeM. The video itself is excluded from the edit. The score is a new instrumental arrangement made with ACE Music from the locally transcribed Some Assembly Required score. No audio from the compilation is mixed into the film. The voice uses the original pitch toolkit and the same reference on ONIXPC.

Keep the local work and voice directories. Reserve the actual tools via Filmsmith before heavy work. Commands below run from reports/hf/multiverse. The studio scene uses Blender 5.2.5 with Cycles OptiX. The scripts use Python with PyAV, OpenCV, SciPy, NumPy, Pillow and Playwright. The browser review uses local Chrome.

1. Make work and out. Install GSAP with npm install --prefix work gsap@3.14.2. Retain the local Inter and Plex Mono fonts under reports/pitch/hf/assets.
2. Keep the 20 approved WAV takes in voice. For new takes use python speech.py and review every take. New timings require a fresh edit. The local ACE Music service used models in C:/Repos/pet/ace-lab/models, pytorch audio, vllm and 8 bits. From C:/Repos/pet/ace-lab use bin/acemusic.exe run with the prompt in music.txt, --score cuda-notes/assembly/score.abc --seed 35353 --duration 111 and an absolute output path to work/score.flac. Run python sound.py.
3. Run blender -b -t 3 --python-exit-code 1 -P robot.py -- full, then the same command with stage.py and arguments full, then full line. Add a preview argument for layout tests. Use fresh frame folders after art changes. Run save_scene.py with argument cpu to save the keyframed standalone robot.
4. The local Minecraft footage is under deploy/runner/artifacts/survival-20261215. Keep control-view.mp4, candidate-view.mp4, hunt.mp4 and elytra-goto.mp4. Run python plates.py followed by python plates.py report. Run python project.py to assemble promo and proof from motion.js and the local plates.
5. Check both browser layouts using python review.py and python review.py proof. Run python logo.py to write the transparent studio ident. In each composition folder run HyperFrames 0.9.100 render --workers 1 --fps 24 --quality high --crf 17 --output ../out/NAME.mp4 with NAME set to Original-Branch and Field-Notes respectively.
6. Run python verify.py and python verify.py proof. Inspect the two check sheets and the audio metrics. Deliver only after review. Media, private receipts, caches and generated projects remain local.
