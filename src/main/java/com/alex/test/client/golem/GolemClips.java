package com.alex.test.client.golem;

import com.alex.test.DynamicVillages;
import com.alex.test.client.golem.GolemGait.Part;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;

/**
 * The golem's keyed moves, one file each ({@code assets/towntopia/golem_clips/<name>.json}, written by tools/golem),
 * read once per resource reload. A file that is missing or wrong is named once in the log; the golem then simply does
 * without that move.
 */
public final class GolemClips extends SimpleJsonResourceReloadListener {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static volatile Map<String, GolemClip> clips = Map.of();

    public GolemClips() {
        super(new Gson(), "golem_clips");
    }

    @Nullable
    static GolemClip get(String name) {
        return clips.get(name);
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Map<String, GolemClip> read = new HashMap<>();
        files.forEach((id, file) -> {
            if (!id.getNamespace().equals(DynamicVillages.MODID)) return;
            try {
                read.put(id.getPath(), parse(id.getPath(), GsonHelper.convertToJsonObject(file, "clip")));
            } catch (RuntimeException e) {
                LOGGER.error("Golem move {} can't be read, golems do without it", id, e);
            }
        });
        clips = Map.copyOf(read);
    }

    private static GolemClip parse(String name, JsonObject o) {
        GolemClip.Track[] turns = new GolemClip.Track[Part.values().length], shifts = new GolemClip.Track[Part.values().length];
        JsonObject bones = GsonHelper.getAsJsonObject(o, "bones");
        for (Part part : Part.values()) {
            if (!bones.has(part.bone)) continue;
            JsonObject bone = GsonHelper.getAsJsonObject(bones, part.bone);
            if (bone.has("turn")) turns[part.ordinal()] = track(GsonHelper.getAsJsonArray(bone, "turn"), Math.PI / 180);
            if (bone.has("shift")) shifts[part.ordinal()] = track(GsonHelper.getAsJsonArray(bone, "shift"), 1);
        }
        JsonArray hold = GsonHelper.getAsJsonArray(o, "hold", new JsonArray());
        JsonArray flower = GsonHelper.getAsJsonArray(o, "flower", new JsonArray());
        return new GolemClip(name, GsonHelper.getAsDouble(o, "length"), GsonHelper.getAsBoolean(o, "loop", false),
                hold.size() == 2 ? hold.get(0).getAsDouble() : 0, hold.size() == 2 ? hold.get(1).getAsDouble() : 0,
                GsonHelper.getAsBoolean(o, "legs", true), GsonHelper.getAsDouble(o, "look", 0),
                flower.size() == 2 ? new double[]{flower.get(0).getAsDouble(), flower.get(1).getAsDouble()} : null, turns, shifts, load(o));
    }

    @Nullable
    private static GolemClip.Load load(JsonObject o) {
        if (!o.has("load")) return null;
        JsonObject load = GsonHelper.getAsJsonObject(o, "load");
        return new GolemClip.Load(track(GsonHelper.getAsJsonArray(load, "turn"), Math.PI / 180), track(GsonHelper.getAsJsonArray(load, "shift"), 1));
    }

    /** Keys as [time, x, y, z], in time order. */
    private static GolemClip.Track track(JsonArray keys, double scale) {
        double[] times = new double[keys.size()], values = new double[keys.size() * 3];
        for (int i = 0; i < times.length; i++) {
            JsonArray key = keys.get(i).getAsJsonArray();
            times[i] = key.get(0).getAsDouble();
            if (i > 0 && times[i] <= times[i - 1]) throw new IllegalArgumentException("keys out of order at " + times[i]);
            for (int axis = 0; axis < 3; axis++) values[i * 3 + axis] = key.get(axis + 1).getAsDouble() * scale;
        }
        if (times.length == 0) throw new IllegalArgumentException("a bone without keys");
        return new GolemClip.Track(times, values);
    }
}
