package com.alex.test.village.villagers.cleric.potions;

import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.InfirmaryBuilding;
import com.alex.test.village.building.StorageContainers;
import com.alex.test.village.building.StorageInventory;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.level.saveddata.SavedData;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Potions the player orders from the clerics, the Orders tab of the Infirmary's window (12-26). As the enchanter's
 * {@code BookOrders}: Once makes that many and is done when they are all taken; Always brews again when a brew's worth
 * is gone. The bottles are the player's: each carries its order's mark and a "Made for" line and no village stamp, so
 * no villager drinks, uses or sells it. They wait on the Infirmary's shelf, its chests and barrels: gone from there means
 * the player took them. What a cleric still carries or brews is not in here but in {@code OrderWork}, so a cleric that
 * dies on the way costs a brew, never an order.
 */
public final class PotionOrders extends SavedData {
    private static final String DATA_NAME = "dynamicvillages_potion_orders";
    private static final SavedData.Factory<PotionOrders> FACTORY =
            new SavedData.Factory<>(PotionOrders::new, PotionOrders::load, null);
    private static final int TICK_EVERY = 40;
    /** Custom data key of a bottle made for an order: the order's id. */
    private static final String TAG_ORDER = "dynamicvillages_potion_order";

    public static final class Order {
        public final UUID id;
        public final PotionKind kind;
        /** Made and put on the shelf; taken from it; lying there as of the last count. */
        int count, made, collected, stored;
        boolean once, announced;
        @Nullable UUID orderedBy;
        String orderedByName = "";

        Order(UUID id, PotionKind kind) {
            this.id = id;
            this.kind = kind;
        }

        public int count() { return count; }
        public boolean once() { return once; }
        public int made() { return made; }
        /** On the shelf, as of the last count. */
        public int stored() { return stored; }
        public String orderedByName() { return orderedByName; }
        /** Brews still to begin, with {@code inWork} bottles in the clerics' hands already. */
        public int brews(int inWork) { return PotionOrderRules.brews(once, count, made + inWork, stored + inWork); }
    }

    private final Map<UUID, List<Order>> byVillage = new HashMap<>();

    public static PotionOrders get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, DATA_NAME);
    }

    // =========================================================================
    // Orders
    // =========================================================================

    /** Oldest first. */
    public List<Order> orders(UUID village) {
        return Collections.unmodifiableList(byVillage.getOrDefault(village, List.of()));
    }

    @Nullable
    public Order find(UUID village, UUID id) {
        for (Order order : byVillage.getOrDefault(village, List.of())) if (order.id.equals(id)) return order;
        return null;
    }

    /** A new order, or more of the same on this player's order of it; false when the village has its limit. */
    public boolean add(UUID village, PotionKind kind, boolean once, int count, @Nullable ServerPlayer by) {
        for (Order order : orders(village)) {
            if (order.kind != kind || !java.util.Objects.equals(order.orderedBy, by == null ? null : by.getUUID())) continue;
            edit(village, order.id, order.count + count, order.once);
            return true;
        }
        if (orders(village).size() >= PotionOrderRules.MAX_ROWS) return false;
        List<Order> orders = byVillage.computeIfAbsent(village, key -> new ArrayList<>());
        Order order = new Order(UUID.randomUUID(), kind);
        order.once = once;
        order.count = PotionOrderRules.count(count, once, 0);
        if (by != null) {
            order.orderedBy = by.getUUID();
            order.orderedByName = by.getGameProfile().getName();
        }
        orders.add(order);
        setDirty();
        return true;
    }

    /** A new count, or Once and Always swapped (which starts the order over). */
    public void edit(UUID village, UUID id, int count, boolean once) {
        Order order = find(village, id);
        if (order == null) return;
        if (order.once != once) {
            order.once = once;
            order.made = order.stored;
            order.collected = 0;
        }
        int next = PotionOrderRules.count(count, once, order.made);
        if (next > order.count) order.announced = false;
        order.count = next;
        setDirty();
    }

    /** Removes an order. Bottles already made for it stay the player's. */
    public void remove(UUID village, UUID id) {
        List<Order> orders = byVillage.get(village);
        if (orders == null || !orders.removeIf(order -> order.id.equals(id))) return;
        if (orders.isEmpty()) byVillage.remove(village);
        setDirty();
    }

    // =========================================================================
    // The bottles
    // =========================================================================

    public static Item ingredient(PotionKind kind) {
        return BuiltInRegistries.ITEM.get(ResourceLocation.withDefaultNamespace(kind.ingredient));
    }

    /** One bottle of it, as Minecraft makes it. */
    public static ItemStack bottle(PotionKind kind) {
        return BuiltInRegistries.POTION.getHolder(ResourceLocation.withDefaultNamespace(kind.potion))
                .map(potion -> PotionContents.createItemStack(Items.POTION, potion)).orElse(ItemStack.EMPTY);
    }

    /** A brew of the order was put on the shelf. The order may be gone meanwhile: the bottles are the player's all the same. */
    public void shelved(UUID village, UUID id) {
        Order order = find(village, id);
        if (order == null) return;
        order.made += PotionOrderRules.BATCH;
        order.stored += PotionOrderRules.BATCH;
        setDirty();
    }

    /** One brew, three bottles marked as the player's. */
    public static List<ItemStack> bottles(UUID id, PotionKind kind, String forWhom) {
        List<ItemStack> bottles = new ArrayList<>();
        for (int i = 0; i < PotionOrderRules.BATCH; i++) {
            ItemStack bottle = bottle(kind);
            if (bottle.isEmpty()) continue;
            CustomData.update(DataComponents.CUSTOM_DATA, bottle, tag -> tag.putUUID(TAG_ORDER, id));
            if (!forWhom.isEmpty()) {
                bottle.set(DataComponents.LORE, new ItemLore(List.of(
                        Tr.c("item.dynamicvillages.potion_order.made_for", "Made for %s", forWhom).withStyle(ChatFormatting.GRAY))));
            }
            bottles.add(bottle);
        }
        return bottles;
    }

    /** Whether a bottle was brewed for a player's order: villagers leave it alone. */
    public static boolean isOrdered(ItemStack stack) {
        return orderOf(stack) != null;
    }

    @Nullable
    private static UUID orderOf(ItemStack stack) {
        if (!stack.is(Items.POTION)) return null;
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        return data != null && data.getUnsafe().hasUUID(TAG_ORDER) ? data.getUnsafe().getUUID(TAG_ORDER) : null;
    }

    // =========================================================================
    // Counting what was made, stored and taken
    // =========================================================================

    /** Counts each order's bottles on the shelves: a once order is finished when all of its bottles were taken; an always order brews more. */
    public void tick(VillageManager village, ServerLevel level) {
        List<Order> orders = byVillage.get(village.getVillageId());
        if (orders == null || orders.isEmpty()) return;
        if ((level.getGameTime() + (village.getVillageId().hashCode() & 0x7fff)) % TICK_EVERY != 0) return;
        Map<UUID, Integer> counted = count(village, level);
        if (counted == null) return;

        boolean changed = false;
        for (Order order : new ArrayList<>(orders)) {
            int stored = counted.getOrDefault(order.id, 0);
            changed |= stored != order.stored;
            order.stored = stored;
            if (!order.once) continue;
            int taken = Math.max(0, order.made - stored);
            if (taken > order.collected) {
                order.collected = taken;
                changed = true;
            }
            // Not in the game just now: told once he is back.
            if (!order.announced && order.made >= order.count && stored > 0 && tellReady(level, order)) {
                order.announced = true;
                changed = true;
            }
            if (order.collected >= order.count) {
                orders.remove(order);
                changed = true;
            }
        }
        if (orders.isEmpty()) byVillage.remove(village.getVillageId());
        if (changed) setDirty();
    }

    /** Per order: bottles on the shelves. Null while a shelf or a whole Infirmary is not loaded or there is none: then nothing may be called taken. */
    @Nullable
    private static Map<UUID, Integer> count(VillageManager village, ServerLevel level) {
        // Of two Infirmaries one was not back yet: its bottles counted as taken and the order went off the list.
        if (village.isInfirmaryOutOfSight()) return null;
        Map<UUID, Integer> counted = new HashMap<>();
        Set<Object> seen = Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        for (Building building : village.getBuildings()) {
            if (!(building instanceof InfirmaryBuilding infirmary)) continue;
            for (BlockPos shelf : infirmary.getShelves()) {
                if (!level.isLoaded(shelf)) return null;
                StorageInventory chest = StorageContainers.inventory(level, shelf);
                if (chest == null || !seen.add(chest.key())) continue;
                for (int i = 0; i < chest.size(); i++) {
                    UUID order = orderOf(chest.peek(i));
                    if (order != null) counted.merge(order, chest.peek(i).getCount(), Integer::sum);
                }
            }
        }
        return seen.isEmpty() ? null : counted;
    }

    /** False while the one who ordered them is not in the game. */
    private static boolean tellReady(ServerLevel level, Order order) {
        if (order.orderedBy == null) return true;
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(order.orderedBy);
        if (player == null) return false;
        player.sendSystemMessage(Tr.c("chat.dynamicvillages.potion_order.ready", "Your potions are ready in the Infirmary: %s x %s.",
                Math.min(order.count, order.stored), bottle(order.kind).getHoverName()));
        return true;
    }

    // =========================================================================
    // Saving
    // =========================================================================

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag villages = new ListTag();
        byVillage.forEach((village, orders) -> {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("village", village);
            ListTag rows = new ListTag();
            for (Order order : orders) {
                CompoundTag r = new CompoundTag();
                r.putUUID("id", order.id);
                r.putString("kind", order.kind.potion);
                r.putInt("count", order.count);
                r.putBoolean("once", order.once);
                r.putInt("made", order.made);
                r.putInt("collected", order.collected);
                r.putInt("stored", order.stored);
                r.putBoolean("announced", order.announced);
                if (order.orderedBy != null) r.putUUID("by", order.orderedBy);
                r.putString("byName", order.orderedByName);
                rows.add(r);
            }
            entry.put("orders", rows);
            villages.add(entry);
        });
        tag.put("villages", villages);
        return tag;
    }

    private static PotionOrders load(CompoundTag tag, HolderLookup.Provider registries) {
        PotionOrders orders = new PotionOrders();
        ListTag villages = tag.getList("villages", Tag.TAG_COMPOUND);
        for (int i = 0; i < villages.size(); i++) {
            CompoundTag entry = villages.getCompound(i);
            if (!entry.hasUUID("village")) continue;
            List<Order> list = new ArrayList<>();
            ListTag saved = entry.getList("orders", Tag.TAG_COMPOUND);
            for (int j = 0; j < saved.size(); j++) {
                CompoundTag r = saved.getCompound(j);
                PotionKind kind = PotionKind.byId(r.getString("kind"));
                if (kind == null || !r.hasUUID("id")) continue;
                Order order = new Order(r.getUUID("id"), kind);
                order.once = r.getBoolean("once");
                order.made = r.getInt("made");
                order.count = PotionOrderRules.count(r.getInt("count"), order.once, order.made);
                order.collected = r.getInt("collected");
                order.stored = r.getInt("stored");
                order.announced = r.getBoolean("announced");
                if (r.hasUUID("by")) order.orderedBy = r.getUUID("by");
                order.orderedByName = r.getString("byName");
                list.add(order);
            }
            if (!list.isEmpty()) orders.byVillage.put(entry.getUUID("village"), list);
        }
        return orders;
    }
}
