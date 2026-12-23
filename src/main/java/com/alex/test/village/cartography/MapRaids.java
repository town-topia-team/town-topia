package com.alex.test.village.cartography;

import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.guard.behavior.GuardPostRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;

import java.util.List;

/**
 * What the map shows about raids. Before one: only what the village was told (the side, then the camp once it stands).
 * After one: where they came in and where villagers fell. While raiders are about: nothing, that is what lookouts are for.
 *
 * @param from the side a warned raid comes from, 0 north and on clockwise in eighths; -1 for none known
 * @param camp the camp, or empty
 * @param fighting raiders are about now
 * @param last the last raid in a line, empty for none yet
 */
public record MapRaids(int from, List<Spot> camp, boolean fighting, Component last, List<Spot> ways, List<Spot> fallen,
                       List<Spot> posts) {

    public static final MapRaids NOTHING = new MapRaids(-1, List.of(), false, Component.empty(), List.of(), List.of(), List.of());

    public record Spot(int x, int z) {
        public static List<Spot> of(List<BlockPos> places) {
            return places.stream().map(pos -> new Spot(pos.getX(), pos.getZ())).toList();
        }
    }

    public static MapRaids look(ServerLevel level, VillageManager village) {
        return village.raids().forMap(Spot.of(GuardPostRegistry.get(level).validPostPositions(level, village)).stream()
                .sorted(java.util.Comparator.comparingInt(Spot::x).thenComparingInt(Spot::z)).toList());
    }

    /** Whether there is a raid to be ready for. */
    public boolean coming() { return from >= 0 || !camp.isEmpty(); }

    public void write(FriendlyByteBuf buf) {
        buf.writeByte(from);
        spots(buf, camp);
        buf.writeBoolean(fighting);
        com.alex.test.network.compat.ByteBufCodecs.COMPONENT.encode(buf, last);
        spots(buf, ways);
        spots(buf, fallen);
        spots(buf, posts);
    }

    public static MapRaids read(FriendlyByteBuf buf) {
        return new MapRaids(buf.readByte(), spots(buf), buf.readBoolean(), com.alex.test.network.compat.ByteBufCodecs.COMPONENT.decode(buf),
                spots(buf), spots(buf), spots(buf));
    }

    private static void spots(FriendlyByteBuf buf, List<Spot> spots) {
        buf.writeCollection(spots, (b, spot) -> {
            b.writeInt(spot.x());
            b.writeInt(spot.z());
        });
    }

    private static List<Spot> spots(FriendlyByteBuf buf) {
        return buf.readList(b -> new Spot(b.readInt(), b.readInt()));
    }
}
