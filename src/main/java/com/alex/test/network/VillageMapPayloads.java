package com.alex.test.network;

import com.alex.test.DynamicVillages;
import com.alex.test.ui.VillageMapMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.cartography.BorderPosts;
import com.alex.test.village.cartography.FindMap;
import com.alex.test.village.cartography.MapAreas;
import com.alex.test.village.cartography.MapDrawing;
import com.alex.test.village.cartography.MapOrders;
import com.alex.test.village.cartography.MapPatrols;
import com.alex.test.village.cartography.MapRaids;
import com.alex.test.village.cartography.MapRoads;
import com.alex.test.village.cartography.MapStatus;
import com.alex.test.village.cartography.MapTrip;
import com.alex.test.village.cartography.VillageTrips;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

import java.util.List;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.Function;
import com.alex.test.util.Legacy;

/** The village map window's packets. */
public final class VillageMapPayloads {
    private VillageMapPayloads() {}

    /** Server: who draws the map, how far it is, what this player may do. */
    public record Status(UUID villageId, MapStatus status) implements CustomPacketPayload {
        public static final Type<Status> TYPE = typeOf("village_map_status");
        public static final StreamCodec<FriendlyByteBuf, Status> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); it.status().write(buf); },
                buf -> new Status(buf.readUUID(), MapStatus.read(buf)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server: some chunks of ground, packed ({@link VillageMapMenu#applyGround}). */
    public record GroundPart(UUID villageId, byte[] packed) implements CustomPacketPayload {
        public static final Type<GroundPart> TYPE = typeOf("village_map_ground");
        public static final StreamCodec<FriendlyByteBuf, GroundPart> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeByteArray(it.packed()); },
                buf -> new GroundPart(buf.readUUID(), buf.readByteArray()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server: buildings, fields and trees, packed ({@link VillageMapMenu#applyLayers}). */
    public record Layers(UUID villageId, byte[] packed) implements CustomPacketPayload {
        public static final Type<Layers> TYPE = typeOf("village_map_layers");
        public static final StreamCodec<FriendlyByteBuf, Layers> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeByteArray(it.packed()); },
                buf -> new Layers(buf.readUUID(), buf.readByteArray()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server: how often villagers cross each block, packed ({@link VillageMapMenu#applyTrails}). */
    public record Trails(UUID villageId, byte[] packed) implements CustomPacketPayload {
        public static final Type<Trails> TYPE = typeOf("village_map_trails");
        public static final StreamCodec<FriendlyByteBuf, Trails> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeByteArray(it.packed()); },
                buf -> new Trails(buf.readUUID(), buf.readByteArray()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server: what is drawn on the map. */
    public record Orders(UUID villageId, List<MapAreas.Area> areas) implements CustomPacketPayload {
        public static final Type<Orders> TYPE = typeOf("village_map_orders");
        public static final StreamCodec<FriendlyByteBuf, Orders> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); MapOrders.writeAreas(buf, it.areas()); },
                buf -> new Orders(buf.readUUID(), MapOrders.readAreas(buf)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server: what became of a drawing, in words. */
    public record Said(UUID villageId, boolean good, Component text) implements CustomPacketPayload {
        public static final Type<Said> TYPE = typeOf("village_map_said");
        public static final StreamCodec<RegistryFriendlyByteBuf, Said> CODEC = StreamCodec.composite(
                UUIDUtil.STREAM_CODEC, Said::villageId, ByteBufCodecs.BOOL, Said::good,
                ComponentSerialization.STREAM_CODEC, Said::text, Said::new);
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Player: a box drawn with one of the area tools, corner to corner in blocks. */
    public record DrawArea(UUID villageId, MapAreas.Kind kind, int x1, int z1, int x2, int z2) implements CustomPacketPayload {
        public static final Type<DrawArea> TYPE = typeOf("village_map_draw_area");
        public static final StreamCodec<FriendlyByteBuf, DrawArea> CODEC = codec(
                (buf, it) -> {
                    buf.writeUUID(it.villageId());
                    buf.writeEnum(it.kind());
                    buf.writeInt(it.x1());
                    buf.writeInt(it.z1());
                    buf.writeInt(it.x2());
                    buf.writeInt(it.z2());
                },
                buf -> new DrawArea(buf.readUUID(), buf.readEnum(MapAreas.Kind.class), buf.readInt(), buf.readInt(), buf.readInt(), buf.readInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Player: rub one thing out. */
    public record Erase(UUID villageId, MapDrawing.Thing thing, int id) implements CustomPacketPayload {
        public static final Type<Erase> TYPE = typeOf("village_map_erase");
        public static final StreamCodec<FriendlyByteBuf, Erase> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeEnum(it.thing()); buf.writeVarInt(it.id()); },
                buf -> new Erase(buf.readUUID(), buf.readEnum(MapDrawing.Thing.class), buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Player: this farmer works the clicked field first, or no longer does. */
    public record MainFarmer(UUID villageId, UUID field, UUID farmer, boolean first, int x, int z) implements CustomPacketPayload {
        public static final Type<MainFarmer> TYPE = typeOf("village_map_main_farmer");
        public static final StreamCodec<FriendlyByteBuf, MainFarmer> CODEC = codec(
                (buf, it) -> {
                    buf.writeUUID(it.villageId());
                    buf.writeUUID(it.field());
                    buf.writeUUID(it.farmer());
                    buf.writeBoolean(it.first());
                    buf.writeInt(it.x());
                    buf.writeInt(it.z());
                },
                buf -> new MainFarmer(buf.readUUID(), buf.readUUID(), buf.readUUID(), buf.readBoolean(), buf.readInt(), buf.readInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server: what the map shows about raids. */
    public record Raids(UUID villageId, MapRaids raids) implements CustomPacketPayload {
        public static final Type<Raids> TYPE = typeOf("village_map_raids");
        public static final StreamCodec<RegistryFriendlyByteBuf, Raids> CODEC = StreamCodec.of(
                (buf, it) -> { buf.writeUUID(it.villageId()); it.raids().write(buf); },
                buf -> new Raids(buf.readUUID(), MapRaids.read(buf)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server: the days there are old maps of, oldest first. */
    public record Days(UUID villageId, List<Long> days) implements CustomPacketPayload {
        public static final Type<Days> TYPE = typeOf("village_map_days");
        public static final StreamCodec<FriendlyByteBuf, Days> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); Legacy.writeCollection(buf, it.days(), FriendlyByteBuf::writeVarLong); },
                buf -> new Days(buf.readUUID(), Legacy.readList(buf, FriendlyByteBuf::readVarLong)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Player: the old map of a day, please. */
    public record AskPage(UUID villageId, long day) implements CustomPacketPayload {
        public static final Type<AskPage> TYPE = typeOf("village_map_ask_page");
        public static final StreamCodec<FriendlyByteBuf, AskPage> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeVarLong(it.day()); },
                buf -> new AskPage(buf.readUUID(), buf.readVarLong()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server: that old map, packed; empty when it can't be read. */
    public record Page(UUID villageId, long day, byte[] packed) implements CustomPacketPayload {
        public static final Type<Page> TYPE = typeOf("village_map_page");
        public static final StreamCodec<FriendlyByteBuf, Page> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeVarLong(it.day()); buf.writeByteArray(it.packed()); },
                buf -> new Page(buf.readUUID(), buf.readVarLong(), buf.readByteArray()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Player: a copy of the map to take along. */
    public record Copy(UUID villageId) implements CustomPacketPayload {
        public static final Type<Copy> TYPE = typeOf("village_map_copy");
        public static final StreamCodec<FriendlyByteBuf, Copy> CODEC = codec(
                (buf, it) -> buf.writeUUID(it.villageId()), buf -> new Copy(buf.readUUID()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server: the guard patrols and who walks them, packed ({@link VillageMapMenu#applyPatrols}). */
    public record Patrols(UUID villageId, byte[] packed) implements CustomPacketPayload {
        public static final Type<Patrols> TYPE = typeOf("village_map_patrols");
        public static final StreamCodec<FriendlyByteBuf, Patrols> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeByteArray(it.packed()); },
                buf -> new Patrols(buf.readUUID(), buf.readByteArray()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Player: a line drawn with the Patrol tool, corner by corner. */
    public record DrawPatrol(UUID villageId, int[] places) implements CustomPacketPayload {
        public static final Type<DrawPatrol> TYPE = typeOf("village_map_draw_patrol");
        public static final StreamCodec<FriendlyByteBuf, DrawPatrol> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); MapPatrols.writePlaces(buf, it.places()); },
                buf -> new DrawPatrol(buf.readUUID(), MapPatrols.readPlaces(buf)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Player: this guard walks that patrol, or no longer does. */
    public record Walker(UUID villageId, UUID guard, int patrol, boolean walks) implements CustomPacketPayload {
        public static final Type<Walker> TYPE = typeOf("village_map_walker");
        public static final StreamCodec<FriendlyByteBuf, Walker> CODEC = codec(
                (buf, it) -> {
                    buf.writeUUID(it.villageId());
                    buf.writeUUID(it.guard());
                    buf.writeVarInt(it.patrol());
                    buf.writeBoolean(it.walks());
                },
                buf -> new Walker(buf.readUUID(), buf.readUUID(), buf.readVarInt(), buf.readBoolean()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server: the roads and what storage has for them, packed ({@link VillageMapMenu#applyRoads}). */
    public record Roads(UUID villageId, byte[] packed) implements CustomPacketPayload {
        public static final Type<Roads> TYPE = typeOf("village_map_roads");
        public static final StreamCodec<FriendlyByteBuf, Roads> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeByteArray(it.packed()); },
                buf -> new Roads(buf.readUUID(), buf.readByteArray()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Player: a line drawn with the Road tool, corner by corner. */
    public record DrawRoad(UUID villageId, MapRoads.Kind kind, int wide, int[] places) implements CustomPacketPayload {
        public static final Type<DrawRoad> TYPE = typeOf("village_map_draw_road");
        public static final StreamCodec<FriendlyByteBuf, DrawRoad> CODEC = codec(
                (buf, it) -> {
                    buf.writeUUID(it.villageId());
                    buf.writeEnum(it.kind());
                    buf.writeVarInt(it.wide());
                    MapPatrols.writePlaces(buf, it.places());
                },
                buf -> new DrawRoad(buf.readUUID(), buf.readEnum(MapRoads.Kind.class), buf.readVarInt(), MapPatrols.readPlaces(buf)));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Player: the path under this click is a road from now on. */
    public record TakePath(UUID villageId, int x, int z) implements CustomPacketPayload {
        public static final Type<TakePath> TYPE = typeOf("village_map_take_path");
        public static final StreamCodec<FriendlyByteBuf, TakePath> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeInt(it.x()); buf.writeInt(it.z()); },
                buf -> new TakePath(buf.readUUID(), buf.readInt(), buf.readInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server: how far the border reaches, what a bigger one costs, and how far an order is. */
    public record Border(UUID villageId, byte[] packed) implements CustomPacketPayload {
        public static final Type<Border> TYPE = typeOf("village_map_border");
        public static final StreamCodec<FriendlyByteBuf, Border> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeByteArray(it.packed()); },
                buf -> new Border(buf.readUUID(), buf.readByteArray()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Player: grow the village to this many chunks each way, or call the order off with a 0. */
    public record OrderBorder(UUID villageId, int chunks) implements CustomPacketPayload {
        public static final Type<OrderBorder> TYPE = typeOf("village_map_order_border");
        public static final StreamCodec<FriendlyByteBuf, OrderBorder> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeVarInt(it.chunks()); },
                buf -> new OrderBorder(buf.readUUID(), buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server: the world outside, every place found there and the trip of now, packed. */
    public record World(UUID villageId, byte[] packed) implements CustomPacketPayload {
        public static final Type<World> TYPE = typeOf("village_map_world");
        public static final StreamCodec<FriendlyByteBuf, World> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeByteArray(it.packed()); },
                buf -> new World(buf.readUUID(), buf.readByteArray()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Player: send the Cartographer out to look for this, or call the trip off. */
    public record OrderTrip(UUID villageId, MapTrip.Goal goal, boolean go) implements CustomPacketPayload {
        public static final Type<OrderTrip> TYPE = typeOf("village_map_order_trip");
        public static final StreamCodec<FriendlyByteBuf, OrderTrip> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeEnum(it.goal()); buf.writeBoolean(it.go()); },
                buf -> new OrderTrip(buf.readUUID(), buf.readEnum(MapTrip.Goal.class), buf.readBoolean()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Player: the map of the way to this find, please. */
    public record TakeFindMap(UUID villageId, int find) implements CustomPacketPayload {
        public static final Type<TakeFindMap> TYPE = typeOf("village_map_take_find_map");
        public static final StreamCodec<FriendlyByteBuf, TakeFindMap> CODEC = codec(
                (buf, it) -> { buf.writeUUID(it.villageId()); buf.writeVarInt(it.find()); },
                buf -> new TakeFindMap(buf.readUUID(), buf.readVarInt()));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    /** Server: where the villagers are now. */
    public record Dots(UUID villageId, List<VillageMapMenu.Dot> dots) implements CustomPacketPayload {
        public static final Type<Dots> TYPE = typeOf("village_map_dots");
        public static final StreamCodec<FriendlyByteBuf, Dots> CODEC = codec(
                (buf, it) -> {
                    buf.writeUUID(it.villageId());
                    Legacy.writeCollection(buf, it.dots(), (b, dot) -> {
                        b.writeVarInt(dot.entityId());
                        b.writeUtf(dot.name());
                        b.writeVarInt(dot.job().ordinal());
                        b.writeInt(dot.x());
                        b.writeInt(dot.z());
                    });
                },
                buf -> new Dots(buf.readUUID(), Legacy.readList(buf, b -> new VillageMapMenu.Dot(b.readVarInt(), b.readUtf(),
                        Profession.fromNetworkId(b.readVarInt()), b.readInt(), b.readInt()))));
        @Override public Type<? extends CustomPacketPayload> type() { return TYPE; }
    }

    public static void register(PayloadRegistrar registrar) {
        toScreen(registrar, Status.TYPE, Status.CODEC, Status::villageId, (menu, it) -> menu.applyStatus(it.status()));
        toScreen(registrar, GroundPart.TYPE, GroundPart.CODEC, GroundPart::villageId, (menu, it) -> menu.applyGround(it.packed()));
        toScreen(registrar, Layers.TYPE, Layers.CODEC, Layers::villageId, (menu, it) -> menu.applyLayers(it.packed()));
        toScreen(registrar, Trails.TYPE, Trails.CODEC, Trails::villageId, (menu, it) -> menu.applyTrails(it.packed()));
        toScreen(registrar, Orders.TYPE, Orders.CODEC, Orders::villageId, (menu, it) -> menu.applyOrders(it.areas()));
        toScreen(registrar, Said.TYPE, Said.CODEC, Said::villageId, (menu, it) -> menu.applyAnswer(it.good(), it.text()));
        toScreen(registrar, Dots.TYPE, Dots.CODEC, Dots::villageId, (menu, it) -> menu.applyDots(it.dots()));
        toScreen(registrar, Raids.TYPE, Raids.CODEC, Raids::villageId, (menu, it) -> menu.applyRaids(it.raids()));
        toScreen(registrar, Days.TYPE, Days.CODEC, Days::villageId, (menu, it) -> menu.applyDays(it.days()));
        toScreen(registrar, Page.TYPE, Page.CODEC, Page::villageId, (menu, it) -> menu.applyPage(it.day(), it.packed()));
        toScreen(registrar, Patrols.TYPE, Patrols.CODEC, Patrols::villageId, (menu, it) -> menu.applyPatrols(it.packed()));
        toScreen(registrar, Roads.TYPE, Roads.CODEC, Roads::villageId, (menu, it) -> menu.applyRoads(it.packed()));
        fromScreen(registrar, DrawRoad.TYPE, DrawRoad.CODEC, DrawRoad::villageId, (player, village, it) ->
                tooSoon(player) ? null : MapDrawing.road(player, village, it.kind(), it.wide(), it.places()));
        fromScreen(registrar, TakePath.TYPE, TakePath.CODEC, TakePath::villageId, (player, village, it) ->
                tooSoon(player) ? null : MapDrawing.takePath(player, village, it.x(), it.z()));
        toScreen(registrar, Border.TYPE, Border.CODEC, Border::villageId, (menu, it) -> menu.applyBorder(it.packed()));
        fromScreen(registrar, OrderBorder.TYPE, OrderBorder.CODEC, OrderBorder::villageId, (player, village, it) ->
                it.chunks() == 0 ? BorderPosts.cancel(player, village) : BorderPosts.order(player, village, it.chunks()));
        toScreen(registrar, World.TYPE, World.CODEC, World::villageId, (menu, it) -> menu.applyWorld(it.packed()));
        fromScreen(registrar, OrderTrip.TYPE, OrderTrip.CODEC, OrderTrip::villageId, (player, village, it) ->
                it.go() ? VillageTrips.order(player, village, it.goal()) : VillageTrips.callOff(player, village));
        fromScreen(registrar, TakeFindMap.TYPE, TakeFindMap.CODEC, TakeFindMap::villageId, (player, village, it) -> FindMap.take(player, village, it.find()));
        fromScreen(registrar, DrawPatrol.TYPE, DrawPatrol.CODEC, DrawPatrol::villageId, (player, village, it) ->
                MapDrawing.patrol(player, village, it.places()));
        fromScreen(registrar, Walker.TYPE, Walker.CODEC, Walker::villageId, (player, village, it) ->
                MapDrawing.walker(player, village, it.guard(), it.patrol(), it.walks()));
        fromScreen(registrar, AskPage.TYPE, AskPage.CODEC, AskPage::villageId, (player, village, it) -> {
            if (player.containerMenu instanceof VillageMapMenu menu) menu.sendPage(player, it.day());
            return null;
        });
        fromScreen(registrar, Copy.TYPE, Copy.CODEC, Copy::villageId, (player, village, it) -> MapDrawing.copy(player, village));
        fromScreen(registrar, DrawArea.TYPE, DrawArea.CODEC, DrawArea::villageId, (player, village, it) ->
                MapDrawing.area(player, village, it.kind(), it.x1(), it.z1(), it.x2(), it.z2()));
        fromScreen(registrar, Erase.TYPE, Erase.CODEC, Erase::villageId, (player, village, it) ->
                MapDrawing.erase(player, village, it.thing(), it.id()));
        fromScreen(registrar, MainFarmer.TYPE, MainFarmer.CODEC, MainFarmer::villageId, (player, village, it) ->
                MapDrawing.mainFarmer(player, village, it.field(), it.farmer(), it.first(), it.x(), it.z()));
    }

    /** A drawing from a player's open map window: checked, done, and answered in the window. */
    private static <T extends CustomPacketPayload> void fromScreen(PayloadRegistrar registrar, CustomPacketPayload.Type<T> type,
                                                                   StreamCodec<FriendlyByteBuf, T> codec, Function<T, UUID> village,
                                                                   Drawing<T> drawing) {
        registrar.playToServer(type, codec, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (!(ctx.player() instanceof ServerPlayer player) || !(player.containerMenu instanceof VillageMapMenu menu)
                    || !menu.villageId().equals(village.apply(payload))) return;
            VillageManager manager = menu.villageFor(player);
            if (manager == null) return;
            MapDrawing.Answer answer = drawing.on(player, manager, payload);
            if (answer != null) PacketDistributor.sendToPlayer(player, new Said(menu.villageId(), answer.good(), answer.text()));
        }));
    }

    /** Looking at the ground for a road is a lot of work: nobody draws two within a moment, only a changed game does. */
    private static boolean tooSoon(ServerPlayer player) {
        return player.containerMenu instanceof VillageMapMenu menu && !menu.mayLookForRoad(player.level().getGameTime());
    }

    private interface Drawing<T> {
        MapDrawing.Answer on(ServerPlayer player, VillageManager village, T payload);
    }

    /** A message for the open map window of its village; the menu is common code, so no client class is needed. */
    private static <T extends CustomPacketPayload> void toScreen(PayloadRegistrar registrar, CustomPacketPayload.Type<T> type,
                                                                 StreamCodec<? super RegistryFriendlyByteBuf, T> codec, Function<T, UUID> village,
                                                                 BiConsumer<VillageMapMenu, T> apply) {
        registrar.playToClient(type, codec, (payload, ctx) -> ctx.enqueueWork(() -> {
            if (ctx.player() != null && ctx.player().containerMenu instanceof VillageMapMenu menu
                    && menu.villageId().equals(village.apply(payload))) {
                apply.accept(menu, payload);
            }
        }));
    }

    private static <T extends CustomPacketPayload> CustomPacketPayload.Type<T> typeOf(String path) {
        return new CustomPacketPayload.Type<>(Identifier.fromNamespaceAndPath(DynamicVillages.MODID, path));
    }

    private static <T> StreamCodec<FriendlyByteBuf, T> codec(BiConsumer<FriendlyByteBuf, T> write, Function<FriendlyByteBuf, T> read) {
        return new StreamCodec<>() {
            @Override public T decode(FriendlyByteBuf buf) { return read.apply(buf); }
            @Override public void encode(FriendlyByteBuf buf, T payload) { write.accept(buf, payload); }
        };
    }
}
