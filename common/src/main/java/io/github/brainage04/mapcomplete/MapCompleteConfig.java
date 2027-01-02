package io.github.brainage04.mapcomplete;

import com.google.gson.FieldNamingPolicy;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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
                    .setStrictness(Strictness.STRICT)
                    .setFieldNamingPolicy(FieldNamingPolicy.LOWER_CASE_WITH_UNDERSCORES)
                    .create();
    private static final Set<String> KEYS =
            GSON.toJsonTree(new Values()).getAsJsonObject().keySet();

    private final Path file;
    private Values values = new Values();
    private String loadedText;

    public MapCompleteConfig(final Path file) {
        this.file = file;
        this.reload();
    }

    /** Keeps the current settings and returns false when the file cannot be read. */
    public boolean reload() {
        try {
            if (Files.notExists(this.file)) {
                this.write(new Values());
            }
            final String text = Files.readString(this.file);
            this.values = parse(text);
            this.loadedText = text;
        } catch (IOException | JsonParseException failure) {
            MapComplete.LOGGER.warn(
                    "Could not read {}: {}", this.file, failure.toString().replaceAll("\\s+", " "));
            this.loadedText = null;
        }
        return this.loadedText != null;
    }

    /** Returns false when the settings only last until the game closes. */
    public boolean save() {
        if (this.loadedText == null) {
            return false;
        }
        try {
            if (!this.loadedText.equals(Files.readString(this.file))) {
                MapComplete.LOGGER.warn(
                        "{} changed on disk; use /mapcomplete config reload before saving.",
                        this.file);
                return false;
            }
            this.loadedText = this.write(this.values);
            return true;
        } catch (IOException failure) {
            MapComplete.LOGGER.warn("Could not save {}: {}", this.file, failure.toString());
            return false;
        }
    }

    public Values values() {
        return this.values;
    }

    private String write(final Values written) throws IOException {
        final Path directory = Files.createDirectories(this.file.toAbsolutePath().getParent());
        final String text = GSON.toJson(written) + "\n";
        final Path complete =
                Files.createTempFile(directory, this.file.getFileName() + ".", ".tmp");
        try {
            Files.writeString(complete, text);
            Files.move(complete, this.file, StandardCopyOption.ATOMIC_MOVE);
            return text;
        } finally {
            Files.deleteIfExists(complete);
        }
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
        final Values values = new Values();
        values.gap = number(object, "gap", values.gap, MAX_GAP);
        values.sounds = bool(object, "sounds", values.sounds);
        values.neverArrivedSeconds =
                number(
                        object,
                        "never_arrived_seconds",
                        values.neverArrivedSeconds,
                        MAX_NEVER_ARRIVED_SECONDS);
        return values;
    }

    // Reading a JsonObject into a class, Gson takes "typo" as false and 1.9 as 1.
    private static boolean bool(final JsonObject object, final String key, final boolean missing) {
        final JsonElement value = object.get(key);
        if (value == null) {
            return missing;
        }
        if (value instanceof JsonPrimitive primitive && primitive.isBoolean()) {
            return primitive.getAsBoolean();
        }
        throw new JsonParseException(key + " must be true or false");
    }

    private static int number(
            final JsonObject object, final String key, final int missing, final int max) {
        final JsonElement value = object.get(key);
        if (value == null) {
            return missing;
        }
        if (value instanceof JsonPrimitive primitive
                && primitive.isNumber()
                && primitive.getAsString().matches("\\d{1,3}")
                && primitive.getAsInt() <= max) {
            return primitive.getAsInt();
        }
        throw new JsonParseException(key + " must be a whole number from 0 to " + max);
    }

    public static final class Values {
        int gap = DEFAULT_GAP;
        boolean sounds = true;
        int neverArrivedSeconds = DEFAULT_NEVER_ARRIVED_SECONDS;
    }
}
