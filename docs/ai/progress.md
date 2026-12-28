# Progress

## 2026-12-27 - A run from an empty inventory (in progress)

### Investigate

World seed 12345, lane b. One world, but not one uninterrupted run: every blocker was fixed and the run resumed from the save
before it, one death included. It does not count as the clean completion.

| Replay | Build | Result |
| --- | --- | --- |
| `fresh-post49-1` | post49 | Client crash at 10 min: a new player has not unlocked the bucket recipe, null dereferenced. |
| `fresh-post50-1` | post50 | Stone tools 49 s, iron 339 s, bucket 1075 s. Then six minutes at the portal frame: digging counted as a stall. |
| `post51-b1` | post51 | Portal finished, Nether at 1825 s, 13 of 14 pearls. Slain by an enderman at 4955 s after leaving cover. |
| `post52-b1` | post52 | 16 pearls, 30 min looking for the fortress, 4 of 7 rods, home for food, jammed crafting a table in a tunnel. |
| `post55-b1` | post55 | Back at the fortress in 11 min, 7 rods, 14 eyes at 1000 s. Died at 1114 s: the bridge over the lava sea burned under it. |
| `post56`-`post60` | | Same bridge, saves `repro-lavabridge` and `repro-bridgeend`. One more death (post59), otherwise stuck without blocks. |

- The fortress search went to the nearest unseen chunk and turned away 180 blocks short of the fortress.
- A full pack: the junk picker walked every cell on screen, crafting grid included, and threw the planks out of the recipe to
  make room for the table. Ten minutes in place (`cp1227-0359b-t5521`). The first guess, junk underfoot taking the freed cell,
  was not enough: post53 still jammed there. `craft_tunnel_pack` fails 2/2 on post52 and passes 2/2 on post54 in 2.6 s.
- post54 came out of a portal with a one-block drop on both sides and shimmied on the sill for five minutes: the shimmy
  sneaks, and a sneaking body does not step off an edge. Save `repro-portalstep`; post55 walks out of it at once.
- The lava bridge failed five ways in a row: planks and pale moss burn; the restock went for stone on the far shore; it dug 190
  blocks because the stock count skips protected stacks; magma laid in the bridge blocks the way back; it wanted cobblestone
  for a pick in the Nether and dug the block it stood on.
- Under all of that the bridge ran 130 blocks along a coast 15 to 23 blocks to the west. A longer search (post58 to post60) did
  not see the coast. `nav_lava_coast` is that geometry with too few blocks for the straight way.
- post61 looked the coast up and still missed it in the game: lava has no shape, so its targets were cells on the bed of the
  sea. The course passed because its coast was too near; with 20 blocks of lava it fails on post61 and post62. post62 aimed at
  the right cell, but the search priced the rest of the way as walking and ran out of time. post63 passes 2/2, 47 ms a plan.
- post63 crossed the lava sea in the game: ashore at (81, 34, 476), 20 HP, 14 eyes, at (8, 34, 388) after 410 s. The next stop
  was a soul sand corner at (-20, 34, 330) (`repro-soulcorner`): the queue took the sand for the feet cell and called its own
  first plank lethal. `nav_soul_corner` fails 2/2 on post63 and passes 2/2 on post64.
- post64 got home, ate, made 11 beds and a diamond pickaxe, and died at 4013 s at a ruined portal: reaching for obsidian it dug
  the block that held the lava back. From `repro-lavadam` post64 dies again at 46 s; post65 takes the obsidian 2/2 at 20 HP and
  places the stronghold near (-560, -1647).
- At dusk it stood on the surface for 90 s between a shelter and a bed 109 blocks below. A known bed now counts within 48 blocks
  and 16 of height; not seen in the game yet.
- `post65-b1` had 13 eyes and turned back to the nether at 11: thrown eyes were picked up only below twelve, and the resume had
  cost two more throws. There it took a pillar on its own bridge for a shore, dug the bridge away and burned at 1089 s. post66
  tells a shore by the rock around it (5 to 14 blocks on a bridge, 25 and up on a shore) and crosses from `repro-bridgeend`.
- post66 went for the stronghold and lost two stretches of eight and ten minutes afloat in a pond at (-101, 61, -921): the clear
  of a block in the way resets the stuck check every tick, so it never ended while the waves kept the aim off. It also spent the
  night's 90 s of sleep circling the same pond with eleven beds. post67 left the pond in ten minutes and slept (`repro-waterdig`).
- 110 blocks from the portal the bot stood ten minutes in a flooded tunnel (`repro-swimstuck`). Four causes, one under the other:
  a stream held the box against a corner (post68); the search did not know that digging under water is five times slower, nor
  that a breath ends (post69 to post71); and it was not allowed to break a block beside the stream round its own feet, so the
  straight way on did not exist (post72). A printed plan showed the last one; three builds before it were guesses.
- **post72 finished the chain**: portal lit with nine eyes, dragon killed by ten beds in one landing (200 to 0 in 15 s), out through
  the fountain at 20 HP, `seenCredits` 1 (`dec27-beaten-chain`). From an empty inventory, but across resumed saves and fixed
  builds; the save counts one death. A run in one go is still to be shown.
- `fresh-post72-1`, the first run meant to go in one piece: iron tools and a bucket, no deaths, then a loop between two ends of its
  own tunnel from 1332 s until it was stopped at 2200 s (`repro-pigwall`). Every new chain was dropped as a teleport, because the
  feet of the last one were never forgotten (post73; the false alarm is in most logs since post6). The loop went on: water was
  weighed by the nearest water block, no good for a bucket, and fetched from another one the other way (post74, out in 20 s).
- post74 from `repro-pigwall`: portal, the Nether by 2100 s, three endermen killed, 2 of 14 pearls, 20 HP all the way, then slain by
  an Enderman at 2415 s. Two causes. The iron gear was all or nothing (21 ingots): with 18 at hand and no more ore in sight the
  raw iron went to the Nether in the pack, and the hunt was done with a stone sword and no armour. And the roof was left after
  20 s without a target while two endermen provoked from it were still angry on another floor; they met the bot in the open.
  post75: gear is made from the iron held once nothing is left to gather, and an angry enderman close by sends the bot back under
  the last roof if it is within 16 blocks.
- post75 from `repro-pigwall`: chestplate and leggings made from the 15 ingots in the pack and worn. In the Nether at 3135 s, burned
  at 3186 s. The chunk had just loaded and its springs were let go: 72 open lava cells above y=32 in the save before, 818 after.
  The route was dry when planned and led into a pit the flow was heading for (`repro-lavafall`).
- post76: `LavaFront` runs the flow of lava seen to appear 15 s ahead and `RouteHazards` refuses those cells. From `repro-lavafall`
  236 cells were seen coming, the bot went round them at 20 HP and had two pearls after 127 s. One run so far.
  It went on to 10 of 14 pearls at 20 HP (the retreat under the last roof fired three times), then stood ten minutes over one roof
  block: the shelter's stand and the placement's own stand took turns (`repro-rooftug`).
- post77: a roof placement once begun is kept, and a block not in after 25 s gives the site up. From `repro-rooftug` all 14 pearls
  at 891 s, 20 HP, back in the Overworld; the give-up itself never fired. Then it dug into a flooded cave at y=31 and dived out of
  the only air pocket again and again for ten minutes (`repro-floodpocket`): condition searches had no breath limit.
- post78: every search but the one for air keeps the breath limit, and a bed site must be one the water leads to.
  From `repro-floodpocket` it drowned after 50 s inside the pocket: box half under the block beside the shaft, eyes a tenth below
  the surface, the navigator answering "arrived" once a second.
- post79: `GetToAirTask` centres the body in its own column and floats up when there is air above it. Same save: 20 HP, breathing,
  still no way out, because from deep water the planner offered no dig.
- post80: afloat with the head out the planner may cut the bank to a step, and digging without footing costs five times as much.
  Same save: out of the shaft within 45 s, bed placed in the dry tunnel, digging up at 20 HP. One run; water courses not rerun yet.
  Then an hour for the way back to the portal: from the surface it dug down at once and tunnelled at the portal's level, wore out
  its pickaxes, and ended swimming a flooded chamber between two air pockets (`repro-twopockets`).
- post81: a dig begun under water counts against the breath even when it comes out dry. Same save: no more swimming to and fro, it
  dug up from y=35 to 58 instead.
- post82: a portal more than 12 below and more than 24 away is approached over the ground. From `repro-overland` the way back took five
  minutes instead of over thirty. Fortress seen at 1534 s, 20 HP; the last pick broke 19 blocks short of its pier, under the lava
  sea, with eight stacks of cobblestone, no table and no wood in reach (`repro-nopick`, ten minutes standing).
- post83: 8 logs before the trip (three minutes at most), and with neither a pick nor wood for one for two minutes in the Nether the
  bot goes back for it. From `repro-nopick` it left at 225 s and was 140 blocks nearer the portal 90 s later. Running.
- `nav_ghast_bridge` loses 3.1 HP to a fireball in one run of three, on post61 and post63 alike. Open.
- `mob_endermen_alcove` fails on post49 and post52 alike ("two blocks deep with the roof intact"). The course needs a look.
- Lava touched twice in three hours, for 4 and 1 HP. Left for later.

- Double tick rate: travel and gathering work at 40 tps, the spawner fight does not (0 kills in six minutes and all food eaten; at
  20 tps a rod every 2.5 minutes). The governor drops to 20 near the fight. One save each, so a working rule rather than a measurement.
- post83 at 20 tps: four rods, then no food; it chased a jockey's chicken 227 times in the Nether and fell off its own 14-block pillar.
- post84: chickens are not hunted in the Nether. From `repro-rods4` it went back, ate, cooked, made iron, cut wood and slept.
- On a slope at (608,73,163) (`repro-hop`) post84 hopped to and fro for about ten minutes. A column goal takes its height from the
  body, so climbing five blocks read as "the goal moved" and cancelled the route. post85 keeps it. Built, not replayed there yet.
- post84 then reached the spawner in three minutes and was killed by a blaze there, 20 health in about 25 seconds, no walls.
  The chain now names why it refuses cover (`No cover at N health`).
- post85 from `repro-rods4b` (two minutes before the fortress, 4 rods, 5 porkchops): run 1 was killed by an enderman angered by a
  glance on the way, run 2 took three rods in about six minutes and crafted **14 eyes** at 447 s (`repro-eyes14`).
  On the way down the pier it fell some ten blocks and was at 4 health.
- post85 came home with the eyes at hunger 7, searched 400 blocks of badlands for food, dug to y=-39 after a pig and died at 3531 s.
- post86: one eye before the food hunt and food in its direction, 80 units instead of 140, no animals more than 14 blocks up or down.
- post86 stood four minutes before a diagonal step up: the walker skipped the cell before it and was refused the cut over a drop.
  post87 finishes that edge first; from `repro-hazardstep` it was home 265 s later (`repro-eyeshome`).
- post87 left a plateau at y=107 and bridged some 200 blocks through the air: a column goal borrowed the height of the body. post88
  searches the column as a region with a horizontal estimate (GoalXZ). It stayed on the ground, ate, and had shears, 29 wool and a bed
  at 1418 s (`repro-wool29`). Killed that night, bed in the pack, sites given up twice between a creeper and a skeleton.
- post89: forty game seconds to get into bed, then the night shelter. From `repro-wool29` it came
  through that night at 20 HP with meat in the pack. **Stopped there by the owner, 2026-12-28** (`repro-morning`).

### Implement

- Recipe tracker rebuilds when the 1.21.11 recipe book changes; an unknown recipe means "cannot craft".
- A dead client ends the run at once instead of being polled for 24 minutes.
- Mining a block is progress. A short wander does not climb out of the cave.
- The pick stays in hand on the way to a placement. Endermen are not chased, and a hidden angry one still counts for 12 s.
- `StructureGrid`: the nether is searched by the 27x27-chunk cells its structures are placed in. Simulated over 300 worlds:
  1111 blocks on average against 1498.
- `StorageHelper.getGarbageSlot` offers cells of the player's own pack only. With a full pack the crafted item swaps places
  with a junk stack.
- `LeavePortalTask` replaces the shimmy in a portal: walk to the nearest dry cell beside it.
- Bridges: no burnable blocks in the Nether, never magma. A leg that would end on its own block over lava is aimed at the
  nearest ground that is closer to the goal (`FastPlanner.Landfall`).
- `RestockForBridgeTask`: out of blocks over lava, walk back to ground, dig 64, go on. The bridge is left alone.
- Stone tools in the Nether are made of blackstone. The block underfoot is not dug when it is all that holds the body.
- [Load discipline](../CHECKLIST.md): one heavy job at a time, behind `loadgate.py`.

## 2026-12-24/27 - Stronghold, the End portal and the first beds on the dragon

### Investigate

| Replay | Build | Result |
| --- | --- | --- |
| `repro-stronghold`, survival | post44 | Diamond pickaxe, obsidian and back to the portal room in 26 minutes at a median of 2 fps. Saved as `repro-portalroom`: 11 beds, 13 eyes, obsidian, full armour, 20 HP, twelve blocks from the frame. |
| staged End | post43 | The anchor obsidian stands. Killed by the landing dragon at 238 s, no bed set off. |
| staged End | post45 | Alive for 12.5 minutes, no bed set off. |
| staged End | post46 | One landing took the dragon from 200 to 76 health. The beds ran out and the crystals healed it. |
| staged End | post47 | **Dragon killed** in 13 s of one landing with ten beds, two minutes after the start. Left through the exit, `seenCredits` 1. |
| `repro-portalroom`, survival | post47 | Portal opened and entered in 46 s. Four minutes on the anchor column, half a minute in and out of breath, slain by the dragon at 339 s. Saved the arrival as `repro-endentry`. |
| `repro-endentry`, survival | post48 | Ten beds, the dragon left with 52 health. Four of them went off while it was still immune from the one before. |
| `repro-endentry`, survival | post49 | **Dragon killed with eight beds in ten seconds, out through the fountain, credits.** 2 min 15 s from the arrival, no death, 20 HP. `seenCredits` 0 before, 1 after. Saved as `dec27-beaten`. |

**What this win is and is not.** It is the end of a chain of raw resumes. Every link from `dec23-rod1` on records no extra
commands, no day lock and no forced weather. Failed attempts were replayed from the save before them, nights were skipped with
`tick sprint` in some links, and saves older than the first rod have assistance in their ancestry (see the roadmap). One fight
won out of three. A single unaided run from an empty inventory is still open.

The staged End gives beds, food and the arrival platform. It is a drill for the fight, not survival evidence.

Why post45 never set a bed off:

- `GetToBlockTask` handed out after the arrival wanders off every ten seconds.
- The stuck rescue shook the body off its spot with the bed down and the dragon two blocks short of it.
- A pillar was built on the very cell the beds are clicked from. Digging it out took minutes.

Of 23 angry endermen 21 turned with no stare from the bot, some of them 77 blocks away. Their quarrel is most likely with the
dragon, which hits them in passing. Not measured on the server.

### Implement

- `KillEnderDragonWithBedsTask.standOn` / `holding`: stand still at the spot, no rescue there, no block placed there.
- The beds are timed by the damage the explosion would do to the head, not by distances tuned by eye. One log line per bed.
- Beds at least 0.8 s apart, none placed into the dragon. A head hit takes about three quarters of the open-air sum.
- `PlaceFromSpotTask`: walk to the foot of the column and pillar up in it. The planner, asked for the top, circled for minutes.
- Breath on the waiting spot: wait 14 blocks aside. The landing approach is seen 20 to 37 s ahead.
- A dropped bed is left alone while the dragon is down and another one is in the pack.
- `BeatMinecraftTask`: walk back to the known End portal after a supply trip. post44 wandered above it for five minutes.
- `loadgate.py`: see CHECKLIST 0b.

Courses on post49: `nav_door` 2/2 (0/2 on post42), `nav_iron_door`, `nav_flat`, `nav_shaft`, `nav_break`, `nav_staircase` passed once
each. `nav_steep` 3/4: in one run the physics search ran out of its 500 ms, the best partial route was walked and the body went off
the edge into the void. **Open.** The combat, craft and mob courses were not run on this build.

## 2026-12-22/23 - Fortress: the way in, the walls, the first blaze rod

Branch `survival-fortress`. All replays are raw resumes on the seed 12345 world.

### Investigate

| Save | Build | Result |
| --- | --- | --- |
| beside the pier, exposed | pier4, post1, post2 | most died in lava or burning before or soon after getting in; 2 of 3 got in with post2 |
| in the corridor (`death232-1223-1332-t199`) | post6 | died at 183, 47 and 204 s, each time after leaving the corridor downwards |
| same | post7 | run 1 died at 46 s; runs 2 and 3 lasted the whole 12 minutes, 7 blazes killed, **first blaze rod**, 14 pearls kept |
| with the rod (`dec23-rod1`) | post8 | 2 blazes, no rod; left for food at 250 s, died in lava at 728 s |
| same | post10 | run 1 dead in 12 s behind its own walls; run 2 left the fortress to look for a sheep |

What the deaths and lost minutes came from, one cause each:

- One block under a goal. The planner accepts plus or minus one in height, the arrival test does not. In the goal's column the plan was one cell long and the route was given up. Two minutes in the shaft.
- Raw meat. 14 raw pieces healed one fight. Cooked they are worth three times that.
- A cooking batch with a fixed total goes shopping when a piece of it gets eaten.
- The end of a physics leg drops the keys, not the speed. 0.8 blocks over a lava shore was enough.
- A wither skeleton is 2.4 high. Two-block walls without a roof keep it out and let it hit.
- Raw resume. The world ran for 20 to 60 s while the client warmed up. Several earlier void replays are explained by it.

### Implement

- `ClimbFortressPierTask`: up through the inside of a pier, three blocks at a time, wait under the lid until healed.
- `CombatShelterTask`: gap at foot height, roof, posts against wither skeletons, blows over the wall while the roof is open.
- `CollectBlazeRodsTask`: skeletons first, no blaze under the fortress floor, floor remembered for 90 s.
- `FastNavigator`: exact search when the start is next to the goal and arrival refuses it. `PathExecutor`: sneak on the last block while the leftover speed points into a lethal column.
- `SmeltInFurnaceTask.suppliedOnly`, `BeatMinecraftTask.cookRawMeatWhileQuiet`.
- Runner: `tick freeze` between a raw resume and the orders. A run whose bot arrives empty is void.

### Bench traps

- Tungsten's own `goto` snaps a goal inside rock to the nearest standable cell. A shaft course must use `@goto`.
- Mobs reach sideways only, about 0.83 past their box, but over anything their box overlaps in height.
- `run_suite.py` and `gamer_smoke.py` hold the client. One at a time, and stopping the shell does not stop the Python under it.
- Never stop a running build: the loom cache lock stays behind.

## 2026-12-23 - Fortress: post12 to post15, the food trip

### Investigate

- post12, three replays of 15 minutes from `dec23-rod1`. Run 1 burned in the furnace screen near the
  spawner. Run 2 fell 45 blocks into lava on the food trip. Run 3 was the first to live through all 15
  minutes: two blazes, no new rod, seven cooked mutton gone on healing in about four minutes.
- The run 2 fall: the task switched to a portal it had just seen while the bot leaned over the edge to
  place a block, and SNEAK was released with the route.
- The trip to the portal is about 600 blocks and mostly tunnel, at 0.65 blocks a second.

### Implement

- `LipHold`: a body leaning over a lethal drop keeps SNEAK and steps back, whoever took its route.
- `FastNavigator.tunnelRun`: a straight level tunnel is mined as far as the reach from one stand.
- Cooking only with nobody hostile within 20 blocks and no spawner within 28. Shield up between blows
  over the shelter wall.

| Check | post12 | post15 |
| --- | --- | --- |
| `nav_lip_cancel`, runs that touched lava | 1 of 3 (13 cuts) | 0 of 8 (12 cuts, 3 holds) |
| `nav_tunnel`, seconds to the goal | 28.2, 27.8, 24.0 | 23.4, 22.0, 24.5 |
| `nav_ghast_bridge` passed | 1 of 3 | 0 of 3 (fireball damage, no fall) |
| `nav_lava_turn` passed | 2 of 3 | 2 of 3 |
| `mob_fortress_crowd`, `mob_crossfire_shelter` survived | not run | 3 of 3, 3 of 3 |

`nav_lip_cancel` is a weak test: the poll seldom catches a lean, and six of the eight post15 runs failed
its own gate of three cuts. The two lava courses are flaky on both jars and still open.

## 2026-12-24 - Fortress: post16 to post19, the way back and the standstill

### Investigate

- post16, 60 minutes from `repro-foodtrip`: no deaths, about 90 food units packed, time ran out before
  the Nether. A starved client (4 fps), so no verdict on speed.
- post16, 30 minutes from `repro-fedfortress`: 27 of them in the Overworld (two nights, a bed, food),
  then a 44-block fall into lava from y=75.
- That fall is not explained. `RouteHazards.lethalColumn` stopped 32 blocks down and called the rest
  safe, and now goes to the bottom of the world. But `repro-ledgefall` fell in 0 of 3 runs on the old
  build and 0 of 3 on the new one, and `nav_lava_bend_high` passes on both.
- post18 near the fortress: 18 minutes of pacing. The remembered fortress and the nearest bricks took
  turns as the goal.
- post19 at the pier: the way in works, under the lid with 20 HP. It climbed out next to a wither
  skeleton with blazes above and was dead in 10 s.
- post19 near the fortress: 24 minutes on one cell, (119,78,503). First blamed on the deeper lava scan,
  because post16 walked away from the same save. Wrong comparison: post16 was running the fortress
  search there, post19 the way back, so the goals differed. The log says what happened. Every search
  spent its 250 ms without one candidate five blocks out, the result was a one-block stub, and the stub
  went to the physics engine as the goal.

### Implement

- `BeatMinecraftTask.returnToFortress`: the way back stays the goal until bricks are within 40 blocks.
- `ClimbFortressPierTask.fightUnderLid`: open the lid and hit the skeleton from below, climb out when
  none is near.
- `FastPlanner`: baritone's failure timeout. A search with nothing worth walking goes on to four times
  the budget (AStarPathFinder.java:71-88). Navigator searches only, they run off the client thread.
- That alone did not move the bot (post20, 0 blocks in 3 minutes). The cell is the end of its own tunnel in
  the overhang of a chasm wall: every way on needs a wall mined and a floor laid in one step. baritone
  prices that step (MovementTraverse.java:119-164) and the ported traverse could already do it, only
  `FastPlanner.placeAcross` never offered it. post21: 70 blocks in about 75 s from the same save.
- `ShieldFireballTask`: crouch, turn and raise the shield when a blaze's ball is about to land beside a
  deadly drop. The general shield branch waits for a route that may be cancelled, and a backplace may not.
- `ProjectileDodge` clears the ported movement's facing. Its keys were chosen for the camera and resolved
  for the movement, so a dodge along the bridge went sideways to its edge.

| Check | before | after |
| --- | --- | --- |
| `repro-navrefused` | post20: stays on the cell, 181 of 181 plans are stubs | post21: moves, 1 stub in 20 plans |
| `nav_blaze_bridge`, 3 runs | post20: in lava 7 times, one run never arrives | post21: never in lava, arrives in 26 to 31 s |
| ten neighbouring nav courses, 2 runs each | | post21: 20 of 20 |
| `nav_lip_cancel` | base: 0 of 8, in lava twice | post22: 8 of 8, no lava (the gate changed in between) |
| `repro-navrefused` | knocked off by a ball at z=572 (post21) | post22: bridges to above the spawner, burned there at 190 s |
| `repro-fortressdoor` | post20: knocked off the bridge at 218 s | post22: into the fortress at 248 s, dead in the corridor at about 400 s |

Both post22 deaths are in the fight, not on the way:

- Above the spawner the mob defence went after blazes from an open bridge. Now a blaze out of reach is
  left alone when a deadly drop is beside us.
- In the corridor the walls went up in time, the wither skeleton lost sight of the bot and stayed ten
  blocks off. After eight seconds the bot broke out towards it and lost half its health.

post23 to post26, on `mob_wither_post` (a wither skeleton twelve blocks off) and `mob_crossfire_shelter`:

- A window at head height, on the skeleton's side, brings it back to the wall. Open from the start (post23,
  post25) it was a way in: with no roof yet the skeleton jumped onto the foot cell and dropped in. Over an
  old foot gap it was a door. Now it opens only under a closed roof, with the gaps closed first, and shuts
  on the skeleton's first step.
- The roof takes about 20 ticks. The fight over the walls came before it since post10 and cost up to
  20 health. The roof goes first now, the fight is for when it will not close in two seconds.
- Striking only right after a blow landed on the shield (post24) made the fight ten times longer and lost
  it. Taken out again.
- A blaze out of reach is left alone when a deadly drop is beside us (not seen in a replay yet).

| Course | post22/23 | post26 |
| --- | --- | --- |
| `mob_wither_post`, damage | post23: 0 to 14 health, 2 of 4 within the gate in the traced round | at most 8.5, 4 of 4 |
| `mob_crossfire_shelter` | post23: 1 of 3, then 2 of 4 | 4 of 4 |

post26 in the fortress: `repro-fortressdoor` reached the spawner platform at 20 health in under six minutes
and held out four and a half behind walls, one blaze killed for 69 health, no rod. `repro-navrefused`
bridged over the spawner, took a blaze in reach at the end of the bridge and walked off it. In post27:

- `FightBlazesTask`: strike while the blazes are dark, shield from tick 42 of their light. On a ledge the
  feet do not move. `mob_blaze_duel` (new, three blazes): 4 of 4, all three killed, 0 to 19.5 damage.
- No foot gap for blazes. A wall cell with a fire in it can be filled (`BlockPlaceHelper.rotationForFace`).
- A blaze spawner within 48 blocks counts as having reached the fortress.
- The first replay from `repro-blazetop` died on the platform at 161 s without a rod, at 2 fps while the
  archive was being copied. The later ones at 1 to 4 fps are void as well: the client container was held
  to 1.5 CPUs (checklist, section 0a). With 5 CPUs the same saves run at 16 to 30 fps.

post28 to post30, at the spawner. `CollectBlazeRodsTask.nestAtSpawner` walls in beside the spawner and
opens the cell on top of it. Healed, it fights at that opening, and comes out when nobody shows for eight
seconds: a blaze that sees the bot keeps its distance and shoots.

| Check | post28/29 | post30 |
| --- | --- | --- |
| `mob_blaze_spawner` (new, 5 minutes, gate 4 rods and no death) | 0 of 2, 3 and 2 rods, dead both times | 3 of 4, 2, 6, 7 and 5 rods |
| `repro-blazetop`, 12 minutes | post28: alive with 0 new rods, dead at 185 s with 1 | dead at 152 s with 0, alive with 2 |

What the two post30 replays lost their health and time to:

- Fire. `WorldSurvivalChain` puts out a fire touching the body at priority 100, through
  `InteractWithBlockTask`, which does nothing while the body needs to eat. Nine seconds in the flames with
  neither shield nor walls, 13 health.
- A fence counted as a wall. Blazes see and strike through it, 12 health in six seconds and the death.
- "Healing is not coming" was judged against the best health so far. Burned and healed back, the walls came
  down after fifteen seconds at 12 health.
- One blaze chased off the platform. The way back up through the pier took two and a half minutes.

Old saves, recordings and film media went to `M:/Backups/unionclef-20261223` on 2026-12-24, with a manifest.

## 2026-12-24 - Fortress: post31, seven rods and fourteen eyes

### Investigate

Two replays of 12 minutes from `repro-blazetop` and seven spawner courses on the same JAR.

| Check | Result |
| --- | --- |
| Replay 1 | alive, 5 blazes, 1 rod. Out of food at about 370 s, then left for food |
| Replay 2 | 17 blazes, **7 rods, 14 eyes of ender crafted**, dead at 574 s beside the spawner |
| `mob_blaze_fence` | 3/3, rods 6, 5 and 7 |
| `mob_blaze_spawner` | 1/2, rods 1 and 5 |
| `mob_crossfire_shelter`, `mob_fortress_crowd` | 2/2 each |

The death in replay 2: once the eyes were made, old code in `BeatMinecraftTask` threw the sword, the picks and
spare iron armour away on every tick they were in the bag. The bot dug itself out with those picks. 51
throws, 26 s on one block, blazes shooting. It walled itself in at 3 HP with nothing to eat, could not heal,
ran out and was killed.

### Implement

- `BeatMinecraftTask`: the gear stays in the bag. Both copies of the throwing code are gone.
- Bench: a second survival lane (`UC_GAMER_*`, `UC_LANE`), and builds from docker volumes. See
  [CHECKLIST](../CHECKLIST.md), section 0a.

post32, first replay from `repro-eyes`: down through the pier, 520 blocks through the Nether, through the
portal at 87,38,90 and into the Overworld in about seven and a half minutes, 15 HP, **14 eyes in the bag**. The replay
from `repro-sevenrods` crafted its eyes, left with 4.5 HP and lost no more on the way (still walking when
this was written). The gear stayed in the bag in both.

Saves made for the next stage: `repro-sevenrods` (7 rods, 14 pearls) and `repro-eyes` (14 eyes), both at the
spawner with 16 HP and no food.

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


Earlier entries: [archive](archive/17-12-2026-survival-and-0.95.67.md).
