package com.alex.test.village.delete;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * The files of {@code deleted-villages} ({@link VillageBackup}), without the game: which folders are backups, copying
 * a file the game may write meanwhile, and keeping only so many backups when that is asked for.
 */
final class BackupFolders {

    /** The end of a backup folder still being copied. Never listed, never restorable. */
    static final String PARTIAL = ".partial";
    /** A partial folder this old is left over from a delete that never finished (the server stopped). */
    static final long STALE_PARTIAL_MS = 60L * 60 * 1000;
    /** How often one file is copied again when it changed while it was copied, before the backup fails. */
    private static final int COPY_TRIES = 10;
    /** How often a finished backup's rename is tried ({@link #rename}). */
    private static final int RENAME_TRIES = 5;
    /** A chunk too big for its region file (over 1 MB) is kept beside it in one of these. */
    private static final Pattern EXTERNAL_CHUNK = Pattern.compile("c\\.(-?\\d{1,8})\\.(-?\\d{1,8})\\.mcc");

    /** The end a backup's folder gets while {@link #prune} removes it, so nothing is added to it meanwhile. */
    static final String REMOVING = ".removing" + PARTIAL;

    /**
     * Held while a file is added to a backup ({@link #addTo}) and while {@link #prune} moves a backup aside: a file
     * goes into a backup that stays, or isn't written at all.
     */
    private static final Object FOLDERS = new Object();
    /** One prune at a time. */
    private static final Object PRUNING = new Object();

    /** What {@link #prune} removed, and what it could not. */
    record Pruned(List<String> removed, List<String> problems) {}

    /** Writes one file into a backup. */
    interface Write {
        void to(Path backup) throws IOException;
    }

    private BackupFolders() {}

    /**
     * Runs {@code write} on the backup folder {@code backup} unless that backup is gone (removed by {@link #prune}, or
     * never finished). False when it is gone: nothing is written then, and no folder is made.
     */
    static boolean addTo(Path backup, Write write) throws IOException {
        synchronized (FOLDERS) {
            if (!Files.isRegularFile(backup.resolve("village.nbt"))) return false;
            write.to(backup);
            return true;
        }
    }

    /** Every finished backup folder straight inside {@code root}, newest first (the name starts with the date). */
    static List<Path> backups(Path root) throws IOException {
        if (!Files.isDirectory(root)) return List.of();
        try (Stream<Path> folders = Files.list(root)) {
            return folders.filter(folder -> !folder.getFileName().toString().endsWith(PARTIAL)
                            && Files.isRegularFile(folder.resolve("village.nbt")))
                    .sorted(Comparator.comparing((Path folder) -> folder.getFileName().toString()).reversed())
                    .toList();
        }
    }

    /**
     * Keeps the newest {@code keep} backup folders in {@code root}, in the order the list shows them (by name, which
     * starts with the date), and removes the others. {@code justWritten} always stays and counts as one of them. 0
     * keeps them all. Partial folders an hour old (a delete that never finished) go too, but are not counted.
     * Folders that hold no backup are never touched. Each backup is first renamed to end in {@link #REMOVING}, then
     * removed: a villager added late ({@link #addTo}) goes in before the rename or not at all, never into a folder
     * half removed. A rename that fails leaves the backup as it is.
     */
    static Pruned prune(Path root, int keep, String justWritten, long now) {
        synchronized (PRUNING) {
            return pruneNow(root, keep, justWritten, now);
        }
    }

    private static Pruned pruneNow(Path root, int keep, String justWritten, long now) {
        List<String> removed = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        if (!Files.isDirectory(root)) return new Pruned(removed, problems);
        try {
            List<Path> stale;
            try (Stream<Path> folders = Files.list(root)) {
                stale = folders.filter(folder -> folder.getFileName().toString().endsWith(PARTIAL)
                        && Files.isDirectory(folder) && olderThan(folder, now - STALE_PARTIAL_MS)).toList();
            }
            for (Path folder : stale) deleteTree(folder, problems);
            if (keep <= 0) return new Pruned(removed, problems);
            List<Path> backups = backups(root);
            int kept = backups.stream().anyMatch(folder -> folder.getFileName().toString().equals(justWritten)) ? 1 : 0;
            for (Path folder : backups) {
                String name = folder.getFileName().toString();
                if (name.equals(justWritten)) continue;
                if (kept < keep) {
                    kept++;
                    continue;
                }
                Path aside = folder.resolveSibling(name + REMOVING);
                // Left by an earlier prune that could not delete it all: cleared first, or the rename fails.
                if (Files.exists(aside) && !deleteTree(aside, problems)) continue;
                try {
                    synchronized (FOLDERS) {
                        Files.move(folder, aside);
                    }
                } catch (IOException e) {
                    problems.add("could not remove " + name + ": " + e);
                    continue;
                }
                // Left over if this fails: a stale partial folder, removed by a later prune.
                deleteTree(aside, problems);
                removed.add(name);
            }
        } catch (IOException e) {
            problems.add("could not list " + root.getFileName() + ": " + e);
        }
        return new Pruned(removed, problems);
    }

    /** Removes a folder and everything in it; false when some of it stayed (said in {@code problems}). */
    static boolean deleteTree(Path folder, List<String> problems) {
        if (!Files.exists(folder)) return true;
        List<Path> all;
        try (Stream<Path> walk = Files.walk(folder)) {
            all = walk.sorted(Comparator.reverseOrder()).toList();
        } catch (IOException e) {
            problems.add("could not remove " + folder.getFileName() + ": " + e);
            return false;
        }
        boolean gone = true;
        for (Path path : all) {
            try {
                Files.deleteIfExists(path);
            } catch (IOException e) {
                gone = false;
                problems.add("could not remove " + path + ": " + e);
            }
        }
        return gone;
    }

    /**
     * Gives a finished backup folder its name, in one step where the disk can. Tried a few times: on Windows a virus
     * scanner or the search index holding one of the new files for a moment makes it fail. Under half a second in all.
     */
    static void rename(Path from, Path to) throws IOException {
        for (int attempt = 1; ; attempt++) {
            try {
                try {
                    Files.move(from, to, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException e) {
                    Files.move(from, to);
                }
                return;
            } catch (FileSystemException e) {
                if (attempt >= RENAME_TRIES) throw e;
            }
            try {
                Thread.sleep(100L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("stopped while renaming " + from.getFileName());
            }
        }
    }

    private static boolean olderThan(Path file, long time) {
        try {
            return Files.getLastModifiedTime(file).toMillis() < time;
        } catch (IOException e) {
            return false;
        }
    }

    /** True for {@code c.<x>.<z>.mcc}, a chunk kept outside its region file, when that region is one of {@code regions}. */
    static boolean isExternalChunkIn(String fileName, int[] regions) {
        Matcher match = EXTERNAL_CHUNK.matcher(fileName);
        if (!match.matches()) return false;
        int x = Integer.parseInt(match.group(1)) >> 5;
        int z = Integer.parseInt(match.group(2)) >> 5;
        return x >= regions[0] && x <= regions[2] && z >= regions[1] && z <= regions[3];
    }

    /**
     * Copies a file the game may be writing at the same moment: the world goes on while the backup is copied, and a
     * region file is written in place. The copy counts only when the file reads the same right after it; otherwise
     * it is copied again. Every state of the file in that time is from before the delete, so any steady copy will do.
     * Read as a stream, which lets the game go on writing: Windows' own file copy may refuse a file being written to.
     */
    static void copyChecked(Path from, Path to) throws IOException {
        for (int attempt = 1; ; attempt++) {
            try (InputStream in = Files.newInputStream(from)) {
                Files.copy(in, to, StandardCopyOption.REPLACE_EXISTING);
            }
            if (Files.mismatch(from, to) == -1L) return;
            if (attempt >= COPY_TRIES) throw new IOException(from.getFileName() + " kept changing while it was copied");
            try {
                Thread.sleep(100L * attempt);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IOException("stopped while copying " + from.getFileName());
            }
        }
    }
}
