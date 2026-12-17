# Field Notes 23 — The missing tick

One new staged end_gateway_search trial, 25.8 game FPS. Both earlier FAIL verdicts stand. No old footage. Starting at (-47.5, 74, 0.5), the client saw the exit and initially read void_air at the gateway. One pearl consumed, zero deaths and no return to the Overworld. No survival entry or dragon claim.

* 00–05 sets up the missed measurement. 05–14 uses roomGateSearch-play.mp4 63–72 s at original speed to keep the approach, aim and arrival continuous.
* 14–20 holds the approach for reference. Graph data embedded in film.js from end_gateway_search/gateway-ticks-1797473706328885200.jsonl in run 20261217-021423, sequences 770–820. Tick 799 at (90.773, 75.252, 0.849) verifies entry into the six-block zone. The graph plays independently of the still.
* 20–26 holds the landing at source 70 s. HUD task time 37.7 s, runner observation 41.78 s at (840.46, 90, 8.52) per roomGateSearch.log. 26–32 reports the first overall PASS, 1/1.

Run python build.py render, python verify.py and python playback.py. Silent 480×270 source under deploy/runner/artifacts/survival-20261215 reviewed across 63–72 s at 6 fps. Music and effects synthesized in export.js. Field-Notes-23.mp4 SHA256 353b0818095418446dcac39bc0f1b22fc4773e21a8c5e12aaebbc51369a18392. Unmuted 1× playback 1920 frames, zero drops or stalls. Reviewed audio end to end and sampled visuals at 1 fps from 0 to 32 s. The rising sound leads into arrival at 10 s and the marker lands around 15.5 s. No audible clipping or incorrect labels observed. Continuous personal motion inspection remains open.
