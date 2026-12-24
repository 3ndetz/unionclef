package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.LookHelper;
import kaptainwutax.tungsten.path.RouteHazards;
import kaptainwutax.tungsten.path.movements.Input;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.SmallFireballEntity;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/**
 * Behind the shield, facing the ball, while a blaze shoots at a body beside a deadly drop.
 *
 * <p>post20 (2026-12-24): bridging at y=65 past the fortress, the bot was hit and set alight three times
 * in ten seconds, and the last ball threw it off the one-wide bridge into the lava sea. The shield was in
 * its hand the whole time: the general shield branch waits for a route that may be cancelled, and a
 * backplace may not. Nothing is cancelled here. The body crouches where it is, which is what holds it at
 * the edge, and goes on when the volley is over. A blocked ball neither pushes nor burns. A blaze's ball
 * cannot be hit back, unlike a ghast's ({@link DeflectFireballTask}).
 */
public class ShieldFireballTask extends Task {

    /** Turning and raising takes a few ticks, and a shield only counts after five. */
    private static final double REACT_TICKS = 20;
    private static final double SCAN_RANGE = 40;
    private static final double MISS_DISTANCE = 1.5;
    /** A longer fall than this costs health and the bridge. post21: 37 blocks onto a forest floor. */
    private static final int SAFE_FALL = 5;
    /** A volley is three balls six ticks apart. */
    private static final long LINGER_MS = 500;

    /** Balls met behind the shield. Read through lavaEntryStats. */
    public static volatile int ballsShielded;

    private int metId = -1;
    private Vec3d from;
    private long seenMs = System.currentTimeMillis();

    /** The blaze ball that lands on the body soonest, or null. */
    private static SmallFireballEntity incoming(AltoClef mod) {
        ClientPlayerEntity player = mod.getPlayer();
        if (player == null || mod.getWorld() == null) return null;
        Vec3d body = player.getBoundingBox().getCenter();
        SmallFireballEntity best = null;
        double soonest = REACT_TICKS;
        for (Entity e : mod.getWorld().getEntities()) {
            if (!(e instanceof SmallFireballEntity ball) || !ball.isAlive()) continue;
            Vec3d to = body.subtract(ball.getBoundingBox().getCenter());
            if (to.lengthSquared() > SCAN_RANGE * SCAN_RANGE) continue;
            Vec3d v = ball.getVelocity();
            double speed = v.length();
            if (speed < 0.05) continue;
            double along = to.dotProduct(v) / speed;
            if (along <= 0 || to.lengthSquared() - along * along > MISS_DISTANCE * MISS_DISTANCE) continue;
            if (along / speed < soonest) {
                soonest = along / speed;
                best = ball;
            }
        }
        return best;
    }

    /** A push would be the end of us here: a ball is coming, there is a shield, and a deadly drop beside. */
    public static boolean needed(AltoClef mod) {
        ClientPlayerEntity player = mod.getPlayer();
        return player.isOnGround() && player.getOffHandStack().isOf(Items.SHIELD)
                && incoming(mod) != null && lethalBeside(mod, player);
    }

    /** Lava or a long drop in one of the eight columns around the feet. */
    public static boolean lethalBeside(AltoClef mod, ClientPlayerEntity player) {
        BlockPos feet = player.getBlockPos();
        BlockPos.Mutable scratch = new BlockPos.Mutable();
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (RouteHazards.lethalColumn(mod.getWorld(), feet.getX() + dx, feet.getY(), feet.getZ() + dz, scratch)
                        || kaptainwutax.tungsten.combat.VoidDetector.fallHeight(
                                Vec3d.ofBottomCenter(feet.add(dx, 0, dz)), mod.getWorld()) > SAFE_FALL) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void hold(AltoClef mod) {
        kaptainwutax.tungsten.task.DriverHold.hold(2);
        var in = mod.getInputControls();
        in.release(Input.MOVE_FORWARD);
        in.release(Input.MOVE_BACK);
        in.release(Input.MOVE_LEFT);
        in.release(Input.MOVE_RIGHT);
        in.release(Input.JUMP);
        in.release(Input.SPRINT);
        in.release(Input.CLICK_LEFT);
        in.hold(Input.SNEAK);
    }

    @Override
    protected void onStart() {
        hold(AltoClef.getInstance());
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        hold(mod);
        setDebugState("Shield up against a blaze");
        SmallFireballEntity ball = incoming(mod);
        if (ball != null) {
            seenMs = System.currentTimeMillis();
            from = ball.getBoundingBox().getCenter();
            if (metId != ball.getId()) {
                metId = ball.getId();
                ballsShielded++;
            }
        }
        if (from != null) LookHelper.lookAt(mod, from);
        // The main hand is asked first: a block, a pearl or a bucket in it would be used instead.
        AbstractKillEntityTask.equipWeapon(mod);
        var main = mod.getPlayer().getMainHandStack();
        if (main.isEmpty() || main.isIn(ItemTags.SWORDS) || main.isIn(ItemTags.AXES) || main.isIn(ItemTags.PICKAXES)) {
            mod.getInputControls().hold(Input.CLICK_RIGHT);
        } else {
            mod.getInputControls().release(Input.CLICK_RIGHT);
        }
        return null;
    }

    @Override
    public boolean isFinished() {
        return System.currentTimeMillis() - seenMs > LINGER_MS;
    }

    @Override
    protected void onStop(Task interruptTask) {
        kaptainwutax.tungsten.task.DriverHold.release();
        AltoClef.getInstance().getInputControls().release(Input.CLICK_RIGHT);
        AltoClef.getInstance().getInputControls().release(Input.SNEAK);
    }

    @Override
    protected boolean isEqual(Task other) {
        return other == this;   // one task per volley, as in DeflectFireballTask
    }

    @Override
    protected String toDebugString() {
        return "Shielding against a blaze";
    }
}
