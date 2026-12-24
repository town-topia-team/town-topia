package com.alex.test.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Arrays;

/**
 * Entity vertices written now and replayed into the real buffer later in the frame (26.3 port).
 *
 * <p>26.3 hands geometry to a callback that runs after every entity was submitted. The villager's limbs are drawn
 * by {@code BentLimb}, which works out each limb's bend while drawing it; the held-item, shield and armor code
 * places itself on that bend, and runs right away. So the body is drawn here first, as on 1.21.1 (body, then the
 * extras), and the callback copies what was written. Positions and normals are already in the submitted pose.
 * One per villager draw: a submitted copy is read once, later the same frame.
 */
final class RecordedVertices implements VertexConsumer {
    private static final int FLOATS = 8;   // x y z u v nx ny nz
    private static final int INTS = 3;     // colour overlay light

    private float[] floats = new float[FLOATS * 256];
    private int[] ints = new int[INTS * 256];
    private int count = -1;

    int size() {
        return count + 1;
    }

    private void grow() {
        if ((count + 1) * FLOATS >= floats.length) {
            floats = Arrays.copyOf(floats, floats.length * 2);
            ints = Arrays.copyOf(ints, ints.length * 2);
        }
    }

    @Override
    public VertexConsumer addVertex(float x, float y, float z) {
        grow();
        count++;
        int f = count * FLOATS, i = count * INTS;
        floats[f] = x;
        floats[f + 1] = y;
        floats[f + 2] = z;
        floats[f + 3] = floats[f + 4] = floats[f + 5] = floats[f + 7] = 0;
        floats[f + 6] = 1;
        ints[i] = -1;
        ints[i + 1] = ints[i + 2] = 0;
        return this;
    }

    @Override
    public void addVertex(float x, float y, float z, int color, float u, float v, int overlayCoords, int lightCoords,
                          float nx, float ny, float nz) {
        grow();
        count++;
        int f = count * FLOATS, i = count * INTS;
        floats[f] = x;
        floats[f + 1] = y;
        floats[f + 2] = z;
        floats[f + 3] = u;
        floats[f + 4] = v;
        floats[f + 5] = nx;
        floats[f + 6] = ny;
        floats[f + 7] = nz;
        ints[i] = color;
        ints[i + 1] = overlayCoords;
        ints[i + 2] = lightCoords;
    }

    @Override
    public VertexConsumer setColor(int r, int g, int b, int a) {
        ints[count * INTS] = (a & 0xFF) << 24 | (r & 0xFF) << 16 | (g & 0xFF) << 8 | (b & 0xFF);
        return this;
    }

    @Override
    public VertexConsumer setColor(int color) {
        ints[count * INTS] = color;
        return this;
    }

    @Override
    public VertexConsumer setUv(float u, float v) {
        floats[count * FLOATS + 3] = u;
        floats[count * FLOATS + 4] = v;
        return this;
    }

    @Override
    public VertexConsumer setUv1(int u, int v) {
        ints[count * INTS + 1] = (u & 0xFFFF) | (v & 0xFFFF) << 16;
        return this;
    }

    @Override
    public VertexConsumer setUv2(int u, int v) {
        ints[count * INTS + 2] = (u & 0xFFFF) | (v & 0xFFFF) << 16;
        return this;
    }

    @Override
    public VertexConsumer setUv3(float u, float v) {
        return this;
    }

    @Override
    public VertexConsumer setNormal(float x, float y, float z) {
        floats[count * FLOATS + 5] = x;
        floats[count * FLOATS + 6] = y;
        floats[count * FLOATS + 7] = z;
        return this;
    }

    @Override
    public VertexConsumer setLineWidth(float width) {
        return this;
    }

    /**
     * Leaves out every quad (four vertices in a row) whose front faces away from the camera, which sits at the origin
     * of these positions in the world's entity pass. 1.21.1 left out the back faces of closed, solid boxes
     * (SkinFaces, W5); on 26.3 villagers are drawn with no culling, so those faces drew, and where they lie flat on
     * another face (eyebrows and beard on the face, the fold of a bent elbow) they flickered (QA 11-29). A flat piece
     * keeps showing from both sides: each side is a quad of its own. Call only with world-pass, camera-relative
     * positions.
     */
    void cullBackFaces() {
        int quads = (count + 1) / 4;
        if (quads * 4 != count + 1) return; // not all quads: leave it as it is
        int kept = 0;
        for (int q = 0; q < quads; q++) {
            float cx = 0, cy = 0, cz = 0;
            for (int k = 0; k < 4; k++) {
                int f = (q * 4 + k) * FLOATS;
                cx += floats[f];
                cy += floats[f + 1];
                cz += floats[f + 2];
            }
            // Which way it faces comes from its corners' order (as the graphics card decides it), never from the stored
            // normal: GeckoLib mirrors the normals of paper-thin cubes at some headings (fixInvertedFlatCube), and the
            // Warlord's banner cloth was gone from behind at two of eight headings (12-24).
            int a = q * 4 * FLOATS, b = a + FLOATS, c = b + FLOATS, d = c + FLOATS;
            float ux = floats[c] - floats[a], uy = floats[c + 1] - floats[a + 1], uz = floats[c + 2] - floats[a + 2];
            float vx = floats[d] - floats[b], vy = floats[d + 1] - floats[b + 1], vz = floats[d + 2] - floats[b + 2];
            float nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
            if (nx * cx + ny * cy + nz * cz > 1.0E-9f && !foldedBand(a, c, nx, ny, nz)) continue; // facing away
            if (kept != q) {
                System.arraycopy(floats, q * 4 * FLOATS, floats, kept * 4 * FLOATS, 4 * FLOATS);
                System.arraycopy(ints, q * 4 * INTS, ints, kept * 4 * INTS, 4 * INTS);
            }
            kept++;
        }
        count = kept * 4 - 1;
    }

    /**
     * A band of a bent limb that the bend folded inside out: its corners' order goes against its first corner's normal, and
     * its corners' normals differ (a flat face has one for all four). Always drawn, as {@code BentLimb} did on 1.21.1.
     */
    private boolean foldedBand(int a, int c, float nx, float ny, float nz) {
        return nx * floats[a + 5] + ny * floats[a + 6] + nz * floats[a + 7] <= 0
                && (floats[a + 5] != floats[c + 5] || floats[a + 6] != floats[c + 6] || floats[a + 7] != floats[c + 7]);
    }

    /** Writes every recorded vertex into {@code out}, as entity vertices. */
    void replay(VertexConsumer out) {
        for (int n = 0; n <= count; n++) {
            int f = n * FLOATS, i = n * INTS;
            out.addVertex(floats[f], floats[f + 1], floats[f + 2], ints[i], floats[f + 3], floats[f + 4],
                    ints[i + 1], ints[i + 2], floats[f + 5], floats[f + 6], floats[f + 7]);
        }
    }
}
