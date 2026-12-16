# Progress

## 2026-12-16 - Walk into a Nether portal from above

- Investigate. From dec15-step-hillB the closest scanned portal block
  was at Y=40. The feet belonged at Y=38. In hillC the exact mismatch
  cancelled 22 routes in 109 seconds. At 642 seconds the player was
  still on the terrace. A later fall cost the nine pearls.
- Plan. Resolve the lowest supported opening in each loaded column,
  give Tungsten all usable entrances and keep the requested dimension.
  Restore the same raw player for 14 minutes each way.
- Implement. In foodA the player left the Nether at 77-83 s and
  returned at 516-524 s with nine pearls and 18 berries. Server saves
  at 604 and 688 s showed ten and eleven pearls. The end save recorded
  two more endermen and two more pearl pickups, no new death, 20 HP
  and 17 hunger. The server recorded 294 tenths of damage across the
  run. The two gap falls on the food trip remain a navigation defect.
  Whole-run goal cancellations fell from 133 to 11. The two builds
  also differ in food and hunting code. Median FPS was 17 and 22.
  This comparison demonstrates the crossing and makes no speed claim.

## 2026-12-16 - Save survival inventory gains

- Investigate. A nine-minute run gained three pearls without a new
  ladder item. The next run lost the stack in a fall. The end save
  alone does not preserve the point where a valuable item was obtained.
- Plan. Keep raw player data and the existing four-save ring. Check
  inventory, health and the server death counter before saving a gain.
  Skip a second save when the same poll saved a rung. A refused save
  leaves the previous snapshot and peak intact.
- Implement. Optional `--checkpoint-objectives` in gamer_smoke.py.
  On foodA from dec15-step-hillB, cp1216-2245-t301 was periodic.
  cp1216-2245-t604 and cp1216-2245-t688 recorded ten and eleven pearls.
  Offline player data agreed. All 10,025 and 10,027 region entries
  decoded. The server death count stayed at 3,327. The runner tests
  cover failed saves, missing counts, death and rotation. Leave this
  option off in paired speed trials.

## 2026-12-16 - Finish a bridge after the hotbar empties

- Investigate. On dec15-step-threeNearC the control started with 128
  cobblestone in the backpack. FastPlanner counted those blocks. The
  movement queue rejected its first traverse at x=144 on 289 occasions
  without asking the equip hook for a stack.
- Plan. Share the scaffold predicate, inventory bounds and hand check
  between planning and execution. Keep the player crouched while waiting
  for a slot swap. Use a six-block gap with just two blocks in the hotbar
  to distinguish building from jumping across a partial bridge.
- Implement. The clean 1.21.11 JAR e700620ffcfd differs from the control
  0bd80c5157a0 in six Tungsten classes. Both controls stopped at 2/6 for
  the rest of the 120 s course, at 25.7 and 24.9 FPS. Both new runs paved
  6/6 without damage, reaching the goal in 14.3 and 14.4 s at 27.7 and
  24.7 FPS. The server and inventory agreed on six spent, 58 left.
  All nine adjacent navigation checks passed. Three protected pillars
  retained both reserved blocks. Three unprotected controls spent both.
- Survival. The same saved player reached the Overworld at the 118 s
  poll with all five pearls. Zero first-step refusals at the bridge,
  five successful restocks, one later diagonal refusal elsewhere.
  One hit cost 4.9 HP at the portal. The end save has 20 HP and 20 hunger.
  The control ended on the bridge at 11 hunger. Median 8 and 9 FPS rule
  out a speed comparison. The observations lasted three and five minutes,
  respectively. The flat tests above used the same time limit.

## 2026-12-16 - Explicit protection across behaviour updates

- Investigate. The mainline fix in 6e63f196 had a compile check. The live
  result belonged to the 0.66 backport. The separate Tungsten deny zones
  do not exercise the behaviour stack.
- Plan. Add an explicit area in memory on an idle flat client. Probe both
  Tungsten hooks and both behaviour predicates at three distinct cells.
- Implement. On the clean 1.21.11 build e700620ffcfd, both checks denied
  the explicit cell through push, temporary place, temporary break and pop.
  The second cell followed only the temporary predicates. The third stayed
  open. Restoring the original list returned all checks to their initial
  state. No world edits were needed. Run explicit_area_test.py as described
  in its header.

## 2026-12-16 - Count supplies between observations

- Investigate. The six-minute threeNearA observation from death341-1216-1630-t321
  began with three pearls. It ended with five and no new ladder item. The
  ladder failed, as designed. The end save also holds five pearls at 20 HP.
- Plan. Compare observed stacks before task dispatch and just before logout.
  Keep the ladder verdict independent.
- Implement. Print each changed item and the signed difference. A missing
  snapshot reports unavailable. Replaying the original observations gives
  ender_pearl 3 -> 5 (+2). The runner suite ran 123 tests with one skip.

## 2026-12-16 - Keeping a usable checkpoint during a slow flush

- Investigate. Restoring dec15-pre-shelterW regenerated spawn at 96, -32.
  Its region was absent and the Nether save before it had no Overworld
  regions at all. The server watchdog fired during the first flush. Its
  main thread waited on a future while the I/O worker was in pwrite.
  The old save path removed the prior checkpoint before issuing the flush.
- Plan. Keep small dimensions together, plus known portal regions in larger
  worlds. Stage the archive and metadata before replacing a checkpoint.
  Re-enable saving even when RCON times out.
- Implement. With the same player and the 60 s watchdog unchanged, the
  temporary bench override SYNC_CHUNK_WRITES=false and an explicit
  save-all flush completed a 60 MiB checkpoint in 33.6 s. The player
  SHA-256 matched. All 9,439 region entries decompressed, including
  the regenerated spawn area. The deployment default is unchanged.
  The folder used 4,372 MiB before the new save, below the 15 GiB cap.
  Runner tests ran 120 cases with one skip, including flush, copy and
  rename failures, an incomplete archive and rollback of the end save.

## 2026-12-16 - Detecting a reconnect between survival polls

- Investigate. The shelterR client timed out at 07:37:44 UTC and rejoined
  at 07:38:01. Its 54.9 s periodic save has both portal positions, but
  logout cleared them and the end save has neither. The old PASS cannot
  establish uninterrupted play. Both saves still have two pearls.
- Plan. Check the server's own join messages since task activation. Exclude
  the initial login, chat, other players and the deliberate logout.
- Implement. An intervening join invalidates the run before overwriting
  the end save. Two real Docker log windows around the 12:09:22 login
  detected the join only when it was inside the window. Both include
  logout. Runner tests ran 111 cases with one skip.

## 2026-12-16 - Keeping the Nether crossing raw

- Investigate. The smokerH log showed a raw restore followed by automatic
  healing and fire resistance on entry. The old nether-fresh save records
  the intervention. A starting pearl also hid later gains on the ladder.
- Plan. Separate raw transitions from the assisted drill. Count each
  inventory slot once and distinguish unavailable quantities from zero.
- Implement. Raw entry now saves nether-raw without issuing mob or effect
  commands. Logout saves use the offline dimension when RCON has no player.
  The runner and the shelter test share a slot validator. Runner tests ran
  109 cases with one skip. Replaying the inventory summary on 85 saved
  inventory lists matched their stack totals and objective counts, including
  30 with objective items. A live crossing still needs observation. The
  client failed the start gate at 4 FPS in shelterV. The save after logout
  still holds two pearls, one raw porkchop and a stone sword at 20 HP.

## 2026-12-16 - Keeping table transactions out of the movement loop

- Investigate. shelterT from dec15-step-shelterR reported one position
  and 31 mining timeouts in eight minutes. tableT.png showed the table
  open with one cobblestone in the grid. The expired craft timer selected
  a wander every tick. A stale mining target also kept requesting tool
  swaps under the open handler.
- Plan. Collect matching table output first. Keep partial grids and
  cursor moves with manual crafting. Only request a recipe on an empty
  grid and leave tool selection to the open screen.
- Implement. shelterU from the same save had to wait for dawn. It made
  the sword, got out and found food. The saved inventory has a stone
  sword, a raw porkchop, two pearls and 20 HP. Median 8 FPS, no timing
  comparison. After the tool change the clean build 824c50b3df0a passed
  4/4 including craft_overhead_table with intact walls, stone pickaxe,
  full inventory and mining. Runner tests ran 105 cases with one skip.
  The original 1 GiB server hit its watchdog during restore in shelterS.
  The next two restores used 3 GiB and retained the same data volume.

## 2026-12-16 - Building cover in the open

- Investigate. shelterR resumed death384-1216-0816-t312 with two pearls.
  It survived a lava entry near (159,31,95) while pursuing a target 33
  blocks away. After using four cooked porkchops it returned through
  the portal. dec15-step-shelterR retains 20 HP and two pearls. Median
  11 FPS precludes a speed claim. In rangeB two open-field shelter
  trials took 11.3 and 15.5 damage, including a death.
- Plan. Recheck the pursuit filter after teleportation. Require sight
  for distant targets and approach within shelter-search range. During
  regeneration prepare cover before provoking. On open ground attach a
  roof to a side post with twelve available blocks.
- Implement. Clean build c0ae033d3108. postB and postAudit verified the
  full 3 by 3 roof and post, two server kills and no damage in both
  runs at 16.7 and 19.8 FPS. Original shelter passed at 22.8 FPS.
  postAudit 9/9 including pigs, both hidden targets and all roof types.
  The eight-block canopy still cost 15.1 and 7.6 HP. In postCanopy.mp4
  the sampled frames at 38-41 s show an exposed head over the edge
  while the crosshair points into the pillar. The bot left at 42 s.

## 2026-12-16 - Replanning from the supported edge

- Investigate. In shelterQ at 358.8 s the walker refused the route.
  The approach continued into lava at 360.8 s. On nav_lava_descent
  the centre stopped at X=13.225 over lava while the box rested on
  X=12. A new search used the unsupported centre. On nav_bridge
  two backplaces led to a five-cell jump from rest and 11 or 13 freezes.
- Plan. Cancel the remaining handoff on refusal, check alignment,
  restart from the supporting cell and finish that step before turning.
  Price long jumps from rest against continuing the bridge.
- Implement. Clean 1.21.11 build, staged SHA-256 prefix 311ea16bcb81.
  The intermediate build passed nav_gaps and nav_lava_bridge twice
  each but still stalled on the descent at 14 FPS. After correcting
  the restart, footB passed 8/8 on one client. Descent took 16.2 and
  15.2 s, bridge 13.4 and 13.8 s, with zero freezes. Lava step and
  bend passed twice each. Bend FPS drift precludes a speed comparison.
  Survival verification starts at death384-1216-0816-t312.

## 2026-12-16 - Shelter sight lines and suspended cover

- Investigate. On dec15-step-shelterM the closest pillar was blind.
  The closed arena caught two deaths with a similar curtain. A moving
  enderman also left the angle of the planned alcove during healing.
  Counting remaining entities mistook a disappearance for a kill.
- Plan. Check visibility at the proposed eye position, project the
  sight line through an excavatable side block and build down from
  existing overhead support when there is enough material.
- Implement. EndermanShelterTask uses the placement queue to extend
  the canopy, checking the support, the material budget and the floor.
  The arena now retains its rim through cleanup and requires server
  kill credit. On awningB both endermen died under a complete nine-block
  roof, zero damage at 24.6 FPS. Both alcoves, low roof and separate
  floor passed. The open pillar passed on retry. With only eight blocks
  the bot left the blind cell empty twice but killed one of two both
  times. This remains open. An armour-based change to the health
  threshold failed to improve that case and was removed.
- Replay. shelterQ (view 6, simulation 5) saved death384-1216-0816-t312
  in the Nether with two pearls, 20 HP and four cooked porkchops.
  The player then burned after entering lava at (189,32,83).
  Median 5 FPS. Not an acceptance pass. Runner tests 104 passed,
  one skipped. No release.

## 2026-12-16 - Walking down a bank above lava

- Investigate. On dec15-step-shelterM, shelterO showed 2/14 pearls
  before the player went into lava at (189,31,81). The 10 FPS run
  died. The isolated nav_lava_descent course exposed an earlier
  failure. Twice the walker stopped at X=8.35, 9.7 blocks short, with
  12 freeze windows. Skipping the last level cell sent a sloping
  segment through the solid platform and detected lava beneath it.
- Plan. Keep that cell when the shortcut is unsafe and complete a
  hazardous descent before turning or accelerating through the step.
- Implement. BlockPathWalker now checks lower shortcuts and retains
  the landing over a lethal runout. Clean 1.21.11 build, only this
  class changed from the shelter candidate. descentB passed 7/7
  (descent, bend, step, ascent, lane, bridge and steep). Goal sampled
  at 7.6 s, distance 0.5, 20 HP, no lava or freezes at 24 FPS.
  Runner tests: 104 passed, one skipped. Survival replay pending.

## 2026-12-16 - Stair arrival and planned bridge supports

- Investigate. shelterL reached the final stair at (152,59,116) but
  turned back to the lower waypoint twice, walked over the edge during
  a turn and died. The reversed stair arena also passed on control.
  After correcting arrival and alignment, nav_lava_bridge stalled
  twice with two cells paved. The queued four-step build rejected its
  own future floor because the world still showed lava below.
- Plan. Accept the final stand when already supported on it. Wait for
  alignment except at near-zero bearing. Pass explicit planned supports
  to the build queue and check them again as each step becomes current.
- Implement. The recorded crossing took 14.7 s at 27.2 FPS. The queue
  accepted the four remaining steps at 00:18:15 UTC and completed
  them at 00:18:18. Six server-verified supports, no lava or damage.
  All six courses passed including the ordinary bridge, reverse ascent,
  bend, lava and sealed step. Runner tests passed with one skip in 104.
  Raw dec15-step-shelterJ replay shelterM survived 374 s at 14 FPS
  with no new pearls, ending on a pillar at (175,38,80). The nearest
  enderman in the end save was 9.7 blocks away behind warped wart.

## 2026-12-16 - Backplacing from an isolated pillar

- Investigate. Raw dec15-step-shelterJ replay shelterK fell off the
  pillar at (152,36,121) after starting a bridge. On nav_lava_bridge
  the b71c93b0 walker twice waited for the player to stand back on the
  source while already hanging over the destination. Both attempts
  finished 10.8 blocks short with 11 freezes.
- Plan. Keep the placer in control while the bounding box still rests
  on the source. Stop moving backwards once the side face is exposed.
  Check each gap column before planning a jump.
- Implement. The placement change alone paved two cells, then the
  planner repeatedly selected a five-block jump across lava. Both
  attempts entered lava. After excluding lethal parkour columns the
  recorded crossing took 16.3 s (27 FPS), followed by 14.1 and 14.5 s
  (28.8 and 29.8 FPS). Both repeats verified all six cobblestone cells
  server-side and 58 of 64 blocks left. All three kept 20 HP and zero
  lava entries. nav_bridge, nav_lava_bend and nav_lava passed as well.
  Runner tests passed with one skip in 104.
- Earlier audit on b71c93b0. Three further nav_steep passes at 28.7
  to 30 FPS. The recorded lava lake cast lit at 99.6 s with no deaths
  at 27.8 FPS and showed the Nether transition.

## 2026-12-16 - Reaching a smoker from an icy pool

- Investigate. foodD showed three stuck pillar attempts at Y=71 with
  the smoker already open. smokerG showed a separate problem earlier
  in the approach. At (699,55,698) the bot bobbed twice for 101 ticks
  with no placement. The checkpoint has air above and water below.
- Plan. Release the approach on screen open, including only a pillar
  started by that approach. Swim from deep water at the surface while
  preserving the option to build from shallow water over a floor.
- Implement. On cp1215-1622-t319, smokerG opened the smoker during
  approach at 21:24:13 UTC. The video at 38 to 50 s shows the interface
  steady, with no further stuck pillars. Cooked pork rose from four to
  nine. Median FPS was seven. After the water change, smokerH without
  recording took the swim branch at 21:43:16, opened the smoker during
  approach at 21:43:42, logged zero stuck pillars and carried nine
  cooked pork into the Nether. Median FPS was 12. Neither replay is
  acceptance evidence. The harness healed on Nether entry and the
  second run made no new ladder progress.
- Audit. The first nav_steep attempt fell at X=9.62 and invalidated
  the run. After recreating the client with the same verified JAR,
  the full nav suite passed 22/22 without retries, including a grounded
  one-block ascent in source water. The smoker, iron smelting and coal
  courses passed at 29.2, 29.8 and 29.2 FPS. The lava lake portal lit
  in 87.3 s with zero deaths at 27.9 FPS.
  Raw Nether replay shelterJ after the canopy fix took no damage but
  reached different terrain and gained no pearls in 253 s (15 FPS).

## 2026-12-15 - Walking a bend over lava

- Investigate. The shelterI replay of cp1215-2232-t315 jumped sideways
  off a warped wart canopy at 1:49 and died at 2:04. From rest the
  velocity-only landing check accepted any direction. The stale route
  remained above the swimmer.
- Plan. Check support on both sides of the intended four-block carry
  before optional hops. Keep ascent and liquid inputs separate. Discard
  a route entirely above a player in lava. Exercise the walker explicitly
  because the queue otherwise takes the whole synthetic bend.
- Implement. The old walker cleared the artificial course twice. The
  first guard alone exposed an early waypoint skip, stopping at X=13.42
  on both attempts. Finish the current edge when the shortcut would
  cross a lethal column. With that change alone in BlockPathWalker,
  nav_lava_bend passed in 7.5 and 6.9 s (25 and 29 FPS), 51 ticks of
  withheld hops each, minimum HP 20 and no lava entries. nav_lava_step
  and nav_lava also passed. The arena verifies the mechanism, not the
  outcome of another natural encounter.

## 2026-12-15 - Endermen on another floor

- Investigate. In shelterG the fallback chase dug towards an enderman
  overhead. After rejecting that target, shelterH waited at (111,42,112)
  for over five minutes. Nearby nylium exhausted the scanner result cap.
- Plan. Search loaded spawning ground 24 to 32 blocks away. Keep one
  candidate per 8 by 8 area and let the pathfinder select the destination.
  Give the bot time to watch after arrival.
- Implement. Ignore hidden targets on other floors and reset progress
  when nearest-goal search replaces its placeholder. On the separate
  floor course with 81 nearby nylium blocks, floorB replanned seven
  times. In floorC the bot reached X=26.92 by 4.7 s, held X=27.05 at
  8.9 s, left the ceiling intact and recorded no navigation stalls
  (25.3 FPS). Iron smelting, protected smoker and coal mining passed.
  Raw cp1215-2232-t315 replay shelterI acquired a target within 50 s
  but died in lava after a hop off the canopy. Survival remains open.

## 2026-12-15 — A recess in the Nether wall

- Investigate. On the reduced 640 by 360 client, the dec15-step-foodD
  replay reached the natural roof with no deaths at 11 FPS median.
  The bot kept moving between adjacent sites at Y=39 while the angry
  enderman with 11.97 HP was at Y=49 to 51. A raw resume from the
  resulting dec15-step-shelterE with visibility checks reached two pearls
  but died at 172 seconds on the upper floor. The terrain there had
  neither a suitable pillar site nor a ready roof.
- Plan. Use sight lines to distinguish floors. Keep nearby attackers in
  consideration when they move behind the entrance. Check for a wall
  that can safely be opened into a two-deep recess. Preserve the floor
  and ceiling and apply break restrictions to each cut.
- Implement. The first recorded recess trial lost sight of both targets
  and took 7.6 damage outside. In a later retry the player continued
  walking after collection and fell out of the arena. Cancel the route
  when its item disappears. The stair and pillar variants of
  drop_ledge_test.py both collected the iron in under ten seconds.
  Recorded mob_endermen_alcove passed at 24.1 FPS with two targets
  attacked from cover, intact roof, zero damage and one pearl held.
  A separate ordered run passed shelter, low roof and alcove at 28.3,
  28.9 and 28.7 FPS. The pillar fight cost 11.3 HP. Both roof fights
  cost zero on both counters and ended with zero and two pearls
  respectively. These arena results do not establish survival success.

## 2026-12-15 — Endermen under a low ceiling

- Investigate. In dec15-step-foodD the player chased endermen in a low
  Nether tunnel and died. The server score rose from nine to ten. The
  terrain near (125, 39, 131) allowed a low shelter but no three-block
  pillar. In the first arena trial the player left shelter for a drop
  while another enderman was still alive.
- Plan. Look for an existing two-block gap beneath a solid 3 by 3 roof
  when there is no pillar site. Check the floor and line of sight.
  Keep the player in cover while fighting. Check both arena types in
  sequence to catch a cached base surviving the removal of its pillar.
- Implement. Track distinct targets attacked from cover. Count pearls
  separately from inventory slots at judgement. The earlier roofC film
  shows two targets and zero damage. Its final pearl count is unknown.
  Player NBT writes did not establish the intended starting health.
  Apply damage before spawning, verify 10 HP, then reset both damage
  counters including the defence chain's previous health sample.
  On a fresh client roofF killed both targets with zero damage on both
  counters and one pearl in inventory. At 13.5 FPS this trial was below
  the comparison floor. An earlier open arena trial left the arena
  while foraging and was invalid. Require both damage counters to agree.
  The runner tests passed with one skip out of 104. A recorded replay
  from dec15-step-foodD warmed to 14 FPS but fell to a median of 4.
  It did not engage from a low roof and is invalid for comparison.
  Repeatability and the Nether replay remain open.

## 2026-12-15 ? A disconnect during the Nether save

- Investigate. From cp1215-1622-t319 the player reached nine cooked
  porkchops at 219 seconds and returned through the portal. The harness
  healed the player and removed nearby hostiles on entry. The save took
  65.8 seconds and the server watchdog terminated the server. With RCON
  unavailable the previous score of nine was read as zero and logged
  as a death. Both saved players had 20 HP, nine cooked porkchops and
  one pearl. All 5,292 region entries in each Nether save decompressed.
  The subsequent run from dec15-step-foodD did die to an enderman.
  The server score rose to ten and the client reported one death.
- Plan. Keep each death count across gaps. Detect increases independently
  and distinguish a new scoreboard from a failed read.
- Implement. Mark watchdog shutdowns invalid after saving the recording.
  The check matched the actual Docker log. The 99 runner tests included
  one platform skip. The watchdog itself still needs investigation.

## 2026-12-15 ? Cooking after the return from the Nether

- Investigate. At cp1215-1622-t319 the bot had four cooked porkchops
  and five raw ones. The smelting task protected the old smoker. Its
  recipe still sent a miner after that block. The miner rejected it
  and wandered. The replay still had five raw porkchops after 189 s
  and was invalid at 5 FPS. A first candidate replay never started
  at 9 FPS. Both restores used the bench's usual safety settings.
- Plan. Select opportunistic mining targets with the miner's own
  eligibility checks. Keep the extended range only for the same
  eligible target. Reproduce the conflict with a distant smoker, a
  pickaxe and enough material to craft locally. The ordinary furnace
  recipe already disables opportunistic mining and passed on both jars.
- Implement. On cook_protected_smoker the original jar kept its furnace
  and produced zero cooked porkchops in 120 seconds at 15.8 FPS. The
  automatic retry was interrupted during a jar change. Only the first
  completed control counts. With ResourceTask changed, the furnace was
  consumed and three porkchops were cooked at 12.7 FPS. The distant
  smoker survived both runs. No speed comparison. Smelt_iron, craft_table
  and mine_stone passed at 22.3, 25.0 and 16.0 FPS.
- Follow-up. On repeat, the smoker was lit at 00:20 but the bot left
  for coal and collected no cooked meat (14.9 FPS). A retry passed at
  5.5 FPS. The meat command cooks loaded inputs only. In this mode
  the fuel check ignored fuel in the slot until the burn timer updated.
  The same expression occurs in both furnace tasks. The survival
  priority task uses the full batch mode.
- Fuel fix. Subtract the supplied fuel after selecting the batch size.
  All ten SmeltFuelContract checks passed. The clean 1.21.11 build
  cooked all three porkchops at 10.5 FPS and produced an iron ingot at
  11.0 FPS. Both are inventory results only. The attempted refresh
  failed. The blast furnace shares the calculation but has no live
  result yet. Runner tests passed with one skip out of 95. Survival
  confirmation is still outstanding.

## 2026-12-15 — Native elytra travel

- Investigate. PR 35 supplied an agent flight controller and a Tungsten
  trajectory solver. Ordinary GetToBlockTask requests never selected them.
- Plan. Let long Overworld block goals own an open-air flight leg, keeping
  the original ground destination. Check wings and rockets before take-off
  and while flying. Leave explicit flights alone.
- Implement. On a flat server with an elytra and rockets, the recorded
  `@goto 500 -60 0` used three rockets and finished at (500.785, -60, 0.299)
  with 21.2 FPS and pdLegacy=0. The repeat also reached the target block.
  Five rockets, four durability or an equipped iron chestplate each kept
  the player walking. Stopping while gliding landed the player at 20 HP
  with the task inactive and no further movement over 12 seconds.
  The explicit 500-block course landed 4.6 blocks off target. Six rings
  cleared with a maximum offset of 2.1 blocks. The repeat and rings ran at
  12.0 and 12.3 FPS, below the speed comparison floor. The attempted client
  refresh failed and the deployed jar hash remained unchanged.

## 2026-12-15 — A Nether step over lava

- Investigate. On rung-ender, the walker kept rejecting the ascent from
  (43, 53, 142). The first sample in column x=44 was inside a solid block.
  The downward scan skipped that support and saw lava at y=49. A recording
  showed the same route appearing and disappearing for minutes. That first
  run was invalid at 5 FPS.
- Plan. Use the actual support height for a full cube at the destination of
  an ascent. Retain the corner checks and the check on the support itself.
- Implement. Two clean builds differed only in RouteHazards among 2,095
  class files. On cp1215-1532-t321 the recorded control stayed in one spot
  for all six polls (19 FPS median). With the change, six polls gave six
  positions (10 FPS median). At 27 seconds the player was nine blocks east.
  It reached the hunt, then returned through a portal for food. Both runs
  had zero deaths and failed the inventory ladder. No speed claim.
  nav_lava_step and nav_lava passed in 7.7 and 8.6 seconds with no lava
  entries, falls or damage. The next survival checkpoint is dec15-step-candidate.

## 2026-12-15 — Nether checkpoint integrity

- Investigate. A light Nether restore regenerated Overworld spawn in 294 seconds.
  The old RCON wait expired at 240 seconds. A missing first dimension sample then
  let a mid-tunnel poll trigger entry healing and replace nether-fresh. The original
  inventory summary also stored text between item IDs instead of the IDs.
- Plan. Verify the saved dimension, require an observed crossing and test both
  missing polls and nested item components.
- Implement. The restore waits up to 900 seconds while the server is running.
  The inventory reader counts outer stacks only. An unknown first dimension no
  longer counts as Overworld. The control resumed at (43.7, 53, 142.5) with
  470 items and correctly suppressed a second entry save. The clean entry was
  reconstructed from repro-nether-arrival-gold, with 47 matching world files.
  The Windows runner suite passed 94 tests and skipped one POSIX test.

[Earlier navigation and Full59 work](archive/16-12-2026-navigation-and-full59.md)
