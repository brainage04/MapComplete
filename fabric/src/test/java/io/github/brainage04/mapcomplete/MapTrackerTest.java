package io.github.brainage04.mapcomplete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.github.brainage04.mapcomplete.core.MapScan;
import io.github.brainage04.mapcomplete.core.MapTracker;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

class MapTrackerTest {
    private static void receiveEmpty(
            final MapTracker tracker,
            final int minX,
            final int maxX,
            final int minZ,
            final int maxZ) {
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                tracker.observe(x, z, false);
            }
        }
    }

    private static LongSet chunks(final int... coordinates) {
        final LongOpenHashSet set = new LongOpenHashSet();
        for (int i = 0; i < coordinates.length; i += 2) {
            set.add(ChunkPos.pack(coordinates[i], coordinates[i + 1]));
        }
        return set;
    }

    @Test
    void islandsWithGapsUpToTheLimitFormOneMap() {
        final MapTracker tracker = new MapTracker(3);
        receiveEmpty(tracker, -10, 20, -10, 20);
        tracker.observe(0, 0, true);
        tracker.observe(4, 0, true);
        tracker.observe(8, 4, true);
        tracker.observe(9, 4, true);
        tracker.setStart(0, 0);

        final MapScan scan = tracker.scan();

        assertEquals(chunks(0, 0, 4, 0, 8, 4, 9, 4), scan.mapChunks());
        assertTrue(scan.frontier().isEmpty());
        assertTrue(scan.explored());
    }

    @Test
    void islandFurtherThanTheGapStaysSeparate() {
        final MapTracker tracker = new MapTracker(3);
        receiveEmpty(tracker, -10, 20, -10, 10);
        tracker.observe(0, 0, true);
        tracker.observe(5, 0, true);
        tracker.setStart(0, 0);

        final MapScan scan = tracker.scan();
        assertEquals(chunks(0, 0), scan.mapChunks());
        assertTrue(scan.explored());

        tracker.setGap(4);
        assertEquals(chunks(0, 0, 5, 0), tracker.scan().mapChunks());
    }

    @Test
    void oneSidedFrontierListsOnlyTheMissingSideUntilItArrives() {
        final MapTracker tracker = new MapTracker(3);
        receiveEmpty(tracker, -10, 4, -10, 10);
        tracker.observe(0, 0, true);
        tracker.observe(2, 1, true);
        tracker.setStart(0, 0);

        final MapScan scan = tracker.scan();
        assertFalse(scan.explored());
        assertEquals(18, scan.frontier().size());
        for (long chunk : scan.frontier()) {
            assertTrue(
                    ChunkPos.getX(chunk) == 5 || ChunkPos.getX(chunk) == 6,
                    "frontier on the east side");
        }

        receiveEmpty(tracker, 5, 6, -10, 10);
        final MapScan closed = tracker.scan();
        assertTrue(closed.frontier().isEmpty());
        assertTrue(closed.explored());
        assertEquals(chunks(0, 0, 2, 1), closed.mapChunks());
    }

    @Test
    void chunkArrivingInTheFrontierGrowsTheMapAndReopensIt() {
        final MapTracker tracker = new MapTracker(3);
        receiveEmpty(tracker, -10, 4, -10, 10);
        tracker.observe(0, 0, true);
        tracker.setStart(0, 0);
        assertTrue(tracker.scan().explored(), "everything within 4 of (0, 0) has arrived");

        tracker.observe(4, 0, true);
        tracker.observe(5, 0, true);
        final MapScan grown = tracker.scan();
        assertEquals(chunks(0, 0, 4, 0, 5, 0), grown.mapChunks());
        assertFalse(grown.explored());
        assertTrue(grown.frontier().contains(ChunkPos.pack(9, 0)));
    }

    @Test
    void emptyStartWithNothingNearbyIsNeverExplored() {
        final MapTracker tracker = new MapTracker(3);
        receiveEmpty(tracker, -10, 10, -10, 10);
        tracker.setStart(0, 0);

        final MapScan scan = tracker.scan();

        assertTrue(scan.mapChunks().isEmpty());
        assertTrue(scan.frontier().isEmpty());
        assertFalse(scan.explored());
    }

    @Test
    void emptyStartChunkStillFindsTheMapBelowOrBeside() {
        final MapTracker tracker = new MapTracker(3);
        receiveEmpty(tracker, -10, 10, -10, 10);
        tracker.observe(3, 0, true);
        tracker.setStart(0, 0);

        assertEquals(chunks(3, 0), tracker.scan().mapChunks());
    }

    @Test
    void startChunkChoosesBetweenWaitingBoxAndMap() {
        final MapTracker tracker = new MapTracker(3);
        receiveEmpty(tracker, -10, 30, -10, 10);
        tracker.observe(0, 0, true);
        tracker.observe(15, 0, true);
        tracker.observe(16, 0, true);
        tracker.setStart(0, 0);
        assertEquals(chunks(0, 0), tracker.scan().mapChunks());

        tracker.setStart(15, 0);
        final MapScan map = tracker.scan();
        assertEquals(chunks(15, 0, 16, 0), map.mapChunks());
        assertTrue(map.explored());
    }

    @Test
    void neverArrivedChunksBlockExplorationAndAnArrivingFilledOneGrowsTheMap() {
        final MapTracker tracker = new MapTracker(1);
        receiveEmpty(tracker, -10, 1, -10, 10);
        for (int z = -10; z <= 10; z++) {
            if (z != 0) {
                tracker.observe(2, z, false);
            }
        }
        tracker.observe(0, 0, true);
        tracker.setStart(0, 0);

        tracker.noteMissing(2, 0, 100, 160);
        final MapScan waiting = tracker.scan();
        assertTrue(
                waiting.frontier().contains(ChunkPos.pack(2, 0)), "below the limit it is unknown");
        assertFalse(waiting.explored());

        tracker.noteMissing(2, 0, 100, 160);
        final MapScan neverArrived = tracker.scan();
        assertTrue(neverArrived.frontier().isEmpty());
        assertEquals(chunks(2, 0), neverArrived.neverArrived());
        assertTrue(neverArrived.onlyNeverArrivedLeft());
        assertFalse(neverArrived.explored(), "a chunk that never arrived may still hold the map");

        tracker.observe(2, 0, true);
        final MapScan grown = tracker.scan();
        assertEquals(chunks(0, 0, 2, 0), grown.mapChunks());
        assertTrue(grown.neverArrived().isEmpty());
        assertFalse(grown.explored());
        assertTrue(grown.frontier().contains(ChunkPos.pack(4, 0)), "within 2 of (2, 0)");

        receiveEmpty(tracker, 3, 4, -10, 10);
        assertTrue(tracker.scan().explored());
    }

    @Test
    void forgettingNeverArrivedChunksMakesThemUnknownAgain() {
        final MapTracker tracker = new MapTracker(0);
        tracker.setStart(0, 0);
        tracker.observe(0, 0, true);
        tracker.noteMissing(1, 0, 10, 10);
        assertTrue(tracker.scan().neverArrived().contains(ChunkPos.pack(1, 0)));
        tracker.forgetNeverArrived();
        final MapScan scan = tracker.scan();
        assertTrue(scan.neverArrived().isEmpty());
        assertTrue(scan.frontier().contains(ChunkPos.pack(1, 0)));
        assertTrue(scan.mapChunks().contains(ChunkPos.pack(0, 0)));
    }

    @Test
    void changingTheTimeoutAlsoForgetsPartlyElapsedWaits() {
        final MapTracker tracker = new MapTracker(0);
        tracker.observe(0, 0, true);
        tracker.noteMissing(1, 0, 150, 160);
        tracker.forgetNeverArrived();
        tracker.noteMissing(1, 0, 10, 100);
        final long edge = ChunkPos.pack(1, 0);
        assertTrue(tracker.scan().frontier().contains(edge));
        assertTrue(tracker.scan().neverArrived().isEmpty());
        tracker.noteMissing(1, 0, 90, 100);
        assertEquals(chunks(1, 0), tracker.scan().neverArrived());
    }

    @Test
    void neverArrivedLimitOfZeroTurnsTheHintOff() {
        final MapTracker tracker = new MapTracker(3);
        tracker.setStart(0, 0);
        tracker.noteMissing(0, 0, 10_000, 0);
        assertTrue(tracker.scan().neverArrived().isEmpty());
        assertTrue(tracker.scan().frontier().contains(ChunkPos.pack(0, 0)));
    }

    @Test
    void clearForgetsEveryChunk() {
        final MapTracker tracker = new MapTracker(3);
        receiveEmpty(tracker, -10, 10, -10, 10);
        tracker.observe(0, 0, true);
        tracker.setStart(0, 0);
        assertTrue(tracker.scan().explored());

        tracker.clear();
        final MapScan scan = tracker.scan();
        assertTrue(scan.mapChunks().isEmpty());
        assertEquals(81, scan.frontier().size());
    }

    @Test
    void nearestPicksTheClosestChunk() {
        assertEquals(
                ChunkPos.pack(2, 1),
                MapScan.nearest(chunks(10, 10, 2, 1, -5, 0), 0, 0).orElseThrow());
        assertTrue(MapScan.nearest(chunks(), 0, 0).isEmpty());
    }
}
