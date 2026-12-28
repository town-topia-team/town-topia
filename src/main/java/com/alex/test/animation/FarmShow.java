package com.alex.test.animation;

import com.alex.test.animation.FarmMove.Kind;
import com.alex.test.animation.FarmMove.Mood;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * One tile, melon or bush of a farmer's work, piece by piece: he steps up his way, swings in an order of his own, now and then
 * stops for a little moment, and ends it his way. It fills exactly the time the job takes, which stays what it was.
 *
 * <p>Only one number is sent ({@link #pack}, the synced work sequence): the server and every screen work out the same show from
 * it and the farmer's own number ({@link #ownNumber}). Every swing, start and ending is as likely as the others: they are dealt
 * in shuffled rounds that run on from tile to tile. Times are work ticks since the show began, 3 in 4 game ticks while he is
 * sad. No Minecraft in here, the farm tool compiles it too.
 */
public final class FarmShow {

    /** Easing from how he stood into the first piece: the work clips' blend in. */
    public static final int LEAD_IN = 8;
    /** The job ends this long after the last piece does. */
    private static final int SPARE = 1;
    private static final int START_BITS = 11, TICK_BITS = 9, COUNT_BITS = 7;
    private static final int TICK_SHIFT = START_BITS, COUNT_SHIFT = TICK_SHIFT + TICK_BITS, MOOD_SHIFT = COUNT_SHIFT + COUNT_BITS,
            LOW_SHIFT = MOOD_SHIFT + 3, STAY_SHIFT = LOW_SHIFT + 1;
    private static final int START_MASK = (1 << START_BITS) - 1;
    public static final int MAX_TICKS = (1 << TICK_BITS) - 1, COUNTS = 1 << COUNT_BITS;
    /** The composter's beat (FarmerCompost.TICKS_PER_ITEM): each of its moves is that long, the item in it {@code ITEM_TICKS - LEAD_IN} into it. */
    public static final int ITEM_TICKS = 12;
    private static final float SAD_PACE = 0.75f;
    /** A short job may play this much quicker than drawn to hold a longer start or ending. */
    private static final float MOST = 1.15f;
    /** Never quicker than this: with less time than that he leaves out the start, then the swings, and only ends it. */
    static final float QUICKEST = 1.3f;
    /** Jobs this short are a skilled hand's (level 75 and up with a good tool): only they get the master's moves. */
    static final int MASTER_TICKS = 110;
    /** Dealt per tile from the swings' endless shuffled row; more than any tile needs. */
    private static final int DEALT = 24;
    /** One tile in this many has a little moment, never two running. */
    private static final int MOMENT_ONE_IN = 5;
    /** The farmers' own paces: the calm one's and the brisk one's. */
    private static final double CALM = 0.96, BRISK = 1.14;

    private static final Map<Kind, List<FarmMove>> MOVES = new EnumMap<>(Kind.class);

    static {
        for (Kind kind : Kind.values()) MOVES.put(kind, new ArrayList<>());
        for (String row : FarmMoves.rows()) {
            FarmMove move = FarmMove.read(row);
            MOVES.get(move.kind()).add(move);
        }
    }

    /** One piece: when it starts and how fast it plays. */
    public record Step(FarmMove move, float start, float pace) {
        public float end() { return start + move.ticks() / pace; }

        /** Where the clip is at this time, never quite its end (GeckoLib would stop it there). */
        public float clipTick(float at) { return Math.max(0f, Math.min((at - start) * pace, move.ticks() - 0.001f)); }
    }

    public record Moment(FarmMove.Cue cue, float at) {}

    private final List<Step> steps;
    private final List<Moment> moments;
    private final int hits;
    private final float done;

    private FarmShow(List<Step> steps) {
        this.steps = List.copyOf(steps);
        List<Moment> all = new ArrayList<>();
        int hits = 0;
        float done = steps.get(steps.size() - 1).end();
        for (Step step : steps) {
            for (FarmMove.Cue cue : step.move().cues()) {
                float at = step.start() + cue.tick() / step.pace();
                all.add(new Moment(cue, at));
                if (cue.kind() == 'H') hits++;
                if (cue.kind() == 'D') done = at;
            }
        }
        all.sort((a, b) -> Float.compare(a.at(), b.at()));
        this.moments = Collections.unmodifiableList(all);
        this.hits = hits;
        this.done = done;
    }

    /** Whether there are pieces for that work. */
    public static boolean has(Kind kind) { return !MOVES.get(kind).isEmpty(); }

    // ---- the synced number

    /**
     * @param ticks work ticks the job takes from now
     * @param count how many shows he has done, so each is another
     * @param low   he is already down on his knee
     * @param stay  and stays down at the end: the next job is on the same tile
     */
    public static int pack(long gameTime, int ticks, int count, Mood mood, boolean low, boolean stay) {
        return (int) (gameTime & START_MASK) | Math.clamp(ticks, 1, MAX_TICKS) << TICK_SHIFT
                | (count & COUNTS - 1) << COUNT_SHIFT | mood.ordinal() << MOOD_SHIFT | (low ? 1 : 0) << LOW_SHIFT | (stay ? 1 : 0) << STAY_SHIFT;
    }

    public static int ticks(int packed) { return packed >>> TICK_SHIFT & MAX_TICKS; }

    public static int count(int packed) { return packed >>> COUNT_SHIFT & COUNTS - 1; }

    public static Mood mood(int packed) { return Mood.values()[Math.min(packed >>> MOOD_SHIFT & 7, Mood.values().length - 1)]; }

    public static boolean low(int packed) { return (packed >>> LOW_SHIFT & 1) != 0; }

    public static boolean stays(int packed) { return packed >>> STAY_SHIFT != 0; }

    /** Work ticks a game tick brings. */
    public static float pace(int packed) { return mood(packed) == Mood.SAD ? SAD_PACE : 1f; }

    /** Work ticks since it began, by the game's clock; a little below 0 when this screen's clock is behind. */
    public static float elapsed(int packed, long gameTime) {
        int since = (int) (gameTime - (packed & START_MASK)) & START_MASK;
        if (since > START_MASK - 200) since -= START_MASK + 1;
        return since * pace(packed);
    }

    /** A farmer's own number, for life: his pace, big swings or neat ones, his own order. */
    public static int ownNumber(java.util.UUID id) {
        return (int) mix(id.getMostSignificantBits() ^ id.getLeastSignificantBits());
    }

    private static long mix(long h) {
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return h ^ h >>> 31;
    }

    private static double share(int own, int what) { return (mix(own * 31L + what) >>> 11) / (double) (1L << 53); }

    /** Whether he is one for the wide swings. */
    public static boolean big(int own) { return share(own, 1) < 0.5; }

    /** How brisk he likes it, 1 = as drawn. */
    public static double likes(int own) { return CALM + (BRISK - CALM) * share(own, 2); }

    // ---- building

    /** The show this number stands for. Any number gives one that plays. */
    public static FarmShow of(Kind kind, int packed, int own) {
        int count = count(packed);
        Mood mood = mood(packed);
        boolean low = low(packed);
        List<FarmMove> all = known(kind, ticks(packed));
        float room = Math.max(1, ticks(packed) - SPARE - LEAD_IN);
        double likes = likes(own);
        long deck = own * 0x9E3779B97F4A7C15L ^ kind.ordinal() * 0xC2B2AE3D27D4EB4FL;

        List<FarmMove> work = pick(all, 'W', own, null);
        if (kind.steady()) return steady(kind, work, deck, count, ticks(packed));
        float shortest = Float.MAX_VALUE;
        for (FarmMove move : work) shortest = Math.min(shortest, move.ticks());
        List<FarmMove> begins = low ? List.of() : pick(all, 'B', own, null);
        float start = Float.MAX_VALUE;
        for (FarmMove move : begins) start = Math.min(start, move.ticks());
        float atMost = room * MOST - shortest - (begins.isEmpty() ? 0 : start);
        List<FarmMove> ends = pick(all, stays(packed) ? 'L' : 'E', own, null), moody = stays(packed) ? List.of() : pick(all, 'E', own, mood);
        FarmMove end = !moody.isEmpty() && mix(deck ^ 0xE3 ^ count * 977L) % 5 < 2 && moody.get(0).ticks() <= atMost
                ? moody.get(count % moody.size()) : dealt(ends, deck ^ 0xE, count, atMost, shortest);
        // a master's ending brings blows of its own: the swings before it may be left out
        boolean whole = end != null && end.master();
        FarmMove begin = dealt(begins, deck ^ 0xB, count, room * MOST - (whole ? 0 : shortest) - (end == null ? 0 : end.ticks()), 0);
        // begun anew for the little time that was left (a pause, a change of mood)
        float most = room * QUICKEST;
        if (end != null && end.ticks() + (begin == null ? 0 : begin.ticks()) + (whole ? 0 : shortest) > most) {
            end = soonest(ends);
            begin = soonest(begins);
            if (begin != null && begin.ticks() + end.ticks() > most) begin = null;
            work = List.of();
        }
        float fixed = (begin == null ? 0 : begin.ticks()) + (end == null ? 0 : end.ticks());

        FarmMove moment = moment(all, own, deck, count, mood);
        if (moment != null && fixed + moment.ticks() + 1.5 * shortest > room * MOST) moment = null;
        if (moment != null) fixed += moment.ticks();

        List<FarmMove> best = List.of();
        double bestOff = Double.MAX_VALUE;
        for (int tries = 0; tries < 16 && !work.isEmpty(); tries++) {
            List<FarmMove> mix = new ArrayList<>();
            float sum = fixed;
            for (int i = tries; i < tries + DEALT; i++) {
                FarmMove next = swing(work, deck, count * DEALT + i, mix.isEmpty() ? null : mix.get(mix.size() - 1));
                // stop where the end is nearest to his own pace: with this one or without it
                double before = Math.abs(Math.log(sum / room / likes)), after = Math.abs(Math.log((sum + next.ticks()) / room / likes));
                if (!mix.isEmpty() && after > before || mix.isEmpty() && end != null && after > before && (whole || after > 0.25)) break;
                mix.add(next);
                sum += next.ticks();
            }
            double off = Math.abs(Math.log(sum / room / likes));
            if (off < bestOff - 1e-6) {
                bestOff = off;
                best = mix;
            }
            if (off < 0.05) break;
        }
        List<FarmMove> order = new ArrayList<>();
        if (begin != null) order.add(begin);
        int middle = best.size() < 2 ? best.size() : 1 + (int) Math.floorMod(mix(deck ^ count * 31L), best.size() - 1);
        for (int i = 0; i < best.size(); i++) {
            if (moment != null && i == middle) order.add(moment);
            order.add(best.get(i));
        }
        if (moment != null && middle >= best.size()) order.add(moment);
        if (end != null) order.add(end);
        float sum = 0;
        for (FarmMove move : order) sum += move.ticks();
        float pace = Math.min(sum / room, QUICKEST), at = LEAD_IN;
        List<Step> steps = new ArrayList<>();
        for (FarmMove move : order) {
            Step step = new Step(move, at, pace);
            steps.add(step);
            at = step.end();
        }
        return new FarmShow(steps);
    }

    /** Composting: an item every {@link #ITEM_TICKS}, in when the server puts it in; the bucket and the bone meal: one move. */
    private static FarmShow steady(Kind kind, List<FarmMove> work, long deck, int count, int ticks) {
        List<Step> steps = new ArrayList<>();
        float at = LEAD_IN;
        FarmMove before = null;
        for (int i = 0; i < (kind == Kind.COMPOST ? Math.max(1, ticks / ITEM_TICKS) : 1); i++) {
            before = swing(work, deck, count * DEALT + i, before);
            Step step = new Step(before, at, 1f);
            steps.add(step);
            at = step.end();
        }
        return new FarmShow(steps);
    }

    /** What he may show in a job of that length. */
    private static List<FarmMove> known(Kind kind, int ticks) {
        List<FarmMove> all = MOVES.get(kind);
        return ticks <= MASTER_TICKS ? all : all.stream().filter(move -> !move.master()).toList();
    }

    /** The shortest of them, or null. */
    @javax.annotation.Nullable
    private static FarmMove soonest(List<FarmMove> moves) {
        FarmMove best = null;
        for (FarmMove move : moves) if (best == null || move.ticks() < best.ticks()) best = move;
        return best;
    }

    /** The pieces of that role in his size; {@code mood} null: those for any mood. */
    private static List<FarmMove> pick(List<FarmMove> all, char role, int own, Mood mood) {
        List<FarmMove> list = new ArrayList<>();
        boolean big = big(own), sizes = false;
        for (FarmMove move : all) sizes |= move.big();
        for (FarmMove move : all) if (move.role() == role && move.mood() == mood && (!sizes || move.big() == big)) list.add(move);
        return list;
    }

    /** The {@code index}-th of an endless row of shuffled rounds of those that fit the room; the shortest when none does.
     * A master's needs no {@code swing} beside it. */
    private static FarmMove dealt(List<FarmMove> moves, long deck, int index, float room, float swing) {
        if (moves.isEmpty()) return null;
        List<FarmMove> fitting = new ArrayList<>();
        FarmMove shortest = moves.get(0);
        for (FarmMove move : moves) {
            if (move.ticks() <= room + (move.master() ? swing : 0)) fitting.add(move);
            if (move.ticks() < shortest.ticks()) shortest = move;
        }
        return fitting.isEmpty() ? shortest : fitting.get(card(deck, index, fitting.size()));
    }

    /** Card {@code index} of the shuffled rounds of {@code size}; a round never opens with the card the last one closed with. */
    private static int card(long deck, int index, int size) {
        if (size == 1) return 0;
        int round = index / size;
        int[] now = shuffled(deck, round, size);
        if (round > 0 && now[0] == closing(deck, round - 1, size)) {
            int other = now[size - 1 - (size > 2 ? 1 : 0)], at = size - 1 - (size > 2 ? 1 : 0);
            now[at] = now[0];
            now[0] = other;
        }
        return now[index % size];
    }

    /** The last of a round; the swap in {@link #card} leaves it alone, but for rounds of two. */
    private static int closing(long deck, int round, int size) {
        return size > 2 ? shuffled(deck, round, size)[size - 1] : card(deck, round * size + 1, size);
    }

    private static int[] shuffled(long deck, int round, int size) {
        Random random = new Random(mix(deck + round * 0x9E3779B97F4A7C15L));
        int[] cards = new int[size];
        for (int i = 0; i < size; i++) {
            int j = random.nextInt(i + 1);
            cards[i] = cards[j];
            cards[j] = i;
        }
        return cards;
    }

    /** Swing {@code index} of his endless row: the move by shuffled rounds, its spot not the one he hit just now. */
    private static FarmMove swing(List<FarmMove> work, long deck, int index, FarmMove before) {
        List<String> groups = new ArrayList<>();
        for (FarmMove move : work) if (!groups.contains(move.group())) groups.add(move.group());
        String group = groups.get(card(deck ^ 0x5, index, groups.size()));
        if (before != null && group.equals(before.group()) && groups.size() > 1) {
            group = groups.get((groups.indexOf(group) + 1) % groups.size());
        }
        List<FarmMove> spots = new ArrayList<>();
        for (FarmMove move : work) if (move.group().equals(group)) spots.add(move);
        return spots.get((int) Math.floorMod(mix(deck ^ index * 7919L), spots.size()));
    }

    /** The little moment of this tile, for one in {@link #MOMENT_ONE_IN}; what the day brings goes first. */
    private static FarmMove moment(List<FarmMove> all, int own, long deck, int count, Mood mood) {
        int block = count / MOMENT_ONE_IN;
        if (count % MOMENT_ONE_IN != Math.floorMod(mix(deck ^ 0x33 ^ block * 131L), MOMENT_ONE_IN - 1)) return null;
        List<FarmMove> fitting = pick(all, 'M', own, mood);
        if (mood == Mood.NOON) for (FarmMove move : pick(all, 'M', own, null)) if (move.group().equals("brow")) fitting.add(move);
        if (!fitting.isEmpty() && mix(deck ^ 0x44 ^ block) % 3 != 0) return fitting.get(block % fitting.size());
        List<FarmMove> any = pick(all, 'M', own, null);
        return any.isEmpty() ? null : any.get(card(deck ^ 0x4, block, any.size()));
    }

    // ---- reading it

    public List<Step> steps() { return steps; }

    /** Everything seen and heard, in order. */
    public List<Moment> moments() { return moments; }

    public int hits() { return hits; }

    /** When the job itself is done: the soil turns, the melon breaks, the crop is out. */
    public float done() { return done; }

    public float end() { return steps.get(steps.size() - 1).end(); }

    /** Work ticks after the start that something at {@code at} counts on the server: one more than drawn, the screens run a tick behind. */
    public static int tick(float at) { return 1 + (int) Math.ceil(at - 1e-3); }

    /** The piece on now: the first while he eases in, the last once it is over. */
    public Step stepAt(float t) {
        Step now = steps.get(0);
        for (Step step : steps) if (step.start() <= t) now = step;
        return now;
    }
}
