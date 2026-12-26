package adris.altoclef.util;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.util.math.Vec3d;

import java.util.HashMap;
import java.util.Map;

/**
 * Says who made an enderman angry. In drill-post43 (2026-12-24) four of them turned on a bot whose travelling
 * camera was held on the ground, 20 health to 3 in ten seconds, and the log had nothing about why. The stare is
 * counted here the way vanilla counts it ({@code EndermanEntity.isPlayerStaring}), with what was running then.
 * drill-post45: 21 of 23 were angry with no stare at all, up to 77 blocks off. The dragon hits them in passing.
 */
public final class EndermanAnger {
    private static final double RANGE = 64;
    private static final int KEEP_TICKS = 100;

    private static final class Watch {
        boolean angry;
        int run, longest;
        long endedAt;
        float yaw, pitch;
        String doing = "-";
    }

    private static final Map<Integer, Watch> watched = new HashMap<>();
    public static volatile int turned;

    private EndermanAnger() {}

    public static void tick(AltoClef mod) {
        ClientPlayerEntity player = mod.getPlayer();
        if (player == null || mod.getWorld() == null) return;
        long now = mod.getWorld().getTime();
        Vec3d eye = player.getEyePos(), look = player.getRotationVec(1).normalize();
        Map<Integer, Watch> seen = new HashMap<>();
        for (EndermanEntity e : mod.getWorld().getEntitiesByClass(EndermanEntity.class,
                player.getBoundingBox().expand(RANGE), Entity::isAlive)) {
            Watch w = watched.getOrDefault(e.getId(), new Watch());
            seen.put(e.getId(), w);
            Vec3d to = e.getEyePos().subtract(eye);
            double d = to.length();
            boolean stare = d > 0.1 && look.dotProduct(to.normalize()) > 1 - 0.025 / d && player.canSee(e);
            w.run = stare ? w.run + 1 : 0;
            if (now - w.endedAt > KEEP_TICKS) w.longest = 0;
            if (stare && w.run >= w.longest) {
                w.longest = w.run;
                w.endedAt = now;
                w.yaw = player.getYaw();
                w.pitch = player.getPitch();
                w.doing = doing(mod);
            }
            if (e.isAngry() && !w.angry) {
                turned++;
                Debug.logMessage(String.format(java.util.Locale.ROOT,
                        "enderman angry at %.1f: stare %d ticks, %d ago, yaw %.0f pitch %.0f, during %s; now %s",
                        d, w.longest, w.longest == 0 ? -1 : now - w.endedAt, w.yaw, w.pitch, w.doing, doing(mod)));
            }
            w.angry = e.isAngry();
        }
        watched.clear();
        watched.putAll(seen);
    }

    private static String doing(AltoClef mod) {
        var chain = mod.getTaskRunner().getCurrentTaskChain();
        if (chain == null) return "nothing";
        var tasks = chain.getTasks();
        return chain.getName() + "/" + (tasks.isEmpty() ? "-" : tasks.get(tasks.size() - 1).toString());
    }
}
