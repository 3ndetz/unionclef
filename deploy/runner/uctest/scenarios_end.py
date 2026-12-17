"""End-dimension courses.

WHY THIS EXISTS. The end goal is the bot beating the game, and beating the game happens in the
End. Until now NO suite touched End content at all, which left three tasks and a goal type
permanently unverifiable: GetToOuterEndIslandsTask, KillEnderDragonTask, DragonBreathTracker, and
GoalAnd — whose last remaining user is GetToOuterEndIslandsTask.makeGoal. "We cannot check it" was
the reason each of them kept being deferred, and it was never true: the stand HAS the End.

Verified before writing a line of this, not assumed:

    execute in minecraft:the_end run time query daytime   ->  "The time is 1000"
    execute in minecraft:the_end run forceload add 0 0    ->  "Marked chunk [0, 0] ... "

These courses build their own platform with dimension-prefixed rcon rather than going through
Arena, which has no dimension support. That is deliberate: Arena is shared by 24 passing courses
and teaching it a new concept to add one test is how a green suite acquires a new way to fail.
"""
import re
import time

from .arena import FLOOR_Y, STAND_Y
from .scenario import Criterion, Scenario
from . import movement_trace

# The End's main island sits around y=64. We build our own slab rather than trusting generated
# terrain, for the same reason the nav arena is hand-built: a course has to measure the bot, not
# the world generator's mood.
END = "minecraft:the_end"
END_Y = 64


class EndCourse(Scenario):
    """Shared shape: clear a cube in the End, lay a platform, drop the bot on it, walk."""
    tier = "gate"
    duration = 120
    needs_victim = False
    goal_tolerance = 2.5

    # Platform runs from x=-4 to x=PLATFORM_X1 at z=-4..4.
    PLATFORM_X1 = 34
    START = (0.5, END_Y + 1, 0.5)

    def build(self, arena, ctx):
        r = ctx.rcon
        r.cmd(f"execute in {END} run forceload add -3 -3 4 4")
        r.cmd(f"execute in {END} run forceload add 0 0 3 0")
        # Clear the working volume, then lay the walkway. Range is small on purpose: the End is
        # expensive to load and this course is about whether the bot MOVES there, not about scale.
        for y in range(END_Y - 1, END_Y + 6):
            r.cmd(f"execute in {END} run fill -6 {y} -6 {self.PLATFORM_X1 + 4} {y} 6 air")
        r.cmd(f"execute in {END} run fill -4 {END_Y} -4 {self.PLATFORM_X1} {END_Y} 4 end_stone")
        # gotoXYZ is gotoXYZ(int,int,int) on the Java side — py4j matches by signature, and floats
        # here fail method resolution with a ReflectionEngine stack trace rather than a clear error.
        goal = (self.PLATFORM_X1 - 2, END_Y + 1, 0)
        ctx.geo["goal"] = goal
        ctx.geo["fps"] = []
        # The runner places the bot at bot_spawn BEFORE the course drives, and it only knows the
        # overworld. Give it a harmless overworld pad here; drive_start does the real move into the
        # End. Leaving this unset fails the course with KeyError('bot_spawn') before anything runs.
        arena.floor(-3, -3, 6, 3, "stone")
        ctx.geo["bot_spawn"] = "0.5 -59 0.5 -90 0"
        return goal

    def _dist_to_goal(self, ctx):
        s = ctx.samples[-1] if ctx.samples else None
        p = s.get("bot") if s else None
        if not p:
            return None
        gx, gy, gz = ctx.geo["goal"]
        return ((p[0] - gx) ** 2 + (p[1] - gy) ** 2 + (p[2] - gz) ** 2) ** 0.5

    def drive_start(self, ctx):
        r = ctx.rcon
        name = ctx.bot.name
        r.cmd(f"gamerule keepInventory true", allow_reject=True)
        r.cmd(f"effect give {name} minecraft:resistance 999 4 true", allow_reject=True)
        sx, sy, sz = self.START
        # THE DIMENSION CHANGE IS THE FIRST THING THIS COURSE ACTUALLY TESTS. A client that cannot
        # follow the bot into the End would show up here as "never arrived", which is a real result
        # and not a broken course — so the arrival is asserted below rather than assumed.
        r.cmd(f"execute in {END} run tp {name} {sx} {sy} {sz} -90 0")
        time.sleep(3)
        ctx.geo["dim_at_start"] = self._dimension(ctx)
        gx, gy, gz = ctx.geo["goal"]
        ctx.bot.py.call("gotoXYZ", gx, gy, gz)

    def drive_stop(self, ctx):
        # PUT THE WORLD BACK. build() forceloads End chunks and nothing released them, so every
        # later run on this stand paid for an extra dimension staying resident and ticking.
        # Measured after a day of runs: `forceload query` in the_end returned 4 chunks.
        # HONESTLY: no fps effect was measurable — craft courses after the End suite came back at
        # 9.0/10.5/12.0/14.1/15.2 against ~10 before it, so foreign-load variance swamps whatever
        # four chunks cost. This is hygiene, not a performance fix: a course must not leave the
        # world altered for the next one.
        try:
            ctx.rcon.cmd(f"execute in {END} run forceload remove all", allow_reject=True)
        except Exception:
            pass
        super().drive_stop(ctx)

    def _dimension(self, ctx):
        # getGameState had NO dimension field until this course needed one — the first run had to
        # infer "we are in the End" from the bot standing at y=65 where the overworld has only air.
        # The field was added to the bot for this (and for any agent planning across a portal).
        ok, st = ctx.bot.py.try_call("getGameState")
        if ok and isinstance(st, dict):
            me = st.get("self") if isinstance(st.get("self"), dict) else st
            return me.get("dimension")
        return None

    def drive_tick(self, ctx, elapsed):
        # FPS sampling moved to Scenario._sample_fps (one site for all five suites).
        d = self._dist_to_goal(ctx)
        if d is not None and ctx.geo.get("reached_at") is None and d < self.goal_tolerance:
            ctx.geo["reached_at"] = elapsed

    def early_stop(self, ctx):
        return ctx.geo.get("reached_at") is not None

    def judge(self, ctx):
        t = ctx.geo.get("reached_at")
        d = self._dist_to_goal(ctx)
        dim = ctx.geo.get("dim_at_start")
        # THE BOT BEING IN THE END IS ITS OWN CHECK, and it comes first. If the teleport did not
        # take, everything below measures a bot standing in the overworld and would read as a
        # navigation failure — the exact shape of false red this repo has been burned by.
        yield Criterion("bot is IN the End after the teleport", dim is not None and "end" in str(dim).lower(),
                        f"dimension={dim}")
        yield Criterion(f"reached goal (tol {self.goal_tolerance})", t is not None,
                        f"t={t if t is None else round(t, 1)}s final_dist="
                        f"{None if d is None else round(d, 1)}")
        yield Criterion("no self-fall", ctx.self_falls == 0, f"self_falls={ctx.self_falls}")
        yield Criterion("freezes == 0", ctx.freeze_windows == 0, f"freezes={ctx.freeze_windows}")


class EndPortalEntry(Scenario):
    """Cross an active portal from an Overworld landing without a teleport command."""
    id = "end_portal_entry"
    tier = "gate"
    needs_victim = False
    duration = 45
    bot_kit = []
    enter = True
    centre = 10

    def build(self, arena, ctx):
        x, y = self.centre, STAND_Y
        arena.floor(-4, -7, 23, 7, "stone_bricks")
        ctx.geo["bot_spawn"] = f"0.5 {y} 0.5 -90 0"
        ctx.geo["built"] = True
        # Stronghold layout. The eyed frames stand one step above the
        # approach. The central 3x3 has no supporting floor above lava.
        for sign, facing_x, facing_z in ((-1, "east", "south"), (1, "west", "north")):
            arena._fill(x + sign * 2, y, -1, x + sign * 2, y, 1,
                        f"end_portal_frame[eye=true,facing={facing_x}]")
            arena._fill(x - 1, y, sign * 2, x + 1, y, sign * 2,
                        f"end_portal_frame[eye=true,facing={facing_z}]")
        arena._fill(x - 1, FLOOR_Y - 1, -1, x + 1, FLOOR_Y - 1, 1, "stone_bricks")
        arena._fill(x - 1, FLOOR_Y, -1, x + 1, FLOOR_Y, 1, "lava")
        arena._fill(x - 1, y, -1, x + 1, y, 1, "end_portal")

    @staticmethod
    def dimension(ctx):
        value = ctx.rcon.cmd(f"data get entity {ctx.bot.name} Dimension")
        m = re.search(r'"minecraft:(overworld|the_end|the_nether)"', value or "")
        return m.group(1) if m else None

    def drive_start(self, ctx):
        ctx.geo["start_dim"] = self.dimension(ctx)
        ctx.geo["start"] = ctx.bot.pos()
        ctx.geo["entries0"] = ctx.bot.py.call("lavaEntryStats").get("entries")
        description = ctx.rcon.cmd(f"data get block {self.centre} {STAND_Y} 0 id")
        ctx.geo["active_portal"] = '"minecraft:end_portal"' in (description or "")
        ctx.bot.cmd("@goto END" if self.enter else f"@goto 19 {STAND_Y} 0")

    def drive_tick(self, ctx, elapsed):
        dim = self.dimension(ctx)
        pos = ctx.samples[-1].get("bot") if ctx.samples else None
        if dim == "the_end":
            ctx.geo.setdefault("entered", elapsed)
        if self.enter:
            if dim == "the_end" and pos and pos[1] > 0:
                ctx.geo.setdefault("arrived", elapsed)
        elif dim == "overworld" and pos and abs(pos[0] - 19.5) <= 1 and abs(pos[2] - 0.5) <= 1:
            ctx.geo.setdefault("arrived", elapsed)

    def early_stop(self, ctx):
        return "arrived" in ctx.geo or (not self.enter and "entered" in ctx.geo)

    def judge(self, ctx):
        start = ctx.geo.get("start")
        dim = self.dimension(ctx)
        yield Criterion("started outside the active portal in the Overworld",
                        bool(ctx.geo.get("start_dim") == "overworld" and ctx.geo.get("active_portal")
                             and start and abs(start[0]) <= 1 and abs(start[1] - STAND_Y) < 0.2
                             and abs(start[2]) <= 1), f"start={start} portal={ctx.geo.get('active_portal')}")
        right_world = dim == "the_end" if self.enter else dim == "overworld" and "entered" not in ctx.geo
        yield Criterion("entered the End" if self.enter else "went around the portal",
                        right_world and "arrived" in ctx.geo,
                        f"dimension={dim} arrived={ctx.geo.get('arrived')}", load_sensitive=True)
        before = ctx.geo.get("entries0")
        after = ctx.bot.py.call("lavaEntryStats").get("entries")
        hp = min((s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None), default=None)
        yield Criterion("no death, damage or lava entry",
                        hp is not None and hp >= 19.5 and before is not None and before == after
                        and ctx.deaths() == 0, f"min_hp={hp} entries={before}->{after} deaths={ctx.deaths()}")

    def cleanup(self, ctx):
        if ctx.geo.get("built"):
            if self.dimension(ctx) == "the_end":
                ctx.rcon.cmd(f"execute in minecraft:overworld run tp {ctx.bot.name} 0.5 {STAND_Y} 0.5")
            ctx.rcon.cmd(f"fill {self.centre - 2} {STAND_Y} -2 {self.centre + 2} {STAND_Y} 2 air")
            ctx.rcon.cmd(f"fill {self.centre - 1} {FLOOR_Y} -1 {self.centre + 1} {FLOOR_Y} 1 stone_bricks")


class EndPortalAvoid(EndPortalEntry):
    """An ordinary point goal across the portal must not trigger a dimension change."""
    id = "end_portal_avoid"
    enter = False


class EndWalk(EndCourse):
    """The first End course there has ever been: can the bot walk 30 blocks in the End at all?

    Deliberately the smallest thing that means something. Everything the End cluster needs —
    outer-island travel, the dragon fight — sits on top of "the bot can be in the End and move",
    and that has never once been measured.
    """
    id = "end_walk"


def _held(ctx, item):
    from .survival import objective_counts
    ok, snapshot = ctx.bot.py.try_call("getInventoryFull")
    counts = objective_counts(snapshot) if ok else None
    return None if counts is None else counts.get(item, 0)


class EndShipWings(EndCourse):
    """Get wings from a treasure frame. A nearer display also holds wings."""

    id = "end_ship_wings"
    duration = 120
    target = "uc_ship_wings"
    display = "uc_display_wings"

    @staticmethod
    def wings(ctx):
        return _held(ctx, "elytra")

    @staticmethod
    def frame(ctx, tag):
        # Distinguish an intact empty frame from a broken one or failed read.
        selector = f"@e[type=minecraft:item_frame,tag={tag},limit=1]"
        text = ctx.rcon.cmd(f"execute in {END} run data get entity {selector}", allow_reject=True)
        if not text or tag not in text or "entity data" not in text:
            return None
        return "minecraft:elytra" in text

    def drive_start(self, ctx):
        r = ctx.rcon
        name = ctx.bot.name
        r.cmd(f"clear {name}", allow_reject=True)
        sx, sy, sz = self.START
        r.cmd(f"execute in {END} run tp {name} {sx} {sy} {sz} -90 0")
        time.sleep(3)
        ctx.geo["dim_at_start"] = self._dimension(ctx)
        if str(ctx.geo["dim_at_start"]).lower() not in ("end", "the_end", END):
            raise RuntimeError("End ship fixture is outside the End")
        y = END_Y + 2
        for tag, x, z in ((self.display, 4, 2), (self.target, 18, 0)):
            r.cmd(f"execute in {END} run kill @e[type=item_frame,tag={tag}]", allow_reject=True)
            r.cmd(f"execute in {END} run setblock {x+1} {y} {z} purpur_block")
            if tag == self.target:
                for dz in (-1, 1):
                    r.cmd(f"execute in {END} run setblock {x} {y-1} {z+dz} chest")
            nbt = ('{Facing:4b,block_pos:[I;%d,%d,%d],Tags:["%s"],'
                   'Item:{id:"minecraft:elytra",count:1},ItemDropChance:1.0f}' % (x, y, z, tag))
            r.cmd(f"execute in {END} run summon item_frame {x+.5} {y+.5} {z+.5} {nbt}")
        time.sleep(1)
        ctx.geo["start_wings"] = self.wings(ctx)
        ctx.geo["frames_ready"] = (self.frame(ctx, self.target) is True
                                   and self.frame(ctx, self.display) is True)
        if ctx.geo["start_wings"] != 0 or not ctx.geo["frames_ready"]:
            raise RuntimeError("End ship fixture did not start with two full frames and an empty inventory")
        ctx.bot.cmd("@get elytra")

    def drive_tick(self, ctx, elapsed):
        if self.wings(ctx) == 1 and ctx.geo.get("reached_at") is None:
            ctx.geo["reached_at"] = elapsed

    def judge(self, ctx):
        dim = str(ctx.geo.get("dim_at_start")).lower()
        target, display = ctx.geo.get("end_frames", (None, None))
        wings = ctx.geo.get("end_wings")
        yield Criterion("in the End", dim in ("end", "the_end", END), f"dimension={dim}")
        yield Criterion("wings in inventory", ctx.geo.get("start_wings") == 0 and wings == 1,
                        f"elytra={wings} at={ctx.geo.get('reached_at')}")
        yield Criterion("only the ship frame emptied", ctx.geo.get("frames_ready") is True
                        and target is False and display is True, f"ship={target} display={display}")

    def drive_stop(self, ctx):
        try:
            ctx.geo["end_frames"] = self.frame(ctx, self.target), self.frame(ctx, self.display)
            ctx.geo["end_wings"] = self.wings(ctx)
            self.clear_frames(ctx)
        finally:
            super().drive_stop(ctx)

    def cleanup(self, ctx):
        try:
            self.clear_frames(ctx)
        finally:
            super().cleanup(ctx)

    def clear_frames(self, ctx):
        for tag in (self.target, self.display):
            ctx.rcon.cmd(f"execute in {END} run kill @e[type=item_frame,tag={tag}]", allow_reject=True)


class EndGateway(EndCourse):
    """Measure the approach on a solid floor at the level of the opening."""

    id = "end_gateway"
    duration = 150
    START_X = 0
    GATE_X = 26
    GATE_Y = 75
    FEET_Y = 75
    LANDING = (840, 90, 8)

    def build(self, arena, ctx):
        r = ctx.rcon
        r.cmd(f"execute in {END} run forceload add {self.START_X - 6} -6 {self.GATE_X + 6} 6")
        r.cmd(f"execute in {END} run forceload add 832 0 847 15")
        # Give the portal a repeatable, loaded exit instead of generating an
        # island in a time-limited test. No teleports are issued after start.
        r.cmd(f"execute in {END} run fill 833 89 1 846 96 14 air")
        r.cmd(f"execute in {END} run fill 833 89 1 846 89 14 end_stone")
        x, y = self.GATE_X, self.GATE_Y
        floor = self.FEET_Y - 1
        r.cmd(f"execute in {END} run fill {self.START_X - 6} 73 -6 {x + 6} 82 6 air")
        r.cmd(f"execute in {END} run fill {self.START_X - 4} {floor} -4 {x + 4} {floor} 4 end_stone")
        ex, ey, ez = self.LANDING
        nbt = "{exit_portal:[I;%d,%d,%d],ExactTeleport:1b}" % (ex, ey, ez)
        r.cmd(f"execute in {END} run setblock {x} {y} 0 minecraft:end_gateway{nbt}")
        goal = (x, y, 0)
        ctx.geo["goal"] = goal
        ctx.geo["fps"] = []
        arena.floor(-3, -3, 6, 3, "stone")
        ctx.geo["bot_spawn"] = "0.5 -59 0.5 -90 0"
        return goal

    def drive_tick(self, ctx, elapsed):
        # CLOSEST APPROACH, NOT FINAL POSITION. An end gateway TELEPORTS whatever touches it, so
        # succeeding at this course moves the bot ~110 blocks away and a final-distance check reads
        # that as a failure. Measured exactly that way: final_dist=109.9 on a run where the bot had
        # walked the whole 26 blocks and gone through. The end state is destroyed by the success.
        super().drive_tick(ctx, elapsed)
        d = self._dist_to_goal(ctx)
        if d is not None:
            best = ctx.geo.get("min_dist")
            if best is None or d < best:
                ctx.geo["min_dist"] = d

    def drive_start(self, ctx):
        r = ctx.rcon
        name = ctx.bot.name
        r.cmd("gamerule keepInventory true", allow_reject=True)
        r.cmd(f"effect give {name} minecraft:resistance 999 4 true", allow_reject=True)
        r.cmd(f"clear {name}", allow_reject=True)
        r.cmd(f"give {name} minecraft:ender_pearl 1", allow_reject=True)
        r.cmd(f"give {name} minecraft:cobblestone 64", allow_reject=True)
        r.cmd(f"execute in {END} run tp {name} {self.START_X + 0.5} {self.FEET_Y} 0.5 -90 0")
        time.sleep(3)
        ctx.geo["dim_at_start"] = self._dimension(ctx)
        ctx.geo["start_pos"] = ctx.bot.pos()
        ctx.geo["start_pearls"] = _held(ctx, "ender_pearl")
        if not self.ready(ctx):
            raise RuntimeError("End gateway requires one pearl at the marked start in the End")
        self.check_entrance(ctx)
        ctx.bot.cmd("@test outer")

    def check_entrance(self, ctx):
        pass

    def ready(self, ctx):
        pos = ctx.geo.get("start_pos")
        return (str(ctx.geo.get("dim_at_start")).lower() in ("end", "the_end", END)
                and ctx.geo.get("start_pearls") == 1 and pos is not None
                and abs(pos[0] - self.START_X - 0.5) < 1 and abs(pos[2] - 0.5) < 1
                and abs(pos[1] - self.FEET_Y) < 0.5)

    def judge(self, ctx):
        d = self._dist_to_goal(ctx)
        dim = ctx.geo.get("dim_at_start")
        yield Criterion("bot is IN the End", dim is not None and "end" in str(dim).lower(),
                        f"dimension={dim}")
        best = ctx.geo.get("min_dist")
        yield Criterion("walked to within 4 blocks of the gateway",
                        best is not None and best < 4.0,
                        f"closest={None if best is None else round(best, 1)} "
                        f"final={None if d is None else round(d, 1)} start={self.GATE_X}")
        yield Criterion("no self-fall", ctx.self_falls == 0, f"self_falls={ctx.self_falls}")


class EndGatewayTransit(EndGateway):
    """Pass through a framed gateway from the walkway and land at the configured exit."""

    id = "end_gateway_transit"
    duration = 90
    GATE_Y = 79
    FEET_Y = 78

    def build(self, arena, ctx):
        goal = super().build(arena, ctx)
        x, y, _ = goal
        # EndGatewayFeature builds a cross above and below the one-block aperture.
        for sign in (-1, 1):
            for dx, dy, dz in ((0, 2, 0), (0, 1, 0), (1, 1, 0), (-1, 1, 0), (0, 1, 1), (0, 1, -1)):
                ctx.rcon.cmd(f"execute in {END} run setblock {x + dx} {y + sign * dy} {dz} bedrock")
        return goal

    def landed(self, pos):
        x, y, z = self.LANDING
        return (pos is not None and abs(pos[0] - x - 0.5) < 2
                and abs(pos[2] - z - 0.5) < 2 and abs(pos[1] - y) < 0.25)

    def drive_tick(self, ctx, elapsed):
        pos = ctx.samples[-1].get("bot") if ctx.samples else None
        if self.landed(pos) and ctx.geo.get("reached_at") is None:
            ctx.geo["reached_at"] = elapsed

    def drive_stop(self, ctx):
        try:
            ctx.geo["end_pos"] = ctx.bot.pos()
            ctx.geo["end_pearls"] = _held(ctx, "ender_pearl")
            ctx.geo["end_dim"] = self._dimension(ctx)
        finally:
            super().drive_stop(ctx)

    def judge(self, ctx):
        end = ctx.geo.get("end_pos")
        yield Criterion("started at the entrance in the End with one pearl", self.ready(ctx),
                        f"start={ctx.geo.get('start_pos')} pearls={ctx.geo.get('start_pearls')}")
        yield Criterion("one pearl spent", ctx.geo.get("end_pearls") == 0,
                        f"left={ctx.geo.get('end_pearls')}")
        yield Criterion("landed on the outer pad in the End", self.landed(end)
                        and str(ctx.geo.get("end_dim")).lower() in ("end", "the_end", END)
                        and ctx.geo.get("reached_at") is not None,
                        f"end={end} at={ctx.geo.get('reached_at')}")
        yield Criterion("no death", ctx.deaths() == 0, f"deaths={ctx.deaths()}")


class EndGatewaySearch(EndGatewayTransit):
    """The exit fountain is visible, the gateway to the outer islands is not."""

    id = "end_gateway_search"
    START_X = -48
    GATE_X = 96
    GATE_Y = 75
    FEET_Y = 74

    def build(self, arena, ctx):
        goal = super().build(arena, ctx)
        # Match the vanilla gateway ring and keep an alternative exit at
        # the origin. A walk into the fountain takes the player home.
        ctx.geo["live_search_surfaces"] = True
        ctx.rcon.cmd(f"execute in {END} run fill -1 {self.FEET_Y} -1 1 {self.FEET_Y} 1 end_portal")
        return goal

    def check_entrance(self, ctx):
        x, y, z = ctx.geo["goal"]
        block = ctx.rcon.cmd(f"execute in {END} run data get block {x} {y} {z} id")
        ctx.geo["gate_exists"] = '"minecraft:end_gateway"' in (block or "")
        ctx.geo["gate_view"] = ctx.bot.py.call("getBlockAt", x, y, z).get("id")
        ctx.geo["exit_view"] = ctx.bot.py.call("getBlockAt", 0, self.FEET_Y, 0).get("id")

        movement_trace.start(ctx, "gateway")

    def observe_approach(self, ctx):
        # The last six blocks took less than one position poll in both
        # spanGateSearch attempts. The teleport skipped straight to X 840.
        for row in movement_trace.drain(ctx):
            if row["event"] != "end-client-tick":
                continue
            x, y, z = row["pos"]
            if abs(x - self.GATE_X - 0.5) < 6 and abs(y - self.FEET_Y) < 2 and abs(z - 0.5) < 6:
                ctx.geo.setdefault("near_gate", dict(seq=row["seq"], pos=row["pos"]))

    def drive_tick(self, ctx, elapsed):
        self.observe_approach(ctx)
        super().drive_tick(ctx, elapsed)
        pos = ctx.samples[-1].get("bot") if ctx.samples else None
        if pos and pos[1] < 0 and EndPortalEntry.dimension(ctx) == "overworld":
            ctx.geo.setdefault("went_home", elapsed)

    def early_stop(self, ctx):
        return "went_home" in ctx.geo or super().early_stop(ctx)

    def clear_surfaces(self, ctx):
        if ctx.geo.get("live_search_surfaces"):
            ctx.rcon.cmd(f"execute in {END} run fill -1 {self.FEET_Y} -1 1 {self.FEET_Y} 1 air",
                         allow_reject=True)
            ctx.rcon.cmd(f"execute in {END} run setblock {self.GATE_X} {self.GATE_Y} 0 air",
                         allow_reject=True)
            ctx.geo["live_search_surfaces"] = False

    def cleanup(self, ctx):
        try:
            # A failed trace or setup can bypass drive_stop.
            self.clear_surfaces(ctx)
        finally:
            try:
                movement_trace.stop(ctx)
            finally:
                super().cleanup(ctx)

    def drive_stop(self, ctx):
        try:
            self.observe_approach(ctx)
        finally:
            try:
                self.clear_surfaces(ctx)
            finally:
                super().drive_stop(ctx)

    def judge(self, ctx):
        yield from super().judge(ctx)
        yield Criterion("started with a visible exit and an unseen gateway",
                        ctx.geo.get("exit_view") == "minecraft:end_portal"
                        and ctx.geo.get("gate_exists") is True
                        and ctx.geo.get("gate_view") in ("minecraft:air", "minecraft:void_air"),
                        f"exit={ctx.geo.get('exit_view')} gate={ctx.geo.get('gate_view')} "
                        f"server={ctx.geo.get('gate_exists')}")
        yield Criterion("approached the gateway and stayed in the End",
                        "went_home" not in ctx.geo and ctx.geo.get("near_gate") is not None,
                        f"near={ctx.geo.get('near_gate')} returned={ctx.geo.get('went_home')}")


class EndDragon(EndCourse):
    """The literal end of the game: does the bot damage the ender dragon at all?

    Nothing in this repo has ever measured the dragon fight. `@test dragon` runs
    KillEnderDragonWithBedsTask, the dragon is summonable on the stand, and its health reads back
    over rcon — so the excuse for never checking (End content is unreachable) is gone.

    THE BAR IS DELIBERATELY LOW AND HONEST. The gate is "the dragon lost health", not "the dragon
    died". A summoned dragon has no fountain and no crystals, so it may never perch, and the bed
    strategy leans on perching; demanding a kill would fail the course for the arena's shape rather
    than the bot's behaviour. First measurement first — a kill can be its own course once this one
    says whether the bot engages at all.
    """
    id = "end_dragon"
    # INFO, NOT A GATE — AND THAT IS A STATEMENT ABOUT THE ARENA, NOT A SOFTENED VERDICT.
    # First run: the dragon took ZERO damage in 240s (200.0 -> 200.0) with beds, obsidian, a bow,
    # 64 arrows and a sword in the pack. The log says why, and it is not the bot:
    #     "Failed to place, wandering timeout."  x3
    #     MovementQueue: body has not left {x=-7,y=75,z=-7} for 121 ticks while steering
    #     MovementQueue: body MOVED (not walked) -- dropping the chain and replanning
    # `@test dragon` runs KillEnderDragonWithBedsTask, which places a bed where the dragon PERCHES.
    # A dragon summoned into a hand-built platform has no EnderDragonFight instance and no exit-
    # portal fountain, so it never perches and there is never a valid place to put the bed. Gating
    # on that would fail the bot for the shape of the arena -- the exact false red this suite exists
    # to avoid. The numbers are still worth recording every run, so the course stays and reports.
    # To make it a gate, the arena needs a real fountain (or the course needs a strategy that does
    # not depend on perching); until then "the dragon lost health" is a fact, not a judgement.
    tier = "info"
    duration = 240
    START_D = (0.5, 75, 0.5)

    def _dragon_health(self, ctx):
        out = ctx.rcon.cmd(
            f"execute in {END} run data get entity "
            f"@e[type=minecraft:ender_dragon,limit=1] Health", allow_reject=True)
        if not out:
            return None
        m = re.search(r"([0-9]+(?:\.[0-9]+)?)f", str(out))
        return float(m.group(1)) if m else None

    def build(self, arena, ctx):
        r = ctx.rcon
        r.cmd(f"execute in {END} run forceload add -6 -6 6 6")
        for y in range(73, 90):
            r.cmd(f"execute in {END} run fill -20 {y} -20 20 {y} 20 air")
        r.cmd(f"execute in {END} run fill -16 74 -16 16 74 16 end_stone")
        # A BEDROCK FOUNTAIN, BECAUSE BOTH STRATEGIES LOOK FOR ONE.
        # KillEnderDragonTask.locateExitPortalTop is just
        # WorldHelper.getGroundHeight(0, 0, Blocks.BEDROCK) -- the highest bedrock at the origin --
        # so the structure can be built rather than generated. Without it the task has no podium to
        # reason about at all. Whether a SUMMONED dragon will actually perch on it is a different
        # question, and one only a run can answer.
        # IT ANSWERED: NO. With the fountain built AND the non-bed strategy (@test dragon-old), the
        # dragon still took zero damage in four minutes, and the log shows no engagement at all --
        # KillEnderDragonTask sits in Mode.WAITING_FOR_PERCH, and a dragon summoned into a world
        # with no EnderDragonFight instance never perches. Both strategies wait on the same event.
        # A FAIR DRAGON COURSE THEREFORE NEEDS A GENUINELY GENERATED END, entered through a real
        # portal so the fight instance exists. That is a world-setup problem, not a course problem,
        # and it is not something rcon can fabricate. Recorded so the next attempt starts here
        # instead of rebuilding this fountain and rediscovering it.
        r.cmd(f"execute in {END} run fill -2 74 -2 2 74 2 minecraft:bedrock")
        r.cmd(f"execute in {END} run fill 0 75 0 0 77 0 minecraft:bedrock")
        ctx.geo["goal"] = (0, 75, 0)
        ctx.geo["fps"] = []
        arena.floor(-3, -3, 6, 3, "stone")
        ctx.geo["bot_spawn"] = "0.5 -59 0.5 -90 0"
        return ctx.geo["goal"]

    def drive_start(self, ctx):
        r = ctx.rcon
        name = ctx.bot.name
        r.cmd("gamerule keepInventory true", allow_reject=True)
        r.cmd(f"clear {name}", allow_reject=True)
        # Kit for both strategies the task might reach for, so a red means "did not fight" and not
        # "had nothing to fight with".
        for item, n in (("white_bed", 32), ("obsidian", 64), ("bow", 1), ("arrow", 64),
                        ("diamond_sword", 1), ("golden_apple", 8)):
            r.cmd(f"give {name} minecraft:{item} {n}", allow_reject=True)
        r.cmd(f"effect give {name} minecraft:resistance 999 2 true", allow_reject=True)
        r.cmd(f"execute in {END} run kill @e[type=minecraft:ender_dragon]", allow_reject=True)
        sx, sy, sz = self.START_D
        r.cmd(f"execute in {END} run tp {name} {sx} {sy} {sz}")
        time.sleep(3)
        ctx.geo["dim_at_start"] = self._dimension(ctx)
        r.cmd(f"execute in {END} run summon minecraft:ender_dragon 0 90 0", allow_reject=True)
        time.sleep(2)
        ctx.geo["hp0"] = self._dragon_health(ctx)
        ctx.geo["hp_min"] = ctx.geo["hp0"]
        # dragon-old = KillEnderDragonTask, which finds its own podium via bedrock rather than
        # needing the vanilla EnderDragonFight the bed strategy leans on.
        ctx.bot.cmd("@test dragon-old")

    HP_PROBE_EVERY = 5.0

    def drive_tick(self, ctx, elapsed):
        # FPS sampling moved to Scenario._sample_fps (one site for all five suites).
        # ⛔ A MODULO ON A REAL-VALUED CLOCK IS A LOTTERY, NOT A SCHEDULE (same defect as
        # ChaseTerrain's old `int(t) % 20`, scenarios_pvp.py). ctx.sample() costs several
        # blocking rcon round trips per drive_tick, so elapsed advances in irregular
        # multi-second jumps rather than by one -- `int(elapsed) % 5` can miss every
        # multiple of 5 for a whole run, which would silently stop the dragon-health probe
        # (and therefore hp_min/dragon_gone) from ever updating past the initial reading.
        # Gate on elapsed time since the last probe instead.
        if elapsed - ctx.geo.get("last_hp_probe", 0.0) < self.HP_PROBE_EVERY:
            return
        ctx.geo["last_hp_probe"] = elapsed
        hp = self._dragon_health(ctx)
        if hp is None:
            ctx.geo["dragon_gone"] = True
            return
        best = ctx.geo.get("hp_min")
        if best is None or hp < best:
            ctx.geo["hp_min"] = hp

    def early_stop(self, ctx):
        return bool(ctx.geo.get("dragon_gone"))

    def judge(self, ctx):
        hp0 = ctx.geo.get("hp0")
        hpm = ctx.geo.get("hp_min")
        gone = bool(ctx.geo.get("dragon_gone"))
        dim = ctx.geo.get("dim_at_start")
        yield Criterion("bot is IN the End", dim is not None and "end" in str(dim).lower(),
                        f"dimension={dim}")
        yield Criterion("a dragon was actually there to fight", hp0 is not None,
                        f"hp_at_start={hp0}")
        yield Criterion("the dragon LOST HEALTH", gone or (hp0 is not None and hpm is not None and hpm < hp0),
                        f"hp {hp0} -> {hpm}{' (gone)' if gone else ''}")
        yield Criterion("dragon killed", gone, f"gone={gone}", gate=False)
        # ctx.deaths is a METHOD. This compared the bound method object to 0 -- always false --
        # and printed "<bound method Ctx.deaths of ...>" as its detail, which is how it was
        # spotted. A criterion that cannot be true is the mirror of one that cannot fail, and
        # this suite was written the same day the checklist gained a rule about exactly that.
        yield Criterion("bot survived", ctx.deaths() == 0, f"deaths={ctx.deaths()}", gate=False)


SCENARIOS = [EndWalk, EndPortalEntry, EndPortalAvoid, EndGateway, EndGatewayTransit, EndGatewaySearch, EndShipWings, EndDragon]
