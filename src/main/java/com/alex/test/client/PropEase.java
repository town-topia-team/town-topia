package com.alex.test.client;

import com.alex.test.entity.NpcEntity;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.Arrays;

/**
 * The Teacher's things (and since 12-26 the Golem Sculptor's hammer and chisel) between two of his moves ({@link CookProps}): while the arms ease over into the next move, a thing
 * that move has no use for shrinks away in the fist, a new one grows into it, and one both have (the book, the stick, the
 * lesson's thing) turns from how he held it to how he will. Between two moves that meet in one pose nothing eases. When his
 * moves are over, what he held shrinks away as his arms go down. One per Teacher on screen; render thread only.
 */
final class PropEase {

    /** Ticks a thing takes to go, and to come (the last ones of the blend). */
    private static final float GOES = 4f, COMES = 4f;
    /** He was last drawn longer ago than this (ticks): what he held then is no business of the next move. */
    private static final float SEEN = 3f;
    /** The same for the Sculptor, whose tools stay in his fists from move to move: a lag spike of a second is no reason to let go of them. */
    private static final float SEEN_WORKING = 20f;

    private static final CookPropTracks.Prop[] NOTHING = {};
    private static final int[] NONE = {};
    private static final CookPropTracks.Placed OLD = new CookPropTracks.Placed();
    private static final Vector3f GRIP = new Vector3f();
    private static final Vector3f ORIGIN = new Vector3f();

    /** The running move's things, how far into it (frames) they were last drawn, when (the villager's ticks), and his real item. */
    private CookPropTracks.Prop[] props = NOTHING;
    private float frame, drawnAt = Float.NEGATIVE_INFINITY;
    private ItemStack item = ItemStack.EMPTY;
    private int sequence;
    /** How long ago he may have been drawn last and still hold his things ({@link #SEEN}), and whether they went away since (he walked off). */
    private float seen = SEEN;
    private boolean letGo;

    /** The same of the move before, as it ended on screen; and for each of the running move's things which of those it is (-1: new). */
    private CookPropTracks.Prop[] last = NOTHING;
    private float lastFrame;
    private ItemStack lastItem = ItemStack.EMPTY;
    private int[] was = NONE;

    /** A reader's book ({@link BookHold}): where each of its pieces was last drawn, and where when the running move began. Null for the Teacher. */
    @Nullable private BookHold[] shown, from;

    /** How far the running move's blend in is, 0 to 1, and the ticks into it and of it. */
    private float through = 1f, ticks, blend;

    private PropEase() {}

    static PropEase of(NpcEntity teacher) {
        if (teacher.propEase instanceof PropEase ease) return ease;
        PropEase ease = new PropEase();
        teacher.propEase = ease;
        return ease;
    }

    /** For someone who holds the same tools through all his moves. */
    PropEase working() {
        seen = SEEN_WORKING;
        return this;
    }

    /** The next move is not on his bones yet: whether he still has the last one's things in hand. */
    boolean holds(float now) {
        float since = now - drawnAt;
        return seen > SEEN ? !letGo && since >= 0f && since <= seen : overSize(now) > 0f;
    }

    /** Whether he has this thing in his fist now, or it is just growing there. */
    boolean shows(int model, float now) {
        if (!holds(now)) return false;
        for (int i = 0; i < props.length; i++) if (props[i].model() == model) return comingSize(i) > 0f;
        return false;
    }

    /** His moves are over: what he held goes. */
    void letGo() { letGo = true; }

    /** Before the running move's things are placed: {@code ticks} into it, the first {@code blend} of them easing in. */
    void running(int sequence, CookPropTracks.Prop[] props, float frame, ItemStack item, float ticks, float blend, float now, boolean book) {
        if (sequence != this.sequence || props != this.props) {
            boolean seen = !letGo && now - drawnAt <= this.seen && now >= drawnAt && blend > 1f && ticks < blend;
            last = seen ? this.props : NOTHING;
            lastFrame = this.frame;
            lastItem = this.item;
            from = seen && book ? shown : null;
            was = !seen || book && from == null ? NONE : book ? matchBook(props) : match(props, item);
            shown = book ? new BookHold[props.length] : null;
            this.sequence = sequence;
            this.props = props;
        }
        this.frame = frame;
        this.item = item;
        this.ticks = ticks;
        this.blend = blend;
        through = blend <= 1f ? 1f : Mth.clamp(ticks / blend, 0f, 1f);
        if (through >= 1f) {
            last = NOTHING;
            was = NONE;
        }
        drawnAt = now;
        letGo = false;
    }

    /** For each of {@code next}'s things that shows in its first frame: the shown thing of the last move it goes on as. */
    private int[] match(CookPropTracks.Prop[] next, ItemStack nextItem) {
        int[] from = new int[next.length];
        Arrays.fill(from, -1);
        for (int i = 0; i < next.length; i++) {
            CookPropTracks.Prop prop = next[i];
            prop.at(0f, OLD);
            boolean held = OLD.held;
            if (OLD.size <= 0f || !prop.shows(CookProps.path(nextItem))) continue;
            for (int j = 0; j < last.length && from[i] < 0; j++) {
                CookPropTracks.Prop old = last[j];
                old.at(lastFrame, OLD);
                if (old.model() != prop.model() || OLD.size <= 0f || OLD.held != held || held && old.left() != prop.left()
                        || !old.shows(CookProps.path(lastItem)) || CookProps.isItem(prop.model()) && !ItemStack.isSameItem(lastItem, nextItem)) continue;
                if (prop.on() < 0 ? old.on() >= 0 : old.on() < 0 || from[prop.on()] != old.on()) continue;
                from[i] = j;
            }
        }
        return from;
    }

    /**
     * As {@link #match}, for a reader's book, by where it was really drawn (a move can be broken off while it still blends in).
     * Here a thing may go from a fist to lying in the body's frame, against the chest or in both hands, and back.
     */
    private int[] matchBook(CookPropTracks.Prop[] next) {
        int[] goesOnAs = new int[next.length];
        Arrays.fill(goesOnAs, -1);
        BookHold first = new BookHold();
        for (int i = 0; i < next.length; i++) {
            next[i].at(0f, OLD);
            read(next[i], 0f, OLD, first);
            if (first.size <= 0f) continue;
            for (int j = 0; j < last.length && goesOnAs[i] < 0; j++) {
                CookPropTracks.Prop old = last[j], prop = next[i];
                if (old.model() != prop.model() || from[j] == null || from[j].size <= 0f || !from[j].canBecome(first)) continue;
                if (prop.on() < 0 ? old.on() >= 0 : old.on() < 0 || goesOnAs[prop.on()] != old.on()) continue;
                goesOnAs[i] = j;
            }
        }
        return goesOnAs;
    }

    /** Where {@code prop} is {@code frame} frames in: {@code at} is that, just read off its path. */
    private static void read(CookPropTracks.Prop prop, float frame, CookPropTracks.Placed at, BookHold into) {
        into.x = at.position.x;
        into.y = at.position.y;
        into.z = at.position.z;
        into.turnX = at.turn.x;
        into.turnY = at.turn.y;
        into.turnZ = at.turn.z;
        into.turnW = at.turn.w;
        into.size = at.size;
        into.hand = at.held ? 1f : 0f;
        into.left = prop.left();
        PropGrips grips = prop.grips();
        Vector3f grip = prop.grip();
        into.gripX = grips != null ? grips.at(frame, 0) : grip == null ? 0f : grip.x;
        into.gripY = grips != null ? grips.at(frame, 1) : grip == null ? 0f : grip.y;
        into.gripZ = grips != null ? grips.at(frame, 2) : grip == null ? 0f : grip.z;
    }

    /**
     * Piece {@code i} of a reader's book, {@code at} just read off the running move's path {@code frame} frames in: how it is
     * held now, coming out of where the last move had it. Its size is how big it is drawn. Null for the Teacher's things.
     */
    @Nullable
    BookHold hold(int i, CookPropTracks.Prop prop, float frame, CookPropTracks.Placed at) {
        if (shown == null) return null;
        BookHold now = shown[i] == null ? shown[i] = new BookHold() : shown[i];
        read(prop, frame, at, now);
        if (through < 1f && i < was.length && was[i] >= 0) now.comeFrom(from[was[i]], through);
        else now.size *= comingSize(i);
        return now;
    }

    /** A reader's book as it was drawn last, piece by piece, for {@link #over()}; null for the Teacher's things. */
    @Nullable
    BookHold[] lastHeld() { return shown; }

    /** The same of the move before, for {@link #going()}. */
    @Nullable
    BookHold[] goingHeld() { return from; }

    /** The things of the last move still going; none once they are gone. Their place in {@link #lastFrame()}. */
    CookPropTracks.Prop[] going() {
        return ticks < GOES ? last : NOTHING;
    }

    float lastFrame() { return lastFrame; }

    ItemStack lastItem() { return lastItem; }

    /** How big thing {@code j} of the last move still is, 0 to 1; 0 for one the running move goes on with. */
    float goingSize(int j) {
        for (int i : was) if (i == j) return 0f;
        return Mth.clamp(1f - ticks / GOES, 0f, 1f);
    }

    /** How big thing {@code i} of the running move is already, 0 to 1. */
    float comingSize(int i) {
        return through >= 1f || i < was.length && was[i] >= 0 ? 1f : Mth.clamp((ticks - (blend - COMES)) / COMES, 0f, 1f);
    }

    /** Turns thing {@code i} of the running move, just read off its path, back towards how the last move had it. */
    void ease(int i, CookPropTracks.Placed at) {
        if (through >= 1f || i >= was.length || was[i] < 0) return;
        last[was[i]].at(lastFrame, OLD);
        at.position.lerp(OLD.position, 1f - through);
        at.turn.slerp(turnNear(OLD.turn, at.turn), 1f - through);
        at.size = Mth.lerp(through, OLD.size, at.size);
    }

    /** {@code turn}, or the same turn written the other way when that is nearer {@code to}. */
    private static Quaternionf turnNear(Quaternionf turn, Quaternionf to) {
        return turn.dot(to) < 0f ? turn.set(-turn.x, -turn.y, -turn.z, -turn.w) : turn;
    }

    /** Where on thing {@code i} the fist is closed (its own px; null: at its origin). */
    @Nullable
    Vector3f grip(int i, CookPropTracks.Prop prop) {
        if (through >= 1f || i >= was.length || was[i] < 0) return prop.grip();
        Vector3f from = last[was[i]].grip(), to = prop.grip();
        return GRIP.set(from == null ? ORIGIN : from).lerp(to == null ? ORIGIN : to, through);
    }

    /** After his moves: the things of the last one, and how big they still are, 0 to 1 (0: gone, or he was not drawn at its end). */
    CookPropTracks.Prop[] over() { return props; }

    float overFrame() { return frame; }

    ItemStack overItem() { return item; }

    float overSize(float now) {
        float since = now - drawnAt;
        return since < 0f ? 0f : Mth.clamp(1f - since / GOES, 0f, 1f);
    }
}
