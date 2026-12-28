package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.NpcUiInteractionHandler;
import com.alex.test.entity.merchant.MerchantTalk;
import com.alex.test.entity.visitor.VisitorEntity;
import com.alex.test.village.social.ConversationScript;
import com.alex.test.village.social.MemoryTopic;
import com.alex.test.village.social.TalkMoves;
import com.alex.test.village.social.TalkPart;
import com.alex.test.village.social.ThoughtBubbles;
import com.alex.test.village.social.ThoughtIcon;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.function.BiFunction;

/**
 * Two villagers stand facing each other and exchange thought icons.
 *
 * <p>The exchange itself is decided once, at pairing time, and handed to both
 * sides as the same {@link ConversationScript} — see that class for why. This
 * activity is only the playback head: every {@code lineTicks} it advances to
 * the next line and, when the line belongs to this villager, floats the icon
 * over its head with a villager noise and a move that fits it (TalkMoves, TalkActor). The partner's instance is
 * doing the same thing with the other lines of the same script, so the two read
 * as one conversation without either side having to consult the other.
 *
 * <p>With no script (the pre-existing behaviour, still used if a caller has
 * nothing to say) the two simply alternate noises and talking with their hands
 * on a fixed cadence.
 *
 * <p>When {@code noLimits} is true (conversation triggered during
 * {@link SocializeActivity}) the daily social-action counter is not incremented
 * and happiness can recover up to a higher ceiling — socialising is the
 * primary purpose of that activity.
 */
public final class ConverseActivity extends Activity {

    /** A cancelled Mayor chat shorter than this does not earn its bonus. */
    private static final int MIN_MAYOR_REWARD_TICKS = 60;

    /** How long a spoken icon outlives its turn, so bubbles overlap slightly. */
    private static final int LINE_LINGER_TICKS = 12;

    /**
     * How far apart two villagers may stand and still be talking, horizontally.
     *
     * <p>Measured flat rather than as a straight-line distance, and with a
     * floor as well as a ceiling. A single 3D radius paired a villager with one
     * standing on the step above it, or on the floor below in a two-storey
     * tavern, and the pair then faced each other through the ceiling; and with
     * no floor it paired two that collision had pressed together, which reads
     * as one villager talking to itself. The floor sits just under a block:
     * villagers are 0.6 wide and two on adjacent nav tiles settle about 1.0
     * apart, so anything higher would reject ordinary pairs as they jostle.
     */
    private static final double MIN_PAIR_DIST_SQ = 0.81;  // 0.9 blocks
    private static final double MAX_PAIR_DIST_SQ = 6.25;  // two and a half

    /**
     * The most two partners' feet may differ in height.
     *
     * <p>Under one block, so a pair on the same floor qualifies however their
     * hitboxes happen to be settled, and a pair a step apart does not: the look
     * control would have one craning up at the other, and from the player's
     * side the two bubbles stop reading as a row.
     */
    private static final double MAX_PAIR_HEIGHT = 0.9;

    /**
     * Whether two villagers are standing where a conversation would look like
     * one: on the same level, a block or two apart rather than toe to toe.
     *
     * <p>Failing this rejects where they are, not who they are. Both callers
     * try again later -- {@link SocializeActivity} drifts to another spot in
     * the venue every few hundred ticks, and the Mayor re-approaches.
     */
    public static boolean wellPlaced(NpcEntity a, NpcEntity b) {
        if (a == null || b == null) return false;
        if (Math.abs(a.getY() - b.getY()) > MAX_PAIR_HEIGHT) return false;
        double dx = a.getX() - b.getX();
        double dz = a.getZ() - b.getZ();
        double flat = dx * dx + dz * dz;
        if (flat >= MIN_PAIR_DIST_SQ && flat <= MAX_PAIR_DIST_SQ) return true;
        // Two villagers seated across a table (a little further apart) can
        // talk if each can turn its head to the other and nothing solid is
        // between them. The sight check runs only for this narrow case.
        return flat > MAX_PAIR_DIST_SQ && flat <= SEATED_PAIR_DIST_SQ
                && a.isChairSeated() && b.isChairSeated()
                && withinHeadTurn(a, b) && withinHeadTurn(b, a)
                && a.hasLineOfSight(b);
    }

    /** Two seated villagers talk from up to 3.6 blocks apart: across a 2-wide table, or its diagonal. */
    private static final double SEATED_PAIR_DIST_SQ = 12.96;

    /** Whether a seated villager can turn its head (75 degrees each way) to {@code other}. */
    private static boolean withinHeadTurn(NpcEntity self, NpcEntity other) {
        float yaw = (float) Math.toDegrees(Math.atan2(other.getZ() - self.getZ(), other.getX() - self.getX())) - 90f;
        return Math.abs(net.minecraft.util.Mth.wrapDegrees(yaw - self.yBodyRot)) <= 75f;
    }

    private final NpcEntity partner;
    private final boolean   speaksFirst;
    private final int       duration;
    /** True when this converse was initiated while socialising; skips the daily cap. */
    private final boolean   noLimits;
    /** True only on the ordinary villager's side of a Mayor conversation. */
    private final boolean   mayorConversationReward;
    /** The agreed exchange, or null for the plain gesture-and-noise fallback. */
    @Nullable
    private final ConversationScript script;

    private int     ticks        = 0;
    /** Two tavern guests: ticks until this one's tankard move is over. */
    private int     gestureTimer = 0;
    /** What this villager does with his body in the talk (not while two tavern guests talk with the tankard); null: acted by {@link #acting}. */
    @Nullable private TalkActor self;
    /** The other one, in business only: in a talk of their own he has this activity too. */
    @Nullable private TalkActor other;
    /** The people around, kept by the side that speaks first in a talk of their own. */
    @Nullable private TalkOnlookers onlookers;
    /** The first tick is done: both began to turn to each other. */
    private boolean opened;
    /** Tavern chats (livelier tavern R3): ticks until this listener looks whether the partner is telling a story, then until it reacts. */
    private int     storyCheckIn = 0;
    private int     storyReactIn = 0;
    private boolean rewarded     = false;
    /** Index of the last script line acted on, so each line fires exactly once. */
    private int     lastLine     = -1;
    /** Business plays both sides here: a visiting merchant has no villager brain. */
    @Nullable private BiFunction<Context, Integer, ThoughtIcon> businessLine;
    private boolean playbackPaused;
    @Nullable private ThoughtIcon spokenIcon;
    /** Business acted out with moves of its own; null: the moves every talk has. */
    @Nullable private BusinessActing acting;
    /** When {@link BusinessActing#next} is due, 0 for not. In world time: a sad villager's own is slower than his clips. */
    private long moveOverAt;

    /**
     * A business talk whose two sides act it out instead of making any villager's moves (the Tradesman's sale). It
     * sets the clips of both; this activity only tells it when, and still shows the bubbles.
     */
    public interface BusinessActing {
        /** A line begins, its transaction is done. Returns ticks until {@link #next}; 0: not before the next line. */
        int act(Context ctx, int index, ThoughtIcon icon);

        /** The seller's move is over, or the talk goes on after a break: never a move again, he goes on from there. Returns as {@link #act}. */
        int next(Context ctx);
    }

    /** Reuse scripted playback without leisure rewards or social cooldown changes. */
    public static ConverseActivity business(NpcEntity partner, ConversationScript script,
                                             BiFunction<Context, Integer, ThoughtIcon> onLine) {
        return business(partner, script, onLine, null);
    }

    /** The same, acted out by {@code acting} (null: with the moves every talk has). */
    public static ConverseActivity business(NpcEntity partner, ConversationScript script,
                                             BiFunction<Context, Integer, ThoughtIcon> onLine,
                                             @Nullable BusinessActing acting) {
        ConverseActivity activity = new ConverseActivity(partner, true,
                script.startTick(script.size()) + 1, false, false, script);
        activity.businessLine = java.util.Objects.requireNonNull(onLine);
        activity.acting = acting;
        return activity;
    }

    /** Pause the clock; resuming repeats presentation only, never the line's transaction. */
    public void pausePlayback() {
        playbackPaused = true;
        moveOverAt = 0;
        gestureTimer = 0;
        restActors();
    }

    private void restActors() {
        if (self != null) self.rest();
        if (other != null) other.rest();
    }

    public int currentLine() { return lastLine; }

    public ConverseActivity(NpcEntity partner, boolean speaksFirst, int duration, boolean noLimits) {
        this(partner, speaksFirst, duration, noLimits, false, null);
    }

    public ConverseActivity(NpcEntity partner, boolean speaksFirst, int duration,
                            boolean noLimits, boolean mayorConversationReward) {
        this(partner, speaksFirst, duration, noLimits, mayorConversationReward, null);
    }

    public ConverseActivity(NpcEntity partner, boolean speaksFirst, int duration,
                            boolean noLimits, boolean mayorConversationReward,
                            @Nullable ConversationScript script) {
        this.partner     = partner;
        this.speaksFirst = speaksFirst;
        this.duration    = duration;
        this.noLimits    = noLimits;
        this.mayorConversationReward = mayorConversationReward;
        this.script      = script;
    }

    /** An evening chat (home, tavern, visit): shorter cooldown after it. */
    private boolean eveningChat;
    /** A chat between a visiting guest and its host: longer, finished even past bedtime. */
    private boolean visitChat;
    /** A player is close enough to see it: only then are bubbles, moves and sounds shown. */
    private boolean seen;
    /** Somebody asleep nearby: sounds are kept low. */
    private boolean quiet;

    /** Marks an evening chat, and whether it is a guest-and-host visit chat. */
    public ConverseActivity evening(boolean visit) {
        this.eveningChat = true;
        this.visitChat = visit;
        return this;
    }

    public boolean isVisitChat() { return visitChat; }

    /** Two villagers who already know where they are (housemates, or already talked tonight): no hello wave. */
    private boolean helloWave = true;

    public ConverseActivity noHello() {
        this.helloWave = false;
        return this;
    }

    /** The moments the two touch in this talk, the same object for both sides; null for none. */
    @Nullable private TalkTouches touches;
    /** A line whose move waits for what becomes of a touch in its place, or -1. */
    private int heldLine = -1;
    /** The other one has left the talk (to eat, to bed): this one's talk ends as soon as his running move is over. */
    private boolean alone;

    public ConverseActivity touches(@Nullable TalkTouches both) {
        this.touches = both;
        return this;
    }

    /** Before the line is looked at: the two step up to each other, touch, or step back. */
    private void tickTouches(Context ctx) {
        if (touches == null || self == null || script == null || alone) return;
        if (touches.otherLeft(ctx.npc())) {
            alone = true;
            self.finish();
            if (onlookers != null) onlookers.end(ctx.level().getGameTime());
            return;
        }
        touches.tick(ctx.npc(), self, ticks);
        if (heldLine < 0 || touches.holds(heldLine)) return;
        int line = heldLine;
        heldLine = -1;
        // Nothing came of it: the line's own move, a little late.
        if (!touches.played(line) && seen) actOut(ctx, line, script.line(line).icon());
    }

    /** Nobody is there to talk to any more: his move runs out, no word and no turning, then the talk ends as it always does. */
    private Status endAlone(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (!npc.isChairSeated()) npc.holdStillForAnimation();
        TavernLife.renewInChat(npc, ctx.level().getGameTime());
        if (gestureTimer > 0 && --gestureTimer == 0) npc.setAnimation(VillagerAnimationState.IDLE);
        boolean acts = gestureTimer > 0 || npc.getAnimation().isTalk();
        // A talk with the Mayor counts from so long on: he is not to lose it because the Mayor was called away.
        boolean counts = !mayorConversationReward || ticks + 1 >= MIN_MAYOR_REWARD_TICKS;
        if (++ticks < duration && (acts || !counts)) return Status.RUNNING;
        reward(ctx);
        return Status.DONE;
    }

    /** Whether a touch does for {@code npc}'s own move in line {@code index}, or may yet. */
    private boolean leftToTouch(Context ctx, int index) {
        if (touches == null) return false;
        if (touches.holds(index)) {
            heldLine = index;
            return true;
        }
        return touches.played(index) || touches.answers(ctx.npc(), index);
    }

    /** This side's body in line {@code index} of a talk of their own: his move with a line of his own, or what he does about the other's. */
    private void actOut(Context ctx, int index, ThoughtIcon icon) {
        if (self == null || leftToTouch(ctx, index)) return;
        long until = nextLineOf(ctx, index, speaksFirst);
        if (script.line(index).initiator() == speaksFirst) self.say(icon, greeting(index, icon), until);
        else self.hear(icon, until);
    }

    /**
     * Whether a greeting icon at {@code index} is a real hello or goodbye,
     * worth a wave: the opening pair or the last two lines of a visit chat,
     * or the first line of a chat between villagers who have not seen each
     * other. A greeting in the middle of a chat, or between housemates, is
     * only an ordinary gesture. For the tankard raised by two tavern guests;
     * everyone else waves by TalkMoves.greeting.
     */
    private boolean helloOrGoodbye(int index) {
        if (visitChat) return index <= 1 || index >= script.size() - 2;
        return index == 0 && helloWave;
    }

    @Override
    protected void start(Context ctx) {
        ctx.model().stopMoving();
        if (businessLine != null) return;
        if (partner != null && partner.getNpcId() != null) ctx.brain().onChatWith(partner.getNpcId());
        if (visitChat) {
            ctx.brain().onVisitChat();
            String partnerId = partner != null && partner.getNpcId() != null
                    ? partner.getNpcId().toString().substring(0, 8) : "?";
            ctx.brain().diary().log(String.format("%s VISIT chat with %s topics=%s lines=%d ticks=%d",
                    VillagerDiary.ts(ctx.level()), partnerId,
                    script != null ? String.join(",", script.topics()) : "-",
                    script != null ? script.size() : 0, duration));
        }
    }

    /**
     * Looked at once per line: whether a player can see this chat, and
     * whether anyone nearby sleeps. Chats away from players still run, pay
     * off and cool down; they just show nothing until a player comes close.
     */
    private void refreshAudience(Context ctx) {
        NpcEntity npc = ctx.npc();
        seen = TalkActor.isSeen(npc, partner);
        quiet = seen && EveningActivity.sleeperNear(ctx, npc.blockPosition(), EveningActivity.SLEEPER_QUIET_RADIUS);
    }

    @Override
    protected Status tick(Context ctx) {
        if (partner == null || !partner.isAlive()
                || ctx.npc().distanceToSqr(partner) > 64.0) {
            return Status.DONE;
        }

        open(ctx);
        tickTouches(ctx);
        if (alone) return endAlone(ctx);
        if (businessLine != null) {
            // Detailed routes can leave a direct MoveControl waypoint behind.
            // Cancel it as well as navigation so it cannot turn or move a speaker.
            ctx.npc().getMoveControl().setWantedPosition(ctx.npc().getX(), ctx.npc().getY(), ctx.npc().getZ(), 0);
            ctx.npc().holdStillForAnimation();
            NpcUiInteractionHandler.faceEntity(ctx.npc(), partner, true);
            // A merchant who runs from danger or has his stall to pack is let go: the talk ends as he gets away.
            if (!(partner instanceof VisitorEntity merchant) || merchant.staysForTalk()) {
                partner.getMoveControl().setWantedPosition(partner.getX(), partner.getY(), partner.getZ(), 0);
                partner.holdStillForAnimation();
                NpcUiInteractionHandler.faceEntity(partner, ctx.npc(), true);
            }
            if (playbackPaused) {
                playbackPaused = false;
                refreshAudience(ctx);
                // A greeting already happened: repositioning must not wave again.
                if (acting != null) moveOverAt = dueIn(ctx, acting.next(ctx));
                else if (lastLine >= 0 && spokenIcon != null && spokenIcon != ThoughtIcon.EMOTE_GREETING && seen)
                    presentScriptedLine(ctx, lastLine, spokenIcon);
            }
        } else if (tavernPair(ctx.npc())) {
            ctx.npc().getLookControl().setLookAt(partner, 30f, 30f);
            ctx.npc().showLook();
        } else if (touches == null || !touches.drives(ctx.npc())) {
            TalkActor.faceEachOther(ctx.npc(), partner);
        }

        if (script != null) speakScriptedLine(ctx);
        else                speakAmbient(ctx);
        TavernLife.renewInChat(ctx.npc(), ctx.level().getGameTime());
        tickStoryReaction(ctx);
        tickActors(ctx);

        if (gestureTimer > 0 && --gestureTimer == 0) {
            ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        }
        // Idle: his move ran out while a player had his window open, and nobody was asked how it goes on.
        if (acting != null && lastLine >= 0 && (moveOverAt > 0 && ctx.level().getGameTime() >= moveOverAt
                || ctx.npc().getAnimation() == VillagerAnimationState.IDLE)) {
            moveOverAt = dueIn(ctx, acting.next(ctx));
        }

        if (++ticks >= duration) {
            reward(ctx);
            return Status.DONE;
        }
        return Status.RUNNING;
    }

    /** The first tick, before anyone has turned: who acts what out, and how long the first move waits for the turning. */
    private void open(Context ctx) {
        if (opened) return;
        opened = true;
        if (businessLine == null && speaksFirst) onlookers = new TalkOnlookers();
        if (acting != null) return;
        self = new TalkActor(ctx.npc(), partner);
        if (businessLine != null && !(partner instanceof VisitorEntity)) other = new TalkActor(partner, ctx.npc());
        long square = ctx.level().getGameTime() + TalkActor.turnTicks(ctx.npc(), partner);
        self.waitUntil(square);
        if (other != null) other.waitUntil(square);
    }

    /** Their moves, only while somebody may see them; out of sight both stand or sit still. */
    private void tickActors(Context ctx) {
        if (self != null) {
            if ((seen || touches != null && touches.goesOn()) && !tavernPair(ctx.npc())) {
                if (touches == null || !touches.drives(ctx.npc())) self.tick();
                if (other != null) other.tick();
            } else {
                restActors();
            }
        }
        if (onlookers != null) {
            if (seen) onlookers.tick(ctx.level().getGameTime());
            else onlookers.end(ctx.level().getGameTime());
        }
    }

    /** Game time until which the side {@code initiator} has for its move in line {@code index}. */
    private long nextLineOf(Context ctx, int index, boolean initiator) {
        return ctx.level().getGameTime() + Math.max(0, TalkPart.freeUntil(script, index, initiator, duration) - ticks);
    }

    /** A greeting's move by its place in the talk; null for every other icon: that says itself what goes with it. */
    @Nullable
    private TalkMoves.Move greeting(int index, ThoughtIcon icon) {
        if (icon != ThoughtIcon.EMOTE_GREETING) return null;
        if (businessLine != null) return index * 2 < script.size() ? TalkMoves.Move.TALK_HELLO : TalkMoves.Move.TALK_BYE;
        return TalkMoves.greeting(index, script.size(), visitChat, helloWave);
    }

    /** One tick early: what follows a move is on its way as the next line begins. */
    private static long dueIn(Context ctx, int ticks) {
        return ticks <= 0 ? 0 : ctx.level().getGameTime() + ticks - 1;
    }

    /**
     * Advance the playback head. Both villagers step through the same line
     * indices at the same ticks (pauses included); each acts only on the
     * lines it owns, and the one listening puts its icon away.
     */
    private void speakScriptedLine(Context ctx) {
        int index = script.indexAt(ticks);
        if (index < 0 || index == lastLine || index >= script.size()) return;
        lastLine = index;
        ThoughtIcon icon = businessLine != null ? businessLine.apply(ctx, index) : script.line(index).icon();
        spokenIcon = icon;
        refreshAudience(ctx);
        // Seen or not: a player who comes back into sight in the middle finds the two as they should be.
        if (acting != null) moveOverAt = dueIn(ctx, acting.act(ctx, index, icon));
        if (!seen) return;

        if (onlookers != null) {
            NpcEntity speaker = script.line(index).initiator() == speaksFirst ? ctx.npc() : partner;
            onlookers.line(ctx.level(), ctx.mgr(), ctx.npc(), partner, speaker, icon);
        }
        presentScriptedLine(ctx, index, icon);
    }

    private void presentScriptedLine(Context ctx, int index, ThoughtIcon icon) {
        ConversationScript.Line line = script.line(index);
        if (businessLine == null && line.initiator() != speaksFirst) {
            // The partner's turn: put this icon away so the two take turns
            // instead of talking over each other, and look at the speaker.
            ctx.npc().clearBubble();
            if (businessLine == null) storyCheckIn = 4;   // the speaker picks its gesture on its own tick
            if (!tavernPair(ctx.npc())) actOut(ctx, index, icon);
            return;
        }

        NpcEntity speaker = businessLine != null && !line.initiator() ? partner : ctx.npc();
        if (businessLine != null) {
            NpcEntity listener = speaker == partner ? ctx.npc() : partner;
            listener.clearBubble();
        }
        speaker.showBubble(icon, true, script.lineTicks() + LINE_LINGER_TICKS);
        ThoughtBubbles.huh(speaker, ctx.level(), icon, quiet ? 0.3f : 0.8f);
        if (acting != null) return;
        TalkActor listens = speaker == partner ? self : other;
        if (listens != null) listens.hear(icon, nextLineOf(ctx, index, !line.initiator()));
        // A visiting merchant has his own body and answers with his own clips, whoever sells to him: never a villager's
        // gesture (he would warm his hands at his counter in the evening, VisitorEntity.restClip).
        if (speaker instanceof VisitorEntity merchant) {
            merchant.talk(MerchantTalk.forIcon(icon.id()), ctx.npc(), ItemStack.EMPTY);
            return;
        }
        // Two tavern guests talk with the tankard (12-21 feedback): a hello raises it, every other line picks a tavern gesture.
        if (tavernPair(speaker)) {
            if (icon == ThoughtIcon.EMOTE_GREETING && helloOrGoodbye(index)) {
                speaker.setAnimation(VillagerAnimationState.TAVERN_RAISE);
                gestureTimer = (int) VillagerAnimationState.getDuration(VillagerAnimationState.TAVERN_RAISE);
            } else {
                tavernGesture(speaker);
            }
            return;
        }
        if (businessLine == null) {
            actOut(ctx, index, icon);
            return;
        }
        TalkActor speaks = speaker == partner ? other : self;
        if (speaks != null) speaks.say(icon, greeting(index, icon), nextLineOf(ctx, index, line.initiator()));
    }

    /** The scriptless fallback: alternating noises on a fixed cadence. */
    private void speakAmbient(Context ctx) {
        int phase = ticks % 60;
        if (phase != 0 && phase != 30) return;
        refreshAudience(ctx);
        if (!seen) return;
        boolean tankards = tavernPair(ctx.npc());
        long end = TalkPart.untilEnd(ctx.level().getGameTime() + duration - ticks);
        if (phase != (speaksFirst ? 0 : 30)) {
            if (self != null && !tankards) self.hear(ThoughtIcon.EMOTE_TALKING, Math.min(end, ctx.level().getGameTime() + 30));
            return;
        }

        ctx.level().playSound(null, ctx.npc().getX(), ctx.npc().getY(), ctx.npc().getZ(),
                SoundEvents.VILLAGER_AMBIENT, SoundSource.NEUTRAL, quiet ? 0.3f : 0.8f,
                0.9f + ctx.npc().getRandom().nextFloat() * 0.3f);
        if (tankards) tavernGesture(ctx.npc());
        else if (self != null) self.say(ThoughtIcon.EMOTE_TALKING, null, Math.min(end, ctx.level().getGameTime() + 60));
    }

    /** This villager's own chat (not a trade line) with another guest, both holding the tavern's tankard. */
    private boolean tavernPair(NpcEntity speaker) {
        return businessLine == null && partner != null && speaker != partner
                && TavernLife.isGuest(speaker) && TavernLife.isGuest(partner);
    }

    /**
     * Two tavern guests (both holding the tavern's tankard): every other line is a story, the rest the tankard
     * raised to the friend or a laugh; never an empty-handed talk move.
     */
    private void tavernGesture(NpcEntity speaker) {
        if (gestureTimer > 0) return;
        VillagerAnimationState g = speaker.getRandom().nextInt(TavernLifeBalance.CHAT_STORY_ONE_IN) == 0 ? VillagerAnimationState.TAVERN_STORY
                : speaker.getRandom().nextBoolean() ? VillagerAnimationState.TAVERN_RAISE : VillagerAnimationState.TAVERN_LAUGH;
        speaker.setAnimation(g);
        gestureTimer = (int) VillagerAnimationState.getDuration(g);
    }

    /**
     * Tavern chats (livelier tavern R3): a few ticks after the partner's line, if the partner is telling a story,
     * this listener reacts near the story's end: a laugh 1 time in 3, else a nod. Only for two tavern guests.
     */
    private void tickStoryReaction(Context ctx) {
        if (storyCheckIn > 0 && --storyCheckIn == 0 && partner != null
                && TavernLife.isGuest(ctx.npc()) && TavernLife.isGuest(partner)) {
            if (partner.getAnimation() == VillagerAnimationState.TAVERN_STORY) {
                storyReactIn = TavernLifeBalance.CHAT_REACT_TICKS - 4;
            } else if (gestureTimer == 0 && ctx.npc().getRandom().nextInt(TavernLifeBalance.CHAT_SIP_ONE_IN) == 0) {
                // No story: the listener takes a drink while the friend talks (12-21 feedback: they never drank).
                VillagerAnimationState now = ctx.npc().getAnimation();
                if (now == VillagerAnimationState.IDLE || now == VillagerAnimationState.CHAIR_SIT) {
                    ctx.npc().setAnimation(VillagerAnimationState.TAVERN_SIP);
                    gestureTimer = (int) VillagerAnimationState.getDuration(VillagerAnimationState.TAVERN_SIP);
                }
            }
        }
        if (storyReactIn > 0 && --storyReactIn == 0) {
            NpcEntity npc = ctx.npc();
            VillagerAnimationState now = npc.getAnimation();
            boolean free = now == VillagerAnimationState.IDLE || now == VillagerAnimationState.CHAIR_SIT;
            if (free && gestureTimer == 0 && npc.getRandom().nextInt(TavernLifeBalance.CHAT_LAUGH_ONE_IN) == 0) {
                npc.setAnimation(VillagerAnimationState.TAVERN_LAUGH);
                gestureTimer = (int) VillagerAnimationState.getDuration(VillagerAnimationState.TAVERN_LAUGH);
            } else {
                npc.nod();
            }
        }
    }

    @Override
    public void stop(Context ctx) {
        restActors();
        if (touches != null) touches.leave(ctx.npc());
        if (onlookers != null) onlookers.end(ctx.level().getGameTime());
        ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.npc().clearBubble();
        if (businessLine != null) {
            if (!(partner instanceof VisitorEntity merchant)) partner.setAnimation(VillagerAnimationState.IDLE);
            else if (!merchant.endTalk(ctx.npc())) return;      // another seller has him: the bubble is from their talk
            partner.clearBubble();
            return;
        }
        reward(ctx);
        // Leisure villagers (noLimits) bypass the daily cap, so give them a much
        // longer cooldown to prevent two idling villagers from spamming each other.
        // Evening chats (home, tavern, visits) cool down in 400-900 ticks so a
        // guest and host, or neighbours at the tavern, can talk more than once.
        int cd = eveningChat
                ? 400 + ctx.npc().getRandom().nextInt(501)
                : noLimits
                ? 1200 + ctx.npc().getRandom().nextInt(2400)
                : 400  + ctx.npc().getRandom().nextInt(800);
        ctx.brain().setConversationCooldown(cd);
    }

    @Override
    public String name() { return "converse"; }

    /** Two villagers paired from neighbouring chairs talk from where they sit. */
    @Override
    public boolean keepsChairSeat() { return true; }

    private void reward(Context ctx) {
        if (businessLine != null) return;
        if (rewarded) return;
        if (mayorConversationReward && ticks < MIN_MAYOR_REWARD_TICKS) return;
        rewarded = true;
        String partnerId = partner.getNpcId() != null
                ? partner.getNpcId().toString().substring(0, 8) : "?";
        if (mayorConversationReward) {
            ctx.brain().needs().onMayorConversationComplete(
                    5f + ctx.npc().getRandom().nextInt(6));
            ctx.brain().remember(MemoryTopic.MAYOR_VISIT, ctx.level());
        } else {
            ctx.brain().needs().onConversationComplete(noLimits);
            ctx.brain().remember(MemoryTopic.GOOD_COMPANY, ctx.level());
            if (eveningChat) ctx.brain().onEveningChat();
            if (!noLimits) ctx.brain().recordSocialSuccess();
        }
        if (ctx.npc() != null) {
            String partnerName = partner.givenName() != null ? partner.givenName() : "";
            // Diary polish round 5: NEW for a first meeting, FRIEND for one it talks with most.
            DiaryBook.add(ctx.npc(), ctx.level().getDayTime(), "TALKED", partnerName,
                    DiaryBook.noteChat(ctx.npc(), partnerName));
        }
        ctx.brain().diary().log(String.format("%s converse  with %s%s → happy=%.1f%s",
                VillagerDiary.ts(ctx.level()), partnerId,
                mayorConversationReward ? " (Mayor)"
                        : noLimits ? " (socialising)" : "",
                ctx.brain().needs().wellbeing,
                script == null ? "" : " | " + script.describe()));
    }
}
