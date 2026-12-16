# Progress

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
