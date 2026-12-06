package com.alex.test.compat.maps;

import com.alex.test.DynamicVillages;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Server to client messages for the map mods (Diorama, Xaero's Minimap and World Map, JourneyMap). Registered as
 * optional, so a game whose TownTopia has no map support can still join.
 */
public final class MapPayloads {

    private MapPayloads() {}

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, path);
    }

    /** One village as a player's map shows it. Land is in chunks (inclusive). rank: 0 owner, 1 officer, 2 friend, 3 visitor, 4 hostile */
    public record Village(UUID id, String name, String dimension, BlockPos bell, int minCX, int minCZ, int maxCX, int maxCZ, byte rank,
                          List<String> info, List<Building> buildings) {
        void write(FriendlyByteBuf buf) {
            buf.writeUUID(id);
            put(buf, name, 256);
            put(buf, dimension, 256);
            buf.writeBlockPos(bell);
            buf.writeVarInt(minCX);
            buf.writeVarInt(minCZ);
            buf.writeVarInt(maxCX);
            buf.writeVarInt(maxCZ);
            buf.writeByte(rank);
            writeLines(buf, info);
            List<Building> list = buildings.size() > 512 ? buildings.subList(0, 512) : buildings; // what the reader accepts
            buf.writeVarInt(list.size());
            for (Building b : list) {
                put(buf, b.name(), 128);
                put(buf, b.kind(), 64);
                buf.writeBlockPos(b.pos());
                writeLines(buf, b.people());
            }
        }

        static Village read(FriendlyByteBuf buf) {
            UUID id = buf.readUUID();
            String name = buf.readUtf(256), dim = buf.readUtf(256);
            BlockPos bell = buf.readBlockPos();
            int a = buf.readVarInt(), b = buf.readVarInt(), c = buf.readVarInt(), d = buf.readVarInt();
            byte rank = buf.readByte();
            List<String> info = readLines(buf);
            int n = Math.min(buf.readVarInt(), 512);
            List<Building> buildings = new ArrayList<>(n);
            for (int i = 0; i < n; i++) buildings.add(new Building(buf.readUtf(128), buf.readUtf(64), buf.readBlockPos(), readLines(buf)));
            return new Village(id, name, dim, bell, a, b, c, d, rank, info, buildings);
        }

        public boolean contains(int cx, int cz) {
            return cx >= minCX && cx <= maxCX && cz >= minCZ && cz <= maxCZ;
        }
    }

    /** A finished building on the map, for players who belong to its village. kind = the building's class name; people = who lives or works there. */
    public record Building(String name, String kind, BlockPos pos, List<String> people) {}

    /** Most villages in one {@link Villages} part. */
    static final int PART_SIZE = 128;
    /**
     * Most estimated bytes in one part, well under Minecraft's 1 MiB packet limit: a village the player belongs to
     * carries its buildings and who lives there, so a part of big villages fills up before {@link #PART_SIZE}.
     */
    static final int PART_BYTES = 512 * 1024;

    /**
     * One part of every village this player's map shows: {@code first} starts a new list, {@code last} makes it the
     * map's (replacing the list sent before). Sent in parts so a server showing hundreds of villages never passes the
     * packet size limit (that kicks the player).
     */
    public record Villages(List<Village> villages, boolean first, boolean last) implements CustomPacketPayload {
        public static final Type<Villages> TYPE = new Type<>(id("map_villages"));
        public static final StreamCodec<FriendlyByteBuf, Villages> CODEC = CustomPacketPayload.codec(Villages::write, Villages::read);

        private void write(FriendlyByteBuf buf) {
            buf.writeBoolean(first);
            buf.writeBoolean(last);
            buf.writeVarInt(villages.size());
            for (Village v : villages) v.write(buf);
        }

        private static Villages read(FriendlyByteBuf buf) {
            boolean first = buf.readBoolean();
            boolean last = buf.readBoolean();
            int n = Math.min(buf.readVarInt(), PART_SIZE);
            List<Village> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(Village.read(buf));
            return new Villages(list, first, last);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    public static final byte PIN_RAID = 0, PIN_LOCATE = 1;

    /** A map pin that goes after a while: a raid starting, or a villager found with "Locate villager". */
    public record Pin(byte kind, String name, String dimension, BlockPos pos) implements CustomPacketPayload {
        public static final Type<Pin> TYPE = new Type<>(id("map_pin"));
        public static final StreamCodec<FriendlyByteBuf, Pin> CODEC = CustomPacketPayload.codec(Pin::write, Pin::read);

        private void write(FriendlyByteBuf buf) {
            buf.writeByte(kind);
            put(buf, name, 256);
            put(buf, dimension, 256);
            buf.writeBlockPos(pos);
        }

        private static Pin read(FriendlyByteBuf buf) {
            return new Pin(buf.readByte(), buf.readUtf(256), buf.readUtf(256), buf.readBlockPos());
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    /**
     * A server map marker (from another server mod, through {@link MapMarkers}): an icon (an item id) at pos, or, with
     * area, a rectangle x1..x2, z1..z2 (blocks, inclusive) drawn as an outline. color is RGB; lines show on hover under the title.
     * waypoint: also a waypoint on the player's screen in the world (Xaero's Minimap), for a player's own places such as
     * party waypoints; without it the marker only shows on the maps.
     */
    public record Marker(String id, String dimension, BlockPos pos, String icon, String title, int color, List<String> lines,
                         boolean area, int x1, int z1, int x2, int z2, boolean showIcon, boolean waypoint) {
        /** A marker that only shows on the maps. */
        public Marker(String id, String dimension, BlockPos pos, String icon, String title, int color, List<String> lines,
                      boolean area, int x1, int z1, int x2, int z2, boolean showIcon) {
            this(id, dimension, pos, icon, title, color, lines, area, x1, z1, x2, z2, showIcon, false);
        }

        /** This marker with or without the on-screen waypoint. */
        public Marker withWaypoint(boolean on) {
            return new Marker(id, dimension, pos, icon, title, color, lines, area, x1, z1, x2, z2, showIcon, on);
        }

        void write(FriendlyByteBuf buf) {
            put(buf, id, 128);
            put(buf, dimension, 256);
            buf.writeBlockPos(pos);
            put(buf, icon, 128);
            put(buf, title, 256);
            buf.writeInt(color);
            writeLines(buf, lines);
            buf.writeBoolean(area);
            buf.writeVarInt(x1);
            buf.writeVarInt(z1);
            buf.writeVarInt(x2);
            buf.writeVarInt(z2);
            buf.writeBoolean(showIcon);
            buf.writeBoolean(waypoint);
        }

        static Marker read(FriendlyByteBuf buf) {
            return new Marker(buf.readUtf(128), buf.readUtf(256), buf.readBlockPos(), buf.readUtf(128), buf.readUtf(256), buf.readInt(),
                    readLines(buf), buf.readBoolean(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean(),
                    buf.readBoolean());
        }
    }

    /** Every server map marker this player sees (replaces the list sent before). */
    public record Markers(List<Marker> markers) implements CustomPacketPayload {
        public static final Type<Markers> TYPE = new Type<>(id("map_markers"));
        public static final StreamCodec<FriendlyByteBuf, Markers> CODEC = CustomPacketPayload.codec(Markers::write, Markers::read);

        private void write(FriendlyByteBuf buf) {
            int n = Math.min(markers.size(), 4096); // what the reader accepts
            buf.writeVarInt(n);
            for (int i = 0; i < n; i++) markers.get(i).write(buf);
        }

        private static Markers read(FriendlyByteBuf buf) {
            int n = Math.min(buf.readVarInt(), 4096);
            List<Marker> list = new ArrayList<>(n);
            for (int i = 0; i < n; i++) list.add(Marker.read(buf));
            return new Markers(list);
        }

        @Override
        public Type<? extends CustomPacketPayload> type() {
            return TYPE;
        }
    }

    private static void writeLines(FriendlyByteBuf buf, List<String> lines) {
        int n = Math.min(lines.size(), 64); // what the reader accepts
        buf.writeVarInt(n);
        for (int i = 0; i < n; i++) put(buf, lines.get(i), 256);
    }

    /**
     * A string cut to fit: writeUtf throws on anything longer than its limit, and a failed packet disconnects the
     * player (a building with several long villager names, or a long title from another mod's marker, could do it).
     */
    private static void put(FriendlyByteBuf buf, String s, int max) {
        if (s == null) s = "";
        if (s.length() > max) s = s.substring(0, max - 1) + "…";
        buf.writeUtf(s, max);
    }

    private static List<String> readLines(FriendlyByteBuf buf) {
        int n = Math.min(buf.readVarInt(), 64);
        List<String> out = new ArrayList<>(n);
        for (int i = 0; i < n; i++) out.add(buf.readUtf(256));
        return out;
    }

    /**
     * Sends this player's whole village list in parts: at most {@link #PART_SIZE} villages and about
     * {@link #PART_BYTES} each. At least one part, so an empty list still clears the map.
     */
    public static void sendVillages(ServerPlayer player, List<Village> villages) {
        if (!canReceive(player)) return;
        List<List<Village>> parts = new ArrayList<>();
        List<Village> part = new ArrayList<>();
        int bytes = 0;
        for (Village v : villages) {
            int size = estimate(v);
            if (!part.isEmpty() && (part.size() >= PART_SIZE || bytes + size > PART_BYTES)) {
                parts.add(part);
                part = new ArrayList<>();
                bytes = 0;
            }
            part.add(v);
            bytes += size;
        }
        parts.add(part);
        for (int i = 0; i < parts.size(); i++) {
            PacketDistributor.sendToPlayer(player, new Villages(parts.get(i), i == 0, i == parts.size() - 1));
        }
    }

    /** Bytes a village takes at most once written (3 per character: UTF-8), as {@link Village#write} cuts it. */
    private static int estimate(Village v) {
        int chars = Math.min(v.name().length(), 256) + Math.min(v.dimension().length(), 256) + lineChars(v.info());
        int bytes = 64;
        int n = Math.min(v.buildings().size(), 512);
        for (int i = 0; i < n; i++) {
            Building b = v.buildings().get(i);
            chars += Math.min(b.name().length(), 128) + Math.min(b.kind().length(), 64) + lineChars(b.people());
            bytes += 16;
        }
        return bytes + chars * 3;
    }

    private static int lineChars(List<String> lines) {
        int chars = 0;
        int n = Math.min(lines.size(), 64);
        for (int i = 0; i < n; i++) {
            String s = lines.get(i);
            chars += (s == null ? 0 : Math.min(s.length(), 256)) + 3;
        }
        return chars;
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        // "4" since markers can ask for an on-screen waypoint ("3": starving villager waypoints removed); a game on an
        // older version just gets no map messages.
        var registrar = event.registrar("4").optional();
        registrar.playToClient(Villages.TYPE, Villages.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> com.alex.test.compat.maps.client.ClientMaps.villagesPart(p.villages(), p.first(), p.last())));
        registrar.playToClient(Pin.TYPE, Pin.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> com.alex.test.compat.maps.client.ClientMaps.pin(p)));
        registrar.playToClient(Markers.TYPE, Markers.CODEC,
                (p, ctx) -> ctx.enqueueWork(() -> com.alex.test.compat.maps.client.ClientMaps.markers(p.markers())));
    }

    /** True when the player's game takes the map messages. */
    public static boolean canReceive(ServerPlayer player) {
        return player.connection != null && player.connection.hasChannel(Villages.TYPE);
    }

    public static void send(ServerPlayer player, CustomPacketPayload payload) {
        if (canReceive(player)) PacketDistributor.sendToPlayer(player, payload);
    }
}
