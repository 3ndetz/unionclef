# Progress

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

## 2026-12-17 - Enter an active End portal on request

- Investigate. The lowercase command was a syntax error. Excluded it
  and made that error visible to the runner. With the valid @goto END,
  both 45 s cornerPortalUpper trials remained in the Overworld at 29.3
  and 29.7 fps. The dimension task had no End route.
- Plan. Route to any loaded active surface. Bind permission to the
  selected goal, its tiles and the current world. A point goal beyond the
  portal must still go round. Measure the actual dimension on the server.
- Implement. Share EnterEndPortalTask with @gamer. On the prepared 3 by 3
  portal above lava, archPortal entered the End at the first positive
  observation (7.80 s, 23.5 fps). @goto 19 -60 0 went round it and
  stayed in the Overworld (8.03 s, 29.7 fps). Both at 20 HP, no lava
  entries or deaths. In archPortal-play, 39.17 to 42.79 s shows the
  transition and 92.18 to 94.09 s the detour. This tests an existing
  portal. A natural stronghold, dragon fight and return remain open.

## 2026-12-17 - Search beyond the forest and recover the last support

- Investigate. With 14 pearls the search could keep selecting a forest
  already in view. When exploring new chunks the walker could also start
  a turn from over lava. In rimA just 0.022 blocks of the player still
  overlapped the bank. The next step was up. The same position persisted
  for 804.6 s over 33 readings at 21 fps. No lava entry, no progress.
- Plan. Use complete rings of unscanned chunks with a choice of reachable
  goals. Keep the published scan history for each search. Share the
  descent target with MovementDescend and return to the supporting cell
  before turning or jumping. Test the actual recovery separately from
  taking a different route on a fresh search.
- Implement. In archA (17 fps) from dec15-north-lip, the walker spent
  29 ticks on the return to (191, 32, 84). At 27 s the saved player
  was at (207.64, 35, 88.50), still at 20 HP with 14 pearls. The first
  frame of archA-play is already on the climb. At 302 s the bot had
  reached X 529.8. The next stone pick wore out. At 271.74 to 273.42 s
  in archA-fort, approaching wood over lava interrupted a crossing.
  The bot died. The last periodic save contains a burning player at
  12.33 HP despite the earlier live reading of 20. No fortress claimed.
- Audit. Clean 1.21.11 build and remapped jar checks. archCore passed
  the rejoin (13 recovery ticks), upper lip (13 landing ticks), turn,
  descent, lava bend, both exploration courses, flat travel and a vine gap (9/9). The old
  jar already passed the physical upper lip course twice without the
  counter. That course guards the movement, it cannot show a gain.

## 2026-12-17 - Save the observed End transitions

- Investigate. Item peaks alone miss a crossing with the same inventory.
  That leaves no close checkpoint for testing the first step off the platform.
- Plan. With --checkpoint-objectives, combine the first observed crossing
  in each direction and item gains in one snapshot. Keep the existing life
  checks, retry a failed write and count a simultaneous rung save once.
- Implement. Added both directions and tests for a resumed player, missing
  readings, simultaneous gains, deduplication and failed writes. Runner suite
  ran 173 tests with one skip. A change of dimension earns no credit for
  killing the dragon. Actual End crossings in survival remain to be tested.

## 2026-12-17 - Spawn on the requested side of zero

- Investigate. At 15 s in cornerLip-play the player was already burning,
  before the first command. Both spawn commands had turned X = -0.7
  into block 0, over the lava. Discarded both runs.
- Plan. Use the same floor operation as a Minecraft block position.
  Preserve the exact coordinates and yaw of the final teleport.
- Implement. Share the block conversion between the world spawn and
  each personal spawn. The corrected course starts just inside the wall
  clearance at (-0.65, -56, 1.3). Both resets produced those measured
  coordinates. Both control runs crossed the shelf without damage.
  The old jar lacks the new landing counter, so these runs cannot pass
  that additional check. Runner suite 170 tests with one skip.

## 2026-12-17 - A turn above the lava lake

- Investigate. In horizonA the planner offered the same diagonal across a
  bridge corner six blocks above lava. The walker refused it. The player
  stayed at (120.5, 38, 82.6) for 560 s across 23 samples. There were
  1,007 refusals in the whole run at a median of 22 fps.
- Plan. Use the walker's column check on both sides of each diagonal.
  Share each side test across the two directions that need it.
- Implement. Only FastPlanner changed between the two remapped jars.
  Checked its bytecode and replayed the saved player from t634
  (dec15-return-bend). In cornerA at 20 fps the first turn followed the
  supported blocks. At 26 s the player was 68 blocks east. The next
  save, dec15-over-bend, has 14 pearls and 20 HP with no new damage.
  A different descent at (186, 35, 221) led to a lava death later.
  On the flat stand the high bridge bend covered 40 blocks without
  damage at 29 fps. The earlier descending bank also passed.

## 2026-12-17 - Report stillness even on an early pass

- Investigate. horizonA passed the smoke test by making iron tools. It
  then returned to the Nether, stopped over lava and spent the rest of
  the observation at one bend. The rung was real. The report did not
  say how long the position stayed the same.
- Plan. Measure the longest span of matching position samples within
  one dimension. Keep the existing screenshot trigger and rung verdict.
  A gap in observations breaks the span. Check film for movement
  between samples.
- Implement. Running the counter over logged timestamps gave 83 s on
  groveA, 298 s on hillC and 560 s on horizonA (23 samples, 539 to
  1,099 s). The new live output uses the sampling time, before any
  saves triggered by the observation. cornerA had no matching pair
  across eight live reads, then failed on a lava death. The runner
  suite ran 164 tests with one skip at this change.

## 2026-12-17 - Return after a long trip for food

- Investigate. In groveA the food trip ended about 150 blocks from the
  Overworld portal. The saved position was still present. The dimension
  task checked nearby blocks alone and chose to build a new portal.
  At 668 s of groveA-wander the bucket task aimed at Y = -55.
  The end save is at Y = -45.46.
- Plan. Keep using visible entrances first. Approach the last used
  entrance when its chunk is unloaded. Once it loads, check the block
  and let the existing portal task choose a supported entrance.
- Implement. horizonA resumed cp1217-0123-t709 with the same player and
  portal history and no day, health or weather changes. At 71 s of
  horizonA-play the HUD showed the remembered portal. At 458.17 s the
  player reached snow. At 462.52 s it was inside the portal and at
  466.87 s in the Nether. dec15-return-nether holds 14 pearls and
  20 HP. No recorded damage or death since the checkpoint. The trip
  including preparation cost 226 iron and 105 stone pick uses and one
  stone pick broke. The control was the original run containing the
  checkpoint. Timing and the reverse direction need separate tests.

## 2026-12-17 - Check the saved player after a run

- Investigate. A pearl on the ground, an item in the hotbar and an old
  pickup statistic can tell different stories. A late death could also
  replace useful snapshots while the dead run kept going.
- Plan. Read the offline player's named saves and compare inventory,
  equipment, statistics, advancements and credits. Record observation
  settings on new saves. Keep respawn studies available.
- Implement. Run `python deploy/runner/checkpoint.py progress BEFORE AFTER`.
  Each row describes one save. Statistics are cumulative. A raw resume
  does not establish how its ancestors were played. The reader opened
  122 local saves without errors. Starting at death272-1216-2347-t87,
  porchA stopped on death with `--stop-on-death`. With the same option,
  groveA ran for 15 minutes. Its first gain at cp1217-0123-t49 held 14
  pearls, up from 13. Enderman kills went from 39 to 40 and pearl pickups
  from 23 to 24. Damage and deaths stayed level through dec15-step-groveA.
  No fortress advancement, rods or credits yet. The runner suite ran
  158 tests with one skip.

## 2026-12-17 - Shorter observations with one client

- Investigate. A command that finished on the client in 4.4 s was first
  observed at 8.7 s in the gateway fixture. Each read launched Docker
  and Python. Even a solo test asked the idle second client to reset.
- Plan. Leave one-shot calls as the default. Keep a private pipe per
  participating container for one suite on request. Never resend an
  uncertain command. Use the same switch on both arms when timing.
- Implement. Run with `--reuse-bridge` to opt in. Ten totalHits calls
  in two interleaved batches per mode took 3,010 ms with fresh processes
  and 633 ms with reuse, including both cold starts. The median fell
  from 287 ms to 3.2 ms. Each call still closes its gateway.
  porchWorn exercised the live option at 28.7 FPS, counted five coal
  ore and one spare pick, and exposed a separate mining stall. A second
  instrumentation client only read the same tester1. Tests cover two
  pipes, Java errors, timeouts, truncated or invalid replies, and scope
  exit. The runner suite ran 154 tests with one skip.

## 2026-12-16 - Occupied terraces in the warped forest

- Investigate. In dec15-step-campRaw, the two nearest endermen were
  14 and 15 blocks above the player. The existing search looked at
  three blocks either side of the player's height. In hillA, it did
  get up to the forest but started chasing at 137.8 s without a shelter.
  The server recorded death by enderman at about 165 s of the clip.
- Plan. Offer Tungsten open observation sites near groups with a sight
  line. Remember empty patches. Let the player defend against an angry
  enderman, and require cover before provoking a calm one. Do not count
  ticks spent intentionally holding position against the next movement.
- Implement. Clean build fbfc2eb3aaa5 differed from control 94a2598a59b2
  in five classes. Both observations restored the same raw player.
  In hillB the first poll saw Y=49, the roof went up at Y=76 and the
  server save cp1216-2158-t300 contained eight pearls, up from six.
  The player's enderman kills rose from 31 to 34 and pearl pickups
  from 16 to 18. Health stayed at 20 with no new damage or deaths in
  the saved statistics. All 9,601 region entries decoded.
  At the end, dec15-step-hillB had nine pearls, 37 endermen killed,
  and 19 pearls collected over the player's history. Starting health
  was restored after 4.4 HP of damage. The control client saw 20 HP
  lost while the damage_taken statistic rose by 220 tenths. Use the
  server total when comparing damage. Field Notes 08 uses no total.

## 2026-12-17 - Thirteen pearls and an exposed descent

- Investigate. The end save of foodA had eleven pearls. Two drops
  were loaded on the earlier raw save cp1216-2245-t688.
- Plan. Resume that player and compare the pickup and kill totals at
  each peak. Check the first change of position during the fight.
- Implement. The clean gate JAR b66c6b2eb66e ran gateA. The HUD
  changed from 11 to 12 at 14 s and from 12 to 13 by 65.25 s.
  death272-1216-2347-t27 and death272-1216-2347-t87 confirm both
  gains. Player data for the latter shows 20 HP and 15 hunger.
  Through it the server recorded two pearl pickups, no new enderman
  kills and no damage. The old pick broke and a new one was crafted.
  After a hit from cover at 224.5 s, the player left the pillar at
  242.1 s and alternated between moving to a new site and defending
  on the ground. Death followed at 263 s. In the next world save
  the dropped stack of 13 was at (193.2, 71.35, 63.7).
  dec15-step-gateA confirmed the loss and the recovery. The server
  recorded one death, 245 tenths of damage, three iron ingots, a new
  iron pick and three cooked porkchops. Retain the failed verdict.
  The client measured 22.5 HP lost, so do not equate that to the
  server total. The same run dropped a wooden pick six times and
  picked it up five times. Follow up in the mining chamber.

## 2026-12-17 - A gap with twisting vines

- Investigate. In hillC a walking route ran off the lip of a gap.
  In foodVineSecond both trials went from Y=-51 to Y=-60 and
  20 to 16 HP. The vine reaches the upper lip but is not a floor.
- Plan. Detect a jump the queue cannot execute before walking its
  prefix. Give FastNavigator the route from the present support.
  Record launch, actual landing, minimum height and health.
- Implement. The clean gate build reached the target radius twice
  in gateVine with full health but neither observation included
  feet on the far shelf. Kept both failed verdicts. Wait for a
  grounded height inside the shelf before ending the observation.
  gateJump at 29 FPS recorded (14.62, -51, 0.34), minimum Y=-51,
  health 20, no falls or freezes. The video gateEnd-play.mp4 shows
  the jump at 239.75 s and the finished task by 242.25 s.
  Open terrain and adjacent gap courses remain to be checked.

## 2026-12-17 - A gateway crossing and an End ship fixture

- Investigate. In foodEnd the gateway approach ended 5.1 and 4.5
  blocks away. The requested feet were inside the floor. The old
  projectile origin also used the player's feet.
- Plan. Route to supported positions with a clear throw, settle and
  aim from eye height minus 0.1. Check the same approach, then a
  separate bedrock opening one block higher than the launch pad.
  Give the gateway a loaded destination and measure consumption
  and landing. Use a second display as a negative control for @get
  elytra.
- Implement. The clean gate build reached 2.0 blocks on the approach
  at 22.5 FPS. In end_gateway_transit the pearl count fell from one
  to zero. Starting at (0.5, 78, 0.5) the bot reached (840.5, 90, 8.5)
  in the End. The client finished in 4.4 s and the runner observed
  the landing at 8.70 s, 29.5 FPS. The course gives resistance and
  sets the exit before the command. No test teleport during the run.
  In end_ship_wings only the ship frame emptied. The first elytra
  appeared in inventory at 4.68 s, 26 FPS, following a first pickup
  at 4.29 s in foodShip. These staged checks do not establish that
  the survival player found a ship or killed the dragon.

## 2026-12-16 - Cooking, fuel and crafting stations

- Investigate. At dec15-step-threeNearC the player had three raw
  porkchops, coal, cobble and four logs in the Nether. Leaving to
  look for food cost the next hunt. Fuel estimates counted a stack
  twice and the nearest known table could mean a long trip.
- Plan. Cook locally when a station can be made from what is in the
  pack. Reserve the wood for the table or smoker. Use a nearby table
  site only if the recipe still has its ingredients afterwards.
- Implement. In campRaw a new furnace cooked all three chops, the bot
  ate one, resumed hunting and picked up the sixth pearl. The raw save
  dec15-step-campRaw has two cooked chops, health and hunger 20. No
  additional damage or death. The later food build passed all five
  craft checks at 28.5-30 FPS. Two coal yielded 16 smelts. It made a
  local table with wood to spare and walked to the existing table
  without it. Protected smoker, full pack and plain table also passed.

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

[Earlier survival and movement tests](archive/16-12-2026-nether-approaches.md)
