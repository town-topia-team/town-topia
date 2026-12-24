package com.alex.test.ui.render;

import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import org.jspecify.annotations.Nullable;

/**
 * Lines for {@link UiRender#WIDE_LINES_ON_TOP}: 26.3 draws lines as screen-space strips from two vertices that carry
 * the line's direction and width (1.21.1 drew DEBUG_LINES at {@code RenderSystem.lineWidth}). Fill it, then
 * {@link #upload} outside any render pass; close it if it is never uploaded.
 */
public final class WorldLines implements AutoCloseable {
    private final ByteBufferBuilder bytes;
    private final BufferBuilder out;
    private final float width;
    private boolean closed;

    /** {@code width}: in screen pixels, as 1.21.1's line width. */
    public WorldLines(float width) {
        this.width = width;
        bytes = new ByteBufferBuilder(16 << 10);
        out = new BufferBuilder(bytes, PrimitiveTopology.LINES, DefaultVertexFormat.POSITION_COLOR_NORMAL_LINE_WIDTH);
    }

    /** One line in the coordinates the mesh is drawn in, colour by components (0-255). */
    public void line(double x1, double y1, double z1, double x2, double y2, double z2, int r, int g, int b, int a) {
        float dx = (float) (x2 - x1), dy = (float) (y2 - y1), dz = (float) (z2 - z1);
        float length = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (length < 1e-6F) return;
        dx /= length;
        dy /= length;
        dz /= length;
        out.addVertex((float) x1, (float) y1, (float) z1).setColor(r, g, b, a).setNormal(dx, dy, dz).setLineWidth(width);
        out.addVertex((float) x2, (float) y2, (float) z2).setColor(r, g, b, a).setNormal(dx, dy, dz).setLineWidth(width);
    }

    /** The lines on the GPU (null when there were none); frees this builder's memory. */
    public @Nullable GpuMesh upload() {
        try {
            return GpuMesh.upload(null, out);
        } finally {
            close();
        }
    }

    @Override
    public void close() {
        if (closed) return;
        closed = true;
        bytes.close();
    }
}
