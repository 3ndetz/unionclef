# Field Notes 31 — Keep the change

Inventory only. Code reference supplied with the recordings is 40545b89. The two control results and the two later results all include a newly made stone pick. The question is what happens to the remaining sticks when every slot is occupied.

| craft_keep_sticks | Sticks left | Sand left | Verdict |
| --- | ---: | ---: | --- |
| latchCraft 1 | 0 | 1 | FAIL |
| latchCraft 2 | 0 | 1 | FAIL |
| sillCraft | 2 | 0 | PASS |
| stepCraft | 2 | 0 | PASS |

All four start with 36 occupied slots, four sticks, one sand block and 14 pearls. Two sticks go into the recipe. Only the first control is shown on film. The other control appears in the table from the log. The separate craft_pack_picks test turns one pick into three using six cobblestone blocks and four sticks. The 10/10 total counts distinct stepCraft scenarios. These are staged tests. No timing comparison or survival result follows from them.

## Edit and checks

Source root is deploy/runner/artifacts/survival-20261215. Reviewed silent source frames at native cadence for the following ranges in seconds. No speech or recorded soundtrack. The instrumental and effects are generated in export.js.

- stepCraft-play.mp4 47–58. Use 54.6–58 after the illustrated opening for the birch opener to avoid most of the setup chat.
- latchCraft-play.mp4 27.5–32. Hold 31 to show the discarded stack in front of the table.
- sillCraft-play.mp4 52–56 and stepCraft-play.mp4 93.5–99. Keep both trials visible before the log comparison.
- stepCraft-play.mp4 133–139. Hold 136.5 to mark the original pick, the stored new pick and the other output.

Run python audit.py, python build.py preview, python build.py render, python verify.py and python playback.py from this directory with the adjacent series tooling and recordings available. Preview caught an entering stick crossing the caption and a crop hiding the hotbar. Shortened the entrance, widened the crop and checked the revised layout. Diagnostic text in the original recordings remains visible. Graphics run at 60 fps. The gameplay retains its 6 fps cadence.

At 00:05 the first export also showed the four sticks overlapping their count briefly. Reduced travel, covered the initial chat with the title for 1.6 seconds and rendered again. Final out/Field-Notes-31.mp4 SHA256 82838326e6e37f21449ddd780b6803f2bfe81905c2d62195a4784a1ab9673c30. Reviewed 00:00–00:48 in consecutive windows with full audio and one visual sample per second. Count clear at 00:05. The sparse break during the dropped stack is intentional. No audible clipping or abrupt cut at the end. Unmuted Chromium playback at 1x reported 2,880 frames, zero drops and zero stalls. Continuous personal motion inspection remains unavailable.
