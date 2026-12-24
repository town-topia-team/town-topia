package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.village.raid.warlord.RaidWarlord;
import com.geckolib.renderer.base.GeoRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.resources.Identifier;

/**
 * The Warlord's glowing eyes, from {@code raid_warlord_glowmask.png}; enraged,
 * from {@code raid_warlord_enraged_glowmask.png}, which burns brighter. GeckoLib
 * finds a glow mask next to a base texture, so the enraged mask sits beside a
 * copy of the skin, {@code raid_warlord_enraged.png}.
 */
public final class WarlordEyesLayer extends SafeGlowLayer<RaidWarlord> {

    private static final Identifier ENRAGED = Identifier.fromNamespaceAndPath(
            DynamicVillages.MODID, "textures/entity/raid_warlord_enraged.png");

    public WarlordEyesLayer(GeoRenderer<RaidWarlord, Void, LivingEntityRenderState> renderer) {
        super(renderer);
    }

    @Override
    protected Identifier getTextureResource(LivingEntityRenderState renderState) {
        return Boolean.TRUE.equals(renderState.getGeckolibData(RaidWarlordRenderer.ENRAGED))
                ? ENRAGED : super.getTextureResource(renderState);
    }
}
