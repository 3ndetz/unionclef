package adris.altoclef.tasks.movement;

import adris.altoclef.AltoClef;
import adris.altoclef.control.Nav;
import adris.altoclef.tasks.construction.DestroyBlockTask;
import adris.altoclef.tasksystem.Task;
import kaptainwutax.tungsten.helpers.PlayerFit;
import kaptainwutax.tungsten.path.movements.Input;
import kaptainwutax.tungsten.path.movements.MovementSwim;
import kaptainwutax.tungsten.task.FastNavigator;
import net.minecraft.entity.EntityPose;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.WorldView;

/** Reach breathable air through the ordinary movement graph, then replenish oxygen. */
public final class GetToAirTask extends Task {
    private long nextSearchTick;
    /** G100: how far up the column this dig-to-surface scan looks for the cap over the water. */
    private static final int DIG_UP_SCAN = 12;
    private DestroyBlockTask digUp;
    private BlockPos digTarget;
    /** Reuse an escape-cost quote for at most one second of game ticks. */
    private static final int AIR_BUDGET_RECHECK_TICKS = 20;
    private java.lang.ref.WeakReference<WorldView> budgetWorld = new java.lang.ref.WeakReference<>(null);
    private BlockPos budgetFeet;
    private boolean budgetGrounded;
    private long budgetTick;
    private double budgetAir;

    /**
     * Whether remaining oxygen must now be spent on reaching air. The ordinary
     * half-supply reserve still applies to cheap exits; a slower cap must begin
     * earlier. On the original saved tools, the isolated stone cap consumes188
     * mining ticks after this task starts with only148 air, losing4HP at25FPS.
     * Baritone Movement.java:124-127 floats in liquid and ToolSet.java:58-73
     * scopes tool costs to a calculation; its float rule alone cannot supply
     * this oxygen budget. Retain the movement inputs and price our actual exit.
     *
     * <p>Called on the client thread. The short cache bounds search work, not
     * rescue duration; its full20-tick refresh interval is reserved as oxygen.
     * It holds no strong world reference and invalidates on world/cell/support
     * changes or a backwards game clock. Unreachable exits start rescue early
     * rather than claiming a route is safe.
     */
    public boolean shouldStart(AltoClef mod) {
        var player = mod.getPlayer();
        var world = mod.getWorld();
        if (player == null || world == null || !player.isSubmergedInWater()) {
            budgetWorld.clear();
            budgetFeet = null;
            return false;
        }
        double ordinaryReserve = player.getMaxAir() / 2.0;
        if (player.getAir() < ordinaryReserve) return true;
        BlockPos feet = player.getBlockPos();
        long now = world.getTime();
        if (budgetWorld.get() != world || !feet.equals(budgetFeet)
                || budgetGrounded != player.isOnGround() || now < budgetTick
                || now - budgetTick >= AIR_BUDGET_RECHECK_TICKS) {
            BlockPos cap = cappedColumnDig(mod, world);
            double dig = cap == null ? Double.POSITIVE_INFINITY : digTicksHere(mod, world, cap);
            int steps = stepsToBreathable(mod, world);
            double swim = steps < 0 ? Double.POSITIVE_INFINITY : steps * MovementSwim.STEP_COST_TICKS;
            // Use the same dig-versus-swim costs as onTick, including vanilla
            // submerged/off-ground mining penalties. Never lower the old reserve.
            budgetAir = Math.min(player.getMaxAir(), Math.max(ordinaryReserve,
                    Math.ceil(Math.min(dig, swim)) + AIR_BUDGET_RECHECK_TICKS));
            budgetWorld = new java.lang.ref.WeakReference<>(world);
            budgetFeet = feet;
            budgetGrounded = player.isOnGround();
            budgetTick = now;
        }
        return player.getAir() < budgetAir;
    }

    @Override
    protected void onStart() {
        Nav.cancelAll();
        nextSearchTick = 0;
        digUp = null;
    }

    /** A standing body must fit and its eyes must be above any water in their cell. */
    private static boolean canBreatheAt(WorldView world, BlockPos pos, double eyeHeight) {
        if (!PlayerFit.bodyFits(world, pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5)) return false;
        if (!world.getFluidState(pos).isIn(FluidTags.WATER) && !PlayerFit.standable(world, pos)) return false;
        Vec3d eye = new Vec3d(pos.getX() + 0.5, pos.getY() + eyeHeight, pos.getZ() + 0.5);
        BlockPos eyeCell = BlockPos.ofFloored(eye);
        var fluid = world.getFluidState(eyeCell);
        return !fluid.isIn(FluidTags.WATER) || eye.y >= eyeCell.getY() + fluid.getHeight(world, eyeCell);
    }

    @Override
    protected Task onTick() {
        AltoClef mod = AltoClef.getInstance();
        if (!mod.getPlayer().isSubmergedInWater()) {
            // Keep the recovered air pocket until oxygen is full. The survival
            // chain's existing float input holds the head above the surface.
            if (FastNavigator.isActive()) FastNavigator.stop();
            releaseForward(mod);
            setDebugState("Replenishing air");
            return null;
        }
        var world = mod.getWorld();
        if (riseInOwnColumn(mod, world)) return null;
        releaseForward(mod);
        // Port baritone/behavior/PathingBehavior.java:196-224: keep a live
        // route to its goal until execution ends, rather than reprice it each
        // tick. In both retained dry-entry tunnel traces, ground bobbing makes
        // the cap quote alternate with the swim quote; stopping that swim to
        // dig repeatedly spends149 air before surfacing and loses2HP.
        // Only this task's condition route may continue. Its navigator still
        // owns dynamic path validation/failure; an ended route is priced again.
        if (FastNavigator.isNearestSearch(this)) {
            setDebugState("Following a reachable air pocket");
            return null;
        }
        // ⛔ WHEN THERE IS NO AIR TO SWIM TO, MAKE SOME (G100, 2026-09-18). The second 60-minute
        // run drowned at y=0 mining diamonds: submerged in a flooded pocket capped by stone, this
        // task searched for the nearest EXISTING breathable cell every 20 ticks, found none it
        // could reach, did nothing, and the bot drowned (a zombie finished it). A player breaks
        // straight up and surfaces. So: if the body's own column is capped by a breakable solid
        // before air, dig that cap -- the same move as the reach-a-block miner, aimed up -- and
        // the water then rises into the opened cell for the next swim-up. Only when the column is
        // NOT diggable to air (bedrock, or air is only sideways) does it fall back to the lateral
        // nearest-air search below.
        BlockPos cap = cappedColumnDig(mod, world);
        // ⛔ DIG ONLY IF IT IS QUICKER THAN SWIMMING (full56, 2026-09-29). With a cap over the head
        // this always dug, even with air two blocks to the side: 20 s on one stone block at
        // 463,35,-700 and the bot drowned. Under water and off the ground a block breaks 25 times
        // slower (vanilla: x5 submerged without Aqua Affinity, x5 not on ground), which is what the
        // plain mining estimate does not know. Compare the two and take the quicker.
        if (cap != null) {
            double digTicks = digTicksHere(mod, world, cap);
            int swimSteps = stepsToBreathable(mod, world);
            if (swimSteps >= 0 && swimSteps * MovementSwim.STEP_COST_TICKS < digTicks) {
                if (digUp != null) adris.altoclef.Debug.logMessage(String.format(
                        "GetToAir: swimming %d blocks rather than digging %.0f ticks", swimSteps, digTicks));
                cap = null;
                swimChosen++;
            }
        }
        if (cap != null) {
            if (digUp == null || !cap.equals(digTarget)) {
                digUp = new DestroyBlockTask(cap);
                digTarget = cap;
                // Logged (not just a debug-state string) so the dig-to-surface can actually be
                // measured -- a setDebugState line never reaches latest.log (G100).
                adris.altoclef.Debug.logMessage("GetToAir: digging up to air, cap at " + cap.toShortString());
            }
            if (FastNavigator.isActive()) FastNavigator.stop();
            setDebugState("Digging up to air at " + cap.toShortString());
            return digUp;
        }
        digUp = null; digTarget = null;
        long now = mod.getWorld().getTime();
        if (!FastNavigator.isActive() && now >= nextSearchTick) {
            double eyes = mod.getPlayer().getEyeHeight(EntityPose.STANDING);
            FastNavigator.startNearest(pos -> canBreatheAt(world, pos, eyes), null, this);
            // Rate-limit unsuccessful searches in a sealed or changing cavity.
            nextSearchTick = now + 20;
        }
        setDebugState("Finding a reachable air pocket");
        return null;
    }

    /**
     * The block to break to open the body's own column upward to air, or null if the column
     * already reaches air through water (swim up) or cannot be dug to air (break something else).
     *
     * <p>Scans up from the head: water cells are the way up and are passed through; the FIRST
     * non-water cell decides. If it is air/breathable the column is already open (null -- swim). If
     * it is a breakable solid it is the cap over the water and gets returned to dig. If it is
     * unbreakable (bedrock) the column is a dead end and this returns null so the lateral search
     * runs instead.
     */
    // Use MovementSwim's existing executor estimate for both reserve and selection.
    // The old8-tick quote chooses a16-step outlet over a237-tick stone cap;
    // the saved-pack fixture starts rescue at148 air and loses6HP at20.333FPS.
    // Baritone ActionCosts.java:26 prices water walking, not our swim executor.
    // Share our actual executor quote instead of inventing another speed constant.
    private static final int SWIM_SEARCH_STEPS = 16;
    public static volatile int swimChosen;

    /** Ticks to break {@code cap} from here, with vanilla's penalties for water and for not
     *  standing on the ground (PlayerEntity.getBlockBreakingSpeed). */
    private static double digTicksHere(AltoClef mod, WorldView world, BlockPos cap) {
        var p = mod.getPlayer();
        // Unlike a FastPlanner search, this direct client-thread quote has no
        // caller clearing the per-search tool memo. Price the current pack;
        // Baritone ToolSet.java:58-73 similarly owns a new cache per calculation.
        kaptainwutax.tungsten.path.movements.MovementHelperB.clearBestToolCache();
        double t = kaptainwutax.tungsten.path.movements.MovementHelperB.getRequiredMiningDurationTicks(
                world, p, cap.getX(), cap.getY(), cap.getZ(), world.getBlockState(cap), false);
        if (t >= 1_000_000) return t;
        // x5 submerged (Aqua Affinity would lift it; the bot does not wear it)
        if (p.isSubmergedIn(FluidTags.WATER)) t *= 5;
        if (!p.isOnGround()) t *= 5;
        return t;
    }

    /** Swim steps (through water and air, six directions) to the nearest cell the body can breathe
     *  in, or -1 if none within SWIM_SEARCH_STEPS. */
    private static int stepsToBreathable(AltoClef mod, WorldView world) {
        double eyes = mod.getPlayer().getEyeHeight(EntityPose.STANDING);
        BlockPos start = mod.getPlayer().getBlockPos();
        java.util.ArrayDeque<BlockPos> q = new java.util.ArrayDeque<>();
        java.util.Map<BlockPos, Integer> dist = new java.util.HashMap<>();
        q.add(start);
        dist.put(start, 0);
        while (!q.isEmpty()) {
            BlockPos c = q.poll();
            int d = dist.get(c);
            if (d > 0 && canBreatheAt(world, c, eyes)) return d;
            if (d >= SWIM_SEARCH_STEPS) continue;
            for (net.minecraft.util.math.Direction dir : net.minecraft.util.math.Direction.values()) {
                BlockPos n = c.offset(dir);
                if (dist.containsKey(n)) continue;
                if (!world.getBlockState(n).getCollisionShape(world, n).isEmpty()) continue;
                dist.put(n, d + 1);
                q.add(n);
            }
        }
        return -1;
    }

    private static BlockPos cappedColumnDig(AltoClef mod, WorldView world) {
        BlockPos head = BlockPos.ofFloored(mod.getPlayer().getEyePos());
        for (int i = 1; i <= DIG_UP_SCAN; i++) {
            BlockPos c = head.up(i);
            if (world.getFluidState(c).isIn(FluidTags.WATER)) continue;   // still water: keep rising
            var state = world.getBlockState(c);
            if (state.isAir()) return null;                              // open to air: just swim up
            // A solid cell over the water: dig it if it is breakable (finite, non-negative
            // hardness rules out bedrock), else the column is a dead end -- let the lateral
            // search run instead.
            float hardness = state.getHardness(world, c);
            return hardness >= 0 ? c : null;
        }
        return null;                                                      // all water for 12: swim up
    }

    /** How far up its own column the body looks for air to rise into. */
    private static final int RISE_SCAN = 3;
    /** Off the column's centre by more than this, the 0.6 wide box may still be under a neighbour. */
    private static final double COLUMN_SLACK = 0.15;
    private boolean pushingForward;

    /**
     * Air right above in the body's own column: get under it and float up. A route has nothing to say
     * here, it ends in the column the body is in: post78 (2026-12-27) drowned a tenth of a block below the
     * surface, its box half under the block beside the shaft, while the navigator answered "arrived"
     * once a second. JUMP in a liquid is baritone's Movement.java:124-127.
     */
    private boolean riseInOwnColumn(AltoClef mod, WorldView world) {
        var player = mod.getPlayer();
        double eyes = player.getEyeHeight(EntityPose.STANDING);
        BlockPos feet = player.getBlockPos();
        boolean air = false;
        for (int i = 0; i <= RISE_SCAN && !air; i++) {
            BlockPos c = feet.up(i);
            if (!world.getBlockState(c).getCollisionShape(world, c).isEmpty()) break;
            air = canBreatheAt(world, c, eyes);
        }
        if (!air) return false;
        if (FastNavigator.isActive()) FastNavigator.stop();
        mod.getInputControls().hold(Input.JUMP);
        double dx = feet.getX() + 0.5 - player.getX(), dz = feet.getZ() + 0.5 - player.getZ();
        if (Math.max(Math.abs(dx), Math.abs(dz)) > COLUMN_SLACK) {
            float yaw = (float) Math.toDegrees(-Math.atan2(dx, dz));
            kaptainwutax.tungsten.util.WindMouseRotation.INSTANCE.setTarget(yaw, 0);
            if (Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(player.getYaw() - yaw)) < 45) {
                mod.getInputControls().hold(Input.MOVE_FORWARD);
                pushingForward = true;
            } else {
                releaseForward(mod);
            }
        } else {
            releaseForward(mod);
        }
        setDebugState("Rising into the air above");
        return true;
    }

    private void releaseForward(AltoClef mod) {
        if (!pushingForward) return;
        pushingForward = false;
        mod.getInputControls().release(Input.MOVE_FORWARD);
    }

    @Override
    protected void onStop(Task interruptTask) {
        releaseForward(AltoClef.getInstance());
        AltoClef.getInstance().getInputControls().release(Input.JUMP);
        Nav.cancelAll();
    }

    @Override
    public boolean isFinished() {
        var player = AltoClef.getInstance().getPlayer();
        return player == null || (!player.isSubmergedInWater() && player.getAir() >= player.getMaxAir());
    }

    @Override
    protected boolean isEqual(Task other) {
        return other instanceof GetToAirTask;
    }

    @Override
    protected String toDebugString() {
        return "Reaching breathable air";
    }
}
