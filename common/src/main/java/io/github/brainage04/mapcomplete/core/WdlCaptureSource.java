package io.github.brainage04.mapcomplete.core;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/**
 * The downloader adds a chunk to its saved-chunk index as soon as it has taken the chunk's snapshot
 * for the running download, and clears the index when a download starts and once its save has
 * finished. This source reads that index through the downloader's capture controller ({@code
 * Wdl.controller.savedChunks().snapshot(dimensionId)}) and its state ({@code Wdl.state()}). If any
 * of them is missing, as in a downloader version with other internals, every read reports {@link
 * CaptureSnapshot.EnumKind#UNREADABLE}, so the capture is never confirmed.
 */
public final class WdlCaptureSource implements ICaptureSource {
    static final String WDL_CLASS = "world.thearchive.wdl.Wdl";

    private final Method state;
    private final Object index;
    private final Method snapshot;

    private WdlCaptureSource(final Method state, final Object index, final Method snapshot) {
        this.state = state;
        this.index = index;
        this.snapshot = snapshot;
    }

    public static ICaptureSource detect(final ClassLoader loader) {
        try {
            return from(Class.forName(WDL_CLASS, false, loader));
        } catch (ClassNotFoundException | LinkageError e) {
            return ICaptureSource.ABSENT;
        }
    }

    public static ICaptureSource from(final Class<?> wdl) {
        try {
            final Method state = wdl.getMethod("state");
            final Field controllerField = wdl.getDeclaredField("controller");
            controllerField.setAccessible(true);
            final Object controller = controllerField.get(null);
            final Object index = controller.getClass().getMethod("savedChunks").invoke(controller);
            final Method snapshot = index.getClass().getMethod("snapshot", String.class);
            if (snapshot.getReturnType() != long[].class) {
                throw new NoSuchMethodException("snapshot(String) does not return long[]");
            }
            return new WdlCaptureSource(state, index, snapshot);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            final String detail = "WDL capture records not readable: " + e;
            return dimensionId -> CaptureSnapshot.unreadable(detail);
        }
    }

    @Override
    public CaptureSnapshot read(final String dimensionId) {
        try {
            if (!(this.state.invoke(null) instanceof Enum<?> current)) {
                return CaptureSnapshot.unreadable("WDL state is not an enum");
            }
            final CaptureSnapshot.EnumKind kind =
                    switch (current.name()) {
                        case "RECORDING" -> CaptureSnapshot.EnumKind.RECORDING;
                        case "SAVING" -> CaptureSnapshot.EnumKind.SAVING;
                        default -> CaptureSnapshot.EnumKind.IDLE;
                    };
            final long[] chunks = (long[]) this.snapshot.invoke(this.index, dimensionId);
            return new CaptureSnapshot(kind, new LongOpenHashSet(chunks), "");
        } catch (ReflectiveOperationException | RuntimeException e) {
            return CaptureSnapshot.unreadable("WDL capture records not readable: " + e);
        }
    }
}
