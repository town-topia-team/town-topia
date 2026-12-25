package com.alex.test.village.delete;

import com.alex.test.entity.visitor.AbstractTravelerEntity;
import com.alex.test.mixin.ChunkMapAccessor;
import com.alex.test.mixin.EntityStorageAccessor;
import com.alex.test.mixin.PersistentEntitySectionManagerAccessor;
import com.alex.test.mixin.SectionStorageAccessor;
import com.alex.test.mixin.ServerLevelEntityAccessor;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.mojang.logging.LogUtils;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.chunk.storage.EntityStorage;
import net.minecraft.world.level.chunk.storage.IOWorker;
import net.minecraft.world.level.chunk.storage.SimpleRegionStorage;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.entity.EntityPersistentStorage;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.IOUtilities;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * A deleted village's backup: a folder in {@code <world>/deleted-villages}.
 * <ul>
 *   <li>{@code village.nbt}: the village's saved entry, its people and its token frames. {@code /village delete
 *   restore} reads it.</li>
 *   <li>{@code late/}: people and frames that were in unloaded chunks, added as they load.</li>
 *   <li>{@code data/} and {@code world/}: the world's saved data and the region files of the village's land, to put
 *   back by hand with the server stopped.</li>
 * </ul>
 * It is written in two steps so the server does not stand still while files are copied: {@link #start} saves the
 * world and copies the files on IO threads into {@code <folder>.partial}, and {@link #finish}, on the server thread
 * once that is done, adds {@code village.nbt} and gives the folder its name. The village is deleted only after that.
 * Every backup is kept unless {@code deletedVillageBackups} says how many ({@link #prune}).
 */
final class VillageBackup {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MOST_LISTED = 50;

    private VillageBackup() {}

    /** One backup on its way: its files are being copied in the background. */
    static final class Job {
        private final String folder;
        private final Path partial;
        private final CompletableFuture<Void> copied;
        private final int startTick;

        private Job(String folder, Path partial, CompletableFuture<Void> copied, int startTick) {
            this.folder = folder;
            this.partial = partial;
            this.copied = copied;
            this.startTick = startTick;
        }

        /** True once the copying is over, done or failed. */
        boolean done() {
            return copied.isDone();
        }

        /** Why the copying failed, or null when it worked (or is not over yet). */
        @Nullable
        Throwable failure() {
            if (!copied.isCompletedExceptionally()) return null;
            try {
                copied.join();
                return null;
            } catch (CompletionException | CancellationException e) {
                return e.getCause() != null ? e.getCause() : e;
            }
        }

        int startTick() {
            return startTick;
        }
    }

    static Path root(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("deleted-villages").normalize();
    }

    /** The newest {@value #MOST_LISTED} folders that hold a village, newest first: what the list and the suggestions show. */
    static List<String> names(MinecraftServer server) {
        List<String> all = allNames(server);
        return all.size() > MOST_LISTED ? all.subList(0, MOST_LISTED) : all;
    }

    /** Every folder that holds a village, newest first. */
    static List<String> allNames(MinecraftServer server) {
        List<String> out = new ArrayList<>();
        try {
            for (Path folder : BackupFolders.backups(root(server))) out.add(folder.getFileName().toString());
        } catch (IOException e) {
            LOGGER.warn("[Village delete] Could not list the backups: {}", e.toString());
        }
        return out;
    }

    /**
     * True when {@code folder} is one backup folder straight inside {@link #root} holding a village: any of them,
     * not only the ones listed. Nothing that leads out of that folder ({@code ..}, a slash) counts, nor one still
     * being written.
     */
    static boolean exists(MinecraftServer server, String folder) {
        if (folder.isBlank() || folder.contains("/") || folder.contains("\\") || folder.startsWith(".")
                || folder.endsWith(BackupFolders.PARTIAL)) {
            return false;
        }
        Path root = root(server);
        Path dir = root.resolve(folder).normalize();
        return root.equals(dir.getParent()) && Files.isRegularFile(dir.resolve("village.nbt"));
    }

    /**
     * Where an entity of the backup was, beside its own saved data: restore puts it back in that dimension. A
     * villager can be away from its village's (a trip through a Nether portal). Older backups have none: the
     * village's own dimension.
     */
    static final String DIMENSION = "TownTopiaDimension";

    /** The village's storage limits ({@code StorageLimits.saveVillage}); absent when it had none, and in older backups. */
    static final String STORAGE_LIMITS = "storageLimits";

    private static void markDimension(CompoundTag tag, Entity entity) {
        tag.putString(DIMENSION, entity.level().dimension().location().toString());
    }

    // =========================================================================
    // Step one: save, then copy in the background
    // =========================================================================

    /**
     * Saves the world and starts copying the saved data and the land's region files into a new partial folder, on IO
     * threads. Nothing is deleted, and the village's own entry is not written yet ({@link #finish}). Throws when the
     * folder can't be made.
     */
    static Job start(MinecraftServer server, VillageManager village, String name) throws IOException {
        UUID id = village.getVillageId();
        ServerLevel level = village.getLevel();
        String folder = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date())
                + "_" + name.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-|-$", "")
                + "_" + id.toString().substring(0, 8);
        Path partial = root(server).resolve(folder + BackupFolders.PARTIAL);
        Files.createDirectories(partial);
        Path world = server.getWorldPath(LevelResource.ROOT);
        Path data = world.resolve("data");
        Path dimension = DimensionType.getStorageFolder(level.dimension(), world);
        int[] land = village.landChunks();
        int[] regions = land == null ? null : new int[] {land[0] >> 5, land[1] >> 5, land[2] >> 5, land[3] >> 5};

        CompletableFuture<Void> copied;
        try {
            copied = save(server, level, data, partial).thenRunAsync(() -> {
                try {
                    if (regions != null) copyLand(dimension, regions, partial);
                } catch (IOException e) {
                    throw new CompletionException(e);
                }
            }, Util.ioPool());
        } catch (RuntimeException | Error e) { // No job to discard: the folder just made goes here.
            BackupFolders.deleteTree(partial, new ArrayList<>());
            throw e;
        }
        return new Job(folder, partial, copied, server.getTickCount());
    }

    /**
     * Saves every level, and completes once what it saved is on disk and its saved data is copied into {@code dir}
     * ({@link #copyOnSaveQueue}).
     * <p>
     * Minecraft's full save ({@code flush}) waits for the disk on the server thread, for every dimension: that was
     * the freeze. Here the server thread only saves as an autosave does (the chunk, entity and point-of-interest data
     * go to their IO workers, the saved data to NeoForge's IO queue), and the future waits for those queues instead.
     * For the village's level the 10 second chunk save cooldown is emptied first, so every changed chunk is saved
     * now, as a full save would. When the IO workers can't be reached (another chunk system, such as Moonrise), the
     * full save runs as before: everything is on disk when it returns.
     */
    private static CompletableFuture<Void> save(MinecraftServer server, ServerLevel level, Path data, Path dir) {
        List<Supplier<CompletableFuture<Void>>> workers = ioWorkers(level);
        if (workers == null) {
            server.saveEverything(true, true, false);
            return copyOnSaveQueue(data, dir);
        }
        ((ChunkMapAccessor) level.getChunkSource().chunkMap).dv$chunkSaveCooldowns().clear();
        server.saveEverything(true, false, false);
        List<CompletableFuture<Void>> onDisk = new ArrayList<>();
        for (Supplier<CompletableFuture<Void>> worker : workers) onDisk.add(worker.get());
        onDisk.add(copyOnSaveQueue(data, dir));
        return CompletableFuture.allOf(onDisk.toArray(CompletableFuture[]::new));
    }

    /**
     * Copies the saved data ({@code data/*.dat}) as the next job on the queue NeoForge writes those files on, one after
     * another: after this save's files, and before any later save can write (or swap in) one while it is copied. Nothing
     * may be thrown out of the job: that queue would skip every later save of the world.
     */
    private static CompletableFuture<Void> copyOnSaveQueue(Path data, Path dir) {
        CompletableFuture<Void> copied = new CompletableFuture<>();
        IOUtilities.withIOWorker(() -> {
            try {
                copySavedData(data, dir);
                copied.complete(null);
            } catch (Throwable e) {
                copied.completeExceptionally(e);
            }
        });
        return copied;
    }

    /** What says when the level's chunk, entity and point-of-interest saves are on disk; null when out of reach. */
    @Nullable
    private static List<Supplier<CompletableFuture<Void>>> ioWorkers(ServerLevel level) {
        if (ModList.get() != null && ModList.get().isLoaded("moonrise")) return null;
        try {
            if (!(level.getChunkSource().chunkMap.chunkScanner() instanceof IOWorker chunks)) return null;
            EntityPersistentStorage<?> stored = ((PersistentEntitySectionManagerAccessor)
                    ((ServerLevelEntityAccessor) level).dv$entityManager()).dv$permanentStorage();
            if (!(stored instanceof EntityStorage entityStorage)) return null;
            SimpleRegionStorage entities = ((EntityStorageAccessor) entityStorage).dv$entityRegions();
            SimpleRegionStorage poi = ((SectionStorageAccessor) level.getPoiManager()).dv$sectionRegions();
            return List.of(() -> chunks.synchronize(false), () -> entities.synchronize(false),
                    () -> poi.synchronize(false));
        } catch (RuntimeException e) { // A storage another mod replaced.
            LOGGER.warn("[Village delete] Saving the world in the background isn't possible here ({}), so it is "
                    + "saved the slow way.", e.toString());
            return null;
        }
    }

    private static void copySavedData(Path data, Path dir) throws IOException {
        if (!Files.isDirectory(data)) return;
        Files.createDirectories(dir.resolve("data"));
        List<Path> files;
        try (Stream<Path> listed = Files.list(data)) {
            files = listed.filter(Files::isRegularFile).toList();
        }
        for (Path file : files) {
            String fileName = file.getFileName().toString();
            if (!fileName.endsWith(".dat") || fileName.startsWith("map_")) continue;
            BackupFolders.copyChecked(file, dir.resolve("data").resolve(fileName));
        }
    }

    /** The region files ({@code regions}: smallest x and z, then biggest) of the land, and their big chunks. */
    private static void copyLand(Path dimension, int[] regions, Path dir) throws IOException {
        for (String kind : new String[] {"region", "entities", "poi"}) {
            Path from = dimension.resolve(kind);
            if (!Files.isDirectory(from)) continue;
            Path to = dir.resolve("world").resolve(kind);
            List<Path> files = new ArrayList<>();
            for (int x = regions[0]; x <= regions[2]; x++) {
                for (int z = regions[1]; z <= regions[3]; z++) {
                    Path file = from.resolve("r." + x + "." + z + ".mca");
                    if (Files.isRegularFile(file)) files.add(file);
                }
            }
            try (Stream<Path> listed = Files.list(from)) {
                listed.filter(file -> BackupFolders.isExternalChunkIn(file.getFileName().toString(), regions)).forEach(files::add);
            }
            for (Path file : files) {
                Files.createDirectories(to);
                BackupFolders.copyChecked(file, to.resolve(file.getFileName().toString()));
            }
        }
    }

    // =========================================================================
    // Step two: the village's own entry, on the server thread
    // =========================================================================

    /**
     * Once the job's copying is done: writes the village's saved entry, its people and its frames
     * ({@code village.nbt}) and reads them back, adds the read-me, and gives the folder its name. Throws, with
     * nothing deleted yet, when any of it fails. The world was saved before the people and frames were looked for,
     * and the copied files are of that save or a moment later, always from before the delete (unless an admin turned
     * saving off).
     */
    static String finish(MinecraftServer server, Job job, VillageManager village, String name, String by,
                         List<Entity> people, List<ItemFrame> frames) throws IOException {
        UUID id = village.getVillageId();
        ServerLevel level = village.getLevel();
        Path dir = job.partial;
        if (!Files.isDirectory(dir)) throw new IOException("the backup folder is gone");

        CompoundTag registry = VillageManagerRegistry.get(server).saveVillage(id);
        if (registry == null) throw new IOException("the village isn't in the saved data");
        CompoundTag out = new CompoundTag();
        out.put("registry", registry);
        CompoundTag limits = com.alex.test.village.building.StorageLimits.get(server).saveVillage(id);
        if (limits != null) out.put(STORAGE_LIMITS, limits);
        out.putUUID("village", id);
        out.putString("name", name);
        out.putString("deletedBy", by);
        out.putLong("deletedAt", System.currentTimeMillis());
        out.putString("dimension", level.dimension().location().toString());
        out.putLong("bell", village.getBellPos().asLong());
        out.putInt("radius", village.getGraphChunkRadius());
        ListTag peopleTag = new ListTag();
        for (Entity person : people) {
            CompoundTag tag = saved(person);
            if (tag != null) peopleTag.add(tag);
            else if (!(person instanceof AbstractTravelerEntity)) {
                throw new IOException("could not save " + person.getName().getString());
            }
        }
        out.put("people", peopleTag);
        ListTag framesTag = new ListTag();
        for (ItemFrame frame : frames) {
            CompoundTag tag = saved(frame);
            if (tag == null) throw new IOException("could not save a token frame");
            framesTag.add(tag);
        }
        out.put("frames", framesTag);
        Path file = dir.resolve("village.nbt");
        NbtIo.writeCompressed(out, file);
        CompoundTag check = read(file);
        if (check.getList("people", Tag.TAG_COMPOUND).size() != peopleTag.size()
                || check.getList("frames", Tag.TAG_COMPOUND).size() != framesTag.size()) {
            throw new IOException("the backup file does not read back");
        }
        writeReadme(dir, job.folder, village, level, name, by);

        Path target = root(server).resolve(job.folder);
        if (Files.exists(target)) throw new IOException("a backup called " + job.folder + " is there already");
        BackupFolders.rename(dir, target);
        return job.folder;
    }

    /** A backup that won't be used: its partial folder goes once the copying is over. */
    static void discard(Job job) {
        job.copied.handle((done, failed) -> null).thenRunAsync(() -> {
            List<String> problems = new ArrayList<>();
            BackupFolders.deleteTree(job.partial, problems);
            for (String problem : problems) LOGGER.warn("[Village delete] {}", problem);
        }, Util.ioPool());
    }

    // =========================================================================
    // Only the newest few
    // =========================================================================

    /**
     * On an IO thread: keeps the newest {@code keep} backups and removes the rest ({@link BackupFolders#prune}). 0
     * keeps them all. Completes with how many went.
     */
    static CompletableFuture<Integer> prune(MinecraftServer server, int keep, String justWritten) {
        Path root = root(server);
        return CompletableFuture.supplyAsync(() -> {
            BackupFolders.Pruned pruned = BackupFolders.prune(root, keep, justWritten, System.currentTimeMillis());
            for (String name : pruned.removed()) {
                LOGGER.info("[Village delete] Removed the old backup {} (only the newest {} are kept).", name, keep);
            }
            for (String problem : pruned.problems()) LOGGER.warn("[Village delete] {}", problem);
            return pruned.removed().size();
        }, Util.ioPool());
    }

    private static void writeReadme(Path dir, String folder, VillageManager village, ServerLevel level,
                                    String name, String by) throws IOException {
        Files.writeString(dir.resolve("README.txt"), String.join(System.lineSeparator(),
                "Backup of a TownTopia village, made before it was deleted.",
                "",
                "Village:    " + name + " (" + village.getVillageId() + ")",
                "Deleted by: " + by + ", " + new Date(),
                "Dimension:  " + level.dimension().location() + ", Town Hall at " + village.getBellPos().toShortString(),
                "",
                "To put the village back, in the game, as an operator:",
                "  /village delete restore " + folder,
                "That brings back the village (land, claim, rules, buildings), its villagers and its tokens.",
                "",
                "If the land itself has to go back too: stop the server, and copy the files in world/region, world/entities",
                "and world/poi over the ones in the world's dimension folder. They cover whole 512 x 512 block regions, so",
                "everything built in them since then is undone, not only the village. data/ holds the world's saved data",
                "of that moment.",
                "Every backup is kept, unless deletedVillageBackups in the mod's common settings says how many. Delete",
                "this folder once you're sure you don't need it."),
                StandardCharsets.UTF_8);
    }

    /** Someone or a frame of a deleted village loaded after the deletion: added to its backup. */
    static void addLate(MinecraftServer server, String folder, Entity entity) {
        Path dir = root(server).resolve(folder);
        try {
            CompoundTag tag = saved(entity);
            if (tag == null) return;
            // Not while an old backup is being pruned (BackupFolders.prune): into a backup that stays, or not at all.
            boolean added = BackupFolders.addTo(dir, backup -> {
                Path late = backup.resolve("late");
                Files.createDirectories(late);
                // Written beside it and then moved in, so a crash mid-write never leaves a half file there.
                Path temp = late.resolve(entity.getUUID() + ".nbt.tmp");
                NbtIo.writeCompressed(tag, temp);
                Files.move(temp, late.resolve(entity.getUUID() + ".nbt"), StandardCopyOption.REPLACE_EXISTING);
            });
            if (!added) {
                LOGGER.info("[Village delete] {} loaded after the backup {} was pruned; removed without a backup.",
                        entity.getName().getString(), folder);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[Village delete] Could not add {} to the backup {}: {}", entity.getName().getString(), folder,
                    e.toString());
        }
    }

    /**
     * Everyone a restore could bring back: the members and people of every backup, and those added late. Reads files
     * only, so any thread will do. Throws when a backup can't be read.
     */
    static Set<UUID> villagers(MinecraftServer server) throws IOException {
        Set<UUID> out = new HashSet<>();
        for (Path backup : BackupFolders.backups(root(server))) {
            String folder = backup.getFileName().toString();
            CompoundTag saved = read(server, folder);
            out.addAll(VillageManagerRegistry.villagersIn(saved.getCompound("registry")));
            List<CompoundTag> people = readLate(server, folder);
            for (Tag person : saved.getList("people", Tag.TAG_COMPOUND)) people.add((CompoundTag) person);
            for (CompoundTag person : people) if (person.hasUUID("NpcId")) out.add(person.getUUID("NpcId"));
        }
        return out;
    }

    static CompoundTag read(MinecraftServer server, String folder) throws IOException {
        return read(root(server).resolve(folder).resolve("village.nbt"));
    }

    /** Everyone and every frame in {@code late/}. */
    static List<CompoundTag> readLate(MinecraftServer server, String folder) throws IOException {
        Path late = root(server).resolve(folder).resolve("late");
        List<CompoundTag> out = new ArrayList<>();
        if (!Files.isDirectory(late)) return out;
        List<Path> files;
        try (Stream<Path> listed = Files.list(late)) {
            files = listed.toList();
        }
        for (Path file : files) {
            if (!file.getFileName().toString().endsWith(".nbt")) continue;
            // One unreadable file (a crash while it was written) must not keep the whole village from coming back.
            try {
                out.add(read(file));
            } catch (IOException | RuntimeException e) {
                LOGGER.warn("[Village delete] Skipped {} of {}: it can't be read ({}).", file.getFileName(), folder,
                        e.toString());
            }
        }
        return out;
    }

    private static CompoundTag read(Path file) throws IOException {
        return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
    }

    /** The entity as saved, with the dimension it is in ({@link #DIMENSION}); null when it can't be saved. */
    @Nullable
    private static CompoundTag saved(Entity entity) {
        CompoundTag tag = new CompoundTag();
        if (!entity.saveAsPassenger(tag)) return null;
        markDimension(tag, entity);
        return tag;
    }
}
