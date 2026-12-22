package io.github.brainage04.mapcomplete;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

public final class MapCompleteConfig {
    public static final int DEFAULT_GAP = 3;
    public static final int MAX_GAP = 16;
    private static final int DEFAULT_NEVER_ARRIVED_SECONDS = 8;
    private static final int MAX_NEVER_ARRIVED_SECONDS = 600;

    private final Path file;
    private int gap = DEFAULT_GAP;
    private boolean hud = true;
    private boolean sounds = true;
    private int neverArrivedSeconds = DEFAULT_NEVER_ARRIVED_SECONDS;

    private MapCompleteConfig(final Path file) {
        this.file = file;
    }

    public static MapCompleteConfig load(final Path file) {
        final MapCompleteConfig config = new MapCompleteConfig(file);
        if (Files.isRegularFile(file)) {
            final Properties properties = new Properties();
            try (Reader reader = Files.newBufferedReader(file)) {
                properties.load(reader);
            } catch (IOException e) {
                MapComplete.LOGGER.warn("Could not read {}, using defaults", file, e);
            }
            config.gap = intValue(properties, "gap", DEFAULT_GAP, 0, MAX_GAP);
            config.hud = Boolean.parseBoolean(properties.getProperty("hud", "true"));
            config.sounds = Boolean.parseBoolean(properties.getProperty("sounds", "true"));
            config.neverArrivedSeconds =
                    intValue(
                            properties,
                            "neverArrivedSeconds",
                            DEFAULT_NEVER_ARRIVED_SECONDS,
                            0,
                            MAX_NEVER_ARRIVED_SECONDS);
        }
        config.save();
        return config;
    }

    private static int intValue(
            final Properties properties,
            final String key,
            final int fallback,
            final int min,
            final int max) {
        try {
            final int value = Integer.parseInt(properties.getProperty(key, "").trim());
            return value < min || value > max ? fallback : value;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    public void save() {
        final Properties properties = new Properties();
        properties.setProperty("gap", Integer.toString(this.gap));
        properties.setProperty("hud", Boolean.toString(this.hud));
        properties.setProperty("sounds", Boolean.toString(this.sounds));
        properties.setProperty("neverArrivedSeconds", Integer.toString(this.neverArrivedSeconds));
        try {
            Files.createDirectories(this.file.getParent());
            try (Writer writer = Files.newBufferedWriter(this.file)) {
                properties.store(
                        writer,
                        " MapComplete settings.\n"
                                + " gap: empty chunks allowed between parts of one map (0-16).\n"
                                + " hud: show the status panel.\n"
                                + " sounds: play a sound when the map is explored or captured.\n"
                                + " neverArrivedSeconds: list a chunk the server has not sent while"
                                + " you stand next to it as never arrived after this many seconds"
                                + " (0 = never). It still keeps the map from being explored.");
            }
        } catch (IOException e) {
            MapComplete.LOGGER.warn("Could not write {}", this.file, e);
        }
    }

    public int gap() {
        return this.gap;
    }

    public void setGap(final int gap) {
        this.gap = gap;
        this.save();
    }

    public boolean hud() {
        return this.hud;
    }

    public void setHud(final boolean hud) {
        this.hud = hud;
        this.save();
    }

    public boolean sounds() {
        return this.sounds;
    }

    public int neverArrivedSeconds() {
        return this.neverArrivedSeconds;
    }
}
