package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.movement.CustomBaritoneGoalTask;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasksystem.Task;
import adris.altoclef.util.helpers.LookHelper;
import kaptainwutax.tungsten.helpers.BlockPlaceHelper;
import kaptainwutax.tungsten.helpers.RealPlacement;
import kaptainwutax.tungsten.path.movements.Input;
import kaptainwutax.tungsten.task.PillarTask;
import net.minecraft.entity.Entity;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.mob.HoglinEntity;
import net.minecraft.entity.mob.PiglinEntity;
import net.minecraft.entity.mob.ZoglinEntity;
import net.minecraft.entity.mob.ZombifiedPiglinEntity;
import net.minecraft.item.Item;
import net.minecraft.item.Items;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;

/**
 * Fight hoglins from two blocks up, on ground with no lava and no drop around it.
 *
 * <p>A hoglin hits for little through iron and throws the body several blocks, up and away. The nether
 * deaths of the last two food hunts were that throw: neth1 (2026-12-23) off its own bridge, neth5 into
 * a lava lake with 14 pearls in the pack. A mob's melee box grows sideways only
 * (MobEntity.getAttackBox), and a hoglin is 1.4 high: with our feet two blocks above its own it
 * cannot touch us, while the sword still reaches its back.
 */
public class HoglinPerchTask extends Task {

    private static final int HEIGHT = 2;
    private static final int SITE_RADIUS = 12, SITE_DY = 2;
    /** A hoglin notices a player at 16 blocks; be up before it arrives, but let it notice. */
    private static final double SITE_MIN_FROM_TARGET = 6, SITE_MAX_FROM_TARGET = 14;
    private static final double FIGHT_RANGE = 18;
    private static final long SEARCH_MS = 1_500, STALL_MS = 5_000, IDLE_MS = 25_000, QUIET_MS = 2_500;
    private static final double CONTACT_RANGE = 4, CONTACT_LEAVE = 6;
    /** HoglinBrain strikes every 40 ticks. The shield needs 5 to come up; leave as much again. */
    private static final long STRIKE_WINDOW_MS = 1_300, NO_STRIKE_MS = 3_000;
    public static volatile int shieldStands, shieldHits;
    private final Map<Integer, Long> struckAt = new java.util.HashMap<>();
    private boolean shielded;
    private Vec3d stand;
    private long shieldUpMs;
    private static final long CONTACT_MS = 800;
    private static final long REFUSE_MS = 90_000, APPROACH_MS = 60_000;

    public static volatile int perches, perchHits, perchGivenUp, noPerch;
    private static volatile boolean holding, engaged;
    private static volatile BlockPos lastBase;
    /** Hoglins with no safe site near them, by entity id, until when. */
    private static final Map<Integer, Long> refused = new ConcurrentHashMap<>();

    private final Predicate<Entity> accept;
    private final Set<BlockPos> rejected = new HashSet<>();
    private BlockPos base;
    private boolean braced, done;
    private int pillarStarts;
    private long pillarStartMs, searchMs, progressMs, quietSinceMs, approachMs;
    private int watchedId;
    private float watchedHealth;

    public HoglinPerchTask(Predicate<Entity> accept) {
        this.accept = accept;
    }

    /** The body stands on the pillar or is raising it. Hoglins are this task's business. */
    public static boolean holding() { return holding; }

    /** On the pillar with a hoglin close: no time to climb down for a drop. */
    public static boolean engaged() { return holding && engaged; }

    /** No safe place to fight this one was found a moment ago. */
    public static boolean refused(Entity e) {
        Long until = refused.get(e.getId());
        if (until == null) return false;
        if (System.currentTimeMillis() < until) return true;
        refused.remove(e.getId());
        return false;
    }

    public static boolean hasBlocks(AltoClef mod) {
        return BlockPlaceHelper.scaffoldCount(mod.getPlayer()) >= HEIGHT || onPerch(mod);
    }

    /** Standing on a pillar this task built. */
    public static boolean onPerch(AltoClef mod) {
        BlockPos b = lastBase;
        return b != null && onTop(mod, b);
    }

    /**
     * On the pillar or part of the way up it, in the air included. Whoever takes the fight over in
     * the middle of the climb goes on with this column: on mob_hoglins the defence did not know it
     * and put a second pillar on top of the first, four up, where the sword reaches nothing.
     */
    public static boolean onColumn(AltoClef mod) {
        BlockPos b = lastBase;
        if (b == null) return false;
        BlockPos feet = mod.getPlayer().getBlockPos();
        return feet.getX() == b.getX() && feet.getZ() == b.getZ() && feet.getY() > b.getY()
                && feet.getY() <= b.getY() + HEIGHT + 1 && EndermanShelterTask.solid(mod.getWorld(), b);
    }

    /** Is there a site within a few steps? For a defence that has no time for a walk. */
    public static boolean siteClose(AltoClef mod, int radius) {
        BlockPos feet = mod.getPlayer().getBlockPos();
        return pickSite(mod, feet, radius, null, Set.of()) != null;
    }

    @Override
    protected void onStart() {
        AltoClef mod = AltoClef.getInstance();
        long now = System.currentTimeMillis();
        base = onPerch(mod) || onColumn(mod) ? lastBase : null;
        braced = done = false;
        pillarStarts = 0;
        searchMs = 0;
        progressMs = quietSinceMs = approachMs = now;
        watchedId = -1;
        holding = base != null;
        engaged = false;
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        World world = mod.getWorld();
        long now = System.currentTimeMillis();
        BlockPos feet = mod.getPlayer().getBlockPos();
        LivingEntity target = nearest(mod);
        engaged = false;

        if (base != null && (braced || mod.getPlayer().isOnGround()) && onTop(mod, base)) {
            holding = true;
            braced = true;
            mod.getInputControls().hold(Input.SNEAK);
            return fight(mod, target, now);
        }
        releaseBrace(mod);
        holding = false;

        if (target == null) {
            if (now - quietSinceMs > QUIET_MS) done = true;
            setDebugState("No hoglin left");
            return null;
        }
        quietSinceMs = now;

        if (base != null && (pillarStarts > 3 || (pillarStarts > 0 && feet.getY() <= base.getY()
                && now - pillarStartMs > STALL_MS))) {
            Debug.logMessage("Hoglin perch: " + base.toShortString() + " does not rise, giving it up");
            dropSite();
        }
        // It crosses eleven blocks before the first rung is in (mob_hoglins_defence): meet it with the shield.
        double gap = target.distanceTo(mod.getPlayer());
        boolean climbing = base != null && feet.getY() > base.getY() && onColumn(mod);
        if (!climbing && gap < (shielded ? CONTACT_LEAVE : CONTACT_RANGE)) {
            if (hasShield(mod)) {
                if (!shielded) {
                    shieldStands++;
                    stand = mod.getPlayer().getPos();
                    adris.altoclef.control.Nav.cancel();
                }
                shielded = true;
                if (base != null) dropSite();
                return shieldFight(mod, target, now);
            }
            if (pillarStarts > 0 && now - pillarStartMs > CONTACT_MS) {
                Debug.logMessage("Hoglin perch: too late for " + base.toShortString());
                dropSite();
                done = true;
                return null;
            }
        }
        lowerShield(mod);
        if (base != null && PillarTask.isActive()) {
            holding = true;
            CustomBaritoneGoalTask.claimRoute();
            setDebugState("Raising a perch");
            return null;
        }
        boolean halfway = base != null && feet.getX() == base.getX() && feet.getZ() == base.getZ()
                && feet.getY() == base.getY() + 1 && EndermanShelterTask.solid(world, base);
        if (base != null && !halfway && !EndermanShelterTask.siteHolds(world, base, HEIGHT, 2)) dropSite();
        if (base == null) {
            if (now - searchMs < SEARCH_MS) {
                setDebugState("Looking for a safe place to fight a hoglin");
                return null;
            }
            searchMs = now;
            boolean near = target.distanceTo(mod.getPlayer()) < SITE_MIN_FROM_TARGET + 4;
            base = pickSite(mod, near ? feet : target.getBlockPos(), SITE_RADIUS, near ? null : target, rejected);
            if (base == null) {
                noPerch++;
                refused.put(target.getId(), now + REFUSE_MS);
                Debug.logMessage("Hoglin perch: no safe site by " + target.getBlockPos().toShortString());
                return null;
            }
            Debug.logMessage("Hoglin perch: site " + base.toShortString() + " for a hoglin at "
                    + target.getBlockPos().toShortString());
            pillarStarts = 0;
            approachMs = now;
        }
        if (!halfway && !feet.equals(base)) {
            if (now - approachMs > APPROACH_MS) {
                refused.put(target.getId(), now + REFUSE_MS);
                dropSite();
                return null;
            }
            setDebugState("Going to the perch site " + base.toShortString());
            return new GetToBlockTask(base);
        }
        if (RealPlacement.obstructsPillarRay(world, feet)) {
            setDebugState("Clearing the plant off the perch site");
            return new adris.altoclef.tasks.construction.DestroyBlockTask(feet);
        }
        if (!mod.getSlotHandler().forceEquipItem(buildItems(mod))) {
            setDebugState("No blocks for a perch");
            done = true;
            return null;
        }
        if (pillarStarts++ == 0) pillarStartMs = now;
        PillarTask.startTo(base.getY() + HEIGHT, null, base.getX(), base.getZ());
        CustomBaritoneGoalTask.claimRoute();
        lastBase = base;
        progressMs = now;
        watchedId = -1;
        perches++;
        holding = true;
        setDebugState("Raising a perch");
        return null;
    }

    public static boolean hasShield(AltoClef mod) {
        return mod.getItemStorage().hasItem(Items.SHIELD) || mod.getItemStorage().hasItemInOffhand(Items.SHIELD);
    }

    /**
     * In contact on the ground: take the blow on the shield, hit in the two seconds after it.
     *
     * <p>A blow the shield takes whole does no damage, and HoglinBase.tryAttack throws only a body it
     * has damaged. So the one thing that kills, the throw, needs the shield down at the wrong moment.
     * The blow is seen on the client: HoglinEntity.handleStatus(4) starts the animation counter.
     */
    private Task shieldFight(AltoClef mod, LivingEntity target, long now) {
        if (!mod.getItemStorage().hasItemInOffhand(Items.SHIELD)) {
            mod.getSlotHandler().forceEquipItemToOffhand(Items.SHIELD);
            return null;
        }
        holdGround(mod);
        if (AbstractKillEntityTask.equipWeapon(mod)) return null;
        LivingEntity due = null;
        double dueD = Double.MAX_VALUE;
        for (LivingEntity e : around(mod)) {
            double d = e.distanceTo(mod.getPlayer());
            if (d > CONTACT_LEAVE) continue;
            int swing = e instanceof HoglinEntity h ? h.getMovementCooldownTicks()
                    : e instanceof ZoglinEntity z ? z.getMovementCooldownTicks() : 0;
            if (swing >= 8) struckAt.put(e.getId(), now);
            if (now - struckAt.getOrDefault(e.getId(), 0L) > STRIKE_WINDOW_MS && d < dueD) {
                dueD = d;
                due = e;
            }
        }
        if (due != null) {
            if (shieldUpMs == 0) shieldUpMs = now;
            if (now - shieldUpMs > NO_STRIKE_MS) {
                struckAt.put(due.getId(), now);   // it is not hitting: do not wait behind the shield for good
            }
            LookHelper.lookAt(mod, due.getEyePos());
            mod.getInputControls().hold(Input.CLICK_RIGHT);
            setDebugState("Behind the shield");
            return null;
        }
        lowerShieldKeys(mod);
        LookHelper.lookAt(mod, LookHelper.getOptimalAimPoint(mod, target));
        if (mod.getPlayer().getAttackCooldownProgress(0) >= 1 && mod.getControllerExtras().attackIfTargeted(target)) {
            shieldHits++;
        }
        setDebugState("Hitting between its blows");
        return null;
    }

    /**
     * Two hoglins cannot hurt a shield, they walk the body backwards: mob_hoglins_defence, 15 s at full
     * health and then the lava behind. A sneaking body does not slide off an edge
     * (PlayerEntity.adjustMovementForSneaking), and forward pushes back.
     */
    private void holdGround(AltoClef mod) {
        mod.getInputControls().hold(Input.SNEAK);
        Vec3d off = stand.subtract(mod.getPlayer().getPos()).multiply(1, 0, 1);
        double ahead = off.dotProduct(mod.getPlayer().getRotationVector().multiply(1, 0, 1));
        if (ahead > 0.4) mod.getInputControls().hold(Input.MOVE_FORWARD);
        else mod.getInputControls().release(Input.MOVE_FORWARD);
    }

    private void lowerShieldKeys(AltoClef mod) {
        if (shieldUpMs == 0) return;
        shieldUpMs = 0;
        mod.getInputControls().release(Input.CLICK_RIGHT);
    }

    private void lowerShield(AltoClef mod) {
        lowerShieldKeys(mod);
        if (!shielded) return;
        shielded = false;
        mod.getInputControls().release(Input.SNEAK);
        mod.getInputControls().release(Input.MOVE_FORWARD);
    }

    private Task fight(AltoClef mod, LivingEntity target, long now) {
        if (target == null || target.distanceTo(mod.getPlayer()) > FIGHT_RANGE) {
            if (now - quietSinceMs > QUIET_MS) {
                if (target == null) done = true;
                else dropSite();   // the next one is further off: build again beside it
            }
            setDebugState("No hoglin near the perch");
            return null;
        }
        quietSinceMs = now;
        engaged = target.distanceTo(mod.getPlayer()) < 10;
        if (target.getId() != watchedId || target.getHealth() < watchedHealth) {
            watchedId = target.getId();
            watchedHealth = target.getHealth();
            progressMs = now;
        }
        if (now - progressMs > IDLE_MS) {
            // It does not come: it cannot get here, or something it avoids stands between us.
            Debug.logMessage("Hoglin perch: " + target.getBlockPos().toShortString() + " does not come");
            refused.put(target.getId(), now + REFUSE_MS);
            perchGivenUp++;
            dropSite();
            return null;
        }
        if (mod.getFoodChain().isTryingToEat()) {
            setDebugState("Eating on the perch");
            return null;
        }
        boolean bystander = bystanderNear(mod, target);
        if (bystander ? AbstractKillEntityTask.equipSingleTarget(mod) : AbstractKillEntityTask.equipWeapon(mod)) {
            setDebugState("Taking the weapon");
            return null;
        }
        Vec3d aim = EndermanShelterTask.pillarAim(mod, target);
        if (aim == null) {
            LookHelper.lookAt(mod, target.getEyePos());
            setDebugState("Waiting on the perch for the hoglin");
            return null;
        }
        LookHelper.lookAt(mod, aim);
        if (mod.getPlayer().getAttackCooldownProgress(0) >= 1 && mod.getControllerExtras().attackIfTargeted(target)) {
            perchHits++;
        }
        setDebugState("Hitting the hoglin from the perch");
        return null;
    }

    /** A sweep that touches a piglin brings the whole camp. */
    private static boolean bystanderNear(AltoClef mod, LivingEntity target) {
        for (Entity e : mod.getEntityTracker().getTrackedEntities(PiglinEntity.class)) {
            if (e.isAlive() && e.squaredDistanceTo(target) < 9) return true;
        }
        for (Entity e : mod.getEntityTracker().getTrackedEntities(ZombifiedPiglinEntity.class)) {
            if (e.isAlive() && e.squaredDistanceTo(target) < 9) return true;
        }
        return false;
    }

    private static List<LivingEntity> around(AltoClef mod) {
        List<LivingEntity> all = new ArrayList<>(mod.getEntityTracker().getTrackedEntities(HoglinEntity.class));
        all.addAll(mod.getEntityTracker().getTrackedEntities(ZoglinEntity.class));
        all.removeIf(e -> !e.isAlive() || e.isBaby());
        return all;
    }

    private LivingEntity nearest(AltoClef mod) {
        List<LivingEntity> all = around(mod);
        LivingEntity best = null;
        double bestD = Double.MAX_VALUE;
        for (LivingEntity e : all) {
            if (!e.isAlive() || !accept.test(e) || refused(e)) continue;
            double d = e.squaredDistanceTo(mod.getPlayer());
            if (d < bestD) {
                bestD = d;
                best = e;
            }
        }
        return best;
    }

    private void dropSite() {
        if (PillarTask.isActive()) PillarTask.stop();
        if (base != null) rejected.add(base);
        base = null;
        lastBase = null;
        pillarStarts = 0;
        searchMs = 0;
    }

    /** The site nearest to the body within {@code radius} of {@code from}, clear of {@code target} if given. */
    private static BlockPos pickSite(AltoClef mod, BlockPos from, int radius, LivingEntity target, Set<BlockPos> rejected) {
        BlockPos feet = mod.getPlayer().getBlockPos();
        List<BlockPos> cells = new ArrayList<>();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                for (int dy = -SITE_DY; dy <= SITE_DY; dy++) {
                    BlockPos p = from.add(dx, dy, dz);
                    if (target != null) {
                        double d = Math.sqrt(p.getSquaredDistance(target.getBlockPos()));
                        if (d < SITE_MIN_FROM_TARGET || d > SITE_MAX_FROM_TARGET) continue;
                    }
                    cells.add(p);
                }
            }
        }
        cells.sort(Comparator.comparingDouble(p -> p.getSquaredDistance(feet)));
        for (BlockPos p : cells) {
            if (!rejected.contains(p) && EndermanShelterTask.siteHolds(mod.getWorld(), p, HEIGHT, 2)
                    && groundAround(mod.getWorld(), p)) return p;
        }
        return null;
    }

    /** Where a hoglin stands beside the column its back must be in reach: no pillar tops, no rims. */
    private static boolean groundAround(World world, BlockPos p) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                BlockPos n = p.add(dx, 0, dz);
                if (!EndermanShelterTask.solid(world, n) && !EndermanShelterTask.solid(world, n.down())
                        && !EndermanShelterTask.solid(world, n.down(2))) return false;
            }
        }
        return true;
    }

    private static boolean onTop(AltoClef mod, BlockPos base) {
        var player = mod.getPlayer();
        BlockPos top = base.up(HEIGHT);
        if (player.getBlockPos().getY() != top.getY()
                || !EndermanShelterTask.solid(mod.getWorld(), top.down())
                || !EndermanShelterTask.solid(mod.getWorld(), base)) return false;
        var box = player.getBoundingBox();
        return box.minX < top.getX() + 1 && box.maxX > top.getX()
                && box.minZ < top.getZ() + 1 && box.maxZ > top.getZ();
    }

    private static Item[] buildItems(AltoClef mod) {
        List<Item> items = new ArrayList<>(mod.getThrowawayItems());
        items.remove(Items.NETHERRACK);
        items.add(0, Items.NETHERRACK);
        return items.toArray(new Item[0]);
    }

    private void releaseBrace(AltoClef mod) {
        if (!braced) return;
        mod.getInputControls().release(Input.SNEAK);
        braced = false;
    }

    @Override
    protected void onStop(Task interruptTask) {
        releaseBrace(AltoClef.getInstance());
        lowerShield(AltoClef.getInstance());
        holding = engaged = false;
        if (PillarTask.isActive()) PillarTask.stop();
    }

    @Override
    public boolean isFinished() {
        return done;
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof HoglinPerchTask;
    }

    @Override
    protected String toDebugString() {
        return "Fighting hoglins from a perch";
    }
}
