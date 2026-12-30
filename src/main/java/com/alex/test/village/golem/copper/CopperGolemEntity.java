package com.alex.test.village.golem.copper;

import com.alex.test.village.VillageManager;
import com.alex.test.village.golem.GolemBook;
import com.alex.test.village.golem.copper.errand.CopperErrandGoal;
import com.alex.test.village.golem.copper.errand.GolemErrands;
import com.alex.test.village.golem.copper.errand.GolemLoads;
import com.alex.test.village.golem.CopperBlocks;
import com.alex.test.village.golem.CopperGolemGoals;
import com.alex.test.village.golem.GolemHome;
import com.alex.test.village.golem.GolemRule;
import com.alex.test.village.golem.GolemWaker;
import com.alex.test.village.golem.MendPlace;
import com.alex.test.village.golem.SculptorBalance;
import com.alex.test.village.golem.SmallGolem;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.ItemAbilities;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;

/** The village's copper golem: small, never fights, goes green with time. What it holds is its main hand item. */
public class CopperGolemEntity extends AbstractGolem implements GeoEntity, SmallGolem {

    private static final EntityDataAccessor<Byte> AGE = SynchedEntityData.defineId(CopperGolemEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Boolean> WAXED = SynchedEntityData.defineId(CopperGolemEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Boolean> FROZEN = SynchedEntityData.defineId(CopperGolemEntity.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Byte> POSE_NUMBER = SynchedEntityData.defineId(CopperGolemEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> WAKER = SynchedEntityData.defineId(CopperGolemEntity.class, EntityDataSerializers.BYTE);
    private static final EntityDataAccessor<Byte> MOVE = SynchedEntityData.defineId(CopperGolemEntity.class, EntityDataSerializers.BYTE);
    /** When the move began, in game time: the same move twice in a row is told apart by it. */
    private static final EntityDataAccessor<Long> MOVE_AT = SynchedEntityData.defineId(CopperGolemEntity.class, EntityDataSerializers.LONG);

    private static final double SPEED = 0.2;
    /** A one-off move is not begun by a client that comes to see it this late. Its greening is counted this often. */
    private static final int PATINA_EVERY = 20;
    /** Minecraft looks for a way only as far as it can see; it has a whole village to cross. */
    private static final double FINDS_ITS_WAY = 64;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    // The server's side of it.
    private final CopperPatina patina = new CopperPatina(random.nextDouble());
    @Nullable private GolemHome home;
    @Nullable private MendPlace mendPlace;
    private boolean atItsPlace, called, mending;
    /** The Sculptor has come to it instead of it to him, and says so again every tick until this one. */
    private long seenToUntil;
    /** Game time until which the Sculptor leaves it be: he found no way to it. */
    private long leftBeUntil;
    private int seams;
    @Nullable private CopperErrandGoal errands;

    public CopperGolemEntity(EntityType<? extends CopperGolemEntity> type, Level level) {
        super(type, level);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, SculptorBalance.COPPER_HEALTH).add(Attributes.MOVEMENT_SPEED, SPEED).add(Attributes.FOLLOW_RANGE, FINDS_ITS_WAY).add(Attributes.STEP_HEIGHT, 1.0);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(AGE, (byte) 0).define(WAXED, false).define(FROZEN, false).define(POSE_NUMBER, (byte) 0)
                .define(WAKER, (byte) 0).define(MOVE, (byte) 0).define(MOVE_AT, 0L);
    }

    // What both sides know of it.
    public CopperAge age() { return CopperAge.byNumber(entityData.get(AGE)); }
    public boolean isWaxed() { return entityData.get(WAXED); }
    /** A statue: it stands as {@code freeze_<pose>} ends. */
    public boolean isFrozenStiff() { return entityData.get(FROZEN); }
    public int statuePose() { return entityData.get(POSE_NUMBER); }
    public GolemWaker waker() { return GolemWaker.values()[Math.max(0, Math.min(GolemWaker.values().length - 1, entityData.get(WAKER)))]; }
    /** The move it is in now, {@link CopperMove#NONE} once it is over. */
    public CopperMove move() {
        CopperMove move = CopperMove.byNumber(entityData.get(MOVE));
        return move.ends() && moveAge() >= move.ticks ? CopperMove.NONE : move;
    }
    public long moveBegan() { return entityData.get(MOVE_AT); }
    public int moveAge() { return (int) Math.max(0, Math.min(Integer.MAX_VALUE, level().getGameTime() - moveBegan())); }

    /** From its first tick, on every client that sees it; {@link CopperMove#NONE} ends one that goes round. */
    public void play(CopperMove move) {
        entityData.set(MOVE, (byte) move.ordinal());
        entityData.set(MOVE_AT, level().getGameTime());
    }

    // =========================================================================
    // Being made, and what is kept
    // =========================================================================

    /** @param block what the statue stood on: it is as green as that was, and as waxed */
    public void setMaking(GolemWaker by, int timesPutTogether, BlockState block) {
        entityData.set(WAKER, (byte) by.ordinal());
        seams = timesPutTogether;
        patina.load(CopperBlocks.ageOf(block).ordinal(), patina.left(), CopperBlocks.isWaxed(block), false);
        showPatina();
    }

    public int seams() { return seams; }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.remove("HandItems");
        tag.putString("Waker", waker().name());
        tag.putInt("Seams", seams);
        tag.putInt("Green", patina.age().ordinal());
        tag.putInt("GreenerIn", patina.left());
        tag.putBoolean("Waxed", patina.waxed());
        tag.putBoolean("Frozen", patina.frozen());
        tag.putInt("Pose", statuePose());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        entityData.set(WAKER, (byte) GolemWaker.byName(tag.getString("Waker")).ordinal());
        seams = Math.max(0, tag.getInt("Seams"));
        patina.load(tag.getInt("Green"), tag.contains("GreenerIn") ? tag.getInt("GreenerIn") : patina.left(), tag.getBoolean("Waxed"), tag.getBoolean("Frozen"));
        entityData.set(POSE_NUMBER, (byte) Math.floorMod(tag.getInt("Pose"), CopperMove.POSES));
        showPatina();
    }

    @Override
    protected net.minecraft.world.entity.ai.navigation.PathNavigation createNavigation(Level level) {
        return new com.alex.test.village.golem.walk.GolemNavigation(this, level, this::village);
    }

    @Override
    public void onAddedToLevel() {
        super.onAddedToLevel();
        if (level().isClientSide() || home != null) return;
        home = new GolemHome(this);
        CopperGolemGoals.setUp(this, goalSelector, home);
        showLoad();
    }

    // =========================================================================
    // Errands
    // =========================================================================

    /** What it carries stands in {@link GolemLoads}, not in its own saved data; its hand only shows it. */
    public void showLoad() {
        if (level() instanceof ServerLevel here) setItemSlot(EquipmentSlot.MAINHAND, GolemLoads.get(here.getServer()).carried(getUUID()));
    }

    @Override protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean byPlayer) {}

    public CopperErrandGoal errands() {
        if (errands == null) errands = new CopperErrandGoal(this);
        return errands;
    }

    @Override
    public void remove(RemovalReason reason) {
        if (errands != null && !level().isClientSide()) errands.close();
        super.remove(reason);
    }

    public boolean mayRunErrands() {
        return !isFrozenStiff() && !isLeashed() && !isPassenger() && !isVehicle() && mendPlace == null && !called && !isInWater() && village() != null
                && level() instanceof ServerLevel here && GolemBook.get(here.getServer()).mayStillCarry(getUUID());
    }

    /** With empty hands and nothing that matters more. */
    public boolean isFreeForErrands() {
        return mayRunErrands() && getMainHandItem().isEmpty() && !needsCare() && move() != CopperMove.COWER && move() != CopperMove.WAKE;
    }

    @Override public boolean isOnAnErrand() { return level() instanceof ServerLevel && GolemErrands.isOnOne(this); }

    /** Its walking speed on an errand; a golem woken by a Mage goes a tenth faster with a load. */
    public double errandSpeed(boolean hurry) {
        double speed = hurry ? 1.5 : 1.15;
        return waker() == GolemWaker.MAGE && !getMainHandItem().isEmpty() ? speed * Math.sqrt(1.1) : speed;
    }

    /** The same in blocks a tick over the ground. */
    public double errandPace(boolean hurry) {
        double speed = errandSpeed(hurry) * getAttributeValue(Attributes.MOVEMENT_SPEED);
        return speed * speed * 2.2;
    }

    // =========================================================================
    // Going green
    // =========================================================================

    private void showPatina() {
        entityData.set(AGE, (byte) patina.age().ordinal());
        entityData.set(WAXED, patina.waxed());
        entityData.set(FROZEN, patina.frozen());
        AttributeInstance speed = getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed != null) speed.setBaseValue(SPEED * Math.sqrt(patina.age().pace()));      // a mob's pace goes with the square of its speed
    }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide() || !isAlive()) return;
        if (home != null) home.keepInside();
        if (seenToUntil != 0 && level().getGameTime() > seenToUntil) leaveOnTheSpot();
        if (move() != CopperMove.NONE) sound(move(), moveAge());
        // Not under the Sculptor's hands.
        if (tickCount % PATINA_EVERY == 0 && mendPlace == null) grow(PATINA_EVERY);
    }

    /** The quiet sounds of its moves, on the ticks its hands and feet land in the clip (tools/copper/CopperClips). */
    private void sound(CopperMove move, int tick) {
        switch (move) {
            case TAP_ROD -> { if (tick == 20 || tick == 27) playSound(SoundEvents.COPPER_HIT, 0.4F, tick == 20 ? 1.7F : 1.9F); }
            case HOP -> { if (tick == 14 || tick == 23) playSound(SoundEvents.COPPER_STEP, 0.3F, 1.5F); }
            case STIFF -> { if (tick == 26 || tick == 33) playSound(SoundEvents.COPPER_HIT, 0.4F, 0.9F); }
            case FREEZE -> { if (tick == 4 || tick == 13 || tick == 24 || tick == 37) playSound(SoundEvents.COPPER_GRATE_STEP, 0.4F, 0.6F); }
            case WAKE, THAW -> { if (tick == 25) playSound(SoundEvents.COPPER_GRATE_STEP, 0.5F, 1.2F); }
            default -> { }
        }
    }

    /** That many ticks of weather at once; public for tests and films. */
    public void grow(int ticks) {
        switch (patina.pass(ticks, random.nextDouble())) {
            case NONE -> { }
            case GREENER -> showPatina();
            case FROZE -> {
                goalSelector.getAvailableGoals().forEach(WrappedGoal::stop);
                getNavigation().stop();
                setDeltaMovement(0, getDeltaMovement().y, 0);
                dropLeash(true, true);
                if (level() instanceof ServerLevel here) {
                    GolemErrands.end(this);
                    GolemLoads.get(here.getServer()).bringBack(getUUID());
                }
                showLoad();
                entityData.set(POSE_NUMBER, (byte) random.nextInt(CopperMove.POSES));
                play(CopperMove.FREEZE);
                showPatina();
                playSound(SoundEvents.COPPER_PLACE, 0.8F, 0.6F);
            }
        }
    }

    /** One layer off, wax first; false when there is none. */
    public boolean scrape() {
        boolean was = patina.frozen(), wax = patina.waxed();
        if (!patina.scrape(random.nextDouble())) return false;
        showPatina();
        if (was && !patina.frozen()) play(CopperMove.THAW);
        level().levelEvent(wax ? LevelEvent.PARTICLES_WAX_OFF : LevelEvent.PARTICLES_SCRAPE, blockPosition(), 0);
        level().playSound(null, this, wax ? SoundEvents.AXE_WAX_OFF : SoundEvents.AXE_SCRAPE, SoundSource.NEUTRAL, 1, 1);
        return true;
    }

    /** So green that the Sculptor sees to it by himself. With wax on, the player wants it as it is. */
    public boolean needsScraping() {
        return !patina.waxed() && patina.age().isStiff();
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (held.canPerformAction(ItemAbilities.AXE_SCRAPE)) {
            if (age() == CopperAge.COPPER && !isWaxed()) return InteractionResult.PASS;
            if (!level().isClientSide() && scrape()) held.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            return InteractionResult.sidedSuccess(level().isClientSide());
        }
        if (held.is(Items.HONEYCOMB)) {
            if (isWaxed()) return InteractionResult.PASS;
            if (!level().isClientSide() && patina.wax()) {
                showPatina();
                held.consume(1, player);
                level().levelEvent(LevelEvent.PARTICLES_AND_SOUND_WAX_ON, blockPosition(), 0);
            }
            return InteractionResult.sidedSuccess(level().isClientSide());
        }
        if (held.is(Items.COPPER_INGOT) && getHealth() < getMaxHealth()) {
            if (player instanceof ServerPlayer one) {
                // Where no village's rule holds, a player mends it by hand, as Minecraft's iron golem.
                if (GolemRule.onlySculptorMends(this)) GolemRule.tellWhoMends(one, this);
                else {
                    mend(SculptorBalance.HEALTH_PER_COPPER_INGOT);
                    held.consume(1, player);
                    playSound(SoundEvents.IRON_GOLEM_REPAIR, 0.8F, 1.4F);
                }
            }
            return InteractionResult.sidedSuccess(level().isClientSide());
        }
        return super.mobInteract(player, hand);
    }

    /** Copper needs no air; frozen, it could not swim up for it either. */
    @Override protected int decreaseAirSupply(int air) { return air; }

    // A statue neither thinks nor is shoved about.
    @Override protected boolean isImmobile() { return super.isImmobile() || isFrozenStiff(); }
    @Override public boolean isPushable() { return super.isPushable() && !isFrozenStiff(); }
    @Override public void knockback(double strength, double x, double z) { if (!isFrozenStiff()) super.knockback(strength, x, z); }
    @Override public boolean canBeLeashed() { return super.canBeLeashed() && !isFrozenStiff(); }

    // =========================================================================
    // Its village and the Sculptor
    // =========================================================================

    @Override
    @Nullable
    public VillageManager village() {
        return home == null ? null : home.current();
    }

    @Override @Nullable public MendPlace mendPlace() { return mendPlace; }
    @Override public boolean isAtItsPlace() { return atItsPlace; }
    @Override public void callHome(boolean now) { called = now; }
    @Override public boolean isCalled() { return called; }
    @Override public boolean isWaking() { return move() == CopperMove.WAKE; }

    @Override
    public void setMendPlace(@Nullable MendPlace place, boolean isThere) {
        mendPlace = place;
        atItsPlace = place != null && isThere;
        seenToUntil = 0;
    }

    /** A frozen one cannot come: the Sculptor works on it here. Said again every tick, or it is let go. */
    public void seeToOnTheSpot(MendPlace here) {
        mendPlace = here;
        atItsPlace = true;
        seenToUntil = level().getGameTime() + 40;
    }

    public void leaveBe(int ticks) { leftBeUntil = level().getGameTime() + ticks; }
    public boolean isLeftBe() { return level().getGameTime() < leftBeUntil; }

    public boolean isSeenToOnTheSpot() { return seenToUntil != 0; }

    /** The Sculptor is done or was called away. */
    public void leaveOnTheSpot() {
        if (seenToUntil == 0) return;
        setMendPlace(null, false);
        stopSettled();
    }

    @Override public boolean isWhole() {
        // Once the Sculptor is at it, he goes on down to the bright copper.
        boolean green = move() == CopperMove.SCRAPED ? !isWaxed() && age() != CopperAge.COPPER : needsScraping();
        return getHealth() >= getMaxHealth() && !green;
    }

    @Override
    public boolean needsCare() {
        return SculptorBalance.shouldGoHome(getHealth(), getMaxHealth(), false) || needsScraping() && level().isDay();
    }

    @Override
    public boolean isFitAgain() {
        return getHealth() >= getMaxHealth() * SculptorBalance.FIT_AGAIN_FROM && !needsScraping();
    }

    @Override public float condition() { return getHealth() - age().ordinal() - (isFrozenStiff() ? 1 : 0); }
    @Override public void playSettled() { play(CopperMove.MEND_HOLD); }
    @Override public void playMended() { play(CopperMove.MENDED); }
    @Override public void stopSettled() { if (move() == CopperMove.MEND_HOLD || move() == CopperMove.SCRAPED) play(CopperMove.NONE); }

    @Override
    public void mend(float health) {
        mending = true;
        try {
            heal(health);
        } finally {
            mending = false;
        }
    }

    @Override public boolean isMending() { return mending; }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return cache;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        CopperGolemAnimations.register(this, controllers);
    }

    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.COPPER_HIT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.COPPER_BREAK; }
    @Override protected void playStepSound(BlockPos pos, BlockState state) { playSound(SoundEvents.COPPER_STEP, 0.15F, 1.4F); }
}
