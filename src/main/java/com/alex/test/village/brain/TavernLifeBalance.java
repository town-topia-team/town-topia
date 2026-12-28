package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;

/**
 * The numbers behind a tavern guest's small doings ({@link TavernLife}), in one place to tune
 * (plan: docs/features/village-life/2026-12-19-livelier-tavern.plan.md, R2 and R3).
 */
public final class TavernLifeBalance {

    private TavernLifeBalance() {}

    /** Wait between one guest's doings, drawn fresh after each: 6 to 15 s (was 15-40 s until the 12-21 plan R2). */
    public static final int MOMENT_MIN_TICKS = 120;
    public static final int MOMENT_MAX_TICKS = 300;
    /** And at least this long still after a doing (or a mood) ends, so one does not run straight into the next: 3 s. */
    public static final int MOMENT_AFTER_TICKS = 60;
    /** The first wait after settling: at least this, plus a share of the longest wait taken from the villager's id. */
    public static final int FIRST_MOMENT_MIN_TICKS = 60;

    /** How often each doing is picked (out of their sum); one that does not fit right now drops out. */
    public static final int WEIGHT_SIP = 30;   // about a third of what a seated guest does (was 50, about half; 12-21 R2)
    public static final int WEIGHT_LOOK = 15;
    public static final int WEIGHT_LAUGH = 20;
    /** R3. A story needs someone to tell it to (the laugh's company rule). */
    public static final int WEIGHT_STORY = 12;
    /** R3 moods, on a chair only; quiet villagers more, chatty ones less. */
    public static final int WEIGHT_LEAN_BACK = 9;
    public static final int WEIGHT_CHIN = 9;
    /** R3. Times this much in the last part of the stay ({@link #LATE_STAY}). */
    public static final int WEIGHT_YAWN = 5;
    public static final int YAWN_LATE_FACTOR = 3;
    /** R3. Only on a chair in the last part of the stay, and only while the tavern's doze count allows it. */
    public static final int WEIGHT_DOZE = 8;
    /** A laugh or a story needs another villager this close (blocks). */
    public static final double LAUGH_COMPANY_RADIUS = 3.0;

    /** Share of the stay after which a guest counts as late: yawns grow likelier and dozing starts. */
    public static final float LATE_STAY = 2f / 3f;
    /** At most one dozing guest per this many guests, per tavern per night (at least one). */
    public static final int GUESTS_PER_DOZE = 6;
    /** How far from the dozer guests are counted for that (blocks). */
    public static final double DOZE_COUNT_RADIUS = 16.0;

    /** A mood (lean back, head in hand) lasts this long, then the guest sits up. */
    public static final int MOOD_MIN_TICKS = 400;
    public static final int MOOD_MAX_TICKS = 1200;
    /** Nothing new starts this close to the guest's leaving time, and a mood ends by then: 10 s, longer than any single
     *  doing (the doze, 8.3 s). It was 45 s: with stays of 75-120 s a guest sat still for half its visit and never dozed. */
    public static final int LEAVE_QUIET_TICKS = 200;

    /** Ticks after the start of a doing to its sound: the keyed moment in the clip plus the gesture blend in. */
    public static final int SIP_SWALLOW_TICK = 29 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    public static final int LAUGH_SOUND_TICK = 10 + VillagerAnimationState.GESTURE_BLEND_TICKS;

    /** The swallow (generic drink sound) and the laugh (villager celebrate, pitched up): soft, softer near sleepers. */
    public static final float SIP_VOLUME = 0.25f;
    public static final float LAUGH_VOLUME = 0.3f;
    public static final float LAUGH_PITCH = 1.25f;
    public static final float NEAR_SLEEPER_VOLUME = 0.4f;

    /** R3 tavern chats: the speaker tells a story 1 time in this many lines; the listener laughs 1 time in this many stories (else nods). */
    public static final int CHAT_STORY_ONE_IN = 2;
    public static final int CHAT_LAUGH_ONE_IN = 3;
    /** Tavern chats: when the friend's line is not a story, the listener drinks 1 time in this many (12-21). */
    public static final int CHAT_SIP_ONE_IN = 2;
    /** The listener reacts this long after the story started: near its end, after the flick. */
    public static final int CHAT_REACT_TICKS = 58;

    /** 12-21 plan R3, onlookers ({@link TavernReactions}): a guest's laugh sets off a neighbour's 1 time in this many. */
    public static final int LAUGH_SPREAD_ONE_IN = 3;
    /** A story's listeners: within this many blocks of the teller (about one table), laughing 1 time in this many, else a nod. */
    public static final double STORY_REACT_RADIUS = 2.5;
    /** 12-26: how long eyes stay on whoever laughed, won or came in; and on one who tells a story, or whom it is told. */
    public static final int REACT_LOOK_TICKS = 45, STORY_LOOK_TICKS = 80;
    public static final int STORY_LAUGH_ONE_IN = 2;
    /** The story clip's tick (blend included) when its listeners are cued: just before its end (80 + blend). */
    public static final int STORY_REACT_TICK = 64 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    /** Guests this close watch an arm wrestle (heads turned) and clap or raise at the slam. */
    public static final double WATCH_RADIUS = 6.0;
    /** Guests this close to a dice winner raise their tankard to it. */
    public static final double DICE_WATCH_RADIUS = 3.0;
    /** 12-21 plan R4, table toasts: a chance per moment check (every 5 s) once the tavern's wait is over, 1 in this many. */
    public static final int TABLE_TOAST_CHANCE = 3;
    /** The tavern's wait after a table toast: 1 to 2 min (any table). */
    public static final int TABLE_TOAST_GAP_MIN_TICKS = 1200;
    public static final int TABLE_TOAST_GAP_MAX_TICKS = 2400;
    /** The others at the table raise this many ticks after the starter, plus up to the jitter (ragged, never in step). */
    public static final int TABLE_TOAST_FOLLOW_MIN_TICKS = 3;
    public static final int TABLE_TOAST_FOLLOW_JITTER_TICKS = 6;
    /** At most this many onlookers react to one event. */
    public static final int REACT_MAX = 3;
    /** A reaction not started within this many ticks of its time is dropped. */
    public static final int CUE_STALE_TICKS = 40;

    /** R4 cheers ({@link TavernMoments}): how often a tavern looks for a pair, and one look in this many picks one. */
    public static final int MOMENT_CHECK_TICKS = 100;
    public static final int MOMENT_CHANCE = 4;
    /** Pause after a toast before the next pair at that tavern: 40-80 s. */
    public static final int MOMENT_PAUSE_MIN_TICKS = 800;
    public static final int MOMENT_PAUSE_MAX_TICKS = 1600;
    /** A guest must have been settled this long. */
    public static final int MOMENT_SETTLED_TICKS = 200;
    /** From choosing the pair to the shared start: time for standing guests to turn to each other. */
    public static final int CHEERS_LEAD_TICKS = 12;
    public static final float STAND_TURN_PER_TICK = 18f;
    /** The standing clink (key 15 of tavern_cheers_stand) and the swallow in every cheers (the drink's bob, key 44). */
    public static final int CHEERS_CLINK_TICK = 15 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    public static final int CHEERS_SWALLOW_TICK = 44 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    /** The clink: a wooden knock pitched up, between the two tankards (blocks over the feet), and a few foam drops. */
    public static final float CLINK_VOLUME = 0.4f;
    public static final float CLINK_PITCH = 1.6f;
    public static final double CLINK_HEIGHT = 1.0;
    public static final int FOAM_DROPS = 4;

    /** R5 ({@link TavernMoments#songEnded}): a song end is acted on only this soon after (guests tick it). */
    public static final int SONG_END_LATE_TICKS = 5;
    /** Applause at most this often per tavern (a bard alone plays short pieces): 20 s. */
    public static final int CLAP_GAP_TICKS = 400;
    /** 1 song end in this many raises a room toast instead, at most once every 3 minutes per tavern. */
    public static final int TOAST_CHANCE = 3;
    public static final int TOAST_GAP_TICKS = 3600;
    /** The bard's listeners (this close to the stage) mostly clap; others sometimes join. */
    public static final double CLAP_NEAR_BLOCKS = 7.0;
    public static final float CLAP_NEAR_CHANCE = 0.85f;
    public static final float CLAP_FAR_CHANCE = 0.3f;
    /** The ripple: each guest starts later by its distance from the stage (ticks a block, at most 8) plus 0-2. */
    public static final double RIPPLE_TICKS_PER_BLOCK = 0.8;
    public static final int RIPPLE_MAX_TICKS = 8;
    public static final int RIPPLE_JITTER_TICKS = 2;
    /** The toast's raise (key 17) and swallow (key 41, the second gulp's bob). */
    public static final int TOAST_RAISE_TICK = 17 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    public static final int TOAST_SWALLOW_TICK = 41 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    /** A few sociable guests cheer out loud at the raise: sociability (0.70-1.00) at least this, then 1 in this many. */
    public static final float TOAST_CHEER_SOCIABILITY = 0.85f;
    public static final int TOAST_CHEER_CHANCE = 4;
    public static final float TOAST_CHEER_VOLUME = 0.5f;

    /** R6: counters ({@link TavernTables#isCounter}) are looked for again this often per tavern: 30 s. */
    public static final int COUNTER_REFRESH_TICKS = 600;
    /** A standing adult picks a free tile beside a counter this often, when there is one. */
    public static final float COUNTER_SPOT_CHANCE = 0.6f;
    /** At a counter the lean is most of what a guest does, for 30-80 s at a time. */
    public static final int WEIGHT_COUNTER_LEAN = 120;
    public static final int COUNTER_MOOD_MIN_TICKS = 600;
    public static final int COUNTER_MOOD_MAX_TICKS = 1600;
    /** The lean's loop starts after its 24-tick _in clip (and the blend); its sip swallows at loop tick 98 of 160. */
    public static final int COUNTER_LOOP_START_TICKS = 24 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    public static final int COUNTER_LOOP_TICKS = 160;
    public static final int COUNTER_SWALLOW_TICK = 98;
    /** A guest walks in (settles for the first time): up to 2 guests within 8 blocks, each 1 in 2, raise their tankard to
     *  it. A seated one only if the newcomer is within its head's turn; a standing one turns to it first. */
    public static final double WELCOME_RADIUS = 8.0;
    public static final float WELCOME_CHANCE = 0.5f;
    public static final int WELCOME_MAX = 2;
    public static final float WELCOME_HEAD_TURN = 75f;
    public static final int WELCOME_TURN_TICKS = 10;
    /** The same for a player walking in: looked for once a second per tavern; greeted again only after 2 minutes away. */
    public static final int PLAYER_CHECK_TICKS = 20;
    public static final int PLAYER_AWAY_TICKS = 2400;

    /** R7 arm wrestling ({@link TavernMoments}): looked for at the moment checks, one look in this many starts a bout,
     *  at most one bout per tavern at a time, 1-2 min apart (from one bout's start to the next), twice a night per guest (12-21 R5). */
    public static final int BOUT_CHANCE = 3;
    public static final int BOUT_GAP_MIN_TICKS = 1200;   // 1-2 min (was 2-4 min until the 12-21 plan R5)
    public static final int BOUT_GAP_MAX_TICKS = 2400;
    /** Bouts a guest may have a night (was 1), a rematch included. */
    public static final int BOUTS_PER_NIGHT = 2;
    /** The loser asks for a rematch 1 time in this many; it starts this long after the win/lose clip, if both are still free. */
    public static final int REMATCH_ONE_IN = 3;
    public static final int REMATCH_PAUSE_TICKS = 40;
    /** A rematch not started within this many ticks of its time is forgotten. */
    public static final int REMATCH_STALE_TICKS = 300;
    /** From choosing the two to the shared start. */
    public static final int BOUT_LEAD_TICKS = 8;
    /** The lock (tavern_wrestle_lock, 40 ticks after the blend in), then 2-5 strain loops of 40 ticks: 4-10 s of straining. */
    public static final int WRESTLE_LOCK_TICKS = 40 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    public static final int WRESTLE_LOOP_TICKS = 40;
    public static final int WRESTLE_LOOPS_MIN = 2;
    public static final int WRESTLE_LOOPS_MAX = 5;
    /** A bout still listed this long after its start is gone (lock + strain + the ending clip is at most 306 ticks). */
    public static final int BOUT_STALE_TICKS = 400;
    /** Both must stay at least this much longer, so nobody walks out mid-bout. */
    public static final int BOUT_STAY_TICKS = BOUT_STALE_TICKS;
    /** The winner's slam on the table (key 13 of tavern_wrestle_win) and its fist pump (key 25), after the blend in. */
    public static final int WRESTLE_SLAM_TICK = 13 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    public static final int WRESTLE_CHEER_TICK = 25 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    public static final float WRESTLE_SLAM_VOLUME = 0.6f;
    public static final float WRESTLE_CHEER_VOLUME = 0.7f;

    /** R8 dice ({@link TavernDice}): looked for at the moment checks, one look in this many starts a game, at most one game per
     *  tavern at a time, 1.5-3 min apart (from one game's start to the next), twice a night per guest (12-21 R5), two to four players. */
    public static final int DICE_CHANCE = 4;
    public static final int DICE_GAP_MIN_TICKS = 1800;   // 1.5-3 min (was 3-5 min until the 12-21 plan R5)
    public static final int DICE_GAP_MAX_TICKS = 3600;
    /** Dice games a guest may play a night (was 1). */
    public static final int DICE_PER_NIGHT = 2;
    public static final int DICE_PLAYERS_MAX = 4;
    /** Players must stay at least this much longer: the longest game (4 players, 2 rounds) is 1072 ticks. */
    public static final int DICE_STAY_TICKS = 1100 + LEAVE_QUIET_TICKS;
    public static final int DICE_LEAD_TICKS = 8;
    /** tavern_dice_in (34 ticks), tavern_dice_throw (92), and the slower of win / groan (66), each after the blend in. */
    public static final int DICE_IN_TICKS = 34 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    public static final int DICE_THROW_TICKS = 92 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    /** One turn: the throw, then a short beat before the next player. */
    public static final int DICE_TURN_TICKS = DICE_THROW_TICKS + 6;
    public static final int DICE_REACT_TICKS = 66 + VillagerAnimationState.GESTURE_BLEND_TICKS + 8;
    /** Keys of tavern_dice_throw: the shakes by the ear, the die's three landings. Of _win: the first punch. Of _groan: head back. */
    public static final int[] DICE_RATTLE_TICKS = after(15, 17, 20, 22, 25, 27);
    public static final int[] DICE_BOUNCE_TICKS = after(43, 48, 52);
    public static final int DICE_CHEER_TICK = 9 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    public static final int DICE_GROAN_TICK = 8 + VillagerAnimationState.GESTURE_BLEND_TICKS;
    public static final float DICE_RATTLE_VOLUME = 0.25f;
    public static final float DICE_BOUNCE_VOLUME = 0.4f;
    public static final float DICE_CHEER_VOLUME = 0.6f;
    public static final float DICE_GROAN_VOLUME = 0.4f;

    // ---- Standing guests plan R2: room to stand -----------------------------------------------------------

    /** One standing place per this many open floor tiles (not by the door, not in front of a chair, not a table top). */
    public static final int STAND_TILES_PER_GUEST = 4;
    /** Standing places a tavern always has, if it has that many open tiles. */
    public static final int STAND_MIN = 2;
    /** Standing places a tavern never goes over, however big. */
    public static final int STAND_MAX = 12;
    /** Tonight's standing places differ by up to this many either way (rolled per tavern per night). */
    public static final int STAND_NIGHT_SWING = 1;

    // ---- Standing guests plan R3: standing groups ---------------------------------------------------------

    /** Most standing guests in one group (the bar is not counted as a group of its own). */
    public static final int GROUP_MAX = 4;
    /** A stander in a group (or at the bar) stays on its tile this long before it may move (ticks; was 200-500). */
    public static final int GROUP_STAY_MIN_TICKS = 1200;
    public static final int GROUP_STAY_MAX_TICKS = 2400;
    /** A stander in a group takes a chair that comes free 1 time in this many (alone: always). */
    public static final int GROUP_CHAIR_ONE_IN = 3;
    /** How often a stander looks again where its group's middle is (ticks). */
    public static final int GROUP_FACE_REFRESH_TICKS = 40;
    /** Snapped onto its tile's middle on arriving only when this close to it already (blocks), so the snap is small. */
    public static final double GROUP_SNAP_MAX = 0.6;

    // ---- Standing guests plan R4: standing group life ------------------------------------------------------

    /** A standing clink (two free standers face to face on neighbouring tiles) is tried 1 moment check in this many. */
    public static final int GROUP_CLINK_CHANCE = 2;
    /** Earliest next standing clink after one (ticks); the room's own cheers go on as before. */
    public static final int GROUP_CLINK_GAP_MIN_TICKS = 600;
    public static final int GROUP_CLINK_GAP_MAX_TICKS = 1200;
    /** A standing group's toast: tried 1 moment check in this many, with at least this many free standers together. */
    public static final int GROUP_TOAST_CHANCE = 3;
    public static final int GROUP_TOAST_MIN = 3;
    public static final int GROUP_TOAST_GAP_MIN_TICKS = 1200;
    public static final int GROUP_TOAST_GAP_MAX_TICKS = 2400;
    /** Standers within this of the one who starts it (flat, squared blocks; the standing groups' talking distance) join its toast. */
    public static final double GROUP_TOAST_RADIUS_SQ = 5.0;

    private static int[] after(int... keys) {
        for (int i = 0; i < keys.length; i++) keys[i] += VillagerAnimationState.GESTURE_BLEND_TICKS;
        return keys;
    }
}
