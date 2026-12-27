"""uctest craft suite — can the bot turn logs into a thing, on a cheap world?

WHY THIS EXISTS. Crafting was only ever measured through `@gamer`, and @gamer is an expensive
instrument for it: the survival world holds 17-19 fps on a healthy machine and 8-10 on a busy one,
and a window is ten minutes. So a one-line question -- "does the grid guard let a craft finish" --
cost ten minutes and, on a loaded machine, could not be answered at all.

Crafting needs no survival world. On the flat arena the client holds 35-43 fps even while another
project is hammering this box, so these courses answer in seconds under any load.

WHAT THEY GATE. Holding the item. Not "the task ran", not "the screen opened" -- the rung is the
item in the pack, the same bar the playthrough ladder uses.
"""
import json
import re
import time

from .arena import FLOOR_Y, STAND_Y
from .scenario import Criterion, Scenario
from .survival import inventory_counts
from . import movement_trace


def _read_score(ctx, objective):
    # harness.score defaults to zero on a malformed reply. An unreadable
    # counter must not certify that nothing was thrown away.
    answer = ctx.rcon.cmd(f"scoreboard players get {ctx.bot.name} {objective}",
                          allow_reject=True)
    words = (answer or "").partition(" has ")[2].split()
    return int(words[0]) if words and words[0].isdigit() else None


def _count(ctx, needle):
    """How many of anything whose id contains `needle` are in the pack."""
    ok, inv = ctx.bot.py.try_call("getInventoryFull")
    if not ok or not inv:
        return 0
    total = 0
    try:
        for slot in dict(inv).get("slots") or []:
            sd = dict(slot)
            if sd.get("empty"):
                continue
            if needle in str(sd.get("item") or sd.get("name") or ""):
                total += int(sd.get("count", 0) or 0)
    except (TypeError, ValueError):
        return 0
    return total


def _has(ctx, needle):
    """Is anything whose id contains `needle` in the pack?"""
    ok, inv = ctx.bot.py.try_call("getInventoryFull")
    if not ok or not inv:
        return False
    try:
        for slot in dict(inv).get("slots") or []:
            sd = dict(slot)
            if sd.get("empty"):
                continue
            if needle in str(sd.get("item") or sd.get("name") or ""):
                return True
    except (TypeError, ValueError):
        return False
    return False


class CraftTable(Scenario):
    """Logs in the pack, a crafting table out of them.

    The whole of the second rung in one question, and the exact path the playthrough was looping
    on: planks from logs in the 2x2 grid, then a table from planks. If the grid guard clears
    ingredients another task placed, this never finishes.
    """

    id = "craft_table"
    tier = "gate"
    needs_victim = False
    duration = 90
    bot_kit = ["give {name} oak_log 16"]

    def build(self, arena, ctx):
        arena.flat_field(half=6, grass=False)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"

    # A ONE-BLOCK FLOOR OVER THE VOID IS NOT A WORLD, IT IS A TRAP FOR THE MEASUREMENT.
    # mine_stone failed for a reason that turned out to be the arena's: the stand carves everything
    # under the floor to air, so breaking a floor block leaves a hole with the void beneath it. The
    # cobblestone drops INTO that hole and hangs there -- traced from the tracker itself:
    #   ETITEM cobblestone pos=-0.26,-60.43,-0.59 block=-1,-61,-1 onGround=false self=false d1..d3=false
    # Nothing solid within three blocks, so the tracker's "is it on the ground" test refuses it
    # forever, the pickup never starts and the pack stays empty. That is arguably correct behaviour
    # for an item hanging over a void; it is simply not what this course means to ask.
    # Courses that mine therefore lay several layers, the way any real ground has them.

    # FRAME RATE IS SAMPLED BY Scenario._sample_fps, FOR EVERY SUITE.
    #
    # It used to be sampled here, and the comment that lived at this spot said why it had to be:
    # only nav sampled fps, so every craft verdict carried avg_fps=None, and run_suite's starvation
    # guard CANNOT FIRE on a value it never receives. A guard that can never fire is the mirror
    # image of a check that can never fail, and this suite had one all day. It bit immediately --
    # craft_stone_pickaxe went red twice while another project's containers took ~500% of this box.
    #
    # That reasoning was right and the placement was wrong. Copying it here fixed craft and left
    # mob, end and pvp with the same hole; each was then found separately, days apart, by the same
    # symptom. pvp was still missing it three fixes later. The tick loop shared by every scenario
    # is the only place a sampler cannot be forgotten in.

    def drive_start(self, ctx):
        # Daylight and no monsters: this course is about the inventory, not about surviving.
        ctx.geo["fps"] = []
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        # START WITH AN EMPTY HAND AND AN EMPTY GRID.
        # The stand's world is not wiped between runs, so a previous run's leftovers ride along --
        # and something sitting in the 2x2 before any craft claims it is exactly what starts the
        # clear-the-grid carousel this course is here to measure. Clearing then re-giving makes the
        # start state a fact rather than an inheritance.
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        time.sleep(1)
        for line in self.bot_kit:
            ctx.rcon.cmd(line.format(name=ctx.bot.name), allow_reject=True)
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        ctx.bot.cmd("@get crafting_table")

    def early_stop(self, ctx):
        return _has(ctx, "crafting_table")

    def judge(self, ctx):
        got_planks = _has(ctx, "planks")
        got_table = _has(ctx, "crafting_table")
        yield Criterion("the bot holds a crafting table", got_table,
                        f"table={got_table} planks={got_planks}")
        # RECORDED, NOT GATED: planks are the halfway point, and knowing whether a failure stopped
        # before or after them is the difference between "the grid never filled" and "the table
        # recipe never ran".
        yield Criterion("planks were made along the way", True,
                        f"planks={got_planks}", gate=False)


class CraftWoodPickaxe(CraftTable):
    """One rung further: sticks and planks into a wooden pickaxe.

    Needs the table placed and used, so it exercises the 3x3 path as well as the 2x2 one -- which
    is where the two grids, and the guard that spans them, meet.
    """

    id = "craft_wood_pickaxe"
    duration = 150

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        ctx.bot.cmd("@get wooden_pickaxe")

    def early_stop(self, ctx):
        return _has(ctx, "wooden_pickaxe")

    def judge(self, ctx):
        yield Criterion("the bot holds a wooden pickaxe", _has(ctx, "wooden_pickaxe"),
                        f"table={_has(ctx, 'crafting_table')} sticks={_has(ctx, 'stick')}")


class CraftPickaxeMixedWood(CraftWoodPickaxe):
    """The same pickaxe, from a MIXTURE of log types -- what the survival world actually hands it.

    craft_wood_pickaxe passes, and it runs the identical chain (logs -> planks -> sticks ->
    pickaxe) that the playthrough stalls in. The one thing the arena never gives it is MIXED wood:
    the kit is 16 oak logs, so every plank is an oak plank.

    The playthrough is not so tidy, and the stall capture shows it. The recipe targets list every
    plank type in the game, and MOVEMISMATCH fired on TWO of them against the same slot:

        MOVEMISMATCH holding=minecraft:dark_oak_planks want=[stick] dest=CraftingTableSlot{slot 4}
        MOVEMISMATCH holding=minecraft:oak_planks      want=[stick] dest=CraftingTableSlot{slot 4}

    Two plank types in one craft is the difference between the course that passes and the run that
    hangs, so this course is that difference and nothing else: half the logs oak, half dark oak.

    ⛔ RESULT: GREEN, 4/4. Mixed wood is NOT the difference, and this is the FOURTH arena
    reproduction of a survival-world failure to come back green today -- after pickup_pit,
    pickup_vs_mine and pickup_after_goto, which between them eliminated the pit, the mine-or-collect
    choice and a completed ;goto for the drop-approach bug.

    That is worth stating as its own finding, because it is the same conclusion mine_coal reached
    about the break ban: some failures belong to the SURVIVAL WORLD -- real terrain, a deep nested
    task chain, a full inventory, recipe targets listing every wood type in the game -- and the
    arena cannot stand in for them however carefully one variable is copied across. Four attempts
    is enough evidence for that to be the working assumption rather than a surprise each time.

    Kept as a cheap regression guard: crafting from two wood types is worth never breaking, and it
    costs 150 seconds.
    """

    id = "craft_pickaxe_mixed"
    bot_kit = ["give {name} oak_log 8", "give {name} dark_oak_log 8"]

class CraftFullInventory(CraftWoodPickaxe):
    """The same pickaxe, with the pack FULL -- the one variable the arena never had.

    Four reproductions of survival-world failures have come back green today, each copying one
    variable across. This is the fifth, and it comes from reading the mover rather than guessing
    at the world: MoveItemToSlotTask, holding the wrong item, first tries

        getSlotThatCanFitInPlayerInventory(currentHeld, true)

    to put down what it is carrying. On a FULL pack that returns empty, so it falls through to
    "if all else fails, just swap it" -- and a swap puts the unwanted item back into the pack while
    taking the wanted one, which is a shuffle rather than a delivery.

    Every craft course on this bench runs with a nearly empty inventory: the kit is 16 logs and
    nothing else. The playthrough bot is carrying a run's worth of everything, and its stall reads
    MOVEMISMATCH holding=planks want=[stick] with mcFilled=3080 against ciReceive=25.

    So this course is that difference: the same logs, the same command, and thirty stacks of junk
    filling every other slot. Red here means the crafting wall finally has a deterministic
    reproduction. Green means a full pack is not it either, and the arena/survival gap is somewhere
    else again -- which is worth one course to learn, as it was the other four times.

    ⛔ RESULT: GREEN, 4/4, AND THAT IS FIVE. pickup_pit, pickup_vs_mine, pickup_after_goto,
    craft_pickaxe_mixed and now this one -- five reproductions built by copying a single variable
    from a survival failure onto the arena, and every one of them passes.

    Five is no longer a run of bad luck, it is the finding: copying ONE variable does not carry the
    failure across, so whatever the survival world does differently is not any single one of the
    pit, the mine-or-collect choice, a completed goto, mixed wood, or a full pack. The next attempt
    has to be structurally different rather than a sixth variable -- run the real @gamer task
    against an arena world, or take more state out of the survival stall itself -- and the arena
    should stop being asked this question in the meantime.
    """

    id = "craft_full_inventory"
    duration = 180
    bot_kit = ["give {name} oak_log 16", "give {name} dirt 64", "give {name} cobblestone 64", "give {name} gravel 64", "give {name} sand 64", "give {name} andesite 64", "give {name} diorite 64", "give {name} granite 64", "give {name} tuff 64", "give {name} deepslate 64", "give {name} clay_ball 64", "give {name} flint 64", "give {name} charcoal 64", "give {name} apple 64", "give {name} wheat_seeds 64", "give {name} bone 64", "give {name} string 64", "give {name} feather 64", "give {name} leather 64", "give {name} rotten_flesh 64", "give {name} paper 64", "give {name} brick 64", "give {name} sugar 64", "give {name} kelp 64", "give {name} bamboo 64", "give {name} coal 64", "give {name} raw_copper 64", "give {name} raw_iron 64", "give {name} redstone 64", "give {name} quartz 64", "give {name} calcite 64"]

class CraftStonePickaxe(CraftTable):
    """The third rung, with the stone handed over rather than mined.

    Mining is a separate skill and has its own courses; what this asks is whether the crafting chain
    keeps working one level deeper -- logs to planks to sticks, cobble and sticks to a stone pickaxe,
    through the table. The rung above wooden tools on the playthrough ladder.
    """

    id = "craft_stone_pickaxe"
    duration = 180
    bot_kit = ["give {name} oak_log 16", "give {name} cobblestone 16"]

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        time.sleep(1)
        for line in self.bot_kit:
            ctx.rcon.cmd(line.format(name=ctx.bot.name), allow_reject=True)
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        ctx.bot.cmd("@get stone_pickaxe")

    def early_stop(self, ctx):
        return _has(ctx, "stone_pickaxe")

    def judge(self, ctx):
        yield Criterion("the bot holds a stone pickaxe", _has(ctx, "stone_pickaxe"),
                        f"table={_has(ctx, 'crafting_table')} sticks={_has(ctx, 'stick')}")


class CraftLeaveTable(CraftTable):
    """firmA. A full pack, the last two sticks and a walk after taking a pick."""
    id = "craft_leave_table"
    duration = 42
    bot_kit = []
    pick_target = 1
    stock = {"stone_sword": 1, "ender_pearl": 14, "cooked_mutton": 3,
             "stone_axe": 1, "sweet_berries": 37, "cobblestone": 311,
             "warped_stem": 2, "warped_planks": 3, "stick": 2, "basalt": 4,
             "netherrack": 22 * 64}

    def build(self, arena, ctx):
        arena.floor(-4, -4, 14, 4, "stone")
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"

    def drive_start(self, ctx):
        r, name = ctx.rcon, ctx.bot.name
        r.cmd(f"clear {name}", allow_reject=True)
        for item, amount in self.stock.items():
            r.cmd(f"give {name} {item} {amount}")
        time.sleep(1)
        inv = ctx.bot.py.call("getInventoryFull")
        if (inventory_counts(inv) != self.starting_items() or any(s["empty"] for s in inv["slots"][:36])):
            raise RuntimeError("expected the starting inventory in 36 slots")
        ctx.geo["ready"] = True
        movement_trace.start(ctx, "leave-table")
        ctx.bot.cmd("@get stone_pickaxe" + (f" {self.pick_target}" if self.pick_target > 1 else ""))

    @classmethod
    def starting_items(cls):
        return {"minecraft:" + k: v for k, v in cls.stock.items()}

    def drive_tick(self, ctx, elapsed):
        g = ctx.geo
        for row in movement_trace.drain(ctx):
            if "DoCraftInTableTask" in row.get("tasks", []):
                g["table"] = True
                if row.get("tableOpen"):
                    g["table_open"] = True
            if row["event"] == "end-client-tick" and "walk" in g:
                x, y, z = row["pos"]
                if 9 <= x < 11 and abs(y-STAND_Y) < 0.1 and abs(z-0.5) <= 1 and row["ground"]:
                    g["arrival"] = True
        inv = inventory_counts(ctx.bot.py.call("getInventoryFull"))
        if inv is None:
            raise RuntimeError("missing inventory")
        g["items"] = inv
        if inv.get("minecraft:stone_pickaxe", 0) < self.pick_target:
            return
        g.setdefault("pick", elapsed)
        opened = ctx.bot.py.call("getOpenScreen")
        if "open" not in opened:
            raise RuntimeError("missing screen state")
        if opened["open"]:
            g["screen"] = opened.get("title")
        elif "walk" not in g:
            # Do not close the screen on the bot's behalf by sending stop
            # or replacing the craft task while the table is still open.
            g["walk"] = elapsed
            ctx.bot.cmd(f"@goto 10 {STAND_Y} 0")

    def early_stop(self, ctx):
        return ctx.geo.get("arrival") or ctx.deaths() > 0

    def cleanup(self, ctx):
        movement_trace.stop(ctx)

    def judge(self, ctx):
        g = ctx.geo
        items = g.get("items") or {}
        made = self.pick_target - self.stock.get("stone_pickaxe", 0)
        yield Criterion("made the stone pick from a full pack at a table",
                        bool(g.get("ready") and g.get("table") and "pick" in g
                             and items.get("minecraft:stone_pickaxe") == self.pick_target
                             and items.get("minecraft:cobblestone") == self.stock["cobblestone"] - 3 * made
                             and items.get("minecraft:ender_pearl") == 14),
                        f"pick={g.get('pick')} table={g.get('table')}")
        yield Criterion("closed the table and walked to the marker",
                        bool("walk" in g and g.get("arrival") and ctx.deaths() == 0),
                        f"walk={g.get('walk')} screen={g.get('screen')} arrival={g.get('arrival')}")


class CraftKeepSticks(CraftLeaveTable):
    """latchA. Two sticks must come home from a full pack's second pick."""

    id = "craft_keep_sticks"
    stock = {**CraftLeaveTable.stock, "stick": 4, "sand": 1}
    del stock["basalt"]

    def build(self, arena, ctx):
        super().build(arena, ctx)
        ctx.rcon.cmd(f"setblock 0 {STAND_Y} 2 crafting_table")

    def judge(self, ctx):
        yield from super().judge(ctx)
        expected = self.starting_items()
        del expected["minecraft:sand"]
        expected["minecraft:stick"] -= 2
        expected["minecraft:cobblestone"] -= 3
        expected["minecraft:stone_pickaxe"] = 1
        actual = ctx.geo.get("items") or {}
        difference = {k: (expected.get(k, 0), actual.get(k, 0))
                      for k in expected.keys() | actual.keys() if expected.get(k) != actual.get(k)}
        yield Criterion("kept the spare pair of sticks and freed only the sand slot",
                        bool(ctx.geo.get("table_open") and not difference),
                        f"sticks={actual.get('minecraft:stick', 0)} expected/actual={difference}")


class CraftPackPicks(CraftLeaveTable):
    """Two unstackable outputs, one pick already in the pack, one disposable slot."""
    id = "craft_pack_picks"
    pick_target = 3
    stock = {**CraftKeepSticks.stock, "stone_pickaxe": 1}
    del stock["warped_stem"]

    def build(self, arena, ctx):
        super().build(arena, ctx)
        ctx.rcon.cmd(f"setblock 0 {STAND_Y} 2 crafting_table")

    def judge(self, ctx):
        yield from super().judge(ctx)
        expected = self.starting_items()
        del expected["minecraft:stick"], expected["minecraft:sand"]
        expected["minecraft:cobblestone"] -= 6
        expected["minecraft:stone_pickaxe"] = 3
        actual = ctx.geo.get("items") or {}
        yield Criterion("two new picks cost six cobble and four sticks, only sand discarded",
                        bool(ctx.geo.get("table_open") and actual == expected),
                        f"picks={actual.get('minecraft:stone_pickaxe')} items={actual}")


class CraftFortressTools(CraftLeaveTable):
    """The brickB recipes, with just enough room for both picks and the sword."""
    id = "craft_fortress_tools"
    duration = 75
    # 28 stacks of netherrack, one each of the five other ingredients.
    stock = {"warped_stem": 1, "warped_planks": 1, "ender_pearl": 14,
             "cobblestone": 64, "stone_axe": 1, "netherrack": 28 * 64}

    def build(self, arena, ctx):
        super().build(arena, ctx)
        ctx.rcon.cmd(f"setblock 0 {STAND_Y} 2 crafting_table")

    def drive_start(self, ctx):
        r, name = ctx.rcon, ctx.bot.name
        r.cmd(f"clear {name}", allow_reject=True)
        for item, amount in self.stock.items():
            r.cmd(f"give {name} {item} {amount}")
        time.sleep(1)
        inv = ctx.bot.py.call("getInventoryFull")
        if (inventory_counts(inv) != self.starting_items() or
                sum(s["empty"] for s in inv["slots"][:36]) != 3):
            raise RuntimeError("expected three empty spaces and one stem")
        movement_trace.start(ctx, "fortress-tools")
        ctx.bot.cmd("@get [stone_pickaxe 2, stone_sword]")

    def drive_tick(self, ctx, elapsed):
        g = ctx.geo
        for row in movement_trace.drain(ctx):
            if row["event"] != "end-client-tick":
                continue
            if row.get("personalGrid"):
                g.setdefault("grid", row["seq"])
            if row.get("tableOpen"):
                g.setdefault("table", row["seq"])
            elif "table" in g and row.get("personalGrid") == 0 and row["cursorEmpty"] and not row["tasks"]:
                g["closed"] = row["seq"]
        g["items"] = inventory_counts(ctx.bot.py.call("getInventoryFull"))

    def expected(self):
        items = self.starting_items()
        del items["minecraft:warped_stem"]
        items["minecraft:cobblestone"] -= 8
        items.update({"minecraft:stone_pickaxe": 2, "minecraft:stone_sword": 1,
                      "minecraft:stick": 3})
        return items

    def early_stop(self, ctx):
        return ("closed" in ctx.geo and ctx.geo.get("items") == self.expected()) or ctx.deaths() > 0

    def judge(self, ctx):
        g = ctx.geo
        seq = [g.get(k) for k in ("grid", "table", "closed")]
        yield Criterion("made the handles before using the table and released both grids",
                        all(x is not None for x in seq) and seq[0] < seq[1] < seq[2] and not ctx.deaths(),
                        f"grid, table, released={seq}")
        yield Criterion("two picks, one sword, three spare sticks, one plank and no loss",
                        g.get("items") == self.expected(), f"items={g.get('items')}")


class CraftBirchGrid(CraftTable):
    """Make a table and sticks from two birch logs using only the personal grid."""

    id = "craft_birch_grid"
    duration = 45
    bot_kit = []

    def stock(self, ctx):
        ctx.rcon.cmd(f"give {ctx.bot.name} birch_log 2")
        return {"minecraft:birch_log": 2}

    def orders(self):
        return (("crafting_table", 4), ("stick 4", 2))

    def expected(self):
        return {"minecraft:crafting_table": 1, "minecraft:stick": 4, "minecraft:birch_planks": 2}

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        initial = self.stock(ctx)
        time.sleep(1)
        if inventory_counts(ctx.bot.py.call("getInventoryFull")) != initial:
            raise RuntimeError("incorrect starting stock for the personal grid")
        movement_trace.start(ctx, "personal")
        ctx.geo.update(orders=list(self.orders()), completed=[], initial=initial)
        ctx.bot.cmd("@get " + ctx.geo["orders"][0][0])

    def drive_tick(self, ctx, elapsed):
        g = ctx.geo
        for row in movement_trace.drain(ctx):
            if row["event"] != "end-client-tick":
                continue
            if row["tableOpen"]:
                g["used_table"] = True
            if not g["orders"]:
                continue
            order, occupied = g["orders"][0]
            if row.get("personalGrid") == occupied:
                g.setdefault("filled", row["seq"])
            if ("filled" in g and row.get("personalGrid") == 0 and row["cursorEmpty"]
                    and not row["tasks"]):
                g.setdefault("cleared", row["seq"])
        if "cleared" not in g:
            return
        items = inventory_counts(ctx.bot.py.call("getInventoryFull"))
        if items is None:
            raise RuntimeError("no personal inventory after crafting")
        result = g["orders"][0][0].split()[0]
        if items.get("minecraft:" + result) != self.expected()["minecraft:" + result]:
            return
        g["completed"].append((g["orders"].pop(0)[0], g.pop("filled"), g.pop("cleared")))
        g["items"] = items
        if g["orders"]:
            ctx.bot.cmd("@get " + g["orders"][0][0])

    def early_stop(self, ctx):
        return not ctx.geo["orders"] or ctx.deaths() > 0

    def judge(self, ctx):
        g = ctx.geo
        completed = g.get("completed", [])
        yield Criterion("each recipe filled and cleared the personal grid",
                        bool(g.get("initial") and not g.get("used_table") and not ctx.deaths()
                             and [order for order, _, _ in completed] == [x[0] for x in self.orders()]
                             and all(a < b for _, a, b in completed)),
                        f"completed={completed} table={g.get('used_table', False)}")
        yield Criterion("exact result and leftovers in the pack", g.get("items") == self.expected(),
                        f"items={g.get('items')}")

    def cleanup(self, ctx):
        movement_trace.stop(ctx)


class GamerBirchStart(CraftTable):
    """Run the actual survival task from birch logs through its first mined stone."""

    id = "gamer_birch_start"
    duration = 75
    bot_kit = []
    supplies = {"birch_log": 16}
    objectives = {
        "ucBirchTable": "minecraft.crafted:minecraft.crafting_table",
        "ucBirchSticks": "minecraft.crafted:minecraft.stick",
        "ucBirchPick": "minecraft.crafted:minecraft.wooden_pickaxe",
        "ucBirchStone": "minecraft.mined:minecraft.stone",
    }

    def build(self, arena, ctx):
        super().build(arena, ctx)
        arena._fill(-6, STAND_Y - 3, -6, 6, STAND_Y - 2, 6, "stone")

    def drive_start(self, ctx):
        r, name = ctx.rcon, ctx.bot.name
        r.cmd("time set day")
        r.cmd(f"clear {name}", allow_reject=True)
        for item, count in self.supplies.items():
            r.cmd(f"give {name} {item} {count}")
        for obj, kind in self.objectives.items():
            r.cmd(f"scoreboard objectives add {obj} {kind}", allow_reject=True)
            r.cmd(f"scoreboard players set {name} {obj} 0")
            if _read_score(ctx, obj) != 0:
                raise RuntimeError(f"unreadable starting score {obj}")
        time.sleep(1)
        expected = {"minecraft:" + k: v for k, v in self.supplies.items()}
        if inventory_counts(ctx.bot.py.call("getInventoryFull")) != expected:
            raise RuntimeError("unexpected starting supplies for @gamer")
        self.prepare_clock(ctx)
        movement_trace.start(ctx, "gamer-birch")
        ctx.geo["ready"] = True
        ctx.bot.cmd("@gamer")

    def prepare_clock(self, ctx):
        pass

    @staticmethod
    def observe(ctx):
        g = ctx.geo
        for row in movement_trace.drain(ctx):
            if row["event"] != "end-client-tick":
                continue
            if "manual" in g and "BeatMinecraftTask" in row.get("tasks", []):
                g.setdefault("running_ages", set()).add(row["age"])
            if "window" in g and "BeatMinecraftTask" in row.get("tasks", []):
                g.setdefault("grid_events", []).append((row["epochMs"], row.get("personalResult"),
                                                       row.get("personalGrid"), row["cursorEmpty"]))
            if "night" in g:
                if "SleepThroughNightTask" in row.get("tasks", []):
                    g.setdefault("bed", row["seq"])
                if "bed" in g:
                    now = row["epochMs"]
                    g["gap_ms"] = max(g.get("gap_ms", 0), now - g.get("previous", now))
                    g["previous"] = now
            if row["tableOpen"]:
                g.setdefault("workbench", row["seq"])
            elif "workbench" not in g and row.get("personalGrid") == 4:
                g.setdefault("grid", row["seq"])
            elif "workbench" in g and row.get("personalGrid") == 0 and row["cursorEmpty"]:
                g.setdefault("released", row["seq"])

    def drive_tick(self, ctx, elapsed):
        self.observe(ctx)

    def early_stop(self, ctx):
        return ctx.deaths() > 0 or ("released" in ctx.geo and (_read_score(ctx, "ucBirchStone") or 0) > 0)

    def drive_stop(self, ctx):
        try:
            self.observe(ctx)
            ctx.geo["scores"] = {obj: _read_score(ctx, obj) for obj in self.objectives}
        finally:
            super().drive_stop(ctx)

    def judge(self, ctx):
        g = ctx.geo
        scores = g.get("scores", {})
        steps = [g.get(k, -1) for k in ("grid", "workbench", "released")]
        yield Criterion("personal grid to workbench to clear hands",
                        bool(g.get("ready") and 0 <= steps[0] < steps[1] < steps[2]),
                        f"ticks={steps}")
        yield Criterion("crafted a table, sticks and wooden pick, then mined stone",
                        ctx.deaths() == 0 and all((scores.get(obj) or 0) > 0 for obj in self.objectives),
                        f"scores={scores} deaths={ctx.deaths()}")

    def cleanup(self, ctx):
        movement_trace.stop(ctx)


class GamerManualCraft(GamerBirchStart):
    """Issue #32. Take two live recipe results while @gamer owns the grid."""
    id = "gamer_manual_craft"
    actions = (("minecraft:stick", 2, 4), ("minecraft:crafting_table", 4, 1))

    def drive_start(self, ctx):
        super().drive_start(ctx)
        actions = ctx.geo["manual"] = []
        # The normal task keeps ticking while the gateway waits. A mismatched
        # output is a read, not a click. Never retry a click or an unknown reply.
        for item, _, _ in self.actions:
            deadline = time.monotonic() + 10
            while time.monotonic() < deadline:
                reply = ctx.bot.py.call("takePersonalCraft", item)
                if reply.get("reason") != "different result":
                    action = {key: reply.get(key) for key in
                              ("ok", "item", "inputs", "moved", "age", "reason")}
                    actions.append(action)
                    if not action["ok"]:
                        return
                    break
                time.sleep(0.03)
            else:
                return

    def judge(self, ctx):
        yield from super().judge(ctx)
        g = ctx.geo
        actions = g.get("manual", [])
        ages = g.get("running_ages", set())
        last = -1
        passed = len(actions) == len(self.actions)
        for act, expected in zip(actions, self.actions):
            age = act.get("age")
            if not (act.get("ok") and age in ages and age > last
                    and (act.get("item"), act.get("inputs"), act.get("moved")) == expected):
                passed = False
                break
            last = age
        yield Criterion("two external shift clicks during @gamer", passed, f"actions={actions}")
        scores = g.get("scores", {})
        once = {"ucBirchSticks": 4, "ucBirchTable": 1, "ucBirchPick": 1}
        yield Criterion("server credited each recipe exactly once",
                        all(scores.get(k) == v for k, v in once.items()), f"scores={scores}")


class GamerWindowCraft(GamerBirchStart):
    """Use the inventory key and shift-click the real window during @gamer."""
    id = "gamer_window_craft"

    def drive_start(self, ctx):
        from . import gui_craft
        super().drive_start(ctx)
        ctx.geo["window"] = gui_craft.run(ctx.bot.py)

    @staticmethod
    def qualified(g):
        result = g.get("window", {})
        actions = result.get("clicks", [])
        if result.get("error") or len(actions) != 2:
            return False
        previous = -1
        for click, (item, inputs, count) in zip(actions, GamerManualCraft.actions):
            if (click.get("item") != item or click.get("count") != count
                    or not click.get("cleared") or click.get("before") is None
                    or click.get("before") != click.get("after")):
                return False
            start, end = click["start"], click["stop"]
            if not previous < start <= end:
                return False
            # Prove the output was visible in the task and consumed while it was
            # still active. The worker's slot-click counter must stay unchanged.
            events = g.get("grid_events", [])
            if not any(start-250 <= t <= start and recipe == item and n == inputs and empty
                       for t, recipe, n, empty in events):
                return False
            if not any(start <= t <= end+150 and recipe is None and empty
                       for t, recipe, n, empty in events):
                return False
            previous = end
        return True

    def judge(self, ctx):
        yield from super().judge(ctx)
        yield Criterion("two inventory window clicks with no worker click",
                        self.qualified(ctx.geo), str(ctx.geo.get("window")))
        scores = ctx.geo.get("scores", {})
        yield Criterion("one batch of each recipe on the server",
                        scores.get("ucBirchSticks") == 4 and scores.get("ucBirchTable") == 1
                        and scores.get("ucBirchPick") == 1, str(scores))


class GamerBedNight(GamerBirchStart):
    """Issue 32. Let the server skip midnight and require useful work after wake-up."""
    id = "gamer_bed_night"
    supplies = {**GamerBirchStart.supplies, "red_bed": 1}
    objectives = {**GamerBirchStart.objectives, "ucSlept": "minecraft.custom:minecraft.sleep_in_bed"}

    @staticmethod
    def daytime(ctx):
        report = ctx.rcon.cmd("time query daytime")
        return int(re.findall(r"\d+", report)[-1])

    def prepare_clock(self, ctx):
        # The flat arena freezes daytime. Keep it running only for this test.
        ctx.geo["night"] = -1
        ctx.rcon.cmd("time set midnight")
        ctx.rcon.cmd("gamerule advance_time true")
        ctx.geo["night"] = self.daytime(ctx)
        if not 17999 <= ctx.geo["night"] <= 18100:
            raise RuntimeError("night start was not observed")

    def drive_stop(self, ctx):
        try:
            ctx.geo["morning"] = self.daytime(ctx)
        finally:
            super().drive_stop(ctx)

    def judge(self, ctx):
        yield from super().judge(ctx)
        g = ctx.geo
        yield Criterion("slept before the first table and woke to a new day",
                        17999 <= g.get("night", -1) <= 18100 and 0 <= g.get("morning", -1) < 12000
                        and 0 < g.get("bed", -1) < g.get("grid", -1)
                        and g.get("scores", {}).get("ucSlept") == 1,
                        f"night={g.get('night')} morning={g.get('morning')} bed={g.get('bed')} "
                        f"longest tick gap since bed={g.get('gap_ms')} ms")

    def cleanup(self, ctx):
        try:
            if "night" in ctx.geo:
                ctx.rcon.cmd("gamerule advance_time false")
                ctx.rcon.cmd("time set day")
        finally:
            super().cleanup(ctx)


class CraftSplitSticks(CraftBirchGrid):
    """Four sticks fit only if the transfer uses two partly filled stacks."""

    id = "craft_split_sticks"
    per_stack = 62

    def stock(self, ctx):
        name, cmd = ctx.bot.name, ctx.rcon.cmd
        cmd(f"give {name} netherrack 2048")
        cmd(f"give {name} birch_planks 6")
        cmd(f"give {name} sand 1")
        for slot in (25, 26):
            cmd(f"item replace entity {name} inventory.{slot} with stick {self.per_stack}")
        return {"minecraft:netherrack": 2048, "minecraft:birch_planks": 6,
                "minecraft:sand": 1, "minecraft:stick": self.per_stack * 2}

    def orders(self):
        return ((f"stick {self.per_stack * 2 + 4}", 2),)

    def expected(self):
        items = {"minecraft:netherrack": 2048, "minecraft:birch_planks": 4,
                 "minecraft:stick": self.per_stack * 2 + 4}
        if items["minecraft:stick"] <= 128:
            items["minecraft:sand"] = 1
        return items


class CraftTightSticks(CraftSplitSticks):
    """Two free spaces cannot take all four sticks. Spend one sand slot."""

    id = "craft_tight_sticks"
    per_stack = 63


class CraftRefill(CraftBirchGrid):
    """batchNine. A pickup fills the slot vacated by a 2x2 ingredient."""

    id = "craft_slot_refill"
    duration = 22

    def stock(self, ctx):
        name, cmd = ctx.bot.name, ctx.rcon.cmd
        cmd("kill @e[type=item]", allow_reject=True)
        items = {"minecraft:andesite": 2048, "minecraft:warped_planks": 3,
                 "minecraft:ender_pearl": 14, "minecraft:cooked_mutton": 4, "minecraft:sand": 1}
        for item, amount in items.items():
            cmd(f"give {name} {item} {amount}")
        for obj, kind in [("ucRefill", "minecraft.picked_up:minecraft.netherrack"),
                          ("ucPlankOut", "minecraft.dropped:minecraft.warped_planks")]:
            cmd(f"scoreboard objectives add {obj} {kind}")
            cmd(f"scoreboard players set {name} {obj} 0")
            if _read_score(ctx, obj) != 0:
                raise RuntimeError(f"unreadable starting score {obj}")
        cmd(f'execute at {name} run summon minecraft:item ~ ~ ~ '
            '{Item:{id:"minecraft:netherrack",count:1},PickupDelay:0s}')
        return items

    def orders(self):
        return (("stick 4", 2),)

    def expected(self):
        return {"minecraft:andesite": 2048, "minecraft:warped_planks": 1,
                "minecraft:ender_pearl": 14, "minecraft:cooked_mutton": 4, "minecraft:stick": 4}

    def drive_stop(self, ctx):
        try:
            ctx.geo["refilled"] = _read_score(ctx, "ucRefill")
            ctx.geo["planks_out"] = _read_score(ctx, "ucPlankOut")
        finally:
            super().drive_stop(ctx)

    def judge(self, ctx):
        yield from super().judge(ctx)
        g = ctx.geo
        yield Criterion("kept the spare plank off the ground", g.get("planks_out") == 0,
                        f"dropped={g.get('planks_out')}")
        yield Criterion("pickup occurred and the grid cleared without a cursor loop",
                        bool(g.get("refilled") and g["refilled"] > 0 and g.get("completed")
                             and all(0 < end-start <= 40 for _, start, end in g["completed"])),
                        f"pickups={g.get('refilled')} completed={g.get('completed')}")

    def cleanup(self, ctx):
        try:
            for obj in ("ucRefill", "ucPlankOut"):
                ctx.rcon.cmd(f"scoreboard objectives remove {obj}", allow_reject=True)
        finally:
            super().cleanup(ctx)


class CraftOverheadTable(CraftTable):
    """shelterT. A table closes the top of a two-block-high stone shaft."""

    id = "craft_overhead_table"
    bot_kit = ["give {name} stick 4", "give {name} cobblestone 64"]

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        for line in self.bot_kit:
            ctx.rcon.cmd(line.format(name=ctx.bot.name))
        for x, z in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            ctx.rcon.cmd(f"fill {x} {STAND_Y} {z} {x} {STAND_Y + 1} {z} stone")
        ctx.rcon.cmd(f"setblock 0 {STAND_Y + 2} 0 crafting_table")
        time.sleep(1)
        ctx.bot.cmd("@get stone_sword")

    def early_stop(self, ctx):
        return _has(ctx, "stone_sword")

    def judge(self, ctx):
        yield Criterion("crafted a stone sword", self.early_stop(ctx))
        checks = [f"if block 0 {STAND_Y + 2} 0 crafting_table"]
        checks += [f"if block {x} {STAND_Y + dy} {z} stone"
                   for x, z in ((1, 0), (-1, 0), (0, 1), (0, -1)) for dy in (0, 1)]
        result = ctx.rcon.cmd("execute " + " ".join(checks), allow_reject=True)
        yield Criterion("used the table without digging an exit", "Test passed" in result, result)

    def cleanup(self, ctx):
        ctx.rcon.cmd(f"fill -1 {STAND_Y} -1 1 {STAND_Y + 2} 1 air", allow_reject=True)
        super().cleanup(ctx)


class GamerMineChamber(CraftTable):
    """Run the survival planner with loose items in a confined coal seam."""

    id = "gamer_mine_chamber"
    duration = 75
    wear = 0
    pick = "stone_pickaxe"
    bot_kit = []
    objectives = {
        "ucOreMined": "minecraft.mined:minecraft.coal_ore",
        "ucSandDrop": "minecraft.dropped:minecraft.sand",
        "ucSandPick": "minecraft.picked_up:minecraft.sand",
        "ucToolDrop": "minecraft.dropped:minecraft.wooden_pickaxe",
        "ucPickMade": "minecraft.crafted:minecraft.stone_pickaxe",
        "ucPickGone": "minecraft.broken:minecraft.stone_pickaxe",
    }

    def build(self, arena, ctx):
        arena.flat_field(half=7, grass=False)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"
        ctx.geo["fps"] = []
        y, r = STAND_Y, ctx.rcon
        r.cmd(f"fill -2 {y-1} -2 5 {y+2} 2 stone")
        r.cmd(f"fill 0 {y} 0 0 {y+1} 0 air")
        r.cmd(f"fill 1 {y} 0 4 {y+1} 0 coal_ore")
        r.cmd(f"setblock -1 {y} 0 crafting_table")

    @staticmethod
    def totals(ctx):
        ok, snapshot = ctx.bot.py.try_call("getInventoryFull")
        return inventory_counts(snapshot) if ok else None

    def drive_start(self, ctx):
        y, name, r = STAND_Y, ctx.bot.name, ctx.rcon
        r.cmd("time set day")
        r.cmd(f"clear {name}", allow_reject=True)
        r.cmd(f"tp {name} 0.5 {y} 0.5 -90 0")
        r.cmd(f"item replace entity {name} weapon.mainhand with {self.pick}[damage={self.wear}]")
        for item in ("wooden_pickaxe", "stone_axe", "stone_sword", "stone_shovel", "oak_log 8",
                     "stick 8", "cobblestone 24", "cooked_beef 32", "sand 2"):
            r.cmd(f"give {name} {item}")
        time.sleep(1)
        for obj, kind in self.objectives.items():
            r.cmd(f"scoreboard objectives add {obj} {kind}", allow_reject=True)
            r.cmd(f"scoreboard players set {name} {obj} 0")
            if _read_score(ctx, obj) != 0:
                raise RuntimeError(f"unreadable starting score {obj}")
        items = self.totals(ctx)
        hand = r.cmd(f"data get entity {name} SelectedItem")
        if (not items or items.get("minecraft:sand") != 2 or items.get("minecraft:coal")
                or items.get("minecraft:wooden_pickaxe") != 1
                or items.get("minecraft:" + self.pick) != 1 or self.pick not in hand
                or (self.wear and f'"minecraft:damage": {self.wear}' not in hand)):
            raise RuntimeError("unexpected starting inventory in the mining chamber")
        ctx.geo["ready"] = True
        ctx.bot.py.call("resetRunCounters")
        ctx.bot.cmd("@gamer")

    def early_stop(self, ctx):
        return (self.totals(ctx) or {}).get("minecraft:coal", 0) >= 4

    def drive_stop(self, ctx):
        try:
            ctx.geo["final"] = self.totals(ctx)
            ok, stats = ctx.bot.py.try_call("placeStats")
            if ok and isinstance(stats, str):
                ctx.geo["mining"] = dict(re.findall(r"\b(dbTick|dbUnreachMove|dbScreenRelease)=(\d+)\b", stats))
            ctx.geo["scores"] = {obj: _read_score(ctx, obj) for obj in self.objectives}
        finally:
            super().drive_stop(ctx)

    def judge(self, ctx):
        scores = ctx.geo.get("scores", {})
        items = ctx.geo.get("final") or {}
        mined = scores.get("ucOreMined")
        held = items.get("minecraft:coal", 0)
        yield Criterion("at least four coal mined and collected in survival",
                        ctx.geo.get("ready") is True and mined is not None and mined >= 4 and held >= 4,
                        f"mined={mined} coal={held}")
        yield Criterion("no disposal or repeated pickup inside the seam",
                        all(scores.get(k) == 0 for k in ("ucSandDrop", "ucSandPick", "ucToolDrop"))
                        and items.get("minecraft:sand") == 2 and items.get("minecraft:wooden_pickaxe") == 1,
                        f"scores={scores}")
        if self.wear:
            stats = ctx.geo.get("mining", {})
            # porchMine crafted exactly once and eventually got four coal,
            # even though it failed to start breaking for 26 seconds.
            # MineAndCollectTask can also give up independently of
            # DestroyBlockTask. Read the whole per-scenario chat ring.
            rejects = sum("Failed to mine block. Suggesting it may be unreachable." in line
                          for line in ctx.chat_lines())
            yield Criterion("started mining without rejecting reachable ore",
                            int(stats.get("dbTick", 0)) > 0 and stats.get("dbUnreachMove") == "0"
                            and rejects == 0, f"mining={stats} rejects={rejects}")
            made = scores.get("ucPickMade")
            yield Criterion("made one replacement before breaking the worn pick",
                            made == 1 and scores.get("ucPickGone") == 0
                            and items.get("minecraft:stone_pickaxe") == 2,
                            f"crafted={made} broken={scores.get('ucPickGone')}")

    def cleanup(self, ctx):
        try:
            ctx.rcon.cmd(f"fill -2 {STAND_Y} -2 5 {STAND_Y+2} 2 air", allow_reject=True)
            for obj in self.objectives:
                ctx.rcon.cmd(f"scoreboard objectives remove {obj}", allow_reject=True)
        finally:
            super().cleanup(ctx)


class GamerMineWorn(GamerMineChamber):
    """A stone pick with a single use left and enough materials to replace it."""

    id = "gamer_mine_worn"
    wear = 130


class GamerMineIron(GamerMineChamber):
    """A healthy iron pick should not trigger a spare stone pick craft."""

    id = "gamer_mine_iron"
    pick = "iron_pickaxe"
    objectives = dict(GamerMineChamber.objectives, ucIronUsed="minecraft.used:minecraft.iron_pickaxe")

    def judge(self, ctx):
        yield from super().judge(ctx)
        scores = ctx.geo.get("scores", {})
        items = ctx.geo.get("final") or {}
        yield Criterion("mined with iron without making a stone pick",
                        scores.get("ucPickMade") == 0 and (scores.get("ucIronUsed") or 0) >= 4
                        and items.get("minecraft:iron_pickaxe") == 1
                        and not items.get("minecraft:stone_pickaxe"), f"scores={scores}")


class MineBridgeLog(Scenario):
    """archA. Reach a trunk across the last backplace above a lava shelf."""

    id = "mine_bridge_log"
    tier = "gate"
    needs_victim = False
    duration = 55
    settings = {"verboseDebugLogging": "true"}
    target = (7, STAND_Y + 2, -2)
    start = (0.5, STAND_Y + 3, 0.5)

    def build(self, arena, ctx):
        # Local origin is the top of the pillar, two blocks of air above
        # the lake. The trunk first comes into reach over the gap.
        arena._fill(-6, FLOOR_Y, -7, 11, FLOOR_Y, 7, "stone")
        arena._fill(-6, STAND_Y, -7, 11, STAND_Y, 7, "lava")
        arena._fill(0, STAND_Y, 0, 0, STAND_Y + 2, 0, "netherrack")
        arena._fill(5, STAND_Y, -4, 9, STAND_Y, -1, "warped_nylium")
        arena._fill(5, STAND_Y + 2, 0, 5, STAND_Y + 3, 0, "warped_wart_block")
        x, y, z = self.target
        arena._fill(x, STAND_Y + 1, z, x, y + 3, z, "oak_log")
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y + 3} 0.5 -90 0"

    def drive_start(self, ctx):
        name = ctx.bot.name
        ctx.rcon.cmd(f"clear {name}", allow_reject=True)
        for stack in ("netherrack 32", "stone_axe", "cooked_beef 4"):
            ctx.rcon.cmd(f"give {name} {stack}")
        time.sleep(1)
        ctx.bot.py.call("resetRunCounters")
        ctx.geo["start"] = ctx.bot.pos()
        ctx.geo["entries0"] = ctx.bot.py.call("lavaEntryStats").get("entries")
        ctx.geo["kit"] = (_count(ctx, "netherrack"), _count(ctx, "oak_log"), _count(ctx, "stone_axe"))
        # Observe the handoff in the same bounded client-thread ring as
        # EscapeLava. A sampling poll can miss the whole unsupported step.
        movement_trace.start(ctx, "bridge")
        ctx.bot.cmd("@get oak_log 1")

    def drive_tick(self, ctx, elapsed):
        self.observe(ctx)

    @staticmethod
    def observe(ctx):
        for row in movement_trace.drain(ctx):
            MineBridgeLog.check_handoff(ctx.geo, row)

    @staticmethod
    def check_handoff(g, row):
        committed = (row.get("queue") and row.get("queueMovement") == "MovementTraverse"
                     and row.get("queueSafeToCancel") is False)
        if committed:
            g["committed"] = g.get("committed", 0) + 1
            if row.get("event") in ("orphan-route-stop",
                                   "select DestroyBlockTask: GetAdjacentToBlockTask -> null"):
                g.setdefault("interruption", row["seq"])
        if row.get("event") != "end-client-tick":
            return

        # spanTools lost the queue inside driveReach. Task selection came
        # later, still grounded for one tick, then the body fell. The level
        # bridge must keep support through the first tick after release.
        prior = g.pop("released", None)
        if prior and row["pos"][1] < prior[1] - 0.01 and not row["ground"]:
            g.setdefault("interruption", prior[0])
        if g.get("committed_tick") and not row["queue"]:
            g["released"] = (row["seq"], row["pos"][1])
        g["committed_tick"] = bool(committed)

    def early_stop(self, ctx):
        return _has(ctx, "oak_log") or ctx.deaths() > 0

    def drive_stop(self, ctx):
        try:
            self.observe(ctx)
            ctx.geo["end"] = ctx.bot.pos()
            ctx.geo["logs"] = _count(ctx, "oak_log")
            ctx.geo["blocks"] = _count(ctx, "netherrack")
            ctx.geo["entries1"] = ctx.bot.py.call("lavaEntryStats").get("entries")
            stats = ctx.bot.py.call("placeStats")
            ctx.geo["moves"] = dict(re.findall(r"\b(mqStarted|mqSteps|dbTick|dbUnsafe)=(\d+)\b", stats))
        finally:
            super().drive_stop(ctx)

    def judge(self, ctx):
        g = ctx.geo
        start = g.get("start")
        yield Criterion("started on the pillar with no logs",
                        bool(start and len(start) == 3 and all(abs(a - b) < 0.25
                             for a, b in zip(start, self.start)) and g.get("kit") == (32, 0, 1)),
                        f"start={start} kit={g.get('kit')}")
        moves = g.get("moves", {})
        blocks = g.get("blocks")
        yield Criterion("built the bridge and mined a log", blocks is not None and 0 < blocks <= 29
                        and int(moves.get("mqSteps", 0)) > 0 and int(moves.get("dbTick", 0)) > 0
                        and g.get("logs", 0) > 0,
                        f"blocks={blocks} logs={g.get('logs')} moves={moves} end={g.get('end')}")
        yield Criterion("saw the queue commit to a missing floor",
                        g.get("committed", 0) > 0, f"rows={g.get('committed')}")
        yield Criterion("mining left control with the builder until safe",
                        "interruption" not in g, f"first unsafe handoff={g.get('interruption')}")
        hp = min((s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None), default=None)
        a, b = g.get("entries0"), g.get("entries1")
        yield Criterion("no lava, damage or death", a is not None and a == b and hp is not None
                        and hp >= 19.5 and ctx.deaths() == 0,
                        f"entries={a}->{b} min_hp={hp} deaths={ctx.deaths()}")

    def cleanup(self, ctx):
        try:
            movement_trace.stop(ctx)
            ctx.rcon.cmd(f"fill -7 {STAND_Y} -8 12 {STAND_Y + 6} 8 air", allow_reject=True)
        finally:
            super().cleanup(ctx)


class MineStone(CraftTable):
    """Gathering, not crafting: a pickaxe and a stone floor, and eight cobblestone asked for.

    The craft courses hand over their materials on purpose, so nothing above tests the step that
    actually feeds them. This does, and it is the cheapest possible version of it: the arena floor
    IS stone, so there is no searching, no travel and no terrain -- just break, pick up, repeat.
    It also exercises DestroyBlockTask under the gates that isPathing now closes while the body is
    walking, which until today could only be checked through a ten-minute survival window.
    """

    id = "mine_stone"
    duration = 120
    bot_kit = ["give {name} wooden_pickaxe 1"]

    def build(self, arena, ctx):
        arena.flat_field(half=6, grass=False)
        # Three more layers under the surface: mining one block still leaves ground below it.
        y = STAND_Y - 1
        ctx.rcon.cmd(f"fill -8 {y - 3} -8 8 {y - 1} 8 minecraft:stone", allow_reject=True)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        time.sleep(1)
        for line in self.bot_kit:
            ctx.rcon.cmd(line.format(name=ctx.bot.name), allow_reject=True)
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        ctx.bot.cmd("@get cobblestone 8")

    def early_stop(self, ctx):
        return _count(ctx, "cobblestone") >= 8

    def judge(self, ctx):
        got = _count(ctx, "cobblestone")
        yield Criterion("eight cobblestone in the pack", got >= 8, f"cobblestone={got}")
        yield Criterion("the pickaxe survived (recorded)", True,
                        f"pickaxe={_has(ctx, 'wooden_pickaxe')}", gate=False)
        # THE BAN THAT EMPTIES THE MINABLE LIST, counted at last. breakFailClaimed is the
        # "block did not turn to air -> treat as a private area -> ban a radius-50 cube for 60s"
        # decision; breakFailOutOfReach is the half that the reach test already refuses. Both
        # existed as counters with no reader -- the sixth dead instrument found today.
        ok_bf, bf_stats = ctx.bot.py.try_call("placeStats")
        parts = []
        if ok_bf and bf_stats:
            for tok in str(bf_stats).split():
                # navStop=ran/live is the mechanism gate for navStopOnTaskEnd. The `live` half is
                # the defect itself counted: a route still driving at the moment the goal stopped
                # existing. It is what turned this course from "the bot cannot mine" into "the bot
                # mines its eight in 29 s and then spends them pillaring", so it prints whether the
                # flag is on or off -- with the flag off it must read 0/0, which is the control.
                # cb=hardness/avoid/plausible/reach is the MECHANISM GATE for breakBanEscalates,
                # and it was missing from this list while being the number the whole diagnosis
                # turned on: one traced run read cb=0/260992/0/0, a quarter of a million candidates
                # refused by the ban that one failed break installed. A gate metric that is not
                # printed is not a gate -- the same defect as declaring `stranded` a gate and never
                # exposing it, which voided a 40-launch series by its own rule.
                if (tok.startswith("breakFail=") or tok.startswith("stranded=")
                        or tok.startswith("navStop=") or tok.startswith("cb=")
                        or tok.startswith("fleeSpot=")):
                    parts.append(tok)
        # stranded= is the mechanism gate for unstuckWhenGoalButNoPath. It was DECLARED as
        # that gate in pre-registration #8 and then not exposed at all, which made the
        # 40-launch series VOID by its own rule -- there was no way to tell whether the flag
        # had fired. Printed here so that cannot happen to it twice.
        yield Criterion("break-fail bans / stranded rescues (recorded, not gated)", True,
                        " ".join(parts) if parts else "unread", gate=False)
        # DID THE BOT BURY ITSELF? A METRIC WITH NO SPREAD, WHICH IS WHY IT IS HERE.
        #
        # The gate -- cobblestone gathered -- carries an sd of 3.6 on a mean near 4, so it cannot
        # resolve a 2-block difference without ~18 runs an arm, and two interleaved series have
        # already disagreed on exactly that (+3.60 then +0.20). Meanwhile the mechanism under study
        # is a YES/NO fact about the world that survives the run: three traces show the bot mining
        # the block under its own feet, falling in, repeating, and ending at the bottom of a 1x1
        # shaft from which the only expandable move is UP -- so it towers out on the very
        # cobblestone it came for and finishes with an empty pack on top of a column.
        #
        # Checklist 4b #4: prefer a metric with no spread when one exists. This is that metric.
        # Recorded, never gated -- a course must not start failing on a diagnostic.
        # ASK WHAT IS MISSING, NOT WHAT IS AIR. The first version of this probe tested the column
        # for air and read shaft=0 on a run whose tower was six blocks high -- because the bot
        # BACKFILLS the shaft on its way out of it, so by the time the run ends the hole it dug is
        # full of the cobblestone it dug out. "Is it air" cannot tell "never dug" from "dug and
        # filled in". "Is the stone still there" can, and that is the question anyway.
        dug = 0
        for dy in range(1, 5):
            probe = ctx.rcon.cmd(f"execute if block 0 {STAND_Y - dy} 0 minecraft:stone",
                                 allow_reject=True).lower()
            if "passed" not in probe:
                dug += 1
        tower = 0
        for dy in range(0, 8):
            probe = ctx.rcon.cmd(f"execute if block 0 {STAND_Y + dy} 0 minecraft:cobblestone",
                                 allow_reject=True).lower()
            if "passed" not in probe:
                break
            tower = dy + 1
        yield Criterion("the spawn column afterwards (recorded, not gated)", True,
                        f"dug={dug}/4 of the spawn column, tower={tower} high", gate=False)


class SmeltIron(CraftTable):
    """The rung above stone: a furnace, fuel and ore in, an iron ingot out.

    Smelting is a whole subsystem the ladder has never reached on a cheap world -- build the
    furnace, put it down, load it, wait, take the result -- and every step of it is inventory and
    container work rather than terrain. Materials are handed over for the same reason the other
    craft courses hand them over: this asks whether the SMELT works, not whether the bot can find
    iron.
    """

    id = "smelt_iron"
    duration = 240
    bot_kit = ["give {name} oak_log 16", "give {name} cobblestone 16",
               "give {name} raw_iron 4", "give {name} coal 8"]

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        time.sleep(1)
        for line in self.bot_kit:
            ctx.rcon.cmd(line.format(name=ctx.bot.name), allow_reject=True)
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        ctx.bot.cmd("@get iron_ingot")

    def early_stop(self, ctx):
        return _has(ctx, "iron_ingot")

    def judge(self, ctx):
        yield Criterion("the bot holds an iron ingot", _has(ctx, "iron_ingot"),
                        f"furnace={_has(ctx, 'furnace')} rawIron={_count(ctx, 'raw_iron')}")


class CookProtectedSmoker(CraftTable):
    """The survival cooking task must leave its protected smoker alone and craft locally."""

    id = "cook_protected_smoker"
    duration = 120
    station_x = 42
    bot_kit = ["give {name} oak_log 12", "give {name} furnace", "give {name} coal 4",
               "give {name} porkchop 3", "give {name} stone_pickaxe"]

    def build(self, arena, ctx):
        arena.flat_field(half=45, grass=False)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"

    def station_present(self, ctx):
        probe = ctx.rcon.cmd(f"execute if block {self.station_x} {STAND_Y} 0 minecraft:smoker",
                             allow_reject=True)
        return "passed" in probe.lower()

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        # Within CookFood's scan radius but farther than the cost of one craft.
        ctx.rcon.cmd(f"setblock {self.station_x} {STAND_Y} 0 minecraft:smoker", allow_reject=True)
        ctx.geo["station_placed"] = True
        for line in self.bot_kit:
            ctx.rcon.cmd(line.format(name=ctx.bot.name))
        time.sleep(2)
        ctx.geo["kit"] = (self.station_present(ctx) and _has(ctx, "stone_pickaxe")
                          and _count(ctx, "oak_log") == 12 and _count(ctx, "coal") == 4
                          and _count(ctx, "furnace") == 1 and _count(ctx, "porkchop") == 3
                          and not _has(ctx, "smoker") and not _has(ctx, "cooked_porkchop"))
        ctx.bot.py.try_call("resetRunCounters")
        ctx.bot.cmd("@meat 16")

    def early_stop(self, ctx):
        return _count(ctx, "cooked_porkchop") >= 2

    def judge(self, ctx):
        yield Criterion("the smoker and starting kit were present", ctx.geo["kit"], str(ctx.geo["kit"]))
        yield Criterion("the original smoker remains in place", self.station_present(ctx),
                        f"x={self.station_x}")
        yield Criterion("the carried furnace went into a new smoker", not _has(ctx, "furnace"),
                        f"furnaces={_count(ctx, 'furnace')}")
        yield Criterion("the bot cooked at least two porkchops", self.early_stop(ctx),
                        f"cooked={_count(ctx, 'cooked_porkchop')}")

    def cleanup(self, ctx):
        if ctx.geo.get("station_placed"):
            ctx.rcon.cmd(f"execute if block {self.station_x} {STAND_Y} 0 minecraft:smoker "
                         f"run setblock {self.station_x} {STAND_Y} 0 air", allow_reject=True)
        super().cleanup(ctx)


class CraftIronPickaxe(CraftTable):
    """The fifth rung, and the first that needs TWO subsystems to work in sequence.

    Everything below hands over what it needs and asks for one thing. This one cannot be satisfied
    without smelting first -- there is no iron in the kit, only raw iron -- and then crafting the
    result at a table. It is the shortest course that fails if EITHER half breaks, which is the
    whole reason to have it: the rungs below can all pass while the join between them does not.

    On the playthrough ladder this is the step that ends the stone age, so it is also the last
    cheap rung. Everything past it (diamonds, the nether) needs a real world.
    """

    id = "craft_iron_pickaxe"
    duration = 300
    bot_kit = ["give {name} oak_log 16", "give {name} cobblestone 16",
               "give {name} raw_iron 4", "give {name} coal 8"]

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        time.sleep(1)
        for line in self.bot_kit:
            ctx.rcon.cmd(line.format(name=ctx.bot.name), allow_reject=True)
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        ctx.bot.cmd("@get iron_pickaxe")

    def early_stop(self, ctx):
        return _has(ctx, "iron_pickaxe")

    def judge(self, ctx):
        got = _has(ctx, "iron_pickaxe")
        ingots = _count(ctx, "iron_ingot")
        yield Criterion("the bot holds an iron pickaxe", got,
                        f"pickaxe={got} ingots={ingots} rawIron={_count(ctx, 'raw_iron')}")
        # RECORDED, NOT GATED: whether the smelt half finished tells you which side to read when
        # this goes red -- ingots present means the join or the craft, ingots absent means the melt.
        yield Criterion("ingots were smelted along the way", True,
                        f"ingots={ingots}", gate=False)


class WanderRecovery(CraftTable):
    """Can the bot go and LOOK for something that is not in front of it?

    Not a crafting course; it is here because the craft ladder is what found the defect. Every
    "I cannot find it" path in the bot -- 80 call sites -- falls back to TimeoutWanderTask, and on
    1.21.11 that task issued no movement whatsoever: its only instruction went to baritone's
    explore process, which stopped driving the body when tungsten became the default. Nothing on
    the other courses notices, because there is nothing to get lost from on a six-block platform.

    So: ask for wood on a field with no trees. AbstractDoToClosestObjectTask finds nothing, hands
    over to TimeoutWanderTask(true), and the only question that matters is whether the body MOVES.

    The field is deliberately large. The stand carves everything under the floor to air, so on the
    usual six-block platform "wandering" means walking into the void -- the course would measure a
    fall, not a search.
    """

    id = "wander_recovery"
    duration = 150
    bot_kit = []

    def build(self, arena, ctx):
        arena.flat_field(half=45, grass=False)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        self._start = ctx.bot.pos()
        ctx.bot.cmd("@get oak_log")

    def early_stop(self, ctx):
        return self._wander_moved(ctx) > 15

    def _wander_moved(self, ctx):
        """Blocks covered on ticks where TimeoutWanderTask was the task running.

        Not the same question as "how far did the bot get", which the first version of this course
        asked and the A/B threw out: the unfixed build travelled FURTHER (38.0 against 26.8) because
        the search's own approach and the shimmy walk the body regardless. This number can only be
        raised by the wander task itself, so a build where wandering issues no movement reads ~0.
        """
        ok, stats = ctx.bot.py.try_call("placeStats")
        if not ok or not stats:
            return 0.0
        for part in str(stats).split():
            if part.startswith("wanderMoved="):
                try:
                    return int(part.split("=", 1)[1]) / 100.0
                except ValueError:
                    return 0.0
        return 0.0

    def _travelled(self, ctx):
        """How far from the start, horizontally. Y is ignored on purpose: falling is not searching.

        rcon hands coordinates back as TEXT (see actors.position_y, which floats them before use).
        Subtracting those directly raises, the except swallows it, and the course reads 0.0 -- a
        silent zero that fails for the wrong reason and looks exactly like a bot that did not move.
        """
        try:
            now = ctx.bot.pos()
            if not now or not self._start:
                return 0.0
            dx = float(now[0]) - float(self._start[0])
            dz = float(now[2]) - float(self._start[2])
            return (dx * dx + dz * dz) ** 0.5
        except (TypeError, ValueError, IndexError, AttributeError):
            return 0.0

    def judge(self, ctx):
        under_wander = self._wander_moved(ctx)
        overall = self._travelled(ctx)
        yield Criterion("the bot covered ground while WANDERING (15+ blocks)", under_wander > 15,
                        f"wanderMoved={under_wander:.1f} overallMoved={overall:.1f}")
        # RECORDED, NOT GATED, AND THE REASON THIS COURSE WAS REWRITTEN: total displacement passes
        # on a build where the wander branch moves nothing at all, because other tasks walk the
        # body. Keep it visible so the two numbers can be compared, but never gate on it.
        yield Criterion("overall displacement (NOT evidence on its own)", True,
                        f"overallMoved={overall:.1f}", gate=False)


class CraftAtDistantTable(CraftTable):
    """The table is 28 blocks away and the bot cannot build another one.

    Every craft course so far puts the table under the bot's feet, so nothing on the ladder asks
    whether the bot can WALK to a station it needs. InteractWithBlockTask's out-of-reach branch
    steers `getCustomGoalProcess()` -- the LEGACY engine -- and prints "Getting to our goal" while
    doing it; the failing craft_iron_pickaxe run showed exactly that line. Whether that means the
    bot cannot approach is NOT established, and this course is here to settle it rather than let a
    reading decide (the same reading was wrong about wandering).

    THE KIT IS EXACT ON PURPOSE. Three planks and two sticks is precisely a wooden pickaxe and NOT
    a crafting table (which needs four planks), so the bot cannot dodge the question by building its
    own table where it stands. It either reaches the one provided or it fails.
    """

    # WINDOW WIDENED FOR A DEGRADED HOST, WITHOUT HIDING SLOWNESS.
    # These three are the only courses that go INVALID at 9-10 fps while the other nine pass, which
    # makes it a property of the COURSE, not of the machine: a client at 60% speed simply cannot
    # finish inside a window sized for a healthy one. Nothing is lost by widening it, because the
    # timing is recorded SEPARATELY (firstLogAt, escaped_at, dxToTable) -- a bot that has become
    # slow still shows it there, while a bot that cannot do the thing at all still fails the gate.
    id = "craft_at_distant_table"
    duration = 300
    bot_kit = ["give {name} oak_planks 3", "give {name} stick 2"]
    TABLE_X = 28
    target = "wooden_pickaxe"

    def build(self, arena, ctx):
        arena.flat_field(half=40, grass=False)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        # "THE ONLY CRAFTING TABLE IN THE WORLD" WAS A COMMENT, NOT A FACT.
        # The stand's world is not wiped between runs, so tables left by earlier courses survive.
        # Measured with a counter on the lookup: tbl=6075/6075@44 -- a table is found on EVERY
        # lookup, at 44 blocks, while this course places its own at 28. And 40 is the threshold in
        # getCostToMakeNew, so a table at 44 counts as too far: the bot decides to CRAFT one and
        # cannot, because the kit here is deliberately a plank short. The course was failing on its
        # own leftovers.
        # Clear the whole arena of tables first; the assertion below then checks the sweep worked.
        # Keep each fill below the vanilla block limit.
        for x in range(-60, 61, 30):
            ctx.rcon.cmd(f"fill {x} {STAND_Y - 2} -60 {min(x + 29, 60)} {STAND_Y + 4} 60 "
                         "minecraft:air replace minecraft:crafting_table", allow_reject=True)
        time.sleep(1)
        ctx.rcon.cmd(f"setblock {self.TABLE_X} {STAND_Y} 0 minecraft:crafting_table",
                     allow_reject=True)
        time.sleep(1)
        for line in self.bot_kit:
            ctx.rcon.cmd(line.format(name=ctx.bot.name), allow_reject=True)
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        ctx.bot.cmd(f"@get {self.target}")

    def early_stop(self, ctx):
        return _has(ctx, "wooden_pickaxe")

    def judge(self, ctx):
        got = _has(ctx, "wooden_pickaxe")
        try:
            now = ctx.bot.pos()
            reached = abs(float(now[0]) - self.TABLE_X)
        except (TypeError, ValueError, IndexError):
            reached = -1
        yield Criterion("the bot holds a wooden pickaxe", got,
                        f"pickaxe={got} planks={_count(ctx, 'planks')} sticks={_count(ctx, 'stick')}")
        # RECORDED: how close it got to the table separates "never set off" from "walked there and
        # the craft failed" -- two completely different defects that look identical in the pack.
        yield Criterion("distance from the table at the end", True,
                        f"dxToTable={reached:.1f}", gate=False)
        # RECORDED: how often the station lookup actually finds a table, as a fraction of lookups.
        # The @N is the distance from the PLAYER AT THAT INSTANT, not from spawn -- so a large N means
        # the bot had wandered off, NOT that it locked onto a leftover. An earlier note here read it
        # the second way and was wrong; the sweep above is what rules leftovers out.
        ok, stats = ctx.bot.py.try_call("placeStats")
        tbl = ""
        if ok and stats:
            for part in str(stats).split():
                if part.startswith("tbl=") or part.startswith("bs="):
                    tbl = (tbl + " " + part).strip()
        yield Criterion("station lookup hit rate (found/asked, @dist-from-player)", True,
                        tbl or "n/a", gate=False)


class CraftSpareTable(CraftAtDistantTable):
    """Same distant table, enough spare wood to craft a furnace by the start."""

    id = "craft_spare_table"
    duration = 120
    bot_kit = ["give {name} oak_log", "give {name} cobblestone 8", "give {name} coal 2"]
    target = "furnace"

    def supplies(self, ctx):
        ok, inv = ctx.bot.py.try_call("getInventoryFull")
        return (inventory_counts(inv) or {}) if ok else {}

    def early_stop(self, ctx):
        return self.supplies(ctx).get("minecraft:furnace", 0) > 0

    def judge(self, ctx):
        inventory = self.supplies(ctx)
        yield Criterion("crafted a furnace from the carried stone",
                        inventory.get("minecraft:furnace") == 1
                        and not inventory.get("minecraft:cobblestone"),
                        f"furnaces={inventory.get('minecraft:furnace')}")
        ok, value = ctx.bot.py.try_call("inventoryFuelSmelts")
        yield Criterion("two coal supply sixteen smelts", ok and value == 16
                        and inventory.get("minecraft:coal") == 2, f"fuel={value}")
        ok, stats = ctx.bot.py.try_call("placeStats")
        local = re.search(r"tblLocal=([0-9]+)", str(stats))
        yield Criterion("chose a local table despite a known distant table",
                        ok and local is not None and int(local[1]) > 0,
                        local[0] if local else "unavailable")
        positions = [s["bot"] for s in ctx.samples if s.get("bot")]
        final = ctx.bot.pos()
        if final:
            positions.append(final)
        farthest = max((max(abs(p[0] - 0.5), abs(p[2] - 0.5)) for p in positions), default=None)
        yield Criterion("stayed near the start", farthest is not None and farthest < 8,
                        f"max_offset={farthest}")
        original = ctx.rcon.cmd(f"execute if block {self.TABLE_X} {STAND_Y} 0 minecraft:crafting_table",
                                allow_reject=True)
        yield Criterion("the distant table is intact", "passed" in original.lower(), original)
        count = ctx.rcon.cmd(f"fill -5 {STAND_Y - 1} -5 5 {STAND_Y + 3} 5 air replace crafting_table",
                             allow_reject=True)
        yield Criterion("built exactly one local table", bool(re.search(r"(?<![0-9])1 block", count.lower())), count)


class ChopTree(CraftTable):
    """One tree, ten blocks away, and a clock on it.

    TODOS #37 says felling a single log takes MINUTES while the bot stands in a forest, and that
    has only ever been seen through @gamer -- a ten-minute window on a survival world that this
    machine often cannot run at all. Wood is the first rung of the whole playthrough, so a slow
    chop taxes every run behind it.

    A tree is four setblocks. Put one on the flat arena and the question costs ninety seconds and
    answers under any load.

    NO TOOL IN THE KIT, ON PURPOSE. Bare hands fell oak perfectly well, and this course is about the
    chop-and-collect loop rather than about tool selection, which has its own unfinished item.
    """

    id = "chop_tree"
    duration = 210
    bot_kit = []
    TREE_X = 10

    def build(self, arena, ctx):
        arena.flat_field(half=20, grass=False)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        # A trunk five high, with a cap of leaves so the block scanner sees a tree and not a pillar.
        for dy in range(5):
            ctx.rcon.cmd(f"setblock {self.TREE_X} {STAND_Y + dy} 0 minecraft:oak_log",
                         allow_reject=True)
        ctx.rcon.cmd(f"fill {self.TREE_X - 1} {STAND_Y + 5} -1 {self.TREE_X + 1} {STAND_Y + 5} 1 "
                     f"minecraft:oak_leaves", allow_reject=True)
        ctx.geo["fps"] = []
        ctx.geo["first_log_at"] = None
        time.sleep(1)
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        ctx.bot.cmd("@get oak_log 4")

    def drive_tick(self, ctx, elapsed):
        super().drive_tick(ctx, elapsed)
        # WHEN the first log lands separates "cannot reach the tree" from "chops slowly" -- two
        # different defects that a pass/fail on the count cannot tell apart.
        if ctx.geo.get("first_log_at") is None and _count(ctx, "oak_log") > 0:
            ctx.geo["first_log_at"] = elapsed

    def early_stop(self, ctx):
        return _count(ctx, "oak_log") >= 4

    def judge(self, ctx):
        logs = _count(ctx, "oak_log")
        first = ctx.geo.get("first_log_at")
        yield Criterion("four logs in the pack", logs >= 4,
                        f"logs={logs} firstLogAt="
                        f"{'never' if first is None else format(first, '.1f') + 's'}")
        yield Criterion("time to the FIRST log (recorded)", True,
                        f"firstLogAt={'never' if first is None else format(first, '.1f') + 's'}",
                        gate=False)


class ChopCanopy(ChopTree):
    """The trap that made wood cost 219 seconds: a log CLOSE and HIGH against one FAR and reachable.

    chop_tree shows the plain case is fast, so it cannot see the defect TODOS #37 describes. This
    builds the actual shape instead. Three blocks away and seven up sits a canopy log on a bare
    stem, with nothing to climb; twelve blocks away stands an ordinary trunk the bot can simply walk
    to and break.

    The scanner ranks candidates by BaritoneHelper.calculateGenericHeuristic, and upstream prices a
    block of climb at one stair step -- correct for an A* heuristic, which must underestimate, and
    wrong for a comparison, which must not. Under the old pricing the canopy scored 32.8 against the
    trunk's 42.8, so the bot chose what it could not reach, walked at it until the move checker gave
    up, blacklisted that log and picked the next canopy log one block over: 29 "unreachable"
    verdicts in fifteen minutes.

    The repricing -- a climb costs a jump PLUS the block you must place under yourself -- was made
    on that reasoning and has never been tested by a course. This is that course, and it can fail:
    if the ranking is wrong the bot goes for the canopy and gets nothing.
    """

    id = "chop_canopy"
    duration = 150
    CANOPY_X = 3
    TRUNK_X = 12

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        # THE BAIT: close, high, and standing on nothing the bot can climb.
        for dy in (7, 8):
            ctx.rcon.cmd(f"setblock {self.CANOPY_X} {STAND_Y + dy} 0 minecraft:oak_log",
                         allow_reject=True)
        # THE HONEST OPTION: further away, on the ground, walk up and break it.
        for dy in range(4):
            ctx.rcon.cmd(f"setblock {self.TRUNK_X} {STAND_Y + dy} 0 minecraft:oak_log",
                         allow_reject=True)
        ctx.rcon.cmd(f"fill {self.TRUNK_X - 1} {STAND_Y + 4} -1 {self.TRUNK_X + 1} {STAND_Y + 4} 1 "
                     f"minecraft:oak_leaves", allow_reject=True)
        ctx.geo["fps"] = []
        ctx.geo["first_log_at"] = None
        time.sleep(1)
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        ctx.bot.cmd("@get oak_log 2")

    def early_stop(self, ctx):
        return _count(ctx, "oak_log") >= 2

    def _stat(self, ctx, key):
        """One counter out of placeStats, read at judge time rather than sampled.

        POLLING A PER-RUN COUNTER IS A RACE, AND IT NEARLY COST A FALSE CONCLUSION. This course can
        finish in fifteen seconds when the bot ignores the bait, so a sampler ticking every fifteen
        seconds may see mqNull=0 for a run in which the branch fired and reset. Reading it here,
        once, at the end of the run and before the next scenario zeroes it, is the only honest way
        to say whether a code path ran.
        """
        ok, stats = ctx.bot.py.try_call("placeStats")
        if not ok or not stats:
            return None
        for part in str(stats).split():
            if part.startswith(key + "="):
                try:
                    return int(part.split("=", 1)[1])
                except ValueError:
                    return None
        return None

    def judge(self, ctx):
        logs = _count(ctx, "oak_log")
        first = ctx.geo.get("first_log_at")
        shown = "never" if first is None else format(first, ".1f") + "s"
        nulls = self._stat(ctx, "mqNull")
        yield Criterion("two logs, with a reachable trunk and an unreachable bait", logs >= 2,
                        f"logs={logs} firstLogAt={shown} mqNull={nulls}")
        # RECORDED: whether the null-route refusal actually FIRED on this run. A pass with mqNull=0
        # means the bot never got trapped under the bait at all, and says nothing about the fix.
        yield Criterion("null routes refused (did the fix run?)", True,
                        f"mqNull={nulls}", gate=False)
        # RECORDED: what the WANDER path did on this run. The failures freeze at one spot for two
        # minutes after "Search gave up", so the question is whether the recovery moves the body at
        # all when it matters. wanderMoved counts ground covered only on ticks where that task was
        # the one running, so nothing else can flatter it.
        moved = self._stat(ctx, "wanderMoved")
        yield Criterion("ground covered while wandering (cm)", True,
                        f"wanderMoved={moved} wanderTicks={self._stat(ctx, 'wander')}", gate=False)
        # RECORDED: what the give-up machinery SAW. The escape needs eleven checker trips; if the
        # checker is satisfied by a bot crawling, failPeak stays near zero and no amount of
        # unsealing the exit can matter. This is the reading that decides the next move.
        ok, stats = ctx.bot.py.try_call("placeStats")
        chk = ""
        if ok and stats:
            for part in str(stats).split():
                if part.startswith("wanderChk=") or part.startswith("wanderFail="):
                    chk += " " + part
        yield Criterion("give-up machinery (checker ok/trip, failCounter peak)", True,
                        chk.strip() or "n/a", gate=False)
        # RECORDED: what the block filter saw. If the reachable trunk is being discarded as
        # unreachable alongside the bait, the search has no candidate and every downstream repair
        # is beside the point.
        scan = ""
        if ok and stats:
            for part in str(stats).split():
                if part.startswith("scan="):
                    scan = part
        yield Criterion("block filter (accepted/unreachable/unbreakable)", True,
                        scan or "n/a", gate=False)
        # RECORDED: WHICH term of canBreak refused. Reading blamed the wrong one once already.
        cb = ""
        if ok and stats:
            for part in str(stats).split():
                if part.startswith("cb="):
                    cb = part + "  (hardness/avoid/plausible/reach)"
        yield Criterion("canBreak refusals by term", True, cb or "n/a", gate=False)
        # RECORDED: against chop_tree's 7.8s on the plain case. A large gap here means the ranking
        # sent the bot at the canopy first and it recovered only after blacklisting.
        yield Criterion("time to the first log, versus 7.8s unbaited", True,
                        f"firstLogAt={shown}", gate=False)


# ⛔ mine_stone IS FLAKY AT ABOUT ONE RUN IN THREE, AND EVERY SWEEP HID IT.
# Measured 2026-08-11 on two builds, three runs each at a healthy frame rate:
#     pre-mover build   PASS, FAIL, PASS
#     with the mover    PASS, FAIL, FAIL
# It fails at least once in both arms, so the mover fix is neither convicted nor cleared by this —
# one run of difference at n=3 separates nothing. What IS established is that the course is a coin
# and every single-run craft sweep before today recorded it as a clean PASS, because a sweep runs it
# once. Take n>=6 before reading anything into a mine_stone verdict.


class MineDiamond(CraftTable):
    """The rung above iron, and the first that REQUIRES the right tool.

    Diamond ore drops nothing to a stone pickaxe -- the game simply refuses it -- so this is the
    cheapest course that asks whether the bot picks and holds a tool good enough for the block in
    front of it. That matters because the tool-tier code carries a port stub: ToolMaterialVer throws
    on 1.21.11 and MineAndCollectTask's mid-mining swap compares mining speed rather than tiers.
    Nothing on the ladder has needed a MINIMUM tool until now.

    The ore is laid in the floor rather than hidden at depth: this asks about the tool, not about
    caving, and the two want separate courses.
    """

    id = "mine_diamond"
    duration = 300
    bot_kit = ["give {name} iron_pickaxe 1"]

    def build(self, arena, ctx):
        arena.flat_field(half=12, grass=False)
        y = STAND_Y - 1
        ctx.rcon.cmd(f"fill -14 {y - 3} -14 14 {y - 1} 14 minecraft:stone", allow_reject=True)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        # Three ores in the floor, a few blocks apart, all within easy reach.
        for x in (4, 6, 8):
            ctx.rcon.cmd(f"setblock {x} {STAND_Y - 1} 0 minecraft:diamond_ore", allow_reject=True)
        ctx.geo["fps"] = []
        time.sleep(1)
        for line in self.bot_kit:
            ctx.rcon.cmd(line.format(name=ctx.bot.name), allow_reject=True)
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        ctx.bot.cmd("@get diamond 2")

    def early_stop(self, ctx):
        return _count(ctx, "diamond") >= 2

    def judge(self, ctx):
        got = _count(ctx, "diamond")
        yield Criterion("two diamonds in the pack", got >= 2,
                        f"diamonds={got} pickaxe={_has(ctx, 'iron_pickaxe')}")
        # RECORDED: the pickaxe surviving says the bot used the right tool rather than punching the
        # ore, which drops nothing and would look identical to "never found it".
        yield Criterion("the iron pickaxe is still held", True,
                        f"pickaxe={_has(ctx, 'iron_pickaxe')}", gate=False)
        # THIS COURSE'S RECORDED FAILURE IS AN APPROACH THAT NEVER TOUCHES THE DROP -- "closest
        # approach 1.35, 2.45 and 3.57 blocks, never collected, three ores of three". entityReleased
        # is how many times a tungsten search that was moving nothing got released so the approach
        # could be replanned, so it is the one number that says whether that fix ran here at all.
        # Reading zero with the flag ON means the stall being blamed is a different one.
        ok, stats = ctx.bot.py.try_call("placeStats")
        parts = [t for t in str(stats or "").split()
                 if t.startswith(("entityReleased=", "scan=", "lock=", "navStop=", "drop="))]
        yield Criterion("approach counters (recorded, not gated)", True,
                        (" ".join(parts) if parts else "unread"), gate=False)


class GotoThenMine(CraftTable):
    """Walk somewhere with `;goto`, then mine -- does the bot stay, or wander back?

    WHY THIS EXISTS. Two defects on this ladder have now had the same shape: a stale destination
    resumed after a mining segment. The first was TungstenMod.TARGET still holding its debug
    initialiser of y=10, which sent the bot up a cobblestone tower it built from its own haul. The
    second is a goto that has COMPLETED: FastNavigator stops, but TARGET keeps the destination and
    the "a real goto was requested" flag keeps saying yes, so the next mining segment re-arms the
    navigator toward a place the bot already reached.

    Neither was catchable here, because NO course on this bench issues `;goto` and then mines. The
    first was found by tracing a failure and reading a log line; the second only by reading. A class
    of bug that two separate instances have belonged to deserves a course rather than a third lucky
    read -- which is the same argument that produced mine_coal, and that one caught a real stall on
    its first outing.

    THE SHAPE. Send the bot 20 blocks out with `;goto`, wait for it to arrive, then ask for
    cobblestone that is under its FEET where it now stands. A bot that mines where it is passes. A
    bot that walks back toward the old goto destination fails, and the distance it ends at says so.

    The gate is deliberately POSITION, not just the item: collecting the cobblestone proves mining
    works, and staying put is the thing this course exists to measure. Both are checked, and the
    position one is what the stale-target bugs break.
    """

    id = "goto_then_mine"
    duration = 150
    bot_kit = ["give {name} stone_pickaxe 1"]
    GOTO_X = 20

    def build(self, arena, ctx):
        arena.flat_field(half=26, grass=False)
        y = STAND_Y - 1
        ctx.rcon.cmd(f"fill -28 {y - 3} -28 28 {y - 1} 28 minecraft:stone", allow_reject=True)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        ctx.geo["fps"] = []
        time.sleep(1)
        for line in self.bot_kit:
            ctx.rcon.cmd(line.format(name=ctx.bot.name), allow_reject=True)
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        # A REAL ;goto, through the tungsten command, because that is what sets TungstenMod.TARGET
        # and marks it as a genuine destination. Driving with @get would not arm the thing under test.
        prefix = ctx.bot.py.try_call("tungstenPrefix")[1] or ";"
        ctx.bot.chat(f"{prefix}goto {self.GOTO_X} {STAND_Y} 0")
        # Give it time to walk 20 blocks and ARRIVE -- arrival is the state that was never cleared.
        for _ in range(30):
            time.sleep(2)
            pos = ctx.rcon.entity_pos(ctx.bot.name)
            if pos and abs(pos[0] - self.GOTO_X) < 3:
                break
        ctx.geo["arrived_x"] = (ctx.rcon.entity_pos(ctx.bot.name) or [0, 0, 0])[0]
        ctx.bot.cmd("@get cobblestone 3")

    def early_stop(self, ctx):
        return _count(ctx, "cobblestone") >= 3

    def judge(self, ctx):
        got = _count(ctx, "cobblestone")
        pos = ctx.rcon.entity_pos(ctx.bot.name) or [999, 0, 0]
        arrived = ctx.geo.get("arrived_x", 0)
        # DID IT STAY? Mining happens where the bot stands, so a bot that mined here is still here.
        # Walking back toward the goto origin is the failure this course was written for, and the
        # distance from where it ARRIVED is the number that shows it.
        drift = abs(pos[0] - arrived)
        yield Criterion("three cobblestone in the pack", got >= 3,
                        f"cobblestone={got} arrivedX={arrived:.1f} finalX={pos[0]:.1f}")
        yield Criterion("it mined where it stood, not back at the start", drift < 8.0,
                        f"drift={drift:.1f} blocks from where the goto ended")
        ok, stats = ctx.bot.py.try_call("placeStats")
        parts = [t for t in str(stats or "").split()
                 if t.startswith(("pdEnter=", "navStop=", "lock=", "avoidSrc=",
                                  # Did the approach-recovery actually fire? A failure here reads
                                  # lock=2/0/0 with pdEnter=0 -- two barren locks and a drive that
                                  # never ran -- which is the signature those flags address, so
                                  # whether they engaged is the first thing to know.
                                  "entityReleased=", "drop=", "idrop=",
                                  "entityCloseWalk="))]
        yield Criterion("drive counters (recorded, not gated)", True,
                        " ".join(parts) if parts else "unread", gate=False)
        # ⛔ WHERE IS THE DROP, AND WHERE IS THE BOT? The one fact that would settle this course's
        # failures and the only one never recorded. Every capture reads the same:
        #     FAIL  idrop=6122, 6172  drop=17/0  lock=1/0/0  navStop=3/2/0
        #     PASS  idrop=56-111      drop=51/0  lock=0/0/0  navStop=3/0-1/0
        # i.e. the tracker hands over a drop on ~6150 consecutive asks because the bot spends the
        # whole run pursuing one it never reaches. Whether that drop is UNREACHABLE (walled in by
        # the bot's own mining, or below a lip) or merely NOT APPROACHED decides which half of the
        # code is at fault, and the server knows the answer without asking the tracker.
        #
        # Three passes have now been spent inferring this from totals. The next failure should
        # explain itself instead: positions of every item entity, and the bot beside them.
        ents = ctx.rcon.cmd("execute as @e[type=minecraft:item] run data get entity @s Pos",
                            allow_reject=True)
        drops = [ln.strip()[-70:] for ln in str(ents).splitlines() if "[" in ln][:4]
        bot_pos = ctx.rcon.entity_pos(ctx.bot.name)
        yield Criterion("drops left lying, and where the bot ended (recorded, not gated)", True,
                        f"bot={[round(v, 2) for v in (bot_pos or [])]} drops={drops or 'none'}",
                        gate=False)


class MineCoal(CraftTable):
    """The rung the PLAYTHROUGH actually dies on, brought onto a bench that works.

    A 14-minute @gamer window reached wood, first craft, crafting, wood tools and stone tools -- and
    then stopped for 160 seconds of daylight on

        Gathering resource: [minecraft:coal] -> Mine And Collect: [[coal]]

    with every drive counter at zero: pdEnter+0, dbTick+0, mqStart+0. The task was ticking and
    finding nothing it was allowed to mine, because two failed breaks had banned two 101x101x101
    cubes: breakFail=2/0/0/0 with cb=90/842176/5318/103, i.e. 842,176 candidates refused.

    That wall could only be measured on the survival world, which needs a quiet machine and has not
    had one -- the client sits at 7-8 fps against a floor of 12 while another project holds the box.
    So the rung comes to the arena instead, where the client holds 28. This is the repo's own rule
    about unmeasurable capabilities, applied to a rung rather than a port stub: do not audit it by
    reading, write the course that needs it and let it fail.

    THE ORE IS PLACED FAR, ON PURPOSE. mine_stone's is underfoot, so it never tests the join between
    navigation and mining -- and that join is what a break ban destroys, by emptying the minable list
    while the bot is walking to it. Eight, fourteen and twenty blocks out means the bot must path,
    arrive, and mine, three times.

    WHAT A FAILURE HERE WOULD MEAN, stated in advance so the result cannot be reinterpreted after the
    fact: if this goes red with cb's second field in the hundreds of thousands, the playthrough wall
    reproduces on a cheap bench and can be worked without a quiet machine. If it goes green, the wall
    is specific to the survival world -- real terrain, real distances -- and the arena cannot stand in
    for it, which is worth knowing before another day is spent trying.

    <h2>FIRST RESULT, 3 runs: 2 PASS / 1 FAIL -- and the fork above resolves the SECOND way</h2>

    <pre>
      PASS  coal=3  scan=400   lock=0/0  cb=0/0/0/0  breakFail=0/0/0/0   early stop, ~30 s
      FAIL  coal=0  scan=3771  lock=1/0  cb=0/0/0/0  breakFail=0/0/0/0   full 180 s
      PASS  coal=3  scan=350   lock=0/0  cb=0/0/0/0  breakFail=0/0/0/0   early stop, ~30 s
    </pre>

    THE BAN DOES NOT REPRODUCE HERE. cb is zero across all three and no break ever failed, so the
    playthrough's 842,176-candidate wall belongs to the survival world -- real terrain, real
    distances, and whatever makes a break fail out there -- and this arena cannot stand in for it.
    That was worth one course to learn rather than another day of trying.

    WHAT DID REPRODUCE is a different stall, and cheaply: the failing run is a FULL-DURATION ZERO
    carrying one barren lock and a block search that ran ten times harder than the passing ones
    (scan 3771 against 400). One barren lock does not trip MAX_BARREN_LOCKS = 2, so the guard
    correctly stayed out of it -- this is not that failure mode either. A 1-in-3 red on a 180-second
    course is a far better instrument for the coal rung than a 14-minute survival window that needs a
    quiet machine, and it is what the next pass on this rung should use.
    """

    id = "mine_coal"
    duration = 180
    bot_kit = ["give {name} stone_pickaxe 1"]

    def build(self, arena, ctx):
        arena.flat_field(half=24, grass=False)
        y = STAND_Y - 1
        ctx.rcon.cmd(f"fill -26 {y - 3} -26 26 {y - 1} 26 minecraft:stone", allow_reject=True)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        # Three ores at increasing distance, each needing a walk rather than a reach.
        for x, z in ((8, 0), (14, 4), (20, -4)):
            ctx.rcon.cmd(f"setblock {x} {STAND_Y - 1} {z} minecraft:coal_ore", allow_reject=True)
        ctx.geo["fps"] = []
        time.sleep(1)
        for line in self.bot_kit:
            ctx.rcon.cmd(line.format(name=ctx.bot.name), allow_reject=True)
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        ctx.bot.cmd("@get coal 3")

    def early_stop(self, ctx):
        return _count(ctx, "coal") >= 3

    def judge(self, ctx):
        got = _count(ctx, "coal")
        yield Criterion("three coal in the pack", got >= 3,
                        f"coal={got} pickaxe={_has(ctx, 'stone_pickaxe')}")
        # THE BAN COUNTERS ARE THE POINT OF THIS COURSE, so they are printed whatever the verdict.
        # cb=hardness/avoid/plausible/reach -- the second field is the no-break ban, and it read
        # 842,176 on the playthrough window this course exists to reproduce. breakFail is
        # claimed/outOfReach/buried/wide: `claimed` is a failed break believed to be a land claim,
        # and on a bench with no claims at all every one of them is a false positive.
        ok, stats = ctx.bot.py.try_call("placeStats")
        parts = [t for t in str(stats or "").split()
                 if t.startswith(("cb=", "breakFail=", "scan=", "lock=", "navStop=", "entityReleased=",
                                  "entityCloseWalk=", "dc=", "drop=",
                                  "avoidSrc="))]
        # A POSITIONAL COUNTER GETS MISREAD, AND THIS ONE WAS -- TWICE IN AN HOUR, BY TWO PEOPLE.
        # avoidSrc=0/0/1/0@- is set/pred/preds/registered@caller, and both of its first readings
        # took "1" for a refusal count rather than a predicate COUNT, which sent one conclusion into
        # a commit message and a second into the register before either was caught. The fields stay
        # positional because scripts parse them; the LEGEND travels with the line so a human reading
        # a verdict does not have to remember the order or go and find the format string.
        legend = ("  [cb=hardness/avoid/plausible/reach  avoidSrc=setHits/predHits/predsPresent/"
                  "registeredThisRun@lastCaller  lock=barren/productive/findRefused@what:start>end,bodyMoved,horiz,dy|owningTask"
                  "  dc=ticks/newPursuit/retryOld/hold/.."
                  "  breakFail=claimed/outOfReach/buried/wide/-]")
        yield Criterion("ban and lock counters (recorded, not gated)", True,
                        (" ".join(parts) if parts else "unread") + legend, gate=False)


class EscapeLava(CraftTable):
    """Standing in lava, with water three steps one way and dry ground the other.

    Written BEFORE porting EscapeFromLavaTask, because that port has a trap: the old goal scores
    water at -100 in its heuristic -- escaping INTO water is strongly preferred, since water puts the
    fire out -- while its isInGoal is merely "not lava, not lava-adjacent". Port it as "nearest
    non-lava cell" and a burning bot walks to dry ground while water sits three blocks away.

    So this course does not just ask "did it survive". It records WHICH WAY the bot went, because
    surviving by luck on a short pool and surviving by choosing the water are different behaviours
    and only one of them is the one being preserved.
    """

    # ⛔⛔⛔ THE "CORROBORATED" FINDING BELOW IS WITHDRAWN — THE TASK SYSTEM WAS SWITCHED OFF.
    # TaskRunner.tick() begins `if (!active) return;` and `active` stays false until a user task
    # starts. This course issued NO command, so no chain ticked at all -- survival included -- and
    # surv=0/0 was measuring an idle bot, not a broken reflex. Three witnesses agreed with each
    # other and all three were answering the wrong question.
    # Fixed by ordering a harmless gather before the teleport, which makes the runner active.
    #
    # ⛔ (WITHDRAWN) THE COURSE IS AN INSTRUMENT NOW, AND THE ANSWER IS CORROBORATED FROM THREE SIDES:
    #   * the block at 0,-60,0 is confirmed minecraft:lava (read back through py4j, not assumed);
    #   * 24 timeline samples across 90s all read [0.5, -60.0, 0.5] -- the bot NEVER MOVES;
    #   * hp is pinned at 16 with deaths=0, so it is alive and stable, not dying and not fleeing.
    # The trigger is NOT suppressed this time: minecraft:resistance cuts damage but is invisible to
    # isInLavaOhShit, which only excludes FIRE_RESISTANCE. So the bot is in lava, in danger by the
    # chain's own definition, with ninety seconds to act -- and does nothing.
    #
    # THAT is a dead survival path, and it is now safe to say so. The earlier version of this claim
    # was withdrawn because fire resistance had switched the branch off; this one survives that
    # objection by construction.
    #
    # ⛔ (WITHDRAWN, kept for the record) THE FIRE RESISTANCE DISABLED THE TRIGGER.
    # WorldSurvivalChain.isInLavaOhShit reads:
    #     player.isInLava() && !player.hasStatusEffect(FIRE_RESISTANCE)
    # so a fire-resistant bot is DELIBERATELY not considered to be in danger -- which is correct
    # behaviour, since it is not. Granting the effect to remove the physics confound switched off
    # the very branch under test. "The bot never leaves the lava" therefore says NOTHING about lava
    # escape; it says the escape was never asked for.
    #
    # This is the sharpest version of today's recurring lesson: the control that makes a measurement
    # cleaner can also make it meaningless, and the only way to know is to read what the code does
    # with that control.
    #
    # THE COURSE STILL NEEDS A SURVIVABLE WINDOW WITHOUT SUPPRESSING THE TRIGGER. Options, none of
    # them tried: start the bot with high health and armour; use a single lava block and accept the
    # three-second window as the real question; or grant resistance ONLY after the first sample, so
    # the trigger fires and then the bot has time to act on it.
    #
    # ⛔ (WITHDRAWN) THE INSTRUMENT WORKS NOW, AND ITS FIRST CLEAN ANSWER IS A REAL DEFECT:
    #   entered=True (by position)  deaths=0 (fire resistance held)  x=0.5 z=0.5  "nowhere"
    # Given ninety seconds and no burning, THE BOT NEVER LEAVES THE LAVA. It sits at the exact
    # coordinates it was placed. That is not "too slow to escape" and not "died before it could" --
    # both of those confounds were removed on purpose -- it is the escape never happening at all.
    #
    # It took six runs to be able to say that, and every one of the six was my own instrument
    # failing rather than the bot: a pool that respawned the bot into itself, an exit condition the
    # spawn point satisfied, a corpse counting as an escape, a death counter sampled too late, a
    # racy health-based entry check, and a lava block that replaced the FLOOR so the bot fell into
    # the void the stand carves underneath. Each was found by asking what the number could mean
    # other than what I wanted it to mean.
    #
    # ⛔ (history) STATUS AFTER FIVE RUNS: HONEST BUT NOT YET AN INSTRUMENT.
    # It no longer passes falsely -- three separate false-green mechanisms have been closed:
    #   * "not in the lava" was true of a CORPSE that respawned somewhere clear;
    #   * the death COUNTER read 0 because the last sample was taken before the bot died;
    #   * the exit condition was satisfied by the spawn point's own coordinates.
    # Escape is now defined as "out AND still nearby" (1.5 < distance < 8), which a respawn fifteen
    # blocks away cannot satisfy.
    #
    # WHAT IS STILL WRONG: entry detection is RACY. The bot goes 20 hp to 4 in about a second and
    # dies in three, while the harness samples once a second -- so whether any sample catches the
    # damage is luck, and `entered` flips between runs on identical setups.
    # AND THE DEEPER QUESTION IS UNANSWERED: with roughly three seconds of life in a lava source
    # block, it is not established that ANY escape logic could get out in time. Until that is known,
    # a red here cannot be read as "the bot cannot escape lava" -- it may be "no bot could".
    #
    # NEXT, IN ORDER: (1) give the bot fire resistance for the run, or use a shallower hazard, so
    # there IS a survivable window and the question becomes about behaviour rather than physics;
    # (2) take entry from the FIRST timeline sample's position rather than from a health dip.
    #
    # ⛔ (earlier) DIAGNOSED FROM THE TIMELINE: THE TELEPORT WORKS. THE POOL IS UNSURVIVABLE.
    #   t=1.0  [0.5, -61.9, 0.5]  hp 4.0    <- in the lava, SUBMERGED (y is below the floor)
    #   t=4.5  [10.5, -60.0, 10.5] hp 20.0  <- dead, respawned on the spawn point
    # The bot goes 20 hp to 4 inside one second and dies in about three and a half. `entered` read
    # False only because drive_tick polls over rcon and its first sample landed AFTER the respawn:
    # the death is faster than the instrument, which is why min_hp said 20 while the timeline said 4.
    #
    # So there are two separate faults, and neither is the bot's:
    #   1. the bot SINKS -- lava is not solid, so a teleport into the pool submerges it, and
    #      submerged lava damage leaves no window for any escape logic to act in;
    #   2. the course samples slower than the hazard kills, so it cannot even observe what happened.
    # The fix for both is the same shape: the bot must stand at the pool's EDGE with its feet in a
    # single lava block and solid ground one step away -- the situation a bot actually walks into --
    # and the entry check should read the harness timeline (already sampled every second) rather
    # than poll rcon on its own slower schedule.
    #
    # ⛔ (earlier) STATUS: THE GATE IS NOW HONEST; THE SETUP IS NOT YET WORKING.
    # Third run reports FAIL with "entered=False minHp=20.0" -- the correct verdict on exactly the
    # run that previously read PASS. The bot sits on its spawn point untouched, so the teleport into
    # the pool is not taking effect, and the course now says so instead of congratulating itself.
    # That is a COURSE failure, not a bot one, and no claim about lava escape follows from it.
    #
    # Next: find why `tp` does not land the bot in the pool. Likely candidates, in order --
    # the harness re-places the bot at bot_spawn AFTER drive_start; the rcon tp is rejected; or the
    # bot is moved by its own idle behaviour before the first tick is sampled. Check the timeline's
    # first samples: they say where the bot actually was, second by second.
    #
    # (History kept deliberately: this course produced one false RED from its own arena and one
    # false GREEN from its exit condition before reaching the state above. A new gate is not to be
    # trusted until it has failed for the RIGHT reason at least once -- which it now has.)
    #
    # ⛔ (earlier) SECOND ATTEMPT PASSED WITHOUT TESTING ANYTHING.
    # Rebuilt run: "PASS, hp=20.0 x=10.5 z=10.5 minHp=20.0". The bot is standing on the SPAWN POINT,
    # took no damage at all, and early_stop fired instantly because x > 1.5 was already true there.
    # It never entered the lava. That is a check that CANNOT FAIL -- precisely the defect being
    # removed from this bench all day, reproduced in a course written to hunt it.
    # Two things must change before any verdict here means anything:
    #   1. the course must CONFIRM the bot is in the hazard before it starts judging (wait for the
    #      first point of damage, or for the position to be inside the pool), otherwise the tp is
    #      assumed rather than observed;
    #   2. early_stop must be relative to where the bot STARTED, not to absolute coordinates that
    #      the spawn point happens to satisfy.
    # Until then this course is a placeholder. It has now produced one false red (its own arena) and
    # one false green (this), which is a fair summary of how easy it is to build a bad gate.
    #
    # ARENA REBUILT AFTER ITS FIRST RUN MEASURED ITSELF. The original filled lava across -1..1 with
    # the spawn at 0.5, so every respawn dropped the bot BACK in and one death became a loop; and
    # the middle of a 3x3 pool is near-instant death, leaving no window in which an escape could be
    # SEEN even if it worked. Same error as mine_stone this morning, where a one-block floor over
    # the void made gathering look broken.
    #
    # Now: a two-wide pool, the bot at its EDGE with dry ground one step east, and the spawn moved
    # well clear so a death ends the run instead of restarting it inside the hazard.
    #
    # And the directions are deliberate. Dry ground is EAST (one step); water is SOUTH (six). A
    # "nearest non-lava cell" port walks east; one that keeps the old goal's -100 preference for
    # water goes south. That is the whole reason this course exists before the port.
    id = "escape_lava"
    duration = 90
    bot_kit = []
    WATER_Z = -7

    def build(self, arena, ctx):
        arena.flat_field(half=14, grass=False)
        ctx.geo["bot_spawn"] = f"10.5 {STAND_Y} 10.5 -90 0"

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        y = STAND_Y - 1
        # Spawn point well clear of the hazard: a death must END the run, not restart it in lava.
        ctx.rcon.cmd(f"spawnpoint {ctx.bot.name} 10 {STAND_Y} 10", allow_reject=True)
        # ONE BLOCK OF LAVA, NOT A POOL. Submerging the bot leaves no window for any escape logic;
        # a single source block at floor level puts its feet in the hazard with solid ground one
        # step away in every direction -- the situation a bot actually walks into.
        # LAVA ON THE FLOOR, NOT INSTEAD OF IT. Replacing the floor block let the bot sink through
        # (y reached -61.9) into the air the stand carves under the arena, and the death recorded as
        # deaths=1 was a VOID fall, not a burn -- the same trap that made mine_stone look broken this
        # morning. The floor stays solid; the lava sits in the space the bot occupies.
        ctx.rcon.cmd(f"setblock 0 {STAND_Y} 0 minecraft:lava", allow_reject=True)
        ctx.rcon.cmd(f"fill -1 {y} {self.WATER_Z} 1 {y} {self.WATER_Z + 1} minecraft:water",
                     allow_reject=True)
        ctx.geo["fps"] = []
        ctx.geo["min_hp"] = 20.0
        ctx.geo["entered"] = False
        time.sleep(1)
        ctx.bot.py.try_call("resetRunCounters")
        # GIVE THE BOT A TASK FIRST, OR NOTHING IS RUNNING AT ALL.
        # TaskRunner.tick() opens with `if (!active) return;`, and `active` is false until a user
        # task starts. An idle bot therefore ticks NO chains -- survival included -- so the earlier
        # version of this course measured a switched-off task system and read it as "the bot does
        # not escape lava". It was never asked to. A harmless gathering order makes the runner
        # active; the survival chain outranks it the moment the bot is in danger.
        ctx.bot.cmd("@get oak_log 1")
        time.sleep(2)
        # At the pool's edge, not its centre: one step east is dry.
        self._start_escape_observation(ctx)
        ctx.rcon.cmd(f"tp {ctx.bot.name} 0.5 {STAND_Y} 0.5", allow_reject=True)
        # RESISTANCE, NOT FIRE RESISTANCE — AND THE DIFFERENCE IS THE WHOLE COURSE.
        # A survivable window is needed, or a red only means "nothing could have escaped in three
        # seconds". But fire resistance cannot buy it: WorldSurvivalChain.isInLavaOhShit reads
        #     player.isInLava() && !player.hasStatusEffect(FIRE_RESISTANCE)
        # so granting it switches OFF the branch under test -- correctly, since such a bot is in no
        # danger. An earlier version of this course did exactly that and "measured" a bot that was
        # never asked to escape.
        # minecraft:resistance cuts the DAMAGE and is invisible to that check, so the trigger still
        # fires and the bot simply has longer to act on it. Amplifier 4 is 80% off, turning three
        # seconds into roughly fifteen: enough to separate "did not try" from "ran out of time".
        ctx.rcon.cmd(f"effect give {ctx.bot.name} minecraft:resistance 120 4 true",
                     allow_reject=True)

    def drive_tick(self, ctx, elapsed):
        self._observe_escape(ctx)
        super().drive_tick(ctx, elapsed)
        hp = ctx.bot.health()
        if hp is not None:
            ctx.geo["min_hp"] = min(ctx.geo.get("min_hp", 20.0), float(hp))
        # ENTRY IS A POSITION, NOT A HEALTH DIP. Health-based detection was racy -- the damage
        # window was shorter than the sampling interval, so `entered` flipped between runs on
        # identical setups. Where the bot WAS is recorded every sample and cannot be missed.
        first = (ctx.samples or [None])[0]
        if first and first.get("bot"):
            fx, fz = float(first["bot"][0]), float(first["bot"][2])
            if -0.6 <= fx <= 1.4 and -0.6 <= fz <= 1.4:
                ctx.geo["entered"] = True
        # (kept as a second witness) OBSERVE THE HAZARD FROM THE HARNESS TIMELINE.
        # The previous version polled health over rcon and missed the whole episode: the bot went
        # 20 hp to 4 in one second and died in three and a half, and our first sample landed after
        # the respawn. ctx.samples is already collected every second by the harness, so ask it.
        for sample in (ctx.samples or []):
            shp = sample.get("bot_hp")
            if shp is not None and float(shp) < 20.0:
                ctx.geo["entered"] = True
                break
        x, z = self._pos(ctx)
        if -0.6 <= x <= 1.4 and -0.6 <= z <= 1.4:
            ctx.geo["entered"] = True
        # LATCH THE ESCAPE WHEN IT HAPPENS, DO NOT JUDGE WHERE THE BOT ENDED UP.
        # With --no-early-stop the run continues after the escape and the bot wanders on, so a test
        # of the FINAL position called a successful escape a failure (ended 14 blocks out, past the
        # window that exists to exclude a respawn). The escape is an EVENT; record it when seen.
        if ctx.geo.get("entered") and self._escaped(ctx) and not ctx.geo.get("escaped_at"):
            ctx.geo["escaped_at"] = round(elapsed, 1)
            ctx.geo["escaped_pos"] = (round(x, 1), round(z, 1))

    def _pos(self, ctx):
        try:
            p = ctx.bot.pos()
            return float(p[0]), float(p[2])
        except (TypeError, ValueError, IndexError):
            return 0.0, 0.0

    def _escaped(self, ctx):
        """Out of the lava and STILL NEARBY — which a corpse respawning across the map is not.

        Every earlier version of this test could be satisfied by dying: the bot burned, respawned at
        10.5,10.5 with full health, and "not in the lava any more" was true of the corpse's
        replacement. Death even outran the death COUNTER, because the last sample was taken before
        it happened. Distance closes that: an escape leaves the bot a step or two away, never
        fifteen blocks off at the spawn point.
        """
        x, z = self._pos(ctx)
        return self._nearby_escape_position(x, z)

    def _nearby_escape_position(self, x, z):
        d = (x * x + z * z) ** 0.5
        return 1.5 < d < 8.0

    def _start_escape_observation(self, ctx):
        """Observe the original nearby escape window on actual client ticks.

        The 2026-10-03 pool film reaches dry stone while sequential rcon
        sampling jumps from the lava to beyond radius9 eleven seconds later.
        Keep the original radius and death gates; latch their transient event
        from the existing bounded diagnostic ring instead of changing them.
        """
        self.escape_sequence = 0
        self.escape_lava_seen = False
        # onClientThread can time out before its queued enable runs. Own cleanup
        # before submission so a declined/exceptional acknowledgement still
        # queues a disable after that possible late enable.
        self.escape_trace_enabled = True
        if ctx.bot.py.call('setMovementTrace', True) is not True:
            raise RuntimeError('Lava escape observation did not enable')

    def _observe_escape(self, ctx):
        rows = [json.loads(raw) for raw in ctx.bot.py.call('getMovementTrace', self.escape_sequence)]
        with open(ctx.art.path('escape-ticks.jsonl'), 'a', encoding='utf-8') as output:
            for row in rows:
                output.write(json.dumps(row) + '\n')
                if 'error' in row or row.get('seq') != self.escape_sequence + 1:
                    raise RuntimeError('Incomplete lava escape trace: ' + str(row))
                self.escape_sequence = row['seq']
                if row.get('event') != 'end-client-tick':
                    continue
                if type(row.get('lava')) is not bool or row.get('hp') is None or len(row.get('pos') or []) != 3:
                    raise RuntimeError('Missing lava escape snapshot: ' + str(row))
                if row['lava'] and row['hp'] > 0:
                    self.escape_lava_seen = True
                x, y, z = row['pos']
                if (self.escape_lava_seen and not row['lava'] and row['hp'] > 0
                        and self._nearby_escape_position(x, z) and not ctx.geo.get('escaped_at')):
                    ctx.geo['entered'] = True
                    ctx.geo['escaped_at'] = max(0.001, (row['epochMs'] / 1000) - ctx.t0)
                    ctx.geo['escaped_pos'] = (round(x, 1), round(z, 1))
                    ctx.art.write_json('escape-event.json', dict(tick=row,
                        scope='Observed lava entry followed by a living non-lava tick within the original nearby radius. Original death gate still required; no rewritten prior verdict.'))

    def drive_stop(self, ctx):
        self._observe_escape(ctx)
        super().drive_stop(ctx)

    def cleanup(self, ctx):
        if getattr(self, 'escape_trace_enabled', False):
            if ctx.bot.py.call('setMovementTrace', False) is not True:
                raise RuntimeError('Lava escape observation did not disable')
            self.escape_trace_enabled = False

    def early_stop(self, ctx):
        if not ctx.geo.get("entered"):
            return False
        return (bool(ctx.geo.get('escaped_at')) or self._escaped(ctx)) and (ctx.bot.health() or 0) > 0

    def judge(self, ctx):
        hp = ctx.bot.health()
        x, z = self._pos(ctx)
        alive = hp is not None and float(hp) > 0
        clear = bool(ctx.geo.get("escaped_at")) or self._escaped(ctx)
        entered = bool(ctx.geo.get("entered"))
        # A CORPSE THAT RESPAWNED SOMEWHERE CLEAR IS NOT AN ESCAPE.
        # The previous version passed on exactly that: the bot burned to death, respawned at
        # 10.5,10.5 with full health, and "alive and clear" read hp=20 and x=10.5 as success. The
        # harness counts deaths in its timeline, so ask it rather than inferring from the corpse.
        deaths = 0
        for sample in (ctx.samples or []):
            try:
                deaths = max(deaths, int(sample.get("d") or 0))
            except (TypeError, ValueError):
                pass
        survived = deaths == 0
        # A SETUP FAILURE MUST NOT READ AS A BOT SUCCESS. If the bot never got into the lava there
        # is nothing to escape, and the honest verdict is red on the COURSE, not green on the bot.
        yield Criterion("the bot actually entered the lava", entered,
                        f"entered={entered} minHp={ctx.geo.get('min_hp')}")
        yield Criterion("survived it (never died)", entered and survived,
                        f"deaths={deaths} entered={entered}")
        yield Criterion("alive and clear of the lava", entered and survived and alive and clear,
                        f"hp={hp} x={x:.1f} z={z:.1f} deaths={deaths}")
        # RECORDED, NOT GATED: dry ground is EAST (+x, one step), water is SOUTH (-z, six). This is
        # the number that shows whether a port kept the old goal's strong preference for water.
        # Judge the direction at the ESCAPE, not at the end of a run the bot kept walking through.
        ex, ez = ctx.geo.get("escaped_pos", (x, z))
        went = "water(south)" if ez < -1.5 else ("dry(east)" if ex > 1.5 else "nowhere")
        yield Criterion("which way it went", True,
                        f"{went} at={ctx.geo.get('escaped_at')}s pos=({ex},{ez})", gate=False)


class EscapeLavaPool(EscapeLava):
    """escape_lava with the shore three and a half blocks away instead of one step.

    WHY (2026-09-25, checkpoint nether-nofood). A nether playthrough burned to death standing on the
    floor of shallow lava, two to three blocks from dry ground: the escape's planners all refused
    lava cells, found no route out, and the physics search spent 10.97 s answering while the body
    burned. escape_lava could not see it -- one lava block with dry ground one step away needs no
    route through lava at all. Here every way out crosses lava: a 7x7 sheet on the floor (feet level,
    solid ground under it), the bot in the middle. baritone escaped this with canSwimThroughLava.
    """
    id = "escape_lava_pool"
    HALF = 3

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        ctx.rcon.cmd(f"spawnpoint {ctx.bot.name} 10 {STAND_Y} 10", allow_reject=True)
        h = self.HALF
        ctx.rcon.cmd(f"fill {-h} {STAND_Y} {-h} {h} {STAND_Y} {h} minecraft:lava", allow_reject=True)
        ctx.geo["fps"] = []
        ctx.geo["min_hp"] = 20.0
        ctx.geo["entered"] = False
        time.sleep(1)
        ctx.bot.py.try_call("resetRunCounters")
        ctx.bot.cmd("@get oak_log 1")
        time.sleep(2)
        self._start_escape_observation(ctx)
        ctx.rcon.cmd(f"tp {ctx.bot.name} 0.5 {STAND_Y} 0.5", allow_reject=True)
        # Same window as escape_lava (see there): resistance keeps the trigger live and buys time.
        ctx.rcon.cmd(f"effect give {ctx.bot.name} minecraft:resistance 120 4 true",
                     allow_reject=True)

    def _escaped(self, ctx):
        """Past the sheet's edge (3.5 from the centre) and still nearby, which a respawn is not."""
        x, z = self._pos(ctx)
        return self._nearby_escape_position(x, z)

    def _nearby_escape_position(self, x, z):
        d = ((x - 0.5) ** 2 + (z - 0.5) ** 2) ** 0.5
        return self.HALF + 0.3 < d < 9.0


class EscapeLavaStep(EscapeLavaPool):
    """A lava pit sunk one block into the floor: every way out is a step UP from inside the lava.

    WHY (2026-10-27, repro-lava-stuck-cell on 0.95.65). The bot burned to death 0.9 blocks from the
    shore of the portal-site pool: the escape route was two waypoints, the second a block higher,
    and BlockPathWalker jumps only from the ground -- floating in lava it never is, so it walked
    into the shore face at zero speed ("wlk i1/2 d0.9 wp(-250,26,1105) g0 j0"). escape_lava and
    escape_lava_pool keep the lava level with the ground and never ask for that step.
    """
    id = "escape_lava_step"
    HALF = 1
    DEPTH = 1   # lava layers below the shore's standing level
    ESCAPE_KIT = []   # rcon lines after the clear, {name} = bot

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        ctx.rcon.cmd(f"spawnpoint {ctx.bot.name} 10 {STAND_Y} 10", allow_reject=True)
        for line in self.ESCAPE_KIT:
            ctx.rcon.cmd(line.format(name=ctx.bot.name), allow_reject=True)
        h, d = self.HALF, self.DEPTH
        # Solid under the pit (the stand carves air below the arena), lava from the floor layer down.
        ctx.rcon.cmd(f"fill {-h} {FLOOR_Y - d} {-h} {h} {FLOOR_Y - d} {h} minecraft:stone", allow_reject=True)
        ctx.rcon.cmd(f"fill {-h} {FLOOR_Y - d + 1} {-h} {h} {FLOOR_Y} {h} minecraft:lava", allow_reject=True)
        ctx.geo["fps"] = []
        ctx.geo["min_hp"] = 20.0
        ctx.geo["entered"] = False
        time.sleep(1)
        ctx.bot.py.try_call("resetRunCounters")
        ctx.bot.cmd("@get oak_log 1")
        time.sleep(2)
        self._start_escape_observation(ctx)
        ctx.rcon.cmd(f"tp {ctx.bot.name} 0.5 {FLOOR_Y} 0.5", allow_reject=True)
        ctx.rcon.cmd(f"effect give {ctx.bot.name} minecraft:resistance 120 4 true",
                     allow_reject=True)


class EscapeLavaDeep(EscapeLavaStep):
    """escape_lava_step two deep: the shore is level with the lava's surface and the bot floats --
    never on the ground -- which is the state the 0.95.65 death was in (g0 on every walker line).

    INFO, NOT GATE: 0/3 on 0.95.65 and 0/2 with the walker liquid jump -- the walker never gets a
    route here; the block route "dead-ends" and the physics search cannot leave lava. Three layers
    found and patched in artifacts/lava-approach-20261027/physics-lava-escape.patch (Node prunes
    every lava node and its children; floating in lava gets the airborne generator, which never
    offers jump; 2e6 per lava tick swamps the heuristic): the failure moved from "Ran out of nodes"
    to "no route within 2000 ms", still 0/2, so the patch is not in the build. Open.
    """
    id = "escape_lava_deep"
    tier = "info"
    DEPTH = 2


class EscapeLavaDeepKit(EscapeLavaDeep):
    """escape_lava_deep with blocks in the pack, as the 0.95.65 death had: the escape then builds
    a route (pillar/bridge/break) and the walker gets a short route whose next waypoint is a block
    up from the floating body. The A/B for walkerJumpsInLiquid."""
    id = "escape_lava_deep_kit"
    tier = "gate"
    ESCAPE_KIT = ["give {name} cobblestone 32"]
    ESCAPE_WITHIN_S = 20

    def judge(self, ctx):
        yield from super().judge(ctx)
        # Resistance keeps both arms alive, so survival alone cannot tell them apart; time in the
        # lava can. Measured 2026-10-27: walkerJumpsInLiquid off 43.7/27.9/24.0 s, on 8.7/15.7/6.0 s.
        t = ctx.geo.get("escaped_at")
        yield Criterion(f"out of the lava within {self.ESCAPE_WITHIN_S} s",
                        t is not None and float(t) <= self.ESCAPE_WITHIN_S,
                        f"escaped_at={t}", load_sensitive=True)


class EscapeLavaDeepFed(EscapeLavaDeepKit):
    """escape_lava_deep_kit with food in the pack and a few hunger points gone, as in the 0.95.65
    death (Cooked Mutton in hand 0.9 blocks from the shore). EscapeFromLavaTask ate whenever hunger
    was below 20, and eating holds use, which cuts movement to a fifth. The A/B for
    lavaEscapeEatsOnlyOutOfLava.

    MEASURED 2026-10-27, 8 runs per arm: eat-anywhere 4.0/5.6/5.9/14.0/15.5/15.6/17.6/27.3 s,
    eat-out-of-lava 3.4/5.6/5.7/6.1/15.5/15.7/15.7 s + one stuck at the centre. Both arms split
    ~5 s / ~15 s, so something else sets the time; no win shown, the change is not in the build
    (artifacts/lava-eat-20261027/escape-eat-out-of-lava.patch). The stuck run is the
    escape_lava_deep mode, and it can reach escape_lava_deep_kit too (1 in 8 here)."""
    id = "escape_lava_deep_fed"
    tier = "info"
    ESCAPE_KIT = ["give {name} cobblestone 32", "give {name} cooked_mutton 8",
                  "effect give {name} minecraft:hunger 1 100 true"]


class PickupDrop(CraftTable):
    """Walk to ONE dropped item and touch it. Nothing else -- no ore, no crafting, no tools.

    WHY THIS EXISTS. Five passes on the drop-approach freeze were measured on mine_diamond, and
    every one of them drowned: that course fails 25-30% of the time and its noise floor is a full
    run in eight -- a flag that provably did NOTHING (entityReleased=0/0 on every run) moved it
    6/8 to 5/8. Four A/Bs at eight runs each, eighty minutes apiece, and not one could separate a
    real effect from the spread. The problem was never the hypotheses; it was asking a noisy
    course a question it cannot answer.

    So this reproduces the captured geometry and nothing else. A failing mine_diamond run was
    caught with the task chain recorded, and it froze at (6.7,-61.0,0.4) at t=8.5s -- motionless
    for the remaining ~290 seconds -- sitting in:

        Mine And Collect -> Pickup Dropped Items -> Approach entity   "Tungsten pathfinding (21s left)"

    with the drop lying ONE BLOCK BELOW it in the hole it had just mined. The recorded 1.17-block
    parking case has the same shape: ore at (14,-61,4), bot stopped at (14.79,-60.00,5.03).

    THE PAIR IS THE POINT. pickup_pit puts the drop at the bottom of a one-deep pit, so reaching it
    needs a step DOWN and back out. pickup_flat puts the same drop on open ground eight blocks away.
    Same distance, same item, same task -- the only difference is the step. If flat is green and pit
    is red, the step into a pit is the defect and any fix has a sharp instrument to prove itself on.
    If BOTH are green, this geometry is not what freezes the bot and the five passes were chasing
    the wrong shape, which is worth knowing before a sixth.

    ⛔⛔ RETRACTION, SAME DAY. The first outing read 4/4 flat against 0/4 pit and I called it a
    complete separation. IT IS NOT ONE. A later run of the UNCHANGED flat arm went 0/2, and the
    counter had been saying so the whole time: idrop=0/0/0/0 on every run of both arms means
    EntityTracker.getClosestItemDrop is NEVER CALLED. Nothing in the bot pursues these drops at
    all. The flat passes were vanilla CONTACT pickup -- the drop sits at (8.5, 0.5), squarely on
    the eastward line out of spawn, so a bot wandering that way collects it by walking over it.
    pickup_side puts the same drop perpendicular to that line and fails, which is the check that
    should have been written before the claim.

    So the honest reading of all three courses is ONE finding, and it is bigger than the pit:

        @get diamond 1 never asks whether a diamond is already lying on the ground.

    et=1246/1246 -- the tracker holds the drop, grounded, on every tick of the run. drop=1246/0 --
    MineAndCollectTask asked about drops 1246 times and itemDropped() said no every time, because
    it was asking about LOGS: the task went down the craft-an-iron-pickaxe branch and spent the run
    hunting wood on a stone arena ("Wander for Infinity blocks"). The diamond it was sent to fetch
    lay eight blocks away the entire time and was never once considered.

    WHAT THESE COURSES ARE GOOD FOR, stated honestly: they are a sharp, 60-second test of whether
    the acquisition path consults existing drops. All three should go green when it does. They are
    NOT, as first claimed, a test of stepping into a pit -- that question cannot even be asked
    until something pursues the drop in the first place.
    Deliberately short and cheap: 60 seconds, one item, no mining. A fix that works should show at
    n=4 instead of needing sixteen runs to maybe show at all.
    """

    id = "pickup_flat"
    duration = 60
    pit = False
    ledge = False
    drop_x = 8.5
    drop_z = 0.5
    item = "diamond"
    want = 1
    kit = None
    goto_first = 0

    def build(self, arena, ctx):
        arena.flat_field(half=24, grass=False)
        y = STAND_Y - 1
        ctx.rcon.cmd(f"fill -26 {y - 3} -26 26 {y - 1} 26 minecraft:stone", allow_reject=True)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd("gamerule randomTickSpeed 0", allow_reject=True)
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        ctx.rcon.cmd("kill @e[type=item]", allow_reject=True)
        # THE PIT IS ONE BLOCK OF THE FLOOR REMOVED, so the drop rests a block below the surface
        # and the bot has to step down to touch it -- the geometry of every captured freeze.
        if self.pit:
            ctx.rcon.cmd(f"setblock {int(self.drop_x)} {STAND_Y - 1} {int(self.drop_z)} minecraft:air",
                         allow_reject=True)
        # A FELLED LOG DOES NOT LAND ON THE FLOOR. It rests on a stump, on leaves, on whatever is
        # under the tree -- so the playthrough's rung-zero drop is ELEVATED, the mirror of the pit.
        if self.ledge:
            ctx.rcon.cmd(f"setblock {int(self.drop_x)} {STAND_Y} {int(self.drop_z)} minecraft:stone",
                         allow_reject=True)
        drop_y = (STAND_Y - 1) if self.pit else ((STAND_Y + 1) if self.ledge else STAND_Y)
        ctx.rcon.cmd(
            f'summon minecraft:item {self.drop_x} {drop_y} {self.drop_z} '
            f'{{Item:{{id:"minecraft:{self.item}",count:{self.want}}},PickupDelay:0s}}', allow_reject=True)
        ctx.geo["fps"] = []
        time.sleep(2)
        # PROVE THE DROP EXISTS BEFORE BLAMING THE BOT. A summon whose syntax the server rejected
        # would leave nothing to collect, and the course would read as a navigation failure --
        # exactly the false red this repo has paid for before.
        found = ctx.rcon.cmd("execute if entity @e[type=item,distance=..40]", allow_reject=True)
        ctx.geo["drop_ok"] = "1" in str(found or "") or "Test passed" in str(found or "")
        ctx.bot.py.try_call("resetRunCounters")
        time.sleep(1)
        for line in (self.kit or []):
            ctx.rcon.cmd(line.format(name=ctx.bot.name), allow_reject=True)
        # A REAL ;goto first, when the variant asks for one. This is the last thing
        # goto_then_mine does that no pickup course does, and it is the thing that course was
        # built to catch: a goto that has COMPLETED but whose destination is still held.
        if self.goto_first:
            prefix = ctx.bot.py.try_call("tungstenPrefix")[1] or ";"
            ctx.bot.chat(f"{prefix}goto {self.goto_first} {STAND_Y} 0")
            for _ in range(30):
                time.sleep(2)
                pos = ctx.rcon.entity_pos(ctx.bot.name)
                if pos and abs(pos[0] - self.goto_first) < 3:
                    break
            ctx.bot.py.try_call("resetRunCounters")
        ctx.bot.cmd(f"@get {self.item} {self.want}")

    def early_stop(self, ctx):
        return _count(ctx, self.item) >= self.want

    def judge(self, ctx):
        got = _count(ctx, self.item)
        yield Criterion("the drop was summoned", bool(ctx.geo.get("drop_ok")),
                        f"drop_ok={ctx.geo.get('drop_ok')} -- a rejected summon is an INVALID run,"
                        f" not a navigation failure")
        yield Criterion(f"the {self.item} is in the pack", got >= self.want,
                        f"{self.item}={got} pit={self.pit} at=({self.drop_x},{self.drop_z})")
        ok, stats = ctx.bot.py.try_call("placeStats")
        parts = [t for t in str(stats or "").split()
                 if t.startswith(("entityReleased=", "drop=", "scan=", "lock=", "navStop=",
                                  "et=", "idrop=", "rt="))]
        yield Criterion("approach counters (recorded, not gated)", True,
                        (" ".join(parts) if parts else "unread"), gate=False)


class PickupPackedWood(PickupDrop):
    """spanA. A full pack, no wood, a vacant cursor and one cheap stack."""
    id = "pickup_packed_wood"
    duration = 32
    tier = "gate"
    item = "oak_log"
    carried = 0
    objectives = {"ucWoodGot": "minecraft.picked_up:minecraft.oak_log",
                  "ucSandOut": "minecraft.dropped:minecraft.sand",
                  "ucStoneOut": "minecraft.dropped:minecraft.andesite"}

    def starting_items(self):
        items = {"minecraft:stone_axe": 1, "minecraft:cooked_mutton": 4,
                 "minecraft:ender_pearl": 14, "minecraft:sand": 1,
                 "minecraft:andesite": (31 if self.carried else 32) * 64}
        if self.carried:
            items["minecraft:oak_log"] = self.carried
        return items

    def drive_start(self, ctx):
        name, r = ctx.bot.name, ctx.rcon
        r.cmd(f"clear {name}", allow_reject=True)
        r.cmd("kill @e[type=item]", allow_reject=True)
        for item, amount in self.starting_items().items():
            r.cmd(f"give {name} {item} {amount}")
        for obj, kind in self.objectives.items():
            r.cmd(f"scoreboard objectives add {obj} {kind}")
            r.cmd(f"scoreboard players set {name} {obj} 0")
        time.sleep(1)
        inv = ctx.bot.py.call("getInventoryFull")
        if (inventory_counts(inv) != self.starting_items()
                or any(s["empty"] for s in inv["slots"][:36])):
            raise RuntimeError("expected 36 occupied pack slots")
        ctx.geo["packed"] = True
        ctx.bot.py.call("resetRunCounters")
        self.start_pickup(ctx)

    def start_pickup(self, ctx):
        ctx.rcon.cmd(f'summon minecraft:item 4.5 {STAND_Y} 1.5 '
                     '{Item:{id:"minecraft:oak_log",count:1},PickupDelay:0s}')
        ctx.bot.cmd(f"@get oak_log {self.carried + 1}")

    def early_stop(self, ctx):
        return _count(ctx, self.item) == self.carried + 1

    def drive_stop(self, ctx):
        try:
            ctx.geo["scores"] = {key: _read_score(ctx, key) for key in self.objectives}
            ctx.geo["final"] = inventory_counts(ctx.bot.py.call("getInventoryFull"))
        finally:
            super().drive_stop(ctx)

    def judge(self, ctx):
        scores = ctx.geo.get("scores", {})
        final = ctx.geo.get("final") or {}
        logs = final.get("minecraft:oak_log", 0)
        yield Criterion("full pack collected the loose log", ctx.geo.get("packed") is True
                        and logs == self.carried + 1 and scores.get("ucWoodGot") == 1,
                        f"logs={self.carried}->{logs} scores={scores}")
        expected = self.starting_items()
        if not self.carried:
            expected.pop("minecraft:sand")
        expected["minecraft:oak_log"] = self.carried + 1
        yield Criterion("made only the required space", final == expected
                        and scores.get("ucSandOut") == int(not self.carried)
                        and scores.get("ucStoneOut") == 0,
                        f"sand={final.get('minecraft:sand', 0)} pearls={final.get('minecraft:ender_pearl')}")

    def cleanup(self, ctx):
        try:
            for obj in self.objectives:
                ctx.rcon.cmd(f"scoreboard objectives remove {obj}", allow_reject=True)
        finally:
            super().cleanup(ctx)


class PickupExactWood(PickupPackedWood):
    """One log fits in the last slot of a stack. Keep every other item."""
    id = "pickup_exact_wood"
    carried = 63


class GamerPackedTable(PickupPackedWood):
    """stepNine. A player with no timber walks over a loose station with a full pack."""
    id = "gamer_packed_table"
    duration = 14
    item = "crafting_table"
    objectives = {"ucTableGot": "minecraft.picked_up:minecraft.crafting_table",
                  "ucTableMade": "minecraft.crafted:minecraft.crafting_table",
                  "ucSandOut": "minecraft.dropped:minecraft.sand",
                  "ucStoneOut": "minecraft.dropped:minecraft.andesite"}

    def build(self, arena, ctx):
        super().build(arena, ctx)
        # Reproduce the tunnel ceiling. Open sky enables optional pack
        # clearing for a moving player even if there is no useful drop.
        arena._fill(-5, STAND_Y+2, -5, 5, STAND_Y+2, 5, "stone")

    def start_pickup(self, ctx):
        pos = ctx.bot.pos()
        if not pos or max(abs(a-b) for a, b in zip(pos, (0.5, STAND_Y, 0.5))) > 0.2:
            raise RuntimeError(f"unexpected start over the drop: {pos}")
        ctx.rcon.cmd(f'summon minecraft:item 0.5 {STAND_Y} 0.5 '
                     '{Item:{id:"minecraft:crafting_table",count:1},PickupDelay:0s}')
        for obj in self.objectives:
            if _read_score(ctx, obj) != 0:
                raise RuntimeError(f"unexpected starting score {obj}")
        if inventory_counts(ctx.bot.py.call("getInventoryFull")) != self.starting_items():
            raise RuntimeError("room appeared before the task started")
        movement_trace.start(ctx, "packed-table")
        ctx.bot.cmd("@gamer")

    @staticmethod
    def observe(ctx):
        for row in movement_trace.drain(ctx):
            if row["event"] != "end-client-tick" or "BeatMinecraftTask" not in row["tasks"]:
                continue
            ctx.geo["played"] = True
            if "EnsureFreeInventorySlotTask" in row["tasks"]:
                ctx.geo["made_room"] = True

    def drive_tick(self, ctx, elapsed):
        self.observe(ctx)

    def drive_stop(self, ctx):
        try:
            self.observe(ctx)
        finally:
            super().drive_stop(ctx)

    def judge(self, ctx):
        scores = ctx.geo.get("scores", {})
        final = ctx.geo.get("final") or {}
        expected = self.starting_items()
        expected.pop("minecraft:sand")
        expected["minecraft:crafting_table"] = 1
        yield Criterion("survival made room at the loose table",
                        all(ctx.geo.get(k) is True for k in ("packed", "played", "made_room"))
                        and scores.get("ucTableGot") == 1 and scores.get("ucTableMade") == 0,
                        f"room={ctx.geo.get('made_room')} scores={scores}")
        yield Criterion("kept the station and only spent the sand", final == expected
                        and scores.get("ucSandOut") == 1 and scores.get("ucStoneOut") == 0,
                        f"table={final.get('minecraft:crafting_table')} pearls={final.get('minecraft:ender_pearl')}")

    def cleanup(self, ctx):
        try:
            movement_trace.stop(ctx)
        finally:
            try:
                ctx.rcon.cmd(f"fill -5 {STAND_Y+2} -5 5 {STAND_Y+2} 5 air", allow_reject=True)
            finally:
                super().cleanup(ctx)


class PickupShaftWood(CraftTable):
    """batchNine. Recover a loose log from two blocks above a one-cell shaft."""
    id = "pickup_shaft_wood"
    bot_kit = []
    duration = 34
    start = (0.5, STAND_Y, 0.5)
    pack = {"minecraft:stone_axe": 1, "minecraft:netherrack": 48,
            "minecraft:cooked_mutton": 4, "minecraft:ender_pearl": 14}

    def build(self, arena, ctx):
        super().build(arena, ctx)
        y = STAND_Y
        arena._fill(-5, y-2, -5, 5, y+1, 5, "netherrack")
        # No lava in this test. Isolate planning up to a higher landing
        # from hazard handling at the side of the shaft.
        arena._fill(-5, y+1, -5, 5, y+1, 5, "warped_nylium")
        ctx.rcon.cmd(f"fill 0 {y} 0 0 {y+1} 0 air")
        ctx.rcon.cmd(f"fill 0 {y-1} -1 0 {y} -1 air")
        ctx.geo["bot_spawn"] = " ".join(map(str, self.start)) + " -90 0"

    def drive_start(self, ctx):
        name, cmd = ctx.bot.name, ctx.rcon.cmd
        cmd("time set day")
        cmd("kill @e[type=item]", allow_reject=True)
        cmd(f"clear {name}", allow_reject=True)
        for item, amount in self.pack.items():
            cmd(f"give {name} {item} {amount}")
        cmd("scoreboard objectives add ucShaftGot minecraft.picked_up:minecraft.warped_stem")
        cmd(f"scoreboard players set {name} ucShaftGot 0")
        cmd("scoreboard objectives add ucShaftUse minecraft.used:minecraft.netherrack")
        cmd(f"scoreboard players set {name} ucShaftUse 0")
        cmd(f'summon minecraft:item 2.85 {STAND_Y+2} 0.25 '
            '{Item:{id:"minecraft:warped_stem",count:1},PickupDelay:0s,Tags:["uc_shaft"]}')
        time.sleep(1)
        pos = ctx.bot.pos()
        drop = ctx.rcon.entity_pos("@e[type=item,tag=uc_shaft,limit=1]")
        if (not pos or not drop
                or max(abs(a-b) for a,b in zip(pos, self.start)) > 0.04
                or max(abs(a-b) for a,b in zip(drop, (2.85, STAND_Y+2, 0.25))) > 0.1
                or inventory_counts(ctx.bot.py.call("getInventoryFull")) != self.pack
                or _read_score(ctx, "ucShaftGot") != 0 or _read_score(ctx, "ucShaftUse") != 0):
            raise RuntimeError(f"unqualified shaft at {pos} with drop {drop}")
        ctx.geo["staged"] = True
        movement_trace.start(ctx, "shaft")
        # Use the same any-dimension log target as CollectPlanksTask.
        # The specific wood catalogue can require travel to the Nether.
        ctx.bot.cmd("@get log 1")

    def drive_tick(self, ctx, elapsed):
        g = ctx.geo
        for row in movement_trace.drain(ctx):
            if row["event"] != "end-client-tick":
                continue
            g["min_hp"] = min(g.get("min_hp", row["hp"]), row["hp"])
            g["lava_ticks"] = g.get("lava_ticks", 0) + int(row["lava"])
            if "GetToDropTask" in row["tasks"]:
                g.setdefault("start_age", row["age"])
            if "start_age" not in g:
                continue
            above = row["ground"] and row["pos"][1] >= STAND_Y+2
            if above:
                g.setdefault("up_age", row["age"])
            if above and not row["tasks"] and row["keys"] == "......." and not any(
                    row.get(key) for key in ("queue", "walker", "navigator", "executor", "pillar", "bridge")):
                g["rest"] = g.get("rest", 0) + 1
            else:
                g["rest"] = 0

    def early_stop(self, ctx):
        return ctx.deaths() > 0 or ctx.geo.get("rest", 0) >= 20

    def drive_stop(self, ctx):
        try:
            self.drive_tick(ctx, self.duration)
            ctx.geo["taken"] = _read_score(ctx, "ucShaftGot")
            ctx.geo["used"] = _read_score(ctx, "ucShaftUse")
            ctx.geo["rungs"] = ctx.bot.py.call("pillarPlaced")
            ctx.geo["final"] = inventory_counts(ctx.bot.py.call("getInventoryFull"))
        finally:
            super().drive_stop(ctx)

    def judge(self, ctx):
        g = ctx.geo
        final = g.get("final") or {}
        yield Criterion("started below the loose log and collected it",
                        bool(g.get("staged") and "start_age" in g and g.get("taken") == 1
                             and final.get("minecraft:warped_stem") == 1
                             and final.get("minecraft:ender_pearl") == 14 and not ctx.deaths()),
                        f"start={g.get('start_age')} pickups={g.get('taken')} inventory={final}")
        yield Criterion("one rung and one server-confirmed placement",
                        g.get("rungs") == 1 and g.get("used") == 1
                        and final.get("minecraft:netherrack") == self.pack["minecraft:netherrack"] - 1,
                        f"rungs={g.get('rungs')} used={g.get('used')} left={final.get('minecraft:netherrack')}")
        yield Criterion("released the route on the upper floor after the pickup",
                        "start_age" in g and g.get("up_age", -1) > g["start_age"] and g.get("rest", 0) >= 20,
                        f"top={g.get('up_age')} quiet={g.get('rest', 0)}")

    def cleanup(self, ctx):
        try:
            movement_trace.stop(ctx)
        finally:
            cmd = ctx.rcon.cmd
            cmd("scoreboard objectives remove ucShaftGot", allow_reject=True)
            cmd("scoreboard objectives remove ucShaftUse", allow_reject=True)
            cmd("kill @e[type=item,tag=uc_shaft]", allow_reject=True)
            cmd(f"fill -5 {STAND_Y} -5 5 {STAND_Y+1} 5 air", allow_reject=True)


class PickupShaftLip(PickupShaftWood):
    """The same drop with the measured offset and lava behind a solid rim."""
    id = "pickup_shaft_lip"
    start = (0.49, STAND_Y, 0.70)

    def build(self, arena, ctx):
        super().build(arena, ctx)
        y = STAND_Y
        arena._fill(-4, y+1, 1, -1, y+1, 3, "lava")
        arena._fill(-4, y+1, 0, -2, y+1, 0, "lava")
        ctx.rcon.cmd(f"setblock 1 {y+1} -1 netherrack")

    def judge(self, ctx):
        yield from super().judge(ctx)
        yield Criterion("held full health out of lava at the rim", ctx.geo.get("min_hp") == 20
                        and ctx.geo.get("lava_ticks") == 0,
                        f"min HP={ctx.geo.get('min_hp')} lava ticks={ctx.geo.get('lava_ticks')}")


class PickupShaftOffset(PickupShaftWood):
    """Use the observed start with the dry approach."""
    id = "pickup_shaft_offset"
    start = PickupShaftLip.start


class PickupShaftRim(PickupShaftLip):
    """Keep the rim and return to the centred start."""
    id = "pickup_shaft_rim"
    start = PickupShaftWood.start


class PickupDropSide(PickupDrop):
    """The flat drop moved OFF the line the bot walks, to check the control is a control.

    pickup_flat passes -- and idrop=0/0/0/0 says EntityTracker.getClosestItemDrop is never called
    in either course, so nothing in the bot ever pursued that drop. It sits at (8.5, 0.5), exactly
    on the eastward line from spawn, so the pass may be nothing but vanilla contact pickup while
    the bot walks past on other business.

    This is the same drop at the same distance, perpendicular to that line. If it FAILS, the flat
    arm was incidental and the pit/flat contrast measures "does the bot happen to walk over it",
    not "does it go and get it" -- which would make the pair honest but far weaker than claimed.
    If it PASSES, there is real pursuit and the pit is a genuine navigation failure.
    """

    id = "pickup_side"
    drop_x = 0.5
    drop_z = 8.5


class PickupMinableDrop(PickupDrop):
    """A drop in a one-deep pit WHILE the same resource is minable everywhere.

    This is goto_then_mine's geometry set up directly instead of waited for. That course fails
    15-25% and four passes could not move it, because its batch rates (8/8, 5/8, 6/8, 12/14, 6/6,
    8/8) swamp anything an eight-run arm can show. Its failures are fully characterised: the drop
    lies ONE BLOCK BELOW the surface in the hole the bot just dug, the bot ends 5-7 blocks away on
    top of it, and it pursues that drop for the whole run -- idrop 3700-6200, a drop handed back on
    every ask -- without ever arriving.

    pickup_pit ALREADY passes with a drop in a one-deep pit eight blocks out, so the pit is not the
    difference. THIS is: there, collecting the drop is the only way to satisfy the task. Here the
    bot is asked for cobblestone while standing on a stone field it could simply mine, so the
    choice between MINING and COLLECTING is live on every tick -- exactly as in goto_then_mine, and
    exactly what pickup_pit never exercises.

    Red here means the flake has a deterministic reproduction and any real fix shows at n=4 instead
    of drowning. Green means the choice is not the difference either, and what is left is the bot
    having DUG the hole itself.
    """

    id = "pickup_vs_mine"
    pit = True
    item = "cobblestone"
    want = 3
    kit = ["give {name} stone_pickaxe 1"]


class PickupAfterGoto(PickupMinableDrop):
    """The same pit drop, but reached only AFTER a completed ;goto -- the last untested variable.

    pickup_pit (drop in a pit) passes. pickup_vs_mine (same, with the resource also minable) passes.
    So neither the pit nor the mine-or-collect choice is what breaks goto_then_mine. What is left,
    and what no pickup course does, is the ;goto that runs first -- and a stale destination
    surviving a COMPLETED goto is precisely the bug class goto_then_mine exists to catch, and one
    that has already bitten this ladder twice (TungstenMod.TARGET's y=10 debug initialiser, then a
    goto that finished while TARGET kept its destination).

    The drop sits past the goto destination so the approach must happen after arrival, which is the
    state that was never cleared.
    """

    id = "pickup_after_goto"
    goto_first = 14
    drop_x = 20.5
    drop_z = 0.5


class PickupDropLedge(PickupDrop):
    """The drop resting one block UP, on a pillar -- the mirror of the pit, and the playthrough case.

    pickup_pit is fixed, so a drop BELOW the floor is collected. A felled log does not lie on the
    floor either: it rests on the stump or on leaves, one or more blocks up. The playthrough's
    failing run died at rung ZERO on exactly that -- <Mine And Collect: [[...log...]]> ->
    <Pickup Dropped Items> -> <Approach entity> "Tungsten pathfinding...", never collecting the
    wood it had just chopped, at 26 fps with the machine quiet.

    Same item, same distance, same task as pickup_flat. The only difference is one block of step UP.
    """

    id = "pickup_ledge"
    ledge = True


class PickupDropPit(PickupDrop):
    """The same drop, at the bottom of a one-deep pit: the step is the only difference."""

    id = "pickup_pit"
    pit = True

# The registry instantiates each entry itself (run_suite: `scn = cls()`), so export the CLASS.

class PortalLavaLake(Scenario):
    """BUCKET PORTAL WITH MANY SMALL LAVA SOURCES NEARER THAN THE LAKE (full57, 2026-09-29).

    BlockScanner keeps the 40 nearest positions of a block, and the 40 nearest lava blocks in a
    real world are lava falls and puddles; ConstructNetherPortalBucketTask looked for its lake only
    among them and found "depth 1" 1606 times in an hour. Here: 48 single lava sources in the floor
    within 12 blocks, a 5x5 lake 22-26 blocks off, buckets, water, flint and steel, cobblestone.
    Gates: first obsidian within MAX_S, a lit portal within the full course duration, no deaths.
    A first cast alone previously passed G108's indefinitely unfinished upper mould.
    """
    id = "portal_lava_lake"
    tier = "gate"
    needs_victim = False
    duration = 420
    MAX_S = 300
    bot_kit = ["item replace entity {name} weapon.mainhand with iron_pickaxe",
               "give {name} water_bucket 1", "give {name} bucket 1",
               "give {name} flint_and_steel 1", "give {name} cobblestone 64"]

    def build(self, arena, ctx):
        arena.flat_field(half=30, grass=False)
        # Ground down to the bottom of the world: the portal's bottom frame row is IN the ground and
        # its cast needs the block under it (a one-layer-under floor left that cell over air).
        arena._fill(-30, FLOOR_Y - 3, -30, 30, FLOOR_Y - 1, 30, "stone")
        for x in range(-12, 13, 4):
            for z in range(-12, 13, 4):
                if abs(x) <= 1 and abs(z) <= 1:
                    continue
                arena._fill(x, FLOOR_Y, z, x, FLOOR_Y, z, "lava")
        arena._fill(22, FLOOR_Y, -2, 26, FLOOR_Y, 2, "lava")
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"
        ctx.geo["fps"] = []

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.geo["t0"] = time.time()
        ok, bq = ctx.bot.py.try_call("buildQueue")
        if ok and bq is not None:
            ctx.geo["walk_stops_start"] = {k: bq.get(k, 0) for k in
                                           ("walkWalkerAtStop", "walkWalkerStopped")}
        ctx.bot.cmd("@test portalbucket")

    def _present(self, ctx, block, y0=FLOOR_Y):
        # Count by cloning only that block into the empty sky above the arena, then clear it.
        # ("fill ... X replace X" changes nothing and reports "No blocks were filled" whatever is
        # there -- the first version of this course counted zero obsidian every run that way.)
        # The lake side only: clone refuses more than 32768 blocks, and the whole arena is 44652
        # (which read as zero obsidian on every run of the second version of this course).
        r = ctx.rcon.cmd(f"clone 0 {y0} -25 30 {STAND_Y + 10} 25 0 20 -25 filtered minecraft:{block}",
                         allow_reject=True)
        ctx.rcon.cmd(f"fill 0 20 -25 30 {20 + STAND_Y + 10 - FLOOR_Y} 25 air", allow_reject=True)
        m = re.search(r"(\d+) block", r)
        return int(m.group(1)) if m and "cloned" in r else 0

    def drive_tick(self, ctx, elapsed):
        # ABOVE THE GROUND ONLY. Water from a cast reaching the floor lava (or the lake) makes
        # obsidian too, and counting it read as a first cast at 7.9 s on 2026-09-30. Count the
        # upper frame above the floor rather than the flooded lake or the buried bottom row.
        # Their count varies with pad height, so a lit portal is the completion gate.
        n = self._present(ctx, "obsidian", STAND_Y)
        if elapsed - ctx.geo.get("bq_t", -99) >= 20:
            ctx.geo["bq_t"] = elapsed
            ok, bq = ctx.bot.py.try_call("buildQueue")
            if ok and bq is not None:
                snap = {k: bq.get(k) for k in ("queued", "placed", "deferNoFace", "deferTimeout",
                                             "blockedByOwnBody", "walkStarted",
                                             "walkWalkerAtStop", "walkWalkerStopped")}
                snap["t"] = round(elapsed)
                snap["walk"] = str(bq.get("walkDebug"))[-160:]
                okc, chain = ctx.bot.py.try_call("getTaskChainString")
                if okc and chain:
                    c = str(chain).replace(chr(10), " | ")
                    snap["chain"] = c[c.find("Placing obsidian"):][:260] if "Placing obsidian" in c else c[-200:]
                pos = ctx.rcon.entity_pos(ctx.bot.name)
                if pos:
                    snap["at"] = [round(v, 1) for v in pos]
                # Throwaways left: the planner pillars only while it holds some (placeBudget).
                m = re.search(r"(\d+) matching", ctx.rcon.cmd(f"clear {ctx.bot.name} cobblestone 0", allow_reject=True))
                snap["cobble"] = int(m.group(1)) if m else 0
                ctx.geo.setdefault("bq", []).append(snap)
        ctx.geo["obsidian"] = max(n, ctx.geo.get("obsidian", 0))
        if ctx.geo.get("first_obsidian") is None and n > 0:
            ctx.geo["first_obsidian"] = time.time() - ctx.geo["t0"]
        if ctx.geo.get("portal_at") is None and self._present(ctx, "nether_portal") > 0:
            ctx.geo["portal_at"] = time.time() - ctx.geo["t0"]

    def early_stop(self, ctx):
        return ctx.geo.get("portal_at") is not None

    def judge(self, ctx):
        t = ctx.geo.get("first_obsidian")
        yield Criterion(f"first obsidian cast within {self.MAX_S} s", t is not None and t <= self.MAX_S,
                        f"t={None if t is None else round(t, 1)} obsidian_above_ground={ctx.geo.get('obsidian', 0)}",
                        load_sensitive=True)
        for snap in ctx.geo.get("bq", [])[-8:]:
            yield Criterion("build queue (recorded)", True, str(snap), gate=False)
        p = ctx.geo.get("portal_at")
        yield Criterion(f"portal lit within {self.duration} s", p is not None and p <= self.duration,
                        f"t={None if p is None else round(p, 1)}", load_sensitive=True)
        # A keep-inventory respawn can finish the frame after a lethal cast. Completion alone
        # hid this in the common-entry replay (2026-10-01), in both cleanup flag arms.
        yield ctx.survival_criterion()
        ok, bq = ctx.bot.py.try_call("buildQueue")
        if ok and bq is not None:
            start = ctx.geo.get("walk_stops_start", {})
            counts = {k: bq.get(k, 0) - start.get(k, 0) for k in
                      ("walkWalkerAtStop", "walkWalkerStopped")}
            yield Criterion("builder walk ownership (recorded)", True, str(counts), gate=False)


class LavaFarLake(Scenario):
    """A FAR LAKE BEHIND A CROWD OF CAPPED LAVA (2026-10-26).

    BlockScanner keeps only the 40 nearest positions of a block. Here 45 lava sources sit within
    eight blocks of the bot, each under a bedrock cap that isSafeSourceLiquid rejects, and the only
    takeable lava is an open 5x5 lake ~28 blocks off. A native30 run on 0.95.63 wandered 7+ minutes
    "searching for liquid" beside such a lake. Gate: a lava bucket in the pack, alive.
    """
    id = "lava_far_lake"
    tier = "gate"
    needs_victim = False
    duration = 150
    # Mainhand first: "give" fills the first empty slot, which IS the mainhand, and the replace
    # would then delete the bucket (the first version of this course did exactly that).
    bot_kit = ["item replace entity {name} weapon.mainhand with iron_pickaxe", "give {name} bucket 1"]

    def build(self, arena, ctx):
        arena.flat_field(half=34, grass=False)
        arena._fill(-34, FLOOR_Y - 3, -34, 34, FLOOR_Y - 1, 34, "stone")
        n = 0
        for x in range(-8, 9, 2):
            for z in range(-8, 9, 2):
                if abs(x) <= 1 and abs(z) <= 1:
                    continue
                if n >= 45:
                    break
                arena._fill(x, FLOOR_Y, z, x, FLOOR_Y, z, "lava")
                arena._fill(x, STAND_Y, z, x, STAND_Y, z, "bedrock")
                n += 1
        arena._fill(26, FLOOR_Y, -2, 30, FLOOR_Y, 2, "lava")
        ctx.geo["capped"] = n
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.geo["t0"] = time.time()
        ctx.bot.cmd("@get lava_bucket 1")

    def _buckets(self, ctx):
        m = re.search(r"(\d+) matching", ctx.rcon.cmd(f"clear {ctx.bot.name} lava_bucket 0", allow_reject=True))
        return int(m.group(1)) if m else 0

    def drive_tick(self, ctx, elapsed):
        if ctx.geo.get("got_at") is None and self._buckets(ctx) > 0:
            ctx.geo["got_at"] = time.time() - ctx.geo["t0"]

    def early_stop(self, ctx):
        return ctx.geo.get("got_at") is not None

    def judge(self, ctx):
        t = ctx.geo.get("got_at")
        yield Criterion(f"lava bucket within {self.duration} s", t is not None,
                        f"t={None if t is None else round(t, 1)} capped_sources={ctx.geo.get('capped')}",
                        load_sensitive=True)
        yield ctx.survival_criterion()


class LavaBoxedSource(LavaFarLake):
    """THE NEAREST LAVA CANNOT BE REACHED (2026-10-27).

    The closest source sits in a sealed bedrock box, the air above it inside the box, so it passes
    isSafeSourceLiquid (above is air, not bedrock) while no cell within bucket reach exists. An
    open source waits 18 blocks further. A native30 run on 0.95.64 stood 14 minutes on "Getting
    within 3 blocks" of such a source; AbstractDoToClosestObjectTask gave it up every 180 s and
    lifted its own ban at once. Gate: a lava bucket in the pack, alive.
    """
    id = "lava_boxed_source"

    def build(self, arena, ctx):
        arena.flat_field(half=34, grass=False)
        arena._fill(-34, FLOOR_Y - 3, -34, 34, FLOOR_Y - 1, 34, "stone")
        arena._fill(3, FLOOR_Y - 1, -1, 5, STAND_Y + 2, 1, "bedrock")
        arena._fill(4, FLOOR_Y, 0, 4, FLOOR_Y, 0, "lava")
        arena._fill(4, STAND_Y, 0, 4, STAND_Y + 1, 0, "air")
        arena._fill(22, FLOOR_Y, 0, 22, FLOOR_Y, 0, "lava")
        ctx.geo["capped"] = 1
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"


class CraftTunnelPack(CraftTable):
    """tunnelJunk. A table out of a full pack while standing in a one-wide tunnel.

    post52-b1 stood ten minutes here, throwing the planks out of the recipe to make room for the
    table. Stone is kept as building blocks below 64, so the picker went on to the next cells. The arena is
    a dead-end pocket, so nothing thrown can roll out of pickup range, and litter already lies
    there: the two cells the planks leave are taken before the table is out of the grid.
    """
    id = "craft_tunnel_pack"
    duration = 45
    bot_kit = []
    stock = {"granite": 2, "stone_axe": 1, "birch_planks": 2, "dark_oak_planks": 4, "ender_pearl": 16,
             "chicken": 1, "warped_fungus": 1, "white_wool": 1, "iron_sword": 1,
             "cooked_porkchop": 5, "coal": 12, "raw_iron": 5, "red_mushroom": 2,
             "cobblestone": 65, "golden_helmet": 1, "bucket": 1, "flint_and_steel": 1,
             "big_dripleaf": 7, "porkchop": 3, "fire_charge": 2, "raw_gold": 1, "gravel": 1,
             "blaze_rod": 4, "clay_ball": 96, "cooked_chicken": 5, "water_bucket": 1,
             "andesite": 3, "stick": 3, "pale_moss_carpet": 4, "azalea": 4,
             "flowering_azalea": 5, "dirt": 10, "pale_moss_block": 9, "diorite": 26}

    def build(self, arena, ctx):
        arena.flat_field(half=6, grass=False)
        arena._fill(-3, STAND_Y, -3, 3, STAND_Y + 4, 3, "bedrock")
        arena._fill(0, STAND_Y, 0, 0, STAND_Y + 1, 0, "air")
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"

    def drive_start(self, ctx):
        r, name = ctx.rcon, ctx.bot.name
        r.cmd(f"clear {name}", allow_reject=True)
        for item, amount in self.stock.items():
            r.cmd(f"give {name} {item} {amount}")
        time.sleep(1)
        inv = ctx.bot.py.call("getInventoryFull")
        if any(s["empty"] for s in inv["slots"][:36]):
            raise RuntimeError("expected 36 occupied slots")
        for item in ("gravel", "tuff", "sand", "calcite", "leaf_litter", "clay"):
            r.cmd(f'summon item 0.5 {STAND_Y} 0.5 {{Item:{{id:"minecraft:{item}",count:1}},PickupDelay:0s}}')
        ctx.bot.cmd("@get stone_pickaxe")   # the table is made on the way, as in the run

    def drive_tick(self, ctx, elapsed):
        if "table_at" not in ctx.geo and _has(ctx, "crafting_table"):
            ctx.geo["table_at"] = elapsed

    def early_stop(self, ctx):
        return "table_at" in ctx.geo or ctx.deaths() > 0

    def judge(self, ctx):
        inv = inventory_counts(ctx.bot.py.call("getInventoryFull")) or {}
        t = ctx.geo.get("table_at")
        yield Criterion("the table is in the pack", t is not None, f"t={t}")
        kept = {k: inv.get("minecraft:" + k, 0) for k in ("ender_pearl", "blaze_rod", "water_bucket", "flint_and_steel")}
        yield Criterion("nothing the run needs was thrown", all(kept[k] == self.stock[k] for k in kept), str(kept))


SCENARIOS = [CraftTunnelPack, CraftTable, CraftWoodPickaxe, CraftPickaxeMixedWood, CraftFullInventory, CraftStonePickaxe, CraftLeaveTable, CraftKeepSticks, CraftOverheadTable, MineStone, SmeltIron, CookProtectedSmoker,
             GamerMineChamber, GamerMineWorn, GamerMineIron, MineBridgeLog,
             CraftBirchGrid, GamerBirchStart, GamerBedNight, GamerManualCraft, GamerWindowCraft, CraftSplitSticks, CraftTightSticks, CraftRefill, CraftPackPicks, CraftFortressTools,
             CraftIronPickaxe, WanderRecovery, CraftAtDistantTable, CraftSpareTable,
             ChopTree, ChopCanopy, MineDiamond, MineCoal, GotoThenMine, EscapeLava, EscapeLavaPool, EscapeLavaStep, EscapeLavaDeep, EscapeLavaDeepKit, EscapeLavaDeepFed,
             PickupDrop, PickupDropSide, PickupDropLedge, PickupDropPit,
             PickupPackedWood, PickupExactWood, GamerPackedTable, PickupShaftWood, PickupShaftLip, PickupShaftOffset, PickupShaftRim, PickupMinableDrop, PickupAfterGoto, PortalLavaLake, LavaFarLake, LavaBoxedSource]
