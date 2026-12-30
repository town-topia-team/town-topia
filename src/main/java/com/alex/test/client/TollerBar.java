package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.village.raid.TollerRaid;
import com.alex.test.village.raid.toller.ThirdRules;
import com.alex.test.village.raid.toller.TollerMath;
import com.alex.test.village.raid.toller.TollerRules;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.BossEvent;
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
    /** Act two: these are out of it, one lot more for each wrong note. */
    private static final int[][] HOLES = {{4, 11, 5, 11, 4, 12, 5, 12}, {10, 8, 11, 8, 11, 9, 10, 9}, {5, 5, 5, 6, 6, 5}, {9, 11, 10, 11, 9, 12, 10, 12, 11, 12}};
    /** Where the cracks run over Minecraft's picture of a bell (16 x 16): one more of them for each. */
    private static final int[][] CRACKS = {
            {9, 4, 9, 5, 8, 6, 8, 7}, {8, 8, 7, 9, 7, 10, 6, 11},
            {9, 8, 10, 9, 10, 10, 11, 11}, {6, 5, 6, 6, 5, 7, 5, 8, 9, 11, 9, 12}};
    private static final ItemStack ICON = new ItemStack(Items.BELL);
    private static final long SWING = 1400;

    private static UUID known;
    private static int cracks;
    private static long struckAt;
    /** Act two: four new plates, since when; and his health as it is drawn (below 0: this raid shows none). */
    private static boolean act2;
    private static long newAt, drawnAt, slidAt;
    private static float slid;
    private static double health = -1;
    /** Act three: ten small bells, one lit for each of his tolls that rang. */
    private static boolean act3;
    private static final int TOLL = 11, TOLL_HIGH = 8, TOLL_GAP = 3;
    private static final int[][] TOLL_BELL = {{3, 0, 5, 1}, {2, 1, 6, 3}, {1, 3, 7, 5}, {0, 5, 8, 7}, {3, 7, 5, 8}};
    private static final int LIFE = 146, LIFE_HIGH = 3, LIFE_FULL = 0xFFB9473A, LIFE_LIGHT = 0xFFD8705C, LIFE_GONE = 0xFF2B1614;
    private static final long NEW = 900;

    private TollerBar() {}

    @SubscribeEvent
    public static void onBar(CustomizeGuiOverlayEvent.BossEventProgress event) {
        Component name = event.getBossEvent().getName();
        if (!(name.getContents() instanceof TranslatableContents contents) || !TollerRaid.BAR_KEY.equals(contents.getKey())) return;
        event.setCanceled(true);
        int cursed = contents.getArgs().length > 0 && contents.getArgs()[0] instanceof Number number ? number.intValue() : 0;
        boolean plain = event.getBossEvent().getOverlay() == BossEvent.BossBarOverlay.NOTCHED_6;
        if (cursed > 0) cursed(event.getGuiGraphics(), cursed, event.getGuiGraphics().guiWidth() / 2, event.getY() - 9 + HEIGHT + (plain ? 1 : LIFE_HIGH + 4));
        event.setIncrement(HEIGHT + 4 + (plain ? 0 : LIFE_HIGH + 4) + (cursed > 0 ? 10 : 0));
        float progress = event.getBossEvent().getProgress();
        var overlay = event.getBossEvent().getOverlay();
        // A raid of more than one act says his health too (TollerRaid.tick, TollerRules.barOf).
        boolean more = overlay != BossEvent.BossBarOverlay.NOTCHED_6, second = overlay == BossEvent.BossBarOverlay.NOTCHED_12, third = overlay == BossEvent.BossBarOverlay.NOTCHED_20;
        // Minecraft slides that number to a new one; notes and health in one, what lies between says nothing true.
        if (progress != slid) {
            slid = progress;
            slidAt = Util.getMillis();
        }
        if (more && event.getBossEvent().getId().equals(known) && Util.getMillis() - slidAt < 40) {
            drawnAt = Util.getMillis();
            draw(event.getGuiGraphics(), name, event.getGuiGraphics().guiWidth() / 2, event.getY() - 9);
            return;
        }
        int now = third ? TollerRules.tollsIn(progress) : more ? TollerRules.notesIn(progress) : Math.round(progress * TollerMath.CLANGS);
        double wanted = third ? TollerRules.thirdHealthIn(progress) : more ? TollerRules.healthIn(progress) : -1;
        if (!event.getBossEvent().getId().equals(known) || second != act2 || third != act3) {
            if ((second || third) && event.getBossEvent().getId().equals(known)) newAt = Util.getMillis();
            else health = wanted;
            known = event.getBossEvent().getId();
            act2 = second;
            act3 = third;
            cracks = now;
        } else if (now != cracks) {
            if (now > cracks) struckAt = Util.getMillis();
            cracks = now;
        }
        // It runs down after a blow, it does not jump.
        long tick = Util.getMillis();
        health = wanted < 0 || health < 0 ? wanted : health + (wanted - health) * Math.min(1, (tick - drawnAt) / 250.0);
        drawnAt = tick;
        draw(event.getGuiGraphics(), name, event.getGuiGraphics().guiWidth() / 2, event.getY() - 9);
    }

    private static void draw(GuiGraphics graphics, Component name, int middle, int top) {
        Font font = Minecraft.getInstance().font;
        graphics.drawString(font, name, middle - font.width(name) / 2, top, NAME, true);
        int plates = top + 10 + BELL / 2 - PLATE_HIGH / 2;
        if (act3) tolls(graphics, middle, top + 10 + BELL - TOLL_HIGH - 4);
        else for (int i = 0; i < TollerMath.CLANGS; i++) {
            // Two on either side of the bell, filled from the left.
            int x = i < 2 ? middle - BELL / 2 - GAP - (2 - i) * (PLATE + GAP) + GAP : middle + BELL / 2 + GAP + (i - 2) * (PLATE + GAP);
            // The new ones of act two come up one after the other.
            if (act2 && Util.getMillis() - newAt < NEW * (i + 1) / TollerMath.CLANGS) continue;
            plate(graphics, x, plates, i < cracks, i == cracks - 1);
        }
        bell(graphics, middle, top + 10);
        if (health < 0) return;
        int x = middle - LIFE / 2, y = top + 10 + BELL + 3, full = (int) Math.ceil(LIFE * Math.min(1, health));
        graphics.fill(x - 1, y - 1, x + LIFE + 1, y + LIFE_HIGH + 1, EDGE);
        graphics.fill(x, y, x + LIFE, y + LIFE_HIGH, LIFE_GONE);
        graphics.fill(x, y, x + full, y + LIFE_HIGH, LIFE_FULL);
        graphics.fill(x, y, x + full, y + 1, LIFE_LIGHT);
    }

    /** Five on either side of the bell, filled from the left; white for a moment when it is new. The last three beat, so that nobody misses how late it is. */
    private static void tolls(GuiGraphics graphics, int middle, int y) {
        for (int i = 0; i < ThirdRules.TOLLS_TO_WIN; i++) {
            int half = ThirdRules.TOLLS_TO_WIN / 2, x = i < half ? middle - BELL / 2 - (half - i) * (TOLL + TOLL_GAP) : middle + BELL / 2 + TOLL_GAP + (i - half) * (TOLL + TOLL_GAP);
            if (Util.getMillis() - newAt < NEW * (i + 1) / ThirdRules.TOLLS_TO_WIN) continue;
            boolean rang = i < cracks;
            int colour = !rang ? WHOLE : i == cracks - 1 && sinceStruck() < 0.25 ? 0xFFFFFFFF : GLOW;
            if (rang && cracks >= ThirdRules.TOLLS_TO_WIN - 3 && Util.getMillis() / 300 % 2 == 0) colour = 0xFFD8F5A2;
            for (int[] row : TOLL_BELL) graphics.fill(x + row[0], y + row[1], x + row[2] + 2, y + row[3] + 2, EDGE);
            for (int[] row : TOLL_BELL) graphics.fill(x + row[0] + 1, y + row[1] + 1, x + row[2] + 1, y + row[3] + 1, colour);
        }
    }

    /** How many of the village walk with his curse on them now, in the green of their eyes. */
    private static void cursed(GuiGraphics graphics, int many, int middle, int y) {
        Component line = com.alex.test.Tr.c("bar.dynamicvillages.toller.cursed", "%s Cursed", many);
        Font font = Minecraft.getInstance().font;
        graphics.drawString(font, line, middle - font.width(line) / 2, y, GLOW, true);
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
        for (int i = 0; i < (act2 || act3 ? CRACKS.length : Math.min(cracks, CRACKS.length)); i++) {
            for (int k = 0; k < CRACKS[i].length; k += 2) graphics.fill(CRACKS[i][k], CRACKS[i][k + 1], CRACKS[i][k] + 1, CRACKS[i][k + 1] + 1, CRACK);
        }
        for (int i = 0; (act2 || act3) && i < Math.min(act3 ? HOLES.length : cracks, HOLES.length); i++) {
            for (int k = 0; k < HOLES[i].length; k += 2) graphics.fill(HOLES[i][k], HOLES[i][k + 1], HOLES[i][k] + 1, HOLES[i][k + 1] + 1, EDGE);
        }
        pose.popPose();
    }
}
