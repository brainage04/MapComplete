package io.github.brainage04.mapcomplete.fabric;

import io.github.brainage04.mapcomplete.MapComplete;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.loader.api.FabricLoader;

public final class MapCompleteFabric implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        final FabricLoader loader = FabricLoader.getInstance();
        MapComplete.initialize(
                loader.getConfigDir(), loader.isModLoaded(MapComplete.DOWNLOADER_ID));
        MapComplete.KEYS.forEach(KeyMappingHelper::registerKeyMapping);
        ClientTickEvents.END_CLIENT_TICK.register(MapComplete::tick);
        ClientCommandRegistrationCallback.EVENT.register(
                (dispatcher, registryAccess) -> dispatcher.register(MapComplete.command()));
    }
}
