package adris.altoclef.tasks.construction;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.InteractWithBlockTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.helpers.LookHelper;
import kaptainwutax.tungsten.path.movements.Input;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

/**
 * Given a block position with fire in it, extinguish the fire at that position
 */
public class PutOutFireTask extends Task {

    private final BlockPos _firePosition;

    public PutOutFireTask(BlockPos firePosition) {
        _firePosition = firePosition;
    }

    @Override
    protected void onStart() {

    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        Vec3d aim = visible(mod);
        if (aim != null) {
            // Not through InteractWithBlockTask: that waits while the body needs to eat, and a burning one
            // does. post30, 2026-12-24: nine seconds of "Waiting for click" in a blaze's fire, 13 health.
            setDebugState("Striking it out");
            mod.getInputControls().release(Input.CLICK_RIGHT);
            LookHelper.lookAt(mod, aim);
            if (MinecraftClient.getInstance().crosshairTarget instanceof BlockHitResult hit
                    && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(_firePosition)) {
                mod.getInputControls().tryPress(Input.CLICK_LEFT);
            }
            return null;
        }
        return new InteractWithBlockTask(ItemTarget.EMPTY, null, _firePosition, Input.CLICK_LEFT, false, false);
    }

    /** A point low on the fire that can be clicked from here, or null. Low as in baritone's VecUtils.java:57. */
    private Vec3d visible(AltoClef mod) {
        var player = mod.getPlayer();
        var world = mod.getWorld();
        var shape = world.getBlockState(_firePosition).getOutlineShape(world, _firePosition);
        if (shape.isEmpty()) return null;
        Vec3d eye = player.getEyePos();
        double reach = player.getBlockInteractionRange();
        for (Box part : shape.getBoundingBoxes()) {
            for (double fx : new double[]{0.5, 0.15, 0.85}) {
                for (double fz : new double[]{0.5, 0.15, 0.85}) {
                    Vec3d at = new Vec3d(_firePosition.getX() + part.minX + (part.maxX - part.minX) * fx,
                            _firePosition.getY() + part.minY + (part.maxY - part.minY) * 0.5,
                            _firePosition.getZ() + part.minZ + (part.maxZ - part.minZ) * fz);
                    if (eye.squaredDistanceTo(at) > reach * reach) continue;
                    // A little further than the point, or the ray ends on the face it is after.
                    Vec3d to = at.add(at.subtract(eye).normalize().multiply(0.1));
                    BlockHitResult hit = world.raycast(new RaycastContext(eye, to, RaycastContext.ShapeType.OUTLINE,
                            RaycastContext.FluidHandling.NONE, player));
                    if (hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(_firePosition)) return at;
                }
            }
        }
        return null;
    }

    @Override
    protected void onStop(Task interruptTask) {

    }

    @Override
    public boolean isFinished() {
        BlockState s = AltoClef.getInstance().getWorld().getBlockState(_firePosition);
        return (s.getBlock() != Blocks.FIRE && s.getBlock() != Blocks.SOUL_FIRE);
    }

    @Override
    protected boolean isEqual(Task other) {
        if (other instanceof PutOutFireTask task) {
            return (task._firePosition.equals(_firePosition));
        }
        return false;
    }

    @Override
    protected String toDebugString() {
        return "Putting out fire at " + _firePosition;
    }
}
