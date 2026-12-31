package com.alex.test.client;

import com.alex.test.village.villagers.builder.blueprint.BlueprintException;
import com.alex.test.village.villagers.builder.blueprint.BlueprintWriter;
import net.minecraft.Util;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;

/**
 * Saves a copied building on the player's computer, in
 * {@code towntopia/blueprints/copied/<name>.nbt}, where the desk's Copied tab
 * lists it, and renames and deletes the files there. Never overwrites: a taken name gets
 * " (2)", " (3)" and so on. Everything runs off the render thread.
 */
public final class CopiedBlueprintSaver {
    private CopiedBlueprintSaver() {}

    private static final int MAX_NAME = 48;
    private static final String FALLBACK = "Copied building";
    /** Names Windows will not use for a file, whatever the extension. */
    private static final Set<String> RESERVED = Set.of("con", "prn", "aux", "nul", "com1", "com2", "com3", "com4",
            "com5", "com6", "com7", "com8", "com9", "lpt1", "lpt2", "lpt3", "lpt4", "lpt5", "lpt6", "lpt7", "lpt8",
            "lpt9");

    /** A file name from what the player typed: letters, digits, spaces and - _ ( ) ' only. */
    public static String cleanName(String typed) {
        StringBuilder out = new StringBuilder();
        boolean space = false;
        for (int i = 0; i < typed.length() && out.length() < MAX_NAME; i++) {
            char c = typed.charAt(i);
            if (Character.isLetterOrDigit(c) || "-_()'".indexOf(c) >= 0) {
                if (space && !out.isEmpty()) out.append(' ');
                out.append(c);
                space = false;
            } else {
                space = true;
            }
        }
        String name = out.toString().trim();
        if (name.isEmpty()) return FALLBACK;
        if (RESERVED.contains(name.toLowerCase(Locale.ROOT))) return name + " building";
        return name;
    }

    /** Writes the file; the future gives where it went, or fails with the reason. */
    public static CompletableFuture<Path> save(Path gameDir, String name, byte[] bytes) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return write(BlueprintFiles.copiedFolder(gameDir), cleanName(name), bytes);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }, Util.backgroundExecutor());
    }

    /**
     * An ordered building's own file ({@code file}, as the server keeps it) as one of the player's copies. The future gives
     * the copy made of it before, if it is still there, else the new one; or it fails with the reason.
     */
    public static CompletableFuture<Path> keep(Path gameDir, String name, byte[] file) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                byte[] bytes = BlueprintWriter.asCopy(file);
                Path folder = BlueprintFiles.copiedFolder(gameDir), same = same(folder, bytes);
                return same != null ? same : write(folder, cleanName(name), bytes);
            } catch (IOException | BlueprintException e) {
                throw new CompletionException(e);
            }
        }, Util.backgroundExecutor());
    }

    /** A copy in this folder that holds just these bytes, or null. */
    @Nullable
    private static Path same(Path folder, byte[] bytes) {
        if (!Files.isDirectory(folder)) return null;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, "*.nbt")) {
            for (Path file : files) {
                if (Files.isRegularFile(file) && Files.size(file) == bytes.length && Arrays.equals(Files.readAllBytes(file), bytes)) return file;
            }
        } catch (IOException | DirectoryIteratorException e) {
            // Can't be told: then it is saved once more.
        }
        return null;
    }

    private static Path write(Path folder, String clean, byte[] bytes) throws IOException {
        Files.createDirectories(folder);
        for (int n = 1; n < 1000; n++) {
            Path file = folder.resolve(n == 1 ? clean + ".nbt" : clean + " (" + n + ").nbt");
            try {
                Files.write(file, bytes, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
                return file;
            } catch (FileAlreadyExistsException taken) {
                // Try the next number.
            }
        }
        throw new IOException("Every name like this one is taken.");
    }

    /** Gives a copy another name, in the folder it lies in; the future gives where it is now, or fails with the reason. */
    public static CompletableFuture<Path> rename(Path gameDir, Path file, String name) {
        String clean = cleanName(name);
        return CompletableFuture.supplyAsync(() -> {
            try {
                checkCopy(gameDir, file);
                String old = file.getFileName().toString();
                String end = old.substring(Math.max(0, old.lastIndexOf('.')));
                for (int n = 1; n < 1000; n++) {
                    Path target = file.resolveSibling(n == 1 ? clean + end : clean + " (" + n + ")" + end);
                    if (target.getFileName().toString().equals(old)) return file;
                    if (Files.exists(target)) {
                        // Taken, unless it is this very file: Windows takes "tower" and "Tower" for one name.
                        if (!Files.isSameFile(file, target)) continue;
                        Path between = Files.createTempFile(file.getParent(), "renaming", ".tmp");
                        Files.delete(between);
                        Files.move(file, between);
                        try {
                            return Files.move(between, target);
                        } catch (IOException e) {
                            Files.move(between, file);
                            throw e;
                        }
                    }
                    try {
                        return Files.move(file, target);
                    } catch (FileAlreadyExistsException taken) {
                        // Try the next number.
                    }
                }
                throw new IOException("Every name like this one is taken.");
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }, Util.backgroundExecutor());
    }

    /** Deletes a copy for good; one that is gone already counts as deleted. The future fails with the reason. */
    public static CompletableFuture<Void> delete(Path gameDir, Path file) {
        return CompletableFuture.runAsync(() -> {
            try {
                if (Files.notExists(file, LinkOption.NOFOLLOW_LINKS)) return;
                checkCopy(gameDir, file);
                Files.delete(file);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }, Util.backgroundExecutor());
    }

    /** Nothing but a building file inside the folders the Copied tab lists is ever renamed or deleted. */
    private static void checkCopy(Path gameDir, Path file) throws IOException {
        if (!Files.isRegularFile(file) || !BlueprintFiles.hasBlueprintExtension(file)) {
            throw new IOException("Not a building file: " + file);
        }
        Path folder = file.toAbsolutePath().normalize().getParent().toRealPath();
        for (Path copies : new Path[] {BlueprintFiles.copiedFolder(gameDir), BlueprintFiles.oldCopiedFolder(gameDir)}) {
            if (Files.isDirectory(copies) && folder.startsWith(copies.toRealPath())) return;
        }
        throw new IOException("Not one of the player's copies: " + file);
    }
}
