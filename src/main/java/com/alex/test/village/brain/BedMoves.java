package com.alex.test.village.brain;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The moves around a bed that are played once (docs/features/sleep/2026-12-24-bedtime-and-morning.plan.md): how many
 * ticks the game waits for each, and which way a villager gets out of bed in the morning.
 *
 * <p>The game never asks a clip how long it is: the server waits the ticks written here while the client plays the
 * clip, so a length here IS the clip's length in animations/bed.animation.json (BedMovesTest holds each one against
 * its clip as soon as the clip is packed). No Minecraft types in here: it is unit tested.
 */
public final class BedMoves {

    private BedMoves() {}

    // Getting out of bed (round 4). Lying in the bed's frame:
    /** Stirs, stretches, sits up, yawns, rubs the eyes; sits there ({@link #OFF} follows). */
    public static final int WAKE = 66;
    /** The well-slept one: up in one go, a quick stretch; sits there ({@link #OFF} follows). */
    public static final int WAKE_BRISK = 30;
    /** The eager one (whoever has no free tile at the bed's side): up and out in one go, with a hop. */
    public static final int WAKE_SPRING = 30;
    /** The slow one: does not want to; sits there in the end ({@link #OFF} follows). */
    public static final int WAKE_SLOW = 84;
    /** A bed with a block right above it: stirs and stretches flat, ends about to slide out ({@link #UP_LOW} follows). */
    public static final int WAKE_LOW = 50;
    /**
     * Over the edge of the bed ({@link BedEdge}), played by a body whose place is the tile already: sitting up in the
     * bed, swings the legs over, sits on the edge, pushes itself off, one big stretch, stands.
     */
    public static final int OFF = 70;
    /** The same from under a block right above the bed, over a long side: slides out flat, legs first, stands up, the stretch. */
    public static final int OFF_LOW = 70;
    /** Into such a bed: ducks, hips onto the edge, tips back flat and slides in; asleep on its back as it ends. */
    public static final int ON_LOW = 48;
    /** Slid in: it lies on its back this long before it turns to tonight's way to lie. */
    public static final int SLID_IN = 20;
    /** Standing beside the bed: lands from the hop, one big stretch. */
    public static final int UP = 50;
    /** Standing beside a bed with a block right above it: bent low as if just slid out, then the same stretch. */
    public static final int UP_LOW = 50;

    // Getting into bed (round 6). Standing beside the bed, then lying in its frame:
    /** Standing beside the bed before lying down: turns to it, yawns and stretches, crouches, hops. */
    public static final int READY = 60;
    /** The weary one: drags itself, a long slack yawn, a late heavy hop. */
    public static final int READY_TIRED = 80;
    /** Getting into bed, lying frame: lands sitting on the mattress, swings back, wriggles, shuts its eyes. */
    public static final int IN = 60;
    /**
     * Into bed over its edge ({@link BedEdge}), standing frame: turns its back to the bed, sits down on the edge,
     * swings the legs up, sits in the bed. {@link #LIE_BACK} follows, in the bed's frame.
     */
    public static final int ON = 42;
    /** A child's way in ({@link BedWays.Way#KID}): the bed is as high as its hips, so it climbs. */
    public static final int ON_KID = 54;
    /** A child's way in under a block right above the bed: crawls in on hands and knees, rolls onto its back. */
    public static final int ON_LOW_KID = 60;
    /**
     * A happy child, one night in {@link #BOUNCE_ONE_IN}: sitting in its bed it gets up on its feet, bounces twice and
     * lands sitting again; {@link #LIE_BACK} follows. Lying frame.
     */
    public static final int BOUNCE = 44;
    /** A child's bad dream: upright, hugs its knees, looks about, lies down again. Lying frame, from flat to flat. */
    public static final int KID_DREAM = 120;
    /** From the yawn beside the bed, or the stand, into {@link #ON}: the client's blend, which the server waits out too. */
    public static final int ON_BLEND = 6;

    // Later rounds (the lengths are fixed now so the clips can be made against them):
    /**
     * Startled awake (bed_jolt): the tick on which it sits bolt upright. The clip goes on after that (about 60
     * ticks, a tail the game may hold or cut), so this is not its length and it is not in {@link #clipTicks}.
     */
    public static final int JOLT_UPRIGHT = 12;
    /**
     * Startled awake and staying in bed (round 10): how much of bed_jolt the game shows, the sit-up and the look
     * around after it, before it cuts to {@link #LIE_BACK}. Counted by the game whatever the clip's own length is
     * (the clip holds its last picture if it is shorter), so it is not in {@link #clipTicks} either.
     */
    public static final int JOLT = 60;
    /** Lying back down from sitting bolt upright (after a scare). */
    public static final int LIE_BACK = 34;
    /** A yawn while walking home (upper body only). */
    public static final int YAWN_WALK = 60;
    /** At home in the evening: warming up, looking out of the window. */
    public static final int HOME_WARM = 100;
    public static final int HOME_WINDOW = 120;
    /** At home in the evening, beside a child's bed: bends over it, tucks the blanket in, straightens (round 9). */
    public static final int TUCK_IN = 100;
    /** Sleeping on a floor: sitting down, getting up again. */
    public static final int FLOOR_SITDOWN = 50;
    public static final int FLOOR_SITUP = 60;

    // Sleeping on a floor with the legs out (round 11): the states SITDOWN, SLEEP_SITTING_DOWN and SITUP.
    /**
     * The three floor clips: sitting down, the loop asleep, getting up. The game plays them only when all three are
     * packed (animation/BedClips.floor), never a mix with the clips there were before.
     */
    public static final String FLOOR_SITDOWN_CLIP = "bed_floor_sitdown";
    public static final String FLOOR_SLEEP_CLIP = "bed_floor_sleep";
    public static final String FLOOR_SITUP_CLIP = "bed_floor_situp";
    /**
     * A villager eases from its stand into the floor sit-down, and from sitting asleep into the get-up, over this many
     * ticks, and only then does the clip's own first picture show (the client's blend on its sleep track, NpcEntity
     * playFloorClip; tools/bed/CONTRACT.md, 7). The server waits it out as well ({@link #floorSitdownTicks},
     * {@link #floorSitupTicks}), or the end of the clip would be cut.
     */
    public static final int FLOOR_BLEND = 8;
    /**
     * From the sit-down into the loop asleep: the two meet in one pose (sitting, chin on the chest), so the short
     * blend of {@link #JOIN}. Nobody waits for it: the loop has no end.
     */
    public static final int FLOOR_JOIN = BedMoves.JOIN;

    /**
     * How long the server holds somebody who sits down on a floor before it counts as asleep: the blend into the
     * sit-down, then the sit-down. Waited whichever clips the client has: with the clips there were before (1 second
     * of sitting down, eased in over 12 ticks) the villager is down after 32 ticks and sits still for the rest.
     */
    public static int floorSitdownTicks() {
        return FLOOR_BLEND + FLOOR_SITDOWN;
    }

    /**
     * How long the server holds somebody who gets up from a floor before it walks off: the blend into the get-up,
     * then the get-up. With the clips there were before (2 seconds, eased in over 12 ticks) the villager stands after
     * 52 ticks and waits out the rest standing.
     */
    public static int floorSitupTicks() {
        return FLOOR_BLEND + FLOOR_SITUP;
    }

    /**
     * A sleeper eases from its sleeping loop into its wake move over this many ticks, and only then does the move's
     * own first picture show: the client's blend (animation/BedClips), which the server waits out as well
     * ({@link Wake#lyingTicks}), or the end of the move, the push off into the hop, would be cut. Every wake move
     * starts flat on the back (tools/bed/CONTRACT.md, 7): from that loop there is nothing to see of the blend, from
     * a side or the belly it is a quick roll onto the back.
     */
    public static final int WAKE_BLEND = 8;
    /**
     * A sleeper startled upright leaves its sleeping loop faster than a waking one: every tick of this blend is a
     * tick before the fright shows. The client blends by it (animation/BedClips, NpcEntity.playBedWake), and the
     * server waits it out before it counts {@link #JOLT} or {@link #JOLT_UPRIGHT}.
     */
    public static final int JOLT_BLEND = 4;
    /**
     * From one move played lying in the bed into the next where the two meet in a pose they share (sitting upright,
     * then lying back down): the client's short blend (animation/BedClips.JOIN_TICKS; tools/bed/CONTRACT.md, 7),
     * which the server waits out before the second move's own ticks.
     */
    public static final int JOIN = 2;

    // Awake by the campfire in the evening (round 11; tools/bed/CONTRACT.md, 9.14): the states CAMP_SITDOWN,
    // CAMP_SIT and CAMP_SITUP. Not a sleep: the eyes stay open, and nobody falls asleep from this seat.
    /** By its campfire, awake: sitting down, and getting up again. */
    public static final int CAMP_SITDOWN = 50;
    public static final int CAMP_SITUP = 50;
    /** One round of the loop between them. It has no end of its own: {@link #campSeatTicks} picks how many rounds. */
    public static final int CAMP_SIT_ROUND = 160;
    /**
     * The three camp clips: sitting down, the loop sitting awake, getting up. The game plays them only when all three
     * are packed (animation/BedClips.camp), never a mix with the clips there were before.
     */
    public static final String CAMP_SITDOWN_CLIP = "bed_camp_sitdown";
    public static final String CAMP_SIT_CLIP = "bed_camp_sit";
    public static final String CAMP_SITUP_CLIP = "bed_camp_situp";
    /**
     * A traveller eases from its stand into the camp sit-down, and from the loop into the get-up, over this many
     * ticks before the clip's own first picture (the client's blend on its
     * sleep track, NpcEntity playCampClip). The server waits it out as well ({@link #campSitdownTicks},
     * {@link #campSitupTicks}), or the end of the clip would be cut.
     */
    public static final int CAMP_BLEND = 8;
    /** From the camp sit-down into the loop: the two meet in one pose (the camp seat), so the short blend of {@link #JOIN}. */
    public static final int CAMP_JOIN = JOIN;

    /** How long the server holds a traveller sitting down by the fire before the loop: the blend, then the sit-down. */
    public static int campSitdownTicks() {
        return CAMP_BLEND + CAMP_SITDOWN;
    }

    /**
     * How long a traveller's whole awake seat lasts, from the first tick of sitting down to the first of getting up:
     * the time it would like, moved to the nearest one that ends with the loop at the end of a round (one at least).
     * There it is back in the camp seat, which the get-up starts from; cut in the middle, the fist behind the hip
     * goes through the body on its way.
     */
    public static int campSeatTicks(int wanted) {
        int before = campSitdownTicks() + CAMP_JOIN;
        return before + CAMP_SIT_ROUND * Math.max(1, Math.round((wanted - before) / (float) CAMP_SIT_ROUND));
    }

    /** How long the server holds a traveller getting up from its seat by the fire: the blend, then the get-up. */
    public static int campSitupTicks() {
        return CAMP_BLEND + CAMP_SITUP;
    }

    // Morning at the camp (round 11): travellers asleep sitting on their camp tiles get up as villagers do from a
    // floor ({@link #floorSitupTicks}), each after a wait of its own.
    /** The most ticks a traveller sleeps on after its morning has come, so one camp does not rise on one tick. */
    public static final int DAWN_SPREAD = 60;
    private static final long SALT_DAWN = 0x5EED_BED0_0200L;

    /**
     * How many ticks this traveller sleeps on after its morning has come: 0 to {@link #DAWN_SPREAD}, both included,
     * the same all morning and a new roll each day. Rolled with {@link EveningSchedule#sharedRoll}, not the id's
     * hashCode: those clump (seen on film in the villagers' night scares).
     *
     * @param traveller whose morning (the entity's own id; null waits nothing)
     * @param day       the day that starts ({@link EveningSchedule#dayIndex})
     */
    public static int dawnWait(UUID traveller, long day) {
        if (traveller == null) return 0;
        return EveningSchedule.sharedRoll(traveller, day, SALT_DAWN, DAWN_SPREAD + 1);
    }

    /** The standing half of getting up; the lying half is one of {@link Wake}. */
    public static final String UP_CLIP = "bed_up";
    /** The standing half after {@link Wake#LOW}. */
    public static final String UP_LOW_CLIP = "bed_up_low";

    /**
     * A villager standing beside its bed eases from its stand into its ready move over this many ticks, and only then
     * does the move's own first picture show (the client's blend, as {@link #WAKE_BLEND} is lying down). The server
     * waits it out as well ({@link Ready#standingTicks}), or the end of the move, the hop, would be cut.
     */
    public static final int READY_BLEND = 8;
    /**
     * The last ticks of a ready move, the crouch and the spring: over these the game turns the body from facing the
     * bed to the way the bed's foot end points ({@link #readyYaw}), so the hop is a jump with a twist and the body
     * is turned as the first picture in the bed needs it (tools/bed/CONTRACT.md, 6). The clips do not turn.
     */
    public static final int READY_TURN = 8;
    /** The step from the tile into the bed is a cut in the top of the hop: no blend at all. */
    public static final int IN_BLEND = 0;
    /** The lying half of getting into bed; the standing half is one of {@link Ready}. */
    public static final String IN_CLIP = "bed_in";
    /** Startled awake, bolt upright in bed ({@link #JOLT_UPRIGHT}); and lying back down after it. */
    public static final String JOLT_CLIP = "bed_jolt";
    public static final String LIE_BACK_CLIP = "bed_lie_back";
    /** Lying back for one that dropped into bed ({@link BedWays.Way#DROPS}): as long as {@link #LIE_BACK_CLIP}, which the server waits. */
    public static final String FLOP_CLIP = "bed_flop_back";
    public static final String BOUNCE_CLIP = "bed_bounce";
    public static final String KID_DREAM_CLIP = "bed_kid_dream";
    /** At home in the evening, standing in front of the thing: warming up, looking out of the window. */
    public static final String HOME_WARM_CLIP = "bed_home_warm";
    public static final String HOME_WINDOW_CLIP = "bed_home_window";
    /** At home in the evening, standing on a tile beside the pillow of a child's bed, square to the bed: tucking it in. */
    public static final String TUCK_IN_CLIP = "bed_tuck_in";
    /** A villager eases from its stand into a home moment over this many ticks before the clip's own first picture. */
    public static final int HOME_BLEND = 8;

    /** Hunger under this (0 to 100, 100 = full), or health under half: weary ({@link #weary}). */
    public static final float WEARY_HUNGER = 20f;

    /** One CONTENT villager in this many springs out of bed that morning. */
    public static final int SPRING_ONE_IN = 3;

    private static final long SALT_SPRING = 0x5EED_BED0_0100L;

    /** One content child in this many bounces on its bed that night. */
    public static final int BOUNCE_ONE_IN = 3;
    private static final long SALT_BOUNCE = 0x5EED_BED0_0400L;

    /** The lying half of getting up: how a villager leaves its sleep. */
    public enum Wake {
        NORMAL(WAKE, "bed_wake"),
        SPRING(WAKE_SPRING, "bed_wake_spring"),
        BRISK(WAKE_BRISK, "bed_wake_brisk"),
        SLOW(WAKE_SLOW, "bed_wake_slow"),
        LOW(WAKE_LOW, "bed_wake_low");

        /** The clip's length. */
        public final int ticks;
        /** The clip in animations/bed.animation.json. */
        public final String clip;

        Wake(int ticks, String clip) {
            this.ticks = ticks;
            this.clip = clip;
        }

        /**
         * How long the villager goes on lying in the bed from the moment it wakes: the blend into the move, then
         * the move. On the tick after that the server stands it beside the bed, where the move's last picture is.
         */
        public int lyingTicks() {
            return WAKE_BLEND + ticks;
        }

        /** It ends sitting up in the bed and gets out over its edge ({@link BedEdge}); the others end in the air, or half slid out. */
        public boolean sits() {
            return this == NORMAL || this == BRISK || this == SLOW;
        }

        /**
         * The same morning for a villager that can, or cannot, get out over the edge of its bed.
         *
         * @param edge a free tile at a side of the bed or past its foot end
         */
        public Wake over(boolean edge) {
            if (this == LOW) return LOW;
            if (!edge) return SPRING;
            return this == SPRING ? BRISK : this;
        }

        /** How long it is then held beside the bed: the length of the clip that follows ({@link #upClip}). */
        public int upTicks(BedEdge edge) {
            if (this == LOW) return edge != null && edge.low() ? OFF_LOW : UP_LOW;
            return sits() && edge != null ? OFF : UP;
        }

        /** The clip that follows this one, cut to with no blend. {@code edge}: the one it gets out over; null: none is free. */
        public String upClip(BedEdge edge) {
            if (this == LOW) return edge != null && edge.low() ? edge.offLowClip : UP_LOW_CLIP;
            return sits() && edge != null ? edge.offClip : UP_CLIP;
        }
    }

    /** How long getting in over the edge takes from the end of the yawn: the blend, then the clip. */
    public static int onTicks(boolean child, boolean low) {
        return ON_BLEND + (low ? child ? ON_LOW_KID : ON_LOW : child ? ON_KID : ON);
    }

    /**
     * Whether a child bounces on its bed tonight before it lies down.
     *
     * @param room nothing within two blocks over either half of the bed
     */
    public static boolean bounces(boolean child, SleepStyle.Mood mood, boolean room, UUID who, long day) {
        return child && room && mood == SleepStyle.Mood.CONTENT && who != null
                && EveningSchedule.sharedRoll(who, day, SALT_BOUNCE, BOUNCE_ONE_IN) == 0;
    }

    /** The standing half of getting into bed: what a villager does beside its bed before the hop. */
    public enum Ready {
        NORMAL(READY, "bed_ready", 41),
        TIRED(READY_TIRED, "bed_ready_tired", 47);

        /** The clip's length. */
        public final int ticks;
        /** The clip in animations/bed.animation.json. */
        public final String clip;
        /** The yawn and the stretch are over and it stands; what comes after that is the crouch for the hop. */
        public final int yawned;

        Ready(int ticks, String clip, int yawned) {
            this.ticks = ticks;
            this.clip = clip;
            this.yawned = yawned;
        }

        /** How long one that gets in over the edge stands there first: the blend, then the move as far as its yawn goes. */
        public int yawnTicks() {
            return READY_BLEND + yawned;
        }

        /**
         * How long the villager stands beside the bed from the moment it is ready: the blend into the move, then the
         * move. On the tick after that the server lays it in the bed, where the move's last picture, the hop, goes on.
         */
        public int standingTicks() {
            return READY_BLEND + ticks;
        }
    }

    /**
     * Hurt or hungry: health under half, or hunger under {@link #WEARY_HUNGER}. Such a villager gets out of bed
     * slowly ({@link #wake}) and drags itself into it ({@link #ready}).
     *
     * @param hunger 0 to 100, 100 = full
     */
    public static boolean weary(float health, float maxHealth, float hunger) {
        return health < maxHealth * 0.5f || hunger < WEARY_HUNGER;
    }

    /**
     * How this villager gets ready for bed tonight.
     *
     * @param weary hurt or hungry ({@link #weary}): it drags itself
     * @param mood  how it feels as it goes to bed ({@link SleepStyle#mood}); a restless one drags itself too.
     *              Null counts as ordinary
     */
    public static Ready ready(boolean weary, SleepStyle.Mood mood) {
        return weary || mood == SleepStyle.Mood.RESTLESS ? Ready.TIRED : Ready.NORMAL;
    }

    /**
     * The way the body faces (degrees, as Minecraft counts a yaw) with {@code ticksLeft} ticks of its ready move to
     * go. Until the last {@link #READY_TURN} ticks: at the bed. Over those: an equal step each tick, the shortest way
     * round, so that with none left it faces the way the bed's foot end points. From the foot tile that is half a
     * turn (22.5 degrees a tick, always the same way round), from a tile at the bed's side a quarter.
     *
     * @param toBed  the yaw that looks at the bed from where it stands
     * @param toFoot the yaw of the way the bed's foot end points
     */
    public static float readyYaw(float toBed, float toFoot, int ticksLeft) {
        if (ticksLeft >= READY_TURN) return wrapDegrees(toBed);
        if (ticksLeft <= 0) return wrapDegrees(toFoot);
        float turn = wrapDegrees(toFoot - toBed);
        return wrapDegrees(toBed + turn * (READY_TURN - ticksLeft) / READY_TURN);
    }

    /**
     * A client draws the turn of {@link #readyYaw} by its own count, from the tick it first saw the ready move, and
     * this many ticks ahead of the server: the body is turned all the way one tick before the lying body arrives, so
     * a lie-down that comes a tick early still finds it turned.
     */
    public static final int READY_LEAD = 1;

    /**
     * The {@code ticksLeft} a client asks {@link #readyYaw} with.
     *
     * @param ready    the way it gets ready
     * @param seenFor  ticks since this client first saw that move (0 in the tick it arrived)
     */
    public static int readyTicksLeftSeen(Ready ready, int seenFor) {
        return ready.standingTicks() - seenFor - READY_LEAD;
    }

    /**
     * The yaw, as Minecraft counts it (south 0, west 90, north 180, east -90), of one step along x or z: the way a
     * villager faces looking at the bed from its tile ({@link #towardBed}).
     */
    public static float yawOfStep(int stepX, int stepZ) {
        if (stepZ > 0) return 0f;
        if (stepX < 0) return 90f;
        if (stepZ < 0) return 180f;
        return -90f;
    }

    /** {@code degrees} as the same direction from -180 up to, not including, 180. */
    static float wrapDegrees(float degrees) {
        float wrapped = degrees % 360f;
        if (wrapped >= 180f) wrapped -= 360f;
        if (wrapped < -180f) wrapped += 360f;
        return wrapped;
    }

    /**
     * Where a villager stands as it is about to get into a bed, seen from the bed. The moves of getting in are made
     * for the tiles that touch the bed with a whole side; from anywhere else it lies down as it always did, in one
     * picture.
     */
    public enum Tile {
        /** Past the foot end, in line with the bed: the bed is straight ahead. */
        FOOT(true),
        /** Beside the foot half, on either long side. */
        SIDE_FOOT(true),
        /** Beside the pillow half, on either long side. */
        SIDE_HEAD(true),
        /** Past the pillow, in line with the bed. */
        HEAD(true),
        /** On the bed itself, at a corner of it, or further off. */
        ELSEWHERE(false);

        /** A tile right beside the bed: the ready move and the hop are played from here. */
        public final boolean besideBed;

        Tile(boolean besideBed) {
            this.besideBed = besideBed;
        }
    }

    /**
     * Which tile beside a bed a place is. Heights are the caller's business.
     *
     * @param headX   the bed's head block (where the pillow is)
     * @param headZ   the bed's head block
     * @param towardX the bed's facing, which points from its foot to its head: one step along x (-1, 0 or 1)
     * @param towardZ the same along z; exactly one of the two is not 0
     * @param x       the block the villager stands in
     * @param z       the block the villager stands in
     */
    public static Tile tile(int headX, int headZ, int towardX, int towardZ, int x, int z) {
        int dx = x - headX, dz = z - headZ;
        // Along the bed: 0 the head block, -1 the foot block, -2 the tile past the foot end, 1 the one past the pillow.
        int along = dx * towardX + dz * towardZ;
        // Across it: 0 in line with the bed, 1 or -1 the tiles at its long sides.
        int across = Math.abs(dx * towardZ - dz * towardX);
        if (across == 0) return along == -2 ? Tile.FOOT : along == 1 ? Tile.HEAD : Tile.ELSEWHERE;
        if (across == 1) return along == -1 ? Tile.SIDE_FOOT : along == 0 ? Tile.SIDE_HEAD : Tile.ELSEWHERE;
        return Tile.ELSEWHERE;
    }

    /**
     * The step (x and z, each -1, 0 or 1, one of them 0) from a tile beside the bed toward the bed block it touches:
     * the way a villager standing there looks at its bed. Null for a place that is not beside the bed.
     */
    public static int[] towardBed(int headX, int headZ, int towardX, int towardZ, int x, int z) {
        int dx = x - headX, dz = z - headZ;
        int across = dx * towardZ - dz * towardX;
        return switch (tile(headX, headZ, towardX, towardZ, x, z)) {
            case FOOT -> new int[]{towardX, towardZ};
            case HEAD -> new int[]{-towardX, -towardZ};
            // Back across the bed's long side: the across axis is (towardZ, -towardX).
            case SIDE_FOOT, SIDE_HEAD -> new int[]{-across * towardZ, across * towardX};
            case ELSEWHERE -> null;
        };
    }

    private static final Map<String, Integer> CLIP_TICKS = new LinkedHashMap<>();
    static {
        for (Wake wake : Wake.values()) CLIP_TICKS.put(wake.clip, wake.ticks);
        CLIP_TICKS.put(UP_CLIP, UP);
        CLIP_TICKS.put(UP_LOW_CLIP, UP_LOW);
        BedWays.clipTicks(CLIP_TICKS);
        for (Ready ready : Ready.values()) CLIP_TICKS.put(ready.clip, ready.ticks);
        CLIP_TICKS.put(IN_CLIP, IN);
        for (BedEdge edge : BedEdge.values()) {
            CLIP_TICKS.put(edge.offClip, OFF);
            CLIP_TICKS.put(edge.onClip, ON);
            if (!edge.low()) continue;
            CLIP_TICKS.put(edge.offLowClip, OFF_LOW);
            CLIP_TICKS.put(edge.onLowClip, ON_LOW);
        }
        CLIP_TICKS.put(LIE_BACK_CLIP, LIE_BACK);
        CLIP_TICKS.put(FLOP_CLIP, LIE_BACK);
        CLIP_TICKS.put(BOUNCE_CLIP, BOUNCE);
        CLIP_TICKS.put(KID_DREAM_CLIP, KID_DREAM);
        CLIP_TICKS.put("bed_yawn_walk", YAWN_WALK);
        CLIP_TICKS.put(HOME_WARM_CLIP, HOME_WARM);
        CLIP_TICKS.put(HOME_WINDOW_CLIP, HOME_WINDOW);
        CLIP_TICKS.put(TUCK_IN_CLIP, TUCK_IN);
        ArmorDressing.clipTicks(CLIP_TICKS);
        BedsideGear.clipTicks(CLIP_TICKS);
        CLIP_TICKS.put(FLOOR_SITDOWN_CLIP, FLOOR_SITDOWN);
        CLIP_TICKS.put(FLOOR_SITUP_CLIP, FLOOR_SITUP);
        CLIP_TICKS.put(CAMP_SITDOWN_CLIP, CAMP_SITDOWN);
        CLIP_TICKS.put(CAMP_SITUP_CLIP, CAMP_SITUP);
        // Not bed_jolt: the game counts to JOLT_UPRIGHT inside it, the clip itself is longer.
    }

    /**
     * Every clip the game waits for by its whole length, with its ticks: what a packed clip is held against. The
     * sleeping loops are not in here (nobody waits for a loop), nor is bed_jolt ({@link #JOLT_UPRIGHT}).
     */
    public static Map<String, Integer> clipTicks() {
        return java.util.Collections.unmodifiableMap(CLIP_TICKS);
    }

    /**
     * Which way this villager gets out of bed this morning.
     *
     * @param lowCeiling a block right above the bed: there is no room to sit up, so it stays flat (wins over all else)
     * @param child      children are up in one go ({@link Wake#over}: sitting up at once, or with no free tile the hop)
     * @param weary      hurt or hungry: slowly
     * @param mood       how it slept ({@link SleepStyle#mood}); null counts as ordinary
     * @param villager   whose morning (one content villager in {@link #SPRING_ONE_IN} springs up, a new roll each day)
     * @param day        the day that starts ({@link EveningSchedule#dayIndex})
     */
    public static Wake wake(boolean lowCeiling, boolean child, boolean weary, SleepStyle.Mood mood, UUID villager, long day) {
        if (lowCeiling) return Wake.LOW;
        if (child) return Wake.SPRING;
        if (weary || mood == SleepStyle.Mood.RESTLESS) return Wake.SLOW;
        if (mood == SleepStyle.Mood.CONTENT && villager != null
                && EveningSchedule.sharedRoll(villager, day, SALT_SPRING, SPRING_ONE_IN) == 0) {
            return Wake.SPRING;
        }
        return Wake.NORMAL;
    }
}
