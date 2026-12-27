package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.ItemTarget;
import adris.altoclef.util.MiningRequirement;
import adris.altoclef.util.helpers.StorageHelper;
import net.minecraft.item.Item;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;

public class GetBuildingMaterialsTask extends Task {
    private final int _count;

    public GetBuildingMaterialsTask(int count) {
        _count = count;
    }

    @Override
    protected void onStart() {

    }

    @Override
    protected Task onTick() {
        Item[] throwaways = StorageHelper.getBuildingMaterials();
        return new MineAndCollectTask(new ItemTarget[]{new ItemTarget(throwaways, _count)}, MiningRequirement.WOOD)
                .withTargetFilter(GetBuildingMaterialsTask::dry);
    }

    /**
     * Rock and dirt lie about everywhere, so none of it is worth digging out of the water. Afloat a block
     * takes up to twenty-five times as long and each wave carries the aim off it: post67 (2026-12-27)
     * got twenty blocks out of a pond in three minutes with a mountain beside it, post66 got none in
     * eight. Baritone will not break a block with water over or beside it either
     * (MovementHelper.avoidBreaking).
     */
    private static boolean dry(BlockPos pos) {
        var world = AltoClef.getInstance().getWorld();
        if (world == null) return true;
        for (Direction side : Direction.values()) {
            if (side != Direction.DOWN && !world.getFluidState(pos.offset(side)).isEmpty()) return false;
        }
        return true;
    }

    @Override
    protected void onStop(Task interruptTask) {

    }

    @Override
    protected boolean isEqual(Task other) {
        if (other instanceof GetBuildingMaterialsTask task) {
            return task._count == _count;
        }
        return false;
    }

    @Override
    public boolean isFinished() {
        return StorageHelper.getBuildingMaterialCount() >= _count;
    }

    @Override
    protected String toDebugString() {
        return "Collecting " + _count + " building materials.";
    }
}
