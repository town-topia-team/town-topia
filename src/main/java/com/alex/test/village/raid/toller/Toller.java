package com.alex.test.village.raid.toller;

import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.RelativeMovement;
import com.alex.test.village.villagers.cleric.behavior.ClericActivity;
import com.alex.test.village.villagers.cleric.behavior.KnockedDown;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.entity.visitor.AbstractTravelerEntity;
import com.alex.test.network.TollerPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.raid.RaidKidnap;
import com.alex.test.village.raid.TollerRaid;
import com.alex.test.village.raid.TollerWalk;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The Toller (docs/features/raids/2026-12-27-toller-raid.plan.md): he raises his bell for four beats and rings it; a blow on
 * the bell while it hangs open (the CLANG) stops him. Piece 1: only by {@code /vtest toller}. In a raid he hits back at players ({@link TollerBlows}).
 * Nothing but {@code /kill} and the void hurts him, he is never saved, and he is no {@code Enemy}, so guards and golems leave him be.
 */
public final class Toller extends PathfinderMob implements GeoEntity {

    /** His move in one word, so that it is never heard in halves: the game time it began, then first toll or not, then the clip. */
    private static final EntityDataAccessor<Long> DATA_MOVE = SynchedEntityData.defineId(Toller.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Integer> DATA_CRACKS = SynchedEntityData.defineId(Toller.class, EntityDataSerializers.INT);
    /** The game time of the first beat of his march; 0: he is not marching. The music counts from it. */
    private static final EntityDataAccessor<Long> DATA_BEAT = SynchedEntityData.defineId(Toller.class, EntityDataSerializers.LONG);
    /** He came with his fog, which stays while he does. */
    private static final EntityDataAccessor<Boolean> DATA_FOG = SynchedEntityData.defineId(Toller.class, EntityDataSerializers.BOOLEAN);
    /** Beats he stands between two tolls while he goes on tolling by himself. */
    private static final int REST = 8 * TollClock.BEAT;
    private static final int MEASURE_EVERY = 20;
    private static final int FLINCH = 10;
    /** Beaten, he is on his knee from here on and turns no more. */
    private static final int TURNED_BY = 20;
    /** The nearest village this near hears his toll. */
    private static final int HEARD = 32;
    /** His arrival is a camera shot for players this near (blocks), and nobody there is hurt meanwhile. */
    public static final int ARRIVAL_SEEN = 40;
    /** Nobody strikes the bell by hand from further off, and his staff pushes nobody there (blocks). */
    private static final double BLOW_FAR = 12;
    /** Somebody thrown back comes down within so many blocks. */
    private static final double FLIES = 4.5;
    /** This young (ticks) on a screen he has just come into sight there. */
    private static final int JUST_SEEN = 5;
    /** Blocks a tick his feet are made for ("walk" goes 20.8 pixels in 40 ticks). */
    private static final double PACE = 0.0325;
    public static final ResourceKey<DamageType> STAFF = hurt("toller_staff"), RING = hurt("toller_ring"), WAVE = hurt("toller_wave");
    /** Lower than this over his feet he ducks; to raise the bell he needs that much. */
    private static final double STANDS = 3.0, TOLLS = 3.5;

    private final AnimatableInstanceCache animatableCache = GeckoLibUtil.createInstanceCache(this);
    private final TollerBell bell;
    private final TollerBell[] parts;
    /** What this player's screen shows. Clients only. */
    private final TollerShow show = new TollerShow();
    private float look, lookBefore;
    private float pace, paceBefore, duck, duckBefore, climb, climbBefore;

    // Server only.
    private boolean goesOn;
    private boolean tolled;
    private boolean rung;
    private final Set<UUID> lockedOut = new HashSet<>();
    private long begunAt = System.nanoTime();
    private int knockedAt;
    /** Until this age nobody near is hurt: the camera shot of his arrival, and a moment to look round after it. */
    private int guardsUntil;
    @Nullable private TollerWalk way;
    @Nullable private TollerPace march;
    private final TollerCalling calling = new TollerCalling(this);
    /** The village his toll calls somebody out of: the one he marches on, or stands in. */
    @Nullable private VillageManager village;
    /** What he has come for; null: only to be looked at. */
    @Nullable private TollerRaid raid;
    /** Once he is under the ground he does not come up again. */
    private boolean leaves;
    /** Who struck the last note (a player may die and come back since): he looks at them once more. */
    @Nullable private UUID striker;
    private final TollerBlows blows = new TollerBlows();
    private final TollerWaves waves = new TollerWaves(this);
    private final TollerOrder order = new TollerOrder();
    private final TollerGuards guards = new TollerGuards(this);
    /** Whom his blow is meant for, and where they were when his aim still followed them. */
    @Nullable private UUID meant;
    /** How many ticks later each one is asked about the staff's blow he is at now: their line. */
    private final Map<UUID, Integer> late = new HashMap<>();
    /** Under the ground: since when (game time, -1: he is not), and where he comes up. */
    private long risesFrom = -1;
    @Nullable private BlockPos risesAt;
    /** The land there is waited for so long. */
    private static final int LAND_WAKES = 100;
    private Vec3 aimedAt = Vec3.ZERO;
    /** He stopped in the middle of his walk for a blow. */
    private boolean midWalk;

    public Toller(EntityType<? extends Toller> type, Level level) {
        super(type, level);
        bell = new TollerBell(this);
        parts = new TollerBell[] {bell};
        // As the ender dragon does it: the bell's number follows his, on both sides.
        setId(ENTITY_COUNTER.getAndAdd(parts.length + 1) + 1);
        setPersistenceRequired();
        xpReward = 0;
        moveControl = new TollerMoveControl(this);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 100)
                .add(Attributes.MOVEMENT_SPEED, 0.25)
                .add(Attributes.KNOCKBACK_RESISTANCE, 1)
                .add(Attributes.EXPLOSION_KNOCKBACK_RESISTANCE, 1)
                .add(Attributes.STEP_HEIGHT, 1.13)
                .add(Attributes.FOLLOW_RANGE, 32);
    }

    // -------------------------------------------------------------------------
    // The bell
    // -------------------------------------------------------------------------

    @Override
    public void setId(int id) {
        super.setId(id);
        // Asked once by the super constructors' side, before there are parts.
        if (parts != null) for (int i = 0; i < parts.length; i++) parts[i].setId(id + i + 1);
    }

    @Override
    public boolean isMultipartEntity() {
        return true;
    }

    @Override
    public PartEntity<?>[] getParts() {
        return parts;
    }

    /** The middle of the bell in the world, that far into a clip. */
    public Vec3 bellAt(String clip, double time) {
        double[] at = TollerMath.bell(clip, time, yBodyRot);
        return position().add(at[0], at[1], at[2]);
    }

    public int cracks() {
        return Mth.clamp(entityData.get(DATA_CRACKS), 0, TollerMath.CLANGS);
    }

    // -------------------------------------------------------------------------
    // His move
    // -------------------------------------------------------------------------

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_MOVE, 0L);
        builder.define(DATA_CRACKS, 0);
        builder.define(DATA_BEAT, 0L);
        builder.define(DATA_FOG, false);
    }

    public TollerClip clip() {
        return TollerClip.byIndex((int) (entityData.get(DATA_MOVE) & 63));
    }

    private boolean isFirstToll() {
        return (entityData.get(DATA_MOVE) & 64) != 0;
    }

    private long began() {
        return entityData.get(DATA_MOVE) >> 7;
    }

    private void begin(TollerClip clip, boolean first) {
        entityData.set(DATA_MOVE, level().getGameTime() << 7 | (first ? 64 : 0) | clip.ordinal());
        begunAt = System.nanoTime();
    }

    /** The same by the clock on the wall, in ticks of a server that keeps up. Servers only. */
    private double reallySinceBegan() {
        return (System.nanoTime() - begunAt) / 5.0e7;
    }

    private double sinceBegan() {
        return level().getGameTime() - began();
    }

    public TollerShow show() {
        return show;
    }

    /** What a blow struck here at {@code now} says to the server. Clients only. */
    public TollerPayloads.Strike strikeSeen(double now) {
        return new TollerPayloads.Strike(getId(), show.began(), (float) show.elapsed(now));
    }

    /** He shoves somebody else off. Clients only. */
    public void shoveSeen() {
        show.shove(tickCount);
    }

    public void notSo() {
        show.notSo(tickCount);
    }

    public void takenBack() {
        show.takeBack();
    }

    /** How much his head follows what he looks at now, 0 to 1. Clients only. */
    public float lookShare(float partialTick) {
        return Mth.lerp(partialTick, lookBefore, look);
    }

    public boolean bringsFog() {
        return entityData.get(DATA_FOG);
    }

    /** He comes out of the ground where he stands, and his fog with him. {@code quick}: from the hood on, three seconds instead of six. */
    void arrive(boolean quick) {
        entityData.set(DATA_FOG, true);
        // No shot of the short one, so nothing to be kept safe from.
        guardsUntil = quick ? 0 : tickCount + TollerClip.CLIMB.ticks() + 2 * TollClock.BEAT;
        begin(quick ? TollerClip.RISE : TollerClip.CLIMB, false);
    }

    /** Arrives and marches on {@code to}, until one side has won. */
    public void play(VillageManager to, TollerRaid raid) {
        village = to;
        this.raid = raid;
        arrive(false);
    }

    /** Nobody near is hurt while he climbs out: some of them see it through a camera and cannot help themselves. */
    public static boolean isArrivingNear(Player player) {
        return !player.level().getEntitiesOfClass(Toller.class, player.getBoundingBox().inflate(ARRIVAL_SEEN),
                one -> one.tickCount < one.guardsUntil && (one.clip() == TollerClip.CLIMB || one.clip() == TollerClip.IDLE)).isEmpty();
    }

    /** The toll whose turn it is; false while he is busy. */
    boolean toll() {
        if (clip() != TollerClip.IDLE) return false;
        boolean walks = level() instanceof ServerLevel level && findVillage(level) != null && calling.isSomebodyOnTheWay(village);
        return toll(order.next(walks, random.nextFloat()));
    }

    /** That toll now; false while he is busy. */
    boolean toll(TollerClip kind) {
        if (clip() != TollerClip.IDLE) return false;
        if (cracks() >= TollerMath.CLANGS) entityData.set(DATA_CRACKS, 0);
        lockedOut.clear();
        rung = false;
        boolean first = !tolled;
        begin(kind, first);
        tolled = true;
        if (raid != null && level() instanceof ServerLevel level) {
            guards.tolled(level, first);
            raid.tolled(level);
        }
        return true;
    }

    /** Whether he tolls by himself, eight beats apart. */
    boolean goesOn() {
        return goesOn;
    }

    void setGoesOn(boolean goesOn) {
        this.goesOn = goesOn;
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_MOVE.equals(key) && level().isClientSide) {
            TollerClip clip = clip();
            long began = began();
            boolean first = isFirstToll();
            // Joined in the middle only when he has just come into sight: beside a slow server this game's clock runs ahead of it.
            com.alex.test.client.TollerLine.in(() -> show.hear(clip, began, first, tickCount <= JUST_SEEN ? sinceBegan() : 0, tickCount));
        }
    }

    /** The game time of the first beat of his march, 0 when he is not marching. */
    public long firstBeat() {
        return entityData.get(DATA_BEAT);
    }

    /** How much of his walk is going ahead (0: treading on the spot). Clients only. */
    public float paceShare(float partialTick) {
        return Mth.lerp(partialTick, paceBefore, pace);
    }

    /** How far he is bent under something low. Clients only. */
    public float duckShare(float partialTick) {
        return Mth.lerp(partialTick, duckBefore, duck);
    }

    /** What is left of a step up or down: he is drawn this much higher than he stands. Clients only. */
    public float climbLeft(float partialTick) {
        return Mth.lerp(partialTick, climbBefore, climb);
    }

    /** What his legs do on this screen: by how he really moves here. */
    private void gait() {
        double dx = getX() - xo, dy = getY() - yo, dz = getZ() - zo, gone = Math.sqrt(dx * dx + dz * dz);
        boolean carried = gone > 1 || Math.abs(dy) > 1.5;
        paceBefore = pace;
        if (!carried) pace += ((float) Mth.clamp(gone / PACE, 0, 1.2) - pace) * 0.25F;
        duckBefore = duck;
        duck = Mth.approach(duck, show.clip() == TollerClip.WALK && !isRoomAbove(STANDS) ? 1 : 0, 0.1F);
        climbBefore = climb;
        climb = carried ? 0 : Mth.clamp(Math.abs(climb - (float) dy) < 0.01F ? 0 : climb - (float) dy, -1.2F, 1.2F) * 0.8F;
    }

    private float looksAtSomebody() {
        return switch (show.clip()) {
            case IDLE -> 1;
            case WALK -> 0.5F;
            case BEATEN -> {
                double time = show.clipTime(tickCount);
                yield time >= TollerClip.LAST_LOOK && time < TollerClip.LAST_LOOK_ENDS ? 1 : 0;
            }
            default -> 0;
        };
    }

    @Override
    public void tick() {
        super.tick();
        setYBodyRot(getYRot());
        if (level().isClientSide) {
            show.tick(tickCount);
            lookBefore = look;
            look = Mth.approach(look, looksAtSomebody(), 0.125F);
            gait();
            bell.hangAt(bellAt(show.drawn(tickCount), show.drawnTime(tickCount)));
            com.alex.test.client.TollerSight.tick(this);
        } else {
            serverTick((ServerLevel) level());
        }
    }

    private void serverTick(ServerLevel level) {
        double since = sinceBegan();
        TollerClip clip = clip();
        switch (clip) {
            case IDLE -> {
                if (march != null) stand(level, since);
                else if (raid != null && !raid.isOver()) {
                    if (since >= TollClock.BEAT && !marchOn(level, village)) giveUp(level);
                }
                else if (goesOn && since >= REST) toll();
            }
            case WALK -> walk(level);
            case SINK -> {
                if (since >= clip.ticks()) {
                    if (leaves) discard();
                    else comeUp(level);
                }
            }
            case TOLL, WAVE -> {
                boolean first = isFirstToll();
                if (!rung && since >= TollClock.elapsedAt(TollClock.RINGS, first) + TollClock.WORD_LEAVES) {
                    rung = true;
                    if (clip == TollerClip.WAVE) waves.start(level);
                    else if (findVillage(level) != null) guards.called(calling.ring(level, village));
                }
                if (since >= TollClock.elapsedAt(TollClock.LENGTH, first)) next(level);
            }
            case BEATEN -> {
                if (since >= clip.ticks()) discard();
            }
            case STRIKE, BOLT -> blow(level, since, clip);
            case WON -> {
                if (since >= clip.ticks()) leave();
            }
            default -> {
                if (since >= clip.ticks()) next(level);
            }
        }
        waves.tick(level);
        guards.tick();
        if (raid != null) raid.tick(level, this);
        clip = clip();
        double time = clip.isToll() ? TollClock.clipTime(sinceBegan(), isFirstToll()) : sinceBegan() % (clip.ticks() + 1);
        bell.hangAt(bellAt(clip.id(), time));
        if (tickCount % MEASURE_EVERY == 1) TollerDelays.measure(this);
        Player near = level.getNearestPlayer(this, clip == TollerClip.WALK ? 10 : 24);
        if (near != null && (clip == TollerClip.IDLE || clip == TollerClip.WALK)) getLookControl().setLookAt(near, 6, 30);
        if (clip == TollerClip.BEATEN && level.getEntity(striker) instanceof LivingEntity one) {
            getLookControl().setLookAt(one, 12, 40);
            // Reeling he comes round to them, and goes down facing them.
            if (sinceBegan() >= 4 && sinceBegan() < TURNED_BY) {
                float yaw = (float) (Mth.atan2(one.getZ() - getZ(), one.getX() - getX()) * Mth.RAD_TO_DEG) - 90;
                setYRot(Mth.approachDegrees(getYRot(), yaw, 7));
            }
        }
    }

    // -------------------------------------------------------------------------
    // His march to the bell (server)
    // -------------------------------------------------------------------------

    /** Sets him off to the bell of {@code village}, eight beats of walking and four of tolling. False: nothing to walk to. */
    boolean marchOn(ServerLevel level, VillageManager village) {
        TollerWalk to = new TollerWalk(this, village);
        if (to.goal(level) == null) return false;
        halt();
        goesOn = false;
        this.village = village;
        if (raid != null) to.setStep(raid.step());
        way = to;
        march = new TollerPace(level.getGameTime() + 1);
        entityData.set(DATA_BEAT, march.start());
        return true;
    }

    /** Whose people hear him: the village he marches on, else the one he stands in or near. */
    @Nullable
    private VillageManager findVillage(ServerLevel level) {
        if (march == null || village == null) village = VillageManagerRegistry.get(level.getServer()).findNearestVillage(level, blockPosition(), HEARD);
        return village;
    }

    /** For the test command: calls that one, or without a name whom he would call anyway. */
    List<NpcEntity> callNow(ServerLevel level, @Nullable String name) {
        if (findVillage(level) == null) return List.of();
        if (name == null) return calling.ring(level, village);
        NpcEntity one = calling.callByName(level, village, name);
        return one == null ? List.of() : List.of(one);
    }

    /** He marches no more. */
    void halt() {
        if (way != null) way.stop();
        midWalk = false;
        way = null;
        march = null;
        entityData.set(DATA_BEAT, 0L);
        if (clip() == TollerClip.WALK) begin(TollerClip.IDLE, false);
    }

    boolean isMarching() {
        return march != null;
    }

    boolean isAtBell() {
        return way != null && way.isThere();
    }

    String tellWay(ServerLevel level) {
        return way == null ? "he is not walking" : way.tell(level);
    }

    /** A move is over. On a beat the next one starts at once, else (after a CLANG) he waits for the beat. */
    private void next(ServerLevel level) {
        begin(TollerClip.IDLE, false);
        if (march != null) stand(level, 0);
    }

    private void stand(ServerLevel level, double since) {
        if (!march.isBeat(level.getGameTime())) return;
        way.goal(level);
        if (hasWon()) {
            win(level);
            return;
        }
        if (!way.isThere()) {
            if (!midWalk) march.setOff();
            midWalk = false;
            begin(TollerClip.WALK, false);
        } else if (since >= REST) toll();
    }

    private void walk(ServerLevel level) {
        if (march == null) {
            begin(TollerClip.IDLE, false);
            return;
        }
        BlockPos to = way.goal(level);
        boolean there = way.isThere();
        if (raid != null) raid.walked(gone());
        if (sinceBegan() > 0 && march.isBeat(level.getGameTime())) {
            if (hasWon()) {
                win(level);
                return;
            }
            TollerPace.Next next = to == null ? TollerPace.Next.STAND : march.beat(there, isRoomAbove(TOLLS));
            if (next != TollerPace.Next.WALK) {
                way.rest();
                if (next == TollerPace.Next.STAND) begin(TollerClip.IDLE, false);
                else {
                    begin(TollerClip.IDLE, false);
                    toll();
                }
                return;
            }
            if (raid != null && !raid.isOver() && march.mayStrike() && beginBlow(level)) {
                march.struck();
                midWalk = true;
                way.rest();
                return;
            }
        }
        // The last steps to the beat he treads on the spot.
        if (to == null || there) {
            way.rest();
            return;
        }
        way.on(level);
        switch (march.walked(getX(), getY(), getZ(), Math.sqrt(blockPosition().distSqr(to)))) {
            case OTHER_WAY -> way.otherWay();
            case NOWHERE -> {
                if (!march.isBeat(level.getGameTime())) return;
                way.stop();
                begin(TollerClip.SINK, false);
            }
            default -> {}
        }
    }

    /** Blocks he got on since the last tick, on the level, the way he faces: pushed or pulled back is not walking. */
    private double gone() {
        double dx = getX() - xo, dz = getZ() - zo, gone = Math.sqrt(dx * dx + dz * dz);
        Vec3 ahead = Vec3.directionFromRotation(0, getYRot());
        return gone > 1 || dx * ahead.x + dz * ahead.z <= 0 ? 0 : gone;
    }

    private boolean hasWon() {
        return raid != null && !raid.isOver() && (raid.isHalfway() || way != null && way.isThere());
    }

    /** One toll nobody can stop, then he goes. */
    private void win(ServerLevel level) {
        halt();
        begin(TollerClip.WON, false);
        raid.won(level);
    }

    /** His last toll has rung: whoever is in his hold goes down on their knees until the ground has him. */
    public boolean hasThemKneel() {
        return clip() == TollerClip.WON && sinceBegan() >= TollerClip.WON_RINGS;
    }

    public void giveUp(ServerLevel level) {
        raid.givenUp(level);
        leave();
    }

    /** Into the ground, for good. */
    public void leave() {
        halt();
        leaves = true;
        begin(TollerClip.SINK, false);
    }

    @Nullable
    public TollerRaid raid() {
        return raid;
    }

    /** All of him is under the ground: up again nearer the bell, or here when there is nowhere better. */
    private void comeUp(ServerLevel level) {
        if (risesFrom < 0) {
            risesFrom = level.getGameTime();
            risesAt = way == null ? null : way.nearer(level);
        }
        BlockPos spot = risesAt;
        if (spot != null && !level.isPositionEntityTicking(spot)) {
            // Land that sleeps: he would stand there like a statue. It is woken first, and he waits under the ground.
            if (level.getGameTime() - risesFrom < LAND_WAKES) {
                TollerRaid.keepAwake(level, new ChunkPos(spot));
                return;
            }
            spot = null;
        }
        risesFrom = -1;
        risesAt = null;
        if (spot != null) {
            BlockPos to = way.goal(level);
            if (raid != null && to != null) raid.walked(Math.max(0, Math.sqrt(blockPosition().distSqr(to)) - Math.sqrt(spot.distSqr(to))));
            float yaw = to == null ? getYRot() : (float) (Mth.atan2(to.getZ() - spot.getZ(), to.getX() - spot.getX()) * Mth.RAD_TO_DEG) - 90;
            moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, yaw, 0);
            setYHeadRot(yaw);
            setDeltaMovement(Vec3.ZERO);
        }
        if (march != null) march.forget();
        begin(TollerClip.RISE, false);
    }

    /** Whether nothing hangs lower than that over him and the step ahead of him. */
    private boolean isRoomAbove(double height) {
        Vec3 ahead = Vec3.directionFromRotation(0, getYRot()).scale(0.7);
        AABB over = new AABB(getX() - 0.3, getY() + 2.01, getZ() - 0.3, getX() + 0.3, getY() + height, getZ() + 0.3);
        return level().noBlockCollision(this, over.expandTowards(ahead.x, 0, ahead.z));
    }

    // -------------------------------------------------------------------------
    // He hits back (server)
    // -------------------------------------------------------------------------

    private static ResourceKey<DamageType> hurt(String name) {
        return ResourceKey.create(Registries.DAMAGE_TYPE, ResourceLocation.fromNamespaceAndPath("towntopia", name));
    }

    /** Somebody he may hit: a player who is in this with their life, or a villager he may hurt. */
    static boolean canBeMeant(LivingEntity one) {
        return one instanceof NpcEntity npc ? mayHurt(npc) : one instanceof ServerPlayer player && player.isAlive() && !player.isCreative() && !player.isSpectator();
    }

    /** Everybody a blow of his can meet: the players, and the defenders who stand round him. */
    List<LivingEntity> foes(ServerLevel level) {
        List<LivingEntity> foes = new ArrayList<>(level.players());
        foes.addAll(guards.all());
        foes.removeIf(one -> !canBeMeant(one) || one instanceof NpcEntity npc && guards.isHolding(npc));
        return foes;
    }

    /** Whom his Waves can hurt: players, villagers and golems; not a called one, nor who holds it. */
    boolean isCaughtByWaves(LivingEntity one) {
        return one instanceof AbstractGolem ? one.isAlive() : canBeMeant(one) && !(one instanceof NpcEntity npc && guards.isHolding(npc));
    }

    /** The defenders round him. */
    public TollerGuards guards() {
        return guards;
    }

    /** Whether the blow he is at now is meant for that one. */
    public boolean means(LivingEntity one) {
        return one.getUUID().equals(meant);
    }

    /** One blow now at whoever is due; false: nobody he can reach. */
    boolean beginBlow(ServerLevel level) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return false;
        List<TollerBlows.Mark<UUID>> marks = new ArrayList<>();
        for (LivingEntity foe : foes(level)) {
            if (foe.distanceToSqr(this) < 30 * 30 && hasLineOfSight(foe)) {
                marks.add(new TollerBlows.Mark<>(foe.getUUID(), farFrom(foe), foe.getUUID().equals(striker)));
            }
        }
        UUID one = blows.pick(marks);
        if (one == null || !(level.getEntity(one) instanceof LivingEntity foe)) return false;
        meant = one;
        late.clear();
        aimedAt = foe.getEyePosition();
        boolean near = farFrom(foe) <= TollerBlows.STAFF_WITHIN && Math.abs(foe.getY() - getY()) < 2.5;
        begin(near ? TollerClip.STRIKE : TollerClip.BOLT, false);
        return true;
    }

    /** From his middle to the near side of somebody, on the level. */
    private double farFrom(Entity one) {
        double dx = one.getX() - getX(), dz = one.getZ() - getZ();
        return Math.max(0, Math.sqrt(dx * dx + dz * dz) - one.getBbWidth() / 2);
    }

    private void blow(ServerLevel level, double since, TollerClip clip) {
        if (level.getEntity(meant) instanceof LivingEntity one && canBeMeant(one) && since < (clip == TollerClip.BOLT ? TollerBlows.BOLT_AIMED : TollerBlows.AIMED)) {
            aimedAt = one.position().add(0, one.getBbHeight() * 0.6, 0);
            float yaw = (float) (Mth.atan2(aimedAt.z - getZ(), aimedAt.x - getX()) * Mth.RAD_TO_DEG) - 90;
            setYRot(Mth.approachDegrees(getYRot(), yaw, 14));
        }
        if (clip == TollerClip.BOLT) {
            if (since == TollerBlows.FALLS) TollerBolt.fly(level, this, bellAt(clip.id(), since), aimedAt);
        } else {
            for (LivingEntity foe : foes(level)) {
                // Asked once a blow: were it to change in between, his moment could be skipped.
                if (since == TollerBlows.FALLS + late.computeIfAbsent(foe.getUUID(), id -> TollerBlows.judgedAfter(delayOf(foe))) && staffMeets(foe)) {
                    Vec3 away = foe.position().subtract(position()).multiply(1, 0, 1);
                    hits(foe, TollerBlows.STAFF_HURTS, STAFF, this,
                            away.lengthSqr() < 1.0e-4 ? Vec3.directionFromRotation(0, getYRot()) : away.normalize(), TollerBlows.STAFF_PUSH, TollerBlows.STAFF_LIFT);
                }
            }
        }
        if (since >= clip.ticks()) {
            meant = null;
            next(level);
        }
    }

    /** Milliseconds a player's line is slow; a villager has none. */
    static double delayOf(LivingEntity one) {
        return one instanceof ServerPlayer player ? TollerDelays.of(player) : 0;
    }

    private boolean staffMeets(LivingEntity one) {
        if (one.getY() > getY() + 2.4 || one.getY() + one.getBbHeight() < getY() - 0.6) return false;
        double side = Mth.atan2(one.getZ() - getZ(), one.getX() - getX()) * Mth.RAD_TO_DEG - 90 - getYRot();
        return TollerBlows.staffMeets(farFrom(one), side) && hasLineOfSight(one);
    }

    /** Somebody of the village he may hurt: never a child, the Mayor, a traveller, a captive, one he has called or one on the ground. */
    static boolean mayHurt(NpcEntity npc) {
        return npc.isAlive() && npc.getProfession() != Profession.CHILD && !(npc instanceof MayorEntity) && !(npc instanceof AbstractTravelerEntity)
                && !RaidKidnap.isCaptive(npc) && npc.called() == NpcEntity.NOT_CALLED && npc.knockedDown() == null && !npc.isPreviewingAnimation();
    }

    /** Nobody of the village dies of it ({@code KnockedDown}). */
    public static boolean isBlowOfHis(DamageSource source) {
        return source.getEntity() instanceof Toller;
    }

    /** Hurts and throws them back; a shield held against it stops both. */
    void hits(LivingEntity one, float hurts, ResourceKey<DamageType> how, Entity with, Vec3 way, double push, double lift) {
        if (level().getDifficulty() == Difficulty.PEACEFUL) return;
        DamageSource source = new DamageSource(level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(how), with, this);
        if (one instanceof NpcEntity npc && !mayHurt(npc)) return;
        if (one instanceof AbstractGolem golem) {
            // Hurt, never thrown and never broken by it, and he is not theirs to fight either.
            float hurt = Math.min(villageHurts(hurts), golem.getHealth() - 1);
            Vec3 stood = golem.getDeltaMovement();
            if (hurt > 0) golem.hurt(source, hurt);
            golem.setLastHurtByMob(null);
            golem.setDeltaMovement(stood);
            return;
        }
        // Before the blow: Minecraft gives a push of its own with it, over an edge too.
        if (one instanceof NpcEntity npc) KnockedDown.thrownByToller(npc);
        boolean met = one.hurt(source, one instanceof NpcEntity ? villageHurts(hurts) : TollerBlows.hurts(hurts, level().getDifficulty().getId()));
        // He is not theirs to fight with swords and arrows: a defender does not turn on him for it, nor for a blow on its shield.
        if (one instanceof NpcEntity npc && npc.getProfession().isDefender()) npc.setLastHurtByMob(null);
        if (!met || one instanceof NpcEntity npc && (npc.knockedDown() != null || npc.getHealth() <= 1)) return;
        throwsBack(one, new Vec3(way.x * push, lift, way.z * push));
    }

    /** One heart at most, whatever the difficulty. */
    private float villageHurts(float hurts) {
        return Math.min(TollerGuards.HURTS, TollerBlows.hurts(hurts, level().getDifficulty().getId()));
    }

    private static void throwsBack(LivingEntity one, Vec3 how) {
        // Nobody of the village dies of the landing either.
        if (one instanceof NpcEntity npc) {
            KnockedDown.thrownByToller(npc);
            // Never into lava, water or over an edge: hit, but not off its feet.
            Vec3 way = how.multiply(1, 0, 1);
            if (npc.level() instanceof ServerLevel level && way.lengthSqr() > 1.0e-4 && !ClericActivity.hasFloor(level, npc, npc.position().add(way.normalize().scale(FLIES)))) how = new Vec3(0, how.y, 0);
        }
        one.setDeltaMovement(how);
        one.hurtMarked = true;
    }

    // -------------------------------------------------------------------------
    // Blows
    // -------------------------------------------------------------------------

    /** A player says they struck the bell: {@code claimed} ticks into the toll that began at {@code tollBegan}. */
    public void struckBy(ServerPlayer player, long tollBegan, double claimed) {
        if (isRemoved() || !player.isAlive() || player.isSpectator() || player.level() != level() || distanceToSqr(player) > BLOW_FAR * BLOW_FAR) return;
        strike(player, clip().isToll() && tollBegan == began(), claimed, true);
    }

    /** The middle of the bell now. Servers only: a screen shows it elsewhere. */
    public Vec3 bellPlace() {
        return bell.position().add(0, TollerMath.BELL_HEIGHT / 2, 0);
    }

    /** A defender's try at the bell; not {@code isTrue}: it comes too late, and he shoves them off. */
    public void struckBy(NpcEntity npc, boolean isTrue) {
        if (isRemoved() || !clip().isToll()) return;
        if (isTrue && !rung) {
            striker = npc.getUUID();
            clang(false);
            return;
        }
        knock(-1);
        if (distanceToSqr(npc) < BLOW_FAR * BLOW_FAR / 4) {
            shove(npc);
            say(TollerPayloads.Act.SHOVE, -1);
        }
    }

    /** An arrow or somebody else's attack on the bell; true when it counted. */
    boolean bellHurt(DamageSource source) {
        return source.getEntity() instanceof ServerPlayer player && !player.isSpectator()
                && strike(player, clip().isToll(), Double.NaN, false);
    }

    /** {@code told}: the player's own game has shown what comes of it already. */
    private boolean strike(ServerPlayer player, boolean ofThisToll, double claimed, boolean told) {
        int teller = told ? player.getId() : -1;
        if (!ofThisToll) {
            if (!clip().isStruck() && !clip().isInGround()) knock(teller);
            return false;
        }
        boolean first = isFirstToll();
        double delay = TollerDelays.of(player), workedOut = TollClock.shownThere(sinceBegan() + 0.5, delay);
        double moment = TollClock.settle(claimed, workedOut, TollClock.shownThere(reallySinceBegan(), delay));
        if (told && !reaches(player, TollClock.clipTime(moment, first))) {
            takesBack(player, claimed, first);
            return false;
        }
        if (lockedOut.contains(player.getUUID())) {
            knock(teller);
            return false;
        }
        TollClock.Verdict verdict = rung ? TollClock.Verdict.LATE : TollClock.judge(moment, first);
        TollerScore.add(player, new TollerScore.Blow(verdict, TollClock.missedBy(moment, first), delay, moment - workedOut));
        switch (verdict) {
            case EARLY -> {
                lockedOut.add(player.getUUID());
                // An archer out of his reach is not pushed, but has spoilt the toll for themselves just the same.
                if (distanceToSqr(player) > BLOW_FAR * BLOW_FAR) knock(teller);
                else {
                    shove(player);
                    say(TollerPayloads.Act.SHOVE, teller);
                    if (told && TollClock.judge(claimed, first) != TollClock.Verdict.EARLY)
                        PacketDistributor.sendToPlayer(player, new TollerPayloads.Act(getId(), TollerPayloads.Act.NOT_SO, -1));
                }
            }
            case LATE -> {
                knock(teller);
                if (told) takesBack(player, claimed, first);
            }
            default -> {
                striker = player.getUUID();
                clang(verdict == TollClock.Verdict.PERFECT);
            }
        }
        return true;
    }

    /** Their screen shows a CLANG that was none: it has to go on with the toll, or they would neither hear it ring nor see what comes of it. */
    private void takesBack(ServerPlayer player, double claimed, boolean first) {
        TollClock.Verdict shown = TollClock.judge(claimed, first);
        if (shown == TollClock.Verdict.IN || shown == TollClock.Verdict.PERFECT)
            PacketDistributor.sendToPlayer(player, new TollerPayloads.Act(getId(), TollerPayloads.Act.TAKEN_BACK, -1));
    }

    private boolean reaches(ServerPlayer player, double clipTime) {
        Vec3 middle = bellAt(TollerClip.TOLL.id(), clipTime), eye = player.getEyePosition();
        return TollerMath.distance(eye.x, eye.y, eye.z, middle.x, middle.y, middle.z, TollerMath.BELL_WIDTH, TollerMath.BELL_HEIGHT)
                <= player.entityInteractionRange() + TollerMath.REACH_SPARE;
    }

    private void clang(boolean perfect) {
        entityData.set(DATA_CRACKS, Math.min(TollerMath.CLANGS, cracks() + 1));
        if (level() instanceof ServerLevel level && findVillage(level) != null) calling.wakeAll(village);
        if (raid != null && !raid.isOver() && cracks() >= TollerMath.CLANGS && level() instanceof ServerLevel level) {
            halt();
            begin(TollerClip.BEATEN, false);
            raid.beaten(level);
        } else begin(perfect ? TollerClip.CLANG_PERFECT : TollerClip.CLANG, false);
    }

    private void shove(LivingEntity player) {
        Vec3 away = player.position().subtract(position()).multiply(1, 0, 1);
        away = away.lengthSqr() < 1.0e-4 ? Vec3.directionFromRotation(0, getYRot()) : away.normalize();
        throwsBack(player, new Vec3(away.x * TollerMath.SHOVE_PUSH, TollerMath.SHOVE_LIFT, away.z * TollerMath.SHOVE_PUSH));
    }

    /** A dull blow on the bell, heard once a tick at most, however many blows come in. */
    private void knock(int teller) {
        if (knockedAt == tickCount) return;
        knockedAt = tickCount;
        say(TollerPayloads.Act.KNOCK, teller);
    }

    private void say(int act, int teller) {
        PacketDistributor.sendToPlayersTrackingEntity(this, new TollerPayloads.Act(getId(), act, teller));
    }

    /** A blow on him, not the bell: he flinches, that is all. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
        if (level().isClientSide || isRemoved() || source.getEntity() == null || invulnerableTime > 0) return false;
        invulnerableTime = FLINCH;
        level().broadcastDamageEvent(this, source);
        return true;
    }

    // -------------------------------------------------------------------------
    // What he is not
    // -------------------------------------------------------------------------

    // -------------------------------------------------------------------------
    // Saved with his raid, in the village's own data: one place only, so there are never two of him
    // -------------------------------------------------------------------------

    /** All he has to know to go on in the middle of a move. Times are counted from now: the world stands still while he is away. */
    public CompoundTag saveForRaid() {
        long now = level().getGameTime();
        CompoundTag tag = new CompoundTag();
        tag.putUUID("id", getUUID());
        tag.putDouble("x", getX());
        tag.putDouble("y", getY());
        tag.putDouble("z", getZ());
        tag.putFloat("yaw", getYRot());
        tag.putString("clip", clip().name());
        tag.putBoolean("first", isFirstToll());
        tag.putLong("into", now - began());
        tag.putInt("cracks", cracks());
        tag.putInt("guardsFor", Math.max(0, guardsUntil - tickCount));
        tag.putBoolean("tolled", tolled);
        tag.putBoolean("rung", rung);
        tag.putBoolean("leaves", leaves);
        ListTag out = new ListTag();
        for (UUID id : lockedOut) out.add(NbtUtils.createUUID(id));
        tag.put("lockedOut", out);
        if (march != null) {
            tag.putLong("marched", now - march.start());
            tag.putIntArray("pace", march.state());
            tag.putBoolean("midWalk", midWalk);
        }
        if (striker != null) tag.putUUID("striker", striker);
        if (meant != null) tag.putUUID("meant", meant);
        tag.putDouble("aimX", aimedAt.x);
        tag.putDouble("aimY", aimedAt.y);
        tag.putDouble("aimZ", aimedAt.z);
        if (blows.last() instanceof UUID last) {
            tag.putUUID("struckAt", last);
            tag.putInt("struckRunning", blows.running());
        }
        if (order.last() != null) {
            tag.putString("lastToll", order.last().name());
            tag.putInt("alike", order.alike());
        }
        tag.put("guards", guards.save());
        return tag;
    }

    /** One just made, not in the world yet, becomes the one that was saved. */
    public void goOn(VillageManager village, TollerRaid raid, CompoundTag tag) {
        long now = level().getGameTime(), into = Math.max(0, tag.getLong("into"));
        this.village = village;
        this.raid = raid;
        setUUID(tag.getUUID("id"));
        moveTo(tag.getDouble("x"), tag.getDouble("y"), tag.getDouble("z"), tag.getFloat("yaw"), 0);
        setYHeadRot(getYRot());
        setYBodyRot(getYRot());
        entityData.set(DATA_FOG, true);
        entityData.set(DATA_CRACKS, tag.getInt("cracks"));
        begin(clipNamed(tag.getString("clip")), tag.getBoolean("first"));
        entityData.set(DATA_MOVE, now - into << 7 | entityData.get(DATA_MOVE) & 127);
        begunAt = System.nanoTime() - into * 50_000_000L;
        guardsUntil = tag.getInt("guardsFor");
        tolled = tag.getBoolean("tolled");
        rung = tag.getBoolean("rung");
        leaves = tag.getBoolean("leaves");
        for (Tag id : tag.getList("lockedOut", Tag.TAG_INT_ARRAY)) lockedOut.add(NbtUtils.loadUUID(id));
        if (tag.contains("marched")) {
            way = new TollerWalk(this, village);
            way.setStep(raid.step());
            march = new TollerPace(now - tag.getLong("marched"));
            int[] pace = tag.getIntArray("pace");
            if (pace.length == 2) march.goOn(pace[0], pace[1]);
            midWalk = tag.getBoolean("midWalk");
            entityData.set(DATA_BEAT, march.start());
        }
        striker = tag.hasUUID("striker") ? tag.getUUID("striker") : null;
        meant = tag.hasUUID("meant") ? tag.getUUID("meant") : null;
        aimedAt = new Vec3(tag.getDouble("aimX"), tag.getDouble("aimY"), tag.getDouble("aimZ"));
        if (tag.hasUUID("struckAt")) blows.goOn(tag.getUUID("struckAt"), tag.getInt("struckRunning"));
        if (tag.contains("lastToll")) order.goOn(clipNamed(tag.getString("lastToll")), tag.getInt("alike"));
        guards.goOn(tag.getCompound("guards"));
    }

    private static TollerClip clipNamed(String name) {
        for (TollerClip clip : TollerClip.values()) if (clip.name().equals(name)) return clip;
        return TollerClip.IDLE;
    }

    /** Never with the land he stands on: his raid keeps him ({@link #saveForRaid}), and without one he is only for looking at. */
    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    /** Minecraft only hides what is not saved when its chunk goes, and he would stand there again later: so he goes with it. */
    @Override
    public void onRemovedFromLevel() {
        super.onRemovedFromLevel();
        if (raid != null) raid.close(this, getRemovalReason() == null || !getRemovalReason().shouldDestroy());
        // Not at once: the chunk's list of creatures is being gone through right now.
        if (!isRemoved() && level() instanceof ServerLevel level) level.getServer().tell(new TickTask(level.getServer().getTickCount(), this::discard));
    }

    @Override
    public boolean removeWhenFarAway(double distance) {
        return false;
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    protected void doPush(Entity entity) {}

    @Override
    public boolean canBeLeashed() {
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

    /** His raid is in this world: no command takes him to another. */
    @Override
    public boolean canChangeDimensions(Level from, Level to) {
        return false;
    }

    @Nullable
    @Override
    public Entity changeDimension(DimensionTransition transition) {
        return transition.newLevel() == level() ? super.changeDimension(transition) : null;
    }

    @Override
    public boolean teleportTo(ServerLevel to, double x, double y, double z, Set<RelativeMovement> relative, float yaw, float pitch) {
        return to == level() && super.teleportTo(to, x, y, z, relative, yaw, pitch);
    }

    @Override
    public boolean causeFallDamage(float distance, float multiplier, DamageSource source) {
        return false;
    }

    @Override
    public SoundSource getSoundSource() {
        return SoundSource.HOSTILE;
    }

    /** He never hops: he steps up, slowly ({@link #climbLeft}). */
    @Override
    public void jumpFromGround() {}

    /** His feet stay where they are: the body never turns after the head. */
    @Override
    protected BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override
            public void clientTick() {
                yBodyRot = getYRot();
                yHeadRot = Mth.rotateIfNecessary(yHeadRot, yBodyRot, getMaxHeadYRot());
            }
        };
    }

    @Override
    public int getMaxHeadYRot() {
        return 55;
    }

    /** The staff and the bell stand out of his box. */
    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(1.6, 1.0, 1.6);
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new TollerAnimator(this));
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animatableCache;
    }
}
