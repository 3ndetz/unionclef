package kaptainwutax.tungsten.path.movements;

import com.google.common.collect.ImmutableSet;
import java.util.Set;
import kaptainwutax.tungsten.world.BetterBlockPos;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.world.WorldView;

/**
 * A step taken in liquid: swim across, swim up to the surface, or dive.
 *
 * <h2>Why this class has to exist</h2>
 *
 * {@code FastPlanner} already treats water as a first-class part of a route — inside water it
 * expands all SIX directions, including {@code (0,+1,0)} to surface and {@code (0,-1,0)} to dive,
 * and prices them with {@code SWIM_ONE_BLOCK_COST}. The executor had no matching class, so those
 * edges fell to whichever land predicate happened to match the geometry, and a vertical one
 * matches {@link MovementQueue#isPillarEdge}. Measured on chase_terrain: 34 hand-backs in a single
 * run, all of them the same step —
 *
 * <pre>MovementPillar (-177,62,290) -&gt; (-177,63,290)</pre>
 *
 * — and rcon on the live world says (-177,62,290) is {@code minecraft:water} while (-177,63,290) is
 * air. That is a bot floating in a lake being told to build a tower under itself to climb out.
 *
 * <p>Swimming needs no such machinery, and that is the whole point of the class: vanilla swims for
 * you. Hold the movement key toward the destination and hold JUMP to rise. The base
 * {@link Movement#update} already presses JUMP while the feet are in liquid and the body is below
 * {@code dest.y + 0.6}, which covers crossing and surfacing; this class adds the aim, the descent
 * (where that rule correctly does NOT press jump), and an arrival test that tolerates vertical
 * bobbing during a level stroke after the body has entered the destination column.
 */
public class MovementSwim extends Movement {

    /** Executor's existing per-stroke tick estimate, shared with oxygen exit pricing. */
    public static final double STEP_COST_TICKS = 20.0;

    /**
     * Ticks of no approach before giving up. Shorter than a land movement's budget on purpose: a
     * one-block stroke is about ten ticks, and the queue's fallback timeout is
     * {@code cost + 100}, which on this course meant eight seconds of floating in place per
     * failed step.
     */
    private static final int NO_PROGRESS_TICKS = 40;

    private double bestDistSq = Double.MAX_VALUE;
    private int stuckTicks = 0;
    /** G64: ticks a level or rising stroke aimed at head height instead of the cell centre. */
    public static volatile int swimLevelAimTicks;

    public MovementSwim(BetterBlockPos src, BetterBlockPos dest) {
        // Nothing is broken to swim, and nothing is placed. The destination column is declared so
        // the base class still knows where we are going, but see needsClearBreaks() below.
        super(src, dest, new BetterBlockPos[]{dest});
    }

    @Override
    public void reset() {
        super.reset();
        bestDistSq = Double.MAX_VALUE;
        stuckTicks = 0;
    }

    /** A stroke, priced in ticks, so the queue's timeout is a backstop rather than the limit. */
    @Override
    public double calculateCost(WorldView world, ClientPlayerEntity player) {
        return STEP_COST_TICKS;
    }

    /**
     * YOU DO NOT MINE WATER. Without this the chain vetting reads the declared destination cell,
     * finds a fluid it is forbidden to break, and refuses the step — the same mistake that used to
     * throw away whole routes at the first water cell.
     */
    @Override
    public boolean needsClearBreaks() {
        return false;
    }

    /** Nothing to prepare: a swim breaks nothing and places nothing. */
    @Override
    protected boolean prepared(MovementState state) {
        return true;
    }

    /** The body legitimately occupies either end while it drifts between them. */
    @Override
    protected Set<BetterBlockPos> calculateValidPositions() {
        return ImmutableSet.<BetterBlockPos>of(src, dest, src.above(), dest.above(), src.below(),
                dest.below());
    }

    @Override
    protected void updateWaterInputs(MovementState state) {
        PlayerEntity player = ctx.player();
        if (player.isInLava()) {
            // Up, always: there is no dive in lava. Without this the keys of a stroke left JUMP out
            // and the body sank from y=30 to 28 while the escape was "swimming up" (neth5, 2026-12-23).
            state.setInput(Input.JUMP, true);
            state.setInput(Input.SNEAK, false);
            return;
        }
        if (!player.isTouchingWater()) return;
        // ⛔ ONTO LAND YOU HOP (G99c, 2026-09-16, found by resuming the post-run2 checkpoint).
        // At the lip of the pool the body stands on the bank's edge with half its box in a
        // FLOWING water cell: vanilla then moves it at swim speed, the current pushes it back,
        // and "forward" nets a centimetre a tick -- 93.16 to 92.99 in seventeen ticks, the
        // feet cross into the land cell, the keys drop, the water returns the body, fifty
        // chains in eight minutes. A player here jumps: from the ground JUMP is a hop that
        // lands clear of the water; afloat it is the swim up that the rule below asks for
        // anyway. So a stroke onto land holds JUMP for as long as the body touches water.
        if (!MovementHelperB.isLiquid(ctx.world(), dest)) {
            state.setInput(Input.JUMP, true);
            state.setInput(Input.SNEAK, false);
            return;
        }
        double targetY = dest.getY() + 0.6;
        // Floating above the planned cell is safe in an open pool, but can
        // wedge the head beneath a lower roof. Use the same body envelope as
        // the planner before allowing that extra lift into the next column.
        boolean constrained = dest.getY() < src.getY()
                || !kaptainwutax.tungsten.helpers.PlayerFit.bodyFits(ctx.world(),
                    dest.getX() + 0.5, targetY, dest.getZ() + 0.5);
        if (constrained) targetY = dest.getY();
        state.setInput(Input.JUMP, player.getEntityPos().y < targetY);
        state.setInput(Input.SNEAK, constrained && player.getEntityPos().y > targetY + 0.1);
    }

    /**
     * Where to swim to get clear of the corner beside the lane, or null when nothing is in the way.
     *
     * <p>A level stroke aims at the centre of the next cell, which from a body three tenths off the lane
     * is mostly forward, into the corner block, with a little sideways -- and a current is stronger than
     * that little. post67 (2026-12-27) stood ten minutes on the way to the End portal at
     * (-488.8,15,-1609.3), its box over the edge of (-490,15,-1609), the stream holding it there and the
     * same stroke failing every four seconds. All of the push goes sideways until the body fits.
     */
    private net.minecraft.util.math.Vec3d intoLane(PlayerEntity player) {
        if (dest.getY() != src.getY() || (dest.getX() == src.getX()) == (dest.getZ() == src.getZ())) return null;
        boolean alongX = dest.getX() != src.getX();
        net.minecraft.util.math.Vec3d p = player.getEntityPos();
        double x = dest.getX() + 0.5;
        double z = dest.getZ() + 0.5;
        if (Math.abs(alongX ? p.z - z : p.x - x) <= 0.2) return null;
        if (kaptainwutax.tungsten.helpers.PlayerFit.bodyFits(ctx.world(), alongX ? x : p.x, p.y,
                alongX ? p.z : z)) return null;
        return alongX ? new net.minecraft.util.math.Vec3d(p.x, p.y, z)
                : new net.minecraft.util.math.Vec3d(x, p.y, p.z);
    }

    @Override
    public MovementState updateState(MovementState state) {
        super.updateState(state);
        if (state.getStatus() != MovementStatus.RUNNING) {
            return state;
        }
        PlayerEntity player = ctx.player();

        // A level stroke tolerates vertical bobbing within the destination column.
        double dx = player.getEntityPos().x - (dest.getX() + 0.5);
        double dy = player.getEntityPos().y - dest.getY();
        double dz = player.getEntityPos().z - (dest.getZ() + 0.5);
        double distSq = dx * dx + dy * dy + dz * dz;
        // ⛔ ...UNLESS THE DESTINATION IS LAND (G99, 2026-09-16). The 0.6 tolerance is for a
        // body bobbing between two WATER cells. For the stroke out of the water it declared
        // arrival with the feet still in the water cell: the second 60-minute run stood fifteen
        // minutes at the lip of a pool, (93,107,-113) -> (92,107,-113), "st=SUCCESS feet=(93,
        // 107,-113) pos=93.08" then "keys=-", the water carried the body back to x=93.24, the
        // navigator re-planned the same one-cell stroke from the same cell, 106 chains dropped
        // for "body has not left ... for 121 ticks". A stroke onto land is done when the feet
        // are ON the land cell, and not before.
        boolean destIsLand = !MovementHelperB.isLiquid(ctx.world(), dest);
        // On land the feet in the cell is not enough while the box still hangs in the water
        // beside it (the current has the body again the tick the keys drop): the body must be
        // clear of the water, or at least at the cell's centre where the box no longer reaches
        // the water cell (G99c).
        BetterBlockPos feet = ctx.playerFeet();
        boolean landArrived = feet.equals(dest)
                && (!player.isTouchingWater() || dx * dx + dz * dz < 0.09);
        // Port baritone/.../movements/MovementTraverse.java:248-260: a horizontal step must enter
        // its destination before SUCCESS. In the empty tunnel, x=1.95646 is still in src1 but
        // within 0.6 of dest2's centre. The old radius consumed that stroke, then the next stroke
        // rewound to src1: 484 successes, 121 ticks with all keys off, zero displacement, drowning.
        // Port the destination-height entry from MovementAscend.java:170-171 as well. Keeping
        // the radius on vertical strokes completed -60->-59 while still at -59.5; the original
        // survival tunnel repeated that completed stroke until drowning. Only level strokes may
        // tolerate vertical bobbing. Rising and diving must enter the actual destination cell.
        // Land's existing full-body arrival check above remains stricter.
        boolean inDestColumn = feet.getX() == dest.getX() && feet.getZ() == dest.getZ();
        boolean levelStroke = dest.getY() == src.getY();
        boolean arrived = destIsLand ? landArrived
                : (feet.equals(dest) || (levelStroke && inDestColumn && distSq < 0.36));
        if (arrived) {
            return state.setStatus(MovementStatus.SUCCESS);
        }

        if (distSq < bestDistSq - 0.01) {
            bestDistSq = distSq;
            stuckTicks = 0;
        } else if (++stuckTicks > NO_PROGRESS_TICKS) {
            return state.setStatus(MovementStatus.FAILED);
        }

        // AIM WHERE YOU ARE SWIMMING — PITCH INCLUDED. In water the body moves in the LOOK
        // direction, so moveTowards keeping the land pitch (level/down) pins a bot at the water's
        // edge when it must climb OUT onto a bank: measured on a lake bench it swam across fine then
        // bobbed at the far edge for 30s+ with pitch ~63 (looking down), JUMP+forward pushing it
        // down into the wall. Aiming the FULL rotation at the destination centre makes swim-forward
        // carry it up and out (and dive actively when the dest is below). (2026-09-11)
        if (kaptainwutax.tungsten.TungstenConfig.get().swimAimsAtDestPitch) {
            Rotation cur = RotationHelper.playerRotations(player);
            net.minecraft.util.math.Vec3d head = RotationHelper.playerHead(player);
            net.minecraft.util.math.Vec3d centre = RotationHelper.getBlockPosCenter(dest);
            // ⛔ A LEVEL STROKE LOOKS LEVEL (G64, 2026-09-12). The centre of the destination CELL
            // is at the feet's height; from the head, a block and a half up, that is a look of
            // forty to sixty degrees DOWN for a stroke to the cell beside us -- and in water the
            // body goes where the eyes look. "Forward" pushed the bot down, the base class's JUMP
            // pushed it up, and it bobbed in place: the 20:14 recording spent its whole ten
            // minutes afloat at (1200,61,-253), MovementSwim (1200,61,-253)->(1201,61,-253)
            // "FAILED at step 0" every twelve seconds, forty ticks without approach each time,
            // the identical plan re-issued, a wooden pickaxe on the lake bed seven below.
            //
            // So the aim point is where the HEAD will be, not where the feet will be, for any
            // stroke that is not a dive: level or rising, look level at the destination column and
            // let JUMP do the rising. A dive keeps the cell centre -- looking down is the dive.
            double eyeLift = head.y - player.getEntityPos().y;
            net.minecraft.util.math.Vec3d aimAt = dest.getY() < src.getY()
                    ? centre
                    : new net.minecraft.util.math.Vec3d(centre.x, dest.getY() + eyeLift, centre.z);
            if (dest.getY() >= src.getY()) swimLevelAimTicks++;
            net.minecraft.util.math.Vec3d intoLane = intoLane(player);
            if (intoLane != null) aimAt = new net.minecraft.util.math.Vec3d(intoLane.x, head.y, intoLane.z);
            Rotation aim = RotationHelper.calcRotationFromVec3d(head, aimAt, cur);
            state.setTarget(new MovementState.MovementTarget(aim, false))
                 .setInput(Input.MOVE_FORWARD, true);
        } else {
            MovementHelperB.moveTowards(player, state, dest);
        }
        // Vertical inputs are applied by updateWaterInputs after this state update,
        // with clearance for the destination column and an explicit sinking stroke.
        return state;
    }
}
