package io.github.brainage04.mapcomplete.core;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.world.level.ChunkPos;

/**
 * A chunk the server has not sent although the player stood right next to it for a while is marked
 * as <em>never arrived</em>. That is only a hint for the player: a delayed chunk looks the same as
 * one the server leaves out, so a never-arrived chunk keeps the map from being explored until it
 * arrives.
 */
public final class MapTracker {
    private static final byte UNKNOWN = 0;
    private static final byte EMPTY = 1;
    private static final byte FILLED = 2;
    private static final byte NEVER_ARRIVED = 3;

    private final Long2ByteOpenHashMap known = new Long2ByteOpenHashMap();
    private final Long2IntOpenHashMap missingTicks = new Long2IntOpenHashMap();
    private int gap;
    private long start;

    public MapTracker(final int gap) {
        this.setGap(gap);
    }

    public int gap() {
        return this.gap;
    }

    public void setGap(final int gap) {
        if (gap < 0) {
            throw new IllegalArgumentException("gap must not be negative: " + gap);
        }
        this.gap = gap;
    }

    public long start() {
        return this.start;
    }

    public void setStart(final int x, final int z) {
        this.start = ChunkPos.pack(x, z);
    }

    public void clear() {
        this.known.clear();
        this.missingTicks.clear();
    }

    public void observe(final int x, final int z, final boolean filled) {
        final long key = ChunkPos.pack(x, z);
        this.known.put(key, filled ? FILLED : EMPTY);
        this.missingTicks.remove(key);
    }

    public void noteMissing(final int x, final int z, final int ticks, final int limitTicks) {
        final long key = ChunkPos.pack(x, z);
        if (this.known.get(key) != UNKNOWN || limitTicks <= 0) {
            return;
        }
        final int total = this.missingTicks.addTo(key, ticks) + ticks;
        if (total >= limitTicks) {
            this.known.put(key, NEVER_ARRIVED);
            this.missingTicks.remove(key);
        }
    }

    /** The chunks count as unknown again until they have been missing for the new time. */
    public void forgetNeverArrived() {
        this.known.values().removeIf(state -> state == NEVER_ARRIVED);
    }

    public MapScan scan() {
        final int link = this.gap + 1;
        final LongOpenHashSet map = new LongOpenHashSet();
        final LongOpenHashSet frontier = new LongOpenHashSet();
        final LongOpenHashSet neverArrived = new LongOpenHashSet();
        final LongArrayFIFOQueue queue = new LongArrayFIFOQueue();
        // The start chunk anchors the search even when it is empty (a player above the void).
        if (this.known.get(this.start) == FILLED) {
            map.add(this.start);
        }
        queue.enqueue(this.start);
        while (!queue.isEmpty()) {
            final long node = queue.dequeueLong();
            final int nodeX = ChunkPos.getX(node);
            final int nodeZ = ChunkPos.getZ(node);
            for (int dx = -link; dx <= link; dx++) {
                for (int dz = -link; dz <= link; dz++) {
                    final long key = ChunkPos.pack(nodeX + dx, nodeZ + dz);
                    final byte state = this.known.get(key);
                    if (state == UNKNOWN) {
                        frontier.add(key);
                    } else if (state == NEVER_ARRIVED) {
                        neverArrived.add(key);
                    } else if (state == FILLED && map.add(key)) {
                        queue.enqueue(key);
                    }
                }
            }
        }
        return new MapScan(map, frontier, neverArrived);
    }
}
