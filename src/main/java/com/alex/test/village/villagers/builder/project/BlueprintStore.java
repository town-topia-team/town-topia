package com.alex.test.village.villagers.builder.project;

import com.alex.test.DynamicVillages;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * Ordered blueprints, saved with the world in {@code dynamicvillages/blueprints/<sha1>.nbt}
 * (a gzipped Sponge schematic, before 12-28 structure NBT; already turned and mirrored). The same
 * file ordered twice is stored once. Written off the server thread.
 */
public final class BlueprintStore {
    private BlueprintStore() {}

    public static Path folder(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve("dynamicvillages").resolve("blueprints");
    }

    public static String hash(byte[] bytes) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Writes the file if it is not there yet, or not whole, and looks at it again; completes with its hash. */
    public static CompletableFuture<String> save(MinecraftServer server, byte[] bytes) {
        String hash = hash(bytes);
        Path file = folder(server).resolve(hash + ".nbt");
        return CompletableFuture.supplyAsync(() -> {
            try {
                if (!whole(file, hash)) {
                    Files.createDirectories(file.getParent());
                    Path temp = file.resolveSibling(hash + ".tmp");
                    Files.write(temp, bytes);
                    Files.move(temp, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                    if (!whole(file, hash)) throw new IOException("not the same when read back: " + file.getFileName());
                }
                return hash;
            } catch (IOException e) {
                DynamicVillages.LOGGER.warn("[Builder] Could not save an ordered blueprint: {}", e.toString());
                throw new UncheckedIOException(e);
            }
        }, Util.ioPool());
    }

    /**
     * As the world starts: files no order uses any more go. Not at the moment the last order leaves the list: were the
     * game to crash before the world is saved, that order would be back, without its file.
     */
    static void sweep(Path folder, Set<String> used) {
        if (!Files.isDirectory(folder)) return;
        int gone = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                // Only what save() wrote; anything else in there is not ours.
                if (!name.matches("[0-9a-f]{40}\\.(nbt|tmp)") || name.endsWith(".nbt") && used.contains(name.substring(0, 40))) continue;
                Files.delete(file);
                gone++;
            }
        } catch (IOException | DirectoryIteratorException e) {
            DynamicVillages.LOGGER.warn("[Builder] Could not clear away old ordered blueprints: {}", e.toString());
        }
        if (gone > 0) DynamicVillages.LOGGER.info("[Builder] {} blueprint files of orders that are gone were removed", gone);
    }

    /** The file is there and holds what was written (its name is the hash of that). */
    private static boolean whole(Path file, String hash) throws IOException {
        return Files.exists(file) && hash(Files.readAllBytes(file)).equals(hash);
    }
}
