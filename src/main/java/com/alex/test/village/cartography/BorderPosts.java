package com.alex.test.village.cartography;

import com.alex.test.Config;
import com.alex.test.Tr;
import com.alex.test.town.MayorShop;
import com.alex.test.village.VillageBorder;
import com.alex.test.village.VillageManager;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.villagers.builder.copy.PlacedLand;
import com.alex.test.village.villagers.cartographer.CartographerBalance;
import com.alex.test.village.villagers.cartographer.CartographerSwitch;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import com.alex.test.util.Legacy;

/**
 * Growing the village by order ({@link BorderOrder}): who may order it and what it costs, the moment it grows, the money
 * back when it can't, and the marker posts in the world, a fence with a torch on it.
 *
 * <p>Posts go only where there is air or grass on natural ground, and are taken down only while they are still the post
 * that was put there, as the raiders' camp does it.
 */
public final class BorderPosts {

    private BorderPosts() {}

    // =========================================================================
    // Ordering
    // =========================================================================

    /** What growing to this size costs here now, in the village's emeralds; nothing up to the standard size or when it was that big before. */
    public static int price(VillageManager village, int size) {
        if (size <= Math.max(CartographerBalance.BORDER_START, village.mapOrders().border().reached())) return 0;
        return MayorShop.priceAt(CartographerBalance.borderPrice(size), MayorShop.villageSize(village));
    }

    /** The biggest border the owner can pick by command, for nothing: the standard one, or as big as it ever was. */
    public static int freeUpTo(VillageManager village) {
        // Nobody to order a bigger one from: the whole range is the owner's to pick.
        if (!CartographerSwitch.ON) return Config.villageSizeMax();
        int most = Math.max(village.getGraphChunkRadius(), village.mapOrders().border().reached());
        return Math.min(Math.max(CartographerBalance.BORDER_START, most), Math.max(CartographerBalance.BORDER_START, Config.villageSizeMax()));
    }

    public static MapDrawing.Answer order(ServerPlayer player, VillageManager village, int size) {
        if (!MapStatus.isOwner(player, village)) return MapDrawing.Answer.no(ownerOnly());
        BorderOrder order = village.mapOrders().border();
        if (order.stage() != BorderOrder.Stage.NONE) {
            return MapDrawing.Answer.no(Tr.c("screen.dynamicvillages.village_map.border.no.busy", "The Cartographer is still busy with the last border."));
        }
        int now = village.getGraphChunkRadius();
        if (size != now + 1 || size > Config.villageSizeMax()) {
            return MapDrawing.Answer.no(Tr.c("screen.dynamicvillages.village_map.border.no.step", "The border grows one step at a time."));
        }
        MapDrawing.Answer early = MapDrawing.tooEarly(village, CartographerBalance.borderLevel(size));
        if (early != null) return early;
        Component refused = VillageBorder.refusal(village, size);
        if (refused != null) return MapDrawing.Answer.no(refused);
        int price = price(village, size);
        if (!MayorShop.pay(player, village, price)) {
            return MapDrawing.Answer.no(Tr.c("screen.dynamicvillages.village_map.border.no.emeralds",
                    "That costs %1$s of this village's emeralds, you carry %2$s.", price, MayorShop.villageEmeralds(player.getInventory(), village)));
        }
        BlockPos hall = village.getBellPos();
        order.begin(hall.getX() >> 4, hall.getZ() >> 4, now, size, price, player.getUUID(), player.getGameProfile().name(),
                village.getLevel().getGameTime());
        village.markPersistentDataDirty();
        return MapDrawing.Answer.yes(price == 0
                ? Tr.c("screen.dynamicvillages.village_map.border.ordered_free", "Ordered. The Cartographer marks the edge, then the village grows.")
                : Tr.c("screen.dynamicvillages.village_map.border.ordered",
                        "Paid %s emeralds. The Cartographer marks the edge, then the village grows.", price));
    }

    /** Calls the order off while the village has not grown yet; the money comes back. */
    public static MapDrawing.Answer cancel(ServerPlayer player, VillageManager village) {
        if (!MapStatus.isOwner(player, village)) return MapDrawing.Answer.no(ownerOnly());
        BorderOrder order = village.mapOrders().border();
        if (order.stage() != BorderOrder.Stage.MARKING) {
            return MapDrawing.Answer.no(Tr.c("screen.dynamicvillages.village_map.border.no.cancel", "There is nothing to call off."));
        }
        giveBack(village, order);
        return MapDrawing.Answer.yes(Tr.c("screen.dynamicvillages.village_map.border.cancelled", "Called off. What was paid comes back."));
    }

    private static Component ownerOnly() {
        return Tr.c("screen.dynamicvillages.village_map.border.no.owner", "Only the owner of this village can order a bigger border.");
    }

    // =========================================================================
    // As time goes by
    // =========================================================================

    /** Now and then while the village is awake: a stage that is over, posts to take down, money to give back. */
    public static void tick(VillageManager village, ServerLevel level) {
        BorderOrder order = village.mapOrders().border();
        if (order.isEmpty()) return;
        // Ordered before the job was switched off: nobody marks the edge any more, so what was paid comes back.
        if (!CartographerSwitch.ON && order.stage() == BorderOrder.Stage.MARKING) giveBack(village, order);
        payBack(village, order, level);
        long now = level.getGameTime();
        if (order.isOver(now)) {
            if (order.stage() == BorderOrder.Stage.MARKING) grow(village, order, level);
            else order.end();
            village.markPersistentDataDirty();
        }
        // Posts nobody is out to fetch go by themselves: those left when his time was up, or after a smaller border.
        if (order.stage() != BorderOrder.Stage.MOVING) {
            for (long foot : List.copyOf(order.leaving())) takeDown(village, level, BlockPos.of(foot));
        }
    }

    private static void grow(VillageManager village, BorderOrder order, ServerLevel level) {
        // It wakes up or waits for its Town Hall: the order waits with it.
        if (VillageBorder.busy(village) != null) return;
        // Made that big or bigger by a command meanwhile: nothing left to sell.
        boolean there = order.to() <= village.getGraphChunkRadius();
        Component refused = there ? null : VillageBorder.refusal(village, order.to());
        if (there || refused != null) {
            tell(level, order.payer(), there
                    ? Tr.c("chat.dynamicvillages.border.not_needed", "The village is that big already. Your emeralds come back.")
                    : Tr.c("chat.dynamicvillages.border.refused", "The village could not grow: %s Your emeralds come back.", refused));
            giveBack(village, order);
            return;
        }
        Component line = VillageBorder.change(village, order.to(), order.payerName());
        tell(level, order.payer(), line);
        BlockPos hall = village.getBellPos();
        order.grown(hall.getX() >> 4, hall.getZ() >> 4, level.getGameTime());
    }

    /** The border was made smaller by a command: the posts mark nothing any more, an order for a bigger one is off, and roads end at the new edge. */
    public static void shrunk(VillageManager village, int chunks) {
        BlockPos hall = village.getBellPos();
        int x = hall.getX() >> 4, z = hall.getZ() >> 4;
        village.mapOrders().roads().keepWithin(x - chunks, z - chunks, x + chunks, z + chunks);
        BorderOrder order = village.mapOrders().border();
        if (order.stage() == BorderOrder.Stage.MARKING) giveBack(village, order);
        else order.end();
        order.takeDownPosts();
    }

    /**
     * The village is about to be deleted: a running order is off, its emeralds come back and the posts go. Done before
     * the backup is written, so a village put back does not pay a second time.
     */
    public static void villageEnds(VillageManager village, ServerLevel level) {
        BorderOrder order = village.mapOrders().border();
        if (order.isEmpty()) return;
        if (order.stage() == BorderOrder.Stage.MARKING) giveBack(village, order);
        else order.end();
        payBack(village, order, level);
        order.takeDownPosts();
        for (long foot : List.copyOf(order.leaving())) takeDown(village, level, BlockPos.of(foot));
    }

    private static void giveBack(VillageManager village, BorderOrder order) {
        if (order.payer() != null && order.price() > 0) order.owe(order.payer(), order.price());
        order.end();
        village.markPersistentDataDirty();
    }

    /** The emeralds go to the player who paid, once they are in the game. */
    private static void payBack(VillageManager village, BorderOrder order, ServerLevel level) {
        for (Map.Entry<UUID, Integer> debt : Map.copyOf(order.owed()).entrySet()) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(debt.getKey());
            if (player == null || !player.isAlive()) continue;
            for (int left = debt.getValue(); left > 0; ) {
                ItemStack stack = VillageItemOwnership.produce(new ItemStack(Items.EMERALD, Math.min(64, left)), village);
                if (stack.isEmpty()) return; // no village to stamp them with just now
                left -= stack.getCount();
                if (!player.getInventory().add(stack)) Legacy.drop(player, stack, false);
            }
            order.paidBack(debt.getKey());
            village.markPersistentDataDirty();
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.border.money_back", "%s emeralds for the border came back to you.", debt.getValue()));
        }
    }

    private static void tell(ServerLevel level, @Nullable UUID who, Component line) {
        ServerPlayer player = who == null ? null : level.getServer().getPlayerList().getPlayer(who);
        if (player != null) player.sendSystemMessage(line);
    }

    // =========================================================================
    // The posts
    // =========================================================================

    /** Where a post can stand at this place on the map, its foot; null when it can't. {@code near}: about how high. */
    @Nullable
    public static BlockPos footAt(VillageManager village, ServerLevel level, RoadGround ground, int x, int z, int near) {
        if (village.mapOrders().roads().at(x, z) != null) return null;
        RoadGround.Look look = ground.look(MapRoads.Kind.STONE_BRICKS, x, z, near - 1, false);
        if (look.verdict() != RoadGround.Verdict.FREE || Math.abs(look.pos().getY() + 1 - near) > 2) return null;
        BlockPos foot = look.pos().above();
        BlockState over = level.getBlockState(foot.above());
        if (!over.isAir() && !RoadGround.clears(over)) return null;
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(foot)).isEmpty() ? foot : null;
    }

    /** Puts a post there; false when something came in the way. */
    public static boolean setUp(VillageManager village, ServerLevel level, BlockPos foot) {
        BlockState there = level.getBlockState(foot), over = level.getBlockState(foot.above());
        if (!there.isAir() && !RoadGround.clears(there) || !over.isAir() && !RoadGround.clears(over)) return false;
        if (!level.getEntitiesOfClass(LivingEntity.class, new AABB(foot)).isEmpty()) return false;
        BlockState post = Block.updateFromNeighbourShapes(Blocks.OAK_FENCE.defaultBlockState(), level, foot);
        // The upper half of a tall plant first, or it pops off by itself.
        if (!over.isAir()) level.setBlock(foot.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        if (!level.setBlock(foot, post, Block.UPDATE_ALL)) return false;
        PlacedLand.notePlaced(level, foot, post);
        village.noteBlockChanged(foot);
        level.playSound(null, foot, SoundEvents.WOOD_PLACE, SoundSource.BLOCKS, 1.0f, 0.8f);
        return true;
    }

    /** The torch on top, once the post is knocked in; also where somebody took it off since. */
    public static void light(ServerLevel level, BlockPos foot) {
        if (level.isLoaded(foot) && level.getBlockState(foot).is(Blocks.OAK_FENCE) && level.getBlockState(foot.above()).isAir()) {
            level.setBlock(foot.above(), Blocks.TORCH.defaultBlockState(), Block.UPDATE_ALL);
        }
    }

    /** Whether the post still stands as it was put; an unloaded one does. */
    public static boolean stands(ServerLevel level, BlockPos foot) {
        return !level.isLoaded(foot) || level.getBlockState(foot).is(Blocks.OAK_FENCE);
    }

    /** Takes a post down if it is still one, and forgets it; on land that is not loaded it waits. */
    public static void takeDown(VillageManager village, ServerLevel level, BlockPos foot) {
        if (!level.isLoaded(foot)) return;
        if (level.getBlockState(foot).is(Blocks.OAK_FENCE)) {
            if (level.getBlockState(foot.above()).is(Blocks.TORCH)) level.setBlock(foot.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.levelEvent(2001, foot, Block.getId(level.getBlockState(foot)));
            level.setBlock(foot, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            PlacedLand.noteRemoved(level, foot);
            village.noteBlockChanged(foot);
        }
        village.mapOrders().border().gone(foot.asLong());
        village.markPersistentDataDirty();
    }
}
