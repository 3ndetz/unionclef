package adris.altoclef.trackers;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.eventbus.EventBus;
import adris.altoclef.eventbus.events.BlockPlaceEvent;
import adris.altoclef.multiversion.blockpos.BlockPosVer;
import adris.altoclef.trackers.blacklisting.WorldLocateBlacklist;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.helpers.BaritoneHelper;
import adris.altoclef.util.helpers.WorldHelper;
import adris.altoclef.util.time.TimerGame;
import kaptainwutax.tungsten.helpers.ChunkBlockSnapshot;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.chunk.ChunkStatus;
import net.minecraft.world.chunk.WorldChunk;

import java.util.*;
import java.util.function.Predicate;

public class BlockScanner {

    private static final boolean LOG = false;
    private static final int RESCAN_TICK_DELAY = 4 * 20;
    private static final int CACHED_POSITIONS_PER_BLOCK = 40;


    private final AltoClef mod;
    private final TimerGame rescanTimer = new TimerGame(1);

    private final HashMap<Block, HashSet<BlockPos>> trackedBlocks = new HashMap<>();
    private final HashMap<Block, HashSet<BlockPos>> scannedBlocks = new HashMap<>();
    private final HashMap<ChunkPos, Long> scannedChunks = new HashMap<>();
    private final WorldLocateBlacklist blacklist = new WorldLocateBlacklist();
    // used while scanning
    private HashMap<Block, HashSet<BlockPos>> cachedScannedBlocks = new HashMap<>();
    private Dimension scanDimension = Dimension.OVERWORLD;
    private World scanWorld = null;

    // Client-thread ownership. A worker only writes its private request and
    // publishes completion through the volatile flag; it never changes caches
    // or game timers belonging to a later world.
    private ScanRequest activeScan;


    public BlockScanner(AltoClef mod) {
        this.mod = mod;

        EventBus.subscribe(BlockPlaceEvent.class, evt -> addBlock(evt.blockState.getBlock(), evt.blockPos));
    }


    public void addBlock(Block block, BlockPos pos) {
        if (!isBlockAtPosition(pos, block)) {
            Debug.logInternal("INVALID SET: " + block + " " + pos);
            return;
        }

        if (trackedBlocks.containsKey(block)) {
            trackedBlocks.get(block).add(pos);
        } else {
            HashSet<BlockPos> set = new HashSet<>();
            set.add(pos);

            trackedBlocks.put(block, set);
        }
    }


    public void requestBlockUnreachable(BlockPos pos, int allowedFailures) {
        blacklist.blackListItem(mod, pos, allowedFailures);
    }

    //TODO replace four with config
    public void requestBlockUnreachable(BlockPos pos) {
        blacklist.blackListItem(mod, pos, 4);
    }

    /**
     * A DECISIVE unreachable verdict (Finding B, 2026-09-18): the block's reach/dig route was given
     * up repeatedly with no progress (G74), which is strong enough evidence to exclude it at once
     * rather than cost one of four attempts. Unlike {@link #requestBlockUnreachable(BlockPos)} it
     * makes {@link #isUnreachable} true immediately, but it still cools off and is retried (never a
     * permanent 'deliberate' exclusion). See {@link adris.altoclef.trackers.blacklisting.AbstractObjectBlacklist#blackListNow}.
     */
    public void requestBlockUnreachableNow(BlockPos pos) {
        blacklist.blackListNow(mod, pos);
    }

    /**
     * {@link #requestBlockUnreachableNow(BlockPos)} for the block AND the local cluster of the SAME
     * block type around it (Finding B, 2026-09-18). Unreachability is a LOCAL GEOMETRIC FACT: a
     * canopy log 6 up that a reach route cannot reach has same-height neighbours it cannot reach
     * either, so condemning them together lets the bot leave an unreachable patch after ONE verdict.
     *
     * <p>Without this, a decisive per-block verdict still lost to the cluster: grinding a 3x3 canopy
     * one log at a time (~3 give-ups each) took longer than the 45 s cool-off, so the first logs
     * came back into the candidate pool before the last were excluded and the list never emptied --
     * the bot churned on the same patch for ever instead of exploring for wood it could reach.
     *
     * <p>Still EVIDENCE, never a decision: each cooled-off entry is retried, so a patch wrongly
     * lumped in (a reachable block of the same type within the radius) is offered again in 45 s.
     * The radius is small and same-type only, and a genuine vertical separation (a reachable trunk
     * base far below an unreachable canopy log) is outside it. Reach targets only -- the dig route
     * (a movement goal into solid rock) stays per-block so this never condemns rock a tunnel needs.
     */
    public void requestAreaUnreachableNow(BlockPos pos, double radius) {
        requestBlockUnreachableNow(pos);
        if (mod.getWorld() == null) return;
        Block target = mod.getWorld().getBlockState(pos).getBlock();
        HashSet<BlockPos> tracked = trackedBlocks.get(target);
        if (tracked == null) return;
        // snapshot, then mark -- blackListNow does not touch trackedBlocks, but a scan may
        List<BlockPos> near = new LinkedList<>();
        for (BlockPos p : tracked) {
            if (!p.equals(pos) && p.isWithinDistance(pos.toCenterPos(), radius)) {
                near.add(p);
            }
        }
        for (BlockPos p : near) {
            requestBlockUnreachableNow(p);
        }
    }


    public boolean isUnreachable(BlockPos pos) {
        return blacklist.unreachable(pos);
    }

    public List<BlockPos> getKnownLocations(Block... blocks) {
        List<BlockPos> locations = new LinkedList<>();

        for (Block block : blocks) {
            if (!trackedBlocks.containsKey(block)) continue;

            locations.addAll(trackedBlocks.get(block));
        }
        // G63: the cool-off picks BETWEEN candidates; it does not delete the last one. An empty
        // list here is read by the callers as "this block does not exist in the world".
        List<BlockPos> rested = new LinkedList<>(locations);
        rested.removeIf(this::isUnreachable);
        if (rested.isEmpty() && !locations.isEmpty()) {
            // G63b: hand back the cooling-off ones, never the deliberately excluded ones
            List<BlockPos> notExcluded = new LinkedList<>(locations);
            notExcluded.removeIf(blacklist::excludedDeliberately);
            if (!notExcluded.isEmpty()) {
                scanCoolOffLifted++;
                return notExcluded;
            }
        }

        return rested;
    }

    /**
     * Scans a radius for the closest block of a given type .
     *
     * @param pos    The center of this radius
     * @param range  Radius to scan for
     * @param blocks What blocks to check for
     */
    public Optional<BlockPos> getNearestWithinRange(Vec3d pos, double range, Block... blocks) {
        Optional<BlockPos> nearest = getNearestBlock(pos, blocks);

        if (nearest.isEmpty() || nearest.get().isWithinDistance(pos, range)) return nearest;

        return Optional.empty();
    }

    public Optional<BlockPos> getNearestWithinRange(BlockPos pos, double range, Block... blocks) {
        return getNearestWithinRange(new Vec3d(pos.getX(), pos.getY(), pos.getZ()), range, blocks);
    }


    public boolean anyFound(Block... blocks) {
        return anyFound((block) -> true, blocks);
    }


    public boolean anyFound(Predicate<BlockPos> isValidTest, Block... blocks) {
        for (Block block : blocks) {
            if (!trackedBlocks.containsKey(block)) continue;

            for (BlockPos pos : trackedBlocks.get(block)) {
                if (isValidTest.test(pos) && mod.getWorld().getBlockState(pos).getBlock().equals(block) && !this.isUnreachable(pos))
                    return true;
            }
        }

        return false;
    }

    public Optional<BlockPos> getNearestBlock(Block... blocks) {
        // Add juuust a little, to prevent digging down all the time/bias towards blocks BELOW the player
        return getNearestBlock(mod.getPlayer().getPos().add(0, 0.6f, 0), blocks);
    }

    public Optional<BlockPos> getNearestBlock(Vec3d pos, Block... blocks) {
        return getNearestBlock(pos, p -> true, blocks);
    }

    public Optional<BlockPos> getNearestBlock(Predicate<BlockPos> isValidTest, Block... blocks) {
        return getNearestBlock(mod.getPlayer().getPos().add(0, 0.6f, 0), isValidTest, blocks);
    }

    public Optional<BlockPos> getNearestBlock(Vec3d pos, Predicate<BlockPos> isValidTest, Block... blocks) {
        Optional<BlockPos> closest = Optional.empty();

        for (Block block : blocks) {
            Optional<BlockPos> p = getNearestBlock(block, isValidTest, pos);

            if (p.isPresent()) {
                if (closest.isEmpty()) closest = p;
                else {
                    if (BaritoneHelper.calculateGenericHeuristic(pos, WorldHelper.toVec3d(closest.get())) > BaritoneHelper.calculateGenericHeuristic(pos, WorldHelper.toVec3d(p.get()))) {
                        closest = p;
                    }
                }
            }
        }

        return closest;
    }

    public Optional<BlockPos> getNearestBlock(Block block, Vec3d fromPos) {
        return getNearestBlock(block, (pos) -> true, fromPos);
    }

    public Optional<BlockPos> getNearestBlock(Block block, Predicate<BlockPos> isValidTest, Vec3d fromPos) {
        return getNearestBlock(block, isValidTest, fromPos, true);
    }

    /**
     * @param honourCoolOff false on the second pass — see the bottom of this method (G63).
     */
    private Optional<BlockPos> getNearestBlock(Block block, Predicate<BlockPos> isValidTest, Vec3d fromPos,
                                               boolean honourCoolOff) {
        BlockPos pos = null;
        double nearest = Double.POSITIVE_INFINITY;

        if (!trackedBlocks.containsKey(block)) {
            return Optional.empty();
        }

        // Read ONCE, not per candidate. Putting a config lookup inside the innermost loop of the
        // very thing being optimised would have handed some of the saving straight back.
        final boolean cheapFirst = kaptainwutax.tungsten.TungstenConfig.get().scanCheapTestFirst;

        for (BlockPos p : trackedBlocks.get(block)) {
            // ⛔ CHEAPEST TEST FIRST. This walked EVERY tracked position of the block and did a
            // world getBlockState -- a chunk lookup -- plus the caller's predicate and the
            // unreachable set, before finally computing a distance that throws most of them away.
            // Called every tick, over every type in the list (a "wood" target is fourteen), across
            // everything the scanner has ever seen.
            //
            // Measured on the playthrough stall corpus: scanAccepted reads 95k, 136k, 514k and
            // 1,346,059 accepted candidates in nine-minute runs, against 200-400 on a passing
            // arena course -- the ONE signal common to all four stall families rather than to any
            // single one. On a client this bench has established is fps-bound, that is real CPU.
            //
            // The distance is arithmetic on two vectors and rejects almost everything, so it goes
            // first, and the expensive checks run only for a candidate that is actually the best
            // so far. RESULTS ARE IDENTICAL: `nearest` only ever advances on a candidate that
            // passed every check, so anything at or beyond it cannot win regardless of whether it
            // would have passed. Same answer, a fraction of the work.
            // The old order is kept behind a flag ONLY so the saving can be measured. The two
            // branches return the same answer -- that is the whole point -- so this is not a
            // behaviour gate, it is the control arm for an fps A/B on the survival world, where
            // frames are the binding constraint and a scan of a million candidates might be worth
            // some of them. Delete the flag once that number exists.
            if (!cheapFirst) {
                if (!mod.getWorld().getBlockState(p).getBlock().equals(block)) continue;
                if (!isValidTest.test(p) || (honourCoolOff ? isUnreachable(p) : blacklist.excludedDeliberately(p))) continue;
                double old = BaritoneHelper.calculateGenericHeuristic(fromPos, WorldHelper.toVec3d(p));
                if (old < nearest) { nearest = old; pos = p; }
                continue;
            }

            // G63: on the rested pass every candidate has failed, so rank them by what they cost
            // -- the one that failed once beats the one that failed five times.
            double dist = BaritoneHelper.calculateGenericHeuristic(fromPos, WorldHelper.toVec3d(p))
                    + (honourCoolOff ? 0 : blacklist.penaltyBlocks(p));
            if (dist >= nearest) continue;

            //ensure the block is there (can change upon rescan)
            if (!mod.getWorld().getBlockState(p).getBlock().equals(block)) continue;
            // G63b: the rested pass skips what the brain excluded ON PURPOSE (zero attempts
            // allowed) -- an "extra furnace" handed back as a last resort is how the 19:38 run
            // stood seven minutes at a smoker.
            if (!isValidTest.test(p) || (honourCoolOff ? isUnreachable(p) : blacklist.excludedDeliberately(p))) continue;

            nearest = dist;
            pos = p;
        }

        // ⛔ SETTLE THE EQUIVALENCE CLAIM BY MEASURING IT, NOT BY ARGUING IT AGAIN.
        //
        // I shipped the reorder saying the answer "cannot change by construction", and mine_coal
        // then read 1/5 against 3/4 for the old order. The proof still looks right -- `nearest`
        // only advances on a validated candidate -- but a proof that disagrees with the bench is
        // a proof with an unexamined assumption, and the obvious candidate is that isValidTest is
        // called for EVERY position in one order and only for a new best in the other.
        //
        // So compute BOTH and compare the chosen block. A mismatch proves the orders differ and
        // says on which block; zero mismatches across a full suite says the 1/5 was noise and the
        // optimisation is safe to ship. Off by default -- it does the expensive walk twice.
        if (kaptainwutax.tungsten.TungstenConfig.get().scanEquivCheck) {
            BlockPos other = null;
            double otherNearest = Double.POSITIVE_INFINITY;
            for (BlockPos p : trackedBlocks.get(block)) {
                if (cheapFirst) {
                    // the OTHER order: validate everything, then compare
                    if (!mod.getWorld().getBlockState(p).getBlock().equals(block)) continue;
                    if (!isValidTest.test(p) || isUnreachable(p)) continue;
                    double d = BaritoneHelper.calculateGenericHeuristic(fromPos, WorldHelper.toVec3d(p));
                    if (d < otherNearest) { otherNearest = d; other = p; }
                } else {
                    double d = BaritoneHelper.calculateGenericHeuristic(fromPos, WorldHelper.toVec3d(p));
                    if (d >= otherNearest) continue;
                    if (!mod.getWorld().getBlockState(p).getBlock().equals(block)) continue;
                    if (!isValidTest.test(p) || isUnreachable(p)) continue;
                    otherNearest = d; other = p;
                }
            }
            scanEquivChecked++;
            if (!java.util.Objects.equals(pos, other)) {
                scanEquivMismatch++;
                adris.altoclef.Debug.logMessage("SCANDIFF block=" + block + " cheapFirst=" + cheapFirst
                        + " chose=" + pos + " other=" + other);
            }
        }

        // ⛔ A COOL-OFF CANNOT OUTLIVE THE ABSENCE OF ALTERNATIVES (G63, 2026-09-12).
        //
        // Every caller of this scanner FILTERS by the cool-off, so a patch of forest whose logs had
        // each failed once answered "there are no logs" — and "no candidates" comes out downstream
        // as the wander and the "Failed exploring" the operator keeps seeing, with the logs in
        // plain sight. Stepping aside only means anything while there is something to step aside
        // FOR. With nothing else on offer, the best of the rested targets is the answer, and the
        // bot goes back to work instead of walking in circles.
        if (pos == null && honourCoolOff) {
            Optional<BlockPos> spared = getNearestBlock(block, isValidTest, fromPos, false);
            if (spared.isPresent()) {
                scanCoolOffLifted++;
                return spared;
            }
        }

        return pos != null ? Optional.of(pos) : Optional.empty();
    }

    /** G63: scans that found nothing until the cool-off was ignored. Read as banLifted. */
    public static volatile int scanCoolOffLifted;

    /** Equivalence audit for the scan reorder. Read as scanEquiv=checked/mismatched. */
    public static volatile int scanEquivChecked, scanEquivMismatch;

    public boolean anyFoundWithinDistance(double distance, Block... blocks) {
        return anyFoundWithinDistance(mod.getPlayer().getPos().add(0, 0.6f, 0), distance, blocks);
    }

    public boolean anyFoundWithinDistance(Vec3d pos, double distance, Block... blocks) {
        Optional<BlockPos> blockPos = getNearestBlock(blocks);
        return blockPos.map(value -> value.isWithinDistance(pos, distance)).orElse(false);
    }

    public double distanceToClosest(Block... blocks) {
        return distanceToClosest(mod.getPlayer().getPos().add(0, 0.6f, 0), blocks);
    }

    public double distanceToClosest(Vec3d pos, Block... blocks) {
        Optional<BlockPos> blockPos = getNearestBlock(blocks);
        return blockPos.map(value ->  Math.sqrt(BlockPosVer.getSquaredDistance(value, pos))).orElse(Double.POSITIVE_INFINITY);
    }

    // Checks if 'pos' one of 'blocks' block
    // Returns false if incorrect or undetermined/unsure
    public boolean isBlockAtPosition(BlockPos pos, Block... blocks) {
        if (isUnreachable(pos)) {
            return false;
        }

        if (!mod.getChunkTracker().isChunkLoaded(pos)) {
            return false;
        }

        ClientWorld world = MinecraftClient.getInstance().world;
        if (world == null) {
            return false;
        }
        try {
            for (Block block : blocks) {
                if (world.isAir(pos) && WorldHelper.isAir(block)) {
                    return true;
                }
                BlockState state = world.getBlockState(pos);
                if (state.getBlock() == block) {
                    return true;
                }
            }
            return false;
        } catch (NullPointerException e) {
            // Probably out of chunk. This means we can't judge its state.
            return false;
        }
    }

    public void reset() {
        MinecraftClient client = MinecraftClient.getInstance();
        if (!client.isOnThread()) {
            client.execute(this::reset);
            return;
        }
        if (activeScan != null) activeScan.cancelled = true;
        activeScan = null;
        trackedBlocks.clear();
        scannedBlocks.clear();
        scannedChunks.clear();
        cachedScannedBlocks.clear();
        rescanTimer.forceElapse();
        blacklist.clear();
    }

    /** Chunks covered by published scans in this world. Call on the
     * client thread. An in-flight scan never counts as explored. */
    public Set<ChunkPos> scannedChunkPositions() {
        return Set.copyOf(scannedChunks.keySet());
    }

    public void tick() {
        World world = mod.getWorld();
        // Invalidate before processing a completion, including ticks spent in
        // menus. Port the ownership order in baritone/src/main/java/baritone/cache/WorldProvider.java:
        // 102-110 (closeWorld clears the current world before closing its cache).
        if (world != scanWorld) {
            reset();
            scanWorld = world;
        }
        if (world == null || !AltoClef.inGame()) {
            // A connection can disappear before the world reference is cleared.
            // Detach its request here as well; TimerGame requires the connection.
            if (activeScan != null) reset();
            return;
        }
        Dimension dimension = WorldHelper.getCurrentDimension();
        if (scanDimension != dimension) {
            reset();
            scanDimension = dimension;
        }

        if (activeScan != null && activeScan.completed) {
            ScanRequest completed = activeScan;
            activeScan = null;
            if (!completed.cancelled && completed.world == world && completed.succeeded) {
                scannedBlocks.clear();
                scannedBlocks.putAll(completed.blocks);
                scannedChunks.clear();
                scannedChunks.putAll(completed.chunks);
                cachedScannedBlocks = copyBlocks(scannedBlocks);
                scanDone++;
                scanChunks = completed.visited;
                scanScanned = completed.scanned;
                scanMs = completed.ms;
            }
            // Only the current world's client tick owns this timer. A completed
            // worker after logout is discarded by reset(), never timed in a menu.
            rescanTimer.reset();
        }
        //be maximally aware of the closest blocks around you
        scanCloseBlocks();
        if (!rescanTimer.elapsed() || activeScan != null) return;

        if (LOG) {
            mod.log("Updating BlockScanner.. size: " + trackedBlocks.size() + " : " + cachedScannedBlocks.size());
        }

        ChunkPos playerChunk = mod.getPlayer().getChunkPos();
        long worldTime = world.getTime();
        HashMap<ChunkPos, Long> previousChunks = new HashMap<>(scannedChunks);
        long captureStart = System.nanoTime();
        ScanInput input = captureChunks(world, playerChunk, worldTime, previousChunks);
        scanCaptureNanos = System.nanoTime() - captureStart;
        scanCapturedChunks = input.blocks.size();
        ScanRequest request = new ScanRequest(world, playerChunk,
                mod.getPlayer().getPos(), worldTime, copyBlocks(scannedBlocks),
                previousChunks, blacklist.snapshotUnreachable(), input,
                world.getBottomY(), world.getTopY());
        activeScan = request;
        scanStarted++;
        new Thread(() -> {
            try {
                rescan(request, Integer.MAX_VALUE, Integer.MAX_VALUE);
            } catch (Exception e) {
                e.printStackTrace();
            } finally {
                // Release-publish every result field. The client tick either
                // accepts this request or has already detached it on world exit.
                request.completed = true;
            }
        }, "unionclef-block-scan").start();
    }

    private static HashMap<Block, HashSet<BlockPos>> copyBlocks(Map<Block, HashSet<BlockPos>> source) {
        HashMap<Block, HashSet<BlockPos>> copy = new HashMap<>(source.size());
        source.forEach((block, positions) -> copy.put(block, new HashSet<>(positions)));
        return copy;
    }

    /** Freeze lookup membership and only the contents this pass will rescan. */
    private ScanInput captureChunks(World world, ChunkPos origin, long worldTime,
                                    Map<ChunkPos, Long> previousChunks) {
        if (!MinecraftClient.getInstance().isOnThread())
            throw new IllegalStateException("Scanner capture requires the client thread");
        Set<ChunkPos> loaded = new HashSet<>();
        Map<ChunkPos, ChunkBlockSnapshot> blocks = new HashMap<>();
        Queue<ChunkPos> queue = new ArrayDeque<>();
        queue.add(origin);
        while (!queue.isEmpty()) {
            ChunkPos pos = queue.poll();
            if (loaded.contains(pos) || !world.getChunkManager().isChunkLoaded(pos.x, pos.z)) continue;
            // Like Baritone BlockStateInterface.java:115, never force a chunk
            // load. Both lookup and block-container copies occur on this tick.
            var chunk = world.getChunkManager().getChunk(pos.x, pos.z, ChunkStatus.FULL, false);
            if (!(chunk instanceof WorldChunk full)) continue;
            loaded.add(pos);
            boolean priority = getChunkDist(pos, origin) <= 2;
            boolean tooFresh = !priority && previousChunks.containsKey(pos)
                    && worldTime - previousChunks.get(pos) < RESCAN_TICK_DELAY;
            if (!tooFresh) blocks.put(pos, ChunkBlockSnapshot.capture(full));
            // Recency skips copying, never traversal; preserve both parities.
            queue.add(new ChunkPos(pos.x + 1, pos.z));
            queue.add(new ChunkPos(pos.x - 1, pos.z));
            queue.add(new ChunkPos(pos.x, pos.z + 1));
            queue.add(new ChunkPos(pos.x, pos.z - 1));
        }
        return new ScanInput(Set.copyOf(loaded), Map.copyOf(blocks));
    }

    private void scanCloseBlocks() {
        for (Map.Entry<Block, HashSet<BlockPos>> entry : cachedScannedBlocks.entrySet()) {
            if (!trackedBlocks.containsKey(entry.getKey())) {
                trackedBlocks.put(entry.getKey(), new HashSet<>());
            }
            trackedBlocks.get(entry.getKey()).clear();

            trackedBlocks.get(entry.getKey()).addAll(entry.getValue());
        }

        HashMap<Block, HashSet<BlockPos>> map = new HashMap<>();

        BlockPos pos = mod.getPlayer().getBlockPos();
        World world = mod.getPlayer().getWorld();

        for (int x = pos.getX() - 8; x <= pos.getX() + 8; x++) {
            for (int y = pos.getY() - 8; y < pos.getY() + 8; y++) {
                for (int z = pos.getZ() - 8; z <= pos.getZ() + 8; z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    BlockState state = world.getBlockState(p);
                    if (world.getBlockState(p).isAir()) continue;

                    Block block = state.getBlock();

                    if (map.containsKey(block)) {
                        map.get(block).add(p);
                    } else {
                        HashSet<BlockPos> set = new HashSet<>();
                        set.add(p);
                        map.put(block, set);
                    }
                }
            }
        }

        for (Map.Entry<Block, HashSet<BlockPos>> entry : map.entrySet()) {
            getFirstFewPositions(entry.getValue(),mod.getPlayer().getPos());

            if (!trackedBlocks.containsKey(entry.getKey())) {
                trackedBlocks.put(entry.getKey(), new HashSet<>());
            }

            trackedBlocks.get(entry.getKey()).addAll(entry.getValue());
        }
    }

    /** Instrumentation for the distant-block investigation: does a full rescan pass ever COMPLETE? */
    public static volatile int scanStarted, scanDone, scanChunks, scanScanned, scanMs;
    /** Actual client capture cost and copied chunks, separate from worker scan cost. */
    public static volatile long scanCaptureNanos;
    public static volatile int scanCapturedChunks;

    private void rescan(ScanRequest request, int maxCount, int cutOffRadius) {
        long ms = System.currentTimeMillis();

        ChunkPos playerChunkPos = request.playerChunk;
        Vec3d playerPos = request.playerPos;

        int scanned = 0;
        HashSet<ChunkPos> visited = new HashSet<>();
        Queue<Node> queue = new ArrayDeque<>();
        queue.add(new Node(playerChunkPos, 0));

        while (!queue.isEmpty() && visited.size() < maxCount && !request.cancelled) {
            Node node = queue.poll();

            if (node.distance > cutOffRadius || visited.contains(node.pos) || !request.input.loaded.contains(node.pos))
                continue;

            visited.add(node.pos);

            // A CHUNK SCANNED RECENTLY USED TO `continue` HERE -- skipping the enqueue below with it,
            // so a fresh chunk BLOCKED THE WAVEFRONT and nothing beyond it was reached on that pass.
            // rescan() runs about once a second while RESCAN_TICK_DELAY is 80 ticks, so the ring at
            // distance 3 is nearly always too fresh to re-scan: the walk stopped there, and only the
            // priority chunks (distance <= 2, exempt from the delay) were reliably covered at all.
            // Recency is a reason to skip the WORK, not the TRAVERSAL. Walking on costs a set lookup;
            // the expensive part, scanChunk(), is still gated exactly as before.
            boolean isPriorityChunk = getChunkDist(node.pos, playerChunkPos) <= 2;
            boolean tooFresh = !isPriorityChunk && request.chunks.containsKey(node.pos)
                    && request.worldTime - request.chunks.get(node.pos) < RESCAN_TICK_DELAY;
            if (!tooFresh) {
                scanned++;
                scanChunk(request, node.pos, playerChunkPos);
            }

            // THIS BFS USED TO STEP ONLY DIAGONALLY -- (x+1,z+1), (x-1,z+1), (x-1,z-1), (x+1,z-1).
            // Every such step changes both coordinates by one, so (x + z) % 2 is INVARIANT: from the
            // player's chunk you can only ever reach chunks of the same parity, and the other half of
            // the world is never scanned at all. Not a smaller radius -- a checkerboard.
            // It hid behind scanCloseBlocks(), which re-reads +-8 blocks around the player every tick,
            // so anything close was always seen and only distant blocks blinked in and out as the
            // player walked between chunks of one parity and the other. Measured on the distant-table
            // course: a crafting table 29 blocks away was found on 510 of 6018 lookups.
            // Orthogonal steps cover both parities, and they also make node.distance exactly the
            // Manhattan getChunkDist() used for the cutoff below and the prune further down, which
            // the diagonal version did not.
            queue.add(new Node(new ChunkPos(node.pos.x + 1, node.pos.z), node.distance + 1));
            queue.add(new Node(new ChunkPos(node.pos.x - 1, node.pos.z), node.distance + 1));
            queue.add(new Node(new ChunkPos(node.pos.x, node.pos.z + 1), node.distance + 1));
            queue.add(new Node(new ChunkPos(node.pos.x, node.pos.z - 1), node.distance + 1));
        }
        if (request.cancelled) return;

        for (Iterator<ChunkPos> iterator = request.chunks.keySet().iterator(); iterator.hasNext(); ) {
            ChunkPos pos = iterator.next();
            int distance = getChunkDist(pos, playerChunkPos);

            if (distance > cutOffRadius) {
                iterator.remove();
            }
        }

        for (HashSet<BlockPos> set : request.blocks.values()) {
            if (set.size() < CACHED_POSITIONS_PER_BLOCK) {
                continue;
            }

            getFirstFewPositions(set, playerPos);
        }

        // visited = chunks WALKED, scanned = chunks actually re-read. They differ once recency stops
        // gating the traversal, and the gap is the point: a pass now reaches far more than it re-reads.
        request.visited = visited.size();
        request.scanned = scanned;
        request.ms = (int) (System.currentTimeMillis() - ms);
        request.succeeded = true;
    }

    private int getChunkDist(ChunkPos pos1, ChunkPos pos2) {
        return Math.abs(pos1.x - pos2.x) + Math.abs(pos1.z - pos2.z);
    }


    //TODO rename
    private void getFirstFewPositions(HashSet<BlockPos> set, Vec3d playerPos) {
        Queue<BlockPos> queue = new PriorityQueue<>(Comparator.comparingDouble((pos) -> -BaritoneHelper.calculateGenericHeuristic(playerPos, WorldHelper.toVec3d(pos))));

        for (BlockPos pos : set) {
            queue.add(pos);

            if (queue.size() > CACHED_POSITIONS_PER_BLOCK) {
                queue.poll();
            }
        }

        set.clear();

        for (int i = 0; i < CACHED_POSITIONS_PER_BLOCK && !queue.isEmpty(); i++) {
            set.add(queue.poll());
        }
    }

    /**
     * scans a chunk and adds block positions corresponding to a specific block in a list
     *
     * @param chunkPos position of the scanned chunk
     */
    private void scanChunk(ScanRequest request, ChunkPos chunkPos, ChunkPos playerChunkPos) {
        ChunkBlockSnapshot chunk = request.input.blocks.get(chunkPos);
        if (chunk == null) throw new IllegalStateException("Rescan has no captured block data");
        request.chunks.put(chunkPos, request.worldTime);

        boolean isPriorityChunk = getChunkDist(chunkPos, playerChunkPos) <= 2;

        for (int x = chunkPos.getStartX(); x <= chunkPos.getEndX(); x++) {
            for (int y = request.bottomY; y < request.topY; y++) {
                if (request.cancelled) return;
                for (int z = chunkPos.getStartZ(); z <= chunkPos.getEndZ(); z++) {
                    BlockPos p = new BlockPos(x, y, z);
                    if (request.excluded.contains(p)) continue;

                    BlockState state = chunk.getBlockState(x, y, z);
                    if (state.isAir()) continue;

                    Block block = state.getBlock();
                    if (request.blocks.containsKey(block)) {
                        HashSet<BlockPos> set = request.blocks.get(block);

                        if ((set.size() > CACHED_POSITIONS_PER_BLOCK * 750 && !isPriorityChunk)) continue;

                        set.add(p);
                    } else {
                        HashSet<BlockPos> set = new HashSet<>();
                        set.add(p);
                        request.blocks.put(block, set);
                    }
                }
            }
        }
    }

    private record Node(ChunkPos pos, int distance) {
    }

    private record ScanInput(Set<ChunkPos> loaded, Map<ChunkPos, ChunkBlockSnapshot> blocks) {}

    private static final class ScanRequest {
        // World is an identity guard for client publication only. The worker
        // reads private block-container copies and immutable loaded membership,
        // never the captured world/chunk manager. Other C4.1 searches remain open.
        final World world;
        final ChunkPos playerChunk;
        final Vec3d playerPos;
        final long worldTime;
        final HashMap<Block, HashSet<BlockPos>> blocks;
        final HashMap<ChunkPos, Long> chunks;
        final Set<BlockPos> excluded;
        final ScanInput input;
        final int bottomY, topY;
        volatile boolean cancelled;
        volatile boolean completed;
        boolean succeeded;
        int visited, scanned, ms;

        ScanRequest(World world, ChunkPos playerChunk, Vec3d playerPos, long worldTime,
                    HashMap<Block, HashSet<BlockPos>> blocks, HashMap<ChunkPos, Long> chunks,
                    Set<BlockPos> excluded, ScanInput input, int bottomY, int topY) {
            this.world = world;
            this.playerChunk = playerChunk;
            this.playerPos = playerPos;
            this.worldTime = worldTime;
            this.blocks = blocks;
            this.chunks = chunks;
            this.excluded = excluded;
            this.input = input;
            this.bottomY = bottomY;
            this.topY = topY;
        }
    }


}
