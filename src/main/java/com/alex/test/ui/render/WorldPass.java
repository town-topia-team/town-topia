package com.alex.test.ui.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import net.minecraft.client.Minecraft;

import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Consumer;

/**
 * Draws the mod's own meshes over the finished world, before the hand: a render pass on the main target's colour and
 * depth, opened from {@code RenderLevelStageEvent.AfterLevel} (the one stage with no pass of its own, and the same with
 * or without improved transparency). The level's projection and fog are still set then. Upload meshes before.
 */
public final class WorldPass {
    private WorldPass() {
    }

    public static void draw(String label, Consumer<RenderPass> body) {
        RenderTarget target = Minecraft.getInstance().gameRenderer.mainRenderTarget();
        GpuTextureView color = target.getColorTextureView();
        GpuTextureView depth = target.getDepthTextureView();
        if (color == null || depth == null) return;
        try (RenderPass pass = RenderSystem.getDevice().createCommandEncoder().createRenderPass(() -> label, color,
                Optional.empty(), depth, OptionalDouble.empty())) {
            RenderSystem.bindDefaultUniforms(pass);
            body.accept(pass);
        }
    }
}
