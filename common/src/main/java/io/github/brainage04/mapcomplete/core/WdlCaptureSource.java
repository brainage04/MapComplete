package io.github.brainage04.mapcomplete.core;

import io.github.brainage04.mapcomplete.mixin.IWdlAccessor;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSets;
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
    private static final CaptureSnapshot IDLE =
            new CaptureSnapshot(CaptureSnapshot.EnumKind.IDLE, LongSets.EMPTY_SET);

    private final Supplier<CaptureState> state;
    private final Supplier<SavedChunkIndex> savedChunks;

    public WdlCaptureSource(
            final Supplier<CaptureState> state, final Supplier<SavedChunkIndex> savedChunks) {
        this.state = state;
        this.savedChunks = savedChunks;
    }

    public static ICaptureSource installed() {
        try {
            return new WdlCaptureSource(
                    () -> Wdl.state(), () -> IWdlAccessor.mapcomplete$controller().savedChunks());
        } catch (LinkageError e) {
            return dimensionId -> CaptureSnapshot.UNREADABLE;
        }
    }

    @Override
    public CaptureSnapshot read(final String dimensionId) {
        try {
            final CaptureState before = this.state.get();
            if (before != CaptureState.RECORDING && before != CaptureState.SAVING) {
                return IDLE;
            }
            final long[] chunks = this.savedChunks.get().snapshot(dimensionId);
            // State and index are separate WDL reads. Do not credit the previous download's
            // records if saving finished (or another download began) during the snapshot.
            final CaptureState after = this.state.get();
            return switch (after) {
                case RECORDING, SAVING ->
                        new CaptureSnapshot(
                                after == CaptureState.RECORDING
                                        ? CaptureSnapshot.EnumKind.RECORDING
                                        : CaptureSnapshot.EnumKind.SAVING,
                                before == after ? new LongOpenHashSet(chunks) : LongSets.EMPTY_SET);
                default -> IDLE;
            };
        } catch (RuntimeException | LinkageError e) {
            return CaptureSnapshot.UNREADABLE;
        }
    }
}
