package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;

import java.util.HashMap;
import java.util.Map;

/**
 * Where the food is while a villager eats: one path per clip ({@code assets/towntopia/everyday_props/<clip>.json}, written by
 * tools/everyday with the clip, whose fists were solved onto it). The path is given in the villager's own frame, not the
 * fist's: the bowl goes to the mouth, the hands follow. The item itself is whatever is being eaten ({@link HeldItemGeoLayer}).
 */
final class EatenFood extends SimpleJsonResourceReloadListener {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** Numbers a tick: x y z (px), the turn x y z w, the size. */
    private static final int WIDTH = 8;

    /** One clip's food: from which tick on, and a row for every tick after it. */
    private record Path(int from, float[] rows) {}

    private static final Map<String, Path> PATHS = new HashMap<>();
    private static final Quaternionf TURN = new Quaternionf(), NEXT = new Quaternionf();
    private static final Vector3f AT = new Vector3f();

    EatenFood() {
        super(new Gson(), "everyday_props");
    }

    /** Whether that clip has a path of its own, so the food is not drawn in the fist. */
    static boolean has(String clip) {
        return PATHS.containsKey(clip);
    }

    /**
     * Moves {@code poseStack}, which holds the villager's root frame, onto the food {@code tick} ticks into the clip.
     * False (and nothing moved) before it is taken out and after the last of it is gone.
     */
    static boolean place(PoseStack poseStack, String clip, float tick) {
        Path path = PATHS.get(clip);
        if (path == null) return false;
        float in = tick - path.from;
        int count = path.rows.length / WIDTH;
        if (in < 0f || in > count - 1) return false;
        int a = Math.min((int) in, count - 1) * WIDTH, b = Math.min((int) in + 1, count - 1) * WIDTH;
        float u = in - (int) in;
        float[] r = path.rows;
        float size = Mth.lerp(u, r[a + 7], r[b + 7]);
        if (size < 0.01f) return false;
        AT.set(Mth.lerp(u, r[a], r[b]), Mth.lerp(u, r[a + 1], r[b + 1]), Mth.lerp(u, r[a + 2], r[b + 2])).div(16f);
        TURN.set(r[a + 3], r[a + 4], r[a + 5], r[a + 6]).slerp(NEXT.set(r[b + 3], r[b + 4], r[b + 5], r[b + 6]), u);
        poseStack.translate(AT.x, AT.y, AT.z);
        poseStack.mulPose(TURN);
        poseStack.scale(size, size, size);
        return true;
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        PATHS.clear();
        files.forEach((name, file) -> {
            if (!name.getNamespace().equals(DynamicVillages.MODID)) return;
            try {
                JsonObject json = GsonHelper.convertToJsonObject(file, name.getPath());
                JsonArray rows = GsonHelper.getAsJsonArray(json, "rows");
                float[] numbers = new float[rows.size() * WIDTH];
                for (int i = 0; i < rows.size(); i++) {
                    JsonArray row = rows.get(i).getAsJsonArray();
                    if (row.size() != WIDTH) throw new IllegalArgumentException("row " + i + " has " + row.size() + " numbers");
                    for (int k = 0; k < WIDTH; k++) numbers[i * WIDTH + k] = row.get(k).getAsFloat();
                }
                if (numbers.length == 0) throw new IllegalArgumentException("no rows");
                PATHS.put(name.getPath(), new Path(GsonHelper.getAsInt(json, "from"), numbers));
            } catch (RuntimeException e) {
                LOGGER.warn("everyday_props/{}.json: {}. That food is drawn in the fist.", name.getPath(), e.getMessage());
            }
        });
    }
}
