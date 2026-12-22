package adris.altoclef.util.agent;

import net.minecraft.client.MinecraftClient;
import net.minecraft.util.math.BlockPos;
import org.lwjgl.glfw.GLFW;

/**
 * The no-break policy (setBuildPolicy allowBreak=false), held where every break starts: the
 * client's attackBlock and updateBlockBreakingProgress. The pathfinders honour the policy, but a
 * break can start in a dozen other places, and in creative one hit takes the block at once -- the
 * bot took blocks out of other players' builds on a shared server with the policy on.
 *
 * <p>The person at the keyboard still breaks by hand: a left mouse button held for real lets the
 * hit through. Each refusal is logged once per block with the code that asked, to find it.
 */
public final class NoBreakGuard {
    private static volatile BlockPos lastLogged;
    public static volatile int refused;

    private NoBreakGuard() {}

    /** True when this break must not happen. */
    public static boolean refuse(BlockPos pos) {
        MinecraftClient c = MinecraftClient.getInstance();
        boolean floor = holdsUsOverDeath(c, pos);
        if (!floor && !kaptainwutax.tungsten.TungstenConfig.get().noBreakPolicy) return false;
        if (c.currentScreen == null && GLFW.glfwGetMouseButton(c.getWindow().getHandle(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS) {
            return false; // by hand
        }
        refused++;
        if (floor) refusedFloor++;
        if (pos != null && !pos.equals(lastLogged)) {
            lastLogged = pos.toImmutable();
            StringBuilder who = new StringBuilder();
            int shown = 0;
            for (StackTraceElement e : Thread.currentThread().getStackTrace()) {
                String cl = e.getClassName();
                if (cl.startsWith("java.") || cl.contains("NoBreakGuard") || cl.contains("mixin")
                        || cl.startsWith("net.minecraft.") || cl.startsWith("org.spongepowered")) continue;
                who.append(shown == 0 ? "" : " <- ").append(cl.substring(cl.lastIndexOf('.') + 1)).append('.').append(e.getMethodName());
                if (++shown == 6) break;
            }
            System.out.println("NoBreakGuard: refused a break at " + pos.toShortString()
                    + (floor ? " [our floor, death below]" : "") + " (" + who + ")");
        }
        return true;
    }

    /** Refusals because the block was the floor under the body with lava or a long fall below it. */
    public static volatile int refusedFloor;
    /** Three blocks are free, each one more is a point of health. */
    private static final int DEADLY_FALL = 20;

    /**
     * Is this the floor we stand on, with lava or a deadly fall under it?
     *
     * <p>⛔ WHY HERE. Two replays from the lava lake (2026-12-22) ended the same way: digging towards
     * the next lava source, the bot took the block from under its own feet and dropped straight down
     * into the lake, a full set of iron with it. The planners check the cells they mean to break;
     * the crosshair crosses others on its way there with the attack key down.
     */
    private static boolean holdsUsOverDeath(MinecraftClient c, BlockPos pos) {
        var player = c.player;
        var world = c.world;
        if (pos == null || player == null || world == null || player.isSpectator()
                || player.getAbilities().allowFlying) return false;
        double below = player.getY() - (pos.getY() + 1);
        if (below < -0.6 || below > 1.3) return false;
        var box = player.getBoundingBox();
        if (box.maxX <= pos.getX() || box.minX >= pos.getX() + 1
                || box.maxZ <= pos.getZ() || box.minZ >= pos.getZ() + 1) return false;
        if (world.getBlockState(pos).getCollisionShape(world, pos).isEmpty()) return false;
        if (kaptainwutax.tungsten.path.RouteHazards.lethalColumn(world, pos.getX(), pos.getY(), pos.getZ(),
                new BlockPos.Mutable())) return true;
        for (int down = 1; down <= DEADLY_FALL; down++) {
            BlockPos under = pos.down(down);
            if (!world.getFluidState(under).isEmpty()
                    || !world.getBlockState(under).getCollisionShape(world, under).isEmpty()) return false;
        }
        return true;
    }
}
