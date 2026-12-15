package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.ITaskRequiresGrounded;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.agent.ElytraFlight;
import adris.altoclef.util.goals.AltoGoal;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.time.TimerGame;
import net.minecraft.util.math.BlockPos;

public class GetToBlockTask extends CustomBaritoneGoalTask implements ITaskRequiresGrounded {

    private final BlockPos _position;
    private final boolean _preferStairs;
    private final Dimension _dimension;
    private int finishedTicks = 0;
    private boolean triedFlight;
    private final TimerGame wanderTimer = new TimerGame(2);

    public GetToBlockTask(BlockPos position, boolean preferStairs) {
        this(position, preferStairs, null);
    }

    public GetToBlockTask(BlockPos position, Dimension dimension) {
        this(position, false, dimension);
    }

    public GetToBlockTask(BlockPos position, boolean preferStairs, Dimension dimension) {
        _dimension = dimension;
        _position = position;
        _preferStairs = preferStairs;
    }

    public GetToBlockTask(BlockPos position) {
        this(position, false);
    }

    @Override
    protected Task onTick() {
        if (_dimension != null && WorldHelper.getCurrentDimension() != _dimension) {
            ElytraFlight.endTravel(this);
            return new DefaultGoToDimensionTask(_dimension);
        }

        if (ElytraFlight.travelling(this)) return null;
        if (!triedFlight && !_preferStairs && WorldHelper.getCurrentDimension() == Dimension.OVERWORLD) {
            triedFlight = true;
            if (ElytraFlight.tryTravel(this, _position)) return null;
        }

        // Tungsten-primary drop-in swap: drive tungsten BEFORE the stuck/wander
        // logic — otherwise the wander loop (baritone can't move headless) starves
        // the swap and the bot freezes.
        if (driveTungstenPrimary(AltoClef.getInstance())) return null;

        if (isFinished()) {
            finishedTicks++;
        } else {
            finishedTicks = 0;
        }
        if (finishedTicks > 10*20) {
            wanderTimer.reset();
            Debug.logWarning("GetToBlock was finished for 10 seconds yet is still being called, wandering");
            finishedTicks = 0;
            return new TimeoutWanderTask();
        }
        if (!wanderTimer.elapsed()) {
            return new TimeoutWanderTask();
        }

        return super.onTick();
    }

    @Override
    protected void onStart() {
        super.onStart();
        triedFlight = false;
        if (_preferStairs) {
            AltoClef.getInstance().getBehaviour().push();
            AltoClef.getInstance().getBehaviour().setPreferredStairs(true);
        }
    }


    @Override
    protected void onStop(Task interruptTask) {
        ElytraFlight.endTravel(this);
        super.onStop(interruptTask);
        if (_preferStairs) {
            AltoClef.getInstance().getBehaviour().pop();
        }
    }

    @Override
    protected boolean isEqual(Task other) {
        if (other instanceof GetToBlockTask task) {
            return task._position.equals(_position) && task._preferStairs == _preferStairs && task._dimension == _dimension;
        }
        return false;
    }

    @Override
    public boolean isFinished() {
        return !ElytraFlight.travelling(this) && super.isFinished()
                && (_dimension == null || _dimension == WorldHelper.getCurrentDimension());
    }

    @Override
    protected String toDebugString() {
        return "Getting to block " + _position + (_dimension != null ? " in dimension " + _dimension : "");
    }


    @Override
    protected AltoGoal newAltoGoal(AltoClef mod) {
        return AltoGoal.block(_position);
    }

    @Override
    protected void onWander(AltoClef mod) {
        super.onWander(mod);
        mod.getBlockScanner().requestBlockUnreachable(_position);
    }
}
