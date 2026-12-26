package io.github.brainage04.mapcomplete;

import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.serialization.JsonOps;
import io.github.brainage04.mapcomplete.core.CaptureSnapshot;
import io.github.brainage04.mapcomplete.core.Completion;
import io.github.brainage04.mapcomplete.core.MapScan;
import io.github.brainage04.mapcomplete.mixin.IWdlAccessor;
import io.github.brainage04.minecraftmodconventions.ClientGameTestCommands;
import io.github.brainage04.minecraftmodconventions.ClientGameTestRecorder;
import io.github.brainage04.minecraftmodconventions.ClientGameTestServers;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;
import net.minecraft.client.sounds.SoundEventListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.phys.Vec3;

@SuppressWarnings("UnstableApiUsage")
public final class MapCompleteGameTest implements FabricClientGameTest {
    private static final int GROUND_Y = 64;
    private static final int[][] MAP_ISLANDS = {{0, 0}, {4, 0}, {8, 4}};
    private static final int[] SEPARATE_ISLAND = {14, 4};
    private static final String VOID_WORLD =
            "{\"layers\":[{\"block\":\"minecraft:air\",\"height\":1}],"
                    + "\"biome\":\"minecraft:the_void\",\"features\":false,\"lakes\":false,"
                    + "\"structure_overrides\":[]}";
    private static final String OVERWORLD = "minecraft:overworld";
    private static final int FLIGHT_STEPS = 60;

    @Override
    public void runTest(final ClientGameTestContext context) {
        final Properties properties = ClientGameTestServers.flatServerProperties();
        properties.setProperty("view-distance", "3");
        properties.setProperty("simulation-distance", "3");
        properties.setProperty("gamemode", "creative");
        // The world is created on the client before the server starts, so the server's level-type
        // and generator settings would be ignored: make it a void world here.
        ClientGameTestRecorder.startRecording(context);
        try (TestDedicatedServerContext server =
                context.worldBuilder()
                        .adjustSettings(MapCompleteGameTest::voidWorld)
                        .createServer(properties)) {
            buildIslands(server);
            try {
                ClientGameTestServers.connectToDedicatedServer(
                        context, server, "MapComplete GameTest");
                ClientGameTestServers.assertClientWorldAndPlayerAvailable(context);
                explore(context, server);
                if (FabricLoader.getInstance().isModLoaded("wdl")) {
                    captureWithWdl(context, server);
                } else {
                    checkWithoutDownloader(context, server);
                }
            } finally {
                ClientGameTestServers.disconnectFromDedicatedServer(context);
            }
        } finally {
            ClientGameTestRecorder.stopRecording(context);
        }
    }

    private static void voidWorld(final WorldCreationUiState creator) {
        creator.updateDimensions(
                (registries, dimensions) -> {
                    final FlatLevelGeneratorSettings settings =
                            FlatLevelGeneratorSettings.CODEC
                                    .parse(
                                            registries.createSerializationContext(JsonOps.INSTANCE),
                                            JsonParser.parseString(VOID_WORLD))
                                    .getOrThrow();
                    return dimensions.replaceOverworldGenerator(
                            registries, new FlatLevelSource(settings));
                });
    }

    private static void buildIslands(final TestDedicatedServerContext server) {
        server.runOnServer(
                minecraftServer -> {
                    final ServerLevel level = minecraftServer.overworld();
                    platform(level, 0, 0, 0, 15, 0, 15);
                    for (int i = 1; i < MAP_ISLANDS.length; i++) {
                        platform(level, MAP_ISLANDS[i][0], MAP_ISLANDS[i][1], 2, 6, 2, 6);
                    }
                    platform(level, SEPARATE_ISLAND[0], SEPARATE_ISLAND[1], 2, 6, 2, 6);
                    minecraftServer
                            .getGameRules()
                            .set(GameRules.RESPAWN_RADIUS, 0, minecraftServer);
                    minecraftServer.setDefaultGameType(GameType.CREATIVE);
                    minecraftServer.setRespawnData(
                            LevelData.RespawnData.of(
                                    Level.OVERWORLD, new BlockPos(8, GROUND_Y + 1, 8), 0.0F, 0.0F));
                });
    }

    private static void platform(
            final ServerLevel level,
            final int chunkX,
            final int chunkZ,
            final int minX,
            final int maxX,
            final int minZ,
            final int maxZ) {
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                level.setBlock(
                        new BlockPos(chunkX * 16 + x, GROUND_Y, chunkZ * 16 + z),
                        Blocks.STONE.defaultBlockState(),
                        3);
            }
        }
    }

    private static void explore(
            final ClientGameTestContext context, final TestDedicatedServerContext server) {
        waitUntil(
                context,
                client -> !MapComplete.startPending() && !MapComplete.scan().mapChunks().isEmpty(),
                600,
                () -> "tracking did not start: " + describe(context));
        check(MapComplete.start() == ChunkPos.pack(0, 0), "the map starts at the spawn chunk");
        check(
                MapComplete.phase() == Completion.EnumPhase.SEARCHING,
                "the first view is not the whole map: " + describe(context));
        checkDirection(context);
        server.runOnServer(
                minecraftServer -> {
                    final ServerPlayer player = player(minecraftServer);
                    player.setGameMode(GameType.CREATIVE);
                    player.getAbilities().flying = true;
                    player.onUpdateAbilities();
                });
        for (int step = 0; step < FLIGHT_STEPS; step++) {
            if (phase(context) == Completion.EnumPhase.EXPLORED) {
                break;
            }
            MapComplete.LOGGER.info("GameTest exploring, step {}: {}", step, describe(context));
            final Optional<ChunkPos> target = nearest(context, () -> MapComplete.scan().frontier());
            if (target.isEmpty()) {
                context.waitTicks(MapComplete.SCAN_INTERVAL_TICKS + 1);
            } else {
                flyTo(context, server, target.get());
            }
        }
        context.waitTicks(MapComplete.SCAN_INTERVAL_TICKS + 1);
        if (phase(context) != Completion.EnumPhase.EXPLORED) {
            context.takeScreenshot("mapcomplete-not-explored");
            throw new AssertionError("not explored: " + describe(context));
        }
        check(
                MapComplete.scan().mapChunks().equals(mapChunks()),
                "map chunks " + describe(context));
        check(MapComplete.scan().neverArrived().isEmpty(), "every chunk arrived");
    }

    /** The player looks south, so what lies in the south is straight ahead. */
    private static void checkDirection(final ClientGameTestContext context) {
        final Map<String, String> arrows =
                Map.of(
                        "S", "↑", "SW", "↗", "W", "→", "NW", "↘", "N", "↓", "NE", "↙", "E", "←",
                        "SE", "↖");
        context.runOnClient(client -> client.player.setYRot(0.0F));
        final String line =
                hudText(context).stream()
                        .filter(text -> text.startsWith("Nearest unknown: "))
                        .findFirst()
                        .orElseThrow();
        final Matcher parts =
                Pattern.compile(".*: (.) .* ([NESW]+) \\(chunk (-?\\d+), (-?\\d+)\\)")
                        .matcher(line);
        check(parts.matches(), "the panel names the nearest unknown chunk: " + line);
        final ChunkPos chunk =
                new ChunkPos(Integer.parseInt(parts.group(3)), Integer.parseInt(parts.group(4)));
        final Vec3 way =
                context.computeOnClient(
                        client ->
                                Vec3.atBottomCenterOf(chunk.getMiddleBlockPosition(0))
                                        .subtract(client.player.position())
                                        .horizontal()
                                        .normalize());
        final double diagonal = Math.sin(Math.PI / 8.0);
        final String compass =
                (way.z < -diagonal ? "N" : way.z > diagonal ? "S" : "")
                        + (way.x < -diagonal ? "W" : way.x > diagonal ? "E" : "");
        check(
                parts.group(2).equals(compass) && parts.group(1).equals(arrows.get(compass)),
                "the arrow points to the chunk in the " + compass + ": " + line);
    }

    private static void checkWithoutDownloader(
            final ClientGameTestContext context, final TestDedicatedServerContext server) {
        check(
                MapComplete.captureSnapshot().kind() == CaptureSnapshot.EnumKind.ABSENT,
                "no world downloader in this run");
        final String announcement = MapComplete.lastAnnouncement();
        check(
                announcement.equals(
                        "Map explored: all 3 map chunks received. WDL capture not confirmed, save"
                                + " and check."),
                "explored announcement: " + announcement);
        final List<String> hud = hudText(context);
        check(
                hud.getFirst().equals("MapComplete: explored, WDL capture not confirmed"),
                "HUD title: " + hud);
        check(
                hud.contains("WDL: not installed, capture cannot be confirmed"),
                "HUD WDL line: " + hud);
        context.takeScreenshot("mapcomplete-explored");
        typeCommand(context, "mapcomplete config hud disable");
        check(hudText(context).isEmpty(), "the hud command hides the panel");
        typeCommand(context, "mapcomplete config hud toggle");
        check(hudText(context).equals(hud), "the hud command shows the panel again");

        flyTo(context, server, new ChunkPos(SEPARATE_ISLAND[0] - 2, SEPARATE_ISLAND[1]));
        waitUntil(
                context,
                client ->
                        client.level
                                        .getChunkSource()
                                        .getChunk(
                                                SEPARATE_ISLAND[0],
                                                SEPARATE_ISLAND[1],
                                                ChunkStatus.FULL,
                                                false)
                                != null,
                200,
                () -> "separate island not received: " + describe(context));
        context.waitTicks(2 * MapComplete.SCAN_INTERVAL_TICKS + 1);
        check(MapComplete.phase() == Completion.EnumPhase.EXPLORED, "still explored");
        check(
                MapComplete.scan().mapChunks().equals(mapChunks()),
                "separate island stays out " + describe(context));

        typeCommand(context, "mapcomplete start 4 0");
        context.waitTicks(2 * MapComplete.SCAN_INTERVAL_TICKS + 1);
        check(
                MapComplete.scan().mapChunks().equals(mapChunks()),
                "another start keeps the chunks received so far " + describe(context));
        typeCommand(context, "mapcomplete start 0 0");

        final List<Identifier> sounds = new CopyOnWriteArrayList<>();
        final SoundEventListener listener =
                (sound, event, range) -> sounds.add(sound.getIdentifier());
        context.runOnClient(client -> client.getSoundManager().addListener(listener));
        typeCommand(context, "mapcomplete config gap 1");
        waitUntil(context, client -> MapComplete.gap() == 1, 100, () -> "gap 1 not set");
        context.waitTicks(2 * MapComplete.SCAN_INTERVAL_TICKS + 1);
        check(
                MapComplete.scan().mapChunks().equals(chunks(0, 0)),
                "gap 1 map " + describe(context));
        check(MapComplete.phase() == Completion.EnumPhase.EXPLORED, "gap 1 map is explored");
        final Identifier milestone = SoundEvents.NOTE_BLOCK_BASS.value().location();
        check(sounds.contains(milestone), "the explored milestone has a sound: " + sounds);
        typeCommand(context, "mapcomplete config sounds disable");
        ClientGameTestCommands.clearChat(context);
        sounds.clear();
        typeCommand(context, "mapcomplete config gap 3");
        waitUntil(context, client -> MapComplete.gap() == 3, 100, () -> "gap 3 not set");
        context.waitTicks(2 * MapComplete.SCAN_INTERVAL_TICKS + 1);
        check(MapComplete.scan().mapChunks().equals(mapChunks()), "gap 3 map " + describe(context));
        ClientGameTestCommands.awaitChat(context, "Map explored: all 3 map chunks received.");
        check(!sounds.contains(milestone), "a milestone sound played while sounds are off");
        context.runOnClient(client -> client.getSoundManager().removeListener(listener));
        checkConfigFile(context);

        flyTo(context, server, new ChunkPos(MAP_ISLANDS[2][0], MAP_ISLANDS[2][1]));
        context.getInput().pressKey(InputConstants.KEY_RBRACKET);
        context.waitTicks(2 * MapComplete.SCAN_INTERVAL_TICKS + 1);
        check(
                MapComplete.start() == ChunkPos.pack(MAP_ISLANDS[2][0], MAP_ISLANDS[2][1]),
                "reset starts at the player's chunk");
        check(
                MapComplete.phase() == Completion.EnumPhase.SEARCHING,
                "reset forgets the far chunks");
        check(MapComplete.lastAnnouncement().isEmpty(), "reset clears the announcement");

        typeCommand(context, "mapcomplete start 0 0");
        waitUntil(
                context,
                client -> MapComplete.start() == ChunkPos.pack(0, 0),
                100,
                () -> "start command");

        // The island is out of view here, but chunks within the gap of it are in view.
        final ChunkPos arrival = new ChunkPos(MAP_ISLANDS[2][0] + 7, MAP_ISLANDS[2][1]);
        final long nextToTheIsland =
                ChunkPos.pack(MAP_ISLANDS[2][0] + MapComplete.gap() + 1, MAP_ISLANDS[2][1]);
        server.runOnServer(
                minecraftServer ->
                        player(minecraftServer)
                                .teleportTo(
                                        minecraftServer.getLevel(Level.NETHER),
                                        arrival.getMiddleBlockX(),
                                        GROUND_Y,
                                        arrival.getMiddleBlockZ(),
                                        Set.of(),
                                        0.0F,
                                        0.0F,
                                        true));
        waitUntil(
                context,
                client ->
                        client.level.dimension() == Level.NETHER
                                && !MapComplete.startPending()
                                && MapComplete.scan().mapChunks().contains(nextToTheIsland),
                600,
                () -> "tracking did not start in the Nether: " + describe(context));
        check(
                !MapComplete.scan()
                        .mapChunks()
                        .contains(ChunkPos.pack(MAP_ISLANDS[2][0], MAP_ISLANDS[2][1])),
                "chunks of the Overworld stay out of the Nether's map " + describe(context));
    }

    private static void captureWithWdl(
            final ClientGameTestContext context, final TestDedicatedServerContext server) {
        check(
                MapComplete.captureSnapshot().kind() == CaptureSnapshot.EnumKind.IDLE,
                "WDL is read and idle: " + describe(context));
        final String explored = MapComplete.lastAnnouncement();
        check(
                explored.equals(
                        "Map explored: all 3 map chunks received. WDL capture not confirmed: no"
                                + " WDL download is running."),
                "explored announcement: " + explored);
        final List<String> idleHud = hudText(context);
        check(
                idleHud.getFirst()
                        .equals(
                                "MapComplete: explored, WDL capture not confirmed (no download running)"),
                "HUD title: " + idleHud);
        check(
                idleHud.contains("WDL: not downloading (0/3 map chunks captured)"),
                "HUD WDL line: " + idleHud);
        context.takeScreenshot("mapcomplete-wdl-not-downloading");

        flyTo(context, server, new ChunkPos(0, 0));
        final String download = "mapcomplete-gametest-" + System.currentTimeMillis();
        typeCommand(context, "wdl start " + download);
        waitUntil(
                context,
                client ->
                        MapComplete.captureSnapshot().kind() == CaptureSnapshot.EnumKind.RECORDING,
                200,
                () -> "WDL download did not start: " + describe(context));
        context.waitTicks(2 * MapComplete.SCAN_INTERVAL_TICKS + 1);
        final long farIsland = ChunkPos.pack(MAP_ISLANDS[2][0], MAP_ISLANDS[2][1]);
        check(
                MapComplete.phase() == Completion.EnumPhase.EXPLORED,
                "not captured yet: " + describe(context));
        check(
                MapComplete.uncaptured().contains(farIsland),
                "far island uncaptured: " + describe(context));
        check(!wdlIndex(context).contains(farIsland), "WDL's own index lacks the far island");
        final List<String> waitingHud = hudText(context);
        check(
                waitingHud.getFirst().equals("MapComplete: explored, waiting for WDL"),
                "HUD title: " + waitingHud);
        check(
                waitingHud.stream().anyMatch(line -> line.startsWith("Nearest uncaptured: ")),
                "HUD points at the uncaptured chunks: " + waitingHud);
        context.takeScreenshot("mapcomplete-wdl-waiting");

        for (int step = 0; step < FLIGHT_STEPS; step++) {
            if (phase(context) == Completion.EnumPhase.CAPTURED) {
                break;
            }
            MapComplete.LOGGER.info("GameTest capturing, step {}: {}", step, describe(context));
            final Optional<ChunkPos> target = nearest(context, MapComplete::uncaptured);
            if (target.isPresent()) {
                flyTo(context, server, target.get());
            } else {
                context.waitTicks(MapComplete.SCAN_INTERVAL_TICKS + 1);
            }
        }
        if (phase(context) != Completion.EnumPhase.CAPTURED) {
            context.takeScreenshot("mapcomplete-wdl-not-captured");
            throw new AssertionError("not captured: " + describe(context));
        }
        final LongSet index = wdlIndex(context);
        for (long chunk : mapChunks()) {
            check(index.contains(chunk), "WDL's own index holds map chunk " + chunkText(chunk));
        }
        final String captured = MapComplete.lastAnnouncement();
        check(
                captured.equals("All 3 map chunks captured by WDL: safe to save."),
                "captured announcement: " + captured);
        final List<String> capturedHud = hudText(context);
        check(
                capturedHud.getFirst().equals("MapComplete: captured by WDL, safe to save"),
                "HUD title: " + capturedHud);
        check(capturedHud.contains("WDL: 3/3 map chunks captured"), "HUD WDL line: " + capturedHud);
        context.takeScreenshot("mapcomplete-wdl-captured");

        typeCommand(context, "wdl stop");
        waitUntil(
                context,
                client -> MapComplete.captureSnapshot().kind() == CaptureSnapshot.EnumKind.IDLE,
                2400,
                () -> "WDL did not finish saving: " + describe(context));
        final Path saves =
                context.computeOnClient(client -> client.gameDirectory.toPath().resolve("saves"));
        final Path world = savedWorld(saves, download);
        // 26.2 and later keep the overworld under dimensions/; older layouts use region/ at the
        // root.
        Path region = world.resolve("dimensions/minecraft/overworld/region");
        if (!Files.isDirectory(region)) {
            region = world.resolve("region");
        }
        MapComplete.LOGGER.info("GameTest: WDL saved the download to {}", region);
        for (long chunk : mapChunks()) {
            check(
                    regionHasChunk(region, chunk),
                    "saved region files hold map chunk " + chunkText(chunk) + " in " + region);
        }
    }

    private static Path savedWorld(final Path saves, final String download) {
        try (Stream<Path> folders = Files.list(saves)) {
            return folders.filter(folder -> folder.getFileName().toString().startsWith(download))
                    .filter(Files::isDirectory)
                    .findFirst()
                    .orElseThrow(
                            () ->
                                    new AssertionError(
                                            "no saved world " + download + " in " + saves));
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static boolean regionHasChunk(final Path region, final long chunk) {
        final Path file =
                region.resolve(
                        "r."
                                + ChunkPos.getRegionX(chunk)
                                + "."
                                + ChunkPos.getRegionZ(chunk)
                                + ".mca");
        if (!Files.isRegularFile(file)) {
            return false;
        }
        try (FileChannel channel = FileChannel.open(file)) {
            final ByteBuffer entry = ByteBuffer.allocate(Integer.BYTES);
            channel.read(
                    entry,
                    (long) Integer.BYTES
                            * ((ChunkPos.getX(chunk) & ChunkPos.REGION_MAX_INDEX)
                                    + (ChunkPos.getZ(chunk) & ChunkPos.REGION_MAX_INDEX)
                                            * ChunkPos.REGION_SIZE));
            entry.flip();
            final int location = entry.getInt();
            return (location >>> 8) != 0 && (location & 0xFF) != 0;
        } catch (IOException e) {
            throw new AssertionError(e);
        }
    }

    private static LongSet wdlIndex(final ClientGameTestContext context) {
        return context.computeOnClient(
                client ->
                        new LongOpenHashSet(
                                IWdlAccessor.mapcomplete$controller()
                                        .savedChunks()
                                        .snapshot(OVERWORLD)));
    }

    private static void flyTo(
            final ClientGameTestContext context,
            final TestDedicatedServerContext server,
            final ChunkPos chunk) {
        server.runOnServer(
                minecraftServer -> {
                    final ServerPlayer player = player(minecraftServer);
                    player.teleportTo(
                            minecraftServer.overworld(),
                            chunk.x() * 16 + 8.5,
                            GROUND_Y + 8,
                            chunk.z() * 16 + 8.5,
                            Set.of(),
                            player.getYRot(),
                            player.getXRot(),
                            true);
                });
        waitUntil(
                context,
                client ->
                        client.player.chunkPosition().equals(chunk)
                                && client.level
                                                .getChunkSource()
                                                .getChunk(
                                                        chunk.x(),
                                                        chunk.z(),
                                                        ChunkStatus.FULL,
                                                        false)
                                        != null,
                200,
                () -> "client did not arrive in chunk " + chunk + ": " + describe(context));
        context.waitTicks(2 * MapComplete.SCAN_INTERVAL_TICKS + 1);
    }

    private static Optional<ChunkPos> nearest(
            final ClientGameTestContext context, final Supplier<LongSet> chunks) {
        return context.computeOnClient(
                client -> {
                    final ChunkPos here = client.player.chunkPosition();
                    return MapScan.nearest(chunks.get(), here.x(), here.z()).stream()
                            .mapToObj(key -> new ChunkPos(ChunkPos.getX(key), ChunkPos.getZ(key)))
                            .findFirst();
                });
    }

    private static Completion.EnumPhase phase(final ClientGameTestContext context) {
        return context.computeOnClient(client -> MapComplete.phase());
    }

    private static void waitUntil(
            final ClientGameTestContext context,
            final Predicate<Minecraft> condition,
            final int ticks,
            final Supplier<String> failure) {
        for (int tick = 0; tick < ticks; tick++) {
            if (context.computeOnClient(condition::test)) {
                return;
            }
            context.waitTick();
        }
        if (context.computeOnClient(condition::test)) {
            return;
        }
        throw new AssertionError(failure.get());
    }

    private static ServerPlayer player(final MinecraftServer minecraftServer) {
        return minecraftServer.getPlayerList().getPlayers().getFirst();
    }

    private static void checkConfigFile(final ClientGameTestContext context) {
        final Path file =
                FabricLoader.getInstance().getConfigDir().resolve(MapComplete.MOD_ID + ".json");
        try {
            typeCommand(context, "mapcomplete config never_arrived_seconds 5");
            final String saved = Files.readString(file);
            check(saved.contains("\"never_arrived_seconds\": 5"), "saved settings: " + saved);

            for (final String broken :
                    List.of(
                            "",
                            "{",
                            "{\"gap\": 17}",
                            "{\"gap\": \"wide\"}",
                            "{\"gap\": 1.0000000000000001}",
                            "{\"gap\": 4294967297}",
                            "{\"gap\": 1e10000}",
                            "{\"gap\": -1}",
                            "{\"hud\": \"typo\"}",
                            "{\"hud\": null}",
                            "{gap: 1}",
                            "{\"gap\": 1, \"gab\": 2}")) {
                Files.writeString(file, broken);
                typeCommand(context, "mapcomplete config reload");
                ClientGameTestCommands.awaitChat(context, "could not be read, so nothing changed");
                ClientGameTestCommands.clearChat(context);
                check(MapComplete.gap() == 3, "a broken file changed the gap: " + broken);
                typeCommand(context, "mapcomplete config sounds disable");
                ClientGameTestCommands.awaitChat(context, "This lasts until you close the game");
                ClientGameTestCommands.clearChat(context);
                context.getInput().pressKey(InputConstants.KEY_BACKSLASH);
                context.waitTicks(2);
                check(hudText(context).isEmpty(), "the key hides the panel with a broken file");
                context.getInput().pressKey(InputConstants.KEY_BACKSLASH);
                context.waitTicks(2);
                check(!hudText(context).isEmpty(), "the key shows the panel again");
                check(Files.readString(file).equals(broken), "a broken file was overwritten");
            }

            Files.writeString(file, "{\"gap\": 4}");
            typeCommand(context, "mapcomplete config reload");
            ClientGameTestCommands.awaitChat(context, "never_arrived_seconds: 8");
            check(MapComplete.gap() == 4, "reload reads the gap");

            Files.delete(file);
            typeCommand(context, "mapcomplete config reload");
            ClientGameTestCommands.awaitChat(context, "gap: 3");
            check(Files.exists(file), "reload writes a missing file");
        } catch (IOException exception) {
            throw new AssertionError(exception);
        }
        context.waitTicks(2 * MapComplete.SCAN_INTERVAL_TICKS + 1);
    }

    private static void typeCommand(final ClientGameTestContext context, final String command) {
        context.setScreen(() -> new ChatScreen("", false));
        context.getInput().typeChars("/" + command);
        context.getInput().pressKey(InputConstants.KEY_RETURN);
        context.waitTicks(2);
    }

    private static List<String> hudText(final ClientGameTestContext context) {
        context.waitTick(); // the panel is renewed once per tick
        return context.computeOnClient(
                (Minecraft client) ->
                        MapComplete.hud().stream()
                                .map(Component::getString)
                                .collect(Collectors.toList()));
    }

    private static LongSet mapChunks() {
        final LongOpenHashSet set = new LongOpenHashSet();
        for (int[] island : MAP_ISLANDS) {
            set.add(ChunkPos.pack(island[0], island[1]));
        }
        return set;
    }

    private static LongSet chunks(final int x, final int z) {
        final LongOpenHashSet set = new LongOpenHashSet();
        set.add(ChunkPos.pack(x, z));
        return set;
    }

    private static String chunkText(final long chunk) {
        return "(" + ChunkPos.getX(chunk) + ", " + ChunkPos.getZ(chunk) + ")";
    }

    private static String describe(final ClientGameTestContext context) {
        return context.computeOnClient(
                client -> {
                    final MapScan scan = MapComplete.scan();
                    final StringBuilder text = new StringBuilder();
                    text.append("player chunk ")
                            .append(client.player == null ? "none" : client.player.chunkPosition())
                            .append(", phase ")
                            .append(MapComplete.phase())
                            .append(", capture ")
                            .append(MapComplete.captureSnapshot().kind())
                            .append(", map [");
                    for (long chunk : scan.mapChunks()) {
                        text.append(chunkText(chunk));
                    }
                    text.append("], frontier ").append(scan.frontier().size()).append(" [");
                    scan.frontier()
                            .longStream()
                            .limit(8)
                            .forEach(chunk -> text.append(chunkText(chunk)));
                    text.append("], never arrived ")
                            .append(scan.neverArrived().size())
                            .append(", uncaptured ")
                            .append(MapComplete.uncaptured().size())
                            .append(", HUD ")
                            .append(
                                    MapComplete.hud().stream()
                                            .map(Component::getString)
                                            .collect(Collectors.toList()));
                    return text.toString();
                });
    }

    private static void check(final boolean condition, final String description) {
        if (!condition) {
            throw new AssertionError(description);
        }
    }
}
