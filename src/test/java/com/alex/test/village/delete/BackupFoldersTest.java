package com.alex.test.village.delete;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BackupFoldersTest {

    private static final long HOUR = 60L * 60 * 1000;

    @TempDir
    Path root;

    private Path backup(String name) throws IOException {
        Path dir = Files.createDirectories(root.resolve(name));
        Files.writeString(dir.resolve("village.nbt"), "x");
        Files.createDirectories(dir.resolve("world").resolve("region"));
        Files.writeString(dir.resolve("world").resolve("region").resolve("r.0.0.mca"), "region");
        return dir;
    }

    private List<String> left() throws IOException {
        try (Stream<Path> listed = Files.list(root)) {
            return listed.map(path -> path.getFileName().toString()).sorted().toList();
        }
    }

    @Test
    void keepsOnlyTheNewestBackups() throws IOException {
        backup("2026-01-01_10-00-00_A_00000001");
        backup("2026-01-02_10-00-00_B_00000002");
        backup("2026-01-03_10-00-00_C_00000003");
        backup("2026-01-04_10-00-00_D_00000004");
        int removed = BackupFolders.prune(root, 2, "2026-01-04_10-00-00_D_00000004", System.currentTimeMillis())
                .removed().size();
        assertEquals(2, removed);
        assertEquals(List.of("2026-01-03_10-00-00_C_00000003", "2026-01-04_10-00-00_D_00000004"), left());
    }

    @Test
    void zeroKeepsThemAll() throws IOException {
        backup("2026-01-01_10-00-00_A_00000001");
        backup("2026-01-02_10-00-00_B_00000002");
        assertEquals(0, BackupFolders.prune(root, 0, "2026-01-02_10-00-00_B_00000002", System.currentTimeMillis())
                .removed().size());
        assertEquals(2, left().size());
    }

    @Test
    void theBackupJustWrittenAlwaysStays() throws IOException {
        // A clock set back: the new backup sorts before older ones, and still stays.
        backup("2025-06-01_10-00-00_New_00000009");
        backup("2026-01-01_10-00-00_A_00000001");
        backup("2026-01-02_10-00-00_B_00000002");
        BackupFolders.prune(root, 1, "2025-06-01_10-00-00_New_00000009", System.currentTimeMillis());
        assertEquals(List.of("2025-06-01_10-00-00_New_00000009"), left());
    }

    @Test
    void foldersThatAreNoBackupStay() throws IOException {
        backup("2026-01-01_10-00-00_A_00000001");
        backup("2026-01-02_10-00-00_B_00000002");
        Files.createDirectories(root.resolve("notes"));
        Files.writeString(root.resolve("readme.txt"), "mine");
        BackupFolders.prune(root, 1, "2026-01-02_10-00-00_B_00000002", System.currentTimeMillis());
        assertEquals(List.of("2026-01-02_10-00-00_B_00000002", "notes", "readme.txt"), left());
    }

    @Test
    void onlyOldPartialFoldersGo() throws IOException {
        Path old = Files.createDirectories(root.resolve("2026-01-01_10-00-00_A_00000001" + BackupFolders.PARTIAL));
        Files.writeString(old.resolve("r.0.0.mca"), "half");
        Path fresh = Files.createDirectories(root.resolve("2026-01-02_10-00-00_B_00000002" + BackupFolders.PARTIAL));
        long now = System.currentTimeMillis();
        Files.setLastModifiedTime(old, FileTime.fromMillis(now - 2 * HOUR));
        Files.setLastModifiedTime(fresh, FileTime.fromMillis(now));
        BackupFolders.prune(root, 0, "", now);
        assertEquals(List.of(fresh.getFileName().toString()), left());
    }

    @Test
    void aPartialFolderIsNeverABackup() throws IOException {
        backup("2026-01-01_10-00-00_A_00000001" + BackupFolders.PARTIAL);
        backup("2026-01-02_10-00-00_B_00000002");
        backup("2026-01-03_10-00-00_C_00000003");
        // The partial folder is fresh: it is neither counted nor removed.
        assertEquals(0, BackupFolders.prune(root, 2, "2026-01-03_10-00-00_C_00000003", System.currentTimeMillis())
                .removed().size());
        assertEquals(3, left().size());
    }

    @Test
    void aLateVillagerGoesIntoAKeptBackup() throws IOException {
        Path kept = backup("2026-01-02_10-00-00_B_00000002");
        assertTrue(BackupFolders.addTo(kept, dir -> {
            Files.createDirectories(dir.resolve("late"));
            Files.writeString(dir.resolve("late").resolve("a.nbt"), "villager");
        }));
        assertTrue(Files.isRegularFile(kept.resolve("late").resolve("a.nbt")));
    }

    @Test
    void aLateVillagerIsNotWrittenIntoAPrunedBackup() throws IOException {
        Path old = backup("2026-01-01_10-00-00_A_00000001");
        backup("2026-01-02_10-00-00_B_00000002");
        assertEquals(1, BackupFolders.prune(root, 1, "2026-01-02_10-00-00_B_00000002", System.currentTimeMillis())
                .removed().size());
        boolean[] ran = {false};
        assertFalse(BackupFolders.addTo(old, dir -> {
            ran[0] = true;
            Files.createDirectories(dir.resolve("late"));
        }));
        assertFalse(ran[0]);
        // No folder made for it, and nothing left of the removed one.
        assertEquals(List.of("2026-01-02_10-00-00_B_00000002"), left());
    }

    @Test
    void aLeftoverFromAnEarlierPruneDoesNotBlockTheNext() throws IOException {
        backup("2026-01-01_10-00-00_A_00000001");
        backup("2026-01-02_10-00-00_B_00000002");
        // A fresh leftover of the same name, not yet stale.
        Path leftover = Files.createDirectories(root.resolve("2026-01-01_10-00-00_A_00000001" + BackupFolders.REMOVING));
        Files.writeString(leftover.resolve("r.0.0.mca"), "region");
        assertEquals(1, BackupFolders.prune(root, 1, "2026-01-02_10-00-00_B_00000002", System.currentTimeMillis())
                .removed().size());
        assertEquals(List.of("2026-01-02_10-00-00_B_00000002"), left());
    }

    @Test
    void aBackupNotFinishedTakesNoLateVillager() throws IOException {
        Path partial = Files.createDirectories(root.resolve("2026-01-01_10-00-00_A_00000001" + BackupFolders.PARTIAL));
        assertFalse(BackupFolders.addTo(partial, dir -> Files.createDirectories(dir.resolve("late"))));
        assertFalse(Files.exists(partial.resolve("late")));
    }

    @Test
    void bigChunksOfTheLandsRegionsAreFound() {
        int[] regions = {-1, 0, 0, 1}; // Region x -1..0, z 0..1.
        assertTrue(BackupFolders.isExternalChunkIn("c.-1.5.mcc", regions));
        assertTrue(BackupFolders.isExternalChunkIn("c.31.63.mcc", regions));
        assertTrue(BackupFolders.isExternalChunkIn("c.-32.0.mcc", regions));
        assertFalse(BackupFolders.isExternalChunkIn("c.32.0.mcc", regions));
        assertFalse(BackupFolders.isExternalChunkIn("c.-33.0.mcc", regions));
        assertFalse(BackupFolders.isExternalChunkIn("c.0.64.mcc", regions));
        assertFalse(BackupFolders.isExternalChunkIn("r.0.0.mca", regions));
        assertFalse(BackupFolders.isExternalChunkIn("c.0.0.mcc.tmp", regions));
        assertFalse(BackupFolders.isExternalChunkIn("c.99999999999.0.mcc", regions));
    }

    @Test
    void aFileTheGameHasOpenIsStillCopied() throws IOException {
        Path from = Files.writeString(root.resolve("r.0.0.mca"), "region");
        try (var open = java.nio.channels.FileChannel.open(from, java.nio.file.StandardOpenOption.READ,
                java.nio.file.StandardOpenOption.WRITE)) {
            BackupFolders.copyChecked(from, root.resolve("copy.mca"));
        }
        assertEquals("region", Files.readString(root.resolve("copy.mca")));
    }

    @Test
    void aFinishedBackupGetsItsNameOnceAScannerLetsGoOfItsFiles() throws Exception {
        Path partial = backup("2026-01-01_10-00-00_A_00000001" + BackupFolders.PARTIAL);
        Path named = root.resolve("2026-01-01_10-00-00_A_00000001");
        var scanner = Files.newInputStream(partial.resolve("village.nbt"));
        Thread letsGo = new Thread(() -> {
            try {
                Thread.sleep(150);
                scanner.close();
            } catch (IOException | InterruptedException ignored) {
            }
        });
        letsGo.start();
        BackupFolders.rename(partial, named);
        letsGo.join();
        assertEquals(List.of("2026-01-01_10-00-00_A_00000001"), left());
        assertTrue(Files.isRegularFile(named.resolve("village.nbt")));
    }

    @Test
    void aRenameThatNeverWorksIsAnErrorNotAnEndlessWait() {
        org.junit.jupiter.api.Assertions.assertThrows(IOException.class,
                () -> BackupFolders.rename(root.resolve("gone"), root.resolve("named")));
    }

    @Test
    void aSteadyFileIsCopiedWhole() throws IOException {
        byte[] bytes = new byte[300_000];
        for (int i = 0; i < bytes.length; i++) bytes[i] = (byte) (i * 31);
        Path from = root.resolve("r.0.0.mca");
        Files.write(from, bytes);
        Path to = root.resolve("copy.mca");
        BackupFolders.copyChecked(from, to);
        assertArrayEquals(bytes, Files.readAllBytes(to));
    }
}
