package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.StorageHelper;
import kaptainwutax.tungsten.helpers.BlockPlaceHelper;
import kaptainwutax.tungsten.helpers.PlayerFit;
import kaptainwutax.tungsten.path.RouteHazards;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;

/**
 * Goes back for blocks when a bridge over lava has used up the pack, leaving the bridge itself alone.
 *
 * <p>post55 (2026-12-27) laid 85 blocks over a lava sea, all it had, and stood on the last one with
 * fourteen eyes in the pack until the lava took it. What is built stays built: walk back to the shore,
 * dig, and go on from where it ends.
 */
public class RestockForBridgeTask extends Task {

    /** Enough to step back and still close a hole on the way. */
    private static final int LOW = 8;
    private static final int TARGET = 64;
    /** Cells looked at on the way back: a long bridge, or a shore of any shape. */
    private static final int SEARCH_CELLS = 6000;
    /** How far round the shore cell the digging goes. */
    private static final int DIG_RADIUS = 20;
    private static final int NEAR = 3;
    private static final int SHORE_ROCK = 25;
    private static final long RETRY_MS = 120_000;

    private final Task dig = new GetBuildingMaterialsTask(TARGET);
    private BlockPos shore;
    private boolean restocking;
    private boolean ashore;
    private long noShoreAtMs = -RETRY_MS;

    /**
     * Nearly out of blocks with lava under the feet, and from then on until the pack is full again: on
     * the shore there is no lava underfoot any more, and a fight in between must not end the errand.
     */
    public boolean needed(AltoClef mod) {
        if (stocked() || System.currentTimeMillis() - noShoreAtMs < RETRY_MS) {
            restocking = false;
        } else if (!restocking && BlockPlaceHelper.scaffoldCount(mod.getPlayer()) < LOW
                && overLava(mod.getWorld(), mod.getPlayer().getBlockPos())) {
            restocking = true;
            ashore = false;
            shore = null;
        }
        return restocking;
    }

    /**
     * Not scaffoldCount: what a task is gathering is protected while it gathers, and scaffoldCount
     * leaves protected stacks out. post57 dug 190 blocks and still counted none.
     */
    private static boolean stocked() {
        return StorageHelper.getBuildingMaterialCount() >= TARGET;
    }

    private static boolean overLava(World world, BlockPos feet) {
        return RouteHazards.lavaBelow(world, feet.getX(), feet.getY(), feet.getZ(), new BlockPos.Mutable());
    }

    /**
     * The nearest ground that can be WALKED to, back over the bridge. The nearest stone in a straight
     * line is on the far shore: post56 asked for it for four minutes, 40 blocks of lava away with
     * eight blocks in the pack. Where the loaded world ends first the walk goes that far and looks
     * again: post60 stood 130 blocks out, and the shore it had come from was not there to be seen.
     */
    private static BlockPos findShore(World world, BlockPos from) {
        Set<BlockPos> seen = new HashSet<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        queue.add(from);
        seen.add(from);
        while (!queue.isEmpty() && seen.size() < SEARCH_CELLS) {
            BlockPos cell = queue.poll();
            if (solidGround(world, cell)) return cell;
            for (Direction side : Direction.Type.HORIZONTAL) {
                if (!world.isChunkLoaded(cell.offset(side))) {
                    if (!cell.isWithinDistance(from, NEAR)) return cell;
                    continue;
                }
                for (int dy = 1; dy >= -3; dy--) {
                    BlockPos next = cell.offset(side).up(dy);
                    if (!PlayerFit.standable(world, next) || !world.getFluidState(next).isEmpty()) continue;
                    if (seen.add(next)) queue.add(next);
                    break;
                }
            }
        }
        return null;
    }

    /**
     * Is there rock around this cell, or only what the bot laid itself? A bridge is a line with at
     * most a pillar on it, 5 to 14 blocks in this box on the saved worlds; two cells in from the edge
     * even a thin shore already dug has 25. Asking for three blocks under the feet missed a shore already dug (post61), and asking for a wall beside
     * them took a pillar on the bridge for one: post65 dug its bridge away there and fell in.
     */
    private static boolean solidGround(World world, BlockPos feet) {
        int rock = 0;
        BlockPos.Mutable at = new BlockPos.Mutable();
        for (int dy = 0; dy >= -3; dy--) {
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    at.set(feet.getX() + dx, feet.getY() + dy, feet.getZ() + dz);
                    if (!world.getBlockState(at).getCollisionShape(world, at).isEmpty() && ++rock >= SHORE_ROCK) return true;
                }
            }
        }
        return false;
    }

    @Override
    protected void onStart() {
        AltoClef mod = AltoClef.getInstance();
        mod.getBehaviour().push();
        if (shore == null) {
            shore = findShore(mod.getWorld(), mod.getPlayer().getBlockPos());
            if (shore == null) {
                Debug.logMessage("Bridge: out of blocks and no shore to walk back to");
                noShoreAtMs = System.currentTimeMillis();
                return;
            }
            Debug.logMessage("Bridge: out of blocks, going back to " + shore.toShortString());
        }
        mod.getBehaviour().avoidBlockBreaking(pos -> !pos.isWithinDistance(shore, DIG_RADIUS)
                || overLava(mod.getWorld(), pos.up()) || !solidGround(mod.getWorld(), pos.up()));
    }

    @Override
    protected Task onTick() {
        if (shore == null) return null;
        World world = AltoClef.getInstance().getWorld();
        BlockPos feet = AltoClef.getInstance().getPlayer().getBlockPos();
        if (!ashore && shore.isWithinDistance(feet, NEAR)) {
            if (solidGround(world, shore)) {
                ashore = true;
            } else {
                BlockPos next = findShore(world, feet);
                if (next != null) shore = next;
            }
        }
        if (!ashore) {
            setDebugState("Out of blocks on the bridge: back to the shore");
            return new GetToBlockTask(shore);
        }
        setDebugState("Digging blocks for the bridge");
        return dig;
    }

    @Override
    public boolean isFinished() {
        return stocked();
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef.getInstance().getBehaviour().pop();
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof RestockForBridgeTask;
    }

    @Override
    protected String toDebugString() {
        return "Restocking for the bridge";
    }
}
