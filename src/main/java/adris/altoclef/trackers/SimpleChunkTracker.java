package adris.altoclef.trackers;

import adris.altoclef.AltoClef;
import adris.altoclef.Debug;
import adris.altoclef.eventbus.EventBus;
import adris.altoclef.eventbus.events.ChunkLoadEvent;
import adris.altoclef.eventbus.events.ChunkUnloadEvent;
import adris.altoclef.util.Dimension;
import adris.altoclef.util.helpers.WorldHelper;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.chunk.EmptyChunk;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Tracks loaded chunks and the separate search history for this connection.
 */
public class SimpleChunkTracker {

    private final AltoClef mod;
    private final Set<ChunkPos> loaded = new HashSet<>();
    private final EnumMap<Dimension, Set<ChunkPos>> explored = new EnumMap<>(Dimension.class);

    /**
     * Baritone ExploreProcess.java:108-127 filters its goals against cached
     * exploration. Keep only the positions from published scans used in a
     * search. Restoring those positions cannot mark a chunk loaded, supply
     * block data or inhibit a live scan. Client thread only.
     */
    public void rememberExploration(Dimension dimension, Collection<ChunkPos> positions) {
        explored.computeIfAbsent(dimension, ignored -> new HashSet<>()).addAll(positions);
    }

    /**
     * Where the nether fortress is. The block scanner forgets everything at a portal, while the search
     * history above survives it: after a trip for food the search went looking everywhere except where the
     * fortress stood (post15, 2026-12-23: 500 blocks the other way, with a rod from it in the pack).
     */
    private volatile BlockPos fortress;

    public BlockPos fortress() {
        return fortress;
    }

    public void rememberFortress(BlockPos pos) {
        fortress = pos;
    }

    public Set<ChunkPos> exploredChunks(Dimension dimension) {
        return Set.copyOf(explored.getOrDefault(dimension, Set.of()));
    }

    public SimpleChunkTracker(AltoClef mod) {
        this.mod = mod;

        // When chunks load...
        EventBus.subscribe(ChunkLoadEvent.class, evt -> onLoad(evt.chunk.getPos()));
        EventBus.subscribe(ChunkUnloadEvent.class, evt -> onUnload(evt.chunkPos));
    }

    private void onLoad(ChunkPos pos) {
        //Debug.logInternal("LOADED: " + pos);
        loaded.add(pos);
    }

    private void onUnload(ChunkPos pos) {
        //Debug.logInternal("unloaded: " + pos);
        loaded.remove(pos);
    }

    public boolean isChunkLoaded(ChunkPos pos) {
        return !(mod.getWorld().getChunk(pos.x, pos.z) instanceof EmptyChunk);
    }

    public boolean isChunkLoaded(BlockPos pos) {
        return isChunkLoaded(new ChunkPos(pos));
    }

    public List<ChunkPos> getLoadedChunks() {
        List<ChunkPos> result = new ArrayList<>(loaded);
        // Only show LOADED chunks.
        result = result.stream()
                .filter(this::isChunkLoaded)
                .distinct()
                .collect(Collectors.toList());
        return result;
    }

    /**
     * Loops through every block in a chunk if it is loaded.
     * If the chunk isn't loaded, it doesn't scan anything.
     *
     * @param chunk       The chunk pos to scan
     * @param onBlockStop Run for every block until it returns true, where it stops scanning.
     * @return whether `onBlockStop` returned true at any point.
     */
    public boolean scanChunk(ChunkPos chunk, Predicate<BlockPos> onBlockStop) {
        if (!isChunkLoaded(chunk)) return false;
        int bottomY = mod.getWorld().getBottomY();
        int topY = mod.getWorld().getTopY();

        //Debug.logInternal("SCANNED CHUNK " + chunk.toString());
        for (int xx = chunk.getStartX(); xx <= chunk.getEndX(); ++xx) {
            for (int yy = bottomY; yy <= topY; ++yy) {
                for (int zz = chunk.getStartZ(); zz <= chunk.getEndZ(); ++zz) {
                    if (onBlockStop.test(new BlockPos(xx, yy, zz))) return true;
                }
            }
        }
        return false;
    }

    public void scanChunk(ChunkPos chunk, Consumer<BlockPos> onBlock) {
        scanChunk(chunk, (block) -> {
            onBlock.accept(block);
            return false;
        });
    }

    public void reset(AltoClef mod) {
        Debug.logInternal("CHUNKS RESET");
        loaded.clear();
        explored.clear();
        fortress = null;
    }
}
