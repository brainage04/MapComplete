package io.github.brainage04.mapcomplete;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.serialization.JsonOps;
import io.github.brainage04.mapcomplete.core.Completion;
import io.github.brainage04.minecraftmodconventions.ClientGameTestCommands;
import io.github.brainage04.minecraftmodconventions.ClientGameTestPlayerActions;
import io.github.brainage04.minecraftmodconventions.ClientGameTestRecorder;
import io.github.brainage04.minecraftmodconventions.ClientGameTestServers;
import io.github.brainage04.minecraftmodconventions.ClientGameTestStages;
import io.github.brainage04.minecraftmodconventions.ClientGameTestWaits;
import io.github.brainage04.minecraftmodconventions.PerformanceOverlayPlacement;
import io.github.brainage04.minecraftmodconventions.RecordingPerformance;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Properties;
import java.util.Set;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.Vec3;

/**
 * The film of MapComplete: a player flies over a map of islands to receive all of it, first without
 * the panel and then with it, and then has World Downloader capture the same map.
 *
 * <p>The server sends chunks only a short way around the player, because arriving chunks are what
 * the mod is about.
 */
@SuppressWarnings("UnstableApiUsage") // Fabric's GameTest API is marked unstable
public final class MapCompleteShowcase {
    private static final String VOID_WORLD =
            "{\"layers\":[{\"block\":\"minecraft:air\",\"height\":1}],"
                    + "\"biome\":\"minecraft:the_void\",\"features\":false,\"lakes\":false,"
                    + "\"structure_overrides\":[]}";

    private static final int GROUND = 64;
    private static final double FLIGHT_Y = GROUND + 9.0D;

    /** The islands' chunks, all in one row to the east, and one further from the others. */
    private static final int FIRST_ISLAND = 0;

    private static final int SECOND_ISLAND = 4;
    private static final int THIRD_ISLAND = 8;
    private static final int LAST_ISLAND = 12;
    private static final int LONE_ISLAND = 17;

    /** Over the gap before the last island, where both it and the lone island are in view. */
    private static final int BEFORE_LAST_ISLAND = 10;

    /** Far enough that chunks only arrive at the edge of the picture. */
    private static final int VIEW_CHUNKS = 8;

    private static final float EAST = -90.0F;
    private static final float WEST = 90.0F;
    private static final float DOWN = 18.0F;

    private static final int TIMEOUT_TICKS = 600;
    private static final int TYPED_TICKS = 8;
    private static final int READ_TICKS = 20;

    private static final int GUI_SCALE = 2;
    private static final int SETTLED_TICKS = 40;
    private static final int HIDDEN_TICKS = 12;
    private static final int ANSWER_READ_TICKS = 6;
    private static final double FROM_MIDDLE = 12.0D;
    private static final double PAST_MIDDLE = 26.0D;
    private static final int ANSWER_TICKS = 2;
    private static final int LOAD_TIMEOUT_TICKS = 2400;

    private final ClientGameTestContext context;
    private final TestDedicatedServerContext server;

    private MapCompleteShowcase(
            final ClientGameTestContext context, final TestDedicatedServerContext server) {
        this.context = context;
        this.server = server;
    }

    public static void film(final ClientGameTestContext context) {
        final Path downloader = FabricLoader.getInstance().getConfigDir().resolve("wdl.properties");
        try {
            final byte[] before = Files.exists(downloader) ? Files.readAllBytes(downloader) : null;
            try {
                // World Downloader draws its status line where the film has its stopwatch. It
                // reads its settings again at the start of each download.
                Files.writeString(downloader, "showHud=false\n");
                record(context);
            } finally {
                if (before == null) {
                    Files.deleteIfExists(downloader);
                } else {
                    Files.write(downloader, before);
                }
                // The mod saves this choice, and the film ends without the panel.
                context.runOnClient(client -> MapPanel.show(true));
            }
        } catch (final IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    private static void record(final ClientGameTestContext context) {
        final Properties properties = ClientGameTestServers.flatServerProperties();
        properties.setProperty("view-distance", Integer.toString(VIEW_CHUNKS));
        properties.setProperty("gamemode", "creative");
        ClientGameTestRecorder.startRecording(context);
        try (TestDedicatedServerContext server =
                context.worldBuilder()
                        .adjustSettings(MapCompleteShowcase::voidWorld)
                        .createServer(properties)) {
            server.runOnServer(RecordingPerformance::trackServer);
            server.runOnServer(MapCompleteShowcase::buildIslands);
            try {
                ClientGameTestServers.connectToDedicatedServer(
                        context, server, "MapComplete showcase");
                new MapCompleteShowcase(context, server).film();
            } finally {
                ClientGameTestServers.disconnectFromDedicatedServer(context);
            }
        } finally {
            RecordingPerformance.untrackServer();
            ClientGameTestRecorder.stopRecording(context);
        }
    }

    private void film() {
        // The server sends chunks only as far as the client last asked for.
        ClientGameTestStages.allowSettingForTake(
                this.context, "renderDistance", "Every island, and no chunk that arrives late");
        ClientGameTestStages.allowSettingForTake(
                this.context, "guiScale", "Fit the panel beside the caption");
        ClientGameTestStages.allowArrivingChunks(
                this.context, "The mod counts the chunks that arrive while the player flies");
        // The mod's own panel takes the corner where the recorder puts its numbers.
        ClientGameTestRecorder.placePerformanceOverlay(
                this.context, PerformanceOverlayPlacement.TOP_RIGHT);
        this.context.runOnClient(
                client -> {
                    client.options.guiScale().set(GUI_SCALE);
                    client.resizeGui();
                    client.options.renderDistance().set(VIEW_CHUNKS);
                    client.options.broadcastOptions();
                });
        this.server.runOnServer(
                minecraftServer -> {
                    final ServerPlayer player = player(minecraftServer);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                    placeOver(player, FIRST_ISLAND, EAST);
                });
        this.waitUntil(client -> client.player.getAbilities().flying, "the player flies");
        ClientGameTestWaits.waitForWholeView(this.context, SETTLED_TICKS, LOAD_TIMEOUT_TICKS);

        this.togglePanel();
        ClientGameTestCommands.clearChat(this.context);
        this.stage(
                "map.vanilla",
                "Fly over a map to receive all of it",
                "Vanilla behavior (nothing shows which chunks are missing)",
                () -> {
                    this.allowFlight();
                    this.flyPast(SECOND_ISLAND);
                });

        this.travelTo(FIRST_ISLAND, EAST);
        this.press(InputConstants.KEY_RBRACKET);
        this.settle();
        ClientGameTestCommands.clearChat(this.context);
        this.stage(
                "map.panel",
                "The panel shows what is missing",
                "Chunks received, chunks still unknown, and an arrow to the nearest one",
                () -> {
                    this.allowFlight();
                    this.togglePanel();
                    this.expect("MapComplete: exploring");
                    this.rest(READ_TICKS);
                    this.flyPast(SECOND_ISLAND);
                });
        this.stage(
                "map.explored",
                "Every chunk received",
                "A message and a sound tell you when nothing is missing",
                () -> {
                    this.allowNewStart("The flight goes on");
                    this.allowFlight();
                    this.flyUntil(Completion.EnumPhase.EXPLORED);
                });

        this.travelTo(LAST_ISLAND, WEST);
        ClientGameTestCommands.clearChat(this.context);
        this.stage(
                "wdl.start",
                "With World Downloader",
                "The panel counts the map chunks a running download has captured",
                () -> {
                    this.allowNewStart("The download starts at the far end of the map");
                    // The panel's own answer is the one to wait for.
                    ClientGameTestStages.hold(
                            () ->
                                    ClientGameTestCommands.typeCommand(
                                            this.context, "wdl start islands", TYPED_TICKS));
                    this.expectInScene("MapComplete: explored, waiting for WDL");
                });
        this.expect("Nearest Uncaptured: ");
        this.stage(
                "wdl.captured",
                "Fly to what the download has not captured",
                "A message and a sound tell you when it is safe to save",
                () -> {
                    this.allowFlight();
                    this.flyUntil(Completion.EnumPhase.CAPTURED);
                });
        ClientGameTestCommands.runCommand(this.context, "wdl stop");
        this.expect("WDL is not downloading");

        this.travelTo(BEFORE_LAST_ISLAND, EAST);
        ClientGameTestCommands.clearChat(this.context);
        this.stage(
                "gap",
                "Which islands belong to the map",
                "/mapcomplete config gap sets how many empty chunks may lie between islands",
                () -> {
                    this.allowNewStart("The last island is in view from here");
                    this.expect("Map Chunks: 4 ");
                    this.type("mapcomplete config gap 4");
                    this.expect("Map Chunks: 5 ");
                    this.rest(ANSWER_READ_TICKS);
                });
        ClientGameTestCommands.runCommand(this.context, "mapcomplete config gap 3");

        this.travelTo(LONE_ISLAND, WEST);
        ClientGameTestCommands.runCommand(this.context, "mapcomplete start");
        ClientGameTestPlayerActions.lookAt(this.context, middleOf(LAST_ISLAND));
        this.settle();
        ClientGameTestCommands.clearChat(this.context);
        this.stage(
                "start.look",
                "You start in a lobby away from the map",
                "[ starts the map at the block you look at",
                () -> {
                    this.allowNewStart("The lobby is an island of its own");
                    this.expect("Map Chunks: 1 ");
                    this.press(InputConstants.KEY_LBRACKET);
                    this.expect("Map Chunks: 4 ");
                });
        ClientGameTestCommands.runCommand(this.context, "mapcomplete start");
        this.settle();
        ClientGameTestCommands.clearChat(this.context);
        this.stage(
                "start.chunk",
                "Or name the chunk where the map starts",
                "/mapcomplete start <chunkX> <chunkZ>",
                () -> {
                    this.type("mapcomplete start %d 0".formatted(LAST_ISLAND));
                    this.expectInScene("Map Chunks: 4 ");
                    this.rest(ANSWER_READ_TICKS / 2);
                });
        ClientGameTestCommands.clearChat(this.context);
        this.stage(
                "start.reset",
                "A new game on the same server",
                "] forgets every chunk and starts a new map where you are",
                () -> {
                    this.press(InputConstants.KEY_RBRACKET);
                    this.expectInScene("Map Chunks: 1 ");
                });
        ClientGameTestCommands.clearChat(this.context);
        this.stage(
                "panel.chat",
                "\\ hides the panel",
                "/mapcomplete prints it in chat",
                () -> {
                    this.togglePanel();
                    this.rest(HIDDEN_TICKS);
                    this.type("mapcomplete");
                    ClientGameTestCommands.awaitChat(this.context, "Map Chunks: 1 ");
                });
    }

    private void stage(
            final String id, final String title, final String subtitle, final Runnable action) {
        ClientGameTestStages.markStage(id);
        ClientGameTestRecorder.showStep(this.context, id, title, subtitle);
        action.run();
        ClientGameTestStages.endStage(this.context, id);
    }

    private void allowFlight() {
        ClientGameTestStages.allowWalk(
                this.context, "Chunks arrive only while the player flies over the map");
    }

    private void allowNewStart(final String reason) {
        ClientGameTestStages.allowNewStart(this.context, reason);
    }

    private void rest(final int ticks) {
        ClientGameTestStages.hold(this.context, ticks);
    }

    private void press(final int key) {
        this.context.getInput().holdKeyFor(key, ClientGameTestPlayerActions.VISIBLE_PRESS_TICKS);
        this.context.waitTicks(ClientGameTestPlayerActions.RELEASED_GAP_TICKS);
    }

    private void togglePanel() {
        this.press(InputConstants.KEY_BACKSLASH);
    }

    private void type(final String command) {
        ClientGameTestStages.hold(
                () -> ClientGameTestCommands.typeCommand(this.context, command, TYPED_TICKS));
        this.context.waitTicks(ANSWER_TICKS);
    }

    /** Two scans of the mod, so the panel shows the scene as it is. */
    private void settle() {
        this.context.waitTicks(2 * MapComplete.SCAN_INTERVAL_TICKS + 1);
    }

    /** The panel follows at the mod's next scan, and until then the picture stands still. */
    private void expectInScene(final String text) {
        ClientGameTestStages.hold(() -> this.expect(text));
    }

    private void expect(final String text) {
        this.waitUntil(
                client ->
                        MapComplete.hud().stream()
                                .map(Component::getString)
                                .anyMatch(line -> line.contains(text)),
                "the panel shows " + text);
    }

    private void waitUntil(final Predicate<Minecraft> condition, final String expected) {
        for (int tick = 0; tick < TIMEOUT_TICKS; tick++) {
            if (this.context.computeOnClient(condition::test)) {
                return;
            }
            this.context.waitTick();
        }
        throw new AssertionError(
                "Expected that "
                        + expected
                        + ", but the panel reads "
                        + this.context.computeOnClient(
                                client ->
                                        MapComplete.hud().stream()
                                                .map(Component::getString)
                                                .toList()));
    }

    /** Sprints through the air until the player is over an island in the row it looks along. */
    private void flyTo(final int island) {
        final double x = middleOf(island).x;
        final boolean eastward = this.context.computeOnClient(client -> client.player.getX() < x);
        this.fly(
                client -> eastward ? client.player.getX() >= x : client.player.getX() <= x,
                "the player reaches the island in chunk " + island);
    }

    /** Flies on until the next island is large enough in view for the next flight to show. */
    private void flyPast(final int island) {
        final double x = middleOf(island).x + PAST_MIDDLE;
        this.fly(client -> client.player.getX() >= x, "the player passes chunk " + island);
        this.brake();
    }

    private void flyUntil(final Completion.EnumPhase phase) {
        this.fly(client -> MapComplete.phase() == phase, "the map is " + phase);
        this.brake();
    }

    /** Without this the player drifts on for seconds. */
    private void brake() {
        this.context.runOnClient(client -> client.player.setDeltaMovement(Vec3.ZERO));
    }

    private void fly(final Predicate<Minecraft> arrived, final String expected) {
        this.context.getInput().holdKey(options -> options.keyUp);
        this.context.getInput().holdKey(options -> options.keySprint);
        try {
            this.waitUntil(arrived, expected);
        } finally {
            this.context.getInput().releaseKey(options -> options.keySprint);
            this.context.getInput().releaseKey(options -> options.keyUp);
        }
    }

    /** Flies to an island between two scenes, so the chunks around it are already there. */
    private void travelTo(final int island, final float yaw) {
        ClientGameTestPlayerActions.lookLevel(this.context, middleOf(island));
        this.flyTo(island);
        this.context.waitTicks(SETTLED_TICKS);
        this.server.runOnServer(minecraftServer -> placeOver(player(minecraftServer), island, yaw));
        ClientGameTestWaits.waitForWholeView(this.context, SETTLED_TICKS, LOAD_TIMEOUT_TICKS);
        this.settle();
    }

    /** In the air before an island, so that the player looks across it. */
    private static void placeOver(final ServerPlayer player, final int island, final float yaw) {
        final Vec3 middle = middleOf(island);
        final double x = middle.x + (yaw == EAST ? -FROM_MIDDLE : FROM_MIDDLE);
        player.teleportTo(player.level(), x, FLIGHT_Y, middle.z, Set.of(), yaw, DOWN, true);
    }

    private static Vec3 middleOf(final int island) {
        return new Vec3(
                SectionPos.sectionToBlockCoord(island, SectionPos.SECTION_HALF_SIZE) + 0.5D,
                GROUND + 1.0D,
                8.5D);
    }

    private static ServerPlayer player(final MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    private static void voidWorld(final WorldCreationUiState creator) {
        creator.updateDimensions(
                (registries, dimensions) ->
                        dimensions.replaceOverworldGenerator(
                                registries,
                                new FlatLevelSource(
                                        FlatLevelGeneratorSettings.CODEC
                                                .parse(
                                                        registries.createSerializationContext(
                                                                JsonOps.INSTANCE),
                                                        JsonParser.parseString(VOID_WORLD))
                                                .getOrThrow())));
    }

    private static void buildIslands(final MinecraftServer server) {
        server.setDefaultGameType(GameType.CREATIVE);
        server.setRespawnData(
                LevelData.RespawnData.of(
                        Level.OVERWORLD, BlockPos.containing(middleOf(FIRST_ISLAND)), EAST, 0.0F));
        for (final String command :
                List.of(
                        "gamerule respawn_radius 0",
                        // film-setting: the light stays the same through the film
                        "gamerule advance_time false",
                        // film-setting: no rain over the captions
                        "gamerule advance_weather false",
                        "gamerule spawn_mobs false",
                        // film-setting: set once, before the player joins
                        "time set noon")) {
            run(server, command);
        }
        island(server, FIRST_ISLAND, "red");
        island(server, SECOND_ISLAND, "yellow");
        island(server, THIRD_ISLAND, "blue");
        island(server, LAST_ISLAND, "lime");
        island(server, LONE_ISLAND, "white");
    }

    /** A grass island with an oak and a stone tower that ends in its own color. */
    private static void island(final MinecraftServer server, final int chunk, final String color) {
        final int west = SectionPos.sectionToBlockCoord(chunk);
        run(server, "forceload add %d 0".formatted(west));
        for (final String command :
                List.of(
                        "fill %d 61 4 %d 61 11 minecraft:stone".formatted(west + 4, west + 11),
                        "fill %d 62 3 %d 63 12 minecraft:dirt".formatted(west + 3, west + 12),
                        "fill %d 64 2 %d 64 13 minecraft:grass_block"
                                .formatted(west + 2, west + 13),
                        "place feature minecraft:oak %d 65 4".formatted(west + 5),
                        "fill %d 65 10 %d 68 11 minecraft:stone_bricks"
                                .formatted(west + 10, west + 11),
                        "fill %d 69 10 %d 69 11 minecraft:%s_wool"
                                .formatted(west + 10, west + 11, color))) {
            run(server, command);
        }
        run(server, "forceload remove %d 0".formatted(west));
    }

    private static void run(final MinecraftServer server, final String command) {
        server.getCommands()
                .performPrefixedCommand(
                        server.createCommandSourceStack()
                                .withPermission(PermissionSet.ALL_PERMISSIONS)
                                .withSuppressedOutput(),
                        command);
    }
}
