# Progress

## 2026-12-22 - Mid-ladder arrival and partial routes

### Investigate

The first ladder hold (`e5434b6a`) passed 1/3 dedicated probes. Runs 1 and 3 briefly reported `arrived` while the body slid through Y = −58, then returned `unreachable`. The player settled at Y = −60. Commit `61f2adde` required the navigator's arrival verdict, restricted the hold to the route goal and changed the mixed-height check to the slab-aware feet cell. It passed 4/6 across the probes and course runs. Commit `d767db60` made the hold use the same feet cell, `floor(y + 0.1251)`, avoiding a stop one cell high.

### Plan

**Capture bw-345 next.** Capture [`getLastPlan()`](../../src/main/java/adris/altoclef/Py4jEntryPoint.java#L5510) before another route starts. Keep the goal, end, completion flag, waypoint flags and outcome alongside the start pose, actual descent cells, build policy and block states for X 572–580, Z −115 to −98, Y 3–19. The live plan and descent geometry are missing. Replay the same route before changing path selection. Survival stays paused at `dec15-step-brickC`.

### Implement

The final ladder hold uses SNEAK at the exact goal. A climbing player must have vertical velocity above −0.12 blocks per tick. The hold ends on leaving the cell, starting another route or calling `stopPathing`. Both `ladderArrivalNeedsHold` and `exactArrivalHoldsLadder` default to true.

Verified the existing `d767db60` JAR (SHA-256 `8d20e54f72dd14da033a2b441f76cc392a7ffb0dd07d43cce9c1a047f8f419c0`) and `deploy/runner/artifacts/ladderhold-20261222/tests3/`. Mid-ladder passed 10/10 with no observed false arrival. Six probes checked the cell again after 3 s. The standalone case and three mixed-height runs checked it after 1 s. Mixed height passed 9/9 three times, navigation 6/6 including the bridge on its first attempt, bw-298 4/4 (two expected refusals and two slab arrivals), and input receipts 6/6.

**MIN_DIST_PATH review complete.** [FastNavigator G49/G98](../../tungsten/src/main/java/kaptainwutax/tungsten/task/FastNavigator.java#L1915) already accepts partial legs of at least five blocks and shorter legs with a flagged build or dig. [Baritone](../../baritone/src/main/java/baritone/pathing/calc/AbstractNodeCostSearch.java#L201) uses a strict greater-than test. For other short partials the dead-end check requires less than four blocks of progress. A goal more than two blocks below can trigger a budget retry before refusal. Otherwise the navigator can hand the goal to physics. Keep this policy pending a replay. No planner change or new release.

## 2026-12-21 - Navigation and UberPersona merge

### Investigate

Both remote branches reached `38fe4b95`. The first merge, `9ce441a7`, brought 33 commits from `nav-retarget` onto `07982e81`. The second changed only the guard and input test fixtures. The `src` and `tungsten` trees are identical across the two merges.

The bench JAR in `deploy/runner/artifacts/merge-main-20261222/` was built from `9ce441a7`. Its SHA-256 is `a22d98e544e7b1c1c3b890236f287bea97a40f3ca92386ab0843295916d9adee`. It shares a filename with the public 0.95.67 JAR. The release tag still points to `07982e81`. The build used Fabric Loom 1.15.5 and the isolated offline cache at `deploy/runner/artifacts/gradle-home-20261222/`, without user properties. The November cache has been retired.

### Plan

1. **Fix mid-ladder arrival first.** In [the mixed-height test](../../deploy/runner/mixed_height_test.py), the complete plan ended at (900, −58, 900). The last feet cell was one block low and the player settled at Y = −60. The 0.5 s poll recorded no `arrived` signal. The reported false positive in live play needs a tick trace. Record vertical velocity, climbing, navigator state, `feetCell`, `settled` and `arrived` through the stop. Require no transient success and a matching pose one second after arrival. Repeat the nine cases and all six navigation gates.
2. **Capture bw-345 before changing partial routes.** Save `getLastPlan()`, `pathStatus().outcome`, actual descent cells and the build policy. Replay the same geometry to distinguish a short plan from a failed movement.
3. **Test partial route selection.** [Baritone](../../baritone/src/main/java/baritone/pathing/calc/AbstractNodeCostSearch.java#L201) requires squared distance above 25. [FastPlanner](../../tungsten/src/main/java/kaptainwutax/tungsten/path/fast/FastPlanner.java#L88) accepts equality and [uses the best node](../../tungsten/src/main/java/kaptainwutax/tungsten/path/fast/FastPlanner.java#L782) when no candidate qualifies. Compare below, at and above five blocks and with no qualifying candidate. Recheck bw-298 and bw-345 before changing the default.

### Implement

The merge tightens exact `gotoCell` arrival, ladder entry and descent, edge jumps and slab footing. It adds route outcomes and plans, lava and fire flags, player teams, optional bed scans and their cost, intent controls and input dispatch receipts. `tapAttackGuarded` checks the target UUID and team when the attack is dispatched.

Verified the existing build and logs under `tests/` in the merge directory. No new gameplay run was started.

| Check | Evidence |
| --- | --- |
| Navigation | 6/6 at 29.3–30.0 FPS. The bridge passed on the first attempt. Mixed height was 8/9 with only `deck_to_ladder_mid` failing. |
| bw-298 | 8/8 with breaking and placing disabled. Two slab arrivals and six expected `unreachable` outcomes, four at the physics handoff and two after replanning. |
| Guard | 12/12 checks. Tick sprint with a time jump produced 15 allowed presses, five refusals on target change and zero leaks in 20 dispatches. |
| Input | `receipt.log` scored 5/6 when a player occupied the miss target. Moving the second tester aside yielded 6/6 in `receipt2.log`. |
| MCP | 4/4 parity checks and 3/3 team checks. |

[Survival](../SURVIVAL_ROADMAP.md) remains paused at `dec15-step-brickC`. On an authorised resume, reconcile the local experiments against the merge in `Py4jEntryPoint`, `McpServer`, `BlockPathWalker` and `FastNavigator` before rebuilding. No new release was made.

## 2026-12-17 - Pause at the fortress and prepare 0.95.67

- Investigate. A raw continuation at the fortress ended with 14 pearls, no rods and no picks. The earlier blaze kills produced no recorded rod pickups. One paired 180-second comparison from `dec15-brick-approach` saw occupied-grid retractions fall from 108 to zero. Both replacement picks wore out later.
- Plan. Resume only on the owner's request. Start at `dec15-step-brickC` or use `dec15-brick-last-picks` for the exhaustion boundary. The [survival roadmap](../SURVIVAL_ROADMAP.md) lists the controls, remaining gates and completion evidence.
- Implement. Saved the logged-out state, verified the last-picks copy and preserved 41 experimental files separately. The release uses the committed sources at `adc730f2`. Runner discovery in an isolated copy ran 225 tests with one skip and no failures. A clean one-worker build completed all 20 tasks. The remapped JAR contains the inventory, tool and flight changes and the embedded Tungsten gravel check. The existing `clientDamage` remap warning remains. No gameplay was started after the pause. The new crafting experiment remains local.

## 2026-12-17 - Distinguish a blaze kill from a rod pickup

- Investigate. A blaze kill followed by a death and an empty hotbar
  does not establish whether the player picked up a rod.
- Plan. Compare the player's cumulative blaze rod pickup statistic
  alongside the kills and the inventory change in each linked save.
- Implement. Added blazeRodPickups to the checkpoint report and the
  interval delta. Tested a pickup with no net gain and a decreasing
  counter. Both gravelA and brickA recorded one blaze kill, no rod
  pickups and a death. These are separate branches of the same world.
  brickB recorded none of those events. The runner suite ran 247
  tests with one skip and no failures.

## 2026-12-17 - Keep a respawn out of the last live saves

- Investigate. The gravelA periodic save at 765 s recorded 3,328
  deaths and an empty inventory. The poll did not notice the death
  until 785 s. Labelling the intervening save as a recovery point
  could also evict the last usable copy.
- Plan. Compare the staged player and death count with the starting
  save before replacing a live checkpoint or rotating the series.
  Keep explicit end saves available for post-mortem comparisons.
- Implement. Check the death poll before periodic saves and verify
  the flushed files before publication. In a separate directory the
  real player data from dec15-brick-blaze passed, the respawn at
  765 s was rejected and the deliberate end save still worked.
  59 focused checks passed. The runner suite ran 239 tests with one
  skip and no failures.

## 2026-12-17 - Compare saved outcomes across a survival interval

- Investigate. The starting save already had 3,327 deaths and 41
  enderman kills. Neither a cumulative counter nor the ladder shows
  which objective changed in the observed interval.
- Plan. Read the player's saved inventory, statistics and advancements
  before rotation. Compare only after a confirmed end save of the
  same player with the right parent. Reject decreasing counters and
  lost advancements. Leave an unknown credits flag unknown.
- Implement. Added a save comparison beside the existing survival
  verdict. In gravelA, a raw resume of dec15-step-reserveB, the bot
  reached Nether bricks and killed one blaze. The server awarded
  A Terrible Fortress at 13:05:05 UTC. The client video shows the
  toast at 742 s and death particles at 749 s, then bridging above
  lava and a wither skeleton at 757.5 s. The server reported a lava
  death at 13:05:23 UTC. The saved changes agree on one new fortress
  advancement, one blaze kill, one death, 260 tenths of damage and
  14 pearls lost. Zero rods picked up. The run failed. No claim
  about the origin of the starting kit. dec15-brick-blaze, a checked
  copy of cp1217-1552-t634, preserves the approach at 20 HP. The
  later pin at t765 was already a respawn, with 3,328 saved deaths.

## 2026-12-17 - Leave the personal inventory open across two recipes

- Investigate. With a full pack, replacing planks on the cursor could
  repeat the same swap. On batchGrid the two slot refills took 291 and
  184 client ticks to clear. On reserveStock the first external click
  took the sticks but the bot closed the inventory before the table
  in both trials. The early gravelWindow driver clicked while the bot
  was putting planks away, with the click counter rising from 80 to 81.
- Plan. Give the cursor one owner per tick. Recheck a cached empty
  slot and keep the player's 2x2 window through a recipe change.
  Distinguish the callable result action from actual window input.
- Implement. Prefer a disposable stack to losing ingredients, and
  use the same cursor destination check in the slot task and crafter.
  Both reserveStock refills cleared in 21 ticks with no plank thrown.
  Py4J and MCP expose takePersonalCraft for a matching registry id.
  Two stowGrid trials used that action. A separate gamer_window_craft
  opens the inventory with E inside the client display. It reads the
  tick trace for a free cursor and checks the tooltip, then sends
  Shift and the left mouse button to the visible result twice.
  All three gravelInput trials at 29.7 fps took sticks and a table.
  SlotHandler stayed at 81 and 92 respectively across each click.
  Each server tally was four sticks, one table, one wooden pick
  and two stone mined. Checked the silent recording at 27 to 31.9,
  72.35 to 77.25 and 115 to 119.9 s. Both code and timing changed.
  The same build passed both birch starts and both sleep trials.
  Night 18004 and 18003 advanced to 237 and 232. The longest client
  tick gaps since lying down were 130 and 156 ms. These are isolated
  real-client tests of #25 and #32, not a human play session.

## 2026-12-17 - Reject cuts above unsupported gravel

- Investigate. reserveA stopped at X392 Y38 Z132 as the cut at
  X393 opened a step down. The next neighbour update dislodged two
  gravel layers above four air cells and lava. No movement key was
  down at the start of the fall. The player died and lost 14 pearls.
- Plan. Check support through all gravity blocks at the sides of
  and below a cut. Price neither loose support nor a route depending
  on it as solid ground. Keep a safe descent over supported gravel.
- Implement. BreakRules shares the column check with PlayerFit, the
  ported movements, the route and combat checks, and WorldHelper.
  Both courses start on gravel above lava. Only the support below the
  stack differs. On reserveGravel both unsupported trials fell seven
  blocks, touched lava and ended at 2 HP. Both supported trials passed.
  Two invalid staging attempts were repeated. Teardown now drains the
  hazard and leaves the floor until the next dry staging teleport.
  On gravelPair the unsupported trials both dug six blocks on the side
  passage with the shortcut and gravel intact. The supported trials
  both made the direct three-block cut. All four reached the goal at
  20 HP and spent zero ticks in lava, then released the route for 24
  to 40 consecutive ticks. Checked frames at 41.5 to 47.5 s in
  reserveGravel-play and 38 to 49 s and 126 to 130 s in gravelPair-play.
  This isolates the failure mechanism. The raw reserveB branch went
  elsewhere on the control build. On gravelAudit, nav_break, nav_tunnel,
  nav_descend, nav_lava_lip and nav_powder_pit passed on the first try
  at 25.3 to 29.7 fps.

## 2026-12-17 - Count the final rung on arrival

- Investigate. The shaft route spent one block, but PillarTask reported
  zero placements. The arrival branch returned before the next height
  sample. A climb can also gain height without a placement.
- Plan. Count each gain once on contact, including the last one. Report
  accepted clicks separately and check the server before claiming a
  placement.
- Implement. The completion and progress paths share recordRung. The
  pickup_shaft_lip and pickup_shaft_offset gates now require one rung,
  one netherrack use, a stack of 47 down from 48 and a quiet landing.
  Both cases passed twice on reserveStock. The four climbs took 45,
  27, 28 and 28 player ticks from GetToDropTask. All four picked up
  one stem, retained 14 pearls and 20 HP and spent zero ticks in lava.
  The trace ended with 36, 53, 46 and 46 quiet samples.

## 2026-12-17 - Budget both picks before leaving a Nether workbench

- Investigate. From dec15-pick-nine the last stone pick had nine uses.
  stepNine made four sticks, spent two and left a table behind. At
  cp1217-1206-t198 the player had broken both tools and held two sticks
  and one plank. There was a 188 s gap in the fortress search.
- Plan. Before an exploration leg, budget a reachable table or a dry
  placement site, all the handles and the stone for both picks. Leave
  better tools and an existing reserve alone.
- Implement. BeatMinecraftTask requests one batch when a lone stone
  pick is worn or missing. All three raw branches restored the same
  238 explored chunks. batchNine and stowNine each made two picks at
  the first table. The first run later ran out and stalled at a shaft.
  With the cursor changes under test, stowNine finished six minutes
  with two picks, 14 pearls and 337 chunks. From dec15-step-stepA,
  reserveB at cp1217-1429-t553 had made four picks and broken two.
  Three remained, with 14 pearls and no rods. Issue #38 still
  needs coverage when the pack runs low on wood.

## 2026-12-17 - Pick up the table on contact in a full tunnel

- Investigate. On stepNine the route broke a crafting table after the
  recipe and left it behind. The usual collection task did not own the
  drop. Both batchGrid controls walked away under a roof, then discarded
  sand out in the open. The server credited neither table.
- Plan. Require contact, a safe handover, a shortage of timber and a
  designated throwaway. Leave the existing table search policy intact.
- Implement. BeatMinecraftTask can make room without starting a detour.
  In both stowGrid gamer_packed_table trials the server recorded one
  pickup, no table made, one sand dropped and no andesite dropped.
  Both inventories retained 14 pearls. The controls and trials used
  the same 36 occupied slots and a low ceiling. Adjacent bed and birch
  runs passed twice each. The separate craft_slot_refill case still
  dropped a spare plank. This test ends at pickup, before the next dig.

## 2026-12-17 - A real pillar out of a two-block shaft

- Investigate. On dec15-step-batchNine the bot waited under a loose stem.
  In the matching two-block shaft with lava beyond the rim, batchShaftDiag
  chose an adjacent two-block ascent. Neither trial reached the upper
  floor in 688 and 681 client ticks of pickup. Both quiet controls failed too.
- Plan. Separate a pillar at the source from an ascent into the next
  cell, as in Baritone Moves.java:43-51,103-146. Charge the real move,
  including its placement checks. Keep fractional-height steps legal.
- Implement. FastPlanner checks the actual rise against jump height.
  Add four staged cases and reject an unrecognised catalogue command.
  On stowShaft the offset lava pair reached the upper floor after 45
  and 26 ticks from GetToDropTask. Both collected one stem, used one
  block, kept 14 pearls and 20 HP and spent zero ticks in lava.
  All six dry or centred controls passed. Checked the first exit in
  stowShaft-play at 45.5 to 49.5 s. The wall, hazard and steep gates
  passed on batchStep and stowTerrain. Moving pursuit over ridges
  still fails. Survival recovery and a quiet rerun remain separate checks.

## 2026-12-17 - Measuring the pause after a dig

- Investigate. One of 263 completed samples on stepA reported a
  negative mining time (-1146 ms). A cancelled leg could leave a
  finish time behind for a later dig.
- Plan. Keep a single pending sample, measure elapsed time on the
  monotonic clock and discard the sample on cancellation or a new dig.
- Implement. FastNavigator now consumes a sample once, on the next
  leg. Two clean builds resumed dec15-pick-nine with 238 saved chunks
  each. All 124 batchNine samples and all 154 stowNine samples were
  non-negative. Both runs had a median of 21 fps and a median dig
  time of 65 ms. The median waits for the next leg were 183.5 and
  197.5 ms respectively. These include different routes. The change
  corrects the measurement and makes no speed claim.

## 2026-12-17 - Nine uses left in a Nether tunnel

- Investigate. In stepA the third pick broke with two spare sticks
  but too little timber to make a new table. The periodic save
  dec15-pick-nine preserves the previous pick with nine uses left.
- Plan. Compare identical starts with no interventions on resume.
  Measure the absence of the search task across each craft. Check
  inventory and tool use against the archived player and stats.
- Implement. stepNine confirmed the saved player hash. The search
  recovered 238 chunks and finished with 308, retaining every one.
  At 15 to 16 s the table held a single recipe. At 17 to 19 s the route
  went through the station. The player mined it without picking it
  up. By 132 s the new pick had broken. The 198 s save confirms
  140 uses, two broken picks, two spare sticks and no table. The
  player fetched a stem, opened a new table at 318 s and resumed
  the search. Time out of search on the second craft was 187.6 s
  (131.7 to 319.3 s in the tick trace). The video is silent. The run
  ended with 20 HP, 14 pearls and no rods at 22 fps. No new rung.

## 2026-12-17 - Personal grid and packed crafting

- Investigate. A partial batch of sticks used the absolute target
  count as if none were in the inventory. Both split controls and
  both overflow controls failed on sill. In the full table case
  latchCraft discarded the last two sticks twice. In firmA a table
  stayed open for 452.7 s after a pick was ready.
- Plan. Count complete inventory items, round the shortage up to
  whole recipes, check the actual output, and reserve room across
  compatible stacks before moving it. Close the station in the
  child that opened it. Test station choice, cooking and movement.
- Implement. stepCraft passed ten courses, 25.0–30.0 fps. With
  two stacks of 62, 124 became 128 without discarding the sand.
  With two stacks of 63, 126 became 130 using only that slot.
  The packed table kept two spare sticks in sillCraft and stepCraft.
  A separate order for three picks with one in the pack spent six
  cobble and four sticks. From 16 birch logs only, @gamer crafted
  a table, four sticks and a wooden pick, then mined stone. Personal
  grid, table and release were seen at sequences 187, 266 and 320.
  This does not cover manual intervention or sleeping in issue 32.
  foodCamp passed all five station and fuel checks. Count shared
  fuel once and preserve the wood for a missing station. Ignore
  station time for stuck detection. The timer contract also covers
  a connection already 225 s old.

## 2026-12-17 - A surviving search after the lava loss

- Investigate. Both raw runs started from dec15-step-latchA at
  (472.48, 27, 243.50) with 14 pearls and no pick. The checkpoint
  lineage includes earlier assistance. In sillA the player killed
  an enderman, lost ground at X 474.31 and died in lava. The save
  after respawn had no pearls. The last grounded contact was at
  X 474.12. A flat ledge test with an explicit stop lost support
  twice. Two more controls without that stop kept the dead target.
- Plan. Separate the edge and target lifetime tests from survival.
  Record use of the personal grid and the history of completed
  chunk scans. A different route cannot prove what changed a fight.
- Implement. stepA on the clean 14887950e71e build went west.
  The first 96 s snapshot contained a new stone pick, two sticks,
  both portals and 90 remembered chunks. The end save at
  (272.50, 36, 157.30) has 405 remembered chunks, 14 pearls,
  19.69 HP and no rods. Four picks crafted, three broken. After
  the third broke the player spent over three minutes getting
  back to a table. Keep dec15-pick-nine to test reserve tools.
  The last fight used a sword and then an axe. The player killed
  one enderman and lived. The 18,127 end ticks include a low of
  8.62 HP and no lava. Silent frames sampled at 843.5–861.0 s.
  Median 22 fps against 14 for sillA. No timing comparison.
  All 35 samples showed different positions. Overall FAIL for
  lack of any new objective. Next check restoration and the
  controlled ledge and goal tests.

## 2026-12-17 - Keep the way back under a finished roof

- Investigate. The enderman hunt gave mob defence a free chase when
  knocked off the centre cell of a low roof. In firmMixed one death
  followed the switch at 132 s. A retry and five instrumented runs
  with the same post passed. None reproduced the original event.
- Plan. Measure the switch with an explicit 0.58 block displacement
  after the first attack in mob_endermen_return. Require a clear
  return under a finished roof. Keep the corner and pillar courses.
- Implement. Let the shelter retain the fight on a clear last step
  under cover. Keep the hold and return states separate. A crowded
  strike can use an axe and requires the intended target under the
  crosshair. The adjacent post uses the placement face the builder
  would accept. Keep the first drop from interrupting an active fight.
  The displaced control passed 3/5. Two chases lasted 52 ticks each.
  In sillReturn all five trials gave two credited kills, zero damage
  and no chase or retreat at 25.2 to 29.1 FPS. The trace still showed
  54 to 60 ticks to resume the hold. The silent recording shows the
  first strike at 65.5 s, the incorrect arrival message at 66.5 s and
  the resumed strike at 69.5 s. Return latency remains open.
  A separate survival loss in sillA followed an exposed fight over
  lava. The server credited the kill before the player died.

## 2026-12-17 - Measure the lost shelter and the missing sticks

- Investigate. In firmMixed the handoff from the approach under
  the roof to mob defence was visible between 131.83 and 132.00 s.
  The first post-edge trial ended in death. Its retry and five later
  repeats succeeded. In latchA the second table left two sticks on
  the floor at 470.125, 21, 105.125.
- Plan. Keep those courses. Add a separate return trial with a known
  displacement during the first engagement and a table with all
  36 slots occupied, four sticks and a disposable sand stack.
- Implement. In latchReturn the server moved the player from X 0.5
  to -0.08 under the same roof. Two trials out of five gave the chase
  52 ticks each and took 4.8 and 3.8 damage. The first handoff was
  between trace rows 493 and 498. Three returned without a chase but
  took 56, 56 and 57 ticks. In latchCraft nine of ten gates passed.
  Both attempts at the new gate lost the spare sticks and kept the
  sand. At 28.5 s the pick appeared, at 30 s the recipe began again
  and at 31 s the sticks fell in front of the table.

## 2026-12-17 - Keep the tool and the material in a confined mine

- Investigate. Both gateMine chamber runs dropped and picked up sand
  repeatedly. Each lost the use of the spare wooden pick during disposal.
  Both worn controls broke the first pick. Both archTools iron runs
  made a stone pick despite mining all five blocks with iron.
- Plan. Defer optional pack clearing during work. Equip the chosen
  slot, allow a nearby replacement before the tool wears out and
  release the attack key when a GUI closes with a long cooldown.
- Implement. Three single-client courses track server scores. In
  latchCraft all three mined five coal ore with zero sand drops,
  sand pickups or wooden pick drops. The worn case crafted one pick,
  broke none and rejected no ore. The iron case used iron five times
  with no craft. These cases also passed in roomTools and spanTools.
  Nine judgement tests passed. Long trips without a spare table and
  retaining two sticks after taking a result from a full pack remain open.

## 2026-12-17 - Score a resumed survival run against its starting kit

- Investigate. firmA skipped the checkpoint for a replacement table
  at 442 s but still reported PASS. The player then stood still for
  452.7 s with the GUI open.
- Plan. Use the same filter for default credit, checkpoint creation and
  the time of the last advance. A requested lower rung can be tested
  explicitly. A pearl and a blaze rod are independent ingredients.
- Implement. In latchA from dec15-tunnel-pick the table at 257.2 s
  earned no new rung. The run failed at 26 FPS despite 39 responsive
  position samples and no deaths. Two pickaxes were crafted, three
  broke, and the final save still had 14 pearls and no rods. Unit
  tests cover explicit crafts, consumed wood and both ingredient orders.

## 2026-12-17 - Stage a build for one isolated tester

- Investigate. The capped single-client stand uses a separate read-only
  mods volume. The normal deployment recreates Compose clients.
- Plan. Keep all freshness checks and let the caller mount the verified
  files before starting its client.
- Implement. Added `sh deploy/deploy_jar.sh --stage-only`. The test
  rejects extra arguments and a failed nested check, then replaces an
  old mod and preserves its neighbour without invoking Docker. Runner
  tests passed 197 with one skip. The remapped latch build 84e1aa611479
  passed the nested JAR comparison. The only running tester loaded the
  same file from the isolated volume and joined at 25 FPS.

## 2026-12-17 - Keep both attempts when a gate fails

- Investigate. The first firmMixed mob_endermen_post_edge run died at
  28.3 FPS with one roof target. The 29.5 FPS retry hit both under cover
  with no damage. The old summary reported a pass and the retry replaced
  the first timeline. The recording still shows the change to Mob Defense
  at 132.36 s and the player leaving the roof at 134.64 s.
- Plan. Keep each attempt in a separate directory and require the first
  valid gate measurement to stand. Keep invalid retries separate.
- Implement. Mark a failed gate followed by a pass as flaky. Store both
  verdicts and reserve trace paths exclusively even if Windows reports
  the same timestamp twice. Runner tests passed 196 with one skip,
  including a frozen clock and three attempts with different timelines.
  The cause of the combat handoff is still under investigation.

## 2026-12-17 - Collect wood with all 36 slots occupied

- Investigate. spanA mined 14 stems and picked up none. The empty
  cursor counted as an empty inventory slot. The stack comparison also
  rejected exact fits and treated stacks with different components as
  interchangeable. Two packed controls at 29.1 and 29.5 FPS picked up
  zero logs. The 63 to 64 control worked through vanilla pickup.
- Plan. Count actual slots and check stack components and remaining
  capacity. A loose stack can be split. Record the inventory and the
  server counters for pickups and discarded items on both courses.
- Implement. roomTools at 30 FPS picked up one log for one sand. The
  63 to 64 case kept the sand. Both kept every andesite stack and 14
  pearls. From dec15-span-stem, roomA picked up six stems, crafted
  four planks, one table and a stone pick. The save dec15-room-pick
  holds 14 pearls at 20 HP and food 18. Later the player fell into
  lava at the start of another chunk and lost the pearls. The bridge
  arrival test tracks that failure separately.

## 2026-12-17 - Reach a gateway beyond the loaded End chunks

- Investigate. In end_gateway_search the client saw the active exit
  and void air at the server gateway. The previous task returned to
  the fountain, spent no pearl and rolled the credits. A second attempt
  never reached dry staging. Only the first measured the task.
- Plan. Remember the active exit in this world. Check the twenty possible
  sites from EnderDragonFight as chunks load. Keep the scanner available
  for gateways outside the ring. Require a real block and a clear throw.
- Implement. Both span runs reached the outer pad in 40.52 and 41.25 s.
  Both failed the approach check. The polls missed the last six blocks.
  Log consecutive client ticks to separate files per trial and reject gaps.
  With room, tick 799 showed X 90.773, Y 75.252, Z 0.849. The server
  check at 41.78 s found the player at X 840.46, Y 90, Z 8.52 with one
  pearl spent and no deaths. Search passed once at 25.8 FPS. Direct
  transit, ship collection and walking also passed at 30, 30 and 29.3
  FPS. The ship frame emptied and the display frame stayed intact. All
  four courses used a prepared End. Survival still needs the stronghold,
  dragon and a ship. The runner ran 187 tests with one skip.

## 2026-12-17 - Read the task list on the client thread

- Investigate. The hillB poll before t=464 s printed an error in place
  of the transition to food. The old bridge iterated a mutable task
  list on the caller thread while the game rebuilt it.
- Plan. Read the current chain once on the same thread that owns it.
  Keep an empty chain distinct from a missing snapshot.
- Implement. Preserve the task descriptions and their ordering on
  getTaskChainString. spanA recorded 37 responsive polls and 24 task
  lines, including the inventory and rescue transitions, with no
  unavailable snapshots. The runner log only prints changed chains.

## 2026-12-17 - Read health and terrain selection from the flushed player

- Investigate. The old metadata for death336-1217-0331-t322 said 20 HP.
  The saved player was falling at Y 32.83 with 12.33 HP and 296 fire ticks.
- Plan. Select the region files after the flush. Verify that the player in
  the archive still fits the selection. Report the archived health and fire
  ticks for both new and old saves.
- Implement. spanA reported X 413.7 before the save. The flushed origin
  and dec15-span-traverse both read X 416.34, Y 41, Z 73.50. The 69 MB
  archive took 10.4 s, retained 14 pearls, both portals and 20 HP. Listing
  the older save now shows 12.33 HP and 296 ticks. Tests include missing
  player data, retention of the previous backup and legacy metadata.
  The runner passed 179 tests with one skip.

## 2026-12-17 - Separate invalid arena retries from the measured course

- Investigate. In archGateSearch the client reached credits instead of the
  gateway at 29.1 fps. The retry got a successful teleport reply but remained
  at the exit. Its dry staging error replaced the measured failure.
- Plan. Keep a qualification failure apart from the first gate verdict.
- Implement. Mark an unfinished staging attempt invalid. Preserve the first
  failure, criteria and frame rate on a disqualified retry, include that
  retry in the JSON and label it separately in the summary. Tests cover a
  failed join, declined logout, invalid retry and a valid second attempt.
  The runner passed 179 tests with one skip.

[Earlier Nether and End travel](archive/17-12-2026-nether-and-end-approaches.md)
