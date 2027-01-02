package io.github.brainage04.mapcomplete.forge;

import io.github.brainage04.mapcomplete.MapComplete;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.CommandSourceStack;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.fml.IExtensionPoint;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;
import net.minecraftforge.fml.loading.FMLPaths;

@Mod(MapComplete.MOD_ID)
public final class MapCompleteForge {
    public MapCompleteForge(final FMLJavaModLoadingContext context) {
        context.registerDisplayTest(IExtensionPoint.DisplayTest.IGNORE_ALL_VERSION);
        if (!FMLEnvironment.dist.isClient()) {
            return;
        }
        MapComplete.initialize(
                FMLPaths.CONFIGDIR.get(), ModList.isLoaded(MapComplete.DOWNLOADER_ID));
        RegisterKeyMappingsEvent.BUS.addListener(MapCompleteForge::registerKeys);
        RegisterClientCommandsEvent.BUS.addListener(MapCompleteForge::registerCommands);
        TickEvent.ClientTickEvent.Post.BUS.addListener(MapCompleteForge::tick);
    }

    private static void registerKeys(final RegisterKeyMappingsEvent event) {
        MapComplete.KEYS.forEach(event::register);
    }

    private static void registerCommands(final RegisterClientCommandsEvent event) {
        event.getDispatcher().register(MapComplete.<CommandSourceStack>command());
    }

    private static void tick(final TickEvent.ClientTickEvent.Post event) {
        MapComplete.tick(Minecraft.getInstance());
    }
}
