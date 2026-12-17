# Field Notes 40 — A terrible commute

First confirmed Nether fortress advancement and blaze kill on this survival branch. Raw @gamer resume from dec15-step-reserveB with 832 restored Nether chunks. Earlier assistance in the save lineage. No new help reported in this window. Death ends the trial with an overall FAIL.

## Evidence

Run python audit.py from here with nbtlib installed. Compare the player's saved advancement, statistics and inventory under deploy/runner/checkpoints. Read the log, server events and client ticks under deploy/runner/artifacts/survival-20261215.

- Before, dec15-step-reserveB has 14 pearls, no rods, no fortress advancement and no blaze kills. The retained dec15-brick-blaze save also has 14 pearls and 20 HP. Its player SHA256 starts with 6d81b216bc67ee01. The temporary cp1217-1552-t634 was unavailable for a separate hash comparison.
- After, dec15-step-gravelA has nether/find_fortress, one additional blaze kill, no rod pickups, no rods carried and zero pearls. Server statistics also record one death and 260 tenths of damage during the run.
- gravelA-events.log records A Terrible Fortress at 13:05:05 UTC and death in lava while escaping a wither skeleton at 13:05:23 UTC. This is not a claim about a specific knockback, a drop or a navigation repair.

## Cut and review

Reviewed all 6 fps frames of the silent gravelA-play.mp4 from 736 to 762 seconds, with closer views at 742.5 and 757.83. The opening X-Z plot samples every sixteenth client end tick through the first zero health reading. The video runs in order with a four-second hold at 742.5 for the award. The shield and axe, death particles, bridge, skeleton, lava and bed stay in sequence. Used the clip clock, excluding the later bench observation. Tightened the award crop and rechecked the toast. New synthesized score in export.js. Run python build.py preview, python build.py render, python verify.py and python playback.py with the shared series tools.

Reviewed out/Field-Notes-40.mp4 from 0 to 40 seconds in consecutive windows with complete audio and visual samples once per second. Checked the award at 10.5–14.5 and additionally viewed 29.5–31.5 at four samples per second for the skeleton and fall. The music drops out after the fall and resolves over the tally. No audible clipping or truncated ending detected. Unmuted Chromium playback at 1x reported 2,400 frames without drops or stalls. Continuous personal motion inspection remains unavailable. SHA256 523b93f3c06556a1c76f863e2a6a0cee986e4d957f64ca8ee308e064b6867f18.
