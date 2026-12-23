package com.alex.test.compat.maps.client;

import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import xaero.common.minimap.highlight.ChunkHighlighter;
import xaero.common.minimap.highlight.HighlighterRegistry;
import xaero.hud.minimap.info.render.compile.InfoDisplayCompiler;

/** Village land on Xaero's Minimap, added to Xaero's highlighter list by a mixin (the way claim mods do it). */
public final class XaeroMinimapHighlighter extends ChunkHighlighter {

    public XaeroMinimapHighlighter() {
        super(true);
    }

    static void register(Object registry) {
        if (registry instanceof HighlighterRegistry r) r.register(new XaeroMinimapHighlighter());
    }

    @Override
    protected int[] getColors(ResourceKey<Level> dim, int cx, int cz) {
        return XaeroBorders.colors(resultStore, dim, cx, cz);
    }

    @Override
    public boolean regionHasHighlights(ResourceKey<Level> dim, int rx, int rz) {
        return XaeroBorders.regionHas(dim, rx, rz);
    }

    @Override
    public boolean chunkIsHighlit(ResourceKey<Level> dim, int cx, int cz) {
        return XaeroBorders.at(dim, cx, cz) != null;
    }

    @Override
    public void addChunkHighlightTooltips(InfoDisplayCompiler compiler, ResourceKey<Level> dim, int cx, int cz, int width) {}
}
