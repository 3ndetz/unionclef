"""Contact sheet with source seconds burned in: python sheet.py <video> <from> <to> <frames> <out.png> [columns] [width]"""
import subprocess
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
src, a, b, n, out = sys.argv[1], float(sys.argv[2]), float(sys.argv[3]), int(sys.argv[4]), sys.argv[5]
cols = int(sys.argv[6]) if len(sys.argv) > 6 else 5
width = int(sys.argv[7]) if len(sys.argv) > 7 else 400
tf = HERE / "work" / f"pts-{Path(out).stem}.txt"
tf.write_text("%%{pts:flt:%s}" % a, encoding="utf-8")
vf = (f"fps={n / (b - a):.5f},drawtext=fontfile=hf/assets/IBMPlexMono-Bold.ttf:textfile=work/{tf.name}:"
      f"fontsize=34:fontcolor=yellow:box=1:boxcolor=black:x=10:y=10,scale={width}:-1,tile={cols}x{-(-n // cols)}")
subprocess.run(["ffmpeg", "-v", "error", "-y", "-threads", "2", "-ss", str(a), "-t", str(b - a), "-i", src,
                "-vf", vf, "-frames:v", "1", out], check=True, cwd=HERE)
