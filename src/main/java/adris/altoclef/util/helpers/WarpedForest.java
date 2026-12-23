package adris.altoclef.util.helpers;

import adris.altoclef.AltoClef;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

import java.util.Optional;

/**
 * What counts as a warped forest.
 *
 * <p>Endermen carry nylium and put it down anywhere. Runs iron6 and iron7 (2026-12-23) took one block
 * at (27, 69, 86) for the forest, stopped beside it and waited 16 minutes for endermen. The forest
 * started some 90 blocks east. So nylium only counts as part of a patch.
 */
public final class WarpedForest {

    public static final Block[] BLOCKS = {Blocks.TWISTING_VINES, Blocks.TWISTING_VINES_PLANT,
            Blocks.WARPED_HYPHAE, Blocks.WARPED_NYLIUM};
    /** Nylium cells within {@link #REACH} that make a patch. An enderman carries one block at a time. */
    private static final int PATCH = 8;
    private static final int REACH = 3;

    private WarpedForest() {
    }

    /** False only for nylium lying on its own. Other blocks pass. */
    public static boolean grows(World world, BlockPos pos) {
        if (!world.getBlockState(pos).isOf(Blocks.WARPED_NYLIUM)) return true;
        int found = 0;
        for (BlockPos p : BlockPos.iterate(pos.add(-REACH, -2, -REACH), pos.add(REACH, 2, REACH))) {
            if (world.getBlockState(p).isOf(Blocks.WARPED_NYLIUM) && ++found >= PATCH) return true;
        }
        return false;
    }

    /** The closest loaded forest block, or empty. */
    public static Optional<BlockPos> nearest(AltoClef mod) {
        return mod.getBlockScanner().getNearestBlock(p -> grows(mod.getWorld(), p), BLOCKS);
    }
}
