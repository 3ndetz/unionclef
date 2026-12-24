package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.control.Nav;
import adris.altoclef.tasks.entity.AbstractKillEntityTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.EntityHelper;
import adris.altoclef.util.helpers.LookHelper;
import adris.altoclef.util.helpers.StorageHelper;
import adris.altoclef.util.helpers.TungstenHelper;
import kaptainwutax.tungsten.TungstenModDataContainer;
import kaptainwutax.tungsten.helpers.BlockPlaceHelper;
import kaptainwutax.tungsten.path.movements.Input;
import kaptainwutax.tungsten.task.BlockPathWalker;
import kaptainwutax.tungsten.task.FastNavigator;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.CreeperEntity;
import net.minecraft.entity.mob.EndermanEntity;
import net.minecraft.registry.Registries;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Wall the body in where it stands, eat and heal behind the walls, then come out.
 *
 * <p>The answer for a hurt body that can neither win nor get away: arrows outrun a sprint, and a
 * route out of a fortress corridor is walked slower than a wither skeleton walks it. In the
 * 2026-12-22 replays both deaths were a flight that got nowhere, with hundreds of netherrack and
 * 23 berries in the pack. {@link NightShelterTask} digs three down into soft ground and takes its
 * time; this one needs no pickaxe, no particular floor and about eight blocks.
 *
 * <p>Four walls two high. Terrain counts as wall. Then the top, which needs a jump to have something
 * to be placed against.
 *
 * <p>What waits outside is fought from inside. A wall cell at foot height is taken out and the body
 * crouches: from 1.27 the eye sees the legs of whoever stands behind the gap, and the sword reaches
 * three blocks. Nothing taller than a block gets in, and neither a melee mob nor an archer nor a
 * blaze strikes without a line from its eyes to ours (MobEntity attack goals ask canSee), which the
 * upper wall cell cuts. Walking out healed was no answer: in the 2026-12-22 replays the crowd stood
 * at the door each time, and the body was back at 5 health, or dead, within ten seconds.
 */
public class CombatShelterTask extends Task {

    /** Two layers of four. The caller checks the pack for this many before starting. */
    public static final int BLOCKS_NEEDED = 8;
    private static final int BUILD_TIMEOUT_TICKS = 200;
    /**
     * A cell over a drop or over lava may have no face to place against that can be seen from
     * inside. Two gaps or fewer and no block placed for this long: stop building, eat and heal
     * behind the walls there are. Fortress replay of 2026-12-22: ten seconds at 3.5 health with one
     * cell to go, then the walls were given up.
     */
    private static final int STALL_TICKS = 50, GAPS_TOLERATED = 2;
    /** Regeneration at 18+ food is a point every 4 s; three missed ones mean it is not coming. */
    private static final int NO_HEAL_TIMEOUT_TICKS = 300;
    /** More gaps than are tolerated and no wall placed for this long: this is no place for one. */
    private static final int NO_WALL_TICKS = 60;
    private int noWallTicks, fewestOpen = Integer.MAX_VALUE;
    private static final int MAX_HOLD_TICKS = 2400;
    /** The body is 0.6 wide: further off centre than 0.2 it overlaps a wall cell. */
    private static final double CENTRED = 0.18;

    /** Melee mobs this near are worth a gap in the wall; below this health the gap stays shut. */
    private static final double DOOR_RANGE = 5;
    private static final float GAP_MIN_HEALTH = 6;
    private static final int GAP_IDLE_TICKS = 60, FIGHT_IDLE_TICKS = 200, MAX_GAP_HURTS = 3;

    public static volatile int started, sealedCount, gaveUp, gapsOpened, gapHits, gapHurts;
    private static volatile boolean holding, sealed;
    private static volatile CombatShelterTask current;

    private final Vec3d threat;
    private BlockPos feet;
    private int buildTicks, holdTicks, noHealTicks, stallTicks, lastOpen;
    private float lastHealth, gapHealth;
    private boolean settledForGaps;
    private BlockPos site;
    private int walkTicks;
    private boolean everSealed, done, mobInTheWay;
    private final Set<BlockPos> gaps = new HashSet<>();
    private BlockPos cutting;
    private int fightIdle, sinceGap, hurts, roofTicks;
    private static final int ROOF_TICKS = 40;
    private float fightHealth;

    /** Put up ahead of a fight, at any health: it stands until the one it is for has come and gone. */
    private final boolean post;
    private int postIdle;
    private static final int POST_IDLE_TICKS = 160;
    private static final double POST_RANGE = 14;
    public static volatile int posts;

    /**
     * The upper cell on the skeleton's side, left open until it is close. Behind whole walls nobody is
     * seen, and what does not see us stops coming: post22, 2026-12-24, waited eight seconds at full health
     * with one ten blocks off, came out to it and lost ten health putting the next walls up. It cannot get
     * in there, 2.4 high, and the foot gap is for when it stands at the wall.
     */
    private BlockPos window;
    private int windowTicks, lures;
    /** It covers six blocks in a second and the cell takes most of one to close: the first step is the sign. */
    private static final double WINDOW_CLOSE = 4.5, WINDOW_STEP = 1, WINDOW_SHOOTERS = 24;
    private double windowFrom;
    private static final float WINDOW_MIN_HEALTH = 14;
    private static final int WINDOW_TICKS = 300, MAX_LURES = 3, LURE_AFTER_TICKS = 60;
    /** Windows opened, and windows closed on a skeleton that came. */
    public static volatile int windows, windowCame;

    /** @param threat where the worst of it comes from; that side is walled first. May be null. */
    public CombatShelterTask(Vec3d threat) {
        this(threat, false);
    }

    public CombatShelterTask(Vec3d threat, boolean post) {
        this(threat, post, null);
    }

    private CombatShelterTask(Vec3d threat, boolean post, BlockPos spawner) {
        this.threat = threat;
        this.post = post;
        this.spawner = spawner;
    }

    /**
     * Walls beside a blaze spawner with one opening, the cell on top of it. Blazes appear within four blocks
     * of it, so they come up in the sword's reach, and whatever shoots in does so from where the shield is.
     * post28, 2026-12-24: in the open beside the spawner five to seven of them fired from all sides, the bot
     * stood behind its shield in the fire, and lost 43 health in three minutes.
     */
    public static CombatShelterTask atSpawner(BlockPos spawner) {
        return new CombatShelterTask(Vec3d.ofCenter(spawner), false, spawner);
    }

    private final BlockPos spawner;
    private boolean hatch, forRods;
    private int hatchTried;
    private adris.altoclef.tasks.entity.FightBlazesTask duel;
    private static volatile boolean walled;
    private static final float HATCH_OPEN_HEALTH = 16, HATCH_CLOSE_HEALTH = 10;
    private static final int HATCH_IDLE_TICKS = 160, HATCH_RODS = 2, HATCH_CUT_TICKS = 160;
    private static final double RODS_RANGE = 7, HATCH_SKELETON = 4;
    /** Times the cell above a spawner was opened. */
    public static volatile int hatches;

    /** Walls on every side but an opening kept on purpose: the shield is that task's business. */
    public static boolean walled() {
        return holding && walled;
    }

    /** It ended because there are rods to pick up. */
    public boolean endedForRods() {
        return forRods;
    }

    private int rodsAround(ClientPlayerEntity player, World world) {
        int rods = 0;
        for (var item : world.getEntitiesByClass(net.minecraft.entity.ItemEntity.class,
                player.getBoundingBox().expand(RODS_RANGE, 2.5, RODS_RANGE),
                e -> e.getStack().isOf(net.minecraft.item.Items.BLAZE_ROD))) rods += item.getStack().getCount();
        return rods;
    }

    /** Skeletons walk up to an opening and strike through it; hurt, the wall is worth more than a blow. */
    private void watchTheHatch(AltoClef mod, ClientPlayerEntity player) {
        if (!hatch) return;
        boolean skeleton = false;
        for (LivingEntity e : new ArrayList<>(mod.getEntityTracker().getTrackedHostiles())) {
            skeleton |= e instanceof net.minecraft.entity.mob.WitherSkeletonEntity && e.isAlive()
                    && e.distanceTo(player) < HATCH_SKELETON && Math.abs(e.getY() - player.getY()) < 2.5;
        }
        if (skeleton || player.getHealth() < HATCH_CLOSE_HEALTH) {
            hatch = false;
            mod.getInputControls().release(Input.CLICK_RIGHT);
            Debug.logMessage("Closing the opening at the spawner with " + Math.round(player.getHealth()) + " health");
        }
    }

    /** Healed: open the cell above the spawner and fight there until rods lie about or nobody comes. */
    private Task atTheHatch(AltoClef mod, ClientPlayerEntity player, World world) {
        BlockPos cell = spawner.up();
        // A blaze that sees us keeps its distance and shoots; only one that appears close by gets struck. So a
        // short wait at the opening, then out in full health, with these walls to come back to.
        boolean fit = player.getHealth() >= HATCH_OPEN_HEALTH
                || noHealTicks > NO_HEAL_TIMEOUT_TICKS && player.getHealth() >= HATCH_CLOSE_HEALTH + 2;
        int rods = rodsAround(player, world);
        if (fit && (rods >= HATCH_RODS || rods > 0 && duel != null && duel.idleTicks() > HATCH_IDLE_TICKS / 3)) {
            Debug.logMessage("Out for " + rods + " blaze rod(s) with " + Math.round(player.getHealth()) + " health");
            forRods = done = true;
            return null;
        }
        if (!hatch) {
            if (!fit || mod.getFoodChain().isTryingToEat()) {
                setDebugState("Healing at the spawner");
                if (noHealTicks > 2 * NO_HEAL_TIMEOUT_TICKS) done = true;
                return null;
            }
            hatch = true;
            hatchTried = 0;
        }
        if (!passable(world, cell)) {
            setDebugState("Opening the cell above the spawner");
            if (++hatchTried > HATCH_CUT_TICKS) done = true;
            cut(mod, player, world, cell);
            return null;
        }
        if (hatchTried >= 0) {
            hatchTried = -1;
            hatches++;
            duel = new adris.altoclef.tasks.entity.FightBlazesTask(Vec3d.ofCenter(cell));
            mod.getInputControls().release(Input.CLICK_LEFT);
        }
        // No bite with an opening in front of the face.
        sealed = false;
        setDebugState("At the opening above the spawner");
        if (duel.idleTicks() > HATCH_IDLE_TICKS) done = true;
        return duel;
    }

    /** The body is being walled in or sits behind its walls: not stuck, not free to wander off. */
    public static boolean holding() {
        return holding;
    }

    /** The shelter the body is in, whichever chain started it, or null. */
    public static CombatShelterTask current() {
        return holding ? current : null;
    }

    /** Nothing that walks can touch the body: near mobs are no reason not to eat. */
    public static boolean sealed() {
        return sealed;
    }

    /** Did the walls ever close? A caller should not start over at once if they did not. */
    public boolean everSealed() {
        return everSealed;
    }

    /**
     * Every cell still open has a mob standing in it. No block goes in there, so the caller should
     * let the sword clear it.
     */
    public boolean mobInTheWay() {
        return mobInTheWay;
    }

    @Override
    protected void onStart() {
        started++;
        holding = true;
        current = this;
        gaps.clear();
        cutting = null;
        fightIdle = sinceGap = roofTicks = postIdle = overIdle = guardTicks = 0;
        sealed = walled = hatch = forRods = false;
        duel = null;
        feet = null;
        buildTicks = holdTicks = noHealTicks = stallTicks = 0;
        lastOpen = Integer.MAX_VALUE;
        settledForGaps = false;
        window = opening = null;
        lures = 0;
        lastHealth = 0;
        leakTicks = 0;
        site = null;
        walkTicks = 0;
        // The flight this replaces still owns the legs, the aim and maybe a queued dig.
        Nav.cancel();
        FastNavigator.stop();
        BlockPathWalker.stop();
        TungstenHelper.stop();
        TungstenModDataContainer.EXECUTOR.cancelBlockWork();
        BlockPlaceHelper.clearQueue();
        BlockPlaceHelper.setWalkToBuild(false);
        BlockPlaceHelper.setFastAim(true);
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        ClientPlayerEntity player = mod.getPlayer();
        World world = mod.getWorld();
        holding = true;
        BlockPos here = player.getBlockPos();
        if (!(player.currentScreenHandler instanceof net.minecraft.screen.PlayerScreenHandler)) {
            StorageHelper.closeScreen();   // nothing can be placed from inside a furnace
            return null;
        }
        // For one that is already coming the walls go up on the spot: post7, 2026-12-23, spent three of
        // its five seconds on a step to a cheaper cell, and the skeleton stood in the last gap.
        if (feet == null && walkTicks == 0 && spawner == null && (!post || overDrop(world, here))) {
            site = betterCell(world, here, nearestThreat(mod, player));
        }
        if (feet == null && site != null && !here.equals(site) && ++walkTicks <= MAX_WALK_TICKS) {
            setDebugState("Stepping back to a cell with a roof");
            return new GetToBlockTask(site);
        }
        if (feet == null || (!here.equals(feet) && player.isOnGround())) {
            // Knocked out of the cell: the walls belong around the body, not around the plan.
            feet = here.toImmutable();
            if (spawner != null && feet.getManhattanDistance(spawner) != 1) {
                done = true;
                return null;
            }
            hatch = false;
            window = opening = null;
            gaps.clear();
            cutting = null;
            roofTicks = 0;
            BlockPlaceHelper.clearQueue();
            settledForGaps = false;
            stallTicks = noWallTicks = 0;
            lastOpen = fewestOpen = Integer.MAX_VALUE;
        }

        if (post) watchTheWindow(mod, player);
        if (spawner != null) watchTheHatch(mod, player);
        List<BlockPos> open = openCells(world);
        // The jump that closes the top is not leaving.
        boolean home = here.equals(feet) || !player.isOnGround() && here.equals(feet.up());
        BlockPos leak = open.isEmpty() && home && !settledForGaps ? leak(mod, world) : null;
        sealed = walled = open.isEmpty() && home && leak == null;
        List<BlockPos> free = new ArrayList<>(open);
        free.removeIf(cell -> !world.getEntitiesByClass(LivingEntity.class, new Box(cell),
                e -> e != player && e.isAlive()).isEmpty());
        mobInTheWay = !open.isEmpty() && free.isEmpty();
        if (settledForGaps) {
            // A gap is only as good as absent while nothing uses it.
            if (mobInTheWay || player.getHealth() < gapHealth - 0.5f) {
                gaveUp++;
                done = true;
                setDebugState("Hurt through a gap in the walls");
                return null;
            }
            gapHealth = player.getHealth();
            sealed = home;
        } else if (!sealed && !mobInTheWay && !open.isEmpty() && open.size() <= GAPS_TOLERATED) {
            stallTicks = open.size() < lastOpen ? 0 : stallTicks + 1;
            lastOpen = open.size();
            if (stallTicks > STALL_TICKS) {
                settledForGaps = true;
                gapHealth = player.getHealth();
                BlockPlaceHelper.clearQueue();
                Debug.logMessage("No way to close " + open.get(0).toShortString() + ", healing with "
                        + open.size() + " gap(s)");
                sealed = home;
            }
        }
        if (!sealed) {
            if (open.size() < fewestOpen) {
                fewestOpen = open.size();
                noWallTicks = 0;
            } else if (!mobInTheWay) {
                noWallTicks++;
            }
            // The top of a one-block tower offers no face to place any wall against. pier4, 2026-12-23:
            // fourteen seconds of "6 to go" on one, over lava, under blaze fire, and burned to death.
            if (++buildTicks > BUILD_TIMEOUT_TICKS || noWallTicks > NO_WALL_TICKS) {
                gaveUp++;
                done = true;
                setDebugState("Could not close the walls");
                return null;
            }
            centre(mod, player);
            if (leak != null) {
                BlockPlaceHelper.clearQueue();
                noWallTicks = 0;
                fewestOpen = Integer.MAX_VALUE;
                leakTicks++;
                setDebugState("Taking out what they see through");
                cut(mod, player, world, leak);
                return null;
            }
            if (mobInTheWay) {
                BlockPlaceHelper.clearQueue();
                setDebugState("A mob stands where the wall goes");
                return null;
            }
            if (BlockPlaceHelper.queued() == 0 && !free.isEmpty()) {
                if (!BlockPlaceHelper.equipThrowaway(player)) {
                    gaveUp++;
                    done = true;
                    return null;
                }
                BlockPlaceHelper.beginBatch(free, heldBlock(player));
            }
            setDebugState("Walling in, " + open.size() + " to go");
            return null;
        }

        releaseLegs(mod);
        if (!everSealed) {
            everSealed = true;
            sealedCount++;
            Debug.logMessage("Walled in at " + feet.toShortString() + " with "
                    + Math.round(player.getHealth()) + " health after " + buildTicks + " ticks");
        }
        buildTicks = 0;
        holdTicks++;
        boolean crowd = false;
        boolean dig = false;
        // The roof first. It took 17 to 28 ticks in post24, 2026-12-24, and the fight under the open top,
        // which had come before it since post10, up to 300 and 14 to 20 health for one skeleton.
        boolean roofing = closeTheTop(mod, player, world);
        boolean over = !roofing && passable(world, feet.up(2)) && fightOverTheWall(mod, player);
        roofing |= over;
        if (!roofing || over) mod.getInputControls().release(Input.JUMP);
        // The food chain starts a bite once this reads true, and a bite keeps the top open.
        sealed = !roofing;
        if (!settledForGaps && hurts < MAX_GAP_HURTS && holdTicks <= MAX_HOLD_TICKS) {
            List<LivingEntity> near = atTheDoor(mod, player);
            crowd = !near.isEmpty() && fightIdle <= FIGHT_IDLE_TICKS;
            // An open top is an open door for whoever stands higher: no gap under one.
            if (crowd && !roofing && !passable(world, feet.up(2))) dig = fightThroughGap(mod, player, world, near);
            else if (crowd && !roofing) fightIdle++;
        }
        // Against the last tick, not against the best so far: post30, 2026-12-24, burned from 12 to 10 behind
        // the walls, healed back to 12, and was told after fifteen seconds that healing was not coming.
        if (player.getHealth() > lastHealth) noHealTicks = 0;
        else noHealTicks++;
        lastHealth = player.getHealth();
        if (spawner != null && !crowd) {
            if (roofing) {
                setDebugState("Closing the top at the spawner");
                return null;
            }
            return atTheHatch(mod, player, world);
        }
        if (post) {
            postIdle = crowd || window != null ? 0 : postIdle + 1;
            if (window != null) {
                setDebugState("At the window for the wither skeleton");
                return null;
            }
            if (!crowd && postIdle > LURE_AFTER_TICKS && !roofing && openTheWindow(mod, player, world)) {
                setDebugState("Opening the window for the wither skeleton");
                return null;
            }
            // At full health the walls would come down at once, with the skeleton three steps away.
            if (!crowd && postIdle <= POST_IDLE_TICKS && holdTicks <= MAX_HOLD_TICKS && comingFor(mod, player)) {
                setDebugState("Waiting for the wither skeleton behind the walls");
                return null;
            }
        }
        if (!crowd && (player.getHealth() >= player.getMaxHealth() - 2 || holdTicks > MAX_HOLD_TICKS
                || (noHealTicks > NO_HEAL_TIMEOUT_TICKS && !mod.getFoodChain().isTryingToEat()))) {
            done = true;
        }
        setDebugState(over ? "Fighting over the walls" : !crowd ? "Healing behind the walls" : roofing ? "Closing the top" : dig ? "Opening a gap at foot height"
                : "Fighting through the gap");
        return null;
    }

    private static boolean comingFor(AltoClef mod, ClientPlayerEntity player) {
        return comer(mod, player) != null;
    }

    /** The nearest wither skeleton on our level, or null. */
    private static LivingEntity comer(AltoClef mod, ClientPlayerEntity player) {
        LivingEntity best = null;
        for (LivingEntity e : new ArrayList<>(mod.getEntityTracker().getTrackedHostiles())) {
            if (e instanceof net.minecraft.entity.mob.WitherSkeletonEntity && e.isAlive()
                    && e.distanceTo(player) <= POST_RANGE && Math.abs(e.getY() - player.getY()) <= 3
                    && (best == null || e.distanceTo(player) < best.distanceTo(player))) best = e;
        }
        return best;
    }

    private BlockPos windowTowards(LivingEntity e) {
        return feet.offset(Direction.getFacing(e.getX() - feet.getX() - 0.5, 0, e.getZ() - feet.getZ() - 0.5)).up();
    }

    /** Close it in time. The builder does that once it is no window any more: see openCells. */
    private void watchTheWindow(AltoClef mod, ClientPlayerEntity player) {
        LivingEntity e = comer(mod, player);
        boolean shot = player.hurtTime > 0;
        boolean near = e != null && e.distanceTo(player) <= WINDOW_CLOSE;
        if (window != null) {
            if (e != null) {
                near |= e.distanceTo(player) <= windowFrom - WINDOW_STEP;
                windowFrom = Math.max(windowFrom, e.distanceTo(player));
            }
            if (e == null || near || shot || ++windowTicks > WINDOW_TICKS || player.getHealth() < WINDOW_MIN_HEALTH
                    || !window.down().isWithinDistance(feet, 1.1)) {
                if (near) windowCame++;
                window = null;
            }
        }
    }

    /**
     * Nobody came. Take the upper cell out, rather than the walls down. True while at it. Only under a
     * closed roof: without one the skeleton jumps onto the foot cell and drops in (post25, 2026-12-24,
     * three deaths in four runs).
     */
    private boolean openTheWindow(AltoClef mod, ClientPlayerEntity player, World world) {
        if (lures >= MAX_LURES || player.getHealth() < WINDOW_MIN_HEALTH || passable(world, feet.up(2))) return false;
        LivingEntity e = comer(mod, player);
        if (e == null || e.distanceTo(player) <= WINDOW_CLOSE || shooterOn(mod, player, windowTowards(e))) {
            if (opening != null) mod.getInputControls().release(Input.CLICK_LEFT);
            opening = null;
            return false;
        }
        if (opening == null) {
            opening = windowTowards(e);
            openingTicks = 0;
        }
        // Over a foot gap it is a door, and the skeleton walks in: mob_crossfire_shelter, 2026-12-24,
        // from 15 health to 1. The walls close the gap first.
        if (!gaps.isEmpty()) {
            gaps.clear();
            mod.getInputControls().release(Input.CLICK_LEFT);
            return true;
        }
        if (passable(world, opening)) {
            window = opening;
            windowFrom = e.distanceTo(player);
            opening = null;
            windowTicks = 0;
            lures++;
            windows++;
            mod.getInputControls().release(Input.CLICK_LEFT);
            return true;
        }
        var state = world.getBlockState(opening);
        float hardness = state.getHardness(world, opening);
        if (++openingTicks > 100 || hardness < 0 || hardness > 2 || state.hasBlockEntity()
                || !kaptainwutax.tungsten.path.BreakRules.canBreak(world, opening, state)
                || !world.getFluidState(opening.up()).isEmpty()
                || world.getBlockState(opening.up()).getBlock() instanceof net.minecraft.block.FallingBlock) {
            lures = MAX_LURES;
            opening = null;
            mod.getInputControls().release(Input.CLICK_LEFT);
            return false;
        }
        cut(mod, player, world, opening);
        return true;
    }

    /** An archer or a blaze on that side would shoot in through it. */
    private boolean shooterOn(AltoClef mod, ClientPlayerEntity player, BlockPos cell) {
        for (LivingEntity e : new ArrayList<>(mod.getEntityTracker().getTrackedHostiles())) {
            if (!e.isAlive() || e.distanceTo(player) > WINDOW_SHOOTERS
                    || e instanceof net.minecraft.entity.mob.WitherSkeletonEntity
                    || !(e instanceof net.minecraft.entity.ai.RangedAttackMob
                    || e instanceof net.minecraft.entity.mob.BlazeEntity
                    || e instanceof net.minecraft.entity.mob.GhastEntity)) continue;
            double along = (e.getX() - feet.getX() - 0.5) * (cell.getX() - feet.getX())
                    + (e.getZ() - feet.getZ() - 0.5) * (cell.getZ() - feet.getZ());
            if (along > 0) return true;
        }
        return false;
    }

    private boolean roofTried;
    private BlockPos opening;
    private int openingTicks;

    /** Whoever wants in and fights with its hands, nearest first. */
    private static List<LivingEntity> atTheDoor(AltoClef mod, ClientPlayerEntity player) {
        List<LivingEntity> near = new ArrayList<>();
        // getHostiles lists only what has a line of sight to us; behind a wall that is nobody.
        for (LivingEntity e : new ArrayList<>(mod.getEntityTracker().getTrackedHostiles())) {
            if (!e.isAlive() || e.distanceTo(player) > DOOR_RANGE || Math.abs(e.getY() - player.getY()) > 1.5
                    // A blaze needs no door, it shoots in through the gap (post26, 2026-12-24).
                    || e instanceof net.minecraft.entity.mob.BlazeEntity
                    || e instanceof EndermanEntity || mod.getBehaviour().shouldExcludeFromForcefield(e)
                    // Not isAngryAtPlayer: that asks for a line of sight, and we sit behind a wall.
                    || !EntityHelper.isProbablyHostileToPlayer(mod, e)) continue;
            // Its blast takes the wall with it: nothing that brings one closer.
            if (e instanceof CreeperEntity) return List.of();
            near.add(e);
        }
        near.sort(Comparator.comparingDouble(e -> e.squaredDistanceTo(player)));
        return near;
    }

    private static final int OVER_IDLE_TICKS = 40;
    public static volatile int roofed;
    private static final double[] LEGS = {0.45, 0.3, 0.1, 0.7}, HEAD = {2.2, 2.0, 1.8, 1.6};
    public static volatile int overHits;
    private int overIdle;

    /**
     * Until the top is closed a wither skeleton, 2.4 high, reaches over the walls, and whoever it can
     * hit can hit it. post10, 2026-12-23: walls up at 17 health, the roof did not close in four seconds,
     * no gap is cut under an open top, and it stood there with a block in its hand until it was dead.
     */
    private boolean fightOverTheWall(AltoClef mod, ClientPlayerEntity player) {
        var keys = mod.getInputControls();
        List<LivingEntity> near = mod.getFoodChain().isTryingToEat() || overIdle > OVER_IDLE_TICKS
                ? List.of() : atTheDoor(mod, player);
        for (LivingEntity e : near) {
            Vec3d aim = visiblePoint(player, e, HEAD);
            if (aim == null) continue;
            overIdle++;
            guardTicks = GUARD_TICKS;
            BlockPlaceHelper.clearQueue();
            if (AbstractKillEntityTask.equipWeapon(mod)) return true;
            LookHelper.lookAt(mod, aim);
            if (player.getAttackCooldownProgress(0) < 1) {
                guard(mod, player);
            } else if (player.isUsingItem()) {
                keys.release(Input.CLICK_RIGHT);   // a raised shield swallows the blow
            } else if (mod.getControllerExtras().attackIfTargeted(e)) {
                overHits++;
                gapHits++;
                overIdle = 0;
            }
            return true;
        }
        // Knocked back, it is here again in half a second. A block in the hand then costs the next blow:
        // post12, 2026-12-23, swapped sword and block all through the fight and won it with 4 health.
        if (guardTicks > 0 && !near.isEmpty()) {
            guardTicks--;
            LookHelper.lookAt(mod, near.get(0).getEyePos());
            guard(mod, player);
            return true;
        }
        if (guardTicks != 0 || guarding) keys.release(Input.CLICK_RIGHT);
        guarding = false;
        guardTicks = 0;
        return false;
    }

    private static final int GUARD_TICKS = 20;
    private int guardTicks;
    private boolean guarding;

    /** The shield stops the whole blow of a wither skeleton in front of us, and the wither with it. */
    private void guard(AltoClef mod, ClientPlayerEntity player) {
        if (!player.getOffHandStack().isOf(net.minecraft.item.Items.SHIELD)) return;
        guarding = true;
        mod.getInputControls().hold(Input.CLICK_RIGHT);
    }

    /** One tick of it. True while a gap is still being made. */
    private boolean fightThroughGap(AltoClef mod, ClientPlayerEntity player, World world, List<LivingEntity> near) {
        sinceGap++;
        if (cutting != null) {
            if (passable(world, cutting)) {
                gaps.add(cutting);
                gapsOpened++;
                sinceGap = 0;
                fightHealth = player.getHealth();
                cutting = null;
            } else {
                cut(mod, player, world, cutting);
                return true;
            }
        }
        if (!gaps.isEmpty()) {
            // Only a hit taken through the gap counts; wither and fire were on the body already.
            if (player.hurtTime > 0 && player.getHealth() < fightHealth - 1.5f) {
                hurts++;
                gapHurts++;
                gaps.clear();
                sinceGap = 0;
                return false;
            }
            fightHealth = player.getHealth();
        }
        if (mod.getFoodChain().isTryingToEat() || player.getHealth() < GAP_MIN_HEALTH) return false;
        fightIdle++;
        if (!gaps.isEmpty()) {
            mod.getInputControls().hold(Input.SNEAK);
            for (LivingEntity e : near) {
                Vec3d aim = visiblePoint(player, e, LEGS);
                if (aim == null) continue;
                fightIdle = 0;
                sinceGap = 0;
                if (AbstractKillEntityTask.equipWeapon(mod)) return false;
                LookHelper.lookAt(mod, aim);
                if (player.getAttackCooldownProgress(0) >= 1 && mod.getControllerExtras().attackIfTargeted(e)) gapHits++;
                return false;
            }
            if (sinceGap < GAP_IDLE_TICKS) return false;
        }
        // A side with someone behind it, nearest first.
        for (LivingEntity e : near) {
            Direction side = Direction.getFacing(e.getX() - feet.getX() - 0.5, 0, e.getZ() - feet.getZ() - 0.5);
            BlockPos cell = feet.offset(side);
            if (gaps.contains(cell) || !cuttable(mod, world, cell)) continue;
            cutting = cell;
            return true;
        }
        return false;
    }

    /**
     * Take out this one cell and no other. DestroyBlockTask also clears what stands in its line: in
     * the replay of 2026-12-22 that was the wall cell above, and the wither skeleton behind it had
     * its arm in the shelter two seconds later.
     */
    private static void cut(AltoClef mod, ClientPlayerEntity player, World world, BlockPos cell) {
        var keys = mod.getInputControls();
        if (mod.getFoodChain().isTryingToEat()) {
            keys.release(Input.CLICK_LEFT);
            return;
        }
        var state = world.getBlockState(cell);
        var tool = StorageHelper.getBestToolSlot(mod, state);
        if (tool.isPresent()) StorageHelper.equipMiningTool(mod, tool.get(), state);
        // The near face, not the centre: from the middle of our cell the line to the centre of a foot
        // cell crosses the wall plane at 1.06, i.e. through the cell above it, and that one is never
        // cut. post2, 2026-12-23: over a minute of "Opening a gap" and not one skeleton hit.
        BlockPos body = player.getBlockPos();
        LookHelper.lookAt(mod, new Vec3d(cell.getX() + 0.5 - 0.45 * Integer.signum(cell.getX() - body.getX()),
                cell.getY() + 0.4, cell.getZ() + 0.5 - 0.45 * Integer.signum(cell.getZ() - body.getZ())));
        if (MinecraftClient.getInstance().crosshairTarget instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(cell)) {
            keys.hold(Input.CLICK_LEFT);
        } else {
            keys.release(Input.CLICK_LEFT);
        }
    }

    /**
     * Close the top. The roof cell has nothing beside it that can be seen from inside, so one block
     * goes on top of a wall first, set from the top of a jump; the roof is then placed against it.
     * Without it whatever stands a block higher sees and reaches over the walls.
     */
    private boolean closeTheTop(AltoClef mod, ClientPlayerEntity player, World world) {
        BlockPos roof = feet.up(2);
        if (!passable(world, roof)) {
            if (roofTried) {
                roofed++;
                Debug.logMessage("Roof closed after " + holdTicks + " ticks behind the walls, " + roofTicks + " on it");
                roofTried = false;
            }
            return false;
        }
        if (!world.getBlockState(roof).isReplaceable() || roofTicks > ROOF_TICKS || mod.getFoodChain().isTryingToEat()) return false;
        roofTicks++;
        roofTried = true;
        if (BlockPlaceHelper.queued() > 0) return true;
        if (!BlockPlaceHelper.equipThrowaway(player)) return false;
        var keys = mod.getInputControls();
        if (player.isOnGround() && BlockPlaceHelper.canSeePlacementFace(roof)) {
            keys.release(Input.JUMP);
            BlockPlaceHelper.beginBatch(List.of(roof), heldBlock(player));
            return true;
        }
        for (Direction side : Direction.Type.HORIZONTAL) {
            if (!passable(world, roof.offset(side))) return true;   // there is one; wait to land and see it
        }
        BlockPos on = null;
        for (Direction side : Direction.Type.HORIZONTAL) {
            BlockPos wall = feet.offset(side).up();
            if (passable(world, wall) || !world.getBlockState(wall.up()).isReplaceable()
                    || !world.getEntitiesByClass(LivingEntity.class, new Box(wall.up()), e -> e.isAlive()).isEmpty()) continue;
            on = wall;
            break;
        }
        if (on == null) return false;
        keys.hold(Input.JUMP);
        Direction side = Direction.getFacing(on.getX() - feet.getX(), 0, on.getZ() - feet.getZ());
        LookHelper.lookAt(mod, new Vec3d(on.getX() + 0.5 - side.getOffsetX() * 0.3, on.getY() + 1, on.getZ() + 0.5 - side.getOffsetZ() * 0.3));
        if (player.getEyePos().y > on.getY() + 1.4
                && MinecraftClient.getInstance().crosshairTarget instanceof BlockHitResult hit
                && hit.getBlockPos().equals(on) && hit.getSide() == Direction.UP) {
            BlockPlaceHelper.tryPlace(hit);
        }
        return true;
    }

    /** The upper cell must stay a wall, and nothing may run or fall into the gap. */
    private static boolean cuttable(AltoClef mod, World world, BlockPos cell) {
        var state = world.getBlockState(cell);
        float hardness = state.getHardness(world, cell);
        if (hardness < 0 || hardness > 2 || state.hasBlockEntity() || passable(world, cell)
                || passable(world, cell.up()) || passable(world, cell.down())
                || world.getBlockState(cell.up()).getBlock() instanceof net.minecraft.block.FallingBlock
                || !kaptainwutax.tungsten.path.BreakRules.canBreak(world, cell, state)
                || mod.getExtraBaritoneSettings().shouldAvoidBreaking(cell)) return false;
        for (Direction d : Direction.values()) {
            if (!world.getFluidState(cell.offset(d)).isEmpty()) return false;
        }
        return true;
    }

    /** A point at one of these heights with nothing between it and the eye, within the sword's reach. */
    public static Vec3d visiblePoint(ClientPlayerEntity player, LivingEntity e, double[] heights) {
        Vec3d eye = player.getEyePos();
        double reach = player.getEntityInteractionRange();
        Box box = e.getBoundingBox();
        for (double y : heights) {
            if (y >= e.getHeight()) continue;
            for (double x : new double[]{e.getX(), box.minX + 0.05, box.maxX - 0.05}) {
                for (double z : new double[]{e.getZ(), box.minZ + 0.05, box.maxZ - 0.05}) {
                    Vec3d point = new Vec3d(x, box.minY + y, z);
                    if (eye.squaredDistanceTo(point) <= reach * reach
                            && LookHelper.raycast(player, eye, point, reach).getType() == HitResult.Type.MISS) {
                        return point;
                    }
                }
            }
        }
        return null;
    }

    private static final int SITE_STEPS = 6, MAX_WALK_TICKS = 60;

    private static double nearestThreat(AltoClef mod, ClientPlayerEntity player) {
        double best = Double.MAX_VALUE;
        for (LivingEntity e : mod.getEntityTracker().getHostiles()) {
            if (e.isAlive()) best = Math.min(best, e.distanceTo(player));
        }
        return best;
    }

    /**
     * The cell nearby that is quickest to close, or null when that is this one.
     *
     * <p>Two deaths of the fortress replay of 2026-12-22 come from walling in wherever the body
     * happened to stand. On the lip of a drop the cells over it have nothing to be placed against,
     * and it stood there in view for over a minute at 2.7 health with its own tunnel behind it. On
     * open ground the walls closed, and a wither skeleton on higher ground reached in from above.
     * A tunnel has the roof and two of the four sides already.
     */
    private static BlockPos betterCell(World world, BlockPos start, double threatDistance) {
        // With an arm at our back every step costs a hit.
        int maxSteps = threatDistance < 4 ? 2 : SITE_STEPS;
        Map<BlockPos, Integer> seen = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        seen.put(start, 0);
        queue.add(start);
        BlockPos best = start;
        int bestCost = closingCost(world, start);
        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            int steps = seen.get(at);
            int cost = closingCost(world, at) + steps * 5;
            if (cost < bestCost) {
                bestCost = cost;
                best = at;
            }
            if (steps >= maxSteps) continue;
            for (Direction d : Direction.Type.HORIZONTAL) {
                for (int dy : new int[]{0, 1, -1}) {
                    BlockPos next = at.offset(d).up(dy);
                    if (seen.containsKey(next) || !passable(world, next) || !passable(world, next.up())
                            || passable(world, next.down()) || !world.getFluidState(next).isEmpty()
                            || (dy == 1 && !passable(world, at.up(2)))
                            || (dy == -1 && !passable(world, next.up(2)))) continue;
                    seen.put(next, steps + 1);
                    queue.add(next);
                    break;
                }
            }
        }
        return best.equals(start) ? null : best;
    }

    /** A side cell with nothing under it: there is no face to set that wall against. */
    private static boolean overDrop(World world, BlockPos cell) {
        for (Direction d : Direction.Type.HORIZONTAL) {
            BlockPos low = cell.offset(d);
            if (passable(world, low) && passable(world, low.down())) return true;
        }
        return false;
    }

    /** Ticks to close this cell, roughly. An open top and a side over a drop count as what they cost us. */
    private static int closingCost(World world, BlockPos cell) {
        int cost = passable(world, cell.up(2)) ? 30 : 0;
        for (Direction d : Direction.Type.HORIZONTAL) {
            BlockPos low = cell.offset(d);
            if (passable(world, low)) cost += passable(world, low.down()) ? 60 : 7;
            if (passable(world, low.up())) cost += 7;
            // To be cut out first: see leak.
            if (seeThrough(world, low)) cost += 30;
            if (seeThrough(world, low.up())) cost += 30;
        }
        return cost;
    }

    private int leakTicks;
    private static final int LEAK_TICKS = 80;

    /**
     * A side cell that stops the body and not the eye: a fence, bars. It is cut out and a block goes in. The
     * platform of a blaze spawner has them all round. post30, 2026-12-24: walled in on its corner with fences on
     * two sides at eye level, and a blaze outside struck through one, 12 health in six seconds.
     */
    private BlockPos leak(AltoClef mod, World world) {
        if (leakTicks > LEAK_TICKS) return null;
        for (Direction side : Direction.Type.HORIZONTAL) {
            for (int dy = 1; dy >= 0; dy--) {
                BlockPos cell = feet.offset(side).up(dy);
                if (gaps.contains(cell) || cell.equals(cutting) || cell.equals(window) || cell.equals(opening)
                        || !seeThrough(world, cell)) continue;
                var state = world.getBlockState(cell);
                float hardness = state.getHardness(world, cell);
                if (hardness < 0 || hardness > 2 || state.hasBlockEntity()
                        || !kaptainwutax.tungsten.path.BreakRules.canBreak(world, cell, state)) continue;
                boolean wet = false;
                for (Direction d : Direction.values()) wet |= !world.getFluidState(cell.offset(d)).isEmpty();
                if (!wet) return cell;
            }
        }
        return null;
    }

    private static boolean seeThrough(World world, BlockPos cell) {
        return !passable(world, cell) && !world.getBlockState(cell).isFullCube(world, cell);
    }

    private static boolean passable(World world, BlockPos pos) {
        return world.getBlockState(pos).getCollisionShape(world, pos).isEmpty();
    }

    private static String heldBlock(ClientPlayerEntity player) {
        return Registries.ITEM.getId(player.getMainHandStack().getItem()).toString();
    }

    /** Wall cells still open: the threatened side first, and the lower one before the one on it. */
    private List<BlockPos> openCells(World world) {
        List<Direction> sides = new ArrayList<>(List.of(
                Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST));
        if (threat != null) {
            double tx = threat.x - feet.getX() - 0.5, tz = threat.z - feet.getZ() - 0.5;
            sides.sort(Comparator.comparingDouble(d -> -(d.getOffsetX() * tx + d.getOffsetZ() * tz)));
        }
        List<BlockPos> open = new ArrayList<>();
        for (Direction side : sides) {
            for (int dy = 0; dy < 2; dy++) {
                BlockPos cell = feet.offset(side).up(dy);
                if (gaps.contains(cell)) continue;
                if (cell.equals(cutting) || cell.equals(window) || cell.equals(opening)) continue;
                if (hatch && cell.equals(spawner.up())) continue;
                if (world.getBlockState(cell).getCollisionShape(world, cell).isEmpty()) open.add(cell);
            }
        }
        return open;
    }

    /** The camera belongs to the placing aim, so the keys are chosen for wherever it points. */
    private void centre(AltoClef mod, ClientPlayerEntity player) {
        releaseLegs(mod);
        double dx = feet.getX() + 0.5 - player.getX(), dz = feet.getZ() + 0.5 - player.getZ();
        if (Math.abs(dx) < CENTRED && Math.abs(dz) < CENTRED) return;
        double yaw = Math.toRadians(player.getYaw());
        double forward = -Math.sin(yaw) * dx + Math.cos(yaw) * dz;
        double left = Math.cos(yaw) * dx + Math.sin(yaw) * dz;
        var keys = mod.getInputControls();
        keys.hold(Input.SNEAK);
        if (forward > 0.08) keys.hold(Input.MOVE_FORWARD);
        if (forward < -0.08) keys.hold(Input.MOVE_BACK);
        if (left > 0.08) keys.hold(Input.MOVE_LEFT);
        if (left < -0.08) keys.hold(Input.MOVE_RIGHT);
    }

    private static void releaseLegs(AltoClef mod) {
        var keys = mod.getInputControls();
        keys.release(Input.SNEAK);
        keys.release(Input.JUMP);
        keys.release(Input.CLICK_LEFT);
        keys.release(Input.MOVE_FORWARD);
        keys.release(Input.MOVE_BACK);
        keys.release(Input.MOVE_LEFT);
        keys.release(Input.MOVE_RIGHT);
    }

    @Override
    protected void onStop(Task interruptTask) {
        holding = false;
        sealed = walled = false;
        if (current == this) current = null;
        BlockPlaceHelper.clearQueue();
        BlockPlaceHelper.setWalkToBuild(true);
        BlockPlaceHelper.setFastAim(false);
        releaseLegs(AltoClef.getInstance());
        if (guarding) AltoClef.getInstance().getInputControls().release(Input.CLICK_RIGHT);
        guarding = false;
    }

    @Override
    public boolean isFinished() {
        return done;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other == this;
    }

    @Override
    protected String toDebugString() {
        return "Taking cover to heal";
    }
}
