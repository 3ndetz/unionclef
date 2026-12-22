package adris.altoclef.tasks.entity;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasks.movement.GetToBlockTask;
import adris.altoclef.tasksystem.Task;
import kaptainwutax.tungsten.combat.WeaponSelector;
import net.minecraft.block.BlockState;
import net.minecraft.block.FallingBlock;
import net.minecraft.entity.LivingEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Meet a crowd from inside a passage two blocks high.
 *
 * <p>A wither skeleton is 2.4 blocks tall and does not fit; its arm reaches 0.83 past its own box
 * (MobEntity.getAttackBox), so from the nearest cell it does fit in, two away, it cannot touch the
 * body, while a sword reaches three blocks. Whatever does fit comes in one at a time, and an archer
 * needs to stand in line with the passage to have a shot. The bot usually has such a passage behind
 * it already: it tunnels through netherrack to get to a fortress.
 *
 * <p>Fortress replays of 2026-12-22: seven entries into the open in front of three wither skeletons
 * and two archers, seven deaths within twelve seconds, iron armour or not.
 *
 * <p>This task only finds or cuts the place and keeps the body in it. The swings and the shield are
 * the defence chain's own, as anywhere else.
 */
public class TunnelStandTask extends Task {

    private static final int SEARCH_STEPS = 8;
    private static final int UNUSED_TICKS = 300, CLEAR_TICKS = 100, MAX_TICKS = 2400;
    /** Hardness past which cutting takes longer than the crowd needs to arrive. */
    private static final float MAX_HARDNESS = 2.0f;

    public static volatile int started, reached, clearedCount, unusedCount;
    private static volatile boolean holding;

    /** @param stand where the body goes; @param cuts blocks to remove first, in order. */
    public record Site(BlockPos stand, List<BlockPos> cuts, int steps, float hardness) {
        /** Ticks to be in place, roughly: the walk, turning to each block, and a stone pick's pace. */
        public int eta() {
            return steps * 5 + cuts.size() * 5 + Math.round(hardness * 12);
        }
    }

    private final Site site;
    private int ticks, idleTicks, clearTicks;
    private boolean arrived, done, wasUsed;

    public TunnelStandTask(Site site) {
        this.site = site;
    }

    /** The body stands in its passage on purpose: not stuck, and not to be sent elsewhere. */
    public static boolean holding() {
        return holding;
    }

    /** Did anything come within reach while we stood there? If not, standing there again is no use. */
    public boolean wasUsed() {
        return wasUsed;
    }

    @Override
    protected void onStart() {
        started++;
        ticks = idleTicks = clearTicks = 0;
        Debug.logMessage("Standing in a low passage at " + site.stand().toShortString()
                + (site.cuts().isEmpty() ? "" : ", " + site.cuts().size() + " blocks to cut"));
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        World world = mod.getWorld();
        holding = false;
        if (++ticks > MAX_TICKS) {
            done = true;
            return null;
        }
        BlockPos feet = mod.getPlayer().getBlockPos();
        if (!arrived) {
            for (BlockPos cut : site.cuts()) {
                if (!open(world, cut)) {
                    setDebugState("Cutting a low passage");
                    return new DestroyBlockTask(cut);
                }
            }
        }
        if (!feet.equals(site.stand())) {
            setDebugState("Going into the low passage");
            return new GetToBlockTask(site.stand());
        }
        if (!arrived) {
            arrived = true;
            reached++;
        }
        holding = true;

        LivingEntity nearest = null;
        double best = Double.MAX_VALUE;
        for (LivingEntity e : mod.getEntityTracker().getHostiles()) {
            if (!e.isAlive() || !e.isInRange(mod.getPlayer(), 16)
                    || !adris.altoclef.util.helpers.EntityHelper.isAngryAtPlayer(mod, e)) continue;
            double d = e.distanceTo(mod.getPlayer());
            if (d < best) {
                best = d;
                nearest = e;
            }
        }
        if (nearest == null) {
            setDebugState("Nobody left in view");
            if (++clearTicks > CLEAR_TICKS) {
                clearedCount++;
                done = true;
            }
            return null;
        }
        clearTicks = 0;
        if (best < 4.5) {
            wasUsed = true;
            idleTicks = 0;
            if (!mod.getFoodChain().isTryingToEat()) WeaponSelector.equipBestMelee(mod.getPlayer());
        } else if (++idleTicks > UNUSED_TICKS) {
            unusedCount++;
            done = true;
        }
        setDebugState("Holding the low passage");
        return null;
    }

    /** The quickest place to be in: a passage already there, or a recess cut two deep into a wall. */
    public static Site find(AltoClef mod) {
        World world = mod.getWorld();
        BlockPos start = mod.getPlayer().getBlockPos();
        Map<BlockPos, Integer> seen = new HashMap<>();
        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        seen.put(start, 0);
        queue.add(start);
        Site best = null;
        while (!queue.isEmpty()) {
            BlockPos at = queue.poll();
            int steps = seen.get(at);
            if (best != null && steps * 5 >= best.eta()) break;
            if (outOfReach(world, at, Set.of())) {
                Site s = new Site(at, List.of(), steps, 0);
                if (best == null || s.eta() < best.eta()) best = s;
            }
            for (Direction d : Direction.Type.HORIZONTAL) {
                Site s = recess(mod, world, at, d, steps);
                if (s != null && (best == null || s.eta() < best.eta())) best = s;
                if (steps >= SEARCH_STEPS) continue;
                for (int dy : new int[]{0, 1, -1}) {
                    BlockPos next = at.offset(d).up(dy);
                    // A step up needs the head clear here, a step down needs it clear there.
                    if (seen.containsKey(next) || !standable(world, next)
                            || (dy == 1 && !open(world, at.up(2))) || (dy == -1 && !open(world, next.up(2)))) continue;
                    seen.put(next, steps + 1);
                    queue.add(next);
                    break;
                }
            }
        }
        return best;
    }

    private static Site recess(AltoClef mod, World world, BlockPos outside, Direction d, int steps) {
        BlockPos first = outside.offset(d), stand = first.offset(d);
        List<BlockPos> cuts = new ArrayList<>();
        float hardness = 0;
        for (BlockPos cell : List.of(first.up(), first, stand.up(), stand)) {
            if (open(world, cell)) continue;
            if (!cuttable(mod, world, cell)) return null;
            cuts.add(cell);
            hardness += world.getBlockState(cell).getHardness(world, cell);
        }
        if (cuts.isEmpty() || !solid(world, first.down()) || !solid(world, stand.down())
                || !solid(world, first.up(2)) || !solid(world, stand.up(2))) return null;
        // Nothing may fall in once the block under it is gone.
        if (world.getBlockState(first.up(2)).getBlock() instanceof FallingBlock
                || world.getBlockState(stand.up(2)).getBlock() instanceof FallingBlock) return null;
        return outOfReach(world, stand, Set.copyOf(cuts)) ? new Site(stand, cuts, steps + 2, hardness) : null;
    }

    /** No cell touching this one, corners included, has the three blocks of height a tall mob needs. */
    static boolean outOfReach(World world, BlockPos stand, Set<BlockPos> removed) {
        if (!solid(world, stand.down()) || !(solid(world, stand.up(2)))) return false;
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                int run = 0;
                for (int dy = -1; dy <= 3; dy++) {
                    BlockPos cell = stand.add(dx, dy, dz);
                    run = removed.contains(cell) || open(world, cell) ? run + 1 : 0;
                    if (run >= 3) return false;
                }
            }
        }
        return true;
    }

    private static boolean cuttable(AltoClef mod, World world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        float hardness = state.getHardness(world, pos);
        if (hardness < 0 || hardness > MAX_HARDNESS || state.hasBlockEntity()
                || !kaptainwutax.tungsten.path.BreakRules.canBreak(world, pos, state)
                || mod.getExtraBaritoneSettings().shouldAvoidBreaking(pos)) return false;
        for (Direction side : Direction.values()) {
            if (!world.getFluidState(pos.offset(side)).isEmpty()) return false;
        }
        return true;
    }

    private static boolean standable(World world, BlockPos feet) {
        return solid(world, feet.down()) && open(world, feet) && open(world, feet.up())
                && world.getFluidState(feet).isEmpty();
    }

    private static boolean open(World world, BlockPos pos) {
        return world.getBlockState(pos).getCollisionShape(world, pos).isEmpty();
    }

    private static boolean solid(World world, BlockPos pos) {
        return world.getBlockState(pos).isSolidBlock(world, pos);
    }

    @Override
    protected void onStop(Task interruptTask) {
        holding = false;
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
        return "Holding a low passage against a crowd";
    }
}
