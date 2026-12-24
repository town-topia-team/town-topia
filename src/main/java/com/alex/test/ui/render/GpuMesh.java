package com.alex.test.ui.render;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.renderer.rendertype.PreparedRenderType;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.jspecify.annotations.Nullable;

import java.util.List;

/**
 * A static vertex buffer on the GPU, drawn many frames: 1.21.1's {@code VertexBuffer} for the mod's cached meshes
 * (the desk's land and blocks, the ghosts, the boxes). Uploaded outside any render pass, drawn inside one with a
 * pipeline from {@link UiRender}. Free it with {@link #close}.
 */
public final class GpuMesh implements AutoCloseable {
    private static final Vector4fc WHITE = new Vector4f(1F, 1F, 1F, 1F);

    private final GpuBuffer buffer;
    private final int vertexCount, indexCount;
    private final PrimitiveTopology topology;
    private boolean closed;

    private GpuMesh(GpuBuffer buffer, int vertexCount, int indexCount, PrimitiveTopology topology) {
        this.buffer = buffer;
        this.vertexCount = vertexCount;
        this.indexCount = indexCount;
        this.topology = topology;
    }

    /**
     * Uploads what {@code builder} holds, freeing {@code old} (1.21.1 reused the buffer; a new one costs the same).
     * Null when the builder was empty. Never call it inside a render pass.
     */
    public static @Nullable GpuMesh upload(@Nullable GpuMesh old, BufferBuilder builder) {
        MeshData mesh = builder.build();
        if (old != null) old.close();
        if (mesh == null) return null;
        try {
            MeshData.DrawState state = mesh.drawState();
            GpuBuffer buffer = RenderSystem.getDevice().createBuffer(() -> "TownTopia mesh",
                    GpuBuffer.USAGE_VERTEX | GpuBuffer.USAGE_COPY_DST, mesh.vertexBuffer());
            if (indexed(state.primitiveTopology())) {
                // Grown now, outside a pass: the shared index buffer must not be replaced while one draws.
                RenderSystem.getSequentialBuffer(state.primitiveTopology()).getBuffer(state.indexCount());
            }
            return new GpuMesh(buffer, state.vertexCount(), state.indexCount(), state.primitiveTopology());
        } finally {
            mesh.close();
        }
    }

    public boolean isClosed() {
        return closed || buffer.isClosed();
    }

    /** Draws it with {@code pipeline}, white colour modulator, no textures. */
    public void draw(RenderPass pass, RenderPipeline pipeline, Matrix4fc modelView) {
        draw(pass, pipeline, modelView, WHITE, List.of());
    }

    /** Draws it with {@code pipeline}: the model-view, the shader's colour modulator and the samplers it reads. */
    public void draw(RenderPass pass, RenderPipeline pipeline, Matrix4fc modelView, Vector4fc color,
                     List<PreparedRenderType.Texture> textures) {
        if (isClosed() || vertexCount == 0) return;
        pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
        RenderSystem.bindDefaultUniforms(pass);
        pass.setUniform("DynamicTransforms", RenderSystem.getDynamicUniforms()
                .writeTransform(new Matrix4f(modelView), new Vector4f(color), new Vector3f(), new Matrix4f()));
        for (PreparedRenderType.Texture texture : textures) {
            pass.setUniform(texture.name(), texture.textureView(), texture.sampler());
        }
        pass.setVertexBuffer(0, buffer.slice());
        if (indexed(topology)) {
            RenderSystem.AutoStorageIndexBuffer indices = RenderSystem.getSequentialBuffer(topology);
            if (!indices.hasStorage(indexCount)) return; // grown at upload; never resized inside a pass
            pass.setIndexBuffer(indices.getBuffer(), indices.type());
            pass.drawIndexed(indexCount, 1, 0, 0, 0);
        } else {
            pass.draw(vertexCount, 1, 0, 0);
        }
    }

    /** Quads and wide lines (4 vertices each, see BufferBuilder) draw through the shared sequential index buffers. */
    private static boolean indexed(PrimitiveTopology topology) {
        return topology == PrimitiveTopology.QUADS || topology == PrimitiveTopology.LINES;
    }

    /** Draws a nullable mesh. */
    public static void draw(@Nullable GpuMesh mesh, RenderPass pass, RenderPipeline pipeline, Matrix4fc modelView) {
        if (mesh != null) mesh.draw(pass, pipeline, modelView);
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        buffer.close();
    }
}
