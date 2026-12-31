package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.village.brain.WorkTrouble;
import com.alex.test.village.brain.WorkReason;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.NpcUiInteractionHandler;
import com.alex.test.village.tokens.VillageItemOwnership;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.EveningSchedule;
import com.alex.test.village.brain.FetchFromStorageActivity;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.SickBedActivity;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.brain.VillagerDiary;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.villagers.cleric.potions.PotionKind;
import com.alex.test.village.villagers.cleric.potions.PotionOrders;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.TownHallBuilding;
import com.alex.test.village.chat.VillageDamageAlerts;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.villagers.cleric.ClericBalance;
import com.alex.test.village.villagers.cleric.settings.ClericSettingsSchema;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import com.alex.test.village.villagers.supplies.StorageSupplyRestocker;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * The cleric's working day. Healing always comes first; the rest of the day
 * fills itself in, each part behind its own setting:
 *
 * <ol>
 *   <li><b>Heal.</b> Walks (runs, if they are badly hurt) up to a grown-up
 *       villager and bandages him ({@link Tending}), which needs no bottle.
 *       Children, players, animals and anybody nearly dead get a healing
 *       bottle thrown from up to 14 blocks off ({@link ThrowBottle}). Who
 *       comes first, and who is left for now, is {@link ClericCare}'s call.</li>
 *   <li><b>In a fight</b> it opens an aid post behind the guards
 *       ({@link AidPosts}) and stays there: it throws bottles at whoever is
 *       badly hurt, bandages those who fall back to it, drinks a bottle itself,
 *       and moves to another post when a monster comes near.</li>
 *   <li><b>Bring food</b> to a villager carrying none who cannot get any or is
 *       hungry: from its own spare food, or from storage first, handed over in
 *       a short chat ({@link CareTalk}).</li>
 *   <li><b>Before a raid</b> it brews strength for the guards and hands each
 *       of them a bottle; in the fight it throws weakness at the monster that
 *       hits hardest ({@link FightPotions}).</li>
 *   <li><b>Cheer up</b> the saddest villager nobody has cheered up today, in a
 *       short chat that lifts its mood.</li>
 *   <li><b>Praying:</b> once a day, in the morning, it reads from a book
 *       in the Town Hall for half a minute and ends with a blessing; villagers
 *       nearby feel a little better, once a day each.</li>
 *   <li><b>Brewing:</b> with room on its belt it makes bottles, at a brewing
 *       stand in any village building or by hand ({@link Brewing}); in a raid
 *       also between two waves, at its post. With a full belt and nobody in
 *       need it has time off.</li>
 * </ol>
 *
 * <p>While it walks to someone who needs it, it is not stopped for a chat;
 * on its way to the brewing stand it may be.
 */
public final class ClericActivity extends WorkActivity {

    private enum Duty { NONE, HEAL, FEED, CHEER, EQUIP, PRAYER, BREW, POST, RETREAT, RESCUE }

    /** On call ({@link ClericCallOut}): a monster this close sends the cleric back. */
    private static final double KEEP_AWAY_DIST = 6.0;
    /** At or on the way to its aid post it goes to another one for a monster this close. */
    private static final double POST_KEEP_AWAY = 8.0;
    /** A throw or a sip under way is only broken off for a monster this close (squared). */
    private static final double MOVE_BREAK_DIST_SQ = 4.0 * 4.0;
    private static final int KEEP_AWAY_CHECK_TICKS = 5;
    /** How far off somebody nearly dead may be for it to run out to him, and how long it tries. */
    private static final double SORTIE_DIST = 30.0;
    private static final int SORTIE_TICKS = 120, SORTIE_REST_TICKS = 60;
    /** On the way to a post it thinks again after this long at the earliest. */
    private static final int POST_THINK_TICKS = 30;
    /** Turned back from somebody on the ground: so long not out to him again. */
    private static final int TURNED_BACK_TICKS = 30;
    /** A monster after it and still near at this many looks (4 a second): into a house. */
    private static final int HUNTED_CHECKS = 16;
    /** How far it backs away from a monster that came too close. */
    private static final double RETREAT_DIST = 8.0;
    /** Backing away never takes longer than this before it looks again. */
    private static final int RETREAT_MAX_TICKS = 60;
    /** How far behind a fighting guard it stands to throw (the throw reaches 14). */
    private static final double STANDOFF_DIST = 10.0;
    /** How far behind the nearest guard it waits while standing by. */
    private static final double STANDBY_DIST = 10.0;
    /** The spot behind a guard is worked out again this often: the fight moves. */
    private static final int STANDOFF_RECHECK_TICKS = 20;
    /** Close enough to its standby spot: it stops and watches. */
    private static final double STANDBY_SETTLED_SQ = 2.5 * 2.5;
    /** Farther than this from its standby spot it runs. */
    private static final double STANDBY_RUN_SQ = 20.0 * 20.0;

    /** How often it looks whether its aid post is still a good one. */
    private static final int POST_LOOK_TICKS = 40;
    /** Farther than this from the fight for {@link #POST_FAR_LOOKS} looks in a row: a new post. */
    private static final double POST_FAR = ClericBalance.THROW_RANGE + 4.0;
    private static final int POST_FAR_LOOKS = 3;
    /** The last steps onto the post are taken straight, for this long at most. */
    private static final double POST_STEP_DIST = 2.5, POST_THERE = 0.25;
    private static final int POST_SETTLE_TICKS = 40;
    /** Farther off than this it runs to its post. */
    private static final double POST_RUN_DIST = 6.0;
    /** It ducks from an arrow at most this often. */
    private static final int FLINCH_REST_TICKS = 100;
    /** How often it looks whether the way to somebody on the ground is free, and how near a monster after it sends it back. */
    private static final int RESCUE_LOOK_TICKS = 5;
    private static final double RESCUE_KEEP_AWAY = 4.0, RESCUE_LEAVE = 6.0;
    /** From this near it is put into place beside him. */
    private static final double RESCUE_REACH = 1.2;
    /** While a golem brings him it waits this far from where he will lie: out of the golem's way. */
    private static final double RESCUE_WAITS_AT = 4.5;
    /** No nearer for this long, and no farther off than this: somebody is in the way, it is moved past him. */
    private static final int RESCUE_STUCK_TICKS = 15;
    private static final double RESCUE_SQUEEZE = 2.5, RESCUE_STRAIGHT = 5.0, ONE_STEP = 1.1;
    /** Above this share of its health one crossbow aimed at it does not turn it back. */
    private static final float RESCUE_UNDER_FIRE = 0.6f;
    /** Within this of somebody to be bandaged it stops walking and asks him to wait. */
    private static final double TEND_REACH = 3.0;
    /** How long its place beside a sick bed is believed, from how near it is put there, and how far off it waits while he gets in. */
    private static final int BEDSIDE_TICKS = 60;
    private static final double BEDSIDE_REACH = 0.9, BEDSIDE_WAIT = 3.0;
    /** The walk may end on the tile beside it, a hair out of reach: the move takes the last step itself. It stood there with the bread for a minute. */
    private static final double BEDSIDE_LAST_STEP = 1.5;
    /** For stepping to his side, before the two are put into place exactly. */
    private static final int TEND_STEP_TICKS = 40;

    /** How often a cleric busy with something else looks for someone hurt. */
    private static final int PATIENT_CHECK_TICKS = 20;
    /** Ticks between forced re-paths while following a moving patient. */
    private static final int REPATH_INTERVAL = 30;
    /** Squared drift of the patient from the last walk goal that forces a re-path. */
    private static final double REPATH_DRIFT_SQ = 9.0;
    /** Arrived beside the patient yet still no clear throw for this long: leave it for now. */
    private static final int NO_SIGHT_GIVE_UP_TICKS = 60;
    /** Walking to someone for longer than this means the way is not working out. */
    private static final int APPROACH_GIVE_UP_TICKS = 20 * 60;
    /** A patient skipped for standing near a monster is looked at again after this. */
    private static final long DANGER_SKIP_TICKS = 20L * 10L;

    /** How close, on the level, the cleric stands to talk. */
    private static final double TALK_DIST = 2.6;
    /** From this close it takes the last steps straight at the villager. */
    private static final double FINAL_STEP_DIST = 4.5;
    /** A villager that will not stop for the chat is tried this many times. */
    private static final int TALK_REFUSALS = 6;
    /** After a failed trip for food, bringing food is left alone this long. */
    private static final long FOOD_TRIP_COOLDOWN_TICKS = 20L * 120L;

    /** The last steps onto the tile before the brewing stand end this close to its middle, or after this long. */
    private static final double SETTLE_DIST = 0.3;
    private static final int SETTLE_TICKS = 40;
    /** Further than this from the middle of the tile it cannot reach what stands before it. */
    private static final double OFF_DIST = 1.0;
    /** After a trip that brought no nether wart or melon, the next one waits this long. */
    private static final long GOODS_TRIP_COOLDOWN_TICKS = 20L * 120L;
    /** In a raid it brews at its post once no monster has been fought for this long. */
    private static final long QUIET_AT_POST_TICKS = 200L;

    /** The morning: from sunrise until 10 o'clock. */
    private static final long MORNING_END_DAY_TIME = 4000L;
    /** Reading in the Town Hall before the blessing: 30 seconds. */
    private static final int PRAYER_READ_TICKS = 600;
    /** Villagers this close while it reads feel better at once; at the end, this far. */
    private static final double PRAYER_NEAR = 8.0;
    private static final double BLESSING_RADIUS = 12.0;
    private static final float PRAYER_WELLBEING = 3f;
    private static final String TAG_PRAYER_DAY = "ClericPrayerDay";

    /** Food trips that failed, by cleric, until when bringing food rests. */
    private static final java.util.Map<UUID, Long> FOOD_TRIP_REST = new java.util.HashMap<>();
    /** The same for nether wart and melon. */
    private static final java.util.Map<UUID, Long> GOODS_TRIP_REST = new java.util.HashMap<>();

    private Duty duty = Duty.NONE;
    @Nullable private UUID patientId;
    /** The throw, bandaging, sip or sign it is in the middle of. */
    @Nullable private ClericMove act;
    private final com.alex.test.village.villagers.cleric.ClericMoves.Deck throwDeck =
            com.alex.test.village.villagers.cleric.ClericMoves.Deck.ofThrows();
    /** Where it steps to beside somebody who waits to be bandaged, and for how long already. */
    @Nullable private Vec3 besidePatient;
    private int besideTicks;
    @Nullable private CareTalk talk;
    @Nullable private FetchFromStorageActivity fetch;
    @Nullable private MoveActivity move;
    @Nullable private BlockPos moveGoal;
    private float moveSpeed;
    private int repathTimer;
    /** What {@link #move} said on its last tick. */
    private MoveActivity.Status moveStatus = MoveActivity.Status.RUNNING;
    /**
     * Running for this trip. Set once the patient is badly hurt (or the villager
     * fed is starving) and kept until the duty ends: health bobbing about the line
     * switched the run on and off, and each switch changed the speed and started
     * the route over.
     */
    private boolean hurrying;
    private int dutyTicks;
    private int noSightTicks;
    /** The walk ended two blocks from the patient and it still cannot help him: onto his very tile then, round by the door. */
    private boolean closeIn;
    /** Goes on walking for so long before it tries again from closer by, and how often a door fell shut before it. */
    private int walkOnTicks, shutDoors;
    /** Bottles that stayed in the hand one after the other for the same patient. */
    private int keptBottles;
    @Nullable private UUID keptFor;
    private static final int WALK_ON_TICKS = 30, SHUT_DOORS = 3, KEPT_IN_A_ROW = 3;
    private int patientCheck;
    /** Its own count: with one for both, both counted down each tick, and whoever is hurt out of reach could never come up. */
    private int postCheck;

    @Nullable private NpcEntity visitee;
    private int talkRefusals;

    /** The bottles it is making, or on its way to make; the trip for what goes in. */
    @Nullable private Brewing brewing;
    @Nullable private GetBrewingGoodsActivity goodsTrip;
    private boolean secondTrip;
    /** A player's order: the shelf its finished bottles go to. */
    @Nullable private OrderShelf shelf;
    /** Without a stand: where it goes to brew by hand. */
    @Nullable private BlockPos brewPlace;
    /** Ticks spent on the last steps to its place; -1 while still walking there. */
    private int brewSettle = -1;
    private final com.alex.test.village.villagers.cleric.ClericMoves.Deck brewDeck =
            com.alex.test.village.villagers.cleric.ClericMoves.Deck.ofBrewing();

    @Nullable private BlockPos prayerSpot;
    private int prayerTicks = -1;
    private final com.alex.test.village.brain.QuietReader prayerBook = new com.alex.test.village.brain.QuietReader(true);

    private boolean workedThisSession;
    private String shownLabel = "";

    /** Staying out in a fight this tick ({@link ClericCallOut#staysOut}). */
    private boolean onCall;
    /** Goes into fights for guards and keeps its distance: on call, or a field medic out on a night call. */
    private boolean brave;
    /**
     * Got out of bed (or off its evening) for a badly hurt guard: heals only,
     * and goes back once nobody has needed it for half a minute.
     */
    private final boolean nightCall;
    private int nightIdleTicks;

    public ClericActivity() {
        this(false);
    }

    private ClericActivity(boolean nightCall) {
        this.nightCall = nightCall;
    }

    /** The cleric's work for a night call ({@link ClericCallOut#nightCallReason}). */
    public static ClericActivity nightCall() {
        return new ClericActivity(true);
    }

    public boolean isNightCall() {
        return nightCall;
    }

    /** What it is at, for the Infirmary's window. */
    InfirmaryReport.Doing doing() {
        return switch (duty) {
            case HEAL, RESCUE -> InfirmaryReport.Doing.HEALING;
            case FEED, CHEER, EQUIP -> InfirmaryReport.Doing.VISITING;
            case PRAYER -> InfirmaryReport.Doing.PRAYING;
            case BREW -> shelf != null || act instanceof ShelfMove ? InfirmaryReport.Doing.SHELVING : InfirmaryReport.Doing.BREWING;
            case POST, RETREAT -> InfirmaryReport.Doing.ON_CALL;
            case NONE -> InfirmaryReport.Doing.WORKING;
        };
    }
    private int keepAwayCheck;
    private int blessCheck;
    @Nullable private BlockPos retreatGoal;
    /** The spot behind the guard it is healing or standing by, worked out every so often. */
    @Nullable private BlockPos standoff;
    private int standoffAge;
    /** The guard it is standing by behind, picked again with the spot. */
    @Nullable private NpcEntity standbyGuard;
    /** Ticks to wait after a failed route to its standby spot. */
    private int standbyRetry;

    /** The aid post it goes to or stands on; null while there is none and it waits behind the guards. */
    @Nullable private AidPosts.Found postAt;
    /** Set once it stands there and the post is open. */
    @Nullable private AidPosts.Post post;
    private int postLook, postSettle, postFarLooks;
    private long postChosenAt, nextQuietLook;
    /** Somebody badly hurt out of its reach that it runs out to from its post, and for how much longer. */
    @Nullable private UUID sortie;
    private int sortieTicks;
    private long nextSortieAt;
    /** A monster near has picked this cleric, and at how many looks lately. */
    private boolean hunted;
    private int huntedChecks;
    /** The tile it was driven from last; kept through a retreat, until the next post is chosen. */
    @Nullable private BlockPos drivenFrom;
    /** Whose own business took him from its hands: not bandaged again until then, a bottle he still gets. */
    @Nullable private java.util.UUID calledAway;
    private long calledAwayUntil;
    private static final int CALLED_AWAY_TICKS = 60;
    /** Bandaging him did not work out where they stood: bottles for so long. It tried the same again for five minutes (12-27). */
    private static final int NO_PLACE_TICKS = 400;
    /** Whom it turned back from last, and until when it does not set out to him again. */
    @Nullable private java.util.UUID turnedBackFrom;
    private long turnedBackUntil;
    /** A guard is fighting a monster near by, now or a moment ago. */
    private long lastFightAt = Long.MIN_VALUE;
    private int fightLook, drinkLook;
    /** Somebody who was knocked down and that it is getting up, or waiting to get at. */
    @Nullable private KnockedDown rescue;
    private int rescueLook;
    /** The nearest it came to the place it kneels at, and for how many ticks it has not come nearer. */
    private double rescueNearest;
    private int rescueStuck;
    /** No path leads the last blocks to him: it goes straight. */
    private boolean rescueStraight;
    private long nextRescueAt;
    /** At its post: whether a guard is awake near it, looked at once a second. */
    private boolean guardNear = true;
    private long nextGuardLook;
    private int seenHurtAt = Integer.MIN_VALUE;
    private long nextFlinchAt;

    // =========================================================================
    // WorkActivity contract
    // =========================================================================

    @Override
    protected Status doTick(Context ctx) {
        ProfessionSettings settings = ClericCare.settings(ctx.npc());
        if (!settings.getBool(ClericSettingsSchema.WORK_ENABLED)) return Status.DONE;
        int level = ctx.brain().clericSkillLevel();

        onCall = ClericCallOut.staysOut(ctx, false);
        // Out of bed for a hurt guard at night: as brave as on call, if fit and allowed.
        brave = onCall || (nightCall && ClericCallOut.braveOnNightCall(ctx.npc(), ctx.level().getGameTime()));
        lookForFight(ctx);
        if (tickRescue(ctx)) return Status.RUNNING;
        // The field medic keeps its distance: a monster close by sends it to
        // another post, or back a few blocks. In the middle of a move only if
        // the monster is right on top of it.
        if (brave && duty != Duty.RETREAT && --keepAwayCheck <= 0) {
            keepAwayCheck = KEEP_AWAY_CHECK_TICKS;
            Mob close = duty == Duty.POST
                    ? ClericCallOut.nearestDanger(ctx.level(), ctx.npc(), POST_KEEP_AWAY)
                    : ClericCallOut.nearestMonster(ctx.level(), ctx.npc(), KEEP_AWAY_DIST);
            hunted = close != null && close.getTarget() == ctx.npc();
            // A vindicator runs as fast as it does: no use trying to shake it off for long.
            huntedChecks = hunted ? huntedChecks + (isFast(close) ? 3 : 1) : Math.max(0, huntedChecks - 1);
            if (huntedChecks > HUNTED_CHECKS) {
                runForShelter(ctx, close);
                return Status.RUNNING;
            }
            if (duty == Duty.POST && postAt != null && post == null && act == null) {
                // On the way to a post it runs on, whoever is behind it, as long as the post itself is
                // still a good one: choosing anew at every look, it ran to and fro between two of them.
                if (ctx.level().getGameTime() - postChosenAt >= POST_THINK_TICKS
                        && !AidPosts.isStillGood(ctx.level(), ctx.npc(), postAt, KEEP_AWAY_DIST)
                        && !moveToNextPost(ctx, "monsters there")) {
                    if (close != null) beginRetreat(ctx, close);
                }
            } else if (close != null && (act == null || ctx.npc().distanceToSqr(close) < MOVE_BREAK_DIST_SQ)) {
                if (duty != Duty.POST || !moveToNextPost(ctx, close.getName().getString() + " too close")) beginRetreat(ctx, close);
            }
        }
        if (duckOrRun(ctx)) return Status.RUNNING;

        if (act != null) {
            if (post != null) AidPosts.keep(post, ctx.level().getGameTime());
            // The stand stays its own through a long move too: its claim ran out in the middle of one.
            if (brewing != null) brewing.keep(ctx);
            if (act.tick(ctx)) {
                boolean fedInBed = act instanceof BedCare && duty == Duty.FEED;
                if (fedInBed) ClericCare.markUnreachable(ctx.npc(), visitee.getUUID(), ctx.level().getGameTime(), DANGER_SKIP_TICKS);
                if (act instanceof Tending tending && tending.calledAway() != null) {
                    // Asked again at once he says yes and is called off again: it began and broke off ten times a second.
                    calledAway = tending.calledAway();
                    calledAwayUntil = ctx.level().getGameTime() + (tending.noPlace() ? NO_PLACE_TICKS : CALLED_AWAY_TICKS);
                }
                ThrowBottle thrown = act instanceof ThrowBottle bottle ? bottle : null;
                endAct(ctx);
                if (fedInBed) leaveDuty(ctx);
                if (thrown != null) afterThrow(ctx, thrown);
                workedThisSession = true;
                // The same patient again straight away if it still needs it,
                // unless someone much worse off turned up during the throw.
                patientCheck = 0;
                postCheck = 0;
            }
            return Status.RUNNING;
        }
        if (talk == null && fetch == null && duty != Duty.RETREAT && beginOwnMove(ctx, settings, level)) return Status.RUNNING;
        // Its visit stays booked through the food trip and the chat.
        if (visitee != null) ClericCare.claimVisit(ctx.npc(), visitee, ctx.level().getGameTime());
        if (talk != null) {
            if (talk.tick(ctx)) finishTalk(ctx, level);
            return Status.RUNNING;
        }

        // Someone hurt comes before everything else, and someone much worse
        // off before the patient it is on its way to: it used to see nobody
        // else until that patient was well.
        // Not while guards are fighting: then it stays at its post, and who gets
        // what is decided there (tickPost).
        if (onCall && (fightOn(ctx) || alarmOn(ctx) && nobodyHurtNear(ctx, settings, level))) {
            if (duty != Duty.POST && duty != Duty.RETREAT) beginPost(ctx);
        } else if (duty != Duty.RETREAT && !(post != null && post.isExpectingSomebody(ctx.level().getGameTime()))
                && --patientCheck <= 0) {
            patientCheck = PATIENT_CHECK_TICKS;
            LivingEntity patient = ClericCare.pickPatient(ctx, settings, level, false, brave,
                    who -> canHelp(ctx, settings, who, level));
            if (patient != null && (duty != Duty.HEAL || worseOffThanPatient(ctx, patient))
                    && !feedingFirst(patient)) {
                if (duty == Duty.HEAL) {
                    diary(ctx, "CLERIC leaving its patient for " + ClericCare.nameOf(patient) + ", who is worse off");
                }
                beginHeal(ctx, patient);
            }
        }

        if (fetch != null) {
            tickFoodTrip(ctx);
            return Status.RUNNING;
        }

        dutyTicks++;
        switch (duty) {
            case HEAL -> tickHeal(ctx, settings, level);
            case FEED, CHEER, EQUIP -> tickVisit(ctx, level);
            case PRAYER -> tickPrayer(ctx, level);
            case BREW -> tickBrew(ctx, level);
            case POST -> tickPost(ctx, settings, level);
            case RETREAT -> tickRetreat(ctx);
            case NONE -> {
                if (!chooseDuty(ctx, settings)) return endSession(ctx);
            }
        }
        return Status.RUNNING;
    }

    @Override
    protected void doStop(Context ctx) {
        // However the night call ends, the next one waits: a minute, or five if it healed nobody.
        if (nightCall) {
            ClericCallOut.nightCallEnded(ctx.npc(), ctx.level().getGameTime(), workedThisSession);
            diary(ctx, "CLERIC night call over");
        }
        endAct(ctx);
        if (talk != null) talk.stop(ctx);
        talk = null;
        if (fetch != null) fetch.stop(ctx);
        fetch = null;
        leaveDuty(ctx);
        ctx.npc().setRunning(false);
        ctx.npc().clearDisplayItem();
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.model().stopMoving();
    }

    @Override
    public boolean isMovingPhase() {
        return move != null || fetch != null || goodsTrip != null;
    }

    /** On its way to someone hurt, hungry or sad it does not stop to chat; on its way to brew it may. */
    @Override
    public boolean allowsChatWhileWalking() {
        return duty == Duty.BREW && brewSettle < 0 || duty == Duty.PRAYER || duty == Duty.NONE;
    }

    /** A throw or a chat in progress is finished before routine business (a snack, a top-up) cuts in. On its way to somebody on the ground not even starving does: the meal took half his time. */
    @Override
    public boolean allowsRoutineInterruption() {
        return act == null && talk == null && duty != Duty.RETREAT && duty != Duty.RESCUE && !(post != null && post.isExpectingSomebody(post.cleric.level().getGameTime()));
    }

    /** Another cleric may not stop it for its own scratches: on its way to somebody on the ground or beside him, or in the middle of a move in a fight. */
    public boolean isNotToBeHeld() {
        return duty == Duty.RESCUE || act instanceof RescueMove || onCall && act != null;
    }

    // =========================================================================
    // Choosing what to do
    // =========================================================================

    private boolean chooseDuty(Context ctx, ProfessionSettings settings) {
        // A fight on: no food runs, chats or rounds; it waits behind the guards.
        if (onCall) {
            beginPost(ctx);
            return true;
        }
        // A night call heals and nothing else; half a minute with nobody to
        // heal and it goes back to bed.
        if (nightCall) {
            if (++nightIdleTicks > ClericCallOut.QUIET_TICKS) return false;
            label(ctx, "on call");
            if (nightIdleTicks % 40 == 0) lookAtSomeoneNear(ctx);
            return true;
        }
        long now = ctx.level().getGameTime();
        // Half its belt gone, after a fight: that first.
        int level = ctx.brain().clericSkillLevel();
        if (ClericBottles.left(ctx.npc(), level) <= ClericBalance.bottles(level) / 2 && wantsToBrew(ctx, settings, level)) {
            beginBrewing(ctx);
            return true;
        }
        if (settings.getBool(ClericSettingsSchema.BRING_FOOD) && !foodTripsResting(ctx, now)) {
            NpcEntity hungry = ClericCare.pickFoodRecipient(ctx, false);
            if (hungry != null) {
                beginVisit(ctx, Duty.FEED, hungry);
                return true;
            }
        }
        NpcEntity guard = FightPotions.guardToEquip(ctx);
        if (guard != null) {
            beginVisit(ctx, Duty.EQUIP, guard);
            return true;
        }
        if (settings.getBool(ClericSettingsSchema.CHEER_UP)) {
            NpcEntity sad = ClericCare.pickSadVillager(ctx);
            if (sad != null) {
                beginVisit(ctx, Duty.CHEER, sad);
                return true;
            }
        }
        if (settings.getBool(ClericSettingsSchema.MORNING_PRAYER) && prayerDue(ctx)) {
            beginPrayer(ctx);
            return true;
        }
        if (wantsToBrew(ctx, settings, level)) {
            beginBrewing(ctx);
            return true;
        }
        return false;
    }

    private Status endSession(Context ctx) {
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        return workedThisSession ? Status.DONE : Status.FAILED;
    }

    /** Drops whatever duty is under way: walk, claim, post, pose. Not a throw or chat. */
    private void leaveDuty(Context ctx) {
        cancelMove(ctx);
        letGoOfPatient(ctx);
        leavePost();
        bedside = null;
        postLook = 0;
        if (patientId != null) ClericCare.release(ctx.npc(), patientId);
        patientId = null;
        if (visitee != null) ClericCare.releaseVisit(ctx.npc(), visitee.getUUID());
        visitee = null;
        stopBrewing(ctx);
        // Called away before it began to read: another cleric may still lead the prayer.
        if (duty == Duty.PRAYER && prayerTicks < 0) ClericCare.releasePrayer(ctx.mgr().getVillageId(), ctx.npc());
        prayerSpot = null;
        retreatGoal = null;
        standoff = null;
        standoffAge = 0;
        standbyGuard = null;
        standbyRetry = 0;
        VillagerAnimationState pose = ctx.npc().getAnimation();
        prayerBook.stop();
        if (pose.isLibraryMove() || pose == VillagerAnimationState.READ || pose.isClericWork()) {
            ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        }
        prayerTicks = -1;
        ctx.npc().setRunning(false);
        hurrying = false;
        duty = Duty.NONE;
        dutyTicks = 0;
        noSightTicks = 0;
        closeIn = false;
        walkOnTicks = 0;
        shutDoors = 0;
        talkRefusals = 0;
    }

    // =========================================================================
    // Healing
    // =========================================================================

    private void beginHeal(Context ctx, LivingEntity patient) {
        if (fetch != null) {
            fetch.stop(ctx);
            fetch = null;
        }
        leaveDuty(ctx);
        nightIdleTicks = 0;
        duty = Duty.HEAL;
        patientId = patient.getUUID();
        ClericCare.claim(ctx.npc(), patient, ctx.level().getGameTime());
        diary(ctx, String.format("CLERIC patient %s (hp %.1f/%.1f, %.1f blocks)", ClericCare.nameOf(patient),
                patient.getHealth(), patient.getMaxHealth(), Math.sqrt(ctx.npc().distanceToSqr(patient))));
        // Players in town were just told this villager was hurt: say help is on the way.
        if (patient instanceof NpcEntity npc && ClericCare.brainOf(ctx.mgr(), npc) != null
                && VillageDamageAlerts.recentlyAlertedHurt(ctx.mgr(), npc.getNpcId(),
                        ctx.level().getGameTime(), 20L * 30L)) {
            VillageDamageAlerts.announceHelpComing(ctx.mgr(), ctx.level(), ctx.npc(), npc);
        }
    }

    private void tickHeal(Context ctx, ProfessionSettings settings, int level) {
        LivingEntity patient = ClericCare.resolve(ctx, patientId);
        int startAt = ClericCare.startHealing(ctx.npc(), settings);
        if (patient == null || !ClericCare.needsHealing(ctx, patient, startAt, level)) {
            // Well again, gone or dead: look for the next one straight away.
            leaveDuty(ctx);
            patientCheck = 0;
            postCheck = 0;
            return;
        }
        long now = ctx.level().getGameTime();
        ClericCare.claim(ctx.npc(), patient, now);
        String name = ClericCare.nameOf(patient);

        if (patient instanceof NpcEntity npc && SickBedActivity.of(npc) != null) {
            SickBedActivity bed = SickBedActivity.of(npc);
            if (SickBeds.isLeftToBed(npc)) {
                leaveDuty(ctx);
                return;
            }
            if (npc.isSleeping() || !ClericCare.needsBottleNow(npc)) {
                atSickBed(ctx, npc, bed, level, name, ItemStack.EMPTY);
                return;
            }
        }

        int bottles = ClericBottles.left(ctx.npc(), level);
        // Bandaged, if he is one who can be and has the time; a bottle for the others, and for one nearly dead.
        boolean kneels = Tending.canKneel(patient) && patient instanceof NpcEntity npc && ClericCare.brainOf(ctx.mgr(), npc) != null
                && (besidePatient != null || ClericCare.brainOf(ctx.mgr(), npc).isFreeToChat()) && !isCalledAway(ctx, npc);
        boolean bottleNow = !kneels || ClericCare.needsBottleNow(patient);
        boolean walksOn = walkOnTicks > 0 && --walkOnTicks > 0;
        if (!walksOn && bottles > 0 && bottleNow && besidePatient == null && ClericCare.inThrowRange(ctx.npc(), patient)
                && (kneels || worthOne(ctx, settings, patient, level, bottles))) {
            cancelMove(ctx);
            // Its walk shuts the door it was going through: the throw was clear a moment ago and is no longer.
            if (!ClericCare.inThrowRange(ctx.npc(), patient)) {
                goThroughDoor(ctx, patient.getUUID(), name);
                return;
            }
            label(ctx, "healing " + name);
            act = new ThrowBottle(ctx, patient, level, settings, throwDeck);
            noSightTicks = 0;
            closeIn = false;
            return;
        }
        if (kneels && !walksOn && stepBeside(ctx, (NpcEntity) patient, level, name)) return;
        if (!kneels && (bottles <= 0 || !worthOne(ctx, settings, patient, level, bottles))) {
            // Busy, asleep or a child, and no bottle to spare for it: another look in ten seconds.
            diary(ctx, "CLERIC " + name + " cannot be bandaged now, and " + (bottles <= 0 ? "no bottle is left" : "it is not worth a bottle"));
            ClericCare.markUnreachable(ctx.npc(), patient.getUUID(), now, DANGER_SKIP_TICKS);
            leaveDuty(ctx);
            return;
        }
        // The field medic goes to a guard in a fight anyway: not to the guard,
        // but to a spot a few blocks behind it, away from the monster.
        Mob threat = ClericCallOut.nearestMonster(ctx.level(), patient, ClericCare.DANGER_RADIUS);
        if (threat != null && brave && ClericCare.isDefender(patient)) {
            if (dutyTicks > APPROACH_GIVE_UP_TICKS) {
                giveUpBriefly(ctx, patient.getUUID(), name, "the walk took too long");
                return;
            }
            if (standoff == null || --standoffAge <= 0) {
                standoffAge = STANDOFF_RECHECK_TICKS;
                standoff = ClericCallOut.standoffSpot(ctx.level(), patient, threat, ctx.npc(), STANDOFF_DIST);
            }
            if (standoff == null) {
                diary(ctx, "CLERIC no safe spot behind " + name + "; looking again in a moment");
                ClericCare.markUnreachable(ctx.npc(), patient.getUUID(), now, DANGER_SKIP_TICKS / 2);
                leaveDuty(ctx);
                return;
            }
            if (ClericCare.badlyHurt(patient)) hurrying = true;
            label(ctx, (hurrying ? "running to " : "going to ") + name);
            MoveActivity.Status status = walkTo(ctx, standoff,
                    hurrying ? ClericBalance.RUN_SPEED : VillagerModel.WALK_SPEED, hurrying);
            if (status == MoveActivity.Status.FAILED) {
                giveUpBriefly(ctx, patient.getUUID(), name, "no way behind them");
            } else if (status == MoveActivity.Status.DONE) {
                if (++noSightTicks > NO_SIGHT_GIVE_UP_TICKS) giveUpBriefly(ctx, patient.getUUID(), name, "no clear throw");
            }
            return;
        }
        // Walking up to a fight only ends in running away from it and back.
        // Not for the field medic and a guard whose only monsters are out of
        // its sight (in a cave below, behind a wall): it walks straight up.
        if (!(brave && ClericCare.isDefender(patient)) && ClericCare.dangerNear(ctx, patient)) {
            diary(ctx, "CLERIC " + name + " has a monster close by; waiting for it to be safe");
            ClericCare.markUnreachable(ctx.npc(), patient.getUUID(), now, DANGER_SKIP_TICKS);
            leaveDuty(ctx);
            return;
        }
        if (dutyTicks > APPROACH_GIVE_UP_TICKS) {
            giveUpOn(ctx, patient.getUUID(), name, "the walk took too long");
            return;
        }

        if (ClericCare.badlyHurt(patient)) hurrying = true;
        label(ctx, (hurrying ? "running to " : "going to ") + name);
        MoveActivity.Status status = walkTo(ctx, patient.blockPosition(),
                hurrying ? ClericBalance.RUN_SPEED : VillagerModel.WALK_SPEED, hurrying, closeIn);
        if (status == MoveActivity.Status.FAILED) {
            giveUpOn(ctx, patient.getUUID(), name, "no way there");
        } else if (status == MoveActivity.Status.DONE) {
            // Two blocks off is "there" for a walk: with a wall between, or a door frame a bottle would break on, right up to him.
            if (!closeIn) {
                closeIn = true;
                cancelMove(ctx);
                return;
            }
            // Beside them, yet no clear throw: a fence, a window, a corner.
            if (++noSightTicks > NO_SIGHT_GIVE_UP_TICKS) giveUpOn(ctx, patient.getUUID(), name, "no clear throw");
        }
    }

    /** Whether there is anything it could do for {@code who} now: on its way to somebody it could not help, it closed its post for nothing. */
    private boolean canHelp(Context ctx, ProfessionSettings settings, LivingEntity who, int level) {
        return who.getUUID().equals(patientId) || couldHelp(ctx, settings, who, level);
    }

    /** The same, asked before it goes to work at all. */
    private static boolean couldHelp(Context ctx, ProfessionSettings settings, LivingEntity who, int level) {
        return canBeBandaged(ctx, who)
                || who instanceof NpcEntity npc && SickBedActivity.of(npc) != null && SickBedActivity.of(npc).isWorthComing()
                || worthOne(ctx, settings, who, level, ClericBottles.left(ctx.npc(), level));
    }

    /** Somebody badly hurt it could do something for; from indoors only one it cannot throw at from there. */
    static boolean isNeededOutside(Context ctx, boolean indoors) {
        ProfessionSettings settings = ClericCare.settings(ctx.npc());
        int level = ctx.brain().clericSkillLevel();
        return ClericCare.pickPatient(ctx, settings, level, false, true, who -> ClericCare.badlyHurt(who)
                && !(indoors && ClericCare.inThrowRange(ctx.npc(), who)) && couldHelp(ctx, settings, who, level)) != null;
    }

    private static boolean canBeBandaged(Context ctx, LivingEntity who) {
        return Tending.canKneel(who) && who instanceof NpcEntity npc && ClericCare.brainOf(ctx.mgr(), npc) != null
                && ClericCare.brainOf(ctx.mgr(), npc).isFreeToChat();
    }

    /** Whether to spend a bottle on somebody who cannot be bandaged: in quiet times on any wound that calls for the cleric, while some are left. */
    private static boolean worthOne(Context ctx, ProfessionSettings settings, LivingEntity patient, int level, int bottles) {
        return ClericCare.isWorthABottle(ctx, settings, patient, level, bottles)
                || bottles > ClericBalance.bottles(level) / 2 && !(patient instanceof NpcEntity npc && npc.isSleeping());
    }

    /**
     * The last steps to somebody who can be bandaged where he is: he is asked to
     * wait, the cleric steps to his side, and the bandaging begins.
     *
     * @return false while still too far off (it goes on walking up to him)
     */
    private boolean stepBeside(Context ctx, NpcEntity patient, int level, String name) {
        NpcEntity cleric = ctx.npc();
        VillagerBrain brain = ClericCare.brainOf(ctx.mgr(), patient);
        if (besidePatient == null) {
            double flat = Math.hypot(patient.getX() - cleric.getX(), patient.getZ() - cleric.getZ());
            if (flat > TEND_REACH || Math.abs(patient.getY() - cleric.getY()) > 0.6 || !cleric.hasLineOfSight(patient)) return false;
            if (ClericCare.dangerNear(ctx, patient)) return false;
            besidePatient = Tending.placeBeside(ctx.level(), cleric, patient);
            besideTicks = 0;
            if (besidePatient == null || !brain.requestCareHold(cleric, TEND_STEP_TICKS + 20)) {
                besidePatient = null;
                giveUpBriefly(ctx, patient.getUUID(), name, "no room beside them");
                return true;
            }
            cancelMove(ctx);
            // As before a throw: the door it held open has shut, and its place is in it or behind it.
            if (!Tending.isFree(ctx.level(), cleric, besidePatient) || !Tending.isOpenBetween(ctx.level(), cleric, besidePatient, patient.position())
                    || !cleric.hasLineOfSight(patient)) {
                letGoOfPatient(ctx);
                goThroughDoor(ctx, patient.getUUID(), name);
                return true;
            }
            label(ctx, "bandaging " + name);
        }
        double off = Math.hypot(besidePatient.x - cleric.getX(), besidePatient.z - cleric.getZ());
        if (!brain.isHeldBy(cleric)) {
            besidePatient = null;
            return false;
        }
        if (off > POST_THERE && ++besideTicks < TEND_STEP_TICKS) {
            cleric.getMoveControl().setWantedPosition(besidePatient.x, besidePatient.y, besidePatient.z, VillagerModel.WALK_SPEED);
            return true;
        }
        if (off > 1.0) {
            letGoOfPatient(ctx);
            giveUpBriefly(ctx, patient.getUUID(), name, "could not step up to them");
            return true;
        }
        // His floor, not where its own feet are now: that may be the edge of the bed beside him.
        Vec3 at = besidePatient;
        // More than a scratch, and time: it looks him over, and may give him a bottle for it if one is about enough.
        float missing = patient.getMaxHealth() - patient.getHealth();
        if (!onCall && missing > ClericBalance.SCRATCH) {
            boolean bottle = missing <= ClericBalance.healAmount(level) * 1.25f && ClericBottles.left(cleric, level) > ClericBalance.bottles(level) / 2
                    && cleric.getRandom().nextBoolean();
            act = Tending.onHouseCall(ctx, patient, at, patient.position(), brain, level, bottle);
        } else {
            act = new Tending(ctx, patient, at, patient.position(), brain, level, 1f);
        }
        besidePatient = null;
        return true;
    }

    // =========================================================================
    // At a sick bed (Infirmary)
    // =========================================================================

    /** Its place beside the bed it goes to, and for how long it is still believed. */
    @Nullable private BedCare.Place bedside;
    private int bedsideAge;

    /** Goes to {@code patient}, who lies in a sick bed or is just getting into it, and looks after him there or hands him {@code gift}. */
    private void atSickBed(Context ctx, NpcEntity patient, SickBedActivity bed, int level, String name, ItemStack gift) {
        NpcEntity cleric = ctx.npc();
        boolean feeding = !gift.isEmpty();
        if (dutyTicks > APPROACH_GIVE_UP_TICKS) {
            giveUpOn(ctx, patient.getUUID(), name, "it took too long to get to the sick bed");
            return;
        }
        if (bedside == null || --bedsideAge <= 0) {
            bedside = BedCare.find(ctx, bed, feeding);
            bedsideAge = BEDSIDE_TICKS;
            if (bedside == null) {
                giveUpBriefly(ctx, patient.getUUID(), name, "no room beside the sick bed");
                return;
            }
        }
        if (feeding ? ClericCare.isStarving(ctx.mgr(), patient) : ClericCare.badlyHurt(patient)) hurrying = true;
        double off = Math.hypot(bedside.at().x - cleric.getX(), bedside.at().z - cleric.getZ());
        boolean level0 = Math.abs(bedside.at().y - cleric.getY()) < 0.6;
        // He is still getting in: out of his way until he lies there.
        boolean waits = !patient.isSleeping() && level0 && off < BEDSIDE_WAIT;
        boolean arrived = move != null && moveStatus == MoveActivity.Status.DONE && bedside.tile().equals(moveGoal);
        if (waits || level0 && off < (arrived ? BEDSIDE_LAST_STEP : BEDSIDE_REACH)) {
            cancelMove(ctx);
            label(ctx, (feeding ? "feeding " : "looking after ") + name);
            com.alex.test.entity.NpcUiInteractionHandler.faceEntity(cleric, patient, true);
            if (!waits && bed.mayBeVisited()) {
                act = new BedCare(ctx, patient, bed, bedside, level, gift);
                bedside = null;
            }
            return;
        }
        label(ctx, (feeding ? "bringing food to " : hurrying ? "running to " : "going to ") + name);
        MoveActivity.Status status = walkTo(ctx, bedside.tile(), hurrying ? ClericBalance.RUN_SPEED : VillagerModel.WALK_SPEED, hurrying, true);
        if (status == MoveActivity.Status.FAILED) giveUpBriefly(ctx, patient.getUUID(), name, "no way to the sick bed");
    }

    /** Asked to wait for the bandage, and it did not come to that. */
    private void letGoOfPatient(Context ctx) {
        if (besidePatient == null) return;
        besidePatient = null;
        if (ClericCare.resolve(ctx, patientId) instanceof NpcEntity npc) {
            VillagerBrain brain = ClericCare.brainOf(ctx.mgr(), npc);
            if (brain != null) brain.releaseCareHold(ctx.npc());
        }
    }

    /**
     * Bringing food to a villager comes before healing that same one, unless it
     * is nearly dead: food ends its starving, a heal only uses one of its three (10-19).
     */
    private boolean feedingFirst(LivingEntity patient) {
        return duty == Duty.FEED && patient == visitee && !ClericCare.nearlyDead(patient);
    }

    /** Whether {@code other} is so much worse off than the current patient that the cleric goes to it instead. */
    private boolean worseOffThanPatient(Context ctx, LivingEntity other) {
        if (other.getUUID().equals(patientId)) return false;
        LivingEntity patient = ClericCare.resolve(ctx, patientId);
        return patient == null || ClericCare.clearlyWorse(ctx.npc(), other, patient,
                ClericCare.settings(ctx.npc()).getBool(ClericSettingsSchema.GUARDS_FIRST));
    }

    /** Whoever it wants to help is behind a door that falls shut as soon as it stops: on through it, and then once more. */
    private void goThroughDoor(Context ctx, UUID who, String name) {
        if (++shutDoors > SHUT_DOORS) {
            giveUpBriefly(ctx, who, name, "a door between them");
            return;
        }
        closeIn = true;
        walkOnTicks = WALK_ON_TICKS;
    }

    /**
     * A bottle that stayed in the hand: nearer first, and after a few of them somebody else. It swung its arm at the
     * same wall for six minutes, and nobody else was helped.
     */
    private void afterThrow(Context ctx, ThrowBottle thrown) {
        if (thrown.threw()) keptBottles = 0;
        if (!thrown.kept()) return;
        UUID who = thrown.patientId();
        keptBottles = who.equals(keptFor) ? keptBottles + 1 : 1;
        keptFor = who;
        boolean healing = duty == Duty.HEAL && who.equals(patientId);
        if (keptBottles < KEPT_IN_A_ROW) {
            // In a fight not a moment is lost: the guard moves on by himself.
            if (healing && !onCall) {
                closeIn = true;
                walkOnTicks = WALK_ON_TICKS;
            }
            return;
        }
        keptBottles = 0;
        if (healing) giveUpBriefly(ctx, who, thrown.patientName(), "something is always in the way");
        else ClericCare.markUnreachable(ctx.npc(), who, ctx.level().getGameTime(), DANGER_SKIP_TICKS / 2);
    }

    /** A guard in a fight it could not get behind: the fight moves, so it looks again in ten seconds, not a minute. */
    private void giveUpBriefly(Context ctx, UUID who, String name, String why) {
        diary(ctx, "CLERIC could not get to " + name + " (" + why + "); looking again in 10 s");
        ClericCare.markUnreachable(ctx.npc(), who, ctx.level().getGameTime(), DANGER_SKIP_TICKS);
        leaveDuty(ctx);
    }

    private void giveUpOn(Context ctx, UUID who, String name, String why) {
        diary(ctx, "CLERIC could not reach " + name + " (" + why + "); leaving them for a minute");
        ClericCare.markUnreachable(ctx.npc(), who, ctx.level().getGameTime(), ClericCare.UNREACHABLE_TICKS);
        leaveDuty(ctx);
    }

    // =========================================================================
    // Bringing food and cheering up
    // =========================================================================

    private void beginVisit(Context ctx, Duty kind, NpcEntity who) {
        leaveDuty(ctx);
        duty = kind;
        visitee = who;
        ClericCare.claimVisit(ctx.npc(), who, ctx.level().getGameTime());
        diary(ctx, "CLERIC " + (kind == Duty.FEED ? "bringing food to " : kind == Duty.EQUIP ? "bringing a potion of strength to " : "going to cheer up ")
                + ClericCare.nameOf(who));
        if (kind == Duty.FEED && spareFood(ctx) <= 0) {
            int want = ClericBalance.FOOD_KEPT + ClericBalance.FOOD_GIVEN
                    - StorageSupplyRestocker.countCarriedFood(ctx);
            fetch = FetchFromStorageActivity.forResource(StorageBuilding.ResourceType.FOOD,
                    Math.max(1, want), "cleric_food");
            label(ctx, "getting food for " + ClericCare.nameOf(who));
        }
    }

    private void tickFoodTrip(Context ctx) {
        Status status = fetch.tickOuter(ctx);
        if (status == Status.RUNNING) return;
        fetch.stop(ctx);
        fetch = null;
        if (status == Status.FAILED || spareFood(ctx) <= 0) {
            diary(ctx, "CLERIC found no food to bring; resting that for two minutes");
            FOOD_TRIP_REST.put(ctx.npc().getUUID(), ctx.level().getGameTime() + FOOD_TRIP_COOLDOWN_TICKS);
            leaveDuty(ctx);
        }
    }

    private static boolean foodTripsResting(Context ctx, long now) {
        Long until = FOOD_TRIP_REST.get(ctx.npc().getUUID());
        return until != null && until > now && until - now <= FOOD_TRIP_COOLDOWN_TICKS;
    }

    /** Food it can give away and still keep its own few. */
    private static int spareFood(Context ctx) {
        return StorageSupplyRestocker.countCarriedFood(ctx) - ClericBalance.FOOD_KEPT;
    }

    private void tickVisit(Context ctx, int level) {
        NpcEntity who = visitee;
        VillagerBrain brain = who == null ? null : ClericCare.brainOf(ctx.mgr(), who);
        long now = ctx.level().getGameTime();
        long day = EveningSchedule.dayIndex(ctx.level().getDayTime());
        if (who == null || brain == null || !who.isAlive()
                || (duty == Duty.FEED && !brain.wantsFoodBrought(who))
                || (duty == Duty.EQUIP && (FightPotions.hasStrength(who) || FightPotions.strength(ctx.npc()) <= 0))
                || (duty == Duty.CHEER && (brain.needs().wellbeing > com.alex.test.village.stats.WellbeingSystem.SAD_THRESHOLD + 5f
                        || ClericCare.cheeredToday(who, day)))) {
            leaveDuty(ctx);
            return;
        }
        String name = ClericCare.nameOf(who);
        SickBedActivity bed = SickBedActivity.of(who);
        if (bed != null) {
            if (duty == Duty.FEED && bed.isWorthComing()) atSickBed(ctx, who, bed, level, name, giftStack(ctx));
            else leaveDuty(ctx);
            return;
        }
        if (dutyTicks > APPROACH_GIVE_UP_TICKS) {
            giveUpOn(ctx, who.getUUID(), name, "the walk took too long");
            return;
        }
        double dx = who.getX() - ctx.npc().getX();
        double dz = who.getZ() - ctx.npc().getZ();
        double flat = Math.sqrt(dx * dx + dz * dz);
        boolean level0 = Math.abs(who.getY() - ctx.npc().getY()) < 1.0;

        if (flat <= TALK_DIST && level0 && ctx.npc().hasLineOfSight(who)) {
            cancelMove(ctx);
            if (duty == Duty.EQUIP && FightPotions.isResting(who, brain)) {
                NpcUiInteractionHandler.faceEntity(ctx.npc(), who, true);
                beginAct(ctx, ClericGesture.bedside(ctx, who), "leaving a potion for " + name);
                return;
            }
            if (!brain.isFreeToChat()) {
                // Busy for a moment (eating, a chat of its own): wait close by.
                if (++talkRefusals > TALK_REFUSALS * 20) giveUpOn(ctx, who.getUUID(), name, "it would not stop");
                return;
            }
            CareTalk next = duty == Duty.FEED
                    ? CareTalk.feed(who, brain, giftStack(ctx))
                    : duty == Duty.EQUIP ? CareTalk.strength(who, brain)
                    : CareTalk.cheer(who, brain, ClericBalance.cheerUpAmount(level));
            if (next.begin(ctx)) {
                talk = next;
                label(ctx, (duty == Duty.FEED ? "feeding " : duty == Duty.EQUIP ? "giving a potion to " : "cheering up ") + name);
            } else if (++talkRefusals > TALK_REFUSALS * 20) {
                giveUpOn(ctx, who.getUUID(), name, "it would not stop");
            }
            return;
        }
        if (duty == Duty.FEED && brain.isStarving()) hurrying = true;
        boolean hurry = hurrying;
        label(ctx, (duty == Duty.FEED ? "bringing food to " : duty == Duty.EQUIP ? "bringing a potion to " : "visiting ") + name);
        if (flat <= FINAL_STEP_DIST && level0 && ctx.npc().hasLineOfSight(who)) {
            // The last steps straight at them: the walk stops up to two tiles
            // short, a little too far to talk across.
            if (move != null) cancelMove(ctx);
            // Still running for these steps when in a hurry: they are taken at
            // the run's pace, and with the walk clip the legs fell behind.
            ctx.npc().setRunning(hurry);
            ctx.npc().getMoveControl().setWantedPosition(who.getX(), who.getY(), who.getZ(),
                    hurry ? ClericBalance.RUN_SPEED : VillagerModel.WALK_SPEED);
            return;
        }
        MoveActivity.Status status = walkTo(ctx, who.blockPosition(),
                hurry ? ClericBalance.RUN_SPEED : VillagerModel.WALK_SPEED, hurry);
        if (status == MoveActivity.Status.FAILED) giveUpOn(ctx, who.getUUID(), name, "no way there");
    }

    /** What the cleric holds up and hands over: its first spare food, as many as it gives. */
    private static ItemStack giftStack(Context ctx) {
        for (ItemStack stack : ctx.npc().getInventory().getSlots()) {
            if (!stack.isEmpty() && ctx.npc().getInventory().mayUse(stack)
                    && VillageItemOwnership.villagerFood(stack, ctx.npc()) != null) {
                return stack.copyWithCount(Math.min(ClericBalance.FOOD_GIVEN, Math.max(1, spareFood(ctx))));
            }
        }
        return ItemStack.EMPTY;
    }

    private void finishTalk(Context ctx, int level) {
        CareTalk done = talk;
        talk = null;
        done.stop(ctx);
        NpcEntity who = done.partner();
        String name = ClericCare.nameOf(who);
        long now = ctx.level().getGameTime();
        if (done.succeeded()) {
            workedThisSession = true;
            com.alex.test.village.brain.DiaryWork.count(ctx, "CARED", 1);
            if (done.kind() == CareTalk.Kind.FEED) {
                ClericCare.markFed(who, now);
                ctx.brain().onClericCare(ctx, ClericBalance.POINTS_FOOD_DELIVERED, "brought food to " + name);
            } else if (done.kind() == CareTalk.Kind.STRENGTH) {
                ctx.brain().onClericCare(ctx, ClericBalance.POINTS_STRENGTH, "strength for " + name);
            } else {
                ClericCare.markCheered(who, EveningSchedule.dayIndex(ctx.level().getDayTime()));
                ctx.brain().onClericCare(ctx, ClericBalance.POINTS_CHEERED_UP, "cheered up " + name);
            }
        } else {
            diary(ctx, "CLERIC chat with " + name + " was broken off");
            ClericCare.markUnreachable(ctx.npc(), who.getUUID(), now, DANGER_SKIP_TICKS * 3);
        }
        leaveDuty(ctx);
    }

    // =========================================================================
    // Praying
    // =========================================================================

    private static boolean prayerDue(Context ctx) {
        long dayTime = Math.floorMod(ctx.level().getDayTime(), (long) EveningSchedule.DAY_TICKS);
        if (dayTime >= MORNING_END_DAY_TIME) return false;
        long day = EveningSchedule.dayIndex(ctx.level().getDayTime());
        if (ctx.npc().getBrainData().contains(TAG_PRAYER_DAY)
                && ctx.npc().getBrainData().getLong(TAG_PRAYER_DAY) == day) {
            return false;
        }
        // Another cleric leads it today.
        if (ClericCare.prayerTakenByOther(ctx.mgr().getVillageId(), ctx.npc(), day)) return false;
        for (Building b : ctx.mgr().getBuildings()) {
            if (b instanceof TownHallBuilding && b.isValid()) return true;
        }
        return false;
    }

    private void beginPrayer(Context ctx) {
        leaveDuty(ctx);
        duty = Duty.PRAYER;
        prayerSpot = ctx.mgr().getTownHallSpot(ctx.npc().blockPosition());
        // Whatever happens next, it does not try again today.
        long day = EveningSchedule.dayIndex(ctx.level().getDayTime());
        ctx.npc().getBrainData().putLong(TAG_PRAYER_DAY, day);
        ClericCare.claimPrayer(ctx.mgr().getVillageId(), ctx.npc(), day);
        if (prayerSpot == null) {
            leaveDuty(ctx);
            return;
        }
        label(ctx, "going to pray");
        diary(ctx, "CLERIC morning prayer at " + prayerSpot.toShortString());
    }

    private void tickPrayer(Context ctx, int level) {
        if (prayerTicks < 0) {
            MoveActivity.Status status = walkTo(ctx, prayerSpot, VillagerModel.WALK_SPEED, false);
            if (status == MoveActivity.Status.FAILED) {
                diary(ctx, "CLERIC could not reach the Town Hall to pray");
                leaveDuty(ctx);
            } else if (status == MoveActivity.Status.DONE) {
                cancelMove(ctx);
                prayerTicks = 0;
                label(ctx, "praying");
            }
            return;
        }
        if (prayerTicks >= PRAYER_READ_TICKS) {       // the blessing is over, or was broken off
            leaveDuty(ctx);
            return;
        }
        ctx.npc().holdStillForAnimation();
        prayerBook.tick(ctx.npc(), PRAYER_READ_TICKS - prayerTicks);
        long day = EveningSchedule.dayIndex(ctx.level().getDayTime());
        if (prayerTicks % 20 == 0) blessVillagersNear(ctx, PRAYER_NEAR, day, false);
        if (++prayerTicks < PRAYER_READ_TICKS) return;

        prayerBook.stop();
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        beginAct(ctx, ClericGesture.prayer(ctx, now -> blessEverybody(now, day)), "praying");
    }

    /** What ends the prayer, as his arms open. */
    private void blessEverybody(Context ctx, long day) {
        NpcEntity cleric = ctx.npc();
        ctx.level().sendParticles(ParticleTypes.HAPPY_VILLAGER, cleric.getX(), cleric.getY(1.2), cleric.getZ(),
                40, 2.5, 1.0, 2.5, 0.0);
        ctx.level().sendParticles(ParticleTypes.HEART, cleric.getX(), cleric.getY(1.6), cleric.getZ(),
                6, 0.6, 0.4, 0.6, 0.0);
        ctx.level().playSound(null, cleric.getX(), cleric.getY(), cleric.getZ(),
                SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.NEUTRAL, 1.5f, 1.0f);
        int blessed = blessVillagersNear(ctx, BLESSING_RADIUS, day, true);
        workedThisSession = true;
        ctx.brain().onClericCare(ctx, ClericBalance.POINTS_MORNING_PRAYER,
                "morning prayer (" + blessed + " blessed)");
    }

    /**
     * Villagers within {@code radius} feel a little better, once a day each;
     * returns how many. Not those asleep (a night-shift guard sleeping by
     * day): they would wake to find the day's blessing already used.
     */
    private int blessVillagersNear(Context ctx, double radius, long day, boolean showAll) {
        int count = 0;
        AABB box = ctx.npc().getBoundingBox().inflate(radius, 4.0, radius);
        for (NpcEntity npc : ctx.level().getEntitiesOfClass(NpcEntity.class, box,
                e -> e != ctx.npc() && e.isAlive() && !e.isSleeping() && !ClericCare.isPreview(e))) {
            VillagerBrain brain = ClericCare.brainOf(ctx.mgr(), npc);
            if (brain == null || !ClericCare.blessOncePerDay(npc, day)) continue;
            brain.needs().addWellbeing(PRAYER_WELLBEING);
            npc.showBubble(ThoughtIcon.STATUS_HAPPY, false, 40);
            count++;
        }
        return count;
    }

    // =========================================================================
    // Brewing
    // =========================================================================

    private static boolean wantsToBrew(Context ctx, ProfessionSettings settings, int level) {
        // Told to brew no more, it still puts away what it has finished: that is the player's.
        if (!settings.getBool(ClericSettingsSchema.BREWING)) return OrderWork.wantsShelf(ctx);
        NpcEntity cleric = ctx.npc();
        return Brewing.isWanted(cleric, level, false)
                || Brewing.isWanted(cleric, level, true) && (ClericGoods.batches(cleric) > 0 || mayFetchGoods(ctx))
                || OrderWork.isWanted(ctx, level);
    }

    /** Whether storage has nether wart and melon to spare for it. */
    private static boolean mayFetchGoods(Context ctx) {
        Long until = GOODS_TRIP_REST.get(ctx.npc().getUUID());
        long now = ctx.level().getGameTime();
        if (until != null && until > now && until - now <= GOODS_TRIP_COOLDOWN_TICKS) return false;
        return com.alex.test.village.villagers.tools.GetToolActivity.canAcquire(ctx, GetBrewingGoodsActivity.GOODS);
    }

    private void beginBrewing(Context ctx) {
        leaveDuty(ctx);
        // No trip is under way here, so a note of one is left over from before the world was closed.
        if (OrderWork.isAt(ctx.npc(), OrderWork.Stage.FETCHING)) OrderWork.clear(ctx.npc());
        duty = Duty.BREW;
        if (beginOrder(ctx, ctx.brain().clericSkillLevel())) return;
        if (!Brewing.underWay(ctx.npc()) && ClericGoods.batches(ctx.npc()) == 0
                && Brewing.needsPotions(ctx.npc(), ctx.brain().clericSkillLevel()) && mayFetchGoods(ctx)) {
            goodsTrip = new GetBrewingGoodsActivity(GetBrewingGoodsActivity.GOODS);
            secondTrip = false;
            label(ctx, "getting nether wart and melon");
            diary(ctx, "CLERIC going to storage for nether wart and melon");
            return;
        }
        goToBrew(ctx, true, false);
    }

    /** The orders (Infirmary's window), once half its own belt is full: finished bottles to the shelf, the brew it has the goods for, a new one. */
    private boolean beginOrder(Context ctx, int level) {
        // After a way that failed it goes on with its own bottles for a minute.
        if (OrderWork.isResting(ctx)) return false;
        NpcEntity cleric = ctx.npc();
        shelf = OrderWork.bottlesFor(ctx);
        if (shelf != null) {
            label(ctx, "taking potions to the shelf");
            return true;
        }
        if (Brewing.underWay(cleric) || OrderWork.isBusyWithOwn(cleric, level)) return false;
        if (OrderWork.isAt(cleric, OrderWork.Stage.GOODS)) {
            goToBrew(ctx, true, true);
            return true;
        }
        // Finished bottles no shelf has room for: the note is all there is of them, a new brew must not write over it.
        if (!OrderWork.hasNoJob(cleric)) return false;
        // Strength before a raid, then the players' orders, then weakness to have ready.
        PotionOrders.Order order = FightPotions.wantsStrength(ctx, level) ? null : OrderWork.next(ctx, level);
        PotionKind kind = order != null ? order.kind : FightPotions.wantsStrength(ctx, level) ? PotionKind.STRENGTH
                : FightPotions.wantsWeakness(ctx, level) ? PotionKind.WEAKNESS : null;
        if (kind == null) return false;
        OrderWork.note(cleric, order != null ? order.id : FightPotions.OWN, kind, order != null ? order.orderedByName() : "", OrderWork.Stage.FETCHING);
        goodsTrip = new GetBrewingGoodsActivity(GetBrewingGoodsActivity.forOrder(kind));
        secondTrip = false;
        boolean cures = order == null && kind == PotionKind.WEAKNESS && !FightPotions.on;
        label(ctx, order != null ? "getting what an ordered potion needs" : cures ? "getting what a cure for the Cursed needs" : "getting what a potion for the fight needs");
        diary(ctx, "CLERIC going to storage for nether wart and " + kind.ingredient + " (" + (order != null ? "order: " : cures ? "for a cure: " : "for the fight: ") + kind.potion + ")");
        return true;
    }

    private void goToBrew(Context ctx, boolean atStand, boolean forOrder) {
        brewing = Brewing.begin(ctx, brewDeck, atStand, forOrder);
        brewSettle = -1;
        brewPlace = brewing.spot != null ? brewing.spot.tile() : ctx.mgr().getTownHallSpot(ctx.npc().blockPosition());
        label(ctx, brewing.spot != null ? "going to the brewing stand" : "looking for a quiet place to brew");
    }

    private void tickBrew(Context ctx, int level) {
        NpcEntity cleric = ctx.npc();
        if (goodsTrip != null) {
            Status status = goodsTrip.tickOuter(ctx);
            if (status == Status.RUNNING) return;
            goodsTrip.stop(ctx);
            goodsTrip = null;
            OrderWork.Job job = OrderWork.isAt(cleric, OrderWork.Stage.FETCHING) ? OrderWork.of(cleric) : null;
            var goods = job == null ? GetBrewingGoodsActivity.GOODS : GetBrewingGoodsActivity.forOrder(job.kind());
            if (status == Status.DONE && !secondTrip && GetBrewingGoodsActivity.needsSecondTrip(ctx, goods)) {
                secondTrip = true;
                goodsTrip = new GetBrewingGoodsActivity(goods);
                OrderWork.advance(cleric, OrderWork.Stage.FETCHING);
                diary(ctx, "CLERIC has half of it; the other half is in another storage");
                return;
            }
            if (job != null) {
                if (OrderWork.packAway(cleric)) {
                    goToBrew(ctx, true, true);
                    return;
                }
                diary(ctx, "CLERIC came back without what the order needs; resting orders for a minute");
                OrderWork.passOver(ctx, job.order());
                OrderWork.rest(ctx, OrderWork.REST_TICKS);
                leaveDuty(ctx);
                return;
            }
            if (ClericGoods.packAway(cleric) == 0) {
                diary(ctx, "CLERIC came back without nether wart and melon; resting that for two minutes");
                GOODS_TRIP_REST.put(cleric.getUUID(), ctx.level().getGameTime() + GOODS_TRIP_COOLDOWN_TICKS);
                if (!Brewing.isWanted(cleric, level, false)) {
                    leaveDuty(ctx);
                    return;
                }
            }
            goToBrew(ctx, true, false);
            return;
        }
        if (shelf != null) {
            tickShelf(ctx, shelf);
            return;
        }
        if (brewing == null || brewing.isOver() || !brewing.keep(ctx)) {
            leaveDuty(ctx);
            return;
        }
        if (brewSettle < 0) {
            MoveActivity.Status status = brewPlace == null ? MoveActivity.Status.DONE : walkTo(ctx, brewPlace, VillagerModel.WALK_SPEED, false);
            if (status == MoveActivity.Status.RUNNING) return;
            cancelMove(ctx);
            if (status == MoveActivity.Status.FAILED && brewing.spot != null) {
                diary(ctx, "CLERIC could not reach the brewing stand; brews by hand");
                byHand(ctx);
                return;
            }
            brewSettle = 0;
        }
        // The walk counts as there up to two blocks short: the last steps straight onto the tile, then into place before the stand.
        if (brewing.spot != null && brewSettle < SETTLE_TICKS) {
            if (!lastSteps(cleric, brewing.spot.tile()) || !brewing.stepUp(cleric)) return;
            brewSettle = SETTLE_TICKS;
        } else if (brewing.spot != null && brewSettle == SETTLE_TICKS && isOff(cleric, brewing.spot.tile())) {
            diary(ctx, "CLERIC is near the brewing stand but cannot get to it; brews by hand");
            byHand(ctx);
            return;
        }
        String what = brewing.label(cleric, level);
        label(ctx, what);
        ClericMove next = brewing.tick(ctx, level);
        if (next != null) beginAct(ctx, next, what);
    }

    private void byHand(Context ctx) {
        brewing.stop(ctx.level(), ctx.npc());
        goToBrew(ctx, false, OrderWork.isAt(ctx.npc(), OrderWork.Stage.GOODS));
        brewPlace = null;
    }

    /** The walk ended short of the tile and the last steps did not get there either: there is a wall between. */
    private static boolean isOff(NpcEntity cleric, BlockPos tile) {
        double dx = tile.getX() + 0.5 - cleric.getX(), dz = tile.getZ() + 0.5 - cleric.getZ();
        return dx * dx + dz * dz > OFF_DIST * OFF_DIST;
    }

    /** Straight onto the tile, once the walk is over. True when it is near its middle. */
    private boolean lastSteps(NpcEntity cleric, BlockPos tile) {
        double dx = tile.getX() + 0.5 - cleric.getX(), dz = tile.getZ() + 0.5 - cleric.getZ();
        brewSettle++;
        if (dx * dx + dz * dz <= SETTLE_DIST * SETTLE_DIST) return true;
        cleric.getMoveControl().setWantedPosition(tile.getX() + 0.5, cleric.getY(), tile.getZ() + 0.5, VillagerModel.WALK_SPEED);
        return false;
    }

    /** The finished bottles of an order to the Infirmary's shelf. */
    private void tickShelf(Context ctx, OrderShelf to) {
        NpcEntity cleric = ctx.npc();
        OrderWork.Job job = OrderWork.of(cleric);
        if (job == null || job.stage() != OrderWork.Stage.BOTTLES || !OrderShelf.hasRoom(ctx.level(), to.chest())) {
            leaveDuty(ctx);
            return;
        }
        if (cleric.getNpcId() != null) StandClaims.claim(ctx.level(), to.tile(), cleric.getNpcId());
        if (brewSettle < 0) {
            MoveActivity.Status status = walkTo(ctx, to.tile(), VillagerModel.WALK_SPEED, false);
            if (status == MoveActivity.Status.RUNNING) return;
            cancelMove(ctx);
            if (status == MoveActivity.Status.FAILED) {
                noWayToShelf(ctx, to);
                return;
            }
            brewSettle = 0;
        }
        if (brewSettle < SETTLE_TICKS) {
            if (!lastSteps(cleric, to.tile()) || !Brewing.stepUp(cleric, to.tile(), to.chest())) return;
        } else if (isOff(cleric, to.tile())) {
            noWayToShelf(ctx, to);
            return;
        }
        releaseShelf(ctx);
        beginAct(ctx, new ShelfMove(ctx, to, job), "putting potions on the shelf");
    }

    private void noWayToShelf(Context ctx, OrderShelf to) {
        diary(ctx, "CLERIC could not reach the shelf " + to.chest().toShortString() + "; keeps the potions for a minute");
        OrderWork.rest(ctx, OrderWork.REST_TICKS);
        leaveDuty(ctx);
    }

    private void releaseShelf(Context ctx) {
        if (shelf != null && ctx.npc().getNpcId() != null) StandClaims.release(ctx.level(), shelf.tile(), ctx.npc().getNpcId());
        shelf = null;
    }

    /** Between two waves, at its post, nobody hurt: it goes on with its bottles there. True while it makes a move for it. */
    private boolean brewsAtPost(Context ctx, ProfessionSettings settings, int level) {
        NpcEntity cleric = ctx.npc();
        if (!settings.getBool(ClericSettingsSchema.BREWING) || fightOn(ctx)
                || lastFightAt != Long.MIN_VALUE && ctx.level().getGameTime() - lastFightAt < QUIET_AT_POST_TICKS
                || !Brewing.isWanted(cleric, level, false)) return false;
        if (brewing == null || brewing.isOver()) brewing = Brewing.begin(ctx, brewDeck, false, false);
        ClericMove next = brewing.tick(ctx, level);
        return next != null && beginAct(ctx, next, brewing.label(cleric, level));
    }

    private void stopBrewing(Context ctx) {
        if (goodsTrip != null) {
            goodsTrip.stop(ctx);
            goodsTrip = null;
            if (OrderWork.isAt(ctx.npc(), OrderWork.Stage.FETCHING)) OrderWork.packAway(ctx.npc());
            else ClericGoods.packAway(ctx.npc());
        }
        releaseShelf(ctx);
        if (brewing != null) brewing.stop(ctx.level(), ctx.npc());
        brewing = null;
        brewPlace = null;
        brewSettle = -1;
    }

    private void lookAtSomeoneNear(Context ctx) {
        AABB box = ctx.npc().getBoundingBox().inflate(8.0, 3.0, 8.0);
        List<NpcEntity> near = ctx.level().getEntitiesOfClass(NpcEntity.class, box,
                e -> e != ctx.npc() && e.isAlive());
        if (near.isEmpty()) return;
        NpcEntity who = near.get(ctx.npc().getRandom().nextInt(near.size()));
        ctx.npc().getLookControl().setLookAt(who, 30f, 30f);
    }

    // =========================================================================
    // In a fight: the aid post, standing by and keeping its distance
    // =========================================================================

    /** Under six tenths of its health with a bottle left and no monster about: it sees to itself. */
    static boolean shouldDrink(Context ctx, int level) {
        return wantsDrink(ctx, level) && !AidPosts.monsterWithin(ctx.level(), ctx.npc(), POST_KEEP_AWAY - 1);
    }

    /** The same in its shelter: only one it can see keeps it from it. The one waiting outside the wall did, for the whole fight. */
    static boolean shouldDrinkIndoors(Context ctx, int level) {
        return wantsDrink(ctx, level) && ClericCallOut.nearestMonster(ctx.level(), ctx.npc(), POST_KEEP_AWAY - 1) == null;
    }

    private static boolean wantsDrink(Context ctx, int level) {
        NpcEntity cleric = ctx.npc();
        return cleric.getHealth() < cleric.getMaxHealth() * ClericBalance.DRINK_SHARE && ClericBottles.left(cleric, level) > 0
                && ClericCare.mayHeal(ctx.mgr(), cleric);
    }

    /** What it does for itself or the guards wherever it is: drinks, blesses, gives thanks for a saved life. */
    private boolean beginOwnMove(Context ctx, ProfessionSettings settings, int level) {
        if (GuardianAngel.takeSign(ctx.npc()) && ClericCallOut.nearestMonster(ctx.level(), ctx.npc(), KEEP_AWAY_DIST) == null) {
            return beginAct(ctx, ClericGesture.angel(ctx), "giving thanks");
        }
        if (--drinkLook <= 0) {
            drinkLook = PATIENT_CHECK_TICKS / 2;
            if (shouldDrink(ctx, level)) return beginAct(ctx, ClericGesture.drink(ctx, level), "drinking a potion");
        }
        // The battle blessing, once guards are close (BattleBlessing).
        if (onCall && --blessCheck <= 0) {
            blessCheck = PATIENT_CHECK_TICKS;
            if (BattleBlessing.isDue(ctx, settings)) return beginAct(ctx, ClericGesture.blessing(ctx, settings, level), "blessing the guards");
        }
        return false;
    }

    /**
     * Every move stops the walk as it is made, before its clip starts. Stopping it again here put the cleric back on its
     * feet, and a tick later the move was over: hurt and on its way to somebody it began to drink twice a second (12-27).
     */
    private boolean beginAct(Context ctx, ClericMove move, String label) {
        this.move = null;
        moveGoal = null;
        letGoOfPatient(ctx);
        act = move;
        label(ctx, label);
        return true;
    }

    private void endAct(Context ctx) {
        if (act != null) act.stop(ctx);
        act = null;
    }

    /** Looks once a second whether a guard near by has a monster at hand. */
    private void lookForFight(Context ctx) {
        if (!onCall || --fightLook > 0) return;
        fightLook = PATIENT_CHECK_TICKS;
        if (ClericCallOut.nearestFight(ctx) != null) lastFightAt = ctx.level().getGameTime();
    }

    /** Guards are fighting, or were a few seconds ago: a fight pauses between two monsters. */
    private boolean fightOn(Context ctx) {
        return lastFightAt != Long.MIN_VALUE && ctx.level().getGameTime() - lastFightAt < 100;
    }

    /** The bell or a raid: it goes and stands with the guards before the first blow falls, not after it. */
    private static boolean alarmOn(Context ctx) {
        return com.alex.test.village.villagers.guard.behavior.GuardAlertSystem.isVillageAlarmed(ctx.mgr(), ctx.level())
                || ctx.mgr().raids().inProgress();
    }

    /** Looked at once a second. */
    private boolean nobodyHurtNear(Context ctx, ProfessionSettings settings, int level) {
        long now = ctx.level().getGameTime();
        if (duty == Duty.POST) {
            // Its post is beside a guard: with none left awake near it, whoever is hurt comes first again.
            if (now >= nextGuardLook || nextGuardLook - now > PATIENT_CHECK_TICKS) {
                nextGuardLook = now + PATIENT_CHECK_TICKS;
                guardNear = ClericCallOut.nearestDefender(ctx) != null;
            }
            return guardNear;
        }
        if (duty == Duty.HEAL) return false;
        if (now < nextQuietLook) return false;
        nextQuietLook = now + PATIENT_CHECK_TICKS;
        // A scratch can wait until the alarm is over, and whoever is near its post gets a bottle anyway.
        return ClericCallOut.nearestDefender(ctx) != null && ClericCare.pickPatient(ctx, settings, level, false, brave,
                who -> ClericCare.badlyHurt(who) && canHelp(ctx, settings, who, level)) == null;
    }

    // =========================================================================
    // Somebody was knocked down
    // =========================================================================

    /**
     * Before anything else: to whoever lies on the ground, once it may kneel down beside him. Until then it goes on
     * at its post as in any fight: waiting near by instead, it was the next one the monsters there went for.
     */
    private boolean tickRescue(Context ctx) {
        NpcEntity cleric = ctx.npc();
        if (act instanceof RescueMove) {
            // No arrow stops it, only the fear for its own life: hurt too much, or one with a blade nearly there.
            boolean over = act.tick(ctx);
            if (!over && ((RescueMove) act).canStillLeave()) {
                double near = rescue != null && rescue.isGuarded(ctx.level()) ? RESCUE_KEEP_AWAY : RESCUE_LEAVE;
                Mob after = ClericCallOut.nearestDanger(ctx.level(), cleric, RESCUE_KEEP_AWAY, m -> stopsRescue(cleric, m) && cleric.distanceTo(m) < near);
                if (after != null) {
                    diary(ctx, "CLERIC leaves " + ClericCare.nameOf(rescue.body()) + ": " + after.getName().getString() + " after it");
                    over = true;
                    nextRescueAt = ctx.level().getGameTime() + RESCUE_LOOK_TICKS;
                }
            }
            if (over || !ClericCallOut.healthy(cleric, false)) {
                // Another way to him, not the same one again at once.
                if (((RescueMove) act).foundNoWay()) nextRescueAt = ctx.level().getGameTime() + PATIENT_CHECK_TICKS;
                endAct(ctx);
                workedThisSession = true;
                endRescue(ctx);
            }
            return true;
        }
        long now = ctx.level().getGameTime();
        if (rescue == null) {
            // Bandaging goes on for up to 23 seconds and he has 30: whoever still stands, or lies in a bed, can wait (12-29).
            boolean canWait = act instanceof Tending tends && tends.canWait() || act instanceof BedCare care && care.canWait();
            if (act != null && !canWait || now < nextRescueAt || --rescueLook > 0) return false;
            rescueLook = RESCUE_LOOK_TICKS;
            KnockedDown call = KnockedDown.callFor(cleric, ctx.mgr());
            // One in a golem's arms: to where it takes him.
            if (call == null || !call.isWaitedFor(now) && (!call.mayGoIn(ctx.level(), ctx.mgr()) || call.kneelPlace(ctx.level()) == null)) return false;
            // Monsters turn from one to another all the time: without a rest it set out and turned back three times a second.
            if (now < turnedBackUntil && call.body().getUUID().equals(turnedBackFrom)) return false;
            // With one after it it would only bring it along, and turn back at once.
            if (ClericCallOut.nearestDanger(ctx.level(), cleric, KEEP_AWAY_DIST, m -> stopsRescue(cleric, m)) != null) return false;
            dropEverything(ctx);
            duty = Duty.RESCUE;
            rescue = call;
            diary(ctx, String.format("CLERIC going to %s on the ground (%.0f blocks)", ClericCare.nameOf(call.body()), cleric.distanceTo(call.body())));
            rescueNearest = Double.MAX_VALUE;
            rescueStuck = 0;
            rescueStraight = false;
        }
        if (!rescue.isWaiting()) {
            endRescue(ctx);
            return false;
        }
        rescue.claim(cleric);
        boolean waits = rescue.isWaitedFor(now);
        Vec3 at = waits ? rescue.place() : rescue.mayGoIn(ctx.level(), ctx.mgr()) ? rescue.kneelPlace(ctx.level()) : null;
        Mob after = ClericCallOut.nearestMonster(ctx.level(), cleric, RESCUE_KEEP_AWAY, m -> stopsRescue(cleric, m));
        if (at == null || after != null) {
            diary(ctx, "CLERIC turns back from " + ClericCare.nameOf(rescue.body()) + ": " + (at == null ? "a monster at him" : after.getName().getString() + " after it"));
            nextRescueAt = now + RESCUE_LOOK_TICKS;
            turnedBackFrom = rescue.body().getUUID();
            turnedBackUntil = now + TURNED_BACK_TICKS;
            endRescue(ctx);
            return false;
        }
        label(ctx, "saving " + ClericCare.nameOf(rescue.body()));
        double off = Math.hypot(at.x - cleric.getX(), at.z - cleric.getZ());
        if (waits) {
            // It does not run after the golem but to where the two meet, and leaves room there for him to be laid down.
            rescueNearest = Double.MAX_VALUE;
            rescueStuck = 0;
            rescueStraight = false;
            if (off < RESCUE_WAITS_AT) {
                cancelMove(ctx);
                cleric.setRunning(false);
                cleric.getLookControl().setLookAt(rescue.body(), 30, 30);
            } else if (walkTo(ctx, BlockPos.containing(at.x, at.y + 0.1, at.z), ClericBalance.RUN_SPEED, true, false) == MoveActivity.Status.FAILED) {
                diary(ctx, "CLERIC finds no way to where the golem takes " + ClericCare.nameOf(rescue.body()));
                nextRescueAt = now + PATIENT_CHECK_TICKS;
                endRescue(ctx);
                return false;
            }
            return true;
        }
        if (off < rescueNearest - 0.2) {
            rescueNearest = off;
            rescueStuck = 0;
        } else {
            rescueStuck++;
        }
        // Somebody else stands or lies in its way there, or the edge of a crater: the last step it is moved into its place.
        boolean pastSomebody = off < RESCUE_SQUEEZE && hasFloor(ctx.level(), cleric, at) && (rescueStuck > RESCUE_STUCK_TICKS && Tending.isOpenBetween(ctx.level(), cleric, cleric.position(), at)
                || rescueStuck > RESCUE_STUCK_TICKS * 2 && isOneStep(ctx.level(), cleric, at));
        if ((off < RESCUE_REACH || pastSomebody) && Math.abs(at.y - cleric.getY()) < 1.1) {
            cancelMove(ctx);
            act = new RescueMove(ctx, rescue, at);
            return true;
        }
        // The paths know nothing of a crater just blown: near him it goes straight, up and down its edges.
        if (rescueStuck > RESCUE_STUCK_TICKS) rescueStraight = true;
        if (rescueStraight && rescueStuck <= RESCUE_STUCK_TICKS * 4 && off < RESCUE_STRAIGHT && Math.abs(at.y - cleric.getY()) < 2.1
                && isOneStep(ctx.level(), cleric, at) && hasFloor(ctx.level(), cleric, at)) {
            if (move != null) cancelMove(ctx);
            cleric.getMoveControl().setWantedPosition(at.x, at.y, at.z, VillagerModel.WALK_SPEED);
            if (cleric.horizontalCollision && cleric.onGround() && now % 6 == 0) cleric.jumpFromGround();
            return true;
        }
        MoveActivity.Status status = walkTo(ctx, BlockPos.containing(at.x, at.y + 0.1, at.z), ClericBalance.RUN_SPEED, true, true);
        if (status == MoveActivity.Status.DONE) cleric.getMoveControl().setWantedPosition(at.x, at.y, at.z, VillagerModel.WALK_SPEED);
        if (status == MoveActivity.Status.FAILED && !rescueStraight && off < RESCUE_STRAIGHT) {
            rescueStraight = true;
            rescueStuck = 0;
        } else if (status == MoveActivity.Status.FAILED) {
            diary(ctx, "CLERIC finds no way to " + ClericCare.nameOf(rescue.body()));
            rescue.foundNoWay(cleric);
            nextRescueAt = now + PATIENT_CHECK_TICKS;
            endRescue(ctx);
        }
        return true;
    }

    /** Nothing between it and {@code at} but an edge one block high at most; a fence or a wall is no step. */
    public static boolean isOneStep(net.minecraft.server.level.ServerLevel level, NpcEntity cleric, Vec3 at) {
        double top = Math.max(cleric.getY(), at.y);
        for (int up = 0; up <= 1; up++) {
            if (Tending.isOpenBetween(level, cleric, new Vec3(cleric.getX(), top + up, cleric.getZ()), new Vec3(at.x, top + up, at.z))) return true;
        }
        return false;
    }

    /**
     * Floor all the way from the cleric to {@code at}: nowhere more than a step below the lower of the two (down into a
     * crater to him is fine), and no lava, fire or deep water on it. Going straight, it saw only what stood in its way:
     * it walked into a trench or into lava beside him (found 12-27).
     */
    public static boolean hasFloor(net.minecraft.server.level.ServerLevel level, NpcEntity cleric, Vec3 at) {
        Vec3 from = cleric.position();
        double lowest = Math.min(from.y, at.y) - ONE_STEP, highest = Math.max(from.y, at.y) + ONE_STEP;
        int steps = Math.max(1, (int) Math.ceil(Math.hypot(at.x - from.x, at.z - from.z) / 0.4));
        for (int i = 1; i <= steps; i++) {
            Vec3 on = from.lerp(at, (double) i / steps);
            double floor = Double.NEGATIVE_INFINITY;
            for (var shape : level.getBlockCollisions(cleric, new net.minecraft.world.phys.AABB(on.x - 0.25, lowest, on.z - 0.25, on.x + 0.25, highest, on.z + 0.25))) {
                double top = shape.max(net.minecraft.core.Direction.Axis.Y);
                if (top <= highest) floor = Math.max(floor, top);
            }
            if (floor < lowest) return false;
            BlockPos feet = BlockPos.containing(on.x, floor + 0.1, on.z);
            if (!level.getFluidState(feet).isEmpty() && !level.getFluidState(feet.above()).isEmpty()) return false;
            switch (net.minecraft.world.level.pathfinder.WalkNodeEvaluator.getPathTypeStatic(cleric, feet)) {
                case LAVA, DAMAGE_FIRE, DAMAGE_OTHER, POWDER_SNOW -> { return false; }
                default -> { }
            }
        }
        return true;
    }

    /** One after the cleric keeps it from somebody on the ground; one crossbow does not, while it is well: running from the bolts helps nobody. */
    private static boolean stopsRescue(NpcEntity cleric, Mob after) {
        return after.getTarget() == cleric
                && !(com.alex.test.village.villagers.guard.behavior.combat.GuardShieldTactics.isShooter(after) && cleric.getHealth() > cleric.getMaxHealth() * RESCUE_UNDER_FIRE);
    }

    private void endRescue(Context ctx) {
        if (rescue != null) rescue.release(ctx.npc());
        rescue = null;
        rescueLook = 0;
        if (duty == Duty.RESCUE) leaveDuty(ctx);
        patientCheck = 0;
        postCheck = 0;
    }

    /** Hit by an arrow: it ducks, and goes where they cannot see it. True when it runs for shelter instead. */
    private boolean duckOrRun(Context ctx) {
        NpcEntity cleric = ctx.npc();
        int hurtAt = cleric.getLastHurtByMobTimestamp();
        if (hurtAt == seenHurtAt) return false;
        boolean first = seenHurtAt == Integer.MIN_VALUE;
        seenHurtAt = hurtAt;
        // The one that hit it is dead: Minecraft forgets it and sets the time anew. That is no second hit.
        if (cleric.getLastHurtByMob() == null) return false;
        // Struck by one it cannot outrun: indoors, now.
        if (!first && brave && duty != Duty.NONE && cleric.getLastHurtByMob() instanceof Mob mob && isFast(mob)
                && cleric.distanceToSqr(mob) < MOVE_BREAK_DIST_SQ) {
            runForShelter(ctx, mob);
            return true;
        }
        if (first || !brave || duty != Duty.POST || cleric.getLastDamageSource() == null
                || !cleric.getLastDamageSource().is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)) return false;
        if (!moveToNextPost(ctx, "shot at")) return false;
        long now = ctx.level().getGameTime();
        if (now < nextFlinchAt) return false;
        nextFlinchAt = now + FLINCH_REST_TICKS;
        beginAct(ctx, ClericGesture.flinch(ctx), "ducking");
        return false;
    }

    private void beginPost(Context ctx) {
        if (fetch != null) {
            fetch.stop(ctx);
            fetch = null;
        }
        leaveDuty(ctx);
        duty = Duty.POST;
        label(ctx, "standing by");
        diary(ctx, "CLERIC called to the fight (" + ClericBottles.left(ctx.npc(), ctx.brain().clericSkillLevel()) + " bottles)");
    }

    private void leavePost() {
        sortie = null;
        AidPosts.close(post);
        post = null;
        postAt = null;
        postSettle = 0;
        postFarLooks = 0;
    }

    /** Gives up the post it has or goes to and picks another; false when there is none. */
    private boolean moveToNextPost(Context ctx, String why) {
        BlockPos from = postAt == null ? null : postAt.tile();
        NpcEntity fighter = ClericCallOut.fightToJoin(ctx);
        if (fighter == null) fighter = ClericCallOut.nearestDefender(ctx);
        AidPosts.Found next = fighter == null ? null : AidPosts.find(ctx, fighter, from);
        endAct(ctx);
        cancelMove(ctx);
        leavePost();
        // Driven off: not straight back out to the same spot.
        nextSortieAt = ctx.level().getGameTime() + SORTIE_REST_TICKS;
        drivenFrom = from;
        postLook = POST_LOOK_TICKS;
        postAt = next;
        postChosenAt = ctx.level().getGameTime();
        diary(ctx, "CLERIC " + (from == null ? "driven off" : "leaves its post") + " (" + why + "), " + (next == null ? "no other one" : "next one at " + next.tile().toShortString()));
        return next != null;
    }

    /**
     * In a fight: to its aid post, and there whatever is needed most. Until the
     * emergency is over or it is too hurt to stay out.
     */
    private void tickPost(Context ctx, ProfessionSettings settings, int level) {
        if (!onCall) {
            leaveDuty(ctx);
            return;
        }
        if (sortie == null && --postLook <= 0) {
            postLook = POST_LOOK_TICKS;
            lookAtPost(ctx);
        }
        // Whoever is hurt and in reach of a throw comes before anything, also on the way; the worst off first.
        if (--postCheck <= 0) {
            postCheck = PATIENT_CHECK_TICKS / 2;
            // Not with a monster at its heels: a throw takes it a second and a half. Nor with one so near that the
            // next look would break the throw off: it began and dropped one after the other, and changed its post each time.
            boolean free = !hunted && !isPressed(ctx);
            if (free && (throwAtSomebody(ctx, settings, level, true) || throwAtSomebody(ctx, settings, level, false))) {
                sortie = null;
                return;
            }
            if (free && sortie == null) lookForSortie(ctx, settings, level);
        }
        // Nobody needs a bottle: one of weakness for the monster that hits hardest.
        if (!hunted && sortie == null && fightOn(ctx) && ctx.npc().tickCount % 10 == 0
                && FightPotions.mayWeaken(ctx.npc(), level, ctx.level().getGameTime()) && !isPressed(ctx)) {
            Mob foe = FightPotions.foeToWeaken(ctx);
            if (foe != null) {
                beginAct(ctx, new ThrowWeakness(ctx, foe), "throwing a potion of weakness");
                return;
            }
        }
        if (sortie != null && tickSortie(ctx)) return;
        if (postAt == null) {
            tickStandby(ctx);
            return;
        }
        if (post == null && !walkToPost(ctx)) return;
        if (post == null) return;
        long now = ctx.level().getGameTime();
        AidPosts.keep(post, now);
        // The worst hurt of those it can do something for: with only the worst one looked at, everybody else at the post waited for nothing.
        NpcEntity waiting = post.waiting(now, guest -> !isCalledAway(ctx, guest) && !ClericCare.claimedByOther(ctx.npc(), guest, now)
                && !ClericCare.isUnreachable(ctx.npc(), guest, now) && ClericCare.mayHeal(ctx.mgr(), guest));
        if (waiting != null) {
            Vec3 spot = post.placeOf(waiting).spot();
            beginAct(ctx, new Tending(ctx, waiting, new Vec3(postAt.tile().getX() + 0.5, ctx.npc().getY(), postAt.tile().getZ() + 0.5),
                    new Vec3(spot.x, waiting.getY(), spot.z), null, level, AidPosts.FIT_SHARE), "bandaging " + ClericCare.nameOf(waiting));
            return;
        }
        if (brewsAtPost(ctx, settings, level)) return;
        // Nobody needs it this moment: on its toes, a bottle ready, its eyes on the fight.
        NpcEntity cleric = ctx.npc();
        cleric.holdStillForAnimation();
        if (standbyGuard != null && standbyGuard.isAlive()) {
            com.alex.test.entity.NpcUiInteractionHandler.faceEntity(cleric, standbyGuard, true);
        }
        if (cleric.getAnimation() != VillagerAnimationState.CLERIC_READY) {
            label(ctx, "at the aid post");
            cleric.startWorkAnimation(VillagerAnimationState.CLERIC_READY, 1f);
        }
    }

    private boolean isCalledAway(Context ctx, LivingEntity who) {
        return ctx.level().getGameTime() < calledAwayUntil && who.getUUID().equals(calledAway);
    }

    /** A monster so near that whatever it begins at its post is broken off again. */
    private static boolean isPressed(Context ctx) {
        Mob close = ClericCallOut.nearestDanger(ctx.level(), ctx.npc(), POST_KEEP_AWAY);
        return close != null && ctx.npc().distanceToSqr(close) < MOVE_BREAK_DIST_SQ;
    }

    /** Nobody in its reach needs a bottle, but somebody farther off does, and nobody is on his way to be bandaged: it goes and throws from there. */
    private void lookForSortie(Context ctx, ProfessionSettings settings, int level) {
        if (ClericBottles.left(ctx.npc(), level) <= 0 || ctx.level().getGameTime() < nextSortieAt) return;
        if (post != null && post.isExpectingSomebody(ctx.level().getGameTime())) return;
        LivingEntity who = ClericCare.pickPatient(ctx, settings, level, false, true, one -> (ClericCare.needsBottleNow(one)
                || ClericCare.isDefender(one) && ClericCare.isWorthABottle(ctx, settings, one, level, ClericBottles.left(ctx.npc(), level)))
                && one.distanceToSqr(ctx.npc()) < SORTIE_DIST * SORTIE_DIST);
        if (who == null || ClericCare.inThrowRange(ctx.npc(), who)) return;
        // A look like this costs something: once in a second and a half at most, whatever comes of it.
        nextSortieAt = ctx.level().getGameTime() + POST_THINK_TICKS;
        BlockPos spot = sortieSpot(ctx, who);
        if (spot == null) return;
        diary(ctx, String.format("CLERIC running out to %s (hp %.1f, %.0f blocks)", ClericCare.nameOf(who), who.getHealth(), who.distanceTo(ctx.npc())));
        cancelMove(ctx);
        leavePost();
        sortie = who.getUUID();
        sortieTicks = SORTIE_TICKS;
        standoff = spot;
        standoffAge = STANDOFF_RECHECK_TICKS;
    }

    /** Where it could throw at {@code who} from: away from his monster, a clear throw, and no monster there or on the way. */
    @Nullable
    private static BlockPos sortieSpot(Context ctx, LivingEntity who) {
        Mob threat = ClericCallOut.nearestMonster(ctx.level(), who, ClericCare.DANGER_RADIUS);
        for (double dist = STANDOFF_DIST + 2; dist >= 6; dist -= 2) {
            BlockPos spot = ClericCallOut.standoffSpot(ctx.level(), who, threat, ctx.npc(), dist,
                    tile -> ClericCare.couldThrowFrom(ctx.npc(), tile, who)
                            && AidPosts.isStillGood(ctx.level(), ctx.npc(), new AidPosts.Found(tile, List.of(), 0), KEEP_AWAY_DIST));
            if (spot != null) return spot;
        }
        return null;
    }

    /** On the run to a spot he can be reached from; the throw itself is up to {@link #tickPost}. False once it is over. */
    private boolean tickSortie(Context ctx) {
        LivingEntity who = ClericCare.resolve(ctx, sortie);
        if (who == null || --sortieTicks <= 0 || who.getHealth() > who.getMaxHealth() * AidPosts.FIT_SHARE) {
            endSortie(ctx);
            return false;
        }
        postCheck = Math.min(postCheck, 3);
        if (standoff == null || --standoffAge <= 0) {
            standoffAge = STANDOFF_RECHECK_TICKS;
            standoff = sortieSpot(ctx, who);
            if (standoff == null) {
                endSortie(ctx);
                return false;
            }
        }
        label(ctx, "running to " + ClericCare.nameOf(who));
        if (walkTo(ctx, standoff, ClericBalance.RUN_SPEED, true) == MoveActivity.Status.FAILED) endSortie(ctx);
        return true;
    }

    private void endSortie(Context ctx) {
        sortie = null;
        nextSortieAt = ctx.level().getGameTime() + SORTIE_REST_TICKS;
        standoff = null;
        standoffAge = 0;
        cancelMove(ctx);
        // A post near where it is now.
        postLook = 0;
    }

    private boolean throwAtSomebody(Context ctx, ProfessionSettings settings, int level, boolean urgentOnly) {
        LivingEntity patient = ClericCare.pickForBottle(ctx, settings, level, urgentOnly);
        if (patient == null) return false;
        return beginAct(ctx, new ThrowBottle(ctx, patient, level, settings, throwDeck), "healing " + ClericCare.nameOf(patient));
    }

    /** Is there a post, and is it still near the fight and clear of monsters? Else another one. */
    private void lookAtPost(Context ctx) {
        NpcEntity fighter = ClericCallOut.fightToJoin(ctx);
        if (fighter == null) fighter = ClericCallOut.nearestDefender(ctx);
        if (fighter == null) return;
        standbyGuard = fighter;
        long now = ctx.level().getGameTime();
        if (postAt != null) {
            boolean far = fighter.position().distanceTo(Vec3.atBottomCenterOf(postAt.tile())) > (fighter.getHealth() < fighter.getMaxHealth() * 0.5f ? ClericBalance.THROW_RANGE : POST_FAR);
            postFarLooks = far ? postFarLooks + 1 : 0;
            // Somebody badly hurt out there is reason enough at once.
            boolean needed = far && fighter.getHealth() < fighter.getMaxHealth() * 0.5f;
            if (postFarLooks < POST_FAR_LOOKS && !needed || post != null && post.isExpectingSomebody(now)) return;
        }
        AidPosts.Found next = AidPosts.find(ctx, fighter, drivenFrom);
        drivenFrom = null;
        if (next == null || postAt != null && next.tile().equals(postAt.tile())) return;
        leavePost();
        postAt = next;
        postChosenAt = now;
        diary(ctx, String.format("CLERIC aid post at %s, %.0f blocks from %s, %d places", next.tile().toShortString(),
                fighter.position().distanceTo(Vec3.atBottomCenterOf(next.tile())), ClericCare.nameOf(fighter), next.places().size()));
    }

    /** On its way there; true once it stands on the tile and the post is open. */
    private boolean walkToPost(Context ctx) {
        NpcEntity cleric = ctx.npc();
        Vec3 middle = Vec3.atBottomCenterOf(postAt.tile());
        double off = Math.hypot(middle.x - cleric.getX(), middle.z - cleric.getZ());
        if (off > POST_STEP_DIST || Math.abs(middle.y - cleric.getY()) > 1.1) {
            postSettle = 0;
            label(ctx, "going to the aid post");
            boolean run = off > POST_RUN_DIST || hunted;
            MoveActivity.Status status = walkTo(ctx, postAt.tile(), run ? ClericBalance.RUN_SPEED : VillagerModel.WALK_SPEED, run);
            if (status == MoveActivity.Status.FAILED) {
                diary(ctx, "CLERIC cannot get to the aid post at " + postAt.tile().toShortString());
                drivenFrom = postAt.tile();
                leavePost();
                postLook = PATIENT_CHECK_TICKS;
            }
            return false;
        }
        if (off > POST_THERE && ++postSettle < POST_SETTLE_TICKS) {
            if (move != null) cancelMove(ctx);
            cleric.getMoveControl().setWantedPosition(middle.x, cleric.getY(), middle.z, VillagerModel.WALK_SPEED);
            return false;
        }
        cancelMove(ctx);
        post = AidPosts.open(ctx, postAt);
        diary(ctx, "CLERIC opened the aid post at " + postAt.tile().toShortString());
        return true;
    }

    /**
     * No aid post to be had (indoors, on a roof, monsters all round): it waits
     * a few blocks behind the guard nearest a fight or, with the bell rung and
     * no fight in sight, the nearest guard.
     */
    private void tickStandby(Context ctx) {
        // Which guard, and the spot behind it, once a second: looking every
        // tick searched round every guard in the village for monsters, per cleric.
        if (--standoffAge <= 0) {
            standoffAge = STANDOFF_RECHECK_TICKS;
            NpcEntity guard = ClericCallOut.fightToJoin(ctx);
            if (guard == null) guard = ClericCallOut.nearestDefender(ctx);
            standbyGuard = guard;
            if (guard != null) {
                Mob threat = ClericCallOut.nearestMonster(ctx.level(), guard, ClericCare.DANGER_RADIUS);
                BlockPos spot = ClericCallOut.standoffSpot(ctx.level(), guard, threat, ctx.npc(), STANDBY_DIST);
                if (spot != null) standoff = spot;
            }
        }
        NpcEntity guard = standbyGuard;
        if (guard == null || !guard.isAlive()) {
            cancelMove(ctx);
            if (dutyTicks % 40 == 0) lookAtSomeoneNear(ctx);
            return;
        }
        // A route there just failed: wait a second rather than ask for a new
        // one every tick.
        if (standbyRetry > 0) {
            standbyRetry--;
            if (dutyTicks % 20 == 0) ctx.npc().getLookControl().setLookAt(guard, 30f, 30f);
            return;
        }
        if (standoff == null || ClericCallOut.flatDistSqr(ctx.npc(), standoff) <= STANDBY_SETTLED_SQ) {
            cancelMove(ctx);
            if (dutyTicks % 20 == 0) ctx.npc().getLookControl().setLookAt(guard, 30f, 30f);
            return;
        }
        boolean run = ClericCallOut.flatDistSqr(ctx.npc(), standoff) > STANDBY_RUN_SQ;
        MoveActivity.Status status = walkTo(ctx, standoff,
                run ? ClericBalance.RUN_SPEED : VillagerModel.WALK_SPEED, run);
        if (status == MoveActivity.Status.FAILED) {
            // That spot cannot be walked to: stay put, and a new spot is
            // worked out when the second is up.
            cancelMove(ctx);
            standoff = null;
            standbyRetry = STANDOFF_RECHECK_TICKS;
            standoffAge = STANDOFF_RECHECK_TICKS;
        }
    }

    /** One it cannot outrun, and that comes close: a shooter does not. */
    private static boolean isFast(Mob mob) {
        return ClericCallOut.isFast(mob) && !com.alex.test.village.villagers.guard.behavior.combat.GuardShieldTactics.isShooter(mob);
    }

    /** A monster is after it and will not be shaken off: into a house, like anybody else, for a few seconds. */
    private void runForShelter(Context ctx, @Nullable Mob from) {
        dropEverything(ctx);
        huntedChecks = 0;
        hunted = false;
        diary(ctx, "CLERIC hunted by " + (from == null ? "a monster" : from.getName().getString()) + "; running for shelter");
        ClericCallOut.markCornered(ctx.npc(), ctx.level().getGameTime(), ClericCallOut.CHASED_TICKS, from);
        duty = Duty.NONE;
    }

    private void dropEverything(Context ctx) {
        endAct(ctx);
        if (talk != null) {
            talk.stop(ctx);
            talk = null;
        }
        if (fetch != null) {
            fetch.stop(ctx);
            fetch = null;
        }
        leaveDuty(ctx);
    }

    /** A monster came too close: break off and back away from it, at a run. */
    private void beginRetreat(Context ctx, Mob from) {
        dropEverything(ctx);
        duty = Duty.RETREAT;
        retreatGoal = ClericCallOut.standoffSpot(ctx.level(), ctx.npc(), from, ctx.npc(), RETREAT_DIST);
        if (retreatGoal == null) {
            // Nowhere clear behind it: no longer brave for a few seconds, so
            // the brain sends it for shelter like anyone else. It used to run
            // to the nearest guard, mostly the one fighting this very monster.
            diary(ctx, "CLERIC cornered by " + from.getName().getString() + "; running for shelter");
            ClericCallOut.markCornered(ctx.npc(), ctx.level().getGameTime(), ClericCallOut.CORNERED_TICKS, from);
            duty = Duty.NONE;
            return;
        }
        label(ctx, "backing away");
        diary(ctx, "CLERIC backing away from " + from.getName().getString());
    }

    private void tickRetreat(Context ctx) {
        MoveActivity.Status status = walkTo(ctx, retreatGoal, ClericBalance.RUN_SPEED, true);
        if (status != MoveActivity.Status.RUNNING || dutyTicks > RETREAT_MAX_TICKS) {
            leaveDuty(ctx);
            patientCheck = 0;
            postCheck = 0;
            // Cornered (no route away): a second before it tries again, not a
            // new route every tick.
            keepAwayCheck = status == MoveActivity.Status.FAILED ? STANDOFF_RECHECK_TICKS : 0;
        }
    }

    // =========================================================================
    // Walking
    // =========================================================================

    /**
     * Walks or runs toward {@code goal}, asking for a new route when the goal
     * has drifted more than three blocks, has moved at all once
     * {@link #REPATH_INTERVAL} ticks are up, or the last walk has ended.
     *
     * <p>The new route is asked for without stopping first: the walk under way
     * carries on until the new one is ready (VillagerModel swaps them over), as
     * a flee's does. Stopping the old walk halted the cleric while the route was
     * worked out, every 1.5 s and whenever the patient moved: a stop-start run.
     * Not while swimming out of water, which the walk under way already handles.
     */
    private MoveActivity.Status walkTo(Context ctx, BlockPos goal, float speed, boolean running) {
        return walkTo(ctx, goal, speed, running, false);
    }

    /** @param exact onto the very spot; else within two blocks is there, though a wall may be between */
    private MoveActivity.Status walkTo(Context ctx, BlockPos goal, float speed, boolean running, boolean exact) {
        ctx.npc().setRunning(running);
        // On its toes at the post; walking off ends it.
        if (ctx.npc().getAnimation().isClericWork()) {
            ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        }
        boolean stale = move == null || moveGoal == null
                || (!ctx.model().isEscapingWater()
                        && (moveSpeed != speed || moveGoal.distSqr(goal) > REPATH_DRIFT_SQ
                                || (--repathTimer <= 0 && (!moveGoal.equals(goal)
                                        || moveStatus != MoveActivity.Status.RUNNING))));
        if (stale) {
            moveGoal = goal;
            moveSpeed = speed;
            repathTimer = REPATH_INTERVAL;
            move = new MoveActivity(goal, speed, exact);
        }
        MoveActivity.Status status = move.tickOuter(ctx);
        moveStatus = status;
        if (status != MoveActivity.Status.RUNNING) {
            ctx.npc().setRunning(false);
        }
        return status;
    }

    private void cancelMove(Context ctx) {
        if (move != null) {
            move.stop(ctx);
            move = null;
        }
        moveGoal = null;
        ctx.npc().setRunning(false);
    }

    // =========================================================================
    // Misc
    // =========================================================================

    /** What it is doing, over its head after its name; only sent when it changes. */
    private void label(Context ctx, String text) {
        if (text.equals(shownLabel)) return;
        shownLabel = text;
        ctx.npc().setActivityLabel(text);
    }

    private static void diary(Context ctx, String message) {
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " " + message);
    }

    /**
     * Somebody to heal or to bring food. The same questions as when it sets to work ({@link #doTick}, {@link #chooseDuty}):
     * asked less strictly here, it left its free time every two seconds in a famine, or for a scratch on somebody
     * asleep, and found nothing it could do (12-27).
     */
    private static boolean somebodyNeedsIt(Context ctx, ProfessionSettings settings, int level, boolean starvingOnly) {
        return ClericCare.pickPatient(ctx, settings, level, false, false, who -> couldHelp(ctx, settings, who, level)) != null
                || settings.getBool(ClericSettingsSchema.BRING_FOOD) && !foodTripsResting(ctx, ctx.level().getGameTime())
                && ClericCare.pickFoodRecipient(ctx, starvingOnly) != null;
    }

    /**
     * Brain pre-check: anything at all to do: someone to heal, feed or cheer
     * up, its own wounds, the morning prayer, or room on its belt for more bottles.
     */
    public static boolean hasWork(Context ctx) {
        ProfessionSettings settings = ClericCare.settings(ctx.npc());
        if (!settings.getBool(ClericSettingsSchema.WORK_ENABLED)) return WorkTrouble.because(WorkReason.WORK_SWITCHED_OFF);
        if (ClericCallOut.staysOut(ctx, false)) return true;
        int level = ctx.brain().clericSkillLevel();
        if (shouldDrink(ctx, level) || wantsToBrew(ctx, settings, level)) return true;
        if (somebodyNeedsIt(ctx, settings, level, false)) return true;
        // Strength it has brewed for a raid that is coming, and nobody has it yet.
        if (FightPotions.guardToEquip(ctx) != null) return true;
        if (settings.getBool(ClericSettingsSchema.CHEER_UP) && ClericCare.pickSadVillager(ctx) != null) return true;
        return settings.getBool(ClericSettingsSchema.MORNING_PRAYER) && prayerDue(ctx)
                || WorkTrouble.because(WorkReason.ALL_WELL);
    }

    /**
     * Work worth cutting leisure short for: someone hurt, itself too (it is no
     * help to anybody on the ground before it has drunk), or a villager with an
     * empty hunger bar and nothing to eat.
     */
    public static boolean hasUrgentWork(Context ctx) {
        ProfessionSettings settings = ClericCare.settings(ctx.npc());
        if (!settings.getBool(ClericSettingsSchema.WORK_ENABLED)) return false;
        if (ClericCallOut.staysOut(ctx, false)) return true;
        int level = ctx.brain().clericSkillLevel();
        return shouldDrink(ctx, level) || somebodyNeedsIt(ctx, settings, level, true);
    }
}
