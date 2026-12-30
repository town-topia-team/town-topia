package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import net.minecraft.server.level.ServerLevel;
import com.alex.test.DynamicVillages;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.villagers.cleric.ClericBalance;
import com.alex.test.village.villagers.cleric.potions.PotionKind;
import com.alex.test.village.villagers.cleric.potions.PotionOrders;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.farmer.settings.FarmerSettings;
import com.alex.test.village.villagers.tools.GetToolActivity;
import com.alex.test.village.villagers.tools.ProfessionToolRequirement;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.Set;
import java.util.function.ToLongFunction;

/**
 * A trip to storage for what potions are made of, as the mage fetches its reagents: a nether wart and a melon slice
 * each for two batches of its own healing potions, or a wart and the one other thing for one brew of a player's order
 * ({@link OrderWork}). Only when storage has both to spare, and never what the Stock tab keeps for the player.
 */
public final class GetBrewingGoodsActivity extends GetToolActivity {

    /** Nether wart and what goes in beside it ({@code data/towntopia/tags/item/cleric_brewing.json}): storage passes over anything else. */
    public static final TagKey<Item> BREWING_GOODS = TagKey.create(Registries.ITEM,
            ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, "cleric_brewing"));

    /** For its own potions. */
    static final ProfessionToolRequirement GOODS = new Goods(Items.MELON_SLICE, true);

    /** For one brew of an order. */
    static ProfessionToolRequirement forOrder(PotionKind kind) {
        return new Goods(PotionOrders.ingredient(kind), false);
    }

    /** Half of what it needs is in its pack, and it can get the other half somewhere else. */
    static boolean needsSecondTrip(Context ctx, ProfessionToolRequirement goods) {
        if (!(goods instanceof Goods g)) return false;
        boolean wart = Goods.has(ctx, Items.NETHER_WART) > 0, other = Goods.has(ctx, g.beside()) > 0;
        return wart != other && canAcquire(ctx, goods);
    }

    /** Pairs of a nether wart and {@code beside}. {@code own}: into its own satchel, as many as fit; else one pair. */
    private record Goods(Item beside, boolean own) implements ProfessionToolRequirement {
        @Override
        public String activityName() { return "get_brewing_goods"; }

        @Override
        public TagKey<Item> toolTag() { return BREWING_GOODS; }

        @Override
        public Set<Item> allowedTools(Context ctx) {
            // The two may lie in different storages: what it has already it does not ask for again, so a second trip gets the other.
            int pairs = pairs(ctx);
            if (pairs <= 0) return Set.of();
            boolean wart = has(ctx, Items.NETHER_WART) < pairs, other = has(ctx, beside) < pairs;
            return wart == other ? Set.of(Items.NETHER_WART, beside) : Set.of(wart ? Items.NETHER_WART : beside);
        }

        /** The one it has fewer of, so a trip that ends early still brings pairs. */
        @Override
        public ToLongFunction<ItemStack> quality(Context ctx) {
            return stack -> stack.is(rarer(ctx)) ? 2L : 1L;
        }

        @Override
        public int piecesPerVisit(Context ctx) {
            int pairs = Math.max(1, pairs(ctx));
            // Asked with the first one in its pack already.
            return 1 + Math.max(0, pairs - has(ctx, Items.NETHER_WART)) + Math.max(0, pairs - has(ctx, beside));
        }

        @Override
        public boolean canPlaceAcquiredTool(Context ctx, ItemStack stack) {
            return ctx.npc().getInventory().capacityFor(stack) >= stack.getCount()
                    // Storage hands out a player's carrots too, to be eaten: no potion is made of them.
                    && ctx.npc().getInventory().mayUseAsMaterial(stack) && spare(ctx, stack.getItem()) > 0
                    && has(ctx, stack.getItem()) < Math.max(1, pairs(ctx));
        }

        /** Several in one tick: the count of what storage has to spare is of before the first one. */
        @Override
        public boolean placeAcquiredTool(Context ctx, ItemStack stack) {
            StockReserves.get(ctx.level().getServer()).forgetCounts();
            return ProfessionToolRequirement.super.placeAcquiredTool(ctx, stack);
        }

        /** Herb bottles need nothing: it is never stranded without them. */
        @Override
        public boolean requiredForWork() { return false; }

        @Override
        public boolean canCraft(Context ctx) { return false; }

        @Override
        public ItemStack craftedTool(Context ctx) { return ItemStack.EMPTY; }

        @Override
        public int woodCost() { return 0; }

        @Override
        public int craftTicks() { return 0; }

        private static int has(Activity.Context ctx, Item item) {
            return ClericGoods.count(ctx.npc().getInventory(), item);
        }

        /** How many brews it still has room for, with both goods in its pack or in storage. */
        private int pairs(Activity.Context ctx) {
            int room = own ? ClericBalance.GOODS_BATCHES - ClericGoods.batches(ctx.npc()) : 1;
            return room <= 0 ? 0 : Math.min(room, Math.min(has(ctx, Items.NETHER_WART) + spare(ctx, Items.NETHER_WART), has(ctx, beside) + spare(ctx, beside)));
        }

        private Item rarer(Activity.Context ctx) {
            var pack = ctx.npc().getInventory();
            return ClericGoods.count(pack, Items.NETHER_WART) <= ClericGoods.count(pack, beside) ? Items.NETHER_WART : beside;
        }
    }

    /** Wart left in storage for the farmer's bare soul sand, at most. */
    private static final int WART_TO_PLANT = 8;

    GetBrewingGoodsActivity(ProfessionToolRequirement goods) {
        super(goods);
    }

    /** In storage and not kept back. ({@code free} alone says "all you like" while the Stock tab keeps nothing.) */
    private static int spare(Activity.Context ctx, Item item) {
        return spare(ctx.mgr(), ctx.level(), item);
    }

    static int spare(VillageManager village, ServerLevel level, Item item) {
        StockReserves reserves = StockReserves.get(level.getServer());
        int spare = Math.min(reserves.free(village, level, item, Profession.CLERIC), reserves.villageMaterial(village, level, item));
        // The farmer's first: bare soul sand planted today is three brews next week.
        return item == Items.NETHER_WART && spare > 0 && somebodyPlantsWart(village)
                ? Math.max(0, spare - Math.min(WART_TO_PLANT, village.farmers().wartSpotsOpen())) : spare;
    }

    /** With no farmer, or none that may plant it, nothing is kept back: it would lie there for good. */
    private static boolean somebodyPlantsWart(VillageManager village) {
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc != null && npc.isAlive() && npc.getProfession() == Profession.FARMER
                    && FarmerSettings.of(npc).works() && FarmerSettings.of(npc).shouldPlant(Items.NETHER_WART)) return true;
        }
        return false;
    }
}
