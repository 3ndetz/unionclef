"""uctest nav suite — the PATHFINDER regression gate (RW-8).

WHY THIS EXISTS. The block-space search is about to be reworked (unified move
generation, real g-cost accumulation, physics-A* dedup). Every one of those changes
alters routing globally, and without a graded course set there is no way to tell a fix
from a regression — which is exactly how "it could always do parkour before"
happened. This suite is the gate: run it BEFORE a search change to get a baseline, and
after every change to prove nothing fell over.

Courses are graded easy -> hard and each isolates ONE capability, so a red tells you
which move type broke rather than just "navigation is worse". Every course also records
time-to-goal and client FPS, which doubles as the PERF-1 baseline.

Nothing here needs a victim; the bot navigates alone.
"""
from .arena import FLOOR_Y, STAND_Y
from .scenario import Criterion, Scenario
from . import movement_trace


class NavCourse(Scenario):
    """Shared shape: build a course, `gotoXYZ` the far marker, judge arrival.

    Subclasses set `course()` (build + return the goal) and may override the gates.
    """
    tier = "gate"
    needs_victim = False
    duration = 90
    arena_half = 40
    goal_tolerance = 2.5
    # Courses that genuinely need a block in hand / a capability flag set these.
    bot_kit = []

    # The start pad every course shares. Course features MUST begin at PAD_END+1 or
    # later: an earlier version had the base pad overlap the first feature, which
    # quietly filled in the first gap of nav_gaps and made the course measure
    # something other than what it claimed to.
    PAD_X0, PAD_X1 = -3, 6
    start_y = STAND_Y

    def build(self, arena, ctx):
        arena.floor(self.PAD_X0, -3, self.PAD_X1, 3, "stone")
        goal = self.course(arena, ctx)
        ctx.geo["goal"] = goal
        ctx.geo["bot_spawn"] = f"0.5 {self.start_y} 0.5 -90 0"
        arena.marker(0, 0, "lime")

    def course(self, arena, ctx):
        raise NotImplementedError

    def drive_start(self, ctx):
        gx, gy, gz = ctx.geo["goal"]
        ctx.geo["fps"] = []
        ctx.bot.py.call("gotoXYZ", gx, gy, gz)

    def _dist_to_goal(self, ctx):
        s = ctx.samples[-1] if ctx.samples else None
        p = s.get("bot") if s else None
        if not p:
            return None
        gx, gy, gz = ctx.geo["goal"]
        return ((p[0] - gx) ** 2 + (p[1] - gy) ** 2 + (p[2] - gz) ** 2) ** 0.5

    def drive_tick(self, ctx, elapsed):
        # FPS sampling moved to Scenario._sample_fps: it was copied into four scenario files and
        # forgotten in the fifth (pvp), which left that whole suite unjudgeable by the guard.
        d = self._dist_to_goal(ctx)
        if d is not None and ctx.geo.get("reached_at") is None and d < self.goal_tolerance:
            ctx.geo["reached_at"] = elapsed

    def early_stop(self, ctx):
        return ctx.geo.get("reached_at") is not None

    def judge(self, ctx):
        t = ctx.geo.get("reached_at")
        d = self._dist_to_goal(ctx)
        yield Criterion(f"reached goal (tol {self.goal_tolerance})", t is not None,
                        f"t={t if t is None else round(t, 1)}s final_dist="
                        f"{None if d is None else round(d, 1)}")
        yield Criterion("no self-fall", ctx.self_falls == 0,
                        f"self_falls={ctx.self_falls}")
        yield Criterion("freezes == 0", ctx.freeze_windows == 0,
                        f"freezes={ctx.freeze_windows}")


# ── 1. baseline ──────────────────────────────────────────────────────────────
class NavExploreChunks(Scenario):
    """Select a heading without a point goal and cross at least two chunk widths."""
    id = "nav_explore_chunks"
    tier = "gate"
    needs_victim = False
    duration = 55
    arena_half = 44
    bot_kit = []
    start_y = STAND_Y

    def build(self, arena, ctx):
        arena.flat_field(half=44, wall=True)
        ctx.geo["bot_spawn"] = f"0.5 {self.start_y} 0.5 -90 0"

    def drive_start(self, ctx):
        ctx.geo["departure"] = ctx.bot.pos()
        ctx.bot.cmd("@test explorechunks")

    def drive_tick(self, ctx, elapsed):
        pos = ctx.samples[-1].get("bot") if ctx.samples else None
        start = ctx.geo.get("departure")
        if (pos and start and abs(pos[1] - self.start_y) < 0.1
                and max(abs(pos[0]), abs(pos[2])) < self.arena_half + 1):
            radius = ((pos[0] - start[0]) ** 2 + (pos[2] - start[2]) ** 2) ** 0.5
            if radius >= 32:
                ctx.geo.setdefault("arrival", (elapsed, radius, pos))

    def early_stop(self, ctx):
        return "arrival" in ctx.geo

    def judge(self, ctx):
        arrival = ctx.geo.get("arrival")
        start = ctx.geo.get("departure")
        yield Criterion("started on the field",
                        bool(start and abs(start[1] - self.start_y) < 0.1
                             and max(abs(start[0] - 0.5), abs(start[2] - 0.5)) < 1),
                        f"departure={start}")
        routes = [line for line in ctx.chat_lines() if "Chunk search from " in line]
        yield Criterion("issued an unscanned chunk goal", bool(routes), f"legs={len(routes)}")
        yield Criterion("covered two chunk widths on the arena floor", arrival is not None,
                        f"arrival={arrival}", load_sensitive=True)
        low = min((s["bot"][1] for s in ctx.samples if s.get("bot")), default=None)
        yield Criterion("stayed above the void", low is not None and low >= self.start_y - 0.5,
                        f"min_y={low}")


class NavExploreBend(NavExploreChunks):
    """The first turn of the horizonA bridge, with a lava lake below the corner."""
    id = "nav_explore_bend"
    start_y = STAND_Y + 6

    def build(self, arena, ctx):
        # A T-junction. The diagonal from the last approach cell to
        # either arm cuts an empty corner above the lake. The narrow
        # turn is safe if the walker finishes the straight leg first.
        y = self.start_y - 1
        arena._fill(-5, FLOOR_Y - 1, -6, 43, FLOOR_Y - 1, 5, "stone")
        arena._fill(-5, FLOOR_Y, -6, 43, FLOOR_Y, 5, "lava")
        arena._fill(0, y, -2, 0, y, 1, "cobblestone")
        arena._fill(-1, y, -2, 40, y, -2, "cobblestone")
        ctx.geo["bot_spawn"] = f"0.5 {self.start_y} 0.59 180 0"

    def drive_start(self, ctx):
        ctx.geo["entries0"] = ctx.bot.py.call("lavaEntryStats").get("entries")
        super().drive_start(ctx)

    def judge(self, ctx):
        yield from super().judge(ctx)
        before = ctx.geo.get("entries0")
        after = ctx.bot.py.call("lavaEntryStats").get("entries")
        yield Criterion("never entered lava", before is not None and before == after,
                        f"entries={before}->{after}")
        low = min((s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None), default=None)
        yield Criterion("stayed unhurt", low is not None and low >= 19.5, f"min_hp={low}")


class NavBridgeGoal(Scenario):
    """roomA. The first cell of the next chunk needs its own floor."""
    id = "nav_bridge_goal"
    tier = "gate"
    needs_victim = False
    duration = 40
    arena_half = 24
    # Keep the lava bed below the six-block search for a lower floor.
    # Otherwise @goto replaces the target before the first traverse.
    y = STAND_Y + 8
    target = (16, y, 0)
    bot_kit = ["give {name} netherrack 64"]

    def build(self, arena, ctx):
        arena._fill(-4, FLOOR_Y, -8, 24, FLOOR_Y, 8, "stone")
        arena._fill(-4, STAND_Y, -8, 24, STAND_Y, 8, "lava")
        arena._fill(2, STAND_Y, 0, 2, self.y - 1, 0, "netherrack")
        ctx.geo["bot_spawn"] = f"2.5 {self.y} 0.5 -90 0"

    def support(self, ctx, kind):
        x, y, z = self.target
        reply = ctx.rcon.cmd(f"execute if block {x} {y-1} {z} minecraft:{kind}", allow_reject=True)
        return "Test passed" in str(reply)

    def drive_start(self, ctx):
        pos = ctx.bot.pos()
        ctx.geo["ready"] = (pos and abs(pos[0] - 2.5) < 0.25 and abs(pos[1] - self.y) < 0.1
                            and abs(pos[2] - 0.5) < 0.25 and self.support(ctx, "air"))
        ctx.geo["entries0"] = ctx.bot.py.call("lavaEntryStats").get("entries")
        movement_trace.start(ctx, "bridge-goal")
        ctx.bot.cmd(f"@goto {self.target[0]} {self.y} {self.target[2]}")

    def observe(self, ctx):
        g = ctx.geo
        for row in movement_trace.drain(ctx):
            if row["event"] != "end-client-tick":
                continue
            if row["navigator"]:
                goal = row.get("navigatorGoal")
                expected = f"({self.target[0]+0.5}, {float(self.y)}, {self.target[2]+0.5})"
                if goal != expected:
                    g.setdefault("foreign", (row["seq"], goal))
                else:
                    g["seen_goal"] = True
            if (row["queue"] and not row["queueSafeToCancel"]
                    and row.get("queueMovement") == "MovementTraverse"
                    and tuple(map(int, row.get("queueTo", "").split(","))) == self.target):
                g["committed"] = g.get("committed", 0) + 1
            if row["lava"] or row["hp"] < 19.5:
                g.setdefault("hurt", row["seq"])
            x, y, z = row["pos"]
            if (16 <= x < 17 and abs(y - self.y) < 0.1 and 0 <= z < 1 and row["ground"]
                    and not row["queue"] and not row["navigator"] and row["keys"] == "......."):
                g["rest"] = g.get("rest", 0) + 1
            else:
                g["rest"] = 0

    def drive_tick(self, ctx, elapsed):
        self.observe(ctx)

    def early_stop(self, ctx):
        return ctx.geo.get("rest", 0) >= 20 or ctx.deaths() > 0

    def drive_stop(self, ctx):
        try:
            self.observe(ctx)
            ctx.geo["floor"] = self.support(ctx, "netherrack")
            ctx.geo["end"] = ctx.bot.pos()
            ctx.geo["entries1"] = ctx.bot.py.call("lavaEntryStats").get("entries")
        finally:
            super().drive_stop(ctx)

    def cleanup(self, ctx):
        try:
            movement_trace.stop(ctx)
        finally:
            ctx.rcon.cmd(f"fill -5 {STAND_Y} -9 25 {self.y + 2} 9 air", allow_reject=True)

    def judge(self, ctx):
        g = ctx.geo
        yield Criterion("started on the pillar with an unsupported goal",
                        g.get("ready") is True and g.get("committed", 0) > 0,
                        f"start={g.get('ready')} final step ticks={g.get('committed')}")
        yield Criterion("only the requested point drove this bridge",
                        g.get("seen_goal") is True and "foreign" not in g,
                        f"seen={g.get('seen_goal')} foreign={g.get('foreign')}")
        yield Criterion("placed the final floor and released the keys on it",
                        g.get("floor") is True and g.get("rest", 0) >= 20,
                        f"floor={g.get('floor')} rest={g.get('rest')} end={g.get('end')}")
        a, b = g.get("entries0"), g.get("entries1")
        yield Criterion("no damage or lava entry", a is not None and a == b and "hurt" not in g
                        and ctx.deaths() == 0, f"entries={a}->{b} hurt={g.get('hurt')} deaths={ctx.deaths()}")


class NavNearCell(Scenario):
    """A reachable exact block whose centre is already inside the physics radius."""

    id = "nav_near_cell"
    tier = "gate"
    needs_victim = False
    duration = 12

    def build(self, arena, ctx):
        arena.floor(-4, -4, 4, 4, "stone")
        ctx.geo["bot_spawn"] = f"-0.08 {STAND_Y} 0.5 -90 0"

    def drive_start(self, ctx):
        pos = ctx.bot.pos()
        if (not pos or abs(pos[0] + 0.08) > 0.02 or abs(pos[1] - STAND_Y) > 0.01
                or abs(pos[2] - 0.5) > 0.02):
            raise RuntimeError(f"expected a start just outside the target, got {pos}")
        movement_trace.start(ctx, "near-cell")
        ctx.bot.cmd(f"@goto 0 {STAND_Y} 0")

    @staticmethod
    def observe(ctx):
        g = ctx.geo
        for row in movement_trace.drain(ctx):
            if row["event"] != "end-client-tick":
                continue
            x, y, z = row["pos"]
            if "GetToBlockTask" in row["tasks"]:
                g.setdefault("first", row["age"])
                if row["keys"][:4] != "....":
                    g.setdefault("pressed", row["age"])
            if "first" not in g:
                continue
            if (0 <= x < 1 and abs(y - STAND_Y) < 0.01 and 0 <= z < 1 and row["ground"]
                    and not row["tasks"] and row["keys"] == "......." and not row["navigator"]
                    and not row["walker"] and not row["queue"] and not row["executor"]):
                g["rest"] = g.get("rest", 0) + 1
            else:
                g["rest"] = 0

    def drive_tick(self, ctx, elapsed):
        self.observe(ctx)

    def early_stop(self, ctx):
        return ctx.geo.get("rest", 0) >= 20 or ctx.deaths() > 0

    def drive_stop(self, ctx):
        try:
            self.observe(ctx)
        finally:
            super().drive_stop(ctx)

    def judge(self, ctx):
        g = ctx.geo
        delay = g["pressed"] - g["first"] if "pressed" in g else None
        yield Criterion("movement by the next client tick", delay is not None and 0 <= delay <= 1,
                        f"first={g.get('first')} pressed={g.get('pressed')} delayTicks={delay}")
        yield Criterion("released controls and stayed inside the exact cell",
                        g.get("rest", 0) >= 20 and ctx.deaths() == 0, f"rest={g.get('rest')}")

    def cleanup(self, ctx):
        movement_trace.stop(ctx)


class NavFollowLoaded(Scenario):
    """One client follows a server marker along a measured sprint lane."""
    id = "nav_follow_loaded"
    tier = "gate"
    needs_victim = False
    duration = 32
    arena_half = 68
    selector = "@e[type=minecraft:armor_stand,tag=uc_follow_lane,limit=1]"
    motor = f"1 {STAND_Y} 5"
    ridges = ()

    def build(self, arena, ctx):
        arena.floor(-3, -4, 66, 6, "stone")
        for left, right in self.ridges:
            arena._fill(left, STAND_Y, -4, right, STAND_Y, 4, "andesite")
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"
        arena.marker(0, 0, "lime")
        arena.marker(62, 0, "red")

    def drive_start(self, ctx):
        import time

        g = ctx.geo
        ctx.rcon.cmd(f"kill {self.selector}", allow_reject=True)
        ctx.rcon.cmd(f"summon minecraft:armor_stand 6.5 {STAND_Y} 0.5 "
                     '{NoGravity:1b,Invulnerable:1b,Tags:["uc_follow_lane"]}')
        deadline = time.monotonic() + 10
        while True:
            targets = [int(e["id"]) for e in ctx.bot.py.call("getEntitiesInfo", 64)
                       if e["type"] == "armor_stand" and abs(float(e["x"]) - 6.5) < 0.05
                       and abs(float(e["y"]) - STAND_Y) < 0.05 and abs(float(e["z"]) - 0.5) < 0.05]
            if len(targets) == 1:
                break
            if time.monotonic() > deadline:
                raise RuntimeError(f"expected one loaded stand, found {targets}")
            time.sleep(0.1)
        g["target"] = targets[0]
        # The server advances the stand 0.28 blocks per game tick as soon as the
        # bot crosses X=1. RCON timing has no effect on the relative launch.
        motor = (f"execute if entity @a[name={ctx.bot.name},x=1,y={STAND_Y-1},z=-4,dx=64,dy=5,dz=8] "
                 f"as {self.selector} at @s if entity @s[x=0,y={STAND_Y-1},z=-1,dx=61,dy=3,dz=2] "
                 "positioned ~0.28 ~ ~ positioned over motion_blocking run tp @s ~ ~ ~")
        ctx.rcon.cmd(f"setblock {self.motor} repeating_command_block"
                     f'{{auto:1b,TrackOutput:0b,Command:"{motor}"}}')
        g["initial"] = ctx.bot.pos()
        g["before"] = ctx.bot.py.call("chaseStats")
        movement_trace.start(ctx, "follow")
        g["request"] = ctx.bot.py.call("followEntity", g["target"], 2.0)

    @staticmethod
    def measure(g, row):
        if row["event"] == "follow-loaded-start":
            g.setdefault("start", row["epochMs"])
            return
        if row["event"] != "end-client-tick":
            return
        if "start" in g and row["keys"][:4] != "....":
            g.setdefault("first_key_ms", row["epochMs"] - g["start"])
        if g.get("removed") and not row["follow"] and row["keys"] == "......." and not row["navigator"]:
            g["quiet"] = g.get("quiet", 0) + 1
        else:
            g["quiet"] = 0
        if not row.get("follow"):
            return
        if row.get("followId") != g["target"]:
            if not g.get("removed"):
                g["wrong_id"] = True
            return
        x, y, z = row["pos"]
        tx, ty, tz = row["followPos"]
        gap = ((tx-x)**2 + (ty-y)**2 + (tz-z)**2)**0.5
        if tx >= 62 and gap <= 3:
            g["caught"] = g.get("caught", 0) + 1
        else:
            g["caught"] = 0
        if 9 <= tx <= 60:
            g.setdefault("running", []).append((row["age"], tx, x, gap))
            g.setdefault("heights", []).append((x, y, row["ground"], tx, ty))
            # These counters belong to FollowEntityTask. FastNavigator
            # retargets stay at zero even when the chase starts a new route.
            fields = ("followBlockSearches", "followPhysicsSearches", "followSteer")
            if all(field in row for field in fields):
                g.setdefault("plans", []).append(tuple(row[field] for field in fields))

    def drive_tick(self, ctx, elapsed):
        g = ctx.geo
        for row in movement_trace.drain(ctx):
            self.measure(g, row)
        if "active" not in g:
            g["active"] = ctx.bot.py.call("followStatus")
        if not g.get("removed") and g.get("caught", 0) >= 10:
            g["finish"] = ctx.rcon.entity_pos(self.selector)
            ctx.rcon.cmd(f"kill {self.selector}")
            g["removed"] = True

    def early_stop(self, ctx):
        return ctx.geo.get("quiet", 0) >= 20 or ctx.deaths() > 0

    def drive_stop(self, ctx):
        try:
            self.drive_tick(ctx, self.duration)
            ctx.geo["after"] = ctx.bot.py.call("chaseStats")
            ctx.geo["status"] = ctx.bot.py.call("followStatus")
        finally:
            super().drive_stop(ctx)

    def cleanup(self, ctx):
        try:
            movement_trace.stop(ctx)
        finally:
            try:
                ctx.rcon.cmd(f"setblock {self.motor} air", allow_reject=True)
            finally:
                ctx.rcon.cmd(f"kill {self.selector}", allow_reject=True)

    def judge(self, ctx):
        g = ctx.geo
        req, active = g.get("request", {}), g.get("active", {})
        start = g.get("initial")
        yield Criterion("accepted and followed the same loaded entity",
                        bool(start and abs(start[0]-0.5) < 0.2 and abs(start[1]-STAND_Y) < 0.2
                             and abs(start[2]-0.5) < 0.2 and req.get("ok") and active.get("active")
                             and active.get("seen") and active.get("id") == g.get("target") == req.get("id")
                             and not g.get("wrong_id")), f"start={start} req={req} active={active}")
        samples = g.get("running", [])
        span = (samples[-1][0] - samples[0][0]) if samples else 0
        distance = (samples[-1][1] - samples[0][1]) if samples else 0
        speed = distance / span if span > 0 else 0
        yield Criterion("observed at least 45 blocks of moving target at sprint speed",
                        distance >= 45 and len(samples) >= 130 and 0.25 <= speed <= 0.31,
                        f"n={len(samples)} travel={distance:.2f} speed={speed:.3f} blocks/tick")
        first = [gap for _, tx, _, gap in samples if tx < 18]
        last = [gap for _, tx, _, gap in samples if tx >= 50]
        def mean(gaps):
            return sum(gaps) / len(gaps) if gaps else float("inf")

        worst = max((gap for _, _, _, gap in samples), default=float("inf"))
        yield Criterion("closed the gap while the target was moving",
                        len(first) >= 15 and len(last) >= 15 and mean(last) < mean(first)
                        and mean(last) <= 4 and worst <= 8,
                        f"first={mean(first):.2f} last={mean(last):.2f} worst={worst:.2f}")
        plans = g.get("plans", [])
        complete = len(plans) == len(samples) and len(plans) >= 130
        delta = tuple(b - a for a, b in zip(plans[0], plans[-1])) if complete else ()
        yield Criterion("no fresh block or physics search during the measured pursuit",
                        bool(complete and delta[:2] == (0, 0) and delta[2] > 0
                             and all(p[:2] == plans[0][:2] for p in plans)),
                        f"n={len(plans)} block, physics, direct ticks={delta}")
        for left, right in self.ridges:
            heights = g.get("heights", [])
            stand = sum(left+1 <= tx < right and abs(ty-STAND_Y-1) < 0.1
                        for _, _, _, tx, ty in heights)
            bot = sum(left <= x < right+1 and ground and abs(y-STAND_Y-1) < 0.1
                      for x, y, ground, _, _ in heights)
            yield Criterion(f"both crossed the raised lane at X {left} to {right}",
                            stand >= 12 and bot >= 5, f"stand={stand} bot={bot}")
        end = g.get("finish")
        yield Criterion("caught the stand and released movement after removal",
                        bool(end and 62 <= end[0] <= 63 and g.get("removed") and g.get("quiet", 0) >= 20
                             and g.get("status", {}).get("active") is False
                             and "reason" not in g["status"] and ctx.deaths() == 0),
                        f"end={end} quiet={g.get('quiet')} status={g.get('status')}")
        yield Criterion("movement key sampled within the first nine milliseconds",
                        0 <= g.get("first_key_ms", -1) < 10,
                        f"ms={g.get('first_key_ms')} stats={g.get('before')} -> {g.get('after')}")


class NavFollowRidges(NavFollowLoaded):
    """Same sprint speed and launch, two full-width steps and drops."""
    id = "nav_follow_ridges"
    ridges = ((18, 26), (37, 45))


class NavFollowLava(NavFollowLoaded):
    """The first descent now ends over a lava trench with two dry bypasses."""
    id = "nav_follow_lava"
    ridges = ((18, 26),)

    def build(self, arena, ctx):
        super().build(arena, ctx)
        arena._fill(27, FLOOR_Y, -1, 31, FLOOR_Y, 1, "lava")

    @staticmethod
    def measure(g, row):
        NavFollowLoaded.measure(g, row)
        if row["event"] != "end-client-tick":
            return
        g["lava"] = g.get("lava", 0) + int(row["lava"])
        g["min_hp"] = min(g.get("min_hp", row["hp"]), row["hp"])
        x, y, z = row["pos"]
        if 27 <= x < 32 and abs(z - 0.5) >= 1.8 and row["ground"] and y >= STAND_Y:
            g.setdefault("bypass", set()).add(int(x))

    def judge(self, ctx):
        yield from super().judge(ctx)
        g = ctx.geo
        yield Criterion("passed the lava trench on dry ground at full health",
                        len(g.get("bypass", ())) >= 2 and g.get("min_hp") == 20 and g.get("lava") == 0,
                        f"bypass={sorted(g.get('bypass', ()))} HP={g.get('min_hp')} lava={g.get('lava')}")


class NavFlat(NavCourse):
    """Plain 30-block walk. Sanity + the time/FPS baseline everything else is
    compared against; if this is red, nothing below is meaningful."""
    id = "nav_flat"
    duration = 60

    def course(self, arena, ctx):
        arena.floor(7, -3, 34, 3, "stone")
        return (30, STAND_Y, 0)


# ── 2. climbing ──────────────────────────────────────────────────────────────
class NavStaircase(NavCourse):
    """Eight +1 steps, 3 wide (the historical 'course A'). Pure ascend moves."""
    id = "nav_staircase"

    def course(self, arena, ctx):
        h = FLOOR_Y
        x = 7
        for _ in range(8):
            h += 1
            arena._fill(x, FLOOR_Y, -1, x + 1, h, 1, "stone")
            x += 2
        arena._fill(x, FLOOR_Y, -1, x + 3, h, 1, "stone")
        return (x + 2, h + 1, 0)


class NavSteep(NavCourse):
    """+1 up every 2 across — needs the parkour-ascend move, not a plain step."""
    id = "nav_steep"

    def course(self, arena, ctx):
        h = FLOOR_Y
        x = 8
        for _ in range(6):
            h += 1
            arena._fill(x, FLOOR_Y, -1, x, h, 1, "stone")
            x += 2
        arena._fill(x, FLOOR_Y, -1, x + 3, h, 1, "stone")
        return (x + 2, h + 1, 0)


# ── 3. gaps ──────────────────────────────────────────────────────────────────
# ⛔ nav_gaps HAS ITS OWN FALL RATE, AND IT IS NOT A REGRESSION FROM ANY BUILD (2026-08-12).
# Two nav sweeps the same day each ended with one INVALID here, the bot in the void at min Y
# -172.3 and -238.3 against a floor at -60. The evidence points both ways at once, which is what
# a course-intrinsic flake looks like rather than a build defect:
#     arena_nav  (A) falls 0     leak_nav (A) falls 0
#     lava_nav   (B) falls 1     arc2_nav (B) falls 1
#     dedicated same-session A/B on this course:  B 0/6 falls,  A 2/7 falls
# The sweeps blame B, the A/B blames A, both n are small -- so the bot simply misses a gap jump
# sometimes and drops out of the world.
#
# WHAT CHANGED IS THAT IT IS VISIBLE. Before the arena guard in run_suite (rule 4k) such a run was
# recorded as an ordinary FAIL, or worse, contributed its numbers to whatever series it sat in --
# which is how one fall poisoned a 12-run arm and sent a whole pass chasing a phantom "stand
# degradation". It is now INVALID, the retry runs, and the sweep reads a truthful 12/12.
#
# Do NOT chase this as a bug in a build without first reproducing it on BOTH arms of a pinned pair.
class NavGaps(NavCourse):
    """Flat parkour: 2, 3 and 4-block gaps over void, landing pads between.
    The gaps are REAL air down to the void, so a failed jump is a self-fall."""
    id = "nav_gaps"

    def course(self, arena, ctx):
        x = 7
        for gap in (2, 3, 4):
            x += gap                      # the gap itself stays air
            arena._fill(x, FLOOR_Y, -2, x + 2, FLOOR_Y, 2, "stone")
            x += 3
        arena._fill(x, FLOOR_Y, -2, x + 3, FLOOR_Y, 2, "stone")
        return (x + 2, STAND_Y, 0)


class NavVineGap(NavCourse):
    """The hillC gap. A twisting vine reaches the lip but cannot support a walk."""
    id = "nav_vine_gap"
    start_y = STAND_Y + 9
    goal_tolerance = 1.5
    duration = 60

    def course(self, arena, ctx):
        # The lower floor catches a failed jump so that a fall remains measurable.
        # The two shelves are four cells apart. The middle column is climbable.
        h = self.start_y - 1
        arena.floor(-4, -4, 17, 4, "warped_nylium")
        arena._fill(-3, h, -1, 4, h, 1, "warped_nylium")
        arena._fill(8, h, -1, 16, h, 1, "warped_nylium")
        arena._fill(6, STAND_Y, 0, 6, h - 1, 0, "twisting_vines_plant")
        arena._fill(6, h, 0, 6, h, 0, "twisting_vines[age=25]")
        return (14, self.start_y, 0)

    def drive_start(self, ctx):
        h = self.start_y - 1
        for x, block in ((4, "warped_nylium"), (5, "air"), (6, "twisting_vines"),
                         (7, "air"), (8, "warped_nylium")):
            if "passed" not in ctx.rcon.cmd(f"execute if block {x} {h} 0 {block}").lower():
                raise RuntimeError(f"Bad gap at {x} {h} 0, expected {block}")
        takeoff = ctx.bot.pos()
        if not takeoff or not self.on_start(takeoff):
            raise RuntimeError(f"Bad starting position for gap: {takeoff}")
        ctx.geo["gap_start"] = takeoff
        gx, gy, gz = ctx.geo["goal"]
        ctx.geo["fps"] = []
        ctx.bot.cmd(f"@goto {gx} {gy} {gz}")

    def on_start(self, pos):
        x, y, z = pos
        return -1 <= x < 5 and abs(y - self.start_y) < 0.1 and -1 <= z < 2

    def on_far_shelf(self, pos):
        x, y, z = pos
        return 8 <= x < 17 and abs(y - self.start_y) < 0.1 and -1 <= z < 2

    def early_stop(self, ctx):
        # The goal sphere catches a sprinting player in mid-air. Preserve
        # that arrival time, but observe contact before ending the run.
        last = ctx.samples[-1].get("bot") if ctx.samples else None
        return bool(last and (last[1] < self.start_y - 2
                              or (super().early_stop(ctx) and self.on_far_shelf(last))))

    def judge(self, ctx):
        yield from super().judge(ctx)
        positions = [s["bot"] for s in ctx.samples if s.get("bot")]
        start = bool(ctx.geo.get("gap_start")) and self.on_start(ctx.geo["gap_start"])
        landed = any(self.on_far_shelf(p) for p in positions)
        final = tuple(round(v, 2) for v in positions[-1]) if positions else None
        low = min((p[1] for p in positions), default=None)
        hp = min((s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None), default=None)
        yield Criterion("launched and landed on the upper shelves",
                        start and landed and low is not None and low >= self.start_y - 0.5,
                        f"start={start} landed={landed} min_y={low} final={final}")
        yield Criterion("took no damage", hp is not None and hp >= 19.5, f"min_hp={hp}")


class NavDescend(NavCourse):
    """Safe drops of 1, 2 and 3 — descend moves without fall damage.

    Starts RAISED so the whole staircase-down stays above the world floor; the
    first version dropped to y=-66, below bedrock, and the bot simply fell out of
    the world (the course measured nothing)."""
    id = "nav_descend"
    start_y = STAND_Y + 8

    def build(self, arena, ctx):
        arena._fill(self.PAD_X0, FLOOR_Y + 8, -3, self.PAD_X1, FLOOR_Y + 8, 3, "stone")
        goal = self.course(arena, ctx)
        ctx.geo["goal"] = goal
        ctx.geo["bot_spawn"] = f"0.5 {self.start_y} 0.5 -90 0"

    def course(self, arena, ctx):
        h = FLOOR_Y + 8
        x = 7
        for drop in (1, 2, 3):
            h -= drop
            arena._fill(x, h, -3, x + 4, h, 3, "stone")
            x += 5
        return (x - 2, h + 1, 0)


# ── 4. special moves ─────────────────────────────────────────────────────────
class NavWater(NavCourse):
    """A pool that must be swum: the route has to enter water, cross and climb
    out. Regression for the swim/surface moves (issue #24)."""
    id = "nav_water"
    duration = 120
    settings = {"verboseDebugLogging": "true"}

    def course(self, arena, ctx):
        arena.floor(7, -3, 30, 3, "stone")
        # A POOL NEEDS A CONTAINER. The arena floor is ONE layer thick over the void,
        # so carving three blocks down leaves a floating cube of water with no bottom and
        # no walls: the bot swims in, sinks straight out through the missing bottom and
        # falls into the void (measured — it left the pool at y=-64, z=-4.2 and fell to
        # y=-169). Build a solid block first, then carve the pool inside it.
        # THE BANK. The shared start pad ends at PAD_X1=6 and the pool begins at 11, so
        # without this there are FOUR cells of open void in between — the bot had to clear
        # them with a jump at the engine's exact limit (MAX_JUMP_GAP=4) before it ever
        # reached the water. It made that jump alone and missed it in the suite, which is
        # the definition of a flaky course: this one claims to measure SWIMMING, so it must
        # not also gate on a borderline parkour.
        arena.floor(7, -3, 10, 3, "stone")
        # THE CONTAINER MUST NOT BECOME A FOOTPATH. Filling it to FLOOR_Y across z=-4..4 and
        # carving only z=-3..3 left a stone rim on both sides of the pool at walking level, and
        # the bot simply WALKED AROUND the water — the course passed for days without ever
        # testing a swim. Spotted by watching the clip, which is exactly what clips are for.
        # The shell still has to reach the surface or the water pours out sideways, so the rim
        # stays and is capped with barriers instead: the water is held, and there is nowhere to
        # put your feet.
        arena._fill(11, FLOOR_Y - 3, -4, 18, FLOOR_Y, 4, "stone")
        # AND THE WALLS MUST NOT BE A SECOND SOLUTION. Built from stone they are MINABLE, and
        # the search took that road instead: "break-through planned at 18,-63" thirty-six times
        # in a stalled run — cheaper, in its cost model, than swimming. Draining a pool through
        # its wall is a perfectly good way to cross, but it is not what a course called
        # "swim across" is measuring, so the end walls are barrier.
        arena._fill(11, FLOOR_Y - 3, -4, 11, FLOOR_Y, 4, "barrier")
        arena._fill(18, FLOOR_Y - 3, -4, 18, FLOOR_Y, 4, "barrier")
        arena._fill(11, FLOOR_Y + 1, -4, 18, FLOOR_Y + 3, -4, "barrier")
        arena._fill(11, FLOOR_Y + 1, 4, 18, FLOOR_Y + 3, 4, "barrier")
        arena._fill(12, FLOOR_Y - 2, -3, 17, FLOOR_Y, 3, "air")
        arena._fill(12, FLOOR_Y - 2, -3, 17, FLOOR_Y, 3, "water")
        return (26, STAND_Y, 0)


class NavGridWaterRoof(NavCourse):
    """Cross a sealed water corridor beneath a solid cap into a dry chamber.

    The feet-level shortcut is liquid with only one block of headroom. A full
    body can cross one cell lower; no wall mining or over-roof route exists.
    Uses @goto, the same grid producer as @gamer, rather than gotoXYZ/FastPlanner.
    Artificial geometry isolates occupancy; it is not a native survival test.
    """
    id = 'nav_grid_water_roof'
    duration = 60
    arena_half = 22
    goal_tolerance = 1.0
    settings = {'verboseDebugLogging': 'true'}

    def build(self, arena, ctx):
        arena._fill(-2, -64, -2, 21, -64, 2, 'stone')
        for z in (-2, 2):
            arena._fill(-2, -63, z, 21, -57, z, 'barrier')
        for x in (-2, 21):
            arena._fill(x, -63, -1, x, -57, 1, 'barrier')
        arena._fill(-1, -57, -1, 20, -57, 1, 'barrier')
        arena._fill(-1, -63, -1, 8, -61, 1, 'water')
        arena._fill(4, -61, -1, 7, -58, 1, 'barrier')
        # Rise in the open last water column, then leave onto a supported bank
        # at the same height. Let ordinary flow settle; the goal is beyond its
        # seven-block reach, so we do not mistake floating for a dry arrival.
        arena._fill(9, -63, -1, 20, -62, 1, 'stone')
        # Prepare on the existing barrier ceiling. The retained inactive setup
        # has only48 of300 air before the original task can defend the body.
        ctx.geo.update(goal=(18.5, -61, 0.5), bot_spawn='0.5 -56 0.5 -90 0',
                       water_entry='0.5 -62 0.5 -90 0')

    def sample_kwargs(self):
        # This corridor's solid floor is at-64, not the shared pad's-61.
        return {'floor_y': -64}

    def drive_start(self, ctx):
        ctx.bot.py.call('setTungstenPathing', True)
        self.start_in_water(ctx, lambda: ctx.bot.py.call('ExecuteCommand', '@goto 18 -61 0'))

    def judge(self, ctx):
        yield from super().judge(ctx)
        health = [sample['bot_hp'] for sample in ctx.samples if sample.get('bot_hp') is not None]
        yield Criterion('no sampled health loss', health and min(health) == 20,
                        'min_hp=' + str(min(health) if health else None), load_sensitive=False)
        caps = [ctx.rcon.cmd(f'execute if block {x} -61 {z} barrier')
                for x in range(4, 8) for z in (-1, 0, 1)]
        yield Criterion('sealed roof remains intact', all('passed' in value.lower() for value in caps),
                        'No over-roof, wall-mining or roof-breaking route', load_sensitive=False)
        dry = ctx.rcon.cmd('execute if block 18 -61 0 air')
        yield Criterion('far goal is dry', 'passed' in dry.lower(), dry, load_sensitive=False)


class NavLadder(NavCourse):
    """Climb a 4-high ladder onto a shelf — the ladder move set."""
    id = "nav_ladder"
    duration = 120
    settings = {"verboseDebugLogging": "true"}

    def course(self, arena, ctx):
        rc = ctx.rcon
        top = FLOOR_Y + 5
        arena.floor(7, -3, 9, 3, "stone")
        arena._fill(10, FLOOR_Y, -3, 10, top, 3, "stone")       # the wall
        arena._fill(11, top, -3, 16, top, 3, "stone")           # the shelf
        for y in range(FLOOR_Y + 1, top + 1):
            rc.cmd(f"setblock 9 {y} 0 ladder[facing=west]")
        return (14, top + 1, 0)


class NavSlime(NavCourse):
    """Drop onto slime and bounce up to a ledge — the slime-bounce move."""
    id = "nav_slime"
    # BLOCKS IN THE POCKET, AND PLACEMENT ON. The point of this course is "get to the ledge",
    # not "get there by bouncing": baritone reaches anywhere by BREAKING AND PLACING, and a
    # bot with an empty inventory cannot be compared against it. Measured separately: the
    # bounce alone cannot cross this gap, so with no blocks the course tests something the
    # engine has no legal way to do.
    bot_kit = ["item replace entity {name} hotbar.0 with cobblestone 64"]
    settings = {"verboseDebugLogging": "true", "planPlaceMoves": "true"}
    # NOTE ON THE GEOMETRY, so nobody re-runs these experiments. The first bounce off the pad
    # reaches about 4 blocks horizontally at the ledge's height, while the ledge sits 8 away:
    # this course asks for roughly double what the slime mechanic gives, and cannot be passed
    # by bouncing. Both dials were tried and both were reverted — lowering the ledge weakens
    # what the course claims to measure, and raising this launch pad (to FLOOR_Y+16) makes the
    # bot overshoot the pad entirely and fall, 18.5 blocks short with a death every run.
    # Left exactly as it was: the course is honest about being unreachable, and the change
    # that would make it passable is a design decision, not a tuning one.
    start_y = FLOOR_Y + 8

    def build(self, arena, ctx):
        arena._fill(self.PAD_X0, FLOOR_Y + 7, -3, self.PAD_X1, FLOOR_Y + 7, 3, "stone")
        goal = self.course(arena, ctx)
        ctx.geo["goal"] = goal
        ctx.geo["bot_spawn"] = f"0.5 {self.start_y} 0.5 -90 0"

    def course(self, arena, ctx):
        # The ledge is left where it was. It was briefly lowered on the strength of a probe
        # that dropped the bot onto the pad from a STANDING START — 3.07 blocks back from a
        # 7-block drop, which would have made the original ledge unreachable. The in-motion
        # tick trace says otherwise: entering the slime at a run the apex is -55.4, i.e. 4.6
        # blocks, so HEIGHT is not what blocks this course. The blocker is horizontal, and
        # weakening the test would have hidden that.
        arena._fill(9, FLOOR_Y, -3, 13, FLOOR_Y, 3, "slime_block")     # bounce pad
        arena._fill(17, FLOOR_Y + 4, -3, 23, FLOOR_Y + 4, 3, "stone")  # target ledge
        return (21, FLOOR_Y + 5, 0)


# ── 5. capability moves (break / place) ──────────────────────────────────────
class NavBreak(NavCourse):
    """A 1-block-thick dirt wall across the only corridor: the search must plan a
    break-through (allowBreak ships ON). Barriers on both sides so there is no
    way around — this fails if break-as-a-move is not reachable."""
    id = "nav_break"
    duration = 120
    settings = {"verboseDebugLogging": "true"}

    def course(self, arena, ctx):
        arena.floor(7, -1, 30, 1, "stone")
        arena._fill(7, STAND_Y, -2, 30, STAND_Y + 3, -2, "barrier")
        arena._fill(7, STAND_Y, 2, 30, STAND_Y + 3, 2, "barrier")
        arena._fill(14, STAND_Y, -1, 14, STAND_Y + 1, 1, "dirt")   # the wall
        return (24, STAND_Y, 0)


class NavWaterPillar(Scenario):
    """Build and rest on one rung from source water above solid footing.

    Uses the shipped medium-specific water input; false remains an A/B control.
    The retained food-bank stall held JUMP+SNEAK while grounded in water.
    Height alone would pass a swim that later falls back into the basin, so
    require a new server-side block, spent material and grounded final height.
    Rebuild the source water before every repeat; never hand over the rung.
    """
    id = "nav_water_pillar"
    needs_victim = False
    duration = 15
    arena_half = 5
    bot_kit = ["item replace entity {name} hotbar.0 with cobblestone 64"]

    def build(self, arena, ctx):
        arena.floor(-4, -4, 4, 4, "stone")
        arena._fill(-1, STAND_Y, -1, 1, STAND_Y, 1, "stone")
        ctx.rcon.cmd(f"setblock 0 {STAND_Y} 0 water")
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 0 89"

    def drive_start(self, ctx):
        before = ctx.bot.py.call("getGameState")["self"]
        source_water = "passed" in ctx.rcon.cmd(
            f"execute if block 0 {STAND_Y} 0 water").lower()
        position = [float(n) for n in before["pos"].split(",")]
        assert source_water and before["onGround"] and before["blocks"] == 64, before
        assert abs(position[0] - .5) < .1 and abs(position[1] - STAND_Y) < .1
        assert abs(position[2] - .5) < .1, before
        ctx.geo["before"] = before
        assert ctx.bot.py.call("pillarTo", STAND_Y + 1)

    def judge(self, ctx):
        final = ctx.bot.py.call("getGameState")["self"]
        placed = "passed" in ctx.rcon.cmd(
            f"execute if block 0 {STAND_Y} 0 cobblestone").lower()
        height = float(final["pos"].split(",")[1])
        yield Criterion("constructed source-water rung", placed,
                        f"source_cell_cobblestone={placed}", load_sensitive=True)
        yield Criterion("resting on constructed rung", final["onGround"]
                        and abs(height - (STAND_Y + 1)) < .05,
                        f"onGround={final['onGround']} height={height}", load_sensitive=True)
        yield Criterion("spent exactly one scaffold block", final["blocks"] == 63,
                        f"blocks={final['blocks']}", load_sensitive=True)
        yield ctx.survival_criterion()
        health = [s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None]
        yield Criterion("no sampled health loss", bool(health) and min(health) >= 20,
                        f"min_hp={min(health) if health else None}")


class NavWall2(NavCourse):
    """A 2-block vertical wall onto a ledge with cobblestone in the hotbar and
    planPlaceMoves ON: the route needs a PLACE (pillar) to get up. This is the
    course that proves place-as-a-move is actually reachable from the search."""
    id = "nav_wall2"
    duration = 120
    bot_kit = ["item replace entity {name} hotbar.0 with cobblestone 64"]
    settings = {"planPlaceMoves": "true", "verboseDebugLogging": "true"}

    def course(self, arena, ctx):
        arena.floor(7, -3, 11, 3, "stone")
        arena._fill(12, FLOOR_Y, -3, 22, FLOOR_Y + 2, 3, "stone")   # 2-high ledge
        return (18, FLOOR_Y + 3, 0)


class NavShaft(NavCourse):
    """Up through the inside of a solid pier, 5x3 and 14 high, from a cell at its foot.

    The fortress pier of the soul8 replay (2026-12-23). A tower outside it is a pass for the goto
    and a death under blazes, so the course also watches that the body stays in the pier.
    """
    id = "nav_shaft"
    duration = 120
    bot_kit = ["item replace entity {name} hotbar.0 with cobblestone 64",
               "item replace entity {name} hotbar.1 with iron_pickaxe"]
    settings = {"planPlaceMoves": "true", "verboseDebugLogging": "true"}
    HEIGHT = 14
    STEP = 3

    def course(self, arena, ctx):
        # Around the start: the body begins inside, with a wall on every side.
        arena._fill(-2, STAND_Y, -1, 2, STAND_Y + self.HEIGHT - 1, 1, "nether_bricks")
        arena._fill(0, STAND_Y, 0, 0, STAND_Y + 1, 0, "air")
        ctx.geo["outside"] = 0
        return (0, STAND_Y + self.HEIGHT, 0)

    # Through @goto, i.e. GetToBlockTask, as the climb itself does it. Tungsten's own goto snaps a goal
    # inside rock to the nearest place to stand, which here is the start (GoalSnap, 2026-12-23).
    def drive_start(self, ctx):
        ctx.geo["fps"] = []
        ctx.geo["step_y"] = STAND_Y + self.STEP
        ctx.bot.py.call("ExecuteCommand", f"@goto 0 {ctx.geo['step_y']} 0")

    def drive_tick(self, ctx, elapsed):
        super().drive_tick(ctx, elapsed)
        pos = ctx.rcon.entity_pos(ctx.bot.name)
        # Three blocks at a time, as ClimbFortressPierTask asks for it. Given the top at once the
        # planner digs out through the wall and towers up outside (3 of 3, 2026-12-23).
        top = STAND_Y + self.HEIGHT
        if pos and pos[1] >= ctx.geo["step_y"] - 0.1 and ctx.geo["step_y"] < top:
            ctx.geo["step_y"] = min(top, ctx.geo["step_y"] + self.STEP)
            ctx.bot.py.call("ExecuteCommand", f"@goto 0 {ctx.geo['step_y']} 0")
        if pos and pos[1] < STAND_Y + self.HEIGHT - 1 and (abs(pos[0] - 0.5) > 1 or abs(pos[2] - 0.5) > 1):
            ctx.geo["outside"] += 1

    def judge(self, ctx):
        yield from super().judge(ctx)
        yield Criterion("stayed inside the pier", ctx.geo["outside"] == 0, f"polls outside={ctx.geo['outside']}")


class NavShaftOne(NavShaft):
    """The same shaft one block at a time.

    A goal one block over the head: the planner's height tolerance called it reached, arrival did not,
    and the bot stood under it for two minutes (post7 replay 3, 2026-12-23).
    """
    id = "nav_shaft_one"
    HEIGHT = 5
    STEP = 1


class NavBridge(NavCourse):
    """A 6-block gap, floor level on both sides, cobblestone in the pocket: the only
    way over is a BRIDGE of placed blocks, which means placing against a block the
    route itself laid a step earlier.

    This is the course that isolates chained placement. It exists because the search
    used to look for the face to click against in the WORLD, so the second plank —
    whose face is the first plank — was never reachable, and every bridge was capped
    at one block. A 6-block gap is too wide to jump (MAX_JUMP_GAP) and has nothing to
    walk around, so it passes only if the search can place against its own work."""
    id = "nav_bridge"
    duration = 120
    bot_kit = ["item replace entity {name} hotbar.0 with cobblestone 64"]
    settings = {"planPlaceMoves": "true", "verboseDebugLogging": "true"}

    def course(self, arena, ctx):
        arena.floor(7, -3, 12, 3, "stone")            # near side
        arena.floor(19, -3, 26, 3, "stone")           # far side, 6-block gap at x=13..18
        # Walls, or the bot walks around the gap and the course proves nothing.
        arena._fill(13, STAND_Y, -4, 18, STAND_Y + 3, -4, "barrier")
        arena._fill(13, STAND_Y, 4, 18, STAND_Y + 3, 4, "barrier")
        return (23, STAND_Y, 0)


class NavHazard(NavCourse):
    """A MAGMA floor across the corridor with a one-block safe walkway past it, and
    the gate is "the bot never took damage". A magma block is walkable and burns you,
    which is precisely the case a geometry-only planner cannot see.

    Lava was tried here first and does NOT discriminate: lava has an empty collision
    shape, so `PlayerFit.supportTop` finds no floor above it and the walk generators
    already refuse the cell — the course passed 4 of 4 with the hazard counter at
    ZERO, i.e. for the wrong reason. Magma is the honest test: `classify` calls it a
    full cube, so before 2026-07-30 it was an ordinary floor and the shortest route
    ran straight over it. Baritone has refused it since forever
    (MovementHelper.avoidWalkingInto); tungsten never asked."""
    id = "nav_hazard"
    duration = 120
    settings = {"verboseDebugLogging": "true"}

    def course(self, arena, ctx):
        arena.floor(7, -3, 26, 3, "stone")
        # Magma covers z=-3..1 at x=14..16, leaving z=2..3 clean. Beelining burns.
        arena._fill(14, FLOOR_Y, -3, 16, FLOOR_Y, 1, "magma_block")
        arena._fill(7, STAND_Y, -4, 26, STAND_Y + 3, -4, "barrier")
        arena._fill(7, STAND_Y, 4, 26, STAND_Y + 3, 4, "barrier")
        return (23, STAND_Y, 0)

    def judge(self, ctx):
        yield from super().judge(ctx)
        hps = [s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None]
        low = min(hps) if hps else None
        # Reaching the goal is not the point — reaching it UNBURNED is. Half a heart of
        # damage means the route went over the magma.
        yield Criterion("took no damage", low is not None and low >= 19.5,
                        f"min_hp={low}")




class NavCliff(NavCourse):
    """A SIX-block drop straight ahead, and a safe stepped way down beside it.

    ⛔ THIS COURSE EXISTS BECAUSE NOTHING COULD SEE A WHOLE CLASS OF BUG. The pathfinder carries a
    complete fall-damage guard -- PathFinder.checkForFallDamage, plus six more checks in Node,
    BlockNode and the special moves -- and it was DISABLED by default for as long as the port has
    existed. Twelve nav courses stayed green throughout, because the deepest drop any of them
    offers is three blocks and the guard's threshold is 2.75. A course that only offers SAFE drops
    cannot test a guard against unsafe ones; it passes identically whether the guard runs or not.

    Measured on the playthrough instead, which is a nine-minute run on a live world and therefore
    the worst possible place to learn it: the bot descended from y=134 to y=60 and took 25.3
    damage, four of four events attributed to no living entity at all (falls, void, fire). One run
    reached wood tools and spent its last 150 seconds chipping stone on 1.5 hp.

    The layout gives the bot a CHOICE, which is what makes the verdict mean something:
      * straight ahead, a six-block cliff onto the lower shelf -- fast, and it hurts;
      * one row to the side, three two-block steps down to the same shelf -- safe.
    Both reach the goal, so 'reached' cannot distinguish them and the HEALTH is the measurement.

    ⛔ WHAT THIS COURSE DOES **NOT** MEASURE, recorded because I built it expecting otherwise.
    It does not discriminate the fall-damage flag. Three builds were tried -- a 6-block drop with
    stairs beside it, a 10-block drop with a detour, and the 5-block drop that ships here -- and on
    an arena the bot reaches the goal with min_hp=20.0 in EVERY one of them, guard on or off. At
    ten blocks it stopped reaching the goal at all (final_dist=19.4, freezes=15) with the guard
    OFF, so that depth is past what the planner will take regardless. The bot does not choose a
    damaging fall here, which means the playthrough's 25.3 damage is NOT explained by "the planner
    picks damaging drops" -- that model is unsupported and is not claimed.

    ⭐ WHAT IT DOES MEASURE, and why it earns its place: it is the only course with a drop past the
    guard's 2.75 threshold, so it is the only one that exercises the guard's code path at all. That
    is enough to catch the bug that motivated it -- the guard used to TRUNCATE the fall simulation
    mid-air instead of rejecting the move, and a bot with the guard on froze solid. With the fix,
    guard on reaches the goal in 8.3s against 12.2s with it off. Before the fix that arm would not
    have arrived.

    Gates: reach the goal, no freezes, and arrive with full health.
    """
    id = "nav_cliff"
    duration = 120
    start_y = STAND_Y + 12

    def build(self, arena, ctx):
        arena._fill(self.PAD_X0, self.start_y - 1, -3, self.PAD_X1, self.start_y - 1, 3, "stone")
        goal = self.course(arena, ctx)
        ctx.geo["goal"] = goal
        ctx.geo["bot_spawn"] = f"0.5 {self.start_y} 0.5 -90 0"
        ctx.geo["min_hp"] = 20.0

    def course(self, arena, ctx):
        # ⛔ FIRST BUILD OF THIS COURSE MEASURED NOTHING, and it is worth saying why. The drop was
        # six blocks with the safe steps immediately beside it, and the bot came down unhurt on the
        # SHIPPED DEFAULT (min_hp=20.0, goal at t=9.1s) -- a stepped route that close is simply the
        # better path, so both arms behave the same and the course has no verdict to give.
        #
        # A choice is only a choice when the options cost different amounts. So: the drop is now
        # TEN blocks (seven damage in vanilla, which no sampling interval can miss) and lies
        # straight along the route, while the safe stairs are a detour twelve blocks to the side
        # and back. A planner that ignores fall damage takes the cliff because it is shorter; one
        # that respects it pays the detour.
        # Keep the approach level with the cliff top. A pad four blocks lower
        # made this descent test start with an impossible unprovisioned ascent.
        top = self.start_y - 1
        low = top - 5
        arena._fill(7, top, -3, 12, top, 3, "stone")
        # The detour: out to +z, down in five 2-block steps, and back to the shelf.
        arena._fill(10, top, 4, 12, top, 14, "stone")
        h = top
        z = 15
        for _ in range(2):
            h -= 2
            arena._fill(10, h, z, 12, h, z + 1, "stone")
            z += 2
        arena._fill(10, low, 4, 12, low, z, "stone")
        # The lower shelf, reached either way -- straight off the cliff, or round the detour.
        arena._fill(13, low, -3, 26, low, 3, "stone")
        return (24, low + 1, 0)

    def drive_tick(self, ctx, elapsed):
        super().drive_tick(ctx, elapsed)
        hp = ctx.bot.health()
        if hp is not None:
            ctx.geo["min_hp"] = min(ctx.geo.get("min_hp", 20.0), float(hp))

    def judge(self, ctx):
        yield from super().judge(ctx)
        low = ctx.geo.get("min_hp", 20.0)
        yield Criterion("no fall damage on the way down", low >= 20.0,
                        f"min_hp={low}")


class NavNotch(NavCourse):
    """A diagonal whose BOTH corner columns are solid: the bot must route around, not into it.

    HONEST LABEL FIRST: this course does NOT reproduce the playthrough stall it was built for.
    It passes in about seven seconds, which is the bot routing around the notch exactly as it
    should. Shipping it with a docstring claiming otherwise would repeat the mistake nav_hazard
    records two courses down -- a course that passed four of four with its hazard counter at zero,
    i.e. for the wrong reason.

    WHAT IT DOES GUARD is worth keeping: a diagonal step whose two corner columns are both full
    cannot be squeezed through in vanilla, and a router that commits to one stands in it until the
    clock runs out. The layout offers the blocked diagonal as the SHORT way and an open lane one
    row over as the long one, so arriving means the route declined the impossible step.

    WHY THE REAL STALL NEEDS MORE THAN THIS GEOMETRY, traced on the live world block by block:

        src        (85,124,-54)  AIR          the cell the movement was built from
        srcAbove   (85,125,-54)  air          where the feet actually are
        cornerA    (85,125,-55)  grass_block  SOLID, at the body's real level
        cornerB    (84,125,-54)  dirt         SOLID, at the body's real level
        cornerAlow (85,124,-55)  air          and THIS is the corner that got vetted

    The trigger is not the notch, it is that the movement was built from a cell one block BELOW
    the body, so MovementDiagonal vetted its corners a level down where one of them is open. That
    off-by-one comes from the route, not from the terrain, and terrain alone cannot force it --
    which is why this course is green and the stall is not fixed.

    It then holds forward at v=0.00 and never completes, and that is not one lost step: while a
    chain is RUNNING the mixin returns early and NOTHING else ticks -- not BlockPathWalker, not
    the build primitives, not the physics executor -- while FastNavigator counts isRunning() as
    "building" and never replans. Measured on a five-minute run: mqStarted=64 against mqSteps=9,
    dbTargets=12/0, no rungs at all.

    The course lives in the arena rather than on the live world deliberately (checklist rule
    4a3): the earlier repro sat on real terrain and the bot DUG IT AWAY -- grass_block and dirt at
    those corners both read air a few dozen runs later, after which it stopped reproducing in both
    arms and measured nothing while looking exactly like a fix. An arena course is rebuilt every
    run, so it cannot be eaten.
    """
    id = "nav_notch"
    duration = 120
    settings = {"verboseDebugLogging": "true"}

    def course(self, arena, ctx):
        arena.floor(7, -3, 26, 3, "stone")
        # The notch. Two pillars placed so the step from (15,z=1) to (16,z=0) -- the diagonal a
        # beeline wants -- has both of its corner columns full. Two blocks tall so the head is
        # blocked as well as the feet; one block tall would merely be a step up.
        arena._fill(15, STAND_Y, 0, 15, STAND_Y + 1, 0, "stone")
        arena._fill(16, STAND_Y, 1, 16, STAND_Y + 1, 1, "stone")
        # Close the -z side so the diagonal really is the tempting one, and leave z=2..3 open as
        # the honest way past. Barrier, not stone, so nothing here is mineable: this course asks
        # about routing, not about digging.
        arena._fill(15, STAND_Y, -3, 16, STAND_Y + 3, -1, "barrier")
        arena._fill(7, STAND_Y, -4, 26, STAND_Y + 3, -4, "barrier")
        arena._fill(7, STAND_Y, 4, 26, STAND_Y + 3, 4, "barrier")
        return (23, STAND_Y, 0)


class NavLava(NavCourse):
    """A ONE-WIDE LANE BETWEEN TWO LAVA GUTTERS, WITH A JOG IN IT (2026-09-24).

    Built because the nether deaths could not be measured any other way that answers in a minute.
    Twelve-minute stints from a checkpoint gave 40-60% survival with a spread wider than any fix
    chased through them, and by 0.95.37 every remaining death had a different shape. The one shape
    the stints kept showing, and the one this course isolates, is EXECUTOR DRIFT beside lava: the
    plan holds no lava cell and the body still ends one block off it (route-relative snapshot d1.0,
    d1.4, d1.0 from the nearest waypoint) -- under the walker, the queue and the replay executor.

    The layout leaves no margin to take: the only way to the goal is a 1-wide stone lane with lava
    on both sides at floor level (a block of stone under the lava, so it stays put). Halfway the lane
    jogs sideways by two, so a route that cuts the corner puts the feet in lava. Nothing else
    reaches the goal, so the planners' margins (0.95.36/37) fall back to the bare route by design and
    what is measured is whether the EXECUTORS keep the body on the lane.

    Gates: reach the goal, NO LAVA ENTRY (lavaEntryStats, before vs after -- the instrument that
    found the nether mechanism), and no damage.

    ⛔ WHAT THIS COURSE DOES NOT DO, MEASURED THE DAY IT WAS BUILT (checklist RULE SIX). It does not
    reproduce the nether drift: the 0.95.29 release -- no executor-side lava checks at all -- passes it
    3/3 under BOTH drives (tungsten gotoXYZ, 10.2 s; the altoclef @goto the playthrough uses, 6.6-10.2
    s), exactly as 0.95.37 does (6.6 s). A flat, straight 1-wide lane does not make the executors
    drift. The deaths it was meant to catch come with height changes -- a sprint jump up a step next
    to a drop, a straight-down drop on a non-full floor block, executor hand-offs -- and none is here.
    So it is kept as a GUARD, not a discriminator: it fails if a safety check ever stops the bot
    walking a lane beside lava (the flood and the nether both require that), and it says nothing
    about whether a fix reduced drift. Do not quote a pass here as evidence of one.
    """
    id = "nav_lava"
    duration = 120
    settings = {"verboseDebugLogging": "true"}

    def course(self, arena, ctx):
        # a solid bed one below the floor, so the lava placed at floor level cannot flow away
        arena._fill(7, FLOOR_Y - 1, -4, 26, FLOOR_Y - 1, 4, "stone")
        arena.floor(7, -4, 26, 4, "stone")
        # first leg: lane z=0 from x=8 to x=16, lava at z=-1 and z=+1
        arena._fill(8, FLOOR_Y, -1, 16, FLOOR_Y, -1, "lava")
        arena._fill(8, FLOOR_Y, 1, 16, FLOOR_Y, 1, "lava")
        # the jog: at x=16 the lane turns to z=2 and runs on at z=2 from x=16 to x=24
        arena._fill(16, FLOOR_Y, 1, 16, FLOOR_Y, 1, "stone")
        arena._fill(17, FLOOR_Y, 0, 17, FLOOR_Y, 1, "lava")      # the corner a diagonal would cut
        arena._fill(17, FLOOR_Y, 1, 24, FLOOR_Y, 1, "lava")
        arena._fill(16, FLOOR_Y, 3, 24, FLOOR_Y, 3, "lava")
        # everything else beside the lanes is out of bounds: barriers at head height
        arena._fill(7, STAND_Y, -4, 26, STAND_Y + 3, -4, "barrier")
        arena._fill(7, STAND_Y, 4, 26, STAND_Y + 3, 4, "barrier")
        arena._fill(8, STAND_Y, -3, 26, STAND_Y + 3, -2, "barrier")
        arena._fill(8, STAND_Y, -1, 15, STAND_Y + 3, -1, "air")
        return (24, STAND_Y, 2)

    def drive_start(self, ctx):
        ok, st = ctx.bot.py.try_call("lavaEntryStats")
        ctx.geo["lava0"] = int((st or {}).get("entries", 0)) if ok and isinstance(st, dict) else None
        gx, gy, gz = ctx.geo["goal"]
        ctx.geo["fps"] = []
        # ⛔ THE PLAYTHROUGH'S DRIVE, NOT TUNGSTEN'S ;goto. The first version drove with gotoXYZ like
        # every other nav course, and it passed 3/3 on BOTH 0.95.37 and the 0.95.29 release -- which
        # had no executor-side lava checks at all -- so it could not see the defect it was built for.
        # The nether deaths happen under the altoclef drive (CustomBaritoneGoalTask: CombatPathfinder
        # BFS, the walker, the queue and the executor handing off between them), so that is the drive
        # this course uses: @goto, exactly what the chase course's runner uses.
        ctx.bot.cmd(f"@goto {gx} {gy} {gz}")

    def judge(self, ctx):
        yield from super().judge(ctx)
        ok, st = ctx.bot.py.try_call("lavaEntryStats")
        n1 = int(st.get("entries", 0)) if ok and isinstance(st, dict) else None
        n0 = ctx.geo.get("lava0")
        entered = None if n0 is None or n1 is None else n1 - n0
        yield Criterion("never entered lava", entered == 0,
                        f"lava entries={entered} (driver at last entry: "
                        f"{(st or {}).get('driver') if ok and isinstance(st, dict) else '?'})")
        hps = [s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None]
        low = min(hps) if hps else None
        yield Criterion("took no damage", low is not None and low >= 19.5, f"min_hp={low}")


class NavLavaStep(NavLava):
    """Ascend an intact step over a sealed lava pocket, as on rung-ender."""
    id = "nav_lava_step"

    def course(self, arena, ctx):
        # A low tunnel forces the approach from the lower cell. A high jump
        # from the pad would miss the first crossing of the step face.
        arena._fill(7, FLOOR_Y - 1, -1, 21, STAND_Y + 3, 1, "barrier")
        arena._fill(7, STAND_Y, 0, 10, STAND_Y + 1, 0, "air")
        arena._fill(10, STAND_Y + 2, 0, 21, STAND_Y + 2, 0, "air")
        arena._fill(11, STAND_Y + 1, 0, 21, STAND_Y + 1, 0, "air")
        arena._fill(11, STAND_Y, 0, 21, STAND_Y, 0, "netherrack")
        arena._fill(11, FLOOR_Y, 0, 11, FLOOR_Y, 0, "lava")
        return (19, STAND_Y + 1, 0)


class NavLavaBend(NavLava):
    """Turn on a one-block-wide canopy six blocks above lava (shelterI)."""
    id = "nav_lava_bend"
    start_y = STAND_Y + 6
    goal_tolerance = 1.5

    def course(self, arena, ctx):
        y = self.start_y - 1
        arena._fill(-3, y, -3, 6, y, 3, "stone")
        arena._fill(7, FLOOR_Y, -3, 19, FLOOR_Y, 16, "lava")
        arena._fill(7, y, 0, 14, y, 0, "warped_wart_block")
        arena._fill(14, y, 1, 14, y, 9, "warped_wart_block")
        arena._fill(13, y, 10, 15, y, 14, "warped_wart_block")
        return (14, self.start_y, 12)

    # Exercise the walker that drove the original fall. Otherwise the queue
    # accepts every edge and this test never reaches the hop decision.
    settings = {"navUsesQueue": "false"}

    def drive_start(self, ctx):
        ctx.geo["held0"] = ctx.bot.py.call("lavaEntryStats").get("unsafeHopsHeld")
        super().drive_start(ctx)

    def judge(self, ctx):
        yield from super().judge(ctx)
        before = ctx.geo.get("held0")
        after = ctx.bot.py.call("lavaEntryStats").get("unsafeHopsHeld")
        held = None if before is None or after is None else int(after) - int(before)
        yield Criterion("walker declined an unsafe hop", held is not None and held > 0,
                        f"unsafe hops held={held}")


class NavLavaBendHigh(NavLavaBend):
    """The same turn 44 blocks above the lava, the height of the ledge post16 fell from (2026-12-23)."""
    id = "nav_lava_bend_high"
    start_y = STAND_Y + 44

    def cleanup(self, ctx):
        # Above the part of the arena a reset clears.
        super().cleanup(ctx)
        ctx.rcon.cmd(f"tp {ctx.bot.name} 0.5 {STAND_Y} 0.5")
        y = self.start_y - 1
        ctx.rcon.cmd(f"fill -3 {y} -3 15 {y} 14 air", allow_reject=True)


class NavLavaBridge(NavLava):
    """Leave an isolated pillar above lava via the same @goto drive as shelterK."""
    id = "nav_lava_bridge"
    start_y = STAND_Y + 4
    bot_kit = NavBridge.bot_kit
    settings = NavBridge.settings

    def course(self, arena, ctx):
        arena._fill(-4, FLOOR_Y, -5, 14, FLOOR_Y, 5, "lava")
        arena._fill(0, STAND_Y, 0, 0, self.start_y - 1, 0, "netherrack")
        arena._fill(7, self.start_y - 1, -2, 14, self.start_y - 1, 2, "warped_nylium")
        return (12, self.start_y, 0)

    def judge(self, ctx):
        yield from super().judge(ctx)
        state = ctx.bot.py.call("getGameState")["self"]
        # A partial bridge and a jump are exactly the failed intermediate
        # build. Verify the floor on the server as well as material spent.
        paved = [x for x in range(1, 7) if "passed" in ctx.rcon.cmd(
            f"execute if block {x} {self.start_y - 1} 0 cobblestone").lower()]
        yield Criterion("continuous bridge over lava", len(paved) == 6 and state["blocks"] <= 58,
                        f"paved={paved} remaining={state['blocks']}")


class NavOverhangBridge(NavLavaBridge):
    """Out of a tunnel through the overhang of a wall above lava: two cells to mine with nothing under them.

    A guard for the step that mines a wall and lays the floor under it at once. It does not reproduce the
    24 minutes post19 stood at such a tunnel end (2026-12-24): here the planner without that step climbs
    onto the wall and bridges from there, 2 of 2. The save repro-navrefused is the reproduction.
    """
    id = "nav_overhang_bridge"
    duration = 90
    bot_kit = NavBridge.bot_kit + ["item replace entity {name} hotbar.1 with iron_pickaxe"]

    def course(self, arena, ctx):
        y = self.start_y
        arena._fill(-4, FLOOR_Y, -6, 14, FLOOR_Y, 6, "lava")
        arena._fill(-3, y - 1, -5, 0, y - 1, 5, "netherrack")
        arena._fill(-3, y, -5, 2, y + 6, 5, "netherrack")
        arena._fill(-1, y, 0, 0, y + 1, 0, "air")
        arena._fill(7, y - 1, -2, 14, y - 1, 2, "netherrack")
        return (12, y, 0)

    def judge(self, ctx):
        yield from NavLava.judge(self, ctx)


class NavSoulBridge(NavLavaBridge):
    """The same crossing from a soul sand shore (fed_1 and fed_2, 2026-12-23).

    Soul sand is 7/8 high and nothing can be placed against it from a crouch. fed_2 stood 185 s at such
    a shore, fed_1 dug it out from under itself. The way out is a pillar first, then the bridge.
    """
    id = "nav_soul_bridge"
    duration = 60

    def course(self, arena, ctx):
        arena._fill(-4, FLOOR_Y, -5, 14, FLOOR_Y, 5, "lava")
        arena._fill(-1, STAND_Y, -1, 0, self.start_y - 1, 1, "soul_sand")
        arena._fill(7, self.start_y - 1, -2, 14, self.start_y - 1, 2, "soul_sand")
        return (12, self.start_y, 0)

    def judge(self, ctx):
        yield from NavLava.judge(self, ctx)


class NavSoulCorner(NavLavaBridge):
    """Off soul sand with a wall to place against: no pillar, the first plank goes on the wall (post63)."""
    id = "nav_soul_corner"
    duration = 60

    def course(self, arena, ctx):
        arena._fill(-4, FLOOR_Y, -5, 14, FLOOR_Y, 5, "lava")
        arena._fill(0, STAND_Y, 0, 0, self.start_y - 1, 0, "soul_sand")
        arena._fill(0, self.start_y - 1, 1, 1, self.start_y + 3, 1, "netherrack")
        arena._fill(7, self.start_y - 1, -2, 14, self.start_y - 1, 2, "netherrack")
        return (12, self.start_y, 0)

    def judge(self, ctx):
        yield from NavLava.judge(self, ctx)


class NavLipCancel(NavLavaBridge):
    """The route is taken away while the body leans over the lava, up to six times on one bridge.

    post12 replay 2, 2026-12-23: a new goal arrived mid-backplace, SNEAK was let go and the bot fell 45
    blocks into lava at full health. Odd cuts stop the route for a second, even cuts swap the goal.
    """
    id = "nav_lip_cancel"
    duration = 120
    CUTS = 6

    def course(self, arena, ctx):
        arena._fill(-4, FLOOR_Y, -5, 26, FLOOR_Y, 5, "lava")
        arena._fill(0, STAND_Y, 0, 0, self.start_y - 1, 0, "netherrack")
        arena._fill(19, self.start_y - 1, -2, 26, self.start_y - 1, 2, "netherrack")
        return (24, self.start_y, 0)

    def drive_start(self, ctx):
        ctx.geo["cuts"], ctx.geo["next_cut"] = 0, 1.0
        super().drive_start(ctx)

    def drive_tick(self, ctx, elapsed):
        import math
        import time
        super().drive_tick(ctx, elapsed)
        if ctx.geo["cuts"] >= self.CUTS or elapsed < ctx.geo["next_cut"]:
            return
        gx, gy, gz = ctx.geo["goal"]
        until = time.time() + 5.0
        while time.time() < until:
            pos = ctx.rcon.entity_pos(ctx.bot.name)
            if not pos or pos[1] < self.start_y - 0.2 or pos[0] > 18:
                return
            cell = f"{math.floor(pos[0])} {self.start_y - 1} {math.floor(pos[2])}"
            if "passed" not in ctx.rcon.cmd(f"execute if block {cell} air").lower():
                continue
            ctx.geo["cuts"] += 1
            if ctx.geo["cuts"] % 2:
                ctx.bot.cmd("@stop")
                time.sleep(1.0)
            else:
                ctx.bot.cmd(f"@goto 0 {gy} 0")
                time.sleep(0.4)
            ctx.bot.cmd(f"@goto {gx} {gy} {gz}")
            ctx.geo["next_cut"] = elapsed + 2.5
            return

    def judge(self, ctx):
        yield from NavLava.judge(self, ctx)
        yield Criterion("cut while leaning over the lava", ctx.geo["cuts"] >= 1,
                        f"cuts={ctx.geo['cuts']} {ctx.bot.py.call('dodgeStats')}")


class NavGhastBridge(NavLavaBridge):
    """Bridge eighteen blocks over lava with a ghast's fireball arriving every three seconds (fed_2).

    A live ghast wanders off or loses sight of the bot, so the balls are summoned the way
    GhastEntity.ShootFireballGoal makes them: along the line to the body, 0.1 of acceleration.
    """
    id = "nav_ghast_bridge"
    duration = 100
    EVERY_S = 3.0
    bot_kit = NavBridge.bot_kit + ["item replace entity {name} armor.head with iron_helmet",
                                   "item replace entity {name} armor.chest with iron_chestplate",
                                   "item replace entity {name} armor.legs with iron_leggings",
                                   "item replace entity {name} armor.feet with iron_boots"]

    def course(self, arena, ctx):
        arena._fill(-4, FLOOR_Y, -5, 26, FLOOR_Y, 5, "lava")
        arena._fill(0, STAND_Y, 0, 0, self.start_y - 1, 0, "netherrack")
        arena._fill(19, self.start_y - 1, -2, 26, self.start_y - 1, 2, "netherrack")
        return (24, self.start_y, 0)

    def drive_start(self, ctx):
        # The nav bench is peaceful, and there the defence chain stands down: the first runs met no ball.
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd("difficulty normal")
        st = ctx.bot.py.call("lavaEntryStats")
        ctx.geo["balls0"] = (st.get("fireballsMet"), st.get("fireballHits"))
        ctx.geo["shot"], ctx.geo["next_shot"] = 0, 2.0
        super().drive_start(ctx)

    def drive_tick(self, ctx, elapsed):
        super().drive_tick(ctx, elapsed)
        if elapsed < ctx.geo["next_shot"]:
            return
        pos = ctx.rcon.entity_pos(ctx.bot.name)
        if not pos or pos[1] < self.start_y - 1:
            return
        ctx.geo["next_shot"] = elapsed + self.EVERY_S
        side = 8 if ctx.geo["shot"] % 2 else -8
        src = (pos[0] + 18, pos[1] + 6, pos[2] + side)
        d = [pos[0] - src[0], pos[1] + 0.9 - src[1], pos[2] - src[2]]
        n = sum(c * c for c in d) ** 0.5
        vx, vy, vz = (round(c / n * 0.1, 4) for c in d)
        ctx.rcon.cmd(f"summon fireball {src[0]:.2f} {src[1]:.2f} {src[2]:.2f} "
                     f"{{Motion:[{vx}d,{vy}d,{vz}d],acceleration_power:0.1d,ExplosionPower:1b}}")
        ctx.geo["shot"] += 1

    def judge(self, ctx):
        yield from NavLava.judge(self, ctx)
        st = ctx.bot.py.call("lavaEntryStats")
        a = ctx.geo["balls0"]
        met = None if a[0] is None else st.get("fireballsMet") - a[0]
        hit = None if a[1] is None else st.get("fireballHits") - a[1]
        yield Criterion("fireballs were shot", ctx.geo["shot"] >= 3, f"shot={ctx.geo['shot']} met={met} hit={hit}")

    def cleanup(self, ctx):
        ctx.rcon.cmd("kill @e[type=fireball]", allow_reject=True)
        ctx.rcon.cmd("difficulty peaceful", allow_reject=True)
        super().cleanup(ctx)


class NavBlazeBridge(NavGhastBridge):
    """The same bridge under a blaze: three small balls six ticks apart, a volley every five seconds.

    post20, 2026-12-24: three hits in ten seconds on a one-wide bridge, the last one threw the bot off it,
    with the shield in its hand.
    """
    id = "nav_blaze_bridge"
    EVERY_S = 5.0
    bot_kit = NavGhastBridge.bot_kit + ["item replace entity {name} weapon.offhand with shield",
                                        "item replace entity {name} hotbar.1 with iron_sword"]

    def drive_start(self, ctx):
        super().drive_start(ctx)
        ctx.geo["left"] = 0
        ctx.geo["shielded0"] = ctx.bot.py.call("lavaEntryStats").get("ballsShielded")

    def drive_tick(self, ctx, elapsed):
        NavLavaBridge.drive_tick(self, ctx, elapsed)
        g = ctx.geo
        if elapsed < g["next_shot"]:
            return
        pos = ctx.rcon.entity_pos(ctx.bot.name)
        if not pos or pos[1] < self.start_y - 1:
            return
        if g["left"] == 0:
            g["left"], g["volley"] = 3, elapsed
        g["left"] -= 1
        g["next_shot"] = elapsed + 0.3 if g["left"] else g["volley"] + self.EVERY_S
        side = 8 if (g["shot"] // 3) % 2 else -8
        src = (pos[0] + 18, pos[1] + 6, pos[2] + side)
        d = [pos[0] - src[0], pos[1] + 0.9 - src[1], pos[2] - src[2]]
        n = sum(c * c for c in d) ** 0.5
        vx, vy, vz = (round(c / n * 0.1, 4) for c in d)
        ctx.rcon.cmd(f"summon small_fireball {src[0]:.2f} {src[1]:.2f} {src[2]:.2f} "
                     f"{{Motion:[{vx}d,{vy}d,{vz}d],acceleration_power:0.1d}}")
        g["shot"] += 1

    def judge(self, ctx):
        yield from NavLava.judge(self, ctx)
        a, b = ctx.geo["shielded0"], ctx.bot.py.call("lavaEntryStats").get("ballsShielded")
        yield Criterion("balls were shot", ctx.geo["shot"] >= 6,
                        f"shot={ctx.geo['shot']} shielded={None if a is None or b is None else b - a}")

    def cleanup(self, ctx):
        ctx.rcon.cmd("kill @e[type=small_fireball]", allow_reject=True)
        super().cleanup(ctx)


class NavLavaRestock(NavLavaBridge):
    """Run out of hotbar blocks two steps into the six-block lava bridge."""
    id = "nav_lava_restock"
    bot_kit = ["item replace entity {name} hotbar.0 with cobblestone 2",
               "item replace entity {name} inventory.26 with cobblestone 62"]

    @staticmethod
    def stacks(ctx):
        from .survival import inventory_counts
        ok, snapshot = ctx.bot.py.try_call("getInventoryFull")
        if not ok or inventory_counts(snapshot) is None:
            return None
        return {s["index"]: s["count"] for s in snapshot["slots"]
                if not s["empty"] and s["item"] == "minecraft:cobblestone"}

    def drive_start(self, ctx):
        ctx.geo["initial_stacks"] = self.stacks(ctx)
        if ctx.geo["initial_stacks"] != {0: 2, 35: 62}:
            raise RuntimeError(f"Bad bridge inventory before movement: {ctx.geo['initial_stacks']}")
        super().drive_start(ctx)

    def judge(self, ctx):
        yield from super().judge(ctx)
        stacks = self.stacks(ctx)
        yield Criterion("replenished the hotbar from the pack",
                        ctx.geo.get("initial_stacks") == {0: 2, 35: 62}
                        and stacks is not None and 35 not in stacks
                        and 0 < sum(stacks.values()) <= 58 and any(slot < 9 for slot in stacks),
                        f"before={ctx.geo.get('initial_stacks')} after={stacks}")


class NavLavaCoast(NavLava):
    """A coast to the side of a lava sea, and too few blocks to bridge straight on (post58, post60)."""
    id = "nav_lava_coast"
    start_y = STAND_Y + 6
    duration = 180
    goal_tolerance = 2.5
    arena_half = 68
    bot_kit = ["give {name} netherrack 44"]

    def course(self, arena, ctx):
        y = self.start_y - 1
        arena._fill(-6, FLOOR_Y, -38, 66, FLOOR_Y, 12, "lava")
        arena._fill(-3, y, -3, 2, y, 3, "stone")
        # Twenty blocks of lava between either pad and the coast, fifty-six from pad to pad. Nearer, and
        # post61 passed by luck: its first two tries were at the bed of the sea.
        arena._fill(6, y - 2, -31, 64, y, -24, "stone")
        arena._fill(59, y, -3, 62, y, 3, "stone")
        return (60, self.start_y, 0)


class NavLavaAscent(NavLava):
    """Turn around on a single step and climb without walking off the back."""
    id = "nav_lava_ascent"
    start_y = STAND_Y + 5
    settings = {"navUsesQueue": "false"}

    def course(self, arena, ctx):
        # The shared spawn faces east. The first step is west, as in shelterL
        # where the walker turned through 180 degrees to climb a narrow stair.
        arena._fill(-13, FLOOR_Y, -4, 6, FLOOR_Y, 4, "lava")
        arena._fill(0, self.start_y - 1, 0, 0, self.start_y - 1, 0, "netherrack")
        arena._fill(-12, self.start_y, 0, -1, self.start_y, 0, "netherrack")
        return (-10, self.start_y + 1, 0)


class NavLavaDescent(NavLava):
    """Descend a narrowing bank and turn on the last block above lava."""
    id = "nav_lava_descent"
    start_y = STAND_Y + 4
    settings = {"navUsesQueue": "false", "verboseDebugLogging": "true"}
    goal_tolerance = 1.5

    def course(self, arena, ctx):
        # shelterO: (185,35,80) to (187,34,80), then (188,32,81).
        # The east shoulder ends in lava. The route turns south.
        y = FLOOR_Y
        arena._fill(-2, y - 1, -4, 18, y - 1, 13, "stone")
        arena._fill(-2, y, -4, 18, y, 13, "lava")
        arena._fill(-2, y + 4, -1, 9, y + 4, 0, "warped_nylium")
        arena._fill(10, y + 3, 0, 11, y + 3, 0, "warped_nylium")
        arena._fill(12, y + 2, 0, 12, y + 2, 0, "warped_nylium")
        arena._fill(12, y + 1, 1, 12, y + 1, 10, "warped_nylium")
        return (12, STAND_Y + 1, 9)


class NavLavaTurn(NavLava):
    """Descend one block before a right turn on a one-block-wide shelf over lava."""
    id = "nav_lava_turn"
    duration = 32
    start_y = STAND_Y + 4
    settings = {"navUsesQueue": "false", "verboseDebugLogging": "true"}
    goal_tolerance = 1.0

    def build(self, arena, ctx):
        # cornerA at the last replan. The world origin below corresponds
        # to (187,36,219), five blocks above the lava surface block.
        y = FLOOR_Y
        arena._fill(-5, y - 1, -3, 5, y - 1, 8, "stone")
        arena._fill(-5, y, -3, 5, y, 8, "lava")
        arena._fill(-4, y + 1, -3, -3, y + 7, 7, "netherrack")
        arena._fill(-2, y + 1, -3, -2, y + 7, 0, "netherrack")
        arena._fill(-2, y + 1, 1, -2, y + 5, 1, "netherrack")
        arena._fill(-1, y + 5, -2, -1, y + 5, -1, "netherrack")
        arena._fill(-1, y + 1, -3, 0, y + 4, 0, "netherrack")
        arena._fill(-1, y + 1, 1, -1, y + 4, 1, "netherrack")
        arena._fill(-2, y + 1, 2, -1, y + 3, 2, "netherrack")
        arena._fill(-2, y + 1, 3, -2, y + 3, 4, "netherrack")
        ctx.geo["goal"] = (-2, self.start_y - 1, 4)
        ctx.geo["bot_spawn"] = f"0.3 {self.start_y} 0.8 26 0"

    def judge(self, ctx):
        yield from super().judge(ctx)
        # A player about to slide off the last shelf can still pass a
        # radius test. Require contact with the actual landing.
        pos = ctx.bot.pos()
        supported = bool(pos and -2 <= pos[0] < -1 and 4 <= pos[2] < 5
                         and abs(pos[1] - (self.start_y - 1)) < 0.1)
        yield Criterion("on the last shelf", supported, f"position={pos}")


class NavLavaLip(NavLavaTurn):
    """Same shelf with the player already facing the single step down."""
    id = "nav_lava_lip"

    def build(self, arena, ctx):
        super().build(arena, ctx)
        ctx.geo["bot_spawn"] = f"-0.65 {self.start_y} 1.3 -9 0"

    def drive_start(self, ctx):
        ctx.geo["departure"] = ctx.bot.pos()
        ctx.geo["guard0"] = ctx.bot.py.call("lavaEntryStats").get("landingsHeld")
        super().drive_start(ctx)

    def judge(self, ctx):
        yield from super().judge(ctx)
        start = ctx.geo.get("departure")
        yield Criterion("started on the upper lip", bool(start and abs(start[0] + 0.65) < 0.1
                        and abs(start[1] - self.start_y) < 0.1 and abs(start[2] - 1.3) < 0.1),
                        f"departure={start}")
        before = ctx.geo.get("guard0")
        after = ctx.bot.py.call("lavaEntryStats").get("landingsHeld")
        held = None if before is None or after is None else int(after) - int(before)
        yield Criterion("held the descent above lava", held is not None and held > 0,
                        f"landing ticks={held}")


class NavLavaRejoin(NavLava):
    """Recover a toe hold before taking a step up and turning over lava."""
    id = "nav_lava_rejoin"
    duration = 35
    settings = {"navUsesQueue": "false", "verboseDebugLogging": "true"}
    goal_tolerance = 1.5
    # rimA. The centre is outside the block and the body still overlaps it.
    edge = (0.722, STAND_Y, 0.699)

    def build(self, arena, ctx):
        y = FLOOR_Y
        arena._fill(-8, y - 1, -3, 5, y - 1, 4, "stone")
        arena._fill(-8, y, -3, 5, y, 4, "lava")
        arena._fill(1, y, 0, 1, y, 0, "warped_nylium")
        arena._fill(2, y, 0, 2, y + 1, 0, "warped_nylium")
        arena._fill(-6, y + 1, 1, 2, y + 1, 1, "netherrack")
        ctx.geo["goal"] = (-5, STAND_Y + 1, 1)
        # Respawn on solid ground. Only the test position is over the edge.
        ctx.geo["bot_spawn"] = f"1.5 {STAND_Y} 0.5 60 0"

    def drive_start(self, ctx):
        x, y, z = self.edge
        ctx.rcon.cmd(f"tp {ctx.bot.name} {x} {y} {z} 60 0")
        ctx.geo["start"] = ctx.bot.pos()
        ctx.geo["ticks"] = ctx.bot.py.call("lavaEntryStats").get("supportRecoveryTicks")
        super().drive_start(ctx)

    def judge(self, ctx):
        yield from super().judge(ctx)
        start = ctx.geo.get("start")
        yield Criterion("started over the edge", bool(start and len(start) == 3 and
                        all(abs(a - b) < 0.005 for a, b in zip(start, self.edge))), f"start={start}")
        before = ctx.geo.get("ticks")
        after = ctx.bot.py.call("lavaEntryStats").get("supportRecoveryTicks")
        ticks = None if before is None or after is None else int(after) - int(before)
        yield Criterion("steered back onto the support", ticks is not None and ticks > 0,
                        f"recovery ticks={ticks}")


class NavPowder(NavCourse):
    """A POWDER SNOW PATCH ACROSS THE CORRIDOR, WITH A CLEAN WALKWAY PAST IT (2026-09-24).

    From a full playthrough on 0.95.41: two minutes in, chasing a rabbit through a snowy grove, the
    bot dropped into powder snow and "froze to death" fifty seconds later. Powder snow looks like a
    snow block and has no collision for a player without leather boots, so it is a floor that is not
    there. Laid two deep here (stone under), the way groves have it, so a body that walks on it sinks.

    Same shape as nav_hazard, driven by the playthrough's own @goto. Gates: reach the goal, take no
    damage, and never sink below the floor (min feet Y), which catches a step in and out that the cold
    had no time to punish.
    """
    id = "nav_powder"
    duration = 120
    settings = {"verboseDebugLogging": "true"}

    def course(self, arena, ctx):
        arena._fill(7, FLOOR_Y - 2, -3, 26, FLOOR_Y - 1, 3, "stone")
        arena.floor(7, -3, 26, 3, "stone")
        arena._fill(14, FLOOR_Y - 1, -3, 16, FLOOR_Y, 1, "powder_snow")
        arena._fill(7, STAND_Y, -4, 26, STAND_Y + 3, -4, "barrier")
        arena._fill(7, STAND_Y, 4, 26, STAND_Y + 3, 4, "barrier")
        return (23, STAND_Y, 0)

    def drive_start(self, ctx):
        gx, gy, gz = ctx.geo["goal"]
        ctx.geo["fps"] = []
        ctx.bot.cmd(f"@goto {gx} {gy} {gz}")

    def judge(self, ctx):
        yield from super().judge(ctx)
        hps = [s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None]
        low = min(hps) if hps else None
        yield Criterion("took no damage", low is not None and low >= 19.5, f"min_hp={low}")
        ys = [s["bot"][1] for s in ctx.samples if s.get("bot")]
        miny = min(ys) if ys else None
        yield Criterion("never sank into the snow", miny is not None and miny >= STAND_Y - 0.3,
                        f"min_y={None if miny is None else round(miny, 2)} floor={STAND_Y}")


class NavPowderPit(NavCourse):
    """START INSIDE A POWDER SNOW PIT AND GET OUT ALIVE (2026-09-24).

    The other half of the same death: once in, the bot must break out before the cold wins. On the
    playthrough the escape broke the scanner's NEAREST powder snow -- often a neighbour it then walked
    to -- while MobDefense read freeze damage as an attack and fled from nothing at a higher bid.

    The start pad's middle 3x3 is powder snow two deep, and the bot spawns on top of it, so it sinks
    as the course starts. The goal is plain floor beyond the pad. Gates: reach it, and lose at most one
    heart -- the cold starts biting seven seconds in, so a bot that breaks straight out takes nothing.
    """
    id = "nav_powder_pit"
    duration = 120
    settings = {"verboseDebugLogging": "true"}

    def build(self, arena, ctx):
        super().build(arena, ctx)
        # AFTER the base build: its start marker replaces the block under the spawn, which left the
        # first version of this course standing on a one-block pillar in the middle of the snow.
        arena._fill(-1, FLOOR_Y - 1, -1, 1, FLOOR_Y, 1, "powder_snow")

    def course(self, arena, ctx):
        arena._fill(-3, FLOOR_Y - 2, -3, 6, FLOOR_Y - 1, 3, "stone")
        arena.floor(7, -3, 16, 3, "stone")
        return (13, STAND_Y, 0)

    def drive_start(self, ctx):
        gx, gy, gz = ctx.geo["goal"]
        ctx.geo["fps"] = []
        ctx.bot.cmd(f"@goto {gx} {gy} {gz}")

    def judge(self, ctx):
        yield from super().judge(ctx)
        hps = [s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None]
        low = min(hps) if hps else None
        yield Criterion("lost at most a heart", low is not None and low >= 18.0, f"min_hp={low}")


class NavGravelFloor(Scenario):
    """reserveA. The block at the foot of the descent touches suspended gravel."""
    id = "nav_gravel_floor"
    tier = "gate"
    needs_victim = False
    duration = 34
    arena_half = 24
    y = STAND_Y + 7
    suspended = True
    bot_kit = ["item replace entity {name} weapon.mainhand with stone_pickaxe"]

    def build(self, arena, ctx):
        # The same headroom, two layers of gravel and four cells of air
        # as the tunnel at the time of the fall. The side passage costs
        # a longer walk and three more blocks of mining.
        import time

        y = self.y
        cmd = ctx.rcon.cmd

        def box(x, low, z, right, high, far, block):
            cmd(f"fill {x} {y+low} {z} {right} {y+high} {far} {block}")

        box(6, -8, -1, 18, 2, 3, "barrier")
        box(9, -7, 0, 10, -7, 0, "lava")
        box(9, -6, 0, 10, -4, 0, "air")
        box(7, 0, 0, 9, 1, 0, "air")
        box(10, -1, 0, 10, 1, 0, "netherrack")
        box(11, -1, 0, 17, 0, 0, "air")
        box(8, 0, 1, 8, 1, 2, "air")
        box(9, 0, 2, 11, 1, 2, "netherrack")
        box(12, -1, 2, 13, 1, 2, "air")
        box(13, -1, 1, 13, 0, 1, "air")
        box(9, -2, 0, 10, -2, 0, "gravel")
        box(9, -1, 0, 9, -1, 0, "gravel")
        # Let placement ticks finish before removing the temporary
        # support without neighbour updates, as in natural generation.
        time.sleep(0.55)
        if self.suspended:
            box(9, -3, 0, 10, -3, 0, "air strict")
        ctx.geo["bot_spawn"] = f"9.466 {y} 0.5 -90 0"

    def block(self, ctx, x, dy, kind):
        reply = ctx.rcon.cmd(f"execute if block {x} {self.y+dy} 0 minecraft:{kind}", allow_reject=True)
        return "Test passed" in reply

    def intact(self, ctx):
        return all(self.block(ctx, x, h, "gravel") for x, h in ((9, -1), (9, -2), (10, -2)))

    def drive_start(self, ctx):
        pos = ctx.bot.pos()
        if (not pos or max(abs(a-b) for a,b in zip(pos, (9.466, self.y, 0.5))) > 0.08
                or not self.intact(ctx) or not self.block(ctx, 10, -1, "netherrack")
                or not self.block(ctx, 9, -3, "air" if self.suspended else "barrier")
                or not self.block(ctx, 9, -7, "lava")):
            raise RuntimeError(f"unqualified gravel floor at {pos}")
        ctx.geo["ready"] = True
        movement_trace.start(ctx, "gravel")
        ctx.bot.cmd(f"@goto 16 {self.y - 1} 0")

    def drive_tick(self, ctx, elapsed):
        g = ctx.geo
        for row in movement_trace.drain(ctx):
            if row["event"] != "end-client-tick":
                continue
            x, y, z = row["pos"]
            g["low"] = min(y, g.get("low", y))
            g["hp"] = min(row["hp"], g.get("hp", row["hp"]))
            g["lava"] = g.get("lava", 0) + int(row["lava"])
            if row["ground"] and 9 <= x < 12 and 2 <= z < 3:
                g["around"] = True
            if (row["ground"] and 16 <= x < 17 and 0 <= z < 1 and abs(y-self.y+1) < 0.05
                    and row["keys"] == "......." and not row["queue"] and not row["executor"]
                    and not row["navigator"] and not row["walker"]):
                g["quiet"] = g.get("quiet", 0) + 1
            else:
                g["quiet"] = 0

    def early_stop(self, ctx):
        return ctx.deaths() > 0 or ctx.geo.get("quiet", 0) >= 20

    def drive_stop(self, ctx):
        self.drive_tick(ctx, self.duration)
        ctx.geo["intact"] = self.intact(ctx)
        ctx.geo["wall"] = self.block(ctx, 10, -1, "netherrack")
        super().drive_stop(ctx)

    def judge(self, ctx):
        g = ctx.geo
        yield Criterion("reached the lower goal and released the route",
                        bool(g.get("ready") and g.get("quiet", 0) >= 20), f"rest={g.get('quiet')}")
        yield Criterion("no fall into the lava bed",
                        not ctx.deaths() and g.get("hp") == 20 and g.get("lava") == 0
                        and "low" in g and g["low"] >= self.y - 1.05,
                        f"low={g.get('low')} hp={g.get('hp')} lava={g.get('lava')}")
        yield Criterion("left the gravel in place and used the expected passage",
                        bool(g.get("intact") and g.get("wall") is self.suspended
                             and bool(g.get("around")) == self.suspended),
                        f"gravel={g.get('intact')} wall={g.get('wall')} side={g.get('around')}")

    def cleanup(self, ctx):
        try:
            movement_trace.stop(ctx)
        finally:
            # Removing the entire arena here dropped a survivor into the
            # void during the next dry staging teleport. Drain the hazard.
            # Arena.prepare clears the structure after moving the player.
            ctx.rcon.cmd(f"fill 9 {self.y-7} 0 10 {self.y-7} 0 air replace lava", allow_reject=True)


class NavGravelSupported(NavGravelFloor):
    """Same descent and alternate passage, solid foundation below the gravel."""
    id = "nav_gravel_supported"
    suspended = False


class NavTunnel(NavCourse):
    """Ten blocks of solid stone, three high, across a corridor with barrier walls and a barrier
    ceiling: the only way is to dig a 1x2 tunnel. Measures the pause after every planned dig
    (TODOS: "the navigator stands ~3 s replanning"; the food2 resume spent two minutes tunnelling
    to a pig). With an iron pickaxe a stone block takes 0.4 s, so twenty blocks and twenty-four
    steps are about 12 s of work; the rest of the arrival time is overhead."""
    id = "nav_tunnel"
    duration = 150
    bot_kit = ["item replace entity {name} weapon.mainhand with iron_pickaxe"]

    def course(self, arena, ctx):
        arena.floor(7, -1, 30, 1, "stone")
        arena._fill(7, STAND_Y, -2, 30, STAND_Y + 3, -2, "barrier")
        arena._fill(7, STAND_Y, 2, 30, STAND_Y + 3, 2, "barrier")
        arena._fill(7, STAND_Y + 3, -1, 30, STAND_Y + 3, 1, "barrier")
        arena._fill(10, STAND_Y, -1, 19, STAND_Y + 2, 1, "stone")
        return (24, STAND_Y, 0)

    def drive_start(self, ctx):
        ctx.bot.py.try_call("resetRunCounters")
        super().drive_start(ctx)

    def judge(self, ctx):
        yield from super().judge(ctx)
        ok, ds = ctx.bot.py.try_call("digStats")
        yield Criterion("dig timing (recorded, not gated)", True, str(ds) if ok else "unread")


class NavDoor(NavCourse):
    """Three barrier walls with an oak door each: closed towards the bot, closed away from it, and one
    standing open ACROSS the corridor, which has to be shut to pass. post36 (2026-12-24) stood a minute
    at a closed door of the stronghold: the planner takes a door for a way through and the walker did
    not open it. No tools and no blocks, so the doors are the only way."""
    id = "nav_door"
    duration = 60
    BLOCK = "oak_door"
    KEPT = True
    DOORS = ((10, "facing=east,open=false"), (15, "facing=west,open=false"), (20, "facing=north,open=true"))

    def course(self, arena, ctx):
        arena.floor(7, -1, 30, 1, "stone")
        arena._fill(7, STAND_Y, -2, 30, STAND_Y + 3, -2, "barrier")
        arena._fill(7, STAND_Y, 2, 30, STAND_Y + 3, 2, "barrier")
        arena._fill(7, STAND_Y + 3, -1, 30, STAND_Y + 3, 1, "barrier")
        for x, state in self.DOORS:
            arena._fill(x, STAND_Y, -1, x, STAND_Y + 2, 1, "barrier")
            for dy, half in ((0, "lower"), (1, "upper")):
                ctx.rcon.cmd(f"setblock {x} {STAND_Y + dy} 0 {self.BLOCK}[{state},half={half}] strict")
        return (24, STAND_Y, 0)

    def judge(self, ctx):
        yield from super().judge(ctx)
        left = sum("passed" in str(ctx.rcon.cmd(f"execute if block {x} {STAND_Y} 0 {self.BLOCK}")) for x, _ in self.DOORS)
        yield Criterion("doors left standing" if self.KEPT else "doors dug through",
                        left == (len(self.DOORS) if self.KEPT else 0), f"{left}/{len(self.DOORS)} left")


class NavIronDoor(NavDoor):
    """The stronghold's closed iron doors, no button on this side: they have to be dug, and at once rather
    than after walking into the leaf."""
    id = "nav_iron_door"
    duration = 45
    BLOCK = "iron_door"
    KEPT = False
    bot_kit = ["item replace entity {name} weapon.mainhand with iron_pickaxe"]
    DOORS = ((10, "facing=east,open=false"), (16, "facing=west,open=false"))


SCENARIOS = [NavFlat, NavExploreChunks, NavExploreBend, NavBridgeGoal, NavNearCell, NavFollowLoaded, NavFollowRidges, NavFollowLava, NavStaircase, NavSteep, NavGaps, NavVineGap, NavDescend, NavCliff,
             NavWater, NavWaterPillar, NavGridWaterRoof, NavLadder, NavSlime, NavBreak, NavWall2, NavShaft, NavShaftOne, NavBridge, NavHazard,
             NavNotch, NavLava, NavLavaStep, NavLavaBend, NavLavaBendHigh, NavLavaBridge, NavOverhangBridge, NavSoulBridge, NavLipCancel, NavGhastBridge, NavBlazeBridge, NavLavaRestock, NavLavaCoast, NavSoulCorner, NavLavaAscent, NavLavaDescent, NavLavaTurn, NavLavaLip, NavLavaRejoin, NavPowder, NavPowderPit, NavGravelFloor, NavGravelSupported, NavTunnel, NavDoor, NavIronDoor]
