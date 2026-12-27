package kaptainwutax.tungsten.path.fast;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import kaptainwutax.tungsten.Debug;
import kaptainwutax.tungsten.TungstenConfig;
import kaptainwutax.tungsten.TungstenMod;
import kaptainwutax.tungsten.helpers.PlayerFit;
import kaptainwutax.tungsten.path.calculators.ActionCosts;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldView;

/**
 * A fast, honest block-space planner: baritone-class A* over cells, built so the
 * bot can START WALKING almost immediately while the physics engine keeps
 * working on the hard parts.
 *
 * WHY A NEW PLANNER. The existing block search generated neighbours by scanning
 * a blind radius-8 sphere (hundreds of candidates per expansion), never
 * accumulated a path cost (g(n) was a constant, so it was greedy best-first and
 * every move cost was dead), and judged passability by XZ area. That is slow AND
 * wrong; measured on the stand it dropped the client to 1-6 fps while searching.
 * This planner:
 *   - expands a FIXED move set (traverse, diagonal, ascend, descend, parkour),
 *     so an expansion is ~14 candidates instead of ~2000;
 *   - accumulates real g-cost with an admissible octile heuristic (the baritone
 *     coefficient 3.563, just under sprint speed, so A* stays optimal);
 *   - uses an array binary heap + an open-addressing long map: no per-edge
 *     allocation, O(1) membership, O(log n) decrease-key;
 *   - asks {@link PlayerFit} whether the body actually fits, so a plan is
 *     physically executable (no slab-capped 1.5-block passages);
 *   - is time-sliced and always returns the best chain it found, so movement can
 *     start on a partial plan.
 *
 * Moves that vanilla walking cannot execute (gap jumps) are flagged
 * {@code needsPhysics} on the resulting waypoint, so the caller can hand exactly
 * those segments to the physics engine instead of walking into them — that is
 * how parkour keeps working while the rest of the route runs at walker speed.
 */
public final class FastPlanner {

    /** Heuristic weight: baritone's 3.563, a hair under SPRINT_ONE_BLOCK_COST
     *  (3.564) so the estimate stays an underestimate and A* stays optimal. */
    private static final double HEURISTIC = 3.563;

    /**
     * WHICH PARTIAL TO WALK WHEN THE BUDGET RUNS OUT -- baritone's answer, ported (G44,
     * 2026-09-11; AStarPathFinder.java COEFFICIENTS / bestSoFar).
     *
     * <p>This planner used to hand back the path to the lowest-heuristic node it had POPPED. For a
     * goal ninety blocks straight down that node is a neighbour on the surface: every dig costs
     * ~23 ticks against a walk's 4.6, so A* opens a widening disc of surface cells and the dug
     * cells -- generated, never popped -- were invisible to the choice. Measured on the 14:00
     * recorded run at the diamond phase: "walking dead-ends (94.2 -> 94.0) -> physics owns the
     * rest", then "Ran out of nodes". Baritone judges every GENERATED node against seven
     * coefficients that discount the cost travelled ({@code h + cost / coef}) and walks the first
     * candidate, from the least greedy coefficient up, that lies at least {@link #MIN_DIST_PATH}
     * blocks from the start; the greedier coefficients are exactly what make a dug cell win. Then
     * it re-plans from there -- which is how it descends to diamond level in legs.
     */
    private static final double[] PARTIAL_COEFS = {1.5, 2, 2.5, 3, 4, 5, 10};
    private static final double MIN_DIST_PATH = 5;

    /** Per-search tracker of the best generated node for each coefficient (see above). */
    private static final class PartialTracker {
        final Node[] best = new Node[PARTIAL_COEFS.length];
        final double[] score = new double[PARTIAL_COEFS.length];
        void reset(Node start) {
            for (int i = 0; i < PARTIAL_COEFS.length; i++) {
                best[i] = start;
                score[i] = start.heuristic * HEURISTIC;
            }
        }
        void offer(Node n, double cost) {
            if (n.airless > 0) return;   // a leg may pass under water, not end there
            double h = n.heuristic * HEURISTIC;
            for (int i = 0; i < PARTIAL_COEFS.length; i++) {
                double s = h + cost / PARTIAL_COEFS[i];
                if (s < score[i]) { score[i] = s; best[i] = n; }
            }
        }
        Node pick(Node start) {
            for (int i = 0; i < PARTIAL_COEFS.length; i++) {
                Node n = best[i];
                if (n == null || n == start) continue;
                double dx = n.x - start.x, dy = n.y - start.y, dz = n.z - start.z;
                if (dx * dx + dy * dy + dz * dz >= MIN_DIST_PATH * MIN_DIST_PATH) return n;
            }
            return null;
        }
    }
    private static final ThreadLocal<PartialTracker> PARTIAL = ThreadLocal.withInitial(PartialTracker::new);
    /**
     * Where a bridge over lava comes ashore. A partial route is judged by progress alone, so over a
     * lava sea every leg ended on a block of its own bridge and the next one went on from there:
     * post58 and post60 (2026-12-27) laid 130 blocks due north along a coast 15 to 23 blocks to the
     * west, and ran out. Searching on for longer did not find it either: from the end of the bridge
     * every direction costs the same per block, so the search fills a disc that a second cannot
     * push out to twenty blocks. So the coast is looked up in the world, and the leg is aimed at it.
     */
    private static final class Landfall {
        /** How far to look, and how far above and below the feet. */
        private static final int RADIUS = 32, UP = 6, DOWN = 10;
        /** A block of bridge is worth this many blocks of progress. */
        private static final double DETOUR = 2.0;
        private static final int TRIES = 3;
        private static final double APART = 6;

        /** Does this leg stop on a block of its own with lava below? */
        static boolean stranded(WorldView w, Node tail) {
            return tail != null && tail.toPlace != null && !tail.toPlace.isEmpty()
                    && kaptainwutax.tungsten.path.RouteHazards.lavaBelow(w, tail.x, tail.y, tail.z,
                            new BlockPos.Mutable());
        }

        /**
         * Ground closer to the goal than the start is, cheapest way first. Always closer, so a leg
         * ashore can never be answered by a leg back.
         */
        static List<BlockPos> shores(WorldView w, BlockPos from, double fromH,
                                     java.util.function.ToDoubleFunction<BlockPos> toGoal) {
            record Shore(BlockPos cell, double score) {}
            List<Shore> found = new ArrayList<>();
            BlockPos.Mutable s = new BlockPos.Mutable();
            BlockPos.Mutable cell = new BlockPos.Mutable();
            for (int dx = -RADIUS; dx <= RADIUS; dx++) {
                for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                    double flat = Math.sqrt(dx * dx + dz * dz);
                    if (flat < MIN_DIST_PATH || flat > RADIUS) continue;
                    for (int dy = UP; dy >= -DOWN; dy--) {
                        cell.set(from.getX() + dx, from.getY() + dy, from.getZ() + dz);
                        if (!PlayerFit.standable(w, cell)) continue;
                        double h = toGoal.applyAsDouble(cell);
                        if (h >= fromH - 2 || !ground(w, cell, s)) continue;
                        found.add(new Shore(cell.toImmutable(), h + DETOUR * (flat + Math.abs(dy))));
                    }
                }
            }
            found.sort(java.util.Comparator.comparingDouble(Shore::score));
            List<BlockPos> out = new ArrayList<>();
            for (Shore shore : found) {
                if (out.stream().anyMatch(o -> o.isWithinDistance(shore.cell(), APART))) continue;
                out.add(shore.cell());
                if (out.size() == TRIES) break;
            }
            return out;
        }

        /**
         * Two blocks thick, which a bridge is not, and dry: lava has no shape, so standable is true
         * of the bed of the sea. post61 aimed all its tries at the bed and took the straight leg.
         */
        private static boolean ground(WorldView w, BlockPos feet, BlockPos.Mutable s) {
            for (int up = -1; up <= 1; up++) {
                if (kaptainwutax.tungsten.path.RouteHazards.hazardAt(w, feet.getX(), feet.getY() + up,
                        feet.getZ(), s)) return false;
            }
            for (int down = 1; down <= 2; down++) {
                s.set(feet.getX(), feet.getY() - down, feet.getZ());
                if (!w.getBlockState(s).isFullCube(w, s)) return false;
            }
            return true;
        }
    }
    /** Legs over lava that were aimed ashore, and those with no shore in reach. */
    /** Legs over lava that ended ashore instead of on their own bridge; and those that found no shore. */
    public static volatile int planLandfall, planNoLandfall;

    /** Partials chosen by the coefficient rule instead of the lowest popped heuristic. */
    public static volatile int planPartialByCoef;
    /** Steps that mine a wall and lay the floor under it at once. */
    public static volatile int planBridgeThroughWall;
    /** Searches that ran past the primary budget for want of a partial worth walking. */
    public static volatile int planExtended;
    /** Start snaps refused because the body was on the ground (G45). */
    public static volatile int planStartSnapRefusedOnGround;
    private static final double SQRT2 = Math.sqrt(2);

    /** Max drop we plan without physics help (fall damage stays survivable). */
    private static final int MAX_FALL = 3;
    /**
     * Max horizontal gap a parkour jump may cross, in blocks of AIR.
     *
     * Keep the physics search's extended range for nav_gaps with a run-up.
     */
    private static final int MAX_JUMP_GAP = 4;
    /**
     * How far below a lip to look for slime to land on. Ordinary drops are capped at
     * {@link #MAX_FALL} because they hurt; a slime landing does not, so the useful depth is
     * set by how high the bounce can throw you back, not by damage. The bounce course drops
     * EIGHT blocks, so the old fixed 6 put the slime out of sight and the move could not
     * fire once no matter what else was right.
     */
    private static final int MAX_SLIME_DROP = 12;
    /** Horizontal blocks a sprinting player covers per tick — carried through a bounce. */
    private static final double SPRINT_BLOCKS_PER_TICK = 0.28;
    /** Ticks of airtime a lossless bounce buys per sqrt(block) of drop (up plus down). */
    private static final double AIRTIME_TICKS_PER_SQRT_BLOCK = 10.0;
    /** Hard ceiling on bounce travel, so a deep pit cannot explode the branching factor. */
    private static final int MAX_SLIME_REACH = 8;
    /**
     * Share of the drop a slime bounce actually returns as height. The collision is lossless
     * in the code (Agent.java:832 flips velY) but vertical drag eats most of the climb back.
     * MEASURED on the stand with a tick-rate probe, dropping onto a pad from four heights:
     *
     * <pre>
     *   drop  4.0 -> rise 1.53  (0.38)
     *   drop  7.0 -> rise 3.07  (0.44)
     *   drop 10.0 -> rise 4.25  (0.43)
     *   drop 15.0 -> rise 8.78  (0.59)
     * </pre>
     *
     * Holding JUMP through the landing changes nothing — 3.07 either way — so there is no
     * "boosted bounce" to plan for; that idea was tested and is dead.
     *
     * <p>The value used is the IN-MOTION one, not the table above. Those drops start from a
     * standstill; entering the pad at a run the tick trace puts the apex at -55.4 from the
     * same 7-block drop, i.e. 4.6 blocks, about 0.66. Routes are planned for a bot that is
     * moving, so that is the number that belongs here — the standing figures are kept
     * because they are what killed the "boosted bounce" idea.
     */
    private static final double BOUNCE_HEIGHT_RETURN = 0.66;
    // Include fractional take-offs and landings. The difference between the
    // support surfaces, not their integer cell indices, decides reachability.
    private static final int STEP_SCAN_UP = (int) Math.ceil(PlayerFit.JUMP_HEIGHT);

    private static final int[][] CARDINALS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
    private static final int[][] DIAGONALS = {{1, 1}, {1, -1}, {-1, 1}, {-1, -1}};

    public static final class Waypoint {
        public final BlockPos pos;
        /** True when reaching this cell needs a real jump the walker cannot do
         *  reliably (gap crossing) — the caller should let physics run it. */
        public final boolean needsPhysics;
        /** Cells that must be mined (top-down) before this waypoint is walkable, or null.
         *  The receiving side already exists: PathFinder.truncateAtBreaks reads
         *  BlockNode.toBreak and PathExecutor.tickBreaking performs the mining — this
         *  planner simply had no way to ASK for it. */
        public final List<BlockPos> toBreak;
        /** Cells that must be PLACED before this waypoint is walkable, or null. The mirror of
         *  toBreak, and the receiving side already exists too: BlockNode.hasPlaces ->
         *  PathFinder.truncateAtBreaks -> PathExecutor's place queue. The planner simply had
         *  no way to ASK for a bridge, which is why a gap it could not JUMP was a dead end
         *  even with a stack of blocks in the bot's hand. */
        public final List<BlockPos> toPlace;

        Waypoint(BlockPos pos, boolean needsPhysics) {
            this(pos, needsPhysics, null);
        }

        Waypoint(BlockPos pos, boolean needsPhysics, List<BlockPos> toBreak) {
            this(pos, needsPhysics, toBreak, null);
        }

        Waypoint(BlockPos pos, boolean needsPhysics, List<BlockPos> toBreak,
                 List<BlockPos> toPlace) {
            this.pos = pos;
            this.needsPhysics = needsPhysics;
            this.toBreak = toBreak;
            this.toPlace = toPlace;
        }
    }

    public static final class Result {
        public final List<Waypoint> path;
        /** true when the plan actually reaches the goal cell. */
        public final boolean complete;
        public final int expanded;
        public final long millis;

        Result(List<Waypoint> path, boolean complete, int expanded, long millis) {
            this.path = path;
            this.complete = complete;
            this.expanded = expanded;
            this.millis = millis;
        }

        public boolean isEmpty() { return path.isEmpty(); }

        /**
         * The route as block-space nodes, i.e. in the form the PHYSICS search
         * consumes as guidance (PathFinder.find(..., blockPath)). This is the
         * point of the planner: tungsten computes the physical route ALONG a
         * good block route, instead of the walker sprinting the cells itself
         * (which is exactly the straight/diagonal movement baritone already
         * does) while the physics search re-derives its own guide with the slow
         * blind scan.
         */
        public java.util.List<kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode>
                toBlockNodes(kaptainwutax.tungsten.path.blockSpaceSearchAssist.Goal goal,
                             net.minecraft.entity.player.PlayerEntity player) {
            java.util.List<kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode> out =
                    new ArrayList<>(path.size());
            for (Waypoint w : path) {
                kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode bn =
                        new kaptainwutax.tungsten.path.blockSpaceSearchAssist.BlockNode(
                                w.pos.getX(), w.pos.getY(), w.pos.getZ(), goal, player);
                bn.toBreak = w.toBreak;   // consumed by PathFinder.truncateAtBreaks
                // ...AND THE BRIDGE PLAN WITH IT. This line was missing, so every bridge the
                // planner worked out was thrown away right here, at the seam: the executor
                // was never told to place anything and the route simply stopped at the gap.
                // truncateAtBreaks already handles hasPlaces() identically to hasBreaks().
                bn.toPlace = w.toPlace;
                out.add(bn);
            }
            return out;
        }

        /** Plain cell list for the block walker. */
        public List<BlockPos> positions() {
            List<BlockPos> out = new ArrayList<>(path.size());
            for (Waypoint w : path) out.add(w.pos);
            return out;
        }

        /** Index of the first waypoint that needs physics, or -1. */
        /**
         * MEASURED DEAD END — DO NOT RETRY WITHOUT A DIFFERENT PLAN. Skipping waypoints that
         * carry toPlace here (on the theory that "a placement is ours to build, not physics'
         * job") REGRESSED the courses that already worked: nav_wall2 went from PASS to FAIL
         * twice over, stuck 6.4 blocks out at the foot of its wall, and nav_bridge dropped
         * from 3 passes of 3 to 1 of 2. The reason is that the ledge courses pass BECAUSE the
         * cut happens: the hand-off is what routes the climb to PillarTask. Giving the block
         * planner its own route to the executor is still the right fix — it is just a bigger
         * job than a condition in this method.
         */
        public int firstPhysicsIndex() {
            for (int i = 0; i < path.size(); i++) if (path.get(i).needsPhysics) return i;
            return -1;
        }

        /**
         * Index of the LAST waypoint in the physics run that starts at {@code first} —
         * i.e. the far side of the whole physics-only segment.
         *
         * <p>Handing physics only the FIRST flagged waypoint is wrong whenever the segment
         * is more than one step, which is exactly the ladder case: the first flagged cell is
         * the ladder's base, level with the bot, so physics is asked to travel to where it
         * already stands and does nothing. The bot then sits at the foot of the ladder
         * forever. What physics must be given is the TOP of the climb.
         */
        public int physicsRunEnd(int first) {
            int i = first;
            while (i + 1 < path.size() && path.get(i + 1).needsPhysics) i++;
            return i;
        }
    }

    /**
     * Plan off the client thread and hand the cells to {@code onReady} when the
     * plan is worth walking. The chase calls this: a real terrain route costs
     * more than a tick's budget, and freezing the client to compute it would
     * cost exactly the fps this planner exists to save.
     */
    public static void planAsync(WorldView world, BlockPos start, BlockPos goal,
                                 long budgetMs, java.util.function.Consumer<Result> onReady) {
        Thread t = new Thread(() -> {
            try {
                Result r = plan(world, start, goal, budgetMs);
                if (!r.isEmpty() && r.path.size() >= 2) onReady.accept(r);
            } catch (Exception e) {
                Debug.logWarning("FastPlanner async failed: " + e.getMessage());
            }
        });
        t.setName("FastPlanner-async");
        t.setDaemon(true);
        t.start();
    }

    // ── search node ──────────────────────────────────────────────────────────
    private static final class Node {
        final int x, y, z;
        final double heuristic;
        double cost = Double.POSITIVE_INFINITY;   // g
        double combined = Double.POSITIVE_INFINITY; // f = g + h
        Node parent;
        boolean viaJump;
        List<BlockPos> toBreak;
        List<BlockPos> toPlace;
        /**
         * How many blocks this branch has placed on its way here, counting every ancestor.
         * Zero for the overwhelming majority of nodes, which is what makes
         * {@link #branchPlaced} free on routes that build nothing: the walk up the parent
         * chain stops the moment it meets a node that has placed nothing.
         */
        int placedDepth;
        /** Explicit removals inherited by this branch, like placedDepth. */
        int brokenDepth;
        /** Ticks since the head was last out of the water on the way here (see {@link #AIR_TICKS}). */
        double airless;
        int heapPosition = -1;

        Node(int x, int y, int z, double heuristic) {
            this.x = x; this.y = y; this.z = z; this.heuristic = heuristic;
        }
        boolean isOpen() { return heapPosition != -1; }
    }

    /**
     * How many blocks the bot may promise to place on ONE route. A bridge used to be capped
     * at a single block by a bug (see {@link #branchPlaced}); with that gone, nothing stopped
     * the search from planning a hundred-block causeway across a void with an empty pocket,
     * which is a plan that cannot be walked. Set from the client thread before each search —
     * reading the inventory off the planning thread is not safe.
     */
    /**
     * WHAT THE LAST PLAN DID. FastNavigator refuses every result it gets -- navRes read
     * 123/0/0/0/0 on a real run: a path shorter than two cells 123 times and NOT ONE
     * accepted route, so the primary navigator never commits at all. A* starts with
     * best = startNode, so a one-cell path means nothing ever improved on the start. These
     * separate 'expanded thousands and found nothing' from 'never expanded'.
     */
    public static volatile int planCalls, planLastExpanded, planLastMs, planLastSize, planZeroExpand, planExpand0, planExpand1, planStartRescued, planStartSnapped, planStartNoSupport, planStartSupportedNoKids, planStartIsGoal, planAtGoalExact, planAtGoalYTol;
    /**
     * WHO asked for a route into the cell the bot already occupies, BY COUNT.
     *
     * <p>This was a last-wins string and it named a cell -- "block(1480,60,30)" -- which cannot
     * say whether 61 of 98 such plans are one task asking sixty times or sixty tasks asking once.
     * Those want opposite fixes, and TODOS has carried "put a counter on the goal source" as the
     * next move since 2026-08-26. A bounded tally of "TaskName@goal" is that counter.
     */
    private static final java.util.Map<String, Integer> AT_GOAL_WHO =
            java.util.Collections.synchronizedMap(new java.util.LinkedHashMap<>());

    /** The tally, most frequent first, as "who xN who xN". */
    public static String planAtGoalDump() {
        synchronized (AT_GOAL_WHO) {
            return AT_GOAL_WHO.entrySet().stream()
                    .sorted((a, b) -> b.getValue() - a.getValue())
                    .limit(5)
                    .map(e -> e.getKey() + "x" + e.getValue())
                    .reduce((a, b) -> a + " " + b).orElse("-");
        }
    }

    /** Cleared with the other per-run counters. */
    public static void clearAtGoalWho() {
        synchronized (AT_GOAL_WHO) { AT_GOAL_WHO.clear(); }
    }

    /**
     * The world this thread's search is reading, so {@link #relax} can refuse a hazardous
     * destination without every generator having to pass it down. Set for the duration of one
     * {@link #plan} call, exactly like the state memo beside it; null outside a search, and the
     * hazard gate is simply inert then.
     */
    private static final ThreadLocal<WorldView> SEARCH_WORLD = new ThreadLocal<>();

    /** Count the same permitted stacks as the queued placement movements. */
    public static int countPlaceable(net.minecraft.entity.player.PlayerEntity player) {
        return kaptainwutax.tungsten.helpers.BlockPlaceHelper.scaffoldCount(player);
    }

    // DIAGNOSTICS DO NOT BELONG IN THE INNER LOOP. Each of these used to be a
    // Debug.logMessage at the point of emission, i.e. a chat message per candidate move:
    // measured 16568 pillar lines and 7024 bridge lines in ONE run. That is the search's
    // own budget being spent on talking about itself — the very "164 nodes in 204 ms" that
    // made every hard course return a truncated plan. Counted here, printed once per search.
    private static int cntBridge, cntPillar, cntSlimeDrop, cntClimb, cntSpecial, cntBreak, cntHazard;

    private FastPlanner() {}

    // ── public entry ─────────────────────────────────────────────────────────

    /** Immutable player inputs for one calculation; capture before starting a worker.
     * Like baritone/pathing/movement/CalculationContext.java:97-108, player-derived
     * inputs belong to the request, not to live entity getters in the search loop.
     * World and mining-tool snapshots remain separate thread-safety work (C4.1).
     */
    public record StartState(boolean onGround, boolean touchingWater, boolean climbing,
                             net.minecraft.util.math.Vec3d position,
                             net.minecraft.util.math.Box boundingBox, int placeable, int airSpent) {}

    /** Capture on the client thread, including callers entering from a gateway or PathFinder.
     * FastNavigator captures explicitly before dispatch, so its worker never waits for a tick.
     */
    public static StartState captureStartState() {
        var client = TungstenMod.mc;
        if (client == null) return new StartState(false, false, false,
                net.minecraft.util.math.Vec3d.ZERO, null, 0, 0);
        if (!client.isOnThread()) {
            try {
                return client.submit(FastPlanner::captureStartState).get();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new java.util.concurrent.CancellationException("Player snapshot interrupted");
            } catch (java.util.concurrent.ExecutionException e) {
                throw new IllegalStateException("Player snapshot failed", e.getCause());
            }
        }
        var player = client.player;
        if (player == null) return new StartState(false, false, false,
                net.minecraft.util.math.Vec3d.ZERO, null, 0, 0);
        // isClimbing reads the entity's cached BlockState. Off-thread it can become null
        // between the cache update and use (retained Flee audit, 2026-10-02).
        return new StartState(player.isOnGround(), player.isTouchingWater(), player.isClimbing(),
                player.getEntityPos(), player.getBoundingBox(), countPlaceable(player),
                player.getMaxAir() - player.getAir());
    }

    /**
     * Plan from {@code start} to {@code goal} within a wall-clock budget.
     * Always returns a Result; when the goal is not reached the path is the
     * chain to the node that got closest (so movement can still begin).
     */
    /**
     * Baritone's {@code GoalGetToBlock} predicate: is a body whose FEET are in {@code (fx,fy,fz)}
     * next to {@code block} -- on top, beside it at foot/head level, or right under it?
     * The overlapping cells also support non-colliding interaction targets. A cell
     * diagonally above the block is not adjacent: its floor can hide the target.
     *
     * <p>This is the goal test a MINING approach needs (docs/BARITONE-GAPS.md G25): the block is
     * solid, so no route can end IN it, and a search that can only complete on the exact cell
     * never completes -- which is how the 2026-09-11 playthrough spent two minutes asking for a
     * route into the surface cell the bot already stood on, five blocks above the stone it wanted.
     * With this test the search completes on a neighbour, and breakDown / breakThrough /
     * breakStair can DIG to that neighbour. Shared with altoclef's {@code AltoGoal.Adjacent} so
     * arrival and completion cannot drift apart.
     */
    public static boolean adjacentToBlock(int fx, int fy, int fz, BlockPos block) {
        int dx = fx - block.getX(), dy = fy - block.getY(), dz = fz - block.getZ();
        // Match Baritone GoalGetToBlock: the player's feet and head occupy two
        // vertical cells. Do not extend horizontal neighbours to dy=1; that made
        // a player above a buried container "arrive" behind its own solid floor.
        return Math.abs(dx) + Math.abs(dy < 0 ? dy + 1 : dy) + Math.abs(dz) <= 1;
    }

    public static boolean adjacentToBlock(BlockPos feet, BlockPos block) {
        return adjacentToBlock(feet.getX(), feet.getY(), feet.getZ(), block);
    }

    /** Eye-to-centre distance a reach goal accepts. Under the 4.5 block reach, with room for the
     *  body to be anywhere in its cell -- and enough that a log five up a trunk (centre +5.5,
     *  eye +1.62: 3.9) is taken from the ground, the way a player takes it. */
    private static final double REACH_GOAL_DIST = 4.0;

    /**
     * The REACH goal test: the block can be STRUCK from a body whose feet are in this cell --
     * either the cell is adjacent to the block ({@link #adjacentToBlock}), or the eye is within
     * {@link #REACH_GOAL_DIST} of the block's centre with an unobstructed line to it.
     *
     * <p>Adjacency alone is too strict for anything TALL: a log four blocks up a trunk is mined
     * from the ground in vanilla, and the first @gamer run on this goal test stood under a
     * spruce for 150 s because the planner had no way to become "adjacent" to a log at +5 with
     * no blocks to pillar (2026-09-11). The miner's own arrival test (LookHelper.getReach) is
     * reach + line of sight, so the planner completes on the same thing.
     */
    public static boolean reachGoalSatisfied(WorldView world, int fx, int fy, int fz, BlockPos block) {
        if (adjacentToBlock(fx, fy, fz, block)) return true;
        double ex = fx + 0.5, ey = fy + 1.62, ez = fz + 0.5;
        double cx = block.getX() + 0.5, cy = block.getY() + 0.5, cz = block.getZ() + 0.5;
        double dx = cx - ex, dy = cy - ey, dz = cz - ez;
        if (dx * dx + dy * dy + dz * dz > REACH_GOAL_DIST * REACH_GOAL_DIST) return false;
        net.minecraft.entity.player.PlayerEntity p = TungstenMod.mc == null ? null : TungstenMod.mc.player;
        if (p == null) return false;
        try {
            net.minecraft.util.hit.BlockHitResult hit = world.raycast(new net.minecraft.world.RaycastContext(
                    new net.minecraft.util.math.Vec3d(ex, ey, ez), new net.minecraft.util.math.Vec3d(cx, cy, cz),
                    net.minecraft.world.RaycastContext.ShapeType.COLLIDER,
                    net.minecraft.world.RaycastContext.FluidHandling.NONE, p));
            return hit != null && hit.getType() == net.minecraft.util.hit.HitResult.Type.BLOCK
                    && hit.getBlockPos().equals(block);
        } catch (Throwable t) {
            return false;
        }
    }

    public static Result plan(WorldView world, BlockPos start, BlockPos goal, long budgetMs) {
        return plan(world, start, goal, budgetMs, null);
    }

    /**
     * @param reachBlock when non-null the search completes on any cell ADJACENT to this block
     *                   ({@link #adjacentToBlock}) instead of on {@code goal} itself -- pass the
     *                   block as {@code goal} too, so the heuristic pulls toward it.
     */
    public static Result plan(WorldView world, BlockPos start, BlockPos goal, long budgetMs,
                              BlockPos reachBlock) {
        return plan(world, start, goal, budgetMs, reachBlock, false);
    }

    /**
     * @param exactGoal G55: complete only IN {@code goal} (baritone's GoalBlock). Without it the
     *                  search also completes one block above or below the goal's height -- right
     *                  for "go over there", wrong for a solid cell that has to be dug into: on the
     *                  17:56 recording the bot stood on the sand above a buried chest, the loot
     *                  action asked to stand IN that sand cell, and the tolerance answered "already
     *                  there" with a one-cell plan for the rest of the run.
     */
    public static Result plan(WorldView world, BlockPos start, BlockPos goal, long budgetMs,
                              BlockPos reachBlock, boolean exactGoal) {
        return plan(world, start, goal, budgetMs, reachBlock, exactGoal, captureStartState());
    }

    /** Plan using player inputs already captured on the client thread. */
    public static Result plan(WorldView world, BlockPos start, BlockPos goal, long budgetMs,
                              BlockPos reachBlock, boolean exactGoal, StartState startState) {
        return plan(world, start, goal, budgetMs, budgetMs, reachBlock, exactGoal, startState);
    }

    /**
     * With baritone's second timeout: the search runs on to {@code failureMs} while it has no partial
     * worth walking (AStarPathFinder.java:71-88). For searches off the client thread only.
     */
    public static Result plan(WorldView world, BlockPos start, BlockPos goal, long budgetMs, long failureMs,
                              BlockPos reachBlock, boolean exactGoal, StartState startState) {
        return planInternal(world, start, goal, budgetMs, failureMs, reachBlock, exactGoal, null,
                java.util.Objects.requireNonNull(startState, "startState"), false);
    }

    /** Find the cheapest reachable cell satisfying a condition, using the ordinary move graph.
     * No point heuristic is valid for an arbitrary condition, so this is a bounded Dijkstra search.
     * Callers must require complete=true; a partial result does not establish a satisfying cell.
     */
    public static Result planToCondition(WorldView world, BlockPos start,
                                         java.util.function.Predicate<BlockPos> condition, long budgetMs) {
        return planToCondition(world, start, condition, null, budgetMs, captureStartState());
    }

    /** Remaining-cost estimate for a condition search, in blocks (what octile returns for a point). */
    @FunctionalInterface
    public interface CellHeuristic {
        double h(int x, int y, int z);
    }

    private static final ThreadLocal<CellHeuristic> CELL_HEURISTIC = new ThreadLocal<>();

    /**
     * A condition search WITH a heuristic -- baritone's GoalRunAway (GoalRunAway.java: heuristic grows
     * with distance from the danger). The heuristic guides the search toward the region and, when
     * the budget runs out first, makes the partial pick a cell that got CLOSER to it, which a plain
     * Dijkstra cannot: its only heuristic is zero, so every partial is the start itself.
     */
    public static Result planToCondition(WorldView world, BlockPos start,
                                         java.util.function.Predicate<BlockPos> condition,
                                         CellHeuristic heuristic, long budgetMs) {
        return planToCondition(world, start, condition, heuristic, budgetMs, captureStartState());
    }

    /** Condition search using player inputs already captured on the client thread. */
    public static Result planToCondition(WorldView world, BlockPos start,
                                         java.util.function.Predicate<BlockPos> condition,
                                         CellHeuristic heuristic, long budgetMs, StartState startState) {
        return planToCondition(world, start, condition, heuristic, budgetMs, budgetMs, startState);
    }

    /** With a failure timeout, as in {@link #plan(WorldView, BlockPos, BlockPos, long, long, BlockPos, boolean, StartState)}. */
    public static Result planToCondition(WorldView world, BlockPos start,
                                         java.util.function.Predicate<BlockPos> condition,
                                         CellHeuristic heuristic, long budgetMs, long failureMs,
                                         StartState startState) {
        java.util.Objects.requireNonNull(condition, "condition");
        java.util.Objects.requireNonNull(startState, "startState");
        CELL_HEURISTIC.set(heuristic);
        try {
            return planInternal(world, start, null, budgetMs, failureMs, null, false, condition, startState, false);
        } finally {
            CELL_HEURISTIC.remove();
        }
    }

    private static Result planInternal(WorldView world, BlockPos start, BlockPos goal, long budgetMs, long failureMs,
                                       BlockPos reachBlock, boolean exactGoal,
                                       java.util.function.Predicate<BlockPos> condition,
                                       StartState startState, boolean toShore) {
        long t0 = System.currentTimeMillis();
        // Port request ownership from baritone/pathing/movement/CalculationContext.java:97-106:
        // hasThrowaway belongs to one calculation. A client-captured count is not private when
        // copied into a static: six controlled loaded-planner overlaps let a zero-block request
        // plan a bridge using another request's eight blocks, while both sequential controls
        // were correct. Pass this immutable count through the generators; never publish it
        // to another search. World, tool and protection-hook snapshots remain separate C4.1 work.
        final int placeBudget = startState.placeable();
        // PLAN FROM A CELL THAT ACTUALLY HAS A FLOOR.
        // 57 of 95 plans died with the START node expanded and childless, because
        // supportTop said NaN there. Faking support was tried and REJECTED (nav_water
        // 13/14, twice) -- NaN means the bot is not standing, and swimming is one way to
        // not be standing. So do not invent a floor: move the start onto the cell that
        // HAS one, which is where the body is about to land anyway. Same idea as
        // BlockSpacePathFinder.snapToSupport, and it leaves water and ladders alone
        // because those are unstandable on purpose and own a separate generator.
        // ⛔ A BODY ON THE GROUND IS SUPPORTED WHERE IT STANDS (G45, 2026-09-11). The snap exists
        // for a body in the AIR, about to land; applied to a body standing on the rim of a hole it
        // walked the start three cells DOWN the hole -- onto the very drop the route was for --
        // and the planner answered "start is goal" 434 times in three minutes while the bot stood
        // on the edge above it (round-4 playthrough, GetToDropTask@block(-322,71,-542),
        // navRes=434 short). On the ground the feet cell is the start; the expansion already
        // trusts the player's own level there (startCellTrustsThePlayer) and steps off the edge
        // as a planned fall.
        boolean airborne = !startState.onGround();
        if (TungstenConfig.get().planSnapsStartToSupport
                && (airborne || !TungstenConfig.get().startSnapOnlyAirborne)) {
            BlockPos snapped = snapStartToSupport(world, start, startState);
            if (snapped != null && !snapped.equals(start)) {
                planStartSnapped++;
                start = snapped;
            }
        } else if (TungstenConfig.get().planSnapsStartToSupport) {
            planStartSnapRefusedOnGround++;
        }
        // G53: ON DRY GROUND THE BODY'S OWN LEVEL IS ITS SUPPORT. startCellTrustsThePlayer stays
        // off because it also trusted swimming starts; a body that is on the ground, not in
        // water and not on a ladder, is standing on something whatever supportTop makes of the
        // cell under its centre (tree_drop, round 14: the start moved to the supporting cell
        // and the search still died childless, noSup=653 of 657 plans).
        boolean onGroundStart = TungstenConfig.get().startOnGroundTrustsThePlayer
                && startState.onGround() && !startState.touchingWater() && !startState.climbing();
        NodeMap map = new NodeMap();
        // A leg ashore is nearly all bridge. Priced as walking, the distance left says too little and
        // the search spreads over the sea: 9000 nodes in 250 ms did not cross twenty blocks of it.
        if (toShore) map.weight = bridgeBlockCost();
        // A condition search with no heuristic is the one for air itself (GetToAirTask); it takes what
        // there is. The others are ordinary routes to a region. They were let off as well, and the way
        // back to a portal ("within 5 blocks of") dived 33 to 44 strokes from the only air pocket of a
        // flooded cave, was turned round for air after eight, and dived again for ten minutes
        // (post77, 2026-12-27).
        if (condition == null || CELL_HEURISTIC.get() != null) map.airLimit = AIR_TICKS;
        Heap open = new Heap();

        Node startNode = map.get(start.getX(), start.getY(), start.getZ(), goal);
        startNode.cost = 0;
        startNode.combined = startNode.heuristic;
        startNode.airless = headUnderWater(world, start.getX(), start.getY(), start.getZ(), new BlockPos.Mutable())
                ? Math.max(1, startState.airSpent()) : 0;
        open.insert(startNode);

        Node best = startNode;
        double bestScore = startNode.heuristic;
        int expanded = 0;
        boolean complete = false;
        Node goalNode = null;
        boolean extended = false;
        PartialTracker partial = PARTIAL.get();
        partial.reset(startNode);

        cntBridge = cntPillar = cntSlimeDrop = cntClimb = cntSpecial = cntBreak = cntHazard = 0;
        SEARCH_WORLD.set(world);
        STATE_CACHE.get().clear();   // the world changes between plans — never reuse
        kaptainwutax.tungsten.path.movements.MovementHelperB.clearBestToolCache();   // G8: inventory changes between plans too
        // Memoise the geometry reads for the duration of this search (see PlayerFit).
        kaptainwutax.tungsten.helpers.PlayerFit.beginCachedRead();
        try {
        BlockPos.Mutable scratch = new BlockPos.Mutable();

        while (!open.isEmpty()) {
            if ((expanded & 0x3F) == 0) {
                // AStarPathFinder.java:85: past the primary timeout only a search that has a partial
                // MIN_DIST_PATH away stops; one still "failing" goes on to the failure timeout. At a
                // chasm rim over the nether sea (119,78,503) 250 ms never got five blocks out: every
                // plan was a one-block stub and the bot stood there for 24 minutes (post19, 2026-12-24).
                long spent = System.currentTimeMillis() - t0;
                if (spent > budgetMs && (spent > failureMs || partial.pick(startNode) != null)) break;
                if (spent > budgetMs && !extended) {
                    extended = true;
                    planExtended++;
                }
            }

            Node current = open.removeLowest();
            expanded++;

            // A REACH GOAL COMPLETES ON A NEIGHBOUR OF THE BLOCK, never on the block (G25).
            boolean atGoal = condition != null
                    ? condition.test(new BlockPos(current.x, current.y, current.z))
                    : reachBlock != null
                    ? reachGoalSatisfied(world, current.x, current.y, current.z, reachBlock)
                    : (current.x == goal.getX() && current.z == goal.getZ()
                        && (current.y == goal.getY()
                            || (!exactGoal && Math.abs(current.y - goal.getY()) <= 1)));
            if (atGoal) {
                // THE START IS ALREADY THE GOAL. Then the search 'completes' on its first
                // iteration with a ONE-cell path, which FastNavigator refuses as short --
                // and that refusal is CORRECT. e1=50 with noSup=0 and supNoKids=0 leaves
                // only this branch, so the plans are being requested for a cell the bot is
                // already standing in. The defect is upstream: an arrival nobody notices.
                if (expanded == 1) {
                    planStartIsGoal++;
                    // EXACT CELL, OR ONLY WITHIN THE +/-1 Y TOLERANCE? The test above accepts
                    // a one-block height difference, while AltoGoal.block demands the bot
                    // OCCUPY the cell. If the matches are tolerance-only, the two layers
                    // disagree about arrival: the planner says 'already there' and hands back
                    // a one-cell path, the task never sees arrival and asks again -- forever.
                    // Measure which it is before acting on that story.
                    if (goal == null || current.y == goal.getY()) planAtGoalExact++; else planAtGoalYTol++;
                    // NAME THE ORDERER. The altoclef drive already traces the goal it hands
                    // down, so record it here rather than guessing which task asks for a
                    // route to the cell the bot occupies.
                    String who = kaptainwutax.tungsten.combat.CombatTrace.hostOwner + "@"
                            + kaptainwutax.tungsten.combat.CombatTrace.hostGoal;
                    synchronized (AT_GOAL_WHO) {
                        if (AT_GOAL_WHO.size() < 16 || AT_GOAL_WHO.containsKey(who)) {
                            AT_GOAL_WHO.merge(who, 1, Integer::sum);
                        }
                    }
                }
                goalNode = current;
                complete = true;
                break;
            }
            if (current.heuristic < bestScore && current.airless == 0) {
                bestScore = current.heuristic;
                best = current;
            }

            scratch.set(current.x, current.y, current.z);
            double support = PlayerFit.supportTop(world, scratch);
            // THE OTHER HALF OF branchPlaced, and without it the bridge was still capped at
            // one plank — just somewhere else. placeAcross would happily lay a plank and step
            // onto it, and then THIS line threw the node away the moment it was popped,
            // because the world has no floor there: the plank exists only in the plan. The
            // search closed its whole open list in 202 nodes and returned a stump. A placed
            // block is a full cube, so the surface we are standing on is the top of the cell
            // below, i.e. exactly our own feet height.
            if (Double.isNaN(support)
                    && branchPlaced(current, current.x, current.y - 1, current.z)) {
                support = current.y;
            }
            // THE START CELL IS WHERE THE BOT IS STANDING -- DO NOT REFUSE TO PLAN FROM IT.
            // supportTop is a world query, and when it disagrees with physics the node is
            // skipped with `continue`, producing NO successors at all. Since best starts as
            // startNode that yields a ONE-cell path, FastNavigator refuses it as short, and
            // the queue gets a collapsed route. Measured: plan=95/.../zero57(e0=0,e1=57) --
            // the budget never fired (e0=0) and 57 of 95 plans died with the START node
            // expanded and childless. The bot is physically supported there by definition,
            // so take its own level, exactly as the branchPlaced rescue above does.
            if (Double.isNaN(support) && current == startNode
                    && (TungstenConfig.get().startCellTrustsThePlayer || onGroundStart)) {
                planStartRescued++;
                support = current.y;
            }
            if (Double.isNaN(support)) {
                // NO FLOOR IS NOT THE SAME AS NO MOVE. Water and ladder cells are
                // supportless BY DEFINITION, and special() is precisely the generator that
                // does not need a floor. Dropping them here is what made every swim and
                // every ladder route unplannable: special() emitted the node, and this line
                // deleted it the moment it was popped, so it never expanded even once.
                // Only the floor-based generators (step, diagonal) actually need `support`.
                // TREATING THE SURFACE FLOAT AS SWIMMABLE MADE IT WORSE — BOTH HALVES,
                // MEASURED, DO NOT RETRY. A player at the top of a pool has its FEET CELL IN
                // AIR with the water one below, so this test says no, the node is dropped, and
                // the search returns a one-node plan from the middle of a pool ("1 nodes, 1 wp,
                // partial, 0 ms" with the water counter at zero, one run in three, 8.2 short).
                // That diagnosis is correct. The fix is not: accepting water-one-below here
                // took nav_water to 8.5 / 8.5 FAIL, and additionally pricing a cell above water
                // as a swim took it to 4 FAILS of 4 (13.5 / 8.5 / 9.5 / 8.5), against 2 passes
                // of 3 with neither. Expanding those nodes replaces a clean climb-onto-the-bank
                // route with surface floating, which is what the walker is worst at. The real
                // fix is NOT "write a swimming executor" — one already exists and is live:
                // path/specialMoves/SwimmingMove (plus Diving/EnterWaterAndSwim/ExitWater),
                // called from Node.java:163 in PHYSICS move generation, which simulates the
                // real body. What is missing is a route that swims AND builds, since physics
                // has no place/break move at all. See the capability table in
                // docs/NAVIGATION.md. The course passes today by walking round the rim, and
                // that is the honest state of it.
                if (isWater(world, current.x, current.y, current.z, scratch)
                        || isLadder(world, current.x, current.y, current.z, scratch)
                        || ladderTop(world, current.x, current.y, current.z, scratch)) {
                    // Water and ladders are unstandable ON PURPOSE and own a separate move
                    // generator. The start rescue below must never reach them: putting it
                    // ahead of this branch sent a swimming start through ground expansion
                    // and cost nav_water, 14/14 -> 13/14. The gate caught it.
                    special(world, current, goal, map, open, scratch);
                    // Afloat with the head out, the bank may still be cut down to a step. Without it a
                    // flooded shaft with its lip two above the water had no way out but the way under
                    // it (post77, 2026-12-27).
                    if (isWater(world, current.x, current.y, current.z, scratch)
                            && !isWater(world, current.x, current.y + 1, current.z, scratch)) {
                        for (int[] d : CARDINALS) {
                            breakStair(world, current, d[0], d[1], 1, goal, map, open, scratch);
                            breakThrough(world, current, d[0], d[1], goal, map, open, scratch);
                        }
                    }
                    continue;
                }
                // THE START CELL IS WHERE THE BOT IS STANDING -- DO NOT REFUSE TO PLAN FROM IT.
                // supportTop is a world query, and when it disagrees with physics this
                // `continue` skips the node with NO successors at all. Since best starts as
                // startNode that yields a ONE-cell path, FastNavigator refuses it as short
                // and the queue gets a collapsed route. Measured:
                // plan=95/8448/253ms/sz39/zero57(e0=0,e1=57) -- the budget never fired
                // (e0=0) and 57 of 95 plans died with the START node expanded and childless.
                // On dry land the bot is supported there by definition, so take its own
                // level, exactly as the branchPlaced rescue above does.
                if (expanded == 1) planStartNoSupport++;
                if (current == startNode && (TungstenConfig.get().startCellTrustsThePlayer || onGroundStart)) {
                    planStartRescued++;
                    support = current.y;
                } else {
                    if (current == startNode) noteChildlessStart(world, start, startState, scratch);
                    continue;   // genuinely unstandable
                }
            }

            // WHY IS A START CHILDLESS? e1 counts a start node that produced nothing, and
            // that has TWO causes, not one: no support at all (the case planSnapsStartToSupport
            // addresses) or support present and expand() still generating no successors.
            // e1=134 against snap=5 says my fix targets the smaller half; measure the split
            // before touching it again.
            int beforeKids = open.count();
            expand(world, current, support, goal, map, open, scratch, placeBudget);
            if (expanded == 1 && open.count() == beforeKids) planStartSupportedNoKids++;
        }
        } finally {
            kaptainwutax.tungsten.helpers.PlayerFit.endCachedRead();
            SEARCH_WORLD.remove();
        }

        Node tail;
        if (complete && goalNode != null) {
            tail = goalNode;
        } else if (TungstenConfig.get().planPartialLikeBaritone) {
            Node byCoef = partial.pick(startNode);
            if (byCoef != null && byCoef != best) planPartialByCoef++;
            tail = byCoef != null ? byCoef : best;
            if (!toShore && Landfall.stranded(world, tail)) {
                Result ashore = planAshore(world, start, startNode.heuristic, goal, map, budgetMs, startState);
                if (ashore != null) { planLandfall++; return ashore; }
                planNoLandfall++;
            }
        } else {
            tail = best;
        }
        List<Waypoint> path = new ArrayList<>();
        for (Node n = tail; n != null; n = n.parent) {
            path.add(new Waypoint(new BlockPos(n.x, n.y, n.z), n.viaJump, n.toBreak, n.toPlace));
        }
        Collections.reverse(path);
        long ms = System.currentTimeMillis() - t0;
        if (kaptainwutax.tungsten.TungstenConfig.get().verboseDebugLogging) {
            Debug.logMessage(String.format(
                    "FastPlanner: %d nodes, %d wp, %s, %d ms (bridge=%d pillar=%d slime=%d climb=%d spec=%d brk=%d haz=%d)",
                    expanded, path.size(), complete ? "complete" : "partial", ms,
                    cntBridge, cntPillar, cntSlimeDrop, cntClimb, cntSpecial, cntBreak, cntHazard));
        }
        planCalls++;
        planLastExpanded = expanded;
        planLastMs = (int) ms;
        planLastSize = path.size();
        // SPLIT THE TWO WAYS A PLAN CAN DO NOTHING. expanded++ happens AFTER the start node is
        // taken off the heap, so expanded==1 means 'the start was processed and produced NO
        // successors', while expanded==0 means the budget check fired before any work at all
        // ((expanded & 0x3F) == 0 is true on the very first iteration). planZeroExpand lumped
        // them together and they want different fixes.
        if (expanded == 0) planExpand0++;
        else if (expanded == 1) planExpand1++;
        if (expanded <= 1) planZeroExpand++;
        return new Result(path, complete, expanded, ms);
    }

    private static double bridgeBlockCost() {
        return ActionCosts.SNEAK_ONE_BLOCK_COST
                + ActionCosts.PLACE_ONE_BLOCK_COST * TungstenConfig.get().placeCostMultiplier;
    }

    /** The leg from here to the nearest shore on the way (see {@link Landfall}), or null. */
    private static Result planAshore(WorldView world, BlockPos start, double startH, BlockPos goal, NodeMap map,
                                     long budgetMs, StartState startState) {
        List<BlockPos> shores = Landfall.shores(world, start, startH,
                c -> map.get(c.getX(), c.getY(), c.getZ(), goal).heuristic);
        CellHeuristic outer = CELL_HEURISTIC.get();
        CELL_HEURISTIC.remove();   // these legs steer by their own shore, not by the outer goal
        try {
            for (BlockPos shore : shores) {
                Result leg = planInternal(world, start, shore, budgetMs, budgetMs, null, false, null, startState, true);
                // Reaches the shore, not the goal: a partial route to whoever asked.
                if (leg.complete) return new Result(leg.path, false, leg.expanded, leg.millis);
            }
            return null;
        } finally {
            if (outer != null) CELL_HEURISTIC.set(outer);
        }
    }

    /** Last time a childless start was named in chat -- one line per two seconds, not per plan. */
    private static volatile long lastChildlessNoteMs = 0L;

    /** SAY WHICH CELL THE SEARCH REFUSED TO LEAVE, AND WHY. A start with no support produced a
     *  one-node plan 653 times in ninety seconds on tree_drop, and every counter around it said
     *  "no support" without naming the cell or the block under it. */
    private static void noteChildlessStart(WorldView world, BlockPos start,
                                           StartState startState,
                                           BlockPos.Mutable scratch) {
        long now = System.currentTimeMillis();
        if (now - lastChildlessNoteMs < 2000L) return;
        lastChildlessNoteMs = now;
        BlockPos below = start.down();
        String under = String.valueOf(world.getBlockState(below).getBlock());
        scratch.set(start.getX(), start.getY(), start.getZ());
        double sup = PlayerFit.supportTop(world, scratch);
        Debug.logMessage(String.format(
                "FastPlanner: childless start %s support=%s under=%s onGround=%b water=%b at=(%.2f,%.2f,%.2f)",
                start.toShortString(), Double.isNaN(sup) ? "none" : String.format("%.2f", sup), under,
                startState.onGround(), startState.touchingWater(),
                startState.position().x, startState.position().y, startState.position().z));
    }

    // ── move generation ──────────────────────────────────────────────────────

    private static void expand(WorldView world, Node from, double support, BlockPos goal,
                               NodeMap map, Heap open, BlockPos.Mutable scratch, int placeBudget) {
        // A solid pool bottom does not turn swimming into ground movement.
        // Ground stepping also offers parkour, whose dry sprint range cannot be
        // assumed while submerged. Water strokes and bank exits live in special().
        if (!isWater(world, from.x, from.y, from.z, scratch)) {
            // straight + diagonal steps and one-block climbs
            for (int[] d : CARDINALS) {
                step(world, from, support, d[0], d[1], goal, map, open, scratch, ActionCosts.WALK_ONE_BLOCK_COST);
            }
            // MovementDiagonal.java:157-164,188-189 rejects either
            // dangerous corner. Use the same column depth as the walker
            // and CombatPathfinder.java:478-483. On horizonA the bridge
            // turned six blocks above lava. Testing only the first block
            // below the turn kept offering a diagonal the walker refused.
            // Each of the four sides belongs to two possible diagonals.
            boolean east = sideClear(world, from, 1, 0, support, scratch);
            boolean west = sideClear(world, from, -1, 0, support, scratch);
            if (east || west) {
                boolean south = sideClear(world, from, 0, 1, support, scratch);
                boolean north = sideClear(world, from, 0, -1, support, scratch);
                for (int[] d : DIAGONALS) {
                    if (!(d[0] > 0 ? east : west) || !(d[1] > 0 ? south : north)) continue;
                    step(world, from, support, d[0], d[1], goal, map, open, scratch,
                            ActionCosts.WALK_ONE_BLOCK_COST * SQRT2);
                }
            }
        } else if (TungstenConfig.get().moveBreakThrough) {
            // Keep planned digging available from a shallow pool.
            for (int[] d : CARDINALS)
                breakThrough(world, from, d[0], d[1], goal, map, open, scratch);
        }
        if (TungstenConfig.get().planPlaceMoves) {
            if (TungstenConfig.get().movePlaceBridge)
                for (int[] d : CARDINALS) placeAcross(world, from, d[0], d[1], support, goal, map, open, scratch, placeBudget);
            if (TungstenConfig.get().movePillar)
                pillarUp(world, from, goal, map, open, scratch, placeBudget);
        }
        // Dig straight down (G1) — the descent move that reaches ore. Gated internally on allowBreak.
        if (TungstenConfig.get().moveDigDown)
            breakDown(world, from, goal, map, open, scratch);
        // Dug staircase up/down (G2) — cut a route through a hill/overhang, not only flat tunnels.
        if (TungstenConfig.get().moveStaircase) {
            for (int[] d : CARDINALS) {
                breakStair(world, from, d[0], d[1], 1, goal, map, open, scratch);
                for (int depth = 1; depth <= MAX_FALL; depth++)
                    breakStair(world, from, d[0], d[1], -depth, goal, map, open, scratch);
            }
        }
        special(world, from, goal, map, open, scratch);
    }

    /**
     * Moves that have no solid floor to step onto, so {@link #step} never sees them:
     * ladders, swimming and slime bounces.
     *
     * <p>These simply did not exist in this planner. Its move set was walk / diagonal /
     * climb / drop / parkour, all of which require {@code PlayerFit.supportTop} to return a
     * real surface — which is NaN inside water and on a ladder. So a route through any of
     * them was unplannable, and since this is the planner that actually drives the bot,
     * the ladder, water and slime courses could never pass no matter what else was fixed.
     *
     * <p>All three are emitted flagged (viaJump), i.e. handed to the physics engine: it
     * simulates the real player, so it is the part of the system that can actually hold
     * itself against a ladder, swim, or ride a bounce.
     */
    private static void special(WorldView world, Node from, BlockPos goal,
                                NodeMap map, Heap open, BlockPos.Mutable scratch) {
        // DIAGNOSTIC: measured that water/slime routes come out incomplete with ZERO
        // flagged waypoints, i.e. these moves never reach the plan. Print what this
        // generator actually sees rather than assuming which branch is at fault.
        final boolean diagS = TungstenConfig.get().verboseDebugLogging;
        if (diagS) {
            int headY = from.y + 1;   // node.y is the FEET cell (planned from getBlockPos())
            boolean inW = isWater(world, from.x, from.y, from.z, scratch);
            boolean lad = isLadder(world, from.x, from.y, from.z, scratch);
            boolean inW2 = isWater(world, from.x, headY, from.z, scratch);
            boolean lad2 = isLadder(world, from.x, headY, from.z, scratch);
            if (inW || lad || inW2 || lad2) {
                cntSpecial++;
            }
        }
        // ── ladders: climb the column we are in, or step onto an adjacent one ──
        if (isLadder(world, from.x, from.y, from.z, scratch)) {
            for (int dy : new int[]{1, -1}) {
                int ny = from.y + dy;
                boolean stillLadder = isLadder(world, from.x, ny, from.z, scratch);
                // BARITONE-PORT.md, special-terrain-rules section: "the ladder branch emits
                // a climb up or down whenever the target cell merely FITS the body", planning
                // a rung-step into open air above the top rung or below the bottom one —
                // bodyFits only tests that the space is unobstructed, not that a rung or a
                // floor is actually there. Continuing along the column needs the next cell to
                // still be a ladder; landing at the BOTTOM also needs a real floor (getting
                // OFF at the top is the separate cardinal exit loop below, which already
                // checks supportTop). No such floor case exists going up: there's nothing to
                // stand on above the last rung without stepping sideways.
                boolean realFloorBelow = false;
                if (!stillLadder && dy < 0) {
                    // cachedState (inside isLadder above) only touches `scratch` on a cache
                    // MISS — on a hit it returns early and leaves scratch wherever a previous,
                    // unrelated call left it. Set it explicitly rather than rely on that side
                    // effect, or supportTop can silently read the wrong cell.
                    scratch.set(from.x, ny, from.z);
                    realFloorBelow = !Double.isNaN(PlayerFit.supportTop(world, scratch));
                }
                if ((stillLadder || realFloorBelow)
                        && PlayerFit.bodyFits(world, from.x + 0.5, ny, from.z + 0.5)) {
                    // NOT flagged for physics. Ladder moves used to be delegated to the
                    // physics engine on the grounds that only a real simulation can hold
                    // itself against a rung — but its climb move is gated behind ALREADY
                    // standing in the ladder column (Node.java:133, horizontal Manhattan
                    // <= 0.5), so from the ground beside a ladder it is never generated and
                    // the climb never happened. The walker owns what the walker can do.
                    relax(map, open, from, from.x, ny, from.z,
                            ActionCosts.LADDER_ONE_BLOCK_COST, goal, false);
                }
            }
            // GETTING OFF THE LADDER. The water branch below has an exit clause; this one
            // never did, so a ladder was a one-way trip — the bot could climb the column
            // and then had nowhere to go. Step onto a cardinal neighbour that is genuinely
            // standable, at our level or one up: the shelf beside a ladder top normally
            // sits one above the last rung, so level-only would still find nothing.
            for (int[] d : CARDINALS) {
                for (int dy : new int[]{0, 1}) {
                    int nx = from.x + d[0], ny = from.y + dy, nz = from.z + d[1];
                    if (isLadder(world, nx, ny, nz, scratch)) continue;   // climb handles it
                    // Over another ladder counts as a floor (MovementHelper.java:474): from the
                    // top of one column into the open cell over the next one, which is then left
                    // downwards below. bw-256: the upper pair sits one cell south of the lower one.
                    boolean overLadder = dy == 0 && ladderTop(world, nx, ny, nz, scratch);
                    scratch.set(nx, ny, nz);
                    if ((overLadder || !Double.isNaN(PlayerFit.supportTop(world, scratch)))
                            && PlayerFit.bodyFits(world, nx + 0.5, ny, nz + 0.5)) {
                        relax(map, open, from, nx, ny, nz,
                                ActionCosts.LADDER_ONE_BLOCK_COST, goal, false);
                    }
                }
            }
        } else {
            for (int[] d : CARDINALS) {
                int nx = from.x + d[0], nz = from.z + d[1];
                if (isLadder(world, nx, from.y, nz, scratch)) {
                    relax(map, open, from, nx, from.y, nz,
                            ActionCosts.LADDER_ONE_BLOCK_COST, goal, false);
                } else if (ladderTop(world, nx, from.y, nz, scratch)
                        && PlayerFit.bodyFits(world, nx + 0.5, from.y, nz + 0.5)) {
                    // Walking onto the top of a ladder, a traverse (MovementHelper.java:474).
                    relax(map, open, from, nx, from.y, nz,
                            ActionCosts.WALK_ONE_BLOCK_COST, goal, false);
                }
            }
            // Down off the top into the ladder, baritone MovementDownward.cost
            // (MovementDownward.java:61-67): the ladder cell needs something to walk on under
            // it -- more ladder or a solid block -- so a lone rung over a drop is not entered.
            int dy1 = from.y - 1;
            if (ladderTop(world, from.x, from.y, from.z, scratch)
                    && PlayerFit.bodyFits(world, from.x + 0.5, dy1, from.z + 0.5)
                    && (isLadder(world, from.x, dy1 - 1, from.z, scratch)
                        || !cachedState(world, from.x, dy1 - 1, from.z, scratch)
                                .getCollisionShape(world, scratch.set(from.x, dy1 - 1, from.z)).isEmpty())) {
                relax(map, open, from, from.x, dy1, from.z,
                        ActionCosts.LADDER_DOWN_ONE_COST, goal, false);
            }
        }

        // ── water: swim through it, and surface / climb out onto a bank ──
        if (isWater(world, from.x, from.y, from.z, scratch)) {
            int[][] dirs = {{1,0,0},{-1,0,0},{0,0,1},{0,0,-1},{0,1,0},{0,-1,0}};
            for (int[] d : dirs) {
                int nx = from.x + d[0], ny = from.y + d[1], nz = from.z + d[2];
                // PRICING A CELL ABOVE WATER AS A SWIM MADE IT WORSE — MEASURED, DO NOT RETRY.
                // The idea was that moving along the surface is a swim, not a climb-out. With
                // it, nav_water went 4 FAILS of 4 (13.5 / 8.5 / 9.5 / 8.5) against 2 passes of
                // 3 without it: cells above water stopped being exits and became swims, so the
                // search preferred floating along the surface to climbing onto the bank, and
                // floating is the thing the walker is worst at. Only the dead-end half of that
                // change is kept — see the surface-float note in plan() and above.
                boolean water = isWater(world, nx, ny, nz, scratch);
                // Water at the feet does not guarantee headroom. A bank can cap
                // the next water cell, leaving a one-block submerged slot. The
                // swimmer does not plan a crawling pose, so validate its full body.
                if (water && !PlayerFit.bodyFits(world, nx + 0.5, ny, nz + 0.5)) continue;
                // Surfacing stays above the water column. A horizontal exit needs a
                // real bank: empty air over a waterfall is not somewhere to walk.
                boolean exit = !water && (d[1] > 0
                        ? PlayerFit.bodyFits(world, nx + 0.5, ny, nz + 0.5)
                        : d[1] == 0 && canExitWater(world, from, nx, ny, nz, scratch));
                if (water || exit) {
                    // DIVING AND SURFACING COST MORE THAN CROSSING. Vertical movement in water
                    // is slower in vanilla, and pricing all six directions the same made the
                    // search tour the pool's whole volume instead of crossing it: a stalled
                    // run shows every water cell being expanded while the bot never left the
                    // bank. A pool is something you swim ACROSS.
                    double swim = ActionCosts.SWIM_ONE_BLOCK_COST * (d[1] != 0 ? 1.6 : 1.0);
                    // WALKER-OWNED, NOT FLAGGED FOR PHYSICS — the same call that made the
                    // ladder work. Vanilla swims for you: hold forward in water and you move.
                    // Handing a swim to the physics engine instead produced the starved
                    // hand-off all over again: measured on a stalled run, a 19-waypoint plan
                    // whose only flagged cell is the last one, the walker completes its 18,
                    // and then NAVSTATE sits at "awaiting=true" forever while physics fails to
                    // solve a stroke of swimming.
                    relax(map, open, from, nx, ny, nz, swim, goal, false);
                }
            }
            // A normal bank is one block above the water's feet cell. Give it a
            // supported climb-out edge instead of routing through air above the pool.
            for (int[] d : CARDINALS) {
                int nx = from.x + d[0], ny = from.y + 1, nz = from.z + d[1];
                if (!isWater(world, nx, ny, nz, scratch)
                        && canExitWater(world, from, nx, ny, nz, scratch)) {
                    relax(map, open, from, nx, ny, nz,
                            ActionCosts.SWIM_ONE_BLOCK_COST + ActionCosts.JUMP_PENALTY,
                            goal, false);
                }
            }
        } else {
            // Entering water from land. YOU STEP DOWN INTO A POOL — a pool's surface
            // normally sits one block BELOW the bank you are standing on, exactly like the
            // ordinary walk-down move. Looking only at our own foot level meant a normal
            // pool was never entered at all: the cell beside us at foot level is the AIR
            // above the water, not the water.
            for (int[] d : CARDINALS) {
                int nx = from.x + d[0], nz = from.z + d[1];
                int entry = Integer.MIN_VALUE;
                double departure = PlayerFit.supportTop(world, new BlockPos(from.x, from.y, from.z));
                if (Double.isNaN(departure)) departure = from.y;
                for (int ny : new int[]{from.y, from.y - 1}) {
                    // Entering water still needs the body and take-off head column
                    // to fit; fluid at the feet does not make a low roof passable.
                    if (isWater(world, nx, ny, nz, scratch)
                            && PlayerFit.descentClear(world, nx, nz, Math.max(departure, ny), ny)) {
                        entry = ny;
                        break;
                    }
                }
                if (diagS && entry != Integer.MIN_VALUE) {
                    cntSpecial++;
                }
                if (entry != Integer.MIN_VALUE) {
                    relax(map, open, from, nx, entry, nz,
                            ActionCosts.SWIM_ONE_BLOCK_COST, goal, false);
                }
            }
        }

        // ── slime, as TWO ordinary moves rather than one compound leap ─────────────
        // It used to be a single edge straight from the lip to the far landing, which left
        // NO waypoint on the slime itself. The physics engine is guided by those waypoints,
        // so it was handed "get from x=6.5 to x=18" in one piece and answered
        // "Partial path (goal unreachable)" 208 times in a single run. Split in two — fall
        // ONTO the slime, then bounce OFF it — the route carries the touch point and each
        // half is a short, ordinary problem.

        // (A) FALL ONTO SLIME. Landing on slime does no damage, so this is not capped by
        // MAX_FALL the way an ordinary drop is.
        //
        // OFFERED ONLY WHEN SOMETHING CAN RIDE THE LANDING. A bouncing pad is not a surface
        // the waypoint walker can steer on — it is airborne almost every tick — and this move
        // is walker-owned (viaJump=false, see the note at its relax below). Offering a move to
        // an executor that cannot perform it is how nav_slime spent a whole session red: the
        // drop was planned 553 times a run, it is genuinely the cheapest route because falling
        // costs almost nothing, and then the bot either parked at the lip or ended in the void.
        //
        // The engines have DISJOINT capabilities (capability table in docs/NAVIGATION.md):
        // physics has SlimeBounceMove and can ride a pad but cannot place a block, the block
        // engine can bridge but cannot ride a bounce. `slimeCrossing` is the switch for the
        // walker-side crossing task that CAN ride it, and it ships OFF. So while it is off,
        // do not offer the drop — the search then solves the course the way baritone would,
        // by BUILDING across, which is a route the block engine can execute end to end
        // (proved on nav_bridge). Turn the crossing on and the drop comes back with it.
        //
        // Handing this move to physics instead is a RECORDED DEAD END: as one compound leap it
        // produced "Partial path (goal unreachable)" 208 times in a single run.
        if (!TungstenConfig.get().slimeCrossing) return;
        for (int[] d : CARDINALS) {
            // Only look where stepping would actually DROP: at a solid neighbour the walk
            // generator already has the answer, and scanning every node to full depth in
            // every direction would cost hundreds of world reads per expansion.
            scratch.set(from.x + d[0], from.y, from.z + d[1]);
            if (!Double.isNaN(PlayerFit.supportTop(world, scratch))) continue;

            // A run-up is part of the move: slime is rarely directly under the lip you leave
            // from (here the pad ends at x=6 and the slime starts at x=9, across two cells of
            // void), and a player who runs off an edge keeps travelling as it falls.
            // FURTHEST FIRST, then stop. Descending order is the whole point: the first hit
            // is the deepest landing on the pad, and once it is emitted the nearer ones are
            // not offered at all.
            boolean landed = false;
            for (int reach = MAX_JUMP_GAP; reach >= 1 && !landed; reach--) {
                int nx = from.x + d[0] * reach, nz = from.z + d[1] * reach;
                for (int drop = 1; drop <= MAX_SLIME_DROP; drop++) {
                    int by = from.y - drop;
                    // A FALL IS HALF A BOUNCE, SO IT BUYS HALF THE TRAVEL — the same airtime
                    // model, one way only. A flat MAX_JUMP_GAP aimed the route four cells out
                    // from the lip on a seven-block drop, which needs a perfect sprint the
                    // whole way down: the plan came out complete and the bot still fell past
                    // the slime at x=8.5 chasing a target at x=10.5. Deeper drops buy more
                    // travel, so this only skips the column at THIS depth — the scan keeps
                    // going down, where the same offset becomes reachable.
                    int fallReach = Math.max(1, (int) (SPRINT_BLOCKS_PER_TICK
                            * (AIRTIME_TICKS_PER_SQRT_BLOCK / 2.0) * Math.sqrt(drop)));
                    if (reach > fallReach) continue;
                    if (isSlime(world, nx, by, nz, scratch)) {
                        // The route stops at the pad's lip and never takes the drop, so say
                        // whether this move is even offered rather than inferring it from the
                        // shape of the plan.
                        cntSlimeDrop++;
                        // LAND ON THE FAR EDGE OF THE PAD, NOT THE NEAR ONE. Worked out from
                        // the measured trace rather than taste: a bounce leaves the pad at
                        // about +1.05 blocks/tick, which with vanilla gravity keeps the bot
                        // above the ledge's level for ~17 ticks, and at the measured 0.26
                        // blocks/tick that is 4.4 blocks of travel. The ledge starts at x=17,
                        // so the bounce has to begin at x>=12.6 — the pad's last cell. Landing
                        // near the pad's start, which is what the search picked when every
                        // cell was offered, spends the height on hops that each shed speed.
                        // Only the FURTHEST reachable slime cell in this direction is emitted.
                        // stand ON the slime: feet in the cell above the block
                        if (PlayerFit.bodyFits(world, nx + 0.5, by + 1, nz + 0.5)) {
                            // WALKER-OWNED, NOT FLAGGED FOR PHYSICS. Running off a lip and
                            // falling is not a manoeuvre that needs a simulator — it is a step
                            // forward, and gravity does the rest. Handing it to physics instead
                            // produced a LIVELOCK measured on this course: the search cannot
                            // solve an 11-block guided leap, gives up, the navigator clears
                            // 'awaiting', replans, hands the SAME jump over again — 208 refusals
                            // in one run with the walker stopped each round, so the bot simply
                            // stood at the lip. Same call as the ladder: the executor that can
                            // do it, owns it.
                            // (Charging for horizontal air travel was tried here to bias the
                            // search towards the near, forgiving edge of the pad. It measured
                            // WORSE — 1 landing in 4 against 1 in 3 — so it is not kept. The
                            // initial drop was never the problem; the bot dies later.)
                            relax(map, open, from, nx, by + 1, nz,
                                    ActionCosts.JUMP_ONE_BLOCK_COST
                                            + drop * ActionCosts.FALL_ONE_BLOCK_COST,
                                    goal, false);
                            landed = true;
                        }
                        break;
                    }
                    // One cell's occupancy is a COLLISION-SHAPE question. passableAt's third
                    // argument is an absolute world feet height, so the 0.1 that used to be
                    // passed here asked "does the body fit at y=0.1" — open sky, always true —
                    // and the scan never stopped at a floor, hunting slime through solid rock.
                    scratch.set(nx, by, nz);   // isSlime borrows scratch — re-point it
                    if (!world.getBlockState(scratch).getCollisionShape(world, scratch).isEmpty()) {
                        break;                                      // hit a non-slime floor
                    }
                }
            }
        }

        // (B) BOUNCE OFF THE SLIME WE ARE STANDING ON.
        // How high and how far, read from the simulator instead of guessed:
        // Agent.java:832-836 flips velY outright, so the bounce is LOSSLESS and the apex is
        // the height you fell from; Agent.java:849-856 damps horizontal speed only once you
        // have SETTLED (|velY| < 0.1), so speed carries through the bounce untouched.
        // The drop that charged this bounce is simply how far we came down to get here,
        // which the parent node records — block-space A* has no velocity, but it does have
        // the route that led in.
        if (from.parent != null && isSlime(world, from.x, from.y - 1, from.z, scratch)) {
            int fell = from.parent.y - from.y;
            if (fell > 0) {
                double apex = fell * BOUNCE_HEIGHT_RETURN;
                // THE BOUNCE IS LOSSLESS IN THE COLLISION, NOT IN THE FLIGHT. Agent.java:832
                // flips velY exactly, but vertical drag then eats about a third of the climb,
                // so the apex is roughly two thirds of the drop — MEASURED on the stand with
                // the airborne trace: a 7-block drop bounced to 4.7 above the pad
                // (-60 -> -55.4), not the 7 the collision alone would suggest. Planning for
                // the lossless number offers landings the bot cannot physically reach, and it
                // then chases an impossible waypoint and falls past everything, which is
                // exactly what this course did.
                for (int rise = 1; rise <= (int) Math.floor(apex); rise++) {
                    // THE HIGHER YOU LAND, THE LESS TIME YOU HAVE UP THERE. A single reach for
                    // the whole bounce is wrong at both ends: it under-sells a low landing and
                    // badly over-sells one near the apex, where the window is almost nothing.
                    // Distance is speed times the time spent at or above the landing height —
                    // up to the apex, then back down to it. With this, the ledge stops being
                    // offered from the NEAR edge of the pad, which the trace showed the bot
                    // chasing and missing (apex -55.4 at x=12.3, ledge at x=17 needing -56),
                    // and the route is forced to bounce from the FAR edge instead.
                    double ticksAbove = (AIRTIME_TICKS_PER_SQRT_BLOCK / 2.0)
                            * (Math.sqrt(apex) + Math.sqrt(Math.max(0.0, apex - rise)));
                    int reach = Math.min(MAX_SLIME_REACH,
                            (int) Math.floor(SPRINT_BLOCKS_PER_TICK * ticksAbove));
                    if (reach < 1) continue;
                    int ly = from.y + rise;
                    for (int[] e : CARDINALS) {
                        for (int lr = 1; lr <= reach; lr++) {
                            int lx = from.x + e[0] * lr, lz = from.z + e[1] * lr;
                            if (!PlayerFit.bodyFits(world, lx + 0.5, ly, lz + 0.5)) continue;
                            // Ask about the LANDING cell: supportTop() already looks at
                            // cell.down(), so testing one lower accepts a cell whose real
                            // floor is a block further down and aims physics into mid-air.
                            scratch.set(lx, ly, lz);
                            if (Double.isNaN(PlayerFit.supportTop(world, scratch))) continue;
                            // Also walker-owned: bouncing is jumping on the slime and holding
                            // the direction, which is exactly what the walker already does.
                            relax(map, open, from, lx, ly, lz,
                                    ActionCosts.JUMP_ONE_BLOCK_COST
                                            + (rise + lr) * ActionCosts.FALL_ONE_BLOCK_COST,
                                    goal, false);
                        }
                    }
                }
            }
        }
    }

    // ── per-search block cache ───────────────────────────────────────────────────
    // The same cell is asked about many times in one expansion — is it water, is it a ladder,
    // is it solid, does a body fit — and every ask was a fresh live-world lookup from a
    // BACKGROUND thread. Measured cost: 2.2-2.4 ms PER NODE, which is why a pool cannot be
    // crossed inside a 250 ms budget. A plain memo for the duration of one search is the
    // cheap half of the off-thread snapshot this planner really wants (C4.1 / TODO #11).
    private static final ThreadLocal<java.util.HashMap<Long, net.minecraft.block.BlockState>>
            STATE_CACHE = ThreadLocal.withInitial(java.util.HashMap::new);

    private static net.minecraft.block.BlockState cachedState(WorldView w, int x, int y, int z,
                                                              BlockPos.Mutable s) {
        long key = (((long) x & 0x3FFFFFFL) << 38) | (((long) z & 0x3FFFFFFL) << 12)
                | ((long) (y + 2048) & 0xFFFL);
        var cache = STATE_CACHE.get();
        var hit = cache.get(key);
        if (hit != null) return hit;
        s.set(x, y, z);
        var st = w.getBlockState(s);
        cache.put(key, st);
        return st;
    }

    private static boolean canExitWater(WorldView world, Node from, int x, int y, int z,
                                        BlockPos.Mutable scratch) {
        return !hazardAt(world, x, y - 1, z, scratch)
                && PlayerFit.waterExitClear(world, new BlockPos(from.x, from.y, from.z),
                        new BlockPos(x, y, z));
    }

    private static boolean isLadder(WorldView w, int x, int y, int z, BlockPos.Mutable s) {
        return cachedState(w, x, y, z, s).getBlock() instanceof net.minecraft.block.LadderBlock;
    }

    /** An open (non-ladder) cell with a ladder under it: walk-on, as baritone has it
     *  (MovementHelper.canWalkOn, MovementHelper.java:474). Gated by plannerLadderTopWalkable. */
    private static boolean ladderTop(WorldView w, int x, int y, int z, BlockPos.Mutable s) {
        return TungstenConfig.get().plannerLadderTopWalkable
                && !isLadder(w, x, y, z, s) && isLadder(w, x, y - 1, z, s);
    }

    private static boolean isWater(WorldView w, int x, int y, int z, BlockPos.Mutable s) {
        // Surface lava swims like water while the lava escape has asked for it (RouteHazards.lavaSwim).
        return kaptainwutax.tungsten.helpers.BlockStateChecker.isAnyWater(cachedState(w, x, y, z, s))
                || kaptainwutax.tungsten.path.RouteHazards.swimmableLava(w, x, y, z, s);
    }

    private static boolean isSlime(WorldView w, int x, int y, int z, BlockPos.Mutable s) {
        s.set(x, y, z);
        return w.getBlockState(s).getBlock() instanceof net.minecraft.block.SlimeBlock;
    }

    /** One horizontal move, trying the same level, one up, and drops. */
    private static void step(WorldView world, Node from, double support, int dx, int dz,
                             BlockPos goal, NodeMap map, Heap open, BlockPos.Mutable scratch,
                             double baseCost) {
        int nx = from.x + dx, nz = from.z + dz;

        // Mining is offered ALONGSIDE stepping, not only as a last resort. The loop below
        // `return`s as soon as ANY level is steppable, and a 2-high wall always offers one:
        // its own TOP. So the planner "solved" a wall by climbing over it — a climb it then
        // could not execute — and breakThrough was never even reached (proved by
        // instrumentation: the "break-through planned" line never appeared once).
        // Emitting both lets A* choose on cost, and mining two dirt blocks is far cheaper
        // than a 2-block climb.
        if (TungstenConfig.get().moveBreakThrough)
            breakThrough(world, from, dx, dz, goal, map, open, scratch);

        // Baritone Moves.java:43-51,103-146 separates PILLAR at the source
        // from ASCEND into an adjacent cell. In batchShaftDiag the planner
        // jumped straight from (0,-60,0) to (1,-58,0), bypassing the cost
        // of a pillar beside lava and steering into the wall. Higher landings
        // need a real pillarUp or dig edge before the ordinary ascent.
        for (int dy = STEP_SCAN_UP; dy >= -MAX_FALL; dy--) {
            scratch.set(nx, from.y + dy, nz);
            double top = PlayerFit.supportTop(world, scratch);
            if (Double.isNaN(top)) continue;
            double rise = top - support;
            if (rise > PlayerFit.JUMP_HEIGHT) {
                cntClimb++;
                continue;                                                // out of reach entirely
            }
            if (!PlayerFit.bodyFits(world, nx + 0.5, top, nz + 0.5)
                    || ironDoor(world, nx, from.y + dy, nz, scratch)) {
                cntClimb++;
                continue;
            }
            // A descent starts at the old height, before the body clears the lip.
            // Baritone's descend/fall moves clear from source head to landing feet.
            // Blocked columns are offered separately by the priced digging move.
            if (rise < 0 && !PlayerFit.descentClear(world, nx, nz, support, top)) {
                cntClimb++;
                continue;
            }
            cntClimb++;
            if (rise > PlayerFit.STEP_HEIGHT) {
                // needs a jump: head clearance above the origin cell
                scratch.set(from.x, from.y, from.z);
                // Keep the lower take-off test as well: lifting the checked box can
                // hide a collision at its feet (notably after an airborne start snap).
                boolean clear = PlayerFit.passableAt(world, scratch, support + 0.6)
                        && (!TungstenConfig.get().planAscentClearance
                            || PlayerFit.ascentClear(world, scratch,
                                    new BlockPos(nx, from.y + dy, nz), top));
                if (!clear) {
                    cntClimb++;
                    continue;
                }
            }
            double cost = baseCost
                    + (rise > PlayerFit.STEP_HEIGHT ? ActionCosts.JUMP_PENALTY : 0)
                    + (rise < -0.5 ? ActionCosts.FALL_ONE_BLOCK_COST * -rise : 0);
            relax(map, open, from, nx, from.y + dy, nz, cost, goal, false);
            return;   // nearest reachable level in this direction wins
        }

        // nothing to step onto: try a parkour jump across the gap
        parkour(world, from, support, dx, dz, goal, map, open, scratch);
    }

    /**
     * MovementHelper.java:167-170: an iron door is no way through, a wooden one is (BlockPathWalker opens it).
     * The body fits the middle of the cell whatever the leaf does, because the leaf hangs on its edge: post36
     * (2026-12-24) was sent through the closed iron door of the stronghold for a minute. The dig stays on offer.
     */
    private static boolean ironDoor(WorldView world, int x, int y, int z, BlockPos.Mutable scratch) {
        return world.getBlockState(scratch.set(x, y, z)).isOf(net.minecraft.block.Blocks.IRON_DOOR)
                || world.getBlockState(scratch.set(x, y + 1, z)).isOf(net.minecraft.block.Blocks.IRON_DOOR);
    }

    /**
     * Mine through into the adjacent cell when it is blocked only by breakable blocks.
     *
     * <p>This planner had NO notion of breaking at all — grepping it for allowBreak /
     * BreakRules / toBreak returned nothing. Since it is the planner that actually drives
     * the bot, a wall across the only corridor was simply an unreachable goal: the route
     * ended at the wall and the search gave up after 20 s. The receiving half of the
     * feature was already complete (BlockNode.toBreak -> PathFinder.truncateAtBreaks ->
     * PathExecutor.tickBreaking); only the producer was missing.
     */
    private static void breakThrough(WorldView world, Node from, int dx, int dz,
                                     BlockPos goal, NodeMap map, Heap open,
                                     BlockPos.Mutable scratch) {
        if (dx != 0 && dz != 0) return;                       // cardinal only
        if (!TungstenConfig.breakAllowed()) return;
        net.minecraft.entity.player.PlayerEntity player = TungstenMod.mc.player;
        if (player == null) return;

        int nx = from.x + dx, nz = from.z + dz;
        // There must be a floor on the far side to land on. supportTop(cell) already looks
        // at cell.down(), so the cell to ask about is the DESTINATION, not the one below it
        // — asking one level too low made this return on every single call (the course floor
        // has nothing under it), which is why the move never fired even once.
        scratch.set(nx, from.y, nz);
        if (Double.isNaN(PlayerFit.supportTop(world, scratch))) return;

        List<BlockPos> plan = new ArrayList<>();
        double ticks = wallTicks(world, player, nx, from.y, nz, plan, scratch);
        if (ticks < 0 || plan.isEmpty()) return;                        // cannot be cut, or nothing in the way
        ticks *= wetDig(world, from, scratch);

        double cost = ActionCosts.WALK_ONE_BLOCK_COST
                + ticks * TungstenConfig.get().breakCostMultiplier;
        // Flagged needsPhysics: the WALKER cannot mine — it would just walk into the wall.
        // Flagging cuts the walked leg here and hands the cell to the physics side, whose
        // guide carries toBreak into PathFinder.truncateAtBreaks -> PathExecutor.tickBreaking.
        cntBreak++;
        relax(map, open, from, nx, from.y, nz, cost, goal, true, plan);
    }

    /**
     * Vanilla's penalties for digging from this cell (PlayerEntity.getBlockBreakingSpeed): five times as
     * long with the head under water, five more with nothing under the feet. The price left them out, so a
     * dead end full of water looked as good as the dry tunnel beside it: post68 (2026-12-27) swam from its
     * tunnel into one, ran short of air at the first block and came back, every thirty seconds.
     */
    private static double wetDig(WorldView world, Node from, BlockPos.Mutable scratch) {
        double times = isWater(world, from.x, from.y + 1, from.z, scratch) ? 5 : 1;
        if (!isWater(world, from.x, from.y, from.z, scratch)) return times;
        scratch.set(from.x, from.y, from.z);
        return Double.isNaN(PlayerFit.supportTop(world, scratch)) ? times * 5 : times;
    }

    /** Mining time for the two body cells at (nx, y, nz), added to {@code plan}; negative when one cannot go. */
    private static double wallTicks(WorldView world, net.minecraft.entity.player.PlayerEntity player,
                                    int nx, int y, int nz, List<BlockPos> plan, BlockPos.Mutable scratch) {
        double ticks = 0;
        // head first: the upper block would otherwise fall into the opening
        for (int dy = 1; dy >= 0; dy--) {
            BlockPos cell = new BlockPos(nx, y + dy, nz);
            // "Is this ONE cell occupied?" is a collision-shape question. It must NOT be
            // asked with passableAt(cell, 0.1): that signature takes an ABSOLUTE world feet
            // height, so 0.1 asked "does the body fit at y=0.1" — open sky, always true.
            // Every wall block was therefore treated as already open, the plan came out
            // empty, and the move returned before doing anything. It could never fire once.
            // A LADDER IS A ROUTE, NOT A WALL. Ladders carry a real (thin) collision box, so
            // the occupancy test below counts one as an obstruction and the search plans to
            // MINE the very thing it meant to climb. Measured on nav_ladder: 'break-through
            // planned at 9,-60,0 (2 block(s))' aimed straight down the ladder column, and the
            // bot ended up falling out of the world at x=9.5. Destroying your own way up is
            // never the cheaper route — leave climbables to special().
            if (isLadder(world, cell.getX(), cell.getY(), cell.getZ(), scratch)) return -1;
            if (!kaptainwutax.tungsten.path.RouteHazards.blocksBody(world.getBlockState(cell), world, cell)) continue;
            net.minecraft.block.BlockState st = world.getBlockState(cell);
            if (!kaptainwutax.tungsten.path.BreakRules.canBreak(world, cell, st)) return -1;
            // A wooden door is opened, not cut. The price below is that of a walk for anything the walk rules
            // call passable, so the cut came out free and won the tie: nav_door, 2026-12-24, three doors
            // punched to pieces at five seconds each.
            if (st.getBlock() instanceof net.minecraft.block.DoorBlock
                    && !st.isOf(net.minecraft.block.Blocks.IRON_DOOR)) return -1;
            // ⛔ SUPERSEDED 2026-09-15 (docs/BARITONE-GAPS.md G8) — this comment used to say
            // strVsBlock prices only the currently EQUIPPED item, with no way to simulate a
            // hypothetical better tool because tungsten has no ToolSet. That was true through
            // 2026-09-14. strVsBlock (MovementHelperB.java) now takes the better of the held
            // item and TungstenModDataContainer.bestToolSpeedHook, a question asked of altoclef's
            // own inventory rather than a lookup table tungsten keeps itself — tungsten still
            // never touches the inventory directly, it only asks. What this call has ALWAYS got
            // right, and still does: avoidBreaking's neighbour-hazard veto and
            // breakCostMultiplierAt's COST_INF-for-protected/unbreakable, both bundled into the
            // same function (docs/BARITONE-PORT.md, block-breaking section).
            double cellTicks = kaptainwutax.tungsten.path.movements.MovementHelperB
                    .getMiningDurationTicks(world, player, cell.getX(), cell.getY(), cell.getZ(),
                                            st, dy == 1);
            if (cellTicks >= 1_000_000) return -1;                      // unbreakable here
            ticks += cellTicks;
            plan.add(cell);
        }
        return ticks;
    }

    /**
     * DIG STRAIGHT DOWN one block (baritone's MovementDownward). Mine the floor the bot stands on
     * and drop into the hole, landing one lower. This is the move that lets the search descend into
     * the ground to reach ore — without it the playthrough dies the moment it must go below the
     * surface for iron/diamond (docs/BARITONE-GAPS.md G1). Chaining it digs a straight shaft;
     * combined with breakThrough it tunnels down-and-along.
     */
    private static void breakDown(WorldView world, Node from, BlockPos goal,
                                  NodeMap map, Heap open, BlockPos.Mutable scratch) {
        if (!TungstenConfig.breakAllowed()) return;
        net.minecraft.entity.player.PlayerEntity player = TungstenMod.mc.player;
        if (player == null) return;
        int fx = from.x, fz = from.z, fy = from.y;
        // The block the bot stands on is (fx, fy-1, fz). Mine it, fall one, land on (fx, fy-2, fz).
        BlockPos floorCell = new BlockPos(fx, fy - 1, fz);
        // A LADDER IS A ROUTE, NOT A FLOOR — never mine it out from under yourself.
        if (isLadder(world, fx, fy - 1, fz, scratch)) return;
        net.minecraft.block.BlockState st = world.getBlockState(floorCell);
        if (st.getCollisionShape(world, floorCell).isEmpty()) return;   // already open, nothing to dig
        if (!kaptainwutax.tungsten.path.BreakRules.canBreak(world, floorCell, st)) return;
        // After dropping, feet sit at fy-1 standing on (fy-2). That landing must be a real,
        // non-hazard floor — supportTop(cell) inspects cell.down(), so ask about (fx, fy-1, fz).
        scratch.set(fx, fy - 1, fz);
        if (Double.isNaN(PlayerFit.supportTop(world, scratch))) return; // no safe floor below -> would keep falling / void
        if (hazardAt(world, fx, fy - 2, fz, scratch)) return;          // lava/magma/etc under the block we'd break
        double ticks = kaptainwutax.tungsten.path.movements.MovementHelperB
                .getMiningDurationTicks(world, player, fx, fy - 1, fz, st, false);
        if (ticks >= 1_000_000) return;                                 // unbreakable (bedrock, etc.)
        double cost = ActionCosts.FALL_ONE_BLOCK_COST
                + ticks * wetDig(world, from, scratch) * TungstenConfig.get().breakCostMultiplier;
        List<BlockPos> plan = new ArrayList<>();
        plan.add(floorCell);
        cntBreak++;
        // needsPhysics: the walker cannot mine; the physics side carries toBreak into the executor.
        relax(map, open, from, fx, fy - 1, fz, cost, goal, true, plan);
    }

    /**
     * DUG STAIRCASE, one cardinal step UP or DOWN, breaking the blocks in the way (baritone's
     * MovementAscend/MovementDescend break variants — docs/BARITONE-GAPS.md G2). step()'s ascend
     * needs the destination body-space already clear; this cuts UP through a hill (break the cell
     * above your head + the destination feet/head) or DOWN through an overhang, so the search can
     * carve a route rather than only tunnel flat. dyStep = +1 or -1..-MAX_FALL.
     */
    private static void breakStair(WorldView world, Node from, int dx, int dz, int dyStep,
                                   BlockPos goal, NodeMap map, Heap open, BlockPos.Mutable scratch) {
        if (dx != 0 && dz != 0) return;                       // cardinal only
        if (!TungstenConfig.breakAllowed()) return;
        net.minecraft.entity.player.PlayerEntity player = TungstenMod.mc.player;
        if (player == null) return;
        int nx = from.x + dx, nz = from.z + dz, ny = from.y + dyStep;
        // Destination feet = (nx, ny, nz); must have a solid floor to stand on below it.
        scratch.set(nx, ny, nz);
        double landing = PlayerFit.supportTop(world, scratch);
        if (Double.isNaN(landing)) return;
        double departure = PlayerFit.supportTop(world, new BlockPos(from.x, from.y, from.z));
        if (dyStep < 0 && (Double.isNaN(departure) || landing >= departure
                || departure - landing > MAX_FALL
                || hazardAt(world, nx, ny - 1, nz, scratch))) return;

        // Cells whose stone blocks the manoeuvre and must be mined:
        //  - going UP: the ceiling above the origin head (from.y+2) to rise, plus the dest feet
        //    (ny) and dest head (ny+1);
        //  - going DOWN: the entire destination column from source head to landing feet,
        //    including dest.up(2) for a full-block step (Baritone MovementDescend).
        java.util.List<BlockPos> cells = new java.util.ArrayList<>(3);
        if (dyStep > 0) {
            cells.add(new BlockPos(from.x, from.y + 2, from.z));
            cells.add(new BlockPos(nx, ny + 1, nz));
            cells.add(new BlockPos(nx, ny, nz));
        } else {
            for (int y = (int) Math.ceil(departure + PlayerFit.HEIGHT) - 1; y >= ny; y--) {
                BlockPos cell = new BlockPos(nx, y, nz);
                var shape = world.getBlockState(cell).getCollisionShape(world, cell);
                // Keep landing slabs and shapes entirely above the swept body.
                if (!shape.isEmpty() && (y + shape.getMax(net.minecraft.util.math.Direction.Axis.Y) <= landing
                        || y + shape.getMin(net.minecraft.util.math.Direction.Axis.Y) >= departure + PlayerFit.HEIGHT))
                    continue;
                // Baritone MovementDescend.dynamicFallCost requires the lower fall
                // column to be open. Only the source head/feet/one-below cells
                // can be mined before stepping off: deeper blocks can be hidden
                // by the launch support. Land on them first, then plan a new dig.
                if (y < from.y - 1 && !shape.isEmpty()) return;
                cells.add(cell);
            }
        }
        List<BlockPos> plan = new ArrayList<>();
        double ticks = 0;
        for (BlockPos cell : cells) {
            if (isLadder(world, cell.getX(), cell.getY(), cell.getZ(), scratch)) return;
            if (!kaptainwutax.tungsten.path.RouteHazards.blocksBody(world.getBlockState(cell), world, cell)) continue;
            net.minecraft.block.BlockState st = world.getBlockState(cell);
            if (!kaptainwutax.tungsten.path.BreakRules.canBreak(world, cell, st)) return;
            double t = kaptainwutax.tungsten.path.movements.MovementHelperB
                    .getMiningDurationTicks(world, player, cell.getX(), cell.getY(), cell.getZ(),
                                            st, cell.getY() > ny);
            if (t >= 1_000_000) return;
            ticks += t; plan.add(cell);
        }
        if (plan.isEmpty()) return;   // nothing to cut -> it is a plain ascend/descend, step() owns it
        double cost = ActionCosts.WALK_ONE_BLOCK_COST
                + (dyStep > 0 ? ActionCosts.JUMP_PENALTY
                        : ActionCosts.FALL_ONE_BLOCK_COST * (departure - landing))
                + ticks * wetDig(world, from, scratch) * TungstenConfig.get().breakCostMultiplier;
        cntBreak++;
        relax(map, open, from, nx, ny, nz, cost, goal, true, plan);
    }

    /**
     * BRIDGE ACROSS A GAP: place a block into the hole and step onto it. The mirror of
     * {@link #breakThrough}, and the reason it has to exist at all — baritone reaches
     * anywhere by BREAKING AND PLACING, and without this a gap the bot cannot JUMP is a dead
     * end even with a stack of cobblestone in its hand. The receiving side was already
     * complete (BlockNode.hasPlaces -> PathFinder.truncateAtBreaks -> the executor's place
     * queue); only the planner had no way to ask.
     */
    private static void placeAcross(WorldView world, Node from, int dx, int dz, double support,
                                    BlockPos goal, NodeMap map, Heap open,
                                    BlockPos.Mutable scratch, int placeBudget) {
        if (from.placedDepth >= placeBudget) return;   // no more blocks in the pocket
        if (dx != 0 && dz != 0) return;                          // cardinal only
        int nx = from.x + dx, nz = from.z + dz;

        // The destination must be a HOLE: nothing to stand on, and room for a body once the
        // floor exists. If it already has a floor the ordinary walk move covers it.
        scratch.set(nx, from.y, nz);
        if (!Double.isNaN(PlayerFit.supportTop(world, scratch))) return;
        // Or a wall over a hole: MovementTraverse.java:119-164 prices the placed floor and the two cells
        // mined in one step, and the ported MovementTraverse carries it out. Without it a tunnel that
        // reached the overhang of a chasm wall had no way on in any direction: 24 minutes at (119,78,503).
        List<BlockPos> wall = null;
        double wallTicks = 0;
        if (!PlayerFit.bodyFits(world, nx + 0.5, from.y, nz + 0.5)) {
            net.minecraft.entity.player.PlayerEntity player = TungstenMod.mc.player;
            if (player == null || !TungstenConfig.breakAllowed() || !TungstenConfig.get().moveBreakThrough) return;
            wall = new ArrayList<>();
            wallTicks = wallTicks(world, player, nx, from.y, nz, wall, scratch);
            if (wallTicks < 0 || wall.isEmpty()) return;
        }

        // The block goes in the cell BELOW the destination, and that cell has to be empty.
        BlockPos floor = new BlockPos(nx, from.y - 1, nz);
        if (!world.getBlockState(floor).getCollisionShape(world, floor).isEmpty()) return;
        // Already planked by this very route (a bridge doubling back on itself): walking onto
        // it is free and placing there twice is not a move at all.
        if (branchPlaced(from, nx, from.y - 1, nz)) {
            if (wall == null) relax(map, open, from, nx, from.y, nz, ActionCosts.WALK_ONE_BLOCK_COST, goal, false);
            return;
        }

        // You cannot place against nothing: vanilla needs a face to click. The cell we are
        // standing on is that face when we bridge straight out from our own feet — and it
        // counts whether the world put it there or this route did, which is what lets a
        // bridge be longer than one block (see branchPlaced).
        BlockPos against = new BlockPos(from.x, from.y - 1, from.z);
        if (world.getBlockState(against).getCollisionShape(world, against).isEmpty()
                && !branchPlaced(from, from.x, from.y - 1, from.z)) return;
        if (!branchPlaced(from, from.x, from.y - 1, from.z)
                && !backplaceable(world.getBlockState(against)) && !sidePlace(world, from, floor)) {
            planBridgeLowFloor++;
            return;
        }

        // MAY WE BUILD HERE AT ALL? PlaceRules is this project's single place policy — allowPlace,
        // the deny zones, and altoclef's place-avoiders / protected zones through canPlaceHook — and
        // the executor asks it on EVERY placement: BlockPlaceHelper.java:300 drops a refused target
        // out of the place queue, and MovementTraverse.costOfPlacingAt (MovementTraverse.java:571-577)
        // prices one COST_INF. The planner never asked, so a bridge across a protected zone was
        // planned in full and then refused a plank at a time, leaving a route with holes in it.
        // It also settles a subtler mismatch: the collision-shape test above accepts a cell holding a
        // flower or a torch, and vanilla will not replace either — canPlace tests isReplaceable.
        // Called from the search thread exactly as BreakRules.canBreak already is in breakThrough();
        // the altoclef hooks are synchronized on their side (AltoClefSettings.java:111-115).
        if (!kaptainwutax.tungsten.path.PlaceRules.canPlace(world, floor)) return;

        // A BACKPLACE IS A SNEAK, AND UPSTREAM PRICES IT AS ONE: MovementTraverse.cost
        // multiplies the walk by SNEAK_ONE_BLOCK_COST / WALK_ONE_BLOCK_COST for exactly this
        // branch (baritone/.../MovementTraverse.java:164). Pricing it as a plain walk made the
        // search treat bridging as cheaper than it is.
        double cost = bridgeBlockCost() + wallTicks * TungstenConfig.get().breakCostMultiplier;
        cntBridge++;
        if (wall != null) planBridgeThroughWall++;
        relax(map, open, from, nx, from.y, nz, cost, goal, true, wall,
                new java.util.ArrayList<>(java.util.List.of(floor)));
    }

    /**
     * PILLAR UP ONE BLOCK: jump, place a block under yourself, land on it. Repeatable, which
     * is the whole point — a single climb move is capped at CLIMB_MAX (3), so a ledge four
     * blocks up was unreachable by construction no matter how many blocks the bot carried.
     * Baritone gets anywhere partly BECAUSE it will just build a tower; this is that move.
     * The receiving side is the same one bridging uses (toPlace -> the executor's place
     * queue), and PillarTask already performs the manoeuvre when navigation asks for it.
     */
    private static void pillarUp(WorldView world, Node from, BlockPos goal,
                                 NodeMap map, Heap open, BlockPos.Mutable scratch, int placeBudget) {
        if (from.placedDepth >= placeBudget) return;   // no more blocks in the pocket
        int upY = from.y + 1;
        // Room for the body one block higher, and nothing already occupying our own cell.
        BlockPos feet = new BlockPos(from.x, from.y, from.z);
        // Or rock that the step mines first: MovementPillar.java:190-218 prices src.up(2) and breaks it.
        // Without it the only way up through a solid pier was a staircase, or a bare tower beside it.
        BlockPos over = null;
        double overTicks = 0;
        if (!PlayerFit.bodyFits(world, from.x + 0.5, upY, from.z + 0.5)) {
            if (!TungstenConfig.get().pillarThroughRock) return;
            BlockPos head = feet.up();
            if (!world.getBlockState(head).getCollisionShape(world, head).isEmpty()
                    && !branchCleared(from, head)) return;
            BlockPos rock = feet.up(2);
            net.minecraft.block.BlockState rockSt = world.getBlockState(rock);
            if (!rockSt.getCollisionShape(world, rock).isEmpty() && !branchCleared(from, rock)) {
                var player = TungstenMod.mc.player;
                if (player == null || !TungstenConfig.breakAllowed()
                        || !kaptainwutax.tungsten.path.BreakRules.canBreak(world, rock, rockSt)
                        || world.getBlockState(rock.up()).getBlock() instanceof net.minecraft.block.FallingBlock) return;
                overTicks = kaptainwutax.tungsten.path.movements.MovementHelperB
                        .getMiningDurationTicks(world, player, rock.getX(), rock.getY(), rock.getZ(), rockSt, false);
                if (overTicks >= 1_000_000) return;
                over = rock;
                planPillarThroughRock++;
            }
        }
        // We must be standing on something to jump off in the first place — including the
        // block the previous pillar step of this same route placed, without which a tower is
        // capped at a single block for exactly the reason a bridge was.
        scratch.set(from.x, from.y, from.z);
        double support = PlayerFit.supportTop(world, scratch);
        // A block THIS ROUTE placed under the feet is a full cube the world does not hold yet:
        // the body will stand on its top, at the cell's base. Without this the second step of
        // every tower read the WORLD's support -- the carpet a block below -- and the rule under
        // it refused the step (carpet_tower, round 43: planPillarIn=19/19, one-block towers only).
        if (branchPlaced(from, from.x, from.y - 1, from.z)) support = from.y;
        if (Double.isNaN(support)) return;
        // ⛔ A TOWER IS BUILT FROM THE BASE OF ITS CELL, NOT FROM INSIDE THE CELL BELOW (G82,
        // 2026-09-13). The 22:39 recording: the bot on a MOSS CARPET in a lush cave, feet at
        // 91.06, "Wall too high to jump — pillaring to y=93", and then twenty-four seconds of
        // hopping per tower, three towers, nothing placed. supportTop() answers 91.06 for BOTH
        // the carpet's own cell (91) and the cell above it (92), so this generator saw a node
        // at y=92 whose feet cell was air and planned "place a block at 92 under yourself" --
        // a block the body would have to clear by rising above 93.05 from 91.06, 0.7 beyond a
        // jump. A body that stands more than a fifth of a block below its cell's base is
        // inside the cell below, and no tower starts from there. Baritone's MovementPillar
        // refuses the same stance for a bottom slab (MovementPillar.java:156-158); this is that
        // rule for every thin floor -- carpet, snow layers, lily pad, slab -- at once.
        if (!Double.isNaN(support) && support < from.y - TOWER_SUPPORT_TOL) {
            planPillarInsideRefused++;
            return;
        }
        // ⛔ AND THE FEET CELL IS AIR, OR IT IS CLEARED FIRST (G82). The carpet's own node (91)
        // is the honest stance -- the body does stand there -- but the cell holds the carpet,
        // and vanilla will not put a cobblestone INTO a carpet: the click lands on its top
        // face, the block goes to 92, the body is in the way. Baritone's MovementPillar breaks
        // whatever non-air, non-replaceable block is in the source cell before it jumps
        // (MovementPillar.updateState: "!(fr instanceof AirBlock || canBeReplaced) -> CLICK_LEFT").
        // Price that break here and list the cell, so the route is honest about the dig; the
        // navigator's hand-off mines it before PillarTask starts (FastNavigator, G82).
        net.minecraft.block.BlockState feetSt = cachedState(world, from.x, from.y, from.z, scratch);
        boolean branchClearance = TungstenConfig.get().pillarUsesBranchClearance;
        boolean feetCleared = branchClearance && branchCleared(from, feet);
        List<BlockPos> clear = null;
        double clearTicks = 0;
        // Mined by an earlier step of this route: air by the time the body is here.
        if (!feetSt.getCollisionShape(world, feet).isEmpty()
                && !(TungstenConfig.get().pillarThroughRock && branchCleared(from, feet))) {
            // Only a THIN block the body stands IN (carpet, snow layers, a lily pad) is cleared
            // for a tower. A full or tall block in the feet cell is a wall: a node inside one is
            // a dig's destination whose break the dig already priced, and round 43 relaxed a
            // clear-first tower from every such cell (planPillarIn=0/74009 on one playthrough).
            if (feetSt.getCollisionShape(world, feet)
                    .getMax(net.minecraft.util.math.Direction.Axis.Y) > 0.5) return;
            if (!feetSt.isReplaceable()) {
                if (!TungstenConfig.breakAllowed()) return;
                net.minecraft.entity.player.PlayerEntity player = TungstenMod.mc.player;
                if (player == null) return;
                if (!kaptainwutax.tungsten.path.BreakRules.canBreak(world, feet, feetSt)) return;
                clearTicks = kaptainwutax.tungsten.path.movements.MovementHelperB
                        .getMiningDurationTicks(world, player, from.x, from.y, from.z, feetSt, false);
                if (clearTicks >= 1_000_000) return;                    // unbreakable here
                clear = new ArrayList<>(List.of(feet));
                planPillarFeetCleared++;
            }
        }
        // The stances a pillar cannot be started from at all — see pillarImpossible.
        if (pillarImpossible(world, from, scratch)) return;
        // Same place policy as placeAcross, on the cell our feet are in (that is where the block
        // goes): MovementPillar.costOfPlacingAt asks PlaceRules.canPlace for this exact cell
        // (MovementPillar.java:459-467) and prices a refusal COST_INF. A cell that is cleared
        // first is air by the time the block goes in, so only the policy half applies to it.
        if (clear == null && !feetCleared) {
            if (!kaptainwutax.tungsten.path.PlaceRules.canPlace(world, feet)) return;
        } else if (branchClearance) {
            if (!kaptainwutax.tungsten.path.PlaceRules.canPlaceAfterClearing(world, feet)) return;
        } else if (!kaptainwutax.tungsten.path.PlaceRules.allowedByPolicy(feet)) return;

        // The body can fit through a plant while its outline blocks the placement ray.
        // Price and execute that clearance before handing the column to PillarTask.
        for (int dy = 1; dy <= 2; dy++) {
            BlockPos cell = feet.up(dy);
            // Baritone MovementPillar.java:258-266 clears a non-replaceable source
            // before placing. Our previous step already scheduled these explicit
            // outline removals: carry them forward just as branchPlaced carries
            // its new support. Frozen tip-at-head/jump-eye probes reject the next
            // step on the old world and charge the same plant twice without this.
            if (branchClearance && branchCleared(from, cell)) continue;
            if (!kaptainwutax.tungsten.helpers.RealPlacement.obstructsPillarRay(world, cell)) continue;
            var player = TungstenMod.mc.player;
            var state = world.getBlockState(cell);
            if (!TungstenConfig.breakAllowed() || player == null
                    || !kaptainwutax.tungsten.path.BreakRules.canBreak(world, cell, state)) return;
            double ticks = kaptainwutax.tungsten.path.movements.MovementHelperB
                    .getRequiredMiningDurationTicks(world, player, cell.getX(), cell.getY(),
                            cell.getZ(), state, false);
            if (ticks >= 1_000_000) return;
            if (clear == null) clear = new ArrayList<>();
            clear.add(cell);
            clearTicks += ticks;
        }
        if (over != null) {
            if (clear == null) clear = new ArrayList<>();
            clear.add(over);
            clearTicks += overTicks;
        }
        double cost = ActionCosts.JUMP_ONE_BLOCK_COST
                + ActionCosts.PLACE_ONE_BLOCK_COST * TungstenConfig.get().placeCostMultiplier
                + clearTicks * TungstenConfig.get().breakCostMultiplier;
        cntPillar++;
        relax(map, open, from, from.x, upY, from.z, cost, goal, true, clear,
                new java.util.ArrayList<>(java.util.List.of(feet)));
    }

    /** G82: how far below its cell's base a body may stand and still tower from that cell. A
     *  farmland / path top (15/16) passes; a carpet (1/16), a bottom slab (1/2), a lily pad do not. */
    private static final double TOWER_SUPPORT_TOL = 0.2;
    /** G82: towers refused because the body stood inside the cell below (a thin floor), and
     *  towers planned with the feet cell's thin block cleared first. */
    public static volatile int planPillarInsideRefused, planPillarFeetCleared, planPillarThroughRock;

    /**
     * The stances {@code MovementPillar.cost} prices COST_INF, i.e. the pillars the executor refuses
     * to start. Ported clause for clause from MovementPillar.java:146-195 (itself baritone's
     * MovementPillar.cost), because a move the planner emits and the executor prices as impossible is
     * a route that stops dead at the tower's foot: the movement goes UNREACHABLE on its first tick
     * and the queue replans onto the same plan.
     *
     * <p>These are FEASIBILITY clauses, not pricing: each one is COST_INF upstream, which is the cost
     * model's way of spelling "not a move". Nothing here changes what a possible pillar costs.
     *
     * <p>Two of upstream's COST_INF clauses are deliberately NOT repeated, because the geometry test
     * in {@link #pillarUp} already covers them: an unbreakable block at {@code y+2} and a falling
     * block above it both matter only when the tower has to MINE its way up, and this planner only
     * ever pillars into a cell the body already fits in ({@code bodyFits} at {@code y+1} spans
     * {@code y+1} and {@code y+2}). The inventory clauses are not repeated either — {@link
     * StartState#placeable()} and {@link kaptainwutax.tungsten.path.PlaceRules} model those, and asking the
     * main hand from the search thread would refuse every pillar planned while a pickaxe is held,
     * which the executor's equip step then fixes (MovementPillar.java:417-436).
     *
     * <p>Takes the NODE, not bare coordinates, for the same reason {@link #placeAcross} does: the
     * fluid clause asks what is under our feet, and on a route that has bridged its way out over
     * water that block exists in the plan rather than in the world (see {@link #branchPlaced}).
     */
    private static boolean pillarImpossible(WorldView world, Node node, BlockPos.Mutable scratch) {
        int x = node.x, y = node.y, z = node.z;
        net.minecraft.block.BlockState fromState = cachedState(world, x, y, z, scratch);
        net.minecraft.block.Block from = fromState.getBlock();
        boolean ladder = from == net.minecraft.block.Blocks.LADDER
                || from == net.minecraft.block.Blocks.VINE;
        net.minecraft.block.BlockState fromDown = cachedState(world, x, y - 1, z, scratch);
        net.minecraft.block.Block below = fromDown.getBlock();
        if (!ladder) {
            // MovementPillar.java:153-155 — you cannot tower off a ladder or vine onto a block.
            if (below == net.minecraft.block.Blocks.LADDER
                    || below == net.minecraft.block.Blocks.VINE) return true;
            // MovementPillar.java:156-158 — nor off a bottom slab.
            if (below instanceof net.minecraft.block.SlabBlock
                    && fromDown.get(net.minecraft.block.SlabBlock.TYPE)
                        == net.minecraft.block.enums.SlabType.BOTTOM) return true;
        }
        // MovementPillar.java:160-162 — a vine with nothing behind it cannot be climbed.
        if (from == net.minecraft.block.Blocks.VINE
                && !kaptainwutax.tungsten.path.movements.MovementPillar.hasAgainst(world, x, y, z)) {
            return true;
        }
        // MovementPillar.java:165-167 (upstream issue #172) — a fence gate over our head. NOT
        // redundant with bodyFits: an open gate has no collision shape, so the body fits and the
        // executor still refuses.
        if (cachedState(world, x, y + 2, z, scratch).getBlock()
                instanceof net.minecraft.block.FenceGateBlock) return true;
        // MovementPillar.java:186-191 — standing IN a fluid with no face under us to place against.
        // (Upstream's second half is assumeWalkOnWater, hardcoded false here as there.)
        if (kaptainwutax.tungsten.path.movements.MovementHelperB.isLiquid(fromState)
                && !kaptainwutax.tungsten.path.movements.MovementHelperB
                        .canPlaceAgainst(world, x, y - 1, z, fromDown)
                && !branchPlaced(node, x, y - 1, z)) return true;
        // MovementPillar.java:192-195 — a lily pad or carpet over a fluid: to go up you would have
        // to break the thing you are standing on.
        return (from == net.minecraft.block.Blocks.LILY_PAD
                    || from instanceof net.minecraft.block.CarpetBlock)
                && !fromDown.getFluidState().isEmpty();
    }

    /** Bridges refused because the block under the feet is too low to place against from a crouch. */
    public static volatile int planBridgeLowFloor;

    /**
     * baritone MovementTraverse.java:154-156: "can't sneak and backplace against soul sand or half
     * slabs". MovementTraverse.cost has the clause, this planner did not, and the executor walked a
     * route it could not build: fed_2 stood 185 s on soul sand at the lava sea, and in fed_1 its
     * "something is in the way" click dug the soul sand out from under the body, into the lava below.
     */
    private static boolean backplaceable(net.minecraft.block.BlockState under) {
        if (under.getBlock() == net.minecraft.block.Blocks.SOUL_SAND) return false;
        return !(under.getBlock() instanceof net.minecraft.block.SlabBlock)
                || under.get(net.minecraft.block.SlabBlock.TYPE) == net.minecraft.block.enums.SlabType.DOUBLE;
    }

    /** baritone MovementTraverse.java:142-152: another face than the one under our own feet. */
    private static boolean sidePlace(WorldView world, Node from, BlockPos floor) {
        for (net.minecraft.util.math.Direction d : net.minecraft.util.math.Direction.values()) {
            if (d == net.minecraft.util.math.Direction.UP) continue;
            BlockPos a = floor.offset(d);
            if (a.getX() == from.x && a.getZ() == from.z) continue;
            if (kaptainwutax.tungsten.path.movements.MovementHelperB.canPlaceAgainst(world, a)) return true;
        }
        return false;
    }

    /**
     * Is this cell solid ON THIS BRANCH — either in the world, or because the route itself
     * puts a block there before it arrives?
     *
     * <p>THE BRIDGE COULD ONLY EVER BE ONE BLOCK LONG WITHOUT THIS. Placing needs a face to
     * click, and the face for the second plank of a bridge is the FIRST plank — a block that
     * does not exist in the world at search time, only in the plan. So {@link #placeAcross}
     * asked the world, got "empty", and returned; the same for the second step of a tower.
     * Every route that needed more than a single placed block was therefore unplannable, and
     * that is a whole class of route, not a corner case: reaching anywhere at all by breaking
     * and placing is the thing baritone does that this planner could not.
     */
    private static boolean branchPlaced(Node from, int x, int y, int z) {
        for (Node n = from; n != null && n.placedDepth > 0; n = n.parent) {
            List<BlockPos> placed = n.toPlace;
            if (placed == null) continue;
            for (int i = 0; i < placed.size(); i++) {
                BlockPos b = placed.get(i);
                if (b.getX() == x && b.getY() == y && b.getZ() == z) return true;
            }
        }
        return false;
    }

    /** An explicit removal on this route is empty before a later pillar uses it. */
    private static boolean branchCleared(Node from, BlockPos cell) {
        for (Node n = from; n != null && n.brokenDepth > 0; n = n.parent) {
            if (n.toBreak != null && n.toBreak.contains(cell)) return true;
        }
        return false;
    }

    /** Jump across up to MAX_JUMP_GAP empty cells onto a standable landing. */
    private static void parkour(WorldView world, Node from, double support, int dx, int dz,
                                BlockPos goal, NodeMap map, Heap open, BlockPos.Mutable scratch) {
        if (dx != 0 && dz != 0) return;               // straight jumps only
        // the body must clear the takeoff cell at jump height
        scratch.set(from.x, from.y, from.z);
        if (!PlayerFit.passableAt(world, scratch, support + 1.0)) return;

        for (int gap = 1; gap <= MAX_JUMP_GAP; gap++) {
            int gx = from.x + dx * gap, gz = from.z + dz * gap;
            // MovementParkour.java:76-82 rejects a hazardous gap floor.
            // Check every exposed column: nav_lava_bridge stopped laying
            // blocks after two and repeatedly aimed a five-block jump over
            // lava four blocks below. Leave crossing to the bridge move.
            if (kaptainwutax.tungsten.path.RouteHazards.lethalColumn(
                    world, gx, from.y, gz, scratch)) return;
            scratch.set(gx, from.y, gz);
            // the gap cells must be free at flight height
            if (!PlayerFit.passableAt(world, scratch, support + 0.5)) return;
            // landing one cell further, same level or one down
            int lx = from.x + dx * (gap + 1), lz = from.z + dz * (gap + 1);
            for (int dy = 0; dy >= -1; dy--) {
                scratch.set(lx, from.y + dy, lz);
                double top = PlayerFit.supportTop(world, scratch);
                if (Double.isNaN(top)) continue;
                if (top - support > PlayerFit.STEP_HEIGHT) continue;   // can't land higher
                if (!PlayerFit.bodyFits(world, lx + 0.5, top, lz + 0.5)) continue;
                double cost = ActionCosts.PARKOUR_ONE_BLOCK_COST * (gap + 1)
                        + ActionCosts.JUMP_PENALTY;
                // MovementParkour.java:104-117 measures distance to the landing,
                // including the last block. Without sprint it allows two air
                // cells. A backplace ends crouched and a fresh plan at the lip
                // has no approach. On nav_bridge a five-cell handoff from
                // rest stalled twice. Price the missing approach as extending
                // the bridge, keeping the jump available if building is banned.
                if (gap > 2 && (from.parent == null || from.toPlace != null)) {
                    cost += (gap - 2) * (ActionCosts.SNEAK_ONE_BLOCK_COST
                            + ActionCosts.PLACE_ONE_BLOCK_COST * TungstenConfig.get().placeCostMultiplier);
                }
                relax(map, open, from, lx, from.y + dy, lz, cost, goal, true);
                return;
            }
        }
    }

    /** Is the body able to pass through the neighbouring cell (diagonal guard)? */
    private static boolean sideClear(WorldView world, Node from, int dx, int dz,
                                     double support, BlockPos.Mutable scratch) {
        int x = from.x + dx, z = from.z + dz;
        scratch.set(x, from.y, z);
        return PlayerFit.passableAt(world, scratch, support)
                && !kaptainwutax.tungsten.path.RouteHazards.lethalColumn(world, x, from.y, z, scratch);
    }

    /** Standard A* relaxation (this is the g-cost accumulation the old search lacked). */
    private static void relax(NodeMap map, Heap open, Node from, int x, int y, int z,
                              double edgeCost, BlockPos goal, boolean viaJump) {
        relax(map, open, from, x, y, z, edgeCost, goal, viaJump, null);
    }

    private static void relax(NodeMap map, Heap open, Node from, int x, int y, int z,
                              double edgeCost, BlockPos goal, boolean viaJump,
                              List<BlockPos> toBreak) {
        relax(map, open, from, x, y, z, edgeCost, goal, viaJump, toBreak, null);
    }

    /**
     * How long a route may keep the head under water. Baritone does not go under at all
     * (MovementHelper.canWalkThrough: nothing with fluid above the feet); here a dive is a move, so it has
     * to fit in one breath. A breath is 300 ticks and GetToAirTask turns the body round when what is left
     * no longer covers the way to air, which leaves twelve strokes. Without this the planner sent post69
     * (2026-12-27) into a flooded cave with no way out within reach, and the search for air brought it
     * back to the tunnel it came from, over and over.
     */
    private static final double AIR_TICKS = 240;
    /** Moves refused because the breath would not last. */
    public static volatile int planAirless;

    private static boolean headUnderWater(WorldView w, int x, int y, int z, BlockPos.Mutable s) {
        return w != null && kaptainwutax.tungsten.helpers.BlockStateChecker.isAnyWater(
                cachedState(w, x, y + 1, z, s));
    }

    // ── G75 (2026-09-12): routes keep clear of creepers -- baritone's Avoidance, creeper grade ──
    //
    // ⛔ A FLEE THAT ENDS IS A WALK BACK INTO THE CREEPER. creeper_avoid, round 35: the chain fled
    // to twenty blocks ("FINISHED at 795 goal=fleeLive d=20"), the goto resumed and walked the
    // bot straight back at a creeper that was still following, the avoid branch re-fired at
    // twelve with the two closing at ten blocks a second, the second flee started at 3.9, and
    // the blast left 0.99 hp. Baritone prices cells near hostiles (Avoidance.java:
    // mobAvoidanceRadius 8, coefficient 1.5) so a path bends round them; this planner had no
    // notion of a mob at all. The chain publishes the creepers' positions once a tick (the
    // planner runs off the client thread and must not read entities itself); a cell inside a
    // creeper's fuse reach is refused outright, a cell inside its notice costs extra, so the
    // goto's route -- and the flee's -- bends round the creeper instead of through it.
    private static volatile double[] creeperXyz = new double[0];
    private static final double CREEPER_REFUSE_SQ = 5.0 * 5.0;
    private static final double CREEPER_PRICE_SQ = 12.0 * 12.0;
    private static final double CREEPER_PRICE_TICKS = 12.0;   // ~three walked cells, per cell inside the ring
    /** Cells refused for a creeper's fuse reach, and cells priced for its notice. */
    public static volatile int planCreeperRefused, planCreeperPriced;

    /** Client thread: the creepers the tracker knows, as x,y,z triples. */
    public static void publishCreepers(double[] xyz) {
        creeperXyz = xyz == null ? new double[0] : xyz;
    }

    /** Negative = refused; otherwise the extra cost of standing in {@code (x,y,z)}. */
    private static double creeperProximityPenalty(Node from, int x, int y, int z) {
        double[] cs = creeperXyz;
        if (cs.length == 0) return 0;
        double px = x + 0.5, py = y, pz = z + 0.5, worst = 0;
        for (int i = 0; i + 2 < cs.length; i += 3) {
            double dx = px - cs[i], dy = py - cs[i + 1], dz = pz - cs[i + 2];
            double d2 = dx * dx + dy * dy + dz * dz;
            double fx = from.x + 0.5 - cs[i], fy = from.y - cs[i + 1],
                    fz = from.z + 0.5 - cs[i + 2];
            double startSq = fx * fx + fy * fy + fz * fz;
            double vx = x - from.x, vy = y - from.y, vz = z - from.z;
            double lengthSq = vx * vx + vy * vy + vz * vz;
            double t = lengthSq == 0 ? 0 : Math.max(0, Math.min(1,
                    -(fx * vx + fy * vy + fz * vz) / lengthSq));
            double closestSq = (fx + t * vx) * (fx + t * vx)
                    + (fy + t * vy) * (fy + t * vy) + (fz + t * vz) * (fz + t * vz);
            // Never enter the exclusion ring from outside. If a creeper already
            // reached us, allow an outward edge instead of sealing every exit.
            // Check the segment too: a jump landing farther away may cross the mob.
            if (closestSq + 1.0E-7 < Math.min(startSq, CREEPER_REFUSE_SQ)
                    || (startSq < CREEPER_REFUSE_SQ && d2 <= startSq + 1.0E-7)) return -1;

            if (d2 < CREEPER_PRICE_SQ) worst = Math.max(worst, CREEPER_PRICE_TICKS);
        }
        return worst;
    }

    /**
     * Ported VERBATIM from baritone's {@code MovementHelper.avoidWalkingInto}
     * (baritone/src/main/java/baritone/pathing/movement/MovementHelper.java:420-431), minus the
     * blanket fluid clause: baritone refuses ALL fluids there, while tungsten deliberately
     * swims, so water stays traversable and only lava is refused.
     *
     * <p>WHY THIS DID NOT EXIST AND HAD TO. {@link PlayerFit} classifies a cell by its
     * COLLISION SHAPE, and lava, fire, cobweb, sweet berry, bubble column and powder snow all
     * have empty or near-empty shapes — so to every generator in this planner they were
     * indistinguishable from AIR, and magma was an ordinary floor. The planner that drives the
     * bot had no notion of a dangerous cell at all. tungsten even had the pieces already
     * (BlockStateChecker.isAnyLava, and a working predicate in CombatPathfinder.isHazard) and
     * this class called neither.
     */
    private static boolean hazardAt(WorldView w, int x, int y, int z, BlockPos.Mutable s) {
        // One definition, shared with the executors' per-tick check (RouteHazards) -- a planner and
        // an executor that disagree about what is lethal is how a "safe" route kills the body.
        return kaptainwutax.tungsten.path.RouteHazards.hazardAt(w, x, y, z, s, cachedState(w, x, y, z, s));
    }

    /**
     * A MARGIN, NOT JUST A BAN. Refusing hazardous cells is not enough: the body is 0.6 wide
     * and the walker steers towards a waypoint's centre, so walking the lane directly beside
     * magma drifts across the boundary and puts the FEET BLOCK in it for a tick. Measured on
     * nav_hazard: the planned route avoids magma (the gate fires 176 times a run) and the bot
     * still took 1.0-2.0 damage. Advancing waypoints on cell occupancy instead of a radius was
     * ported from baritone and measured NEUTRAL, which is what narrowed it to sub-block drift.
     *
     * <p>So walking NEXT TO danger is priced instead of forbidden: the search takes the lane
     * one block further out when there is one, and still crosses a narrow ledge when there is
     * not. Baritone reaches the same place from the other direction — its executor moves
     * discretely cell to cell, so it has no drift to price.
     */
    private static double hazardProximityPenalty(int x, int y, int z) {
        WorldView w = SEARCH_WORLD.get();
        if (w == null) return 0.0;
        BlockPos.Mutable s = new BlockPos.Mutable();
        // Reached only while the body itself stands in the way of the flow (LavaFront.refuses).
        if (kaptainwutax.tungsten.path.LavaFront.contains(x, y, z)) {
            return ActionCosts.WALK_ONE_BLOCK_COST * LAVA_MARGIN_MULT;
        }
        // ⛔ LAVA IS PRICED FOR WHAT A DRIFT INTO IT COSTS, NOT LIKE MAGMA (G108 nether, 2026-09-24).
        // One margin price for every hazard assumed the drift it prices costs the same everywhere.
        // It does not: a foot into magma is 1-2 health, a foot into lava in the nether is the run.
        // Measured over the nether stints after the executors gained RouteHazards: the plan held no
        // lava cell, and the entries that remained were the body ending ONE BLOCK OFF its route --
        // route-relative snapshot d1.0, d1.4, d1.0 from the nearest waypoint, under the walker and
        // the queue alike, and one of them burned to death after escaping. So a cell with lava in
        // any of its eight neighbours (feet or floor level -- the body drifts diagonally too) costs
        // what it is worth: the search takes the lane one or two blocks out whenever there is one,
        // and still crosses a lava-bound strip when nothing else reaches the goal. Other hazards
        // keep the old price, which nav_hazard measured as enough for magma.
        for (int[] d : CARDINALS) {
            if (lavaAt(w, x + d[0], y, z + d[1], s) || lavaAt(w, x + d[0], y - 1, z + d[1], s))
                return ActionCosts.WALK_ONE_BLOCK_COST * LAVA_MARGIN_MULT;
        }
        for (int[] d : DIAGONALS) {
            if (lavaAt(w, x + d[0], y, z + d[1], s) || lavaAt(w, x + d[0], y - 1, z + d[1], s))
                return ActionCosts.WALK_ONE_BLOCK_COST * LAVA_MARGIN_MULT;
        }
        for (int[] d : CARDINALS) {
            int ax = x + d[0], az = z + d[1];
            if (hazardAt(w, ax, y, az, s) || hazardAt(w, ax, y - 1, az, s)) {
                return ActionCosts.WALK_ONE_BLOCK_COST * 2.0;
            }
        }
        return 0.0;
    }

    /** How many blocks' walk a cell next to lava is worth avoiding. See hazardProximityPenalty. */
    private static final double LAVA_MARGIN_MULT = kaptainwutax.tungsten.path.RouteHazards.LAVA_MARGIN_MULT;

    private static boolean lavaAt(WorldView w, int x, int y, int z, BlockPos.Mutable s) {
        return kaptainwutax.tungsten.helpers.BlockStateChecker.isAnyLava(cachedState(w, x, y, z, s));
    }

    /** Body cell, head cell, or the surface we would stand on. */
    private static boolean hazardousDestination(int x, int y, int z) {
        WorldView w = SEARCH_WORLD.get();
        if (w == null) return false;              // not inside a search — gate is inert
        BlockPos.Mutable s = new BlockPos.Mutable();
        return hazardAt(w, x, y, z, s) || hazardAt(w, x, y + 1, z, s)
                || hazardAt(w, x, y - 1, z, s);
    }

    private static void relax(NodeMap map, Heap open, Node from, int x, int y, int z,
                              double edgeCost, BlockPos goal, boolean viaJump,
                              List<BlockPos> toBreak, List<BlockPos> toPlace) {
        // ONE GATE FOR EVERY MOVE. Every generator — step, diagonal, climb, drop, parkour,
        // bridge, pillar, swim, ladder, slime — arrives here, so refusing a hazardous
        // destination once covers all of them and cannot be forgotten in a new generator.
        if (hazardousDestination(x, y, z)) { cntHazard++; return; }
        // G75: a cell within a creeper's fuse reach is not a cell; one within its notice is dear.
        double creeper = creeperProximityPenalty(from, x, y, z);
        if (creeper < 0) { planCreeperRefused++; return; }
        if (creeper > 0) planCreeperPriced++;
        Node next = map.get(x, y, z, goal);
        double tentative = from.cost + edgeCost + hazardProximityPenalty(x, y, z) + creeper;
        if (tentative >= next.cost) return;
        double airless = 0;
        // The water follows a dig sideways and down; it does not rise into a stair cut upwards.
        boolean floods = from.airless > 0 && toBreak != null && y <= from.y;
        if (floods || headUnderWater(SEARCH_WORLD.get(), x, y, z, new BlockPos.Mutable())) {
            airless = from.airless + (toBreak == null
                    ? kaptainwutax.tungsten.path.movements.MovementSwim.STEP_COST_TICKS : edgeCost);
            if (airless > map.airLimit) { planAirless++; return; }
        }
        // A dig from under the water that comes out dry is still held on the breath it began with. post80
        // (2026-12-27) swam a flooded chamber to cut a stair out of its far wall, had to turn back for air
        // before the first block gave, and did so every fifteen seconds for ten minutes.
        else if (from.airless > 0 && toBreak != null && from.airless + edgeCost > map.airLimit) {
            planAirless++;
            return;
        }
        next.airless = airless;
        next.cost = tentative;
        next.combined = tentative + next.heuristic * map.weight;
        next.parent = from;
        next.viaJump = viaJump;
        next.toBreak = toBreak;
        next.toPlace = toPlace;
        next.placedDepth = from.placedDepth + (toPlace == null ? 0 : toPlace.size());
        next.brokenDepth = from.brokenDepth + (toBreak == null ? 0 : toBreak.size());
        // Judged at GENERATION, as baritone does: a dug cell that is never popped within the
        // budget still counts as the best partial for a greedy coefficient (see PARTIAL_COEFS).
        PARTIAL.get().offer(next, tentative);
        if (next.isOpen()) open.update(next); else open.insert(next);
    }

    // ── containers (no external deps: tungsten has no fastutil) ──────────────

    /** Open-addressing long->Node map; one node object per cell per search. */
    private static final class NodeMap {
        double weight = HEURISTIC;
        double airLimit = Double.POSITIVE_INFINITY;
        private long[] keys = new long[1 << 14];
        private Node[] vals = new Node[1 << 14];
        private int size;

        private static long key(int x, int y, int z) {
            return ((long) (x & 0x3FFFFFF) << 38) | ((long) (y & 0xFFF) << 26) | (z & 0x3FFFFFF);
        }

        Node get(int x, int y, int z, BlockPos goal) {
            long k = key(x, y, z) + 1;      // 0 marks an empty slot
            int mask = keys.length - 1;
            int i = (int) ((k * 0x9E3779B97F4A7C15L) >>> 40) & mask;
            while (keys[i] != 0) {
                if (keys[i] == k) return vals[i];
                i = (i + 1) & mask;
            }
            CellHeuristic ch = CELL_HEURISTIC.get();
            Node n = new Node(x, y, z, ch != null ? ch.h(x, y, z) : octile(x, y, z, goal));
            keys[i] = k;
            vals[i] = n;
            if (++size * 2 > keys.length) grow();
            return n;
        }

        private void grow() {
            long[] ok = keys; Node[] ov = vals;
            keys = new long[ok.length << 1];
            vals = new Node[ov.length << 1];
            int mask = keys.length - 1;
            for (int j = 0; j < ok.length; j++) {
                if (ok[j] == 0) continue;
                int i = (int) ((ok[j] * 0x9E3779B97F4A7C15L) >>> 40) & mask;
                while (keys[i] != 0) i = (i + 1) & mask;
                keys[i] = ok[j];
                vals[i] = ov[j];
            }
        }
    }

    /** G73: how far the body drops for free before every further block toward a goal below is a
     *  dig, and what a dug block costs in walked blocks (23 ticks against 4.6). */
    private static final int FREE_FALL_BLOCKS = 3;
    private static final double DIG_DOWN_WALKS_PER_BLOCK = 5.0;

    /**
     * Octile distance: the estimate for 8-way movement, in walked blocks.
     *
     * <p>⛔ A GOAL FAR BELOW IS PRICED AS THE DIG IT IS (G73, 2026-09-12). The vertical term used to
     * be one walked block per block of height, which is admissible and useless for a goal under
     * rock: an iron ore seven blocks straight down costs seven digs (about 160 ticks) and the
     * estimate promised twenty-five, so A* opened a disc of surface cells forty blocks wide before
     * the dug column could ever be popped -- the 23:13 recording: "the search toward a goal 7
     * below spent its budget (6784 nodes, 252 ms)" a hundred times in seven minutes, the bot
     * standing on top of the ore. Baritone's GoalBlock prices descent as a fall too, and gets
     * away with it because its search is fast enough to pay for the disc; this one is not. So
     * below a free fall the vertical term is a dig's worth of walks per block: the estimate is no
     * longer an underestimate where a cheaper way down happens to exist (a nearby stair), and
     * the search may dig where it could have walked, which is what a player does at an ore under
     * the feet anyway. Climbing keeps the plain term; the planner's climbs are priced by their
     * own moves.
     */
    // Point estimate in walked blocks, shared with composite condition goals.
    public static double pointEstimate(int x, int y, int z, BlockPos goal) {
        return octile(x, y, z, goal);
    }

    private static double octile(int x, int y, int z, BlockPos goal) {
        if (goal == null) return 0.0;
        int dx = Math.abs(x - goal.getX());
        int dz = Math.abs(z - goal.getZ());
        int dy = Math.abs(y - goal.getY());
        int straight, diagonal;
        if (dx < dz) { straight = dz - dx; diagonal = dx; }
        else { straight = dx - dz; diagonal = dz; }
        double vertical = dy;
        int below = y - goal.getY();
        if (below > FREE_FALL_BLOCKS) {
            vertical = FREE_FALL_BLOCKS + (below - FREE_FALL_BLOCKS) * DIG_DOWN_WALKS_PER_BLOCK;
        }
        return diagonal * SQRT2 + straight + vertical;
    }

    /** Array binary heap with decrease-key via the node's stored position. */
    private static final class Heap {
        private Node[] array = new Node[1024];
        private int size;

        boolean isEmpty() { return size == 0; }
        int count() { return size; }

        void insert(Node value) {
            if (size + 1 >= array.length) {
                Node[] bigger = new Node[array.length << 1];
                System.arraycopy(array, 0, bigger, 0, array.length);
                array = bigger;
            }
            int index = ++size;
            array[index] = value;
            value.heapPosition = index;
            siftUp(index);
        }

        void update(Node value) { siftUp(value.heapPosition); }

        Node removeLowest() {
            Node result = array[1];
            result.heapPosition = -1;
            Node last = array[size];
            array[1] = last;
            array[size--] = null;
            if (size > 0) {
                last.heapPosition = 1;
                siftDown(1);
            }
            return result;
        }

        private void siftUp(int index) {
            Node value = array[index];
            while (index > 1) {
                int parent = index >>> 1;
                if (array[parent].combined <= value.combined) break;
                array[index] = array[parent];
                array[index].heapPosition = index;
                index = parent;
            }
            array[index] = value;
            value.heapPosition = index;
        }

        private void siftDown(int index) {
            Node value = array[index];
            while (true) {
                int child = index << 1;
                if (child > size) break;
                if (child + 1 <= size && array[child + 1].combined < array[child].combined) child++;
                if (array[child].combined >= value.combined) break;
                array[index] = array[child];
                array[index].heapPosition = index;
                index = child;
            }
            array[index] = value;
            value.heapPosition = index;
        }
    }

    /**
     * Move a start cell with no floor onto the cell that actually supports the body -- the
     * footprint cells the collision box overlaps first, then straight down to where it is
     * about to land. Returns the input unchanged when it already has support, when the cell
     * is water or a ladder (both unstandable on purpose, with their own move generator), or
     * when nothing better is found.
     */
    private static BlockPos snapStartToSupport(WorldView world, BlockPos start, StartState startState) {
        BlockPos.Mutable m = new BlockPos.Mutable();
        m.set(start);
        if (!Double.isNaN(PlayerFit.supportTop(world, m))) return start;
        if (isWater(world, start.getX(), start.getY(), start.getZ(), m)
                || isLadder(world, start.getX(), start.getY(), start.getZ(), m)) return start;
        net.minecraft.util.math.Box box = startState.boundingBox();
        if (box != null) {
            double[][] corners = {
                {box.minX, box.minZ}, {box.minX, box.maxZ},
                {box.maxX, box.minZ}, {box.maxX, box.maxZ},
            };
            BlockPos best = null;
            double bestDist = Double.MAX_VALUE;
            for (double[] c : corners) {
                BlockPos cand = BlockPos.ofFloored(c[0], start.getY(), c[1]);
                if (cand.equals(start)) continue;
                m.set(cand);
                if (Double.isNaN(PlayerFit.supportTop(world, m))) continue;
                double d = cand.toCenterPos().squaredDistanceTo(startState.position());
                if (d < bestDist) { bestDist = d; best = cand; }
            }
            if (best != null) return best;
        }
        for (int dy = 1; dy <= 8; dy++) {
            BlockPos cand = start.down(dy);
            m.set(cand);
            if (!Double.isNaN(PlayerFit.supportTop(world, m))) return cand;
        }
        return start;
    }
}
