package com.alex.test.village.cartography;

import com.alex.test.village.villagers.cartographer.CartographerSwitch;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Everything the players drew on a village's map. Saved with the village's rules, so it stays when the Cartographer
 * dies, when the village changes hands and when its token moves.
 */
public final class MapOrders {

    private static final String TAG_AREAS = "areas";
    private static final String TAG_MAIN_FIELDS = "mainFields";
    private static final String TAG_FARMER = "farmer";
    private static final String TAG_SPOT = "spot";
    private static final String TAG_KIND = "kind";
    private static final String TAG_BOX = "box";
    private static final String TAG_PATROLS = "patrols";
    private static final String TAG_WALKERS = "patrolGuards";
    private static final String TAG_ID = "id";
    private static final String TAG_LINE = "line";
    private static final String TAG_GUARD = "guard";
    private static final String TAG_ROADS = "roads";
    private static final String TAG_LIES = "lies";
    private static final String TAG_WIDE = "wide";
    private static final String TAG_FOUND = "found";
    private static final String TAG_LEAVING = "leaving";
    private static final String TAG_TILES = "tiles";
    private static final String TAG_STATES = "states";
    private static final String TAG_BEFORE = "before";
    private static final String TAG_BLOCKS = "blocks";
    private static final String TAG_BORDER = "border";
    private static final String TAG_STAGE = "stage";
    private static final String TAG_TO = "to";
    private static final String TAG_PRICE = "price";
    private static final String TAG_PAYER = "payer";
    private static final String TAG_PAYER_NAME = "payerName";
    private static final String TAG_UNTIL = "until";
    private static final String TAG_SPOTS = "spots";
    private static final String TAG_POSTS = "posts";
    private static final String TAG_REACHED = "reached";
    private static final String TAG_OWED = "owed";
    private static final String TAG_TRIP = "trip";
    private static final String TAG_GOAL = "goal";
    private static final String TAG_BY = "by";
    private static final String TAG_WHO = "who";
    private static final String TAG_BODY = "body";
    private static final String TAG_NAME = "name";
    private static final String TAG_LEFT_AT = "left";
    private static final String TAG_DUE = "due";
    private static final String TAG_EDGE = "edge";
    private static final String TAG_WAITS = "waits";
    private static final String TAG_SEARCHED = "searched";
    private static final String TAG_AT = "at";
    private static final String TAG_FINDS = "finds";
    private static final String TAG_DAY = "day";
    private static final String TAG_MAP_TAKEN = "mapTaken";
    private static final String TAG_LAST = "last";

    private final MapAreas areas = new MapAreas();
    private final PatrolRoutes patrols = new PatrolRoutes();
    private final MapRoads roads = new MapRoads();
    private final BorderOrder border = new BorderOrder();
    private final MapTrip trip = new MapTrip();
    /**
     * The field each farmer works first, by a block of its soil: fields split, merge and get new ids as blocks change,
     * the ground stays where it is.
     */
    private final Map<UUID, BlockPos> mainFields = new HashMap<>();
    /** Moves with every change, so an open map window knows when to be told. */
    private int version;
    /**
     * What a world has drawn, while the job is switched off: saved as it is and nobody obeys it, as there is no map to
     * rub it out on. A running border order and trip are not kept here, they still come to their end.
     */
    private CompoundTag resting = new CompoundTag();

    public MapAreas areas() { return areas; }
    public PatrolRoutes patrols() { return patrols; }
    /** The roads; they keep their own {@link MapRoads#version}, as they change with every block laid. */
    public MapRoads roads() { return roads; }
    /** The bigger border somebody paid for, and the posts at the edge; it keeps its own {@link BorderOrder#version}. */
    public BorderOrder border() { return border; }
    /** The trip into the world and the places found; it keeps its own {@link MapTrip#version}. */
    public MapTrip trip() { return trip; }
    public int version() { return version; }
    public void changed() { version++; }

    public boolean isEmpty() {
        return areas.isEmpty() && mainFields.isEmpty() && patrols.isEmpty() && roads.isEmpty() && border.isEmpty()
                && trip.isEmpty() && resting.isEmpty();
    }

    /** Somebody left the village: his field and his patrol are free, his trip is over. False when he had none of them. */
    public boolean forget(UUID villager) {
        boolean had = clearMainField(villager) | trip.forget(villager);
        if (!patrols.release(villager)) return had;
        version++;
        return true;
    }

    // =========================================================================
    // Main farmers
    // =========================================================================

    /** The soil of the field this farmer works first, or null. */
    @Nullable public BlockPos mainField(UUID farmer) { return mainFields.get(farmer); }

    public void setMainField(UUID farmer, BlockPos soil) {
        mainFields.put(farmer, soil.immutable());
        version++;
    }

    /** The farmer died, moved to another job, or was taken off the field; false when it had none. */
    public boolean clearMainField(UUID farmer) {
        if (mainFields.remove(farmer) == null) return false;
        version++;
        return true;
    }

    /** Every farmer with a field of its own. */
    public Map<UUID, BlockPos> mainFields() { return Collections.unmodifiableMap(mainFields); }

    // =========================================================================
    // Saving
    // =========================================================================

    public CompoundTag save() {
        if (!CartographerSwitch.ON) return saveEnds(resting.copy());
        CompoundTag tag = new CompoundTag();
        ListTag list = new ListTag();
        for (MapAreas.Area area : areas.all()) {
            CompoundTag one = new CompoundTag();
            one.putString(TAG_KIND, area.kind().name());
            one.putIntArray(TAG_BOX, new int[] {area.id(), area.minX(), area.minZ(), area.maxX(), area.maxZ()});
            list.add(one);
        }
        tag.put(TAG_AREAS, list);
        ListTag mains = new ListTag();
        mainFields.forEach((farmer, soil) -> {
            CompoundTag one = new CompoundTag();
            one.putUUID(TAG_FARMER, farmer);
            one.putLong(TAG_SPOT, soil.asLong());
            mains.add(one);
        });
        tag.put(TAG_MAIN_FIELDS, mains);
        ListTag routes = new ListTag();
        for (PatrolRoutes.Route route : patrols.all()) {
            CompoundTag one = new CompoundTag();
            one.putInt(TAG_ID, route.id());
            one.putIntArray(TAG_LINE, route.line().places());
            routes.add(one);
        }
        tag.put(TAG_PATROLS, routes);
        ListTag guards = new ListTag();
        patrols.walkers().forEach((guard, route) -> {
            CompoundTag one = new CompoundTag();
            one.putUUID(TAG_GUARD, guard);
            one.putInt(TAG_ID, route);
            guards.add(one);
        });
        tag.put(TAG_WALKERS, guards);
        ListTag drawn = new ListTag();
        for (MapRoads.Road road : roads.all()) drawn.add(save(road));
        tag.put(TAG_ROADS, drawn);
        return saveEnds(tag);
    }

    private CompoundTag saveEnds(CompoundTag tag) {
        if (!border.isEmpty()) tag.put(TAG_BORDER, save(border));
        if (!trip.isEmpty()) tag.put(TAG_TRIP, save(trip));
        return tag;
    }

    private static CompoundTag save(BorderOrder border) {
        CompoundTag tag = new CompoundTag();
        tag.putInt(TAG_REACHED, border.reached());
        if (border.stage() != BorderOrder.Stage.NONE && border.payer() != null) {
            tag.putString(TAG_STAGE, border.stage().name());
            tag.putInt(TAG_TO, border.to());
            tag.putInt(TAG_PRICE, border.price());
            tag.putUUID(TAG_PAYER, border.payer());
            tag.putString(TAG_PAYER_NAME, border.payerName());
            tag.putLong(TAG_UNTIL, border.until());
            int[] spots = new int[border.spots().size() * 3];
            for (int i = 0; i < border.spots().size(); i++) {
                BorderOrder.Spot spot = border.spots().get(i);
                spots[i * 3] = spot.x;
                spots[i * 3 + 1] = spot.z;
                spots[i * 3 + 2] = spot.mark().ordinal();
            }
            tag.putIntArray(TAG_SPOTS, spots);
        }
        tag.putLongArray(TAG_POSTS, new ArrayList<>(border.posts()));
        tag.putLongArray(TAG_LEAVING, new ArrayList<>(border.leaving()));
        ListTag owed = new ListTag();
        border.owed().forEach((player, emeralds) -> {
            CompoundTag one = new CompoundTag();
            one.putUUID(TAG_PAYER, player);
            one.putInt(TAG_PRICE, emeralds);
            owed.add(one);
        });
        tag.put(TAG_OWED, owed);
        return tag;
    }

    private static void load(BorderOrder border, CompoundTag tag) {
        BorderOrder.Stage stage = BorderOrder.Stage.NONE;
        for (BorderOrder.Stage one : BorderOrder.Stage.values()) if (one.name().equals(tag.getString(TAG_STAGE))) stage = one;
        int[] places = tag.getIntArray(TAG_SPOTS);
        List<BorderOrder.Spot> spots = new ArrayList<>();
        for (int i = 0; i + 2 < places.length; i += 3) {
            BorderOrder.Mark mark = places[i + 2] >= 0 && places[i + 2] < BorderOrder.Mark.values().length
                    ? BorderOrder.Mark.values()[places[i + 2]] : BorderOrder.Mark.OPEN;
            spots.add(new BorderOrder.Spot(places[i], places[i + 1], mark));
        }
        Map<UUID, Integer> owed = new HashMap<>();
        ListTag debts = tag.getList(TAG_OWED, Tag.TAG_COMPOUND);
        for (int i = 0; i < debts.size(); i++) {
            CompoundTag one = debts.getCompound(i);
            if (one.hasUUID(TAG_PAYER)) owed.put(one.getUUID(TAG_PAYER), one.getInt(TAG_PRICE));
        }
        border.restore(stage, tag.getInt(TAG_TO), tag.getInt(TAG_PRICE), tag.hasUUID(TAG_PAYER) ? tag.getUUID(TAG_PAYER) : null,
                tag.getString(TAG_PAYER_NAME), tag.getLong(TAG_UNTIL), spots, longs(tag.getLongArray(TAG_POSTS)),
                longs(tag.getLongArray(TAG_LEAVING)), tag.getInt(TAG_REACHED), owed);
    }

    private static CompoundTag save(MapTrip trip) {
        CompoundTag tag = new CompoundTag();
        if (trip.stage() != MapTrip.Stage.HOME && trip.goal() != null) {
            tag.putString(TAG_STAGE, trip.stage().name());
            tag.putString(TAG_GOAL, trip.goal().name());
            if (trip.orderedBy() != null) tag.putUUID(TAG_BY, trip.orderedBy());
        }
        if (trip.stage() == MapTrip.Stage.AWAY && trip.who() != null && trip.body() != null) {
            tag.putUUID(TAG_WHO, trip.who());
            tag.putUUID(TAG_BODY, trip.body());
            tag.putString(TAG_NAME, trip.whoName());
            tag.putLong(TAG_LEFT_AT, trip.leftAt());
            tag.putLong(TAG_DUE, trip.dueAt());
            tag.putLong(TAG_EDGE, trip.edge());
            tag.putLong(TAG_WAITS, trip.waits());
            tag.putBoolean(TAG_SEARCHED, trip.searched());
            if (trip.found()) tag.putIntArray(TAG_AT, new int[] {trip.foundX(), trip.foundZ()});
        }
        ListTag finds = new ListTag();
        for (MapTrip.Find find : trip.finds()) {
            CompoundTag one = new CompoundTag();
            one.putInt(TAG_ID, find.id());
            one.putString(TAG_GOAL, find.goal().name());
            one.putIntArray(TAG_AT, new int[] {find.x(), find.z()});
            one.putLong(TAG_DAY, find.day());
            one.putString(TAG_NAME, find.finder());
            one.putBoolean(TAG_MAP_TAKEN, find.mapTaken());
            finds.add(one);
        }
        tag.put(TAG_FINDS, finds);
        if (trip.last() != null) {
            CompoundTag one = new CompoundTag();
            one.putString(TAG_GOAL, trip.last().goal().name());
            one.putInt(TAG_ID, trip.last().find());
            one.putLong(TAG_DAY, trip.last().day());
            tag.put(TAG_LAST, one);
        }
        return tag;
    }

    /** A place of a kind this version does not know is left out; a trip for one ends at home. */
    private static void load(MapTrip trip, CompoundTag tag) {
        MapTrip.Stage stage = MapTrip.Stage.HOME;
        for (MapTrip.Stage one : MapTrip.Stage.values()) if (one.name().equals(tag.getString(TAG_STAGE))) stage = one;
        List<MapTrip.Find> finds = new ArrayList<>();
        ListTag list = tag.getList(TAG_FINDS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = list.getCompound(i);
            MapTrip.Goal goal = MapTrip.Goal.byName(one.getString(TAG_GOAL));
            int[] at = one.getIntArray(TAG_AT);
            if (goal != null && at.length == 2) {
                finds.add(new MapTrip.Find(one.getInt(TAG_ID), goal, at[0], at[1], one.getLong(TAG_DAY), one.getString(TAG_NAME),
                        one.getBoolean(TAG_MAP_TAKEN)));
            }
        }
        MapTrip.Last last = null;
        if (tag.contains(TAG_LAST)) {
            CompoundTag one = tag.getCompound(TAG_LAST);
            MapTrip.Goal goal = MapTrip.Goal.byName(one.getString(TAG_GOAL));
            if (goal != null) last = new MapTrip.Last(goal, one.getInt(TAG_ID), one.getLong(TAG_DAY));
        }
        int[] at = tag.getIntArray(TAG_AT);
        trip.restore(stage, MapTrip.Goal.byName(tag.getString(TAG_GOAL)), id(tag, TAG_BY), id(tag, TAG_WHO), id(tag, TAG_BODY),
                tag.getString(TAG_NAME), tag.getLong(TAG_LEFT_AT), tag.getLong(TAG_DUE), tag.getLong(TAG_EDGE), tag.getLong(TAG_WAITS),
                tag.getBoolean(TAG_SEARCHED), at.length == 2 ? at : null, finds, last);
    }

    @Nullable
    private static UUID id(CompoundTag tag, String key) { return tag.hasUUID(key) ? tag.getUUID(key) : null; }

    private static List<Long> longs(long[] numbers) {
        List<Long> list = new ArrayList<>(numbers.length);
        for (long number : numbers) list.add(number);
        return list;
    }

    /** A road: three numbers a block (x, y, z), how far it is, and which of the old blocks in the list lay there. */
    private static CompoundTag save(MapRoads.Road road) {
        CompoundTag one = new CompoundTag();
        one.putInt(TAG_ID, road.id());
        one.putString(TAG_KIND, road.kind().name());
        one.putInt(TAG_WIDE, road.wide());
        one.putBoolean(TAG_FOUND, road.found());
        one.putBoolean(TAG_LEAVING, road.leaving());
        List<MapRoads.Tile> tiles = road.tiles();
        List<String> names = new ArrayList<>();
        int[] places = new int[tiles.size() * 3];
        byte[] states = new byte[tiles.size()], before = new byte[tiles.size()], lies = new byte[tiles.size()];
        boolean more = false;
        for (int i = 0; i < tiles.size(); i++) {
            MapRoads.Tile tile = tiles.get(i);
            places[i * 3] = tile.x;
            places[i * 3 + 1] = tile.y();
            places[i * 3 + 2] = tile.z;
            states[i] = (byte) tile.state().ordinal();
            int name = names.indexOf(tile.before());
            if (name < 0) {
                name = names.size();
                names.add(tile.before());
            }
            before[i] = (byte) name;
            // An older road's block that lies there still, by its place in the list of kinds from 1; 16 for ground somebody put there.
            lies[i] = (byte) ((tile.lies() == null ? 0 : tile.lies().ordinal() + 1) | (tile.placed() ? 16 : 0));
            more |= lies[i] != 0;
        }
        ListTag blocks = new ListTag();
        for (String name : names) blocks.add(net.minecraft.nbt.StringTag.valueOf(name));
        one.putIntArray(TAG_TILES, places);
        one.putByteArray(TAG_STATES, states);
        one.putByteArray(TAG_BEFORE, before);
        if (more) one.putByteArray(TAG_LIES, lies);
        one.put(TAG_BLOCKS, blocks);
        return one;
    }

    /** Null for a road of a kind this version does not know, or a broken one. */
    @Nullable
    private static MapRoads.Road loadRoad(CompoundTag one) {
        MapRoads.Kind kind = MapRoads.Kind.byName(one.getString(TAG_KIND));
        int[] places = one.getIntArray(TAG_TILES);
        byte[] states = one.getByteArray(TAG_STATES), before = one.getByteArray(TAG_BEFORE), lies = one.getByteArray(TAG_LIES);
        ListTag blocks = one.getList(TAG_BLOCKS, Tag.TAG_STRING);
        if (kind == null || places.length != states.length * 3 || before.length != states.length) return null;
        List<MapRoads.Tile> tiles = new ArrayList<>(states.length);
        for (int i = 0; i < states.length; i++) {
            MapRoads.State state = states[i] >= 0 && states[i] < MapRoads.State.values().length ? MapRoads.State.values()[states[i]] : MapRoads.State.OPEN;
            // An index past the list reads as an empty name.
            MapRoads.Tile tile = new MapRoads.Tile(places[i * 3], places[i * 3 + 2], places[i * 3 + 1], state, blocks.getString(before[i] & 0xFF));
            int more = i < lies.length ? lies[i] : 0, older = (more & 15) - 1;
            tiles.add(tile.with(older >= 0 && older < MapRoads.Kind.values().length ? MapRoads.Kind.values()[older] : null, (more & 16) != 0));
        }
        return new MapRoads.Road(one.getInt(TAG_ID), kind, one.getInt(TAG_WIDE), one.getBoolean(TAG_FOUND), one.getBoolean(TAG_LEAVING), tiles);
    }

    /** Reads what was drawn; an area of a kind this version does not know is left out. */
    public void load(CompoundTag tag) {
        load(border, tag.getCompound(TAG_BORDER));
        load(trip, tag.getCompound(TAG_TRIP));
        if (!CartographerSwitch.ON) {
            resting = tag.copy();
            resting.remove(TAG_BORDER);
            resting.remove(TAG_TRIP);
            return;
        }
        List<MapAreas.Area> saved = new ArrayList<>();
        ListTag list = tag.getList(TAG_AREAS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size(); i++) {
            CompoundTag one = list.getCompound(i);
            int[] box = one.getIntArray(TAG_BOX);
            MapAreas.Kind kind = kind(one.getString(TAG_KIND));
            if (kind != null && box.length == 5) saved.add(new MapAreas.Area(box[0], kind, box[1], box[2], box[3], box[4]));
        }
        areas.restore(saved);
        mainFields.clear();
        ListTag mains = tag.getList(TAG_MAIN_FIELDS, Tag.TAG_COMPOUND);
        for (int i = 0; i < mains.size(); i++) {
            CompoundTag one = mains.getCompound(i);
            if (one.hasUUID(TAG_FARMER)) mainFields.put(one.getUUID(TAG_FARMER), BlockPos.of(one.getLong(TAG_SPOT)));
        }
        List<PatrolRoutes.Route> routes = new ArrayList<>();
        ListTag drawn = tag.getList(TAG_PATROLS, Tag.TAG_COMPOUND);
        for (int i = 0; i < drawn.size(); i++) {
            MapLine line = MapLine.of(drawn.getCompound(i).getIntArray(TAG_LINE));
            if (line != null) routes.add(new PatrolRoutes.Route(drawn.getCompound(i).getInt(TAG_ID), line));
        }
        Map<UUID, Integer> guards = new HashMap<>();
        ListTag given = tag.getList(TAG_WALKERS, Tag.TAG_COMPOUND);
        for (int i = 0; i < given.size(); i++) {
            CompoundTag one = given.getCompound(i);
            if (one.hasUUID(TAG_GUARD)) guards.put(one.getUUID(TAG_GUARD), one.getInt(TAG_ID));
        }
        patrols.restore(routes, guards);
        List<MapRoads.Road> laid = new ArrayList<>();
        ListTag savedRoads = tag.getList(TAG_ROADS, Tag.TAG_COMPOUND);
        for (int i = 0; i < savedRoads.size(); i++) {
            MapRoads.Road road = loadRoad(savedRoads.getCompound(i));
            if (road != null) laid.add(road);
        }
        roads.restore(laid);
        version++;
    }

    private static MapAreas.Kind kind(String name) {
        for (MapAreas.Kind kind : MapAreas.Kind.values()) if (kind.name().equals(name)) return kind;
        return null;
    }

    // =========================================================================
    // Sending
    // =========================================================================

    public static void writeAreas(FriendlyByteBuf buf, List<MapAreas.Area> areas) {
        buf.writeCollection(areas, (b, area) -> {
            b.writeVarInt(area.id());
            b.writeEnum(area.kind());
            b.writeInt(area.minX());
            b.writeInt(area.minZ());
            b.writeInt(area.maxX());
            b.writeInt(area.maxZ());
        });
    }

    public static List<MapAreas.Area> readAreas(FriendlyByteBuf buf) {
        return buf.readList(b -> new MapAreas.Area(b.readVarInt(), b.readEnum(MapAreas.Kind.class),
                b.readInt(), b.readInt(), b.readInt(), b.readInt()));
    }
}
