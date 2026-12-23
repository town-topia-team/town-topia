package com.alex.test.compat.maps.client;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import xaero.map.highlight.ChunkHighlighter;
import xaero.map.highlight.HighlighterRegistry;

import java.util.List;

/** Village land on Xaero's World Map, added to Xaero's highlighter list by a mixin (the way claim mods do it). */
public final class XaeroWorldMapHighlighter extends ChunkHighlighter {

    public XaeroWorldMapHighlighter() {
        super(true);
    }

    static void register(Object registry) {
        if (registry instanceof HighlighterRegistry r) r.register(new XaeroWorldMapHighlighter());
    }

    @Override
    protected int[] getColors(ResourceKey<Level> dim, int cx, int cz) {
        return XaeroBorders.colors(resultStore, dim, cx, cz);
    }

    @Override
    public int calculateRegionHash(ResourceKey<Level> dim, int rx, int rz) {
        return XaeroBorders.regionHash(dim, rx, rz);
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
    public Component getChunkHighlightSubtleTooltip(ResourceKey<Level> dim, int cx, int cz) {
        return XaeroBorders.tooltip(dim, cx, cz);
    }

    @Override
    public Component getChunkHighlightBluntTooltip(ResourceKey<Level> dim, int cx, int cz) {
        return null;
    }

    @Override
    public void addMinimapBlockHighlightTooltips(List<Component> list, ResourceKey<Level> dim, int x, int z, int width) {}
}
