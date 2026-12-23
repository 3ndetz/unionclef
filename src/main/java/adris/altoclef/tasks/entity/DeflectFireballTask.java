package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.LookHelper;
import kaptainwutax.tungsten.combat.CombatPrimitives;
import kaptainwutax.tungsten.path.movements.Input;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.projectile.FireballEntity;
import net.minecraft.util.math.Vec3d;

/**
 * A ghast's fireball is about to hit the body: stand, look at the ball, hit it back.
 *
 * <p>fed_2 (2026-12-23): two balls in three seconds, the second threw the body off the lip of its own
 * bridge into the lava lake with 14 pearls. The old answer looked at the GHAST and clicked if the
 * crosshair happened to be on the ball, and did not look at all while a bridge block was being placed.
 * A ball crosses the three blocks of a melee reach in about two ticks, so the aim has to be on it
 * before it gets there. PlayerEntity.attack sends it where the player looks, back along its own line,
 * and needs no charged swing for that.
 */
public class DeflectFireballTask extends Task {

    /** Ticks before the impact at which the body stops what it does. */
    private static final double REACT_TICKS = 14;
    private static final double SCAN_RANGE = 40;
    /** The blast reaches two blocks from where the ball lands. */
    private static final double MISS_DISTANCE = 2.5;
    private static final double MAX_ANGLE = 12;
    /** The ball is gone, the next one is seconds away. */
    private static final long LINGER_MS = 150;

    /** Balls met, clicks sent. Read through lavaEntryStats. */
    public static volatile int fireballsMet, fireballHits;

    private int metId = -1;
    private int hitId = -1;
    private long seenMs = System.currentTimeMillis();

    /** The ball that lands on the body soonest, or null. */
    public static FireballEntity incoming(AltoClef mod) {
        ClientPlayerEntity player = mod.getPlayer();
        if (player == null || mod.getWorld() == null) return null;
        Vec3d body = player.getBoundingBox().getCenter();
        FireballEntity best = null;
        double soonest = REACT_TICKS;
        for (Entity e : mod.getWorld().getEntities()) {
            if (!(e instanceof FireballEntity ball) || !ball.isAlive()) continue;
            Vec3d to = body.subtract(ball.getBoundingBox().getCenter());
            if (to.lengthSquared() > SCAN_RANGE * SCAN_RANGE) continue;
            Vec3d v = ball.getVelocity();
            double speed = v.length();
            double along = speed < 0.05 ? 0 : to.dotProduct(v) / speed;
            trace(ball, to.length(), speed, along, player);
            if (speed < 0.05) continue;
            if (along <= 0) continue;   // passed, or already on its way back
            if (to.lengthSquared() - along * along > MISS_DISTANCE * MISS_DISTANCE) continue;
            double ticks = along / speed;
            if (ticks < soonest) {
                soonest = ticks;
                best = ball;
            }
        }
        return best;
    }

    private static long tracedTick = -1;

    /** One line per tick of a ball's flight, for the log. */
    private static void trace(FireballEntity ball, double dist, double speed, double along, ClientPlayerEntity player) {
        if (!kaptainwutax.tungsten.TungstenConfig.get().verboseDebugLogging) return;
        long tick = ball.getEntityWorld().getTime();
        if (tick == tracedTick) return;
        tracedTick = tick;
        Vec3d look = player.getRotationVec(1.0f);
        Vec3d to = ball.getBoundingBox().getCenter().subtract(player.getEyePos()).normalize();
        adris.altoclef.Debug.logMessage(String.format(java.util.Locale.ROOT,
                "BALL %d t=%d ms=%d age=%d dist=%.1f speed=%.2f miss=%.1f look=%.0f body=%.2f,%.2f,%.2f v=%.2f,%.2f,%.2f ground=%b",
                ball.getId(), tick, System.currentTimeMillis() % 100000, ball.age, dist, speed,
                Math.sqrt(Math.max(0, dist * dist - along * along)),
                Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, look.dotProduct(to))))),
                player.getX(), player.getY(), player.getZ(),
                player.getVelocity().x, player.getVelocity().y, player.getVelocity().z, player.isOnGround()));
    }

    @Override
    protected void onStart() {
        hold(AltoClef.getInstance());
    }

    /** Sneak keeps a body on the lip of a bridge where it is (PlayerEntity.adjustMovementForSneaking). */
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
        in.release(Input.CLICK_RIGHT);
        in.hold(Input.SNEAK);
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        hold(mod);
        setDebugState("Hitting a fireball back");
        FireballEntity ball = incoming(mod);
        if (ball == null) return null;
        seenMs = System.currentTimeMillis();
        if (metId != ball.getId()) {
            metId = ball.getId();
            fireballsMet++;
        }
        // The ball leaves along the look the SERVER has, and that is the one sent last tick: a click in
        // the tick of the turn sent it on past the body. Without a tick to spare, any direction will do.
        boolean aimed = aimedAt(mod.getPlayer(), ball);
        LookHelper.lookAt(mod, ball.getBoundingBox().getCenter());
        if (!inReach(mod, ball)) return null;
        boolean last = ball.getBoundingBox().getCenter().distanceTo(mod.getPlayer().getEyePos())
                < (serverLead(mod) + 1.5) * ball.getVelocity().length();
        // Again every tick until it has turned: one click too early costs nothing.
        if ((aimed || last) && CombatPrimitives.hasLineOfSight(mod.getPlayer(), ball)) {
            if (hitId != ball.getId()) fireballHits++;
            hitId = ball.getId();
            if (kaptainwutax.tungsten.TungstenConfig.get().verboseDebugLogging) {
                adris.altoclef.Debug.logMessage("BALL HIT " + hitId + " t=" + ball.getEntityWorld().getTime());
            }
            CombatPrimitives.attack(mod.getPlayer(), ball);
        }
        return null;
    }

    /**
     * Ticks the server's ball is ahead of the drawn one: the client's own tick, and the way there.
     * nav_ghast_bridge 2026-12-23: drawn at 4.7 blocks, gone off on the body in the next tick, at 1.2 a tick.
     */
    private static int serverLead(AltoClef mod) {
        var net = mod.getPlayer().networkHandler;
        var entry = net == null ? null : net.getPlayerListEntry(mod.getPlayer().getUuid());
        int ms = entry == null ? 0 : entry.getLatency();
        return 1 + Math.min(4, Math.max(1, (int) Math.ceil(ms / 50.0)));
    }

    /** Within a melee reach where the server has it now, not where it is drawn. */
    private static boolean inReach(AltoClef mod, FireballEntity ball) {
        Vec3d eye = mod.getPlayer().getEyePos();
        Vec3d v = ball.getVelocity();
        for (int i = 0; i <= serverLead(mod); i++) {
            var box = ball.getBoundingBox().offset(v.multiply(i));
            double dx = Math.max(0, Math.max(box.minX - eye.x, eye.x - box.maxX));
            double dy = Math.max(0, Math.max(box.minY - eye.y, eye.y - box.maxY));
            double dz = Math.max(0, Math.max(box.minZ - eye.z, eye.z - box.maxZ));
            if (dx * dx + dy * dy + dz * dz <= CombatPrimitives.MELEE_REACH * CombatPrimitives.MELEE_REACH) return true;
        }
        return false;
    }

    private static boolean aimedAt(ClientPlayerEntity player, FireballEntity ball) {
        Vec3d to = ball.getBoundingBox().getCenter().subtract(player.getEyePos()).normalize();
        return player.getRotationVec(1.0f).dotProduct(to) >= Math.cos(Math.toRadians(MAX_ANGLE));
    }

    @Override
    public boolean isFinished() {
        return System.currentTimeMillis() - seenMs > LINGER_MS;
    }

    @Override
    protected void onStop(Task interruptTask) {
        kaptainwutax.tungsten.task.DriverHold.release();
        AltoClef.getInstance().getInputControls().release(Input.SNEAK);
    }

    @Override
    protected boolean isEqual(Task other) {
        // One task per volley. Equal to the finished one before it, setTask kept that one and it was
        // over before its first tick: only the first ball of nav_ghast_bridge was ever met.
        return other == this;
    }

    @Override
    protected String toDebugString() {
        return "Deflecting a fireball";
    }
}
