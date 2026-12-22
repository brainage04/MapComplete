package io.github.brainage04.mapcomplete.core;

/**
 * Chunk positions packed into one {@code long}, in the same layout as Minecraft's {@code
 * ChunkPos.pack} and the chunk sets Archive World Downloader keeps.
 */
public final class ChunkKeys {
    private ChunkKeys() {}

    public static long pack(final int x, final int z) {
        return Integer.toUnsignedLong(x) | (Integer.toUnsignedLong(z) << Integer.SIZE);
    }

    public static int x(final long key) {
        return (int) key;
    }

    public static int z(final long key) {
        return (int) (key >>> Integer.SIZE);
    }
}
