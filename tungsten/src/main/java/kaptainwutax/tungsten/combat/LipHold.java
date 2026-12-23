package kaptainwutax.tungsten.combat;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.option.GameOptions;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * A backplace leans the body out over the edge, and only SNEAK keeps it there. Whoever takes the route
 * away in that moment (a new goal, a stop, a fresh queue whose first tick clears every key) lets go of
 * the key as well. post12 replay 2, 2026-12-23: the task switched to a nether portal it had just seen
 * while the bot was bridging at (77,74,192), and it fell 45 blocks into the lava at full health.
 *
 * <p>baritone never cancels there: MovementTraverse.java:365-369 (safeToCancel) and
 * PathingBehavior.java:322 (cancelSegmentIfSafe). Here many callers stop the queue, so the footing is
 * kept in one place instead: sneak stays down, and with no other direction pressed the body steps back
 * until its centre is over a block again.
 */
public final class LipHold {

    private LipHold() {}

    /** Times a lean was taken over from its owner, and ticks spent holding. */
    public static volatile int holds, holdTicks;

    private static boolean holding;
    private static boolean pressedMove;

    /** Before the drivers: lift the keys this class pressed last tick, so that they do not outlive it. */
    public static void before() {
        if (!holding) return;
        GameOptions o = MinecraftClient.getInstance().options;
        o.sneakKey.setPressed(false);
        if (pressedMove) {
            o.forwardKey.setPressed(false);
            o.backKey.setPressed(false);
            o.leftKey.setPressed(false);
            o.rightKey.setPressed(false);
        }
        pressedMove = false;
    }

    /** After every driver. {@code driven}: the mod moved the body on this tick or the one before. */
    public static void after(ClientPlayerEntity player, boolean driven) {
        GameOptions o = MinecraftClient.getInstance().options;
        boolean lean = (driven || holding) && player.isSneaking() && player.isOnGround()
                && !player.isClimbing() && !player.getAbilities().flying && lethalUnder(player);
        // Its owner still holds the key, or jumps off the lip on purpose.
        if (!lean || o.sneakKey.isPressed() || o.jumpKey.isPressed()) {
            holding = false;
            return;
        }
        if (!holding) holds++;
        holding = true;
        holdTicks++;
        o.sneakKey.setPressed(true);
        o.sprintKey.setPressed(false);
        if (!o.forwardKey.isPressed() && !o.backKey.isPressed()
                && !o.leftKey.isPressed() && !o.rightKey.isPressed()) {
            stepBack(player, o);
        }
    }

    private static boolean lethalUnder(ClientPlayerEntity player) {
        int fall = VoidDetector.fallHeight(player.getEntityPos(), player.getEntityWorld());
        return fall > 3 && fall - 3 >= player.getHealth() - 2;   // lava counts as bottomless there
    }

    /** Towards the nearest block under the hitbox, with whichever keys point there. */
    private static void stepBack(ClientPlayerEntity player, GameOptions o) {
        Vec3d pos = player.getEntityPos();
        var world = player.getEntityWorld();
        Vec3d to = null;
        double best = Double.MAX_VALUE;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                Vec3d c = new Vec3d(MathHelper.floor(pos.x) + dx + 0.5, pos.y,
                        MathHelper.floor(pos.z) + dz + 0.5);
                double d = c.squaredDistanceTo(pos);
                if (d < best && VoidDetector.fallHeight(c, world) <= 1) {
                    best = d;
                    to = c;
                }
            }
        }
        if (to == null) return;
        double rel = Math.toRadians(MathHelper.wrapDegrees(
                Math.toDegrees(-Math.atan2(to.x - pos.x, to.z - pos.z)) - player.getYaw()));
        double fwd = Math.cos(rel);
        double right = Math.sin(rel);
        o.forwardKey.setPressed(fwd > 0.38);
        o.backKey.setPressed(fwd < -0.38);
        o.rightKey.setPressed(right > 0.38);
        o.leftKey.setPressed(right < -0.38);
        pressedMove = true;
    }
}
