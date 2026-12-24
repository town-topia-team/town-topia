package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.VillagerAnimationState;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimpleJsonResourceReloadListener;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;
import net.minecraft.util.profiling.ProfilerFiller;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Map;

/**
 * The baked paths of the Cartographer's things, one file per clip ({@code assets/towntopia/cartographer_props/<clip>.json},
 * written by tools/cartographer). Read once per resource reload into plain numbers; {@link CartographerProps} draws along
 * them. A clip whose file is missing or wrong is named once in the log and draws no things.
 */
final class CartographerPropTracks extends SimpleJsonResourceReloadListener<JsonElement> {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Numbers per frame: x y z (px), the turn x y z w, size, held, then how far it is stretched along its own x y z. */
    private static final int FLOATS = 12;
    /** A track that never stretches leaves the last three out. */
    private static final int SHORT = 9;

    /** By the state's ordinal; null for a state without things. Render thread only. */
    private static Clip[] clips = new Clip[VillagerAnimationState.values().length];

    /** One clip: the id it keys on its clock (times 10), its frames a second and what is drawn. */
    record Clip(int id, float fps, Track[] tracks) {}

    /**
     * One thing's whole path. {@code model}: its place in {@link CartographerProps#NAMES}; {@code left}: the fist that
     * holds it; {@code grip}: its own point (blocks) in the middle of that fist; {@code on}: the earlier track it lies
     * on, whose frame its path is then in, or -1.
     */
    record Track(int model, boolean left, Vector3f grip, int on, float[] frames) {

        /** Where it is {@code frame} frames in: place and size straight between frames, the turn the short way, held as before. */
        void at(float frame, Placed into) {
            int last = frames.length / FLOATS - 1;
            float f = Mth.clamp(frame, 0f, last);
            int a = (int) f * FLOATS, b = Math.min((int) f + 1, last) * FLOATS;
            float u = f - (int) f;
            into.position.set(Mth.lerp(u, frames[a], frames[b]), Mth.lerp(u, frames[a + 1], frames[b + 1]),
                    Mth.lerp(u, frames[a + 2], frames[b + 2])).div(16f);
            float dot = frames[a + 3] * frames[b + 3] + frames[a + 4] * frames[b + 4]
                    + frames[a + 5] * frames[b + 5] + frames[a + 6] * frames[b + 6];
            float to = dot < 0f ? -u : u, from = 1f - u;
            into.turn.set(frames[a + 3] * from + frames[b + 3] * to, frames[a + 4] * from + frames[b + 4] * to,
                    frames[a + 5] * from + frames[b + 5] * to, frames[a + 6] * from + frames[b + 6] * to).normalize();
            into.scale.set(Mth.lerp(u, frames[a + 9], frames[b + 9]), Mth.lerp(u, frames[a + 10], frames[b + 10]),
                    Mth.lerp(u, frames[a + 11], frames[b + 11])).mul(Mth.lerp(u, frames[a + 7], frames[b + 7]));
            into.held = frames[a + 8] > 0.5f;
        }

        /** Whether it is there at all in the clip's first frame. */
        boolean startsVisible() {
            return frames[7] > 0f;
        }
    }

    /** One thing at one moment, in the villager's root frame, or in that of the thing it lies on (blocks). */
    static final class Placed {
        final Vector3f position = new Vector3f(), scale = new Vector3f();
        final Quaternionf turn = new Quaternionf();
        boolean held;

        void set(Placed other) {
            position.set(other.position);
            scale.set(other.scale);
            turn.set(other.turn);
            held = other.held;
        }

        boolean visible() {
            return scale.x > 1e-3f && scale.y > 1e-3f && scale.z > 1e-3f;
        }
    }

    CartographerPropTracks() {
        super(ExtraCodecs.JSON, FileToIdConverter.json("cartographer_props"));
    }

    /** The things of {@code state}'s clip, or null when it has none. */
    @Nullable
    static Clip of(VillagerAnimationState state) {
        return clips[state.ordinal()];
    }

    @Override
    protected void apply(Map<Identifier, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        Clip[] read = new Clip[VillagerAnimationState.values().length];
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isCartoWork()) continue;
            String name = state.name().toLowerCase(Locale.ROOT);
            JsonElement file = files.get(Identifier.fromNamespaceAndPath(DynamicVillages.MODID, name));
            try {
                if (file == null) throw new IllegalArgumentException("no readable file");
                read[state.ordinal()] = clip(GsonHelper.convertToJsonObject(file, name), state);
            } catch (RuntimeException e) {
                LOGGER.warn("Cartographer things cartographer_props/{}.json: {}. That clip is drawn without them.", name, e.getMessage());
            }
        }
        clips = read;
    }

    private static Clip clip(JsonObject json, VillagerAnimationState state) {
        int id = GsonHelper.getAsInt(json, "id");
        if (id != state.getId()) throw new IllegalArgumentException("id " + id + ", but the clip's state is " + state.getId());
        float fps = GsonHelper.getAsFloat(json, "fps");
        int count = Math.round(GsonHelper.getAsFloat(json, "length") * fps) + 1;
        JsonArray list = GsonHelper.getAsJsonArray(json, "props");
        Track[] tracks = new Track[list.size()];
        for (int i = 0; i < tracks.length; i++) tracks[i] = track(list.get(i).getAsJsonObject(), count, i);
        return new Clip(id, fps, tracks);
    }

    private static Track track(JsonObject json, int count, int place) {
        String name = GsonHelper.getAsString(json, "model");
        int model = CartographerProps.NAMES.indexOf(name);
        if (model < 0) throw new IllegalArgumentException("unknown model " + name);
        String hand = GsonHelper.getAsString(json, "hand", "right");
        if (!hand.equals("right") && !hand.equals("left")) throw new IllegalArgumentException("unknown hand " + hand);
        int on = GsonHelper.getAsInt(json, "on", -1);
        if (on >= place) throw new IllegalArgumentException(name + " lies on a later track, " + on);
        Vector3f grip = new Vector3f();
        if (json.has("grip")) {
            JsonArray at = GsonHelper.getAsJsonArray(json, "grip");
            grip.set(at.get(0).getAsFloat(), at.get(1).getAsFloat(), at.get(2).getAsFloat()).div(16f);
        }
        JsonArray list = GsonHelper.getAsJsonArray(json, "frames");
        if (list.size() != count) throw new IllegalArgumentException(name + " has " + list.size() + " frames, not " + count);
        float[] frames = new float[count * FLOATS];
        for (int i = 0; i < count; i++) {
            JsonArray frame = list.get(i).getAsJsonArray();
            if (frame.size() != FLOATS && frame.size() != SHORT) throw new IllegalArgumentException(name + " frame " + i + " has " + frame.size() + " numbers");
            for (int n = 0; n < FLOATS; n++) frames[i * FLOATS + n] = n < frame.size() ? frame.get(n).getAsFloat() : 1f;
        }
        return new Track(model, hand.equals("left"), grip, on, frames);
    }
}
