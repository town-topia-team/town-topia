package com.alex.test.village.raid;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.OpenDoorGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.monster.AbstractIllager;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;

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
    /** It works for the Toller: his green eyes. */
    private static final EntityDataAccessor<Boolean> DATA_SERVES =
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
    /**
     * Whose it is when no raid of the village's brought it (the Toller's). Such a one is never saved with its chunk: its
     * master keeps it, bag and all. No value given here either.
     */
    @Nullable private ThiefMaster own;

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
        builder.define(DATA_SERVES, false);
    }

    public boolean isServant() {
        return entityData.get(DATA_SERVES);
    }

    /** Known on the server only; a client goes by {@link #clip}. */
    public ThiefMood mood() {
        return mood;
    }

    public void setMood(ThiefMood mood) {
        this.mood = mood;
    }

    /** Nobody has noticed it: no guard, golem or pet goes for it and no villager runs from it. Server only. */
    public boolean isUnseen() {
        return posing || mood.unseen();
    }

    long setOffAt() {
        return setOffAt;
    }

    public void setOffAt(long gameTime) {
        this.setOffAt = gameTime;
    }

    /** The container it is after; null for none. */
    @Nullable
    public BlockPos aimedAt() {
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

    public void setFullBag(boolean full) {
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
        return !posing && own == null && super.shouldBeSaved();
    }

    /** It works for {@code master} from now on. Said before it joins the world. */
    public void serve(ThiefMaster master) {
        own = master;
        entityData.set(DATA_SERVES, true);
    }

    /** It has a master of its own, who is after {@code village}. */
    public boolean servesAgainst(VillageManager village) {
        return own != null && own.village() == village;
    }

    @Nullable
    ThiefMaster master() {
        if (own != null) return own;
        RaidManager raid = raid();
        return raid == null ? null : raid.thieves();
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
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putString("ThiefMood", mood.name());
        tag.putLong("ThiefSetOffAt", setOffAt);
        BlockPos lid = goal == null ? null : goal.openLid();
        if (lid != null) tag.putLong("ThiefOpenLid", lid.asLong());
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        mood = ThiefMood.byName(tag.getString("ThiefMood"));
        setOffAt = tag.getLong("ThiefSetOffAt");
        if (goal != null && tag.contains("ThiefOpenLid", Tag.TAG_LONG)) goal.leftOpen(BlockPos.of(tag.getLong("ThiefOpenLid")));
        setFullBag(RaidLoot.isCarrying(this));
    }

    /** All its master has to know to put it back where it was. Times are counted from now. */
    public CompoundTag saveForMaster() {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("x", getX());
        tag.putDouble("y", getY());
        tag.putDouble("z", getZ());
        tag.putFloat("yaw", getYRot());
        tag.putFloat("health", getHealth());
        tag.putString("mood", mood.name());
        tag.putLong("setsOffIn", Math.max(0, setOffAt - level().getGameTime()));
        BlockPos lid = goal == null ? null : goal.openLid();
        if (lid != null) tag.putLong("openLid", lid.asLong());
        return tag;
    }

    /** One just made, not in the world yet, becomes the one that was saved. */
    public void goOn(CompoundTag tag) {
        moveTo(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"), tag.getFloat("yaw"), 0.0F);
        setYHeadRot(getYRot());
        setYBodyRot(getYRot());
        if (tag.getFloat("health") > 0) setHealth(tag.getFloat("health"));
        mood = ThiefMood.byName(tag.getString("mood"));
        setOffAt = level().getGameTime() + tag.getLong("setsOffIn");
        if (goal != null && tag.contains("openLid", Tag.TAG_LONG)) goal.leftOpen(BlockPos.of(tag.getLong("openLid")));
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
    public boolean hurt(DamageSource source, float amount) {
        boolean hurt = super.hurt(source, amount);
        if (hurt && goal != null && !posing && isAlive() && level() instanceof ServerLevel server) {
            goal.onHurt(server, source.getEntity());
        }
        return hurt;
    }

    /** Killed or sent away: no lid stays open, and what is still in the bag goes back. */
    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && level() instanceof ServerLevel server) {
            if (goal != null) goal.closeLid(server);
            // Taken out of the world by something else (a world set to Peaceful): nothing in the bag is lost.
            if (RaidLoot.isCarrying(this)) RaidLoot.giveBack(server, this);
            if (own != null) own.gone(server, this);
        }
        super.remove(reason);
    }

    /** The Toller's thief squeezes past villagers: they cannot be pushed, and one in a doorway would hold him up for good. */
    @Override
    public void push(Entity other) {
        if (own == null || !(other instanceof NpcEntity)) super.push(other);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (own != null && dead && level() instanceof ServerLevel server) own.fell(server, this);
    }

    /** One with a master of its own goes with its land, as the Toller: Minecraft would only hide it, and there would be two of it later. */
    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (own == null || !(level() instanceof ServerLevel server)) return;
        if (getRemovalReason() == null || !getRemovalReason().shouldDestroy()) own.landGone(this);
        // Not at once: the chunk's list of creatures is being gone through right now.
        if (!isRemoved()) server.getServer().tell(new TickTask(server.getServer().getTickCount(), this::discard));
    }

    /** Nor with a boat it sits in. */
    @Override
    public boolean saveAsPassenger(CompoundTag tag) {
        return own == null && super.saveAsPassenger(tag);
    }

    @Override
    protected boolean canRide(Entity vehicle) {
        return own == null && super.canRide(vehicle);
    }

    /**
     * Never through a portal. The raid lives in its village's dimension: a thief that ran into a Nether portal
     * took the village's goods along to where nobody looks for them.
     */
    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    public boolean canChangeDimensions(Level from, Level to) {
        return false;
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

    /** Its clips stand still while it is frozen in ice, and go on from there. */
    @Override
    public double getTick(Object one) {
        return com.alex.test.village.golem.Frost.clock(this);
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
