package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.StorageContainers;
import com.alex.test.village.building.StorageInventory;
import com.alex.test.village.tokens.PlayerGear;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.tokens.VillageTokenBinding;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * Tools, armour and food a player puts in a storage chest, and the villager that takes them out again: that is told in its
 * diary ({@link DiaryPlayer#gift}). Counted is what a player holds less of when they close the chest, so what goes in and
 * comes out again is no gift; who gave what is kept by {@link GiftLedger}. Only things no village made. In memory only, and
 * it never touches an item. Server thread only.
 */
public final class PlayerGifts {
    private PlayerGifts() {}

    /** A chest; a double one goes by the half with the lower number. */
    private record Place(ResourceKey<Level> dimension, long pos) {}

    private record Clicked(BlockPos pos, long tick) {}

    /** A chest a player has open; {@code thrown}: what they threw away since, less what they picked up. */
    private record Open(AbstractContainerMenu menu, ServerLevel level, BlockPos pos, Map<Item, Integer> before,
                        Map<Item, Integer> thrown) {}

    private record Handed(String giver, Item item, long tick) {}

    private static final Map<ServerPlayer, Clicked> CLICKED = new WeakHashMap<>();
    private static final Map<ServerPlayer, Open> OPEN = new WeakHashMap<>();
    private static final GiftLedger<Place, Item> LEDGER = new GiftLedger<>();
    /** The player's tool a villager took out of a chest this tick, until it is known to have kept it. */
    private static final Map<UUID, Handed> HANDED = new HashMap<>();

    public static void forgetAll() {
        CLICKED.clear();
        OPEN.clear();
        LEDGER.clear();
        HANDED.clear();
    }

    // ---------------------------------------------------------------------
    // Villagers at a chest
    // ---------------------------------------------------------------------

    /** A tool or a piece of armour just came out of {@code chest} for {@code villager}; {@link #kept} tells it. */
    public static void took(ServerLevel level, BlockPos chest, ItemStack tool, @Nullable UUID villager) {
        String giver = giverOf(level, chest, tool);
        if (villager == null) return;
        if (giver == null) HANDED.remove(villager);
        else HANDED.put(villager, new Handed(giver, tool.getItem(), level.getGameTime()));
    }

    /** A golem took it out of {@code chest} to bring it to somebody: the player who had put it there, or null. */
    @Nullable
    public static String whoGave(ServerLevel level, BlockPos chest, ItemStack tool) { return giverOf(level, chest, tool); }

    /** ... and there it is. */
    public static void brought(NpcEntity npc, String giver, Item item) { DiaryPlayer.gift(npc, giver, item, false, false); }

    /** ... or food, told as if the villager had fetched it. */
    public static void broughtFood(Activity.Context ctx, String giver, ItemStack food) {
        if (VillageItemOwnership.isPlayerFood(food)) DiaryPlayer.gift(ctx.npc(), giver, food.getItem(), true, ctx.brain().needs().hunger < 30f);
    }

    /** The villager has the tool it went for. */
    public static void kept(NpcEntity npc) {
        Handed handed = HANDED.remove(npc.getNpcId());
        if (handed != null && handed.tick() == npc.level().getGameTime()) DiaryPlayer.gift(npc, handed.giver(), handed.item(), false, false);
    }

    /** Something came out of {@code chest} into the villager's pack; only food is told here. */
    public static void tookFood(Activity.Context ctx, BlockPos chest, ItemStack taken) {
        String giver = giverOf(ctx.level(), chest, taken);
        if (giver == null || !VillageItemOwnership.isPlayerFood(taken)) return;
        DiaryPlayer.gift(ctx.npc(), giver, taken.getItem(), true, ctx.brain().needs().hunger < 30f);
    }

    /** Something was put in {@code chest} by somebody who is no player. */
    public static void putIn(ServerLevel level, BlockPos chest, ItemStack stack) {
        if (!LEDGER.isEmpty() && isGift(stack)) LEDGER.added(placeOf(level, chest), stack.getItem());
    }

    @Nullable
    private static String giverOf(ServerLevel level, BlockPos chest, ItemStack taken) {
        if (LEDGER.isEmpty() || !isGift(taken)) return null;
        return LEDGER.taken(placeOf(level, chest), taken.getItem(), taken.getCount(), count(level, chest, taken.getItem()));
    }

    // ---------------------------------------------------------------------
    // Players at a chest
    // ---------------------------------------------------------------------

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof ServerPlayer player)) return;
        BlockPos pos = event.getPos();
        if (!StorageContainers.isStorageContainer(level, pos)) return;
        VillageManager village = VillageManagerRegistry.get(level.getServer()).findVillageAt(level, pos);
        if (village != null && inStorage(level, village, pos)) CLICKED.put(player, new Clicked(pos.immutable(), level.getGameTime()));
    }

    /** One half of a double chest may stand in the room's list without the other. */
    private static boolean inStorage(ServerLevel level, VillageManager village, BlockPos pos) {
        BlockPos other = StorageContainers.pairedChestPos(level, pos);
        for (Building building : village.getBuildings()) {
            if (building instanceof StorageBuilding storage && (storage.getFunctionalBlocks().contains(pos)
                    || other != null && storage.getFunctionalBlocks().contains(other))) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Clicked clicked = CLICKED.remove(player);
        if (clicked == null || clicked.tick() != player.level().getGameTime()) return;
        OPEN.put(player, new Open(event.getContainer(), player.serverLevel(), clicked.pos(),
                held(player, event.getContainer()), new HashMap<>()));
    }

    /** Thrown out of the chest window, or dropped at their feet because the pack was full: not put in the chest. */
    @SubscribeEvent
    public static void onToss(ItemTossEvent event) {
        if (event.getPlayer() instanceof ServerPlayer player) thrown(player, event.getEntity().getItem(), 1);
    }

    @SubscribeEvent
    public static void onPickUp(ItemEntityPickupEvent.Post event) {
        if (!(event.getPlayer() instanceof ServerPlayer player) || !OPEN.containsKey(player)) return;
        ItemStack all = event.getOriginalStack();
        thrown(player, all.copyWithCount(all.getCount() - event.getCurrentStack().getCount()), -1);
    }

    private static void thrown(ServerPlayer player, ItemStack stack, int sign) {
        Open open = OPEN.get(player);
        if (open != null) add(open.thrown(), stack, sign);
    }

    @SubscribeEvent
    public static void onContainerClose(PlayerContainerEvent.Close event) {
        if (event.getEntity() instanceof ServerPlayer player) closed(player);
    }

    /** Left the game with the chest open: Minecraft closes it without the event above. */
    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) closed(player);
    }

    private static void closed(ServerPlayer player) {
        Open open = OPEN.remove(player);
        if (open == null || player.isDeadOrDying() || !open.level().isLoaded(open.pos())) return;
        Map<Item, Integer> now = held(player, open.menu());
        open.thrown().forEach((item, count) -> now.merge(item, count, Integer::sum));
        Set<Item> all = new HashSet<>(open.before().keySet());
        all.addAll(now.keySet());
        Place place = placeOf(open.level(), open.pos());
        for (Item item : all) {
            int put = open.before().getOrDefault(item, 0) - now.getOrDefault(item, 0);
            if (put != 0) {
                LEDGER.closed(place, item, player.getUUID(), player.getGameProfile().getName(), put,
                        count(open.level(), open.pos(), item));
            }
        }
    }

    /** What the player has that could be a gift, on the cursor too. */
    private static Map<Item, Integer> held(ServerPlayer player, AbstractContainerMenu menu) {
        Map<Item, Integer> held = new HashMap<>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) add(held, player.getInventory().getItem(i), 1);
        add(held, menu.getCarried(), 1);
        return held;
    }

    private static void add(Map<Item, Integer> to, ItemStack stack, int sign) {
        if (isGift(stack)) to.merge(stack.getItem(), sign * stack.getCount(), Integer::sum);
    }

    // ---------------------------------------------------------------------

    /** A tool, armour or food villagers may use and no village made. Arrows go by the handful: no gift. */
    private static boolean isGift(ItemStack stack) {
        if (stack.isEmpty() || VillageTokenBinding.isBound(stack)) return false;
        return PlayerGear.isPlayerGear(stack) && !PlayerGear.isArrow(stack) || VillageItemOwnership.isPlayerFood(stack);
    }

    /** How many of it that no village made lie in the chest, both halves. */
    private static int count(ServerLevel level, BlockPos pos, Item item) {
        StorageInventory one = StorageContainers.inventory(level, pos);
        BlockPos other = StorageContainers.pairedChestPos(level, pos);
        StorageInventory two = other == null ? null : StorageContainers.inventory(level, other);
        int count = one == null ? 0 : count(one, item);
        return two == null || one != null && two.key().equals(one.key()) ? count : count + count(two, item);
    }

    private static int count(StorageInventory chest, Item item) {
        int count = 0;
        for (int slot = 0; slot < chest.size(); slot++) {
            ItemStack stack = chest.peek(slot);
            if (stack.is(item) && isGift(stack)) count += stack.getCount();
        }
        return count;
    }

    private static Place placeOf(ServerLevel level, BlockPos pos) {
        BlockPos other = StorageContainers.pairedChestPos(level, pos);
        return new Place(level.dimension(), other == null ? pos.asLong() : Math.min(pos.asLong(), other.asLong()));
    }
}
