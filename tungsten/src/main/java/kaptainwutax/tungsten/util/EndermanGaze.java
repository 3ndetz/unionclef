package kaptainwutax.tungsten.util;

import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/**
 * Keeps the travelling camera out of an enderman's eyes.
 *
 * <p>A walk looks at the horizon, and on the End's flat island that is the height of their eyes. The first
 * drill in the real End (2026-12-24) had two of them angry within twenty seconds and was dead in forty.
 * Vanilla ({@code EndermanEntity.isPlayerStaring}) counts a stare when the dot product of the look and the
 * way to the eyes is above {@code 1 - 0.025 / distance}, with the eyes in view, and wants it for five ticks.
 * So a swing past one is harmless and only the resting direction matters.
 *
 * <p>Whoever wants them angry (the pearl hunt) calls {@link #wanted()} every tick.
 */
public final class EndermanGaze {
    private static final double RANGE = 64, MARGIN_DEG = 6;
    /** Anywhere near them the eyes stay on the ground a few steps ahead. */
    private static final float GROUND_PITCH = 25, MAX_PITCH = 80;
    private static final long WANTED_MS = 3000;
    private static volatile long wantedMs;
    /** Turns lowered, and turns lowered because an eye was right on the line. */
    public static volatile int lowered, dodged;

    private EndermanGaze() {}

    public static void wanted() {
        wantedMs = System.currentTimeMillis();
    }

    /** The pitch to travel with at this yaw. */
    public static float pitchFor(float yaw, float pitch) {
        MinecraftClient mc = MinecraftClient.getInstance();
        ClientPlayerEntity player = mc.player;
        if (player == null || mc.world == null || player.isTouchingWater()
                || System.currentTimeMillis() - wantedMs < WANTED_MS) return pitch;
        float best = pitch;
        boolean any = false, dodge = false;
        Vec3d eye = player.getEyePos();
        for (EndermanEntity e : mc.world.getEntitiesByClass(EndermanEntity.class,
                player.getBoundingBox().expand(RANGE), m -> m.isAlive() && !m.isAngry())) {
            any = true;
            Vec3d to = e.getEyePos().subtract(eye);
            double flat = Math.hypot(to.x, to.z), d = to.length();
            if (d < 0.1) continue;
            double cone = Math.toDegrees(Math.acos(Math.max(-1, 1 - 0.025 / d))) + MARGIN_DEG;
            double dYaw = Math.abs(MathHelper.wrapDegrees(Math.toDegrees(Math.atan2(-to.x, to.z)) - yaw));
            if (dYaw > cone) continue;
            float below = (float) (-Math.toDegrees(Math.atan2(to.y, flat)) + cone);
            if (below > Math.max(best, GROUND_PITCH)) {
                best = below;
                dodge = true;
            }
        }
        if (!any) return pitch;
        lowered++;
        if (dodge) dodged++;
        return Math.min(MAX_PITCH, Math.max(best, GROUND_PITCH));
    }
}
