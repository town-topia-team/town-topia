package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.village.brain.LibraryMoves;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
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

import javax.annotation.Nullable;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The baked paths of one job's props, one file per clip ({@code assets/towntopia/<job>_props/<clip>.json}: the cook's
 * written by tools/chef, the smith's by tools/smith, formats in their CONTRACT.md). One of these per job in
 * {@link CookProps#JOBS}. Read once per resource reload into plain numbers; {@link CookProps} draws along them. A clip
 * whose file is missing or wrong is named once in the log and draws no props.
 */
final class CookPropTracks extends SimpleJsonResourceReloadListener {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** Numbers per frame: x y z (px), the turn x y z w, size, held; a prop that changes shape has three more, its stretch along x y z. */
    private static final int FLOATS = 9, STRETCHED = 12;

    /** By the state's ordinal, every job's together; null for a state without props. Render thread only. */
    private static final Clip[] CLIPS = new Clip[VillagerAnimationState.values().length];

    /** The library's, whose moves have a second clip on a chair ({@link LibraryMoves#clip}): standing, and on a chair. */
    private static final Clip[][] LIBRARY = new Clip[2][VillagerAnimationState.values().length];

    /** The farmer's, by the name of the clip: his jobs are many loose pieces, not one clip a state ({@link com.alex.test.animation.FarmShow}). */
    private static final Map<String, Clip> FARMER = new java.util.HashMap<>();

    private final String job;

    /**
     * One clip: the id it keys on its clock (times 10), its frames a second, what is drawn, and when and where its
     * blows land ({@link Blow}, in order of time; none for most clips).
     */
    record Clip(int id, float fps, Prop[] props, Blow[] blows) {}

    /** A blow: seconds into the clip, where it lands in the villager's root frame (px), and how hard, 0 to 1. */
    record Blow(float time, float x, float y, float z, float power) {}

    /**
     * One prop's whole path. {@code model}: see {@link CookProps#model}; {@code left}: the fist that holds it;
     * {@code grip}: where on it the fist closes, in its own px from its origin (null: at the origin); {@code glow}:
     * drawn at full light. {@code on}: rides on that earlier prop of the clip, its path given in the other's frame
     * (-1: none). {@code when}: the items (registry paths) it is drawn for, or with {@code unless} not drawn for
     * (null: always). {@code width}: numbers per frame. {@code grips}: its grip for every frame, instead of the fixed one
     * (null for nearly all). {@code part}: only what lies between these two columns of its picture (px, a slice of a
     * carrot); null for all of it.
     */
    record Prop(int model, boolean left, @Nullable Vector3f grip, boolean glow, int on, @Nullable Set<String> when,
                boolean unless, int width, float[] frames, @Nullable PropGrips grips, @Nullable float[] part) {

        /** Whether it is drawn while the villager works on {@code item}. */
        boolean shows(String item) {
            return when == null || when.contains(item) != unless;
        }

        /**
         * Where it is {@code frame} frames in: place and size straight between frames, the turn the short way, held as before.
         * A thing that is not there (size 0) in one of the two frames waits somewhere else in it, so it comes or goes in one step,
         * as the first frame has it: sliding over it flashed past, half its size.
         */
        void at(float frame, Placed into) {
            int last = frames.length / width - 1;
            float f = Mth.clamp(frame, 0f, last);
            int a = (int) f * width, b = Math.min((int) f + 1, last) * width;
            float u = f - (int) f;
            if (frames[a + 7] == 0f || frames[b + 7] == 0f) b = a;
            into.position.set(Mth.lerp(u, frames[a], frames[b]), Mth.lerp(u, frames[a + 1], frames[b + 1]),
                    Mth.lerp(u, frames[a + 2], frames[b + 2])).div(16f);
            float dot = frames[a + 3] * frames[b + 3] + frames[a + 4] * frames[b + 4]
                    + frames[a + 5] * frames[b + 5] + frames[a + 6] * frames[b + 6];
            float to = dot < 0f ? -u : u, from = 1f - u;
            into.turn.set(frames[a + 3] * from + frames[b + 3] * to, frames[a + 4] * from + frames[b + 4] * to,
                    frames[a + 5] * from + frames[b + 5] * to, frames[a + 6] * from + frames[b + 6] * to).normalize();
            into.size = Mth.lerp(u, frames[a + 7], frames[b + 7]);
            into.held = frames[a + 8] > 0.5f;
            if (width == STRETCHED) into.stretch.set(Mth.lerp(u, frames[a + 9], frames[b + 9]),
                    Mth.lerp(u, frames[a + 10], frames[b + 10]), Mth.lerp(u, frames[a + 11], frames[b + 11]));
            else into.stretch.set(1f);
        }
    }

    /** One prop at one moment, in the villager's root frame (blocks). */
    static final class Placed {
        final Vector3f position = new Vector3f();
        final Quaternionf turn = new Quaternionf();
        final Vector3f stretch = new Vector3f(1f);
        float size;
        boolean held;
    }

    CookPropTracks(String job) {
        super(new Gson(), job + "_props");
        this.job = job;
    }

    /** The props of {@code state}'s clip, or null when it has none. */
    @Nullable
    static Clip of(VillagerAnimationState state) {
        return CLIPS[state.ordinal()];
    }

    /** The book in a reader's move (READ too), or null when there is none. */
    @Nullable
    static Clip library(VillagerAnimationState state, boolean seated) {
        return LIBRARY[seated ? 1 : 0][LibraryMoves.shown(state).ordinal()];
    }

    /** What a farmer has in hand besides his tool in that piece, or null. */
    @Nullable
    static Clip farmer(String clip) {
        return FARMER.get(clip);
    }

    private void applyFarmer(Map<ResourceLocation, JsonElement> files) {
        FARMER.clear();
        files.forEach((name, file) -> {
            try {
                FARMER.put(name.getPath(), clip(GsonHelper.convertToJsonObject(file, name.getPath()), 0));
            } catch (RuntimeException e) {
                LOGGER.warn("Props {}_props/{}.json: {}. That clip is drawn without its props.", job, name.getPath(), e.getMessage());
            }
        });
    }

    private void applyLibrary(Map<ResourceLocation, JsonElement> files) {
        if (files.isEmpty()) LOGGER.warn("No library_props: readers are drawn without their book.");
        for (VillagerAnimationState state : VillagerAnimationState.values()) for (int seated = 0; seated < 2; seated++) {
            LIBRARY[seated][state.ordinal()] = null;
            if (files.isEmpty() || !state.isLibraryMove() || !job.equals(state.propJob())
                    || !(seated == 1 ? LibraryMoves.hasSeated(state) : LibraryMoves.hasStanding(state))) continue;
            String name = LibraryMoves.clip(state, seated == 1);
            JsonElement file = files.get(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, name));
            try {
                if (file == null) throw new IllegalArgumentException("no readable file");
                LIBRARY[seated][state.ordinal()] = clip(GsonHelper.convertToJsonObject(file, name), state.getId());
            } catch (RuntimeException e) {
                LOGGER.warn("Props {}_props/{}.json: {}. That clip is drawn without its props.", job, name, e.getMessage());
            }
        }
    }

    @Override
    protected void apply(Map<ResourceLocation, JsonElement> files, ResourceManager manager, ProfilerFiller profiler) {
        if (job.equals("farmer")) {
            applyFarmer(files);
            return;
        }
        if (job.equals("library")) {
            applyLibrary(files);
            return;
        }
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!job.equals(state.propJob())) continue;
            CLIPS[state.ordinal()] = null;
            String name = state.name().toLowerCase(Locale.ROOT);
            JsonElement file = files.get(ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, name));
            try {
                if (file == null) throw new IllegalArgumentException("no readable file");
                CLIPS[state.ordinal()] = clip(GsonHelper.convertToJsonObject(file, name), state.getId());
            } catch (RuntimeException e) {
                LOGGER.warn("Props {}_props/{}.json: {}. That clip is drawn without its props.", job, name, e.getMessage());
            }
        }
    }

    private Clip clip(JsonObject json, int state) {
        int id = GsonHelper.getAsInt(json, "id");
        if (id != state) throw new IllegalArgumentException("id " + id + ", but the clip's state is " + state);
        float fps = GsonHelper.getAsFloat(json, "fps");
        int count = Math.round(GsonHelper.getAsFloat(json, "length") * fps) + 1;
        if (count < 1) throw new IllegalArgumentException("no length");
        JsonArray list = GsonHelper.getAsJsonArray(json, "props");
        Prop[] props = new Prop[list.size()];
        for (int i = 0; i < props.length; i++) props[i] = prop(list.get(i).getAsJsonObject(), count, i);
        JsonArray hits = GsonHelper.getAsJsonArray(json, "blows", new JsonArray());
        Blow[] blows = new Blow[hits.size()];
        for (int i = 0; i < blows.length; i++) {
            float[] n = numbers(hits.get(i).getAsJsonArray(), 5, "blow " + i);
            blows[i] = new Blow(n[0], n[1], n[2], n[3], n[4]);
        }
        return new Clip(id, fps, props, blows);
    }

    private Prop prop(JsonObject json, int count, int place) {
        String name = GsonHelper.getAsString(json, "model");
        int model = CookProps.model(job, name);
        if (model < 0) throw new IllegalArgumentException("unknown model " + name);
        float[] grip = json.has("grip") ? numbers(GsonHelper.getAsJsonArray(json, "grip"), 3, name + " grip") : null;
        String hand = GsonHelper.getAsString(json, "hand", "right");
        if (!hand.equals("right") && !hand.equals("left")) throw new IllegalArgumentException("unknown hand " + hand);
        JsonArray list = GsonHelper.getAsJsonArray(json, "frames");
        if (list.size() != count) throw new IllegalArgumentException(name + " has " + list.size() + " frames, not " + count);
        int on = GsonHelper.getAsInt(json, "on", -1);
        if (on >= place) throw new IllegalArgumentException(name + " rides on a later prop, " + on);
        String when = GsonHelper.getAsString(json, "when", "");
        boolean unless = when.startsWith("!");
        int width = count > 0 && list.get(0).getAsJsonArray().size() == STRETCHED ? STRETCHED : FLOATS;
        float[] frames = new float[count * width];
        for (int i = 0; i < count; i++)
            System.arraycopy(numbers(list.get(i).getAsJsonArray(), width, name + " frame " + i), 0, frames, i * width, width);
        PropGrips grips = null;
        if (json.has("grips")) {
            JsonArray along = GsonHelper.getAsJsonArray(json, "grips");
            float[][] rows = new float[along.size()][];
            for (int i = 0; i < rows.length; i++) rows[i] = numbers(along.get(i).getAsJsonArray(), 3, name + " grips " + i);
            grips = PropGrips.of(rows, count, name);
        }
        return new Prop(model, hand.equals("left"), grip == null ? null : new Vector3f(grip),
                GsonHelper.getAsBoolean(json, "glow", false), on,
                when.isEmpty() ? null : Set.of(when.substring(unless ? 1 : 0).split(",")), unless, width, frames, grips,
                json.has("part") ? numbers(GsonHelper.getAsJsonArray(json, "part"), 2, name + " part") : null);
    }

    private static float[] numbers(JsonArray list, int count, String what) {
        if (list.size() != count) throw new IllegalArgumentException(what + " has " + list.size() + " numbers, not " + count);
        float[] out = new float[count];
        for (int i = 0; i < count; i++) out[i] = list.get(i).getAsFloat();
        return out;
    }
}
