package com.alex.test.client;

import com.alex.test.Tr;
import com.alex.test.LegacyModId;
import com.alex.test.DynamicVillages;
import com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintException;
import com.alex.test.village.villagers.builder.blueprint.BlueprintLimits;
import com.alex.test.village.villagers.builder.blueprint.BlueprintReader;
import com.alex.test.village.villagers.builder.blueprint.BlueprintRoomGuess;
import net.minecraft.Util;

import javax.annotation.Nullable;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;

/**
 * The schematic files on this computer that the Builder's desk lists: the usual
 * folders of WorldEdit, Litematica and structure blocks, plus the mod's own.
 *
 * <p>Nothing here touches the disk on the render thread. The folder scan and every
 * file read run on {@link Util#backgroundExecutor()}; the screen calls {@link #poll()}
 * each tick to pick results up, and at most one file is read for its list line at a
 * time, so a folder of hundreds of schematics never stalls a frame or hogs the pool.
 * One instance per open screen: {@link #close()} stops the reading.
 */
public final class BlueprintFiles {
    private static final String[] EXTENSIONS = {".nbt", ".schem", ".schematic", ".litematic"};
    /** Folder levels searched under each root (the root's own files are level 1). */
    private static final int MAX_DEPTH = 6;
    /** Listed at most, of the player's copies and of all other files each. */
    public static final int MAX_FILES = 500;
    /** Files read for their list line ("Kitchen · 9×7"); the rest show only their format. */
    private static final int MAX_SUMMARIES = 300;

    /** Which tab of the desk a file belongs to; THEME files come from {@link BlueprintThemes}. */
    public enum Source { FILES, COPIED, THEME }

    /**
     * One file: where it is, its name without extension, the folder it came from ("schematics/castles"), its size.
     * A theme building shipped in the mod or a resource pack has no file: {@code resource}
     * says where it is, and {@code path} is only a key. {@code type} is the building its theme says it is, "" when it says nothing.
     */
    public record Entry(Path path, String name, String folder, long bytes, Source source,
                        @Nullable net.minecraft.resources.ResourceLocation resource, String type) {
        public Entry(Path path, String name, String folder, long bytes, Source source) {
            this(path, name, folder, bytes, source, null, "");
        }

        /** "castles" for a file in schematics/castles; "" for one right in the folder. */
        public String subfolder() {
            int at = folder.indexOf('/');
            return at < 0 || source == Source.THEME ? "" : folder.substring(at + 1);
        }

        public boolean tooBig() {
            return bytes > BlueprintLimits.MAX_FILE_BYTES;
        }
    }

    /**
     * What a file holds, for its list line. {@code error} is the player-readable reason
     * when it cannot be read; then the sizes are 0.
     */
    public record Summary(@Nullable TokenType guess, int sizeX, int sizeY, int sizeZ, @Nullable String error) {}

    private final Path gameDir;
    @Nullable private CompletableFuture<List<Entry>> scan;
    private List<Entry> entries = List.of();
    private boolean scanned;
    /** A refresh came in while a scan ran: look once more when it ends (a file saved meanwhile). */
    private boolean scanAgain;
    // Render thread only: written by poll, read by the screen.
    private final Map<Path, Summary> summaries = new HashMap<>();
    @Nullable private CompletableFuture<Summary> summarising;
    @Nullable private Entry summarisingEntry;
    private int started;
    private boolean closed;

    public BlueprintFiles(Path gameDir) {
        this.gameDir = gameDir;
    }

    /** Where copied buildings are saved; the Copied tab lists this folder. */
    public static Path copiedFolder(Path gameDir) {
        return gameDir.resolve(DynamicVillages.MODID).resolve("blueprints").resolve("copied");
    }

    /** Where files dragged onto the desk from elsewhere on the computer are kept; listed under Files. */
    public static Path droppedFolder(Path gameDir) {
        return gameDir.resolve(DynamicVillages.MODID).resolve("blueprints").resolve("dropped");
    }

    /** The scan lists this file already: it lies in one of the searched folders, not too deep. */
    static boolean inListedFolder(Path gameDir, Path file) {
        Path path = file.toAbsolutePath().normalize();
        for (Root root : roots(gameDir)) {
            Path base = root.path().toAbsolutePath().normalize();
            if (path.startsWith(base) && base.relativize(path).getNameCount() <= MAX_DEPTH) return true;
        }
        return false;
    }

    /** Starts (again) looking through the folders; the old list stays until the new one is in. */
    public void refresh() {
        if (closed) return;
        if (scan != null) {
            scanAgain = true;
            return;
        }
        scan = CompletableFuture.supplyAsync(() -> scan(gameDir), Util.backgroundExecutor());
    }

    /** Picks up finished work and starts the next file read. Call once per tick. */
    public void poll() {
        if (closed) return;
        if (scan != null && scan.isDone()) {
            entries = scan.isCompletedExceptionally() ? List.of() : scan.join();
            scan = null;
            scanned = true;
            started = 0;
            if (scanAgain) {
                scanAgain = false;
                refresh();
            }
        }
        if (summarising != null && summarising.isDone()) {
            if (!summarising.isCompletedExceptionally() && summarisingEntry != null) {
                summaries.put(summarisingEntry.path(), summarising.join());
            }
            summarising = null;
            summarisingEntry = null;
        }
        if (summarising != null) return;
        for (Entry entry : entries) {
            if (started >= MAX_SUMMARIES) return;
            if (summaries.containsKey(entry.path())) continue;
            if (entry.tooBig()) {
                summaries.put(entry.path(), new Summary(null, 0, 0, 0, Tr.s("screen.dynamicvillages.builder_desk.too_big", "Too big")));
                continue;
            }
            started++;
            summarisingEntry = entry;
            summarising = CompletableFuture.supplyAsync(() -> summarise(entry), Util.backgroundExecutor());
            return;
        }
    }

    public boolean scanned() {
        return scanned;
    }

    /** A look through the folders is running or waiting to run. */
    public boolean scanning() {
        return scan != null || scanAgain;
    }

    /** The files of one tab, sorted by name. */
    public List<Entry> entries(Source source) {
        List<Entry> out = new ArrayList<>();
        for (Entry entry : entries) {
            if (entry.source() == source) out.add(entry);
        }
        return out;
    }

    /** The file's list line, or null while it has not been read yet. */
    @Nullable
    public Summary summary(Entry entry) {
        return summaries.get(entry.path());
    }

    /** False once the cap of files read for their list line is used up and this one has none. */
    public boolean willRead(Entry entry) {
        return summaries.containsKey(entry.path()) || started < MAX_SUMMARIES;
    }

    /** Records what a full read (the selected file) found, so its list line need not read it again. */
    public void putSummary(Entry entry, Summary summary) {
        summaries.put(entry.path(), summary);
    }

    /** Goes on after {@link #close}: another screen lay over the desk for a while. The folders are looked through again. */
    public void reopen() {
        if (!closed) return;
        closed = false;
        scanAgain = false;
        refresh();
    }

    /** Stops reading; results still on their way are dropped. */
    public void close() {
        closed = true;
        if (scan != null) scan.cancel(false);
        if (summarising != null) summarising.cancel(false);
        scan = null;
        summarising = null;
    }

    /** As {@link #read(Entry, boolean)}, the land around the building kept. */
    public static Blueprint read(Entry entry) throws BlueprintException {
        return read(entry, true);
    }

    /**
     * Reads and parses a whole file. Slow (disk, unpacking, the DataFixer for old files):
     * call it off the render thread.
     *
     * @param keepGround for a file that is a whole box ({@link BlueprintReader#read(byte[], String, boolean)})
     */
    public static Blueprint read(Entry entry, boolean keepGround) throws BlueprintException {
        byte[] bytes;
        if (entry.resource() != null) {
            var resource = net.minecraft.client.Minecraft.getInstance().getResourceManager().getResource(entry.resource());
            if (resource.isEmpty()) throw new BlueprintException(Tr.c("screen.dynamicvillages.builder_desk.not_in_pack", "This building is missing from its theme pack."));
            try (java.io.InputStream in = resource.get().open()) {
                bytes = in.readNBytes(BlueprintLimits.MAX_FILE_BYTES + 1);
            } catch (IOException e) {
                throw new BlueprintException(Tr.c("screen.dynamicvillages.builder_desk.building_not_opened", "This building can't be opened."), e);
            }
            BlueprintLimits.checkFileSize(bytes.length);
        } else {
            try {
                BlueprintLimits.checkFileSize(Files.size(entry.path()));
                bytes = Files.readAllBytes(entry.path());
            } catch (IOException e) {
                throw new BlueprintException(Tr.c("screen.dynamicvillages.builder_desk.file_not_opened", "This file can't be opened. It may have been moved or deleted."), e);
            }
        }
        // A theme building is named as its theme says, not after its file.
        String hint = entry.source() == Source.THEME ? entry.name().replace('/', ' ').replace('\\', ' ') + ".nbt"
                : entry.path().getFileName().toString();
        Blueprint blueprint = BlueprintReader.read(bytes, hint, keepGround);
        return blueprint.withKind(blueprint.kind().as(entry.type()));
    }

    /** Reads a file for its list line; slow, call it off the render thread. */
    public static Summary summarise(Entry entry) {
        try {
            Blueprint blueprint = read(entry);
            return new Summary(BlueprintRoomGuess.type(blueprint), blueprint.sizeX(), blueprint.sizeY(),
                    blueprint.sizeZ(), null);
        } catch (BlueprintException e) {
            return new Summary(null, 0, 0, 0, e.getMessage());
        } catch (RuntimeException e) {
            return new Summary(null, 0, 0, 0, Tr.s("screen.dynamicvillages.builder_desk.file_unreadable", "This file can't be read."));
        }
    }

    // =========================================================================
    // Folder scan (background thread)
    // =========================================================================

    /** A searched folder and the name the list shows for it. */
    private record Root(Path path, String folder) {}

    private static List<Root> roots(Path gameDir) {
        List<Root> roots = new ArrayList<>();
        // The mod's own folder first: what was dropped onto the desk lists however full "schematics" is.
        Path ownFolder = gameDir.resolve(DynamicVillages.MODID).resolve("blueprints");
        roots.add(new Root(ownFolder, "TownTopia"));
        // Files saved before the TownTopia rename stay in <game>/dynamicvillages and still list.
        Path oldFolder = LegacyModId.oldGameFolder(gameDir).resolve("blueprints");
        if (!oldFolder.equals(ownFolder)) roots.add(new Root(oldFolder, Tr.s("screen.dynamicvillages.builder_desk.old_folder", "TownTopia (old folder)")));
        roots.add(new Root(gameDir.resolve("schematics"), "schematics"));
        roots.add(new Root(gameDir.resolve("config").resolve("worldedit").resolve("schematics"), "WorldEdit"));
        return roots;
    }

    /** Where copies were saved before the TownTopia rename. */
    static Path oldCopiedFolder(Path gameDir) {
        return LegacyModId.oldGameFolder(gameDir).resolve("blueprints").resolve("copied");
    }

    private static List<Entry> scan(Path gameDir) {
        Path copied = copiedFolder(gameDir);
        Path oldCopied = oldCopiedFolder(gameDir);
        // Copies are counted by themselves: a folder full of downloads never pushes them off the list.
        List<Entry> copies = new ArrayList<>(), others = new ArrayList<>();
        String name = Tr.s("screen.dynamicvillages.builder_desk.copied_folder", "Copied");
        scanFolder(copies, copied, MAX_DEPTH - 1, name, Source.COPIED, path -> true);
        if (!oldCopied.equals(copied)) scanFolder(copies, oldCopied, MAX_DEPTH - 1, name, Source.COPIED, path -> true);
        for (Root root : roots(gameDir)) {
            scanFolder(others, root.path(), MAX_DEPTH, root.folder(), Source.FILES,
                    path -> !path.startsWith(copied) && !path.startsWith(oldCopied));
        }
        List<Entry> found = new ArrayList<>(copies);
        found.addAll(others);
        found.sort((a, b) -> a.name().compareToIgnoreCase(b.name()));
        return List.copyOf(found);
    }

    /** Adds this folder's building files to {@code found}, until that holds {@link #MAX_FILES}. */
    private static void scanFolder(List<Entry> found, Path root, int depth, String folder, Source source,
                                   Predicate<Path> wanted) {
        if (found.size() >= MAX_FILES || !Files.isDirectory(root)) return;
        try {
            // Some keep one folder for all their games and only a link to it here: a walk doesn't follow that by itself.
            Path real = root.toRealPath();
            Files.walkFileTree(real, Set.of(), depth, new SimpleFileVisitor<>() {
                @Override
                public FileVisitResult visitFile(Path file, BasicFileAttributes attributes) {
                    if (!hasBlueprintExtension(file) || !Files.isRegularFile(file)) return FileVisitResult.CONTINUE;
                    Path path = root.resolve(real.relativize(file));
                    if (wanted.test(path)) found.add(new Entry(path, baseName(path), folderOf(folder, root, path), sizeOf(path), source));
                    return found.size() < MAX_FILES ? FileVisitResult.CONTINUE : FileVisitResult.TERMINATE;
                }

                // A subfolder nobody may open, or one gone meanwhile: the files beside and after it still list.
                @Override
                public FileVisitResult visitFileFailed(Path file, IOException e) {
                    return FileVisitResult.CONTINUE;
                }

                @Override
                public FileVisitResult postVisitDirectory(Path folder, @Nullable IOException e) {
                    return FileVisitResult.CONTINUE;
                }
            });
        } catch (IOException | UncheckedIOException | SecurityException e) {
            // A folder that can't be read is skipped; the others still list.
        }
    }

    /** The folder's name with the subfolder the file lies in. */
    static String folderOf(String name, Path root, Path file) {
        Path sub = root.relativize(file).getParent();
        return sub == null ? name : name + "/" + sub.toString().replace('\\', '/');
    }

    static boolean hasBlueprintExtension(Path path) {
        return hasBlueprintExtension(path.getFileName().toString());
    }

    static boolean hasBlueprintExtension(String fileName) {
        String name = fileName.toLowerCase(Locale.ROOT);
        for (String extension : EXTENSIONS) {
            if (name.endsWith(extension)) return true;
        }
        return false;
    }

    static String baseName(Path path) {
        String name = path.getFileName().toString();
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    static long sizeOf(Path path) {
        try {
            return Files.size(path);
        } catch (IOException e) {
            return 0;
        }
    }
}
