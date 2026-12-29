package com.alex.test.village.raid.toller;

import com.alex.test.entity.NpcEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A Risen's bolt: Minecraft's arrow to every client. It flies past whoever the Risen have no quarrel with. */
final class RisenBolt extends Arrow {

    static final float SPEED = 1.6F;

    private final Risen from;
    private final LivingEntity at;

    RisenBolt(Risen from, LivingEntity at) {
        super(from.level(), from, new ItemStack(Items.ARROW), from.getMainHandItem().copy());
        this.from = from;
        this.at = at;
        pickup = Pickup.DISALLOWED;
        // Minecraft rounds speed times this up, and no two bolts leave quite as fast.
        setBaseDamage((RisenRules.BOLT - 0.25) / SPEED);
    }

    @Override
    protected boolean canHitEntity(Entity one) {
        if (one instanceof Toller || from.isAlliedTo(one) || one instanceof NpcEntity && one != at) return false;
        if (one instanceof NpcEntity npc && !Toller.mayHurt(npc)) return false;
        return super.canHitEntity(one);
    }
}
