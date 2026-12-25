package com.alex.test.village.brain;

import com.alex.test.LegacyModId;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.slf4j.Logger;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryNotEmptyException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.FileTime;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import javax.annotation.Nullable;

/**
 * Append-only text log for one villager's daily decisions and events.
 *
 * <p>The file lives at {@code <world>/dynamicvillages/diaries/<short-id>.log}
 * (the old save name on purpose, like every name the mod writes into worlds),
 * so each world keeps its own and deleting the world deletes them. Each server
 * session appends a header line so multiple sessions in the same log are
 * distinguishable.
 *
 * <p>Kept small (12-04): past {@link #MAX_BYTES} the oldest lines are cut until
 * about {@link #KEEP_BYTES} is left, on a background thread; lines written
 * meanwhile wait in memory. When a world starts, diaries nobody wrote to for
 * {@link #UNUSED_FOR} are deleted, and so is the pre-12-04 {@code villager-diaries}
 * folder in the game folder. Every open file is closed when the server stops,
 * or Windows could not delete the world while the game runs.
 *
 * <p>Every line begins with a compact timestamp produced by {@link #ts}:
 * <pre>
 *   [d3 t06420]  day 3, in-day tick 6420
 * </pre>
 *
 * <p>The file is opened on the first line written; nothing is written while
 * {@link #enabled} is off or for a quiet villager (the stress test crowd).
 * All public methods are null-safe: if the file could not be opened, calls
 * are silently ignored. Server thread only, except the trim and cleanup jobs.
 */
public final class VillagerDiary {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final DateTimeFormatter SESSION_FMT =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int FLUSH_EVERY = 30; // lines between auto-flushes

    /** A diary past this many bytes loses its oldest lines. */
    static final long MAX_BYTES = 1_000_000L;
    /** What a trim keeps: room for days of lines before the next trim. */
    static final long KEEP_BYTES = 750_000L;
    /** A diary nobody wrote to for this long is deleted when a world starts. */
    private static final Duration UNUSED_FOR = Duration.ofDays(14);
    /** Lines held in memory while a trim runs; past this the oldest waiting ones are dropped. */
    private static final int MAX_WAITING = 4_000;
    /** Where diaries were written before 12-04: the game folder, every world mixed. */
    private static final String OLD_FOLDER = "villager-diaries";

    /** One background thread for every trim and cleanup, so two never touch the same file at once. */
    private static final ExecutorService FILES = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "TownTopia diary files");
        thread.setDaemon(true);
        return thread;
    });
    /** Diaries holding a file (or a trim) now: closed together when the server stops. */
    private static final Set<VillagerDiary> OPEN = ConcurrentHashMap.newKeySet();

    /**
     * Diaries on for everyone ({@code /villager diary on|off}, not saved; on after a restart).
     * Off: nothing is written and no new file is opened.
     */
    public static volatile boolean enabled = true;

    private final UUID npcId;
    /** True while this villager writes nothing (the stress test crowd); asked on each line. */
    private final BooleanSupplier quiet;
    @Nullable private PrintWriter out;
    @Nullable private Path file;
    /** The file was tried (opened or failed): it is not tried again until {@link #close}. */
    private boolean opened;
    private boolean sessionHeaderWritten;
    /** The file's size as far as this diary knows: its size when opened plus what it wrote (about). */
    private long bytes;
    private int linesSinceFlush = 0;
    /** The trim under way on {@link #FILES}, or null. The writer is closed while it runs. */
    @Nullable private Future<?> trimming;
    /** Lines written while a trim runs, written out when it is done. */
    private final ArrayDeque<String> waiting = new ArrayDeque<>();

    public VillagerDiary(UUID npcId) {
        this(npcId, () -> false);
    }

    /**
     * The file is opened on the first line written, not here: a crowd of
     * hundreds that never writes, or writes nothing, keeps no file open.
     */
    public VillagerDiary(UUID npcId, BooleanSupplier quiet) {
        this.npcId = npcId;
        this.quiet = quiet;
    }

    /** Runs {@code task} on the diary file thread (the diary book uses it too, 12-04). */
    static void onFileThread(Runnable task) {
        FILES.submit(task);
    }

    /** This world's diary folder, or null while no server runs. */
    @Nullable
    public static Path folder() {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : folder(server);
    }

    private static Path folder(MinecraftServer server) {
        return server.getWorldPath(LevelResource.ROOT).resolve(LegacyModId.SAVE_PREFIX).resolve("diaries");
    }

    private void open() {
        Path dir = folder();
        if (dir == null) return; // no world yet: tried again on the next line
        opened = true;
        OPEN.add(this);
        try {
            Files.createDirectories(dir);
            file = dir.resolve(npcId.toString().substring(0, 8) + ".log");
            bytes = Files.exists(file) ? Files.size(file) : 0L;
            // A diary from before the cap, or one that grew while closed: trimmed before any new line.
            if (bytes > MAX_BYTES) startTrim();
            else openWriter();
        } catch (IOException e) {
            LOGGER.warn("[VillagerDiary] Could not open diary for {}: {}", npcId, e.getMessage());
            out = null;
            file = null;
            return;
        }
        if (!sessionHeaderWritten) {
            sessionHeaderWritten = true;
            write("");
            write("══════════════════════════════════════════════════════════════");
            write(String.format("  SESSION  %s", LocalDateTime.now().format(SESSION_FMT)));
            write("══════════════════════════════════════════════════════════════");
        }
    }

    private void openWriter() throws IOException {
        out = new PrintWriter(Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND));
    }

    /** Whether a line written now would land in the file: callers building a costly line may ask first. */
    public boolean writes() {
        return enabled && !quiet.getAsBoolean() && (!opened || out != null || trimming != null);
    }

    // =========================================================================
    // Public API — all calls are silently no-ops if the file couldn't be opened
    // =========================================================================

    /** Write one pre-formatted line. */
    public void log(String line) {
        if (!enabled || quiet.getAsBoolean()) return;
        if (!opened) open();
        if (!opened) return;
        write(line);
    }

    private void write(String line) {
        if (trimming != null && !finishTrimIfDone()) {
            if (waiting.size() >= MAX_WAITING) waiting.pollFirst();
            waiting.addLast(line);
            return;
        }
        if (out == null) return;
        out.println(line);
        // Characters, not bytes: close enough for a cap, and no copy of every line.
        bytes += line.length() + 1;
        if (++linesSinceFlush >= FLUSH_EVERY) { linesSinceFlush = 0; out.flush(); }
        if (bytes > MAX_BYTES) startTrim();
    }

    /** Closes the writer and hands the file to the background thread to lose its oldest lines. */
    private void startTrim() {
        if (file == null || trimming != null) return;
        if (out != null) {
            out.flush();
            out.close();
            out = null;
        }
        Path target = file;
        trimming = FILES.submit(() -> trim(target));
    }

    /** True when no trim is running any more; the writer is open again and the waiting lines written. */
    private boolean finishTrimIfDone() {
        if (trimming == null) return true;
        if (!trimming.isDone()) return false;
        trimming = null;
        try {
            openWriter();
            bytes = Files.size(file);
        } catch (IOException e) {
            LOGGER.warn("[VillagerDiary] Could not reopen diary for {}: {}", npcId, e.getMessage());
            out = null;
            waiting.clear();
            return true;
        }
        while (!waiting.isEmpty()) {
            String line = waiting.pollFirst();
            out.println(line);
            bytes += line.length() + 1;
        }
        out.flush();
        linesSinceFlush = 0;
        return true;
    }

    /**
     * Cuts the oldest lines of {@code file} until about {@link #KEEP_BYTES} is
     * left, at a line break, with a line at the top saying so. Written to a
     * side file and moved over the diary, so a failure leaves the diary whole.
     */
    static void trim(Path file) {
        try {
            byte[] all = Files.readAllBytes(file);
            if (all.length <= MAX_BYTES) return;
            int start = (int) (all.length - KEEP_BYTES);
            while (start < all.length && all[start - 1] != '\n') start++;
            byte[] note = String.format("... older lines removed %s (diaries keep about the last %d KB) ...%n",
                    LocalDateTime.now().format(SESSION_FMT), KEEP_BYTES / 1000).getBytes(StandardCharsets.UTF_8);
            Path temp = file.resolveSibling(file.getFileName() + ".tmp");
            try (OutputStream o = Files.newOutputStream(temp)) {
                o.write(note);
                o.write(all, start, all.length - start);
            }
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[VillagerDiary] Could not trim {}: {}", file.getFileName(), e.getMessage());
        }
    }

    /** {@code /villager diary [on|off]}: diaries for every villager, until the game restarts. */
    public static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.minecraft.commands.CommandSourceStack> commandTree() {
        return net.minecraft.commands.Commands.literal("diary")
                .requires(source -> source.hasPermission(2))
                .executes(ctx -> diaryReport(ctx.getSource()))
                .then(net.minecraft.commands.Commands.literal("on").executes(ctx -> {
                    enabled = true;
                    return diaryReport(ctx.getSource());
                }))
                .then(net.minecraft.commands.Commands.literal("off").executes(ctx -> {
                    enabled = false;
                    return diaryReport(ctx.getSource());
                }));
    }

    private static int diaryReport(net.minecraft.commands.CommandSourceStack source) {
        String text = enabled
                ? "Villager diaries on: <world>/" + LegacyModId.SAVE_PREFIX
                        + "/diaries/<id>.log, about 1 MB each at most (stress test crowd excepted)."
                : "Villager diaries off until /villager diary on or a restart.";
        source.sendSuccess(() -> net.minecraft.network.chat.Component.literal(text), false);
        return 1;
    }

    /** Force-flush the write buffer; also picks up a finished trim. */
    public void flush() {
        if (trimming != null) finishTrimIfDone();
        if (out != null) out.flush();
    }

    /**
     * The villager screen's Logs tab (operators): flushes, then reads the last lines of the
     * file on the diary thread (after any trim under way) and hands them to {@code done}
     * there, oldest first, at most {@code maxLines} and about {@code maxChars} in all.
     * Never reads on the game thread.
     */
    public void readTail(int maxLines, int maxChars, java.util.function.Consumer<List<String>> done) {
        flush();
        Path dir = folder();
        if (dir == null) {
            done.accept(List.of());
            return;
        }
        Path target = dir.resolve(npcId.toString().substring(0, 8) + ".log");
        FILES.submit(() -> done.accept(tail(target, maxLines, maxChars)));
    }

    static List<String> tail(Path file, int maxLines, int maxChars) {
        if (!Files.exists(file)) return List.of();
        try (java.nio.channels.SeekableByteChannel channel = Files.newByteChannel(file, StandardOpenOption.READ)) {
            long size = channel.size();
            // UTF-8 is at most 4 bytes a character; twice the characters covers the usual text.
            long from = Math.max(0L, size - maxChars * 2L);
            java.nio.ByteBuffer bytes = java.nio.ByteBuffer.allocate((int) (size - from));
            channel.position(from);
            while (bytes.hasRemaining() && channel.read(bytes) > 0) { }
            String text = new String(bytes.array(), 0, bytes.position(), StandardCharsets.UTF_8);
            java.util.ArrayList<String> lines = new java.util.ArrayList<>(List.of(text.split("\\R", -1)));
            if (from > 0 && !lines.isEmpty()) lines.remove(0); // cut through the middle of a line
            while (!lines.isEmpty() && lines.get(lines.size() - 1).isEmpty()) lines.remove(lines.size() - 1);
            int start = Math.max(0, lines.size() - maxLines);
            int chars = 0;
            int end = lines.size();
            for (int i = end - 1; i >= start; i--) {
                chars += lines.get(i).length() + 1;
                if (chars > maxChars) {
                    start = i + 1;
                    break;
                }
            }
            return List.copyOf(lines.subList(start, end));
        } catch (IOException | RuntimeException e) {
            return List.of("(could not read the diary: " + e.getMessage() + ")");
        }
    }

    /**
     * Writes what is waiting and lets go of the file. The next line opens it
     * again (with a new session header), in whatever world is running then.
     */
    public void close() {
        if (trimming != null) {
            try {
                trimming.get(5, TimeUnit.SECONDS);
            } catch (Exception ignored) {
                // A stuck trim: its waiting lines are lost, the diary itself is left as it was.
            }
            finishTrimIfDone();
            trimming = null;
        }
        if (out != null) { out.flush(); out.close(); }
        out = null;
        file = null;
        waiting.clear();
        opened = false;
        sessionHeaderWritten = false;
        linesSinceFlush = 0;
        OPEN.remove(this);
    }

    /** Server stopped: every diary lets go of its file, so the world folder can be moved or deleted. */
    public static void closeAll() {
        for (VillagerDiary diary : List.copyOf(OPEN)) diary.close();
        DiaryBook.worldClosed();
    }

    /**
     * World started: on the background thread, deletes this world's diaries and diary
     * books nobody wrote to for {@link #UNUSED_FOR} (and side files a crash left), then
     * the pre-12-04 {@code villager-diaries} folder in the game folder (its .log files only).
     * The book of a villager still on a village's roster, or in the backup of a deleted
     * village, stays ({@link DiaryCleanup}).
     */
    public static void onServerStarted(MinecraftServer server) {
        DiaryBook.worldOpened(server.overworld().getDayTime());
        Path dir = folder(server);
        Path oldDir = Path.of(OLD_FOLDER);
        Set<String> livingBooks = livingBooks(server);
        FILES.execute(() -> {
            deleteUnused(dir, withBackups(server, livingBooks));
            deleteOldFolder(oldDir);
        });
    }

    /**
     * The book names of every villager on a village's saved roster: running, paused and not yet loaded villages
     * (at world start most are still waiting for their dimension). Null when they can't be read, and when there is no
     * village at all: a village file that could not be read looks the same, and would cost every villager their diary.
     */
    @Nullable
    private static Set<String> livingBooks(MinecraftServer server) {
        try {
            var rosters = com.alex.test.village.VillageManagerRegistry.get(server).rosters();
            return rosters.isEmpty() ? null : DiaryCleanup.livingBooks(rosters);
        } catch (RuntimeException e) {
            LOGGER.warn("[VillagerDiary] Could not read the villages, so no diary book is cleaned up this time: {}",
                    e.toString());
            return null;
        }
    }

    /**
     * {@code livingBooks} and the books of everyone {@code /village delete restore} could bring back; null when the
     * backups can't be read. On the diary file thread.
     */
    @Nullable
    private static Set<String> withBackups(MinecraftServer server, @Nullable Set<String> livingBooks) {
        if (livingBooks == null) return null;
        try {
            Set<String> all = new java.util.HashSet<>(livingBooks);
            all.addAll(DiaryCleanup.livingBooks(List.of(
                    com.alex.test.village.delete.DeletedVillages.villagersInBackups(server))));
            return all;
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[VillagerDiary] Could not read the backups of deleted villages, so no diary book is cleaned up"
                    + " this time: {}", e.toString());
            return null;
        }
    }

    private static void deleteUnused(Path dir, @Nullable Set<String> livingBooks) {
        FileTime cutoff = FileTime.from(Instant.now().minus(UNUSED_FOR));
        List<String> problems = new java.util.ArrayList<>();
        int deleted = DiaryCleanup.deleteUnused(dir, cutoff, livingBooks, problems);
        for (String problem : problems) {
            if (problem.startsWith(DiaryCleanup.NO_LIST)) LOGGER.warn("[VillagerDiary] {}", problem);
            else LOGGER.debug("[VillagerDiary] {}", problem);
        }
        if (deleted > 0) LOGGER.info("[VillagerDiary] Deleted {} diaries unused for {} days", deleted, UNUSED_FOR.toDays());
    }

    private static void deleteOldFolder(Path oldDir) {
        if (!Files.isDirectory(oldDir)) return;
        int deleted = 0;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(oldDir, "*.log")) {
            for (Path path : files) {
                try {
                    if (Files.deleteIfExists(path)) deleted++;
                } catch (IOException e) {
                    LOGGER.debug("[VillagerDiary] Could not delete {}: {}", path.getFileName(), e.getMessage());
                }
            }
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("[VillagerDiary] Could not clean up the old diary folder: {}", e.getMessage());
            return;
        }
        try {
            Files.deleteIfExists(oldDir); // only when nothing else was in it
        } catch (DirectoryNotEmptyException ignored) {
            // Something that is not ours is in there: left alone.
        } catch (IOException e) {
            LOGGER.debug("[VillagerDiary] Could not delete the old diary folder: {}", e.getMessage());
        }
        LOGGER.info("[VillagerDiary] Removed {} diaries from the old {} folder; diaries now live in each world",
                deleted, OLD_FOLDER);
    }

    // =========================================================================
    // Timestamp helper — static so activities can use it without holding a ref
    // =========================================================================

    /**
     * Compact timestamp string: {@code [d3 t06420]} — village day 3 (see
     * VillageDays), in-day tick 6420. Pass to {@link #log} at the start of
     * every entry.
     */
    public static String ts(ServerLevel level) {
        long dt  = level.getDayTime();
        // Every line of one tick shares its stamp: made once a tick, not once a line.
        Stamp last = lastStamp;
        if (last != null && last.dayTime() == dt) return last.text();
        long day = EveningSchedule.dayIndex(dt) + 1;
        long t   = Math.floorMod(dt, 24_000L);
        String text = String.format("[d%d t%05d]", day, t);
        lastStamp = new Stamp(dt, text);
        return text;
    }

    private record Stamp(long dayTime, String text) {}

    /** The last stamp made; replaced whole, so a reader never sees half of one. */
    private static volatile Stamp lastStamp;
}
