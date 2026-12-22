package io.github.brainage04.mapcomplete.core;

import io.github.brainage04.mapcomplete.mixin.IWdlAccessor;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.function.Supplier;
import world.thearchive.wdl.Wdl;
import world.thearchive.wdl.core.CaptureState;
import world.thearchive.wdl.core.SavedChunkIndex;

/**
 * The downloader adds a chunk to its saved-chunk index as soon as it has taken the chunk's snapshot
 * for the running download, and clears the index when a download starts and once its save has
 * finished. {@code Wdl.overlaySavedChunks} is public but empty while the downloader's coverage
 * overlay is off, so this source reads the index itself. In a downloader version with other
 * internals, every read reports {@link CaptureSnapshot.EnumKind#UNREADABLE}, so the capture is
 * never confirmed. Load this class only when the downloader is installed.
 */
public final class WdlCaptureSource implements ICaptureSource {
    private final Supplier<CaptureState> state;
    private final Supplier<SavedChunkIndex> savedChunks;

    public WdlCaptureSource(
            final Supplier<CaptureState> state, final Supplier<SavedChunkIndex> savedChunks) {
        this.state = state;
        this.savedChunks = savedChunks;
    }

    /** Reads the installed downloader. */
    public static ICaptureSource installed() {
        try {
            return new WdlCaptureSource(
                    () -> Wdl.state(), () -> IWdlAccessor.mapcomplete$controller().savedChunks());
        } catch (LinkageError e) {
            final CaptureSnapshot unreadable = unreadable(e);
            return dimensionId -> unreadable;
        }
    }

    @Override
    public CaptureSnapshot read(final String dimensionId) {
        try {
            final CaptureSnapshot.EnumKind kind =
                    switch (this.state.get()) {
                        case RECORDING -> CaptureSnapshot.EnumKind.RECORDING;
                        case SAVING -> CaptureSnapshot.EnumKind.SAVING;
                        default -> CaptureSnapshot.EnumKind.IDLE;
                    };
            final long[] chunks = this.savedChunks.get().snapshot(dimensionId);
            return new CaptureSnapshot(kind, new LongOpenHashSet(chunks), "");
        } catch (RuntimeException | LinkageError e) {
            return unreadable(e);
        }
    }

    private static CaptureSnapshot unreadable(final Throwable cause) {
        return CaptureSnapshot.unreadable("WDL capture records not readable: " + cause);
    }
}
