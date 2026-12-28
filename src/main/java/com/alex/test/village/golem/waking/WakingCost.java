package com.alex.test.village.golem.waking;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.village.VillageManager;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.SculptorBalance;
import com.alex.test.village.villagers.mage.MageReagents;
import com.alex.test.village.villagers.sculptor.SculptorSupplies;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;

/** What a waking costs the one who casts it: a Mage's amethyst or lapis, a Druid's bone meal. */
final class WakingCost {

    /** The next thing to fetch from storage. */
    record Errand(Item item, int amount) {}

    private WakingCost() {}

    static boolean carries(NpcEntity caster, boolean mage, GolemKind kind) {
        return missing(caster, mage, kind) <= 0;
    }

    static boolean canPay(VillageManager village, ServerLevel level, NpcEntity caster, boolean mage, GolemKind kind) {
        return carries(caster, mage, kind) || errand(village, level, caster, mage, kind) != null;
    }

    private static int missing(NpcEntity caster, boolean mage, GolemKind kind) {
        return mage ? SculptorBalance.wakeReagents(kind) - MageReagents.count(caster.getInventory())
                : SculptorBalance.wakeBoneMeal(kind) - SculptorSupplies.carried(caster, Items.BONE_MEAL);
    }

    /** What to fetch next, or null when nothing is missing or storage does not have enough of it all together. */
    @Nullable
    static Errand errand(VillageManager village, ServerLevel level, NpcEntity caster, boolean mage, GolemKind kind) {
        int missing = missing(caster, mage, kind);
        if (missing <= 0) return null;
        if (!mage) return SculptorSupplies.stored(village, level, Items.BONE_MEAL) >= missing ? new Errand(Items.BONE_MEAL, missing) : null;
        int amethyst = SculptorSupplies.stored(village, level, Items.AMETHYST_SHARD);
        int lapis = SculptorSupplies.stored(village, level, Items.LAPIS_LAZULI);
        if (amethyst + lapis < missing) return null;
        return amethyst > 0 ? new Errand(Items.AMETHYST_SHARD, Math.min(amethyst, missing)) : new Errand(Items.LAPIS_LAZULI, missing);
    }

    /** {@link #carries} said in this same tick that it is there. */
    static void pay(NpcEntity caster, boolean mage, GolemKind kind) {
        InventoryManager pack = caster.getInventory();
        if (mage) {
            MageReagents.spend(pack, SculptorBalance.wakeReagents(kind));
            return;
        }
        int left = SculptorBalance.wakeBoneMeal(kind);
        for (int slot = 0; slot < InventoryManager.SIZE && left > 0; slot++) {
            ItemStack stack = pack.getSlot(slot);
            if (!stack.is(Items.BONE_MEAL) || !pack.mayUse(stack)) continue;
            int some = Math.min(left, stack.getCount());
            if (pack.reduceSlot(slot, some)) left -= some;
        }
    }
}
