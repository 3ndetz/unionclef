"""Use the same 60 Hz transparent ident as the ink production."""
from pathlib import Path
import zipfile
source=Path('../ink/out/UC-02.zip')
with zipfile.ZipFile(source) as assets,zipfile.ZipFile('out/The-Brochure-kit.zip','w',zipfile.ZIP_DEFLATED) as z:
 for f in assets.namelist():
  if f.startswith('RGBA/') or f.startswith('3ndetz-Labs'):z.writestr(f,assets.read(f))
 for f in ['UC-01.blend','The-Brochure.en.srt']:z.write('out/'+f,f)
 z.writestr('README.txt','UC-01 / Blender 5.2.5 / frames 1 to 600 at 60 fps. The film uses a separate ink shader. 3NDETZ LABS / Transparent WebM and PNG. For editors without VP9 alpha support import RGBA as a 60 fps image sequence and hold the last frame. White lettering for dark backgrounds. Load The-Brochure.en.srt as an optional English subtitle track for the 102.53 second cut.')
with zipfile.ZipFile('out/The-Brochure-kit.zip') as z:
 assert z.testzip() is None and len(z.namelist())==70
