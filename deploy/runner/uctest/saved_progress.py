"""Read the bench player's saved state. All counters are cumulative, never a run verdict."""
import collections
import gzip
import hashlib
import io
import json
import struct
import uuid


def offline_id(name):
    """Match the dedicated offline-mode server, even when both testers have saves."""
    digest = hashlib.md5(("OfflinePlayer:" + name).encode()).digest()
    return str(uuid.UUID(bytes=digest, version=3))


def read_player(path):
    """Read a compressed Java player compound, skipping unneeded array payloads."""
    with gzip.open(path) as source:
        data = io.BytesIO(source.read())

    def read(size):
        chunk = data.read(size)
        if size < 0 or len(chunk) != size:
            raise ValueError("invalid or truncated NBT value")
        return chunk

    def number(fmt):
        return struct.unpack(">" + fmt, read(struct.calcsize(">" + fmt)))[0]

    def string():
        return read(number("H")).decode("utf-8", "replace")

    def value(tag):
        if 1 <= tag <= 6:
            return number("bhiqfd"[tag - 1])
        if tag == 8:
            return string()
        if tag == 9:
            kind, count = number("B"), number("i")
            if count < 0:
                raise ValueError("negative list length")
            return [value(kind) for _ in range(count)]
        if tag == 10:
            fields = {}
            while kind := number("B"):
                name = string()
                fields[name] = value(kind)
            return fields
        if tag in (7, 11, 12):
            read(number("i") * {7: 1, 11: 4, 12: 8}[tag])
            return None
        raise ValueError(f"unrecognised NBT tag {tag}")

    if number("B") != 10:
        raise ValueError("missing player compound")
    string()
    player = value(10)
    if data.read(1):
        raise ValueError("trailing player data")
    return player


ADVANCEMENTS = ("nether/find_fortress", "nether/obtain_blaze_rod",
                "story/follow_ender_eye", "story/enter_the_end", "end/kill_dragon",
                "end/enter_end_gateway", "end/find_end_city", "end/elytra")


def saved_progress(folder, name):
    """Read one player's files together. A loose drop is not in the pack.
    An advancement or a past flight alone cannot establish a full playthrough.
    """
    identity = offline_id(name)
    world = folder / "world"
    save = world / "playerdata" / (identity + ".dat")
    player = read_player(save)
    stats = json.loads((world / "stats" / (identity + ".json")).read_text(encoding="utf-8"))["stats"]
    progress = json.loads((world / "advancements" / (identity + ".json")).read_text(encoding="utf-8"))
    counts = collections.Counter()
    for stack in [*player["Inventory"], *player.get("equipment", {}).values()]:
        if not stack:
            continue
        count = stack.get("count", stack.get("Count"))
        if type(count) is not int or count < 1:
            raise ValueError("unreadable saved stack")
        counts[stack["id"]] += count

    def stat(group, key):
        return stats.get("minecraft:" + group, {}).get("minecraft:" + key, 0)

    metadata = folder / "meta.json"
    meta = json.loads(metadata.read_text(encoding="utf-8")) if metadata.is_file() else {}
    return {
        "observation": meta.get("observation"),
        "player": name, "save": folder.name, "playerSha256": hashlib.sha256(save.read_bytes()).hexdigest(),
        "dimension": player["Dimension"], "pos": [round(x, 2) for x in player["Pos"]],
        "health": round(player["Health"], 2), "food": player["foodLevel"],
        "fireTicks": player.get("Fire"),
        "onGround": bool(player["OnGround"]) if "OnGround" in player else None,
        "carried": {item: counts["minecraft:" + item]
                    for item in ("ender_pearl", "blaze_rod", "blaze_powder", "ender_eye", "elytra")},
        "deaths": stat("custom", "deaths"), "damageTenths": stat("custom", "damage_taken"),
        "kills": {mob: stat("killed", mob) for mob in ("enderman", "blaze", "ender_dragon")},
        "pearlPickups": stat("picked_up", "ender_pearl"),
        "blazeRodPickups": stat("picked_up", "blaze_rod"),
        "completed": [key for key in ADVANCEMENTS if progress.get("minecraft:" + key, {}).get("done") is True],
        "seenCredits": bool(player["seenCredits"]) if "seenCredits" in player else None,
        "glideCm": stat("custom", "aviate_one_cm"),
    }


def saved_change(start, end):
    """Report one observed interval. Never use inherited events for a verdict."""
    observation = end.get("observation") or {}
    if start["player"] != end["player"] or observation.get("parent") != start["save"]:
        raise ValueError("the save is not a continuation of this player and checkpoint")
    before = set(start["completed"])
    if before.difference(end["completed"]):
        raise ValueError("an earlier advancement is missing")
    if start["seenCredits"] is True and end["seenCredits"] is False:
        raise ValueError("credits history was cleared")

    def change(a, b):
        if type(a) is not int or type(b) is not int or a < 0 or b < a:
            raise ValueError("invalid or decreasing saved statistic")
        return b - a

    return {
        "from": start["save"], "to": end["save"], "rawResume": observation.get("raw_resume"),
        "newAdvancements": [key for key in end["completed"] if key not in before],
        "firstCredits": (None if None in (start["seenCredits"], end["seenCredits"])
                         else end["seenCredits"] and not start["seenCredits"]),
        "carriedChange": {key: n - start["carried"][key] for key, n in end["carried"].items()},
        "kills": {key: change(start["kills"][key], n) for key, n in end["kills"].items()},
        **{key: change(start[key], end[key])
           for key in ("deaths", "damageTenths", "pearlPickups", "blazeRodPickups", "glideCm")},
    }
