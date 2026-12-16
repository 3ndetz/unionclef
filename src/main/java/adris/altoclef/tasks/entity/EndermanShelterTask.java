package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasks.movement.GetToAnyBlockTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.tasks.construction.PlaceBlockTask;
import kaptainwutax.tungsten.helpers.PlayerFit;
import kaptainwutax.tungsten.path.BreakRules;
import kaptainwutax.tungsten.path.RouteHazards;
import kaptainwutax.tungsten.task.PillarTask;
import net.minecraft.entity.Entity;
import net.minecraft.block.Blocks;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.hit.HitResult;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Fight endermen from a three-block pillar or under an existing low ceiling.
 *
 * <p>WHY. An enderman hits for 7 on normal and was most of the nether deaths (7 of 10 from
 * rung-ender, 2026-09-25; the n43 run lost 12 health in 23 s pillaring after one on a ledge while
 * it hit). The answer is geometry, not reflexes. 1.21 melee lands only when the mob's attack box
 * touches the target's hitbox, and that box is the mob's own hitbox widened sideways
 * (sqrt(2.04) - 0.6 each side) but NOT upwards. An enderman is 2.9 tall, so standing on ground it
 * cannot touch a body whose feet are 3 blocks up; the player, eyes at +4.62, reaches the top of an
 * enderman at the pillar's foot from about 1.8 blocks away (reach 3).
 *
 * <p>A site is refused if anything solid within two blocks sits at feet level or up to +3: an
 * enderman standing on it would be level enough to hit (an entity may stand with its centre 0.3
 * past its block's edge, so a support two cells away still puts it within its ~1.43 reach).
 *
 * <p>Tried first and dropped: a 3x3 roof at feet + 2. Real, ray-traced placement cannot build it
 * from the ground -- a block at +2 needs a face to click, the only faces are the tops of +1 blocks,
 * and those are above the eyes (+1.62). Measured: the build queue deferred every +2 cell, site after
 * site, while the bot walked west a block per attempt.
 *
 * <p>{@link #holding()} tells MobDefense and the stuck detector to leave the body where it is.
 */
public class EndermanShelterTask extends Task {

    /** Blocks the pillar needs. */
    public static final int BLOCKS_NEEDED = 3;
    private static final int HEIGHT = 3;
    private static final int SITE_SEARCH_RADIUS = 10;
    /** How far a calm enderman may be and still be provoked by looking at it (vanilla: 64). */
    private static final double PROVOKE_RANGE = 64;
    /** How long a pillar is kept with no enderman in provoking range before the bot moves on. */
    private static final long EMPTY_PILLAR_MS = 20_000;

    private static volatile boolean holding;
    private static volatile boolean fighting;
    private static final Set<Integer> roofTargets = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static boolean fightingFromCover() { return holding && fighting; }
    public static int roofTargetCount() { return roofTargets.size(); }
    public static void resetRoofTargets() { roofTargets.clear(); }

    /**
     * The last pillar's base, kept across task instances. The hunt stops and restarts this task as
     * health and anger change; a fresh instance used to pick a new site from where it stood -- the
     * top of its own pillar -- and build another pillar on it (measured: -60, -57, -54).
     */
    private static volatile BlockPos lastBase;

    /** True while the body climbs or stands on the pillar: MobDefense leaves endermen to us. */
    public static boolean holding() {
        return holding;
    }

    private final Predicate<Entity> accept;
    private BlockPos base;
    private BlockPos roof;
    private BlockPos awning;
    private BlockPos post;
    private Alcove alcove;
    private BlockPos excavated;
    private BlockPos lastSearch;
    private GetToAnyBlockTask huntingGround;
    private BlockPos groundOrigin;
    private static volatile boolean watchingGround;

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
    /** The angry enderman being watched, and its health when last seen to drop. */
    private int watchedId = -1;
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
        return mod.getItemStorage().getItemCount(buildItems(mod)) >= BLOCKS_NEEDED;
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
        if (base == null) lastBase = null;
        pillarStarts = 0;
        lastSearch = null;
        huntingGround = null;
        watchingGround = false;
        lastInRangeMs = System.currentTimeMillis();
        lastReachableMs = System.currentTimeMillis();
        relocate = false;
        holding = false;
        fighting = false;
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        World world = mod.getWorld();
        holding = false;
        fighting = false;
        BlockPos feet = mod.getPlayer().getBlockPos();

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
            boolean arrived = huntingGround.contains(feet) || (groundOrigin.getSquaredDistance(feet) >= 24 * 24
                    && world.getBlockState(feet.down()).isOf(Blocks.WARPED_NYLIUM));
            if (!local && !(arrived && mod.getPlayer().isOnGround())) {
                setDebugState("Looking for endermen on open warped nylium");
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
                if (next != null && !underAttack(mod)) {
                    BlockPos stand = post != null && next.getX() == post.getX() && next.getZ() == post.getZ()
                            ? awning : next.down(2);
                    if (!feet.equals(stand)) {
                        setDebugState("Moving under the next roof block");
                        return new GetToBlockTask(stand);
                    }
                    setDebugState("Building overhead cover");
                    return new PlaceBlockTask(next, Blocks.NETHERRACK, Blocks.COBBLESTONE, Blocks.DIRT);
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
            } else if (!feet.equals(roof)) {
                setDebugState("Going under a low ceiling");
                return new GetToBlockTask(roof);
            } else if (mod.getPlayer().isOnGround()) {
                holding = true;
                return fight(mod);
            } else {
                return null;
            }
        }
        if (base != null && onTop(mod, base) && !relocate) {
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
        if (base != null && !feet.equals(base) && !siteHolds(world, base)) {
            rejected.add(base);
            base = null;
        }
        boolean searched = false;
        if (base == null && (System.currentTimeMillis() >= noSiteUntilMs
                || lastSearch == null || lastSearch.getSquaredDistance(feet) > 25)) {
            searched = true;
            lastSearch = feet;
            // Baritone Avoidance.java:78 distinguishes calm endermen from
            // angry ones. Use existing cover before starting construction.
            roof = pickRoof(mod, feet);
            if (roof != null) {
                lastInRangeMs = lastReachableMs = System.currentTimeMillis();
                Debug.logMessage("Enderman shelter: low ceiling at " + roof.toShortString());
                return new GetToBlockTask(roof);
            }
            if (localTarget(mod)) {
                if (searchFrom == null && !underAttack(mod)) {
                    awning = pickAwning(mod, feet);
                    if (awning == null && !rejected.contains(feet) && siteHolds(world, feet)) {
                        post = pickPost(mod, feet);
                        if (post != null) awning = feet;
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
            EndermanEntity near = nearestTarget(mod);
            if (near == null) {
                // Change hunting ground instead of mining into an invisible
                // group. Leave enough distance for fresh spawns back here.
                if (searched) {
                    huntingGround = huntingGround(mod, feet);
                    groundOrigin = feet;
                    if (huntingGround != null) return huntingGround;
                }
                setDebugState("No exposed enderman on this floor");
                return null;
            }
            // FollowProcess.java:59-65 uses a radius around the entity.
            // With nowhere to build yet, use the same approach as relocation.
            // In shelterR a melee goal 33 blocks away crossed a lava shore.
            if (near.distanceTo(mod.getPlayer()) > 16) {
                setDebugState("Approaching a visible enderman to look for cover");
                return new adris.altoclef.tasks.movement.GetToEntityTask(near, 14);
            }
            setDebugState("Approaching a local enderman");
            return new KillEntitiesTask(e -> e instanceof EndermanEntity enderman
                    && enderman.distanceTo(mod.getPlayer()) <= 16
                    && sameEncounter(mod, enderman), EndermanEntity.class);
        }
        if (!feet.equals(base)) {
            setDebugState("Going to the pillar site " + base.toShortString());
            return new GetToBlockTask(base);
        }
        // A plant in the feet cell (warped fungus, roots) has no collision but catches the pillar's
        // placement ray: n47 and n49 bobbed on a fungus for ten minutes each. FastPlanner breaks
        // these before its own pillar legs (RealPlacement.obstructsPillarRay); do the same.
        if (kaptainwutax.tungsten.helpers.RealPlacement.obstructsPillarRay(world, base)) {
            setDebugState("Clearing the plant off the pillar site");
            return new adris.altoclef.tasks.construction.DestroyBlockTask(base);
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

    private static boolean onTop(AltoClef mod, BlockPos base) {
        BlockPos feet = mod.getPlayer().getBlockPos();
        return mod.getPlayer().isOnGround() && feet.getX() == base.getX() && feet.getZ() == base.getZ()
                && feet.getY() >= base.getY() + HEIGHT;
    }

    // BlockScanner.java:653-658 retains only the nearest 40 positions per
    // block. In a warped forest all 40 can be inside the spawn exclusion
    // radius. Search the loaded ring and give Tungsten a choice of routes.
    private static GetToAnyBlockTask huntingGround(AltoClef mod, BlockPos feet) {
        World world = mod.getWorld();
        BlockPos.Mutable scratch = new BlockPos.Mutable();
        var sites = new java.util.HashMap<Long, BlockPos>();
        for (BlockPos stand : BlockPos.iterate(feet.add(-32, -3, -32), feet.add(32, 3, 32))) {
            int dx = stand.getX() - feet.getX(), dz = stand.getZ() - feet.getZ();
            int d = dx * dx + dz * dz;
            if (d < 24 * 24 || d > 32 * 32) continue;
            if (!world.getBlockState(scratch.set(stand).move(Direction.DOWN)).isOf(Blocks.WARPED_NYLIUM)
                    || !PlayerFit.standable(world, stand) || solid(world, stand.up(2))
                    || RouteHazards.lethalColumn(world, stand.getX(), stand.getY(), stand.getZ(), scratch)) continue;
            // One representative per eight-block square bounds the cost of
            // evaluating the minimum heuristic at each expanded node.
            long key = BlockPos.asLong(stand.getX() >> 3, 0, stand.getZ() >> 3);
            BlockPos old = sites.get(key);
            if (old == null || stand.getSquaredDistance(feet) < old.getSquaredDistance(feet))
                sites.put(key, stand.toImmutable());
        }
        return sites.isEmpty() ? null : new GetToAnyBlockTask(sites.values());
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

    private Task fight(AltoClef mod) {
        if (System.currentTimeMillis() - lastInRangeMs > EMPTY_PILLAR_MS) {
            relocate = true;
            return null;
        }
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
                        && !visibleFromRoof(mod, mod.getPlayer().getEyePos(), e)) continue;
                if (d < angryD) { angryD = d; angry = e; }
            } else if (d < calmD && d < PROVOKE_RANGE * PROVOKE_RANGE && mod.getPlayer().canSee(e)) {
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
        if (fighting) lastInRangeMs = System.currentTimeMillis();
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
            if (LookHelper.canHitEntity(mod, angry)) {
                // Its head: from the top of the pillar the rest of an enderman at the foot hides
                // behind the pillar's own edge. Staring freezes it, which is welcome once in reach.
                LookHelper.lookAt(mod, roof == null ? angry.getEyePos() : LookHelper.getOptimalAimPoint(mod, angry));
                if (mod.getPlayer().getAttackCooldownProgress(0) >= 1) {
                    mod.getControllerExtras().attack(angry);
                    if (roof != null) roofTargets.add(angry.getId());
                }
                setDebugState("Hitting the enderman from cover");
            } else {
                LookHelper.lookAt(mod, angry.getPos());
                setDebugState("Waiting in cover for the enderman to come in reach");
            }
            return null;
        }
        if (calm != null && healthyEnoughToProvoke(mod)) {
            LookHelper.lookAt(mod, calm.getEyePos());
            setDebugState("Provoking an enderman from cover");
            return null;
        }
        setDebugState(healthyEnoughToProvoke(mod) ? "Waiting in cover for an enderman"
                : "Healing in cover before provoking the next enderman");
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
    private BlockPos pickPost(AltoClef mod, BlockPos center) {
        EndermanEntity target = nearestTarget(mod);
        Vec3d eye = Vec3d.ofBottomCenter(center).add(0, 1.62, 0);
        if (target == null || !visibleFromRoof(mod, eye, target)) return null;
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
        var targets = mod.getEntityTracker().getTrackedEntities(EndermanEntity.class);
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
            // RotationUtils.java:234-237 checks a ray from the intended eye
            // position. In shelterM the closest pillar was safe but blind:
            // a canopy separated its top from an enderman 9.7 blocks away.
            Vec3d eye = Vec3d.ofBottomCenter(p.up(HEIGHT)).add(0, 1.62, 0);
            for (EndermanEntity target : targets) {
                if (target.isAlive() && accept.test(target) && visibleFromRoof(mod, eye, target))
                    return p;
            }
        }
        return null;
    }

    /**
     * The body can stand at {@code b}, its column is clear for the pillar and the body on top, it is
     * not the top of a pillar, and no surface within two blocks lets an enderman stand with its feet
     * between +1 and +4 -- the only heights from which its attack box meets a body standing on +3.
     *
     * <p>⛔ "NOTHING SOLID WITHIN TWO BLOCKS UP TO +3" WAS THE FIRST FORM, AND A WARPED FOREST HAS NO
     * SUCH PLACE: 30 minutes from rung-ender logged "No site for a pillar" and 1 pearl in 9 minutes.
     * A wall, a trunk or a canopy is harmless unless something can stand on it at those heights.
     */
    static boolean siteHolds(World world, BlockPos b) {
        BlockPos.Mutable s = new BlockPos.Mutable();
        if (!PlayerFit.standable(world, b)) return false;
        if (RouteHazards.lethalColumn(world, b.getX(), b.getY(), b.getZ(), s)) return false;
        for (int dy = 1; dy <= HEIGHT + 2; dy++) {
            if (solid(world, b.up(dy))) return false;
        }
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
                for (int h = 1; h <= HEIGHT + 1; h++) {
                    BlockPos feet = b.add(dx, h, dz);
                    if (solid(world, feet.down()) && !solid(world, feet)
                            && !solid(world, feet.up()) && !solid(world, feet.up(2))) return false;
                }
            }
        }
        return true;
    }

    private static boolean solid(World world, BlockPos p) {
        return !world.getBlockState(p).getCollisionShape(world, p).isEmpty();
    }

    @Override
    protected void onStop(Task interruptTask) {
        watchingGround = false;
        holding = false;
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
