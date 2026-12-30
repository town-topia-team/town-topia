package com.alex.test.village.raid.toller;

import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerVillageLink;
import com.alex.test.village.raid.TollerRaid;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A cursed villager is cured as Minecraft's zombie villagers are: weakness, a golden apple, two minutes. Server only. */
public final class TollerCure {

    private TollerCure() {}

    /** Not this hand's click: it holds a potion to throw, or only the other hand has the apple. Asked on both sides. */
    public static boolean isForLater(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        return held.is(Items.SPLASH_POTION) || held.is(Items.LINGERING_POTION)
                || hand == InteractionHand.MAIN_HAND && !held.is(Items.GOLDEN_APPLE) && player.getOffhandItem().is(Items.GOLDEN_APPLE);
    }

    /** A player clicks on a cursed one. */
    public static void offer(NpcEntity npc, ServerPlayer player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND && !player.getItemInHand(hand).is(Items.GOLDEN_APPLE)) return;
        if (npc.curse().isCuring()) return;
        ItemStack held = player.getItemInHand(hand);
        if (held.is(Items.GOLDEN_APPLE) && begin(npc)) {
            held.consume(1, player);
            player.swing(hand, true);
        } else player.displayClientMessage(Tr.c("chat.dynamicvillages.toller.cure_how",
                "%s is Cursed. Weaken them with a splash potion, then give a golden apple.", npc.getName()), true);
    }

    /** The apple is given; false: it does not take. */
    public static boolean begin(NpcEntity npc) {
        if (!npc.curse().apple(npc.hasEffect(MobEffects.WEAKNESS))) return false;
        npc.removeEffect(MobEffects.WEAKNESS);
        npc.showCurse();
        npc.level().playSound(null, npc.getX(), npc.getEyeY(), npc.getZ(), SoundEvents.ZOMBIE_VILLAGER_CURE, SoundSource.NEUTRAL, 0.8F, 1.0F);
        return true;
    }

    /** Each tick of one on its way back. */
    public static void tick(NpcEntity npc) {
        if (!(npc.level() instanceof ServerLevel level)) return;
        if (npc.tickCount % 10 == 0) level.sendParticles(ParticleTypes.HAPPY_VILLAGER, npc.getX(), npc.getY() + 1.2, npc.getZ(), 1, 0.35, 0.5, 0.35, 0);
        if (!npc.curse().tick()) return;
        npc.showCurse();
        level.playSound(null, npc.getX(), npc.getEyeY(), npc.getZ(), SoundEvents.ZOMBIE_VILLAGER_CONVERTED, SoundSource.NEUTRAL, 0.8F, 1.0F);
        VillagerVillageLink link = npc.getVillageLink();
        VillageManager village = link == null ? null : VillageManagerRegistry.get(level.getServer()).get(link.villageId());
        if (village == null) return;
        village.raids().tollerHeld().free(npc.getNpcId());
        Toller toller = TollerRaid.tollerOf(village);
        if (toller != null) toller.raid().cured(npc);
        com.alex.test.village.brain.DiaryBook.felt(npc, level.getDayTime(), "BELL");
        village.markPersistentDataDirty();
        for (ServerPlayer player : level.players()) if (village.contains(player.blockPosition()))
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.toller.cured", "%s is cured!", npc.getName()).copy().withStyle(ChatFormatting.GREEN));
    }
}
