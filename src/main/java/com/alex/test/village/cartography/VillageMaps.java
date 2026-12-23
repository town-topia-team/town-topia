package com.alex.test.village.cartography;

import com.alex.test.LegacyModId;
import com.alex.test.entity.NpcEntity;
import com.alex.test.town.TownStatsService;
import com.alex.test.village.VillageDays;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.villagers.cartographer.CartographerSwitch;
import com.alex.test.village.villagers.core.Profession;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.event.level.LevelEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

/**
 * Every village's map on this server, and the only place that touches its files:
 * {@code <world>/dynamicvillages/maps/<village id>/map.gz}, with the old maps in {@code history/<day>.gz} beside it.
 *
 * <p>A map is read once, when it is first asked for. Writing happens on one thread of its own: the server thread
 * only copies the bytes. Maps are written with every world save, so a map and the villagers' own saves are always
 * of the same moment. A deleted village's folder stays, so a restored village has its map again.
 */
public final class VillageMaps {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String MAP_FILE = "map.gz";
    private static final String HISTORY = "history";
    private static final String PAGE_END = ".gz";
    /** Where villagers walk is noted this often. */
    private static final int WALK_TICKS = 20;
    /** Further than this between two looks was not walked (a teleport, a ride). */
    private static final int WALK_MOST = 12;

    /** One village's map in memory; {@code map} is null when it never had one. */
    private static final class Entry {
        final Path folder;
        @Nullable VillageMap map;
        final TreeSet<Long> pages = new TreeSet<>();
        /** Villager -> the block he stood on at the last look. */
        final Map<UUID, Long> stood = new HashMap<>();

        Entry(Path folder) {
            this.folder = folder;
        }
    }

    private static final Map<UUID, Entry> MAPS = new HashMap<>();
    private static final ExecutorService FILES = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "TownTopia maps");
        thread.setDaemon(true);
        return thread;
    });

    private VillageMaps() {}

    // =========================================================================
    // Finding a map
    // =========================================================================

    /** The village's map, or null when nobody ever started one. */
    @Nullable
    public static VillageMap find(@Nullable VillageManager village) {
        Entry entry = entry(village);
        return entry == null ? null : entry.map;
    }

    /** The village's map, a blank one when it has none yet; null only for a village that is never saved. */
    @Nullable
    public static VillageMap findOrStart(VillageManager village) {
        Entry entry = entry(village);
        if (entry == null) return null;
        if (entry.map == null) entry.map = new VillageMap();
        return entry.map;
    }

    /** The days there are old maps of, oldest first. */
    public static List<Long> pages(VillageManager village) {
        Entry entry = entry(village);
        return entry == null ? List.of() : List.copyOf(entry.pages);
    }

    public static long today(ServerLevel level) {
        return VillageDays.dayIndex(level.getServer().overworld().getDayTime());
    }

    /** None while the job is switched off: no map is read, kept or shown, and those on disk stay as they are. */
    @Nullable
    private static Entry entry(@Nullable VillageManager village) {
        if (!CartographerSwitch.ON) return null;
        // The old built-in village is never saved and lives on from one world to the next.
        if (village == null || village == VillageManager.INSTANCE || !(((Object) village.getLevel()) instanceof ServerLevel level)) return null;
        Entry entry = MAPS.get(village.getVillageId());
        if (entry == null) {
            entry = open(folder(level.getServer(), village.getVillageId()));
            MAPS.put(village.getVillageId(), entry);
        }
        return entry;
    }

    private static Path folder(MinecraftServer server, UUID villageId) {
        return server.getWorldPath(LevelResource.ROOT).resolve(LegacyModId.SAVE_PREFIX).resolve("maps").resolve(villageId.toString());
    }

    private static Entry open(Path folder) {
        Entry entry = new Entry(folder);
        Path file = folder.resolve(MAP_FILE);
        if (!Files.exists(file)) return entry;
        try (DataInputStream in = unpack(file)) {
            entry.map = MapCodec.read(in);
        } catch (IOException | RuntimeException e) {
            LOGGER.error("[VillageMaps] The map {} can't be read; it is kept as map.broken and a new one is started.", file, e);
            try {
                Files.move(file, folder.resolve("map.broken"), StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException moving) {
                LOGGER.error("[VillageMaps] Could not put {} aside", file, moving);
            }
        }
        try (Stream<Path> listed = Files.list(folder.resolve(HISTORY))) {
            listed.forEach(page -> {
                Long day = dayOf(page);
                if (day != null) entry.pages.add(day);
            });
        } catch (NoSuchFileException none) {
            // no old maps yet
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[VillageMaps] The old maps in {} can't be listed: {}", folder, e.toString());
        }
        return entry;
    }

    @Nullable
    private static Long dayOf(Path page) {
        String name = page.getFileName().toString();
        if (!name.endsWith(PAGE_END)) return null;
        try {
            return Long.parseLong(name.substring(0, name.length() - PAGE_END.length()));
        } catch (NumberFormatException other) {
            return null;
        }
    }

    private static DataInputStream unpack(Path file) throws IOException {
        return new DataInputStream(new BufferedInputStream(new java.util.zip.GZIPInputStream(Files.newInputStream(file)), 1 << 16));
    }

    // =========================================================================
    // Drawing
    // =========================================================================

    /** What a finished sitting at the table did. */
    public enum Drawn { NOTHING_NEW, NEW_PAGE, FIRST_FULL_MAP }

    /**
     * He is done drawing for now: from the first full map on, today's map is kept as a page of the village's
     * history, unless nothing on it changed since the last page.
     */
    public static Drawn finishDrawing(VillageManager village, ServerLevel level) {
        Entry entry = entry(village);
        int[] land = village.landChunks();
        if (entry == null || entry.map == null || land == null) return Drawn.NOTHING_NEW;
        VillageMap map = entry.map;
        long today = today(level);
        boolean first = map.firstFullDay == VillageMap.NEVER && map.isFull(land);
        if (first) {
            map.firstFullDay = today;
            map.markDirty();
        }
        if (map.firstFullDay == VillageMap.NEVER) return Drawn.NOTHING_NEW;
        MapPage page = new MapPage(today, land.clone(), MapPage.inkOf(map, land), marks(village));
        long sum = page.sum();
        if (sum == map.pageSum && map.pageDay != VillageMap.NEVER) return Drawn.NOTHING_NEW;
        map.pageSum = sum;
        map.pageDay = today;
        map.markDirty();
        entry.pages.add(today);
        List<Long> keep = MapHistory.keep(entry.pages, today);
        List<Long> drop = new ArrayList<>(entry.pages);
        drop.removeAll(keep);
        drop.forEach(entry.pages::remove);
        Path history = entry.folder.resolve(HISTORY);
        FILES.execute(() -> {
            write(history.resolve(today + PAGE_END), MapCodec.write(page));
            for (long day : drop) {
                try {
                    Files.deleteIfExists(history.resolve(day + PAGE_END));
                } catch (IOException e) {
                    LOGGER.warn("[VillageMaps] Could not remove the old map of day {}: {}", day, e.toString());
                }
            }
        });
        return first ? Drawn.FIRST_FULL_MAP : Drawn.NEW_PAGE;
    }

    /** The village's working buildings as they stand on the map. */
    public static List<MapPage.Mark> marks(VillageManager village) {
        List<MapPage.Mark> marks = new ArrayList<>();
        for (Building building : village.getBuildings()) {
            if (!building.isShapeValid() || !building.hasShell()) continue;
            BlockPos min = building.shellMin(), max = building.shellMax();
            marks.add(new MapPage.Mark(building.getDisplayName(), TownStatsService.buildingIcon(building),
                    min.getX(), min.getZ(), max.getX(), max.getZ()));
        }
        return List.copyOf(marks);
    }

    /** One old map, read away from the server thread; completes with null when it can't be read. */
    public static CompletableFuture<MapPage> readPage(VillageManager village, long day) {
        Entry entry = entry(village);
        if (entry == null || !entry.pages.contains(day)) return CompletableFuture.completedFuture(null);
        Path file = entry.folder.resolve(HISTORY).resolve(day + PAGE_END);
        return CompletableFuture.supplyAsync(() -> {
            try (DataInputStream in = unpack(file)) {
                return MapCodec.readPage(in);
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("[VillageMaps] The old map {} can't be read: {}", file, e.toString());
                return null;
            }
        }, FILES);
    }

    // =========================================================================
    // Worn trails
    // =========================================================================

    /** From the village's own tick: once a second, where its villagers walked since the last look. */
    public static void tick(VillageManager village, ServerLevel level) {
        if ((level.getGameTime() + (village.getVillageId().hashCode() & 0xFF)) % WALK_TICKS != 0) return;
        Entry entry = entry(village);
        if (entry == null || entry.map == null) return;
        VillageMap map = entry.map;
        map.turnTrailsTo(today(level));
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc != null && npc.isAlive()) noteMapmaker(map, model, npc);
            if (npc == null || !npc.isAlive() || npc.isPassenger() || !npc.onGround()) {
                entry.stood.remove(model.npcId);
                continue;
            }
            int x = npc.getBlockX(), z = npc.getBlockZ();
            Long before = entry.stood.put(model.npcId, VillageMap.key(x, z));
            if (before == null) continue;
            int fromX = VillageMap.keyX(before), fromZ = VillageMap.keyZ(before);
            int far = Math.max(Math.abs(x - fromX), Math.abs(z - fromZ));
            if (far == 0 || far > WALK_MOST) continue;
            map.walked(fromX, fromZ, x, z);
        }
        if (entry.stood.size() > village.getVillagers().size()) {
            entry.stood.keySet().removeIf(id -> village.getModel(id) == null);
        }
        // Died or moved away: he is no longer one of the village's.
        for (UUID maker : List.copyOf(map.mapmakers.keySet())) {
            if (village.getModel(maker) == null) map.mapmaker(maker, null);
        }
    }

    private static void noteMapmaker(VillageMap map, VillagerModel model, NpcEntity npc) {
        if (npc.getProfession() == Profession.CARTOGRAPHER) {
            String name = model.name() == null ? "" : model.name();
            map.mapmaker(model.npcId, new VillageMap.Mapmaker(name, model.brain().cartographerSkillLevel()));
        } else if (map.mapmakers.containsKey(model.npcId)) {
            map.mapmaker(model.npcId, null);
        }
    }

    // =========================================================================
    // Files
    // =========================================================================

    @SubscribeEvent
    public static void onLevelSave(LevelEvent.Save event) {
        if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) saveAll();
    }

    /** The world is closed: what is left is written, and its files are let go before the next world opens. */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        saveAll();
        MAPS.clear();
        try {
            FILES.submit(() -> {}).get(30, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            LOGGER.warn("[VillageMaps] Still writing maps half a minute after the world closed.");
        }
    }

    private static void saveAll() {
        for (Entry entry : MAPS.values()) {
            VillageMap map = entry.map;
            if (map == null || !map.isDirty()) continue;
            byte[] bytes = MapCodec.write(map);
            map.saved();
            Path file = entry.folder.resolve(MAP_FILE);
            FILES.execute(() -> write(file, bytes));
        }
    }

    /** Beside the file first, then swapped in, so a crash while writing leaves the last good one. */
    private static void write(Path file, byte[] bytes) {
        try {
            Files.createDirectories(file.getParent());
            Path fresh = file.resolveSibling(file.getFileName() + ".new");
            try (OutputStream out = new java.util.zip.GZIPOutputStream(Files.newOutputStream(fresh), 1 << 14)) {
                out.write(bytes);
            }
            Files.move(fresh, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            LOGGER.error("[VillageMaps] Could not write {}", file, e);
        }
    }
}
