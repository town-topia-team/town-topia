package com.alex.test.village.brain;

import javax.annotation.Nullable;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Which files of the diary folder go when a world starts ({@link VillagerDiary#onServerStarted}): the operators' logs
 * ({@code .log}) and the players' diary books ({@code .book}, {@link DiaryBook}) nobody wrote to since {@code cutoff},
 * and side files a crash left ({@code .tmp}). A book stays, however old, while its villager is still on a village's
 * roster: one away from every player for weeks writes nothing, but its book is still its own. So does the book of
 * anyone in the backup of a deleted village, who comes back when it is restored. A dead villager's book is
 * not removed when it dies; it goes only once it has not been written to for that long, like a log.
 */
final class DiaryCleanup {

    /** How a problem that stopped the whole clean-up starts. */
    static final String NO_LIST = "Could not clean up diaries: ";

    private DiaryCleanup() {}

    /**
     * Deletes what is unused in {@code dir}. {@code livingBooks}: the file names ({@code <first 8 of the id>.book}) of
     * villagers on a roster, or null when the rosters could not be read (then no book goes this time). Runs on the
     * diary file thread, where every book and log is written, so nothing is written to a file while it is looked at.
     * What could not be deleted is added to {@code problems}. Returns how many files went.
     */
    static int deleteUnused(Path dir, FileTime cutoff, @Nullable Set<String> livingBooks, List<String> problems) {
        if (!Files.isDirectory(dir)) return 0;
        int deleted = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(dir, "*.{log,book,tmp}")) {
            for (Path path : files) {
                try {
                    if (unused(path, cutoff, livingBooks) && Files.deleteIfExists(path)) deleted++;
                } catch (IOException e) {
                    problems.add("Could not delete " + path.getFileName() + ": " + e.getMessage());
                }
            }
        } catch (IOException | RuntimeException e) {
            problems.add(NO_LIST + e.getMessage());
        }
        return deleted;
    }

    private static boolean unused(Path path, FileTime cutoff, @Nullable Set<String> livingBooks) throws IOException {
        String name = path.getFileName().toString();
        // Trims run on this same thread, so a .tmp here is a crash's leftover.
        if (name.endsWith(".tmp")) return true;
        if (name.endsWith(".book") && (livingBooks == null || livingBooks.contains(name))) return false;
        return Files.getLastModifiedTime(path).compareTo(cutoff) < 0;
    }

    /** The book names of everyone on these member lists. */
    static Set<String> livingBooks(Collection<? extends Collection<UUID>> rosters) {
        Set<String> books = new HashSet<>();
        for (Collection<UUID> roster : rosters) {
            for (UUID id : roster) books.add(bookName(id));
        }
        return books;
    }

    /** The book file name of a villager id, as {@link DiaryBook#fileOf} names it. */
    static String bookName(UUID npcId) {
        return npcId.toString().substring(0, 8) + ".book";
    }
}
