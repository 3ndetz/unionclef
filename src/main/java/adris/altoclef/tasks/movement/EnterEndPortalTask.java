package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.goals.AltoGoal;
import kaptainwutax.tungsten.task.FastNavigator;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.WorldView;

import java.util.HashSet;
import java.util.Set;

/** Walk onto a loaded, active End portal. The world change confirms entry. */
public final class EnterEndPortalTask extends CustomBaritoneGoalTask {
    private final Portal goal;

    private EnterEndPortalTask(Portal goal) {
        this.goal = goal;
    }

    /** Snapshot the visible destinations for the planner. Never route over a missing portal. */
    public static EnterEndPortalTask find(AltoClef mod) {
        var world = mod.getWorld();
        Set<BlockPos> targets = new HashSet<>();
        Set<BlockPos> surfaces = new HashSet<>();
        for (BlockPos pos : mod.getBlockScanner().getKnownLocations(Blocks.END_PORTAL)) {
            if (!mod.getChunkTracker().isChunkLoaded(pos) || !world.getBlockState(pos).isOf(Blocks.END_PORTAL)) {
                continue;
            }
            targets.add(pos.up());
            surfaces.add(pos.toImmutable());
            for (Direction side : Direction.Type.HORIZONTAL) {
                BlockPos rim = pos.offset(side);
                if (world.getBlockState(rim).isOf(Blocks.END_PORTAL_FRAME)) surfaces.add(rim);
            }
        }
        if (targets.isEmpty()) return null;
        return new EnterEndPortalTask(new Portal(world, new AltoGoal.AnyBlock(targets), Set.copyOf(surfaces)));
    }

    // MovementHelper.java:461-466 permits the surface only for intentional
    // entry. Bind that permission to this exact set and world. A point
    // goal on the far side must still route around the portal.
    private record Portal(WorldView world, AltoGoal.AnyBlock feet, Set<BlockPos> surfaces)
            implements AltoGoal.Region, FastNavigator.EndPortalGoal {
        @Override public boolean permits(WorldView view, BlockPos block) {
            return view == world && surfaces.contains(block);
        }

        @Override public boolean reached(BlockPos pos) { return feet.reached(pos); }
        @Override public double remaining(int x, int y, int z) { return feet.remaining(x, y, z); }
        @Override public String toString() { return "endPortal(" + feet.cells().size() + " cells)"; }
    }

    @Override
    protected Task onTick() {
        if (!isFinished()) driveTungstenPrimary(AltoClef.getInstance());
        return null;
    }

    @Override
    public boolean isFinished() {
        return AltoClef.getInstance().getWorld() != goal.world();
    }

    @Override
    protected AltoGoal newAltoGoal(AltoClef mod) { return goal; }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof EnterEndPortalTask task && goal.world() == task.goal.world()
                && goal.feet().cells().equals(task.goal.feet().cells())
                && goal.surfaces().equals(task.goal.surfaces());
    }

    @Override
    protected String toDebugString() { return "Entering active End portal"; }
}
