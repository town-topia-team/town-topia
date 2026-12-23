package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.NpcUiInteractionHandler;
import com.alex.test.ui.screen.DiaryTemper;
import com.alex.test.village.social.TalkManner;
import com.alex.test.village.social.TalkMoves;
import com.alex.test.village.social.TalkMoves.Move;
import com.alex.test.village.social.TalkPart;
import com.alex.test.village.social.TalkRoom;
import com.alex.test.village.social.ThoughtIcon;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;

/**
 * One villager acting out his side of a talk: {@link TalkMoves} says which move, {@link TalkPart} when, this one makes him
 * do it, his own way ({@link TalkManner}, {@link TalkMoves.Temper}). Whoever runs the talk tells him each line
 * ({@link #say}, {@link #hear}), calls {@link #tick} every tick while a player may see it, and {@link #rest} when not.
 */
public final class TalkActor {

    /** Turned to the other this far (degrees), he is square enough to begin. */
    private static final float SQUARE = 8f;
    /** The most his first move waits for the turning; {@code faceEntity} takes a quarter of what is left every tick. */
    private static final int MOST_TURN_TICKS = 12;

    private final NpcEntity npc, other;
    private final TalkPart part;
    private final TalkMoves.Temper temper;
    private final Move loop;

    /** {@code npc}'s part in a talk with {@code other}. */
    public TalkActor(NpcEntity npc, NpcEntity other) {
        this.npc = npc;
        this.other = other;
        this.loop = (idHash(npc) & 1) == 0 ? Move.LISTEN_A : Move.LISTEN_B;
        this.part = new TalkPart(loop);
        this.temper = TalkMoves.Temper.of(DiaryTemper.of(npc.personality(), npc.getProfession(), idHash(npc)));
    }

    private static int idHash(NpcEntity npc) {
        return npc.getNpcId() == null ? npc.getId() : npc.getNpcId().hashCode();
    }

    /**
     * His way of moving, for life but for his mood: one who keeps to himself moves small, a chatty one is livelier, a sad
     * one slow like all he does.
     */
    static TalkManner manner(NpcEntity npc, boolean faces) {
        var traits = PersonalityTraits.of(npc.personality());
        return new TalkManner(traits.contains(PersonalityTraits.Trait.KEEPS_TO_THEMSELVES),
                npc.isSad() ? TalkManner.Pace.SLOW
                        : traits.contains(PersonalityTraits.Trait.CHATTY) ? TalkManner.Pace.LIVELY : TalkManner.Pace.NORMAL,
                faces);
    }

    private static final double SEEN_RANGE = 32.0;

    /** Whether a player may see these two talk: near either of them. One answer for both, or one would act while the other stands still. */
    static boolean isSeen(NpcEntity a, NpcEntity b) { return isSeen(a) || isSeen(b); }

    private static boolean isSeen(NpcEntity npc) {
        return npc.level().hasNearbyAlivePlayer(npc.getX(), npc.getY(), npc.getZ(), SEEN_RANGE);
    }

    /** Standing on the spot and doing nothing: free to listen and to react. */
    static boolean isResting(NpcEntity npc) {
        VillagerAnimationState now = npc.getAnimation();
        return now == VillagerAnimationState.IDLE || now == VillagerAnimationState.CHAIR_SIT;
    }

    /** Every tick of a talk: he stands where he is and turns to {@code other}, body and all; on a chair only his head turns. */
    public static void faceEachOther(NpcEntity npc, NpcEntity other) {
        if (npc.isChairSeated()) {
            npc.getLookControl().setLookAt(other, 30f, 30f);
            return;
        }
        // Detailed routes can leave a direct MoveControl waypoint behind: cancelled too, or it turns or moves a speaker.
        npc.getMoveControl().setWantedPosition(npc.getX(), npc.getY(), npc.getZ(), 0);
        npc.holdStillForAnimation();
        NpcUiInteractionHandler.faceEntity(npc, other, true);
    }

    /** Ticks until these two are turned to each other. */
    public static int turnTicks(NpcEntity a, NpcEntity b) {
        return Math.max(turnTicksOf(a, b), turnTicksOf(b, a));
    }

    private static int turnTicksOf(NpcEntity npc, NpcEntity to) {
        if (npc.isChairSeated()) return 0;
        double dx = to.getX() - npc.getX(), dz = to.getZ() - npc.getZ();
        if (dx * dx + dz * dz < 0.0001) return 0;
        float off = Math.abs(Mth.wrapDegrees((float) Math.toDegrees(Mth.atan2(dz, dx)) - 90f - npc.getYRot()));
        return off <= SQUARE ? 0 : Math.min(MOST_TURN_TICKS, (int) Math.ceil(Math.log(SQUARE / off) / Math.log(0.75)));
    }

    /** Nothing before the two are turned to each other. */
    public void waitUntil(long tick) { part.readyAt(tick); }

    /** He holds up a thing for the other to see (a display item); it stays drawn, and his moves suit it (TalkMoves.withThing). */
    static boolean showsThing(NpcEntity npc) { return NpcEntity.isDisplayOnly(npc.getMainHandItem()); }

    /**
     * A line of his own begins.
     *
     * @param move      what goes with it; null: what {@code icon} says
     * @param freeUntil game time of his next own line, or of the end of the talk
     */
    public void say(ThoughtIcon icon, @Nullable Move move, long freeUntil) {
        update();
        npc.talkLineBegins();
        part.speak(move != null ? move : temper.says(icon, TalkMoves.of(icon), npc.getRandom()::nextBoolean), now(), freeUntil);
    }

    /** The other's line begins; {@code freeUntil} as in {@link #say}. */
    public void hear(ThoughtIcon icon, long freeUntil) {
        update();
        part.listen(temper.reacts(icon, TalkMoves.reaction(icon), npc.getRandom()::nextBoolean), now(), freeUntil, other.nextTalkMoveAt());
    }

    public void tick() {
        // A player has his window open: he stands and faces the player, and takes his part up again afterwards.
        if (windowOpen(npc)) {
            part.clear();
            return;
        }
        suit();
        boolean talks = npc.getAnimation().isTalk();
        Move move = part.tick(now(), talks);
        if (move == null) {
            if (talks) npc.keepListening();
        } else if (talks || move.kind() == TalkMoves.Kind.SPEAK || isResting(npc)) {
            npc.playTalk(move, manner(npc, true));
        }
    }

    static boolean windowOpen(NpcEntity npc) {
        return npc.level() instanceof ServerLevel level && npc.uiInteraction().isMenuOpen(npc, level);
    }

    /** His half of a move the two make together: both full size and at one pace, however each of them talks (TalkTouches). */
    void together(Move move) {
        part.together(move, now());
        npc.playTalk(move, new TalkManner(false, TalkManner.Pace.NORMAL, true));
    }

    /** He makes a move, or is about to; listening is none. */
    boolean acts() { return part.acts(); }

    /** He moves from his spot and his part waits; {@code walks}: far enough for his legs to show it. */
    void pause(boolean walks) {
        part.clear();
        if (walks) npc.endTalk();
    }

    /** Lets his arms sink: the talk is over or broken off, or nobody is there to see it. */
    public void rest() {
        part.clear();
        npc.endTalk();
    }

    /** The talk is over: a move he is in the middle of ends by itself, listening stops at once. */
    void finish() {
        part.clear();
        Move move = TalkMoves.of(npc.getAnimation());
        if (move != null && move.kind() == TalkMoves.Kind.LISTEN) npc.endTalk();
    }

    private void update() {
        part.manner(loop, manner(npc, true).pace().speed);
        suit();
    }

    /** What he holds, and how near the other one is, decide which moves he can make. */
    private void suit() {
        part.thing(showsThing(npc));
        part.close(TalkRoom.isClose(Math.hypot(other.getX() - npc.getX(), other.getZ() - npc.getZ())));
        part.mixed(npc.isChairSeated() != other.isChairSeated());
    }

    private long now() { return npc.level().getGameTime(); }
}
