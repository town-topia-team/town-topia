package com.alex.test.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectLinkedOpenHashMap;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Ends an endless loop of Minecraft 1.21.1 at "Saving world" (1.20.1, 1.21.11 and 26.3 do not have it).
 *
 * <p>A chunk that is let go gets an unload job. When it is wanted again first, it leaves {@code pendingUnloads}, but
 * its job stays queued. If that chunk is then in use, the job is "not ready" and queues itself again at once. In play
 * a tick's time ends that; closing a world has no such limit, and the work the chunk waits for runs on the same thread.
 * Reading a village's blocks at world start lets go of its chunks just before the player brings them back, so leaving
 * soon after loading ran into it.
 *
 * <p>Such a job can do nothing now: all it does is behind {@code pendingUnloads.remove(pos, holder)}. So it is not
 * queued again. If the chunk is let go once more, Minecraft makes a new job for it. {@code require = 0}: if the method
 * is not found, closing is as in plain Minecraft.
 */
@Mixin(ChunkMap.class)
public abstract class ChunkMapStaleUnloadMixin {

    @Shadow @Final private Long2ObjectLinkedOpenHashMap<ChunkHolder> pendingUnloads;

    @Inject(method = "scheduleUnload(JLnet/minecraft/server/level/ChunkHolder;)V", at = @At("HEAD"),
            cancellable = true, require = 0)
    private void dynamicvillages$dropStaleJob(long pos, ChunkHolder holder, CallbackInfo ci) {
        if (pendingUnloads.get(pos) != holder) ci.cancel();
    }
}
