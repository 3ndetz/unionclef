# Field Notes 33 — Table for one

One-client gamer_packed_table fixture inspired by the lost station in stepNine. All 36 slots occupied, 14 pearls, low ceiling, one loose crafting table at the player's feet. The new job checks for contact before leaving. No survival, elapsed time or general reliability claim. This report excludes craft_slot_refill.

| Trial | Table picked up | Table crafted | Sand discarded | Stone discarded | Free-slot task ticks |
| --- | ---: | ---: | ---: | ---: | ---: |
| batchGrid 1 | 0 | 0 | 1 | 0 | 0 |
| batchGrid 2 | 0 | 0 | 1 | 0 | 0 |
| stowGrid 1 | 1 | 0 | 1 | 0 | 6 |
| stowGrid 2 | 1 | 0 | 1 | 0 | 6 |

Run python audit.py to compare the embedded rows with ucTableGot, ucTableMade, ucSandOut and ucStoneOut. Count only end-client-tick events listing EnsureFreeInventorySlotTask. Logs in deploy/runner/artifacts/survival-20261215 link to the raw traces on their second lines. The six observations are task presence, not a latency measurement.

## Edit and review

- batchGrid-play.mp4. Sampled 142–145, 155–158, 204–207 and 217–220 seconds. Inspected exact holds at 142, 157, 204 and 219 at source resolution. The pairs show sand followed by an empty fourth slot. Only stills from the controls appear.
- stowGrid-play.mp4. Inspected 117.5–121.5 and 158–163 at 6 fps and enlarged 118.5, 119, 159 and 160. The task is visible before both substitutions. Hold 119 for a closer look. Both sources are silent.
- The hotbar uses a 6.5x nearest-neighbour crop from each original frame. The robot and table are a schematic. Replaced an extra prop, reduced the robot scale and differentiated initial and final control captions after preview. Checked the revised layout.

Use python build.py preview, python build.py render, python verify.py and python playback.py with the shared series tooling. The score is synthesized in export.js.

Reviewed out/Field-Notes-33.mp4 from 0 to 32 seconds in adjacent windows with full audio and one visual sample per second. Slot four shows the table at 17 and 23 seconds. No audible clipping or truncated ending detected. Unmuted Chromium playback at 1x reported 1,920 frames without drops or stalls. Continuous personal motion inspection remains unavailable. SHA256 2603fd257a8c925ba9e24fbb3673a69381202597d60bdbf2bc67717f80f2c09a.
