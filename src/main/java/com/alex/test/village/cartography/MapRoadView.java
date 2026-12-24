package com.alex.test.village.cartography;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.economy.StockReserves;
import com.alex.test.village.villagers.cartographer.behavior.GetShovelActivity;
import com.alex.test.village.villagers.cartographer.settings.CartographerSettingsSchema;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import com.alex.test.util.Legacy;

/**
 * The roads on the village map for the window: how far each is, what storage has for them (by {@link MapRoads.Kind};
 * for a path 1 when there is a shovel to be had), and whether somebody lays them at all.
 */
public record MapRoadView(List<Drawn> roads, int[] stock, Crew crew) {

    public static final MapRoadView NONE = new MapRoadView(List.of(), new int[MapRoads.Kind.values().length], Crew.READY);

    public enum Crew { READY, NOBODY, SWITCHED_OFF, AWAY }

    /** A road; {@code runs} are its blocks in rows: x, z, length and state, three numbers each. */
    public record Drawn(int id, MapRoads.Kind kind, int wide, boolean found, boolean leaving, int laid, int open, int left, int[] runs) {
        public int blocks() { return laid + open + left; }
        public static int length(int packed) { return packed >> 2; }
        public static MapRoads.State state(int packed) { return MapRoads.State.values()[packed & 3]; }
    }

    /** Everything but the stock goes to visitors too: a road can be seen by anybody. */
    public static MapRoadView look(VillageManager village, ServerLevel level, boolean draws) {
        List<Drawn> roads = new ArrayList<>();
        for (MapRoads.Road road : village.mapOrders().roads().all()) {
            roads.add(new Drawn(road.id(), road.kind(), road.wide(), road.found(), road.leaving(), road.count(MapRoads.State.LAID),
                    road.count(MapRoads.State.OPEN), road.count(MapRoads.State.LEFT), runs(road.tiles())));
        }
        if (!draws) return new MapRoadView(roads, NONE.stock, Crew.READY);
        int[] stock = new int[MapRoads.Kind.values().length];
        Crew crew = Crew.NOBODY;
        StockReserves reserves = StockReserves.get(level.getServer());
        for (MapRoads.Kind kind : MapRoads.Kind.values()) {
            if (kind.dug()) continue;
            Item item = RoadGround.block(kind).asItem();
            stock[kind.ordinal()] = Math.max(0, Math.min(reserves.villageTotal(village, level, item),
                    reserves.free(village, level, item, Profession.CARTOGRAPHER)));
        }
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.getProfession() != Profession.CARTOGRAPHER) continue;
            ProfessionSettings settings = ProfessionSettings.of(npc, CartographerSettingsSchema.SCHEMA);
            boolean works = settings.getBool(CartographerSettingsSchema.WORK_ENABLED) && settings.getBool(CartographerSettingsSchema.ROADS);
            if (works) crew = Crew.READY;
            else if (crew == Crew.NOBODY) crew = Crew.SWITCHED_OFF;
            if (GetShovelActivity.canBeHad(village, level, npc)) stock[MapRoads.Kind.PATH.ordinal()] = 1;
            for (MapRoads.Kind kind : MapRoads.Kind.values()) {
                if (!kind.dug()) stock[kind.ordinal()] += carried(npc, RoadGround.block(kind).asItem());
            }
        }
        if (crew == Crew.NOBODY && village.mapOrders().trip().stage() == MapTrip.Stage.AWAY) crew = Crew.AWAY;
        return new MapRoadView(roads, stock, crew);
    }

    private static int carried(NpcEntity npc, Item item) {
        int count = 0;
        for (net.minecraft.world.item.ItemStack stack : npc.getInventory().getSlots()) if (stack.is(item)) count += stack.getCount();
        return count;
    }

    private static int[] runs(List<MapRoads.Tile> tiles) {
        List<MapRoads.Tile> rows = new ArrayList<>(tiles);
        rows.sort(Comparator.<MapRoads.Tile>comparingInt(tile -> tile.z).thenComparingInt(tile -> tile.x));
        int[] runs = new int[rows.size() * 3];
        int count = 0;
        for (int i = 0; i < rows.size(); ) {
            MapRoads.Tile first = rows.get(i);
            int length = 1;
            while (i + length < rows.size() && rows.get(i + length).z == first.z && rows.get(i + length).x == first.x + length
                    && rows.get(i + length).state() == first.state()) length++;
            runs[count++] = first.x;
            runs[count++] = first.z;
            runs[count++] = length << 2 | first.state().ordinal();
            i += length;
        }
        return java.util.Arrays.copyOf(runs, count);
    }

    public void write(FriendlyByteBuf buf) {
        Legacy.writeCollection(buf, roads, (b, road) -> {
            b.writeVarInt(road.id());
            b.writeEnum(road.kind());
            b.writeVarInt(road.wide());
            b.writeBoolean(road.found());
            b.writeBoolean(road.leaving());
            b.writeVarInt(road.laid());
            b.writeVarInt(road.open());
            b.writeVarInt(road.left());
            b.writeVarIntArray(zigzag(road.runs()));
        });
        buf.writeVarIntArray(stock);
        buf.writeEnum(crew);
    }

    public static MapRoadView read(FriendlyByteBuf buf) {
        List<Drawn> roads = Legacy.readList(buf, b -> new Drawn(b.readVarInt(), b.readEnum(MapRoads.Kind.class), b.readVarInt(), b.readBoolean(),
                b.readBoolean(), b.readVarInt(), b.readVarInt(), b.readVarInt(), unzigzag(b.readVarIntArray())));
        return new MapRoadView(roads, buf.readVarIntArray(), buf.readEnum(Crew.class));
    }

    /** Places below zero would take five bytes each. */
    private static int[] zigzag(int[] numbers) {
        int[] out = new int[numbers.length];
        for (int i = 0; i < out.length; i++) out[i] = numbers[i] << 1 ^ numbers[i] >> 31;
        return out;
    }

    private static int[] unzigzag(int[] numbers) {
        for (int i = 0; i < numbers.length; i++) numbers[i] = numbers[i] >>> 1 ^ -(numbers[i] & 1);
        return numbers;
    }
}
