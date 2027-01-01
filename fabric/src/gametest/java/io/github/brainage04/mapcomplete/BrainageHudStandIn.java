package io.github.brainage04.mapcomplete;

import io.github.brainage04.hudrendererlib.HudRendererLib;
import io.github.brainage04.hudrendererlib.config.core.CoreSettings;
import io.github.brainage04.hudrendererlib.config.core.ElementCorners;
import io.github.brainage04.hudrendererlib.config.core.EnumElementAnchor;
import io.github.brainage04.hudrendererlib.config.core.ICoreSettingsContainer;
import io.github.brainage04.hudrendererlib.hud.core.HudElementEditor;
import io.github.brainage04.hudrendererlib.hud.core.HudRenderer;
import io.github.brainage04.hudrendererlib.hud.core.ICoreHudElement;
import me.shedaniel.autoconfig.AutoConfig;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * An empty box with the name, the place and the size of what BrainageHUD 1.0.0 shows in one of the
 * top corners.
 */
@SuppressWarnings("UnstableApiUsage") // Fabric's GameTest API is marked unstable
final class BrainageHudStandIn implements ICoreHudElement<ICoreSettingsContainer> {
    private static final int[][] WINDOWS = {{854, 480}, {1920, 1080}};
    private static final int SETTLE_TICKS = 5;
    private static final int EDGE = 5;

    /** Leaves no room for the panel in the small window. */
    private static final int TALL = 200;

    private final CoreSettings settings;
    private final int width;
    private int height;

    private BrainageHudStandIn(
            final String name,
            final int x,
            final EnumElementAnchor anchor,
            final int width,
            final int height) {
        this.settings = new CoreSettings(name, true, x, EDGE, anchor);
        this.width = width;
        this.height = height;
    }

    /** The stand-ins stay, so this comes last. */
    static void checkPanel(final ClientGameTestContext context) {
        final BrainageHudStandIn position =
                new BrainageHudStandIn("Position HUD", EDGE, EnumElementAnchor.TOP_LEFT, 89, 144);
        final BrainageHudStandIn keystrokes =
                new BrainageHudStandIn(
                        "Keystrokes HUD", -EDGE, EnumElementAnchor.TOP_RIGHT, 77, 125);
        context.runOnClient(
                _ -> {
                    HudRendererLib.registerHudElement(position);
                    HudRendererLib.registerHudElement(keystrokes);
                    HudElementEditor.populateCoreSettingsElements();
                });
        for (final int[] window : WINDOWS) {
            context.getInput().resizeWindow(window[0], window[1]);
            context.waitTicks(SETTLE_TICKS);
            context.takeScreenshot("mapcomplete-beside-brainagehud-" + window[0]);
            context.runOnClient(
                    _ -> {
                        checkShown();
                        checkApart(position);
                        checkBelow(keystrokes);
                    });
        }
        keystrokes.height = TALL;
        context.getInput().resizeWindow(WINDOWS[0][0], WINDOWS[0][1]);
        context.waitTicks(SETTLE_TICKS);
        context.runOnClient(
                _ -> {
                    checkShown();
                    if (isShown(corners(keystrokes.settings))) {
                        throw new AssertionError("The window has room for both elements");
                    }
                });
    }

    private static CoreSettings panelSettings() {
        return AutoConfig.getConfigHolder(PanelConfig.class).getConfig().panel.coreSettings;
    }

    private static ElementCorners panel() {
        return corners(panelSettings());
    }

    private static boolean isShown(final ElementCorners box) {
        return box.right > box.left && box.bottom > box.top;
    }

    private static ElementCorners corners(final CoreSettings settings) {
        return HudElementEditor.CORE_SETTINGS_ELEMENTS.get(settings.elementId).corners;
    }

    private static void checkShown() {
        final ElementCorners panel = panel();
        if (!isShown(panel)
                || panel.left < 0
                || panel.top < 0
                || panel.right > HudRenderer.getScaledWidth()
                || panel.bottom > HudRenderer.getScaledHeight()) {
            throw new AssertionError("The panel is not on the screen: " + text(panel));
        }
    }

    private static void checkApart(final BrainageHudStandIn element) {
        final ElementCorners panel = panel();
        final ElementCorners other = corners(element.settings);
        if (!isShown(other)) {
            throw new AssertionError(element.settings.elementName + " is not shown");
        }
        if (panel.left < other.right
                && other.left < panel.right
                && panel.top < other.bottom
                && other.top < panel.bottom) {
            throw new AssertionError(
                    "The panel %s covers the %s %s"
                            .formatted(text(panel), element.settings.elementName, text(other)));
        }
    }

    private static void checkBelow(final BrainageHudStandIn element) {
        final ElementCorners other = corners(element.settings);
        if (!HudRenderer.areStacked(element.settings, panelSettings())
                || panel().top != other.bottom) {
            throw new AssertionError(
                    "The panel %s is not below the %s %s"
                            .formatted(text(panel()), element.settings.elementName, text(other)));
        }
    }

    private static String text(final ElementCorners box) {
        return "[%d,%d to %d,%d]".formatted(box.left, box.top, box.right, box.bottom);
    }

    @Override
    public void render(final GuiGraphicsExtractor graphics, final DeltaTracker deltaTracker) {
        HudRenderer.renderBackdrop(
                graphics, HudRenderer.place(this.settings, this.width, this.height), this.settings);
    }

    @Override
    public boolean keepsOwnWidth() {
        return true;
    }

    @Override
    public ICoreSettingsContainer getElementConfig() {
        return new ICoreSettingsContainer() {
            @Override
            public CoreSettings getCoreSettings() {
                return BrainageHudStandIn.this.settings;
            }

            @Override
            public void setCoreSettings(final CoreSettings coreSettings) {
                throw new UnsupportedOperationException("The stand-in keeps its settings");
            }
        };
    }
}
