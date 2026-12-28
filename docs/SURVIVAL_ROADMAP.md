# Survival roadmap

**Resumed on 22 December 2026** on branch `survival-fortress`. **The game was beaten on 27 December 2026** (`dec27-beaten`, credits seen), as a chain of resumed saves. Goal of the stage: the same in one unaided run from an empty inventory. [Measurements](ai/progress.md) · [General backlog](../TODOS.md) · [Bench rules](CHECKLIST.md) · [Navigation](NAVIGATION.md)

## Paused on 28 December 2026: where it stands and what comes next

Stopped by the owner for a long break. Code: branch `survival-fortress`, not merged to `main`, no release. Newest build: post89.

**Reached.** Credits seen once, on seed 12345, as a chain of resumed saves (`dec27-beaten-chain`, post72). Not yet done: one unbroken
run from an empty inventory, and any other seed. The second chain on the same seed stands before the stronghold:
12 eyes, shears, a bed, 33 wool (29 of them black), 20 HP.

| Save | State | Use |
| --- | --- | --- |
| `repro-morning` | Overworld (870, 65, 560), 20 HP, 12 eyes, 1 bed, 33 wool | **resume here** |
| `repro-wool29` | dusk before it, 14 HP, 13 eyes | the night with a creeper and a skeleton |
| `repro-eyeshome` | just out of the portal, 14 eyes, hunger 5 | the food hunt |
| `repro-eyes14` | at the spawner, 14 eyes | the way home from the fortress |
| `repro-rods4b` | two minutes before the fortress, 4 rods | the blaze fight |
| `repro-hop`, `repro-hazardstep` | standstills on the way | regressions of post85 and post87 |
| `rung-*`, `dec27-beaten-chain` | ladder of the first chain, the finish | |

**Next, in order.**

1. From `repro-morning`: about 11 beds, food, the stronghold, the End, the dragon. The stronghold lies east of the portal.
2. A new seed from zero: `survlane/seed.sh post89 20261228 MIN TAG`. Fix what stops it, from saves, until the credits.
3. Then quality: one unbroken run at normal speed. Rerun the water and navigation courses, craft and mob suites on the newest build;
   they were last run on post72, and post85 to post89 changed navigation (column goals, the corner before a step up).
4. Known and open: the bot leaves the pier by falling (ten blocks, 4 HP left); no new shield once the old one breaks; the defence chases
   a skeleton for a hundred blocks; a glance angers an enderman on the way; `attempt 306 / 3` is not honoured; food is scarce around
   this portal. The fix for `repro-hop` was never replayed on that save.
5. Merge to `main` and `1.21.11` when green, then the video report of the dragon.

**Waking the bench.** Scripts are in `deploy/runner/survlane/` (paths point at `artifacts/survexp-20261222`; the copies there are the ones run).
Lane b sleeps as `uctest-gamer-client-2` and `uctest-gamer-server-2`, the builder's caches in volumes `uc-surv-gh`, `-src`, `-jdk`.
The builder's source copy was deleted. Before the first build, from the worktree:

    mkdir -p $A/source && git archive HEAD | tar -x -C $A/source     # A=deploy/runner/artifacts/survexp-20261222, main checkout
    FAST=1 bash $A/next.sh post90 repro-morning 150                  # builds, waits for the load gate, runs

`next.sh` rebuilds; `bash $A/fast.sh post89 b 150 repro-morning r1` runs the kept JAR. The seed lane (`uctest-gamer-client`, `mods-a`) was
removed; `seed.sh` needs it again, or change its client to lane b.

**Archive.** `M:/Backups/unionclef-20261228`: every named save, recordings, logs, scripts and all kept JARs, with checksums.

## Where the run stopped on 17 December

The bot reached a Nether fortress. Two separate attempts each recorded one blaze kill. Neither collected a rod and both ended in death. The live branch still needs rods. An earlier assisted save is in its ancestry, so this run can establish progress and reproduce bugs. A clean completion needs a separate trace from an unaided start.

| Local checkpoint | State and purpose |
| --- | --- |
| `dec15-step-brickC` | Resume here. Nether (147.36, 64, −497.51), 20 HP, 12 food, 14 pearls, 0 rods, 0 picks, 0 sticks, 27 berries, one warped plank, worn axe, sword, shield and gold helmet. The client logged out before shutdown. |
| `dec15-brick-last-picks` | Replay tool exhaustion from `cp1217-1722-t315`. Two stone picks have 1 and 10 uses left. Three sticks. |
| `dec15-brick-kit` | Compare tunnelling with two usable picks and the sword from the earlier save. |
| `dec15-brick-approach` | Matched start for crafting and tool supply. Preserve this control. |
| `dec15-brick-blaze` | Earlier combat control. Check kill, pickup, inventory and survival independently. |

## How to resume

1. Read the [checklist](CHECKLIST.md) and check the shared equipment board, CPU, RAM, Docker and disk. Reserve the bench. Run one client. Keep other projects and the shared `nav-retarget` checkout intact.
2. On the bench host, inspect `C:\Repos\pet\unionclef-survival-main` for uncommitted experiments before syncing. The original checkout holds `deploy/runner/checkpoints` and `deploy/runner/artifacts/survival-20261215`. The latter contains the logs, recordings, local state and comparison scripts. Preserve both directories. The local backup `paused-work.patch` covers 41 experimental files against `adc730f2`. Use `git apply --check` in a clean worktree before any recovery. Never apply it over an already modified tree.
3. Use the runner from the code being tested. It resolves checkpoints beside `checkpoint.py`. If using the separate worktree, copy the required named save there first and verify it against the original. Check the deployed JAR and save name before starting. Use a fresh output name each time.

```powershell
python deploy/runner/checkpoint.py list
python deploy/runner/gamer_smoke.py 12 --from dec15-step-brickC --raw-resume --stop-on-death --checkpoint-every 1.5 --checkpoint-objectives --save-end brick-resume-01
```

Record the starting save, code revision, JAR hash and any assistance. Compare the next linked save against that start, including deaths, pickups, inventory and position. A raw resume preserves earlier assistance in the lineage.

## Next work in order

1. **Restore tool supply at the fortress.** In one matched 180-second comparison, `brickB` (steel) retracted an occupied crafting grid 108 times and `brickC` (forge) did so zero times. The latter made a sword and two picks, then wore through both later. This single comparison is experimental. Repeat it, then test the last-picks and no-picks saves. Require sustained forward progress, a usable weapon and replenishment before the next long cut. Check [#25](https://github.com/3ndetz/unionclef/issues/25) and [#38](https://github.com/3ndetz/unionclef/issues/38) against the original failures. Run `craft_fortress_tools` on the experimental tree, then the window, birch, split-stack, full inventory and packed pick cases.
2. **Survive combat and collect rods.** Replay the blaze approach and the melee ledge with a valid attack angle. Repeat the last-tool, weapon-swap, ledge, trio, wither interception and sheltered Enderman cases. Track damage and deaths against the saves. Require seven rods carried out of the fortress with the pearls retained. A kill alone earns no pickup credit.
3. **Return and finish survival.** Repeat the lava, ridge, shelter and bridge regressions. Run `end_walk` followed by `nav_bridge_goal` in the same session to check the handoff. Return through the remembered portal, craft eyes, find and activate the stronghold portal, defeat the dragon and leave through the exit. Preserve the advancement, kill statistics and return trace. Repeat from a clean survival start without manual supplies or interventions for acceptance.
4. **Obtain and fly the elytra in survival.** Reach an outer island via a gateway, find a ship, recover the wings from the frame, equip them and return alive. Verify takeoff, rocket use, controlled turns, landing and final ground arrival. Repeat `end_ship_wings`, `elytra_goto`, `elytra_500` and `elytra_rings`. Keep staged course results separate from the survival inventory and flight record.
5. **Close acceptance.** Replay each changed behaviour and adjacent cases from matching saves. Record failures as well as successes, reconcile issues #34, #12, #5 and #2 with current evidence and update the backlog. Release only the tested changes. Preserve the uninterrupted run and the checkpoint chain for the final report.

## Evidence for the next review

Published field reports cover [the staged ship](../reports/hf/field10/README.md), [gateway and landing](../reports/hf/field11/README.md), [the sheltered return](../reports/hf/field29/README.md), [gravel support](../reports/hf/field38/README.md), [inventory clicks](../reports/hf/field39/README.md) and [the first fortress advancement](../reports/hf/field40/README.md).

Local files under `deploy/runner/artifacts/survival-20261215` include `brickB-play.mp4` (44–67 s and 114–118 s, tool use followed by repeated task changes) and `brickC-play.mp4` (57–75 s, axe, table and mining with a new pick). Use the logs for the grid counts. These clips cover one comparison, with no claim of repeatability or successful rod collection.
