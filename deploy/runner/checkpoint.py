"""World checkpoints for the survival stand: freeze a run where the trouble starts, resume there.

A sixty-minute playthrough reaches diamonds at minute thirty and its next wall at minute forty;
starting every test from an empty inventory spends thirty minutes to look at ten. A checkpoint is
LIGHT (2026-09-25; it used to be the whole 2 GB world, and 96 of them filled ~190 GB): the seed and
time (level.dat), the bot's position, inventory, armour, health and hunger (playerdata), stats,
advancements and data/. Keep small dimensions together, including the Overworld spawn and the
return portal. Large dimensions keep the player's 3x3 regions and those around known portals.
Other terrain regenerates from the seed. The folder is capped at BUDGET_GB and no save happens
with less than MIN_FREE_GB free.

    python deploy/runner/checkpoint.py save NAME [--note "..."]   # freeze the live world as NAME
    python deploy/runner/checkpoint.py restore NAME               # put NAME back and restart the server
    python deploy/runner/checkpoint.py progress NAME [NAME ...]   # saved player, stats and advancements
    python deploy/runner/checkpoint.py list                       # what is on disk, size, free disk
    python deploy/runner/checkpoint.py budget                     # trim the folder to the budget now
    python deploy/runner/gamer_smoke.py 20 --from NAME            # resume a run from it (gamer_smoke)

Checkpoints live in deploy/runner/checkpoints/NAME/ (world/ + meta.json), git-ignored. `save` does
save-off, save-all flush, docker cp, save-on --
about a minute, the bot keeps playing in memory meanwhile. `restore` kicks the bot, stops the
server, replaces /data/world, fixes the ownership (docker cp writes as root, the server runs as
the `minecraft` user), starts the server and waits for rcon; the caller reconnects the bot.
"""
import functools, json, os, pathlib, re, shutil, sys, tempfile, time
from uctest import process as subprocess
from uctest.saved_progress import offline_id, read_player, saved_progress
print = functools.partial(print, flush=True)

SERVER = os.environ.get("UC_GAMER_SERVER", "uctest-gamer-server")
BOT = os.environ.get("UC_BOT", "tester1")
ROOT = pathlib.Path(__file__).with_name("checkpoints")
WORLD_IN_CONTAINER = "/data/world"


def sh(a, to=600, check=False):
    r = subprocess.run(a, capture_output=True, text=True, timeout=to)
    if check and r.returncode != 0:
        raise RuntimeError(f"{' '.join(a[:4])}...: {r.stderr.strip()[-300:] or r.stdout.strip()[-300:]}")
    return r


def rcon(c, to=60):
    r = sh(["docker", "exec", SERVER, "rcon-cli", c], to)
    return (r.stdout or "").strip()


def server_running():
    r = sh(["docker", "inspect", "-f", "{{.State.Running}}", SERVER], 30)
    return r.stdout.strip() == "true"


def wait_rcon(timeout=900):
    # A light Nether save omits Overworld regions. Regenerating spawn on two
    # cores took over five minutes for rung-ender, before RCON could start.
    deadline = time.monotonic() + timeout
    while time.monotonic() < deadline:
        if not server_running():
            return False
        if "players" in rcon("list", 20):
            return True
        time.sleep(5)
    return False


def inventory_ids(body):
    """Read stack ids from the outer inventory list, skipping nested components."""
    # SNBT strings can contain braces or even an item description.
    tokens = r'''\bid\s*:\s*["']([\w.-]+:[\w./-]+)["']|"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|[{}]'''
    depth = 0
    for token in re.finditer(tokens, body):
        if token[0] == "{":
            depth += 1
        elif token[0] == "}":
            depth -= 1
        elif depth == 1 and token[1]:
            yield token[1]


def bot_summary():
    """What rcon can say about the bot right now (only while it is online)."""
    out = {}
    for key in ("Pos", "Health", "foodLevel", "XpLevel", "Dimension"):
        v = rcon(f"data get entity {BOT} {key}", 30)
        if v and "No entity" not in v and "has the following" in v:
            out[key] = v.split("has the following entity data:", 1)[1].strip()
    inv = rcon(f"data get entity {BOT} Inventory", 60)
    if inv and "has the following entity data:" in inv:
        body = inv.split("has the following entity data:", 1)[1]
        # count the stacks and name the item ids, enough to read a checkpoint at a glance
        ids = list(inventory_ids(body))
        out["inventory_stacks"] = len(ids)
        out["inventory_ids"] = sorted(set(ids))
    return out


# ⛔⛔ DISK HYGIENE (operator, 2026-09-25: "YOUR CHECKPOINTS TRASHED THE DISK ... 190 GIGS"). A checkpoint
# used to be the WHOLE world folder, 2.1 GB, and the periodic series pruned only within one run, so 96
# of them piled up to about 190 GB and the host disk hit 98%. Now:
#   * a checkpoint is LIGHT: level.dat (seed, time, spawn), playerdata (position, inventory, health,
#     hunger), stats, advancements, data/, small dimensions and 3x3 regions around the player
#     and known portals for larger dimensions. Other terrain regenerates from the seed.
#   * the checkpoints folder is capped at BUDGET_GB; after every save the oldest periodic ones go
#     first, then the oldest of the rest, never the PROTECTED names.
#   * no save at all when the disk has less than MIN_FREE_GB free.
BUDGET_GB = 15
MIN_FREE_GB = 40
PROTECTED = {"last", "nether-fresh", "nether-raw", "rung-ender"}
SMALL_DIM_BYTES = 200 << 20


def _dir_bytes(p):
    return sum(f.stat().st_size for f in p.rglob("*") if f.is_file())


def disk_free_gb():
    return shutil.disk_usage(str(ROOT if ROOT.exists() else ROOT.parent)).free / (1 << 30)


def enforce_budget(keep=()):
    """Delete checkpoints, oldest first (periodic cp* before the rest), until the folder fits."""
    if not ROOT.exists():
        return
    def mtime(d):
        m = d / "meta.json"
        return m.stat().st_mtime if m.exists() else d.stat().st_mtime
    dirs = [d for d in ROOT.iterdir() if d.is_dir() and not d.name.startswith((".saving-", ".previous-"))]
    total = sum(_dir_bytes(d) for d in dirs)
    victims = sorted([d for d in dirs if d.name.startswith("cp")], key=mtime) +         sorted([d for d in dirs if not d.name.startswith("cp")], key=mtime)
    for d in victims:
        if total <= BUDGET_GB << 30:
            break
        # repro-* are reproductions an investigation depends on (2026-10-22: the budget trim deleted
        # two of them mid-investigation, cp1015-1721-t599 and cp1022-0007-t821). Rename a checkpoint
        # to repro-<what> to keep it; delete it by hand when the defect is closed.
        if d.name in PROTECTED or d.name in keep or d.name.startswith("repro-"):
            continue
        b = _dir_bytes(d)
        shutil.rmtree(d, ignore_errors=True)
        total -= b
        print(f"[checkpoint] budget: dropped {d.name} ({b >> 20} MB); folder now {total >> 20} MB")


def player_summary(player):
    """Report the exact archived player in the same format as the live RCON view."""
    ids = [stack["id"] for stack in player["Inventory"] if stack]
    out = {"Pos": "[" + ", ".join(f"{x}d" for x in player["Pos"]) + "]",
           "Dimension": json.dumps(player["Dimension"]),
           "Health": f"{player['Health']:.2f}f",
           "foodLevel": str(player["foodLevel"]),
           "inventory_stacks": len(ids), "inventory_ids": sorted(set(ids))}
    for key in ("XpLevel", "Fire", "OnGround"):
        if key in player:
            out[key] = str(player[key])
    return out


def _flushed_origin(dst, filename):
    # A live RCON poll in archA reported 20 HP at Y=34. By save-all the
    # bot was burning at Y=32.83 with 12.33 HP. Choose the regions using
    # the flushed file too, including when a dimension change intervenes.
    tmp = dst / "origin.dat"
    source = f"{SERVER}:{WORLD_IN_CONTAINER}/playerdata/{filename}"
    sh(["docker", "cp", source, str(tmp)], 60, check=True)
    try:
        player = read_player(tmp)
        x, _, z = player["Pos"]
        return player["Dimension"], (x, z)
    finally:
        tmp.unlink(missing_ok=True)


def save(name, note="", extra=None, *, expected_deaths=None):
    free = disk_free_gb()
    if free < MIN_FREE_GB:
        print(f"[checkpoint] NOT saving {name}: only {free:.0f} GB free on the disk (< {MIN_FREE_GB})")
        return {}
    if (not name or name in (".", "..") or name.startswith((".saving-", ".previous-"))
            or pathlib.Path(name).name != name):
        raise ValueError(f"expected a checkpoint name, got {name!r}")
    ROOT.mkdir(parents=True, exist_ok=True)
    dst = ROOT / name
    backup = ROOT / (".previous-" + name)
    if backup.exists():
        raise FileExistsError(f"previous checkpoint needs recovery at {backup}")
    # A slow flush or a failed copy must leave the previous playable save
    # intact. Keep the replacement on the same filesystem for the rename.
    with tempfile.TemporaryDirectory(dir=ROOT, prefix=".saving-") as tmp:
        staged = pathlib.Path(tmp) / "new"
        (staged / "world").mkdir(parents=True)
        meta = _write_snapshot(staged, name, note, extra)
        if expected_deaths is not None:
            # The world keeps ticking between the last poll and save-all.
            # gravelA t765 was a respawn labelled "before a death".
            # Check the flushed stats before replacing a good checkpoint.
            current = saved_progress(staged, BOT)
            if current["deaths"] != expected_deaths or not current["health"] > 0:
                print(f"[checkpoint] skipping {name}, the starting life ended "
                      f"(deaths {expected_deaths} -> {current['deaths']}, hp {current['health']})")
                return {}
        replacing = dst.exists()
        if replacing:
            dst.rename(backup)
        try:
            staged.rename(dst)
        except OSError:
            if replacing:
                backup.rename(dst)
            raise
        if replacing:
            shutil.rmtree(backup)
    print(f"[checkpoint] saved {name}: {meta['world_bytes'] // (1 << 20)} MB in {meta['copy_seconds']} s; "
          f"bot: {meta['bot'].get('Pos', '(offline)')} hp={meta['bot'].get('Health', '?')} "
          f"stacks={meta['bot'].get('inventory_stacks', '?')} fireTicks={meta['bot'].get('Fire', '?')}")
    enforce_budget(keep=(name,))
    return meta


REGION_DIRS = ("region", "entities", "poi")
DIM_DIRS = {"minecraft:overworld": "", "minecraft:the_nether": "DIM-1/", "minecraft:the_end": "DIM1/"}


def _terrain_files(dim, xz, portals, sizes):
    """Keep routes back through a portal even when saving in the other dimension."""
    picks = set()
    for prefix in DIM_DIRS.values():
        parts = [prefix.rstrip("/")] if prefix else REGION_DIRS
        if all(part in sizes for part in parts) and sum(sizes[part] for part in parts) <= SMALL_DIM_BYTES:
            picks.update(parts)

    def nearby(prefix, x, z):
        if prefix.rstrip("/") in picks or prefix + "region" in picks:
            return
        rx, rz = int(x // 512), int(z // 512)
        for sub in REGION_DIRS:
            for dx in (-1, 0, 1):
                for dz in (-1, 0, 1):
                    picks.add(f"{prefix}{sub}/r.{rx + dx}.{rz + dz}.mca")

    if xz is not None:
        nearby(DIM_DIRS.get(dim, ""), *xz)
    for key, prefix in (("OVERWORLD", ""), ("NETHER", "DIM-1/")):
        try:
            x, _, z = map(int, str(portals.get(key, "")).split(","))
        except ValueError:
            continue
        nearby(prefix, x, z)
    return sorted(picks)


def _write_snapshot(dst, name, note, extra):
    t0 = time.time()
    meta = {"name": name, "note": note, "saved_at": time.strftime("%Y-%m-%d %H:%M:%S"),
            "seed": rcon("seed").replace("Seed: ", "").strip("[]"),
            "daytime": rcon("time query daytime"), "light": True}
    # client-side state a resumed run needs back (e.g. the last nether portals); see gamer_smoke
    meta.update(extra or {})
    filename = offline_id(BOT) + ".dat"
    W = WORLD_IN_CONTAINER
    picks = ["level.dat", "playerdata", "stats", "advancements", "data"]
    try:
        # A timed-out RCON request may already have disabled autosaving.
        if not rcon("save-off"):
            raise RuntimeError("server did not acknowledge save-off")
        if "Saved the game" not in rcon("save-all flush", 120):
            raise RuntimeError("server did not confirm the world flush")
        time.sleep(2)
        dim, xz = _flushed_origin(dst, filename)
        print(f"[checkpoint] saving {name} (light): dim={dim} pos={xz}")
        # One size query for all dimensions. The old Nether-only snapshot
        # lost the entire Overworld, including the other end of the portal.
        usage = sh(["docker", "exec", SERVER, "sh", "-c",
                    f"cd {W} && du -sb region entities poi DIM-1 DIM1 2>/dev/null"], 60)
        sizes = {}
        for line in usage.stdout.splitlines():
            fields = line.split()
            if len(fields) == 2 and fields[0].isdigit():
                sizes[fields[1]] = int(fields[0])
        picks.extend(_terrain_files(dim, xz, meta.get("portals") or {}, sizes))
        listing = " ".join(picks)
        sh(["docker", "exec", SERVER, "sh", "-c",
            f"cd {W} && tar cf /tmp/cp.tar $(for p in {listing}; do [ -e $p ] && echo $p; done)"], 600, check=True)
        sh(["docker", "cp", f"{SERVER}:/tmp/cp.tar", str(dst / "cp.tar")], 600, check=True)
        sh(["docker", "exec", SERVER, "rm", "-f", "/tmp/cp.tar"], 60)
    finally:
        # Keep the original failure visible if the server vanished during
        # the flush and also cannot acknowledge the recovery command.
        previous_error = sys.exc_info()[1]
        try:
            if not rcon("save-on"):
                raise RuntimeError("server did not acknowledge save-on after the snapshot")
        except Exception as error:
            if previous_error is None:
                raise
            print(f"[checkpoint] could not restore autosaving: {error}")
    import tarfile
    with tarfile.open(dst / "cp.tar") as tf:
        tf.extractall(dst / "world", filter="data")
    if not (dst / "world" / "level.dat").is_file() or not (dst / "world" / "playerdata").is_dir():
        raise RuntimeError("checkpoint is missing level.dat or playerdata")
    save = dst / "world" / "playerdata" / filename
    if not save.is_file():
        raise RuntimeError(f"checkpoint is missing the player file for {BOT}")
    player = read_player(save)
    x, _, z = player["Pos"]
    required = _terrain_files(player["Dimension"], (x, z), meta.get("portals") or {}, sizes)
    if not set(required).issubset(picks):
        raise RuntimeError("saved player left the selected terrain during the copy")
    meta["bot"] = player_summary(player)
    meta["bot_source"] = "playerdata"
    (dst / "cp.tar").unlink()
    size = _dir_bytes(dst / "world")
    meta["world_bytes"] = size
    meta["copy_seconds"] = round(time.time() - t0, 1)
    (dst / "meta.json").write_text(json.dumps(meta, indent=2, ensure_ascii=False), encoding="utf-8")
    return meta


def drop(name):
    """Delete a checkpoint from disk (used by the rolling periodic series)."""
    d = ROOT / name
    if d.exists():
        shutil.rmtree(d, ignore_errors=True)


def restore(name):
    src = ROOT / name / "world"
    if not src.exists():
        raise SystemExit(f"[checkpoint] no such checkpoint: {name} ({src})")
    meta = json.loads((ROOT / name / "meta.json").read_text(encoding="utf-8")) if (ROOT / name / "meta.json").exists() else {}
    print(f"[checkpoint] restoring {name} ({meta.get('saved_at', '?')}, {meta.get('note', '')})")
    image = sh(["docker", "inspect", "-f", "{{.Config.Image}}", SERVER], 30).stdout.strip()
    if server_running():
        rcon(f"kick {BOT} checkpoint restore", 30)
        rcon("save-off"); rcon("save-all flush", 120)
        sh(["docker", "stop", "-t", "60", SERVER], 120, check=True)
    # the old world goes, the copy comes in, and it is owned by the server's user again
    sh(["docker", "run", "--rm", "--volumes-from", SERVER, "--entrypoint", "sh", image,
        "-c", f"rm -rf {WORLD_IN_CONTAINER}"], 600, check=True)
    sh(["docker", "cp", str(src), f"{SERVER}:{WORLD_IN_CONTAINER}"], 1800, check=True)
    sh(["docker", "run", "--rm", "--volumes-from", SERVER, "--entrypoint", "sh", image,
        "-c", f"rm -f {WORLD_IN_CONTAINER}/data/chunks.dat; chown -R 1000:1000 {WORLD_IN_CONTAINER}"], 600, check=True)
    # chunks.dat above: forced-chunk tickets. The survival saves carried 772 of them around 0,0, left by an old
    # bench tool; loading their 2360 chunks took 95 s of every restore and they ticked through the whole run.
    sh(["docker", "start", SERVER], 60, check=True)
    if not wait_rcon():
        raise SystemExit("[checkpoint] the server did not come back after the restore")
    print(f"[checkpoint] restored {name}; seed {rcon('seed')}, {rcon('time query daytime')}")
    return meta


def list_():
    if not ROOT.exists():
        print("(no checkpoints)"); return
    for d in sorted(ROOT.iterdir()):
        m = d / "meta.json"
        meta = json.loads(m.read_text(encoding="utf-8")) if m.exists() else {}
        bot = meta.get("bot", {})
        if meta.get("bot_source") != "playerdata":
            save = d / "world" / "playerdata" / (offline_id(BOT) + ".dat")
            if save.is_file():
                try:
                    bot = player_summary(read_player(save))
                except (KeyError, OSError, TypeError, ValueError, EOFError) as error:
                    print(f"{d.name}: unreadable player file ({error})")
                    continue
        print(f"{d.name:24s} {meta.get('saved_at', '?'):20s} {meta.get('world_bytes', 0) // (1 << 20):5d} MB "
              f"pos={bot.get('Pos', '-')} hp={bot.get('Health', '-')} stacks={bot.get('inventory_stacks', '-')} fireTicks={bot.get('Fire', '-')} "
              f"{meta.get('note', '')}")


if __name__ == "__main__":
    if len(sys.argv) < 2 or sys.argv[1] not in ("save", "restore", "list", "budget", "progress"):
        print(__doc__); sys.exit(2)
    op = sys.argv[1]
    if op == "list":
        list_()
        print(f"folder {_dir_bytes(ROOT) >> 20} MB of {BUDGET_GB} GB budget; disk free {disk_free_gb():.0f} GB")
    elif op == "progress":
        if len(sys.argv) < 3:
            sys.exit("Specify at least one checkpoint")
        for name in sys.argv[2:]:
            if name in ("", ".", "..") or pathlib.Path(name).name != name:
                sys.exit("Expected a checkpoint name")
            print(json.dumps(saved_progress(ROOT / name, BOT)))
    elif op == "budget":
        enforce_budget()
    elif op == "save":
        note = sys.argv[sys.argv.index("--note") + 1] if "--note" in sys.argv else ""
        save(sys.argv[2], note)
    else:
        restore(sys.argv[2])
