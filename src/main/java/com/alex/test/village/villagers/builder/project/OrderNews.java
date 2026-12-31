package com.alex.test.village.villagers.builder.project;

import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.claims.ClaimLock;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What players hear of orders they had a part in: somebody else cancelled theirs, or blocks they gave are left over. In
 * the chat or on the open desk within two seconds; who is away hears it after coming back. Kept and saved by
 * {@link BuildProjects}, as what happened and never as words. Server thread only.
 */
public final class OrderNews {
    /** {@link #LEFT}: no order can use some of the blocks this player gave; how many is worked out when it is told. Saved by name. */
    enum Kind { CANCELLED, TAKEN_DOWN, LEFT }

    /** {@code order}: its name, {@code by}: who did it; neither for {@link Kind#LEFT}. */
    record Entry(UUID player, UUID village, Kind kind, String order, @Nullable UUID by) {}

    /** Kept for one player at most, besides what is left over; the oldest go. */
    static final int MOST = 24;
    /** Players who were told that there is no room for what is left of their blocks. */
    private static final Set<UUID> TOLD_FULL = new HashSet<>();
    /** Players who heard how they get back what the Builder doesn't need: once is enough while the server runs. */
    private static final Set<UUID> TOLD_HOW = new HashSet<>();

    private final List<Entry> waiting = new ArrayList<>();

    // =========================================================================
    // The list
    // =========================================================================

    /** False when it says nothing new. */
    boolean add(Entry entry) {
        if (entry.kind() == Kind.LEFT) return !waiting.contains(entry) && waiting.add(entry);
        waiting.add(entry);
        int his = 0;
        for (int i = waiting.size() - 1; i >= 0; i--) {
            Entry one = waiting.get(i);
            if (one.kind() != Kind.LEFT && one.player().equals(entry.player()) && ++his > MOST) waiting.remove(i);
        }
        return true;
    }

    List<Entry> waiting() {
        return List.copyOf(waiting);
    }

    ListTag save() {
        ListTag list = new ListTag();
        for (Entry entry : waiting) {
            CompoundTag tag = new CompoundTag();
            tag.putUUID("player", entry.player());
            tag.putUUID("village", entry.village());
            tag.putString("kind", entry.kind().name());
            if (!entry.order().isEmpty()) tag.putString("order", entry.order());
            if (entry.by() != null) tag.putUUID("by", entry.by());
            list.add(tag);
        }
        return list;
    }

    void load(ListTag list) {
        for (Tag each : list) {
            CompoundTag tag = (CompoundTag) each;
            Kind kind = null;
            for (Kind one : Kind.values()) if (one.name().equals(tag.getString("kind"))) kind = one;
            // A kind of a later version, or a damaged save.
            if (kind == null || !tag.hasUUID("player") || !tag.hasUUID("village")) continue;
            add(new Entry(tag.getUUID("player"), tag.getUUID("village"), kind, tag.getString("order"),
                    tag.hasUUID("by") ? tag.getUUID("by") : null));
        }
    }

    // =========================================================================
    // What happened
    // =========================================================================

    /** {@code who} cancelled this order or has it taken down: its own player is told, if that is somebody else. */
    static void ended(ServerPlayer who, BuildProjects.Project order, boolean takenDown) {
        if (order.orderedBy == null || order.orderedBy.equals(who.getUUID())) return;
        BuildProjects projects = BuildProjects.get(who.server);
        projects.news.add(new Entry(order.orderedBy, order.villageId, takenDown ? Kind.TAKEN_DOWN : Kind.CANCELLED,
                order.name, who.getUUID()));
        projects.touched();
    }

    /** An order of this village is done or gone: whoever gave blocks is told of those that are left over. */
    public static void leftOver(MinecraftServer server, UUID village) {
        BuildProjects projects = BuildProjects.get(server);
        boolean news = false;
        for (UUID giver : GivenBlocks.get(server).givers(village, null)) {
            news |= projects.news.add(new Entry(giver, village, Kind.LEFT, "", null));
        }
        if (news) projects.touched();
    }

    // =========================================================================
    // Telling it
    // =========================================================================

    /** Every two seconds: what can be told now to who is here. */
    static void tell(MinecraftServer server) {
        BuildProjects projects = BuildProjects.get(server);
        if (projects.news.waiting.isEmpty()) return;
        boolean told = false;
        for (Iterator<Entry> each = projects.news.waiting.iterator(); each.hasNext(); ) {
            Entry entry = each.next();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.player());
            if (player == null || !player.isAlive() || !told(player, entry)) continue;
            each.remove();
            told = true;
        }
        if (told) projects.touched();
    }

    static void forgetAll() {
        TOLD_FULL.clear();
        TOLD_HOW.clear();
    }

    /** False: not yet. */
    private static boolean told(ServerPlayer player, Entry entry) {
        if (entry.kind() == Kind.LEFT) return toldLeft(player, entry);
        String name = BuildOrders.playerName(player.server, entry.by());
        Object who = name.isEmpty() || name.equals(BuildOrders.SOMEONE) ? BuildOrders.someone() : name;
        OrderTokens.tell(player, true, entry.kind() == Kind.CANCELLED
                ? Tr.c("chat.dynamicvillages.builder.other_cancelled", "%1$s cancelled your order for %2$s.", who, entry.order())
                : Tr.c("chat.dynamicvillages.builder.other_takes_down", "%1$s has the Builder take down %2$s, which you ordered.", who, entry.order()));
        return true;
    }

    /** Whoever may open the desk takes them back there; to anybody else they come back by themselves. */
    private static boolean toldLeft(ServerPlayer player, Entry entry) {
        VillageManager village = VillageManagerRegistry.get(player.server).get(entry.village());
        Map<Item, Integer> spare = village == null || village.getLevel() == null ? null
                : BuildOrders.spare(village, player.getUUID());
        // The village sleeps, or an order is still being counted: a little later then.
        if (spare == null) return false;
        int all = spare.values().stream().mapToInt(Integer::intValue).sum();
        if (all == 0) return true;
        if (!mayOpenDesk(player, village)) return handBack(player, entry.village(), spare, all);
        OrderTokens.tell(player, true, all == 1
                ? Tr.c("chat.dynamicvillages.builder.left_one", "1 of your blocks is left over. Take it back on the Projects tab of the Builder's desk.")
                : Tr.c("chat.dynamicvillages.builder.left_some", "%s of your blocks are left over. Take them back on the Projects tab of the Builder's desk.", BuildOrders.number(all)));
        return true;
    }

    /** In an owned village only the owner and the Officers open the Builder's desk. */
    static boolean mayOpenDesk(ServerPlayer player, VillageManager village) {
        return ClaimLock.mayIn(player, village, ClaimLock.Act.MANAGE);
    }

    /** Blocks given into the Builder's hand: somebody who can't take them back at the desk is told what happens to the rest. */
    static void gave(ServerPlayer player, VillageManager village) {
        if (mayOpenDesk(player, village) || !TOLD_HOW.add(player.getUUID())) return;
        player.displayClientMessage(Tr.c("chat.dynamicvillages.builder.comes_back", "What the Builder doesn't need of your blocks comes back to you when the order is done."), false);
    }

    private static boolean handBack(ServerPlayer player, UUID village, Map<Item, Integer> spare, int all) {
        // Once the pack was full, only with a free slot again: not one by one into a stack that is being used up.
        if (TOLD_FULL.contains(player.getUUID()) && player.getInventory().getFreeSlot() < 0) return false;
        List<ItemStack> before = BuildOrders.inventoryCopy(player);
        Map<Item, Integer> back = new LinkedHashMap<>();
        int moved = 0;
        for (Map.Entry<Item, Integer> each : spare.entrySet()) {
            int got = BuildOrders.intoPack(player, village, each.getKey(), each.getValue());
            if (got > 0) back.put(each.getKey(), got);
            moved += got;
        }
        if (moved > 0) {
            BuildOrders.sendChangedSlots(player, before);
            Component list = BuildOrders.listed(back);
            OrderTokens.tell(player, true, Tr.c("chat.dynamicvillages.builder.left_back", "The Builder gave you back what was left of your blocks: %s", list));
            BuildOrders.changed(player.server, village);
        }
        if (moved >= all) {
            TOLD_FULL.remove(player.getUUID());
            return true;
        }
        if (TOLD_FULL.add(player.getUUID())) {
            OrderTokens.tell(player, false, Tr.c("chat.dynamicvillages.builder.left_kept", "Your inventory is full. The Builder keeps the rest of your blocks until you have room."));
        }
        return false;
    }
}
