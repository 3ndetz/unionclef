package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.resources.GetBuildingMaterialsTask;
import adris.altoclef.tasks.speedrun.beatgame.BeatMinecraftTask;
import adris.altoclef.tasks.resources.KillEndermanTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.ProjectileHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.WorldHelper;
import kaptainwutax.tungsten.helpers.PlayerFit;
import net.minecraft.block.Blocks;
import net.minecraft.util.hit.HitResult;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

public class GetToOuterEndIslandsTask extends Task {
    public final int END_ISLAND_START_RADIUS = 800;
    private Task _beatTheGame;
    private ThrowEnderPearlSimpleProjectileTask _crossing;

    private static boolean clearToGate(AltoClef mod, Vec3d origin, BlockPos gate) {
        var hit = LookHelper.raycast(mod.getPlayer(), origin, Vec3d.ofCenter(gate), 5);
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(gate);
    }

    // GetToBlockProcess.java:94,201-208 combines possible destinations before
    // searching. A gateway needs a clear throw through the bedrock frame.
    // In end_gateway the old first choice was inside the floor at y=74.
    // Real gateways can hang above the island, so keep bridge destinations
    // when there is no supported stance beside the opening.
    private Task approach(AltoClef mod, BlockPos gate) {
        var player = mod.getPlayer();
        var world = mod.getWorld();
        List<BlockPos> floor = new ArrayList<>();
        List<BlockPos> bridge = new ArrayList<>();
        for (int dy = -1; dy <= 0; dy++) {
            for (int dx = -3; dx <= 3; dx++) {
                for (int dz = -3; dz <= 3; dz++) {
                    int radiusSq = dx * dx + dz * dz;
                    if (radiusSq < 4 || radiusSq > 9) continue;
                    BlockPos cell = gate.add(dx, dy, dz);
                    boolean supported = PlayerFit.standable(world, cell);
                    if (!supported && (!world.getBlockState(cell.down()).isReplaceable()
                            || !PlayerFit.passableAt(world, cell, cell.getY()))) continue;
                    if (supported && cell.equals(player.getBlockPos())) {
                        if (!clearToGate(mod, ProjectileHelper.getThrowOrigin(player), gate)) continue;
                        if (!player.isOnGround() || player.getVelocity().horizontalLengthSquared() > 0.01) {
                            setDebugState("Settling beside the gateway");
                            return null;
                        }
                        setDebugState("Throwing the pearl through the gateway");
                        _crossing = new ThrowEnderPearlSimpleProjectileTask(gate);
                        return _crossing;
                    }
                    double y = supported ? PlayerFit.supportTop(world, cell) : cell.getY();
                    Vec3d origin = new Vec3d(cell.getX() + 0.5,
                            y + player.getEyeHeight(net.minecraft.entity.EntityPose.STANDING) - 0.1,
                            cell.getZ() + 0.5);
                    if (clearToGate(mod, origin, gate)) (supported ? floor : bridge).add(cell);
                }
            }
        }
        if (floor.isEmpty() && bridge.isEmpty()) {
            setDebugState("No open line to the gateway");
            return null;
        }
        if (floor.isEmpty()) {
            int needed = bridge.stream().mapToInt(cell -> cell.getManhattanDistance(player.getBlockPos()))
                    .min().orElse(0);
            if (StorageHelper.getBuildingMaterialCount() < needed) {
                setDebugState("Getting gateway bridge materials");
                return new GetBuildingMaterialsTask(needed);
            }
        }
        setDebugState("Approaching the gateway");
        return new GetToAnyBlockTask(floor.isEmpty() ? bridge : floor);
    }

    @Override
    protected void onStart() {
        AltoClef mod = AltoClef.getInstance();
        mod.getBehaviour().push();
        // BlockScanner doesn't need trackBlock - scanning is automatic
        _beatTheGame = null;
        _crossing = null;
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        // A successful throw consumes the last pearl before the server moves us.
        if (_crossing != null && !_crossing.isFinished()) return _crossing;
        _crossing = null;
        if (WorldHelper.getCurrentDimension() == Dimension.END
                && mod.getBlockScanner().anyFound(Blocks.END_GATEWAY)) {
            if (!mod.getItemStorage().hasItemInventoryOnly(Items.ENDER_PEARL)) {
                setDebugState("Getting an ender pearl");
                // The catalogue supplier heads to the Nether when no target
                // is loaded. On the main island the next spawn is local.
                return new KillEndermanTask(1, true);
            }
            Optional<BlockPos> gatewayOpt = mod.getBlockScanner().getNearestBlock(Blocks.END_GATEWAY);
            if (!gatewayOpt.isPresent()) {
                setDebugState("Waiting for END_GATEWAY position...");
                return null;
            }
            return approach(mod, gatewayOpt.get());
        }
        setDebugState("Beating the Game to get to an end gateway");
        // Use the same portal search and survival kit as @gamer. A ship
        // request can reach this branch before the first End gateway exists.
        if (_beatTheGame == null) _beatTheGame = new BeatMinecraftTask(mod);
        return _beatTheGame;
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef mod = AltoClef.getInstance();
        // BlockScanner doesn't need stopTracking
        mod.getBehaviour().pop();
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof GetToOuterEndIslandsTask;
    }

    @Override
    public boolean isFinished() {
        return WorldHelper.getCurrentDimension() == Dimension.END &&
                !WorldHelper.inRangeXZ(new Vec3d(0, 64, 0), AltoClef.getInstance().getPlayer().getPos(), END_ISLAND_START_RADIUS);
    }

    @Override
    protected String toDebugString() {
        return "Going to outer end islands";
    }

}
