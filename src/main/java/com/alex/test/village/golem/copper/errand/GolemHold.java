package com.alex.test.village.golem.copper.errand;

import com.alex.test.entity.NpcEntity;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Villagers who stand still for the moment a copper golem hands them something or takes goods off them. Their brain asks every tick and pauses the work the
 * way an open window does, so nothing they hold is lost ({@code VillagerBrain.tickGolemHold}). Who gives goods away plays a move with them in his hand.
 */
public final class GolemHold {

    private static final class Held {
        final LivingEntity golem;
        /** Further away than this, and it is over. */
        final double reach;
        final long until;
        @Nullable final VillagerAnimationState move;
        /** What he holds meanwhile, and only shows. */
        final ItemStack goods;
        /** What was in his hand before the move; null while it has not begun. */
        @Nullable ItemStack before;

        Held(LivingEntity golem, double reach, long until, @Nullable VillagerAnimationState move, ItemStack goods) {
            this.golem = golem;
            this.reach = reach;
            this.until = until;
            this.move = move;
            this.goods = goods;
        }
    }

    private static final Map<UUID, Held> HELD = new HashMap<>();
    private static final List<VillagerAnimationState> WAYS = new ArrayList<>();

    private GolemHold() {}

    /** @param move what he does meanwhile with {@code goods} in his hand, or null */
    static void begin(NpcEntity npc, CopperGolemEntity golem, int ticks, @Nullable VillagerAnimationState move, ItemStack goods) {
        end(npc);
        HELD.put(npc.getNpcId(), new Held(golem, 4, npc.level().getGameTime() + ticks, move, goods.copy()));
    }

    /** A snow golem has put him out: he shakes the snow off, with a look to it. Nobody a copper golem is busy with, and nobody twice. */
    public static void shivers(NpcEntity npc, LivingEntity golem) {
        if (HELD.containsKey(npc.getNpcId())) return;
        VillagerAnimationState move = npc.getRandom().nextBoolean() ? VillagerAnimationState.SNOW_SHIVER : VillagerAnimationState.SNOW_SHAKE_OFF;
        HELD.put(npc.getNpcId(), new Held(golem, 24, npc.level().getGameTime() + VillagerAnimationState.cycleTicks(move), move, ItemStack.EMPTY));
    }

    /** Over, also in the middle of it: his hand and his pose as they were. */
    public static void end(NpcEntity npc) {
        Held held = HELD.remove(npc.getNpcId());
        if (held == null || held.before == null) return;
        npc.setItemSlot(EquipmentSlot.MAINHAND, held.before);
        if (npc.getAnimation() == held.move) npc.setAnimation(VillagerAnimationState.IDLE);
    }

    /** The golem has the goods now: out of his hand. */
    static void given(NpcEntity npc) {
        Held held = HELD.get(npc.getNpcId());
        if (held != null && held.before != null) npc.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }

    /** The golem this villager stands still for. */
    @Nullable
    public static LivingEntity of(NpcEntity npc) {
        if (HELD.isEmpty()) return null;
        Held held = HELD.get(npc.getNpcId());
        if (held == null) return null;
        LivingEntity golem = held.golem;
        if (npc.level().getGameTime() < held.until && golem.isAlive() && !golem.isRemoved() && golem.level() == npc.level() && golem.distanceToSqr(npc) < held.reach * held.reach) return golem;
        end(npc);
        return null;
    }

    /** From his brain once his work is paused: only then does the move begin, or the pause would take it for his work's own. */
    public static void act(NpcEntity npc) {
        Held held = HELD.get(npc.getNpcId());
        if (held == null || held.move == null || held.before != null) return;
        held.before = npc.getMainHandItem().copy();
        // Only shown: gone by itself when the world is closed in the middle of it.
        npc.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        npc.holdDisplayItem(held.goods, held.until + 20);
        npc.setAnimation(held.move);
    }

    /** One of the ways to hand goods down to a golem: every way once, in a new order each time. */
    static VillagerAnimationState moveFor(CopperGolemEntity golem) {
        if (WAYS.isEmpty()) {
            WAYS.addAll(List.of(VillagerAnimationState.GIVE_GOODS_BOTH, VillagerAnimationState.GIVE_GOODS_KNEEL, VillagerAnimationState.GIVE_GOODS_SWING));
            Collections.shuffle(WAYS, new Random(golem.getRandom().nextLong()));
        }
        return WAYS.removeLast();
    }

    static void forgetAll() {
        HELD.clear();
        WAYS.clear();
    }
}
