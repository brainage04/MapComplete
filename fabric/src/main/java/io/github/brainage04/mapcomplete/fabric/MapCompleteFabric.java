package io.github.brainage04.mapcomplete.fabric;

import io.github.brainage04.mapcomplete.MapComplete;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.resources.Identifier;

public final class MapCompleteFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        final FabricLoader loader = FabricLoader.getInstance();
        MapComplete.initialize(
                loader.getConfigDir(), loader.isModLoaded(MapComplete.DOWNLOADER_ID));
        KeyMappingHelper.registerKeyMapping(MapComplete.RESET);
        KeyMappingHelper.registerKeyMapping(MapComplete.PICK_START);
        KeyMappingHelper.registerKeyMapping(MapComplete.TOGGLE_HUD);
        ClientTickEvents.END_CLIENT_TICK.register(MapComplete::tick);
        HudElementRegistry.addLast(
                Identifier.fromNamespaceAndPath(MapComplete.MOD_ID, "status"),
                MapComplete::renderHud);
        ClientCommandRegistrationCallback.EVENT.register(
                (dispatcher, registryAccess) -> dispatcher.register(MapComplete.command()));
    }
}
