package io.github.brainage04.mapcomplete;

import io.github.brainage04.hudrendererlib.config.core.CoreSettings;
import io.github.brainage04.hudrendererlib.config.core.EnumElementAnchor;
import io.github.brainage04.hudrendererlib.config.core.EnumLinkSide;
import io.github.brainage04.hudrendererlib.config.core.ICoreSettingsContainer;
import me.shedaniel.autoconfig.ConfigData;
import me.shedaniel.autoconfig.annotation.Config;
import me.shedaniel.autoconfig.annotation.ConfigEntry;

/** Where the panel is, how it looks and whether it shows, in {@code mapcomplete_panel.json}. */
@Config(name = MapComplete.MOD_ID + "_panel")
public class PanelConfig implements ConfigData {
    @ConfigEntry.Gui.CollapsibleObject public Panel panel = new Panel();

    public static class Panel implements ICoreSettingsContainer {
        @ConfigEntry.Gui.CollapsibleObject
        public CoreSettings coreSettings =
                new CoreSettings(
                        "MapComplete Panel",
                        true,
                        MapPanel.EDGE_DISTANCE,
                        MapPanel.EDGE_DISTANCE,
                        EnumElementAnchor.TOP_LEFT);

        public Panel() {
            this.coreSettings.elementOverrides.maxWidth.enabled = true;
            this.coreSettings.elementOverrides.maxWidth.value = MapPanel.LINE_WIDTH;
            this.coreSettings.linkedTo(MapPanel.BRAINAGEHUD_ELEMENT, EnumLinkSide.BELOW);
        }

        @Override
        public CoreSettings getCoreSettings() {
            return this.coreSettings;
        }

        @Override
        public void setCoreSettings(final CoreSettings coreSettings) {
            this.coreSettings = coreSettings;
        }
    }
}
