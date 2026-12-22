package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import net.minecraft.entity.Entity;

import java.util.Optional;

/**
 * Kill a specific entity
 */
public class KillEntityTask extends AbstractKillEntityTask {

    private final Entity target;

    public KillEntityTask(Entity entity) {
        target = entity;
    }

    public KillEntityTask(Entity entity, double maintainDistance, double combatGuardLowerRange, double combatGuardLowerFieldRadius) {
        super(maintainDistance, combatGuardLowerRange, combatGuardLowerFieldRadius);
        target = entity;
    }

    @Override
    protected Optional<Entity> getEntityTarget(AltoClef mod) {
        return Optional.ofNullable(target);
    }

    @Override
    public boolean isFinished() {
        // Baritone FollowProcess.java:69-79 drops dead and untracked
        // targets. Check the actual instance too, since an id can be
        // reused. In sillLip both single-target commands kept steering
        // toward the dead zombie until the bench stopped the task.
        var world = AltoClef.getInstance().getWorld();
        return target == null || !target.isAlive() || world == null
                || world.getEntityById(target.getId()) != target;
    }

    @Override
    protected Task onTick() {
        // A nested task can receive another tick before its parent
        // chooses a replacement. Do not start a search for a corpse.
        return isFinished() ? null : super.onTick();
    }

    @Override
    protected boolean isSubEqual(AbstractDoToEntityTask other) {
        if (other instanceof KillEntityTask task) {
            // Re-tracking preserves the network ID, but this task holds a specific client instance.
            return task.target == target;
        }
        return false;
    }

    @Override
    protected String toDebugString() {
        return target == null ? "No target" : "Killing " + target.getType().getTranslationKey();
    }
}
