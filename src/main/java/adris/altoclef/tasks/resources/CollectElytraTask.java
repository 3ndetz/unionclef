package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.movement.ExploreOutwardTask;
import adris.altoclef.tasks.movement.GetToAnyBlockTask;
import adris.altoclef.tasks.movement.GetToOuterEndIslandsTask;
import adris.altoclef.tasks.movement.GetWithinRangeOfBlockTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.WorldHelper;
import kaptainwutax.tungsten.helpers.PlayerFit;
import kaptainwutax.tungsten.path.movements.Input;
import net.minecraft.block.Blocks;
import net.minecraft.client.MinecraftClient;
import net.minecraft.entity.decoration.ItemFrameEntity;
import net.minecraft.item.Items;
import net.minecraft.util.hit.EntityHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Set;

/** Collect wings from the treasure room of an End ship. ResourceTask handles the drop. */
public final class CollectElytraTask extends ResourceTask {
    private final GetToOuterEndIslandsTask islands = new GetToOuterEndIslandsTask();
    private final Set<BlockPos> inspected = new HashSet<>();

    public CollectElytraTask(int count) {
        super(Items.ELYTRA, count);
    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        if (WorldHelper.getCurrentDimension() != Dimension.END) return islands;

        var player = mod.getPlayer();
        var frame = mod.getEntityTracker().getTrackedEntities(ItemFrameEntity.class).stream()
                .filter(f -> f.isAlive() && f.getHeldItemStack().isOf(Items.ELYTRA))
                .filter(f -> shipFrame(mod, f.getBlockPos()))
                .min(Comparator.comparingDouble(f -> f.squaredDistanceTo(player)));
        if (frame.isPresent()) return takeWings(mod, frame.get());
        if (!islands.isFinished()) return islands;

        // A ship's bow and brewing stand can load before the frame entity.
        // Leave an already inspected, empty ship out of subsequent searches.
        var marker = mod.getBlockScanner().getNearestBlock(p -> !inspected.contains(p),
                Blocks.DRAGON_WALL_HEAD, Blocks.BREWING_STAND);
        if (marker.isPresent()) {
            BlockPos p = marker.get();
            if (!p.isWithinDistance(player.getPos(), 12)) {
                setDebugState("Approaching an End ship");
                return new GetWithinRangeOfBlockTask(p, 12);
            }
            inspected.add(p.toImmutable());
        }
        setDebugState("Searching the outer islands for an End ship");
        return new ExploreOutwardTask();
    }

    // The vanilla end_city/ship treasure frame has a purpur backing and
    // flanking chests one block down. Check all rotations. Leave ordinary
    // displays alone even if one of them holds a pair of wings.
    private static boolean shipFrame(AltoClef mod, BlockPos pos) {
        var world = mod.getWorld();
        for (Direction back : Direction.Type.HORIZONTAL) {
            if (world.getBlockState(pos.offset(back)).isOf(Blocks.PURPUR_BLOCK)
                    && world.getBlockState(pos.down().offset(back.rotateYClockwise())).isOf(Blocks.CHEST)
                    && world.getBlockState(pos.down().offset(back.rotateYCounterclockwise())).isOf(Blocks.CHEST))
                return true;
        }
        return false;
    }

    private Task takeWings(AltoClef mod, ItemFrameEntity frame) {
        var player = mod.getPlayer();
        Vec3d center = frame.getBoundingBox().getCenter();
        double reach = player.getEntityInteractionRange();
        if (visible(mod, player.getEyePos(), center, reach)) {
            setDebugState("Taking the elytra from the ship frame");
            LookHelper.lookAt(mod, center);
            // The crosshair can still be on a different frame while turning.
            if (MinecraftClient.getInstance().crosshairTarget instanceof EntityHitResult hit
                    && hit.getEntity() == frame && player.getAttackCooldownProgress(0) >= 1
                    && !mod.getFoodChain().isTryingToEat()) {
                mod.getInputControls().tryPress(Input.CLICK_LEFT);
            }
            return null;
        }
        // Baritone RotationUtils.java:234-237 checks a ray from the intended
        // eye position. Only route to landings with an unobstructed click.
        var positions = new ArrayList<BlockPos>();
        BlockPos at = frame.getBlockPos();
        int r = (int) Math.ceil(reach);
        for (BlockPos cell : BlockPos.iterate(at.add(-r, -r, -r), at.add(r, r, r))) {
            Vec3d eye = Vec3d.ofBottomCenter(cell).add(0, 1.62, 0);
            if (eye.squaredDistanceTo(center) <= reach * reach && PlayerFit.standable(mod.getWorld(), cell)
                    && visible(mod, eye, center, reach)) positions.add(cell.toImmutable());
        }
        setDebugState("Entering the ship's treasure room");
        return positions.isEmpty() ? new GetWithinRangeOfBlockTask(at, 2) : new GetToAnyBlockTask(positions);
    }

    private static boolean visible(AltoClef mod, Vec3d eye, Vec3d target, double reach) {
        return eye.squaredDistanceTo(target) <= reach * reach
                && LookHelper.raycast(mod.getPlayer(), eye, target, reach).getType() == HitResult.Type.MISS;
    }

    @Override protected boolean shouldAvoidPickingUp(AltoClef mod) { return false; }
    @Override protected void onResourceStart(AltoClef mod) { inspected.clear(); }
    @Override protected void onResourceStop(AltoClef mod, Task interruptTask) {}
    @Override protected boolean isEqualResource(ResourceTask other) { return other instanceof CollectElytraTask; }
    @Override protected String toDebugStringName() { return "Collecting elytra from an End ship"; }
}
