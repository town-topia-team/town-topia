package com.alex.test.client;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.cache.object.GeoCube;
import software.bernie.geckolib.cache.object.GeoQuad;
import software.bernie.geckolib.cache.object.GeoVertex;
import software.bernie.geckolib.loading.json.raw.Cube;
import software.bernie.geckolib.loading.json.raw.ModelProperties;
import software.bernie.geckolib.loading.json.raw.UVUnion;
import software.bernie.geckolib.loading.object.BakedModelFactory;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Armour with no guard look of its own ({@link GuardArmorGeoLayer}), drawn with its own armour texture.
 *
 * <p>The guard models can't wear such a texture: their faces point into a 64x64 sheet laid out per look, not into
 * the 64x32 humanoid armour sheet every armour item paints ({@code textures/models/armor/<material>_layer_1.png}).
 * So each piece is drawn as vanilla draws it: plain boxes around the villager's head, body and limbs, grown by one
 * pixel (half a pixel for leggings, as vanilla's inner layer), with the humanoid sheet's box mapping. The limbs bend,
 * so an arm or leg is two boxes, each with its half of the sheet's limb: the upper half on the upper bone, the lower
 * half on the lower one, and they bend with it like the guard pieces do. Boots are the lower leg's box. As in vanilla a
 * helmet has a second box half a pixel out (the sheet's hat), and leggings have a box round the body (their waist).
 * Built once per villager bone, render thread only.
 */
final class GuardArmorOwnModel {

    /** Vanilla's armour growth: 1 pixel on the outer layer, 0.5 on the inner one (leggings). */
    private static final double OUTER = 1 / 16.0;
    private static final double INNER = 0.5 / 16.0;

    private static final ModelProperties SHEET = new ModelProperties(null, null, null, null, null, null, null, null,
            null, null, "towntopia_own_armor", null, 32, 64, null, null, null);

    /** A humanoid sheet box: where it starts on the sheet and its size in pixels. */
    private record Box(int u, int v, int w, int h, int d) {}

    private static final Box HEAD = new Box(0, 0, 8, 8, 8);
    private static final Box HAT = new Box(32, 0, 8, 8, 8);
    private static final Box BODY = new Box(16, 16, 8, 12, 4);
    private static final Box ARM = new Box(40, 16, 4, 12, 4);
    private static final Box LEG = new Box(0, 16, 4, 12, 4);

    /** Per villager bone, per armour bone name: the boxes; empty for pieces drawn without one (elbows, knees, plumes). */
    private static final Map<GeoBone, Map<String, List<GeoCube>>> BUILT = new IdentityHashMap<>();

    private GuardArmorOwnModel() {}

    static void clear() {
        BUILT.clear();
    }

    /**
     * The boxes for armour bone {@code armorBone}, ridden on villager bone {@code bone} (the head, the torso or an
     * upper limb). {@code fallback} is the guard piece's cubes, whose outline is used when the villager bone has
     * no cube to fit to.
     */
    static List<GeoCube> cubes(GeoBone bone, String armorBone, List<GeoCube> fallback) {
        // Old bakes from earlier resource reloads: a few rigs of seven bones each are in use at once.
        if (BUILT.size() > 256) BUILT.clear();
        return BUILT.computeIfAbsent(bone, b -> new HashMap<>())
                .computeIfAbsent(armorBone, name -> build(bone, name, fallback));
    }

    private static List<GeoCube> build(GeoBone bone, String name, List<GeoCube> fallback) {
        boolean mirror = name.contains("_left_");
        if (name.equals("armor_head")) {
            double[] min = new double[3], max = new double[3];
            if (!outline(biggest(bone), min, max) && !outline(fallback, min, max)) return List.of();
            // Vanilla's helmet covers the top 8 pixels of the head; a villager's head is 10 tall.
            grow(min, max, OUTER);
            min[1] = Math.max(min[1], max[1] - (8 / 16.0 + 2 * OUTER));
            GeoCube helmet = box(HEAD, false, min, max, true, true);
            grow(min, max, INNER);
            return List.of(helmet, box(HAT, false, min, max, true, true));
        }
        if (name.equals("armor_waist")) return fitted(BODY, false, biggest(bone), fallback, INNER, true, true);
        if (name.equals("armor_hips")) return fitted(BODY, false, biggest(bone), fallback, OUTER, true, true);
        if (name.endsWith("_forearm"))
            return lowerHalf(ARM, mirror, biggest(BentLimb.lowerOf(bone)), fallback, OUTER);
        if (name.endsWith("_arm")) return upperHalf(ARM, mirror, biggest(bone), fallback, OUTER);
        if (name.endsWith("_shin")) return lowerHalf(LEG, mirror, biggest(BentLimb.lowerOf(bone)), fallback, INNER);
        if (name.endsWith("_leg")) return upperHalf(LEG, mirror, biggest(bone), fallback, INNER);
        if (name.endsWith("_foot")) return lowerHalf(LEG, mirror, biggest(BentLimb.lowerOf(bone)), fallback, OUTER);
        return List.of();
    }

    /** The top half of a limb's sheet box, with its top face; the bottom is inside the lower half. */
    private static List<GeoCube> upperHalf(Box limb, boolean mirror, List<GeoCube> fit, List<GeoCube> fallback,
                                           double growth) {
        Box half = new Box(limb.u(), limb.v(), limb.w(), limb.h() / 2, limb.d());
        return fitted(half, mirror, fit, fallback, growth, true, false);
    }

    /**
     * The bottom half of a limb's sheet box: its sides are the lower rows of the limb, which a box of half the height
     * starting half way down the sheet maps exactly, and its bottom face is the whole limb's.
     */
    private static List<GeoCube> lowerHalf(Box limb, boolean mirror, List<GeoCube> fit, List<GeoCube> fallback,
                                           double growth) {
        double[] min = new double[3], max = new double[3];
        if (!outline(fit, min, max) && !outline(fallback, min, max)) return List.of();
        grow(min, max, growth);
        Box half = new Box(limb.u(), limb.v() + limb.h() / 2, limb.w(), limb.h() / 2, limb.d());
        GeoCube sides = box(half, mirror, min, max, false, false);
        GeoCube whole = box(limb, mirror, min, max, false, true);
        GeoQuad[] quads = sides.quads().clone();
        // Found by its direction: GeckoLib keeps the faces in an order of its own, not Direction's.
        for (int i = 0; i < quads.length; i++) {
            GeoQuad face = whole.quads()[i];
            if (face != null && face.direction() == Direction.DOWN) quads[i] = face;
        }
        return List.of(new GeoCube(quads, Vec3.ZERO, Vec3.ZERO, sides.size(), 0, false));
    }

    private static List<GeoCube> fitted(Box sheet, boolean mirror, List<GeoCube> fit, List<GeoCube> fallback,
                                        double growth, boolean top, boolean bottom) {
        double[] min = new double[3], max = new double[3];
        if (!outline(fit, min, max) && !outline(fallback, min, max)) return List.of();
        grow(min, max, growth);
        return List.of(box(sheet, mirror, min, max, top, bottom));
    }

    /**
     * A box built by GeckoLib's own box mapping at the sheet's size (so its faces map the sheet exactly, mirrored
     * for the left limbs as vanilla does), then moved and stretched to fill {@code min}..{@code max}.
     */
    private static GeoCube box(Box sheet, boolean mirror, double[] min, double[] max, boolean top, boolean bottom) {
        Cube raw = new Cube(0.0, mirror, new double[]{0, 0, 0}, new double[]{0, 0, 0}, new double[]{0, 0, 0},
                new double[]{sheet.w(), sheet.h(), sheet.d()}, new UVUnion(new double[]{sheet.u(), sheet.v()}, null, true));
        GeoCube built = BakedModelFactory.DEFAULT_FACTORY.constructCube(raw, SHEET, null);
        double[] from = new double[3], to = new double[3];
        outline(List.of(built), from, to);
        GeoQuad[] quads = new GeoQuad[built.quads().length];
        for (int i = 0; i < quads.length; i++) {
            GeoQuad quad = built.quads()[i];
            if (quad == null) continue;
            if (quad.direction() == Direction.UP && !top) continue;
            if (quad.direction() == Direction.DOWN && !bottom) continue;
            GeoVertex[] corners = new GeoVertex[quad.vertices().length];
            for (int c = 0; c < corners.length; c++) {
                GeoVertex v = quad.vertices()[c];
                Vector3f moved = new Vector3f();
                for (int a = 0; a < 3; a++) {
                    double span = to[a] - from[a];
                    double at = span <= 0 ? 0 : (v.position().get(a) - from[a]) / span;
                    moved.setComponent(a, (float) (min[a] + at * (max[a] - min[a])));
                }
                corners[c] = new GeoVertex(moved, v.texU(), v.texV());
            }
            quads[i] = new GeoQuad(corners, new Vector3f(quad.normal()), quad.direction());
        }
        Vec3 size = new Vec3((max[0] - min[0]) * 16, (max[1] - min[1]) * 16, (max[2] - min[2]) * 16);
        return new GeoCube(quads, Vec3.ZERO, Vec3.ZERO, size, 0, false);
    }

    /** The bone's biggest cube (the head, body or limb itself, not a nose or a sleeve), or none. */
    private static List<GeoCube> biggest(@Nullable GeoBone bone) {
        if (bone == null) return List.of();
        GeoCube best = null;
        double most = 0;
        for (GeoCube cube : bone.getCubes()) {
            double volume = cube.size().x * cube.size().y * cube.size().z;
            if (volume > most && !tilted(cube)) {
                most = volume;
                best = cube;
            }
        }
        return best == null ? List.of() : List.of(best);
    }

    private static boolean tilted(GeoCube cube) {
        Vec3 r = cube.rotation();
        return Math.abs(r.x) > 1e-6 || Math.abs(r.y) > 1e-6 || Math.abs(r.z) > 1e-6;
    }

    private static void grow(double[] min, double[] max, double by) {
        for (int a = 0; a < 3; a++) {
            min[a] -= by;
            max[a] += by;
        }
    }

    /** The outline of the cubes' corners; false when they have none. */
    private static boolean outline(List<GeoCube> cubes, double[] min, double[] max) {
        java.util.Arrays.fill(min, Double.MAX_VALUE);
        java.util.Arrays.fill(max, -Double.MAX_VALUE);
        for (GeoCube cube : cubes)
            for (GeoQuad quad : cube.quads()) {
                if (quad == null) continue;
                for (GeoVertex v : quad.vertices())
                    for (int a = 0; a < 3; a++) {
                        min[a] = Math.min(min[a], v.position().get(a));
                        max[a] = Math.max(max[a], v.position().get(a));
                    }
            }
        return min[0] <= max[0];
    }
}
