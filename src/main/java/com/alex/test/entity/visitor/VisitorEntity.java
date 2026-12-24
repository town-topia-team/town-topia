package com.alex.test.entity.visitor;

import com.alex.test.util.Legacy;

import com.alex.test.util.LegacyNbt;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.merchant.LeaveWait;
import com.alex.test.entity.merchant.MerchantAnimator;
import com.alex.test.entity.merchant.MerchantAnswers;
import com.alex.test.entity.merchant.MerchantFigure;
import com.alex.test.entity.merchant.MerchantKind;
import com.alex.test.entity.merchant.MerchantOdds;
import com.alex.test.entity.merchant.MerchantTalk;
import com.alex.test.entity.merchant.StallRoutine;
import com.alex.test.entity.merchant.StallSignClock;
import com.alex.test.entity.merchant.StallVisit;
import com.alex.test.entity.merchant.TalkWord;
import net.minecraft.world.entity.Entity;
import com.alex.test.entity.merchant.stall.StallLayout;
import com.alex.test.entity.merchant.stall.StallLayouts;
import software.bernie.geckolib.animatable.manager.AnimatableManager;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.visitors.MerchantLogic;
import com.alex.test.village.visitors.MerchantCatalog;
import com.alex.test.village.visitors.MerchantOffer;
import com.alex.test.ui.MerchantMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.villagers.registry.VillagerJobManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.UUID;
import java.util.List;

/** Temporary merchant visitor. Nomads use the separate {@link NomadEntity}. */
public final class VisitorEntity extends AbstractTravelerEntity implements MerchantFigure, StallVisit.Body {
    private static final String LEGACY_TAG_KIND = "VisitorKind";
    private static final String TAG_VILLAGE = "VisitorVillage";
    private static final String TAG_ARRIVED = "MerchantArrived";
    private static final String TAG_APPROACH_TICKS = "MerchantApproachTicks";
    private static final String TAG_OFFERS = "MerchantOffers";
    private static final String TAG_OFFERS_READY = "MerchantOffersReady";
    private static final String TAG_CATALOG_VERSION = "MerchantCatalogVersion";
    /** 4: prices come from the data file; offers saved with the old flat price are rebuilt. */
    private static final int CATALOG_VERSION = 4;

    @Nullable private UUID villageId;
    private boolean migrateLegacyNomad;
    private boolean merchantArrived;
    private int approachTicks;
    private List<MerchantOffer> offers = List.of();
    private boolean offersReady;
    /** One of a new village's founding visits: it pays double, up to the table's ceiling. */
    private boolean welcomeVisit;
    /** Emeralds this merchant can still pay out today; -1 means no limit. */
    private int purse = -1;
    private static final String TAG_WELCOME = "MerchantWelcome";
    private static final String TAG_PURSE = "MerchantPurse";

    /** Which merchant he is (Mini, Mid, Large; -1 not rolled yet), synced: his body is drawn by it. */
    private static final EntityDataAccessor<Integer> DATA_MERCHANT_KIND =
            SynchedEntityData.defineId(VisitorEntity.class, EntityDataSerializers.INT);
    private static final String TAG_MERCHANT_KIND = "MerchantModel";

    public VisitorEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
    }

    private static final EntityDataAccessor<Integer> DATA_STALL_PHASE =
            SynchedEntityData.defineId(VisitorEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<String> DATA_STALL_LAYOUT =
            SynchedEntityData.defineId(VisitorEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<String> DATA_STALL_VARIANT =
            SynchedEntityData.defineId(VisitorEntity.class, EntityDataSerializers.STRING);

    /** His wares on the rugs, one item id per spot, a sold-out spot empty (project 2 R8). */
    private static final EntityDataAccessor<String> DATA_WARES =
            SynchedEntityData.defineId(VisitorEntity.class, EntityDataSerializers.STRING);
    private static final String TAG_WARES = "MerchantWares";
    /** His auction for the notice board, "lot|top|closes|leader" or "" (plan 2026-12-19-merchant-auction R5). */
    private static final EntityDataAccessor<String> DATA_AUCTION_BOARD =
            SynchedEntityData.defineId(VisitorEntity.class, EntityDataSerializers.STRING);
    /** His answer to a seller and that seller's entity id ({@link MerchantAnswers}); 0 while he says nothing. */
    private static final EntityDataAccessor<Integer> DATA_TALK =
            SynchedEntityData.defineId(VisitorEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_TALK_PARTNER =
            SynchedEntityData.defineId(VisitorEntity.class, EntityDataSerializers.INT);

    public String auctionBoard() { return entityData.get(DATA_AUCTION_BOARD); }

    public void setAuctionBoard(String board) {
        if (!board.equals(entityData.get(DATA_AUCTION_BOARD))) entityData.set(DATA_AUCTION_BOARD, board);
    }

    /** How far from him his auction board can stand (it sits past his stall's outer chests). */
    private static final double BOARD_REACH = 7;

    /**
     * The notice board is drawn from his renderer, so while it is up his culling box covers it too: else the board
     * vanished whenever his own body was off screen.
     */
    @Override
    public net.minecraft.world.phys.AABB getBoundingBoxForCulling() {
        net.minecraft.world.phys.AABB box = super.getBoundingBoxForCulling();
        return auctionBoard().isEmpty() ? box : box.inflate(BOARD_REACH, 1, BOARD_REACH);
    }
    /** What he sells (server side), null until picked (a merchant from an older save gets them on his first tick). */
    @Nullable private List<com.alex.test.village.visitors.MerchantShop.Ware> wares;

    /** His wares (server side); picked now if he has none yet. */
    public List<com.alex.test.village.visitors.MerchantShop.Ware> wares() {
        if (wares == null) {
            wares = level() instanceof ServerLevel server
                    ? new java.util.ArrayList<>(com.alex.test.village.visitors.MerchantShop.roll(server, merchantKind(), getRandom(),
                            getVillageId() == null ? null : com.alex.test.village.VillageManagerRegistry.get(server.getServer()).get(getVillageId())))
                    : new java.util.ArrayList<>();
            waresChanged();
        }
        return wares;
    }

    /** Picks his wares afresh (a new merchant: his kind was just rolled). */
    public void rollWares() {
        wares = null;
        wares();
    }

    /** His stock changed: the rugs show it. */
    public void waresChanged() {
        if (wares != null) entityData.set(DATA_WARES, com.alex.test.entity.merchant.MerchantWares.encode(
                com.alex.test.village.visitors.MerchantShop.spotIds(wares)));
    }

    @Override
    public List<String> wareIds() {
        return com.alex.test.entity.merchant.MerchantWares.rugIds(wareSpots());
    }

    /** His rug spots with price and stock, as this side has them (the client's price line, plan part B). */
    @Override
    public List<com.alex.test.entity.merchant.MerchantWares.Spot> wareSpots() {
        return com.alex.test.entity.merchant.MerchantWares.decode(entityData.get(DATA_WARES)).stream()
                .map(com.alex.test.entity.merchant.MerchantWares.Spot::read).toList();
    }

    // client only: the head's look blend and his sign's timing
    private final MerchantFigure.ActingClock actingClock = new MerchantFigure.ActingClock();
    private final StallSignClock signClock = new StallSignClock();

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(DATA_MERCHANT_KIND, -1);
        builder.define(DATA_STALL_PHASE, StallRoutine.Phase.NONE.ordinal());
        builder.define(DATA_STALL_LAYOUT, "");
        builder.define(DATA_STALL_VARIANT, "");
        builder.define(DATA_WARES, "");
        builder.define(DATA_AUCTION_BOARD, "");
        builder.define(DATA_TALK, TalkWord.NONE);
        builder.define(DATA_TALK_PARTNER, 0);
    }

    // ---- his merchant body (project 2 R3): MerchantFigure

    @Override
    public MerchantKind kind() { return merchantKind(); }

    @Override
    public StallRoutine.Phase phase() { return StallRoutine.Phase.values()[entityData.get(DATA_STALL_PHASE)]; }

    @Override
    public StallLayout layout() {
        String name = entityData.get(DATA_STALL_LAYOUT);
        if (name.isEmpty()) return null;
        if (name.equals(StallLayouts.FALLBACK.name())) return StallLayouts.FALLBACK;
        for (StallLayout l : StallLayouts.of(kind())) if (l.name().equals(name)) return l;
        return null;
    }

    @Override
    public String variant() {
        String v = entityData.get(DATA_STALL_VARIANT);
        return v.isEmpty() ? null : v;
    }

    /** His night at the camp, from the villager state the camp sets ({@code TravelerNight}), as a merchant clip. */
    @Override
    public String restClip() {
        if (isSleeping()) return "night_lie";
        return switch (getAnimation()) {
            case SITDOWN -> "night_sit_down";
            case SLEEP_SITTING_DOWN -> "night_sleep_sit";
            case SITUP -> "night_get_up";
            case SLEEP_LYING_DOWN -> "night_lie";
            // the camp's gestures (TravelerNight.GESTURES and its cheer): warming his hands, in the evening only
            case THINK, ARM_ON_HIP, SHRUG, WAVE -> Math.floorMod(level().getDayTime(), 24_000L)
                    >= com.alex.test.village.visitors.TravelerCamp.CAMP_FROM_CLOCK ? "night_warm" : null;
            default -> null;
        };
    }

    @Override
    public MerchantFigure.ActingClock actingClock() { return actingClock; }

    @Override
    public boolean signOnWallNow() { return signClock.signOnWall(phase(), tickCount); }

    // ---- his answers to the sellers (docs/features/tradesman/2026-12-21-tradesman-animations.plan.md, round 5)

    private final MerchantAnswers answers = new MerchantAnswers(this, DATA_TALK, DATA_TALK_PARTNER);

    /**
     * Server: he answers {@code seller}, whoever sells to him (the Tradesman, the Enchanter, the Delver). Null: no
     * answer, he goes on as he is. {@code good}: what changes hands in it, only to be shown.
     */
    public void talk(@Nullable MerchantTalk talk, NpcEntity seller, ItemStack good) {
        if (talk == null || !staysForTalk() || isReadingLetter()) return;
        setCookProp(good);
        answers.say(talk, seller);
    }

    /**
     * Server: the talk with {@code seller} is over or breaks off. False, and nothing happens, while another seller has
     * him: what he shows (his bubble too) is that one's.
     */
    public boolean endTalk(NpcEntity seller) {
        NpcEntity partner = tradeTalkPartner(level().getGameTime());
        if (partner != null && partner != seller) return false;
        endAnswer();
        return true;
    }

    private void endAnswer() {
        if (answers.end()) setCookProp(ItemStack.EMPTY);
    }

    /** Made to leave, gone, dead or running from danger: no trade, no stall, no talk. */
    private boolean away() { return isRemoved() || isReturningHome() || !isAlive() || isFleeing(); }

    /**
     * Server: he packs up his stall, or is about to, or is off for the evening or home (without a stall too): his time
     * is here and no talk keeps him any more. Nobody begins a sale with him then, or walks after him.
     */
    public boolean isClosingUp() {
        return visit.closing() || leaveWait.over(level().getGameTime());
    }

    /** Server: whether a villager may begin a sale with him. One already on goes on while he waits for it. */
    public boolean takesNewSale() { return !away() && !isClosingUp(); }

    /**
     * Server: whether a seller talking to him holds him still and gets his answers. Not one who runs from danger or
     * sets off home, nor one who has waited long enough ({@link LeaveWait}).
     */
    public boolean staysForTalk() {
        return !away() && !leaveWait.over(level().getGameTime());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (DATA_TALK.equals(key) && level().isClientSide()) answers.heard();
    }

    @Override
    public int talkWord() { return answers.word(); }

    @Override
    public int talkAge() { return answers.age(); }

    @Override
    public int talkPartnerId() { return answers.partnerId(); }

    @Override
    public ItemStack talkGood() { return talkWord() == TalkWord.NONE ? ItemStack.EMPTY : getCookProp(); }

    /** His merchant's clips only: the villager controllers would ask his animation file for clips it does not have. */
    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        controllers.add(new MerchantAnimator<>(this));
        controllers.add(MerchantAnimator.overlay(this));
    }

    // ---- his stall (project 2 R4): StallVisit.Body; the walking is MerchantStallRun's

    /** His stall visit (server side). Ticked here, so a player in his menu does not stop his routine. */
    private final StallVisit visit = new StallVisit(this);

    public StallVisit stallVisit() { return visit; }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            signClock.note(phase(), tickCount);
            return;
        }
        if (!wishTold && merchantArrived && !wanted.isEmpty() && level() instanceof ServerLevel server) {
            wishTold = true;
            com.alex.test.village.visitors.MerchantWishes.tellArrived(server, this, wanted);
        }
        if (heardRumour && !rumourTold && merchantArrived && level() instanceof ServerLevel server) {
            rumourTold = true;
            var line = com.alex.test.Tr.c("chat.dynamicvillages.merchant.rumour",
                    "The merchant frowns: \"I hear you've been dealing with the Stranger... My prices are a little lower this time.\"");
            for (var p : server.players()) if (p.distanceToSqr(this) <= 48 * 48) p.sendSystemMessage(line);
        }
        if (level() instanceof ServerLevel server) {
            games.tick(server, this);
            tickLetter(server);
            // every tick he wants to go, a player's window open or not: after a gap his wait for the talk began anew
            if (!away() && (isDueToLeave() || com.alex.test.village.visitors.TravelerNight.takesOver(this, server)))
                hearsOut(server);
        }
        tickWalkBeats();
        if (answers.tick()) setCookProp(ItemStack.EMPTY);
        if (!staysForTalk()) endAnswer();
        holdForPausedSeller();
        if (!visit.running()) return;
        if (away()) {
            // made to leave, gone, or running from danger: his goods and sign go with him (he sets up again after;
            // left ticking, the routine's walk time limit would put him back on his stand mid-flight)
            visit.abort();
            com.alex.test.village.visitors.MerchantStallRun.stopWalking(this);
            return;
        }
        visit.tick();
    }

    /** His walking gestures (plan part C, as the test figures): picked by seed, every 20-40 s of walking. */
    @Nullable private com.alex.test.entity.merchant.MerchantBeats walkBeats;
    /** Ticks left of a gesture he stops walking for (stumble, hitch, watch); held still meanwhile. */
    private int beatStopTicks;

    /**
     * A rare gesture while he walks with his pack on, as the test figures do; one he stops for holds him still for
     * its length. Runs after his walking was set up this tick (in {@code super.tick}), so the hold wins.
     */
    private void tickWalkBeats() {
        if (beatStopTicks > 0) {
            beatStopTicks--;
            if (isFleeing() || !isAlive()) beatStopTicks = 0;
            else {
                holdStillForAnimation();
                getMoveControl().setWantedPosition(getX(), getY(), getZ(), 0.0);
                return;
            }
        }
        boolean moving = getDeltaMovement().horizontalDistanceSqr() > 1.0E-4;
        StallRoutine.Phase p = visit.phase();
        boolean laden = !visit.goodsOut() && p != StallRoutine.Phase.UNPACK && p != StallRoutine.Phase.PACK_UP;
        if (walkBeats == null) walkBeats = new com.alex.test.entity.merchant.MerchantBeats(getUUID().getLeastSignificantBits());
        boolean free = laden && !isFleeing() && !isSleeping() && restClip() == null && isAlive() && onGround();
        if (!walkBeats.tickWalking(moving && free) || !moving || !free) return;
        if (merchantKind().walkBeats().isEmpty()) return;
        String beat = walkBeats.pick(merchantKind().walkBeats());
        if (beat == null) return;
        boolean stops = com.alex.test.entity.MiniMerchantPreview.STOP_BEATS.containsKey(beat);
        triggerAnim(stops ? MerchantAnimator.BODY : MerchantAnimator.BEAT, beat);
        beatStopTicks = com.alex.test.entity.MiniMerchantPreview.STOP_BEATS.getOrDefault(beat, 0);
    }

    /**
     * Packs his stall up (the evening, his leaving): true while he is still at it. Not yet out (on his way to hang
     * his sign): it just ends.
     */
    public boolean closeStall() {
        if (!visit.running()) return false;
        if (visit.phase() == StallRoutine.Phase.TO_SIGN) {
            visit.abort();
            return false;
        }
        visit.close();                                   // refused while he is mid-step: asked again next tick
        return visit.running();
    }

    /** His leaving waits until he has packed up (capped by the same hour a trade screen may hold it). */
    @Override
    protected boolean holdsDeparture(ServerLevel level) {
        if (hearsOut(level)) return true;
        return closeStall();                            // his walking meanwhile: tickTraveler, MerchantLogic
    }

    private final LeaveWait leaveWait = new LeaveWait();

    /** The evening came or his leave time, in the middle of a talk with a seller: he hears it out first, 15 s at most. */
    private boolean hearsOut(ServerLevel level) {
        long now = level.getGameTime();
        return leaveWait.holds(now, tradeTalkPartner(now) != null);
    }

    /** While his goods are laid out, or his hands are busy with them or his sign, he keeps facing his counter. */
    private boolean keepsFacing() {
        return switch (phase()) {
            case UNPACK, TRADING, PACK_UP, RISE, SIGN_UP, SIGN_DOWN -> true;
            default -> false;
        };
    }

    @Override
    public boolean facesMenuPlayer() { return !keepsFacing(); }

    @Override
    public boolean isPushable() { return !keepsFacing() && super.isPushable(); }

    @Override
    protected void tickHeadTurn(float yBodyRotT) {
        if (keepsFacing()) {
            yBodyRot = getYRot();
            return;
        }
        super.tickHeadTurn(yBodyRotT);
    }

    @Override
    public void remove(Entity.RemovalReason reason) {
        if (!level().isClientSide()) visit.takeDownAll();
        // gone for good with bids held or a coin in the air (not when only unloaded): an auction past its close is
        // sold first (the top bidder gets the lot), every other held bid is paid back
        if (level() instanceof ServerLevel server && reason.shouldDestroy()) games.refundAll(server, this);
        super.remove(reason);
    }

    @Override
    public PathfinderMob mob() { return this; }

    @Override
    public void showPhase(StallRoutine.Phase phase) { entityData.set(DATA_STALL_PHASE, phase.ordinal()); }

    @Override
    public void showLayout(StallLayout layout, String variant) {
        entityData.set(DATA_STALL_LAYOUT, layout.name());
        entityData.set(DATA_STALL_VARIANT, variant == null ? "" : variant);
    }

    @Override
    public void showStanding() {
        entityData.set(DATA_STALL_PHASE, StallRoutine.Phase.NONE.ordinal());
        entityData.set(DATA_STALL_LAYOUT, "");
        entityData.set(DATA_STALL_VARIANT, "");
    }

    @Override
    public void stopBeats() {
        // No clip name: whatever was triggered on the track (GeckoLib 5.5.7 too: AnimatableManager.stopTriggeredAnimation,
        // and its stop packet carries the name as an Optional). The same goes for stopBodyClip below.
        stopTriggeredAnim(MerchantAnimator.BODY, null);
        stopTriggeredAnim(MerchantAnimator.BEAT, null);
    }

    @Override
    public void stopBodyClip() { stopTriggeredAnim(MerchantAnimator.BODY, null); }

    @Override
    public void playTradeBeat(String beat) { triggerAnim(MerchantAnimator.BODY, beat); }

    @Override
    public boolean facesSeller() { return tradeTalkPartner(level().getGameTime()) != null; }

    /** Players, and the Tradesman while he talks business: either brings him back to his counter. */
    @Override
    public List<double[]> customersAt() {
        List<double[]> at = new java.util.ArrayList<>(StallVisit.Body.super.customersAt());
        var partner = tradeTalkPartner(level().getGameTime());
        if (partner != null) at.add(new double[] {partner.getX(), partner.getZ()});
        if (caller != null && caller.isAlive() && level().getGameTime() < calledUntil)
            at.add(new double[] {caller.getX(), caller.getZ()});
        return at;
    }

    @Nullable private com.alex.test.entity.NpcEntity caller;
    private long calledUntil;

    /** A villager coming to sell to him at his counter: it counts as a customer until {@code until} (project 2 R5). */
    public void callToCounter(com.alex.test.entity.NpcEntity who, long until) {
        caller = who;
        calledUntil = until;
    }

    /** Whether {@code feet} is a spot on his counter's customer side (a seller may stand there, even inside a room stall). */
    public boolean isCounterSpot(net.minecraft.core.BlockPos feet) {
        for (var p : visit.customerSpots())
            if (p.getX() == feet.getX() && p.getZ() == feet.getZ() && Math.abs(p.getY() - feet.getY()) <= 1) return true;
        return false;
    }

    /** Whether his kind was rolled (a merchant from a save before 12-19 gets one on his first tick). */
    public boolean hasMerchantKind() { return entityData.get(DATA_MERCHANT_KIND) >= 0; }

    /** Which merchant he is; the Mid until rolled. */
    public MerchantKind merchantKind() {
        int k = entityData.get(DATA_MERCHANT_KIND);
        return k < 0 || k >= MerchantKind.values().length ? MerchantKind.MID : MerchantKind.values()[k];
    }

    public void setMerchantKind(MerchantKind kind) { entityData.set(DATA_MERCHANT_KIND, kind.ordinal()); }

    public boolean isWelcomeVisit() { return welcomeVisit; }
    public void setWelcomeVisit(boolean welcome) { welcomeVisit = welcome; }

    /** Emeralds left to pay with today, or -1 for a merchant with no purse limit. */
    public int purse() { return purse; }
    public void setPurse(int emeralds) { purse = emeralds; }

    /** Whether the purse covers {@code emeralds}. */
    public boolean canPay(int emeralds) { return purse < 0 || purse >= emeralds; }

    /** Takes {@code emeralds} out of the purse; a merchant without a purse pays freely. */
    public void spend(int emeralds) {
        if (purse >= 0) purse = Math.max(0, purse - emeralds);
    }

    /** Merchants never join a village, so they do not roll starting intelligence. */
    @Override
    protected boolean rollsStartingIntelligence() { return false; }

    @Nullable public UUID getVillageId() { return villageId; }
    public void setVillageId(@Nullable UUID villageId) { this.villageId = villageId; }
    public boolean hasArrivedForTrading() { return merchantArrived; }
    public void setArrivedForTrading(boolean value) { merchantArrived = value; }
    public int incrementApproachTicks() { return ++approachTicks; }
    public void resetApproachTicks() { approachTicks = 0; }
    public List<MerchantOffer> getOffers() { return offers; }

    // A tradesman selling to this merchant holds it in place, facing it, for
    // the length of their talk. Transient: a talk never outlives a reload.
    @Nullable private com.alex.test.entity.NpcEntity tradeTalkPartner;
    private long tradeTalkUntil;

    /**
     * Keeps this merchant still and facing {@code partner} until {@code untilGameTime}. Every seller calls it each tick
     * of the talk: his gestures, tidying, strolling and closing up wait for that long only ({@link StallVisit#holdForTalk}).
     */
    public void holdForTradeTalk(com.alex.test.entity.NpcEntity partner, long untilGameTime) {
        long now = level().getGameTime();
        tradeTalkPartner = untilGameTime > now ? partner : null;
        tradeTalkUntil = untilGameTime;
        if (untilGameTime > now && !leaveWait.over(now)) visit.holdForTalk(TALK_HOLD_TICKS);
    }

    /** Server: {@code seller} is done with him. Nothing happens while another one has him. */
    public void letGo(com.alex.test.entity.NpcEntity seller) {
        if (tradeTalkPartner == seller) holdForTradeTalk(seller, 0L);
    }

    /** A player has his seller's window open: that seller does not renew the hold, but he is still there. */
    private void holdForPausedSeller() {
        long now = level().getGameTime();
        NpcEntity seller = tradeTalkPartner(now);
        if (seller != null && com.alex.test.village.brain.VillagerPause.covers(seller.getUUID(), now) && !leaveWait.over(now))
            visit.holdForTalk(TALK_HOLD_TICKS);
    }

    /** A few ticks, renewed: long enough for a late tick, short enough that a talk that died does not keep him. */
    private static final int TALK_HOLD_TICKS = 5;

    /**
     * The villager this merchant is talking business with, or null once the hold has lapsed. It does not while a
     * player has that villager's window open ({@code VillagerPause}): else he strolled off in the middle of a sale.
     */
    @Nullable
    public com.alex.test.entity.NpcEntity tradeTalkPartner(long gameTime) {
        if (tradeTalkPartner == null) return null;
        if (!tradeTalkPartner.isAlive() || com.alex.test.village.brain.VillagerPause.lapsed(
                tradeTalkPartner.getUUID(), tradeTalkUntil + 1, gameTime)) {
            tradeTalkPartner = null;
            return null;
        }
        return tradeTalkPartner;
    }
    public boolean hasPreparedOffers() { return offersReady; }

    /** Goods the last merchant asked for, which this one pays half again for (plan part D). */
    private List<String> wanted = List.of();
    /** He has told the village what he came for. */
    private boolean wishTold;
    /** The Large's coin flip and auction (plans 2026-12-19-merchant-coin-flip-pets, -merchant-auction). */
    private final com.alex.test.village.visitors.MerchantGames games = new com.alex.test.village.visitors.MerchantGames();

    public com.alex.test.village.visitors.MerchantGames games() { return games; }

    /** He heard the village dealt with the Night Peddler: 10% less on his "He buys" tab this visit. */
    private boolean heardRumour, rumourTold;

    public boolean heardRumour() { return heardRumour; }

    /** A forged letter he was handed this visit: how he takes it, decided and saved at once, and whether he said so yet. */
    private com.alex.test.village.visitors.MerchantLetter.Verdict letter = com.alex.test.village.visitors.MerchantLetter.Verdict.NONE;
    private boolean letterTold;
    /** Ticks left of reading it; not saved: after a reload he is done and says what he thinks at once. */
    private int letterReading;

    /** How he took a forged letter; NONE while he has none or is still reading. */
    public com.alex.test.village.visitors.MerchantLetter.Verdict letter() {
        return letterTold ? letter : com.alex.test.village.visitors.MerchantLetter.Verdict.NONE;
    }

    public boolean hasLetter() { return letter != com.alex.test.village.visitors.MerchantLetter.Verdict.NONE; }
    public boolean isReadingLetter() { return hasLetter() && !letterTold; }

    /** He takes the letter and stands still to read it. The rumour he may still have to mention is off his mind. */
    public void takeLetter(com.alex.test.village.visitors.MerchantLetter.Verdict verdict, int readTicks) {
        letter = verdict;
        letterTold = false;
        letterReading = readTicks;
        endAnswer();
        rumourTold = true;
        beatStopTicks = Math.max(beatStopTicks, readTicks);
    }

    private void tickLetter(ServerLevel level) {
        if (!isReadingLetter() || !isAlive()) return;
        if (letterReading > 0) {
            com.alex.test.village.visitors.MerchantLetter.read(level, this, letterReading--);
            return;
        }
        letterTold = true;
        com.alex.test.village.visitors.MerchantLetter.tell(level, this, letter);
    }

    public List<String> wanted() { return wanted; }

    public boolean wants(net.minecraft.world.item.Item item) {
        return !wanted.isEmpty() && wanted.contains(net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).toString());
    }

    /** Setting off home: he names what he wants next time, kept by the village for the next merchant. */
    @Override
    protected void onSetOff(ServerLevel level) {
        games.onSetOff(level, this);
        if (villageId == null) return;
        VillageManager village = VillageManagerRegistry.get(level.getServer()).get(villageId);
        if (village == null) return;
        List<String> next = com.alex.test.village.visitors.MerchantWishes.pick(level, village);
        village.visitors().setWishes(next);
        com.alex.test.village.visitors.MerchantWishes.tellSettingOff(level, this, next);
    }
    public void prepareOffers(ServerLevel level, VillageManager village) {
        offers = MerchantCatalog.create(level, village);
        // what the last merchant asked for (plan part D): on his list, half again this visit
        wanted = village.visitors().takeWishes();
        wishTold = false;
        // someone dealt with the Night Peddler: this merchant heard of it and pays less, this visit only
        heardRumour = com.alex.test.village.visitors.NightPeddlerState.get(level.getServer()).takeRumour(village.getVillageId());
        rumourTold = false;
        if (!wanted.isEmpty()) {
            java.util.List<MerchantOffer> list = new java.util.ArrayList<>(offers);
            for (String id : wanted) {
                net.minecraft.world.item.Item item = com.alex.test.village.visitors.MerchantWishes.item(id);
                if (!MerchantCatalog.sellable(item) || list.stream().anyMatch(o -> o.itemId().equals(id))) continue;
                list.add(new MerchantOffer(com.alex.test.village.visitors.MerchantWishes.professionFor(item, village), id,
                        com.alex.test.village.visitors.MerchantPricing.fullStackPrice(item)));
            }
            offers = List.copyOf(list);
        }
        offersReady = true;
    }

    @Override
    protected void tickTraveler(ServerLevel level) {
        if (migrateLegacyNomad) {
            migrateLegacyNomad(level);
            return;
        }
        if (villageId != null && VillageManagerRegistry.get(level.getServer())
                .isVillageDormantOrReconciling(villageId)) return;
        if (!hasMerchantKind() && villageId != null) {
            VillageManager home = VillageManagerRegistry.get(level.getServer()).get(villageId);
            if (home != null) setMerchantKind(com.alex.test.village.visitors.VisitorSpawnManager.rollKind(level, home));
        }
        if (wares == null && hasMerchantKind()) wares();      // an older save's merchant: his wares now
        if (com.alex.test.village.visitors.TravelerNight.takesOver(this, level)) {
            if (hearsOut(level)) {                             // mid-sale: the evening waits for the talk
                MerchantLogic.tick(this, level);
                return;
            }
            // The evening or the camp: he packs his stall up first (project 2 R4).
            if (visit.running() && closeStall()) {
                com.alex.test.village.visitors.MerchantStallRun.drive(this, level,
                        villageId == null ? null : VillageManagerRegistry.get(level.getServer()).get(villageId));
                return;
            }
        }
        if (com.alex.test.village.visitors.TravelerNight.tick(this, level)) return;
        MerchantLogic.tick(this, level);
    }

    @Override
    protected void reconcileLifecycle(ServerLevel level) {
        if (migrateLegacyNomad) return;
        VillageManagerRegistry registry = VillageManagerRegistry.get(level.getServer());
        com.alex.test.village.VillageManager manager = villageId != null
                ? registry.get(villageId) : null;
        if (manager == null) return;
        Long authoritativeDeparture = manager.visitors().departureFor(getUUID());
        if (authoritativeDeparture == null) {
            finishVisit(level, "stale or duplicate merchant");
        } else if (getDepartureAtGameTime() != authoritativeDeparture) {
            setDepartureAtGameTime(authoritativeDeparture);
        }
    }

    @Override
    protected void onVisitEnded(ServerLevel level, String reason) {
        if (villageId == null || level.getServer() == null) return;
        com.alex.test.village.VillageManager manager =
                VillageManagerRegistry.get(level.getServer()).get(villageId);
        if (manager != null) manager.visitors().finishMerchant(getUUID(), level.getGameTime(),
                level.getDayTime(), reason);
    }

    @Override protected String lifecycleName() { return "Merchant"; }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!level().isClientSide()
                && VillagerJobManager.professionForToken(player.getItemInHand(hand)) != null) {
            player.displayClientMessage(Component.literal(
                    "Merchants are temporary visitors and cannot be recruited."), false);
            return InteractionResult.SUCCESS;
        }
        if (level().isClientSide()) return InteractionResult.CONSUME;
        if (com.alex.test.village.visitors.TravelerNight.isAsleep(this)) {
            player.displayClientMessage(Component.literal("The merchant is asleep. Come back in the morning."), false);
            return InteractionResult.SUCCESS;
        }
        if (player instanceof ServerPlayer serverPlayer) {             // leaving too (12-21): a player who catches him may trade
            VillageManager village = villageId == null ? null
                    : VillageManagerRegistry.get(serverPlayer.level().getServer()).get(villageId);
            if (village != null && com.alex.test.village.claims.ClaimLock.isHostileIn(serverPlayer, village)) {
                // Village claims 11a: the owner listed this player as Hostile.
                com.alex.test.village.claims.ClaimLock.tellTravellerRefused(serverPlayer, village, true);
                return InteractionResult.SUCCESS;
            }
            if (village != null) {
                // Merchants from saves predating the catalog get one stable catalog on first use.
                if (!offersReady) prepareOffers((ServerLevel) level(), village);
                if (player.getItemInHand(hand).is(com.alex.test.ModItems.FORGED_LETTER.get())) {
                    com.alex.test.village.visitors.MerchantLetter.hand(serverPlayer, this, player.getItemInHand(hand));
                    return InteractionResult.SUCCESS;
                }
                if (isReadingLetter()) {                               // his prices are about to change: trade after
                    com.alex.test.village.visitors.MerchantLetter.stillReading(serverPlayer);
                    return InteractionResult.SUCCESS;
                }
                markUiOpened(serverPlayer);
                com.alex.test.village.visitors.MerchantParcels.deliver(serverPlayer);   // anything a merchant owes them
                serverPlayer.openMenu(new SimpleMenuProvider(
                        (id, inventory, ignored) -> new MerchantMenu(id, inventory, this, village),
                        Component.literal(MerchantOdds.title(merchantKind()))),
                        buffer -> MerchantMenu.writeOpeningData(buffer, this, village, serverPlayer));
                return InteractionResult.SUCCESS;
            }
        }
        return InteractionResult.PASS;
    }

    private void migrateLegacyNomad(ServerLevel level) {
        NomadEntity nomad = Legacy.create(DynamicVillages.NOMAD.get(), level);
        if (nomad == null) return;
        nomad.snapTo(getX(), getY(), getZ(), getYRot(), getXRot());
        nomad.setDepartureAtGameTime(getDepartureAtGameTime());
        nomad.setSpawnOrigin(level, getExactSpawnOrigin());
        nomad.setVillageId(villageId);
        nomad.setCustomName(getCustomName());
        nomad.setCustomNameVisible(isCustomNameVisible());
        com.alex.test.village.VillageManager manager = villageId != null
                ? VillageManagerRegistry.get(level.getServer()).get(villageId) : null;
        if (manager != null) {
            nomad.setDepartureAtGameTime(manager.nomads().registerLegacyNomad(
                    level, nomad.getUUID(), nomad.getDepartureAtGameTime()));
        }
        if (level.addFreshEntity(nomad)) {
            DynamicVillages.LOGGER.info("Migrated legacy NOMAD visitor {} to NomadEntity {}.",
                    getUUID(), nomad.getUUID());
            discard();
        } else if (manager != null) {
            manager.nomads().finishNomad(
                    nomad.getUUID(), level.getGameTime(), "legacy migration spawn failed");
        }
    }

    @Override
    public void saveLegacy(CompoundTag tag) {
        super.saveLegacy(tag);
        if (villageId != null) LegacyNbt.putUUID(tag, TAG_VILLAGE, villageId);
        tag.putBoolean(TAG_ARRIVED, merchantArrived);
        tag.putInt(TAG_APPROACH_TICKS, approachTicks);
        ListTag savedOffers = new ListTag();
        for (MerchantOffer offer : offers) {
            CompoundTag line = new CompoundTag();
            line.putString("Profession", offer.profession());
            line.putString("Item", offer.itemId());
            line.putInt("Price", offer.fullPrice());
            savedOffers.add(line);
        }
        tag.put(TAG_OFFERS, savedOffers);
        tag.putBoolean(TAG_OFFERS_READY, offersReady);
        tag.putInt(TAG_CATALOG_VERSION, CATALOG_VERSION);
        tag.putBoolean(TAG_WELCOME, welcomeVisit);
        tag.putInt(TAG_PURSE, purse);
        if (hasMerchantKind()) tag.putString(TAG_MERCHANT_KIND, merchantKind().name());
        if (wares != null) tag.put(TAG_WARES, com.alex.test.village.visitors.MerchantShop.save(wares, registryAccess()));
        tag.putString("MerchantWanted", String.join(",", wanted));
        tag.putBoolean("MerchantWishTold", wishTold);
        tag.put("MerchantGames", games.save());
        tag.putBoolean("MerchantRumour", heardRumour);
        tag.putBoolean("MerchantRumourTold", rumourTold);
        if (hasLetter()) {
            tag.putString("MerchantLetter", letter.name());
            tag.putBoolean("MerchantLetterTold", letterTold);
        }
    }

    @Override
    public void loadLegacy(CompoundTag tag) {
        super.loadLegacy(tag);
        villageId = LegacyNbt.hasUUID(tag, TAG_VILLAGE) ? LegacyNbt.getUUID(tag, TAG_VILLAGE) : null;
        merchantArrived = tag.getBooleanOr(TAG_ARRIVED, false);
        approachTicks = Math.max(0, tag.getIntOr(TAG_APPROACH_TICKS, 0));
        ListTag savedOffers = LegacyNbt.list(tag, TAG_OFFERS, Tag.TAG_COMPOUND);
        java.util.ArrayList<MerchantOffer> loaded = new java.util.ArrayList<>();
        for (int i = 0; i < savedOffers.size(); i++) {
            CompoundTag line = savedOffers.getCompoundOrEmpty(i);
            MerchantOffer offer = new MerchantOffer(line.getStringOr("Profession", ""),
                    line.getStringOr("Item", ""), line.getIntOr("Price", 0));
            // An offer today's rules refuse would sit on the trade screen as
            // a row that can never be sold to.
            if (com.alex.test.village.visitors.MerchantPricing.isTradable(offer)) loaded.add(offer);
        }
        offersReady = tag.getIntOr(TAG_CATALOG_VERSION, 0) == CATALOG_VERSION
                && tag.getBooleanOr(TAG_OFFERS_READY, false);
        offers = offersReady ? List.copyOf(loaded) : List.of();
        welcomeVisit = tag.getBooleanOr(TAG_WELCOME, false);
        String w = tag.getStringOr("MerchantWanted", "");
        wanted = w.isEmpty() ? List.of() : List.of(w.split(","));
        wishTold = tag.getBooleanOr("MerchantWishTold", false);
        games.load(tag.getCompoundOrEmpty("MerchantGames"));
        heardRumour = tag.getBooleanOr("MerchantRumour", false);
        rumourTold = tag.getBooleanOr("MerchantRumourTold", false);
        for (var v : com.alex.test.village.visitors.MerchantLetter.Verdict.values())
            if (v.name().equals(tag.getStringOr("MerchantLetter", ""))) letter = v;
        letterTold = tag.getBooleanOr("MerchantLetterTold", false);
        purse = tag.contains(TAG_PURSE) ? tag.getIntOr(TAG_PURSE, 0) : -1;
        for (MerchantKind k : MerchantKind.values())
            if (k.name().equals(tag.getStringOr(TAG_MERCHANT_KIND, ""))) setMerchantKind(k);
        if (LegacyNbt.contains(tag, TAG_WARES, Tag.TAG_LIST)) {
            wares = new java.util.ArrayList<>(com.alex.test.village.visitors.MerchantShop.load(
                    LegacyNbt.list(tag, TAG_WARES, Tag.TAG_COMPOUND), registryAccess()));
            waresChanged();
        }
        // Legacy ordinal 0 was NOMAD and 1 was MERCHANT. New visitors are always merchants.
        migrateLegacyNomad = tag.contains(LEGACY_TAG_KIND) && tag.getIntOr(LEGACY_TAG_KIND, 0) == 0;
    }
}
