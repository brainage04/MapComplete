package io.github.brainage04.mapcomplete;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.brainage04.mapcomplete.core.Completion;
import io.github.brainage04.minecraftmodconventions.ClientGameTestCommands;
import io.github.brainage04.minecraftmodconventions.ClientGameTestScenes;
import io.github.brainage04.minecraftmodconventions.GalleryKit;
import io.github.brainage04.minecraftmodconventions.GalleryView;
import io.github.brainage04.minecraftmodconventions.NaturalGallery;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.CameraType;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

/**
 * Takes the three store pictures of MapComplete: an endless world, and the main island of the End,
 * which can be received and captured as a whole.
 */
@SuppressWarnings("UnstableApiUsage") // Fabric marks its client GameTest API experimental
public final class MapCompleteGallery implements FabricClientGameTest {
    // The place is picked for the clearing-frozen-peak-ring world in gallery-worlds.json.
    private static final GalleryView HILLTOP =
            new GalleryView(-10.5D, 120.0D, -290.5D, 131.6F, 12.0F);

    private static final GalleryView ISLAND_SOUTH =
            new GalleryView(-45.5D, 94.0D, 128.5D, -160.5F, 14.0F);
    private static final GalleryView ISLAND_EAST =
            new GalleryView(118.5D, 100.0D, 62.5D, 117.8F, 14.0F);

    private static final int MILESTONE_TIMEOUT_TICKS = 2400;
    private static final int REPLY_TICKS = 5;

    private NaturalGallery gallery;

    @Override
    public void runTest(final ClientGameTestContext context) {
        // film-setting: nothing may attack the viewer
        NaturalGallery.run(context, Difficulty.PEACEFUL, _ -> HILLTOP, this::takePictures);
    }

    private void takePictures(final NaturalGallery session) {
        this.gallery = session;
        final ClientGameTestContext context = session.context();
        if (session.wants("01-what-is-missing")) {
            session.arrive(HILLTOP, kit(), _ -> {});
            context.getInput().pressKey(InputConstants.KEY_RBRACKET);
            context.waitTicks(2 * MapComplete.SCAN_INTERVAL_TICKS + 1);
            ClientGameTestCommands.clearChat(context);
            session.capture("01-what-is-missing");
        }
        final boolean received = session.wants("02-every-chunk-received");
        final boolean captured = session.wants("03-safe-to-save");
        if (received || captured) {
            this.enterTheEnd(ISLAND_SOUTH);
            this.awaitPhase(Completion.EnumPhase.EXPLORED);
            if (received) {
                session.capture("02-every-chunk-received");
            }
        }
        if (captured) {
            this.enterTheEnd(ISLAND_EAST);
            ClientGameTestCommands.clearChat(context);
            ClientGameTestCommands.runCommand(context, "wdl start end_island");
            this.awaitPhase(Completion.EnumPhase.CAPTURED);
            session.capture("03-safe-to-save");
            ClientGameTestCommands.runCommand(context, "wdl stop");
        }
    }

    private void awaitPhase(final Completion.EnumPhase phase) {
        this.gallery
                .context()
                .waitFor(_ -> MapComplete.phase() == phase, MILESTONE_TIMEOUT_TICKS);
        this.gallery.context().waitTicks(REPLY_TICKS);
    }

    /** Hovers beside the main island, as a player who explores a map does. */
    private void enterTheEnd(final GalleryView view) {
        this.gallery.onServer(
                viewer -> {
                    viewer.setGameMode(GameType.SPECTATOR);
                    ClientGameTestScenes.teleport(
                            viewer,
                            viewer.level().getServer().getLevel(Level.END),
                            view.position(),
                            view.yaw(),
                            view.pitch());
                });
        this.gallery.look(view, CameraType.FIRST_PERSON);
        this.gallery.settle();
    }

    private static GalleryKit kit() {
        return GalleryKit.wearing(
                        Items.IRON_HELMET,
                        Items.DIAMOND_CHESTPLATE,
                        Items.IRON_LEGGINGS,
                        Items.DIAMOND_BOOTS)
                .hotbar(
                        new ItemStack(Items.DIAMOND_SWORD),
                        new ItemStack(Items.IRON_AXE),
                        new ItemStack(Items.IRON_SHOVEL),
                        new ItemStack(Items.DIAMOND_PICKAXE),
                        new ItemStack(Items.BREAD, 23),
                        new ItemStack(Items.GOLDEN_APPLE, 3),
                        new ItemStack(Items.LAVA_BUCKET),
                        new ItemStack(Items.COBBLESTONE, 52),
                        new ItemStack(Items.WATER_BUCKET))
                .vitals(18.0F, 17, 14, 0.4F, 0.0F);
    }
}
