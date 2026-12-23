package io.github.brainage04.mapcomplete.core;

import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.Optional;
import org.jspecify.annotations.Nullable;

/**
 * Captured is only ever reported from the downloader's records, never from elapsed time. With no
 * readable downloader the map can only become explored, and the announcement says the capture is
 * not confirmed.
 */
public final class Completion {
    public enum EnumPhase {
        SEARCHING,
        NEVER_ARRIVED_LEFT,
        EXPLORED,
        CAPTURED
    }

    public enum EnumAnnouncement {
        NEVER_ARRIVED_LEFT,
        EXPLORED_UNCONFIRMED,
        EXPLORED_NOT_DOWNLOADING,
        EXPLORED_WAITING,
        CAPTURED;

        public String message(final MapScan scan, final int uncaptured) {
            final int mapChunks = scan.mapChunks().size();
            return switch (this) {
                case NEVER_ARRIVED_LEFT ->
                        "Map explored except "
                                + scan.neverArrived().size()
                                + " edge chunks that never arrived: walk toward them. Not complete"
                                + " yet.";
                case EXPLORED_UNCONFIRMED ->
                        "Map explored: all "
                                + mapChunks
                                + " map chunks received. WDL capture not confirmed, save and"
                                + " check.";
                case EXPLORED_NOT_DOWNLOADING ->
                        "Map explored: all "
                                + mapChunks
                                + " map chunks received. WDL capture not confirmed: no WDL"
                                + " download is running.";
                case EXPLORED_WAITING ->
                        "Map explored: all "
                                + mapChunks
                                + " map chunks received. Waiting for WDL to capture "
                                + uncaptured
                                + " more.";
                case CAPTURED -> "All " + mapChunks + " map chunks captured by WDL: safe to save.";
            };
        }
    }

    private EnumPhase phase = EnumPhase.SEARCHING;
    private LongSet uncaptured = LongSets.EMPTY_SET;
    private @Nullable MapScan lastScan;
    private @Nullable CaptureSnapshot lastCapture;

    public EnumPhase phase() {
        return this.phase;
    }

    public LongSet uncaptured() {
        return this.uncaptured;
    }

    public void reset() {
        this.phase = EnumPhase.SEARCHING;
        this.uncaptured = LongSets.EMPTY_SET;
        this.lastScan = null;
        this.lastCapture = null;
    }

    public Optional<EnumAnnouncement> update(final MapScan scan, final CaptureSnapshot capture) {
        if (scan == this.lastScan && capture == this.lastCapture) {
            return Optional.empty();
        }
        this.lastScan = scan;
        this.lastCapture = capture;
        this.uncaptured = uncaptured(scan.mapChunks(), capture);
        final EnumPhase next;
        if (scan.explored()) {
            next =
                    capture.readable() && this.uncaptured.isEmpty()
                            ? EnumPhase.CAPTURED
                            : EnumPhase.EXPLORED;
        } else if (scan.onlyNeverArrivedLeft()) {
            next = EnumPhase.NEVER_ARRIVED_LEFT;
        } else {
            next = EnumPhase.SEARCHING;
        }
        final EnumPhase previous = this.phase;
        this.phase = next;
        if (next.ordinal() <= previous.ordinal()) {
            return Optional.empty();
        }
        return Optional.of(
                switch (next) {
                    case CAPTURED -> EnumAnnouncement.CAPTURED;
                    case EXPLORED -> exploredAnnouncement(capture.kind());
                    case NEVER_ARRIVED_LEFT -> EnumAnnouncement.NEVER_ARRIVED_LEFT;
                    case SEARCHING ->
                            throw new IllegalStateException("SEARCHING is the lowest phase");
                });
    }

    private static LongSet uncaptured(final LongSet mapChunks, final CaptureSnapshot capture) {
        if (capture.captured().isEmpty()) {
            return mapChunks;
        }
        int count = 0;
        for (final LongIterator chunks = mapChunks.iterator(); chunks.hasNext(); ) {
            if (!capture.captured(chunks.nextLong())) {
                count++;
            }
        }
        if (count == 0) {
            return LongSets.EMPTY_SET;
        }
        // Sized up front: growing a set while filling it in another set's order is quadratic.
        final LongOpenHashSet missing = new LongOpenHashSet(count);
        for (final LongIterator chunks = mapChunks.iterator(); chunks.hasNext(); ) {
            final long chunk = chunks.nextLong();
            if (!capture.captured(chunk)) {
                missing.add(chunk);
            }
        }
        return missing;
    }

    private static EnumAnnouncement exploredAnnouncement(final CaptureSnapshot.EnumKind kind) {
        return switch (kind) {
            case RECORDING, SAVING -> EnumAnnouncement.EXPLORED_WAITING;
            case IDLE -> EnumAnnouncement.EXPLORED_NOT_DOWNLOADING;
            case ABSENT, UNREADABLE -> EnumAnnouncement.EXPLORED_UNCONFIRMED;
        };
    }
}
