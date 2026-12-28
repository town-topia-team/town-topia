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
    private boolean first;
    private double since;

    private TollerClip own;
    private double ownSince;

    private double shoveSince = Double.NEGATIVE_INFINITY;
    private boolean lockedOut;

    /** What has been heard of the move so far: kept here for whoever makes the sounds. */
    public static final class Heard {
        public String clip = "";
        public double start = Double.NaN, time = -1;
    }

    public final Heard heard = new Heard();

    /** The server's word: he does this since {@code began} (its game time), {@code age} ticks ago by this game's clock. */
    void hear(TollerClip clip, long began, boolean first, double age, double now) {
        if (clip == this.clip && began == this.began) return;
        boolean confirmed = own != null && clip.isStruck();
        // Its first ticks are the same for both kinds: should the server judge it the other kind, it just goes on.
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
        if (!clip().isToll() || lockedOut) return Blow.KNOCK;
        double elapsed = elapsed(now);
        switch (TollClock.judge(elapsed, first)) {
            case EARLY -> {
                lockedOut = true;
                shove(now);
                return Blow.SHOVE;
            }
            case PERFECT -> {
                own = TollerClip.CLANG_PERFECT;
                ownSince = now;
                return Blow.CLANG_PERFECT;
            }
            case IN -> {
                own = TollerClip.CLANG;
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
        if (clip().isToll() && TollClock.clipTime(elapsed(now), first) <= TollerMath.SHOVE_UNTIL) shoveSince = now;
    }

    /** The server judged the player's own blow too early after all: no CLANG, he shoves them off. */
    void notSo(double now) {
        own = null;
        lockedOut = true;
        shove(now);
    }

    /** Once a tick: an own CLANG that nobody confirmed is taken back. */
    void tick(double now) {
        if (own != null && now - ownSince > UNCONFIRMED) own = null;
    }

    public TollerClip clip() {
        return own != null ? own : clip;
    }

    /** The server's name for the move on the screen, sent along with a blow. */
    long began() {
        return began;
    }

    public boolean isFirst() {
        return first;
    }

    /** Shown by the player's own blow; the server has not said so yet. */
    public boolean isForetold() {
        return own != null;
    }

    /** Ticks since the move on the screen began. */
    double elapsed(double now) {
        return Math.max(0, now - (own != null ? ownSince : since));
    }

    /** Which clip to draw. */
    String drawn(double now) {
        return isShoving(now) ? TollerClip.SHOVE : clip().id();
    }

    /** How far into the {@link #drawn} clip (ticks). */
    double drawnTime(double now) {
        return isShoving(now) ? TollerClip.SHOVE_FROM + now - shoveSince : clipTime(now);
    }

    /** How far the move is, whatever is drawn over it. */
    public double clipTime(double now) {
        TollerClip clip = clip();
        double elapsed = elapsed(now);
        if (clip.isToll()) elapsed = TollClock.clipTime(elapsed, first);
        return clip.loops() ? elapsed % clip.ticks() : Math.min(clip.ticks(), elapsed);
    }

    private boolean isShoving(double now) {
        return clip().isToll() && now >= shoveSince && now - shoveSince < TollerClip.SHOVE_TICKS - TollerClip.SHOVE_FROM;
    }

    /** Changes whenever another move starts: tells one CLANG from the next. */
    public double startedAt() {
        return own != null ? ownSince : since;
    }
}
