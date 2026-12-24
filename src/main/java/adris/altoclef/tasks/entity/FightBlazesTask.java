package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.tasks.movement.CombatShelterTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.LookHelper;
import kaptainwutax.tungsten.path.movements.Input;
import net.minecraft.block.AbstractFireBlock;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.ItemEntity;
import net.minecraft.entity.mob.BlazeEntity;
import net.minecraft.entity.projectile.SmallFireballEntity;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Blazes on our own floor: strike while they are dark, stand behind the shield while they fire.
 *
 * <p>A blaze lights up 60 ticks before its volley, shoots three balls six ticks apart, goes dark and
 * rests for 100 (BlazeEntity.ShootFireballGoal). The light is what the client sees as burning. post26,
 * 2026-12-24, met four of them at the spawner from behind walls with a gap at foot height: the balls came
 * in through the gap, and one blaze was dead for 69 health in four and a half minutes.
 *
 * <p>On a bridge or a ledge the feet stay where they are, crouched, and only a blaze in reach is struck:
 * the same day the general kill task took a blaze at the end of a bridge and walked off it, 42 blocks.
 */
public class FightBlazesTask extends Task {

    private static final double SCAN_RANGE = 16, REACHABLE = 7, OTHERS = 6;
    /** The volley comes at 60; the shield has to be up by then, and the server is a few ticks ahead. */
    private static final int SHIELD_FROM = 42, AFTERGLOW_TICKS = 10;
    private static final int IDLE_TICKS = 160, NOBODY_TICKS = 40;
    private static final double[] BODY = {0.9, 1.3, 0.5, 1.6};

    /** Blows struck and ticks behind the shield. Read through lavaEntryStats. */
    public static volatile int blows, shieldTicks;

    private final Map<Integer, Integer> lit = new HashMap<>();
    private int afterglow, idle;
    private Vec3d from;
    private boolean done;
    /** Behind walls with one opening: the feet stay, and this is where the opening is. Null in the open. */
    private final Vec3d opening;

    public FightBlazesTask() {
        this(null);
    }

    public FightBlazesTask(Vec3d opening) {
        this.opening = opening;
    }

    /** Ticks since the last blow. */
    public int idleTicks() {
        return idle;
    }

    private static List<BlazeEntity> blazes(AltoClef mod, double range) {
        List<BlazeEntity> found = new ArrayList<>();
        ClientPlayerEntity player = mod.getPlayer();
        for (Entity e : mod.getWorld().getEntities()) {
            if (e instanceof BlazeEntity blaze && blaze.isAlive() && blaze.distanceTo(player) <= range
                    && player.canSee(blaze)) found.add(blaze);
        }
        found.sort(java.util.Comparator.comparingDouble(b -> b.squaredDistanceTo(player)));
        return found;
    }

    private static boolean onOurFloor(ClientPlayerEntity player, BlazeEntity blaze) {
        double dy = blaze.getY() - player.getY();
        return dy > -1.5 && dy < 2.5 && blaze.distanceTo(player) <= REACHABLE;
    }

    /** One of them within a few steps on floor we can walk, a shield, room to stand, and nobody else near. */
    public static boolean worthIt(AltoClef mod) {
        ClientPlayerEntity player = mod.getPlayer();
        if (!player.isAlive() || !player.isOnGround() || player.isTouchingWater() || player.isInLava()
                || !player.getOffHandStack().isOf(Items.SHIELD) || mod.getFoodChain().isTryingToEat()) return false;
        boolean room = room(mod, player);
        boolean target = false;
        for (BlazeEntity b : blazes(mod, REACHABLE)) {
            target |= CombatShelterTask.visiblePoint(player, b, BODY) != null
                    || room && onOurFloor(player, b) && walkable(mod, b.getX(), b.getZ());
        }
        if (!target) return false;
        for (var e : new ArrayList<>(mod.getEntityTracker().getTrackedHostiles())) {
            if (!(e instanceof BlazeEntity) && e.isAlive() && e.distanceTo(player) < OTHERS) return false;
        }
        return true;
    }

    /** Not on a bridge or a narrow lip: a step or a hit from the side would be the end there. */
    private static boolean room(AltoClef mod, ClientPlayerEntity player) {
        World world = mod.getWorld();
        BlockPos feet = player.getBlockPos();
        int floor = 0;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (!open(world, feet.add(dx, -1, dz)) || !open(world, feet.add(dx, 0, dz))) floor++;
            }
        }
        return floor >= 7;
    }

    private static boolean open(World world, BlockPos cell) {
        return world.getBlockState(cell).getCollisionShape(world, cell).isEmpty();
    }

    /** Floor all the way in a straight line, headroom over it, no fire and no lava on it. */
    private static boolean walkable(AltoClef mod, double x, double z) {
        ClientPlayerEntity player = mod.getPlayer();
        World world = mod.getWorld();
        double dx = x - player.getX(), dz = z - player.getZ(), length = Math.hypot(dx, dz);
        for (double at = 0.4; at < length - 1.5; at += 0.4) {
            BlockPos cell = BlockPos.ofFloored(player.getX() + dx * at / length, player.getY() + 0.01,
                    player.getZ() + dz * at / length);
            if (cell.equals(player.getBlockPos())) continue;
            if (!open(world, cell) || !open(world, cell.up()) || open(world, cell.down())
                    || world.getBlockState(cell).getBlock() instanceof AbstractFireBlock
                    || !world.getFluidState(cell).isEmpty()) return false;
        }
        return true;
    }

    private static Vec3d ballComing(AltoClef mod) {
        Vec3d body = mod.getPlayer().getBoundingBox().getCenter();
        for (Entity e : mod.getWorld().getEntities()) {
            if (!(e instanceof SmallFireballEntity ball) || !ball.isAlive()) continue;
            Vec3d at = ball.getBoundingBox().getCenter(), to = body.subtract(at);
            Vec3d v = ball.getVelocity();
            if (to.length() < 14 && v.length() > 0.05 && to.normalize().dotProduct(v.normalize()) > 0.9) return at;
        }
        return null;
    }

    @Override
    protected void onStart() {
        lit.clear();
        afterglow = idle = 0;
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        ClientPlayerEntity player = mod.getPlayer();
        kaptainwutax.tungsten.task.DriverHold.hold(2);
        List<BlazeEntity> seen = blazes(mod, SCAN_RANGE);
        idle++;
        boolean room = opening == null && room(mod, player), crouch = opening == null && !room;
        BlazeEntity firing = null;
        for (BlazeEntity b : seen) {
            if (b.isOnFire()) {
                int since = lit.merge(b.getId(), 1, Integer::sum);
                if (since >= SHIELD_FROM && (firing == null || since > lit.get(firing.getId()))) firing = b;
            } else {
                // Its last ball is still in the air.
                Integer was = lit.remove(b.getId());
                if (was != null && was > SHIELD_FROM) afterglow = AFTERGLOW_TICKS;
            }
        }
        Vec3d ball = ballComing(mod);
        if (ball != null) from = ball;
        else if (firing != null) from = firing.getEyePos();
        else if (opening != null) from = opening;
        if (afterglow > 0) afterglow--;
        if (ball != null || firing != null || afterglow > 0) {
            stand(mod);
            if (crouch) mod.getInputControls().hold(Input.SNEAK);
            shield(mod);
            setDebugState("Behind the shield, " + seen.size() + " blazes");
            return null;
        }
        mod.getInputControls().release(Input.CLICK_RIGHT);

        for (BlazeEntity b : seen) {
            Vec3d aim = CombatShelterTask.visiblePoint(player, b, BODY);
            if (aim == null) continue;
            stand(mod);
            if (crouch) mod.getInputControls().hold(Input.SNEAK);
            setDebugState("Striking a blaze");
            if (AbstractKillEntityTask.equipWeapon(mod)) return null;
            LookHelper.lookAt(mod, aim);
            if (player.getAttackCooldownProgress(0) >= 1 && !player.isUsingItem()
                    && mod.getControllerExtras().attackIfTargeted(b)) {
                blows++;
                idle = 0;
            }
            return null;
        }
        Entity goal = room ? rod(mod) : null;
        for (BlazeEntity b : seen) {
            if (goal == null && room && onOurFloor(player, b) && walkable(mod, b.getX(), b.getZ())) goal = b;
        }
        if (goal == null) {
            stand(mod);
            if (crouch) mod.getInputControls().hold(Input.SNEAK);
            shield(mod);
            setDebugState("No blaze within a few steps");
            if (idle > NOBODY_TICKS && opening == null) done = true;
            return null;
        }
        setDebugState(goal instanceof ItemEntity ? "Picking up the rod" : "Going for a blaze");
        AbstractKillEntityTask.equipWeapon(mod);
        LookHelper.lookAt(mod, goal.getBoundingBox().getCenter());
        var keys = mod.getInputControls();
        double yaw = Math.toRadians(player.getYaw());
        double dx = goal.getX() - player.getX(), dz = goal.getZ() - player.getZ();
        double facing = (-Math.sin(yaw) * dx + Math.cos(yaw) * dz) / Math.max(0.01, Math.hypot(dx, dz));
        if (facing > 0.95) keys.hold(Input.MOVE_FORWARD);
        else keys.release(Input.MOVE_FORWARD);
        if (idle > IDLE_TICKS) done = true;
        return null;
    }

    private static Entity rod(AltoClef mod) {
        for (Entity e : mod.getWorld().getEntities()) {
            if (e instanceof ItemEntity item && item.getStack().isOf(Items.BLAZE_ROD) && item.distanceTo(mod.getPlayer()) < 6
                    && Math.abs(item.getY() - mod.getPlayer().getY()) < 1 && walkable(mod, item.getX(), item.getZ())) return item;
        }
        return null;
    }

    private static void stand(AltoClef mod) {
        var keys = mod.getInputControls();
        for (Input i : List.of(Input.MOVE_FORWARD, Input.MOVE_BACK, Input.MOVE_LEFT, Input.MOVE_RIGHT, Input.JUMP,
                Input.SPRINT, Input.SNEAK, Input.CLICK_LEFT)) keys.release(i);
    }

    private void shield(AltoClef mod) {
        shieldTicks++;
        if (from != null) LookHelper.lookAt(mod, from);
        // The main hand is asked first, and a block in it would be placed.
        AbstractKillEntityTask.equipWeapon(mod);
        var main = mod.getPlayer().getMainHandStack();
        if (main.isEmpty() || main.isIn(ItemTags.SWORDS) || main.isIn(ItemTags.AXES) || main.isIn(ItemTags.PICKAXES)) {
            mod.getInputControls().hold(Input.CLICK_RIGHT);
        } else {
            mod.getInputControls().release(Input.CLICK_RIGHT);
        }
    }

    @Override
    public boolean isFinished() {
        return done;
    }

    @Override
    protected void onStop(Task interruptTask) {
        AltoClef mod = AltoClef.getInstance();
        kaptainwutax.tungsten.task.DriverHold.release();
        stand(mod);
        mod.getInputControls().release(Input.CLICK_RIGHT);
    }

    @Override
    protected boolean isEqual(Task other) {
        return other == this;
    }

    @Override
    protected String toDebugString() {
        return "Fighting blazes";
    }
}
