package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.control.Nav;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.TungstenHelper;
import kaptainwutax.tungsten.TungstenModDataContainer;
import kaptainwutax.tungsten.helpers.BlockPlaceHelper;
import kaptainwutax.tungsten.path.movements.Input;
import kaptainwutax.tungsten.task.BlockPathWalker;
import kaptainwutax.tungsten.task.FastNavigator;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.Registries;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Wall the body in where it stands, eat and heal behind the walls, then come out.
 *
 * <p>The answer for a hurt body that can neither win nor get away: arrows outrun a sprint, and a
 * route out of a fortress corridor is walked slower than a wither skeleton walks it. In the
 * 2026-12-22 replays both deaths were a flight that got nowhere, with hundreds of netherrack and
 * 23 berries in the pack. {@link NightShelterTask} digs three down into soft ground and takes its
 * time; this one needs no pickaxe, no particular floor and about eight blocks.
 *
 * <p>Four walls two high. Terrain counts as wall. The roof is only added when something is there to
 * place it against: from inside, the top face of a two-high wall is out of sight, and what kills us
 * here walks or shoots flat.
 */
public class CombatShelterTask extends Task {

    /** Two layers of four. The caller checks the pack for this many before starting. */
    public static final int BLOCKS_NEEDED = 8;
    private static final int BUILD_TIMEOUT_TICKS = 200;
    /** Regeneration at 18+ food is a point every 4 s; three missed ones mean it is not coming. */
    private static final int NO_HEAL_TIMEOUT_TICKS = 300;
    private static final int MAX_HOLD_TICKS = 2400;
    /** The body is 0.6 wide: further off centre than 0.2 it overlaps a wall cell. */
    private static final double CENTRED = 0.18;

    public static volatile int started, sealedCount, gaveUp;
    private static volatile boolean holding, sealed;

    private final Vec3d threat;
    private BlockPos feet;
    private int buildTicks, holdTicks, noHealTicks;
    private float bestHealth;
    private boolean everSealed, done, mobInTheWay;

    /** @param threat where the worst of it comes from; that side is walled first. May be null. */
    public CombatShelterTask(Vec3d threat) {
        this.threat = threat;
    }

    /** The body is being walled in or sits behind its walls: not stuck, not free to wander off. */
    public static boolean holding() {
        return holding;
    }

    /** Nothing that walks can touch the body: near mobs are no reason not to eat. */
    public static boolean sealed() {
        return sealed;
    }

    /** Did the walls ever close? A caller should not start over at once if they did not. */
    public boolean everSealed() {
        return everSealed;
    }

    /**
     * Every cell still open has a mob standing in it. No block goes in there, so the caller should
     * let the sword clear it.
     */
    public boolean mobInTheWay() {
        return mobInTheWay;
    }

    @Override
    protected void onStart() {
        started++;
        holding = true;
        sealed = false;
        feet = null;
        buildTicks = holdTicks = noHealTicks = 0;
        bestHealth = 0;
        // The flight this replaces still owns the legs, the aim and maybe a queued dig.
        Nav.cancel();
        FastNavigator.stop();
        BlockPathWalker.stop();
        TungstenHelper.stop();
        TungstenModDataContainer.EXECUTOR.cancelBlockWork();
        BlockPlaceHelper.clearQueue();
        BlockPlaceHelper.setWalkToBuild(false);
        BlockPlaceHelper.setFastAim(true);
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        ClientPlayerEntity player = mod.getPlayer();
        World world = mod.getWorld();
        holding = true;
        BlockPos here = player.getBlockPos();
        if (feet == null || (!here.equals(feet) && player.isOnGround())) {
            // Knocked out of the cell: the walls belong around the body, not around the plan.
            feet = here.toImmutable();
            BlockPlaceHelper.clearQueue();
        }

        List<BlockPos> open = openCells(world);
        sealed = open.isEmpty() && here.equals(feet);
        List<BlockPos> free = new ArrayList<>(open);
        free.removeIf(cell -> !world.getEntitiesByClass(LivingEntity.class, new Box(cell),
                e -> e != player && e.isAlive()).isEmpty());
        mobInTheWay = !open.isEmpty() && free.isEmpty();
        if (!sealed) {
            if (++buildTicks > BUILD_TIMEOUT_TICKS) {
                gaveUp++;
                done = true;
                setDebugState("Could not close the walls");
                return null;
            }
            centre(mod, player);
            if (mobInTheWay) {
                BlockPlaceHelper.clearQueue();
                setDebugState("A mob stands where the wall goes");
                return null;
            }
            if (BlockPlaceHelper.queued() == 0 && !free.isEmpty()) {
                if (!BlockPlaceHelper.equipThrowaway(player)) {
                    gaveUp++;
                    done = true;
                    return null;
                }
                BlockPlaceHelper.beginBatch(free, heldBlock(player));
            }
            setDebugState("Walling in, " + open.size() + " to go");
            return null;
        }

        releaseLegs(mod);
        if (!everSealed) {
            everSealed = true;
            sealedCount++;
            Debug.logMessage("Walled in at " + feet.toShortString() + " with "
                    + Math.round(player.getHealth()) + " health after " + buildTicks + " ticks");
        }
        buildTicks = 0;
        BlockPos roof = feet.up(2);
        if (world.getBlockState(roof).isReplaceable() && BlockPlaceHelper.queued() == 0
                && holdTicks < 40 && !mod.getFoodChain().isTryingToEat()
                && BlockPlaceHelper.canSeePlacementFace(roof) && BlockPlaceHelper.equipThrowaway(player)) {
            BlockPlaceHelper.beginBatch(List.of(roof), heldBlock(player));
        }
        holdTicks++;
        if (player.getHealth() > bestHealth) {
            bestHealth = player.getHealth();
            noHealTicks = 0;
        } else {
            noHealTicks++;
        }
        if (player.getHealth() >= player.getMaxHealth() - 2 || holdTicks > MAX_HOLD_TICKS
                || (noHealTicks > NO_HEAL_TIMEOUT_TICKS && !mod.getFoodChain().isTryingToEat())) {
            done = true;
        }
        setDebugState("Healing behind the walls");
        return null;
    }

    private static String heldBlock(ClientPlayerEntity player) {
        return Registries.ITEM.getId(player.getMainHandStack().getItem()).toString();
    }

    /** Wall cells still open: the threatened side first, and the lower one before the one on it. */
    private List<BlockPos> openCells(World world) {
        List<Direction> sides = new ArrayList<>(List.of(
                Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST));
        if (threat != null) {
            double tx = threat.x - feet.getX() - 0.5, tz = threat.z - feet.getZ() - 0.5;
            sides.sort(Comparator.comparingDouble(d -> -(d.getOffsetX() * tx + d.getOffsetZ() * tz)));
        }
        List<BlockPos> open = new ArrayList<>();
        for (Direction side : sides) {
            for (int dy = 0; dy < 2; dy++) {
                BlockPos cell = feet.offset(side).up(dy);
                if (world.getBlockState(cell).getCollisionShape(world, cell).isEmpty()) open.add(cell);
            }
        }
        return open;
    }

    /** The camera belongs to the placing aim, so the keys are chosen for wherever it points. */
    private void centre(AltoClef mod, ClientPlayerEntity player) {
        releaseLegs(mod);
        double dx = feet.getX() + 0.5 - player.getX(), dz = feet.getZ() + 0.5 - player.getZ();
        if (Math.abs(dx) < CENTRED && Math.abs(dz) < CENTRED) return;
        double yaw = Math.toRadians(player.getYaw());
        double forward = -Math.sin(yaw) * dx + Math.cos(yaw) * dz;
        double left = Math.cos(yaw) * dx + Math.sin(yaw) * dz;
        var keys = mod.getInputControls();
        keys.hold(Input.SNEAK);
        if (forward > 0.08) keys.hold(Input.MOVE_FORWARD);
        if (forward < -0.08) keys.hold(Input.MOVE_BACK);
        if (left > 0.08) keys.hold(Input.MOVE_LEFT);
        if (left < -0.08) keys.hold(Input.MOVE_RIGHT);
    }

    private static void releaseLegs(AltoClef mod) {
        var keys = mod.getInputControls();
        keys.release(Input.SNEAK);
        keys.release(Input.MOVE_FORWARD);
        keys.release(Input.MOVE_BACK);
        keys.release(Input.MOVE_LEFT);
        keys.release(Input.MOVE_RIGHT);
    }

    @Override
    protected void onStop(Task interruptTask) {
        holding = false;
        sealed = false;
        BlockPlaceHelper.clearQueue();
        BlockPlaceHelper.setWalkToBuild(true);
        BlockPlaceHelper.setFastAim(false);
        releaseLegs(AltoClef.getInstance());
    }

    @Override
    public boolean isFinished() {
        return done;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other == this;
    }

    @Override
    protected String toDebugString() {
        return "Taking cover to heal";
    }
}
