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

    /** The folders that hold a village, newest first. */
    static List<String> names(MinecraftServer server) {
        List<String> out = new ArrayList<>();
        Path root = root(server);
        if (!Files.isDirectory(root)) return out;
        try (Stream<Path> folders = Files.list(root)) {
            folders.filter(folder -> Files.isRegularFile(folder.resolve("village.nbt")))
                    .map(folder -> folder.getFileName().toString())
                    .sorted(Comparator.reverseOrder()).limit(MOST_LISTED).forEach(out::add);
        } catch (IOException e) {
            LOGGER.warn("[Village delete] Could not list the backups: {}", e.toString());
        }
        return out;
    }

    /** Writes everything and reads it back. Throws, with nothing deleted yet, when any of it fails. */
    static String write(MinecraftServer server, VillageManager village, String name, String by,
                        List<Entity> people, List<ItemFrame> frames) throws IOException {
        server.saveEverything(true, true, true);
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

        copySavedData(server, dir);
        copyLand(server, village, level, dir);
        writeReadme(dir, folder, village, level, name, by);
        return folder;
    }

    private static void copySavedData(MinecraftServer server, Path dir) throws IOException {
        Path data = server.getWorldPath(LevelResource.ROOT).resolve("data");
        if (!Files.isDirectory(data)) return;
        Files.createDirectories(dir.resolve("data"));
        List<Path> files;
        try (Stream<Path> listed = Files.list(data)) {
            files = listed.filter(Files::isRegularFile).toList();
        }
        for (Path file : files) {
            String fileName = file.getFileName().toString();
            if (!fileName.endsWith(".dat") || fileName.startsWith("map_")) continue;
            Files.copy(file, dir.resolve("data").resolve(fileName), StandardCopyOption.REPLACE_EXISTING);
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
                "Delete this folder once you're sure you don't need it."), StandardCharsets.UTF_8);
    }

    /** Someone or a frame of a deleted village loaded after the deletion: added to its backup. */
    static void addLate(MinecraftServer server, String folder, Entity entity) {
        Path dir = root(server).resolve(folder);
        if (!Files.isDirectory(dir)) return; // The backup was thrown away.
        try {
            CompoundTag tag = saved(entity);
            if (tag == null) return;
            Files.createDirectories(dir.resolve("late"));
            NbtIo.writeCompressed(tag, dir.resolve("late").resolve(entity.getUUID() + ".nbt"));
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
        for (Path file : files) out.add(read(file));
        return out;
    }

    private static CompoundTag read(Path file) throws IOException {
        return NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap());
    }

    @Nullable
    private static CompoundTag saved(Entity entity) {
        CompoundTag tag = new CompoundTag();
        return entity.saveAsPassenger(tag) ? tag : null;
    }
}
