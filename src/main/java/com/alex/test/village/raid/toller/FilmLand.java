package com.alex.test.village.raid.toller;

import com.alex.test.network.TollerPayloads;
import net.minecraft.network.protocol.game.ClientboundForgetLevelChunkPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.server.level.ChunkTrackingView;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * The land round him for those who see his arrival filmed from so far off that their game does not know it: lent to them for the
 * film and taken back after it. Minecraft itself only sends what lies within a player's view distance.
 */
final class FilmLand {

    /** Chunks each way round him. {@code CameraShot.LAND} draws as many. */
    static final int WIDE = 5;
    /** So many a player and tick, the nearest first: a slow line has to carry them. */
    private static final int A_TICK = 12;
    /** More room in the player's game than the furthest needs: they may be carried on by a horse or a cart. */
    private static final int SPARE = 2;
    private static final TicketType<ChunkPos> TICKET = TicketType.create("towntopia_film", Comparator.comparingLong(ChunkPos::toLong), 240);

    /** {@code wanted}: not sent yet. */
    private record Viewer(UUID player, List<ChunkPos> wanted, List<ChunkPos> sent) {}

    private final ServerLevel level;
    private final ChunkPos middle;
    private final List<Viewer> viewers = new ArrayList<>();

    FilmLand(ServerLevel level, ChunkPos middle) {
        this.level = level;
        this.middle = middle;
    }

    /** What this player's game lacks of it is on its way from now on, the ground under him at once. */
    void lendTo(ServerPlayer player) {
        ChunkTrackingView known = player.getChunkTrackingView();
        List<ChunkPos> wanted = new ArrayList<>();
        int furthest = 0;
        for (int x = middle.x - WIDE; x <= middle.x + WIDE; x++) for (int z = middle.z - WIDE; z <= middle.z + WIDE; z++) {
            if (known.contains(x, z)) continue;
            wanted.add(new ChunkPos(x, z));
            furthest = Math.max(furthest, player.chunkPosition().getChessboardDistance(x, z));
        }
        if (wanted.isEmpty()) return;
        wanted.sort(Comparator.comparingInt(middle::distanceSquared));
        // One further than is sent: a chunk is only sent when the ones beside it are there.
        if (viewers.isEmpty()) level.getChunkSource().addRegionTicket(TICKET, middle, WIDE + 1, middle);
        Viewer viewer = new Viewer(player.getUUID(), wanted, new ArrayList<>());
        viewers.add(viewer);
        PacketDistributor.sendToPlayer(player, new TollerPayloads.Land(furthest + SPARE, usual()));
        send(viewer, player);
    }

    void tick() {
        for (Viewer viewer : viewers) {
            if (!viewer.wanted.isEmpty() && level.getPlayerByUUID(viewer.player) instanceof ServerPlayer player) send(viewer, player);
        }
    }

    private void send(Viewer viewer, ServerPlayer player) {
        int left = A_TICK;
        for (Iterator<ChunkPos> all = viewer.wanted.iterator(); left > 0 && all.hasNext(); ) {
            ChunkPos at = all.next();
            LevelChunk chunk = level.getChunkSource().chunkMap.getChunkToSend(at.toLong());
            // Still being loaded: the next tick.
            if (chunk == null) continue;
            all.remove();
            // They have come nearer meanwhile, and Minecraft sends it.
            if (player.getChunkTrackingView().contains(at)) continue;
            player.connection.send(chunk.getAuxLightManager(at).sendLightDataTo(new ClientboundLevelChunkWithLightPacket(chunk, level.getLightEngine(), null, null)));
            viewer.sent.add(at);
            left--;
        }
    }

    /** The film is over. What a player has come near to meanwhile stays. */
    void takeBack() {
        for (Viewer viewer : viewers) {
            if (!(level.getPlayerByUUID(viewer.player) instanceof ServerPlayer player)) continue;
            for (ChunkPos at : viewer.sent) {
                if (!player.getChunkTrackingView().contains(at)) player.connection.send(new ClientboundForgetLevelChunkPacket(at));
            }
            PacketDistributor.sendToPlayer(player, new TollerPayloads.Land(0, usual()));
        }
        viewers.clear();
    }

    /** The view distance the players' games have been told. */
    private int usual() {
        return level.getServer().getPlayerList().getViewDistance();
    }
}
