package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.client.CartographerPropTracks.Clip;
import com.alex.test.client.CartographerPropTracks.Placed;
import com.alex.test.client.CartographerPropTracks.Track;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.core.Profession;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.standalone.SimpleUnbakedStandaloneModel;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.geckolib.cache.model.GeoBone;

import javax.annotation.Nullable;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * What the Cartographer works with in its clips (carto_*, made in tools/cartographer): the map on the table and the roll
 * it becomes, the ink bottle and the wet ink, the drawing board, and Minecraft's own spyglass, feather, shovel and fence
 * post. Each follows its own baked path ({@link CartographerPropTracks}) in the villager's root frame; while a hand holds
 * one, it sits at the middle of that fist as drawn this frame. The clock is the same as the cook's ({@link CookProps}):
 * the bone {@code pick_item_r}, x the clip's time in seconds, z its state's id times 10.
 *
 * <p>Nothing pops in or out. A thing the last clip showed too goes on from where it was, a new one grows while the pose
 * eases in, and what is left when he stops, also in the middle of a clip, shrinks away in {@link #GONE_TICKS} ticks. The
 * shovel goes between a player's hold and the clip's. Render thread only.
 */
final class CartographerProps {

    /** The mod's own models ({@code models/cartographer_prop/<name>.json}); a new one goes here. */
    private static final List<String> MODELS = List.of("sheet_0", "sheet_1", "sheet_2", "sheet_3", "sheet_4", "roll",
            "inkwell", "board", "ink", "soil", "crumb");
    /** Every name a track may use: the models, then Minecraft's own things. */
    static final List<String> NAMES = List.of("sheet_0", "sheet_1", "sheet_2", "sheet_3", "sheet_4", "roll",
            "inkwell", "board", "ink", "soil", "crumb", "spyglass", "feather", "shovel", "post");
    private static final int INK = NAMES.indexOf("ink"), SPYGLASS = NAMES.indexOf("spyglass"),
            FEATHER = NAMES.indexOf("feather"), SHEET_MIDDLE = NAMES.indexOf("sheet_2"), SHEET_LAST = NAMES.indexOf("sheet_4"),
            SHOVEL = NAMES.indexOf("shovel"), POST = NAMES.indexOf("post");

    /** One key per model, in {@link #MODELS}' order, made once: the game finds a model again by the very key it was registered with. */
    private static final List<StandaloneModelKey<QuadCollection>> KEYS = MODELS.stream()
            .map(name -> new StandaloneModelKey<QuadCollection>(() -> DynamicVillages.MODID + ":cartographer_prop/" + name)).toList();

    /** What is left of a clip that ended or was broken off is gone after this many ticks. */
    private static final float GONE_TICKS = 5f;
    /** How near the clock's z must be to the clip's own for the clip to be fully in. */
    private static final float CLOCK_SLACK = 0.01f;
    /** The clock running back while still past this time (seconds) is the clip easing into its own start, not a loop closing. */
    private static final float RESTART_PAST = 0.25f;
    private static final int[] NO_TINTS = {};

    /** Each model's faces, read when first drawn and again after a resource reload. */
    private static final CookProps.Shape[] SHAPES = new CookProps.Shape[MODELS.size()];
    /** Made anew at every resource reload: by it a reload is noticed. */
    private static ModelBakery.MissingModels missingModels;

    /** By villager: what it showed last. Only Cartographers are in here, and only while and just after they work. */
    private static final Map<NpcEntity, Shown> SHOWN = new WeakHashMap<>();

    private static final PoseStack ARM = new PoseStack();
    private static final Placed CARRY = new Placed(), MIDDLE = new Placed();
    private static final Vector3f OFFSET = new Vector3f();

    private static ItemStack spyglass, feather, ironShovel;   // null until first drawn

    private CartographerProps() {}

    /** One villager's things as last drawn. */
    private static final class Shown {
        @Nullable Clip clip;
        /** The things of {@link #clip} as drawn last, by track. */
        Placed[] now = {};
        /** The clip before it and its things as they were when this one took over, or null. */
        @Nullable Clip before;
        Placed[] then = {};
        /** When this clip took over, and when a clip was last drawn (the villager's ticks). */
        float since, seen;
        /** The clock's z when this clip took over, and its x last time. */
        float fromZ, x;
        /** The clip eases back into its own start; the clock's x when that began. */
        boolean restarting;
        float restartX;
    }

    /** Whether both fists belong to the clip, so the thing in his hand is not drawn the ordinary way. */
    static boolean handsTaken(NpcEntity npc, float partialTick) {
        if (npc.getMocapClip() != 0) return false;
        // A clip whose things could not be read leaves him what he holds.
        if (npc.getAnimation().isCartoWork()) return CartographerPropTracks.of(npc.getAnimation()) != null;
        if (npc.getProfession() != Profession.CARTOGRAPHER || !isShovel(npc.getMainHandItem())) return false;
        Shown shown = SHOWN.get(npc);       // the shovel still on its way back into a player's hold
        return shown != null && has(shown.clip, SHOVEL) && fresh(npc.tickCount + partialTick - shown.seen);
    }

    /** The Cartographer's road shovel, held for the eye only: outside its clip too it is held as a player holds one. */
    static boolean carriesShovel(NpcEntity npc, ItemStack stack) {
        return npc.getProfession() == Profession.CARTOGRAPHER && npc.getMocapClip() == 0
                && isShovel(stack) && NpcEntity.isDisplayOnly(stack);
    }

    static void registerModels(ModelEvent.RegisterStandalone event) {
        for (int i = 0; i < KEYS.size(); i++)
            event.register(KEYS.get(i), SimpleUnbakedStandaloneModel.quadCollection(
                    Identifier.fromNamespaceAndPath(DynamicVillages.MODID, "cartographer_prop/" + MODELS.get(i))));
    }

    /** Draws every thing of his clip. {@code poseStack} holds {@code clock}'s frame, after both arms were drawn. */
    static void render(PoseStack poseStack, NpcEntity npc, GeoBone clock, @Nullable GeoBone rightArm, @Nullable GeoBone leftArm,
                       SubmitNodeCollector buffers, float partialTick, int light, int overlay) {
        boolean working = npc.getAnimation().isCartoWork();
        if (!working && npc.getProfession() != Profession.CARTOGRAPHER || npc.getMocapClip() != 0) return;
        Clip clip = working ? CartographerPropTracks.of(npc.getAnimation()) : null;
        Shown shown = SHOWN.get(npc);
        float now = npc.tickCount + partialTick;
        if (clip == null && shown == null) return;
        if (clip == null && !fresh(now - shown.seen)) {
            SHOWN.remove(npc);
            return;
        }
        if (shown == null) SHOWN.put(npc, shown = new Shown());

        readNewModels();
        poseStack.pushPose();
        CookProps.toRoot(poseStack, clock);
        // Our own models' faces are written into this and handed over at the end (26.3; see CookProps.Faces).
        CookProps.Faces faces = new CookProps.Faces();
        if (clip == null) {
            drawLeft(poseStack, npc, shown.clip, shown.now, null, 1f - (now - shown.seen) / GONE_TICKS, rightArm, leftArm, faces, buffers, light, overlay);
        } else {
            float in = follow(shown, clip, clock, now);
            float frame = in < 1f ? 0f : GeoCompat.posX(clock) * clip.fps();
            for (int i = 0; i < clip.tracks().length; i++) {
                place(npc, clip, i, frame, in, shown, rightArm, leftArm);
                draw(poseStack, npc, clip.tracks()[i].model(), shown.now[i], faces, buffers, light, overlay);
            }
            float left = 1f - (now - shown.since) / GONE_TICKS;
            if (shown.before != null && left > 0f)
                drawLeft(poseStack, npc, shown.before, shown.then, clip, left, rightArm, leftArm, faces, buffers, light, overlay);
            shown.seen = now;
        }
        faces.submit(poseStack, buffers);
        poseStack.popPose();
    }

    /** Notes a new clip, or the same one started over, and says how far the pose has eased in (1: fully). */
    private static float follow(Shown shown, Clip clip, GeoBone clock, float now) {
        float x = GeoCompat.posX(clock), z = GeoCompat.posZ(clock), mark = clip.id() * 10f;
        if (shown.clip != clip) {
            takeOver(shown, clip, now);
            shown.fromZ = shown.before == null ? 0f : shown.before.id() * 10f;
            shown.restarting = false;
        } else if (!shown.restarting && Math.abs(z - mark) <= CLOCK_SLACK && x < shown.x - 1e-4f && x > RESTART_PAST) {
            shown.restartX = shown.x;
            takeOver(shown, clip, now);
            shown.restarting = true;
        } else if (shown.restarting && x > shown.x) {
            shown.restarting = false;
        }
        shown.x = x;
        if (shown.restarting) return Mth.clamp(1f - x / shown.restartX, 0f, 0.999f);
        if (Math.abs(z - mark) <= CLOCK_SLACK) return 1f;
        float way = mark - shown.fromZ;
        return Math.abs(way) < 1f ? 0.999f : Mth.clamp((z - shown.fromZ) / way, 0f, 0.999f);
    }

    private static void takeOver(Shown shown, Clip clip, float now) {
        boolean goesOn = shown.clip != null && fresh(now - shown.seen);
        shown.before = goesOn ? shown.clip : null;
        shown.then = shown.now;
        shown.clip = clip;
        shown.now = new Placed[clip.tracks().length];
        for (int i = 0; i < shown.now.length; i++) shown.now[i] = new Placed();
        shown.since = now;
    }

    /** Where track {@code i} is this frame, into {@link Shown#now}: along its path, coming in from where it was, at the fist that holds it. */
    private static void place(NpcEntity npc, Clip clip, int i, float frame, float in, Shown shown,
                              @Nullable GeoBone rightArm, @Nullable GeoBone leftArm) {
        Track track = clip.tracks()[i];
        Placed at = shown.now[i];
        track.at(frame, at);
        if (track.on() >= 0) {
            Placed under = shown.now[track.on()];
            if (in < 1f) {
                at.position.mul(in);
                at.scale.mul(in);
            }
            under.turn.transform(at.position).add(under.position);
            under.turn.mul(at.turn, at.turn);
            at.held = false;
            return;
        }
        GeoBone arm = track.left() ? leftArm : rightArm;
        if (in < 1f) {
            Placed was = shown.before == null || track.model() == INK ? null : last(shown.before, shown.then, track.model());
            if (was != null) {
                was.turn.slerp(at.turn, in, at.turn);
                was.scale.lerp(at.scale, in, at.scale);
                was.position.lerp(at.position, in, at.position);
            } else if (track.model() == SHOVEL && isShovel(npc.getMainHandItem()) && carry(npc, arm)) {
                grip(track, at, arm, npc);
                mix(CARRY, at, in, at);
                return;
            } else {
                Track middle = track.model() <= SHEET_LAST ? track(clip, SHEET_MIDDLE) : null;
                if (middle != null) middle.at(frame, MIDDLE);
                shrink(at, in, middle == null ? null : MIDDLE);
            }
        }
        grip(track, at, arm, npc);
    }

    /** Makes a thing {@code size} (1 to 0) of itself; one of the sheet's five strips goes along toward {@code middle}, so the sheet stays one piece. */
    private static void shrink(Placed at, float size, @Nullable Placed middle) {
        at.scale.mul(size);
        if (middle != null) middle.position.lerp(at.position, size, at.position);
    }

    /** Puts a held thing's grip at the middle of the fist as drawn. */
    private static void grip(Track track, Placed at, @Nullable GeoBone arm, NpcEntity npc) {
        if (!at.held || !CookProps.fist(arm, npc.hasRawLimbs())) return;
        at.turn.transform(OFFSET.set(track.grip()).mul(at.scale));
        at.position.set(CookProps.FIST).sub(OFFSET);
    }

    /**
     * What is left of {@code clip}'s things, {@code left} (1 to 0) of their size: those the next clip starts with are not
     * drawn. The shovel goes back into a player's hold instead, while he still has it.
     */
    private static void drawLeft(PoseStack poseStack, NpcEntity npc, Clip clip, Placed[] things, @Nullable Clip next, float left,
                                 @Nullable GeoBone rightArm, @Nullable GeoBone leftArm,
                                 CookProps.Faces faces, SubmitNodeCollector buffers, int light, int overlay) {
        Placed[] drawn = new Placed[things.length];
        for (int i = 0; i < things.length; i++) {
            Track track = clip.tracks()[i];
            Placed at = drawn[i] = new Placed();
            at.set(things[i]);
            if (!things[i].visible() || next != null && track.model() != INK && startsWith(next, track.model())) continue;
            GeoBone arm = track.left() ? leftArm : rightArm;
            if (track.on() >= 0) {      // ink goes with the board it is on
                at.position.sub(things[track.on()].position).mul(left).add(drawn[track.on()].position);
                at.scale.mul(left);
            } else if (track.model() == SHOVEL && next == null && isShovel(npc.getMainHandItem()) && carry(npc, arm)) {
                grip(track, at, arm, npc);
                mix(CARRY, at, left, at);
            } else {
                shrink(at, left, track.model() <= SHEET_LAST ? last(clip, things, SHEET_MIDDLE) : null);
                grip(track, at, arm, npc);
            }
            draw(poseStack, npc, track.model(), at, faces, buffers, light, overlay);
        }
    }

    private static void mix(Placed from, Placed to, float u, Placed into) {
        from.turn.slerp(to.turn, u, into.turn);
        from.scale.lerp(to.scale, u, into.scale);
        from.position.lerp(to.position, u, into.position);
    }

    /** Where a player's hold puts the thing in his hand, in the root frame, into {@link #CARRY} (as HeldItemGeoLayer draws it). */
    private static boolean carry(NpcEntity npc, @Nullable GeoBone arm) {
        BentLimb.Grip grip = arm == null || npc.hasRawLimbs() ? null
                : BentLimb.handGrip(arm, 0f, 0f, HeldItemGeoLayer.PLAYER_HAND_Z);
        if (grip == null) return false;
        ItemStack stack = npc.getMainHandItem();
        ARM.setIdentity();
        CookProps.enter(ARM, arm);
        ARM.translate(grip.position().x, grip.position().y, grip.position().z);
        ARM.rotate(grip.rotation());
        ARM.rotate(HeldItemGeoLayer.PLAYER_HAND);
        // PORT-CHECK: the hand transform is read through CookProps.ask; check in game that the shovel goes between a player's
        // hold and the clip's without a jump.
        CookProps.ask(stack, ItemDisplayContext.THIRD_PERSON_RIGHT_HAND, npc, npc).transform.apply(false, ARM.last());
        // 26.3's transform ends at the corner of the item's box, a step 1.21.1 left to the drawing itself: taken back.
        ARM.translate(0.5f, 0.5f, 0.5f);
        Matrix4f pose = ARM.last().pose();
        pose.getTranslation(CARRY.position);
        pose.getNormalizedRotation(CARRY.turn);
        pose.getScale(CARRY.scale);
        return true;
    }

    private static void draw(PoseStack poseStack, NpcEntity npc, int model, Placed at, CookProps.Faces faces,
                             SubmitNodeCollector buffers, int light, int overlay) {
        if (!at.visible()) return;
        if (model < MODELS.size()) {
            CookProps.POSE.set(poseStack.last().pose()).translate(at.position).rotate(at.turn).scale(at.scale).translate(-0.5f, -0.5f, -0.5f);
            CookProps.NORMALS.set(poseStack.last().normal()).rotate(at.turn);
            shape(model).write(faces, NO_TINTS, false, light, overlay);
            return;
        }
        poseStack.pushPose();
        poseStack.translate(at.position.x, at.position.y, at.position.z);
        poseStack.rotate(at.turn);
        poseStack.scale(at.scale.x, at.scale.y, at.scale.z);
        if (model == POST) {
            poseStack.translate(-0.5f, -0.5f, -0.5f);
            CookProps.drawBlock(poseStack, post(npc.getMainHandItem()), buffers, light, overlay);
        } else {
            ItemStack stack = model == SHOVEL ? shovel(npc.getMainHandItem()) : model == SPYGLASS ? spyglass() : feather();
            CookProps.submitItem(poseStack, stack, ItemDisplayContext.NONE, npc, buffers, light, overlay);
        }
        poseStack.popPose();
    }

    private static boolean fresh(float age) {
        return age >= 0f && age < GONE_TICKS;
    }

    private static boolean isShovel(ItemStack stack) {
        return stack.is(ItemTags.SHOVELS);
    }

    private static boolean has(@Nullable Clip clip, int model) {
        return clip != null && track(clip, model) != null;
    }

    /** The first track of {@code model}, or null. */
    @Nullable
    private static Track track(Clip clip, int model) {
        for (Track track : clip.tracks()) if (track.model() == model) return track;
        return null;
    }

    private static boolean startsWith(Clip clip, int model) {
        for (Track track : clip.tracks()) if (track.model() == model && track.startsVisible()) return true;
        return false;
    }

    /** Where {@code model} was when the last clip ended, or null when it was not to be seen. */
    @Nullable
    private static Placed last(Clip clip, Placed[] things, int model) {
        for (int i = 0; i < things.length; i++) if (clip.tracks()[i].model() == model && things[i].visible()) return things[i];
        return null;
    }

    private static ItemStack spyglass() {
        if (spyglass == null) spyglass = new ItemStack(Items.SPYGLASS);
        return spyglass;
    }

    private static ItemStack feather() {
        if (feather == null) feather = new ItemStack(Items.FEATHER);
        return feather;
    }

    /** The shovel in his hand, whichever it is; an iron one while there is none. */
    private static ItemStack shovel(ItemStack held) {
        if (isShovel(held)) return held;
        if (ironShovel == null) ironShovel = new ItemStack(Items.IRON_SHOVEL);
        return ironShovel;
    }

    /** The post of the fence in his hand; oak while there is none. */
    private static BlockState post(ItemStack held) {
        return held.getItem() instanceof BlockItem item && item.getBlock() instanceof FenceBlock fence
                ? fence.defaultBlockState() : Blocks.OAK_FENCE.defaultBlockState();
    }

    /** Forgets the faces read before a resource reload. */
    private static void readNewModels() {
        ModelBakery.MissingModels missing = Minecraft.getInstance().getModelManager().getMissingModels();
        if (missing == missingModels) return;
        missingModels = missing;
        Arrays.fill(SHAPES, null);
    }

    private static CookProps.Shape shape(int model) {
        if (SHAPES[model] == null)
            SHAPES[model] = CookProps.Shape.of(Minecraft.getInstance().getModelManager().getStandaloneModel(KEYS.get(model)));
        return SHAPES[model];
    }
}
