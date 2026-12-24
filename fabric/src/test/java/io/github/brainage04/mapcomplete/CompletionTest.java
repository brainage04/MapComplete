package io.github.brainage04.mapcomplete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.brainage04.mapcomplete.core.CaptureSnapshot;
import io.github.brainage04.mapcomplete.core.ChunkDirection;
import io.github.brainage04.mapcomplete.core.Completion;
import io.github.brainage04.mapcomplete.core.Completion.EnumAnnouncement;
import io.github.brainage04.mapcomplete.core.Completion.EnumPhase;
import io.github.brainage04.mapcomplete.core.MapScan;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.Optional;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class CompletionTest {
    private static final long A = ChunkPos.pack(0, 0);
    private static final long B = ChunkPos.pack(4, 0);
    private static final long EDGE = ChunkPos.pack(8, 0);

    private static LongSet set(final long... chunks) {
        return new LongOpenHashSet(chunks);
    }

    private static MapScan explored() {
        return new MapScan(set(A, B), LongSets.EMPTY_SET, LongSets.EMPTY_SET);
    }

    private static MapScan withFrontier() {
        return new MapScan(set(A, B), set(EDGE), LongSets.EMPTY_SET);
    }

    private static MapScan onlyNeverArrived() {
        return new MapScan(set(A, B), LongSets.EMPTY_SET, set(EDGE));
    }

    private static CaptureSnapshot recording(final long... captured) {
        return new CaptureSnapshot(CaptureSnapshot.EnumKind.RECORDING, set(captured));
    }

    @Test
    void absentDownloaderOnlyEverReachesExploredUnconfirmed() {
        final Completion completion = new Completion();
        assertEquals(Optional.empty(), completion.update(withFrontier(), CaptureSnapshot.ABSENT));
        assertEquals(EnumPhase.SEARCHING, completion.phase());

        final Optional<EnumAnnouncement> announcement =
                completion.update(explored(), CaptureSnapshot.ABSENT);
        assertEquals(Optional.of(EnumAnnouncement.EXPLORED_UNCONFIRMED), announcement);
        assertTrue(
                announcement
                        .orElseThrow()
                        .message(explored(), 2)
                        .contains("WDL capture not confirmed, save and check"));
        for (int i = 0; i < 20; i++) {
            assertEquals(Optional.empty(), completion.update(explored(), CaptureSnapshot.ABSENT));
            assertEquals(EnumPhase.EXPLORED, completion.phase());
        }
        assertEquals(set(A, B), completion.uncaptured());
    }

    @Test
    void unreadableDownloaderIsNeverCaptured() {
        final Completion completion = new Completion();
        final CaptureSnapshot unreadable = CaptureSnapshot.UNREADABLE;
        assertEquals(
                Optional.of(EnumAnnouncement.EXPLORED_UNCONFIRMED),
                completion.update(explored(), unreadable));
        for (int i = 0; i < 20; i++) {
            completion.update(explored(), unreadable);
        }
        assertEquals(EnumPhase.EXPLORED, completion.phase());
    }

    @Test
    void chunkTheDownloaderHasNotCapturedKeepsTheMapUnconfirmed() {
        final Completion completion = new Completion();
        assertEquals(
                Optional.of(EnumAnnouncement.EXPLORED_WAITING),
                completion.update(explored(), recording(A)));
        assertEquals(EnumPhase.EXPLORED, completion.phase());
        assertEquals(set(B), completion.uncaptured());
        for (int i = 0; i < 20; i++) {
            assertEquals(Optional.empty(), completion.update(explored(), recording(A)));
        }
        assertEquals(EnumPhase.EXPLORED, completion.phase());

        final Optional<EnumAnnouncement> captured = completion.update(explored(), recording(A, B));
        assertEquals(Optional.of(EnumAnnouncement.CAPTURED), captured);
        assertEquals(EnumPhase.CAPTURED, completion.phase());
        assertTrue(captured.orElseThrow().message(explored(), 0).contains("safe to save"));
    }

    @Test
    void idleDownloaderCountsNothingAsCapturedAndSaysNotConfirmed() {
        final Completion completion = new Completion();
        final CaptureSnapshot idle = new CaptureSnapshot(CaptureSnapshot.EnumKind.IDLE, set(A, B));
        final Optional<EnumAnnouncement> announcement = completion.update(explored(), idle);
        assertEquals(Optional.of(EnumAnnouncement.EXPLORED_NOT_DOWNLOADING), announcement);
        assertTrue(
                announcement
                        .orElseThrow()
                        .message(explored(), 2)
                        .contains("WDL capture not confirmed: no WDL download is running"));
        for (int i = 0; i < 20; i++) {
            completion.update(explored(), idle);
        }
        assertEquals(EnumPhase.EXPLORED, completion.phase());
        assertEquals(set(A, B), completion.uncaptured());

        assertEquals(Optional.empty(), completion.update(explored(), recording(A)));
        assertEquals(
                Optional.of(EnumAnnouncement.CAPTURED),
                completion.update(explored(), recording(A, B)));
    }

    @Test
    void capturedChunksDoNotCompleteAMapThatIsStillBeingExplored() {
        final Completion completion = new Completion();
        assertEquals(Optional.empty(), completion.update(withFrontier(), recording(A, B)));
        assertEquals(EnumPhase.SEARCHING, completion.phase());
        assertEquals(
                Optional.of(EnumAnnouncement.CAPTURED),
                completion.update(explored(), recording(A, B)));
    }

    @Test
    void oneIsNoPlural() {
        assertEquals("↑ 1 block S (chunk 0, 0)", ChunkDirection.text(0.0, 1.0, 0.0F, 0, 0));
        assertEquals("← 12 blocks E (chunk 1, 0)", ChunkDirection.text(12.0, 0.0, 0.0F, 1, 0));
        assertEquals("1/1 map chunk captured", Completion.capturedCount(1, 1));
        assertEquals("1/3 map chunks captured", Completion.capturedCount(1, 3));
        assertEquals(
                "1 map chunk captured by WDL: safe to save.",
                EnumAnnouncement.CAPTURED.message(
                        new MapScan(set(A), LongSets.EMPTY_SET, LongSets.EMPTY_SET), 0));
    }

    @Test
    void neverArrivedEdgeIsNeitherExploredNorCaptured() {
        final Completion completion = new Completion();
        final Optional<EnumAnnouncement> announcement =
                completion.update(onlyNeverArrived(), recording(A, B));
        assertEquals(Optional.of(EnumAnnouncement.NEVER_ARRIVED_LEFT), announcement);
        assertEquals(EnumPhase.NEVER_ARRIVED_LEFT, completion.phase());
        final String message = announcement.orElseThrow().message(onlyNeverArrived(), 0);
        assertTrue(message.contains("1 edge chunk that never arrived: walk toward it"), message);
        for (int i = 0; i < 20; i++) {
            assertEquals(Optional.empty(), completion.update(onlyNeverArrived(), recording(A, B)));
            assertNotEquals(EnumPhase.CAPTURED, completion.phase());
            assertNotEquals(EnumPhase.EXPLORED, completion.phase());
        }
        final MapScan grown =
                new MapScan(set(A, B, EDGE), set(ChunkPos.pack(12, 0)), LongSets.EMPTY_SET);
        assertEquals(Optional.empty(), completion.update(grown, recording(A, B)));
        assertEquals(EnumPhase.SEARCHING, completion.phase());
        assertEquals(set(EDGE), completion.uncaptured());
    }

    @Test
    void fallingBackAndReachingAMilestoneAgainAnnouncesItAgain() {
        final Completion completion = new Completion();
        assertEquals(
                Optional.of(EnumAnnouncement.EXPLORED_UNCONFIRMED),
                completion.update(explored(), CaptureSnapshot.ABSENT));
        assertEquals(Optional.empty(), completion.update(withFrontier(), CaptureSnapshot.ABSENT));
        assertEquals(EnumPhase.SEARCHING, completion.phase());
        assertEquals(
                Optional.of(EnumAnnouncement.EXPLORED_UNCONFIRMED),
                completion.update(explored(), CaptureSnapshot.ABSENT));

        completion.reset();
        assertEquals(EnumPhase.SEARCHING, completion.phase());
        assertEquals(
                Optional.of(EnumAnnouncement.EXPLORED_UNCONFIRMED),
                completion.update(explored(), CaptureSnapshot.ABSENT));
    }

    @Test
    void emptyMapIsNeverExplored() {
        final Completion completion = new Completion();
        final MapScan empty =
                new MapScan(LongSets.EMPTY_SET, LongSets.EMPTY_SET, LongSets.EMPTY_SET);
        assertEquals(Optional.empty(), completion.update(empty, recording()));
        assertEquals(EnumPhase.SEARCHING, completion.phase());
    }
}
