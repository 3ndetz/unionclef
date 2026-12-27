package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.construction.compound.ConstructNetherPortalBucketTask;
import adris.altoclef.tasks.construction.compound.ConstructNetherPortalObsidianTask;
import adris.altoclef.tasks.speedrun.beatgame.BeatMinecraftTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.block.Blocks;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;

import java.util.Optional;

/**
 * Some generic tasks require us to go to the nether/overworld/end.
 * <p>
 * The user should be able to specify how this should be done in settings
 * (ex, craft a new portal from scratch or check particular portal areas first or highway or whatever)
 */
public class DefaultGoToDimensionTask extends Task {

    private final Dimension _target;
    private BeatMinecraftTask preparePortal;
    // Cached to keep build properties alive if this task pauses/resumes.
    private final Task _cachedNetherBucketConstructionTask = new ConstructNetherPortalBucketTask();
    private final Task _cachedNetherObsidianConstructionTask = new ConstructNetherPortalObsidianTask();

    public DefaultGoToDimensionTask(Dimension target) {
        _target = target;
    }

    @Override
    protected void onStart() {

    }

    @Override
    protected Task onTick() {
        if (WorldHelper.getCurrentDimension() == _target) return null;

        switch (_target) {
            case OVERWORLD:
                switch (WorldHelper.getCurrentDimension()) {
                    case NETHER:
                        return goToOverworldFromNetherTask();
                    case END:
                        return useEndPortal();
                }
                break;
            case NETHER:
                switch (WorldHelper.getCurrentDimension()) {
                    case OVERWORLD:
                        return goToNetherFromOverworldTask();
                    case END:
                        // First go to the overworld
                        return useEndPortal();
                }
                break;
            case END:
                switch (WorldHelper.getCurrentDimension()) {
                    case NETHER:
                        // First go to the overworld
                        return goToOverworldFromNetherTask();
                    case OVERWORLD:
                        return useEndPortal();
                }
                break;
        }

        setDebugState(WorldHelper.getCurrentDimension() + " -> " + _target + " is NOT IMPLEMENTED YET!");
        return null;
    }

    @Override
    protected void onStop(Task interruptTask) {

    }

    @Override
    protected boolean isEqual(Task other) {
        if (other instanceof DefaultGoToDimensionTask task) {
            return task._target == _target;
        }
        return false;
    }

    @Override
    protected String toDebugString() {
        return "Going to dimension: " + _target + " (default version)";
    }

    @Override
    public boolean isFinished() {
        return WorldHelper.getCurrentDimension() == _target;
    }

    private Task goToOverworldFromNetherTask() {
        AltoClef mod = AltoClef.getInstance();

        Task known = approachKnownPortal(mod, Dimension.NETHER, Dimension.OVERWORLD);
        if (known != null) return known;

        setDebugState("Constructing nether portal with obsidian");
        return new ConstructNetherPortalObsidianTask();
    }

    private Task goToNetherFromOverworldTask() {
        AltoClef mod = AltoClef.getInstance();

        Task known = approachKnownPortal(mod, Dimension.OVERWORLD, Dimension.NETHER);
        if (known != null) return known;
        return switch (mod.getModSettings().getOverworldToNetherBehaviour()) {
            // ⛔ PLACE OBSIDIAN, DON'T CAST IT IN PLACE (G108, benched 2026-09-18). The bucket
            // cast (ConstructNetherPortalBucketTask) forms each frame block where it stands by
            // building a mould + lava + water; that works at ground level but STALLS on the upper
            // (mid-air) frame -- the mould cannot be built in the air, PlaceObsidianBucketTask's
            // progress check trips, and it drops into TimeoutWanderTask(5) forever ("Wander for 5.0
            // blocks", portal never completes). The obsidian method casts obsidian at GROUND level
            // (the easy case), mines it with the diamond pickaxe the bot has by the nether stage,
            // then PLACES the frame blocks -- a normal mid-air block place (PlaceStructureBlockTask
            // builds its own scaffold), which is reliable. Bench A/B on a 5x5 lava lake: bucket
            // FAILs (no portal in 180 s), obsidian PASSes ("Done constructing nether portal" in
            // ~139 s). So prefer obsidian whenever the bot can mine it; keep the bucket cast as the
            // fallback for the no-diamond-pickaxe case (early, before this stage).
            case BUILD_PORTAL_VANILLA -> mod.getItemStorage().hasItem(Items.DIAMOND_PICKAXE)
                    ? _cachedNetherObsidianConstructionTask
                    : _cachedNetherBucketConstructionTask;
            case GO_TO_HOME_BASE -> new GetToBlockTask(mod.getModSettings().getHomeBasePosition());
        };
    }

    private Task useEndPortal() {
        AltoClef mod = AltoClef.getInstance();
        Task entry = EnterEndPortalTask.find(mod);
        if (entry != null) {
            setDebugState("Crossing the active End portal");
            return entry;
        }

        // Reuse @gamer for the stronghold and the exit fountain. This
        // parent stops it as soon as the requested dimension is reached.
        setDebugState("Looking for an End portal");
        if (preparePortal == null) preparePortal = new BeatMinecraftTask(mod);
        return preparePortal;
    }

    /** A portal deeper than this under the body and farther than this away is approached over the ground. */
    private static final int OVERLAND_DEPTH = 12, OVERLAND_RANGE = 24;
    private boolean overland;

    private Task approachKnownPortal(AltoClef mod, Dimension source, Dimension destination) {
        // GetToBlockProcess.java:198-208 retains known positions and gives
        // portal entry its own goal. groveA travelled 153 blocks for food,
        // left the portal outside the scanner, then dug down to Y=-45 to
        // build another. Use the same memory in both travel directions.
        var scanner = mod.getBlockScanner();
        Optional<BlockPos> nearby = scanner.getNearestBlock(Blocks.NETHER_PORTAL);
        if (nearby.isEmpty() || !nearby.get().isWithinDistance(mod.getPlayer().getPos(), 2000)) {
            // MiscBlockTracker drops stale entries once their chunk loads.
            var last = mod.getMiscBlockTracker().getLastUsedNetherPortal(source);
            if (last.isEmpty()) return null;
            BlockPos portal = last.get();
            if (!mod.getChunkTracker().isChunkLoaded(portal)) {
                // Over the ground first, down at the portal. A block of depth is worth as much to the
                // search as a block of distance, so from the surface it dug down at once and tunnelled
                // 300 blocks at the portal's level: post80 (2026-12-27) spent half an hour in it on worn
                // out pickaxes and flooded caves.
                BlockPos at = mod.getPlayer().getBlockPos();
                double dx = portal.getX() - at.getX(), dz = portal.getZ() - at.getZ();
                boolean far = dx * dx + dz * dz > OVERLAND_RANGE * OVERLAND_RANGE;
                overland = far && source == Dimension.OVERWORLD
                        && (overland || at.getY() > portal.getY() + OVERLAND_DEPTH);
                if (overland) {
                    setDebugState("Overland to above the last portal");
                    return new GetToXZTask(portal.getX(), portal.getZ());
                }
                setDebugState("Returning to last portal in " + source);
                return new GetWithinRangeOfBlockTask(portal, 5);
            }
            // Register the verified column immediately instead of waiting
            // for a full scan. EnterNetherPortalTask resolves the feet cell.
            scanner.addBlock(Blocks.NETHER_PORTAL, portal);
        }
        setDebugState("Going to nether portal");
        return new EnterNetherPortalTask(destination);
    }

    public enum OVERWORLD_TO_NETHER_BEHAVIOUR {
        BUILD_PORTAL_VANILLA,
        GO_TO_HOME_BASE
    }
}
