package com.alex.test.client;


import software.bernie.geckolib.cache.model.BakedGeoModel;
import software.bernie.geckolib.renderer.base.PerBoneRender;
import software.bernie.geckolib.renderer.base.RenderPassInfo;
import software.bernie.geckolib.renderer.layer.GeoRenderLayer;
import java.util.function.BiConsumer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import com.alex.test.animation.AnimationBlend;
import com.alex.test.animation.LumberMove;
import com.alex.test.animation.LumberShowPlayer;
import com.alex.test.animation.MinerSwing;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.villagers.butcher.lead.LeadSupply;
import com.alex.test.village.villagers.core.Profession;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import software.bernie.geckolib.cache.model.GeoBone;
import software.bernie.geckolib.renderer.base.GeoRenderer;
import software.bernie.geckolib.util.RenderUtil;

/**
 * Renders the NPC's held item on its rig's hand bone. While eating, the food
 * reserved in the offhand is shown on the animated eating hand instead. A
 * farmer's planting item uses that same centered hand placement while planting,
 * a farmer's shears use it at all times, as do display props such as the goods and
 * emerald a tradesman and the merchant hold up while trading.
 *
 * <p>Which bone that is, and how the item is placed on it, comes from
 * {@link HeldItemTransform} — the two rigs attach in different places, and the
 * placement is live-tunable via {@code /helditem}.
 *
 * <p>{@link #renderForBone} is overridden because no bone pivot is the grip. The
 * anchor is a point on the arm's own axis a couple of pixels up from the fingertips,
 * carried through the same deformation {@link BentLimb} drew the arm with, so the
 * tool is welded to the fist rather than to a joint several pixels away from it.
 */
public class HeldItemGeoLayer<T extends NpcEntity> extends GeoRenderLayer<T, Void, LivingEntityRenderState> {

    /** Shared in-hand placement for eating, planting, and fruit shearing. */
    private static final float CENTERED_GRIP_UP = -1f;

    /** Bring the item in from the outside edge of the raised fist. */
    private static final float CENTERED_GRIP_SIDE = -1f;

    /** Raise the item by one model pixel relative to the raised hand. */
    private static final float CENTERED_VERTICAL_OFFSET = 1f / 16f;

    /** Nudge the item one pixel toward the villager's front in the base rig. */
    private static final float CENTERED_DEPTH_OFFSET = -1f / 16f;

    /** Vanilla generated items use scale 1 in FIXED and 0.55 in third person. */
    private static final float CENTERED_ITEM_SCALE = 0.55f;

    /** Keep each carried tool's grip inside the palm, clear of the fingertips. */
    private static final float GUARD_SWORD_CARRY_UP = 5f;
    private static final float WORK_TOOL_CARRY_UP = 3f;

    /** The farmer's hoe is drawn this much bigger in the walking grip and while tilling; the till clips were baked with it. */
    private static final float FARMER_HOE_SCALE = 1.45f;

    /**
     * The lumberjack's axe, walking and at a tree: as big as in a player's hand (this rig's hold is 0.8 of it
     * otherwise). His moves (LumberMove, tools/lumber) were made with it: change it and they must be baked again.
     */
    private static final float LUMBERJACK_AXE_SCALE = 1.17f;
    /** A guard's or captain's sword is as big as in a player's hand; tools/guard bakes with it: change it and every guard clip must be baked again. */
    private static final float GUARD_SWORD_SCALE = 0.9375f / 0.8f;
    /** A player's 15/16 over the villagers' 0.8: the miner's pickaxe is as big as in a player's hand (tools/mine bakes with it). */
    private static final float MINER_PICKAXE_SCALE = 0.9375f / 0.8f;

    /**
     * The butcher's sword (12-22): the handle in the middle of his fist, 2 px up from the fingertips on the arm's axis, the blade
     * across it (66 degrees off the line of the forearm, on its front), as big as a player's. Move, turn and scale lead from there to
     * vanilla's handheld third person display; ButcherStage's "carry" prints them. His clips (tools/butcher) turn the sword from this
     * hold: change it and they must be baked again.
     */
    private static final float BUTCHER_SWORD_UP = 2f, BUTCHER_SWORD_SCALE = 0.9375f;
    private static final float BUTCHER_SWORD_Y = 0.01497f, BUTCHER_SWORD_Z = -0.13737f;
    private static final Quaternionf BUTCHER_SWORD_TURN = new Quaternionf(0f, -0.449782f, 0.864000f, 0f).normalize();

    /** Cancel each tool's action-pose inward nudge to center the walking grip. */
    private static final float GUARD_SWORD_CARRY_SIDE = 1.5f;
    private static final float WORK_TOOL_CARRY_SIDE = 2f;

    /** Slide each tool toward its head through the walking grip. */
    private static final float GUARD_SWORD_CARRY_SLIDE = 1f / 16f;
    private static final float WORK_TOOL_CARRY_SLIDE = 1.5f / 16f;

    /** Base rotation for carried tools. */
    private static final float TOOL_CARRY_ROT_Z = 90f;


    /** Vanilla's handheld transform leaves these diagonal tools 10 degrees off axis. */
    private static final float TOOL_CARRY_STRAIGHTEN_X = 10f;

    /** Roll around the tool axis; work tool heads face opposite the sword's. */
    private static final Quaternionf SWORD_CARRY_ROLL = new Quaternionf().rotationAxis(
            (float) (Math.PI / 2), 0f,
            (float) Math.cos(Math.toRadians(TOOL_CARRY_STRAIGHTEN_X)),
            -(float) Math.sin(Math.toRadians(TOOL_CARRY_STRAIGHTEN_X)));
    private static final Quaternionf WORK_TOOL_CARRY_ROLL = new Quaternionf().rotationAxis(
            (float) (-Math.PI / 2), 0f,
            (float) Math.cos(Math.toRadians(TOOL_CARRY_STRAIGHTEN_X)),
            -(float) Math.sin(Math.toRadians(TOOL_CARRY_STRAIGHTEN_X)));

    /**
     * The aimed bow's anchor: mid-fist, 2px back from the fingertips. Not the rig's
     * placement point -- that sits 3.4px past the fingertips to cancel vanilla's
     * third-person translation, and the aimed bow is drawn FIXED, which has none, so
     * on an arm pointed at the target the bow hung out in front with the string in
     * the hand instead of the grip.
     */
    private static final float AIMED_BOW_GRIP_UP = 2f;

    /**
     * Where a player's held item starts (ItemInHandLayer): on the arm's axis at the
     * fingertips, 2px toward the front, which on this rig is -z.
     */
    static final float PLAYER_HAND_Z = -2f;   // also CartographerProps

    /**
     * A player's hand frame, from this rig's forearm: vanilla model space is GeckoLib's
     * turned 180 about Z (LivingEntityRenderer's scale(-1, -1, 1)), then ItemInHandLayer
     * turns X -90 and Y 180 into the hand.
     */
    static final Quaternionf PLAYER_HAND = new Quaternionf()   // never changed
            .rotationZ((float) Math.PI).rotateX((float) (-Math.PI / 2)).rotateY((float) Math.PI);

    public HeldItemGeoLayer(GeoRenderer<T, Void, LivingEntityRenderState> renderer) {
        super(renderer);
    }

    /** The rig being drawn, for the hand-flag bones' poses (set for each per-bone draw; render thread only). */
    private BakedGeoModel currentModel;

    /**
     * 1.21.11 (GeckoLib 5): one per-bone draw on the bone the held item hangs from and, on the base rig, one each on the
     * left arm (the second hand), on {@code pick_item} (the tavern die, the Builder's block) and on {@code pick_item_r}
     * (the cook's and the Cartographer's props). GeckoLib 4 handed a layer the bone's frame at model origin; GeckoLib 5
     * hands it at the pivot, so the draw steps back first and everything below is measured as before.
     */
    @Override
    public void addPerBoneRender(RenderPassInfo<LivingEntityRenderState> renderPassInfo,
                                 BiConsumer<GeoBone, PerBoneRender<LivingEntityRenderState>> consumer) {
        if (!renderPassInfo.willRender()) return;
        T entity = VillagerRenderData.entity(renderPassInfo.renderState());
        if (entity == null) return;
        BakedGeoModel model = renderPassInfo.model();
        float partialTick = renderPassInfo.renderState().partialTick;
        java.util.Set<String> names = new java.util.LinkedHashSet<>();
        names.add(HeldItemTransform.forEntity(entity).bone());
        if (entity.usesBaseVillagerRig()) {
            names.add(LEFT_ARM_BONE);
            names.add(PICK_ITEM_BONE);
            names.add(PICK_ITEM_R_BONE);
        }
        for (String name : names) {
            GeoBone bone = GeoCompat.bone(model, name);
            if (bone == null) continue;
            consumer.accept(bone, (pass, posed, renderTasks) -> {
                PoseStack poseStack = pass.poseStack();
                posed.translateAwayFromPivotPoint(poseStack);
                currentModel = model;
                renderForBone(poseStack, entity, posed, renderTasks, partialTick, pass.packedLight(), pass.packedOverlay());
            });
        }
    }

    private void renderForBone(PoseStack poseStack, T entity, GeoBone bone, SubmitNodeCollector bufferSource,
                               float partialTick, int packedLight, int packedOverlay) {
        if (PICK_ITEM_BONE.equals(bone.name())) {
            if (entity.getBuildLoad() != null || entity.getBuildCell() != null      // a cell and no load: his tool, thrown
                    || entity.getAnimation() == VillagerAnimationState.BUILDER_PLAN
                    || entity.landedBuildCell() != null) {
                if (entity.getMocapClip() == 0 && entity.usesBaseVillagerRig()) {
                    BuilderProps.render(poseStack, entity, bone, GeoCompat.bone(currentModel, PICK_ITEM_R_BONE),
                            bufferSource, partialTick, packedLight, packedOverlay);
                }
                return;
            }
            renderDie(poseStack, entity, bone, bufferSource, packedLight, packedOverlay);
            return;
        }
        if (PICK_ITEM_R_BONE.equals(bone.name())) {
            renderCookProps(poseStack, entity, bone, bufferSource, partialTick, packedLight, packedOverlay);
            renderCartographerProps(poseStack, entity, bone, bufferSource, partialTick, packedLight, packedOverlay);
            return;
        }
        HeldItemTransform placement = HeldItemTransform.forEntity(entity);
        if (TestShots.probing()) entity.handProbe = handProbe(bone);
        if (entity.usesBaseVillagerRig() && LEFT_ARM_BONE.equals(bone.name())) {
            if (!false) renderLeftHandItem(poseStack, entity, bone, bufferSource,
                    partialTick, packedLight, packedOverlay, placement);
            return;
        }
        if (!placement.bone().equals(bone.name())) return;
        if (false) {                 // too small on screen for a tool
            VillagerFrameStats.detailExtra();
            return;
        }

        if (entity.isHoldingOrb()) {
            renderHandOrb(poseStack, bone, entity, bufferSource, partialTick, placement);
        }

        if (CartographerProps.handsTaken(entity, partialTick)) return;     // its things are drawn at pick_item_r

        ItemStack stack = tavernRightHand(entity, cookRightHand(entity, farmerRightHand(entity, displayedStack(entity))));
        if (stack.isEmpty()) return;
        // Leading an animal: the rope starts in the fist, and the spare coil of it hangs there.
        if (stack.is(Items.LEAD) && entity.usesBaseVillagerRig() && LeadSupply.usesLead(entity.getProfession())) {
            CookProps.renderLead(poseStack, entity, bone, bufferSource, packedLight, packedOverlay);
            return;
        }

        if (isBowAim(entity, stack)) {
            renderAimedBow(poseStack, bone, stack, entity, bufferSource, partialTick,
                    packedLight, packedOverlay, placement);
            return;
        }
        // A player's hold: the archer's bow, the Cartographer's shovel.
        HeldItemTransform.Adjust playerHold = isBowCarry(entity, stack)
                ? HeldItemTransform.BOW_CARRY : CartographerProps.carriesShovel(entity, stack)
                ? HeldItemTransform.MAP_SHOVEL_HOLD : null;
        if (playerHold != null) {
            renderCarriedBow(poseStack, bone, stack, entity, bufferSource, partialTick,
                    packedLight, packedOverlay, placement, playerHold);
            return;
        }
        if (entity.isEating()) {
            renderEatenFood(poseStack, bone, stack, entity, bufferSource, partialTick,
                    packedLight, packedOverlay, placement);
            return;
        }

        HeldItemTransform.Adjust tool = HeldItemTransform.adjustFor(stack);
        // The farmer's hoe sits in the fist as in the walking grip, standing and walking, at the
        // axe's placement and FARMER_HOE_SCALE. Tilling, the till clip moves it from there into
        // both hands, as the lumberjack's chop does the axe (tools/till/twohand.js).
        boolean farmerTilling = entity.getAnimation() == VillagerAnimationState.TILL
                || entity.getAnimation() == VillagerAnimationState.TILL_SKILLED;
        boolean farmerHoeCarry = entity.getProfession() == Profession.FARMER && tool == HeldItemTransform.HOE
                && entity.getMocapClip() == 0 && (isOrdinaryCarry(entity) || farmerTilling);
        if (farmerHoeCarry) tool = HeldItemTransform.AXE;

        poseStack.pushPose();
        // The matrix already carries this bone's full animated transform: the renderer
        // ran prepMatrixForBone (translate -> pivot -> rotate -> scale -> un-pivot) before
        // handing control to the layers, leaving the origin at model origin. That is the
        // same frame BentLimb drew the limb's cubes in, so a swept point goes straight in.
        // The normal placement compensates for the third-person item's built-in
        // translation. Eating, planting, and shearing use the centred FIXED transform instead,
        // so the item origin can sit directly in the fist during those animations.
        boolean eating = entity.isEating();
        boolean centeredHandItem = eating || isFarmerPlanting(entity) || isFarmerHoldingShears(entity, stack)
                || NpcEntity.isDisplayOnly(stack) && !isShownDigTool(entity, stack);
        boolean ordinaryCarry = isOrdinaryCarry(entity);
        // Whatever a guard does, the sword starts from one frame in his fist; GuardHold lays it across the palm, or as his clip keys it.
        boolean guardSwordCarry = entity.getProfession().isGuardLike() && tool == HeldItemTransform.SWORD
                && !centeredHandItem;
        // Felling a tree the lumberjack keeps the walking grip on its right fist, and the
        // chop clip turns and shifts the axe from there onto the line both hands hold.
        boolean lumberjackAxe = entity.getProfession() == Profession.LUMBERJACK
                && tool == HeldItemTransform.AXE && entity.getMocapClip() == 0;
        boolean twoHandChop = lumberjackAxe && entity.getAnimation() == VillagerAnimationState.LUMBER_CHOP;
        boolean lumberjackAxeCarry = lumberjackAxe && (ordinaryCarry || twoHandChop);
        // Mining, the miner keeps the walking grip on its right fist, and the swing (tools/mine) turns and
        // shifts the pickaxe from there. It is a player's size whatever he does with it.
        boolean minerPickaxe = entity.getProfession() == Profession.MINER && tool == HeldItemTransform.PICKAXE
                && !centeredHandItem;
        boolean minerMining = minerPickaxe && entity.getAnimation() == VillagerAnimationState.MINE
                && entity.getMocapClip() == 0;
        boolean minerPickaxeCarry = minerPickaxe && (ordinaryCarry || minerMining);
        // The Builder's swing upward was made with the tool sticking out of the fist (tools/builder); it stays so for the moment
        // it is still shown after.
        boolean builderToolCarry = entity.getProfession() == Profession.BUILDER && entity.getMocapClip() == 0
                && (ordinaryCarry || entity.getAnimation().isBuilderWork()) && isShownDigTool(entity, stack);
        boolean workToolCarry = lumberjackAxeCarry || minerPickaxeCarry || farmerHoeCarry || builderToolCarry;
        boolean toolCarry = guardSwordCarry || workToolCarry;
        boolean butcherSword = entity.getProfession() == Profession.BUTCHER && tool == HeldItemTransform.SWORD
                && !centeredHandItem && entity.usesBaseVillagerRig();
        // The tankard is centred like any display item, but its own offsets still count, so
        // /helditem tankard can move it in the fist (the other centred items have none to add).
        boolean tankard = tool == HeldItemTransform.TANKARD;
        BentLimb.Grip grip = butcherSword ? BentLimb.handGrip(bone, BUTCHER_SWORD_UP, 0f, 0f) : BentLimb.handGrip(bone,
                                               centeredHandItem ? CENTERED_GRIP_UP + (tankard ? tool.offsetY() : 0f)
                                                       : placement.offsetY() + tool.offsetY()
                                                       + (guardSwordCarry ? GUARD_SWORD_CARRY_UP : 0f)
                                                       + (workToolCarry ? WORK_TOOL_CARRY_UP : 0f),
                                               centeredHandItem ? CENTERED_GRIP_SIDE + (tankard ? tool.offsetX() : 0f)
                                                       : placement.offsetX() + tool.offsetX()
                                                       + (guardSwordCarry ? GUARD_SWORD_CARRY_SIDE : 0f)
                                                       + (workToolCarry ? WORK_TOOL_CARRY_SIDE : 0f),
                                               centeredHandItem ? (tankard ? tool.offsetZ() : 0f)
                                                       : placement.offsetZ() + tool.offsetZ());
        if (grip == null) {
            // Not a limb -- nothing to hang an item on, but place it rather than drop it.
            bone.translateToPivotPoint(poseStack);
        } else {
            poseStack.translate(grip.position().x, grip.position().y, grip.position().z);
            if (centeredHandItem) {
                // Undo the upper-arm rotation so the centered item's height and
                // depth offsets stay in the villager's frame as the arm moves.
                Vector3f centeredOffset = new Quaternionf()
                        .rotateZ(GeoCompat.rotZ(bone)).rotateY(GeoCompat.rotY(bone)).rotateX(GeoCompat.rotX(bone))
                        .invert().transform(new Vector3f(0, CENTERED_VERTICAL_OFFSET, CENTERED_DEPTH_OFFSET));
                poseStack.translate(centeredOffset.x(), centeredOffset.y(), centeredOffset.z());
            }
            poseStack.mulPose(grip.rotation());
            if (guardSwordCarry) GuardHold.SWORD.apply(poseStack, entity,
                    GeoCompat.bone(currentModel, AXE_HOLD_BONE), partialTick);
            else if (lumberjackAxeCarry) applyAxeHold(poseStack, entity, twoHandChop, partialTick, entity.lumberShow());
            else if (farmerHoeCarry) applyAxeHold(poseStack, entity, farmerTilling, partialTick, null);
            else if (minerPickaxeCarry) applyMinerHold(poseStack, entity, minerMining, partialTick,
                    turnInModel(bone).mul(grip.rotation()), placement, tool);
            // The butcher's clips turn its sword from the way he carries it, which the bone's rest is (tools/butcher).
            else if (butcherSword && entity.getMocapClip() == 0) {
                applyAxeHold(poseStack, entity, entity.getAnimation().isButcherSword(), partialTick, null);
            }
        }

        if (butcherSword) {
            poseStack.translate(0f, BUTCHER_SWORD_Y, BUTCHER_SWORD_Z);
            poseStack.mulPose(BUTCHER_SWORD_TURN);
        } else {
            poseStack.mulPose(Axis.XP.rotationDegrees(placement.rotX() + tool.rotX()));
            poseStack.mulPose(Axis.YP.rotationDegrees(placement.rotY() + tool.rotY()));
            poseStack.mulPose(Axis.ZP.rotationDegrees(placement.rotZ() + tool.rotZ()
                    + (toolCarry ? TOOL_CARRY_ROT_Z : 0f)));
        }
        if (toolCarry) {
            poseStack.mulPose(Axis.XP.rotationDegrees(TOOL_CARRY_STRAIGHTEN_X));
            poseStack.mulPose(guardSwordCarry ? SWORD_CARRY_ROLL : WORK_TOOL_CARRY_ROLL);
            // The vanilla handheld sprite runs 10 degrees off local Y before its display
            // transform. Move the item along that axis without moving its hand anchor.
            float slide = guardSwordCarry ? GUARD_SWORD_CARRY_SLIDE : WORK_TOOL_CARRY_SLIDE;
            poseStack.translate(0f,
                    slide * Math.cos(Math.toRadians(TOOL_CARRY_STRAIGHTEN_X)),
                    -slide * Math.sin(Math.toRadians(TOOL_CARRY_STRAIGHTEN_X)));
        }
        float scale = butcherSword ? BUTCHER_SWORD_SCALE : placement.scale() * tool.scale() * (centeredHandItem ? CENTERED_ITEM_SCALE : 1f)
                * (farmerHoeCarry ? FARMER_HOE_SCALE : 1f)
                * (lumberjackAxeCarry || builderToolCarry ? LUMBERJACK_AXE_SCALE : 1f)
                * (guardSwordCarry ? GUARD_SWORD_SCALE : 1f)
                * (minerPickaxe ? MINER_PICKAXE_SCALE : 1f);
        poseStack.scale(scale, scale, scale);

        renderStackForBone(poseStack, bone, stack, entity, bufferSource, partialTick, packedLight, packedOverlay);

        poseStack.popPose();
    }

    /**
     * Eating: where the fist closes on the food (+Z is the forearm's back). Tied to the eat
     * clip, which was baked with these numbers (tools/eat sketch GRIP_UP, GRIP_FWD, GRIP_TURN,
     * GRIP_TILT, FOOD_SLIDE, GRIP_SPIN); change them together or the bite misses the mouth.
     */
    private static final float EAT_GRIP_UP = 1.5f, EAT_GRIP_FORWARD = -0.4f;
    /** The food is turned in the hand toward the face, so the forearm itself never twists (10-17c). */
    private static final float EAT_FOOD_TURN = 34.8f;
    /** Then leans out of the fist, so with the fist at the right cheek its end reaches across into the mouth. */
    private static final float EAT_FOOD_TILT = 75.6f;
    /** Slid along its own length toward the far end (px): the fist holds the far half, the near half shows. */
    private static final float EAT_FOOD_SLIDE = -0.84f;
    /** Turned about its own length so its face shows rather than its edge. */
    private static final float EAT_FOOD_SPIN = 0f;
    /** Vanilla food sprites run corner to corner; this lays the long way along the hold. */
    private static final float EAT_FOOD_ROLL = -45f;

    /**
     * The food while eating, placed as in the tools/eat sketch the eat clip was
     * baked from: there the clip brings the food's far end onto the mouth at
     * every bite, so this hold and the clip go together.
     */
    private void renderEatenFood(PoseStack poseStack, GeoBone bone, ItemStack stack, T entity,
                                 SubmitNodeCollector bufferSource, float partialTick,
                                 int packedLight, int packedOverlay, HeldItemTransform placement) {
        poseStack.pushPose();
        BentLimb.Grip grip = BentLimb.handGrip(bone, EAT_GRIP_UP, placement.offsetX(),
                placement.offsetZ() + EAT_GRIP_FORWARD);
        if (grip == null) {
            bone.translateToPivotPoint(poseStack);
        } else {
            poseStack.translate(grip.position().x, grip.position().y, grip.position().z);
            poseStack.mulPose(grip.rotation());
        }
        // Forearm frame: +X the villager's right, +Y up the arm, -Z its front.
        poseStack.mulPose(Axis.YP.rotationDegrees(EAT_FOOD_TURN));
        poseStack.mulPose(Axis.XP.rotationDegrees(EAT_FOOD_TILT));
        poseStack.translate(0f, EAT_FOOD_SLIDE / 16f, 0f);
        poseStack.mulPose(Axis.YP.rotationDegrees(EAT_FOOD_SPIN));
        poseStack.mulPose(Axis.ZP.rotationDegrees(EAT_FOOD_ROLL));
        poseStack.scale(CENTERED_ITEM_SCALE, CENTERED_ITEM_SCALE, CENTERED_ITEM_SCALE);
        renderStackForBone(poseStack, bone, stack, entity, bufferSource, partialTick, packedLight, packedOverlay);
        poseStack.popPose();
    }

    /** The boxless bone the lumber_* and farmer_till_* clips key the two-handed tool place on, and butcher_* the sword's (geo/base_villager.json). */
    private static final String AXE_HOLD_BONE = "axe_hold";

    /** The two-handed hold on a lumberjack or farmer, kept to ease out of and to turn in from. */
    private static final class AxeHold {
        /** The clip's own hold, last read off the bone. */
        final Vector3f position = new Vector3f();
        final Quaternionf rotation = new Quaternionf();
        /** When the chop ended (ticks and partial), or -1 while it plays. */
        float endedAt = -1f;
        /** What was drawn last frame (none yet: the plain grip), and where a turn in starts from. */
        final Vector3f shownPosition = new Vector3f(), fromPosition = new Vector3f();
        final Quaternionf shownRotation = new Quaternionf(), fromRotation = new Quaternionf();
        /** The miner's: the same two, but the pickaxe's turn in the villager's own frame, not in his fist's. */
        final Quaternionf shownTurn = new Quaternionf(), fromTurn = new Quaternionf();
        /** The lumberjack's show, or the miner's clip start, the current turn in belongs to. */
        int turnShow = -1;
        /** When it was last drawn (ticks and partial). */
        float drawnAt;
    }

    /** Not drawn for this long (ticks), a hold is not eased from any more. */
    private static final float HOLD_FORGOTTEN = 5f;

    /** Per lumberjack or farmer, render thread only; dropped with the entity or once eased out. */
    private static final java.util.WeakHashMap<NpcEntity, AxeHold> AXE_HOLDS = new java.util.WeakHashMap<>();

    /**
     * The turn and shift from the walking grip to where both hands hold the axe, as
     * the lumberjack's clips key them on {@link #AXE_HOLD_BONE}: in the fist's frame, applied
     * the way GeckoLib applies a bone's own keys (move, then Z, Y, X). The clip was
     * baked so that this, on the fist BentLimb draws, puts the handle in his hands
     * (tools/lumber, {@code LumberStage.hold}). Once he stops, the bone drops its keys at
     * once, so the last hold is eased back to the plain grip over the work clip's blend
     * out, as the arms are.
     *
     * <p>{@code show}: the lumberjack's moves at a tree. A hold can sit up to 180 degrees off the
     * walking grip, and the clip's own blend in eases the three keyed angles one by one, so
     * the axe wobbled round in his fist. While he eases into the first move it turns instead about
     * one axis from whatever was drawn (the walking grip, or a hold easing out) to that move's first
     * frame, which the clip then carries on from. Null: the others' clips, blended as they are.
     */
    private void applyAxeHold(PoseStack poseStack, T entity, boolean chopping, float partialTick,
                              @javax.annotation.Nullable LumberShowPlayer show) {
        AxeHold hold = AXE_HOLDS.get(entity);
        float now = entity.tickCount + partialTick;
        if (hold != null) {
            // not in his hand for a while (put away at the end of a tree, out of sight): nothing to turn on from
            if (Math.abs(now - hold.drawnAt) > HOLD_FORGOTTEN) {
                AXE_HOLDS.remove(entity);
                hold = null;
            } else {
                hold.drawnAt = now;
            }
        }
        if (chopping) {
            GeoBone bone = GeoCompat.bone(currentModel, AXE_HOLD_BONE);
            if (bone == null) return;
            if (hold == null) {
                AXE_HOLDS.put(entity, hold = new AxeHold());
                hold.drawnAt = now;
            }
            hold.position.set(-GeoCompat.posX(bone) / 16f, GeoCompat.posY(bone) / 16f, GeoCompat.posZ(bone) / 16f);
            hold.rotation.identity().rotateZ(GeoCompat.rotZ(bone)).rotateY(GeoCompat.rotY(bone)).rotateX(GeoCompat.rotX(bone));
            hold.endedAt = -1f;
            float u = show == null ? 1f : show.easedIn();
            if (u < 1f) {
                if (hold.turnShow != show.showId()) {
                    hold.turnShow = show.showId();
                    hold.fromPosition.set(hold.shownPosition);
                    hold.fromRotation.set(hold.shownRotation);
                }
                LumberMove first = show.firstMove();
                u = u * u * (3f - 2f * u);
                hold.fromPosition.lerp(new Vector3f(-first.holdPosition(0) / 16f,
                        first.holdPosition(1) / 16f, first.holdPosition(2) / 16f), u, hold.shownPosition);
                hold.fromRotation.slerp(new Quaternionf()
                        .rotateZ((float) Math.toRadians(first.holdRotation(2)))
                        .rotateY((float) Math.toRadians(-first.holdRotation(1)))
                        .rotateX((float) Math.toRadians(-first.holdRotation(0))), u, hold.shownRotation);
            } else {
                hold.shownPosition.set(hold.position);
                hold.shownRotation.set(hold.rotation);
            }
            poseStack.translate(hold.shownPosition.x, hold.shownPosition.y, hold.shownPosition.z);
            poseStack.mulPose(hold.shownRotation);
            return;
        }
        if (hold == null) return;
        if (hold.endedAt < 0f) {
            hold.endedAt = now;
            // ease out from what was last drawn, which mid turn in is not the clip's own hold
            hold.position.set(hold.shownPosition);
            hold.rotation.set(hold.shownRotation);
        }
        float left = AnimationBlend.enabled(AnimationBlend.Group.WORK)
                ? 1f - (now - hold.endedAt) / AnimationBlend.outTicks(AnimationBlend.Group.WORK) : 0f;
        if (left <= 0f) {
            AXE_HOLDS.remove(entity);
            return;
        }
        hold.position.mul(left, hold.shownPosition);
        new Quaternionf().slerp(hold.rotation, left, hold.shownRotation);
        poseStack.translate(hold.shownPosition.x, hold.shownPosition.y, hold.shownPosition.z);
        poseStack.mulPose(hold.shownRotation);
    }

    /** How much of the blend in the pickaxe's own turn takes: it leads, and the arms then bring it up over his shoulder. */
    private static final float MINER_TURN_SHARE = 0.75f;

    /**
     * How the miner's pickaxe sits in his fist, as his swing (tools/mine) keys it; not {@code swinging}: easing back
     * to the walking grip. {@code fist} is the turn of the fist in the villager's own frame. From grip to hold is most
     * of a half turn in the fist, but the arm comes up by nearly as much, so turned in the fist the head swept
     * back through his shoulder and out again. It is turned in the villager's frame instead, straight towards
     * how it will stand once the arm is up ({@link MinerSwing#aim}); not towards where the fist would
     * hold it now, which is behind him while the arm still hangs.
     */
    private void applyMinerHold(PoseStack poseStack, T entity, boolean swinging,
                                float partialTick, Quaternionf fist, HeldItemTransform placement, HeldItemTransform.Adjust tool) {
        AxeHold hold = AXE_HOLDS.get(entity);
        float now = entity.tickCount + partialTick;
        if (hold != null && Math.abs(now - hold.drawnAt) > HOLD_FORGOTTEN) hold = null;
        if (hold == null) {
            if (!swinging) {
                AXE_HOLDS.remove(entity);
                return;
            }
            AXE_HOLDS.put(entity, hold = new AxeHold());
            hold.shownTurn.set(fist);
        }
        hold.drawnAt = now;
        int move = swinging ? entity.workClipStartTick() : -2;
        if (hold.turnShow != move) {
            hold.turnShow = move;
            hold.endedAt = now;
            hold.fromPosition.set(hold.shownPosition);
            hold.fromTurn.set(hold.shownTurn);
            nearerSide(hold, minerAim(swinging), fist, placement, tool);
        }
        float u = (swinging ? entity.workClipTicks(partialTick) : now - hold.endedAt) / VillagerAnimationState.WORK_BLEND_TICKS;
        hold.position.zero();
        hold.rotation.identity();
        if (swinging) {
            GeoBone bone = u < 1f ? null : GeoCompat.bone(currentModel, AXE_HOLD_BONE);
            if (bone != null) {
                hold.position.set(-GeoCompat.posX(bone) / 16f, GeoCompat.posY(bone) / 16f, GeoCompat.posZ(bone) / 16f);
                hold.rotation.rotateZ(GeoCompat.rotZ(bone)).rotateY(GeoCompat.rotY(bone)).rotateX(GeoCompat.rotX(bone));
            } else {
                hold.position.set(-MinerSwing.holdPosition(0) / 16f, MinerSwing.holdPosition(1) / 16f, MinerSwing.holdPosition(2) / 16f);
                hold.rotation.rotateZ((float) Math.toRadians(MinerSwing.holdRotation(2)))
                        .rotateY((float) Math.toRadians(-MinerSwing.holdRotation(1)))
                        .rotateX((float) Math.toRadians(-MinerSwing.holdRotation(0)));
            }
        } else if (u >= 1f) {
            AXE_HOLDS.remove(entity);
            return;
        }
        float eased = Math.clamp(u / MINER_TURN_SHARE, 0f, 1f);
        eased = eased * eased * (3f - 2f * eased);
        hold.fromPosition.lerp(hold.position, eased, hold.shownPosition);
        float real = Math.clamp(2f * u - 1f, 0f, 1f);
        hold.fromTurn.slerp(minerAim(swinging).slerp(new Quaternionf(fist).mul(hold.rotation), real * real * (3f - 2f * real)),
                eased, hold.shownTurn);
        poseStack.translate(hold.shownPosition.x, hold.shownPosition.y, hold.shownPosition.z);
        poseStack.mulPose(new Quaternionf(fist).invert().mul(hold.shownTurn));
    }

    /** How the pickaxe will stand when the arm is where it is going: over his shoulder, or hanging in the walking grip again. */
    private static Quaternionf minerAim(boolean up) {
        return new Quaternionf(MinerSwing.aim(up, 0), MinerSwing.aim(up, 1), MinerSwing.aim(up, 2), MinerSwing.aim(up, 3)).normalize();
    }

    /** Where a pickaxe's handle runs through its picture, in the hand (px): half a pixel off the diagonal. */
    private static final Vector3f PICKAXE_HANDLE = new Vector3f(0f, 4.1f, 1.09f);

    /**
     * A pickaxe looks the same turned half round its handle, so a turn may start from either side: from the one
     * that is nearer to {@code aim}. The tip that hung lowest becomes the one that strikes, a quarter turn instead
     * of a half.
     */
    private static void nearerSide(AxeHold hold, Quaternionf aim, Quaternionf fist, HeldItemTransform placement, HeldItemTransform.Adjust tool) {
        Quaternionf grip = new Quaternionf()
                .rotateX((float) Math.toRadians(placement.rotX() + tool.rotX()))
                .rotateY((float) Math.toRadians(placement.rotY() + tool.rotY()))
                .rotateZ((float) Math.toRadians(placement.rotZ() + tool.rotZ() + TOOL_CARRY_ROT_Z))
                .rotateX((float) Math.toRadians(TOOL_CARRY_STRAIGHTEN_X));
        Vector3f handle = grip.transform(new Vector3f(0f, (float) Math.cos(Math.toRadians(TOOL_CARRY_STRAIGHTEN_X)),
                -(float) Math.sin(Math.toRadians(TOOL_CARRY_STRAIGHTEN_X))));
        Quaternionf half = new Quaternionf().rotationAxis((float) Math.PI, handle);
        Quaternionf other = new Quaternionf(hold.fromTurn).mul(half);
        if (Math.abs(other.dot(aim)) <= Math.abs(hold.fromTurn.dot(aim))) return;
        // The handle does not run through the fist's middle: turned about its own line it stays where it is.
        Vector3f through = grip.mul(WORK_TOOL_CARRY_ROLL).transform(new Vector3f(PICKAXE_HANDLE)
                .mul(placement.scale() * tool.scale() * MINER_PICKAXE_SCALE / 16f));
        Vector3f shift = new Vector3f(through).sub(half.transform(new Vector3f(through)));
        hold.fromPosition.add(new Quaternionf(fist).invert().mul(hold.fromTurn).transform(shift));
        hold.fromTurn.set(other);
    }

    /** The turn of a bone in the villager's own frame, as the bones above it and it are posed now. */
    private static Quaternionf turnInModel(GeoBone bone) {
        Quaternionf turn = bone.parent() == null ? new Quaternionf() : turnInModel(bone.parent());
        return turn.rotateZ(GeoCompat.rotZ(bone)).rotateY(GeoCompat.rotY(bone)).rotateX(GeoCompat.rotX(bone));
    }

    /** The palm orb's anchor: in the fist, a pixel up from the fingertips. */
    private static final float ORB_GRIP_UP = 1f;
    /** How far above the fist the orb floats, straight up in the world, in blocks. */
    private static final float ORB_LIFT = 0.17f;
    /** The palm orb is a little smaller than the thrown one. */
    private static final float ORB_HAND_SIZE = 0.8f;

    /**
     * The cleric's healing orb, floating on top of its right hand from the start
     * of a throw until it leaves. Placed at the fist through the same bend the
     * arm is drawn with, then lifted straight up in the world, so it rests above
     * the palm whatever angle the forearm is at.
     */
    private void renderHandOrb(PoseStack poseStack, GeoBone bone, T entity, SubmitNodeCollector bufferSource,
                               float partialTick, HeldItemTransform placement) {
        poseStack.pushPose();
        if (entity.hasRawLimbs()) {
            // Rigid boxes: the fist is wherever the forearm box's own transform puts it.
            if (!BentLimb.toRigidHandPoint(poseStack, bone, ORB_GRIP_UP, placement.offsetX(), placement.offsetZ())) {
                bone.translateToPivotPoint(poseStack);
            }
        } else {
            BentLimb.Grip grip = BentLimb.handGrip(bone, ORB_GRIP_UP, placement.offsetX(), placement.offsetZ());
            if (grip == null) {
                bone.translateToPivotPoint(poseStack);
            } else {
                poseStack.translate(grip.position().x, grip.position().y, grip.position().z);
            }
        }
        Vector3f fist = poseStack.last().pose().transformPosition(new Vector3f());
        poseStack.last().pose().setTranslation(fist.x, fist.y + ORB_LIFT, fist.z);
        HealingOrbRenderer.submitAt(poseStack, bufferSource, entity.tickCount + partialTick, ORB_HAND_SIZE);
        poseStack.popPose();
        // The pose is camera-relative: add the camera back to tell the entity
        // where in the world its sparkles belong.
        net.minecraft.world.phys.Vec3 camera = net.minecraft.client.Minecraft.getInstance()
                .gameRenderer.getMainCamera().position();
        entity.noteHandOrbDrawn(camera.add(fist.x, fist.y + ORB_LIFT, fist.z));
    }

    private ItemStack getStackForBone(GeoBone bone, T entity) {
        return HeldItemTransform.forEntity(entity).bone().equals(bone.name())
                ? displayedStack(entity)
                : null;
    }

    /** What is drawn in the hand now; the guard's lowered shield shows only beside the sword ({@link ShieldGeoLayer}). */
    static ItemStack displayedStack(NpcEntity entity) {
        // A reader's hands are for the book (CookProps draws it) and the shelf; the held
        // tool is untouched and reappears the moment its moves are over.
        if (entity.getAnimation().isLibraryMove() || entity.getAnimation() == VillagerAnimationState.READ) return ItemStack.EMPTY;
        // Talking takes both hands: a tool or a sword would swing about. What he holds up to show stays (TalkMoves.withThing).
        if (entity.emptyHandsForTalk()) return ItemStack.EMPTY;
        // A guard looking around at its post does it empty handed; the sword
        // is still in its hand and shows again when the look ends.
        // Since 12-22 a guard with a sword keeps it in hand: its own look (guard_look) was made with it.
        if (entity.isLookingAround() && !entity.keepsSwordLookingAround()) return ItemStack.EMPTY;
        // Asleep in bed, or dozing on a Town Hall seat or floor: hands drawn empty.
        // The tool stays in hand and shows again on waking.
        if (entity.isSleeping()) return ItemStack.EMPTY;
        VillagerAnimationState anim = entity.getAnimation();
        if (anim == VillagerAnimationState.SLEEP_LYING_DOWN
                || anim == VillagerAnimationState.SLEEP_SITTING_DOWN) return ItemStack.EMPTY;
        // Against a wall the hands rest over the knees from the end of the sit-down to the
        // start of the stand-up: a tool there would go through the shins.
        if (anim.isWallSleep()) return ItemStack.EMPTY;
        // Both hands are on the bard's bass or violin: one on the neck, one on the strings or the bow.
        if (anim.isOnTheBeat()) return ItemStack.EMPTY;
        // Working at a crafting table both hands are on the grid; the tool shows again after.
        if (anim == VillagerAnimationState.CRAFT_TABLE) return ItemStack.EMPTY;
        // The Builder's hands are on a block, the plan or his knee (BuilderProps draws the first two).
        if (anim.isBuilderWork() && anim != VillagerAnimationState.BUILDER_DIG_UP
                && (entity.getBuildCell() == null || !BuilderThrow.caught(entity))) return ItemStack.EMPTY;
        // Washing at a cauldron both hands are in the water or on the farmer; the tool shows again after.
        if (anim == VillagerAnimationState.WASH) return ItemStack.EMPTY;
        // EatActivity reserves the current serving in the offhand. It shows in the
        // eating hand only from when it leaves the pocket until the last piece is
        // eaten; the tool in the main hand stays put away for the whole meal.
        if (entity.isEating()) {
            return entity.showsFoodInHand()
                    ? entity.getOffhandItem() : ItemStack.EMPTY;
        }
        return entity.getMainHandItem();
    }

    /**
     * Planting, pulling up crops or picking (berries, glow berries, cocoa, cane): whatever is
     * in hand sits in the fist the same way, as in the tools/field and tools/pick previews.
     */
    private static boolean isFarmerPlanting(NpcEntity entity) {
        VillagerAnimationState animation = entity.getAnimation();
        return entity.getProfession() == Profession.FARMER
                && (animation == VillagerAnimationState.PLANT
                        || animation == VillagerAnimationState.HARVEST
                        || animation.isFarmerPick());
    }

    /** The left upper arm on the base rig: the farmer's second hand for the crop or fruit. */
    private static final String LEFT_ARM_BONE = "left_arm", RIGHT_ARM_BONE = "right_arm";
    /**
     * Boxless bones the farmer_plant_*, farmer_harvest_* and farmer_pick_* clips key at
     * position y 1 while something is in that fist, 0 while it is empty (geo/base_villager.json;
     * baked by tools/field and tools/pick). pick_item is the left fist, pick_item_r the right.
     */
    private static final String PICK_ITEM_BONE = "pick_item", PICK_ITEM_R_BONE = "pick_item_r";

    /** Test probe (TestShots): the hand flags as this draw reads them. */
    private String handProbe(GeoBone drawn) {
        StringBuilder out = new StringBuilder(drawn.name());
        for (String name : new String[]{PICK_ITEM_BONE, PICK_ITEM_R_BONE}) {
            GeoBone flag = GeoCompat.bone(currentModel, name);
            out.append(' ').append(name).append('=')
                    .append(flag == null ? "none" : flag.frameSnapshot == null ? "nosnap"
                            : String.format(java.util.Locale.ROOT, "%.2f", GeoCompat.posY(flag)));
        }
        return out.toString();
    }

    private boolean fistFull(String flagBone) {
        GeoBone flag = GeoCompat.bone(currentModel, flagBone);
        return flag != null && GeoCompat.posY(flag) > 0.5f;
    }

    /**
     * The farmer's right fist at the new field clips. Planting: the seed (or cane, berry,
     * bone meal) shows from when it comes out of the pouch until it goes into the soil.
     * Pulling up crops: the hand is empty but for the crop it has just plucked.
     */
    private ItemStack farmerRightHand(T entity, ItemStack held) {
        if (entity.getProfession() != Profession.FARMER || entity.getMocapClip() != 0) return held;
        VillagerAnimationState animation = entity.getAnimation();
        if (animation == VillagerAnimationState.PLANT) return fistFull(PICK_ITEM_R_BONE) ? held : ItemStack.EMPTY;
        if (animation == VillagerAnimationState.HARVEST) {
            return fistFull(PICK_ITEM_R_BONE) ? fieldCrop(entity) : ItemStack.EMPTY;
        }
        return held;
    }

    /**
     * The left fist: the farmer's crop being pulled up, or the berries, glow berries, cocoa
     * beans or cane just cut, from the catch to the pocket. Placed as the preview pages do:
     * the right hand's centred grip mirrored (1 px in from the other side, the side turns
     * reversed), FIXED.
     */
    private void renderLeftHandItem(PoseStack poseStack, T entity, GeoBone bone, SubmitNodeCollector bufferSource,
                                      float partialTick, int packedLight, int packedOverlay,
                                      HeldItemTransform placement) {
        if (entity.getMocapClip() != 0) return;
        ItemStack stack = CookProps.handles(entity.getAnimation()) || entity.getAnimation().isCookWork() ? ItemStack.EMPTY
                : entity.getProfession() == Profession.LUMBERJACK ? lumberjackLeftHand(entity) : farmerLeftHand(entity);
        if (stack.isEmpty()) return;

        poseStack.pushPose();
        BentLimb.Grip grip = BentLimb.handGrip(bone, CENTERED_GRIP_UP, -CENTERED_GRIP_SIDE, 0f);
        if (grip == null) {
            bone.translateToPivotPoint(poseStack);
        } else {
            poseStack.translate(grip.position().x, grip.position().y, grip.position().z);
            Vector3f centeredOffset = new Quaternionf()
                    .rotateZ(GeoCompat.rotZ(bone)).rotateY(GeoCompat.rotY(bone)).rotateX(GeoCompat.rotX(bone))
                    .invert().transform(new Vector3f(0, CENTERED_VERTICAL_OFFSET, CENTERED_DEPTH_OFFSET));
            poseStack.translate(centeredOffset.x(), centeredOffset.y(), centeredOffset.z());
            poseStack.mulPose(grip.rotation());
        }
        poseStack.mulPose(Axis.XP.rotationDegrees(placement.rotX()));
        poseStack.mulPose(Axis.YP.rotationDegrees(-placement.rotY()));
        poseStack.mulPose(Axis.ZP.rotationDegrees(-placement.rotZ()));
        float scale = placement.scale() * CENTERED_ITEM_SCALE;
        poseStack.scale(scale, scale, scale);
        if (TestShots.probing()) {
            org.joml.Vector3f at = poseStack.last().pose().transformPosition(new org.joml.Vector3f());
            net.minecraft.world.phys.Vec3 cam = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().position();
            entity.handProbe += String.format(java.util.Locale.ROOT, " L=%s grip=%s at=%.2f,%.2f,%.2f from-feet=%.2f,%.2f,%.2f scale=%.3f",
                    stack.getItem(), grip != null, at.x, at.y, at.z,
                    at.x + cam.x - entity.getX(), at.y + cam.y - entity.getY(), at.z + cam.z - entity.getZ(), scale);
        }
        renderStackForBone(poseStack, bone, stack, entity, bufferSource, partialTick, packedLight, packedOverlay);
        poseStack.popPose();
    }

    /** The sapling a lumberjack plants where the tree stood, from his pouch until it is in the ground. */
    private ItemStack lumberjackLeftHand(T entity) {
        return entity.getAnimation() == VillagerAnimationState.LUMBER_CHOP && fistFull(PICK_ITEM_BONE)
                ? entity.getCookProp() : ItemStack.EMPTY;
    }

    /** What the farmer's left fist holds: the crop being pulled up or the fruit just cut. */
    private ItemStack farmerLeftHand(T entity) {
        if (entity.getProfession() != Profession.FARMER) return ItemStack.EMPTY;
        VillagerAnimationState animation = entity.getAnimation();
        boolean harvest = animation == VillagerAnimationState.HARVEST;
        if (!harvest && !animation.isFarmerPick()) return ItemStack.EMPTY;
        // Planting cocoa or composting, the main hand holds what goes in; nothing is picked.
        ItemStack held = entity.getMainHandItem();
        if (!harvest && !held.isEmpty() && !held.is(Items.SHEARS)) return ItemStack.EMPTY;
        if (!fistFull(PICK_ITEM_BONE)) return ItemStack.EMPTY;
        return harvest ? fieldCrop(entity) : pickedFruit(entity, animation);
    }

    /**
     * R7 arm wrestling (tools/tavern): the tankard is set down beside the chair while the right fist grips; the clips key
     * pick_item_r at position y 2 for that, so 2 means no tankard in the fist (1 and 0 still draw it).
     */
    private ItemStack tavernRightHand(T entity, ItemStack held) {
        VillagerAnimationState animation = entity.getAnimation();
        if (animation != VillagerAnimationState.TAVERN_WRESTLE && animation != VillagerAnimationState.TAVERN_WRESTLE_WIN
                && animation != VillagerAnimationState.TAVERN_WRESTLE_LOSE) return held;
        return fistSlot(PICK_ITEM_R_BONE) == 2 ? ItemStack.EMPTY : held;
    }

    /** Turns the rolled number up: the model has 1 up, 6 down, 2 south, 5 north, 3 east, 4 west. */
    private static final Quaternionf[] DIE_FACE_UP = {
            new Quaternionf(), new Quaternionf().rotationX(-Mth.HALF_PI), new Quaternionf().rotationZ(Mth.HALF_PI),
            new Quaternionf().rotationZ(-Mth.HALF_PI), new Quaternionf().rotationX(Mth.HALF_PI), new Quaternionf().rotationX(Mth.PI)};

    /**
     * The die of a tavern dice throw (village/brain/TavernDice). tavern_dice_throw moves the boxless bone pick_item along
     * the die's whole way: in the left fist, through the air, on the table, back into the fist; its scale is 2 while the die
     * is there and 1 else (as at rest, so easing between clips never shows one).
     */
    private void renderDie(PoseStack poseStack, T entity, GeoBone bone, SubmitNodeCollector bufferSource,
                           int packedLight, int packedOverlay) {
        if (entity.getAnimation() != VillagerAnimationState.TAVERN_DICE_THROW || GeoCompat.scaleY(bone) < 1.5f) return;
        if (!entity.usesBaseVillagerRig()) return;
        int roll = Mth.clamp(entity.getTavernDieRoll(), 1, 6);
        poseStack.pushPose();
        // The handed frame carries the bone's keyed scale (2) on GeckoLib 5.5.7 as on 4 (RenderUtil.transformToBone).
        poseStack.scale(1f / GeoCompat.scaleX(bone), 1f / GeoCompat.scaleY(bone), 1f / GeoCompat.scaleZ(bone));
        poseStack.mulPose(DIE_FACE_UP[roll - 1]);
        GeoCompat.submitItem(poseStack, bufferSource, entity, DisplayStacks.of(com.alex.test.ModItems.TAVERN_DIE.get()),
                ItemDisplayContext.NONE, packedLight, packedOverlay);
        poseStack.popPose();
    }

    /**
     * The things of the new clips (CookProps: cook, smith): on the block and in both fists, all drawn here at once. GeckoLib
     * walks the body's children in the order of a hash of their names, and pick_item_r comes after the hips (so after both
     * arms) in base_villager and in the london and rustic cook and blacksmith (the same five children); before them, the
     * fists would be the last villager's. (1.21.11: every per-bone draw comes after the whole body was walked, so the fists
     * are this villager's whatever the order.)
     */
    private void renderCookProps(PoseStack poseStack, T entity, GeoBone bone, SubmitNodeCollector bufferSource, float partialTick,
                                 int packedLight, int packedOverlay) {
        boolean over = !CookProps.handles(entity.getAnimation());      // only the Teacher's and a reader's go on a moment longer
        if (over && entity.propEase == null || entity.getMocapClip() != 0) return;
        if (!entity.usesBaseVillagerRig()) return;
        GeoBone rightArm = GeoCompat.bone(currentModel, RIGHT_ARM_BONE), leftArm = GeoCompat.bone(currentModel, LEFT_ARM_BONE);
        if (over) {
            CookProps.renderOver(poseStack, entity, bone, partialTick, false, rightArm, leftArm,
                    bufferSource, packedLight, packedOverlay);
            return;
        }
        CookProps.render(poseStack, entity, bone, partialTick, rightArm, leftArm,
                bufferSource, packedLight, packedOverlay);
    }

    /** The Cartographer's things in its clips (CartographerProps), and what is left of them just after; drawn here for the same reason. */
    private void renderCartographerProps(PoseStack poseStack, T entity, GeoBone bone, SubmitNodeCollector bufferSource,
                                         float partialTick, int packedLight, int packedOverlay) {
        if (!entity.usesBaseVillagerRig()) return;
        CartographerProps.render(poseStack, entity, bone, GeoCompat.bone(currentModel, RIGHT_ARM_BONE),
                GeoCompat.bone(currentModel, LEFT_ARM_BONE), bufferSource, partialTick, packedLight, packedOverlay);
    }

    /**
     * Which thing a fist holds: a clip can key its flag bone at position y = 1 or 2 for the first or
     * second thing, 0 for an empty fist (tools/tavern); read to the nearest whole number.
     */
    private int fistSlot(String flagBone) {
        GeoBone flag = GeoCompat.bone(currentModel, flagBone);
        return flag == null ? 0 : Math.round(GeoCompat.posY(flag));
    }

    /** The right fist: empty in every clip whose things {@link CookProps} draws, and by the campfire. */
    private ItemStack cookRightHand(T entity, ItemStack held) {
        if (entity.getMocapClip() != 0) return held;
        VillagerAnimationState animation = entity.getAnimation();
        return CookProps.handles(animation) || animation.isCookWork() ? ItemStack.EMPTY : held;
    }

    /** Test probe: where a hand's item is drawn, from the camera and from the feet (blocks). */
    private static String probeAt(PoseStack poseStack, NpcEntity entity, String what, boolean grip) {
        Vector3f at = poseStack.last().pose().transformPosition(new Vector3f());
        net.minecraft.world.phys.Vec3 cam = net.minecraft.client.Minecraft.getInstance().gameRenderer.getMainCamera().position();
        return String.format(java.util.Locale.ROOT, "%s grip=%s at=%.2f,%.2f,%.2f from-feet=%.2f,%.2f,%.2f", what, grip,
                at.x, at.y, at.z, at.x + cam.x - entity.getX(), at.y + cam.y - entity.getY(), at.z + cam.z - entity.getZ());
    }

    /** Other (modded) crops: the block's own item, made once per block. */
    private static final java.util.Map<Block, ItemStack> CROP_ITEMS = new java.util.HashMap<>();

    /**
     * What a farmland harvest pulls up: the ripe crop he stands on (field work stands on the
     * tile itself), or the ripe one just ahead (a crop beside the last one is pulled from where
     * he kneels, on the young crop he just planted), else whichever crop is there.
     */
    private static ItemStack fieldCrop(NpcEntity entity) {
        BlockState feet = entity.level().getBlockState(entity.blockPosition());
        if (isRipeCrop(feet)) return cropItem(feet);
        BlockState ahead = entity.level().getBlockState(ahead(entity, 0.8, 0));
        if (isRipeCrop(ahead)) return cropItem(ahead);
        ItemStack crop = cropItem(feet);
        return crop.isEmpty() ? cropItem(ahead) : crop;
    }

    private static boolean isRipeCrop(BlockState state) {
        return state.getBlock() instanceof net.minecraft.world.level.block.CropBlock crop && crop.isMaxAge(state);
    }

    private static ItemStack cropItem(BlockState state) {
        Block block = state.getBlock();
        if (block == Blocks.WHEAT) return DisplayStacks.of(Items.WHEAT);
        if (block == Blocks.CARROTS) return DisplayStacks.of(Items.CARROT);
        if (block == Blocks.POTATOES) return DisplayStacks.of(Items.POTATO);
        if (block == Blocks.BEETROOTS) return DisplayStacks.of(Items.BEETROOT);
        if (!(block instanceof net.minecraft.world.level.block.CropBlock)) return ItemStack.EMPTY;
        return CROP_ITEMS.computeIfAbsent(block, b -> new ItemStack(b.asItem()));
    }

    private static final int[] LOW_HEIGHTS = {0, -1, 1}, MID_HEIGHTS = {1, 0, 2}, HIGH_HEIGHTS = {2, 3, 1};

    /**
     * What a pick takes: the fruit in front of him (the pick spot is 0.5 to 0.8 blocks from
     * it), at the height the clip reaches to (low: at his feet or below, middle: a block up,
     * high: two up), or at the height next to it.
     */
    private static ItemStack pickedFruit(NpcEntity entity, VillagerAnimationState animation) {
        int[] heights = animation == VillagerAnimationState.PICK ? MID_HEIGHTS
                : animation == VillagerAnimationState.PICK_HIGH ? HIGH_HEIGHTS : LOW_HEIGHTS;
        for (double distance : new double[] {0.8, 0.4}) {
            for (int up : heights) {
                ItemStack fruit = fruitItem(entity.level().getBlockState(ahead(entity, distance, up)));
                if (!fruit.isEmpty()) return fruit;
            }
        }
        return ItemStack.EMPTY;
    }

    private static ItemStack fruitItem(BlockState state) {
        Block block = state.getBlock();
        if (block == Blocks.SWEET_BERRY_BUSH) return DisplayStacks.of(Items.SWEET_BERRIES);
        if (block == Blocks.CAVE_VINES || block == Blocks.CAVE_VINES_PLANT) return DisplayStacks.of(Items.GLOW_BERRIES);
        if (block == Blocks.COCOA) return DisplayStacks.of(Items.COCOA_BEANS);
        if (block == Blocks.SUGAR_CANE) return DisplayStacks.of(Items.SUGAR_CANE);
        return ItemStack.EMPTY;
    }

    /** The block {@code distance} blocks in front of his body and {@code up} above his feet block. */
    private static BlockPos ahead(NpcEntity entity, double distance, int up) {
        float yaw = entity.yBodyRot * Mth.DEG_TO_RAD;
        return BlockPos.containing(entity.getX() - Mth.sin(yaw) * distance,
                entity.getY() + 0.01 + up, entity.getZ() + Mth.cos(yaw) * distance);
    }

    /**
     * Shears in a farmer's hand always sit in the fist like a planted seed, while
     * walking and idling as well as harvesting. Hoes and axes keep the normal grip.
     */
    private static boolean isFarmerHoldingShears(NpcEntity entity, ItemStack stack) {
        return entity.getProfession() == Profession.FARMER && stack.is(Items.SHEARS);
    }

    /** An archer drawing its bow (the AIM clip). */
    private static boolean isBowAim(NpcEntity entity, ItemStack stack) {
        return entity.getAnimation() == VillagerAnimationState.AIM && stack.is(Items.BOW);
    }

    /**
     * A tool shown in hand for a dig (the Builder clearing its site): held through the swing
     * like the miner's own pickaxe, not centred in the fist like a block held up.
     */
    private static boolean isShownDigTool(NpcEntity entity, ItemStack stack) {
        if (CartographerProps.carriesShovel(entity, stack)) return true;
        return (entity.getAnimation() == VillagerAnimationState.MINE
                || entity.getAnimation().isBuilderWork()       // digging over his head, or caught again after a throw
                || entity.getProfession() == Profession.BUILDER && isOrdinaryCarry(entity)) && NpcEntity.isDisplayOnly(stack)
                && (stack.is(net.minecraft.tags.ItemTags.PICKAXES) || stack.is(net.minecraft.tags.ItemTags.SHOVELS)
                        || stack.is(net.minecraft.tags.ItemTags.AXES));
    }

    /** Standing or walking, not previewing a mocap clip: tools get their walking grip. */
    private static boolean isOrdinaryCarry(NpcEntity entity) {
        VillagerAnimationState animation = entity.getAnimation();
        return (animation == VillagerAnimationState.IDLE || animation == VillagerAnimationState.WALK)
                && entity.getMocapClip() == 0;
    }

    /** An archer standing or walking with its bow. */
    private static boolean isBowCarry(NpcEntity entity, ItemStack stack) {
        return isOrdinaryCarry(entity) && entity.getProfession() == Profession.ARCHER && stack.is(Items.BOW);
    }

    /**
     * The bow while an archer stands or walks, held exactly the way a player holds one:
     * vanilla's hand placement (ItemInHandLayer) and the bow's own third-person
     * transform, so the fist closes on the bow's metal band and the string runs
     * through the forearm. The forearm's bend is carried through, so it follows the
     * arm. {@code carry} ({@link HeldItemTransform#BOW_CARRY}) nudges it from there.
     */
    private void renderCarriedBow(PoseStack poseStack, GeoBone bone, ItemStack stack, T entity,
                                  SubmitNodeCollector bufferSource, float partialTick,
                                  int packedLight, int packedOverlay, HeldItemTransform placement,
                                  HeldItemTransform.Adjust carry) {
        poseStack.pushPose();
        BentLimb.Grip grip = BentLimb.handGrip(bone, 0f, placement.offsetX(), placement.offsetZ() + PLAYER_HAND_Z);
        if (grip == null) {
            bone.translateToPivotPoint(poseStack);
        } else {
            poseStack.translate(grip.position().x, grip.position().y, grip.position().z);
            poseStack.mulPose(grip.rotation());
        }
        // Forearm frame: +X the villager's right, +Y up the arm, -Z its front.
        poseStack.translate(carry.offsetX() / 16f, carry.offsetY() / 16f, -carry.offsetZ() / 16f);
        poseStack.mulPose(PLAYER_HAND);
        poseStack.mulPose(Axis.YP.rotationDegrees(carry.rotY()));
        poseStack.mulPose(Axis.XP.rotationDegrees(carry.rotX()));
        poseStack.mulPose(Axis.ZP.rotationDegrees(carry.rotZ()));
        poseStack.scale(carry.scale(), carry.scale(), carry.scale());
        renderStackForBone(poseStack, bone, stack, entity, bufferSource, partialTick, packedLight, packedOverlay);
        poseStack.popPose();
    }

    /**
     * The bow while aiming: upright in front of the bow hand, string toward the
     * archer's face. The normal grip points an item along the forearm like a
     * sword, which with the arm raised laid the bow flat, pointing at the target.
     * So the bow is placed at the fist but turned in the villager's body frame
     * (the arm's own rotation undone), with the flat FIXED sprite, by
     * {@link HeldItemTransform#BOW_AIM}.
     */
    private void renderAimedBow(PoseStack poseStack, GeoBone bone, ItemStack stack, T entity,
                                SubmitNodeCollector bufferSource, float partialTick,
                                int packedLight, int packedOverlay, HeldItemTransform placement) {
        poseStack.pushPose();
        BentLimb.Grip grip = BentLimb.handGrip(bone, AIMED_BOW_GRIP_UP, placement.offsetX(), placement.offsetZ());
        if (grip == null) {
            bone.translateToPivotPoint(poseStack);
        } else {
            poseStack.translate(grip.position().x, grip.position().y, grip.position().z);
        }
        // prepMatrixForBone turned the frame by this arm's Z, Y, X rotation, and by every
        // bone above it; undo them all, arm first. The bow is then aligned to where the
        // villager faces (the target), not to its torso: the shot clip turns the upper
        // body side-on, as an archer stands, and the bow has to stay on the arrow's line.
        for (GeoBone b = bone; b != null; b = b.parent()) {
            poseStack.mulPose(new Quaternionf()
                    .rotateZ(GeoCompat.rotZ(b)).rotateY(GeoCompat.rotY(b)).rotateX(GeoCompat.rotX(b)).invert());
        }
        HeldItemTransform.Adjust aim = HeldItemTransform.BOW_AIM;
        // Body frame: +Y up, -Z the villager's front.
        poseStack.translate(aim.offsetX() / 16f, aim.offsetY() / 16f, -aim.offsetZ() / 16f);
        poseStack.mulPose(Axis.YP.rotationDegrees(aim.rotY()));
        poseStack.mulPose(Axis.XP.rotationDegrees(aim.rotX()));
        poseStack.mulPose(Axis.ZP.rotationDegrees(aim.rotZ()));
        poseStack.scale(aim.scale(), aim.scale(), aim.scale());
        renderStackForBone(poseStack, bone, stack, entity, bufferSource, partialTick, packedLight, packedOverlay);
        poseStack.popPose();
    }

    /** GeckoLib 4's item drawing at the stack's frame ({@code ItemRenderer.renderStatic}, right-handed). */
    private void renderStackForBone(PoseStack poseStack, GeoBone bone, ItemStack stack, T entity,
                                    SubmitNodeCollector bufferSource, float partialTick,
                                    int packedLight, int packedOverlay) {
        GeoCompat.submitItem(poseStack, bufferSource, entity, stack, getTransformTypeForStack(bone, stack, entity),
                packedLight, packedOverlay);
    }

    private ItemDisplayContext getTransformTypeForStack(GeoBone bone, ItemStack stack, T entity) {
        if (isBowAim(entity, stack)) return ItemDisplayContext.FIXED;
        if (entity.usesBaseVillagerRig() && LEFT_ARM_BONE.equals(bone.name())) return ItemDisplayContext.FIXED;
        if (entity.isEating()
                || isFarmerPlanting(entity) || isFarmerHoldingShears(entity, stack)
                || NpcEntity.isDisplayOnly(stack) && !isShownDigTool(entity, stack))
            return ItemDisplayContext.FIXED;

        // The two rigs hang the item off opposite arms, so match the context to the arm:
        // dynamic_villagers' "bone" is the left forearm, base_villager's "bone2" the right.
        //
        // This is a constant per (item model, context) and can never be a source of drift:
        // BlockAndItemGeoLayer always passes leftHand=false to ItemRenderer.renderStatic,
        // so no mirroring happens either. For vanilla handheld items the two contexts are
        // in fact identical — ItemTransforms falls back to the right-hand entry when a
        // model omits thirdperson_lefthand, which every vanilla tool does — so this only
        // bites for a modded item that defines a genuinely different left-hand transform.
        return entity.usesBaseVillagerRig()
                ? ItemDisplayContext.THIRD_PERSON_RIGHT_HAND
                : ItemDisplayContext.THIRD_PERSON_LEFT_HAND;
    }
}
