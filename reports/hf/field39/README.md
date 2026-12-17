# Field Notes 39 — Two clicks

Issue #32. One-client gamer_window_craft with identical birch supplies. Automated E and Shift + left clicks via xdotool on an isolated X display. No human operator or survival checkpoint. Both inventory handling and the input driver changed. The driver now checks the output, grid and empty cursor before clicking. No attribution to a single change.

## Evidence

Run python audit.py from here with reserveStock.log, gravelWindow.log and gravelInput.log under deploy/runner/artifacts/survival-20261215. Compare the worker counter within each click interval only. The worker may act between them.

- Series A, 0/2. The sticks were taken and the second input failed with no screen. The counter stayed at 80 during the first click.
- Series B, 0/2. Worker count increased from 80 to 81 during the first input in both trials.
- Series C, 3/3. Each stick click cleared the result with worker count 81 to 81. Each crafting table click cleared the result with worker count 92 to 92. Each server record shows four sticks, one table, one wooden pick and two stone blocks mined. Inventory counts alone cannot prove successful external interaction.

## Edit and review

Reviewed silent 6 fps captures. reserveStockRest-play.mp4 at 292.5–296.5 and 341–345 showed early closure. gravelWindow-play.mp4 at 30.5–33.5 and 82.4–85.4 supplied the intermediate case. Used the first of each. Reviewed gravelInput-play.mp4 at 27–32, 72.33–77.33 and 115–120. Used the first two runs, holding at 30.75 to show the two stacks. Enlarged the original grid and widened the control crop after preview to show the tooltip and closing screen. Rechecked the layout. Music generated in export.js. Run python build.py preview, python build.py render, python verify.py and python playback.py with the shared series tools.

Reviewed out/Field-Notes-39.mp4 from 0 to 32 seconds in consecutive windows with complete audio and visual samples once per second. Checked the first closure at 6, the two stacks at 20–22 and the server counts at 27–32. No audible clipping or truncated ending detected. Unmuted Chromium playback at 1x reported 1,920 frames without drops or stalls. Continuous personal motion inspection remains unavailable. SHA256 a7ad3739d9081dfd5f6beb51befe1953d130bf354aad963b75fa2615467b8bba.
