package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.ModItems;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.merchant.DealHand;
import com.alex.test.entity.merchant.MerchantTalk;
import com.alex.test.village.villagers.blacksmith.ForgeRecycling;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.core.component.DataComponents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.PotDecorations;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.Tags;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.object.GeoBone;
import software.bernie.geckolib.util.RenderUtil;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The things a villager works with in its new clips, for every job that has some (first the cook, hence the name): the
 * cook's bowl, board and knife (tools/chef/CONTRACT.md), the smith's hammer, tongs and hot bar (tools/smith/CONTRACT.md).
 * Each prop follows its own baked path ({@link CookPropTracks}) in the villager's root frame; while a hand holds one, it
 * sits in the middle of that fist as drawn this frame, so the grip is exact whatever the arm does. Drawn once per
 * villager, at the bone {@code pick_item_r}, whose position is the clip's clock: x the clip's own time in seconds, z its
 * state's id times 10. Render thread only.
 *
 * <p>A new job: its name in {@link #JOBS}, its models in {@link #MODELS}, its clips in
 * {@link VillagerAnimationState#propJob}. Its tracks are read from {@code <job>_props/}.
 */
final class CookProps {

    /** The jobs with props, as {@link VillagerAnimationState#propJob} names them. */
    static final List<String> JOBS = List.of("cook", "smith", "enchanter", "rancher", "butcher", "trade", "teacher", "library", "farmer", "cleric", "sculptor", "relic");

    /** Every prop model ({@code models/<job>_prop/<name>.json}); a new one goes here. */
    private static final List<String> MODELS = List.of(
            "sculptor_prop/hammer", "sculptor_prop/chisel", "sculptor_prop/plate", "sculptor_prop/ingot", "sculptor_prop/board",
            // the cook's are all Minecraft's own (user, 12-22): each file only names an item or block model as its parent
            "cook_prop/sword", "cook_prop/shovel", "cook_prop/stick", "cook_prop/carrot", "cook_prop/beetroot", "cook_prop/mushroom",
            "cook_prop/cane", "cook_prop/bowl", "cook_prop/pot", "cook_prop/stew", "cook_prop/board", "cook_prop/plate",
            "cook_prop/dough", "cook_prop/post", "cook_prop/handle", "cook_prop/planks", "cook_prop/log", "cook_prop/cloth",
            "enchanter_prop/book_spine", "enchanter_prop/book_l", "enchanter_prop/book_r", "enchanter_prop/page",
            "enchanter_prop/tome_spine", "enchanter_prop/tome_l", "enchanter_prop/tome_r", "enchanter_prop/tome_page",
            // Minecraft's own things too (user, 12-22), cut out of its pictures by tools/enchanter/VanillaProps.java
            "enchanter_prop/lapis", "enchanter_prop/dust", "enchanter_prop/cane", "enchanter_prop/cane_flat",
            "enchanter_prop/sheet", "enchanter_prop/sheet_1", "enchanter_prop/sheet_2", "enchanter_prop/sheet_3", "enchanter_prop/sheet_4",
            "enchanter_prop/blank", "enchanter_prop/leather_l", "enchanter_prop/leather_r", "enchanter_prop/book_item",
            "enchanter_prop/needle", "enchanter_prop/thread", "enchanter_prop/leaf",
            "enchanter_prop/glyph_a", "enchanter_prop/glyph_b", "enchanter_prop/glyph_c", "enchanter_prop/glyph_d",
            "smith_prop/hammer", "smith_prop/tongs",
            "smith_prop/bar_1", "smith_prop/bar_2", "smith_prop/bar_3", "smith_prop/ingot_hot", "smith_prop/ingot_warm",
            "smith_prop/shovel", "smith_prop/template", "smith_prop/netherite_ingot", "smith_prop/book_spine", "smith_prop/book_l",
            "smith_prop/book_r", "smith_prop/page", "smith_prop/rune_a", "smith_prop/rune_b", "smith_prop/rune_c",
            // the rancher's too (user, 12-22); wool, roots, seeds and leather are the prop "item"
            "rancher_prop/shears", "rancher_prop/bucket", "rancher_prop/milk_bucket", "rancher_prop/white_concrete",
            "rancher_prop/brush", "rancher_prop/wheat", "rancher_prop/egg",
            "butcher_prop/cleaver", "butcher_prop/steel", "butcher_prop/loop", "butcher_prop/rope", "butcher_prop/coil",
            "butcher_prop/meat_1", "butcher_prop/meat_2", "butcher_prop/meat_3", "butcher_prop/meat_4",
            "butcher_prop/chicken_1", "butcher_prop/chicken_2", "butcher_prop/chicken_3", "butcher_prop/chicken_4",
            "trade_prop/pouch", "trade_prop/pencil", "trade_prop/book_shut", "trade_prop/book_open",
            "teacher_prop/pointer", "teacher_prop/book_l", "teacher_prop/book_r", "teacher_prop/page", "teacher_prop/bell",
            "teacher_prop/clapper", "teacher_prop/quill", "teacher_prop/bow_pull_0", "teacher_prop/bow_pull_1", "teacher_prop/bow_pull_2",
            "library_prop/book_spine", "library_prop/book_l", "library_prop/book_r", "library_prop/page",
            // the farmer's: Minecraft's own too; seeds, crops and fruit are the prop "item"
            "farmer_prop/cobblestone", "farmer_prop/pink_terracotta", "farmer_prop/shears", "farmer_prop/bucket",
            "farmer_prop/water_bucket", "farmer_prop/lava_bucket", "farmer_prop/bone_meal",
            // the cleric's: Minecraft's own as well, the bandage is white wool pressed flat, the book the enchanter's
            "cleric_prop/wool", "cleric_prop/splash_potion", "cleric_prop/potion", "cleric_prop/totem",
            "cleric_prop/book_spine", "cleric_prop/book_l", "cleric_prop/book_r", "cleric_prop/nether_wart",
            // the Delver's: Minecraft's own; stone, sherds, pot and what else he makes are the prop "item" and the two below
            "relic_prop/stick", "relic_prop/brick", "relic_prop/clay_ball");

    private static final int SCULPTOR_HAMMER = MODELS.indexOf("sculptor_prop/hammer");
    /** The farmer's clips fill the bucket with water; a miner scoops lava with them too. */
    private static final int WATER_BUCKET = MODELS.indexOf("farmer_prop/water_bucket"), LAVA_BUCKET = MODELS.indexOf("farmer_prop/lava_bucket");

    /** Not a model: the prop {@code item} is the real thing being worked on ({@link NpcEntity#getCookProp}). */
    private static final int ITEM = MODELS.size();
    /**
     * The same thing lying flat ({@code lying}): its picture up, the picture's top toward the villager, the middle of
     * its underside at the prop's own place. A block stands there at half its size; a cake is the real cake block.
     */
    private static final int LYING = ITEM + 1;
    /** The diamond piece a netherite one is made from, lying flat ({@code lying_before}): the smithing table's work. */
    private static final int LYING_BEFORE = ITEM + 2;
    /**
     * The good a Tradesman sells, twice in each of his clips: as a block ({@code good_block}) and as a flat picture
     * ({@code good_flat}), which rest differently on his palm. Only the one it is gets drawn.
     */
    private static final int GOOD_BLOCK = ITEM + 3, GOOD_FLAT = ITEM + 4;
    /** The emerald he is paid with ({@code emerald}): there whatever he sells, and when he sells nothing. */
    private static final int EMERALD = ITEM + 5;
    /**
     * Lying like {@link #LYING}, for the smith: what the thing he works on is made of ({@code material}: the diamonds or the
     * leather an old piece falls apart into; an ingot is itself), and the raw metal an ingot is smelted from ({@code raw}).
     */
    private static final int MATERIAL = ITEM + 6, RAW = ITEM + 7;
    /**
     * The Delver's pot while he makes it: {@code pot_0} to {@code pot_4} is his real one with so many of its sides on and brick for the
     * rest, {@code piece_1} to {@code piece_4} the sherd or brick of each side, in the order he puts them on ({@link #SIDES}).
     */
    private static final int POT = ITEM + 8, PIECE = POT + 5;
    /** The sides of a pot as he comes to them, right, front, left, back, by their place in {@link PotDecorations#ordered()}. */
    private static final int[] SIDES = {2, 3, 1, 0};
    private static final ItemStack PAY = new ItemStack(Items.EMERALD);
    /** Ticks a good takes to grow into his hand when he takes one out in the middle of a talk. */
    private static final float GOOD_GROWS = 4f;
    /** Turns an upright item onto its back so: the picture's x to -x, its y to z, its front to y. */
    private static final Quaternionf LAID = new Quaternionf().setFromNormalized(new Matrix3f(-1f, 0f, 0f, 0f, 0f, 1f, 0f, 1f, 0f));

    private static final ModelResourceLocation[] LOCATIONS = MODELS.stream().map(name -> ModelResourceLocation.standalone(
            ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, name))).toArray(ModelResourceLocation[]::new);

    /** The food's main colour and its light one (tint 0 and 1), by dish; the rabbit stew's for anything else. */
    private static final int[] BEETROOT_SOUP = {0xFF9E2B3C, 0xFFD8707A}, MUSHROOM_STEW = {0xFF8A6246, 0xFFD9BE9C},
            RABBIT_STEW = {0xFFD9822B, 0xFFF2B565}, CAKE_BATTER = {0xFFEBCF8E, 0xFFF9EBC0},
            CARROT_SOUP = {0xFFD9731A, 0xFFFFC25C}, PORK_STEW = {0xFF7D4A1E, 0xFFDDA47A};

    /**
     * The butcher's meat and its fat, or a chicken's flesh and its skin (tint 0 and 1), by what the animal dropped; Fire Aspect
     * drops it cooked. The raw ones as in tools/butcher (ButcherStage.meat), beef's for anything else.
     */
    private static final int[] BEEF = {0xFFE2534A, 0xFFEA8873}, PORK = {0xFFFF7777, 0xFFFFC6C6}, MUTTON = {0xFFD12E26, 0xFFE88A82},
            CHICKEN = {0xFFE8A592, 0xFFF9D8CA}, COOKED_BEEF = {0xFF8E523C, 0xFFB27A57}, COOKED_PORK = {0xFFC5AD77, 0xFFE2D3AC},
            COOKED_MUTTON = {0xFF9D6147, 0xFFB9805F}, COOKED_CHICKEN = {0xFFEECAAC, 0xFFCD7D4A};

    /** The enchanting table's own letters are white pictures: this makes them the violet of an enchantment (tint 0), on white pages too. */
    private static final int[] LETTERS = {0xFFB48CF0};

    /** What is in the cleric's bottles (tint 0): the red of Minecraft's potion of healing. */
    private static final int[] HEALING = {0xFFF82423};

    /** The potion it is, when it says so (a brew somebody ordered), else healing. */
    private static int[] bottleColours(ItemStack shown) {
        PotionContents potion = shown.is(Items.POTION) ? shown.get(DataComponents.POTION_CONTENTS) : null;
        return potion == null ? HEALING : new int[]{0xFF000000 | potion.getColor()};
    }

    /** The middle of a fist: on the arm's axis, this far up from the fingertips (px). The clips are solved with it. */
    private static final float FIST_UP = 2f;
    /** How near the clock's z must be to the clip's own for the clip to be fully in. */
    private static final float CLOCK_SLACK = 0.01f;

    /** Each model's faces, read when first drawn and again after a resource reload. */
    private static final Shape[] SHAPES = new Shape[LOCATIONS.length];
    private static BakedModel missingModel;

    /** Where each prop of the villager being drawn is this frame, in the clip's order; grows to the longest clip. */
    private static CookPropTracks.Placed[] placed = {};
    /** The emerald of a deal as {@link TradeFlight} has to land it. */
    private static final CookPropTracks.Placed SNATCHED = new CookPropTracks.Placed();
    private static final PoseStack ARM = new PoseStack();
    /** Where {@link #fist} last put a fist; the two below are what {@link Shape#write} writes under ({@link CartographerProps} too). */
    static final Vector3f FIST = new Vector3f();
    private static final float[] HELD_AT = new float[3];
    private static final Vector3f GRIP = new Vector3f(), POS = new Vector3f(), NORMAL = new Vector3f();
    static final Matrix4f POSE = new Matrix4f();
    static final Matrix3f NORMALS = new Matrix3f();

    /** For a model without a tint of its own. */
    private static final int[] WHITE = {-1};
    /** The stew pot, Minecraft's cauldron with water in it: the one thing of the cook's that takes the dish's colour. */
    private static final int STEW = MODELS.indexOf("cook_prop/stew");
    /** The slices cut out of a picture ({@link CookPropTracks.Prop#part}), kept until a resource reload. */
    private static final java.util.Map<Slice, Shape> SLICES = new java.util.HashMap<>();

    private record Slice(int model, float from, float to) {}

    private CookProps() {}

    /** A clip whose props are drawn here. */
    static boolean handles(VillagerAnimationState state) {
        return state.propJob() != null;
    }

    /** The same, and its fists hold nothing else. Not somebody the cleric bandages: a guard kneels down with his sword. One it gives a bottle to needs that hand. */
    static boolean fillsFists(VillagerAnimationState state) {
        return handles(state) && (!state.isClericPatient() || state == VillagerAnimationState.PATIENT_TAKE || state == VillagerAnimationState.PATIENT_GULP);
    }

    /**
     * The Golem Sculptor has his hammer in his fist, so it is not on his belt. It leaves the belt as it grows in the fist, not
     * at the start of the move, or for a moment he had none.
     */
    static boolean hammerInFist(NpcEntity sculptor) {
        VillagerAnimationState state = sculptor.getAnimation();
        if (!state.isSculptorProps() || state == VillagerAnimationState.SCULPT_MEND_INGOT) return false;     // that one is done with an ingot only
        if (sculptor.isWorkMovePosed() && sculptor.smithClipTicks(0f) >= VillagerAnimationState.WORK_BLEND_TICKS) return true;
        return sculptor.propEase instanceof PropEase ease && ease.shows(SCULPTOR_HAMMER, sculptor.tickCount + 1f);
    }

    static void registerModels(ModelEvent.RegisterAdditional event) {
        for (ModelResourceLocation location : LOCATIONS) event.register(location);
    }

    /** The number a track keeps for {@code job}'s prop {@code name}; below 0 when there is no such prop. */
    static int model(String job, String name) {
        return switch (name) {
            case "item" -> ITEM;
            case "lying" -> LYING;
            case "lying_before" -> LYING_BEFORE;
            case "good_block" -> GOOD_BLOCK;
            case "good_flat" -> GOOD_FLAT;
            case "emerald" -> EMERALD;
            case "material" -> MATERIAL;
            case "raw" -> RAW;
            case "pot_0", "pot_1", "pot_2", "pot_3", "pot_4" -> POT + name.charAt(4) - '0';
            case "piece_1", "piece_2", "piece_3", "piece_4" -> PIECE + name.charAt(6) - '1';
            default -> MODELS.indexOf(job + "_prop/" + name);
        };
    }

    /**
     * Draws every prop of the villager's clip. {@code poseStack} holds {@code clock}'s frame, after both arms were drawn;
     * {@code partialTick} is the one he was posed with (it stands still under /tick freeze, {@link #partialTick()} does not).
     */
    static void render(PoseStack poseStack, NpcEntity worker, GeoBone clock, float partialTick, @Nullable GeoBone rightArm,
                       @Nullable GeoBone leftArm, MultiBufferSource buffers, int light, int overlay) {
        boolean teacher = worker.getAnimation().isTeacherWork();
        boolean library = "library".equals(worker.getAnimation().propJob());
        boolean sculptor = worker.getAnimation().isSculptorProps() || worker.getAnimation().isRelicProps();     // the Delver's go over from move to move in his hands as well
        turnBookWith(worker, leftArm, partialTick);
        // a new move, but the bones still show the one before
        if (teacher && !worker.isTeacherMovePosed() || library && !worker.isLibraryMovePosed() || sculptor && !worker.isWorkMovePosed()) {
            renderOver(poseStack, worker, clock, partialTick, true, rightArm, leftArm, buffers, light, overlay);
            return;
        }
        VillagerAnimationState state = worker.shownWorkState();   // the enchanter's trance over what the server says
        boolean enchanter = state.isEnchanterWork();
        CookPropTracks.Clip clip = library ? CookPropTracks.library(state, worker.isLibrarySeated()) : CookPropTracks.of(state);
        if (clip == null) return;
        float mark = clip.id() * 10f, frame = clock.getPosX() * clip.fps(), grown = 1f;
        PropEase ease = null;
        if (teacher) {
            // By his own count of ticks: the same move twice in a row has the same mark, and its clock runs back to 0 in the blend.
            float into = worker.teacherMoveTicks(partialTick), blend = worker.teacherBlend();
            boolean oldPose = into < blend + 4f && frame > into - blend + 3f;       // replayed bones may still be in the blend
            if (into < blend || oldPose || Math.abs(clock.getPosZ() - mark) > CLOCK_SLACK) frame = 0f;
            ease = PropEase.of(worker);
            ease.running(worker.workSequence(), clip.props(), frame, worker.getCookProp(), into, blend, worker.tickCount + partialTick, false);
        } else if (library) {
            // As the Teacher's: the book goes over from move to move in his hands.
            float into = worker.libraryMoveTicks(partialTick), blend = worker.libraryBlend();
            boolean oldPose = into < blend + 4f && frame > into - blend + 3f;
            if (into < blend || oldPose || Math.abs(clock.getPosZ() - mark) > CLOCK_SLACK) frame = 0f;
            ease = PropEase.of(worker);
            ease.running(worker.libraryMoveNumber(), clip.props(), frame, ItemStack.EMPTY, into, blend, worker.tickCount + partialTick, true);
        } else if (sculptor) {
            // Hammer and chisel pass on from move to move in his fists: at the next move's first picture at once, they jerked while the arms eased over.
            float into = worker.smithClipTicks(partialTick), blend = VillagerAnimationState.WORK_BLEND_TICKS;
            boolean oldPose = into < blend + 4f && clock.getPosX() * 20f > into - blend + 3f;
            if (into < blend || oldPose || Math.abs(clock.getPosZ() - mark) > CLOCK_SLACK) frame = 0f;
            ease = PropEase.of(worker).working();
            ease.running(worker.workSequence(), clip.props(), frame, worker.getCookProp(), into, blend, worker.tickCount + partialTick, false);
        } else if (state.isSmithProps()) {
            // Two pieces in a row are one clip twice, so this goes by ticks as well. Each of his clips ends with nothing in hand.
            float into = worker.smithClipTicks(partialTick), blend = VillagerAnimationState.WORK_BLEND_TICKS;
            boolean oldPose = into < blend + 4f && clock.getPosX() * 20f > into - blend + 3f;
            if (into < blend || oldPose || Math.abs(clock.getPosZ() - mark) > CLOCK_SLACK) frame = 0f;
            grown = Mth.clamp(Math.min(into / blend, clock.getPosZ() / mark), 0f, 1f);
        } else if (Math.abs(clock.getPosZ() - mark) > CLOCK_SLACK) {      // still easing in: the clip's first frame, growing
            frame = 0f;
            if (!enchanter) grown = Mth.clamp(clock.getPosZ() / mark, 0f, 1f);     // his go over from clip to clip, below
        } else if (state.isCookProps() || state.isButcherProps() || state.isRanchWork()) {
            // The same move again and nothing drawn in between (the player looked away): the same mark, so by ticks here too.
            // Full size at once: a tool that was in his hand stays there. Further on than the ticks say = still blending.
            float into = worker.propMoveTicks(partialTick), blend = VillagerAnimationState.WORK_BLEND_TICKS;
            if (into < blend || into < blend + 4f && clock.getPosX() * 20f > into - blend + 0.1f) frame = 0f;
        }
        EnchanterPropEase over = enchanter ? EnchanterPropEase.of(worker) : null;
        float again = over == null ? 1f : over.again(worker, state, partialTick());
        if (again < 1f) frame = 0f;
        if (grown <= 0f) return;

        readNewModels();
        ItemStack item = worker.getCookProp();
        int[] food = library || worker.getAnimation().isRanchWork() || worker.getAnimation().isRelicProps() ? WHITE
                : worker.getAnimation().isSmithProps() ? HOT_METAL
                : worker.getAnimation().isButcherProps() ? meatColours(item)
                : enchanter ? LETTERS : state.isClericWork() || state.isClericPatient() || state.isPatientInBed() ? bottleColours(item) : foodColours(item);
        boolean cooking = worker.getAnimation().isCookProps(), rawLimbs = worker.hasRawLimbs();
        poseStack.pushPose();
        toRoot(poseStack, clock);
        Matrix4f root = poseStack.last().pose();
        Matrix3f rootNormals = poseStack.last().normal();
        CookPropTracks.Prop[] props = clip.props();
        if (ease != null && ease.going().length > 0) {
            CookPropTracks.Prop[] going = ease.going();
            float[] left = new float[going.length];
            for (int i = 0; i < going.length; i++) left[i] = ease.goingSize(i);
            drawGoing(poseStack, going, ease.lastFrame(), ease.goingHeld(), left, ease.lastItem(), worker, leftArm, rightArm, buffers, light, overlay);
        }
        float good = Mth.clamp((worker.tickCount + partialTick() - worker.cookPropSince()) / GOOD_GROWS, 0f, 1f);
        MerchantTalk deal = grown < 1f ? null : TradeFlight.deal(worker.getAnimation());
        if (deal != null) {     // where the emerald will be once it is in his fist, by where that is now
            place(props, DealHand.snatched(deal) * clip.fps(), 1f, 1f, leftArm, rightArm, rawLimbs, null, null, null);
            for (int i = 0; i < props.length; i++) if (props[i].model() == EMERALD) copy(placed[i], SNATCHED);
        }
        place(props, frame, grown, good, leftArm, rightArm, rawLimbs, ease, null, null);
        if (state.isTrade() && hasHandle(item, worker)) byHandle(props, frame);
        if (enchanter) {
            over.ease(worker, state, clock.getPosZ(), mark, again >= 1f && Math.abs(clock.getPosZ() - mark) <= CLOCK_SLACK, again,
                    props, placed);
            drawLeaving(root, rootNormals, over, food, buffers, light, overlay);
        }
        if (deal != null) inDeal(root, worker, deal, props, frame / clip.fps(), item);
        // A butcher or rancher putting the lead on or hauling on it: the rope starts in the fist that has it (the front one hauls).
        boolean hauling = worker.getAnimation() == VillagerAnimationState.BUTCHER_LEAD_PULL;
        if ((hauling || worker.getAnimation().isButcherLeadOn()) && fist(rightArm, rawLimbs)) {
            boolean left = hauling && fist(leftArm, rawLimbs);
            worker.leadDrawnAt(FIST.x, FIST.y, FIST.z, left, partialTick());
        }
        draw(poseStack, props, item, food, cooking, worker, buffers, light, overlay);
        poseStack.popPose();
    }

    /**
     * What a farmer has in hand in the piece he is at now, but for the hoe or axe. {@code item}: the seed, crop or fruit it is about.
     * His clock is the show's ({@link com.alex.test.animation.FarmShowPlayer}), not the bone's.
     */
    static void renderFarmer(PoseStack poseStack, NpcEntity farmer, GeoBone clock, ItemStack item, @Nullable GeoBone rightArm,
                             @Nullable GeoBone leftArm, MultiBufferSource buffers, int light, int overlay) {
        com.alex.test.animation.FarmMove move = farmer.farmShow().move();
        CookPropTracks.Clip clip = move == null ? null : CookPropTracks.farmer(move.clip());
        float grown = farmer.farmShow().easedIn();
        if (clip == null || grown <= 0f) return;
        readNewModels();
        poseStack.pushPose();
        toRoot(poseStack, clock);
        place(clip.props(), farmer.farmShow().seconds() * clip.fps(), grown, 1f, leftArm, rightArm, farmer.hasRawLimbs(), null, null, null);
        draw(poseStack, clip.props(), item, WHITE, false, farmer, buffers, light, overlay);
        poseStack.popPose();
    }

    /**
     * A Tradesman's deal, {@code seconds} into it: the good is his until it leaves his fist, the emerald once it is in it.
     * {@link TradeFlight} draws both in between and is told here where they leave and land.
     */
    private static void inDeal(Matrix4f root, NpcEntity seller, MerchantTalk deal, CookPropTracks.Prop[] props, float seconds, ItemStack item) {
        for (int i = 0; i < props.length; i++) {
            int model = props[i].model();
            if (model == EMERALD && !DealHand.sellerHasEmerald(deal, seconds)) placed[i].size = 0f;
            if (model != GOOD_BLOCK && model != GOOD_FLAT) continue;
            if (!item.isEmpty() && isThatGood(model, item, seller)) TradeFlight.seller(root, seller, deal, seconds, placed[i], SNATCHED);
            if (!DealHand.sellerHasGood(deal, seconds)) placed[i].size = 0f;
        }
    }

    /** How a thing with a handle is moved and turned ({@link HandleGrip#hold}); the last one asked for. */
    private static final float[] HOLD = new float[4];

    /** A Tradesman's tool, placed like every flat good: now with its handle in his fist. */
    private static void byHandle(CookPropTracks.Prop[] props, float frame) {
        for (int i = 0; i < props.length; i++) {
            if (props[i].model() != GOOD_FLAT) continue;
            CookPropTracks.Placed at = placed[i];
            PropGrips grips = props[i].grips();
            if (grips != null) GRIP.set(grips.at(frame, 0), grips.at(frame, 1), grips.at(frame, 2));
            else if (props[i].grip() != null) GRIP.set(props[i].grip());
            else GRIP.zero();
            HandleGrip.hold(GRIP.x, GRIP.y, GRIP.z, HOLD);
            at.position.add(at.turn.transform(GRIP.set(HOLD[0], HOLD[1], HOLD[2])).mul(at.size / 16f));
            at.turn.rotateZ(HOLD[3]);
        }
    }

    /**
     * Whether a good is held by a handle ({@link HandleGrip}): tools and weapons by the common tag, other mods' too, and a
     * stick by its model. Not bows, shears or shields, which have none at the picture's corner.
     */
    static boolean hasHandle(ItemStack item, net.minecraft.world.entity.LivingEntity holder) {
        if (item.isEmpty()) return false;
        BakedModel model = Minecraft.getInstance().getItemRenderer().getModel(item, holder.level(), null, holder.getId());
        Vector3f hand = model.getTransforms().thirdPersonRightHand.rotation;
        return HandleGrip.of(!model.isGui3d() && !model.isCustomRenderer(), item.is(Tags.Items.TOOLS),
                item.is(Tags.Items.RANGED_WEAPON_TOOLS) || item.is(Tags.Items.TOOLS_BOW) || item.is(Tags.Items.TOOLS_CROSSBOW)
                        || item.is(Tags.Items.TOOLS_SHIELD) || item.is(Tags.Items.TOOLS_SHEAR) || item.is(Tags.Items.TOOLS_IGNITER),
                hand.x, hand.y, hand.z);
    }

    private static void copy(CookPropTracks.Placed from, CookPropTracks.Placed into) {
        into.position.set(from.position);
        into.turn.set(from.turn);
        into.size = from.size;
    }

    /** The things of the enchanter's last clip that the one easing in has no use for: they shrink away where they were. */
    private static void drawLeaving(Matrix4f root, Matrix3f rootNormals, EnchanterPropEase over, int[] tints,
                                    MultiBufferSource buffers, int light, int overlay) {
        for (int i = 0; i < over.leavingCount(); i++) {
            EnchanterPropEase.Thing gone = over.leaving(i);
            float size = gone == null || gone.model >= ITEM ? 0f : gone.size * over.leavingSize();
            if (size <= 0f) continue;
            Vector3f wide = gone.stretch;
            POSE.set(root).translate(gone.position).rotate(gone.turn).scale(size * wide.x, size * wide.y, size * wide.z)
                    .translate(-0.5f, -0.5f, -0.5f);
            NORMALS.set(rootNormals).rotate(gone.turn).scale(1f / wide.x, 1f / wide.y, 1f / wide.z);
            shape(gone.model).write(buffers.getBuffer(Sheets.cutoutBlockSheet()), tints, gone.glow,
                    gone.glow ? LightTexture.FULL_BRIGHT : light, overlay);
        }
    }

    /** The Teacher's moves are over and what he held shrinks in his hands; {@code waiting}: the next move is only not on his bones yet. */
    static void renderOver(PoseStack poseStack, NpcEntity worker, GeoBone clock, float partialTick, boolean waiting, @Nullable GeoBone rightArm,
                           @Nullable GeoBone leftArm, MultiBufferSource buffers, int light, int overlay) {
        if (!(worker.propEase instanceof PropEase ease)) return;
        turnBookWith(worker, leftArm, partialTick);
        CookPropTracks.Prop[] props = ease.over();
        float now = worker.tickCount + partialTick;
        // Still in his hands a moment ago: full size until the next move is on. Things from before a walk stay gone.
        float size = !waiting ? ease.overSize(now) : ease.holds(now) ? 1f : 0f;
        if (!waiting) ease.letGo();
        if (size <= 0f || props.length == 0) return;
        readNewModels();
        float[] left = new float[props.length];
        Arrays.fill(left, size);
        poseStack.pushPose();
        toRoot(poseStack, clock);
        drawGoing(poseStack, props, ease.overFrame(), ease.lastHeld(), left, ease.overItem(), worker, leftArm, rightArm, buffers, light, overlay);
        poseStack.popPose();
    }

    /**
     * Things of a move that has ended, as big as {@code left} says, still in the fists that held them; {@code poseStack} holds the root frame.
     * {@code held}: a reader's book, as it was last drawn (null: by its path).
     */
    private static void drawGoing(PoseStack poseStack, CookPropTracks.Prop[] props, float frame, @Nullable BookHold[] held, float[] left, ItemStack item, NpcEntity worker,
                                  @Nullable GeoBone leftArm, @Nullable GeoBone rightArm, MultiBufferSource buffers, int light, int overlay) {
        place(props, frame, 1f, 1f, leftArm, rightArm, worker.hasRawLimbs(), null, held, left);
        draw(poseStack, props, item, WHITE, false, worker, buffers, light, overlay);
    }

    /** The registry path of {@code item}, as the tracks name it. */
    static String path(ItemStack item) {
        return BuiltInRegistries.ITEM.getKey(item.getItem()).getPath();
    }

    /** Whether {@code model} is the villager's real thing rather than a model of ours. */
    static boolean isItem(int model) {
        return model >= ITEM;
    }

    /** Draws {@code props} where {@link #place} put them; {@code poseStack} holds the villager's root frame. */
    private static void draw(PoseStack poseStack, CookPropTracks.Prop[] props, ItemStack item, int[] food, boolean cooking, NpcEntity worker,
                             MultiBufferSource buffers, int light, int overlay) {
        Matrix4f root = poseStack.last().pose();
        Matrix3f rootNormals = poseStack.last().normal();
        String path = path(item);
        // The buffer items are drawn into: one of Minecraft's fixed ones, so the body's own stays open.
        VertexConsumer out = buffers.getBuffer(Sheets.cutoutBlockSheet());
        for (int i = 0; i < props.length; i++) {
            CookPropTracks.Prop prop = props[i];
            CookPropTracks.Placed at = placed[i];
            if (prop.model() >= ITEM || at.size <= 0f || !prop.shows(path)) continue;
            Vector3f wide = at.stretch;
            POSE.set(root).translate(at.position).rotate(at.turn).scale(at.size * wide.x, at.size * wide.y, at.size * wide.z)
                    .translate(-0.5f, -0.5f, -0.5f);
            NORMALS.set(rootNormals).rotate(at.turn).scale(1f / wide.x, 1f / wide.y, 1f / wide.z);
            Shape shape = prop.model() == WATER_BUCKET && item.is(Items.LAVA_BUCKET) ? shape(LAVA_BUCKET) : shape(prop);
            shape.write(out, cooking && prop.model() != STEW ? WHITE : food, prop.glow(), prop.glow() ? LightTexture.FULL_BRIGHT : light, overlay);
        }
        // Items last: Minecraft's own drawing asks for buffers of its own.
        for (int i = 0; i < props.length; i++) {
            CookPropTracks.Placed at = placed[i];
            if (props[i].model() < ITEM || at.size <= 0f || !props[i].shows(path)) continue;
            if (props[i].model() != EMERALD && (item.isEmpty() || !isThatGood(props[i].model(), item, worker))) continue;
            poseStack.pushPose();
            poseStack.translate(at.position.x, at.position.y, at.position.z);
            poseStack.mulPose(at.turn);
            poseStack.scale(at.size, at.size, at.size);
            if (props[i].model() == LYING) drawLying(poseStack, item, worker, buffers, light, overlay);
            else if (props[i].model() == LYING_BEFORE) drawLying(poseStack, before(item), worker, buffers, light, overlay);
            else if (props[i].model() == MATERIAL) drawLying(poseStack, material(item), worker, buffers, light, overlay);
            else if (props[i].model() == RAW) drawLying(poseStack, raw(item), worker, buffers, light, overlay);
            else if (props[i].model() >= PIECE) drawItem(poseStack, side(item, props[i].model() - PIECE), worker, buffers, light, overlay);
            else if (props[i].model() >= POT) drawItem(poseStack, unfinished(item, props[i].model() - POT), worker, buffers, light, overlay);
            else if (props[i].model() == EMERALD) drawItem(poseStack, PAY, worker, buffers, light, overlay);
            else drawItem(poseStack, item, worker, buffers, light, overlay);
            poseStack.popPose();
        }
    }

    /** False for the one of the two entries of a Tradesman's good that this item is not; true for every other prop. */
    private static boolean isThatGood(int model, ItemStack item, NpcEntity worker) {
        if (model != GOOD_BLOCK && model != GOOD_FLAT) return true;
        boolean block = Minecraft.getInstance().getItemRenderer().getModel(item, worker.level(), null, worker.getId()).isGui3d();
        return block == (model == GOOD_BLOCK);
    }

    /** The spare rope hangs beside the leg, its loose end outward. */
    private static final Quaternionf COIL_TURN = new Quaternionf().rotationY((float) (-Math.PI / 2));
    private static final int COIL = model("butcher", "coil");

    /**
     * The spare rope of a villager leading an animal (a butcher or a rancher; the user wants the same one for both, 12-22), in the
     * middle of its right fist as drawn now and hanging straight down however the arm swings; the rope to the animal starts there
     * too ({@link NpcEntity#getRopeHoldPosition}). The lead clips have a coil of their own in that fist before and after: the same
     * one between them, also while it stands still for a player.
     * {@code poseStack} holds {@code arm}'s frame, after the arm was drawn.
     */
    static void renderLead(PoseStack poseStack, NpcEntity villager, GeoBone arm, MultiBufferSource buffers, int light,
                           int overlay) {
        if (!fist(arm, villager.hasRawLimbs())) return;
        villager.leadDrawnAt(FIST.x, FIST.y, FIST.z, false, partialTick());
        readNewModels();
        poseStack.pushPose();
        toRoot(poseStack, arm);
        POSE.set(poseStack.last().pose()).translate(FIST).rotate(COIL_TURN).translate(-0.5f, -0.5f, -0.5f);
        NORMALS.set(poseStack.last().normal()).rotate(COIL_TURN);
        shape(COIL).write(buffers.getBuffer(Sheets.cutoutBlockSheet()), WHITE, false, light, overlay);
        poseStack.popPose();
    }

    private static float partialTick() {
        return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(true);
    }

    /** A shield is 22 px high; at this size it is about as big as an item's picture. */
    private static final float SHIELD_SIZE = 0.65f;

    /** The item upright with its middle at {@code poseStack}'s origin, 16 px wide. */
    static void drawItem(PoseStack poseStack, ItemStack item, net.minecraft.world.entity.LivingEntity worker, MultiBufferSource buffers,
                         int light, int overlay) {
        var items = Minecraft.getInstance().getItemRenderer();
        // (A decorated pot draws itself too, but as any block: in the middle, and a block wide.)
        if (!item.is(Items.DECORATED_POT) && items.getModel(item, worker.level(), null, worker.getId()).isCustomRenderer()) {
            // A shield draws itself round a corner of the item's box, 22 px high: back to the middle and to a picture's size.
            poseStack.scale(SHIELD_SIZE, SHIELD_SIZE, SHIELD_SIZE);
            poseStack.translate(0.5f, 0.5f, 0.5f);
        }
        items.renderStatic(item, ItemDisplayContext.NONE, light, overlay, poseStack, buffers, worker.level(), worker.getId());
    }

    /** The diamond piece this netherite one was, for {@link #LYING_BEFORE}; anything else as it is. */
    private static ItemStack before(ItemStack item) {
        return BEFORE.computeIfAbsent(item.getItem(), made -> {
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(made);
            return BuiltInRegistries.ITEM.getOptional(id.withPath(id.getPath().replace("netherite_", "diamond_")))
                    .map(ItemStack::new).orElseGet(() -> new ItemStack(made));
        });
    }

    private static final java.util.Map<net.minecraft.world.item.Item, ItemStack> BEFORE = new java.util.IdentityHashMap<>();

    /** See {@link #MATERIAL}: what the smith really gets back for it. */
    private static ItemStack material(ItemStack item) {
        return MATERIALS.computeIfAbsent(item.getItem(), made -> {
            ForgeRecycling.Salvage back = ForgeRecycling.salvageOf(made);
            return new ItemStack(back == null ? made : back.material());
        });
    }

    private static final java.util.Map<net.minecraft.world.item.Item, ItemStack> MATERIALS = new java.util.IdentityHashMap<>();
    private static final ItemStack RAW_IRON = new ItemStack(Items.RAW_IRON), RAW_GOLD = new ItemStack(Items.RAW_GOLD),
            RAW_COPPER = new ItemStack(Items.RAW_COPPER);

    /** See {@link #RAW}; the smith smelts these three. */
    private static ItemStack raw(ItemStack ingot) {
        return ingot.is(Items.IRON_INGOT) ? RAW_IRON : ingot.is(Items.GOLD_INGOT) ? RAW_GOLD : ingot.is(Items.COPPER_INGOT) ? RAW_COPPER : ingot;
    }

    /** The sherd or brick on the {@code n}-th side of this pot, from 0 ({@link #SIDES}). */
    private static ItemStack side(ItemStack pot, int n) {
        return new ItemStack(sides(pot).get(SIDES[n]));
    }

    /** This pot with only its first {@code n} sides on. */
    private static ItemStack unfinished(ItemStack pot, int n) {
        if (n >= SIDES.length) return pot;
        List<net.minecraft.world.item.Item> on = new ArrayList<>(sides(pot));
        for (int i = n; i < SIDES.length; i++) on.set(SIDES[i], Items.BRICK);
        ItemStack made = new ItemStack(Items.DECORATED_POT);
        made.set(DataComponents.POT_DECORATIONS, new PotDecorations(on.get(0), on.get(1), on.get(2), on.get(3)));
        return made;
    }

    private static List<net.minecraft.world.item.Item> sides(ItemStack pot) {
        return pot.getOrDefault(DataComponents.POT_DECORATIONS, PotDecorations.EMPTY).ordered();
    }

    /** See {@link #LYING}; {@code poseStack} is at the middle of its underside. */
    private static void drawLying(PoseStack poseStack, ItemStack item, NpcEntity worker, MultiBufferSource buffers,
                                  int light, int overlay) {
        Minecraft game = Minecraft.getInstance();
        if (item.is(Items.CAKE)) {
            poseStack.scale(0.5f, 0.5f, 0.5f);
            poseStack.translate(-0.5f, 0f, -0.5f);
            game.getBlockRenderer().renderSingleBlock(Blocks.CAKE.defaultBlockState(), poseStack, buffers, light, overlay,
                    ModelData.EMPTY, null);
            return;
        }
        var model = game.getItemRenderer().getModel(item, worker.level(), null, worker.getId());
        if (model.isCustomRenderer()) {   // a shield: on its back, the front up, its handle down in what it lies on
            poseStack.mulPose(LAID);
            poseStack.translate(0f, 0f, -SHIELD_SIZE / 16f);
            drawItem(poseStack, item, worker, buffers, light, overlay);
            return;
        }
        if (model.isGui3d()) {
            poseStack.scale(0.5f, 0.5f, 0.5f);
            poseStack.translate(0f, 0.5f, 0f);
        } else {
            poseStack.mulPose(LAID);
            poseStack.translate(0f, 0f, 1f / 32f);   // half its thickness up
        }
        game.getItemRenderer().renderStatic(item, ItemDisplayContext.NONE, light, overlay, poseStack, buffers,
                worker.level(), worker.getId());
    }

    /** Whether the book drawn now turns with its reader's body, and that turn. */
    private static boolean bookTurns;
    private static final Quaternionf BOOK_TURN = new Quaternionf(), TURN = new Quaternionf();
    private static final BookHold TURNED = new BookHold();

    /**
     * Onto and off a chair from the side, the clip turns the whole body a quarter round, and lib_carry knows only of the arm: the
     * book kept pointing the old way and swung round in one picture where the clip ended. Called for every villager drawn.
     */
    private static void turnBookWith(NpcEntity worker, @Nullable GeoBone arm, float partialTick) {
        bookTurns = false;
        if (arm == null || !worker.turnsWithItsBook(partialTick)) return;
        for (GeoBone b = arm; b != null; b = b.getParent()) {
            if (!b.getName().equals("body")) continue;
            BOOK_TURN.identity().rotateZ(b.getRotZ()).rotateY(b.getRotY()).rotateX(b.getRotX());
            bookTurns = true;
            return;
        }
    }

    /**
     * Puts where every prop is this frame, in the root frame, into {@link #placed}. A held one goes where its grip lies
     * in the middle of its fist, a riding one where the prop under it really is. {@code good}: how far a Tradesman's good
     * has grown on top of that. {@code ease}: the Teacher's or a reader's, coming out of the move before; {@code sizes}: how big
     * each still is once its move is over, a reader's book where {@code held} has it (all null for everything else).
     */
    private static void place(CookPropTracks.Prop[] props, float frame, float grown, float good, @Nullable GeoBone leftArm,
                              @Nullable GeoBone rightArm, boolean rawLimbs, @Nullable PropEase ease, @Nullable BookHold[] held,
                              @Nullable float[] sizes) {
        int had = placed.length;
        if (had < props.length) {
            placed = Arrays.copyOf(placed, props.length);
            for (int i = had; i < placed.length; i++) placed[i] = new CookPropTracks.Placed();
        }
        for (int i = 0; i < props.length; i++) {
            CookPropTracks.Prop prop = props[i];
            CookPropTracks.Placed at = placed[i];
            prop.at(frame, at);
            BookHold book = ease != null ? ease.hold(i, prop, frame, at) : held != null && i < held.length ? held[i] : null;
            if (book != null) {
                if (bookTurns && prop.on() < 0) {       // the pieces on another one turn with that
                    TURNED.set(book);       // its own stays as the clip has it, for the move after this one
                    TURN.set(BOOK_TURN).mul(book.turnX, book.turnY, book.turnZ, book.turnW);
                    TURNED.turnX = TURN.x;
                    TURNED.turnY = TURN.y;
                    TURNED.turnZ = TURN.z;
                    TURNED.turnW = TURN.w;
                    book = TURNED;
                }
                grown = sizes == null ? ease.comingSize(i) : sizes[i];
                at.position.set(book.x, book.y, book.z);
                at.turn.set(book.turnX, book.turnY, book.turnZ, book.turnW);
                at.size = sizes == null ? book.size : book.size * grown;
            } else {
                if (sizes != null) grown = sizes[i];
                else if (ease != null) {
                    ease.ease(i, at);
                    grown = ease.comingSize(i);
                }
                at.size *= grown;
            }
            if (prop.model() == GOOD_BLOCK || prop.model() == GOOD_FLAT) at.size *= good;
            if (prop.on() >= 0) {
                CookPropTracks.Placed under = placed[prop.on()];
                // Its place on the other grows in with both, or the dish would hang over a still small plate.
                under.turn.transform(at.position.mul(grown)).add(under.position);
                under.turn.mul(at.turn, at.turn);
            }
            if (book != null) {
                if (at.size > 0f && book.hand > 0f && fist(book.left ? leftArm : rightArm, rawLimbs)) {
                    book.place(FIST.x, FIST.y, FIST.z, at.size, HELD_AT);
                    at.position.set(HELD_AT);
                }
            } else if (at.size > 0f && at.held && fist(prop.left() ? leftArm : rightArm, rawLimbs)) {
                at.position.set(FIST);
                PropGrips grips = prop.grips();
                Vector3f grip = ease == null ? prop.grip() : ease.grip(i, prop);
                if (grips != null)
                    at.position.sub(at.turn.transform(GRIP.set(grips.at(frame, 0), grips.at(frame, 1), grips.at(frame, 2))
                            .mul(at.stretch)).mul(at.size / 16f));
                else if (grip != null)
                    at.position.sub(at.turn.transform(grip.mul(at.stretch, GRIP)).mul(at.size / 16f));
            }
        }
    }

    /**
     * From {@code bone}'s frame back to the villager's root frame. GeckoLib gives each bone B = T(move) T(pivot) R S
     * T(-pivot) on top of its parent's, so from the inside out each is undone by T(pivot) 1/S 1/R T(-pivot) T(-move);
     * the clock's far-off move goes with it.
     */
    static void toRoot(PoseStack poseStack, GeoBone bone) {
        for (GeoBone b = bone; b != null; b = b.getParent()) {
            RenderUtil.translateToPivotPoint(poseStack, b);
            poseStack.scale(1f / b.getScaleX(), 1f / b.getScaleY(), 1f / b.getScaleZ());
            poseStack.mulPose(new Quaternionf().rotateZ(b.getRotZ()).rotateY(b.getRotY()).rotateX(b.getRotX()).invert());
            RenderUtil.translateAwayFromPivotPoint(poseStack, b);
            poseStack.translate(b.getPosX() / 16f, -b.getPosY() / 16f, -b.getPosZ() / 16f);   // GeckoLib moves x the other way
        }
    }

    /**
     * Puts the middle of {@code arm}'s fist, in the root frame, into {@link #FIST}: B(body) B(hips) B(arm) is the frame
     * the arm was drawn in, and {@link BentLimb#handGrip} says where the point on its axis went in there (smooth or
     * blocky, stand-in or not). The raw-limbs view turns the forearm by its own bone instead.
     */
    static boolean fist(@Nullable GeoBone arm, boolean rawLimbs) {
        if (arm == null) return false;
        ARM.setIdentity();
        enter(ARM, arm);
        if (rawLimbs) {
            if (!BentLimb.toRigidHandPoint(ARM, arm, FIST_UP, 0f, 0f)) return false;
            ARM.last().pose().getTranslation(FIST);
            return true;
        }
        BentLimb.Grip grip = BentLimb.handGrip(arm, FIST_UP, 0f, 0f);
        if (grip == null) return false;
        ARM.last().pose().transformPosition(grip.position(), FIST);
        return true;
    }

    /** From the root frame into {@code bone}'s, parents first, as GeckoLib walks the rig. */
    static void enter(PoseStack poseStack, GeoBone bone) {
        if (bone.getParent() != null) enter(poseStack, bone.getParent());
        RenderUtil.prepMatrixForBone(poseStack, bone);
    }

    /** The smith's ingot, Minecraft's own picture: hot from the fire (tint 0), cooled to a dull red (tint 1). */
    private static final int[] HOT_METAL = {0xFFFFB347, 0xFFC9513A};

    private static int[] meatColours(ItemStack meat) {
        return meat.is(Items.PORKCHOP) ? PORK : meat.is(Items.MUTTON) ? MUTTON : meat.is(Items.CHICKEN) ? CHICKEN
                : meat.is(Items.COOKED_BEEF) ? COOKED_BEEF : meat.is(Items.COOKED_PORKCHOP) ? COOKED_PORK
                : meat.is(Items.COOKED_MUTTON) ? COOKED_MUTTON : meat.is(Items.COOKED_CHICKEN) ? COOKED_CHICKEN : BEEF;
    }

    private static int[] foodColours(ItemStack dish) {
        return dish.is(Items.BEETROOT_SOUP) ? BEETROOT_SOUP : dish.is(Items.MUSHROOM_STEW) ? MUSHROOM_STEW
                : dish.is(ModItems.CARROT_SOUP.get()) ? CARROT_SOUP : dish.is(ModItems.PORK_STEW.get()) ? PORK_STEW
                : dish.is(Items.CAKE) ? CAKE_BATTER : RABBIT_STEW;
    }

    /** Forgets the faces read before a resource reload. */
    private static void readNewModels() {
        BakedModel missing = Minecraft.getInstance().getModelManager().getMissingModel();
        if (missing == missingModel) return;
        missingModel = missing;
        Arrays.fill(SHAPES, null);
        SLICES.clear();
    }

    private static Shape shape(CookPropTracks.Prop prop) {
        float[] part = prop.part();
        if (part == null) return shape(prop.model());
        return SLICES.computeIfAbsent(new Slice(prop.model(), part[0], part[1]), slice -> shape(slice.model).part(slice.from / 16f, slice.to / 16f));
    }

    private static Shape shape(int model) {
        if (SHAPES[model] == null) {
            ModelManager models = Minecraft.getInstance().getModelManager();
            SHAPES[model] = Shape.of(models.getModel(LOCATIONS[model]));
        }
        return SHAPES[model];
    }

    /** A model's faces ready to write: x y z u v and normal per corner in the model's own frame, and each face's tint (-1: none). */
    record Shape(float[] corners, int[] tints) {

        private static final int CORNER = 8;
        /** Under this (blocks) two corners stand side by side. */
        private static final float THIN = 1e-3f;

        /** Nothing for a model or sheet that is not there: Minecraft has named it in the log and gives its purple cube. */
        static Shape of(BakedModel model) {
            RandomSource random = RandomSource.create(42L);
            List<BakedQuad> quads = new ArrayList<>(model.getQuads(null, null, random));
            for (Direction side : Direction.values()) quads.addAll(model.getQuads(null, side, random));
            for (BakedQuad quad : quads)
                if (quad.getSprite().contents().name().equals(MissingTextureAtlasSprite.getLocation()))
                    return new Shape(new float[0], new int[0]);
            float[] corners = new float[quads.size() * 4 * CORNER];
            int[] tints = new int[quads.size()];
            for (int q = 0, k = 0; q < tints.length; q++) {
                BakedQuad quad = quads.get(q);
                tints[q] = quad.getTintIndex();
                int[] data = quad.getVertices();
                for (int v = 0; v < 4; v++, k += CORNER) {
                    int from = v * IQuadTransformer.STRIDE;
                    for (int i = 0; i < 3; i++) corners[k + i] = Float.intBitsToFloat(data[from + IQuadTransformer.POSITION + i]);
                    for (int i = 0; i < 2; i++) corners[k + 3 + i] = Float.intBitsToFloat(data[from + IQuadTransformer.UV0 + i]);
                    int packed = data[from + IQuadTransformer.NORMAL];           // three signed bytes; none baked: the face's side
                    boolean baked = (packed & 0xFFFFFF) != 0;
                    corners[k + 5] = baked ? (byte) packed / 127f : quad.getDirection().getStepX();
                    corners[k + 6] = baked ? (byte) (packed >> 8) / 127f : quad.getDirection().getStepY();
                    corners[k + 7] = baked ? (byte) (packed >> 16) / 127f : quad.getDirection().getStepZ();
                }
            }
            return new Shape(corners, tints);
        }

        /**
         * What of it lies between two of its own x (0 to 1): a slice of a flat item's picture. Faces seen from behind are
         * not drawn, so an open cut would show a hollow slice: each cut gets a face ({@link #close}).
         */
        Shape part(float from, float to) {
            float[] cut = new float[corners.length + 2 * 4 * CORNER];
            int[] kept = new int[tints.length + 2];
            int n = 0;
            for (int q = 0; q < tints.length; q++) {
                int at = q * 4 * CORNER;
                float min = 1e9f, max = -1e9f;
                for (int v = 0; v < 4; v++) {
                    min = Math.min(min, corners[at + v * CORNER]);
                    max = Math.max(max, corners[at + v * CORNER]);
                }
                boolean edge = max - min < THIN;       // a face across the cut's way: in or out, never cut; on the cut the new face stands
                if (edge ? from > THIN && min < from + THIN || to < 1 - THIN && max > to - THIN
                        : max < from + THIN || min > to - THIN) continue;
                int into = n * 4 * CORNER;
                System.arraycopy(corners, at, cut, into, 4 * CORNER);
                for (int v = 0; v < 4 && !edge; v++) {
                    int a = at + v * CORNER;
                    float x = corners[a], onto = Mth.clamp(x, from, to);
                    if (onto == x) continue;
                    for (int o = 0; o < 4; o++) {          // the corner straight across: the picture is cut on the line to it
                        int b = at + o * CORNER;
                        if (Math.abs(corners[b] - x) < THIN || Math.abs(corners[b + 1] - corners[a + 1]) > THIN
                                || Math.abs(corners[b + 2] - corners[a + 2]) > THIN) continue;
                        float u = (onto - x) / (corners[b] - x);
                        cut[into + v * CORNER] = onto;
                        cut[into + v * CORNER + 3] = Mth.lerp(u, corners[a + 3], corners[b + 3]);
                        cut[into + v * CORNER + 4] = Mth.lerp(u, corners[a + 4], corners[b + 4]);
                        break;
                    }
                }
                kept[n++] = tints[q];
            }
            int picture = picture();
            if (picture >= 0 && from > THIN) kept[n] = close(cut, n++, picture, from, false);
            if (picture >= 0 && to < 1 - THIN) kept[n] = close(cut, n++, picture, to, true);
            return new Shape(Arrays.copyOf(cut, n * 4 * CORNER), Arrays.copyOf(kept, n));
        }

        /** The face with the whole picture on it, across x and y; -1 for a model that is no flat item (a pack's own): it stays open. */
        private int picture() {
            for (int q = 0; q < tints.length; q++) {
                int a = q * 4 * CORNER, b = a + 2 * CORNER;           // two corners across from each other
                if (Math.abs(corners[a] - corners[b]) > 1 - THIN && Math.abs(corners[a + 1] - corners[b + 1]) > 1 - THIN
                        && Math.abs(corners[a + 2] - corners[b + 2]) < THIN) return q;
            }
            return -1;
        }

        /**
         * Writes the face at the cut {@code x} as face {@code n}, looking to +x ({@code up}) or -x: as high as the picture, as thick
         * as the item, in the colours of the picture's column just inside the cut; its see-through pixels stay see-through.
         *
         * @return its tint
         */
        private int close(float[] into, int n, int picture, float x, boolean up) {
            float near = 1e9f, far = -1e9f;
            for (int k = 2; k < corners.length; k += CORNER) {
                near = Math.min(near, corners[k]);
                far = Math.max(far, corners[k]);
            }
            float column = x + (up ? -0.5f : 0.5f) / 16f;
            int at = picture * 4 * CORNER, write = n * 4 * CORNER;
            for (int v = 0; v < 4; v++, write += CORNER) {
                float y = v < 2 ? 0f : 1f;
                boolean front = (v == 0 || v == 3) == up;             // counter-clockwise seen from outside
                int left = at, right = at;                            // the picture's corners at this height
                for (int o = 0; o < 4; o++) {
                    int c = at + o * CORNER;
                    if (Math.abs(corners[c + 1] - y) > 0.5f) continue;
                    if (corners[c] < 0.5f) left = c;
                    else right = c;
                }
                into[write] = x;
                into[write + 1] = y;
                into[write + 2] = front ? far : near;
                into[write + 3] = Mth.lerp(column, corners[left + 3], corners[right + 3]);
                into[write + 4] = Mth.lerp(column, corners[left + 4], corners[right + 4]);
                into[write + 5] = up ? 1f : -1f;
                into[write + 6] = 0f;
                into[write + 7] = 0f;
            }
            return tints[picture];
        }

        /** Writes the faces under {@link #POSE} and {@link #NORMALS}; {@code glow}: every side as bright as a top. */
        void write(VertexConsumer out, int[] food, boolean glow, int light, int overlay) {
            if (glow) NORMAL.set(0f, 1f, 0f);
            for (int q = 0, k = 0; q < tints.length; q++) {
                int colour = tints[q] >= 0 && tints[q] < food.length ? food[tints[q]] : -1;
                for (int v = 0; v < 4; v++, k += CORNER) {
                    POSE.transformPosition(corners[k], corners[k + 1], corners[k + 2], POS);
                    if (!glow) NORMALS.transform(corners[k + 5], corners[k + 6], corners[k + 7], NORMAL).normalize();
                    out.addVertex(POS.x, POS.y, POS.z, colour, corners[k + 3], corners[k + 4], overlay, light,
                            NORMAL.x, NORMAL.y, NORMAL.z);
                }
            }
        }
    }
}
