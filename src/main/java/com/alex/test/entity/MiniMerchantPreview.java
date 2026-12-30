package com.alex.test.entity;

import com.alex.test.entity.merchant.MerchantAnimator;
import com.alex.test.entity.merchant.MerchantAnswers;
import com.alex.test.entity.merchant.MerchantBeats;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantTalk;
import com.alex.test.entity.merchant.MerchantWalkLoopGoal;
import com.alex.test.entity.merchant.StallRoutine;
import com.alex.test.entity.merchant.StallSignClock;
import com.alex.test.entity.merchant.StallVisit;
import com.alex.test.entity.merchant.StallWalkGoal;
import com.alex.test.entity.merchant.TalkWord;
import com.alex.test.entity.merchant.stall.SignSpot;
import com.alex.test.entity.merchant.stall.StallFrame.Dir;
import com.alex.test.entity.merchant.stall.StallLayout;
import com.alex.test.entity.merchant.stall.StallLayouts;
import com.alex.test.entity.merchant.stall.StallPlan;
import com.alex.test.entity.merchant.stall.StallSpace;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.walk.OwnNavigation;
import com.alex.test.village.walk.WalkMind;
import com.alex.test.village.walk.WalkRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * A stand-in that shows a merchant model (Mini, Mid or Large: {@code geo/entity/<model>.geo.json}, one entity type
 * each, all this class) in the world, with his moves (docs/features/visitors/2026-12-07-merchant-animations.plan.md
 * and 2026-12-07-merchant-stall-layouts.plan.md). It cannot be hurt or pushed, and {@code /villager preview clear}
 * removes it.
 * <ul>
 * <li>Standing: turns his head to a nearby player.</li>
 * <li>Walking ({@code walk} command): round a 4 x 4 block square, a rare beat every 20-40 s; the beats where he
 *     stops (the Mini's hitch and stumble, the Large's watch) stop him for their length.</li>
 * <li>Stall ({@code stall} command, {@link #startStall}): the stall routine ({@link StallVisit}, shared with the real
 *     merchant since 12-19), walked with Minecraft's path finder ({@link StallWalkGoal}). The command again closes up.</li>
 * </ul>
 * Nothing of this is saved: a figure loaded from a save stands, packed.
 */
public class MiniMerchantPreview extends PathfinderMob implements GeoEntity, StallVisit.Body, com.alex.test.entity.merchant.MerchantFigure {

    public static final int MODE_STAND = 0, MODE_WALK = 1, MODE_STALL = 2;
    /** Beats in which he stops walking, with their length in ticks; every other walking beat plays over the walk. */
    public static final Map<String, Integer> STOP_BEATS = Map.of("beat_hitch", 54, "beat_stumble", 40, "beat_watch", 72);
    public static final Set<String> OVERLAY_BEATS = Set.of("beat_twirl", "beat_hat", "beat_monocle");

    private static final EntityDataAccessor<Integer> DATA_MODE =
            SynchedEntityData.defineId(MiniMerchantPreview.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_PHASE =
            SynchedEntityData.defineId(MiniMerchantPreview.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> DATA_LAYOUT =
            SynchedEntityData.defineId(MiniMerchantPreview.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_VARIANT =
            SynchedEntityData.defineId(MiniMerchantPreview.class, EntityDataSerializers.STRING);
    /** His answer to a seller, the seller's entity id and the good shown in it ({@link MerchantAnswers}). */
    private static final EntityDataAccessor<Integer> DATA_TALK =
            SynchedEntityData.defineId(MiniMerchantPreview.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_TALK_PARTNER =
            SynchedEntityData.defineId(MiniMerchantPreview.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<ItemStack> DATA_TALK_GOOD =
            SynchedEntityData.defineId(MiniMerchantPreview.class, EntityDataSerializers.ITEM_STACK);

    private final AnimatableInstanceCache animatableCache = GeckoLibUtil.createInstanceCache(this);
    private final StallVisit visit = new StallVisit(this);
    private final MerchantAnswers answers = new MerchantAnswers(this, DATA_TALK, DATA_TALK_PARTNER);
    private MerchantKind kind;
    private MerchantBeats walkBeats;
    private int stopTicks;

    // client only: when acting (a beat, unpack or pack-up) last began or ended, for the head's look blend
    private final ActingClock actingClock = new ActingClock();
    // client only: when his stall steps began here, for his sign's timing
    private final StallSignClock signClock = new StallSignClock();

    public MiniMerchantPreview(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setInvulnerable(true);
        setPersistenceRequired();
        if (getNavigation() instanceof GroundPathNavigation ground) {      // a room stall is behind a door
            ground.setCanOpenDoors(true);
            ground.setCanPassDoors(true);
        }
    }

    /** His path finder keeps him off his counter: without it he hops over the barrel to the stand behind it. */
    @Override
    protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level) {
        return new OwnNavigation(this, level, this::villageHere, walk -> new WalkRules(WALKS, new WalkRules.Ways() {
            @Override public RouteRules on(NavGraph graph) { return RouteRules.villagerButFor(counter()); }
            @Override public int mood() { return counter().hashCode(); }
        })) {
            @Override protected boolean walksOurWay() { return WalkFeel.ownWalkOutside; }
            @Override
            protected net.minecraft.world.level.pathfinder.PathFinder createPathFinder(int maxVisitedNodes) {
                nodeEvaluator = new net.minecraft.world.level.pathfinder.WalkNodeEvaluator() {
                    @Override
                    public net.minecraft.world.level.pathfinder.PathType getPathType(
                            net.minecraft.world.level.pathfinder.PathfindingContext context, int x, int y, int z) {
                        return offLimits(x, z) ? net.minecraft.world.level.pathfinder.PathType.BLOCKED
                                : super.getPathType(context, x, y, z);
                    }
                };
                nodeEvaluator.setCanPassDoors(true);
                return new net.minecraft.world.level.pathfinder.PathFinder(nodeEvaluator, maxVisitedNodes);
            }
        };
    }

    private static final WalkMind.Habits WALKS = new WalkMind.Habits(20, 8, 8, 3, 1.5, 3, 2, 0, 60, 60);

    @Nullable
    private VillageManager villageHere() {
        return level() instanceof ServerLevel server ? VillageManagerRegistry.get(server.getServer()).findVillageAt(server, blockPosition()) : null;
    }

    /** The tiles he keeps off, on the ground and on the barrel itself. */
    private Set<Long> counter() {
        Set<Long> tiles = new HashSet<>();
        BlockPos at = blockPosition();
        for (BlockPos each : BlockPos.betweenClosed(at.offset(-6, -1, -6), at.offset(6, 2, 6))) if (offLimits(each.getX(), each.getZ())) tiles.add(NavNode.key(each.getX(), each.getY(), each.getZ()));
        return tiles;
    }

    /** Whether the block column x, z is one he never walks on or over (his barrel while he is at his stall). */
    private boolean offLimits(int x, int z) {
        // the path finder is built in the super constructor, before this class's fields are set
        return visit != null && mode() == MODE_STALL && visit.offLimits(x, z);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.2)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_MODE, MODE_STAND);
        builder.define(DATA_PHASE, StallRoutine.Phase.NONE.ordinal());
        builder.define(DATA_LAYOUT, "");
        builder.define(DATA_VARIANT, "");
        builder.define(DATA_TALK, TalkWord.NONE);
        builder.define(DATA_TALK_PARTNER, 0);
        builder.define(DATA_TALK_GOOD, ItemStack.EMPTY);
    }

    // ---- his answers, as the real merchant gives them (for scenes with a seller; he does not trade)

    /** Server: he answers {@code seller}, showing {@code good} where it changes hands; null: no answer. */
    public void talk(MerchantTalk talk, LivingEntity seller, ItemStack good) {
        if (talk == null || !isAlive()) return;
        entityData.set(DATA_TALK_GOOD, good.isEmpty() ? ItemStack.EMPTY : good.copyWithCount(1));
        answers.say(talk, seller);
    }

    /** A figure in a scene, gone with it: never written into the world's save. */
    private boolean neverSaved;

    /** Server: this figure is never saved. Whoever put it there must take it away before its chunk unloads. */
    public void neverSave() { neverSaved = true; }

    @Override
    public boolean shouldBeSaved() { return !neverSaved && super.shouldBeSaved(); }

    /** Server: the talk is over. */
    public void endTalk() {
        if (answers.end()) entityData.set(DATA_TALK_GOOD, ItemStack.EMPTY);
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_TALK.equals(key) && level().isClientSide) answers.heard();
    }

    @Override
    public int talkWord() { return answers.word(); }

    @Override
    public int talkAge() { return answers.age(); }

    @Override
    public int talkPartnerId() { return answers.partnerId(); }

    @Override
    public ItemStack talkGood() { return entityData.get(DATA_TALK_GOOD); }

    /** Not in {@code aiStep}: a figure without AI answers too, and its answer must end. */
    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide && answers.tick()) entityData.set(DATA_TALK_GOOD, ItemStack.EMPTY);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new StallWalkGoal(this));
        goalSelector.addGoal(0, new MerchantWalkLoopGoal(this));
        goalSelector.addGoal(1, new OpenDoorGoal(this, true));
        goalSelector.addGoal(1, new LookAtPlayerGoal(this, Player.class, 10.0F));
        goalSelector.addGoal(2, new RandomLookAroundGoal(this));
    }

    /** Which merchant this figure is, by its entity type. */
    @Override
    public MerchantKind kind() {
        if (kind == null) kind = MerchantKind.byEntityPath(BuiltInRegistries.ENTITY_TYPE.getKey(getType()).getPath());
        return kind;
    }

    public int mode() { return entityData.get(DATA_MODE); }

    @Override
    public StallRoutine.Phase phase() { return StallRoutine.Phase.values()[entityData.get(DATA_PHASE)]; }

    /** His layout at the stall (both sides), or null when he has none. */
    @Override
    public StallLayout layout() {
        String name = entityData.get(DATA_LAYOUT);
        if (name.isEmpty()) return null;
        if (name.equals(StallLayouts.FALLBACK.name())) return StallLayouts.FALLBACK;
        for (StallLayout l : StallLayouts.of(kind())) if (l.name().equals(name)) return l;
        return null;
    }

    /** His layout's variant (the Mid's smallest: hang or lean), or null. */
    @Override
    public String variant() {
        String v = entityData.get(DATA_VARIANT);
        return v.isEmpty() ? null : v;
    }

    /** He trades sitting (the Mini on his box): every real layout of a merchant who has a seat, never the fallback. */
    @Override
    public boolean seated() {
        StallLayout l = layout();
        return kind().riseTicks() > 0 && l != null && l != StallLayouts.FALLBACK;
    }

    /** Navigation speed that makes his ground speed about the walk clip's own (the clip is sped to the real speed). */
    public double walkModifier() {
        return kind().walkSpeed() / (0.2 * 8.7);
    }

    /** Where the path finder walks him next (to the stall, the sign, off), or null. */
    public Vec3 walkTarget() {
        return mode() == MODE_STALL ? visit.walkTarget() : null;
    }

    /** Where he steps next inside his stall (a stroll's tile, or his stand), or null: {@link StallWalkGoal}. */
    public Vec3 stepTarget() {
        return mode() == MODE_STALL ? visit.stepTarget() : null;
    }

    /** A stroll he cannot finish is given up where he is. */
    public void dropStroll() { visit.dropStroll(); }

    /** A stop beat holds him still. */
    public boolean stopped() { return stopTicks > 0; }

    /** Starts the walk round a 4 x 4 square from where he stands. */
    public void startWalkLoop() {
        entityData.set(DATA_MODE, MODE_WALK);
    }

    /** Starts the stall visit ({@link StallVisit#start}). */
    public void startStall(StallSpace space, StallPlan plan, Optional<SignSpot.Placed> sign, int floorY, int doorY) {
        visit.start(space, plan, sign, floorY, doorY);
    }

    /** The stall command again: closes up if his goods are out; he then packs up, takes his sign down and walks off. */
    public boolean packUp() { return visit.close(); }

    /** The plan he works to (server side), or null when he is not at a stall. */
    public StallPlan plan() { return mode() == MODE_STALL ? visit.plan() : null; }

    @Override
    public void aiStep() {
        super.aiStep();
        if (level().isClientSide) {
            signClock.note(phase(), tickCount);
            return;
        }
        if (stopTicks > 0) stopTicks--;
        boolean moving = getDeltaMovement().horizontalDistanceSqr() > 1.0E-4;
        if (walkBeats == null) walkBeats = new MerchantBeats(getUUID().getLeastSignificantBits());
        boolean laden = mode() != MODE_STALL || !visit.goodsOut();               // his walking beats need his pack
        if (mode() != MODE_STAND && laden && moving && stopTicks == 0 && walkBeats.tickWalking(true)) {
            String beat = walkBeats.pick(kind().walkBeats());
            triggerAnim(STOP_BEATS.containsKey(beat) ? MerchantAnimator.BODY : MerchantAnimator.BEAT, beat);
            stopTicks = STOP_BEATS.getOrDefault(beat, 0);
            if (stopTicks > 0) getNavigation().stop();
        }
        if (mode() == MODE_STALL) visit.tick();
    }

    /** A peek's look wins over the look goals: this runs after them and before the look control. */
    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        Vec3 peekAt = visit.peekAt();
        if (peekAt != null) getLookControl().setLookAt(peekAt.x, peekAt.y, peekAt.z);
    }

    // ---- StallVisit.Body

    @Override
    public PathfinderMob mob() { return this; }

    @Override
    public void showPhase(StallRoutine.Phase phase) { entityData.set(DATA_PHASE, phase.ordinal()); }

    @Override
    public void showLayout(StallLayout layout, String variant) {
        entityData.set(DATA_LAYOUT, layout.name());
        entityData.set(DATA_VARIANT, variant == null ? "" : variant);
        entityData.set(DATA_MODE, MODE_STALL);
    }

    @Override
    public void showStanding() {
        entityData.set(DATA_MODE, MODE_STAND);
        entityData.set(DATA_LAYOUT, "");
        entityData.set(DATA_VARIANT, "");
    }

    @Override
    public void stopBeats() {
        stopTriggeredAnim(MerchantAnimator.BODY, null);
        stopTriggeredAnim(MerchantAnimator.BEAT, null);
        stopTicks = 0;
    }

    @Override
    public void stopBodyClip() { stopTriggeredAnim(MerchantAnimator.BODY, null); }

    @Override
    public void playTradeBeat(String beat) { triggerAnim(MerchantAnimator.BODY, beat); }

    @Override
    public void remove(Entity.RemovalReason reason) {
        if (!level().isClientSide) visit.takeDownAll();
        super.remove(reason);
    }

    /** Minecraft's yaw for a facing (south 0, west 90, north 180, east -90). */
    public static float yawOf(Dir d) { return StallVisit.yawOf(d); }

    /** While he stands at his stall or hangs his sign, his body keeps its facing (else the body follows the head). */
    @Override
    protected float tickHeadTurn(float yRot, float animStep) {
        switch (phase()) {
            case UNPACK, TRADING, PACK_UP, RISE, SIGN_UP, SIGN_DOWN -> {
                yBodyRot = getYRot();
                return animStep;
            }
            default -> { return super.tickHeadTurn(yRot, animStep); }
        }
    }

    @Override
    public boolean signOnWallNow() { return signClock.signOnWall(phase(), tickCount); }

    @Override
    public ActingClock actingClock() { return actingClock; }

    /** In stall mode: walking up, laid out, or walking off. */
    public boolean atStall() { return mode() == MODE_STALL; }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) && super.hurt(source, amount);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new MerchantAnimator<>(this), MerchantAnimator.overlay(this));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animatableCache;
    }
}
