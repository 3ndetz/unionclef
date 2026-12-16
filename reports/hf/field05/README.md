# Field Notes 05 — Five pearls and a missing block

Two survival attempts starting at `death341-1216-1630-t321` with 20 HP and three pearls. Run C filters sealed pockets before provoking an Enderman. A single pair cannot establish repeatability or a speed advantage. Both attempts fall short of the next progression milestone.

## Edit log

Local captures under `deploy/runner/artifacts/survival-20261215` are silent at 480 × 270 and 6 fps. Examined selected intervals as consecutive source frames before the cut. No dialogue takes. Graphics run at 60 fps, with gameplay at normal speed and no motion interpolation. Music reuses the previously auditioned local Orbit cue at 42.85–92.85 s, with new timed percussion.

| Film (s) | Source (s) | Selection |
| --- | --- | --- |
| 0–5 | threeNearB-play 15–20 | Leaves the protected spot. |
| 5–10 | threeNearB-play 28.5–33.5 | Empty hotbar and death. B inventory fell from three pearls to zero. |
| 10–16 | threeNearC-play 6.67–12.67 | Attacks from the pillar. |
| 16–19 | threeNearC-play 23–26 | Holds position and eats. The 30 s poll records 20 HP. |
| 19–24 | threeNearC-play 63–68 | Cobblestone placement above lava. |
| 24–29 | threeNearC-play 81–86 | Pillar completion. Client log at 15:18:36 UTC reports 11 blocks and Y 50. |
| 29–34 | threeNearC.log | Inventory graph replaces a nearly stationary shot. The three points are observations, with four pearls at 140 s and five at 175 s. |
| 34–37 | threeNearC-far 0–3 | Magnified hotbar confirms slot four. |
| 37–42 | threeNearC-far 10–15 | Builds a return bridge. Full run totals are 48.4 damage and zero deaths. |
| 42–46 | threeNearC-far 43–47 | Placement stalls at the unsupported cell. |
| 46–50 | threeNearC-far 143–147 | Same edge 100 seconds later. The end save is still in the Nether. |

Player NBT for `dec15-step-threeNearC` confirms 20 HP, food 15, three raw porkchops and five pearls. The 175 s poll showed 14.82 HP. The final health reflects recovery.

## Build and verification

Run `python build.py` for the layout sheet, `python build.py render` for the export, then `python verify.py` and `python playback.py`. Local sibling workspaces supply fonts, GSAP, Mediabunny and the FLAC. The preview prompted two changes at 29 and 34 s. The graph now spaces polls by elapsed time and the hotbar enlargement has a slot outline.

Export `out/Field-Notes-05.mp4`, SHA-256 `bcfd7ad802fce2c1e4496f4cd44c7ab9e2cbc8a0d889ac57e578f8a27e6a3a00`. 3,000 frames at 60 fps. Peak −3.47 dBFS. Chrome at 1× with sound reported two display drops and no stalls in 50.005 s. Five consecutive ten-second audio windows covered the full soundtrack. Sampled images verified the attack at 10–16 s, corrected graph and enlarged slot at 29–37 s, and stall at 42–50 s. The viewer supplied frames and audio only. Continuous native motion review remains open.
