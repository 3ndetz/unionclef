# Progress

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

## 2026-11-13 — Preserve explicit protection through behaviour updates

- Investigate: the deployed 0.66 client dropped its directly registered
  explicit-protection placement predicate when a temporary avoidance applied
  the behaviour stack. The live client was rolled back; mainline retains the
  same direct registration even though it removed that placement avoidance.
- Plan: register both explicit place and break predicates through the owned
  behaviour state, so push/pop and other state applications retain them.
- Verify: isolated `:1.21.11:compileJava` succeeded and compiled AltoClef
  contains both behaviour-stack registrations. A mainline live regression is
  pending. The 0.66 backport passed separate live place and break expiry tests
  using a temporary explicit protected area, with no server block changes.

## Navigation activity reporting, 2026-11-13

- Investigate: the deployed 0.66 client reported busy with no task due to a
  null user task; main already fixes that case. That fix also requires counting
  standalone FastNavigator and BlockPathWalker activity, otherwise an empty
  user task can be reported idle while a standalone navigator is moving.
- Plan and implement: include both independent navigator flags in
  `hasActiveTask`, retaining the existing null-task check.
- Verify: `:1.21.11:compileJava` passed, and the generated bytecode contains
  the null-task check and both navigator checks. The equivalent backport was
  tested on the real 0.66 client: Walker active reported busy, stopping it left
  the navigator inactive and busy false. An active FastNavigator check remains.

## Agicraft navigation stop, 2026-11-13

### Investigate

On the owner's live Agicraft client running UnionClef 0.66.0, `stopPathing`
returned success while `BlockPathWalker.isRunning()` remained true. A manual
backward hold then left the position unchanged. Stopping the walker through the
existing JVM API made the same hold move the player roughly six blocks. The
0.66.0 stop command did not stop that walker. Current source cancels all
navigation via `TungstenMod.stopNavigation`, but `stopPathing` still invoked
it indirectly through chat, which can be disabled.

### Plan

Run core navigation cancellation and the existing AltoClef stop on the client
thread; report timeout rather than immediate success. Keep the agent's choice
of actions outside the mod.

### Implement

`stopPathing` now invokes the core cancellation directly through
`onClientThread`. `:1.21.11:compileJava` passed with an isolated Gradle cache;
the compiled class was inspected and contains the core call, client-thread
dispatch and timeout result. This current-source fix is not deployed or
live-tested: the active clients still use 0.66.0. A compatible deployment and
real-client regression test remain outstanding.

Previous evidence: [archive/04-10-2026-near-region-and-fixed-fall-cost.md](archive/04-10-2026-near-region-and-fixed-fall-cost.md), including earlier bucket/scanner and original invalid campaigns. Their original results remain unchanged.

## Full59 lava-column stall — paused by owner

### Investigate
- Original full59 remained at (-290.7,55,965.4) for its final ~39 minutes. Named cp1001-0119-t4230 retains geometry/player pack, not the original cached Java tasks or behaviour. Historical isolated lava/portal controls did not reproduce the persistent stall.
- Standalone original point/snap control on c4f stays incomplete for90s at26FPS. Near now uses the existing owned condition search and exact radius. Earlier c808 controls are FPS-invalid and kept separate; no original full59 cause is closed.
- Profiling retains scanner stacks during both Idle and active task, including repeated pure distanceToTicks(2). Sampling is not wall-time attribution or proof of the previous FPS losses.

### Plan
- Adjacent24 is independently audited and all24 film pages inspected; continue the real liquid/portal context from original cp70 after the sealed12 cost-arm traces and48 film pages.
- Validate fresh real lava and portal tasks from the same original cp70, then the dense-checkpoint full @gamer chain without foreign-client quiescing. Preserve all red/INVALID outcomes without automatic refresh.
- Narrowly commit/push tested owned source, scoped stable release plus edited English HyperFrames/Telegram milestone report, then continue the checklist. Other uncommitted source must remain untouched.

### Implement
- Exact candidate8ae9b6f612b125fc6ef8092b36f31da84cc6cf4a15056e85f3fc4f348c871f4a clean-built, recursive2215 classes audited and canonically loaded only on tester1. Fixed fall cache adds only Config constructor and BaritoneHelper climbCost/static initializer vs c808; other classes identical.
- Exact103,610 bit-equivalence vectors/112 retained-set cases and225 actual loaded-JVM vectors pass. False reintegrates the same fixed value; true precomputes it. No client-speed/FPS improvement established.
- Cost parent66552/70052, unified79385 naturally0 at19:18:51.890184UTC, fixed-fall-near-pairs-20261004-211525. Six pairs order(true,false),(false,true), repeated3; Near region always true/smartMoves false. Every arm restores original cp70 and observes fixed90s protected Idle, exact live SNBT/pose, active+whole FPS20/HP20/actual arrival, protective logout/offline/source13/runtime gates.
- All12 arms and all12 independent auditors naturally0. Final pair6 true56824/52940 proof48ab4ce62efaf72b412d8246314bdf5d0d63e49ab786f4d2b9d07b28c11faa47 finished19:18:51.825505UTC; auditor61004/36164 naturally0 at19:19:02.856703UTC. Arrivals3.282..3.337s, active medians29..30FPS;6/6 healthy arrivals per flag. Both flags passing does not establish a cache speed/FPS gain or explain older c808 invalids; no original parent stall closure.
- Film extraction86172/65900, unified81725 naturally0 at19:21:22.647941UTC. Every48 contact sheets (4 per complete film,2s cadence through final cadence sample) was actually opened at original detail. Stone mining/down-step leads to dry bank/full hearts; long pre-task holds are declared protected Idle. Startup old red chat is distinguished from clean measured runtime windows. Seal65612/159312 naturally0 at19:29:34.898886UTC; actual-review.json SHAc1b6a4ae83bdb2cf84a131aac0b6888ae2b9289d0a203feb57c2cdc0abb29e85 binds films, pages, facts and audits. Lava collection/portal/full chain remain separate. Fixed cadence does not guarantee the exact final encoded frame; older wording saying it does is corrected here, original receipts unchanged.
- Adjacent helper5a51e171, logical preparation e79fc5dd: six craft_at_distant_table/nav_flat/nav_staircase/nav_descend rounds, total24, original gates/FPS20/defaults/no refresh. Sole actual child128556/wrapper162920, unified58358, started19:30:31.468759UTC. No source/build/deploy changes during this campaign; retain first red and all unrun cases.
- Fresh real lava/portal preparation only: ca042520ab533d663cea5b9e31ecc2c05fe54ecadccdc2ed47c5f49a094eefac /27274b9977e751b414d65f4ee59386021d6b9cb507f6337bafb9d6953f0f632a. Runner868e7caa prepare-only0, no game executed. Same original cp70/exact payload/preparation/healthy gates; declared180s/600s windows. Real inventory-filled lava or ten actual obsidian cells plus lit portal required; portalOrigin read-only getter executes on client thread, not forced.
- Independent liquid auditor afdcf6d2 parsed before outcomes. Requires positive progression and retains healthy incomplete as incomplete; complete trace/entry/source/runtime/offline guards. No original cached parent state or whole-game/rate claim.
- Final real-context runner d85b7baf and frozen lava59c211a9/portal d56fc79d prepare-only0 at19:07:08.624299/19:07:09.775211UTC. Saves an owned offline exit checkpoint after conservation, with resolved-path/15GB headroom/all historical folders protected/no overwrite; independent save failure does not bypass trace/debug/default cleanup, and save-on is guaranteed. No liquid gameplay or exit save executed. Earlier unexecuted preparations are superseded, never replay them.
- Loaded liquid metadata helper82ab855f actual20108/103276 naturally0 at19:19:15.370569UTC. Exact lava/portal constructor signatures and Py4J factory names, mapped BlockPos getters and read-only origin getter are verified on the loaded candidate; offline/task/config identities unchanged. No task constructed or game executed. Checkpoint budget read-only:12882MB/15GB,120GB free; no pruning or snapshot changes. Independent exit checkpoint auditor is written/parsed prospectively, not executed.
- Read-only cached-context preparation supersedes the still unexecuted plain liquid preparations. Helper934a0f51, frozen lava61d6840f/portal e4d870be;81592/62968 and112664/41376 naturally0 at19:48:04.298060/19:48:05.714607UTC, no game/save. Retains Task.sub descendants, GetClose approach radii and active/cached lava blacklists via client-thread FutureTask getters; never writes game fields. These sequential readouts may include inactive retained children and are not an atomic task-tree snapshot. Original cached Java objects still cannot be restored. All original task/window/FPS/HP20/entry/source/runtime/offline/exit-checkpoint gates stay unchanged.
- Cached metadata helper9f42b88c,152528/93440 prepare-only naturally0 at19:48:40.616752UTC; actual loaded metadata must run offline after the adjacent boundary before any liquid task. Initial varargs-based metadata preparation039dcf7a remains unexecuted/superseded. Cached auditor3da09645,89444/47440 prepare-only naturally0 at19:50:02.970431UTC, immutable prepared gates/schema459197fc. Adjacent auditor e43d1a92,101252/20584 prepare-only naturally0 at19:32:34.677949UTC, original24 gates/preparation b93aba87 retained. No liquid gameplay or cached-state result claimed.
- Adjacent child128556/wrapper162920 naturally0 at19:59:48.163555UTC:24/24 original objective gates, FPS28.5..30, runtime matches empty. Independent audit/extraction87956/130600, unified35044 started20:02:12.935134UTC; actual films still await inspection. No new source/build/deploy or game launch during extraction.
- Final cached runner892e5144 starts the real actor only after metadata/diagnostic handle setup, preventing setup from hiding a fast active window. Frozen v2 lava0f553f63/portal9a69f133; prepare121240/159364 and166484/114908 naturally0 at20:01:28.515094/20:01:29.522782UTC. Previous cached934a0f51 preparations61d6840f/e4d870be were never game-executed and are superseded. Final cached auditor3874f0c9, preparation84008/109952 naturally0 at20:01:30.607952UTC, immutable c3b228a4. Use only these v2 preparations/auditor; all original liquid and checkpoint gates remain unchanged.
- Near/cache source remains uncommitted. Current other bucket/native/scanner water WIP stays open. Earlier budget commits7586c25b/aef0d7d3 are pushed to both branches; TG9917/10046 delivered, never resend.
- Adjacent independent audit/extraction87956/130600 naturally0 at20:02:42.839970UTC. All24 fixed2s film pages actually inspected: existing-table approach/craft, flat movement, staircase crest and descent, full hearts; preparation and post-arrival holds distinguished from active stalls. Visual seal148416/59324 naturally0 at20:13:44.639496UTC; actual-review.json SHA4943cbceccd669ed5985101ed2393bfea0393eb5a41a3edf4f6c00c84a6f9709. This is arena coverage, not native/full59 or an FPS improvement.
- Cached metadata33104/162472 naturally0 at20:02:14.531548UTC verifies all four actual field read handles/offline inactivity. Its origin getter display label was shadowed by a loop variable; preserve that original record. Separate correction110836/79248 naturally0 at20:05:10.954277UTC, loaded-liquid-cached-metadata-v2.json actually reviewed: correct origin getter(BlockPos), identical valid fields/no task construction/game execution. The final game observer resolves its own origin getter independently.
- Real lava71760/wrapper97672, unified19195 naturally0 at20:19:49.709849UTC; proofe5568121, first finish1.558696683s/27 task ticks/active29.5/whole30FPS/HP20. NEW lava bucket in inventory32, initial cached approach radius2/empty blacklist. Body mines downY55->53 with unchangedXZ; no original-target radius arrival is completed before pickup interrupts approach. No repeated rate/original parent stall or cache-FPS delta established.
- Lava independent52080/166024 and exit-checkpoint140004/86144 naturally0 at20:20:35.976882/20:20:36.214107UTC. All original full gates pass; saved exit79,973,156B/player+stats equal conserved offline-last/original cp70 unchanged. Film extraction164980/94004 naturally0 at20:20:48.723236UTC; all four fixed2s pages actually opened: protected prep, short active stone mining/downstep/completion, full hearts, menu through final cadence sample. Seal152912/89552 naturally0 at20:23:01.211655UTC, actual-review.json SHA367ec4051669ea990a10d0864c0c2592ef5c1fcf5d4eaac6aa0522ac173af906. Bucket inventory witness is audited, not an invented hotbar visual.
- Real portal146472/wrapper45148, unified23432 exited1 at20:33:18.401439UTC. Retained218 samples stop at330.750765s of600s;8756 contiguous trace rows/8545 end ticks, median30FPS/HP20, actual frame count1->5, no lit completion. The stone pick disappears at7.811450s; the standalone portal then clears stone without a pick. Native BeatMinecraftTask already maintains replacement picks, so this isolated context does not establish a native gear-policy failure.
- Original independent auditor92916/wrapper52216 exited1 at20:37:00.106533UTC on the missing normal cleanup boundary; no passing original audit exists. The client/container restarted intrinsically at20:33:17UTC. Docker launcher/app status0 and no new crash file do not establish the JVM exit cause; empty retained Docker events do not rule out an external action. Py4J reset/refused connection truncates the task, logout and original exit-save proof. Preserve all original failures, no replay or automatic refresh.
- All10 actual476.8s portal-film pages were opened at original detail. Long bare-hand/non-tool stone holds and late dark-shaft digging are visible; final cadence sample is black, no confirmed normal menu exit. Separate failed-prefix seal66328/wrapper80528 naturally0, audited20:46:29.297211UTC, SHA3b76383e6d77f4b23d3919cbafd358efa99fbc3dc3827f6a2d60b95684a18f78 explicitly says FAILED_TRUNCATED_NO_FULL_WINDOW_RESULT. It seals retained data and actual review, not the failed full-window gate.
- Separate post-restart preservation165156/wrapper153180 naturally0 at20:43:07.035148UTC. New client was offline/inactive;25s conservation, full seven player fields/stats, original cp70/source13 unchanged. New79,990,957B checkpoint fixed-fall-liquid-cached-checkpoint-portal-20261004-232303-post-restart SHA b6bae2abdb43b278b81a6c08705ea36a2bb3d2bee8311cca468332df79810f3f independently verified. This preserves the post-restart world, not the missing original exit boundary.
- Native continuation115228/wrapper46864, unified30913 exited1 at20:54:14.149242UTC before @gamer submission. Frozen helper02a6001a restores the new checkpoint but fails its offline/no-online-player gate immediately after checkpoint.restore. No actor, observation or native smoke result; cleanup[]/input/source unchanged. Inspect restore/reconnect ownership, retain this preparation rejection, and repair the sequence before a subsequent launch. Near/cache source remains uncommitted; source/build/deploy and foreign controller/processes unchanged.
- Documentation commit1f2bdd6f is pushed to main and1.21.11; archive is tracked. TG9917/10046 remain delivered, never resend. Full59 cached-parent cause, repeated real liquid/portal coverage, native continuation, stable isolated source release and the next edited English milestone report remain open.
- Restore preparation repair: gamer_smoke.restore_checkpoint now calls the existing confirmed deliberate logout before checkpoint.restore, cancelling menu reconnect intent instead of relying on server kick. An unconfirmed/active boundary or transport error prevents the swap.13 production/shared-boundary tests pass on Windows; actual Linux96056/wrapper167444 naturally0 at21:08:03.500809UTC. No Java payload change/build/deploy.
- Subsequent native v2 helper25158f874b64742cbcd379692df9b620da898ec18e3da6cef7ec7da814bab5da, child75756/wrapper144264/unified21527, started21:04:49.491069UTC, logged-job-20261005-000449-144264. Exact new checkpoint/candidate/source13 retained, frozen runner sources. Restore gate passes offline full player equality before explicit reconnect; live raw entry(-289.5,63,965.5),HP20/food17/default29FPS.15min actor result still pending.3s independent read-only collector covers checkpoint copies and fails closed on trace gaps; separate25s offline conservation is declared before launch. No old result replay/refresh or foreign quiescing. Prospective independent auditor3881354a parsed before outcome; it retains separate native smoke/FPS20/death/full-window/source/runtime/saved-end gates and requires later actual film inspection.

- Restore repair commit6783a739 is pushed to main and1.21.11. Native v2 child75756/wrapper144264 naturally0 at21:24:28.705062UTC. Independent151500/wrapper164952 naturally0 at21:25:43.968341UTC; receipt bfe83baddab64a13c49b22a0ff97a5aeffec141adde7de5be256b3dca7f3e93e retains254 rows/18,453 contiguous sequence entries/908.834s, median30FPS(range21..30), zero deaths, clean runtime, exact payload/input/runner identities and25s offline conservation. Three new owned light checkpoints are retained. Native smoke success is not full-game or absence-of-stall proof.
- All20 actual native-film pages were individually opened across the whole922.1s recording, SHA5a7d62e22e7f65a3765f3d40770dcb3a02546b7d354a202b8163dd1885573691. Facts043656270cf794a9d868b9b0491c617aabd1e68f2ed2be9d525b749dada1cf88 and write-once actual-review.json were sealed by124748/wrapper41816 naturally0 at21:31:27.672690UTC. Native collected/crafted a replacement wooden pick, but slow bare-hand mining and an open crafting-table screen at~556.5..672.5s remain visible. Trace changes to NightShelter/GetToAnyBlock594 destinations while that screen persists. Later~696.5..918.5s capped-shaft waiting is explicitly deliberate night shelter, not the same hold. No new rung/Nether/full59 resolution; cursor state was not captured in the original observer, so the precise screen-cleanup cause remains unproven.
- English58s milestone report is authored in reports/hf/near-region-milestone-20261005 with local frozen licensed assets and five labelled scenes. Initial check68484 failed on relative font paths; original failure is retained. Corrected check53380/wrapper67416 naturally0, browser actually sampled, runtime0/layout0 errors,300 motion samples and contrast passes. Visual review found a low region footer and labels over the game HUD; corrected before final check25016/wrapper40940. Animation-map first52016/wrapper146608 failed because standalone helper packages were absent; explicit temporary pinned bootstrap now runs separately. Report render/whole-film audit/Telegram delivery are still pending; no stable release, cache-FPS gain, matched historical timing delta or original cached-parent recovery claim.

- Own Near/cache source commitd35d34d3 pushed atomically to main and1.21.11. Config staged from HEAD plus only the two owned flags; unrelated water-input hunk and all other WIP remain in the working tree. Staged source matches the clean-built/live-audited8ae9 input; no combined-WIP release published.
- Final milestone check110152/wrapper157668 naturally0 at22:09:35.874139UTC, actual browser/runtime/layout/contrast errors0/motion300; two local-start lint warnings reviewed. First export exposed a clipped radius diagram during its push-in; actual MP4 review caught it, original retained, corrected before final render43276/wrapper167244 naturally0 at22:12:46.732538UTC. Final58s/1080p30/1,740frames/21,210,549B SHAe2085a9c5ad267093e2b49ee1ba8b580690d7bf25f6aa15ce76b6a5ae07e8570 full-decodes. Both complete2s cadence sheets and five exact exported stills actually opened; final frame timestamp included. Review sealb11a03a24c1b12d8a79903d0cdc437a8dac4bc30ac8a911ee95824efd1cbfbb0; HAPI displayed the film. Send55024/wrapper40688 naturally0; Telegram10099 positively delivered at22:16:10.972536UTC. Never resend10099/9917/10046. This is a development milestone, not stable release/full59/cache-FPS gain proof.
- Isolated committed-tree build104512/wrapper58548 naturally1 at22:14:21.413946UTC: Git archive excludes ignored gradle-wrapper.jar, so GradleWrapperMain is absent; no Java compile executed. Original failure retained. Fresh preparation163204/wrapper163096 started22:16:54.774665UTC, logged-job-20261005-011654-163096, exact d35tree plus separately fingerprinted existing wrapper/JDK/warm Gradle cache. Separate source directory excludes all other water/scanner/bucket WIP and contains no IDE bin. No root source/JAR overwrite, deployment or game run; isolated build outcome pending.

- V2 isolated163204/wrapper163096 naturally1 at22:22:52.915493UTC: offline configuration of unrelated1.21 requires uncached Brigadier1.2.9; no Java compile. V3 exact committed d35 archive148184/wrapper72116/unified68537 started22:24:24.480110UTC with configuration-on-demand. Clean succeeds; scoped1.21.11 build is still active. No root JAR overwrite or deployment. Prospective payload auditor verifies all compiled Git blobs and excludes the six WIP classes/snapshot helper relative to the tested combined candidate; exact isolated battle coverage/release remains open.
- Screen/cursor metadata132012/wrapper43236 naturally0 at22:34:59.284511UTC, helper513ac170. Verified mapped screen field and StorageHelper cursor stringification on the loaded client's thread; offline runner unchanged, no field writes/gameplay. Reopened crafting stop paths and PlayerInteractionFixChain: stop closes only when cursor initially empty; fallback depends on actual camera rotation. Hypothesis only, original trace has no cursor field.
- Prospective pre-craft diagnostic preparation141348/wrapper165780 naturally0 at22:41:02.434833UTC; frozen checkpoint native-after-portal-exit-v2-20261005-000449-cp1005-0008-t320 SHAc8811f5b5407e2168b49d226a2ddaa4c98a263c46fcd26f3f4a6930638cdb3be. Seven-minute unchanged8ae9/native raw resume helper71881cc3 records public screen plus sequential client-thread screen/cursor strings; fresh Java parent and missed-transition limitations declared. Independent auditor55d439ce prepared before outcomes by146268/wrapper160448 naturally0 at22:42:13.445895UTC. No actor launched while Gradle is active; no historic outcome weakened or replayed.

- V3 isolated build148184/wrapper72116 naturally0 at22:46:00.578699UTC; :tungsten:clean and :1.21.11:build both0,18 build tasks executed. Exact d35 compiled-source/build blobs are independently checked. First scope audit165268/wrapper169640 naturally1: my expected count omitted scanner Node/ScanRequest changes and ScanInput removal; actual class inventory retained. Reread scanner source explicitly accounts for those nested classes. Supplemental118660/wrapper78376 naturally0 at22:47:30.697774UTC; isolated remapped SHAcd672996a95a98518549a2b389e7e6cab1d7fb34ebf830c1dc2a9c367a29341e,2,213 recursive classes, eight changed/two removed relative to combined8ae9. No unexpected additions; own Near/helper bytecode is identical. Config differs only in the excluded water-pillar default; Near/cache remain true. Node symbolic bytecode is identical. WorldSurvival/GetToAir/bucket bytes match frozen public056; MovementSwim's excluded WIP adds only the unused cost constant, with current committed arrival logic retained. Isolated payload is not yet deployed/battle-tested/released.
- Native UI diagnostic52700/wrapper165168/unified33540 started22:47:43.661092UTC, logged-job-20261005-014743-165168, directorynative-ui-pre-craft-20261005-014744. Build has ended; original8ae9 is still loaded, root source fingerprints unchanged. Restore/preparation currently active; actor result pending. No automatic retry, foreign quiescing, source edit or deploy. Reopened TaskRunner/SingleTaskChain/Task: priority preemption does call recursive interrupt/onStop, so a skipped cleanup cannot be asserted merely from chain suspension.

- Native UI diagnostic52700/wrapper165168 naturally0 at22:58:57.342174UTC; independent133472/wrapper44976 naturally0 at22:59:08.249066UTC. Retained424.324s/107 observations/8,675 contiguous sequence entries, median30FPS(range25..30), no deaths and25s offline conservation. All107 sampled screens are closed/cursor empty. Every10 actual434.6s film pages was individually opened: stone excavation, wood, then deliberate capped night shelter. Seal133220/wrapper55768 naturally0 at23:02:05.582363UTC, actual-review.json SHAb655a047725c8af5a2f17180ad9ea9d0019d41ce2aeaa6429141ad91cb5dd8a3. This fresh branch does not cover the original table-to-shelter screen hold; that mechanism stays open.
- Isolated deployment50424/wrapper139364 naturally1 at23:04:18.365793UTC before copying the JAR. Canonical set-e/find boundary fails when optional build/classes and retired shredder/build/classes are absent. Read-only diagnosis137588/wrapper18284 naturally0 at23:10:48.616259UTC confirms exact find exit1/empty stdout and unchanged loaded8ae9/offline tester1. First diagnostic158008/wrapper137852 naturally1 on Windows cp1251 decoding; retained separately, UTF-8 successor does not rewrite it. Archived deploy/run junction points to the real bench: never recursively remove its parent without excluding the junction. Root build JARs/source and foreign processes unchanged; isolated cd672 still not deployed or battle-tested.
- Deployment freshness now checks existing output roots separately, skips absent roots and reports genuine find errors. Newer bytecode remains rejected in all five root shapes; explicit deliberate stale replay still works, but cannot suppress a read failure. Six Windows and six Linux shell boundary tests pass; actual57088/wrapper118124 naturally0 at23:12:50.317333UTC, deploy-freshness-crossplatform-20261005.json. No Docker/server/client mutations during these checks. Next deploy the audited isolated payload using this verified boundary, preserving server IDs, then run repeated isolated gameplay and adjacent audits before any release.
- Freshness fixffbfeebd pushed atomically to main and1.21.11. Subsequent isolated deploy155052/wrapper164072 and98492/wrapper124124 reject before lease or mutation on my Windows cp1251/LF comparisons; original failures retained. Explicit UTF-8 and text-normalized comparison against actual Git blobs fixes that preparation. Successful helper5713137e,158144/wrapper14592 naturally0 at23:17:38.543915UTC, exact cd672 loaded/offline/inactive. Both server IDs and all root build JAR hashes are preserved; archived adapter adds --no-deps to both compose paths. Positive isolated-deployment-v2.json is deployment evidence only.
- Isolated adjacent24 prospective preparation62876/wrapper59228 naturally0 at23:19:39.301429UTC; runner256ad824/auditor2b2e1229. Sole actor149552/wrapper115348/unified98572 started23:20:05.302186UTC, logged-job-20261005-022005-115348, isolated-near-adjacent-20261005-022005. Original six craft-table/flat/staircase/descent rounds, FPS20, first red/INVALID stop/no refresh, actual committed defaults water-pillar=false/Near+cache=true. All741 archived compiled source/build blobs and separate working Python runner guards are retained. First two objectives pass at30/29.5FPS; whole campaign/audit/actual-film review pending. Root water/scanner/bucket/nav/version WIP remains untouched.

- Isolated adjacent149552/wrapper115348 naturally0 at23:49:56.643854UTC; all24 original craft-table/flat/staircase/descent objectives pass at29..30FPS, cleanup[]. Independent158676/wrapper160348 naturally0 at23:51:08.532876UTC verifies exact24 runtime windows, contiguous healthy timelines, six accepted scanner completions, immutable compiled741 inputs and Python guards. All24 fixed2s original-detail film pages individually opened: table approach/craft/closed GUI, flat arrival, staircase crest and descent, full hearts; preparation and post-arrival holds distinguished. Seal39552/wrapper29292 naturally0 at23:59:58.331667UTC, actual-review.json SHAcc3562ed7ccf1ddfb140c228634be584664790cdafa5ee947f14321b76e4766d. Arena coverage only; no native UI repair/full59/release or FPS improvement claim.
- Native turn metadata150564/wrapper142308 naturally1 at23:50:57.316186UTC on unboxed primitive MethodHandle stringification. Original read-only failure retained; no native actor launched. Prospective boxing preparation134500/wrapper56092 naturally0 at23:52:18.818599UTC; final runner8275926f/auditor32d4d575/snippeta0b0de65. New offline metadata56340/wrapper118700 naturally0 at23:52:37.777121UTC confirms all handles on actual cd672, screen TitleScreen/cursor air/pending=false/distance999. Sequential client-thread reads are not atomic. Final15min native actor remains unexecuted; superseded versions are not a launch queue.
- Sole six-trial parent114704/wrapper66328/unified46247 started2026-10-05T00:00:25.249296UTC, logged-job-20261005-030025-66328, helperf9caca93. Original cp1001-0119-t4230/fixed90s protected Idle/default Near+cache true/active+wholeFPS20/HP20/complete trace/runtime/offline25 gates; independent auditor per trial, first red/INVALID stops without replay/refresh. Loaded exact isolated cd672 and preserved other WIP. Result/audits/actual films remain pending; native diagnostics follow this normal boundary, never concurrently.

- First isolated Near31720/wrapper90408 naturally0 at2026-10-05T00:06:05.162935UTC: first finish3.351142s/63 task ticks, active29/whole30FPS, HP20, deaths3327, trace2158/no gaps, exact90s entry/offline25/source/runtime guards. Original auditor68160/wrapper163924 naturally1 at00:06:05.872815UTC: it wrongly expects rollover archives directly under runtime; production collector retains them in archive-attempt-1. Parent114704/wrapper66328 naturally1 at00:06:06.116167UTC, five trials unrun. Preserve both failed terminals; no actor replay/refresh.
- Supplemental retained-byte audit127808/wrapper96452 naturally0 at00:07:41.708129UTC, helper857cfe9f: actual saved gzip SHA matches discovery manifest, reconstructed window matches its frozen hash, all original gameplay/source/FPS/health/offline gates pass. Original failures unchanged. All four160.8s first-film pages individually opened: declared prep holds, active mining/downstep at~110.5..112.5s, lower lava-side endpoint/full hearts, menu from~122.5s through final cadence160.5s. Seal117396/wrapper149536 naturally0 at00:09:53.282944UTC, actual-review SHA f59b2a9bff71484d35db09c81ce0ae79ad396830e6b3c05c4cb0848d5c9511b4. One isolated success, no six-run rate or full59 cause claim.
- Prospective unrun-five preparation159068/wrapper67380 naturally0 at00:09:06.194950UTC freezes parent663753bb/auditorb9437638. Sole parent136840/wrapper165392 started00:10:10.264896UTC, logged-job-20261005-031010-165392. Runs only original trials2..6, unchanged actor5185928c and all gates; binds first supplemental audit/actual film/failed prior summary. First red/INVALID stop, no replay of trial1. Future audits read retained archive-attempt paths; outcome and actual remaining-film review pending. Native v2 is still unexecuted and follows the normal boundary.

- Five-unrun parent136840/wrapper165392 naturally0 at00:36:37.592618UTC; trials2..6 and all five independent audits pass. First actor31720 remains separate with supplemental saved-byte audit, original parent/auditor exit1 retained. All six isolated default Near actors complete3.28332..3.35114s, active medians29..29.5/whole30FPS, HP20/deaths3327/complete traces/unchanged input and compiled741+runner guards/offline full7fields+stats. No replay of trial1. Full films for trials2..6 still await actual review; extractor150072/wrapper100112/unified74463 started00:38:09.209180UTC, helper5fe24147, fixed2s pages after game boundary. No old/new timing delta, original cached parent cause or stable release claimed.
- Prospective isolated real-lava preparation41248/wrapper70700 naturally0 at00:19:39.427803UTC: actor48d98242/auditor0f2a5671, UNEXECUTED. Original cp70/fixed90s/defaults/actual freshly filled inventory/FPS20/HP20/complete trace/runtime/offline25/owned light exit snapshot/current read-only task radii+blacklists, compiled741 and working runner guards. New current Java objects do not recover full59 cache. Native UI/turn v2 remains the next actor after Near films are actually reviewed, then separate repeated liquid coverage; no concurrent gameplay or guarded-source edit.

- Remaining five Near-film extraction150072/wrapper100112 naturally0 at00:38:55.217197UTC. All20 original-detail fixed2s pages actually individually opened; first trial's four pages remain separately sealed. Declared preparation holds, highlighted stone mining110.5s, lower lava-side arrival112.5s/full hearts, post-arrival hold and menu exit distinguished. Seal110112/wrapper87428 naturally0 at00:49:01.580969UTC, actual-review SHA cbe53d79f851776dc0ebae436d89967cde196a48257293ada0c18542b8e05da4 binds all five audits/films/pages, first supplemental review and the unchanged original failed parent. All six committed-payload Near trials now have audit and actual film coverage; no old timing delta, liquid pickup, cached full59 cause or release claim.
- Sole native UI/turn v2 actor169868/wrapper53652/unified76756 started00:49:21.225064UTC, logged-job-20261005-034921-53652, helper8275926f. Full actor/auditor reread after reentry, exact b6 checkpoint/cd672/compiled741+working runner guards, raw15min/default native policy/FPS20/death/trace/runtime/offline25/dense owned checkpoints. Actual checkpoint list13416MB/15GB and110GB free; no pruning. Restore and actor/outcome/independent audit/actual full-film review pending. Pending-turn/screen/cursor reads are sequential client-thread observations, not atomic or a cause claim. Superseded runs not replayed; real-lava48d98242 still unexecuted. Other WIP and foreign processes/controller unchanged.

- Native169868/wrapper53652 naturally0 at01:08:42.321638UTC. Independent21448/wrapper40132 naturally0 at01:10:59.805356UTC:214 observations/18,450 contiguous trace rows/907.109s, median30FPS(range22..30), saved death delta0, exact cd672/b6/compiled741+runner guards, clean runtime, full offline25 player/stats conservation and three owned light checkpoints. Native smoke integrity passes; no whole-game or absence-of-stall claim.
- Full915.8s native film SHA7f1ff6135504aaf6d3bd091250823c90dc885263f1c49cc18d150b4360969a1d: all20 fixed2s original-detail pages individually opened. Long bare-hand stone excavation while holding cobblestone; table approach536.5..548.5s, GUI550.5s/closed Wooden Pickaxe552.5s/GUI554.5s/closed stone pick556.5..558.5s, eating/shelter560.5..574.5s, deliberate capped NightShelter waiting576.5..912.5s, menu914.5s. Two visible GUI openings cannot be reduced to the one public-screen sample. Seal17936/wrapper165676 naturally0 at01:13:47.876885UTC, actual-review SHAb64fee45202d2b1eae3a21dab55b1983b0f90f318bdafd0b02fc4ece88844b50. Original117-plus-second GUI hold remains uncovered, mechanism unproven; no UI product repair or timing/FPS gain inferred.
- Actual checkpoint budget13645MB/15GB,110GB free, no pruning. Sole real-lava six parent91020/wrapper73632/unified77598 started01:14:15.041989UTC, logged-job-20261005-041414-73632, helper579a61cc. Full actor48d98242/auditor0f2a5671 reread before launch: original cp70/fixed90s protected Idle/defaults/new filled bucket/active+wholeFPS20/HP20/complete trace/runtime/offline25/owned exit snapshots/source741+runtime guards, first red/INVALID stop, independent audit each. Actual native review gates are sealed before this new campaign. Results and actual lava-film review pending; no concurrent actor or guarded input edits.

- Original real-lava trial1 naturally0 at01:19:39.212908UTC, original auditor0; trial2 naturally0 at01:25:42.555524UTC, fresh fill1.562874s/active+whole30FPS/HP20/death3327, but original auditor33916/wrapper55244 naturally1 at01:25:43.030191UTC:1Hz samples missed short-lived nearest-search occupancy. Original parent91020/wrapper73632 naturally1 at01:25:43.092325UTC; four trials remain unrun, original summary[0,0,0,1] retained. Read-only diagnostic169164/wrapper63496 naturally0 at01:31:53.070211UTC, helper90952b24: positive exact loaded Near-region source-site routing text/reflected GetWithin child/26 actual GetWithin ticks plus every other original pose/pack/source741+runner/FPS20/HP20/new bucket/trace/runtime/offline25/owned snapshot gate. Separate context-exposure-audit.json explicitly retains original INVALID; it is not a replacement original PASS or six-run rate.
- Both original lava films actually reviewed: all8 original-detail fixed2s pages, first179.6s/second183.3s, original shaft and protected preparation, highlighted mining around110.5s, two-block descent/lower chamber/full hearts, then menu exit. Actual filled buckets independently verified from live and saved inventory, not inferred from a held film item. Seal25188/wrapper98692 naturally0 at01:40:04.989705UTC, first-two-actual-review SHA8d40a122fb6e010e9e1f21072f6416b6dee08417a08ce391f3d3add1c2a72036 binds original parent1/summary/audits/films/pages. Fixed cadence is not every encoded frame; original cached full59 state/cause, old GUI mechanism and release remain open.
- Actual checkpoint list13797MB/15GB,109GB free; no pruning. Prospective four previously UNRUN lava trials3..6 parent27368/wrapper42336/unified20884 started01:41:49.635397UTC, logged-job-20261005-044149-42336, helpercf3e24674a9bbd10f62c26bbd72d2aa0a384c7fa5ff801f924676a079338d732. Exact unchanged actor48d98242 and all original functional/safety/integrity gates, original cp70/fixed90s, direct source-site+reflected Near+actual trace witness declared before launch by90952b24;1Hz occupancy separately retained. First two film review/native review bound first, no original actor replay or outcome rewrite. Four outcomes/independent audits/actual films pending; sole game campaign, guarded input sources untouched. Unexecuted UI pilot corrected its class check to actual trace task_classes (public getTaskChain returns human debug strings); helpera499fbeb/auditor08b55154. Old all12-zero six-campaign prerequisite is now blocked by original parent1; prospectively adapt only after the unrun-four results and all original films are actually sealed.

- Four previously unrun lava actors3..6 and all four prospective independent direct-context audits naturally0; parent27368/wrapper42336 naturally0 at02:03:37.245065UTC. First observer-finished2.963/8.537/8.546/1.704s (not exact pickup times), active FPS29/30/29/28.5, whole FPS29/30/29/29, HP20/no saved deaths, Near ticks26/26/26/27 and all retained functional/safety/source741+runner/runtime/offline25 gates. Original sparse mode occupancy false in each; original second auditor/parent1 remain untouched, so no uniform original-six audit pass rate.
- All16 original-detail fixed2s pages of the four films actually individually opened. Trials4/5 show fluid-facing aim versus a different queued floor target while InteractWithBlockTask waits, wandering and further floor mining before finish; trial6 shows further highlighted mining after no-chain. Film overlays and observer clocks differ and remain separately labelled. Extraction152352/wrapper67416 naturally0 at02:05:09.272288UTC, SHAe842f748; actual-review111904/wrapper54504 naturally0 at02:14:07.415366UTC, receipt ddd758036af32ca4c01d685e7e9f6c32dd90d5ecb23a858a8de6d16c73890550 binds all audits/films/pages plus retained first-two8d40. All six films reviewed, with the original audit rejection retained.
- Next focused mechanism: explicit navigation cancellation versus empty-replay mining. PathExecutor.tick405..466 treats ex.stop as replay drift for an empty path and retains queued work; TungstenMod.stopNavigation125..142 sets only that flag. Near child stop reaches Nav.cancelAll; existing cancelBlockWork115..144 clears queues/callback/keys/aim but has no callers. Baritone PathingBehavior353..366/372..378 cancels its own path and block breaker. Controlled public mineBlocks/stopPathing probe comes before a core change; fixture cleanup uses existing cancellation explicitly and is recorded separately. No original full59 cause, UI repair, exact pickup rate, historical FPS gain or release established.

- Controlled cancellation baseline131008/wrapper50128 naturally0 at02:23:15.525821UTC, helperae469886. Public mineBlocks starts a real empty-replay obsidian dig; ONE client-thread stopNavigation at2.687244701s leaves queued mining/attack/aim in20 later samples spanning8.951915968s,267 contiguous end ticks/FPS30/HP20/no displacement. Separate existing cancelBlockWork fixture cleanup clears the job. Independent136728/wrapper158412 naturally0 at02:24:19.280201UTC, audit7b7a6fc6; actual18.0s film page individually reviewed, seal16088/wrapper151996 naturally0 at02:25:45.881548UTC, review dcf5ee8e. Earlier preparation158132/wrapper140352 failed exact attack-key class assertion before any mine/cancel/sample; actual class_4666 is a class_304 subclass, corrected type gate used prospectively; failed original/4.9s film retained and actually reviewed.
- Three owned cancellation edits are uncommitted and not deployed: explicit central and helper stops invoke existing cancelBlockWork; actual cancelledBlockWorkJobs branch counter/debug added, replay-drift logic untouched. Clean scoped builder141920/wrapper144992 active from02:27:44.159061UTC, navigation-cancel-build-20261005-052746: committed e3a162fb plus only frozen3 overlays, excludes foreign water/scanner/version57 WIP, no live JDWP/game actor,2CPU/offline/no IDE bins. Tungsten clean naturally0 at02:31:27.859128UTC; scoped1.21.11 build pending. Independent payload/source/class/bytecode review, deployment, repeated central/helper cancellation, empty-work independent aim, placement/drift/nav/craft and real lava/native tests plus actual films remain required before code commit/release. Original full59 cached cause remains open.

- First scoped cancellation build naturally0 at02:46:38.373465UTC (clean0,18 scoped tasks). Independent payload103280/wrapper140776 naturally0 at02:47:01.524226UTC: candidate1450fb9f9db2ee54748d38cf360135211dec6b93d032f79b93d464519818c100,744 source/build identities,2213 recursive classes/no adds/removes, only three owner class families differ. Actual critical stop/cancel methods read; two generated siblings have identical normalized symbolic bodies. Seal130132/wrapper159748 naturally0 at02:48:50.528759UTC, actual-bytecode-review7e40a3e9. This first candidate is NOT deployed or battle-tested; next ownership correction is included in v2 instead.
- Inactive-aim baseline75680/wrapper82460 naturally0 at02:50:58.106111UTC, helpercc8f1bac, exact old cd672: all actual route/builders/queues inactive, public fresh independent aim. Existing cancelBlockWork false/no-op preserves target at532ms age, helper preserves438ms, central clears404ms, each below600ms natural expiry and unchanged refresh.88 contiguous ticks/FPS30/HP20/no body displacement. Independent11328/wrapper106524 naturally0 at02:51:28.060862UTC, audit031d6b8a. Actual9.0s film and retained failed4.3s preparation page each individually opened; seal53556/wrapper160724 naturally0 at02:52:52.087889UTC, reviewdd21c72c. Earlier Integer150/double API preflight failed before any successful poke/sample/cancel and remains1; prospective float150.0 correction only. This is a synthetic independent-aim primitive, not a live combat fight or full59 cause.
- Central stop now also stops Bridge/Pillar/SwimOut only when actually active, following baritone PathingBehavior353..366 owned-input cancellation; inactive builders previously cleared aim/keys unconditionally. Still only three own Java files modified, no code commit/deployment/release. V2 clean scoped builder161520/wrapper153148/unified52746 active from02:55:23.711342UTC, helper90eac985, navigation-cancel-build-v2-20261005-055526: e3a plus exact3 overlays, both actual mechanism reviews bound, only safe prior owned Minecraft mapping cache reused; no project classes/task history/IDE bins,2CPU/offline. Prospective verifierdf6b38b8 and central/helper six-fixture actors/audits unexecuted. Repeat independent aim, block work/placing/drift/nav/craft/lava/native and actual films before committing/releasing. Actual checkpoint budget14103MB/15GB,108GB free; no pruning.

- V2 clean scoped build161520/wrapper153148 naturally0 at03:11:43.010153UTC,18 tasks. Independent verifier123408/wrapper93948 naturally0 at03:11:55.675535UTC: exact candidate0ce8b8f6,744 source/build identities,2213 recursive classes, only3 owner families/no adds/removes. All critical remapped methods actually inspected, generated siblings symbolically equal; seal159812/wrapper114764 naturally0 at03:12:47.729963UTC, actual-bytecode-review4abed78e. Both active-builder ownership guards and block-work cancellation present. No Java commit or stable release yet.
- Deployment preflight111908/wrapper21568 naturally1 before any client/junction/copy/recreate because checkout compose.test is CRLF while Git archive is LF. Original rejection preserved; read-only comparison proves identical normalized content and no Git diff. Prospective Git-blob-aware comparison only, helperaae34d19. Corrected109352/wrapper93484 naturally0 at03:15:08.228463UTC: exact0ce8 tester1 loaded/offline/inactive, server IDs/root build jars/tracked deploy script unchanged, existing routine/--no-deps/GPU0/stale0. New owned archive deploy/run junction points to root bench; never recursively prune through it.
- Sole active prospective cancellation six127080/wrapper154328/unified53608 from03:15:24.310588UTC, navigation-cancel-six-20261005-061524. Alternating central/helper3 each, actor124a13e9/auditor403ceef8, exact fixed payload, same public obsidian/stone-pick2s then singlecancel/fixed10s, actual jobcounter1/no queue-attack-aim/no-op cleanup/FPS20/HP20/trace/runtime/source guards. First failure retained/no retry. Independent verdicts/all6 actual films pending, then independent-aim/placing/drift/nav/craft/lava/native regressions. Other WIP untouched; no full59 cause/rate/release claim.

- Cancellation six127080/wrapper154328 naturally0 at03:25:41.800697UTC; all12 actor/auditor exits0. Central/helper3 each: actual jobcounterdelta1, every later queue/attack/aim0, fixture cleanupfalse, median29.5..30FPS/HP20/displacement0/258..270 contiguous end ticks. All six full-duration1s original-detail pages individually opened: mining outline/swings stop, intact obsidian, full hearts/menus; green debug guides remain and are not active mining evidence. Seal55500/wrapper166588 naturally0, actual-film-review62042353. No original full59 cause/rate/live-combat claim.
- Inactive-aim fixed actor167644/wrapper40064 naturally0 at03:31:12.329507UTC; independent49376/wrapper134216 naturally0 at03:32:10UTC, audit9c3c241f. All three no-route public fresh-aim arms preserve targets before600ms expiry (219->488,135->404,134->404ms),85 continuous ticks/30FPS/HP20/displacement0. Actual9.1s film page individually opened, turns then menu; seal165008/wrapper58928 naturally0, actual-review176c2aa6. One primitive fixture, not live combat or a rate.
- Exact replay client tick/drift handling/queue predicates/mining admission symbolically unchanged; explicit UTF-8 verifier58276/wrapper8836 naturally0, replay-contracte2dab953. Initial raw output comparison1 retained (em-dash decoding). Battle tests remain separate. Sole adjacent42 actor146848/wrapper146164/unified91429 active from03:33:26.587904UTC, helpera9176e07: six craft/flat/stair/descent/break/bridge/gaps rounds, existing objective gates/defaults/FPS20/source744+runner/runtime, firstredstops/no refresh. Earlier unexecuted preparation globally altered24 substrings in hashes; caught before launch and superseded by bounded substitution. Current exact candidate identity/code scope verified. Independent42 audit/all films/repeated real lava/native/stable release remain pending; foreign WIP untouched.

- Adjacent42 actor146848/wrapper146164 naturally0 at04:25:41.396415UTC: all42 original objectives pass, minimum average28.5FPS. Independent90340/wrapper155468 naturally0 at04:28:42.912584UTC, helper013f9be6 verifies exact0ce8/compiled744/runner/runtime/defaults/sampledHP20 and accepted scanner completion, then extracts42 full-duration fixed2s pages. All42 pages individually opened; table GUI12.5s closed14.5s in every craft, stairs/descent/dirt clearance/bridge/gap crossings and full hearts recorded. Longer bridge endpoint views and remaining replay/debug overlays in repetitions5/6 are explicitly retained, not a hold-free or active-cancel claim. Seal135928/wrapper87060 naturally0 at04:30:43.636756UTC, actual-reviewSHA7ed95b5f6b5623d985bd094902ab1a70edf89b254f76e48ffbd5c6db9fcc3f6e. Arena coverage only; original full59 cached cause remains open.
- Sole new lava-six parent117216/wrapper83556/unified67036 started04:31:13.556999UTC, logged-job-20261005-073113-83556, helpere7bdfedc; directory navigation-cancel-lava-six-20261005-073113. Original cp70/fixed90s protected Idle/new filled lava bucket/active+wholeFPS20/HP20/full trace/runtime/source744/working runner guards/offline25/owned light end snapshots; direct Near text/reflected child/actual ticks, sparse1Hz occupancy retained separately, actual cancellation deltas observational. First red/INVALID stops without replay/refresh. Actual checkpoint list14103MB/15GB and108GB free, no pruning. Outcomes/independent audits/all films pending, then active-builder/executor placement/native regressions before source commit/stable release. Foreign WIP preserved.
- Edited cancellation milestone has only nonheavy preparation in reports/hf/navigation-cancel-milestone-20261005, HyperFrames0.8.127/55s brief/design/storyboard/source review, local licensed fonts/GSAP and three retained recordings. Stage91196/wrapper88824 naturally0 at04:15:04.615284UTC, provenance3e730add. Initial media adoption hit shared npm lock ECOMPROMISED, a probed cache alias had no CLI; original failures retained without removing global locks/cache. Actual complete cached0.8.127 CLI adopted three clips locally. Baseline and fixed mining contact pages actually reopened for edit selection; new lava/adjacent clip selection follows completed actual audits. HTML/check/snapshot/render/delivery remain unexecuted; no heavy video during FPS-sensitive gameplay, no provider generation or new Telegram send. Existing10099 remains delivered.

### Owner-requested pause, 2026-10-05

- Owner explicitly requested a report and temporary stop. Goal status is PAUSED; no new game actors, builds, video checks/renders, releases or Telegram sends follow that request. The already-running final lava trial was allowed to finish its existing cleanup/checkpoint boundary, not replayed or interrupted.
- Lava-six117216/wrapper83556 naturally0 at05:06:31.514870UTC. All12 original actor/auditor jobs naturally0, six fresh cp70 tasks complete with a new filled bucket, minimum HP20, active29.5..30FPS/whole29.5..30FPS, actual Near ticks25..26, complete declared source744/runner/runtime/offline25/owned end-checkpoint gates. Observer first-finish1.529875..1.612619s is not an exact film pickup timestamp or an old/new speed comparison. All six films remain UNREVIEWED; extractor24cf5cec/seal373fc10d were not run. Original full59 cached-parent cause remains open.
- Latest cancellation change remains exactly three own uncommitted Java files: central/helper stop calls existing cancelBlockWork, only active builders receive stop, actual abandoned-job counter added. Clean isolated candidate0ce8 is deployed and independently bytecode-audited; explicit mining-stop6/6, fresh-aim three-arm fixture and adjacent42/42 have completed independent audits and actual film reviews. Public builder cancellations, executor placeQueue cancellation and a new native15 on this candidate are prepared but UNEXECUTED. No stable cancellation release exists.
- Nonheavy report preparation created payoff/comparison/regressions scene HTML and staged two already-reviewed adjacent clips. Stage142064/wrapper127040 naturally0 at04:55:21.177957UTC, helpere988277f. These scenes have not been checked/rendered; checkpoint/end scenes and final assembly are incomplete. Prepared native helper9c0f096d/auditor279f77a2 and executor-place helperecb95097/auditore7229444 were never launched. Preparatory file creation is not gameplay coverage.
- Verified GitHub still publishes v0.95.55 and v0.95.56 with the correct1.21.11 assets. Three own Java overlays, all foreign WIP and private preparations remain preserved. Pause is not task completion or hardware failure. Continue only after a new owner instruction, beginning with the retained lava films and the unfinished cancellation validation; never automatically revive historical requests or resend delivered reports.

### Owner-authorized release of current result, 2026-10-05

- Owner explicitly requested saving/pushing and releasing the current result, then returning to pause. This authorizes only the bounded release, not the prepared builder/placement/native campaigns or unfinished video. Version0.95.58 reserves the existing0.95.57 draft for its excluded unfinished water work. Commit exactly the three reviewed cancellation source files, the version and honest release notes; preserve the owned video draft separately and leave unrelated WIP intact.
- Release compilation/publication must use a new committed-source archive, preserving the immutable0ce8 candidate and original measured inputs. Compare all recursively bundled classes and metadata before the scoped1.21.11 Gradle publication. Main and1.21.11 must name the same committed source. No claim that full59, the complete game or pending validation/video is finished.
- Saved owned source, version/release notes and explicitly unfinished video draft in0f0322f14abda0944ebd8642ecf14e25878d491c; atomic push synchronized main and1.21.11. All744 tested source/build inputs match after line-ending normalization and exactly the version-only0.95.56->0.95.58 change. Eleven unrelated working files retain their original hashes and remain outside the commit/archive.
- Fresh committed archive navigation-cancel-release-20261005-084155: clean0 at05:44:37.166646UTC, scoped1.21.11 build0 at05:58:21.756813UTC. All2213 recursive classes are byte-identical to tested0ce8, metadata0.95.58; release JAR SHA256cca97264ac5c5114fab66705b6618026edd6d13a58cc129bc696bc547edc1602. No stale IDE bins, previous project outputs, live debugger, foreign source, gameplay or deployment changes.
- Scoped Gradle githubRelease0 at06:01:05.240077UTC; post-publication2213-class identity remains exact. [v0.95.58](https://github.com/3ndetz/unionclef/releases/tag/v0.95.58) published06:00:28UTC with unionclef-1.21.11-0.95.58.jar, including nested Tungsten. Public verification92584/wrapper162352 naturally0 at06:02:33.159390UTC confirms tag0f0322f1 and downloaded asset SHA256 above; public-release-proof.json retains the receipt. Initial new verifier incorrectly expected a separate Tungsten asset, exited1 before downloading; corrected packaging expectation matches both the actual nested payload and preceding0.95.56 release. Original failed terminal retained, no publication retry or asset mutation.
- Bounded release is delivered. Return to the owner's pause; no pending game/video campaign or Telegram resend launched. All earlier coverage limits remain open and are explicit in0.95.58 notes.

### Owner resumed the work, 2026-10-09

- Owner asked to continue and to publish a short Cave Johnson-style video about the improvements (reference: `reports/pitch`). UNIONCLEF-HARD (codex, same checkout) was told by ping-peer not to launch actors/builds/commits meanwhile; its water WIP stays untouched. A sub-agent builds the video in `reports/hf/cave-johnson-0.95.58/`; gameplay waits until its render ends (FPS gates).
- Six cancellation lava films reviewed: whole-duration 4s contact sheets in `deploy/runner/artifacts/lava-six-review-20261009/`. Every film shows the protected idle, a short dig at ~110s, a filled lava bucket in hand at ~1:52 and a menu exit; full hearts, no unexplained hold. `navigation-cancel-lava-six-20261005-073113/actual-film-review.json` (SHA 795d8d4f) records it and unblocks the prepared builder-six v2, executor-place and native15 campaigns, in that order.
- Bench containers (uctest-server, uctest-gamer-server, uctest-mc-tester1) were found exited (137) three days ago; restart with `docker start`, no recreate.

- Cave Johnson report `reports/hf/cave-johnson-0.95.58/` (77.9 s, script/clips listed in that folder) reviewed on its contact sheet and delivered: Telegram 10100. Direct api.telegram.org timed out from the host; the host HTTP proxy configured for le_bot (TG_PROXY) worked. Never resend 10100.
- Builder-six v2 on 0ce8 stops at trial 1 (bridge), original failure retained: after ONE central stop at 2.42 s the bridge is inactive and sneak is released but backKey stays held; the body walks backwards off its own bridge, MLGBucketTask fires, y -60 -> -248, "fell out of the world" in the film. Cause: `BridgeTask.stop()` releases sneak/forward/use/sprint, not backKey, which the later backplace (BridgeTask.java:230-233) presses. Pre-existing, not a 0.95.58 regression (the old unconditional stop called the same list). PillarTask/SwimOutTask release every key they press.
- Fix: BridgeTask.stop also releases backKey (baritone PathingBehavior.java:122,132 clearAllKeys). Isolated build `deploy/runner/artifacts/bridge-backkey-build-20261009` = HEAD 26f616ca + this one file; foreign WIP excluded. New runner `run_builder_cancel_20261009.py` takes the loaded candidate SHA and adds a post-stop gate: body stays on the floor (y >= -60.5).

- Candidate ad57cd58 (jar of that isolated build; remapped BridgeTask.stop verified with javap to release field_1881 = backKey) deployed as the only unionclef jar. Builder six 6/6 PASS (bridge/pillar x3), post-stop drift <0.04 blocks, 30 FPS, all six films reviewed (`artifacts/builder-cancel-six-20261009-backkey`).
- Executor placeQueue fixture never reaches the executor: with its pinned fastBlockFirst=false the planner finds "No block path" over the open 5-gap; with defaults the body jumps it; with nav_bridge walls MovementQueue places 2 blocks then jumps. Re-targeted to stop while MovementQueue places: first run failed only on the leftover "executor exposure" gate (behaviour correct, retained), gate widened to executor-or-queue, then 3/3 PASS at 29-30 FPS. The executor placeQueue path itself stays untested under defaults.
- Native15 from full59-before-portal: GAMER_SMOKE PASS, 0 deaths, 30 FPS, iron ore 47.5 s / iron 117.7 s, film reviewed. ~10 min of it is the night shelter during a daytime thunderstorm (canSleep is true in any storm) -> new TODOS item.

- Released [v0.95.59](https://github.com/3ndetz/unionclef/releases/tag/v0.95.59): fix ce8b9580 (+ TODOS line-ending repair b61a7bd1), tag b61a7bd1 on main/1.21.11. Release built from a fresh archive of the committed HEAD (`artifacts/release-0.95.59-20261009`); all 2213 recursive classes byte-identical to the tested ad57 candidate, only fabric.mod.json differs. Published asset unionclef-1.21.11-0.95.59.jar SHA f1e44213, re-downloaded and matched.
- Next: edited Cave Johnson 0.95.59 video (sub-agent), then the storm-shelter TODOS item with evidence.
- 0.95.59 video delivered: Telegram 10101 (sources `reports/hf/cave-johnson-0.95.59/`, commit 78c9565c). Never resend 10100/10101.

### Host crash, resumed 2026-10-13

- Host machine died. After restart local main == origin/main == 78c9565c: nothing lost. The shell (pac-bridge:8790) refuses connections, so no git/Docker/build/test is possible; only file reads/edits.
- Storm-shelter A/B prepared, UNCOMPILED: `TungstenConfig.nightShelterInStorm` (default true = shipped behaviour), `WorldHelper.isShelterNight()` (canSleep() when on, time-of-day window only when off), used by `NightShelterTask.isFinished` and the shelter entry in BeatMinecraftTask (the bed/sleep branch keeps canSleep()). TungstenConfig also holds UNIONCLEF-HARD's water WIP: stage only this hunk (git apply --cached of a one-hunk patch), never `git add` the whole file.
- When the shell is back: (1) compile an isolated build = HEAD + these three files; (2) start the bench, confirm the deployed jar; (3) paired 15-min native runs from one checkpoint that hits a daytime storm, arms interleaved ON/OFF/OFF/ON (CHECKLIST 4q/4r), outcome = rungs and deaths and damage taken, not stall time; (4) decide the default from that, then the full59 lava stall.

- Shell back 2026-10-15. Isolated build `artifacts/storm-shelter-build-20261015` (HEAD 78c9565c + my storm-shelter hunks only), jar c63a3f0a: vs 0.95.59 only TungstenConfig/NightShelterTask/BeatMinecraftTask(+inner)/WorldHelper differ. Deployed as the only unionclef jar.
- gamer_smoke gains `--tset KEY=VALUE` (asserts the pin took, resetcfg in finally) and `--weather KIND[:TICKS]`.
- Storm A/B `artifacts/storm-ab-20261015`, 15-min native from full59-before-portal, thunder:6000, arms on/off/off/on: all PASS, 0 deaths, 29-30 FPS. on: items 146/393, dmg 5/0, 7 idle polls each (shelter); off: items 290/72, dmg 6/6, 0 idle polls. No winner, default stays true.
- Run 3 (off) stalls 11 min at (-184.5,49,1029) under Construct Nether Portal -> "Getting within 7 blocks of -114,44,1070": busy (pdEnter ~450, mqSteps ~110 per 22 s poll), camera spinning, water source beside a narrow shaft marked red, chat looping "Duct tape: Refreshing inventory again". Same class as full59. No checkpoint (I ran with --checkpoint-every 0, wrong per 0a); next: reproduce with dense checkpoints + movement trace.

- Repro with checkpoints every 2 min (`artifacts/portal-stall-repro-20261015`, after pruning 9 duplicate/teardown checkpoints, 13989 MB): three runs, three different paths, all ending in Construct Nether Portal -> Collecting lava (run 1 wandering for liquid at y -56, run 2 standing 3.5 min beside its pool, run 3 slow casts). Run 2 film: "Getting within 1 blocks of (-110,45,1072)" -> "MovementQueue: next movements are lethal (hazard)" -> "FastNavigator: no progress" -> shimmy, 1.5 blocks from the pool.
- Diagnosis: CollectBucketLiquidTask.isSafeSourceLiquid accepts a source with a lava SOURCE above it. Its target (-110,44,1072) sits under the pool surface; the SOURCE_ONLY ray always meets the upper source, getReach is never true, and the fallback GetCloseToBlockTask(blockPos.up()) asks to stand within 1 of a lava cell, which every route refuses. Live probe from cp1015-1415-t715 did not reach the same state (resumed world regenerated that lava; bot went hunting), so the mechanism is read from code + film, not a live readout.
- Fix (uncommitted): reject a source whose block above is a SOURCE of the same liquid (flowing liquid stays transparent). Isolated build `lava-submerged-build-20261015` = HEAD 46506a34 + that file, jar f196f21e, deployed. Test: portal_lava_lake + three native15 from full59-before-portal with the before-arm settings (thunder:6000, nightShelterInStorm=false); before = the three repro runs, all stuck on lava. Sequential arms, not interleaved: say so in any claim.
- Separate open defect: ConstructNetherPortalBucketTask's approach (GetWithinRangeOfBlockTask(portalOrigin,7)) is never dropped on a progress failure because the fallback requires currentDestroyTarget != null (storm A/B run 3, 11-min stall). Port baritone GetToBlockProcess.java:95-98,130-152 blacklistClosest after this.

- Submerged-source fix measured (`artifacts/lava-submerged-ab-20261015`, jar f196f21e): portal_lava_lake PASS, portal lit 99.7 s, 0 deaths, 29.6 FPS. Native15 x3 with the before-arm settings: lava bucket in the end inventory 2/3 (before 0/3), no 'lethal' replans, 0 deaths. Sequential arms, not interleaved.
- After-run 3 stalls 12 min at the SAME shaft cell (-184.5,49,1029) as storm A/B run 3, under Construct Nether Portal -> 'Getting within 7 blocks of -110,44,1062': the portal-approach defect, now with checkpoints (every 3 min) in that run.

- Portal-approach latch: ConstructNetherPortalBucketTask cancelled the route every tick once its progress checker failed during the approach (failed() stays true until reset(); the branch reset nothing without a destroy target). Trace from cp1015-1611-t199: ~2950 ticks, forward held, queueIndex 0/1 of 11, driveAge 1-2 ms. Fix: reset after handling; an un-invested approach failure rejects that lake (seeded as explored in findLavaLake) and wanders (baritone GetToBlockProcess.java:95-98 blacklistClosestOnFailure). Jar e1f03818 (`portal-approach-build-20261015`).
- Same checkpoint before/after, 5-min resume: before frozen in one cell all 5 min; after 2/2 leave the shaft and descend (FAIL only on the 5-min no-new-rung window). portal_lava_lake PASS, lit 88.9 s. Native15 x2 from full59-before-portal: run 2 PASS 0 deaths; run 1 cast and lit the portal at the original full59 site and ENTERED THE NETHER, then died in lava on arrival ('tried to swim in lava') -> new TODOS item, not a regression.

- Released [v0.95.60](https://github.com/3ndetz/unionclef/releases/tag/v0.95.60), tag 8ae769c4: built from a fresh archive of HEAD (`artifacts/release-0.95.60-20261015`), 2213 classes byte-identical to tested e1f03818, only fabric.mod.json differs; asset SHA 87d69d25 re-downloaded and matched. Video for it in progress (sub-agent, `reports/hf/cave-johnson-0.95.60/`).

- Nether-arrival repro: cp1015-1721-t599 was evicted by the checkpoint budget (folder hit 15.3 GB); pruned 22 obsolete repro checkpoints (13.9 GB). Replay from cp1015-1535-t605 (full59 site) did NOT reach the nether: ~4.5 min in PlaceObsidianBucketTask, 6499 trace ticks in its GetToBlockTask (lava stand) while the body sits on the stand (-290,52,963) 1311 ticks -> InteractWithBlockTask CANT_REACH -> GetAdjacentToBlockTask walks it off -> back to the stand.
- Block dump from cp1015-1859-t287: obsidian at (-289,52..54,963) = left side of a frame with origin y52; the task casts (-289,51,963) = left side of origin y51. Two frames one block apart: a new task instance (portalOrigin is a field, lost on any interruption) re-searched and landed one block off; the old obsidian blocks the ray from the stand to the face below. This is the full59 portal-site mechanism (39 min there originally).
- Fix (uncommitted): before the lake search, findPartialFrame scans r16/h8 for obsidian, tries each in every PORTAL_FRAME slot, takes the origin with the most frame cells cast (>=2, interior clear, nearest on tie) and resumes it. Build `frame-resume-build-20261016`.

- Frame-resume v1 (player-centred scan) never fired: t605 world already holds the y52 frame (block dump over 4 min: obsidian (-289,52..54,963),(-289,52,966) unchanged), but the search runs while the bot is away mining; findPartialFrame called live via reflection returns (-289,52,964) near the site and null away from it. v2 also scans around the site the lake search picked. Jar 31f35bc6.
- v2 from cp1015-1535-t605: 2/2 'Resuming the portal frame already cast at -289,52,964 instead of a new one at -289,51,964', frame finished, portal lit, NETHER ENTERED (pos ~(-37,75,130)) in both; before 0/3 (old-jar replay + two v1 runs circling at the cast). portal_lava_lake PASS 97.6 s. Run 2 later 'shot by Piglin' in the nether (no gold armour) -> nether survival item.

- Released [v0.95.61](https://github.com/3ndetz/unionclef/releases/tag/v0.95.61), tag 072922ac: fresh archive build, 2223 classes identical to tested v2 31f35bc6 except fabric.mod.json; asset SHA 76bbb677 re-downloaded and matched. Video in progress (sub-agent).
- Next: nether survival from a nether-arrival checkpoint (lava sea arrival, piglins without gold armour).

- Nether survival from nether-fresh x3 (`artifacts/nether-survival-20261016`): all three hit 'Getting food: the Nether stock ran out' -> CollectFoodTask hunting hoglins: one slain by Hoglin, one at 1.6 HP, one shot by Piglin. The bot arrives with ~24 food units because BeatMinecraftTask's 'Going to Nether' branch does gatherResources.clear(). The ~2-min stand at (9.4,70,93.6) is the deliberate 'Waiting for endermen to spawn'.
- REJECTED, not committed: gate the trip on >=40 food units ('Packing food for the Nether', CollectFoodTask(80) before goToNetherTask starts). Three runs (`artifacts/nether-food-ab-20261016`, jar 15842c9f): 0/3 reached the nether, food unchanged at 5 mutton, CollectFoodTask 'Exploring outward' stood still for 3.5-6.5 min at a time, one drowned death. Around this site there are no animals; the gate trades hoglins for an overworld stall. Client restored to release 0.95.61 (76bbb677). The 'Exploring outward' stand is its own defect.

- 'Exploring outward' 6.5-min stand (f59-1) is really NightShelterTask at night in the middle of a lake: 'No place to dig in for the night in nearby loaded terrain' -> returns null -> floats till morning (another run 'impaled by Drowned'). Shipped in 0.95.61.
- Tried: when no site, heightmap-scan dry land (r48) and GetToAnyBlockTask there. Interleaved before/after/after/before from cp1015-2247-t609 (`artifacts/shelter-land-ab-20261016`): the branch fires (~2000 ticks heading for land, swims ~40 blocks to the shore) but the body then freezes at the bank with jump+sneak held for ~1300 ticks (navigator on, walker/queue/executor off); water time 97%/86% vs 98%/98%. No outcome win yet -> NOT committed; saved as nightshelter-dry-land.patch. FastNavigator.steerTo's sneak is tick-capped, so the held J+C comes from the water-handling side (GetToAirTask/WorldSurvival/MovementSwim), which is UNIONCLEF-HARD's uncommitted water WIP area.

### Owner: finish the night-in-a-lake fix, then continue autonomously (2026-10-21)

- Bench restarted after a host reboot; the owner's own TLauncher Minecraft holds host port 25350, so tester1 was recreated with UCTEST_MCP_PORT=25351 (compose --no-deps; MCP port only, tests unaffected). The owner's game was not touched.
- InputControls gains waterKeyHolders (caller frame of every JUMP/SNEAK hold while touching water), the forwardStealers pattern. UNIONCLEF-HARD's WIP already names the same symptom ('food-bank stall held JUMP+SNEAK while grounded in water') with pillarUsesSwimInputInWater (committed, default false).
- Dry-land shelter fallback + instrument, jar 1df89835, four interleaved lake replays from cp1015-2247-t609 with pillarUsesSwimInputInWater ON/OFF/OFF/ON (`artifacts/bank-exit-ab-20261022`): all four end on dry land; runs 1-2 invalid (sank during the harness setup window before @gamer, reset to spawn); runs 3-4 reached the shore and dug in (3191/1988 dry shelter ticks, HP20). No J/S hold in water recorded; the flag made no visible difference. Across all after-arm runs: 2 reached land and sheltered, 2 (2026-10-16) froze at the bank; before: 0/4 left the water. Committed.

- Gold-helmet A/B from nether-fresh (gamer_smoke --grcon, `artifacts/nether-gold-ab-20261022`): 4/4 died within 6 min -- gold: slain by Hoglin, fell from a high place; none: fell from a high place, slain by Piglin. The falls are hoglin throws. The helmet only removes piglins.
- CollectFoodTask declines hoglins unless the bot has an iron+ sword/axe AND wears an iron+ chestplate (then the existing 'go to the Overworld for food' fallback). Jar 03cb8dea. Interleaved after/before/before/after from nether-fresh (`artifacts/hoglin-gear-ab-20261022`): before 2/2 died ('fell from a high place', 'doomed to fall by Hoglin'); after 1/2 -- the death followed a MobDefense piglin fight, no food task; the other went back to the Overworld for food, PASS, 0 deaths. Committed. Next: gold against piglins.

- Gold helmet before the nether trip, on a 360 s budget (TaskCatalogue golden_helmet: mine, smelt, craft; skipped once the trip has started). Jar of `gold-helmet-build-20261022`. Two 15-min runs from full59-before-portal (`artifacts/gold-helmet-ab-20261022`): helmet made in both (~423 s and ~95 s), 0 deaths. Run 2 entered the nether at ~420 s and was alive at HP ~20 for the remaining 7+ min; every earlier nether replay (7) died or nearly died within 3-6 min. Run 1 was still heading for the portal at the end. In the nether run 2 stays in a small area around (-10..-23,32,120..135) on 'Going to biome' -- check as the next stall.

- Released [v0.95.62](https://github.com/3ndetz/unionclef/releases/tag/v0.95.62), tag 79333cac: fresh archive build, 2223 classes identical to the tested gold-helmet jar except fabric.mod.json; asset SHA 07488d99 re-downloaded and matched. Video in progress (sub-agent).

- 0.95.62 video delivered (Telegram 12786); its card says 'all valid' for the lake row, the caption gives the full 2-reached/2-froze count.
- Nether 6-min 'Going to biome' hold (gold-helmet run 2): entered without a crafting table, iron pickaxe wore out, stone pickaxe needs a table, nether wood is stems by the lava ('Blacklisting dangerous log', wandering). Tried: pack a crafting table before the trip (120 s budget). Two 15-min runs from full59-before-portal (`artifacts/trip-table-ab-20261022`): the branch never triggered (neither logged it), neither reached the nether (run 1 spent the 360 s gold budget, then DROWNED in GetToAirTask 'Digging up to air at -198,32,1062'; run 2 night shelter). Unverified -> NOT committed, saved as trip-table.patch. Client back on release 0.95.62.
- The drowning sits in GetToAirTask, which UNIONCLEF-HARD's uncommitted water WIP changes (79 lines; TODOS 'Air escape alternates digging and swimming').

### Owner: take over UNIONCLEF-HARD's water work (2026-10-22)

- Peer notified; handoff read (.local/handoffs/UNIONCLEF-HARD.md). Reviewed: GetToAirTask/WorldSurvivalChain air budget (exit priced, live air route kept; baritone PathingBehavior:196-224), GetRidOfExtraWaterBucketTask (keep one, empty extras against a reachable face), BlockScanner + ChunkBlockSnapshot (client-tick copies, worker off the live world), MovementSwim STEP_COST_TICKS, pillarUsesSwimInputInWater default true, NavWaterPillar in SCENARIOS.
- Build HEAD 3d64e311 + that work, jar 5c8d0f2b (`water-takeover-build-20261022`). nav 9/9 PASS incl. water courses (29-30 FPS); portal_lava_lake and craft_at_distant_table PASS. Drowning A/B from repro-drown-pre (cp1022-0007-t821 was lost to the trim): before 2 deaths in 1 of 2 (creeper, zombie; min HP 1.8), after 0/2 (min HP 11.2, 20); drowning did not recur in either arm; FPS equal per pair. repro-lake-night: 0 deaths. Native15 from full59-before-portal: PASS, 0 deaths, min HP 17.3, median FPS 20 (host loaded; pair FPS equal).
- checkpoint.py: repro-* names are never trimmed; five reproductions renamed (repro-lake-night, repro-full59-portal-site, repro-portal-shaft, repro-lava-pool, repro-drown-pre); 16 old full59-before-portal-resume-* copies deleted. Docs/notes that cite cp1015-1535-t605 now mean repro-full59-portal-site.

- Released [v0.95.63](https://github.com/3ndetz/unionclef/releases/tag/v0.95.63), tag 818e6f80: fresh archive build, 2225 classes identical to tested 5c8d0f2b except fabric.mod.json; asset SHA 4b48f14b re-downloaded and matched. Cave Johnson video delivered to Telegram. UNIONCLEF-HARD's 0.95.57 draft moved to artifacts/water-takeover-ab-20261022/.

### Continued autonomously (2026-10-26)

- nether-fresh copied to protected repro-nether-arrival-gold. Crafting-table value A/B there (pickaxes cleared by --grcon, table given vs cleared, `artifacts/nether-table-value-20261026`): inconclusive -- with a table the bot hunted endermen for pearls and never made a pickaxe; without one it tried to craft a stone pickaxe; it also carries planks/sticks. A missing table is not what holds the nether back -> trip-table.patch dropped.
- The trip-table run-1 drowning (old jar) film shows the dig/swim flip-flop ('swimming 14 blocks rather than digging 237 ticks' <-> 'digging up to air') that 0.95.63's priced air escape and kept air route target. drown_tunnel on 0.95.63: 4/4 PASS, min HP 20, air back to 300, 29.5 FPS (`artifacts/drown-repro-20261026`).

- Native30 on 0.95.63 (`artifacts/native30-0.95.63-20261026`): the CLIENT CRASHED at t~448 s -- crash-2026-10-26_10.32.08: NPE 'List.add because HashMap.get(...) is null' in InventorySubTracker.registerItem:191 via MobDefenseChain.hasShield (render thread); the maps were cleared between put and get by a concurrent updateState (JVM uptime 4 days, 7.1M ticks). The bench still read PASS after 25 offline minutes.
- Fix: Tracker.ensureUpdated and InventorySubTracker's readers/updateState/reset synchronized on the tracker. gamer_smoke: 3+ consecutive offline polls -> 'client left the game', no PASS. Jar b1dfb553 (`tracker-sync-build-20261026`): nav 5/5 + craft 2/2 PASS, native30 PASS, 0 deaths, no crash, 29 FPS (`artifacts/tracker-sync-test-20261026`). A rare race; the fix rests on its mechanism, not on the absence of a crash.
- Same native30: from t~1285 s the body holds (-213.4,24,1103.6) busy for 7+ min; never reached the nether in 30 min. Next item.

- Lava-search stand (native30 t>=1285 s, 'Searching for liquid by wandering' + 'Failed exploring' underground, a lake ~30 blocks off found by the portal's own world scan). repro-lava-search (copy of cp1026-1436-t1398) does not recreate it: resumed, BeatMinecraft re-plans food/tools; the in-trip state is not in a checkpoint.
- New course lava_far_lake (45 bedrock-capped lava sources within 8 blocks + open 5x5 lake 28 blocks off, @get lava_bucket). First A/B invalid: the kit's give put the bucket in the mainhand and the replace deleted it (fixed: mainhand first). Corrected: 0.95.63+tracker 3/3 PASS ~11 s, world-scan candidate 3/3 PASS ~11 s -> the scanner-40 hypothesis is wrong for this case; world-scan fallback NOT committed (lava-worldscan.patch). Field stall open; next hypotheses: water from the bot's own casts beside the lake failing the no-water-around check, or the task's per-instance blacklist after failures. Needs a live probe inside the trip state.

- Released v0.95.64 (tag 98f30daf): fresh archive build, 2225 classes identical to tested b1dfb553 except fabric.mod.json; asset re-downloaded and hash-matched. Video in progress.

### Cleanup, then the lava approach (2026-10-27)

- Owner asked for disk cleanup: 202 old checkpoints, 47 heavy untracked report dirs and every pre-10-26 artifact dir moved to M:\unionclef-backup (checkpoints/, reports/, artifacts/); C: free 162 -> 205 GB. Kept: full59-before-portal, nether-fresh, last, rung-*, repro-*, today's cp/artifacts.
- Native30 on 0.95.64 + first approach fix: stood t=976..1800 s at (-253.2,28,1099.4) on "Getting within 2 blocks of -252,26,1101" (blockPos.up() of the source). Probe (`artifacts/lava-approach-20261027/reach_probe.py`): approachGivenUp=0 -- Unstuck Chain interrupted every ~25 s and the clock reset on onResourceStart. Clock now survives restarts and pauses while not ticked. Checkpoint kept as repro-lava-stuck-cell.
- Resumed there, the iron pickaxe wore out 30 s in (vanilla inventory confirmed; tracker matched) and the bot spent 5 min on wooden_pickaxe with 64 cobblestone: the 410 stone-pickaxe step required miningRequirementMet(WOOD). Now also allowed with 3+ cobblestone. Repro10: stone pickaxe in the first minute, lava, portal, nether at ~4.8 min, 0 deaths (give-up not needed there).
- New course lava_boxed_source (nearest source sealed in bedrock, open source 18 blocks on): 0.95.64 0/2, new 2/2 ~34 s with the give-up line. craft 26/26, nav 5/5, native30 PASS 0 deaths 27 FPS (food-bound route, no portal reached). Commit e84b6d88.
- Released v0.95.65 (tag eb8bcc3d): fresh archive build, 2249 files identical to the tested jar except fabric.mod.json; asset b363706c re-downloaded and matched.
- Post-release repro10 on the published jar (`artifacts/video-0.95.65/repro10-release.*`): died at t=192 s in the portal-site pool. Film: obsidian cast failed -> TimeoutWander beside the pool -> EscapeFromLava; walker "wlk i1/2 d0.9 wp(-250,26,1105) g0 j0 v=0" -- canJump needs onGround, floating in lava never is. Release notes (repo + GitHub body) amended with the death.
- Fix: BlockPathWalker holds jump in a liquid below its waypoint (baritone Movement.java:125-127), lever walkerJumpsInLiquid. Courses: escape_lava_step (1-deep, passes on both: on the pit floor the bot IS on ground), escape_lava_deep (2-deep, no kit: 0/3 old, 0/2 new -- block route dead-ends, physics search cannot leave lava; three causes in Node -- lava nodes and children pruned, floating gets the airborne generator with no jump, 2e6/tick swamps the heuristic -- patched in `artifacts/lava-approach-20261027/physics-lava-escape.patch`, moved the failure from "Ran out of nodes" to "no route within 2000 ms", still 0/2, NOT committed; course is info), escape_lava_deep_kit (cobblestone kit, gate escape <= 20 s): pinned off 43.7/27.9/24.0 s, on 8.7/15.7/6.0 s. craft 29/29, nav 5/5. repro-lava-stuck-cell x2 on the fix: 0 deaths, both in the nether. Commit 9ec6bf2d.
- Released v0.95.66 (tag a5309c8e): fresh archive build, 2249 files identical to the tested walker jar except fabric.mod.json; asset fb76ef25 re-downloaded and matched. Cave Johnson video for 0.95.65+0.95.66 made by a subagent (reports/hf/cave-johnson-0.95.66, commit 00f13be8), sent to Telegram (msg 12819).
- EscapeFromLavaTask eats while escaping (holds use with food when hunger < 20). Tried "eat only out of lava" (lever lavaEscapeEatsOnlyOutOfLava) on new course escape_lava_deep_fed, 8 runs per arm: no win (both arms bimodal ~5 s / ~15 s; the new arm had one run stuck at the pit centre = the escape_lava_deep mode). Not committed; patch in `artifacts/lava-eat-20261027/`. The bimodal escape time and the stuck mode are the open lava-escape item.
- Isolated build recipe from this shell (Git Bash on Windows): `export MSYS_NO_PATHCONV=1` first, or docker gets `-w W:/`; mount `C:/Repos/pet/unionclef/.gradle/jdk21:/jdk21` and `C:/Users/jayra/.gradle:/gh`.

### Owner: review and merge open PRs (2026-11-23)

- One open PR: #35 alteralto/agent-flight "Elytra autopilot and agent tools for shared servers" (77 commits, +9099/-18, 53 files, base 3ece419b, 3 commits behind main). The fork's other branches (elytra-route-search, pyhtun, 2026-11-01) carry no change the PR lacks (git cherry: only early squash/wip commits whose features are in the PR); agent-flight (head fc77040f, 2026-11-09) is the newest.
- Review: mostly additive and default-off (elytraSolver, elytraRouteSearch, breakOnlyNatural, hideModChat). Fall watch acts only with an elytra worn. Owner: voiceUdpPort default stays. Fixed in the merge: NoBreakGuard read allowBreak, which canReach(withBreaking=false) clears for up to 3 s -- ordinary mining would be refused meanwhile; it now reads its own TungstenConfig.noBreakPolicy, set by setBuildPolicy (two-argument form keeps the current policy). run_suite gained the PR's elytra suite.
- Build: the shared gradle home now fails to configure any project (AGENTS.md "HOW to compile", trap 4); built with a copied home `artifacts/gradle-home-20261123`. Bench on the merge build: craft 30/30 gates (escape_lava_deep info-fail as before), nav 5/5, elytra_rings 2/2, elytra_500 2/2 (elytra_follow needs tester2, not run).

STOP CONDITION CHECK:
- Is the work actually finished?        -> no
- Is the END GOAL reached?              -> no (@gamer plays the whole game on tungsten, baritone deleted)
- Did the customer say to stop?         -> no, resumed 2026-10-09
VERDICT: CONTINUE.
