package io.github.brainage04.mapcomplete.core;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.OptionalLong;
import net.minecraft.world.level.ChunkPos;

public record MapScan(LongSet mapChunks, LongSet frontier, LongSet neverArrived) {
    public static final MapScan NONE =
            new MapScan(LongSets.EMPTY_SET, LongSets.EMPTY_SET, LongSets.EMPTY_SET);

    public boolean explored() {
        return !this.mapChunks.isEmpty() && this.frontier.isEmpty() && this.neverArrived.isEmpty();
    }

    public boolean onlyNeverArrivedLeft() {
        return !this.mapChunks.isEmpty() && this.frontier.isEmpty() && !this.neverArrived.isEmpty();
    }

    public static OptionalLong nearest(final LongSet chunks, final int chunkX, final int chunkZ) {
        long best = 0;
        long bestDistance = Long.MAX_VALUE;
        for (final LongIterator keys = chunks.iterator(); keys.hasNext(); ) {
            final long key = keys.nextLong();
            final long dx = ChunkPos.getX(key) - chunkX;
            final long dz = ChunkPos.getZ(key) - chunkZ;
            final long distance = dx * dx + dz * dz;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = key;
            }
        }
        return bestDistance == Long.MAX_VALUE ? OptionalLong.empty() : OptionalLong.of(best);
    }
}
