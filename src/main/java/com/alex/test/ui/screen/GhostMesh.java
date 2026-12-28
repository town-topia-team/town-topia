package com.alex.test.ui.screen;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

import javax.annotation.Nullable;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Blocks of a blueprint for the world, see-through: run through the block tesselator a part a frame into one static
 * GPU buffer, which then costs two draws a frame (depth, then colour: only the nearest faces show). The Builder's
 * plan has one ({@link PlanWorldGhost}), an ordered building one per piece of it ({@link SiteGhost}). While it is
 * baked again the old blocks go on showing. Render thread only; {@link #close} frees the buffer.
 */
final class GhostMesh {
    private static final RenderType GHOST = RenderType.create("dynamicvillages_plan_ghost",
            DefaultVertexFormat.BLOCK, VertexFormat.Mode.QUADS, 256, false, true,
            RenderType.CompositeState.builder()
                    .setLightmapState(RenderStateShard.LIGHTMAP)
                    .setShaderState(RenderStateShard.RENDERTYPE_TRANSLUCENT_SHADER)
                    .setTextureState(RenderStateShard.BLOCK_SHEET_MIPPED)
                    .setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
                    .createCompositeState(false));
    private static final float[] PLAIN = {1.0F, 1.0F, 1.0F};

    // What is being baked; null when nothing is.
    @Nullable private Map<RenderType, RoomSchematicView.Recorder> recording;
    @Nullable private BlueprintPreviewView.PreviewLevel level;
    @Nullable private BlueprintGhost.Shape shape;
    @Nullable private int[] cells;
    private int next;
    @Nullable private VertexBuffer blocks;

    /** Begins with these cells of the blueprint; {@code level} is the stand-in world their models look at. */
    void start(BlueprintPreviewView.PreviewLevel level, BlueprintGhost.Shape shape, int[] cells) {
        recording = new LinkedHashMap<>();
        this.level = level;
        this.shape = shape;
        this.cells = cells;
        next = 0;
    }

    boolean baking() {
        return recording != null;
    }

    /** Bakes up to {@code most} blocks more; true when that was the last: they show from now on. {@code pulledIn}: see the recorder. */
    boolean step(Minecraft minecraft, int most, float pulledIn) {
        if (recording == null || level == null || shape == null || cells == null) return true;
        int end = Math.min(cells.length, next + most);
        BlueprintGhost.recordRange(minecraft, level, shape, cells, next, end, recording);
        next = end;
        if (end < cells.length) return false;
        List<BlueprintGhost.Recording> recordings = BlueprintGhost.recordings(recording);
        stop();
        Matrix4f identity = new Matrix4f();
        Matrix3f normal = new Matrix3f();
        try (ByteBufferBuilder bytes = new ByteBufferBuilder(1 << 20)) {
            BufferBuilder out = new BufferBuilder(bytes, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            for (BlueprintGhost.Recording recording : recordings) {
                if (pulledIn != 0) recording.vertices().pullIn(pulledIn);
                recording.vertices().replay(out, identity, normal, PLAIN);
            }
            blocks = VillageModelView.upload(blocks, out, VertexBuffer.Usage.STATIC);
        }
        return true;
    }

    private void stop() {
        recording = null;
        level = null;
        shape = null;
        cells = null;
    }

    /** Draws these together, tinted and see-through, as {@code modelView} places the blueprint's corner. */
    static void draw(Iterable<GhostMesh> meshes, Matrix4f modelView, Matrix4f projection, float red, float green, float blue,
                     float alpha) {
        boolean any = false;
        for (GhostMesh mesh : meshes) any |= mesh.blocks != null;
        if (!any) return;
        GHOST.setupRenderState();
        ShaderInstance shader = RenderSystem.getShader();
        if (shader != null) {
            RenderSystem.setShaderColor(red, green, blue, alpha);
            // Depth first, then colour where it matches: only the nearest faces show.
            RenderSystem.depthMask(true);
            RenderSystem.colorMask(false, false, false, false);
            drawAll(meshes, modelView, projection, shader);
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.depthMask(false);
            RenderSystem.depthFunc(org.lwjgl.opengl.GL11.GL_LEQUAL);
            drawAll(meshes, modelView, projection, shader);
            VertexBuffer.unbind();
            RenderSystem.setShaderColor(1.0F, 1.0F, 1.0F, 1.0F);
            RenderSystem.depthMask(true);
        }
        GHOST.clearRenderState();
    }

    private static void drawAll(Iterable<GhostMesh> meshes, Matrix4f modelView, Matrix4f projection, ShaderInstance shader) {
        for (GhostMesh mesh : meshes) {
            if (mesh.blocks == null) continue;
            mesh.blocks.bind();
            mesh.blocks.drawWithShader(modelView, projection, shader);
        }
    }

    /** Stops the baking and frees the buffer; it can be started again. */
    void close() {
        stop();
        if (blocks != null) blocks.close();
        blocks = null;
    }
}
