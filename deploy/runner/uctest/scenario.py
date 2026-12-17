"""uctest scenario base — setup -> drive -> sample -> verdict, with the shared
detectors (freeze, stand-still-near-target, self-fall vs knockback-fall) and
the retry-once flake policy (flakiness != regression, CHECKLIST 5.4)."""
import time

from .arena import FLOOR_Y


# Values injected by run_suite --scn-alt, copied into every ctx.geo at construction.
SCENARIO_GEO = {}


class Criterion:
    """One check in a verdict.

    ``load_sensitive`` says whether a LOW FRAME RATE could plausibly cause this check to fail — "did
    the bot manage it in time / react fast enough". The starvation guard may only downgrade a run to
    INVALID when EVERY failed gate says yes, so getting this wrong on one gate makes a whole starved
    run read as a bot failure.

    IT USED TO BE DECIDED BY MATCHING THIS NAME AGAINST KEYWORDS IN run_suite.py, and that failed
    closed: word a gate differently and its load-sensitivity silently became False. The list was
    built for nav, extended for craft, extended again for mob -- three patches in one session -- and
    a sweep found whole classes still outside it, especially timed pvp gates like
    "first landed swing <= 15s" and "kill <= 120s". Declaring it HERE means a new gate answers the
    question where it is written, while the author still knows the answer.

    The keyword list survives as a fallback so no existing verdict moves; new gates should set this
    flag instead of relying on their wording.
    """

    def __init__(self, name, ok, detail="", gate=True, load_sensitive=None):
        self.name, self.ok, self.detail, self.gate = name, bool(ok), detail, gate
        self.load_sensitive = load_sensitive

    def as_dict(self):
        return {"name": self.name, "ok": self.ok, "detail": self.detail,
                "gate": self.gate, "load_sensitive": self.load_sensitive}


class Ctx:
    """Live state of one scenario run: actors, geometry, samples, detectors."""

    def __init__(self, bot, victim, rcon, art, log=print):
        self.bot, self.victim, self.rcon, self.art, self.log = bot, victim, rcon, art, log
        # Seeded from SCENARIO_GEO so an interleaved arm can alternate the SCENARIO's strategy
        # (see run_suite --scn-alt), not just the mod's settings. A driver is a thing under test
        # on the pvp courses, and there was no way to A/B one before this.
        self.geo = dict(SCENARIO_GEO)
        self.samples = []
        self.freeze_windows = 0
        self.standstill_windows = 0
        self.self_falls = 0
        self.knockback_falls = 0
        self.first_contact = None
        self.ranged_hits = 0
        self._last_move_t = time.time()
        self._last_move_pos = None
        self._below = False
        self.t0 = time.time()
        # Kill/death BASELINE. The scoreboard objectives use the `playerKillCount` /
        # `deathCount` CRITERIA, which Minecraft re-syncs from the player's PERSISTENT
        # statistics: `scoreboard players set ... 0` is undone the next time the stat
        # moves, so a fresh run inherits every kill and death the account ever had. That
        # made `early_stop: kills() >= 1` fire on the very first sample of a clean run and
        # report someone else's kill as ours (observed 2026-07-27: a run "won" 1-1 before
        # the bots had even closed). Everything below is reported as a DELTA from the
        # values seen at scenario start, which is correct regardless of server history.
        self._k0 = None
        self._last_bp = None
        self._d0 = None
        self._vd0 = None

    # -- sampling ----------------------------------------------------------
    def sample(self, floor_y=FLOOR_Y, contact_dist=2.5, track_bridge=False):
        now = time.time() - self.t0
        bp = self.bot.pos()
        vp = self.victim.pos() if self.victim else None
        # SWINGS THAT OUR BOT ACTUALLY LANDED, straight from the mod. HP deltas cannot tell
        # who did the damage: this arena is a platform over void, so a fall reads as "damage
        # dealt", and regeneration interleaves with the drops being summed. The counter
        # increments immediately before the attack call and is never reset, so it attributes.
        ok, hits = self.bot.py.try_call("totalHits")
        ok2, crits = self.bot.py.try_call("critHits")
        rec = {
            "t": round(now, 1),
            "bot_hits": hits if ok else None,
            "bot_crits": crits if ok2 else None,
            "bot": bp, "bot_hp": self.bot.health(),
            "bot_hurt": self.rcon.hurt_time(self.bot.name),
            # Blows TAKEN, monotonic. hurt_time is a 10-tick flag read by a 20-tick sampler, so
            # it misses about half the hits; this counter cannot be missed, only read late.
            "bot_hits_taken": (lambda r: r[1] if r[0] else None)(
                self.bot.py.try_call("hitsTaken")),
            "victim": vp,
            "victim_hp": self.victim.health() if self.victim else None,
            "victim_hurt": self.rcon.hurt_time(self.victim.name) if self.victim else None,
            "k": self.rcon.score(self.bot.name, "k"),
            "d": self.rcon.score(self.bot.name, "d"),
            "victim_d": (self.rcon.score(self.victim.name, "d")
                         if self.victim else 0),
        }
        # latch the baseline on the first sample, then report deltas
        if self._k0 is None:
            self._k0, self._d0, self._vd0 = rec["k"], rec["d"], rec["victim_d"]
        rec["k_raw"], rec["d_raw"], rec["victim_d_raw"] = rec["k"], rec["d"], rec["victim_d"]
        rec["k"] = max(0, rec["k"] - self._k0)
        rec["d"] = max(0, rec["d"] - self._d0)
        rec["victim_d"] = max(0, rec["victim_d"] - self._vd0)
        if bp and vp:
            rec["dist"] = round(sum((a - b) ** 2 for a, b in zip(bp, vp)) ** 0.5, 2)
            if rec["dist"] < contact_dist and self.first_contact is None:
                self.first_contact = now
                self.log(f"  first contact at {now:.1f}s")
        if track_bridge:
            ok, placed = self.bot.py.try_call("bridgePlaced")
            rec["bridge_placed"] = placed if ok else None
        # WHEN THE BODY STOPS, RECORD WHAT IS HOLDING THE TICK.
        # The timeline has always said WHERE the bot was and never WHAT was running, so a freeze
        # read as "76 polls, three distinct positions" and nothing else. Three passes on the
        # mine_diamond freeze were then spent inferring the task from totals -- and two of those
        # inferences were wrong, one refuted by a log grep and one by its own counter.
        # Sampled ONLY while the body is stationary: on a healthy run this never fires, so it adds
        # no py4j traffic to the runs whose timing we care about.
        prev, self._last_bp = self._last_bp, bp
        if bp and prev and sum((a - b) ** 2 for a, b in zip(bp, prev)) < 0.01:
            ok, chain = self.bot.py.try_call("getTaskChainString")
            if ok and chain:
                # KEEP BOTH ENDS. The HEAD names the main task -- which is the question when a
                # bot is off doing something unrelated -- and the tail names the active leaf. The
                # first capture kept only the tail, so a run that had gone hunting wood instead of
                # the diamond it was sent for showed its leaf and hid its reason.
                _c = " | ".join(str(chain).splitlines())
                rec["task"] = _c if len(_c) <= 700 else (_c[:350] + " ... " + _c[-350:])
            ok, runner = self.bot.py.try_call("getRunnerStatus")
            if ok and runner:
                rec["runner"] = str(runner)[:200]
        self._detect(rec, floor_y)
        self.samples.append(rec)
        self.art.sample(rec)
        return rec

    def _detect(self, rec, floor_y):
        bp = rec.get("bot")
        if not bp:
            return
        now = time.time()
        # freeze: no displacement > 0.05 for 6s. Target-aware: a stall only
        # matters when the bot is AWAY from its objective (stuck) — holding still
        # on a caught/paused target (chase) is correct, not a freeze. The RW-1
        # "stands still NEAR the target" case is caught by standstill_windows.
        caught = rec.get("dist") is not None and rec["dist"] < 3
        # STANDING STILL ON A GOAL YOU HAVE REACHED IS CORRECT, NOT A FREEZE.
        # `caught` only ever fires on courses that have a VICTIM — `dist` is populated
        # from the victim position, so on navigation courses it is always None and the
        # exemption could never apply. With --no-early-stop a nav course then runs to its
        # full timeout after arriving, and the bot waiting at the goal was booked as one
        # freeze window every 6 s. Measured: nav_flat arrived at x=29.3 after 3.4 s and
        # stood there for the remaining 55 s -> "freezes=7" on a course that had just
        # passed clean. That is how a whole suite reported regressions that never existed.
        arrived = self.geo.get("reached_at") is not None
        if self._last_move_pos is None or \
                sum(abs(a - b) for a, b in zip(bp, self._last_move_pos)) > 0.05:
            self._last_move_pos = bp
            self._last_move_t = now
        elif now - self._last_move_t > 6 and not caught and not arrived:
            # DIGGING IS NOT FREEZING. A stone broken by hand takes 7.5 s standing still, and the
            # planner chooses that on purpose (weighted A*, baritone's costHeuristic): nav_cliff
            # booked every such dig as a freeze and failed runs that reached the goal clean. The
            # clock is therefore "last movement OR last break progress": six seconds with neither
            # is a freeze. An endless dig still fails the course, on "reached goal".
            okg, gs = self.bot.py.try_call("getGameState")
            me = (gs.get("self") or {}) if okg and isinstance(gs, dict) else {}
            ms = me.get("msSinceBreakProgress")
            last_dig = now - float(ms) / 1000.0 if ms is not None else None
            if last_dig is not None and now - last_dig <= 6:
                self._last_move_t = max(self._last_move_t, last_dig)
                self.dig_windows = getattr(self, "dig_windows", 0) + 1
                self.log(f"  dig at {bp} (break progress {int(float(ms))} ms ago)")
            else:
                self._last_move_t = now
                self.freeze_windows += 1
                # WHAT WAS THE BOT DOING WHILE IT STOOD THERE? A position alone cannot tell a
                # "the search found nothing" stall from a "the executor is mid-manoeuvre" one, and
                # those need opposite fixes. execState reports the engines in one string.
                ok, st = self.bot.py.try_call("execState")
                self.log(f"  WARNING freeze window #{self.freeze_windows} at {bp}"
                         + (f" | {st}" if ok else ""))
        # stand-still near target (RW-1): ~no displacement for 4 consecutive
        # samples while the target is within 4 blocks -> one window (then the
        # counter re-arms, so windows are non-overlapping)
        prev = self.samples[-1] if self.samples else None
        step = sum(abs(a - b) for a, b in zip(prev["bot"], bp)) \
            if prev and prev.get("bot") else 1.0
        if rec.get("dist") is not None and rec["dist"] < 4 and step < 0.075:
            self._still_count = getattr(self, "_still_count", 0) + 1
            if self._still_count >= 4:
                self.standstill_windows += 1
                self._still_count = 0
        else:
            self._still_count = 0
        # fall attribution: dropped below floor - 2
        below = bp[1] < floor_y - 2
        if below and not self._below:
            # A fall is "knockback" if a blow landed in the window before it. Prefer the
            # monotonic count -- an increase over the last samples proves a hit regardless of
            # WHEN in the second it happened -- and keep the old hurt flag as a fallback for
            # runs where the mod is too old to answer.
            # ONE sample, not two. A wide window makes "knockback" the default answer in a duel,
            # where blows land most seconds -- which would make this criterion unfalsifiable, the
            # same defect as the missed-hurt-flag it replaces, only inverted. The hit must be
            # adjacent to the fall, not merely somewhere in the last two seconds.
            # WINDOW WIDTH DEPENDS ON WHICH EVIDENCE WE HAVE, and that is not a nicety.
            # The monotonic count is only incremented where VoidGuard runs; on courses where it
            # does not (narrow_bridge reads rimBack=0 and hitsTaken never moves), the only
            # evidence left is the 10-tick hurt flag -- and narrowing the window to a single
            # 1 Hz sample then misses MORE hits than the two-sample version it replaced.
            # Measured: narrow_bridge went from self=0 knockback=2 to self=2 knockback=0 on an
            # unchanged bot, purely from this narrowing. So: narrow only when the counter is
            # actually supplying the answer, and keep the wider flag window when it is not.
            counter_live = self.bot_hits_taken_now() not in (None, 0)
            recent = self.samples[-1:] if counter_live else self.samples[-2:]
            taken = [s.get("bot_hits_taken") for s in recent]
            taken = [v for v in taken if v is not None]
            now_taken = self.bot_hits_taken_now()
            hurt_recent = any((s.get("bot_hurt") or 0) > 0 for s in recent)
            if taken and now_taken is not None and now_taken > min(taken):
                hurt_recent = True
            if hurt_recent:
                self.knockback_falls += 1
                self.log("  fall: knockback")
            else:
                self.self_falls += 1
                self.log("  fall: SELF (walked off)")
        self._below = below

    def engagement_happened(self):
        """Did this run actually put the two fighters in the same fight?

        A COURSE THAT CAN PASS BY NOT RUNNING IS A COURSE WHOSE GREEN MEANS NOTHING. Found in
        the artifacts: a bow_flee run recorded zero deaths and zero path aborts with EVERY
        distance sample at 0.00 and the bot's HP never leaving 20.0. Nothing happened, and it
        scored a pass -- then sat in a 49-run correlation as if it were data.

        Returns False when no sample ever saw a real separation, which is what an unspawned or
        unlatched victim looks like from here.
        """
        ds = [s["dist"] for s in self.samples if s.get("dist") is not None]
        return bool(ds) and max(ds) > 0.0

    def bot_hits_taken_now(self):
        """Current blows-taken count, or None when the mod does not expose it."""
        ok, v = self.bot.py.try_call("hitsTaken")
        return v if ok else None

    # -- aggregates for judging -------------------------------------------
    def dists(self, since=0.0):
        return [s["dist"] for s in self.samples
                if s.get("dist") is not None and s["t"] >= since]

    def avg_dist(self, since=0.0):
        d = self.dists(since)
        return sum(d) / len(d) if d else None

    def duration(self):
        return self.samples[-1]["t"] if self.samples else 0.0

    def kills(self):
        return max((s["k"] for s in self.samples), default=0)

    def deaths(self):
        return max((s["d"] for s in self.samples), default=0)

    def survival_criterion(self, limit=0):
        """'Our bot must not die' gate — for scenarios where the opponent is NOT
        a symmetric threat (a fleeing runner, a slowed chaser we kite). A run
        that scores one kill while dying four times is a LOSS, and without this
        the suite called it a PASS (user 2026-07-24 — allround: 1 kill, 4
        deaths, reported as PASS)."""
        d = self.deaths()
        return Criterion(f"bot deaths <= {limit}", d <= limit, f"deaths={d}")

    def exchange_criterion(self):
        """For MUTUAL duels (both bots run the same engine): the bar is winning
        the exchange, kills >= deaths. Demanding 0 deaths against an identical
        opponent would measure luck; losing the exchange is a real failure.

        LOAD-SENSITIVE, AND THAT WAS MEASURED RATHER THAN ARGUED. I first reasoned the opposite:
        a self-duel is symmetric, both sides are equally starved, so no frame rate excuses losing
        to yourself. The symmetry argument is about whether the fight is FAIR. It says nothing
        about whether the result is INFORMATIVE, and the run below settles that.

        Two full pvp suites, hours apart, against a BIT-IDENTICAL jar (0.73.0, built before both,
        mtime checked). Three of twelve courses returned a different verdict, and the flips are
        not spread at random:

            melee_basic         PASS -> FAIL     7.2 fps    this gate
            narrow_bridge_duel  PASS -> FAIL     8.9 fps    this gate
            chase_flat          PASS -> INVALID  9.0 fps    freezes (already flagged)
            slab_hole, bridge_assault, ranged_moving, chase_terrain, allround, edge_duel ... held

        Every mutual duel judged by THIS criterion flipped. Every objective course -- reach the
        far side, cross the bridge, route around the wall -- held. That is exactly the shape you
        get when a starved client turns a fight into a coin toss while leaving navigation
        deterministic, and a coin toss recorded as a bot failure is the precise error the
        starvation guard exists to prevent.

        Deliberately NOT flagged with it: `self-falls == 0` and `bot deaths <= 0`. They failed in
        BOTH runs rather than flipping, so there is no evidence they are noise, and flagging a
        gate on suspicion is how the keyword whitelist grew wrong in the first place.
        """
        k, d = self.kills(), self.deaths()
        return Criterion("won the exchange (kills >= deaths)", k >= d,
                         f"kills={k} deaths={d}", load_sensitive=True)

    def landed_swings(self):
        """Swings our bot landed during the run, from the mod's own counter.

        READ LIVE AT JUDGE TIME, not off the last sample. Sampling costs ~7.5 s a round here, and
        a course with early_stop ends on the first kill — so the delta between the first and LAST
        SAMPLE misses everything after that sample, which on a short fight is most of it.

        That undercount hid a real result: a chase fix moved the mod's own gate counter from a mean
        of 4.7 swings to 7.3 (+55%), while this method read 4-6 on both sides and looked flat. A
        metric that cannot see a 55% change is not measuring the thing its name claims.

        The baseline still comes from the first sample, because the counter is cumulative across
        the client's life; only the endpoint moves to a fresh read.
        """
        vals = [s.get("bot_hits") for s in self.samples if s.get("bot_hits") is not None]
        if not vals:
            return 0
        ok, now = self.bot.py.try_call("totalHits")
        if ok and isinstance(now, int):
            return max(0, now - vals[0])
        return 0 if len(vals) < 2 else max(0, vals[-1] - vals[0])

    def first_swing_time(self):
        """When the bot first landed a swing, or None. Attributable, unlike an HP dip."""
        base = None
        for s in self.samples:
            h = s.get("bot_hits")
            if h is None:
                continue
            if base is None:
                base = h
            elif h > base:
                return s["t"]
        return None

    def crit_swings(self):
        """Crit swings landed, from the mod's own counter. Same undercount as
        landed_swings() otherwise: read live at judge time, not off the last
        sample, since early_stop ends the run before the last few crits land."""
        vals = [s.get("bot_crits") for s in self.samples if s.get("bot_crits") is not None]
        if not vals:
            return 0
        ok, now = self.bot.py.try_call("critHits")
        if ok and isinstance(now, int):
            return max(0, now - vals[0])
        return 0 if len(vals) < 2 else max(0, vals[-1] - vals[0])

    def victim_damage(self):
        """Damage dealt to the victim, summed across respawns."""
        return sum(a for _, a, _ in self.hp_drop_events())

    def hp_drop_events(self, who="victim", min_dist=None):
        """[(t, amount, dist)] hp-drop events; min_dist filters for ranged
        attribution (a drop while the fighters were far apart = arrow)."""
        # ATTRIBUTE OVER THE INTERVAL, NOT THE INSTANT. One sample iteration costs about 7.5 s
        # here (nine blocking rcon round trips), so the distance recorded WITH a drop is up to
        # 7.5 s stale. Measured in allround: t=1.0 dist=25.6 hp=20.0, then t=8.4 dist=2.2 hp=10.0
        # on a flat field with zero landed swings — that 10 HP can only have been the arrow, and
        # testing the drop against dist=2.2 threw the hit away and reported ranged_hits=0. The
        # fighters were far apart for part of that interval, so the far test uses the WIDEST
        # separation the interval saw.
        key = f"{who}_hp"
        events, prev, prev_d = [], None, None
        for s in self.samples:
            hp = s.get(key)
            if hp is None:
                continue
            d = s.get("dist")
            if prev is not None and hp < prev:
                span = [x for x in (d, prev_d) if x is not None]
                widest = max(span) if span else None
                if min_dist is None or (widest is not None and widest > min_dist):
                    events.append((s["t"], prev - hp, widest if widest is not None else d))
            prev = hp
            prev_d = d
        return events

    def first_hit(self):
        ev = self.hp_drop_events()
        return ev[0][0] if ev else None

    def arrow_hits(self, min_dist=8):
        """Damage that can only be an arrow: the victim took a hit while far
        away AND stayed inside the arena. Plain hp-drop counting scored a
        victim's fall damage as 12 'arrow hits' out of 6 shots."""
        out = []
        for t, amount, dist in self.hp_drop_events(who="victim",
                                                   min_dist=min_dist):
            sample = min(self.samples, key=lambda s: abs(s["t"] - t))
            vp = sample.get("victim")
            if vp and vp[1] >= FLOOR_Y - 1 and amount <= 12:
                out.append((t, amount, dist))
        return out

    def deaths_of(self, who="victim"):
        """Death count of either actor, read from the scoreboard samples."""
        if who == "bot":
            return self.deaths()
        return max((s.get("victim_d", 0) or 0 for s in self.samples), default=0)

    def victim_left_arena(self, floor_y=FLOOR_Y):
        """Did the victim drop out of the arena? Position-based on purpose: the
        victim dying to our ARROWS is the scenario succeeding, so a death count
        cannot be the signal here."""
        return any(s["victim"][1] < floor_y - 3
                   for s in self.samples if s.get("victim"))

    def max_place_rate(self, window=2):
        """Max bridge blocks placed per second over any `window` samples."""
        vals = [(s["t"], s["bridge_placed"]) for s in self.samples
                if s.get("bridge_placed") is not None]
        best = 0.0
        for i in range(len(vals) - window):
            t0, p0 = vals[i]
            t1, p1 = vals[i + window]
            if t1 > t0:
                best = max(best, (p1 - p0) / (t1 - t0))
        return best

    # WHAT THE TWO COMMAND SYSTEMS ACTUALLY PRINT. The old list ("unknown command",
    # "command not found", "no such command") matched NOTHING either of them says: altoclef
    # and tungsten both print `Command X does not exist.` / `Invalid command:X`
    # (CommandExecutor.java), brigadier says `Unknown command at position N`, and
    # Debug.logError tags `[ERROR]`. Combined with the chat ring never holding the mod's own
    # lines at all, the criterion below could not fail, and it is on EVERY scenario.
    BAD_CHAT = ("unknown command", "command not found", "no such command",
                "does not exist.", "invalid command", "[error]",
                "unknown or incomplete command", "incorrect argument",
                "expected coordinates and/or dimension", "no catalogued item named")

    def chat_lines(self):
        """This scenario's chat. The ring is cleared at scenario start, so read the WHOLE
        thing — pulling the last 30 lines of a verbose 90 s run saw only its final second."""
        return self.bot.recent_chat(2000)

    def chat_errors(self):
        """Verify-with-logs: command errors in this scenario's chat."""
        return [l for l in self.chat_lines()
                if any(b in l.lower() for b in self.BAD_CHAT)]


class Scenario:
    id = "base"
    tier = "gate"              # gate = red blocks the suite; info = recorded only
    duration = 60
    needs_victim = True
    settings = {}              # ;settings pins for the bot
    # PINS FOR THE OPPONENT — the only way a MUTUAL duel can measure anything.
    # melee_basic, narrow_bridge_duel and allround all put this jar against ITSELF with the
    # same kit, so every criterion is symmetric and cancels: over 66 recorded melee_basic runs
    # the mean margin is +0.03 kills, i.e. a dead heat by construction, and the course's green
    # comes from draws counting as wins. No improvement to the bot can fix that, because the
    # improvement lands on the opponent too. Pinning the opponent to the BASELINE engine makes
    # the duel "current versus baseline", which is what a regression suite should be asking.
    victim_settings = {}
    bot_kit = []
    victim_kit = []
    arena_half = 40
    regen = False
    # Which stand server this scenario runs on: the flat determinism world by
    # default, "gamer" = the REAL world-generator server (uctest-gamer-server,
    # normal terrain, seed 12345) for benches that must not happen on a
    # hand-built strip.
    world = "flat"
    builds_arena = True        # False = play the world as generated (real terrain)
    ends_with_logout = False   # Explicit survival fixtures confirm exit before stopping defence.

    # ⛔ SOME COURSES SCORE FALLS THEMSELVES, AND THE GENERIC ARENA GUARD MUST NOT OVERRIDE THEM.
    # run_suite's guard (checklist 4k) marks a run INVALID when the bot ends up far below the
    # floor. That is exactly right where a fall means a BUG — it was written after a key leak
    # walked the bot off the mob island and the numbers kept reporting on a corpse.
    #
    # On a duel at a rim, being knocked into the void is a NORMAL outcome of the course, and
    # those scenarios already separate the two cases: `self-falls == 0` gates the bot walking
    # off under its own power, while `knockback` falls are counted and tolerated. Measured on
    # the 0.84.0 pvp line, every one of the four flagged runs read `self=0 knockback=1`: the bot
    # never left on its own, it was hit off — and the guard voided the runs anyway, costing three
    # INVALIDs and about twenty minutes of re-runs.
    #
    # So a course that does its own fall accounting sets this and keeps its verdict.
    scores_own_falls = False

    def build(self, arena, ctx):
        raise NotImplementedError

    def drive_start(self, ctx):
        raise NotImplementedError

    def start_in_water(self, ctx, activate):
        """Finish dry setup, enter the fixture, then immediately queue its original task.

        Only explicit callers use this boundary. Kit/recorder/chat preparation
        must not spend an inactive specimen's oxygen: the 2026-10-03 roof
        witness had Air48 and active=false before its original command.
        Starting navigation on the ceiling can move the player off it before
        the teleport. Only the activation call and confirmation follow entry;
        kit, recorder and other setup are already finished. No health or
        oxygen is injected after entering the hazard.
        """
        dry_air = ctx.rcon.entity_float(ctx.bot.name, "Air")
        dry_hp = ctx.bot.health()
        if dry_air != 300 or dry_hp != 20:
            raise RuntimeError(f"{self.id} inadequate dry staging: Air={dry_air} HP={dry_hp}")
        # A failure after entry still needs logout before generic actor cleanup.
        ctx.geo["entered_water_fixture"] = True
        ctx.rcon.cmd(f"tp {ctx.bot.name} {ctx.geo['water_entry']}")
        activate()
        deadline = time.monotonic() + 20
        while not str(ctx.bot.py.call("getRunnerStatus")).startswith("active=true"):
            if time.monotonic() >= deadline:
                raise RuntimeError(f"{self.id} task did not activate on dry staging")
            time.sleep(0.1)
        ctx.art.write_json("hazard-entry.json", dict(
            dry_air=dry_air, dry_hp=dry_hp, water_entry=ctx.geo["water_entry"],
            runner=str(ctx.bot.py.call("getRunnerStatus")),
            entry_air=ctx.rcon.entity_float(ctx.bot.name, "Air"),
            scope="Dry setup and respawn on the existing ceiling; enter original water coordinates immediately before queuing the original command. Only activation/confirmation spends pre-loop air; no post-entry health or oxygen injection. Geometry, kit, duration and objective thresholds unchanged."))

    def drive_tick(self, ctx, t):
        pass

    def drive_stop(self, ctx):
        ctx.bot.stop_all()
        if ctx.victim:
            ctx.victim.stop_all()

    def cleanup(self, ctx):
        """Release scenario observations even when setup/run fails.

        run_suite calls this after any required protective logout, before
        generic actor cleanup. Ordinary scenarios own no extra observation.
        """
        pass

    # Recording/diagnostic runs need the FULL duration: an objective reached in the
    # first seconds produces a 4-second clip and a sample set too small to judge
    # movement quality from. Set by run_suite's --no-early-stop.
    no_early_stop = False

    def early_stop(self, ctx):
        return False

    def arrived(self, ctx):
        """Has this scenario's OBJECTIVE been reached? Latched by run() into
        ctx.geo['reached_at'], which is what tells the freeze detector "standing on a goal it
        already reached" apart from "stuck". Only NavCourse ever set that key, so a
        goal-navigation scenario living in the pvp suite (slab_hole) booked false freezes.
        Defaults to False, so nothing that does not opt in changes behaviour."""
        return False

    def sample_kwargs(self):
        return {}

    def judge(self, ctx):
        raise NotImplementedError

    # -- frame rate, sampled for EVERY suite by the loop below ---------------
    # This lived as four identical copies -- nav, craft, mob, end -- each one added on the day
    # that suite's starved runs were finally read as bot failures rather than as an unmeasurable
    # host. pvp is the fifth suite and never got a copy, so every pvp verdict carried
    # avg_fps=None, and the starvation guard, whose first condition is `avg_fps is not None`,
    # could not engage on that suite at all: its seven load_sensitive flags sat inert.
    # A hole that has to be patched per-file gets forgotten per-file. The loop that ticks every
    # scenario is the one place it cannot be.
    def _sample_fps(self, ctx):
        ok, st = ctx.bot.py.try_call("getPerfStats")
        if ok and isinstance(st, dict) and st.get("fps") is not None:
            try:
                ctx.geo.setdefault("fps", []).append(float(st["fps"]))
            except (TypeError, ValueError):
                pass

    def _publish_fps(self, ctx):
        """Hand the average to run_suite, which is where the starvation guard reads it."""
        fps = ctx.geo.get("fps") or []
        ctx.geo["avg_fps"] = (sum(fps) / len(fps)) if fps else None
        return ctx.geo["avg_fps"], len(fps)

    # -- shared run loop ---------------------------------------------------
    def run(self, ctx):
        self.drive_start(ctx)
        ctx.t0 = time.time()
        shot_taken = False
        while time.time() - ctx.t0 < self.duration:
            time.sleep(1)
            ctx.sample(**self.sample_kwargs())
            self._sample_fps(ctx)
            self.drive_tick(ctx, time.time() - ctx.t0)
            if ctx.geo.get("reached_at") is None and self.arrived(ctx):
                ctx.geo["reached_at"] = round(time.time() - ctx.t0, 1)
                ctx.log(f"  objective reached at {ctx.geo['reached_at']}s")
            if not shot_taken and time.time() - ctx.t0 > self.duration / 2:
                ctx.bot.py.screenshot(ctx.art.path("mid_run.png"))
                shot_taken = True
            if not Scenario.no_early_stop and self.early_stop(ctx):
                ctx.log("  early stop (objective reached)")
                break
        self.drive_stop(ctx)
        avg_fps, n_fps = self._publish_fps(ctx)
        crits = list(self.judge(ctx))
        # Reported for every course, never a gate. FPS on a software-GL container is not a
        # pass/fail number, it is the line that tells a starved run from a broken one -- and it
        # belongs in the OUTPUT, not only in verdict.json, or the reader has to already suspect
        # starvation to go looking for it. nav and end printed it, craft and mob published it
        # without printing, and pvp had neither.
        crits.append(Criterion("fps recorded", True,
                               f"avg_fps={None if avg_fps is None else round(avg_fps, 1)} "
                               f"samples={n_fps}", gate=False))
        # WHO DROVE THE BODY — the "can baritone be deleted" number, on every course.
        #
        # CustomBaritoneGoalTask:261 is labelled "THE LAST PLACE THE LEGACY ENGINE STILL MOVES THE
        # BOT" and counts itself as pdLegacy, with a comment saying the deletion question is
        # exactly whether that number is zero on a real run. It is reset per course, so reading it
        # by hand after a suite samples only the LAST course -- which is how a 0 could be believed
        # on the strength of one course out of twelve.
        #
        # Reported here so every course in every suite contributes a sample, the same reasoning
        # that moved fps sampling into this loop. pdEnter is printed beside it because pdLegacy=0
        # means nothing if the drive never ran at all: 0/0 is an idle course, 0/29 is evidence.
        ok, stats = ctx.bot.py.try_call("placeStats")
        drive = {}
        if ok and stats:
            for tok in str(stats).split():
                if "=" in tok:
                    k, _, v = tok.partition("=")
                    drive[k] = v
        # WHICH EXIT LET THE FALLBACK THROUGH. pdLegacy alone says the legacy engine drove;
        # it cannot say WHY tungsten declined that tick. driveTungstenPrimary counts every one of
        # its early returns, so print the ones that fired -- mine_stone reads pdLegacy=2 of 246 and
        # the next question is which of these two ticks took.
        exits = " ".join(f"{k}={drive[k]}" for k in
                         ("pdNotPrim", "pdNoGoal", "pdFinished", "pdNoVec", "pdWalking",
                          "pdNear", "pdStuck", "pdPillar", "pdBridge")
                         if drive.get(k) not in (None, "0"))
        crits.append(Criterion("who drove (recorded, not gated)", True,
                               f"pdLegacy={drive.get('pdLegacy')} pdEnter={drive.get('pdEnter')}"
                               + (f" | declined: {exits}" if exits else ""), gate=False))
        errs = ctx.chat_errors()
        crits.append(Criterion("no command errors in chat", not errs,
                               "; ".join(errs[:3])))
        return crits


def is_flake(exc_or_crits):
    """Retry-once policy: transport/warm-up failures only, never a clean red."""
    if isinstance(exc_or_crits, Exception):
        text = str(exc_or_crits).lower()
        return any(k in text for k in ("py4j", "timed out", "in game"))
    return False
