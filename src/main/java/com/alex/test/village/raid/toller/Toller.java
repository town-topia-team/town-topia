package com.alex.test.village.raid.toller;

import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.RelativeMovement;
import com.alex.test.village.villagers.cleric.behavior.ClericActivity;
import com.alex.test.village.villagers.cleric.behavior.KnockedDown;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.entity.visitor.AbstractTravelerEntity;
import com.alex.test.mixin.ChunkMapAccessor;
import com.alex.test.mixin.TrackedEntityAccessor;
import com.alex.test.network.TollerPayloads;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.raid.RaidKidnap;
import com.alex.test.village.raid.TollerRaid;
import com.alex.test.village.villagers.mage.behavior.MageSpells;
import com.alex.test.village.raid.TollerWalk;
import com.alex.test.village.walk.OwnNavigation;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.world.level.block.entity.BellBlockEntity;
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
import net.minecraft.tags.TagKey;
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
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;
import net.neoforged.neoforge.network.PacketDistributor;
import software.bernie.geckolib.animatable.GeoEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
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
    /** Where the Falling Bell comes down, or has; empty: he has not thrown it. */
    /** The Chain Catch: the end of the bell's way, seen from his feet (nothing: not thrown yet), and whom it caught (0: nobody). */
    private static final EntityDataAccessor<Vector3f> DATA_THROW = SynchedEntityData.defineId(Toller.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> DATA_CAUGHT = SynchedEntityData.defineId(Toller.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Optional<BlockPos>> DATA_FALL = SynchedEntityData.defineId(Toller.class, EntityDataSerializers.OPTIONAL_BLOCK_POS);
    private static final EntityDataAccessor<Long> DATA_BEAT = SynchedEntityData.defineId(Toller.class, EntityDataSerializers.LONG);
    /** He came with his fog, which stays while he does. */
    /** His Hush is over the village: no sound, and its defenders stand still. */
    private static final EntityDataAccessor<Boolean> DATA_HUSH = SynchedEntityData.defineId(Toller.class, EntityDataSerializers.BOOLEAN);
    /** The players whose ears ring ({@link TollerRinging}), by their number in the world: "next" cannot stop his next toll, "now" the one that is on. */
    private static final EntityDataAccessor<CompoundTag> DATA_EARS = SynchedEntityData.defineId(Toller.class, EntityDataSerializers.COMPOUND_TAG);
    /** Act three: tolls of his that rang. */
    private static final EntityDataAccessor<Integer> DATA_TOLLS = SynchedEntityData.defineId(Toller.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> DATA_FOG = SynchedEntityData.defineId(Toller.class, EntityDataSerializers.BOOLEAN);
    /** How he comes this time, from what he remembers: his fog (0 to 2), and four times how torn his robe is (0 to 3). */
    private static final EntityDataAccessor<Integer> DATA_COMES = SynchedEntityData.defineId(Toller.class, EntityDataSerializers.INT);
    /** Beats he stands between two tolls while he goes on tolling by himself. */
    private static final int REST_BEATS = 8;
    private static final int MEASURE_EVERY = 20;
    private static final int FLINCH = 10;
    /** The hardest blow of a player since he last flinched. */
    private float flinched;
    private int redAt = -20;
    /** Players this near (blocks) when he comes make him tougher. */
    private static final double TOUGH_NEAR = 96;
    /** Beaten, he is on his knee from here on and turns no more. */
    private static final int TURNED_BY = 20;
    /** The nearest village this near hears his toll. */
    private static final int HEARD = 32;
    /** Players this near (blocks) see what is filmed of him, and nobody there is hurt meanwhile. His arrival is seen by everybody in the village, however far off ({@link #isSeenBy}). */
    public static final int ARRIVAL_SEEN = 40;
    /** Nobody strikes the bell by hand from further off, and his staff pushes nobody there (blocks). */
    private static final double BLOW_FAR = 12;
    /** Somebody thrown back comes down within so many blocks. */
    private static final double FLIES = 4.5;
    /** This young (ticks) on a screen he has just come into sight there. */
    private static final int JUST_SEEN = 5;
    /** Blocks a tick his feet are made for ("walk" goes 20.8 pixels in 40 ticks of its clip, "chain_walk" 25.6 in 30). */
    private static final double PACE = 0.0325, PACE_TWO = 0.0533;
    /** Where he lets go of his staff (blocks to his right, ahead; tools/toller TollerBroken.STAFF_X, STAFF_Z). */
    private static final double STAFF_RIGHT = 12.5 / 16, STAFF_AHEAD = 0.5;
    public static final ResourceKey<DamageType> SWEEP = hurt("toller_sweep"), SLAM = hurt("toller_slam"), FALL = hurt("toller_fall"),
            CATCH = hurt("toller_catch"), BURST = hurt("toller_burst");
    public static final ResourceKey<DamageType> STAFF = hurt("toller_staff"), RING = hurt("toller_ring"), WAVE = hurt("toller_wave"), GRAVE = hurt("toller_grave");
    /** Lower than this over his feet he ducks; to raise the bell he needs that much. */
    private static final double STANDS = 3.0, TOLLS = 3.5;

    private final AnimatableInstanceCache animatableCache = GeckoLibUtil.createInstanceCache(this);
    private final TollerBell bell;
    private final TollerBell[] parts;
    /** What this player's screen shows. Clients only. */
    private final TollerShow show = new TollerShow();
    /** The chain as this screen draws it, and when it was last. Clients only. */
    private final TollerChain chain = new TollerChain();
    public int chainAt;
    private float look, lookBefore;
    private float pace, paceBefore, duck, duckBefore, climb, climbBefore;

    // Server only.
    private boolean goesOn;
    private boolean tolled;
    private boolean rung;
    private final Set<UUID> lockedOut = new HashSet<>();
    private final TollerRinging ringing = new TollerRinging();
    private long begunAt = System.nanoTime();
    private int knockedAt;
    /** Until this age nobody near is hurt: the camera shot of his arrival, and a moment to look round after it. */
    private int guardsUntil;
    /** Who sees his arrival from further off, and until when they are kept safe as well. Not saved: a world loaded again shows no film. */
    private final Set<UUID> filmed = new HashSet<>();
    private int filmedUntil;
    /** What their games have been lent of the land round him, until then. */
    @Nullable private FilmLand land;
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
    private static final TollClock.Swing[] SWINGS = TollClock.Swing.values();
    private final TollerOrder order = new TollerOrder();
    /** The toll now came right behind another; the last one was a false swing; he has been under the ground this raid ({@link TollerHarder}). */
    private boolean wasSecond, wasFake, wasUnder;
    private final TollerSilence silence = new TollerSilence();
    private final TollerGuards guards = new TollerGuards(this);
    /** Whom his blow is meant for, and where they were when his aim still followed them. */
    @Nullable private UUID meant;
    /** How many ticks later each one is asked about the staff's blow he is at now: their line. */
    private final Map<UUID, Integer> late = new HashMap<>();
    /** The bell on its chain has come by these on their own screen only after the blow was over here: asked then, from where he stood. */
    private record Owed(UUID who, long due, Vec3 from, float yaw, TollerClip clip) {}
    private final List<Owed> owed = new ArrayList<>();
    /** Whom the blow with the chain has come by already. */
    private final Set<UUID> met = new HashSet<>();
    /** Under the ground: since when (game time, -1: he is not), and where he comes up. */
    private long risesFrom = -1;
    @Nullable private BlockPos risesAt;
    /** He goes down to come up behind somebody. */
    private boolean under;
    /** The Chain Catch: whom it has, the way they are hauled, and since when (server); on a screen, since when that was heard. */
    @Nullable private LivingEntity hauled;
    private List<double[]> haulWay = List.of();
    private long hauledFrom;
    private int caughtSeen;
    /** The land there is waited for so long. */
    private static final int LAND_WAKES = 100;
    private Vec3 aimedAt = Vec3.ZERO;
    /** He stopped in the middle of his walk for a blow. */
    private boolean midWalk;
    /** The blow with the chain he did last (null: none yet). */
    @Nullable private TollerClip lastChain;
    /** When the last CLANG was (game time; 0: none yet), and whether it was a perfect one: what a blow on him himself does follows from it. */
    private long clangAt;
    /** His health when that CLANG was struck. */
    private float clangHealth;
    private boolean clangPerfect;
    /** Act two: where he left his staff, which way it stands, and whether he tore the bell off himself; and the staff while its land is awake. */
    @Nullable private Vec3 staffAt;
    private float staffYaw;
    private boolean staffOwn;
    @Nullable private TollerStaff staff;
    /** Act two is over (or the bell he tolled is gone): he goes down where he is and comes up at the village's bell. */
    private boolean toBell;
    @Nullable private TollerWalk.Stand stand;
    /** Act three: the village's bell he tolls (null: there is none) and which way it is from him. */
    @Nullable private BlockPos theirBell;
    private float bellYaw;
    /** The village's bell has rung for him while he went down on his knees: his own bursts as soon as he is down. */
    private boolean answered;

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
        Vec3 own = position().add(at[0], at[1], at[2]), spot = fallsAt();
        TollerClip now = seenHere();
        if (now == TollerClip.CHAIN_CATCH && clip.equals(now.id())) return flung(time, own);
        if (spot == null || !clip.equals(now.id())) return own;
        double[] to = TollerFall.place(now, time, new double[] {own.x, own.y, own.z}, new double[] {spot.x, spot.y, spot.z});
        return new Vec3(to[0], to[1], to[2]);
    }

    /** The move this side shows: on a screen a CLANG of its own comes before the server's word for it. */
    private TollerClip seenHere() {
        return level().isClientSide ? show.clip() : clip();
    }

    /** The bell on its way out to somebody and back with them. */
    private Vec3 flung(double time, Vec3 own) {
        Vector3f to = entityData.get(DATA_THROW);
        if (to.lengthSquared() < 0.01F) return own;
        Vec3 at = own.lerp(position().add(to.x, to.y, to.z), TollerCatch.out(time, to.length()));
        if (entityData.get(DATA_CAUGHT) == 0 || !(level().getEntity(entityData.get(DATA_CAUGHT)) instanceof LivingEntity one)) return at;
        Vec3 there = one.getPosition((float) Mth.frac(time)).add(0, one.getBbHeight() * 0.55, 0);
        return at.lerp(there, TollerCatch.holds(time, tickCount - caughtSeen + Mth.frac(time)));
    }

    /** How far a throw takes his bell from where his own move alone has it; null: not at all. */
    @Nullable
    public Vec3 bellOff(double time) {
        TollerClip now = seenHere();
        if (now == TollerClip.CHAIN_CATCH ? time <= TollerCatch.THROWN || time >= TollerCatch.BACK : fallsAt() == null || TollerFall.share(now, time) <= 0) return null;
        double[] at = TollerMath.bell(now.id(), time, yBodyRot);
        return bellAt(now.id(), time).subtract(position().add(at[0], at[1], at[2]));
    }

    /** Where the Falling Bell comes down: the top of the ground there; null: he has not thrown it. */
    @Nullable
    public Vec3 fallsAt() {
        BlockPos spot = entityData.get(DATA_FALL).orElse(null);
        if (spot == null) return null;
        double top = new TollerGround(level()).floor(spot.getX() + 0.5, spot.getZ() + 0.5, spot.getY(), 1);
        return new Vec3(spot.getX() + 0.5, Double.isNaN(top) ? spot.getY() : top, spot.getZ() + 0.5);
    }

    /** Wrong notes so far, both acts together: his bell looks like it. */
    public int cracks() {
        return Mth.clamp(entityData.get(DATA_CRACKS), 0, 2 * TollerMath.CLANGS);
    }

    /** Wrong notes in the act he is in: four of them end it. */
    public int notes() {
        return Math.max(0, act().isChained() ? cracks() - TollerMath.CLANGS : Math.min(TollerMath.CLANGS, cracks()));
    }

    /** Act three: tolls of his that rang. Ten, and the village is his. */
    public int tolls() {
        return entityData.get(DATA_TOLLS);
    }

    public TollerChain chain() {
        return chain;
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
        builder.define(DATA_FALL, Optional.empty());
        builder.define(DATA_THROW, new Vector3f());
        builder.define(DATA_CAUGHT, 0);
        builder.define(DATA_FOG, false);
        builder.define(DATA_COMES, 0);
        builder.define(DATA_HUSH, false);
        builder.define(DATA_TOLLS, 0);
        builder.define(DATA_EARS, new CompoundTag());
    }

    public TollerClip clip() {
        return TollerClip.byIndex((int) (entityData.get(DATA_MOVE) & 63));
    }

    /** The act he is in: that of his move. */
    public TollerAct act() {
        return clip().act();
    }

    private TollClock.Swing swing() {
        return SWINGS[(int) (entityData.get(DATA_MOVE) >> 6 & 3) % SWINGS.length];
    }

    private long began() {
        return entityData.get(DATA_MOVE) >> 8;
    }

    /** That move, as he does it in the act he is in. */
    private void begin(TollerClip clip, boolean first) {
        begin(clip, TollClock.Swing.of(first));
    }

    private void begin(TollerClip clip, TollClock.Swing swing) {
        change(clip.as(act()), swing);
    }

    private boolean isAt(TollerClip kin) {
        return clip().kin() == kin;
    }

    /** Whether the act he is in has that move. */
    private boolean knows(TollerClip kin) {
        return kin.as(act()).act() == act();
    }

    private void change(TollerClip clip, boolean first) {
        change(clip, TollClock.Swing.of(first));
    }

    private void change(TollerClip clip, TollClock.Swing swing) {
        // After a blow on the fallen bell it still comes back to him from there.
        if (clip != TollerClip.CHAIN_FALL && !(clip.isStruck() && clip() == TollerClip.CHAIN_FALL)) entityData.set(DATA_FALL, Optional.empty());
        entityData.set(DATA_THROW, new Vector3f());
        entityData.set(DATA_CAUGHT, 0);
        letsGo();
        entityData.set(DATA_MOVE, level().getGameTime() << 8 | (long) swing.ordinal() << 6 | clip.ordinal());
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
        return new TollerPayloads.Strike(getId(), show.began(), (float) show.sinceBegan(now));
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

    public int fogKind() {
        return entityData.get(DATA_COMES) & 3;
    }

    public int torn() {
        return entityData.get(DATA_COMES) >> 2 & 3;
    }

    /** Before he rises: his fog, his robe and the toll he begins with. */
    public void remembers(int fog, int torn, TollerClip opens) {
        entityData.set(DATA_COMES, torn << 2 | fog);
        order.opens(opens);
    }

    /** He comes out of the ground where he stands, and his fog with him. {@code quick}: from the hood on, three seconds instead of six. */
    void arrive(boolean quick) {
        entityData.set(DATA_FOG, true);
        // No shot of the short one, so nothing to be kept safe from.
        guardsUntil = quick ? 0 : tickCount + TollerClip.CLIMB.lasts() + TollerAct.ONE.beats(2);
        begin(quick ? TollerClip.RISE : TollerClip.CLIMB, false);
    }

    /** These players are to see his arrival wherever they stand. Called before he is in the world: their game has to know it when he appears. */
    public void isSeenBy(List<ServerPlayer> players) {
        land = new FilmLand((ServerLevel) level(), chunkPosition());
        for (ServerPlayer player : players) {
            filmed.add(player.getUUID());
            land.lendTo(player);
            PacketDistributor.sendToPlayer(player, new TollerPayloads.Film(getId()));
        }
        filmedUntil = guardsUntil;
    }

    /** For so long this player's game knows him, however far off (TrackedEntityFilmMixin). */
    public boolean isFilmedFor(Player player) {
        return tickCount < filmedUntil && filmed.contains(player.getUUID());
    }

    /** The games of those far off forget him again, and the land round him. Also when he did not come at all. */
    public void filmIsOver(ServerLevel level) {
        if (land == null) return;
        filmedUntil = 0;
        if (((ChunkMapAccessor) level.getChunkSource().chunkMap).dv$entityMap().get(getId()) instanceof TrackedEntityAccessor mine) {
            for (UUID one : filmed) if (level.getPlayerByUUID(one) instanceof ServerPlayer player) mine.dv$updatePlayer(player);
        }
        land.takeBack();
        land = null;
    }

    /** He is just climbing out, and this player may be watching it from far off. */
    public boolean isSeenArrivingBy(Player player) {
        return isFilmedFor(player) && (clip() == TollerClip.CLIMB || isAt(TollerClip.IDLE));
    }

    /** Arrives and marches on {@code to}, until one side has won. */
    public void play(VillageManager to, TollerRaid raid) {
        village = to;
        this.raid = raid;
        if (raid.goesFurther()) toughen();
        arrive(false);
    }

    /** The health of his later raids: a fifth more for each player beyond the first who is near when he comes. */
    private void toughen() {
        int players = 0;
        for (Player player : level().players()) if (!player.isSpectator() && player.distanceToSqr(this) < TOUGH_NEAR * TOUGH_NEAR) players++;
        hasHealth(TollerRules.health(TollerHarder.health(step()), players));
        setHealth(getMaxHealth());
    }

    private void hasHealth(double most) {
        var attribute = getAttribute(Attributes.MAX_HEALTH);
        if (attribute != null) attribute.setBaseValue(most);
    }

    /** Nobody near is hurt while he climbs out, while his bell tears off or bursts, or while he goes as the winner: some of them see it through a camera and cannot help themselves. */
    public static boolean isArrivingNear(Player player) {
        return TollerRaid.isSeenArrivingBy(player) || !player.level().getEntitiesOfClass(Toller.class, player.getBoundingBox().inflate(ARRIVAL_SEEN),
                one -> one.tickCount < one.guardsUntil && (one.clip() == TollerClip.CLIMB || one.clip().isTear() || one.isAt(TollerClip.IDLE)
                        || one.clip() == TollerClip.THIRD_SHATTER || one.raid != null && one.raid.isOver() && (one.isAt(TollerClip.WON) || one.clip().isInGround() || one.clip().kin() == TollerClip.SINK))).isEmpty();
    }

    /** The Hush falls over the village ({@link HushRules}). */
    void hush() {
        silence.begin();
    }

    /** Dead hands come up under everybody near him ({@link GraveRules}). */
    void grave(ServerLevel level) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return;
        for (LivingEntity foe : foes(level)) {
            if (!MageSpells.isWarded(foe) && GraveRules.isNear(foe.position().subtract(position()).horizontalDistance(), foe.getY() - getY())) TollerGrip.under(level, this, foe);
        }
    }

    /** Known on both sides. */
    public boolean isHushOn() {
        return entityData.get(DATA_HUSH);
    }

    /** After a CLANG, while whole blows get through to him: ticks left of it. 0: swords do nothing worth the swing. Server only. */
    public int reelsFor() {
        return raid != null && raid.goesFurther() ? staggersFor() : 0;
    }

    /** The same on a village's first raid too, where swords cost him nothing even then: the defenders rush him all the same. */
    public int staggersFor() {
        if (clangAt == 0 || raid == null || raid.isOver() || clip().isTear() || clip().isKnelt() || clip().isInGround()) return 0;
        return (int) Math.max(0, clangAt + TollerRules.reels(act(), clangPerfect) - level().getGameTime());
    }

    /** For who runs at him with a sword: ticks until his next toll can begin; 0 while he tolls, or cannot be got at. */
    public int tollsIn() {
        TollerClip clip = clip();
        if (raid == null || raid.isOver() || clip.isToll() || clip.isInGround() || clip.isTear() || clip.isKnelt()) return 0;
        int most = act().beats(TollerPace.WALK_BEATS);
        if (march == null || act() == TollerAct.THREE) return most;
        int left = march.tollsIn(level().getGameTime());
        if (clip.kin() == TollerClip.WALK) return left;
        // A blow of his: what is left of it comes on top.
        return midWalk && clip.kin() != TollerClip.IDLE ? left + (int) Math.max(0, clip.lasts() - sinceBegan()) : most;
    }

    /** A bell of the village has rung: one true note, and the Hush is broken. */
    public void hearsBell() {
        silence.end("a bell of the village rang");
        if (clip() == TollerClip.THIRD_KNELT) shatters();
        else if (clip() == TollerClip.THIRD_KNEEL) answered = true;
    }

    /** The toll whose turn it is; false while he is busy. */
    boolean toll() {
        if (!isAt(TollerClip.IDLE)) return false;
        boolean walks = level() instanceof ServerLevel level && findVillage(level) != null && calling.isSomebodyOnTheWay(village);
        return toll(order.next(step(), walks, random.nextFloat()));
    }

    /** That toll now; false while he is busy. */
    boolean toll(TollerClip kind) {
        boolean fake = raid != null && TollerHarder.isFake(step(), wasFake, raid.isFeared(kind), random.nextFloat());
        return toll(kind, fake);
    }

    /** How hard he is, 1 to 7: the step of his raid. */
    int step() {
        return raid == null ? 1 : raid.whichRaid();
    }

    /** The same; {@code fake}: his swing stops short once at its highest ({@link TollClock.Swing}). */
    boolean toll(TollerClip kind, boolean fake) {
        if (!isAt(TollerClip.IDLE) || !knows(kind)) return false;
        if (act() != TollerAct.THREE && notes() >= TollerMath.CLANGS) entityData.set(DATA_CRACKS, cracks() - TollerMath.CLANGS);
        lockedOut.clear();
        ringing.begins();
        rung = false;
        boolean first = !tolled;
        wasFake = fake && !first;
        TollClock.Swing swing = first ? TollClock.Swing.FIRST : fake ? TollClock.Swing.FAKE : TollClock.Swing.PLAIN;
        begin(kind, swing);
        tolled = true;
        if (raid != null && level() instanceof ServerLevel level) {
            guards.tolled(level, swing);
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
        if (DATA_CAUGHT.equals(key)) caughtSeen = tickCount;
        if (DATA_MOVE.equals(key) && level().isClientSide) {
            TollerClip clip = clip();
            long began = began();
            TollClock.Swing swing = swing();
            // Joined in the middle only when he has just come into sight: beside a slow server this game's clock runs ahead of it.
            com.alex.test.client.TollerLine.in(() -> show.hear(clip, began, swing, tickCount <= JUST_SEEN ? sinceBegan() : 0, tickCount));
        }
        if (DATA_EARS.equals(key) && level().isClientSide) {
            CompoundTag whose = entityData.get(DATA_EARS);
            com.alex.test.client.TollerLine.in(() -> com.alex.test.client.TollerEars.hear(this, whose.getIntArray("next"), whose.getIntArray("now")));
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
        if (!carried) pace += ((float) Mth.clamp(gone / (show.clip().act().isChained() ? PACE_TWO : PACE * show.clip().act().speed()), 0, 1.2) - pace) * 0.25F;
        duckBefore = duck;
        duck = Mth.approach(duck, show.clip().kin() == TollerClip.WALK && !isRoomAbove(STANDS) ? 1 : 0, 0.1F);
        climbBefore = climb;
        climb = carried ? 0 : Mth.clamp(Math.abs(climb - (float) dy) < 0.01F ? 0 : climb - (float) dy, -1.2F, 1.2F) * 0.8F;
    }

    private float looksAtSomebody() {
        return switch (show.clip().kin()) {
            case IDLE -> 1;
            case WALK -> 0.5F;
            case BEATEN -> {
                double time = show.clipTime(tickCount);
                yield time >= show.clip().lastLook() && time < show.clip().lastLookEnds() ? 1 : 0;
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
            com.alex.test.client.TollerHush.follow(this);
        } else {
            serverTick((ServerLevel) level());
        }
    }

    private void serverTick(ServerLevel level) {
        if (land != null) {
            if (tickCount < filmedUntil) land.tick();
            else filmIsOver(level);
        }
        if (raid == null || !raid.isOver()) settlesOwed(level);
        else owed.clear();
        double since = sinceBegan();
        TollerClip clip = clip();
        // Outside the village the map of the ground is only made when somebody asks for it: that takes a moment, so while he comes up.
        if (raid != null && tickCount % 5 == 0 && (way == null || clip.kin() == TollerClip.RISE)) {
            OwnNavigation.mapAt(level, raid.village(), blockPosition());
        }
        switch (clip.kin()) {
            case IDLE -> {
                if (march != null) stand(level, since);
                else if (raid != null && !raid.isOver()) {
                    if (since >= act().beat() && !marchOn(level, village)) giveUp(level);
                }
                else if (goesOn && since >= act().beats(REST_BEATS)) toll();
            }
            case WALK -> walk(level);
            case SINK -> {
                if (since >= clip.lasts()) {
                    if (leaves) discard();
                    else if (toBell) comesToBell(level);
                    else if (under) goesBelow(level);
                    else comeUp(level);
                }
            }
            case TOLL, WAVE, HUSH, GRAVE -> {
                TollClock.Swing swing = swing();
                if (!rung && since >= TollClock.elapsedAt(act(), act().rings(), swing) + TollClock.WORD_LEAVES) {
                    rung = true;
                    if (act() == TollerAct.THREE) ringsTheirs(level);
                    switch (clip.kin()) {
                        case WAVE -> waves.start(level);
                        case HUSH -> hush();
                        case GRAVE -> grave(level);
                        default -> {
                            if (findVillage(level) != null) {
                                List<NpcEntity> gone = calling.ring(level, village);
                                guards.called(gone);
                                if (raid != null) raid.cries(level, gone);
                            }
                        }
                    }
                }
                if (since >= TollClock.elapsedAt(act(), act().length(), swing)) afterToll(level);
            }
            case BEATEN -> {
                if (since >= clip.lasts()) discard();
            }
            case CHAIN_FALL -> fall(level, since);
            case CHAIN_CATCH -> flings(level, since);
            case CHAIN_BELOW -> below(level, since);
            case CHAIN_BURST -> burst(level, since);
            case STRIKE, BOLT -> blow(level, since, clip);
            case WON -> {
                if (act() == TollerAct.THREE && since == clip.wonRings()) swingsTheirs(level);
                if (since >= clip.lasts()) leave();
            }
            case THIRD_KNEEL -> {
                if (since >= clip.lasts()) {
                    if (answered) shatters();
                    else change(TollerClip.THIRD_KNELT, false);
                }
            }
            case THIRD_KNELT -> {
                if (raid == null ? since >= ThirdRules.BURSTS_AFTER : raid.hasKneltLong()) shatters();
            }
            case THIRD_SHATTER -> {
                if (since >= TollerClip.BURSTS && raid != null && !raid.isOver()) raid.beaten(level);
                if (since >= clip.lasts()) discard();
            }
            default -> {
                // His own hands do what the fourth wrong note would have done.
                if (clip == TollerClip.TEAR_OWN && since >= clip.splits() && cracks() < TollerMath.CLANGS) entityData.set(DATA_CRACKS, TollerMath.CLANGS);
                if (since >= clip.lasts()) next(level);
            }
        }
        if (act() == TollerAct.THREE && looksToBell(clip())) setYRot(Mth.approachDegrees(getYRot(), bellYaw, 16));
        keepStaff(level);
        waves.tick(level);
        guards.tick(level);
        if (raid != null && raid.isOver()) silence.end("his raid is over");
        silence.tick(level, village, guards);
        if (isHushOn() != silence.isOn()) entityData.set(DATA_HUSH, silence.isOn());
        if (raid != null) raid.tick(level, this);
        keepsEars(level);
        clip = clip();
        double time = clip.isToll() ? TollClock.clipTime(clip.window(), sinceBegan(), swing()) : clip.at(sinceBegan());
        bell.hangAt(bellAt(clip.id(), time));
        if (tickCount % MEASURE_EVERY == 1) TollerDelays.measure(this);
        Player near = level.getNearestPlayer(this, clip.kin() == TollerClip.WALK ? 10 : 24);
        if (near != null && (clip.kin() == TollerClip.IDLE || clip.kin() == TollerClip.WALK)) getLookControl().setLookAt(near, 6, 30);
        if (clip.kin() == TollerClip.BEATEN && level.getEntity(striker) instanceof LivingEntity one) {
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
        if (raid != null) {
            if (act() == TollerAct.TWO) {
                double left = to.length(level, blockPosition());
                raid.secondWay(left >= 0 ? left : 1.2 * Math.sqrt(blockPosition().distSqr(to.goal(level))));
            }
            to.setStep(raid.pace(act()));
        } else to.setStep(TollerWalk.STEP * act().speed());
        way = to;
        march = new TollerPace(level.getGameTime() + 1, act());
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
        if (isAt(TollerClip.WALK)) begin(TollerClip.IDLE, false);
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
    /** A toll that rang is over: at the later steps now and then another comes right behind it. Not in act three, where each one counts. */
    private void afterToll(ServerLevel level) {
        boolean another = raid != null && !raid.isOver() && act() != TollerAct.THREE && !toBell && !hasWon() && isRoomAbove(TOLLS)
                && TollerHarder.another(step(), wasSecond, random.nextFloat());
        wasSecond = another;
        if (another) {
            begin(TollerClip.IDLE, false);
            if (toll()) return;
            wasSecond = false;
        }
        next(level);
    }

    private void next(ServerLevel level) {
        if (toBell) {
            begin(TollerClip.SINK, false);
            return;
        }
        begin(TollerClip.IDLE, false);
        if (march != null) stand(level, 0);
    }

    private void stand(ServerLevel level, double since) {
        if (!march.isBeat(level.getGameTime())) return;
        if (act() == TollerAct.THREE) {
            standsAtBell(level);
            return;
        }
        way.goal(level);
        if (hasWon()) {
            comesOut(level);
            return;
        }
        if (act() == TollerAct.TWO && raid != null) {
            // The same round of twelve beats whether he walks or stands at the bell. After a CLANG, which ends off the beat, a whole new one.
            if (since > 0 && !march.isBrokenOff()) {
                if (round(level)) return;
            } else {
                // The Falling Bell took the whole round: the toll comes at once.
                if (midWalk && march.isRoundOver()) {
                    midWalk = false;
                    toll();
                    return;
                }
                boolean fresh = !midWalk;
                if (fresh) march.setOff();
                midWalk = false;
                if (fresh && strikesNow(level)) return;
            }
            if (!way.isThere()) begin(TollerClip.WALK, false);
            return;
        }
        if (!way.isThere()) {
            if (!midWalk) march.setOff();
            midWalk = false;
            begin(TollerClip.WALK, false);
        } else if (since >= act().beats(REST_BEATS)) toll();
    }

    /** Act two, on a beat: the toll or a blow when it is time; true: he does one now. */
    private boolean round(ServerLevel level) {
        if (march.beat(false, isRoomAbove(TOLLS)) == TollerPace.Next.TOLL) {
            way.rest();
            begin(TollerClip.IDLE, false);
            toll();
            return true;
        }
        return strikesNow(level);
    }

    private boolean strikesNow(ServerLevel level) {
        if (raid != null && !raid.isOver() && march.fallsNow() && beginFall(level)) {
            march.fell();
            midWalk = true;
            way.rest();
            return true;
        }
        // Once a raid, at the start of a round: under the ground, and up behind somebody. It is a round of its own.
        if (raid != null && !raid.isOver() && !wasUnder && step() >= TollerHarder.UNDER_FROM && march.isThirdRound() && beginUnder(level)) {
            wasUnder = true;
            way.rest();
            return true;
        }
        if (raid == null || raid.isOver() || !march.strikesNow() || !beginBlow(level)) return false;
        march.struck(clip() == TollerClip.CHAIN_CATCH ? TollerCatch.BEATS : TollerChainBlows.BEATS);
        midWalk = true;
        way.rest();
        return true;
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
                comesOut(level);
                return;
            }
            if (act() == TollerAct.TWO && raid != null) {
                if (round(level)) return;
                if (to == null || there) {
                    way.rest();
                    begin(TollerClip.IDLE, false);
                    return;
                }
            }
            TollerPace.Next next = act() == TollerAct.TWO && raid != null ? TollerPace.Next.WALK : to == null ? TollerPace.Next.STAND : march.beat(there, isRoomAbove(TOLLS));
            if (next != TollerPace.Next.WALK) {
                way.rest();
                if (next == TollerPace.Next.STAND) begin(TollerClip.IDLE, false);
                else {
                    begin(TollerClip.IDLE, false);
                    toll();
                }
                return;
            }
            if (act() == TollerAct.ONE && raid != null && !raid.isOver() && march.mayStrike() && beginBlow(level)) {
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
        boolean goes = way.on(level);
        switch (march.walked(getX(), getY(), getZ(), Math.sqrt(blockPosition().distSqr(to)), goes)) {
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
        return raid != null && !raid.isOver() && (raid.isDue(act()) || act() == TollerAct.ONE && way != null && way.isThere());
    }

    /** This act is his. In a village's later raids the first one is not the end: with three wrong notes or fewer he tears the bell off himself. */
    private void comesOut(ServerLevel level) {
        if (act() == TollerAct.ONE && raid.goesFurther()) tearsOff(true);
        else if (act() == TollerAct.TWO && raid.goesFurther()) goesToBell(false);
        else win(level);
    }

    // -------------------------------------------------------------------------
    // Act three: at the village's bell (server)
    // -------------------------------------------------------------------------

    /** Act two is over: into the ground, and up again at the village's bell. {@code broken}: by the last wrong note, which he still reels from. */
    void goesToBell(boolean broken) {
        halt();
        goesOn = false;
        lockedOut.clear();
        ringing.clear();
        meant = null;
        toBell = true;
        stand = null;
        entityData.set(DATA_TOLLS, ThirdRules.startsWith(broken));
        if (!broken) begin(TollerClip.SINK, false);
    }

    /** For the test command. */
    void sinksNow() {
        begin(TollerClip.SINK, false);
    }

    /** The land at the bell was asleep when his place there was looked for. */
    private boolean sleptThere;

    /** All of him is under the ground: up at the village's bell, once the land there is awake. */
    private void comesToBell(ServerLevel level) {
        if (way == null) way = new TollerWalk(this, village);
        if (stand == null) {
            stand = way.stand(level);
            risesFrom = level.getGameTime();
            if (stand == null) stand = new TollerWalk.Stand(position(), getYRot(), null);
        }
        if (!level.isPositionEntityTicking(BlockPos.containing(stand.at()))) {
            if (level.getGameTime() - risesFrom < LAND_WAKES) {
                TollerRaid.keepAwake(level, new ChunkPos(BlockPos.containing(stand.at())));
                sleptThere = true;
                return;
            }
            // It does not wake: his last act is where he is, with his own bell.
            stand = new TollerWalk.Stand(position(), getYRot(), null);
        }
        if (sleptThere) {
            // Beside the bell only now, when the ground there can be seen.
            sleptThere = false;
            TollerWalk.Stand awake = way.stand(level);
            if (awake != null && stand.bell() != null && level.isPositionEntityTicking(BlockPos.containing(awake.at()))) stand = awake;
        }
        theirBell = stand.bell();
        bellYaw = stand.yaw();
        moveTo(stand.at().x, stand.at().y, stand.at().z, bellYaw, 0);
        setYHeadRot(bellYaw);
        setDeltaMovement(Vec3.ZERO);
        risesFrom = -1;
        stand = null;
        toBell = false;
        change(TollerClip.THIRD_RISE, false);
        march = new TollerPace(level.getGameTime(), TollerAct.THREE);
        entityData.set(DATA_BEAT, march.start());
        com.alex.test.DynamicVillages.LOGGER.info("[Toller] act three at {}, tolls {}, {} have rung", blockPosition().toShortString(), theirBell == null ? "his own bell" : "the bell at " + theirBell.toShortString(), tolls());
    }

    /** On a beat of act three, when he is free: the toll, a blow, or he stands. */
    private void standsAtBell(ServerLevel level) {
        if (raid != null && !raid.isOver() && ThirdRules.state(tolls(), getHealth(), raid.isDue(TollerAct.THREE) ? ThirdRules.LASTS : 0) == ThirdRules.State.WON) {
            win(level);
            return;
        }
        int beat = (int) ((level.getGameTime() - march.start()) / TollerAct.THREE.beat());
        if (ThirdRules.tollsOn(beat)) {
            // Somebody has broken it: to the next one, with the tolls he has.
            if (theirBell != null && !TollerWalk.isThere(level, theirBell)) {
                halt();
                toBell = true;
                begin(TollerClip.SINK, false);
                return;
            }
            toll(TollerClip.TOLL);
        } else if (raid != null && !raid.isOver() && ThirdRules.strikesOn(beat)) beginBlow(level);
    }

    /** His toll rings in the village's own bell. */
    private void ringsTheirs(ServerLevel level) {
        if (raid != null && raid.isOver()) return;
        entityData.set(DATA_TOLLS, ThirdRules.rang(tolls()));
        if (raid != null && ThirdRules.isLate(tolls())) raid.despairs(level, ThirdRules.TOLLS_TO_WIN - tolls());
        swingsTheirs(level);
    }

    /** It swings under his. By him it is no bell of the village's: nobody is freed by it. */
    private void swingsTheirs(ServerLevel level) {
        if (theirBell != null && level.isLoaded(theirBell) && level.getBlockEntity(theirBell) instanceof BellBlockEntity bell) bell.onHit(Direction.fromYRot(bellYaw));
    }

    /** Whether he has to face the village's bell for that. After a blow at somebody he turns back to it. */
    private static boolean looksToBell(TollerClip clip) {
        return clip.isToll() || clip.isKnelt() || clip.kin() == TollerClip.WON || clip.kin() == TollerClip.IDLE;
    }

    /** No health left: down on his knees, and he hurts nobody any more. */
    private void kneels(ServerLevel level) {
        if (findVillage(level) != null) calling.wakeAll(village);
        halt();
        meant = null;
        lockedOut.clear();
        ringing.clear();
        answered = false;
        change(TollerClip.THIRD_KNEEL, false);
        if (raid != null) raid.kneels(level);
    }

    /** One true note of the village's bell, and his own bursts. */
    private void shatters() {
        change(TollerClip.THIRD_SHATTER, false);
        guardsUntil = tickCount + clip().lasts() + 20;
    }

    /** His bell comes off the staff, by the last wrong note or by his own hands, and act two begins. The staff stays where it is. */
    void tearsOff(boolean own) {
        halt();
        goesOn = false;
        lockedOut.clear();
        ringing.clear();
        setDeltaMovement(Vec3.ZERO);
        change(own ? TollerClip.TEAR_OWN : TollerClip.TEAR, false);
        guardsUntil = tickCount + clip().lasts() + TollerAct.TWO.beats(2);
        Vec3 ahead = Vec3.directionFromRotation(0, getYRot());
        staffAt = position().add(ahead.x * STAFF_AHEAD - ahead.z * STAFF_RIGHT, 0, ahead.z * STAFF_AHEAD + ahead.x * STAFF_RIGHT);
        staffYaw = getYRot();
        staffOwn = own;
        if (staff != null) staff.discard();
        staff = null;
    }

    /** For the test commands: into that act at once, without the scene. */
    void into(TollerAct act) {
        halt();
        if (staff != null) staff.discard();
        staff = null;
        staffAt = null;
        entityData.set(DATA_CRACKS, act == TollerAct.TWO ? TollerMath.CLANGS : act == TollerAct.THREE ? 2 * TollerMath.CLANGS : 0);
        entityData.set(DATA_TOLLS, 0);
        bellYaw = getYRot();
        change(TollerClip.IDLE.as(act), false);
    }

    /** It stands there as long as he is here, whenever its land is awake. */
    private void keepStaff(ServerLevel level) {
        // The tearing itself reaches the screens a tick after it begins: a staff there sooner would stand beside his own.
        if (clip().isTear() && sinceBegan() < 1) return;
        if (staffAt == null || staff != null && !staff.isRemoved() || !level.isPositionEntityTicking(BlockPos.containing(staffAt))) return;
        staff = TollerStaff.plant(level, this, staffAt, staffYaw, staffOwn);
    }

    /** One toll nobody can stop, then he goes. */
    private void win(ServerLevel level) {
        halt();
        begin(TollerClip.WON, false);
        guardsUntil = tickCount + clip().lasts() + TollerClip.SINK.as(act()).lasts() + 20;
        raid.won(level);
    }

    /** His last toll has rung: whoever is in his hold goes down on their knees until the ground has him. */
    public boolean hasThemKneel() {
        return isAt(TollerClip.WON) && sinceBegan() >= clip().after(clip().wonRings());
    }

    public void giveUp(ServerLevel level) {
        raid.givenUp(level);
        leave();
    }

    /** Into the ground, for good. */
    public void leave() {
        halt();
        leaves = true;
        // Already on his way down, or down there: not up again for it.
        if (!isAt(TollerClip.SINK)) begin(TollerClip.SINK, false);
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
            // From here the way is another one.
            if (way != null) way.stop();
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

    /** Everybody a blow of his can meet: the players, and the defenders who are at him. */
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

    /** The village's defenders against him. */
    public TollerGuards guards() {
        return guards;
    }

    /** Whether the blow he is at now is meant for that one. */
    public boolean means(LivingEntity one) {
        return one.getUUID().equals(meant);
    }

    /** One blow now at whoever is due; false: nobody he can reach. */
    boolean beginBlow(ServerLevel level) {
        return beginBlow(level, null);
    }

    /** {@code wish}: this one of act two's, for trying it out. */
    boolean beginBlow(ServerLevel level, @Nullable TollerClip wish) {
        if (level.getDifficulty() == Difficulty.PEACEFUL || !knows(TollerClip.STRIKE)) return false;
        List<TollerBlows.Mark<UUID>> marks = new ArrayList<>();
        for (LivingEntity foe : foes(level)) {
            if (foe.distanceToSqr(this) < 30 * 30 && hasLineOfSight(foe)) {
                marks.add(mark(foe));
            }
        }
        TollerBlows.State before = blows.state();
        UUID one = blows.pick(marks);
        if (one == null && wish != null) {
            meant = null;
            late.clear();
            aimedAt = getEyePosition().add(Vec3.directionFromRotation(0, getYRot()).scale(8));
            change(wish.as(act()), false);
            return true;
        }
        if (one == null || !(level.getEntity(one) instanceof LivingEntity foe)) return false;
        meant = one;
        late.clear();
        aimedAt = foe.getEyePosition();
        boolean isLevel = Math.abs(foe.getY() - getY()) < 2.5;
        if (act().isChained()) {
            TollerClip how = wish != null ? wish : isLevel ? TollerChainBlows.pick(farFrom(foe), lastChain, isRoomAbove(TollerChainBlows.SLAM_ROOM), random.nextDouble()) : null;
            // Out of the bell's reach: by turns it is flung at somebody, or the ring flies.
            if (how == null && wish == null && act() == TollerAct.TWO && step() >= TollerHarder.CATCH_FROM && lastChain != TollerClip.CHAIN_CATCH) {
                // It looks for somebody of its own: two choices, one blow.
                TollerBlows.State now = blows.state();
                blows.goOn(before);
                if (beginCatch(level)) {
                    lastChain = TollerClip.CHAIN_CATCH;
                    return true;
                }
                blows.goOn(now);
            }
            lastChain = how != null ? how : TollerClip.CHAIN_BOLT;
            change((how != null ? how : TollerClip.CHAIN_BOLT).as(act()), false);
            return true;
        }
        boolean near = farFrom(foe) <= TollerBlows.STAFF_WITHIN && isLevel;
        begin(near ? TollerClip.STRIKE : TollerClip.BOLT, false);
        return true;
    }

    private TollerBlows.Mark<UUID> mark(LivingEntity foe) {
        return new TollerBlows.Mark<>(foe.getUUID(), farFrom(foe), foe.getUUID().equals(striker), foe instanceof Player);
    }

    /** Whether a player is near enough for a blow of his, though perhaps not for every one of them. */
    private boolean isPlayerInReach(ServerLevel level) {
        for (LivingEntity foe : foes(level)) if (foe instanceof Player && farFrom(foe) <= TollerBlows.BOLT_FAR && hasLineOfSight(foe)) return true;
        return false;
    }

    /** He throws the bell at somebody under the open sky; false: nobody he could mean stands where it can come down. */
    boolean beginFall(ServerLevel level) {
        if (level.getDifficulty() == Difficulty.PEACEFUL || act() != TollerAct.TWO || !isOpen(level, blockPosition())) return false;
        List<TollerBlows.Mark<UUID>> marks = new ArrayList<>();
        for (LivingEntity foe : foes(level)) {
            if (foe.distanceToSqr(this) < 30 * 30 && fallSpot(level, foe) != null) marks.add(mark(foe));
        }
        UUID one = blows.pick(marks, isPlayerInReach(level));
        BlockPos spot = one == null || !(level.getEntity(one) instanceof LivingEntity foe) ? null : fallSpot(level, foe);
        if (spot == null) return false;
        meant = one;
        late.clear();
        met.clear();
        lockedOut.clear();
        ringing.begins();
        rung = false;
        change(TollerClip.CHAIN_FALL, false);
        entityData.set(DATA_FALL, Optional.of(spot));
        return true;
    }

    /** Nothing over that place up to the sky. */
    private static boolean isOpen(ServerLevel level, BlockPos at) {
        return level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) <= at.getY() + 1;
    }

    /**
     * Where the bell comes down for somebody: the ground they stand on (or jumped from), a few steps from him at least. Null: under a roof,
     * in water, in a hole nobody could step into to strike it, too far, or somebody he has called stands there.
     */
    @Nullable
    private BlockPos fallSpot(ServerLevel level, LivingEntity one) {
        Vec3 off = one.position().subtract(position()).multiply(1, 0, 1);
        double far = off.length();
        if (far > TollerFall.FARTHEST || Math.abs(one.getY() - getY()) > TollerFall.STEEPEST) return null;
        Vec3 way = far < 0.01 ? Vec3.directionFromRotation(0, getYRot()) : off.scale(1 / far), at = position().add(way.scale(Math.max(far, TollerFall.NEAREST)));
        TollerGround ground = new TollerGround(level);
        BlockPos.MutableBlockPos feet = new BlockPos.MutableBlockPos(Mth.floor(at.x), Mth.floor(one.getY() + 0.5), Mth.floor(at.z));
        for (int down = 0; down < 4; down++, feet.move(0, -1, 0)) {
            if (!stands(level, feet)) continue;
            if (!isOpen(level, feet)) return null;
            boolean reached = false;
            for (Direction side : Direction.Plane.HORIZONTAL) for (int up = -1; up <= 1 && !reached; up++) reached = stands(level, feet.relative(side).above(up));
            if (!reached) return null;
            BlockPos spot = feet.immutable();
            for (NpcEntity npc : level.getEntitiesOfClass(NpcEntity.class, new AABB(spot).inflate(1.5))) if (npc.called() != NpcEntity.NOT_CALLED) return null;
            return Double.isNaN(ground.floor(spot.getX() + 0.5, spot.getZ() + 0.5, spot.getY(), 1)) ? null : spot;
        }
        return null;
    }

    /** Dry room for somebody's feet and head there, and something under them. */
    private static boolean stands(ServerLevel level, BlockPos feet) {
        return level.getFluidState(feet).isEmpty() && level.getFluidState(feet.below()).isEmpty()
                && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
                && level.getBlockState(feet).getCollisionShape(level, feet).max(Direction.Axis.Y) <= 0.6
                && !level.getBlockState(feet.below()).getCollisionShape(level, feet.below()).isEmpty();
    }

    private void fall(ServerLevel level, double since) {
        if (since <= TollerFall.AIMED && meant != null && level.getEntity(meant) instanceof LivingEntity one && canBeMeant(one)) {
            BlockPos spot = fallSpot(level, one);
            if (spot != null) entityData.set(DATA_FALL, Optional.of(spot));
        }
        Vec3 spot = fallsAt();
        if (spot == null) {
            next(level);
            return;
        }
        if (since < TollerFall.FALLS) setYRot(Mth.approachDegrees(getYRot(), (float) (Mth.atan2(spot.z - getZ(), spot.x - getX()) * Mth.RAD_TO_DEG) - 90, 12));
        if (since == TollerFall.AIMED && raid != null) guards.fallen(level, spot);
        for (LivingEntity foe : foes(level)) {
            double moment = TollerFall.FALLS + late.computeIfAbsent(foe.getUUID(), id -> TollerBlows.judgedAfter(delayOf(foe)));
            if (since != moment || !met.add(foe.getUUID())) continue;
            Vec3 off = foe.position().subtract(spot).multiply(1, 0, 1);
            double far = off.length();
            if (!TollerFall.meets(Math.max(0, far - foe.getBbWidth() / 2), foe.getY() - spot.y) || !isSeenFrom(level, spot.add(0, 1, 0), foe)) continue;
            // From the bell, not from him: a shield is held against that.
            hits(foe, TollerHarder.hurts(TollerFall.HURTS, 12, step()), FALL, bell, far < 0.05 ? Vec3.directionFromRotation(0, getYRot()) : off.scale(1 / far), TollerFall.PUSH, TollerFall.LIFT);
        }
        if (!rung && since >= TollerFall.WINDOW.rings() + TollClock.WORD_LEAVES) rung = true;
        if (since >= clip().lasts()) {
            meant = null;
            next(level);
        }
    }

    /** The Chain Catch at somebody he sees; false: nobody whom he could haul to him without harm. From step {@link TollerHarder#CATCH_FROM} on, in place of the ring. */
    boolean beginCatch(ServerLevel level) {
        if (level.getDifficulty() == Difficulty.PEACEFUL || act() != TollerAct.TWO || !isRoomAbove(TollerChainBlows.SLAM_ROOM)) return false;
        List<TollerBlows.Mark<UUID>> marks = new ArrayList<>();
        for (LivingEntity foe : foes(level)) {
            double far = farFrom(foe);
            if (far <= TollerCatch.BEFORE || far > TollerCatch.FAR || Math.abs(foe.getY() - getY()) > TollerFall.STEEPEST || !hasLineOfSight(foe)) continue;
            List<double[]> way = haulWay(level, foe);
            // Only where nothing cuts it short.
            if (way.size() < 2 || TollerCatch.length(way) < foe.position().subtract(position()).horizontalDistance() - TollerCatch.BEFORE - 0.6) continue;
            marks.add(mark(foe));
        }
        UUID one = blows.pick(marks, isPlayerInReach(level));
        if (one == null || !(level.getEntity(one) instanceof LivingEntity foe)) return false;
        meant = one;
        late.clear();
        met.clear();
        aimedAt = foe.position().add(0, foe.getBbHeight() * 0.6, 0);
        change(TollerClip.CHAIN_CATCH, false);
        return true;
    }

    private void flings(ServerLevel level, double since) {
        if (since < TollerCatch.AIMED && meant != null && level.getEntity(meant) instanceof LivingEntity one && canBeMeant(one)) aimedAt = one.position().add(0, one.getBbHeight() * 0.6, 0);
        if (since < TollerCatch.THROWN) setYRot(Mth.approachDegrees(getYRot(), (float) (Mth.atan2(aimedAt.z - getZ(), aimedAt.x - getX()) * Mth.RAD_TO_DEG) - 90, 14));
        Vector3f to = entityData.get(DATA_THROW);
        if (since >= TollerCatch.AIMED && to.lengthSquared() < 0.01F) {
            Vec3 from = position().add(0, 1.4, 0), way = aimedAt.subtract(from);
            way = way.lengthSqr() < 0.01 ? Vec3.directionFromRotation(0, getYRot()) : way.normalize();
            // As far as the chain goes, or the first wall.
            Vec3 end = level.clip(new ClipContext(from, from.add(way.scale(TollerCatch.FAR)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getLocation().subtract(way.scale(0.4));
            to = end.subtract(position()).toVector3f();
            entityData.set(DATA_THROW, to);
        }
        if (since >= TollerCatch.THROWN && hauled == null && entityData.get(DATA_CAUGHT) == 0) catches(level, since, new Vec3(to.x, to.y - 1.4, to.z));
        haul(level);
        if (since >= clip().lasts()) {
            meant = null;
            next(level);
        }
    }

    private void catches(ServerLevel level, double since, Vec3 to) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) return;
        double reach = to.length();
        Vec3 along = to.multiply(1, 0, 1).normalize();
        for (LivingEntity foe : foes(level)) {
            Vec3 off = foe.position().subtract(position());
            double ahead = off.x * along.x + off.z * along.z, aside = off.x * along.z - off.z * along.x;
            double moment = TollerCatch.passes(Math.max(0, ahead)) + late.computeIfAbsent(foe.getUUID(), id -> TollerBlows.judgedAfter(delayOf(foe)));
            if (since < moment || since > moment + 1.5 || !met.add(foe.getUUID())) continue;
            // The bell flies at the height of somebody's chest along its way.
            double high = 1.4 + to.y * ahead / Math.max(0.1, to.horizontalDistance());
            if (!TollerCatch.meets(ahead, aside, foe.getBbWidth() / 2, reach) || high < off.y - 0.6 || high > off.y + foe.getBbHeight() + 0.6 || !hasLineOfSight(foe)) continue;
            Vec3 way = off.multiply(1, 0, 1).normalize();
            DamageSource plain = new DamageSource(level.registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(CATCH), this, this);
            boolean shielded = foe.isDamageSourceBlocked(plain);
            hits(foe, TollerHarder.hurts(TollerCatch.CATCH_HURTS, 5, step()), CATCH, this, way, 0, 0);
            // A shield stops all of it, and the bell goes no further than the first it meets.
            entityData.set(DATA_CAUGHT, shielded ? -1 : foe.getId());
            if (shielded) {
                float part = (float) Mth.clamp(ahead / Math.max(0.1, to.horizontalDistance()), 0, 1);
                entityData.set(DATA_THROW, new Vector3f((float) to.x * part, 1.4F + (float) to.y * part, (float) to.z * part));
            }
            if (shielded || !foe.isAlive() || foe instanceof NpcEntity npc && (npc.knockedDown() != null || npc.getHealth() <= 1)) return;
            haulWay = haulWay(level, foe);
            if (haulWay.size() < 2) return;
            if (foe.isPassenger()) {
                // Off the boat they stand somewhere else.
                foe.stopRiding();
                haulWay = haulWay(level, foe);
                if (haulWay.size() < 2) return;
            }
            hauled = foe;
            hauledFrom = level.getGameTime();
            return;
        }
    }

    /** The way to him from where somebody stands, as far as it is safe for them. */
    private List<double[]> haulWay(ServerLevel level, LivingEntity one) {
        List<double[]> way = TollerCatch.way(new TollerGround(level), new double[] {one.getX(), one.getY(), one.getZ()}, new double[] {getX(), getY(), getZ()});
        for (int i = 0; i < way.size(); i++) {
            Vec3 at = new Vec3(way.get(i)[0], way.get(i)[1], way.get(i)[2]);
            if (i > 0 && !level.noBlockCollision(one, one.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(at).deflate(0.05)) || harms(level, BlockPos.containing(at))
                    || one instanceof ServerPlayer && isPerilBeside(level, at, way.get(0), way.get(way.size() - 1))) {
                while (way.size() > i) way.remove(way.size() - 1);
                TollerCatch.cut(way, TollerCatch.SPARE);
            }
        }
        return way;
    }

    /** A running player with a slow line, or one who pulls against it, is hauled up to so far beside the way: no drop and nothing that harms there. */
    private boolean isPerilBeside(ServerLevel level, Vec3 at, double[] from, double[] to) {
        double dx = to[0] - from[0], dz = to[2] - from[2], far = Math.hypot(dx, dz);
        if (far < 0.01) return false;
        for (double side = -TollerCatch.BESIDE; side <= TollerCatch.BESIDE + 0.01; side += 0.4) {
            BlockPos spot = BlockPos.containing(at.x - dz / far * side, at.y + 0.1, at.z + dx / far * side);
            boolean stands = false;
            for (int down = 0; down <= 3 && !stands; down++) {
                if (harms(level, spot.below(down))) return true;
                stands = !level.getBlockState(spot.below(down)).getCollisionShape(level, spot.below(down)).isEmpty();
            }
            if (!stands) return true;
        }
        return false;
    }

    /** Whoever hangs on the chain does not slide on when it ends early. */
    private void letsGo() {
        if (hauled != null && hauled.isAlive() && !hauled.isRemoved()) {
            hauled.setDeltaMovement(Vec3.ZERO);
            hauled.hurtMarked = true;
        }
        hauled = null;
    }

    /** Fire, cactus, powder snow and the like there or right under it. */
    private boolean harms(ServerLevel level, BlockPos feet) {
        return switch (net.minecraft.world.level.pathfinder.WalkNodeEvaluator.getPathTypeStatic(this, feet)) {
            case LAVA, DAMAGE_FIRE, DAMAGE_OTHER, POWDER_SNOW, WATER -> true;
            default -> level.getBlockState(feet.below()).is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK);
        };
    }

    /** One tick of the hauling. Every step was laid down when it began: where a slow line has them now does not matter to it. */
    private void haul(ServerLevel level) {
        if (hauled == null) return;
        int ticks = TollerCatch.takes(haulWay), tick = (int) (level.getGameTime() - hauledFrom);
        if (!hauled.isAlive() || hauled.isRemoved() || hauled.level() != level || tick > ticks
                || hauled instanceof NpcEntity npc && (npc.knockedDown() != null || !canBeMeant(npc)) || hauled instanceof ServerPlayer player && !canBeMeant(player)) {
            letsGo();
            return;
        }
        Vec3 goes = Vec3.ZERO;
        if (tick < ticks) {
            double[] a = TollerCatch.at(haulWay, tick, ticks), b = TollerCatch.at(haulWay, tick + 1, ticks);
            goes = new Vec3(b[0] - a[0], b[1] - a[1], b[2] - a[2]);
        }
        hauled.setDeltaMovement(goes);
        // Said to a player at once: by the time the world sends it by itself the ground has slowed it to half.
        if (hauled instanceof ServerPlayer player) player.connection.send(new net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket(player.getId(), goes));
        else hauled.hurtMarked = true;
        hauled.fallDistance = 0;
        if (hauled instanceof NpcEntity npc) npc.getNavigation().stop();
    }

    /** Under the Ground: he goes down here. False: nobody there to come up behind. From step {@link TollerHarder#UNDER_FROM} on, once a raid. */
    boolean beginUnder(ServerLevel level) {
        if (level.getDifficulty() == Difficulty.PEACEFUL || act() != TollerAct.TWO) return false;
        List<TollerBlows.Mark<UUID>> marks = new ArrayList<>();
        for (LivingEntity foe : foes(level)) {
            if (foe.distanceToSqr(this) < 30 * 30 && behind(level, foe) != null) marks.add(mark(foe));
        }
        UUID one = blows.pick(marks, isPlayerInReach(level));
        if (one == null) return false;
        meant = one;
        late.clear();
        met.clear();
        under = true;
        change(TollerClip.CHAIN_SINK, false);
        return true;
    }

    private void goesBelow(ServerLevel level) {
        under = false;
        BlockPos spot = meant != null && level.getEntity(meant) instanceof LivingEntity one && canBeMeant(one) ? behind(level, one) : null;
        if (spot == null) {
            comeUp(level);
            return;
        }
        change(TollerClip.CHAIN_BELOW, false);
        entityData.set(DATA_FALL, Optional.of(spot));
    }

    private void below(ServerLevel level, double since) {
        // From the hum on he keeps to that place: whoever moves away from it is safe.
        if (since <= TollerCatch.HUMS && since % 5 == 0 && meant != null && level.getEntity(meant) instanceof LivingEntity one && canBeMeant(one)) {
            BlockPos spot = behind(level, one);
            if (spot != null) entityData.set(DATA_FALL, Optional.of(spot));
        }
        if (since < clip().lasts()) return;
        BlockPos spot = entityData.get(DATA_FALL).orElse(null);
        Vec3 at = fallsAt();
        // Something was built there meanwhile, or its land has gone to sleep.
        if (spot == null || !level.isPositionEntityTicking(spot) || !mayRise(level, spot)) {
            comeUp(level);
            return;
        }
        Entity one = meant == null ? null : level.getEntity(meant);
        float yaw = one == null ? getYRot() : (float) (Mth.atan2(one.getZ() - at.z, one.getX() - at.x) * Mth.RAD_TO_DEG) - 90;
        risesFrom = -1;
        risesAt = null;
        // From here the way is another one.
        if (way != null) way.stop();
        moveTo(at.x, at.y, at.z, yaw, 0);
        setYHeadRot(yaw);
        setYBodyRot(yaw);
        setDeltaMovement(Vec3.ZERO);
        if (march != null) march.forget();
        change(TollerClip.CHAIN_BURST, false);
    }

    private void burst(ServerLevel level, double since) {
        for (LivingEntity foe : foes(level)) {
            if (since != TollerCatch.BURSTS + late.computeIfAbsent(foe.getUUID(), id -> TollerBlows.judgedAfter(delayOf(foe))) || !met.add(foe.getUUID())) continue;
            Vec3 off = foe.position().subtract(position()).multiply(1, 0, 1);
            if (farFrom(foe) > TollerCatch.BURST_WIDE || Math.abs(foe.getY() - getY()) > 2.5 || !isSeenFrom(level, position().add(0, 1, 0), foe)) continue;
            hits(foe, TollerHarder.hurts(TollerCatch.BURST_HURTS, 8, step()), BURST, this, off.lengthSqr() < 0.01 ? Vec3.directionFromRotation(0, getYRot()) : off.normalize(), TollerCatch.BURST_PUSH, TollerCatch.BURST_LIFT);
        }
        if (since >= clip().lasts()) {
            meant = null;
            next(level);
        }
    }

    /** Where he comes up for somebody: behind their back, or as near to it as he fits. Null: nowhere near them. */
    @Nullable
    private BlockPos behind(ServerLevel level, LivingEntity one) {
        Vec3 back = one.position().subtract(Vec3.directionFromRotation(0, one.getYRot()).scale(TollerCatch.BEHIND));
        BlockPos middle = BlockPos.containing(back.x, one.getY() + 0.5, back.z);
        List<BlockPos> spots = new ArrayList<>();
        for (BlockPos at : BlockPos.betweenClosed(middle.offset(-2, -3, -2), middle.offset(2, 1, 2))) {
            double near = Mth.square(at.getX() + 0.5 - one.getX()) + Mth.square(at.getZ() + 0.5 - one.getZ());
            if (near >= 1.4 * 1.4 && near <= 9 && mayRise(level, at)) spots.add(at.immutable());
        }
        spots.sort(java.util.Comparator.comparingDouble(at -> at.distToCenterSqr(back.x, one.getY() + 0.5, back.z)));
        // Asking for the way on is the dear part: the first few are neighbours, and stand for all of them. Where he means to come up already it was asked.
        BlockPos known = clip() == TollerClip.CHAIN_BELOW ? entityData.get(DATA_FALL).orElse(null) : null;
        for (int i = 0; i < Math.min(3, spots.size()); i++) if (way == null || spots.get(i).equals(known) || way.isOnWay(level, spots.get(i))) return spots.get(i);
        return null;
    }

    /** Room for all of him there, dry and harmless. */
    private boolean mayRise(ServerLevel level, BlockPos feet) {
        if (!stands(level, feet) || !isOpen(level, feet) || harms(level, feet)) return false;
        return level.noBlockCollision(this, new AABB(feet.getX() + 0.15, feet.getY() + 0.65, feet.getZ() + 0.15, feet.getX() + 0.85, feet.getY() + 3, feet.getZ() + 0.85));
    }

    private boolean isSeenFrom(ServerLevel level, Vec3 from, LivingEntity one) {
        return level.clip(new ClipContext(from, one.getEyePosition(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
    }

    /** From his middle to the near side of somebody, on the level. */
    private double farFrom(Entity one) {
        double dx = one.getX() - getX(), dz = one.getZ() - getZ();
        return Math.max(0, Math.sqrt(dx * dx + dz * dz) - one.getBbWidth() / 2);
    }

    /** The bell on its chain: each one is asked for when it comes by them, and a slow line later. */
    private void chainBlow(ServerLevel level, double since, TollerClip clip) {
        for (LivingEntity foe : foes(level)) {
            boolean sweeps = clip.second() == TollerClip.CHAIN_SWEEP;
            double falls = sweeps ? Math.ceil(TollerChainBlows.passes(clip.act(), -rightOf(foe, position(), getYRot()))) : TollerChainBlows.falls(clip.act());
            int after = late.computeIfAbsent(foe.getUUID(), id -> TollerBlows.judgedAfter(delayOf(foe)));
            // Asked once each, on the tick it comes by them or the next: who steps into its way far behind it is not met.
            double moment = falls + after;
            if (since >= clip.lasts() && moment > since) {
                if (met.add(foe.getUUID())) owed.add(new Owed(foe.getUUID(), level.getGameTime() + (long) Math.ceil(moment - since), position(), getYRot(), clip));
                continue;
            }
            if (since < moment || since > moment + 1 || !met.add(foe.getUUID())) continue;
            chainMeets(foe, position(), getYRot(), sweeps);
        }
    }

    /** Degrees to his right that somebody is, as he stood and looked then. */
    private static double rightOf(LivingEntity foe, Vec3 from, float yaw) {
        return Mth.wrapDegrees(Mth.atan2(foe.getZ() - from.z, foe.getX() - from.x) * Mth.RAD_TO_DEG - 90 - yaw);
    }

    private void chainMeets(LivingEntity foe, Vec3 from, float looks, boolean sweeps) {
        Vec3 off = foe.position().subtract(from).multiply(1, 0, 1);
        double middle = off.length(), far = Math.max(0, middle - foe.getBbWidth() / 2);
        if (foe.getY() > from.y + 2.4 || foe.getY() + foe.getBbHeight() < from.y - 0.6 || !hasLineOfSight(foe)) return;
        double yaw = rightOf(foe, from, looks) * Mth.DEG_TO_RAD;
        if (sweeps ? !TollerChainBlows.sweepMeets(far, middle)
                : !TollerChainBlows.slamMeets(middle * Math.cos(yaw), middle * Math.sin(yaw), foe.getBbWidth() / 2)) return;
        Vec3 way = middle < 0.01 ? Vec3.directionFromRotation(0, looks) : off.normalize();
        if (sweeps) hits(foe, TollerHarder.hurts(TollerChainBlows.SWEEP_HURTS, 8, step()), SWEEP, this, way, TollerChainBlows.SWEEP_PUSH, TollerChainBlows.SWEEP_LIFT);
        else slams(foe, way);
    }

    /** A few ticks at most, and only for a slow line: the blow is over here, on their screen it is not. */
    private void settlesOwed(ServerLevel level) {
        if (owed.isEmpty()) return;
        long now = level.getGameTime();
        for (Iterator<Owed> all = owed.iterator(); all.hasNext(); ) {
            Owed one = all.next();
            if (now < one.due) continue;
            all.remove();
            if (level.getEntity(one.who) instanceof LivingEntity foe && canBeMeant(foe)) chainMeets(foe, one.from, one.yaw, one.clip.second() == TollerClip.CHAIN_SWEEP);
        }
    }

    /** A shield takes half of it, and all of the throw. */
    private void slams(LivingEntity foe, Vec3 way) {
        DamageSource plain = new DamageSource(level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(SWEEP), this, this);
        if (!foe.isDamageSourceBlocked(plain)) {
            hits(foe, TollerHarder.hurts(TollerChainBlows.SLAM_HURTS, 9, step()), SLAM, this, way, TollerChainBlows.SLAM_PUSH, TollerChainBlows.SLAM_LIFT);
            return;
        }
        level().playSound(null, foe.blockPosition(), net.minecraft.sounds.SoundEvents.SHIELD_BLOCK, net.minecraft.sounds.SoundSource.HOSTILE, 1, 0.8F);
        hits(foe, TollerHarder.hurts(TollerChainBlows.SLAM_HURTS, 9, step()) * TollerChainBlows.SLAM_THROUGH, SLAM, this, way, 0, 0, false);
    }

    private void blow(ServerLevel level, double since, TollerClip clip) {
        boolean chained = clip.act().isChained(), rings = clip.kin() == TollerClip.BOLT;
        int falls = chained ? TollerChainBlows.falls(clip.act()) : TollerBlows.FALLS;
        if (since <= 1) met.clear();
        if (meant != null && level.getEntity(meant) instanceof LivingEntity one && canBeMeant(one) && since < (rings ? falls - TollerBlows.FALLS + TollerBlows.BOLT_AIMED : chained ? TollerChainBlows.aimed(clip.act()) : TollerBlows.AIMED)) {
            aimedAt = one.position().add(0, one.getBbHeight() * 0.6, 0);
            float yaw = (float) (Mth.atan2(aimedAt.z - getZ(), aimedAt.x - getX()) * Mth.RAD_TO_DEG) - 90;
            setYRot(Mth.approachDegrees(getYRot(), yaw, 14));
        }
        if (rings) {
            if (since == falls) TollerBolt.fly(level, this, bellAt(clip.id(), since), aimedAt);
        } else if (chained) chainBlow(level, since, clip);
        else {
            for (LivingEntity foe : foes(level)) {
                // Asked once a blow: were it to change in between, his moment could be skipped.
                if (since == TollerBlows.FALLS + late.computeIfAbsent(foe.getUUID(), id -> TollerBlows.judgedAfter(delayOf(foe))) && staffMeets(foe)) {
                    Vec3 away = foe.position().subtract(position()).multiply(1, 0, 1);
                    hits(foe, TollerHarder.hurts(TollerBlows.STAFF_HURTS, 6, step()), STAFF, this,
                            away.lengthSqr() < 1.0e-4 ? Vec3.directionFromRotation(0, getYRot()) : away.normalize(), TollerBlows.STAFF_PUSH, TollerBlows.STAFF_LIFT);
                }
            }
        }
        if (since >= clip.lasts()) {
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
                && !RaidKidnap.isCaptive(npc) && npc.called() == NpcEntity.NOT_CALLED && !npc.isCursed() && npc.knockedDown() == null && !npc.isPreviewingAnimation();
    }

    /** His blow, or one of the dead who came with him: nobody of the village dies of it ({@code KnockedDown}). */
    public static boolean isBlowOfHis(DamageSource source) {
        return source.getEntity() instanceof Toller || source.getEntity() instanceof Risen;
    }

    /** Hurts and throws them back; a shield held against it stops both. */
    void hits(LivingEntity one, float hurts, ResourceKey<DamageType> how, Entity with, Vec3 way, double push, double lift) {
        // The Wave and the dead hands come of a toll that was missed: one mistake must not feed the next.
        hits(one, hurts, how, with, way, push, lift, how != WAVE && how != GRAVE);
    }

    /** {@code deafens}: a player's ears ring after it ({@link TollerRinging}). */
    private void hits(LivingEntity one, float hurts, ResourceKey<DamageType> how, Entity with, Vec3 way, double push, double lift, boolean deafens) {
        if (level().getDifficulty() == Difficulty.PEACEFUL) return;
        Holder<DamageType> kind = level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(how);
        DamageSource source = one instanceof Player ? new OnPlayer(kind, with, this) : new DamageSource(kind, with, this);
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
        if (!met && one instanceof NpcEntity npc && npc.isShieldRaised() && npc.knockedDown() == null) throwsBack(npc, new Vec3(way.x * ON_SHIELD, 0.12, way.z * ON_SHIELD));
        if (!met || one instanceof NpcEntity npc && (npc.knockedDown() != null || npc.getHealth() <= 1)) return;
        if (deafens && one instanceof ServerPlayer player) deafens(player);
        throwsBack(one, new Vec3(way.x * push, lift, way.z * push));
        if (one instanceof NpcEntity npc && push > 0) guards.thrown(npc);
    }

    /** So hard a defender behind its shield is shoved back by a blow it stops. */
    private static final double ON_SHIELD = 0.4;

    /**
     * His blow on a player counts also within the half second after somebody else's: else one of a Risen's swallowed his, hearts, ringing and all.
     * Only for players, so it is not in the tag files.
     */
    private static final class OnPlayer extends DamageSource {
        OnPlayer(Holder<DamageType> kind, Entity with, Entity by) {
            super(kind, with, by);
        }

        @Override
        public boolean is(TagKey<DamageType> tag) {
            return tag.equals(DamageTypeTags.BYPASSES_COOLDOWN) || super.is(tag);
        }
    }

    /** A blow of his met them: they cannot stop his next toll, or the one that is on. */
    private void deafens(ServerPlayer player) {
        if (raid == null || raid.isOver() || !TollerHarder.rings(step()) || !player.isAlive()) return;
        // The bell that came down on them they may still strike, where it sticks in the ground.
        ringing.hit(player.getUUID(), clip().isToll() && clip() != TollerClip.CHAIN_FALL && !rung);
    }

    /** Whether that player's ears ring by him. */
    public boolean makesRing(Player player) {
        return ringing.rings(player.getUUID());
    }

    /** Once a tick: whose ears are clear again, and everybody near is told whose ring. */
    private void keepsEars(ServerLevel level) {
        if (raid == null || raid.isOver()) ringing.clear();
        if (!clip().isToll() || rung) {
            for (UUID who : ringing.ends()) if (level.getServer().getPlayerList().getPlayer(who) instanceof ServerPlayer player) player.removeEffect(RingingEars.EFFECT);
        }
        CompoundTag whose = new CompoundTag();
        List<Integer> next = new ArrayList<>(), now = new ArrayList<>();
        for (UUID who : ringing.all()) {
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(who);
            if (player == null) continue;
            if (!player.isAlive()) {
                ringing.forget(who);
                continue;
            }
            RingingEars.show(player);
            (ringing.loses(who) ? now : next).add(player.getId());
        }
        if (!next.isEmpty()) whose.putIntArray("next", next);
        if (!now.isEmpty()) whose.putIntArray("now", now);
        if (!whose.equals(entityData.get(DATA_EARS))) entityData.set(DATA_EARS, whose);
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
        if (isRemoved() || !player.isAlive() || player.isSpectator() || player.level() != level()
                || distanceToSqr(player) > BLOW_FAR * BLOW_FAR && player.distanceToSqr(bellPlace()) > BLOW_FAR * BLOW_FAR) return;
        strike(player, clip().isToll() && tollBegan == began(), claimed, true, false);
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
                && strike(player, clip().isToll(), Double.NaN, false, source.getDirectEntity() != player);
    }

    /** {@code told}: the player's own game has shown what comes of it already. {@code flew}: an arrow or the like: it and the toll reach their screen equally late. */
    private boolean strike(ServerPlayer player, boolean ofThisToll, double claimed, boolean told, boolean flew) {
        int teller = told ? player.getId() : -1;
        if (!ofThisToll) {
            if (!clip().isStruck() && !clip().isInGround()) knock(teller);
            return false;
        }
        TollClock.Swing first = swing();
        double delay = TollerDelays.of(player), workedOut = flew ? sinceBegan() : TollClock.shownThere(sinceBegan() + 0.5, delay);
        double moment = TollClock.settle(claimed, workedOut, TollClock.shownThere(reallySinceBegan(), delay));
        TollerWindow window = clip().window();
        if (told && !reaches(player, TollClock.clipTime(window, moment, first))) {
            takesBack(player, claimed, first);
            return false;
        }
        if (lockedOut.contains(player.getUUID()) || ringing.loses(player.getUUID())) {
            knock(teller);
            // Their own game need not know it: an arrow spoilt it, or they have come back since.
            if (told) takesBack(player, claimed, first);
            return false;
        }
        TollClock.Verdict verdict = rung ? TollClock.Verdict.LATE : TollClock.judge(window, moment, first);
        TollerScore.add(player, new TollerScore.Blow(verdict, TollClock.missedBy(window, moment, first), delay, moment - workedOut));
        switch (verdict) {
            case EARLY -> {
                if (clip() == TollerClip.CHAIN_FALL) {
                    knock(teller);
                    if (told) takesBack(player, claimed, first);
                    return true;
                }
                lockedOut.add(player.getUUID());
                // An archer out of his reach is not pushed, but has spoilt the toll for themselves just the same.
                if (distanceToSqr(player) > BLOW_FAR * BLOW_FAR) knock(teller);
                else {
                    shove(player);
                    say(TollerPayloads.Act.SHOVE, teller);
                    if (told && TollClock.judge(act(), claimed, first) != TollClock.Verdict.EARLY)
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
    private void takesBack(ServerPlayer player, double claimed, TollClock.Swing first) {
        TollClock.Verdict shown = TollClock.judge(clip().window(), claimed, first);
        if (shown == TollClock.Verdict.IN || shown == TollClock.Verdict.PERFECT)
            PacketDistributor.sendToPlayer(player, new TollerPayloads.Act(getId(), TollerPayloads.Act.TAKEN_BACK, -1));
    }

    private boolean reaches(ServerPlayer player, double clipTime) {
        Vec3 middle = bellAt(clip().id(), clipTime), eye = player.getEyePosition();
        return TollerMath.distance(eye.x, eye.y, eye.z, middle.x, middle.y, middle.z, TollerMath.BELL_WIDTH, TollerMath.BELL_HEIGHT)
                <= player.entityInteractionRange() + TollerMath.REACH_SPARE;
    }

    private void clang(boolean perfect) {
        wasSecond = false;
        if (act() != TollerAct.THREE) entityData.set(DATA_CRACKS, Math.min(act().isChained() ? 2 * TollerMath.CLANGS : TollerMath.CLANGS, cracks() + 1));
        if (raid != null && !raid.isOver()) raid.stopped(clip(), striker != null && level().getPlayerByUUID(striker) instanceof Player by ? by.getGameProfile().getName() : null);
        clangAt = level().getGameTime();
        clangHealth = getHealth();
        clangPerfect = perfect;
        silence.end("his bell was struck");
        if (perfect && raid != null) raid.clangsPerfectly(this);
        // It ends the round, whatever was still to come of it.
        midWalk = false;
        if (march != null && act() == TollerAct.TWO) march.breakOff();
        meant = null;
        if (level() instanceof ServerLevel level && findVillage(level) != null) calling.wakeAll(village);
        if (raid != null && !raid.isOver() && act() == TollerAct.TWO && raid.goesFurther() && notes() >= TollerMath.CLANGS) {
            goesToBell(true);
            begin(perfect ? TollerClip.CLANG_PERFECT : TollerClip.CLANG, false);
        } else if (raid != null && !raid.isOver() && act() != TollerAct.THREE && notes() >= TollerMath.CLANGS && level() instanceof ServerLevel level) {
            if (act() == TollerAct.ONE && raid.goesFurther()) {
                tearsOff(false);
                return;
            }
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

    /** A blow on him, not the bell: he flinches. In his later raids it costs him health as well, little but for the moments after a CLANG; nobody can kill him with it. */
    @Override
    public boolean hurt(DamageSource source, float amount) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return super.hurt(source, amount);
        if (level().isClientSide || isRemoved() || source.getEntity() == null) return false;
        // A defender's blow neither waits for a player's nor takes the player's away; how often each of them strikes is its own business.
        boolean more = false;
        if (!(source.getEntity() instanceof NpcEntity)) {
            // As with every creature: a harder blow so soon after another counts for what it is harder, or one snowball took a friend's blow away.
            if (invulnerableTime > 0) {
                if (amount <= flinched) return false;
                float before = flinched;
                flinched = amount;
                amount -= before;
                more = true;
            } else if (amount > 0) {
                invulnerableTime = FLINCH;
                flinched = amount;
            }
        }
        if (raid != null && !raid.isOver() && raid.goesFurther() && !clip().isTear() && !clip().isKnelt()) {
            double since = clangAt == 0 ? -1 : level().getGameTime() - clangAt;
            float hurts = TollerRules.hurt(amount, since, TollerRules.reels(act(), clangPerfect), source.getEntity() instanceof Player);
            float left = act() == TollerAct.THREE ? ThirdRules.left(getHealth(), hurts, since, clangHealth, getMaxHealth(), clangPerfect) : TollerRules.left(getHealth(), getMaxHealth(), hurts, act(), since);
            // Never dead: at nothing he kneels, and only the village's bell ends him.
            setHealth(Math.max(1, left));
            if (left <= 0 && level() instanceof ServerLevel level) kneels(level);
        }
        // Several defenders at once: red now and then, not all the time.
        if (!(source.getEntity() instanceof NpcEntity) && !more || tickCount - redAt >= 20) {
            redAt = tickCount;
            level().broadcastDamageEvent(this, source);
        }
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
        tag.putInt("swing", swing().ordinal());
        tag.putInt("comes", entityData.get(DATA_COMES));
        tag.putString("opens", order.opens().name());
        tag.putBoolean("wasSecond", wasSecond);
        tag.putBoolean("wasFake", wasFake);
        tag.putBoolean("wasUnder", wasUnder);
        tag.putLong("into", now - began());
        tag.putInt("cracks", cracks());
        tag.putInt("hush", silence.left());
        tag.putInt("rangTolls", tolls());
        tag.putBoolean("toBell", toBell);
        tag.putBoolean("answered", answered);
        tag.putFloat("bellYaw", bellYaw);
        if (theirBell != null) tag.put("tolledBell", NbtUtils.writeBlockPos(theirBell));
        tag.putInt("guardsFor", Math.max(0, guardsUntil - tickCount));
        tag.putBoolean("tolled", tolled);
        tag.putDouble("mostHealth", getMaxHealth());
        tag.putFloat("health", getHealth());
        if (clangAt != 0) {
            tag.putLong("sinceClang", now - clangAt);
            tag.putFloat("clangHealth", clangHealth);
            tag.putBoolean("clangPerfect", clangPerfect);
        }
        tag.putBoolean("rung", rung);
        tag.putBoolean("leaves", leaves);
        tag.putBoolean("under", under);
        tag.put("lockedOut", ids(lockedOut));
        tag.put("earsNext", ids(ringing.next()));
        tag.put("earsLast", ids(ringing.last()));
        tag.putBoolean("earsOver", ringing.isOver());
        if (march != null) {
            tag.putLong("marched", now - march.start());
            tag.putIntArray("pace", march.state());
            tag.putBoolean("midWalk", midWalk);
            if (lastChain != null) tag.putInt("lastChain", lastChain.ordinal());
        }
        if (striker != null) tag.putUUID("striker", striker);
        if (meant != null) tag.putUUID("meant", meant);
        tag.putDouble("aimX", aimedAt.x);
        tag.putDouble("aimY", aimedAt.y);
        tag.putDouble("aimZ", aimedAt.z);
        TollerBlows.State struck = blows.state();
        if (struck.last() instanceof UUID last) {
            tag.putUUID("struckAt", last);
            tag.putInt("struckRunning", struck.running());
            tag.putBoolean("struckDefender", struck.atDefender());
            if (struck.lastPlayer() instanceof UUID player) tag.putUUID("struckPlayer", player);
        }
        if (order.last() != null) {
            tag.putString("lastToll", order.last().name());
            tag.putInt("alike", order.alike());
            tag.putIntArray("tolls", order.counts());
        }
        entityData.get(DATA_FALL).ifPresent(spot -> tag.put("fallsAt", NbtUtils.writeBlockPos(spot)));
        if (staffAt != null) {
            tag.putDouble("staffX", staffAt.x);
            tag.putDouble("staffY", staffAt.y);
            tag.putDouble("staffZ", staffAt.z);
            tag.putFloat("staffYaw", staffYaw);
            tag.putBoolean("staffOwn", staffOwn);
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
        change(clipNamed(tag.getString("clip")), SWINGS[Math.floorMod(tag.getInt("swing"), SWINGS.length)]);
        entityData.set(DATA_MOVE, now - into << 8 | entityData.get(DATA_MOVE) & 255);
        begunAt = System.nanoTime() - into * 50_000_000L;
        guardsUntil = tag.getInt("guardsFor");
        entityData.set(DATA_TOLLS, tag.getInt("rangTolls"));
        toBell = tag.getBoolean("toBell");
        entityData.set(DATA_COMES, tag.getInt("comes"));
        if (tag.contains("opens")) order.opens(TollerClip.valueOf(tag.getString("opens")));
        wasSecond = tag.getBoolean("wasSecond");
        wasFake = tag.getBoolean("wasFake");
        wasUnder = tag.getBoolean("wasUnder");
        answered = tag.getBoolean("answered");
        bellYaw = tag.getFloat("bellYaw");
        theirBell = NbtUtils.readBlockPos(tag, "tolledBell").orElse(null);
        silence.goOn(tag.getInt("hush"));
        if (tag.contains("mostHealth")) {
            hasHealth(tag.getDouble("mostHealth"));
            setHealth(tag.getFloat("health"));
        }
        clangAt = tag.contains("sinceClang") ? now - tag.getLong("sinceClang") : 0;
        clangHealth = tag.getFloat("clangHealth");
        clangPerfect = tag.getBoolean("clangPerfect");
        tolled = tag.getBoolean("tolled");
        rung = tag.getBoolean("rung");
        leaves = tag.getBoolean("leaves");
        under = tag.getBoolean("under");
        NbtUtils.readBlockPos(tag, "fallsAt").ifPresent(spot -> entityData.set(DATA_FALL, Optional.of(spot)));
        lockedOut.addAll(ids(tag, "lockedOut"));
        // A raid saved before ears could ring has none of the three: then nobody's do.
        ringing.goOn(ids(tag, "earsNext"), ids(tag, "earsLast"), !tag.contains("earsOver") || tag.getBoolean("earsOver"));
        if (tag.contains("marched")) {
            way = new TollerWalk(this, village);
            way.setStep(raid.pace(act()));
            march = new TollerPace(now - tag.getLong("marched"), act());
            int[] pace = tag.getIntArray("pace");
            if (pace.length >= 2) march.goOn(pace[0], pace[1], pace.length > 2 ? pace[2] : 0, pace.length > 3 && pace[3] != 0);
            midWalk = tag.getBoolean("midWalk");
            lastChain = tag.contains("lastChain") ? TollerClip.byIndex(tag.getInt("lastChain")) : null;
            entityData.set(DATA_BEAT, march.start());
        }
        striker = tag.hasUUID("striker") ? tag.getUUID("striker") : null;
        meant = tag.hasUUID("meant") ? tag.getUUID("meant") : null;
        aimedAt = new Vec3(tag.getDouble("aimX"), tag.getDouble("aimY"), tag.getDouble("aimZ"));
        if (tag.hasUUID("struckAt")) {
            blows.goOn(new TollerBlows.State(tag.getUUID("struckAt"), tag.getInt("struckRunning"), tag.getBoolean("struckDefender"), tag.hasUUID("struckPlayer") ? tag.getUUID("struckPlayer") : null));
        }
        if (tag.contains("lastToll")) order.goOn(clipNamed(tag.getString("lastToll")), tag.getInt("alike"), tag.getIntArray("tolls"));
        if (tag.contains("staffX")) {
            staffAt = new Vec3(tag.getDouble("staffX"), tag.getDouble("staffY"), tag.getDouble("staffZ"));
            staffYaw = tag.getFloat("staffYaw");
            staffOwn = tag.getBoolean("staffOwn");
        }
        guards.goOn(tag.getCompound("guards"));
    }

    private static ListTag ids(Set<UUID> all) {
        ListTag tag = new ListTag();
        for (UUID id : all) tag.add(NbtUtils.createUUID(id));
        return tag;
    }

    private static Set<UUID> ids(CompoundTag tag, String name) {
        Set<UUID> all = new HashSet<>();
        for (Tag id : tag.getList(name, Tag.TAG_INT_ARRAY)) all.add(NbtUtils.loadUUID(id));
        return all;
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
        if (level() instanceof ServerLevel level) filmIsOver(level);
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

    /** The staff and the bell stand out of his box; on its chain the bell flies far. */
    @Override
    public AABB getBoundingBoxForCulling() {
        Vec3 spot = fallsAt();
        if (clip() == TollerClip.CHAIN_CATCH) return getBoundingBox().inflate(TollerCatch.FAR, 8, TollerCatch.FAR);
        if (spot != null) return getBoundingBox().inflate(4, 3, 4).minmax(new AABB(spot, spot.add(0, TollerFall.HIGH + 2, 0)).inflate(1));
        return act().isChained() ? getBoundingBox().inflate(6.5, 4, 6.5) : getBoundingBox().inflate(1.6, 1.0, 1.6);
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
