# Field Notes 24 — Finished?

Staged nav_bridge_goal, (2.5, -52, 0.5), 64 netherrack and a goal over lava at X 16. The completion check waits for placement. One fresh-client pass. No survival crossing or repeatability claim.

* 0–4 schematic. 4–9.5 roomHigh-play 82.50–88.00 s, second attempt only (30.0 game FPS). The HUD reports completion with 51 blocks left before the fall and reload. The first attempt revived a previous goal and is excluded.
* 9.5–15.5 illustrates records 222–225 of bridge-goal-ticks-1797474366291924800.jsonl (20261217-022440). At X 16.195 it was unsafe to cancel. Drive stopped, keys released and the player fell. The server found no floor. One death.
* 15.5–20.5 firmProof-play 44–49 s (25.8 game FPS) shows placement and a steady finish with 50 blocks left. 20.5–26 expands the 14 committed ticks (242–255) and 39 grounded idle ticks from bridge-goal-ticks-1797476345492747500.jsonl (20261217-025810). The schematic is illustrative. 26–32 compares roomHigh.log and firmProof.log. Server floor present, final X 16.298, no damage, death or lava entry.
* Separate firmGoal.log on the same build after end_walk shows two stale targets (32.5, 65, 0.5) at sequences 37 and 34. Both failed before this placement. The survival run took a tunnel.

## Review

Sources in deploy/runner/artifacts/survival-20261215. Both selected intervals reviewed at all 6 source frames per second, silent. Run python build.py render, python verify.py and python playback.py. Original synthesized score in export.js. Field-Notes-24.mp4 SHA256 23405de96ea5812af459fa4150e4bb6373dd59edfe5c8e01610156feab3e23b1. Fixed the opening diagram overlap before export. Reviewed audio end to end and sampled visuals at 1 fps over 0–32 s. Falling cue at 6.5 s, placement confirmation at 18 s, expanded tick counter at 20.5 s. Unmuted 1× playback dropped one frame with zero stalls. All 1920 encoded timestamps are present and uniformly spaced. Continuous personal motion inspection remains open.

## Separate roadmap measurement — nav_follow_loaded

Excluded from the film. One flat single-client fixture, firmProof.log, 29.7 FPS. The server moved an Armor Stand at 0.280 blocks/tick over 50.96 blocks. Across 183 samples the early and late mean gaps while moving were 4.60 and 1.95 blocks, worst 5.64. The stand finished at X 62.50 (runner entity_pos). After removal the runner recorded 49 quiet ticks. Client trace follow-ticks-1797476398520186600.jsonl ends at sequence 311, grounded X 63.01 with 20 HP and no keys. The 6 ms interval starts at a local task marker and measures the first sampled input. No network, player pursuit, terrain or version comparison. Footage locator only: firmProof-play 86.50–99.91 s.
