package com.alex.test.village.tokens;

import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * A token in an item frame is only ever taken out by a player.
 *
 * <p>Vanilla pops the item out of a frame on any hit, so a pillager's arrow, a
 * zombie, a villager's swing, a dispenser's arrow or a creeper's blast knocked
 * a building or guard post token out and the building stopped working, often
 * in the middle of a raid with nobody nearby to notice. The frame now takes no
 * harm from anything that has no player behind it, wherever it hangs.
 *
 * <p>Hits with a player behind them (by hand, their arrow or potion, their
 * tamed animal) are left to {@link com.alex.test.village.claims.ClaimLock}:
 * on an owned village's land only players who may build there can take a token
 * down, so Visitors and Hostile players cannot.
 *
 * <p>Forge 1.20.1 has no invulnerability event: {@code mixin.EntityClaimInvulnerableMixin} asks this after ClaimLock.
 */
public final class TokenFrameGuard {

    private TokenFrameGuard() {}

    public static boolean invulnerableTo(Entity target, DamageSource source) {
        
        if (!(target instanceof ItemFrame frame)) return false;
        ItemStack item = frame.getItem();
        if (item.isEmpty() || !ItemFrameTokenRegistry.isToken(item)) return false;
        return !hasPlayerBehind(source.getEntity());
    }

    /** The hitter is a player, or a tamed animal a player owns. */
    private static boolean hasPlayerBehind(Entity cause) {
        if (cause instanceof Player) return true;
        return cause instanceof OwnableEntity pet && pet.getOwner() instanceof Player;
    }
}
