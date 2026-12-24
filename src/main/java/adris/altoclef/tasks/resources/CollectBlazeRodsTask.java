package adris.altoclef.tasks.resources;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.multiversion.blockpos.BlockPosVer;
import adris.altoclef.tasks.ResourceTask;
import adris.altoclef.tasks.construction.PutOutFireTask;
import adris.altoclef.tasks.movement.ClimbFortressPierTask;
import adris.altoclef.tasks.movement.CombatShelterTask;
import adris.altoclef.tasks.entity.KillEntitiesTask;
import adris.altoclef.tasks.movement.DefaultGoToDimensionTask;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasks.movement.RunAwayFromHostilesTask;
import adris.altoclef.tasks.movement.SearchChunkForBlockTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.entity.mob.BlazeEntity;
import net.minecraft.item.Items;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;

import java.util.Optional;
import java.util.function.Predicate;

public class CollectBlazeRodsTask extends ResourceTask {

    private static final double SPAWNER_BLAZE_RADIUS = 32;
    private static final double TOO_LITTLE_HEALTH_BLAZE = 10;
    private static final int TOO_MANY_BLAZES = 5;
    /**
     * Below this the hunt waits behind walls. One volley and the fire it leaves cost about 9, a
     * wither skeleton's hit and its wither about 13. Fortress replay of 2026-12-22: the bot had
     * recovered from 3.5 to 9.5 health, went straight back after a blaze and burned.
     */
    private static final float HUNT_HEALTH = 16;
    private static final long RECOVER_RETRY_MS = 15_000L;
    private CombatShelterTask _recover;
    private long _recoverRetryMs;
    private static final double POST_RANGE = 12;
    private static final long POST_RETRY_MS = 30_000L;
    private CombatShelterTask _post;
    private int _postHits;
    private long _postRetryMs;
    private static final double CLIMB_FROM = 5;
    private static final double FLOOR_DROP = 2.5;
    private static final long FLOOR_MEMORY_MS = 90_000L;
    private double _floorY = Double.NaN;
    private long _floorSeenMs;
    private static final long CLIMB_RETRY_MS = 60_000L;
    private static final long CLIMB_RESCAN_MS = 3_000L;
    private CombatShelterTask _nest;
    private long _nestRetryMs, _nestWalkMs;
    private static final double NEST_RANGE = 8;
    private static final long NEST_RETRY_MS = 12_000L, NEST_WALK_MS = 20_000L;
    /** Courses run in the overworld. */
    public static volatile boolean anyDimension;
    private ClimbFortressPierTask _climb;
    private long _climbRetryMs;
    private final int _count;
    private final Task _searcher = new SearchChunkForBlockTask(Blocks.NETHER_BRICKS);

    // Why was this here???
    //private Entity _toKill;
    private BlockPos _foundBlazeSpawner = null;

    public CollectBlazeRodsTask(int count) {
        super(Items.BLAZE_ROD, count);
        _count = count;
    }

    private static boolean isHoveringAboveLavaOrTooHigh(AltoClef mod, Entity entity) {
        int MAX_HEIGHT = 11;
        for (BlockPos check = entity.getBlockPos(); entity.getBlockPos().getY() - check.getY() < MAX_HEIGHT; check = check.down()) {
            if (mod.getWorld().getBlockState(check).getBlock() == Blocks.LAVA) return true;
            if (WorldHelper.isSolidBlock(check)) return false;
        }
        return true;
    }

    /**
     * Under the fortress floor we stand on. It is left there: pier3 replay, 2026-12-23, one blaze down
     * and at full health the bot broke through the corridor wall after a second one 5 blocks below,
     * and met the wither skeletons on the ground. More of them come out of the spawner on this level.
     */
    private boolean belowTheFloor(AltoClef mod, Entity blaze) {
        return !Double.isNaN(_floorY) && blaze.getY() < _floorY - FLOOR_DROP;
    }

    private static volatile BlockPos _platform;
    private static volatile long _platformMs;
    private static final double PLATFORM = 3.2, ON_IT = 9;

    /**
     * A blaze that has left the platform of the spawner we stand at. More of them come out where we are.
     * post30, 2026-12-24: after one down the stairs, twenty blocks along the corridor and off it, and the way
     * back up through the pier took two and a half minutes of the twelve.
     */
    public static boolean leftThePlatform(AltoClef mod, Entity e) {
        BlockPos spawner = _platform;
        if (!(e instanceof BlazeEntity) || spawner == null || System.currentTimeMillis() - _platformMs > 20_000L
                || !spawner.isWithinDistance(mod.getPlayer().getPos(), ON_IT)
                || Math.abs(mod.getPlayer().getY() - spawner.getY()) > 2.5) return false;
        return Math.abs(e.getX() - spawner.getX() - 0.5) > PLATFORM || Math.abs(e.getZ() - spawner.getZ() - 0.5) > PLATFORM
                || e.getY() < spawner.getY() - 1.5 || e.getY() > spawner.getY() + 3;
    }

    /**
     * The level of the fortress floor the hunt stands on. Remembered: asked of the block under the feet
     * alone, the rule ended with the first step off the bricks, and post6, 2026-12-23, followed two blazes
     * down the slope beside the corridor, nine blocks, into the crowd at the lava's edge.
     */
    private void rememberFloor(AltoClef mod) {
        var player = mod.getPlayer();
        long now = System.currentTimeMillis();
        if (!Double.isNaN(_floorY) && now - _floorSeenMs > FLOOR_MEMORY_MS) _floorY = Double.NaN;
        if (!player.isOnGround()) return;
        // Or bricks around that block: the top of our own shaft is cobblestone, level with the corridor.
        BlockPos under = player.getSteppingPos();
        boolean bricks = mod.getWorld().getBlockState(under).isOf(Blocks.NETHER_BRICKS);
        for (net.minecraft.util.math.Direction d : net.minecraft.util.math.Direction.Type.HORIZONTAL) {
            bricks |= mod.getWorld().getBlockState(under.offset(d)).isOf(Blocks.NETHER_BRICKS);
        }
        if (!bricks) return;
        if (Double.isNaN(_floorY) || player.getY() >= _floorY - 1) {
            _floorY = player.getY();
            _floorSeenMs = now;
        }
    }

    @Override
    protected void onResourceStart(AltoClef mod) {

    }

    @Override
    protected Task onResourceTick(AltoClef mod) {
        // We must go to the nether.
        if (!anyDimension && WorldHelper.getCurrentDimension() != Dimension.NETHER) {
            setDebugState("Going to nether");
            return new DefaultGoToDimensionTask(Dimension.NETHER);
        }

        // A few blocks from the pier the way in is the way to safety: heal inside it.
        rememberFloor(mod);
        // Before anything is hunted: the way in depends on where it is.
        if (_foundBlazeSpawner == null) {
            _foundBlazeSpawner = mod.getBlockScanner()
                    .getNearestBlock(p -> isValidBlazeSpawner(mod, p), Blocks.SPAWNER).orElse(null);
        }
        _platform = _foundBlazeSpawner;
        _platformMs = System.currentTimeMillis();
        ClimbFortressPierTask climb = climbFirst(mod);
        Task nest = climb != null || _recover != null || _post != null ? null : nestAtSpawner(mod);
        if (nest != null) {
            setDebugState("Fighting blazes at their spawner");
            return nest;
        }
        Task recover = climb != null && climb.closeBy(mod) ? null : recoverFirst(mod);
        if (recover != null) {
            setDebugState("Healing before the next blaze");
            return recover;
        }

        Task post = climb != null ? null : clearSkeletons(mod);
        if (post != null) {
            setDebugState("Wither skeletons first, from behind walls");
            return post;
        }

        if (climb != null) {
            setDebugState("Going up into the fortress");
            return climb;
        }

        Optional<Entity> toKill = Optional.empty();
        // If there is a blaze, kill it.
        if (mod.getEntityTracker().entityFound(BlazeEntity.class)) {
            toKill = mod.getEntityTracker().getClosestEntity(e -> !belowTheFloor(mod, e) && !leftThePlatform(mod, e), BlazeEntity.class);
            if (toKill.isPresent()) {
                if (mod.getPlayer().getHealth() <= TOO_LITTLE_HEALTH_BLAZE &&
                        mod.getEntityTracker().getTrackedEntities(BlazeEntity.class).size() >= TOO_MANY_BLAZES) {
                    setDebugState("Running away as there are too many blazes nearby.");
                    return new RunAwayFromHostilesTask(15 * 2, true);
                }
            }

            if (_foundBlazeSpawner != null && toKill.isPresent()) {
                Entity kill = toKill.get();
                Vec3d nearest = kill.getPos();

                double sqDistanceToPlayer = nearest.squaredDistanceTo(mod.getPlayer().getPos());//_foundBlazeSpawner.getX(), _foundBlazeSpawner.getY(), _foundBlazeSpawner.getZ());
                // Ignore if the blaze is too far away.
                if (sqDistanceToPlayer > SPAWNER_BLAZE_RADIUS * SPAWNER_BLAZE_RADIUS) {
                    // If the blaze can see us it needs to go lol
                    BlockHitResult hit = mod.getWorld().raycast(new RaycastContext(mod.getPlayer().getCameraPosVec(1.0F), kill.getCameraPosVec(1.0F), RaycastContext.ShapeType.OUTLINE, RaycastContext.FluidHandling.NONE, mod.getPlayer()));
                    if (hit != null && BlockPosVer.getSquaredDistance(hit.getBlockPos(),mod.getPlayer().getPos()) < sqDistanceToPlayer) {
                        toKill = Optional.empty();
                    }
                }
            }
        }
        if (toKill.isPresent() && toKill.get().isAlive() && !isHoveringAboveLavaOrTooHigh(mod, toKill.get())) {
            setDebugState("Killing blaze");
            Predicate<Entity> safeToPursue = entity -> !isHoveringAboveLavaOrTooHigh(mod, entity)
                    && !belowTheFloor(mod, entity) && !leftThePlatform(mod, entity);
            return new KillEntitiesTask(safeToPursue, toKill.get().getClass());
        }


        // If the blaze spawner somehow isn't valid
        if (_foundBlazeSpawner != null && mod.getChunkTracker().isChunkLoaded(_foundBlazeSpawner) && !isValidBlazeSpawner(mod, _foundBlazeSpawner)) {
            Debug.logMessage("Blaze spawner at " + _foundBlazeSpawner + " too far away or invalid. Re-searching.");
            _foundBlazeSpawner = null;
        }

        // If we have a blaze spawner, go near it.
        if (_foundBlazeSpawner != null) {
            if (!_foundBlazeSpawner.isWithinDistance(mod.getPlayer().getPos(), 4)) {
                setDebugState("Going to blaze spawner");
                return new GetToBlockTask(_foundBlazeSpawner.up(), false);
            } else {

                // Put out fire that might mess with us.
                Optional<BlockPos> nearestFire = mod.getBlockScanner().getNearestWithinRange(_foundBlazeSpawner, 5, Blocks.FIRE);
                if (nearestFire.isPresent()) {
                    setDebugState("Clearing fire around spawner to prevent loss of blaze rods.");
                    return new PutOutFireTask(nearestFire.get());
                }

                setDebugState("Waiting near blaze spawner for blazes to spawn");
                return null;
            }
        } else {
            // Search for blaze
            Optional<BlockPos> pos = mod.getBlockScanner().getNearestBlock(blockPos->isValidBlazeSpawner(mod, blockPos),Blocks.SPAWNER);

            pos.ifPresent(blockPos -> _foundBlazeSpawner = blockPos);
        }

        // We need to find our fortress.
        setDebugState("Searching for fortress/Traveling around fortress");
        return _searcher;
    }

    /** Into the cell beside the spawner and wall in there (CombatShelterTask.atSpawner), or null. */
    private Task nestAtSpawner(AltoClef mod) {
        var player = mod.getPlayer();
        long now = System.currentTimeMillis();
        if (_nest != null) {
            if (!_nest.isFinished()) return _nest;
            if (!_nest.endedForRods()) _nestRetryMs = now + NEST_RETRY_MS;
            _nest = null;
            return null;
        }
        if (_foundBlazeSpawner == null || now < _nestRetryMs || !player.isOnGround()
                || !player.getOffHandStack().isOf(Items.SHIELD)
                || !_foundBlazeSpawner.isWithinDistance(player.getPos(), NEST_RANGE)
                || Math.abs(player.getY() - _foundBlazeSpawner.getY()) > 2
                || kaptainwutax.tungsten.helpers.BlockPlaceHelper.scaffoldCount(player) < CombatShelterTask.BLOCKS_NEEDED + 2) {
            _nestWalkMs = 0;
            return null;
        }
        BlockPos best = null;
        var world = mod.getWorld();
        for (net.minecraft.util.math.Direction d : net.minecraft.util.math.Direction.Type.HORIZONTAL) {
            BlockPos cell = _foundBlazeSpawner.offset(d);
            if (WorldHelper.isSolidBlock(cell) || WorldHelper.isSolidBlock(cell.up()) || !WorldHelper.isSolidBlock(cell.down())
                    || !world.getFluidState(cell).isEmpty()) continue;
            if (best == null || cell.getSquaredDistance(player.getPos()) < best.getSquaredDistance(player.getPos())) best = cell;
        }
        if (best == null) return null;
        if (!player.getBlockPos().equals(best)) {
            if (_nestWalkMs == 0) _nestWalkMs = now;
            if (now - _nestWalkMs > NEST_WALK_MS) {
                _nestRetryMs = now + NEST_RETRY_MS;
                return null;
            }
            return new GetToBlockTask(best);
        }
        _nestWalkMs = 0;
        _nest = CombatShelterTask.atSpawner(_foundBlazeSpawner);
        return _nest;
    }

    /** The walls to heal behind, or null when fit to hunt or when healing is not on offer. */
    private Task recoverFirst(AltoClef mod) {
        var player = mod.getPlayer();
        long now = System.currentTimeMillis();
        if (_recover != null) {
            if (!_recover.isFinished()) return _recover;
            if (player.getHealth() < HUNT_HEALTH) _recoverRetryMs = now + RECOVER_RETRY_MS;
            _recover = null;
            return null;
        }
        boolean canHeal = mod.getFoodChain().hasFood() || player.getHungerManager().getFoodLevel() >= 18;
        if (player.getHealth() >= HUNT_HEALTH || !canHeal || now < _recoverRetryMs
                || !player.isOnGround() || player.isTouchingWater() || player.isInLava()
                || kaptainwutax.tungsten.helpers.BlockPlaceHelper.scaffoldCount(player) < CombatShelterTask.BLOCKS_NEEDED) {
            return null;
        }
        _recover = new CombatShelterTask(null);
        return _recover;
    }

    /**
     * Walls with a foot-high gap while a wither skeleton walks this floor nearby, or null.
     *
     * <p>The defence walls in for one it can see coming. Behind walls it sees none: post5, 2026-12-23,
     * was sealed in at 20 health, dug its way out to a blaze four blocks off with the skeletons at the
     * wall, and was dead in fifteen seconds. Through the gap they die at no cost, so they go first.
     */
    private Task clearSkeletons(AltoClef mod) {
        var player = mod.getPlayer();
        long now = System.currentTimeMillis();
        if (_post != null) {
            if (!_post.isFinished()) return _post;
            // Nobody came to the gap: hunt for a while before trying that again.
            if (CombatShelterTask.gapHits == _postHits) _postRetryMs = now + POST_RETRY_MS;
            _post = null;
        }
        if (now < _postRetryMs || !player.isOnGround() || player.isTouchingWater() || player.isInLava()
                || kaptainwutax.tungsten.helpers.BlockPlaceHelper.scaffoldCount(player) < CombatShelterTask.BLOCKS_NEEDED) {
            return null;
        }
        Entity near = null;
        for (var e : new java.util.ArrayList<>(mod.getEntityTracker().getTrackedHostiles())) {
            if (!(e instanceof net.minecraft.entity.mob.WitherSkeletonEntity) || !e.isAlive()
                    || e.distanceTo(player) > POST_RANGE || Math.abs(e.getY() - player.getY()) > 1.5) continue;
            if (near == null || e.distanceTo(player) < near.distanceTo(player)) near = e;
        }
        if (near == null) return null;
        _postHits = CombatShelterTask.gapHits;
        Debug.logMessage("Wither skeleton " + Math.round(near.distanceTo(player)) + " blocks away: walls first, blazes later");
        _post = new CombatShelterTask(near.getPos(), true);
        return _post;
    }

    /**
     * The pier to go up through while the blazes are well overhead, or null. The drive to a blaze
     * climbs a bare tower in front of it (see ClimbFortressPierTask).
     */
    private static boolean insideAt(AltoClef mod, BlockPos spawner) {
        BlockPos feet = mod.getPlayer().getBlockPos();
        // Below its floor is outside: six blocks under it is the slope beside the pier (post27, 2026-12-24).
        int above = feet.getY() - spawner.getY();
        if (above < -2 || above > 6) return false;
        return spawner.isWithinDistance(feet, 12)
                || mod.getWorld().getBlockState(feet.down()).isOf(Blocks.NETHER_BRICKS);
    }

    private ClimbFortressPierTask climbFirst(AltoClef mod) {
        if (_climb != null) {
            if (!_climb.isFinished()) return _climb;
            if (_climb.failed()) _climbRetryMs = System.currentTimeMillis() + CLIMB_RETRY_MS;
            _climb = null;
        }
        if (System.currentTimeMillis() < _climbRetryMs || !mod.getPlayer().isOnGround()) return null;
        _climb = ClimbFortressPierTask.fromHere(mod);
        if (_climb != null) return _climb;
        double y = mod.getPlayer().getY();
        // From above as well: post18, 2026-12-24, came in at y=72 over a spawner at y=63, bridged forty
        // blocks through the open into blaze fire, and was shot off a bridge no wall can be built on.
        if (_foundBlazeSpawner != null && !insideAt(mod, _foundBlazeSpawner)) {
            _climb = ClimbFortressPierTask.under(mod, _foundBlazeSpawner);
            if (_climb != null) return _climb;
        }
        boolean overhead = _foundBlazeSpawner != null && _foundBlazeSpawner.getY() - y > CLIMB_FROM
                || !Double.isNaN(_floorY) && _floorY - y > CLIMB_FROM;
        if (!overhead) {
            overhead = mod.getEntityTracker().getClosestEntity(BlazeEntity.class)
                    .map(e -> e.getY() - y > CLIMB_FROM).orElse(false);
        }
        if (!overhead) return null;
        _climb = ClimbFortressPierTask.nearest(mod);
        // No pier here: look again after a while, the scan is a wide one.
        if (_climb == null) _climbRetryMs = System.currentTimeMillis() + CLIMB_RESCAN_MS;
        return _climb;
    }

    private boolean isValidBlazeSpawner(AltoClef mod, BlockPos pos) {
        if (!mod.getChunkTracker().isChunkLoaded(pos)) {
            // If unloaded, go to it. Unless it's super far away.
            return false;
            //return pos.isWithinDistance(mod.getPlayer().getPos(),3000);
        }
        return WorldHelper.getSpawnerEntity(pos) instanceof BlazeEntity;
    }

    @Override
    protected void onResourceStop(AltoClef mod, Task interruptTask) {

    }

    @Override
    protected boolean isEqualResource(ResourceTask other) {
        return other instanceof CollectBlazeRodsTask;
    }

    @Override
    protected String toDebugStringName() {
        return "Collect blaze rods - "+ AltoClef.getInstance().getItemStorage().getItemCount(Items.BLAZE_ROD)+"/"+_count;
    }

    @Override
    protected boolean shouldAvoidPickingUp(AltoClef mod) {
        return false;
    }
}
