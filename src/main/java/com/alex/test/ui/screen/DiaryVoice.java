package com.alex.test.ui.screen;

import com.alex.test.village.brain.WorkReason;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.world.item.Item;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * One villager's way of writing its diary (docs/features/village-life/2026-12-04-diary-polish.plan.md rounds 3-5,
 * 12-20). Every villager leans one way on work (hard worker / easygoing), on people (chatty / keeps to themselves) and
 * on pace (quick / steady), from its own personality numbers; children have their own voice. The words live in
 * {@link DiaryWords}, {@link DiaryMoreWords}, {@link DiaryNewsWords} and {@link DiaryDayWords}: one key a line, every
 * wording on its own line of the text.
 *
 * <p>Diary characters (2026-12-21-diary-characters.plan.md). Round 2: every line has its own deck of wordings, shuffled
 * once for this villager's life, and takes the next card each day, so a wording comes back only after the whole deck
 * ({@link #pick}); things said only now and then sit in a deck with blank cards ({@link #maybe}). Round 4: on top of its
 * leans a villager has one {@link DiaryCharacter} that sometimes writes the line its own way or adds a remark.
 *
 * <p>Round 19 (polish): now and then a short add-on from the day's real facts (the haul so far, the time, the count of
 * meals). Round 20: habits for life (a few pet phrases, greetings and sign-offs, how often it adds a word of its own).
 * Words only: it says what really happened.
 */
final class DiaryVoice {

    enum Lean { PLAIN, HARD, EASY, CHATTY, QUIET, QUICK, STEADY, CHILD }

    /** Round 15: how the day is going so far (set by the page as it reads the day). */
    enum Mood { GLUM, PLAIN, BRIGHT }

    /** What a short ending is about (round 15). */
    enum Topic { WORK, REST, FOOD, PEOPLE, NIGHT }

    /** A fact of the day that may follow a line: the name of its deck and its wordings. */
    private record Fact(String deck, String block) {}

    /** How far from the middle of its range a value must be to colour the words (0..1 of the half-range). */
    private static final float LEANS_AT = 0.2f;
    /** Where the second, third ... use of a line on one page goes on in its deck: the golden cut keeps them far apart. */
    private static final double NEXT_TURN = 0.382;
    /** The smallest deck for things said now and then, so that even a short list does not come back within a week. */
    private static final int SMALLEST_DECK = 8;

    /** How it writes at the line being written: a child writes as a child ({@link #as}), whoever it grew up to be. */
    private Lean work, people, main;
    /** Its second-strongest lean, mixed in now and then (round 15); PLAIN when it has none. */
    private Lean second;
    /** The job it had when the line was written. */
    private Profession job;
    /** Round 17: the same for this villager on every load. */
    private final long number;
    /** What kind of diary writer it is, for life; null for a child. */
    @Nullable private DiaryCharacter character;
    /** The same as a grown-up. */
    private final Lean grownWork, grownPeople, grownMain, grownSecond;
    private final DiaryCharacter grownCharacter;

    // Round 20: habits for life, from the lasting number.
    /** One in this many lines may get an ending of its own (terse 7, plain 5, wordy 3). */
    private final int endingEvery;
    /** Always adds the day's facts when it has one (it likes to count). */
    private final boolean counter;
    private final boolean greets;

    /** The shuffled decks by line and size; they never change, so they are kept. */
    private final Map<String, int[]> decks = new HashMap<>();

    // This page.
    private final Set<String> used = new HashSet<>();
    /** How often each line was already written on this page. */
    private final Map<String, Integer> turns = new HashMap<>();
    private long day;
    private int rhythm;
    private Mood mood = Mood.PLAIN;
    private boolean raining;
    private boolean workStarted;
    /** The page tells of work although it has no job: an old page, from when it had one the book does not know. */
    private boolean hadWork;
    /** A death, a kidnapping or a lost raid: no character words at all; a day without food: no jokes. */
    private boolean sadDay, hungryDay;
    /** From here on no jokes and nothing cheerful: somebody close is lost, or with the kidnappers ({@link #quiet(boolean)}). */
    private boolean quiet;
    /** It felt miserable today; {@code feel} = how it felt at bedtime (null while the day is still going). */
    private boolean misery;
    @Nullable private String feel;
    /** No bed of its own: nothing about its pillow, its door or its windows. */
    private boolean homeless;
    /** ... and it is the first day of that. */
    private boolean firstNight;
    private boolean praisedWork;
    /** The last time it lay down on this page was by day. */
    private boolean toBedByDay;

    // Round 19: the day's facts at the line being written (set by the page).
    private long ticks;
    private int meals;
    @Nullable private String haulName;
    private int haulCount;
    private boolean afterMeal;
    /** At this line it is in the middle of its work. */
    private boolean atWork;
    /** Raiders came, somebody is free again, it was knocked down: it goes to bed without a joke. */
    private boolean bigDay;

    DiaryVoice(float[] leanings, Profession job, int number) {
        this.number = number;
        long habits = mix(number * 0x632BE59BD9B4E019L + 17L);
        int wordiness = (int) Math.floorMod(habits, 3L);
        this.endingEvery = wordiness == 0 ? 7 : wordiness == 1 ? 5 : 3;
        this.counter = Math.floorMod(habits >>> 8, 4L) == 0;
        this.greets = Math.floorMod(habits >>> 16, 2L) == 0;
        float drive = (leanings[0] - 0.90f) / 0.10f;
        float social = (leanings[1] - 0.85f) / 0.15f;
        float pace = (leanings[2] - 1.00f) / 0.20f;
        Lean driveLean = Math.abs(drive) < LEANS_AT ? Lean.PLAIN : drive > 0 ? Lean.HARD : Lean.EASY;
        Lean paceLean = Math.abs(pace) < LEANS_AT ? Lean.PLAIN : pace > 0 ? Lean.QUICK : Lean.STEADY;
        grownWork = driveLean != Lean.PLAIN ? driveLean : paceLean;
        grownPeople = Math.abs(social) < LEANS_AT ? Lean.PLAIN : social > 0 ? Lean.CHATTY : Lean.QUIET;
        // Strongest and second-strongest of the three.
        float[] size = {Math.abs(drive), Math.abs(social), Math.abs(pace)};
        Lean[] leans = {driveLean, grownPeople, paceLean};
        int first = 0;
        for (int i = 1; i < 3; i++) if (size[i] > size[first]) first = i;
        int next = first == 0 ? 1 : 0;
        for (int i = 0; i < 3; i++) if (i != first && size[i] > size[next]) next = i;
        grownMain = size[first] < LEANS_AT ? Lean.PLAIN : leans[first];
        grownSecond = size[next] < LEANS_AT ? Lean.PLAIN : leans[next];
        grownCharacter = DiaryCharacter.of(mix(number * 0x2545F4914F6CDD1DL + 5L), false, grownPeople == Lean.QUIET, driveLean == Lean.EASY);
        as(job);
    }

    /** From here on it writes as somebody of this job: a page tells every line by the job of its moment (diary polish round 2). */
    void as(Profession job) {
        // In a new job the first work of the day is still to come.
        if (job != this.job) workStarted = hadWork = false;
        this.job = job;
        boolean child = job == Profession.CHILD;
        work = child ? Lean.CHILD : grownWork;
        people = child ? Lean.CHILD : grownPeople;
        main = child ? Lean.CHILD : grownMain;
        second = child ? Lean.PLAIN : grownSecond;
        character = child ? null : grownCharacter;
    }

    /** It did work in the time this page says it had no job: the words may speak of work then. */
    void hadWork() {
        hadWork = true;
    }

    Lean main() { return main; }

    /** What kind of diary writer it is; null for a child. */
    @Nullable
    DiaryCharacter character() { return character; }

    /** This day's turn out of {@code outOf} wordings that are picked elsewhere; the same on every load. */
    int turn(long extra, long outOf) {
        return (int) Math.floorMod(day + number + extra, outOf);
    }

    /** A new page: every wording may be used once again. */
    void newPage(long day) {
        used.clear();
        turns.clear();
        this.day = day;
        rhythm = 0;
        mood = Mood.PLAIN;
        raining = false;
        workStarted = false;
        hadWork = false;
        praisedWork = false;
        quiet = false;
        atWork = false;
        firstJob = false;
        costlyWin = false;
        bigDay = false;
        setDay(false, false, false, false, false, null);
        facts(0L, 0, null, 0, false);
    }

    /** Nothing makes a day bright on which somebody died, was taken, or the raiders won. */
    void setMood(Mood mood) {
        if (mood == Mood.BRIGHT && sadDay) return;
        // It went to bed content: a trouble on the way says so itself, the lines after it do not sigh.
        if (mood == Mood.GLUM && !sadDay && "GOOD".equals(feel)) mood = Mood.PLAIN;
        // The end of some trouble does not end this.
        this.mood = quiet ? Mood.GLUM : mood;
    }

    void atWork(boolean atWork) {
        this.atWork = atWork;
    }

    void bigDay(boolean bigDay) {
        this.bigDay = bigDay;
    }

    /**
     * Somebody close died or was carried off in the last days, or is with the kidnappers right now: everyday lines have
     * serious wordings of their own ({@link DiaryQuietWords}), the others leave out their cheerful ones (diary polish round 3).
     */
    void quiet(boolean quiet) {
        this.quiet = quiet;
        if (quiet) mood = Mood.GLUM;
    }

    boolean isQuiet() { return quiet; }

    void setRaining(boolean raining) {
        this.raining = raining;
    }

    /** From here on the page is written by somebody who has a bed. */
    void foundBed() {
        homeless = false;
    }

    /**
     * What the whole page holds, told before its first line: no jokes on a sad or hungry day (round 4). {@code firstNight}:
     * as far as its book knows it did not go without a bed the night before.
     */
    void setDay(boolean sad, boolean hungry, boolean homeless, boolean firstNight, boolean misery, @Nullable String feel) {
        sadDay = sad;
        toBedByDay = false;
        hungryDay = hungry;
        this.homeless = homeless;
        this.firstNight = firstNight;
        this.misery = misery;
        this.feel = feel;
    }

    /** Went to bed low or hungry. */
    private boolean low() {
        return isLow(feel);
    }

    static boolean isLow(@Nullable String feel) {
        return "LOW".equals(feel) || "HUNGRY".equals(feel);
    }

    /**
     * Round 19: what the page knows at the line about to be written: its time (ticks from the page's 6:00), meals so
     * far, the thing it brought to storage most of so far, and whether it ate just before.
     */
    void facts(long ticks, int meals, @Nullable String haulName, int haulCount, boolean afterMeal) {
        this.ticks = ticks;
        this.meals = meals;
        this.haulName = haulName;
        this.haulCount = haulCount;
        this.afterMeal = afterMeal;
    }

    // ---------------------------------------------------------------------
    // Picking words (diary characters round 2)
    // ---------------------------------------------------------------------

    static String[] lines(@Nullable String block) {
        return block == null || block.isBlank() ? new String[0] : block.split("\n");
    }

    /**
     * The options that hold none of these words (lower case): for a line that is written at an odd hour. The words are
     * English, so another language simply keeps all its options.
     */
    private static String[] without(String[] options, String... words) {
        List<String> kept = new ArrayList<>(options.length);
        for (String option : options) {
            String lower = option.toLowerCase(java.util.Locale.ROOT);
            boolean fits = true;
            for (String word : words) if (lower.contains(word)) fits = false;
            if (fits) kept.add(option);
        }
        return kept.toArray(new String[0]);
    }

    /** {@code said}, or null when it holds one of these words. */
    @Nullable
    private static String fits(@Nullable String said, String... words) {
        return said == null || without(new String[]{said}, words).length == 0 ? null : said;
    }

    private static long mix(long x) {
        x += 0x9E3779B97F4A7C15L;
        x = (x ^ (x >>> 30)) * 0xBF58476D1CE4E5B9L;
        x = (x ^ (x >>> 27)) * 0x94D049BB133111EBL;
        return x ^ (x >>> 31);
    }

    private long hash(long a, long b) {
        return mix(mix(mix(number) ^ a) ^ b);
    }

    /** A roll from 0 to {@code outOf - 1}, different for every call on a page but the same each time the page is read. */
    private int roll(int outOf) {
        return (int) Math.floorMod(hash(day * 7919L + rhythm++, 0x5DEECE66DL), (long) outOf);
    }

    /** The numbers 0 to {@code size - 1} in an order that is this villager's for this line, for life. */
    private int[] deck(String line, int size) {
        return decks.computeIfAbsent(line + "/" + size, key -> {
            int[] cards = new int[size];
            for (int i = 0; i < size; i++) cards[i] = i;
            for (int i = size - 1; i > 0; i--) {
                int j = (int) Math.floorMod(hash(key.hashCode(), i), (long) (i + 1));
                int card = cards[i];
                cards[i] = cards[j];
                cards[j] = card;
            }
            return cards;
        });
    }

    /** Where in a deck of {@code size} this line is now: one card further every day, a jump further every time on a page. */
    private int place(String line, int size) {
        int turn = turns.merge(line, 1, Integer::sum) - 1;
        return (int) Math.floorMod(day + Math.round(turn * size * NEXT_TURN), (long) size);
    }

    /** What stands on the inside of its cover: the same on every day of its life (honest diary round 5). */
    String motto() {
        DiaryWords.W words = DiaryCoverWords.motto();
        List<String> options = new ArrayList<>(List.of(lines(words.of(main))));
        // A child's book is a child's.
        if (main != Lean.CHILD) options.addAll(List.of(lines(words.plain())));
        if (options.isEmpty()) return "";
        long roll = hash(0x0C0FE12L, 1L);
        String mine = options.get((int) Math.floorMod(roll, (long) options.size()));
        if (fitsJob(mine)) return mine;
        // Only one about work it does not have makes room for another.
        List<String> others = options.stream().filter(this::fitsJob).toList();
        return others.isEmpty() ? mine : others.get((int) Math.floorMod(roll, (long) others.size()));
    }

    /** Today's wording of {@code line} out of all the lists, one already on this page only when there is no other. */
    private String pick(String line, String[]... lists) {
        Set<String> all = new LinkedHashSet<>();
        for (String[] list : lists) for (String option : list) if (!option.isBlank() && fitsJob(option)) all.add(option);
        // Every one of them speaks of work: then the line itself is about it.
        if (all.isEmpty()) for (String[] list : lists) for (String option : list) if (!option.isBlank()) all.add(option);
        int size = all.size();
        if (size == 0) return "";
        List<String> options = new ArrayList<>(all);
        int[] deck = deck(line, size);
        int place = place(line, size);
        String today = options.get(deck[place]);
        if (fitsQuiet(today) && fitsNow(today) && used.add(today)) return today;
        // Half the deck away, so it is neither yesterday's nor tomorrow's card.
        for (int i = 0; i < size; i++) {
            String other = options.get(deck[(place + size / 2 + i) % size]);
            if (fitsQuiet(other) && fitsNow(other) && used.add(other)) return other;
        }
        return today;
    }

    /** Words (lower case, English) the line being picked must not hold; unlike {@link #without} this leaves the deck its size. */
    private String[] avoid = {};

    private boolean fitsNow(String option) {
        return avoid.length == 0 || without(new String[]{option}, avoid).length > 0;
    }

    /** English, like all such words: another language keeps all its options. */
    private static final java.util.regex.Pattern CHEERFUL = java.util.regex.Pattern.compile("(?i)!|\\b(lovely|wonderful|perfect|bliss|delicious|delight\\w*"
            + "|yum\\w*|hooray|yay|ha|happy|happi\\w+|fun|funny|jok\\w+|laugh\\w*|giggl\\w*|grin\\w*|smil\\w*|humm?\\w*|sang|sing|singing|songs?|whistl\\w*"
            + "|treat\\w*|feast|enjoy\\w*|great|best|favourite|treasure|luck\\w*|proud|stories|of all things|hurrah|glorious|brilliant|cheerful|good mood)\\b");

    /** Jokes in plain clothes, among the lines that have no words of their own for such a day (diary polish, after the review). */
    private static final java.util.regex.Pattern JOKES = java.util.regex.Pattern.compile("(?i)\\b(opinions?|pleased|surpris\\w+|admire|yawn\\w*|slippers|furniture"
            + "|cow on my|my shadow|cheer me|combed|my stomach (and i|got)|were a soup|a prize|break a sweat|half asleep|who knew|nod to myself|tools won't mind|chests felt"
            + "|look at that|in that order|feet (agree|knew|know)|my toes|hard feelings|talk with myself|come to me|terms with my|breaks seriously|also a move|i followed"
            + "|something clever|on my face|ears went red|a story\\.|write down|butter on|loaves instead|loudly|don't agree|not even hurry|best price|counted the goods"
            + "|out of rock|good team|empty sky|break from each other|small idea|counted noses|would have moved|breathed in|elbows?|made of clouds|a coat|a blanket"
            + "|do all the voices|made up half|nearly put myself|in my socks|made of stone|a good face|a good time|a nice evening|trod on|spun round|every evening better"
            + "|their mistake|the wrong village|nobody fell asleep|haircut|a good chin|like the mayor|eyebrows|brave target|talk to the arrows|nap all day|no more sleep for them"
            + "|have a job|sitting on them|good morning, big)");

    /** On a quiet day nothing cheerful, as far as the words show it. */
    private boolean fitsQuiet(String option) {
        return !quiet || !CHEERFUL.matcher(option).find() && !JOKES.matcher(option).find();
    }

    /** The words made for a quiet day: said as they are. */
    private String quietly(String line, DiaryWords.W words, String... not) {
        boolean before = quiet;
        quiet = false;
        String said = v("quiet." + line, main, words, not);
        quiet = before;
        return said;
    }

    /**
     * Something said only now and then: about one time in {@code oneIn} one of the options, else null. The deck holds
     * blank cards for the other times, so an option also stays away until the whole deck has gone round.
     */
    @Nullable
    private String maybe(String line, int oneIn, String[] options) {
        if (options.length == 0) return null;
        int size = oneIn <= 1 ? options.length : Math.max(options.length * oneIn, SMALLEST_DECK);
        int card = deck(line, size)[place(line, size)];
        return card < options.length && fitsJob(options[card]) && fitsQuiet(options[card]) && used.add(options[card]) ? options[card] : null;
    }

    /** A few of the block's options that stay this villager's for life (round 20). */
    private String[] few(String line, String block, int count) {
        String[] options = lines(block);
        int[] deck = deck("few." + line, options.length);
        String[] mine = new String[Math.min(count, options.length)];
        for (int i = 0; i < mine.length; i++) mine[i] = options[deck[i]];
        return mine;
    }

    /** The lean's own wordings and the plain ones, in one deck. */
    private String v(String line, Lean lean, DiaryWords.W words) {
        return capitals(pick(line, lines(words.of(lean)), lines(words.plain())));
    }

    private String one(String line, String block) {
        return capitals(pick(line, lines(block)));
    }

    /**
     * The same without the wordings that hold one of these words ({@link #without}). All of them, when none is left: they
     * may all hold a name with such a word in it.
     */
    private String v(String line, Lean lean, DiaryWords.W words, String[] not) {
        String[] own = without(lines(words.of(lean)), not), plain = without(lines(words.plain()), not);
        return own.length + plain.length == 0 ? v(line, lean, words) : capitals(pick(line, own, plain));
    }

    private String one(String line, String block, String[] not) {
        String[] left = without(lines(block), not);
        return left.length == 0 ? one(line, block) : capitals(pick(line, left));
    }

    /** English, like all such words: another language keeps all its options. */
    private static final java.util.regex.Pattern WORK_WORDS =
            java.util.regex.Pattern.compile("(?i)\\b(work|working|worked|worker|workday|jobs?|tools?)\\b");

    /** Whether somebody without a job, or a child, can write this: nothing about work it does not have. */
    private boolean fitsJob(String option) {
        boolean works = job != Profession.CHILD && (job != Profession.NONE || hadWork);
        return works || !WORK_WORDS.matcher(option).find();
    }

    private static final String[] NOTHING = {}, BED_WORDS = {"bed", "blanket", "pillow"},
            ONCE_MORE = {"still", "again", "another", "one more", "by now"},
            // An evening out of somebody who may have no home.
            HOME_WORDS = {"home", "my own walls", "my own chair"},
            // Who works at night goes to bed in the morning.
            NIGHT_WORDS = {"night", "morning", "moon", "stars", "evening"},
            HOUSE_WORDS = {"bed", "blanket", "pillow", "my house", "the house", "my door", "the door", "the floor"};

    private static final String[] OWN_ROOF_WORDS = {"home", "bed", "my own four walls"};

    /** What a villager without a bed does not write about. */
    private String[] noBed() {
        return homeless ? BED_WORDS : NOTHING;
    }

    private String[] noHome() {
        return homeless ? HOME_WORDS : NOTHING;
    }

    /** {@code not}, and no words about the night for one that went to bed by day. */
    private String[] atBedtime(String... not) {
        if (!toBedByDay) return not;
        String[] both = java.util.Arrays.copyOf(not, not.length + NIGHT_WORDS.length);
        System.arraycopy(NIGHT_WORDS, 0, both, not.length, NIGHT_WORDS.length);
        return both;
    }

    /** The lean for a line that has words for this one; plain if not. */
    private static Lean either(Lean first, Lean second) {
        return first != Lean.PLAIN ? first : second;
    }

    /**
     * Every sentence starts with a capital, also one that starts with a food or a place ("cookie. Quick."); after "..."
     * the sentence goes on, so nothing changes there (diary characters round 1).
     */
    static String capitals(String text) {
        StringBuilder out = new StringBuilder(text);
        for (int i = 0; i < out.length(); i++) {
            boolean starts = i == 0 || i >= 2 && out.charAt(i - 1) == ' ' && ".!?".indexOf(out.charAt(i - 2)) >= 0
                    && !(i >= 3 && out.charAt(i - 2) == '.' && out.charAt(i - 3) == '.');
            if (starts) out.setCharAt(i, Character.toUpperCase(out.charAt(i)));
        }
        return out.toString();
    }

    // ---------------------------------------------------------------------
    // Its character (diary characters round 4)
    // ---------------------------------------------------------------------

    /** Whether its character has a word to say at all on this page and in this mood. */
    private boolean inCharacter() {
        if (character == null || sadDay || quiet) return false;
        return !(hungryDay && character == DiaryCharacter.JOKER);
    }

    /** These two have the most to say when things go badly; the others go quiet. */
    private boolean gloomy() {
        return character == DiaryCharacter.WORRIER || character == DiaryCharacter.GRUMBLER;
    }

    /** Now and then a whole line in its character instead of the usual words; else null. */
    @Nullable
    private String own(DiaryCharacterWords.Own kind, int oneIn) {
        if (!inCharacter() || mood == Mood.GLUM && !gloomy()) return null;
        if (homeless && kind == DiaryCharacterWords.Own.SLEEP) return null;
        String[] not = homeless ? HOUSE_WORDS : NOTHING;
        // Drawn from all of them: a smaller deck on the first night without a bed would begin anew and say yesterday's again.
        String line = fits(maybe("own." + kind, oneIn, lines(DiaryCharacterWords.own(character, kind))),
                kind == DiaryCharacterWords.Own.THOUGHT ? atBedtime(not) : not);
        return line == null ? null : capitals(line);
    }

    /** Now and then a remark in its character after a line about {@code kind}; else null. */
    @Nullable
    private String remark(DiaryCharacterWords.Say kind) {
        if (!inCharacter() || homeless && kind == DiaryCharacterWords.Say.HOME) return null;
        if (hungryDay && character == DiaryCharacter.FOODIE && kind == DiaryCharacterWords.Say.FOOD) return null;
        if (kind == DiaryCharacterWords.Say.DONE) {
            if (praisedWork) return null;
            praisedWork = true;
        }
        int oneIn = switch (kind) {
            case MERCHANT, BUILDING, NEWCOMER, DONE -> 2;
            case WEATHER -> character == DiaryCharacter.NATURE ? 1 : 2;
            case REST -> character == DiaryCharacter.NATURE ? 2 : 3;
            case PEOPLE -> character == DiaryCharacter.GOSSIP ? 2 : 3;
            case HOME -> 2;
            default -> 3;
        };
        if (mood == Mood.GLUM && !gloomy()) oneIn *= 2;
        String said = maybe("say." + kind, oneIn, lines(DiaryCharacterWords.say(character, kind)));
        return said == null ? null : capitals(said);
    }

    private String remarked(String line, DiaryCharacterWords.Say kind) {
        String remark = remark(kind);
        return remark == null || echoes(line, remark) ? line : line + " " + remark;
    }

    /** Words that may stand in two sentences side by side without anybody noticing. */
    private static final Set<String> SMALL_WORDS = Set.of("that", "this", "with", "have", "just", "what", "when", "them", "they", "then", "than", "were", "will",
            "would", "from", "some", "there", "their", "about", "could", "more", "into", "your", "it's", "that's", "didn't", "don't", "today");

    /** "Off to bed. So much to tell." needs no second "So much to tell!", and "a good day" no "a good one": no word of any weight twice. */
    private static boolean echoes(String line, String more) {
        if (line.contains(more)) return true;
        Set<String> said = new HashSet<>(List.of(WORD_ENDS.split(line.toLowerCase(Locale.ROOT))));
        for (String word : WORD_ENDS.split(more.toLowerCase(Locale.ROOT))) {
            if (word.length() >= 4 && !SMALL_WORDS.contains(word) && said.contains(word)) return true;
        }
        return false;
    }

    private static final String[] ON_WITH_WORK = {"back to work", "work's waiting", "things to do", "back to it", "on i go"};

    private static final java.util.regex.Pattern WORD_ENDS = java.util.regex.Pattern.compile("[^\\p{L}\\p{N}']+");

    /**
     * At most one add-on after a line: a remark in its character; else a fact of the day (always for a villager that
     * likes to count, else half the time); else now and then a pet phrase; else an ending in its style or mood
     * ({@code topic} null: no ending).
     */
    private String addOn(String line, @Nullable Topic topic, @Nullable DiaryCharacterWords.Say kind, @Nullable Fact fact) {
        String remark = kind == null ? null : remark(kind);
        if (remark != null && !echoes(line, remark)) return line + " " + remark;
        if (fact != null) {
            String said = maybe(fact.deck(), counter ? 1 : 2, lines(fact.block()));
            if (said != null && !echoes(line, said)) return line + " " + capitals(said);
        }
        if (mood != Mood.GLUM) {
            String pet = maybe("pet", 20, few("pet", DiaryMoreWords.pet(), 2));
            if (pet != null && !echoes(line, pet)) return line + " " + pet;
        }
        if (topic == null) return line;
        Lean lean = second != Lean.PLAIN && roll(4) == 0 ? second : main;
        String block = mood == Mood.GLUM ? DiaryMoreWords.glumEnd(topic) : mood == Mood.BRIGHT ? DiaryMoreWords.brightEnd(topic)
                : DiaryMoreWords.leanEnd(lean, topic);
        String end = maybe("end." + topic + "." + (mood == Mood.PLAIN ? lean : mood), endingEvery, lines(block));
        // "Then back to work" in the middle of its work, not at the tavern; "now, back to it" not after supper.
        if (end != null && (topic == Topic.PEOPLE && !atWork || topic == Topic.FOOD && ticks > 11_000L)) end = fits(end, ON_WITH_WORK);
        // "Bed. Out like a light." needs no second "Out like a light."
        return end == null || echoes(line, end) ? line : line + " " + end;
    }

    // ---------------------------------------------------------------------
    // The day in its own words
    // ---------------------------------------------------------------------

    /** A timeline line ({@code DO kind [detail]}). */
    String life(String kind, String detail) {
        return switch (kind) {
            case "WAKE" -> wake(detail);
            case "SLEEP" -> sleep();
            case "SLEEP_AGAIN" -> quiet ? quietly("sleep_again", DiaryQuietWords.sleepAgain())
                    : capitals(pick("sleep_again", homeless ? without(lines(DiaryWords.sleepAgain()), "bed")
                    : lines(DiaryWords.sleepAgain())));
            case "HOME" -> addOn(mood == Mood.GLUM ? one("home.glum", DiaryWords.homeGlum()) : v("home", either(work, people), DiaryWords.home()),
                    null, DiaryCharacterWords.Say.HOME,
                    ticks > 13_000L ? new Fact("fact.home_late", DiaryMoreWords.factHomeLate()) : null);
            case "WORK" -> workLine();
            case "DRILL" -> v("drill", either(work, people), DiaryDayWords.drill());
            case "RANGE" -> v("range", either(work, people), DiaryDayWords.range());
            case "STUDY" -> v("study", either(work, people), DiaryDayWords.study());
            case "SPELLS" -> v("spells", either(work, people), DiaryDayWords.spells());
            case "EAT" -> addOn(v("eat", main, DiaryWords.eat()), Topic.FOOD, null, mealFact());
            case "FREE" -> {
                if (quiet) yield quietly("free", DiaryQuietWords.free());
                String own = own(DiaryCharacterWords.Own.FREE, character == DiaryCharacter.NATURE ? 2 : 3);
                yield own != null ? own : addOn(v("free", main, DiaryWords.free()), Topic.REST, DiaryCharacterWords.Say.REST, null);
            }
            // Went looking for company: nothing after it that says it found some.
            case "TALK" -> v("talk_look", people, DiaryWords.lookedForCompany());
            // A finished chat with somebody whose name is not known.
            case "TALKED" -> addOn(v("talk", people, DiaryWords.talk()), Topic.PEOPLE, DiaryCharacterWords.Say.PEOPLE, null);
            case "EVENING_HOME" -> v("evening.home", people, DiaryWords.eveningHome());
            case "EVENING_TAVERN" -> v("evening.tavern", people, DiaryWords.eveningTavern());
            case "EVENING_VISIT" -> v("evening.visit", people, DiaryWords.eveningVisit());
            case "CAMPFIRE" -> addOn(v("campfire", main, DiaryWords.campfire()), Topic.REST, DiaryCharacterWords.Say.REST, null);
            case "DANCE" -> v("dance", people, DiaryWords.dance());
            case "CHEERS" -> v("cheers", people, DiaryWords.cheers());
            case "WRESTLE" -> wrestle(detail.equals("WON"), "?");
            case "DICE" -> dice(detail.equals("WON"), "?");
            case "TOAST" -> v("toast", people, DiaryWords.toast());
            case "LIBRARY" -> addOn(v("library", main, DiaryWords.library()), Topic.REST, null, null);
            case "SHELTER" -> v("shelter", main, DiaryWords.shelter());
            case "SICK_BED" -> v("sick_bed", main, DiaryWords.sickBed());
            case "FLEE" -> v("flee", main, DiaryWords.flee());
            default -> kind.toLowerCase(java.util.Locale.ROOT);
        };
    }

    /** R7: an arm wrestle at the tavern, won or lost, against {@code name}. */
    String wrestle(boolean won, String name) {
        return (won ? v("wrestle.won", people, DiaryWords.wrestleWon()) : v("wrestle.lost", people, DiaryWords.wrestleLost()))
                .replace("%s", name);
    }

    /** R8: a dice game at the tavern, won or lost, against {@code name}. */
    String dice(boolean won, String name) {
        return (won ? v("dice.won", people, DiaryWords.diceWon()) : v("dice.lost", people, DiaryWords.diceLost()))
                .replace("%s", name);
    }

    /**
     * Waking; {@code night} = how it slept ({@code DiaryBook.night}): in bed, outside, a broken night or none at all.
     * Slept in or up very early (round 19); one of its morning greetings (round 20).
     */
    private String wake(String night) {
        boolean outside = night.equals("OUTSIDE");
        // From 10:00 on: who works at night sleeps by day, so no words about the night or the morning.
        if (ticks > 4_000L) {
            if (night.equals("BROKEN") || night.equals("NONE")) return one("wake_short", DiaryWords.wakeShort());
            if (quiet) return quietly("wake", DiaryQuietWords.wake());
            return outside ? one("wake_later_out", DiaryWords.wakeLaterOutside()) : one("wake_later", DiaryWords.wakeLater());
        }
        if (night.equals("BROKEN")) return v("wake_broken", main, DiaryWords.wakeBroken());
        if (night.equals("NONE")) return v("wake_none", main, DiaryWords.wakeNone());
        if (quiet) return quietly("wake", DiaryQuietWords.wake());
        Fact fact = ticks < -1_000L ? new Fact("fact.up_early", DiaryMoreWords.factUpEarly())
                : ticks > 1_000L ? new Fact("fact.slept_in", DiaryMoreWords.factSleptIn()) : null;
        if (!outside && fact == null) {
            String own = own(DiaryCharacterWords.Own.WAKE, 3);
            if (own != null) return own;
        }
        // Slept in: nothing about an early start. Up in the dark: nothing about the sun. Neither is its usual hour.
        String[] odd = fact == null ? new String[0]
                : ticks > 0L ? new String[]{"early", "first thing", "before any", "nobody about", "asleep", "usual", "as always", "rooster", "birds", "the sun", "the light",
                        "one jump", "in one go", "in a flash", "no lying", "lie around", "before i was ready", "went by fast", "dressed. out"}
                : new String[]{"usual", "as always", "rooster", "birds", "the sun", "the light"};
        DiaryWords.W words = outside ? DiaryWords.wakeOutside() : DiaryWords.wake();
        String line = capitals(pick(outside ? "wake_out" : "wake", without(lines(words.of(main)), odd), without(lines(words.plain()), odd)));
        if (fact != null) {
            String said = maybe(fact.deck(), 1, without(lines(fact.block()), outside ? BED_WORDS : NOTHING));
            if (said != null) line = line + " " + said;
        }
        if (greets && !outside && mood != Mood.GLUM) {
            String hello = maybe("hello", 3, few("hello", DiaryMoreWords.hello(), 5));
            if (hello != null && !echoes(line, hello)) line = hello + " " + line;
        }
        return line;
    }

    private String sleep() {
        boolean byDay = ticks < 12_000L || ticks >= 24_000L;
        toBedByDay = byDay;
        // Whether it finds a bed after all, the waking line knows.
        if (homeless) {
            String[] options = lines(DiaryWords.sleepNoBed());
            return capitals(pick("sleep.no_bed", byDay ? without(options, "day", "night", "stars") : options));
        }
        if (byDay) return one("sleep_day", DiaryWords.sleepByDay());
        // Going to bed it is as glad or as glum as the day left it, not as one thing in the middle of it did.
        Mood before = mood;
        if (sadDay) mood = Mood.GLUM;
        else if (feel != null) mood = low() ? Mood.GLUM : mood == Mood.BRIGHT && feel.equals("GOOD") ? Mood.BRIGHT : Mood.PLAIN;
        String line = bedtimeLine();
        mood = before;
        return line;
    }

    /** Bedtime jokes among the plain lines: not after a raid, a rescue or in the sick bed. */
    private static final String[] BED_JOKES = {"good part", "yawn ahead", "where they fell", "an agreement"};

    private String bedtimeLine() {
        boolean late = ticks > 16_500L;
        String own = late || bigDay ? null : own(DiaryCharacterWords.Own.SLEEP, 3);
        if (own != null) return own;
        DiaryWords.W words = DiaryWords.sleep();
        if (bigDay) return mood == Mood.GLUM ? one("sleep.glum", DiaryWords.sleepGlum()) : one("sleep.big", words.plain(), BED_JOKES);
        String[] odd = late ? new String[]{"usual", "proper hour", "early"} : new String[0];
        String line = switch (mood) {
            case GLUM -> one("sleep.glum", DiaryWords.sleepGlum());
            case BRIGHT -> one("sleep.bright", DiaryWords.sleepBright());
            case PLAIN -> capitals(pick("sleep", without(lines(words.of(main)), odd), without(lines(words.plain()), odd)));
        };
        // Nearly morning is no longer "far too late".
        return addOn(line, Topic.NIGHT, null, late && ticks < 22_000L ? new Fact("fact.late_night", DiaryMoreWords.factLateNight()) : null);
    }

    /** Round 19: what the day so far says about work: the haul, just after a meal, late in the day. */
    @Nullable
    private Fact workFact() {
        if (haulName != null && haulCount >= 8) return new Fact("fact.haul", DiaryMoreWords.factHaul(haulCount, haulName));
        if (afterMeal) return new Fact("fact.after_meal", DiaryMoreWords.factAfterMeal());
        if (ticks > 10_000L && ticks < 12_000L) return new Fact("fact.late_work", DiaryMoreWords.factLateWork());
        return null;
    }

    /** Round 19: a meal's count, or a first meal late in the day. */
    @Nullable
    private Fact mealFact() {
        // The page counts this meal after the line is written: this one is meals + 1.
        int meal = meals + 1;
        if (meal >= 3) return new Fact("fact.meal_count", DiaryMoreWords.factMealCount(meal));
        if (meal == 1 && ticks > 7_000L && ticks < 12_000L) return new Fact("fact.late_lunch", DiaryMoreWords.factLateLunch());
        return null;
    }

    /** Work: the job's own words first, then going back to it (character, rain, mood, lean). */
    private String workLine() {
        // Who has no work writes this about looking for some.
        if (quiet && job != Profession.NONE) {
            workStarted = true;
            return quietly(job.isDefender() ? "watch" : "work", DiaryQuietWords.work(job.isDefender()));
        }
        String[] first = lines(DiaryWords.jobFirst(job));
        String line;
        if (!workStarted && first.length > 0) {
            line = capitals(pick("job", first));
        } else {
            String own = own(DiaryCharacterWords.Own.WORK, 3);
            if (own != null) return own;
            line = capitals(backToWork());
        }
        workStarted = true;
        return addOn(line, Topic.WORK, DiaryCharacterWords.Say.WORK, workFact());
    }

    /** The first time after rain began or its mood turned, the words show it; after that the usual ones. */
    private String backToWork() {
        String mooded = raining ? "work.rain" : mood == Mood.GLUM ? "work.glum" : mood == Mood.BRIGHT ? "work.bright" : null;
        if (mooded != null && !turns.containsKey(mooded)) {
            return pick(mooded, lines(raining ? DiaryWords.workRain() : mood == Mood.GLUM ? DiaryWords.workGlum() : DiaryWords.workBright()));
        }
        Lean lean = work != Lean.PLAIN ? work : people;
        return pick("work", lines(DiaryWords.jobBack(job)), lines(DiaryWords.work().of(lean)), lines(DiaryWords.work().plain()));
    }

    // ---------------------------------------------------------------------
    // Meals
    // ---------------------------------------------------------------------

    /**
     * A meal whose food is known; {@code felt} = how it tasted follows, so no ending that may say something else;
     * {@code badly} = and that is nothing good, so no praise either.
     */
    String ate(String food, boolean felt, boolean badly) {
        if (quiet) return quietly("ate", DiaryQuietWords.ate(food));
        String[] praise = badly ? new String[]{"hit the spot", "treated", "enjoyed", "lovely", "savoured", "good", "yum", "happy"} : new String[0];
        DiaryWords.W words = DiaryWords.ate(food);
        String line = capitals(pick("ate", without(lines(words.of(main)), praise), without(lines(words.plain()), praise)));
        return addOn(line, felt || badly ? null : Topic.FOOD, badly ? null : DiaryCharacterWords.Say.FOOD, mealFact());
    }

    /**
     * Round 11: one meal of several foods eaten close together; {@code firstCount} = helpings when only one food;
     * {@code badly} = how it tasted follows and is nothing good, so no praise.
     */
    String meal(List<String> foods, int firstCount, boolean badly) {
        if (quiet) return quietly("ate", DiaryQuietWords.ate(DiaryNames.list(foods)));
        String[] praise = badly ? new String[]{"good", "yum", "no regrets", "why not", "feast"} : NOTHING;
        if (foods.size() == 1) {
            if (firstCount >= 3) return one("meal.many", DiaryWords.mealMany(foods.get(0), firstCount), praise);
            return v("meal.twice", main, DiaryWords.mealTwice(foods.get(0)), praise);
        }
        if (foods.size() == 2) return v("meal.two", main, DiaryWords.mealTwo(foods.get(0), foods.get(1)), praise);
        return one("meal.more", DiaryWords.mealMore(foods.get(0), foods.get(1)), praise);
    }

    /**
     * Diary characters round 5: every meal of the day in one line ("Ate four times: cookies, carrots and bread.").
     * {@code feeling} (its favourite, or something spoiled) follows it, else maybe a remark in its character;
     * {@code badly} = that feeling is nothing good, so no praise before it.
     */
    String mealsOfDay(int sittings, List<String> foods, String feeling, boolean badly) {
        String times = DiaryNames.times(sittings);
        if (quiet) return quietly("meal_day", DiaryQuietWords.mealDay(times, DiaryNames.list(foods))) + (feeling.isEmpty() ? "" : " " + feeling);
        String[] praise = badly ? new String[]{"proper meals", "best", "don't mind", "why look", "stay the same", "want more", "happy", "fine by me", "i like", "no fuss"} : new String[0];
        DiaryWords.W words = foods.size() == 1 ? DiaryDayWords.mealDaySame(times, foods.get(0)) : DiaryDayWords.mealDay(times, DiaryNames.list(foods));
        String line = capitals(pick(foods.size() == 1 ? "meal.day_same" : "meal.day",
                without(lines(words.of(main)), praise), without(lines(words.plain()), praise)));
        return feeling.isEmpty() ? remarked(line, DiaryCharacterWords.Say.FOOD) : line + " " + feeling;
    }

    String mealFavourite(String food) {
        return one("meal.day_favourite", DiaryDayWords.mealFavourite(food));
    }

    /** The same when it ate nothing else that day. */
    String mealFavouriteOnly() {
        return one("meal.day_favourite_only", DiaryDayWords.mealFavouriteOnly());
    }

    /** After the same food again: the favourite it would love to have. */
    String wish(String food) {
        return one("meal.wish", DiaryDayWords.mealWish(food));
    }

    /** One of the day's foods it has had too often lately. */
    String mealBoring(String food) {
        return one("meal.day_boring", job == Profession.CHILD ? DiaryDayWords.mealBoringChild(food) : DiaryDayWords.mealBoring(food));
    }

    String mealSpoiled(String food) {
        return one("meal.day_spoiled", DiaryDayWords.mealSpoiled(food));
    }

    /** Round 12: the same trouble came back a third time on one page; {@code allDay} = half a workday apart or more. */
    String keptTrying(boolean allDay) {
        return allDay ? v("kept_trying_day", main, DiaryWords.keptTryingAllDay()) : v("kept_trying", main, DiaryWords.keptTrying());
    }

    /**
     * The end of a trouble's entry once it was over ({@code SORTED reason}); {@code part} = the part of the day it was over
     * in, or -1 for the same one it began in. It says no more than what showed it: seen working again, has eaten, feels
     * better, lies in a bed.
     */
    String sorted(WorkReason reason, int part) {
        String when = DiaryMoreWords.sortedWhen(part);
        return switch (reason) {
            case NO_BED -> v("sorted.bed", main, DiaryMoreWords.sortedBed());
            case STARVING, NO_FOOD, FOOD_UNREACHABLE -> v("sorted.food", main, DiaryMoreWords.sortedFood(when));
            case UNHAPPY -> v("sorted.low", main, DiaryMoreWords.sortedLow(when));
            default -> noSchool(reason, job) ? one("sorted.school", DiaryMoreWords.sortedSchool(when))
                    // The rest of its work went on all the while: no rest, and nothing to come back to.
                    : DiaryTroubleWords.isSideTool(reason, job) ? one("sorted.tool_side", DiaryTroubleWords.sortedSideTool(when))
                    : v("sorted.work", work != Lean.PLAIN ? work : people, DiaryMoreWords.sortedWork(when));
        };
    }

    // ---------------------------------------------------------------------
    // People, and the evening
    // ---------------------------------------------------------------------

    /** A chat with one villager: {@code flag} NEW (first time ever), SECOND, FRIEND (one it talks with most), or "-". */
    String talked(String name, String flag) {
        if (flag.equals("NEW")) return met(List.of(name));
        if (quiet) return named(flag.equals("FRIEND") ? quietly("friend", DiaryQuietWords.friend(name)) : quietly("talked", DiaryQuietWords.talked(name)), name);
        if (flag.equals("SECOND")) return named(chat(v("second", people, DiaryWeekWords.second(name))), name);
        return named(chat(flag.equals("FRIEND") ? v("friend", people, DiaryWords.friend(name)) : v("talked", either(people, work), DiaryWords.talked(name))), name);
    }

    private String chat(String line) {
        return addOn(line, Topic.PEOPLE, DiaryCharacterWords.Say.PEOPLE, null);
    }

    /** Round 13: villagers met for the first time in one part of the day, as one entry. */
    String met(List<String> names) {
        if (names.size() == 1) {
            return named(quiet ? quietly("met", DiaryQuietWords.met(names.get(0))) : chat(v("met", people, DiaryWords.met(names.get(0)))), names.get(0));
        }
        if (names.size() == 2) return named(v("met2", people, DiaryWords.met2(names.get(0), names.get(1))), names.get(0), names.get(1));
        return named(v("met3", people, DiaryWords.met3(names.get(0), names.get(1))), names.get(0), names.get(1));
    }

    /** Round 13: chats with several villagers in one part of the day, as one entry. */
    String chatted(List<String> names) {
        if (names.size() == 1) return talked(names.get(0), "-");
        if (names.size() == 2) return named(chat(v("chat2", people, DiaryWords.chat2(names.get(0), names.get(1)))), names.get(0), names.get(1));
        return named(chat(v("chat3", people, DiaryWords.chat3(names.get(0), names.get(1)))), names.get(0), names.get(1));
    }

    /** The book it read at the library ({@code READ kind}); null for a kind that has no words. */
    @Nullable
    String read(String kind) {
        DiaryWords.W words = DiaryDayWords.read(kind);
        return words == null ? null : v("read." + kind, people, words);
    }

    /** The evening it had planned, but it never got there ({@code NOT_THERE plan [instead]}), and where it ended up. */
    String choseMissed(String plan, @Nullable String instead) {
        String missed = switch (plan) {
            case "BARD" -> one("chose.missed_playing", DiaryWords.choseMissedPlaying());
            case "VISIT" -> one("chose.missed_visit", DiaryWords.choseMissedVisit());
            default -> one("chose.missed", DiaryWords.choseMissed(planWords(plan)));
        };
        return instead == null ? missed : missed + " " + one("chose.instead", DiaryWords.choseInstead(planWords(instead)));
    }

    /** Tonight's choice while it is not there yet: only what it means to do, and why ({@link DiaryEvening}). */
    String going(String plan, String reason, String wanted) {
        if (homeless && (plan.equals("HOME") || reason.equals("CHILD"))) return one("going.no_home", DiaryWords.goingNoHome());
        return switch (reason) {
            case "COULD_NOT_REACH" -> one("going.unreachable", DiaryWords.goingUnreachable(planWords(plan)));
            case "FULL" -> one("going.full", DiaryWords.goingFull(placeWords(wanted), planWords(plan)));
            case "TAVERN_NIGHT" -> one("going.tavern_night", DiaryWords.goingTavernNight());
            default -> switch (plan) {
                case "TAVERN" -> v("going.tavern", people, DiaryWords.goingTavern(), noHome());
                case "LIBRARY" -> v("going.library", people, DiaryWords.goingLibrary(), noHome());
                case "VISIT" -> v("going.visit", people, DiaryWords.goingVisit(), noHome());
                case "BARD" -> one("going.playing", DiaryWords.goingPlaying());
                default -> v("going.home", people, DiaryWords.goingHome());
            };
        };
    }

    /** Tonight's choice ({@code CHOSE plan reason wanted}), with the reason the brain really used. */
    String chose(String plan, String reason, String wanted) {
        // It found no bed today: no evening at a home it may not have.
        if (homeless && (plan.equals("HOME") || reason.equals("CHILD"))) return one("chose.no_home", DiaryWords.choseNoHome());
        if (quiet) {
            String said = switch (reason) {
                // What it wanted and did not get, and the Bard's own evening, have plain words already.
                case "PLAYING", "COULD_NOT_REACH", "FULL" -> null;
                case "EARLY" -> quietly("early", DiaryQuietWords.early(), homeless ? new String[]{"bed", "home"} : NOTHING);
                default -> plan.equals("BARD") ? null : quietly("evening." + plan, DiaryQuietWords.evening(plan));
            };
            if (said != null) return said;
        }
        return switch (reason) {
            case "PLAYING" -> one("chose.playing", DiaryWords.chosePlaying());
            case "CHILD" -> one("chose.child", DiaryWords.choseChild());
            case "EARLY" -> v("chose.early", work, DiaryWords.choseEarly(), homeless ? new String[]{"bed", "home"} : NOTHING);
            case "COULD_NOT_REACH" -> one("chose.unreachable", DiaryWords.choseUnreachable(planWords(plan)));
            case "FULL" -> plan.equals("HOME") ? one("chose.full_home", DiaryWords.choseFullHome(placeWords(wanted)))
                    : one("chose.full", DiaryWords.choseFull(placeWords(wanted), planWords(plan)));
            case "HOMEBODY" -> remarked(v("chose.homebody", people, DiaryWords.choseHomebody()), DiaryCharacterWords.Say.HOME);
            case "FAVOURITE" -> switch (plan) {
                case "TAVERN" -> v("chose.fav_tavern", people, DiaryWords.choseFavTavern(), noHome());
                case "LIBRARY" -> one("chose.fav_library", DiaryWords.choseFavLibrary(), noHome());
                case "VISIT" -> one("chose.fav_visit", DiaryWords.choseFavVisit(), noHome());
                default -> remarked(one("chose.fav_home", DiaryWords.choseFavHome()), DiaryCharacterWords.Say.HOME);
            };
            case "TAVERN_NIGHT" -> one("chose.tavern_night", DiaryWords.choseTavernNight());
            case "QUIET_NIGHT" -> one("chose.quiet_night", DiaryWords.choseQuietNight());
            default -> switch (plan) {
                case "TAVERN" -> v("chose.tavern", people, DiaryWords.choseTavern(), noHome());
                case "LIBRARY" -> v("chose.library", people, DiaryWords.choseLibrary(), noHome());
                case "VISIT" -> v("chose.visit", people, DiaryWords.choseVisit(), noHome());
                case "BARD" -> one("chose.playing", DiaryWords.chosePlaying());
                default -> remarked(v("chose.home", people, DiaryWords.choseHome()), DiaryCharacterWords.Say.HOME);
            };
        };
    }

    private static String planWords(String plan) {
        return switch (plan) {
            case "TAVERN" -> com.alex.test.Tr.s("screen.dynamicvillages.diary.place.the_tavern", "the tavern");
            case "LIBRARY" -> com.alex.test.Tr.s("screen.dynamicvillages.diary.place.the_library", "the library");
            case "VISIT" -> com.alex.test.Tr.s("screen.dynamicvillages.diary.place.a_neighbour", "a neighbour's");
            default -> com.alex.test.Tr.s("screen.dynamicvillages.diary.place.home", "a night at home");
        };
    }

    /** The place that was full, also in the middle of a sentence ("Not a seat left at the library"). */
    private static String placeWords(String plan) {
        return switch (plan) {
            case "LIBRARY" -> com.alex.test.Tr.s("screen.dynamicvillages.diary.place.the_library", "the library");
            case "VISIT" -> com.alex.test.Tr.s("screen.dynamicvillages.diary.place.my_neighbour", "my neighbour's");
            default -> com.alex.test.Tr.s("screen.dynamicvillages.diary.place.the_tavern", "the tavern");
        };
    }

    // ---------------------------------------------------------------------
    // Trouble in its own words, always with a clear ask
    // ---------------------------------------------------------------------

    /** Kinds of trouble that share the villager's feeling words; null = not trouble (its own reason words). */
    enum Trouble { TOOL, WEAK_TOOL, SUPPLY, FOOD, FOOD_REACH, STARVE, BED, PLACE, MISSING, REACH, FAR, PAUSED, DUG_OUT, FULL, PACK, LOW,
        /** Since diary polish round 4: words in {@link DiaryTroubleWords}. */
        LADDERS, LADDER_SPOT, PIT, PIT_FULL, IRON, COPPER, MEND_IRON, MEND_COPPER, PUMPKIN, MATERIALS, BLOCKS }

    @Nullable
    private static Trouble troubleOf(WorkReason reason) {
        return switch (reason) {
            case NEEDS_AXE, NEEDS_PICKAXE, NEEDS_HOE, NEEDS_SHOVEL, NEEDS_SHEARS, NEEDS_BUCKET, NEEDS_SWORD, NEEDS_LEAD, NEEDS_BRUSH -> Trouble.TOOL;
            case WEAK_AXE, WEAK_AXE_SWITCHED_OFF -> Trouble.WEAK_TOOL;
            case NEEDS_SEEDS, NEEDS_BONE_MEAL, NO_INGREDIENTS, NEEDS_ANIMAL_FEED, NEEDS_BOOKS, NEEDS_LAPIS, NEEDS_FUEL, PLAYERS_FOOD -> Trouble.SUPPLY;
            case NO_FOOD -> Trouble.FOOD;
            case FOOD_UNREACHABLE -> Trouble.FOOD_REACH;
            case STARVING -> Trouble.STARVE;
            case NO_BED -> Trouble.BED;
            case NO_WORKPLACE, NO_RANCH, NO_BUTCHERY, NO_FREE_LECTERN, NO_FARMLAND -> Trouble.PLACE;
            case NO_CHOPPING_BLOCK, NO_ENCHANTING_TABLE, NEEDS_BOOKSHELVES, NO_COOK_STOVE -> Trouble.MISSING;
            case WORK_UNREACHABLE -> Trouble.REACH;
            // Nothing is in the way: the pens and the Butchery are only too far apart.
            case BUTCHERY_TOO_FAR -> Trouble.FAR;
            case BUTCHERY_PAUSED, BUTCHERY_PAUSED_SURVIVED, MINE_PAUSED -> Trouble.PAUSED;
            case MINE_DUG_OUT -> Trouble.DUG_OUT;
            case STORAGE_FULL -> Trouble.FULL;
            case PACK_FULL -> Trouble.PACK;
            case UNHAPPY -> Trouble.LOW;
            case NEEDS_LADDERS -> Trouble.LADDERS;
            case DIG_SITE_LADDER_BLOCKED -> Trouble.LADDER_SPOT;
            case DIG_SITE_DUG_OUT -> Trouble.PIT;
            case DIG_SITE_FULL -> Trouble.PIT_FULL;
            case NEEDS_IRON -> Trouble.IRON;
            case NEEDS_COPPER -> Trouble.COPPER;
            case GOLEM_MEND_NEEDS_IRON -> Trouble.MEND_IRON;
            case GOLEM_MEND_NEEDS_COPPER -> Trouble.MEND_COPPER;
            case NEEDS_PUMPKIN -> Trouble.PUMPKIN;
            case NEEDS_MATERIALS -> Trouble.MATERIALS;
            case BUILD_NEEDS_BLOCKS -> Trouble.BLOCKS;
            default -> null;
        };
    }

    /** What is not true of a trouble on a day with finished work: such cards are passed over, the deck stays as it is. */
    private static String[] notWithWork(Trouble kind) {
        return switch (kind) {
            case FAR -> new String[]{"i'd have started already"};
            case LOW -> new String[]{"couldn't bring myself to work", "just couldn't", "can't get going"};
            default -> NOTHING;
        };
    }

    /** What is not true of a mine that is growing back as well. */
    private static final String[] GROWING_BACK = {"finished with each other", "any more", "no more", "given all", "is done"};

    /** Whether this reason is trouble the villager asks the player for help with. */
    static boolean isTrouble(WorkReason reason) {
        return troubleOf(reason) != null;
    }

    /** Whether it can only have tried again: a missing building or bed is not something it tries. */
    static boolean keepsTrying(WorkReason reason) {
        Trouble kind = troubleOf(reason);
        return kind != null && switch (kind) {
            case TOOL, WEAK_TOOL, SUPPLY, FOOD, FOOD_REACH, REACH, FULL, PACK, LADDERS, IRON, COPPER, MEND_IRON, MEND_COPPER,
                    PUMPKIN, MATERIALS, BLOCKS -> true;
            default -> false;
        };
    }

    /**
     * The villager's own words about it, then the ask (what, and where); {@code streak} = pages in a row it has
     * had this trouble, {@code askDay} the same where an old book only counts roughly: the ask stands on the first of them
     * and then on every third (diary polish round 4), the right page always has it. {@code worked}: the page holds finished work of this job. {@code growingBack}: the mine or pit is dug
     * out and grows back on the same page, so there is nothing to ask for. Null when the reason is not trouble.
     */
    @Nullable
    String trouble(WorkReason reason, int streak, int askDay, boolean worked, boolean growingBack) {
        Trouble kind = troubleOf(reason);
        if (kind == null) return null;
        // In days of mourning in plain words: "plenty of places to nap" is for other days.
        Lean lean = quiet ? Lean.PLAIN : switch (kind) {
            case FOOD, FOOD_REACH, STARVE, BED, LOW -> main;
            default -> work != Lean.PLAIN ? work : people;
        };
        // The first night without a bed is not one more of them.
        String[] not = kind == Trouble.BED && firstNight ? ONCE_MORE : NOTHING;
        DiaryWords.W partly = worked ? DiaryTroubleWords.partly(kind, reason, job) : null;
        avoid = growingBack ? GROWING_BACK : worked ? notWithWork(kind) : NOTHING;
        String feel = noSchool(reason, job) ? one("t.school", DiaryMoreWords.troubleSchool())
                : DiaryTroubleWords.isSideTool(reason, job) ? one("t.tool_side", DiaryEventWords.oneToolShort())
                : partly != null ? v("part." + kind, lean, partly) : v("t." + kind, lean, DiaryMoreWords.trouble(kind, job), not);
        avoid = NOTHING;
        String still = streak >= 3 ? one("still.days", DiaryMoreWords.stillDays(DiaryNames.number(streak))) + " "
                : streak == 2 ? one("still.again", DiaryMoreWords.stillAgain()) + " " : "";
        return still + feel + (growingBack || askDay % 3 != 1 ? "" : " " + askFor(reason, job));
    }

    /** Just the ask, for the right page's step line. */
    static String askFor(WorkReason reason, Profession job) {
        if (noSchool(reason, job)) return DiaryMoreWords.askSchool();
        String ask = DiaryTroubleWords.ask(reason);
        return ask != null ? ask : DiaryMoreWords.ask(reason);
    }

    /** A child's place to work is a school. */
    private static boolean noSchool(WorkReason reason, Profession job) {
        return job == Profession.CHILD && reason == WorkReason.NO_WORKPLACE;
    }

    /**
     * The common waits, in its own words (diary characters round 3); null for any other reason. {@code worked}: the page
     * holds finished work of this job.
     */
    @Nullable
    String waiting(WorkReason reason, boolean worked) {
        Lean lean = quiet ? Lean.PLAIN : work != Lean.PLAIN ? work : people;
        return switch (reason) {
            case NO_TREES -> v("wait.no_trees", lean, DiaryNewsWords.waitTrees());
            case MINE_REGROWING -> v("wait.mine_regrowing", lean, DiaryNewsWords.waitMine());
            case RANCH_FULL -> v("wait.ranch_full", lean, DiaryNewsWords.waitRanch());
            case NO_WORK -> worked ? one("wait.nothing_more", DiaryEventWords.nothingMore()) : null;
            // Farmers and Miners have words of their own for it.
            case WORK_TAKEN -> job == Profession.FARMER || job == Profession.MINER ? null : one("wait.work_taken", DiaryEventWords.workTaken());
            case WAITING_FOR_MERCHANT -> one("wait.no_merchant", DiaryEventWords.noMerchant());
            default -> null;
        };
    }

    // ---------------------------------------------------------------------
    // Village news (diary characters round 3)
    // ---------------------------------------------------------------------

    /**
     * A village happening ({@code EVENT code who names...}) in the villager's words, or null for one this version does
     * not know. A death, a kidnapping and a lost raid have plain, serious words only.
     */
    @Nullable
    String news(String code, String who, String name, String name2, @Nullable String name3) {
        // Somebody is free, or its own child is born: glad, whatever else the day holds.
        boolean before = quiet;
        if (code.equals("FREED") || code.equals("BIRTH") && who.equals("SELF")) quiet = false;
        String said = newsLine(code, who, name, name2, name3);
        quiet = before;
        return said == null || code.equals("BUILDING") ? said : named(said, name, name2, name3 == null ? "" : name3);
    }

    /** {@link #closeRank} of somebody who is not close. */
    static final int NOBODY_CLOSE = 4;

    /** How close somebody in the news is ({@code DiaryFamily.closeness}): 0 its child, 1 a parent, 2 of its house, 3 a friend. */
    static int closeRank(String who) {
        return switch (who) {
            case "CHILD" -> 0;
            case "PARENT" -> 1;
            case "HOUSEMATE" -> 2;
            case "FRIEND" -> 3;
            default -> NOBODY_CLOSE;
        };
    }

    @Nullable
    private String newsLine(String code, String who, String name, String name2, @Nullable String name3) {
        boolean self = who.equals("SELF"), fight = who.equals("FIGHT");
        // Honest diary round 4: about its own child, a parent, somebody of its house, or a friend.
        boolean close = closeRank(who) < NOBODY_CLOSE;
        // What it was doing at that moment. Books from before 12-28 say FIGHT or HIDE without having looked: those get the
        // words that fit anybody.
        boolean asleep = who.equals("ASLEEP"), hiding = who.equals("HIDING"), fighting = who.equals("FIGHTING");
        return switch (code) {
            case "DEATH" -> close ? v("news.death_close." + who, main, DiaryMomentWords.deathClose(who, name))
                    : v("news.death", main, DiaryNewsWords.death(name));
            case "BIRTH" -> who.equals("BABY") ? one("news.born_self", DiaryMomentWords.bornSelf(name, name2))
                    : self ? v("news.birth_self", main, DiaryNewsWords.birthSelf())
                            + (name3 == null ? "" : " " + one("news.baby_name", DiaryMomentWords.babyName(name3)))
                    : v("news.birth", main, DiaryNewsWords.birth(name, name2));
            case "GREW_UP" -> self ? v("news.grew_up_self", main, DiaryNewsWords.grewUpSelf())
                    : who.equals("CHILD") ? v("news.grew_up_child", main, DiaryMomentWords.grewUpChild(name))
                    : v("news.grew_up", main, DiaryNewsWords.grewUp(name));
            case "CAUGHT" -> close ? v("news.caught_close." + who, main, DiaryMomentWords.caughtClose(who, name))
                    : v("news.caught", main, DiaryMomentWords.caught(name));
            // The second name: the player who freed it.
            case "FREED" -> self ? v("news.freed_self", main, DiaryMomentWords.freedSelf())
                    : close ? v("news.freed_close." + who, main, DiaryMomentWords.freedClose(who, name))
                            + (name2.equals("?") ? "" : " " + one("news.freed_thanks", DiaryMomentWords.thanksTo(name2)))
                    : name2.equals("?") ? v("news.freed", main, DiaryMomentWords.freed(name))
                    : v("news.freed_by", main, DiaryMomentWords.freedBy(name, name2));
            case "JOINED" -> self ? v("news.joined_self", main, DiaryNewsWords.joinedSelf())
                    : remarked(v("news.joined", main, DiaryNewsWords.joined(name)), DiaryCharacterWords.Say.NEWCOMER);
            case "TAKEN" -> self ? v("news.taken_self", main, DiaryNewsWords.takenSelf())
                    : close ? v("news.taken_close." + who, main, DiaryMomentWords.takenClose(who, name))
                    : v("news.taken", main, DiaryNewsWords.taken(name));
            case "RAID" -> asleep ? v("news.raid_asleep", main, DiaryNewsWords.raidAsleep())
                    : fighting ? v("news.raid_fight", main, DiaryNewsWords.raidFight())
                    : hiding ? v("news.raid_hide", main, DiaryNewsWords.raidHide())
                    : v("news.raid_seen", main, DiaryNewsWords.raidSeen());
            case "RAID_WON" -> asleep ? v("news.won_asleep", main, DiaryNewsWords.wonAsleep())
                    : fighting ? v("news.won_fight", main, DiaryNewsWords.wonFight())
                    : hiding ? v("news.won_hiding", main, DiaryNewsWords.wonHiding())
                    : v("news.won_hide", main, DiaryNewsWords.won());
            case "RAID_LOST" -> asleep ? v("news.lost_asleep", main, DiaryNewsWords.lostAsleep())
                    : v("news.raid_lost", main, DiaryNewsWords.raidLost());
            case "RAID_LEFT" -> asleep ? v("news.left_asleep", main, DiaryNewsWords.leftAsleep())
                    : v("news.raid_left", main, DiaryNewsWords.raidLeft());
            // One that works again after a fault is no new one; books from before 12-28 do not say which it was.
            case "BUILDING" -> who.equals("NEW") ? remarked(v("news.building", main, DiaryNewsWords.building(name)), DiaryCharacterWords.Say.BUILDING)
                    : v("news.building_ready", main, DiaryNewsWords.buildingReady(name));
            case "MERCHANT" -> merchant();
            // Trouble keeps its clear ask, the same for everyone.
            case "STORAGE_FULL" -> v("news.storage_full", main, DiaryNewsWords.storageFull()) + " " + DiaryNewsWords.storageFullAsk();
            case "PEDDLER_SEEN" -> v("news.peddler_seen", main, DiaryNewsWords.peddlerSeen());
            case "PEDDLER_CHASED" -> fight ? v("news.peddler_chased_fight", main, DiaryNewsWords.peddlerChasedFight())
                    : v("news.peddler_chased", main, DiaryNewsWords.peddlerChased());
            case "PEDDLER_TRADED" -> v("news.peddler_traded", main, DiaryNewsWords.peddlerTraded());
            default -> null;
        };
    }

    // ---------------------------------------------------------------------
    // Small moments and its house (honest diary round 4)
    // ---------------------------------------------------------------------

    /** {@code MOMENT what [name [number]]}, or null for one this version does not know. */
    @Nullable
    String moment(String what, @Nullable String name, int number) {
        String about = what.equals("STORY") || what.equals("HEARD") ? DiaryMomentWords.storyAbout(number) : null;
        boolean nobody = name == null || name.isBlank();
        String line = switch (what) {
            case "DRINK" -> v("moment.drink", main, DiaryMomentWords.drink());
            case "SIT" -> v("moment.sit", main, DiaryMomentWords.sitUp());
            case "WINDOW" -> v("moment.window", main, DiaryMomentWords.window());
            case "COMFORT" -> nobody ? one("moment.comfort", DiaryMomentWords.comfortSomebody())
                    : v("moment.comfort", main, DiaryMomentWords.comfort(name));
            case "DREAM" -> one("moment.dream", DiaryMomentWords.dream());
            case "STORY" -> nobody || about == null ? null : quiet ? quietly("story", DiaryQuietWords.story(name, about))
                    : v("moment.story", main, DiaryMomentWords.story(name, about));
            case "HEARD" -> nobody || about == null ? null : one("moment.heard", DiaryMomentWords.heard(name, about));
            case "TUCKED" -> nobody ? null : v("moment.tucked", main, DiaryMomentWords.tucked(name));
            case "GOLEM" -> v("moment.golem", main, DiaryMomentWords.golem(nobody ? null : name));
            case "GOLEM_HELP" -> one("moment.golem_help", DiaryMomentWords.golemHelp());
            case "GOLEM_WOKE" -> one("moment.golem_woke", DiaryMomentWords.golemWoke());
            case "TUG" -> one("moment.tug", DiaryMomentWords.tug());
            case "GOLEM_WATCHED" -> one("moment.golem_watched", DiaryMomentWords.golemWatched());
            case "SNOWBALLS" -> one("moment.snowballs", DiaryMomentWords.snowballs());
            case "CARRIED" -> one("moment.carried", DiaryMomentWords.carried());
            case "GOLEM_LUNCH" -> one("moment.golem_lunch", DiaryMomentWords.golemLunch());
            case "GOLEM_MUSIC" -> one("moment.golem_music", DiaryMomentWords.golemMusic());
            case "SNOW" -> one("moment.snow", DiaryMomentWords.madeSnow());
            case "MOURN" -> nobody ? v("moment.mourn_raid", main, DiaryMomentWords.mournRaid())
                    : v("moment.mourn", main, DiaryMomentWords.mourn(name));
            case "ALONE" -> one("moment.alone", nobody ? DiaryMomentWords.aloneNobody() : DiaryMomentWords.alone(name));
            case "SAVED" -> nobody ? null : v("moment.saved", main, DiaryQuietWords.saved(name));
            default -> null;
        };
        return line == null || nobody ? line : named(line, name);
    }

    /** Its bed is in another house than the one it slept in before (honest diary round 5). */
    String movedHouse() {
        return v("house.moved", main, DiaryMomentWords.movedHouse());
    }

    /** {@code HOUSE SHARE count names...}: who it lives with; {@code HOUSE JOINED ...}: who came to live there. */
    @Nullable
    String house(String what, int count, String a, @Nullable String b) {
        if (count < 1 || count > 1 && b == null) return null;
        String more = count > 2 ? DiaryNames.number(count - 2) : null;
        String line = switch (what) {
            case "SHARE" -> one("house.share." + Math.min(count, 3), DiaryMomentWords.share(a, b, more));
            case "JOINED" -> one("house.joined." + Math.min(count, 3), DiaryMomentWords.joined(a, b, more));
            default -> null;
        };
        if (line == null) return null;
        line = named(line, a, b == null ? "" : b);
        return mood == Mood.GLUM ? line : line + " " + v("house.remark", main, DiaryMomentWords.houseRemark());
    }

    // ---------------------------------------------------------------------
    // What a player did (honest diary round 3)
    // ---------------------------------------------------------------------

    /**
     * A page entry {@code ticks PLAYER kind name [args]}, or null for one this version does not know. {@code item}: the thing
     * it is about; {@code needed}: this page says already that it was missing just that.
     */
    @Nullable
    String byPlayer(String[] part, @Nullable Item item, boolean needed) {
        String name = part[3], a = part.length > 4 ? part[4] : "", b = part.length > 5 ? part[5] : "";
        return switch (part[2]) {
            case "FREED" -> named(v("player.freed", main, DiaryPlayerWords.freed(name)), name);
            case "HIT" -> named(v("player.hit", main, DiaryPlayerWords.hit(name)), name);
            case "RINSED" -> named(v("player.rinsed", main, DiaryPlayerWords.rinsed(name)), name);
            case "KNOWN" -> named(v("player.known", main, DiaryPlayerWords.known(name)), name);
            case "NAMED" -> named(v("player.named", main, DiaryPlayerWords.named(name, a, b)), name, a, b);
            case "HIRED" -> {
                Profession given = Profession.byName(a);
                yield given == Profession.NONE ? null : named(v("player.hired", main, DiaryPlayerWords.hired(name, DiaryNames.job(given))), name);
            }
            case "BED" -> named(a.equals("NEW") ? v("player.bed", main, DiaryPlayerWords.bed(name))
                    : v("player.other_bed", main, DiaryPlayerWords.otherBed(name)), name);
            case "BACK" -> {
                int days = a.matches("\\d{1,6}") ? Integer.parseInt(a) : 0;
                yield days < 2 ? null : named(v("player.back", main, DiaryPlayerWords.back(name, DiaryNames.number(days))), name);
            }
            case "BLOCKS" -> item == null ? null : named(v("player.blocks", main, DiaryPlayerWords.blocks(name, DiaryNames.some(item))), name);
            case "GIFT" -> {
                if (item == null) yield null;
                boolean food = b.equals("FOOD");
                String thing = food ? DiaryNames.some(item) : DiaryNames.a(item);
                yield named(food ? needed ? v("player.food_needed", main, DiaryPlayerWords.foodNeeded(name, thing))
                        : v("player.food", main, DiaryPlayerWords.food(name, thing))
                        : needed ? v("player.gear_needed", main, DiaryPlayerWords.gearNeeded(name, thing))
                        : v("player.gear", main, DiaryPlayerWords.gear(name, thing)), name);
            }
            default -> null;
        };
    }

    /** A name is written the way it is written, at the start of a sentence too: "steve_99 came by". */
    static String named(String text, String... names) {
        for (String name : names) {
            String big = capitals(name);
            if (big.equals(name)) continue;
            text = text.replaceAll("(?<![\\p{L}\\p{N}_])" + java.util.regex.Pattern.quote(big) + "(?![\\p{L}\\p{N}_])",
                    java.util.regex.Matcher.quoteReplacement(name));
        }
        return text;
    }

    // ---------------------------------------------------------------------
    // The day's work, earlier days, and special entries (diary characters rounds 6 to 8)
    // ---------------------------------------------------------------------

    /**
     * What it got done at work today ({@code JOB kind count [item]}), or null for a kind this version does not know.
     * The count is at least 1; one of something has words of its own. {@code evening} = the evening is still ahead, so its
     * character may say what it looks forward to.
     */
    @Nullable
    String did(String kind, int count, @Nullable Item item, boolean evening) {
        String block = didWords(kind, count, item);
        if (block == null) return null;
        String line = one("did." + kind + (count == 1 ? ".one" : kind.equals("DISH") && count < 5 ? ".few" : ""), block);
        return evening ? remarked(line, DiaryCharacterWords.Say.DONE) : line;
    }

    /** Whether {@link #did} has words for it. */
    static boolean tells(String kind, int count, @Nullable Item item) {
        return didWords(kind, count, item) != null;
    }

    @Nullable
    private static String didWords(String kind, int count, @Nullable Item item) {
        if (count <= 0) return null;
        boolean single = count == 1;
        String n = DiaryNames.number(count), times = DiaryNames.times(count);
        return switch (kind) {
            case "TREES" -> single ? DiaryDayWords.trees1() : DiaryDayWords.trees(n);
            case "HARVEST" -> single ? DiaryDayWords.harvest1() : DiaryDayWords.harvest(n);
            case "PLANTED" -> single ? DiaryDayWords.planted1() : DiaryDayWords.planted(n);
            case "KILLS" -> single ? DiaryDayWords.kills1() : DiaryDayWords.kills(n);
            case "DISH" -> item == null ? null : count < 5 ? DiaryDayWords.dishFew(DiaryNames.amount(item, count))
                    : DiaryDayWords.dish(DiaryNames.amount(item, count));
            case "FORGE" -> single ? DiaryDayWords.forge1() : DiaryDayWords.forge(n);
            case "BUTCHERED" -> single ? DiaryDayWords.butchered1() : DiaryDayWords.butchered(n);
            case "SHEARED" -> DiaryDayWords.sheared(n);
            case "MILKED" -> single ? DiaryDayWords.milked1() : DiaryDayWords.milked(n);
            case "EGGS" -> single ? DiaryDayWords.eggs1() : DiaryDayWords.eggs(n);
            case "HIDES" -> single ? DiaryDayWords.hides1() : DiaryDayWords.hides(times);
            case "FED" -> single ? DiaryDayWords.fed1() : DiaryDayWords.fed(n, times);
            case "STRAYS" -> single ? DiaryDayWords.strays1() : DiaryDayWords.strays(n);
            case "DUG" -> single ? DiaryDayWords.dug1() : DiaryDayWords.dug(n);
            case "ORE" -> single ? DiaryDayWords.ore1() : DiaryDayWords.ore(n);
            case "BUILT" -> single ? DiaryDayWords.built1() : DiaryDayWords.built(n);
            case "RAISED" -> single ? DiaryDayWords.raised1() : DiaryDayWords.raised(n);
            case "LOOKED" -> single ? DiaryDayWords.looked1() : DiaryDayWords.looked(n);
            case "PAVED" -> single ? DiaryDayWords.paved1() : DiaryDayWords.paved(n);
            case "POSTS" -> single ? DiaryDayWords.posts1() : DiaryDayWords.posts(n);
            // Home again from a trip: always one, so these have words for one only.
            case "TRIP_VILLAGE" -> DiaryDayWords.tripVillage();
            case "TRIP_OUTPOST" -> DiaryDayWords.tripOutpost();
            case "TRIP_PORTAL" -> DiaryDayWords.tripPortal();
            case "TRIP_SHIPWRECK" -> DiaryDayWords.tripShipwreck();
            case "TRIP_DESERT_TEMPLE" -> DiaryDayWords.tripDesertTemple();
            case "TRIP_JUNGLE_TEMPLE" -> DiaryDayWords.tripJungleTemple();
            case "TRIP_TOWN_SPOT" -> DiaryDayWords.tripTownSpot();
            case "TRIP_NOTHING" -> DiaryDayWords.tripNothing();
            // Counted in in-game hours; the bard's quarter hours add up to it on the server.
            case "PLAYED" -> single ? DiaryDayWords.playedShort() : DiaryDayWords.played(n);
            case "HEALED" -> single ? DiaryDayWords.healed1() : DiaryDayWords.healed(n);
            case "CARED" -> single ? DiaryDayWords.cared1() : DiaryDayWords.cared(n, times);
            case "BREWED" -> DiaryDayWords.brewed(n);
            case "STRONG" -> DiaryDayWords.strong();
            case "DANCES" -> single ? DiaryDayWords.dances1() : DiaryDayWords.dances(n);
            case "BOOKS" -> single ? DiaryDayWords.books1() : DiaryDayWords.books(n);
            case "TAUGHT" -> single ? DiaryDayWords.taught1() : DiaryDayWords.taught(n);
            case "EARNED" -> single ? DiaryDayWords.earned1() : DiaryDayWords.earned(n);
            case "FINDS" -> single ? DiaryDayWords.finds1() : DiaryDayWords.finds(n);
            case "BRUSHED" -> single ? DiaryDayWords.brushed1() : DiaryDayWords.brushed(n);
            // Golem Sculptor: golems woken, ingots hammered into hurt ones, practice stones.
            case "GOLEMS" -> single ? DiaryDayWords.golems1() : DiaryDayWords.golems(n);
            case "MENDED" -> single ? DiaryDayWords.mended1() : DiaryDayWords.mended(n, times);
            case "CARVED" -> single ? DiaryDayWords.carved1() : DiaryDayWords.carved(n);
            case "MADE" -> single ? DiaryDayWords.pots1() : DiaryDayWords.pots(n);
            default -> null;
        };
    }

    /** A merchant comes every few days: about one visit in three is worth a line (honest diary round 6), the others none. */
    @Nullable
    private String merchant() {
        DiaryWords.W words = DiaryNewsWords.merchant();
        List<String> options = new ArrayList<>(List.of(lines(words.of(main))));
        for (String plain : lines(words.plain())) if (!options.contains(plain)) options.add(plain);
        String line = maybe("news.merchant", 3, options.toArray(String[]::new));
        return line == null ? null : remarked(capitals(line), DiaryCharacterWords.Say.MERCHANT);
    }

    /** Something it remembers of earlier days ({@code PAST kind a b}), or null when the line does not make sense. */
    @Nullable
    String past(String kind, String a, String b) {
        return switch (kind) {
            case "BEST" -> one("past.best", DiaryDayWords.pastBest(a));
            case "RAID" -> one("past.raid", DiaryDayWords.pastRaid());
            case "RAIN" -> one("past.rain", DiaryDayWords.pastRain(a));
            case "MISSED" -> one("past.missed", DiaryDayWords.pastMissed(a, b));
            case "FOOD" -> one("past.food", DiaryDayWords.pastFood(a, b));
            case "PAGE" -> one("past.pages", DiaryDayWords.pastPages(a));
            case "GRIEF" -> named(one("past.grief", DiaryMomentWords.pastGrief(a)), a);
            case "GONE" -> named(one("past.gone", DiaryMomentWords.pastGone(a)), a);
            default -> null;
        };
    }

    /** A look back over the seven pages before this one: {@code PAST WEEK HAUL item count / MET people / FRIEND name pages / EVENING plan evenings / PAGES}. */
    @Nullable
    String week(String[] past) {
        String kind = past.length > 3 ? past[3] : "", first = past.length > 4 ? past[4] : "", second = past.length > 5 ? past[5] : "";
        return switch (kind) {
            case "HAUL" -> {
                Item item = DiaryPage.itemOf(first);
                yield item == null ? null : one("past.week_haul", DiaryWeekWords.weekHaul(DiaryNames.amount(item, DiaryPage.parseInt(second))));
            }
            case "MET" -> one("past.week_met", DiaryWeekWords.weekMet(DiaryNames.number(DiaryPage.parseInt(first))));
            case "FRIEND" -> named(one("past.week_friend", DiaryWeekWords.weekFriend(first, DiaryNames.number(DiaryPage.parseInt(second)))), first);
            case "EVENING" -> {
                int evenings = DiaryPage.parseInt(second);
                // Three evenings of seven are no "I live there".
                avoid = evenings >= 5 ? NOTHING : new String[]{"i live at", "when it gets late"};
                String said = one("past.week_evening", DiaryWeekWords.weekEvening(planWords(first), DiaryNames.number(evenings)));
                avoid = NOTHING;
                yield said;
            }
            case "PAGES" -> main == Lean.CHILD ? one("past.week_child", DiaryWeekWords.weekPagesChild()) : one("past.week", DiaryWeekWords.weekPages());
            default -> null;
        };
    }

    /**
     * The one line of a quiet day that names somebody ({@code PAST LOST / AWAY / HELD name days who}), or null for another kind.
     */
    @Nullable
    String missing(String kind, String name, String who) {
        String line = switch (kind) {
            case "LOST" -> quietly("lost." + who, DiaryQuietWords.lost(who, name), homeOf(who));
            case "AWAY" -> quietly("away." + who, DiaryQuietWords.away(who, name), homeOf(who));
            case "HELD" -> quietly("held", DiaryQuietWords.held(name));
            default -> null;
        };
        return line == null ? null : named(line, name);
    }

    /** Who lost its own bed since does not write about a home. */
    private String[] homeOf(String who) {
        return who.equals("HOUSEMATE") ? noHome() : NOTHING;
    }

    /**
     * About one page in four without trouble: a dream, a list, a joke, a rhyme; each one at most once in seven weeks.
     * {@code byDay}: it is written between four in the morning and the evening, so nothing about the night in it.
     */
    @Nullable
    String special(boolean byDay) {
        if (!inCharacter() || hungryDay || bigDay || mood == Mood.GLUM) return null;
        toBedByDay |= byDay;
        String said = fits(maybe("special", 4, lines(DiaryCharacterWords.special(character))), atBedtime(homeless ? HOUSE_WORDS : NOTHING));
        return said == null ? null : capitals(said);
    }

    // ---------------------------------------------------------------------
    // Feelings, the day's work, the bedtime thought
    // ---------------------------------------------------------------------

    /** A new memory ({@code FELT topic}), or null for one the diary leaves out (other lines already say it). */
    @Nullable
    String felt(String topic) {
        if (quiet) {
            String said = switch (topic) {
                case "WORK_DONE" -> quietly("work_done", DiaryQuietWords.workDone());
                case "SKILL_UP" -> job == Profession.CHILD ? null : quietly("better", DiaryQuietWords.better(DiaryWeekWords.skill(job)));
                case "RAIN" -> quietly("rain", DiaryQuietWords.rain());
                case "STORM" -> quietly("storm", DiaryQuietWords.storm());
                default -> null;
            };
            if (said != null) return said;
        }
        if (topic.equals("SCHOOL_DAY") && job == Profession.TEACHER) return one("f.school_teacher", DiaryMoreWords.feltSchoolTeacher());
        // Who fights for a living has words of its own about it.
        if (topic.equals("DANGER") && job.isDefender()) return one("f.danger_fighter", DiaryTroubleWords.dangerFighter());
        if (topic.equals("INJURY") && job.isDefender()) return one("f.injury_fighter", DiaryTroubleWords.injuryFighter());
        // Better at what: the work it has (diary polish round 7).
        if (topic.equals("SKILL_UP")) {
            if (job == Profession.RELIC_HUNTER) return one("f.proud_dig", DiaryWeekWords.proudDig());
            String skill = DiaryWeekWords.skill(job);
            if (skill != null) return v("f.skill_of", main, DiaryWeekWords.better(skill));
        }
        DiaryWords.W words = DiaryMoreWords.felt(topic);
        if (words == null) return null;
        Lean lean = switch (topic) {
            case "WORK_DONE" -> work;
            case "CARED_FOR", "LONELY", "MAYOR_VISIT", "TRADED" -> people;
            default -> main;
        };
        String line = v("f." + topic, lean, words);
        return switch (topic) {
            // WORK_DONE is the first job of the day: the remark about a day's work waits for the count (did).
            case "RAIN", "STORM" -> remarked(line, DiaryCharacterWords.Say.WEATHER);
            default -> line;
        };
    }

    /**
     * It was somewhere far too full: about one time in three, null for the others (a village with a small storage room writes it
     * every day). {@code kind} = the building ({@code CrowdingSense}); null in books from before diary polish round 4.
     */
    @Nullable
    String crowded(@Nullable String kind) {
        // It is always a joke about elbows.
        if (quiet) return null;
        String place = kind == null ? null : DiaryTroubleWords.crowdedPlace(kind);
        DiaryWords.W words = place == null ? DiaryMoreWords.felt("CROWDED") : DiaryTroubleWords.crowdedIn(place);
        List<String> options = new ArrayList<>(List.of(lines(words.of(people))));
        for (String option : lines(words.plain())) if (!options.contains(option)) options.add(option);
        String said = maybe(place == null ? "f.crowded" : "f.crowded_in", 3, options.toArray(new String[0]));
        // Who squeezes a child at school is no taller than it is.
        if ("SCHOOL".equals(kind)) said = fits(said, "big people");
        return said == null ? null : capitals(said);
    }

    /** The day's haul passed a good amount of one thing. */
    String haul(String item, int count) {
        if (quiet) return quietly("haul", DiaryQuietWords.haul(count + " " + item));
        return v("haul", either(work, people), DiaryMoreWords.haul(count, item));
    }

    /** ... of several: the two it put away most of; {@code more}: there were others, too. */
    String haul(String item, int count, String item2, int count2, boolean more) {
        String things = DiaryTroubleWords.haulOf(count, item, count2, item2, more);
        return quiet ? quietly("haul", DiaryQuietWords.haul(things)) : v("haul_many", either(work, people), DiaryTroubleWords.haulMany(things));
    }

    /** What the day held, for the bedtime thought: the strongest moment wins, the first one here. */
    enum Moment {
        NONE, LOSS, CAUGHT, FREE,
        /** Somebody close is free again (diary polish round 3). */
        BACK,
        RAID_LOST, RAID_WON,
        /** Somebody got it back on its feet; raiders came, and the page does not know how it ended. */
        SAVED, RAID,
        /** The first page of a newborn, and of one who moved here. */
        BORN, CAME,
        /** It grew up itself. */
        GREW,
        PARENT, BIRTH, CHILD_GREW, STARVING, NO_BED, HURT, MOVED, NEW_JOB, BIG_HAUL, GOOD_THING;

        /** Its title and last thought are in {@link DiaryEventWords}. */
        boolean isEvent() {
            return DiaryEventWords.title(this) != null;
        }

        /** Nothing against a joke on such a day. */
        boolean isEveryday() {
            return this == NONE || this == GOOD_THING || this == BIG_HAUL;
        }

        /** Whether it is told on a quiet day too, instead of the quiet title and goodnight. */
        boolean onQuietDay() {
            return switch (this) {
                case LOSS, CAUGHT, FREE, BACK, RAID_LOST, PARENT, STARVING, NO_BED -> true;
                default -> false;
            };
        }
    }

    /**
     * Its last thought at bedtime, from the day's strongest moment, else a friend it talked with ({@code friend},
     * round 15), else sometimes something only its character thinks about, else how it felt ({@code FEEL}); round 20:
     * about every other night one of its own sign-offs after it.
     */
    String bedtime(Moment moment, String feel, String lostName, @Nullable String friend, boolean trouble) {
        boolean ordinary = moment == Moment.GOOD_THING || moment == Moment.NONE;
        boolean low = isLow(feel);
        if (quiet && !moment.onQuietDay() && !feel.equals("HUNGRY")) return quietly("night", DiaryQuietWords.night(), atBedtime(noBed()));
        // A good haul does not make a low day a good one, nor does a new roof.
        if (low && (moment == Moment.BIG_HAUL || moment.isEvent() && moment != Moment.SAVED && moment != Moment.RAID && moment != Moment.HURT
                && moment != Moment.PARENT)) moment = Moment.NONE;
        if (moment.isEvent()) return one("night." + moment, DiaryEventWords.night(moment), atBedtime(moment == Moment.NEW_JOB && firstJob ? FIRST_JOB : noBed()));
        // Won, but not everybody is there to see it.
        if (moment == Moment.RAID_WON && (sadDay || costlyWin)) return quietly("night", DiaryQuietWords.night(), atBedtime(noBed()));
        String own = ordinary && !low && !trouble && !bigDay ? own(DiaryCharacterWords.Own.THOUGHT, 2) : null;
        if (own != null) return own;
        String thought = switch (moment) {
            case RAID_WON -> one("night.raid_won", DiaryMoreWords.nightRaidWon(), atBedtime());
            case RAID_LOST -> one("night.raid_lost", DiaryMoreWords.nightRaidLost(), atBedtime());
            case LOSS -> named(one("night.loss", DiaryMoreWords.nightLoss(lostName), atBedtime()), lostName);
            case CAUGHT -> named(one("night.caught", DiaryMomentWords.nightCaught(lostName), atBedtime()), lostName);
            case FREE -> one("night.free", DiaryMomentWords.nightFree(), atBedtime());
            case BACK -> named(quietly("back", DiaryQuietWords.nightBack(lostName), atBedtime()), lostName);
            case BIRTH -> one("night.birth", DiaryMoreWords.nightBirth(), atBedtime());
            case STARVING -> v("night.hungry", main, DiaryMoreWords.nightHungry(), atBedtime(noBed()));
            case NO_BED -> one("night.no_bed", DiaryMoreWords.nightNoBed(), atBedtime(firstNight ? ONCE_MORE : NOTHING));
            case BIG_HAUL -> v("night.haul", work, DiaryMoreWords.nightHaul(), atBedtime());
            default -> friend != null && !low ? v("night.friend", people, DiaryMoreWords.nightFriend(friend), atBedtime()) : feelWords(feel, moment);
        };
        boolean sad = quiet || moment == Moment.RAID_LOST || moment == Moment.LOSS || moment == Moment.CAUGHT;
        if (!sad) {
            String[] byes = few("bye", DiaryMoreWords.bye(), 8);
            String bye = maybe("bye", 2, without(byes, atBedtime(homeless ? new String[]{"candle"} : NOTHING)));
            if (bye != null) thought = thought + " " + bye;
        }
        return thought;
    }

    private String feelWords(String feel, Moment moment) {
        return switch (feel) {
            case "HUNGRY" -> one("feel.hungry", DiaryMoreWords.feelHungry(), atBedtime(noBed()));
            case "LOW" -> v("feel.low", main, DiaryMoreWords.feelLow(), atBedtime(noBed()));
            case "GOOD" -> v("feel.good", main, DiaryMoreWords.feelGood(), atBedtime());
            default -> {
                // Something good stands on the page: not "nothing special".
                avoid = moment == Moment.GOOD_THING || bigDay ? NOTHING_MUCH : NOTHING;
                String said = v("feel.ok", main, DiaryMoreWords.feelOk(), atBedtime());
                avoid = NOTHING;
                yield said;
            }
        };
    }

    private static final String[] NOTHING_MUCH = {"nothing", "ordinary", "just another", "like any other", "like the others", "plain", "not much", "everyday",
            "normal day", "so-so", "middling", "enough news", "needs a story", "like most", "just a day", "neither here", "as days go", "one of many", "as usual", "in the middle"};

    /** Its first work ever: nothing was there before that it could look back on. */
    private static final String[] FIRST_JOB = {"old things", "again", "change"};
    private boolean firstJob, costlyWin;

    /** The raid was won, and it bowed its head all the same. */
    void costlyWin() {
        costlyWin = true;
    }

    void firstJob(boolean first) {
        firstJob = first;
    }

    /** What a raid's title may not say: no stories to tell of a lost one, and who hid from it did not fight. */
    private String[] notOfRaid(boolean lost) {
        String[] fought = job.isDefender() ? NOTHING : new String[]{"fighting", "shields"};
        if (!lost) return fought;
        String[] both = java.util.Arrays.copyOf(fought, fought.length + 1);
        both[fought.length] = "stories";
        return both;
    }

    /**
     * What the day's title may name, null for each it does not know: who it lost, who is held, who is free again, the one it
     * first talked with today (not when there were more), what it put away most of ("oak logs"), where it spent the evening
     * ({@code CHOSE plan}).
     *
     * @param firstWeek the book is less than a week old: everybody it talks with is new
     * @param over      nothing more comes on this page: it went to bed, or the day is over
     * @param brief     a page of only a few lines
     */
    record About(@Nullable String lost, @Nullable String caught, @Nullable String back, @Nullable String met, @Nullable String haul,
                 @Nullable String evening, boolean firstWeek, boolean over, boolean brief) {}

    /** The longest title that names something: a longer one would be cut on a normal page. */
    private static final int LONGEST_NAMED_TITLE = 27;

    /** Every other time a title that names who or what the day was about, when it fits; else null. */
    @Nullable
    private String namedTitle(String kind, @Nullable String about, String block) {
        if (about == null || about.isEmpty()) return null;
        String said = maybe("title." + kind, 2, lines(block));
        return said == null || said.length() > LONGEST_NAMED_TITLE ? null : named(capitals(said), kind.equals("haul") ? NOTHING : new String[]{about});
    }

    /** A short title for the page from the day's strongest moment and what else it held; null for an ordinary day. */
    @Nullable
    String title(Moment moment, boolean storm, boolean rain, boolean lonely, boolean metSomeone, boolean trouble,
                 long workedHours, About about) {
        // No happy title over a day it was sad, miserable, or went to bed low.
        if (sadDay && moment == Moment.BIRTH
                || (sadDay || misery || low()) && (moment == Moment.GOOD_THING || moment == Moment.BIG_HAUL)
                || bigDay && moment == Moment.BIG_HAUL) moment = Moment.NONE;
        String name = moment == Moment.LOSS && about.lost() != null ? namedTitle("loss", about.lost(), DiaryMoreWords.titleLossOf(about.lost()))
                : moment == Moment.CAUGHT && about.caught() != null ? namedTitle("caught", about.caught(), DiaryMoreWords.titleCaughtOf(about.caught()))
                : moment == Moment.BACK && about.back() != null ? namedTitle("back", about.back(), DiaryQuietWords.titleBackOf(about.back())) : null;
        if (name != null) return name;
        if (quiet && !moment.onQuietDay() && moment != Moment.RAID_WON && moment != Moment.RAID) return quietly("title", DiaryQuietWords.title());
        String block = switch (moment) {
            case RAID_WON, RAID_LOST -> DiaryMoreWords.titleRaid();
            case LOSS -> DiaryMoreWords.titleLoss();
            case CAUGHT -> DiaryMomentWords.titleCaught();
            case FREE -> DiaryMomentWords.titleFree();
            case BACK -> DiaryQuietWords.titleBack();
            case BIRTH -> DiaryMoreWords.titleBirth();
            case STARVING -> DiaryMoreWords.titleHungry();
            case NO_BED -> DiaryMoreWords.titleNoBed();
            default -> DiaryEventWords.title(moment);
        };
        if (block == null && storm) block = DiaryMoreWords.titleStorm();
        // Something was wrong, but it went to bed content all the same: the day is not named after its trouble.
        if (block == null && trouble && low()) block = DiaryMoreWords.titleTrouble();
        if (block == null && moment == Moment.BIG_HAUL) {
            name = about.haul() == null ? null : namedTitle("haul", about.haul(), DiaryMoreWords.titleHaulOf(about.haul()));
            if (name != null) return name;
            block = DiaryMoreWords.titleHaul();
        }
        if (block == null && lonely) block = DiaryMoreWords.titleLonely();
        if (block == null && rain) block = DiaryMoreWords.titleRain();
        if (block == null && metSomeone) {
            name = about.met() == null ? null : namedTitle("met", about.met(), DiaryMoreWords.titleMetOf(about.met()));
            if (name != null) return name;
            // In a town somebody is new every other day: only at first is the day about it (diary polish round 7).
            if (about.firstWeek()) block = DiaryMoreWords.titleMet();
        }
        boolean child = job == Profession.CHILD, heavy = sadDay || misery || low();
        if (block == null && moment == Moment.GOOD_THING) block = child ? DiaryMoreWords.titleGoodChild() : DiaryMoreWords.titleGood();
        if (block == null && about.evening() != null && about.over() && !heavy) {
            String said = fits(maybe("title.evening_" + about.evening(), 2, lines(DiaryWeekWords.titleEvening(about.evening()))), homeless ? OWN_ROOF_WORDS : NOTHING);
            if (said != null) return capitals(said);
        }
        if (block == null && workedHours >= 8) {
            block = child ? DiaryMoreWords.titleSchool() : job.isDefender() ? DiaryMoreWords.titleWatch() : DiaryMoreWords.titleWork();
        }
        if (block == null && about.over()) {
            // An ordinary day has a title, too; not while more may happen (diary polish round 7).
            if (sadDay) return quietly("title", DiaryQuietWords.title(), "missing");
            if (heavy) return one("title.heavy", DiaryWeekWords.titleHeavy());
            // Somebody was caught and came free again, or it lay in the sick bed: no title that calls it a day like any other.
            avoid = bigDay ? NOTHING_MUCH : NOTHING;
            String said = child ? one("title.ordinary", DiaryWeekWords.titleOrdinaryChild())
                    : about.brief() ? capitals(pick("title.short", lines(DiaryWeekWords.titleShort()), lines(DiaryWeekWords.titleOrdinary())))
                    : one("title.ordinary", DiaryWeekWords.titleOrdinary());
            avoid = NOTHING;
            return said;
        }
        return block == null ? null : one("title", block, switch (moment) {
            case NO_BED -> firstNight ? ONCE_MORE : NOTHING;
            case NEW_JOB -> firstJob ? FIRST_JOB : NOTHING;
            case RAID_LOST -> notOfRaid(true);
            case RAID_WON -> notOfRaid(costlyWin || sadDay);
            default -> NOTHING;
        });
    }
}
