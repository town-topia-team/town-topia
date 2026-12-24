package com.alex.test.compat.maps.mixin;

import com.alex.test.compat.maps.client.XaeroHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Xaero's Minimap: adds the village border highlighter just before Xaero closes its highlighter list. */
@Pseudo
@Mixin(targets = "xaero.common.minimap.highlight.HighlighterRegistry", remap = false)
abstract class XaeroMinimapHighlightsMixin {

    // PORT-CHECK: javap Xaero's Minimap 26.6.3 (26.3), read from 26.6.0 for 1.21.1 so far:
    // xaero.common.minimap.highlight.HighlighterRegistry end()V (not static).
    @Inject(method = "end", at = @At("HEAD"), remap = false)
    private void towntopia$addVillageBorders(CallbackInfo ci) {
        XaeroHooks.minimap(this);
    }
}
