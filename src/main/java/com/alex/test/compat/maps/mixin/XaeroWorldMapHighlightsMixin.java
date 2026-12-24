package com.alex.test.compat.maps.mixin;

import com.alex.test.compat.maps.client.XaeroHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Xaero's World Map: adds the village border highlighter just before Xaero closes its highlighter list. */
@Pseudo
@Mixin(targets = "xaero.map.highlight.HighlighterRegistry", remap = false)
abstract class XaeroWorldMapHighlightsMixin {

    // Checked with javap against Xaero's World Map 1.47.3 (26.3) on 12-24:
    // xaero.map.highlight.HighlighterRegistry end()V (not static).
    @Inject(method = "end", at = @At("HEAD"), remap = false)
    private void towntopia$addVillageBorders(CallbackInfo ci) {
        XaeroHooks.worldMap(this);
    }
}
