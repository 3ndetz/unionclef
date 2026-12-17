# Field Notes 32 — One block short

A staged pickup_shaft_lip comparison inspired by dec15-step-batchNine. No survival recovery is shown. One client, @get log 1, start (0.49, -60, 0.70), loose stem (2.85, -58, 0.25), lava beyond the solid rim. The old plan attempted a two-block step. The new route accounts for a pillar move followed by a normal jump.

## Evidence

Run python audit.py from this directory. The two logs under deploy/runner/artifacts/survival-20261215 point to the four raw shaft-ticks traces on line two. Count from the first end-client-tick after GetToDropTask selection. Both controls remained below through trace end (688 and 681 ticks). Both retests reached the upper floor (222 to 267 and 181 to 207). These are grounding intervals, not pickup times. Each retest collected one warped stem, retained 14 pearls and 20 HP and spent zero ticks in lava. The kit had 48 netherrack and the final inventories had 47. Ignore the contradictory placed 0 client text. Two passes are limited evidence.

## Cut and review

Reviewed every selected silent source frame at 6 fps. batchShaftDiag-play.mp4 41–44 and 62–65 show the wall twice in the first control. stowShaft-play.mp4 45–50 and 89–93 show the climbs in separate retests. The 20–25 second diagram uses interpolated X and Y coordinates from retest one with schematic terrain and illustrative object timing. Lowered the diagram after preview showed the jumping robot crossing the header and checked it again. The diagnostic HUD is part of the recording.

Run python build.py preview, python build.py render, python verify.py and python playback.py with the shared series tooling. The score is synthesized in export.js. Reviewed out/Field-Notes-32.mp4 from 0 to 32 seconds in adjacent windows with full audio and one visual sample per second. No audible clipping, title overlap or truncated ending detected. Unmuted 1x playback decoded 1,920 frames without stalls or drops. Continuous personal motion inspection remains unavailable. SHA256 29b471166b0c79680dfcf86070e8cca957b01d1b4524977b8be39692f8c94590.
