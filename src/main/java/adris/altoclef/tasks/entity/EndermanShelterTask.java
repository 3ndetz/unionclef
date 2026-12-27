package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasks.movement.GetToAnyBlockTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.tasks.construction.PlaceBlockTask;
import kaptainwutax.tungsten.helpers.BlockPlaceHelper;
import kaptainwutax.tungsten.helpers.PlayerFit;
import kaptainwutax.tungsten.path.BreakRules;
import kaptainwutax.tungsten.path.RouteHazards;
import kaptainwutax.tungsten.path.movements.Input;
import kaptainwutax.tungsten.task.PillarTask;
import net.minecraft.entity.Entity;
import net.minecraft.block.Blocks;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.entity.mob.ZombifiedPiglinEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.hit.HitResult;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Fight endermen from a four-block pillar or under a low ceiling.
 *
 * <p>The melee box widens sideways but has no extra height. A 2.9-block
 * enderman at ground level cannot reach feet at +3 until the first hit
 * lifts it. On mob_endermen_pillar the return hit knocked the crouching
 * player off at 91.6 s. Keep another block of clearance. From a crouch
 * at +4, the top of the enderman is still only 2.37 blocks below the eyes.
 *
 * <p>{@link #holding()} excludes deliberate holds from the stuck detector.
 * {@link #controlsEndermen()} also covers the last step back to safety.
 */
public class EndermanShelterTask extends Task {

    private static final int HEIGHT = 4;
    public static final int BLOCKS_NEEDED = HEIGHT;
    private static final int SITE_SEARCH_RADIUS = 10;
    /** How far a calm enderman may be and still be provoked by looking at it (vanilla: 64). */
    private static final double PROVOKE_RANGE = 64;
    /** How long a pillar is kept with no enderman in provoking range before the bot moves on. */
    private static final long EMPTY_PILLAR_MS = 20_000;

    private static volatile boolean holding;
    private static volatile boolean returningUnderRoof;
    private static volatile boolean fighting;
    private static final Set<Integer> roofTargets = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private static final Set<Integer> pillarTargets = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static boolean controlsEndermen() { return holding || returningUnderRoof; }
    public static boolean fightingFromCover() { return controlsEndermen() && fighting; }
    public static int roofTargetCount() { return roofTargets.size(); }
    public static int pillarTargetCount() { return pillarTargets.size(); }
    public static void resetShelterTargets() {
        roofTargets.clear();
        pillarTargets.clear();
    }

    /**
     * The last pillar's base, kept across task instances. The hunt stops and restarts this task as
     * health and anger change; a fresh instance used to pick a new site from where it stood -- the
     * top of its own pillar -- and build another pillar on it (measured: -60, -57, -54).
     */
    private static volatile BlockPos lastBase;

    /** True while holding cover or building the pillar, excluding ordinary travel. */
    public static boolean holding() {
        return holding;
    }

    private final Predicate<Entity> accept;
    private BlockPos base;
    private boolean braced;
    private BlockPos roof;
    /**
     * The last roof stood under. Left unused while endermen provoked from it were still angry two floors
     * away, it was twelve blocks behind when they came, and the bot fought two of them in the open
     * instead: 20 health gone in five seconds (2026-12-27).
     */
    private static volatile BlockPos lastRoof;
    private static final int RETREAT_RANGE = 16, RETREAT_TRIGGER = 12;
    private boolean retreating;
    private BlockPos awning;
    private BlockPos post;
    /**
     * The roof block being placed. Its task walks to a stand of its own, and off the centre the roof asked
     * for the centre again: the two took turns for ten minutes over one block, at 10 of 14 pearls (2026-12-27).
     * So a placement once begun is kept, and a block that takes too long gives the site up.
     */
    private BlockPos roofBlock;
    private Task roofPlacement;
    private long roofBlockSinceMs, roofBlockTickMs;
    private static final long ROOF_BLOCK_MS = 25_000;
    private Alcove alcove;
    private BlockPos excavated;
    private BlockPos lastSearch;
    private GetToAnyBlockTask huntingGround;
    private boolean seekingCover;
    private boolean searchedWithTarget;
    private final ArrayDeque<BlockPos> observedGround = new ArrayDeque<>();
    private static volatile boolean watchingGround;
    private static final long IDLE_MS = 30_000, IDLE_WANDER_MS = 60_000;
    private static final long PROVOKE_MS = 8_000, IGNORE_MS = 60_000;
    private final HashMap<Integer, Long> ignoredUntil = new HashMap<>();
    private int provokedId = -1;
    private long provokedSinceMs, provokedTickMs;
    private Task idleWander;
    private long idleSinceMs, idleTickMs;

    public static boolean watchingGround() { return watchingGround; }
    private final Set<BlockPos> rejected = new HashSet<>();
    /** A failed site search is thousands of block reads; do not repeat it every tick. */
    private long noSiteUntilMs;
    private long lastInRangeMs = System.currentTimeMillis();
    /** Last time an angry enderman was in reach, or none was angry. */
    private long lastReachableMs = System.currentTimeMillis();
    /** Where the next site is searched from: the enderman that could not reach the last pillar. */
    private BlockPos searchFrom;
    /** When the pillar at {@code base} was last started, and how many times it has been. */
    private long pillarStartMs;
    private int pillarStarts;
    private static final long PILLAR_STALL_MS = 6_000;
    private static final long UNREACHED_MS = 15_000;
    /**
     * An angry enderman that dropped out of sight on another floor still counts for this long. A hit one
     * teleports a few blocks and comes back. Forgotten at once, the bot stepped out for a pearl two
     * blocks away and was killed there at 13 of 14 (2026-12-27). Coming and going, it also restarted
     * the clock of UNREACHED_MS each time, and the same roof was kept for thirteen minutes.
     */
    private static final long HIDDEN_ANGRY_MS = 12_000;
    private final HashMap<Integer, Long> angrySeenMs = new HashMap<>();
    /** The angry enderman being watched, and its health when last seen to drop. */
    private int watchedId = -1;
    private int singleTargetId = -1;
    private float watchedHealth = Float.MAX_VALUE;
    /** Set when a pillar went unused: walk towards the endermen before building the next one. */
    private boolean relocate;

    public EndermanShelterTask(Predicate<Entity> accept) {
        this.accept = accept;
    }

    /** Standing on top of the last pillar right now. */
    public static boolean onPillar(AltoClef mod) {
        BlockPos b = lastBase;
        return b != null && onTop(mod, b);
    }

    /** An enderman's melee damage at the world's difficulty (vanilla: 7 on normal, x1.5 hard, easy 4.5). */
    public static float endermanHit(AltoClef mod) {
        return switch (mod.getWorld().getDifficulty()) {
            case PEACEFUL -> 0f;
            case EASY -> 4.5f;
            case NORMAL -> 7f;
            case HARD -> 10.5f;
        };
    }

    /** Two of its hits must not kill before a new enderman is provoked. */
    public static boolean healthyEnoughToProvoke(AltoClef mod) {
        return mod.getPlayer().getHealth() > 2 * endermanHit(mod) + 1;
    }

    /** Can this inventory build the pillar? */
    public static boolean hasBlocks(AltoClef mod) {
        return holding || onPillar(mod)
                || mod.getItemStorage().getItemCount(buildItems(mod)) >= BLOCKS_NEEDED;
    }

    private static Item[] buildItems(AltoClef mod) {
        List<Item> items = new ArrayList<>(mod.getThrowawayItems());
        items.remove(Items.NETHERRACK);
        items.add(0, Items.NETHERRACK);
        return items.toArray(new Item[0]);
    }

    @Override
    protected void onStart() {
        AltoClef mod = AltoClef.getInstance();
        BlockPos b = lastBase;
        roof = null;
        awning = null;
        post = null;
        alcove = null;
        excavated = null;
        BlockPos feet = mod.getPlayer().getBlockPos();
        // Resume only on actual rungs. After returning to the same floor cell
        // the headroom may have changed. Reusing an empty base under a low
        // ceiling made the failed tower blacklist the one usable shelter.
        base = b != null && feet.getX() == b.getX() && feet.getZ() == b.getZ()
                && feet.getY() > b.getY() && feet.getY() <= b.getY() + HEIGHT
                && solid(mod.getWorld(), b) && solid(mod.getWorld(), feet.down()) ? b : null;
        // The column survives a reconnect, but lastBase belongs to the old client.
        if (base == null && mod.getPlayer().isOnGround()) {
            // A saved three-block column needs just the last placement.
            for (int built = HEIGHT; built >= 3; built--) {
                BlockPos foot = feet.down(built);
                if (!existingPillar(mod.getWorld(), foot, built)) continue;
                if (targetForPillar(mod, foot)) {
                    base = foot;
                    Debug.logMessage("Enderman pillar: resuming at " + foot.toShortString());
                } else {
                    Debug.logMessage("Enderman pillar: no approach to " + foot.toShortString());
                }
                break;
            }
        }
        lastBase = base;
        retreating = false;
        pillarStarts = 0;
        lastSearch = null;
        huntingGround = null;
        watchingGround = false;
        lastInRangeMs = System.currentTimeMillis();
        lastReachableMs = System.currentTimeMillis();
        relocate = false;
        holding = false;
        returningUnderRoof = false;
        fighting = false;
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        World world = mod.getWorld();
        holding = false;
        returningUnderRoof = false;
        fighting = false;
        BlockPos feet = mod.getPlayer().getBlockPos();
        boolean atop = base != null && !relocate && (braced || mod.getPlayer().isOnGround())
                && onTop(mod, base);
        if (!atop) releaseBrace(mod);

        if (watchingGround) {
            if (!localTarget(mod) && System.currentTimeMillis() - lastInRangeMs < EMPTY_PILLAR_MS) {
                setDebugState("Watching the new hunting ground");
                return null;
            }
            watchingGround = false;
        }
        if (huntingGround != null) {
            boolean local = localTarget(mod);
            // A forest patch is a region. A sprint jump can pass over the
            // chosen cell and land on the very next block of the same patch.
            boolean arrived = huntingGround.contains(feet) || (huntingGround.near(feet, 2)
                    && world.getBlockState(feet.down()).isOf(Blocks.WARPED_NYLIUM));
            boolean ready = arrived || (local && (!seekingCover || underAttack(mod)));
            if (!ready || !mod.getPlayer().isOnGround()) {
                setDebugState(seekingCover ? "Moving to open ground for cover"
                        : "Looking for endermen on open warped nylium");
                return huntingGround;
            }
            huntingGround = null;
            lastSearch = null;
            if (!local) {
                // Give this ground the same observation period as a pillar.
                // Re-selecting immediately bounced between two empty patches.
                watchingGround = true;
                lastInRangeMs = System.currentTimeMillis();
                return null;
            }
        }

        if (awning != null) {
            if (covered(world, awning)) {
                roof = awning;
                lastInRangeMs = lastReachableMs = System.currentTimeMillis();
            } else {
                BlockPos next = nextRoofBlock(mod, awning, post);
                long now = System.currentTimeMillis();
                if (next != null && (!next.equals(roofBlock) || now - roofBlockTickMs > 5_000)) {
                    roofBlock = next;
                    roofPlacement = null;
                    roofBlockSinceMs = now;
                }
                roofBlockTickMs = now;
                boolean late = next != null && now - roofBlockSinceMs > ROOF_BLOCK_MS;
                if (late) Debug.logMessage("Enderman shelter: roof block " + next.toShortString()
                        + " will not go in, giving " + awning.toShortString() + " up");
                if (next != null && !late && !underAttack(mod)) {
                    if (roofPlacement != null) {
                        setDebugState("Building overhead cover");
                        return roofPlacement;
                    }
                    BlockPos stand = post != null && next.getX() == post.getX() && next.getZ() == post.getZ()
                            ? awning : next.down(2);
                    // BuilderProcess.java:511-525 tries a visible face before requesting
                    // a stand. On porchCases the adjacent cell was already within
                    // reach, but asking for its exact centre stalled the first roof.
                    if (!feet.equals(stand) && !BlockPlaceHelper.canSeePlacementFace(next)) {
                        setDebugState("Moving under the next roof block");
                        return new GetToBlockTask(stand);
                    }
                    setDebugState("Building overhead cover");
                    roofPlacement = new PlaceBlockTask(next, Blocks.NETHERRACK, Blocks.COBBLESTONE, Blocks.DIRT);
                    return roofPlacement;
                }
                rejected.add(awning);
            }
            awning = null;
            post = null;
        }

        if (alcove != null) {
            BlockPos stand = alcove.stand();
            if (covered(world, stand) && PlayerFit.standable(world, alcove.entry())) {
                roof = stand;
                excavated = stand;
                lastInRangeMs = lastReachableMs = System.currentTimeMillis();
            } else if (alcove.safe(mod)) {
                if (!feet.equals(alcove.outside()) && !feet.equals(alcove.entry())) {
                    setDebugState("Approaching the shelter entrance");
                    return new GetToBlockTask(alcove.outside());
                }
                for (BlockPos cut : alcove.cuts()) {
                    if (!world.getBlockState(cut).isAir()) {
                        setDebugState("Opening a two-block-high shelter");
                        return new adris.altoclef.tasks.construction.DestroyBlockTask(cut);
                    }
                }
                rejected.add(stand);
            } else {
                rejected.add(stand);
            }
            alcove = null;
        }
        if (roof != null) {
            if (relocate || !covered(world, roof)) {
                rejected.add(roof);
                roof = null;
            } else {
                return useRoof(mod, feet);
            }
        }
        if (atop) {
            // Baritone MovementPillar.java:232-240 keeps sneak through the
            // exposed landing. Keep it through the fight too. In shelterW
            // the first return hit put the player airborne and the chase
            // took over while the pillar still supported the footprint.
            mod.getInputControls().hold(Input.SNEAK);
            braced = true;
            holding = true;
            pillarStarts = 0;
            return fight(mod);
        }
        if (relocate) {
            // An unused pillar: walk to within 16 of the nearest enderman, then build again there.
            EndermanEntity near = nearestTarget(mod);
            if (near != null && near.distanceTo(mod.getPlayer()) > 16) {
                setDebugState("No enderman near the pillar: moving towards one");
                return new adris.altoclef.tasks.movement.GetToEntityTask(near, 14);
            }
            relocate = false;
            base = null;
            lastBase = null;
            lastInRangeMs = System.currentTimeMillis();
        }
        if (base != null && (pillarStarts > 3 || ((PillarTask.isActive() || pillarStarts > 0)
                && feet.getY() <= base.getY() && System.currentTimeMillis() - pillarStartMs > PILLAR_STALL_MS))) {
            // A pillar that does not rise: the same site twice (n47, n49) had the body bobbing on
            // the spot for ten minutes, the pillar restarted every few ticks. Give the site up.
            Debug.logMessage("Enderman pillar: " + base.toShortString() + " does not rise, giving it up");
            if (PillarTask.isActive()) PillarTask.stop();
            rejected.add(base);
            base = null;
            lastBase = null;
            pillarStarts = 0;
            return null;
        }
        if (base != null && PillarTask.isActive()) {
            holding = true;
            adris.altoclef.tasks.movement.CustomBaritoneGoalTask.claimRoute();
            setDebugState("Pillaring up to fight endermen");
            return null;
        }
        // The base of a partially built column is occupied. Trying to
        // walk to it mines the support out from under the player.
        boolean extending = base != null && feet.getX() == base.getX() && feet.getZ() == base.getZ()
                && feet.getY() > base.getY() && feet.getY() < base.getY() + HEIGHT
                && solid(world, feet.down()) && solid(world, base);
        if (base != null && !extending && !feet.equals(base) && !siteHolds(world, base)) {
            rejected.add(base);
            base = null;
        }
        boolean searched = false;
        EndermanEntity near = base == null ? nearestTarget(mod) : null;
        if (base == null && searchFrom == null && near != null && near.isAngry() && lastRoof != null
                && near.squaredDistanceTo(mod.getPlayer()) < RETREAT_TRIGGER * RETREAT_TRIGGER
                && lastRoof.isWithinDistance(feet, RETREAT_RANGE) && covered(world, lastRoof)) {
            Debug.logMessage("Enderman shelter: angry one close, back under " + lastRoof.toShortString());
            roof = lastRoof;
            retreating = true;
            lastInRangeMs = lastReachableMs = System.currentTimeMillis();
            return useRoof(mod, feet);
        }
        if (base == null && (System.currentTimeMillis() >= noSiteUntilMs
                || (near != null && !searchedWithTarget)
                || lastSearch == null || lastSearch.getSquaredDistance(feet) > 25)) {
            searched = true;
            searchedWithTarget = near != null;
            lastSearch = feet;
            // Baritone Avoidance.java:78 distinguishes calm endermen from
            // angry ones. Use existing cover before starting construction.
            roof = pickRoof(mod, feet);
            if (roof != null) {
                lastInRangeMs = lastReachableMs = System.currentTimeMillis();
                Debug.logMessage("Enderman shelter: low ceiling at " + roof.toShortString());
                return useRoof(mod, feet);
            }
            if (near != null) {
                if (searchFrom == null && !underAttack(mod)) {
                    awning = pickAwning(mod, feet);
                    if (awning == null) {
                        RoofSite site = planRoof(mod, feet, near);
                        if (site != null) {
                            awning = site.center();
                            post = site.post();
                            Debug.logMessage("Enderman shelter: building at " + awning.toShortString()
                                    + " with post at " + post.toShortString());
                        }
                    }
                    if (awning != null) {
                        setDebugState("Building a low roof under the canopy");
                        return new GetToBlockTask(awning);
                    }
                }
                base = pickSite(mod, searchFrom != null ? searchFrom : feet);
            }
            searchFrom = null;
            if (base == null) {
                alcove = pickAlcove(mod, feet);
                if (alcove != null) {
                    Debug.logMessage("Enderman shelter: recess at " + alcove.stand().toShortString());
                    return new GetToBlockTask(alcove.outside());
                }
                noSiteUntilMs = System.currentTimeMillis() + 5000;
            } else {
                Debug.logMessage("Enderman pillar: site " + base.toShortString());
            }
        }
        if (base == null) {
            if (!healthyEnoughToProvoke(mod) && !underAttack(mod)) {
                setDebugState("Healing before leaving for another site");
                return null;
            }
            // Avoidance.java:78 treats angry endermen as threats. On hillA
            // the close-range fallback started a fight in a gap below the
            // forest (137.8 s), before any protected site had been found.
            // Defend against an attacker, but keep a calm target calm.
            if (near != null && near.isAngry()) {
                setDebugState("Defending against an angry enderman");
                return new KillEntityTask(near);
            }
            if (searched) {
                seekingCover = near != null;
                huntingGround = huntingGround(mod, feet);
                if (huntingGround != null) return huntingGround;
            }
            if (near != null && near.distanceTo(mod.getPlayer()) > 16) {
                // FollowProcess.java:59-65 approaches a region, not melee range.
                setDebugState("Approaching a visible enderman to look for cover");
                return new adris.altoclef.tasks.movement.GetToEntityTask(near, 14);
            }
            if (near == null) {
                // The tracker knows one, but it is out of sight or on another floor, and there is no
                // forest ground in reach to look from. iron7 stood in its tunnel like that for minutes.
                long now = System.currentTimeMillis();
                if (idleWander != null) {
                    if (!(idleWander.isActive() && idleWander.isFinished()) && now - idleSinceMs < IDLE_WANDER_MS) {
                        setDebugState("Nothing on this floor, looking elsewhere");
                        return idleWander;
                    }
                    idleWander = null;
                    idleSinceMs = now;
                }
                if (now - idleTickMs > 2_000) idleSinceMs = now;
                idleTickMs = now;
                if (now - idleSinceMs > IDLE_MS) {
                    idleWander = new adris.altoclef.tasks.movement.TimeoutWanderTask(24);
                    idleSinceMs = now;
                    return idleWander;
                }
            }
            setDebugState(near == null ? "No exposed enderman on this floor"
                    : "Looking for cover before provoking an enderman");
            return null;
        }
        if (!extending && !feet.equals(base)) {
            setDebugState("Going to the pillar site " + base.toShortString());
            return new GetToBlockTask(base);
        }
        // A plant in the feet cell (warped fungus, roots) has no collision but catches the pillar's
        // placement ray: n47 and n49 bobbed on a fungus for ten minutes each. FastPlanner breaks
        // these before its own pillar legs (RealPlacement.obstructsPillarRay); do the same.
        if (kaptainwutax.tungsten.helpers.RealPlacement.obstructsPillarRay(world, feet)) {
            setDebugState("Clearing the plant off the pillar site");
            return new adris.altoclef.tasks.construction.DestroyBlockTask(feet);
        }
        if (!mod.getSlotHandler().forceEquipItem(buildItems(mod))) {
            setDebugState("No blocks for a pillar");
            return null;
        }
        if (pillarStarts == 0 || !base.equals(lastBase)) {
            pillarStartMs = System.currentTimeMillis();
            pillarStarts = 0;
        }
        pillarStarts++;
        PillarTask.startTo(base.getY() + HEIGHT, null, base.getX(), base.getZ());
        adris.altoclef.tasks.movement.CustomBaritoneGoalTask.claimRoute();
        lastBase = base;
        holding = true;
        setDebugState("Pillaring up to fight endermen");
        return null;
    }

    private void releaseBrace(AltoClef mod) {
        if (braced) {
            mod.getInputControls().release(Input.SNEAK);
            braced = false;
        }
    }

    private static boolean onTop(AltoClef mod, BlockPos base) {
        var player = mod.getPlayer();
        BlockPos top = base.up(HEIGHT);
        if (player.getBlockPos().getY() != top.getY() || !solid(mod.getWorld(), top.down())) return false;
        // A hit can lift the feet for several ticks. The body can still
        // land on the column while its horizontal box overlaps the top.
        var box = player.getBoundingBox();
        return box.minX < top.getX() + 1 && box.maxX > top.getX()
                && box.minZ < top.getZ() + 1 && box.maxZ > top.getZ();
    }

    private static boolean existingPillar(World world, BlockPos foot, int built) {
        // A tunnel floor also has three solid blocks under the player.
        // Require an isolated top before taking over the movement keys.
        BlockPos cap = foot.up(built - 1);
        for (Direction side : Direction.Type.HORIZONTAL) {
            if (solid(world, cap.offset(side))) return false;
        }
        for (int h = built; h <= HEIGHT + 1; h++) {
            if (solid(world, foot.up(h))) return false;
        }
        for (int h = 0; h < built; h++) {
            BlockPos block = foot.up(h);
            if (!world.getBlockState(block).isFullCube(world, block)) return false;
        }
        return safeSurroundings(world, foot);
    }

    // FollowProcess.java:49-72 gives the planner several goals offset from
    // live entities. In campRaw the nearest two were 14 and 15 blocks above
    // the two vacant patches the player kept revisiting. Look for an open
    // observation site beside their forest, never their hidden feet cell.
    private GetToAnyBlockTask huntingGround(AltoClef mod, BlockPos feet) {
        World world = mod.getWorld();
        BlockPos.Mutable scratch = new BlockPos.Mutable();
        var sites = new HashMap<Long, BlockPos>();
        if (!observed(feet)) {
            observedGround.addLast(feet.toImmutable());
            if (observedGround.size() > 8) observedGround.removeFirst();
        }
        var targets = mod.getEntityTracker().getTrackedEntities(EndermanEntity.class).stream()
                .filter(e -> e.isAlive() && accept.test(e) && !e.isAngry()
                        && e.squaredDistanceTo(mod.getPlayer()) <= 36 * 36
                        && world.getBlockState(e.getBlockPos().down()).isOf(Blocks.WARPED_NYLIUM))
                .sorted(Comparator.comparingDouble(e -> e.squaredDistanceTo(mod.getPlayer())))
                .limit(8).toList();
        for (EndermanEntity target : targets) {
            BlockPos center = target.getBlockPos();
            for (BlockPos stand : BlockPos.iterate(center.add(-10, -1, -10), center.add(10, 1, 10))) {
                int dx = stand.getX() - center.getX(), dz = stand.getZ() - center.getZ();
                int d = dx * dx + dz * dz;
                if (d < 5 * 5 || d > 10 * 10 || stand.getSquaredDistance(feet) > 32 * 32
                        || (seekingCover && observed(stand))
                        || !openGround(world, stand, scratch)) continue;
                // Do not surface beneath a second member of the group.
                boolean close = false;
                for (EndermanEntity other : targets) {
                    if (stand.getSquaredDistance(other.getBlockPos()) < 5 * 5) { close = true; break; }
                }
                if (!close && visibleFromRoof(mod, Vec3d.ofBottomCenter(stand).add(0, 1.62, 0), target))
                    offerGround(sites, feet, stand);
            }
        }
        if (!sites.isEmpty()) {
            // FollowProcess.java:59-65 ends the approach near the offset goal.
            // Seeing the same calm target from the final stair does not put us
            // on its terrace. In forest_shelf we built on that stair at x=10
            // and waited out of reach, four blocks short of the chosen site.
            // A real attack can still interrupt the approach above.
            seekingCover = true;
            Debug.logMessage("Enderman hunt: forest overlooks " + sites.values());
            return new GetToAnyBlockTask(sites.values());
        }

        // ExploreProcess.java:108-155 skips explored patches. BlockScanner.java:653-658
        // keeps the nearest 40 blocks, which can all be inside the spawn exclusion
        // radius. Search beyond it, broadening the ring once if all sites are old.
        for (int radius : new int[]{32, 48}) {
            int inner = radius == 32 ? 24 : 32;
            for (BlockPos stand : BlockPos.iterate(feet.add(-radius, -3, -radius), feet.add(radius, 3, radius))) {
                int dx = stand.getX() - feet.getX(), dz = stand.getZ() - feet.getZ();
                int d = dx * dx + dz * dz;
                if (d < inner * inner || d > radius * radius || !openGround(world, stand, scratch)
                        || observed(stand)) continue;
                offerGround(sites, feet, stand);
            }
            if (!sites.isEmpty()) return new GetToAnyBlockTask(sites.values());
        }
        return null;
    }

    private boolean observed(BlockPos stand) {
        for (BlockPos old : observedGround) {
            if (old.getSquaredDistance(stand) < 12 * 12) return true;
        }
        return false;
    }

    private static boolean openGround(World world, BlockPos stand, BlockPos.Mutable scratch) {
        return world.isChunkLoaded(stand.getX() >> 4, stand.getZ() >> 4)
                && world.getBlockState(scratch.set(stand).move(Direction.DOWN)).isOf(Blocks.WARPED_NYLIUM)
                && PlayerFit.standable(world, stand) && !solid(world, stand.up(2))
                && !RouteHazards.lethalColumn(world, stand.getX(), stand.getY(), stand.getZ(), scratch);
    }

    private static void offerGround(HashMap<Long, BlockPos> sites, BlockPos feet, BlockPos stand) {
        // Keep separate levels while bounding the minimum heuristic per expanded node.
        long key = BlockPos.asLong(stand.getX() >> 3, stand.getY() >> 3, stand.getZ() >> 3);
        BlockPos old = sites.get(key);
        if (old == null || stand.getSquaredDistance(feet) < old.getSquaredDistance(feet))
            sites.put(key, stand.toImmutable());
    }

    // Baritone Avoidance.java:78 treats angry endermen as threats. A threat
    // behind another floor should not become a dig goal. In shelterG the
    // fallback chase mined up seven blocks and took six hits in the shaft.
    private boolean sameEncounter(AltoClef mod, EndermanEntity e) {
        // Inside the 24-block spawn exclusion radius a nearby curtain can
        // be opened from cover. Beyond it, require a sight line. Equal Y
        // alone repeatedly selected a hidden target 57 blocks away in shelterR.
        return e.isAlive() && accept.test(e) && ((Math.abs(e.getY() - mod.getPlayer().getY()) <= 1
                && e.squaredDistanceTo(mod.getPlayer()) <= 24 * 24)
                || visibleFromRoof(mod, mod.getPlayer().getEyePos(), e));
    }

    private EndermanEntity nearestTarget(AltoClef mod) {
        EndermanEntity near = null;
        for (EndermanEntity e : mod.getEntityTracker().getTrackedEntities(EndermanEntity.class)) {
            if ((near == null || e.squaredDistanceTo(mod.getPlayer()) < near.squaredDistanceTo(mod.getPlayer()))
                    && sameEncounter(mod, e)) near = e;
        }
        return near;
    }

    private boolean localTarget(AltoClef mod) {
        for (EndermanEntity e : mod.getEntityTracker().getTrackedEntities(EndermanEntity.class)) {
            if (sameEncounter(mod, e)) return true;
        }
        return false;
    }

    // Avoidance.java:77-78 distinguishes calm piglins and endermen from
    // threats. A correct crosshair alone cannot protect them in a crowd.
    // PlayerEntity.doSweepingAttack checks both the victim's expanded box
    // and a radius of three around the player. A moving victim's box on
    // the client lagged the server by the first hit in both cornerMixed
    // trials (20 -> 19.06). Check the player's reach before provoking.
    private static boolean couldProvokeNeighbour(AltoClef mod, EndermanEntity target) {
        var player = mod.getPlayer();
        for (Entity other : mod.getWorld().getOtherEntities(player, player.getBoundingBox().expand(3.0))) {
            if (other == target || !other.isAlive() || other.squaredDistanceTo(player) >= 9) continue;
            if (other instanceof ZombifiedPiglinEntity || other instanceof EndermanEntity e && !e.isAngry()) {
                return true;
            }
        }
        return false;
    }

    private Task useRoof(AltoClef mod, BlockPos feet) {
        var player = mod.getPlayer();
        if (feet.equals(roof) && player.isOnGround()) {
            holding = true;
            retreating = false;
            lastRoof = roof;
            return fight(mod);
        }
        // Turning to fight on the way back is the fight in the open the roof is there to avoid.
        if (retreating && underAttack(mod)) returningUnderRoof = fighting = true;
        // Baritone PathingBehavior.java:153-157 checks the current movement
        // before handing off. A solid floor alone (MovementTraverse.java:365-369)
        // is not a safe handoff in combat. In latchReturn tick 493 the feet
        // were 0.08 blocks outside the centre. Tick 498 sprinted at the mob.
        // Both callers validated all nine floor and ceiling cells. Keep the
        // return only inside that footprint with a clear sweep to the centre.
        // A server correction can clear onGround for the first tick.
        if (feet.getY() == roof.getY() && Math.abs(feet.getX() - roof.getX()) <= 1
                && Math.abs(feet.getZ() - roof.getZ()) <= 1
                && mod.getWorld().isSpaceEmpty(player, player.getBoundingBox().stretch(
                        roof.getX() + 0.5 - player.getX(), 0, roof.getZ() + 0.5 - player.getZ()))) {
            returningUnderRoof = true;
            fighting = underAttack(mod);
        }
        if (feet.equals(roof)) return null;
        setDebugState("Going under a low ceiling");
        return new GetToBlockTask(roof);
    }

    /** A pearl in walking distance on this floor. It is fetched before the next enderman is provoked. */
    private static boolean pearlNearby(AltoClef mod) {
        return mod.getEntityTracker().itemDropped(Items.ENDER_PEARL)
                && mod.getEntityTracker().getClosestItemDrop(Items.ENDER_PEARL)
                .filter(p -> p.squaredDistanceTo(mod.getPlayer()) < 12 * 12
                        && Math.abs(p.getY() - mod.getPlayer().getY()) < 3).isPresent();
    }

    private Task fight(AltoClef mod) {
        if (System.currentTimeMillis() - lastInRangeMs > EMPTY_PILLAR_MS) {
            relocate = true;
            return null;
        }
        long tick = System.currentTimeMillis();
        boolean pearl = pearlNearby(mod);
        EndermanEntity angry = null;
        EndermanEntity calm = null;
        double angryD = Double.MAX_VALUE, calmD = Double.MAX_VALUE;
        for (EndermanEntity e : mod.getEntityTracker().getTrackedEntities(EndermanEntity.class)) {
            if (!e.isAlive() || !accept.test(e)) continue;
            double d = e.squaredDistanceTo(mod.getPlayer());
            if (e.isAngry()) {
                // A close attacker can briefly move behind the jamb. Do not
                // leave for a drop while it can walk straight back around it.
                // A hidden attacker on a different floor is another matter.
                if (roof != null && Math.abs(e.getY() - roof.getY()) > 1
                        && !visibleFromRoof(mod, mod.getPlayer().getEyePos(), e)) {
                    if (tick - angrySeenMs.getOrDefault(e.getId(), 0L) > HIDDEN_ANGRY_MS) continue;
                } else {
                    angrySeenMs.put(e.getId(), tick);
                }
                if (d < angryD) { angryD = d; angry = e; }
            } else if (!pearl && tick >= ignoredUntil.getOrDefault(e.getId(), 0L) && d < calmD && d < PROVOKE_RANGE * PROVOKE_RANGE && mod.getPlayer().canSee(e)
                    && (roof != null || canApproachPillar(mod.getWorld(), base, e))) {
                // Vanilla angers an enderman only when the player sees it and looks within about
                // 0.025/distance of its eyes; one behind a fungus cannot be provoked (n44 spent most
                // of its samples "provoking" and got 3 pearls in 16 minutes).
                calmD = d; calm = e;
            }
        }
        if (angry == null && calm == null && roof != null && roof.equals(excavated)) {
            BlockPos opening = sightOpening(mod);
            if (opening != null) {
                fighting = true;
                lastInRangeMs = System.currentTimeMillis();
                setDebugState("Opening a sight line from cover");
                return new adris.altoclef.tasks.construction.DestroyBlockTask(opening);
            }
        }
        fighting = angry != null || calm != null;
        if (fighting) {
            lastInRangeMs = System.currentTimeMillis();
            // MovementHelper.java:709-713 selects the appropriate item for
            // the next action. Use AbstractKillEntityTask's inventory ranking
            // here too. At 203.5 s in hillB the roof was finished but the
            // player was still swinging its last stack of netherrack.
            if (mod.getFoodChain().isTryingToEat()) {
                setDebugState("Eating under cover");
                return null;
            }
            // Keep the change through knockback. Re-equipping twice on
            // every return would repeatedly reset the attack cooldown.
            EndermanEntity target = angry != null ? angry : calm;
            if (singleTargetId != target.getId() && couldProvokeNeighbour(mod, target)) {
                singleTargetId = target.getId();
                Debug.logMessage("Enderman shelter: avoiding a sweep beside another mob");
            }
            boolean avoidSweep = target.getId() == singleTargetId;
            if (avoidSweep ? AbstractKillEntityTask.equipSingleTarget(mod)
                    : AbstractKillEntityTask.equipWeapon(mod)) {
                setDebugState(avoidSweep ? "Avoiding a sweep under cover" : "Switching out of building blocks");
                return null;
            }
        }
        // Reachable means it is actually being hurt. canHitEntity alone said yes for ten minutes on
        // n57 while every swing met the pillar's own edge and the enderman stood at full health.
        if (angry == null) {
            lastReachableMs = System.currentTimeMillis();
            watchedId = -1;
        } else {
            if (angry.getId() != watchedId) {
                watchedId = angry.getId();
                watchedHealth = angry.getHealth();
                lastReachableMs = System.currentTimeMillis();
            } else if (angry.getHealth() < watchedHealth) {
                watchedHealth = angry.getHealth();
                lastReachableMs = System.currentTimeMillis();
            }
        }
        if (System.currentTimeMillis() - lastReachableMs > UNREACHED_MS) {
            // An angry enderman that cannot path to the pillar's foot stands where it is for good
            // (n46: nine minutes "waiting for it to come in reach"). Build the next pillar where it
            // can: next to it. Fighting it on the ground instead was tried and is what put n48 in
            // the lava sea, knocked off a rim in the melee.
            searchFrom = angry.getBlockPos();
            rejected.add(roof != null ? roof : base);
            roof = null;
            lastReachableMs = System.currentTimeMillis();
            base = null;
            lastBase = null;
            return null;
        }
        if (angry != null) {
            // ⛔ NEVER STARE AT AN ANGRY ONE THAT IS NOT IN REACH. Vanilla's ChasePlayerGoal stops
            // the enderman's navigation while its target looks at its head: measured on
            // mob_endermen_shelter, a bot that stared had the enderman stand twelve blocks off for
            // the whole run. Look at its feet and it walks up; aim at the top of the body to swing.
            Vec3d aim = roof == null ? pillarAim(mod, angry) : null;
            if (roof == null ? aim != null : LookHelper.canHitEntity(mod, angry)) {
                LookHelper.lookAt(mod, roof == null ? aim : LookHelper.getOptimalAimPoint(mod, angry));
                boolean sweepRisk = mod.getPlayer().getMainHandStack().isIn(net.minecraft.registry.tag.ItemTags.SWORDS)
                        && (angry.getId() == singleTargetId || couldProvokeNeighbour(mod, angry));
                if (!sweepRisk && (roof != null || braced) && mod.getPlayer().getAttackCooldownProgress(0) >= 1
                        && mod.getControllerExtras().attackIfTargeted(angry)) {
                    (roof != null ? roofTargets : pillarTargets).add(angry.getId());
                }
                setDebugState("Hitting the enderman from cover");
            } else {
                LookHelper.lookAt(mod, angry.getPos());
                setDebugState("Waiting in cover for the enderman to come in reach");
            }
            return null;
        }
        if (calm != null && healthyEnoughToProvoke(mod)) {
            // neth2 (2026-12-23) stared at one for six minutes with pearls lying outside. Whatever hid
            // its eyes from the server, eight seconds are enough to know that this one will not turn.
            if (provokedId != calm.getId() || tick - provokedTickMs > 1_000) {
                provokedId = calm.getId();
                provokedSinceMs = tick;
            }
            provokedTickMs = tick;
            if (tick - provokedSinceMs > PROVOKE_MS) {
                ignoredUntil.put(calm.getId(), tick + IGNORE_MS);
                Debug.logMessage("Enderman shelter: " + calm.getBlockPos().toShortString()
                        + " does not react, leaving it for a while");
                fighting = false;
                return null;
            }
            LookHelper.lookAt(mod, calm.getEyePos());
            setDebugState("Provoking an enderman from cover");
            return null;
        }
        setDebugState(healthyEnoughToProvoke(mod) ? "Waiting in cover for an enderman"
                : "Healing in cover before provoking the next enderman");
        return null;
    }

    // Baritone RotationUtils.java:234-237 checks reach and obstruction
    // from the actual pose. The nearest point on the head can be hidden
    // by the pillar edge even when a farther corner is in plain sight.
    static Vec3d pillarAim(AltoClef mod, net.minecraft.entity.LivingEntity target) {
        var player = mod.getPlayer();
        Vec3d eye = player.getEyePos();
        double reach = player.getEntityInteractionRange();
        var box = target.getBoundingBox();
        double y = box.maxY - 0.03;
        if (eye.y - y > reach || eye.squaredDistanceTo(target.getEyePos()) > (reach + 1) * (reach + 1)) {
            return null;
        }
        double[] xs = {target.getX(), box.minX + 0.03, box.maxX - 0.03};
        double[] zs = {target.getZ(), box.minZ + 0.03, box.maxZ - 0.03};
        for (double x : xs) {
            for (double z : zs) {
                Vec3d point = new Vec3d(x, y, z);
                if (eye.squaredDistanceTo(point) <= reach * reach
                        && LookHelper.raycast(player, eye, point, reach).getType() == HitResult.Type.MISS) {
                    return point;
                }
            }
        }
        return null;
    }

    /** A 2.9-block enderman cannot enter a two-block gap. Require a solid floor
     * throughout the same footprint so it cannot stand one level lower inside it. */
    private static boolean covered(World world, BlockPos feet) {
        BlockPos ceiling = feet.up(2);
        if (!world.getBlockState(ceiling).isFullCube(world, ceiling)) return false;
        if (!PlayerFit.standable(world, feet) || RouteHazards.lethalColumn(world, feet.getX(),
                feet.getY(), feet.getZ(), new BlockPos.Mutable())) return false;
        return hasCoverFootprint(world, feet);
    }

    private static boolean hasCoverFootprint(World world, BlockPos feet) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos top = feet.add(dx, 2, dz);
                BlockPos floor = feet.add(dx, -1, dz);
                if (!world.getBlockState(top).isFullCube(world, top)
                        || !world.getBlockState(floor).isFullCube(world, floor)) return false;
            }
        }
        return true;
    }

    // At Y=51 in dec15-step-shelterE there is no pillar site or existing
    // shelter. A two-deep recess in the wall retains the same roof and floor.
    private record Alcove(BlockPos outside, Direction inward) {
        BlockPos entry() { return outside.offset(inward); }
        BlockPos stand() { return outside.offset(inward, 2); }
        List<BlockPos> cuts() { return List.of(entry().up(), entry(), stand().up(), stand()); }

        // A target can walk sideways while the player heals (alcoveFail,
        // 17-21 s). Project its eye ray onto the outer face of the entrance.
        // Allow one side block, the same cut sightOpening verifies from
        // inside. Keep the floor, sill and ceiling intact.
        boolean canOpenView(AltoClef mod, EndermanEntity target) {
            Vec3d eye = Vec3d.ofBottomCenter(stand()).add(0, 1.62, 0);
            Vec3d delta = target.getEyePos().subtract(eye);
            double depth = -delta.x * inward.getOffsetX() - delta.z * inward.getOffsetZ();
            if (depth <= 1.5 || delta.lengthSquared() > PROVOKE_RANGE * PROVOKE_RANGE) return false;
            Vec3d lip = eye.add(delta.multiply(1.5 / depth));
            double height = lip.y - stand().getY();
            if (height >= 2 || height <= 0) return false;
            double offset = inward.getOffsetX() == 0 ? lip.x - eye.x : lip.z - eye.z;
            if (Math.abs(offset) < 0.5) return true;
            if (Math.abs(offset) >= 1.5 || height <= 1) return false;
            BlockPos window = BlockPos.ofFloored(lip.add(Vec3d.of(inward.getVector()).multiply(0.001)));
            if (!safeCut(mod, window)) return false;
            // RotationUtils.java:234-237. The original ray from outside()
            // can miss another wall in front of the proposed side window.
            Vec3d beyond = lip.subtract(Vec3d.of(inward.getVector()).multiply(0.001));
            return LookHelper.raycast(mod.getPlayer(), beyond, target.getEyePos(), PROVOKE_RANGE)
                    .getType() == HitResult.Type.MISS;
        }

        boolean safe(AltoClef mod) {
            World world = mod.getWorld();
            if (!PlayerFit.standable(world, outside) || !hasCoverFootprint(world, stand())) return false;
            if (RouteHazards.lethalColumn(world, outside.getX(), outside.getY(), outside.getZ(),
                    new BlockPos.Mutable())) return false;
            // Baritone MovementHelper.java:96-113. Recheck every cut before
            // mining, including protection and fluids revealed by a prior cut.
            for (BlockPos cut : cuts()) if (!safeCut(mod, cut)) return false;
            return true;
        }

        static boolean safeCut(AltoClef mod, BlockPos cut) {
            World world = mod.getWorld();
            var state = world.getBlockState(cut);
            if (state.isAir()) return true;
            if (!state.isFullCube(world, cut) || !BreakRules.canBreak(world, cut, state)
                    || mod.getExtraBaritoneSettings().shouldAvoidBreaking(cut)
                    || world.getBlockState(cut.up()).getBlock() instanceof net.minecraft.block.FallingBlock)
                return false;
            for (Direction side : Direction.values()) {
                if (side != Direction.DOWN && !world.getFluidState(cut.offset(side)).isEmpty()) return false;
            }
            return true;
        }
    }

    // Both rays must hit the same wall block. A wandering target can move
    // behind the side of the recess, but never dig through a second wall
    // or into another storey to pursue it (dec15-step-shelterE).
    private BlockPos sightOpening(AltoClef mod) {
        Vec3d eye = mod.getPlayer().getEyePos();
        for (EndermanEntity e : mod.getEntityTracker().getTrackedEntities(EndermanEntity.class)) {
            if (!e.isAlive() || !accept.test(e) || e.getEyePos().squaredDistanceTo(eye) > PROVOKE_RANGE * PROVOKE_RANGE)
                continue;
            var hit = LookHelper.raycast(mod.getPlayer(), eye, e.getEyePos(), PROVOKE_RANGE);
            BlockPos wall = hit.getBlockPos();
            if (hit.getType() != HitResult.Type.BLOCK || wall.getY() != roof.getY() + 1
                    || wall.getSquaredDistance(roof.up()) > 2) continue;
            var reverse = LookHelper.raycast(mod.getPlayer(), e.getEyePos(), eye, PROVOKE_RANGE);
            if (reverse.getType() == HitResult.Type.BLOCK && wall.equals(reverse.getBlockPos())
                    && Alcove.safeCut(mod, wall)) return wall;
        }
        return null;
    }

    private Alcove pickAlcove(AltoClef mod, BlockPos feet) {
        World world = mod.getWorld();
        Alcove best = null;
        double cost = Double.POSITIVE_INFINITY;
        var targets = mod.getEntityTracker().getTrackedEntities(EndermanEntity.class);
        for (BlockPos cell : BlockPos.iterate(feet.add(-SITE_SEARCH_RADIUS, -1, -SITE_SEARCH_RADIUS),
                feet.add(SITE_SEARCH_RADIUS, 1, SITE_SEARCH_RADIUS))) {
            if (cell.getSquaredDistance(feet) >= cost || !world.getBlockState(cell).isAir()
                    || !world.getBlockState(cell.up()).isAir() || !solid(world, cell.down())) continue;
            for (Direction dir : Direction.Type.HORIZONTAL) {
                if (!solid(world, cell.offset(dir))) continue;
                Alcove plan = new Alcove(cell.toImmutable(), dir);
                if (rejected.contains(plan.stand()) || !plan.safe(mod)) continue;
                Vec3d eye = Vec3d.ofBottomCenter(cell).add(0, 1.62, 0);
                for (EndermanEntity e : targets) {
                    if (!e.isAlive() || !accept.test(e) || !visibleFromRoof(mod, eye, e)) continue;
                    if (!plan.canOpenView(mod, e)) continue;
                    cost = cell.getSquaredDistance(feet);
                    best = plan;
                    break;
                }
            }
        }
        return best;
    }

    // Baritone RotationUtils.java:237 checks the actual ray before accepting
    // a reachable target. In dec15-step-shelterE the injured enderman moved
    // from Y=39 to Y=51. Its anger kept every shelter on the lower floor
    // occupied even though a different enderman was visible there.
    private static boolean visibleFromRoof(AltoClef mod, Vec3d eye, EndermanEntity target) {
        if (target.squaredDistanceTo(eye) > PROVOKE_RANGE * PROVOKE_RANGE) return false;
        if (LookHelper.raycast(mod.getPlayer(), eye, target.getEyePos(), PROVOKE_RANGE)
                .getType() == HitResult.Type.MISS) return true;
        // Provocation needs eye contact. An already angry enderman can stand
        // with its head hidden by the lip of the roof and its body exposed.
        return target.isAngry() && LookHelper.raycast(mod.getPlayer(), eye,
                target.getBoundingBox().getCenter(), PROVOKE_RANGE).getType() == HitResult.Type.MISS;
    }

    private boolean underAttack(AltoClef mod) {
        for (EndermanEntity e : mod.getEntityTracker().getTrackedEntities(EndermanEntity.class))
            if (e.isAlive() && e.isAngry() && accept.test(e)) return true;
        return false;
    }

    // BuilderProcess.java:492-515,1050-1058. Only extend a real support:
    // the underside of an existing canopy or a side face already placed.
    // In the open, extend the ground upwards beside the footprint, then
    // attach the ceiling to its top side face (BuilderProcess.java:492-515).
    // This leaves the player at ground level after the fight. On rangeB
    // both isolated towers lost the player to a hit and a fall.
    private record RoofSite(BlockPos center, BlockPos post) {}

    private RoofSite planRoof(AltoClef mod, BlockPos feet, EndermanEntity target) {
        // BuilderProcess.java:492-515 checks neighbouring supports. The
        // player's current cell may be on the edge of a usable patch. In
        // gateA one corner was a block low, so we built a pillar instead
        // and left it at 242 s while the enderman was still angry.
        // Look one footprint away in each direction and allow a single
        // step. nextRoofBlock checks every support and the entire bill.
        World world = mod.getWorld();
        int best = Integer.MAX_VALUE;
        RoofSite result = null;
        for (BlockPos cell : BlockPos.iterate(feet.add(-3, -1, -3), feet.add(3, 1, 3))) {
            int cost = cell.getManhattanDistance(feet);
            if (cost >= best || rejected.contains(cell) || !PlayerFit.standable(world, cell)) continue;
            BlockPos center = cell.toImmutable();
            BlockPos support = pickPost(mod, center, target);
            if (support != null) {
                result = new RoofSite(center, support);
                best = cost;
                if (best == 0) break;
            }
        }
        return result;
    }

    private BlockPos pickPost(AltoClef mod, BlockPos center, EndermanEntity target) {
        Vec3d eye = Vec3d.ofBottomCenter(center).add(0, 1.62, 0);
        if (!visibleFromRoof(mod, eye, target)) return null;
        Vec3d delta = target.getEyePos().subtract(eye);
        double depth = Math.max(Math.abs(delta.x), Math.abs(delta.z));
        if (depth <= 1.5 || 1.5 * delta.y >= 0.38 * depth) return null;
        // Keep the post out of the approach lane and the sight line.
        for (Direction side : Direction.Type.HORIZONTAL) {
            if (Math.abs(side.getOffsetX() * delta.x + side.getOffsetZ() * delta.z) >= depth) continue;
            BlockPos foot = center.offset(side, 2);
            if (nextRoofBlock(mod, center, foot) != null) return foot;
        }
        return null;
    }

    private static BlockPos nextRoofBlock(AltoClef mod, BlockPos center, BlockPos post) {
        World world = mod.getWorld();
        int remaining = mod.getItemStorage().getItemCount(Items.NETHERRACK, Items.COBBLESTONE, Items.DIRT);
        BlockPos support = null;
        if (post != null) {
            if (!world.getBlockState(post.down()).isFullCube(world, post.down())) return null;
            for (int h = 0; h <= 2; h++) {
                BlockPos block = post.up(h);
                if (world.getBlockState(block).isFullCube(world, block)) continue;
                if (--remaining < 0 || !world.getBlockState(block).isAir()
                        || mod.getExtraBaritoneSettings().shouldAvoidPlacingAt(block)
                        || !world.getWorldBorder().contains(block)) return null;
                if (support == null) support = block;
            }
        }
        BlockPos next = null;
        int distance = Integer.MAX_VALUE;
        for (BlockPos cell : BlockPos.iterate(center.add(-1, 0, -1), center.add(1, 0, 1))) {
            BlockPos top = cell.up(2);
            if (!PlayerFit.standable(world, cell) || !world.getBlockState(cell.down()).isFullCube(world, cell.down())
                    || RouteHazards.lethalColumn(world, cell.getX(), cell.getY(), cell.getZ(), new BlockPos.Mutable()))
                return null;
            if (world.getBlockState(top).isFullCube(world, top)) continue;
            if (--remaining < 0 || !world.getBlockState(top).isAir()
                    || mod.getExtraBaritoneSettings().shouldAvoidPlacingAt(top)
                    || !world.getWorldBorder().contains(top)) return null;
            int d = cell.getManhattanDistance(center);
            if (d >= distance) continue;
            for (Direction side : Direction.values()) {
                if (side != Direction.DOWN && WorldHelper.canPlaceAgainst(top.offset(side))) {
                    next = top;
                    distance = d;
                    break;
                }
            }
        }
        return support != null ? support : next;
    }

    private BlockPos pickAwning(AltoClef mod, BlockPos feet) {
        World world = mod.getWorld();
        BlockPos nearest = null;
        double best = Double.POSITIVE_INFINITY;
        var targets = mod.getEntityTracker().getTrackedEntities(EndermanEntity.class);
        for (BlockPos cell : BlockPos.iterate(feet.add(-SITE_SEARCH_RADIUS, 0, -SITE_SEARCH_RADIUS),
                feet.add(SITE_SEARCH_RADIUS, 0, SITE_SEARCH_RADIUS))) {
            double cost = cell.getSquaredDistance(feet);
            if (cost >= best || rejected.contains(cell) || !world.getBlockState(cell.up(2)).isAir()
                    || !WorldHelper.canPlaceAgainst(cell.up(3))) continue;
            Vec3d eye = Vec3d.ofBottomCenter(cell).add(0, 1.62, 0);
            for (EndermanEntity target : targets) {
                if (!target.isAlive() || !accept.test(target) || !visibleFromRoof(mod, eye, target)) continue;
                Vec3d delta = target.getEyePos().subtract(eye);
                double depth = Math.max(Math.abs(delta.x), Math.abs(delta.z));
                if (depth <= 1.5 || 1.5 * delta.y >= 0.38 * depth) continue;
                if (nextRoofBlock(mod, cell, null) != null) {
                    nearest = cell.toImmutable();
                    best = cost;
                }
                break;
            }
        }
        return nearest;
    }

    private BlockPos pickRoof(AltoClef mod, BlockPos feet) {
        World world = mod.getWorld();
        BlockPos nearest = null;
        double best = Double.POSITIVE_INFINITY;
        var targets = mod.getEntityTracker().getTrackedEntities(EndermanEntity.class);
        for (BlockPos cell : BlockPos.iterate(feet.add(-SITE_SEARCH_RADIUS, -1, -SITE_SEARCH_RADIUS),
                feet.add(SITE_SEARCH_RADIUS, 1, SITE_SEARCH_RADIUS))) {
            double cost = cell.getSquaredDistance(feet);
            if (cost >= best || rejected.contains(cell) || !covered(world, cell)) continue;
            Vec3d eye = Vec3d.ofBottomCenter(cell).add(0, 1.62, 0);
            for (EndermanEntity e : targets) {
                if (!e.isAlive() || !accept.test(e) || !visibleFromRoof(mod, eye, e)) continue;
                nearest = cell.toImmutable();
                best = cost;
                break;
            }
        }
        return nearest;
    }

    /** The nearest acceptable site, the feet cell first. */
    private BlockPos pickSite(AltoClef mod, BlockPos from) {
        World world = mod.getWorld();
        List<BlockPos> candidates = new ArrayList<>();
        for (int dx = -SITE_SEARCH_RADIUS; dx <= SITE_SEARCH_RADIUS; dx++) {
            for (int dz = -SITE_SEARCH_RADIUS; dz <= SITE_SEARCH_RADIUS; dz++) {
                // ±1 only: a site two blocks up or down is usually one the route has to dig to, and
                // the dig is how n45 opened a lava pocket on itself (dead at 4:21).
                for (int dy = -1; dy <= 1; dy++) {
                    candidates.add(from.add(dx, dy, dz));
                }
            }
        }
        candidates.sort(Comparator.comparingDouble(p -> p.getSquaredDistance(from)));
        for (BlockPos p : candidates) {
            if (rejected.contains(p)) continue;
            if (!siteHolds(world, p)) continue;
            if (targetForPillar(mod, p)) return p;
        }
        return null;
    }

    private boolean targetForPillar(AltoClef mod, BlockPos foot) {
        // RotationUtils.java:234-237 checks a ray from the intended eye.
        // On shelterM the nearest site was blind. Check the crouching pose
        // used for the fight, including when resuming an existing column.
        Vec3d eye = Vec3d.ofBottomCenter(foot.up(HEIGHT)).add(0, 1.27, 0);
        for (EndermanEntity target : mod.getEntityTracker().getTrackedEntities(EndermanEntity.class)) {
            if (target.isAlive() && accept.test(target) && visibleFromRoof(mod, eye, target)
                    && canApproachPillar(mod.getWorld(), foot, target)) return true;
        }
        return false;
    }

    /**
     * Reject a sealed pocket before staring at its occupant. On threeNearB
     * only three standing cells were connected behind the stem. The eyes
     * were visible but the enderman could never walk to the column.
     *
     * Baritone MovementTraverse.java:85 checks support, MovementAscend.java:70-96
     * checks clearance above the takeoff and MovementDescend.java:143-169
     * follows the empty shaft to the landing. Use a three-high body and no
     * digging. Stop as soon as the pocket opens out. A larger area is unknown.
     */
    private static boolean canApproachPillar(World world, BlockPos foot, EndermanEntity target) {
        if (target.isAngry() || !solid(world, target.getBlockPos().down())) return true;
        BlockPos start = target.getBlockPos();
        List<BlockPos> open = new ArrayList<>();
        Set<BlockPos> seen = new HashSet<>();
        open.add(start);
        seen.add(start);
        for (int i = 0; i < open.size(); i++) {
            BlockPos pos = open.get(i);
            if (pos.getManhattanDistance(start) >= 4) return true;
            if (Math.abs(pos.getX() - foot.getX()) <= 1 && Math.abs(pos.getZ() - foot.getZ()) <= 1
                    && pos.getY() >= foot.getY() - 1 && pos.getY() <= foot.getY()) return true;
            for (Direction side : Direction.Type.HORIZONTAL) {
                BlockPos next = pos.offset(side);
                if (next.getX() == foot.getX() && next.getZ() == foot.getZ()) continue;
                if (solid(world, next)) {
                    if (solid(world, pos.up(3))) continue;
                    next = next.up();
                }
                if (solid(world, next) || solid(world, next.up()) || solid(world, next.up(2))) continue;
                while (pos.getY() - next.getY() < 3 && !solid(world, next.down())) next = next.down();
                if (solid(world, next.down()) && seen.add(next)) open.add(next);
            }
        }
        return false;
    }

    /**
     * The body can stand at {@code b}, its column is clear for the pillar and the body on top, it is
     * not the top of a pillar, and no surface within two blocks lets an enderman stand with its feet
     * above ground level and below the top of the player.
     *
     * <p>⛔ "NOTHING SOLID WITHIN TWO BLOCKS UP TO +3" WAS THE FIRST FORM, AND A WARPED FOREST HAS NO
     * SUCH PLACE: 30 minutes from rung-ender logged "No site for a pillar" and 1 pearl in 9 minutes.
     * A wall, a trunk or a canopy is harmless unless something can stand on it at those heights.
     */
    static boolean siteHolds(World world, BlockPos b) {
        return siteHolds(world, b, HEIGHT, 3);
    }

    /** The same for a pillar of {@code height} against a mob that needs {@code mobHeight} clear blocks. */
    static boolean siteHolds(World world, BlockPos b, int height, int mobHeight) {
        BlockPos.Mutable s = new BlockPos.Mutable();
        if (!PlayerFit.standable(world, b)) return false;
        if (RouteHazards.lethalColumn(world, b.getX(), b.getY(), b.getZ(), s)) return false;
        // PillarTask can make the last placement under a two-block ceiling.
        for (int dy = 1; dy <= height + 1; dy++) {
            if (solid(world, b.up(dy))) return false;
        }
        return safeSurroundings(world, b, height, mobHeight);
    }

    private static boolean safeSurroundings(World world, BlockPos b) {
        return safeSurroundings(world, b, HEIGHT, 3);
    }

    private static boolean safeSurroundings(World world, BlockPos b, int height, int mobHeight) {
        BlockPos.Mutable s = new BlockPos.Mutable();
        // Ground on every side, at most two blocks down: stepping off the pillar must be a short
        // drop, never a cliff (n48: a pillar by a drop, the body stepped off its top and fell 29
        // blocks into lava). This also keeps the top of a pillar from passing as a site.
        // Two blocks out, not one: n50 pillared on a warped fungus crown at y 82 whose first ring
        // was solid wart and whose second was a thirty-block drop, was hit on top and fell.
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) continue;
                BlockPos n = b.add(dx, 0, dz);
                if (!solid(world, n) && !solid(world, n.down()) && !solid(world, n.down(2))
                        && !solid(world, n.down(3))) return false;
                if (RouteHazards.lethalColumn(world, n.getX(), n.getY(), n.getZ(), s) && !solid(world, n)) return false;
            }
        }
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx == 0 && dz == 0) continue;
                for (int h = 1; h <= height + 1; h++) {
                    BlockPos feet = b.add(dx, h, dz);
                    if (solid(world, feet.down()) && !solid(world, feet) && !solid(world, feet.up())
                            && (mobHeight < 3 || !solid(world, feet.up(2)))) return false;
                }
            }
        }
        return true;
    }

    static boolean solid(World world, BlockPos p) {
        return !world.getBlockState(p).getCollisionShape(world, p).isEmpty();
    }

    @Override
    protected void onStop(Task interruptTask) {
        releaseBrace(AltoClef.getInstance());
        watchingGround = false;
        holding = false;
        returningUnderRoof = false;
        fighting = false;
        if (PillarTask.isActive()) PillarTask.stop();
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof EndermanShelterTask;
    }

    @Override
    protected String toDebugString() {
        return "Fighting endermen from cover";
    }
}
