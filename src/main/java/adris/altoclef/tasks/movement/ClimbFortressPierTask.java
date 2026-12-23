package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasksystem.Task;
import net.minecraft.block.Blocks;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

/**
 * Up into a fortress through the inside of one of its piers.
 *
 * <p>soul8 replay, 2026-12-23: the bot reached the foot of a pier over the lava sea with 14 pearls,
 * saw a blaze 17 blocks above and built a bare one-block tower next to the pier, up to the blazes.
 * They set it on fire on the top and it fell. A pier is solid nether brick from the ground to the
 * corridor floor: a shaft in its middle has a wall on every side, so nothing can shoot in and there
 * is no edge to go over.
 */
public class ClimbFortressPierTask extends Task {

    /** Lower than this the ordinary route is short enough. */
    private static final int MIN_CLIMB = 5;
    private static final int MAX_CLIMB = 48;
    private static final int STEP = 3;
    private static final int SEARCH_RADIUS = 24;
    private static final int FOOT_BELOW = 3;
    private static final int FOOT_ABOVE = 10;
    private static final long GIVE_UP_MS = 150_000L;

    private final BlockPos foot;
    private final BlockPos top;
    private final long startMs = System.currentTimeMillis();
    private static final double LID_CLEAR = 7;
    private static final float LID_HEALTH = 18;
    private static final long LID_WAIT_MS = 60_000L;
    private long lidSinceMs;
    private static volatile long waitingMs;
    private boolean inside;
    private int stepY;
    private static volatile ClimbFortressPierTask current;

    private ClimbFortressPierTask(BlockPos foot, BlockPos top) {
        this.foot = foot;
        this.top = top;
    }

    /** The nearest pier that carries a corridor well above the body, or null. */
    public static ClimbFortressPierTask nearest(AltoClef mod) {
        World world = mod.getWorld();
        BlockPos feet = mod.getPlayer().getBlockPos();
        BlockPos.Mutable at = new BlockPos.Mutable();
        BlockPos bestFoot = null, bestTop = null;
        double best = Double.MAX_VALUE;
        for (int dx = -SEARCH_RADIUS; dx <= SEARCH_RADIUS; dx++) {
            for (int dz = -SEARCH_RADIUS; dz <= SEARCH_RADIUS; dz++) {
                double flat = dx * dx + dz * dz;
                if (flat >= best) continue;
                int x = feet.getX() + dx, z = feet.getZ() + dz;
                if (!mod.getChunkTracker().isChunkLoaded(at.set(x, feet.getY(), z))) continue;
                // The foot is the lowest cell with walls all round: over lava only a part of the pier
                // reaches the ground (soul8: two columns up to y=48, five by three from 49 on).
                for (int y = feet.getY() - FOOT_BELOW; y <= feet.getY() + FOOT_ABOVE; y++) {
                    if (!core(world, at, x, y, z)) continue;
                    double rise = y - feet.getY();
                    double d = flat + rise * rise;
                    int up = y;
                    while (up - y <= MAX_CLIMB && core(world, at, x, up, z)) up++;
                    if (d >= best || up - y < MIN_CLIMB || up - y > MAX_CLIMB) break;
                    if (!world.isAir(at.set(x, up, z)) || !world.isAir(at.set(x, up + 1, z))) break;
                    best = d;
                    bestFoot = new BlockPos(x, y, z);
                    bestTop = new BlockPos(x, up, z);
                    break;
                }
            }
        }
        return bestFoot == null ? null : new ClimbFortressPierTask(bestFoot, bestTop);
    }

    /** Brick with a full block on all four sides: the bank a pier stands in is as good a wall. */
    private static boolean core(World world, BlockPos.Mutable at, int x, int y, int z) {
        if (!world.getBlockState(at.set(x, y, z)).isOf(Blocks.NETHER_BRICKS)) return false;
        for (Direction d : Direction.Type.HORIZONTAL) {
            at.set(x + d.getOffsetX(), y, z + d.getOffsetZ());
            if (!world.getBlockState(at).isFullCube(world, at)) return false;
        }
        return true;
    }

    /**
     * The body is in the shaft: brick on every side but the door it dug, and that is behind it after
     * two blocks. A defence that takes over here goes back out to the mobs it is nearly safe from:
     * pier1, 2026-12-23, left the foot of the shaft twice for a skeleton and died in the crowd twice.
     */
    public static boolean inShaft(AltoClef mod) {
        ClimbFortressPierTask t = current;
        if (t == null || t.failed()) return false;
        BlockPos feet = mod.getPlayer().getBlockPos();
        return feet.getX() == t.foot.getX() && feet.getZ() == t.foot.getZ()
                && feet.getY() >= t.foot.getY() && feet.getY() < t.top.getY() - 2;
    }

    /** Not in yet, and a few blocks from the foot. */
    public boolean closeBy(AltoClef mod) {
        return !inside && foot.isWithinDistance(mod.getPlayer().getPos(), DOOR_RANGE);
    }

    private static final double DOOR_RANGE = 8;
    private long lastTickMs;

    /**
     * On the way to the foot and a few blocks from it. What shoots is best answered by going in: pier4,
     * 2026-12-23, stopped five blocks short on a bare tower to wall in against blazes and burned there.
     */
    public static boolean atTheDoor(AltoClef mod) {
        ClimbFortressPierTask t = current;
        return t != null && !t.failed() && !t.inside && System.currentTimeMillis() - t.lastTickMs < 3_000
                && t.foot.isWithinDistance(mod.getPlayer().getPos(), DOOR_RANGE);
    }

    @Override
    protected void onStart() {
        current = this;
        Debug.logMessage("Fortress pier: in at " + foot.toShortString() + ", up to " + top.toShortString());
    }

    @Override
    protected Task onTick() {
        lastTickMs = System.currentTimeMillis();
        BlockPos feet = AltoClef.getInstance().getPlayer().getBlockPos();
        if (feet.getX() == foot.getX() && feet.getZ() == foot.getZ() && feet.getY() >= foot.getY()) inside = true;
        else if (feet.getY() < foot.getY() - 1) inside = false;
        if (!inside) {
            setDebugState("Digging into the pier");
            return new GetToBlockTask(foot);
        }
        setDebugState("Climbing inside the pier");
        // A few blocks at a time, each goal in the shaft itself. Given the top at once the planner went
        // back out through its own entrance and towered up in the open (pier1, 2026-12-23).
        // The last block over the head is the lid. Out from under it only healed, and with no wither
        // skeleton at the exit: post2, 2026-12-23, broke it with two of them and a blaze on top of it
        // and went from 20 health to none in ten seconds.
        int underLid = top.getY() - STEP;
        if (feet.getY() < underLid) {
            if (stepY <= feet.getY() || stepY > underLid) stepY = Math.min(underLid, feet.getY() + STEP);
        } else if (feet.getY() == underLid && waitUnderLid()) {
            setDebugState("Waiting under the last block of the pier");
            waitingMs = System.currentTimeMillis();
            return null;
        } else if (stepY <= feet.getY()) {
            stepY = top.getY();
        }
        return new GetToBlockTask(new BlockPos(foot.getX(), stepY, foot.getZ()));
    }

    private boolean waitUnderLid() {
        AltoClef mod = AltoClef.getInstance();
        var player = mod.getPlayer();
        BlockPos lid = top.down();
        if (!player.isOnGround() || !mod.getWorld().getBlockState(lid).isFullCube(mod.getWorld(), lid)) return false;
        long now = System.currentTimeMillis();
        if (lidSinceMs == 0) {
            lidSinceMs = now;
            Debug.logMessage("Under the last block of the pier with " + Math.round(player.getHealth()) + " health");
        }
        if (now - lidSinceMs > LID_WAIT_MS) return false;
        if (player.getHealth() < LID_HEALTH && player.getHungerManager().getFoodLevel() >= 18) return true;
        for (var e : new java.util.ArrayList<>(mod.getEntityTracker().getTrackedHostiles())) {
            if (e instanceof net.minecraft.entity.mob.WitherSkeletonEntity && e.isAlive()
                    && e.squaredDistanceTo(top.getX() + 0.5, top.getY(), top.getZ() + 0.5) < LID_CLEAR * LID_CLEAR
                    && e.getY() > top.getY() - 2) return true;
        }
        return false;
    }

    /** Standing still on purpose. */
    public static boolean waiting() {
        return System.currentTimeMillis() - waitingMs < 1_000;
    }

    @Override
    public boolean isFinished() {
        var player = AltoClef.getInstance().getPlayer();
        return player.isOnGround() && player.getBlockPos().getY() >= top.getY() || failed();
    }

    public boolean failed() {
        return System.currentTimeMillis() - startMs > GIVE_UP_MS + (lidSinceMs == 0 ? 0 : LID_WAIT_MS);
    }

    @Override
    protected void onStop(Task interruptTask) {
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof ClimbFortressPierTask t && t.foot.equals(foot) && t.top.equals(top);
    }

    @Override
    protected String toDebugString() {
        return "Climbing into the fortress through a pier";
    }
}
