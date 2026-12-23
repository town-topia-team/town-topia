package com.alex.test.compat.maps.client;

import com.alex.test.ClientConfig;
import com.alex.test.DynamicVillages;
import com.alex.test.compat.maps.MapPayloads;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import journeymap.api.v2.client.IClientAPI;
import journeymap.api.v2.client.IClientPlugin;
import journeymap.api.v2.client.display.MarkerOverlay;
import journeymap.api.v2.client.display.PolygonOverlay;
import journeymap.api.v2.client.event.EntityRadarUpdateEvent;
import journeymap.api.v2.client.model.MapImage;
import journeymap.api.v2.client.model.MapPolygon;
import journeymap.api.v2.client.model.ShapeProperties;
import journeymap.api.v2.common.JourneyMapPlugin;
import journeymap.api.v2.common.event.ClientEventRegistry;
import journeymap.api.v2.common.waypoint.Waypoint;
import journeymap.api.v2.common.waypoint.WaypointFactory;
import journeymap.api.v2.common.waypoint.WaypointGroup;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * JourneyMap, through its plugin API (found by JourneyMap from the annotation, so this class only loads with
 * JourneyMap): job icons, villager hover text, village icons, borders and waypoints, server markers and pins.
 */
@JourneyMapPlugin(apiVersion = "2.0.0")
public final class JourneyMapMaps implements IClientPlugin {

    private static IClientAPI api;

    private static final Map<UUID, Waypoint> waypoints = new HashMap<>();
    private static final Map<UUID, String> waypointShape = new HashMap<>();
    private static final Map<UUID, PolygonOverlay> borders = new HashMap<>();
    private static final Map<UUID, String> borderShape = new HashMap<>();
    /** village and building icons, and server markers (no text: JourneyMap shows the title on hover) */
    private static final Map<String, MarkerOverlay> markers = new HashMap<>();
    private static final Map<String, String> markerShape = new HashMap<>();
    /** server marker areas (plots ...) as outlined polygons */
    private static final Map<String, PolygonOverlay> areas = new HashMap<>();
    private static final Map<String, String> areaShape = new HashMap<>();
    private static final Map<String, WaypointGroup> groups = new HashMap<>();

    @Override
    public String getModId() {
        return DynamicVillages.MODID;
    }

    @Override
    public void initialize(IClientAPI jm) {
        api = jm;
        ClientEventRegistry.ENTITY_RADAR_UPDATE_EVENT.subscribe(DynamicVillages.MODID, JourneyMapMaps::onRadar);
    }

    private static void onRadar(EntityRadarUpdateEvent e) {
        if (!ClientMaps.journeyMap()) return;
        var wrapped = e.getWrappedEntity();
        var entity = wrapped.getEntityRef() == null ? null : wrapped.getEntityRef().get();
        if (entity == null) return;
        if (ClientConfig.mapJourneyMapJobIcons()) {
            ResourceLocation icon = null;
            if (entity instanceof MayorEntity) icon = MapIcons.MAYOR;
            else if (entity instanceof NpcEntity npc && npc.getProfession() != null) icon = MapIcons.job(npc.getProfession().name());
            if (icon != null) wrapped.setEntityIconLocation(icon);
        }
        var lines = HoverInfo.lines(entity);
        if (lines != null) wrapped.setEntityToolTips(lines);
    }

    /** The dimension, or null for a malformed name (a server marker from another mod): that one is skipped, the rest still show. */
    private static ResourceKey<Level> dim(String id) {
        ResourceLocation rl = id == null ? null : ResourceLocation.tryParse(id);
        return rl == null ? null : ResourceKey.create(Registries.DIMENSION, rl);
    }

    static void sync(List<MapPayloads.Village> villages) {
        if (api == null) return;
        syncWaypoints(villages);
        syncMarkers(villages);
        syncBorders(villages);
        syncAreas();
    }

    private static void syncMarkers(List<MapPayloads.Village> villages) {
        record Want(String dimension, BlockPos pos, String item, String title, int size) {}
        Map<String, Want> want = new HashMap<>();
        for (MapPayloads.Village v : villages) {
            if (ClientConfig.mapVillageIcons()) {
                want.put("v:" + v.id(), new Want(v.dimension(), v.bell(), MapIcons.VILLAGE, v.name() + "\n" + String.join("\n", v.info()), 16));
            }
            if (ClientConfig.mapBuildingIcons()) {
                for (MapPayloads.Building b : v.buildings()) {
                    want.put("b:" + v.id() + ":" + b.pos().asLong(), new Want(v.dimension(), b.pos(), MapIcons.item(b.kind()),
                            b.name() + " (" + v.name() + ")" + (b.people().isEmpty() ? "" : "\n" + String.join("\n", b.people())), 12));
                }
            }
        }
        for (MapPayloads.Marker m : ClientMaps.markers()) {
            if (m.showIcon() && !m.icon().isEmpty()) {
                want.put("m:" + m.id(), new Want(m.dimension(), m.pos(), m.icon(),
                        m.title() + (m.lines().isEmpty() ? "" : "\n" + String.join("\n", m.lines())), m.area() ? 12 : 14));
            }
        }
        for (var it = markers.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            Want w = want.get(e.getKey());
            if (w != null && w.toString().equals(markerShape.get(e.getKey()))) continue;
            api.remove(e.getValue());
            markerShape.remove(e.getKey());
            it.remove();
        }
        for (var e : want.entrySet()) {
            if (markers.containsKey(e.getKey())) continue;
            Want w = e.getValue();
            if (dim(w.dimension()) == null) continue;
            ResourceLocation texture = w.item().contains(":") ? MapIcons.textureOf(w.item()) : MapIcons.texture(w.item());
            var image = new MapImage(texture, 16, 16).setDisplayWidth(w.size()).setDisplayHeight(w.size()).centerAnchors();
            var m = new MarkerOverlay(DynamicVillages.MODID, w.pos(), image);
            m.setDimension(dim(w.dimension()));
            m.setOverlayGroupName(DioramaMaps.FOLDER);
            m.setTitle(w.title());
            try {
                api.show(m);
                markers.put(e.getKey(), m);
                markerShape.put(e.getKey(), w.toString());
            } catch (Exception ex) {
                DynamicVillages.LOGGER.debug("[Maps] JourneyMap did not take a marker", ex);
            }
        }
    }

    private static void syncWaypoints(List<MapPayloads.Village> villages) {
        Map<UUID, MapPoints.Point> want = ClientConfig.mapNamedWaypoints() ? new HashMap<>(MapPoints.villages(villages)) : new HashMap<>();
        for (var it = waypoints.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            MapPoints.Point p = want.get(e.getKey());
            if (p != null && p.toString().equals(waypointShape.get(e.getKey()))) continue;
            api.removeWaypoint(DynamicVillages.MODID, e.getValue());
            waypointShape.remove(e.getKey());
            it.remove();
        }
        for (MapPoints.Point p : want.values()) {
            if (waypoints.containsKey(p.id()) || dim(p.dimension()) == null) continue;
            WaypointGroup g = group(DioramaMaps.FOLDER);
            Waypoint w = WaypointFactory.createWaypoint(DynamicVillages.MODID, new BlockPos(p.x(), p.y(), p.z()), p.name(), dim(p.dimension()), false);
            w.setColor(p.color());
            g.addWaypoint(w);
            api.addWaypoint(DynamicVillages.MODID, w);
            waypoints.put(p.id(), w);
            waypointShape.put(p.id(), p.toString());
        }
    }

    private static WaypointGroup group(String name) {
        return groups.computeIfAbsent(name, n -> {
            WaypointGroup g = api.getWaypointGroupByName(DynamicVillages.MODID, n);
            if (g == null) {
                g = WaypointFactory.createWaypointGroup(DynamicVillages.MODID, n);
                g.setPersistent(false);
                api.addWaypointGroup(g);
            }
            return g;
        });
    }

    private static void syncBorders(List<MapPayloads.Village> villages) {
        Map<UUID, MapPayloads.Village> want = new HashMap<>();
        if (ClientConfig.mapVillageBorders()) for (MapPayloads.Village v : villages) want.put(v.id(), v);
        for (var it = borders.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            MapPayloads.Village v = want.get(e.getKey());
            if (v != null && shape(v).equals(borderShape.get(e.getKey()))) continue;
            api.remove(e.getValue());
            borderShape.remove(e.getKey());
            it.remove();
        }
        for (var e : want.entrySet()) {
            if (borders.containsKey(e.getKey())) continue;
            MapPayloads.Village v = e.getValue();
            if (dim(v.dimension()) == null) continue;
            int y = v.bell().getY();
            int x1 = v.minCX() * 16, z1 = v.minCZ() * 16, x2 = (v.maxCX() + 1) * 16, z2 = (v.maxCZ() + 1) * 16;
            var poly = new MapPolygon(new BlockPos(x1, y, z1), new BlockPos(x2, y, z1), new BlockPos(x2, y, z2), new BlockPos(x1, y, z2));
            int rgb = ClientMaps.color(v.rank());
            var props = new ShapeProperties().setStrokeColor(rgb).setStrokeOpacity(0.8f).setStrokeWidth(2f).setFillColor(rgb).setFillOpacity(0.12f);
            var overlay = new PolygonOverlay(DynamicVillages.MODID, dim(v.dimension()), props, poly);
            overlay.setOverlayGroupName(DioramaMaps.FOLDER);
            overlay.setTitle(v.name() + "\n" + String.join("\n", v.info()));
            try {
                api.show(overlay);
                borders.put(e.getKey(), overlay);
                borderShape.put(e.getKey(), shape(v));
            } catch (Exception ex) {
                DynamicVillages.LOGGER.debug("[Maps] JourneyMap did not take a village border", ex);
            }
        }
    }

    private static void syncAreas() {
        Map<String, MapPayloads.Marker> want = new HashMap<>();
        for (MapPayloads.Marker m : ClientMaps.markers()) if (m.area()) want.put(m.id(), m);
        for (var it = areas.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            MapPayloads.Marker m = want.get(e.getKey());
            if (m != null && m.toString().equals(areaShape.get(e.getKey()))) continue;
            api.remove(e.getValue());
            areaShape.remove(e.getKey());
            it.remove();
        }
        for (var e : want.entrySet()) {
            if (areas.containsKey(e.getKey())) continue;
            MapPayloads.Marker m = e.getValue();
            if (dim(m.dimension()) == null) continue;
            int y = m.pos().getY();
            var poly = new MapPolygon(new BlockPos(m.x1(), y, m.z1()), new BlockPos(m.x2() + 1, y, m.z1()),
                    new BlockPos(m.x2() + 1, y, m.z2() + 1), new BlockPos(m.x1(), y, m.z2() + 1));
            int rgb = m.color() & 0xFFFFFF;
            var props = new ShapeProperties().setStrokeColor(rgb).setStrokeOpacity(0.8f).setStrokeWidth(1.5f).setFillColor(rgb).setFillOpacity(0.1f);
            var overlay = new PolygonOverlay(DynamicVillages.MODID, dim(m.dimension()), props, poly);
            overlay.setOverlayGroupName(DioramaMaps.FOLDER);
            overlay.setTitle(m.title() + (m.lines().isEmpty() ? "" : "\n" + String.join("\n", m.lines())));
            try {
                api.show(overlay);
                areas.put(e.getKey(), overlay);
                areaShape.put(e.getKey(), m.toString());
            } catch (Exception ex) {
                DynamicVillages.LOGGER.debug("[Maps] JourneyMap did not take a marker area", ex);
            }
        }
    }

    private static String shape(MapPayloads.Village v) {
        return v.dimension() + "|" + v.bell() + "|" + v.minCX() + "," + v.minCZ() + "," + v.maxCX() + "," + v.maxCZ() + "|" + v.rank() + "|" + v.name() + "|" + v.info();
    }

    static Runnable pin(MapPayloads.Pin p, int color) {
        if (api == null || dim(p.dimension()) == null) return null;
        Waypoint w = WaypointFactory.createWaypoint(DynamicVillages.MODID, p.pos().above(), p.name(), dim(p.dimension()), false);
        w.setColor(color);
        api.addWaypoint(DynamicVillages.MODID, w);
        return () -> {
            if (api != null) api.removeWaypoint(DynamicVillages.MODID, w);
        };
    }

    static void clear() {
        if (api != null) {
            for (Waypoint w : waypoints.values()) api.removeWaypoint(DynamicVillages.MODID, w);
            for (PolygonOverlay o : borders.values()) api.remove(o);
            for (MarkerOverlay m : markers.values()) api.remove(m);
            for (PolygonOverlay o : areas.values()) api.remove(o);
        }
        waypoints.clear();
        waypointShape.clear();
        borders.clear();
        borderShape.clear();
        groups.clear();
        markers.clear();
        markerShape.clear();
        areas.clear();
        areaShape.clear();
    }
}
