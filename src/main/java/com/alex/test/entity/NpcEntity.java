package com.alex.test.entity;

import com.alex.test.DynamicVillages;
import com.alex.test.animation.AnimationBlend;
import com.alex.test.animation.FastController;
import com.alex.test.animation.HurryGait;
import com.alex.test.animation.LumberShow;
import com.alex.test.animation.LumberShowPlayer;
import com.alex.test.animation.MinerSwing;
import com.alex.test.animation.OverlayBlend;
import com.alex.test.animation.PhasedLoopController;
import com.alex.test.animation.ProfessionAnimationPreview;
import com.alex.test.animation.RunPace;
import com.alex.test.block.WoodenChairBlock;
import com.alex.test.village.VillageChairs;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.inventory.InventoryManager;
import com.alex.test.ui.VillagerMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.names.VillagerNameBook;
import com.alex.test.village.names.VillagerNames;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.VillagerVillageLink;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.stats.VillagerSkills;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.core.ProfessionSkill;
import com.alex.test.village.villagers.core.ProfessionSkills;
import com.alex.test.village.villagers.guard.ShieldStance;
import com.alex.test.village.villagers.farmer.FarmerDirt;
import com.alex.test.village.villagers.farmer.FarmerSkinSequence;
import com.alex.test.village.villagers.bard.BardSkinSequence;
import com.alex.test.village.villagers.miner.MinerSkinSequence;
import com.alex.test.village.villagers.lumberjack.LumberjackSkinSequence;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import com.alex.test.village.villagers.settings.SettingsSchemaRegistry;
import com.alex.test.entity.mayor.MayorEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.component.DataComponents;
import java.util.function.IntUnaryOperator;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.control.JumpControl;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.animation.AnimationController;
import software.bernie.geckolib.animation.PlayState;
import software.bernie.geckolib.animation.RawAnimation;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Puppet NPC — the visual shell driven by the server-side {@link com.alex.test.village.VillagerModel}.
 *
 * <h3>Architectural rules</h3>
 * <ul>
 *   <li>Zero autonomous behaviour: {@link #registerGoals()} is intentionally empty.</li>
 *   <li>Owns only position/interpolation, animation state, hitbox/collision, rendering,
 *       and an item inventory.</li>
 *   <li>All movement decisions are made by {@link com.alex.test.village.VillagerModel}
 *       and pushed via {@link com.alex.test.village.MoveToCommand}.</li>
 *   <li>A stable {@link #npcId} links this puppet to its {@code VillagerModel} so it
 *       can be re-bound after chunk reload.</li>
 * </ul>
 *
 * <h3>Animations</h3>
 * GeckoLib drives all animations.  The controllers of note:
 * <ul>
 *   <li>{@code chop_controller} — the working clip for {@link VillagerAnimationState#CHOP},
 *       {@code LUMBER_CHOP}, {@code ATTACK} and {@code TILL} (set by e.g.
 *       {@link com.alex.test.village.villagers.lumberjack.behavior.ChopTreeActivity}).</li>
 *   <li>{@code idle_controller} — plays {@code nose wiggle} once, triggered server-side
 *       at randomly staggered 45–90 second intervals.</li>
 *   <li>{@code mocap_controller} — registered last, so it overrides every other
 *       controller on the bones it touches (which is all of them) while
 *       {@code /villager mocap} has a clip selected. Off for normal villagers.</li>
 * </ul>
 * The mocap clips also carry root motion, which is not in the clip: see
 * {@link MocapRootMotion} and {@link #tickMocapRootMotion}.
 */
public class NpcEntity extends PathfinderMob implements MenuProvider, GeoEntity {

    public static final String CHAIR_PREVIEW_TAG = "dynamicvillages.chair_preview";
    /**
     * Marks a villager spawned by {@code /villager mocap}. Its clip is synced
     * data that is not saved, so after a reload this tag is all that still
     * says it is a preview.
     */
    public static final String MOCAP_PREVIEW_TAG = "dynamicvillages.mocap_preview";
    /** Marks the throwaway villagers spawned by {@code thoughts lineup}. */
    public static final String THOUGHT_PREVIEW_TAG = "dynamicvillages_thought_preview";

    // -------------------------------------------------------------------------
    // GeckoLib
    // -------------------------------------------------------------------------

    // Every state a villager can be in plays a Mixamo clip, retargeted through
    // tools/mocap, except where the set has no take for it: eat, situp, crafting
    // and the nose wiggle keep the hand-keyed clip, each marked below. Forcing a
    // capture into a slot it does not fit reads worse than the clip it replaced,
    // which is what mixamo_gather did as a crafting loop.
    private static final RawAnimation ANIM_IDLE =
            RawAnimation.begin().thenLoop("mixamo_idle");

    /** Mixamo "Sad Walk": played instead of the walk while the villager is sad. */
    private static final RawAnimation ANIM_SAD_WALK =
            RawAnimation.begin().thenLoop("mixamo_sad_walk");
    /** Mixamo "Sad Idle": played instead of the idle while the villager is sad, standing still. */
    private static final RawAnimation ANIM_SAD_IDLE =
            RawAnimation.begin().thenLoop("mixamo_sad_idle");
    /**
     * Alex's own Rokoko capture of chopping wood (0911), mirrored, one-armed and
     * smoothed. Three things were done to it and each is measured in
     * tools/mocap/batch_takes.py:
     *
     * <p>Mirrored, because the performer led with the left hand -- 1.35 torso-heights
     * of travel against the right's 1.03 -- and the villager's axe hangs off
     * {@code bone2}, the right forearm. Unmirrored, the stroke landed on the empty
     * hand.
     *
     * <p>One-armed, because the capture is two-handed and this rig has no wrist or
     * fingers to absorb the off hand; it read as flailing. Held at rest it hangs
     * straight and the chop is one-handed, which is how a villager carries a tool.
     *
     * <p>A 3s cycle holding 92% of the take's motion, cut where its ends nearly meet
     * so the seam needs almost no cross-fade -- the jerk left in it is all in the last
     * seven frames, and a tighter cut took the legs there from 1.93 to 0.74.
     */
    private static final RawAnimation ANIM_CHOP =
            RawAnimation.begin().thenLoop("rok_chop");
    /** The butcher's clips (tools/butcher), named as their state in lower case: played once and held, the led walk's two looped. */
    private static final java.util.Map<VillagerAnimationState, RawAnimation> ANIM_BUTCHER = butcherClips();

    private static java.util.Map<VillagerAnimationState, RawAnimation> butcherClips() {
        var clips = new java.util.EnumMap<VillagerAnimationState, RawAnimation>(VillagerAnimationState.class);
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isButcherWork()) continue;
            String name = state.name().toLowerCase(java.util.Locale.ROOT);
            clips.put(state, state.isButcherLoop() ? RawAnimation.begin().thenLoop(name) : RawAnimation.begin().thenPlayAndHold(name));
        }
        return clips;
    }
    /**
     * The rancher at an animal (tools/rancher), one clip per ranch state, named as the state in lower case. Held at its
     * last frame, the first one again: the job ends in server ticks, so on a slow server a loop would do it all twice.
     */
    private static final java.util.Map<VillagerAnimationState, RawAnimation> ANIM_RANCH = ranchClips();

    private static java.util.Map<VillagerAnimationState, RawAnimation> ranchClips() {
        var clips = new java.util.EnumMap<VillagerAnimationState, RawAnimation>(VillagerAnimationState.class);
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (state.isRanchWork()) clips.put(state, RawAnimation.begin().thenPlayAndHold(state.name().toLowerCase(java.util.Locale.ROOT)));
        }
        return clips;
    }
    /**
     * Planting, baked in tools/field (10-17): a low squat, the fist goes into the soil and
     * the seed stays there (the pick_item_r bone hides it). Sow: one hand pokes and pinches,
     * the other braced on the soil. Press: pushes it in, both hands sweep and pat. Each is
     * one 43-tick loop that repeats cleanly; one of the two per job. The Builder and the Relic Hunter
     * kneel with them; a farmer has moves of his own ({@link #farmShowKind}).
     */
    private static final RawAnimation[] ANIM_PLANT = {
            RawAnimation.begin().thenLoop("farmer_plant_sow"),
            RawAnimation.begin().thenLoop("farmer_plant_press")};
    /**
     * One capture behind two states: an overhead hammer swing reads as mining a block
     * and as beating metal on an anvil alike, so the miner and the blacksmith share it.
     */
    private static final RawAnimation ANIM_MINE =
            RawAnimation.begin().thenLoop("mixamo_attack_down");
    /**
     * The miner's own MINE, made for its 1 x 2 tunnels ({@link MinerSwing}, baked by tools/mine): one swing over and
     * over until the block breaks. The overhand strike above swings out sideways, through both walls and the roof.
     */
    private static final RawAnimation ANIM_MINER = RawAnimation.begin().thenLoop(MinerSwing.CLIP);
    private static final RawAnimation ANIM_FORGE =
            RawAnimation.begin().thenLoop("mixamo_attack_down");
    /** The druid's dance (and the bard's, for now). */
    private static final RawAnimation ANIM_DANCE =
            RawAnimation.begin().thenLoop("rok_dance");
    /**
     * The tavern kick line (Mixamo "Jazz Dancing"), one clip per side of the
     * pair: the inner arm lies across the partner's upper back. Both dancers
     * start it on the same tick (PairDance), so the kicks land together.
     */
    private static final RawAnimation ANIM_JAZZ_PAIR_R =
            RawAnimation.begin().thenLoop("mixamo_jazz_pair_r");
    private static final RawAnimation ANIM_JAZZ_PAIR_L =
            RawAnimation.begin().thenLoop("mixamo_jazz_pair_l");
    /**
     * The bard's upright bass (tools/bass/BassTool.java): the hands are solved onto
     * the neck and strings, and the bass itself rides the {@code bard_bass} locator
     * the clip keys ({@code BardBassGeoLayer}). Base rig only.
     */
    private static final RawAnimation ANIM_BASS_PLAY =
            RawAnimation.begin().thenLoop("bard_bass_play");
    private static final RawAnimation ANIM_BASS_JAM =
            RawAnimation.begin().thenLoop("bard_bass_jam");
    /**
     * The seated bongo bard (tools/bongos/BongosTool.java), on the 6/8 beat of the band
     * song's drum part: clip time 0 is song time 0. The stool and drums ride the
     * {@code bard_stool} / {@code bard_bongos} locators ({@code BardBongosGeoLayer}).
     */
    private static final RawAnimation ANIM_BONGOS_PLAY =
            RawAnimation.begin().thenLoop("bard_bongos_play");
    private static final RawAnimation ANIM_BONGOS_JAM =
            RawAnimation.begin().thenLoop("bard_bongos_jam");
    /**
     * Mixamo "Standing 1H Magic Attack 01": the cleric's healing throw. Played
     * once and held, restarted for every throw; its last frame is its first, the
     * orb hand raised in front of the chest.
     */
    /**
     * The hurry loops ({@link HurryGait}), played by the walk controller in place of
     * the walk at a speed that follows the villager's pace ({@link RunPace}).
     */
    private static final RawAnimation ANIM_RUN =
            RawAnimation.begin().thenLoop("mixamo_run");
    private static final RawAnimation ANIM_SWORD_RUN =
            RawAnimation.begin().thenLoop("mixamo_run_sword");
    private static final RawAnimation ANIM_INJURED_RUN =
            RawAnimation.begin().thenLoop("mixamo_injured_run");
    private static final RawAnimation ANIM_JOG =
            RawAnimation.begin().thenLoop("mixamo_jog");
    /**
     * The bard's violin (tools/violin/ViolinTool.java): the hands are solved onto the
     * neck and the bow, and violin and bow ride the {@code bard_violin} and
     * {@code bard_bow} locators under the hips ({@code BardViolinGeoLayer}). The walk
     * clip keys only head, arms and bow, so the walk's legs and torso carry on under it.
     */
    private static final RawAnimation ANIM_PLAY_VIOLIN =
            RawAnimation.begin().thenLoop("bard_violin_walk");
    private static final RawAnimation ANIM_VIOLIN_DANCE =
            RawAnimation.begin().thenLoop("bard_violin_dance");
    private static final RawAnimation ANIM_VIOLIN_PLAY =
            RawAnimation.begin().thenLoop("bard_violin_play");
    /**
     * The bard's flute (tools/flute/FluteTool.java): the flute rides the {@code bard_flute}
     * locator under the head ({@code BardFluteGeoLayer}) and both hands are solved onto it.
     * The walk clip keys only head and arms, so the walk's legs and torso carry on under it.
     */
    private static final RawAnimation ANIM_PLAY_FLUTE =
            RawAnimation.begin().thenLoop("bard_flute_walk");
    private static final RawAnimation ANIM_FLUTE_DANCE =
            RawAnimation.begin().thenLoop("bard_flute_dance");
    private static final RawAnimation ANIM_FLUTE_PLAY =
            RawAnimation.begin().thenLoop("bard_flute_play");
    /**
     * The bard's guitar (tools/guitar/GuitarTool.java): the guitar rides the {@code bard_guitar}
     * locator under the hips ({@code BardGuitarGeoLayer}); the chord hand is solved onto the
     * neck and the strumming hand over the strings. The walk clip keys only head and arms.
     */
    private static final RawAnimation ANIM_PLAY_GUITAR =
            RawAnimation.begin().thenLoop("bard_guitar_walk");
    private static final RawAnimation ANIM_GUITAR_JAM =
            RawAnimation.begin().thenLoop("bard_guitar_jam");
    private static final RawAnimation ANIM_GUITAR_PLAY =
            RawAnimation.begin().thenLoop("bard_guitar_play");
    private static final RawAnimation ANIM_ATTACK =
            RawAnimation.begin().thenLoop("mixamo_slash");
    /** The mocap sword-block stance: the guard's ready pose between swings. */
    private static final RawAnimation ANIM_BLOCK =
            RawAnimation.begin().thenLoop("mixamo_block");
    /**
     * What a guard or captain plays with sword and shield (12-22, tools/guard): blows, ready
     * stance, shield stances, duty gestures. One per villager, client side.
     */
    private final com.alex.test.animation.GuardClips guardClips = new com.alex.test.animation.GuardClips();
    /** Hand-keyed: a face animation; no body capture has one. */
    private static final RawAnimation ANIM_NOSE_WIGGLE =
            RawAnimation.begin().thenPlay("nose wiggle");
    /** Hand-keyed: two small dips of the head, a "yes" in a conversation. */
    private static final RawAnimation ANIM_NOD =
            RawAnimation.begin().thenPlay("nod");
    private static final RawAnimation ANIM_NOSE_VARIANTS =
            RawAnimation.begin().thenLoop("nose_variants");
    private static final RawAnimation ANIM_CHEER =
            RawAnimation.begin().thenPlayAndHold("mixamo_cheer");
    /** The same wave with only the head and arms, so a seated villager waves without standing. */
    private static final RawAnimation ANIM_CHAIR_CHEER =
            RawAnimation.begin().thenPlayAndHold("mixamo_cheer_chair");
    /** Hand-keyed; held on its last frame so the hand stays up until the state ends. */
    private static final RawAnimation ANIM_SALUTE =
            RawAnimation.begin().thenPlayAndHold("salute");
    /** Barracks drill flourishes: a defender's power-up, a captain's kick. Played once. */
    private static final RawAnimation ANIM_POWER_UP =
            RawAnimation.begin().thenPlayAndHold("mixamo_power_up");
    private static final RawAnimation ANIM_KICK =
            RawAnimation.begin().thenPlayAndHold("mixamo_kick");
    /** A guard at its post looking around; the clip ends on the pose it starts from. */
    private static final RawAnimation ANIM_LOOK_AROUND =
            RawAnimation.begin().thenPlayAndHold("mixamo_look_around");
    /**
     * Hand-keyed: sitting down on the floor (a Town Hall sleeper, a visitor at
     * camp). Not mixamo_sit, which is a chair pose: its hips stop at seat
     * height, so on bare ground the villager hovered. This one ends on the
     * first frame of sleep_sitting_down and situp, so the chain runs on.
     */
    private static final RawAnimation ANIM_SITDOWN =
            RawAnimation.begin().thenPlayAndHold("sitdown");
    /**
     * The same take, looped, for sitting on a chair. mixamo_sit is authored as
     * a loop; played and held it froze on its last frame, which a villager
     * sitting through a whole meal or conversation made obvious.
     */
    private static final RawAnimation ANIM_CHAIR_SIT =
            RawAnimation.begin().thenLoop("mixamo_sit");
    private static final RawAnimation ANIM_SLEEP_SITTING_DOWN =
            RawAnimation.begin().thenLoop("sleep_sitting_down");
    /** Hand-keyed: no stand-up-from-sitting take in the set. */
    private static final RawAnimation ANIM_SITUP =
            RawAnimation.begin().thenPlayAndHold("situp");
    // Asleep in a bed: com.alex.test.animation.BedClips (sleep_lying_down, and the ways to lie of tools/bed).
    /**
     * Baked from tools/wallsleep: the same chain with the back to a wall, knees up.
     * The sit-down ends on wall_sleep's first frame and the stand-up starts on it.
     * The clips squash the eye sticker (eyes_bg) to nothing while asleep.
     */
    private static final RawAnimation ANIM_WALL_SITDOWN =
            RawAnimation.begin().thenPlayAndHold("wall_sitdown");
    private static final RawAnimation ANIM_WALL_SLEEP =
            RawAnimation.begin().thenLoop("wall_sleep");
    private static final RawAnimation ANIM_WALL_SITUP =
            RawAnimation.begin().thenPlayAndHold("wall_situp");
    /**
     * Baked from tools/eat/villager-eat-v1.html: reach into the hip pocket, look
     * at the food, four bites to the mouth with chewing, the other hand cupped
     * underneath, then a swallow and two pats on the belly. Keys hips, head,
     * nose and both arms only, so a seated villager's legs stay on the chair.
     */
    private static final RawAnimation ANIM_EAT =
            RawAnimation.begin().thenPlayAndHold("eat");
    /**
     * The archer's shot (Kevin Iglesias BowShot01 Load + Release, mirrored so the
     * bow is in the right hand, side-on to the target): restarted for every shot.
     */
    private static final RawAnimation ANIM_AIM =
            RawAnimation.begin().thenPlayAndHold("ki_bow_shot");
    /**
     * The mage's Arcane Bolt (Mixamo's Standing 1H Magic Attack 02): the casting
     * hand winds back and flicks forward, empty -- the bolt is light, not a
     * staff's; restarted for every cast.
     */
    private static final RawAnimation ANIM_MAGE_BOLT =
            RawAnimation.begin().thenPlayAndHold("mixamo_mage_bolt");
    /** The mage's other casts (see the MAGE_* states); each restarted for every cast. */
    private static final RawAnimation ANIM_MAGE_NOVA =
            RawAnimation.begin().thenPlayAndHold("mixamo_mage_nova");
    private static final RawAnimation ANIM_MAGE_CHAIN =
            RawAnimation.begin().thenPlayAndHold("mixamo_mage_chain");
    private static final RawAnimation ANIM_MAGE_WARD =
            RawAnimation.begin().thenPlayAndHold("mixamo_mage_ward");
    private static final RawAnimation ANIM_MAGE_STARFALL =
            RawAnimation.begin().thenPlayAndHold("mixamo_mage_starfall");
    private static final RawAnimation ANIM_ENCHANT_WEAVE =
            RawAnimation.begin().thenLoop("mixamo_enchant_weave");
    private static final RawAnimation ANIM_ENCHANT_PONDER =
            RawAnimation.begin().thenLoop("mixamo_enchant_ponder");
    private static final RawAnimation ANIM_ENCHANT_FINISH =
            RawAnimation.begin().thenPlayAndHold("mixamo_enchant_finish");
    private static final RawAnimation ANIM_ENCHANT_SEIZE =
            RawAnimation.begin().thenPlayAndHold("mixamo_enchant_seize");
    private static final RawAnimation ANIM_ENCHANT_TRANCE =
            RawAnimation.begin().thenLoop("mixamo_enchant_trance");
    private static final RawAnimation ANIM_ENCHANT_RELEASE =
            RawAnimation.begin().thenPlayAndHold("mixamo_enchant_release");
    private static final RawAnimation ANIM_THINK =
            RawAnimation.begin().thenPlayAndHold("mixamo_think");
    /** Chair variants leave hips and legs to the sitting controller. */
    private static final RawAnimation ANIM_CHAIR_THINK =
            RawAnimation.begin().thenPlayAndHold("mixamo_think_chair");
    /**
     * Mixamo's "Asking A Question With Two Hands". This played `mixamo_pray` until
     * the sweep in analyse_all.py caught it: Praying.fbx is 36 frames holding one
     * pose, and it retargeted to 0.4 degrees of joint motion -- a still, wired to a
     * conversation gesture.
     */
    private static final RawAnimation ANIM_ARM_ON_HIP =
            RawAnimation.begin().thenPlayAndHold("mixamo_talk");
    private static final RawAnimation ANIM_CHAIR_ARM_ON_HIP =
            RawAnimation.begin().thenPlayAndHold("mixamo_talk_chair");
    private static final RawAnimation ANIM_SHRUG =
            RawAnimation.begin().thenPlayAndHold("mixamo_shrug");
    private static final RawAnimation ANIM_CHAIR_SHRUG =
            RawAnimation.begin().thenPlayAndHold("mixamo_shrug_chair");
    /** Tavern guests (TavernLife, tools/tavern): on a chair, and standing (no legs keyed). */
    private static final RawAnimation ANIM_TAVERN_SIP = RawAnimation.begin().thenPlayAndHold("tavern_sip");
    private static final RawAnimation ANIM_TAVERN_SIP_STAND = RawAnimation.begin().thenPlayAndHold("tavern_sip_stand");
    private static final RawAnimation ANIM_TAVERN_LOOK = RawAnimation.begin().thenPlayAndHold("tavern_look");
    private static final RawAnimation ANIM_TAVERN_LOOK_STAND = RawAnimation.begin().thenPlayAndHold("tavern_look_stand");
    private static final RawAnimation ANIM_TAVERN_LAUGH = RawAnimation.begin().thenPlayAndHold("tavern_laugh");
    private static final RawAnimation ANIM_TAVERN_LAUGH_STAND = RawAnimation.begin().thenPlayAndHold("tavern_laugh_stand");
    private static final RawAnimation ANIM_TAVERN_STORY = RawAnimation.begin().thenPlayAndHold("tavern_story");
    private static final RawAnimation ANIM_TAVERN_STORY_STAND = RawAnimation.begin().thenPlayAndHold("tavern_story_stand");
    private static final RawAnimation ANIM_TAVERN_YAWN = RawAnimation.begin().thenPlayAndHold("tavern_yawn");
    private static final RawAnimation ANIM_TAVERN_YAWN_STAND = RawAnimation.begin().thenPlayAndHold("tavern_yawn_stand");
    /** Seated only: the moods settle in once, then loop until TavernLife ends them with the _out clip. */
    private static final RawAnimation ANIM_TAVERN_LEAN_BACK =
            RawAnimation.begin().thenPlay("tavern_lean_back_in").thenLoop("tavern_lean_back");
    private static final RawAnimation ANIM_TAVERN_LEAN_BACK_END = RawAnimation.begin().thenPlayAndHold("tavern_lean_back_out");
    private static final RawAnimation ANIM_TAVERN_CHIN =
            RawAnimation.begin().thenPlay("tavern_chin_in").thenLoop("tavern_chin");
    private static final RawAnimation ANIM_TAVERN_CHIN_END = RawAnimation.begin().thenPlayAndHold("tavern_chin_out");
    private static final RawAnimation ANIM_TAVERN_DOZE = RawAnimation.begin().thenPlayAndHold("tavern_doze");
    private static final RawAnimation ANIM_TAVERN_CHEERS_LEFT = RawAnimation.begin().thenPlayAndHold("tavern_cheers_left");
    private static final RawAnimation ANIM_TAVERN_CHEERS_RIGHT = RawAnimation.begin().thenPlayAndHold("tavern_cheers_right");
    private static final RawAnimation ANIM_TAVERN_CHEERS_ACROSS = RawAnimation.begin().thenPlayAndHold("tavern_cheers_across");
    private static final RawAnimation ANIM_TAVERN_CHEERS_STAND = RawAnimation.begin().thenPlayAndHold("tavern_cheers_stand");
    private static final RawAnimation ANIM_TAVERN_TOAST = RawAnimation.begin().thenPlayAndHold("tavern_toast");
    private static final RawAnimation ANIM_TAVERN_TOAST_STAND = RawAnimation.begin().thenPlayAndHold("tavern_toast_stand");
    private static final RawAnimation ANIM_TAVERN_CLAP = RawAnimation.begin().thenPlayAndHold("tavern_clap");
    private static final RawAnimation ANIM_TAVERN_CLAP_STAND = RawAnimation.begin().thenPlayAndHold("tavern_clap_stand");
    /** Standing only: leans in once, then loops until TavernLife pushes off with the _out clip. */
    private static final RawAnimation ANIM_TAVERN_COUNTER_LEAN =
            RawAnimation.begin().thenPlay("tavern_counter_lean_in_stand").thenLoop("tavern_counter_lean_stand");
    private static final RawAnimation ANIM_TAVERN_COUNTER_LEAN_END = RawAnimation.begin().thenPlayAndHold("tavern_counter_lean_out_stand");
    private static final RawAnimation ANIM_TAVERN_RAISE = RawAnimation.begin().thenPlayAndHold("tavern_raise");
    private static final RawAnimation ANIM_TAVERN_RAISE_STAND = RawAnimation.begin().thenPlayAndHold("tavern_raise_stand");
    /**
     * R7 arm wrestling, seated only: the lock once, then the strain loops until the bout ends it with the win or lose clip.
     * The strain sways the clasped hands over the table; the guest facing north or east plays the mirrored copy, so both
     * guests' hands go the same way (12-21). {@link #wrestleSide()} picks it.
     */
    private static final RawAnimation[] ANIM_TAVERN_WRESTLE = {
            RawAnimation.begin().thenPlay("tavern_wrestle_lock").thenLoop("tavern_wrestle_strain"),
            RawAnimation.begin().thenPlay("tavern_wrestle_lock").thenLoop("tavern_wrestle_strain_b")};
    private static final RawAnimation ANIM_TAVERN_WRESTLE_WIN = RawAnimation.begin().thenPlayAndHold("tavern_wrestle_win");
    private static final RawAnimation ANIM_TAVERN_WRESTLE_LOSE = RawAnimation.begin().thenPlayAndHold("tavern_wrestle_lose");
    /** R8 dice, seated only: leaning in, then watching; two loops, so neighbours do not move in step ([seat % 2]). */
    private static final RawAnimation[] ANIM_TAVERN_DICE_IN = {
            RawAnimation.begin().thenPlay("tavern_dice_in").thenLoop("tavern_dice_watch"),
            RawAnimation.begin().thenPlay("tavern_dice_in").thenLoop("tavern_dice_watch_b")};
    private static final RawAnimation[] ANIM_TAVERN_DICE_WATCH = {
            RawAnimation.begin().thenLoop("tavern_dice_watch"), RawAnimation.begin().thenLoop("tavern_dice_watch_b")};
    private static final RawAnimation ANIM_TAVERN_DICE_THROW = RawAnimation.begin().thenPlayAndHold("tavern_dice_throw");
    private static final RawAnimation ANIM_TAVERN_DICE_WIN = RawAnimation.begin().thenPlayAndHold("tavern_dice_win");
    private static final RawAnimation ANIM_TAVERN_DICE_GROAN = RawAnimation.begin().thenPlayAndHold("tavern_dice_groan");
    /**
     * The hand-keyed clip, not a capture. The set has no crafting take, and the
     * nearest thing in it -- {@code mixamo_gather} -- is a pick-it-off-the-floor
     * motion: looped at a workbench the villager squats to the ground over and
     * over. The authored clip works at chest height with its feet planted, which
     * is what crafting looks like.
     */
    /**
     * The same clip as FORGE and MINE. The authored crafting clip is gone and there is
     * no crafting take; an overhand strike is the motion it had anyway.
     */
    private static final RawAnimation ANIM_CRAFTING =
            RawAnimation.begin().thenLoop("mixamo_attack_down");
    /**
     * Work at a crafting table, keyed by hand against the table's top
     * (tools/crafting/CraftTool.java): the hands land on the front row of the grid,
     * the only part a villager's arms reach, and the body is drawn 3 px nearer the
     * table than the hitbox stands.
     */
    private static final RawAnimation ANIM_CRAFT_TABLE =
            RawAnimation.begin().thenLoop("craft_table");
    /** The smith's clips (tools/smith), by state: each a job played once and held, but the tending of the fire. */
    private static final java.util.Map<VillagerAnimationState, RawAnimation> ANIM_SMITH = smithClips();

    private static java.util.Map<VillagerAnimationState, RawAnimation> smithClips() {
        var clips = new java.util.EnumMap<VillagerAnimationState, RawAnimation>(VillagerAnimationState.class);
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isSmithProps()) continue;
            String name = state.name().toLowerCase(java.util.Locale.ROOT);
            clips.put(state, state == VillagerAnimationState.SMITH_TEND ? RawAnimation.begin().thenLoop(name)
                    : RawAnimation.begin().thenPlayAndHold(name));
        }
        return clips;
    }

    /** The Builder's clips (tools/builder), by state, named as the state in lower case: each played once and held. */
    private static final java.util.Map<VillagerAnimationState, RawAnimation> ANIM_BUILDER = builderClips();
    /** The Builder with a block in his arms, on his way to the site and standing (client BuilderProps draws the block). */
    private static final RawAnimation ANIM_BUILDER_CARRY = RawAnimation.begin().thenLoop("builder_carry");
    private static final RawAnimation ANIM_BUILDER_CARRY_STAND = RawAnimation.begin().thenLoop("builder_carry_stand");
    /** The blend into a Builder clip that does not follow on from another one, in clip ticks (BuilderPoses paces for it). */
    private static final int BUILDER_BLEND = 4;

    private static java.util.Map<VillagerAnimationState, RawAnimation> builderClips() {
        var clips = new java.util.EnumMap<VillagerAnimationState, RawAnimation>(VillagerAnimationState.class);
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (state.isBuilderWork()) {
                clips.put(state, RawAnimation.begin().thenPlayAndHold(state.name().toLowerCase(java.util.Locale.ROOT)));
            }
        }
        return clips;
    }

    /**
     * The farmer's wash at a cauldron, baked from the sketch in tools/wash: hands
     * reach the water only in a full cauldron (fists go no lower than 13.7 px).
     * Played once and held; WashActivity ends it after the clip.
     */
    private static final RawAnimation ANIM_WASH =
            RawAnimation.begin().thenPlayAndHold("farmer_wash");
    /**
     * The cook's work clips (tools/chef), one per state, named as the state in lower case. The ones
     * {@code isCookLoop} names loop; the rest play once and hold their last frame.
     */
    private static final java.util.Map<VillagerAnimationState, RawAnimation> ANIM_COOK = cookClips();

    private static java.util.Map<VillagerAnimationState, RawAnimation> cookClips() {
        var clips = new java.util.EnumMap<VillagerAnimationState, RawAnimation>(VillagerAnimationState.class);
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isCookWork()) continue;
            String name = state.name().toLowerCase(java.util.Locale.ROOT);
            clips.put(state, state.isCookLoop() ? RawAnimation.begin().thenLoop(name)
                    : RawAnimation.begin().thenPlayAndHold(name));
        }
        return clips;
    }
    /** The druid's own moves at a tree, a mine or a Dig Site (tools/druid), one per state, named as the state in lower case. */
    private static final java.util.Map<VillagerAnimationState, RawAnimation> ANIM_DRUID = druidClips();

    private static java.util.Map<VillagerAnimationState, RawAnimation> druidClips() {
        var clips = new java.util.EnumMap<VillagerAnimationState, RawAnimation>(VillagerAnimationState.class);
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isDruidWork()) continue;
            String name = state.name().toLowerCase(java.util.Locale.ROOT);
            clips.put(state, state.isDruidLoop() ? RawAnimation.begin().thenLoop(name)
                    : RawAnimation.begin().thenPlayAndHold(name));
        }
        return clips;
    }

    /** The Delver's brush: every clip of a height, in the order of {@link com.alex.test.animation.BrushShow#variant}. */
    private static final java.util.Map<VillagerAnimationState, RawAnimation[]> ANIM_BRUSH = brushClips();

    private static java.util.Map<VillagerAnimationState, RawAnimation[]> brushClips() {
        var clips = new java.util.EnumMap<VillagerAnimationState, RawAnimation[]>(VillagerAnimationState.class);
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isRelicBrush()) continue;
            RawAnimation[] all = new RawAnimation[com.alex.test.animation.BrushShow.variants()];
            for (int i = 0; i < all.length; i++) all[i] = RawAnimation.begin().thenLoop(com.alex.test.animation.BrushShow.clip(state, i));
            clips.put(state, all);
        }
        return clips;
    }

    /** Which of its four ways to brush the running work is, the same on the server and on every screen. */
    public int brushVariant() {
        return com.alex.test.animation.BrushShow.variant(workSequence(), getId());
    }

    /** Server: how many of each kind of move this Delver has made since it came in, so that the next one is another version ({@link com.alex.test.animation.DelverShow#variant}). */
    private final int[] delverMoves = new int[com.alex.test.animation.DelverShow.Kind.values().length];

    /** Which version of this kind of move comes next: never the last one again, whatever other work lay between. */
    public int nextDelverMove(com.alex.test.animation.DelverShow.Kind kind) {
        return com.alex.test.animation.DelverShow.variant(kind, delverMoves[kind.ordinal()]++, getId());
    }

    /** Starts brushing. The number of the move, which picks the version on every screen, is his own count of brushings: stone cut in between uses the shared number up. */
    public void startBrushing(VillagerAnimationState state, float speed) {
        if (level().isClientSide) return;
        int next = ++delverMoves[com.alex.test.animation.DelverShow.Kind.BRUSH.ordinal()];
        if (next == workSequence()) next = ++delverMoves[com.alex.test.animation.DelverShow.Kind.BRUSH.ordinal()];     // the same number would not start anew
        this.entityData.set(WORK_ANIMATION_SPEED, Math.clamp(speed, 0.25f, 3f));
        this.entityData.set(WORK_ANIMATION_SEQUENCE, next);
        setAnimation(state);
    }

    /** The Golem Sculptor's clips and the three of a waking statue (tools/sculptor), named as the state in lower case; a once clip holds its last frame. */
    private static final java.util.Map<VillagerAnimationState, RawAnimation> ANIM_SCULPTOR = sculptorClips();

    private static java.util.Map<VillagerAnimationState, RawAnimation> sculptorClips() {
        var clips = new java.util.EnumMap<VillagerAnimationState, RawAnimation>(VillagerAnimationState.class);
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isSculptMove()) continue;
            String name = state.name().toLowerCase(java.util.Locale.ROOT);
            clips.put(state, state.isSculptorLoop() ? RawAnimation.begin().thenLoop(name)
                    : RawAnimation.begin().thenPlayAndHold(name));
        }
        return clips;
    }

    /** The Cartographer's clips (tools/cartographer), named as the state in lower case like the cook's; a once clip holds its last frame. */
    private static final java.util.Map<VillagerAnimationState, RawAnimation> ANIM_CARTO = cartoClips();

    private static java.util.Map<VillagerAnimationState, RawAnimation> cartoClips() {
        var clips = new java.util.EnumMap<VillagerAnimationState, RawAnimation>(VillagerAnimationState.class);
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isCartoWork()) continue;
            String name = state.name().toLowerCase(java.util.Locale.ROOT);
            clips.put(state, state.isCartoLoop() ? RawAnimation.begin().thenLoop(name)
                    : RawAnimation.begin().thenPlayAndHold(name));
        }
        return clips;
    }
    /**
     * The Tradesman's moves (tools/trade), one per state, named as the state in lower case. The merchants have a clip called
     * trade_polish too, in their own files: go by these names, never by "trade_".
     */
    private static final java.util.Map<VillagerAnimationState, RawAnimation> ANIM_TRADE = tradeClips();
    private static final java.util.Set<String> TRADE_CLIP_NAMES = ANIM_TRADE.values().stream()
            .map(clip -> clip.getAnimationStages().get(0).animationName()).collect(java.util.stream.Collectors.toUnmodifiableSet());

    private static java.util.Map<VillagerAnimationState, RawAnimation> tradeClips() {
        var clips = new java.util.EnumMap<VillagerAnimationState, RawAnimation>(VillagerAnimationState.class);
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isTrade()) continue;
            String name = state.name().toLowerCase(java.util.Locale.ROOT);
            clips.put(state, state.isTradeLoop() ? RawAnimation.begin().thenLoop(name)
                    : RawAnimation.begin().thenPlayAndHold(name));
        }
        return clips;
    }
    /**
     * The enchanter's clips (tools/enchanter, animations/enchanter.animation.json), one per state, named as the state in
     * lower case. Reading, writing and hanging in the trance loop; the rest play once and hold their last frame.
     */
    private static final java.util.Map<VillagerAnimationState, RawAnimation> ANIM_ENCHANTER = enchanterClips();

    private static java.util.Map<VillagerAnimationState, RawAnimation> enchanterClips() {
        var clips = new java.util.EnumMap<VillagerAnimationState, RawAnimation>(VillagerAnimationState.class);
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isEnchanterWork()) continue;
            String name = state.name().toLowerCase(java.util.Locale.ROOT);
            clips.put(state, state.isEnchanterLoop() ? RawAnimation.begin().thenLoop(name)
                    : RawAnimation.begin().thenPlayAndHold(name));
        }
        return clips;
    }

    /** The Teacher's moves (tools/teacher), one per state, named as the state in lower case. */
    private static final java.util.Map<VillagerAnimationState, RawAnimation> ANIM_TEACHER = teacherClips();

    private static java.util.Map<VillagerAnimationState, RawAnimation> teacherClips() {
        var clips = new java.util.EnumMap<VillagerAnimationState, RawAnimation>(VillagerAnimationState.class);
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isTeacherWork()) continue;
            String name = state.name().toLowerCase(java.util.Locale.ROOT);
            clips.put(state, state.isTeacherLoop() ? RawAnimation.begin().thenLoop(name)
                    : RawAnimation.begin().thenPlayAndHold(name));
        }
        return clips;
    }
    /** The Cleric's moves and those of the ones he works on, any villager (tools/cleric), one per state, named as the state in lower case. */
    private static final java.util.Map<VillagerAnimationState, RawAnimation> ANIM_CLERIC = clericClips();

    private static java.util.Map<VillagerAnimationState, RawAnimation> clericClips() {
        var clips = new java.util.EnumMap<VillagerAnimationState, RawAnimation>(VillagerAnimationState.class);
        for (VillagerAnimationState state : VillagerAnimationState.values()) {
            if (!state.isClericWork() && !state.isClericPatient()) continue;   // in a sick bed: BedClips
            String name = state.name().toLowerCase(java.util.Locale.ROOT);
            clips.put(state, state.isClericLoop() ? RawAnimation.begin().thenLoop(name)
                    : RawAnimation.begin().thenPlayAndHold(name));
        }
        return clips;
    }

    /** Client: plays the lumberjack's moves at a tree, one after the other (LUMBER_CHOP). */
    private final LumberShowPlayer lumberShow = new LumberShowPlayer(this);
    /** Client: plays the farmer's tiles and plants, each put together anew. */
    private final com.alex.test.animation.FarmShowPlayer farmShow = new com.alex.test.animation.FarmShowPlayer(this);
    /** Whichever of the two is on has the work track. */
    private final com.alex.test.animation.PhaseKeepingController.Drive workShow = new com.alex.test.animation.PhaseKeepingController.Drive() {
        private boolean farm;
        @Override public boolean frame(float partialTick) { return (farm = farmShow.frame(partialTick)) || lumberShow.frame(partialTick); }
        @Override public boolean easingIn() { return farm ? farmShow.easingIn() : lumberShow.easingIn(); }
        @Override public double tick(double easeTicks) { return farm ? farmShow.tick(easeTicks) : lumberShow.tick(easeTicks); }
    };

    private final AnimatableInstanceCache animatableCache = GeckoLibUtil.createInstanceCache(this);

    /**
     * Client only: the fast posing step's note of this villager's saved bone states in bone
     * order (client {@code FastAnimationProcessor}). Never saved or sent.
     */
    public Object fastPoseCache;
    /** Client only: changes the server sent so far; an animation track with nothing to play is asked again at once ({@code FastController}). */
    public int changesSeen;

    /**
     * Client only: what the Teacher held in the move before this one (client {@code PropEase}), or where the enchanter's
     * things were last drawn ({@code EnchanterPropEase}). Never saved or sent.
     */
    public Object propEase;

    /** Server-side countdown until the next nose-wiggle trigger (ticks). */
    private int noseWiggleCooldown = -1; // stagger the first wiggle too

    private int nextNoseWiggleDelay() {
        return 20 * 45 + getRandom().nextInt(20 * 45 + 1);
    }

    /**
     * The clip for a working state, or null if this state is not work.
     *
     * <p>Mocap clips are solved on a flat copy of {@code base_villager} and written
     * onto its bone tree by {@code tools/mocap/retarget.py} ({@code flat_to_tree.py}),
     * so they play like any hand-keyed clip.
     */
    private RawAnimation workAnimation(VillagerAnimationState animation) {
        if (animation == getAnimation() && farmShowKind() != null) {
            RawAnimation farm = farmShow.clip();
            if (farm != null) return farm;
        }
        if (animation.isTeacherWork()) return teacherClip(animation);
        if (animation.isEnchanterWork()) return ANIM_ENCHANTER.get(animation);
        if (isInCare(animation)) return ANIM_CLERIC.get(animation);
        if (animation.isSculptMove()) return ANIM_SCULPTOR.get(animation);
        if (animation.isRelicBrush()) return ANIM_BRUSH.get(animation)[brushVariant()];
        return switch (animation) {
            case CHOP -> ANIM_CHOP;
            case DRUID_TREE_KNEEL, DRUID_TREE_COAX, DRUID_TREE_WHISPER, DRUID_TREE_SOIL, DRUID_TREE_RISE, DRUID_TREE_DRAW,
                 DRUID_TREE_SWAY, DRUID_TREE_BREATHER, DRUID_TREE_BURST, DRUID_TREE_PROUD, DRUID_MINE_BRACE, DRUID_MINE_HAUL,
                 DRUID_MINE_SLAM, DRUID_MINE_SHRUG, DRUID_PIT_SCOOP, DRUID_PIT_TAMP -> ANIM_DRUID.get(animation);
            case RANCH_SHEAR, RANCH_MILK, RANCH_EGG, RANCH_FEED_TALL, RANCH_FEED_PIG, RANCH_FEED_HEN, RANCH_BRUSH ->
                    ANIM_RANCH.get(animation);
            case BUTCHER_BLOW_TALL, BUTCHER_GRIND, BUTCHER_BLOW_SHEEP, BUTCHER_BLOW_PIG, BUTCHER_BLOW_CHICKEN,
                 BUTCHER_CLEAN_COW, BUTCHER_CLEAN_SHEEP, BUTCHER_CLEAN_PIG, BUTCHER_CLEAN_CHICKEN, BUTCHER_CHECK_EDGE,
                 BUTCHER_STEEL, BUTCHER_CUT_BIG, BUTCHER_CUT_CHICKEN, BUTCHER_FINISH, BUTCHER_GATHER, BUTCHER_LEAD_ON,
                 BUTCHER_LEAD_WALK, BUTCHER_LEAD_PULL, BUTCHER_LEAD_ON_LOW -> ANIM_BUTCHER.get(animation);
            case SMITH_MAKE_3, SMITH_MAKE_2, SMITH_MAKE_1, SMITH_LIGHT_3, SMITH_LIGHT_2, SMITH_LIGHT_1,
                 SMITH_MELT_3, SMITH_MELT_2, SMITH_MELT_1, SMITH_NETHERITE, SMITH_STOKE, SMITH_TEND, SMITH_TAKE_OUT,
                 SMITH_BOOK -> ANIM_SMITH.get(animation);
            case BUILDER_KNEEL_DOWN, BUILDER_SET_LEFT, BUILDER_SET_AHEAD, BUILDER_SET_RIGHT, BUILDER_SET_BELOW,
                 BUILDER_STAND_UP, BUILDER_PRESS_R, BUILDER_PRESS_L, BUILDER_PUSH_AHEAD, BUILDER_PUSH_ABOVE,
                 BUILDER_HEAVE_R, BUILDER_HEAVE_L, BUILDER_TOSS_R, BUILDER_TOSS_L, BUILDER_FIX_LOW, BUILDER_FIX_MID,
                 BUILDER_FIX_HIGH, BUILDER_DIG_UP, BUILDER_PLAN, BUILDER_KNOCK, BUILDER_PROUD ->
                    ANIM_BUILDER.get(animation);
            case LUMBER_CHOP -> lumberShow.clip();
            case PLANT -> ANIM_PLANT[farmVariant(0x51A7, 2)];
            case MINE -> isMinerAtRock() ? ANIM_MINER : ANIM_MINE;
            case FORGE -> ANIM_FORGE;
            case DANCE -> ANIM_DANCE;
            case JAZZ_PAIR_R -> ANIM_JAZZ_PAIR_R;
            case JAZZ_PAIR_L -> ANIM_JAZZ_PAIR_L;
            case BASS_PLAY -> ANIM_BASS_PLAY;
            case BASS_JAM -> ANIM_BASS_JAM;
            case BONGOS_PLAY -> ANIM_BONGOS_PLAY;
            case BONGOS_JAM -> ANIM_BONGOS_JAM;
            case PLAY_VIOLIN -> ANIM_PLAY_VIOLIN;
            case VIOLIN_DANCE -> ANIM_VIOLIN_DANCE;
            case VIOLIN_PLAY -> ANIM_VIOLIN_PLAY;
            case PLAY_FLUTE -> ANIM_PLAY_FLUTE;
            case FLUTE_DANCE -> ANIM_FLUTE_DANCE;
            case FLUTE_PLAY -> ANIM_FLUTE_PLAY;
            case PLAY_GUITAR -> ANIM_PLAY_GUITAR;
            case GUITAR_JAM -> ANIM_GUITAR_JAM;
            case GUITAR_PLAY -> ANIM_GUITAR_PLAY;
            case ATTACK -> ANIM_ATTACK;
            case GUARD_STANCE -> com.alex.test.animation.GuardClips.READY;
            case GUARD_STAND_OVER -> com.alex.test.animation.GuardClips.STAND_OVER;
            case AIM -> ANIM_AIM;
            case MAGE_BOLT -> ANIM_MAGE_BOLT;
            case MAGE_NOVA -> ANIM_MAGE_NOVA;
            case MAGE_CHAIN -> ANIM_MAGE_CHAIN;
            case MAGE_WARD -> ANIM_MAGE_WARD;
            case MAGE_STARFALL -> ANIM_MAGE_STARFALL;
            case ENCHANT_WEAVE -> ANIM_ENCHANT_WEAVE;
            case ENCHANT_PONDER -> ANIM_ENCHANT_PONDER;
            case ENCHANT_FINISH -> ANIM_ENCHANT_FINISH;
            case ENCHANT_SEIZE -> ANIM_ENCHANT_SEIZE;
            case ENCHANT_TRANCE -> ANIM_ENCHANT_TRANCE;
            case ENCHANT_RELEASE -> ANIM_ENCHANT_RELEASE;
            default -> null;
        };
    }

    /**
     * How long a controller blends from whatever it was showing into the clip it is
     * switching to, in ticks.
     *
     * <p>GeckoLib blends before the clip's loop begins. The farmer includes this
     * transition in its paced action duration. The old values were 2 to 5 ticks:
     * a tenth of a second to get from
     * a two-handed harvest pose to standing idle reads as a snap, and the farmer
     * does it after every tile.
     *
     * <p>{@code SETTLE} is longer because sitting down and lying down move the whole
     * body, and {@code FLOURISH} is shorter than the rest because a one-shot gesture
     * spends its transition inside its own runtime -- blend too long and the wave
     * has started before the arm is up.
     */
    private static final int BLEND = VillagerAnimationState.WORK_BLEND_TICKS;
    private static final int SETTLE = 12;
    private static final int FLOURISH = 6;

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        // Walk: loops while moving. Suppressed during sleep and eat so it cannot
        // bleed through onto shared bones. Phased: the first loop after loading in
        // starts at a per-villager offset so a freshly loaded village is not in lockstep.
        walkController = new PhasedLoopController<>(this, "walk_controller", BLEND, state -> {
            noteBuildLoad();
            // Getting up from a chair (sleep_controller plays it): off the seat in one step and the clip carries the body,
            // so the stand after it is there at once, as out of bed.
            if (chairRise.on(tickCount + state.getPartialTick())) {
                roseFromChair = true;
                return stopWalk(true);
            }
            // Water is no reason to stand still (before 12-26 a wet toe was enough, and he slid through a ford):
            // he wades, and swimming he treads water.
            if (isChairSeated()) {
                return stopWalk(false);
            }
            // An animation over this one is easing out (OverlayBlend): sit it out,
            // or that blend would start from the standing pose written here this
            // frame rather than from the pose on screen. The same for a field clip
            // starting straight over the last one (farmClipRestarting).
            if (overlaysOwnBase(state) || farmClipRestarting() || libraryClipLetsGoOfTheLegs()) {
                walkReloadForOverlay = true;
                return stopWalk(false);
            }
            VillagerAnimationState anim = getAnimation();
            if (anim == VillagerAnimationState.SITDOWN
                    || anim == VillagerAnimationState.CHAIR_SIT
                    || anim == VillagerAnimationState.SLEEP_SITTING_DOWN
                    || anim == VillagerAnimationState.SITUP
                    || liesInBedFor(anim)
                    || anim.isWallSleep()
                    || anim.isCampSeat()) {
                return stopWalk(liesInBedFor(anim) || isSleeping());
            }
            if (anim == VillagerAnimationState.EAT && (!isSad() || !hasSadIdleClip())) {
                return stopWalk(false);
            }
            // Coming back from any of those: blend in from the pose on screen.
            resumeWalk(state.getController());
            reloadWalkWhenLegsHandedBack(state);
            // Up from its chair: the stand for one tick, which the clip ends in; a walk eases in from that.
            if (roseFromChair) {
                if (walkUnblendedTick == tickCount) {
                    state.getController().setAnimation(standingClip());
                    return PlayState.CONTINUE;
                }
                roseFromChair = false;
            }
            if (anim == VillagerAnimationState.EAT) {
                // The eat clip keys the upper body, head and both arms. A sad villager
                // keeps its sad idle underneath for the legs; the eat controller is
                // registered later and wins on everything it keys.
                playingSadWalk = false;
                playingWalk = false;
                playingPacedWalk = false;
                playingHurry = HurryGait.NONE;
                state.getController().setAnimation(ANIM_SAD_IDLE);
                return PlayState.CONTINUE;
            }
            playingWalk = false;
            if (isWalkingForAnimation(state) || isHurryHop() || walksOnTheSpot()) {
                // A villager in a hurry runs, sad or not: someone needs it.
                RawAnimation hurry = hurryClip();
                if (hurry != null) {
                    playingSadWalk = false;
                    playingPacedWalk = false;
                    playingHurry = shownHurryGait();
                    state.getController().setAnimation(hurry);
                    return PlayState.CONTINUE;
                }
                playingHurry = HurryGait.NONE;
                if (loadUpSince >= 0) {
                    // A block in his arms: sad or not, he walks under its weight, the legs with the ground.
                    playingSadWalk = false;
                    playingPacedWalk = true;
                    state.getController().setAnimation(ANIM_BUILDER_CARRY);
                    return PlayState.CONTINUE;
                }
                playingSadWalk = isSad() && hasSadWalkClip();
                // Behind a raised shield a guard goes at 0.6 of its pace, and a bard
                // playing on the move can slow to a quarter: the legs follow the ground. Water slows him the same way.
                playingPacedWalk = !playingSadWalk && (showsShieldUp() || isInWaterOrBubble()
                        || anim == VillagerAnimationState.PLAY_VIOLIN
                        || anim == VillagerAnimationState.PLAY_FLUTE
                        || anim == VillagerAnimationState.PLAY_GUITAR);
                playingWalk = !walksOnTheSpot();
                state.getController().setAnimation(playingSadWalk ? ANIM_SAD_WALK
                        : com.alex.test.animation.WalkClips.loop(shownWalk()));
                return PlayState.CONTINUE;
            }
            // Standing still is a pose too. Without this the villager snapped to its
            // rest position the moment it stopped, which is the one frame no mocap
            // take contains.
            playingSadWalk = false;
            playingPacedWalk = false;
            playingHurry = HurryGait.NONE;
            state.getController().setAnimation(loadUpSince >= 0 ? ANIM_BUILDER_CARRY_STAND : standingClip());
            return PlayState.CONTINUE;
        });
        walkController.setAnimationSpeedHandler(NpcEntity::walkControllerSpeed);
        controllers.add(walkController);

        // Work clips win over walk on shared bones. Farmer actions sync their
        // playback speed and a sequence so each tile starts at frame zero.
        // PhaseKeepingController: looping clips keep their beat, so the effects timed from a
        // clip's start (chop thunks, mine dust, till dirt) stay on the blows.
        // At a tree the lumberjack's show has the clock (LumberShowPlayer).
        controllers.add(new com.alex.test.animation.PhaseKeepingController<NpcEntity>(this, "chop_controller", BLEND, workShow, state -> {
            RawAnimation clip = workClip(state);
            boolean enchanterAnew = clip != null && enchanterClipRestarting();
            if (clip != null) {
                int sequence = this.entityData.get(WORK_ANIMATION_SEQUENCE);
                if (sequence != renderedWorkAnimationSequence) {
                    // Over the enchanter's next writing move its trance runs on; it does not start afresh.
                    if (tranceState() == null) state.getController().forceAnimationReset();
                    renderedWorkAnimationSequence = sequence;
                    workClipStartTick = tickCount;
                    if (getAnimation().isBuilderWork() || getAnimation().isSculptorSetting()) noteBuilderClip();
                    if (getAnimation().isBongos()
                            && state.getController() instanceof com.alex.test.animation.PhaseKeepingController<?> keep) {
                        keep.startLate(bongoClipLate(sequence, state.getPartialTick()));
                    }
                    if (getAnimation().isDruidWork()
                            && state.getController() instanceof com.alex.test.animation.PhaseKeepingController<?> keep) {
                        double late = druidMoveLate(sequence, state.getPartialTick());
                        keep.startLate(late);
                        workClipStartTick = tickCount - (int) late;
                    }
                    if ((getAnimation().isSmithProps() || getAnimation().isSculptMove() || getAnimation().isRelicBrush()) && sequence == seenWorkSequence
                            && state.getController() instanceof com.alex.test.animation.PhaseKeepingController<?> keep) {
                        double late = lateInMove(tickCount - seenWorkSequenceTick + state.getPartialTick(),
                                getAnimation() == VillagerAnimationState.SMITH_TEND || getAnimation().isSculptorLoop() || getAnimation().isRelicBrush());
                        keep.startLate(late);
                        workClipStartTick = tickCount - (int) late;
                    }
                    if (getAnimation().isTeacherWork()
                            && state.getController() instanceof com.alex.test.animation.PhaseKeepingController<?> keep) {
                        seeTeacherMove();
                        double late = lateInMove(tickCount - teacherMoveSeenTick + state.getPartialTick(),
                                getAnimation().isTeacherLoop(), teacherBlend);
                        keep.startLate(late);
                        workClipStartTick = tickCount - (int) late;
                        teacherMoveStart = tickCount + state.getPartialTick() - late;
                    }
                    if (isInCare(getAnimation()) && state.getController() instanceof com.alex.test.animation.PhaseKeepingController<?> keep) {
                        seeClericMove();
                        // Both of a pair by the tick their clips came in, so the hands stay on the arm they bandage.
                        double late = lateInMove(tickCount - clericMoveSeenTick + state.getPartialTick(),
                                getAnimation().isClericLoop(), clericBlend);
                        keep.startLate(late);
                        workClipStartTick = tickCount - (int) late;
                    }
                    // Not the led walk, which comes without a number of its own; and a preview plays on a track that starts at 0.
                    if ((getAnimation().isRanchWork() || getAnimation().isButcherWork() && getAnimation() != VillagerAnimationState.BUTCHER_LEAD_WALK)
                            && state.getController() instanceof com.alex.test.animation.PhaseKeepingController<?> keep) {
                        double late = sequence == seenWorkSequence && sawWorkBegin && !isProfessionAnimationPreview()
                                ? lateInPlay(tickCount - seenWorkSequenceTick + state.getPartialTick()) : 0;
                        keep.startLate(late);
                        propMoveStart = tickCount + state.getPartialTick() - late;
                    }
                }
                if (enchanterAnew && state.getController() instanceof com.alex.test.animation.PhaseKeepingController<?> keep) {
                    double late = enchanterClipLate(state.getPartialTick());
                    if (late > 0) {
                        keep.forceAnimationReset();
                        keep.startLate(late);
                    }
                }
            }
            startMinerClip(state, clip != null);
            renderedEnchanterClip = getAnimation().isEnchanterWork() ? shownWorkState() : null;
            // A blow carries on from the last one or starts from the stance, and the shield
            // snaps up: short blends of their own, not the work clips' 8 ticks.
            int in = clip == null ? BLEND : getAnimation().isEnchanterWork() ? noteEnchanterClip() : swingsSword() ? guardClips.swingBlend()
                    : guardClips.shieldUp() ? guardClips.shieldBlend()
                    : getAnimation().isBuilderWork() ? builderBlend
                    : getAnimation().isTeacherWork() ? teacherBlend
                    : isInCare(getAnimation()) ? clericBlend : BLEND;
            return workBlend.handle(state.getController(), clip, in, tickCount,
                    canBlendOut(), () -> baseClip(state));
        }).setAnimationSpeedHandler(npc -> {
            if (npc.workBlend.blendingOut() || npc.guardClips.shieldUp()) return 1.0;
            if (npc.registeredAnimation() != null) return (double) npc.entityData.get(WORK_ANIMATION_SPEED);
            if (npc.workAnimation(npc.getAnimation()) != null) {
                return npc.workClipSpeed();
            }
            return npc.isCombatReady() ? 1.0 : (double) npc.entityData.get(WORK_ANIMATION_SPEED);
        }));

        // Sleep sequences: town-hall sit-sleep and bed lie-down.
        // On a chair the sitting pose holds whatever else is playing: eating and
        // conversation gestures are registered later, so they still win on the
        // arms while the legs stay bent over the seat.
        controllers.add(sleepController = new PhasedLoopController<>(this, "sleep_controller", SETTLE, state -> {
            RawAnimation up = chairRise.clip(tickCount + state.getPartialTick());
            if (up != null && !isSleeping()) {
                resumeSleep(state.getController(), true);
                sleepBlendIn(state.getController(), com.alex.test.animation.ChairWay.BLEND);
                state.getController().setAnimation(up);
                return PlayState.CONTINUE;
            }
            if (isChairSeated() && !isSleeping()) {
                // A seated gesture, meal or book easing out plays the chair sit
                // itself (OverlayBlend): sit that out, as the walk controller does.
                if (seatedOverlaysOwnBase(state)) {
                    sleepReloadForOverlay = true;
                    sleepStopped = true;
                    return PlayState.STOP;
                }
                resumeSleep(state.getController(), true);
                // Sitting down starts on his feet, off the seat: the body is there at once, the limbs blend (FastController).
                RawAnimation down = chairArrival.clip(tickCount + state.getPartialTick());
                sleepBlendIn(state.getController(), down != null ? com.alex.test.animation.ChairWay.BLEND : SETTLE);
                state.getController().setAnimation(down != null ? down : chairClip());
                return PlayState.CONTINUE;
            }
            VillagerAnimationState sitState = getAnimation();
            // Waking up, still lying in the bed: its wake move. Stood up already (a hit) with the state not yet
            // followed: nothing of it, this track stops below. The same for the other moves played lying in a bed
            // (hopped in, startled upright, lying back down).
            if (sitState.isBedLyingMove() && isSleeping()) return playBedWake(state.getController(), sitState);
            // Asleep in a bed, whichever way it lies: that way's loop, coming in its own way.
            RawAnimation bedLoop = com.alex.test.animation.BedClips.loop(sitState);
            if (bedLoop != null) return playBedLoop(state.getController(), bedLoop);
            // On a floor with the legs out (sitting down, asleep, getting up): the three new clips once the game has
            // all of them, with their own blends (bed plan round 11). Until then: the clips there were, as before, below.
            RawAnimation floorClip = com.alex.test.animation.BedClips.floor(sitState);
            if (floorClip != null) return playFloorClip(state.getController(), sitState, floorClip);
            // Awake by the campfire (sitting down, sitting there, getting up): its three clips once the game has all
            // of them. Until then the sit-down and the get-up there were, below; they shut the eyes, which
            // client/CampEyes keeps open for these states.
            RawAnimation campClip = com.alex.test.animation.BedClips.camp(sitState);
            if (campClip != null) return playCampClip(state.getController(), sitState, campClip);
            sleepBlendIn(state.getController(), SETTLE);
            if (sitState == VillagerAnimationState.SITDOWN
                    || sitState == VillagerAnimationState.CHAIR_SIT
                    || sitState == VillagerAnimationState.SLEEP_SITTING_DOWN
                    || sitState == VillagerAnimationState.SITUP
                    || sitState.isWallSleep()
                    || sitState.isCampSeat()) {
                resumeSleep(state.getController(), true);
            } else {
                sleepStopped = true;
            }
            switch (sitState) {
                // CAMP_SIT without its own clips: the sit-down goes on being held on its last picture, sitting.
                case SITDOWN, CAMP_SITDOWN, CAMP_SIT -> {
                    state.getController().setAnimation(ANIM_SITDOWN);
                    return PlayState.CONTINUE;
                }
                case CHAIR_SIT -> {
                    state.getController().setAnimation(ANIM_CHAIR_SIT);
                    return PlayState.CONTINUE;
                }
                case SLEEP_SITTING_DOWN -> {
                    state.getController().setAnimation(ANIM_SLEEP_SITTING_DOWN);
                    return PlayState.CONTINUE;
                }
                case SITUP, CAMP_SITUP -> {
                    state.getController().setAnimation(ANIM_SITUP);
                    return PlayState.CONTINUE;
                }
                case WALL_SITDOWN -> {
                    state.getController().setAnimation(ANIM_WALL_SITDOWN);
                    return PlayState.CONTINUE;
                }
                case WALL_SLEEP -> {
                    state.getController().setAnimation(ANIM_WALL_SLEEP);
                    return PlayState.CONTINUE;
                }
                case WALL_SITUP -> {
                    state.getController().setAnimation(ANIM_WALL_SITUP);
                    return PlayState.CONTINUE;
                }
                default -> { return PlayState.STOP; }
            }
        }));

        // Eat: plays once while EatActivity is running.
        controllers.add(new FastController<NpcEntity>(this, "eat_controller", FLOURISH, state -> {
            RawAnimation clip = eatClip();
            if (clip != null) {
                int sequence = getEatAnimationSequence();
                if (sequence != renderedEatAnimationSequence) {
                    renderedEatAnimationSequence = sequence;
                    state.getController().forceAnimationReset();
                    eatClipStartTick = tickCount;
                    eatClipStartAt = tickCount + state.getPartialTick();
                } else if (!eatClipRunning || clip != eatClipShown) {
                    eatClipStartTick = tickCount;
                    eatClipStartAt = tickCount + state.getPartialTick();
                }
            }
            eatClipShown = clip;
            eatClipRunning = clip != null;
            return eatBlend.handle(state.getController(), clip, FLOURISH, tickCount,
                    canBlendOut(), () -> baseClip(state));
        }));

        // Reading, and all a reader does in the library. Like
        // eating it is registered after the sleep controller, so a seated
        // reader keeps its legs over the chair and only the arms and head change.
        // Every move of a reader (LibraryMoves) starts afresh, into it with its own blend; the pages keep time with the hands.
        controllers.add(new com.alex.test.animation.PhaseKeepingController<NpcEntity>(this, "read_controller", BLEND, NO_DRIVE, state -> {
            seeLibraryMove();
            RawAnimation clip = readClip();
            if (clip != null) {
                stopCarryStep();
                if (renderedLibraryMove != libraryMoveNumber) {
                    renderedLibraryMove = libraryMoveNumber;
                    carryStep.reset();
                    double late = lateInLibraryMove(tickCount - libraryMoveSeenTick + state.getPartialTick());
                    state.getController().forceAnimationReset();
                    if (state.getController() instanceof com.alex.test.animation.PhaseKeepingController<?> keep) keep.startLate(late);
                    libraryMoveStart = tickCount + state.getPartialTick() - late;
                }
            }
            libraryHeldBody = clip != null && getAnimation() != VillagerAnimationState.LIB_CARRY && !isChairSeated();
            return readBlend.handle(state.getController(), clip, clip != null ? libraryBlend : BLEND, tickCount,
                    canBlendOut(), () -> baseClip(state));
        }).ledBy(this::carryStepTicks)
                .setAnimationSpeedHandler(npc -> npc.readBlend.blendingOut() || npc.libraryMove == null ? 1.0 : npc.workClipSpeed()));

        // Conversation gestures: the older seated variants only key the head and arms, so
        // the chair controller keeps ownership of the hips, thighs, and shins.
        // A talk's seated clips (TalkClips, _sit) key the whole body, legs and seat too.
        // A Tradesman's preview plays here as in a real talk, at the preview's speed.
        // A talk's moves (TalkClips) start afresh with every new number of TALK_STYLE, which also says how fast and how big.
        controllers.add(new FastController<NpcEntity>(this, "gesture_controller", FLOURISH, state -> {
            RawAnimation clip = gestureClip();
            if (talkClipRestarting()) state.getController().forceAnimationReset();
            if (getAnimation().isTalk()) renderedTalkStyle = this.entityData.get(TALK_STYLE);
            // The stretch beside the bed (BED_UP, BED_UP_LOW) is all there on the frame the body stands up: the step
            // from the bed to the tile is a cut (tools/bed/CONTRACT.md, 6); with a blend in the limbs would ease up
            // from the pose they lay in.
            // Getting ready for bed and a moment at home ease in from the stand over their own ticks, which whoever
            // times them waits out (VillagerAnimationState.bedStandingBlend).
            VillagerAnimationState gesture = getAnimation();
            // The yawn on the walk to bed (bed plan round 7) keys torso, head and arms only: the walk track keeps the
            // legs. The same clip again (a second yawn, the next evening's): this track let go of it without easing
            // out, so GeckoLib would hold its last picture; from its first. And its end while the walk goes on: let go
            // with no easing out, on the step where the walk's own arms are nearest (YawnWalk.HAND_BACK_PHASE). Eased
            // out, the blend and the walk's reload after it hold the legs still for most of a second.
            boolean yawning = com.alex.test.animation.BedClips.isYawn(clip);
            if (yawning && yawn.takeAnew()) state.getController().forceAnimationReset();
            if (yawning && yawn.takeDrop()) {
                handBack.begin(tickCount + state.getPartialTick());
                return gestureBlend.drop();
            }
            // Walking in the rain, an arm over the head: as the yawn, over the walk and let go of on its step.
            boolean rainWalk = clip != null && clip == rainWalkClip();
            if (rainWalk && this.rainWalk.takeAnew()) state.getController().forceAnimationReset();
            if (rainWalk && this.rainWalk.takeDrop()) {
                handBack.begin(tickCount + state.getPartialTick());
                return gestureBlend.drop();
            }
            // A greeting in passing: the same.
            boolean passes = clip != null && !passing.idle() && clip == passingClip();
            if (passes && passing.takeAnew()) state.getController().forceAnimationReset();
            // In the rain the arm that was over the head goes back there instead: the next clip, blended into.
            if (passes && passing.takeDrop() && this.rainWalk.clip() == null) {
                handBack.begin(tickCount + state.getPartialTick());
                return gestureBlend.drop();
            }
            // The same short move once more: from its first picture.
            if (shortMoveAnew) {
                shortMoveAnew = false;
                if (shortMove != null) state.getController().forceAnimationReset();
            }
            int blendIn = gesture.isBedUp() ? 0
                    : gesture.isBedStandingMove() ? VillagerAnimationState.bedStandingBlend(gesture)
                    : yawning ? com.alex.test.village.brain.YawnWalk.BLEND
                    : rainWalk ? com.alex.test.animation.RainWalk.BLEND
                    : passes ? com.alex.test.animation.PassingMove.BLEND : FLOURISH;
            // Getting ready for bed again: the last time ended in the hop into the bed, where this track let go of
            // the clip without easing out (nothing eases on a body in a bed). If nothing else has played here since
            // (woken by the bell, not by its morning stretch), GeckoLib takes the same clip for still running and
            // would hold its last picture, the top of the hop, for the whole move. From its first picture.
            if (bedReadyRestart) {
                bedReadyRestart = false;
                if (clip != null && (gesture.isBedReady() || gesture.isBedOn() || gesture.isBedsideMove())) state.getController().forceAnimationReset();
            }
            return gestureBlend.handle(state.getController(), clip, blendIn, tickCount,
                    canBlendOut(), () -> baseClip(state));
        }).sizedBy((npc, clip) -> npc.getAnimation().isTalk() && com.alex.test.animation.TalkClips.isTalk(clip)
                ? com.alex.test.village.social.TalkManner.size(npc.entityData.get(TALK_STYLE))
                : clip.startsWith("notice_") ? npc.greetSize : 1.0)
                .setAnimationSpeedHandler(npc -> npc.getAnimation().isTrade() && npc.isProfessionAnimationPreview()
                        ? (double) npc.entityData.get(WORK_ANIMATION_SPEED) : npc.talkClip() != null
                        ? com.alex.test.village.social.TalkManner.speed(npc.entityData.get(TALK_STYLE))
                        : npc.shortMove != null || !npc.passing.idle() ? npc.greetPace : 1.0));

        // Crafting: CRAFT_TABLE at a crafting table, CRAFTING for other work in place,
        // WASH at a cauldron (played once; each wash restarts it on a new sequence).
        // The Cartographer's clips restart on every new sequence too and are never paced (its timetable is
        // built on their lengths). The cook's clips restart as well, and only they are paced: at the
        // synced speed (fitted to the batch), slower while sad, as the batch's ticks are.
        controllers.add(new FastController<NpcEntity>(this, "crafting_controller", BLEND, state -> {
            RawAnimation clip = craftClip();
            if (clip == ANIM_WASH) {
                int sequence = this.entityData.get(WORK_ANIMATION_SEQUENCE);
                if (sequence != renderedWashSequence) {
                    state.getController().forceAnimationReset();
                    renderedWashSequence = sequence;
                }
            } else if (clip != null && (getAnimation().isCookWork() || getAnimation().isCartoWork())) {
                int sequence = this.entityData.get(WORK_ANIMATION_SEQUENCE);
                if (sequence != renderedCookSequence) {
                    state.getController().forceAnimationReset();
                    renderedCookSequence = sequence;
                    if (getAnimation().isCookProps()) propMoveStart = tickCount + state.getPartialTick();
                }
            }
            return craftBlend.handle(state.getController(), clip, BLEND, tickCount,
                    canBlendOut(), () -> baseClip(state));
        }).setAnimationSpeedHandler(npc -> npc.getAnimation().isCookWork() ? npc.workClipSpeed() : 1.0));

        // Nose-wiggle: triggered from tick() every 45–90 seconds.
        controllers.add(new FastController<>(this, "idle_controller", FLOURISH,
                state -> PlayState.STOP)
                .triggerableAnim("nose wiggle", ANIM_NOSE_WIGGLE));

        // A nod: triggered by nod(). Its own controller, after the gestures,
        // so the head dip shows over whatever the body is doing.
        controllers.add(new FastController<>(this, "nod_controller", 0,
                state -> PlayState.STOP)
                .triggerableAnim("nod", ANIM_NOD));

        // Mocap preview (/villager mocap ...). Registered last so it wins on every
        // bone it touches -- it drives all ten, so nothing else shows through.
        controllers.add(new FastController<>(this, "mocap_controller", BLEND, state -> {
            int clip = getMocapClip();
            if (clip <= 0 || clip >= MOCAP_CLIPS.length)
                return PlayState.STOP;

            if (clip != renderedMocapClip) {
                renderedMocapClip = clip;
                state.getController().forceAnimationReset();
            }
            state.getController().setAnimation(MOCAP_ANIMATIONS[clip]);
            return PlayState.CONTINUE;
        }));

        // Only the scale channel is keyed here, so gestures and the nose wiggle
        // can still rotate the selected nose. Skins without extra nose artwork
        // keep nose_1 through the model's texture-support query.
        controllers.add(new FastController<>(this, "nose_variant_controller", 0, state -> {
            state.getController().setAnimation(ANIM_NOSE_VARIANTS);
            return PlayState.CONTINUE;
        }));

        // A command preview also paces crafting, gestures and reading, whose normal
        // controllers do not use the work-speed multiplier. Last so it owns the pose.
        controllers.add(new FastController<NpcEntity>(this, "profession_preview_controller", BLEND, state -> {
            // The lumberjack's preview is his own show, on the work track as at a real tree.
            // So is a guard's or captain's: every move on the tracks of a real fight. And the druid's own moves, and the
            // Builder's, which follow straight on: this track's longer blend cut off their ends.
            if (!isProfessionAnimationPreview() || isMinerAtRock() || farmShowKind() != null || playsLumberShow() || getProfession().isGuardLike()
                    || getAnimation().isDruidWork() || getAnimation().isTrade() || getAnimation().isBuilderWork()
                    || getAnimation().isTeacherWork() || getAnimation().isEnchanterWork() || isInCare(getAnimation()) || getAnimation().isSculptMove() || getAnimation().isRelicBrush()
                    || getAnimation() == VillagerAnimationState.READ) return PlayState.STOP;
            var clips = ProfessionAnimationPreview.clips(getProfession());
            var clip = clips.stream().filter(c -> c.state() == getAnimation()).findFirst().orElse(clips.getFirst());
            int sequence = entityData.get(WORK_ANIMATION_SEQUENCE);
            if (sequence != renderedProfessionPreviewSequence) {
                state.getController().forceAnimationReset();
                renderedProfessionPreviewSequence = sequence;
            }
            state.getController().setAnimation(clip.animation());
            return PlayState.CONTINUE;
        }).setAnimationSpeedHandler(npc -> (double) npc.entityData.get(WORK_ANIMATION_SPEED) * npc.getAnimation().clipPace()));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return animatableCache; }

    /**
     * Whether this villager renders on the {@code base_villager} rig rather than the
     * original {@code dynamic_villagers} mesh.
     *
     * <p>The two rigs have different bone hierarchies and their own animation files, so
     * mesh, texture, animations and the animation names requested above all have to agree.
     *
     * <p>Now true for everyone. It was LUMBERJACK-only while the lumberjack was the
     * only skin painted for the new UV layout; the rest were relaid onto it by
     * a skin remap script. The old mesh and its clips were deleted 10-22 and
     * {@code VillagerGeoModel} always loads the base rig; the held-item and shield code
     * still asks this method, and its old-rig branches are dead.
     */
    public boolean usesBaseVillagerRig() {
        return true;
    }

    // -------------------------------------------------------------------------
    // Synced animation state (used by chop_controller)
    // -------------------------------------------------------------------------

    /**
     * Mocap preview clips, driven by {@code /villager mocap <clip>}. Index 0 means
     * "off"; the names are keys in both rigs' animation files. These are retargeted
     * Rokoko and Mixamo takes, and they animate the whole rig.
     */
    public static final String[] MOCAP_CLIPS = {
            "off",
            "mixamo_idle", "mixamo_walk", "mixamo_run", "mixamo_drunk_walk",
            "mixamo_sit", "mixamo_think", "mixamo_shrug", "mixamo_talk",
            "mixamo_cheer", "mixamo_slash", "mixamo_block", "mixamo_attack_down",
            "rok_chop", "rok_till",
            "rok_dance", "eat", "situp", "nose wiggle",
            "sitdown", "salute",
            "sleep_sitting_down", "sleep_lying_down",
            "mixamo_sad_walk", "mixamo_sad_idle",
            "mixamo_magic_cast",
            "mixamo_run_sword", "mixamo_injured_run", "mixamo_jog",
            "mixamo_mage_bolt", "mixamo_mage_nova", "mixamo_mage_chain",
            "mixamo_mage_ward", "mixamo_mage_starfall",
            "mixamo_enchant_weave", "mixamo_enchant_ponder", "mixamo_enchant_finish",
            "mixamo_enchant_seize", "mixamo_enchant_trance", "mixamo_enchant_release",
            // outside animator's draft (tools/standing-preview), preview only
            "stand_from_chair",
            // outside animator's clips (tools/flyguys, flyguys_animations file), preview only;
            // /villager flyguys puts them out with a chair, farmland and a lane
            "flyguys_walk", "flyguys_stand_from_chair", "flyguys_seed", "flyguys_walk_legs",
            // the yawn on the walk to bed: the one bed move that is no animation state, so /villager npc_anim cannot play it
            "bed_yawn_walk",
            // the moves everybody shares (tools/everyday), which villagers pick themselves (StandStyle)
            "stand_easy", "stand_hip", "stand_rocker", "stand_think", "stand_tap", "stand_neck", "stand_peer",
            "stand_tired", "stand_leg", "stand_hips", "stand_back", "stand_belt", "stand_swing", "stand_sky",
            "stand_breath", "stand_cold", "stand_bow_scan", "stand_bow_string", "stand_sad",
            "stand_sad_toe", "stand_sad_face", "stand_kid_bounce", "stand_kid_twist", "stand_kid_balance",
            "moment_scratch", "moment_stretch", "moment_shade", "moment_sky", "moment_dust", "moment_pebble",
            "moment_fly", "moment_behind", "admire_nod", "admire_back",
            // noticing the player, rain and thunder, after a raid or a death (ShortMove, StandStyle)
            "notice_nod", "notice_heart", "notice_small", "notice_big", "notice_brow", "notice_bow", "notice_wide", "notice_clap",
            "notice_twice", "notice_far", "notice_startled", "notice_size", "notice_tool", "notice_back", "notice_tired", "notice_sad",
            "notice_away", "notice_kid_jump", "notice_kid_shy", "notice_kid_point",
            "rain_shoulders", "rain_palm", "rain_visor", "rain_shake", "rain_kid", "thunder_flinch",
            "won_arms", "won_kneel", "mourn_bow",
    };

    /**
     * One looping {@link RawAnimation} per preview clip, derived from the names above
     * rather than written out beside them. Index-aligned arrays drift: the hand-written
     * tool table once stopped at {@code mixamo_box_walk}, and every clip added after it
     * previewed with an empty hand and nothing said so.
     */
    private static final RawAnimation[] MOCAP_ANIMATIONS = previewAnimations();

    private static RawAnimation[] previewAnimations() {
        RawAnimation[] out = new RawAnimation[MOCAP_CLIPS.length];
        for (int i = 1; i < MOCAP_CLIPS.length; i++)
            out[i] = RawAnimation.begin().thenLoop(MOCAP_CLIPS[i]);
        return out;
    }

    /**
     * What a preview clip should be holding, by clip name. Absent means
     * empty-handed, as the mage's clips are: it casts bare-handed.
     */
    private static final java.util.Map<String, net.minecraft.world.item.Item> MOCAP_TOOLS =
            java.util.Map.ofEntries(
                    java.util.Map.entry("mixamo_slash", net.minecraft.world.item.Items.IRON_SWORD),
                    java.util.Map.entry("mixamo_block", net.minecraft.world.item.Items.IRON_SWORD),
                    java.util.Map.entry("mixamo_attack_down", net.minecraft.world.item.Items.IRON_SWORD),
                    java.util.Map.entry("mixamo_run_sword", net.minecraft.world.item.Items.IRON_SWORD),
                    java.util.Map.entry("rok_chop", net.minecraft.world.item.Items.IRON_AXE),
                    java.util.Map.entry("rok_till", net.minecraft.world.item.Items.IRON_HOE),
                    java.util.Map.entry("eat", net.minecraft.world.item.Items.BREAD),
                    java.util.Map.entry("flyguys_seed", net.minecraft.world.item.Items.WHEAT_SEEDS));

    /** The tool a preview clip should be holding, or {@link ItemStack#EMPTY}. */
    public static ItemStack mocapTool(int clip) {
        if (clip <= 0 || clip >= MOCAP_CLIPS.length)
            return ItemStack.EMPTY;
        net.minecraft.world.item.Item item = MOCAP_TOOLS.get(MOCAP_CLIPS[clip]);
        return item == null ? ItemStack.EMPTY : new ItemStack(item);
    }

    /** Whether this preview villager stays put instead of following its root motion. */
    private boolean mocapHoldInPlace;

    public void setMocapHoldInPlace(boolean hold) { this.mocapHoldInPlace = hold; }

    /** Index into {@link #MOCAP_CLIPS} of the clip this NPC is previewing, 0 for none. */
    private static final EntityDataAccessor<Integer> MOCAP_CLIP =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);

    /** Client-side: which clip the controller last started, so a change restarts it. */
    private int renderedMocapClip = 0;
    /** Ticks since the current mocap clip started, for its root motion. */
    private int mocapTick = 0;

    private static final EntityDataAccessor<Integer> ANIM_STATE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> WORK_ANIMATION_SPEED =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Integer> WORK_ANIMATION_SEQUENCE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> EAT_ANIMATION_SEQUENCE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    /** A {@code /villager npc_anim} preview is on: WALK loops in place instead of needing movement. */
    private static final EntityDataAccessor<Boolean> ANIM_PREVIEW =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    /**
     * An enchanter is writing a book at its table. Clients hear the enchanting
     * loop from it, and the trance up close keys off it too.
     */
    private static final EntityDataAccessor<Boolean> ENCHANTING =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    /**
     * The corners of the library room the enchanter writes in (both ZERO when
     * unknown). Clients play its sounds louder for a player inside that room.
     */
    private static final EntityDataAccessor<BlockPos> ENCHANTING_ROOM_MIN =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<BlockPos> ENCHANTING_ROOM_MAX =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BLOCK_POS);
    /** The book is nearly done: no trance starts any more. */
    private static final EntityDataAccessor<Boolean> ENCHANT_ENDING =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    /**
     * What a druid is dancing on ({@link DruidCast} ordinal). Clients hear
     * that job's hum from it; a tree's and a crop's go off a moment before
     * the tree or ripe crop, when the finish sound takes over. Not saved.
     */
    private static final EntityDataAccessor<Byte> DRUID_CAST =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BYTE);
    /** Hurrying ({@link HurryGait} ordinal): the walk controller plays that loop while this villager moves. */
    private static final EntityDataAccessor<Byte> HURRY_GAIT =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BYTE);
    /** Walking at road pace ({@link com.alex.test.village.RoadPace}): the walk plays that much faster. */
    private static final EntityDataAccessor<Boolean> ROAD_PACE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    /** Out in the world on a trip ({@link com.alex.test.village.cartography.VillageTrips}): this body waits unseen. */
    private static final EntityDataAccessor<Boolean> ON_TRIP =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    /**
     * Debug view ({@code /villager clericcast_raw}): drawn as plain rigid boxes,
     * without BentLimb welding and bending the limbs, so a clip's raw pose shows.
     */
    private static final EntityDataAccessor<Boolean> RAW_LIMBS =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    /**
     * What the villager is doing ("work", "sleep"), kept apart from its name. Only
     * drawn for a player who has turned on {@code /villagerstatus} (VillagerLabels).
     */
    private static final EntityDataAccessor<String> WORK_STATUS =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.STRING);
    /** How the talk move showing now is made, and a new number for every one that starts (village/social/TalkManner). */
    private static final EntityDataAccessor<Integer> TALK_STYLE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    /** He watches two others talk: his head is drawn turned to them ({@link #watchTalk}, client TalkGaze). */
    private static final EntityDataAccessor<Boolean> WATCHES_TALK =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    /** {@link #setCalled}. */
    private static final EntityDataAccessor<Byte> CALLED_BY_TOLLER =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BYTE);
    /** At leisure he looks at something: his head is drawn turned to it ({@link #showLook}, client TalkGaze). */
    private static final EntityDataAccessor<Boolean> SHOWS_LOOK =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    /** Wellbeing at or below WellbeingSystem.SAD_THRESHOLD: sad walk, and slower walking (SAD_WALK_PACE) and work (SAD_WORK_PACE). */
    private static final EntityDataAccessor<Boolean> SAD =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> PROFESSION_ANIMATION_PREVIEW =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    /** A guard or captain has its shield raised: the block pose plays and the shield is drawn. */
    private static final EntityDataAccessor<Boolean> SHIELD_RAISED =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    /** The raised shield is drill practice: the block clip plays at its own speed, not a fight's. */
    private static final EntityDataAccessor<Boolean> SHIELD_PRACTICE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    /** The raised shield is the high cover (arrows, a creeper about to blow), not the close guard. */
    private static final EntityDataAccessor<Boolean> SHIELD_HIGH =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    /** A guard or captain who may block has a shield in the pack: drawn lowered on the left arm while the sword is out. */
    private static final EntityDataAccessor<Boolean> SHIELD_ON_ARM =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    /** A guard has a live enemy within a few blocks: keep the ready pose between swings while it stands still. */
    private static final EntityDataAccessor<Boolean> COMBAT_READY =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Integer> PROFESSION_DATA =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LUMBERJACK_SKIN =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    /** Farmer skin index, 0 to {@link FarmerSkinSequence#SKIN_COUNT} - 1; -1 for non-farmers. */
    private static final EntityDataAccessor<Integer> FARMER_SKIN =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    /** Bard skin index, 0 to {@link BardSkinSequence#SKIN_COUNT} - 1; -1 for non-bards. */
    private static final EntityDataAccessor<Integer> BARD_SKIN =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    /** Miner skin index, 0 to {@link MinerSkinSequence#SKIN_COUNT} - 1; -1 for non-miners. */
    private static final EntityDataAccessor<Integer> MINER_SKIN =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    /** Which of the thirteen newcomers (village/letters) moved in as this villager, by ordinal; -1 for everybody else. */
    private static final EntityDataAccessor<Integer> CAME_AS =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    /**
     * The {@link DirtLevel} stage, 0 to 4. The dirt number itself stays on the
     * server; only a stage change reaches clients.
     */
    private static final EntityDataAccessor<Byte> DIRT_STAGE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BYTE);

    /** Server-side dirt, 0 to {@link DirtLevel#MAX}; saved as "Dirt". */
    private float dirt;
    /** How farming dirties this villager, and the day's count by source. */
    private final FarmerDirt farmerDirt = new FarmerDirt();

    /**
     * The thought/speech icon floating over this villager's head, packed into
     * one synced int: bits 0-6 hold {@link ThoughtIcon#networkId()} (0 = none),
     * bit 7 is the bubble style, and bits 8-14 are a sequence counter.
     *
     * <p>The counter exists so that showing the same icon twice in a row is two
     * distinct events on the client: a conversation can legitimately answer
     * "laughter" with "laughter", and without it the second one would be an
     * unchanged field and never re-trigger the pop-in.
     */
    private static final EntityDataAccessor<Integer> BUBBLE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);

    /**
     * An item drawn in the bubble instead of its icon (a villager showing off
     * what it made, a merchant pricing it); empty for an ordinary bubble.
     */
    private static final EntityDataAccessor<ItemStack> BUBBLE_ITEM =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.ITEM_STACK);

    /**
     * The thing the cook's clips show (the fuel, the raw food, the dish): drawn only
     * (client CookProps), never put in its hands or pack. Empty for none; not saved.
     */
    private static final EntityDataAccessor<ItemStack> COOK_PROP =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.ITEM_STACK);

    /** R8 tavern dice: the number this throw shows (1-6, 0 for none) + 8 x the seat at the table. Not saved. */
    private static final EntityDataAccessor<Integer> TAVERN_DIE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);

    /**
     * The block the Builder has in hand or is putting in place, and the cell it goes in: drawn only (client BuilderProps),
     * never in his hands or pack. Empty for none; not saved.
     */
    private static final EntityDataAccessor<Optional<BlockState>> BUILD_LOAD =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.OPTIONAL_BLOCK_STATE);
    private static final EntityDataAccessor<Optional<BlockPos>> BUILD_CELL =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    /**
     * The yawn on the walk to bed (bed plan round 7): the game time it began (village/brain/YawnWalk.stamp), 0 for none
     * or cut short. Not an animation state: the state stays the walk's. One number per yawn; every game counts its
     * ticks by itself ({@link #tickYawn}), and one that first hears of it late shows nothing.
     */
    private static final EntityDataAccessor<Integer> YAWN_AT =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    /** Getting up from a chair: to which side and how (animation/ChairWay.code), 0 for not. Off the seat already; not saved. */
    private static final EntityDataAccessor<Byte> CHAIR_RISE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BYTE);
    /** Whom it greets, from the first look at them to the last: the entity's number plus one, 0 for nobody. Not saved. */
    private static final EntityDataAccessor<Integer> GREETED =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    /** What it is busy with on its chair ({@link com.alex.test.animation.SeatWork}): its place plus one, 0 for nothing. */
    private static final EntityDataAccessor<Byte> SEAT_WORK =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BYTE);
    /** The short move it has begun and when, in one number (animation/ShortMove.stamp); 0 for none. Not saved. */
    private static final EntityDataAccessor<Integer> SHORT_MOVE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    /** How it walks: a place in {@link com.alex.test.animation.WalkStyle}. Not saved. */
    private static final EntityDataAccessor<Byte> WALK_STYLE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BYTE);
    /** Knocked down in a fight ({@link com.alex.test.village.villagers.cleric.behavior.KnockedDown}): the seconds left, -1 while it gets up, 0 on its feet. */
    private static final EntityDataAccessor<Integer> DOWN_SECONDS =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);
    /** While it lies there: whose stamp a golden apple needs to get it up, so that the player's card does not promise too much. */
    private static final EntityDataAccessor<Optional<UUID>> DOWN_VILLAGE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.OPTIONAL_UUID);

    /** The iron golem that has it in its arms, by its number in this world; 0 for none. Drawn there (client {@code GolemBearer}). Not saved. */
    private static final EntityDataAccessor<Integer> BORNE_BY =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);

    /** Stable identity linking this puppet to its logical {@link com.alex.test.village.VillagerModel}. */
    private UUID npcId = UUID.randomUUID();

    /** Server-side countdown until a timed animation returns to IDLE. */
    private int animationTimer = 0;

    /** Guard and captain shield state; server-side only, see {@link ShieldStance}. */
    private final ShieldStance shieldStance = new ShieldStance();

    /**
     * {@code /villager npc_anim}: a state held against every other
     * {@link #setAnimation} call (the brain's walk, idle and chat states would
     * replace it the next tick) until {@link #previewUntil}. Not saved.
     */
    @Nullable private VillagerAnimationState previewAnimation;
    /** Game time the preview clip starts; IDLE until then, so a repeat of the same clip restarts. */
    private long previewStartAt;
    private long previewUntil;
    /** A short IDLE before the preview clip: clients see the state change and start it from frame 0. */
    private static final int PREVIEW_RESTART_TICKS = 3;
    /** showoff_bass.ogg is 10.0 s: started again on the tick it ends, so it loops without a gap. */
    private static final int BASS_PREVIEW_MUSIC_TICKS = 200;
    /** Every showoff_violin*.ogg is 6.875 s. */
    private static final int VIOLIN_PREVIEW_MUSIC_TICKS = 138;
    /** The band song's drum part is exactly 48.0 s (TavernBand.SONG_TICKS). */
    private static final int BONGOS_PREVIEW_MUSIC_TICKS = 960;
    /** The violin preview's play-throughs, in order: the first piece once, the rest twice each. */
    private static final List<net.neoforged.neoforge.registries.DeferredHolder<net.minecraft.sounds.SoundEvent,
            net.minecraft.sounds.SoundEvent>> VIOLIN_PREVIEW_ORDER = List.of(
            com.alex.test.ModSounds.BARD_SHOWOFF_VIOLIN,
            com.alex.test.ModSounds.BARD_SHOWOFF_VIOLIN_2, com.alex.test.ModSounds.BARD_SHOWOFF_VIOLIN_2,
            com.alex.test.ModSounds.BARD_SHOWOFF_VIOLIN_1, com.alex.test.ModSounds.BARD_SHOWOFF_VIOLIN_1,
            com.alex.test.ModSounds.BARD_SHOWOFF_VIOLIN_3, com.alex.test.ModSounds.BARD_SHOWOFF_VIOLIN_3,
            com.alex.test.ModSounds.BARD_SHOWOFF_VIOLIN_4, com.alex.test.ModSounds.BARD_SHOWOFF_VIOLIN_4);
    /** Which play-through of the violin preview's pieces is next. */
    private int previewMusicStep;

    /** Last eat sequence observed by this client-side entity instance. */
    private int renderedEatAnimationSequence = -1;
    /** Client: the tick the eat controller last started its clip, and whether it is still playing. */
    private int eatClipStartTick;
    private boolean eatClipRunning;
    /** Restarts a farmer's next work bout even when it uses the same clip. */
    private int renderedWorkAnimationSequence = -1;
    /** Client: the throw sequence cast_controller last started, so each throw restarts the clip. */
    /** Client: the wash sequence crafting_controller last started, so each wash plays from frame zero. */
    private int renderedWashSequence = -1;
    /** Client: the same for the cook's clips, so each piece of a batch plays from frame zero. */
    private int renderedCookSequence = -1;
    /** Client: when the cook's, butcher's or rancher's move on screen began, to the fraction of a tick, as its track counts it ({@link #propMoveTicks}). */
    private double propMoveStart;
    /** Client: the TALK_STYLE gesture_controller last started a talk move for. */
    private int renderedTalkStyle = -1;
    // ---- Blending between clips (AnimationBlend, OverlayBlend), client side ----

    /** One per controller that plays over the standing and walking loop; see OverlayBlend. */
    private final OverlayBlend workBlend = new OverlayBlend(AnimationBlend.Group.WORK);
    private final OverlayBlend eatBlend = new OverlayBlend(AnimationBlend.Group.HANDS);
    private final OverlayBlend readBlend = new OverlayBlend(AnimationBlend.Group.HANDS);
    private final OverlayBlend gestureBlend = new OverlayBlend(AnimationBlend.Group.GESTURES);
    private final OverlayBlend craftBlend = new OverlayBlend(AnimationBlend.Group.HANDS);

    /** The walk controller is sitting something out; why, for how it comes back. */
    private boolean walkStopped;
    private boolean walkStoppedForBed;
    private boolean walkReloadForOverlay;
    /** The client tick the walk controller was given no blend in for getting out of bed ({@link #resumeWalk}); MIN_VALUE: not. */
    private int walkUnblendedTick = Integer.MIN_VALUE;
    /** The same for the sleep controller's chair sit and sitting states. */
    private boolean sleepStopped;
    private boolean sleepReloadForOverlay;

    private PlayState stopWalk(boolean forBed) {
        walkStopped = true;
        walkStoppedForBed = forBed;
        playingHurry = HurryGait.NONE;
        playingPacedWalk = false;
        playingWalk = false;
        return PlayState.STOP;
    }

    /**
     * The walk controller coming back after sitting something out reloads its
     * clip, so GeckoLib blends it in from the pose on screen instead of picking
     * the loop up where it left off. Always after an overlay's blend out (that
     * handoff needs it); otherwise when {@link AnimationBlend.Group#RESUME} is
     * on. Never out of bed: the body stands up at once, as before.
     */
    private void resumeWalk(AnimationController<NpcEntity> controller) {
        if (walkUnblendedTick != Integer.MIN_VALUE && tickCount != walkUnblendedTick) {
            // The tick after the stand-up below: the usual blend again for whatever this track plays next.
            if (walkController != null) walkController.blendIn(BLEND);
            walkUnblendedTick = Integer.MIN_VALUE;
        }
        if (!walkStopped) return;
        boolean reload = walkReloadForOverlay
                || (AnimationBlend.enabled(AnimationBlend.Group.RESUME) && !walkStoppedForBed);
        if (reload) controller.forceAnimationReset();
        // Out of bed, whatever got it up (the stretch beside it, the bell, a hit, its bed broken, a meal): the
        // standing loop is there at once. The body is upright from this very frame, so a loop easing in from the
        // bones of the lying body folds it flat over the bed: seen on film 12-24, a guard called out by the bell.
        if (walkStoppedForBed && walkController != null) {
            walkController.blendIn(0);
            walkUnblendedTick = tickCount;
        }
        walkStopped = false;
        walkStoppedForBed = false;
        walkReloadForOverlay = false;
    }

    /** Whether last frame's work clip keyed the legs (the standing or dancing violin, the bass). */
    private boolean workClipHeldLegs;

    /**
     * A work clip that keys the legs swapped for one that does not (a bard setting
     * off mid-tune: violin standing or dancing to the violin walk, which keys only
     * arms, head and bow). GeckoLib blends only the bones the new clip keys, so the
     * legs dropped onto the walk underneath in one frame. Reloading the walk makes
     * it blend in from the pose on screen instead. A clip that simply ends is
     * {@link OverlayBlend}'s, as before.
     */
    private void reloadWalkWhenLegsHandedBack(software.bernie.geckolib.animation.AnimationState<NpcEntity> state) {
        RawAnimation clip = workClip(state);
        boolean holdsLegs = clip != null && clipKeysLegs(clip);
        if (workClipHeldLegs && !holdsLegs && clip != null) state.getController().forceAnimationReset();
        workClipHeldLegs = holdsLegs;
    }

    private static final java.util.Map<String, Boolean> CLIP_KEYS_LEGS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Whether {@code clip}'s first stage keys a leg bone; read once per clip from the baked file. */
    private boolean clipKeysLegs(RawAnimation clip) {
        if (clip.getAnimationStages().isEmpty()) return false;
        String name = clip.getAnimationStages().get(0).animationName();
        String file = clipFile(name);
        String key = file + "#" + name;
        Boolean known = CLIP_KEYS_LEGS.get(key);
        if (known != null) return known;
        var cache = software.bernie.geckolib.cache.GeckoLibCache.getBakedAnimations();
        var anims = cache == null ? null
                : cache.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID, file));
        var anim = anims == null ? null : anims.getAnimation(name);
        // An add-on's clip: in the files it added, looked in after TownTopia's as the model does.
        if (anim == null && cache != null) {
            for (net.minecraft.resources.ResourceLocation added : com.alex.test.api.VillagerAnimations.files()) {
                var more = cache.get(added);
                anim = more == null ? null : more.getAnimation(name);
                if (anim != null) break;
            }
        }
        // Not loaded yet: ask again next frame rather than remember a wrong answer.
        if (anim == null) return false;
        boolean legs = false;
        for (var bone : anim.boneAnimations()) {
            if (bone.boneName().endsWith("_leg")) { legs = true; break; }
        }
        CLIP_KEYS_LEGS.put(key, legs);
        return legs;
    }

    /** The sleep controller's version of {@link #resumeWalk}. */
    private void resumeSleep(AnimationController<NpcEntity> controller, boolean mayReload) {
        if (!sleepStopped) return;
        boolean reload = sleepReloadForOverlay
                || (mayReload && AnimationBlend.enabled(AnimationBlend.Group.RESUME));
        if (reload) controller.forceAnimationReset();
        sleepStopped = false;
        sleepReloadForOverlay = false;
    }

    /**
     * The sleep controller for somebody asleep in a bed: the loop of the way it lies
     * ({@link com.alex.test.animation.BedClips}; the one old loop for every way while the game lacks the new ones).
     * Getting into bed stays as it was: the body is laid flat at once, and limbs easing in on a body that has already
     * turned look wrong, so a loop that starts there has no blend in and {@link #resumeSleep} does not reload for it.
     * Turning over, one loop straight after another, blends softly over
     * {@link com.alex.test.animation.BedClips#TURN_TICKS}, eased in and out: at an even pace the body starts and
     * stops its roll dead.
     */
    private PlayState playBedLoop(AnimationController<NpcEntity> controller, RawAnimation loop) {
        RawAnimation playing = controller.getCurrentRawAnimation();
        boolean turningOver = !sleepStopped && com.alex.test.animation.BedClips.isLoop(playing);
        // Stirred, and asleep again (a player slept through the dawn just then): eased back, never a jump.
        boolean settlingBack = !sleepStopped && com.alex.test.animation.BedClips.isMove(playing);
        // Hopped into bed, or lain back down after a fright: that move ends flat on the back as a sleeper lies, and
        // tonight's way to lie follows it as any turn-over does (bed plan round 6; tools/bed/CONTRACT.md, 7).
        boolean turnsFromMove = settlingBack && com.alex.test.animation.BedClips.endsLying(playing);
        boolean reloads = sleepStopped && sleepReloadForOverlay;
        resumeSleep(controller, false);
        // Only where the loop starts: GeckoLib reads the length again on every frame of the blend.
        if (reloads || loop != playing && !loop.equals(playing)) {
            if (turningOver || turnsFromMove) {
                sleepBlendIn(controller, com.alex.test.animation.BedClips.TURN_TICKS,
                        software.bernie.geckolib.animation.EasingType.EASE_IN_OUT_SINE);
            } else {
                sleepBlendIn(controller, settlingBack ? com.alex.test.animation.BedClips.WAKE_BLEND_TICKS : 0);
            }
        }
        controller.setAnimation(loop);
        return PlayState.CONTINUE;
    }

    /** The blend in of the sleep controller's next clip ({@link PhasedLoopController#blendIn}); {@code SETTLE} for all but a bed and the new floor clips. */
    private static void sleepBlendIn(AnimationController<NpcEntity> controller, int ticks) {
        sleepBlendIn(controller, ticks, null);
    }

    /** As above, at the pace of {@code easing}; null: an even pace. */
    private static void sleepBlendIn(AnimationController<NpcEntity> controller, int ticks,
                                     @Nullable software.bernie.geckolib.animation.EasingType easing) {
        if (controller instanceof PhasedLoopController<NpcEntity> phased) phased.blendIn(ticks, easing);
    }

    /**
     * The sleep controller for somebody on a floor with the legs out (SITDOWN, SLEEP_SITTING_DOWN, SITUP) once the
     * game has the three new clips (bed plan round 11; {@link com.alex.test.animation.BedClips#floor}). The sit-down
     * eases in from the stand, and the get-up from sitting asleep, over
     * {@link com.alex.test.animation.BedClips#FLOOR_BLEND_TICKS}: the server waits those ticks and then the clip's
     * (village/brain/BedMoves floorSitdownTicks, floorSitupTicks), so change the two together. The loop follows the
     * sit-down in the pose that one ends in, over {@link com.alex.test.animation.BedClips#FLOOR_JOIN_TICKS}.
     */
    private PlayState playFloorClip(AnimationController<NpcEntity> controller, VillagerAnimationState floor, RawAnimation clip) {
        RawAnimation playing = controller.getCurrentRawAnimation();
        boolean same = clip == playing || clip.equals(playing);
        boolean joins = !sleepStopped && floor == VillagerAnimationState.SLEEP_SITTING_DOWN
                && com.alex.test.animation.BedClips.isFloorSitdown(playing);
        boolean resumes = sleepStopped;
        // This track sat out and comes back to the clip it showed last (sat down by the camp fire twice in one
        // evening): from its first picture again, not held on its last.
        if (resumes && same) controller.forceAnimationReset();
        resumeSleep(controller, true);
        // Only where the clip starts: GeckoLib reads the length again on every frame of the blend.
        if (resumes || !same) {
            sleepBlendIn(controller, joins ? com.alex.test.animation.BedClips.FLOOR_JOIN_TICKS
                    : com.alex.test.animation.BedClips.FLOOR_BLEND_TICKS);
        }
        controller.setAnimation(clip);
        return PlayState.CONTINUE;
    }

    /**
     * The sleep controller for somebody sitting awake by a campfire (CAMP_SITDOWN, CAMP_SIT, CAMP_SITUP) once the
     * game has its three clips ({@link com.alex.test.animation.BedClips#camp}); the same way {@link #playFloorClip}
     * plays the floor sleep. The sit-down eases in from the stand, and the get-up from the loop (the server ends the
     * seat with a round of it, BedMoves.campSeatTicks, but for bedtime), over {@link com.alex.test.animation.BedClips#CAMP_BLEND_TICKS}: the server waits those ticks and
     * then the clip's (village/brain/BedMoves campSitdownTicks, campSitupTicks), so change the two together. The loop
     * follows the sit-down in the pose that one ends in, over {@link com.alex.test.animation.BedClips#CAMP_JOIN_TICKS}.
     */
    private PlayState playCampClip(AnimationController<NpcEntity> controller, VillagerAnimationState seat, RawAnimation clip) {
        RawAnimation playing = controller.getCurrentRawAnimation();
        boolean same = clip == playing || clip.equals(playing);
        boolean joins = !sleepStopped && seat == VillagerAnimationState.CAMP_SIT
                && com.alex.test.animation.BedClips.isCampSitdown(playing);
        boolean resumes = sleepStopped;
        // This track sat out and comes back to the clip it showed last (a second seat by the fire in one evening):
        // from its first picture again, not held on its last.
        if (resumes && same) controller.forceAnimationReset();
        resumeSleep(controller, true);
        // Only where the clip starts: GeckoLib reads the length again on every frame of the blend.
        if (resumes || !same) {
            sleepBlendIn(controller, joins ? com.alex.test.animation.BedClips.CAMP_JOIN_TICKS
                    : com.alex.test.animation.BedClips.CAMP_BLEND_TICKS);
        }
        controller.setAnimation(clip);
        return PlayState.CONTINUE;
    }

    /** Client: the move played lying in a bed that the sleep track began last. */
    private VillagerAnimationState patientMove = VillagerAnimationState.IDLE;

    /**
     * The sleep controller for somebody waking up, still lying in its bed (the BED_WAKE states, bed plan round 4):
     * the wake move once, held on its last picture until the server stands the body beside the bed. Out of the
     * sleeping loop it eases in over {@link com.alex.test.animation.BedClips#WAKE_BLEND_TICKS} (the server waits
     * those ticks too); from a stopped track it is there at once, as a loop is. A game without the clip keeps the
     * loop the villager slept in (on its back if this track shows none), so it just lies a little longer.
     */
    /*
     * The other moves played lying in a bed (VillagerAnimationState.isBedLyingMove) come through here as well.
     * Hopped into bed (BED_IN, round 6): the body lay down this very frame, out of the top of a hop, so the move is
     * all there at once from a stopped track, as a loop is; nothing eases in on a body that has just turned flat.
     * Startled upright out of sleep (BED_JOLT, round 10): out of the loop over com.alex.test.animation.BedClips
     * .JOLT_BLEND_TICKS, faster than a wake move (the server waits those ticks too).
     * Lying back down after it (BED_LIE_BACK): the two meet in a pose they share, so over
     * com.alex.test.animation.BedClips.JOIN_TICKS. A game without the clip of one of those: the loop it lay in, on
     * its back if this track shows none, exactly as a waking villager.
     */
    private PlayState playBedWake(AnimationController<NpcEntity> controller, VillagerAnimationState wake) {
        RawAnimation playing = controller.getCurrentRawAnimation();
        boolean fromLoop = !sleepStopped && com.alex.test.animation.BedClips.isLoop(playing);
        boolean fromMove = !sleepStopped && com.alex.test.animation.BedClips.isMove(playing);
        RawAnimation move = wake == VillagerAnimationState.BED_LIE_BACK ? com.alex.test.animation.BedClips.lieBack(bedDrops)
                : com.alex.test.animation.BedClips.move(wake);
        if (move == null) {
            RawAnimation loop = fromLoop ? playing
                    : com.alex.test.animation.BedClips.loop(VillagerAnimationState.SLEEP_LYING_DOWN);
            return loop == null ? PlayState.STOP : playBedLoop(controller, loop);
        }
        boolean same = move == playing || move.equals(playing);
        // This track sat out (the body stood) and comes back to the move it showed last: from its first picture
        // again, not held on its last (hopped into bed twice with only a fright between).
        boolean reloads = sleepStopped && (sleepReloadForOverlay || same);
        if (sleepStopped && same) controller.forceAnimationReset();
        resumeSleep(controller, false);
        // Only where the move starts: GeckoLib reads the length again on every frame of the blend.
        if (reloads || !same) {
            sleepBlendIn(controller, wake == VillagerAnimationState.BED_IN ? com.alex.test.animation.BedClips.IN_BLEND_TICKS
                    : fromLoop && wake == VillagerAnimationState.BED_JOLT ? com.alex.test.animation.BedClips.JOLT_BLEND_TICKS
                    : fromLoop ? com.alex.test.animation.BedClips.WAKE_BLEND_TICKS
                    // Awake in a sick bed: the cleric's own rule, which the server times by.
                    : fromMove && wake.isPatientInBed() ? com.alex.test.village.villagers.cleric.ClericMoves.blend(patientMove, wake)
                    : fromMove ? com.alex.test.animation.BedClips.JOIN_TICKS : 0);
            patientMove = wake;
        }
        controller.setAnimation(move);
        return PlayState.CONTINUE;
    }

    /**
     * Client: the state is one played lying in a bed and the body lies there. Asleep always counts, as before. A
     * waking villager that something stood up (a hit; Minecraft does that at once) stands a tick before its state
     * follows: its wake move must not show on the standing body, and the standing loop must. The same for every
     * other move played lying in a bed.
     */
    private boolean liesInBedFor(VillagerAnimationState anim) {
        return anim.isBedSleep() || anim.isBedLyingMove() && isSleeping();
    }

    /**
     * Client: the villager has just hopped into its bed (BED_IN, bed plan round 6), the mirror of
     * {@link #landBesideBed}. The server laid it down in that tick; Minecraft puts a sleeper on its pillow block the
     * moment its sleeping place arrives, but a glide toward a place sent earlier may still be running, and the tick
     * before is still the tile it stood on, so the lying body would be drawn sliding in from there for a tick. The
     * hop is a cut (tools/bed/CONTRACT.md, 6): it lies where it sleeps at once, the tick before as well.
     */
    private void landInBed() {
        BlockPos bed = getSleepingPos().orElse(null);
        if (bed == null) return;
        // Where LivingEntity.setPosToBed puts a sleeper.
        setPos(bed.getX() + 0.5, bed.getY() + 0.6875, bed.getZ() + 0.5);
        lerpSteps = 0;
        setOldPosAndRot();
        yBodyRotO = yBodyRot;
        yHeadRotO = yHeadRot;
        lerpHeadSteps = 0;
    }

    /** Client: the tick (tickCount) this villager was first ticked getting ready for bed; MIN_VALUE: it is not. */
    private int bedReadySince = Integer.MIN_VALUE;
    /** Client: the way it faced the bed when its turn to the hop began, and the way the bed's foot end points; NaN: no turn yet, or no bed found. */
    private float bedReadyToBed = Float.NaN, bedReadyToFoot = Float.NaN;
    /** Client: it looked for the bed in front of it for this ready move already. */
    private boolean bedReadyLooked;
    /**
     * Client: the drawn body of a villager getting ready for bed (BED_READY, BED_READY_TIRED). The server turns it to
     * face the bed at once and, over the last ticks of the move, round to the way the bed's foot end points
     * (village/brain/BedMoves.readyYaw), so that the hop is a jump with a twist. A facing reaches a client only as
     * a glide that runs several ticks behind, and Minecraft's own rule turns a standing body after its head with
     * half a second's wait: the body would be drawn part way round when the cut into the bed comes. So this client
     * draws the turn by its own clock, counted from the tick it saw the move begin, with the same rule the server
     * uses, toward the bed it finds in front of the villager. No bed found there: it follows the server's facing as
     * fast as a worker turns to its work.
     */
    private void drawBedReadyTurn() {
        // One tick ahead of the server (BedMoves.READY_LEAD): turned all the way before the lying body arrives.
        com.alex.test.village.brain.BedMoves.Ready ready = getAnimation() == VillagerAnimationState.BED_READY_TIRED
                ? com.alex.test.village.brain.BedMoves.Ready.TIRED : com.alex.test.village.brain.BedMoves.Ready.NORMAL;
        int left = bedReadySince == Integer.MIN_VALUE ? Integer.MAX_VALUE
                : com.alex.test.village.brain.BedMoves.readyTicksLeftSeen(ready, tickCount - bedReadySince);
        if (left < com.alex.test.village.brain.BedMoves.READY_TURN && !bedReadyLooked) {
            bedReadyLooked = true;
            // The server faces it straight at the bed, one of the four ways; what arrived here may be a glide's
            // in-between value.
            Direction ahead = Direction.fromYRot(getYRot());
            bedReadyToBed = ahead.toYRot();
            BlockPos front = blockPosition().relative(ahead);
            for (BlockPos at : new BlockPos[]{front, front.below(), front.above()}) {
                BlockState there = level().getBlockState(at);
                if (there.getBlock() instanceof net.minecraft.world.level.block.BedBlock
                        && there.hasProperty(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)) {
                    // A bed's facing points from its foot to its head.
                    bedReadyToFoot = there.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING)
                            .getOpposite().toYRot();
                    break;
                }
            }
        }
        if (left >= com.alex.test.village.brain.BedMoves.READY_TURN || Float.isNaN(bedReadyToFoot)) {
            setYBodyRot(Mth.approachDegrees(yBodyRot, getYRot(), 25.0F));
            return;
        }
        setYBodyRot(com.alex.test.village.brain.BedMoves.readyYaw(bedReadyToBed, bedReadyToFoot, Math.max(left, 0)));
    }

    /** Client: a getting-ready state has just arrived and its clip has not been started for it yet (gesture_controller). */
    private boolean bedReadyRestart;

    /** Client: a state arrived. Getting ready for bed starts its clock; anything else ends it. */
    private void seeBedReady() {
        boolean ready = getAnimation().isBedReady();
        // A state arrives before this tick's own count goes up: the tick it is first drawn in is tick 0 of the move.
        bedReadySince = ready ? tickCount + 1 : Integer.MIN_VALUE;
        // Into the bed over its edge as well: cut short in the middle, the same clip would go on from there another night.
        // A piece of armor the same: cut short by the alarm, it may be the first thing to play here again.
        bedReadyRestart = ready || getAnimation().isBedOn() || getAnimation().isBedsideMove();
        armorMoveSince = tickCount + 1;
        bedReadyToBed = bedReadyToFoot = Float.NaN;
        bedReadyLooked = false;
    }

    // The yawn on the walk to bed (bed plan round 7; when and how: village/brain/YawnWalk)

    /**
     * Server: a yawn over the walk begins now. Only torso, head and arms yawn (the clip keys nothing else), on the
     * gesture track over whatever the legs do; the animation state is not touched. Sent once, as one number.
     */
    public void startYawn() {
        if (level().isClientSide) return;
        this.entityData.set(YAWN_AT, com.alex.test.village.brain.YawnWalk.stamp(level().getGameTime()));
    }

    /** Server: a yawn that may still show is cut short (it runs, climbs, swims, has reached its bed). None: nothing sent. */
    public void endYawn() {
        if (level().isClientSide || this.entityData.get(YAWN_AT) == 0) return;
        this.entityData.set(YAWN_AT, 0);
    }

    /** Client: this villager's yawn as this game shows it. */
    private final com.alex.test.village.brain.YawnWalk.Shown yawn = new com.alex.test.village.brain.YawnWalk.Shown();

    /** Client, every tick: nearly always nothing is on and nothing is new, and nothing more is read. */
    private void tickYawn() {
        int stamp = this.entityData.get(YAWN_AT);
        if (yawn.idle(stamp)) return;
        yawn.tick(stamp, level().getGameTime(), walkPhase(), yawnCanShow());
    }

    /**
     * Client: a yawn can be drawn on this body: it is up and about with nothing else on its upper body (the state is
     * the walk's and the stand's), and this game has the clip. Where it cannot, the yawn is over and does not come back.
     */
    private boolean yawnCanShow() {
        return getAnimation() == VillagerAnimationState.IDLE && !isSleeping() && !isChairSeated() && !isInWaterOrBubble()
                && !climbState.holds() // both hands are on a ladder
                && registeredAnimation() == null // an add-on's own move is playing
                && com.alex.test.animation.BedClips.yawn() != null;
    }

    /** Client: the yawn shows now: its clip is on the gesture track, and the tool in its hand is not drawn. */
    public boolean yawnShows() {
        return yawn.plays() && yawnCanShow();
    }

    /**
     * Client: the villager has just got out of bed into the stretch beside it (BED_UP, BED_UP_LOW). The server stood
     * it beside the bed in that same tick, turned the way the bed's foot end points, and the new place reached this
     * client just before the new state. Minecraft would now glide the body there over a few ticks, upright from the
     * pillow, turning it as it goes; the stretch is made for a body that stands on its tile, turned that way, from
     * its first picture (tools/bed/CONTRACT.md, 6: the hop is a cut). So the glide is finished at once: place,
     * facing, the tick before as well, and no step left over for the walk to see.
     */
    private void landBesideBed() {
        landOutOfBed();
    }

    /** Client: this body lay in a bed when its data last changed ({@link #seeOutOfBed}). */
    private boolean seenInBed;
    /** Client: the tick it was last seen getting up from there. */
    private int leftBedAt = Integer.MIN_VALUE;
    /** Client: carries what is drawn between the bed and the tile beside it. */
    private final com.alex.test.animation.BedCarry bedCarry = new com.alex.test.animation.BedCarry();

    /** Client: the way it gets over the edge of its bed this time, picked once as the state arrives; null: no such state. */
    @Nullable private com.alex.test.village.brain.BedWays.Way bedWay;
    /** Client: it is lying back after it dropped into bed (BedWays.Way.DROPS), so it falls back. Not after a fright. */
    private boolean bedDrops;
    /** Client: how it woke, and how it got ready for bed, as last seen here; null: not seen. */
    @Nullable private com.alex.test.village.brain.BedMoves.Wake bedWoke;
    @Nullable private com.alex.test.village.brain.BedMoves.Ready bedReadied;

    /** Client: a state arrived: what the next move over the edge is picked by. */
    private void seeBedWay() {
        VillagerAnimationState now = getAnimation();
        if (now.isBedReady()) bedReadied = now == VillagerAnimationState.BED_READY_TIRED
                ? com.alex.test.village.brain.BedMoves.Ready.TIRED : com.alex.test.village.brain.BedMoves.Ready.NORMAL;
        for (var wake : com.alex.test.village.brain.BedMoves.Wake.values()) {
            if (now == VillagerAnimationState.bedWake(wake)) bedWoke = wake;
        }
        bedDrops = now == VillagerAnimationState.BED_LIE_BACK && bedWay == com.alex.test.village.brain.BedWays.Way.DROPS;
        bedWay = null;
        if (now.bedEdge() != null) bedWay();
    }

    /** Client: which way it gets over the edge of its bed ({@link com.alex.test.village.brain.BedWays}), for the state it is in. */
    private com.alex.test.village.brain.BedWays.Way bedWay() {
        if (bedWay != null) return bedWay;
        VillagerAnimationState now = getAnimation();
        boolean child = getProfession() == Profession.CHILD;
        boolean low = now.isBedOnLow() || now == VillagerAnimationState.BED_OFF_LOW_L || now == VillagerAnimationState.BED_OFF_LOW_R;
        long time = level().getDayTime();
        var way = now.isBedOn() ? com.alex.test.village.brain.BedWays.in(getUUID(), time, child, low, bedReadied)
                : com.alex.test.village.brain.BedWays.out(getUUID(), time, child, low, bedWoke);
        // Just come into view: its state may have arrived before its job, and it is no child yet. Asked again as it is drawn.
        if (tickCount > 0) bedWay = way;
        return way;
    }

    /** Client: how far from its place this villager is drawn while it gets into or out of its bed. */
    public com.alex.test.animation.BedCarry bedCarry() {
        return bedCarry;
    }

    /**
     * Client: a value arrived. The body that lay in a bed until now stands: whatever got it up, the server moved it
     * off the bed in that tick, and the glide there would be drawn upright from the pillow, through the bed or the
     * wall behind it. Minecraft's sleeping place goes before our state follows, so this asks the place.
     */
    private void seeOutOfBed() {
        boolean lies = isSleeping();
        if (seenInBed && !lies) {
            landOutOfBed();
            leftBedAt = tickCount;
        }
        seenInBed = lies;
        if (lies) bedCarry.lies(this, getSleepingPos().get());
    }

    /** Client: ends the glide the body is in at once: place, facing, the tick before as well. */
    private void landOutOfBed() {
        if (lerpSteps > 0) {
            setPos(lerpX, lerpY, lerpZ);
            setYRot((float) lerpYRot);
            setXRot((float) lerpXRot);
            lerpSteps = 0;
        }
        setOldPosAndRot();
        yBodyRot = yBodyRotO = getYRot();
        yHeadRot = yHeadRotO = getYRot();
        lerpHeadSteps = 0;
    }

    /**
     * chop_controller starts a new field clip this frame (a new work sequence) while the last
     * one still shows: the farmer goes straight on to the next job at the spot or the tile
     * beside it. GeckoLib starts that blend from the saved bone states, which the walk
     * controller has just set to its standing loop this frame (it runs first), so the farmer
     * was drawn standing for a frame (hips 0 instead of 42-60, legs straight) and then sank
     * back. Sitting this one frame out keeps last frame's low pose as the blend's start.
     * The druid's moves, the Builder's, the Teacher's and the cook's follow each other the same way.
     */
    private boolean farmClipRestarting() {
        return workBlend.playing() && (isMinerAtRock() || getAnimation().isFarmWork() || farmShowKind() != null || getAnimation().isDruidWork()
                || getAnimation().isBuilderWork() || getAnimation().isTeacherWork() || isInCare(getAnimation()) || getAnimation().isSculptMove() || getAnimation().isRelicBrush()
                || workClipHeldLegs && getProfession().isGuardLike())
                && this.entityData.get(WORK_ANIMATION_SEQUENCE) != renderedWorkAnimationSequence
                // the cook's moves too, on their own controller
                || craftBlend.playing() && getAnimation().isCookProps()
                && this.entityData.get(WORK_ANIMATION_SEQUENCE) != renderedCookSequence
                || workBlend.playing() && enchanterClipRestarting();
    }

    /** The same for the enchanter's moves, its trance over them included: that changes clips without the server knowing. */
    private boolean enchanterClipRestarting() {
        return getAnimation().isEnchanterWork() && (shownWorkState() != renderedEnchanterClip
                || tranceState() == null && this.entityData.get(WORK_ANIMATION_SEQUENCE) != renderedWorkAnimationSequence);
    }

    /** Whether any overlay is ending or easing out, so the walk controller sits this frame out. */
    private boolean overlaysOwnBase(software.bernie.geckolib.animation.AnimationState<NpcEntity> state) {
        int t = tickCount;
        if (chairClipMovesBody()) return false;
        return workBlend.ownsBase(t, workClip(state) != null)
                || seatedOverlaysOwnBase(state);
    }

    /** The overlays registered after the sleep controller, which a chair sit has to sit out for. */
    private boolean seatedOverlaysOwnBase(software.bernie.geckolib.animation.AnimationState<NpcEntity> state) {
        int t = tickCount;
        if (chairClipMovesBody()) return false;
        return eatBlend.ownsBase(t, eatClip() != null)
                || readBlend.ownsBase(t, readClip() != null)
                || gestureBlend.ownsBase(t, gestureClip() != null)
                || (talkClipRestarting() || readBlend.playing() && readClip() != null && renderedLibraryMove != libraryMoveNumber)
                        && com.alex.test.animation.FastPose.mode() != com.alex.test.animation.FastPose.Mode.FULL
                || craftBlend.ownsBase(t, craftClip() != null);
    }

    /**
     * gesture_controller goes from one talk move straight to the next this frame. Our own posing blends that from the pose
     * this track showed (FastController); GeckoLib's from what the base controllers wrote this frame, so there they sit it out.
     */
    private boolean talkClipRestarting() {
        return getAnimation().isTalk() && gestureBlend.playing() && this.entityData.get(TALK_STYLE) != renderedTalkStyle;
    }

    /**
     * A reader sets off with its book: the move before held the whole body, the walk with the book only holds an arm. The walk
     * sits this one frame out, and so blends in from the pose on screen instead of being there at once.
     */
    private boolean libraryClipLetsGoOfTheLegs() {
        return libraryHeldBody && readBlend.playing() && getAnimation() == VillagerAnimationState.LIB_CARRY;
    }

    /** Easing out makes no sense asleep in bed, where the base pose is not shown. */
    private boolean canBlendOut() {
        return !isSleeping() && !chairClipMovesBody();
    }

    /**
     * Minecraft kicks a hit mob's leg swing up as if it ran, which here reads as walking: he trod on the spot for half a
     * second. The swing stays what it was; thrown back, he still takes the steps he really makes.
     */
    @Override
    public void handleDamageEvent(net.minecraft.world.damagesource.DamageSource source) {
        float swing = walkAnimation.speed();
        super.handleDamageEvent(source);
        walkAnimation.setSpeed(swing);
    }

    /**
     * The clip onto or off a chair carries the body from the tile to the seat, on time with where the game has put it: no
     * gesture that was still on eases out over it, or the way is gone through twice.
     */
    private boolean chairClipMovesBody() {
        return chairRise.clip(tickCount) != null || chairArrival.clip(tickCount) != null;
    }

    /** Client: it is getting onto or off a chair with a shut book under its arm: the clip turns the body, and the book with it (CookProps). */
    public boolean turnsWithItsBook(float partialTick) {
        double now = tickCount + partialTick;
        return getAnimation() == VillagerAnimationState.LIB_CARRY && (chairRise.on(now) || isChairSeated() && chairArrival.on(now));
    }

    /** What an overlay eases out into: the chair sit when seated, otherwise the standing and walking loop. */
    private RawAnimation baseClip(software.bernie.geckolib.animation.AnimationState<NpcEntity> state) {
        return isChairSeated() && !isSleeping() ? chairClip() : baseLoopClip(state);
    }

    /** chop_controller's clip: the work clip for the state, or the guard's stance standing still. */
    @Nullable
    private RawAnimation workClip(software.bernie.geckolib.animation.AnimationState<NpcEntity> state) {
        com.alex.test.api.VillagerAnimations.State added = registeredAnimation();
        if (added != null) {
            guardClips.shieldDown();
            return added.animation();
        }
        VillagerAnimationState trance = tranceState();
        if (trance != null) return ANIM_ENCHANTER.get(trance);
        RawAnimation clip = swingsSword()
                ? guardClips.swing(this.entityData.get(WORK_ANIMATION_SEQUENCE), tickCount,
                        isWalkingForAnimation(state), basePace(VillagerAnimationState.ATTACK))
                : workAnimation(getAnimation());
        // A drill's ready stance gives way to the shield, like standing about does.
        boolean stance = getAnimation() == VillagerAnimationState.GUARD_STANCE || getAnimation() == VillagerAnimationState.GUARD_STAND_OVER;
        boolean shieldUp = (clip == null || stance)
                && !isSleeping() && !isEating() && showsShieldUp();
        if (shieldUp) {
            // Walking behind the shield: its upper half only, so the walk below shows.
            clip = guardClips.shield(isShieldHigh(), isWalkingForAnimation(state),
                    this.entityData.get(WORK_ANIMATION_SEQUENCE), tickCount);
        } else if (stance && isWalkingForAnimation(state)) {
            clip = null;   // off already: it keys the legs
        } else if (clip == null && !isSleeping() && !isEating() && isCombatReady() && !isWalkingForAnimation(state)) {
            // The ready stance keys the legs, so walking to its enemy the walk clip must win.
            clip = getProfession().isGuardLike() ? com.alex.test.animation.GuardClips.READY : ANIM_BLOCK;
        }
        if (!shieldUp) guardClips.shieldDown();
        return clip;
    }

    /** A guard's or captain's blow is on: the clip is one of {@link com.alex.test.animation.GuardSwing}. */
    private boolean swingsSword() {
        return getAnimation() == VillagerAnimationState.ATTACK && getProfession().isGuardLike();
    }

    /** Whether the duty gestures play the guard's own clips, made for a sword in hand; without one, everybody's. */
    private boolean hasSwordMoves() {
        return getProfession().isGuardLike() && getMainHandItem().is(net.minecraft.tags.ItemTags.SWORDS);
    }

    /** Client: a guard looking around at its post keeps the sword in hand; anyone else does it empty handed. */
    public boolean keepsSwordLookingAround() {
        return isLookingAround() && hasSwordMoves();
    }

    /**
     * Client: the track whose clip has the arms now (gestures over work over the walk), if that is one of the guard's own
     * clips; else null. Those key where the sword sits in the fist and the shield on the arm; see {@code client.GuardHold}.
     */
    @Nullable
    public software.bernie.geckolib.animation.AnimationController<?> guardClipTrack() {
        var tracks = animatableCache.getManagerForId(getId()).getAnimationControllers();
        for (String name : GUARD_CLIP_TRACKS) {
            var track = tracks.get(name);
            if (track == null || track.getAnimationState() == AnimationController.State.STOPPED) continue;
            var playing = track.getCurrentAnimation();
            if (playing == null) continue;
            return playing.animation().name().startsWith(com.alex.test.animation.GuardClips.PREFIX) ? track : null;
        }
        return null;
    }

    private static final String[] GUARD_CLIP_TRACKS = {"profession_preview_controller", "mocap_controller",
            "gesture_controller", "chop_controller", "walk_controller"};

    @Nullable
    private RawAnimation eatClip() {
        if (getAnimation() != VillagerAnimationState.EAT) {
            eatStyle = null;
            return null;
        }
        RawAnimation own = usesBaseVillagerRig()
                ? com.alex.test.animation.EverydayClips.eat(shownEatStyle(), isChairSeated()) : null;
        return own != null ? own : ANIM_EAT;
    }

    /** Client: how it eats this serving ({@link com.alex.test.animation.EatStyle}), and the serving that was worked out for. */
    @Nullable private com.alex.test.animation.EatStyle eatStyle;
    private int eatStyleSequence;
    @Nullable private net.minecraft.world.item.Item eatStyleFood;
    /** Client: the clip its meal began with, to begin the count again when the food turns out to be another. */
    @Nullable private RawAnimation eatClipShown;
    /** Client: when the eat clip started (its blend in included), with the part of a tick. */
    private double eatClipStartAt;

    /**
     * Settled once a serving: the food can come a tick after the state, and it is gone from the hand before the clip is.
     * Until it is there, the ordinary way.
     */
    private com.alex.test.animation.EatStyle shownEatStyle() {
        int serving = getEatAnimationSequence();
        ItemStack food = getOffhandItem();
        // While the clip is still blending in, another food in the hand counts: the number of a serving comes before its food.
        if (eatStyle == null || eatStyleSequence != serving
                || !food.isEmpty() && food.getItem() != eatStyleFood && tickCount - eatClipStartTick <= FLOURISH) {
            if (food.isEmpty()) return com.alex.test.animation.EatStyle.BITE;
            eatStyle = eatStyleOf(food);
            eatStyleFood = food.getItem();
            eatStyleSequence = serving;
        }
        return eatStyle;
    }

    /** How this food is eaten, on both sides alike. */
    public static com.alex.test.animation.EatStyle eatStyleOf(ItemStack food) {
        net.minecraft.world.food.FoodProperties properties = com.alex.test.village.tokens.VillageItemOwnership.villagerFood(food, null);
        ItemStack left = properties == null ? ItemStack.EMPTY : properties.usingConvertsTo().orElse(ItemStack.EMPTY);
        com.alex.test.village.stats.FoodCatalog.Tier tier = com.alex.test.village.stats.FoodCatalog.tier(food, properties);
        return com.alex.test.animation.EatStyle.of(
                net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(food.getItem()).getPath(),
                food.getUseAnimation() == net.minecraft.world.item.UseAnim.DRINK || left.is(Items.GLASS_BOTTLE),
                left.is(Items.BOWL),
                tier == com.alex.test.village.stats.FoodCatalog.Tier.SPOILED || tier == com.alex.test.village.stats.FoodCatalog.Tier.RAW_MEAT,
                tier.atLeast(com.alex.test.village.stats.FoodCatalog.Tier.LUXURY));
    }

    /** Client: the clip it eats with, by name, or null while it is not one of the everyday ones. */
    @Nullable
    public String everydayEatClip() {
        RawAnimation clip = eatClip();
        return clip == null || clip == ANIM_EAT ? null : clip.getAnimationStages().get(0).animationName();
    }

    /** Client: ticks into the eat clip itself, after its blend in; below 0 before. */
    public float eatClipTick(float partialTick) {
        return eatClipRunning ? (float) (tickCount + partialTick - eatClipStartAt - FLOURISH) : -1f;
    }

    /** Client: the food as it looks now: an empty bowl or bottle after the last swallow. */
    public ItemStack eatenFoodNow(float partialTick) {
        com.alex.test.animation.EatStyle style = shownEatStyle();
        int[] bites = style.bites();
        if (style.drinks && eatClipTick(partialTick) > bites[bites.length - 1] + 2)
            return style == com.alex.test.animation.EatStyle.BOWL ? EMPTY_BOWL : EMPTY_BOTTLE;
        return getOffhandItem();
    }

    private static final ItemStack EMPTY_BOWL = new ItemStack(Items.BOWL), EMPTY_BOTTLE = new ItemStack(Items.GLASS_BOTTLE);

    @Nullable
    private RawAnimation readClip() {
        return com.alex.test.animation.LibraryClips.clip(getAnimation(), isLibrarySeated());
    }

    @Nullable
    private RawAnimation craftClip() {
        VillagerAnimationState anim = getAnimation();
        if (anim.isCookWork()) return ANIM_COOK.get(anim);
        if (anim.isCartoWork()) return ANIM_CARTO.get(anim);
        return switch (anim) {
            case CRAFTING -> ANIM_CRAFTING;
            case CRAFT_TABLE -> ANIM_CRAFT_TABLE;
            case WASH -> ANIM_WASH;
            default -> null;
        };
    }

    /** Conversation and drill gestures; the seated variants key only the head and arms, but a talk's (_sit) the whole body. */
    @Nullable
    private RawAnimation gestureClip() {
        boolean seated = isChairSeated();
        if (getAnimation().isTrade()) return seated ? null : tradeClip();
        RawAnimation talk = talkClip();
        if (talk != null) return talk;
        VillagerAnimationState shown = getAnimation();
        // A talk move the file has no clip for: the gesture talks had before.
        return switch (shown.isTalk() ? com.alex.test.animation.TalkClips.before(shown) : shown) {
            // Out of bed: the stretch beside it. A game without the clip (null): it just stands.
            case BED_UP, BED_UP_LOW -> com.alex.test.animation.BedClips.move(shown);
            case BED_OFF_L, BED_OFF_R, BED_OFF_F, BED_OFF_LOW_L, BED_OFF_LOW_R ->
                    com.alex.test.animation.BedClips.move(shown, bedWay());
            // Beside the bed before getting in, in over its edge, and the moments at home in the evening: the same, standing.
            case BED_READY, BED_READY_TIRED, HOME_WARM, HOME_WINDOW, HOME_TUCK_IN ->
                    seated ? null : com.alex.test.animation.BedClips.move(shown);
            case BED_ON_L, BED_ON_R, BED_ON_F, BED_ON_LOW_L, BED_ON_LOW_R ->
                    seated ? null : com.alex.test.animation.BedClips.move(shown, bedWay());
            // A guard's armor off beside its bed, or on again.
            case ARMOR_OFF_HEAD, ARMOR_OFF_CHEST, ARMOR_OFF_LEGS, ARMOR_OFF_FEET, ARMOR_ON_HEAD, ARMOR_ON_CHEST, ARMOR_ON_LEGS, ARMOR_ON_FEET ->
                    seated ? null : com.alex.test.animation.BedClips.armor(shown, com.alex.test.village.brain.ArmorDressing.otherWay(
                            getUUID(), level().getDayTime(), shown.armorPiece(), shown.takesArmorOff()));
            // Its shield and sword leaned against the wall, or taken up.
            case GEAR_DOWN_WALL, GEAR_DOWN_FAR, GEAR_DOWN_FLOOR, GEAR_UP_WALL, GEAR_UP_FAR, GEAR_UP_FLOOR ->
                    seated ? null : com.alex.test.animation.BedClips.armor(shown, com.alex.test.village.brain.BedsideGear.otherWay(
                            getUUID(), level().getDayTime(), shown.gearKind(), shown.putsGearDown()));
            // Looking at a building; a game without the clips just stands and looks, as before.
            case ADMIRE_NOD, ADMIRE_BACK -> seated || !usesBaseVillagerRig() ? null
                    : com.alex.test.animation.EverydayClips.once(shown == VillagerAnimationState.ADMIRE_NOD
                    ? com.alex.test.animation.EverydayClips.ADMIRE_NOD : com.alex.test.animation.EverydayClips.ADMIRE_BACK);
            case WAVE -> seated ? ANIM_CHAIR_CHEER : ANIM_CHEER;
            case SALUTE -> hasSwordMoves() ? com.alex.test.animation.GuardClips.SALUTE : ANIM_SALUTE;
            case POWER_UP -> !hasSwordMoves() ? ANIM_POWER_UP : showsShieldOnArm()
                    ? com.alex.test.animation.GuardClips.CRY : com.alex.test.animation.GuardClips.CRY_BARE;
            case KICK -> hasSwordMoves() ? com.alex.test.animation.GuardClips.KICK : ANIM_KICK;
            case LOOK_AROUND -> hasSwordMoves() ? com.alex.test.animation.GuardClips.LOOK : ANIM_LOOK_AROUND;
            case THINK -> seated ? ANIM_CHAIR_THINK : ANIM_THINK;
            case ARM_ON_HIP -> seated ? ANIM_CHAIR_ARM_ON_HIP : ANIM_ARM_ON_HIP;
            case SHRUG -> seated ? ANIM_CHAIR_SHRUG : ANIM_SHRUG;
            case TAVERN_SIP -> seated ? ANIM_TAVERN_SIP : ANIM_TAVERN_SIP_STAND;
            case TAVERN_LOOK -> seated ? ANIM_TAVERN_LOOK : ANIM_TAVERN_LOOK_STAND;
            case TAVERN_LAUGH -> seated ? ANIM_TAVERN_LAUGH : ANIM_TAVERN_LAUGH_STAND;
            case TAVERN_STORY -> seated ? ANIM_TAVERN_STORY : ANIM_TAVERN_STORY_STAND;
            case TAVERN_YAWN -> seated ? ANIM_TAVERN_YAWN : ANIM_TAVERN_YAWN_STAND;
            // chair clips (they key the legs and slide the body on the seat): nothing on foot
            case TAVERN_LEAN_BACK -> seated ? ANIM_TAVERN_LEAN_BACK : null;
            case TAVERN_LEAN_BACK_END -> seated ? ANIM_TAVERN_LEAN_BACK_END : null;
            case TAVERN_CHIN -> seated ? ANIM_TAVERN_CHIN : null;
            case TAVERN_CHIN_END -> seated ? ANIM_TAVERN_CHIN_END : null;
            case TAVERN_DOZE -> seated ? ANIM_TAVERN_DOZE : null;
            // cheers: the seated three on a chair only, the standing clink on foot only
            case TAVERN_CHEERS_LEFT -> seated ? ANIM_TAVERN_CHEERS_LEFT : null;
            case TAVERN_CHEERS_RIGHT -> seated ? ANIM_TAVERN_CHEERS_RIGHT : null;
            case TAVERN_CHEERS_ACROSS -> seated ? ANIM_TAVERN_CHEERS_ACROSS : null;
            case TAVERN_CHEERS_STAND -> seated ? null : ANIM_TAVERN_CHEERS_STAND;
            case TAVERN_TOAST -> seated ? ANIM_TAVERN_TOAST : ANIM_TAVERN_TOAST_STAND;
            case TAVERN_CLAP -> seated ? ANIM_TAVERN_CLAP : ANIM_TAVERN_CLAP_STAND;
            case TAVERN_COUNTER_LEAN -> seated ? null : ANIM_TAVERN_COUNTER_LEAN;
            case TAVERN_COUNTER_LEAN_END -> seated ? null : ANIM_TAVERN_COUNTER_LEAN_END;
            case TAVERN_RAISE -> seated ? ANIM_TAVERN_RAISE : ANIM_TAVERN_RAISE_STAND;
            case TAVERN_WRESTLE -> seated ? ANIM_TAVERN_WRESTLE[wrestleSide()] : null;
            case TAVERN_WRESTLE_WIN -> seated ? ANIM_TAVERN_WRESTLE_WIN : null;
            case TAVERN_WRESTLE_LOSE -> seated ? ANIM_TAVERN_WRESTLE_LOSE : null;
            case TAVERN_DICE_IN -> seated ? ANIM_TAVERN_DICE_IN[diceSeat() & 1] : null;
            case TAVERN_DICE_WATCH -> seated ? ANIM_TAVERN_DICE_WATCH[diceSeat() & 1] : null;
            case TAVERN_DICE_THROW -> seated ? ANIM_TAVERN_DICE_THROW : null;
            case TAVERN_DICE_WIN -> seated ? ANIM_TAVERN_DICE_WIN : null;
            case TAVERN_DICE_GROAN -> seated ? ANIM_TAVERN_DICE_GROAN : null;
            // No gesture of its own: on the walk to its bed, the yawn over the walk (null in a game without the clip).
            default -> yawnShows() ? com.alex.test.animation.BedClips.yawn() : shortMove != null ? shortClip()
                    : !passing.idle() ? passingClip() : rainWalkClip();
        };
    }

    /** Client: walking in the rain. */
    private final com.alex.test.animation.RainWalk rainWalk = new com.alex.test.animation.RainWalk();

    @Nullable
    private RawAnimation rainWalkClip() {
        String clip = rainWalk.clip();
        return clip == null ? null : com.alex.test.animation.EverydayClips.loop(clip);
    }

    /** Client: when it ducks from the lightning that has just struck, or -1. */
    private int thunderAt = -1;

    /** Client: lightning struck near by. */
    public void startleAtThunder() {
        if (shortMove == null && random.nextInt(4) != 0) thunderAt = tickCount + 2 + random.nextInt(9);
    }

    /** Client: a short move this game sees to by itself, where one could show now. */
    public void playShortHere(com.alex.test.animation.ShortMove move) {
        if (shortMove != null || !shortMoveCanShow() || tickCount - lastStepTick < 5
                || !move.fits(isChairSeated(), !getMainHandItem().isEmpty(), showsShieldOnArm())) return;
        shortMove = move;
        shortMoveSince = tickCount;
        shortMoveAnew = true;
        greetPace = greetSize = 1f;
        greetsRight = false;
        shortMoveLasts = com.alex.test.animation.ShortMove.BLEND + move.ticks;
    }

    private boolean shortMoveCanShow() {
        VillagerAnimationState does = getAnimation();
        return (does == VillagerAnimationState.IDLE || does == VillagerAnimationState.WALK || does == VillagerAnimationState.CHAIR_SIT)
                && usesBaseVillagerRig() && !isSleeping() && !isInWaterOrBubble() && !isCombatReady() && !isPreviewingAnimation()
                && registeredAnimation() == null // an add-on's own move is playing
                && !chairArrival.on(tickCount) && !chairRise.on(tickCount);
    }

    /** Client: the short move it makes now ({@link com.alex.test.animation.ShortMove}), and since which tick. */
    @Nullable private com.alex.test.animation.ShortMove shortMove;
    private int shortMoveSeen, shortMoveSince, shortMoveLasts;
    private boolean shortMoveAnew;
    /** Client: how this one is made: how fast, how far, and with the right hand or to the right side. */
    private float greetPace = 1f, greetSize = 1f;
    private boolean greetsRight;

    @Nullable
    public com.alex.test.animation.ShortMove shortMove() {
        return shortMove;
    }

    @Nullable
    private RawAnimation shortClip() {
        return shortMove == null ? null : com.alex.test.animation.EverydayClips.once(shortMove.clip(isChairSeated(), greetsRight));
    }

    /** Client, every tick: a new number begins a move, its time or anything else that wants the body ends it. */
    private void tickShortMove() {
        if (thunderAt >= 0 && tickCount >= thunderAt) {
            thunderAt = -1;
            playShortHere(com.alex.test.animation.ShortMove.THUNDER);
        }
        int stamp = this.entityData.get(SHORT_MOVE);
        if (stamp == shortMoveSeen && shortMove == null) return;
        boolean can = shortMoveCanShow();
        if (stamp != shortMoveSeen) {
            shortMoveSeen = stamp;
            shortMove = can ? com.alex.test.animation.ShortMove.begins(stamp, level().getGameTime(), tickCount) : null;
            if (shortMove != null && shortMove.where == com.alex.test.animation.ShortMove.Where.WALKING) {
                com.alex.test.animation.ShortMove inPassing = shortMove;
                shortMove = null;       // first: a short move under way keeps everything off the walk (rainWalkCanShow)
                beginPassing(inPassing, stamp);
            } else if (shortMove != null) {
                madeAs(shortMove, stamp);
                shortMoveLasts = shortMove.lasts(stamp, com.alex.test.animation.ShortMove.BLEND);
            }
            shortMoveSince = tickCount;
            shortMoveAnew = shortMove != null;
            return;
        }
        // Not longer than its clip, whose last picture is the stand's; and not on while it has begun to walk.
        if (!can || tickCount - shortMoveSince >= shortMoveLasts
                || com.alex.test.animation.ShortMove.walksOff(tickCount - shortMoveSince, tickCount - lastStepTick)) shortMove = null;
    }

    /** Client: the clip of the talk move he makes, standing or on his chair; null: none, or the file lacks it. */
    @Nullable
    private RawAnimation talkClip() {
        return getAnimation().isTalk() ? com.alex.test.animation.TalkClips.clip(getAnimation(), isChairSeated()) : null;
    }

    /** Client: a talk move shows on him: no shield on the arm. */
    public boolean makesTalkMove() { return talkClip() != null; }

    /** Client: glad of a raid won or mourning, a guard's shield is put away as in a talk: both arms have something to do. */
    public boolean putsShieldAway() {
        return shortMove != null && shortMove.hands == com.alex.test.animation.ShortMove.Hands.NO_SHIELD;
    }

    /** Client: a talk move shows, so his tool or sword is not drawn; a thing he holds up for the other to see always is. */
    public boolean emptyHandsForTalk() { return makesTalkMove() && !isDisplayOnly(getMainHandItem()); }

    /**
     * Server: starts a move of a talk, made his way. It ends by itself (IDLE, or the chair's sit) shortly after the clip is
     * over; listening ends when nobody calls {@link #keepListening} any more, so a talk that is lost leaves nothing behind.
     */
    public void playTalk(com.alex.test.village.social.TalkMoves.Move move, com.alex.test.village.social.TalkManner manner) {
        if (level().isClientSide || isPreviewingAnimation()) return;
        this.entityData.set(TALK_STYLE, manner.next(this.entityData.get(TALK_STYLE)));
        setAnimation(move.state());
        animationTimer = move.kind() == com.alex.test.village.social.TalkMoves.Kind.LISTEN ? LISTEN_LEASE_TICKS
                : move.lasts(manner.pace().speed) + 2;
        talkMoveBegan = level().getGameTime();
        talkMoveEnds = talkMoveBegan + move.lasts(manner.pace().speed);
    }

    /** Server: a real wave, one hand, as in a talk: hello, or good-bye. Ends by itself ({@link #isWaving}). */
    public void waveTo(boolean goodBye) {
        playTalk(goodBye ? com.alex.test.village.social.TalkMoves.Move.TALK_BYE : com.alex.test.village.social.TalkMoves.Move.TALK_HELLO,
                new com.alex.test.village.social.TalkManner(false, com.alex.test.village.social.TalkManner.Pace.NORMAL, true));
    }

    public boolean isWaving() {
        return getAnimation() == VillagerAnimationState.TALK_HELLO || getAnimation() == VillagerAnimationState.TALK_BYE;
    }

    /** Server: from when to when his last talk move is his ({@link #playTalk}), and when his last own line began. */
    private long talkMoveBegan, talkMoveEnds, talkLineBegan;

    /** Server: a line of his own begins. */
    public void talkLineBegins() { talkLineBegan = level().getGameTime(); }

    /** Server: when his next talk move can begin, or when the one he has just begun did (TalkPart). */
    public long nextTalkMoveAt() {
        return com.alex.test.village.social.TalkPart.nextMoveAt(com.alex.test.village.social.TalkMoves.of(getAnimation()),
                talkMoveBegan, talkMoveEnds, talkLineBegan, level().getGameTime());
    }

    private static final int LISTEN_LEASE_TICKS = 30;

    /** Server: he goes on listening. */
    public void keepListening() {
        if (getAnimation() == VillagerAnimationState.LISTEN_A || getAnimation() == VillagerAnimationState.LISTEN_B)
            animationTimer = LISTEN_LEASE_TICKS;
    }

    /** Client: how far his head is turned to the one he listens to, on top of the clip (TalkGaze), now and the tick before. */
    public float gazeYaw, gazeYawBefore, gazePitch, gazePitchBefore;
    private static final int WATCH_LEASE_TICKS = 5;
    private long watchesTalkUntil;

    /** Server, every tick he watches two others talk: his head shows where his look control turns it. Ends by itself. */
    public void watchTalk() {
        watchesTalkUntil = level().getGameTime() + WATCH_LEASE_TICKS;
        this.entityData.set(WATCHES_TALK, true);
    }

    private void expireWatching() {
        if (watchesTalkUntil == 0 || watchesTalkUntil > level().getGameTime()) return;
        watchesTalkUntil = 0;
        this.entityData.set(WATCHES_TALK, false);
    }

    /** {@link #setCalled}: free; called by the Toller; called, and a player is shaking it awake. */
    public static final byte NOT_CALLED = 0, CALLED = 1, CALLED_HELD = 2;

    /** Server: the Toller has called it, which is seen in its eyes and over its head (client CalledLook). Not saved. */
    public void setCalled(byte how) {
        if (called() != how) this.entityData.set(CALLED_BY_TOLLER, how);
    }

    public byte called() {
        return this.entityData.get(CALLED_BY_TOLLER);
    }

    /** The Toller's Hush holds it until this game time. Never saved, and told anew every tick while it lasts, so it cannot stay on anybody. */
    private long hushedUntil;

    public void hushFor(int ticks) {
        hushedUntil = level().getGameTime() + ticks;
    }

    /** It stands still in the Toller's Hush, without a will of its own. */
    public boolean isHushed() {
        return hushedUntil > level().getGameTime();
    }

    /** How the Toller's curse shows on it: not at all; cursed; cursed and on its way back; cured once, for good. */
    public static final byte CURSE_NONE = 0, CURSE_ON = 1, CURSE_GOING = 2, CURSE_CURED = 3;
    private static final EntityDataAccessor<Byte> CURSE_STATE = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BYTE);
    /** Server only, saved with the body: wherever the body is, the curse is. */
    private com.alex.test.village.raid.toller.CurseRules.State curse = new com.alex.test.village.raid.toller.CurseRules.State();

    public byte curseShown() {
        return this.entityData.get(CURSE_STATE);
    }

    public boolean isCursed() {
        byte shown = curseShown();
        return shown == CURSE_ON || shown == CURSE_GOING;
    }

    public com.alex.test.village.raid.toller.CurseRules.State curse() {
        return curse;
    }

    /**
     * Which pieces of its armor are off for the night, one bit a piece (village/brain/ArmorDressing). Drawing only: the
     * pieces stay in their slots and protect as ever. Not saved: whoever lies in its bed after a reload is told again.
     */
    private static final EntityDataAccessor<Byte> ARMOR_OFF = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.BYTE);

    public int armorOff() {
        return this.entityData.get(ARMOR_OFF);
    }

    /** Server: these pieces are off from now on, all others on. Without a sound. */
    public void setArmorOff(int pieces) {
        if (!level().isClientSide && pieces != armorOff()) this.entityData.set(ARMOR_OFF, (byte) pieces);
    }

    private static EquipmentSlot slotOf(com.alex.test.village.brain.ArmorDressing.Piece piece) {
        return switch (piece) {
            case HEAD -> EquipmentSlot.HEAD;
            case CHEST -> EquipmentSlot.CHEST;
            case LEGS -> EquipmentSlot.LEGS;
            case FEET -> EquipmentSlot.FEET;
        };
    }

    /** What it wears there, off or on. */
    public ItemStack armorPiece(com.alex.test.village.brain.ArmorDressing.Piece piece) {
        return getItemBySlot(slotOf(piece));
    }

    /** The slots with a piece of armor in them, as the bits of {@link #armorOff}. */
    public int armorWorn() {
        int worn = 0;
        for (var piece : com.alex.test.village.brain.ArmorDressing.Piece.values()) {
            if (getItemBySlot(slotOf(piece)).getItem() instanceof net.minecraft.world.item.ArmorItem) worn |= piece.bit();
        }
        return worn;
    }

    /** Server: one piece off or on, with that armor's own sound, softly: people sleep here. */
    public void changeArmor(com.alex.test.village.brain.ArmorDressing.Piece piece, boolean takesOff) {
        setArmorOff(takesOff ? armorOff() | piece.bit() : armorOff() & ~piece.bit());
        armorSound(piece, 0.35F);
    }

    /** Server: whatever was off is on again at once (the alarm, a fight, out of its bed for good), shield, sword and tool in hand. */
    public void armorBackOn() {
        int hidden = armorOff() & armorWorn();
        boolean armed = gearPlaced(com.alex.test.village.brain.BedsideGear.WEAPON) && hasSwordMoves();
        setArmorOff(0);
        clearBedside();
        for (var piece : com.alex.test.village.brain.ArmorDressing.Piece.values()) {
            if ((hidden & piece.bit()) == 0) continue;
            armorSound(piece, 0.8F);
            return;
        }
        if (armed) gearSound(0.6F);
    }

    // What it has put down beside its bed (village/brain/BedsideGear). Drawing only and not saved, as ARMOR_OFF.

    /** The tile it stood on as it put its things down, and where they are from there ({@code BedsideGear.Spot.code} and what is there now); 0: nothing. */
    private static final EntityDataAccessor<Optional<BlockPos>> BEDSIDE_TILE =
            SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Integer> BEDSIDE = SynchedEntityData.defineId(NpcEntity.class, EntityDataSerializers.INT);

    @Nullable
    public BlockPos bedsideTile() {
        return this.entityData.get(BEDSIDE) == 0 ? null : this.entityData.get(BEDSIDE_TILE).orElse(null);
    }

    /** Null: none. */
    @Nullable
    public com.alex.test.village.brain.BedsideGear.Spot bedsideSpot() {
        BlockPos tile = bedsideTile();
        return tile == null ? null : com.alex.test.village.brain.BedsideGear.Spot.of(tile.getX(), tile.getZ(), this.entityData.get(BEDSIDE));
    }

    /** Whether its shield, or its sword or tool ({@code BedsideGear.SHIELD}, {@code WEAPON}), is beside its bed and not in its hand. */
    public boolean gearPlaced(int thing) {
        return (this.entityData.get(BEDSIDE) & thing) != 0;
    }

    /** Server: from now on its things have this place; {@code placed}: what is there already. */
    public void setBedside(BlockPos tile, com.alex.test.village.brain.BedsideGear.Spot spot, int placed) {
        if (level().isClientSide) return;
        this.entityData.set(BEDSIDE_TILE, Optional.of(tile.immutable()));
        this.entityData.set(BEDSIDE, spot.code() | placed);
    }

    public void clearBedside() {
        if (level().isClientSide || this.entityData.get(BEDSIDE) == 0) return;
        this.entityData.set(BEDSIDE, 0);
        this.entityData.set(BEDSIDE_TILE, Optional.empty());
    }

    /** Server: these are there, without a sound. */
    public void gearIsPlaced(int things) {
        int now = this.entityData.get(BEDSIDE);
        if (!level().isClientSide && now != 0 && (now & things) != things) this.entityData.set(BEDSIDE, now | things);
    }

    /** Server: one thing put down or taken up, softly: people sleep here. */
    public void moveGear(int thing, boolean putsDown) {
        int now = this.entityData.get(BEDSIDE);
        if (level().isClientSide || now == 0 || thing == com.alex.test.village.brain.BedsideGear.SHIELD && !hasShieldAndSword()) return;
        this.entityData.set(BEDSIDE, putsDown ? now | thing : now & ~thing);
        if (thing == com.alex.test.village.brain.BedsideGear.SHIELD)
            level().playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.WOOD_HIT, getSoundSource(), 0.3F,
                    0.75F + getRandom().nextFloat() * 0.1F);
        else gearSound(0.25F);
    }

    private void gearSound(float volume) {
        level().playSound(null, getX(), getY(), getZ(), net.minecraft.sounds.SoundEvents.ARMOR_EQUIP_IRON.value(), getSoundSource(), volume,
                1.1F + getRandom().nextFloat() * 0.1F);
    }

    /** A guard or captain with a sword; and one that has a shield beside it. */
    public boolean carriesGuardSword() {
        return hasSwordMoves();
    }

    public boolean hasShieldAndSword() {
        return this.entityData.get(SHIELD_ON_ARM) && hasSwordMoves();
    }

    private void armorSound(com.alex.test.village.brain.ArmorDressing.Piece piece, float volume) {
        if (getItemBySlot(slotOf(piece)).getItem() instanceof net.minecraft.world.item.ArmorItem armor) {
            level().playSound(null, getX(), getY(), getZ(), armor.getEquipSound().value(), getSoundSource(), volume,
                    0.95F + getRandom().nextFloat() * 0.1F);
        }
    }

    /** What is drawn on its body in this slot: the piece in it, or nothing while that is off for the night. */
    public ItemStack shownArmor(EquipmentSlot slot) {
        int off = armorOff();
        if (off != 0) {
            for (var piece : com.alex.test.village.brain.ArmorDressing.Piece.values()) {
                if ((off & piece.bit()) != 0 && slotOf(piece) == slot) return ItemStack.EMPTY;
            }
        }
        return getItemBySlot(slot);
    }

    /** Client: the tick the move with a piece of armor began here. */
    private int armorMoveSince;

    /** Client: the piece of armor it has in its hand now, taking it off or putting it on; empty: none. */
    public ItemStack armorInHand() {
        VillagerAnimationState now = getAnimation();
        var piece = now.armorPiece();
        return piece != null && com.alex.test.village.brain.ArmorDressing.inHand(piece, now.takesArmorOff(), tickCount - armorMoveSince, armorOff())
                ? getItemBySlot(slotOf(piece)) : ItemStack.EMPTY;
    }

    /** After every change of {@link #curse}: what players see of it. */
    public void showCurse() {
        byte now = curse.isCuring() ? CURSE_GOING : curse.isCursed() ? CURSE_ON : curse.hasStreak() ? CURSE_CURED : CURSE_NONE;
        if (now != curseShown()) this.entityData.set(CURSE_STATE, now);
    }

    /** Client: how green its eyes are while it is called (0 to 1), now and the tick before. */
    public float calledEyes, calledEyesBefore;

    /** Client: he talks with somebody or watches a talk, so his head turns where he looks. */
    public boolean looksAtTalker() {
        return getAnimation().isTalk() || this.entityData.get(WATCHES_TALK);
    }

    /** Server: until when his head is drawn turned ({@link #showLook}), and whom he looks at until when ({@link #looksTo}). */
    private long showsLookUntil, looksUntil;
    @Nullable private net.minecraft.world.entity.Entity looksTo;

    /**
     * Server, every tick somebody at leisure looks at something: his head is drawn turned to where his look control points.
     * Unlike {@link #watchTalk} he stays free for everything else. On his feet his body follows after a second, by
     * Minecraft's rule. Ends by itself.
     */
    public void showLook() {
        showsLookUntil = level().getGameTime() + WATCH_LEASE_TICKS;
        this.entityData.set(SHOWS_LOOK, true);
    }

    /** Server: he looks at {@code who} for so many ticks (as {@link #showLook}); on a chair only as far round as a neck goes. */
    public void looksTo(net.minecraft.world.entity.Entity who, int ticks) {
        looksTo = who;
        looksUntil = level().getGameTime() + ticks;
    }

    /** Server: whatever he does next needs his eyes: no more {@link #looksTo}. */
    public void stopLooking() {
        looksTo = null;
    }

    /** Server: he looks at somebody ({@link #looksTo}): whoever turns him to his group waits. */
    public boolean looksElsewhere() {
        return looksTo != null;
    }

    /** Whether his head can turn that way from how he sits. On his feet he turns. */
    public boolean headReaches(double x, double z) {
        return !isChairSeated() || Math.abs(Mth.wrapDegrees(
                (float) Math.toDegrees(Math.atan2(z - getZ(), x - getX())) - 90f - yBodyRot)) <= 100f;
    }

    private void tickLook() {
        long now = level().getGameTime();
        if (looksTo != null) {
            if (now >= looksUntil || looksTo.isRemoved() || !looksTo.isAlive() || isUrgent() || getAnimation().tavernLook() == 0f) looksTo = null;
            else if (greeting == null && headReaches(looksTo.getX(), looksTo.getZ())) {
                getLookControl().setLookAt(looksTo, 30f, 30f);
                showLook();
            }
        }
        if (showsLookUntil != 0 && showsLookUntil <= now) {
            showsLookUntil = 0;
            this.entityData.set(SHOWS_LOOK, false);
        }
    }

    /** Client: his head goes where he looks ({@link #showLook}). */
    public boolean showsLook() {
        return this.entityData.get(SHOWS_LOOK);
    }

    /** Client: whom it greets, from the first look to the last ({@link com.alex.test.animation.Greeting}), or null. */
    @Nullable
    public net.minecraft.world.entity.Entity greeted() {
        int who = this.entityData.get(GREETED);
        return who == 0 ? null : level().getEntity(who - 1);
    }

    /** Client: the greeting it makes in passing, over the walk. */
    private final com.alex.test.animation.PassingMove passing = new com.alex.test.animation.PassingMove();
    @Nullable private com.alex.test.animation.ShortMove passingMove;

    /** Client: how the move of this number is made. */
    private void madeAs(com.alex.test.animation.ShortMove move, int stamp) {
        greetPace = move.pace(stamp);
        greetSize = move.size(stamp);
        greetsRight = move.is(com.alex.test.animation.ShortMove.Tag.TWIN) && com.alex.test.animation.ShortMove.right(stamp);
    }

    /** Client: the move it greets with just now, on the spot or in passing, or null. */
    @Nullable
    public com.alex.test.animation.ShortMove greetingMove() {
        return shortMove != null ? shortMove : passing.shows() ? passingMove : null;
    }

    /** Client: it greets with the right hand of a move that has one for either ({@link com.alex.test.animation.ShortMove.Tag#TWIN}). */
    public boolean greetsRight() {
        return greetsRight;
    }

    @Nullable
    private RawAnimation passingClip() {
        String clip = passing.clip();
        return clip == null ? null : com.alex.test.animation.EverydayClips.once(clip);
    }

    /** Client: over the plain walk only (or the Builder's with a block, for the nod over it). An arm against the rain waits meanwhile. */
    private void beginPassing(com.alex.test.animation.ShortMove move, int stamp) {
        if (!passing.idle() || Double.isNaN(greetWalkPhase()) || !greetWalkCanShow()
                || getBuildLoad() != null && move != com.alex.test.animation.ShortMove.PASS_LOAD) return;
        madeAs(move, stamp);
        String clip = move.clip(false, greetsRight);
        if (com.alex.test.animation.EverydayClips.once(clip) == null) return;
        passingMove = move;
        passing.begins(clip, move.ticks, greetPace);
    }

    /** Client: where the walk is in its loop, the Builder's with a block in his arms too. */
    private double greetWalkPhase() {
        return walkController != null && getBuildLoad() != null ? walkController.loopPhase("builder_carry") : walkPhase();
    }

    /** Client: from a clip over the walk back into the walk's swing (client/GreetLayer). */
    private final com.alex.test.animation.HandBack handBack = new com.alex.test.animation.HandBack();

    public com.alex.test.animation.HandBack handBack() {
        return handBack;
    }

    /** Client: a greeting in passing or an arm against the rain lies over its walk. */
    public boolean liesOverWalk() {
        return !passing.idle() || rainWalk.clip() != null || yawnShows();
    }

    /** Client: what its greeting lays over the clip (client/GreetLayer). */
    private final com.alex.test.animation.GreetPose greetPose = new com.alex.test.animation.GreetPose();

    public com.alex.test.animation.GreetPose greetPose() {
        return greetPose;
    }

    /** Client: it has not taken a step for a moment. */
    public boolean standsStill() {
        return tickCount - lastStepTick > 2;
    }

    /** Client: whether it sits at a table (looked up now and then). */
    public boolean seemsAtTable() {
        return isChairSeated() && sitsAtTable != com.alex.test.animation.StandStyle.Table.NONE;
    }

    /** Client: its looks at the player as they pass (client/PlayerGlance). */
    private final com.alex.test.animation.Glance glance = new com.alex.test.animation.Glance();

    public com.alex.test.animation.Glance glance() {
        return glance;
    }

    /** Server: the talk is over for him; whatever else he does by now is left alone. */
    public void endTalk() {
        if (!level().isClientSide && getAnimation().isTalk()) setAnimation(VillagerAnimationState.IDLE);
    }

    /** The Tradesman's move, or null while the file lacks it: then he just stands. */
    @Nullable
    private RawAnimation tradeClip() {
        RawAnimation clip = ANIM_TRADE.get(getAnimation());
        return hasClip(clip.getAnimationStages().get(0).animationName()) ? clip : null;
    }

    /** A preview of the walk itself, or of the butcher's arm over it with an animal on the lead. */
    private boolean walksOnTheSpot() {
        return getAnimation() == VillagerAnimationState.WALK && this.entityData.get(ANIM_PREVIEW)
                || getAnimation() == VillagerAnimationState.BUTCHER_LEAD_WALK && isProfessionAnimationPreview()
                || getAnimation() == VillagerAnimationState.LIB_CARRY && isNoAi();      // LibraryShow's figure
    }

    /** The loop the walk controller shows right now, chosen the way it chooses. */
    private RawAnimation baseLoopClip(software.bernie.geckolib.animation.AnimationState<NpcEntity> state) {
        if (isWalkingForAnimation(state) || isHurryHop() || walksOnTheSpot()) {
            RawAnimation hurry = hurryClip();
            if (hurry != null) return hurry;
            if (loadUpSince >= 0) return ANIM_BUILDER_CARRY;
            return isSad() && hasSadWalkClip() ? ANIM_SAD_WALK : com.alex.test.animation.WalkClips.loop(shownWalk());
        }
        if (loadUpSince >= 0) return ANIM_BUILDER_CARRY_STAND;
        return standingClip();
    }

    /** Client: how this one stands about and sits on a chair (tools/everyday; the rules are StandStyle's). */
    private final com.alex.test.animation.StandPlan standPlan = new com.alex.test.animation.StandPlan();
    /** Client: this tick's clips of it; null while the file lacks them, or it has another rig. */
    @Nullable private RawAnimation standShown, sitShown;
    private boolean standingSeen;
    /** Client: the last tick it moved, drawn or not. */
    private int lastStepTick = Integer.MIN_VALUE / 2;
    /** Client: whether it freezes where it is, and when that is looked up again. */
    private boolean standsInCold;
    private int coldCheckAt;
    /** Client: whether rain falls on it, and whether a table stands in front of its chair; when each is looked up again. */
    private boolean standsInRain;
    private com.alex.test.animation.StandStyle.Table sitsAtTable = com.alex.test.animation.StandStyle.Table.NONE;
    private int rainCheckAt, tableCheckAt;

    /** The loop it stands in now, or a small moment over it. */
    private RawAnimation standingClip() {
        if (getVehicle() instanceof net.minecraft.world.entity.animal.IronGolem golem) {
            RawAnimation seat = com.alex.test.client.golem.GolemRider.clip(this, golem);
            if (seat != null) return seat;
        }
        if (!standingSeen) tickStanding();
        return standShown != null ? standShown : isSad() && hasSadIdleClip() ? ANIM_SAD_IDLE : ANIM_IDLE;
    }

    /** The loop it sits on a chair in. */
    private RawAnimation chairClip() {
        if (!standingSeen || sitShown == null) tickStanding();
        return sitShown != null ? sitShown : ANIM_CHAIR_SIT;
    }

    /**
     * Client, every tick and before the first frame: what it stands or sits in. Its own ways only while nothing else is
     * going on; under a talk, a job, a meal or a book the easy one, which those clips were made for.
     */
    private void tickStanding() {
        chairArrival.look(this, tickCount);
        chairRise.look(this, this.entityData.get(CHAIR_RISE), tickCount);
        if (!usesBaseVillagerRig()) return;
        standingSeen = true;
        double dx = getX() - xo, dz = getZ() - zo;
        if (walkAnimation.speed() > WALK_SWING_THRESHOLD || dx * dx + dz * dz > 1.0E-4) {
            lastStepTick = tickCount;
            if (isRunning()) standPlan.runs(); else standPlan.strolls();
        }
        VillagerAnimationState anim = getAnimation();
        // registeredAnimation: an add-on's own move is playing
        boolean free = registeredAnimation() == null && !this.entityData.get(WATCHES_TALK) && !isPreviewingAnimation() && shortMove == null
                // face to face with somebody it lets go first: no gazing at the sky
                && !(showsLook() && tickCount - lastStepTick < HALT_LOOK_TICKS);
        long time = level().getGameTime();
        com.alex.test.animation.StandStyle.Who who = standsAs();
        standPlan.rainsOn(who.wet());
        if (!passing.idle()) passing.tick(greetWalkPhase(), greetWalkCanShow());
        else if (!rainWalk.idle(who.wet())) rainWalk.tick(who, time, walkPhase(), rainWalkCanShow());
        if (isChairSeated() && !isSleeping()) {
            standPlan.moves();
            free &= anim == VillagerAnimationState.IDLE || anim == VillagerAnimationState.CHAIR_SIT;
            sitShown = null;
            com.alex.test.animation.SeatWork work = free && !chairArrival.on(tickCount) ? seatWork() : null;
            if (work != null) sitShown = com.alex.test.animation.EverydayClips.loop(work.clip);
            if (sitShown == null) work = null;
            if (work != seatWorkShown) {
                seatWorkShown = work;
                seatWorkSince = tickCount;
            }
            if (work != null) {
                standPlan.leavesSeat();
                return;
            }
            if (free && !chairArrival.on(tickCount)) {
                if (tickCount >= tableCheckAt) {
                    tableCheckAt = tickCount + 40;
                    sitsAtTable = tableInFront();       // now and then: somebody may take it away
                }
                standPlan.sits(tickCount, time, who, seesMoments(), sitsAtTable);
                com.alex.test.animation.StandStyle.SeatMoment seat = standPlan.seatMoment();
                if (seat != null) sitShown = com.alex.test.animation.EverydayClips.once(seat.clip);
            } else standPlan.leavesSeat();
            if (sitShown == null) sitShown = com.alex.test.animation.EverydayClips.loop(free ? standPlan.sit(time, who).clip
                    : com.alex.test.animation.StandStyle.Sit.EASY.clip);
            return;
        }
        standPlan.leavesSeat();
        seatWorkShown = null;
        tableCheckAt = 0;
        sitShown = null;
        free &= (anim == VillagerAnimationState.IDLE || anim == VillagerAnimationState.WALK)
                && tickCount - lastStepTick > WALK_GRACE_TICKS && !isSleeping() && !isPassenger() && !isInWaterOrBubble()
                && onGround() && !isCombatReady() && !showsShieldUp() && !yawnShows() && getBuildLoad() == null
                && !chairRise.on(tickCount);        // up from its chair it stands easy first: that is what the clip ends in
        if (!free) {
            standPlan.moves();
            standShown = com.alex.test.animation.EverydayClips.loop(isSad()
                    ? com.alex.test.animation.StandStyle.Stand.SAD.clip : com.alex.test.animation.StandStyle.Stand.EASY.clip);
            return;
        }
        standPlan.stands(tickCount, time, who, seesMoments());
        com.alex.test.animation.StandStyle.Moment moment = standPlan.moment();
        standShown = moment == null ? null : com.alex.test.animation.EverydayClips.once(moment.clip);
        if (standShown == null)
            standShown = com.alex.test.animation.EverydayClips.loop(standPlan.stand(tickCount, time, who).clip);
    }

    /** Client: getting up from a chair; and whether the walk track has yet to take over from it. */
    private final com.alex.test.animation.ChairRise chairRise = new com.alex.test.animation.ChairRise();
    private boolean roseFromChair;

    public com.alex.test.animation.ChairRise chairRise() {
        return chairRise;
    }

    /** Client: sitting down on a chair, from whichever side it came. */
    private final com.alex.test.animation.ChairArrival chairArrival = new com.alex.test.animation.ChairArrival();

    public com.alex.test.animation.ChairArrival chairArrival() {
        return chairArrival;
    }

    /** Whether the clips onto and off a chair are made for this body. */
    public boolean usesChairClips() {
        return usesBaseVillagerRig() && !isBaby() && !isSleeping();
    }

    /** Sad or badly hurt: it drops onto a chair and pushes itself up from it. Known on both sides. */
    public boolean isWeary() {
        return isSad() || getHealth() < getMaxHealth() * 0.5f;
    }

    /** Small moments only this near to a player, in blocks. */
    private static final double MOMENT_SIGHT = 32;

    /** Client: what it is shown busy with on its chair, and since which tick. */
    @Nullable private com.alex.test.animation.SeatWork seatWorkShown;
    private int seatWorkSince;

    /** Client: as {@link #seatWork}, while it really shows. */
    @Nullable
    public com.alex.test.animation.SeatWork seatWorkShown() {
        return seatWorkShown;
    }

    /** Client: how far into its loop that is, in ticks; its first picture while it blends in. */
    public float seatWorkTicks() {
        double phase = sleepController == null || seatWorkShown == null ? Double.NaN : sleepController.loopPhase(seatWorkShown.clip);
        return Double.isNaN(phase) ? 0f : (float) (phase * seatWorkShown.ticks);
    }

    /** Client: its things come into the hands and go again, 0 to 1. */
    public float seatWorkSize(float partialTick) {
        return Mth.clamp((tickCount + partialTick - seatWorkSince - 4f) / 6f, 0f, 1f);
    }

    /** What it is busy with on its chair, or null. */
    @Nullable
    public com.alex.test.animation.SeatWork seatWork() {
        int which = this.entityData.get(SEAT_WORK) - 1;
        return which < 0 || which >= com.alex.test.animation.SeatWork.values().length ? null : com.alex.test.animation.SeatWork.values()[which];
    }

    /** Server: busy with that on its chair for so many ticks from now, unless it is said again; null: no longer. */
    public void setSeatWork(@Nullable com.alex.test.animation.SeatWork work, int ticks) {
        if (level().isClientSide) return;
        seatWorkUntil = tickCount + ticks;
        byte which = (byte) (work == null || !isChairSeated() ? 0 : work.ordinal() + 1);
        if (this.entityData.get(SEAT_WORK) != which) this.entityData.set(SEAT_WORK, which);
    }

    private int seatWorkUntil;

    private boolean seesMoments() {
        // The five-argument one: the short one leaves out spectators.
        return level().getNearestPlayer(getX(), getY(), getZ(), MOMENT_SIGHT, player -> true) != null;
    }

    /** The table, or anything as high, right in front of the chair it sits on. */
    public com.alex.test.animation.StandStyle.Table tableInFront() {
        BlockPos chair = seatedChairPos();
        if (chair == null) return com.alex.test.animation.StandStyle.Table.NONE;
        BlockState state = level().getBlockState(chair);
        if (!(state.getBlock() instanceof WoodenChairBlock)) return com.alex.test.animation.StandStyle.Table.NONE;
        BlockPos at = chair.relative(state.getValue(WoodenChairBlock.FACING));
        net.minecraft.world.phys.shapes.VoxelShape shape = level().getBlockState(at).getCollisionShape(level(), at);
        double top = shape.isEmpty() ? 0 : shape.max(net.minecraft.core.Direction.Axis.Y);
        return top < 0.5 ? com.alex.test.animation.StandStyle.Table.NONE
                : top < 0.95 || top > 1.05 ? com.alex.test.animation.StandStyle.Table.LOW : com.alex.test.animation.StandStyle.Table.HIGH;
    }

    /** Client: its arms are its own on the walk: nothing carried, no weapon out, no other clip over it. */
    private boolean rainWalkCanShow() {
        return getBuildLoad() == null && getAnimation() == VillagerAnimationState.IDLE && greetWalkCanShow();
    }

    /** Client: the same with something carried: a greeting may be of the head alone. */
    private boolean greetWalkCanShow() {
        // WALK is the same walk, set outright (the Bard on its way).
        return (getAnimation() == VillagerAnimationState.IDLE || getAnimation() == VillagerAnimationState.WALK)
                && !isSleeping() && !isChairSeated() && !isInWaterOrBubble()
                && !isRunning() && !isCombatReady() && !showsShieldUp() && !yawnShows() && shortMove == null
                && registeredAnimation() == null // an add-on's own move is playing
                && !isPreviewingAnimation() && com.alex.test.animation.EverydayClips.loop(com.alex.test.animation.RainWalk.END) != null;
    }

    private com.alex.test.animation.StandStyle.Who standsAs() {
        if (tickCount >= coldCheckAt) {
            coldCheckAt = tickCount + 100;
            standsInCold = level().getBiome(blockPosition()).value().coldEnoughToSnow(blockPosition());
        }
        if (!level().isRaining()) standsInRain = false;
        else if (tickCount >= rainCheckAt) {
            rainCheckAt = tickCount + 10;
            standsInRain = level().isRainingAt(BlockPos.containing(getX(), getBoundingBox().maxY, getZ()));
        }
        ItemStack held = getMainHandItem();
        // the UUID: npcId is another number on every client
        return new com.alex.test.animation.StandStyle.Who(getUUID().getMostSignificantBits() ^ getUUID().getLeastSignificantBits(),
                !held.isEmpty(), held.getItem() instanceof net.minecraft.world.item.BowItem, showsShieldOnArm(), isSad(),
                isBaby() || getProfession() == Profession.CHILD, standsInCold, standsInRain,
                getProfession() == Profession.TRADESMAN || getProfession() == Profession.RELIC_HUNTER,
                Math.floorMod(level().getDayTime(), 24000L) >= 11500);
    }

    /** Client: tickCount when the Builder took the block he walks with into his arms, or -1 while he has none. */
    private int loadUpSince = -1;
    /** Client: the last tick he had one, to know a clip took it over straight from his arms. */
    private int loadUpLast = Integer.MIN_VALUE / 2;
    /** Client: the running Builder clip's blend in, in clip ticks, and whether it began with the load in his arms. */
    private int builderBlend = BUILDER_BLEND;
    private boolean builderClipFromCarry;
    @Nullable private VillagerAnimationState lastBuilderClip;

    /** Client, before the walk loop is chosen: whether the Builder has a block in his arms (not while he hurries). */
    private void noteBuildLoad() {
        VillagerAnimationState anim = getAnimation();
        boolean up = getBuildLoad() != null
                && (anim == VillagerAnimationState.IDLE || anim == VillagerAnimationState.WALK)
                && hurryClip() == null && !isSleeping() && hasClip("builder_carry") && hasClip("builder_carry_stand");
        if (!up) loadUpSince = -1;
        else {
            if (loadUpSince < 0) loadUpSince = tickCount;
            loadUpLast = tickCount;
        }
    }

    /** Client: a new Builder clip starts this frame: after a move of his that ended as this one begins, no blend is needed. */
    private void noteBuilderClip() {
        builderBlend = getAnimation().isSculptorSetting() ? VillagerAnimationState.WORK_BLEND_TICKS : workBlend.playing() && lastBuilderClip != null && lastBuilderClip.builderLeadsOn() ? 1 : BUILDER_BLEND;
        builderClipFromCarry = tickCount - loadUpLast <= 2;
        lastBuilderClip = getAnimation();
    }

    /** The Teacher's move, or null while the file lacks it: then he just stands. */
    @Nullable
    private RawAnimation teacherClip(VillagerAnimationState animation) {
        RawAnimation clip = ANIM_TEACHER.get(animation);
        return hasClip(clip.getAnimationStages().get(0).animationName()) ? clip : null;
    }

    /** Client: the Teacher's running move, its work sequence, and the tick this client saw it start, drawn or not; null for none. */
    @Nullable private VillagerAnimationState teacherMove;
    private int teacherMoveSequence, teacherMoveSeenTick;
    /** Client: its blend in, in ticks, and when it began on screen ({@link #tickCount} and the part of a tick). */
    private int teacherBlend = VillagerAnimationState.WORK_BLEND_TICKS;
    private double teacherMoveStart;

    /**
     * Client: a new move of the Teacher came in. After one that has ended in the pose this one begins in no blend is needed
     * ({@link com.alex.test.village.villagers.teacher.TeachMoves#flows}); the server times his moves by the same rule.
     */
    private void seeTeacherMove() {
        VillagerAnimationState move = getAnimation();
        if (!move.isTeacherWork()) {
            teacherMove = null;
            return;
        }
        int sequence = workSequence();
        if (teacherMove != null && sequence == teacherMoveSequence) return;
        teacherBlend = teacherMove == null || sequence != teacherMoveSequence + 1 ? VillagerAnimationState.WORK_BLEND_TICKS
                : com.alex.test.village.villagers.teacher.TeachMoves.blendInto(move, teacherMove, teacherBlend,
                        (tickCount - teacherMoveSeenTick) * workClipSpeed());
        teacherMove = move;
        teacherMoveSequence = sequence;
        teacherMoveSeenTick = tickCount;
    }

    /** Client: the bones show the Teacher's running move; not yet on the first frame or two of one while they are only replayed. */
    public boolean isTeacherMovePosed() {
        return teacherMove != null && workSequence() == renderedWorkAnimationSequence;
    }

    /** Client: ticks since the Teacher's running move began on screen, its blend in ({@link #teacherBlend}) included. */
    public float teacherMoveTicks(float partialTick) {
        return (float) ((tickCount + partialTick - teacherMoveStart) * workClipSpeed());
    }

    public int teacherBlend() {
        return teacherBlend;
    }

    /** Client: clip ticks into the Teacher's running move by the tick it came in, drawn or not; below 0 while it blends in. */
    public double teacherClipTicks() {
        return (tickCount - teacherMoveSeenTick) * workClipSpeed() - teacherBlend;
    }

    /** One of the Cleric's own moves, or of somebody he works on. */
    private static boolean isInCare(VillagerAnimationState animation) {
        return animation.isClericWork() || animation.isClericPatient();
    }

    /** Client: the Cleric's (or his patient's) running move, its work sequence, and the tick this client saw it come in, drawn or not; null for none. */
    @Nullable private VillagerAnimationState clericMove;
    private int clericMoveSequence, clericMoveSeenTick;
    /** Client: its blend in, in ticks ({@link com.alex.test.village.villagers.cleric.ClericMoves#blend}: the server times by the same rule). */
    private int clericBlend = VillagerAnimationState.WORK_BLEND_TICKS;

    private void seeClericMove() {
        VillagerAnimationState move = getAnimation();
        if (!isInCare(move)) {
            clericMove = null;
            return;
        }
        int sequence = workSequence();
        if (clericMove != null && sequence == clericMoveSequence) return;
        clericBlend = clericMove == null || sequence != clericMoveSequence + 1 ? VillagerAnimationState.WORK_BLEND_TICKS
                : com.alex.test.village.villagers.cleric.ClericMoves.blend(clericMove, move);
        clericMove = move;
        clericMoveSequence = sequence;
        clericMoveSeenTick = tickCount;
    }

    /** Client: a reader's running move (READ too), whether on a chair, its work sequence, and the tick this client saw it start; null for none. */
    @Nullable private VillagerAnimationState libraryMove;
    private boolean librarySeated;
    private int libraryMoveSequence, libraryMoveSeenTick;
    /** Client: the last tick its kind (on a chair or not) was the reader's own. */
    private int libraryKindTick;
    /** Client: how many moves this client saw begin, and which of them read_controller shows. */
    private int libraryMoveNumber, renderedLibraryMove;
    /** Client: its blend in, in ticks, and when it began on screen ({@link #tickCount} and the part of a tick). */
    private int libraryBlend = VillagerAnimationState.WORK_BLEND_TICKS;
    private double libraryMoveStart;
    /** Client: last frame a reader's move held the whole body, not only an arm. */
    private boolean libraryHeldBody;
    /** For a track that keeps its own time ({@link com.alex.test.animation.PhaseKeepingController.Drive}). */
    private static final com.alex.test.animation.PhaseKeepingController.Drive NO_DRIVE = new com.alex.test.animation.PhaseKeepingController.Drive() {
        @Override public boolean frame(float partialTick) { return false; }
        @Override public boolean easingIn() { return false; }
        @Override public double tick(double easeTicks) { return 0; }
    };

    /** Client: a reader's new move came in, or it sat down or got up in the middle of one. The server times its moves by the same blends. */
    private void seeLibraryMove() {
        VillagerAnimationState move = getAnimation();
        if (!move.isLibraryMove() && move != VillagerAnimationState.READ) {
            libraryMove = null;
            return;
        }
        int sequence = workSequence();
        // lib_carry is for walking only: whoever sits down keeps it until the next move comes in.
        boolean seated = isChairSeated() && move != VillagerAnimationState.LIB_CARRY;
        boolean same = move == libraryMove && sequence == libraryMoveSequence;
        if (!same || seated == librarySeated) libraryKindTick = tickCount;
        if (same && (seated == librarySeated
                || com.alex.test.village.brain.LibraryMoves.keepsKind(tickCount - libraryMoveSeenTick, tickCount - libraryKindTick))) return;
        libraryBlend = com.alex.test.village.brain.LibraryMoves.blendInto(move, seated == librarySeated ? libraryMove : null, seated,
                libraryBlend, (tickCount - libraryMoveSeenTick) * workClipSpeed());
        libraryMove = move;
        librarySeated = seated;
        libraryMoveSequence = sequence;
        libraryMoveSeenTick = libraryKindTick = tickCount;
        libraryMoveNumber++;
    }

    /** Client: whether a reader's running move shows its clip for a chair: the kind it began with, not whether it sits this very tick. */
    public boolean isLibrarySeated() {
        return getAnimation() == libraryMove ? librarySeated : isChairSeated();
    }

    /** Client: a reader's shut book bounces in step with the plain walk under it (the sad one has another beat: there it is held still). */
    private final com.alex.test.animation.CarryStep carryStep = new com.alex.test.animation.CarryStep();

    private double walkPhase() {
        if (walkController == null) return Double.NaN;
        // Whichever walk it is, in rounds of the plain one: all of them keep its beat.
        com.alex.test.animation.WalkStyle style = shownWalk();
        return style.round(walkController.loopPhase(style.clip));
    }

    /** Client: the walk of its own ({@link com.alex.test.animation.WalkStyle}); behind a shield or an instrument the plain one, which those were made for. */
    private com.alex.test.animation.WalkStyle shownWalk() {
        VillagerAnimationState anim = getAnimation();
        if (!usesBaseVillagerRig() || showsShieldUp() || anim == VillagerAnimationState.PLAY_VIOLIN
                || anim == VillagerAnimationState.PLAY_FLUTE || anim == VillagerAnimationState.PLAY_GUITAR) {
            return com.alex.test.animation.WalkStyle.PLAIN;
        }
        return com.alex.test.animation.WalkClips.shown(walkStyle());
    }

    public com.alex.test.animation.WalkStyle walkStyle() {
        return com.alex.test.animation.WalkStyle.byNumber(this.entityData.get(WALK_STYLE) & 15);
    }

    /** Sent with the walk's place in its list: it is happy; it comes home from a late night at the tavern. */
    private static final int WALKS_HAPPY = 16, WALKS_TIPSY = 32;

    public boolean walksHappy() {
        return (this.entityData.get(WALK_STYLE) & WALKS_HAPPY) != 0;
    }

    public boolean walksTipsy() {
        return (this.entityData.get(WALK_STYLE) & WALKS_TIPSY) != 0;
    }

    /** Server: how it feels as far as its walk shows it; sent only when it changes. */
    public void walksLike(boolean happy, boolean tipsy) {
        byte place = (byte) (this.entityData.get(WALK_STYLE) & 15 | (happy ? WALKS_HAPPY : 0) | (tipsy ? WALKS_TIPSY : 0));
        if (this.entityData.get(WALK_STYLE) != place) this.entityData.set(WALK_STYLE, place);
    }

    /** Server: has it a reason to worry; only a worrier's walk shows it. */
    private boolean worried;
    /** Server: until when it remembers being hurt. Minecraft forgets who did it after 100 ticks, or as soon as that one is dead. */
    private int hurtUntil;

    public void worriesAbout(float wellbeing, boolean alarm) {
        if (getLastHurtByMob() != null) hurtUntil = getLastHurtByMobTimestamp() + 600;
        boolean hurtLately = tickCount < hurtUntil;
        boolean now = com.alex.test.animation.WalkStyle.worries(worried, wellbeing, alarm, hurtLately);
        if (now == worried) return;
        worried = now;
        findWalkStyle();
    }

    /** Client: what lies over its walk (client/WalkLayer). */
    private final com.alex.test.animation.WalkBody walkBody = new com.alex.test.animation.WalkBody();
    /** Client: somebody close beside its way: + on its right, up to 1 the closer (client/WalkLayer). */
    public float passesClose;
    /** Client: the most it sank in a tick since its feet left the ground, 0 on it; how long it has been back on it, still sinking. */
    private double sank;
    private boolean leftGround;
    private int airEnds;

    public com.alex.test.animation.WalkBody walkBody() {
        return walkBody;
    }

    /** Client: his hold of a ladder (client/ClimbLayer). */
    private final com.alex.test.animation.ClimbState climbState = new com.alex.test.animation.ClimbState();

    public com.alex.test.animation.ClimbState climbState() {
        return climbState;
    }

    /**
     * Client: it landed this tick: how fast it came down (blocks a tick), 0 when it did not land; asked once a tick. Not how far: down a stair
     * a villager hardly ever touches the ground for long, and the whole flight would count as one fall. It never sinks faster than 0.23 there.
     */
    public double takeLanding() {
        if (isInWaterOrBubble() || onClimbable() || isPassenger()) {
            sank = 0;
            leftGround = false;
            return 0;
        }
        if (!onGround()) leftGround = true;
        // Lower without ever having left the ground: it was put there, that is no fall. Nor are two blocks in a tick.
        if (!leftGround) return 0;
        if (yo - getY() < 2) sank = Math.max(sank, yo - getY());
        if (!onGround()) {
            airEnds = 0;
            return 0;
        }
        // "On the ground" comes with the packet, the body glides down after it for a few ticks: it has landed once it stops sinking.
        if (yo - getY() > 0.05 && ++airEnds < 4) return 0;
        double fast = sank;
        sank = 0;
        leftGround = false;
        airEnds = 0;
        return fast;
    }

    /** Client: up or down a stair this tick, in blocks; 0 in a jump, in water, on a ladder. */
    public float climbsNow() {
        double rise = getY() - yo;
        return hopping || isInWaterOrBubble() || onClimbable() || Math.abs(rise) > 0.4 ? 0f : (float) rise;
    }

    /** Client: the walk track shows its ordinary walk. */
    public boolean walksNow() {
        return playingWalk;
    }

    /** Client: where in a round of the walk it is, NaN while that blends in (or it is the sad one, with a beat of its own). */
    public double walkRound() {
        return playingWalk && !playingSadWalk ? walkPhase() : Double.NaN;
    }

    /** Client: the middle of its arms' swing in the walk shown. */
    public float[] walkArms() {
        return shownWalk().arms;
    }

    /** Client: it walks or stands with nothing else to do, so its walk may show on all of it. */
    public boolean bodyIsItsOwn() {
        VillagerAnimationState does = getAnimation();
        return (does == VillagerAnimationState.IDLE || does == VillagerAnimationState.WALK)
                && !isSleeping() && !isPassenger() && !isChairSeated() && !chairRise.on(tickCount) && !isInWaterOrBubble() && !onClimbable()
                && !isRunning() && !isCombatReady() && !showsShieldUp() && getBuildLoad() == null && loadUpSince < 0
                && shortMove == null && greeted() == null && !isPreviewingAnimation() && getMocapClip() == 0
                && downSeconds() == 0 && registeredAnimation() == null && usesBaseVillagerRig()
                && !this.entityData.get(WATCHES_TALK);
    }

    /** Server, for {@code /villager walkstyle}: walks like this until the game is closed; null: its own way again. */
    @Nullable private com.alex.test.animation.WalkStyle walkStyleTried;
    @Nullable private Profession walkStyleJob;
    /** How often its way of walking is worked out again although its job is the same. */
    private static final int WALK_STYLE_CHECK = 200;

    public void tryWalkStyle(@Nullable com.alex.test.animation.WalkStyle style) {
        walkStyleTried = style;
        findWalkStyle();
    }

    /** Server: worked out from what is saved anyway (personality, id, job); sent only when it changes. */
    private void findWalkStyle() {
        Profession job = getProfession();
        walkStyleJob = job;
        int number = npcId == null ? getId() : npcId.hashCode();
        com.alex.test.animation.WalkStyle style = walkStyleTried != null ? walkStyleTried : !usesBaseVillagerRig()
                ? com.alex.test.animation.WalkStyle.PLAIN
                : com.alex.test.animation.WalkStyle.of(com.alex.test.ui.screen.DiaryTemper.of(personality(), job, number),
                        job == Profession.GUARD || job == Profession.CAPTAIN, job == Profession.CHILD, number).now(worried);
        byte place = (byte) (this.entityData.get(WALK_STYLE) & ~15 | style.ordinal());
        if (this.entityData.get(WALK_STYLE) != place) this.entityData.set(WALK_STYLE, place);
    }

    /** Ticks into lib_carry, by the walk's own clock; NaN while read_controller shows something else. The book follows the arm's clip. */
    private double carryStepTicks() {
        if (getAnimation() != VillagerAnimationState.LIB_CARRY || libraryMove != VillagerAnimationState.LIB_CARRY
                || isChairSeated() || renderedLibraryMove != libraryMoveNumber) return Double.NaN;
        return carryStep.follow(walkPhase(), com.alex.test.village.brain.LibraryMoves.ticks(VillagerAnimationState.LIB_CARRY, false));
    }

    /** It stopped walking with its book: arm and book go back to the clip's first frame as into a new move, and wait there. */
    private void stopCarryStep() {
        if (libraryMove != VillagerAnimationState.LIB_CARRY || !carryStep.hasStopped(walkPhase())) return;
        libraryBlend = BLEND;
        libraryMoveSeenTick = tickCount;
        libraryMoveNumber++;
    }

    /** {@code late} ticks after a reader's move began, how far on it is shown (as {@link #lateInMove}). */
    private double lateInLibraryMove(double late) {
        if (late <= 2) return 0;
        double speed = Math.max(0.1, workClipSpeed()), blend = libraryBlend / speed;
        double length = com.alex.test.village.brain.LibraryMoves.ticks(libraryMove, librarySeated) / speed;
        if (late < blend) return late;
        return com.alex.test.village.brain.LibraryMoves.shown(libraryMove).isLibraryLoop() ? blend + (late - blend) % length
                : Math.min(late, blend + length - 2);
    }

    /** Client: the bones show the reader's running move; not yet on the first frame or two of one while they are only replayed. */
    public boolean isLibraryMovePosed() {
        return libraryMove != null && renderedLibraryMove == libraryMoveNumber;
    }

    /** Client: a number of its own for every move of a reader this client has seen begin. */
    public int libraryMoveNumber() { return libraryMoveNumber; }

    public int libraryBlend() { return libraryBlend; }

    /** Client: ticks since the reader's running move began on screen, its blend in ({@link #libraryBlend}) included. */
    public float libraryMoveTicks(float partialTick) {
        return (float) ((tickCount + partialTick - libraryMoveStart) * workClipSpeed());
    }

    /** Client: clip ticks into the reader's running move by the tick it came in, drawn or not; below 0 while it blends in. */
    public double libraryClipTicks() {
        return (tickCount - libraryMoveSeenTick) * workClipSpeed() - libraryBlend;
    }

    /** Client: clip ticks into the running Builder clip; below 0 while it still blends in. */
    public float builderClipTicks(float partialTick) {
        return workClipTicks(partialTick) - builderBlend;
    }

    /** Client: the running Builder clip took the block straight from his arms. */
    public boolean builderClipFromCarry() {
        return builderClipFromCarry;
    }

    /** Client: the block that has just gone into its cell, the cell, and until when (tickCount) it is still drawn there. */
    @Nullable private BlockState landedLoad;
    @Nullable private BlockPos landedCell;
    private int landedUntil;
    /** The real block shows only once its piece of the world has been redrawn, some frames after it was set. */
    private static final int BUILDER_LANDED_TICKS = 6;

    /** Client: his block has reached {@code cell}; from now it stays there a moment, whatever he goes on to do. */
    public void noteBuildLanding(BlockState load, BlockPos cell) {
        landedLoad = load;
        landedCell = cell;
        landedUntil = tickCount + BUILDER_LANDED_TICKS;
    }

    /** Client: the cell where the block he has just put in place is still drawn; null for none. */
    @Nullable
    public BlockPos landedBuildCell() {
        return landedCell != null && tickCount <= landedUntil ? landedCell : null;
    }

    @Nullable
    public BlockState landedBuildLoad() { return landedLoad; }

    /**
     * Client: how far the load's own bone has come into the Builder's arms, 0 to 1. It glides there from the last block's
     * cell while the carry blends in, up to a block and a half in front of him.
     */
    public float builderCarrySettled(float partialTick) {
        return loadUpSince < 0 ? 0f : Mth.clamp((tickCount + partialTick - loadUpSince - 16f) / 8f, 0f, 1f);
    }

    /** Client: how much of the load in the Builder's arms shows, 0 to 1: it comes up once the arms are nearly there. */
    public float builderCarryShown(float partialTick) {
        return loadUpSince < 0 ? 0f : Mth.clamp((tickCount + partialTick - loadUpSince - 5f) / 4f, 0f, 1f);
    }
    /** Client: tickCount when chop_controller last restarted its clip from frame zero. */
    private int workClipStartTick;
    private int renderedProfessionPreviewSequence = -1;
    private int professionPreviewIndex;
    private int professionPreviewTicks;
    @Nullable private Vec3 professionPreviewPosition;
    private float professionPreviewYaw;
    /** A preview pinned to one clip (the bass preview), or null to cycle the profession's clips. */
    @Nullable private VillagerAnimationState professionPreviewOnly;
    /** The bass preview's recording: ticks until it starts again, or -1 for no music. */
    private int previewMusicTicks = -1;

    /** Items carried by this NPC (logs, loot, etc.). */
    private InventoryManager inventory = new InventoryManager();
    private final NpcUiInteractionHandler uiInteraction = new NpcUiInteractionHandler();
    private List<ProfessionSkill> professionSkills = List.of();
    private boolean professionSkillsInitialized;
    /** One-shot level used when a nomad is assigned a profession it did not roll. */
    @Nullable private Integer pendingAssignedProfessionLevel;
    @Nullable private PendingProfessionChange pendingProfessionChange;
    private boolean loadedFromSave;

    /**
     * Persistent scratch space for the {@link com.alex.test.village.brain.VillagerBrain}
     * (needs, profession). The brain reads it on bind and writes it periodically;
     * this entity just stores it through save/load.
     */
    private CompoundTag brainData = new CompoundTag();

    /** This villager's job. Assigned by profession-token items; NONE by default. Synced to client. */

    /** Persistent owning-village identity; null only for legacy/unassigned NPCs. */
    @Nullable
    private VillagerVillageLink villageLink;
    /** Game time before which a failed brain write on save is not logged again (once in 5 minutes). */
    private long saveFlushQuietUntil;
    /**
     * Game time of this body's last server tick, by Minecraft or by FarAwake. The only proof the
     * body moved this tick: FarAwake ticks a far body only when this is not this tick, and the
     * walk goes on only when it is.
     */
    private long bodyTickTime = Long.MIN_VALUE;

    /**
     * Temporary movement assist for stairs.
     *
     * <p>The custom village graph stores every surface as an integer feet-Y node.
     * On stair blocks that can make Minecraft's move control decide to jump toward the
     * next node even though the collision shape is already a smooth half-step.
     * MoveToCommand enables this assist only while the current/next waypoint is a
     * stair, so normal block climbing still behaves like vanilla.
     */
    private int stairStepAssistTicks = 0;

    /**
     * Round 6 of the walking-feel plan: the pace MoveToCommand asks for over
     * the last blocks of a walk (1 = full), and the tick it last asked. Unasked
     * for two ticks, it no longer applies.
     */
    private float walkEndEase = 1.0F;
    private int walkEndEaseTick = Integer.MIN_VALUE / 2;

    /** The ladder column currently selected by MoveToCommand, if any. */
    @Nullable private BlockPos ladderClimbTarget;
    /** Vanilla's cap on sliding down a ladder. */
    private static final double LADDER_SLIDE_SPEED = com.alex.test.village.LadderSlide.LIMIT;
    private final CancellableJumpControl cancellableJumpControl;

    // -------------------------------------------------------------------------

    /**
     * Whether this NPC is a resident of the village that owns its chunk.
     *
     * <p>Not everything wearing the villager rig belongs to the village.
     * Mayors are attached to a Town Hall rather than the population, and
     * visitors are passing through; both would otherwise be adopted by
     * {@code VillageManager}'s discovery scan, which collects every
     * {@code NpcEntity} in the graph bounds. Subclasses that are not residents
     * override this, so a new one only has to say so in a single place instead
     * of being remembered at each scan site.
     */
    public boolean isVillageMember() {
        return !isPreviewPuppet() && !isWaitingSettler();
    }

    /**
     * A villager a command spawned to show an animation or an icon. They are
     * frozen with vanilla's NoAI, so one taken in as a resident never walked:
     * a mocap villager from before a reload, its clip unsaved, was adopted,
     * named and sent for food it could not take a step towards.
     */
    public boolean isPreviewPuppet() {
        if (isProfessionAnimationPreview() || getMocapClip() > 0) return true;
        Set<String> tags = getTags();
        return tags.contains(MOCAP_PREVIEW_TAG)
                || tags.contains(THOUGHT_PREVIEW_TAG)
                || tags.contains(CHAIR_PREVIEW_TAG);
    }

    /** Entity tag on a villager waiting for its generated village to wake up. */
    public static final String WAITING_SETTLER_TAG = "dynamicvillages.waiting_settler";

    /**
     * Spawned in place of a vanilla villager in a generated village that is not
     * a Dynamic Village yet. It belongs to nothing until that village wakes up
     * and takes it in; until then no other village may adopt it, which the
     * relink fallback would otherwise do for any villager with no village.
     */
    public boolean isWaitingSettler() {
        return getTags().contains(WAITING_SETTLER_TAG);
    }

    public NpcEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.moveControl = new LadderAwareMoveControl();
        this.cancellableJumpControl = new CancellableJumpControl(this);
        this.jumpControl = cancellableJumpControl;
        setPathfindingMalus(PathType.WATER, 8.0F);
        setPathfindingMalus(PathType.WATER_BORDER, 4.0F);
    }

    /** Round 6: a walk builds up to full pace over this many ticks... */
    private static final int   EASE_START_TICKS = 8;
    /** ...from this share of it. */
    private static final float EASE_START_SLOWEST = 0.5F;
    /** Round 6: stopped this long, the next walk starts gently again. */
    private static final int   EASE_RESTART_TICKS = 5;
    /** Round 6: turning more than this in a tick slows the villager... */
    private static final float EASE_TURN_FROM = 30.0F;
    /** ...down to its slowest at this. */
    private static final float EASE_TURN_FULL = 90.0F;
    private static final float EASE_TURN_SLOWEST = 0.5F;
    /** Round 6: walking pace (VillagerModel.WALK_SPEED 0.55, 0.59 on a road) and below eases; runs (0.6 and up) do not. */
    private static final double EASE_MAX_SPEED_MODIFIER =
            com.alex.test.village.villagers.cartographer.CartographerSwitch.ON ? 0.595 : 0.575;

    /** Round 6: see {@link #walkEndEase}. Asked for every tick of a walk's last blocks. */
    public void setWalkEndEase(float pace) {
        walkEndEase = pace;
        walkEndEaseTick = tickCount;
    }

    private final class LadderAwareMoveControl extends MoveControl {
        /** Ticks before another early running hop may start. */
        private int earlyHopCooldown;
        /** Round 6: ticks into the current walk, up to EASE_START_TICKS, and the last tick it moved. */
        private int easeMovingTicks;
        private int easeLastMoveTick = Integer.MIN_VALUE / 2;

        private LadderAwareMoveControl() {
            super(NpcEntity.this);
        }

        @Override
        public void setWantedPosition(double x, double y, double z, double speed) {
            // Every walk passes through here -- path following, ladders, the
            // short steering moves -- so a sad villager's SAD_WALK_PACE is
            // applied once, here. (Applied in tick() it only reached ladders:
            // off a ladder tick() hands over to vanilla, which sets the speed
            // itself from speedModifier.)
            super.setWantedPosition(x, y, z, speed * NpcEntity.this.sadWalkPace());
            // Vanilla leaves MOVE_TO in JUMPING until the mob lands. A planned
            // ladder segment can be airborne for many rungs, so keep steering.
            if (ladderClimbTarget != null
                    || level().getBlockState(blockPosition()).is(Blocks.LADDER)
                    || com.alex.test.village.Hatches.isOverLadder(level(), blockPosition())) {
                operation = Operation.MOVE_TO;
            }
        }

        @Override
        public void tick() {
            if (ladderClimbTarget == null
                    && !level().getBlockState(blockPosition()).is(Blocks.LADDER)) {
                if (operation == Operation.STRAFE) {
                    strafeAsAsked();
                    return;
                }
                boolean wasMoveTo = operation == Operation.MOVE_TO;
                float yawBefore = NpcEntity.this.getYRot();
                if (earlyHopCooldown > 0) earlyHopCooldown--;
                super.tick();
                if (wasMoveTo && operation == Operation.JUMPING
                        && (isOpenTrapdoorOnlyJump() || isShutGateOnlyJump())) {
                    operation = Operation.WAIT;
                    cancellableJumpControl.cancel();
                } else if (wasMoveTo && operation != Operation.JUMPING && earlyHopCooldown == 0
                        && RunningHop.shouldJumpEarly(NpcEntity.this, wantedX, wantedY, wantedZ)) {
                    // Running at a one-block step: up and over it from a few strides
                    // out instead of into its face (RunningHop).
                    cancellableJumpControl.jump();
                    operation = Operation.JUMPING;
                    earlyHopCooldown = RunningHop.COOLDOWN_TICKS;
                }
                if (wasMoveTo) easeWalk(yawBefore);
                return;
            }
            if (operation != Operation.MOVE_TO) {
                NpcEntity.this.setSpeed(0.0F);
                return;
            }
            operation = Operation.WAIT;
            double dx = wantedX - NpcEntity.this.getX();
            double dz = wantedZ - NpcEntity.this.getZ();
            if (WalkFeel.ladderFace && faceLadderWhileCentring(dx, dz)) return;
            if (dx * dx + dz * dz < 0.01) {
                NpcEntity.this.setSpeed(0.0F);
                return;
            }
            float yaw = (float) (Mth.atan2(dz, dx) * 180.0 / Math.PI) - 90.0F;
            NpcEntity.this.setYRot(rotlerp(NpcEntity.this.getYRot(), yaw, 90.0F));
            NpcEntity.this.setSpeed((float) (speedModifier
                    * NpcEntity.this.getAttributeValue(Attributes.MOVEMENT_SPEED)));
            // The normal MOVE_TO controller treats a ladder's collision shape
            // as a block to jump over, which interrupts steering at entrances.
        }

        /** Walk spins round 1: nearer the rung's middle than this, no sideways nudge. */
        private static final double LADDER_FACE_DEAD_BAND = 0.03;
        /** The most the nudge toward the rung's middle moves the villager per tick, in blocks. */
        private static final double LADDER_FACE_NUDGE = 0.05;
        /** How fast the villager turns to face the ladder when it gets on, degrees per tick. */
        private static final float LADDER_FACE_TURN = 45.0F;

        /**
         * Walk spins round 1 (2026-10-17): aimed at the rung's own column, the
         * villager faces the ladder and is nudged toward the column's middle
         * instead of being turned toward it. The old steering set the yaw to
         * point at the middle every tick, up to 90 degrees a tick, so a
         * villager a hair past the middle spun round and back while climbing:
         * about a quarter of all the spins the {@code [WalkBack]} log counted.
         * The nudge sets the sideways velocity outright, a fraction of the
         * distance, so it closes in without overshooting. Returns false when
         * the aim is off the rung's column (stepping onto or off the ladder,
         * the exit landing), which keeps the old steering for that.
         */
        private boolean faceLadderWhileCentring(double dx, double dz) {
            BlockPos rung = ladderClimbTarget;
            if (rung == null) return false;
            if (Mth.floor(wantedX) != rung.getX() || Mth.floor(wantedZ) != rung.getZ()) return false;
            BlockState state = level().getBlockState(rung);
            if (!state.is(Blocks.LADDER)) return false;
            Direction wall = state.getValue(LadderBlock.FACING).getOpposite();
            NpcEntity.this.setYRot(rotlerp(NpcEntity.this.getYRot(), wall.toYRot(), LADDER_FACE_TURN));
            NpcEntity.this.setSpeed(0.0F);
            Vec3 motion = getDeltaMovement();
            double dist = Math.sqrt(dx * dx + dz * dz);
            if (dist < LADDER_FACE_DEAD_BAND) {
                setDeltaMovement(motion.x * 0.5, motion.y, motion.z * 0.5);
            } else {
                double push = Math.min(LADDER_FACE_NUDGE, dist * 0.3);
                setDeltaMovement(dx / dist * push, motion.y, dz / dist * push);
            }
            return true;
        }

        /**
         * Round 6 of the walking-feel plan: walking pace eases in and out like
         * a person's. Vanilla starts at full pace, takes a corner at full pace
         * however sharp, and stops dead. Here the villager builds up to pace
         * over its first EASE_START_TICKS of a walk, slows while it turns
         * sharply, and slows over the last blocks of a walk (MoveToCommand
         * asks for that, through {@link #setWalkEndEase}).
         *
         * <p>Only the forward push is scaled, after vanilla has set it; the
         * steering and every jump are vanilla's. Runs, chases and flights keep
         * their pace, and so do a jump, a stair climb, water and the air,
         * where pace decides whether a step is cleared.
         */
        private void easeWalk(float yawBefore) {
            int now = NpcEntity.this.tickCount;
            if (now - easeLastMoveTick > EASE_RESTART_TICKS) easeMovingTicks = 0;
            easeLastMoveTick = now;
            if (easeMovingTicks < EASE_START_TICKS) easeMovingTicks++;
            if (!WalkFeel.ease || operation == Operation.JUMPING) return;
            if (speedModifier > EASE_MAX_SPEED_MODIFIER) return;
            if (!onGround() || isInWaterOrBubble() || stairStepAssistTicks > 0) return;

            float start = EASE_START_SLOWEST
                    + (1.0F - EASE_START_SLOWEST) * easeMovingTicks / (float) EASE_START_TICKS;
            float turned = Math.abs(Mth.wrapDegrees(getYRot() - yawBefore));
            float turn = turned <= EASE_TURN_FROM ? 1.0F
                    : 1.0F - (1.0F - EASE_TURN_SLOWEST)
                    * Math.min(1.0F, (turned - EASE_TURN_FROM) / (EASE_TURN_FULL - EASE_TURN_FROM));
            float end = now - walkEndEaseTick <= 2 ? walkEndEase : 1.0F;
            float pace = Math.min(start, Math.min(turn, end));
            if (pace < 1.0F) setZza(zza * pace);
        }

        /**
         * Vanilla's STRAFE without its walkable check. That check probes a spot
         * level with the mob's feet and turned 90 degrees from the step -- beside
         * the mob, not behind it -- and anything there short of plain floor (the
         * slab or stair it stands on, a fence beside it) turns the step into a walk
         * forward. The archer backing off a mob mid-draw, the only strafe here,
         * walked into the mob instead; it checks the ground behind it itself.
         */
        private void strafeAsAsked() {
            NpcEntity.this.setSpeed((float) (speedModifier
                    * NpcEntity.this.getAttributeValue(Attributes.MOVEMENT_SPEED)));
            NpcEntity.this.setZza(strafeForwards);
            NpcEntity.this.setXxa(strafeRight);
            operation = Operation.WAIT;
        }

        /**
         * Vanilla MOVE_TO also jumps whenever the cell the mob's centre is in
         * has a collision shape reaching above its feet. An open trapdoor's
         * shape reaches the top of the cell, but it is only a thin plate on
         * one edge, so villagers walking beside a wall of open trapdoors hop
         * for nothing. True when that was the only reason for the jump, not a
         * real step up to the wanted position.
         */
        private boolean isOpenTrapdoorOnlyJump() {
            BlockState state = level().getBlockState(blockPosition());
            if (!(state.getBlock() instanceof TrapDoorBlock) || !state.getValue(TrapDoorBlock.OPEN)) {
                return false;
            }
            double dx = wantedX - NpcEntity.this.getX();
            double dz = wantedZ - NpcEntity.this.getZ();
            double dy = wantedY - NpcEntity.this.getY();
            boolean stepUp = dy > NpcEntity.this.maxUpStep()
                    && dx * dx + dz * dz < Math.max(1.0F, NpcEntity.this.getBbWidth());
            return !stepUp;
        }

        /**
         * Vanilla MOVE_TO also jumps out of any block whose collision reaches
         * above the feet, sparing doors and fences but not fence gates. A gate
         * shut on a villager standing in it, or one it pressed against, made it
         * hop, and the hop cannot clear the gate's bar. True when that was the
         * only reason, not a real step up to the wanted position.
         */
        private boolean isShutGateOnlyJump() {
            BlockState state = level().getBlockState(blockPosition());
            if (!(state.getBlock() instanceof FenceGateBlock) || state.getValue(FenceGateBlock.OPEN)) {
                return false;
            }
            double dx = wantedX - NpcEntity.this.getX();
            double dz = wantedZ - NpcEntity.this.getZ();
            double dy = wantedY - NpcEntity.this.getY();
            boolean stepUp = dy > NpcEntity.this.maxUpStep()
                    && dx * dx + dz * dz < Math.max(1.0F, NpcEntity.this.getBbWidth());
            if (!stepUp) logGateHop("hop cancelled inside a shut gate", blockPosition());
            return !stepUp;
        }
    }

    /** Lets the move control take back a jump it just asked for. */
    private static final class CancellableJumpControl extends JumpControl {
        private CancellableJumpControl(NpcEntity npc) {
            super(npc);
        }

        void cancel() {
            jump = false;
        }
    }

    /**
     * Called by the custom movement command when the current route segment touches
     * a stair block. This lets the NPC step along stairs instead of doing a small
     * jump on every Y-changing stair waypoint.
     */
    public void enableStairStepAssist(int ticks) {
        stairStepAssistTicks = Math.max(stairStepAssistTicks, ticks);
    }

    /** Ends the stair assist at once, for a step off the stairs that needs a real jump. */
    public void cancelStairStepAssist() {
        stairStepAssistTicks = 0;
    }

    public void setLadderClimbTarget(@Nullable BlockPos rung) {
        ladderClimbTarget = rung;
    }

    /**
     * True while the walker is driving a ladder leg: climbing, coming down,
     * or stepping off the top or bottom rung. Set only by MoveToCommand.
     */
    public boolean isOnLadderLeg() {
        return ladderClimbTarget != null;
    }

    /**
     * On a ladder with nothing steering it (its route is gone, it eats, it plans anew) a villager slides at
     * {@link com.alex.test.village.LadderSlide#LIMIT} ({@link WalkFeel#ladderSlide}). The limit in
     * {@link #onClimbable} alone does not hold: Minecraft has read the speed before it asks, and writes that one back.
     */
    @Override
    public void travel(Vec3 travelVector) {
        Vec3 motion = getDeltaMovement();
        if (motion.y < com.alex.test.village.LadderSlide.LIMIT && WalkFeel.ladderSlide && !level().isClientSide
                && ladderClimbTarget == null && !onGround() && !isInWaterOrBubble() && feetOnLadder()) {
            setDeltaMovement(motion.x, com.alex.test.village.LadderSlide.held(motion.y), motion.z);
        }
        super.travel(travelVector);
    }

    /** Its feet are in a ladder's block, or in a hatch over one. */
    private boolean feetOnLadder() {
        BlockPos feet = blockPosition();
        return level().getBlockState(feet).is(Blocks.LADDER) || com.alex.test.village.Hatches.isOverLadder(level(), feet);
    }

    @Override
    public boolean onClimbable() {
        // Vanilla adds an upward push on ladder collision even after a planned
        // climb has reached its rung. MoveToCommand owns ladder velocity so it
        // can stop at the selected exit; walking past a ladder stays level.
        BlockPos feet = blockPosition();
        if (!level().isClientSide && (level().getBlockState(feet).is(Blocks.LADDER)
                || com.alex.test.village.Hatches.isOverLadder(level(), feet))) {
            // Keep vanilla's fall protection, though. A route cancelled mid-climb
            // (eating, a UI, a stuck re-path) clears the climb target, and the
            // villager used to free-fall the whole shaft and take damage below.
            resetFallDistance();
            Vec3 motion = getDeltaMovement();
            if (motion.y < LADDER_SLIDE_SPEED) {
                setDeltaMovement(motion.x, LADDER_SLIDE_SPEED, motion.z);
            }
            return false;
        }
        return super.onClimbable();
    }

    /**
     * Client glide toward each server position update, in ticks. Vanilla uses 3,
     * the same as the 3-tick update interval, so the glide ends the moment the
     * next update is due. When the server and client tick clocks drift into step,
     * an update gets handled a tick late: every walking villager stood still for
     * that tick, then hurried to catch up, all at once. One spare tick lets the
     * late update land mid-glide instead. Walking speed stays even: with updates
     * every 3 ticks the glide settles at exactly one tick of travel per tick.
     */
    private static final int CLIENT_LERP_STEPS = 4;

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps) {
        super.lerpTo(x, y, z, yRot, xRot, Math.max(steps, CLIENT_LERP_STEPS));
    }

    // -------------------------------------------------------------------------
    // Navigation: Minecraft's own, which every mob must have, knows no way here
    // -------------------------------------------------------------------------

    /**
     * Villagers walk by the village's map ({@link VillagerModel}), never by this (12-30): it looks for no way at all.
     * Only Minecraft's lead asks it, every tick, for somebody led on one: they go straight after whoever holds it.
     */
    @Override
    protected PathNavigation createNavigation(Level level) {
        return new GroundPathNavigation(this, level) {
            @Override
            @Nullable
            protected Path createPath(Set<BlockPos> targets, int regionOffset, boolean offsetUpward, int accuracy, float followRange) {
                return null;
            }

            /** Minecraft asks this at every stroke in the water: with no it throws them right out of it (0.3 up instead of 0.04). */
            @Override
            public boolean canFloat() {
                return true;
            }

            @Override
            public boolean moveTo(double x, double y, double z, double speed) {
                if (!isLeashed()) return false;
                if (position().distanceToSqr(x, y, z) > 0.01) getMoveControl().setWantedPosition(x, y, z, speed);
                return true;
            }
        };
    }

    // -------------------------------------------------------------------------
    // No AI — puppet has zero autonomous behaviour.
    // -------------------------------------------------------------------------

    @Override
    protected void registerGoals() {
        // Intentionally empty.
    }

    /**
     * Vanilla turns a standing mob's body towards where its head points once the
     * head has been still for half a second. A guard looking around turns only its
     * head (the clip draws it; {@code yHeadRot} is its real view direction), so the
     * body stays put for those clips instead of swinging round after the head.
     */
    @Override
    protected BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                // A rancher at an animal is turned to it by RanchStepUp: shown as it turns there (as fast),
                // not half a second later by vanilla's rule.
                // A druid at its work is turned to it the same way (DruidActivity.face).
                // The Builder to the cell he works on (BuilderPoses.hold).
                // The Teacher to his class, a child or his lectern (TeacherActivity.hold).
                // So is a miner at the block it digs (MinerActivity.squareUp): its swings meet the rock straight ahead.
                // The enchanter to its table or shelf (EnchanterActivity, CraftingStation.face): its book hangs over it.
                // Two who talk to each other (TalkActor.faceEachOther).
                // The cleric to whom he throws at or tends, and that one across him (Tending): the clips are made for that corner.
                // A reader to the shelf, and round to the room with its book (LibraryActivity.hold).
                // A farmer to the tile, plant, fruit, composter or water he works at (FarmerStand).
                if (isMinerAtRock() || farmShowKind() != null || isAtAnimal() || getAnimation().isDruidWork() || getAnimation().isBuilderWork()
                        || getAnimation().isLibraryMove() && !isPassenger() && (getAnimation() != VillagerAnimationState.LIB_CARRY || isStandingStill())
                        || getAnimation().isTalk() && !isPassenger()
                                && com.alex.test.village.social.TalkManner.faces(entityData.get(TALK_STYLE))
                        || getAnimation().isBedsideMove() && !isPassenger()
                        || getAnimation().isTeacherWork() || getAnimation().isEnchanterWork() || getAnimation().isSculptMove() || isInCare(getAnimation()) && !isPassenger()
                        || (shortMove != null || shortTicks > 0 || turnsToGreet()) && !isPassenger()
                        // Crafting, cooking, forging, felling, drawing a map, a shot, a blow, a spell (isAimedWork).
                        // On the move Minecraft's rule turns the body at once already.
                        || getAnimation().isAimedWork() && isStandingStill() && !isPassenger()) {
                    setYBodyRot(Mth.approachDegrees(yBodyRot, getYRot(), 25.0F));
                    return;
                }
                // Getting ready for bed: turned to the bed, then round to the hop (GoHomeActivity). A client draws
                // that turn by its own clock (drawBedReadyTurn says why); the server's body is where it was put.
                if ((getAnimation().isBedReady() || getAnimation().isBedOn()) && !isPassenger()) {
                    if (level().isClientSide) drawBedReadyTurn();
                    else setYBodyRot(getYRot());
                    return;
                }
                if (isLookingAround()) {
                    setYBodyRot(getYRot());
                    return;
                }
                float before = yBodyRot;
                super.clientTick();
                if (level().isClientSide) easeDrawnBodyTurn(before);
            }
        };
    }

    /**
     * Round 4 of the walking-feel plan, drawing only. While walking, vanilla
     * draws the body facing straight down the way the villager moves, so every
     * turn the server makes (up to 90 degrees a tick) is drawn as a snap, and a
     * quick turn and back as a spin. Here the drawn body turns toward that way
     * at no more than {@link WalkFeel#drawnTurnDegrees} a tick. Movement goes
     * by the server's facing and is untouched; standing villagers, clips other
     * than the walk, seats and rides keep vanilla's rule. {@code /walkfeel turn}.
     */
    private void easeDrawnBodyTurn(float before) {
        float most = WalkFeel.drawnTurnDegrees;
        if (most <= 0.0F || most >= 180.0F) return;
        // The walk loop plays from movement, under IDLE as often as WALK: the
        // server sets WALK only for a bard playing on the move. Any other state
        // is a clip of its own (an aim, a swing, a gesture) that keeps its facing,
        // and so does a raised shield.
        VillagerAnimationState anim = getAnimation();
        if ((anim != VillagerAnimationState.IDLE && anim != VillagerAnimationState.WALK
                && anim != VillagerAnimationState.BUTCHER_LEAD_WALK && anim != VillagerAnimationState.LIB_CARRY)
                || showsShieldUp() || isPassenger() || isChairSeated()
                || getMocapClip() > 0 || isProfessionAnimationPreview()) {
            return;
        }
        double dx = getX() - xo;
        double dz = getZ() - zo;
        if (dx * dx + dz * dz <= 2.5E-7) return;
        yBodyRot = Mth.approachDegrees(before, yBodyRot, most);
        yHeadRot = Mth.rotateIfNecessary(yHeadRot, yBodyRot, getMaxHeadYRot());
    }

    /** Hardly moved this tick, as {@link #easeDrawnBodyTurn} reckons it. */
    private boolean isStandingStill() {
        double dx = getX() - xo, dz = getZ() - zo;
        return dx * dx + dz * dz <= 2.5E-7;
    }

    /** A rancher working on an animal, or a butcher at its work (ButcherMoves turns it). */
    private boolean isAtAnimal() {
        VillagerAnimationState anim = getAnimation();
        return anim.isRanchWork() || anim.isButcherWork() && anim != VillagerAnimationState.BUTCHER_LEAD_WALK;
    }

    /** A miner swinging at a block, or setting cobblestone in a hole ({@link MinerSwing}). */
    public boolean isMinerAtRock() {
        return getAnimation() == VillagerAnimationState.MINE && (getProfession() == Profession.MINER || getProfession() == Profession.RELIC_HUNTER);
    }

    /** Playing the guard-post look-around clip. */
    public boolean isLookingAround() {
        return getAnimation() == VillagerAnimationState.LOOK_AROUND;
    }

    /** Prevent natural despawn — NPCs are managed by VillagerModel, never auto-removed. */
    @Override
    public boolean requiresCustomPersistence() {
        return true;
    }

    /** NPCs don't push each other — prevents mutual nav-blocking in narrow corridors. */
    @Override
    public boolean isPushable() {
        if (downSeconds() != 0) return false;
        return false;
    }

    /** Nobody gives way, so a golem on its way to a game would never get past the ones who look on. */
    @Override
    protected void doPush(net.minecraft.world.entity.Entity other) {
        // Somebody on the ground does not shove the golem that takes him up.
        if (downSeconds() != 0 && other instanceof net.minecraft.world.entity.animal.IronGolem) return;
        if (level().isClientSide || !com.alex.test.village.golem.day.GolemGame.goesThrough(other)) super.doPush(other);
    }

    // -------------------------------------------------------------------------
    // Inventory
    // -------------------------------------------------------------------------

    public InventoryManager getInventory() {
        inventory.setOwner(villageLink == null ? null
                : new com.alex.test.village.tokens.VillageTokenBinding(
                        villageLink.villageId(), level().dimension().location().toString()));
        return inventory;
    }

    public CompoundTag getBrainData() { return brainData; }

    public NpcUiInteractionHandler uiInteraction() { return uiInteraction; }

    public void markUiOpened(ServerPlayer player) {
        uiInteraction.markOpened(this, player);
    }

    public void clearUiInteractionLock() {
        uiInteraction.clear();
    }

    public record PendingProfessionChange(UUID playerId, InteractionHand hand, Profession target) {}

    public void beginProfessionChange(ServerPlayer player, InteractionHand hand, Profession target) {
        pendingProfessionChange = new PendingProfessionChange(player.getUUID(), hand, target);
    }

    @Nullable
    public PendingProfessionChange pendingProfessionChange(ServerPlayer player) {
        return pendingProfessionChange != null
                && pendingProfessionChange.playerId().equals(player.getUUID())
                ? pendingProfessionChange : null;
    }

    public boolean hasPendingProfessionChange() {
        if (pendingProfessionChange == null) return false;
        if (level() instanceof ServerLevel serverLevel) {
            ServerPlayer player = serverLevel.getServer().getPlayerList()
                    .getPlayer(pendingProfessionChange.playerId());
            if (player == null || !(player.containerMenu instanceof VillagerMenu menu)
                    || !menu.isForNpc(this)) {
                pendingProfessionChange = null;
            }
        }
        return pendingProfessionChange != null;
    }

    public void cancelProfessionChange(ServerPlayer player) {
        if (pendingProfessionChange(player) != null) pendingProfessionChange = null;
    }

    public Profession getProfession() { return Profession.fromNetworkId(this.entityData.get(PROFESSION_DATA)); }
    public void setProfession(Profession p) {
        Profession previous = getProfession();
        this.entityData.set(PROFESSION_DATA, p.ordinal());
        if (!level().isClientSide) getInventory();
        if (level() instanceof ServerLevel serverLevel) {
            if (p == Profession.LUMBERJACK && this.entityData.get(LUMBERJACK_SKIN) < 0) {
                this.entityData.set(LUMBERJACK_SKIN, LumberjackSkinSequence.nextSkin(serverLevel));
            } else if (previous == Profession.LUMBERJACK && p != Profession.LUMBERJACK) {
                this.entityData.set(LUMBERJACK_SKIN, -1);
            }
            if (p == Profession.FARMER && this.entityData.get(FARMER_SKIN) < 0) {
                this.entityData.set(FARMER_SKIN, FarmerSkinSequence.nextSkin(serverLevel));
            } else if (previous == Profession.FARMER && p != Profession.FARMER) {
                this.entityData.set(FARMER_SKIN, -1);
            }
            if (p == Profession.BARD && this.entityData.get(BARD_SKIN) < 0) {
                this.entityData.set(BARD_SKIN, BardSkinSequence.nextSkin(serverLevel));
            } else if (previous == Profession.BARD && p != Profession.BARD) {
                this.entityData.set(BARD_SKIN, -1);
            }
            if (p == Profession.MINER && this.entityData.get(MINER_SKIN) < 0) {
                this.entityData.set(MINER_SKIN, MinerSkinSequence.nextSkin(serverLevel));
            } else if (previous == Profession.MINER && p != Profession.MINER) {
                this.entityData.set(MINER_SKIN, -1);
            }
            // A new job starts clean: dirt only shows on skins that have a dirty
            // twin, and an ex-farmer would otherwise carry it unseen forever.
            if (previous != p) setDirt(0f);
            // Its place at a Dig Site goes to the next Relic Hunter at once.
            if (previous == Profession.RELIC_HUNTER && p != Profession.RELIC_HUNTER) {
                com.alex.test.village.villagers.relichunter.DigSites.release(getNpcId());
            }
        }
        if (!level().isClientSide && professionSkillsInitialized) {
            ensureAssignedProfessionSkill();
        }
    }

    public int getLumberjackSkin() { return this.entityData.get(LUMBERJACK_SKIN); }

    public int getFarmerSkin() { return this.entityData.get(FARMER_SKIN); }

    public int getBardSkin() { return this.entityData.get(BARD_SKIN); }

    public int getMinerSkin() { return this.entityData.get(MINER_SKIN); }

    /** The newcomer who moved in as this villager; they keep the face the Village Board showed. Null for everybody else. */
    @Nullable
    public com.alex.test.village.letters.Newcomer cameAs() {
        int id = this.entityData.get(CAME_AS);
        return id >= 0 && id < com.alex.test.village.letters.Newcomer.values().length
                ? com.alex.test.village.letters.Newcomer.values()[id] : null;
    }

    public void setCameAs(@Nullable com.alex.test.village.letters.Newcomer who) {
        this.entityData.set(CAME_AS, who == null ? -1 : who.ordinal());
    }

    /**
     * A villager made on this computer and never put in a world (the Mayor's Theme tab preview): wears its job's
     * stored skin {@code skin} (lumberjack, farmer, bard, miner), as the server would sync it. Not on the server.
     */
    public void setPreviewSkin(int skin) {
        if (!level().isClientSide) return;
        switch (getProfession()) {
            case LUMBERJACK -> this.entityData.set(LUMBERJACK_SKIN, skin);
            case FARMER -> this.entityData.set(FARMER_SKIN, skin);
            case BARD -> this.entityData.set(BARD_SKIN, skin);
            case MINER -> this.entityData.set(MINER_SKIN, skin);
            default -> { }
        }
    }

    /** A preview villager's animation clock (see {@link #getTick}); NaN for every villager in a world. */
    private double previewClock = Double.NaN;

    /**
     * A preview villager drawn in a window (the Theme tab): vanilla's window drawing always passes a whole tick, so
     * GeckoLib's clip would move only 20 times a second. The preview sets its clock with the frame's part of a tick.
     */
    public void setPreviewClock(double ticks) {
        previewClock = ticks;
    }

    /** GeckoLib's clock: the age in ticks, as its own default, or a preview villager's own clock. */
    @Override
    public double getTick(Object entity) {
        if (entity == this && !Double.isNaN(previewClock)) return previewClock;
        return ((net.minecraft.world.entity.Entity) entity).tickCount;
    }

    /** Server-side dirt, 0 to {@link DirtLevel#MAX}. Always 0 on the client; use {@link #getDirtStage}. */
    public float getDirt() { return dirt; }

    /** The synced {@link DirtLevel} stage, 0 (clean) to 4 (fully dirty). */
    public int getDirtStage() { return this.entityData.get(DIRT_STAGE); }

    /** Sets dirt, clamped to 0-100, and syncs the stage if it changed. Server only. */
    public void setDirt(float value) {
        if (level().isClientSide) return;
        dirt = DirtLevel.clamp(value);
        byte stage = (byte) DirtLevel.stageFor(dirt);
        if (stage != this.entityData.get(DIRT_STAGE)) this.entityData.set(DIRT_STAGE, stage);
    }

    public void addDirt(float amount) { setDirt(dirt + amount); }

    public FarmerDirt farmerDirt() { return farmerDirt; }

    /**
     * The face a farmer saved before skins were stored was already wearing:
     * the old renderer picked between the two female skins from the UUID hash.
     */
    private int legacyFarmerSkin() {
        return Math.floorMod(getUUID().hashCode(), 2);
    }

    public List<ProfessionSkill> getProfessionSkills() {
        ensureProfessionSkillsInitialized();
        return professionSkills;
    }

    /** Keep the level displayed in the profession slot in step with work XP. */
    public void setProfessionSkillLevel(Profession profession, int level) {
        if (level().isClientSide || this instanceof MayorEntity) return;
        ensureProfessionSkillsInitialized();
        // Called every sync for every villager; copy only when a level changes.
        for (int i = 0; i < professionSkills.size(); i++) {
            ProfessionSkill slot = professionSkills.get(i);
            if (slot.profession() != profession) continue;
            if (slot.level() != level) {
                List<ProfessionSkill> updated = new ArrayList<>(professionSkills);
                updated.set(i, new ProfessionSkill(profession, level));
                professionSkills = List.copyOf(updated);
            }
            return;
        }
    }

    /** Preserve the exact saved levels when a first-time assignment adds a starter kit. */
    public void restoreProfessionSkills(List<ProfessionSkill> skills) {
        professionSkills = List.copyOf(skills);
        professionSkillsInitialized = true;
    }

    /**
     * Carries a nomad's rolled skills into its newly created resident entity. A matching
     * assigned profession keeps that roll; an unrolled one is deliberately started at one.
     */
    public void inheritNomadProfessionSkills(List<ProfessionSkill> skills) {
        if (level().isClientSide || this instanceof MayorEntity) return;
        professionSkills = List.copyOf(skills);
        professionSkillsInitialized = true;
        pendingAssignedProfessionLevel = ProfessionSkills.MIN_LEVEL;
    }

    /** Safe migration point for legacy entities and the one-time initializer for new entities. */
    public void ensureProfessionSkillsInitialized() {
        if (level().isClientSide || this instanceof MayorEntity) return;
        if (!professionSkillsInitialized) {
            professionSkills = ProfessionSkills.rollInitial(
                    skillRandom(), VillagerJobManager.eligibleProfessions(),
                    loadedFromSave ? getProfession() : Profession.NONE);
            professionSkillsInitialized = true;
            if (!loadedFromSave) rollStartingIntelligence();
        }
        ensureAssignedProfessionSkill();
        ensureGivenName();
    }

    // -------------------------------------------------------------------------
    // Names
    // -------------------------------------------------------------------------

    /** Brain-data key of the villager's own name. */
    private static final String TAG_GIVEN_NAME = "GivenName";
    /** Set when a player chose the name (a name tag): it is kept as typed, one word or not. */
    private static final String TAG_NAME_CHOSEN = "GivenNameChosen";
    /** A name tag's name the villager arrived with (a renamed vanilla villager), used if free. */
    private static final String TAG_SUGGESTED_NAME = "SuggestedName";

    /** Whether the name has been checked against the world's name book since this entity loaded. */
    private boolean nameChecked;
    private static final org.slf4j.Logger NAMES_LOGGER = com.mojang.logging.LogUtils.getLogger();

    /**
     * Gives the villager (or Mayor) a first and last name of its own the first time it
     * is set up, and checks it once each time it loads (VillagerNameBook):
     * <ul>
     * <li>a one-word name from an older save keeps its first name and gets a last name;</li>
     * <li>a name another villager already holds (two villagers saved with one name before
     *     names were unique) is swapped for a new one, so the one loaded later is renamed.</li>
     * </ul>
     * Residents, villagers waiting to be taken in, and Mayors get names; travellers and
     * previews do not.
     */
    protected void ensureGivenName() {
        if (nameChecked || !(level() instanceof ServerLevel sl)) return;
        String name = givenName();
        if (name == null && !isVillageMember() && !isWaitingSettler() && !(this instanceof MayorEntity)) return;
        nameChecked = true;
        VillagerNameBook book = VillagerNameBook.get(sl.getServer());
        IntUnaryOperator random = getRandom()::nextInt;
        String old = name;
        if (name == null) {
            String suggested = brainData.getString(TAG_SUGGESTED_NAME).trim();
            if (!suggested.isEmpty() && book.isFreeFor(suggested, npcId)) {
                name = suggested;
                brainData.putBoolean(TAG_NAME_CHOSEN, true);
            }
        } else if (!brainData.getBoolean(TAG_NAME_CHOSEN) && !VillagerNames.hasLastName(name)) {
            name = book.withLastName(name, random);
        }
        if (name != null && !book.claim(name, npcId)) {
            NAMES_LOGGER.info("[Names] {} shares its name with another villager; renaming it", name);
            name = null;
            brainData.remove(TAG_NAME_CHOSEN);
        }
        if (name == null) {
            name = book.newName(random);
            book.claim(name, npcId);
        }
        brainData.remove(TAG_SUGGESTED_NAME);
        if (!name.equals(old)) {
            if (old != null) NAMES_LOGGER.info("[Names] {} is now called {}", old, name);
            brainData.putString(TAG_GIVEN_NAME, name);
        }
        showGivenName();
    }

    /**
     * A name for a villager about to be set up, from a vanilla name tag it already had.
     * Used only if no other villager holds it; otherwise it gets a name of its own.
     */
    public void suggestName(@Nullable Component name) {
        if (name == null || givenName() != null) return;
        String text = name.getString().trim();
        if (!text.isEmpty()) brainData.putString(TAG_SUGGESTED_NAME, text);
    }

    /**
     * A name tag used on a villager or the Mayor renames it, if no other villager has the
     * name. True when the click was handled (renamed or refused), false to carry on as
     * usual (not a named name tag, or a traveller, which vanilla name tags as any mob).
     */
    public boolean tryNameTag(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        Component tagName = held.get(DataComponents.CUSTOM_NAME);
        if (!held.is(Items.NAME_TAG) || tagName == null || !(level() instanceof ServerLevel sl)) return false;
        // Village claims round 7c: renaming a resident takes Friend or better in its village (Visitors only look).
        VillageManager claimed = player instanceof ServerPlayer ? resolveVillageManager(sl) : null;
        if (claimed != null && !com.alex.test.village.claims.ClaimLock.mayIn((ServerPlayer) player, claimed,
                com.alex.test.village.claims.ClaimLock.Act.USE)) {
            player.displayClientMessage(com.alex.test.Tr.c("chat.dynamicvillages.claim.rename_locked",
                    "Only people %s trusts may rename villagers here.", claimed.claim().ownerName()), true);
            return true;
        }
        ensureGivenName();
        String old = givenName();
        if (old == null) return false;
        String wanted = tagName.getString().trim().replaceAll("\\s+", " ");
        if (wanted.isEmpty()) return false;
        VillagerNameBook book = VillagerNameBook.get(sl.getServer());
        if (wanted.equals(old)) {
            player.displayClientMessage(Component.literal("Already called " + wanted), true);
            return true;
        }
        if (!book.isFreeFor(wanted, npcId)) {
            player.displayClientMessage(Component.literal("Another villager is already called " + wanted), true);
            return true;
        }
        book.release(old, npcId);
        book.claim(wanted, npcId);
        brainData.putString(TAG_GIVEN_NAME, wanted);
        brainData.putBoolean(TAG_NAME_CHOSEN, true);
        showGivenName();
        if (!player.getAbilities().instabuild) held.shrink(1);
        com.alex.test.village.brain.DiaryPlayer.named(this, player, wanted, old);
        player.displayClientMessage(Component.literal(old + " is now called " + wanted), true);
        return true;
    }

    /** A villager killed or removed for good gives its name back to the world. */
    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && level() instanceof ServerLevel sl && givenName() != null) {
            VillagerNameBook.get(sl.getServer()).release(givenName(), npcId);
        }
        // Taken away in its sleep (a command, not its death): the bed is free again, or it reads as occupied for good.
        if (reason.shouldDestroy() && !level().isClientSide && isSleeping()) stopSleeping();
        if (previewAnimal != null) com.alex.test.village.villagers.butcher.behavior.ButcherPreviewAnimal.discard(previewAnimal);
        if (previewTree != null && reason.shouldDestroy()) previewTree.clear(level());
        // Killed, not unloaded: the block a preview put in front of him goes with him.
        if (previewStationPos != null && reason.shouldDestroy() && !level().isClientSide) removePreviewStation();
        // Killed or discarded only: unloaded, he still knows the plan when his chunk comes back.
        if (reason.shouldDestroy() && !level().isClientSide)
            com.alex.test.village.villagers.builder.behavior.BuilderActivity.forget(getUUID());
        super.remove(reason);
    }

    /** A figure in a scene, gone with it: never written into the world's save. */
    private boolean neverSaved;

    /** Server: this figure is never saved. Whoever put it there must take it away before its chunk unloads. */
    public void neverSave() { neverSaved = true; }

    @Override
    public boolean shouldBeSaved() { return !neverSaved && super.shouldBeSaved(); }

    /** Client: he is gone from this world, and the cracks he made in a trunk with him. */
    @Override
    public void onClientRemoval() {
        lumberShow.stop();
        super.onClientRemoval();
    }

    /** The villager's own name, or null for one without (travellers, previews, the client side). */
    @Nullable
    public String givenName() {
        String name = brainData.getString(TAG_GIVEN_NAME);
        return name.isEmpty() ? null : name;
    }

    /** What is written over the head and in chat for a villager called {@code name}; the Mayor adds its title. */
    protected String nameWithTitle(String name) {
        return name;
    }

    /**
     * Notes what the villager is doing ("work"). Players never see it unless they
     * turn on {@code /villagerstatus}, which draws "Bram · work" like the old
     * overhead labels. The custom name holds the name alone, shown only to a
     * player looking at the villager (NpcGeoRenderer.shouldShowName).
     */
    public void setActivityLabel(String label) {
        String status = label == null ? "" : label;
        if (!status.equals(entityData.get(WORK_STATUS))) entityData.set(WORK_STATUS, status);
        showGivenName();
    }

    /** What the villager is doing, as last set by {@link #setActivityLabel}; "" when nothing yet. */
    public String workStatus() {
        return entityData.get(WORK_STATUS);
    }

    /** Why it is not working, for its villager screen; the brain sets it every 2 s. Server only, not saved. */
    private com.alex.test.village.brain.WorkReason workReason = com.alex.test.village.brain.WorkReason.NONE;

    public void setWorkReason(com.alex.test.village.brain.WorkReason reason) {
        this.workReason = reason == null ? com.alex.test.village.brain.WorkReason.NONE : reason;
    }

    /** See {@link com.alex.test.village.brain.WorkTrouble#why}; NONE before the brain's first answer. */
    public com.alex.test.village.brain.WorkReason workReason() {
        return workReason;
    }

    /** The one item the reason is about (round E: "which seed"), or null. Server only, not saved. */
    @javax.annotation.Nullable private net.minecraft.world.item.Item workItem;

    public void setWorkItem(@javax.annotation.Nullable net.minecraft.world.item.Item item) {
        this.workItem = item;
    }

    @javax.annotation.Nullable public net.minecraft.world.item.Item workItem() {
        return workItem;
    }

    /** Puts the villager's own name (with the Mayor's title), and nothing else, in its custom name. */
    protected void showGivenName() {
        String given = givenName();
        if (given == null) return;
        String name = nameWithTitle(given);
        Component current = getCustomName();
        if (current == null || !name.equals(current.getString())) setCustomName(Component.literal(name));
    }

    /**
     * Brand-new villagers and nomads roll intelligence alongside their first skills.
     * Children stay at 0 and earn it at school; entities from a save are never rolled.
     * Written to brain data, which {@code VillagerBrain.loadFrom} reads only after
     * ensuring skills, so the brain never saves over it.
     */
    private void rollStartingIntelligence() {
        if (!rollsStartingIntelligence() || getProfession() == Profession.CHILD
                || brainData.contains(VillagerSkills.TAG_INTELLIGENCE)) return;
        brainData.putFloat(VillagerSkills.TAG_INTELLIGENCE,
                ProfessionSkills.rollIntelligence(skillRandom()));
    }

    /** Whether a brand-new entity of this kind rolls starting intelligence. */
    protected boolean rollsStartingIntelligence() {
        return true;
    }

    /** Starting intelligence stored on this entity, for carrying a nomad's roll to its resident. */
    public float storedIntelligence() {
        return brainData.getFloat(VillagerSkills.TAG_INTELLIGENCE);
    }

    /** Carries a recruited nomad's intelligence onto the resident created for it. */
    public void inheritNomadIntelligence(float intelligence) {
        if (level().isClientSide || this instanceof MayorEntity) return;
        brainData.putFloat(VillagerSkills.TAG_INTELLIGENCE, intelligence);
    }

    private static final String TAG_PERSONALITY = "Personality";

    /**
     * This villager's personality. Rolled from its id the first time and saved in
     * brain data, so a later change to the roll never changes a villager players
     * have already met, and the badges on its screen stay the same.
     */
    public com.alex.test.village.brain.Personality personality() {
        if (brainData.contains(TAG_PERSONALITY, Tag.TAG_COMPOUND)) {
            CompoundTag saved = brainData.getCompound(TAG_PERSONALITY);
            return new com.alex.test.village.brain.Personality(
                    saved.getFloat("WorkDrive"), saved.getFloat("Sociability"),
                    saved.getFloat("Appetite"), saved.getFloat("WorkSpeed"),
                    saved.getFloat("WorkFatigue"), saved.getFloat("WorkFraction"));
        }
        com.alex.test.village.brain.Personality rolled = new com.alex.test.village.brain.Personality(npcId);
        if (!level().isClientSide) savePersonality(rolled);
        return rolled;
    }

    private void savePersonality(com.alex.test.village.brain.Personality p) {
        CompoundTag saved = new CompoundTag();
        saved.putFloat("WorkDrive", p.workDrive);
        saved.putFloat("Sociability", p.sociability);
        saved.putFloat("Appetite", p.appetite);
        saved.putFloat("WorkSpeed", p.workSpeed);
        saved.putFloat("WorkFatigue", p.workFatigue);
        saved.putFloat("WorkFraction", p.workFraction);
        brainData.put(TAG_PERSONALITY, saved);
    }

    /**
     * Carries a recruited nomad's personality onto the resident created for it. Its character (diary, talks, walk) goes by
     * its id too, and that is a new one: it takes one that gives the same character. Before anybody knows it by its id.
     */
    public void inheritNomadPersonality(NpcEntity nomad) {
        if (level().isClientSide || this instanceof MayorEntity) return;
        com.alex.test.village.brain.Personality its = nomad.personality();
        savePersonality(its);
        if (nomad.getNpcId() == null) return;
        String character = com.alex.test.ui.screen.DiaryTemper.of(its, nomad.getProfession(), nomad.getNpcId().hashCode());
        for (int tries = 0; tries < 200; tries++) {
            if (com.alex.test.ui.screen.DiaryTemper.of(its, nomad.getProfession(), npcId.hashCode()).equals(character)) return;
            npcId = UUID.randomUUID();
        }
    }

    private void ensureAssignedProfessionSkill() {
        if (pendingAssignedProfessionLevel != null) {
            professionSkills = ProfessionSkills.appendAssignedProfession(
                    professionSkills, getProfession(), pendingAssignedProfessionLevel);
            pendingAssignedProfessionLevel = null;
        } else {
            professionSkills = ProfessionSkills.appendAssignedProfession(
                    professionSkills, getProfession(), skillRandom());
        }
        applyFavouriteJobHeadStart();
    }

    /**
     * A grown child's favourite job (the one it was taught most at school)
     * starts a few levels ahead, 5 or more by its best teacher. The levels go
     * onto that job's skill as soon as it grows up, so its screen shows them
     * before anybody picks it a job; a villager without the skill yet gets it.
     * Once only. The favourite itself is kept for good: the screen marks it.
     * With all four skill slots taken by other jobs it waits until the
     * villager is given its favourite job.
     */
    private void applyFavouriteJobHeadStart() {
        if (getProfession() == Profession.CHILD) return;
        Profession job = com.alex.test.village.villagers.teacher.PupilRecord.favouriteJob(brainData);
        if (job == null || brainData.getBoolean(
                com.alex.test.village.villagers.teacher.PupilRecord.TAG_HEAD_START_APPLIED)) return;
        int bonus = Math.max(0, brainData.getInt(com.alex.test.village.villagers.teacher.PupilRecord.TAG_HEAD_START));
        List<ProfessionSkill> skills = ProfessionSkills.appendAssignedProfession(professionSkills, job, skillRandom());
        for (int i = 0; i < skills.size(); i++) {
            ProfessionSkill slot = skills.get(i);
            if (slot.profession() != job) continue;
            List<ProfessionSkill> updated = new ArrayList<>(skills);
            updated.set(i, new ProfessionSkill(job, Math.min(ProfessionSkills.MAX_LEVEL, slot.level() + bonus)));
            professionSkills = List.copyOf(updated);
            brainData.putBoolean(com.alex.test.village.villagers.teacher.PupilRecord.TAG_HEAD_START_APPLIED, true);
            return;
        }
    }

    /** This grown-up's favourite job from school, or null; for the heart in its screen. */
    @Nullable
    public Profession schoolFavouriteJob() {
        return com.alex.test.village.villagers.teacher.PupilRecord.favouriteJob(brainData);
    }

    /** Levels school put this grown-up ahead in its favourite job. */
    public int schoolHeadStart() {
        return brainData.getInt(com.alex.test.village.villagers.teacher.PupilRecord.TAG_HEAD_START);
    }

    /** The head start has not reached the favourite job's skill yet (all four slots were taken). */
    public boolean schoolHeadStartPending() {
        return schoolFavouriteJob() != null && !brainData.getBoolean(
                com.alex.test.village.villagers.teacher.PupilRecord.TAG_HEAD_START_APPLIED);
    }

    private ProfessionSkills.RandomValues skillRandom() {
        return new ProfessionSkills.RandomValues() {
            @Override public double nextDouble() { return getRandom().nextDouble(); }
            @Override public int nextInt(int bound) { return getRandom().nextInt(bound); }
        };
    }

    /** Village members (not the Mayor) show their inventory read-only and may have settings. */
    public boolean canPlayerManage(Player player) {
        return isVillageMember() && !(this instanceof MayorEntity);
    }

    /**
     * May this player change this villager's settings (its settings window, the Builder's desk, plans and orders)?
     * Village claims round 7c: in an owned village only the owner and their Officers may.
     */
    public boolean canPlayerAccessSettings(Player player) {
        return hasSettings(player) && settingsClaimOwner(player).isEmpty();
    }

    private boolean hasSettings(Player player) {
        if (!canPlayerManage(player)) return false;
        Profession profession = getProfession();
        return profession == Profession.LUMBERJACK
                || profession.isGuardLike()
                || profession == Profession.FARMER
                || SettingsSchemaRegistry.forProfession(profession).isPresent();
    }

    /**
     * Village claims round 7c, server: the owner's name when this villager has settings but the village's ranks keep
     * this player from changing them (the villager window greys its button); "" otherwise.
     */
    public String settingsClaimOwner(Player player) {
        if (!(player instanceof ServerPlayer serverPlayer) || !(level() instanceof ServerLevel level)
                || !hasSettings(player)) return "";
        VillageManager village = resolveVillageManager(level);
        return village == null || com.alex.test.village.claims.ClaimLock.mayIn(serverPlayer, village,
                com.alex.test.village.claims.ClaimLock.Act.MANAGE) ? "" : village.claim().ownerName();
    }

    @Nullable
    public VillagerVillageLink getVillageLink() { return villageLink; }
    public void setVillageLink(@Nullable VillagerVillageLink link) { villageLink = link; }

    // -------------------------------------------------------------------------
    // Synced animation state
    // -------------------------------------------------------------------------

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(ANIM_STATE, VillagerAnimationState.IDLE.getId());
        builder.define(WORK_ANIMATION_SPEED, 1f);
        builder.define(WORK_ANIMATION_SEQUENCE, 0);
        builder.define(EAT_ANIMATION_SEQUENCE, 0);
        builder.define(ANIM_PREVIEW, false);
        builder.define(SAD, false);
        builder.define(PROFESSION_ANIMATION_PREVIEW, false);
        builder.define(SHIELD_RAISED, false);
        builder.define(SHIELD_PRACTICE, false);
        builder.define(SHIELD_HIGH, false);
        builder.define(COMBAT_READY, false);
        builder.define(SHIELD_ON_ARM, false);
        builder.define(PROFESSION_DATA, Profession.NONE.ordinal());
        builder.define(LUMBERJACK_SKIN, -1);
        builder.define(FARMER_SKIN, -1);
        builder.define(BARD_SKIN, -1);
        builder.define(MINER_SKIN, -1);
        builder.define(CAME_AS, -1);
        builder.define(DIRT_STAGE, (byte) 0);
        builder.define(MOCAP_CLIP, 0);
        builder.define(BUBBLE, 0);
        builder.define(BUBBLE_ITEM, ItemStack.EMPTY);
        builder.define(COOK_PROP, ItemStack.EMPTY);
        builder.define(TAVERN_DIE, 0);
        builder.define(BUILD_LOAD, Optional.empty());
        builder.define(BUILD_CELL, Optional.empty());
        builder.define(ENCHANTING, false);
        builder.define(ENCHANTING_ROOM_MIN, BlockPos.ZERO);
        builder.define(ENCHANTING_ROOM_MAX, BlockPos.ZERO);
        builder.define(ENCHANT_ENDING, false);
        builder.define(DRUID_CAST, (byte) 0);
        builder.define(HURRY_GAIT, (byte) 0);
        builder.define(ROAD_PACE, false);
        builder.define(ON_TRIP, false);
        builder.define(RAW_LIMBS, false);
        builder.define(WORK_STATUS, "");
        builder.define(TALK_STYLE, 0);
        builder.define(WATCHES_TALK, false);
        builder.define(CALLED_BY_TOLLER, NOT_CALLED);
        builder.define(CURSE_STATE, CURSE_NONE);
        builder.define(ARMOR_OFF, (byte) 0);
        builder.define(BEDSIDE_TILE, Optional.empty());
        builder.define(BEDSIDE, 0);
        builder.define(SHOWS_LOOK, false);
        builder.define(YAWN_AT, 0);
        builder.define(CHAIR_RISE, (byte) 0);
        builder.define(SHORT_MOVE, 0);
        builder.define(WALK_STYLE, (byte) 0);
        builder.define(GREETED, 0);
        builder.define(SEAT_WORK, (byte) 0);
        builder.define(DOWN_SECONDS, 0);
        builder.define(DOWN_VILLAGE, Optional.empty());
        builder.define(BORNE_BY, 0);
    }

    /** Server side: lying on the ground after a monster struck it down; null on its feet. Saved with it. */
    @Nullable private com.alex.test.village.villagers.cleric.behavior.KnockedDown knockedDown;
    /** Server side: when the Toller last threw it back (game time). */
    public long thrownByTollerAt = Long.MIN_VALUE / 2;
    /** Its box is the low one of somebody on the ground. */
    private boolean lowBox;

    @Nullable
    public com.alex.test.village.villagers.cleric.behavior.KnockedDown knockedDown() { return knockedDown; }

    public void setKnockedDown(@Nullable com.alex.test.village.villagers.cleric.behavior.KnockedDown down) {
        knockedDown = down;
        if (down == null) showDownSeconds(0);
    }

    public void showDownSeconds(int seconds) {
        if (this.entityData.get(DOWN_SECONDS) != seconds) this.entityData.set(DOWN_SECONDS, seconds);
    }

    /** Null: whom the Toller struck down, who needs nothing the village made. */
    public void showDownVillage(@Nullable UUID stamp) {
        if (!this.entityData.get(DOWN_VILLAGE).equals(Optional.ofNullable(stamp))) this.entityData.set(DOWN_VILLAGE, Optional.ofNullable(stamp));
    }

    public void setBorneBy(int golem) {
        if (this.entityData.get(BORNE_BY) != golem) this.entityData.set(BORNE_BY, golem);
    }

    /** Both sides: the iron golem it lies in the arms of, 0 for none. */
    public int borneBy() { return this.entityData.get(BORNE_BY); }

    /** Both sides: the stamp of its village's goods while it lies on the ground, null before it ever did. */
    @Nullable
    public com.alex.test.village.tokens.VillageTokenBinding downVillage() {
        UUID stamp = this.entityData.get(DOWN_VILLAGE).orElse(null);
        return stamp == null ? null : new com.alex.test.village.tokens.VillageTokenBinding(stamp, level().dimension().location().toString());
    }

    /** Both sides: the seconds shown above it, -1 while it gets up, 0 when it is on its feet. */
    public int downSeconds() { return this.entityData.get(DOWN_SECONDS); }

    /** Arrows meant for the one standing over it fly over it. */
    @Override
    public net.minecraft.world.entity.EntityDimensions getDefaultDimensions(net.minecraft.world.entity.Pose pose) {
        net.minecraft.world.entity.EntityDimensions whole = super.getDefaultDimensions(pose);
        return lowBox ? whole.scale(1f, 0.3f) : whole;
    }

    /** Whether this villager is drawn with rigid, unbent limbs (a debug view; see RAW_LIMBS). */
    public boolean hasRawLimbs() {
        return this.entityData.get(RAW_LIMBS);
    }

    public void setRawLimbs(boolean raw) {
        if (hasRawLimbs() != raw) this.entityData.set(RAW_LIMBS, raw);
    }

    /**
     * This client's trance phase for this enchanter. Set by the client's
     * trance tracker ({@code EnchanterTranceClient}) for its own player only,
     * never synced: a far player's game keeps it at NORMAL.
     */
    private com.alex.test.village.villagers.enchanter.EnchanterTrance.Phase trancePhase =
            com.alex.test.village.villagers.enchanter.EnchanterTrance.Phase.NORMAL;
    /** Client: how far the trance has turned its head to this client's player (degrees), now and the tick before. */
    public float tranceTurn, tranceTurnBefore;
    /** Client: how white its eyes are in the trance (0 to 1), now and the tick before. */
    public float tranceEyes, tranceEyesBefore;
    /** Client: the work sequence that began while the trance hid it, so its one-off is not shown from half way. */
    private int hiddenWorkSequence = -1;

    public com.alex.test.village.villagers.enchanter.EnchanterTrance.Phase getTrancePhase() {
        return trancePhase;
    }

    public void setTrancePhase(com.alex.test.village.villagers.enchanter.EnchanterTrance.Phase phase) {
        if (trancePhase != phase && tranceState() != null) hiddenWorkSequence = entityData.get(WORK_ANIMATION_SEQUENCE);
        trancePhase = phase;
    }

    /**
     * The enchanter's clip this client shows instead of the one the server says, while its player draws it into the
     * trance; null when there is none. At the end of a book that had it: the slam, not the seal.
     */
    @Nullable
    private VillagerAnimationState tranceState() {
        VillagerAnimationState pose = getAnimation();
        if (pose == VillagerAnimationState.ENCH_SEAL) {
            return trancePhase.possessed() || trancePhase == com.alex.test.village.villagers.enchanter.EnchanterTrance.Phase.SLAM
                    ? VillagerAnimationState.ENCH_SLAM : null;
        }
        if (!pose.isEnchanterWriting()) return null;
        return switch (trancePhase) {
            case OMEN -> VillagerAnimationState.ENCH_OMEN;
            case TAKEN -> VillagerAnimationState.ENCH_TAKEN;
            case HOLLOW -> VillagerAnimationState.ENCH_HOLLOW;
            case TWITCH -> VillagerAnimationState.ENCH_TWITCH;
            case DROPPED -> VillagerAnimationState.ENCH_DROPPED;
            // Back to its own moves: the one-off under way began out of sight, so it writes until the next move.
            case NORMAL, WATCHED, SLAM -> pose != VillagerAnimationState.ENCH_WRITE && pose.isEnchanterBookOpen()
                    && hiddenWorkSequence == entityData.get(WORK_ANIMATION_SEQUENCE) ? VillagerAnimationState.ENCH_WRITE : null;
        };
    }

    /** Client: the state whose clip is on screen: the server's, or the enchanter's trance over it. */
    public VillagerAnimationState shownWorkState() {
        VillagerAnimationState trance = tranceState();
        return trance != null ? trance : getAnimation();
    }

    /** Client: the enchanter's clip the work controller last played (null: none). */
    @Nullable private VillagerAnimationState renderedEnchanterClip;
    /** Client: the enchanter's clip on screen, the work sequence then, clip ticks shown of it and its blend in. */
    @Nullable private VillagerAnimationState enchanterClip;
    private int enchanterClipSequence;
    private double enchanterClipShown;
    private int enchanterClipNumber;
    private int enchanterBlend = BLEND;

    /** Client: the blend in of the enchanter's clip on screen: next to none after one that ended in the pose it begins in. */
    private int noteEnchanterClip() {
        VillagerAnimationState shown = shownWorkState();
        int sequence = entityData.get(WORK_ANIMATION_SEQUENCE);
        if (shown != enchanterClip || sequence != enchanterClipSequence && tranceState() == null) {
            enchanterBlend = com.alex.test.village.villagers.enchanter.EnchanterMoves.blendInto(enchanterClip, enchanterClipTicks(), shown);
            enchanterClip = shown;
            enchanterClipShown = 0;
            enchanterClipNumber++;
        }
        enchanterClipSequence = sequence;
        return enchanterBlend;
    }

    /** Client: clip ticks shown of the enchanter's clip on screen; below 0 while it blends in. */
    public double enchanterClipTicks() {
        return enchanterClipShown - enchanterBlend;
    }

    /** Client: the blend in of that clip, in clip ticks. */
    public int enchanterClipBlend() {
        return enchanterBlend;
    }

    /** Client: counts the enchanter's clips, so one that follows itself is told apart too. */
    public int enchanterClipNumber() {
        return enchanterClipNumber;
    }

    /**
     * Client: how far on, in ticks, its clip should start: 0, unless it began while it was not drawn. Its sounds and flying
     * letters go by the count of {@link #tickEnchanterClip}, which runs on meanwhile.
     */
    private double enchanterClipLate(float partialTick) {
        noteEnchanterClip();
        double speed = Math.max(0.1, workClipSpeed()), late = enchanterClipShown / speed + partialTick;
        if (late <= 2) return 0;
        VillagerAnimationState clip = shownWorkState();
        double blend = enchanterBlend / speed, length = VillagerAnimationState.cycleTicks(clip) / speed;
        if (late < blend) return late;
        return clip.isEnchanterLoop() ? blend + (late - blend) % length : Math.min(late, blend + length - 2);
    }

    /** Client, every tick, drawn or not. */
    private void tickEnchanterClip() {
        if (getAnimation().isEnchanterWork()) {
            noteEnchanterClip();
            enchanterClipShown += workClipSpeed();
        } else if (enchanterClip == null) {
            return;
        } else {
            enchanterClip = null;
        }
        com.alex.test.client.EnchanterMoments.tick(this);
    }

    /** Whether this enchanter is writing a book at its table right now. */
    public boolean isEnchanting() {
        return this.entityData.get(ENCHANTING);
    }

    public void setEnchanting(boolean enchanting) {
        setEnchantEnding(false);
        if (isEnchanting() != enchanting) this.entityData.set(ENCHANTING, enchanting);
    }

    /** Whether the book it writes is nearly done, so a trance lets go (see {@code EnchanterTrance.Hold}). */
    public boolean isEnchantEnding() {
        return this.entityData.get(ENCHANT_ENDING);
    }

    public void setEnchantEnding(boolean ending) {
        if (isEnchantEnding() != ending) this.entityData.set(ENCHANT_ENDING, ending);
    }


    /**
     * Writing, and in the pose for it. {@link #isEnchanting()} alone stays true
     * while it stands facing a player who has its screen open, or a cleric.
     */
    public boolean isWritingBook() {
        return isEnchanting() && getAnimation().isEnchanterWriting();
    }

    /** Writing, with the book open in the air before it: from here on a trance can start. */
    public boolean isWritingInOpenBook() {
        return isEnchanting() && getAnimation().isEnchanterBookOpen();
    }

    /** What a druid's magic is working on, for its hum. */
    public enum DruidCast { NONE, TREE, CROPS, MINE }

    /** What this druid is dancing on; NONE once the tree's or ripe crop's finish sound has started. */
    public DruidCast getDruidCast() {
        DruidCast[] casts = DruidCast.values();
        int index = this.entityData.get(DRUID_CAST);
        return index >= 0 && index < casts.length ? casts[index] : DruidCast.NONE;
    }

    public void setDruidCast(DruidCast cast) {
        if (getDruidCast() != cast) this.entityData.set(DRUID_CAST, (byte) cast.ordinal());
    }

    /** The room the enchanter writes in, as a block box; null to forget it. */
    public void setEnchantingRoom(@Nullable AABB room) {
        BlockPos min = room == null ? BlockPos.ZERO : BlockPos.containing(room.minX, room.minY, room.minZ);
        BlockPos max = room == null ? BlockPos.ZERO : BlockPos.containing(room.maxX, room.maxY, room.maxZ);
        if (!min.equals(this.entityData.get(ENCHANTING_ROOM_MIN))) this.entityData.set(ENCHANTING_ROOM_MIN, min);
        if (!max.equals(this.entityData.get(ENCHANTING_ROOM_MAX))) this.entityData.set(ENCHANTING_ROOM_MAX, max);
    }

    /**
     * Whether {@code pos} stands in the room this enchanter writes in. Null
     * when the room is not known, so callers can treat that as "no walls".
     */
    @Nullable
    public Boolean isInEnchantingRoom(Vec3 pos) {
        BlockPos min = this.entityData.get(ENCHANTING_ROOM_MIN);
        BlockPos max = this.entityData.get(ENCHANTING_ROOM_MAX);
        if (min.equals(max)) return null;
        return pos.x >= min.getX() && pos.x <= max.getX()
                && pos.y >= min.getY() && pos.y <= max.getY()
                && pos.z >= min.getZ() && pos.z <= max.getZ();
    }

    // -------------------------------------------------------------------------
    // Hurrying: run, sword run, injured run, jog
    // -------------------------------------------------------------------------

    /**
     * Ticks a hurry lasts once the job stops asking for it. Jobs ask every tick
     * they want it, so a job that ends, is interrupted or forgets cannot leave a
     * villager running on its next stroll.
     */
    private static final int HURRY_LEASE_TICKS = 10;
    /** Server: ticks left of the current hurry. */
    private int hurryLease;
    /** Client: blocks a tick this villager has been covering, smoothed; see {@link #clientGroundSpeed}. */
    private double clientGroundSpeed;
    /**
     * Each tick the smoothed pace moves this share of the way to the new one:
     * quickly down, so the legs stop with a body that has just run into a block
     * face, more gently up, so the first steps do not lurch.
     */
    private static final double GROUND_SPEED_RISE = 0.3;
    private static final double GROUND_SPEED_FALL = 0.6;
    /** Client: the hurry loop the walk controller is playing, NONE when it is not. */
    private HurryGait playingHurry = HurryGait.NONE;
    /** Client: the walk is playing at the pace the villager goes (behind a raised shield), not at 1. */
    private boolean playingPacedWalk;
    /** Client: the plain or the sad walk is on and the body goes somewhere: the legs go with it ({@link RunPace#paced}). */
    private boolean playingWalk;
    /** Client: playback of that walk, eased each tick. */
    private double walkRate = 1.0;
    private static final double WALK_RATE_EASE = 0.5;
    /** Client: when its footsteps are heard. */
    private final com.alex.test.animation.FootSteps footSteps = new com.alex.test.animation.FootSteps();
    /** Client: walk_controller, for where its loop is during a hop. */
    @Nullable private PhasedLoopController<NpcEntity> walkController;
    /** Client: the track of chairs, floors and beds, for the things in the hands of somebody busy on a chair. */
    @Nullable private PhasedLoopController<NpcEntity> sleepController;
    /** Client: the hurry loop's playback speed, set each tick (eased on the ground). */
    private double hurryRate = 1.0;
    private static final double HURRY_RATE_RISE = 0.35;
    private static final double HURRY_RATE_FALL = 0.6;
    /** Client: a hop is on -- off the ground on a jump, or long enough to be more than a step down. */
    private boolean hopping;
    /** Client: ticks into the hop. */
    private int hopTicks;
    /** Client: height the feet left the ground at; NaN while on it. */
    private double takeoffY = Double.NaN;
    /** Client: this hop has reached its widest stride and is holding it. */
    private boolean leapHeld;
    /**
     * Client: this hop is past its top, and the legs run again for the landing.
     * The leap used to be held to the ground and three ticks past it, and with
     * the pace now kept through the air (RunningHop, getFlyingSpeed) the body
     * came down and ran on with its legs still split: a glide.
     */
    private boolean leapReleased;
    /** How fast the legs pick the run back up after the leap: most of the way in two ticks. */
    private static final double LEAP_RELEASE_EASE = 0.6;
    /**
     * Rising faster than this (blocks a tick, as drawn) is a jump. Climbing
     * stairs never leaves the ground, so it cannot pass for one.
     */
    private static final double HOP_RISE = 0.04;
    /**
     * Fallen this far below the take-off is a drop, not a step down. Running down
     * stairs is nearly all falling -- three or four ticks off the ground for each
     * half-block step -- and must not freeze the stride on every one.
     */
    private static final double HOP_DROP = 0.8;

    /** How this villager is hurrying, NONE when it is not. Both sides. */
    public HurryGait hurryGait() {
        return HurryGait.byId(this.entityData.get(HURRY_GAIT));
    }

    /** Whether this villager is hurrying: it plays a run instead of the walk while it moves. */
    public boolean isRunning() {
        return hurryGait() != HurryGait.NONE;
    }

    /**
     * Server: hurry this way for the next half second. Called every tick the job
     * wants it; it lapses by itself after {@link #HURRY_LEASE_TICKS} without a call.
     */
    public void hurry(HurryGait gait) {
        hurryLease = gait == HurryGait.NONE ? 0 : HURRY_LEASE_TICKS;
        byte id = (byte) gait.ordinal();
        if (this.entityData.get(HURRY_GAIT) != id) this.entityData.set(HURRY_GAIT, id);
    }

    /** Server: back to walking at once. */
    public void stopHurry() {
        hurry(HurryGait.NONE);
    }

    /** The cleric's switch: the plain run, or back to walking. */
    public void setRunning(boolean running) {
        if (running) hurry(HurryGait.RUN);
        else stopHurry();
    }

    /** Server: ticks road pace is still shown without being asked for again, so a walk that ends leaves nothing on. */
    private int roadPaceLease;
    /** Client: how much faster the walk plays, eased in and out. */
    private double roadPaceRate = 1.0;
    private static final double ROAD_PACE_EASE = 0.2;

    /** Server, every tick of a walk: whether it goes at road pace. */
    public void setRoadPace(boolean on) {
        roadPaceLease = on ? 3 : 0;
        if (this.entityData.get(ROAD_PACE) != on) this.entityData.set(ROAD_PACE, on);
    }

    private void tickRoadPaceLease() {
        if (roadPaceLease > 0 && --roadPaceLease == 0) this.entityData.set(ROAD_PACE, false);
    }

    private void tickHurryLease() {
        if (hurryLease > 0 && --hurryLease == 0) {
            this.entityData.set(HURRY_GAIT, (byte) 0);
        }
    }

    /** Client: how fast this villager is visibly going over the ground, in blocks a second. */
    public double clientGroundSpeed() {
        return clientGroundSpeed * 20.0;
    }

    /**
     * Client, every tick: the smoothed pace, the hop, and the hurry loop's
     * playback speed.
     *
     * <p>A running villager used to run into a block rather than jump it: its
     * route jumped only on contact, the bump stopped it dead, and a mob gets
     * almost no push in the air, so it rose nearly straight up and crept over the
     * edge for about half a second while the legs went on running (at the old 0.7
     * floor), sometimes dropping to the standing pose mid-hop. RunningHop and
     * getFlyingSpeed now carry it over at speed; this is the look of it. The legs
     * slow with the body; on the way up the stride is carried to its widest
     * split and held there, a leap ({@link HurryGait#leapDistance}); over the
     * top the legs pick the run back up, so they are running when the feet land.
     */
    private void tickClientHurryPace() {
        double roadPace = this.entityData.get(ROAD_PACE) ? com.alex.test.village.RoadPace.FASTER : 1.0;
        roadPaceRate += (roadPace - roadPaceRate) * ROAD_PACE_EASE;
        double dx = getX() - xo;
        double dz = getZ() - zo;
        double now = Math.sqrt(dx * dx + dz * dz);
        clientGroundSpeed += (now - clientGroundSpeed)
                * (now < clientGroundSpeed ? GROUND_SPEED_FALL : GROUND_SPEED_RISE);

        double walks = playingSadWalk
                ? RunPace.paced(clientGroundSpeed(), RunPace.SAD_PACE,
                        com.alex.test.village.stats.WellbeingSystem.SAD_WALK_CLIP_SPEED, com.alex.test.village.RoadPace.FASTER)
                : RunPace.paced(clientGroundSpeed(), RunPace.WALK_PACE, com.alex.test.animation.WalkStyle.stepsOf(getUUID().hashCode()),
                        com.alex.test.village.RoadPace.FASTER);
        walkRate = playingWalk ? walkRate + (walks - walkRate) * WALK_RATE_EASE : walks;
        tickFootsteps(now);

        boolean off = !onGround() && !isInWaterOrBubble() && !isPassenger() && !onClimbable();
        if (off) {
            if (Double.isNaN(takeoffY)) takeoffY = yo;
            boolean rising = getY() - yo > HOP_RISE;
            if (!hopping && (rising || takeoffY - getY() > HOP_DROP)) hopping = true;
            if (hopping) {
                hopTicks++;
                // Over the top (or a drop, never rising): legs back to running for the landing.
                if (!rising) leapReleased = true;
            }
        } else {
            takeoffY = Double.NaN;
            hopping = false;
            hopTicks = 0;
            leapHeld = false;
            leapReleased = false;
        }

        HurryGait gait = playingHurry;
        if (gait == HurryGait.NONE) {
            // Not on screen yet: start from the pace it will need, not from 1.
            HurryGait next = shownHurryGait();
            hurryRate = next == HurryGait.NONE ? 1.0 : RunPace.rate(next, clientGroundSpeed());
            return;
        }
        if (hopping && !leapReleased) {
            // On the way up the stride is steered, not eased: a lag here is a lag in reaching the leap.
            hurryRate = airRate(gait);
            return;
        }
        double target = RunPace.rate(gait, clientGroundSpeed());
        double ease = target < hurryRate ? HURRY_RATE_FALL : (leapReleased ? LEAP_RELEASE_EASE : HURRY_RATE_RISE);
        hurryRate += (target - hurryRate) * ease;
    }


    /** Client: its footsteps, as the drawn feet come down ({@link com.alex.test.animation.FootSteps}); the server plays none. */
    private void tickFootsteps(double moved) {
        if (isSilent() || isPassenger() || isSleeping() || isSwimming()) {
            footSteps.rest();
            return;
        }
        // Up a ladder the way up counts, as in Minecraft.
        double way = onClimbable() ? Math.sqrt(moved * moved + (getY() - yo) * (getY() - yo)) : moved;
        if (way < 0.005) {
            footSteps.rest();
            return;
        }
        String clip = shownRunClip();
        boolean walks = clip == null && playingWalk;
        double phase = walks ? walkPhase() : clip == null || walkController == null ? Double.NaN : walkController.loopPhase(clip);
        float[] lands = walks ? shownWalk().lands() : clip == null ? null : com.alex.test.animation.FootSteps.lands(clip);
        if (footSteps.tick(phase, lands, way, onGround() || onClimbable())) {
            com.alex.test.client.Footfall.play(this, getOnPos(0.2F));
        }
    }

    /** Client: the name of the loop that moves the legs over the ground now, unless it is its ordinary walk; null while none does. */
    @Nullable
    private String shownRunClip() {
        if (playingHurry != HurryGait.NONE) {
            return playingHurry == HurryGait.SWORD_RUN && runsWithSwordLow() ? "guard_run_sword" : playingHurry.clip();
        }
        if (playingWalk) return playingSadWalk ? "mixamo_sad_walk" : null;
        return playingPacedWalk ? "builder_carry" : null;
    }

    /** The server plays no step of a villager: each player's game does, on the beat of the feet it draws ({@link #tickFootsteps}). */
    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {}

    /**
     * Mid-hop playback: carry the loop to its next widest stride, arriving by the
     * {@link RunPace#AIR_CATCH_TICKS}th tick in the air, then creep there.
     */
    private double airRate(HurryGait gait) {
        if (leapHeld || walkController == null) return RunPace.air();
        String loop = gait == HurryGait.SWORD_RUN && runsWithSwordLow() ? "guard_run_sword" : gait.clip();
        double loopTicks = walkController.loopTicks(loop);
        double phase = walkController.loopPhase(loop);
        if (Double.isNaN(phase)) return RunPace.air();
        double[] distance = gait.leapDistance(phase);
        if (distance[0] <= RunPace.LEAP_WINDOW || distance[1] <= RunPace.LEAP_WINDOW) {
            leapHeld = true;
            return RunPace.air();
        }
        double ticksLeft = Math.max(1.0, RunPace.AIR_CATCH_TICKS - (hopTicks - 1));
        return RunPace.catchUpRate(distance[0] * RunPace.AIR_CATCH_TICKS / ticksLeft, loopTicks);
    }

    /** Hopping with a hurry loop on: it plays on through the hop instead of dropping to the standing pose. */
    private boolean isHurryHop() {
        return hopping && playingHurry != HurryGait.NONE;
    }

    /** Client: in a hop, for {@code /runpace}. */
    public boolean isClientHopping() {
        return hopping;
    }

    /**
     * The hurry gait the walk controller shows: the synced one, or the plain run
     * on a rig that lacks its clip (so it never asks GeckoLib for a missing one).
     */
    private HurryGait shownHurryGait() {
        HurryGait gait = hurryGait();
        if (gait == HurryGait.NONE || gait == HurryGait.RUN) return gait;
        return hasClip(gait.clip()) ? gait : HurryGait.RUN;
    }

    /** The guard's own sword run: the same legs and hips as the shared one, the blade low at his side. */
    private boolean runsWithSwordLow() {
        return hasSwordMoves() && hasClip("guard_run_sword");
    }

    /** The loop for {@link #shownHurryGait}, or null when not hurrying. */
    @Nullable
    private RawAnimation hurryClip() {
        return switch (shownHurryGait()) {
            case NONE -> null;
            case RUN -> ANIM_RUN;
            case SWORD_RUN -> runsWithSwordLow() ? com.alex.test.animation.GuardClips.RUN : ANIM_SWORD_RUN;
            case INJURED_RUN -> ANIM_INJURED_RUN;
            case JOG -> ANIM_JOG;
        };
    }

    /**
     * walk_controller's playback speed: a hurry loop keeps pace with the ground
     * ({@link RunPace}), the sad walk plays at its own fixed speed, the rest at 1.
     */
    private double walkControllerSpeed() {
        if (playingHurry != HurryGait.NONE) return hurryRate;
        if (playingWalk && RunPace.follows()) {
            // Easing into the walk goes by the clock: slowed with a body that has only just set off, it would take for ever.
            return walkController != null && walkController.getAnimationState() == AnimationController.State.TRANSITIONING ? 1.0 : walkRate;
        }
        if (playingPacedWalk) return RunPace.walkRate(clientGroundSpeed());
        return (playingSadWalk ? (double) com.alex.test.village.stats.WellbeingSystem.SAD_WALK_CLIP_SPEED : 1.0) * roadPaceRate;
    }

    /** Client: the hurry loop on screen and its playback speed, for {@code /runpace}. */
    public HurryGait playingHurryGait() {
        return playingHurry;
    }

    public double playingHurryRate() {
        return walkControllerSpeed();
    }

    // -------------------------------------------------------------------------
    // Thought / conversation bubble
    // -------------------------------------------------------------------------

    private static final int BUBBLE_ICON_MASK   = 0x7F;
    private static final int BUBBLE_SPEECH_BIT  = 0x80;
    private static final int BUBBLE_SEQ_SHIFT   = 8;
    private static final int BUBBLE_SEQ_MASK    = 0x7F;

    /** Server-side countdown until the current bubble is cleared. */
    private int bubbleTicks = 0;
    /** Server-side rolling counter; see {@link #BUBBLE}. */
    private int bubbleSequence = 0;

    /** Client-side: the icon currently drawn, kept through the fade-out. */
    @Nullable
    private ThoughtIcon renderedBubbleIcon;
    private boolean renderedBubbleSpeech;
    /** Client-side: the packed value the render state was last built from. */
    private int renderedBubblePacked = 0;
    /** Client-side: {@link #tickCount} when the bubble last appeared or vanished. */
    private int bubbleChangedAtTick = -1000;
    /** Client-side: whether the bubble is currently coming in or fading out. */
    private boolean bubbleShowing = false;

    /**
     * Server-side: float {@code icon} over this villager's head for
     * {@code ticks}, replacing whatever was there.
     */
    public void showBubble(ThoughtIcon icon, boolean speech, int ticks) {
        if (level().isClientSide || icon == null) return;
        if (!this.entityData.get(BUBBLE_ITEM).isEmpty()) this.entityData.set(BUBBLE_ITEM, ItemStack.EMPTY);
        bubbleSequence = (bubbleSequence + 1) & BUBBLE_SEQ_MASK;
        int packed = (icon.networkId() & BUBBLE_ICON_MASK)
                | (speech ? BUBBLE_SPEECH_BIT : 0)
                | (bubbleSequence << BUBBLE_SEQ_SHIFT);
        this.entityData.set(BUBBLE, packed);
        bubbleTicks = Math.max(1, ticks);
    }

    /**
     * Server-side: a speech bubble with {@code item} drawn in it, for
     * {@code ticks}: something being shown off, asked about or priced.
     */
    public void showItemBubble(ItemStack item, int ticks) {
        if (level().isClientSide || item.isEmpty()) return;
        showBubble(ThoughtIcon.EMOTE_TALKING, true, ticks);
        this.entityData.set(BUBBLE_ITEM, item.copyWithCount(1));
    }

    /** The item drawn in the bubble instead of its icon; empty for an ordinary bubble. */
    public ItemStack bubbleItem() { return this.entityData.get(BUBBLE_ITEM); }

    /** Server-side: take the bubble down now. */
    public void clearBubble() {
        if (level().isClientSide) return;
        if (!this.entityData.get(BUBBLE_ITEM).isEmpty()) this.entityData.set(BUBBLE_ITEM, ItemStack.EMPTY);
        bubbleTicks = 0;
        if ((this.entityData.get(BUBBLE) & BUBBLE_ICON_MASK) != 0) {
            this.entityData.set(BUBBLE, 0);
        }
    }

    /** True while a bubble is up on the server. */
    public boolean hasBubble() {
        return (this.entityData.get(BUBBLE) & BUBBLE_ICON_MASK) != 0;
    }

    /** Client-side: the icon to draw, which outlives the clear for the fade-out. */
    @Nullable
    public ThoughtIcon renderedBubbleIcon() { return renderedBubbleIcon; }

    public boolean renderedBubbleIsSpeech() { return renderedBubbleSpeech; }

    /** Client-side: whether the bubble is fading in ({@code true}) or out. */
    public boolean bubbleShowing() { return bubbleShowing; }

    /** Client-side: {@link #tickCount} at which the current fade started. */
    public int bubbleChangedAtTick() { return bubbleChangedAtTick; }

    /**
     * Client-side: notice a new packed value and start the matching fade. The
     * icon itself is deliberately kept when the field goes back to 0 so the
     * renderer has something to fade out.
     */
    private void tickBubbleRenderState() {
        int packed = this.entityData.get(BUBBLE);
        if (packed == renderedBubblePacked) return;

        renderedBubblePacked = packed;
        bubbleChangedAtTick  = tickCount;

        ThoughtIcon icon = ThoughtIcon.byNetworkId(packed & BUBBLE_ICON_MASK);
        if (icon != null) {
            renderedBubbleIcon   = icon;
            renderedBubbleSpeech = (packed & BUBBLE_SPEECH_BIT) != 0;
            bubbleShowing        = true;
        } else {
            bubbleShowing = false;
        }
    }

    /** Index into {@link #MOCAP_CLIPS}, or 0 when this NPC animates normally. */
    public int getMocapClip() {
        return this.entityData.get(MOCAP_CLIP);
    }

    /**
     * Server-side: put this NPC into mocap preview mode, looping one clip until set
     * back to 0. The preview controller runs last, so it overrides the task
     * animations for as long as it is on.
     */
    public void setMocapClip(int clip) {
        this.entityData.set(MOCAP_CLIP, clip < 0 || clip >= MOCAP_CLIPS.length ? 0 : clip);
        this.mocapTick = 0;
    }

    /**
     * Walks the NPC along the clip's root motion, so a step lands on the ground
     * instead of skating over it. See {@link MocapRootMotion} for why the travel
     * lives here rather than in the animation.
     */
    private void tickMocapRootMotion() {
        int clip = getMocapClip();
        if (clip <= 0 || clip >= MOCAP_CLIPS.length) {
            mocapTick = 0;
            return;
        }
        // A lineup is for comparing clips side by side, so its villagers stay on their
        // marks: root motion is right for a single preview, and would walk a row of
        // forty of them into each other.
        if (mocapHoldInPlace) return;

        Vec3 step = MocapRootMotion.step(MOCAP_CLIPS[clip], mocapTick++);
        if (step.lengthSqr() == 0)
            return;

        float yaw = getYRot() * ((float) Math.PI / 180f);
        Vec3 forward = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        Vec3 right = new Vec3(-forward.z, 0, forward.x);

        move(net.minecraft.world.entity.MoverType.SELF,
             forward.scale(-step.z).add(right.scale(step.x)));
    }

    /** @return the clip index for a name from {@link #MOCAP_CLIPS}, or -1 if unknown. */
    public static int mocapClipByName(String name) {
        for (int i = 0; i < MOCAP_CLIPS.length; i++) {
            if (MOCAP_CLIPS[i].equalsIgnoreCase(name)) return i;
        }
        return -1;
    }

    /**
     * Server-side: change animation and sync to clients.
     * Timed animations (finite duration) automatically return to IDLE.
     */
    public void setAnimation(VillagerAnimationState state) {
        if (previewAnimation != null || isProfessionAnimationPreview()) return;
        if (!level().isClientSide && state != getAnimation())
            com.alex.test.village.brain.TavernLife.counted(this, state);   // /vtest tavern info: what played tonight
        applyAnimation(state);
    }

    /**
     * One sword swing, with the clip paced so its whole slash fits inside
     * {@code swingTicks}: a higher-level defender swings faster, and the
     * animation has to keep up. Restarted from frame zero for every swing, and
     * held just past the interval so a fight does not dip into idle between
     * swings.
     *
     * <p>The pace covers the blend-in as well as the clip: GeckoLib plays the
     * {@link VillagerAnimationState#WORK_BLEND_TICKS} transition at the clip's
     * speed, so pacing the clip alone ran the swing past its interval and put
     * the blade behind the blow (see {@code GuardBalance.STRIKE_POINT}).
     */
    public void startAttackAnimation(int swingTicks) {
        if (level().isClientSide) return;
        int ticks = Math.max(1, swingTicks);
        if (getProfession().isGuardLike()) {
            // A drill: cut after cut, right then back from the left, slower while sad.
            startSwordSwing(nextCut(DRILL_CHAIN_GAP_TICKS), false, Math.round(ticks
                    * com.alex.test.village.villagers.guard.GuardBalance.STRIKE_POINT), attackAnimationTicks(ticks), true);
            if (lastSwing.endsLeft) animationTimer += DRILL_CHAIN_GAP_TICKS - com.alex.test.animation.GuardSwing.CHAIN_GAP_TICKS;
            return;
        }
        float animationTicks = VillagerAnimationState.cycleTicks(VillagerAnimationState.ATTACK)
                + VillagerAnimationState.WORK_BLEND_TICKS;
        this.entityData.set(WORK_ANIMATION_SPEED, Math.clamp(animationTicks / ticks, 0.25f, 4f));
        this.entityData.set(WORK_ANIMATION_SEQUENCE,
                this.entityData.get(WORK_ANIMATION_SEQUENCE) + 1);
        setAnimation(VillagerAnimationState.ATTACK);
        // A sad villager's clip plays slower (workClipSpeed); the state lasts the
        // whole of it, or the swing was cut off before the blade came through.
        animationTimer = attackAnimationTicks(ticks) + 2;
    }

    /** The last blow with the sword and when it was over (tickCount), server side: a cut from the left follows one from the right. */
    @Nullable private com.alex.test.animation.GuardSwing lastSwing;
    private int lastSwingEnd = Integer.MIN_VALUE / 2;
    /** At a drill the breath between two cuts is longer than in a fight; the cut back still follows. */
    private static final int DRILL_CHAIN_GAP_TICKS = 20;

    /** The plain cut a guard or captain makes next, server side: back from the left if the last blow ended there within {@code gap} ticks. */
    public com.alex.test.animation.GuardSwing nextCut(int gap) {
        return com.alex.test.animation.GuardSwing.nextCut(lastSwing, tickCount - lastSwingEnd, gap);
    }

    /**
     * One blow of a guard or captain, its blade arriving {@code strikeTicks} from now and the clip restarted from frame zero.
     *
     * @param stepsIn        he closes the last bit of the way while it plays: the legs walk (a thrust or a bash only)
     * @param lastsTicks     how long the blow keeps him
     * @param slowerWhenSad  at a drill a sad one swings slower. In a fight the server's blows keep their pace whatever the
     *                       mood, so the clip has to as well (it lagged behind the hit before 12-22).
     */
    public void startSwordSwing(com.alex.test.animation.GuardSwing swing, boolean stepsIn, int strikeTicks, int lastsTicks,
                                boolean slowerWhenSad) {
        if (level().isClientSide) return;
        float pace = com.alex.test.animation.GuardSwing.speed(strikeTicks);
        if (!slowerWhenSad) pace /= sadWorkPace();
        this.entityData.set(WORK_ANIMATION_SPEED, Math.clamp(pace, 0.25f, 4f));
        this.entityData.set(WORK_ANIMATION_SEQUENCE, swing.sequenceAfter(this.entityData.get(WORK_ANIMATION_SEQUENCE), stepsIn));
        setAnimation(VillagerAnimationState.ATTACK);
        // One that ends at his left hip waits there as long as the cut back may follow, or it would start from half way to ready.
        animationTimer = lastsTicks + 2 + (swing.endsLeft ? com.alex.test.animation.GuardSwing.CHAIN_GAP_TICKS : 0);
        lastSwing = swing;
        lastSwingEnd = tickCount + lastsTicks;
    }

    /** Server: a blow landed on the raised shield; clients play the jolt (a new work sequence while the shield is up). */
    public void joltShield() {
        if (level().isClientSide || !isShieldRaised() || getAnimation() == VillagerAnimationState.ATTACK) return;
        this.entityData.set(WORK_ANIMATION_SEQUENCE, this.entityData.get(WORK_ANIMATION_SEQUENCE) + 1);
    }

    /** Server: whether a shield is drawn on the left arm while it is not raised. */
    public void setShieldOnArm(boolean on) {
        if (this.entityData.get(SHIELD_ON_ARM) != on) this.entityData.set(SHIELD_ON_ARM, on);
    }

    /** Client: he has a shield on the arm, and is not sitting. It is drawn only while his sword is too (ShieldGeoLayer). */
    public boolean showsShieldOnArm() {
        return this.entityData.get(SHIELD_ON_ARM) && hasSwordMoves() && !isChairSeated();
    }

    /**
     * The butcher's blow: the overhead chop down onto the block (mixamo_attack_down,
     * played as FORGE), paced like {@link #startAttackAnimation} so blend and clip
     * fit inside {@code swingTicks} and restart from frame zero every blow.
     */
    public void startChopAnimation(int swingTicks) {
        if (level().isClientSide) return;
        int ticks = Math.max(1, swingTicks);
        float animationTicks = VillagerAnimationState.ATTACK_DOWN_TICKS + VillagerAnimationState.WORK_BLEND_TICKS;
        this.entityData.set(WORK_ANIMATION_SPEED, Math.clamp(animationTicks / ticks, 0.25f, 4f));
        this.entityData.set(WORK_ANIMATION_SEQUENCE,
                this.entityData.get(WORK_ANIMATION_SEQUENCE) + 1);
        setAnimation(VillagerAnimationState.FORGE);
        animationTimer = attackAnimationTicks(ticks) + 2;
    }

    /** How long a swing paced to {@code swingTicks} takes on screen: longer while sad. */
    public int attackAnimationTicks(int swingTicks) {
        return (int) Math.ceil(Math.max(1, swingTicks) / sadWorkPace());
    }

    /** Whether the shield is raised, for the block pose and the drawn shield. */
    public boolean isShieldRaised() {
        return this.entityData.get(SHIELD_RAISED);
    }

    /**
     * Client-only tuning aid, set by {@code /helditem shieldpose on}: every guard
     * and captain is drawn holding its shield up, so the shield's placement can
     * be adjusted without waiting for a fight. Never read on the server.
     */
    public static volatile boolean clientShieldPosePreview;

    /** Whether to draw this villager with its shield up: raised for real, or the client preview. */
    public boolean showsShieldUp() {
        return isShieldRaised()
                || (clientShieldPosePreview && level().isClientSide && getProfession().isGuardLike());
    }

    /**
     * Raises or lowers the shield, here and on every client. Raising also ends
     * a lingering swing so the block pose is not hidden behind it.
     */
    /**
     * Raises or lowers the shield for drill practice: the block clip plays at
     * its authored speed, so a raise held for the whole clip shows all of it.
     */
    public void raiseShieldForPractice(boolean up) {
        if (up) this.entityData.set(SHIELD_PRACTICE, true);
        setShieldRaised(up);
    }

    /** Whether the raised shield is drill practice (see {@link #raiseShieldForPractice}). */
    public boolean isShieldPractice() {
        return this.entityData.get(SHIELD_PRACTICE);
    }

    /** Whether the raised shield is the high cover rather than the close guard. */
    public boolean isShieldHigh() {
        return this.entityData.get(SHIELD_HIGH);
    }

    /** Picks the stance the shield is (or will be) raised in: high cover, or close guard. */
    public void setShieldHigh(boolean high) {
        if (isShieldHigh() != high) this.entityData.set(SHIELD_HIGH, high);
    }

    public void setShieldRaised(boolean raised) {
        if (!raised) {
            this.entityData.set(SHIELD_PRACTICE, false);
            setShieldHigh(false);
        }
        if (isShieldRaised() == raised) return;
        this.entityData.set(SHIELD_RAISED, raised);
        if (raised && getAnimation() == VillagerAnimationState.ATTACK) {
            setAnimation(VillagerAnimationState.IDLE);
        }
        if (raised) {
            this.entityData.set(WORK_ANIMATION_SPEED, 1f);
        } else {
            shieldStance.lower();
        }
    }

    /** Whether an enemy is close enough that the guard holds its ready pose when it is not swinging. */
    public boolean isCombatReady() {
        return this.entityData.get(COMBAT_READY);
    }

    public void setCombatReady(boolean ready) {
        if (isCombatReady() != ready) this.entityData.set(COMBAT_READY, ready);
    }

    /** This defender's shield stance; only meaningful on the server. */
    public ShieldStance shieldStance() {
        return shieldStance;
    }

    private void applyAnimation(VillagerAnimationState state) {
        float dur = VillagerAnimationState.getDuration(state);
        animationTimer = Float.isInfinite(dur) ? 0 : (int) dur;
        if (state == VillagerAnimationState.IDLE) this.entityData.set(WORK_ANIMATION_SPEED, 1f);
        this.entityData.set(ANIM_STATE, state.getId());
    }

    /** Start a complete paced work bout as a distinct client animation event. */
    public void startWorkAnimation(VillagerAnimationState state, float speed) {
        if (level().isClientSide) return;
        this.entityData.set(WORK_ANIMATION_SPEED, Math.clamp(speed, 0.25f, 3f));
        int next = this.entityData.get(WORK_ANIMATION_SEQUENCE) + 1;
        // A smith's clip is one whole job: whoever comes by halfway must see it from there, so its sequence says when it began.
        // So with the Sculptor's, and with the three who wake a statue: one clock for all of them.
        if ((state.isSmithProps() || state.isSculptMove()) && next - 1 != (int) level().getGameTime()) next = (int) level().getGameTime();
        this.entityData.set(WORK_ANIMATION_SEQUENCE, next);
        setAnimation(state);
    }

    /** The speed the last {@link #startWorkAnimation} asked for; 1 again after any idle moment. */
    public float getWorkAnimationSpeed() { return this.entityData.get(WORK_ANIMATION_SPEED); }

    /**
     * Server-side: the stack the cook's clips show in a fist (the fuel, the raw food, the
     * dish); {@link ItemStack#EMPTY} for none. A one-item copy is sent, only when it changes.
     * Drawn only: nothing is taken from or put into the cook's hands or pack.
     */
    public void setCookProp(ItemStack stack) {
        if (level().isClientSide) return;
        ItemStack shown = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        if (!ItemStack.matches(shown, this.entityData.get(COOK_PROP))) this.entityData.set(COOK_PROP, shown);
    }

    /** What the cook's clips show in a fist ({@link #setCookProp}); empty for none. */
    public ItemStack getCookProp() { return this.entityData.get(COOK_PROP); }

    /** Client: when {@link #getCookProp} last became something, or another thing than before, and what it is now. */
    private int cookPropSince;
    private ItemStack cookPropShown = ItemStack.EMPTY;

    /** Client: the tick (tickCount) the thing shown appeared; a good taken out in the middle of a talk grows from there (client CookProps). */
    public int cookPropSince() { return cookPropSince; }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        changesSeen++;
        if (DOWN_SECONDS.equals(key) && lowBox != downSeconds() > 0) {
            lowBox = downSeconds() > 0;
            refreshDimensions();
        }
        if (level().isClientSide) seeOutOfBed();
        if (ANIM_STATE.equals(key) && level().isClientSide && getAnimation().isBedUp()) {
            landBesideBed();
        }
        // Into bed, the other way: the sleeping place came just before this state (a lower data id, same packet).
        if (ANIM_STATE.equals(key) && level().isClientSide) {
            Vec3 was = new Vec3(xo, yo, zo);
            // Sat down on its edge and swung the legs up: it lies back from there, in the bed's own frame.
            if ((getAnimation() == VillagerAnimationState.BED_IN || getAnimation() == VillagerAnimationState.BED_LIE_BACK
                    || getAnimation() == VillagerAnimationState.BED_BOUNCE || getAnimation() == VillagerAnimationState.PATIENT_BED_IN
                    || getAnimation().isBedSleep() && bedCarry.gettingIn()) && isSleeping()) landInBed();
            seeBedReady();
            seeBedWay();
            bedCarry.state(this, getAnimation(), was, leftBedAt == tickCount,
                    getProfession() == Profession.CHILD ? com.alex.test.village.brain.BedEdge.CHILD_SIZE : 1.0, bedWay);
        }
        // Just come into view while it climbs into bed: the state came before the job, so before it was a child.
        if (PROFESSION_DATA.equals(key) && level().isClientSide && tickCount == 0 && getAnimation().isBedOn()
                && getProfession() == Profession.CHILD) {
            bedCarry.state(this, getAnimation(), position(), false, com.alex.test.village.brain.BedEdge.CHILD_SIZE, bedWay);
        }
        if (!COOK_PROP.equals(key) || !level().isClientSide) return;
        ItemStack shown = getCookProp();
        if (!shown.isEmpty() && !ItemStack.isSameItem(shown, cookPropShown)) cookPropSince = tickCount;
        cookPropShown = shown;
    }

    /** Server-side: the block the Builder's moves show, and the cell it goes in; null for none. Drawn only. */
    public void setBuildLoad(@Nullable BlockState load, @Nullable BlockPos cell) {
        if (level().isClientSide) return;
        this.entityData.set(BUILD_LOAD, Optional.ofNullable(load));
        this.entityData.set(BUILD_CELL, Optional.ofNullable(cell).map(BlockPos::immutable));
    }

    /** The block the Builder has in hand ({@link #setBuildLoad}); null for none. */
    @Nullable
    public BlockState getBuildLoad() { return this.entityData.get(BUILD_LOAD).orElse(null); }

    /** Client: a block or tool the Builder threw is drawn with him, so it still shows once he himself is out of view. */
    @Override
    public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        net.minecraft.world.phys.AABB box = super.getBoundingBoxForCulling();
        // The things a worker has on the block in front of him (client CookProps) reach 1.5 blocks ahead of him.
        if (getAnimation().propJob() != null) box = box.inflate(1, 0, 1);
        // A sleeper's box is a flat one at the pillow; sitting up, and a child bouncing, reach far out of it.
        if (getAnimation().isBedLyingMove()) box = box.inflate(1, 0, 1).expandTowards(0, 1.5, 0);
        if (downSeconds() != 0) box = box.inflate(1.2, 0, 1.2).expandTowards(0, borneBy() != 0 ? 2.5 : 1.5, 0);
        // What it has put down beside its bed is drawn with it (client BedsideGearView), a tile away from where it stood at most.
        BlockPos bedside = bedsideTile();
        if (bedside != null && bedside.closerThan(blockPosition(), 40))
            box = box.minmax(new net.minecraft.world.phys.AABB(bedside).inflate(1, 0.5, 1));
        BlockPos cell = getBuildCell();
        if (cell == null) cell = landedBuildCell();
        return cell == null || !cell.closerThan(blockPosition(), 40) ? box          // 32 up and 16 aside at most
                : box.minmax(new net.minecraft.world.phys.AABB(cell));
    }

    /** The cell that block goes in; null for none (a preview), without a block the one his thrown tool goes at. */
    @Nullable
    public BlockPos getBuildCell() { return this.entityData.get(BUILD_CELL).orElse(null); }

    /** R8 tavern dice (TavernDice, server side): the number the next throw shows and the seat at the table. */
    public void setTavernDie(int roll, int seat) {
        if (!level().isClientSide) this.entityData.set(TAVERN_DIE, roll + 8 * seat);
    }

    /** The number its throw shows, 1-6 (HeldItemGeoLayer turns that face up); 0 for none. */
    public int getTavernDieRoll() { return this.entityData.get(TAVERN_DIE) & 7; }

    private int diceSeat() { return this.entityData.get(TAVERN_DIE) >> 3; }

    /** 1 for a seated guest facing north or east, else 0: two wrestlers across a table face opposite ways, so they differ. */
    private int wrestleSide() {
        net.minecraft.core.Direction d = net.minecraft.core.Direction.fromYRot(this.yBodyRot);
        return d == net.minecraft.core.Direction.NORTH || d == net.minecraft.core.Direction.EAST ? 1 : 0;
    }

    /**
     * A bongo clip started now, in time with the band song. Its sequence is the game time
     * (not the next number), so a client that only draws the bard later (looking away at
     * the time, or just come within range) starts the clip that much further on and the
     * slaps stay on the beat ({@link #bongoClipLate}).
     */
    public void startBongoClip(VillagerAnimationState state) {
        if (level().isClientSide) return;
        this.entityData.set(WORK_ANIMATION_SPEED, 1f);
        setBongoSequence();
        setAnimation(state);
    }

    private void setBongoSequence() {
        int stamp = (int) level().getGameTime();
        if (stamp == this.entityData.get(WORK_ANIMATION_SEQUENCE)) stamp++;
        this.entityData.set(WORK_ANIMATION_SEQUENCE, stamp);
    }

    /**
     * Client: how many ticks ago a bongo clip with this sequence (its start's game time)
     * started, kept under the blend in + one clip length so the loop shows the same point;
     * 0 when it is no time stamp (an old counter) or just now.
     */
    private double bongoClipLate(int startedAt, float partialTick) {
        double late = ((int) level().getGameTime() - startedAt) + partialTick;
        if (late <= 1 || late > 1200) return 0;
        double length = getAnimation() == VillagerAnimationState.BONGOS_JAM
                ? VillagerAnimationState.BONGOS_JAM_TICKS : VillagerAnimationState.BONGOS_PLAY_TICKS;
        int blend = VillagerAnimationState.WORK_BLEND_TICKS;
        return late < blend ? late : blend + (late - blend) % length;
    }

    public VillagerAnimationState getAnimation() {
        return VillagerAnimationState.byId(this.entityData.get(ANIM_STATE));
    }

    /**
     * Server-side: an add-on's move ({@link com.alex.test.api.VillagerAnimations}) on the work track, a bout of its own
     * like {@link #startWorkAnimation}. {@link #getAnimation} reads IDLE meanwhile; whatever is set next replaces it.
     */
    public void playRegisteredAnimation(com.alex.test.api.VillagerAnimations.State state, float speed) {
        if (level().isClientSide || previewAnimation != null || isProfessionAnimationPreview()) return;
        this.entityData.set(WORK_ANIMATION_SPEED, Math.clamp(speed, 0.25f, 3f));
        this.entityData.set(WORK_ANIMATION_SEQUENCE, this.entityData.get(WORK_ANIMATION_SEQUENCE) + 1);
        animationTimer = state.ticks();
        this.entityData.set(ANIM_STATE, state.id());
    }

    /** The add-on move playing now, or null for any of TownTopia's own states. */
    @Nullable
    public com.alex.test.api.VillagerAnimations.State registeredAnimation() {
        return com.alex.test.api.VillagerAnimations.byId(this.entityData.get(ANIM_STATE));
    }

    /**
     * chop_controller's clip speed: the synced pace, and a sad villager works at
     * SAD_WORK_PACE with its clips to match. Not the archer's shot: its release
     * frame is paced to the moment the arrow leaves, which sadness does not delay.
     * Nor a mage's cast, paced the same way to the moment its spell leaves.
     * Nor the pair dance: a sad partner slowed down would kick out of step.
     */
    public double workClipSpeed() {
        double pace = basePace(getAnimation());
        return swingsSword() ? pace * guardClips.swingPace() : pace;
    }

    private double basePace(VillagerAnimationState state) {
        if (state == VillagerAnimationState.GUARD_STANCE || state == VillagerAnimationState.GUARD_STAND_OVER) return 1.0;
        double pace = entityData.get(WORK_ANIMATION_SPEED) * state.clipPace();
        // The bass and violin always play at their own tempo: plucks and bow turns land on the notes.
        if (state.isOnTheBeat()) return 1.0;
        // The Builder's block is in its cell when the real one appears there.
        return state == VillagerAnimationState.AIM || state.isMageCast()
                || state.isBuilderWork()
                // The Sculptor's block and his hits, and the three of a waking statue: on the server's clock.
                || state.isSculptMove() && !state.isRelicProps()
                // Two readers over one page stay in step, and the hours of the evening are the same for a sad one.
                || state.isLibraryMove() || state == VillagerAnimationState.READ
                // The Cleric's hands are on somebody.
                || state.isCareMove()
                || state == VillagerAnimationState.JAZZ_PAIR_R
                || state == VillagerAnimationState.JAZZ_PAIR_L ? pace : pace * sadWorkPace();
    }

    /** The synced work sequence: a new number is a new clip start. */
    public int workSequence() {
        return entityData.get(WORK_ANIMATION_SEQUENCE);
    }

    /** Client: the work sequence as last seen by the tick, drawn or not, and the tick it came in. */
    private int seenWorkSequence = Integer.MIN_VALUE, seenWorkSequenceTick;
    /** Client: that sequence came in while he was already here, so {@link #seenWorkSequenceTick} is when it really began. */
    private boolean sawWorkBegin;

    /**
     * Starts a miner's swing, which plays on until MINE ends. Like {@link #startWorkAnimation}, but the sequence is
     * the game time of the start, so that somebody who comes into view later still sees it in time with the hits.
     */
    public void startMinerSwing(float speed) {
        if (level().isClientSide) return;
        this.entityData.set(WORK_ANIMATION_SPEED, Math.clamp(speed, 0.25f, 3f));
        this.entityData.set(WORK_ANIMATION_SEQUENCE, (int) level().getGameTime());
        setAnimation(VillagerAnimationState.MINE);
    }

    /** Starts a farmer's job: every move of it is worked out from this one number, here and on every screen ({@link com.alex.test.animation.FarmShow}). */
    public void startFarmShow(VillagerAnimationState animation, int number) {
        if (level().isClientSide) return;
        this.entityData.set(WORK_ANIMATION_SPEED, isProfessionAnimationPreview() ? entityData.get(WORK_ANIMATION_SPEED) : 1f);
        this.entityData.set(WORK_ANIMATION_SEQUENCE, number);
        setAnimation(animation);
    }

    /** What of the farmer's work his moves are for now, or null: other work, or no farmer. A miner scoops water and lava with his bucket moves. */
    @Nullable
    public com.alex.test.animation.FarmMove.Kind farmShowKind() {
        if (getProfession() != Profession.FARMER && (getProfession() != Profession.MINER
                || getAnimation() != VillagerAnimationState.FARM_DIP && getAnimation() != VillagerAnimationState.FARM_BAIL)) return null;
        com.alex.test.animation.FarmMove.Kind kind = getAnimation().farmKind();
        return kind != null && com.alex.test.animation.FarmShow.has(kind) ? kind : null;
    }

    /** Client: his moves at this job, as this computer shows them. */
    public com.alex.test.animation.FarmShowPlayer farmShow() {
        return farmShow;
    }

    /** Known on both sides, and the same for life: his pace, his swings and his order of moves come from it. */
    public UUID farmOwnId() {
        return getUUID();
    }

    /** Server: how many jobs he has begun, so no two in a row look the same. */
    private int farmCount = -1;

    public int nextFarmCount() {
        if (farmCount < 0) farmCount = random.nextInt(com.alex.test.animation.FarmShow.COUNTS);
        return farmCount = (farmCount + 1) % com.alex.test.animation.FarmShow.COUNTS;
    }

    /** A farmer swinging his hoe at a tile, or his axe at a melon or pumpkin. */
    public boolean swingsFarmTool() {
        VillagerAnimationState state = getAnimation();
        return getProfession() == Profession.FARMER && (state == VillagerAnimationState.TILL
                || state == VillagerAnimationState.TILL_SKILLED || state == VillagerAnimationState.HARVEST_CHOP);
    }

    /** Client: the miner's swing that was last started on screen, by its work sequence. */
    private int drawnMinerSequence = Integer.MIN_VALUE;

    /**
     * chop_controller, each drawn frame: a miner's swing that began a while ago (he was not drawn, or not even
     * loaded here) is shown that far on, so the pickaxe still lands with the hits the server counts (MinerActivity).
     */
    private void startMinerClip(software.bernie.geckolib.animation.AnimationState<NpcEntity> state, boolean playing) {
        if (!(state.getController() instanceof com.alex.test.animation.PhaseKeepingController<?> keep)) return;
        boolean mining = playing && isMinerAtRock();
        int sequence = workSequence();
        keep.blendWith(mining ? software.bernie.geckolib.animation.EasingType.EASE_IN_OUT_SINE : null);   // the pickaxe goes up in one move
        if (!mining || sequence == drawnMinerSequence) return;
        drawnMinerSequence = sequence;
        // the game clock here runs ahead of a server that lags, so it only counts for a swing he already was at when he came into view
        boolean ticked = sequence == seenWorkSequence;
        boolean sawItBegin = ticked ? sawWorkBegin : seenWorkSequence != Integer.MIN_VALUE;
        int late = !sawItBegin ? (int) level().getGameTime() - sequence : ticked ? tickCount - seenWorkSequenceTick : 0;
        if (late > MINER_LATE_TICKS && late < 24000) {
            workClipStartTick = tickCount - late;
            keep.startLate(late + state.getPartialTick());
        }
    }

    /** A swing seen this much later than it was started is not late yet: that is the way over the network. */
    private static final int MINER_LATE_TICKS = 1;

    /** Client: the lumberjack's moves at a tree, as this computer shows them. */
    public LumberShowPlayer lumberShow() {
        return lumberShow;
    }

    /** A lumberjack's tree is on: his moves come from {@link #lumberShowNumber}. */
    public boolean playsLumberShow() {
        return getAnimation() == VillagerAnimationState.LUMBER_CHOP;
    }

    /** The synced number his moves at this tree are worked out from ({@link LumberShow#pack}): the work sequence. */
    public int lumberShowNumber() {
        return entityData.get(WORK_ANIMATION_SEQUENCE);
    }

    /**
     * Starts a lumberjack's show at a tree: every move of it, up to the fall and the ending after it, is worked out
     * from this one number on the server and on every client ({@link LumberShow}). Renew the state with
     * {@link #setAnimation} while it runs; only a change of plan (he stopped, or got sad) needs a new show.
     */
    public void startLumberShow(int number, float axeSpeed) {
        if (level().isClientSide) return;
        this.entityData.set(WORK_ANIMATION_SPEED, Math.clamp(axeSpeed, 0.25f, 3f));
        this.entityData.set(WORK_ANIMATION_SEQUENCE, number);
        setAnimation(VillagerAnimationState.LUMBER_CHOP);
    }

    /**
     * 0..count-1 for this farm job, from the synced bout counter and the entity id: every
     * client agrees, nothing is sent, and it stays put for the
     * whole job (the two planting clips start from different poses, so a switch mid job would jump).
     */
    private int farmVariant(int salt, int count) {
        int h = (entityData.get(WORK_ANIMATION_SEQUENCE) + salt) * 0x9E3779B1 + getId() * 0x85EBCA6B;
        h ^= h >>> 15;
        h *= 0x2C1B3C6D;
        h ^= h >>> 13;
        return Math.floorMod(h >>> 3, count);
    }

    /** Client: the work sequence of the druid's running move, and the tick this client saw it start, drawn or not. */
    private int druidMoveSequence = -1, druidMoveSeenTick;

    private void tickDruidMove() {
        if (!getAnimation().isDruidWork()) {
            druidMoveSequence = -1;
            return;
        }
        int sequence = entityData.get(WORK_ANIMATION_SEQUENCE);
        if (sequence == druidMoveSequence) return;
        druidMoveSequence = sequence;
        druidMoveSeenTick = tickCount;
    }

    /**
     * Client: how many ticks ago a druid's move started that is only drawn now (the player looked away), kept under
     * its blend in + length, so that a hit still lands as the tree or the rock grows; 0 when it started just now.
     * Two ticks short of the end of one played once: past it on its first frame, GeckoLib would play it again.
     */
    private double druidMoveLate(int sequence, float partialTick) {
        if (sequence != druidMoveSequence) return 0;
        return lateInMove(tickCount - druidMoveSeenTick + partialTick, getAnimation().isDruidLoop());
    }

    /** {@code late} ticks after its start, how far on the current work clip is shown (see {@link #druidMoveLate}). */
    private double lateInMove(double late, boolean loops) {
        return lateInMove(late, loops, VillagerAnimationState.WORK_BLEND_TICKS);
    }

    private double lateInMove(double late, boolean loops, int blendTicks) {
        if (late <= 2) return 0;
        double speed = Math.max(0.1, workClipSpeed());
        double blend = blendTicks / speed;
        double length = VillagerAnimationState.cycleTicks(getAnimation()) / speed;
        if (late < blend) return late;
        return loops ? blend + (late - blend) % length : Math.min(late, blend + length - 2);
    }

    /**
     * The same for a butcher's or rancher's move. The butcher's lengths are written down with the blend in already, and his
     * blows' at double speed: taken as the others' he would be shown past a move's end, and play it all again.
     */
    private double lateInPlay(double late) {
        if (late <= 2) return 0;
        VillagerAnimationState move = getAnimation();
        boolean loops = move.isButcherLoop();
        double speed = Math.max(0.1, workClipSpeed());
        double blend = VillagerAnimationState.WORK_BLEND_TICKS / speed;
        double clip = VillagerAnimationState.cycleTicks(move);
        if (move.isButcherWork() && !loops) clip = clip * move.clipPace() - VillagerAnimationState.WORK_BLEND_TICKS;
        double length = clip / speed;
        if (late < blend) return late;
        return loops ? blend + (late - blend) % length : Math.min(late, blend + length - 2);
    }

    /** Client: the tick the smith's running clip started on, from when it came in while he is not drawn. */
    public int smithClipStartTick() {
        return workSequence() == renderedWorkAnimationSequence ? workClipStartTick : seenWorkSequenceTick;
    }

    /** Client: the bones show the running work move; not yet on the first frame or two of one while they are only replayed. */
    public boolean isWorkMovePosed() {
        return workSequence() == renderedWorkAnimationSequence;
    }

    /** Client: how far the smith's running clip is, in its own ticks, its blend in first. */
    public float smithClipTicks(float partialTick) {
        return (float) ((tickCount + partialTick - smithClipStartTick()) * workClipSpeed());
    }

    /** Client: the tick the running work clip started on (its blend in comes first). */
    public int workClipStartTick() {
        return workClipStartTick;
    }

    /** Goes up by one every time a work clip is started from its first frame, seen on this screen or not. */
    public int getWorkAnimationSequence() {
        return entityData.get(WORK_ANIMATION_SEQUENCE);
    }

    /** Client: clip ticks since the running work clip started, at its speed, blend in included. */
    public float workClipTicks(float partialTick) {
        return (float) ((tickCount + partialTick - workClipStartTick) * workClipSpeed());
    }

    /**
     * Client: the same for a cook's, butcher's or rancher's move, from its exact start: from a whole tick it would be up to a
     * tick off, and their things would wait at the first picture. (The cook's track does not set the work clip's start at all.)
     */
    public float propMoveTicks(float partialTick) {
        return (float) ((tickCount + partialTick - propMoveStart) * workClipSpeed());
    }

    /**
     * Client: how far the bow in this archer's hand is drawn, 0..1, read off where
     * the shot clip is; -1 when no string is drawn (not shooting, or the arrow has
     * left). The clip runs the work blend first, both at the clip's speed.
     */
    public float bowDraw() {
        if (getAnimation() != VillagerAnimationState.AIM) return -1f;
        float clipTicks = (float) ((tickCount - workClipStartTick) * workClipSpeed())
                - VillagerAnimationState.WORK_BLEND_TICKS;
        // /villager preview loops the clip in place rather than restarting it: every loop draws again.
        if (isProfessionAnimationPreview() && clipTicks > 0) clipTicks %= VillagerAnimationState.AIM_CLIP_TICKS;
        if (clipTicks >= VillagerAnimationState.AIM_RELEASE_TICKS) return -1f;
        return VillagerAnimationState.aimDraw(clipTicks);
    }

    /**
     * Server-side preview for {@code /villager npc_anim}: plays {@code state}
     * from its first frame and holds it for {@code ticks}, whatever the brain
     * sets meanwhile; the brain keeps the villager standing still until it ends.
     * {@code null} ends a preview now.
     */
    public void previewAnimation(@Nullable VillagerAnimationState state, int ticks) {
        if (isProfessionAnimationPreview()) return;
        // The Tradesman's moves show a good, which his work gives him at other times; it goes with the preview. So does the
        // thing the Teacher's lesson is about.
        if (state != null && (state.isTrade() || state.showsLessonThing())) setCookProp(previewCookProp(state));
        else if (previewAnimation != null && (previewAnimation.isTrade() || previewAnimation.showsLessonThing())) setCookProp(ItemStack.EMPTY);
        previewAnimation = null;
        this.entityData.set(ANIM_PREVIEW, state != null);
        if (state == null) {
            applyAnimation(VillagerAnimationState.IDLE);
            return;
        }
        long now = level().getGameTime();
        applyAnimation(VillagerAnimationState.IDLE);
        previewAnimation = state;
        previewStartAt = now + PREVIEW_RESTART_TICKS;
        previewUntil = previewStartAt + Math.max(1, ticks);
    }

    public boolean isPreviewingAnimation() { return previewAnimation != null || isProfessionAnimationPreview(); }

    public boolean isProfessionAnimationPreview() {
        return entityData.get(PROFESSION_ANIMATION_PREVIEW);
    }

    /** A detached, persistent command puppet; its job animations never perform work. */
    public void startProfessionAnimationPreview(float speed) {
        if (level().isClientSide) return;
        previewAnimation = null;
        entityData.set(ANIM_PREVIEW, false);
        entityData.set(PROFESSION_ANIMATION_PREVIEW, true);
        entityData.set(WORK_ANIMATION_SPEED, Float.isFinite(speed)
                ? Math.clamp(speed, ProfessionAnimationPreview.MIN_SPEED, ProfessionAnimationPreview.MAX_SPEED) : 1f);
        professionPreviewIndex = 0;
        if (professionPreviewOnly != null) {
            var clips = ProfessionAnimationPreview.clips(getProfession());
            for (int i = 0; i < clips.size(); i++) if (clips.get(i).state() == professionPreviewOnly) professionPreviewIndex = i;
        }
        // A blacksmith gets its anvil, smithing table or furnace on the next tile (a cook its
        // table, furnace, smoker or campfire; a cartographer its map table, road tile or post), so it
        // stands in the middle of its own tile facing square on, as at its work.
        if (getProfession() == com.alex.test.village.villagers.core.Profession.MINER
                || getProfession() == com.alex.test.village.villagers.core.Profession.RELIC_HUNTER
                || getProfession() == com.alex.test.village.villagers.core.Profession.FARMER
                || getProfession() == com.alex.test.village.villagers.core.Profession.BLACKSMITH
                || getProfession() == com.alex.test.village.villagers.core.Profession.BUTCHER
                || getProfession() == com.alex.test.village.villagers.core.Profession.DRUID
                || getProfession() == com.alex.test.village.villagers.core.Profession.TRADESMAN
                || getProfession() == com.alex.test.village.villagers.core.Profession.TEACHER
                || getProfession() == com.alex.test.village.villagers.core.Profession.CARTOGRAPHER
                || getProfession() == com.alex.test.village.villagers.core.Profession.COOK) {
            BlockPos tile = blockPosition();
            setPos(tile.getX() + 0.5, getY(), tile.getZ() + 0.5);
            setYRot(net.minecraft.core.Direction.fromYRot(getYRot()).toYRot());
        }
        // A lumberjack gets a little oak, and stands as far from it as at work.
        if (getProfession() == com.alex.test.village.villagers.core.Profession.LUMBERJACK) {
            net.minecraft.core.Direction facing = net.minecraft.core.Direction.fromYRot(getYRot());
            if (previewTree == null && level() instanceof ServerLevel
                    && !com.alex.test.village.villagers.lumberjack.LumberPreviewTree.standsAtATree(this, facing)) {
                // Side on to whoever called him, who looks at his front, the tree to their right.
                facing = facing.getCounterClockWise();
                double back = com.alex.test.village.villagers.lumberjack.LumberPreviewTree.STAND - 1.0;
                BlockPos tile = blockPosition();
                setPos(tile.getX() + 0.5 - facing.getStepX() * back, getY(), tile.getZ() + 0.5 - facing.getStepZ() * back);
            }
            setYRot(facing.toYRot());
            yBodyRot = yHeadRot = getYRot();
            if (previewTree == null) previewTree = com.alex.test.village.villagers.lumberjack.LumberPreviewTree.inFrontOf(this);
        }
        professionPreviewPosition = position();
        professionPreviewYaw = getYRot();
        setNoAi(true);
        setNoGravity(true);
        beginProfessionPreviewClip();
        holdProfessionPreviewInPlace();
    }

    private void beginProfessionPreviewClip() {
        var clips = ProfessionAnimationPreview.clips(getProfession());
        professionPreviewIndex = Math.floorMod(professionPreviewIndex, clips.size());
        var clip = clips.get(professionPreviewIndex);
        // applyAnimation(IDLE) resets work speed for ordinary villagers; keep
        // the selected multiplier even for professions whose work pose is idle.
        float speed = entityData.get(WORK_ANIMATION_SPEED);
        applyAnimation(clip.state());
        entityData.set(WORK_ANIMATION_SPEED, speed);
        animationTimer = 0;
        int treeEnding = com.alex.test.village.villagers.lumberjack.LumberPreviewTree.ending(professionPreviewIndex);
        if (getProfession().isGuardLike()) beginGuardPreview(clip, speed);
        else if (clip.state().isBongos()) setBongoSequence();
        else if (previewTree != null) startLumberShow(previewTree.nextShow(this, treeEnding), speed);
        else if (isMinerAtRock()) startMinerSwing(speed);
        else if (farmShowKind() != null) startPreviewFarmShow(clip.state());
        else entityData.set(WORK_ANIMATION_SEQUENCE, entityData.get(WORK_ANIMATION_SEQUENCE) + 1);
        professionPreviewTicks = clip.previewTicks(speed);
        professionPreviewElapsed = 0;
        placePreviewStation(clip.state());
        if (clip.state().isButcherWork()) showPreviewLead(clip.state() == VillagerAnimationState.BUTCHER_LEAD_WALK);
        setBuildLoad(previewBuildLoad(clip.state()), null);
        setCookProp(previewTree == null ? previewCookProp(clip.state())
                : (treeEnding & LumberShow.PLANT) != 0 ? new ItemStack(net.minecraft.world.item.Items.OAK_SAPLING) : ItemStack.EMPTY);
        if (isMinerAtRock()) placePreviewRock();
        if (clip.state().isRelicBrush()) placePreviewEarth(clip.state());
        showPreviewTool(clip.state());
        setCustomName(Component.literal(getProfession().displayName() + " preview: "
                + clip.label() + " (" + speed + "x)"));
        setCustomNameVisible(true);
    }

    /** A butcher's or rancher's preview walking its cow: the lead in hand, as LeadSupply shows it at work; after it the tool it was given. */
    private void showPreviewLead(boolean lead) {
        ItemStack held = getMainHandItem();
        if (held.is(net.minecraft.world.item.Items.LEAD) == lead) return;
        if (lead) previewTool = held.copy();
        boolean sword = !lead && getProfession() == com.alex.test.village.villagers.core.Profession.BUTCHER;
        setItemSlot(EquipmentSlot.MAINHAND, lead ? new ItemStack(net.minecraft.world.item.Items.LEAD)
                : sword ? new ItemStack(net.minecraft.world.item.Items.IRON_SWORD) : ItemStack.EMPTY);
        if (!lead && !previewTool.isEmpty()) setItemSlot(EquipmentSlot.MAINHAND, previewTool);
    }

    /** What a butcher's or rancher's preview had in hand before the lead; empty after a reload in the middle of it. */
    private ItemStack previewTool = ItemStack.EMPTY;

    /** A guard's preview: the shield up or down and the blow of this clip, played by {@link #workClip} as in a fight. */
    private void beginGuardPreview(ProfessionAnimationPreview.Clip clip, float speed) {
        setShieldOnArm(true);
        setShieldRaised(clip.shieldUp());
        setShieldHigh(clip.shieldHigh());
        var blow = clip.blow();
        if (blow != null) {
            entityData.set(WORK_ANIMATION_SEQUENCE, blow.sequenceAfter(entityData.get(WORK_ANIMATION_SEQUENCE), false));
        }
        entityData.set(WORK_ANIMATION_SPEED, speed);   // raising a shield sets it to 1
    }

    /** The block a blacksmith preview works at, put on the tile in front; null when none is placed. */
    @Nullable private BlockPos previewStationPos;
    /** The oak a lumberjack preview fells; null for every other preview. */
    @Nullable private com.alex.test.village.villagers.lumberjack.LumberPreviewTree previewTree;
    /** The still animal a rancher's or butcher's preview works on (RanchPreviewAnimal, ButcherPreviewAnimal); null for none. Never saved. */
    @Nullable private net.minecraft.world.entity.animal.Animal previewAnimal;
    /** Ticks since the preview's current clip started. */
    private int professionPreviewElapsed;

    /**
     * Puts the block this clip works at in front of a blacksmith or cook preview (the clips are
     * made against the next tile, tools/smith and tools/chef): the anvil with a long side to him, the smithing
     * table, a lit furnace facing the smith; for the cook a crafting table, a lit furnace (a lit
     * smoker for the smoke wave) or a lit campfire, and nothing for the chef's kiss; for the cartographer a cartography
     * table for its three table clips. The last one goes first; a tile that is not empty is left alone.
     */
    private void placePreviewStation(VillagerAnimationState clip) {
        removePreviewStation();
        if (getProfession() != com.alex.test.village.villagers.core.Profession.BLACKSMITH
                && getProfession() != com.alex.test.village.villagers.core.Profession.FARMER
                && getProfession() != com.alex.test.village.villagers.core.Profession.BUTCHER
                && getProfession() != com.alex.test.village.villagers.core.Profession.DRUID
                && getProfession() != com.alex.test.village.villagers.core.Profession.TRADESMAN
                && getProfession() != com.alex.test.village.villagers.core.Profession.TEACHER
                && getProfession() != com.alex.test.village.villagers.core.Profession.CARTOGRAPHER
                && getProfession() != com.alex.test.village.villagers.core.Profession.ENCHANTER
                && getProfession() != com.alex.test.village.villagers.core.Profession.RELIC_HUNTER
                && getProfession() != com.alex.test.village.villagers.core.Profession.COOK) return;
        net.minecraft.core.Direction facing = net.minecraft.core.Direction.fromYRot(getYRot());
        net.minecraft.world.level.block.state.BlockState block = switch (clip) {
            // The clips are made for the anvil's long side toward him (tools/smith). A vanilla
            // anvil's top runs across its FACING, so the anvil faces his right.
            case SMITH_MAKE_3, SMITH_MAKE_2, SMITH_MAKE_1, SMITH_LIGHT_3, SMITH_LIGHT_2, SMITH_LIGHT_1,
                 SMITH_MELT_3, SMITH_MELT_2, SMITH_MELT_1, SMITH_BOOK -> net.minecraft.world.level.block.Blocks.ANVIL.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.AnvilBlock.FACING, facing.getClockWise());
            case ENCH_PULL, ENCH_STUDY, ENCH_AHA -> net.minecraft.world.level.block.Blocks.BOOKSHELF.defaultBlockState();
            case ENCH_LAY_OUT, ENCH_CRUSH, ENCH_WRITE, ENCH_REACH, ENCH_PAGE, ENCH_STRUGGLE, ENCH_SEAL, ENCH_PAPER, ENCH_BIND,
                 ENCH_FIT, ENCH_OMEN, ENCH_TAKEN, ENCH_HOLLOW, ENCH_TWITCH, ENCH_DROPPED, ENCH_SLAM ->
                    net.minecraft.world.level.block.Blocks.ENCHANTING_TABLE.defaultBlockState();
            case HARVEST_CHOP -> net.minecraft.world.level.block.Blocks.MELON.defaultBlockState();
            case SMITH_NETHERITE -> net.minecraft.world.level.block.Blocks.SMITHING_TABLE.defaultBlockState();
            case BUTCHER_GRIND, BUTCHER_CHECK_EDGE, RELIC_GRIND_A, RELIC_GRIND_B, RELIC_GRIND_C, RELIC_GRIND_DONE -> net.minecraft.world.level.block.Blocks.GRINDSTONE.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.GrindstoneBlock.FACE,
                            net.minecraft.world.level.block.state.properties.AttachFace.FLOOR)
                    .setValue(net.minecraft.world.level.block.GrindstoneBlock.FACING, facing);
            case BUTCHER_STEEL, BUTCHER_CUT_BIG, BUTCHER_CUT_CHICKEN, BUTCHER_FINISH ->
                    net.minecraft.world.level.block.Blocks.STRIPPED_OAK_LOG.defaultBlockState();
            case SMITH_STOKE, SMITH_TEND, SMITH_TAKE_OUT,
                 COOK_FUEL_IN, COOK_PEEL_IN, COOK_PEEL_OUT, COOK_HEAT_PEEK, COOK_HEAT_STAND ->
                    net.minecraft.world.level.block.Blocks.FURNACE.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.FurnaceBlock.FACING, facing.getOpposite())
                    .setValue(net.minecraft.world.level.block.FurnaceBlock.LIT, true);
            case RELIC_KILN_IN, RELIC_KILN_WAIT_A, RELIC_KILN_WAIT_B, RELIC_KILN_WAIT_C, RELIC_KILN_OUT, RELIC_KILN_IN_SIDE, RELIC_KILN_OUT_SIDE ->
                    net.minecraft.world.level.block.Blocks.FURNACE.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.FurnaceBlock.FACING, clip == VillagerAnimationState.RELIC_KILN_IN_SIDE
                            || clip == VillagerAnimationState.RELIC_KILN_OUT_SIDE ? facing.getClockWise() : facing.getOpposite())
                    .setValue(net.minecraft.world.level.block.FurnaceBlock.LIT, true);
            case COOK_STEW_CHOP, COOK_STEW_STIR, COOK_DOUGH_KNEAD, COOK_DOUGH_ROLL, COOK_POLISH,
                 COOK_CARVE, COOK_SHOW_PLATE, RELIC_POT_A, RELIC_POT_B, RELIC_CRAFT_A, RELIC_CRAFT_B ->
                    net.minecraft.world.level.block.Blocks.CRAFTING_TABLE.defaultBlockState();
            case COOK_SMOKE_WAVE -> net.minecraft.world.level.block.Blocks.SMOKER.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.SmokerBlock.FACING, facing.getOpposite())
                    .setValue(net.minecraft.world.level.block.SmokerBlock.LIT, true);
            case COOK_CAMP_WAIT, COOK_PAN_SHAKE, COOK_PAN_FLIP ->
                    net.minecraft.world.level.block.Blocks.CAMPFIRE.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.CampfireBlock.FACING, facing.getOpposite())
                    .setValue(net.minecraft.world.level.block.CampfireBlock.LIT, true);
            case CARTO_DRAW, CARTO_ROLL, CARTO_STUDY ->
                    net.minecraft.world.level.block.Blocks.CARTOGRAPHY_TABLE.defaultBlockState();
            // The druid kneels and heaves at a sapling (a look only: it is taken away before the next move).
            case DRUID_TREE_KNEEL, DRUID_TREE_COAX, DRUID_TREE_WHISPER, DRUID_TREE_SOIL, DRUID_TREE_RISE, DRUID_TREE_DRAW,
                 DRUID_TREE_SWAY, DRUID_TREE_BREATHER, DRUID_TREE_BURST ->
                    net.minecraft.world.level.block.Blocks.OAK_SAPLING.defaultBlockState();
            // The Tradesman digs in an open barrel, and counts his emeralds into one.
            case TRADE_RUMMAGE, TRADE_PAYIN -> net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.BarrelBlock.FACING, net.minecraft.core.Direction.UP)
                    .setValue(net.minecraft.world.level.block.BarrelBlock.OPEN, true);
            // The same with a barrel lying on its side, its lid towards him.
            case TRADE_RUMMAGE_LOW, TRADE_PAYIN_LOW -> net.minecraft.world.level.block.Blocks.BARREL.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.BarrelBlock.FACING, facing.getOpposite())
                    .setValue(net.minecraft.world.level.block.BarrelBlock.OPEN, true);
            // The Teacher teaches behind his lectern, and marks on it: with a book of his own, or in the one that lies there.
            case TEACH_SHOW, TEACH_EXPLAIN, TEACH_POINT, TEACH_ACT_SWING, TEACH_ACT_SWORD, TEACH_ACT_BOW, TEACH_ACT_FOOD,
                 TEACH_ACT_SMALL, TEACH_READ_ALOUD, TEACH_READ_QUIET, TEACH_MARK, TEACH_MARK_OWN, TEACH_QUESTION ->
                    net.minecraft.world.level.block.Blocks.LECTERN.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LecternBlock.FACING, facing.getOpposite())
                    .setValue(net.minecraft.world.level.block.LecternBlock.HAS_BOOK, clip == VillagerAnimationState.TEACH_MARK_OWN);
            default -> null;
        };
        if (block == null) return;
        BlockPos pos = blockPosition().relative(facing);
        if (!level().getBlockState(pos).isAir() || !block.canSurvive(level(), pos)) return;
        level().setBlock(pos, block, net.minecraft.world.level.block.Block.UPDATE_ALL);
        previewStationPos = pos;
    }

    /**
     * A miner preview's block: stone at the height of his head (the floor is already there), which takes his
     * hits as at work ({@link #tickPreviewRock}).
     */
    private void placePreviewRock() {
        BlockPos pos = blockPosition().relative(net.minecraft.core.Direction.fromYRot(getYRot())).above();
        if (!level().getBlockState(pos).isAir()) return;
        level().setBlock(pos, net.minecraft.world.level.block.Blocks.STONE.defaultBlockState(),
                net.minecraft.world.level.block.Block.UPDATE_ALL);
        level().destroyBlockProgress(getId(), pos, -1);
        previewStationPos = pos;
    }

    /** A Delver preview's block of earth, at the height this clip is made for; for the floor beside him the floor will do. */
    private void placePreviewEarth(VillagerAnimationState clip) {
        BlockPos pos = blockPosition().relative(net.minecraft.core.Direction.fromYRot(getYRot()));
        if (clip == VillagerAnimationState.RELIC_BRUSH_HIGH) pos = pos.above();
        if (clip == VillagerAnimationState.RELIC_BRUSH_LOW || !level().getBlockState(pos).isAir()) return;
        level().setBlock(pos, net.minecraft.world.level.block.Blocks.COARSE_DIRT.defaultBlockState(), net.minecraft.world.level.block.Block.UPDATE_ALL);
        previewStationPos = pos;
    }

    /** That stone's hits, as at work: sound, chips and more cracks with each, gone with the last. */
    private void tickPreviewRock(int ticks) {
        boolean melon = swingsFarmTool() && getAnimation() == VillagerAnimationState.HARVEST_CHOP;
        if (previewStationPos == null || !melon && !isMinerAtRock() || !(level() instanceof ServerLevel server)) return;
        float speed = entityData.get(WORK_ANIMATION_SPEED);
        java.util.List<Integer> blows = melon ? previewBlows() : java.util.List.of();
        int hits = melon ? blows.size() : ProfessionAnimationPreview.MINER_HITS;
        for (int hit = 1; hit <= hits; hit++) {
            if (ticks != (melon ? (int) Math.ceil(blows.get(hit - 1) / speed) : MinerSwing.hitTick(hit, speed))) continue;
            if (hit < hits) {
                com.alex.test.village.villagers.miner.MinerHit.strike(server, this, previewStationPos);
                server.destroyBlockProgress(getId(), previewStationPos,
                        com.alex.test.village.villagers.miner.MinerHit.cracks(hit, hits));
            } else {
                server.destroyBlockProgress(getId(), previewStationPos, -1);
                if (server.getBlockState(previewStationPos).is(melon ? net.minecraft.world.level.block.Blocks.MELON : net.minecraft.world.level.block.Blocks.STONE)) {
                    server.destroyBlock(previewStationPos, false);
                }
            }
        }
    }

    /** A preview of a farmer's job: another one each time round, as at work. */
    private void startPreviewFarmShow(VillagerAnimationState animation) {
        startFarmShow(animation, com.alex.test.animation.FarmShow.pack(level().getGameTime(), ProfessionAnimationPreview.farmTicks(animation),
                nextFarmCount(), com.alex.test.animation.FarmMove.Mood.PLAIN, false, false));
    }

    /** The ticks his axe lands in the preview's melon. */
    private java.util.List<Integer> previewBlows() {
        var show = com.alex.test.animation.FarmShow.of(com.alex.test.animation.FarmMove.Kind.AXE, workSequence(),
                com.alex.test.animation.FarmShow.ownNumber(farmOwnId()));
        return show.moments().stream().filter(m -> m.cue().kind() == 'H').map(m -> com.alex.test.animation.FarmShow.tick(m.at())).toList();
    }

    /** Takes away the block {@link #placePreviewStation} put down, if it is still one of ours. */
    public void removePreviewStation() {
        if (previewTree != null) previewTree.clear(level());
        if (previewStationPos == null) return;
        level().destroyBlockProgress(getId(), previewStationPos, -1);
        var state = level().getBlockState(previewStationPos);
        if (state.getBlock() instanceof net.minecraft.world.level.block.AnvilBlock
                || state.is(net.minecraft.world.level.block.Blocks.SMITHING_TABLE)
                || state.is(net.minecraft.world.level.block.Blocks.GRINDSTONE)
                || state.is(net.minecraft.world.level.block.Blocks.STRIPPED_OAK_LOG)
                || state.is(net.minecraft.world.level.block.Blocks.FURNACE)
                || state.is(net.minecraft.world.level.block.Blocks.CRAFTING_TABLE)
                || state.is(net.minecraft.world.level.block.Blocks.SMOKER)
                || state.is(net.minecraft.world.level.block.Blocks.OAK_SAPLING)
                || state.is(net.minecraft.world.level.block.Blocks.CAMPFIRE)
                || state.is(net.minecraft.world.level.block.Blocks.CARTOGRAPHY_TABLE)
                || state.is(net.minecraft.world.level.block.Blocks.BARREL)
                || state.is(net.minecraft.world.level.block.Blocks.LECTERN)
                || state.is(net.minecraft.world.level.block.Blocks.MELON)
                || state.is(net.minecraft.world.level.block.Blocks.COARSE_DIRT)
                || state.is(net.minecraft.world.level.block.Blocks.STONE)) {
            level().setBlock(previewStationPos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
                    net.minecraft.world.level.block.Block.UPDATE_ALL);
        }
        previewStationPos = null;
    }

    /**
     * A stand-in for what a cook preview's clip shows in a fist (the real cook shows its own
     * fuel, food and dish): coal for the fire, raw beef going in, cooked beef coming out and
     * presented, a cookie, a golden apple, the sugar cane; beetroot soup for the two stew clips,
     * which take the food's colour from it (client CookProps); for the smith's, what it has made. Empty for every other clip.
     */
    public static ItemStack previewCookProp(VillagerAnimationState clip) {
        if (clip.isRanchWork()) return com.alex.test.village.villagers.rancher.RanchPreviewAnimal.prop(clip);
        if (clip.isButcherWork()) return com.alex.test.village.villagers.butcher.behavior.ButcherPreviewAnimal.prop(clip);
        // The thing the lesson is about: the one this move acts out, else a miner's.
        if (clip.isTeacherWork()) return !clip.showsLessonThing() ? ItemStack.EMPTY : new ItemStack(switch (clip) {
            case TEACH_ACT_SWORD -> net.minecraft.world.item.Items.IRON_SWORD;
            case TEACH_ACT_BOW -> net.minecraft.world.item.Items.BOW;
            case TEACH_ACT_FOOD -> net.minecraft.world.item.Items.BREAD;
            case TEACH_ACT_SMALL -> net.minecraft.world.item.Items.EMERALD;
            default -> net.minecraft.world.item.Items.IRON_PICKAXE;
        });
        // The good he sells: food to sniff at, a tool to polish, else a log; nothing yet at the hello, no more at the thanks.
        if (clip.isTrade()) return switch (clip) {
            case TRADE_GREET, TRADE_THANKS -> ItemStack.EMPTY;
            case TRADE_SNIFF -> new ItemStack(net.minecraft.world.item.Items.BREAD);
            case TRADE_POLISH -> new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE);
            default -> new ItemStack(net.minecraft.world.item.Items.OAK_LOG);
        };
        return switch (clip) {
            case RELIC_GRIND_A, RELIC_GRIND_B, RELIC_GRIND_C -> new ItemStack(net.minecraft.world.item.Items.COBBLESTONE);
            case RELIC_GRIND_DONE -> new ItemStack(net.minecraft.world.item.Items.GRAVEL);
            case RELIC_POT_A, RELIC_POT_B -> {
                ItemStack pot = new ItemStack(net.minecraft.world.item.Items.DECORATED_POT);
                pot.set(net.minecraft.core.component.DataComponents.POT_DECORATIONS, new net.minecraft.world.level.block.entity.PotDecorations(
                        net.minecraft.world.item.Items.HEART_POTTERY_SHERD, net.minecraft.world.item.Items.PRIZE_POTTERY_SHERD,
                        net.minecraft.world.item.Items.BRICK, net.minecraft.world.item.Items.MINER_POTTERY_SHERD));
                yield pot;
            }
            case RELIC_CRAFT_A -> new ItemStack(net.minecraft.world.item.Items.LADDER);
            case RELIC_FIND_SMALL_A -> new ItemStack(net.minecraft.world.item.Items.RAW_COPPER);
            case RELIC_FIND_SMALL_B -> new ItemStack(net.minecraft.world.item.Items.BEETROOT_SEEDS);
            case RELIC_FIND_SMALL_C -> new ItemStack(net.minecraft.world.item.Items.RAW_IRON);
            case RELIC_FIND_RARE_A -> new ItemStack(net.minecraft.world.item.Items.HEART_POTTERY_SHERD);
            case RELIC_FIND_RARE_B -> new ItemStack(net.minecraft.world.item.Items.EMERALD);
            case RELIC_CRAFT_B -> new ItemStack(net.minecraft.world.item.Items.BRICKS);
            case COOK_FUEL_IN -> new ItemStack(net.minecraft.world.item.Items.COAL);
            case COOK_PEEL_IN, COOK_PAN_SHAKE, COOK_PAN_FLIP -> new ItemStack(net.minecraft.world.item.Items.BEEF);
            case COOK_PEEL_OUT -> new ItemStack(net.minecraft.world.item.Items.COOKED_BEEF);
            // Any item at all: the peel leans on the oven while he waits.
            case COOK_HEAT_PEEK, COOK_HEAT_STAND, COOK_SMOKE_WAVE -> new ItemStack(net.minecraft.world.item.Items.BEEF);
            case COOK_DOUGH_ROLL -> new ItemStack(net.minecraft.world.item.Items.COOKIE);
            case COOK_POLISH, COOK_SHOW_PLATE -> new ItemStack(net.minecraft.world.item.Items.GOLDEN_APPLE);
            case COOK_STEW_CHOP, COOK_STEW_STIR -> new ItemStack(net.minecraft.world.item.Items.BEETROOT_SOUP);
            case COOK_DOUGH_KNEAD -> new ItemStack(net.minecraft.world.item.Items.BREAD);
            case COOK_CARVE -> new ItemStack(net.minecraft.world.item.Items.OAK_PLANKS);
            case SMITH_MAKE_3, ENCH_FIT -> new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE);
            case SMITH_MAKE_2, SMITH_BOOK -> new ItemStack(net.minecraft.world.item.Items.DIAMOND_SWORD);
            case SMITH_MAKE_1, SMITH_MELT_3 -> new ItemStack(net.minecraft.world.item.Items.IRON_AXE);
            case SMITH_LIGHT_3 -> new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE);
            case SMITH_LIGHT_2 -> new ItemStack(net.minecraft.world.item.Items.SHEARS);
            case SMITH_LIGHT_1 -> new ItemStack(net.minecraft.world.item.Items.BUCKET);
            case SMITH_MELT_2 -> new ItemStack(net.minecraft.world.item.Items.GOLDEN_HELMET);
            case SMITH_MELT_1 -> new ItemStack(net.minecraft.world.item.Items.DIAMOND_SHOVEL);
            case SMITH_NETHERITE -> new ItemStack(net.minecraft.world.item.Items.NETHERITE_PICKAXE);
            case SMITH_STOKE, SMITH_TEND, SMITH_TAKE_OUT -> new ItemStack(net.minecraft.world.item.Items.IRON_INGOT);
            default -> ItemStack.EMPTY;
        };
    }

    /** What a cartographer preview has in its hand, for the eye only: a shovel on the road, a fence for the post, else nothing. */
    private void showPreviewTool(VillagerAnimationState clip) {
        if (farmShowKind() != null) {
            setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(switch (farmShowKind()) {
                case HOE -> net.minecraft.world.item.Items.IRON_HOE;
                case AXE -> net.minecraft.world.item.Items.IRON_AXE;
                case SOW, COMPOST -> net.minecraft.world.item.Items.WHEAT_SEEDS;
                case MEAL -> net.minecraft.world.item.Items.BONE_MEAL;
                case POD_LOW, POD, POD_HIGH -> net.minecraft.world.item.Items.COCOA_BEANS;
                case SNIP_LOW, THORN, SNIP_MID, SNIP_HIGH -> net.minecraft.world.item.Items.SHEARS;
                default -> net.minecraft.world.item.Items.AIR;
            }));
        }
        if (getProfession() == Profession.RELIC_HUNTER) {
            if (clip.isRelicBrush()) holdDisplayItem(new ItemStack(net.minecraft.world.item.Items.BRUSH), Long.MAX_VALUE);
            else if (clip == VillagerAnimationState.MINE) holdDisplayItem(new ItemStack(net.minecraft.world.item.Items.IRON_PICKAXE), Long.MAX_VALUE);
            else clearDisplayItem();
        }
        if (getProfession() != com.alex.test.village.villagers.core.Profession.CARTOGRAPHER) return;
        if (clip == VillagerAnimationState.CARTO_SHOVEL) holdDisplayItem(new ItemStack(net.minecraft.world.item.Items.IRON_SHOVEL), Long.MAX_VALUE);
        else if (clip == VillagerAnimationState.CARTO_POST) holdDisplayItem(new ItemStack(net.minecraft.world.item.Items.OAK_FENCE), Long.MAX_VALUE);
        else clearDisplayItem();
    }

    /** What a Builder preview puts in place: stone bricks, for the one-hand moves a flower, a torch and a lantern. */
    @Nullable
    private static BlockState previewBuildLoad(VillagerAnimationState clip) {
        if (!clip.isBuilderPlacing()) return null;
        return switch (clip) {
            case BUILDER_FIX_LOW -> net.minecraft.world.level.block.Blocks.POPPY.defaultBlockState();
            case BUILDER_FIX_MID -> net.minecraft.world.level.block.Blocks.TORCH.defaultBlockState();
            case BUILDER_FIX_HIGH -> net.minecraft.world.level.block.Blocks.LANTERN.defaultBlockState()
                    .setValue(net.minecraft.world.level.block.LanternBlock.HANGING, true);
            default -> net.minecraft.world.level.block.Blocks.STONE_BRICKS.defaultBlockState();
        };
    }

    private void holdProfessionPreviewInPlace() {
        holdStillForAnimation();
        setDeltaMovement(Vec3.ZERO);
        if (professionPreviewPosition != null && !position().equals(professionPreviewPosition)) {
            setPos(professionPreviewPosition.x, professionPreviewPosition.y, professionPreviewPosition.z);
        }
        setYRot(professionPreviewYaw);
        setYBodyRot(professionPreviewYaw);
        setYHeadRot(professionPreviewYaw);
        setXRot(0f);
    }

    /**
     * {@code /villager preview bass|violin|flute|guitar|bongos}: a bard pinned to one instrument
     * clip, with that instrument's serenade recording started again from the bard itself each
     * time it ends. The flute and guitar have no recording, so their previews are silent. The
     * bongos play the band song's drum part, and their clip starts again with it.
     */
    public void startInstrumentPreview(VillagerAnimationState clip) {
        if (level().isClientSide) return;
        professionPreviewOnly = clip;
        previewMusicTicks = clip.isFlute() || clip.isGuitar() ? -1 : 0;
        startProfessionAnimationPreview(1f);
    }

    /** Whether this is an instrument preview with its recording looping. */
    public boolean hasPreviewMusic() { return previewMusicTicks >= 0; }

    private void tickProfessionAnimationPreview() {
        holdProfessionPreviewInPlace();
        // The deal has thrown the good away: the next move takes out a new one, even if it is the same again.
        if (professionPreviewTicks == 2 && (getAnimation() == VillagerAnimationState.TRADE_DEAL
                || getAnimation() == VillagerAnimationState.TRADE_DEAL_SHORT)) setCookProp(ItemStack.EMPTY);
        int clipTicks = professionPreviewElapsed++;
        tickPreviewRock(clipTicks);
        if (isShieldRaised() && clipTicks == 40) joltShield();   // a guard's preview: a blow lands on the shield
        // The rancher's moves with the lead are the butcher's.
        boolean butcher = getProfession() == com.alex.test.village.villagers.core.Profession.BUTCHER || getAnimation().isButcherWork();
        previewAnimal = butcher ? com.alex.test.village.villagers.butcher.behavior.ButcherPreviewAnimal.tick(this, previewAnimal,
                clipTicks, entityData.get(WORK_ANIMATION_SPEED))
                : com.alex.test.village.villagers.rancher.RanchPreviewAnimal.tick(this, previewAnimal, clipTicks,
                entityData.get(WORK_ANIMATION_SPEED));
        if (previewTree != null) previewTree.tick(level(), clipTicks, entityData.get(WORK_ANIMATION_SPEED));
        if (entityData.get(WORK_ANIMATION_SPEED) == 1f && level() instanceof net.minecraft.server.level.ServerLevel server) {
            if (butcher) {
                com.alex.test.village.villagers.butcher.behavior.ButcherMoves.effects(server,
                        previewStationPos != null ? previewStationPos : blockPosition(), this, getAnimation(), clipTicks + 1);
            }
        }
        if (previewMusicTicks >= 0 && professionPreviewOnly != null && professionPreviewOnly.isBongos()) {
            // Clip time 0 is song time 0. The client starts the clip on the tick it sees the
            // sequence bump, so clip time = ticks since that tick - blend; clipTicks counts
            // from the tick after it. 48 s is not a whole number of bars, so the clip starts
            // again (its blend in) right before each play-through, in the drums' closing quiet.
            if (clipTicks == VillagerAnimationState.WORK_BLEND_TICKS - 1) {
                level().playSound(null, this, com.alex.test.ModSounds.BARD_BAND_BONGOS.get(), SoundSource.RECORDS, 1f, 1f);
            }
            if (clipTicks == BONGOS_PREVIEW_MUSIC_TICKS - 1) {
                setBongoSequence();
                professionPreviewElapsed = 0;
            }
        } else if (previewMusicTicks >= 0 && --previewMusicTicks <= 0) {
            boolean violin = professionPreviewOnly != null && professionPreviewOnly.isViolin();
            previewMusicTicks = violin ? VIOLIN_PREVIEW_MUSIC_TICKS : BASS_PREVIEW_MUSIC_TICKS;
            // The violin takes turns with its pieces as the serenade plays them: the
            // first once, each of the others through twice.
            var sound = !violin ? com.alex.test.ModSounds.BARD_SHOWOFF_BASS
                    : VIOLIN_PREVIEW_ORDER.get(previewMusicStep++ % VIOLIN_PREVIEW_ORDER.size());
            level().playSound(null, this, sound.get(), SoundSource.RECORDS, 1f, 1f);
        }
        if (--professionPreviewTicks <= 0) {
            // A single clip can loop uninterrupted. Multiple clips restart at
            // each boundary, including harvest -> plant which share a raw clip.
            if (professionPreviewOnly == null && ProfessionAnimationPreview.clips(getProfession()).size() > 1) {
                professionPreviewIndex++;
                beginProfessionPreviewClip();
            } else if (getAnimation().isRanchWork()) {
                // The sheep loses its wool by the server's clock: start both again, or one lag leaves them apart for good.
                beginProfessionPreviewClip();
            } else {
                professionPreviewTicks = Integer.MAX_VALUE;
            }
        }
    }

    /** Keeps a preview's state on the entity, and ends the preview on time. */
    private void tickAnimationPreview() {
        if (previewAnimation == null) return;
        long now = level().getGameTime();
        if (now >= previewUntil || now < previewStartAt - PREVIEW_RESTART_TICKS) {
            // Over, or the clock jumped back past its start.
            previewAnimation(null, 0);
            return;
        }
        holdStillForAnimation();
        if (now < previewStartAt) {
            if (getAnimation() != VillagerAnimationState.IDLE) applyAnimation(VillagerAnimationState.IDLE);
            return;
        }
        if (now == previewStartAt) {
            // Work and eat clips restart on a new sequence, not on the state alone.
            this.entityData.set(WORK_ANIMATION_SPEED, 1f);
            this.entityData.set(WORK_ANIMATION_SEQUENCE, previewAnimation == VillagerAnimationState.LUMBER_CHOP
                    ? LumberShow.pack(LumberShow.demoFall(1f), false, true, LumberShow.REST | LumberShow.PROUD, true, now)
                    : this.entityData.get(WORK_ANIMATION_SEQUENCE) + 1);
            this.entityData.set(EAT_ANIMATION_SEQUENCE, this.entityData.get(EAT_ANIMATION_SEQUENCE) + 1);
        }
        if (getAnimation() != previewAnimation) applyAnimation(previewAnimation);
        animationTimer = 0; // held by the preview, not the clip's own timer
    }

    /**
     * Starts one distinct eat animation on the authoritative server.
     *
     * <p>The incrementing sequence is synced separately from {@link #ANIM_STATE},
     * so consecutive EAT states remain separate client animation events.
     */
    public boolean startEatAnimation() {
        if (level().isClientSide || !isAlive()) return false;

        int nextSequence = this.entityData.get(EAT_ANIMATION_SEQUENCE) + 1;
        this.entityData.set(EAT_ANIMATION_SEQUENCE, nextSequence);
        setAnimation(VillagerAnimationState.EAT);
        return true;
    }

    public int getEatAnimationSequence() {
        return this.entityData.get(EAT_ANIMATION_SEQUENCE);
    }

    /**
     * The eat clip (designed in tools/eat): the food comes out of the pocket at
     * clip tick 17 and the last piece goes in at 114. Before and after, the
     * eating hand is drawn empty.
     */
    private static final int EAT_FOOD_SHOWN_TICK = 17, EAT_FOOD_GONE_TICK = 114;
    /** Clip ticks at which the food meets the mouth: three bites, then the last piece. */
    private static final int[] EAT_BITE_TICKS = {43, 68, 91, 112};

    /** Client: whether the food is in the eating hand now, out of the pocket and not yet eaten. */
    public boolean showsFoodInHand() {
        if (!eatClipRunning) return false;
        // The clip starts once its blend in is over (AnimationController.process).
        int clipTick = tickCount - eatClipStartTick - FLOURISH;
        return clipTick >= EAT_FOOD_SHOWN_TICK && clipTick < EAT_FOOD_GONE_TICK;
    }

    /**
     * Server: whether a bite lands this many ticks into one play of the eat
     * clip, counted from {@link #startEatAnimation}. The client starts the clip
     * after its blend in, so the bite is shifted by that.
     */
    public boolean isEatBiteTick(int ticksIntoClip, ItemStack food) {
        if (usesBaseVillagerRig()) return eatStyleOf(food).bitesAt(ticksIntoClip - FLOURISH);
        for (int bite : EAT_BITE_TICKS) {
            if (ticksIntoClip == FLOURISH + bite) return true;
        }
        return false;
    }

    /**
     * Server: one bite of {@code food}, as a player's: the vanilla eating sound
     * and crumbs of the food itself at the mouth, which is just under the eyes,
     * in front of the face and to the right of the nose.
     */
    public void eatBite(ItemStack food, float volume) {
        if (!(level() instanceof net.minecraft.server.level.ServerLevel server)) return;
        com.alex.test.animation.EatStyle style = food.isEmpty() ? com.alex.test.animation.EatStyle.BITE : eatStyleOf(food);
        // Drunk from a bowl it is a drinking sound too; the bottle's and the food's are their own.
        server.playSound(null, getX(), getY(), getZ(), food.isEmpty() ? SoundEvents.GENERIC_EAT
                        : style == com.alex.test.animation.EatStyle.BOWL ? SoundEvents.GENERIC_DRINK
                        : style.drinks ? food.getDrinkingSound() : food.getEatingSound(), SoundSource.NEUTRAL,
                volume, 0.9f + getRandom().nextFloat() * 0.2f);
        if (food.isEmpty() || style.drinks) return;
        double yaw = Math.toRadians(yBodyRot);
        double forwardX = -Math.sin(yaw), forwardZ = Math.cos(yaw);
        double rightX = -Math.cos(yaw), rightZ = -Math.sin(yaw);
        double x = getX() + forwardX * 0.32 + rightX * 0.12;
        double z = getZ() + forwardZ * 0.32 + rightZ * 0.12;
        server.sendParticles(new net.minecraft.core.particles.ItemParticleOption(
                        net.minecraft.core.particles.ParticleTypes.ITEM, food.copyWithCount(1)),
                x, getEyeY() - 0.15, z, 6, 0.05, 0.03, 0.05, 0.05);
    }

    public boolean isEating() {
        return getAnimation() == VillagerAnimationState.EAT;
    }

    /**
     * Starts vanilla bed sleep for this puppet and clears any leftover pathing
     * velocity so the sleeping pose cannot drift off the bed.
     */
    public void startBedSleep(BlockPos bedPos) {
        getNavigation().stop();
        setSpeed(0f);
        xxa = 0f;
        zza = 0f;
        setDeltaMovement(Vec3.ZERO);
        lieDownFrom = blockPosition();
        startSleeping(bedPos);
        holdStillWhileSleeping();
    }

    /**
     * Wake spot (10-18): the tile this villager stepped into bed from, a tile it walked to, so one
     * the village map knows a way out of. Saved while asleep; see {@link #stopSleeping}.
     */
    @Nullable
    private BlockPos lieDownFrom;

    /**
     * Wake spot (10-18): Minecraft stands a waking sleeper on a free tile beside the bed. That tile
     * can be a pocket the village map has no way out of (the bed on one side, a chair and walls on
     * the others): a farmer stood in one until the trapped rescue moved it, through a wall. Every
     * way out of bed (morning, a hit, an alarm) comes through here, so the village checks the tile.
     * K1b (10-18): with no lie-down tile saved (asleep since before the wake spot), the bed goes
     * along instead, read before Minecraft clears it.
     */
    @Override
    public void stopSleeping() {
        boolean inBed = isSleeping();
        BlockPos from = lieDownFrom;
        BlockPos bed = getSleepingPos().orElse(null);
        lieDownFrom = null;
        super.stopSleeping();
        if (!inBed || !WalkFeel.wakeSpot || !(level() instanceof ServerLevel serverLevel)) return;
        if (from == null && (bed == null || !WalkFeel.wakeBedside)) return;
        VillageManager manager = resolveVillageManager(serverLevel);
        VillagerModel model = manager != null ? manager.getModel(getNpcId()) : null;
        if (model != null) model.standClearOfBed(manager.getGraph(), from, bed);
    }

    /** True while riding a chair's seat. Works on both sides; the vehicle link is synced. */
    /** Client: the walk controller is playing the sad walk (it then plays at SAD_WALK_CLIP_SPEED). */
    private boolean playingSadWalk;
    /** Client tick this villager last visibly moved; see {@link #isWalkingForAnimation}. */
    private int lastWalkMotionTick = Integer.MIN_VALUE / 2;
    /** Vanilla's smoothed leg swing above this counts as walking. */
    private static final float WALK_SWING_THRESHOLD = 0.03f;
    /** Ticks the walk keeps playing after the villager stops moving. */
    private static final int WALK_GRACE_TICKS = 3;
    /** So long after its last step, looking at somebody, it stands in the plain way: as long as it lets somebody go first, and a little. */
    private static final int HALT_LOOK_TICKS = 50;

    /**
     * Whether the walk clip should play, on the client.
     *
     * <p>GeckoLib's own {@code isMoving()} reads the velocity the server last
     * sent, which is coarse and drops to zero for a tick or more whenever a
     * villager bumps into a block face before jumping onto it, lands, or steps
     * down a stair. The walk then flipped to the idle pose and, coming back,
     * restarted from frame zero: villagers "reset to standing" at every step.
     * This uses what the client actually sees instead -- vanilla's leg swing,
     * which is computed from position change and eases out over a few ticks --
     * plus the position change this tick, and holds the walk for
     * {@value #WALK_GRACE_TICKS} ticks after the last movement.
     */
    private boolean isWalkingForAnimation(software.bernie.geckolib.animation.AnimationState<NpcEntity> state) {
        if (getVehicle() instanceof net.minecraft.world.entity.animal.IronGolem) return false;     // the golem walks, he sits
        double dx = getX() - xo;
        double dz = getZ() - zo;
        // It stopped to look at somebody (lets them go first): it means to stand, so no waiting in the middle of a step.
        if (showsLook() && dx * dx + dz * dz <= 1.0E-4) return false;
        if (state.isMoving() || walkAnimation.speed() > WALK_SWING_THRESHOLD
                || dx * dx + dz * dz > 1.0E-4) {
            lastWalkMotionTick = tickCount;
        }
        return tickCount - lastWalkMotionTick <= WALK_GRACE_TICKS;
    }

    /**
     * Whether this villager's rig has the sad walk. Until the Mixamo take is
     * converted for a rig, a sad villager keeps the ordinary walk instead of
     * asking GeckoLib for a clip that is not there.
     */
    private boolean hasSadWalkClip() {
        return hasClip("mixamo_sad_walk");
    }

    /** Whether this villager's rig has the sad idle; see {@link #hasSadWalkClip}. */
    private boolean hasSadIdleClip() {
        return hasClip("mixamo_sad_idle");
    }

    private boolean hasClip(String name) {
        var cache = software.bernie.geckolib.cache.GeckoLibCache.getBakedAnimations();
        if (cache == null) return false;
        var anims = cache.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath(DynamicVillages.MODID,
                clipFile(name)));
        return anims != null && anims.getAnimation(name) != null;
    }

    /** The animation file a clip is in: the guard's moves, the lumberjack's, the butcher's, the smith's, the Tradesman's and the Teacher's have their own. */
    private static String clipFile(String clip) {
        return clip.startsWith("ench_") ? "animations/enchanter.animation.json"
                : clip.startsWith(com.alex.test.animation.GuardClips.PREFIX) ? com.alex.test.animation.GuardClips.FILE
                : clip.startsWith("teach_") ? "animations/teacher_animations.animation.json"
                : clip.startsWith("lib_") ? com.alex.test.animation.LibraryClips.FILE
                : clip.startsWith("lumber_") ? "animations/lumberjack.animation.json"
                : clip.startsWith("butcher_") ? "animations/butcher.animation.json"
                : clip.startsWith("smith_") ? "animations/smith.animation.json"
                : clip.startsWith("miner_") ? MinerSwing.FILE
                : clip.startsWith(com.alex.test.animation.BrushShow.PREFIX) ? com.alex.test.animation.BrushShow.FILE
                : com.alex.test.animation.DelverShow.isClip(clip) ? com.alex.test.animation.DelverShow.FILE
                : clip.startsWith(com.alex.test.animation.FarmMove.PREFIX) ? com.alex.test.animation.FarmMove.FILE
                : clip.startsWith(com.alex.test.animation.BedClips.PREFIX) ? com.alex.test.animation.BedClips.FILE
                : com.alex.test.animation.EverydayClips.isName(clip) ? com.alex.test.animation.EverydayClips.FILE
                : TRADE_CLIP_NAMES.contains(clip) ? "animations/tradesman_animations.animation.json"
                : "animations/base_villager.animation.json";
    }

    /** Set by the brain each tick from wellbeing; drives the sad walk and the slower pace. */
    public void setSad(boolean sad) {
        if (entityData.get(SAD) != sad) entityData.set(SAD, sad);
    }

    public boolean isSad() {
        return entityData.get(SAD);
    }

    /** 1, or WellbeingSystem.SAD_WORK_PACE while sad. */
    public float sadWorkPace() {
        return isSad() ? com.alex.test.village.stats.WellbeingSystem.SAD_WORK_PACE : 1f;
    }

    /** 1, or WellbeingSystem.SAD_WALK_PACE while sad. */
    public float sadWalkPace() {
        return isSad() ? com.alex.test.village.stats.WellbeingSystem.SAD_WALK_PACE : 1f;
    }

    /** On a golem it only sits: it never steers it, or the golem's own goals would stand still under it. */
    @Override
    public boolean canControlVehicle() {
        return !(getVehicle() instanceof net.minecraft.world.entity.animal.IronGolem) && super.canControlVehicle();
    }

    /** A golem's seat is on its shoulder, not on top of its head ({@code GolemSeat}). */
    @Override
    public void rideTick() {
        super.rideTick();
        if (getVehicle() instanceof net.minecraft.world.entity.animal.IronGolem golem) setPos(com.alex.test.village.golem.GolemSeat.place(golem));
    }

    /** On the shoulder of a golem. */
    public boolean isOnGolem() {
        return getVehicle() instanceof net.minecraft.world.entity.animal.IronGolem;
    }

    public boolean isChairSeated() {
        return getVehicle() instanceof ChairSeatEntity;
    }

    /** The chair this villager is sitting on, or null. */
    @Nullable
    public BlockPos seatedChairPos() {
        return getVehicle() instanceof ChairSeatEntity seat ? seat.chairPos() : null;
    }

    /**
     * Sits on the chair at {@code pos}, the same way a player does: an
     * invisible seat entity is spawned and ridden. Fails if it is not a chair
     * or somebody else is already on it.
     */
    public boolean sitOnChair(BlockPos pos) {
        if (!(level() instanceof ServerLevel serverLevel) || !isAlive()) return false;
        if (pos.equals(seatedChairPos())) return true;
        BlockState state = serverLevel.getBlockState(pos);
        if (!(state.getBlock() instanceof WoodenChairBlock chair)) return false;
        if (isPassenger()) stopRiding();

        for (ChairSeatEntity existing : serverLevel.getEntitiesOfClass(
                ChairSeatEntity.class, new AABB(pos).inflate(0.15))) {
            if (existing.isVehicle()) return false;
            existing.discard();
        }
        ChairSeatEntity seat = DynamicVillages.CHAIR_SEAT.get().create(serverLevel);
        if (seat == null) return false;
        endRise();
        Vec3 stood = position();
        float yaw = state.getValue(WoodenChairBlock.FACING).toYRot();
        seat.moveTo(pos.getX() + 0.5, pos.getY() + chair.seatMountHeight(), pos.getZ() + 0.5, yaw, 0.0F);
        if (!serverLevel.addFreshEntity(seat)) return false;

        getNavigation().stop();
        setSpeed(0f);
        xxa = 0f;
        zza = 0f;
        setDeltaMovement(Vec3.ZERO);
        // Forced: dismounting starts a boarding cooldown that would otherwise
        // stop a villager sitting back down within three seconds.
        if (!startRiding(seat, true)) {
            seat.discard();
            return false;
        }
        setYRot(yaw);
        setYBodyRot(yaw);
        setYHeadRot(yaw);
        setAnimation(VillagerAnimationState.CHAIR_SIT);
        sitsDownUntil = 0;
        if (chairClipsSeen()) {
            seat.positionRider(this);
            boolean child = getProfession() == Profession.CHILD;
            com.alex.test.animation.ChairWay way = com.alex.test.animation.ChairArrival.way(level(), pos, stood, position(), yaw, child);
            if (way != null) sitsDownUntil = tickCount + com.alex.test.animation.ChairWay.BLEND + way.downTicks(child) + 2;
        }
        return true;
    }

    /** Server: it has sat down on a chair just now and is still shown doing it; a meal, a book or a cup waits that long. */
    public boolean isSittingDown() {
        return tickCount < sitsDownUntil && isChairSeated();
    }

    private int sitsDownUntil;

    /** How near a player has to be for anybody to see it sit down or get up, in blocks. */
    private static final double CHAIR_SIGHT = 48;

    /** Server: somebody is near enough to see it, and its body has the clips. The long call: the short one leaves out spectators. */
    private boolean chairClipsSeen() {
        return usesChairClips() && level().getNearestPlayer(getX(), getY(), getZ(), CHAIR_SIGHT, player -> true) != null;
    }

    /** Server: ticks left of getting up from a chair, and where it stands meanwhile. */
    private int riseTicks;
    private Vec3 roseAt = Vec3.ZERO;

    /** Server: still getting up from a chair (it stands beside it already) or greeting somebody: walking off waits (VillagerModel). */
    public boolean isHeldByMove() {
        return riseTicks > 0 || shortTicks > 0 || greeting != null && greeting.holds();
    }

    /** Server: ticks left of a short move, and for how long it has stood or sat with nothing to do, and where. */
    private int shortTicks, idleTicks, strideTicks;
    /** So many ticks of walking and its legs are going on every screen: standing blends into the walk first, and nothing can lie over a walk that is not there. */
    private static final int IN_STRIDE = 12;
    /** A greeting in passing waits so long for the legs, then it is off. */
    private static final int STRIDE_WAITS = 30;
    private int strideWaited;

    /** Server: on foot long enough for its walk to be seen. */
    public boolean isInStride() {
        return strideTicks >= IN_STRIDE;
    }
    private double idleX, idleZ;
    /** Server: the greeting under way, whom, and with what (null: the wave of the talks). */
    @Nullable private com.alex.test.animation.Greeting greeting;
    @Nullable private net.minecraft.world.entity.Entity greets;
    @Nullable private com.alex.test.animation.ShortMove greetsWith;
    /** Server: with its right hand, or to its right side. */
    private boolean greetsWithRight;
    /** The players it has met. Saved. */
    private final java.util.Set<UUID> knownPlayers = new java.util.LinkedHashSet<>();

    public boolean knows(UUID player) {
        return knownPlayers.contains(player);
    }

    public void meets(UUID player) {
        knownPlayers.add(player);
    }

    /** On how many days it had them around. Saved. */
    private final com.alex.test.village.brain.Acquaintances acquaintances = new com.alex.test.village.brain.Acquaintances();

    public com.alex.test.village.brain.Acquaintances acquaintances() {
        return acquaintances;
    }

    /** Server: ticks it has stood or sat about with nothing to do. */
    public int idleFor() {
        return idleTicks;
    }

    /** Server: its body is free for a short move now. */
    public boolean canPlayShort() {
        VillagerAnimationState does = getAnimation();
        return (does == VillagerAnimationState.IDLE || does == VillagerAnimationState.CHAIR_SIT) && usesBaseVillagerRig()
                && riseTicks == 0 && shortTicks == 0 && greeting == null && !isSittingDown() && (!isPassenger() || isChairSeated()) && !isUrgent()
                && !isPreviewingAnimation() && !isProfessionAnimationPreview() && onGroundOrSeat() && getBuildLoad() == null && seatWork() == null
                && !this.entityData.get(WATCHES_TALK);
    }

    /** Server: the same for somebody standing, or on its way somewhere: it stops for it and walks on (VillagerModel holds the walk). */
    public boolean canStopForShort() {
        return getBuildLoad() == null && canGreetOnWay();
    }

    /** Server: the same with something in its arms, which it does not stop with. */
    public boolean canGreetOnWay() {
        VillagerAnimationState does = getAnimation();
        return (does == VillagerAnimationState.IDLE || does == VillagerAnimationState.WALK) && usesBaseVillagerRig()
                && riseTicks == 0 && shortTicks == 0 && greeting == null && !isPassenger() && !isUrgent() && !onClimbable()
                && !isPreviewingAnimation() && !isProfessionAnimationPreview() && onGround()
                && !this.entityData.get(WATCHES_TALK);
    }

    private boolean onGroundOrSeat() {
        return onGround() || isChairSeated();
    }

    /** Server: one short move, over the way it stands or sits. Whatever it begins to do meanwhile ends it. */
    public void playShort(com.alex.test.animation.ShortMove move) {
        if (level().isClientSide) return;
        shortTicks = com.alex.test.animation.ShortMove.BLEND + move.ticks;
        this.entityData.set(SHORT_MOVE, move.stamp(level().getGameTime()));
    }

    /**
     * Server: greets {@code who}, in its own order ({@link com.alex.test.animation.Greeting}); {@code move} null: the wave of the talks.
     *
     * @param right with the right hand, or to the right side, where the move has both
     * @param quick they are gone in a moment
     */
    public void greet(net.minecraft.world.entity.Entity who, @Nullable com.alex.test.animation.ShortMove move, boolean right, boolean quick) {
        if (level().isClientSide) return;
        int ticks = move == null ? 0 : com.alex.test.animation.ShortMove.BLEND + move.ticks;      // its own once it begins
        int linger = com.alex.test.animation.Greeting.LINGER + random.nextInt(com.alex.test.animation.Greeting.LINGER_MORE);
        greeting = move != null && move.where == com.alex.test.animation.ShortMove.Where.WALKING
                ? com.alex.test.animation.Greeting.passing(ticks, linger, quick)
                : com.alex.test.animation.Greeting.onTheSpot(ticks, linger,
                        !isChairSeated() && move != com.alex.test.animation.ShortMove.BACK, move == com.alex.test.animation.ShortMove.STARTLED, quick);
        strideWaited = 0;
        greets = who;
        greetsWith = move;
        greetsWithRight = right;
        greetsState = null;
        greetsGoodBye = false;
        // It turns from how it stands: after a look at something its facing lags behind its body.
        if (greeting.holds() && !isChairSeated()) setYRot(yBodyRot);
        this.entityData.set(GREETED, who.getId() + 1);
    }

    /** Server: the same with a clip of its own state (the Mayor's salute), which runs out by itself. */
    public void greetAs(net.minecraft.world.entity.Entity who, VillagerAnimationState state) {
        greet(who, null, false, false);
        greetsState = state;
    }

    /** Server: the same with the wave good-bye. */
    public void waveOff(net.minecraft.world.entity.Entity who) {
        greet(who, null, false, false);
        greetsGoodBye = true;
    }

    /** Server: something else comes first: whatever is left of a greeting is dropped. */
    public void leaveGreeting() {
        if (greeting != null) endGreeting();
    }

    /** Server: {@code player} has clicked him: a greeting of somebody else ends, or he would turn to and fro between the two. */
    public void greetsOnly(net.minecraft.world.entity.Entity player) {
        if (greeting != null && greets != player) endGreeting();
    }

    /** Server: the state a greeting plays instead of the wave ({@link #greetAs}); whether that wave is a good-bye. */
    @Nullable private VillagerAnimationState greetsState;
    private boolean greetsGoodBye;

    /** Server: the wave, or the state it greets with, is on. */
    private boolean showsGreeting() {
        return greetsState == null ? isWaving() : getAnimation() == greetsState;
    }

    private void endGreeting() {
        greeting = null;
        greets = null;
        this.entityData.set(GREETED, 0);
        if (this.entityData.get(SHORT_MOVE) != 0) this.entityData.set(SHORT_MOVE, 0);
    }

    /** From how far off a greeting not yet begun is left. */
    private static final double TOO_FAR = 24;

    private void tickGreeting(boolean free) {
        net.minecraft.world.entity.Entity who = greets;
        boolean gone = who == null || who.isRemoved() || !who.isAlive() || who.level() != level() || distanceToSqr(who) > TOO_FAR * TOO_FAR;
        if (!free || isUrgent() || gone && greeting.beforeMove()) {
            endGreeting();
            return;
        }
        float off = gone ? 0 : Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(who.getZ() - getZ(), who.getX() - getX())) - 90f - getYRot());
        com.alex.test.animation.Greeting.Phase before = greeting.phase();
        // Over the walk, and its legs only just begin: the move waits for them, the eyes are there already.
        if (greetsWith != null && greetsWith.where == com.alex.test.animation.ShortMove.Where.WALKING && greeting.beforeMove() && !isInStride()) {
            if (++strideWaited > STRIDE_WAITS) endGreeting();
            return;
        }
        float turn = greeting.tick(off, greetsWith == null && showsGreeting());
        if (greeting.begins()) {
            // Something came into its hands since it was picked.
            if (greetsWith != null && !greetsWith.handFits(greetsWithRight, !getMainHandItem().isEmpty(), showsShieldOnArm())) {
                endGreeting();
                return;
            }
            if (greetsWith == null && greetsState != null) setAnimation(greetsState);
            else if (greetsWith == null) waveTo(greetsGoodBye);
            else {
                int stamp = greetsWith.stamp(level().getGameTime(), greetsWithRight);
                greeting.lasts(greetsWith.lasts(stamp, greetsWith.where == com.alex.test.animation.ShortMove.Where.WALKING
                        ? com.alex.test.animation.PassingMove.BLEND : com.alex.test.animation.ShortMove.BLEND));
                this.entityData.set(SHORT_MOVE, stamp);
            }
        }
        if (greeting.phase() != before && greeting.phase() == com.alex.test.animation.Greeting.Phase.LINGER
                && this.entityData.get(SHORT_MOVE) != 0) this.entityData.set(SHORT_MOVE, 0);
        if (greeting.phase() == com.alex.test.animation.Greeting.Phase.OVER) {
            endGreeting();
            return;
        }
        if (gone || !greeting.holds()) return;
        getLookControl().setLookAt(who, 30f, 30f);
        if (isChairSeated()) return;
        if (turn != 0) setYRot(getYRot() + turn);
        setYBodyRot(getYRot());
    }

    /** Whether its body comes round to somebody it greets, on this side: the drawn body goes by that, not by where the head looks. */
    private boolean turnsToGreet() {
        if (!level().isClientSide) return greeting != null && greeting.holds();
        return this.entityData.get(GREETED) != 0 && standsStill();
    }

    private void endShort() {
        shortTicks = 0;
        if (this.entityData.get(SHORT_MOVE) != 0) this.entityData.set(SHORT_MOVE, 0);
    }

    /** Server, every tick. */
    private void tickMoves() {
        if (riseTicks > 0) tickRise();
        if (this.entityData.get(SEAT_WORK) != 0 && (tickCount >= seatWorkUntil || !isChairSeated() || isUrgent())) setSeatWork(null, 0);
        VillagerAnimationState does = getAnimation();
        boolean still = does == VillagerAnimationState.IDLE || does == VillagerAnimationState.CHAIR_SIT;
        // A walk is shown in the state IDLE too: standing is not having moved.
        double dx = getX() - idleX, dz = getZ() - idleZ;
        idleTicks = still && dx * dx + dz * dz < 1.0E-4 ? idleTicks + 1 : 0;
        strideTicks = dx * dx + dz * dz > 6.0E-4 && !isPassenger() ? strideTicks + 1 : 0;
        idleX = getX();
        idleZ = getZ();
        boolean free = still || does == VillagerAnimationState.WALK || isWaving() || greeting != null && greetsState != null && does == greetsState;
        if (greeting != null) tickGreeting(free);
        if (shortTicks > 0 && (--shortTicks == 0 || !free || isUrgent())) endShort();
    }

    /** Server: it has something to run from, to fight or to get out of: no time to walk round anybody. */
    public boolean isInAHurry() {
        return hurtTime > 0 || isOnFire() || getTarget() != null || isCombatReady() || isRunning() || isInWaterOrBubble();
    }

    /** Hurt, burning, fighting, running, in water, or busy with an add-on's own move: nothing it does for show goes on. */
    private boolean isUrgent() {
        return registeredAnimation() != null || hurtTime > 0 || isOnFire() || getTarget() != null || isCombatReady() || isSleeping() || isRunning() || isInWaterOrBubble();
    }

    /** Server: up at once, whatever is left of it: it has to run, or somebody took it. */
    public void endRise() {
        if (greeting != null) endGreeting();
        endShort();
        riseTicks = 0;
        if (this.entityData.get(CHAIR_RISE) != 0) this.entityData.set(CHAIR_RISE, (byte) 0);
    }

    /** Anything that will not wait ends it: hurt, burning, a fight, running, a move of its own, moved elsewhere. */
    private void tickRise() {
        VillagerAnimationState does = getAnimation();
        boolean plain = does == VillagerAnimationState.IDLE || does == VillagerAnimationState.WALK || does == VillagerAnimationState.CHAIR_SIT
                || does == VillagerAnimationState.LIB_CARRY;       // the book under its arm: the rest of it gets up
        if (--riseTicks <= 0 || !plain || isUrgent() || isPassenger() || position().distanceToSqr(roseAt) > 0.04) endRise();
    }

    /**
     * Server, on the floor beside the chair it has just left: which side that is, for the clients to show, and how long it
     * stands there for it. Nobody near, hurt, or on no side of it: up at once, as ever.
     */
    private void startRise(BlockPos chair, Vec3 sat, float yaw) {
        endRise();
        if (!chairClipsSeen() || hurtTime > 0 || isOnFire() || getTarget() != null || isRunning() || Math.abs(getY() - chair.getY()) > 0.1) return;
        com.alex.test.animation.ChairWay way = com.alex.test.animation.ChairArrival.way(level(), chair, position(), sat, yaw,
                getProfession() == Profession.CHILD);
        if (way == null) return;
        riseTicks = com.alex.test.animation.ChairWay.BLEND + way.upTicks();
        roseAt = position();
        // The way it stands once it is up.
        setYRot(yaw + way.faces);
        setYBodyRot(yaw + way.faces);
        setYHeadRot(yaw + way.faces);
        this.entityData.set(CHAIR_RISE, way.code(com.alex.test.animation.ChairWay.style(isWeary(), getRandom().nextInt())));
        if (level() instanceof ServerLevel serverLevel) VillageChairs.leaving(serverLevel, chair, getUUID(), riseTicks);
    }

    /** Gets off the chair, stepping out to the front if there is room. */
    public void standUpFromChair() {
        if (!(getVehicle() instanceof ChairSeatEntity seat)) return;
        BlockPos chair = seat.chairPos();
        Vec3 sat = position();
        BlockState chairState = level().getBlockState(chair);
        stopRiding();
        // The empty seat removes itself on its next tick, but past the simulation distance it never
        // ticks (FarAwake): removed here.
        if (!level().isClientSide && !seat.isVehicle()) seat.discard();
        setDeltaMovement(Vec3.ZERO);
        if (getAnimation() == VillagerAnimationState.CHAIR_SIT) setAnimation(VillagerAnimationState.IDLE);
        if (level() instanceof ServerLevel serverLevel) VillageChairs.release(serverLevel, chair, getUUID());
        if (!level().isClientSide && chairState.getBlock() instanceof WoodenChairBlock)
            startRise(chair, sat, chairState.getValue(WoodenChairBlock.FACING).toYRot());
    }

    /**
     * Outlined (located/alerting) villagers render out to 80 blocks (the default tracking range, so the client
     * has them that far) even with the tiny sleeping hitbox.
     */
    private static final double OUTLINED_RENDER_DISTANCE_SQR = 80.0 * 80.0;

    @Override
    public boolean shouldRenderAtSqrDistance(double distanceSqr) {
        if (super.shouldRenderAtSqrDistance(distanceSqr)) return true;
        return level().isClientSide()
                && distanceSqr < OUTLINED_RENDER_DISTANCE_SQR
                && com.alex.test.client.VillageAlertOutline.isActive(this);
    }

    /**
     * Push in the air, as a share of the speed the move control asks for, that
     * holds a running villager's pace through a hop. Air drag takes 9% a tick and
     * ground friction 45.4%, and the push is speed x forward input either way, so
     * the steady air pace equals the ground's when this is 0.09 / 0.454.
     */
    private static final float AIR_RUN_PUSH = 0.09f / 0.454f;

    /**
     * Round 3 of the running hop. A mob gets a flat 0.02 of push in the air
     * whatever its speed, so a running villager's pace drained through a hop
     * (and from a standstill against a block face, barely came back). In a hurry
     * it keeps the pace it runs at on the ground -- and only that pace: the push
     * levels off exactly there, so a run off a ledge carries no further than a
     * run along the ground would. Server side, where mobs move.
     */
    @Override
    protected float getFlyingSpeed() {
        if (!level().isClientSide && isRunning() && !isInWaterOrBubble() && !onClimbable()) {
            return getSpeed() * AIR_RUN_PUSH;
        }
        return super.getFlyingSpeed();
    }

    /**
     * A step's travel at speed s on plain ground, as a multiple of s squared: the
     * push (0.98 s^2) over what friction lets through (1 - 0.546).
     */
    private static final double GROUND_PACE = 0.98 / (1.0 - 0.546);

    @Override
    public void jumpFromGround() {
        if (stairStepAssistTicks > 0 && isOnOrNearStair()) {
            if (!level().isClientSide) moveProbe.jumpRefused(level().getGameTime());
            return;
        }
        if (!level().isClientSide) {
            BlockPos gate = fenceGateBeside();
            if (gate != null) logGateHop("jumped", gate);
        }
        super.jumpFromGround();
        if (!level().isClientSide) moveProbe.jumped(level().getGameTime());
        if (!level().isClientSide && isRunning()) carryRunIntoJump();
    }

    /** Stuck catcher: the last move asked of the body, what it got and what stopped it. */
    private final com.alex.test.village.stuckwatch.MoveProbe moveProbe =
            new com.alex.test.village.stuckwatch.MoveProbe();

    public com.alex.test.village.stuckwatch.MoveProbe moveProbe() { return moveProbe; }

    @Override
    public void move(net.minecraft.world.entity.MoverType type, Vec3 movement) {
        // Dead hands have its feet: no step of its own, whichever way it is taken.
        if (!level().isClientSide && type == net.minecraft.world.entity.MoverType.SELF && com.alex.test.village.raid.toller.TollerGrip.isHeld(this)) {
            super.move(type, new Vec3(0, movement.y, 0));
            return;
        }
        if (level().isClientSide || type != net.minecraft.world.entity.MoverType.SELF
                || !com.alex.test.village.stuckwatch.StuckWatch.recording()) {
            super.move(type, movement);
            return;
        }
        double x0 = getX(), y0 = getY(), z0 = getZ();
        super.move(type, movement);
        moveProbe.record(this, movement, getX() - x0, getY() - y0, getZ() - z0);
    }

    private static final org.slf4j.Logger GATE_HOP_LOGGER = com.mojang.logging.LogUtils.getLogger();
    private long lastGateHopLogTick = Long.MIN_VALUE;

    /** A fence gate in the villager's own cell or the one above, or beside either; null if none. */
    @Nullable
    private BlockPos fenceGateBeside() {
        BlockPos feet = blockPosition();
        for (BlockPos base : new BlockPos[] { feet, feet.above() }) {
            if (level().getBlockState(base).getBlock() instanceof FenceGateBlock) return base;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos pos = base.relative(side);
                if (level().getBlockState(pos).getBlock() instanceof FenceGateBlock) return pos;
            }
        }
        return null;
    }

    /**
     * One line, at most every 2 s per villager, when it jumps beside a fence
     * gate: where, the gate's open state, and where it was steering. Hops at
     * gates on flat ground had no known cause apart from a gate shut on the
     * villager; this names any other.
     */
    void logGateHop(String what, BlockPos gate) {
        if (level().isClientSide || tickCount - lastGateHopLogTick < 40) return;
        lastGateHopLogTick = tickCount;
        BlockState state = level().getBlockState(gate);
        boolean open = state.getBlock() instanceof FenceGateBlock && state.getValue(FenceGateBlock.OPEN);
        MoveControl move = getMoveControl();
        GATE_HOP_LOGGER.info("[GateHop] {} {} at ({}, {}, {}) gate {} open={} wanted=({}, {}, {}) rise={} onGround={} running={}",
                getName().getString(), what,
                String.format("%.2f", getX()), String.format("%.2f", getY()), String.format("%.2f", getZ()),
                gate.toShortString(), open,
                String.format("%.2f", move.getWantedX()), String.format("%.2f", move.getWantedY()),
                String.format("%.2f", move.getWantedZ()),
                String.format("%.2f", move.getWantedY() - getY()), onGround(), isRunning());
    }

    /**
     * The other half of round 3. On the ground almost half of each tick's travel
     * is that tick's push and friction takes the rest back, so a runner leaves the
     * ground carrying 55% of its pace, and the small air push takes over ten ticks
     * to build it back: the hop sagged in the middle. A sprinting player gets a
     * flat boost on jumping for the same reason. Here the carried motion is topped
     * up to what the air push holds steady -- 91% of the ground pace, which with
     * the push is exactly the pace -- along the way it was going (facing, if it
     * had stopped against a face), never above it.
     */
    private void carryRunIntoJump() {
        Vec3 motion = getDeltaMovement();
        double carried = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
        double speed = getSpeed();
        double wanted = (1.0 - 0.09) * GROUND_PACE * speed * speed;
        if (carried >= wanted) return;
        double dx, dz;
        if (carried > 1.0E-4) {
            dx = motion.x / carried;
            dz = motion.z / carried;
        } else {
            float yaw = getYRot() * ((float) Math.PI / 180f);
            dx = -Mth.sin(yaw);
            dz = Mth.cos(yaw);
        }
        setDeltaMovement(dx * wanted, motion.y, dz * wanted);
    }

    /** Server: on the ground at the end of last tick, for {@link #settleRunLanding}. */
    private boolean wasOnGroundLastTick = true;

    /**
     * Round 3's landing. A hop carries 91% of the pace through the air, and the
     * first step on the ground adds a whole ground push on top: a lunge a third
     * faster than the run. On touching down the carried motion goes back to what
     * a step on the ground carries (55%), so the run goes on level.
     */
    private void settleRunLanding() {
        boolean grounded = onGround();
        if (grounded && !wasOnGroundLastTick && isRunning()) {
            Vec3 motion = getDeltaMovement();
            double carried = Math.sqrt(motion.x * motion.x + motion.z * motion.z);
            double speed = getSpeed();
            double groundCarry = 0.546 * GROUND_PACE * speed * speed;
            if (carried > groundCarry && carried > 1.0E-4) {
                double scale = groundCarry / carried;
                setDeltaMovement(motion.x * scale, motion.y, motion.z * scale);
            }
        }
        wasOnGroundLastTick = grounded;
    }

    private boolean isOnOrNearStair() {
        BlockPos feet = BlockPos.containing(getX(), getY() - 0.05D, getZ());
        if (isStairAt(feet) || isStairAt(feet.below())) return true;
        if (isStairAt(feet.north()) || isStairAt(feet.south())
                || isStairAt(feet.east()) || isStairAt(feet.west())) return true;
        return false;
    }

    private boolean isStairAt(BlockPos pos) {
        return level().getBlockState(pos).getBlock() instanceof StairBlock;
    }


    private void tickStairStepAssist() {
        if (stairStepAssistTicks > 0) stairStepAssistTicks--;
    }

    /**
     * Cancels navigation input and horizontal momentum for the current tick.
     * Vertical velocity is retained so gravity and falling continue normally.
     */
    public void holdStillWhileEating() {
        if (!isEating()) return;

        getNavigation().stop();
        setSpeed(0f);
        xxa = 0f;
        zza = 0f;
        Vec3 movement = getDeltaMovement();
        setDeltaMovement(0.0, movement.y, 0.0);
    }

    /** The block right before somebody, at the height of their feet: where the work clips expect a table or an anvil. */
    public static BlockPos blockInFront(NpcEntity npc) {
        return npc.blockPosition().relative(net.minecraft.core.Direction.fromYRot(npc.getYRot()));
    }

    /**
     * Cancels horizontal movement without requiring a specific animation state.
     * Used by activities that need a brief committed pose, such as a guard swing.
     */
    public void holdStillForAnimation() {
        getNavigation().stop();
        setSpeed(0f);
        xxa = 0f;
        zza = 0f;
        Vec3 movement = getDeltaMovement();
        setDeltaMovement(0.0, movement.y, 0.0);
    }

    /**
     * Held for a player's open screen ({@link WalkFeel#ladderHold}): on a ladder, off the ground, it hangs on at its
     * height instead of sliding down. Asked every tick it is held; anything else moves it as before.
     */
    public void holdOnLadder() {
        if (!WalkFeel.ladderHold || onGround() || isInWaterOrBubble() || !feetOnLadder()) return;
        Vec3 movement = getDeltaMovement();
        setDeltaMovement(movement.x, 0.0, movement.z);
    }

    /**
     * Sleeping puppets are driven entirely by the bed pose and GeckoLib
     * animation. Vanilla can leave a little movement from the final pathing tick;
     * zero it so they stay anchored to the bed until wake-up.
     */
    public void holdStillWhileSleeping() {
        if (!isSleeping()) return;

        getNavigation().stop();
        setSpeed(0f);
        xxa = 0f;
        zza = 0f;
        setDeltaMovement(Vec3.ZERO);
    }

    // -------------------------------------------------------------------------
    // Tick
    // -------------------------------------------------------------------------

    // A captain's cape trails behind it the way a player's does: a point chases
    // the villager, and the cape swings by how far it lags (CapeGeoLayer).
    // Client only, after vanilla's Player.moveCloak and CapeLayer.
    private double xCloak, yCloak, zCloak;
    /** Walk distance and view bob, kept the player's way; a mob has neither. */
    private float capeWalkDist, capeBob;
    /** The cape's swing in degrees, this tick and last, for CapeGeoLayer to blend. */
    public float capeBack, capeBackO, capeSide, capeSideO, capeLift, capeLiftO;
    /** Client: this sleeper's snores (client.SleepSounds); made the first time it is seen asleep in a bed. */
    @Nullable public com.alex.test.village.brain.Snoring.Clock snoreClock;

    /**
     * Works the vanilla cape angles out once a tick and eases toward them.
     * Villager positions arrive a little unevenly, and vanilla's per-frame
     * formula turned every hitch into a twitch of the cape.
     */
    private void moveCloak() {
        if (Math.abs(getX() - xCloak) > 10.0) xCloak = getX();
        if (Math.abs(getY() - yCloak) > 10.0) yCloak = getY();
        if (Math.abs(getZ() - zCloak) > 10.0) zCloak = getZ();
        xCloak += (getX() - xCloak) * 0.25;
        yCloak += (getY() - yCloak) * 0.25;
        zCloak += (getZ() - zCloak) * 0.25;

        double dx = xCloak - getX();
        double dy = yCloak - getY();
        double dz = zCloak - getZ();
        float yaw = yBodyRot * Mth.DEG_TO_RAD;
        double sin = Mth.sin(yaw);
        double cos = -Mth.cos(yaw);
        float lift = Mth.clamp((float) dy * 10f, -6f, 32f);
        float back = Mth.clamp((float) (dx * sin + dz * cos) * 100f, 0f, 150f);
        float side = Mth.clamp((float) (dx * cos - dz * sin) * 100f, -20f, 20f);

        double moved = Math.sqrt((getX() - xo) * (getX() - xo) + (getZ() - zo) * (getZ() - zo));
        capeWalkDist += (float) moved * 0.6f;
        capeBob += ((onGround() ? Math.min(0.1f, (float) moved) : 0f) - capeBob) * 0.4f;
        lift += Mth.sin(capeWalkDist * 6f) * 32f * capeBob;

        capeBackO = capeBack;
        capeSideO = capeSide;
        capeLiftO = capeLift;
        capeBack += (back - capeBack) * 0.5f;
        capeSide += (side - capeSide) * 0.5f;
        capeLift += (lift - capeLift) * 0.5f;
    }

    /** Game time of this body's last server tick ({@link #bodyTickTime}). */
    public long lastBodyTickTime() {
        return bodyTickTime;
    }

    // -------------------------------------------------------------------------
    // On a trip
    //
    // The villager is out in the world and nobody sees it leave or come: its body stays, or the village would look
    // for it, free its bed and give its name away. It waits below the world, where nothing in the village can bump
    // into it, heal it or count it, and does not tick. Whether it is really away is only ever the village's word.
    // -------------------------------------------------------------------------

    /** How far below the world's floor a body waits: past every reach, above where the void begins to hurt. */
    private static final int TRIP_DEPTH = 60;
    private static final int TRIP_CHECK_TICKS = 100;
    private int tripTicks;

    /** Out on a trip: the body is only kept, nobody sees or meets it. */
    public boolean isOnTrip() {
        return this.entityData.get(ON_TRIP);
    }

    public void setOnTrip(boolean away) {
        this.entityData.set(ON_TRIP, away);
        tripTicks = 0;
    }

    /** Whether the body is down where it waits. */
    public boolean isBelowWorld() {
        return getY() < level().getMinBuildHeight();
    }

    /** Down under the spot it stands on, out of everybody's way. */
    public void waitBelowWorld() {
        stopRiding();
        getNavigation().stop();
        setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        fallDistance = 0f;
        moveTo(getX(), level().getMinBuildHeight() - TRIP_DEPTH, getZ(), getYRot(), 0f);
    }

    private void tickOnTrip() {
        setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        fallDistance = 0f;
        if (++tripTicks % TRIP_CHECK_TICKS == 0) com.alex.test.village.cartography.VillageTrips.checkBody(this);
    }

    @Override
    public boolean isInvisible() {
        return isOnTrip() || super.isInvisible();
    }

    /** Away: players' games are not told of the body at all, or a map mod may show it under the Map Room. */
    @Override
    public boolean broadcastToPlayer(net.minecraft.server.level.ServerPlayer player) {
        return !isOnTrip() && super.broadcastToPlayer(player);
    }

    @Override
    public boolean canBeSeenByAnyone() {
        return !isOnTrip() && super.canBeSeenByAnyone();
    }

    /** One knocked down is passed by, as long as somebody on his feet is near. */
    @Override
    public boolean canBeSeenAsEnemy() {
        return (knockedDown == null || !knockedDown.isLeftAlone()) && super.canBeSeenAsEnemy();
    }

    @Override
    public boolean isPickable() {
        return !isOnTrip() && super.isPickable();
    }

    /** Lying on the ground it can be clicked all along its body, by a player with something in the main hand to get it up with, or a healing potion to throw: a sword is not to catch on it. */
    @Override
    public float getPickRadius() {
        // Also while he gets up (below 0): with the button still held the crosshair would lose him, and the next apple be eaten.
        if (!level().isClientSide || downSeconds() == 0) return super.getPickRadius();
        for (Player player : level().players()) {
            if (player.isLocalPlayer() && com.alex.test.village.villagers.cleric.behavior.HelpUp.catchesClick(player.getMainHandItem(), this)) {
                return com.alex.test.village.villagers.cleric.behavior.HelpUp.BODY_REACH;
            }
        }
        return super.getPickRadius();
    }

    @Override
    public void tick() {
        if (!level().isClientSide) bodyTickTime = level().getGameTime();
        // One killed by a command while away falls over and goes like any other.
        if (!level().isClientSide && isOnTrip() && isAlive()) {
            tickOnTrip();
            return;
        }
        if (!level().isClientSide && isProfessionAnimationPreview()) holdProfessionPreviewInPlace();
        if (knockedDown != null && isAlive() && level() instanceof ServerLevel world) knockedDown.tick(world);
        boolean chairPreview = !level().isClientSide && getTags().contains(CHAIR_PREVIEW_TAG);
        if (chairPreview) {
            if (!(getVehicle() instanceof ChairSeatEntity)) {
                discard();
                return;
            }
            if (!isNoAi()) setNoAi(true);
            // The tavern's clips may play on it (/vtest tavern ...), so a table can be tested at any hour; the library's too.
            if (getAnimation() != VillagerAnimationState.CHAIR_SIT && !getAnimation().isTalk() && !getAnimation().isLibraryMove()
                    && !com.alex.test.village.brain.TavernLife.isTavernDoing(getAnimation()))
                setAnimation(VillagerAnimationState.CHAIR_SIT);
        } else if (!level().isClientSide && !isChairSeated()
                && getAnimation() == VillagerAnimationState.CHAIR_SIT) {
            // Thrown off the seat without standing up (the chair was broken):
            // the sit pose would otherwise walk around with it.
            setAnimation(VillagerAnimationState.IDLE);
        }
        if (!level().isClientSide && curse.isCuring() && isAlive()) com.alex.test.village.raid.toller.TollerCure.tick(this);
        if (!level().isClientSide) expireDisplayItem();
        if (!level().isClientSide) expireWatching();
        if (!level().isClientSide) tickLook();
        if (!level().isClientSide) tickMoves();
        if (!level().isClientSide && !mealsBack.isEmpty()) takeMealsBack();
        if (!level().isClientSide && villageLink != null) rejectDisallowedEquipment();
        if (!level().isClientSide && villageLink != null
                && (tickCount + getId()) % ARMOR_STOW_CHECK_TICKS == 0) {
            stowArmorUnlessGuard();
            com.alex.test.village.villagers.lumberjack.PendingSaplings.check(this);
        }
        if (!level().isClientSide && isSleeping()) holdStillWhileSleeping();
        if (!level().isClientSide && isEating()) holdStillWhileEating();
        super.tick();
        if (!level().isClientSide && (walkStyleJob != getProfession() || (tickCount + getId()) % WALK_STYLE_CHECK == 0)) findWalkStyle();
        if (level().isClientSide) {
            tickClientHurryPace();
            tickBubbleRenderState();
            if (getProfession() == Profession.CAPTAIN) moveCloak();
            lumberShow.tick();
            farmShow.tick();
            if (getProfession() == Profession.BUILDER) tickDigGrip();
            tickDruidMove();
            seeTeacherMove();
            seeClericMove();
            com.alex.test.client.TeacherSounds.tick(this);
            seeLibraryMove();
            com.alex.test.client.LibrarySounds.tick(this);
            com.alex.test.client.SleepSounds.tick(this);
            tickYawn();
            tickShortMove();
            tickStanding();
            com.alex.test.client.WalkLayer.tick(this);
            com.alex.test.client.ClimbLayer.tick(this);
            com.alex.test.client.TalkGaze.tick(this);
            com.alex.test.client.CalledLook.tick(this);
            if (seenWorkSequence != workSequence()) {
                sawWorkBegin = seenWorkSequence != Integer.MIN_VALUE;
                seenWorkSequence = workSequence();
                seenWorkSequenceTick = tickCount;
                // A smith already at it when he came into view here: his sequence is the game time he began (startWorkAnimation).
                int since = (int) level().getGameTime() - seenWorkSequence;
                if (!sawWorkBegin && (getAnimation().isSmithProps() || getAnimation().isSculptMove()) && since > 0 && since < 24000) seenWorkSequenceTick -= since;
            }
            com.alex.test.client.SmithBlows.tick(this);
            tickEnchanterClip();
            com.alex.test.client.CookSmoke.tick(this);
            com.alex.test.client.TradeDust.tick(this);
        }
        if (!level().isClientSide) {
            if (isProfessionAnimationPreview()) {
                tickProfessionAnimationPreview();
                return;
            }
            if (chairPreview) {
                if (animationTimer > 0 && --animationTimer == 0) setAnimation(VillagerAnimationState.CHAIR_SIT);
                return;
            }
            if (level() instanceof ServerLevel serverLevel && getProfession().isGuardLike()) {
                repairEquipmentFromExperience(serverLevel);
            }
            if (getProfession() == Profession.FARMER) farmerDirt.tick(this);
            // Everything that reads skills ensures them itself; this is only the
            // catch-up for villagers nobody looks at, so it runs every 1.5 s.
            if (com.alex.test.village.brain.TickStagger.isSlot(tickCount, getId(),
                    com.alex.test.village.brain.TickStagger.CHECK_PERIOD_TICKS)) {
                ensureProfessionSkillsInitialized();
                setShieldOnArm(isProfessionAnimationPreview()
                        || com.alex.test.village.villagers.guard.GuardSkillEffects.carriesShield(this));
            }
            if (bubbleTicks > 0 && --bubbleTicks == 0) clearBubble();
            tickHurryLease();
            tickRoadPaceLease();
            settleRunLanding();
            tickMocapRootMotion();
            tickStairStepAssist();
            if (isSleeping()) holdStillWhileSleeping();
            if (isEating()) holdStillWhileEating();

            tickAnimationPreview();

            // Auto-return timed animations to IDLE
            if (animationTimer > 0 && --animationTimer == 0)
                setAnimation(VillagerAnimationState.IDLE);

            // Stagger the first wiggle so villagers spawned together do not all twitch at once.
            if (noseWiggleCooldown < 0) {
                noseWiggleCooldown = nextNoseWiggleDelay();
            } else if (--noseWiggleCooldown <= 0) {
                triggerAnim("idle_controller", "nose wiggle");
                noseWiggleCooldown = nextNoseWiggleDelay();
            }
        }
    }

    // -------------------------------------------------------------------------
    // Display-only hand items
    // -------------------------------------------------------------------------

    private static final String DISPLAY_ONLY_KEY = "dynamicvillages_display_only";
    /** Game time a display item may stay in hand. Transient: after a reload it is gone at once. */
    private long displayHeldUntil;

    /**
     * Shows {@code stack} in the main hand until {@code untilGameTime}: a copy
     * for the eye only, such as the goods a tradesman holds up while selling.
     * It is tagged so it can never be dropped, and it clears itself when the
     * time is up, so a save in the middle of a scene cannot leave a real item
     * behind.
     */
    public void holdDisplayItem(ItemStack stack, long untilGameTime) {
        if (stack.isEmpty()) return;
        ItemStack display = stack.copyWithCount(1);
        net.minecraft.world.item.component.CustomData.update(
                net.minecraft.core.component.DataComponents.CUSTOM_DATA, display,
                tag -> tag.putBoolean(DISPLAY_ONLY_KEY, true));
        setDropChance(EquipmentSlot.MAINHAND, 0f);
        setItemSlot(EquipmentSlot.MAINHAND, display);
        displayHeldUntil = untilGameTime;
    }

    /** Keeps a display item already in hand up until {@code untilGameTime}. */
    public void extendDisplayItem(long untilGameTime) {
        if (isDisplayOnly(getMainHandItem())) displayHeldUntil = Math.max(displayHeldUntil, untilGameTime);
    }

    /** Nods once: a "yes" played over whatever else the villager is doing. Server side. */
    public void nod() {
        if (!level().isClientSide) triggerAnim("nod_controller", "nod");
    }

    /** On the client a nod is left out over a talk's own clip: that has its own head, and the two would jerk. */
    @Override
    public void triggerAnim(@Nullable String controllerName, String animName) {
        if (level().isClientSide && "nod_controller".equals(controllerName) && makesTalkMove()) return;
        GeoEntity.super.triggerAnim(controllerName, animName);
    }

    /** Puts a display item away now; a real item in hand is left alone. */
    public void clearDisplayItem() {
        if (isDisplayOnly(getMainHandItem())) setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        displayHeldUntil = 0L;
    }

    public static boolean isDisplayOnly(ItemStack stack) {
        if (stack.isEmpty()) return false;
        var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        // Read in place: this runs every tick, and copyTag() copied the whole tag for one flag.
        return data != null && data.getUnsafe().getBoolean(DISPLAY_ONLY_KEY);
    }

    private void expireDisplayItem() {
        if (displayHeldUntil > level().getGameTime()) return;
        if (isDisplayOnly(getMainHandItem())) setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
    }

    private static final EquipmentSlot[] CHECKED_EQUIPMENT_SLOTS = {EquipmentSlot.MAINHAND,
            EquipmentSlot.OFFHAND, EquipmentSlot.HEAD, EquipmentSlot.CHEST,
            EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /** Legacy or command-inserted equipment the village does not own is dropped, never used. */
    private void rejectDisallowedEquipment() {
        for (EquipmentSlot slot : CHECKED_EQUIPMENT_SLOTS) {
            ItemStack worn = getItemBySlot(slot);
            if (worn.isEmpty() || getInventory().mayUse(worn)) continue;
            if (isDisplayOnly(worn)) {
                // A prop, not property: never dropped as a real item. One held
                // up right now stays until its time is up (expireDisplayItem);
                // put away at once, the next tick, nobody ever saw it.
                if (slot != EquipmentSlot.MAINHAND || displayHeldUntil <= level().getGameTime()) {
                    setItemSlot(slot, ItemStack.EMPTY);
                }
                continue;
            }
            com.alex.test.village.brain.ItemLossLog.drop(this, worn.copy(), "disallowed equipment in " + slot);
            setItemSlot(slot, ItemStack.EMPTY);
        }
    }

    /** How often a villager that is not a guard checks for armour to take off. */
    private static final int ARMOR_STOW_CHECK_TICKS = 40;

    /**
     * Only guards and captains wear armour. Anyone else (a guard given another job,
     * or one from a world saved before this) puts it in the pack, and the next
     * storage trip banks it for the next guard; a job change used to leave it on
     * for good, and the smith counted it as owned. A full pack keeps it on until
     * the next check. Called on the job change and every {@link #ARMOR_STOW_CHECK_TICKS}.
     */
    public void stowArmorUnlessGuard() {
        if (level().isClientSide || getProfession().isGuardLike()) return;
        for (EquipmentSlot slot : WORN_ARMOR_SLOTS) {
            ItemStack worn = getItemBySlot(slot);
            if (worn.isEmpty() || isDisplayOnly(worn)) continue;
            if (getInventory().addItem(worn.copy())) setItemSlot(slot, ItemStack.EMPTY);
        }
    }

    /**
     * Villagers brush past berry bushes unharmed, as foxes and bees do. The
     * graph routes round bushes, but a smoothed corner or a shove can still
     * clip one, and farmers now tend whole rows of them.
     */
    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        return source.is(net.minecraft.world.damagesource.DamageTypes.SWEET_BERRY_BUSH)
                || isOnTrip() && !source.is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL)
                || super.isInvulnerableTo(source);
    }

    /**
     * Villagers and visitors never go through a portal. A village lives in one
     * dimension: one pushed (or wandering) through a Nether portal had no map,
     * no brain and no way back, and stayed in the Mayor's list as "Unknown".
     */
    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    public boolean canChangeDimensions(net.minecraft.world.level.Level from, net.minecraft.world.level.Level to) {
        return false;
    }

    @Override
    public void makeStuckInBlock(BlockState state, net.minecraft.world.phys.Vec3 motionMultiplier) {
        if (state.is(Blocks.SWEET_BERRY_BUSH)) return;
        super.makeStuckInBlock(state, motionMultiplier);
    }

    /** Guard armor wears and breaks on hits just like a player's equipped armor. */
    @Override
    protected void hurtArmor(DamageSource source, float amount) {
        if (getProfession().isGuardLike()) {
            wearArmor(source, amount, EquipmentSlot.FEET, EquipmentSlot.LEGS,
                    EquipmentSlot.CHEST, EquipmentSlot.HEAD);
        }
    }

    @Override
    protected void hurtHelmet(DamageSource source, float amount) {
        if (getProfession().isGuardLike()) {
            wearArmor(source, amount, EquipmentSlot.HEAD);
        }
    }

    /** The stress test crowd (/villager stresstest): its armor, swords and shields never wear, in every mode. */
    public boolean keepsGearWhole() {
        return getTags().contains(com.alex.test.command.StressTestCommands.TAG);
    }

    /**
     * The village's own armor wears the vanilla way; a player's piece wears
     * faster, with its Unbreaking at its share (PlayerGear).
     */
    private void wearArmor(DamageSource source, float amount, EquipmentSlot... slots) {
        if (keepsGearWhole()) return;
        java.util.List<EquipmentSlot> plain = new java.util.ArrayList<>();
        for (EquipmentSlot slot : slots) {
            ItemStack worn = getItemBySlot(slot);
            if (level() instanceof ServerLevel server
                    && com.alex.test.village.tokens.PlayerGear.isPenalised(worn)) {
                wearPlayerArmor(server, source, amount, slot, worn);
            } else {
                plain.add(slot);
            }
        }
        if (!plain.isEmpty()) doHurtEquipment(source, amount, plain.toArray(EquipmentSlot[]::new));
    }

    /** Vanilla's armor wear for one hit, through PlayerGear.wear, breaking it the vanilla way. */
    private void wearPlayerArmor(ServerLevel server, DamageSource source, float amount,
                                 EquipmentSlot slot, ItemStack worn) {
        if (amount <= 0f || !(worn.getItem() instanceof net.minecraft.world.item.ArmorItem)
                || !worn.canBeHurtBy(source) || !worn.isDamageableItem()) return;
        int points = (int) Math.max(1f, amount / 4f);
        int damage = com.alex.test.village.tokens.PlayerGear.wear(server, worn, points);
        if (damage <= 0) return;
        int next = worn.getDamageValue() + damage;
        if (next < worn.getMaxDamage()) {
            worn.setDamageValue(next);
            return;
        }
        net.minecraft.world.item.Item item = worn.getItem();
        worn.shrink(1);
        onEquippedItemBroken(item, slot);
    }

    /**
     * Vanilla protection enchantments, with a player's armor counting only
     * its share (Protection IV on a player's iron chestplate works as II).
     * NeoForge takes the damage from the hit's damage container, not from this
     * method's result, so the lower total goes in as a modifier on the
     * container's enchantment reduction before vanilla records it.
     */
    @Override
    protected float getDamageAfterMagicAbsorb(DamageSource source, float damage) {
        if (level() instanceof ServerLevel server && !damageContainers.isEmpty()
                && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_EFFECTS)
                && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_ENCHANTMENTS)) {
            float lost = playerArmorProtectionLost(server, source);
            if (lost > 0f) {
                float total = net.minecraft.world.item.enchantment.EnchantmentHelper
                        .getDamageProtection(server, this, source);
                // Vanilla caps protection at 20; the reduction scales with the capped value.
                float full = Math.clamp(total, 0f, 20f);
                float kept = Math.clamp(total - lost, 0f, 20f);
                if (full > 0f && kept < full) {
                    float scale = kept / full;
                    damageContainers.peek().addModifier(
                            net.neoforged.neoforge.common.damagesource.DamageContainer.Reduction.ENCHANTMENTS,
                            (container, reduction) -> reduction * scale);
                }
            }
        }
        return super.getDamageAfterMagicAbsorb(source, damage);
    }

    /** Protection the player's armor pieces would give beyond their share. */
    private float playerArmorProtectionLost(ServerLevel server, DamageSource source) {
        float lost = 0f;
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack worn = getItemBySlot(slot);
            var penalty = com.alex.test.village.tokens.PlayerGear.penalty(worn);
            if (penalty == com.alex.test.village.tokens.PlayerGear.Penalty.NONE || !worn.isEnchanted()) continue;
            var protection = new org.apache.commons.lang3.mutable.MutableFloat(0f);
            for (var entry : worn.getEnchantments().entrySet()) {
                // As vanilla: an enchantment only protects from the slot it belongs in.
                if (!entry.getKey().value().matchingSlot(slot)) continue;
                entry.getKey().value().modifyDamageProtection(server, entry.getIntValue(), worn, this,
                        source, protection);
            }
            lost += protection.floatValue() * (float) (1.0 - penalty.enchantShare);
        }
        return lost;
    }

    /** Let a guard's equipped Mending items use XP orbs it physically reaches. */
    private void repairEquipmentFromExperience(ServerLevel level) {
        if (tickCount % 2 != 0 || EnchantmentHelper.getRandomItemWith(
                EnchantmentEffectComponents.REPAIR_WITH_XP, this, ItemStack::isDamaged).isEmpty()) return;

        for (ExperienceOrb orb : level.getEntitiesOfClass(
                ExperienceOrb.class, getBoundingBox().inflate(0.25))) {
            if (orb.isRemoved()) continue;
            int remaining = orb.getValue()
                    * Math.max(1, orb.saveWithoutId(new CompoundTag()).getInt("Count"));
            int original = remaining;
            while (remaining > 0) {
                var candidate = EnchantmentHelper.getRandomItemWith(
                        EnchantmentEffectComponents.REPAIR_WITH_XP, this, ItemStack::isDamaged);
                if (candidate.isEmpty()) break;
                ItemStack stack = candidate.get().itemStack();
                int possible = EnchantmentHelper.modifyDurabilityToRepairFromXp(level, stack,
                        (int)(remaining * stack.getXpRepairRatio()));
                if (possible <= 0) break;
                int used = Math.min(possible, stack.getDamageValue());
                // A player's item mends only its share of what the orb pays for.
                int repaired = com.alex.test.village.tokens.PlayerGear.repair(stack, used, getRandom());
                stack.setDamageValue(stack.getDamageValue() - repaired);
                int spent = (int)((long)used * remaining / possible);
                // Still damaged after a short repair: always spend something, or this never ends.
                if (spent <= 0 && repaired < used) spent = 1;
                remaining -= spent;
            }
            if (remaining < original) orb.discard();
        }
    }

    // -------------------------------------------------------------------------
    // Death — drop carried items
    // -------------------------------------------------------------------------

    private static final EquipmentSlot[] WORN_ARMOR_SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST,
            EquipmentSlot.LEGS, EquipmentSlot.FEET};

    /**
     * Nothing is left to vanilla's equipment roll (8.5%, only after a player's hit).
     * The hands only ever hold a copy of a pack item (a tool, a bow, a meal) or a
     * display item, so that roll dropped a free second one; worn armour is real and
     * is dropped whole below, with the pack. An override, because the saved
     * {@code HandDropChances} / {@code ArmorDropChances} would undo a chance set in
     * the constructor.
     */
    @Override
    protected float getEquipmentDropChance(EquipmentSlot slot) {
        EquipmentSlot.Type type = slot.getType();
        if (type == EquipmentSlot.Type.HAND || type == EquipmentSlot.Type.HUMANOID_ARMOR) return 0f;
        return super.getEquipmentDropChance(slot);
    }

    @Override
    protected void dropAllDeathLoot(ServerLevel level, DamageSource source) {
        super.dropAllDeathLoot(level, source);
        for (int i = 0; i < inventory.getSlots().length; i++) {
            ItemStack stack = inventory.getSlot(i);
            if (stack.isEmpty()) continue;
            dropForPickup(stack);
        }
        // Armour is never in the pack: a guard killed by raiders used to lose its whole set.
        // Curse of Vanishing still vanishes, as vanilla's own roll would have it.
        for (EquipmentSlot slot : WORN_ARMOR_SLOTS) {
            ItemStack worn = getItemBySlot(slot);
            if (worn.isEmpty() || isDisplayOnly(worn)
                    || EnchantmentHelper.has(worn, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) continue;
            ItemStack piece = worn.copy();
            setItemSlot(slot, ItemStack.EMPTY);
            dropForPickup(piece);
        }
    }

    /**
     * The village's archers carry a fallen villager's gear back to storage once it
     * is safe; it used to vanish after five minutes.
     */
    private void dropForPickup(ItemStack stack) {
        net.minecraft.world.entity.item.ItemEntity dropped = spawnAtLocation(stack);
        if (dropped != null && villageLink != null) {
            com.alex.test.village.villagers.archer.behavior.FieldPickup.mark(dropped, villageLink.villageId());
        }
    }

    // -------------------------------------------------------------------------
    // MenuProvider — right-click opens inventory screen
    // -------------------------------------------------------------------------

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        // What cures it is not swallowed by the click: a potion in the hand is thrown, an apple in the other hand has its turn.
        if (isCursed() && com.alex.test.village.raid.toller.TollerCure.isForLater(player, hand)) return InteractionResult.PASS;
        if (!level().isClientSide) {
            // Cursed: only the cure helps, and no screen opens.
            if (isCursed()) {
                if (knockedDown == null && player instanceof ServerPlayer healer) com.alex.test.village.raid.toller.TollerCure.offer(this, healer, hand);
                return InteractionResult.SUCCESS;
            }
            // Called by the Toller: the button held on it wakes it, and no screen opens.
            if (player instanceof ServerPlayer waker && resolveVillageModel(waker.serverLevel()) instanceof VillagerModel mine
                    && mine.brain().called() != null) {
                mine.brain().called().heldBy(waker, hand);
                return InteractionResult.SUCCESS;
            }
            // On the ground, fighting for its life: nothing to talk about.
            // With a golden apple or a healing potion made in the village the player gets it up.
            if (knockedDown != null) {
                if (player instanceof ServerPlayer helper) knockedDown.clicked(helper, hand);
                return InteractionResult.CONSUME;
            }
            // A water bucket rinses a dirty villager instead of opening the menu;
            // with no dirt the click falls through to the menu as usual.
            if (tryNameTag(player, hand)) return InteractionResult.SUCCESS;
            ItemStack held = player.getItemInHand(hand);
            if (held.is(Items.WATER_BUCKET) && getDirt() > 0f) {
                rinseWithBucket(player, hand, held);
                return InteractionResult.SUCCESS;
            }

            InteractionResult jobAssignment =
                    VillagerJobManager.handleProfessionTokenUse(this, player, hand);
            if (jobAssignment.consumesAction()) return jobAssignment;

            // Blocks an order still needs go to the Builder instead of opening the screen (sneak to open it).
            if (player instanceof ServerPlayer giver && getProfession() == Profession.BUILDER && !giver.isShiftKeyDown()
                    && com.alex.test.village.villagers.builder.project.BuildOrders.giveFromHand(this, giver, hand)) {
                return InteractionResult.SUCCESS;
            }

            if (player instanceof ServerPlayer serverPlayer) {
                VillagerModel model = resolveVillageModel(serverPlayer.serverLevel());
                if (model != null && model.brain().suppressesUiAttention()) {
                    clearUiInteractionLock();
                } else {
                    markUiOpened(serverPlayer);
                }
                serverPlayer.openMenu(this, buffer -> {
                    VillagerMenu.writeOpeningData(buffer, this, serverPlayer);
                });
            }
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.CONSUME;
    }

    /**
     * A player pours a water bucket over this villager: all dirt off, a splash,
     * and the bucket comes back empty (kept full in creative, as vanilla does).
     */
    private void rinseWithBucket(Player player, InteractionHand hand, ItemStack bucket) {
        setDirt(0f);
        com.alex.test.village.brain.DiaryPlayer.rinsed(this, player);
        player.setItemInHand(hand, BucketItem.getEmptySuccessItem(bucket, player));
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.BUCKET_EMPTY, SoundSource.PLAYERS, 1f, 1f);
        level().playSound(null, getX(), getY(), getZ(), SoundEvents.GENERIC_SPLASH, SoundSource.NEUTRAL, 0.6f, 1.1f);
        if (level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.SPLASH, getX(), getY() + getBbHeight() * 0.8, getZ(),
                    40, getBbWidth() * 0.5, getBbHeight() * 0.35, getBbWidth() * 0.5, 0.2);
            serverLevel.sendParticles(ParticleTypes.FALLING_WATER, getX(), getY() + getBbHeight(), getZ(),
                    16, getBbWidth() * 0.4, 0.1, getBbWidth() * 0.4, 0.0);
        }
    }

    /**
     * The logical villager behind this puppet, found through its village link
     * and falling back to whichever village contains it. Public so that the
     * debug commands can reach a villager's brain from nothing but the entity
     * the player is looking at.
     */
    @Nullable
    public VillagerModel resolveVillageModel(ServerLevel level) {
        VillageManager manager = resolveVillageManager(level);
        return manager != null ? manager.getModel(getNpcId()) : null;
    }

    /** The village this NPC belongs to, by link or else by position; see {@link #resolveVillageModel}. */
    @Nullable
    public VillageManager resolveVillageManager(ServerLevel level) {
        VillageManager manager = null;
        if (villageLink != null) {
            manager = VillageManagerRegistry.get(level.getServer()).get(villageLink.villageId());
        }
        if (manager == null && villageLink != null
                && VillageManager.INSTANCE.getVillageId().equals(villageLink.villageId())) {
            manager = VillageManager.INSTANCE;
        }
        if (manager == null) {
            manager = VillageManagerRegistry.get(level.getServer()).findVillageAt(level, blockPosition());
        }
        return manager;
    }

    /** Client only: the fist holding a lead as last drawn, in blocks from the feet (x its right, y up, z behind), and when. */
    private float leadX, leadY, leadZ;
    private int leadDrawnTick = -100;
    /** Client only: the hand that had the lead, and after it changed hands how far off the new one it still is and since when. */
    private boolean leadLeft;
    private float leadOffX, leadOffY, leadOffZ, leadOffSince;
    /** It is over in the other hand after this many ticks, as the arms ease from one clip into the next. */
    private static final float LEAD_OVER_TICKS = 8f;

    /** The renderer drew the lead in this fist: the rope starts there, after a change of hands over a few ticks from the other. */
    public void leadDrawnAt(float x, float y, float z, boolean left, float partialTick) {
        float now = tickCount + partialTick;
        if (tickCount - leadDrawnTick > 2) {
            leadOffSince = now - LEAD_OVER_TICKS;
        } else if (left != leadLeft) {
            leadOffX = leadX - x;
            leadOffY = leadY - y;
            leadOffZ = leadZ - z;
            leadOffSince = now;
        }
        leadLeft = left;
        float off = Mth.clamp(1f - (now - leadOffSince) / LEAD_OVER_TICKS, 0f, 1f);
        leadX = x + off * leadOffX;
        leadY = y + off * leadOffY;
        leadZ = z + off * leadOffZ;
        leadDrawnTick = tickCount;
    }

    /**
     * Where a lead's rope meets this villager: the fist that holds the lead as it was last drawn, else
     * about where its right hand is, not the middle of its chest. Only changes how the rope is drawn.
     */
    @Override
    public Vec3 getRopeHoldPosition(float partialTicks) {
        float yaw = Mth.lerp(partialTicks, yBodyRotO, yBodyRot) * Mth.DEG_TO_RAD;
        double sin = Mth.sin(yaw), cos = Mth.cos(yaw);
        boolean drawn = level().isClientSide && tickCount - leadDrawnTick <= 2;
        double right = drawn ? leadX : 0.35, forward = drawn ? -leadZ : 0.25;
        Vec3 pos = getPosition(partialTicks);
        return new Vec3(
                pos.x - sin * forward - cos * right,
                pos.y + (drawn ? leadY : getBbHeight() * 0.6 * 0.95),
                pos.z + cos * forward - sin * right);
    }

    @Override
    public Component getDisplayName() {
        // On the server (chat, screen titles) from the name itself; on the client
        // the custom name, which holds the same name (showGivenName).
        String name = level().isClientSide ? null : givenName();
        if (name != null) return Component.literal(nameWithTitle(name));
        Component custom = getCustomName();
        return custom != null ? custom : Component.literal("Villager");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory playerInventory, Player player) {
        ensureProfessionSkillsInitialized();
        return new VillagerMenu(id, this, player);
    }

    /** The stuck watch's outline ({@link #setWatchGlow}). */
    private boolean watchGlow;

    /**
     * The white outline round a villager the stuck watch caught. Never saved, unlike Minecraft's own Glowing
     * flag: a game closed, crashed or walked away from during a catch used to leave the villager glowing for good.
     */
    public void setWatchGlow(boolean on) {
        watchGlow = on;
        setSharedFlag(FLAG_GLOWING, isCurrentlyGlowing());
    }

    @Override
    public boolean isCurrentlyGlowing() {
        return watchGlow || super.isCurrentlyGlowing();
    }

    // -------------------------------------------------------------------------
    // Persistence
    // -------------------------------------------------------------------------

    /** In every save since the stuck watch stopped using the saved Glowing flag (2026-12-23). */
    private static final String TAG_GLOW_CLEANED = "WatchGlowCleaned";

    /** Server: the food it has out of its pack for the meal it is at (EatActivity); null when it is at none. */
    @Nullable
    private java.util.function.Supplier<java.util.List<ItemStack>> mealOut;
    /** Loaded in the middle of a meal: goes back into the pack in the first tick. */
    private final java.util.List<ItemStack> mealsBack = new java.util.ArrayList<>();

    public void setMealOut(@Nullable java.util.function.Supplier<java.util.List<ItemStack>> food) {
        mealOut = food;
    }

    /** Client: the Builder's digging tool, 0 = held as its swing was made, 1 = as it is carried. Between two blocks it stays as it is. */
    private float digGrip = 1f, digGripBefore = 1f;
    private boolean digGripSeen;
    private int digGripWait;
    private static final int DIG_GRIP_WAITS = 6;
    private static final float DIG_GRIP_STEP = 0.2f;

    private void tickDigGrip() {
        boolean swings = getAnimation() == VillagerAnimationState.MINE;
        digGripBefore = digGrip;
        if (getMainHandItem().isEmpty() || !digGripSeen) {
            digGrip = digGripBefore = swings ? 0f : 1f;       // whatever it takes next, it takes the right way at once; so when it comes into view
            digGripWait = 0;
            digGripSeen = true;
        } else if (swings) {
            digGrip = Math.max(0f, digGrip - DIG_GRIP_STEP);
            digGripWait = DIG_GRIP_WAITS;
        } else if (digGripWait > 0 && !getAnimation().isBuilderWork()) {
            digGripWait--;
        } else {
            digGrip = Math.min(1f, digGrip + DIG_GRIP_STEP);
        }
    }

    public float digGrip(float partialTick) {
        return Mth.lerp(partialTick, digGripBefore, digGrip);
    }

    private void saveMealOut(CompoundTag tag) {
        if (level().isClientSide || mealOut == null && mealsBack.isEmpty()) return;
        java.util.List<ItemStack> all = new java.util.ArrayList<>(mealsBack);
        if (mealOut != null) all.addAll(mealOut.get());
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (ItemStack food : all) if (!food.isEmpty()) list.add(food.save(level().registryAccess()));
        if (!list.isEmpty()) tag.put("MealOut", list);
    }

    private void takeMealsBack() {
        for (ItemStack food : mealsBack) if (!getInventory().addItem(food)) spawnAtLocation(food);
        mealsBack.clear();
        setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);       // the bite it was at, only shown there
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        saveMealOut(tag);
        ensureProfessionSkillsInitialized();
        tag.putUUID("NpcId", npcId);
        if (knockedDown != null) tag.put("KnockedDown", knockedDown.save());
        if (!curse.isPlain()) tag.putIntArray("Curse", curse.save());
        tag.putBoolean(TAG_GLOW_CLEANED, true);
        if (!knownPlayers.isEmpty()) {
            net.minecraft.nbt.ListTag known = new net.minecraft.nbt.ListTag();
            for (UUID player : knownPlayers) known.add(net.minecraft.nbt.NbtUtils.createUUID(player));
            tag.put("KnownPlayers", known);
        }
        if (!acquaintances.all().isEmpty()) {
            net.minecraft.nbt.ListTag days = new net.minecraft.nbt.ListTag();
            acquaintances.all().forEach((player, met) -> {
                CompoundTag one = new CompoundTag();
                one.putUUID("Player", player);
                one.putInt("Days", met.count());
                one.putLong("Last", met.last());
                days.add(one);
            });
            tag.put("PlayerDays", days);
        }
        if (!level().isClientSide && villageLink != null) {
            try {
                VillageManagerRegistry.flushBrainForSave(this);
            } catch (Exception | LinkageError e) {
                // A throw here would make Minecraft leave this villager out of the save.
                long now = level().getGameTime();
                if (now >= saveFlushQuietUntil) {
                    saveFlushQuietUntil = now + 6000L;
                    DynamicVillages.LOGGER.warn("[FarAwake] Villager {}: writing its brain into the save failed;"
                            + " saved with the last 5 s copy.", npcId, e);
                }
            }
        }
        tag.put("BrainData", brainData.copy());
        tag.putString("Profession", getProfession().name());
        if (isProfessionAnimationPreview()) {
            tag.putFloat("ProfessionAnimationPreviewSpeed", entityData.get(WORK_ANIMATION_SPEED));
            if (professionPreviewOnly != null) tag.putInt("ProfessionAnimationPreviewOnly", professionPreviewOnly.getId());
            if (previewTree != null) tag.put("ProfessionAnimationPreviewTree", previewTree.save());
            if (previewMusicTicks >= 0) tag.putBoolean("ProfessionAnimationPreviewMusic", true);
            if (previewStationPos != null) tag.putLong("ProfessionAnimationPreviewStation", previewStationPos.asLong());
        }
        if (getLumberjackSkin() >= 0) tag.putInt("LumberjackSkin", getLumberjackSkin());
        if (getFarmerSkin() >= 0) tag.putInt("FarmerSkin", getFarmerSkin());
        if (getBardSkin() >= 0) tag.putInt("BardSkin", getBardSkin());
        // By name: the order of the newcomers may change.
        if (cameAs() != null) tag.putString("CameAs", cameAs().name());
        if (getMinerSkin() >= 0) tag.putInt("MinerSkin3", getMinerSkin());
        if (dirt > 0f) tag.putFloat("Dirt", dirt);
        if (isOnTrip()) tag.putBoolean("OnTrip", true);
        if (lieDownFrom != null && isSleeping()) tag.putLong("LieDownFrom", lieDownFrom.asLong());
        if (!(this instanceof MayorEntity)) {
            tag.putBoolean("ProfessionSkillsInitialized", professionSkillsInitialized);
            tag.put("ProfessionSkills", ProfessionSkills.save(professionSkills));
        }
        if (villageLink != null) villageLink.save(tag);
        List<Tag> invTags = inventory.save(level().registryAccess());
        for (int i = 0; i < invTags.size(); i++) {
            tag.put("npc_inv" + i, invTags.get(i));
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        loadedFromSave = true;
        // A bite it was at when the world closed: only shown there, the food itself is in a pack or in MealOut.
        if (com.alex.test.village.tokens.VillageItemOwnership.isVillagerFood(getOffhandItem())) setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
        mealsBack.clear();
        for (Tag meal : tag.getList("MealOut", Tag.TAG_COMPOUND)) ItemStack.parse(level().registryAccess(), meal).ifPresent(mealsBack::add);
        if (tag.hasUUID("NpcId")) npcId = tag.getUUID("NpcId");
        // Once per villager from an older save: a stuck watch glow left on. A summoned one has no NpcId and keeps its own.
        if (tag.hasUUID("NpcId") && !tag.getBoolean(TAG_GLOW_CLEANED)) setGlowingTag(false);
        if (tag.contains("BrainData")) brainData = tag.getCompound("BrainData");
        if (tag.contains("KnockedDown")) {
            setKnockedDown(com.alex.test.village.villagers.cleric.behavior.KnockedDown.load(this, tag.getCompound("KnockedDown")));
        }
        knownPlayers.clear();
        for (Tag known : tag.getList("KnownPlayers", Tag.TAG_INT_ARRAY)) knownPlayers.add(net.minecraft.nbt.NbtUtils.loadUUID(known));
        acquaintances.clear();
        for (Tag met : tag.getList("PlayerDays", Tag.TAG_COMPOUND))
            if (met instanceof CompoundTag one && one.hasUUID("Player")) acquaintances.put(one.getUUID("Player"), one.getInt("Days"), one.getLong("Last"));
        if (tag.getBoolean("OnTrip")) setOnTrip(true);
        curse = com.alex.test.village.raid.toller.CurseRules.State.load(tag.getIntArray("Curse"));
        showCurse();
        lieDownFrom = tag.contains("LieDownFrom", Tag.TAG_LONG) ? BlockPos.of(tag.getLong("LieDownFrom")) : null;
        if (tag.contains("LumberjackSkin", Tag.TAG_INT)) {
            int skin = tag.getInt("LumberjackSkin");
            if (skin >= 0 && skin < 3) this.entityData.set(LUMBERJACK_SKIN, skin);
        }
        // Set before the profession below, so setProfession sees a skin and
        // does not roll a new one. A farmer saved before skins were stored
        // keeps the face it was already wearing.
        if (tag.contains("FarmerSkin", Tag.TAG_INT)) {
            int skin = tag.getInt("FarmerSkin");
            if (skin >= 0 && skin < FarmerSkinSequence.SKIN_COUNT) this.entityData.set(FARMER_SKIN, skin);
        } else if (tag.contains("Profession")
                && Profession.byName(tag.getString("Profession")) == Profession.FARMER) {
            this.entityData.set(FARMER_SKIN, legacyFarmerSkin());
        }
        // Bards saved before skins were stored all wore the one old skin, so
        // there is no face to keep: setProfession below deals them the next one.
        if (tag.contains("CameAs", Tag.TAG_STRING)) setCameAs(com.alex.test.village.letters.Newcomer.forJob(tag.getString("CameAs")));
        if (tag.contains("BardSkin", Tag.TAG_INT)) {
            int skin = tag.getInt("BardSkin");
            if (skin >= 0 && skin < BardSkinSequence.SKIN_COUNT) this.entityData.set(BARD_SKIN, skin);
        }
        // Likewise miners: they all wore the one tabard before.
        // "MinerSkin3" counts the three skins left after the modern hard-hat miner was
        // removed (10-17). The old "MinerSkin" counted four: 0 coal, 1 hard hat, 2 goggles,
        // 3 prospector. A hard-hat miner gets the next skin in the rotation instead.
        if (tag.contains("MinerSkin3", Tag.TAG_INT)) {
            int skin = tag.getInt("MinerSkin3");
            if (skin >= 0 && skin < MinerSkinSequence.SKIN_COUNT) this.entityData.set(MINER_SKIN, skin);
        } else if (tag.contains("MinerSkin", Tag.TAG_INT)) {
            int old = tag.getInt("MinerSkin");
            if (old == 0 || old == 2 || old == 3) {
                this.entityData.set(MINER_SKIN, old == 0 ? 0 : old - 1);
            } else if (old == 1 && level() instanceof ServerLevel serverLevel) {
                this.entityData.set(MINER_SKIN, MinerSkinSequence.nextSkin(serverLevel));
            }
        }
        if (tag.contains("Profession"))
            setProfession(Profession.byName(tag.getString("Profession")));
        // After the profession: setting it counts as a job change and wipes dirt.
        setDirt(tag.getFloat("Dirt"));
        villageLink = VillagerVillageLink.load(tag);

        List<Tag> invTags = new ArrayList<>();
        professionSkills = ProfessionSkills.load(tag, "ProfessionSkills");
        professionSkillsInitialized = tag.getBoolean("ProfessionSkillsInitialized")
                || tag.contains("ProfessionSkills", Tag.TAG_LIST);

        for (int i = 0; i < InventoryManager.SIZE; i++) {
            if (tag.contains("npc_inv" + i)) invTags.add(tag.get("npc_inv" + i));
        }
        if (!invTags.isEmpty()) {
            inventory = new InventoryManager();
            inventory.load(invTags, level().registryAccess());
        }
        // Saves from before 2026-10-16 hold "Bram · work", always shown; keep the name, hidden.
        if (givenName() != null) {
            showGivenName();
            setCustomNameVisible(false);
        }
        if (tag.contains("ProfessionAnimationPreviewSpeed", Tag.TAG_FLOAT)) {
            if (tag.contains("ProfessionAnimationPreviewOnly", Tag.TAG_INT))
                professionPreviewOnly = VillagerAnimationState.byId(tag.getInt("ProfessionAnimationPreviewOnly"));
            if (tag.getBoolean("ProfessionAnimationPreviewMusic")) previewMusicTicks = 0;
            if (tag.contains("ProfessionAnimationPreviewStation", Tag.TAG_LONG))
                previewStationPos = BlockPos.of(tag.getLong("ProfessionAnimationPreviewStation"));
            if (tag.contains("ProfessionAnimationPreviewTree", Tag.TAG_COMPOUND))
                previewTree = com.alex.test.village.villagers.lumberjack.LumberPreviewTree.load(
                        tag.getCompound("ProfessionAnimationPreviewTree"));
            startProfessionAnimationPreview(tag.getFloat("ProfessionAnimationPreviewSpeed"));
        }
    }

    public UUID getNpcId() { return npcId; }
}
