package kaptainwutax.tungsten.path;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.entity.Entity;
import net.minecraft.fluid.FlowableFluid;
import net.minecraft.fluid.FluidState;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkSection;
import net.minecraft.world.chunk.WorldChunk;

import java.util.ArrayDeque;

/**
 * Where lava that is on the move right now will be in the next few seconds.
 *
 * <p>The springs of a Nether chunk are let go when the chunk first ticks, which is when the player gets
 * near. post75 (2026-12-27) walked down a slope beside such a fall: 72 open lava cells above y=32 in the
 * save 48 s before, 818 after. Every cell of the route was dry when it was planned, the front came down at
 * two blocks a second, and the bot burned in a pit with 20 health and iron armour. Baritone refuses the
 * lava that is there (MovementHelper.java:420-431) and re-costs the path as it changes; that is too late
 * once the body is in the pit.
 *
 * <p>Only lava seen to appear since the last look starts a prediction. Worldgen leaves lakes with open
 * sides that nothing ever ticks, and those must not close a route. The spread itself follows vanilla's
 * FlowableFluid: down first, to the sides only from a source or off a floor, towards the nearest hole.
 */
public final class LavaFront {

    private LavaFront() {}

    /** Ticks between looks, how far ahead to run the flow, and the reach of a look in chunks and blocks. */
    private static final int PERIOD = 10, HORIZON_TICKS = 300, CHUNKS = 1, UP = 48, DOWN = 16;
    private static final int MAX_CELLS = 4_000;
    /** Overworld lava takes 30 ticks a block: this many looks may pass between two steps of one front. */
    private static final int QUIET_LOOKS = 5;
    private static final Direction[] SIDES = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final int NO_HOLE = 1_000;

    private static LongOpenHashSet known = new LongOpenHashSet();
    private static LongOpenHashSet looked = new LongOpenHashSet();
    private static World lastWorld;
    private static long nextTick;
    private static int quietLooks;

    /** Replaced as a whole, never changed: the searches read it from their own threads. */
    private static volatile LongSet coming = LongSets.EMPTY_SET;
    private static volatile boolean bodyInside;
    /** Looks that found a front, and its size at the last one. */
    public static volatile int fronts, lastSize;

    /** Lava is on its way to this cell. */
    public static boolean contains(int x, int y, int z) {
        LongSet c = coming;
        return !c.isEmpty() && c.contains(BlockPos.asLong(x, y, z));
    }

    /** The same as a ban. A body already in the way has to walk out through such cells, so then it is only a price. */
    public static boolean refuses(int x, int y, int z) {
        return !bodyInside && contains(x, y, z);
    }

    /** Once a tick, from the client thread. */
    public static void tick(Entity body) {
        World world = body.getEntityWorld();
        long now = world.getTime();
        if (world != lastWorld || now < nextTick - PERIOD) {
            lastWorld = world;
            known = new LongOpenHashSet();
            looked = new LongOpenHashSet();
            coming = LongSets.EMPTY_SET;
            nextTick = 0;
        }
        BlockPos feet = body.getBlockPos();
        if (now >= nextTick) {
            nextTick = now + PERIOD;
            look(world, feet);
        }
        bodyInside = contains(feet.getX(), feet.getY(), feet.getZ())
                || contains(feet.getX(), feet.getY() + 1, feet.getZ());
    }

    private static void look(World world, BlockPos feet) {
        LongOpenHashSet lava = new LongOpenHashSet();
        LongOpenHashSet sections = new LongOpenHashSet();
        LongOpenHashSet fresh = new LongOpenHashSet();
        int bottom = world.getBottomY() >> 4;
        for (int cx = (feet.getX() >> 4) - CHUNKS; cx <= (feet.getX() >> 4) + CHUNKS; cx++) {
            for (int cz = (feet.getZ() >> 4) - CHUNKS; cz <= (feet.getZ() >> 4) + CHUNKS; cz++) {
                if (!world.isChunkLoaded(cx, cz)) continue;
                WorldChunk chunk = world.getChunk(cx, cz);
                ChunkSection[] all = chunk.getSectionArray();
                for (int sy = (feet.getY() - DOWN) >> 4; sy <= (feet.getY() + UP) >> 4; sy++) {
                    int i = sy - bottom;
                    if (i < 0 || i >= all.length) continue;
                    long key = BlockPos.asLong(cx, sy, cz);
                    sections.add(key);
                    if (all[i].isEmpty() || !all[i].hasAny(st -> st.getFluidState().isIn(FluidTags.LAVA))) continue;
                    boolean seenBefore = looked.contains(key);
                    for (int y = 0; y < 16; y++) {
                        for (int z = 0; z < 16; z++) {
                            for (int x = 0; x < 16; x++) {
                                if (!all[i].getBlockState(x, y, z).getFluidState().isIn(FluidTags.LAVA)) continue;
                                long cell = BlockPos.asLong((cx << 4) + x, (sy << 4) + y, (cz << 4) + z);
                                lava.add(cell);
                                if (seenBefore && !known.contains(cell)) fresh.add(cell);
                            }
                        }
                    }
                }
            }
        }
        known = lava;
        looked = sections;
        if (fresh.isEmpty()) {
            if (++quietLooks > QUIET_LOOKS) coming = LongSets.EMPTY_SET;
            return;
        }
        quietLooks = 0;
        coming = flood(world, fresh);
        lastSize = coming.size();
        if (lastSize > 0 && fronts++ % 20 == 0) {
            kaptainwutax.tungsten.Debug.logMessage("Lava on the move: " + lastSize + " cells in its way");
        }
    }

    private record Flow(long cell, int level, boolean still, int ticks) {}

    private static LongSet flood(World world, LongSet fresh) {
        boolean nether = world.getRegistryKey() == World.NETHER;
        int rate = nether ? 10 : 30, dropOff = nether ? 1 : 2, slope = nether ? 4 : 2;
        LongOpenHashSet out = new LongOpenHashSet();
        ArrayDeque<Flow> open = new ArrayDeque<>();
        BlockPos.Mutable p = new BlockPos.Mutable();
        for (long cell : fresh) {
            FluidState f = world.getFluidState(p.set(cell));
            if (f.isEmpty()) continue;
            boolean falling = f.contains(FlowableFluid.FALLING) && f.get(FlowableFluid.FALLING);
            open.add(new Flow(cell, falling ? 8 : f.getLevel(), f.isStill(), 0));
        }
        int[] holes = new int[SIDES.length];
        while (!open.isEmpty() && out.size() < MAX_CELLS) {
            Flow at = open.poll();
            if (at.ticks >= HORIZON_TICKS) continue;
            int x = BlockPos.unpackLongX(at.cell);
            int y = BlockPos.unpackLongY(at.cell);
            int z = BlockPos.unpackLongZ(at.cell);
            BlockState below = world.getBlockState(p.set(x, y - 1, z));
            if (takes(world, p, below)) {
                if (out.add(p.asLong())) open.add(new Flow(p.asLong(), 8, false, at.ticks + rate));
                if (!at.still) continue;
            } else if (!at.still && below.getFluidState().isIn(FluidTags.LAVA)) {
                continue;
            }
            int level = at.level - dropOff;
            if (level <= 0) continue;
            int best = Integer.MAX_VALUE;
            for (int d = 0; d < SIDES.length; d++) {
                int nx = x + SIDES[d].getOffsetX(), nz = z + SIDES[d].getOffsetZ();
                holes[d] = takes(world, p.set(nx, y, nz))
                        ? holeDistance(world, nx, y, nz, SIDES[d].getOpposite(), 0, slope, p) : -1;
                if (holes[d] >= 0) best = Math.min(best, holes[d]);
            }
            for (int d = 0; d < SIDES.length; d++) {
                if (holes[d] < 0 || holes[d] != best) continue;
                long next = BlockPos.asLong(x + SIDES[d].getOffsetX(), y, z + SIDES[d].getOffsetZ());
                if (out.add(next)) open.add(new Flow(next, level, false, at.ticks + rate));
            }
        }
        return out;
    }

    /** FlowableFluid.getMinFlowDownDistance: steps to the nearest cell with nothing under it. */
    private static int holeDistance(World world, int x, int y, int z, Direction from, int depth, int slope,
                                    BlockPos.Mutable p) {
        BlockState below = world.getBlockState(p.set(x, y - 1, z));
        if (below.getFluidState().isIn(FluidTags.LAVA) || takes(world, p, below)) return depth;
        if (depth + 1 >= slope) return NO_HOLE;
        int best = NO_HOLE;
        for (Direction side : SIDES) {
            if (side == from) continue;
            int nx = x + side.getOffsetX(), nz = z + side.getOffsetZ();
            if (!takes(world, p.set(nx, y, nz))) continue;
            best = Math.min(best, holeDistance(world, nx, y, nz, side.getOpposite(), depth + 1, slope, p));
        }
        return best;
    }

    private static boolean takes(World world, BlockPos p) {
        return takes(world, p, world.getBlockState(p));
    }

    /** FlowableFluid.canFill, for lava: an empty cell or a plant. */
    private static boolean takes(World world, BlockPos p, BlockState state) {
        if (state.isAir()) return true;
        return state.getFluidState().isEmpty() && state.getCollisionShape(world, p).isEmpty()
                && !state.isOf(Blocks.LADDER) && !state.isOf(Blocks.NETHER_PORTAL) && !state.isOf(Blocks.END_PORTAL)
                && !state.isOf(Blocks.SUGAR_CANE) && !state.isOf(Blocks.STRUCTURE_VOID)
                && !(state.getBlock() instanceof net.minecraft.block.AbstractSignBlock);
    }
}
