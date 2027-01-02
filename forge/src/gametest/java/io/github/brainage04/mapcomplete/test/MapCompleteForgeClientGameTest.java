package io.github.brainage04.mapcomplete.test;

import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.brainage04.mapcomplete.MapComplete;
import io.github.brainage04.mapcomplete.core.CaptureSnapshot;
import io.github.brainage04.mapcomplete.core.Completion;
import io.github.brainage04.mapcomplete.core.MapScan;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.Supplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.FlatLevelSource;
import net.minecraft.world.level.levelgen.WorldDimensions;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.flat.FlatLevelGeneratorSettings;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelData;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.listener.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(
        modid = MapComplete.MOD_ID,
        value = Dist.CLIENT,
        bus = Mod.EventBusSubscriber.Bus.FORGE)
public final class MapCompleteForgeClientGameTest {
    private static final AtomicLong TICKS = new AtomicLong();
    private static final int GROUND_Y = 64;
    private static final int[][] MAP_ISLANDS = {{0, 0}, {4, 0}, {8, 4}};
    private static final int[] SEPARATE_ISLAND = {14, 4};
    private static final int FLIGHT_STEPS = 60;
    private static final String VOID_WORLD =
            "{\"layers\":[{\"block\":\"minecraft:air\",\"height\":1}],"
                    + "\"biome\":\"minecraft:the_void\",\"features\":false,\"lakes\":false,"
                    + "\"structure_overrides\":[]}";
    private static boolean worldRequested;
    private static boolean started;

    private MapCompleteForgeClientGameTest() {}

    @SubscribeEvent
    public static void tick(final TickEvent.ClientTickEvent.Post event) {
        if (!Boolean.getBoolean("minecraftmodconventions.forgeClientGameTest")) {
            return;
        }
        TICKS.incrementAndGet();
        final Minecraft client = Minecraft.getInstance();
        try {
            if (!worldRequested && client.gui.screen() != null) {
                worldRequested = true;
                final LevelSettings settings =
                        new LevelSettings(
                                "MapComplete GameTest",
                                GameType.CREATIVE,
                                new LevelSettings.DifficultySettings(
                                        Difficulty.PEACEFUL, false, false),
                                true,
                                WorldDataConfiguration.DEFAULT);
                client.createWorldOpenFlows()
                        .createFreshLevel(
                                "mapcomplete-client-gametest",
                                settings,
                                new WorldOptions(0L, false, false),
                                MapCompleteForgeClientGameTest::voidDimensions,
                                client.gui.screen());
            }
            if (!started
                    && client.player != null
                    && client.level != null
                    && client.gui.screen() == null) {
                started = true;
                Thread.ofVirtual().name("mapcomplete-client-gametest").start(() -> run(client));
            }
        } catch (Throwable failure) {
            fail(failure);
        }
    }

    private static WorldDimensions voidDimensions(final HolderLookup.Provider registries) {
        final WorldDimensions dimensions =
                registries
                        .lookupOrThrow(Registries.WORLD_PRESET)
                        .getOrThrow(WorldPresets.FLAT)
                        .value()
                        .createWorldDimensions();
        final FlatLevelGeneratorSettings settings =
                FlatLevelGeneratorSettings.CODEC
                        .parse(
                                registries.createSerializationContext(JsonOps.INSTANCE),
                                JsonParser.parseString(VOID_WORLD))
                        .getOrThrow();
        return dimensions.replaceOverworldGenerator(registries, new FlatLevelSource(settings));
    }

    private static void run(final Minecraft client) {
        try {
            final MinecraftServer server = client.getSingleplayerServer();
            runOnServer(server, MapCompleteForgeClientGameTest::buildIslands);
            flyTo(client, server, new ChunkPos(0, 0));
            onClient(client, () -> client.player.connection.sendCommand("mapcomplete reset"));
            waitUntil(
                    client,
                    c -> !MapComplete.startPending() && !MapComplete.scan().mapChunks().isEmpty(),
                    200,
                    () -> "tracking did not start: " + describe(client));
            check(MapComplete.start() == ChunkPos.pack(0, 0), "map starts at spawn chunk");
            check(
                    MapComplete.phase() == Completion.EnumPhase.SEARCHING,
                    "first view is not the whole map: " + describe(client));

            for (int step = 0; step < FLIGHT_STEPS; step++) {
                if (computeOnClient(client, c -> MapComplete.phase())
                        == Completion.EnumPhase.EXPLORED) {
                    break;
                }
                final Optional<ChunkPos> target =
                        computeOnClient(
                                client,
                                c -> {
                                    final ChunkPos here = c.player.chunkPosition();
                                    return MapScan.nearest(
                                                    MapComplete.scan().frontier(),
                                                    here.x(),
                                                    here.z())
                                            .stream()
                                            .mapToObj(
                                                    key ->
                                                            new ChunkPos(
                                                                    ChunkPos.getX(key),
                                                                    ChunkPos.getZ(key)))
                                            .findFirst();
                                });
                if (target.isEmpty()) {
                    waitTicks(MapComplete.SCAN_INTERVAL_TICKS + 1);
                } else {
                    flyTo(client, server, target.get());
                }
            }
            waitTicks(MapComplete.SCAN_INTERVAL_TICKS + 1);
            check(
                    MapComplete.phase() == Completion.EnumPhase.EXPLORED,
                    "map not explored: " + describe(client));
            check(
                    MapComplete.scan().mapChunks().equals(mapChunks()),
                    "map chunks mismatch: " + describe(client));
            check(MapComplete.scan().neverArrived().isEmpty(), "every chunk arrived");
            check(
                    MapComplete.captureSnapshot().kind() == CaptureSnapshot.EnumKind.ABSENT,
                    "no world downloader in this run");

            final List<String> hud = hudText(client);
            check(
                    !hud.isEmpty()
                            && hud.getFirst()
                                    .equals("MapComplete: explored, WDL capture not confirmed"),
                    "HUD title mismatch: " + hud);

            // Toggle HUD via client command.
            onClient(
                    client,
                    () -> client.player.connection.sendCommand("mapcomplete config hud disable"));
            waitTicks(4);
            check(hudText(client).isEmpty(), "hud disable command must hide panel");
            onClient(
                    client,
                    () -> client.player.connection.sendCommand("mapcomplete config hud toggle"));
            waitTicks(4);
            check(hudText(client).equals(hud), "hud toggle command must restore panel");

            // Open Cloth Config screen via HudRendererLib's /mapcompleteconfig command.
            onClient(client, () -> client.player.connection.sendCommand("mapcompleteconfig"));
            waitTicks(5);
            onClient(
                    client,
                    () -> {
                        check(
                                client.gui.screen() != null
                                        && client.gui
                                                .screen()
                                                .getClass()
                                                .getName()
                                                .startsWith("me.shedaniel.clothconfig2."),
                                "/mapcompleteconfig must open Cloth Config screen: "
                                        + client.gui.screen());
                        client.gui.screen().onClose();
                    });
            waitTicks(3);

            // Gap change & reset keybind.
            onClient(
                    client, () -> client.player.connection.sendCommand("mapcomplete config gap 1"));
            waitUntil(client, c -> MapComplete.gap() == 1, 100, () -> "gap 1 not set");
            waitTicks(2 * MapComplete.SCAN_INTERVAL_TICKS + 1);
            check(
                    MapComplete.scan().mapChunks().size() == 1,
                    "gap 1 must isolate origin chunk: " + describe(client));
            onClient(
                    client, () -> client.player.connection.sendCommand("mapcomplete config gap 3"));
            waitUntil(client, c -> MapComplete.gap() == 3, 100, () -> "gap 3 not set");

            onClient(client, () -> KeyMapping.click(MapComplete.RESET.getDefaultKey()));
            waitTicks(2 * MapComplete.SCAN_INTERVAL_TICKS + 1);
            check(
                    MapComplete.lastAnnouncement().isEmpty(),
                    "reset key must clear last announcement");

            MapComplete.LOGGER.info("FORGE_CLIENT_GAMETEST_PASS");
            client.execute(client::stop);
        } catch (Throwable failure) {
            fail(failure);
        }
    }

    private static void buildIslands(final MinecraftServer server) {
        final ServerLevel level = server.overworld();
        platform(level, 0, 0, 0, 15, 0, 15);
        for (int i = 1; i < MAP_ISLANDS.length; i++) {
            platform(level, MAP_ISLANDS[i][0], MAP_ISLANDS[i][1], 2, 6, 2, 6);
        }
        platform(level, SEPARATE_ISLAND[0], SEPARATE_ISLAND[1], 2, 6, 2, 6);
        server.getGameRules().set(GameRules.RESPAWN_RADIUS, 0, server);
        server.setDefaultGameType(GameType.CREATIVE);
        server.setRespawnData(
                LevelData.RespawnData.of(
                        Level.OVERWORLD, new BlockPos(8, GROUND_Y + 1, 8), 0.0F, 0.0F));
        final ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
        player.setGameMode(GameType.CREATIVE);
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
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

    private static void flyTo(
            final Minecraft client, final MinecraftServer server, final ChunkPos chunk) {
        runOnServer(
                server,
                s -> {
                    final ServerPlayer player = s.getPlayerList().getPlayers().getFirst();
                    player.teleportTo(
                            s.overworld(),
                            chunk.x() * 16 + 8.5,
                            GROUND_Y + 8,
                            chunk.z() * 16 + 8.5,
                            Set.of(),
                            player.getYRot(),
                            player.getXRot(),
                            true);
                });
        waitUntil(
                client,
                c ->
                        c.player.chunkPosition().equals(chunk)
                                && c.level
                                                .getChunkSource()
                                                .getChunk(
                                                        chunk.x(),
                                                        chunk.z(),
                                                        ChunkStatus.FULL,
                                                        false)
                                        != null,
                200,
                () -> "client did not arrive in chunk " + chunk + ": " + describe(client));
        waitTicks(2 * MapComplete.SCAN_INTERVAL_TICKS + 1);
    }

    private static List<String> hudText(final Minecraft client) {
        waitTicks(2);
        return computeOnClient(
                client, c -> MapComplete.hud().stream().map(Component::getString).toList());
    }

    private static LongSet mapChunks() {
        final LongOpenHashSet set = new LongOpenHashSet();
        for (int[] island : MAP_ISLANDS) {
            set.add(ChunkPos.pack(island[0], island[1]));
        }
        return set;
    }

    private static String describe(final Minecraft client) {
        return computeOnClient(
                client,
                c ->
                        "chunk="
                                + (c.player == null ? "none" : c.player.chunkPosition())
                                + ", phase="
                                + MapComplete.phase()
                                + ", map="
                                + MapComplete.scan().mapChunks().size()
                                + ", frontier="
                                + MapComplete.scan().frontier().size());
    }

    private static void waitUntil(
            final Minecraft client,
            final Predicate<Minecraft> condition,
            final int ticks,
            final Supplier<String> failure) {
        for (int tick = 0; tick < ticks; tick++) {
            if (computeOnClient(client, condition::test)) {
                return;
            }
            waitTicks(1);
        }
        if (!computeOnClient(client, condition::test)) {
            throw new AssertionError(failure.get());
        }
    }

    private static void runOnServer(
            final MinecraftServer server, final java.util.function.Consumer<MinecraftServer> task) {
        try {
            server.submit(() -> task.accept(server)).get(30, TimeUnit.SECONDS);
        } catch (Exception failure) {
            throw new AssertionError("Server action failed", failure);
        }
    }

    private static void onClient(final Minecraft client, final Runnable action) {
        try {
            CompletableFuture.runAsync(action, client).get(30, TimeUnit.SECONDS);
        } catch (Exception failure) {
            throw new AssertionError("Client action failed", failure);
        }
    }

    private static <T> T computeOnClient(
            final Minecraft client, final Function<Minecraft, T> action) {
        try {
            return CompletableFuture.supplyAsync(() -> action.apply(client), client)
                    .get(30, TimeUnit.SECONDS);
        } catch (Exception failure) {
            throw new AssertionError("Client query failed", failure);
        }
    }

    private static void waitTicks(final int ticks) {
        final long target = TICKS.get() + ticks;
        final long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(30);
        while (TICKS.get() < target) {
            if (System.nanoTime() >= deadline) {
                throw new AssertionError("Client ticks stalled");
            }
            try {
                Thread.sleep(5);
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Client test interrupted", failure);
            }
        }
    }

    private static void check(final boolean condition, final String description) {
        if (!condition) {
            throw new AssertionError(description);
        }
    }

    private static void fail(final Throwable failure) {
        MapComplete.LOGGER.error("MAPCOMPLETE_FORGE_CLIENT_GAMETEST_FAIL", failure);
        System.exit(1);
    }
}
