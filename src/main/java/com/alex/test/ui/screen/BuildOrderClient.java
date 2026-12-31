package com.alex.test.ui.screen;

import com.alex.test.Tr;
import com.alex.test.network.BuildOrderPayloads;
import com.alex.test.ui.BuilderDeskMenu;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintLimits;
import com.alex.test.village.villagers.builder.blueprint.BlueprintMaterials;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import com.alex.test.village.villagers.builder.blueprint.BlueprintWriter;
import com.alex.test.village.villagers.builder.project.BlueprintUploads;
import com.alex.test.village.villagers.builder.project.BuildItems;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Sends one build order at a time: the blueprint is written ({@link BlueprintWriter}) off the
 * render thread (unturned; the server turns it), sent in pieces a few per tick, then the
 * order. The answer goes to the caller's {@link Done}.
 */
public final class BuildOrderClient {
    private BuildOrderClient() {}

    public interface Done {
        /** {@code order}: the new order as the desk lists it; null when it was refused. */
        void done(boolean ok, String message, @Nullable UUID order);
    }

    private static final int CHUNKS_PER_TICK = 4;
    /** No answer after this long: give up so the buttons work again. */
    private static final long ANSWER_MS = 30_000;

    private record Sending(int uploadId, byte[] bytes, BuildOrderPayloads.Order order) {}

    @Nullable private static Sending sending;
    private static int sentBytes;
    @Nullable private static Done waiting;
    /** The number of the order {@link #waiting} is for; the server's answer carries it. */
    private static int waitingId;
    private static long waitingSince;
    private static int nextUploadId = 1;

    /** An order is being written, sent or checked. */
    public static boolean busy() {
        return waiting != null;
    }

    /**
     * {@code give}: the order also takes the blocks it needs from the player's inventory (plain stacks).
     * {@code usesPlan}: it comes from the plan in hand and uses it up.
     */
    public static void order(int villagerId, Blueprint blueprint, BlockPos origin, Rotation rotation, Mirror mirror,
                             boolean give, boolean usesPlan, Done done) {
        if (busy()) {
            done.done(false, Tr.s("screen.dynamicvillages.builder_desk.answer_busy", "Your last order is still on its way."), null);
            return;
        }
        int uploadId = nextUploadId++;
        waiting = done;
        waitingId = uploadId;
        waitingSince = System.currentTimeMillis();
        Minecraft minecraft = Minecraft.getInstance();
        CompletableFuture.supplyAsync(() -> {
            try {
                return BlueprintWriter.toBytes(blueprint);
            } catch (IOException e) {
                throw new java.io.UncheckedIOException(e);
            }
        }, Util.backgroundExecutor()).whenCompleteAsync((bytes, error) -> {
            if (waiting != done) return;
            if (error != null) {
                finish(false, Tr.s("screen.dynamicvillages.builder_desk.answer_not_packed", "The blueprint could not be packed for sending."), null);
            } else if (bytes.length > BlueprintLimits.MAX_FILE_BYTES) {
                finish(false, Tr.s("screen.dynamicvillages.builder_desk.answer_too_big", "That blueprint is too big to send."), null);
            } else {
                sending = new Sending(uploadId, bytes, new BuildOrderPayloads.Order(uploadId, villagerId,
                        blueprint.name(), origin, rotation, mirror, give, usesPlan));
                sentBytes = 0;
                PacketDistributor.sendToServer(new BuildOrderPayloads.UploadBegin(uploadId, bytes.length));
            }
        }, minecraft);
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        if (waiting != null && System.currentTimeMillis() - waitingSince > ANSWER_MS) {
            finish(false, Tr.s("screen.dynamicvillages.builder_desk.answer_none", "No answer from the server. Try again."), null);
            return;
        }
        Sending now = sending;
        if (now == null) return;
        for (int i = 0; i < CHUNKS_PER_TICK && sentBytes < now.bytes().length; i++) {
            int end = Math.min(now.bytes().length, sentBytes + BlueprintUploads.CHUNK_BYTES);
            PacketDistributor.sendToServer(new BuildOrderPayloads.UploadChunk(now.uploadId(),
                    Arrays.copyOfRange(now.bytes(), sentBytes, end)));
            sentBytes = end;
        }
        if (sentBytes >= now.bytes().length) {
            PacketDistributor.sendToServer(now.order());
            sending = null;
        }
    }

    /** The server's answer. One that comes after its order was given up is only told: the next order waits for its own. */
    public static void result(BuildOrderPayloads.OrderResult answer) {
        if (waiting != null && waitingId == answer.uploadId()) {
            finish(answer.ok(), answer.message().getString(), answer.order());
        } else {
            notice(answer.ok(), answer.message().getString());
        }
    }

    /** The answer to a desk button: on the open desk, else over the hotbar. */
    public static void notice(boolean ok, String message) {
        if (Minecraft.getInstance().screen instanceof BuilderDeskScreen desk) {
            desk.notice(ok, message);
        } else {
            overHotbar(ok, message);
        }
    }

    /** Said over the hotbar, for when no desk is open to say it. */
    static void overHotbar(boolean ok, String message) {
        Minecraft.getInstance().gui.setOverlayMessage(Component.literal(message)
                .withStyle(ok ? ChatFormatting.GREEN : ChatFormatting.RED), false);
    }

    /**
     * How many of the blueprint's blocks the player carries: plain stacks (as the server takes
     * them) in the main inventory and off hand, each item up to what the blueprint needs, with what goes under it.
     * And what the Builder can make of others you carry: logs do for stairs.
     */
    public static int youCarry(@Nullable BlueprintMaterials.Result materials, @Nullable Stock stock) {
        net.minecraft.client.player.LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || materials == null || materials.total() <= 0) return 0;
        java.util.Map<Item, Integer> needs = materials.items();
        if (stock != null && stock.below() > 0) {
            needs = new java.util.HashMap<>(needs);
            needs.merge(stock.foundation(), stock.below(), Integer::sum);
        }
        java.util.Map<Item, Integer> have = new java.util.HashMap<>();
        for (List<ItemStack> list : List.of(player.getInventory().items, player.getInventory().offhand)) {
            for (ItemStack stack : list) {
                Item item = BuildItems.counted(stack.getItem());
                if (!stack.isEmpty() && needs.containsKey(item)
                        && com.alex.test.village.villagers.builder.project.BuildOrders.plain(stack, stack.getItem())) {
                    have.merge(item, stack.getCount(), Integer::sum);
                }
            }
        }
        int count = 0;
        for (java.util.Map.Entry<Item, Integer> each : have.entrySet()) {
            count += Math.min(each.getValue(), needs.get(each.getKey()));
        }
        return count + (stock == null ? 0 : stock.other());
    }

    private static void finish(boolean ok, String message, @Nullable UUID order) {
        Done done = waiting;
        waiting = null;
        sending = null;
        if (done != null) done.done(ok, message, order);
    }

    // =========================================================================
    // What the storage has
    // =========================================================================

    /** One kind of block of a blueprint: how many it takes, how many of those storage has, and how many of the rest the Builder can make. */
    public record Need(Item item, int needed, int stored, int makes) {
        /** Neither in storage nor to be made. */
        public int missing() {
            return needed - stored - makes;
        }

        public String name() {
            return new ItemStack(item).getHoverName().getString();
        }
    }

    /**
     * The storage against a blueprint, all kinds together: {@code have} (never more of a kind than needed), {@code makes}, and
     * the {@code total}. {@code below} of them go under it on a slope, all of the {@code foundation} kind.
     * {@code other}: so many the Builder could make of something else you carry (stairs of your planks).
     */
    public record Stock(int have, int makes, int total, List<Need> needs, Item foundation, int below, int other) {
        static Stock of(List<Need> needs, Item foundation, int below, int other) {
            int have = 0, makes = 0, total = 0;
            for (Need need : needs) {
                have += need.stored();
                makes += need.makes();
                total += need.needed();
            }
            return new Stock(have, makes, total, List.copyOf(needs), foundation, below, other);
        }

        /** Storage has every block as it is. */
        public boolean enough() {
            return have >= total;
        }

        /** Nothing has to be brought: the Builder can make what storage lacks. */
        public boolean covered() {
            return have + makes >= total;
        }

        /** "Missing: 80 Cobblestone, 50 Glass and 3 more", or null when nothing is. */
        @Nullable
        public String missingLine() {
            List<Need> missing = needs.stream().filter(need -> need.missing() > 0).toList();
            if (missing.isEmpty()) return null;
            int shown = Math.min(3, missing.size());
            StringBuilder out = new StringBuilder();
            for (int i = 0; i < shown; i++) {
                out.append(i > 0 ? ", " : "").append(Tr.s("screen.dynamicvillages.builder_desk.amount_of", "%s %s", BuilderWords.n(missing.get(i).missing()), missing.get(i).name()));
            }
            return missing.size() > shown ? Tr.s("screen.dynamicvillages.builder_desk.missing_more", "Missing: %s and %s more", out, missing.size() - shown) : Tr.s("screen.dynamicvillages.builder_desk.missing", "Missing: %s", out);
        }
    }

    /** One question about a blueprint's blocks. More than one message has room for go out in several, answered in any order. */
    private static final class Asked {
        final List<Item> items;
        final BlueprintMaterials.Result needed;
        final java.util.function.Consumer<Stock> answer;
        final int below;
        final int[] counts, makes;
        Item foundation = Items.DIRT;
        int open, other;

        Asked(BlueprintMaterials.Result needed, int below, java.util.function.Consumer<Stock> answer) {
            // The two a foundation can be of come first: the server picks one, and both have to be in the first message.
            java.util.Set<Item> items = new java.util.LinkedHashSet<>();
            if (below > 0) items.addAll(List.of(Items.COBBLESTONE, Items.DIRT));
            items.addAll(needed.items().keySet());
            this.items = List.copyOf(items);
            this.needed = needed;
            this.below = below;
            this.answer = answer;
            this.counts = new int[items.size()];
            this.makes = new int[items.size()];
        }
    }

    /** One message of a question: the items from {@code from} on, {@code count} of them. */
    private record AskedPart(Asked asked, int from, int count) {}

    private static final java.util.Map<Integer, AskedPart> ASKED = new java.util.HashMap<>();
    private static int nextRequestId = 1;

    /**
     * Asks the server what the village storage has of this blueprint's blocks, and what the Builder can make of the rest.
     * {@code below}: so many more go under it on a slope.
     */
    public static void stock(int villagerId, BlueprintMaterials.Result needed, int below, java.util.function.Consumer<Stock> answer) {
        Asked asked = new Asked(needed, below, answer);
        if (ASKED.size() > 64) ASKED.clear();
        for (int from = 0; from < asked.items.size(); from += BuildOrderPayloads.MAX_KINDS) {
            int count = Math.min(BuildOrderPayloads.MAX_KINDS, asked.items.size() - from);
            List<net.minecraft.resources.ResourceLocation> keys = new java.util.ArrayList<>(count);
            int[] amounts = new int[count];
            for (Item item : asked.items.subList(from, from + count)) {
                amounts[keys.size()] = needed.items().getOrDefault(item, 0);
                keys.add(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item));
            }
            int id = nextRequestId++;
            asked.open++;
            ASKED.put(id, new AskedPart(asked, from, count));
            PacketDistributor.sendToServer(new BuildOrderPayloads.MaterialsRequest(id, villagerId, keys, amounts, from == 0 ? below : 0));
        }
    }

    public static void materialsReply(BuildOrderPayloads.MaterialsReply reply) {
        AskedPart part = ASKED.remove(reply.requestId());
        // Another length: the Builder can't be asked now. Then the whole question stays without an answer.
        if (part == null || reply.counts().length != part.count() || reply.makes().length != part.count()) return;
        Asked asked = part.asked();
        System.arraycopy(reply.counts(), 0, asked.counts, part.from(), part.count());
        System.arraycopy(reply.makes(), 0, asked.makes, part.from(), part.count());
        if (part.from() == 0 && reply.cobblestone()) asked.foundation = Items.COBBLESTONE;
        asked.other += reply.other();
        if (--asked.open > 0) return;
        List<Need> needs = new java.util.ArrayList<>(asked.items.size());
        for (int i = 0; i < asked.counts.length; i++) {
            Item item = asked.items.get(i);
            int need = asked.needed.items().getOrDefault(item, 0) + (item == asked.foundation ? asked.below : 0);
            if (need <= 0) continue;
            int stored = Math.min(need, asked.counts[i]);
            needs.add(new Need(item, need, stored, Math.min(need - stored, asked.makes[i])));
        }
        asked.answer.accept(Stock.of(needs, asked.foundation, asked.below, asked.other));
    }

    /** The answer to the Projects tab's Blocks list. */
    public static void orderBlocks(BuildOrderPayloads.OrderBlocksReply reply) {
        if (Minecraft.getInstance().screen instanceof BuilderDeskScreen desk) desk.orderBlocks(reply);
    }

    /** The Projects tab's rows for the open desk. */
    public static void projects(int containerId, List<BuildOrderPayloads.ProjectRow> rows,
                                List<BuildOrderPayloads.GivenRow> given, String freeBy) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.player != null && minecraft.player.containerMenu instanceof BuilderDeskMenu desk
                && desk.containerId == containerId) {
            desk.setProjects(rows, given);
            desk.setFreeBy(freeBy);
        }
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        waiting = null;
        sending = null;
        ASKED.clear();
    }
}
