package com.alex.test.village.cartography;

import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.claims.ClaimLock;
import com.alex.test.village.villagers.cartographer.CartographerBalance;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * What a player draws on the village map, checked here on the server and put into the village's {@link MapOrders}.
 * Every "no" says why. The window is only a picture: whatever it sends is asked again.
 */
public final class MapDrawing {

    private MapDrawing() {}

    /** What the map window says after a drawing. */
    public record Answer(boolean good, Component text) {
        static Answer yes(Component text) { return new Answer(true, text); }
        static Answer no(Component text) { return new Answer(false, text); }
    }

    /** What the eraser rubs out. */
    public enum Thing { AREA, PATROL, ROAD }

    /** Why this player can't draw here at all, or null when they can. */
    @Nullable
    static Answer refusal(ServerPlayer player, VillageManager village) {
        if (!MapStatus.mayDraw(player, village)) {
            return Answer.no(Tr.c("screen.dynamicvillages.village_map.no.rights", "Only the owner and the Officers of this village draw on its map."));
        }
        return null;
    }

    public static Answer area(ServerPlayer player, VillageManager village, MapAreas.Kind kind, int x1, int z1, int x2, int z2) {
        Answer refused = refusal(player, village);
        if (refused != null) return refused;
        int[] land = village.landChunks();
        VillageMap map = VillageMaps.find(village);
        if (land == null || map == null) return notDrawn();
        int minX = Math.max(Math.min(x1, x2), land[0] << 4), maxX = Math.min(Math.max(x1, x2), (land[2] << 4) + 15);
        int minZ = Math.max(Math.min(z1, z2), land[1] << 4), maxZ = Math.min(Math.max(z1, z2), (land[3] << 4) + 15);
        if (maxX - minX + 1 < MapAreas.SMALLEST || maxZ - minZ + 1 < MapAreas.SMALLEST) {
            return Answer.no(tooSmall());
        }
        for (int cx = minX >> 4; cx <= maxX >> 4; cx++) {
            for (int cz = minZ >> 4; cz <= maxZ >> 4; cz++) if (map.at(cx, cz) == null) return notDrawn();
        }
        MapAreas areas = village.mapOrders().areas();
        int before = areas.all().size();
        MapAreas.Area drawn = areas.add(kind, minX, minZ, maxX, maxZ);
        if (drawn == null) {
            return Answer.no(Tr.c("screen.dynamicvillages.village_map.no.too_many", "The map is full: %s areas. Erase one first.", MapAreas.MOST));
        }
        if (areas.all().size() == before && !(drawn.minX() == minX && drawn.minZ() == minZ && drawn.maxX() == maxX && drawn.maxZ() == maxZ)) {
            return Answer.yes(Tr.c("screen.dynamicvillages.village_map.already_area", "That ground is already in an area like this."));
        }
        village.onMapAreasChanged(kind == MapAreas.Kind.KEEP_CLEAR);
        return Answer.yes(switch (kind) {
            case CUT -> Tr.c("screen.dynamicvillages.village_map.drew.cut", "Lumberjacks now cut only in the green areas.");
            case NEVER_CUT -> Tr.c("screen.dynamicvillages.village_map.drew.never", "Lumberjacks leave the trees in there alone.");
            case KEEP_CLEAR -> Tr.c("screen.dynamicvillages.village_map.drew.clear", "No new fields, trees or camps in there from now on.");
        });
    }

    public static Answer erase(ServerPlayer player, VillageManager village, Thing thing, int id) {
        Answer refused = refusal(player, village);
        if (refused != null) return refused;
        boolean gone = switch (thing) {
            case AREA -> {
                MapAreas.Area was = village.mapOrders().areas().remove(id);
                if (was != null) village.onMapAreasChanged(was.kind() == MapAreas.Kind.KEEP_CLEAR);
                yield was != null;
            }
            case PATROL -> {
                boolean was = village.mapOrders().patrols().remove(id);
                if (was) saveOrders(village);
                yield was;
            }
            case ROAD -> {
                boolean was = village.mapOrders().roads().erase(id);
                if (was) saveOrders(village);
                yield was;
            }
        };
        if (gone && thing == Thing.ROAD && village.mapOrders().roads().byId(id) != null) {
            return Answer.yes(Tr.c("screen.dynamicvillages.village_map.erased_road", "The Cartographer takes this road up again."));
        }
        return gone ? Answer.yes(Tr.c("screen.dynamicvillages.village_map.erased", "Erased."))
                : Answer.no(gone());
    }

    private static Component gone() {
        return Tr.c("screen.dynamicvillages.village_map.no.gone", "That is already gone.");
    }

    public static Component lineTooShort() {
        return Tr.c("screen.dynamicvillages.village_map.no.line_short", "That is too short. Hold the mouse button and draw a line.");
    }

    /** Why the village's Cartographer can't draw this yet, or null when he can. What is drawn already stays without him. */
    @Nullable
    static Answer tooEarly(VillageManager village, int level) {
        VillageMap map = VillageMaps.find(village);
        if (map != null && map.bestLevel() >= level) return null;
        return Answer.no(needsLevel(level));
    }

    public static Component needsLevel(int level) {
        return Tr.c("screen.dynamicvillages.village_map.no.level", "That needs a Cartographer of level %s.", level);
    }

    /** The drag as a line on the land; null when part of it is blank paper. */
    @Nullable
    private static MapLine onDrawnLand(VillageManager village, int[] places) {
        int[] land = village.landChunks();
        VillageMap map = VillageMaps.find(village);
        if (land == null || map == null) return null;
        int[] kept = places.clone();
        for (int i = 0; i + 1 < kept.length; i += 2) {
            kept[i] = Math.max(land[0] << 4, Math.min((land[2] << 4) + 15, kept[i]));
            kept[i + 1] = Math.max(land[1] << 4, Math.min((land[3] << 4) + 15, kept[i + 1]));
        }
        MapLine line = MapLine.of(kept);
        if (line == null) return null;
        int[] steps = line.along(8, false);
        for (int i = 0; i < steps.length; i += 2) if (map.at(steps[i] >> 4, steps[i + 1] >> 4) == null) return null;
        return line;
    }

    /** A new patrol for the guards. */
    public static Answer patrol(ServerPlayer player, VillageManager village, int[] places) {
        Answer refused = refusal(player, village);
        if (refused == null) refused = tooEarly(village, CartographerBalance.LINES_LEVEL);
        if (refused != null) return refused;
        MapLine line = onDrawnLand(village, places);
        if (line == null) return notDrawn();
        if (line.length(false) < PatrolRoutes.SHORTEST) return Answer.no(lineTooShort());
        if (line.length(false) > PatrolRoutes.LONGEST) {
            return Answer.no(tooLong());
        }
        PatrolRoutes.Route route = village.mapOrders().patrols().add(line);
        if (route == null) {
            return Answer.no(Tr.c("screen.dynamicvillages.village_map.no.patrols_full", "There are %s patrols already. Erase one first.", PatrolRoutes.MOST));
        }
        saveOrders(village);
        return Answer.yes(Tr.c("screen.dynamicvillages.village_map.drew.patrol", "Patrol %s is drawn. Now pick its guards.", route.id()));
    }

    /** Gives a guard a patrol, or takes it off again. */
    public static Answer walker(ServerPlayer player, VillageManager village, UUID guard, int patrol, boolean walks) {
        Answer refused = refusal(player, village);
        if (refused != null) return refused;
        VillagerModel model = village.getModel(guard);
        if (model == null || !model.brain().profession().isGuardLike()) {
            return Answer.no(Tr.c("screen.dynamicvillages.village_map.no.guard", "That villager is no guard of this village any more."));
        }
        String name = model.name() == null || model.name().isBlank() ? Profession.GUARD.shownName() : model.name();
        PatrolRoutes patrols = village.mapOrders().patrols();
        if (!walks) {
            if (patrols.release(guard)) saveOrders(village);
            return Answer.yes(Tr.c("screen.dynamicvillages.village_map.patrol.off", "%s goes back to the old rounds.", name));
        }
        if (!patrols.assign(guard, patrol)) return Answer.no(gone());
        saveOrders(village);
        return Answer.yes(Tr.c("screen.dynamicvillages.village_map.patrol.on", "%1$s now walks patrol %2$s.", name, patrol));
    }

    /** A new road for the Cartographer to lay. */
    public static Answer road(ServerPlayer player, VillageManager village, MapRoads.Kind kind, int wide, int[] places) {
        Answer refused = refusal(player, village);
        if (refused == null) refused = tooEarly(village, CartographerBalance.LINES_LEVEL);
        if (refused != null) return refused;
        MapLine line = onDrawnLand(village, places);
        if (line == null) return notDrawn();
        if (line.length(false) < MapRoads.SHORTEST) return Answer.no(lineTooShort());
        if (line.length(false) > MapRoads.LONGEST) return Answer.no(tooLong());
        int[] land = village.landChunks();
        int across = Math.max(MapRoads.NARROW, Math.min(MapRoads.WIDE, wide));
        int[] strip = onLand(line.strip(across), land);
        MapRoads roads = village.mapOrders().roads();
        if (!roads.hasRoom(strip.length / 2)) return Answer.no(tooManyRoads());
        BlockPos hall = village.getBellPos();
        RoadGround ground = new RoadGround(village, player.serverLevel());
        int good = 0, out = 0;
        for (int i = 0; i < strip.length; i += 2) {
            if (ClaimLock.lockedFor(player, player.serverLevel(), new BlockPos(strip[i], hall == null ? 64 : hall.getY(), strip[i + 1]), ClaimLock.Act.BUILD) != null) {
                return Answer.no(Tr.c("screen.dynamicvillages.village_map.no.not_yours", "Part of that is somebody else's land."));
            }
            MapRoads.Tile there = roads.tile(strip[i], strip[i + 1]);
            boolean ours = there != null && roads.lying(there) != null;
            RoadGround.Look look = ground.look(kind, strip[i], strip[i + 1], ours ? there.y() : RoadGround.ANYWHERE, ours);
            if (look.verdict() == RoadGround.Verdict.NO) out++;
            else good++;
        }
        if (good == 0) {
            return Answer.no(kind.dug() ? Tr.c("screen.dynamicvillages.village_map.no.path_ground", "No path can go there. A shovel only makes one of grass and dirt.")
                    : Tr.c("screen.dynamicvillages.village_map.no.road_ground", "No road can go there. Rooms, fields, water and placed stone are left alone."));
        }
        if (roads.add(kind, across, strip) == null) return Answer.no(tooManyRoads());
        saveOrders(village);
        return Answer.yes(out == 0 ? Tr.c("screen.dynamicvillages.village_map.drew.road", "The road is drawn: %s blocks to lay.", good)
                : Tr.c("screen.dynamicvillages.village_map.drew.road_out", "The road is drawn: %1$s blocks to lay, %2$s are left out.", good, out));
    }

    /** The path that is already there becomes a road. */
    public static Answer takePath(ServerPlayer player, VillageManager village, int x, int z) {
        Answer refused = refusal(player, village);
        if (refused == null) refused = tooEarly(village, CartographerBalance.LINES_LEVEL);
        if (refused != null) return refused;
        int[] land = village.landChunks();
        MapRoads roads = village.mapOrders().roads();
        if (!roads.hasRoom(1)) return Answer.no(tooManyRoads());
        if (roads.at(x, z) != null) return Answer.no(Tr.c("screen.dynamicvillages.village_map.no.is_road", "That is a road already."));
        RoadGround.Found found = land == null || x >> 4 < land[0] || z >> 4 < land[1] || x >> 4 > land[2] || z >> 4 > land[3] ? null
                : new RoadGround(village, player.serverLevel()).pathAt(x, z, land);
        if (found == null) return Answer.no(Tr.c("screen.dynamicvillages.village_map.no.path", "There is no path there. Draw a line for a new road."));
        BlockPos hall = village.getBellPos();
        for (int i = 0; i < found.blocks().length; i += 3) {
            if (ClaimLock.lockedFor(player, player.serverLevel(), new BlockPos(found.blocks()[i], hall == null ? 64 : hall.getY(), found.blocks()[i + 2]), ClaimLock.Act.BUILD) != null) {
                return Answer.no(Tr.c("screen.dynamicvillages.village_map.no.not_yours", "Part of that is somebody else's land."));
            }
        }
        if (!roads.hasRoom(found.blocks().length / 3)) return Answer.no(tooManyRoads());
        MapRoads.Road road = roads.take(found.kind(), found.blocks());
        if (road == null) return Answer.no(Tr.c("screen.dynamicvillages.village_map.no.is_road", "That is a road already."));
        saveOrders(village);
        return Answer.yes(found.cut() ? Tr.c("screen.dynamicvillages.village_map.took.more", "A road now: %s blocks. The path goes on, click there too.", road.tiles().size())
                : Tr.c("screen.dynamicvillages.village_map.took", "This path is a road now: %s blocks.", road.tiles().size()));
    }

    /** Only the blocks of a strip that are on the village's land. */
    private static int[] onLand(int[] strip, int[] land) {
        int[] kept = new int[strip.length];
        int count = 0;
        for (int i = 0; i < strip.length; i += 2) {
            if (strip[i] >> 4 < land[0] || strip[i + 1] >> 4 < land[1] || strip[i] >> 4 > land[2] || strip[i + 1] >> 4 > land[3]) continue;
            kept[count++] = strip[i];
            kept[count++] = strip[i + 1];
        }
        return java.util.Arrays.copyOf(kept, count);
    }

    private static Component tooManyRoads() {
        return Tr.c("screen.dynamicvillages.village_map.no.roads_full", "The village has too many roads. Erase one first.");
    }

    private static Component tooLong() {
        return Tr.c("screen.dynamicvillages.village_map.no.too_long", "That is too long. Draw two shorter ones.");
    }

    private static void saveOrders(VillageManager village) {
        village.mapOrders().changed();
        village.markPersistentDataDirty();
    }

    /** Gives a field to a farmer who works it first, or takes one off it again. */
    public static Answer mainFarmer(ServerPlayer player, VillageManager village, UUID field, UUID farmer, boolean first, int x, int z) {
        Answer refused = refusal(player, village);
        if (refused != null) return refused;
        VillagerModel model = null;
        for (VillagerModel one : village.getVillagers()) if (one.npcId.equals(farmer)) model = one;
        if (model == null || model.brain().profession() != Profession.FARMER) {
            return Answer.no(Tr.c("screen.dynamicvillages.village_map.no.farmer", "That villager is no farmer of this village any more."));
        }
        String name = model.name() == null || model.name().isBlank() ? Profession.FARMER.shownName() : model.name();
        if (!first) {
            if (village.mapOrders().clearMainField(farmer)) village.markPersistentDataDirty();
            return Answer.yes(Tr.c("screen.dynamicvillages.village_map.main_farmer.off", "%s works wherever there is work again.", name));
        }
        BlockPos soil = village.farmers().soilOf(field, x, z);
        if (soil == null) return Answer.no(Tr.c("screen.dynamicvillages.village_map.no.field", "That field is gone."));
        village.mapOrders().setMainField(farmer, soil);
        village.markPersistentDataDirty();
        return Answer.yes(Tr.c("screen.dynamicvillages.village_map.main_farmer.on", "%s now works this field first.", name));
    }

    /** A copy of the map to take along. */
    public static Answer copy(ServerPlayer player, VillageManager village) {
        if (!MapStatus.isFriend(player, village)) {
            return Answer.no(Tr.c("screen.dynamicvillages.village_map.no.friend", "Only friends of this village get a copy of its map."));
        }
        return HeldMap.copy(player, village);
    }

    public static Component tooSmall() {
        return Tr.c("screen.dynamicvillages.village_map.no.too_small", "That is too small. Hold the mouse button and drag a box.");
    }

    private static Answer notDrawn() {
        return Answer.no(Tr.c("screen.dynamicvillages.village_map.no.blank", "Part of that is blank paper. Wait until the Cartographer has drawn it."));
    }
}
