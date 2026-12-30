package com.alex.test.village.raid.toller;

import com.alex.test.Tr;
import com.alex.test.town.MayorBook;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.brain.RallyActivity;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import java.util.List;

/** The hand bell a village gets for its first full win over the Toller: rung inside a village, its defenders run to whoever rings. */
public final class HandBellItem extends Item {

    private static final int EVERY = 30 * 20;

    public HandBellItem(Properties properties) {
        super(properties);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (!(player instanceof ServerPlayer ringer)) return InteractionResultHolder.success(stack);
        level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), SoundEvents.BELL_BLOCK, SoundSource.PLAYERS, 1.2F, 1.5F);
        VillageManager village = VillageManagerRegistry.get(ringer.serverLevel().getServer()).all().stream()
                .filter(one -> one.getLevel() == level && one.contains(player.blockPosition())).findFirst().orElse(null);
        // Without its Town Hall the village stands still: nobody would come.
        boolean rests = village != null && (village.isDormantOrReconciling() || VillageManagerRegistry.get(ringer.serverLevel().getServer()).isVillageInactive(village.getVillageId()));
        boolean theirs = village != null && (!village.claim().hasOwner() || MayorBook.belongs(ringer, village));
        int come = !theirs || rests ? 0 : RallyActivity.call(village, ringer);
        player.displayClientMessage(village == null ? Tr.c("chat.dynamicvillages.hand_bell.nowhere", "Nobody hears it here. Ring it inside a village.")
                : !theirs ? Tr.c("chat.dynamicvillages.hand_bell.not_yours", "The defenders here only answer their own people.")
                : come == 0 ? Tr.c("chat.dynamicvillages.hand_bell.nobody", "No defender can come right now.")
                : come == 1 ? Tr.c("chat.dynamicvillages.hand_bell.one", "%s defender is coming!", come)
                : Tr.c("chat.dynamicvillages.hand_bell.many", "%s defenders are coming!", come), true);
        player.getCooldowns().addCooldown(this, come > 0 ? EVERY : 20);
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Tr.c("item.towntopia.hand_bell.tooltip.1", "Ring it inside your village:").withStyle(ChatFormatting.GRAY));
        tooltip.add(Tr.c("item.towntopia.hand_bell.tooltip.2", "every defender runs to you.").withStyle(ChatFormatting.GRAY));
    }
}
