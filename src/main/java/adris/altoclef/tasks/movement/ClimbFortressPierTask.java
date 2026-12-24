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
    private long startMs = System.currentTimeMillis();
    private final long pickedMs = startMs;
    /** The walk to the foot has its own time: it can be a hundred blocks. */
    private static final long WALK_MS = 360_000L;
    private static final double AT_FOOT = 20;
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

    /** The pier closest to a spawner that can be entered from solid ground, at any height of the body. */
    public static ClimbFortressPierTask under(AltoClef mod, BlockPos spawner) {
        World world = mod.getWorld();
        BlockPos.Mutable at = new BlockPos.Mutable();
        BlockPos bestFoot = null, bestTop = null;
        double best = Double.MAX_VALUE;
        for (int dx = -SEARCH_RADIUS; dx <= SEARCH_RADIUS; dx++) {
            for (int dz = -SEARCH_RADIUS; dz <= SEARCH_RADIUS; dz++) {
                double flat = dx * dx + dz * dz;
                if (flat >= best) continue;
                int x = spawner.getX() + dx, z = spawner.getZ() + dz;
                if (!mod.getChunkTracker().isChunkLoaded(at.set(x, spawner.getY(), z))) continue;
                for (int y = spawner.getY() - MAX_CLIMB; y <= spawner.getY() - MIN_CLIMB; y++) {
                    if (!core(world, at, x, y, z)) continue;
                    int up = y;
                    while (up - y <= MAX_CLIMB && core(world, at, x, up, z)) up++;
                    if (up - y < MIN_CLIMB || up - y > MAX_CLIMB) break;
                    if (!world.isAir(at.set(x, up, z)) || !world.isAir(at.set(x, up + 1, z))) break;
                    // A pier goes on down into the ground: the way in is where the ground ends.
                    int in = y;
                    while (in <= up - MIN_CLIMB && !groundBeside(world, at, x, in, z)) in++;
                    if (in > up - MIN_CLIMB) break;
                    best = flat;
                    bestFoot = new BlockPos(x, in, z);
                    bestTop = new BlockPos(x, up, z);
                    break;
                }
            }
        }
        return bestFoot == null ? null : new ClimbFortressPierTask(bestFoot, bestTop);
    }

    /**
     * The rest of the way up for a body that already stands in a shaft, or null. The task that dug it may be
     * gone, after a resumed save or a failed fight: post27, 2026-12-24, stood six blocks under the exit, saw
     * a blaze, dug out through the side of the pier and fought four of them on the open slope.
     */
    public static ClimbFortressPierTask fromHere(AltoClef mod) {
        World world = mod.getWorld();
        BlockPos feet = mod.getPlayer().getBlockPos();
        BlockPos.Mutable at = new BlockPos.Mutable();
        int x = feet.getX(), z = feet.getZ();
        for (int dy = 0; dy < 2; dy++) {
            for (Direction d : Direction.Type.HORIZONTAL) {
                at.set(x + d.getOffsetX(), feet.getY() + dy, z + d.getOffsetZ());
                if (!world.getBlockState(at).isFullCube(world, at)) return null;
            }
        }
        int up = feet.getY() + 2;
        // What is dug out overhead is as much a shaft as what is still brick.
        while (up - feet.getY() <= MAX_CLIMB && (core(world, at, x, up, z) || walled(world, at, x, up, z))) up++;
        if (!world.isAir(at.set(x, up, z)) || !world.isAir(at.set(x, up + 1, z))
                || !world.getBlockState(at.set(x + 1, up - 1, z)).isOf(Blocks.NETHER_BRICKS)) return null;
        return new ClimbFortressPierTask(feet, new BlockPos(x, up, z));
    }

    private static boolean walled(World world, BlockPos.Mutable at, int x, int y, int z) {
        if (!world.isAir(at.set(x, y, z))) return false;
        for (Direction d : Direction.Type.HORIZONTAL) {
            at.set(x + d.getOffsetX(), y, z + d.getOffsetZ());
            if (!world.getBlockState(at).isFullCube(world, at)) return false;
        }
        return true;
    }

    /** A dry stand outside the walls, level with the cell. */
    private static boolean groundBeside(World world, BlockPos.Mutable at, int x, int y, int z) {
        for (Direction d : Direction.Type.HORIZONTAL) {
            for (int out = 2; out <= 4; out++) {
                at.set(x + d.getOffsetX() * out, y, z + d.getOffsetZ() * out);
                if (kaptainwutax.tungsten.helpers.PlayerFit.standable(world, at.toImmutable())
                        && !kaptainwutax.tungsten.path.RouteHazards.lethalColumn(world, at.getX(), y, at.getZ(),
                                new BlockPos.Mutable())) return true;
            }
        }
        return false;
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
        if (!inside && lastTickMs - pickedMs < WALK_MS
                && !foot.isWithinDistance(AltoClef.getInstance().getPlayer().getPos(), AT_FOOT)) startMs = lastTickMs;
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
        } else if (feet.getY() == underLid && fightUnderLid()) {
            waitingMs = System.currentTimeMillis();
            return lidTask;
        } else if (feet.getY() == underLid && waitUnderLid()) {
            setDebugState("Waiting under the last block of the pier");
            waitingMs = System.currentTimeMillis();
            return null;
        } else if (stepY <= feet.getY()) {
            stepY = top.getY();
        }
        return new GetToBlockTask(new BlockPos(foot.getX(), stepY, foot.getZ()));
    }

    private static final double[] BODY = {0.1, 0.4, 0.8, 1.2, 1.6, 2.0};
    private static final double LID_FIGHT = 4;
    private static final float LID_FIGHT_HEALTH = 14;
    private Task lidTask;
    private int lidHits;

    /**
     * What stands at the exit is fought through it, from three below. Its reach does not go under its own
     * feet (MobEntity.getAttackBox widens the box sideways only), and the sword's does. post19,
     * 2026-12-24, waited its minute out, climbed into the wither skeleton with 20 health and was dead in
     * ten seconds. Whoever drops in comes alone.
     */
    private boolean fightUnderLid() {
        AltoClef mod = AltoClef.getInstance();
        var player = mod.getPlayer();
        BlockPos lid = top.down();
        boolean shut = !mod.getWorld().getBlockState(lid).getCollisionShape(mod.getWorld(), lid).isEmpty();
        if (lidTask instanceof CombatShelterTask && !lidTask.isFinished()) return true;   // closes it and heals
        lidTask = null;
        net.minecraft.entity.LivingEntity near = null;
        double best = LID_FIGHT * LID_FIGHT;
        for (var e : new java.util.ArrayList<>(mod.getEntityTracker().getTrackedHostiles())) {
            if (!(e instanceof net.minecraft.entity.mob.WitherSkeletonEntity) || !e.isAlive()
                    || e.getY() < foot.getY() || e.getY() > top.getY() + 1.5) continue;
            double dx = e.getX() - top.getX() - 0.5, dz = e.getZ() - top.getZ() - 0.5;
            if (dx * dx + dz * dz < best) {
                best = dx * dx + dz * dz;
                near = e;
            }
        }
        if (shut) {
            if (near == null || player.getHealth() < LID_HEALTH) return false;
            setDebugState("Opening the lid on a wither skeleton");
            lidTask = new adris.altoclef.tasks.construction.DestroyBlockTask(lid);
            return true;
        }
        if (player.getHealth() < (near == null ? LID_HEALTH : LID_FIGHT_HEALTH)) {
            setDebugState("Closing the lid to heal");
            lidTask = new CombatShelterTask(null);
            return true;
        }
        if (near == null) return false;
        setDebugState("Fighting through the lid");
        if (adris.altoclef.tasks.entity.AbstractKillEntityTask.equipWeapon(mod)) return true;
        var aim = CombatShelterTask.visiblePoint(player, near, BODY);
        adris.altoclef.util.helpers.LookHelper.lookAt(mod, aim != null ? aim
                : new net.minecraft.util.math.Vec3d(near.getX(), near.getY() + 0.5, near.getZ()));
        if (aim != null && player.getAttackCooldownProgress(0) >= 1
                && mod.getControllerExtras().attackIfTargeted(near)) {
            Debug.logMessage("Through the lid: blow " + ++lidHits + " on a wither skeleton with "
                    + Math.round(near.getHealth()) + " health, mine " + Math.round(player.getHealth()));
        }
        return true;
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
