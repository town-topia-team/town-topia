package com.alex.test.village.raid.toller;

/** What the Toller's body is doing, chosen by the server. The clips are made by tools/toller (never edited by hand). */
public enum TollerClip {
    IDLE("idle", TollerAct.ONE, 80, true),
    TOLL("toll", TollerAct.ONE, TollerAct.ONE.length(), false),
    CLANG("clang", TollerAct.ONE, 60, false),
    CLANG_PERFECT("clang_perfect", TollerAct.ONE, 100, false),
    WALK("walk", TollerAct.ONE, TollerAct.ONE.drawn(2), true),
    SINK("sink", TollerAct.ONE, TollerAct.ONE.drawn(3), false),
    RISE("rise", TollerAct.ONE, TollerAct.ONE.drawn(3), false),
    /** Out of the ground for the first time. */
    CLIMB("climb", TollerAct.ONE, TollerAct.ONE.drawn(6), false),
    /** The fourth wrong note: down on one knee, a last look at who struck it, and the ground takes him. */
    BEATEN("beaten", TollerAct.ONE, TollerAct.ONE.drawn(5), false),
    /** Half the way is his: one toll nobody can stop, and he laughs. */
    WON("won", TollerAct.ONE, TollerAct.ONE.drawn(5), false),
    /** The staff drawn back over his shoulder, then swept through before him ({@link TollerBlows#FALLS}). */
    STRIKE("strike", TollerAct.ONE, TollerAct.ONE.drawn(2), false),
    /** A finger taps the bell, and a pale ring flies from it. */
    BOLT("bolt", TollerAct.ONE, TollerAct.ONE.drawn(2), false),
    /** The other toll: he strikes the staff on the ground first, and if nobody stops him a ring runs out from it ({@link TollerWave}). */
    WAVE("wave", TollerAct.ONE, TollerAct.ONE.length(), false),

    /** Act two begins: the fourth wrong note tears the bell off his staff, and he goes on with it on its chain. */
    TEAR("tear", TollerAct.TWO, TollerAct.TWO.beats(4), false),
    /** The same without a fourth wrong note: halfway he tears it off himself. */
    TEAR_OWN("tear_own", TollerAct.TWO, TollerAct.TWO.beats(4), false),
    CHAIN_IDLE("chain_idle", IDLE, TollerAct.TWO.beats(4), true),
    CHAIN_WALK("chain_walk", WALK, TollerAct.TWO.beats(2), true),
    /** Both tolls on the chain: it hangs still before him, at knee height, from two to three beats in. */
    CHAIN_TOLL("chain_toll", TOLL, TollerAct.TWO.length(), false),
    CHAIN_WAVE("chain_wave", WAVE, TollerAct.TWO.length(), false),
    CHAIN_CLANG("chain_clang", CLANG, TollerAct.TWO.beats(3), false),
    CHAIN_CLANG_PERFECT("chain_clang_perfect", CLANG_PERFECT, TollerAct.TWO.beats(5), false),
    /** His blows with the bell on its chain ({@link TollerChainBlows}): once round him, straight ahead, and the ring for those out of reach. */
    CHAIN_SWEEP("chain_sweep", STRIKE, TollerAct.TWO.beats(3), false),
    CHAIN_SLAM("chain_slam", STRIKE, TollerAct.TWO.beats(3), false),
    CHAIN_BOLT("chain_bolt", BOLT, TollerAct.TWO.beats(3), false),
    /** The bell thrown high on its chain; it falls where somebody stood, and sticks ({@link TollerFall}). */
    CHAIN_FALL("chain_fall", TollerAct.TWO, TollerAct.TWO.beats(TollerFall.BEATS), false),
    /** The bell flung straight at somebody, who is hauled to his feet; he goes under the ground, and bursts out behind somebody ({@link TollerCatch}). */
    CHAIN_CATCH("chain_catch", TollerAct.TWO, TollerAct.TWO.beats(TollerCatch.BEATS), false),
    CHAIN_BELOW("chain_below", TollerAct.TWO, TollerAct.TWO.beats(TollerCatch.UNDER_BEATS), false),
    CHAIN_BURST("chain_burst", TollerAct.TWO, TollerAct.TWO.beats(TollerCatch.BURST_BEATS), false),
    CHAIN_SINK("chain_sink", SINK, TollerAct.TWO.beats(3), false),
    CHAIN_RISE("chain_rise", RISE, TollerAct.TWO.beats(3), false),
    /** The last wrong note: the bell bursts, and he kneels with the empty chain in his hands. */
    CHAIN_BEATEN("chain_beaten", BEATEN, TollerAct.TWO.beats(7), false),
    /** The bell goes round over his head and down before him. */
    CHAIN_WON("chain_won", WON, TollerAct.TWO.beats(7), false),

    // New ones only down here: the number of a clip goes over the line.
    /** The two later tolls. A finger at his teeth and no note: at the end his hand closes on the bell, and nobody hears a thing. */
    HUSH("hush", TollerAct.ONE, TollerAct.ONE.length(), false),
    /** The staff pressed into the soil: at the end dead hands come up. */
    GRAVE("grave", TollerAct.ONE, TollerAct.ONE.length(), false),
    CHAIN_HUSH("chain_hush", HUSH, TollerAct.TWO.length(), false),
    /** Without a staff it is the bell itself that he presses into the ground. */
    CHAIN_GRAVE("chain_grave", GRAVE, TollerAct.TWO.length(), false),

    /** Act three, at the village's bell: he tolls that one with his own. Each stands for one of act two ({@link #second}). */
    THIRD_IDLE("third_idle", 4, true, CHAIN_IDLE),
    THIRD_WALK("third_walk", 2, true, CHAIN_WALK),
    THIRD_TOLL("third_toll", 4, false, CHAIN_TOLL),
    THIRD_CLANG("third_clang", 3, false, CHAIN_CLANG),
    THIRD_CLANG_PERFECT("third_clang_perfect", 5, false, CHAIN_CLANG_PERFECT),
    THIRD_SWEEP("third_sweep", 3, false, CHAIN_SWEEP),
    THIRD_SLAM("third_slam", 3, false, CHAIN_SLAM),
    THIRD_BOLT("third_bolt", 3, false, CHAIN_BOLT),
    THIRD_SINK("third_sink", 3, false, CHAIN_SINK),
    THIRD_RISE("third_rise", 3, false, CHAIN_RISE),
    /** The tenth toll that rang. */
    THIRD_WON("third_won", 7, false, CHAIN_WON),
    /** Brought to no health: down on his knees, and there he stays until the village's bell rings; then his own bursts ({@link #BURSTS}). */
    THIRD_KNEEL("third_kneel", TollerAct.THREE, TollerAct.THREE.beats(5), false),
    THIRD_KNELT("third_knelt", TollerAct.THREE, TollerAct.THREE.beats(8), true),
    THIRD_SHATTER("third_shatter", TollerAct.THREE, TollerAct.THREE.beats(10), false);

    /** So far into {@link #THIRD_SHATTER} his bell bursts. */
    public static final int BURSTS = 48;

    /** So far into either tearing off his staff stands by itself. */
    public static final int STAFF_LEFT = 17;

    /** The shove is laid over the start of a toll and never chosen on its own: the toll goes on under it. */
    static final String SHOVE = "shove";
    static final int SHOVE_TICKS = 20;
    /** Its wind-up is left out: the player it is meant for is already flying. */
    static final int SHOVE_FROM = 4;
    /** The walk is mixed out of these by how fast he goes and whether something hangs low over him. */
    static final String TREAD = "tread", DUCK = "duck", DUCK_TREAD = "duck_tread";
    /** Act two's own ones are called so. */
    private static final String SECOND = "chain_", THIRD = "third_";

    private static final TollerClip[] ALL = values();

    // Act one's moves were made for 60 beats a minute and are played to 50. What has to be seen coming keeps its own speed: the
    // opening, the start of a CLANG, a blow before it falls. The rest takes the time up to the next beat. Going under and coming
    // up, climbing out and the end stay as they are: whole beats, or nothing follows them.
    static {
        for (TollerClip clip : ALL) {
            if (clip.act != TollerAct.ONE) continue;
            if (clip.isToll()) clip.tempo = TollerAct.ONE.tempo();
            else if (clip.loop) clip.tempo = new TollerTempo(0, 0, TollerAct.ONE.beats(4), TollerAct.ONE.drawn(4));
        }
        CLANG.tempo = new TollerTempo(0, 0, 12, 12, TollerAct.ONE.beats(3), CLANG.ticks);
        CLANG_PERFECT.tempo = new TollerTempo(0, 0, 12, 12, TollerAct.ONE.beats(5), CLANG_PERFECT.ticks);
        WON.tempo = new TollerTempo(0, 0, TollerAct.ONE.beats(3), TollerAct.ONE.drawn(3));
        STRIKE.tempo = BOLT.tempo = new TollerTempo(0, 0, TollerBlows.FALLS, TollerBlows.FALLS, TollerAct.ONE.beats(2), TollerAct.ONE.drawn(2));
    }

    private final String id;
    private final TollerClip kin, second;
    private final TollerAct act;
    private final int ticks;
    private final boolean loop;
    private TollerTempo tempo = TollerTempo.PLAIN;

    TollerClip(String id, TollerAct act, int ticks, boolean loop) {
        this.id = id;
        this.kin = this;
        this.second = this;
        this.act = act;
        this.ticks = ticks;
        this.loop = loop;
    }

    /** What act two has in place of {@code kin}. */
    TollerClip(String id, TollerClip kin, int ticks, boolean loop) {
        this.id = id;
        this.kin = kin;
        this.second = this;
        this.act = TollerAct.TWO;
        this.ticks = ticks;
        this.loop = loop;
    }

    /** What act three has in place of {@code second}, so many beats long. */
    TollerClip(String id, int beats, boolean loop, TollerClip second) {
        this.id = id;
        this.kin = second.kin;
        this.second = second;
        this.act = TollerAct.THREE;
        this.ticks = TollerAct.THREE.beats(beats);
        this.loop = loop;
    }

    /** At the end, on his knees: the bell is out of his hand, and nothing he does can hurt any more. */
    public boolean isKnelt() {
        return this == THIRD_KNEEL || this == THIRD_KNELT || this == THIRD_SHATTER;
    }

    /** The move of act two this one of act three stands for; else itself. For blows, which are two moves with one {@link #kin}. */
    public TollerClip second() {
        return second;
    }

    /** The move of act one this one stands for; itself when it is one, or has none. The rules are the same for both: ask by this. */
    public TollerClip kin() {
        return kin;
    }

    /** The same move as he does it in that act; itself when that act has none of its own. */
    TollerClip as(TollerAct act) {
        if (this.act == act) return this;
        for (TollerClip clip : ALL) if (clip.act == act && clip.second == this) return clip;
        for (TollerClip clip : ALL) if (clip.kin == kin && clip.act == act) return clip;
        return this;
    }

    /** One of the walk's three others, by its name in act one. */
    String mixed(String name) {
        return act == TollerAct.ONE ? name : (act == TollerAct.TWO ? SECOND : THIRD) + name;
    }

    public String id() {
        return id;
    }

    /** Whose beat it keeps. */
    public TollerAct act() {
        return act;
    }

    /** How long its clip is. How long the move takes is {@link #lasts}. */
    public int ticks() {
        return ticks;
    }

    /** Ticks from its beginning to its end, for a loop once round; a toll's swing ({@link TollClock.Swing}) comes on top. */
    public int lasts() {
        return (int) Math.round(tempo.real(ticks));
    }

    /** How far the clip is so long after the move began. For a toll ask {@link TollClock}, which knows its swing. */
    public double at(double elapsed) {
        return loop ? tempo.clip(elapsed % lasts()) : Math.min(ticks, tempo.clip(elapsed));
    }

    /** So long after its beginning the clip is that far. */
    public double after(double clipTime) {
        return tempo.real(clipTime);
    }

    public boolean loops() {
        return loop;
    }

    /** His bell was struck and he is reeling. */
    public boolean isStruck() {
        return kin == CLANG || kin == CLANG_PERFECT || kin == BEATEN || this == TEAR;
    }

    /** The bell comes off his staff. */
    public boolean isTear() {
        return this == TEAR || this == TEAR_OWN;
    }

    /** So far into it the bell is off and the crook split. */
    public int splits() {
        return this == TEAR_OWN ? 26 : 8;
    }

    /** That toll nobody can stop sounds so far into {@link #WON}. */
    public int wonRings() {
        return act.drawn(act == TollerAct.THREE ? 3 : 2);
    }

    /** Beaten, he looks up at who struck it from here on, and until {@link #lastLookEnds}. */
    int lastLook() {
        return act.isChained() ? 53 : 42;
    }

    int lastLookEnds() {
        return act.isChained() ? 73 : 62;
    }

    /** The bell is open to a blow for a while of it, and one then stops him: one of his tolls, or the Falling Bell. */
    public boolean isToll() {
        return kin == TOLL || kin == WAVE || kin == HUSH || kin == GRAVE || this == CHAIN_FALL;
    }

    /** When it is open to one. */
    TollerWindow window() {
        return this == CHAIN_FALL ? TollerFall.WINDOW : act;
    }

    /** He is going into the ground or coming out of it: nobody reaches the bell. */
    public boolean isInGround() {
        return kin == SINK || kin == RISE || this == CLIMB || this == CHAIN_BELOW || this == CHAIN_BURST;
    }

    static TollerClip byIndex(int index) {
        return index >= 0 && index < ALL.length ? ALL[index] : IDLE;
    }
}
