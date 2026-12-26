# Survival roadmap

**Resumed on 22 December 2026** on branch `survival-fortress`. Current save: `repro-portalroom` (stronghold portal room, 20 HP, 13 eyes, 11 beds, obsidian, full armour). Goal of the stage: open the portal, kill the dragon with the beds and leave through the exit. [Measurements](ai/progress.md) · [General backlog](../TODOS.md) · [Bench rules](CHECKLIST.md) · [Navigation](NAVIGATION.md)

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
