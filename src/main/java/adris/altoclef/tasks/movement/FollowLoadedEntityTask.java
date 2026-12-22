package adris.altoclef.tasks.movement;

import adris.altoclef.tasksystem.Task;
import kaptainwutax.tungsten.task.FollowEntityTask;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.Entity;

/**
 * Follow the same loaded entity until it goes away. Baritone
 * FollowProcess.java:48-69 filters live targets and uses a stop radius.
 * Tungsten owns the route. An id may be reused after a world change.
 */
public final class FollowLoadedEntityTask extends Task {
    private final Entity target;
    private final double radius;

    public FollowLoadedEntityTask(Entity target, double radius) {
        this.target = target;
        this.radius = radius;
    }

    public Entity getTarget() { return target; }
    public double getRadius() { return radius; }

    @Override
    public boolean isFinished() {
        var world = MinecraftClient.getInstance().world;
        return world == null || !target.isAlive() || target.isRemoved()
                || world.getEntityById(target.getId()) != target;
    }

    public boolean ownsFollow() {
        return FollowEntityTask.isActive() && !FollowEntityTask.isManaged()
                && FollowEntityTask.getTarget() == target;
    }

    @Override
    protected void onStart() {
        if (isFinished()) return;
        if (Task.diagnosticEvents != null) Task.noteDiagnostic("follow-loaded-start");
        FollowEntityTask.start(target, radius);
    }

    @Override
    protected Task onTick() {
        if (!isFinished() && !ownsFollow()) FollowEntityTask.start(target, radius);
        return null;
    }

    @Override
    protected void onStop(Task interruptTask) {
        if (ownsFollow()) FollowEntityTask.stop();
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof FollowLoadedEntityTask t && t.target == target && t.radius == radius;
    }

    @Override
    protected String toDebugString() {
        return "Following " + target.getName().getString() + " within " + radius + " blocks";
    }
}
