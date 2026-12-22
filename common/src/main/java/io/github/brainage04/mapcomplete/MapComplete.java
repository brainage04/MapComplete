package io.github.brainage04.mapcomplete;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import io.github.brainage04.mapcomplete.core.CaptureSnapshot;
import io.github.brainage04.mapcomplete.core.ChunkKeys;
import io.github.brainage04.mapcomplete.core.Completion;
import io.github.brainage04.mapcomplete.core.ICaptureSource;
import io.github.brainage04.mapcomplete.core.MapScan;
import io.github.brainage04.mapcomplete.core.MapTracker;
import io.github.brainage04.mapcomplete.core.WdlCaptureSource;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.SharedConstants;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientChunkCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class MapComplete {
    public static final String MOD_ID = "mapcomplete";
    public static final String MOD_NAME = "MapComplete";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_NAME);

    private static final KeyMapping.Category CATEGORY =
            KeyMapping.Category.register(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
    public static final KeyMapping RESET = key("reset", InputConstants.KEY_RBRACKET);
    public static final KeyMapping PICK_START = key("pick_start", InputConstants.KEY_LBRACKET);
    public static final KeyMapping TOGGLE_HUD = key("toggle_hud", InputConstants.KEY_BACKSLASH);

    public static final int SCAN_INTERVAL_TICKS = 10;

    /** Chunks this close to the player's chunk (along each axis) are sent by every server. */
    private static final int NEXT_TO_PLAYER = 2;

    private static final int SETTLE_TICKS = 20;

    public static final String DOWNLOADER_ID = "wdl";

    private static final int START_TIMEOUT_TICKS = 200;
    private static final double PICK_RANGE = 512.0;
    // ClientChunkCache.calculateStorageRange is private (ClientChunkCache.java:149).
    // Its three-chunk margin has no public accessor or data-driven setting.
    private static final int CLIENT_CHUNK_MARGIN = 3;
    private static final int MAX_SCAN_RADIUS_CHUNKS =
            SharedConstants.MAX_RENDER_DISTANCE + CLIENT_CHUNK_MARGIN;
    private static final float WAITING_PITCH = 1.5F;
    private static final float UNCONFIRMED_PITCH = 0.6F;
    private static final float DIRECTION_SECTOR_DEGREES = 45.0F;
    private static final float HALF_TURN_DEGREES = 180.0F;
    private static final int HUD_OFFSET = 4;
    private static final int HUD_BACKGROUND = 0x90000000;
    private static final String[] ARROWS = {"↑", "↗", "→", "↘", "↓", "↙", "←", "↖"};
    private static final String[] COMPASS = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};

    private static final MapTracker TRACKER = new MapTracker(MapCompleteConfig.DEFAULT_GAP);
    private static final Completion COMPLETION = new Completion();
    private static MapCompleteConfig config;
    private static ICaptureSource capture = ICaptureSource.ABSENT;
    private static ClientLevel trackedLevel;
    private static int levelTicks;
    private static boolean startPending;
    private static MapScan scan = MapScan.NONE;
    private static CaptureSnapshot captureSnapshot = CaptureSnapshot.ABSENT;
    private static String lastAnnouncement = "";

    private MapComplete() {}

    private static KeyMapping key(final String name, final int code) {
        return new KeyMapping(
                "key." + MOD_ID + "." + name, InputConstants.Type.KEYBOARD, code, CATEGORY);
    }

    public static void initialize(final Path configDirectory, final boolean downloaderInstalled) {
        config = MapCompleteConfig.load(configDirectory.resolve(MOD_ID + ".properties"));
        TRACKER.setGap(config.gap());
        if (downloaderInstalled) {
            capture = WdlCaptureSource.installed();
        }
    }

    public static void tick(final Minecraft client) {
        while (RESET.consumeClick()) {
            reset(client);
        }
        while (PICK_START.consumeClick()) {
            pickStart(client);
        }
        while (TOGGLE_HUD.consumeClick()) {
            toggleHud(client);
        }
        final ClientLevel level = client.level;
        final LocalPlayer player = client.player;
        if (level == null || player == null) {
            trackedLevel = null;
            return;
        }
        if (level != trackedLevel) {
            trackedLevel = level;
            levelTicks = 0;
            startOver();
            startPending = true;
        }
        levelTicks++;
        if (startPending) {
            final ChunkPos here = player.chunkPosition();
            final boolean loaded =
                    level.getChunkSource().getChunk(here.x(), here.z(), ChunkStatus.FULL, false)
                            != null;
            if (levelTicks < START_TIMEOUT_TICKS && (levelTicks < SETTLE_TICKS || !loaded)) {
                return;
            }
            TRACKER.setStart(here.x(), here.z());
            startPending = false;
        }
        if (levelTicks % SCAN_INTERVAL_TICKS == 0) {
            update(client, level, player);
        }
    }

    private static void update(
            final Minecraft client, final ClientLevel level, final LocalPlayer player) {
        final ClientChunkCache chunks = level.getChunkSource();
        final ChunkPos center = player.chunkPosition();
        final int radius =
                Math.min(
                        client.options.getEffectiveRenderDistance() + CLIENT_CHUNK_MARGIN,
                        MAX_SCAN_RADIUS_CHUNKS);
        final int limitTicks = config.neverArrivedSeconds() * SharedConstants.TICKS_PER_SECOND;
        for (int x = center.x() - radius; x <= center.x() + radius; x++) {
            for (int z = center.z() - radius; z <= center.z() + radius; z++) {
                final LevelChunk chunk = chunks.getChunk(x, z, ChunkStatus.FULL, false);
                if (chunk != null) {
                    TRACKER.observe(x, z, chunk.getHighestFilledSectionIndex() >= 0);
                } else if (Math.abs(x - center.x()) <= NEXT_TO_PLAYER
                        && Math.abs(z - center.z()) <= NEXT_TO_PLAYER) {
                    TRACKER.noteMissing(x, z, SCAN_INTERVAL_TICKS, limitTicks);
                }
            }
        }
        scan = TRACKER.scan();
        captureSnapshot = capture.read(level.dimension().identifier().toString());
        COMPLETION
                .update(scan, captureSnapshot)
                .ifPresent(announcement -> announce(client, announcement));
    }

    private static void announce(
            final Minecraft client, final Completion.EnumAnnouncement announcement) {
        final String text = announcement.message(scan, COMPLETION.uncaptured().size());
        lastAnnouncement = text;
        LOGGER.info(text);
        final ChatFormatting colour =
                switch (announcement) {
                    case CAPTURED -> ChatFormatting.GREEN;
                    case EXPLORED_WAITING -> ChatFormatting.AQUA;
                    case EXPLORED_UNCONFIRMED, EXPLORED_NOT_DOWNLOADING -> ChatFormatting.GOLD;
                    case NEVER_ARRIVED_LEFT -> ChatFormatting.YELLOW;
                };
        chat(client, Component.literal(text).withStyle(colour));
        if (!config.sounds()) {
            return;
        }
        client.getSoundManager()
                .play(
                        switch (announcement) {
                            case CAPTURED ->
                                    SimpleSoundInstance.forUI(
                                            SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, 1.0F, 1.0F);
                            case EXPLORED_WAITING ->
                                    SimpleSoundInstance.forUI(
                                            SoundEvents.NOTE_BLOCK_PLING.value(),
                                            WAITING_PITCH,
                                            1.0F);
                            case EXPLORED_UNCONFIRMED, EXPLORED_NOT_DOWNLOADING ->
                                    SimpleSoundInstance.forUI(
                                            SoundEvents.NOTE_BLOCK_BASS.value(),
                                            UNCONFIRMED_PITCH,
                                            1.0F);
                            case NEVER_ARRIVED_LEFT ->
                                    SimpleSoundInstance.forUI(
                                            SoundEvents.NOTE_BLOCK_DIDGERIDOO.value(), 1.0F, 1.0F);
                        });
    }

    private static void startOver() {
        TRACKER.clear();
        COMPLETION.reset();
        scan = MapScan.NONE;
        lastAnnouncement = "";
    }

    public static void reset(final Minecraft client) {
        startOver();
        if (client.player == null) {
            return;
        }
        final ChunkPos here = client.player.chunkPosition();
        TRACKER.setStart(here.x(), here.z());
        startPending = false;
        feedback(
                client,
                "Tracking reset: the map now starts at chunk " + here.x() + ", " + here.z() + ".");
    }

    public static void pickStart(final Minecraft client) {
        final LocalPlayer player = client.player;
        if (player == null) {
            return;
        }
        final HitResult hit = player.pick(PICK_RANGE, 1.0F, false);
        if (hit instanceof BlockHitResult block && hit.getType() == HitResult.Type.BLOCK) {
            final ChunkPos chunk = ChunkPos.containing(block.getBlockPos());
            setStart(client, chunk.x(), chunk.z(), "the block you are looking at");
        } else {
            final ChunkPos here = player.chunkPosition();
            setStart(client, here.x(), here.z(), "your position (no block in sight)");
        }
    }

    public static void setStart(
            final Minecraft client, final int chunkX, final int chunkZ, final String reason) {
        TRACKER.setStart(chunkX, chunkZ);
        startPending = false;
        COMPLETION.reset();
        scan = TRACKER.scan();
        feedback(client, "Map start set to chunk " + chunkX + ", " + chunkZ + " (" + reason + ").");
    }

    public static void setGap(final Minecraft client, final int gap) {
        TRACKER.setGap(gap);
        config.setGap(gap);
        COMPLETION.reset();
        scan = TRACKER.scan();
        feedback(client, "Gap set to " + gap + " empty chunks.");
    }

    public static void toggleHud(final Minecraft client) {
        config.setHud(!config.hud());
        feedback(client, "HUD " + (config.hud() ? "shown" : "hidden") + ".");
    }

    public static MapScan scan() {
        return scan;
    }

    public static Completion.EnumPhase phase() {
        return COMPLETION.phase();
    }

    public static LongSet uncaptured() {
        return COMPLETION.uncaptured();
    }

    public static CaptureSnapshot captureSnapshot() {
        return captureSnapshot;
    }

    public static int gap() {
        return TRACKER.gap();
    }

    public static long start() {
        return TRACKER.start();
    }

    public static boolean startPending() {
        return startPending;
    }

    public static String lastAnnouncement() {
        return lastAnnouncement;
    }

    public static List<Component> hudLines(final Minecraft client) {
        final List<Component> lines = new ArrayList<>();
        final LocalPlayer player = client.player;
        if (player == null || trackedLevel == null) {
            return lines;
        }
        if (startPending) {
            lines.add(
                    Component.literal("MapComplete: waiting for the world to load")
                            .withStyle(ChatFormatting.GRAY));
            return lines;
        }
        final int mapChunks = scan.mapChunks().size();
        lines.add(title());
        lines.add(
                Component.literal(
                        "Map chunks: "
                                + mapChunks
                                + "   unknown frontier: "
                                + scan.frontier().size()
                                + "   (gap "
                                + TRACKER.gap()
                                + ")"));
        if (mapChunks == 0) {
            lines.add(
                    Component.literal(
                                    "No map chunk near the start: stand on the map and press "
                                            + RESET.getTranslatedKeyMessage().getString())
                            .withStyle(ChatFormatting.YELLOW));
        }
        final ChunkPos here = player.chunkPosition();
        MapScan.nearest(scan.frontier(), here.x(), here.z())
                .ifPresent(chunk -> lines.add(direction("Nearest unknown: ", player, chunk)));
        if (!scan.neverArrived().isEmpty()) {
            lines.add(
                    Component.literal(
                                    "Never arrived: "
                                            + scan.neverArrived().size()
                                            + " edge chunks (walk toward them)")
                            .withStyle(ChatFormatting.YELLOW));
            if (scan.frontier().isEmpty()) {
                MapScan.nearest(scan.neverArrived(), here.x(), here.z())
                        .ifPresent(
                                chunk ->
                                        lines.add(
                                                direction(
                                                        "Nearest never arrived: ", player, chunk)));
            }
        }
        lines.add(captureLine(mapChunks));
        if (COMPLETION.phase() == Completion.EnumPhase.EXPLORED && captureSnapshot.readable()) {
            MapScan.nearest(COMPLETION.uncaptured(), here.x(), here.z())
                    .ifPresent(
                            chunk -> lines.add(direction("Nearest uncaptured: ", player, chunk)));
        }
        return lines;
    }

    private static Component title() {
        return switch (COMPLETION.phase()) {
            case SEARCHING ->
                    Component.literal("MapComplete: exploring").withStyle(ChatFormatting.YELLOW);
            case NEVER_ARRIVED_LEFT ->
                    Component.literal("MapComplete: not complete, edge chunks never arrived")
                            .withStyle(ChatFormatting.YELLOW);
            case EXPLORED ->
                    switch (captureSnapshot.kind()) {
                        case RECORDING, SAVING ->
                                Component.literal("MapComplete: explored, waiting for WDL")
                                        .withStyle(ChatFormatting.AQUA);
                        case IDLE ->
                                Component.literal(
                                                "MapComplete: explored, WDL capture not confirmed"
                                                        + " (no download running)")
                                        .withStyle(ChatFormatting.GOLD);
                        case ABSENT, UNREADABLE ->
                                Component.literal(
                                                "MapComplete: explored, WDL capture not confirmed")
                                        .withStyle(ChatFormatting.GOLD);
                    };
            case CAPTURED ->
                    Component.literal("MapComplete: captured by WDL, safe to save")
                            .withStyle(ChatFormatting.GREEN);
        };
    }

    private static Component captureLine(final int mapChunks) {
        final int captured = mapChunks - COMPLETION.uncaptured().size();
        final String counts = captured + "/" + mapChunks + " map chunks captured";
        return switch (captureSnapshot.kind()) {
            case ABSENT ->
                    Component.literal("WDL: not installed, capture cannot be confirmed")
                            .withStyle(ChatFormatting.GRAY);
            case UNREADABLE ->
                    Component.literal("WDL: records unreadable, capture cannot be confirmed")
                            .withStyle(ChatFormatting.RED);
            case IDLE ->
                    Component.literal("WDL: not downloading (" + counts + ")")
                            .withStyle(ChatFormatting.RED);
            case RECORDING -> Component.literal("WDL: " + counts);
            case SAVING -> Component.literal("WDL: saving (" + counts + ")");
        };
    }

    private static Component direction(
            final String label, final LocalPlayer player, final long chunk) {
        final int chunkX = ChunkKeys.x(chunk);
        final int chunkZ = ChunkKeys.z(chunk);
        final double dx =
                SectionPos.sectionToBlockCoord(chunkX, SectionPos.SECTION_HALF_SIZE)
                        - player.getX();
        final double dz =
                SectionPos.sectionToBlockCoord(chunkZ, SectionPos.SECTION_HALF_SIZE)
                        - player.getZ();
        final int distance = (int) Math.round(Math.sqrt(dx * dx + dz * dz));
        final float bearing = (float) (Math.atan2(-dx, dz) * Mth.RAD_TO_DEG);
        final float relative = Mth.wrapDegrees(bearing - player.getYRot());
        final String arrow =
                ARROWS[
                        Math.floorMod(
                                Math.round(relative / DIRECTION_SECTOR_DEGREES), ARROWS.length)];
        final String compass =
                COMPASS[
                        Math.floorMod(
                                Math.round(
                                        (bearing + HALF_TURN_DEGREES) / DIRECTION_SECTOR_DEGREES),
                                COMPASS.length)];
        return Component.literal(
                label
                        + arrow
                        + " "
                        + distance
                        + " blocks "
                        + compass
                        + " (chunk "
                        + chunkX
                        + ", "
                        + chunkZ
                        + ")");
    }

    public static void renderHud(
            final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
        final Minecraft client = Minecraft.getInstance();
        if (config == null || !config.hud() || client.gui.hud.isHidden()) {
            return;
        }
        final List<Component> lines = hudLines(client);
        if (lines.isEmpty()) {
            return;
        }
        final Font font = client.font;
        int width = 0;
        for (Component line : lines) {
            width = Math.max(width, font.width(line));
        }
        final int x = HUD_OFFSET;
        final int y = HUD_OFFSET;
        final int lineHeight = font.lineHeight + 1;
        graphics.fill(
                x - 2, y - 2, x + width + 2, y + lines.size() * lineHeight + 1, HUD_BACKGROUND);
        for (int i = 0; i < lines.size(); i++) {
            graphics.text(font, lines.get(i), x, y + i * lineHeight, 0xFFFFFFFF, true);
        }
    }

    private static void feedback(final Minecraft client, final String text) {
        chat(client, Component.literal(text));
    }

    private static void chat(final Minecraft client, final Component text) {
        client.gui
                .hud
                .getChat()
                .addClientSystemMessage(
                        Component.literal("[" + MOD_NAME + "] ")
                                .withStyle(ChatFormatting.GRAY)
                                .append(text));
    }

    public static <S> LiteralArgumentBuilder<S> command() {
        return LiteralArgumentBuilder.<S>literal(MOD_ID)
                .executes(context -> run(MapComplete::status))
                .then(
                        LiteralArgumentBuilder.<S>literal("reset")
                                .executes(context -> run(MapComplete::reset)))
                .then(
                        LiteralArgumentBuilder.<S>literal("start")
                                .executes(
                                        context ->
                                                run(
                                                        client -> {
                                                            if (client.player == null) {
                                                                return;
                                                            }
                                                            final ChunkPos here =
                                                                    client.player.chunkPosition();
                                                            setStart(
                                                                    client,
                                                                    here.x(),
                                                                    here.z(),
                                                                    "your position");
                                                        }))
                                .then(
                                        LiteralArgumentBuilder.<S>literal("look")
                                                .executes(context -> run(MapComplete::pickStart)))
                                .then(
                                        RequiredArgumentBuilder.<S, Integer>argument(
                                                        "chunkX", IntegerArgumentType.integer())
                                                .then(
                                                        RequiredArgumentBuilder
                                                                .<S, Integer>argument(
                                                                        "chunkZ",
                                                                        IntegerArgumentType
                                                                                .integer())
                                                                .executes(
                                                                        context -> {
                                                                            final int x =
                                                                                    IntegerArgumentType
                                                                                            .getInteger(
                                                                                                    context,
                                                                                                    "chunkX");
                                                                            final int z =
                                                                                    IntegerArgumentType
                                                                                            .getInteger(
                                                                                                    context,
                                                                                                    "chunkZ");
                                                                            return run(
                                                                                    client ->
                                                                                            setStart(
                                                                                                    client,
                                                                                                    x,
                                                                                                    z,
                                                                                                    "chosen chunk"));
                                                                        }))))
                .then(
                        LiteralArgumentBuilder.<S>literal("gap")
                                .executes(
                                        context ->
                                                run(
                                                        client ->
                                                                feedback(
                                                                        client,
                                                                        "Gap: "
                                                                                + TRACKER.gap()
                                                                                + " empty chunks.")))
                                .then(
                                        RequiredArgumentBuilder.<S, Integer>argument(
                                                        "chunks",
                                                        IntegerArgumentType.integer(
                                                                0, MapCompleteConfig.MAX_GAP))
                                                .executes(
                                                        context -> {
                                                            final int gap =
                                                                    IntegerArgumentType.getInteger(
                                                                            context, "chunks");
                                                            return run(
                                                                    client -> setGap(client, gap));
                                                        })))
                .then(
                        LiteralArgumentBuilder.<S>literal("hud")
                                .executes(context -> run(MapComplete::toggleHud)));
    }

    private static int run(final Consumer<Minecraft> action) {
        action.accept(Minecraft.getInstance());
        return 1;
    }

    private static void status(final Minecraft client) {
        final List<Component> lines = hudLines(client);
        if (lines.isEmpty()) {
            feedback(client, "Not in a world.");
            return;
        }
        for (Component line : lines) {
            chat(client, line);
        }
    }
}
