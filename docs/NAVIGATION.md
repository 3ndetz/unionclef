# How the bot moves — the engine map

> This file exists because on 2026-07-27 a whole session was spent reworking "the
> pathfinder" and the bot's behaviour did not change at all: the engine that was reworked
> is not the one that drives the bot. It took an experiment to find that out. If this file
> is out of date, fix it first.

Everything below is **measured**, not assumed. Intermediate hypotheses that later
measurements disproved have been deleted rather than left to mislead.

---

## Short answer

One `;goto` starts **two independent pipelines at once**, and the one that moves the bot is
not the one computing the "real" route.

```
;goto X Y Z
   │
   ├── PIPELINE A (fast — this is what walks)
   │      FastNavigator ──> FastPlanner            (plans a leg)
   │                            │
   │                            └──> BlockPathWalker.startBFS(leg)   ← MOVES THE BOT
   │                                 (walks the cells it is GIVEN;
   │                                  it has no search of its own)
   │
   └── PIPELINE B (slow, the "proper" one)
          PathFinder.findBlockPath
             ├── FastPlanner              (used if it finishes inside 250 ms)
             └── BlockSpacePathFinder     (legacy fallback)
                        │
                        └──> PathFinder (physics A*, simulates the player)
                                 └──> PathExecutor (replays the recorded inputs)
```

Both pipelines write **the same movement keys**. Whoever wrote last, wins.

**Pipeline B no longer races pipeline A.** While the navigator drives, `GotoCommand` does
not start its own search for the final goal: the navigator owns the route and asks physics
only for the segments it cannot walk itself. An earlier attempt at this looked like it
proved the two pipelines were load-bearing for each other, because it broke `nav_gaps` —
but the real cause was that the same edit also skipped the `EXECUTOR.cb` retry callback, so
nothing continued the goto after a segment finished. Skipping only the SEARCH regresses
nothing and is what finally let hand-offs fire.

## WHICH ENGINE CAN DO WHAT — read this before deciding who owns a manoeuvre

Pointed out by the user on 2026-07-30 after a session was spent working around it, and
verified in the code rather than recalled. **The two engines have DISJOINT capabilities, and
every hard course needs both.**

| | swim / dive / enter+exit water / ladder / slime bounce | break / place blocks |
|---|---|---|
| **physics engine** — `PathFinder` + `Node.getChildren` + `path/specialMoves/` | **YES, implemented and live** | **NO — no such move exists** |
| **block engine** — `FastPlanner` + `BlockPathWalker` / `PathExecutor` | badly, bolted onto the waypoint walker | **YES** |
| baritone / shredder (reference) | no physics simulation at all | yes, this is how it reaches anywhere |

The physics side really does swim. `path/specialMoves/` contains `SwimmingMove`,
`DivingMove`, `EnterWaterAndSwimMove`, `ExitWaterMove`, `ClimbALadderMove`,
`JumpToLadderMove` and `SlimeBounceMove`, and they are NOT dead: `Node.java:163` calls
`SwimmingMove.generateMove` from physics move generation, and the move drives a simulated
player through `PathInput` while tracking `agent.swimming` / `agent.isSubmergedInWater`. It
simulates the real body, which is why it can hold itself in water at all.

What it cannot do is BUILD. There is no `PlaceMove`, `BreakMove`, `BridgeMove` or
`PillarMove` in `specialMoves/`, and neither `Node.java` nor any move in that package
mentions `toBreak` or `toPlace`. Breaking and placing exist ONLY on the block side.

### The THIRD generator, and what it could not do until 2026-08-06

The table above has two rows because the block side was read as one thing. It is two. The
altoclef drive does not call `FastPlanner` first — it calls `CombatPathfinder.findPath`, a plain
grid BFS, and only falls through to the others when that returns nothing usable. So the generator
that decides most of a playthrough's steps is a third one, with its own capability list:

| `CombatPathfinder.getWalkableNeighbors` | walk / step up / step down / cardinal parkour | water | break / place |
|---|---|---|---|
| before 2026-08-06 | yes | **NO — every neighbour failed for want of a floor** | no (separate hooks) |
| after | yes | yes, when the search STARTS in liquid (six directions) | no (separate hooks) |

`isWalkable` demands a solid block underneath, which is right on land and fatal in open water: a
swimming bot found no neighbour at all, the route came back one cell long, and the drive had
nothing to execute. It printed `primDrive gridBFS sz1` in the hundreds and the run reached nothing.
The search now says why it cannot expand (`BFS stuck at x,y,z — dir:reason`), which is how this was
found at all, and a search that begins in liquid expands six ways because getting OUT of water is as
often vertical as sideways.

`SmartMoves.generate` — the OTHER neighbour generator, behind the `smartMoves` flag — still has
exactly this gap: walk, jump-up, descend and parkour, and nothing else. Turning it on cost
`nav_water` three runs out of three. It is the same defect in the fourth generator, and TODO G-0.1
holds the measurement.

### What the QUEUE will and will not run

`MovementQueue` types each edge and runs a movement class per shape. There is no `MovementParkour`,
so a route containing a running jump — which `CombatPathfinder` happily produces, four blocks across
and one up — used to fall through to `MovementFallback`, a dumb steer that walks at the gap and
fails its own no-progress check a second and a half later, forever. The queue now truncates at the
first shape it has no class for and hands the tail back; a route whose FIRST edge is a jump is
refused outright, which sends it to the walker, the thing that can actually clear a gap.

#### What the refused edges ACTUALLY are (counted 2026-08-22, not inferred)

The shapes the queue truncates on were tallied on the navigation repro rather than guessed from
one edge:

```
0,0,-6 x208   0,0,-4 x13   0,0,4 x8   -4,0,0 x8   -2,0,0 x5   -3,1,0 x5   4,0,0 x5   2,0,0 x3
```

Every one is a straight line along a single axis, and the dominant one is **six blocks in one
hop**. There is no six-block jump in this game, so these edges are not movements at all: the
planner hands over **coarse waypoints** with the cells between them omitted, and the queue, which
types one edge at a time and knows only unit steps, has no class for any of them.

Two consequences worth keeping:

- **"The missing class is parkour" was wrong**, and this is why `queueParkour` moved `mqNoClass`
  by nothing (477 against 479). It added a capability for a shape that was not arriving.
- **Refusal is the ordinary case, not a race.** Single runs measure `qShort=4397` and
  `qNoClass=1204` against ten accepted starts, and on some ground `mqStarted` is **zero** for a
  whole run — the queue never drives at all and `BlockPathWalker` does. The comment in
  FastNavigator that called a refusal "the plan changed shape under us" was describing an edge
  case that is in fact the main path.

Putting the missing cells back was tried (`queueExpandsStraightRuns`) and **refuted**: four
fifths of the cells inside those legs have no floor, because a coarse waypoint run over a gap is
a BRIDGE. Expanding it hands the queue a corridor of bridges to build with an empty inventory —
six thousand cells expanded, seven hundred routes started, eighteen steps out.

### Why this matters more than it sounds

Three of this week's dead ends are the same mistake wearing different clothes — deciding an
executor owns a manoeuvre without checking which engine can actually perform it:

- **Water.** "The real fix is a swimming executor" was written in a commit message here. It
  is wrong: the swimming executor exists. What is missing is a route that swims AND builds,
  and a hand-off between the engines that survives the seam. nav_water passes today by
  walking round the rim.
- **Slime.** The bounce is implemented twice — `SlimeBounceMove` in physics, and
  `SlimeBounceTask` bolted onto the walker (which ships OFF, `slimeCrossing = false`). The
  course needs a bounce or a drop AND a bridge over the gap after it, i.e. both engines.
- **Ladders.** Climbing was moved out of physics into the walker under the slogan "the
  executor that can do it, owns it", while `ClimbALadderMove` sat in physics. That may still
  be the right call for a plain climb, but it was not made with this table in view.

So the question for any new manoeuvre is not "which executor should own this" but: **does
the route need building, physics, or both?** Both means the seam, and the seam is where the
failures are — see the hand-off notes further down this file.

## Four search engines, not three

| engine | what it is | added | who calls it |
|---|---|---|---|
| `CombatPathfinder` | grid BFS, 800 nodes, radius 25, **no jumps**, runs SYNCHRONOUSLY on the client tick | 2026-03, for combat | `FollowEntityTask` (chase) and altoclef `CustomBaritoneGoalTask`. NOT part of `;goto` |
| `FastPlanner` | block A*: typed moves, real g accumulation, admissible heuristic, `PlayerFit` body checks | 2026-07-25 (PIPE-1) | `FastNavigator`, and as the first attempt inside `PathFinder.findBlockPath` |
| `BlockSpacePathFinder` | block A*: blind radius-8 scan (~1086 candidates); real g accumulation since 2026-08-02, see correction below | initial commit, fixed `00c48c84` | fallback inside `findBlockPath` |
| `PathFinder` | physics A*: simulates a real player (~192 sims per expansion) | initial commit | pipeline B |

`FastPlanner` and `BlockSpacePathFinder` do **the same job**; the first is correct, the
second is not, and the second was never removed when the first arrived.

⛔ CORRECTED 2026-09-01: this table's `BlockSpacePathFinder` row used to say "no cost
accumulation" as a live defect. That was true when this file was written but was fixed a month
ago and stayed fixed: commit `00c48c84` (2026-08-02, "the block-space search is an A* again —
nav 12/12 with the costs live") gave `updateNode` a real `child.cost = tentativeCost` where
`tentativeCost = next.cost + edgeCost(...)` (`BlockSpacePathFinder.java:379,622`, confirmed
directly against current source, not recalled) — `ActionCosts`/mining/bridge costs are live, not
decorative. `TODOS.md`'s C2.2 and C5.21 both independently rediscovered this as "already fixed,
register not updated" on 2026-09-01; this file had the same drift and gets the same fix. The
"heuristic in different units" half is not a bug the way cost-accumulation was — g is in ticks
and h is in blocks, and `searchHeuristicScale` (default 3.563, upstream's own value) is the
deliberate, measured conversion between them, not an oversight. `BlockSpacePathFinder` is still
the worse of the two block engines (blind radius-8 scan vs `FastPlanner`'s typed moves), just not
for the reason this table used to give.

## Log fingerprints — which engine is talking

⚠️ Read `docker logs uctest-mc-tester1`, **not** the in-game chat: the chat overflows and
drops lines silently (`Tungsten: Chat overflow, message dropped`). Several conclusions this
session were wrong because a line was missing from the chat, not from the run.

| log line | engine |
|---|---|
| `Walker: BFS N wp`, `Walker: direct→target` | `BlockPathWalker` |
| `FastNavigator: arrived`, `no progress, handing over` | `FastNavigator` / `FastPlanner` |
| `Found rought path!`, `Ran out of nodes`, `Partial path` | `BlockSpacePathFinder` |
| `Time taken to find path`, `Failed!`, `At the wall — mining` | `PathFinder` (physics) |
| `Mining done — passage open`, `Bridge place aborted` | `PathExecutor` |

### Diagnostics left in the code (all behind `verboseDebugLogging`)

These are what finally located the roots after a string of wrong guesses. Keep them.

| line | where | answers |
|---|---|---|
| `GUIDE bot=(...) n=... END(...)` | `PathFinder.search` | what guide the physics search gets, head **and tail** |
| `CLIMB EMITTED` / `CLIMB rejected at ...` | `FastPlanner.step` | whether a climb is generated, and which check kills it |
| `PLAN n=... complete=... firstPhysics=... flagged=...` | `FastNavigator.planAhead` | is the plan complete, are any waypoints flagged for physics |
| `NAVSTATE walker=... awaiting=... pending=... pfActive=...` | `FastNavigator.tick` | why a hand-off does or does not fire |
| `HANDOFF target=(...) rise=... horiz=...` | `FastNavigator` | the numbers the hand-off branch actually sees |
| `SPECIAL at ...`, `WATER-ENTRY ...` | `FastPlanner.special` | whether ladder/water moves are reached at all |

**Printing only the HEAD of a path hid the answer for four attempts.** Print the tail too.

---

## Rules learned the hard way

1. **Before fixing anything, prove by experiment that the code runs.** Breaking this cost a
   whole session (the wrong engine was reworked) and three off-by-one bugs.
2. **Open the function before calling it.** Three bugs in one day came from assuming a
   signature: an inverted coordinate convention, a support check one level too low, and
   `passableAt(cell, 0.1)` — whose third argument is an ABSOLUTE world height, so it asked
   "does the body fit at y=0.1" (open sky, always true) and made a whole capability
   unreachable.
3. **A dead flag is a missing feature, not a detail.** Ten of the eleven roots found this
   session were code that looks alive and never executes: a flag written and never read, a
   message describing an action that does not happen, a task handed to itself, two waits
   deadlocking each other, an unexecutable move, a silently discarded queue.
4. **Changing approach is not changing target.** A half-done course gets finished. What
   changes when you are stuck is HOW: stop patching, re-read the sources end to end until
   you can explain the mechanism, then make one correct fix.

---

## Course status

⛔ **THIS SECTION IS NOW STALE (flagged 2026-09-01) — read this note before trusting the tally
below.** Nothing in this file has been touched since 2026-07-31 / the 2026-08-19 tally, but two
major investigation threads ran after that and are not reflected here at all:

- **The `chase_terrain` story kept moving well past "gap min=30.1, last=85.5" at the bottom of
  this file.** TODOS.md's C5.15 through C5.20 (search there) found and fixed three more real
  defects after this file stopped tracking it — an armed path deadlocking itself, an announced-
  but-never-called walker-stuck guard, and the physics search pre-empting the block walker's
  owned route (`BlockPathWalker.startBFS(path, ownsMovement)`) — and then honestly concluded the
  walker still cannot handle generated terrain, with ported-move coverage capped at ~4% of a
  route by the continuous-prefix rule (C5.18). If you are about to re-derive any of that from
  scratch, read C5.15-C5.20 first.
- **A second, larger investigation (2026-08-25 through 2026-08-31) attacked the `@gamer`
  playthrough's dead time directly** and is NOT summarised here at all — it lives at the very
  top of TODOS.md (search `2026-08-31`, `2026-08-30`, `2026-08-29`). Headline findings: wander
  accounts for 67-70% of all dead time across 18 runs on two builds (independent of pathfinder
  quality); inside wander, `Nav.isPathing()` reports true on 83-94% of ticks while the body does
  not move at all (root not yet found, as of the last entry); separately, the vanilla mining
  attack key is gated on exact cell identity with the raycast hit, so a converged aim resolving
  to a nearer occluding cell breaks nothing and the break queue never drains (46% of "wrong
  block" misses show this pattern) — three different flags exist for pieces of this
  (`fireReleaseNeedsFire`, `mineTheBlockInTheWay`) but none has a measured outcome yet, because
  every attempt to collect a paired A/B has been cut short by the stand dying mid-session.

The tallies below are real numbers from when they were taken, not fabricated — they are just no
longer the newest ones, and no fresher end-to-end sweep exists to replace them with (the stand has
not stayed up long enough since to run one). Do not read them as "current state of the bot."

### CURRENT TALLY — 2026-08-19, on the shipped defaults, all three suites re-run end to end

```
nav    13 courses   13 PASS   0 gate failures   0 INVALID      (nav_cliff is the new one)
craft  22 courses   22 PASS   0 gate failures   0 INVALID
pvp    12 courses   10 ok     1 gate failure (allround)  1 INVALID (chase_terrain, host starved)
gamer   playthrough  46/64 PASS pooled over every run measured on 2026-08-19,
                     mean 2.3 rungs, median 3, max 6 -- see TODOS for why that spread
                     is wider than any effect measured against it
```

⭐ THIS IS AN AUDIT, NOT A CARRY-OVER. Roughly thirty jars were built and deployed on 2026-08-19
and craft and nav were re-run whole afterwards: nothing regressed. pvp was run whole for the FIRST
time since its fps hole was closed that morning -- until then its gates were inert (avg_fps=None
on all twelve, and the starvation guard opens with `avg_fps is not None`), so `allround` failing is
not a new regression, it is the first honest reading that suite has produced.

⛔ AND THE ONE COURSE THAT MOVED: mine_coal went 4/8 -> 19/20 on the shipped default via the
close-range walk. Every other flag tried against the playthrough that day measured neutral or
worse and none shipped; the details, including three verdicts that reversed on a bigger sample,
are in TODOS.

craft gained TEN courses on 2026-08-16/17 and still sweeps clean. Four ask whether a dropped
item the bot was SENT for is actually collected (pickup_flat / _side / _ledge / _pit); three more
were built to reproduce goto_then_mine's flake one variable at a time (pickup_vs_mine adds a
minable resource, pickup_after_goto adds a completed ;goto) and all three came back GREEN --
which is how the remaining variable was isolated rather than guessed.

⭐⭐ mine_diamond WAS the flake of this file and it is NOT any more. Measured 8/8 on the shipped
defaults, diamonds=2 on every run, straight after the approach-recovery flags went on:

    before (flags off)   6/8, 6/8, 5/8, 4/8 across four interleaved A/Bs in one day
    after  (shipped)     8/8

That course had been red or flaky for as long as this file has tracked it, and the fixes that
cured it were measured on the PLAYTHROUGH, not on it -- they were refuted on mine_diamond itself
because the arena never carried their signature (lock=0/0/0 there). Worth remembering next time a
course refuses to move: the mechanism may be real and the course may be the wrong witness.

⛔ goto_then_mine remains a flake at 4/5, and it is what decides whether a craft sweep reads 18/18
or 17/18 now. Do not read small differences on it until that is fixed.

THE PLAYTHROUGH IS MEASURABLE AGAIN, and twice over. Quieting the unused tester client took the
survival world from 7 fps (below the floor of 12, refused before starting) to 17-27. And
gamer_smoke now takes --pin/--pin-alt, so a tungsten flag can finally be A/B'd where the
mechanism lives rather than only on arena courses -- which is how three flags came to be refuted
on a course that never carried their signature.

craft gained FOUR courses on 2026-08-17 -- pickup_flat, pickup_side, pickup_ledge, pickup_pit --
which ask one question each: is a dropped item that the bot was SENT for actually collected? Three
of them were red the day they were written and are green now (`collectDropsBeforeTools`).

⛔ mine_diamond is the only red, and it is a FLAKE rather than a wall: measured 6/8, 6/8, 5/8 and
4/8 across four interleaved A/Bs in one day, with a noise floor of one to two runs in eight. A
flag that provably did nothing moved it 6/8 -> 5/8, so do not read small differences on it.

The tally below is the previous one, kept for the drift it documents.

### PREVIOUS TALLY — 2026-08-14/15, on the shipped defaults

```
nav    12 courses   12 PASS   0 gate failures   0 INVALID
craft  12 courses   12 PASS   0 gate failures   0 INVALID   (+ mine_coal added, 13th)
mob     4 courses    2 PASS   mob_skeleton (parked by the user), mob_trio (pre-existing)
pvp    12 courses    7 PASS / 4 FAIL of 11 measured; all four already on the register
end     3 courses    3/3 ok, 0 gate failures — end_dragon reads FAIL but is tier=info
```

Run with `gotoResumeNeedsRealTarget`, `breakBanEscalates` and `barrenLockCountsAsFailure` on.
⭐ **THE `end` GAP IS ASSESSED, NOT MERELY OPEN.** Those courses drive through the py4j `gotoXYZ`
primitive, which sends `;goto` as chat, which lands in tungsten's `GotoCommand` — one of the four
writers that now call `markGotoTarget()`. So `gotoResumeNeedsRealTarget` sees a genuine goto and
permits the resume. And no end course MINES, so `resumeGotoAfterMining` cannot fire on them at all.
Doubly unaffected. Worth re-running when the bench is free, but it is not an urgent unknown.

`mine_diamond` measures 5 passes in 6, so craft will still drop a sweep roughly one time in six —
that is the course's rate, not a regression. `nav_slime`, `nav_water` and `nav_ladder` are 3/3 each.

⛔ **THE 2026-08-08 BLOCK BELOW IS SUPERSEDED IN FOUR OF ITS FIVE LINES.** It is kept because this
file keeps superseded reasoning rather than deleting it — but it was the FIRST thing a reader met
under "Course status", and it said craft was 10 PASS / 2 INVALID and mob_trio INVALID long after
both had moved. That is precisely the rot this file already documents against its own "nav 11/11"
line, and it caught me twice today on comments that were true when written.

### FULL AUDIT — 2026-08-08, all five suites

```
nav    12 courses   12 PASS   0 INVALID   0 gate failures  (re-run after the G-0 flee port)
craft  12 courses   10 PASS   2 INVALID (chop_tree, mine_diamond)
end     3 courses    2 PASS   1 info    (end_dragon gates nothing)
mob     4 courses    2 PASS   2 INVALID (mob_trio, mob_skeleton)   0 gate failures
pvp    12 courses   10 ok     2 gate failures (edge_duel, allround)
```

⛔ **THE pvp LINE ABOVE IS SUPERSEDED (2026-08-10).** A full sweep that day closed **9/12, gate
failures `melee_basic`, `narrow_bridge_duel`, `allround`** — `edge_duel` had been fixed in the
meantime (the gated fall counter was reading knockback as "walked off"), and the two duels that
replaced it had been passing on 08-08 *because that audit ran one repeat per course*. Their own
recorded history is 4:4, 4:6, 4:4, 3:4 — two passes in four. A single run per course cannot tell a
coin flip from a green, which is the warning this section already carries a few lines down; here is
the instance.

**There are FIVE suites, not four.** The heading here said four and the block listed four, while
`run_suite.py mob` has existed for days — the same "true when written" rot as the nav count below.
mob's fourth course, `mob_weapon_swap`, was added 2026-08-08 and is the only course on the bench
that tests whether the bot can ARM ITSELF: every other combat course hands it the sword already
equipped. See RULE SIX in the checklist.

nav: flat staircase steep gaps descend water ladder slime break wall2 bridge **hazard**
craft: table wood_pick stone_pick mine_stone smelt iron_pick wander distant_table tree canopy
diamond escape_lava

**The INVALIDs are the host, not the bot** — every course above ran between roughly 8 and 12 fps
against a floor of 14, and the three that went INVALID are the heavy ones. A bare "12/12" would
hide that, which is why the counts are split.

⛔ **THE LINE HERE USED TO READ `nav 11/11`, AND nav HAS TWELVE COURSES.** It was true when
written and was left standing after `nav_hazard` was added — the same defect class as every
instrument bug in the 0.74.0 notes: a number that was correct on the day and never revisited.
Both figures on this page are now filled from a suite run, not from memory.

`escape_lava` was added last and is the one worth reading about: it took seven runs to become an
instrument, produced a false red (its own arena), a false green (the spawn point satisfied its exit
condition), and one fully corroborated WRONG finding — three witnesses agreeing that lava escape was
dead, while the task runner was simply switched off because the course issued no command. See RULE
TWO in the checklist. Once it worked, it showed the escape choosing WATER six blocks away over dry
ground one step away, which is the behaviour the old goal's -100 water term existed to produce.

⛔ **THIS SUPERSEDES THE "8/10, nav_slime RED" NOTES BELOW, WHICH ARE NOW STALE.** They are kept
because their reasoning is still worth reading, but the scores in them are not current. Two entries
in particular have changed and should not mislead anyone:

- `nav_slime` was recorded RED. It passes.
- `nav_water` was recorded as failing 3 runs of 3 once its false-green rim was capped. It passes.

⚠️ **WHAT THIS RUN DOES AND DOES NOT ESTABLISH.** One run per course, not a rate — and the notes
below rightly warn that a marginal course flakes on a busy stand whatever the code says. What makes
it worth writing down anyway is that it was a BACK-TO-BACK SERIES, exactly the shape this file says
degrades the stand ("the last full sequential run reported 6/10"), and it went eleven for eleven.
The load that produced 9-10 fps on the craft ladder an hour earlier was still on the box.


### PVP SWEEP 2026-08-14 — 7 PASS / 4 FAIL of 11 measured, ALL FOUR failures pre-existing

```
PASS  melee_basic  narrow_bridge_duel  chase_flat  chase_terrain  ranged_moving
      bridge_assault  bridge_assault_defended
FAIL  edge_duel (x2)  bow_flee  bow_flee_hard  allround
```

The sweep was killed by a process exit before the twelfth course; eleven verdicts is enough for the
question it was asked, which was whether the three fixes shipped today regress combat. They do not:
every failure is already on the register.

- `edge_duel` — checklist rule 4f: a MIRROR duel with no `victim_settings` pin, so a symmetric
  change is handed to both fighters and cancels. That rule records its historical 4/4 as luck at a
  coin-flip pass rate. It cannot see a change like these at all, whatever it prints.
- `bow_flee`, `bow_flee_hard` — the open BOW entry in TODOS, two red courses failing for different
  reasons, one of which does not shoot at all.
- `allround` — a gate failure in the 2026-08-10 sweep too, and checklist rule 4h is about this exact
  course: it is `early_stop: kills >= 1`, so a naive read measures the approach phase, not the fight.

`chase_terrain` is worth reading as an instrument success: INVALID at 13.6 fps, retried, FAIL, then
PASS on fresh clients, and the runner labelled both retries itself — "the INVALID was the suite's
wear, not the course".

### MOB SUITE 2026-08-14 — 2/4, and NEITHER failure is from today's changes

```
mob_melee PASS   mob_weapon_swap PASS
mob_trio  FAIL   "the bot took ZERO damage"  damage=3.0 min_hp=11.0 / damage=7.0 min_hp=4.0
mob_skeleton FAIL  (PARKED BY THE USER 2026-08-14 -- explained, not green)
```

**mob_trio has a ~29% PASS RATE BY ITS OWN RECORDED DATA, so two failures say nothing.** The
course carries a paired series in its own docstring — damage 9.0, 6.0, 0.0, 6.0, 3.0, 3.0, 0.0 —
i.e. two zero-damage runs in seven. At that rate, failing two runs in a row happens about half the
time. Today it read 3.0 and 7.0 with the new flags on. Unremarkable.

⭐ And the gate is DELIBERATE, not mis-specified: it is the user's acceptance criterion quoted in
the course — "tungsten must fight skilfully and PREDICT danger... not let itself be hit even once".
It is meant to be harsher than mob_melee, which passes while losing health. Do not loosen it to buy
a green; that is the nav_water rim mistake, and this course is the one place the bar is the point.

**mob_trio is not a regression, and it was checked rather than assumed.** With all three of today's
flags pinned OFF it fails the same way: `damage=15.0 min_hp=5.0` and `damage=12.0 min_hp=8.0`. The
last recorded audit has it INVALID, never passing.

Note what the gate asks: ZERO damage while fighting three mobs. The bot survives both runs (min_hp
11 and 4) and is simply hurt. Whether that gate is the right question is a separate matter from
whether the bot regressed -- and the gate is NOT being loosened to make it green, because that is
the nav_water rim mistake this file already records: a course weakened to pass stops measuring the
thing it was built for.

⚠️ The damage was LOWER with the flags on (3, 7) than off (15, 12). That is n=2 a side on a noisy
combat gate and it is NOT a claim -- an inert flag was shown today to move a course by 6.25 on this
very bench. Recorded only so nobody reads the 2/4 as "combat got worse".

### FULL SWEEP 2026-08-14 — **nav 12/12 AND craft 12/12**, 0 invalid on either

```
nav:   flat staircase steep gaps descend water ladder slime break wall2 bridge hazard   12 PASS
craft: table wood_pick stone_pick mine_stone smelt iron_pick wander distant_table tree
       canopy diamond escape_lava                                                        12 PASS
```

Both on the shipped defaults, with `gotoResumeNeedsRealTarget`, `breakBanEscalates` and
`barrenLockCountsAsFailure` all ON. 24 of 24.

⛔ **`nav_slime` IS NOT RED ANY MORE, AND THE LONG SECTION BELOW SAYING SO IS STALE.** It was the
last red nav course and this file still carries pages of analysis concluding the course is
unwinnable by bouncing. Run to the standard that section itself demands — *"never conclude from
fewer than three"* — it is **3 PASS of 3**. So are `nav_water` (3/3) and `nav_ladder` (3/3), both
also recorded red at various points below.

The reasoning in those sections is still worth reading and is left in place; the VERDICTS in them
are not current. That is the same rot this file documents about its own "nav 11/11" line, and it is
exactly how a session gets sent to re-derive a solved problem.

### CRAFT AUDIT 2026-08-14 (LATER) — **12/12 PASS, 0 INVALID**, on the shipped defaults

```
craft_table craft_wood_pickaxe craft_stone_pickaxe mine_stone smelt_iron craft_iron_pickaxe
wander_recovery craft_at_distant_table chop_tree chop_canopy mine_diamond escape_lava   12 PASS
```

First time this ladder has been fully green. Run with `gotoResumeNeedsRealTarget`,
`breakBanEscalates` and `barrenLockCountsAsFailure` all ON by default.

⚠️ **`mine_diamond` IS ~5/6, NOT A COIN FLIP — MEASURED AFTERWARDS, AND IT CORRECTS THIS PAGE.**
An earlier version of this note said the course was unresolved because it passed one sweep and
failed another, and demanded n>=8 before anyone claimed anything. Fair at the time; so here is the
measurement: **5 PASS / 1 FAIL of 6**, `diamonds` = 2,1,2,2,2,2, at 23-30 fps. The single failure
was the slowest run of the six.

So the 12/12 above was not luck on that course. But a course that passes 83% of the time still
fails about one sweep in six, which is exactly what happened an hour before — and that, not a
regression, is why the earlier audit read 11/12. Six runs is a rate with a wide interval; it is
enough to rule out a coin flip and not enough to call it solid.

Regression clearance for the three flags, taken separately with both new ones pinned ON:
`mine_stone craft_stone_pickaxe smelt_iron` 3/3 and `nav_flat staircase descend break wall2 bridge`
6/6, 27.0-29.5 fps, 0 invalid. nav_break is the load-bearing one — it MINES and then continues.

### CRAFT AUDIT 2026-08-14 — 11/12 PASS, 0 INVALID, and mine_stone is GREEN

```
craft_table craft_wood_pickaxe craft_stone_pickaxe mine_stone smelt_iron craft_iron_pickaxe
wander_recovery craft_at_distant_table chop_tree chop_canopy escape_lava        11 PASS
mine_diamond                                        FAIL (diamonds=1 of 2, 29.4 fps, full run)
```

Supersedes the "10 PASS / 2 INVALID" line below it: nothing went INVALID this time, so the two
courses recorded there as unmeasurable on this host are measurable now.

**mine_stone was the last red rung and it was red for a DEBUG CONSTANT.**
`TungstenMod.TARGET` — the module-global goto destination — is initialised to `(0.5, 10.0, 0.5)`,
a leftover from when the mod was driven by hand. It is written by `;goto`, the create-goal
keybinding, follow-entity and a few py4j primitives, and by NOTHING else: the altoclef task drive
calls `FastNavigator.start(gp)` directly. So through any altoclef-driven run it holds y=10.

`PathExecutor.resumeGotoAfterMining` reads it every time a mining segment completes, so every task
that breaks a block aims the navigator at that constant:

```
[Tungsten] Mining done - passage open
MovementQueue: 9 movement(s) 0,-63,0 -> 0,-54,0 CLIMB+9 for goal=(0.5,10.0,0.5)
```

From the bottom of its own pit the only way toward y=10 is up, so the bot spent the cobblestone it
had just mined building a tower and stood on it for the rest of the run. Measured both ways round
the arms: off 5.70 sd 3.97 (6/10 pass, towered 3/10); on 9.00 **sd 0.00** (10/10, towered 0/10).

⭐ **AND THE METHOD, WHICH IS THE PART WORTH COPYING.** Six mechanisms were proposed for that tower
in one day and five refuted, each by its own pre-registered gate — the pillar trigger, a zombie
route, the 1x1 shaft, a radius-50 break ban, a progress check, the flee goal. What ended it was not
a seventh guess but three lines of INSTRUMENT: print the goal beside the route, then the goal the
route was ARMED for, then the goal's own inputs. The flee goal being served at the same instant
reads `away=0.5,-60.0,-4.5` — entirely sensible — and it was blamed twice. **When a route does
something inexplicable, make the route say what it is aimed at before theorising about who aimed
it.**

One further caution earned the same day: an INERT flag (its only method never called) measured
`control 6.25 / arm 0.00, pass 3/4 vs 0/3` on this course. Any mine_stone A/B at n<=5 an arm is
incapable of its own claim; judge it on the world afterwards — `dug` and `tower` — which have no
spread.

### The craft ladder — TWELVE courses (started at 5, added 2026-08-07)

A second suite, `run_suite.py craft`, on the FLAT arena rather than a survival world. It exists
because crafting was only ever measured through `@gamer`, which costs ten minutes and cannot answer
at all on a loaded machine; these courses hold 35-43 fps under the same load and answer in seconds.

```
craft_table            PASS   logs -> planks -> table       (2x2 and the grid guard)
craft_wood_pickaxe     PASS   + sticks, through the table   (2x2 and 3x3 meeting)
craft_stone_pickaxe    PASS   + cobble                      (the rung above wood)
mine_stone             PASS   break, drop, pick up          (gathering, not crafting)
smelt_iron             PASS   furnace, fuel, ore, ingot     (the whole smelt subsystem)
craft_iron_pickaxe     PASS   smelt THEN craft              (the join between two subsystems)
wander_recovery        PASS   go and look for it            (the recovery path, 80 call sites)
craft_at_distant_table PASS   a station 28 blocks away      (walking to a station)
chop_tree              PASS   fell one tree, on the clock   (first log at ~7.5s)
chop_canopy            PASS   a close UNREACHABLE bait      (the #37 trap)
mine_diamond           PASS   ore needing a minimum tool    (tool selection)
```

The table above lists eleven; `escape_lava` is the twelfth and is described below it. The last
measured tally is **10 PASS / 2 INVALID on 2026-08-08** — see the audit block at the top of this
section, and note that `chop_tree` and `mine_diamond` are unmeasurable on this host rather than red.

Grown from five courses to twelve in one day, and every course added
found something: the join between smelting and crafting, the recovery path nothing else touched,
and the bait that turned out to cost the bot every block in the world.

The rung is the ITEM IN THE PACK, never "the task ran" — the same bar the playthrough uses.

⛔ **WHAT THESE COURSES FOUND, AND WHY IT MATTERS MORE THAN THE SCORE.** Every failure on this
ladder turned out to be a capability that had been DEAD SINCE THE 1.21.11 PORT, not a regression:

- `smelt_iron` — `ItemHelper.getFuelTimeMap()` returned an empty map on 1.21.11 (`//$$ ... // TODO
  [1.21.11] createFuelTimeMap() removed`). An empty map tells every caller NOTHING BURNS: `isFuel`
  false for coal, inventory fuel count 0 whatever the pack holds. Furnace, blast furnace and smoker
  were all dead, and with them the gate to iron. The bot walked off to mine coal it was carrying.
- `craft_*` — the manual craft loop asked `hasItemInventoryOnly` while its ingredient was in the
  CURSOR mid-move, read "run out", and its own tail put the item back. A carousel with no exit.
- mining — the mid-mining tool swap had its whole body behind `//#if MC < 12111`.
- `craft_at_distant_table` — and this one was NOT dead since the port. It was **a regression we
  introduced ourselves**, and it is the most instructive failure on the ladder. See below.

### Four instruments were lying, and each repair changed what the suite appeared to say (2026-08-08)

Collected in one place because they are the same defect wearing four costumes, and because every one
of them cost a wrong conclusion before it was found.

| instrument | what it did | what it hid |
|---|---|---|
| craft fps sampling | craft courses never sampled frame rate | a starved craft run read as a bot failure |
| the guard's message | printed "host starved — close whatever else is running" | the box was 47% idle; it sent a session hunting `docker stats` |
| mob fps sampling | mob courses never sampled frame rate at all | `mob_trio` recorded as broken while the bot had WON the fight |
| `LOAD_SENSITIVE` | matched criterion NAMES against substrings | every timed pvp gate, and `mob_skeleton`'s entire red |

**The last one is the shape of the others.** The guard may only mark a run INVALID when EVERY failed
gate could plausibly be caused by a low frame rate, and it decided that by matching the gate's *name*
against keywords in a different file. Word a gate differently and it silently counted as
not-load-sensitive — **failing closed, in the direction that blames the bot.**

That list was built for nav, extended for craft, extended again for mob: three patches in one
session. Three patches is a design fault, not bad luck. `Criterion` now takes `load_sensitive`, so a
gate answers the question where it is written, while the author still knows the answer. The keyword
list survives as a fallback so nothing moved on the day.

⭐ **What it cost before it was found.** `mob_skeleton` failed five runs at 9.2–12.4 fps against a
floor of 14 — not one trustworthy — and every one was recorded as a bot failure, because one gate's
wording kept the guard silent. Those reds were then read as a real defect, a fix was built on them,
and the fix measured WORSE and was reverted. The bench being quietly wrong cost more than any bug
in the bot did.

⛔ **And the gate name that started it.** `"the fight ran on tungsten"` reads as "did the engine
run". `mdTung` counts the tungsten DUELLING CONTROLLER, which `MobDefenseChain` hands the legs to
only AT striking distance — the approach belongs to the task. So `mdTung=0` means **"the bot never
closed"**. It is now called `"reached striking distance"`. A gate named for its implementation
instead of its meaning will be misread, and then reasoned from.

### The End suite — new, 3 courses (2026-08-08)

```
run_suite.py end
end_walk      PASS 5/5   32 blocks of end_stone, ~10s      does the bot move in the End at all
end_gateway   PASS 3/3   26 blocks to an end gateway       was 1/3 before the drive was ported
end_dragon    info       200.0 -> 200.0, no engagement     arena cannot host a real dragon fight
```

**Why this exists.** Beating the game happens in the End, and NO suite touched End content, so
`GetToOuterEndIslandsTask`, `KillEnderDragonTask`, `DragonBreathTracker` and `GoalAnd` were all
parked on "we cannot check it". That was never true. Two rcon commands settled it:

```
execute in minecraft:the_end run time query daytime   ->  The time is 1000
execute in minecraft:the_end run forceload add 0 0    ->  Marked chunk [0, 0]
```

The courses build their own platform with `execute in minecraft:the_end run …` rather than teaching
`Arena` about dimensions — `Arena` is shared by 24 passing courses, and adding a concept to it for
one new test is how a green suite acquires a new way to fail.

**What the suite found on day one:**

- `getGameState` had **no dimension field**. There was no way to ask over py4j which world the bot
  is in; the first course had to infer "we are in the End" from the bot standing at y=65 where the
  overworld arena has only air. A playthrough crosses two portals and needs this constantly. Added.
- **The gateway approach arrived one run in three.** `GetToOuterEndIslandsTask` drove through
  `getCustomGoalProcess().setGoal + .path` — not dead, but unreliable, which is harder to spot than
  dead. `closest = 2.2 / 7.7 / 12.3` before, `1.0 / 1.2 / 1.2` after porting to the live drive.
- That removed the **last `GoalAnd` user**, and the class is deleted. Its goal also ANDed the eight
  cells beside a gateway with a hardcoded `GoalYLevel(74)` while the cells sit at `gateway.y-1` —
  unsatisfiable by construction for a gateway at any other height.

**And one thing the suite cannot answer, stated plainly.** `end_dragon` is `tier=info`, not a gate.
A dragon summoned onto a hand-built platform never perches, because there is no `EnderDragonFight`
instance in a world nobody entered through a real portal — and BOTH strategies wait on the perch
(`Mode.WAITING_FOR_PERCH`; the bed trick needs it too). Building the bedrock podium the task looks
for was necessary and not sufficient: still `200.0 -> 200.0`. Gating on that would fail the bot for
the shape of the arena. A real dragon course needs a properly generated End.

⛔ **"Getting to our goal" SET A DEBUG STRING AND WENT NOWHERE (2026-08-08).**

`InteractWithBlockTask`'s out-of-reach branch had been reduced to this:

```java
case CANT_REACH -> {
    setDebugState("Getting to our goal");
    clickTimer.reset();
}
```

No goal, no movement. The bot announced it was on its way and stood still — measured at
`dist=28.0` for five straight minutes, tick after tick, twenty-eight blocks from a crafting table it
could see the whole time.

The goal had been removed by the baritone-removal pass on two premises: that the legacy engine no
longer drives the body — TRUE, and still true — and that "something else does the walking" — FALSE.
Nothing else does. The measurement that licensed it (`dxToTable 0.5-0.7`) came from a state where
something else still moved the body.

**Fixed on the LIVE drive** — `AltoGoal.near` via `GetWithinRangeOfBlockTask`, the same path the
water and lava escapes use — not by restoring the legacy process, which stays removed. FAIL -> PASS,
6/6.

Three of our own hypotheses died on the way, in this order, each argued convincingly first:

| hypothesis | what the counter said |
|---|---|
| the scanner cannot see the table | found on 100% of lookups (`tbl=6059/6059`) |
| the table got blacklisted | nothing blacklisted that run |
| the 40-block threshold flips mid-run | `makeNew` never left `INF` |

What ended it was instrumenting the DECISION rather than reasoning about it a fourth time:
`near=true makeNew=INF forceEl=true` on every tick — the container task was correct throughout —
while `dist` never changed. The bot was never deciding wrongly. It was never moving.

⭐ **The rule this leaves.** A cleanup may say "I have not measured this, so I am not touching it"
— that is a debt, and `TimeoutWanderTask` and `AbstractDoToEntityTask` both do exactly that, with
gates. What a cleanup may NOT do is assert a checkable fact about the running system without
checking it. All 15 files touched by that pass were swept afterwards; this was the only one.

⭐⭐ **AND THE LESSON THAT COST THE MOST.** `chop_canopy` took FOUR fixes that each measured exactly
the same score, and all four were reverted. What broke it was giving up on fixes for three runs and
instrumenting the INPUT instead: a counter on the block filter named the cause on the first run --
`cb=0/18456/0/0`, every candidate refused by a 50-block no-break ban that one unreachable log had
triggered. **When plausible fixes keep scoring identically, the input is lying to you. Instrument
it, do not fix harder.** Reading blamed four different links, and was wrong every time.

⭐ **THE LESSON FOR THE NEXT SESSION.** A port stub that returns "nothing" neither throws nor logs;
it quietly deletes a whole capability, and every caller reads it as a confident "no". Weeks of
reading had not found the fuel one — four minutes on a flat arena did, because a COURSE DEMANDED
THE CAPABILITY. There are 29 `TODO [1.21.11]` markers left in the tree (TODOS G-1.38). Do not
audit them by reading. Write the course that needs the capability, and let it fail.


⛔ **CORRECTION 2026-07-29: the score is 8/10, not 9/10.** `nav_water` was a FALSE GREEN and
it was my own doing. Fixing the bottomless pool, I filled the shell to floor level across
z=-4..4 and carved only z=-3..3, which left a stone rim on both sides at walking height — the
bot WALKED AROUND the water and the course passed without ever testing a swim. The user
spotted it by watching the clip. The rim is now capped with barriers: the water is held and
there is nowhere to put your feet. With the bypass gone the course fails 3 runs of 3
(25.5 / 7.0 / 25.5, no falls), which is the honest state of swimming.

**Suite score (STALE, see the correction above): 9/10 on per-course runs** (released as 0.64.0). Green: `nav_flat`,
`nav_staircase`, `nav_descend`, `nav_gaps`, `nav_steep`, `nav_break`, `nav_wall2`,
`nav_water`, `nav_ladder`. Red: `nav_slime`.

⚠️⚠️ **THE STAND DECIDES MARGINAL COURSES — ALWAYS A/B ON THE SAME SESSION.**
Over a long session this stand drifts from ~15 fps to ~9, and at 9 fps a marginal course
flakes no matter what the code says. On 2026-07-28 `nav_gaps` fell to 1 pass in 3 and looked
exactly like a regression from the walker changes; those changes were reverted on that
signal. Then the last KNOWN-GOOD build was rebuilt and run on the same stand: it flaked
**identically**, 1 in 3. The code was never the cause, and the revert was wrong — it was
undone once the A/B proved it.

Rules that follow, and they are cheap:
- A suspected regression is not a regression until the previous build is measured in the
  SAME session, on the SAME stand. `git stash` + `git checkout <good> -- <files>` + build.
- Read `avg_fps` on every verdict. Below ~12 treat pass/fail on a marginal course as noise.
- ⚠️ **The FIRST run after recreating the client is unreliable** — nav_gaps failed on it at a
  perfectly healthy 16.4 fps and then passed 3/3 at 16-17. Discard it, or warm up with a
  throwaway run before measuring anything.
- `docker compose restart` does NOT restore fps, but a full `down` + `up` DOES: measured
  8-10 fps before, 13.4-14.7 straight after recreating the tester. The client ages within a
  long-lived container. (An earlier note here said restarting does not help and left it at
  that — it was drawn from `restart` alone and was wrong.)
- The stand shares the host with whatever else is running. During this session that included
  several unrelated containers plus `uctest-mc-tester2` and `uctest-gamer-server` from this
  same project, up for 33 and 37 hours. Check `docker ps` before trusting a marginal verdict.

⚠️ **Per-course runs are the trustworthy measurement right now.** A back-to-back series of
ten degrades the stand: the last full sequential run reported 6/10 with `nav_wall2` INVALID
at 9.8 fps and no build running, while every one of those courses passes on its own. That
is a stand problem, not a bot one — but it means "the suite says N/10" needs the caveat.

### `nav_break` — GREEN (previously never passed)

Breaking through a wall works end to end. Roots fixed, in order:

- `FastPlanner` had **no notion of breaking at all** (grep for `allowBreak`/`BreakRules`/
  `toBreak` returned nothing), so a wall across the only corridor was an unreachable goal.
  The receiving half already existed: `BlockNode.toBreak` → `truncateAtBreaks` →
  `PathExecutor.tickBreaking`. Only the producer and the channel were missing.
- The cell-occupancy test used `passableAt(cell, 0.1)` — see rule 2 above — so every wall
  block counted as already open and the move could never fire once.
- The planner preferred to **climb over** a 2-block wall (~30) rather than mine it (~34.6),
  but a two-block ascent into a neighbouring cell exceeds jump height. FastPlanner now
  checks the rise between actual support surfaces. To climb higher it must first emit a
  separate pillar at the source or dig a step. A pillar costs a block and requires
  clearance and a placement face. The pickup_shaft_lip gate exercises that distinction.
- `PathExecutor` **silently wiped the mining queue** on the `stop` flag. A mining segment
  runs with an EMPTY path, so a drift abort — a statement about a *replay* — has nothing to
  say about it. Narrowed on the executor side; weakening the abort itself regressed
  `nav_gaps` from a stable 6/6 to failing.
- The physics search was aimed at the goal *behind* the wall and burned its full 20 s budget
  (180 attempts per run). It is now aimed at the **approach point** — the end of the
  truncated guide — so physics delivers the bot to the obstacle and the mining machinery
  takes over.

### `nav_wall2` (2-block ledge, needs pillaring) — GREEN

A chain of three, where each link was invisible until the one before it was fixed.

1. **The hand-off was starved.** Everything around it was already correct — the climb was
   generated (`CLIMB EMITTED ... rise 2.00`), the route reached the ledge top, the leg was
   cut at the right waypoint (`PLAN complete=true flagged=1`) — and the hand-off was still
   refused on every single tick, because there is ONE physics search engine and `;goto` was
   running a second search on it for the final goal. That goal sits on top of the ledge,
   which physics cannot climb, so the search never succeeded: full 20 s budget, restart,
   repeat, engine busy forever (`pending=set pfActive=TRUE`).
2. **The first attempt to free the engine broke `nav_gaps`** and was reverted, which made
   the two pipelines look mutually load-bearing. They are not. Re-reading
   `GotoCommand.startWithRetry` end to end showed the edit had returned early and skipped
   the `EXECUTOR.cb` retry callback a few lines below — so after the first executor segment
   nothing continued the goto. Skipping only the search keeps every course green.
3. **With the engine free, the hand-off fired** (`HANDOFF target=(12,-58,0) rise=1.48
   horiz=2.18`) and physics was asked to climb 1.48 blocks, which no jump clears. A target
   above you and nearly overhead is a WALL, not a jump: the only way up is to place a block
   under yourself. `PillarTask` already implemented exactly that — centre, jump, place while
   airborne — ticked from the client mixin and exposed over py4j. Navigation had simply
   never asked for it. It is now asked at the hand-off point.

Result: `Pillaring up to y=-58`, PASS in ~6 s. The pillar itself is clean — all four
attempts across the repeat runs logged `Pillar done ... (placed 1)`, with no `stuck` and no
`no block in hand`. One repeat run of three took 16.5 s and tripped the 6 s freeze
assertion; since the pillar logs are clean that stall is BEFORE the hand-off, not in the
pillar. Not chased without evidence — watch item. Note the shape of this bug — three complete,
working mechanisms in a row, none of them reachable, each hidden behind the previous one.

### The dead special moves (`nav_water`, `nav_slime`, `nav_ladder`)

All three fail in the PLANNER, not the hand-off: the route never reaches the goal and
carries no flagged waypoint at all (`complete=FALSE flagged=0`), i.e. the swim/ladder/bounce
moves never make it into a plan.

**Coordinate convention, measured, because it decides every check here:** `node.y` is the
cell the player's FEET are in. `FastNavigator` plans from `player.getBlockPos()`, which is
the floored entity position, and `PlayerFit.bodyFits(world, x, feetY, z)` takes an ABSOLUTE
feet height. A diagnostic in `special()` claimed `feetY = node.y + 1` — that was wrong and
has been corrected; `node.y + 1` is head height.

**Root A — the search loop deleted every supportless node.** `plan()` popped a node, called
`PlayerFit.supportTop`, and `continue`d on NaN. Water and ladder cells are supportless BY
DEFINITION, so `special()` emitted them and the next line threw them away before they could
expand even once. Fixed: a supportless cell that is water or ladder expands through
`special()` (which needs no floor); anything else is still genuinely unstandable.

**Root B — water entry looked at the wrong level.** You STEP DOWN into a pool: its surface
normally sits one block below the bank. Entry only tested `isWater` at our own foot level
and above, and the cell beside a pool at foot level is the AIR over the water — so a normal
pool was never entered. Fixed: entry also tests one below, like the ordinary walk-down move.

**Root C — the pool had no bottom.** Reading the builder was not enough; the run had to be
traced. The arena floor is ONE layer thick over the void, so carving three blocks down left
a floating cube of water with no bottom and no walls. With Roots A and B fixed the bot did
enter and swim (`SPECIAL at (15,-61,0): water@feet=true` — mid-pool), then sank out through
the missing bottom: `(12.6,-64,-4.2)` — below the pool floor AND outside its z range — and
fell to y=-169. Fixed by building a solid block and carving the pool inside it.

Note the sequence: "the arena looks fine when you read it" was itself wrong. Three courses
have now turned out to be broken arenas. Read the builder AND trace the positions.

**Root D — the search planned to MINE the ladder it meant to climb.** Ladders carry a real
(thin) collision box, so the break move's occupancy test counted one as an obstruction:
`break-through planned at 9,-60,0 (2 block(s))`, aimed straight down the ladder column, and
the bot fell out of the world at x=9.5. Climbables are now left to `special()`.

**Root E — no move for getting OFF a ladder.** The water branch has an exit clause (step out
onto the bank); the ladder branch never did, so a ladder was a one-way trip. Now it steps
onto a standable cardinal neighbour at our level OR ONE UP — a shelf beside a ladder top
normally sits one above the last rung, so a level-only check finds nothing.

With D and E fixed the PLANNER solves the course: `SPECIAL` fires on every rung
(9,-60)...(9,-56) and the plan comes out `complete=true`. Final distance went 97.7 -> 5.5.
**Still RED: executing the climb.** Special moves are emitted flagged, i.e. delegated to the
physics engine, and physics is not getting the bot up. Next measurement belongs there —
`ClimbALadderMove` (`Node.java:134`) was reworked once already and never verified to run.

⚠️ `nav_ladder` had NO `verboseDebugLogging` in its scenario settings, which is why it
produced no diagnostics at all and the first pass at it was guesswork. Added.

⚠️ Read logs with a window BOUND TO THE RUN (`docker logs | tail -n +$BEFORE`). An unbounded
`tail -600` pulled in a previous course's lines and produced a confident, wrong conclusion
that arenas leak between courses. They do not — `ArenaBuilder.prepare` clears the cube.

### `nav_slime` — RED, and the block-space side is now solved

The move used to be ONE compound edge straight from the lip to the far landing, which left
no waypoint on the slime at all. Physics is guided by those waypoints, so it was handed
"get from x=6.5 to x=18" in one piece and answered `Partial path (goal unreachable)` 208
times in a single run. It is now two ordinary moves — fall ONTO the slime, bounce OFF it —
so the route carries the touch point and each half is short.

Both distances are read off the simulator instead of guessed. `Agent.java:832-836` flips
velY outright, so a slime bounce is LOSSLESS and the apex equals the drop; `Agent.java:849-856`
damps horizontal speed only once you have SETTLED (|velY| < 0.1), so speed carries straight
through. Airtime therefore grows with sqrt(height) and travel is airtime x a preserved
sprint speed — a fall buys HALF of what a bounce does, being one way. The old flat cap of 4
made the ledge unreachable by construction, and bumping it twice moved nothing, which is
what a wrong model looks like from outside.

Measured progress: `flagged` 0 -> 1, plan `complete` false -> TRUE, the guide now contains
the slime touch point, `self_falls` 1 -> 0, final distance 20.7 -> 15.1.

**THE DROP NOW LANDS ON THE FAR EDGE, AND THE DEATHS ARE GONE.** Worked out from the trace,
not from taste: a bounce leaves the pad at about +1.05 blocks/tick, which under vanilla
gravity keeps the bot above the ledge's level for ~17 ticks; at the measured 0.26 blocks/tick
that is 4.4 blocks of travel. The ledge starts at x=17, so the bounce has to begin at
x >= 12.6 — the pad's LAST cell. When every landing on the pad was offered, the search took a
near one and spent the height on hops that each shed speed. Only the furthest reachable slime
cell is emitted now (descending scan, first hit wins).

Measured: `nav_slime` went from one landing in three with a void death on the other two, to
**8.4-8.9 blocks short with ZERO falls, 3 runs of 3**. It also retro-explains an earlier
result — charging for horizontal air travel, which biased the search towards the NEAR edge,
measured worse, and now it is clear why.

**A PASSIVE BOUNCE CANNOT CROSS THIS GAP — arithmetic, not opinion.** Traced: the bot leaves
the pad's end at x=13.4 with its apex at y=-55.5. Reaching the ledge from there means 4
blocks of horizontal travel while descending 0.6 — about four ticks, or 0.8 blocks at the
measured speed. It is short by a factor of five, so NO throttle policy over a passive bounce
can ever do it. The pad also cannot be entered at its far edge directly: the fall from the
lip carries about 3.7 blocks, and the pad's far edge is 6.6 away, so the crossing necessarily
starts near the pad's beginning. What is left is a jump-boosted bounce, aimed, on the last
pad cell — tried, and it still killed the bot 6-8 times a run.

⚠️ **THE OUTCOME OF THIS COURSE IS BIMODAL — either ~8.5 blocks short and safe, or 20.7 with
a fall — AND FPS ONLY PARTLY EXPLAINS IT.** An earlier version of this note claimed fps
decided it outright, on a four-run sample where the correlation looked perfect. More data
killed that: on a freshly recreated client the course failed at 18.3 and 19.3 fps and passed
at 13.6. Low fps makes the bad mode more likely; it is not the whole story. Treat any single
nav_slime run as one sample of a coin, and never conclude from fewer than three.

The original four-run sample, kept because it is still the reason to keep the stand healthy: The same build gave
8.4-8.9 blocks short with zero falls three times running, and later 20.7 with a fall three
times running. After recreating the tester container the correlation was plain:

| run | avg_fps | outcome |
|---|---|---|
| 1 | 14.8 | 8.0 short, no falls |
| 2 | 18.3 | 8.5 short, no falls |
| 3 | 13.1 | 9.2 short, no falls |
| 4 | 9.9 | 20.7 short, fell |

At healthy fps the bot lands on the pad every time; below ~12 it misses. The "two attractors"
were the machine all along. Restore the stand first (`down` + `up`, not `restart`), confirm
fps, and only then read a nav_slime number as evidence.

**THE BOUNCE IS NOW MEASURED, AND TWO IDEAS ARE DEAD.** A tick-rate Y probe was added to the
toolkit (`probeYStart/Stop/Min/Max` over py4j) because sampling position over rcon gives about
three points a second and walks straight past an apex — it read a bounce as 0.15 blocks where
the tick trace says 4.6. Dropping onto a pad from a standstill:

| drop | rise | ratio |
|---|---|---|
| 4.0 | 1.53 | 0.38 |
| 7.0 | 3.07 | 0.44 |
| 10.0 | 4.25 | 0.43 |
| 15.0 | 8.78 | 0.59 |

- **Holding JUMP through the landing changes NOTHING** — 3.07 either way. There is no
  "boosted bounce" mechanic, so the whole plan of modelling and executing one is dead. That
  was the single piece of work this file named as the next step; it is now closed as a
  dead end rather than left to be attempted.
- **A standing drop is NOT the case routes are planned for.** Entering the pad at a run the
  apex is -55.4 from the same 7-block drop, i.e. 4.6 blocks, about 0.66. The model keeps the
  in-motion figure; the standing table stays as the evidence that killed the jump idea.
- The ledge was briefly lowered on the strength of the standing numbers and then put back:
  height is not the blocker, HORIZONTAL distance is, and weakening the course would have
  hidden that.

**A BOUNCE CHAIN IN THE MODEL WAS BUILT AND MEASURED WORSE.** The parent chain does remember
the route, so the height from the entry fall can be carried across the pad and decayed once
per cell — that was implemented. A/B on one healthy client: without it 8.7 / 10.1 / 8.5 (two
of three with no falls), with it 20.7 / 8.3 / 20.7. Discarded. The decay makes the search
prefer shorter, earlier hops, and the route it then picks is worse than the naive one.

**THE STRUCTURAL LIMIT, and it is in the planner.** A bounce is only offered from a node the
bot FELL onto, because the height comes from the parent edge. Walk one cell along the pad and
that history is gone, so the only bounce available starts where the fall landed — near the
pad's beginning, about 3 blocks of reach, which lands back on the pad. The bot therefore can
never leave the pad upward, and the plan honestly comes out `complete=false`. Representing a
bounce CHAIN — where each hop keeps the horizontal speed and the height decays — is what this
course actually needs, in the planner as well as the executor.

**WHAT WAS THOUGHT TO BE MISSING (now superseded by the measurements above):** With
the measured physics the planner reports `complete=false` — and it is RIGHT to. A passive
bounce cannot cross the gap (the arithmetic is below), so no route to the ledge exists in the
current move set. The course needs a JUMP-BOOSTED bounce, and neither half of that exists:

- the planner models only the passive apex (`BOUNCE_HEIGHT_RETURN = 0.67`, measured);
- nothing performs a jump at the one cell where it would matter. The walker does press jump
  when a waypoint is higher, but that alone does not produce the boost — tested by letting
  the planner offer the ledge (`BOUNCE_HEIGHT_RETURN = 1.00`) now that the drop lands on the
  pad's FAR edge, a combination never tried before: 8.7 / 20.7-with-a-fall / 8.5, and the
  failure came at 17.5 fps, so it was not the stand. Reverted; the measured value stands.

So the next pass is one coherent piece of work: measure the jump-boosted apex on the stand,
put it in the model as a distinct move, and have the executor jump on exactly the cell that
move names — not on every slime contact, which is what killed the bot 5-9 times a run.

**A DEDICATED EXECUTOR EXISTS AND IS OFF BY DEFAULT (`slimeCrossing`).** `SlimeBounceTask`
is the right architecture — a crossing is ONE manoeuvre, which is what the walker rules below
could never express — and it is verified to run (starts and bounces counted over py4j, not
read off the chat, which drops messages here). Its POLICY is unfinished and the numbers say
so: constant sprint at the exit gives 5-7 void deaths per run, against 8.6 blocks short and
zero deaths with it off. Everything tried on top:

| crossing policy tried | effect |
|---|---|
| full sprint + jump on the slime (launched bounce) | 5-6 deaths per run — the launch clears the pad entirely |
| passive bounce, no jump | 5-7 deaths |
| release the throttle only over the FINAL landing | still 5-6 deaths, best distance 6.7 |
| exit = first non-slime cell in the route | aimed at x=14, one step past the pad and over the VOID — traced closing to horiz 0.3 while falling to y=-88 |
| exit must have a real floor under it | still 6-7 deaths |
| retried after the far-edge landing fix, so the bounce starts where the maths says it can reach | still 9 deaths — the constant sprint is the problem, not the launch point |
| jump-boost on the LAST pad cell only (a passive bounce provably cannot cross) | still 6-8 deaths |

The remaining suspicion, and where the next pass starts: the executor is doing what it is
told, so the doubt now falls on the PLAN it is told to follow — the reach model may still be
optimistic under the executor's real conditions, i.e. the ledge may not be reachable from
where the route starts the bounce. That is a planner question, not a policy one, and it is
answered by tracing one crossing against the model's own prediction.

**THE EARLIER CONCLUSION, after four walker rules were tried and measured:** a bounce chain needs
its OWN executor, the way pillaring has `PillarTask`. The generic walker treats a bouncing
surface as ordinary walking, and every rule bolted onto it fixes one phase and breaks
another — each of these was built, run and measured, and the numbers are the reason each
verdict is what it is:

| rule tried | effect |
|---|---|
| hold the landing waypoint while airborne above it | 20.7 with a void fall every run -> ~8.4, no falls, but only ~1 run in 3 |
| release that hold once we have flown PAST the waypoint | WORSE — 3 failures in 3; the bot needs to keep chasing it |
| cut the throttle over the landing | needed, or the arc overshoots — but it also bleeds a bounce chain from 0.25 to 0.00 blocks/tick |
| exempt bouncy landings from that cut | no measurable change |
| charge for horizontal air travel, to prefer the near edge | WORSE — 1 landing in 4 against 1 in 3 |

What such an executor has to own, and what none of these rules can express: keep the planned
heading and full sprint across an ENTIRE chain of bounces, count them, and cut the throttle
only above the FINAL landing. Until it exists the course stays red, and the honest number is
one landing in three, ~8-9 blocks short of the ledge, no falls on the runs that land.

**Where it is stuck, measured:** the bot walks to the lip and stops there.
`NAVSTATE walker=false awaiting=true pending=- next=-` — the navigator has handed the drop
to physics and is WAITING, the walker is switched off, and physics returns neither a path
nor a failure. A deadlock at the lip: same CLASS as the starved hand-off fixed for
`nav_wall2`, different instance. That is where the next pass starts.

### `nav_slime` — the arena

Reading the builder: the bot spawns on a pad at `FLOOR_Y+7` and must FALL ~8 blocks onto a
slime pad at `FLOOR_Y`, bounce, and land on a ledge at `FLOOR_Y+4`. That is a genuinely
harder problem than swimming — do it after water.

### `nav_water` original failure notes

```
nav_wall2:  PLAN n=19 complete=true  firstPhysics=12 flagged=1
nav_slime:  PLAN n=7  complete=FALSE firstPhysics=-1 flagged=0
nav_water:  PLAN n=12 complete=FALSE firstPhysics=-1 flagged=0
```

These fail in the **planner**, not the hand-off: the route never reaches the goal and
contains no flagged waypoint at all, i.e. the swim and bounce moves added to
`FastPlanner.special()` never make it into a plan.

Known arena caveat for `nav_water`: the course fills water from `FLOOR_Y-2` to `FLOOR_Y`,
i.e. **below** the walking level, so the bot faces a hole with water at the bottom rather
than water at its own level. Check the course geometry before blaming the engine — two
courses have already turned out to be broken arenas rather than broken code.

### `nav_ladder` — RED

`ClimbALadderMove` exists and is wired (`Node.java:134`). It used to press **jump only**,
with the agent's current yaw; a ladder is climbed by holding **forward into it**, which is
what produces the `horizontalCollision` that `Agent.java:719` needs to grant climbing speed.
Fixed to face the ladder and hold forward+jump — the course is still red, so something
further along the chain remains.

---

## VERIFIED SWEEP, warmed stand, end of the 2026-07-29 run — 9/10

flat, staircase, descend, gaps (14-17 fps) · steep, break, wall2, ladder (12.7-16) ·
water PASS 2/2 · slime FAIL at 14.4.

This 9/10 is worth more than the 9/10 the night started with: `nav_water` now passes HONESTLY.
Both ways round it — a walkable rim and minable walls, both of which I had built into the
arena myself while fixing something else — are closed, so the course finally measures a swim.

Swept with a warm-up run first, because the first run after recreating the client is
unreliable (see below).

## State as of the end of the 2026-07-29 run

| course | state |
|---|---|
| flat, staircase, descend, gaps, steep, break, wall2, ladder | GREEN |
| water | GREEN-ish: 5 passes in 6, and now an HONEST pass — two bypasses I had built into the arena (a walkable rim, minable walls) are closed, so it measures swimming |
| slime | RED: 14.4 blocks short, ONE block placed per run |

⚠️ **A number I reported and cannot reproduce:** one slime run placed SEVEN blocks and closed
to 6.3. Repeated measurement gives one placement per run and 14.4 every time. Treat the 6.3 as
an outlier, not as a level that was reached — the honest figure is 14.4.

Search cost was the other big find: 2.2-2.4 ms PER NODE, because every "is this water / is it a
ladder / does a body fit" was a fresh live-world lookup from a background thread. A per-search
memo took water from 2-3 in 4 to 5 in 6. It did NOT help slime, so the bridge loop is limited
by something else.

## Bridging: planned, plumbed, not yet executed (2026-07-29)

The user's correction reset this whole area: **baritone does not build jumps out of physics —
it reaches anywhere by BREAKING AND PLACING.** Tungsten could break and could not place, so a
gap it was unable to jump was a dead end even with a stack of blocks in hand.

Three links, found and fixed in order:

1. **No place move existed.** `breakThrough` had no mirror. `placeAcross` now emits a move
   into a cardinal hole — no floor, body fits once there is one, the cell below empty, a solid
   face to click against — priced at 2.5 walks, deliberately dearer than a jump so the search
   still jumps what it can jump.
2. **The plan was thrown away at the seam.** `Result.toBlockNodes` carried `toBreak` and not
   `toPlace`, so every bridge the planner worked out died on the way to the executor. One
   line. After it the log shows `Path needs bridging: 1 block(s) at segment end`.
0. **CORRECTED: the drop IS planned, and the walker takes it SOMETIMES.** A diagnostic in the
   move itself settles the planner side — `SLIMEDROP from (6,-53,z) reach=3 drop=8 ->
   (9,-60,z)`, 553 times in a run, exactly the intended geometry: off the pad's lip onto the
   slime. So the earlier "the walker parks at the lip" was too absolute; it parks on SOME runs
   (final 14.7-20.7) and crosses on others (8.1). The variance is in EXECUTION of a correctly
   planned drop, not in the plan.
   Note against my own method: I first grepped for this with a pattern that did not match and
   concluded the move was never emitted. Always confirm the diagnostic channel is alive before
   reading an absence as evidence.
0b. **(superseded) The walker parks at the lip, so every build beyond the drop is discarded.** Measured with
   a distance on the drop counter: `BUILDDROP dist=10.7 at 6,...` — the bot is standing on the
   pad's last block and the build point is 10.7 blocks away, down in the pit. The leg towards
   the work is never walked, so the plan is thrown away 12 times out of 12. It is not the
   bookkeeping and not the arrival check: the walker simply will not go over the edge, and
   every bridge the search wants to lay is on the far side of that edge. THAT is the next
   thing to read — the walker's step logic at a drop — and it is a different place from where
   the last three passes were looking.
3. **The bridge is only ever planned from the WRONG side.** Every bridge in the log sits at
   `8,-61,z` — the slime level, seven blocks below the launch pad. Nothing is planned from the
   pad itself, and the searches that start there report `1 nodes, 1 wp`: one node expanded and
   the open set empty, which is what a search looks like when the bot is AIRBORNE — no
   support, so no moves. In other words the bot leaves the pad before it ever plans to build
   from it, and only starts thinking about bridges once it has already fallen.
   Not a budget problem: the budget is 250 ms and the searches that do run expand 164 nodes,
   so they exhaust the reachable set rather than run out of time.
4. **Execution aborts.** `Bridge place aborted (timeout or out of reach)` — the executor gives
   up when the target is beyond 5.5 blocks or after 200 ticks. The bot is not being delivered
   to the bridge point, so the placement waits and times out. THAT is the next step.

Measured on `nav_slime` along the way: final distance 20.7 -> 13.2-14.4, and self-falls to
ZERO across three runs where the bot used to kill itself. The course is still red.

⚠️ Do not repeat this: I spent many passes proving with physics that the slime bounce cannot
cross that gap and concluded the course was unwinnable. It is unwinnable BY BOUNCING. The
test that settles a course's validity is the user's: **would baritone pass it** — and baritone
would have built across.

## The bridge could only ever be one block long (2026-07-29, root cause)

`nav_slime` was the last red course, and the reason turned out not to be the slime at all.
The course is crossed the way baritone would cross it — a bridge of placed blocks over the
gap — and that bridge was **unplannable by construction**:

```java
BlockPos against = new BlockPos(from.x, from.y - 1, from.z);
if (world.getBlockState(against).getCollisionShape(world, against).isEmpty()) return;
```

Placing needs a face to click against, and `placeAcross` looked for that face **in the
world**. The face for the second plank of a bridge is the first plank — a block that exists
only in the plan at search time — so the search gave up after one placed block. `pillarUp`
had the identical flaw, capping a tower at one block. Any route needing two or more placed
blocks was therefore impossible, which is a whole class of route rather than a corner case:
getting anywhere at all by breaking and placing is precisely what baritone does that this
planner could not.

Fix: nodes carry `placedDepth`, and `branchPlaced(node, x, y, z)` walks the parent chain to
ask whether **this route** has already put a block there. The walk stops at the first
ancestor that placed nothing, so it costs nothing on routes that build nothing. Support is
now "solid in the world OR placed by this branch" in both `placeAcross` and `pillarUp`, and
a plank this branch already laid is walked over rather than placed on twice.

### How the root cause was found, and two dead ends on the way

The bot parked at the launch pad's lip: `minY` stayed at -53 and `maxX` at 6.7-6.9 on three
runs of four. A `WALKSTOP` diagnostic — print the gate's inputs whenever the walker is on
the ground with movement NOT pressed — gave the state directly:

```
WALKSTOP pos=(6.7,0.5) wp=(10,-60,0) dist=0.8 yawErr=51 facing=false
```

Two things came out of that line, one of them a red herring:

- **DEAD END, do not retry: "two owners of the camera".** The reading that the executor's
  place-aim and the walker's waypoint-aim were fighting looked compelling. Letting the
  builder own the aim outright — walker still walking, no longer gating on an aim it may not
  set — changed nothing measurable: 13.6 / 7.6 / 7.8 blocks short against 13.7 / 7.9 before
  it. Reverted rather than kept on faith.
- **Real defect, fixed:** `dist=0.8` was the distance to the waypoint the walker had just
  LEFT — it is not recomputed when the waypoint advances, and it also feeds the ladder
  arrival threshold.

Also measured while chasing this, and worth knowing: **`slimeCrossing` ships OFF**
(`TungstenConfig.slimeCrossing = false`), so `SlimeBounceTask` started **zero** times across
four runs while the planner offered the drop onto the pad 217 times. The bounce path was
never under test. That matters less than it sounds — bouncing is not how this course is
meant to be passed — but "the task never ran" is not the same finding as "the task ran and
failed", and the logs will read as the latter if you do not know this.

## CLOSED: nav_wall2, and the pillar hand-off that never once fired (2026-07-29)

`nav_wall2` went red when the search started preferring chained pillars over a single
2-block climb, and the cause was a test that had been wrong the whole time:

```java
if (jump != null && player.getBlockPos().isWithinDistance(jump, 1.5)) {
    pendingPhysicsTarget = null;   // "already there — nothing for physics to do"
}
```

A pillar target is ONE BLOCK STRAIGHT UP — distance 1.0, inside the radius — so every
pillar hand-off was discarded on the tick it was armed. Measured across one run: 54 of 82
plans flagged a pillar as their first move, `HANDOFF` and `Pillaring up` fired **zero**
times, and the navigator replanned 26 legs while the bot stood 7.5 blocks short at the foot
of its wall. The course had been passing only because a 2-block climb lands 2.2 away and
cleared the test by 0.7 of a block. It was never right, just lucky — which is why it broke
the moment the search gained a cheaper way up.

Arrival is a horizontal question plus a height check: you cannot walk upwards. After the
fix, nav_wall2 is **PASS 3/3** (1.2 / 1.2 / 1.1). The one FAIL seen just after the fix was
the first run following a container recreate — the known cold-start effect, not the code.

How it was isolated, for the next person: the sneak port was stashed and rebuilt (identical
7.5 / 7.5, so not that), the leg-cut experiment was reverted (nav_bridge recovered to PASS
while nav_wall2 stayed broken, so not that either), and only then was the distribution of
`firstPhysics` over a whole run counted. That distribution — 54 ones — was the fact that
pointed straight at the guard.

## Baritone's placement model, read at last (2026-07-29)

Prompted by the user, and it should have been the starting point rather than the fallback.
`MovementTraverse.cost` (baritone/src/main/java/.../movements/MovementTraverse.java) does two
things tungsten did not:

1. **Side place first, backplace second.** It tries all four horizontals plus down of the cell
   being paved, SKIPPING the direction that would be a backplace, and only if none of them
   can be placed against does it fall back to placing against the block under its own feet —
   at a different price, `SNEAK_ONE_BLOCK_COST`, because a backplace IS a sneak. Tungsten's
   `placeAcross` only ever implemented the backplace.
2. **It sneaks.** `updateState` holds `Input.SNEAK` as soon as it is close to the cell and
   only clicks once `ctx.player().isInSneakingPose()`; if it has come too close it presses
   `MOVE_BACK` first. Tungsten released the movement keys and clicked, and releasing keys does
   not cancel momentum — the bot slid off the lip it was paving from.

`canPlaceAgainst` is also stricter than tungsten's "collision shape is not empty": normal
cubes and glass only, because the check exists to answer "can I look at a side face and place
against it", which carpets and the like fail in practice.

Ported so far: the sneak and the click-only-when-sneaking gate. Measured neutral on both
nav_slime (20.7 / 8.8 / 8.3, unchanged) and nav_wall2 (identical with and without) — kept
because it is upstream's actual behaviour and the failure it addresses is real, but it has
not paid for itself yet and that is not hidden here. NOT yet ported: side-place preference,
the two-tier cost, MOVE_BACK when too close, and the stricter canPlaceAgainst.

## Where to fix things (strategy, not band-aids)

1. **One block planner.** `FastPlanner` is the correct base; move the remaining capabilities
   into it (ladder, water, slime, place/pillar). Delete `BlockSpacePathFinder` afterwards.
2. **`BlockPathWalker` must not own a search.** It should execute the path it is given.
   `CombatPathfinder` belongs to combat.
3. **One pipeline, not two.** Done for `;goto`: physics is now an executor for
   `needsPhysics` segments, not a second router. The other entry points that still start
   their own search (`followPlayer`, altoclef goal tasks) should be moved the same way.
4. **One key owner.** Combat already does this (`CombatMoveIntent`); navigation does not.

## nav_bridge after the verbatim port: green at 15-18 fps, void fall at 10 fps (2026-07-30)

The baritone movement port landed (`62e1108` substrate + MovementTraverse/MovementPillar,
`71254fd` the bridge wiring) and nav_bridge went **PASS 3/3** — 12.5s / ~14s / 18.0s, final_dist
0.4 / 0.6 / 1.0, no self-falls, no freezes, at **avg_fps 14.2-18.3**.

Re-measured independently afterwards on the same commit: **FAIL 3/3, final_dist 22.5, avg_fps
9.9-10.0** — the void-fall signature. And in a full end-to-end sweep, also FAIL, with the suite at
10/12. `uctest-mc-tester2` was already stopped, so it is not that; the host is simply carrying the
user's production containers again.

So the port is correct and the manoeuvre works — three passes prove it — but it is **not tick-rate
robust**: somewhere between 10 and 14 fps it stops surviving. That is the same class of defect as
the aim/stage machines that assume 20 tps, and it is now the thing standing between this course and
a reliable green. It is a real gap, not a stand artefact: a bot that only bridges on a fast client
is not finished.

What NOT to conclude: that the port is wrong. `placeStats` reads `called=0` on the new path, i.e.
the old forged-placement route is genuinely dead and the ported movement is doing the work.

### CORRECTION: the live-trace fix is NOT proven to be what fixed nav_bridge (2026-07-30)

The commit for it says "this is what the fps sensitivity was". That claim is not supported by
its own numbers and is withdrawn here.

| when | isolated nav_bridge | avg_fps |
|---|---|---|
| before the live-trace fix | FAIL 3/3, 22.5 | 9.9-10.0 |
| after it | PASS 3/3, 1.2-1.4 | 20.0-21.7 |
| after it, inside a full 12-course sweep | **FAIL** | ~10 (late-sweep) |

The fps doubled between the two isolated measurements, and the host's load is not something
this session controls — the user's production containers come and go. So the pass may be the
fix, or it may be the machine, and the in-sweep FAIL at ~10 fps points at the machine. Both
readings survive the evidence, which means neither is established.

To settle it, and it is one experiment: pin the two builds against each other in the SAME
window — check out the previous commit, run nav_bridge three times, check out this one, run it
three times, and compare only if both sets report a similar avg_fps. Do not compare across a
gap in wall-clock time on this host.

The live trace is kept regardless: reading a once-per-render cache in a gate that upstream
ray-traces every time is wrong on its own terms (RayTraceUtils.rayTraceTowards), whatever it
turns out to be worth on this stand.

### A/B SETTLED: the port fixed nav_bridge, the live trace did not (2026-07-30)

Both builds run back to back in ONE window, so the host load is the same for both. Only
`RealPlacement.java` differs.

| build | nav_bridge x3 | avg_fps |
|---|---|---|
| A — cached `mc.crosshairTarget` (pre-fix file) | **PASS 3/3** — 1.1 / 1.2 / 1.1 | 18.7-20.3 |
| B — live `RotationHelper.liveHit` | 3.9 FAIL, 1.0 PASS, 1.3 PASS | 18.3-21.5 |

So the live trace is NOT what made the course pass — the old file passes 3/3 at the same fps,
and if anything B is marginally worse (one FAIL, within this stand's noise at n=3). What made
nav_bridge pass is the **verbatim movement port itself** (`71254fd`), and the 22.5 failures
measured earlier were the host at ~10 fps, exactly as the withdrawn claim feared.

The live trace is KEPT anyway, on its own terms rather than on a result it did not produce:
upstream ray-traces in this gate every time (`RayTraceUtils.rayTraceTowards`) and a
once-per-render cache is stale by 1-2 ticks at 10 fps. It costs nothing measurable here.

**What this leaves as the real open problem:** nav_bridge passes at 18-21 fps and fails at ~10,
i.e. the ported manoeuvre is not tick-rate robust — which is also why it is red inside a full
12-course sweep, where fps sags by the eleventh course. That is the next target, and it is a
genuine defect: a bot that only bridges on a fast client is not finished.

#### Tick-rate robustness: what has already been ruled out

Checked so the next pass does not re-check it:

- **Injection point is correct.** `MovementQueue.tick` runs inside
  `MixinClientPlayerEntity`'s `@Inject(method = "tick", at = @At("HEAD"))`, so the movement's
  inputs are set BEFORE the player's own movement for that tick. A one-tick input lag — which
  at 10 fps would be 100 ms of walking, easily a step off a lip — is not the mechanism.
- **Key ownership is enforced.** The same mixin skips `BlockPathWalker`, the build primitives,
  the crossing and the physics executor entirely while the queue runs, so it is not contention.
- **The placement gate is not the discriminator.** Settled by A/B above: the cached-crosshair
  build passes 3/3 at the same fps.

So what remains to investigate is inside the manoeuvre's own timing: the 4-tick
`BlockPlaceHelper` gate (upstream `rightClickSpeed`), and how many ticks the bot spends
between leaving support and the block existing. The measurement to take first is a tick trace
of ONE crossing at ~10 fps against one at ~20: where do the extra ticks go, and is the bot
airborne during them.

#### FOUND: the queue aborts on OFF-PATH DRIFT, not on place rate (2026-07-30)

The tick trace of a failing sweep run, which is what the fps sensitivity actually is:

```
MovementQueue: too far from path (3.4)
MovementQueue: too far from path (3.3)
MovementQueue: rewound 7 -> 5
MovementQueue: rewound 13 -> 11
MovementQueue: 16 traverse(s) 0,-53,0 -> 16,-53,0
MovementQueue: 14 traverse(s) 0,-60,0 -> 14,-60,0
```

The manoeuvre is not too slow and the placement gate is not starving — the bot DRIFTS 3.3-3.4
blocks off its path and the queue gives up. The 4-tick `BlockPlaceHelper` hypothesis is refuted.

Two things follow, and both are upstream behaviour we did not carry over:

1. **The tolerance is tuned for a 20 tps client.** Baritone's `MAX_DIST_FROM_PATH` (2.0) and
   `MAX_MAX_DIST_FROM_PATH` (3.0) assume ticks arrive on time. At ~10 fps each tick moves the
   body further, so the same walk overshoots past a threshold that was never meant to be a
   fps-dependent quantity.
2. **Upstream does not ABORT on off-path — it RE-PLANS.** `PathingBehavior` re-searches on the
   same tick a segment fails; the audit already recorded this as tungsten's biggest execution
   gap ("its watchdog hands over to a caller that does not exist"). Our queue rewinds and then
   gives up, so a recoverable drift ends the whole crossing.

Next fix, precisely: on `too far from path`, re-plan from the bot's ACTUAL position and continue,
the way `PathingBehavior` does — instead of rewinding twice and abandoning. That is a closed loop
and it removes the fps dependence, because a drift becomes a re-plan rather than a failure.

#### CLOSED: the drift was the bot walking BACKWARDS, and the suite is 12/12 (2026-07-30)

The drift above is real but it is a symptom, not a cause, and the cause is one line of upstream we
never ported. A per-tick trace of the ported movement — body, camera and keys on the same line —
caught it at the seam where the sneak-backplace hands over to the step after it:

```
MV 12,-60,0->13,-60,0 pos=13.30 yaw=90/90   err=0    keys=Su   <- plank placed, facing BACK
MV 13,-60,0->14,-60,0 pos=13.30 yaw=90/-90  err=-180 keys=F    <- "forward" pressed...
MV 13,-60,0->14,-60,0 pos=13.20 yaw=81/-91  err=-171 keys=F    <- ...runs the bot BACKWARDS
MV 13,-60,0->14,-60,0 pos=12.87 ...
MovementQueue: off path (3.1) at 10.96,-60.00,2.13 ground=true
```

A backplace deliberately faces backwards down the bridge (`MovementTraverse.updateState`, the
`dist2 < 0.29` branch), so the movement that follows it asks for a 180 turn AND presses MOVE_FORWARD
in the same tick. Baritone may do that because its camera is instant: `LookBehavior.onPlayerUpdate`
PRE calls `player.setYaw(...)` on that very tick, and `MixinEntity` (baritone .../launch/mixins/
MixinEntity.java:43-66, identical file in `shredder/`) swaps the yaw around `Entity.updateVelocity`
so the input vector is resolved in the REQUESTED facing whatever the camera is doing. Tungsten aims
through `WindMouseRotation`, stepped once per RENDER FRAME, so every direction key was resolved in
the previous facing. At 25 fps the turn costs half a block and the course still passes; at the 9 fps
of a full sweep it costs three, the queue calls that off-path, the rewind re-arms the sprint guard,
and the bot sprints into the void — 22.5 blocks short, self_falls=1.

**The fix is that mixin, ported:** `Movement` publishes the rotation it asked for as a per-tick
motion frame (`motionYaw`/`motionPitch`), `MixinEntityMotionYaw` swaps it in around
`Entity.updateVelocity` and back out, and it is cleared at the RETURN of `ClientPlayerEntity.tick`
— upstream's "the target is done being used for this game tick". Scope: the client player, on ticks
a ported movement declared a rotation, i.e. only while `MovementQueue` runs.

**MEASURED AND REVERTED — do not retry:** holding the direction keys back until the CAMERA reached
a FORCED target. No change at all (22.5 before, 22.5 after, avg_fps 8.8 both). The branch that walks
the bot backwards is the `MovementHelper.moveTowards` fall-through, whose target is UNFORCED, so the
gate never saw it; and widening it to every target would stall the bot through every heading change,
which is not what upstream does. Upstream STEERS.

**Second defect, found by the first one's fix and fixed with it.** With the bridge working, the run
still failed at `final_dist 3.5`: the bot bridged the lip, handed the last gap to physics
(`physics owns the jump -> 19,-60,0`), and three seconds later `FastNavigator: no progress, handing
over`. The stall watchdog counts a stationary bot as failure, and `awaitingPhysics` — this
navigator having deliberately stopped and asked another engine to own the next piece — was not in
its list of things that count as progress, though the build queues already were. The jump then
landed at x=19.57 with nobody left to plan the last 3.4 blocks and the bot stood there for 104 of
the 120 seconds. One clause, same shape as the BUILDING-IS-PROGRESS fix beside it.

##### The bench that made this measurable

`docker update --cpus 1.2 uctest-mc-tester1` pins the client at 5-10 fps deterministically, which is
the condition a full sweep reaches by its eleventh course. Before this, low fps could only be got by
waiting for the host to be busy, and every A/B was contaminated by that. (`maxFps` in options.txt is
NOT a lever: `startapp.sh` inside the image rewrites it to 30 on every boot.) Undo with a
`--force-recreate`, which `deploy/deploy_jar.sh` does anyway.

##### Numbers, all on that bench

| build | nav_bridge | final_dist | self-falls |
|---|---|---|---|
| before (2c51266) | FAIL 3/3 | 22.5 | 1 |
| + camera gate on forced targets | FAIL | 22.5 | 1 | (reverted)
| + motion frame | FAIL (goal only) | 3.5 | 0 |
| + physics wait counts as progress | **PASS 3/3** | 1.6 / 0.8 / 1.3 | 0 |

Baselines on the same bench: nav_flat 1.0, nav_wall2 0.9, nav_hazard 1.6, nav_gaps 0.7, all PASS.

**Full sweep: 12/12**, at avg_fps 5.3-9.0 — i.e. green under conditions HARSHER than the ~10 fps
that used to score 10/12. `nav_slime` came with it (t=29.0s, final_dist 1.3) exactly as expected:
it needed the same bridging.

## 12/12 — the whole nav suite green in a full sweep (2026-07-30)

```
nav_flat nav_staircase nav_steep nav_gaps nav_descend nav_water
nav_ladder nav_slime nav_break nav_wall2 nav_bridge nav_hazard   all PASS
12/12 ok, gate failures: 0, invalid (host starved): 0
```

`MovementQueue` reports two chains and both finish — `16 traverse(s) 0,-53,0 -> 16,-53,0`,
`chain complete`, `14 traverse(s) 0,-60,0 -> 14,-60,0`, `chain complete` — with no off-path
aborts at all. Bridging is done by the ported baritone movements end to end.

Getting here took, in order: the search's own logging out of its inner loop (164 nodes in
204 ms -> 202 in 1.7 ms), the search remembering blocks it places, a hazard predicate the
planner never had, an arrival test that mistook a cell overhead for one underfoot, the
verbatim movement port, and finally treating off-path drift as a re-plan rather than a
failure. Every step of that is above, including the parts that measured worse and were
reverted.

Standing caveat, so this is not read as more than it is: the stand's fps varies with the
host's other containers, and nav_bridge has passed at 22-24 fps and failed at ~10. A green
sweep is a green sweep, but the low-fps behaviour is not yet proven and AC-1 in TODOS.md
still stands.

## THE CHASE DOES NOT USE THE FAST PLANNER AT ALL (2026-07-30) — AC-1 root cause

The user's complaint, verbatim: *while the enemy runs away we recompute the whole route and end
up 100+ blocks behind*. Reproduced on the bench and traced, and the cause is not a tuning
problem — the chase runs on the wrong engine.

`chase_terrain`: **FAIL — contact=None, kills=0** over 120 s of pursuit. `chase_flat` passes
(contact 12.3 s, avg dist 4.64), so the failure needs terrain to show.

The decisive measurement is what is NOT in the log. Across a whole failing run:

| fingerprint | count |
|---|---|
| `FastPlanner:` | **0** |
| `Walker: BFS` | **0** |
| `MovementQueue:` | **0** |
| `physics owns` | 0 |

Zero. The block planner never runs during a chase. `PunkPlayerTask` hands the approach to
`FollowEntityTask`, which steers with `BlockPathWalker.steerLive(...)` — a beeline at the target
— and whose "primary pathfinder" (`FollowEntityTask.java:279`, `startFind`) is
`TungstenModDataContainer.PATHFINDER`, the **physics** A\*. So the pursuit is: beeline, and when
that is not enough, run the slow simulation search.

That is exactly backwards from the agreed engagement order (`TODOS.md`, AC-2.1: block route
first, always; physics LAST, only when nothing else reaches). It also explains the shape of the
complaint precisely: the physics search is the one that takes real time, and it is being asked
to keep up with a runner.

Note the bench's own asymmetry, which makes it a fair test of exactly this: the RUNNER flees
with `@goto`, i.e. on baritone/shredder, while the CHASER pursues on tungsten. Baritone's block
route outruns our physics search — which is the whole reason the user asked for baritone's speed
as well as its building.

Next: give the chase the fast block route (plan with `FastPlanner`, extend rather than replan)
and leave physics as the last resort, per AC-2.

### CORRECTION and the real chase evidence (2026-07-30)

The section above concluded "the block planner never runs during a chase" from an absence of
log lines. That inference was WRONG and is withdrawn: `chase_terrain` does not set
`verboseDebugLogging`, and it defaults to false, so the planner's summary line was gated off.
The channel was dead, not the code. (This file already warns about exactly that mistake; I made
it anyway. The scenario now sets the flag, so the next reader gets real evidence.)

What the source DID establish, and what stands: the branch used `CombatPathfinder`, capped at
`MAX_RADIUS = 25` (CombatPathfinder.java:29), while the bench sends the runner 140 blocks. A
25-block search cannot route to a target 140 blocks away. That is now `FastPlanner`, which has
no radius cap.

With logging on, the honest picture of a failing `chase_terrain` (contact=None, kills=0):

| fingerprint | count over ~180 s |
|---|---|
| `FastPlanner:` | 4 |
| `Walker: direct` | 3 |
| `Walker: BFS` | **0** |
| `MovementQueue:` | 0 |

So the planner does run now — but only FOUR times in three minutes, and its route is never
walked. Two causes, both visible in the code:

1. `startFind` is only reached when the physics engine is idle
   (`!pathfinderActive && !executorRunning && !stopRequested`, FollowEntityTask.java:279), and
   the physics search occupies most of the time — so the block plan is computed rarely.
2. `BlockPathWalker.start(target, bfsPath)` begins in DIRECT mode with the route only as a
   fallback ("Start with direct-sprint toward target. BFS path is fallback",
   BlockPathWalker.java:87). So even a computed route is not followed; the bot beelines.

That is AC-1.4 inverted: we are supposed to run the exact block route immediately and refine
while running. Next step is to walk the ROUTE in a chase and stop gating planning on the physics
engine being idle — measured against both chase courses and the nav sweep, since chase_flat
passes today WITH the beeline.

### chase_terrain: the bot gets stuck EARLY, pushing into terrain it cannot leave (2026-07-30)

Five iterations improved the pursuit's numbers without touching the gate, because the framing
was wrong. The chase does not fall behind gradually — it stops.

| run | freeze position | start |
|---|---|---|
| A | (-270.30, 114.02, 284.50) | (-288, 117, 288) |
| B | (-270.30, 114.02, 284.50) | same |
| C | (-252.68, 107.00, 286.18), three windows | same |

**Correction to an earlier claim in this file:** two runs freezing at an identical position led
me to call the point deterministic. Run C froze somewhere else entirely, 18 blocks further on
and 7 blocks lower. It is not one cursed cell; it is terrain the bot cannot get out of, wherever
it first meets it.

What the bot is doing there, measured: `WALKSTOP` — the diagnostic that fires when the walker is
on the ground with movement NOT pressed — printed ZERO times. So the walker is pressing forward
the whole time and the body does not move. It is pushing into something. `Walker: danger` also
appears once per run, and the walker's own comment says a 2-block wall reads as danger and it
cannot climb.

Elevation says the same: start y=117, freezes at y=114 and y=107. The route descends and then
the bot cannot climb back out.

So the open question is NOT "why are we slower than the runner" but: **what does the block route
do when the terrain requires a climb the walker refuses, and why does nothing recover?** The
physics engine is supposed to own exactly that (it has the jump moves), and per AC-2.3 it is the
last resort — but here it is the case that matters.

Numbers moved by the five pursuit iterations, for the record, none of which took the gate:
plans 4 -> 15 -> 97, one-waypoint stumps 93 -> 1, routes walked 2 -> 8, chase_flat 4.64 -> 3.74.

### chase_terrain: 59% of the pursuit's active ticks think it has ARRIVED (2026-07-30)

Six iterations went into pursuit logic — planner choice, planning frequency, walking the route,
pathStart, mid-walk replanning, driving through the navigator — and none took the gate. The
counters the code already carried answer why in one line:

```
chaseStats: called=10786 inactive=7771 active=3015
            | reached=1781 steer=615 leap=0 cooldown=195 losBlocked=981
punkStats:  called=10797 inactive=9614 noTarget=239
```

Of 3015 ACTIVE ticks, **1781 — 59% — are spent in the "reached" branch**, i.e. the follow task
believes it has arrived and does nothing. The runner is 140 blocks away and never stops moving.
Steering gets 615 ticks; line of sight blocks 981.

That is the mechanism behind every symptom recorded above: the bot standing still while the
walker reports itself running, the freeze windows, the pursuit ending 18 blocks in. It was never
about being slower than the runner, nor about which engine plans — the chase simply stops
because something says it is already there.

Next pass starts at that branch: what `effectiveDist` and `closeEnough` actually are on those
1781 ticks. Print them; do not reason about them.

Also worth noting for whoever picks this up: `punkStats` shows the punk task itself inactive on
9614 of 10797 calls, with noTarget on 239. The two counters together say the chase is idle far
more than it is chasing.

#### RETRACTION: "59% of ticks think it has arrived" was a misread label (2026-07-30)

The section immediately above is wrong and is withdrawn. The `reached=` field in `chaseStats`
is `FollowEntityTask.followTicks`, incremented at FollowEntityTask.java:245, and the comment
beside its declaration says exactly what it means: *"the first version of this counter sat deep
in the method behind several early returns and so measured 'reached the steering decision', not
'was called'"*. It counts reaching the steering DECISION, not arriving at the target. 1781 of
those is healthy, not a defect.

The correct reading of the same numbers:

```
active=3015 | reached(=decision point)=1781  steer=615  losBlocked=981  cooldown=195
```

Steering requires line of sight (`hasLineOfSight(effectiveTarget.add(0,1,0))`), and **981 active
ticks — about a third — have it blocked**, against 615 that actually steer. That fits the two
courses exactly: `chase_flat` is open ground and passes; `chase_terrain` is broken ground where
LOS is lost constantly, and there the pursuit depends entirely on the fallback route path.

So the question for the next pass is what happens on the 981 LOS-blocked ticks — not whether
the bot thinks it has arrived. Print the state there.

Recorded as a retraction rather than an edit because misreading one's own instrument is exactly
the failure this file exists to make expensive.

### chase_terrain: steering barely happens on real terrain (2026-07-31)

Two runs of the same course, same build, measured with `chaseStats`:

| run | active | steer | losBlocked | cooldown |
|---|---|---|---|---|
| A | 3015 | 615 | 981 | 195 |
| B | 3635 | **7** | 441 | 273 |

Seven steering ticks out of 3635. Live-steer is the chase's PRIMARY mode and it is gated on
line of sight, so on broken ground the pursuit runs almost entirely on the fallback block route —
the path that has no climb hand-off, which is where the bot gets stuck. Run A and run B differ
only in the terrain the generator handed them, which is why the two courses split so cleanly:
`chase_flat` is open ground where steering works and it passes; `chase_terrain` is not.

Also recorded, because it cost a pass: a diagnostic attempt that added counters inside
`FollowEntityTask` took the task's `active` ticks from 3015 to **ZERO** — the chase never
activated at all. Reverted; `active` came back at 3635. A counter added to an activation path is
not free, and "it only adds logging" is not a safe assumption there.

### The BFS walker has NO bail signal at all (2026-07-31)

Tried giving the chase the climb hand-off that `FastNavigator` has: on
`BlockPathWalker.wasStoppedByBail()`, if the current waypoint is above jump height and roughly
overhead, hand it to `PillarTask`. It fired **zero** times, and the reason is exact:

`stoppedByBail` is set in ONE place — `BlockPathWalker.tickDirect` (:283) — and on bail that
code calls `switchToBFS()` and keeps running. So the flag means "direct mode gave up, now
walking the route", not "the walker is stuck". **The BFS mode sets it never.** A caller watching
`!isRunning() && wasStoppedByBail()` therefore cannot see a BFS-mode obstruction at all, which
is why the chase presses into a wall until the run ends with nobody asked to solve it.

That is the shape of the real fix, and it is not another hand-off: **the BFS walk needs a stuck
signal of its own** — it currently pushes forward forever with no notion of failing. Baritone's
executor has exactly this (per-move cost-proportional timeout, graduated off-path distance, live
cost re-verification) and `docs/BARITONE-PORT.md` already lists it as tungsten's biggest
execution gap: "one failure detector where baritone has five".

The inert hand-off was reverted rather than left in place.

### A stuck signal for the BFS walk: right idea, wrong alone (2026-07-31)

Gave `tickBFS` what it has never had — a way to say "I am pressing forward and not moving":
40 ticks of `move` pressed with the body under 0.05 blocks of travel, exempting climbing, being
airborne, and any tick where the executor's place/break queue or `MovementQueue` is running
(standing still IS the job while building).

Measured: the nav suite went **12/12 -> 11/12 with a real gate failure** — so the definition
catches at least one legitimate pause that none of those exemptions cover. Reverted.

Two things to carry forward:

1. The signal is still the right target. `stoppedByBail` is set only in `tickDirect` (:283) and
   means "direct mode gave up", never "the route is blocked", so no caller can see a BFS-mode
   obstruction — which is why the chase presses into a wall until the run ends.
2. It must land WITH its consumer and with a better definition of stuck. A signal nobody reads
   cannot pay for a regression, and "did not move for 2 s" is too blunt: the bot legitimately
   waits on physics hand-offs and on slow water. Baritone's answer is not a timer but
   cost-proportional per-move budgets plus graduated off-path distance — five detectors, each
   converting a specific failure into a re-plan (docs/BARITONE-PORT.md, execution section).

### Why placement-ON breaks nav_water: not bridging into water (2026-07-31)

Switching `planPlaceMoves` on by default takes `nav_water` from 3 passes of 3 to **3 failures of
3 at final_dist 25.5** — a signature nothing like the course's known 1-in-3 flake at ~8.2, and
the bot never leaves the start area.

First hypothesis, and it is REFUTED: that the search bridges INTO the pool. It is plausible on
paper — water has no collision shape, so `supportTop` is NaN ("no floor") and the cell below
reads as empty, i.e. every water cell looks like a hole to pave, while the placement cannot
execute because the ray trace passes THROUGH water and the crosshair never lands on a face.
Guarding `placeAcross` against water destinations changed nothing: still 25.5, 3 of 3.

Next hypothesis, grounded in the source rather than in taste: the flag also unlocks CLIMB moves
above jump height. `climb` is explicitly refused while the flag is off — the generator logs
"CLIMB rejected: planPlaceMoves is OFF" — and when it is on, such a climb is emitted FLAGGED,
which cuts the walked leg and hands the rest to the physics engine. On this course that hand-off
would leave the bot at the start, which is exactly what 25.5 looks like. Measure that before
changing anything: count flagged waypoints and hand-offs on nav_water with the flag on.

Both the flag and the (unmeasured) water guard were reverted rather than kept.

**CONFIRMED by measurement.** With the flag on, `nav_water` reports:

```
PLAN n=10 complete=true firstPhysics=1 flagged=1   x102
HANDOFF = 24     physics owns = 0
bridge planned = 0     pillar planned = 0
```

The flag unlocks NO placement at all on this course — zero bridges, zero pillars. What it
unlocks is a CLIMB, emitted flagged at index 1, so the walked leg collapses to a single cell
immediately; the hand-off then fires 24 times and the physics engine never takes it. Hence 25.5:
the bot never leaves the start.

This is the same family as the nav_wall2 defect fixed earlier — a cut at index 1 produces a leg
of one cell, which `startBFS` refuses (it needs two), so nothing walks and nothing hands over.
The fix belongs there, in how a flagged FIRST move is handled, not in the water course and not
in the flag.

### The 12/12 with placement shipping ON — the honest rate (2026-07-31)

One sweep is not a result, so here are three on the same build (`planPlaceMoves` now true by
default):

| sweep | gate failures | note |
|---|---|---|
| unrecorded #1 | **0** | 12/12 |
| unrecorded #2 | **0** | 11/12, the one non-pass marked INVALID = host starved |
| **recorded** (`--record`) | **2** | `nav_bridge` and `nav_water` |

So: zero gate failures whenever the machine is not loaded, and under the extra load of
per-course ffmpeg exactly the two courses already documented as fragile fail — `nav_water` with
its long-standing 1-in-3 flake, and `nav_bridge` with its known fps sensitivity (passes at
18-24 fps, fails at ~10).

That is the honest reading and it is also the argument for the open AC-1 item: the suite is
green on a quiet machine and not proven on a busy one. Recording is itself a load, which makes
`--record` sweeps a rough low-fps probe — but a deliberate one (`docker update --cpus N`) is
what actually settles it.

### AC-1 SETTLED: the suite holds at a FORCED 10 fps (2026-07-31)

The low-fps question has hung over this work all session — `nav_bridge` passed at 18-24 fps and
failed at ~10, and every attempt to judge it waited on the host being busy, which produced one
withdrawn claim. It is now deterministic:

```
docker update --cpus 2 uctest-mc-tester1      # -> avg_fps 10.0, reproducibly
python deploy/runner/run_suite.py nav
```

Result at that limit, with `planPlaceMoves` shipping ON:

```
nav_flat nav_staircase nav_steep nav_gaps nav_descend nav_water
nav_ladder nav_slime nav_break nav_wall2 nav_bridge nav_hazard   all PASS
12/12 ok, gate failures: 0, invalid (host starved): 0
```

So the fps sensitivity recorded earlier is GONE — and it went away with the work that landed
since, not by luck: the verbatim movement port, the placement gate going through the real ray
trace, and the block-budget guard on climbs. `nav_bridge` in particular now passes at the exact
fps at which it used to fall into the void.

Method note worth keeping: `--record` sweeps are a rough low-fps probe (per-course ffmpeg is
itself load), but `docker update --cpus N` is the deliberate one. Judge low-fps behaviour with
the limit, never by waiting for the machine to be busy.

### The stuck signal, attempt two: safe but inert, and exactly why (2026-07-31)

Re-applied the BFS stuck detector (3 s of pressing forward without moving) with a wider
exemption than the first attempt: place/break queue, `MovementQueue`, AND an active physics
search or executor.

Measured, both directions:

- **No false positives on nav.** `nav_gaps` — the course the first attempt was blamed for —
  passes 3/3 with the detector in, and the detector fires ZERO times. The sweep failure that
  first attempt was blamed for was the course's own documented 1-in-3 flake.
- **But it fires ZERO times in a chase too**, which is the one place it exists for.

The reason is the exemption itself: `busyElsewhere` includes `PATHFINDER.active`, and during a
chase the physics search runs almost continuously (that is the measured shape of
`FollowEntityTask` — it starts a search whenever it is idle). So the guard added to protect nav
silences the detector precisely where the bot is stuck.

Sharpens the next attempt: the exemption must distinguish *"physics is solving the obstacle in
front of us"* from *"physics happens to be running while we walk"*. A pending hand-off for THIS
waypoint is a legitimate pause; a background search is not. Reverted rather than left inert.

### The chase does not stall in tickBFS at all (2026-07-31)

Third attempt at a stuck signal, this time NARROW — exempting only a build in progress
(place/break queue, `MovementQueue`), not a running physics search. It fires **zero** times in a
chase, exactly like the wide version. So the physics exemption was never the reason.

The conclusion is stronger than the fix that was attempted. BOTH diagnostics that live in
`tickBFS` — `WALKSTOP` (on the ground, movement not pressed) and this stuck detector (movement
pressed, body not moving) — report zero across whole failing runs. Two complementary conditions,
both silent, in the same method. **The chase's stall does not happen inside `tickBFS`.**

That redirects the next pass away from the block walk entirely. The walker has two modes and the
chase's primary one is DIRECT (live-steer); `tickDirect` has its own bail which switches to BFS.
Where the pursuit actually spends its stalled time is now the open question, and the cheap answer
is one line: log the walker's mode per N ticks during a chase and count the distribution. Do that
before touching any more code — three attempts here have each been aimed at a method the bot was
not in.

Reverted; nothing inert kept.

### WHERE THE CHASE ACTUALLY GOES: the walker is OFF for 80% of it (2026-07-31)

The one-line experiment that should have come first. Counting the walker's mode per game tick
through a failing `chase_terrain`:

```
WALKMODE off=14339  bfs=3655  direct=6
```

- **off: 14339 ticks — 80% of the pursuit, the walker is not running at all**
- bfs: 3655 (20%)
- direct: **6 ticks**, i.e. never

Two models die here, both of them mine:

1. "Live-steer is the chase's primary mode." It is not — 6 ticks in a whole run. `FollowEntityTask`'s
   `steer` counter counts REQUESTS to `steerLive`, not ticks spent steering, and I read it as the
   latter for several passes.
2. "The bot presses into terrain it cannot climb." For 80% of the chase nothing is pressing
   anything, because no walker is running. That is also why every diagnostic inside `tickBFS`
   reported zero: not because the bot was elsewhere in the method, but because it was nowhere.

So the question is not how the walk fails — it is **why the walker is off 4 ticks out of 5**
while a chase is in progress. That is a `FollowEntityTask` question (who starts the walker, and
what stops it), not a `BlockPathWalker` one, and it is where the next pass starts.

The mode counters are kept: they are the instrument that answered this, they are gated on
verbose logging, and they cost three increments a tick.

### It is not the walker that is idle — it is the whole chase (2026-07-31)

Removing the 2-second replan interval for an idle walker changed nothing:
`off=16486 bfs=3712 direct=2` against `off=14339 bfs=3655 direct=6` before. So the interval was
not why the walker sits off 80% of a pursuit, and that model is dead too.

The numbers line up with one measured earlier and not connected until now:

```
WALKMODE   off = 80%  of the walker's ticks
punkStats  called=10797  inactive=9614   -> the PUNK task itself is inactive 89% of the time
```

The walker is off because **nothing is asking it to run**: `PunkPlayerTask` is inactive for the
overwhelming majority of a chase, so `FollowEntityTask` is never started, so no walk happens.
Every pass so far has been tuning the machinery of a chase that, for 9 ticks in 10, is not
running at all.

Next question, and it is one level up again: what makes `PunkPlayerTask` inactive during
`chase_terrain`? `punkStats` also reports `noTarget=239`, which is not enough to explain 9614.
Measure the branch it takes on those ticks before touching anything — that has been the lesson
of every pass here.

The interval change was reverted (measured neutral).

### Narrowed: what turns the chase OFF (2026-07-31)

`punkStats` reads `called=10797 inactive=9614`, i.e. 1183 active ticks — about **59 seconds of a
180-second course**. So the chase does not fail to start; it **stops itself roughly a third of
the way in**, and everything measured after that point (walker off 80%, tickBFS diagnostics
silent) is a consequence, not a cause.

`active` is cleared in exactly one place — `PunkPlayerTask.stop()` — and it has four callers:

| caller | plausible mid-chase? |
|---|---|
| `StopCommand` | no, nothing issues it |
| `TungstenMod.resetAllState()` | no — registered on the client DISCONNECT event (TungstenMod.java:112) |
| `RunAwayTask` ("can't hunt and flee at once", RunAwayTask.java:42) | **yes** — if flee ever arms, the hunt dies permanently |
| `TungstenPunkTask.onStop` (altoclef wrapper, :39) | **yes, if the wrapper is involved** — but the bench calls `punk` straight over py4j, so it may not be |

Next pass: log which of the two fires, with the tick it fires on. One line each, and it ends a
chain that has now cost six passes aimed at machinery downstream of the real event. Note the
shape of the mistake for the record: every measurement was correct and every conclusion drawn
from it was one level too low — walker, then tickBFS, then the planning interval, then the
walker's mode, then punk's activity. The instrument to reach for first is the one that says
WHO STOPPED, not the one that says what is not moving.

### Who stops the chase: it comes through the py4j bridge, and that is not yet damning (2026-07-31)

Made `PunkPlayerTask.stop()` name its caller (gated on verbose). On a failing `chase_terrain`:

```
PUNKSTOP by class_1255.method_18859:169 class_4093.method_18859:23
            class_1255.method_16075:143 class_1255.method_5383:124
```

Obfuscated but legible: `class_1255` / `class_4093` are the client's task-queue machinery, i.e.
the stop runs from a task submitted with `mc.execute(...)` — the path every py4j call takes. So
the chase is stopped from OUTSIDE the mod, over the bridge.

And the harness does call it: `deploy/runner/uctest/actors.py:72`, `stop_all()` —
`ExecuteCommand @stop`, `punkStop`, `runAwayStop`, `stopPathing`.

**Do not conclude the bench is killing the run.** `stop_all` is documented as scenario
setup/teardown — "kill every driver a previous scenario could have left running" — and a
teardown call would appear in the same log tail as the run itself. The captured line carries no
timestamp relative to the chase window, so it is equally consistent with a clean end-of-run.

Next step is small and decisive: timestamp the PUNKSTOP against the run's start and the
scenario's 180 s window. If it lands mid-run, the harness is ending the chase and every
measurement taken after it is meaningless. If it lands at teardown, the 1183-active-tick figure
needs a different explanation and the search moves back inside the mod.

The caller diagnostic is kept: it is gated on verbose, costs a stack walk only when a chase
actually stops, and it is the instrument that should have been reached for first.

### RETRACTION: the "80% idle" and "89% inactive" figures were lifetime counters (2026-07-31)

Timestamped the stop against the run window, and it settles the last three sections:

```
04:41:48  "Punking player: tester2"     <- chase starts
04:44:51  PUNKSTOP                      <- +183 s, on a 180 s course
```

The stop is the scenario's own teardown. **The harness does not kill the chase, and the punk
task runs the whole course.** So `punkStats inactive=9614` was never measuring the chase window
— those counters are plain statics that are never reset, accumulating over the CONTAINER's
lifetime, which today spans dozens of runs. The same is true of the `WALKMODE off/bfs/direct`
counters I added.

Therefore both conclusions built on them are withdrawn:

- "the walker is off for 80% of a pursuit" — unproven; that ratio covers hours of idle container
  time between runs;
- "the punk task is inactive for 89% of a chase" — same, and it is contradicted by the
  timestamps above.

This is the third instrument I have misread today, after treating a switched-off log as a dead
code path and a `reached=` label as "arrived". The pattern is specific and worth naming: **a
counter is only a measurement if you know its zero.** Any counter used to judge a run must be
reset at the run's start, or be a delta between two reads taken inside it.

What survives from those passes: the mode counters themselves (useful once zeroed per run), the
caller trace on `PunkPlayerTask.stop()` (which produced this correction), and the confirmed fact
that steering is gated on line of sight. What does not survive: every "X% of the chase" claim.

### THE CHASE DIES AND RESTARTS TWICE PER RUN (2026-07-31) — and this corrects the retraction above

With the counters finally zeroed at the start of a chase, the per-run numbers are honest for the
first time, and they did not fit the previous section. Chasing that discrepancy gave the answer:

```
05:20:24  Punking player
05:21:46  PUNKSTOP        <- 82 s later
05:22:13  Punking player  <- restarted after 27 s of nothing
05:23:28  PUNKSTOP        <- 75 s later
```

**The pursuit dies roughly every 75-85 seconds and is restarted, losing ~27 seconds of dead
time each cycle, on a 180-second course.**

This corrects the retraction immediately above, which said the stop was merely the scenario's
teardown. That was drawn from ONE start/stop pair read off the tail of the log, whose spacing
(183 s) happened to match the course length. There are TWO pairs per run; I had looked at the
last one. A single sample of a repeating event is not evidence about the event.

The honest per-run counters that exposed it:

```
chaseStats  called=10461 inactive=8960 active=1501 | reached=1501 steer=2 losBlocked=1453
punkStats   called=10471 inactive=8969 noTarget=966 combat=44
```

`active=1501` ticks is ~75 s — one cycle, not the course. And `losBlocked=1453` of 1501 active
ticks says that while it IS alive, line of sight is blocked essentially the whole time, so
steering never runs (steer=2).

Next: find what kills it at the 80-second mark. The caller trace is already in
`PunkPlayerTask.stop()` — read the one that fires mid-run, not the last one in the log.

#### What is established about the restart, and what is still open

Established, all measured:

- The chase runs, dies, and is restarted WITHIN one scenario attempt: two `Punking player` /
  `PUNKSTOP` pairs at 05:20:24/05:21:46 and 05:22:13/05:23:28, while `run_suite` reports exactly
  ONE `--- chase_terrain` attempt for that run.
- Both stops carry an IDENTICAL caller trace: `class_1255` / `class_4093` frames, i.e. a task
  submitted through `mc.execute(...)` — the py4j path. So both arrive from outside the mod.
- The harness's only `punkStop` call is `stop_all()`, invoked from `Scenario.drive_stop`
  (scenario.py:298) — teardown, once per scenario.
- Per-run counters at mid-chase: `active=1501` (~75 s, i.e. one cycle, not the 180 s course),
  `losBlocked=1453` of those 1501, `steer=2`, `noTarget=966`.

Still open, and it is now a narrow question: **what issues the mid-run stop over py4j when the
harness only issues one at teardown?** Candidates to check in order — whether `punk` is re-called
during the run (its `start()` calls `stop()` first, though that would put the two log lines in
the same tick, and they are 27 s apart); whether an altoclef task wrapper (`TungstenPunkTask`,
whose `onStop` calls `PunkPlayerTask.stop()`) is being cycled by altoclef's own task runner; and
whether `noTarget=966` leads somewhere that stops rather than waits.

The 27-second gap between a stop and the next start is the expensive part: on a 180-second
course that is dead time nobody is accounting for.

#### Located: `stop_all()` runs at PREPARE, not only at teardown

`stop_all()` — which issues `@stop`, `punkStop`, `runAwayStop`, `stopPathing` — has three call
sites, and the first is the one that matters:

| site | when |
|---|---|
| `actors.py:99`, inside the bot's prepare/reset ("put the bot in a known state at spawn") | **start of a scenario, and any re-prepare** |
| `scenario.py:298`, `Scenario.drive_stop` | teardown |
| `run_suite.py:162`, the suite's `finally` | teardown |

So a mid-run `PUNKSTOP` is a **second prepare**, not a teardown — which fits the trace exactly
(a direct py4j call, with no `PunkPlayerTask.start` or `TungstenPunkTask.onStop` frame above it,
so it is neither a re-`punk` nor the altoclef wrapper).

The likely trigger on this course specifically: `chase_terrain` sets
`gamerule immediate_respawn true` and the runner flees over real terrain, so a death and respawn
mid-chase is expected — and a respawn is exactly what a prepare exists to handle. That would
stop the chaser's punk as collateral damage from re-preparing after the RUNNER's respawn.

Next step, one line of Python: log every `stop_all()` call with a timestamp and which actor it
is for. If the mid-run one is for the victim, the bot's chase is being killed by the other
actor's housekeeping — a bench defect, and the six passes spent inside the mod were looking in
the wrong repository entirely.

#### SETTLED, and it overturns the two sections above: there is NO mid-run restart

Logged every `stop_all()` from the Python side, with the actor, and timestamped the punk events
in the same run:

```
stop_all(tester1), stop_all(tester2)     <- prepare, BEFORE the chase
Punking player   05:49:43
PUNKSTOP         05:52:46                <- 183 s on a 180 s course
stop_all x4                              <- teardown, AFTER
```

**No `stop_all` during the run, and exactly ONE punk start/stop pair spanning the whole course.**
The chase runs its full 180 seconds; neither the bench nor anything else kills it mid-run.

So the section claiming "the chase dies and restarts twice per run" is WRONG and is withdrawn.
Those two pairs came from two separate RUNS that both landed in one `docker logs` window,
because they were launched back to back. That makes three flips on this single question, all
from the same root cause: **reading a log window that spans more runs than the one being
judged.** Every future log grep here must be bounded to the run — capture the line count before
the run and tail from it, which is what the runs that produced correct answers did.

What actually stands, from the honest per-run counters:

```
active=1501 ticks (~75 s of the 180 s course)   losBlocked=1453   steer=2   noTarget=966
```

`noTarget=966` is the number to chase next: the punk task is alive the whole course but has no
target for a large part of it, and steering is gated shut by line of sight for essentially all
of the rest. Neither of those is a walking problem, which is where six passes went.

## ROOT CAUSE of chase_terrain: the runner leaves the client's entity range (2026-07-31)

The target is resolved from the CLIENT's entity list — `PunkPlayerTask.tryRediscover` uses
`mc.world.getEntityById` and `mc.world.getPlayers()`. So the bot can only chase what the server
is still sending it. And the server is configured:

```
view-distance=8                      -> 128 blocks of entity tracking
simulation-distance=10               -> 160 blocks
entity-broadcast-range-percentage=100
```

while the bench sends the runner **`RUN_DIST = 140` blocks** away (scenarios_pvp.py). **The
runner is driven past the tracking range**, at which point the entity simply stops existing for
the chaser. That is `noTarget=966` — about 27% of the course with no target at all, measured on
honest per-run counters.

This is not a pathing bug, and it is not fixable by anything the last several passes touched.
Two honest ways forward, and they are different products:

1. **Pursue the last known position** when the entity drops out of tracking, the way a human
   does — a real capability the bot lacks, and the one worth building. Note baritone would be
   equally blind here: it also reads the client entity list, so this is not a "catch up with
   baritone" item but a new capability.
2. **Or keep the bench inside the tracking range** (`RUN_DIST` under 128, or raise
   `view-distance`), which changes what the course measures rather than what the bot can do.

Recorded before choosing, because the choice is the user's: option 1 is more bot, option 2 is a
more honest bench. What is settled is that the previous framings — slow pathing, no climb
hand-off, walker idle, mid-run restarts — were all downstream of a target the client cannot see.

### Pursuing the last known position: landed, and the bench cannot see whether it helped

The root cause says the bot must keep going towards where it last saw the runner, because the
runner leaves the client's entity range by design. `FollowEntityTask` ALREADY implements that —
`targetPos = lastKnownPos` at FollowEntityTask.java:173 — and `PunkPlayerTask` was preventing it
from ever running: on a lost target it released the drive keys and returned. Now, while the
follow task is still active, it is left to do its job. Reuse, not a second implementation.

`chase_terrain` still FAILS, and the honest statement is that **the bench cannot tell whether
this helped**: its gate is binary — contact within 120 s — with no partial credit, so any change
that closes distance without making contact is invisible to it. There is no "final distance to
runner" criterion the way the nav courses have `final_dist`.

That is a bench gap worth fixing before the next attempt at this course, and it is cheap: record
the minimum distance to the runner over the run and report it. Without it, every future pass
here is judged pass/fail on an outcome that depends on a target the client cannot see for a
quarter of the course — which is exactly how six passes were spent without a number moving.

### chase_terrain finally has a scale: gap min=30.1, last=85.5

Added a reported (never gating) criterion: the distance between bot and runner across the run's
samples. First measurement:

```
gap to runner: min=30.1  last=85.5  samples=31
```

That changes the picture the complaint started from. The bot **closes to 30 blocks** — it is
genuinely gaining — and then the gap grows back to 85 by the end. "100+ blocks behind" is no
longer what happens; what happens is close, lose the target past the 128-block tracking range,
fall back, re-acquire, repeat.

The value of the number is that this course can now be judged by movement instead of a binary.
Contact needs ~1.5 blocks and the best approach is 30, so there is a long way to go — but a
change that takes min from 30 to 15 is now visible, and until this criterion existed it was not.

Reported, not gated, deliberately: turning it into a gate would invent a threshold nobody has
measured. Let it accumulate across passes first.

### Forcing sprint at the entity level: measured WORSE, not kept

`BridgeTask` forces sprint with `player.setSprinting` because "the key alone doesn't always
re-trigger it" (BridgeTask.java:163), and `BlockPathWalker` only ever pressed the key — so a
long chase might have been WALKING (4.317 b/s) while the runner sprinted (5.612), which is the
shape of a gap that grows. Plausible, and wrong:

| build | gap min | gap last |
|---|---|---|
| key only (current) | 30.1 | 85.5 |
| + `setSprinting` | 30.7 | **111.6** |

Closing distance unchanged, falling-behind worse. Reverted.

Worth noting what made this judgeable: the `gap to runner` criterion added an hour earlier.
Without it both builds read "chase_terrain: FAIL" and the change would have been kept on
plausibility.
