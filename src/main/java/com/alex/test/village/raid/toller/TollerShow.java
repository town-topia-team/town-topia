package com.alex.test.village.raid.toller;

/**
 * What one player's screen shows of the Toller. The server's word starts every move the moment it is heard; the player's own
 * blow on the bell is shown at once, without waiting for the server, and taken back if the server never confirms it.
 * Times are the Toller's own ticks on that screen. No Minecraft in here, so it is tested. Used on clients only.
 */
public final class TollerShow {

    /** What the player's own blow does, by what their screen showed. */
    public enum Blow { KNOCK, SHOVE, CLANG, CLANG_PERFECT }

    /** An own CLANG the server has not confirmed after so long (ticks) is taken back. */
    static final double UNCONFIRMED = 30;
    /** A move heard of this late (ticks) is still shown from its start; later it is joined where it is now. */
    static final double LATE = 5;

    private TollerClip clip = TollerClip.IDLE;
    private long began;
    private TollClock.Swing first = TollClock.Swing.PLAIN;
    private double since;

    private TollerClip own;
    private double ownSince;
    private CutOff cutOff;

    /** Part of a toll nobody saw or heard, because an own CLANG that was none was shown over it (ticks of its clip). */
    public record CutOff(TollerClip toll, double from, double to) {}

    private double shoveSince = Double.NEGATIVE_INFINITY;
    private boolean lockedOut;
    /** A blow of his made this player's ears ring: the toll that is on is not theirs to stop. The server says when, and when it is over. */
    private boolean ringing;

    /** What has been heard of the move so far: kept here for whoever makes the sounds. */
    public static final class Heard {
        public String clip = "";
        public double start = Double.NaN, time = -1;
        /** Where the Falling Bell sticks in the ground (null: it does not): there the last blow of all throws its sparks. */
        public net.minecraft.world.phys.Vec3 stuck;
    }

    public final Heard heard = new Heard();

    /** The server's word: he does this since {@code began} (its game time), {@code age} ticks ago by this game's clock. */
    void hear(TollerClip clip, long began, boolean first, double age, double now) {
        hear(clip, began, TollClock.Swing.of(first), age, now);
    }

    void hear(TollerClip clip, long began, TollClock.Swing first, double age, double now) {
        if (clip == this.clip && began == this.began) return;
        boolean confirmed = own != null && clip.isStruck();
        // Its first ticks are the same for both kinds: should the server judge it the other kind, it just goes on.
        if (!confirmed) takeBack();
        if (cutOff != null) cutOff = new CutOff(cutOff.toll, cutOff.from, cutOff.toll.ticks());
        since = confirmed ? ownSince : age > LATE ? now - age : now;
        own = null;
        this.clip = clip;
        this.began = began;
        this.first = first;
        if (clip.isToll()) lockedOut = false;
        else shoveSince = Double.NEGATIVE_INFINITY;
    }

    /** The player here strikes the bell now. */
    public Blow strike(double now) {
        if (!clip().isToll() || lockedOut || ringing) return Blow.KNOCK;
        double elapsed = elapsed(now);
        switch (TollClock.judge(clip.window(), elapsed, first)) {
            case EARLY -> {
                // Still in the air: nobody is near it to shove off, and nothing is spoilt.
                if (clip == TollerClip.CHAIN_FALL) return Blow.KNOCK;
                lockedOut = true;
                shove(now);
                return Blow.SHOVE;
            }
            case PERFECT -> {
                own = TollerClip.CLANG_PERFECT.as(clip.act());
                ownSince = now;
                return Blow.CLANG_PERFECT;
            }
            case IN -> {
                own = TollerClip.CLANG.as(clip.act());
                ownSince = now;
                return Blow.CLANG;
            }
            default -> {
                return Blow.KNOCK;
            }
        }
    }

    /** He shoves somebody off: drawn only while the toll is young enough to be back in it before the opening. */
    void shove(double now) {
        if (clip().isToll() && clip != TollerClip.CHAIN_FALL && TollClock.clipTime(clip.act(), elapsed(now), first) <= clip.act().shoveUntil()) shoveSince = now;
    }

    /** The server judged the player's own blow too early after all: no CLANG, he shoves them off. */
    void notSo(double now) {
        takeBack();
        if (clip == TollerClip.CHAIN_FALL) return;
        lockedOut = true;
        shove(now);
    }

    public void rings(boolean ringing) {
        this.ringing = ringing;
    }

    /** The own CLANG was none: the toll goes on, or has gone on. */
    void takeBack() {
        if (own != null && clip.isToll()) cutOff = new CutOff(clip, TollClock.clipTime(clip.window(), ownSince - since, first), Double.NaN);
        own = null;
    }

    /** What has to be made up for now, once; null: nothing. */
    public CutOff takeCutOff(double now) {
        CutOff cut = cutOff;
        cutOff = null;
        return cut == null || !Double.isNaN(cut.to) ? cut : new CutOff(cut.toll, cut.from, clipTime(now));
    }

    /** Once a tick: an own CLANG that nobody confirmed is taken back. */
    void tick(double now) {
        if (own != null && now - ownSince > UNCONFIRMED) takeBack();
    }

    public TollerClip clip() {
        return own != null ? own : clip;
    }

    /** The server's name for the move on the screen, sent along with a blow. */
    long began() {
        return began;
    }

    public boolean isFirst() {
        return first == TollClock.Swing.FIRST;
    }

    /** Shown by the player's own blow; the server has not said so yet. */
    public boolean isForetold() {
        return own != null;
    }

    /** Ticks since the move on the screen began. */
    double elapsed(double now) {
        return Math.max(0, now - (own != null ? ownSince : since));
    }

    /** The same for the move the server named, whatever CLANG of the player's own is shown over it. */
    double sinceBegan(double now) {
        return Math.max(0, now - since);
    }

    /** Which clip to draw. */
    String drawn(double now) {
        return isShoving(now) ? clip().mixed(TollerClip.SHOVE) : clip().id();
    }

    /** How far into the {@link #drawn} clip (ticks). */
    double drawnTime(double now) {
        return isShoving(now) ? TollerClip.SHOVE_FROM + now - shoveSince : clipTime(now);
    }

    /** How far the move is, whatever is drawn over it. */
    public double clipTime(double now) {
        TollerClip clip = clip();
        double elapsed = elapsed(now);
        return clip.isToll() ? Math.min(clip.ticks(), TollClock.clipTime(clip.window(), elapsed, first)) : clip.at(elapsed);
    }

    private boolean isShoving(double now) {
        return clip().isToll() && now >= shoveSince && now - shoveSince < TollerClip.SHOVE_TICKS - TollerClip.SHOVE_FROM;
    }

    /** Changes whenever another move starts: tells one CLANG from the next. */
    public double startedAt() {
        return own != null ? ownSince : since;
    }
}
