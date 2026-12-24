package com.alex.test.village.raid;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.illager.AbstractIllager;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animatable.manager.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import com.alex.test.util.LegacyNbt;

/**
 * The Raiding Thief (docs/features/raids/2026-12-22-raiding-thief.plan.md): a warband's quiet one. It waits at the camp,
 * sneaks to a storage room, fills its bag and runs home with it, again and again. An illager to Minecraft (raiders are its
 * friends), but it never joins Minecraft's own raids and none of the vanilla raider goals run on it: {@link ThiefGoal}
 * does all it does. The raid keeps count of it in {@link RaidThieves}.
 */
public class RaidThief extends AbstractIllager implements GeoEntity {

    private static final EntityDataAccessor<Integer> DATA_CLIP =
            SynchedEntityData.defineId(RaidThief.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_BAG =
            SynchedEntityData.defineId(RaidThief.class, EntityDataSerializers.BOOLEAN);

    private final AnimatableInstanceCache animatableCache = GeckoLibUtil.createInstanceCache(this);
    private ThiefMood mood = ThiefMood.WAITING;
    /** The tick its clip began: its knife hits on the clip's slashes. */
    private int clipSince;
    /** The game time it leaves the camp at. */
    private long setOffAt;
    /** {@code /vtest raid thief <clip>}: it only stands and plays that clip. Not saved. */
    private boolean posing;
    /** Null on a client. Given no value here: {@link #registerGoals} runs before this class's own fields are set. */
    @Nullable private ThiefGoal goal;

    public RaidThief(EntityType<? extends RaidThief> type, Level level) {
        super(type, level);
        this.xpReward = 5;
        setCanPickUpLoot(false);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, ThiefMath.MAX_HEALTH)
                .add(Attributes.MOVEMENT_SPEED, ThiefMath.MOVE_SPEED)
                .add(Attributes.ATTACK_DAMAGE, ThiefMath.KNIFE_DAMAGE)
                .add(Attributes.FOLLOW_RANGE, 32.0);
    }

    // -------------------------------------------------------------------------
    // State
    // -------------------------------------------------------------------------

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_CLIP, ThiefClip.IDLE.ordinal());
        builder.define(DATA_BAG, false);
    }

    /** Known on the server only; a client goes by {@link #clip}. */
    public ThiefMood mood() {
        return mood;
    }

    void setMood(ThiefMood mood) {
        this.mood = mood;
    }

    /** Nobody has noticed it: no guard, golem or pet goes for it and no villager runs from it. Server only. */
    public boolean isUnseen() {
        return posing || mood.unseen();
    }

    long setOffAt() {
        return setOffAt;
    }

    void setOffAt(long gameTime) {
        this.setOffAt = gameTime;
    }

    /** The container it is after; null for none. */
    @Nullable
    BlockPos aimedAt() {
        return goal == null ? null : goal.aimedAt();
    }

    /** The clip it plays, chosen by the server. */
    public ThiefClip clip() {
        return ThiefClip.byIndex(entityData.get(DATA_CLIP));
    }

    void setClip(ThiefClip clip) {
        if (clip() == clip) return;
        entityData.set(DATA_CLIP, clip.ordinal());
        clipSince = tickCount;
    }

    /** Ticks since its clip began (the blend into it included). */
    int clipTicks() {
        return tickCount - clipSince;
    }

    /** Something is in the bag: it is drawn. */
    public boolean hasFullBag() {
        return entityData.get(DATA_BAG);
    }

    void setFullBag(boolean full) {
        entityData.set(DATA_BAG, full);
    }

    /** Stands still and plays {@code clip} for looking at (test command). */
    void pose(ThiefClip clip) {
        posing = true;
        setNoAi(true);
        setFullBag(clip == ThiefClip.RUN);
        setClip(clip);
    }

    /** One that only poses is gone when its part of the world is loaded again: it would stand there for good. */
    @Override
    public boolean shouldBeSaved() {
        return !posing && super.shouldBeSaved();
    }

    /** The raid it came with; null for one summoned outside any raid. */
    @Nullable
    RaidManager raid() {
        RaidSpawner.Tagged tag = RaidSpawner.tagOf(this);
        if (tag == null || !(level() instanceof ServerLevel server) || server.getServer() == null) return null;
        VillageManager village = VillageManagerRegistry.get(server.getServer()).get(tag.villageId());
        return village == null ? null : village.raids();
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput output) {
        super.addAdditionalSaveData(output);
        CompoundTag tag = new CompoundTag();
        saveLegacy(tag);
        output.store(LegacyNbt.ROOT, tag);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput input) {
        super.readAdditionalSaveData(input);
        loadLegacy(input.read(LegacyNbt.ROOT).orElseGet(CompoundTag::new));
    }

    /** Its own keys, written at the top of its save as on 1.21.1. */
    public void saveLegacy(CompoundTag tag) {
        tag.putString("ThiefMood", mood.name());
        tag.putLong("ThiefSetOffAt", setOffAt);
        BlockPos lid = goal == null ? null : goal.openLid();
        if (lid != null) tag.putLong("ThiefOpenLid", lid.asLong());
    }

    public void loadLegacy(CompoundTag tag) {
        mood = ThiefMood.byName(tag.getStringOr("ThiefMood", ""));
        setOffAt = tag.getLongOr("ThiefSetOffAt", 0L);
        if (goal != null && LegacyNbt.contains(tag, "ThiefOpenLid", Tag.TAG_LONG)) goal.leftOpen(BlockPos.of(tag.getLongOr("ThiefOpenLid", 0L)));
        setFullBag(RaidLoot.isCarrying(this));
    }

    // -------------------------------------------------------------------------
    // Brain
    // -------------------------------------------------------------------------

    @Override
    protected void registerGoals() {
        // Not super: no vanilla raider goals (banner hunting, raid pathing, the cheer).
        goalSelector.addGoal(0, new FloatGoal(this));
        goal = new ThiefGoal(this);
        goalSelector.addGoal(ThiefGoal.PRIORITY, goal);
        // Wooden doors, as for a raid's other illagers; on the village map its walk opens them itself.
        if (getNavigation() instanceof GroundPathNavigation ground) ground.setCanOpenDoors(true);
        goalSelector.addGoal(2, new OpenDoorGoal(this, false));
    }

    @Override
    public boolean hurtServer(ServerLevel server, DamageSource source, float amount) {
        boolean hurt = super.hurtServer(server, source, amount);
        if (hurt && goal != null && !posing && isAlive()) {
            goal.onHurt(server, source.getEntity());
        }
        return hurt;
    }

    /**
     * Like any monster it goes on Peaceful. 1.21.1 asked {@code shouldDespawnInPeaceful}, which a monster answers with
     * yes; 1.21.11 asks the entity type, and ours is not marked as one that leaves.
     */
    @Override
    public void checkDespawn() {
        if (level().getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL
                && !net.neoforged.neoforge.event.EventHooks.checkMobDespawn(this)) {
            discard();
            return;
        }
        super.checkDespawn();
    }

    /** Killed or sent away: no lid stays open, and what is still in the bag goes back. */
    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && level() instanceof ServerLevel server) {
            if (goal != null) goal.closeLid(server);
            // Taken out of the world by something else (a world set to Peaceful): nothing in the bag is lost.
            if (RaidLoot.isCarrying(this)) RaidLoot.giveBack(server, this);
        }
        super.remove(reason);
    }

    @Override
    public boolean canJoinRaid() {
        return false;
    }

    /** Never a patrol's banner carrier. */
    @Override
    public boolean canBeLeader() {
        return false;
    }

    @Override
    public void applyRaidBuffs(ServerLevel level, int wave, boolean unused) {}

    @Override
    public IllagerArmPose getArmPose() {
        return IllagerArmPose.NEUTRAL;
    }

    // -------------------------------------------------------------------------
    // Shows
    // -------------------------------------------------------------------------

    @Override
    public SoundEvent getCelebrateSound() {
        return SoundEvents.PILLAGER_CELEBRATE;
    }

    /** Not a sound while nobody has noticed it. */
    @Override
    @Nullable
    protected SoundEvent getAmbientSound() {
        return mood.unseen() ? null : SoundEvents.PILLAGER_AMBIENT;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return SoundEvents.PILLAGER_HURT;
    }

    @Override
    protected SoundEvent getDeathSound() {
        return SoundEvents.PILLAGER_DEATH;
    }

    /** On tiptoe. */
    @Override
    protected void playStepSound(BlockPos pos, BlockState state) {
        if (mood != ThiefMood.SNEAKING && mood != ThiefMood.STUFFING) super.playStepSound(pos, state);
    }

    /** A lighter voice than a pillager's. */
    @Override
    public float getVoicePitch() {
        return super.getVoicePitch() * 1.25F;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new ThiefAnimator(this));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animatableCache;
    }
}
