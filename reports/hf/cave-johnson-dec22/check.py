"""Release checks: streams, voice against gaps (dBFS), and a grid of full frames. python check.py"""
import json
import math
import struct
import subprocess
from pathlib import Path

H = Path(__file__).resolve().parent
F = str(H / "out" / "cj-dec22.mp4")


def run(*a):
    return subprocess.run(a, capture_output=True, check=True, cwd=H).stdout


print(run("ffprobe", "-v", "error", "-show_entries", "stream=codec_name,width,height,duration", "-of", "csv=p=0", F).decode())
t = json.loads((H / "timeline.json").read_text())
raw = run("ffmpeg", "-v", "error", "-i", F, "-vn", "-af", "aresample=async=1:first_pts=0", "-f", "s16le", "-ac", "1", "-ar", "8000", "-")
a = struct.unpack("<%dh" % (len(raw) // 2), raw)


def level(b, e):
    s = a[int(b * 8000):int(e * 8000)] or (0,)
    db = lambda x: round(20 * math.log10(max(x, 1) / 32768), 1)
    return f"rms {db(math.sqrt(sum(x * x for x in s) / len(s)))} peak {db(max(map(abs, s)))}"


prev = 0.0
for line, s in t["voice"]:
    d = float(run("ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", f"voice/pick/{line}.wav"))
    print(line, round(s, 2), "gap:", level(prev, s), "| voice:", level(s, s + d))
    prev = s + d
print("tail:", level(prev, len(a) / 8000), "total", t["total"])
marks = [3, 7.8, 15.8, 21, 24, 28, 33, 41, 53, 62, 74, 82]
args = []
for m in marks:
    args += ["-ss", str(m), "-i", F]
lay = "|".join(f"{(i % 3) * 1280}_{(i // 3) * 720}" for i in range(len(marks)))
fc = "".join(f"[{i}:v]trim=end_frame=1,scale=1280:720[v{i}];" for i in range(len(marks)))
fc += "".join(f"[v{i}]" for i in range(len(marks))) + f"xstack=inputs={len(marks)}:layout={lay}"
run("ffmpeg", "-v", "error", "-y", *args, "-filter_complex", fc, "-frames:v", "1", "review/full.png")
