"""uctest mob suite — does the bot fight MOBS, and does the fight run on tungsten?

Why this exists as a suite rather than a script. Mob combat could not be measured by anything
already here: the pvp courses drive `punk`, which is tungsten's own PunkPlayerTask and never
touches the mob path, and a @gamer sweep spends its time chopping wood and never commits to a
melee at all. A hand-rolled probe filled the gap for a while and spent most of that time being
wrong about its own arena -- the worst of it being that the stand's arena is carved to AIR from
the void bottom up to y=-40, so a zombie summoned beside the bot simply FELL (traced: y=-60 ->
-85 -> -160 -> gone in under two seconds) and every one of those falls was recorded as a lost
fight.

Building the course through the arena helper removes that whole class of error: a flat field is
a floor, laid the same way every run.
"""
import json
import os
import re
from . import movement_trace
from . import process as subprocess
import time

from .actors import KIT_SWORD
from .arena import STAND_Y
from .scenario import Criterion, Scenario
from .survival import disconnect_and_stop, inventory_counts


def _zombie_count(ctx):
    """How many zombies exist, straight from the server. -1 when the answer is unparseable."""
    r = ctx.rcon.cmd("execute if entity @e[type=zombie]", allow_reject=True)
    if "Count:" not in r:
        return 0
    try:
        return int(r.split("Count:")[1].strip().split()[0])
    except (IndexError, ValueError):
        return -1


def _stat(ctx, name):
    """One counter group out of the mod's stats line, or None when it cannot be read."""
    ok, s = ctx.bot.py.try_call("placeStats")
    if not ok or not s:
        return None
    for tok in str(s).split():
        if tok.startswith(name + "="):
            return tok.split("=", 1)[1]
    return None


def _close_stats(ctx):
    """Who owns the legs, and whether the ask to close survives to the keys.

    ⛔ THE FOURTH DEAD INSTRUMENT. closeStats() has been in Py4jEntryPoint since the closing
    telemetry went in, is read by scenarios_pvp, and was read by none of the mob courses -- whose
    whole result is decided by distance. The cost: three hypotheses were spent on the last 1.5
    blocks of this approach without once checking whether `forward` reached the keys.

    WHAT MADE IT URGENT (2026-08-13, engage-band series, n=7 an arm). CombatController's
    arbitration hands the legs to the safety stage whenever the target is further than
    REACH+1.0 = 4.0, and closeQuarters -- the ONLY code that presses toward strike distance --
    runs solely in the `else`. Counted per run as (mdTung - cqEntry):

        flag off   safety won  5-10 of 32-83 ticks     9-20%   reachMean 3.36-3.69
        flag on    safety won  6-205 of 67-249 ticks   9-82%   reachMean 3.74-5.08

    and corr(controller ticks, reachMean) = +0.91 across the twelve. Ticking the controller EARLIER
    makes the bot stand FURTHER OUT, because the extra ticks land on the far side of that 4.0 test,
    where combat does not drive. reposition=0 and brake=0 in every one of those runs, so what beats
    combat to the legs is not a safety event at all -- it is the plain pursue walk, holding a claim
    it does not need against the code that owns strike distance.

    wanted/asked/pressed splits the failure three ways, and the next fix is judged on it:
    wanted > asked means the edge guard refused; asked > pressed means arbitration overrode it; and
    wanted == pressed with the distance still 4.5 means the approach is losing a footrace to a
    retreating skeleton and neither of the above is the defect.
    """
    ok_cs, cs = ctx.bot.py.try_call("closeStats")
    ok_db, db = ctx.bot.py.try_call("dirBlockedFwd")
    return f"close=[{cs if ok_cs else 'unread'}] blockedFwd={db if ok_db else '?'}"


def _tung_ticks(ctx):
    """Ticks the fight spent inside tungsten, across BOTH paths.

    mdTung is a pair: the committed-fight branch of MobDefenseChain, and the force field's strike
    on the nearest hostile. Watching only one of them once reported "the kill did not come through
    the rewired path" about a fight that had gone entirely through the other.
    """
    raw = _stat(ctx, "mdTung") or ""
    total = 0
    for part in raw.split("/"):
        if part.lstrip("-").isdigit():
            total += int(part)
    return total


# ⛔ THE MOB ARENA IS A FLOATING PLATFORM OVER THE VOID, AND IT HAS NO SAFETY MARGIN.
# Seen for the first time on 2026-08-12 by opening a fail.png instead of reading more numbers: the
# flat_field is a thin strip of blocks with stars ABOVE AND BELOW it. Past the edge there is
# nothing -- the stand's world is carved to air from the void bottom up to y=-40 (see this file's
# header), so the field is an island at y=-60.
#
# CONSEQUENCE FOR EVERY MOVEMENT PRIMITIVE TESTED HERE: an overshoot is not a bad step, it is a
# death. A held sprint key killed the bot within a run and the fall CASCADED into later runs
# (rule 4l, and the void incident it was written for). nav_gaps drops the bot for the same reason.
# Any change that presses movement keys must be judged against this arena, not against an
# imagined open field -- and the arena guard in run_suite (rule 4k) is what makes such a death
# visible instead of silently poisoning the numbers.
class MobMelee(Scenario):
    """One zombie, one armed bot, flat ground at night. It should die, and to tungsten."""

    id = "mob_melee"
    tier = "gate"
    needs_victim = False
    duration = 60
    bot_kit = KIT_SWORD

    def build(self, arena, ctx):
        arena.flat_field(half=14, grass=False)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"
        ctx.geo["fps"] = []

    # THE MOB COURSES NEVER SAMPLED FRAME RATE, so every mob verdict carried avg_fps=0.0 and the
    # starvation guard -- which can only downgrade a run it has an fps for -- could never fire on
    # this suite. Measured on the day it was found: mob_skeleton FAIL with the bot at 3 hp and no
    # way to tell whether dodging arrows is even possible at ~10 fps.
    # The sampler that fixed it now lives in Scenario._sample_fps, because it was the THIRD file to
    # need its own copy and pvp was still missing a fourth.

    def drive_start(self, ctx):
        # Night, because a zombie in daylight BURNS: measured at about 1.2 HP a second, which
        # kills it in twenty seconds flat with the bot doing nothing. Anything scored on a lit
        # arena is measuring the sun.
        ctx.rcon.cmd("time set midnight")
        # spawn_monsters is the name this version accepts; the arena sends it too, but a course
        # that depends on there being exactly ONE zombie says so itself.
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd("difficulty normal")
        ctx.rcon.cmd("kill @e[type=zombie]")
        ctx.bot.py.try_call("resetRunCounters")
        # Four blocks: inside the field, close enough to engage at once, far enough that closing
        # the distance is still part of the test.
        self._start_prepared_zombie(ctx)

    def _start_prepared_zombie(self, ctx):
        """Preserve initialized spawn; finish tracker setup before releasing AI."""
        if not str(ctx.bot.py.call('getRunnerStatus')).startswith('active=false'):
            raise RuntimeError(f'{self.id} preparation requires an inactive runner')
        # Minecraft1.21.11 ExecuteCommand.summon calls SummonCommand.summon
        # with initialize=true, then withEntity(newEntity). Apply NoAI after
        # initialization in that same server command: direct summon with NBT
        # skips normal age/equipment/attribute initialization.
        # Five actual traces lose3HP before the old command is submitted.
        ctx.geo['entered_mob_fixture'] = True
        ctx.rcon.cmd(f'execute positioned 4.5 {STAND_Y} 0.5 summon zombie '
                     'run data merge entity @s {NoAI:1b}')
        ctx.geo["spawned"] = _zombie_count(ctx)
        time.sleep(2)  # Original tracker warm-up, with the target paused.
        paused = ctx.rcon.entity_float('@e[type=zombie,limit=1]', 'NoAI')
        hp = ctx.bot.health()
        if ctx.geo['spawned'] != 1 or paused != 1 or hp != 20:
            raise RuntimeError(f'{self.id} inadequate mob staging: '
                               f"count={ctx.geo['spawned']} NoAI={paused} HP={hp}")
        ctx.art.write_json('mob-preparation.json', dict(
            health_before_exposure=hp, noai_before_exposure=paused,
            spawned=ctx.geo['spawned'],
            scope='Initialized original zombie at the original coordinates, paused only during setup. Original tracker wait, kit and fight gates retained. No healing after exposure.'))
        # Own possible exposure before spawn submission; a late/lost pause or
        # resume acknowledgement must still exit before stopping defence.
        reply = ctx.rcon.cmd('data merge entity @e[type=zombie,limit=1] {NoAI:0b}')
        if 'Modified entity data' not in reply:
            raise RuntimeError(f'{self.id} zombie AI resume was not confirmed: {reply}')
        ctx.bot.cmd('@test kill')  # No intervening RPC after releasing AI.
        deadline = time.monotonic() + 20
        while True:
            runner = str(ctx.bot.py.call('getRunnerStatus'))
            if runner.startswith('active=true'):
                break
            if time.monotonic() >= deadline:
                raise RuntimeError(f'{self.id} task did not activate after mob release')
            time.sleep(0.1)
        ctx.art.write_json('mob-activation.json', dict(runner=runner, ai_resume_reply=reply,
            scope='Original command immediately follows AI release; activation and confirmation spend pre-loop fight time. Original geometry, kit, duration and objective thresholds retained.'))

    def drive_stop(self, ctx):
        # Subclasses with their own unmarked start retain their old lifecycle.
        if ctx.geo.get('entered_mob_fixture') and not ctx.geo.get('protective_logout'):
            ctx.geo['protective_logout'] = disconnect_and_stop(ctx.bot.container)
        super().drive_stop(ctx)

    def early_stop(self, ctx):
        return _zombie_count(ctx) == 0

    def judge(self, ctx):
        killed = _zombie_count(ctx) == 0
        ticks = _tung_ticks(ctx)
        hps = [s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None]
        low = min(hps) if hps else None

        yield Criterion("exactly one zombie was spawned", ctx.geo.get("spawned") == 1,
                        f"count_at_spawn={ctx.geo.get('spawned')}")
        yield Criterion("the zombie is dead", killed,
                        f"remaining={_zombie_count(ctx)}")
        # THE POINT OF THE COURSE. Killed is not enough: the old force field could always do that.
        # What is being measured is whether the swinging ran on tungsten.
        #
        # ⛔ AND THE SUM HIDES THE ONE THING IT IS SUPPOSED TO SHOW. mdTung is a PAIR -- the
        # committed-fight branch and the force field's strike -- and _tung_ticks adds them, so this
        # criterion passes on force-field ticks alone, which is precisely the outcome it was written
        # to detect. Measured on mob_trio: mdTung total=174 with CombatController's own counters at
        # ctl=0 and cq=0/0, and every aim counter zero. The aim block is gated only on
        # combatRotatesEnabled (default true), so a single tick() call would have incremented
        # aimNone at least -- meaning the controller was never ticked at all and the whole 174 came
        # from the force field. The split is printed now so that cannot pass unseen again.
        yield Criterion("reached striking distance (tungsten took the legs)", ticks > 0,
                        f"mdTung total={ticks} split={_stat(ctx, 'mdTung')} "
                        f"ctl={_stat(ctx, 'ctl')} cq={_stat(ctx, 'cq')} mdFar={_stat(ctx, 'mdFar')} "
                        f"{_close_stats(ctx)} dodgeYield={_stat(ctx, 'dodgeYield')} latch={_stat(ctx, 'latch')} "
                        # WHERE IT SHOOTS FROM (count/mean/max), against dw's where-they-LAND. The
                        # mod has carried this since the release-range instrument went in and the
                        # course did not print it — the same dead-instrument shape this file has
                        # now been bitten by twice. A counter nobody reads does not exist.
                        f"arrows={_stat(ctx, 'arrows')} draws={_stat(ctx, 'draws')} "
                        f"band={_stat(ctx, 'band')} dodgeTask={_stat(ctx, 'dodgeTask')} "
                        f"dealt={_stat(ctx, 'dealt')} swingHits={_stat(ctx, 'swingHits')} dodgeDrive={_stat(ctx, 'dodgeDrive')} hop={_stat(ctx, 'hop')}")
        # A fall is not a fight. On a flat field with a floor this should never fire, and if it
        # does the arena is wrong rather than the bot.
        yield Criterion("the bot was actually in the fight", low is not None and low < 20.0,
                        f"min_hp={low}", gate=False)



class MobMeleeLip(Scenario):
    """A recent melee swing, partial foot support and outward input over shallow lava."""
    id = "mob_melee_lip"
    tier = "gate"
    needs_victim = False
    duration = 24
    bot_kit = KIT_SWORD
    stop_on_kill = True

    def build(self, arena, ctx):
        arena.flat_field(half=14, grass=False)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"
        # A dry block ends at X 6. The centre of a 0.6-wide grounded player
        # can already be in the next column. Keep a floor under the lava.
        arena._fill(5, STAND_Y - 3, -4, 11, STAND_Y - 2, 4, "stone")
        arena._fill(6, STAND_Y - 1, -3, 10, STAND_Y - 1, 3, "air")
        arena._fill(6, STAND_Y - 2, -3, 10, STAND_Y - 2, 3, "lava")

    def drive_start(self, ctx):
        movement_trace.start(ctx, self.id)
        ctx.rcon.cmd("time set midnight")
        ctx.rcon.cmd("difficulty normal")
        ctx.rcon.cmd("kill @e[type=zombie]")
        ctx.rcon.cmd("scoreboard objectives add ucLipKills minecraft.killed:minecraft.zombie",
                     allow_reject=True)
        ctx.rcon.cmd(f"scoreboard players set {ctx.bot.name} ucLipKills 0")
        ctx.bot.py.call("resetRunCounters")
        # Put a single swing through the real mob controller.
        ctx.rcon.cmd(f"execute positioned 2.5 {STAND_Y} 0.5 summon zombie "
                     "run data merge entity @s {NoAI:1b,Health:1.0f,PersistenceRequired:1b}")
        ctx.geo["spawned"] = _zombie_count(ctx)
        # @test kill chooses an already tracked entity when the command runs.
        time.sleep(2)
        ctx.bot.cmd("@test kill")
        # Sampling once per Scenario loop left several seconds for the
        # old task to chase a dead zombie. Catch the actual kill instead.
        deadline = time.monotonic() + 10
        while ctx.rcon.score(ctx.bot.name, "ucLipKills") != 1:
            if time.monotonic() >= deadline:
                return
            time.sleep(0.10)
        killed = time.monotonic()
        if self.stop_on_kill:
            ctx.bot.cmd("@stop")
        while time.monotonic() - killed < 1:
            if str(ctx.bot.py.call("getRunnerStatus")).startswith("active=false"):
                ctx.geo["released"] = True
                break
            time.sleep(0.05)
        self.observe(ctx)
        ctx.geo["issued"] = ctx.geo["sequence"]
        # sillA landed 0.115 past the last full block. Reproduce the
        # footprint, then use an outward step instead of a second hit.
        ctx.rcon.cmd(f"tp {ctx.bot.name} 6.115 {STAND_Y} 0.5 -90 0")
        deadline = time.monotonic() + 1
        # A final look at the dead zombie can still rotate the player after
        # the correction. In brickGuard the first step pointed back inland.
        # Let the view settle before challenging the same unsupported edge.
        while ctx.geo.get("aligned", 0) < 2 and time.monotonic() < deadline:
            time.sleep(0.06)
            self.observe(ctx)
        ctx.geo["pressed"] = ctx.bot.py.call("holdKey", "forward", 550)
        ctx.geo["delay"] = round(time.monotonic() - killed, 3)

    def drive_tick(self, ctx, t):
        self.observe(ctx)

    @staticmethod
    def observe(ctx):
        g = ctx.geo
        for r in movement_trace.drain(ctx):
            if r["event"] != "end-client-tick" or "issued" not in g or r["seq"] <= g["issued"]:
                continue
            x, y, z = r["pos"]
            if "contact" not in g:
                if not (6.1 <= x < 6.3 and abs(z - 0.5) < 0.05 and r["ground"]
                        and abs(y - STAND_Y) < 0.01):
                    continue
                g["contact"] = (r["seq"], round(x, 3), r["age"])
            g["elapsed"] = r["age"] - g["contact"][2]
            if not r["ground"] or r["lava"] or y < STAND_Y - 0.01 or r["hp"] <= 0 or x >= 6.3:
                g.setdefault("lost", (r["seq"], round(x, 3), round(y, 3), r["lava"]))
            error = abs((r["yaw"] + 90 + 180) % 360 - 180)
            g["aligned"] = g.get("aligned", 0) + 1 if r["ground"] and error < 5 else 0
            if r["keys"][0] == "F" and error < 20:
                g["outward"] = g.get("outward", 0) + 1
                if r["keys"].endswith("C"):
                    g["braced"] = g.get("braced", 0) + 1
            g["rest"] = (g.get("rest", 0) + 1 if r["keys"] == "......." and r["ground"] else 0)

    def early_stop(self, ctx):
        return "lost" in ctx.geo or (ctx.geo.get("elapsed", 0) >= 70 and ctx.geo.get("rest", 0) >= 10)

    def drive_stop(self, ctx):
        try:
            self.observe(ctx)
        finally:
            super().drive_stop(ctx)

    def cleanup(self, ctx):
        try:
            movement_trace.stop(ctx)
        finally:
            super().cleanup(ctx)

    def judge(self, ctx):
        g = ctx.geo
        kills = ctx.rcon.score(ctx.bot.name, "ucLipKills")
        yield Criterion("one kill credited before the correction",
                        g.get("spawned") == 1 and kills == 1 and "issued" in g, f"kills={kills}")
        yield Criterion("target released before the test step",
                        bool(g.get("released") and 0 <= g.get("delay", 10) < 2),
                        f"stopCommand={self.stop_on_kill} released={g.get('released')} delay={g.get('delay')}")
        yield Criterion("grounded across the rim with outward input",
                        bool(g.get("contact") and g.get("pressed") and g.get("outward")),
                        f"contact={g.get('contact')} outward={g.get('outward')}")
        yield Criterion("sneak protected the outward step without losing support",
                        bool(g.get("braced") and g["braced"] == g.get("outward")
                             and "lost" not in g and ctx.deaths() == 0),
                        f"braced={g.get('braced')} lost={g.get('lost')}")
        yield Criterion("all movement keys released after melee",
                        g.get("elapsed", 0) >= 70 and g.get("rest", 0) >= 10,
                        f"elapsed={g.get('elapsed')} rest={g.get('rest')}")


class MobMeleeRelease(MobMeleeLip):
    """Same step after a kill, without a bench stop between the two."""
    id = "mob_melee_release"
    stop_on_kill = False


class MobTrioNoDamage(MobMelee):
    """THREE zombies at once, and the bot must not lose a single point of health.

    The user's acceptance criterion, in his words: tungsten must fight skilfully and PREDICT
    danger -- plan the route of the fight in advance and not let itself be hit even once.

    That is deliberately harsher than mob_melee, which passes while LOSING health (its min_hp
    check exists only to prove the bot took part). Here health is the whole point: winning while
    taking damage is a FAIL.
    """

    # ⛔ ON THIS COURSE THE COMBAT CONTROLLER ENGAGING IS ASSOCIATED WITH *MORE* DAMAGE.
    #
    # Recorded here because it contradicts the premise the whole mob-policy task (G-1.80) rests on
    # -- "wire tungsten's duelling engine into the mob fight and the damage will fall".
    #
    # The controller used to be unreachable here: split read 0/192 and 0/208 with ctl=0 every run,
    # the fight running entirely on the force field. After the ground-distance positioning fix it
    # engages sometimes, which is what made the comparison possible at all. Paired per run, n=7:
    #     ctl      1    5    0   62   31    0    0
    #     damage  9.0  6.0  0.0  6.0  3.0  3.0  0.0
    # Both ZERO-damage runs are ctl=0 runs, and the heaviest engagement took 6.0. That replicates an
    # earlier independent series (ctl 0/0/7/87 against damage 3.0/3.0/9.0/6.0), so it is now two
    # series and about eleven runs pointing the same way.
    #
    # It does NOT say the controller is bad -- this course is three zombies in contact, where the
    # force field's swat-everything-in-reach may simply suit the geometry better than spacing does.
    # What it says is that "more controller" is not the lever here, and any G-1.80 work must carry
    # its own damage measurement rather than assuming engagement implies improvement.
    id = "mob_trio"
    tier = "gate"
    duration = 120

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set midnight")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd("difficulty normal")
        ctx.rcon.cmd("kill @e[type=zombie]")
        # START THE FIGHT WHOLE. A run inherits whatever health the previous one left, and the
        # criterion is about damage taken HERE -- one run took zero damage and still failed the
        # gate because it walked in on 14 hearts from the run before.
        ctx.rcon.cmd(f"effect give {ctx.bot.name} minecraft:instant_health 1 10 true")
        time.sleep(0.5)
        ctx.bot.py.try_call("resetRunCounters")
        movement_trace.start(ctx, self.id)
        # Keep the original three directions and two seconds of live exposure.
        for x, z in ((5.5, 0.5), (-4.5, 3.5), (0.5, -5.5)):
            ctx.rcon.cmd(f"summon zombie {x} {STAND_Y} {z}")
        ctx.geo["spawned"] = _zombie_count(ctx)
        time.sleep(2)
        ctx.geo["issued_ms"] = time.time_ns() // 1_000_000
        ctx.bot.cmd("@test kill")

    def drive_tick(self, ctx, t):
        g = ctx.geo
        for row in movement_trace.drain(ctx):
            if row["event"] != "end-client-tick":
                continue
            if row["epochMs"] < g["issued_ms"]:
                g["hp_before_command"] = row["hp"]
            if row["hp"] < 20:
                g.setdefault("first_damage_ms", row["epochMs"] - g["issued_ms"])
            if "KillEntityTask" in row["tasks"]:
                g.setdefault("first_task_ms", row["epochMs"] - g["issued_ms"])
            if row.get("meleeGuard"):
                g.setdefault("first_swing_ms", row["epochMs"] - g["issued_ms"])

    def cleanup(self, ctx):
        movement_trace.stop(ctx)
        super().cleanup(ctx)

    def judge(self, ctx):
        g = ctx.geo
        yield Criterion("damage and engagement relative to the command", True,
                        f"pre_hp={g.get('hp_before_command')} first_damage_ms={g.get('first_damage_ms')} "
                        f"task_ms={g.get('first_task_ms')} melee_guard_ms={g.get('first_swing_ms')}",
                        gate=False)
        killed = _zombie_count(ctx) == 0
        ticks = _tung_ticks(ctx)
        hps = [s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None]
        low = min(hps) if hps else None

        # MEASURE THE THING THE FIGHT IS ACTUALLY MADE OF.
        # Eight combat hypotheses were judged on min_hp alone and every one of them landed inside
        # the run-to-run spread of that number: 2 to 11 out of 20 on the SAME build. An effect
        # smaller than about six health points is not detectable that way, so eight experiments
        # produced eight verdicts of "noise" and no mechanism.
        #
        # The series did establish one law -- damage tracks TIME IN CONTACT, because every policy
        # that lengthened the fight cost more health than it saved. Duration is therefore the
        # controllable quantity and min_hp is its consequence, so both get recorded. They do not
        # gate anything: the user's criterion is still zero damage. They exist so the NEXT
        # hypothesis can be judged on the mechanism it claims to change rather than on the number
        # it happens to end at.
        drops = 0.0
        prev = None
        for h in hps:
            if prev is not None and h < prev:
                drops += prev - h
            prev = h
        first_t = ctx.samples[0]["t"] if ctx.samples else None
        last_t = ctx.samples[-1]["t"] if ctx.samples else None
        duration = None if first_t is None else round(last_t - first_t, 1)

        yield Criterion("three zombies were spawned", ctx.geo.get("spawned") == 3,
                        f"count_at_spawn={ctx.geo.get('spawned')}")
        yield Criterion("all three are dead", killed, f"remaining={_zombie_count(ctx)}")
        yield Criterion("reached striking distance (tungsten took the legs)", ticks > 0,
                        f"mdTung total={ticks} split={_stat(ctx, 'mdTung')} "
                        f"ctl={_stat(ctx, 'ctl')} cq={_stat(ctx, 'cq')} mdFar={_stat(ctx, 'mdFar')} "
                        f"{_close_stats(ctx)} dodgeYield={_stat(ctx, 'dodgeYield')} latch={_stat(ctx, 'latch')} "
                        # WHERE IT SHOOTS FROM (count/mean/max), against dw's where-they-LAND. The
                        # mod has carried this since the release-range instrument went in and the
                        # course did not print it — the same dead-instrument shape this file has
                        # now been bitten by twice. A counter nobody reads does not exist.
                        f"arrows={_stat(ctx, 'arrows')} draws={_stat(ctx, 'draws')} "
                        f"band={_stat(ctx, 'band')} dodgeTask={_stat(ctx, 'dodgeTask')} "
                        f"dealt={_stat(ctx, 'dealt')} swingHits={_stat(ctx, 'swingHits')} dodgeDrive={_stat(ctx, 'dodgeDrive')} hop={_stat(ctx, 'hop')}")
        # THE CRITERION, MEASURED AS DAMAGE RATHER THAN AS LEFTOVER HEALTH.
        # min_hp answers "how healthy did it end up", which is not the question: a run that took
        # no damage at all failed this gate because it started on 14 hearts inherited from the
        # previous fight. The mod counts damage per tick, so ask that instead -- and only fall
        # back to min_hp if the counter cannot be read.
        exact_dmg = _stat(ctx, "dmgTaken")
        try:
            took = float(exact_dmg)
        except (TypeError, ValueError):
            took = None
        ok_zero = (took == 0.0) if took is not None else (low is not None and low >= 20.0)
        # ⛔ KNOW THE SPREAD BEFORE SPENDING A HYPOTHESIS ON THIS COURSE.
        # The header above records eight ideas judged on min_hp, whose spread is 2-11 out of 20,
        # all returning "noise". Switching to exact dmgTaken made the INSTRUMENT precise and did
        # NOT make the course quiet: on one build, one day, at a healthy frame rate, this number
        # read 3, 3, 6, 9, 12, 15, 17 and 18. A three-point difference is inside that by a factor
        # of five.
        #
        # So n=2 and n=3 comparisons here — which is what a ninth, tenth and eleventh hypothesis
        # will reach for — cannot resolve anything at all. Budget n>=6 an arm, the way the duels
        # are budgeted (docs/features/PVP_SUITE.md), or do not run the experiment.
        yield Criterion("the bot took ZERO damage", ok_zero,
                        f"damage={exact_dmg} min_hp={low}")
        # The mod counts damage EVERY TICK; the sampled figure is kept beside it so the gap
        # between them stays visible (5 samples caught 3 points of a 9-point loss).
        exact = _stat(ctx, "dmgTaken")
        yield Criterion("damage taken (recorded, not gated)", True,
                        f"exact={exact} sampled_drop={round(drops, 1)} min_hp={low}", gate=False)
        yield Criterion("fight duration (recorded, not gated)", True,
                        f"{duration}s over {len(ctx.samples)} samples", gate=False)
        # ⛔ THE COUNTERS THIS COURSE HAS NEVER READ, AND EIGHT HYPOTHESES DIED WITHOUT THEM.
        # The note above records the cost: eight combat ideas judged on min_hp alone, whose spread
        # is 2 to 11 out of 20 on ONE build, so all eight came back "noise" and none named a
        # mechanism. Meanwhile TriggerBot has counted every reason it declines to swing since
        # before that series started, and no mob course has ever printed it.
        #
        # crowd= is armHold/crowdEsc/crowdPlan: ticks held off because a loaded arm was in range,
        # ticks the fight was treated as a CROWD rather than a duel, and ticks the crowd planner
        # chose the step. Against THREE zombies those three are the whole policy under test, and
        # until now they were unreachable -- they existed in CombatController and were never
        # exposed over py4j at all.
        ok_gs, gs = ctx.bot.py.try_call("gateStats")
        yield Criterion("swing gates (recorded, not gated)", True,
                        str(gs) if ok_gs and gs else "unreadable", gate=False)
        # ⛔ ctl IS THE DISCRIMINATOR; THE crowd= TRIO IS NOT AND NEVER WAS.
        # armHold/crowdEsc/crowdPlan are declared in CombatController with javadoc describing what
        # they would mean and NOTHING INCREMENTS THEM -- same shape as lastSwingMs. So crowd=0/0/0
        # is not evidence of anything, and reading it as "the crowd policy never ran" was wrong.
        # The aim counters are no better on their own: they sit inside `if (combatRotatesEnabled)`,
        # so they read zero whenever that flag is off, whether or not the controller ticked.
        #
        # ctl (controlTicks) increments unconditionally once close-quarters control runs, and
        # cq is its entry/no-LOS split. Those two answer the actual question: does CombatController
        # drive this fight at all, or does the mob path belong entirely to altoclef's kill task?
        yield Criterion("controller ran? (recorded, not gated)", True,
                        f"ctl={_stat(ctx, 'ctl')} cq={_stat(ctx, 'cq')} "
                        f"lowHp={_stat(ctx, 'lowHp')} hurt={_stat(ctx, 'hurt')}", gate=False)


# ⛔ WHAT IS ALREADY KNOWN ABOUT WHY THIS FAILS, so the next pass does not re-derive it.
# The dodge is LIVE, not dead machinery: DodgeProjectilesTask is instantiated at
# MobDefenseChain:472, gated on `isDodgeProjectiles() && projectileIsClose`, and this course's own
# counters show that branch returning 46 and 167 times a run (mdRet slot 3). It fires, repeatedly,
# and the bot still takes 15-17 damage — four to six arrows — over a 12.5 block approach.
#
# THE TENSION, and it is why "dodge harder" is not obviously the fix: on safe ground the dodge
# turns the bot PERPENDICULAR and sprint-jumps. The bot is at the same time trying to CLOSE those
# 12.5 blocks. Every dodge is a step not taken toward the skeleton, the approach lengthens, and
# mob_trio established on this same suite that damage tracks TIME IN CONTACT. So dodging more may
# cost more arrows, not fewer. closest_gap read 4.60 and 2.82, so it does arrive.
#
# ⛔ INSTRUMENTED, AND IT IS "TOO EAGER". DamageWatch had the answer all along and no mob course
# read it: dw = hits/damage/gapMean/gapMax/rangedHits/deathsSeen, where the gap is the distance to
# the nearest living entity AT THE MOMENT each hit landed. Four runs:
#     5/20.0/8.08/11.17/5/1     4/17.0/5.63/9.34/3/0
#     5/20.0/7.13/13.55/3/1     5/20.0/4.84/9.20/2/1
# Every arrow lands at a mean gap of 4.8 to 8.1 blocks, maxima to 13.6 — during the APPROACH, not
# in close quarters. And closest_gap reads 4.31, 5.19, 5.57, 7.53: over a whole run the bot never
# gets near a skeleton it was sent to kill, with kaTung=0/0/0/0 — the kill task never engages.
#
# WHICH BRANCH DOES IT. (SUPERSEDED as of the ARENA_HALF=30 change below — this paragraph
# describes the course as it was at half=14, where the fight happened at the rim by construction.
# It is kept because it is how the danger-zone arm was identified, and the reading was confirmed
# later by `danger` dominating `reposition` in every run. Whether the arm still drives the bot on
# the widened field is now an open question, not a settled one.)
# That arena was flat_field(half=14) and the skeleton spawns at 12.5, so the
# fight happened NEAR THE RIM — and WorldHelper.isDangerZone returns true wherever fewer than five
# of the twenty-five blocks under a 5x5 around the feet are solid. So the danger-zone arm of the
# dodge is the live one, and it hands control to DodgeProjectilesTask, a PATHING task whose whole
# job is to hold ARROW_KEEP_DISTANCE away from projectiles. The bot is not failing to close; it is
# being driven away, correctly, by a task doing exactly what it says.
#
# (The other arm is dead: suggestedProjectileRotation is assigned only inside onPlayerItemUse,
# which is wrapped in `if (false && ...)`. I made that arm yield instead of holding priority,
# measured it, and found it INERT — mdRet2 kept incrementing, which is how the danger-zone arm was
# identified as the live one. Reverted unshipped.)
#
# ⛔ AND "MAKE THE DODGE YIELD TO THE KILL ORDER" IS REFUTED. That looked like the obvious
# resolution: a bot sent to KILL a skeleton cannot also run ARROW_KEEP_DISTANCE from its arrows, so
# let the dodge ignore projectiles fired by the current kill target and keep it for everything else.
# Built it properly -- owner id carried on CachedProjectile, kill target published by
# AbstractKillEntityTask, the chain skipping that shooter's arrows. Healthy runs:
#     with the dodge (baseline)   dmgTaken 20, 13, 16, 20        mean 17.25
#     dodge yielding              dmgTaken 19, 40, 65, 20, 20    mean 32.8
# Nearly double, one run at 65 damage over 17 hits. Reverted unshipped.
#
# THE USEFUL PART: that quantifies the dodge. It roughly HALVES incoming damage, so it is earning
# its keep and "it is too eager" is only half true — it costs the approach and pays for it. What it
# cannot do is get anywhere near the one-point bar.
#
# ⛔ AND THE PREDICTIVE DODGE WAS BUILT AND MEASURED TOO — BIMODAL, NOT BETTER ON AVERAGE.
# Two changes together, because either alone is inert: (1) isDangerZone looked only ONE block down,
# so any jump -- and the bot jumps constantly, for crits and for the rush -- read the whole 5x5 as
# air and returned "danger" on solid flat ground, which is what kept routing the dodge to its
# keep-distance pathing arm; fixed by accepting y-1 OR y-2. (2) suggestedProjectileRotation
# computed for real from the arrow's cached velocity -- perpendicular in the horizontal plane is
# (-vz, vx) -- so the safe-ground arm finally had a direction to run.
#     baseline (pathing dodge)   dmgTaken 20, 13, 16, 20            mean 17.25
#     predictive dodge           dmgTaken 37, 24, 9, 8, 9, 27       mean 19.0
# No better on average, so it was reverted. BUT LOOK AT THE SPLIT: three runs at 8-9 damage, the
# best this course has ever recorded, and three at 24-37. It is bimodal, not noisy-around-a-mean.
#
# THAT SWITCH WAS TESTED AND IT IS NOT THE SIDE. The fixed-side implementation was replaced by one
# that scores BOTH perpendiculars by the ground under them -- four blocks along each, count the
# floor -- and takes the better, on the theory that both dodge equally and only one keeps the bot
# on the island (bow_flee's lesson about cornering on a rim).
#     first six    dmgTaken 39, 0, 16, 11, 5, 8      mean 13.2   <- and a PASS at 29.5 fps
#     next six     dmgTaken 11, 24, 8, 29, 52, 3     mean 21.2
#     all twelve                                     mean 17.2   vs baseline 17.25
# Identical to the baseline. The first block was simply the favourable half, and the n>=12 rule
# this file already carries is what caught it -- at n=6 it looked like the best variant yet.
#
# ⛔ SO THREE DODGE VARIANTS NOW MEASURE THE SAME: pathing keep-distance 17.25, predictive with a
# fixed side 19.0, predictive with the side chosen for ground 17.2. The dodge geometry is not the
# lever. What HAS been established is that removing the dodge doubles the damage (32.8), so it is
# load-bearing, and that a single run can reach 0 -- twice now -- so nothing structural forbids it.
# The next hypothesis should not be a fourth way to choose a direction.
#
# So neither dodging more nor dodging less reaches the criterion, and the only option left is the
# one the course was written for: AVOID the arrow rather than survive it. That is the safe-ground
# arm — LookHelper.lookAt(suggestedProjectileRotation) then sprint-jump perpendicular — which is
# dead because suggestedProjectileRotation is assigned only inside onPlayerItemUse, wrapped in
# `if (false && ...)`. Implementing a predictive dodge there is the remaining work, and it is a
# feature, not a tweak. Judge on exact dmgTaken, not min_hp, at n>=6 an arm; this course spans
# 4 to 65.


class SkeletonDodge(MobMelee):
    """One skeleton. The arrow has to be dodged BEFORE it lands, not survived after.

    The user's harder criterion: work out the arrow's flight and step off the line in advance.
    Winning while being shot is not what is being asked for, so damage taken is the gate here as
    well -- with one point of slack, because a skeleton that spawns already drawing can land the
    first arrow before any policy could react, and the test should measure the dodging rather
    than the spawn.
    """

    # ⛔ HOW BIG AN ARM THIS COURSE NEEDS, COMPUTED RATHER THAN GUESSED (2026-08-12).
    # Arrows landed = (20 - min_hp)/4. Pooling the repaired course's baseline with the fixed build,
    # n=14: mean 1.46, sd 1.20. For a two-arm comparison at 2 sigma, n per arm = 8*sd^2/delta^2:
    #
    #     delta 0.3 arrows -> n >= 128      delta 0.7 -> n >= 24
    #     delta 0.5 arrows -> n >=  46      delta 1.0 -> n >= 12
    #
    # THIS IS WHY SO MANY PASSES HERE "MEASURED NOTHING": at six runs an arm the smallest visible
    # difference is about 1.4 arrows, so every subtle change was unmeasurable by construction and
    # the readings that looked promising were noise.
    #
    # The consolation is that the TARGET effect is large. The gate wants min_hp >= 19, i.e. ZERO
    # arrows, against a mean of 1.46 — so what has to be shown is a ~1.5-arrow move, and that is
    # visible at n=12 an arm. Do not spend runs chasing 0.3; only a big effect can turn this green.
    #
    # ⛔ AND THE SAME-SESSION SPREAD IS FAR TIGHTER, WHICH MAKES PINNED PAIRS CHEAP (2026-08-12).
    # The sd above (1.20) is POOLED ACROSS SERIES. Measured inside a single session, on the twelve
    # runs of a pinned A/B's baseline arm:
    #
    #     same session, flag off   n=12   mean 1.19   sd 0.37
    #     pooled across series     n=14   mean 1.46   sd 1.20
    #
    # Same course, same build — three times the spread, purely from measuring across sessions.
    # That is rule 4j quantified, and it cuts both ways:
    #   * a CROSS-SESSION comparison needs n>=46 an arm to see half an arrow, which is why every
    #     build-against-build result this repo has quoted at 1.4-2.1 sigma later evaporated;
    #   * a PINNED SAME-SESSION pair needs only n>=5 an arm for the same half arrow
    #     (8*0.37^2/0.5^2), so an honest experiment here costs about twenty minutes, not two hours.
    # Run pairs. Never compare a fresh build against yesterday's number.
    #
    # ⛔ THE RULER FOR THIS COURSE, CHARACTERISED AT LAST (checklist 4b step 1, never done here).
    #
    # min_hp over n=53 runs on the current build, pooled across every series:
    #     median 16.0   IQR 12-16   range 4-20   passes (>=19) 9/53 = 17%
    #     values cluster: 20 x9, 16 x16, 12 x11, then 8/7/5/4
    #
    # Those clusters are ARROWS LANDED. A skeleton arrow takes about 4, so 20 -> 0 arrows,
    # 16 -> 1, 12 -> 2, 8 -> 3. The course's honest statistic is therefore a small integer COUNT
    # per run, not a coin flip -- and mean-arrows-landed uses the whole distribution where pass/fail
    # uses only the >=19 tail.
    #
    # WHY THIS MATTERS: five careful hypotheses this session each cost an hour and returned nothing
    # readable, and one was shipped on a favourable 5/13 that the next series contradicted at 1/12.
    # At a 17% pass rate, separating these effects on PASS COUNTS needs n>=30 an arm. On mean arrows
    # landed -- values 0-4, tight clusters -- n=12 resolves a half-arrow shift. Compare on that, and
    # on mdRet2 (ticks under arrow threat, 5-196 a run), NOT on how many runs went green.
    #
    # The gate stays exactly as it is. It answers its own question correctly; it just must not be
    # the number a before/after is judged on (checklist 4i.5).
    id = "mob_skeleton"
    tier = "gate"
    duration = 120

    # ⛔ THIS COURSE NEEDS A WIDER ISLAND THAN THE MELEE ONE, AND THE INHERITED half=14 WAS
    # CORRUPTING BOTH SIDES OF THE MEASUREMENT.
    #
    # The skeleton spawns at x=12.5 and the inherited rim sits at 14 -- one and a half blocks
    # behind it -- on a platform floating over the void. Measured on four runs once the sampler
    # was fixed, the skeleton's last known position was x=13.7 in EVERY run where it was seen at
    # all: a bow mob backs away from an approaching enemy, and here "away" ends at the edge.
    #
    # Two separate corruptions follow, and they push the score in OPPOSITE directions:
    #
    #  1. THE SKELETON LEAVES INSTEAD OF LOSING. Landed swings against the verdict, same series:
    #         FAIL min_hp=13   3 landed        FAIL min_hp=12   3 landed
    #         PASS min_hp=20   2 landed        FAIL min_hp=20   1 landed, never observed alive
    #     A skeleton has 20 HP and does not die to one swing. The runs scoring a PERFECT min_hp
    #     are the runs where the bot barely touched it -- it went over the edge, and a skeleton
    #     in freefall cannot shoot. The course's own pass condition was being met by the target's
    #     removal, which is the opposite of what it claims to measure.
    #
    #  2. THE BOT FIGHTS THE RIM, NOT THE ARCHER. WorldHelper.isDangerZone is true wherever fewer
    #     than five of the twenty-five blocks under a 5x5 around the feet are solid, so it is true
    #     along the whole edge. In the aim stats, `reposition` is fed by `danger` in every run:
    #         danger = 218 / 98 / 83 / 76
    #     The bot's movement here is dominated by edge avoidance, correctly, and any dodge policy
    #     measured on this course was being scored through that.
    #
    # So the field is widened for THIS course only -- the approach stays exactly 12 blocks and the
    # kit, spawn, timings and gates are all untouched -- purely so the fight happens in open ground
    # instead of against a cliff. mob_melee and mob_trio keep half=14 deliberately: they are melee
    # courses whose numbers are already characterised at that size.
    #
    # ⛔ RULE 4j APPLIES TO THIS CHANGE: it alters the course, so every number recorded on
    # mob_skeleton BEFORE this line -- including the 17% pass rate and the 53-run ruler above --
    # is measured on a different course and must NOT be compared against runs after it.
    ARENA_HALF = 30

    def build(self, arena, ctx):
        arena.flat_field(half=self.ARENA_HALF, grass=False)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"
        ctx.geo["fps"] = []

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set midnight")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd("difficulty normal")
        ctx.rcon.cmd("kill @e[type=skeleton]")
        # NO HEALTH TOP-UP HERE, AND THE REASON IS WORTH KEEPING. One was added on the theory that
        # this course inherits health from the previous run -- mob_trio carries exactly that line.
        # It is REDUNDANT: Actor normalisation already runs `effect clear` + instant_health before
        # every course (actors.py:176), so the bot starts whole regardless.
        #
        # What actually produced the puzzle: dmgTaken=0.0 alongside min_hp=16.0 in the same run.
        # That is not inherited health, it is DamageWatch UNDERCOUNTING -- the checklist already
        # records that its total does not reconcile and is only trustworthy as a ratio between two
        # sides measured the same way (rule 4i.4). So min_hp is the HONEST damage figure on this
        # course and dmgTaken is not, which is the opposite of what the criterion comment below
        # assumes. Do not re-gate this course on dmgTaken.
        ctx.bot.py.try_call("resetRunCounters")
        # Far enough that it shoots rather than melees -- the point is the arrow.
        #
        # ⛔ SPAWNED INERT, AND THIS IS CHECKLIST RULE TWO. The skeleton used to be summoned live,
        # followed by sleep(2) before the task was issued -- and an IDLE BOT TICKS NO CHAINS
        # (TaskRunner.tick opens with `if (!active) return;`, and `active` stays false until a user
        # task starts). So for two seconds a live skeleton shot at a bot whose mob defence, dodge
        # and force field were all switched off. A skeleton fires about every two seconds, so the
        # course was handing over almost exactly one free arrow that no policy could ever answer.
        #
        # The evidence it was doing so: on the runs that take a single hit, DamageWatch puts that
        # hit at gap 9.48 / 9.37 / 9.20 / 9.13 -- clustered at the very start of a twelve-block
        # approach, which is where an arrow launched during the dead window arrives.
        #
        # NoAI parks it for the tracker's benefit (the tracker lags a summon by about a second,
        # which is what the sleep was for) and it is switched on the moment the fight is ordered.
        # The bot still has to cross twelve blocks under fire -- nothing about the difficulty of
        # the course changes, only the two seconds where nothing of the bot was running.
        # ⛔ AND THE BOW MUST BE GIVEN BY HAND ONCE ANY NBT IS SUPPLIED. SummonCommand only calls
        # MobEntity.initialize() when the summon carries NO nbt, and initialize() is what equips a
        # skeleton. So `summon skeleton {NoAI:1b}` produces an UNARMED skeleton -- measured:
        #     plain summon        equipment: {mainhand: {id: "minecraft:bow", ...}}
        #     with {NoAI:1b}      Found no elements matching equipment
        # That is how this course briefly went 6/6 at min_hp=20 against something that could not
        # shoot. The "actually fought back" gate below now makes that failure loud instead of green.
        # ⛔ PersistenceRequired STOPS THE TARGET FROM SIMPLY LEAVING.
        # "The skeleton is dead" and early_stop both test one thing: has the entity stopped
        # existing. Vanilla gives a hostile mob two ways to do that WITHOUT losing a fight -- the
        # void, and DESPAWNING beyond 32 blocks from the player. Widening this arena removed the
        # first and made the second MORE likely, because the skeleton now has room to keep backing
        # away (last seen at x=20.5 in one run, from a spawn at 12.5). The signature is a run that
        # scores perfectly while the bot barely fought: min_hp=20 with only TWO swings landing,
        # against a 20 HP target that does not die to two. PersistenceRequired:1b removes the
        # despawn path outright, so a skeleton that is gone was killed.
        ctx.rcon.cmd(f"summon skeleton 12.5 {STAND_Y} 0.5 "
                     '{NoAI:1b,PersistenceRequired:1b,'
                     'equipment:{mainhand:{id:"minecraft:bow",count:1}}}')
        time.sleep(2)
        # `@test kill` targets ZOMBIES only, so it started nothing here and the bot stood and
        # was shot with every defence-chain counter at zero. This one takes the nearest hostile.
        ctx.bot.cmd("@test killhostile")
        ctx.rcon.cmd("data merge entity @e[type=skeleton,limit=1] {NoAI:0b}",
                     allow_reject=True)
        # ⛔ ONE GUARANTEED SAMPLE, BEFORE THE FIGHT CAN END. The void gate below demands a real
        # last-known position rather than "no fall proved", which is right — but the sampling that
        # feeds it is opportunistic, and a fast clean kill leaves no polls at all. A run that landed
        # min_hp=20.0, the best outcome this course can produce, was failed for last_seen=None.
        # Sampling here means there is ALWAYS evidence: the fight cannot end before the summon.
        self._watch_skeleton(ctx)
        # PROVE THE AI CAME BACK ON. A false green already happened here once: the skeleton was
        # summoned inert, the re-enable silently did not take, and six runs passed at min_hp=20
        # against a statue (dw=0/0/0/0/0/0, dodgeDrive=0). NoAI reads back ABSENT when false --
        # Minecraft omits default values -- so "no elements matching" is the healthy answer.
        ctx.geo["noai_after"] = str(ctx.rcon.cmd(
            "data get entity @e[type=skeleton,limit=1] NoAI", allow_reject=True))
        ctx.geo["equip_after"] = str(ctx.rcon.cmd(
            "data get entity @e[type=skeleton,limit=1] equipment", allow_reject=True))
        # Read the despawn guard back too. Unlike NoAI, this one is only healthy when PRESENT --
        # 1b is not the default, so it survives the readback as an explicit value.
        ctx.geo["persist_after"] = str(ctx.rcon.cmd(
            "data get entity @e[type=skeleton,limit=1] PersistenceRequired", allow_reject=True))

    def _watch_skeleton(self, ctx):
        """Record where the skeleton is. Returns its position, or None if it could not be read.

        ⛔ THIS LIVES OFF early_stop's POLL, NOT off drive_tick's two-second cadence.
        The first version of this sampler hung off `drive_tick` behind `int(elapsed) % 2`, and it
        produced NOTHING: every run printed `closest_gap=None`, and the void check below read
        `last_seen=None min_y=None`. These runs early-stop as soon as the skeleton dies -- `fps
        samples=1` -- so a two-second sampler frequently never fires at all. An instrument that
        silently collects no data is worse than no instrument: `closest_gap=None` was read for
        several sessions as "the bot never gets close" when it actually meant "never measured".
        early_stop polls continuously for as long as the skeleton exists, so hanging the sample
        there gives a fresh last-known position right up to the tick it vanishes.
        """
        out = ctx.rcon.cmd("execute in minecraft:overworld run data get entity "
                           "@e[type=skeleton,limit=1] Pos", allow_reject=True)
        m = re.search(r"\[([-0-9.]+)d, ([-0-9.]+)d, ([-0-9.]+)d\]", str(out or ""))
        if not m:
            return None
        sx, sy, sz = float(m.group(1)), float(m.group(2)), float(m.group(3))
        ctx.geo["skel_last"] = [round(sx, 1), round(sy, 1), round(sz, 1)]
        ctx.geo["skel_polls"] = ctx.geo.get("skel_polls", 0) + 1
        # ⛔ AND ITS HEALTH, BECAUSE "GONE" STILL DOES NOT SAY "KILLED".
        # Three runs have now ended with the skeleton unobserved and the bot untouched while only
        # one or two swings landed -- against a 20 HP target that does not die to that. Persistence
        # closed the despawn path and the wider field closed the void one, so something else ends
        # those runs. The last health reading separates the cases without any more guessing: a
        # skeleton last seen at 6 HP was being killed, one last seen at 20 was not.
        hp = ctx.rcon.cmd("execute in minecraft:overworld run data get entity "
                          "@e[type=skeleton,limit=1] Health", allow_reject=True)
        mh = re.search(r"([0-9.]+)f?\s*$", str(hp or "").strip())
        if mh:
            try:
                ctx.geo["skel_last_hp"] = float(mh.group(1))
            except ValueError:
                pass
        lo = ctx.geo.get("skel_min_y")
        if lo is None or sy < lo:
            ctx.geo["skel_min_y"] = sy
        return (sx, sy, sz)

    def drive_tick(self, ctx, elapsed):
        super().drive_tick(ctx, elapsed)
        # DOES THE BOT EVER CLOSE? dte says inRange was false on all 1948 evaluations, which splits
        # into two completely different faults: the approach never moves the body, or it does and the
        # reach test is wrong. Sampling the actual gap answers it without touching any code.
        pos = self._watch_skeleton(ctx)
        s_ = ctx.samples[-1] if ctx.samples else None
        b = s_.get("bot") if s_ else None
        if not pos or not b:
            return
        sx, sy, sz = pos
        d = ((b[0] - sx) ** 2 + (b[1] - sy) ** 2 + (b[2] - sz) ** 2) ** 0.5
        best = ctx.geo.get("min_gap")
        if best is None or d < best:
            ctx.geo["min_gap"] = d
        # (Where it was standing is recorded by _watch_skeleton above, for the void gate in judge.)

    def early_stop(self, ctx):
        gone = "Count:" not in ctx.rcon.cmd("execute if entity @e[type=skeleton]",
                                            allow_reject=True)
        # Sample while it still exists: the poll immediately before it vanishes is the evidence
        # that decides whether it was killed on the arena or fell off the island.
        if not gone:
            self._watch_skeleton(ctx)
        return gone

    def judge(self, ctx):
        alive = "Count:" in ctx.rcon.cmd("execute if entity @e[type=skeleton]", allow_reject=True)
        ticks = _tung_ticks(ctx)
        hps = [s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None]
        low = min(hps) if hps else None

        yield Criterion("the skeleton is dead", not alive, f"alive={alive}")
        # ⛔ "DEAD" AND "FELL OFF THE ISLAND" ARE THE SAME OBSERVATION, AND ONLY ONE OF THEM COUNTS.
        # The gate above and early_stop both ask a single question -- has the entity stopped
        # existing -- and the void answers it just as well as the bot's sword does. See drive_tick:
        # the skeleton spawns 1.5 blocks from the rim of a floating platform and backs away from an
        # approaching enemy. A skeleton that walked off scores this course GREEN at min_hp=20,
        # because a skeleton in freefall does not shoot. That is a fight that never happened being
        # recorded as the best possible outcome, so it is GATED rather than merely noted.
        # ⛔ AND IT DEMANDS POSITIVE EVIDENCE -- "no data" IS NOT A PASS.
        # Written the obvious way (`not fell`) this criterion could not fail: the first version
        # sampled from drive_tick, collected nothing on these short runs, and passed four runs out
        # of four on `last_seen=None`. That is the same shape as the dead `awake` half fixed
        # earlier in this file -- a gate that reports green because it never looked. So the test is
        # "it was seen alive ON the arena", which a missing sample fails, loudly and correctly.
        edge = float(self.ARENA_HALF)
        # ⛔ THIS GATE NOW FAILS THE BEST RUNS, AND IT IS MY DOING (2026-08-13).
        # I hardened it to demand POSITIVE evidence (a real last_seen, not merely "no fall proved"),
        # which was right. What I did not do was guarantee the evidence gets collected. Run 4 of the
        # 26-launch series read min_hp=20.0 — not a single arrow landed, the best possible outcome —
        # and still FAILED here with last_seen=None, because the watcher never sampled the skeleton
        # before it died. The faster and cleaner the fight, the fewer polls it leaves behind, so the
        # gate penalises exactly the runs the course is trying to produce.
        # THE FIX IS RELIABLE SAMPLING, NOT A WEAKER GATE: take one sample at setup right after the
        # summon and keep the per-poll sampling, so there is always a last known position and the
        # "on the arena vs in the void" question stays answerable. Do NOT relax it to accept None —
        # that is the hole this hardening closed in the first place.
        # Left unchanged while the series that found it was still running: editing a criterion under
        # a live measurement makes its two halves incomparable.
        last = ctx.geo.get("skel_last")
        floor_y = ctx.geo.get("skel_min_y")
        polls = ctx.geo.get("skel_polls", 0)
        fell = (floor_y is not None and floor_y < STAND_Y - 3.0) or (
            last is not None and (abs(last[0]) > edge or abs(last[2]) > edge))
        yield Criterion("the skeleton died on the arena, not in the void",
                        last is not None and not fell,
                        f"last_seen={last} last_hp={ctx.geo.get('skel_last_hp')} "
                        f"min_y={floor_y} polls={polls} floor={STAND_Y} edge=+-{edge}")
        # ⛔ THE COURSE MUST NOT PASS AGAINST A STATUE. See drive_start: an inert skeleton once
        # gave six straight passes at min_hp=20. If nothing was ever shot at us, this course
        # measured nothing, so it is GATED rather than recorded.
        # KILL SPEED IS THE REMAINING LEVER AND IT WAS UNMEASURED HERE. mob_trio prints this line
        # and mob_skeleton never did, so whether crits land on this course -- which decides a
        # 4-swing kill against a 3-swing one, and therefore whether the skeleton gets a shot off
        # during the melee -- was pure guesswork.
        ok_gs, gs = ctx.bot.py.try_call("gateStats")
        yield Criterion("swing gates (recorded, not gated)", True,
                        str(gs) if ok_gs and gs else "unreadable", gate=False)
        # ⛔ THIS GATE ASKS WHETHER THE SKELETON *COULD* FIGHT, NOT WHETHER IT LANDED A HIT.
        # The first version tested dw hits > 0 and therefore FAILED THE PERFECT RUN: a run that
        # took min_hp=20.0 with dw=0/0/0/0/0/0 -- nothing landed on the bot at all -- was marked
        # red by the very gate meant to catch a defenceless target. A criterion that punishes the
        # outcome the course exists to reward is worse than no criterion.
        # Armed-and-awake is the honest test of the statue bug, and it is read from the server.
        # ⛔ COULD THE BOT HAVE KILLED IT AT ALL? ARITHMETIC, NOT INFERENCE.
        # KIT_SWORD is an iron sword: 6 damage, 9 on a crit. A skeleton has 20 HP, so the kill
        # needs FOUR plain hits, or three with a crit among them. That makes "the target is gone"
        # checkable against what the bot actually landed — which is how the void and despawn false
        # greens were caught (a PASS with two landed swings is 12 damage against a 20 HP mob).
        # RECORDED, NOT GATED: Minecraft scales damage by swing charge, chargeMean runs 0.95-1.00
        # here, and the force field can contribute — so this is an estimate with a soft edge. A
        # hard threshold on a soft number would manufacture red runs, which is the opposite of
        # the point. It is here to make an impossible kill VISIBLE, not to fail the run.
        sw_txt = str(gs) if ok_gs and gs else ""
        m_ok = re.search(r"passed=(\d+)", sw_txt)
        if m_ok:
            m_cr = re.search(r"crits=(\d+)", sw_txt)
            landed = int(m_ok.group(1))
            crits = int(m_cr.group(1)) if m_cr else 0
            dealt = max(0, landed - crits) * 6 + crits * 9
            yield Criterion("damage the bot can account for (recorded, not gated)", True,
                            f"landed={landed} crits={crits} => ~{dealt} of 20 HP"
                            + (" — SHORT, something else finished it" if dealt < 20 else ""),
                            gate=False)
        armed = "bow" in str(ctx.geo.get("equip_after", ""))
        # ⛔ THIS TEST USED TO BE UNABLE TO FAIL, WHICH IS WORSE THAN NOT HAVING IT.
        # It read: "NoAI" not in readback or "no elements" in readback.
        #   healthy -> "Found no elements matching NoAI" -> contains "NoAI", clause 1 False,
        #              clause 2 True  -> passes. Right, but by luck.
        #   BROKEN  -> "<name> has the following entity data: 1b" -> no "NoAI" anywhere,
        #              clause 1 True   -> ALSO passes. Wrong: it passes exactly when it should fail.
        # Minecraft omits default values, so NoAI ABSENT is the healthy answer and the only thing
        # worth testing. Anything else -- including the tag coming back set -- is a statue.
        awake = "no elements" in str(ctx.geo.get("noai_after", ""))
        # And it must be unable to walk out of the test: see the summon. "1b" present is healthy,
        # "no elements" means the flag did not take and a disappearance proves nothing.
        persistent = "1b" in str(ctx.geo.get("persist_after", ""))
        yield Criterion("the skeleton was armed, awake and could not despawn",
                        armed and awake and persistent,
                        f"equip={ctx.geo.get('equip_after')} noai={ctx.geo.get('noai_after')} "
                        f"persist={ctx.geo.get('persist_after')}")
        yield Criterion("reached striking distance (tungsten took the legs)", ticks > 0,
                        f"mdTung total={ticks} split={_stat(ctx, 'mdTung')} "
                        f"ctl={_stat(ctx, 'ctl')} cq={_stat(ctx, 'cq')} mdFar={_stat(ctx, 'mdFar')} "
                        f"{_close_stats(ctx)} dodgeYield={_stat(ctx, 'dodgeYield')} latch={_stat(ctx, 'latch')} "
                        # WHERE IT SHOOTS FROM (count/mean/max), against dw's where-they-LAND. The
                        # mod has carried this since the release-range instrument went in and the
                        # course did not print it — the same dead-instrument shape this file has
                        # now been bitten by twice. A counter nobody reads does not exist.
                        f"arrows={_stat(ctx, 'arrows')} draws={_stat(ctx, 'draws')} "
                        f"band={_stat(ctx, 'band')} dodgeTask={_stat(ctx, 'dodgeTask')} "
                        f"dealt={_stat(ctx, 'dealt')} swingHits={_stat(ctx, 'swingHits')} dodgeDrive={_stat(ctx, 'dodgeDrive')} hop={_stat(ctx, 'hop')}")
        # ⛔ THIS LABEL AND THIS THRESHOLD DISAGREE, AND THE THRESHOLD IS THE STRICTER ONE.
        # min_hp >= 19.0 permits ONE point of damage. A skeleton arrow on normal difficulty does
        # 2-5, so the arithmetic demands "no arrow ever landed" while the label says "at most one".
        # The label is unreachable as written, and dw.rangedHits below already counts the exact
        # thing the label describes.
        #
        # LEFT ALONE DELIBERATELY, with the numbers that decided it. Gating on rangedHits <= 1
        # instead would pass 7 of these 13 runs -- it turns a red gate into a coin:
        #     rangedHits   1 3 0 4 0 1 1 2 1 0 2 2 4
        #     min_hp      12 8 17 4 17 13 7 2 15 12 5 12 4
        # Relaxing a gate to a coin in the same pass that is trying to move that gate is
        # indistinguishable from tuning to pass, however good the justification, so the decision
        # belongs to a pass that is not holding the result. What IS established: the course's
        # other two criteria (the skeleton dies, tungsten takes the legs) now pass in every run,
        # so min_hp is the only thing keeping it red.
        # ⛔ AND THE GREEN DID NOT HOLD: 0 of 9 valid runs passed on the very next series (2026-08-13).
        # Twelve launches with the DamageWatch fix deployed: min_hp 12, 16, 16, 15, 16, 8, 16, 11,
        # 16, 4 — mean 1.75 arrows, squarely in line with the historical 1.46-1.67 and nowhere near
        # the 0.60 that produced the two passes. The green was a draw from the tail, exactly as the
        # note below predicted, and anyone reading the PASS lines without this paragraph would
        # conclude the course was fixed.
        #
        # ⭐ WHAT DID IMPROVE, MEASURABLY: the invalid rate fell from ~50% (7/14, then 6/13, then
        # 10/16) to 2 of 11 once the mod-side fix was deployed. Runs stop being thrown away for a
        # post-kill scratch, so a 12-run arm now costs ~15 launches instead of ~24. That is the
        # first change all day that made the NEXT measurement cheaper rather than just better
        # understood.
        #
        # ⛔⭐ THE COURSE HAS BEEN GREEN. TWICE, ON THE SHIPPED BUILD (2026-08-13).
        # Runs 5 and 11 of a 16-launch series: min_hp=20.0, no arrow landed, no criterion failed,
        # "=> mob_skeleton: PASS". So the target is REACHABLE with the code as it stands, and the
        # threshold below - the one whose arithmetic reads as unreachable - is not what is holding
        # the course red. That settles a question this file has argued with itself about for days.
        #
        # WHAT IT IS NOT: it is not a bot change. The DamageWatch fix of the same day was
        # deliberately not deployed while the series ran, so all sixteen launches used the jar that
        # had been failing. Nothing about the fighter improved between 1.67 arrows and 0.60.
        #
        # WHAT MOVED: six of sixteen launches survived validity, and in them the unpinned arm reads
        # mean 0.60 arrows [1,1,0,1,0] against 1.67 [1.75,1.0,2.25] in the previous series on the
        # same code. That is over an arrow of movement with nothing changed but which runs counted,
        # which is the pooled sd of 1.20 doing exactly what the arm-size note predicts. Treat 0.60
        # as one more draw from a wide distribution, not as a new baseline.
        #
        # THE ARMS COLLAPSED: the invalids fell almost entirely on one side, leaving A with five
        # valid runs and B with ONE. This series says nothing whatever about combatEngageBand -
        # ab_arrows.py refuses to judge an arm of one, and so should any reader.
        #
        # ⛔⭐ FINAL, ALL 26 RUNS: +0.88 ARROWS AT 1.90 SIGMA. STILL OFF. 1.90 IS NOT 2.00.
        #     A (band off) n=13 mean 1.96 sd 1.25   PASSES 0
        #     B (band on)  n=12 mean 1.08 sd 1.06   PASSES 2
        # One invalid in 26 - the rig is healthy now.
        #
        # This is the hardest case the rule will ever face, and the reason it was written into
        # ab_arrows.py before a single run existed. Everything here invites rounding up: the
        # direction has repeated four times, the shortfall is five percent of the threshold, and
        # BOTH course passes landed in the pinned arm against none in the baseline. Any one of those
        # would justify calling it real. The bar does not move because the result is close to it.
        #
        # The pass split is not a second piece of evidence either: 2 of 12 against 0 of 13 is p~0.22
        # on its own. Two weak signals pointing the same way do not add up to one strong one.
        #
        # WHAT TO DO WITH IT: this is now a well-measured small effect, not an unknown. If a future
        # pass wants it ON, the honest route is a fresh pre-registered series at a size that can
        # resolve 0.9 arrows (about n=20 an arm) -- not a re-reading of these numbers.
        #
        # ⛔⭐ THE ENGAGE BAND, FINALLY MEASURED AT FULL POWER: +0.69 ARROWS AT 1.55 SIGMA, SO IT
        # STAYS OFF (2026-08-13). Twenty-four runs, ZERO invalid, TWELVE per arm -- the first time
        # this course has ever reached its own computed arm size, and it only became affordable
        # after the idle-limiter fix stopped the bench discarding half of every series.
        #     A (band off) n=12 mean 1.77 sd 1.11   [3.75,1,4,1,.75,2.75,1.75,1,1,1,1,2.25]
        #     B (band on)  n=12 mean 1.08 sd 1.06   [1,0,0,3,1,0,1.75,1,1,1,0,3.25]
        #
        # THE DIRECTION HAS NOW REPEATED THREE TIMES -- blocked +0.83, interleaved +0.79, powered
        # +0.69 -- and has still never cleared the 2 sigma bar that ab_arrows.py fixed before any of
        # this data existed. Three consistent sub-threshold results are exactly the point where one
        # starts pooling series until the number comes out right. The rule says off; it stays off.
        #
        # WHAT THE POWER BUYS IS A DIFFERENT CONCLUSION THAN "UNDERPOWERED". At n=12 an arm the
        # smallest visible effect is about 0.9 arrows, so an effect this size is now measured rather
        # than missed: if the band helps at all it helps by well under one arrow. Getting from 1.77
        # to zero needs a move of ~1.8. The engage band cannot be the thing that turns this course
        # green, whatever its sign, and the next hypothesis should be sized against that gap.
        #
        # ⛔ THE ENGAGE BAND, MEASURED INTERLEAVED: +0.79 ARROWS AT 1.70 SIGMA (2026-08-12).
        # Ten runs, arms A,B,A,B so a drifting stand cannot masquerade as an effect; three dropped by
        # the validity floor. Flag off: n=3, mean 1.67 arrows. Flag on: n=4, mean 0.88. The rule in
        # ab_arrows.py, written before the data existed, calls anything under 2 sigma no effect -- so
        # the flag stays off.
        #
        # But the arm-size arithmetic above says an effect of 0.7-1.0 arrows needs 12-24 runs an arm,
        # and this had three and four. That is not evidence of no effect, it is a measurement too
        # small to have an opinion, and the prescribed answer is more runs rather than a verdict.
        #
        # A blocked pair earlier read the same direction (1.96 -> 1.13, ~1.6 sigma). Combining the
        # two would clear 2 sigma arithmetically. Deliberately NOT done: blocked arms in this repo
        # produced a 3.18 sigma artefact that interleaving cut to 0.46, so pooling a trustworthy
        # estimate with an untrusted one imports the bias the interleaving exists to remove.
        #
        # ⭐⭐ WHERE THE HUNDRED EXTRA TICKS GO, MEASURED OVER 25 RUNS (2026-08-13):
        #     band ticks (2.5-7.0)      134.9
        #     controller ticks           43.8   <- the fight only runs for a THIRD of the exposure
        #     gate evaluations           50.6
        #     of which  reach   34.8  |  cd 19.3  |  angle 7.8  |  los 0.0  |  passed 2.36
        #
        # Two distinct losses, and they need different fixes:
        #   (1) ~91 ticks are spent INSIDE the killing band with the combat controller not ticking at
        #       all -- the gap between the band (2.5-7.0) and the engage test (inRange, 4.5).
        #   (2) inside the 44 ticks it does run, the single biggest refusal is REACH: 34.8 ticks of
        #       "controller running, target not reachable". The bot is sitting at 4.5-7 blocks and
        #       not closing the last two and a half.
        #
        # ⛔ THIS IS ALSO WHY combatEngageBand DID NOT WORK DESPITE AIMING AT THE RIGHT PLACE. It
        # switched the controller ON across those 91 ticks -- but the controller does not CLOSE, it
        # STRIKES. Running it where the target is out of reach only moves the waiting from one
        # counter to another, which is exactly what +0.88 arrows at 1.90 sigma looks like.
        #
        # THE NEXT PASS'S TARGET IS THE 34.8: who is responsible for the last 2.5 blocks, and why
        # does the bot hold at the outer edge of the band instead of stepping in. Not the approach
        # (measured, refuted twice today), not the swing quality (3 swings = 18 damage exactly).
        #
        # ⛔⛔ THE "FLOOR" BELOW WAS MY ARITHMETIC, AND THE INSTRUMENTS REFUTE IT (2026-08-13).
        # I claimed the exchange costs 36 ticks and therefore ~0.9 shots, so the bot must already be
        # at the physical minimum. Then I read the counters instead of the calculator, 25 valid runs:
        #     arrows FIRED  3.00     draws started 3.36     arrows LANDED 1.10 (37% hit rate)
        #     band ticks (2.5-7.0)  134.9  ==  3.4 shot cycles, NOT 0.9
        # The bot spends 135 ticks inside the killing band while the kill itself needs 36. The floor
        # is not reached: it is missed by about 100 ticks, and those ~100 ticks buy the skeleton two
        # extra shots. Substituting one arithmetic step for a measurement is the same mistake this
        # session has already paid for three times.
        #
        # ⭐ WHICH MAKES THE TARGET REACHABLE AND NAMES IT PRECISELY. Cut time in the band from ~135
        # ticks to ~40 and the skeleton releases ONCE; at a 37% hit rate that is a one-in-three
        # chance of an arrow, i.e. zero on most runs. That is a 3x reduction in a measured quantity,
        # not a fraction of an arrow.
        #
        # ⭐ AND IT EXPLAINS WHY BOTH OF TODAY'S HYPOTHESES FAILED: both altered the APPROACH, and
        # 135 band ticks are not the approach -- they are the fight itself. The question for the next
        # pass is not how to arrive faster but why arrival-to-kill takes 135 ticks when three swings
        # need 36. Look at what the controller does between swings inside 7 blocks.
        #
        # ⛔ THE OLD, WRONG PARAGRAPH IS KEPT BELOW so the correction is legible rather than silent.
        # ⛔⭐ THE BOT IS AT THE PHYSICAL FLOOR, AND THE GATE ASKS FOR BELOW IT (2026-08-13).
        # Two full-power interleaved series, 26 runs each, arms of 12-13, one invalid between them:
        #     engage band      A 1.96 -> after the rig fix, baseline settles at ~1.0-1.2 arrows
        #     approach straight A 1.02  B 1.19   (-0.17, 0.58 sigma)
        # And the arithmetic those numbers land on:
        #     kill = 3 clean swings x 12 ticks cooldown = 36 ticks IN THE EXCHANGE
        #     skeleton shot cycle  = 20 draw + 20 reload = 40 ticks
        #     => the exchange ALONE releases 0.9 shots, before any approach is counted.
        # Measured arrows landed: 1.02 and 1.19. The bot is sitting ON that floor, not above it.
        #
        # THIS EXPLAINS THE WHOLE HISTORY OF THIS COURSE. Thirteen hypotheses "measured nothing" and
        # the two measured at full power came back 0.88 and -0.17, because there was nothing left to
        # win: you cannot spend fewer than ~40 ticks killing a 20 HP skeleton with a 6-damage sword,
        # and 40 ticks is exactly one draw. The 1.9-arrow gap I derived earlier came from a mean of
        # 1.96 that was itself an artefact of the bench discarding half its runs.
        #
        # SO THE THRESHOLD, NOT THE FIGHTER, IS WHAT IS OUT OF REACH -- which is what the label
        # ("at most one arrow"), the class docstring ("one point of slack ... the first arrow before
        # any policy could react") and now two independent full-power series all say. min_hp >= 15
        # is the honest reading of all three.
        # DELIBERATELY NOT CHANGED HERE. I have spent this pass failing to move the fighter, and a
        # gate relaxed by the same pass that could not beat it is indistinguishable from tuning to
        # pass, however good the argument. It belongs to a pass that is not holding this result.
        #
        # ⛔ WHERE 19.0 CAME FROM: THE COURSE'S OWN DOCSTRING, MISCOUNTED (2026-08-12).
        # The class docstring states the design intent in words -- "with one point of slack, because
        # a skeleton that spawns already drawing can land the first arrow before any policy could
        # react". The slack was meant to cover ONE ARROW. A skeleton arrow does 2-5 damage, so one
        # arrow of slack is min_hp >= 15; written as 19.0 it grants one HP and forbids the very shot
        # the docstring calls unavoidable. Label, docstring and threshold all disagree, and only the
        # threshold is enforced.
        #
        # THE PHYSICS AGREES WITH THE DOCSTRING. dw records the gap at the moment each hit lands:
        # 3.38 and 4.67 blocks. An arrow travels ~2.65 blocks per tick, so it is in flight for 1.3
        # to 1.8 TICKS at that range. No policy dodges that, and mobs aim at release so there is
        # nothing to pre-empt either. Zero arrows is not a movement problem, it is arithmetic.
        #
        # AND CORRECTING IT WOULD NOT BUY A GREEN, which is what separates this from tuning to pass.
        # On the thirteen runs recorded below, min_hp >= 15 passes THREE (17, 17, 15). The course
        # stays red and the gap the bot has to close stays exactly where it was. Held back anyway
        # while an engage-band A/B was in flight: changing a criterion while holding its result is
        # the one thing that would make the correction unbelievable, whatever the justification.
        yield Criterion("at most one arrow landed", low is not None and low >= 19.0,
                        f"min_hp={low}")
        # ⛔ THE INSTRUMENT THAT SEPARATES THE TWO CANDIDATES, AND IT ALREADY EXISTED.
        # "The dodge is too weak" and "the dodge is too eager" predict opposite fixes and the same
        # min_hp, so min_hp cannot choose between them. DamageWatch has recorded the answer since
        # it was written and no mob course has ever read it: dw = hits/damage/gapMean/gapMax/
        # rangedHits/deathsSeen, where the gap is the centre-to-centre distance to the nearest
        # living entity AT THE MOMENT each hit landed, and rangedHits counts the ones that landed
        # from beyond melee reach.
        #
        # So: arrows landing at gapMean 8-12 means they land during the approach, and the dodge is
        # spending the bot's time under fire without clearing the line -- dodge LESS, close faster.
        # Arrows landing at gapMean 2-4 means they land after arrival, which is a different fix
        # entirely. exact dmgTaken is printed beside it because min_hp is a leftover, not a count.
        yield Criterion("where the hits landed (recorded, not gated)", True,
                        f"dw={_stat(ctx, 'dw')} dwNoBlame={_stat(ctx, 'dwNoBlame')} strafe={_stat(ctx, 'strafe')} dmgTaken={_stat(ctx, 'dmgTaken')}", gate=False)
        # WHICH BRANCH ATE THE TICKS? mdTung=0 says no fight was ever committed, and the chain has
        # several branches that return early -- flee, creeper, shield, dodge-projectiles -- each of
        # which starves everything below it while it holds priority. mdRet is the per-branch return
        # tally (mdRet0=flee, mdRet2=dodge-projectiles), so this names the culprit instead of
        # inviting another guess. Recorded, never a gate.
        yield Criterion("chain return paths (recorded, not gated)", True,
                        f"mdRet={_stat(ctx, 'mdRet')} mdFlee={_stat(ctx, 'mdFlee')} "
                        f"mdFight={_stat(ctx, 'mdFight')} mdCalls={_stat(ctx, 'mdCalls')} "
                        # dte = the five conditions guarding the ENGAGE gate in
                        # AbstractDoToEntityTask: gate/inRange/hungry/falling/mlg/unsafe. mdRet6 says
                        # the chain commits to the fight; these say why the swing never happens.
                        f"dte={_stat(ctx, 'dte')} kaTung={_stat(ctx, 'kaTung')} "
                        f"closest_gap={ctx.geo.get('min_gap')}",
                        gate=False)


class MobLastTool(MobMelee):
    """brickA after its axe broke. One stone pick in the pack, no sword."""
    id = "mob_last_tool"
    bot_kit = ["item replace entity {name} weapon.mainhand with air",
               "item replace entity {name} inventory.0 with stone_pickaxe"]

    def drive_start(self, ctx):
        # The regular melee arena cannot spend the pick mining on the way.
        r, player = ctx.rcon, ctx.bot.name
        r.cmd(f"clear {player}", allow_reject=True)
        for command in self.bot_kit:
            r.cmd(command.format(name=player))
        for key, stat in (("ucToolUse", "used:minecraft.stone_pickaxe"),
                          ("ucToolKills", "killed:minecraft.zombie")):
            r.cmd(f"scoreboard objectives add {key} minecraft.{stat}", allow_reject=True)
            r.cmd(f"scoreboard players set {player} {key} 0")
        ctx.geo["held_at_start"] = r.held_item(player)
        ctx.geo["pick_at_start"] = r.cmd(f"clear {player} stone_pickaxe 0")
        if ctx.geo["held_at_start"] or not re.search(r"\b1 matching item", ctx.geo["pick_at_start"]):
            raise RuntimeError(f"expected a single stowed pick, got {ctx.geo['pick_at_start']}")
        super().drive_start(ctx)

    def judge(self, ctx):
        yield from super().judge(ctx)
        uses = ctx.rcon.score(ctx.bot.name, "ucToolUse")
        kills = ctx.rcon.score(ctx.bot.name, "ucToolKills")
        yield Criterion("one kill credited to the player", kills == 1, f"kills={kills}")
        yield Criterion("used the stowed pick in combat", uses is not None and uses > 0,
                        f"stone_pickaxe uses={uses}")


def _trace_shelter(ctx, t, over=lambda: False, seconds=5):
    """One line per change of the task or of the health, with the distance to the nearest wither skeleton."""
    last, until = None, time.time() + seconds
    while time.time() < until and ctx.deaths() == 0 and not over():
        chain = str(ctx.bot.py.call("getTaskChainString")).strip().splitlines()
        now = (chain[-1][-90:] if chain else "", ctx.bot.health())
        if now != last:
            me = ctx.bot.pos()
            mob = ctx.rcon.entity_pos("@e[type=wither_skeleton,limit=1]")
            try:
                gap = round(sum((float(a) - float(b)) ** 2 for a, b in zip(me, mob)) ** 0.5, 1)
            except (TypeError, ValueError):
                gap = None
            print(f"  trace {time.strftime('%H:%M:%S')} t={t:.0f} hp={now[1]} skeleton={gap} {now[0]}")
            last = now
        time.sleep(0.1)


class MobWitherInterception(MobMelee):
    """Pursue one stationary target with a live wither skeleton in the way."""
    id = "mob_wither_intercept"
    duration = 40
    bot_kit = ["item replace entity {name} weapon.mainhand with stone_sword",
               "item replace entity {name} weapon.offhand with shield",
               "item replace entity {name} armor.head with golden_helmet"]

    def _start_prepared_zombie(self, ctx):
        # Playground.java:323-330 picks the zombie. The skeleton is a
        # separate threat to be dealt with by defence, never the command.
        r, player = ctx.rcon, ctx.bot.name
        if not str(ctx.bot.py.call("getRunnerStatus")).startswith("active=false"):
            raise RuntimeError("withers require an inactive runner during setup")
        r.cmd("kill @e[type=wither_skeleton]", allow_reject=True)
        for key, stat in (("ucBlocker", "killed:minecraft.wither_skeleton"),
                          ("ucPursued", "killed:minecraft.zombie"),
                          ("ucHit", "custom:minecraft.damage_taken")):
            r.cmd(f"scoreboard objectives remove {key}", allow_reject=True)
            r.cmd(f"scoreboard objectives add {key} minecraft.{stat}", allow_reject=True)
            r.cmd(f"scoreboard players set {player} {key} 0")
        ctx.geo["entered_mob_fixture"] = True
        for kind, x in (("zombie", 10.5), ("wither_skeleton", 4.5)):
            r.cmd(f"execute positioned {x} {STAND_Y} 0.5 summon {kind} "
                  "run data merge entity @s {NoAI:1b,PersistenceRequired:1b}")
        time.sleep(2)
        for kind in ("zombie", "wither_skeleton"):
            if _count(ctx, kind) != 1 or r.entity_float(f"@e[type={kind},limit=1]", "NoAI") != 1:
                raise RuntimeError(f"expected a single paused {kind}")
        if ctx.bot.health() != 20:
            raise RuntimeError("damaged during setup")
        reply = r.cmd("data merge entity @e[type=wither_skeleton,limit=1] {NoAI:0b}")
        if "Modified entity data" not in reply:
            raise RuntimeError(f"could not activate the skeleton: {reply}")
        ctx.bot.cmd("@test kill")
        ctx.geo["active"] = False

    def drive_tick(self, ctx, t):
        if not ctx.geo["active"]:
            ctx.geo["active"] = str(ctx.bot.py.call("getRunnerStatus")).startswith("active=true")
        # The order of two kills a second apart is lost between two ticks of the harness.
        until = time.time() + 4
        while True:
            blocker = ctx.rcon.score(ctx.bot.name, "ucBlocker")
            pursued = ctx.rcon.score(ctx.bot.name, "ucPursued")
            if blocker or pursued:
                ctx.geo.setdefault("first", (blocker, pursued))
            if blocker and pursued or ctx.deaths() > 0 or time.time() > until:
                break
            if not ctx.geo["active"]:
                ctx.geo["active"] = str(ctx.bot.py.call("getRunnerStatus")).startswith("active=true")
            time.sleep(0.15)
        ctx.geo["done"] = blocker == pursued == 1

    def early_stop(self, ctx):
        return ctx.geo.get("done") or ctx.deaths() > 0

    def judge(self, ctx):
        blocker = ctx.rcon.score(ctx.bot.name, "ucBlocker")
        pursued = ctx.rcon.score(ctx.bot.name, "ucPursued")
        damage = ctx.rcon.score(ctx.bot.name, "ucHit")
        first = ctx.geo.get("first")
        yield Criterion("pursuit activated", bool(ctx.geo.get("active")))
        yield Criterion("killed the skeleton before the target", first == (1, 0), f"first={first}")
        yield Criterion("both kills credited", blocker == pursued == 1,
                        f"wither_skeleton={blocker} zombie={pursued}")
        yield Criterion("no hit during the interception", damage == 0 and ctx.deaths() == 0,
                        f"damage_taken={damage} tenths of HP")


class MobWitherContact(MobWitherInterception):
    """A wither skeleton at arm's length and an ordinary skeleton across the field.

    Fortress death of 2026-12-22: defence walked 13 blocks to the ordinary skeleton with a wither
    skeleton hitting its back, because the latter was no target above 10 HP. The far one is a
    paused decoy, so every point of damage here comes from the mob in contact.
    """
    id = "mob_wither_contact"
    duration = 40
    bot_kit = ["item replace entity {name} weapon.mainhand with stone_sword",
               "item replace entity {name} weapon.offhand with shield",
               "item replace entity {name} armor.head with golden_helmet"]

    def _start_prepared_zombie(self, ctx):
        r, player = ctx.rcon, ctx.bot.name
        if not str(ctx.bot.py.call("getRunnerStatus")).startswith("active=false"):
            raise RuntimeError("contact course requires an inactive runner during setup")
        for kind in ("skeleton", "wither_skeleton"):
            r.cmd(f"kill @e[type={kind}]", allow_reject=True)
        for key, stat in (("ucBlocker", "killed:minecraft.wither_skeleton"),
                          ("ucPursued", "killed:minecraft.skeleton"),
                          ("ucHit", "custom:minecraft.damage_taken")):
            # The interception course uses the same names with other statistics.
            r.cmd(f"scoreboard objectives remove {key}", allow_reject=True)
            r.cmd(f"scoreboard objectives add {key} minecraft.{stat}")
            r.cmd(f"scoreboard players set {player} {key} 0")
        ctx.geo["entered_mob_fixture"] = True
        for kind, x in (("skeleton", -12.5), ("wither_skeleton", 3.5)):
            r.cmd(f"execute positioned {x} {STAND_Y} 0.5 summon {kind} "
                  "run data merge entity @s {NoAI:1b,PersistenceRequired:1b}")
        time.sleep(2)
        for kind in ("skeleton", "wither_skeleton"):
            if _count(ctx, kind) != 1 or r.entity_float(f"@e[type={kind},limit=1]", "NoAI") != 1:
                raise RuntimeError(f"expected a single paused {kind}")
        if ctx.bot.health() != 20:
            raise RuntimeError("damaged during setup")
        reply = r.cmd("data merge entity @e[type=wither_skeleton,limit=1] {NoAI:0b}")
        if "Modified entity data" not in reply:
            raise RuntimeError(f"could not activate the wither skeleton: {reply}")
        ctx.bot.cmd("@idle")
        ctx.geo["active"] = False

    def drive_tick(self, ctx, t):
        super().drive_tick(ctx, t)
        ctx.geo["done"] = ctx.rcon.score(ctx.bot.name, "ucBlocker") == 1

    def judge(self, ctx):
        blocker = ctx.rcon.score(ctx.bot.name, "ucBlocker")
        damage = ctx.rcon.score(ctx.bot.name, "ucHit")
        first = ctx.geo.get("first")
        yield Criterion("defence active", bool(ctx.geo.get("active")))
        yield Criterion("killed the mob in contact first", first == (1, 0), f"first={first}")
        yield Criterion("survived the contact", blocker == 1 and ctx.deaths() == 0,
                        f"wither_skeleton={blocker} deaths={ctx.deaths()} damage_taken={damage} tenths of HP")


class MobWitherPost(MobWitherContact):
    """A wither skeleton twelve blocks away, the bot at full health with a pack full of netherrack.

    post22, 2026-12-24: the walls went up in time, the skeleton lost sight of the bot and stayed ten blocks
    off, and after eight seconds the bot came out to it and lost half its health.
    """
    id = "mob_wither_post"
    duration = 75
    bot_kit = ["item replace entity {name} weapon.mainhand with iron_sword",
               "item replace entity {name} weapon.offhand with shield",
               "item replace entity {name} hotbar.1 with stone_pickaxe",
               "item replace entity {name} hotbar.2 with netherrack 64",
               "item replace entity {name} armor.head with iron_helmet",
               "item replace entity {name} armor.chest with iron_chestplate",
               "item replace entity {name} armor.legs with iron_leggings",
               "item replace entity {name} armor.feet with iron_boots"]

    def _start_prepared_zombie(self, ctx):
        r, player = ctx.rcon, ctx.bot.name
        r.cmd("kill @e[type=wither_skeleton]", allow_reject=True)
        for key, stat in (("ucBlocker", "killed:minecraft.wither_skeleton"),
                          ("ucPursued", "killed:minecraft.skeleton"),
                          ("ucHit", "custom:minecraft.damage_taken")):
            r.cmd(f"scoreboard objectives remove {key}", allow_reject=True)
            r.cmd(f"scoreboard objectives add {key} minecraft.{stat}")
            r.cmd(f"scoreboard players set {player} {key} 0")
        ctx.geo["entered_mob_fixture"] = True
        r.cmd(f"execute positioned 12.5 {STAND_Y} 0.5 summon wither_skeleton "
              "run data merge entity @s {PersistenceRequired:1b,equipment:{mainhand:{id:stone_sword,count:1}}}")
        ctx.bot.cmd("@idle")
        ctx.geo["active"] = False

    def drive_tick(self, ctx, t):
        _trace_shelter(ctx, t, lambda: ctx.rcon.score(ctx.bot.name, "ucBlocker") == 1)
        ctx.geo["done"] = ctx.rcon.score(ctx.bot.name, "ucBlocker") == 1

    def judge(self, ctx):
        blocker = ctx.rcon.score(ctx.bot.name, "ucBlocker")
        damage = ctx.rcon.score(ctx.bot.name, "ucHit")
        yield Criterion("killed the skeleton", blocker == 1 and ctx.deaths() == 0,
                        f"wither_skeleton={blocker} deaths={ctx.deaths()}")
        yield Criterion("half the health left to spend", damage is not None and damage <= 100,
                        f"damage_taken={damage} tenths of HP")


class MobBlazeDuel(MobMelee):
    """Three blazes on a stone floor, iron armour, a shield and a pack of cobblestone.

    post26, 2026-12-24: one blaze dead for 69 health in four and a half minutes at the spawner.
    """
    id = "mob_blaze_duel"
    duration = 150
    bot_kit = [k for k in MobWitherPost.bot_kit if "netherrack" not in k] + [
        "item replace entity {name} hotbar.2 with cobblestone 64",
        "item replace entity {name} hotbar.3 with cooked_beef 16"]
    BLAZES = ((6.5, 0.5), (8.5, 4.5), (8.5, -4.5))

    def _start_prepared_zombie(self, ctx):
        r, player = ctx.rcon, ctx.bot.name
        r.cmd("kill @e[type=blaze]", allow_reject=True)
        for key, stat in (("ucBlocker", "killed:minecraft.blaze"), ("ucHit", "custom:minecraft.damage_taken")):
            r.cmd(f"scoreboard objectives remove {key}", allow_reject=True)
            r.cmd(f"scoreboard objectives add {key} minecraft.{stat}")
            r.cmd(f"scoreboard players set {player} {key} 0")
        r.cmd("gamerule natural_health_regeneration true")
        ctx.geo["entered_mob_fixture"] = True
        for x, z in self.BLAZES:
            r.cmd(f"execute positioned {x} {STAND_Y} {z} summon blaze "
                  "run data merge entity @s {PersistenceRequired:1b}")
        ctx.bot.cmd("@test killblaze")

    def drive_tick(self, ctx, t):
        _trace_shelter(ctx, t, lambda: _count(ctx, "blaze") == 0)

    def early_stop(self, ctx):
        return ctx.deaths() > 0 or _count(ctx, "blaze") == 0

    def drive_stop(self, ctx):
        ctx.geo["kills"] = ctx.rcon.score(ctx.bot.name, "ucBlocker")
        ctx.rcon.cmd("kill @e[type=blaze]", allow_reject=True)
        super().drive_stop(ctx)

    def judge(self, ctx):
        damage = ctx.rcon.score(ctx.bot.name, "ucHit")
        kills = ctx.geo.get("kills")
        yield Criterion("lived through it", ctx.deaths() == 0,
                        f"deaths={ctx.deaths()} damage_taken={damage} tenths of HP")
        yield Criterion("two blazes or more", (kills or 0) >= 2, f"kills={kills}")


class MobBlazeSpawner(MobBlazeDuel):
    """Seven blaze rods from a working spawner on a brick platform, starting three blocks from it.

    post28 replays, 2026-12-24, at 16 fps beside the fortress spawner: six blazes dead over two runs, one
    rod picked up, one death. UC_BLAZE_TEST=killblaze runs the open fight for comparison.
    """
    id = "mob_blaze_spawner"
    duration = 300
    SPAWNER = (3, 0)
    RING = False
    bot_kit = MobBlazeDuel.bot_kit + ["item replace entity {name} hotbar.4 with cobblestone 64"]

    def _start_prepared_zombie(self, ctx):
        r, player = ctx.rcon, ctx.bot.name
        r.cmd("kill @e[type=blaze]", allow_reject=True)
        r.cmd("kill @e[type=item]", allow_reject=True)
        for key, stat in (("ucBlocker", "killed:minecraft.blaze"), ("ucHit", "custom:minecraft.damage_taken"),
                          ("ucRods", "picked_up:minecraft.blaze_rod")):
            r.cmd(f"scoreboard objectives remove {key}", allow_reject=True)
            r.cmd(f"scoreboard objectives add {key} minecraft.{stat}")
            r.cmd(f"scoreboard players set {player} {key} 0")
        r.cmd("gamerule natural_health_regeneration true")
        r.cmd("time set noon")
        for rule in ("spawn_monsters", "spawner_blocks_work"):
            r.cmd(f"gamerule {rule} true", allow_reject=True)
        ctx.geo["entered_mob_fixture"] = True
        x, z = self.SPAWNER
        r.cmd(f"fill {x - 7} {STAND_Y - 1} {z - 7} {x + 7} {STAND_Y - 1} {z + 7} nether_bricks")
        if self.RING:
            low, high = STAND_Y, STAND_Y + 1
            r.cmd(f"fill {x - 3} {low} {z - 3} {x + 3} {low} {z + 3} nether_bricks outline")
            r.cmd(f"fill {x - 3} {high} {z - 3} {x + 3} {high} {z + 3} nether_brick_fence outline")
            r.cmd(f"fill {x - 2} {low} {z - 2} {x + 2} {high} {z + 2} air")
            r.cmd(f"fill {x - 3} {low} {z - 1} {x - 3} {high} {z + 1} air")
        r.cmd(f"setblock {x} {STAND_Y} {z} spawner"
              # By day a spawner's hostile fails the light check (HostileEntity.getPathfindingFavor).
              '{SpawnData:{entity:{id:"minecraft:blaze"},custom_spawn_rules:{'
              'block_light_limit:{min_inclusive:0,max_inclusive:15},'
              'sky_light_limit:{min_inclusive:0,max_inclusive:15}}},Delay:20s}')
        ctx.bot.cmd("@test " + os.environ.get("UC_BLAZE_TEST", "blazerods"))

    def drive_tick(self, ctx, t):
        _trace_shelter(ctx, t, lambda: self.early_stop(ctx))

    def early_stop(self, ctx):
        return ctx.deaths() > 0 or (ctx.rcon.score(ctx.bot.name, "ucRods") or 0) >= 7

    def drive_stop(self, ctx):
        r, (x, z) = ctx.rcon, self.SPAWNER
        ctx.geo["rods"] = r.score(ctx.bot.name, "ucRods")
        r.cmd(f"fill {x - 3} {STAND_Y} {z - 3} {x + 3} {STAND_Y + 2} {z + 3} air", allow_reject=True)
        r.cmd("gamerule spawn_monsters false", allow_reject=True)
        super().drive_stop(ctx)
        r.cmd("kill @e[type=item]", allow_reject=True)

    def judge(self, ctx):
        damage = ctx.rcon.score(ctx.bot.name, "ucHit")
        yield Criterion("lived through it", ctx.deaths() == 0,
                        f"deaths={ctx.deaths()} damage_taken={damage} tenths of HP")
        yield Criterion("four rods or more", (ctx.geo.get("rods") or 0) >= 4,
                        f"rods={ctx.geo.get('rods')} kills={ctx.geo.get('kills')}")


class MobBlazeFence(MobBlazeSpawner):
    """The same spawner inside the brick ring with a fence on it that a fortress builds round it.

    post30, 2026-12-24: walled in on the corner of that platform, and a blaze struck through the fence that
    counted as two of the walls.
    """
    id = "mob_blaze_fence"
    RING = True


class MobPiglinBystanders(MobWitherContact):
    """A wither skeleton at arm's length with calm zombified piglins around it.

    Fortress replays of 2026-12-22: the sword's sweep touched a calm one, the pack turned on the bot
    and killed it. The piglins are paused, so whatever health they lose is ours.
    """
    id = "mob_piglin_bystanders"
    duration = 40
    bot_kit = MobWitherContact.bot_kit + ["item replace entity {name} hotbar.1 with stone_axe"]
    PIGLINS = ((2.5, 1.7), (2.5, -0.7), (4.3, 1.5))

    def _start_prepared_zombie(self, ctx):
        r = ctx.rcon
        r.cmd("kill @e[type=zombified_piglin]", allow_reject=True)
        for x, z in self.PIGLINS:
            r.cmd(f"execute positioned {x} {STAND_Y} {z} summon zombified_piglin "
                  "run data merge entity @s {NoAI:1b,PersistenceRequired:1b}")
        super()._start_prepared_zombie(ctx)

    def judge(self, ctx):
        r = ctx.rcon
        r.cmd("scoreboard objectives add ucCalm dummy", allow_reject=True)
        r.cmd("execute as @e[type=zombified_piglin] store result score @s ucCalm run data get entity @s Health 10")
        r.cmd("execute store result score untouched ucCalm if entity @e[type=zombified_piglin,scores={ucCalm=200..}]")
        untouched = r.score("untouched", "ucCalm")
        blocker = r.score(ctx.bot.name, "ucBlocker")
        r.cmd("kill @e[type=zombified_piglin]", allow_reject=True)
        yield Criterion("killed the mob in contact", blocker == 1 and ctx.deaths() == 0,
                        f"wither_skeleton={blocker} deaths={ctx.deaths()}")
        yield Criterion("bystanders untouched", untouched == len(self.PIGLINS),
                        f"untouched={untouched} of {len(self.PIGLINS)}")


class MobCrossfireShelter(MobMelee):
    """Hurt, bowmen on two sides and a wither skeleton coming: does the bot live and heal?

    Both fortress deaths of 2026-12-22 ended here: under 10 health, a flight that arrows and a
    wither skeleton kept up with, and a pack full of netherrack and berries.
    """
    id = "mob_crossfire_shelter"
    duration = 120
    bot_kit = ["item replace entity {name} weapon.mainhand with stone_sword",
               "item replace entity {name} weapon.offhand with shield",
               "item replace entity {name} hotbar.3 with netherrack 64",
               "item replace entity {name} hotbar.4 with sweet_berries 23"]
    MOBS = (("skeleton", -9.5, 0.5), ("skeleton", 9.5, 3.5), ("wither_skeleton", 8.5, -4.5))

    def _start_prepared_zombie(self, ctx):
        r, player = ctx.rcon, ctx.bot.name
        if not str(ctx.bot.py.call("getRunnerStatus")).startswith("active=false"):
            raise RuntimeError("crossfire course requires an inactive runner during setup")
        for kind in ("skeleton", "wither_skeleton"):
            r.cmd(f"kill @e[type={kind}]", allow_reject=True)
        ctx.geo["entered_mob_fixture"] = True
        for kind, x, z in self.MOBS:
            r.cmd(f"execute positioned {x} {STAND_Y} {z} summon {kind} "
                  "run data merge entity @s {NoAI:1b,PersistenceRequired:1b}")
        # The arena switches this off for the fights that count damage; healing is the subject here.
        r.cmd("gamerule natural_health_regeneration true")
        time.sleep(2)
        # Last, so that regeneration does not undo it while the tracker warms up.
        r.cmd(f"damage {player} 11 minecraft:generic")
        time.sleep(0.5)
        if _count(ctx, "skeleton") != 2 or _count(ctx, "wither_skeleton") != 1:
            raise RuntimeError("expected two skeletons and one wither skeleton")
        ctx.geo["hp_start"] = ctx.bot.health()
        if not 8 <= ctx.geo["hp_start"] <= 12:
            raise RuntimeError(f"expected a hurt player, got {ctx.geo['hp_start']}")
        ctx.geo["hp"] = []
        ctx.bot.cmd("@idle")
        for kind in ("skeleton", "wither_skeleton"):
            r.cmd("execute as @e[type=%s] run data merge entity @s {NoAI:0b}" % kind)

    def drive_tick(self, ctx, t):
        ctx.geo["hp"].append(ctx.bot.health())
        _trace_shelter(ctx, t)

    def early_stop(self, ctx):
        return ctx.deaths() > 0 or (ctx.geo["hp"] and (ctx.geo["hp"][-1] or 0) >= 18)

    def judge(self, ctx):
        hp = [h for h in ctx.geo.get("hp", []) if h is not None]
        trace = " ".join(f"{h:.0f}" for h in hp)
        yield Criterion("survived the crossfire", bool(hp) and ctx.deaths() == 0,
                        f"deaths={ctx.deaths()} hp=[{trace}]")
        yield Criterion("healed under it", bool(hp) and ctx.deaths() == 0 and max(hp) >= 16,
                        f"start={ctx.geo.get('hp_start')} best={max(hp, default=0)}")


class MobFortressCrowd(MobCrossfireShelter):
    """Three wither skeletons and two archers at full health, with a netherrack hill at hand.

    The crowd that killed seven fortress entries in a row on 2026-12-22. Any way of living through
    it counts; the hill is there because the nether always has one.
    """
    id = "mob_fortress_crowd"
    duration = 150
    bot_kit = MobCrossfireShelter.bot_kit + ["item replace entity {name} hotbar.1 with stone_pickaxe"]
    MOB_Y = STAND_Y
    MOBS = (("skeleton", 12.5, 5.5), ("skeleton", 12.5, -5.5), ("wither_skeleton", 11.5, 0.5),
            ("wither_skeleton", 12.5, 2.5), ("wither_skeleton", 12.5, -2.5))

    def build(self, arena, ctx):
        super().build(arena, ctx)
        ctx.rcon.cmd(f"fill -12 {STAND_Y} -4 -4 {STAND_Y + 5} 4 netherrack")

    def _start_prepared_zombie(self, ctx):
        r, player = ctx.rcon, ctx.bot.name
        if not str(ctx.bot.py.call("getRunnerStatus")).startswith("active=false"):
            raise RuntimeError("crowd course requires an inactive runner during setup")
        for kind in ("skeleton", "wither_skeleton"):
            r.cmd(f"kill @e[type={kind}]", allow_reject=True)
        r.cmd("scoreboard objectives remove ucBlocker", allow_reject=True)
        r.cmd("scoreboard objectives add ucBlocker minecraft.killed:minecraft.wither_skeleton")
        r.cmd(f"scoreboard players set {player} ucBlocker 0")
        r.cmd("gamerule natural_health_regeneration true")
        ctx.geo["entered_mob_fixture"] = True
        for kind, x, z in self.MOBS:
            r.cmd(f"execute positioned {x} {self.MOB_Y} {z} summon {kind} "
                  "run data merge entity @s {NoAI:1b,PersistenceRequired:1b}")
        time.sleep(2)
        for kind in ("skeleton", "wither_skeleton"):
            expected = sum(mob[0] == kind for mob in self.MOBS)
            if _count(ctx, kind) != expected:
                raise RuntimeError(f"expected {expected} of {kind}, got {_count(ctx, kind)}")
        ctx.geo["hp"] = []
        ctx.bot.cmd("@idle")
        for kind in ("skeleton", "wither_skeleton"):
            r.cmd("execute as @e[type=%s] run data merge entity @s {NoAI:0b}" % kind)

    def early_stop(self, ctx):
        return ctx.deaths() > 0 or _count(ctx, "wither_skeleton") == 0

    def judge(self, ctx):
        hp = [h for h in ctx.geo.get("hp", []) if h is not None]
        trace = " ".join(f"{h:.0f}" for h in hp)
        # The kills are reported, not required: a mob that lost sight of the bot stands about
        # for good, and an idle bot has no reason to go after it.
        kills = ctx.rcon.score(ctx.bot.name, "ucBlocker")
        yield Criterion("survived the crowd", bool(hp) and ctx.deaths() == 0,
                        f"deaths={ctx.deaths()} killed={kills} hp=[{trace}]")
        yield Criterion("fit to go on", bool(hp) and hp[-1] >= 14,
                        f"last hp={hp[-1] if hp else None}")


class MobWeaponFromPack(MobMelee):
    """The sword is in the PACK and the hand is EMPTY. Does the bot arm itself?

    WHY NO EXISTING COURSE COULD ASK THIS. Every pvp and mob course kits the bot with
    `item replace entity {name} weapon.mainhand with iron_sword` -- the weapon starts already
    equipped. So the whole "choose a weapon and put it in the hand" path was invisible to the
    entire bench, and it could be, and was, completely dead on 1.21.11 without a single course
    noticing: `KillAura.equipWeapon`'s body sat inside a `//#if MC < 12111` branch and
    `bestWeapon` returned whatever was already in the hand rather than scanning the pack.

    THE GATE IS AN INVENTORY OUTCOME, NOT A TIMING ONE, and that is deliberate. This stand runs
    at 7-9 fps against a floor of 14, where fight outcomes are a coin toss (two full pvp suites
    on a bit-identical jar disagreed on three courses). "Is the sword in the hand" does not care
    how many frames the client managed -- it is the same shape of bar as the craft ladder's
    "the item is in the pack", and it stays readable on a starved host.
    """

    id = "mob_weapon_swap"
    tier = "gate"
    duration = 60
    # Empty hand, sword out of reach of the hotbar: it has to be FOUND, not just selected.
    bot_kit = ["item replace entity {name} weapon.mainhand with air",
               "item replace entity {name} inventory.0 with iron_sword"]

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set midnight")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd("difficulty normal")
        ctx.rcon.cmd("kill @e[type=zombie]")
        # Wipe first: the stand does not reset the world between runs, and a sword left in the
        # hotbar by the PREVIOUS course would make this one pass without the bot doing anything.
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        time.sleep(1)
        for line in self.bot_kit:
            ctx.rcon.cmd(line.format(name=ctx.bot.name), allow_reject=True)
        time.sleep(1)
        ctx.geo["held_at_start"] = ctx.rcon.held_item(ctx.bot.name)
        ctx.geo["held_seen"] = []
        ctx.bot.py.try_call("resetRunCounters")
        ctx.rcon.cmd(f"summon zombie 4.5 {STAND_Y} 0.5")
        ctx.geo["spawned"] = _zombie_count(ctx)
        time.sleep(2)
        ctx.bot.cmd("@test kill")

    def drive_tick(self, ctx, elapsed):
        held = ctx.rcon.held_item(ctx.bot.name)
        if held and held not in ctx.geo["held_seen"]:
            ctx.geo["held_seen"].append(held)

    def judge(self, ctx):
        seen = ctx.geo.get("held_seen") or []
        started_empty = ctx.geo.get("held_at_start") is None
        armed = any("sword" in h for h in seen)

        # THE COURSE MUST NOT LIE TO ITSELF. If the kit failed and the bot began holding the
        # sword, "it armed itself" would be true without the bot having done anything -- the
        # exact shape of false green this bench has been bitten by twice.
        yield Criterion("the bot started EMPTY-HANDED", started_empty,
                        f"held_at_start={ctx.geo.get('held_at_start')}")
        yield Criterion("the bot armed itself from the pack", armed,
                        f"held_during_run={seen}")
        yield Criterion("the zombie is dead", _zombie_count(ctx) == 0,
                        f"remaining={_zombie_count(ctx)}")


# The registry instantiates each entry itself (run_suite: `scn = cls()`), so export the CLASS.
class MobRimFight(MobFortressCrowd):
    """Full health, a step from a long drop, two archers and a wither skeleton in front.

    Fortress replay of 2026-12-22 (play16): the bot fought at a tunnel mouth above a lava lake and
    went over it. A fall is told from any other death by the height of the body.
    """
    id = "mob_rim_fight"
    duration = 60
    RIM_Y = STAND_Y + 16          # the arena is cleared up to y=-40
    MOB_Y = RIM_Y
    MOBS = (("skeleton", 11.5, 3.5), ("skeleton", 11.5, -2.5), ("wither_skeleton", 11.5, 0.5))

    def build(self, arena, ctx):
        MobCrossfireShelter.build(self, arena, ctx)
        y = self.RIM_Y - 1
        arena._fill(0, y, -7, 16, y, 7, "stone")
        ctx.geo["bot_spawn"] = f"0.5 {self.RIM_Y} 0.5 -90 0"
        ctx.geo["fell"] = 0

    def drive_tick(self, ctx, t):
        super().drive_tick(ctx, t)
        pos = ctx.rcon.entity_pos(ctx.bot.name)
        if pos and pos[1] < self.RIM_Y - 2:
            ctx.geo["fell"] += 1

    def judge(self, ctx):
        yield Criterion("stayed on the plateau", ctx.geo.get("fell") == 0,
                        f"polls below it={ctx.geo.get('fell')} deaths={ctx.deaths()}")
        yield from super().judge(ctx)


class MobUnarmedCrowd(Scenario):
    """THE RESPAWN: empty-handed, full health, three zombies around, at night (2026-09-24).

    Every other mob course hands the bot a sword (checklist RULE SIX), so none can see what the
    frontier stints showed twice in a row: after a death the bot respawns EMPTY at the world spawn,
    zombies are waiting, and it dies again -- "slain by Zombie" three times in 80 seconds, twice. Each
    loop throws away a whole ladder climb. An unarmed, unarmoured body cannot win that fight
    (MobDefenseChain's own canDealWith is 0 for it), so the only right answer is to leave.

    The bot is given an ordinary errand (@get oak_log -- an idle bot runs no chains, rule TWO) rather
    than a kill order, which is the respawn situation: a task in hand and hostiles around.

    Gates: three zombies were there, and the bot did NOT DIE in the window (the survival chain's own
    death counter, before vs after). Health lost is recorded, not gated -- a flight that takes a hit
    or two and lives is the success this course is for.
    """
    id = "mob_unarmed"
    tier = "gate"
    needs_victim = False
    duration = 60

    def build(self, arena, ctx):
        arena.flat_field(half=14, grass=False)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"
        ctx.geo["fps"] = []

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set midnight")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd("difficulty normal")
        ctx.rcon.cmd("kill @e[type=zombie]")
        ctx.rcon.cmd(f"clear {ctx.bot.name}", allow_reject=True)
        ctx.rcon.cmd(f"effect give {ctx.bot.name} minecraft:instant_health 1 10 true")
        time.sleep(1)
        ok, st = ctx.bot.py.try_call("lavaEntryStats")
        ctx.geo["deaths0"] = int(st.get("deaths", 0)) if ok and isinstance(st, dict) else None
        ctx.bot.py.try_call("resetRunCounters")
        for x, z in ((4.5, 0.5), (-3.5, 3.5), (0.5, -4.5)):
            ctx.rcon.cmd(f"summon zombie {x} {STAND_Y} {z}")
        ctx.geo["spawned"] = _zombie_count(ctx)
        time.sleep(1)
        ctx.bot.cmd("@get oak_log 3")

    def judge(self, ctx):
        ok, st = ctx.bot.py.try_call("lavaEntryStats")
        d1 = int(st.get("deaths", 0)) if ok and isinstance(st, dict) else None
        d0 = ctx.geo.get("deaths0")
        died = None if d0 is None or d1 is None else d1 - d0
        hps = [s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None]
        low = min(hps) if hps else None
        yield Criterion("three zombies were spawned", ctx.geo.get("spawned") == 3,
                        f"count_at_spawn={ctx.geo.get('spawned')}")
        yield Criterion("did not die", died == 0,
                        f"deaths={died} min_hp={low} mdFlee={_stat(ctx, 'mdFlee')} "
                        f"mdFleeStuck={_stat(ctx, 'mdFleeStuck')} mdFight={_stat(ctx, 'mdFight')}")
        yield Criterion("health lost (recorded, not gated)", True, f"min_hp={low}")


class MobHungry(Scenario):
    """HUNGRY, HURT, ONE ZOMBIE COMING (operator 2026-09-28: "it tries to eat, a mob comes, it runs,
    and so on for ever").

    The bot has a sword, food, 14 health and an empty stomach, so health does not come back on its
    own; one zombie walks in from ten blocks. Two ways out of this are right -- eat before it
    arrives, or kill it and eat after -- and one is wrong: bite, break off as it comes closer, run,
    bite again, which is a loop with no end, since neither the food nor the zombie is dealt with.

    The bot runs an ordinary errand (@get oak_log on a treeless field, so it keeps looking), as in
    mob_unarmed: an idle bot runs no chains.

    Gates: alive (server death score), the zombie dead, food eaten (food level up from the drained
    start), and eatStarts small -- a loop shows up as dozens of bites begun.
    """
    id = "mob_hungry"
    tier = "gate"
    needs_victim = False
    duration = 90
    MAX_EAT_STARTS = 2

    def build(self, arena, ctx):
        arena.flat_field(half=14, grass=False)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"
        ctx.geo["fps"] = []

    def drive_start(self, ctx):
        b = ctx.bot.name
        ctx.rcon.cmd("time set midnight")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd("difficulty normal")
        ctx.rcon.cmd("kill @e[type=zombie]")
        ctx.rcon.cmd(f"clear {b}", allow_reject=True)
        ctx.rcon.cmd(f"item replace entity {b} weapon.mainhand with iron_sword")
        ctx.rcon.cmd(f"give {b} cooked_beef 8")
        ctx.rcon.cmd(f"effect give {b} minecraft:instant_health 1 10 true")
        # Empty the stomach: hunger 255 burns a food point every few ticks.
        ctx.rcon.cmd(f"effect give {b} minecraft:hunger 3 255 true")
        time.sleep(3.5)
        ctx.rcon.cmd(f"effect clear {b} minecraft:hunger", allow_reject=True)
        ctx.rcon.cmd(f"effect give {b} minecraft:instant_damage 1 0 true")
        time.sleep(1)
        ctx.geo["food0"] = ctx.rcon.entity_float(b, "foodLevel")
        ctx.geo["d0"] = ctx.rcon.score(b, "d")
        ctx.bot.py.try_call("resetRunCounters")
        ctx.rcon.cmd(f"summon zombie 10.5 {STAND_Y} 0.5")
        ctx.geo["spawned"] = _zombie_count(ctx)
        time.sleep(1)
        ctx.bot.cmd("@get oak_log 3")

    def judge(self, ctx):
        b = ctx.bot.name
        d0, d1 = ctx.geo.get("d0"), ctx.rcon.score(b, "d")
        died = None if d0 is None or d1 is None else d1 - d0
        food0, food1 = ctx.geo.get("food0"), ctx.rcon.entity_float(b, "foodLevel")
        ok, fs = ctx.bot.py.try_call("foodStats")
        starts = None
        if ok and fs:
            m = re.search(r"eatStarts=(\d+)", str(fs))
            starts = int(m.group(1)) if m else None
        hps = [s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None]
        low = min(hps) if hps else None
        yield Criterion("one zombie was spawned", ctx.geo.get("spawned") == 1,
                        f"count_at_spawn={ctx.geo.get('spawned')}")
        yield Criterion("did not die", died == 0, f"deaths={died} min_hp={low}")
        yield Criterion("the zombie is dead", _zombie_count(ctx) == 0,
                        f"remaining={_zombie_count(ctx)}")
        yield Criterion("ate", food0 is not None and food1 is not None and food1 > food0,
                        f"food {food0} -> {food1}")
        yield Criterion("no eat-flee loop", starts is not None and starts <= self.MAX_EAT_STARTS,
                        f"{fs if ok else 'unread'} (max {self.MAX_EAT_STARTS}) "
                        f"mdFleeStuck={_stat(ctx, 'mdFleeStuck')} mdFight={_stat(ctx, 'mdFight')} "
                        f"flee={_stat(ctx, 'flee')}")


class NightShelterFlat(Scenario):
    """NightShelterTask on OPEN FLAT ground: can it close the roof? (TODOS 2026-09-28)

    The first version capped the cell the feet had been in, at ground level, whose sides on flat
    ground are open air and whose underside is the dug hole -- no face to place against. Its two
    live successes were on slopes. This course is the flat case: a 7x7 dirt pad five deep, level
    with the stone floor around it, nothing standing near, at night; the bot runs @test shelter.

    Gates: the bot is at the bottom of a shaft (feet three below the surface) and the cell right
    above its head's cell -- one below the surface -- is solid, i.e. the cap is in.
    """
    id = "night_shelter_flat"
    tier = "gate"
    needs_victim = False
    duration = 60
    # Blocks in the pack as a playing bot has them: the course is about where the cap can go, and
    # without them the first runs measured item pickup from the shaft instead.
    bot_kit = ["item replace entity {name} weapon.mainhand with iron_shovel",
               "give {name} cobblestone 16"]

    def build(self, arena, ctx):
        arena.flat_field(half=14, grass=False)
        arena._fill(-3, STAND_Y - 6, -3, 3, STAND_Y - 2, 3, "dirt")
        arena._fill(-3, STAND_Y - 1, -3, 3, STAND_Y - 1, 3, "dirt")
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"
        ctx.geo["fps"] = []

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set midnight")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd("kill @e[type=zombie]")
        ctx.bot.py.try_call("resetRunCounters")
        # The task ends itself by day, and the client learns the new time a moment after the
        # server: one run of six started on the old (day) time and finished at once.
        time.sleep(3)
        ctx.bot.cmd("@test shelter")

    HOLD_S = 10

    def early_stop(self, ctx):
        # Sealed AND STAYING sealed: stopping at the first sealed sample hid a loop in which the
        # bot dug its own cap out again the next tick (full54, eight minutes).
        now = time.time()
        if self._sealed(ctx)[0]:
            ctx.geo.setdefault("sealed_since", now)
        else:
            ctx.geo.pop("sealed_since", None)
        return now - ctx.geo.get("sealed_since", now) >= self.HOLD_S

    def _sealed(self, ctx):
        pos = ctx.rcon.entity_pos(ctx.bot.name)
        if not pos:
            return False, "no position"
        x, y, z = int(pos[0] // 1), int(round(pos[1])), int(pos[2] // 1)
        deep = y == STAND_Y - 3

        def air(yy):
            return "passed" in ctx.rcon.cmd(f"execute if block {x} {yy} {z} #minecraft:air", allow_reject=True)
        # The head cell must be open, or this is not the shaft: the first version read a solid cap
        # over a neighbouring, undug column and stopped the course at 6 s, before the bot had
        # picked up its dirt and placed the real cap.
        head_open = air(STAND_Y - 2)
        capped = not air(STAND_Y - 1)
        return deep and head_open and capped, f"feet=({x},{y},{z}) surface={STAND_Y} head_open={head_open} capped={capped}"

    def judge(self, ctx):
        ok, detail = self._sealed(ctx)
        yield Criterion(f"dug in and sealed, held {self.HOLD_S} s", ok and ctx.geo.get("sealed_since") is not None
                        and time.time() - ctx.geo["sealed_since"] >= self.HOLD_S - 1, detail)


def _count(ctx, etype):
    r = ctx.rcon.cmd(f"execute if entity @e[type={etype}]", allow_reject=True)
    if "Count:" not in r:
        return 0
    try:
        return int(r.split("Count:")[1].strip().split()[0])
    except (IndexError, ValueError):
        return -1


def _pearls_in_inventory(inv):
    totals = inventory_counts(inv)
    return None if totals is None else totals.get("minecraft:ender_pearl", 0)


class MobEndermen(MobMelee):
    """TWO ENDERMEN, THE NETHER'S KILLER, ON FLAT GROUND (2026-09-25).

    7 of the last 10 nether deaths on the rung-ender resumes were endermen -- slain outright or
    knocked off a rim -- in full armour with a diamond sword, often two at once; health 12 -> 0 in
    about twenty seconds. No course had ever put the bot in front of one.

    The kit is the nether kit: diamond sword, full iron armour. The fight is started the way the pearl
    hunt starts it (KillEndermanTask -> KillEntitiesTask on endermen, `@test killender`). Flat ground,
    so a fall cannot be the verdict. Gates: both endermen dead and the bot alive. Damage taken and
    fight length are recorded, not gated.
    """
    id = "mob_endermen"
    tier = "gate"
    duration = 150
    bot_kit = ["item replace entity {name} weapon.mainhand with diamond_sword",
               "item replace entity {name} armor.head with iron_helmet",
               "item replace entity {name} armor.chest with iron_chestplate",
               "item replace entity {name} armor.legs with iron_leggings",
               "item replace entity {name} armor.feet with iron_boots"]

    def build(self, arena, ctx):
        # The old 14-block half-width left a target 2 blocks from the void.
        # Clearing old pillars out to 16 also erased the barrier wall.
        # sideA lost the player to the void on retry. Keep the rim beyond
        # the reset and inside the 40-block arena preparation area.
        # A three-high rim was itself a pillar destination in sideAudit.
        # Seal it to the top of the cleared region, including a high lid.
        arena.flat_field(half=32, grass=False, wall=False)
        for edge in (-32, 32):
            ctx.rcon.cmd(f"fill -32 {STAND_Y} {edge} 32 -40 {edge} barrier")
            ctx.rcon.cmd(f"fill {edge} {STAND_Y} -32 {edge} -40 32 barrier")
        ctx.rcon.cmd("fill -32 -40 -32 32 -40 32 barrier")
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"
        ctx.geo["fps"] = []

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set midnight")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd("difficulty normal")
        ctx.rcon.cmd("kill @e[type=enderman]")
        ctx.rcon.cmd(f"effect give {ctx.bot.name} minecraft:instant_health 1 10 true")
        time.sleep(0.5)
        ok, st = ctx.bot.py.try_call("lavaEntryStats")
        ctx.geo["deaths0"] = int(st.get("deaths", 0)) if ok and isinstance(st, dict) else None
        self.spawn_pair(ctx, ((6.5, 0.5), (-5.5, 3.5)))
        ctx.bot.cmd("@test killender")

    def spawn_pair(self, ctx, positions):
        # Walking out of range can despawn a calm enderman. An empty
        # arena alone gave a pass with just 37 damage in canopyRepeat.
        ctx.rcon.cmd("scoreboard objectives add ucEnderKills minecraft.killed:minecraft.enderman",
                     allow_reject=True)
        ctx.rcon.cmd(f"scoreboard players set {ctx.bot.name} ucEnderKills 0")
        ctx.bot.py.call("resetRunCounters")
        for x, z in positions:
            ctx.rcon.cmd(f"execute positioned {x} {STAND_Y} {z} summon enderman "
                         "run data merge entity @s {PersistenceRequired:1b}")
        ctx.geo["spawned"] = _count(ctx, "enderman")
        time.sleep(2)

    def early_stop(self, ctx):
        return _count(ctx, "enderman") == 0

    def judge(self, ctx):
        left = _count(ctx, "enderman")
        ok, st = ctx.bot.py.try_call("lavaEntryStats")
        d1 = int(st.get("deaths", 0)) if ok and isinstance(st, dict) else None
        d0 = ctx.geo.get("deaths0")
        died = None if d0 is None or d1 is None else d1 - d0
        hps = [s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None]
        low = min(hps) if hps else None
        yield Criterion("two endermen were spawned", ctx.geo.get("spawned") == 2,
                        f"count_at_spawn={ctx.geo.get('spawned')}")
        kills = ctx.rcon.score(ctx.bot.name, "ucEnderKills")
        yield Criterion("both kills credited to the bot", left == 0 and kills == 2,
                        f"remaining={left} kills={kills}")
        read, inventory = ctx.bot.py.try_call("getInventoryFull")
        pearls = _pearls_in_inventory(inventory) if read else None
        yield Criterion("pearl inventory at judgement", pearls is not None,
                        f"enderPearls={pearls if pearls is not None else 'unavailable'}", gate=False)
        yield Criterion("the bot did not die", died == 0,
                        f"deaths={died} min_hp={low} dmgTaken={_stat(ctx, 'dmgTaken')} dw={_stat(ctx, 'dw')} "
                        f"dealt={_stat(ctx, 'dealt')} swingHits={_stat(ctx, 'swingHits')} "
                        f"ctl={_stat(ctx, 'ctl')} mdTung={_stat(ctx, 'mdTung')} hits={_stat(ctx, 'hits')}")


class MobEndermenHurt(MobEndermen):
    """THE SAME TWO ENDERMEN, MET HALF HEALED (2026-09-25).

    mob_endermen at full health passed 4/4 on the day it was built (damage 0-11, min hp 8.7): two
    endermen on flat ground are not what kills the bot. In the nether it met them half healed --
    health 12-16 after the previous fight and no regeneration under 18 food. This starts the same
    fight at 10 health with 20 food, so what the bot does about its own health is part of the test.
    """
    id = "mob_endermen_hurt"

    def spawn_pair(self, ctx, positions):
        # Vanilla rejects player NBT writes. Measure the actual starting HP
        # and exclude setup damage from the per-tick combat counters.
        rule = "gamerule minecraft:natural_health_regeneration"
        try:
            ctx.rcon.cmd(f"{rule} false")
            full = ctx.bot.health()
            if full != 20:
                raise RuntimeError(f"Expected a healthy player before staging, got {full}")
            ctx.rcon.cmd(f"damage {ctx.bot.name} 10 minecraft:generic")
            time.sleep(1)
            hp = ctx.bot.health()
            if hp != 10:
                raise RuntimeError(f"Expected 10 HP after staging, got {hp}")
            super().spawn_pair(ctx, positions)
            ctx.geo["prepared_hp"] = hp
            ctx.log(f"  pre-fight HP={hp}, counters reset after staging")
        finally:
            ctx.rcon.cmd(f"{rule} true")


class MobEndermenShelter(MobEndermenHurt):
    """THE HURT FIGHT WITH BLOCKS IN THE PACK: THE SHELTER TACTIC (2026-09-25).

    The pearl hunt builds a four-block pillar in the open or uses a low roof when
    headroom is limited. The Nether kit carries netherrack, so this gives it 32. Endermen are
    summoned further out and calm, so the bot has to build, provoke and let them come. The
    fight is the pearl hunt itself (`@test huntender` = KillEndermanTask), not a bare kill task. Same gates as
    mob_endermen; min_hp and damage are the numbers to compare with mob_endermen_hurt.
    """
    id = "mob_endermen_shelter"
    duration = 180
    spawn_positions = ((12.5, 0.5), (-10.5, 6.5))
    bot_kit = MobEndermen.bot_kit + ["give {name} netherrack 32"]

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set midnight")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd("difficulty normal")
        ctx.rcon.cmd("kill @e[type=enderman]")
        # Another course leaves natural regeneration off, and the hunt heals by standing still:
        # measured, 2 minutes "healing" at 8 hp. The nether has it on.
        ctx.rcon.cmd("gamerule minecraft:natural_health_regeneration true", allow_reject=True)
        # The previous run's pillars stay in the arena otherwise, and an enderman standing on one
        # is level with the next pillar's top (measured: "placed 2", hit from the side).
        ctx.rcon.cmd(f"fill -16 {STAND_Y} -16 16 {STAND_Y + 8} 16 air", allow_reject=True)
        self.build_cover(ctx)
        time.sleep(0.5)
        ok, st = ctx.bot.py.try_call("lavaEntryStats")
        ctx.geo["deaths0"] = int(st.get("deaths", 0)) if ok and isinstance(st, dict) else None
        self.spawn_pair(ctx, self.spawn_positions)
        ctx.bot.cmd("@test huntender")

    def build_cover(self, ctx):
        pass


def _unhurt_under_cover(damage, ledger):
    """Require the chain and the independent client tick ledger to agree."""
    try:
        hits, lost, *_ = (ledger or "").split("/")
        return float(damage) == 0 and int(hits) == 0 and float(lost) == 0
    except (TypeError, ValueError):
        return False


class MobHoglins(MobEndermenShelter):
    """Two hoglins at the shore of a lava strip: hunted for meat, neither may touch the bot.

    neth1 and neth5 (2026-12-23) both died of the throw, not of the damage. The strip lies three
    blocks behind the start, where a ground fight ends sooner or later.
    """
    id = "mob_hoglins"
    duration = 120
    spawn_positions = ((14.5, 0.5), (15.5, 5.5))
    bot_kit = ["item replace entity {name} weapon.mainhand with iron_sword",
               "item replace entity {name} weapon.offhand with shield",
               "item replace entity {name} armor.head with iron_helmet",
               "item replace entity {name} armor.chest with iron_chestplate",
               "item replace entity {name} armor.legs with iron_leggings",
               "item replace entity {name} armor.feet with iron_boots",
               "give {name} netherrack 32"]
    ERRAND = "@test hunthoglin"

    def build_cover(self, ctx):
        ctx.rcon.cmd("kill @e[type=hoglin]", allow_reject=True)
        ctx.rcon.cmd(f"fill -9 {STAND_Y - 2} -13 -3 {STAND_Y - 2} 13 stone", allow_reject=True)
        ctx.rcon.cmd(f"fill -8 {STAND_Y - 1} -12 -4 {STAND_Y - 1} 12 lava")
        ctx.geo["lava"] = True

    def spawn_pair(self, ctx, positions):
        for x, z in positions:
            ctx.rcon.cmd(f"execute positioned {x} {STAND_Y} {z} summon hoglin run data merge entity @s "
                         "{PersistenceRequired:1b,IsImmuneToZombification:1b,Age:0}")
        ctx.geo["spawned"] = _count(ctx, "hoglin")
        time.sleep(2)

    def drive_start(self, ctx):
        # Hoglins reach the bot in two seconds. The errand has to be running before they are there:
        # the first version gave it afterwards and the fight began in contact, with no chain active.
        spots, self.spawn_positions = self.spawn_positions, ()
        try:
            super().drive_start(ctx)
        finally:
            self.spawn_positions = spots
        if self.ERRAND.startswith("@get"):
            ctx.bot.cmd(self.ERRAND)
            time.sleep(1)
        self.spawn_pair(ctx, spots)
        if not self.ERRAND.startswith("@get"):
            ctx.bot.cmd(self.ERRAND)

    def early_stop(self, ctx):
        return _count(ctx, "hoglin") == 0 or ctx.deaths() > 0

    def judge(self, ctx):
        left = _count(ctx, "hoglin")
        hps = [s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None]
        yield Criterion("two hoglins were spawned", ctx.geo.get("spawned") == 2, f"count={ctx.geo.get('spawned')}")
        yield Criterion("both are dead", left == 0, f"remaining={left}")
        yield Criterion("the bot did not die", ctx.deaths() == 0,
                        f"deaths={ctx.deaths()} min_hp={min(hps) if hps else None} dmgTaken={_stat(ctx, 'dmgTaken')}")
        yield Criterion("never thrown", (_stat(ctx, "dmgTaken") or 0) == 0,
                        f"dmgTaken={_stat(ctx, 'dmgTaken')}", gate=False)

    def cleanup(self, ctx):
        ctx.rcon.cmd("kill @e[type=hoglin]", allow_reject=True)
        if ctx.geo.get("lava"):
            ctx.rcon.cmd(f"fill -8 {STAND_Y - 1} -12 -4 {STAND_Y - 1} 12 stone", allow_reject=True)
        super().cleanup(ctx)


class MobHoglinsDefence(MobHoglins):
    """The same two while the bot is on another errand: the defence has to climb by itself."""
    id = "mob_hoglins_defence"
    spawn_positions = ((13.5, 0.5), (13.5, 5.5))
    ERRAND = "@get oak_log 1"


class _Canopy:
    def build_cover(self, ctx):
        # The player and both endermen can walk under this curtain. An eye
        # three blocks above the start has to look through solid wart.
        ctx.rcon.cmd(f"fill 4 {STAND_Y + 3} -8 4 {STAND_Y + 5} 8 warped_wart_block")
        ctx.geo["canopy"] = True

    def cleanup(self, ctx):
        if ctx.geo.get("canopy"):
            ctx.rcon.cmd(f"fill 4 {STAND_Y + 3} -8 4 {STAND_Y + 5} 8 air replace warped_wart_block",
                         allow_reject=True)
        super().cleanup(ctx)


class MobEndermenCanopy(_Canopy, MobEndermenShelter):
    """The nearest pillar has no view of either target through a high canopy."""
    id = "mob_endermen_canopy"
    # At x=12 a wandering target reached the start during regeneration
    # (canopyWander, 17 s), making the near pillar a valid choice.
    # Leave room to wander without disabling normal AI or relaxing the gate.
    spawn_positions = ((20.5, 1.5), (20.5, -1.5))

    # Enough for pillars, not a 3x3 roof. The full kit is exercised
    # separately on this very geometry below.
    bot_kit = MobEndermen.bot_kit + ["give {name} netherrack 8"]

    def drive_tick(self, ctx, t):
        if ctx.geo.get("near_target") or t > 30:
            return
        near = ctx.rcon.cmd(f"execute if block 0 {STAND_Y} 0 air if entity "
                            f"@e[type=enderman,x=-32,y={STAND_Y},z=-32,dx=35,dy=2,dz=64]",
                            allow_reject=True)
        if "passed" in near.lower():
            ctx.geo["near_target"] = True
            ctx.log(f"  enderman crossed before the start cell was occupied at {t:.1f}s")

    def judge(self, ctx):
        yield from super().judge(ctx)
        empty = "passed" in ctx.rcon.cmd(f"execute if block 0 {STAND_Y} 0 air").lower()
        yield Criterion("left the blind pillar site empty", empty,
                        f"empty={empty} crossed={bool(ctx.geo.get('near_target'))}")
        tops = [s["bot"] for s in ctx.samples if s.get("bot")
                and s["bot"][0] >= 5 and abs(s["bot"][1] - STAND_Y - 3) < 0.1]
        yield Criterion("fought from the visible side of the canopy", bool(tops),
                        f"top_samples={len(tops)}")


class MobEndermenLowRoof(MobEndermenShelter):
    """No pillar fits. An existing low roof offers a protected place to stand."""

    id = "mob_endermen_low_roof"

    def build_cover(self, ctx):
        ctx.rcon.cmd(f"fill -16 {STAND_Y + 4} -16 16 {STAND_Y + 4} 16 netherrack")
        ctx.rcon.cmd(f"fill -1 {STAND_Y + 2} -1 1 {STAND_Y + 2} 1 netherrack")
        ctx.geo["roof"] = True

    def judge(self, ctx):
        yield from super().judge(ctx)
        # Pickup is allowed to leave the shelter after the fight. Observe
        # where attacks happened, even when both kills fall between polls.
        targets = _stat(ctx, "roofTargets")
        damage = _stat(ctx, "dmgTaken")
        ledger = _stat(ctx, "dw")
        yield Criterion("both targets were attacked under cover", targets == "2",
                        f"roofTargets={targets} finalPosition={ctx.bot.pos()}")
        yield Criterion("no damage taken", _unhurt_under_cover(damage, ledger),
                        f"dmgTaken={damage} dw={ledger}")

    def cleanup(self, ctx):
        if ctx.geo.get("roof"):
            for h, r in ((4, 16), (2, 1)):
                ctx.rcon.cmd(f"fill {-r} {STAND_Y + h} {-r} {r} {STAND_Y + h} {r} air replace netherrack",
                             allow_reject=True)
        super().cleanup(ctx)


class MobEndermenNeighbour(MobEndermenLowRoof):
    """Can the hunt finish beside a neutral mob without hitting it?"""

    id = "mob_endermen_neighbour"
    spawn_positions = ((6.5, 0.5), (10.5, 0.5))
    neighbour = "@e[type=zombified_piglin,tag=ucNeighbour,limit=1]"

    def health(self, ctx):
        value = ctx.rcon.cmd(f"data get entity {self.neighbour} Health", allow_reject=True)
        match = re.search(r"(?:^|\s)(\d+(?:\.\d+)?)f?\s*$", value or "")
        return float(match.group(1)) if match else None

    def build_cover(self, ctx):
        super().build_cover(ctx)
        bot = ctx.bot.name
        ctx.rcon.cmd(f"item replace entity {bot} weapon.mainhand with stone_sword")
        ctx.rcon.cmd(f"item replace entity {bot} inventory.17 with stone_axe")
        for tool, objective in (("stone_sword", "ucSword"), ("stone_axe", "ucAxe")):
            ctx.rcon.cmd(f"scoreboard objectives add {objective} minecraft.used:minecraft.{tool}",
                         allow_reject=True)
            ctx.rcon.cmd(f"scoreboard players set {bot} {objective} 0")
        # Stand just inside the roof, off the sight line along +X. Normal
        # enderman AI, normal player cooldown and vanilla sweeping damage.
        ctx.rcon.cmd(f"kill {self.neighbour}", allow_reject=True)
        ctx.rcon.cmd(f"summon zombified_piglin 1.8 {STAND_Y} 1.32 "
                     "{Tags:[\"ucNeighbour\"],NoAI:1b,PersistenceRequired:1b}")
        ctx.geo["neutral_before"] = self.health(ctx)

    def judge(self, ctx):
        yield from super().judge(ctx)
        before, after = ctx.geo.get("neutral_before"), self.health(ctx)
        sword, axe = (ctx.rcon.score(ctx.bot.name, obj) for obj in ("ucSword", "ucAxe"))
        yield Criterion("the neutral neighbour stayed unhurt", before == after == 20,
                        f"neighbourHP={before}->{after} sword={sword} axe={axe}")
        yield Criterion("used the single-target tool", (axe or 0) > 0,
                        f"sword={sword} axe={axe}")

    def cleanup(self, ctx):
        ctx.rcon.cmd(f"kill {self.neighbour}", allow_reject=True)
        super().cleanup(ctx)


class MobEndermenPacked(MobEndermenLowRoof):
    """After building, switch away from blocks even when the tool is in the pack."""

    id = "mob_endermen_packed"

    def build_cover(self, ctx):
        super().build_cover(ctx)
        bot = ctx.bot.name
        ctx.rcon.cmd(f"clear {bot} minecraft:diamond_sword", allow_reject=True)
        ctx.rcon.cmd(f"item replace entity {bot} weapon.mainhand with netherrack 32")
        ctx.rcon.cmd(f"item replace entity {bot} inventory.17 with diamond_sword")
        ctx.geo["initial_hand"] = ctx.rcon.held_item(bot)
        check = ctx.rcon.cmd(f"execute if items entity {bot} inventory.17 diamond_sword", allow_reject=True)
        ctx.geo["packed"] = "passed" in check.lower()
        ctx.rcon.cmd("scoreboard objectives add ucPackedUse minecraft.used:minecraft.diamond_sword",
                     allow_reject=True)
        ctx.rcon.cmd(f"scoreboard players set {bot} ucPackedUse 0")

    def judge(self, ctx):
        yield from super().judge(ctx)
        held = ctx.geo.get("initial_hand")
        yield Criterion("started with a block and the tool outside the hotbar",
                        "netherrack" in (held or "") and ctx.geo["packed"], f"held={held}")
        uses = ctx.rcon.score(ctx.bot.name, "ucPackedUse")
        yield Criterion("server counted use of the packed item", uses is not None and uses > 0,
                        f"uses={uses}")


class MobEndermenPillar(MobEndermenShelter):
    """Resume the hunt on the narrow three-block column left by a previous task."""

    id = "mob_endermen_pillar"

    def build_cover(self, ctx):
        ctx.rcon.cmd(f"fill 2 {STAND_Y} 0 2 {STAND_Y + 2} 0 netherrack")
        ctx.geo["pillar"] = True
        ctx.rcon.cmd(f"tp {ctx.bot.name} 2.5 {STAND_Y + 3} 0.5 -90 0")

    def judge(self, ctx):
        yield from super().judge(ctx)
        targets = _stat(ctx, "pillarTargets")
        damage = _stat(ctx, "dmgTaken")
        ledger = _stat(ctx, "dw")
        yield Criterion("both targets attacked from the column", targets == "2",
                        f"pillarTargets={targets} finalPosition={ctx.bot.pos()}")
        yield Criterion("no damage taken", _unhurt_under_cover(damage, ledger),
                        f"dmgTaken={damage} dw={ledger}")

    def cleanup(self, ctx):
        if ctx.geo.get("pillar"):
            ctx.rcon.cmd(f"fill 2 {STAND_Y} 0 2 {STAND_Y + 2} 0 air replace netherrack",
                         allow_reject=True)
        super().cleanup(ctx)


class _RoofTrace(MobEndermenLowRoof):
    trace_name = "post-edge"

    def drive_start(self, ctx):
        # The first firmMixed run left the completed roof at 132 s
        # on video. A retry in the same suite stayed under cover.
        movement_trace.start(ctx, self.trace_name)
        super().drive_start(ctx)

    def drive_tick(self, ctx, t):
        super().drive_tick(ctx, t)
        self.observe(ctx)

    @staticmethod
    def observe(ctx):
        for row in movement_trace.drain(ctx):
            if row["event"] != "end-client-tick":
                continue
            tasks = row["tasks"]
            x, y, z = row["pos"]
            sample = (row["seq"], round(x, 3), round(y, 3), round(z, 3), row["hp"])
            grounded = row["ground"] and abs(y - STAND_Y) < 0.01
            # The server correction clears onGround for one client tick.
            # Test that packet's position, not any later walk to the west.
            if ("correction" in ctx.geo and row["seq"] > ctx.geo["correction"]
                    and abs(x + 0.08) < 0.001 and abs(y - STAND_Y) < 0.001 and abs(z - 0.5) < 0.001):
                ctx.geo.setdefault("at_edge", sample)
                if "age" in row:
                    ctx.geo.setdefault("edge_age", row["age"])
            if "edge_age" in ctx.geo and "age" in row:
                # Trace sequence also counts events within a client tick.
                # A return can immediately overshoot the centre (stowReturn).
                g = ctx.geo
                age = row["age"]
                delta = age - g["edge_age"]
                moving = row["keys"][:4] != "...."
                if moving:
                    g.setdefault("first_key_ticks", delta)
                if age != g.get("previous_age", age - 1) + 1:
                    g["quiet_centre"] = 0
                g["previous_age"] = age
                if grounded and not moving and 0 <= x < 1 and 0 <= z < 1:
                    g["quiet_centre"] = g.get("quiet_centre", 0) + 1
                    if g["quiet_centre"] == 20:
                        g.setdefault("settled_ticks", delta - 19)
                else:
                    g["quiet_centre"] = 0
            if "EndermanShelterTask" in tasks:
                ctx.geo["last_shelter"] = sample
                if "GetToBlockTask" in tasks:
                    ctx.geo["last_approach"] = sample
                # The builder crosses the future centre repeatedly. In
                # latchPost the first crossing was tick 187, the hold 585.
                if "PlaceBlockTask" in tasks:
                    ctx.geo.pop("centres", None)
                if grounded and tasks[-1] == "EndermanShelterTask":
                    for cx, cz in ((-1, 0), (0, 1)):
                        if cx <= x < cx + 1 and cz <= z < cz + 1:
                            ctx.geo.setdefault("centres", {}).setdefault((cx, cz), sample)
                    if "at_edge" in ctx.geo and 0 <= x < 1 and 0 <= z < 1:
                        ctx.geo.setdefault("returned", sample)
            # Keep the transition on the first frame that actually shows it.
            # The task chain can be idle by judgement after respawn or pickup.
            for action in ("KillEntitiesTask", "RunAwayFromHostilesTask"):
                if action in tasks and "last_shelter" in ctx.geo:
                    ctx.geo.setdefault("handoffs", {}).setdefault(
                        action, (ctx.geo.get("last_approach"), ctx.geo["last_shelter"], sample))

    def drive_stop(self, ctx):
        try:
            self.observe(ctx)
        finally:
            super().drive_stop(ctx)

    def cleanup(self, ctx):
        try:
            movement_trace.stop(ctx)
        finally:
            super().cleanup(ctx)


class MobEndermenReturn(_RoofTrace):
    """Displace the fighter by half a block during the first engagement."""
    id = "mob_endermen_return"
    trace_name = "roof-return"

    def drive_tick(self, ctx, t):
        super().drive_tick(ctx, t)
        if ("correction" not in ctx.geo and _stat(ctx, "roofTargets") == "1"
                and _count(ctx, "enderman") == 2):
            # A server position correction puts the player just outside
            # the centre, still under the same solid roof. Leave aim and
            # health untouched. An immediate chase can take it into the open.
            ctx.geo["correction"] = ctx.geo["sequence"]
            ctx.rcon.cmd(f"tp {ctx.bot.name} -0.08 {STAND_Y} 0.5")

    def judge(self, ctx):
        yield from super().judge(ctx)
        edge = ctx.geo.get("at_edge")
        back = ctx.geo.get("returned")
        yield Criterion("correction reached the client under the roof", edge is not None,
                        f"issuedAfter={ctx.geo.get('correction')} edge={edge}")
        yield Criterion("regained the centre without a chase or retreat",
                        bool(edge and back and back[0] > edge[0] and not ctx.geo.get("handoffs")),
                        f"returned={back} handoffs={ctx.geo.get('handoffs')}")
        key = ctx.geo.get("first_key_ticks")
        settled = ctx.geo.get("settled_ticks")
        yield Criterion("moved back and stayed in the centre for 20 consecutive quiet ticks",
                        key is not None and settled is not None and 0 <= key < settled,
                        f"first movement={key} start of quiet hold={settled} client ticks after correction")


class MobEndermenPostEdge(_RoofTrace):
    """One sunken corner makes the starting footprint too small for a roof."""

    id = "mob_endermen_post_edge"

    def build_cover(self, ctx):
        ctx.rcon.cmd(f"setblock 1 {STAND_Y-2} -1 stone", allow_reject=True)
        ctx.rcon.cmd(f"setblock 1 {STAND_Y-1} -1 air")
        ctx.geo["edge"] = True

    def judge(self, ctx):
        yield from super().judge(ctx)
        # Both adjacent flat centres are valid. Check the ceiling itself,
        # since the player may already have moved to collect drops.
        for cx, cz in ((-1, 0), (0, 1)):
            cells = [f"if block {x} {STAND_Y+2} {z} netherrack"
                     for x in range(cx-1, cx+2) for z in range(cz-1, cz+2)]
            seen = ctx.rcon.cmd("execute " + " ".join(cells), allow_reject=True)
            if "Test passed" in seen:
                yield Criterion("built on neighbouring ground", True, f"centre=({cx},{cz})")
                arrival = ctx.geo.get("centres", {}).get((cx, cz))
                yield Criterion("observed the shelter task at the roof centre", arrival is not None,
                                f"first_grounded={arrival} handoffs={ctx.geo.get('handoffs')}")
                return
        yield Criterion("built on neighbouring ground", False,
                        f"no complete adjacent roof, handoffs={ctx.geo.get('handoffs')}")

    def cleanup(self, ctx):
        try:
            if ctx.geo.get("edge"):
                ctx.rcon.cmd(f"setblock 1 {STAND_Y-1} -1 stone", allow_reject=True)
                ctx.rcon.cmd(f"fill -5 {STAND_Y} -5 5 {STAND_Y+5} 5 air replace netherrack",
                             allow_reject=True)
        finally:
            super().cleanup(ctx)


class MobEndermenPost(MobEndermenLowRoof):
    """Build a supported roof in the open on the original shelter course."""

    id = "mob_endermen_post"

    def build_cover(self, ctx):
        pass

    def judge(self, ctx):
        yield from super().judge(ctx)
        roof = [f"if block {x} {STAND_Y + 2} {z} netherrack"
                for x in range(-1, 2) for z in range(-1, 2)]
        result = ctx.rcon.cmd("execute " + " ".join(roof), allow_reject=True)
        yield Criterion("built the full roof in the open", "Test passed" in result, result)
        posts = []
        for x, z in ((2, 0), (-2, 0), (0, 2), (0, -2)):
            checks = [f"if block {x} {STAND_Y + h} {z} netherrack" for h in range(3)]
            if "Test passed" in ctx.rcon.cmd("execute " + " ".join(checks), allow_reject=True):
                posts.append((x, z))
        yield Criterion("roof attached to a side post", bool(posts), f"posts={posts}")

    def cleanup(self, ctx):
        ctx.rcon.cmd(f"fill -2 {STAND_Y} -2 2 {STAND_Y + 2} 2 air replace netherrack",
                     allow_reject=True)
        super().cleanup(ctx)


class MobEndermenAwning(_Canopy, MobEndermenLowRoof):
    """Attach a new low ceiling to the underside of an existing canopy."""

    id = "mob_endermen_awning"
    spawn_positions = MobEndermenCanopy.spawn_positions

    def judge(self, ctx):
        yield from super().judge(ctx)
        # Verify the constructed footprint without replacing any blocks.
        checks = [f"if block {x} {STAND_Y + 2} {z} netherrack"
                  for x in range(3, 6) for z in range(-1, 2)]
        result = ctx.rcon.cmd("execute " + " ".join(checks), allow_reject=True)
        yield Criterion("built the full roof under the canopy", "Test passed" in result, result)


class MobEndermenAlcove(MobEndermenLowRoof):
    """A low cavern with no ready shelter. Open the wall and keep the roof."""

    id = "mob_endermen_alcove"
    spawn_positions = ((12.5, 2.5), (10.5, -1.5))
    bot_kit = MobEndermenShelter.bot_kit + ["give {name} iron_pickaxe"]

    def build_cover(self, ctx):
        ctx.geo["wall"] = True
        ctx.rcon.cmd(f"fill -16 {STAND_Y + 4} -16 16 {STAND_Y + 4} 16 netherrack")
        ctx.rcon.cmd(f"fill -3 {STAND_Y} -1 -1 {STAND_Y + 2} 1 netherrack")

    def judge(self, ctx):
        yield from super().judge(ctx)
        checks = [f"if block {x} {STAND_Y + h} 0 minecraft:air"
                  for x in (-1, -2) for h in (0, 1)]
        checks += [f"if block {x} {STAND_Y + 2} {z} minecraft:netherrack"
                   for x in (-3, -2, -1) for z in (-1, 0, 1)]
        result = ctx.rcon.cmd("execute " + " ".join(checks), allow_reject=True)
        yield Criterion("two blocks deep with the roof intact", "Test passed" in result, result)

    def cleanup(self, ctx):
        if ctx.geo.get("wall"):
            ctx.rcon.cmd(f"fill -3 {STAND_Y} -1 -1 {STAND_Y + 2} 1 air replace netherrack",
                         allow_reject=True)
            ctx.rcon.cmd(f"fill -16 {STAND_Y + 4} -16 16 {STAND_Y + 4} 16 air replace netherrack",
                         allow_reject=True)
        super().cleanup(ctx)


class MobEndermenSideView(MobEndermenAlcove):
    """Both initial sight lines pass through one side of the recess."""

    id = "mob_endermen_side_view"
    spawn_positions = ((12.5, 9.5), (11.5, 10.5))

    def judge(self, ctx):
        yield from super().judge(ctx)
        # Keep the lower side wall. Only the eye-level block needs to go.
        result = ctx.rcon.cmd(f"execute if block -1 {STAND_Y} 1 netherrack "
                              f"if block -1 {STAND_Y + 1} 1 air", allow_reject=True)
        yield Criterion("side window above an intact sill", "Test passed" in result, result)


class MobEndermenSeparateFloor(MobEndermenShelter):
    """A hidden enderman upstairs must not draw the hunt into a vertical shaft."""

    id = "mob_endermen_separate_floor"
    duration = 80
    bot_kit = MobEndermenShelter.bot_kit + ["give {name} iron_pickaxe"]

    def build(self, arena, ctx):
        arena.flat_field(half=32, grass=False)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"
        ctx.geo["fps"] = []

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set midnight")
        ctx.rcon.cmd("difficulty normal")
        ctx.rcon.cmd("kill @e[type=enderman]")
        ctx.rcon.cmd(f"fill -30 {STAND_Y} -10 30 {STAND_Y + 9} 10 air", allow_reject=True)
        ctx.rcon.cmd(f"fill -30 {STAND_Y + 4} -10 30 {STAND_Y + 5} 10 netherrack")
        # More nearby blocks than the scanner's 40-entry cache can retain.
        ctx.rcon.cmd(f"fill -4 {STAND_Y - 1} -4 4 {STAND_Y - 1} 4 warped_nylium")
        ctx.rcon.cmd(f"fill 25 {STAND_Y - 1} -2 28 {STAND_Y - 1} 2 warped_nylium")
        self.spawn_hidden(ctx)
        ctx.geo["spawned"] = _count(ctx, "enderman")
        ctx.bot.py.call("resetRunCounters")
        time.sleep(2)
        ctx.bot.cmd("@test huntender")

    def spawn_hidden(self, ctx):
        ctx.rcon.cmd(f"summon enderman 3.5 {STAND_Y + 6} 0.5 {{NoAI:1b}}")

    def early_stop(self, ctx):
        # A single poll also passed a bot running back and forth at full
        # speed. Require it to settle and stay at the far patch.
        if len(ctx.samples) < 2:
            return False
        a, b = [s.get("bot") for s in ctx.samples[-2:]]
        return (a is not None and b is not None
                and all(p[0] >= 24 and abs(p[1] - STAND_Y) < 0.5 for p in (a, b))
                and (a[0] - b[0]) ** 2 + (a[2] - b[2]) ** 2 < 1)

    def judge(self, ctx):
        yield Criterion("hidden target left alone", ctx.geo["spawned"] == 1
                        and _count(ctx, "enderman") == 1, f"spawned={ctx.geo['spawned']}")
        yield Criterion("reached the open ground on the same floor", bool(self.early_stop(ctx)),
                        f"position={ctx.bot.pos()}")
        stalls = _stat(ctx, "navStall")
        yield Criterion("no progress watchdog replans on the flat route", stalls == "0/0",
                        f"navStall={stalls}")
        # A fill with the same block changes only missing ceiling cells.
        check = ctx.rcon.cmd(f"fill -30 {STAND_Y + 4} -10 30 {STAND_Y + 5} 10 netherrack",
                             allow_reject=True)
        yield Criterion("no ceiling blocks missing", "no blocks were filled" in check.lower(), check)

    def cleanup(self, ctx):
        ctx.rcon.cmd("kill @e[type=enderman]", allow_reject=True)
        ctx.rcon.cmd(f"fill -30 {STAND_Y + 4} -10 30 {STAND_Y + 5} 10 air", allow_reject=True)
        ctx.rcon.cmd(f"fill -4 {STAND_Y - 1} -4 4 {STAND_Y - 1} 4 stone", allow_reject=True)
        ctx.rcon.cmd(f"fill 25 {STAND_Y - 1} -2 28 {STAND_Y - 1} 2 stone", allow_reject=True)
        super().cleanup(ctx)


class MobEndermenForestShelf(MobEndermenSeparateFloor):
    """Prefer a populated forest on a higher terrace to an empty patch below."""

    id = "mob_endermen_forest_shelf"

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set midnight")
        ctx.rcon.cmd("difficulty normal")
        ctx.rcon.cmd("kill @e[type=enderman]")
        ctx.rcon.cmd(f"fill -30 {STAND_Y} -10 30 {STAND_Y + 12} 10 air", allow_reject=True)
        ctx.rcon.cmd(f"fill -28 {STAND_Y - 1} -2 -25 {STAND_Y - 1} 2 warped_nylium")
        for step in range(7):
            ctx.rcon.cmd(f"fill {4 + step} {STAND_Y} -5 {4 + step} {STAND_Y + step} 5 netherrack")
        ctx.rcon.cmd(f"fill 11 {STAND_Y} -5 27 {STAND_Y + 5} 5 netherrack")
        ctx.rcon.cmd(f"fill 11 {STAND_Y + 6} -5 27 {STAND_Y + 6} 5 warped_nylium")
        ctx.rcon.cmd(f"summon enderman 23.5 {STAND_Y + 7} 0.5 {{NoAI:1b}}")
        ctx.geo["spawned"] = _count(ctx, "enderman")
        ctx.bot.py.call("resetRunCounters")
        time.sleep(2)
        ctx.bot.cmd("@test huntender")

    def early_stop(self, ctx):
        return any(pos and 11 <= pos[0] < 28 and abs(pos[1] - STAND_Y - 7) < 0.5
                   and -5 <= pos[2] < 6 for pos in (s.get("bot") for s in ctx.samples))

    def judge(self, ctx):
        yield Criterion("one enderman on the high patch", ctx.geo["spawned"] == 1,
                        f"spawned={ctx.geo['spawned']}")
        yield Criterion("reached the occupied shelf", self.early_stop(ctx),
                        f"position={ctx.bot.pos()}")
        yield Criterion("skipped the empty patch", not any(s.get("bot") and s["bot"][0] <= -24
                        for s in ctx.samples), f"samples={len(ctx.samples)}")
        damage, ledger = _stat(ctx, "dmgTaken"), _stat(ctx, "dw")
        yield Criterion("no damage on approach", _unhurt_under_cover(damage, ledger),
                        f"dmgTaken={damage} dw={ledger}")

    def cleanup(self, ctx):
        ctx.rcon.cmd(f"fill 4 {STAND_Y} -5 27 {STAND_Y + 12} 5 air", allow_reject=True)
        ctx.rcon.cmd(f"fill -28 {STAND_Y - 1} -2 -25 {STAND_Y - 1} 2 stone", allow_reject=True)
        super().cleanup(ctx)


class MobEndermenDistantWall(MobEndermenSeparateFloor):
    """A distant mob at the same height behind a wall is outside the encounter."""

    id = "mob_endermen_distant_wall"

    def wall(self, ctx, block):
        return ctx.rcon.cmd(f"fill -15 {STAND_Y} -10 -15 {STAND_Y + 3} 10 {block}",
                            allow_reject=True)

    def spawn_hidden(self, ctx):
        self.wall(ctx, "netherrack")
        ctx.rcon.cmd(f"summon enderman -28.5 {STAND_Y} 0.5 {{NoAI:1b}}")

    def judge(self, ctx):
        yield from super().judge(ctx)
        check = self.wall(ctx, "netherrack")
        yield Criterion("no wall blocks missing", "no blocks were filled" in check.lower(), check)

    def cleanup(self, ctx):
        self.wall(ctx, "air")
        super().cleanup(ctx)


class MobPigs(Scenario):
    """THREE PIGS ON A FIELD, GET THREE PORKCHOPS (full53, 2026-09-29).

    In full53 the bot spent most of seven minutes on "Collect 140 units of food: Killing pig" in a
    birch forest with pigs two or three blocks away on many frames, still in "Long haul to entity
    via the drive" and not striking. Here: open grass, three pigs, a sword, daytime, @get porkchop 3.
    The time to three porkchops is the measure; a player does this in about fifteen seconds.
    """
    id = "mob_pigs"
    tier = "gate"
    needs_victim = False
    duration = 120
    bot_kit = KIT_SWORD
    MAX_S = 45

    def build(self, arena, ctx):
        arena.flat_field(half=14, grass=True)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"
        ctx.geo["fps"] = []

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("kill @e[type=pig]")
        ctx.rcon.cmd("kill @e[type=item]")
        ctx.bot.py.try_call("resetRunCounters")
        for x, z in ((6.5, 4.5), (-5.5, 6.5), (4.5, -7.5)):
            ctx.rcon.cmd(f"summon pig {x} {STAND_Y} {z}")
        time.sleep(1)
        ctx.geo["t_cmd"] = time.time()
        ctx.bot.cmd("@get porkchop 3")

    def _chops(self, ctx):
        r = ctx.rcon.cmd(f"clear {ctx.bot.name} minecraft:porkchop 0", allow_reject=True)
        m = re.search(r"(\d+)", r)
        return int(m.group(1)) if m and "Found" in r else 0

    def drive_tick(self, ctx, elapsed):
        if ctx.geo.get("done_at") is None and self._chops(ctx) >= 3:
            ctx.geo["done_at"] = time.time() - ctx.geo["t_cmd"]

    def early_stop(self, ctx):
        return ctx.geo.get("done_at") is not None

    def judge(self, ctx):
        t = ctx.geo.get("done_at")
        yield Criterion(f"three porkchops within {self.MAX_S} s", t is not None and t <= self.MAX_S,
                        f"t={None if t is None else round(t, 1)} chops={self._chops(ctx)} "
                        f"pigs_left={_count(ctx, 'pig')}")


class NightShelterExit(NightShelterFlat):
    """...and out again in the morning (full55, 2026-09-29).

    full55 spent the morning and ten more minutes in its own capped shaft: "primDrive NO ROUTE ...
    sz0", every heading of the food search refused, the body jumping on the spot. The shelter task
    ends at dawn and leaves the climb out to the navigator. Here: dig in and seal as in
    night_shelter_flat, then make it day and ask for a surface point eight blocks away.
    """
    id = "night_shelter_exit"
    duration = 120
    EXIT_S = 40
    # A mound, not the flat pad: the pad sits on the bottom of the world (-64), and the first runs
    # of this course dug through its last layer into the void.
    TOP = STAND_Y + 6

    def build(self, arena, ctx):
        arena.flat_field(half=14, grass=False)
        arena._fill(-10, STAND_Y, -10, 10, self.TOP - 1, 10, "dirt")
        ctx.geo["bot_spawn"] = f"0.5 {self.TOP} 0.5 -90 0"
        ctx.geo["fps"] = []

    def _sealed(self, ctx):
        pos = ctx.rcon.entity_pos(ctx.bot.name)
        if not pos:
            return False, "no position"
        x, y, z = int(pos[0] // 1), int(round(pos[1])), int(pos[2] // 1)

        def air(yy):
            return "passed" in ctx.rcon.cmd(f"execute if block {x} {yy} {z} #minecraft:air", allow_reject=True)
        ok = y == self.TOP - 3 and air(self.TOP - 2) and not air(self.TOP - 1)
        return ok, f"feet=({x},{y},{z}) surface={self.TOP}"

    def drive_tick(self, ctx, elapsed):
        if ctx.geo.get("exit_cmd_at") is None:
            now = time.time()
            if self._sealed(ctx)[0]:
                ctx.geo.setdefault("sealed_since", now)
            else:
                ctx.geo.pop("sealed_since", None)
            if now - ctx.geo.get("sealed_since", now) >= 3:
                ctx.rcon.cmd("time set 1500")
                time.sleep(2)
                ctx.bot.py.call("gotoXYZ", 8, self.TOP, 0)
                ctx.geo["exit_cmd_at"] = time.time()
        elif ctx.geo.get("out_at") is None:
            pos = ctx.rcon.entity_pos(ctx.bot.name)
            if pos and pos[1] >= self.TOP - 0.1 and abs(pos[0] - 8) < 2.5 and abs(pos[2]) < 2.5:
                ctx.geo["out_at"] = time.time() - ctx.geo["exit_cmd_at"]

    def early_stop(self, ctx):
        return ctx.geo.get("out_at") is not None

    def judge(self, ctx):
        yield Criterion("sealed in", ctx.geo.get("exit_cmd_at") is not None, "")
        t = ctx.geo.get("out_at")
        pos = ctx.rcon.entity_pos(ctx.bot.name)
        yield Criterion(f"out and at the surface point within {self.EXIT_S} s",
                        t is not None and t <= self.EXIT_S,
                        f"t={None if t is None else round(t, 1)} pos={pos}")


class DrownTunnel(Scenario):
    """UNDER WATER IN A FLOODED TUNNEL, STONE OVERHEAD, AIR FOUR BLOCKS AWAY (full56, 2026-09-29).

    full56 fled a creeper into a flooded cave and drowned digging up through one stone block for
    20 s: GetToAirTask always dug when the column was capped, and under water, off the ground, a
    block breaks 25 times slower. Here the tunnel is two high, the ceiling stone, and a shaft up to
    open air four blocks along. Swimming is the answer. Gate: alive, and breathing again.
    """
    id = "drown_tunnel"
    tier = "gate"
    needs_victim = False
    duration = 45
    ends_with_logout = True
    bot_kit = ["item replace entity {name} weapon.mainhand with stone_pickaxe"]

    def build(self, arena, ctx):
        arena.flat_field(half=14, grass=False)
        arena._fill(-4, STAND_Y, -2, 7, STAND_Y + 5, 2, "stone")
        arena._fill(-3, STAND_Y, 0, 6, STAND_Y + 1, 0, "water")
        arena._fill(4, STAND_Y + 2, 0, 4, STAND_Y + 5, 0, "air")
        ctx.geo["water_entry"] = f"0.5 {STAND_Y} 0.5 90 0"
        # Kit/chat/recorder setup must not consume oxygen while the runner is
        # inactive. The retained 2026-10-03 trace starts at Air31 and loses4HP
        # before GetToAir owns a tick. Stage on the existing dry ceiling, then
        # enter the original tunnel immediately before the original command.
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y + 6} 0.5 90 0"
        ctx.geo["fps"] = []

    def drive_start(self, ctx):
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd(f"effect give {ctx.bot.name} minecraft:instant_health 1 10 true")
        ctx.geo["d0"] = ctx.rcon.score(ctx.bot.name, "d")
        ctx.bot.py.try_call("resetRunCounters")
        self.start_in_water(ctx, lambda: ctx.bot.cmd("@get oak_log 3"))

    def drive_stop(self, ctx):
        # The retained19:51:39 drowning occurs after this45s objective passed:
        # USER wander returned underwater, and generic stop left it undefended
        # while the next course was prepared. Freeze outcomes while defence is
        # active, then use the same confirmed logout as native observations.
        try:
            ctx.geo["end_air"] = ctx.rcon.entity_float(ctx.bot.name, "Air")
            ctx.geo["end_deaths"] = ctx.rcon.score(ctx.bot.name, "d")
            ctx.geo["end_health"] = ctx.bot.health()
            if any(ctx.geo[key] is None for key in ("end_air", "end_deaths", "end_health")):
                raise RuntimeError("Missing final DrownTunnel survival readout")
            ctx.art.write_json("survival-end.json", dict(
                air=ctx.geo["end_air"], deaths=ctx.geo["end_deaths"], health=ctx.geo["end_health"],
                epoch_ms=int(time.time() * 1000),
                scope="Sequential final readouts with defence active, before logout/stop; replaces the old post-stop endpoint. Original Air200/no-death/HP12 thresholds retained; final health also included."))
        finally:
            ctx.geo["protective_logout"] = disconnect_and_stop(ctx.bot.container)
            ctx.art.write_json("protective-logout.json", ctx.geo["protective_logout"])
        super().drive_stop(ctx)

    def judge(self, ctx):
        died = ctx.geo["end_deaths"] - (ctx.geo.get("d0") or 0)
        air = ctx.geo["end_air"]
        hps = [s["bot_hp"] for s in ctx.samples if s.get("bot_hp") is not None]
        hps.append(ctx.geo["end_health"])
        yield Criterion("did not drown", died == 0, f"deaths={died} min_hp={min(hps) if hps else None}")
        yield Criterion("breathing again", air is not None and air >= 200, f"air={air}")
        # Digging out survives here too, barely (min_hp 6 and 4 on the build that always dug):
        # the measure is how much water the bot swallowed on the way.
        low = min(hps) if hps else None
        yield Criterion("health never under 12", low is not None and low >= 12, f"min_hp={low}")


class ArrowDodge(Scenario):
    """ARROWS FROM TWELVE BLOCKS, NOTHING TO FIGHT: DOES THE BOT GET OUT OF THE WAY? (issue #34)

    A player reports arrow dodging stopped working. Measured without a skeleton so nothing else
    moves the bot: it runs @idle (a task, so the chains tick), holds no weapon, and ARROWS arrows are
    summoned every INTERVAL_S seconds twelve blocks east, each flying straight at where the bot is.
    The measure is damage taken (the server's damage_taken statistic, tenths of a heart-half).
    arrow_dodge_off runs the same with dodgeProjectiles switched off, for the difference.
    """
    id = "arrow_dodge"
    tier = "gate"
    needs_victim = False
    duration = 55
    ARROWS = 10
    INTERVAL_S = 2.5
    SPEED = 2.0
    DODGE = True
    SETTINGS = "/mc-data/altoclef/altoclef_settings.json"

    def build(self, arena, ctx):
        arena.flat_field(half=16, grass=False)
        ctx.geo["bot_spawn"] = f"0.5 {STAND_Y} 0.5 -90 0"
        ctx.geo["fps"] = []

    def _set_dodge(self, ctx, on):
        subprocess.run(["docker", "exec", ctx.bot.container, "sed", "-i",
                        f's/"dodgeProjectiles" : [a-z]*/"dodgeProjectiles" : {"true" if on else "false"}/',
                        self.SETTINGS], capture_output=True)
        ctx.bot.cmd("@reload_settings")
        time.sleep(1)

    def drive_start(self, ctx):
        b = ctx.bot.name
        # MobDefense deliberately stands down on Peaceful before inspecting arrows.
        # The flat server can inherit that difficulty from another course; summoned
        # arrows still hurt there, so without normalization this tests a disabled chain.
        ctx.rcon.cmd("difficulty normal")
        ctx.rcon.cmd("time set day")
        ctx.rcon.cmd("gamerule spawn_monsters false", allow_reject=True)
        ctx.rcon.cmd("kill @e[type=arrow]")
        ctx.rcon.cmd(f"clear {b}", allow_reject=True)
        ctx.rcon.cmd(f"effect give {b} minecraft:instant_health 1 10 true")
        ctx.rcon.cmd("scoreboard objectives remove ucDmg", allow_reject=True)
        ctx.rcon.cmd("scoreboard objectives add ucDmg minecraft.custom:minecraft.damage_taken", allow_reject=True)
        ctx.rcon.cmd(f"scoreboard players set {b} ucDmg 0", allow_reject=True)
        self._set_dodge(ctx, self.DODGE)
        ctx.bot.py.try_call("resetRunCounters")
        ctx.bot.cmd("@idle")
        time.sleep(2)
        probe = r'''
import json
from py4j.java_gateway import JavaGateway, GatewayParameters
g = JavaGateway(gateway_parameters=GatewayParameters(port=25333))
m = g.jvm.adris.altoclef.AltoClef.getInstance()
w = m.getWorld()
# Resolve the difficulty getter by its enum, independent of remapped method names.
getters = [x for x in w.getClass().getMethods() if x.getParameterCount() == 0
           and x.getReturnType().isEnum()
           and {"PEACEFUL", "NORMAL"}.issubset(
               {str(v) for v in x.getReturnType().getEnumConstants()})]
assert len(getters) == 1, "Cannot identify the client difficulty getter"
print(json.dumps({"difficulty": str(getattr(w, getters[0].getName())()),
                  "mobDefense": m.getModSettings().isMobDefense(),
                  "dodgeProjectiles": m.getModSettings().isDodgeProjectiles(),
                  "runner": g.entry_point.getRunnerStatus()}))
g.close()
'''
        result = subprocess.run(["docker", "exec", ctx.bot.container, "python3", "-c", probe],
                                capture_output=True, text=True, check=True, timeout=30)
        environment = json.loads(result.stdout.strip().splitlines()[-1])
        ctx.art.write_json("dodge-environment.json", environment)
        if (environment["difficulty"] != "NORMAL" or not environment["mobDefense"]
                or environment["dodgeProjectiles"] != self.DODGE
                or not environment["runner"].startswith("active=true")):
            raise RuntimeError("Arrow course preconditions failed: " + json.dumps(environment))
        ctx.geo["fired"] = 0
        ctx.geo["next"] = time.time()

    def drive_tick(self, ctx, elapsed):
        if ctx.geo["fired"] >= self.ARROWS or time.time() < ctx.geo["next"]:
            return
        pos = ctx.rcon.entity_pos(ctx.bot.name)
        if not pos:
            return
        sx, sy, sz = pos[0] + 12, pos[1] + 1.4, pos[2]
        dx, dy, dz = pos[0] - sx, pos[1] + 1.0 - sy, pos[2] - sz
        n = (dx * dx + dy * dy + dz * dz) ** 0.5
        vx, vy, vz = dx / n * self.SPEED, dy / n * self.SPEED + 0.03, dz / n * self.SPEED
        ctx.rcon.cmd(f"summon arrow {sx:.2f} {sy:.2f} {sz:.2f} "
                     f"{{Motion:[{vx:.3f}d,{vy:.3f}d,{vz:.3f}d],pickup:0b,damage:2.0d}}")
        ctx.geo["fired"] += 1
        ctx.geo["next"] = time.time() + self.INTERVAL_S

    def judge(self, ctx):
        dmg = ctx.rcon.score(ctx.bot.name, "ucDmg")
        if not self.DODGE:
            self._set_dodge(ctx, True)
        ok, st = ctx.bot.py.try_call("placeStats")
        dodge = " ".join(t for t in str(st).split() if t.startswith(("dodgeDrive=", "dodgeTask=", "dodgeYield=")))
        yield Criterion(f"{ctx.geo.get('fired')} arrows fired", ctx.geo.get("fired") >= self.ARROWS - 2, "")
        yield Criterion("damage taken (recorded; gate on the dodge arm)", True,
                        f"damage_taken={dmg} (tenths of hp) {dodge}")
        if self.DODGE:
            stats = ctx.bot.py.call("dodgeStats")
            ctx.art.write_json("dodge-stats.json", stats)
            counts = dict(re.findall(r"(\w+)=(\d+)", str(stats)))
            yield Criterion("physics dodge actually searched and drove inputs",
                            int(counts.get("searches", 0)) > 0
                            and int(counts.get("drive", 0)) > 0, str(stats))
            yield Criterion("dodged most arrows: under 3 hits (60 tenths)", dmg < 60, f"damage_taken={dmg}")


class ArrowDodgeOff(ArrowDodge):
    """arrow_dodge with dodgeProjectiles switched off: the baseline the dodge is measured against."""
    id = "arrow_dodge_off"
    tier = "info"
    DODGE = False


class ArrowDodgeLedge(ArrowDodge):
    """ARROWS ALONG A TWO-WIDE LEDGE WITH LAVA ON ONE SIDE AND A SIX-BLOCK DROP ON THE OTHER.

    The arrows fly down the ledge, so the sidestep is across it: one side is the other half of the
    ledge, the next is lava or the drop. A dodge that picks its side from the arrow alone steps off
    about half the time; the physics search (ProjectileDodge.plan, TungstenConfig.dodgeSearch)
    should never. Pin dodgeSearch=false for the blind arm. The measure is lava touched and falls,
    polled every tick of the drive, then damage.
    """
    id = "arrow_dodge_ledge"
    tier = "gate"
    duration = 70                  # the drive polls the body every tick, and fires slower for it
    LEDGE_Y = STAND_Y + 5          # the ledge's own blocks; the bot stands one above

    def build(self, arena, ctx):
        arena.flat_field(half=16, grass=False)
        y = self.LEDGE_Y
        arena._fill(-12, y, -1, 16, y, 0, "stone")             # the ledge, z -1..0
        arena._fill(-12, y - 1, 1, 16, y - 1, 2, "stone")      # shelf under the lava
        arena._fill(-12, y, 2, 16, y + 1, 2, "stone")          # its outer lip
        arena._fill(-13, y, 1, -13, y + 1, 2, "stone")         # its ends
        arena._fill(17, y, 1, 17, y + 1, 2, "stone")
        arena._fill(-12, y, 1, 16, y, 1, "lava")               # lava beside the ledge, z = 1
        ctx.geo["bot_spawn"] = f"0.5 {y + 1} -0.5 -90 0"
        ctx.geo["fps"] = []

    def drive_start(self, ctx):
        ctx.geo["lava"] = 0
        ctx.geo["fell"] = 0
        super().drive_start(ctx)

    def drive_tick(self, ctx, elapsed):
        pos = ctx.rcon.entity_pos(ctx.bot.name)
        if pos:
            if pos[1] < self.LEDGE_Y + 0.5:
                ctx.geo["fell"] += 1
            if pos[2] > 1.0:
                ctx.geo["lava"] += 1
            if pos[1] < self.LEDGE_Y + 0.5 or pos[2] > 1.0:
                # Put it back, so one misstep is one count and not the rest of the course.
                ctx.rcon.cmd(f"tp {ctx.bot.name} 0.5 {self.LEDGE_Y + 1} -0.5")
                ctx.rcon.cmd(f"effect give {ctx.bot.name} minecraft:fire_resistance 2 0 true")
        super().drive_tick(ctx, elapsed)

    def judge(self, ctx):
        ok, st = ctx.bot.py.try_call("dodgeStats")
        yield Criterion("never stepped into the lava", ctx.geo.get("lava") == 0,
                        f"lava polls={ctx.geo.get('lava')} {st}")
        yield Criterion("never stepped off the ledge", ctx.geo.get("fell") == 0,
                        f"fall polls={ctx.geo.get('fell')}")
        yield from super().judge(ctx)


SCENARIOS = [MobMelee, MobMeleeLip, MobMeleeRelease, MobTrioNoDamage, SkeletonDodge, MobWeaponFromPack, MobLastTool, MobWitherInterception, MobWitherContact, MobWitherPost, MobBlazeDuel, MobBlazeSpawner, MobBlazeFence, MobPiglinBystanders, MobCrossfireShelter, MobFortressCrowd, MobRimFight, MobHoglins, MobHoglinsDefence, MobUnarmedCrowd, MobEndermen, MobEndermenHurt,
             MobEndermenShelter, MobEndermenPillar, MobEndermenPacked, MobEndermenNeighbour, MobEndermenCanopy, MobEndermenAwning, MobEndermenPost, MobEndermenPostEdge, MobEndermenLowRoof,
             MobEndermenReturn, MobEndermenAlcove, MobEndermenSideView, MobEndermenSeparateFloor, MobEndermenDistantWall,
             MobEndermenForestShelf,
             MobHungry, NightShelterFlat, MobPigs, NightShelterExit, DrownTunnel, ArrowDodge, ArrowDodgeOff, ArrowDodgeLedge]
