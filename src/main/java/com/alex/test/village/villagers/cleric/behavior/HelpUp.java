package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.tokens.VillageTokenBinding;
import com.alex.test.village.villagers.cleric.potions.PotionOrders;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

import javax.annotation.Nullable;

/**
 * What a player can get somebody up with who was knocked down ({@link KnockedDown#clicked}): a golden apple or a healing
 * potion, and only one the village made. The cook's apple carries the village's stamp. A potion a cleric brewed to order
 * carries none, so that no villager takes it, only its order's mark: that counts as well, whichever cleric made it.
 */
public final class HelpUp {

    public enum Fit {
        /** Nothing that would help anybody. */
        NO,
        /** It would, had the village made it: found, bought, brewed by the player, another village's, or of a kind no villager makes. */
        NOT_OURS,
        OURS
    }

    /** How far the click and the card reach beyond his box, which is only his middle: he lies nearly two blocks long. The server takes a click up to 1 beyond. */
    public static final float BODY_REACH = 0.55f;

    private HelpUp() {}

    /** Server: for somebody of {@code village}. */
    public static Fit of(ItemStack stack, @Nullable VillageManager village) {
        if (!heals(stack)) return Fit.NO;
        return isVillageKind(stack) && (PotionOrders.isOrdered(stack) || VillageItemOwnership.mayTrade(stack, village)) ? Fit.OURS : Fit.NOT_OURS;
    }

    /** Client: as {@link #of}, by the village stamp {@code fallen} shows. */
    public static Fit looks(ItemStack stack, NpcEntity fallen) {
        if (!heals(stack)) return Fit.NO;
        VillageTokenBinding village = fallen.downVillage();
        return isVillageKind(stack) && (PotionOrders.isOrdered(stack) || VillageItemOwnership.mayTrade(stack, village)) ? Fit.OURS : Fit.NOT_OURS;
    }

    /** The better of what a player has in both hands, by {@link #looks}. */
    public static Fit looks(Player player, NpcEntity fallen) {
        Fit main = looks(player.getItemInHand(InteractionHand.MAIN_HAND), fallen), off = looks(player.getItemInHand(InteractionHand.OFF_HAND), fallen);
        return main.compareTo(off) >= 0 ? main : off;
    }

    /** Whether a click with it lands on him all along his body: with what helps, and with a healing potion that would else be thrown away on him. */
    public static boolean catchesClick(ItemStack stack, NpcEntity fallen) {
        return isThrownHealing(stack) || looks(stack, fallen) == Fit.OURS;
    }

    /** A splash or lingering healing potion: thrown at somebody on the ground it does nothing for him. */
    public static boolean isThrownHealing(ItemStack stack) {
        return (stack.is(Items.SPLASH_POTION) || stack.is(Items.LINGERING_POTION)) && heals(stack);
    }

    /** The cook's golden apple and the cleric's plain healing potion. A stamp alone proves little: whatever is taken out in creative near a village has one. */
    private static boolean isVillageKind(ItemStack stack) {
        return stack.is(Items.GOLDEN_APPLE)
                || stack.is(Items.POTION) && stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).is(Potions.HEALING);
    }

    private static boolean heals(ItemStack stack) {
        if (stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE)) return true;
        if (!stack.is(Items.POTION) && !stack.is(Items.SPLASH_POTION) && !stack.is(Items.LINGERING_POTION)) return false;
        for (MobEffectInstance effect : stack.getOrDefault(DataComponents.POTION_CONTENTS, PotionContents.EMPTY).getAllEffects()) {
            if (effect.is(MobEffects.HEAL)) return true;
        }
        return false;
    }
}
