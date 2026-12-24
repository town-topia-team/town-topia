package com.alex.test.village.cartography;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.villagers.guard.settings.GuardSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import com.alex.test.util.Legacy;

/** The patrols on the village map for the window: which stops can be reached, and what each guard does. Friends only. */
public record MapPatrols(List<Drawn> patrols, List<Watch> guards) {

    public static final MapPatrols NONE = new MapPatrols(List.of(), List.of());

    /** A patrol and, stop by stop, whether anybody gets there. */
    public record Drawn(PatrolRoutes.Route route, boolean[] reached) {
        public int unreached() {
            int count = 0;
            for (boolean good : reached) if (!good) count++;
            return count;
        }
    }

    /** A guard; {@code patrol} is 0 for one who keeps to the guard posts or walks freely. */
    public record Watch(UUID id, String name, int patrol, boolean posts) {}

    public static MapPatrols look(VillageManager village) {
        PatrolRoutes routes = village.mapOrders().patrols();
        List<Drawn> drawn = new ArrayList<>();
        if (!routes.all().isEmpty()) {
            BlockPos hall = village.getBellPos();
            MapGround ground = hall == null ? null : new MapGround(village, hall);
            for (PatrolRoutes.Route route : routes.all()) {
                boolean[] reached = new boolean[route.stops()];
                for (int i = 0; i < reached.length; i++) reached[i] = ground == null || ground.stand(route.stopX(i), route.stopZ(i)) != null;
                drawn.add(new Drawn(route, reached));
            }
        }
        List<Watch> guards = new ArrayList<>();
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || !npc.getProfession().isGuardLike()) continue;
            PatrolRoutes.Route route = routes.routeOf(model.npcId);
            guards.add(new Watch(model.npcId, model.name() == null ? "" : model.name(), route == null ? 0 : route.id(),
                    GuardSettings.of(npc).useGuardPosts()));
        }
        guards.sort(Comparator.comparing(Watch::name).thenComparing(Watch::id));
        return new MapPatrols(List.copyOf(drawn), List.copyOf(guards));
    }

    public void write(FriendlyByteBuf buf) {
        Legacy.writeCollection(buf, patrols, (b, drawn) -> {
            b.writeVarInt(drawn.route().id());
            writeLine(b, drawn.route().line());
            for (boolean good : drawn.reached()) b.writeBoolean(good);
        });
        Legacy.writeCollection(buf, guards, (b, watch) -> {
            b.writeUUID(watch.id());
            b.writeUtf(watch.name());
            b.writeVarInt(watch.patrol());
            b.writeBoolean(watch.posts());
        });
    }

    public static MapPatrols read(FriendlyByteBuf buf) {
        List<Drawn> patrols = Legacy.readList(buf, b -> {
            int id = b.readVarInt();
            PatrolRoutes.Route route = new PatrolRoutes.Route(id, readLine(b));
            boolean[] reached = new boolean[route.stops()];
            for (int i = 0; i < reached.length; i++) reached[i] = b.readBoolean();
            return new Drawn(route, reached);
        });
        return new MapPatrols(patrols, Legacy.readList(buf, b -> new Watch(b.readUUID(), b.readUtf(), b.readVarInt(), b.readBoolean())));
    }

    static void writeLine(FriendlyByteBuf buf, MapLine line) {
        buf.writeVarInt(line.size());
        for (int place : line.places()) buf.writeInt(place);
    }

    static MapLine readLine(FriendlyByteBuf buf) {
        int[] places = readPlaces(buf);
        MapLine line = MapLine.of(places);
        if (line == null) throw new io.netty.handler.codec.DecoderException("a line without two places");
        return line;
    }

    /** The places of a drawn line; more of them than a line may have is refused before any of them is read. */
    public static int[] readPlaces(FriendlyByteBuf buf) {
        int count = buf.readVarInt();
        if (count < 0 || count > MapLine.MOST_CORNERS) throw new io.netty.handler.codec.DecoderException("a line of " + count + " places");
        int[] places = new int[count * 2];
        for (int i = 0; i < places.length; i++) places[i] = buf.readInt();
        return places;
    }

    public static void writePlaces(FriendlyByteBuf buf, int[] places) {
        buf.writeVarInt(places.length / 2);
        for (int place : places) buf.writeInt(place);
    }
}
