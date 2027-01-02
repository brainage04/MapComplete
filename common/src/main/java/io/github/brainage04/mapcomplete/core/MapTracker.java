package io.github.brainage04.mapcomplete.core;

import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.world.level.ChunkPos;
import org.jetbrains.annotations.Nullable;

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
    private final LongOpenHashSet map = new LongOpenHashSet();
    private final LongOpenHashSet frontier = new LongOpenHashSet();
    private final LongOpenHashSet neverArrived = new LongOpenHashSet();
    private final LongArrayFIFOQueue unsearched = new LongArrayFIFOQueue();

    private int gap;
    private long start;
    private boolean startsOver = true;
    private @Nullable MapScan latest;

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
        this.startsOver = true;
    }

    public long start() {
        return this.start;
    }

    public void setStart(final int x, final int z) {
        this.start = ChunkPos.pack(x, z);
        this.startsOver = true;
    }

    public void clear() {
        this.known.clear();
        this.missingTicks.clear();
        this.startsOver = true;
    }

    public void observe(final int x, final int z, final boolean filled) {
        final long key = ChunkPos.pack(x, z);
        this.setState(key, filled ? FILLED : EMPTY);
        this.missingTicks.remove(key);
    }

    public void noteMissing(final int x, final int z, final int ticks, final int limitTicks) {
        final long key = ChunkPos.pack(x, z);
        if (this.known.get(key) != UNKNOWN || limitTicks <= 0) {
            return;
        }
        final int total = this.missingTicks.addTo(key, ticks) + ticks;
        if (total >= limitTicks) {
            this.setState(key, NEVER_ARRIVED);
            this.missingTicks.remove(key);
        }
    }

    /** The chunks count as unknown again until they have been missing for the new time. */
    public void forgetNeverArrived() {
        this.known.values().removeIf(state -> state == NEVER_ARRIVED);
        this.missingTicks.clear();
        this.startsOver = true;
    }

    /**
     * A chunk that arrives in the frontier only extends the last search. Any other change to a
     * chunk that a search may already have used starts it over.
     */
    private void setState(final long key, final byte state) {
        final byte previous = this.known.put(key, state);
        if (previous == state || this.startsOver) {
            return;
        }
        if (previous == FILLED || previous == EMPTY) {
            this.startsOver = true;
            return;
        }
        if (!this.frontier.remove(key) && !this.neverArrived.remove(key)) {
            return;
        }
        this.latest = null;
        if (state == NEVER_ARRIVED) {
            this.neverArrived.add(key);
        } else if (state == FILLED && this.map.add(key)) {
            this.unsearched.enqueue(key);
        }
    }

    /** Returns the same object as long as nothing changed. */
    public MapScan scan() {
        if (this.startsOver) {
            this.startsOver = false;
            this.latest = null;
            // Each scan copies these tables, so a small map must not keep the size of a large one.
            this.map.clear();
            this.map.trim();
            this.frontier.clear();
            this.frontier.trim();
            this.neverArrived.clear();
            this.neverArrived.trim();
            this.unsearched.clear();
            // The start chunk anchors the search even when it is empty (a player above the void).
            if (this.known.get(this.start) == FILLED) {
                this.map.add(this.start);
            }
            this.unsearched.enqueue(this.start);
        }
        this.search();
        if (this.latest == null) {
            this.latest =
                    new MapScan(this.map.clone(), this.frontier.clone(), this.neverArrived.clone());
        }
        return this.latest;
    }

    private void search() {
        final int link = this.gap + 1;
        while (!this.unsearched.isEmpty()) {
            final long node = this.unsearched.dequeueLong();
            final int nodeX = ChunkPos.getX(node);
            final int nodeZ = ChunkPos.getZ(node);
            for (int dx = -link; dx <= link; dx++) {
                for (int dz = -link; dz <= link; dz++) {
                    final long key = ChunkPos.pack(nodeX + dx, nodeZ + dz);
                    final byte state = this.known.get(key);
                    if (state == UNKNOWN) {
                        this.frontier.add(key);
                    } else if (state == NEVER_ARRIVED) {
                        this.neverArrived.add(key);
                    } else if (state == FILLED && this.map.add(key)) {
                        this.unsearched.enqueue(key);
                    }
                }
            }
        }
    }
}
