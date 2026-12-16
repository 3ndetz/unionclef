package adris.altoclef.tasks.movement;

import adris.altoclef.control.Nav;
import adris.altoclef.AltoClef;
import adris.altoclef.tasks.construction.compound.ConstructNetherPortalObsidianTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.time.TimerGame;
import kaptainwutax.tungsten.helpers.PlayerFit;
import kaptainwutax.tungsten.path.movements.Input;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;

import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.function.Predicate;

public class EnterNetherPortalTask extends Task {
    private final Task getPortalTask;
    private final Dimension targetDimension;

    private final TimerGame portalTimeout = new TimerGame(10);
    private final TimeoutWanderTask wanderTask = new TimeoutWanderTask(5);

    private final Predicate<BlockPos> goodPortal;

    private boolean leftPortal;

    public EnterNetherPortalTask(Task getPortalTask, Dimension targetDimension, Predicate<BlockPos> goodPortal) {
        if (targetDimension == Dimension.END)
            throw new IllegalArgumentException("Can't build a nether portal to the end.");
        this.getPortalTask = getPortalTask;
        this.targetDimension = targetDimension;
        this.goodPortal = goodPortal;
    }

    public EnterNetherPortalTask(Dimension targetDimension, Predicate<BlockPos> goodPortal) {
        this(null, targetDimension, goodPortal);
    }

    public EnterNetherPortalTask(Task getPortalTask, Dimension targetDimension) {
        this(getPortalTask, targetDimension, blockPos -> true);
    }

    public EnterNetherPortalTask(Dimension targetDimension) {
        this(null, targetDimension);
    }

    @Override
    protected void onStart() {
        leftPortal = false;
        portalTimeout.reset();
        wanderTask.resetWander();
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();

        if (wanderTask.isActive() && !wanderTask.isFinished()) {
            setDebugState("Exiting portal for a bit.");
            portalTimeout.reset();
            leftPortal = true;
            return wanderTask;
        }

        if (mod.getWorld().getBlockState(mod.getPlayer().getBlockPos()).getBlock() == Blocks.NETHER_PORTAL) {

            if (portalTimeout.elapsed() && !leftPortal) {
                return wanderTask;
            }
            setDebugState("Waiting inside portal");
            Nav.stopExploring();
            Nav.clearGoal();
            // G-0: the four legacy process calls that stood here are gone with the engine.
            // Two cancelled a process and two were no-ops kept deliberately; tungsten is
            // stopped by Nav.clearGoal() on the line above, which is the whole job now.
            mod.getInputControls().release(Input.SNEAK);
            mod.getInputControls().release(Input.MOVE_BACK);
            mod.getInputControls().release(Input.MOVE_FORWARD);
            return null;
        } else {
            portalTimeout.reset();
        }

        // Baritone GetToBlockProcess.java:94,202-203,234-238 searches a composite of
        // portal interiors. Tungsten wants exact feet cells. From above a portal the
        // nearest block is the top row. On hillC the walk target snapped from y=40
        // to y=38 and the exact upper goal cancelled 22 routes in 109 seconds.
        Set<BlockPos> entrances = new HashSet<>();
        for (BlockPos cell : mod.getBlockScanner().getKnownLocations(Blocks.NETHER_PORTAL)) {
            if (!mod.getChunkTracker().isChunkLoaded(cell)
                    || !mod.getWorld().getBlockState(cell).isOf(Blocks.NETHER_PORTAL)) continue;
            // A partial scan may have seen only the upper part of this column.
            BlockPos feet = cell;
            while (mod.getWorld().getBlockState(feet.down()).isOf(Blocks.NETHER_PORTAL)) {
                feet = feet.down();
            }
            if (!entrances.contains(feet) && goodPortal.test(feet)
                    && PlayerFit.standable(mod.getWorld(), feet)) {
                entrances.add(feet.toImmutable());
            }
        }
        if (!entrances.isEmpty()) {
            setDebugState("Going to found portal");
            return new GetToAnyBlockTask(entrances);
        }

        // No standable portal found -> construct one.
        // ⛔ CONSTRUCT WITH THE OBSIDIAN METHOD, NOT THE FRAGILE BUCKET CAST (G108, 2026-09-19). This
        // branch built via ConstructNetherPortalBucketTask in the overworld -- the per-block cast that
        // stalls on the mid-air upper frame (the whole reason G108 switched to the obsidian method,
        // now reliable: flood a lake, build the cornered frame incl. the top row from a front
        // scaffold, light). And the caller-supplied getPortalTask was DEAD CODE: the anyFound check
        // above and its negation covered every case and both returned, so the old trailing
        // `return getPortalTask` was unreachable and the obsidian task Playground/FastTravelTask hand
        // in never ran. Prefer the caller's task; otherwise default to obsidian (reliable in both
        // dimensions -- it floods a lake in the overworld, trades with piglins in the nether).
        setDebugState("Making new nether portal.");
        if (getPortalTask != null) {
            return getPortalTask;
        }
        return new ConstructNetherPortalObsidianTask();
    }

    @Override
    protected void onStop(Task interruptTask) {

    }

    @Override
    public boolean isFinished() {
        return WorldHelper.getCurrentDimension() == targetDimension;
    }

    @Override
    protected boolean isEqual(Task other) {
        if (other instanceof EnterNetherPortalTask task) {
            return (Objects.equals(task.getPortalTask, getPortalTask) && Objects.equals(task.targetDimension, targetDimension));
        }
        return false;
    }

    @Override
    protected String toDebugString() {
        return "Entering nether portal";
    }
}
