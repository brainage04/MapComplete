package io.github.brainage04.mapcomplete.neoforge;

import io.github.brainage04.mapcomplete.MapComplete;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.resources.Identifier;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientCommandsEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = MapComplete.MOD_ID, dist = Dist.CLIENT)
public final class MapCompleteNeoForge {
    public MapCompleteNeoForge(final IEventBus modBus) {
        MapComplete.initialize(
                FMLPaths.CONFIGDIR.get(), ModList.get().isLoaded(MapComplete.DOWNLOADER_ID));
        modBus.addListener(MapCompleteNeoForge::registerKeys);
        modBus.addListener(MapCompleteNeoForge::registerLayers);
        NeoForge.EVENT_BUS.addListener(MapCompleteNeoForge::registerCommands);
        NeoForge.EVENT_BUS.addListener(MapCompleteNeoForge::tick);
    }

    private static void registerKeys(final RegisterKeyMappingsEvent event) {
        event.register(MapComplete.RESET);
        event.register(MapComplete.PICK_START);
        event.register(MapComplete.TOGGLE_HUD);
    }

    private static void registerLayers(final RegisterGuiLayersEvent event) {
        event.registerAboveAll(
                Identifier.fromNamespaceAndPath(MapComplete.MOD_ID, "status"),
                MapComplete::renderHud);
    }

    private static void registerCommands(final RegisterClientCommandsEvent event) {
        event.getDispatcher().register(MapComplete.<CommandSourceStack>command());
    }

    private static void tick(final ClientTickEvent.Post event) {
        MapComplete.tick(Minecraft.getInstance());
    }
}
