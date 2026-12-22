package io.github.brainage04.mapcomplete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.brainage04.mapcomplete.core.CaptureSnapshot;
import io.github.brainage04.mapcomplete.core.ChunkKeys;
import io.github.brainage04.mapcomplete.core.Completion;
import io.github.brainage04.mapcomplete.core.ICaptureSource;
import io.github.brainage04.mapcomplete.core.MapScan;
import io.github.brainage04.mapcomplete.core.WdlCaptureSource;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class WdlCaptureSourceTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final long A = ChunkKeys.pack(0, 0);
    private static final long B = ChunkKeys.pack(1, 0);

    public static final class FakeWdl {
        public enum EnumCaptureState {
            IDLE,
            RECORDING,
            SAVING,
            RESTORING
        }

        static EnumCaptureState current = EnumCaptureState.IDLE;
        private static final FakeController controller = new FakeController();

        public static EnumCaptureState state() {
            return current;
        }
    }

    public static final class FakeController {
        private final FakeIndex savedChunks = new FakeIndex();

        public FakeIndex savedChunks() {
            return this.savedChunks;
        }
    }

    public static final class FakeIndex {
        private final Map<String, LongOpenHashSet> byDimension = new HashMap<>();

        public synchronized long[] snapshot(final String dimensionId) {
            final LongOpenHashSet set = this.byDimension.get(dimensionId);
            return set == null ? new long[0] : set.toLongArray();
        }

        synchronized void add(final String dimensionId, final long chunk) {
            this.byDimension.computeIfAbsent(dimensionId, key -> new LongOpenHashSet()).add(chunk);
        }
    }

    public static final class WdlWithoutController {
        public static FakeWdl.EnumCaptureState state() {
            return FakeWdl.EnumCaptureState.RECORDING;
        }

        public static long[] overlaySavedChunks(final String dimensionId) {
            return new long[] {A, B};
        }
    }

    public static final class WdlWithOtherIndex {
        private static final OtherController controller = new OtherController();

        public static FakeWdl.EnumCaptureState state() {
            return FakeWdl.EnumCaptureState.RECORDING;
        }
    }

    public static final class OtherController {
        public Map<String, long[]> savedChunks() {
            return Map.of(OVERWORLD, new long[] {A, B});
        }
    }

    private static MapScan exploredAb() {
        return new MapScan(
                new LongOpenHashSet(new long[] {A, B}), LongSets.EMPTY_SET, LongSets.EMPTY_SET, 3);
    }

    @BeforeEach
    void resetFake() {
        FakeWdl.current = FakeWdl.EnumCaptureState.IDLE;
        FakeWdl.controller.savedChunks().byDimension.clear();
    }

    @Test
    void missingDownloaderIsAbsentAndNeverCaptured() {
        final ICaptureSource source = WdlCaptureSource.detect(this.getClass().getClassLoader());
        final CaptureSnapshot snapshot = source.read(OVERWORLD);
        assertEquals(CaptureSnapshot.EnumKind.ABSENT, snapshot.kind());
        assertFalse(snapshot.readable());

        final Completion completion = new Completion();
        completion.update(exploredAb(), snapshot);
        for (int i = 0; i < 10; i++) {
            completion.update(exploredAb(), source.read(OVERWORLD));
        }
        assertEquals(Completion.EnumPhase.EXPLORED, completion.phase());
    }

    @Test
    void readsTheDownloadersStateAndSavedChunks() {
        final ICaptureSource source = WdlCaptureSource.from(FakeWdl.class);
        FakeWdl.controller.savedChunks().add(OVERWORLD, A);

        final CaptureSnapshot idle = source.read(OVERWORLD);
        assertEquals(CaptureSnapshot.EnumKind.IDLE, idle.kind());
        assertTrue(idle.readable());
        assertFalse(idle.captured(A), "nothing counts as captured while not downloading");

        FakeWdl.current = FakeWdl.EnumCaptureState.RECORDING;
        final CaptureSnapshot recording = source.read(OVERWORLD);
        assertEquals(CaptureSnapshot.EnumKind.RECORDING, recording.kind());
        assertTrue(recording.captured(A));
        assertFalse(recording.captured(B));
        assertFalse(source.read("minecraft:the_nether").captured(A), "per dimension");

        FakeWdl.current = FakeWdl.EnumCaptureState.SAVING;
        assertTrue(source.read(OVERWORLD).captured(A));
    }

    @Test
    void downloaderThatHasNotCapturedATrackedChunkKeepsItUnconfirmed() {
        final ICaptureSource source = WdlCaptureSource.from(FakeWdl.class);
        FakeWdl.current = FakeWdl.EnumCaptureState.RECORDING;
        FakeWdl.controller.savedChunks().add(OVERWORLD, A);
        final Completion completion = new Completion();

        assertEquals(
                Completion.EnumAnnouncement.EXPLORED_WAITING,
                completion.update(exploredAb(), source.read(OVERWORLD)).orElseThrow());
        assertEquals(new LongOpenHashSet(new long[] {B}), completion.uncaptured());

        FakeWdl.controller.savedChunks().add(OVERWORLD, B);
        assertEquals(
                Completion.EnumAnnouncement.CAPTURED,
                completion.update(exploredAb(), source.read(OVERWORLD)).orElseThrow());
    }

    @Test
    void otherDownloaderInternalsAreUnreadableAndNeverCaptured() {
        for (Class<?> wdl : new Class<?>[] {WdlWithoutController.class, WdlWithOtherIndex.class}) {
            final ICaptureSource source = WdlCaptureSource.from(wdl);
            final CaptureSnapshot snapshot = source.read(OVERWORLD);
            assertEquals(CaptureSnapshot.EnumKind.UNREADABLE, snapshot.kind(), wdl.getSimpleName());
            assertFalse(snapshot.captured(A));

            final Completion completion = new Completion();
            assertEquals(
                    Completion.EnumAnnouncement.EXPLORED_UNCONFIRMED,
                    completion.update(exploredAb(), snapshot).orElseThrow());
            for (int i = 0; i < 10; i++) {
                completion.update(exploredAb(), source.read(OVERWORLD));
            }
            assertEquals(Completion.EnumPhase.EXPLORED, completion.phase(), wdl.getSimpleName());
        }
    }
}
