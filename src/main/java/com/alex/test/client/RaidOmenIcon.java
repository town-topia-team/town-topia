package com.alex.test.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.EffectRenderingInventoryScreen;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraftforge.client.extensions.common.IClientMobEffectExtensions;

/** The Raid Omen stand-in ({@code ModEffects.RAID_OMEN}) drawn with the Bad Omen picture: 1.20.1 has no raid omen icon. */
public final class RaidOmenIcon implements IClientMobEffectExtensions {

    @Override
    public boolean renderInventoryIcon(MobEffectInstance instance, EffectRenderingInventoryScreen<?> screen,
                                       GuiGraphics graphics, int x, int y, int blitOffset) {
        graphics.blit(x + 6, y + 7, blitOffset, 18, 18, badOmen());
        return true;
    }

    @Override
    public boolean renderGuiIcon(MobEffectInstance instance, Gui gui, GuiGraphics graphics, int x, int y, float z,
                                 float alpha) {
        graphics.setColor(1f, 1f, 1f, alpha);
        graphics.blit(x + 3, y + 3, (int) z, 18, 18, badOmen());
        graphics.setColor(1f, 1f, 1f, 1f);
        return true;
    }

    private static TextureAtlasSprite badOmen() {
        return Minecraft.getInstance().getMobEffectTextures().get(MobEffects.BAD_OMEN);
    }
}
