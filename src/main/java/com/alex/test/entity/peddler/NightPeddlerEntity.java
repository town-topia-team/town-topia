package com.alex.test.entity.peddler;

import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.ui.PeddlerMenu;
import com.alex.test.village.AStarPathfinder;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.RouteRules;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.visitors.NightPeddlerState;
import com.alex.test.village.visitors.PeddlerShop;
import com.alex.test.village.walk.OwnNavigation;
import com.alex.test.village.walk.WalkMind;
import com.alex.test.village.walk.WalkRules;
import it.unimi.dsi.fastutil.longs.Long2IntMap;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The Night Peddler (docs/features/visitors/2026-12-19-night-peddler.plan.md): a hooded stranger who comes some nights,
 * walks to a dark spot at the village edge, sits on his blanket and sells what the merchant won't. A guard who sees him
 * sends him running; he leaves before dawn anyway. When the village's own people dealt with him its next merchant pays
 * less, and a sour peddler may sell the village's whereabouts to raiders (the next raid a day sooner), unless a player
 * from elsewhere sent him off. Not a villager: a plain mob with
 * his own model ({@code client.NightPeddlerRenderer}); {@link NightPeddlerSpawner} brings him.
 */
public class NightPeddlerEntity extends PathfinderMob implements GeoEntity {

    public enum State { ARRIVING, SITTING, LEAVING }

    private static final EntityDataAccessor<Integer> DATA_STATE =
            SynchedEntityData.defineId(NightPeddlerEntity.class, EntityDataSerializers.INT);
    /** He has sat a while (sit_down is over): a client that only now sees him starts the sit loop, not sit_down. */
    private static final EntityDataAccessor<Boolean> DATA_SEATED =
            SynchedEntityData.defineId(NightPeddlerEntity.class, EntityDataSerializers.BOOLEAN);
    /** What lies on his blanket: one of each ware he still has, empty where one is sold out (12-21, {@link #showWares}). */
    private static final List<EntityDataAccessor<ItemStack>> DATA_WARES = List.of(wareSpot(), wareSpot(), wareSpot(), wareSpot());

    private static EntityDataAccessor<ItemStack> wareSpot() {
        return SynchedEntityData.defineId(NightPeddlerEntity.class, EntityDataSerializers.ITEM_STACK);
    }

    /** Players this near get his whisper once (blocks). */
    static final double WHISPER = 32;
    /** A guard this near with a clear view sends him off (blocks). */
    public static final double GUARD_SEES = 12;
    /** Walking to his spot longer than this (60 s): he sits where he is. */
    static final int ARRIVE_LIMIT = 1200;
    /** Running away longer than this (25 s), or far enough: gone. */
    static final int LEAVE_LIMIT = 500;

    private final AnimatableInstanceCache cache = GeckoLibUtil.createInstanceCache(this);

    @Nullable private UUID villageId;
    @Nullable private BlockPos spot;
    /** Exactly where he sat (on a path or slab his feet are above the block's bottom); saved. */
    @Nullable private Vec3 seat;
    @Nullable private BlockPos away;
    /** The day number (dayTime / 24000) of the night he came; -1 unknown (older saves). */
    private long visitDay = -1;
    /** Looked once after he is loaded: a visit left over from an earlier night ends at once. */
    private boolean staleChecked;
    private List<PeddlerShop.Ware> wares = new ArrayList<>();
    private int purse;
    /** Emeralds players paid him tonight. */
    private int spent;
    private boolean dealt, chased, ended;
    /** One of the village's own people bought from him or sold to him tonight: the next merchant hears of it. */
    private boolean memberDealt;
    /** A player from elsewhere hit him and sent him off: he leaves without telling raiders anything. */
    private boolean outsiderSentAway;
    /** Brought by the command: stays by day until sent off. */
    private boolean test;
    private int stateTicks, nextBeat = 200;
    /** Times a guard saw him tonight, and ticks left before a guard can count again (12-21). */
    private int sightings, sightGrace;
    /** Ticks left of his stand_up clip (20): he grabs his bundle before he runs. */
    private int standing;
    private final Set<UUID> whispered = new HashSet<>();
    /** Players a villager already told where he sits, this visit. */
    private final Set<UUID> tipped = new HashSet<>();
    /** Where he sits in the village's words ("by the Kitchen"), worked out once when he sits; not saved. */
    @Nullable private Component hint;

    /** His speed attribute; a mob's ground speed grows with the square of attribute x multiplier. */
    static final double BASE_SPEED = 0.25;
    /**
     * Walk and run multipliers: about 2 and 6 blocks a second (live: /villager peddler speed). The run was 1.05 (4 blocks a
     * second, the pace his run clip is keyed for) until 12-21; user: too slow, about a villager's walk. Now 50% faster
     * (speed grows with the square, so 1.05 x sqrt 1.5), and the run clip plays faster to match ({@link #runClipSpeed}).
     */
    public static double walkSpeed = 0.75, runSpeed = 1.29;
    /** The run multiplier his run clip is keyed for (4 blocks a second). */
    static final double RUN_KEYED = 1.05;

    /** How much faster than keyed the run clip plays while he leaves: his pace over the clip's, so the feet keep up. */
    static double runClipSpeed() { return Math.pow(runSpeed / RUN_KEYED, 2); }

    public NightPeddlerEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    /** He opens no door and climbs nothing, and where no way leads right there he goes as near as he gets. */
    private static final WalkRules WALKS = new WalkRules(new WalkMind.Habits(20, 8, 8, 3, 1.5, 3, 2, 0, 60, 60), graph -> RouteRules.OPENS_NOTHING).asNearAsItGets(6000);

    /** By the village's map and small ones of the ground round it, as everybody (12-30). */
    @Override
    protected PathNavigation createNavigation(Level level) {
        return new OwnNavigation(this, level, () -> level() instanceof ServerLevel server && village(server) instanceof VillageManager village && !village.isAwaitingInitialize() ? village : null, walk -> WALKS) {
            @Override protected boolean walksOurWay() { return WalkFeel.ownWalkPeddler; }
        };
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes().add(Attributes.MAX_HEALTH, 20.0).add(Attributes.MOVEMENT_SPEED, BASE_SPEED)
                .add(Attributes.FOLLOW_RANGE, 48.0);                // his walk in and run off are 14-28 blocks: plan that far
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new net.minecraft.world.entity.ai.goal.FloatGoal(this));   // he swims, never sinks
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_STATE, State.ARRIVING.ordinal());
        builder.define(DATA_SEATED, false);
        for (EntityDataAccessor<ItemStack> spot : DATA_WARES) builder.define(spot, ItemStack.EMPTY);
    }

    public State state() { return State.values()[Math.floorMod(entityData.get(DATA_STATE), State.values().length)]; }

    private void setState(State s) {
        if (state() == s) return;
        entityData.set(DATA_STATE, s.ordinal());
        entityData.set(DATA_SEATED, false);
        stateTicks = 0;
    }

    /** Set up by the spawner: his village, the dark spot he walks to, tonight's wares and purse. */
    public void begin(ServerLevel level, VillageManager village, BlockPos spot) {
        this.villageId = village.getVillageId();
        this.spot = spot;
        this.visitDay = level.getDayTime() / 24000L;
        this.staleChecked = true;
        this.wares = new ArrayList<>(PeddlerShop.roll(level, getRandom()));
        this.purse = PeddlerWares.purse(getRandom()::nextInt);
        showWares();
        setState(State.ARRIVING);
    }

    public void setTest(boolean test) { this.test = test; }

    /** For {@code /villager peddler info}. */
    public String describe() {
        StringBuilder sb = new StringBuilder(state().name().toLowerCase(java.util.Locale.ROOT) + ", purse " + purse
                + ", players spent " + spent + (dealt ? ", dealt with" : "") + (test ? ", test (stays by day)" : "") + ". Wares:");
        for (var w : wares) sb.append(' ').append(w.lot.getHoverName().getString()).append(" ").append(w.price).append("e x").append(w.left);
        return sb.toString();
    }

    public List<PeddlerShop.Ware> wares() { return wares; }

    /** Lays what he still has on the blanket for everyone who sees him. Server side, after any change to {@link #wares}. */
    public void showWares() {
        for (int i = 0; i < DATA_WARES.size(); i++) {
            PeddlerShop.Ware w = i < wares.size() ? wares.get(i) : null;
            ItemStack show = w == null || w.left <= 0 ? ItemStack.EMPTY : w.lot.copyWithCount(1);
            // an item stack set again always counts as changed (it has no equals): only a real change is sent
            if (!ItemStack.matches(show, shownWare(i))) entityData.set(DATA_WARES.get(i), show);
        }
    }

    /** What lies on spot {@code i} (0 to 3) of his blanket, on both sides; empty: sold out, or no ware there. */
    public ItemStack shownWare(int i) { return entityData.get(DATA_WARES.get(i)); }

    public int purse() { return purse; }
    @Nullable public UUID villageId() { return villageId; }
    public boolean open() { return state() == State.SITTING && isAlive(); }
    /** Has sat down (his sit_down clip is over), on both sides; stays true once he gets up to leave. */
    public boolean isSeated() { return entityData.get(DATA_SEATED); }

    /**
     * A player bought for {@code price} (he notes it), or sold to him for {@code paid}; {@code member}: one of the
     * village's own people ({@link #belongsHere}), whose dealing alone starts the rumour.
     */
    public void noteBought(int price, boolean member) {
        spent += price;
        purse += price;                                    // his to buy with again (12-21), like the merchant's
        dealt = true;
        if (member) memberDealt = true;
    }

    public void notePaid(int paid, boolean member) {
        purse = Math.max(0, purse - paid);
        dealt = true;
        if (member) memberDealt = true;
    }

    /** Whether this player is one of his village's own people (VillageClaims.belongsTo); anyone when he has no village. */
    public boolean belongsHere(ServerPlayer player) {
        VillageManager village = village(player.serverLevel());
        return village == null || com.alex.test.village.claims.VillageClaims.belongsTo(player, village);
    }

    // ---------------------------------------------------------------- his night

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level)) {
            hearCrow();
            return;
        }
        if (!staleChecked) {
            staleChecked = true;
            long today = level.getDayTime() / 24000L;
            if (visitDay < 0) visitDay = today;                // an older save: count it as tonight's
            else if (!test && (today != visitDay || !isDarkNight(level))) {
                finish(level);                                 // a visit left from an earlier night: word gets round, he is gone
                discard();
                return;
            }
        }
        stateTicks++;
        if (sightGrace > 0) sightGrace--;
        switch (state()) {
            case ARRIVING -> arrive(level);
            case SITTING -> sit(level);
            case LEAVING -> leave(level);
        }
    }

    /** Ticks his sit_down clip (1.5 s) and the blend into it take: he reacts to nothing before it is over. */
    static final int SIT_DOWN_TICKS = 36;
    /** He stands a moment where he appeared before he sits (when he could not be brought in from further out). */
    static final int MIN_ARRIVE = 20;

    private void arrive(ServerLevel level) {
        if (spot == null) spot = blockPosition();
        if (!test && !isDarkNight(level)) {
            goAway(level);
            return;
        }
        if (stateTicks % 20 == 0 && spottedByGuard(level, false)) return;   // seen too often: he turns and runs
        double d = Vec3.atBottomCenterOf(spot).distanceToSqr(position());
        if ((d < 1.4 * 1.4 && stateTicks >= MIN_ARRIVE) || stateTicks > ARRIVE_LIMIT) {
            getNavigation().stop();
            spot = blockPosition();
            seat = position();                                 // his exact height: on a path or slab he must not sink in
            setState(State.SITTING);
            setYRot(yBodyRot);                               // he sits the way he walked in: no swing with his blanket
            return;
        }
        if (stateTicks % 40 == 1) {
            if (!WalkFeel.ownWalkPeddler) com.alex.test.village.VanillaNavCount.note(com.alex.test.village.VanillaNavCount.Site.PEDDLER, this);
            getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, walkSpeed);
        }
    }

    private void sit(ServerLevel level) {
        getNavigation().stop();
        setDeltaMovement(0, getDeltaMovement().y, 0);
        if (seat == null) seat = position();
        if (position().distanceToSqr(seat) > 0.5) moveTo(seat.x, seat.y, seat.z, getYRot(), 0);
        yBodyRot = getYRot();
        if (stateTicks == SIT_DOWN_TICKS) entityData.set(DATA_SEATED, true);
        Player near = level.getNearestPlayer(this, 8);
        if (near != null) getLookControl().setLookAt(near, 30, 30);
        // the whisper, once to each player who comes within earshot
        if (stateTicks % 20 == 0) for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.distanceToSqr(this) > WHISPER * WHISPER || !whispered.add(p.getUUID())) continue;
            p.sendSystemMessage(Tr.c("chat.dynamicvillages.peddler.whisper",
                    "A whisper from the dark: \"Psst... over here. Wares the merchant won't carry.\"")
                    .withStyle(ChatFormatting.DARK_PURPLE, ChatFormatting.ITALIC));
        }
        if (stateTicks >= TIP_AFTER && stateTicks % 40 == 0) tipPlayers(level);
        // now and then: beckon whoever stands off, or a nervous look round
        if (--nextBeat <= 0) {
            Player watcher = level.getNearestPlayer(this, 12);
            if (watcher != null && watcher.distanceToSqr(this) > 9) triggerAnim("beat", "beckon");
            else triggerAnim("beat", "glance");
            nextBeat = 300 + getRandom().nextInt(300);
        }
        // nothing sends him off before sit_down is over: he would sit and jump straight back up
        if (stateTicks >= SIT_DOWN_TICKS && stateTicks % CHIME_EVERY == 0
                && level.getNearestPlayer(this, CHIME_QUIET_NEAR) == null)
            level.playSound(null, getX(), getY() + 1, getZ(), net.minecraft.sounds.SoundEvents.AMETHYST_BLOCK_CHIME,
                    net.minecraft.sounds.SoundSource.NEUTRAL, CHIME_VOLUME, 0.7F + getRandom().nextFloat() * 0.2F);
        if (stateTicks >= SIT_DOWN_TICKS && stateTicks % 20 == 0) {
            crowWarns(level);
            if (spottedByGuard(level, true)) return;
            if ((!test && !isDarkNight(level)) || raidOn(level)) goAway(level);
        }
    }

    /** A guard's sighting he shrugs off; on this one he packs up (12-21, user: "once or twice before he packs and leaves"). */
    static final int SIGHTINGS_TO_LEAVE = 3;
    /** After a sighting no guard counts for this long (30 s): the guard walks on, he keeps his head down. */
    static final int SIGHTING_GRACE = 600;
    /** While sitting, a quiet chime from his bundle every 8 s, heard about 24 blocks off (16 x volume), so players can follow it. */
    static final int CHIME_EVERY = 160;
    static final float CHIME_VOLUME = 1.5F;
    /** No chime with a player this near (blocks): they found him. */
    static final double CHIME_QUIET_NEAR = 5;

    /** A guard sees him (not within the grace): true when that was once too often and he is off. */
    private boolean spottedByGuard(ServerLevel level, boolean seated) {
        if (sightGrace > 0 || !guardSees(level)) return false;
        sightings++;
        if (sightings >= SIGHTINGS_TO_LEAVE) {
            chasedOff(level);
            return true;
        }
        sightGrace = SIGHTING_GRACE;
        if (seated) {
            triggerAnim("beat", "glance");
            nextBeat = Math.max(nextBeat, 100);
        }
        tellNear(level, (sightings == SIGHTINGS_TO_LEAVE - 1
                ? Tr.c("chat.dynamicvillages.peddler.spotted_again",
                        "A guard looks toward the Night Peddler again. He is getting nervous: one more and he is gone.")
                : Tr.c("chat.dynamicvillages.peddler.spotted",
                        "A guard glances toward the Night Peddler. He pulls his hood low and keeps very still..."))
                .withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        return false;
    }

    // ---------------------------------------------------------------- his crow (drawn by client.PeddlerCrow, 12-21)

    /** The crow caws when a guard comes this near (blocks): before he can see its master from {@link #GUARD_SEES}. */
    static final double CROW_WARNS = 20;
    /** Twice for one guard hanging about, this far apart (12 s); quiet then until they are gone and one comes again. */
    static final int WARNINGS_A_GUARD = 2, WARNING_EVERY = 240;
    /** Entity event: the crow caws (Minecraft's own numbers stay under 70). */
    private static final byte EVENT_CAW = 100;
    /** A warning is two caws, this many ticks each. */
    public static final int CAW_BEAT = 14, CAW_TICKS = 2 * CAW_BEAT;

    private int warnings, warnWait;
    /** Client only: the tick its last warning began; -1 none yet. */
    private int cawedAt = -1;

    /** Every 20 ticks while he sits. */
    private void crowWarns(ServerLevel level) {
        if (warnWait > 0) warnWait -= 20;
        if (!guardNear(level, CROW_WARNS, false)) {
            warnings = 0;
            return;
        }
        if (warnWait > 0 || warnings >= WARNINGS_A_GUARD) return;
        warnings++;
        warnWait = WARNING_EVERY;
        level.broadcastEntityEvent(this, EVENT_CAW);
    }

    @Override
    public void handleEntityEvent(byte id) {
        if (id == EVENT_CAW) cawedAt = tickCount;
        else super.handleEntityEvent(id);
    }

    /** Client only: ticks since the crow began to caw (a big number: not lately). */
    public int cawedAgo() { return cawedAt < 0 ? Integer.MAX_VALUE / 2 : tickCount - cawedAt; }

    /** Client only: the two caws, played here and not by its drawing, so a player looking away hears them too. */
    private void hearCrow() {
        if (!com.alex.test.entity.merchant.MerchantPetSettings.enabled) return;     // no crow shown, no caw
        int ago = cawedAgo();
        if (ago == 1 || ago == 1 + CAW_BEAT)
            level().playLocalSound(getX(), getY() + 0.5, getZ(), com.alex.test.ModSounds.PEDDLER_CROW.get(),
                    net.minecraft.sounds.SoundSource.NEUTRAL, 1.0F, 0.95F + getRandom().nextFloat() * 0.1F, false);
    }

    private void chasedOff(ServerLevel level) {
        chased = true;
        tellNear(level, Tr.c("chat.dynamicvillages.peddler.chased",
                "A guard spotted the Night Peddler. He grabs his bundle and runs into the dark!"));
        goAway(level);
    }

    private void leave(ServerLevel level) {
        if (away == null) away = runsTo(level);
        if (standing > 0) {
            standing--;
            stateTicks = 0;
            getNavigation().stop();
            return;
        }
        if (stateTicks % 20 == 1) {
            if (!WalkFeel.ownWalkPeddler) com.alex.test.village.VanillaNavCount.note(com.alex.test.village.VanillaNavCount.Site.PEDDLER, this);
            boolean runs = getNavigation().moveTo(away.getX() + 0.5, away.getY(), away.getZ() + 0.5, runSpeed);
            // No way there, or the ground out there is still being looked at: straight off, never into fire or down a cliff.
            if (!runs && getNavigation() instanceof OwnNavigation own && !own.isWading()) own.wadeTo(Vec3.atBottomCenterOf(away), runSpeed, 0);
        }
        boolean far = Vec3.atBottomCenterOf(away).distanceToSqr(position()) < 9;
        boolean unseen = stateTicks > 100 && level.getNearestPlayer(this, 24) == null;
        if (far || unseen || stateTicks > LEAVE_LIMIT) {
            finish(level);
            discard();
        }
    }

    /** He packs up and goes (guards, dawn, a raid, someone hurt him). */
    public void goAway(ServerLevel level) {
        if (state() == State.LEAVING) return;
        if (state() == State.SITTING) {
            triggerAnim("beat", "stand_up");
            standing = 20;
        }
        away = runsTo(level);
        setState(State.LEAVING);
    }

    /** The night's consequences, once: word gets round, raiders may hear of the village. */
    private void finish(ServerLevel level) {
        if (ended) return;
        ended = true;
        if (test) return;                                     // brought by the command: no rumour, diary or raiders
        VillageManager village = village(level);
        if (village == null) return;
        long day = visitDay >= 0 ? visitDay : level.getDayTime() / 24000L;
        NightPeddlerState.get(level.getServer()).visitEnded(village.getVillageId(), day, dealt, memberDealt, chased);
        com.alex.test.village.brain.DiaryNews.onPeddler(village, level, spot != null ? spot : blockPosition(),
                chased ? "PEDDLER_CHASED" : dealt ? "PEDDLER_TRADED" : "PEDDLER_SEEN");
    }

    @Override
    public void remove(RemovalReason reason) {
        if (level() instanceof ServerLevel level && reason.shouldDestroy()) finish(level);
        super.remove(reason);
    }

    @Override
    public boolean hurt(DamageSource source, float amount) {
        boolean wasLeaving = state() == State.LEAVING;
        boolean hurt = super.hurt(source, amount);
        if (hurt && level() instanceof ServerLevel level) {
            // The hit that sends him off decides: one from a player from elsewhere brings no raiders.
            if (!wasLeaving && !ended && source.getEntity() instanceof ServerPlayer player && !belongsHere(player))
                outsiderSentAway = true;
            goAway(level);                                                    // he runs, he never fights
        }
        return hurt;
    }

    private boolean guardSees(ServerLevel level) { return guardNear(level, GUARD_SEES, true); }

    /** A guard who is up within {@code reach} blocks ({@code inSight}: with a clear view of him). */
    private boolean guardNear(ServerLevel level, double reach, boolean inSight) {
        for (NpcEntity npc : level.getEntitiesOfClass(NpcEntity.class, getBoundingBox().inflate(reach),
                n -> n.isAlive() && !n.isSleeping() && n.getProfession().isGuardLike())) {
            if (npc.distanceToSqr(this) <= reach * reach && (!inSight || npc.hasLineOfSight(this))) return true;
        }
        return false;
    }

    private boolean raidOn(ServerLevel level) {
        VillageManager v = village(level);
        return v != null && v.raids().isBusy();
    }

    /** From sunset (12000: players can sleep from 12542, so he must come before that) ... */
    public static final long DUSK = 12000;
    /** ... to a little before dawn. */
    public static final long DAWN = 22800;

    /** Night: from {@link #DUSK} to {@link #DAWN}. */
    public static boolean isDarkNight(ServerLevel level) {
        long t = Math.floorMod(level.getDayTime(), 24000L);
        return t >= DUSK && t < DAWN;
    }

    @Nullable
    private VillageManager village(ServerLevel level) {
        return villageId == null ? null : VillageManagerRegistry.get(level.getServer()).get(villageId);
    }

    // ---------------------------------------------------------------- word gets round

    /** He has sat this long (10 s) before the villagers talk. */
    static final int TIP_AFTER = 200;
    /** With no villager up near a player this much longer (20 s), a voice from a window tells them instead. */
    static final int TIP_WINDOW_AFTER = 400;
    /** A building this near his spot (blocks) is the one they name; else the village edge. */
    static final double NAMED_NEAR = 24;
    /** A player this near the village's middle (blocks) can be told. */
    static final double TIP_VILLAGE = 96;
    /** The villager who tells must be this near the player (blocks). */
    static final double TIP_TELLER = 24;

    /**
     * Villagers who are up and about tell players in the village where he sits ("by the Kitchen", "by the houses on
     * the east side", "at the north edge"), once per player a visit. Guards never do (they'd chase him), nor anyone asleep.
     * A player already within his whisper hears him anyway and is not told.
     */
    private void tipPlayers(ServerLevel level) {
        VillageManager v = village(level);
        BlockPos gate = v == null ? null : v.getVisitorGatheringSpot();
        if (gate == null) return;
        if (hint == null) hint = hint(v, gate);
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || tipped.contains(p.getUUID()) || p.distanceToSqr(this) <= WHISPER * WHISPER
                    || p.distanceToSqr(Vec3.atCenterOf(gate)) > TIP_VILLAGE * TIP_VILLAGE) continue;
            com.alex.test.village.VillagerModel teller = null;
            double best = TIP_TELLER * TIP_TELLER;
            for (com.alex.test.village.VillagerModel m : List.copyOf(v.getVillagers())) {
                com.alex.test.entity.NpcEntity npc = m.puppet();
                if (npc == null || !npc.isAlive() || npc.isSleeping() || npc.level() != level || npc.isBaby()
                        || npc.getProfession().isGuardLike()) continue;
                double d = npc.distanceToSqr(p);
                if (d < best) {
                    best = d;
                    teller = m;
                }
            }
            if (teller == null && stateTicks < TIP_AFTER + TIP_WINDOW_AFTER) continue;
            tipped.add(p.getUUID());
            // nobody up near the player (everyone asleep): a voice from a dark window tells them all the same (12-21)
            p.sendSystemMessage((teller != null
                    ? Tr.c("chat.dynamicvillages.peddler.tip",
                            "%1$s whispers: \"There's a hooded stranger sitting %2$s. Don't tell the guards I told you.\"",
                            teller.name(), hint)
                    : Tr.c("chat.dynamicvillages.peddler.tip_window",
                            "A voice from a dark window whispers: \"There's a hooded stranger sitting %s. Don't tell the guards.\"",
                            hint)).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
    }

    /** "by the Kitchen", "by the houses on the east side" or "at the north edge of the village". */
    private Component hint(VillageManager v, BlockPos gate) {
        com.alex.test.village.building.Building nearest = null;
        double best = NAMED_NEAR * NAMED_NEAR;
        for (com.alex.test.village.building.Building b : List.copyOf(v.getBuildings())) {
            BlockPos at = b.getDoorPos() != null ? b.getDoorPos() : b.getItemFramePos();
            if (at == null || !b.isValid()) continue;
            double d = at.distSqr(blockPosition());
            if (d < best) {
                best = d;
                nearest = b;
            }
        }
        Component side = compass(gate);
        if (nearest instanceof com.alex.test.village.building.HouseBuilding)
            return Tr.c("chat.dynamicvillages.peddler.tip.houses", "by the houses on the %s side", side);
        if (nearest != null)
            return Tr.c("chat.dynamicvillages.peddler.tip.building", "by the %s",
                    VillageManager.buildingName(nearest));
        return Tr.c("chat.dynamicvillages.peddler.tip.edge", "at the %s edge of the village", side);
    }

    /** Which way he is from the village's middle, in eight words. */
    private Component compass(BlockPos gate) {
        double dx = getX() - (gate.getX() + 0.5), dz = getZ() - (gate.getZ() + 0.5);
        int sector = Math.floorMod((int) Math.round(Math.atan2(dx, -dz) / (Math.PI / 4)), 8);   // 0 north, clockwise
        return switch (sector) {
            case 0 -> Tr.c("chat.dynamicvillages.peddler.dir.north", "north");
            case 1 -> Tr.c("chat.dynamicvillages.peddler.dir.north_east", "north-east");
            case 2 -> Tr.c("chat.dynamicvillages.peddler.dir.east", "east");
            case 3 -> Tr.c("chat.dynamicvillages.peddler.dir.south_east", "south-east");
            case 4 -> Tr.c("chat.dynamicvillages.peddler.dir.south", "south");
            case 5 -> Tr.c("chat.dynamicvillages.peddler.dir.south_west", "south-west");
            case 6 -> Tr.c("chat.dynamicvillages.peddler.dir.west", "west");
            default -> Tr.c("chat.dynamicvillages.peddler.dir.north_west", "north-west");
        };
    }

    /** So many tiles round him are looked at for where he comes from or runs to. */
    static final int LOOKED_AT = 6000;
    private static final int AWAY = 28, AWAY_LEAST = 14, AWAY_TRIES = 6, AWAY_APART = 6;

    /** A way leads between there and the spot the steps were counted from, and it is no long way round for that distance. */
    static boolean isWalk(NavGraph map, Long2IntMap steps, BlockPos at, double off) {
        NavNode tile = map.nearestRoutable(at, 1, 1);
        int far = tile == null ? -1 : steps.get(tile.feetPos().asLong());
        return far >= 0 && far <= off * 1.8 + 4;
    }

    /** Where he runs to: out of the village if a way leads there, else wherever one leads farthest off, and only without a map straight out. */
    private BlockPos runsTo(ServerLevel level) {
        BlockPos out = awayPoint(level), here = blockPosition();
        NavGraph map = WalkFeel.ownWalkPeddler ? OwnNavigation.mapAt(level, village(level), here) : null;
        if (map == null || !OwnNavigation.isWithin(map, out)) return out;
        Long2IntMap steps = AStarPathfinder.stepsTo(map, here, RouteRules.OPENS_NOTHING, LOOKED_AT);
        if (isWalk(map, steps, out, AWAY) && canRunTo(map, out)) return out;
        Vec3 way = Vec3.atBottomCenterOf(out).subtract(position()).multiply(1, 0, 1).normalize();
        List<BlockPos> spots = new ArrayList<>();
        List<Double> worth = new ArrayList<>();
        for (Long2IntMap.Entry one : steps.long2IntEntrySet()) {
            BlockPos at = BlockPos.of(one.getLongKey());
            Vec3 d = Vec3.atBottomCenterOf(at).subtract(position()).multiply(1, 0, 1);
            double far = d.length();
            if (far < AWAY_LEAST || far > AWAY + 1 || one.getIntValue() > far * 1.8 + 4 || !level.canSeeSky(at)) continue;
            // Far off counts, and out of the village rather than through it.
            double value = far + d.dot(way) * 0.5;
            // Apart from each other: six tiles of one ledge would all be out of reach together.
            boolean worse = false;
            for (int i = 0; i < spots.size(); i++) worse |= worth.get(i) >= value && spots.get(i).closerThan(at, AWAY_APART);
            if (worse) continue;
            for (int i = spots.size() - 1; i >= 0; i--) if (spots.get(i).closerThan(at, AWAY_APART)) {
                spots.remove(i);
                worth.remove(i);
            }
            int place = 0;
            while (place < spots.size() && worth.get(place) >= value) place++;
            if (place >= AWAY_TRIES) continue;
            spots.add(place, at);
            worth.add(place, value);
            if (spots.size() > AWAY_TRIES) { spots.removeLast(); worth.removeLast(); }
        }
        for (BlockPos at : spots) if (canRunTo(map, at)) return at;
        return out;
    }

    /** The steps were counted from there to here: down a ledge that is one way only. */
    private boolean canRunTo(NavGraph map, BlockPos at) {
        return Boolean.TRUE.equals(AStarPathfinder.reaches(map, blockPosition(), at, RouteRules.OPENS_NOTHING, LOOKED_AT));
    }

    /** A point 28 blocks out, away from the village. */
    private BlockPos awayPoint(ServerLevel level) {
        VillageManager v = village(level);
        BlockPos from = v == null ? null : v.getVisitorGatheringSpot();
        Vec3 dir = from == null ? Vec3.directionFromRotation(0, getYRot() + 180)
                : position().subtract(Vec3.atCenterOf(from)).multiply(1, 0, 1);
        if (dir.lengthSqr() < 1e-4) dir = new Vec3(1, 0, 0);
        dir = dir.normalize().scale(AWAY);
        BlockPos first = null;
        for (int turn : new int[] {0, 30, -30, 60, -60}) {           // straight out, else a little to the side: not onto water
            Vec3 d = dir.yRot(turn * net.minecraft.util.Mth.DEG_TO_RAD);
            BlockPos at = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                    BlockPos.containing(getX() + d.x, getY(), getZ() + d.z));
            if (first == null) first = at;
            if (level.getFluidState(at.below()).isEmpty()) return at;
        }
        return first;
    }

    private void tellNear(ServerLevel level, Component line) {
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(this) <= 64 * 64) p.sendSystemMessage(line);
    }

    // ---------------------------------------------------------------- the player

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.CONSUME;
        if (!(player instanceof ServerPlayer sp)) return InteractionResult.PASS;
        if (!open()) {
            sp.displayClientMessage(Tr.c("chat.dynamicvillages.peddler.busy", "\"Not now, not here.\""), true);
            return InteractionResult.SUCCESS;
        }
        sp.openMenu(new SimpleMenuProvider((id, inv, ignored) -> new PeddlerMenu(id, inv, this),
                        Tr.c("entity.dynamicvillages.night_peddler", "Night Peddler")),
                buf -> PeddlerMenu.writeOpeningData(buf, this, sp));
        return InteractionResult.SUCCESS;
    }

    /**
     * Sitting, his body (and the blanket and wares drawn on it) stays put the way he sat down; only his head turns to
     * look, up to 75 degrees. Vanilla's body control would swing the whole body round after the head (client and server).
     */
    @Override
    protected net.minecraft.world.entity.ai.control.BodyRotationControl createBodyControl() {
        return new net.minecraft.world.entity.ai.control.BodyRotationControl(this) {
            @Override
            public void clientTick() {
                if (state() != State.SITTING) {
                    super.clientTick();
                    return;
                }
                yBodyRot = getYRot();
                yHeadRot = yBodyRot + net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(yHeadRot - yBodyRot), -75f, 75f);
            }
        };
    }

    @Override public boolean removeWhenFarAway(double distance) { return false; }
    @Override public boolean isPushable() { return state() != State.SITTING; }
    @Override protected boolean shouldDespawnInPeaceful() { return false; }
    /** No lead, no boat, no minecart: nobody carts him off (a command's forced ride still works). */
    @Override public boolean canBeLeashed() { return false; }
    @Override protected boolean canRide(net.minecraft.world.entity.Entity vehicle) { return false; }

    /** Sitting, his blanket and wares lie up to about 1.3 blocks in front: draw him while any of it is on screen. */
    @Override
    public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        return state() == State.SITTING ? getBoundingBox().inflate(1.5, 0.25, 1.5) : super.getBoundingBoxForCulling();
    }

    // ---------------------------------------------------------------- saving

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        if (villageId != null) tag.putUUID("PeddlerVillage", villageId);
        if (spot != null) tag.putLong("PeddlerSpot", spot.asLong());
        tag.putInt("PeddlerState", state().ordinal());
        tag.put("PeddlerWares", PeddlerShop.save(wares, registryAccess()));
        tag.putInt("PeddlerPurse", purse);
        tag.putInt("PeddlerSpent", spent);
        tag.putBoolean("PeddlerDealt", dealt);
        tag.putBoolean("PeddlerChased", chased);
        tag.putBoolean("PeddlerMemberDealt", memberDealt);
        tag.putBoolean("PeddlerOutsiderSentAway", outsiderSentAway);
        tag.putInt("PeddlerSightings", sightings);
        tag.putInt("PeddlerSightGrace", sightGrace);
        tag.putBoolean("PeddlerTest", test);
        tag.putLong("PeddlerDay", visitDay);
        if (seat != null) {
            tag.putDouble("PeddlerSeatX", seat.x);
            tag.putDouble("PeddlerSeatY", seat.y);
            tag.putDouble("PeddlerSeatZ", seat.z);
        }
        tag.put("PeddlerWhispered", saveIds(whispered));
        tag.put("PeddlerTipped", saveIds(tipped));
    }

    private static net.minecraft.nbt.ListTag saveIds(Set<UUID> ids) {
        net.minecraft.nbt.ListTag list = new net.minecraft.nbt.ListTag();
        for (UUID id : ids) list.add(net.minecraft.nbt.NbtUtils.createUUID(id));
        return list;
    }

    private static void loadIds(CompoundTag tag, String key, Set<UUID> into) {
        into.clear();
        for (Tag t : tag.getList(key, Tag.TAG_INT_ARRAY)) {
            try {
                into.add(net.minecraft.nbt.NbtUtils.loadUUID(t));
            } catch (IllegalArgumentException ignored) {
            }
        }
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        villageId = tag.hasUUID("PeddlerVillage") ? tag.getUUID("PeddlerVillage") : null;
        spot = tag.contains("PeddlerSpot") ? BlockPos.of(tag.getLong("PeddlerSpot")) : null;
        entityData.set(DATA_STATE, tag.getInt("PeddlerState"));
        wares = new ArrayList<>(PeddlerShop.load(tag.getList("PeddlerWares", Tag.TAG_COMPOUND), registryAccess()));
        showWares();
        purse = tag.getInt("PeddlerPurse");
        spent = tag.getInt("PeddlerSpent");
        dealt = tag.getBoolean("PeddlerDealt");
        chased = tag.getBoolean("PeddlerChased");
        // a visit saved before this was kept: whoever dealt with him counts, as it did then
        memberDealt = tag.contains("PeddlerMemberDealt") ? tag.getBoolean("PeddlerMemberDealt") : dealt;
        outsiderSentAway = tag.getBoolean("PeddlerOutsiderSentAway");
        sightings = tag.getInt("PeddlerSightings");
        sightGrace = tag.getInt("PeddlerSightGrace");
        test =tag.getBoolean("PeddlerTest");
        visitDay = tag.contains("PeddlerDay") ? tag.getLong("PeddlerDay") : -1;
        seat = tag.contains("PeddlerSeatY") ? new Vec3(tag.getDouble("PeddlerSeatX"), tag.getDouble("PeddlerSeatY"),
                tag.getDouble("PeddlerSeatZ")) : null;
        loadIds(tag, "PeddlerWhispered", whispered);
        loadIds(tag, "PeddlerTipped", tipped);
        entityData.set(DATA_SEATED, state() == State.SITTING);   // loaded sitting: clients start the sit loop
    }

    // ---------------------------------------------------------------- animation

    /** Ground speed (blocks/s) his walk and run clips are keyed for. */
    public static final double WALK_SPEED = 2.0, RUN_SPEED = 4.0;

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
    private static final RawAnimation RUN = RawAnimation.begin().thenLoop("run");
    private static final RawAnimation SIT = RawAnimation.begin().thenPlay("sit_down").thenLoop("sit");
    /** Already seated when this client first sees him (he came into view, or the world was loaded): no sit_down replay. */
    private static final RawAnimation SAT = RawAnimation.begin().thenLoop("sit");

    /** Client only: the sit clip picked when this client saw him sit (null while not sitting). */
    @Nullable private RawAnimation sitClip;
    /** Client only: whether a clip owns his head (sit_down, stand_up, glance), and since which tick; read by the renderer. */
    public boolean headActing;
    public int headActingSince = -1;

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        AnimationController<NightPeddlerEntity> body = new AnimationController<>(this, "body", 5, s -> {
            NightPeddlerEntity p = s.getAnimatable();
            double speed = p.getDeltaMovement().horizontalDistance() * 20;
            boolean moving = s.isMoving() && speed > 0.1;
            if (p.state() != State.SITTING) p.sitClip = null;
            else if (p.sitClip == null) p.sitClip = p.entityData.get(DATA_SEATED) ? SAT : SIT;
            RawAnimation want = switch (p.state()) {
                case SITTING -> p.sitClip;
                case LEAVING -> moving ? RUN : IDLE;
                default -> moving ? WALK : IDLE;
            };
            s.getController().setAnimation(want);
            return PlayState.CONTINUE;
        });
        // No speed read from his movement: GeckoLib 4.8.4 multiplies the speed into the clip's whole elapsed time, so a
        // speed that changes frame to frame makes the legs jump. Only a fixed one for the whole of his leaving (12-21): it
        // changes once, as the sit clip gives way, and stays put while he stands, runs or pauses.
        body.setAnimationSpeedHandler(p -> p.state() == State.LEAVING ? runClipSpeed() : 1.0);
        AnimationController<NightPeddlerEntity> beat = new AnimationController<>(this, "beat", 3, s -> PlayState.STOP);
        beat.triggerableAnim("beckon", RawAnimation.begin().thenPlay("beckon"));
        beat.triggerableAnim("glance", RawAnimation.begin().thenPlay("glance"));
        beat.triggerableAnim("stand_up", RawAnimation.begin().thenPlay("stand_up"));
        controllers.add(body, beat);
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() { return cache; }
}
