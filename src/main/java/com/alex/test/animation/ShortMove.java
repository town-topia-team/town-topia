package com.alex.test.animation;

import javax.annotation.Nullable;

/**
 * One short move played once over the way somebody stands or sits (tools/everyday, folders n3 to n5): it notices the
 * player, shakes off the rain, is glad a raid is over. The server says which and when in one number
 * ({@link #stamp}, NpcEntity {@code playShort}); every client plays the clip by its own clock. The villager's animation
 * state stays what it was (idle, or the chair's), so whatever begins meanwhile simply takes over.
 *
 * <p>No Minecraft types in here: it is unit tested (ShortMoveTest, EverydayClipsTest).
 */
public enum ShortMove {
    // noticing the player (NoticeChoice). How much of the way the head goes to them, and each arm: left, right
    NOD("notice_nod", 32, Where.BOTH, Hands.NONE, 1f, 0f, 0f),
    HEART("notice_heart", 44, Where.BOTH, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    SMALL("notice_small", 40, Where.BOTH, Hands.LEFT, 1f, 0.5f, 0f, Tag.TWIN, Tag.FREE),
    BIG("notice_big", 52, Where.BOTH, Hands.LEFT, 1f, 0.7f, 0f, Tag.TWIN, Tag.FREE),
    BROW("notice_brow", 36, Where.BOTH, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    BOW("notice_bow", 48, Where.STANDING, Hands.LEFT, 0.6f, 0f, 0f, Tag.TWIN),
    WIDE("notice_wide", 52, Where.STANDING, Hands.EMPTY, 1f, 0.7f, 0.7f, Tag.FREE),
    CLAP("notice_clap", 44, Where.STANDING, Hands.EMPTY, 1f, 0f, 0f),
    /** Its own head looks away and back. */
    TWICE("notice_twice", 56, Where.BOTH, Hands.LEFT, 1f, 0f, 0f),
    FAR("notice_far", 68, Where.STANDING, Hands.LEFT, 1f, 0f, 0f),
    /** At once, and it comes round meanwhile. */
    STARTLED("notice_startled", 48, Where.STANDING, Hands.LEFT, 0.6f, 0f, 0f),
    SIZE("notice_size", 60, Where.STANDING, Hands.EMPTY, 1f, 0f, 0f),
    TOOL("notice_tool", 40, Where.STANDING, Hands.TOOL, 1f, 0f, 0.5f),
    /** With its back to the player, and it stays so: its own head goes over the shoulder. */
    BACK("notice_back", 48, Where.STANDING, Hands.LEFT, 0f, 0f, 0f),
    TIRED("notice_tired", 48, Where.BOTH, Hands.LEFT, 0.7f, 0f, 0f),
    SAD("notice_sad", 52, Where.BOTH, Hands.NONE, 0.5f, 0f, 0f),
    /** It does not want to see them. */
    AWAY("notice_away", 52, Where.BOTH, Hands.EMPTY, 0f, 0f, 0f),
    KID_JUMP("notice_kid_jump", 48, Where.STANDING, Hands.EMPTY, 1f, 0f, 0f),
    KID_SHY("notice_kid_shy", 60, Where.STANDING, Hands.EMPTY, 0.5f, 0f, 0f),
    KID_POINT("notice_kid_point", 48, Where.STANDING, Hands.EMPTY, 1f, 0f, 1f),
    // the same on the way somewhere, over the walk (PassingMove): torso, head and arms only
    PASS_NOD("notice_walk_nod", 32, Where.WALKING, Hands.NONE, 1f, 0f, 0f),
    PASS_SMALL("notice_walk_small", 40, Where.WALKING, Hands.LEFT, 1f, 0.5f, 0f, Tag.TWIN, Tag.FREE),
    PASS_BIG("notice_walk_big", 44, Where.WALKING, Hands.LEFT, 1f, 0.7f, 0f, Tag.TWIN, Tag.FREE),
    PASS_BROW("notice_walk_brow", 36, Where.WALKING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    PASS_HEART("notice_walk_heart", 44, Where.WALKING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    PASS_TOOL("notice_walk_tool", 40, Where.WALKING, Hands.TOOL, 1f, 0f, 0.5f),
    // more of them, 12-25 (tools/everyday/GREETINGS.md). On the way somewhere:
    /** They have just gone by on that side and are behind it now: it turns round after them. */
    PASS_AFTER("notice_walk_after", 48, Where.WALKING, Hands.LEFT, 0f, 0f, 0f, Tag.TWIN, Tag.SIDED),
    PASS_SHOULDER("notice_walk_shoulder", 36, Where.WALKING, Hands.NONE, 0f, 0f, 0f, Tag.TWIN, Tag.SIDED),
    PASS_HAT("notice_walk_hat", 40, Where.WALKING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    PASS_TWO("notice_walk_two", 32, Where.WALKING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    PASS_HIGH("notice_walk_high", 40, Where.WALKING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN, Tag.FREE),
    PASS_POINT("notice_walk_point", 36, Where.WALKING, Hands.LEFT, 1f, 0.7f, 0f, Tag.TWIN),
    PASS_CHEER("notice_walk_cheer", 36, Where.WALKING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN, Tag.FREE),
    PASS_FLOURISH("notice_walk_flourish", 44, Where.WALKING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN, Tag.FREE),
    PASS_NECK("notice_walk_neck", 44, Where.WALKING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    PASS_BOTH("notice_walk_both", 40, Where.WALKING, Hands.EMPTY, 1f, 0.5f, 0.5f, Tag.FREE),
    PASS_CLAP("notice_walk_clap", 36, Where.WALKING, Hands.EMPTY, 1f, 0f, 0f),
    PASS_BOW("notice_walk_bow", 40, Where.WALKING, Hands.LEFT, 0.6f, 0f, 0f, Tag.TWIN),
    PASS_CHIN("notice_walk_chin", 24, Where.WALKING, Hands.NONE, 1f, 0f, 0f),
    PASS_TWICE("notice_walk_twice", 48, Where.WALKING, Hands.NONE, 1f, 0f, 0f),
    PASS_SWAY("notice_walk_sway", 36, Where.WALKING, Hands.NONE, 1f, 0f, 0f),
    /** For somebody who is past in a moment. */
    QUICK_NOD("notice_quick_nod", 18, Where.WALKING, Hands.NONE, 1f, 0f, 0f, Tag.EVEN),
    QUICK_HAND("notice_quick_hand", 20, Where.WALKING, Hands.LEFT, 1f, 0.5f, 0f, Tag.TWIN, Tag.EVEN),
    QUICK_FLICK("notice_quick_flick", 20, Where.WALKING, Hands.LEFT, 1f, 0.5f, 0f, Tag.TWIN, Tag.EVEN),
    PASS_BLADE("notice_walk_blade", 36, Where.WALKING, Hands.TOOL, 1f, 0f, 0f),
    PASS_TIP("notice_walk_tip", 32, Where.WALKING, Hands.TOOL, 1f, 0f, 0f),
    PASS_SHIELD("notice_walk_shield", 36, Where.WALKING, Hands.SHIELD, 1f, 0f, 0f),
    PASS_KID_PLANE("notice_walk_kid_plane", 48, Where.WALKING, Hands.EMPTY, 1f, 0f, 0f),
    PASS_KID_WAVE("notice_walk_kid_wave", 44, Where.WALKING, Hands.EMPTY, 1f, 0f, 0f, Tag.FREE),
    PASS_KID_PEEK("notice_walk_kid_peek", 48, Where.WALKING, Hands.LEFT, 0.7f, 0f, 0f),
    PASS_SLEEPY("notice_walk_sleepy", 48, Where.WALKING, Hands.LEFT, 0.8f, 0f, 0f),
    PASS_RAIN("notice_walk_rain", 40, Where.WALKING, Hands.LEFT, 1f, 0f, 0f),
    /** Both arms carry something: the head alone. */
    PASS_LOAD("notice_walk_load", 28, Where.WALKING, Hands.NONE, 1f, 0f, 0f),
    // on the spot
    HAT("notice_hat", 44, Where.BOTH, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    CHIN("notice_chin", 28, Where.BOTH, Hands.NONE, 1f, 0f, 0f),
    POINT("notice_point", 44, Where.BOTH, Hands.LEFT, 1f, 0.5f, 0f, Tag.TWIN),
    CHEER("notice_cheer", 40, Where.BOTH, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN, Tag.FREE),
    NECK("notice_neck", 52, Where.BOTH, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    HIGH("notice_high", 44, Where.BOTH, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN, Tag.FREE),
    THUMP("notice_thump", 40, Where.BOTH, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    BECKON("notice_beckon", 48, Where.BOTH, Hands.LEFT, 1f, 0.5f, 0f, Tag.TWIN, Tag.FREE),
    TILT("notice_tilt", 36, Where.BOTH, Hands.NONE, 1f, 0f, 0f),
    FLOURISH("notice_flourish", 52, Where.STANDING, Hands.LEFT, 0.7f, 0f, 0f, Tag.TWIN, Tag.FREE),
    HIPS("notice_hips", 60, Where.STANDING, Hands.EMPTY, 0.8f, 0f, 0f),
    SWAY("notice_sway", 48, Where.STANDING, Hands.NONE, 1f, 0f, 0f),
    LEAN("notice_lean", 52, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    SLEEPY("notice_sleepy", 56, Where.BOTH, Hands.LEFT, 0.8f, 0f, 0f, Tag.TWIN),
    RAIN("notice_rain", 48, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    COLD("notice_cold", 52, Where.STANDING, Hands.EMPTY, 1f, 0f, 0f),
    BLADE("notice_blade", 44, Where.STANDING, Hands.TOOL, 1f, 0f, 0f),
    SHIELD("notice_shield", 40, Where.STANDING, Hands.SHIELD, 1f, 0f, 0f),
    SEAT_RISE("notice_seat_rise", 52, Where.SEATED, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    /** At a table. */
    SEAT_TAP("notice_seat_tap", 36, Where.SEATED, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    SEAT_SLAP("notice_seat_slap", 44, Where.SEATED, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    SEAT_LEAN("notice_seat_lean", 52, Where.SEATED, Hands.LEFT, 1f, 0.5f, 0f, Tag.TWIN),
    SEAT_OPEN("notice_seat_open", 44, Where.SEATED, Hands.EMPTY, 1f, 0.4f, 0.4f, Tag.FREE),
    SEAT_MUG("notice_seat_mug", 44, Where.SEATED, Hands.TOOL, 1f, 0f, 0.4f),
    /** The player is well to that side: round over the shoulder. */
    SEAT_OVER("notice_seat_over", 48, Where.SEATED, Hands.NONE, 0.5f, 0f, 0f, Tag.TWIN, Tag.SIDED),
    // one of its own for every job
    JOB_FARMER("notice_job_farmer", 52, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_MINER("notice_job_miner", 48, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_LUMBERJACK("notice_job_lumberjack", 56, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_SMITH("notice_job_smith", 52, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_COOK("notice_job_cook", 52, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_BUTCHER("notice_job_butcher", 52, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_RANCHER("notice_job_rancher", 56, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_BUILDER("notice_job_builder", 56, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_GUARD("notice_job_guard", 44, Where.STANDING, Hands.NONE, 1f, 0f, 0f),
    JOB_ARCHER("notice_job_archer", 48, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_CLERIC("notice_job_cleric", 56, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_TEACHER("notice_job_teacher", 48, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_ENCHANTER("notice_job_enchanter", 56, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_DRUID("notice_job_druid", 56, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_BARD("notice_job_bard", 60, Where.STANDING, Hands.LEFT, 0.6f, 0f, 0f, Tag.TWIN),
    JOB_DELVER("notice_job_delver", 52, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    JOB_TRADESMAN("notice_job_tradesman", 48, Where.STANDING, Hands.LEFT, 1f, 0f, 0f, Tag.TWIN),
    /** Lightning struck near by; each game sees to that itself (client/ThunderStart). */
    THUNDER("thunder_flinch", 32, Where.BOTH, Hands.LEFT, 0f, 0f, 0f),
    // before the first bite of the day
    MORNING_SLUMP("morning_slump", 40, Where.SEATED, Hands.EMPTY, 0f, 0f, 0f),
    MORNING_RUB("morning_rub", 40, Where.SEATED, Hands.EMPTY, 0f, 0f, 0f),
    MORNING_YAWN("morning_yawn", 40, Where.SEATED, Hands.EMPTY, 0f, 0f, 0f),
    // a raid is over, somebody has died
    WON_ARMS("won_arms", 64, Where.STANDING, Hands.NO_SHIELD, 0f, 0f, 0f),
    WON_KNEEL("won_kneel", 100, Where.STANDING, Hands.NO_SHIELD, 0f, 0f, 0f),
    MOURN("mourn_bow", 120, Where.STANDING, Hands.NO_SHIELD, 0f, 0f, 0f);

    /** On its feet, on a chair ({@code clip} as it is), both ({@code clip} and {@code clip_sit}), or over the walk. */
    public enum Where { STANDING, SEATED, BOTH, WALKING }

    /**
     * What the hands must be free of: nothing, one of them (the left one, or with a twin either), both; or there must be a tool
     * in the right one, or a shield on the left arm.
     * NO_SHIELD: whoever has a shield on its arm puts it away meanwhile (client/ShieldGeoLayer).
     */
    public enum Hands { NONE, LEFT, EMPTY, TOOL, SHIELD, NO_SHIELD }

    /**
     * TWIN: there is one for the other hand ({@link #RIGHT}). SIDED: its side is where the player is, not either. FREE: its hands
     * touch nothing, so it is made a little smaller or bigger each time. EVEN: always at its own pace.
     */
    public enum Tag { TWIN, SIDED, FREE, EVEN }

    /** The gesture track's blend into a clip, before its own time begins (NpcEntity.FLOURISH). */
    public static final int BLEND = 6;
    /** A move of somebody who has only just come into view is not shown when it began more than this many ticks ago. */
    static final int LATE = 10;
    /** Somebody seen for less than this many ticks has only just come into view. */
    static final int IN_VIEW = 10;
    /** One who was walking when it began: the server stops it at once, its legs swing out and its place slides on for up to 10 ticks. */
    static final int STOPS = 14;
    /** Bits of the number for the move and the hand; the rest is the game time. */
    private static final int BITS = 9, WITH_RIGHT = 1 << 8, MOVES = WITH_RIGHT - 1, REST = (1 << BITS) - 1;
    /** The slowest and the quickest a greeting is made, and the smallest. */
    static final float SLOW = 0.9f, QUICK = 1.12f, LITTLE = 0.82f;

    private static final ShortMove[] ALL = values();

    public final String clip;
    /** The clip's length. */
    public final int ticks;
    public final Where where;
    public final Hands hands;
    /** How much of the way to the other's face the head is turned on top of the clip, and an arm that is held out is lifted. */
    public final float look, left, right;
    private final java.util.Set<Tag> tags;

    ShortMove(String clip, int ticks, Where where, Hands hands, float look, float left, float right, Tag... tags) {
        this.clip = clip;
        this.ticks = ticks;
        this.where = where;
        this.hands = hands;
        this.look = look;
        this.left = left;
        this.right = right;
        this.tags = tags.length == 0 ? java.util.EnumSet.noneOf(Tag.class) : java.util.EnumSet.copyOf(java.util.List.of(tags));
    }

    /** The twin for the right hand, or for the right side. */
    public static final String RIGHT = "_r";

    public boolean is(Tag tag) {
        return tags.contains(tag);
    }

    /** Whether it is one of the greetings: those differ a little every time. */
    public boolean greets() {
        return clip.startsWith("notice_");
    }

    public boolean fits(boolean seated, boolean tool, boolean shield) {
        if (where == (seated ? Where.STANDING : Where.SEATED) || where == Where.WALKING) return false;
        return handsFit(tool, shield);
    }

    /** Whether the hands are free for it. */
    public boolean handsFit(boolean tool, boolean shield) {
        return switch (hands) {
            case NONE, NO_SHIELD -> true;
            case LEFT -> !shield || !tool && is(Tag.TWIN);
            case EMPTY -> !tool && !shield;
            case TOOL -> tool;
            case SHIELD -> shield;
        };
    }

    /** Whether that very hand is free for it. */
    public boolean handFits(boolean right, boolean tool, boolean shield) {
        return hands == Hands.LEFT ? !(right && is(Tag.TWIN) ? tool : shield) : handsFit(tool, shield);
    }

    public String clip(boolean seated) {
        return clip(seated, false);
    }

    /** The clip for one hand or the other. */
    public String clip(boolean seated, boolean right) {
        String of = right && is(Tag.TWIN) ? clip + RIGHT : clip;
        return seated && where == Where.BOTH ? of + EverydayClips.SEATED : of;
    }

    public int stamp(long gameTime) {
        return stamp(gameTime, false);
    }

    /** The number for the clients: which, with which hand, and when it began. Never 0, which says none. */
    public int stamp(long gameTime, boolean right) {
        return (int) gameTime << BITS | (right ? WITH_RIGHT : 0) | ordinal() + 1;
    }

    /** Whether a number says the right hand. */
    public static boolean right(int stamp) {
        return (stamp & WITH_RIGHT) != 0;
    }

    /** How fast the greeting of this number is made. Out of the number itself, so the server and every game agree. */
    public float pace(int stamp) {
        return !greets() || is(Tag.EVEN) ? 1f : SLOW + (QUICK - SLOW) * part(stamp, 0);
    }

    /** How far its arms and its head go, of the whole way. */
    public float size(int stamp) {
        return !greets() || !is(Tag.FREE) ? 1f : LITTLE + (1f - LITTLE) * part(stamp, 16);
    }

    /** How many ticks this one lasts, {@code blend} ticks of easing in too. */
    public int lasts(int stamp, int blend) {
        return (int) Math.ceil((blend + ticks) / pace(stamp) - 1.0E-3);
    }

    /** 0 to 1, different for every number. */
    private static float part(int stamp, int shift) {
        int mixed = stamp * 0x9E3779B1;
        mixed = (mixed ^ mixed >>> 15) * 0x85EBCA6B;
        mixed ^= mixed >>> 13;
        return (mixed >>> shift & 0xFFFF) / 65535f;
    }

    /**
     * The move a new number says, or null when there is none. Somebody seen for {@code seenFor} ticks begins it now, whatever
     * the clocks say (a slow server's runs behind this game's); of one who just came into view only a {@link #fresh} one shows.
     */
    @Nullable
    public static ShortMove begins(int stamp, long gameTime, int seenFor) {
        int which = (stamp & MOVES) - 1;
        if (seenFor < IN_VIEW) return fresh(stamp, gameTime);
        return which < 0 || which >= ALL.length ? null : ALL[which];
    }

    /** Whether it walks on, {@code since} ticks into a move and {@code sinceStep} ticks after its last step: that ends the move. */
    public static boolean walksOff(int since, int sinceStep) {
        return since > STOPS && sinceStep < 2;
    }

    /** The move a number says, or null when there is none, or it is over or half done already at {@code gameTime}. */
    @Nullable
    public static ShortMove fresh(int stamp, long gameTime) {
        int which = (stamp & MOVES) - 1;
        if (which < 0 || which >= ALL.length) return null;
        int late = ((int) gameTime << BITS) - (stamp & ~REST) >> BITS;
        return late >= -LATE && late <= LATE ? ALL[which] : null;
    }
}
