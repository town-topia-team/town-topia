package com.alex.test.village.villagers.builder.project;

import com.alex.test.DynamicVillages;
import com.alex.test.network.BuildOrderPayloads;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * An ordered blueprint's file on its way to a player, in pieces: the client draws the building see-through on its site
 * from it, or builds it again ("Build again" on the desk). One file per player at a time, a new one no sooner than
 * {@link #WAIT_TICKS} after the last was begun. Read off the server thread. For a file that is missing one piece goes out
 * that says so: a file of no bytes. Server thread only.
 */
public final class BlueprintDownloads {
    private BlueprintDownloads() {}

    /** Bytes per piece, and pieces a tick. */
    public static final int CHUNK_BYTES = 30_000;
    private static final int PIECES_PER_TICK = 4;
    private static final int WAIT_TICKS = 40;

    private static final class Download {
        final String hash;
        final CompletableFuture<byte[]> file;
        int sent;

        Download(String hash, CompletableFuture<byte[]> file) {
            this.hash = hash;
            this.file = file;
        }
    }

    private static final Map<UUID, Download> DOWNLOADS = new HashMap<>();
    /** Server tick from which a player may be sent another. */
    private static final Map<UUID, Integer> FREE_AT = new HashMap<>();

    /** Sends the file, unless one is on its way to this player or was a moment ago: the client asks again. */
    static void start(ServerPlayer player, String hash) {
        int now = player.server.getTickCount();
        UUID id = player.getUUID();
        if (DOWNLOADS.containsKey(id) || now < FREE_AT.getOrDefault(id, 0)) return;
        FREE_AT.put(id, now + WAIT_TICKS);
        Path file = BlueprintStore.folder(player.server).resolve(hash + ".nbt");
        DOWNLOADS.put(id, new Download(hash, CompletableFuture.supplyAsync(() -> {
            try {
                return Files.readAllBytes(file);
            } catch (IOException e) {
                throw new UncheckedIOException(e);
            }
        }, Util.ioPool())));
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        if (DOWNLOADS.isEmpty()) return;
        MinecraftServer server = event.getServer();
        for (Iterator<Map.Entry<UUID, Download>> each = DOWNLOADS.entrySet().iterator(); each.hasNext(); ) {
            Map.Entry<UUID, Download> entry = each.next();
            Download download = entry.getValue();
            if (!download.file.isDone()) continue;
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || download.file.isCompletedExceptionally()) {
                if (player != null) {
                    DynamicVillages.LOGGER.debug("[Builder] No file {} of an ordered build", download.hash);
                    PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.GhostFile(download.hash, 0, 0, new byte[0]));
                }
                each.remove();
                continue;
            }
            byte[] bytes = download.file.join();
            for (int i = 0; i < PIECES_PER_TICK && download.sent < bytes.length; i++) {
                int end = Math.min(bytes.length, download.sent + CHUNK_BYTES);
                PacketDistributor.sendToPlayer(player, new BuildOrderPayloads.GhostFile(download.hash, bytes.length,
                        download.sent, Arrays.copyOfRange(bytes, download.sent, end)));
                download.sent = end;
            }
            if (download.sent >= bytes.length) each.remove();
        }
    }

    /** The player left the game or this world. */
    static void clear(ServerPlayer player) {
        DOWNLOADS.remove(player.getUUID());
        FREE_AT.remove(player.getUUID());
    }

    static void clearAll() {
        DOWNLOADS.clear();
        FREE_AT.clear();
    }
}
