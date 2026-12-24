package com.alex.test.village.delete;

import com.alex.test.entity.visitor.AbstractTravelerEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.storage.LevelResource;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import com.alex.test.util.LegacyNbt;

/**
 * A deleted village's backup: a folder in {@code <world>/deleted-villages}.
 * <ul>
 *   <li>{@code village.nbt}: the village's saved entry, its people and its token frames. {@code /village delete
 *   restore} reads it.</li>
 *   <li>{@code late/}: people and frames that were in unloaded chunks, added as they load.</li>
 *   <li>{@code data/} and {@code world/}: the world's saved data and the region files of the village's land, to put
 *   back by hand with the server stopped.</li>
 * </ul>
 */
final class VillageBackup {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int MOST_LISTED = 50;

    private VillageBackup() {}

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
        Path root = root(server);
        if (!Files.isDirectory(root)) return out;
        try (Stream<Path> folders = Files.list(root)) {
            folders.filter(folder -> Files.isRegularFile(folder.resolve("village.nbt")))
                    .map(folder -> folder.getFileName().toString())
                    .sorted(Comparator.reverseOrder()).forEach(out::add);
        } catch (IOException e) {
            LOGGER.warn("[Village delete] Could not list the backups: {}", e.toString());
        }
        return out;
    }

    /**
     * True when {@code folder} is one backup folder straight inside {@link #root} holding a village: any of them,
     * not only the ones listed. Nothing that leads out of that folder ({@code ..}, a slash) counts.
     */
    static boolean exists(MinecraftServer server, String folder) {
        if (folder.isBlank() || folder.contains("/") || folder.contains("\\") || folder.startsWith(".")) return false;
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

    private static void markDimension(CompoundTag tag, Entity entity) {
        tag.putString(DIMENSION, entity.level().dimension().identifier().toString());
    }

    /**
     * Writes everything and reads it back. Throws, with nothing deleted yet, when any of it fails. The caller saves
     * the world first, so the copied files are of this moment (unless an admin turned saving off).
     */
    static String write(MinecraftServer server, VillageManager village, String name, String by,
                        List<Entity> people, List<ItemFrame> frames) throws IOException {
        UUID id = village.getVillageId();
        ServerLevel level = village.getLevel();
        String folder = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date())
                + "_" + name.replaceAll("[^A-Za-z0-9]+", "-").replaceAll("^-|-$", "")
                + "_" + id.toString().substring(0, 8);
        Path dir = root(server).resolve(folder);
        Files.createDirectories(dir);

        CompoundTag registry = VillageManagerRegistry.get(server).saveVillage(id);
        if (registry == null) throw new IOException("the village isn't in the saved data");
        CompoundTag out = new CompoundTag();
        out.put("registry", registry);
        LegacyNbt.putUUID(out, "village", id);
        out.putString("name", name);
        out.putString("deletedBy", by);
        out.putLong("deletedAt", System.currentTimeMillis());
        out.putString("dimension", level.dimension().identifier().toString());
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
        if (LegacyNbt.list(check, "people", Tag.TAG_COMPOUND).size() != peopleTag.size()
                || LegacyNbt.list(check, "frames", Tag.TAG_COMPOUND).size() != framesTag.size()) {
            throw new IOException("the backup file does not read back");
        }

        copySavedData(server, dir);
        copyLand(server, village, level, dir);
        writeReadme(dir, folder, village, level, name, by);
        return folder;
    }

    /**
     * 26.3: the world's saved data is no longer one flat folder. What 1.21.1 kept in {@code <world>/data} is spread
     * over {@code <world>/data} (the whole world's) and the overworld's own {@code data} folder, each with a folder
     * per mod; TownTopia's own files are in the second. Both are copied under the same paths as in the world, so the
     * copy can be laid over the world folder. Left out as on 1.21.1: the maps' pictures.
     */
    private static void copySavedData(MinecraftServer server, Path dir) throws IOException {
        Path world = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
        Path maps = world.resolve("data").resolve("minecraft").resolve("maps");
        for (Path data : List.of(world.resolve("data"), DimensionType.getStorageFolder(Level.OVERWORLD, world).resolve("data"))) {
            if (!Files.isDirectory(data)) continue;
            Files.createDirectories(dir.resolve("data"));
            List<Path> files;
            try (Stream<Path> walked = Files.walk(data)) {
                files = walked.filter(Files::isRegularFile).toList();
            }
            for (Path file : files) {
                String fileName = file.getFileName().toString();
                if (!fileName.endsWith(".dat") || fileName.startsWith("map_")) continue;
                if (file.getParent().equals(maps) && !fileName.equals("last_id.dat")) continue;    // 1.21.1's map_<n>.dat
                Path to = dir.resolve("data").resolve(world.relativize(file).toString());
                Files.createDirectories(to.getParent());
                Files.copy(file, to, StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    private static void copyLand(MinecraftServer server, VillageManager village, ServerLevel level, Path dir)
            throws IOException {
        int[] land = village.landChunks();
        if (land == null) return;
        Path dimension = DimensionType.getStorageFolder(level.dimension(), server.getWorldPath(LevelResource.ROOT));
        for (String kind : new String[] {"region", "entities", "poi"}) {
            for (int x = land[0] >> 5; x <= land[2] >> 5; x++) {
                for (int z = land[1] >> 5; z <= land[3] >> 5; z++) {
                    Path file = dimension.resolve(kind).resolve("r." + x + "." + z + ".mca");
                    if (!Files.isRegularFile(file)) continue;
                    Path to = dir.resolve("world").resolve(kind);
                    Files.createDirectories(to);
                    Files.copy(file, to.resolve(file.getFileName().toString()), StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }

    private static void writeReadme(Path dir, String folder, VillageManager village, ServerLevel level,
                                    String name, String by) throws IOException {
        Files.writeString(dir.resolve("README.txt"), String.join(System.lineSeparator(),
                "Backup of a TownTopia village, made before it was deleted.",
                "",
                "Village:    " + name + " (" + village.getVillageId() + ")",
                "Deleted by: " + by + ", " + new Date(),
                "Dimension:  " + level.dimension().identifier() + ", Town Hall at " + village.getBellPos().toShortString(),
                "",
                "To put the village back, in the game, as an operator:",
                "  /village delete restore " + folder,
                "That brings back the village (land, claim, rules, buildings), its villagers and its tokens.",
                "",
                "If the land itself has to go back too: stop the server, and copy the files in world/region, world/entities",
                "and world/poi over the ones in the world's dimension folder. They cover whole 512 x 512 block regions, so",
                "everything built in them since then is undone, not only the village. data/ holds the world's saved data",
                "of that moment, in the same folders as in the world.",
                "Delete this folder once you're sure you don't need it."), StandardCharsets.UTF_8);
    }

    /** Someone or a frame of a deleted village loaded after the deletion: added to its backup. */
    static void addLate(MinecraftServer server, String folder, Entity entity) {
        Path dir = root(server).resolve(folder);
        if (!Files.isDirectory(dir)) return; // The backup was thrown away.
        try {
            CompoundTag tag = saved(entity);
            if (tag == null) return;
            Path late = dir.resolve("late");
            Files.createDirectories(late);
            // Written beside it and then moved in, so a crash mid-write never leaves a half file there.
            Path temp = late.resolve(entity.getUUID() + ".nbt.tmp");
            NbtIo.writeCompressed(tag, temp);
            Files.move(temp, late.resolve(entity.getUUID() + ".nbt"), StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[Village delete] Could not add {} to the backup {}: {}", entity.getName().getString(), folder,
                    e.toString());
        }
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
        CompoundTag tag = LegacyNbt.saveEntityWithId(entity);
        if (tag == null) return null;
        markDimension(tag, entity);
        return tag;
    }
}
