package io.github.brainage04.mapcomplete.core;

@FunctionalInterface
public interface ICaptureSource {
    ICaptureSource ABSENT = dimensionId -> CaptureSnapshot.ABSENT;

    CaptureSnapshot read(String dimensionId);
}
