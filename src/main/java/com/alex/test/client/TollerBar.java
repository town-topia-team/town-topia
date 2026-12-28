package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.village.raid.TollerRaid;
import com.alex.test.village.raid.toller.TollerMath;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;

import java.util.UUID;

/**
 * The Toller at the top of the screen, in place of Minecraft's bar: his name, his bell, and a place for each of the four
 * cracks. No numbers. A new crack swings the bell. It keeps its place among other bars.
 */
@EventBusSubscriber(modid = DynamicVillages.MODID, value = Dist.CLIENT)
public final class TollerBar {

    private static final int HEIGHT = 36, BELL = 24, PLATE = 30, PLATE_HIGH = 5, GAP = 3;
    private static final int NAME = 0xFFC9DDB4, EDGE = 0xFF14170F, WHOLE = 0xFF59624B, WHOLE_LIGHT = 0xFF737E60, CRACKED = 0xFF2A2F22, GLOW = 0xFFA7E36B;
    private static final int CRACK = 0xFF2B1A08;
    /** Where the cracks run over Minecraft's picture of a bell (16 x 16): one more of them for each. */
    private static final int[][] CRACKS = {
            {9, 4, 9, 5, 8, 6, 8, 7}, {8, 8, 7, 9, 7, 10, 6, 11},
            {9, 8, 10, 9, 10, 10, 11, 11}, {6, 5, 6, 6, 5, 7, 5, 8, 9, 11, 9, 12}};
    private static final ItemStack ICON = new ItemStack(Items.BELL);
    private static final long SWING = 1400;

    private static UUID known;
    private static int cracks;
    private static long struckAt;

    private TollerBar() {}

    @SubscribeEvent
    public static void onBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        Component name = event.getBossEvent().getName();
        if (!(name.getContents() instanceof TranslatableContents contents) || !TollerRaid.BAR_KEY.equals(contents.getKey())) return;
        event.setCanceled(true);
        event.setIncrement(HEIGHT + 4);
        int now = Math.round(event.getBossEvent().getProgress() * TollerMath.CLANGS);
        if (!event.getBossEvent().getId().equals(known)) {
            known = event.getBossEvent().getId();
            cracks = now;
        } else if (now != cracks) {
            if (now > cracks) struckAt = Util.getMillis();
            cracks = now;
        }
        draw(event.getGuiGraphics(), name, event.getGuiGraphics().guiWidth() / 2, event.getY() - 9);
    }

    private static void draw(GuiGraphics graphics, Component name, int middle, int top) {
        Font font = Minecraft.getInstance().font;
        graphics.drawString(font, name, middle - font.width(name) / 2, top, NAME, true);
        int plates = top + 10 + BELL / 2 - PLATE_HIGH / 2;
        for (int i = 0; i < TollerMath.CLANGS; i++) {
            // Two on either side of the bell, filled from the left.
            int x = i < 2 ? middle - BELL / 2 - GAP - (2 - i) * (PLATE + GAP) + GAP : middle + BELL / 2 + GAP + (i - 2) * (PLATE + GAP);
            plate(graphics, x, plates, i < cracks, i == cracks - 1);
        }
        bell(graphics, middle, top + 10);
    }

    private static double sinceStruck() {
        return (double) (Util.getMillis() - struckAt) / SWING;
    }

    private static void plate(GuiGraphics graphics, int x, int y, boolean cracked, boolean last) {
        graphics.fill(x - 1, y - 1, x + PLATE + 1, y + PLATE_HIGH + 1, EDGE);
        graphics.fill(x, y, x + PLATE, y + PLATE_HIGH, cracked ? CRACKED : WHOLE);
        if (!cracked) {
            graphics.fill(x, y, x + PLATE, y + 1, WHOLE_LIGHT);
            return;
        }
        // The crack: a green line going up and down through the plate, white for a moment when it is new.
        int colour = last && sinceStruck() < 0.25 ? 0xFFFFFFFF : GLOW;
        for (int i = 0; i < PLATE; i += 2) {
            int step = i / 2 % 6, row = step < 3 ? 1 + step : 5 - step;
            graphics.fill(x + i, y + Math.min(PLATE_HIGH - 1, row), x + i + 2, y + Math.min(PLATE_HIGH, row + 1), colour);
        }
    }

    private static void bell(GuiGraphics graphics, int middle, int top) {
        double since = sinceStruck();
        PoseStack pose = graphics.pose();
        pose.pushPose();
        pose.translate(middle, top, 0);
        // It swings about its hook.
        if (since < 1) pose.mulPose(Axis.ZP.rotationDegrees((float) (28 * (1 - since) * (1 - since) * Math.sin(since * Math.PI * 8))));
        pose.scale(BELL / 16F, BELL / 16F, 1);
        pose.translate(-8, 0, 0);
        graphics.renderFakeItem(ICON, 0, 0);
        pose.translate(0, 0, 200);
        for (int i = 0; i < Math.min(cracks, CRACKS.length); i++) {
            for (int k = 0; k < CRACKS[i].length; k += 2) graphics.fill(CRACKS[i][k], CRACKS[i][k + 1], CRACKS[i][k] + 1, CRACKS[i][k + 1] + 1, CRACK);
        }
        pose.popPose();
    }
}
