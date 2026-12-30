package com.alex.test.village.raid.toller;

import com.alex.test.ModSounds;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.golem.Frost;
import com.alex.test.village.raid.RaidThief;
import com.alex.test.village.walk.OwnNavigation;
import com.alex.test.village.walk.WalkMind.Habits;
import com.alex.test.village.walk.WalkRules;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.List;

/**
 * One of the Risen (docs/features/raids/2026-12-27-toller-raid.plan.md): a dead illager who climbs out of the ground beside the
 * Toller, with an axe or a crossbow. Its {@link RisenBand} makes it, tells it whom to fight and saves it; it is never saved with
 * its chunk, so it cannot be there twice. A blow and a bolt are settled a moment before they fall: who has stepped aside is not met.
 */
public class Risen extends Monster implements GeoEntity {

    public static final int SKINS = 3;
    private static final double SPEED = 0.264;
    /** No nearer to its foe for so long: it gives up on it for a while. */
    private static final int GETS_NOWHERE = 100, REFUSES = 200;
    /** So much farther from the Toller than its place beside him (by Minecraft's paths: so far from him), or on ground that does not join his, and no nearer for so long: through the ground to him. */
    private static final double CUT_OFF = 4, LEFT_BEHIND = 12;
    private static final int BEHIND_FOR = 160;
    /** Looks for a way every 8 ticks at most and through so many tiles; to somebody on a wall it goes as near as it gets, and there looks again after 3 s. */
    static final WalkRules WALKS = new WalkRules(new Habits(8, 8, 8, 3, 1.5, 3, 3, 60, 60, 60), graph -> RouteRules.OPENS_NOTHING)
            .endingAt(WalkRules.UNDER_THEM).hurryingToTheEnd().asNearAsItGets(4000);
    /** With the Toller gone or nobody to belong to: so long until the ground takes it at the latest. */
    private static final int LEAVES_WITHIN = 300;

    private static final EntityDataAccessor<Integer> DATA_MOVE = SynchedEntityData.defineId(Risen.class, EntityDataSerializers.INT);
    /** The game time its move began. */
    private static final EntityDataAccessor<Long> DATA_SINCE = SynchedEntityData.defineId(Risen.class, EntityDataSerializers.LONG);
    /** Kind, skin and walk. */
    private static final EntityDataAccessor<Integer> DATA_LOOK = SynchedEntityData.defineId(Risen.class, EntityDataSerializers.INT);

    private final AnimatableInstanceCache animatableCache = GeckoLibUtil.createInstanceCache(this);
    /** Its own tick its move began, on either side. */
    private int began;
    @Nullable private RisenBand band;
    /** Its number in the band: its place beside the Toller. */
    int number;

    // The server's side of it, none of it saved but what saveForBand() names.
    @Nullable private LivingEntity foe;
    private int refused = -1, refusedUntil;
    private double nearest = Double.MAX_VALUE;
    private int nowhere, rest, sees, path;
    private double heldYaw;
    @Nullable private Vec3 aim;
    private boolean going, again;
    private double behind = Double.MAX_VALUE;
    private int behindFor;
    /** Counting down to falling apart; -1: not. */
    private int fallsIn = -1;
    @Nullable private Toller leavesWith;
    private boolean leaves;
    private int leaving, sinksIn = 20;
    private boolean posing;

    public Risen(EntityType<? extends Risen> type, Level level) {
        super(type, level);
        xpReward = 3;
        setCanPickUpLoot(false);
        for (EquipmentSlot slot : EquipmentSlot.values()) setDropChance(slot, 0);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Monster.createMonsterAttributes()
                .add(Attributes.MAX_HEALTH, RisenRules.HEALTH)
                .add(Attributes.MOVEMENT_SPEED, SPEED)
                .add(Attributes.ATTACK_DAMAGE, RisenRules.AXE)
                .add(Attributes.FOLLOW_RANGE, 28)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.2);
    }

    /** By our own maps (12-30), the village's and outside of it one of the ground there. */
    @Override
    protected PathNavigation createNavigation(Level level) {
        return new OwnNavigation(this, level, () -> band == null ? null : band.village(), walk -> WALKS) {
            @Override protected boolean walksOurWay() { return WalkFeel.ownWalkRisen; }
        };
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        // No door is opened, and none that stands open walked through: indoors is safe.
        if (getNavigation() instanceof GroundPathNavigation ground) {
            ground.setCanOpenDoors(false);
            ground.setCanPassDoors(false);
        }
    }

    // -------------------------------------------------------------------------
    // State
    // -------------------------------------------------------------------------

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_MOVE, 0);
        builder.define(DATA_SINCE, 0L);
        builder.define(DATA_LOOK, 0);
    }

    /** Before it joins the world. */
    void becomes(RisenBand band, int number, boolean bow, int skin, boolean drags) {
        this.band = band;
        this.number = number;
        entityData.set(DATA_LOOK, (bow ? 1 : 0) | (drags ? 2 : 0) | Math.floorMod(skin, SKINS) << 2);
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(bow ? Items.CROSSBOW : Items.IRON_AXE));
        if (bow) load(true);
    }

    public boolean hasBow() {
        return (entityData.get(DATA_LOOK) & 1) != 0;
    }

    /** One of the two walks: the one that drags a leg, or the one that lurches. */
    public boolean drags() {
        return (entityData.get(DATA_LOOK) & 2) != 0;
    }

    public int skin() {
        return Math.floorMod(entityData.get(DATA_LOOK) >> 2, SKINS);
    }

    public RisenClip clip() {
        return RisenClip.byIndex(entityData.get(DATA_MOVE) & 0xFF);
    }

    /** Another number for every move, the same clip twice running too. */
    int move() {
        return entityData.get(DATA_MOVE);
    }

    int clipTicks() {
        return tickCount - began;
    }

    /** How far its move is, for the picture. */
    public float shownTime() {
        return clipTicks();
    }

    void play(RisenClip clip) {
        play(clip, 0);
    }

    private void play(RisenClip clip, int from) {
        began = tickCount - from;
        entityData.set(DATA_SINCE, level().getGameTime() - from);
        entityData.set(DATA_MOVE, (entityData.get(DATA_MOVE) >> 8) + 1 << 8 | clip.ordinal());
    }

    @Override
    public void onSyncedDataUpdated(List<SynchedEntityData.DataValue<?>> values) {
        super.onSyncedDataUpdated(values);
        if (!level().isClientSide || values.stream().noneMatch(one -> one.id() == DATA_MOVE.id())) return;
        long gone = level().getGameTime() - entityData.get(DATA_SINCE);
        // The clocks differ by a tick or two; only one who comes into sight later finds it in the middle of a move.
        began = tickCount - (gone < 5 ? 0 : (int) Math.min(gone, 100000));
    }

    /** Not to be fought: still mostly in the ground, or on its way there for good. */
    public boolean isUnseen() {
        RisenClip clip = clip();
        return clip.isClimb() && clipTicks() < RisenRules.OPEN_AT || clip == RisenClip.SINK || clip.isEnd() || fallsIn >= 0 || posing;
    }

    /** Whether it has come against {@code village}. */
    public boolean servesAgainst(VillageManager village) {
        return band != null && band.village() == village;
    }

    /** Only stands and plays {@code clip}, for looking at. */
    void pose(RisenClip clip) {
        posing = true;
        play(clip);
    }

    // -------------------------------------------------------------------------
    // Its band's side
    // -------------------------------------------------------------------------

    /** All its band has to know to put it back where it was. */
    CompoundTag saveForBand() {
        CompoundTag tag = new CompoundTag();
        tag.putDouble("x", getX());
        tag.putDouble("y", getY());
        tag.putDouble("z", getZ());
        tag.putFloat("yaw", getYRot());
        tag.putFloat("health", getHealth());
        tag.putInt("number", number);
        tag.putInt("skin", skin());
        tag.putBoolean("bow", hasBow());
        tag.putBoolean("drags", drags());
        tag.putBoolean("loaded", isLoaded());
        RisenClip clip = clip();
        // A blow or a shot half done is begun anew; the ground and a fall go on.
        if (clip.isClimb() || clip == RisenClip.THROWN || clip == RisenClip.SINK) {
            tag.putString("move", clip.name());
            tag.putInt("for", Math.min(clipTicks(), clip.ticks()));
        }
        return tag;
    }

    /** One just made ({@link #becomes}), not in the world yet, goes on as that one. */
    void goOn(CompoundTag tag) {
        moveTo(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"), tag.getFloat("yaw"), 0);
        setYHeadRot(getYRot());
        setYBodyRot(getYRot());
        if (tag.getFloat("health") > 0) setHealth(tag.getFloat("health"));
        if (hasBow()) load(tag.getBoolean("loaded"));
        if (!tag.contains("move")) return;
        RisenClip clip = RisenClip.byName(tag.getString("move"));
        play(clip, tag.getInt("for"));
        again = clip == RisenClip.SINK;
    }

    @Nullable
    LivingEntity foe() {
        return foe;
    }

    void setFoe(@Nullable LivingEntity one) {
        if (one == foe) return;
        foe = one;
        nearest = Double.MAX_VALUE;
        nowhere = sees = path = 0;
    }

    /** It could not get to that one a moment ago. */
    boolean refuses(int id) {
        return id == refused && tickCount < refusedUntil;
    }

    /** Falls to pieces in so many ticks: the Toller is finished. */
    void fallApart(int in) {
        if (fallsIn >= 0 || isDeadOrDying()) return;
        fallsIn = in;
        setFoe(null);
    }

    /** The Toller has won: it walks after him, and the ground takes it a moment after him. */
    void leave(@Nullable Toller toller, int after) {
        leaves = true;
        leavesWith = toller;
        sinksIn = after;
        setFoe(null);
    }

    /** Off its feet, away from {@code at}. */
    void throwDown(Vec3 at) {
        RisenClip clip = clip();
        if (isUnseen() || isDeadOrDying() || clip.isClimb() || clip == RisenClip.THROWN) return;
        stopUsingItem();
        getNavigation().stop();
        Vec3 way = position().subtract(at).multiply(1, 0, 1);
        way = way.lengthSqr() < 1.0e-4 ? Vec3.directionFromRotation(0, getYRot() + 180) : way.normalize();
        // It falls on its back, so its face is to the noise.
        turns((float) (Mth.atan2(-way.z, -way.x) * Mth.RAD_TO_DEG) - 90, 180);
        setDeltaMovement(way.x * 0.5, 0.3, way.z * 0.5);
        hasImpulse = true;
        play(RisenClip.THROWN);
        playSound(ModSounds.RISEN_HURT.get(), 1, 0.8F);
    }

    /** Up out of the ground at {@code at}, not in this world yet or just gone under. */
    void climbsOut(Vec3 at, float yaw) {
        again = false;
        moveTo(at.x, at.y, at.z, yaw, 0);
        setYHeadRot(yaw);
        setYBodyRot(yaw);
        setDeltaMovement(Vec3.ZERO);
        behind = Double.MAX_VALUE;
        behindFor = 0;
        play(getRandom().nextBoolean() ? RisenClip.CLIMB : RisenClip.HEAVE);
    }

    // -------------------------------------------------------------------------
    // Its mind
    // -------------------------------------------------------------------------

    @Override
    public void tick() {
        // Frozen in ice its time stands still.
        if (Frost.isFrozen(this)) began++;
        super.tick();
        if (level().isClientSide) crumbs();
    }

    @Override
    protected void customServerAiStep() {
        super.customServerAiStep();
        if (!(level() instanceof ServerLevel level)) return;
        RisenClip clip = clip();
        int time = clipTicks();
        if (posing) {
            if (time > clip.ticks() + 20) play(clip);
            return;
        }
        if (fallsIn > 0) fallsIn--;
        if (fallsIn == 0 && !clip.isEnd() && clip != RisenClip.SINK) {
            fallsNow();
            return;
        }
        if (rest > 0) rest--;
        if (clip == RisenClip.STAND) {
            decides(level);
            return;
        }
        getNavigation().stop();
        if (time >= clip.ticks()) {
            ended(clip);
            return;
        }
        noises(clip, time);
        switch (clip) {
            case CHOP, SWEEP -> strikes(level, clip, time);
            case SHOOT -> shoots(level, time);
            case RELOAD -> loads(time);
            default -> {}
        }
    }

    private void ended(RisenClip clip) {
        if (clip.isEnd()) discard();
        else if (clip == RisenClip.SINK) {
            if (!again) discard();
            else if (band == null || !band.isAlive() || band.isOrphan()) again = false;
            else if (tickCount % 10 == 0) band.comesUpAgain(this);
        } else if (clip == RisenClip.SHOOT) play(RisenClip.RELOAD);
        else {
            rest = clip.isBlow() ? 12 + random.nextInt(14) : clip == RisenClip.RELOAD ? 8 + random.nextInt(20) : 4;
            play(RisenClip.STAND);
        }
    }

    private void fallsNow() {
        stopUsingItem();
        getNavigation().stop();
        play(random.nextBoolean() ? RisenClip.COLLAPSE : RisenClip.CRUMBLE);
        playSound(ModSounds.RISEN_DEATH.get(), 1, voice());
    }

    private void sinks(boolean comesAgain) {
        setFoe(null);
        again = comesAgain;
        stopUsingItem();
        getNavigation().stop();
        play(RisenClip.SINK);
    }

    private void decides(ServerLevel level) {
        if (leaves || band == null || band.isOrphan()) {
            goesHome();
            return;
        }
        if (foe != null && !band.mayFight(foe)) setFoe(null);
        if (hasBow() && !isLoaded()) {
            play(RisenClip.RELOAD);
            return;
        }
        if (foe == null) follows(band.toller());
        else if (hasBow()) aims(foe);
        else goesFor(foe);
    }

    /** The Toller has won or is no longer there. */
    private void goesHome() {
        boolean isThere = leavesWith != null && leavesWith.isAlive() && !leavesWith.isRemoved() && !leavesWith.clip().isInGround();
        if (++leaving < LEAVES_WITHIN && isThere) follows(leavesWith);
        else {
            getNavigation().stop();
            if (sinksIn-- <= 0) sinks(false);
        }
    }

    private void goesFor(LivingEntity one) {
        double off = one.position().subtract(position()).horizontalDistance() - (one.getBbWidth() - 0.6) / 2;
        getLookControl().setLookAt(one, 30, 30);
        boolean near = off < RisenRules.BEGINS_FROM && Math.abs(one.getY() - getY()) < RisenRules.UP && hasLineOfSight(one);
        if (near) {
            getNavigation().stop();
            turns(yawTo(one.position()), 14);
            nowhere = 0;
            // While his bell hangs open to a player nobody begins to hack at that one: the blow at the bell is what the toll is for.
            if (rest <= 0 && !(one instanceof Player && band != null && band.isBellOpenTo(one))) play(random.nextInt(5) < 3 ? RisenClip.CHOP : RisenClip.SWEEP);
            return;
        }
        chases(one, off);
    }

    private void aims(LivingEntity one) {
        double off = distanceTo(one);
        sees = hasLineOfSight(one) ? sees + 1 : 0;
        getLookControl().setLookAt(one, 30, 30);
        if (sees > 5 && off < RisenRules.SHOOTS_FROM) {
            getNavigation().stop();
            turns(yawTo(one.position()), 14);
            nowhere = 0;
            if (rest <= 0) play(RisenClip.SHOOT);
            return;
        }
        chases(one, off);
    }

    private void chases(LivingEntity one, double off) {
        if (WalkFeel.ownWalkRisen) {
            behind = Double.MAX_VALUE;
            behindFor = 0;
        }
        if (off < nearest - 0.5) {
            nearest = off;
            nowhere = 0;
        } else if (++nowhere > GETS_NOWHERE) {
            refused = one.getId();
            refusedUntil = tickCount + REFUSES;
            setFoe(null);
            getNavigation().stop();
            // Behind a wall, with others there whom it cannot get to either: back to him.
            if (WalkFeel.ownWalkRisen && !leaves && band != null && !band.isOnHisGround(this)) sinks(true);
            return;
        }
        double modifier = RisenRules.modifier(RisenRules.CHASES, SPEED);
        if (--path <= 0) {
            path = off > 10 ? 14 : 7;
            getNavigation().moveTo(one, modifier);
        }
    }

    /** At its place beside him, at his pace. */
    private void follows(@Nullable Toller toller) {
        if (toller == null || toller.isRemoved() || toller.clip().isInGround()) {
            getNavigation().stop();
            going = false;
            return;
        }
        double[] place = RisenRules.beside(number);
        boolean ours = WalkFeel.ownWalkRisen && band != null;
        Vec3 at = ours ? band.besideHim(toller, place) : toller.position().add(Vec3.directionFromRotation(0, toller.getYRot() + (float) place[0]).scale(place[1]));
        double off = at.subtract(position()).horizontalDistance(), far = distanceTo(toller);
        double left = ours ? far - place[1] : far;
        if (left > (ours ? CUT_OFF : LEFT_BEHIND) || ours && !band.isOnHisGround(this)) {
            if (left < behind - 1) {
                behind = left;
                behindFor = 0;
            } else if (++behindFor > BEHIND_FOR && !leaves) {
                sinks(true);
                return;
            }
        } else {
            behind = Double.MAX_VALUE;
            behindFor = 0;
        }
        going = off > (going ? 0.7 : 1.9);
        if (!going) {
            getNavigation().stop();
            // It stands as he stands, and now and then looks round.
            if (!toller.clip().isToll()) turns(toller.getYRot(), 5);
            else getLookControl().setLookAt(toller, 10, 30);
            return;
        }
        double modifier = RisenRules.modifier(RisenRules.follows(off, band == null ? 0.06 : band.pace()), SPEED);
        if (--path <= 0 || !ours && getNavigation().isDone()) {
            path = 10;
            if (ours && getNavigation() instanceof OwnNavigation own) own.moveAfter(at, modifier);
            else getNavigation().moveTo(at.x, toller.getY(), at.z, modifier);
        } else getNavigation().setSpeedModifier(modifier);
        getLookControl().setLookAt(at.x, getEyeY(), at.z, 10, 10);
    }

    private float yawTo(Vec3 at) {
        return (float) (Mth.atan2(at.z - getZ(), at.x - getX()) * Mth.RAD_TO_DEG) - 90;
    }

    /** Body, feet and head as one. */
    private void turns(float to, float most) {
        float yaw = Mth.approachDegrees(getYRot(), to, most);
        setYRot(yaw);
        setYBodyRot(yaw);
        if (most >= 180) setYHeadRot(yaw);
    }

    // -------------------------------------------------------------------------
    // Fighting
    // -------------------------------------------------------------------------

    private void strikes(ServerLevel level, RisenClip clip, int time) {
        if (time < RisenRules.BLOW_SET && foe != null) {
            turns(yawTo(foe.position()), 12);
            getLookControl().setLookAt(foe, 30, 30);
        }
        if (time == RisenRules.BLOW_SET) heldYaw = getYRot();
        if (time >= RisenRules.BLOW_SET) turns((float) heldYaw, 180);
        // The weight of it carries it a step on.
        if (time > RisenRules.BLOW_SET + 2 && time < RisenRules.HITS_AT && onGround()) {
            boolean close = foe != null && foe.position().subtract(position()).horizontalDistance() < 1.3;
            Vec3 way = Vec3.directionFromRotation(0, (float) heldYaw).scale(close ? 0 : 0.12);
            setDeltaMovement(way.x, getDeltaMovement().y, way.z);
        }
        if (time != RisenRules.HITS_AT || band == null) return;
        double arc = clip == RisenClip.SWEEP ? RisenRules.SWEEP_ARC : RisenRules.CHOP_ARC;
        boolean met = false;
        for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(RisenRules.REACH + 0.6), one -> one != this && band.mayFight(one))) {
            // Of the village's people only the one it is after: never more than two on one of them.
            if (one instanceof NpcEntity && one != foe || !hasLineOfSight(one)) continue;
            // Nor by chance a player at the open bell, when the blow was meant for somebody else.
            if (one instanceof Player && one != foe && band.isBellOpenTo(one)) continue;
            Vec3 off = one.position().subtract(position());
            if (!RisenRules.meets(off.x, off.y, off.z, one.getBbWidth(), heldYaw, arc)) continue;
            met = true;
            if (one.hurt(damageSources().mobAttack(this), RisenRules.AXE)) one.knockback(0.4, -off.x, -off.z);
        }
        if (!met && clip == RisenClip.CHOP) {
            BlockState ground = getBlockStateOn();
            if (!ground.isAir()) playSound(ground.getSoundType(level, getOnPos(), this).getHitSound(), 0.7F, 0.7F);
        }
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        return super.hurt(source, RisenRules.taken(amount, source.getEntity() instanceof NpcEntity || source.getEntity() instanceof AbstractGolem));
    }

    /** A shield holds against it, as against the Toller's own blows. */
    @Override
    public boolean canDisableShield() {
        return false;
    }

    private void shoots(ServerLevel level, int time) {
        if (time < RisenRules.SHOT_SET) {
            if (foe != null) {
                turns(yawTo(foe.position()), 12);
                getLookControl().setLookAt(foe, 30, 30);
                aim = new Vec3(foe.getX(), foe.getY(0.5), foe.getZ());
            }
            return;
        }
        if (time != RisenRules.SHOT_AT) return;
        LivingEntity one = foe;
        load(false);
        if (one == null || aim == null) return;
        RisenBolt bolt = new RisenBolt(this, one);
        Vec3 from = position().add(Vec3.directionFromRotation(0, getYRot()).scale(0.7)).add(0, 1.35, 0);
        bolt.setPos(from);
        Vec3 way = aim.subtract(from);
        bolt.shoot(way.x, way.y + way.horizontalDistance() * way.horizontalDistance() * 0.0095, way.z, RisenBolt.SPEED, 3);
        level.addFreshEntity(bolt);
        playSound(net.minecraft.sounds.SoundEvents.CROSSBOW_SHOOT, 1, 0.8F + random.nextFloat() * 0.1F);
        aim = null;
    }

    /** By Minecraft's own way of drawing a crossbow, so that every client sees the string come back. */
    private void loads(int time) {
        if (time == RisenRules.DRAWS_AT) startUsingItem(InteractionHand.MAIN_HAND);
        if (time != RisenRules.LOADED_AT) return;
        stopUsingItem();
        load(true);
        playSound(net.minecraft.sounds.SoundEvents.CROSSBOW_LOADING_END.value(), 0.9F, 0.85F);
    }

    private boolean isLoaded() {
        ChargedProjectiles in = getMainHandItem().get(DataComponents.CHARGED_PROJECTILES);
        return in != null && !in.isEmpty();
    }

    private void load(boolean loaded) {
        // Another stack, or nobody is told.
        ItemStack bow = getMainHandItem().copy();
        bow.set(DataComponents.CHARGED_PROJECTILES, loaded ? ChargedProjectiles.of(new ItemStack(Items.ARROW)) : ChargedProjectiles.EMPTY);
        setItemSlot(EquipmentSlot.MAINHAND, bow);
    }

    @Override
    public boolean isInvulnerableTo(DamageSource source) {
        if (super.isInvulnerableTo(source)) return true;
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return false;
        return isUnseen() || source.getEntity() != null && isAlliedTo(source.getEntity());
    }

    @Override
    public boolean isAlliedTo(Entity one) {
        return one instanceof Risen || one instanceof Toller || one instanceof RaidThief || super.isAlliedTo(one);
    }

    // -------------------------------------------------------------------------
    // Its end
    // -------------------------------------------------------------------------

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level().isClientSide || !dead) return;
        setFoe(null);
        stopUsingItem();
        play(random.nextBoolean() ? RisenClip.COLLAPSE : RisenClip.CRUMBLE);
    }

    /** No tipping over and no puff: it falls to pieces, and the ground takes them. */
    @Override
    protected void tickDeath() {
        deathTime++;
        if (!level().isClientSide) noises(clip(), clipTicks());
        if (deathTime >= RisenClip.COLLAPSE.ticks() && !level().isClientSide && !isRemoved()) remove(RemovalReason.KILLED);
    }

    @Override
    public void remove(RemovalReason reason) {
        if (reason.shouldDestroy() && band != null && !level().isClientSide) band.gone(this);
        super.remove(reason);
    }

    // It goes with its land, and its band brings it back: Minecraft would only hide it, and there would be two of it later.

    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (!(level() instanceof ServerLevel server)) return;
        if (band != null && !isDeadOrDying() && (getRemovalReason() == null || !getRemovalReason().shouldDestroy())) band.landGone(this);
        // Not at once: the chunk's list of creatures is being gone through right now.
        if (!isRemoved()) server.getServer().tell(new TickTask(server.getServer().getTickCount(), this::discard));
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean saveAsPassenger(CompoundTag tag) {
        return false;
    }

    @Override
    protected boolean canRide(Entity vehicle) {
        return false;
    }

    @Override
    public boolean canUsePortal(boolean allowPassengers) {
        return false;
    }

    @Override
    public boolean canChangeDimensions(Level from, Level to) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean requiresCustomPersistence() {
        return true;
    }

    /** No field is trodden down. */
    @Override
    public boolean canTrample(BlockState state, BlockPos at, float distance) {
        return false;
    }

    /** It squeezes past the village's people, the called ones above all: they keep their step. In the ground nothing meets it. */
    @Override
    public void push(Entity other) {
        if (!(other instanceof NpcEntity) && !(other instanceof Toller) && !clip().isClimb() && !isUnseen()) super.push(other);
    }

    @Override
    public boolean isPushable() {
        return super.isPushable() && !clip().isClimb() && !isUnseen();
    }

    // -------------------------------------------------------------------------
    // Sound and earth
    // -------------------------------------------------------------------------

    /** Each has a voice of its own, low. */
    private float voice() {
        return 0.9F + Math.floorMod(getId() * 7, 5) * 0.05F;
    }

    @Override
    public float getVoicePitch() {
        return voice() + (random.nextFloat() - 0.5F) * 0.06F;
    }

    @Nullable
    @Override
    protected SoundEvent getAmbientSound() {
        return clip() == RisenClip.STAND ? ModSounds.RISEN_IDLE.get() : null;
    }

    @Override
    public int getAmbientSoundInterval() {
        return 160;
    }

    @Override
    protected SoundEvent getHurtSound(DamageSource source) {
        return ModSounds.RISEN_HURT.get();
    }

    @Override
    protected SoundEvent getDeathSound() {
        return ModSounds.RISEN_DEATH.get();
    }

    private void noises(RisenClip clip, int time) {
        switch (clip) {
            case CLIMB -> earth(time, 5, 11, 20, 40, 52);
            case HEAVE -> earth(time, 3, 11, 18, 30, 50);
            case SINK -> earth(time, 6, 16, 28);
            case THROWN -> {
                if (time == 10) bones(0.9F);
                if (time == 14) bones(0.5F);
                if (time == 66) playSound(ModSounds.RISEN_IDLE.get(), 0.8F, voice() * 0.9F);
            }
            case COLLAPSE, CRUMBLE -> {
                if (time == 8 || time == 13 || time == 18) bones(0.9F - time * 0.02F);
                earth(time, 45);
            }
            case CHOP, SWEEP -> {
                if (time == 2) playSound(ModSounds.RISEN_WINDUP.get(), 0.9F, voice());
                if (time == RisenRules.HITS_AT - 2) playSound(ModSounds.RISEN_SWING.get(), 0.8F, clip == RisenClip.SWEEP ? 0.8F : 0.95F);
            }
            case SHOOT -> {
                if (time == 2) playSound(ModSounds.RISEN_WINDUP.get(), 0.7F, voice() * 1.1F);
            }
            default -> {}
        }
        if (clip.isClimb() && time == 34) playSound(ModSounds.RISEN_IDLE.get(), 0.9F, voice() * 0.85F);
    }

    private void earth(int time, int... when) {
        for (int one : when) if (one == time) playSound(ModSounds.RISEN_EARTH.get(), 0.9F, 0.85F + random.nextFloat() * 0.2F);
    }

    private void bones(float loud) {
        playSound(ModSounds.RISEN_BONES.get(), loud, 0.8F + random.nextFloat() * 0.2F);
    }

    /** Clients: earth thrown up round it and falling off it, dust where it comes down. */
    private void crumbs() {
        RisenClip clip = clip();
        int time = clipTicks();
        if (clip.isClimb()) {
            BlockState ground = ground();
            if (ground == null) return;
            // It breaks up, then what clings to it falls off, the last of it when it shakes itself.
            if (time >= 2 && time < 30) for (int i = 0; i < 5; i++) spurt(ground, 0.45, 0.05, 0.16);
            if (time >= 22 && time < 60 && (time < 42 || time > 51)) for (int i = 0; i < 2; i++) {
                level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground), getRandomX(0.6), getY() + 0.3 + random.nextDouble() * Math.min(1.5, time * 0.035), getRandomZ(0.6), 0, 0, 0);
            }
        } else if (clip == RisenClip.SINK && time < 40 || clip.isEnd() && time >= 42 && time < 56) {
            BlockState ground = ground();
            if (ground != null) for (int i = 0; i < 3; i++) spurt(ground, clip.isEnd() ? 0.8 : 0.45, 0.02, 0.08);
        } else if (clip == RisenClip.THROWN && time == 10 || clip.isEnd() && (time == 9 || time == 16)) {
            BlockState ground = ground();
            if (ground != null) for (int i = 0; i < 14; i++) spurt(ground, 0.8, 0.05, 0.05);
        }
    }

    @Nullable
    private BlockState ground() {
        BlockState state = level().getBlockState(BlockPos.containing(getX(), getY() - 0.2, getZ()));
        return state.isAir() || state.getRenderShape() == RenderShape.INVISIBLE ? null : state;
    }

    private void spurt(BlockState ground, double wide, double out, double up) {
        double way = random.nextDouble() * Math.PI * 2, far = wide * Math.sqrt(random.nextDouble());
        level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground), getX() + Math.cos(way) * far, getY() + 0.05, getZ() + Math.sin(way) * far,
                Math.cos(way) * out, up * random.nextDouble() * 10, Math.sin(way) * out);
    }

    // -------------------------------------------------------------------------
    // GeckoLib
    // -------------------------------------------------------------------------

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new RisenAnimator(this));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animatableCache;
    }
}
