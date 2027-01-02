package io.github.brainage04.mapcomplete;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

final class MapCompleteConfigTest {
    @Test
    void consecutiveSavesLeaveOtherWritersStagingFilesIntact(@TempDir final Path directory)
            throws IOException {
        final Path file = directory.resolve("mapcomplete.json");
        final MapCompleteConfig config = new MapCompleteConfig(file);
        final Path other = directory.resolve("mapcomplete.json.tmp");
        Files.writeString(other, "unfinished");
        config.values().gap = 8;
        assertTrue(config.save());
        config.values().sounds = false;
        assertTrue(config.save());
        final MapCompleteConfig restored = new MapCompleteConfig(file);
        assertEquals(8, restored.values().gap);
        assertFalse(restored.values().sounds);
        assertEquals("unfinished", Files.readString(other));
    }
}
