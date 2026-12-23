package com.alex.test.mixin;

import com.alex.test.client.ClientCostLog;
import com.alex.test.client.CrowdBatching;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.VertexSorting;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Counts and times every batch sent to the graphics card ({@code RenderType.end}: one upload
 * and one draw call) for the {@code [ClientCost]} lines ({@link ClientCostLog}). One flag check
 * while logging is off. {@code require = 0}: if another mod or a Minecraft update changes the
 * method, the count stays 0 and the game runs on.
 *
 * <p>Also hands {@code client.CrowdBatching} the {@code sortOnUpload} flag, private in 1.20.1.
 */
@Mixin(RenderType.class)
public abstract class RenderTypeDrawMixin implements CrowdBatching.SortedType {

    @Shadow @Final private boolean sortOnUpload;

    @Override
    public boolean dv$sortOnUpload() {
        return sortOnUpload;
    }

    // 1.20.1's end() also runs for a buffer that never started (no draw): only a building one
    // starts the clock. HEAD/RETURN, not INVOKE points, so a mod that overwrites end() cannot
    // crash the game. The span now also covers end()'s build and sort.
    @Inject(method = "end(Lcom/mojang/blaze3d/vertex/BufferBuilder;Lcom/mojang/blaze3d/vertex/VertexSorting;)V",
            at = @At("HEAD"), require = 0)
    private void dynamicvillages$drawStart(BufferBuilder bufferBuilder, VertexSorting sorting, CallbackInfo ci) {
        if (bufferBuilder.building()) ClientCostLog.drawStart();
    }

    @Inject(method = "end(Lcom/mojang/blaze3d/vertex/BufferBuilder;Lcom/mojang/blaze3d/vertex/VertexSorting;)V",
            at = @At("RETURN"), require = 0)
    private void dynamicvillages$drawEnd(BufferBuilder bufferBuilder, VertexSorting sorting, CallbackInfo ci) {
        ClientCostLog.drawEnd();                         // no-op when the clock never started
    }
}
