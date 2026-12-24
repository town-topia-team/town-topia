package com.alex.test.entity.merchant;

import com.alex.test.animation.FastController;
import com.alex.test.entity.MiniMerchantPreview;
import com.alex.test.entity.merchant.stall.StallLayout;
import com.alex.test.entity.merchant.stall.StallLayouts;
import net.minecraft.world.entity.LivingEntity;
import com.geckolib.animatable.GeoEntity;
import com.geckolib.animatable.manager.AnimatableManager;
import com.geckolib.animation.AnimationController;
import com.geckolib.animation.state.AnimationPoint;
import com.geckolib.animation.state.AnimationTest;
import com.geckolib.animation.object.PlayState;
import com.geckolib.animation.RawAnimation;
import com.geckolib.model.GeoModel;
import com.geckolib.renderer.base.GeoRenderState;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * A merchant's body controller: standing, walking (the clip sped to his real ground speed, so the feet stay
 * planted), the stall routine (his layout's unpack and pack-up held on their last frame until the phase moves on,
 * hanging his sign, the trading idle, the Mini sitting down on his box and getting up, walking and standing free
 * while his goods are out), a night at the camp ({@link MerchantFigure#restClip}), his answers to a seller (his synced
 * {@link MerchantFigure#talkWord}, never triggered: see {@link TalkWord}) and the clips the server triggers
 * on it: the beats where he stops and the trading beats. The walking beats that play over the walk (they key only
 * arms, head and cane) run on a second controller, {@link #overlay}. Any {@link MerchantFigure}: the test figures and,
 * since project 2 R3, the real merchant.
 *
 * <p>26.3 (GeckoLib 5): GeckoLib 4's speed handler, {@code transitionLength} and {@code forceAnimationReset} come from
 * {@link FastController}, which both tracks are.
 */
public final class MerchantAnimator<T extends LivingEntity & GeoEntity & MerchantFigure> extends FastController<T> {

    public static final String BODY = "body", BEAT = "beat";

    private static final RawAnimation IDLE = RawAnimation.begin().thenLoop("idle");
    private static final RawAnimation WALK = RawAnimation.begin().thenLoop("walk");
    private static final RawAnimation IDLE_FREE = RawAnimation.begin().thenLoop("idle_free");
    private static final RawAnimation WALK_FREE = RawAnimation.begin().thenLoop("walk_free");
    private static final RawAnimation TRADE = RawAnimation.begin().thenLoop("trade_idle");
    private static final RawAnimation SIT_TRADE = RawAnimation.begin().thenPlay("sit_down").thenLoop("trade_idle");
    private static final RawAnimation GET_UP = RawAnimation.begin().thenPlayAndHold("get_up");
    private static final RawAnimation SIGN_UP = RawAnimation.begin().thenPlayAndHold("sign_up");
    private static final RawAnimation SIGN_DOWN = RawAnimation.begin().thenPlayAndHold("sign_down");
    /** One instance per clip name, so asking for the same clip twice never restarts it. */
    private static final Map<String, RawAnimation> HELD = new HashMap<>();
    /** The night clips by {@link MerchantFigure#restClip} name. */
    private static final Map<String, RawAnimation> REST = Map.of(
            "night_sit_down", RawAnimation.begin().thenPlay("night_sit_down").thenLoop("night_sit"),
            "night_sit", RawAnimation.begin().thenLoop("night_sit"),
            "night_sleep_sit", RawAnimation.begin().thenLoop("night_sleep_sit"),
            "night_get_up", RawAnimation.begin().thenPlayAndHold("night_get_up"),
            "night_lie", RawAnimation.begin().thenLoop("night_lie"),
            "night_warm", RawAnimation.begin().thenPlay("night_warm").thenLoop("idle"));

    /** Blend between loops, and out of a triggered clip (none where the display takes over: {@link StallLayouts#blendTicks}). */
    public static final int BLEND_TICKS = 4;
    /** Blend into an answer to a seller: as long as a villager's into his own moves, so the two clips run together. */
    public static final int TALK_JOIN_TICKS = MerchantTalk.JOIN_TICKS;
    /** Vanilla's smoothed leg swing above this counts as walking. */
    private static final float WALK_SWING = 0.03F;
    /** Ticks the walk keeps playing after he stops moving (bumps and new paths drop the speed for a moment). */
    private static final int WALK_GRACE_TICKS = 3;

    /** Ticks without a step before an answer may begin: more than one, his last ones come smoothed out. */
    private static final int STILL_TICKS = 2;

    private int lastMoveTick = Integer.MIN_VALUE / 2, lastStepTick = Integer.MIN_VALUE / 2;
    private double groundSpeed;
    /** The word whose clip was begun here last, that clip, and whether it begins this very frame. */
    private int saidWord = TalkWord.NONE;
    private RawAnimation saying;
    private boolean begins;
    /** The Mini has sat down on his box since he last came to trade: after a clip in between he just sits on. */
    private boolean sat;
    /** How far his answer is drawn ({@link #talkSeconds}). */
    private float talkSeconds = -1f;
    /** The clips the server can trigger on his body, as GeckoLib is handed them ({@link #playsTriggered}). */
    private final Set<RawAnimation> triggered = new HashSet<>();

    @SuppressWarnings("unchecked")
    public MerchantAnimator(T merchant) {
        super(merchant, BODY, BLEND_TICKS, state -> ((MerchantAnimator<T>) state.controller()).animate(state));
        MerchantKind kind = merchant.kind();
        for (String beat : kind.walkBeats())
            if (MiniMerchantPreview.STOP_BEATS.containsKey(beat)) triggerable(beat);
        for (String beat : kind.tradeBeats()) triggerable(beat);
        // tidying (any layout's nudge), the coin flip and the auction calls: played on his body like a trading beat
        java.util.List<String> more = new java.util.ArrayList<>(kind.tidyBeats());
        for (var l : StallLayouts.of(kind)) {
            java.util.List<String> vs = l.variants().isEmpty() ? java.util.Collections.singletonList(null) : l.variants();
            for (String v : vs) {
                String n = StallLayouts.tidyNudgeClip(l, v);
                if (n != null) more.add(n);
            }
        }
        more.addAll(kind.coinClips());
        more.addAll(kind.auctionClips());
        for (String clip : more) triggerable(clip);
        setAnimationSpeedHandler(m -> getCurrentRawAnimation() == WALK || getCurrentRawAnimation() == WALK_FREE
                ? m.kind().animSpeed(groundSpeed) : 1.0);
    }

    /** A clip the server can trigger on his body, played once. */
    private void triggerable(String clip) {
        RawAnimation play = RawAnimation.begin().thenPlay(clip);
        triggered.add(play);
        triggerableAnim(clip, play);
    }

    /** The walking beats, over the walk; nothing plays on it between beats. */
    public static <T extends LivingEntity & GeoEntity & MerchantFigure> AnimationController<T> overlay(T merchant) {
        FastController<T> c = new FastController<>(merchant, BEAT, BLEND_TICKS, state -> PlayState.STOP);
        for (String beat : merchant.kind().walkBeats())
            if (MiniMerchantPreview.OVERLAY_BEATS.contains(beat)) c.triggerableAnim(beat, RawAnimation.begin().thenPlay(beat));
        return c;
    }

    private PlayState animate(AnimationTest<T> state) {
        T m = state.animatable();
        if (m.phase() != StallRoutine.Phase.TRADING) sat = false;
        else if (getCurrentRawAnimation() == SIT_TRADE && getCurrentAnimation() != null
                && getCurrentAnimation().animation().name().equals(clipName(TRADE))) sat = true;
        begins = false;
        RawAnimation want = clipFor(m);
        if (want != getCurrentRawAnimation() || begins) {
            transitionLength(StallLayouts.blendTicks(clipName(getCurrentRawAnimation()), clipName(want),
                    want == saying ? TALK_JOIN_TICKS : BLEND_TICKS));
            if (begins) forceAnimationReset();                     // the same answer twice running plays twice
            setAnimation(want);
        }
        return PlayState.CONTINUE;
    }

    /**
     * His answer to a seller, held on its last frame until the server ends it; null for none. One that was cut (he
     * walked off, a coin flip took his body) or came too late is not taken up again.
     */
    private RawAnimation talkClip(T m) {
        int word = m.talkWord();
        boolean playing = saying != null && word == saidWord && getCurrentRawAnimation() == saying;
        String clip = word == TalkWord.NONE || word == saidWord && !playing ? null : TalkWord.clip(word, m.kind(), m.phase(),
                m.layout() != null && m.layout() != StallLayouts.FALLBACK, sat, stepping(m), playing, m.talkAge());
        if (clip == null) {
            saying = null;
        } else if (!playing) {
            saidWord = word;
            saying = held(clip);
            begins = true;
        }
        return saying;
    }

    /**
     * Took a step just now. Not {@link #walking}: his legs swing on for some ticks after a seller stopped him, and his
     * first hello would be too old by then.
     */
    private boolean stepping(T m) {
        double dx = m.getX() - m.xo, dz = m.getZ() - m.zo;
        if (dx * dx + dz * dz > 0.005 * 0.005) lastStepTick = m.tickCount;
        return m.tickCount - lastStepTick < STILL_TICKS;
    }

    private RawAnimation clipFor(T m) {
        String rest = m.restClip();
        if (rest != null && REST.containsKey(rest)) return REST.get(rest);
        RawAnimation talk = talkClip(m);
        if (talk != null) return talk;
        StallLayout layout = m.layout();
        boolean free = layout != null && layout != StallLayouts.FALLBACK;       // his goods are out, his back is light
        return switch (m.phase()) {
            case UNPACK -> held(StallLayouts.unpackClip(orFallback(layout), m.variant()));
            case PACK_UP -> held(StallLayouts.packClip(orFallback(layout), m.variant()));
            case SIGN_UP -> SIGN_UP;
            case SIGN_DOWN -> SIGN_DOWN;
            case TRADING -> m.seated() ? (sat && getCurrentRawAnimation() != SIT_TRADE ? TRADE : SIT_TRADE)
                    : m.kind().riseTicks() > 0 ? IDLE : TRADE;
            case RISE -> GET_UP;
            case WANDER, RETURN, CLOSING -> walking(m) ? (free ? WALK_FREE : WALK) : (free ? IDLE_FREE : IDLE);
            default -> walking(m) ? WALK : IDLE;
        };
    }

    private static StallLayout orFallback(StallLayout l) { return l == null ? StallLayouts.FALLBACK : l; }

    private static RawAnimation held(String clip) {
        synchronized (HELD) {
            return HELD.computeIfAbsent(clip, c -> RawAnimation.begin().thenPlayAndHold(c));
        }
    }

    /** The first clip of a raw animation, or null. */
    private static String clipName(RawAnimation raw) {
        return raw == null || raw.getAnimationStages().isEmpty() ? null : raw.getAnimationStages().get(0).animationName();
    }

    /** Walking by what the client sees: moved this tick or the leg swing, kept a few ticks; also his speed (blocks/s). */
    private boolean walking(T m) {
        double dx = m.getX() - m.xo, dz = m.getZ() - m.zo;
        double perTick = Math.sqrt(dx * dx + dz * dz);
        if (perTick > 0.005 || m.walkAnimation.speed() > WALK_SWING) {
            lastMoveTick = m.tickCount;
            groundSpeed += (perTick * 20 - groundSpeed) * 0.3;
        }
        return m.tickCount - lastMoveTick <= WALK_GRACE_TICKS;
    }

    /** Whether a body controller plays an answer to a seller, or holds its last frame. */
    public static boolean answering(AnimationController<?> c) {
        String clip = c == null ? null : clipName(c.getCurrentRawAnimation());
        return clip != null && clip.startsWith(MerchantTalk.CLIP_PREFIX);
    }

    /**
     * After the clips are worked out: notes how far his answer is, for what he has in his hand ({@link DealHand}).
     * GeckoLib 5 has no posing step of a track's own to hang this on; the frame's check of the track is where its clip
     * moves on, and it keeps the clip's time in seconds.
     */
    @Override
    protected boolean checkControllerState(T animatable, GeoRenderState renderState, AnimatableManager<T> manager, GeoModel<T> geoModel) {
        boolean animating = super.checkControllerState(animatable, renderState, manager, geoModel);
        AnimationPoint point = getCurrentAnimation();
        boolean runs = saying != null && getCurrentRawAnimation() == saying && point != null && getAnimationState() == State.RUNNING;
        // PORT-CHECK: GeckoLib 4 paused a held clip at its end, which ended the answer here. GeckoLib 5 is taken to
        // stop the clip's time at the clip's length instead (or to pause, which reads as not running): check that
        // the good leaves his hand when an answer is over and he holds its last frame.
        talkSeconds = runs && point.animTime() < point.animation().length() ? (float) point.animTime() : -1f;
        return animating;
    }

    /** The answer whose clip runs in this frame; null while none does, and while one blends in or holds its end. */
    public MerchantTalk talkNow() { return talkSeconds < 0f ? null : TalkWord.talk(saidWord); }

    /** Seconds into the clip of {@link #talkNow}, as drawn in this frame. */
    public float talkSeconds() { return talkSeconds; }

    /** The beat a controller is playing, or null. */
    public static String playingBeat(AnimationController<?> c) {
        if (c == null || c.getCurrentAnimationPoint() == null || !playsTriggered(c)) return null;
        return clipName(c.getCurrentRawAnimation());        // a beat is one clip, so this is the clip on screen
    }

    /**
     * Whether the clip on one of a merchant's two tracks is one the server triggered, and not over. His body knows
     * its triggered clips ({@link #triggered}) and gets another clip from {@link #animate} as soon as one ends; on
     * the beat track every clip is a triggered one, and that track stops when it ends.
     */
    // PORT-CHECK: stands in for GeckoLib 4's isPlayingTriggeredAnimation(), which was not seen in GeckoLib 5. Check
    // in game that what a beat shows and hides (coin, cane, auction calls) comes and goes with the beat.
    private static boolean playsTriggered(AnimationController<?> c) {
        RawAnimation raw = c.getCurrentRawAnimation();
        if (raw == null || c.getPlayState() == PlayState.STOP) return false;
        return !(c instanceof MerchantAnimator<?> body) || body.triggered.contains(raw);
    }
}
