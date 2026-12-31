package com.alex.test.client;

import com.alex.test.Tr;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.cleric.behavior.HelpUp;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Crosshair card over somebody who was knocked down: how a player gets him up ({@link HelpUp}), or what that takes.
 * Same look as {@link StorageTokenHint}.
 */
public final class HelpUpHint {
    private HelpUpHint() {}

    @SubscribeEvent
    public static void onRenderGui(RenderGuiEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        Player player = mc.player;
        if (mc.options.hideGui || mc.screen != null || player == null || mc.level == null || player.isSpectator() || !player.isAlive()) return;
        NpcEntity fallen = lookedAt(mc, player, event.getPartialTick().getGameTimeDeltaPartialTick(true));
        if (fallen == null) return;
        if (fallen.getAnimation() == VillagerAnimationState.DOWN_TENDED) {
            draw(event, new ItemStack(Items.GOLDEN_APPLE), "", Tr.lines("hud.dynamicvillages.help_up.cleric", "The cleric has them"));
            return;
        }
        if (fallen.borneBy() != 0) {
            draw(event, new ItemStack(Items.GOLDEN_APPLE), "", Tr.lines("hud.dynamicvillages.help_up.golem", "The golem has them"));
            return;
        }
        if (fallen.downVillage() == null) {
            // Struck down by the Toller: a hand is enough. Out of the curse that helps nobody.
            if (!fallen.isCursed()) draw(event, new ItemStack(Items.BELL), Tr.s("hud.dynamicvillages.help_up.hold.key", "Hold right click"),
                    Tr.lines("hud.dynamicvillages.help_up", " to help them up"));
            return;
        }
        ItemStack main = player.getItemInHand(InteractionHand.MAIN_HAND), off = player.getItemInHand(InteractionHand.OFF_HAND);
        HelpUp.Fit fit = HelpUp.looks(player, fallen);
        ItemStack held = HelpUp.looks(main, fallen) == fit ? main : off;
        switch (fit) {
            case OURS -> {
                // Only where the click finds him: with the item in the off hand he is no wider than his box.
                if (mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == fallen) {
                    draw(event, held.copyWithCount(1), Tr.s("hud.dynamicvillages.manage_hint.key", "Right click"),
                            Tr.lines("hud.dynamicvillages.help_up", " to help them up"));
                }
            }
            case NOT_OURS -> draw(event, held.copyWithCount(1), "", Tr.lines("hud.dynamicvillages.help_up.not_ours", "Only one made in the village helps"));
            case NO -> draw(event, new ItemStack(Items.GOLDEN_APPLE), "", Tr.lines("hud.dynamicvillages.help_up.card",
                    "Needs a golden apple or healing potion\nmade in the village"));
        }
    }

    /** The one lying at the crosshair, anywhere on his body, nothing before him. Null while he still falls. */
    @Nullable
    private static NpcEntity lookedAt(Minecraft mc, Player player, float partial) {
        Vec3 eye = player.getEyePosition(partial), end = eye.add(player.getViewVector(partial).scale(player.entityInteractionRange()));
        HitResult hit = mc.hitResult;
        if (hit instanceof EntityHitResult on && !(on.getEntity() instanceof NpcEntity npc && lies(npc))) return null;
        double nearest = hit == null || hit.getType() == HitResult.Type.MISS ? Double.MAX_VALUE : hit.getLocation().distanceToSqr(eye) + 1.0e-4;
        NpcEntity found = null;
        for (NpcEntity npc : mc.level.getEntitiesOfClass(NpcEntity.class, new AABB(eye, end).inflate(1), HelpUpHint::lies)) {
            AABB body = npc.getBoundingBox().inflate(HelpUp.BODY_REACH);
            Vec3 at = body.contains(eye) ? eye : body.clip(eye, end).orElse(null);
            if (at == null || at.distanceToSqr(eye) > nearest) continue;
            nearest = at.distanceToSqr(eye);
            found = npc;
        }
        return found;
    }

    private static boolean lies(NpcEntity npc) {
        return npc.downSeconds() > 0 && npc.isAlive() && npc.getAnimation() != VillagerAnimationState.DOWN_FALL;
    }

    private static void draw(RenderGuiEvent.Post event, ItemStack icon, String key, List<Component> lines) {
        var graphics = event.getGuiGraphics();
        var font = Minecraft.getInstance().font;
        int text = 0;
        for (Component line : lines) text = Math.max(text, font.width(line));
        int width = 24 + font.width(key) + text + 8, height = 10 + 10 * lines.size();
        int x = (graphics.guiWidth() - width) / 2;
        // Above the crosshair.
        int y = graphics.guiHeight() / 2 - 14 - height;
        graphics.fill(x - 1, y - 1, x + width + 1, y + height + 1, 0xFF080808);
        graphics.fill(x, y, x + width, y + height, 0xFF454545);
        graphics.fill(x + 1, y + 1, x + width - 1, y + height - 1, 0xF0202020);
        graphics.fill(x + 1, y + height - 2, x + width - 1, y + height - 1, key.isEmpty() ? 0xFF8A8A8A : 0xFF6BAF72);
        graphics.renderFakeItem(icon, x + 4, y + (height - 16) / 2);
        graphics.drawString(font, key, x + 24, y + 6, 0xFF6BAF72, false);
        for (int i = 0; i < lines.size(); i++) graphics.drawString(font, lines.get(i), x + 24 + font.width(key), y + 6 + 10 * i, 0xFFF3F3F3, false);
    }
}
