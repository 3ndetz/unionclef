package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.WorldHelper;
import kaptainwutax.tungsten.helpers.PlayerFit;
import kaptainwutax.tungsten.path.RouteHazards;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;

import java.util.HashSet;
import java.util.Set;

/**
 * Walks out of the nether portal the body is standing in, to the nearest cell beside it.
 *
 * <p>The random shimmy that stood here holds SNEAK, and a sneaking body does not step off an edge.
 * post54 (2026-12-27) came out of a portal whose sill has a one-block drop on both sides and shimmied
 * on it for five minutes, holding the controls all the while. A drop of one block is a plain walk for
 * the planner, so ask the planner.
 */
public class LeavePortalTask extends Task {

    private static final int RADIUS = 6;
    private static final int HEIGHT = 3;

    private Set<BlockPos> exits = Set.of();

    @Override
    protected void onStart() {
        exits = findExits(AltoClef.getInstance());
    }

    @Override
    protected Task onTick() {
        if (exits.isEmpty()) {
            setDebugState("No standing room by the portal");
            return new SafeRandomShimmyTask();
        }
        setDebugState("Stepping out of the portal");
        return new GetToAnyBlockTask(exits);
    }

    private static Set<BlockPos> findExits(AltoClef mod) {
        var world = mod.getWorld();
        BlockPos feet = mod.getPlayer().getBlockPos();
        Set<BlockPos> safe = new HashSet<>(), nearLava = new HashSet<>();
        BlockPos.Mutable scratch = new BlockPos.Mutable();
        for (BlockPos cell : BlockPos.iterate(feet.add(-RADIUS, -HEIGHT, -RADIUS), feet.add(RADIUS, HEIGHT, RADIUS))) {
            if (world.getBlockState(cell).isOf(Blocks.NETHER_PORTAL) || !PlayerFit.standable(world, cell)
                    || RouteHazards.hazardAt(world, cell.getX(), cell.getY(), cell.getZ(), scratch)
                    || RouteHazards.hazardAt(world, cell.getX(), cell.getY() - 1, cell.getZ(), scratch)) continue;
            boolean lava = RouteHazards.lavaBeside(world, cell.getX(), cell.getY(), cell.getZ(), scratch);
            (lava ? nearLava : safe).add(cell.toImmutable());
        }
        return safe.isEmpty() ? nearLava : safe;
    }

    @Override
    public boolean isFinished() {
        return !WorldHelper.isInNetherPortal();
    }

    @Override
    protected void onStop(Task interruptTask) {
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof LeavePortalTask;
    }

    @Override
    protected String toDebugString() {
        return "Leaving the portal";
    }
}
