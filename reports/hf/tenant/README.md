# Unionclef — The Lease

A short follow-up to the investor pitch. The lease, building inspector and rent demand are fiction. The dragon painting is concept art. No End victory is claimed.

The archived UnionclefIntro.mp4 matches pitch/out/pitch-subtitled-tg.mp4 (SHA-256 prefix 87A8316A85EE). The film uses the original pitch artwork, fonts and gamer_pitch footage and the prepared HyperFrames clips in the 0.95.58, 60, 61, 62 and 66 report folders. Keep those local media directories. They are excluded from Git. Music is ACE-Lab master 51, Co-op Protocol, from the original composition batch in chambers.py.

The comparison uses the two-block pit with cobblestone from 0.95.66. The displayed times are selected attempts. Off took 43.7, 27.9 and 24.0 seconds. On took 8.7, 15.7 and 6.0 seconds. Playback speeds differ and the embedded clocks show elapsed gameplay. See the 0.95.66 report for the full test.

## Local build

Run from this directory on ONIXPC with Python, PyAV, OpenCV, Pillow, NumPy and SciPy. Reserve CPU and the local editing tools using the Filmsmith board before rendering. Keep the existing voice takes for the delivered cut. For new recordings use speech.py with the pitch toolkit configured. Regenerating takes changes timing and requires a fresh edit. The review sheets depend on this cut.

1. Run python mix.py and python captions.py.
2. Run python render.py check and inspect work/edit.jpg.
3. Run python render.py and python check.py preview. Check the three work/q sheets and the reported audio statistics.
4. The master is out/Unionclef-The-Lease.mp4. The smaller copy is out/Lease-preview.mp4.

The build inputs for this cut are local. The master has 1,839 frames at 24 fps and 48 kHz stereo. SHA-256 is cc28125aefa5ea5f2380f713eeb487793921d5bd01d49819614512b14490ca17.
