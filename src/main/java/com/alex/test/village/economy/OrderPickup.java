package com.alex.test.village.economy;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.tokens.VillageTokenBinding;
import com.alex.test.village.villagers.enchanter.BookOrders;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.item.ItemTossEvent;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerContainerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

/**
 * A player at a chest of a storage room: what the village made and they hold more of when they close it was taken out,
 * and a ready order of that is collected at once ({@link StockReserves#pickedUp}, {@link BookOrders#pickedUp}); what
 * they hold less of was put back. Hoppers and broken chests are left to {@link OrderTaken}. In memory only.
 */
public final class OrderPickup {
    private OrderPickup() {}

    /** A storage chest right-clicked this tick, waiting to see whether its menu opens. */
    private record Clicked(UUID village, long tick) {}

    /**
     * A chest a player has open. {@code before}: what they held of the village's making then, by item, or by order for
     * an ordered book; {@code thrown}: what they threw away since, less what they picked up off the ground.
     */
    private record Open(AbstractContainerMenu menu, VillageManager village, Map<Object, Integer> before,
                        Map<Object, Integer> thrown) {}

    private static final Map<ServerPlayer, Clicked> CLICKED = new WeakHashMap<>();
    private static final Map<ServerPlayer, Open> OPEN = new WeakHashMap<>();

    /** Whether a player has one of this village's storage chests open now. */
    public static boolean someoneAtAChest(UUID village) {
        if (OPEN.isEmpty()) return false;
        // Closed without a word (another mod's screen): nobody is there any more.
        OPEN.entrySet().removeIf(entry -> entry.getKey().containerMenu != entry.getValue().menu()
                || entry.getKey().hasDisconnected() || entry.getKey().isRemoved());
        for (Open open : OPEN.values()) if (open.village().getVillageId().equals(village)) return true;
        return false;
    }

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!(event.getLevel() instanceof ServerLevel level)
                || !(event.getEntity() instanceof ServerPlayer player)) return;
        BlockPos pos = event.getPos();
        if (level.getBlockEntity(pos) == null) return;
        VillageManager village = VillageManagerRegistry.get(level.getServer()).findVillageAt(level, pos);
        if (village == null || !StockReserves.get(level.getServer()).hasOrdersToTake(village.getVillageId())
                && BookOrders.get(level.getServer()).orders(village.getVillageId()).isEmpty()
                || !inStorage(level, village, pos)) return;
        CLICKED.put(player, new Clicked(village.getVillageId(), level.getGameTime()));
    }

    /** One half of a double chest may stand in the room's list without the other. */
    private static boolean inStorage(ServerLevel level, VillageManager village, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockPos other = state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE
                ? pos.relative(ChestBlock.getConnectedDirection(state)) : pos;
        for (Building building : village.getBuildings()) {
            if (building instanceof StorageBuilding storage && (storage.getFunctionalBlocks().contains(pos)
                    || storage.getFunctionalBlocks().contains(other))) return true;
        }
        return false;
    }

    @SubscribeEvent
    public static void onContainerOpen(PlayerContainerEvent.Open event) {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        Clicked clicked = CLICKED.remove(player);
        if (clicked == null || clicked.tick() != player.level().getGameTime()) return;
        VillageManager village = VillageManagerRegistry.get(player.server).get(clicked.village());
        if (village == null) return;
        OPEN.put(player, new Open(event.getContainer(), village, held(player, event.getContainer(), village), new HashMap<>()));
    }

    /** Thrown out of the chest window, or dropped at their feet because the pack was full. */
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
        if (open != null) add(open.thrown(), open.village(), stack, sign);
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
        // Not isAlive: a player on the way to another dimension is already removed from this one.
        if (open == null || player.isDeadOrDying()) return;
        VillageManager village = open.village();
        ServerLevel level = village.getLevel();
        if (level == null) return;
        Map<Object, Integer> more = held(player, open.menu(), village);
        open.thrown().forEach((what, count) -> more.merge(what, count, Integer::sum));
        open.before().forEach((what, count) -> more.merge(what, -count, Integer::sum));
        more.forEach((what, count) -> {
            if (count == 0) return;
            if (what instanceof Item item) StockReserves.get(player.server).pickedUp(village, level, item, count);
            else if (what instanceof UUID order) BookOrders.get(player.server).pickedUp(village, level, order, count);
        });
    }

    /** What the player has of this village's making, on the cursor too. Their own things are not of an order. */
    private static Map<Object, Integer> held(ServerPlayer player, AbstractContainerMenu menu, VillageManager village) {
        Map<Object, Integer> held = new HashMap<>();
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            add(held, village, player.getInventory().getItem(i), 1);
        }
        add(held, village, menu.getCarried(), 1);
        return held;
    }

    private static void add(Map<Object, Integer> to, VillageManager village, ItemStack stack, int sign) {
        if (stack.isEmpty()) return;
        UUID order = BookOrders.orderOf(stack);
        if (order != null) to.merge(order, sign * stack.getCount(), Integer::sum);
        else if (VillageTokenBinding.matches(stack, village)) to.merge(stack.getItem(), sign * stack.getCount(), Integer::sum);
    }
}
