import io
#!/usr/bin/env python3
"""@gamer smoke test on a real survival world, routed through tungsten.

Boots the survival gamer-server, connects the bot, enables tungsten-primary
(setTungstenPathing), starts @gamer, and watches for a few minutes: does the bot
make PROGRESS (gather items) without crashing or freezing? A bounded baptism —
the full playthrough is nightly-scale. Bring up the server first:
  docker compose -f deploy/compose.test.yml --profile gamer up -d
Exit 0 = the bot started @gamer and climbed a new ladder rung, stayed
responsive and survived the observation window.
"""
import atexit, functools, json, os, pathlib, re, sys, time
from datetime import datetime, timezone
from uctest import process as subprocess
from uctest.recording import finish_recording
from uctest import bench_lock
from uctest.survival import (GATEWAY_SOURCE, INVENTORY_SOURCE, NetherEntry, DeathCounters,
                             watchdog_crashed, save_nether_entry, rejoined_during_run, objective_delta,
                             ObjectiveSnapshots, PositionSamples, save_in_series,
                             ladder_advances, ladder_credit)
import checkpoint as _cp
import loadgate
from uctest.saved_progress import saved_change, saved_progress
print = functools.partial(print, flush=True)
SPAWN_FILE=pathlib.Path(__file__).with_name("gamer_spawn.txt")
RUN_INDEX_FILE=pathlib.Path(__file__).with_name("gamer_run_index.txt")
ARM_INDEX_FILE=pathlib.Path(__file__).with_name("gamer_arm_index.txt")
RUN_SEQ=[0]   # which run of this sweep we are in, so a freeze dump names its own file
ARM_BASE=[0]  # persisted run-parity base -- see init_arm_base(), set once at process start
# WRITE THE DUMPS WHERE BOTH SHELLS AGREE. Python on Windows reads a leading /tmp as the tmp
# directory of the current DRIVE, while the bash side looks in its own; the first two captures
# were written and then reported missing. An explicit directory next to the runner ends that.
FREEZE_DIR=str(pathlib.Path(__file__).with_name("freezes"))
os.makedirs(FREEZE_DIR, exist_ok=True)
CLIENT=os.environ.get("UC_GAMER_CLIENT", "uctest-mc-tester1"); GSERVER=os.environ.get("UC_GAMER_SERVER", "uctest-gamer-server"); BOT="tester1"; PORT=25333
# A second lane: its own client, server, recording and save names (docs/CHECKLIST.md, section 0a).
GHOST=os.environ.get("UC_GAMER_HOST", "gamer-server"); LANE=os.environ.get("UC_LANE", "")
MINUTES=float(sys.argv[1]) if len(sys.argv)>1 and not sys.argv[1].startswith("--") else 5.0
# CHECKPOINTS (operator, 2026-09-16: "fix a checkpoint where the trouble starts"). --from NAME
# swaps the restored world in right before @gamer, so a run can begin at minute thirty of an
# earlier one instead of at an empty inventory; --checkpoint-every MIN freezes the world every
# MIN minutes of the watch (cpMMDD-HHMM-tSECONDS); the end of every run is frozen as `last`
# unless --no-save-end, or under --save-end NAME. See checkpoint.py.
FROM_CP = sys.argv[sys.argv.index("--from") + 1] if "--from" in sys.argv else None
# ⛔⛔ DENSE BY DEFAULT (operator, 2026-09-24: "why aren't you using checkpoints ... there must be a very
# dense checkpoint pipeline"). This used to default to 0 -- no periodic checkpoints unless asked --
# and the session that owned the rule ran two playthroughs from zero in a row, the second dying of
# cold at minute two with nothing frozen to test the fix from. Now every run freezes the world every
# 5 minutes (the last CP_KEEP of them kept per run, older ones deleted: a world is ~2 GB) AND at every
# new ladder rung as `rung-<rung>` (overwritten by the newest run, so `--from rung-bucket` is always
# the freshest "has a bucket" state; never after the run has died, when a rung is a bare respawn). `--checkpoint-every 0` turns the periodic series off.
CP_EVERY = float(sys.argv[sys.argv.index("--checkpoint-every") + 1]) if "--checkpoint-every" in sys.argv else 5.0
CP_KEEP = 4
# Optional for long survival campaigns. Leave off during paired timing trials
# where the extra save-all flush could change one arm's observation length.
CP_OBJECTIVES = "--checkpoint-objectives" in sys.argv and CP_EVERY > 0
# A recovery study should keep the respawn. For a late-game checkpoint
# a confirmed death ends that attempt and preserves the pre-death saves.
STOP_ON_DEATH = "--stop-on-death" in sys.argv
SAVE_END = (sys.argv[sys.argv.index("--save-end") + 1] if "--save-end" in sys.argv
            else ("" if "--no-save-end" in sys.argv else "last"))
# --daylock: freeze the RESTORED world at day (no cycle, no weather) and clear standing
# hostiles, right before @gamer. The night track (mob preemption, night deaths) is deferred
# by the operator; this isolates the IN-SCOPE post-iron behaviour (progression, food, terrain)
# from it so a run measures the daytime ceiling instead of a night death. The reset path already
# forces day for a fresh run; this carries the same to a --from resume, whose checkpoint may be
# night. It does NOT touch difficulty -- mobs can still exist, day just stops surface spawns.
DAYLOCK = "--daylock" in sys.argv
RAW_RESUME = "--raw-resume" in sys.argv
# --tset KEY=VALUE (repeatable): pin a tungsten setting for this run, after the reset to shipped
# defaults, so an A/B arm needs no rebuild; the finally resets the config again so the pin does not
# outlive the run (checklist 4x). --weather KIND[:TICKS] forces the restored world's weather, e.g.
# thunder:6000, so both arms of a weather-dependent A/B meet the same sky.
TSET = [sys.argv[i + 1] for i, a in enumerate(sys.argv) if a == "--tset"]
assert all("=" in kv for kv in TSET), TSET
WEATHER = sys.argv[sys.argv.index("--weather") + 1] if "--weather" in sys.argv else None
# --grcon "COMMAND" (repeatable): an rcon command on the playthrough server right after the restore,
# e.g. "item replace entity {bot} armor.head with golden_helmet" for a gear A/B ({bot} = bot name).
GRCON = [sys.argv[i + 1] for i, a in enumerate(sys.argv) if a == "--grcon"]
if FROM_CP:
    # the reset and the fresh-start spiral below still run (their world is discarded with the
    # swap); pin the spawn so the spiral's forest search does not spend minutes on ground the
    # resumed run will never see
    os.environ.setdefault("GAMER_SPAWN", "0 150 0")
SNIP=GATEWAY_SOURCE+"\n"+INVENTORY_SOURCE+r"""
import json,sys
from py4j.java_gateway import JavaGateway,GatewayParameters
req=json.loads(sys.argv[1])
gw=JavaGateway(gateway_parameters=GatewayParameters(address="127.0.0.1",port=req.get("port",25333),auto_convert=True))
mc=gw.entry_point; op=req["op"]; out={}
def client_memory():
    # Keep portals usable with older clients that have no search API.
    # Capture both before the tracker reset on logout.
    try: portals=dict(mc.getLastNetherPortals())
    except Exception: portals={}
    try: exploration=json.loads(mc.getExplorationHistory())
    except Exception: exploration=None
    try: fortress=str(mc.getFortress() or "")
    except Exception: fortress=""
    return dict(portals=portals,exploration=exploration,fortress=fortress)
def inventory_summary():
    f=mc.getInventoryFull(); n=0; items=0; ids=[]; food={}; slots=[]; objectives=None
    try:
        for s in f.get("slots") or []:
            sd=dict(s)
            slots.append(sd)
            if not sd.get("empty"):
                n+=1; items+=int(sd.get("count",0) or 0)
                nm=str(sd.get("item") or sd.get("name") or "")
                if nm: ids.append(nm)
                if any(k in nm for k in ("beef","pork","mutton","chicken","bread","apple","potato","carrot","cod","salmon","rabbit","berries","melon","stew","cookie","pie","rotten")):
                    food[nm.replace("minecraft:","")]=food.get(nm.replace("minecraft:",""),0)+int(sd.get("count",0) or 0)
        objectives = objective_counts({"ok": f.get("ok"), "slots": slots})
    except Exception: pass
    return {"nonEmpty":n,"items":items,"ids":ids,"food":food,"objectives":objectives}
if op=="state": out={"inGame":mc.inGame()}
elif op=="connect": mc.ConnectToServer(req["ip"]); out={"ok":True}
elif op=="swap": out=dict(mc.setTungstenPathing(bool(req["on"])))
elif op=="swapstate": out=dict(mc.pathingMode())
elif op=="cmd": mc.ExecuteCommand(req["c"]); out={"ok":True}
elif op=="stop-confirmed":
    # ExecuteCommand queues the stop on the client thread. Read status through
    # a later task on that same queue, rather than trusting the enqueue result.
    mc.ExecuteCommand("@stop")
    j=gw.jvm; client=j.net.minecraft.class_310.method_1551()
    method=next(m for m in mc.getClass().getMethods() if m.getName()=="getRunnerStatus" and m.getParameterCount()==0)
    handle=j.java.lang.invoke.MethodHandles.lookup().unreflect(method).bindTo(mc)
    handle=handle.asType(j.java.lang.invoke.MethodType.methodType(j.java.lang.Class.forName('java.lang.Object')))
    work=j.java.lang.invoke.MethodHandleProxies.asInterfaceInstance(j.java.lang.Class.forName('java.util.concurrent.Callable'),handle)
    future=j.java.util.concurrent.FutureTask(work); client.execute(future)
    out={"runner":str(future.get(20,j.java.util.concurrent.TimeUnit.SECONDS))}
elif op=="disconnect-confirmed": out=disconnect_gateway(gw)
elif op=="end-observation":
    # Capture readouts while defence remains active. After logout inventory and
    # portal trackers can be empty; never diagnose that as loss during gameplay.
    readouts={}
    for label,read in (("end inv",inventory_summary),
            ("queue stats",lambda: str(mc.placeStats() or "")),
            ("guide hops",lambda: str(mc.guideHopShapes() or "")),
            ("guide halts",lambda: str(mc.guideDump() or "")),
            ("recent chat",lambda: [str(c) for c in mc.getRecentChat(10)])):
        try: readouts[label]={"value":read()}
        except Exception as error: readouts[label]={"error":str(error)[-200:]}
    memory=client_memory()
    out=disconnect_gateway(gw)
    out.update(readouts=readouts,**memory)
elif op=="chatcmd": mc.ChatMessage(req["c"]); out={"ok":True}
elif op=="gs":
    gs=mc.getGameState()
    out={"inGame":gs.get("inGame"),"self":dict(gs.get("self") or {})}
elif op=="inv":
    out=inventory_summary()
elif op=="stats": out={"s": str(mc.placeStats() or "")}
elif op=="client-memory": out=client_memory()
elif op=="setexplored":
    out={"ok": bool(mc.rememberExploredChunks(req["dim"], req["pairs"]))}
elif op=="setfortress": out={"ok": bool(mc.rememberFortress(int(req["x"]), int(req["y"]), int(req["z"])))}
elif op=="setportal": out={"ok": bool(mc.setLastNetherPortal(req["dim"], int(req["x"]), int(req["y"]), int(req["z"])))}
elif op=="lava":
    d=dict(mc.lavaEntryStats())
    out={k: str(d.get(k)) for k in ("entries","deaths","deathTakeoff","takeoff","driver","pos","task","prev1")}
    try: out["brk"]=str(mc.breakResetStats(False))
    except Exception: out["brk"]="-"
elif op=="guide": out={"r": str(mc.guideDump() or "")}
elif op=="guidehop": out={"r": str(mc.guideHopShapes() or "")}
elif op=="stealers": out={"r": str(mc.forwardStealers() or "")}
elif op=="blocked": out={"r": str(mc.blockedScenes() or "")}
elif op=="resetstats": mc.resetValues(); mc.resetRunCounters(); out={"ok":True}  # resetValues() only rewrites three server dict entries -- resetRunCounters() is the one that zeroes the counters, and for a long time this op called only the former
elif op=="readflag": out=dict(mc.readFlag(req["n"]))
elif op=="perf": out={"p": dict(mc.getPerfStats())}
elif op=="tdump": out={"d": str(mc.threadDump(str(req.get("f",""))))[:4000]}
elif op=="logs": out={"n": int(mc.countLogsNear(int(req.get("r",40))))}
elif op=="blk": out={"b": {str(k): str(v) for k, v in dict(mc.getBlockAt(int(req["x"]),int(req["y"]),int(req["z"]))).items()}}
elif op=="respawn": out={"r": str(mc.respawnPlayer())}
elif op=="resetcfg": out={"r": str(dict(mc.resetTungstenConfig()))}
elif op=="tset": out={"r": str(mc.tungstenSetting(req["k"], req["v"]))}
elif op=="zero": out={"r": str(mc.resetRunCounters())}
elif op=="wdbg": out={"r": str(mc.setWalkerDebug(bool(req.get("on"))))}
elif op=="task": out={"chain": str(mc.getTaskChainString() or "").replace(chr(10)," | ")[-1400:], "runner": str(mc.getRunnerStatus() or "")[:300]}
elif op=="chat": out={"chat":[str(c) for c in mc.getRecentChat(int(req.get("n",8)))]}
elif op=="screen":
    sc=dict(mc.getOpenScreen()); items=[]
    try:
        for sl in sc.get("slots") or []:
            sd=dict(sl)
            if not sd.get("empty"):
                items.append(str(sd.get("index"))+":"+str(sd.get("item")).replace("minecraft:","")+"x"+str(sd.get("count")))
    except Exception: pass
    out={"open":sc.get("open"),"screen":sc.get("screen"),"slots":items[:40]}
elif op=="hasTask": out={"busy":mc.hasActiveTask()}
print(json.dumps(out,default=str)); gw.close()
"""
def sh(a,t=40): return subprocess.run(a,capture_output=True,text=True,timeout=t)
def py4j(op,t=30,**kw):
    r=sh(["docker","exec",CLIENT,"python3","-c",SNIP,json.dumps({"op":op,"port":PORT,**kw})],t)
    if r.returncode!=0: raise RuntimeError(f"{op}: {r.stderr.strip()[-200:]}")
    return json.loads(r.stdout.strip().splitlines()[-1])
def restore_checkpoint(name):
    """Cancel client reconnect intent before replacing the survival world."""
    # A server kick lets GameMenuTaskChain schedule an automatic reconnect.
    # Deliberate logout cancels it before the restored server becomes available.
    # Refuse the swap if logout/stop was not confirmed; retain defence on failure.
    boundary = py4j("disconnect-confirmed", t=35)
    if (boundary.get("inGame") is not False
            or not str(boundary.get("runner", "")).startswith("active=false")):
        raise StandDown("checkpoint logout was not confirmed; world left unchanged")
    return _cp.restore(name)


def cp_save(name, note="", *, portals=None, exploration=None, fortress="", expected_deaths=None):
    """Keep the last portals and completed search history with this world snapshot."""
    if portals is None:
        try:
            memory = py4j("client-memory", t=15)
            portals = memory["portals"]
            exploration = memory.get("exploration")
            fortress = memory.get("fortress") or ""
        except Exception:
            portals = {}
    # Record the observation flags without copying arbitrary server
    # commands into a checkpoint. A raw resume says nothing about how
    # its parent acquired the starting inventory.
    observation = {"parent": FROM_CP, "raw_resume": bool(FROM_CP and RAW_RESUME),
                   "daylock": DAYLOCK, "forced_weather": bool(WEATHER),
                   "extra_commands": len(GRCON)}
    extra = {"portals": portals, "observation": observation}
    if fortress:
        extra["fortress"] = fortress
    if isinstance(exploration, dict):
        extra["exploration"] = exploration
    else:
        print("  no exploration snapshot available")
    return _cp.save(name, note=note, extra=extra, expected_deaths=expected_deaths)


def _restore_client_memory(meta):
    for dim, xyz in (meta.get("portals") or {}).items():
        try:
            x, y, z = (int(v) for v in str(xyz).split(","))
            r = py4j("setportal", dim=dim, x=x, y=y, z=z, t=15)
            print(f"  last {dim} portal restored: {x},{y},{z} ok={r.get('ok')}")
        except Exception as e:
            print(f"  last {dim} portal not restored: {str(e)[:80]}")
    if meta.get("fortress"):
        try:
            x, y, z = (int(v) for v in str(meta["fortress"]).split(","))
            r = py4j("setfortress", x=x, y=y, z=z, t=15)
            print(f"  fortress restored: {x},{y},{z} ok={r.get('ok')}")
        except Exception as e:
            print(f"  fortress not restored: {str(e)[:80]}")
    history = meta.get("exploration") or {}
    if not isinstance(history, dict):
        print("  invalid search history, skipping")
        return
    for dim, pairs in history.items():
        if (dim not in {"NETHER", "OVERWORLD", "END"} or not isinstance(pairs, list)
                or not all(isinstance(p, list) and len(p) == 2 and
                           all(type(n) is int and -1875000 <= n < 1875000 for n in p) for p in pairs)):
            print(f"  invalid {dim} search history, skipping")
            continue
        # Bound each docker exec argument. Windows limits the length of
        # the command line, including the Python gateway source.
        restored = 0
        try:
            while restored < len(pairs):
                page = pairs[restored:restored + 256]
                result = py4j("setexplored", dim=dim, pairs=page, t=15)
                if result.get("ok") is not True:
                    break
                restored += len(page)
        except Exception as e:
            print(f"  search history unavailable: {str(e)[:80]}")
        print(f"  {dim} search history restored {restored}/{len(pairs)} chunks")


def _restore_render_flags(flags):
    """Give the client its visualisation back, whatever ended the run.

    Registered with atexit so a crash, a StandDown or a Ctrl-C restores it too -- the failure modes
    are exactly when someone goes and LOOKS at the client, and a blind client is when they most
    need to see the route. Best effort: a dead gateway must never turn a finished run into an
    error, so every failure here is swallowed."""
    for flag in flags:
        try:
            py4j("chatcmd", c=f";settings {flag} true", t=10)
        except Exception:
            pass


def grcon(c,t=20):
    # A freshly restored server can sit 80+ ticks behind while nether chunks load ("Running 4458ms or
    # 89 ticks behind" on the 0.95.28 validation), and rcon-cli then overruns its timeout although the
    # command itself normally runs. A timed-out SETUP command must not abort a twelve-minute run --
    # one did, on the fourth of twelve post-restore `kill` lines, and the run measured nothing. Say so
    # and carry on; the run's own gates judge whatever the setup left undone.
    try: return sh(["docker","exec",GSERVER,"rcon-cli",c],t).stdout.strip()
    except subprocess.TimeoutExpired:
        print(f"  [rcon] timed out after {t}s: {c[:70]} (server lagging; continuing)"); return ""

# WHERE DOES A RUN ACTUALLY GO? Halving the watch window was tried and lost the signal for only
# a 2x saving, because connect, reset, start-search and teardown are FIXED costs a shorter window
# cannot touch. Before cutting any of them, measure which one dominates -- the same rule every
# other question here gets.
PHASE_T = {"last": None, "spans": []}


def phase(name):
    import time as _t
    now = _t.time()
    if PHASE_T["last"] is not None:
        PHASE_T["spans"].append((PHASE_T["last"][0], now - PHASE_T["last"][1]))
    PHASE_T["last"] = (name, now)


def phase_report():
    if PHASE_T["last"] is not None:
        import time as _t
        PHASE_T["spans"].append((PHASE_T["last"][0], _t.time() - PHASE_T["last"][1]))
    total = sum(d for _, d in PHASE_T["spans"]) or 1.0
    parts = " ".join(f"{n}={d:.0f}s({100*d/total:.0f}%)" for n, d in PHASE_T["spans"])
    print(f"  PHASES total={total:.0f}s {parts}")
    PHASE_T["last"] = None
    PHASE_T["spans"] = []


# How long the ladder may sit still before that counts as a stall in its own right. The slowest
# legitimate gap between rungs measured across today's runs is about ninety seconds (wood tools at
# 227.2s after crafting at 136.7s), so 150 does not fire on a merely slow run.
LADDER_STALL_S = 150


def write_stall_evidence(reason, tag=""):
    """Everything worth having about a stalled run, written once to freezes/stall_run<N><tag>.txt.

    Shared by BOTH triggers -- a frozen position and a ladder that has stopped climbing -- because
    the evidence wanted is identical and only the reason differs. It used to live inline under the
    position trigger, which is exactly why no crafting stall has ever produced a capture.
    """
    try:
        blob = [reason,
                "", "FULL COUNTERS:", py4j("stats").get("s") or "",
                "", "WHAT THE CLOSE WALK WAS UP AGAINST:",
                str((py4j("blocked") or {}).get("r", "?")),
                "", "WHO RELEASED MOVE_FORWARD UNDER THE CLOSE WALK:",
                str((py4j("stealers") or {}).get("r", "?")),
                # ⛔ WHERE THE COARSE GUIDE LED AGAINST WHERE THE PHYSICS STOPPED.
                # The counters say how often a search ended with no route; they cannot say
                # whether the guide it was holding pointed somewhere the body cannot step. One
                # line per halt, with the un-crossed hop and the blocks at both of its ends.
                "", "GUIDE vs PHYSICS (last halts):",
                str((py4j("guide") or {}).get("r", "?")),
                "", "UN-CROSSED HOP SHAPES:",
                str((py4j("guidehop") or {}).get("r", "?")),
                "", "RUNNER:", str(py4j("task").get("runner", "")),
                "", "CHAIN:", str(py4j("task").get("chain", "")),
                # ⛔ WHAT IS ACTUALLY IN THE GRID. Five arena reproductions failed to carry the
                # crafting wall across, so the remaining route is more state out of the survival
                # stall itself. ciGrid=0 claims nothing lands in the grid while MOVEMISMATCH says
                # the mover holds the wrong item; the screen's own slots settle that without
                # inference. getOpenScreen already existed, the capture simply never asked it.
                "", "SCREEN:", str(py4j("screen")),
                "", "THREADS:", py4j("tdump", f="PathFinder,Tungsten,Baritone,Render")["d"] or ""]
        fn = os.path.join(FREEZE_DIR, "stall_run%d%s.txt" % (RUN_SEQ[0], tag))
        io.open(fn, "w", encoding="utf-8").write(chr(10).join(blob))
        print(f"  stall evidence written to {fn}")
    except Exception as e:
        print(f"  stall evidence failed: {str(e)[:70]}")


def quiet_the_box():
    """Stop the tester clients THIS run does not use, and return them so they can be put back.

    ⛔ THIS IS WHAT MAKES THE PLAYTHROUGH MEASURABLE AT ALL, and it is one docker stop.

    The playthrough uses tester1 only. tester2 sits on the flat arena doing nothing and still
    burns ~110% of a core doing it, because an idle MC client is not an idle process -- it
    renders. On this box that was the difference between a run and no run:

        both clients up    7.0 fps  ->  INVALID, refused before the run even starts
        tester2 stopped   11.0 fps  ->  PASS, ladder to wood tools@185.4s

    The floor is 12 and the survival world is fps-bound, so the fps every other container is
    NOT using is the whole budget. Worth stating because a week of "the playthrough cannot be
    measured on this machine" was really "the bench was competing with itself", and the fix was
    never the GPU -- which on this host cannot render at all (docs/AUTOTESTING.md).

    Derived from what is actually running rather than a hardcoded name, so a third tester or a
    renamed one needs no edit here.
    """
    # A client of its own beside a course run on the other server (24 cores, 5 for each client).
    if os.environ.get("UC_GAMER_CLIENT"):
        return []
    running = sh(["docker", "ps", "--format", "{{.Names}}"], t=30).stdout.split()
    peers = [n for n in running if n.startswith("uctest-mc-tester") and n != CLIENT]
    for p in peers:
        sh(["docker", "stop", p], t=90)
    if peers:
        print(f"  quieted for the run: {', '.join(peers)} (idle clients still cost ~110% CPU each)")
    return peers

def unquiet_the_box(peers):
    """Put back whatever quiet_the_box stopped. Best-effort: never fail a finished run over it."""
    for p in peers or []:
        try:
            sh(["docker", "start", p], t=90)
        except Exception as e:                       # noqa: BLE001 -- teardown must not mask a result
            print(f"  note: could not restart {p}: {str(e)[:80]}")
    if peers:
        print(f"  restarted after the run: {', '.join(peers)}")
def init_arm_base(n_runs):
    """Persist arm parity ACROSS PROCESS INVOCATIONS, not just within one --repeat loop.

    ⛔ WITHOUT THIS, A STANDALONE RUN CAN ONLY EVER BE ARM A. RUN_SEQ only counts runs inside
    THIS process's own sweep() loop -- it starts at its module default (0) for a bare
    `gamer_smoke.py N --pin-alt X=true` invocation, and nothing else ever sets it before
    main() reads it for the arm decision. So a standalone run always computes
    (RUN_SEQ[0] % 2) == 0 -- always arm A, forever, no matter how many times it is run.
    That is not silently wrong (it prints "ARM A" honestly every time), but it makes pairing
    impossible outside a single --repeat sweep -- and a full sweep does not fit in one session
    on this stand, so the only way to build a paired series here is one run per session,
    which needs exactly the alternation --repeat gives for free within one process.

    Mirrors the existing spawn-spiral index on purpose: read-then-immediately-write,
    unconditional, before the run happens -- not deferred to a finally, so a run killed
    partway still consumes its slot the same way a killed run still consumes its spiral step.
    Unlike the spiral, this counter never needs bounding: only its PARITY is ever read, and
    that is stable at any magnitude forever.

    Sets ARM_BASE[0] so both call sites -- a bare main() call and sweep()'s own loop --
    add the same persisted offset on top of their existing run-within-this-process count,
    which is what main()'s three RUN_SEQ[0] % 2 reads already assume is constant for the
    whole run. No-op, and the file untouched, when --pin-alt is not in play at all.

    ⛔ KNOWN, UNCLOSED GAP: NO LOCKING. Two invocations starting close enough together could
    both read the same base before either writes it back, producing the same arm twice
    instead of alternating -- same pre-existing shape as gamer_run_index.txt's own
    read-then-write (this file has never taken a lock, unlike run_suite.py's _take_lock()).
    Deliberately NOT fixed with file locking here: the failure is SELF-LIMITING, not
    silent corruption -- paired_ab.py's own pairing (`if "A" not in arms or "B" not in
    arms: continue`) means two same-arm runs on different ground just become two
    incomplete, skipped pairs, wasting a run each rather than misreading anything. A lock
    would trade a narrow, safely-failing race for new failure modes of its own (acquire
    timeouts, release-on-kill -- the exact class of bug this whole file exists to avoid
    introducing) for a benefit this project has not needed yet: every stranding this
    session actually hit came from a single killed PROCESS, never from two running at once.
    """
    if not any(a == "--pin-alt" for a in sys.argv):
        return
    base = 0
    if ARM_INDEX_FILE.exists():
        try:
            base = int(ARM_INDEX_FILE.read_text(encoding="utf-8").strip())
        except ValueError:
            base = 0
    ARM_BASE[0] = base
    ARM_INDEX_FILE.write_text(str(base + max(n_runs, 1)), encoding="utf-8")


def restore_pinned_alts():
    """Best-effort: put every --pin-alt flag back to its baseline before the process exits.

    ⛔ A KILLED SWEEP STRANDS THE PIN ON THE STAND. Settings persist in tungsten.json and
    survive a client recreate (the per-run pin logic above says so too), so a --pin-alt sweep
    interrupted mid-run -- Ctrl-C, a session teardown, anything that skips the next run's own
    control-arm pin -- leaves the flag sitting at whatever the last-executed arm set it to.
    The next thing to run against this stand, pinned or not, then silently measures the wrong
    arm while looking clean: this session hit it three times, twice from the SAME session dying
    mid-sweep, each time needing a live human check to notice the stand was not at its shipped
    default.

    Reuses the exact base-inversion rule the control arm already applies (boolean flip, or
    --pin-base for anything else) so this can never compute a different "off" than the sweep
    itself would have used. Runs from the top-level finally, so it fires on normal exit, an
    uncaught exception, or a KeyboardInterrupt alike -- but it is a SAFETY NET, not a
    measurement: one quick attempt per flag, no growing-wait retries, and any failure here
    (client already gone, docker unreachable) is swallowed and reported, never raised, because
    teardown must not mask whatever the run itself was trying to say.
    """
    _alt = [sys.argv[i + 1] for i, a in enumerate(sys.argv) if a == "--pin-alt"]
    if not _alt:
        return
    _bases = dict(
        _s.split("=", 1) for _s in
        [sys.argv[i + 1] for i, a in enumerate(sys.argv) if a == "--pin-base"] if "=" in _s
    )
    for _spec in _alt:
        if "=" not in _spec:
            continue
        _k, _v = _spec.split("=", 1)
        _low = _v.strip().lower()
        if _low in ("true", "false"):
            _base = "false" if _low == "true" else "true"
        elif _k in _bases:
            _base = _bases[_k]
        else:
            print(f"  restore_pinned_alts: {_k} is not boolean and has no --pin-base -- "
                  f"cannot guess a safe baseline, leaving it as-is")
            continue
        try:
            py4j("chatcmd", c=f";settings {_k} {_base}", t=10)
            time.sleep(0.3)
            _got = py4j("readflag", n=_k, t=10)
            print(f"  restored pin {_k}={_got.get('value')} (wanted {_base})")
        except Exception as e:                    # noqa: BLE001 -- a safety net must not raise
            print(f"  restore_pinned_alts: could not confirm {_k}={_base} -- {str(e)[:120]}")


def wait_for(desc,fn,ts,iv=4):
    t0=time.time(); last=None
    while time.time()-t0<ts:
        try:
            last=fn()
            if last: print(f"  [ok] {desc}"); return last
        except Exception as e: last=e
        time.sleep(iv)
    raise TimeoutError(f"{desc}: {ts}s ({last})")

def place_at(spawn):
    """Put the bot ON THE GROUND at a spawn point, instead of dropping it from the sky.

    Spawn points carry y=150 because the spiral does not know the terrain height, and a plain tp
    to y=150 is a ninety-block fall. Sometimes the bot survives it; usually it dies and respawns at
    world spawn, and every later check -- the tree count, the pair ground, the ladder -- then
    describes a place the bot has never been. Measured: six consecutive spiral points reported
    unreachable, with the bot sitting within twenty blocks of world spawn each time.

    spreadplayers is the vanilla command for "put this player somewhere sane at these coordinates":
    it lands them on the surface. Range 1 with spread 0 means "at this spot", not scattered.
    """
    parts = str(spawn).split()
    if len(parts) != 3:
        return
    grcon(f"spreadplayers {parts[0]} {parts[2]} 0 1 false {BOT}")
    time.sleep(3)
    # THE START MUST NOT OFFER LAST RUN'S DROPS. The reset's `kill @e[type=item,distance=..40]`
    # measures from the console's own position and runs before the start is chosen, so a wooden
    # pickaxe dropped ten blocks underground by an earlier run at (1236,56,-1406) survived it and
    # held the 2026-09-16 25-minute run for its first seven minutes ("Getting to drop
    # item.minecraft.wooden_pickaxe ... (dig/build allowed)", first log at 461 s; G93). Kill
    # around the body where it actually landed.
    grcon(f"execute as {BOT} at @s run kill @e[type=item,distance=..48]")


def rec_start(secs):
    """Film the playthrough from inside the bot's own client, the way run_suite films a course.

    The arena runner has had this for a long time and the playthrough never did, so the one run
    anybody actually wants to watch was the one with no picture. Fragmented mp4 with a keyframe a
    second, because the capture is stopped by a signal and a plain mp4 only writes its index on a
    clean exit -- a killed capture is an unplayable "moov atom not found".
    None gives the owning gamer run an explicit recorder lifetime; main's
    finally must stop it. Other short probes retain their bounded duration.
    """
    finish_recording(CLIENT)
    subprocess.run(["docker", "exec", "-d", CLIENT, "ffmpeg", "-y",
                      "-f", "x11grab", "-framerate", "15", "-i", ":0",
                      *([] if secs is None else ["-t", str(int(secs) + 8)]),
                      "-c:v", "libx264", "-preset", "ultrafast", "-g", "15",
                      "-b:v", "1100k", "-maxrate", "1400k", "-bufsize", "2M",
                      "-pix_fmt", "yuv420p",
                      "-movflags", "+frag_keyframe+empty_moov+default_base_moof",
                      "/mc-data/rec_gamer.mp4"], check=True, timeout=30, capture_output=True)
    time.sleep(1.0)


def rec_stop(dst):
    finish_recording(CLIENT)
    subprocess.run(["docker", "cp", f"{CLIENT}:/mc-data/rec_gamer.mp4", dst], capture_output=True)
    import os as _os
    if _os.path.exists(dst) and _os.path.getsize(dst) > 1000:
        print(f"  recorded: {dst} ({_os.path.getsize(dst) // 1024} KB)")
        return dst
    print("  recording produced nothing usable")
    return None


def _run():
    phase("rcon"); print("[1] wait gamer-server rcon...")
    try:
        wait_for("gamer rcon", lambda: "players" in grcon("list"), 120, 6)
    except TimeoutError as e:
        raise StandDown(f"gamer-server rcon never answered: {e}")
    grcon("difficulty easy"); grcon("gamerule doDaylightCycle true")
    phase("connect"); print("[2] connect bot to gamer-server...")
    if True:
        # ALWAYS CONNECT, AND SAY SO RATHER THAN HIDING IT BEHIND A DEAD CONDITION.
        # This used to read `if not py4j("state")["inGame"] or True:` -- a condition welded open,
        # which reads like a check and is not one. The `or True` was right and the CONDITION was
        # wrong: inGame says the bot is in A world, not that it is in the GAMER one, so skipping
        # the connect when it happens to be on the uctest server is how a run ends up measuring the
        # wrong world. Connecting unconditionally is the correct behaviour, so state it plainly.
        #
        # ONE CONNECT ATTEMPT IS NOT ENOUGH.
        # Reconstructed from both logs: the bot dies mid-run (a creeper, in the run that exposed
        # this), the next run's connect disconnects the client first -- "tester1 lost connection"
        # on the server at 09:30:21 -- and it never gets back in, sitting on the title screen with
        # no position. Which then read as "the stand is down" and threw the run away. Retry the
        # connect instead, and only give up when several attempts in a row fail.
        # A SECOND OPINION IS NOT A BETTER ONE. This used to re-check inGame right after a
        # SUCCESSFUL wait, and that extra call catches the odd transient false -- which then threw
        # away a perfectly good run as "would not rejoin". Trust the wait that just succeeded;
        # only give up when every attempt has failed.
        joined = False
        for attempt in range(4):
            py4j("connect", ip=GHOST)
            try:
                wait_for("bot in game (gamer)", lambda: py4j("state")["inGame"], 60, 5)
                joined = True
                break
            except TimeoutError:
                print(f"  connect attempt {attempt + 1} did not land, retrying")
        if not joined:
            raise StandDown("client would not rejoin after four attempts")
        # WAIT FOR THE WORLD, NOT JUST THE CONNECTION. inGame flips as soon as the play
        # handler exists; the client world can still be null a moment later, and @gamer
        # issued in that window threw a NullPointerException out of BeatMinecraftTask's
        # constructor. The task then never existed, the bot sat "busy" and motionless, and
        # this script recorded five minutes of that as a PATHFINDING failure. Wait for a
        # position the server agrees with instead of sleeping and hoping.
        # THREE CASES, NOT TWO. A bot with no position is usually not a dead stand at all -- it
        # is a DEAD BOT sitting on the death screen, which has no position to report. Measured:
        # the server was running the whole time (exit 0, never OOM, zero restarts) with
        # "tester1 was blown up by Creeper" in its log, while this branch was filing the run as
        # infrastructure failure and throwing it away -- two runs in three. Respawn first, and
        # only call it INVALID if that does not help either.
        try:
            wait_for("world loaded (bot has a position)",
                     lambda: bool((py4j("gs").get("self") or {}).get("pos")), 60, 5)
        except TimeoutError:
            print("  no position — bot may be dead, respawning")
            for _ in range(8):
                try:
                    py4j("respawn")
                except Exception:
                    pass
                time.sleep(4)
                if bool((py4j("gs").get("self") or {}).get("pos")):
                    break
            if not bool((py4j("gs").get("self") or {}).get("pos")):
                raise StandDown("no position even after respawn attempts")
            print("  respawned")
        time.sleep(5)
    # A RUN THAT STARTS WHEREVER THE LAST ONE STOPPED MEASURES LUCK, NOT CODE.
    # This world is never wiped, so each @gamer run began from whatever the previous one left:
    # one run started at a pond holding an iron sword, the next somewhere else entirely. That
    # made single-run conclusions worthless -- measured twice in a row, the same build gave
    # pdEnter=192 and then pdEnter=0, because the bot was simply doing different things. Death
    # and respawn is vanilla's own "put me back at world spawn", and it is what the nav suite's
    # hard reset uses for exactly this reason (uctest/actors.py fresh_reset).
    phase("reset"); print("[2b] reset to a known start (kill -> respawn -> empty -> heal -> day)...")
    grcon(f"gamerule keepInventory false")
    grcon(f"kill {BOT}")
    time.sleep(3)
    py4j("cmd", c="@stop")          # a task surviving the death would fight the next run
    def _respawned():
        if (py4j("gs").get("self") or {}).get("hp", 0) > 0:
            return True
        # In a brand new world the mod left the death screen up for the whole two minutes (2026-12-27).
        py4j("respawn")
        return False
    wait_for("bot respawned", _respawned, 120, 4)
    grcon(f"clear {BOT}")
    grcon(f"effect clear {BOT}")
    grcon("time set day")
    grcon(f"kill @e[type=item,distance=..40]")   # our own dropped kit must not be re-collected
    time.sleep(2)
    # RESPAWN IS NOT A FIXED POINT. Vanilla scatters a respawn around the world spawn, and two
    # consecutive resets landed the bot at 99.5,143 and 91.7,137 -- far enough apart that one is
    # beside a forest and the other is not, which is the difference between this bench passing
    # and failing. Pin it: the first run records where it landed, every later run teleports
    # there, and GAMER_SPAWN overrides. Recorded rather than written into the source, because a
    # coordinate baked into a runner is exactly the per-world hardcode this project forbids.
    # A FRESH PATCH OF FOREST EVERY RUN, OR THE BENCH ROTS.
    # The world is never wiped and the bot fells the trees around wherever it starts, so a FIXED
    # start gets harder every run: measured 21.5s to first log on untouched ground against 300 to
    # 585 seconds, or never, at a point the bot had been working all session. That decay was read
    # as code regressions for hours. So each run steps to ground the bot has not cleared: a
    # square spiral out from the base point, 300 blocks a step, with the index kept on disk.
    spawn = os.environ.get("GAMER_SPAWN")
    if not spawn and SPAWN_FILE.exists():
        base = [int(v) for v in SPAWN_FILE.read_text(encoding="utf-8").split()]
        idx = 0
        if RUN_INDEX_FILE.exists():
            try:
                idx = int(RUN_INDEX_FILE.read_text(encoding="utf-8").strip())
            except ValueError:
                idx = 0
        # AN A/B PAIR MUST SHARE ITS TERRAIN, OR THE ARMS ARE NOT COMPARABLE.
        # Each run steps 300 blocks along a spiral, and this file already records that the ground
        # decides the metric: "first log in 21 seconds on one patch, never on another, same build
        # -- so the metric was reading the biome". Interleaving by run index then hands arm A every
        # EVEN spiral point and arm B every ODD one: two disjoint fixed sets of terrain, which is
        # the opposite of what rule 4r interleaving exists to do.
        #
        # Measured today, CONTROL ARM ALONE: rungs 4, 1, 4, 1 across its four runs. That is the
        # spiral alternating good and bad patches, not the flag doing anything -- and it is very
        # probably why two sweeps of queueParkour disagreed at n=6 and n=8 on this harness.
        #
        # With --pin-alt live the index now advances every SECOND run, so the pair (A, B) starts on
        # the same ground and the comparison is paired instead of confounded.
        _paired = any(a == "--pin-alt" for a in sys.argv)
        _next = idx if (_paired and (RUN_SEQ[0] % 2) == 1) else idx + 1
        RUN_INDEX_FILE.write_text(str(_next), encoding="utf-8")
        if _paired:
            print(f"  paired A/B start: spiral #{idx}"
                  + ("  (held for the B arm)" if _next == idx else "  (advancing)"))
        # ⛔ THE SPIRAL MARCHES AWAY FROM THE BASE FOR EVER, AND NOBODY BOUNDED IT.
        #
        # The index is monotonic across every run ever taken and each step is 300 blocks, so it
        # only ever gets further out. Found at 968: the spiral radius is ~31 steps, i.e. NINE
        # THOUSAND BLOCKS from the recorded base, landing in whatever the world has there. Three
        # windows in one day started at 94,-44 then 1492,-5038 then 5392,-3538, and the last of
        # those was treeless -- so the acceptance-criterion instrument has been degrading with
        # every run since it was written, and the degradation is invisible because each run only
        # prints its own coordinates.
        #
        # Variety WAS the point ("a 300-block step lands in whatever biome is there... the metric
        # was reading the biome"), and it still is. Variety inside a bounded neighbourhood is
        # variety; marching to the edge of the world is drift. Capped so runs cycle through a
        # ring around the base instead of leaving it behind: 64 steps is a radius of about four,
        # roughly 1200 blocks, which is plenty of biomes and always comes back.
        SPIRAL_CAP = 64
        idx %= SPIRAL_CAP
        # square spiral: right, up, left, down, growing every two legs
        dx, dz, leg, step = 1, 0, 1, 0
        x, z = 0, 0
        for _ in range(idx):
            x += dx
            z += dz
            step += 1
            if step == leg:
                step = 0
                dx, dz = -dz, dx
                if dz == 0:
                    leg += 1
        spawn = f"{base[0] + x * 300} {base[1]} {base[2] + z * 300}"
        print(f"  fresh start #{idx}: {spawn}")
    # FRESH IS NOT THE SAME AS SUITABLE.
    # A 300-block step lands in whatever biome is there. Measured: first log in 21 seconds on one
    # patch, never on another, same build -- so the metric was reading the biome. Walk the spiral
    # until the ground actually has trees on it, and say how many were skipped.
    if spawn and not os.environ.get("GAMER_SPAWN"):
        base = [int(v) for v in SPAWN_FILE.read_text(encoding="utf-8").split()]
        skipped = 0
        while skipped < 8:
            place_at(spawn)
            # COUNT THE TREES WHERE THE BOT WAS SENT, NOT WHERE IT ENDED UP.
            # The log count below is taken at the BOT's position, and the teleport is fire and
            # forget. A spawn point at y=150 is air: the bot falls, and if it dies it respawns at
            # world spawn -- where this loop then counts a perfectly good forest and accepts a spot
            # the bot has never visited. Measured: a sweep printed "fresh start #7: 592 150 -839"
            # and "start has 122 log blocks within 40" while every run actually began within a few
            # blocks of 93,135,-32, the world spawn, six hundred blocks away.
            # That is how six runs produced one comparable pair: the arms were never on the ground
            # the log said they were.
            _here = str((py4j("gs").get("self") or {}).get("pos") or "")
            _ok = False
            if _here:
                try:
                    _wx, _, _wz = (float(v) for v in str(spawn).split())
                    _px, _, _pz = (float(v) for v in _here.split(","))
                    _ok = (_px - _wx) ** 2 + (_pz - _wz) ** 2 <= 400.0
                except ValueError:
                    _ok = False
            if not _ok:
                print(f"  spot {spawn} unreachable (bot is at {_here or '?'}) -- stepping on")
                skipped += 1
                idx += 1
                x, z, dx, dz, leg, step = 0, 0, 1, 0, 1, 0
                for _ in range(idx):
                    x += dx
                    z += dz
                    step += 1
                    if step == leg:
                        step = 0
                        dx, dz = -dz, dx
                        if dz == 0:
                            leg += 1
                spawn = f"{base[0] + x * 300} {base[1]} {base[2] + z * 300}"
                continue
            try:
                logs = py4j("logs", r=40).get("n", -1)
            except Exception:
                logs = -1
            # A DOZEN LOGS IS NOT A FOREST. The first threshold accepted 12 within forty blocks
            # and that run reached nothing, so the check was still partly measuring the world.
            #
            # AND AN UNREADABLE COUNT IS NOT A FOREST EITHER. This used to break out of the loop on
            # logs < 0 -- the value it uses for "the call threw" -- so a failed count ACCEPTED the
            # spot. That is a check that cannot fail: measured, a run started in an ancient city at
            # y=-45 with no wood within reach, spent five minutes blacklisting wool 750 times, and
            # was recorded as the bot failing to reach the wood rung. Ask again; if it will not
            # answer twice, step on rather than pretend.
            if logs is not None and logs >= 0 and logs >= 40:
                print(f"  start has {logs} log blocks within 40")
                break
            if logs is None or logs < 0:
                time.sleep(2)
                try:
                    logs = py4j("logs", r=40).get("n", -1)
                except Exception:
                    logs = -1
                if logs is not None and logs >= 40:
                    print(f"  start has {logs} log blocks within 40 (second reading)")
                    break
                print(f"  could not count logs at {spawn} ({logs}) — stepping on rather than guessing")
            skipped += 1
            print(f"  no trees at {spawn} ({logs} logs) — stepping on")
            idx = (idx + 1) % 64
            RUN_INDEX_FILE.write_text(str(idx + 1), encoding="utf-8")
            dx2, dz2, leg2, step2, x2, z2 = 1, 0, 1, 0, 0, 0
            for _ in range(idx):
                x2 += dx2; z2 += dz2; step2 += 1
                if step2 == leg2:
                    step2 = 0
                    dx2, dz2 = -dz2, dx2
                    if dz2 == 0: leg2 += 1
            spawn = f"{base[0] + x2 * 300} {base[1]} {base[2] + z2 * 300}"
        # PAIR ON THE RESOLVED SPAWN, NOT ON THE SPIRAL INDEX.
        # Holding the index was not enough: the treeless skip above walks it forward until it finds
        # a forest, so the two arms of a pair still landed 5 spiral steps apart (measured: #30 then
        # #35). What must be shared is the point this loop ENDED on, so the second arm of a pair
        # reuses it verbatim and the comparison is finally on one piece of ground.
        try:
            _pairfile = os.path.join(os.path.dirname(SPAWN_FILE), 'gamer_pair_spawn.txt')
            if any(a == '--pin-alt' for a in sys.argv):
                if (RUN_SEQ[0] % 2) == 1:
                    open(_pairfile, 'w', encoding='utf-8').write(spawn)
                    # Record what the ground was WORTH, not only where it was, so the second arm
                    # can say whether it inherited the same course or a clearing.
                    try:
                        open(_pairfile + '.logs', 'w', encoding='utf-8').write(
                            str(py4j('logs', r=40).get('n')))
                    except Exception as _le:
                        print(f'  (pair wood reading unavailable: {str(_le)[:60]})')
                    print(f'  pair ground saved: {spawn}')
                elif os.path.exists(_pairfile):
                    spawn = open(_pairfile, encoding='utf-8').read().strip()
                    place_at(spawn)
                    print(f'  pair ground REUSED: {spawn}')
                    # VERIFY BY RESULT. A run printed "pair ground REUSED: 1192 150 -239" and then
                    # started at 93.5,135.0,-32.5 -- nowhere near it. The teleport is fire and
                    # forget, so a pair can be reported as sharing ground while the two arms are
                    # six hundred blocks apart, which is worse than not pairing at all: the
                    # comparison looks valid and is not. Read the position back and say so.
                    _wx, _, _wz = (float(v) for v in spawn.split())
                    _sp = py4j('gs').get('self')
                    _txt = str(_sp)
                    _mark = "'pos': '"
                    if _mark in _txt:
                        _p = _txt.split(_mark, 1)[1].split("'", 1)[0]
                        _px, _py, _pz = (float(v) for v in _p.split(','))
                        if (_px - _wx) ** 2 + (_pz - _wz) ** 2 > 400.0:
                            print(f'  PAIR GROUND DID NOT LAND: asked {spawn}, bot is at {_p}.'
                                  f' The arms are not on one piece of ground; treat this pair as'
                                  f' UNMEASURED.')
                    # ⛔ THE SAME GROUND IS NOT THE SAME FOREST. THE FIRST ARM ATE IT.
                    # Pairing on the resolved spawn was meant to put both arms on one piece of
                    # ground, and it does -- but the world PERSISTS and the first arm spent five
                    # minutes chopping the trees this course grades on. So the second arm of every
                    # pair starts in a clearing the first arm made, and the bias points the same
                    # way every time. This was found the hard way on a terrain repro, where the
                    # bot dug the very notch under test out of existence:
                    #     cornerA (85,125,-55)  grass_block -> air
                    #     cornerB (84,125,-54)  dirt        -> air
                    # after which the stall stopped reproducing in BOTH arms and the tool measured
                    # nothing while looking exactly like a fix.
                    # Measure it rather than assume it either way: the same probe that qualified
                    # the ground for arm one, run again for arm two.
                    try:
                        _before = int(open(_pairfile + '.logs', encoding='utf-8').read().strip())
                    except Exception:
                        _before = None
                    _after = py4j('logs', r=40).get('n')
                    if _before:
                        print(f'  pair wood: arm1 {_before} -> arm2 {_after}'
                              f' ({100 * _after // max(1, _before)}%)')
                        if _after < 0.75 * _before:
                            print('  PAIR IS NOT COMPARABLE: the first arm removed more than a'
                                  ' quarter of the wood this course grades on. Treat this pair as'
                                  ' UNMEASURED rather than as a result (checklist rule 4a3).')
                    else:
                        print(f'  pair wood: arm2 {_after} (no arm1 reading)')
        except Exception as _e:
            print(f'  (pair ground unavailable: {str(_e)[:70]})')
        if skipped:
            print(f"  skipped {skipped} treeless start(s)")
        # ⛔ RUNNING OUT OF ATTEMPTS IS NOT THE SAME AS FINDING A FOREST.
        #
        # This loop hardened its INNER checks three times -- a count that could not fail, an
        # unreadable count accepted as a forest, twelve logs called a forest -- and never handled
        # exhausting the spiral. It fell out of the while and started the run from the LAST
        # spawn, the one it had just rejected, printing nothing but an informational line.
        #
        # So the run measures the BIOME and reports it as the bot. Measured 2026-08-14: eight
        # skips, pinned at 5392,-3538 with "no trees ... (0 logs)" on that very spot, and the bot
        # spent the window walking 70+ blocks on rung one with items=0 and HP falling 15 -> 5 to
        # hostiles. Read naively that is "the playthrough regressed to nothing"; it is a treeless
        # start. The block above already records this happening once before, in an ancient city
        # at y=-45 -- "recorded as the bot failing to reach the wood rung".
        #
        # A world that cannot host the test is the same verdict as a client that cannot: INVALID,
        # not FAIL. Failing open in the direction that blames the bot is the defect this file
        # keeps paying for.
        if skipped >= 8:
            raise StandDown(
                f"no forest within {skipped} spiral steps of the pinned base -- the WORLD cannot "
                f"host this run, so its ladder would measure the biome. Delete "
                f"deploy/runner/gamer_spawn.txt to re-seed the search from a new base.")
    elif spawn:
        place_at(spawn)
    pos = (py4j("gs").get("self") or {}).get("pos")
    # THE SPIRAL DROPS THE BOT OUT OF THE SKY, AND SOMETIMES IT DOES NOT SURVIVE THE LANDING.
    #
    # Spawn points are teleported to at y=150, which is air, so the bot falls. Usually it lands.
    # Sometimes it dies, respawns at world spawn, and the run then measures the SPAWN AREA while
    # reporting the ground it asked for. Three runs of six did exactly that in one sweep -- their
    # start positions read 90.5,133,-36.5 / 94.5,133,-39.5 / 93.5,135,-32.5, all the same place,
    # while the log said 592 150 -839, 592 150 -839 and 1192 150 -239.
    #
    # This is what made a paired A/B worthless: the two arms are supposed to share ground, and
    # instead one of them quietly ran somewhere else. Retry the teleport, and stand the run down
    # rather than let it report a ladder for the wrong biome.
    # (a resumed run does not care where the reset left the body: the checkpoint's world replaces
    # it a few lines below, position and all)
    if spawn and pos and not FROM_CP:
        _wx, _, _wz = (float(v) for v in str(spawn).split())
        for _try in range(3):
            _px, _py, _pz = (float(v) for v in str(pos).split(","))
            if (_px - _wx) ** 2 + (_pz - _wz) ** 2 <= 400.0:
                break
            print(f"  start did not land: asked {spawn}, bot is at {pos} -- retrying the teleport")
            place_at(spawn)
            pos = (py4j("gs").get("self") or {}).get("pos")
        else:
            raise StandDown(
                f"the bot would not stay at {spawn} (last seen at {pos}) -- it is falling out of "
                f"the sky and respawning, so this run would measure the spawn area and report it "
                f"as the ground it asked for")
    if not spawn and pos:
        got = ",".join(str(round(float(c))) for c in str(pos).split(","))
        SPAWN_FILE.write_text(got.replace(",", " "), encoding="utf-8")
        print("  recorded start point for later runs:", got)
    print("  start pos:", pos, "(pinned)" if spawn else "(first run — recording)")
    if FROM_CP:
        # ⛔ A RUN THAT RESUMES A CHECKPOINT DOES NOT START FROM ZERO. The reset and the fresh
        # start above still ran -- their world goes with the swap -- so none of their lines had
        # to move; what matters is that the swap happens right before @gamer and that the bot
        # rejoins the restored world with the position, inventory and armour the checkpoint holds.
        phase("resume"); print(f"[2c] resuming from checkpoint {FROM_CP} (the reset above is discarded with the world)...")
        _cp_meta = restore_checkpoint(FROM_CP)
        if RAW_RESUME:
            # THE WORLD WAITS FOR THE ORDERS (2026-12-23). Between the join and @gamer the client warms
            # up for twenty to sixty seconds with nobody at the controls, and raw means the mobs are
            # there: the first-rod save lost its bot to a wither skeleton 15 s after the join, and the
            # run went on for minutes from an empty respawn. Mobs, projectiles and spawners hold still
            # until the command goes out; nothing about the saved state changes.
            print(f"  world frozen until the orders: {grcon('tick freeze')}")
            atexit.register(lambda: grcon("tick unfreeze"))
        joined = False
        for attempt in range(4):
            py4j("connect", ip=GHOST)
            try:
                wait_for("bot back in the restored world", lambda: py4j("state")["inGame"], 60, 5)
                joined = True
                break
            except TimeoutError:
                print(f"  reconnect attempt {attempt + 1} did not land, retrying")
        if not joined:
            raise StandDown("client would not rejoin the restored world")
        wait_for("world loaded (bot has a position)",
                 lambda: bool((py4j("gs").get("self") or {}).get("pos")), 60, 5)
        time.sleep(5)
        _self = py4j("gs").get("self") or {}
        pos = _self.get("pos"); spawn = None
        print(f"  resumed at: {pos} hp={_self.get('hp')} food={_self.get('food')}")
        _restore_client_memory(_cp_meta or {})
        # ⛔ SURVIVE THE RESTORE (2026-09-19). A checkpoint like nether-reach sits UNDERGROUND (y~37)
        # in the dark, so on resume the bot can be killed by standing mobs before @gamer's survival
        # chain heals it -- it then respawns at WORLD SPAWN, EMPTY, and re-runs the whole tool ladder,
        # wrecking the run (measured: a capstone re-laddered wood@132s / iron@377s and never reached
        # the portal, while other resumes of the SAME checkpoint survived -- pure luck of the spawn).
        # A checkpoint is a TEST ENTRY POINT, not a survival test, so make the entry deterministic:
        # force day, clear nearby hostiles, and top up health/food right after the restore, so the run
        # reliably lands alive with the checkpoint's kit. (Survival-at-a-bad-spawn is its own track,
        # G101; it must not decide whether a portal/nether resume even starts.)
        # ⛔ EXCEPT WHEN THE BUG IS THE STATE ITSELF (2026-09-24). A stall at 4.5 hearts, at night,
        # with skeletons around (MobDefense fleeing to an unreachable point for ten minutes) cannot
        # be reproduced from a checkpoint that this block then heals, lights and empties. --raw-resume
        # resumes the world exactly as frozen.
        if RAW_RESUME:
            print("  post-restore: RAW (no day, no clearing, no healing) -- the frozen state as is")
        else:
            grcon("time set day")
            for _mob in ("zombie", "skeleton", "creeper", "spider", "enderman", "witch", "phantom",
                         "drowned", "husk", "stray", "cave_spider", "zombie_villager"):
                grcon(f"kill @e[type=minecraft:{_mob},distance=..64]")
            grcon(f"effect give {BOT} minecraft:instant_health 1 20 true")
            grcon(f"effect give {BOT} minecraft:regeneration 15 4 true")
            grcon(f"data merge entity {BOT} {{Health:20.0f,foodLevel:20,foodSaturationLevel:20.0f}}")
            time.sleep(2)
            print("  post-restore safety: forced day, cleared hostiles (r<=64), healed + fed")
    for _cmd in GRCON:
        print(f"  --grcon: {grcon(_cmd.replace('{bot}', BOT))}")
    if WEATHER:
        _kind, _, _ticks = WEATHER.partition(":")
        print(f"  weather forced: {grcon(f'weather {_kind} {_ticks or 6000}')}")
    if DAYLOCK:
        grcon("gamerule doDaylightCycle false")
        grcon("gamerule doWeatherCycle false")
        grcon("weather clear 1000000")
        grcon("time set day")
        # clear hostiles standing from the checkpoint's night so the first minute is not a fight
        for _mob in ("zombie", "skeleton", "creeper", "spider", "enderman", "witch", "phantom", "drowned"):
            grcon(f"kill @e[type=minecraft:{_mob}]")
        print("  DAYLOCK: forced day, froze the cycle, cleared standing hostiles")
    phase("start"); print("[3] tungsten-primary (SHIPPED DEFAULT) + @gamer...")
    # MEASURE WHAT SHIPS. This used to call setTungstenPathing(True), which turned on four flags
    # at once -- including smartMoves, which is NOT a shipped default (it costs the search its
    # water moves; see nav_water 3/3). So the bench measured a configuration no user ever ran.
    # tungsten-primary is the default now, so the bench asserts it instead of setting it: if the
    # default ever regresses to baritone, this run says so instead of quietly fixing it.
    # DRAWING FOR NOBODY IS COST WITHOUT BENEFIT. No clip is recorded here, so tungsten's overlays
    # buy nothing.
    # WHAT IS AND IS NOT MEASURED: one A/B read 12 fps with them on and 16 with them off, which
    # looked like the lever the perf notes promise. Two later runs WITH the pins in place read 10.
    # The effect is NOT established -- the first pair was the machine moving under me -- so the
    # pins stay on principle and that number is not to be quoted as fact.
    # ⛔ AND THEY GET TURNED BACK ON, BECAUSE A RUN THAT CHANGES STATE RESTORES IT (user, 2026-09-21).
    # This pinned all five off and never restored them, so every bench run left the client BLIND for
    # whoever looked at it next -- no route, no place plan, no break plan, `renderers=0` and
    # `renderVisualization=False` read straight off the client. The user watched tester1 and reported
    # exactly that ("I can't see the fast planner's route visualisation at all"), and they were right: the
    # harness had silently disabled the one instrument a HUMAN can use. That is the checklist's own
    # RULE SEVEN -- state a run changes, it restores in a finally -- broken by the harness that
    # carries the rule. Watching the bot is not a nicety here: the benches score OUTCOMES and cannot
    # see a route that looks insane on the way to a passing one.
    # ⛔⛔ AND NOW THEY ARE NOT TURNED OFF AT ALL (user, 2026-09-24). Restoring at exit was not
    # enough: the RECORDED playthroughs -- the videos sent to the user -- ran with every overlay off
    # for their whole length, so not one clip ever showed a route, a break box or a place box, and
    # the user asked for exactly those three things twice. The fps effect was never established
    # (see above). The run now ASSERTS them on, the way it asserts tungsten-primary: a client that
    # a previous killed run left blind is fixed here instead of being measured blind.
    # ⛔ MEASURE WHAT SHIPS, PART TWO (2026-09-25): run_suite resets the client's tungsten.json to the
    # shipped defaults before every course (actors.py); this bench never did, so every playthrough
    # ran on whatever an old `;settings` had frozen into the file. A 20-minute stall's fix, switched
    # on in the code, was read as off from a weeks-old file. Reset first, then pin what the run needs.
    try:
        print("  tungsten config reset to shipped defaults:", str(py4j("resetcfg").get("r"))[:120])
    except Exception as _rc:
        print(f"  tungsten config reset FAILED: {str(_rc)[:100]}")
    # ⛔ THE IDLE THROTTLE (2026-09-25): vanilla caps an unfocused, quiet client at 10 fps, and every
    # playthrough so far ran there -- median 10.0 on n42..n46 -- while run_suite pins it off
    # (BENCH_PINS). Two runs were then declared INVALID for "client starved". Same pin here.
    try:
        print("  botFpsNoIdleThrottle:", str(py4j("tset", k="botFpsNoIdleThrottle", v="true").get("r"))[:80])
    except Exception as _tp:
        print(f"  botFpsNoIdleThrottle pin FAILED: {str(_tp)[:100]}")
    for _kv in TSET:
        _k, _v = _kv.split("=", 1)
        _r = str(py4j("tset", k=_k, v=_v).get("r"))
        print(f"  --tset {_k}: {_r[:80]}")
        # an arm whose pin did not take measures the other arm; refuse to run it
        assert _r == f"{_k}={_v}", f"--tset {_kv} not applied: {_r}"
    RENDER_FLAGS = ("renderVisualization", "renderPathMoves", "renderCombat",
                    "renderBreakPlan", "renderPlacePlan")
    for flag in RENDER_FLAGS:
        # ChatMessage, not ExecuteCommand: `;settings` is TUNGSTEN's chat command, while
        # ExecuteCommand runs altoclef's `@` commands -- sent the wrong way it silently does
        # nothing, which is what the first attempt did (fps unchanged at 10).
        py4j("chatcmd", c=f";settings {flag} true")
    # WHAT THIS CLIENT CAN DO IN THIS WORLD, TODAY, BEFORE THE BOT STARTS.
    # A fixed fps floor cannot work here. The survival world costs about half the frame budget of
    # the flat course arena -- measured tonight: 35-43 fps idle on the flat stand, 17-19 idle in the
    # gamer world, 9-12 under a run -- so the floor that keeps nav honest (14) marks EVERY @gamer
    # failure invalid, which is a check that cannot fail: the very defect this guard was added to
    # remove. The reference is therefore taken per run, from this client in this world moments
    # before @gamer starts, and a run is only disowned when it collapses well below its own
    # reference.
    fps_ref = None
    try:
        fps_ref = float(py4j("perf").get("p", {}).get("fps") or 0) or None
    except Exception:
        pass
    print(f"  client fps before start: {fps_ref}")
    # A REFERENCE TAKEN ON A CRAWLING CLIENT CALIBRATES THE FLOOR DOWN TO THE CRAWL.
    # The per-run reference fixed one hole and opened a smaller one: if the machine is already
    # struggling when the reference is taken, the floor drops with it and a doomed run counts as a
    # real failure. Measured: reference 5.0, median 8.0, floor 6.0 -- a ten-minute window that
    # reached nothing recorded as a bot failure, on a build that had cleared wood in 44s hours
    # earlier. The gamer world manages 17-19 fps idle when the machine is healthy, so a reference
    # in single digits is not a slow world, it is a machine that cannot answer.
    # Standing down BEFORE the window also gives back the ten minutes.
    SANE_REF_FPS = 12.0
    # ⛔ A COLD CLIENT IS NOT A STARVED MACHINE, AND STANDING DOWN ON ONE THROWS AWAY A RUN.
    #
    # deploy_jar.sh recreates the clients and waits for py4j, but py4j answering is not the same
    # as the renderer being warm -- the client is still loading chunks and building meshes for a
    # minute or two afterwards. Chain build + deploy + sweep in one command, as an autonomous pass
    # does, and the FIRST run reliably reads 7-11 fps and is refused. That cost four runs in one
    # session, and every one of them looked like "the machine cannot answer today" when the
    # machine was fine ninety seconds later: 23 fps on the same client, measured.
    #
    # So give it those ninety seconds before believing the number. A machine that really is
    # starved still fails -- it just fails after a wait instead of discarding the window.
    if fps_ref is not None and fps_ref < SANE_REF_FPS:
        print(f"  fps {fps_ref:.0f} below {SANE_REF_FPS} — letting the client warm up")
        for _ in range(6):
            time.sleep(15)
            try:
                fps_ref = float(py4j("perf")["p"].get("fps") or 0)
            except Exception:
                break
            if fps_ref >= SANE_REF_FPS:
                print(f"  warmed to {fps_ref:.0f} fps")
                break
    if fps_ref is not None and fps_ref < SANE_REF_FPS:
        # ⛔ A WORN CLIENT IS NOT A STARVED MACHINE EITHER, AND IT HAS THE SAME CURE AS IN run_suite
        # (2026-09-24). Two series in a row went N1 valid at 30 fps, then N2-N4 INVALID at 9-10 fps,
        # the host at 44-60% and nothing else changed: the client degrades over one nether stint
        # (checkpoint restore + chunk reload), and a recreated one read 29 fps at once. run_suite has
        # refreshed worn clients for weeks (refresh_clients); this bench stood down instead and threw
        # three twelve-minute stints away. So: recreate the client ONCE and start the whole run again
        # on it (re-exec, so every phase -- connect, restore, heal -- runs on the fresh client). A
        # machine that is really starved fails the second attempt too, and then the stand-down is
        # honest.
        if os.environ.get("UCTEST_CLIENT_REFRESHED") != "1":
            print(f"  fps {fps_ref:.0f} after warm-up -- recreating the client once and restarting the run")
            import shutil
            script = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                                  "deploy_jar.sh")
            bash = shutil.which("bash") or shutil.which("bash.exe")
            for cand in (os.path.join("C:", os.sep, "Program Files", "Git", "bin", "bash.exe"),
                         os.path.join("C:", os.sep, "Program Files", "Git", "usr", "bin", "bash.exe")):
                if not bash and os.path.exists(cand):
                    bash = cand
            if bash:
                env = dict(os.environ, UCTEST_GPU=os.environ.get("UCTEST_GPU", "0"))
                rc = subprocess.call([bash, script, CLIENT],
                                     cwd=os.path.dirname(os.path.dirname(script)), env=env,
                                     stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
                if rc == 0:
                    time.sleep(60)
                    # A CHILD, NOT os.execv: on Windows execv starts a NEW process and exits this one,
                    # so whatever waits on this pid (the chain scripts do) would see the run "end" and
                    # start the next one on top of it. The parent waits and returns the child's code.
                    sys.stdout.flush()
                    rc2 = subprocess.call([sys.executable] + sys.argv,
                                          env=dict(os.environ, UCTEST_CLIENT_REFRESHED="1"))
                    sys.exit(rc2)
                print(f"  client refresh FAILED (deploy_jar.sh exit {rc}) -- standing down")
        raise StandDown(f"client at {fps_ref:.0f} fps before the run even starts"
                        f" (< {SANE_REF_FPS}) — the machine cannot answer today")
    # ⛔ THE PLAYTHROUGH COULD NOT MEASURE A FLAG, WHICH IS WHY FLAGS GOT MEASURED IN THE WRONG
    # PLACE. run_suite has --pin; this had nothing, so every tungsten setting was only ever A/B'd
    # on arena courses. Three recovery flags were built for the "search owns the approach and the
    # body does not move" signature, refuted on mine_diamond, and shipped OFF -- and mine_diamond
    # turns out not to carry that signature at all (lock=0/0/0 there), while the survival run does
    # (idrop=3574/0/0/3574, pdEnter=92 with pdWalking=0). They were judged where the mechanism was
    # absent. Same idiom as run_suite: --pin NAME=VALUE, repeatable, applied before @gamer starts.
    # --pin-alt alternates the value by RUN INDEX (rule 4r). Blocked arms on a course this
    # variable make "which flag" inseparable from "when in the session": the playthrough's ladder
    # already swings from five rungs to one between neighbouring runs on identical settings.
    # ⛔ PRINT WHAT IS ACTUALLY ON THE STAND BEFORE PINNING ANYTHING.
    #
    # Settings persist in tungsten.json and SURVIVE a client recreate, so a flag left true by an
    # earlier sweep is still true now even though the code default says false. That has voided
    # three measurements in one session -- most recently a control arm that skipped 8 replans
    # because a SECOND flag in the same or-condition was still on from a previous pin, which made
    # both arms measure the same thing while every PIN VERIFIED line looked correct.
    #
    # Verifying the pins is not enough: what corrupts a pair is the flag nobody pinned. So dump
    # every boolean that is TRUE, once, before the arms diverge. It is a few lines of log and it
    # turns "I do not know what I measured" into a grep.
    try:
        _cfg = sh(["docker", "exec", CLIENT, "cat", "/mc-data/config/tungsten.json"], 30).stdout
        _on = sorted(k for k, v in json.loads(_cfg).items() if v is True)
        print("  STAND FLAGS ON:", " ".join(_on) if _on else "(none)")
    except Exception as _e:
        print("  STAND FLAGS: could not read tungsten.json --", str(_e)[:120])
    _alt = [sys.argv[i + 1] for i, a in enumerate(sys.argv) if a == "--pin-alt"]
    _PIN_BASES = dict(
        _s.split("=", 1) for _s in
        [sys.argv[i + 1] for i, a in enumerate(sys.argv) if a == "--pin-base"] if "=" in _s
    )
    _arm_b = (RUN_SEQ[0] % 2) == 1
    print(f"  ARM {'B' if _arm_b else 'A'}" if _alt else "", end="" if _alt else "")
    if _alt:
        print()
    for _spec in ([sys.argv[i + 1] for i, a in enumerate(sys.argv) if a == "--pin"]
                  + (_alt if _arm_b else [])):
        if "=" not in _spec:
            raise SystemExit(f"--pin expects NAME=VALUE, got {_spec!r}")
        _k, _v = _spec.split("=", 1)
        py4j("chatcmd", c=f";settings {_k} {_v}")
        time.sleep(0.3)
        print(f"  PIN {_k}={_v}")
        # ⛔ RETRY BEFORE STANDING DOWN. The write itself is fine; something reloads the config
        # after the pin and the value on disk -- left by the PREVIOUS arm -- comes back. That is
        # why a control arm asking for false could read true while the B arm asking for true
        # always verified: only a value that differs from what is stored can lose this race.
        # Standing down was correct and cost a whole run each time; re-applying costs a second.
        # BE STUBBORN BEFORE GIVING UP: A LOST PIN COSTS A SIX-MINUTE RUN.
        # Verified directly on the stand that ";settings" sets this flag both ways within a
        # second when the client is idle -- so a pin that "does not land" is a TIMING failure,
        # not a broken command. The chat message goes out while the client is still settling
        # after a world load and is simply dropped. Three tries at one second apart was not
        # enough: one run of six stood down on it, which is a whole pair lost from the sweep.
        # Six tries with a growing wait costs at most a few seconds and saves the run.
        _got = py4j("readflag", n=_k)
        for _try in range(6):
            if str(_got.get("value")).lower() == _v.strip().lower():
                break
            time.sleep(1.0 + 0.5 * _try)
            py4j("chatcmd", c=f";settings {_k} {_v}")
            time.sleep(0.6)
            _got = py4j("readflag", n=_k)
            print(f"  PIN RETRY {_try + 1} {_k}={_got.get('value')}")
        print(f"  PIN VERIFIED {_k}={_got.get('value')}")
        if str(_got.get("value")).lower() != _v.strip().lower():
            raise StandDown(f"pin {_k}={_v} did not land after 6 retries "
                            f"(reads {_got.get('value')}) -- both arms would measure the same thing")
    for _spec in (_alt if not _arm_b else []):
        # The control arm must SET the baseline explicitly, not merely omit the pin: settings
        # persist in tungsten.json across runs, so an omitted pin inherits whatever the previous
        # arm left behind and both arms end up measuring the same thing.
        _k, _v = _spec.split("=", 1)
        # ⛔ BOOLEANS FLIP THEMSELVES; ANYTHING ELSE MUST BE NAMED. run_suite grew --pin-base
        # for exactly this and this harness did not, so a numeric A/B here would have set the
        # control arm to the string "true" and pinned a number to nonsense -- silently, because
        # the verifier only checks that what was asked for is what came back.
        _low = _v.strip().lower()
        if _low in ("true", "false"):
            _base = "false" if _low == "true" else "true"
        elif _k in _PIN_BASES:
            _base = _PIN_BASES[_k]
        else:
            raise SystemExit(f"--pin-alt {_k}={_v} is not a boolean; give the other arm with "
                             f"--pin-base {_k}=<baseline>")
        py4j("chatcmd", c=f";settings {_k} {_base}")
        time.sleep(0.3)
        print(f"  PIN {_k}={_base}")
        _got = py4j("readflag", n=_k)
        for _try in range(6):
            if str(_got.get("value")).lower() == _base.lower():
                break
            time.sleep(1.0 + 0.5 * _try)
            py4j("chatcmd", c=f";settings {_k} {_base}")
            time.sleep(0.4)
            _got = py4j("readflag", n=_k)
            print(f"  CONTROL PIN RETRY {_try + 1} {_k}={_got.get('value')}")
        print(f"  PIN VERIFIED {_k}={_got.get('value')}")
        if str(_got.get("value")).lower() != _base.lower():
            raise StandDown(f"control pin {_k}={_base} did not land after 6 retries "
                            f"(reads {_got.get('value')})")
    # ⛔ ZERO THE COUNTERS PER RUN, or an A/B reads the previous arm's numbers.
    # run_suite resets between courses; this harness never did, so across a --repeat sweep the
    # tungsten counters carried over and the arms could not be told apart. Caught on the fall-guard
    # A/B: the CONTROL arm, with the guard explicitly off, printed fallRetry=0/1374 -- 1374 moves
    # rejected by a guard that was not running. dmgTaken looked sane only because DamageWatch has
    # its own per-run reset; everything without one was cross-contaminated.
    # Placed after the pins so it also clears anything the pin commands themselves touched.
    #
    # ⛔ AND FOR A LONG TIME THIS CALL DID NOTHING AT ALL. The op above mapped to resetValues(),
    # which rewrites three entries of the server dictionary and zeroes no counter; the method that
    # clears them is resetRunCounters(), and only run_suite.py ever called it. So the harness
    # believed it reset per run, the comment above describes a fix that was never in force, and
    # every playthrough counter -- dbTargets among them -- was a total since the client launched.
    # That is not a small error: an arrival rate computed from those captures was quoted as a
    # per-run figure and had to be retracted. The op now calls both.
    try:
        py4j("resetstats")
    except Exception as _e:                       # noqa: BLE001 -- never fail a run over an instrument
        print(f"  (counter reset unavailable: {str(_e)[:80]})")
    st = py4j("swapstate")
    print("  shipped pathing flags:", st)
    if not st.get("tungstenPrimary"):
        print("FAIL: tungsten is not the default pathfinder - the bot would run on the old engine")
        sys.exit(2)
    # --swap runs the OLD bench behaviour (setTungstenPathing turns on four flags at once,
    # smartMoves among them). Kept as a CONTROL: when a run on shipped defaults fails, this says
    # whether the difference is the flags or something else that changed.
    if "--swap" in sys.argv:
        print("  CONTROL RUN: setTungstenPathing(True) ->", py4j("swap", on=True))
    print("  walker debug:", py4j("wdbg", on=True))
    # A COUNTER IS ONLY A MEASUREMENT IF YOU KNOW ITS ZERO. Without this every pd*/mq* number
    # below is a container-lifetime sum printed as if it described this run -- two consecutive
    # runs both reported pdNoVec=238, which is what gave it away. run_suite.py has always done
    # this; the smoke did not.
    print("  zero counters:", py4j("zero"))
    _recording = any(a == "--record" for a in sys.argv)
    if _recording:
        # The old MINUTES*60+8 deadline cut off a still-active gamer during
        # slow final polls/diagnostics. Capture before activation and retain it
        # until the confirmed end; the owner finalizes it on exceptional exits.
        rec_start(None)
        print("GAMER_CAPTURE_START", json.dumps({"epochMs": int(time.time()*1000)}))
    inv0 = py4j("inv"); print("  start inv:", inv0)
    if FROM_CP and RAW_RESUME and not inv0.get("nonEmpty"):
        raise StandDown("the bot has nothing on it: it died between the restore and the orders")
    # The initial join can fall inside a rounded look-back window. Start
    # after the inventory read, immediately before dispatching the task.
    log_since = datetime.now(timezone.utc).isoformat()
    if FROM_CP and RAW_RESUME:
        grcon("tick unfreeze")
    py4j("cmd", c="@gamer")

    # WHAT THE RUN ACHIEVED, NOT JUST HOW MUCH IT CARRIED.
    # "items gained" cannot tell progress from thrashing: a run that mines 17 cobblestone and
    # one that crafts a stone pickaxe read the same. A playthrough is a LADDER, so name the
    # rungs and report which were reached. This is the measurable form of "@gamer beats the
    # game" — without it the acceptance criterion is one boolean at the very end.
    # THE FIRST CRAFT IS ITS OWN RUNG, AND "wood" MUST NOT SWALLOW IT.
    # "wood" used to accept planks, so a bot that had CRAFTED planks scored the same as one that
    # had merely chopped a log -- and the next rung asked for a crafting_table, an item not needed
    # yet. Between "can chop" and "built a table" lay the whole of "can craft", invisible: measured
    # a run ending with sticks and planks in the pack while the bench reported no crafting at all.
    LADDER = [("wood", ("log",)), ("first craft", ("planks", "stick")),
              ("crafting", ("crafting_table",)),
              ("wood tools", ("wooden_pickaxe", "wooden_axe", "wooden_sword")),
              ("stone tools", ("stone_pickaxe", "stone_axe", "stone_sword")),
              ("furnace", ("furnace",)), ("coal", ("coal", "torch")),
              ("iron ore", ("raw_iron", "iron_ore")), ("iron", ("iron_ingot",)),
              ("iron tools", ("iron_pickaxe", "iron_sword")),
              ("food", ("bread", "cooked_", "apple", "carrot", "berries")),
              ("bucket", ("bucket",)), ("nether", ("obsidian", "flint_and_steel")),
              ("blaze", ("blaze_rod", "blaze_powder")), ("ender", ("ender_pearl", "ender_eye"))]
    # Take the baseline before periodic saves can evict or replace it.
    # Saved statistics are cumulative, including deaths on earlier runs.
    _baseline = None
    if FROM_CP:
        try:
            _baseline = saved_progress(_cp.ROOT / FROM_CP, BOT)
        except Exception as error:  # noqa: BLE001 - supplementary evidence only
            print(f"  saved baseline unavailable: {str(error)[:120]}")
    reached = {}
    # A RUNG YOU SPAWNED WITH IS NOT A RUNG YOU CLIMBED.
    # The gamer world is not wiped between runs, so the bot can start already holding gear it
    # earned in an earlier run. Measured: a run reported "iron tools at 21.2s" with items gained
    # 0 and reported PASS — it had simply been handed the previous run's pickaxe. Rungs already
    # satisfied by the STARTING inventory are recorded and then excluded, so the bar is what this
    # run actually achieved.
    preexisting = {rung for rung, needles in LADDER
                   if any(any(nd in i for nd in needles) for i in (inv0.get("ids") or []))}
    if preexisting:
        print("  already held at start (cannot count):", ", ".join(sorted(preexisting)))
    ctx_last_chain = [None]
    prev_stats = {}
    positions = PositionSamples()
    ladder_dumped, last_rung_at = False, time.time()
    froze = [0, False]   # consecutive frozen polls, and whether this run already dumped

    # MARK WHERE THE RUN STARTS IN THE SERVER LOG.
    # Deaths were being read from a --tail window WIDER than the run, so a run whose counters were
    # all zero still reported "6 deaths, 4 falls" -- deaths from some earlier run entirely. Counters
    # and deaths were measuring different spans of time and being compared as if they were not.
    # A SLIDING WINDOW IS NOT A BOOKMARK, AND THIS ONE ERASED EVERY DEATH.
    # This used to record len(docker logs --tail 2000) and later slice all_lines[log_mark:].
    # --tail returns the LAST 2000 lines, so the window SLIDES: by the end of a busy run the mark
    # points past the end and the slice is empty. The result is a death count of zero -- reported
    # exactly when the server was busiest, which is when the bot is dying.
    # Measured: a twenty-minute run printed "deaths this run: 0" while the server log held
    #     tester1 was slain by Zombie   x6 in seven minutes
    # and the bot's inventory went 10 items to 0 with its position back at world spawn. Every
    # conclusion drawn about that run -- "the ladder stops after wood tools" -- was drawn without
    # knowing the bot had been killed six times.
    # Mark the TIME instead; docker logs --since is not affected by how much the server says.
    phase("watch"); print(f"[4] watching {MINUTES} min for progress...")
    t0=time.time(); best_items=inv0.get("items",0); moved=set(); last_pos=None; responsive=0; busy_cnt=0
    # A CLIENT THAT LEFT THE GAME IS NOT A RUN (2026-10-26): the client crashed at t=448 s of a
    # 30-minute run (NPE in InventorySubTracker), sat offline for 25 minutes, and the verdict still
    # read PASS on the rung it had reached before the crash. Count consecutive offline polls.
    offline_run=0; offline_max=0; _client_gone=False
    fps_samples = []
    _cp_last = time.time(); _cp_prefix = time.strftime("cp%m%d-%H%M") + LANE; _cp_series = []

    def _save_alive(name, note=""):
        # A respawn between the poll and the copy must never replace a
        # rung or push the last two live checkpoints out of the series.
        # Long diagnostic runs can still save after an observed death.
        deaths = _baseline["deaths"] if _baseline is not None and not _lava_died[0] else None
        return cp_save(name, note, expected_deaths=deaths)

    def _save_series(note):
        name = f"{_cp_prefix}-t{int(time.time() - t0)}"
        try:
            return save_in_series(_cp_series, CP_KEEP, name, note, save=_save_alive, drop=_cp.drop)
        except Exception as exc:
            print(f"  checkpoint failed: {str(exc)[:120]}")
            return False

    _lava_last = [None]
    _dumped = [0.0]
    _lava_died = [False]
    # THE SERVER COUNTS DEATHS; THE CLIENT ONLY SOMETIMES DOES (2026-09-28). WorldSurvivalChain
    # counts a death on a tick that sees health 0, and the chains do not tick on the death screen:
    # bedfix1 died to a zombie with deaths unchanged, so no LAVA/DEATH line and no pinned save.
    grcon("scoreboard objectives add ucDeaths deathCount")

    _deaths = DeathCounters()

    def _server_deaths():
        return grcon(f"scoreboard players get {BOT} ucDeaths")

    # The baseline is taken NOW, not at the first poll: a death in the first twenty seconds (a
    # resumed bot next to a cave-spider spawner, 2026-09-29) otherwise became the baseline itself.
    try:
        _lv0 = py4j("lava")
        _deaths.observe(_lv0.get("deaths"), _server_deaths())
        _lava_last[0] = _lv0.get("entries")
    except Exception:
        pass
    # Raw playthroughs keep the original hazards on both sides of the portal.
    # Only the assisted training checkpoint gets a protected entry.
    # ⛔ AN ENTRY IS A TRANSITION, NOT A LEVEL. This used to fire on the first poll that read NETHER,
    # so a run started `--from nether-fresh` re-saved nether-fresh over itself a minute in -- with the
    # bot wherever it happened to be by then. Measured 2026-09-21: the "clean nether entry" checkpoint
    # had drifted to a bot standing in a 1x1 netherrack hole, every later resume began enclosed, and
    # the runs measured that hole instead of the nether stage. Capture only on overworld -> nether.
    try:
        _initial_dimension = str((py4j("gs").get("self") or {}).get("dimension") or "").upper()
    except Exception:
        _initial_dimension = ""
    # A missing initial snapshot is not evidence of an Overworld start.
    # rung-ender lost its first snapshot and overwrote nether-fresh mid-tunnel.
    entry = NetherEntry.from_checkpoint(_cp_meta if FROM_CP else None)
    entry.observe(_initial_dimension)
    _objectives_seen = ObjectiveSnapshots(inv0, _initial_dimension)
    if entry.seen_nether:
        print("  run starts in the nether -- preserving the entry checkpoint")
    _load, _overloaded = loadgate.Overload(), ""
    while time.time()-t0 < MINUTES*60:
        time.sleep(20)
        try:
            gs = py4j("gs")
            sampled_at = time.time() - t0  # Before copying any checkpoints.
            inv=py4j("inv"); ht=py4j("hasTask")
            # Keep raw and assisted entries separate even after a return trip.
            if not entry.seen_nether:
                _dim = str((gs.get("self") or {}).get("dimension") or "")
                if entry.observe(_dim):
                    try:
                        save_nether_entry(raw=RAW_RESUME, bot=BOT, run=RUN_SEQ[0],
                                          command=grcon, save=cp_save)
                    except Exception as _ne:            # noqa: BLE001
                        print(f"  Nether entry checkpoint failed: {str(_ne)[:120]}")
            # WHAT IS IT DOING WHEN IT FAILS? Asking after the run is useless — the task
            # chain reads "No tasks" the moment @gamer ends, which is what my first attempt
            # measured. Sample it WHILE the run is alive, and only when it changes, so the
            # log shows the sequence of intents rather than one line repeated forty times.
            okc, tc, tcj = True, None, {}
            try:
                tcj = py4j("task"); tc = tcj.get("chain")
            except Exception:
                okc = False
            if okc and tc and tc != ctx_last_chain[0]:
                ctx_last_chain[0] = tc
                print(f"  TASK {tc}")
                # IS THE TARGET REALLY THERE? The bot was seen walking hundreds of blocks toward
                # a "wool" cell at y=-50. Ask the CLIENT what is actually at the cell it picked,
                # because the scanner that picked it is the client's.
                m = re.search(r"Destroy block at (-?\d+),\s*(-?\d+),\s*(-?\d+)", tc)
                if m:
                    bx, by, bz = (int(g) for g in m.groups())
                    try:
                        print(f"  TARGET ({bx},{by},{bz}) is",
                              py4j("blk", x=bx, y=by, z=bz).get("b"))
                    except Exception as e:
                        print(f"  target probe failed: {str(e)[:80]}")
            if okc and tcj.get("runner"):
                print(f"  RUNNER {tcj.get('runner')}")
            _rung_saved = False
            _new_rungs = []
            for rung, needles in LADDER:
                if rung in reached or rung in preexisting: continue
                if any(any(nd in i for nd in needles) for i in inv.get("ids") or []):
                    reached[rung] = round(time.time()-t0, 1)
                    print(f"  RUNG '{rung}' at {reached[rung]}s")
                    _new_rungs.append(rung)
            _order = [r for r, _ in LADDER]
            # firmA: crafting a replacement table at 442 s was correctly
            # excluded from saves but still counted as progress after a
            # 452.7 s stall. Use the same filter for saves, stalls and verdict.
            advances = ladder_advances(_order, preexisting, _new_rungs)
            _behind = [r for r in _new_rungs if r not in advances]
            if _behind:
                print(f"  behind the starting rungs ({', '.join(_behind)})")
            _new_rungs = advances
            if _new_rungs:
                last_rung_at = time.time()
            if _new_rungs and _lava_died[0]:
                # A rung climbed again after a death is a respawn with an empty inventory, not an
                # entry point for the stage. Measured 2026-09-25: a nether death at 39 min re-climbed
                # crafting/wood tools/iron/iron tools and overwrote the clean rung-iron-tools and
                # rung-wood-tools with a bare respawn on a mountain.
                print(f"  rung checkpoint skipped: the run has died ({', '.join(_new_rungs)})")
            elif _new_rungs:
                # One freeze per poll, named after the last rung reached in it: an entry point for
                # the next stage that is never older than the newest run to get this far.
                _rn = "rung-" + re.sub(r"[^a-z0-9]+", "-", _new_rungs[-1].lower()).strip("-")
                try:
                    _rung_saved = _save_alive(_rn, note=f"rung {', '.join(_new_rungs)} at {int(time.time() - t0)}s, run {RUN_SEQ[0]}")
                except Exception as _re:              # noqa: BLE001
                    print(f"  rung checkpoint failed: {str(_re)[:120]}")
            # EVERY LAVA ENTRY AND DEATH, WITH ITS SNAPSHOT, AS IT HAPPENS (2026-09-25). The client's
            # counters are gone by the end of a run, and a death chased through video and server
            # logs for an hour had its whole route geometry sitting in lavaEntryStats all along.
            _life_observed = False
            try:
                _lv = py4j("lava")
                _death = _deaths.observe(_lv.get("deaths"), _server_deaths())
                _life_observed = _deaths.server_observed
                _sig = _lv.get("entries")
                if _death or _sig != _lava_last[0]:
                    if _death:
                        _lava_died[0] = True
                        # ⛔ KEEP THE CHECKPOINTS BEFORE A DEATH (2026-09-28). The periodic series
                        # rotates (CP_KEEP), so by the end of a 90-minute run the save from before a
                        # death at minute 30 was gone and the nearest entry point was 17 minutes
                        # earlier (full47). Pin the last two: out of the rotation, renamed death-*.
                        for _pin in _cp_series[-2:]:
                            try:
                                _dst = _pin.replace("cp", f"death{int(time.time() - t0)}-", 1)
                                os.rename(os.path.join(_cp.ROOT, _pin), os.path.join(_cp.ROOT, _dst))
                                _cp_series.remove(_pin)
                                print(f"  [checkpoint] pinned {_pin} -> {_dst} (before a death)")
                            except Exception as _pe:
                                print(f"  [checkpoint] pin failed: {str(_pe)[:100]}")
                    if _lava_last[0] is not None:
                        print(f"  LAVA/DEATH t={int(time.time()-t0)}s entries={_lv.get('entries')} deaths={_lv.get('deaths')}"
                              f" | driver={_lv.get('driver')[:200]} | takeoff={_lv.get('takeoff')[:300]}"
                              f" | deathTakeoff={_lv.get('deathTakeoff')[:400]}"
                              f" | at={_lv.get('pos')} prev1={_lv.get('prev1')} task={_lv.get('task')[:160]}"
                              f" | breaks={_lv.get('brk')[:200]}")
                    _lava_last[0] = _sig
            except Exception as _le:
                # Said once: a silent failure here turned death detection off for a whole run
                # (full52, a str + int in the signature) and nobody could tell.
                if not getattr(_server_deaths, "warned", False):
                    _server_deaths.warned = True
                    print(f"  [death watch] broken: {type(_le).__name__}: {str(_le)[:120]}")
            responsive+=1
            # HOW FAST WAS THE CLIENT WHILE IT TRIED? The nav suite has asked this since the day a
            # starved host was read as a code regression; this bench never has, so its verdicts
            # during a loaded hour looked exactly like the bot failing. Measured on this machine:
            # another project's containers at 250%+, the client at 10 fps, and four sweeps in a row
            # reporting "nothing reached" against 3/3 from the last quiet sample.
            try:
                fps_samples.append(float(py4j("perf").get("p", {}).get("fps") or 0))
            except Exception:
                pass
            pos=gs.get("self",{}).get("pos"); hp=gs.get("self",{}).get("hp")
            if CP_OBJECTIVES and _objectives_seen.capture(
                    inv, alive=_life_observed and not _lava_died[0] and bool(pos)
                    and isinstance(hp, (int, float)) and hp > 0,
                    dimension=(gs.get("self") or {}).get("dimension"),
                    rung_saved=bool(_rung_saved), save=_save_series):
                _cp_last = time.time()
            if ht.get("busy"): busy_cnt+=1
            if pos: moved.add(pos)
            best_items=max(best_items, inv.get("items",0))
            # DELTAS, NOT TOTALS. Over a whole run the counters smear two and a half idle
            # minutes across eight working ones; per poll they show what goes quiet WITH the bot.
            dl = ""
            try:
                st = py4j("stats").get("s") or ""
                cur = {}
                for tok in st.split():
                    if "=" in tok:
                        k, v = tok.split("=", 1)
                        if v.lstrip("-").isdigit():
                            cur[k] = int(v)
                keys = ["pdEnter", "mqStarted", "mqSteps", "dbTick", "rayMiss", "leafCleared"]
                dl = " d:" + ",".join(f"{k[:7]}+{cur.get(k,0)-prev_stats.get(k,0)}" for k in keys)
                prev_stats.clear()
                prev_stats.update(cur)
            except Exception:
                pass
            # A STALL IS AN UNCHANGED POSITION, NOT A ZEROED COUNTER.
            # The first watcher only knew "every delta zero" and walked straight past the state
            # that replaced it: the movement queue taking 110 steps a poll while the bot does not
            # shift a single block. Position is the honest signal, whatever the counters say.
            positions.observe(sampled_at, (gs.get("self") or {}).get("dimension"),
                              pos if gs.get("inGame") else None)
            # ⛔ AND A LADDER THAT STOPS CLIMBING IS A STALL TOO, EVEN WHILE THE BOT WALKS.
            #
            # The trigger below is an unchanged POSITION. That catches a navigation stall and cannot
            # catch the playthrough's other wall at all: a crafting stall does not stand still --
            # the bot walks to the table, back to a tree, round again, moving the whole time while
            # the ladder goes nowhere. Which is why every capture on disk is a navigation stall, and
            # why the crafting wall, the one that ends most runs, has never produced evidence of its
            # own. Measured tonight: a nine-minute run reached first craft@22.1s and nothing after,
            # and wrote no capture, because the bot never stopped moving.
            #
            # ⛔ AND `and reached` HERE WOULD EXEMPT THE WORST RUN OF ALL. Written that way first, it
            # could only fire once a rung existed, so a run that climbed NOTHING -- the failure most
            # worth capturing -- was the one case it could not catch. last_rung_at starts at run start,
            # so the clock runs from the beginning whether or not a rung ever lands.
            if not ladder_dumped and (time.time() - last_rung_at) > LADDER_STALL_S:
                ladder_dumped = True
                last = sorted(reached, key=reached.get)[-1] if reached else "-"
                print(f"  LADDER STALLED: no new rung for {LADDER_STALL_S}s (last: {last})")
                write_stall_evidence(
                    f"LADDER STALLED: no new rung for {LADDER_STALL_S}s; last rung {last}",
                    tag="_ladder")
            # Preserve the old threshold of three repeats after the first sample.
            if positions.samples == 4:
                print(f"  STALLED: position unchanged for 3 polls at {pos}")
                write_stall_evidence("position stalled at %s" % pos)

            # A FROZEN CLIENT MUST BE DUMPED WHILE IT IS STILL FROZEN.
            # Measured signature, run 1 of the sweep after the constructor-NPE fix: inGame=False,
            # hp=None, and EVERY counter delta zero for 222 seconds straight -- while py4j kept
            # answering. That is the main thread blocked with the bridge thread alive, and it is
            # the freeze the BlockOptionalMeta bounded wait was supposed to have removed.
            # Reading the log afterwards is useless: by the end of the sweep the client has
            # restarted (the deltas go NEGATIVE as the counters reset) and the stack is gone.
            # So take the dump HERE, on the poll that sees it, and keep the first one per run --
            # the first is the one that caught the block, later ones only catch the aftermath.
            frozen = (not gs.get("inGame")) and dl and all(
                tok.endswith("+0") for tok in dl.replace(" d:", "").split(","))
            if frozen:
                froze[0] += 1
                if froze[0] == 2 and not froze[1]:
                    froze[1] = True
                    try:
                        # NAME THE THREAD, OR THE DUMP IS ALL POOL WORKERS.
                        # The unfiltered dump is truncated at 4000 chars and the JVM hands the
                        # threads over in no useful order: the first capture spent all of it on
                        # netty and ForkJoin workers parked in the usual places and never reached
                        # the one thread that matters. The client ticks on "Render thread".
                        d = py4j("tdump", f="Render,PathFinder,Tungsten,Baritone")["d"] or ""
                        if len(d) < 40:
                            d = py4j("tdump", f="")["d"] or ""
                        fn = os.path.join(FREEZE_DIR, "freeze_run%d.txt" % RUN_SEQ[0])
                        io.open(fn, "w", encoding="utf-8").write(d)
                        print(f"  FROZEN: no world and every counter still -> thread dump in {fn}")
                    except Exception as e:
                        print(f"  FROZEN: thread dump failed: {str(e)[:60]}")
            else:
                froze[0] = 0
            # HUNGER AND FOOD ON EVERY LINE: a nether death at 2 hearts (2026-09-24) turned out to be
            # a bot that had run out of food and kept fighting; the log could not show it.
            _me = gs.get('self') or {}
            _fd = ",".join(f"{k}:{v}" for k, v in (inv.get('food') or {}).items()) or "-"
            _objectives = inv.get("objectives")
            _held = "?" if _objectives is None else (
                ",".join(f"{k}:{v}" for k, v in _objectives.items()) or "-")
            if gs.get('inGame') is False:
                offline_run += 1; offline_max = max(offline_max, offline_run)
            else:
                offline_run = 0
            print(f"  t={int(time.time()-t0)}s inGame={gs.get('inGame')} hp={hp} food={_me.get('food')}/{_me.get('saturation')} eat={_fd} pos={pos} items={inv.get('items')} held={_held} busy={ht.get('busy')}{dl}")
        except Exception as e:
            positions.observe(0, None, None)
            print(f"  poll error (client may be busy): {str(e)[:80]}")
            # A crashed client takes its container with it. The first run from an empty inventory polled a
            # stopped one for 24 minutes and kept saving the same spot (2026-12-27).
            if "is not running" in str(e):
                _client_gone = True
            # A frozen client leaves no crash report: on 2026-12-22 the render thread went silent for
            # 50 s and the process ended with status 0. SIGQUIT makes the JVM print every thread's
            # stack to its log and go on running.
            if time.time() - _dumped[0] > 300:
                _dumped[0] = time.time()
                sh(["docker", "exec", CLIENT, "sh", "-c",
                    "for c in /proc/[0-9]*/comm; do [ \"$(cat $c 2>/dev/null)\" = java ] && "
                    "kill -QUIT $(echo $c | cut -d/ -f3); done; true"], 20)
                print(f"  thread dump requested: docker logs --since 1m {CLIENT}")
        # Finish this poll, including the death evidence and save pins.
        # The normal logout, end snapshot and failed verdict still run.
        # The verdict is already FAIL at three offline polls, and a reconnect takes seconds. The
        # post16 run watched a title screen for an hour (2026-12-23).
        if _client_gone:
            print(f"  window ended: CLIENT CRASHED, container {CLIENT} is not running (docker logs {CLIENT})")
            break
        if offline_run >= OFFLINE_POLLS_END:
            print(f"  window ended: the client has been out of the game for {offline_run} polls")
            break
        if STOP_ON_DEATH and _lava_died[0]:
            print("  window ended after a confirmed death (--stop-on-death)")
            break
        # The PC is shared. A saturated one stutters for its owner and gives 2 to 4 fps here, which
        # measures nothing, so give it back; the end save below is the place to resume from.
        _overloaded = _load.poll()
        if _overloaded:
            print(f"  window ended: the PC is overloaded ({_overloaded})")
            break
        # Check for death before copying the next periodic save. The
        # objective capture above already resets this clock on success.
        if CP_EVERY and time.time() - _cp_last >= CP_EVERY * 60:
            _save_series(f"periodic, {int((time.time() - t0) / 60)} min into run {RUN_SEQ[0]}")
            _cp_last = time.time()
    # Leave the world before stopping defence: the server continues ticking
    # through diagnostics and checkpoint copying, including drowning damage.
    _ending = py4j("end-observation", t=45)
    if _ending.get("inGame") is not False or not _ending.get("runner", "").startswith("active=false"):
        raise RuntimeError(f"gamer logout/stop not confirmed: {_ending}")
    print("GAMER_WINDOW_END", json.dumps({key: _ending[key]
                                         for key in ("epochMs", "runner", "inGame")}))
    # WHAT DID IT ACTUALLY END UP HOLDING? "Ten items gathered" and "no materials to craft"
    # are only contradictory if those ten are logs. Print the list rather than assume.
    # DID IT DIE, AND TO WHAT? A run that ends with an empty pack has usually lost it on death,
    # and the server says so in plain words ("tester1 was blown up by Creeper"). Counting that is
    # the difference between "crafting is flaky" and "the bot keeps dying with its progress".
    # THE BENCH'S OWN /kill IS NOT A DEATH. It produces the sourceless "tester1 was killed",
    # and counting it put the figure at twenty-two a run when sixty-one of some eighty-nine log
    # entries were simply the reset. Drop it, and report the rest BY CAUSE -- because the split
    # is the finding: falls outnumber any single mob, and a fall is a movement failure.
    server_log = sh(["docker", "logs", "--since", log_since, GSERVER])
    all_lines = server_log.stdout.splitlines()
    # ⛔ VANILLA HAS MORE DEATH WORDS THAN "was/died/fell". "tried to swim in lava", "drowned",
    # "froze to death", "burned to death", "hit the ground too hard"... were all invisible here, so
    # three runs on 2026-09-24 printed "deaths this run: 0" over a lava death and a freeze.
    _DEATH_WORDS = (" was ", " died", " fell ", " tried to swim", " drowned", " froze ",
                    " burned", " starved", " suffocated", " hit the ground", " experienced kinetic",
                    " went up in flames", " walked into", " blew up", " discovered the floor",
                    " withered", " went off with a bang", " left the confines")
    raw = [ln for ln in all_lines
           if BOT + " " in ln and "[Server thread/INFO]" in ln and any(w in ln for w in _DEATH_WORDS)
           and " joined" not in ln and " left the game" not in ln]
    deaths = [ln for ln in raw if "was killed" not in ln or " by " in ln]
    causes = {}
    for ln in deaths:
        i = ln.find(BOT)
        key = ln[i + len(BOT):].strip()[:44]
        causes[key] = causes.get(key, 0) + 1
    print(f"  deaths this run: {len(deaths)} (bench /kill excluded: {len(raw) - len(deaths)})")
    for k, v in sorted(causes.items(), key=lambda kv: -kv[1])[:5]:
        print(f"    {v}x {k}")
    # A DIAGNOSTIC MUST NOT THROW AWAY THE RUN IT IS DESCRIBING.
    # These three calls are for the reader; the verdict does not depend on any of them. They ran
    # bare, and py4j() raises on a non-zero docker exec, so a client that was momentarily busy at
    # the end discarded a COMPLETED ten-minute run with "RuntimeError: inv:" and no ladder line at
    # all. Report what answers and say plainly what did not.
    for _label, _readout in _ending["readouts"].items():
        if "error" in _readout:
            print(f"  {_label}: unavailable ({_readout['error'][:70]})")
        else:
            print(f"  {_label}:", _readout["value"])

    gained = best_items - inv0.get("items",0)
    distinct_pos = len(moved)
    if _recording:
        # Stop before the verdict is printed, so a run that stands down still leaves a clip --
        # a failed playthrough is the one worth watching.
        rec_stop(str(pathlib.Path(__file__).parent / 'artifacts' /
                     f'gamer_run{RUN_SEQ[0]}{LANE}.mp4'))
    if server_log.returncode != 0:
        raise StandDown("server log unavailable for the observation window")
    if watchdog_crashed(all_lines):
        # Keep the recording and pre-crash checkpoints. A restarted server
        # can already be answering RCON by the time the run ends.
        raise StandDown("server watchdog terminated the world during observation")
    if rejoined_during_run(all_lines, BOT):
        # shelterR reconnected during a 55 s periodic save. No poll saw the
        # menu, but TrackerManager had already cleared the portal positions.
        # Keep the pre-disconnect checkpoint and do not replace the end save.
        raise StandDown("client rejoined during observation, preserving the previous end save")
    if SAVE_END:
        # THE END OF A RUN IS WHERE THE NEXT TEST STARTS. Frozen after the recording stops so the
        # clip ends with the run, not with a minute of the copy.
        try:
            _saved_end = cp_save(SAVE_END, note=f"end of run {RUN_SEQ[0]} ({MINUTES:g} min), ladder: "
                     + (", ".join(f"{k}@{v}s" for k, v in reached.items()) if reached else "nothing"),
                    portals=_ending["portals"], exploration=_ending.get("exploration"),
                    fortress=_ending.get("fortress") or "")
        except Exception as _ce:                      # noqa: BLE001
            print(f"  end checkpoint failed: {str(_ce)[:120]}")
        else:
            # A disk guard can skip this save and leave an old one at the
            # destination. Only compare after a confirmed replacement.
            if _saved_end and _baseline is not None:
                try:
                    final_state = saved_progress(_cp.ROOT / SAVE_END, BOT)
                    print("  save changes:", json.dumps(saved_change(_baseline, final_state)))
                except Exception as error:  # noqa: BLE001 - keep the measured run
                    print(f"  save comparison unavailable: {str(error)[:120]}")
    print("\n=== RESULTS ===")
    end_inv = _ending["readouts"].get("end inv", {}).get("value")
    print("  objective counts (inventory only):", objective_delta(inv0, end_inv))
    print("  " + positions.report())
    print(f"  responsive polls: {responsive}, busy polls: {busy_cnt}, distinct positions: {distinct_pos}, items gained: {gained}")
    if reached:
        print("  ladder: " + ", ".join(f"{k}@{v}s" for k, v in reached.items()))
    else:
        print("  ladder: nothing reached")
    # PROGRESS IS A RUNG, NOT A WIGGLE.
    # The old bar was "gained an item OR stood in 3 different places", and `distinct_pos >= 3`
    # is met by a bot that shuffles. It passed a run measured at THREE positions, ZERO items and
    # NOT ONE rung of the ladder — a green light that meant nothing, which is the same defect
    # class as the bench checks repaired earlier today. A playthrough is a ladder: clearing no
    # rung in a whole window is not progress, whatever the bot's feet did.
    # AND NOT "ANY ITEM" EITHER. That escape hatch was still in the bar one commit ago, and a
    # run passed on a single picked-up AZALEA — measured, item id minecraft:azalea, ten minutes,
    # no rung. A flower is not progress toward beating the game. The bar is a RUNG.
    # A BAR THAT ANY RUNG SATISFIES CANNOT SHOW THE NEXT ONE.
    # With wood solved, every run passes on wood alone and progress on crafting is invisible.
    # --rung NAME demands that specific rung, so work on rung two can be measured at all.
    want = None
    if "--rung" in sys.argv:
        want = sys.argv[sys.argv.index("--rung") + 1]
    # A LADDER IS CLIMBED PAST, NOT ONLY LANDED ON.
    # Rungs are detected by what is HELD, and holding is temporary: a run that chopped a log and
    # spent it on planks, a table and tools no longer holds a log. Measured on this bench --
    # "first craft 21.8s, crafting 65.8s, wood tools 65.8s, STONE TOOLS 88.1s" reported as
    # "required rung 'wood': NOT reached", FAIL. That is a false red on the best run of the sweep,
    # and it is the same family as the false greens already removed: a bar that cannot answer the
    # question it is asked. Reaching anything DEEPER than the required rung is passing it.
    order = [name for name, _ in LADDER]
    credit = ladder_credit(order, preexisting, reached, want)
    satisfied = credit is not None
    if reached and not want and not satisfied:
        print("  no new stage beyond the starting kit")
    # A respawn can climb the early rungs again after losing the original pack.
    # Published056 native pair6 did exactly that after a Drowned trident death,
    # reporting PASS on crafting/wood tools while the outer safety gate failed.
    # Keep both server-log causes and the existing independent death watch;
    # progress after a survival failure cannot satisfy this run's verdict.
    died = bool(deaths) or _lava_died[0]
    left_game = offline_max >= 3
    ok = not died and not left_game and responsive>=3 and busy_cnt>=2 and satisfied
    if left_game:
        print(f"  client left the game: {offline_max} consecutive offline polls; the run cannot PASS")
    if died:
        print("  survival failed: the run died; ladder progress cannot count as PASS")
    if want:
        how = ("reached" if want in reached else
               ("passed (got as far as '%s')" % credit) if satisfied else "NOT reached")
        print(f"  required rung '{want}':", how)
    # A STARVED CLIENT DID NOT MEASURE THE BOT.
    # Same convention as run_suite: the run is INVALID, never PASS -- it has to be run again rather
    # than counted -- and it does not read as broken code. Only a failing run can be invalidated;
    # a run that cleared its rung on a slow machine cleared it.
    # WHY 14 AND NOT 12. The old floor admitted a band in which the bot provably cannot perform.
    # Measured tonight on a machine with 24 cores and only ~460% of them in use elsewhere: the
    # client tops out at 12 fps whatever I do -- one client instead of two, cores pinned with
    # cpuset, render distance halved -- and at 12 fps three separate runs reached NO rung in four
    # to five minutes. At 15-18 fps, the same build reaches wood in 21 to 43 seconds. nav's own
    # notes say the same from the other side: nav_slime lands on its pad above ~13 fps and misses
    # below ~10. A floor of 12 therefore called a degraded run a bot failure, which is the false
    # red this guard exists to prevent.
    # Disown a failure only when the client collapsed to well under what it managed in this same
    # world minutes earlier. 60% of the reference, with a hard floor of 6 so a broken reference
    # cannot silence everything.
    HEALTHY_FPS_MIN = max(6.0, 0.6 * fps_ref) if fps_ref else 6.0
    med_fps = None
    if fps_samples:
        ordered = sorted(fps_samples)
        med_fps = ordered[len(ordered) // 2]
    if not ok and not died and _overloaded:
        raise StandDown(f"the PC was overloaded: {_overloaded}")
    if not ok and not died and med_fps is not None and med_fps < HEALTHY_FPS_MIN:
        print(f"  client fps (median): {med_fps:.1f} over {len(fps_samples)} samples")
        raise StandDown(f"client starved: median {med_fps:.1f} fps < {HEALTHY_FPS_MIN}"
                        f" — this measured the MACHINE, not the bot")
    if med_fps is not None:
        print(f"  client fps (median): {med_fps:.1f} over {len(fps_samples)} samples")
    phase_report()
    print("  GAMER_SMOKE:", "PASS" if ok else "FAIL (or no early progress in window)")
    return ok

def main():
    """Own the gamer and recorder lifetime, including failed/terminated runs."""
    if not loadgate.wait():
        raise StandDown("the PC had no room for a run")
    try:
        return _run()
    finally:
        _pending_error = sys.exc_info()[0]
        _cleanup_errors = []
        try:
            _stopped = py4j("disconnect-confirmed", t=35)
            if _stopped.get("inGame") is not False or not _stopped.get("runner", "").startswith("active=false"):
                raise RuntimeError(f"gamer stop not confirmed: {_stopped}")
        except Exception as _error:
            _cleanup_errors.append(f"gamer stop: {_error}")
        if TSET:
            try:
                py4j("resetcfg")
            except Exception as _error:
                _cleanup_errors.append(f"tset reset: {_error}")
        if "--record" in sys.argv:
            try:
                finish_recording(CLIENT)
            except Exception as _error:
                _cleanup_errors.append(f"recorder stop: {_error}")
        if _cleanup_errors:
            print("GAMER_CLEANUP_ERRORS:", _cleanup_errors)
            if _pending_error is None:
                raise RuntimeError("gamer cleanup failed")

# ONE RUN OF THIS IS A COIN, NOT A CRITERION.
# With the start point pinned to a tenth of a block, two consecutive runs still went FAIL then
# PASS: the variance is the bot's own behaviour -- task order, which way it explores, what
# spawns -- not the setup. Over a session's runs from an empty inventory the tally was four in
# seven. So a fix "confirmed" or "refuted" by a single run is being judged at random, which
# cost real passes. The verdict is a repeated one, the way run_suite --repeat already works.
OFFLINE_POLLS_END = 6    # about two and a half minutes


class StandDown(Exception):
    """The stand, not the bot, is what failed."""

def sweep(runs, need):
    # AN INFRASTRUCTURE FAILURE IS NOT A BOT FAILURE.
    # The gamer server's container died mid-session and every run afterwards reported FAIL with
    # zeroed counters, which read exactly like a code regression -- and was believed as one for
    # a pass. That is the mirror image of the false-green bars repaired earlier: a false RED.
    # A run that cannot reach a live server is INVALID and does not count either way, the same
    # convention run_suite already uses for a starved host.
    results = []
    for i in range(runs):
        print("")
        RUN_SEQ[0] = ARM_BASE[0] + i + 1   # ARM_BASE is 0 unless init_arm_base() set it
        print(f"=========== RUN {i + 1}/{runs} ===========")
        try:
            results.append(bool(main()))
        except StandDown as e:
            # THE CLIENT WEDGES EVERY FEW RUNS, AND DISCARDING THE RUN IS NOT GOOD ENOUGH.
            # It has eaten about half the measurements today and twice produced a false
            # conclusion -- "the server is dying", then "the bot is dead" -- before the logs said
            # otherwise. Restart it and take the run again; only call it INVALID if that fails too.
            print(f"  stand down ({str(e)[:120]}) — restarting the client and retrying")
            sh(["docker", "restart", CLIENT], t=120)
            time.sleep(90)
            # The aborted attempt never reached phase_report() (only a SUCCESSFUL main() pass
            # resets PHASE_T), so its partial spans would otherwise bleed into the retry's own
            # PHASES total -- reset before trying again, not after, so the retry starts clean.
            PHASE_T["last"] = None
            PHASE_T["spans"] = []
            try:
                results.append(bool(main()))
            except StandDown as e2:
                print(f"  INVALID (stand down after restart): {str(e2)[:140]}")
                results.append(None)
        except Exception as e:                       # a broken run is a failed run, not a crash
            print(f"  run error: {str(e)[:160]}")
            results.append(False)
    invalid = sum(1 for r in results if r is None)
    if invalid:
        print(f"  {invalid} run(s) INVALID — the stand was down, not the bot. Restart with:")
        print("    docker compose -f deploy/compose.test.yml --profile gamer up -d")
    results = [r for r in results if r is not None]
    runs = len(results) or 1
    passed = sum(results)
    print("")
    print(f"=========== GAMER_SUITE: {passed}/{runs} passed, need {need} ===========")
    print("  runs:", " ".join("PASS" if r else "FAIL" for r in results))
    return passed >= need

if __name__ == "__main__":
    _holder = bench_lock.take("gamer_smoke " + " ".join(sys.argv[1:]))
    if _holder:
        print(f"  GAMER_SMOKE: INVALID — the bench is taken by {_holder}")
        sys.exit(2)
    rep = 1
    if "--repeat" in sys.argv:
        rep = int(sys.argv[sys.argv.index("--repeat") + 1])
    # Default threshold: all of one run, otherwise all but one. A playthrough bench that tolerates
    # half its runs failing is not a criterion either.
    need = rep if rep < 3 else rep - 1
    if "--need" in sys.argv:
        need = int(sys.argv[sys.argv.index("--need") + 1])
    # PERSIST ARM PARITY ACROSS PROCESSES -- see init_arm_base(). Must run before RUN_SEQ[0] is
    # set below, and before sweep()'s own loop sets it again on iteration 0: both add ARM_BASE[0]
    # on top of their existing count, so this has to be known first either way.
    init_arm_base(rep)
    RUN_SEQ[0] = ARM_BASE[0] + 1
    # EXIT 2 MEANS "ASK AGAIN LATER", NOT "THE BOT IS BROKEN".
    # sweep() already treats a stand-down as invalid; a single run used to let the exception out as
    # a traceback, which reads like a crash in the bench itself.
    # Quiet the box for the WHOLE invocation, including a --repeat sweep, and put it back
    # whatever happens -- a stand-down, a failure or a KeyboardInterrupt must not leave the
    # bench with a client missing, because run_suite needs both of them.
    # ⛔ finally DOES NOT RUN ON A PLAIN SIGTERM. Verified directly: Python's default SIGTERM
    # action terminates the process before any try/finally unwinds, so a background sweep killed
    # by session teardown -- the actual shape of every stranded-pin incident this session hit --
    # would skip restore_pinned_alts() entirely without this handler. Converting SIGTERM into a
    # SystemExit is what makes the finally below reachable at all. This still cannot save a
    # SIGKILL: nothing can, at the OS level, by any process, ever -- that gap is real and not
    # closed by anything short of an external supervisor.
    import signal as _signal
    _signal.signal(_signal.SIGTERM, lambda *_: (_ for _ in ()).throw(SystemExit(143)))
    _peers = quiet_the_box()
    try:
        if rep > 1:
            sys.exit(0 if sweep(rep, need) else 1)
        # ⛔ A STANDALONE RUN MUST PRINT THE SAME MARKER sweep() DOES, OR ITS LOG IS UNSCORABLE.
        # paired_ab.py finds run boundaries by splitting on "=== RUN N/M ===" alone -- a marker
        # sweep()'s own loop prints every iteration, unconditionally, but this path never did.
        # Discovered by tracing the workflow init_arm_base() exists FOR (one run per short
        # session, output appended into one log): with no marker at all, re.split finds zero
        # matches, the whole file becomes a SINGLE unsplit blob, and every run but the last is
        # silently invisible to the scorer -- not an error, just nothing. The total is not
        # knowable from inside one standalone call, so it is self-referential (N/N); nothing
        # downstream reads the denominator, only the run number, which this reports honestly.
        print(f"=========== RUN {RUN_SEQ[0]}/{RUN_SEQ[0]} ===========")
        sys.exit(0 if main() else 1)
    except StandDown as e:
        print(f"  GAMER_SMOKE: INVALID — {e}")
        sys.exit(2)
    finally:
        unquiet_the_box(_peers)
        restore_pinned_alts()
