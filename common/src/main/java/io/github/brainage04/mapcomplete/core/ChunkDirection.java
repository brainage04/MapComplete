package io.github.brainage04.mapcomplete.core;

import net.minecraft.util.Mth;

/** Where a chunk lies, seen from the player. */
public enum ChunkDirection {
    ;

    private static final float SECTOR_DEGREES = 45.0F;
    private static final float HALF_TURN_DEGREES = 180.0F;
    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
    private static final String[] COMPASS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    public static String text(
            final double dx,
            final double dz,
            final float playerYaw,
            final int chunkX,
            final int chunkZ) {
        final int distance = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        final float bearing = (float) (Math.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        final float relative = Mth.wrapDegrees(bearing - playerYaw);
        return sector(ARROWS, relative)
                + " "
                + Completion.count(distance, "block")
                + " "
                + sector(COMPASS, bearing + HALF_TURN_DEGREES)
                + " (chunk "
                + chunkX
                + ", "
                + chunkZ
                + ")";
    }

    private static String sector(final String[] names, final float degrees) {
        return names[Math.floorMod(Math.round(degrees / SECTOR_DEGREES), names.length)];
    }
}
