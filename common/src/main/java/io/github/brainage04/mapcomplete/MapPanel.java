package io.github.brainage04.mapcomplete;

import io.github.brainage04.hudrendererlib.HudRendererLib;
import io.github.brainage04.hudrendererlib.hud.core.IBasicCoreHudElement;
import io.github.brainage04.hudrendererlib.util.TextList;
import me.shedaniel.autoconfig.AutoConfig;
import me.shedaniel.autoconfig.serializer.GsonConfigSerializer;

/** The panel on screen. HudRendererLib draws it and lets the player move it. */
final class MapPanel implements IBasicCoreHudElement<PanelConfig.Panel> {
    // A constant in a config class would become a setting.
    static final int EDGE_DISTANCE = 5;

    /** Longer lines go on in the next row, clear of WDL's display at the top. */
    static final int LINE_WIDTH = 176;

    /** BrainageHUD fills the top-left corner, and has room for the panel below this element. */
    static final String BRAINAGEHUD_ELEMENT = "Keystrokes HUD";

    /** Below the default of 0, so that the panel stays when its stack has too little room. */
    private static final int LEAVE_OUT_LAST = -1;

    static void register() {
        HudRendererLib.register(PanelConfig.class, GsonConfigSerializer::new);
        HudRendererLib.registerConfigCommand(PanelConfig.class, MapComplete.MOD_ID);
        HudRendererLib.registerHudElement(new MapPanel());
    }

    static boolean isShown() {
        return settings().coreSettings.enabled;
    }

    static void show(final boolean shown) {
        settings().coreSettings.enabled = shown;
        AutoConfig.getConfigHolder(PanelConfig.class).save();
    }

    private static PanelConfig.Panel settings() {
        return AutoConfig.getConfigHolder(PanelConfig.class).getConfig().panel;
    }

    @Override
    public TextList getLines() {
        return MapComplete.hud();
    }

    @Override
    public int leaveOutOrder() {
        return LEAVE_OUT_LAST;
    }

    @Override
    public PanelConfig.Panel getElementConfig() {
        return settings();
    }
}
