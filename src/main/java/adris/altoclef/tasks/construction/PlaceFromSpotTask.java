package adris.altoclef.tasks.construction;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.ItemHelper;
import adris.altoclef.util.helpers.WorldHelper;
import kaptainwutax.tungsten.helpers.BlockPlaceHelper;
import kaptainwutax.tungsten.path.movements.Input;
import kaptainwutax.tungsten.task.PillarTask;
import net.minecraft.block.Block;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.item.BlockItem;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;

import java.util.Arrays;
import java.util.List;

/**
 * Puts one block into a cell from one given stand, and stays on that stand while doing it.
 * {@link PlaceBlockTask} chooses its own place to stand and wanders off after a failed try, which is right on
 * open ground and wrong on top of a column built for the purpose: drill-post38, 2026-12-24, reached the column
 * beside the End fountain eight times and walked down again each time without a block placed.
 */
public class PlaceFromSpotTask extends Task {
    /** Further from the middle than this the body hangs over the edge or into the cell to fill. */
    private static final double CENTRED = 0.15;
    /** Still on the stand: nudged by a knock, not off it. */
    private static final double ON_STAND = 0.79;

    private final BlockPos stand, target;
    private final Block[] blocks;
    private boolean climbing;

    public PlaceFromSpotTask(BlockPos stand, BlockPos target, Block... blocks) {
        this.stand = stand;
        this.target = target;
        this.blocks = blocks;
    }

    @Override
    protected void onStart() {
        BlockPlaceHelper.clearQueue();
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        ClientPlayerEntity player = mod.getPlayer();
        double dx = stand.getX() + 0.5 - player.getX(), dz = stand.getZ() + 0.5 - player.getZ();
        boolean there = Math.abs(player.getY() - stand.getY()) < 0.3
                && Math.abs(dx) < ON_STAND && Math.abs(dz) < ON_STAND;
        if (!there) {
            release(mod);
            BlockPlaceHelper.setWalkToBuild(true);
            // A stand in the air is the top of a column. Asked for the top, the planner ran out of nodes at the
            // foot of it and walked circles, two minutes of them (post47-a1, 2026-12-27). So: to the foot, and up.
            BlockPos foot = foot(mod);
            boolean inColumn = player.getBlockX() == stand.getX() && player.getBlockZ() == stand.getZ()
                    && player.getY() > foot.getY() - 0.3 && player.getY() < stand.getY() - 0.3;
            if (inColumn || PillarTask.isActive() && climbing) {
                setDebugState("Building up to " + stand.toShortString());
                if (!PillarTask.isActive() && player.isOnGround()) {
                    climbing = PillarTask.startTo(stand.getY(), null, stand.getX(), stand.getZ());
                }
                return null;
            }
            climbing = false;
            setDebugState("Getting to " + foot.toShortString());
            return new GetToBlockTask(foot);
        }
        stopClimb();
        BlockPlaceHelper.setWalkToBuild(false);
        release(mod);
        // Down at the edge too: everything around the stand is a drop.
        mod.getInputControls().hold(Input.SNEAK);
        if (Math.abs(dx) > CENTRED || Math.abs(dz) > CENTRED) {
            setDebugState("Centring on " + stand.toShortString());
            step(mod, player, dx, dz);
            return null;
        }
        if (!mod.getSlotHandler().forceEquipItem(ItemHelper.blocksToItems(blocks))
                || !(player.getMainHandStack().getItem() instanceof BlockItem held)) {
            setDebugState("Taking the block in hand");
            return null;
        }
        setDebugState("Placing at " + target.toShortString());
        if (BlockPlaceHelper.queued() == 0) {
            BlockPlaceHelper.beginBatch(List.of(target), Registries.BLOCK.getId(held.getBlock()).toString());
        }
        return null;
    }

    /** The lowest free cell of the stand's column, down to six under it. */
    private BlockPos foot(AltoClef mod) {
        BlockPos foot = stand;
        for (int i = 0; i < 6 && !WorldHelper.isSolidBlock(foot.down()); i++) foot = foot.down();
        return WorldHelper.isSolidBlock(foot.down()) ? foot : stand;
    }

    private void stopClimb() {
        if (climbing && PillarTask.isActive()) PillarTask.stop();
        climbing = false;
    }

    private static void step(AltoClef mod, ClientPlayerEntity player, double dx, double dz) {
        double yaw = Math.toRadians(player.getYaw());
        double forward = -Math.sin(yaw) * dx + Math.cos(yaw) * dz;
        double left = Math.cos(yaw) * dx + Math.sin(yaw) * dz;
        var keys = mod.getInputControls();
        if (forward > 0.08) keys.hold(Input.MOVE_FORWARD);
        if (forward < -0.08) keys.hold(Input.MOVE_BACK);
        if (left > 0.08) keys.hold(Input.MOVE_LEFT);
        if (left < -0.08) keys.hold(Input.MOVE_RIGHT);
    }

    private static void release(AltoClef mod) {
        var keys = mod.getInputControls();
        for (Input key : new Input[]{Input.SNEAK, Input.MOVE_FORWARD, Input.MOVE_BACK, Input.MOVE_LEFT, Input.MOVE_RIGHT}) {
            keys.release(key);
        }
    }

    @Override
    protected void onStop(Task interruptTask) {
        stopClimb();
        BlockPlaceHelper.clearQueue();
        BlockPlaceHelper.setWalkToBuild(true);
        release(AltoClef.getInstance());
    }

    @Override
    public boolean isFinished() {
        var mod = AltoClef.getInstance();
        return mod.getWorld() != null && Arrays.asList(blocks).contains(mod.getWorld().getBlockState(target).getBlock());
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof PlaceFromSpotTask task && task.target.equals(target) && task.stand.equals(stand)
                && Arrays.equals(task.blocks, blocks);
    }

    @Override
    protected String toDebugString() {
        return "Place at " + target.toShortString() + " from " + stand.toShortString();
    }
}
