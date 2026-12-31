package com.alex.test.village.villagers.builder.project;

import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.network.BuildOrderPayloads;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WrittenBookContent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * "Take the list" on the desk: a written book with the blocks one order is short of, for whoever goes to fetch them. It
 * says how things stood on the day in it and never changes by itself; taken again, it takes the older one's place.
 */
final class OrderList {
    private OrderList() {}

    /** In the book's own data: the order it is about. */
    private static final String KEY = "dynamicvillages:order_list";
    /**
     * A page shows 14 lines, and what comes after them is lost. The server doesn't know how wide a reader's words are, so
     * it reckons with 12 letters a line (English has about 19), and with two lines for the shortest name.
     */
    static final int LINES = 14, LETTERS = 12, LEAST = 2;
    /** Kinds of block named; how many more there are is said after them. */
    static final int MOST = 300;
    private static final int TITLE = WrittenBookContent.TITLE_MAX_LENGTH;

    /** So many of this are missing. */
    record Lack(Item item, int count) {}

    /** What somebody has to bring, most first: short, not left out, and nothing he can make himself. */
    static List<Lack> lacks(List<BuildOrderPayloads.BlockNeed> rows) {
        List<Lack> out = new ArrayList<>();
        for (BuildOrderPayloads.BlockNeed row : rows) {
            int count = row.need() - row.have() - row.given() - row.makes();
            if (count > 0 && !row.without()) out.add(new Lack(BuiltInRegistries.ITEM.get(row.item()), count));
        }
        out.sort(Comparator.comparingInt(Lack::count).reversed().thenComparing(lack -> BuiltInRegistries.ITEM.getKey(lack.item())));
        return out;
    }

    /** Hands the list over; the player hears what became of it. */
    static void give(ServerPlayer player, NpcEntity builder, BuildProjects.Project project, List<Lack> lacks) {
        if (lacks.isEmpty()) {
            BuildOrders.notice(player, true, Tr.c("chat.dynamicvillages.builder.list_none", "There is nothing you have to bring for %s.", project.name));
            return;
        }
        long day = Math.floorDiv(player.serverLevel().getDayTime(), 24000L) + 1;
        ItemStack book = book(project, builder.getDisplayName().getString(), day, lacks);
        List<ItemStack> before = BuildOrders.inventoryCopy(player);
        int older = slotOf(player.getInventory(), project.id);
        if (older >= 0) {
            player.getInventory().setItem(older, book);
        } else if (!OrderTokens.hasRoom(player, book) || !player.getInventory().add(book)) {
            BuildOrders.notice(player, false, BuildOrders.noRoom());
            return;
        }
        BuildOrders.sendChangedSlots(player, before);
        BuildOrders.notice(player, true, older >= 0
                ? Tr.c("chat.dynamicvillages.builder.list_new", "Your list for %s is up to date again.", project.name)
                : Tr.c("chat.dynamicvillages.builder.list_taken", "The list for %s is in your inventory.", project.name));
    }

    /** Where the player carries the list of this order; -1 for nowhere. Copies somebody made of it are left alone. */
    static int slotOf(Inventory pack, UUID order) {
        for (int i = 0; i < pack.getContainerSize(); i++) {
            ItemStack stack = pack.getItem(i);
            if (!stack.is(Items.WRITTEN_BOOK) || stack.getCount() != 1) continue;
            WrittenBookContent content = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
            CompoundTag data = stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
            if (content != null && content.generation() == 0 && data.hasUUID(KEY) && data.getUUID(KEY).equals(order)) return i;
        }
        return -1;
    }

    static ItemStack book(BuildProjects.Project project, String author, long day, List<Lack> lacks) {
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        String title = project.name.length() > TITLE ? project.name.substring(0, TITLE) : project.name;
        // Nothing in it is for the game to look up: the words are made in each reader's own language.
        book.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough(title), author, 0,
                pages(project, day, lacks).stream().map(Filterable::passThrough).toList(), true));
        book.set(DataComponents.CUSTOM_NAME, Tr.c("screen.dynamicvillages.order_list.title", "Blocks for %s", project.name)
                .withStyle(style -> style.withItalic(false)));
        CompoundTag data = new CompoundTag();
        data.putUUID(KEY, project.id);
        CustomData.set(DataComponents.CUSTOM_DATA, book, data);
        return book;
    }

    /** First which house, where and when; then the blocks; last what to do with them. */
    static List<Component> pages(BuildProjects.Project project, long day, List<Lack> lacks) {
        List<Component> pages = new ArrayList<>();
        int all = 0;
        for (Lack lack : lacks) all += lack.count();
        pages.add(Component.empty().append(Component.literal(project.name).withStyle(ChatFormatting.BOLD))
                .append("\n\n").append(Tr.c("screen.dynamicvillages.order_list.at", "At %s", project.origin.toShortString()))
                .append("\n").append(Tr.c("screen.dynamicvillages.order_list.day", "Day %s", day))
                .append("\n\n").append(Tr.c("screen.dynamicvillages.order_list.missing", "Blocks missing: %s", BuildOrders.number(all))));
        MutableComponent page = null;
        int left = 0;
        for (int i = 0; i < lacks.size() && i < MOST; i++) {
            Lack lack = lacks.get(i);
            Component line = Tr.c("screen.dynamicvillages.builder_desk.amount_of", "%s %s", BuildOrders.number(lack.count()),
                    new ItemStack(lack.item()).getHoverName());
            int needs = linesOf(line);
            if (page == null || needs > left) {
                page = Component.empty();
                pages.add(page);
                left = LINES;
            } else {
                page.append("\n");
            }
            page.append(line);
            left -= needs;
        }
        MutableComponent last = Component.empty();
        if (lacks.size() > MOST) {
            last.append(Tr.c("screen.dynamicvillages.order_list.more", "And %s more kinds.", lacks.size() - MOST)).append("\n\n");
        }
        pages.add(last.append(Tr.c("screen.dynamicvillages.order_list.made", "What the Builder can make is not on this list."))
                .append("\n\n").append(Tr.c("screen.dynamicvillages.order_list.give", "Right click the Builder with a block to give it. Storage is not enough.")));
        return pages;
    }

    /** The most lines this can take on a page, in any language there is likely to be. */
    static int linesOf(Component line) {
        return Math.max(LEAST, (line.getString().length() + LETTERS - 1) / LETTERS);
    }
}
