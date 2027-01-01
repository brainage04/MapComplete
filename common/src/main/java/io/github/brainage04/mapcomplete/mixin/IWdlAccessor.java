package io.github.brainage04.mapcomplete.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.gen.Accessor;
import world.thearchive.wdl.Wdl;
import world.thearchive.wdl.core.CaptureController;

/** {@link Pseudo}, because World Downloader may not be installed. */
@Pseudo
@Mixin(value = Wdl.class, remap = false)
public interface IWdlAccessor {
    @Accessor("controller")
    static CaptureController mapcomplete$controller() {
        throw new IllegalStateException("Mixin replaces this body");
    }
}
