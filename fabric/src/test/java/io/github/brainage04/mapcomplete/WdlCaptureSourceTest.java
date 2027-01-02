package io.github.brainage04.mapcomplete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.brainage04.mapcomplete.core.CaptureSnapshot;
import io.github.brainage04.mapcomplete.core.Completion;
import io.github.brainage04.mapcomplete.core.ICaptureSource;
import io.github.brainage04.mapcomplete.core.MapScan;
import io.github.brainage04.mapcomplete.core.WdlCaptureSource;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.List;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;
import world.thearchive.wdl.core.CaptureState;
import world.thearchive.wdl.core.SavedChunkIndex;

class WdlCaptureSourceTest {
    private static final String OVERWORLD = "minecraft:overworld";
    private static final long A = ChunkPos.pack(0, 0);
    private static final long B = ChunkPos.pack(1, 0);

    private final SavedChunkIndex savedChunks = new SavedChunkIndex();
    private CaptureState state = CaptureState.IDLE;
    private final ICaptureSource source =
            new WdlCaptureSource(() -> this.state, () -> this.savedChunks);

    private static MapScan exploredAb() {
        return new MapScan(
                new LongOpenHashSet(new long[] {A, B}), LongSets.EMPTY_SET, LongSets.EMPTY_SET);
    }

    @Test
    void missingDownloaderIsAbsentAndNeverCaptured() {
        final CaptureSnapshot snapshot = ICaptureSource.ABSENT.read(OVERWORLD);
        assertEquals(CaptureSnapshot.EnumKind.ABSENT, snapshot.kind());
        assertFalse(snapshot.readable());

        final Completion completion = new Completion();
        completion.update(exploredAb(), snapshot);
        for (int i = 0; i < 10; i++) {
            completion.update(exploredAb(), ICaptureSource.ABSENT.read(OVERWORLD));
        }
        assertEquals(Completion.EnumPhase.EXPLORED, completion.phase());
    }

    @Test
    void readsTheDownloadersStateAndSavedChunks() {
        this.savedChunks.add(OVERWORLD, A);

        final CaptureSnapshot idle = this.source.read(OVERWORLD);
        assertEquals(CaptureSnapshot.EnumKind.IDLE, idle.kind());
        assertTrue(idle.readable());
        assertFalse(idle.captured(A), "nothing counts as captured while not downloading");

        this.state = CaptureState.RECORDING;
        final CaptureSnapshot recording = this.source.read(OVERWORLD);
        assertEquals(CaptureSnapshot.EnumKind.RECORDING, recording.kind());
        assertTrue(recording.captured(A));
        assertFalse(recording.captured(B));
        assertFalse(this.source.read("minecraft:the_nether").captured(A), "per dimension");

        this.state = CaptureState.SAVING;
        assertTrue(this.source.read(OVERWORLD).captured(A));
    }

    @Test
    void aSaveEndingDuringTheSnapshotCannotAnnounceSafeToSave() {
        this.state = CaptureState.SAVING;
        this.savedChunks.add(OVERWORLD, A);
        this.savedChunks.add(OVERWORLD, B);
        final WdlCaptureSource finishing =
                new WdlCaptureSource(
                        () -> this.state,
                        () -> {
                            this.state = CaptureState.IDLE;
                            return this.savedChunks;
                        });
        final Completion completion = new Completion();
        assertEquals(
                Completion.EnumAnnouncement.EXPLORED_NOT_DOWNLOADING,
                completion.update(exploredAb(), finishing.read(OVERWORLD)).orElseThrow());
        assertEquals(exploredAb().mapChunks(), completion.uncaptured());
    }

    @Test
    void aRestartDoesNotCreditTheNewDownloadWithThePreviousSave() {
        this.state = CaptureState.SAVING;
        this.savedChunks.add(OVERWORLD, A);
        this.savedChunks.add(OVERWORLD, B);
        final WdlCaptureSource restarting =
                new WdlCaptureSource(
                        () -> this.state,
                        () -> {
                            this.state = CaptureState.RECORDING;
                            return this.savedChunks;
                        });
        final Completion completion = new Completion();
        assertEquals(
                Completion.EnumAnnouncement.EXPLORED_WAITING,
                completion.update(exploredAb(), restarting.read(OVERWORLD)).orElseThrow());
        assertEquals(exploredAb().mapChunks(), completion.uncaptured());
        assertEquals(
                Completion.EnumAnnouncement.CAPTURED,
                completion.update(exploredAb(), restarting.read(OVERWORLD)).orElseThrow());
    }

    @Test
    void downloaderThatHasNotCapturedATrackedChunkKeepsItUnconfirmed() {
        this.state = CaptureState.RECORDING;
        this.savedChunks.add(OVERWORLD, A);
        final Completion completion = new Completion();

        assertEquals(
                Completion.EnumAnnouncement.EXPLORED_WAITING,
                completion.update(exploredAb(), this.source.read(OVERWORLD)).orElseThrow());
        assertEquals(new LongOpenHashSet(new long[] {B}), completion.uncaptured());

        this.savedChunks.add(OVERWORLD, B);
        assertEquals(
                Completion.EnumAnnouncement.CAPTURED,
                completion.update(exploredAb(), this.source.read(OVERWORLD)).orElseThrow());
    }

    @Test
    void unreadableDownloaderRecordsAreNeverCaptured() {
        for (Throwable failure :
                List.of(new NoSuchMethodError("savedChunks"), new IllegalStateException())) {
            final ICaptureSource broken =
                    new WdlCaptureSource(
                            () -> CaptureState.RECORDING,
                            () -> {
                                if (failure instanceof Error error) {
                                    throw error;
                                }
                                throw (RuntimeException) failure;
                            });
            final CaptureSnapshot snapshot = broken.read(OVERWORLD);
            assertEquals(CaptureSnapshot.EnumKind.UNREADABLE, snapshot.kind());
            assertFalse(snapshot.captured(A));

            final Completion completion = new Completion();
            assertEquals(
                    Completion.EnumAnnouncement.EXPLORED_UNCONFIRMED,
                    completion.update(exploredAb(), snapshot).orElseThrow());
            for (int i = 0; i < 10; i++) {
                completion.update(exploredAb(), broken.read(OVERWORLD));
            }
            assertEquals(Completion.EnumPhase.EXPLORED, completion.phase());
        }
    }
}
