package com.alex.test.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector4f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.renderer.GeoRenderer;
import software.bernie.geckolib.util.RenderUtil;

/**
 * GeckoLib's cube drawing ({@code GeoRenderer.renderCube}) without new objects (30 FPS plan,
 * round 1a). GeckoLib copies the pose stack for every cube and makes a new matrix per cube,
 * three quaternions, a vector per face and one per corner: with a crowd on screen that was
 * tens of megabytes of garbage a frame, and the clean-ups were the worst frames (84-240 ms,
 * log 10-19 14:06). The same steps in the same order, on scratch objects kept here, so the
 * numbers come out the same to the last bit.
 *
 * <p>{@code /villagerfps writer old} goes back to GeckoLib's own drawing and bone walk
 * ({@link NpcGeoRenderer#renderRecursively}), to compare. Render thread only.
 */
final class CubeWriter {

    /** {@code /villagerfps writer new|old}: ours, or GeckoLib's cube drawing and bone walk. */
    static volatile boolean fast = true;

    static {
        linkCheck();
    }

    /**
     * Plan step 0d (docs/plans/2026-10-22-hundred-villagers-fps.md): the GeckoLib methods this
     * writer calls are looked up once when the class loads. A GeckoLib without one of them turns
     * the writer off (GeckoLib's own drawing and bone walk) instead of stopping the render thread
     * with a link error at the first cube.
     */
    private static void linkCheck() {
        try {
            RenderUtil.class.getMethod("fixInvertedFlatCube", GeoCube.class, Vector3f.class);
            GeoCube.class.getMethod("quads");
            GeoCube.class.getMethod("pivot");
            GeoCube.class.getMethod("rotation");
            GeoCube.class.getMethod("size");
            GeoQuad.class.getMethod("normal");
            GeoQuad.class.getMethod("vertices");
            GeoVertex.class.getMethod("position");
            GeoVertex.class.getMethod("texU");
            GeoVertex.class.getMethod("texV");
        } catch (ReflectiveOperationException | LinkageError e) {
            fast = false;
            com.mojang.logging.LogUtils.getLogger().warn("[CubeWriter] GeckoLib is missing a method our cube writer "
                    + "calls; GeckoLib's own cube drawing and bone walk are used instead", e);
        }
    }

    /**
     * {@code /villagerfps flat on|off} (plan W1, docs/plans/2026-10-22-hundred-villagers-fps.md): faces with
     * no width are left out. GeckoLib bakes a face for every face a cube lists, even on a cube 0 px deep:
     * 4 of each eye sticker's faces (eye background, eyes, eyebrow) are lines, 16 a villager, and each
     * cost as much to draw as a real face. A line shows nothing in any pose, so nothing on screen changes.
     */
    static volatile boolean skipFlat = true;

    /**
     * Faces turned away from the camera are left out (crowd stand-ins, {@link StandIn}):
     * set only while one is drawn, never in the shader shadow pass (its "camera" is the
     * sun). Only cubes with depth in all three sizes: a flat cube shows its back face.
     */
    static boolean cullBack;
    /** Faces left out that way, for {@link StandIn}'s counts. */
    static int culled;

    private static final Matrix4f POSE = new Matrix4f();
    private static final Matrix3f NORMALS = new Matrix3f();
    private static final Quaternionf TURN = new Quaternionf();
    private static final Vector3f NORMAL = new Vector3f();
    private static final Vector4f CORNER = new Vector4f();

    private CubeWriter() {}

    /**
     * {@code /villagerfps boxes new|before} (12-25): a bone's plain boxes (six flat sides, no tilt of their own; every
     * box of the clothes is one) are drawn from numbers read out once: the bone's frame as it is instead of moved to the
     * box's pivot and back, and each of the 8 corners worked out once instead of once per side. The same corners to about
     * a millionth of a block.
     */
    static volatile boolean plainBoxes = true;

    /** Each bone's boxes read out, null at a box that is not plain. By identity: two rigs share bone names. Render thread only. */
    private static final java.util.IdentityHashMap<GeoBone, Box[]> BOXES = new java.util.IdentityHashMap<>();
    private static final float[] PLACED = new float[24];

    /** A resource reload bakes new bones: the old ones' numbers go. */
    static void forget() {
        BOXES.clear();
        PLAIN.clear();
    }

    /** One plain box: its corners (x, y, z each), and per side its normal, its four corners' numbers and skin places. */
    private static final class Box {
        final float[] corners;
        final boolean[] there;
        final float[] normals;
        final int[] at;
        final float[] skin;

        private Box(float[] corners, boolean[] there, float[] normals, int[] at, float[] skin) {
            this.corners = corners;
            this.there = there;
            this.normals = normals;
            this.at = at;
            this.skin = skin;
        }

        /** {@code cube} read out, or null when it has to go the general way ({@link CubeWriter#cube}). */
        static Box of(GeoCube cube) {
            GeoQuad[] quads = cube.quads();
            Vec3 turned = cube.rotation();
            if (quads.length > 6 || !solid(cube) || turned.x() != 0 || turned.y() != 0 || turned.z() != 0) return null;
            float[] corners = new float[24], normals = new float[quads.length * 3], skin = new float[quads.length * 8];
            boolean[] there = new boolean[quads.length];
            int[] at = new int[quads.length * 4];
            int known = 0;
            for (int q = 0; q < quads.length; q++) {
                GeoQuad quad = quads[q];
                if (quad == null) continue;
                if (quad.vertices().length != 4) return null;
                there[q] = true;
                normals[q * 3] = quad.normal().x();
                normals[q * 3 + 1] = quad.normal().y();
                normals[q * 3 + 2] = quad.normal().z();
                for (int i = 0; i < 4; i++) {
                    GeoVertex vertex = quad.vertices()[i];
                    Vector3f p = vertex.position();
                    int c = 0;
                    while (c < known && (corners[c * 3] != p.x() || corners[c * 3 + 1] != p.y() || corners[c * 3 + 2] != p.z())) c++;
                    if (c == known) {
                        if (known == 8) return null;
                        corners[c * 3] = p.x();
                        corners[c * 3 + 1] = p.y();
                        corners[c * 3 + 2] = p.z();
                        known++;
                    }
                    at[q * 4 + i] = c * 3;
                    skin[q * 8 + i * 2] = vertex.texU();
                    skin[q * 8 + i * 2 + 1] = vertex.texV();
                }
            }
            return new Box(java.util.Arrays.copyOf(corners, known * 3), there, normals, at, skin);
        }
    }

    private static Box[] boxes(GeoBone bone, java.util.List<GeoCube> cubes) {
        Box[] known = BOXES.get(bone);
        if (known == null || known.length != cubes.size()) {
            if (BOXES.size() > 8192) BOXES.clear();
            known = new Box[cubes.size()];
            for (int i = 0; i < known.length; i++) known[i] = Box.of(cubes.get(i));
            BOXES.put(bone, known);
        }
        return known;
    }

    /**
     * All of {@code bone}'s boxes in the frame {@code frame}, of each only what the skin's {@code masks} ask
     * ({@link SkinFaces#mask}).
     *
     * @return the faces written, as {@link #cube} counts them
     */
    static int bone(PoseStack.Pose frame, GeoBone bone, VertexConsumer buffer, int packedLight, int packedOverlay,
                    int colour, int[] masks) {
        java.util.List<GeoCube> cubes = bone.getCubes();
        int count = cubes.size(), written = 0;
        if (count == 0) return 0;
        Box[] boxes = plainBoxes ? boxes(bone, cubes) : null;
        for (int i = 0; i < count; i++) {
            int draw = SkinFaces.mask(masks, i);
            written += boxes != null && boxes[i] != null
                    ? box(frame, boxes[i], buffer, packedLight, packedOverlay, colour, draw)
                    : cube(frame, cubes.get(i), buffer, packedLight, packedOverlay, colour, draw);
        }
        return written;
    }

    /** A box with flat sides along the axes of its bone and no tilt of its own, read out for {@link BentLimb}'s limbs (12-26). */
    static final class Plain {
        /** Lower x, higher x, lower y, higher y, lower z, higher z: the place of side 0 to 5. */
        final float[] at;
        /** The sides there are, in the order GeckoLib draws them, and which way each one's shading points along its axis (1 or -1). */
        final int[] order;
        final float[] facing;
        /** Per side in {@link #order}, its four corners (1: higher x, 2: higher y, 4: higher z) and their places on the skin. */
        final int[] corner;
        final float[] skin;
        /** At which place of the cube's own list side s is. */
        final int[] quad;
        /** Per side in {@link #order}: 1 if its corners 0, 1, 2 run so that their cross product points along its shading, -1 if against. */
        final float[] winding;
        /** Every upright side has corners 0 and 1 on its upper edge and 2 and 3 below them, as {@link BentLimb} cuts them. */
        final boolean upright;

        private Plain(float[] at, int[] order, float[] facing, int[] corner, float[] skin, int[] quad) {
            winding = new float[order.length];
            boolean stands = true;
            for (int q = 0; q < order.length; q++) {
                int axis = order[q] >> 1, o = q * 4;
                float[][] p = new float[3][3];
                for (int i = 0; i < 3; i++)
                    for (int a = 0; a < 3; a++) p[i][a] = at[a * 2 + (corner[o + i] >> a & 1)];
                int u = (axis + 1) % 3, v = (axis + 2) % 3;
                winding[q] = Math.signum(((p[1][u] - p[0][u]) * (p[2][v] - p[0][v]) - (p[1][v] - p[0][v]) * (p[2][u] - p[0][u])) * facing[q]);
                if (axis != 1)
                    stands &= (corner[o] & 2) != 0 && (corner[o + 1] & 2) != 0 && corner[o + 2] == (corner[o + 1] & ~2)
                            && corner[o + 3] == (corner[o] & ~2);
            }
            this.upright = stands;
            this.at = at;
            this.order = order;
            this.facing = facing;
            this.corner = corner;
            this.skin = skin;
            this.quad = quad;
        }

        /** {@code cube} read out, or null when it is not such a box: then it is drawn by {@link CubeWriter#cube}. */
        static Plain of(GeoCube cube) {
            GeoQuad[] quads = cube.quads();
            Vec3 turned = cube.rotation();
            if (quads.length > 6 || !solid(cube) || turned.x() != 0 || turned.y() != 0 || turned.z() != 0) return null;
            float[] at = {Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE, Float.MAX_VALUE, -Float.MAX_VALUE};
            int count = 0;
            for (GeoQuad quad : quads) {
                if (quad == null) continue;
                if (quad.vertices().length != 4) return null;
                count++;
                for (GeoVertex vertex : quad.vertices())
                    for (int a = 0; a < 3; a++) {
                        at[a * 2] = Math.min(at[a * 2], vertex.position().get(a));
                        at[a * 2 + 1] = Math.max(at[a * 2 + 1], vertex.position().get(a));
                    }
            }
            // All three sizes must be known: one side alone does not tell how deep the box is.
            Vec3 size = cube.size();
            double grow = 2 * cube.inflate();
            if (count == 0 || !near(at[1] - at[0], size.x() / 16 + grow) || !near(at[3] - at[2], size.y() / 16 + grow)
                    || !near(at[5] - at[4], size.z() / 16 + grow)) return null;
            int[] order = new int[count], corner = new int[count * 4], quadOf = new int[6];
            float[] facing = new float[count], skin = new float[count * 8];
            int there = 0, k = 0;
            for (int q = 0; q < quads.length; q++) {
                GeoQuad quad = quads[q];
                if (quad == null) continue;
                Vector3f n = quad.normal();
                int axis = n.x() != 0 ? 0 : n.y() != 0 ? 1 : 2;
                if (Math.abs(n.x()) + Math.abs(n.y()) + Math.abs(n.z()) != 1f || Math.abs(n.get(axis)) != 1f) return null;
                int low = 0, high = 0;
                for (int i = 0; i < 4; i++) {
                    GeoVertex vertex = quad.vertices()[i];
                    int bits = 0;
                    for (int a = 0; a < 3; a++) {
                        float p = vertex.position().get(a);
                        if (p == at[a * 2 + 1]) bits |= 1 << a;
                        else if (p != at[a * 2]) return null;
                    }
                    if ((bits & 1 << axis) == 0) low++;
                    else high++;
                    corner[k * 4 + i] = bits;
                    skin[k * 8 + i * 2] = vertex.texU();
                    skin[k * 8 + i * 2 + 1] = vertex.texV();
                }
                if (low != 4 && high != 4) return null;
                int side = axis * 2 + (high == 4 ? 1 : 0);
                if ((there & 1 << side) != 0) return null;
                there |= 1 << side;
                order[k] = side;
                facing[k] = n.get(axis);
                quadOf[side] = q;
                k++;
            }
            return new Plain(at, order, facing, corner, skin, quadOf);
        }

        private static boolean near(double a, double b) {
            return Math.abs(a - b) < 1e-5;
        }
    }

    /** {@link Plain}s of the limbs' and worn pieces' boxes, for {@link #plainOf}. By identity; {@link #forget}. */
    private static final java.util.IdentityHashMap<GeoCube, Object> PLAIN = new java.util.IdentityHashMap<>();
    private static final Object NOT_PLAIN = new Object();

    /** {@code cube} read out, kept; null when it is not plain. */
    static Plain plainOf(GeoCube cube) {
        Object known = PLAIN.get(cube);
        if (known == null) {
            if (PLAIN.size() > 8192) PLAIN.clear();
            Plain read = Plain.of(cube);
            PLAIN.put(cube, known = read == null ? NOT_PLAIN : read);
        }
        return known == NOT_PLAIN ? null : (Plain) known;
    }

    /** {@link #cube} for a plain box: the same faces, in the same order. */
    private static int box(PoseStack.Pose frame, Box box, VertexConsumer buffer, int packedLight, int packedOverlay,
                           int colour, int draw) {
        Matrix4f m = frame.pose();
        Matrix3f n = frame.normal();
        float a = m.m00(), b = m.m10(), c = m.m20(), d = m.m01(), e = m.m11(), f = m.m21(), g = m.m02(), h = m.m12(), k = m.m22();
        float mx = m.m30(), my = m.m31(), mz = m.m32();
        float[] rest = box.corners, to = PLACED;
        for (int i = 0; i < rest.length; i += 3) {
            float x = rest[i], y = rest[i + 1], z = rest[i + 2];
            to[i] = a * x + b * y + c * z + mx;
            to[i + 1] = d * x + e * y + f * z + my;
            to[i + 2] = g * x + h * y + k * z + mz;
        }
        boolean cull = cullBack, closed = !cull && (draw & SkinFaces.CULL) != 0;
        float[] normals = box.normals, skin = box.skin;
        int[] at = box.at;
        int written = 0;
        for (int q = 0; q < box.there.length; q++) {
            if (!box.there[q]) continue;
            if ((draw & (1 << q)) == 0) {
                VillagerFrameStats.emptyFace();
                continue;
            }
            float rx = normals[q * 3], ry = normals[q * 3 + 1], rz = normals[q * 3 + 2];
            float nx = n.m00() * rx + n.m10() * ry + n.m20() * rz;
            float ny = n.m01() * rx + n.m11() * ry + n.m21() * rz;
            float nz = n.m02() * rx + n.m12() * ry + n.m22() * rz;
            int first = at[q * 4];
            if (cull) {
                if (to[first] * nx + to[first + 1] * ny + to[first + 2] * nz >= 0f) {
                    culled++;
                    continue;
                }
            } else if (closed && away(to[first], to[first + 1], to[first + 2], nx, ny, nz)) {
                VillagerFrameStats.backFace();
                continue;
            }
            for (int i = 0; i < 4; i++) {
                int o = at[q * 4 + i], s = q * 8 + i * 2;
                buffer.addVertex(to[o], to[o + 1], to[o + 2], colour, skin[s], skin[s + 1], packedOverlay, packedLight, nx, ny, nz);
            }
            written++;
        }
        return written;
    }

    /**
     * One cube in the frame {@code frame} stands in, as GeckoLib's {@code renderCube} draws it
     * after the caller's push: moved to its pivot, turned Z then Y then X, moved back, each
     * face's normal turned with it (flat cubes' normals flipped the same way), each corner
     * written. Nothing is pushed on the stack: the caller's frame is left as it was.
     *
     * @return the faces written (left-out back faces and faces with no width not counted)
     */
    static int cube(PoseStack.Pose frame, GeoCube cube, VertexConsumer buffer, int packedLight,
                    int packedOverlay, int colour) {
        return cube(frame, cube, buffer, packedLight, packedOverlay, colour, SkinFaces.ALL_FACES);
    }

    /**
     * {@link #cube} drawing only what {@code draw} asks ({@link SkinFaces#mask}): a face whose bit is
     * clear shows nothing on this skin (W4); with {@link SkinFaces#CULL} the cube is closed and its faces
     * turned away from the camera are left out (W5, {@link #away}).
     */
    static int cube(PoseStack.Pose frame, GeoCube cube, VertexConsumer buffer, int packedLight,
                    int packedOverlay, int colour, int draw) {
        Matrix4f pose = POSE.set(frame.pose());
        Matrix3f normals = NORMALS.set(frame.normal());
        Vec3 pivot = cube.pivot();
        float px = (float) (pivot.x() / 16f), py = (float) (pivot.y() / 16f), pz = (float) (pivot.z() / 16f);
        pose.translate(px, py, pz);
        // GeckoLib turns by all three every time; a turn by 0 leaves every number as it was.
        Vec3 rotation = cube.rotation();
        if (rotation.z() != 0) turn(pose, normals, TURN.rotationXYZ(0, 0, (float) rotation.z()));
        if (rotation.y() != 0) turn(pose, normals, TURN.rotationXYZ(0, (float) rotation.y(), 0));
        if (rotation.x() != 0) turn(pose, normals, TURN.rotationXYZ((float) rotation.x(), 0, 0));
        pose.translate(-px, -py, -pz);

        boolean cull = cullBack && solid(cube);
        boolean closed = !cull && (draw & SkinFaces.CULL) != 0;
        // Only a cube with a size of 0 can have faces with no width; the others are not looked at.
        boolean flat = skipFlat && !solid(cube);
        int written = 0;
        GeoQuad[] quads = cube.quads();
        for (int q = 0; q < quads.length; q++) {
            GeoQuad quad = quads[q];
            if (quad == null)
                continue;
            if (flat && noWidth(cube, quad.direction())) {
                VillagerFrameStats.flatFace();
                continue;
            }
            if (q < 6 && (draw & (1 << q)) == 0) {
                VillagerFrameStats.emptyFace();
                continue;
            }
            Vector3f normal = normals.transform(NORMAL.set(quad.normal()));
            RenderUtil.fixInvertedFlatCube(cube, normal);
            GeoVertex[] corners = quad.vertices();
            boolean drawn = true;
            for (int i = 0; i < corners.length; i++) {
                GeoVertex vertex = corners[i];
                Vector3f position = vertex.position();
                Vector4f at = pose.transform(CORNER.set(position.x(), position.y(), position.z(), 1.0f));
                // The camera sits at the frame's origin (entities are drawn camera-relative):
                // a face whose normal points the same way as the camera-to-face line is a back face.
                // A face is flat, so its first corner decides for all of it.
                if (i == 0 && (cull ? at.x() * normal.x() + at.y() * normal.y() + at.z() * normal.z() >= 0f
                        : closed && away(at.x(), at.y(), at.z(), normal.x(), normal.y(), normal.z()))) {
                    if (cull) culled++;
                    else VillagerFrameStats.backFace();
                    drawn = false;
                    break;
                }
                buffer.addVertex(at.x(), at.y(), at.z(), colour, vertex.texU(), vertex.texV(),
                        packedOverlay, packedLight, normal.x(), normal.y(), normal.z());
            }
            if (drawn) written++;
        }
        return written;
    }

    /**
     * How far, in blocks, the eye may sit from the frame's origin: view bobbing moves the picture by up
     * to about 0.11 of a block after the entities are placed. A face of a closed box is left out only when
     * the eye is at least this far behind its plane, so no bob can turn it to the camera.
     */
    private static final float EYE_SLACK = 0.25f;

    /**
     * A face through the point ({@code x, y, z}) (camera-relative) with the outward normal ({@code nx, ny,
     * nz}) is turned away from every eye within {@link #EYE_SLACK} of the origin. The normal need not be
     * one long (a scaled bone's is not).
     */
    static boolean away(float x, float y, float z, float nx, float ny, float nz) {
        float d = x * nx + y * ny + z * nz;
        return d > 0f && d * d >= EYE_SLACK * EYE_SLACK * (nx * nx + ny * ny + nz * nz);
    }

    /** Depth in all three sizes: its back faces can only be seen from inside it. */
    static boolean solid(GeoCube cube) {
        Vec3 size = cube.size();
        return size.x() > 1e-4 && size.y() > 1e-4 && size.z() > 1e-4;
    }

    /**
     * The face of {@code cube} facing {@code side} has no width: one of the two sizes it spans is 0,
     * inflate counted (a 0 px sticker inflated by any amount has width). Sizes are model pixels,
     * GeckoLib keeps the inflate in blocks.
     */
    static boolean noWidth(GeoCube cube, Direction side) {
        Vec3 size = cube.size();
        double grow = 2 * Math.abs(cube.inflate()) * 16;
        Direction.Axis axis = side.getAxis();
        double across = axis == Direction.Axis.X ? size.z() : size.x();
        double up = axis == Direction.Axis.Y ? size.z() : size.y();
        return Math.abs(across) + grow < 1e-4 || Math.abs(up) + grow < 1e-4;
    }

    /**
     * The faces of {@code cube} that would be drawn (none left out as back faces), for the face
     * counts when GeckoLib's own drawing runs ({@code writer old}): every face it baked.
     */
    static int faces(GeoCube cube) {
        int n = 0;
        for (GeoQuad quad : cube.quads())
            if (quad != null) n++;
        return n;
    }

    /**
     * A bone squashed to nothing (scale 0 on all three sizes) draws no face anyone can see: every
     * corner lands on one point. The nose a villager does not have is drawn that way (clip
     * {@code nose_variants} scales it to 0). Same switch as {@link #skipFlat}; only with our writer.
     */
    static boolean squashed(GeoBone bone) {
        return fast && skipFlat && bone.getScaleX() == 0f && bone.getScaleY() == 0f && bone.getScaleZ() == 0f;
    }

    /** What {@code PoseStack.mulPose} does to the top frame. */
    private static void turn(Matrix4f pose, Matrix3f normals, Quaternionf by) {
        pose.rotate(by);
        normals.rotate(by);
    }

    /**
     * {@code renderer.renderCube} between a push and a pop, as the armor and limb code
     * draws its cubes; with {@link #fast}, {@link #cube} with no push at all.
     *
     * @return the faces written
     */
    static int draw(GeoRenderer<?> renderer, PoseStack poseStack, GeoCube cube, VertexConsumer buffer,
                    int packedLight, int packedOverlay, int colour) {
        return draw(renderer, poseStack, cube, buffer, packedLight, packedOverlay, colour, SkinFaces.ALL_FACES);
    }

    /** {@link #draw} of only what {@code draw} asks ({@link SkinFaces#mask}); GeckoLib's own drawing draws it all. */
    static int draw(GeoRenderer<?> renderer, PoseStack poseStack, GeoCube cube, VertexConsumer buffer,
                    int packedLight, int packedOverlay, int colour, int draw) {
        if (fast)
            return cube(poseStack.last(), cube, buffer, packedLight, packedOverlay, colour, draw);
        poseStack.pushPose();
        renderer.renderCube(poseStack, cube, buffer, packedLight, packedOverlay, colour);
        poseStack.popPose();
        return faces(cube);
    }

    /** For {@code /villagerfps} and the {@code [ClientCost]} log. */
    static String state() {
        return (fast ? (plainBoxes ? "writer new" : "writer before plain boxes") + (OutfitRig.on ? ", by rig" : "") : "writer old (GeckoLib's)")
                + (fast && skipFlat ? ", flat faces skipped" : ", flat faces drawn");
    }
}
