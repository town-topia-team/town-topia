package com.alex.test.village.cartography;

import com.alex.test.Config;
import com.alex.test.town.MayorShop;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.cartographer.CartographerBalance;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import com.alex.test.util.Legacy;

/**
 * The border as the map window shows it.
 *
 * @param chunks  how far it reaches now, in chunks each way
 * @param locked  how far the owner's claim protects, 0 without a claim
 * @param emeralds the village's emeralds the player carries
 * @param offers  the next steps up, smallest first; a price of 0 is free
 * @param to      the size ordered
 * @param hours   in-game hours until this stage ends at the latest
 * @param spots   where posts go now, with what became of each
 * @param posts   the posts that stand (x, z, ...)
 */
public record BorderView(int chunks, int locked, int emeralds, List<Offer> offers, BorderOrder.Stage stage, int to, int hours,
                         List<Place> spots, int[] posts) {

    public static final BorderView NONE = new BorderView(0, 0, 0, List.of(), BorderOrder.Stage.NONE, 0, 0, List.of(), new int[0]);

    /** A size of border, what it costs here now and the level it needs. */
    public record Offer(int size, int price, int level) {}

    public record Place(int x, int z, BorderOrder.Mark mark) {}

    public static BorderView of(ServerPlayer player, VillageManager village, ServerLevel level) {
        BorderOrder order = village.mapOrders().border();
        int now = village.getGraphChunkRadius();
        List<Offer> offers = new ArrayList<>();
        // The next steps: more than three don't fit the side, and nobody plans further.
        int first = now + 1;
        for (int size = first; size <= Math.min(first + 2, Config.villageSizeMax()); size++) {
            offers.add(new Offer(size, BorderPosts.price(village, size), CartographerBalance.borderLevel(size)));
        }
        List<Place> spots = new ArrayList<>();
        for (BorderOrder.Spot spot : order.spots()) spots.add(new Place(spot.x, spot.z, spot.mark()));
        int[] posts = new int[order.posts().size() * 2];
        for (int i = 0; i < order.posts().size(); i++) {
            BlockPos foot = BlockPos.of(order.posts().get(i));
            posts[i * 2] = foot.getX();
            posts[i * 2 + 1] = foot.getZ();
        }
        int hours = order.stage() == BorderOrder.Stage.NONE ? 0
                : (int) Math.max(1, (order.until() - level.getGameTime() + 999) / 1000);
        return new BorderView(now, village.claim().hasOwner() ? village.lockReachChunks() : 0,
                MayorShop.villageEmeralds(player.getInventory(), village), offers, order.stage(), order.to(), hours, spots, posts);
    }

    public int count(BorderOrder.Mark mark) {
        int count = 0;
        for (Place place : spots) if (place.mark() == mark) count++;
        return count;
    }

    public void write(FriendlyByteBuf buf) {
        buf.writeVarInt(chunks);
        buf.writeVarInt(locked);
        buf.writeVarInt(emeralds);
        Legacy.writeCollection(buf, offers, (b, offer) -> {
            b.writeVarInt(offer.size());
            b.writeVarInt(offer.price());
            b.writeVarInt(offer.level());
        });
        buf.writeEnum(stage);
        buf.writeVarInt(to);
        buf.writeVarInt(hours);
        Legacy.writeCollection(buf, spots, (b, place) -> {
            b.writeInt(place.x());
            b.writeInt(place.z());
            b.writeEnum(place.mark());
        });
        buf.writeVarInt(posts.length);
        for (int number : posts) buf.writeInt(number);
    }

    public static BorderView read(FriendlyByteBuf buf) {
        int chunks = buf.readVarInt(), locked = buf.readVarInt(), emeralds = buf.readVarInt();
        List<Offer> offers = Legacy.readList(buf, b -> new Offer(b.readVarInt(), b.readVarInt(), b.readVarInt()));
        BorderOrder.Stage stage = buf.readEnum(BorderOrder.Stage.class);
        int to = buf.readVarInt(), hours = buf.readVarInt();
        List<Place> spots = Legacy.readList(buf, b -> new Place(b.readInt(), b.readInt(), b.readEnum(BorderOrder.Mark.class)));
        int[] posts = new int[Math.min(buf.readVarInt(), 64)];
        for (int i = 0; i < posts.length; i++) posts[i] = buf.readInt();
        return new BorderView(chunks, locked, emeralds, offers, stage, to, hours, spots, posts);
    }
}
