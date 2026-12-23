package com.alex.test.network.compat;

import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.world.entity.player.Player;

import java.util.concurrent.CompletableFuture;

/**
 * What a payload handler knows about the payload it got (NeoForge's interface of the same name, for 1.20.1).
 * Handlers already run on the game thread (as on NeoForge 1.21), so {@link #enqueueWork} runs the task at once.
 */
public interface IPayloadContext {

    /** The sender on the server; the local player on the client. */
    Player player();

    PacketFlow flow();

    default CompletableFuture<Void> enqueueWork(Runnable task) {
        task.run();
        return CompletableFuture.completedFuture(null);
    }

    /** Sends a payload back the way this one came. */
    void reply(CustomPacketPayload payload);
}
