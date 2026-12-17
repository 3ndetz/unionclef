# Field Notes 20 — Wrong exit

Staged end_gateway_search with @test outer, separate from the entry and gateway approach courses in Field Notes 17 and 11. The server provided the gateway, exit, walkway, landing pad and resistance. No survival entry, dragon victory or elytra claim.

## Cut and evidence

Silent sources under deploy/runner/artifacts/survival-20261215. Reviewed contiguous source windows with continuation at four samples/s for the control, three for the search, six for the final approach and landings. Both recordings are 480 × 270 at 6 fps. The edit retains original timing except for a labelled hold. Graphics run at 60 fps. Music and cues are synthesised in code.

- 00–05. The player starts at (−47.5, 74, 0.5). The exit is visible. The client initially reports void_air at the true gateway (96, 75, 0).
- 05–14. archGateSearch-play.mp4, 34–37, 45–48 and 56.5–59.5 s. The control enters the exit fountain and sees the credits. archGateSearch.log records one pearl left and no outer landing. Excluded the failed staging retry.
- 14–26. spanGateSearch-play.mp4 at 32.5–38.5, 43–46 and 54–57 s. Overhead flight, site search, pillar and caged crystal.
- 26–39. Same file at 62–75 s, continuous approach, throw and first landing.
- 39–42. Same file at 167–170 s. Second landing.
- 42–46. The hold at 72.667 s shows the throw task and the framed gateway. Visual evidence does not replace a missing position sample.
- 46–56. Both trials in spanGateSearch.log spent one pearl, reached (840.5, 90, 8.5) and recorded zero deaths. The 40.52 and 41.25 s observations are poll times. The 37.6 s HUD value is the task timer. Both overall verdicts remain FAIL because neither approach produced a sample within six blocks. A separate trace cannot retroactively change those verdicts.

## Export review

out/Field-Notes-20.mp4, SHA-256 b493f4f8e3f5eddf56b559cb1726b34bd17ea03e62b52c18bb8479ce58e6c41e. Duration 56 s, 3,360 frames at 60 fps, 1280 × 720. Peak −2.51 dB, RMS −21.70 dB.

The enlarged HUD at 42–46 s initially clipped a word. Cropped to the complete phrase and inspected the correction in preview and export. Reviewed poster and one-second samples across the export. Listened through contiguous windows including the tail. Landing cues at 37.22 and 39.3 s and the two falling notes over the verdicts are intentional. No audible clipping or abrupt end. Unmuted Chromium playback at 1× took 56.26 s with zero dropped frames and zero stalls. The interface provides discrete frames, so continuous visual motion inspection remains open.
