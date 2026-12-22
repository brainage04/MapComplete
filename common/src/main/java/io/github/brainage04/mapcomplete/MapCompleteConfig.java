package io.github.brainage04.mapcomplete;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

/** The settings in {@code config/mapcomplete.json}. A file that cannot be read stays untouched. */
public final class MapCompleteConfig {
    public static final int DEFAULT_GAP = 3;
    public static final int MAX_GAP = 16;
    public static final int MAX_NEVER_ARRIVED_SECONDS = 600;
    private static final int DEFAULT_NEVER_ARRIVED_SECONDS = 8;
    private static final Gson GSON =
            new GsonBuilder()
                    .setPrettyPrinting()
                    .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
                    .create();
    private static final Set<String> KEYS =
            GSON.toJsonTree(new Values()).getAsJsonObject().keySet();

    private final Path file;
    private Values values = new Values();
    private boolean readable;

    public MapCompleteConfig(final Path file) {
        this.file = file;
        this.reload();
    }

    /** Keeps the current settings and returns false when the file cannot be read. */
    public boolean reload() {
        try {
            if (Files.exists(this.file)) {
                this.values = parse(Files.readString(this.file));
            } else {
                this.values = new Values();
                this.write();
            }
            this.readable = true;
        } catch (IOException | JsonParseException failure) {
            MapComplete.LOGGER.warn("Could not read {}: {}", this.file, failure.toString());
            this.readable = false;
        }
        return this.readable;
    }

    /** Returns false when the settings only last until the game closes. */
    public boolean save() {
        if (!this.readable) {
            return false;
        }
        try {
            this.write();
            return true;
        } catch (IOException failure) {
            MapComplete.LOGGER.warn("Could not save {}: {}", this.file, failure.toString());
            return false;
        }
    }

    public Values values() {
        return this.values;
    }

    private void write() throws IOException {
        Files.createDirectories(this.file.getParent());
        Files.writeString(this.file, GSON.toJson(this.values) + "\n");
    }

    private static Values parse(final String json) {
        final JsonObject object = GSON.fromJson(json, JsonObject.class);
        if (object == null) {
            throw new JsonParseException("the file is empty");
        }
        final Set<String> unknown = new HashSet<>(object.keySet());
        unknown.removeAll(KEYS);
        if (!unknown.isEmpty()) {
            throw new JsonParseException("unknown settings " + unknown);
        }
        final Values values = GSON.fromJson(object, Values.class);
        requireRange("gap", values.gap, MAX_GAP);
        requireRange(
                "never_arrived_seconds", values.neverArrivedSeconds, MAX_NEVER_ARRIVED_SECONDS);
        return values;
    }

    private static void requireRange(final String key, final int value, final int max) {
        if (value < 0 || value > max) {
            throw new JsonParseException(key + " must be from 0 to " + max);
        }
    }

    public static final class Values {
        int gap = DEFAULT_GAP;
        boolean hud = true;
        boolean sounds = true;
        int neverArrivedSeconds = DEFAULT_NEVER_ARRIVED_SECONDS;
    }
}
