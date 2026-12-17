# Field Notes 36 — Still digging

One alternate 15-minute raw survival branch from dec15-step-stepA, with earlier assistance. Same control build as reserveA per the test operator. Different route. No gravel fix or broad safety comparison. The run failed to advance the ladder. No fortress or rods.

## Evidence

Run python audit.py with nbtlib installed. It compares exploration.NETHER in the checkpoint metadata, player NBT, saved statistics, the end ticks in reserveB-ticks.jsonl and the result in reserveB.log. The map uses the original 405 entries plus the 427 entries added in dec15-step-reserveB. North points right. The white polyline samples every twentieth client end tick plus the last reading. It represents the player's trajectory, not the order of scan discovery.

- 34 distinct poll positions. 18,138 client end ticks. Minimum HP 19, zero lava ticks. Health 19.69 to 20 across saves. No damage-free claim.
- Final position (230.16, 14, -286.50) in the Nether. Both saves contain 14 pearls and zero rods.
- One stone pick initially plus six crafted minus four broken leaves three. 712 netherrack mined, 734 stone pick uses. The narrower interval from cp1217-1429-t715 to cp1217-1429-t794 alone accounts for 86 mined, 86 uses, two crafted and two broken.

## Edit and review

Reviewed all selected silent 6 fps source windows from reserveB-play.mp4. Woodcutting at 50–55, forest workbench at 66–70, tunnel workbenches at 515–520 and 748–753, mining at 906–910. Cut from 51, 66, 516, 749 and 906 for four seconds each. Excluded the menu. Extended the final grid close-up after preview and verified the pick at 751.3. Rechecked the opening locator and plotted route. Music synthesized in export.js. Run python build.py preview, python build.py render, python verify.py and python playback.py with the shared series tools.

Reviewed out/Field-Notes-36.mp4 from 0 to 32 seconds in consecutive windows with complete audio and one visual sample per second. Checked both pick outputs at 14 and 18 and the route at 24–32. No audible clipping or abrupt cut detected. Unmuted 1x Chromium playback reported one dropped frame and no stalls. Independently decoded the entire export with FFmpeg -xerror without errors. All 1,920 frame timestamps match the 60 fps grid within 0.000001 seconds. Continuous personal motion inspection remains unavailable. SHA256 9df90bb5b940bbf531b06c8ad144a6504e62ebf353aa8384fc16ea3f8cc24656.
