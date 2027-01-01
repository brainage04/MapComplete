package io.github.brainage04.mapcomplete.core;

import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;

public record CaptureSnapshot(EnumKind kind, LongSet captured) {
    public static final CaptureSnapshot ABSENT =
            new CaptureSnapshot(EnumKind.ABSENT, LongSets.EMPTY_SET);

    public static final CaptureSnapshot UNREADABLE =
            new CaptureSnapshot(EnumKind.UNREADABLE, LongSets.EMPTY_SET);

    public enum EnumKind {
        ABSENT,
        UNREADABLE,
        IDLE,
        RECORDING,
        SAVING
    }

    public boolean readable() {
        return this.kind == EnumKind.IDLE
                || this.kind == EnumKind.RECORDING
                || this.kind == EnumKind.SAVING;
    }

    public boolean captured(final long chunk) {
        return (this.kind == EnumKind.RECORDING || this.kind == EnumKind.SAVING)
                && this.captured.contains(chunk);
    }
}
