package com.alex.test.village.cartography;

import com.alex.test.village.VillageManager;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import com.alex.test.util.Legacy;

/**
 * The world outside the village as the map window shows it: every place a trip found, and how the trip of now stands.
 *
 * @param goal  what the trip looks for, null while nobody is on one or packs for one
 * @param who   who is away
 * @param days  days until he is back, 0 for today
 * @param waits why he has not left yet
 * @param stock what the village has of each of {@link VillageTrips#SUPPLIES}
 * @param here  one bit for each kind of place this world can have
 * @param last  how the trip before ended
 */
public record WorldView(List<MapTrip.Find> finds, MapTrip.Stage stage, @Nullable MapTrip.Goal goal, String who, int days,
                        Waits waits, int[] stock, int here, @Nullable MapTrip.Last last) {

    public static final WorldView NONE = new WorldView(List.of(), MapTrip.Stage.HOME, null, "", 0, Waits.NOTHING,
            new int[VillageTrips.SUPPLIES.size()], 0, null);

    /** What an ordered trip waits for. */
    public enum Waits { NOTHING, NOBODY, LEVEL, SWITCHED_OFF, RAID, SUPPLIES, MORNING }

    /** For whoever may use the village; {@code draws}: the storage is counted only for one who can send him. */
    public static WorldView of(VillageManager village, ServerLevel level, boolean draws) {
        MapTrip trip = village.mapOrders().trip();
        int[] stock = new int[VillageTrips.SUPPLIES.size()];
        if (draws && trip.stage() != MapTrip.Stage.AWAY) {
            for (int i = 0; i < stock.length; i++) stock[i] = VillageTrips.stored(village, level, VillageTrips.SUPPLIES.get(i).item());
        }
        int days = trip.stage() != MapTrip.Stage.AWAY ? 0
                : (int) Math.max(0, Math.floorDiv(trip.dueAt(), MapTrip.DAY) - Math.floorDiv(VillageTrips.now(level), MapTrip.DAY));
        int here = 0;
        for (MapTrip.Goal goal : MapTrip.Goal.values()) if (WorldSearch.isPossible(level, goal)) here |= 1 << goal.ordinal();
        return new WorldView(List.copyOf(trip.finds()), trip.stage(), trip.goal(), trip.whoName(), days,
                trip.stage() == MapTrip.Stage.ORDERED ? VillageTrips.waits(village, level) : Waits.NOTHING, stock, here, trip.last());
    }

    public boolean has(MapTrip.Goal goal) { return (here & 1 << goal.ordinal()) != 0; }

    @Nullable
    public MapTrip.Find find(int id) {
        for (MapTrip.Find find : finds) if (find.id() == id) return find;
        return null;
    }

    public void write(FriendlyByteBuf buf) {
        Legacy.writeCollection(buf, finds, (b, find) -> {
            b.writeVarInt(find.id());
            b.writeEnum(find.goal());
            b.writeInt(find.x());
            b.writeInt(find.z());
            b.writeVarLong(find.day());
            b.writeUtf(find.finder());
            b.writeBoolean(find.mapTaken());
        });
        buf.writeEnum(stage);
        buf.writeBoolean(goal != null);
        if (goal != null) buf.writeEnum(goal);
        buf.writeUtf(who);
        buf.writeVarInt(days);
        buf.writeEnum(waits);
        buf.writeVarIntArray(stock);
        buf.writeVarInt(here);
        buf.writeBoolean(last != null);
        if (last != null) {
            buf.writeEnum(last.goal());
            buf.writeVarInt(last.find());
            buf.writeVarLong(last.day());
        }
    }

    public static WorldView read(FriendlyByteBuf buf) {
        List<MapTrip.Find> finds = Legacy.readList(buf, b -> new MapTrip.Find(b.readVarInt(), b.readEnum(MapTrip.Goal.class),
                b.readInt(), b.readInt(), b.readVarLong(), b.readUtf(), b.readBoolean()));
        MapTrip.Stage stage = buf.readEnum(MapTrip.Stage.class);
        MapTrip.Goal goal = buf.readBoolean() ? buf.readEnum(MapTrip.Goal.class) : null;
        String who = buf.readUtf();
        int days = buf.readVarInt();
        Waits waits = buf.readEnum(Waits.class);
        int[] stock = buf.readVarIntArray();
        int here = buf.readVarInt();
        MapTrip.Last last = buf.readBoolean() ? new MapTrip.Last(buf.readEnum(MapTrip.Goal.class), buf.readVarInt(), buf.readVarLong()) : null;
        return new WorldView(finds, stage, goal, who, days, waits,
                stock.length == VillageTrips.SUPPLIES.size() ? stock : new int[VillageTrips.SUPPLIES.size()], here, last);
    }
}
