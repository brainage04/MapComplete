package io.github.brainage04.mapcomplete.core;

import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import it.unimi.dsi.fastutil.longs.LongSets;
import java.util.Optional;
import org.jetbrains.annotations.Nullable;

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
            final String received =
                    "Map explored, "
                            + (mapChunks == 1 ? "" : "all ")
                            + count(mapChunks, "map chunk")
                            + " received. ";
            return switch (this) {
                case NEVER_ARRIVED_LEFT ->
                        "Map explored except "
                                + count(scan.neverArrived().size(), "edge chunk")
                                + " that never arrived. Walk toward "
                                + (scan.neverArrived().size() == 1 ? "it" : "them")
                                + ". Not complete yet.";
                case EXPLORED_UNCONFIRMED ->
                        received + "WDL capture not confirmed, save and check.";
                case EXPLORED_NOT_DOWNLOADING ->
                        received + "WDL capture not confirmed, no WDL download is running.";
                case EXPLORED_WAITING ->
                        received + "Waiting for WDL to capture " + uncaptured + " more.";
                case CAPTURED ->
                        (mapChunks == 1 ? "" : "All ")
                                + count(mapChunks, "map chunk")
                                + " captured by WDL, safe to save.";
            };
        }
    }

    /** {@code 1 block}, {@code 2 blocks}. */
    public static String count(final int number, final String noun) {
        return number + " " + noun + (number == 1 ? "" : "s");
    }

    public static String capturedCount(final int captured, final int mapChunks) {
        return captured + "/" + count(mapChunks, "map chunk") + " captured";
    }

    private EnumPhase phase = EnumPhase.SEARCHING;
    private LongSet uncaptured = LongSets.EMPTY_SET;
    private final LongArrayList missing = new LongArrayList();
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
        this.missing.clear();
        this.missing.trim();
    }

    public Optional<EnumAnnouncement> update(final MapScan scan, final CaptureSnapshot capture) {
        if (scan == this.lastScan && capture == this.lastCapture) {
            return Optional.empty();
        }
        this.lastScan = scan;
        this.lastCapture = capture;
        this.uncaptured = this.uncaptured(scan.mapChunks(), capture);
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

    private LongSet uncaptured(final LongSet mapChunks, final CaptureSnapshot capture) {
        if (capture.captured().isEmpty()) {
            return mapChunks;
        }
        this.missing.clear();
        for (final LongIterator chunks = mapChunks.iterator(); chunks.hasNext(); ) {
            final long chunk = chunks.nextLong();
            if (!capture.captured(chunk)) {
                this.missing.add(chunk);
            }
        }
        return this.missing.isEmpty() ? LongSets.EMPTY_SET : new LongOpenHashSet(this.missing);
    }

    private static EnumAnnouncement exploredAnnouncement(final CaptureSnapshot.EnumKind kind) {
        return switch (kind) {
            case RECORDING, SAVING -> EnumAnnouncement.EXPLORED_WAITING;
            case IDLE -> EnumAnnouncement.EXPLORED_NOT_DOWNLOADING;
            case ABSENT, UNREADABLE -> EnumAnnouncement.EXPLORED_UNCONFIRMED;
        };
    }
}
