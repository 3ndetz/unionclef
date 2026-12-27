package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.ITaskRequiresGrounded;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.goals.AltoGoal;
import adris.altoclef.util.helpers.WorldHelper;
import kaptainwutax.tungsten.task.FastNavigator;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Explore unseen terrain until the caller finds its objective. Each search
 * keeps its own history through interruptions such as a trip for food. */
public final class ExploreChunksTask extends Task implements ITaskRequiresGrounded {
    private final Set<ChunkPos> explored = new HashSet<>();
    private final Set<ChunkPos> rejected = new HashSet<>();
    private ChunkPos departure;
    private Leg leg;
    private Dimension dimension;
    private final StructureGrid grid;

    /** Explore towards nothing in particular: always the nearest unseen chunk. */
    public ExploreChunksTask() { this(null); }

    /** Explore for a structure of which the world has one per cell of {@code grid}. */
    public ExploreChunksTask(StructureGrid grid) { this.grid = grid; }

    @Override
    protected void onStart() {
        var current = WorldHelper.getCurrentDimension();
        if (dimension != current) {
            explored.clear();
            rejected.clear();
            if (grid != null) grid.reset();
            dimension = current;
        }
        explored.addAll(AltoClef.getInstance().getChunkTracker().exploredChunks(current));
        leg = null;
    }

    @Override
    protected Task onTick() {
        var mod = AltoClef.getInstance();
        ChunkPos here = new ChunkPos(mod.getPlayer().getBlockPos());
        if (leg != null) {
            boolean arrived = leg.isFinished();
            if (arrived || !here.equals(departure)) rejected.clear();
            if (!arrived && (!leg.started || FastNavigator.isNearestSearch(leg.goal))) {
                return leg;
            }
            // Only retire a set when the planner actually gave it up in
            // the same chunk. A cancelled task has no failure to report.
            if (!arrived && here.equals(departure)) {
                rejected.addAll(leg.goal.chunks());
                if (grid != null) grid.legFailed();
            } else if (grid != null) {
                grid.legDone();
            }
        }
        departure = here;
        var scanned = mod.getBlockScanner().scannedChunkPositions();
        // A departure is the point at which the caller has checked this
        // scan for its objective. Never persist rejected or pending goals.
        mod.getChunkTracker().rememberExploration(dimension, scanned);
        explored.addAll(scanned);
        explored.add(here);
        List<ChunkPos> destinations = grid == null ? List.of() : grid.next(mod, here, explored, rejected);
        if (destinations.isEmpty()) destinations = nearestUnseen(here, explored, rejected);
        leg = new Leg(new Chunks(destinations));
        setDebugState("Exploring beyond " + explored.size() + " known chunks");
        Debug.logMessage("Chunk search from " + here + " explored=" + explored.size()
                + " retired=" + rejected.size() + (grid == null ? "" : " cell=" + grid.cell)
                + " goals=" + destinations);
        return leg;
    }

    // ExploreProcess.java:108-158 scans complete Manhattan rings and
    // passes the alternatives to one GoalComposite. The scanner can
    // evict distant chunks, so keep its completed work for this search.
    // Re-centre at each new departure to avoid crossing the same lava
    // coast on every trip back to the original search origin (groveA).
    static List<ChunkPos> nearestUnseen(ChunkPos here, Set<ChunkPos> explored, Set<ChunkPos> rejected) {
        List<ChunkPos> goals = new ArrayList<>();
        for (int radius = 1; goals.size() < 4; radius++) {
            for (int dx = -radius; dx <= radius; dx++) {
                int dz = radius - Math.abs(dx);
                for (int sign = -1; sign <= 1; sign += 2) {
                    var pos = new ChunkPos(here.x + dx, here.z + sign * dz);
                    if (!explored.contains(pos) && !rejected.contains(pos)) goals.add(pos);
                    if (dz == 0) break;
                }
            }
        }
        return List.copyOf(goals);
    }

    // ExploreProcess.java:162-173 does not constrain Y. Accept the
    // entire target chunk, as AltoGoal.Chunk does. In the Nether a
    // particular centre column can be solid rock or a pool of lava.
    private record Chunks(List<ChunkPos> chunks) implements AltoGoal.Region {
        @Override
        public boolean reached(BlockPos at) {
            for (ChunkPos pos : chunks) {
                if (pos.x == (at.getX() >> 4) && pos.z == (at.getZ() >> 4)) return true;
            }
            return false;
        }

        @Override
        public double remaining(int x, int y, int z) {
            double best = Double.POSITIVE_INFINITY;
            for (ChunkPos pos : chunks) {
                int dx = Math.max(0, Math.max(pos.getStartX() - x, x - pos.getEndX()));
                int dz = Math.max(0, Math.max(pos.getStartZ() - z, z - pos.getEndZ()));
                best = Math.min(best, Math.max(dx, dz) + (Math.sqrt(2) - 1) * Math.min(dx, dz));
            }
            return best;
        }

        @Override
        public String toString() { return "any of " + chunks.size() + " unexplored chunks"; }
    }

    /** One leg to any of a caller's unvisited chunks. The caller owns
     * the observations that decide when to refresh the destinations. */
    static Task toAny(List<ChunkPos> chunks) {
        if (chunks.isEmpty()) throw new IllegalArgumentException("No chunks to explore");
        return new Leg(new Chunks(List.copyOf(chunks)));
    }

    private static final class Leg extends CustomBaritoneGoalTask implements ITaskRequiresGrounded {
        final Chunks goal;
        boolean started;

        Leg(Chunks goal) { this.goal = goal; }

        @Override
        protected Task onTick() {
            driveTungstenPrimary(AltoClef.getInstance());
            started |= FastNavigator.isNearestSearch(goal);
            return null;
        }

        @Override
        protected AltoGoal newAltoGoal(AltoClef mod) { return goal; }

        @Override
        protected boolean isEqual(Task other) { return other == this; }

        @Override
        protected String toDebugString() { return "Getting to " + goal; }
    }

    @Override
    protected void onStop(Task interruptTask) { leg = null; }

    @Override
    protected boolean isEqual(Task other) { return other == this; }

    @Override
    protected String toDebugString() { return "Exploring unscanned chunks"; }

    @Override
    public boolean isFinished() { return false; }
}
