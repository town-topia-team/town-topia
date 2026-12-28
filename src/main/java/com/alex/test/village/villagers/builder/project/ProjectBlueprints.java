package com.alex.test.village.villagers.builder.project;

import com.alex.test.DynamicVillages;
import com.alex.test.village.villagers.builder.blueprint.Blueprint;
import com.alex.test.village.villagers.builder.blueprint.BlueprintReader;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.nio.file.Files;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Ordered blueprints read back from {@link BlueprintStore} for building, read off the
 * server thread once and kept while a project uses them. A read that fails (a disk that is busy, a
 * file held by a backup) is tried again {@link #RETRIES} times. Server thread only.
 */
public final class ProjectBlueprints {
    private ProjectBlueprints() {}

    /** Reads after the first one that failed, and the wait before each: 30 seconds. */
    private static final int RETRIES = 3, RETRY_TICKS = 600;

    private static final class Read {
        CompletableFuture<Blueprint> future;
        int retries;
        /** Server tick of the next try; -1 until the failure was seen. */
        int retryAt = -1;

        Read(CompletableFuture<Blueprint> future) {
            this.future = future;
        }
    }

    private static final Map<String, Read> CACHE = new HashMap<>();

    /** The stored blueprint (already turned), or null while it is being read or when it failed. */
    @Nullable
    public static Blueprint get(MinecraftServer server, String fileHash) {
        Read read = CACHE.computeIfAbsent(fileHash, hash -> new Read(start(server, hash)));
        if (!read.future.isDone()) return null;
        if (!read.future.isCompletedExceptionally()) return read.future.join();
        int now = server.getTickCount();
        if (read.retryAt < 0) {
            read.retryAt = now + RETRY_TICKS;
        } else if (read.retries < RETRIES && now >= read.retryAt) {
            read.retries++;
            read.retryAt = -1;
            read.future = start(server, fileHash);
        }
        return null;
    }

    private static CompletableFuture<Blueprint> start(MinecraftServer server, String hash) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                byte[] bytes = Files.readAllBytes(BlueprintStore.folder(server).resolve(hash + ".nbt"));
                return BlueprintReader.read(bytes, hash);
            } catch (Exception e) {
                DynamicVillages.LOGGER.warn("[Builder] Could not read ordered blueprint {}: {}", hash, e.toString());
                throw new java.util.concurrent.CompletionException(e);
            }
        }, Util.backgroundExecutor());
    }

    /** The last read failed (the file is missing or broken); it may still be tried again. */
    public static boolean failed(String fileHash) {
        Read read = CACHE.get(fileHash);
        return read != null && read.future.isCompletedExceptionally();
    }

    /** It failed every time: this file is not coming back. */
    public static boolean gaveUp(String fileHash) {
        return failed(fileHash) && CACHE.get(fileHash).retries >= RETRIES;
    }

    public static void forget(String fileHash) {
        CACHE.remove(fileHash);
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        CACHE.clear();
    }
}
