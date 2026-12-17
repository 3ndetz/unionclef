package kaptainwutax.tungsten.helpers;

import kaptainwutax.tungsten.mixin.AccessorMinecraftClient;
import net.minecraft.client.MinecraftClient;

/** Release the mining key across a screen transition. Never write the game cooldown. */
public final class BlockBreakHelper {
    private BlockBreakHelper() {}

    public static volatile int screenReleases;

    public static boolean canHoldAttack() {
        // Baritone BlockBreakHelper.java:43-60 ends the previous press before
        // starting a new break. Tungsten uses vanilla key input. MinecraftClient
        // sets attackCooldown to 10000 with a screen open (a miss sets 10).
        // handleBlockBreaking(false) clears the screen latch naturally. Holding
        // from the very tick the table closed stalled gamer_mine_worn for 26 s.
        MinecraftClient client = MinecraftClient.getInstance();
        if (client.currentScreen != null) return false;
        if (((AccessorMinecraftClient) client).tungsten$getAttackCooldown() <= 10) return true;
        screenReleases++;
        return false;
    }
}
