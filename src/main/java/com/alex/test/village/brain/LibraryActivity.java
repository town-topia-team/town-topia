package com.alex.test.village.brain;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.NavNode;
import com.alex.test.village.VillageChairs;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.LibraryBuilding;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;

import static com.alex.test.animation.VillagerAnimationState.*;

/**
 * An evening visit to the library, a small story: the villager looks along a shelf (now and then the wrong book first),
 * takes a book, carries it to a free chair or turns round and reads standing there, reads and lives in what it reads,
 * shuts it, takes it back to a shelf, and leaves. Which moves there are and how long they last: {@link LibraryMoves}; what
 * a reader does with the open book: {@link BookReader}.
 *
 * <ul>
 *   <li>{@link LibraryPlan.Action#READ}: as above. BROWSE looks along a shelf or two more first, when the evening is long
 *       enough. SIT_OBSERVE soon looks up out of its book and round the room.</li>
 *   <li>No free place at a shelf: straight to a chair, the book out of the pocket.</li>
 *   <li>Every tick with the book open pays intelligence ({@link VillagerBrain#onLibraryReadingTick}). It stops early enough
 *       to put the book back within its stay; anything urgent ends the visit at once, and the book is gone with it (it is
 *       only drawn, never an item).</li>
 *   <li>Two on neighbouring chairs now and then look into one book, if it is a funny one, and who laughs out loud may get a "shh".</li>
 *   <li>When a reader does something else than read, and when its book gets to it, the room decides ({@link LibraryRoom}).</li>
 * </ul>
 *
 * <p>Chairs use the shared {@link VillageChairs} claims; standing spots have claims of their own here, so two villagers
 * never share one. Only chairs that do not face a wall and have a bookshelf within the seated head's turning range are used.
 * While a move plays, body and head point straight ahead on the server: the clip alone moves them.
 */
public final class LibraryActivity extends Activity {

    /** How far a shelf may be from a chair and still be "in view". */
    private static final double SHELF_VIEW_RADIUS_SQ = 36.0;
    /** A seated head turns up to 75 degrees; keep shelves a little inside that. */
    private static final double SHELF_VIEW_MIN_DOT = Math.cos(Math.toRadians(70));
    private static final double SIT_REACH_SQ = 4.0;
    private static final int    MAX_WALK_FAILURES = 2;
    private static final int    SPOT_CLAIM_TIMEOUT_TICKS = 40;
    /** Reading ticks for 0.5 intelligence: extras at the shelf only when these still fit. */
    private static final int    ENOUGH_READING = 25 * ReadingLedger.TICKS_PER_AWARD;
    /** Whoever has no book any more leaves this long before its time, and nobody comes back for so little ({@link VillagerBrain}). */
    static final int GOING_SOON = 200;
    /** A walk between shelf and chair until it is known how long this one takes. */
    private static final int    USUAL_WALK = 60;
    /** Up to here even the shortest stay is long enough for the way to a chair and back (LibraryMovesTest). */
    private static final int    FAR_WALK = 80;
    /** Too little time for a book: it only looks along the shelf. */
    private static final int    LEAST_READING = 160;
    /** Degrees a tick it turns to the shelf or the room, and blocks a tick it steps to the middle of its tile. */
    private static final float  TURN_SPEED = 30f;
    private static final double CENTRE_SPEED = 0.06, CENTRE_RANGE = 1.0;
    /** Somebody this near is disturbed by a laugh or a bang. */
    private static final double SHH_RANGE_SQ = 36.0;
    /** The same villager does not burst out laughing again for two minutes, in a visit begun anew neither. */
    private static final int    LAUGH_AGAIN = 2_400;

    private enum Step {
        /** Walking to a shelf, for a book or with one to put back. */
        TO_SHELF,
        /** Looking, the wrong book, taking one. */
        AT_SHELF,
        /** Book in hand to the chair, or with an empty hand when it brings its own. */
        TO_CHAIR,
        /** Standing with the book, turning round to the room. */
        TURNING,
        READING,
        /** Shutting the book. */
        SHUTTING,
        /** Back at the shelf, the book still in hand. */
        TURNING_BACK, PUTTING,
        /** The book is back and there is a moment left. */
        OVER
    }

    /** A shelf within reach of a standing place: which way, and whether there are books at its feet and at its head. */
    private record Shelf(Direction side, boolean low, boolean high) {}

    private final LibraryBuilding library;
    private final LibraryPlan.Action action;
    private final LibraryMoves.Kind kind;
    /** A visit started by a command: until this game time, whatever the hour, and it teaches nothing. 0: a real one. */
    private long stagedTicks, stagedUntil;

    private List<VillageChairs.Chair> chairs = List.of();
    private List<BlockPos> spots = List.of();
    @Nullable private VillageChairs.Chair chair;
    @Nullable private BlockPos spot;
    @Nullable private Shelf shelf;
    private Step step = Step.TO_SHELF;
    private boolean begun;
    /** It has reached its first place: the stay counts from here. */
    private boolean arrived;
    /** No free chair and no free standing spot: the library is full for this visitor. */
    private boolean full;
    /** It could not get to a shelf at all: it does not try again this visit. */
    private boolean noWay;
    /** The book is in its hand, open or shut; and it has done with it and only wants to put it back. */
    private boolean hasBook, finished;
    /** The shelf it uses now is the one with books at its head (both: tossed when it gets there). */
    private boolean high;

    private int looksLeft = 1;
    private boolean wrongFirst;
    private int walkFailures, settledTicks, paidTicks;
    /** Ticks it can still read, by its own evening: others ask for it too ({@link #canSpare}). */
    private int readingLeft;
    /** How long the walk from the shelf to the chair took: the way back is about as long. */
    private int walkTicks = USUAL_WALK, walked;

    /** The move it is in, how long that lasts, and how far in it is; null while it walks without a book or stands. */
    @Nullable private VillagerAnimationState move;
    private int moveLasts, moveTicks;
    private float yaw;

    @Nullable private BookReader reader;
    private NpcEntity me;
    private long lastTick;
    private int showsLeft, shhLeft = 2;
    /** A test visit counts its own laughs; a real one keeps them with the villager ({@link VillagerBrain#nextLaughAt}). */
    private long nextLaughAt;
    private boolean bookNoted;
    /** Its book has got to it tonight; a real visit keeps that with the villager too ({@link VillagerBrain#libraryMomentDay}). */
    private boolean hadItsMoment;

    public LibraryActivity(LibraryBuilding library, LibraryPlan.Action action, LibraryMoves.Kind kind) {
        this.library = library;
        this.action  = action;
        this.kind    = kind;
    }

    /** For {@code /vtest library}: a visit of {@code ticks}, begun now at any hour. */
    public static LibraryActivity staged(LibraryBuilding library, LibraryPlan.Action action, LibraryMoves.Kind kind, int ticks) {
        LibraryActivity visit = new LibraryActivity(library, action, kind);
        visit.stagedTicks = Math.max(1, ticks);
        return visit;
    }

    public LibraryPlan.Action action() { return action; }
    public LibraryBuilding library()   { return library; }
    public LibraryMoves.Kind kind()    { return kind; }
    public boolean isStaged()          { return stagedTicks > 0; }
    public boolean isSettled()         { return arrived && step != Step.TO_SHELF && step != Step.TO_CHAIR; }
    /** The chair it has, or the tile it stands on; also while it is on the way there. */
    @Nullable public BlockPos place()  { return chair != null ? chair.pos() : spot; }
    /** Ticks spent settled in the library by this activity instance. */
    public int settledTicks()          { return settledTicks; }
    /** Whether the book is open right now. */
    public boolean isReading()         { return step == Step.READING; }
    /** No chair and no spot was free: the brain treats the library as full tonight. */
    public boolean wasFull()           { return full; }

    /** One line for {@code /vtest library info}. */
    public String describe(long now) {
        return step.name().toLowerCase(java.util.Locale.ROOT) + (chair != null ? " on a chair" : "") + ", a "
                + kind.name().toLowerCase(java.util.Locale.ROOT) + " book, move " + (move == null ? "none" : move.name().toLowerCase(java.util.Locale.ROOT))
                + ", its own move " + (reader == null ? 0 : reader.acts()) + " times, " + paidTicks + " ticks of reading"
                + (isStaged() ? ", test visit, " + Math.max(0, stagedUntil - now) / 20 + " s left" : "");
    }

    /** For {@code /vtest library pair}: the chairs a reader may take. */
    public static List<VillageChairs.Chair> chairsFor(Context ctx, LibraryBuilding library) { return suitableChairs(ctx, library); }

    /** Ends a test visit in a moment, as a real one ends: shutting the book and putting it back. */
    public void endStaged(long now) {
        if (isStaged()) stagedUntil = Math.min(stagedUntil, now + finishTicks());
    }

    @Override
    protected void start(Context ctx) {
        begun = true;
        me = ctx.npc();
        if (isStaged()) stagedUntil = ctx.level().getGameTime() + stagedTicks;
        chairs = suitableChairs(ctx, library);
        spots  = standingSpots(ctx, library);
        var random = me.getRandom();
        looksLeft = action == LibraryPlan.Action.BROWSE ? 2 + random.nextInt(2) : 1;
        wrongFirst = random.nextInt(3) == 0;
        showsLeft = 1 + random.nextInt(2);

        // Back from an interruption and still on one of the library's chairs:
        // stay seated and carry on.
        BlockPos seat = me.isChairSeated() ? me.seatedChairPos() : null;
        if (seat != null) {
            for (VillageChairs.Chair c : chairs) {
                if (!c.pos().equals(seat) || wanted != null && !seat.equals(wanted)) continue;
                takeChair(ctx, c);
                arrive(ctx);
                beginReading(ctx, true);
                return;
            }
            me.standUpFromChair();
        }
        if (toShelf(ctx, null)) return;
        VillageChairs.Chair free = freeChair(ctx);
        if (free == null) full = true;
        else toChair(ctx, free);
    }

    @Override
    protected Status tick(Context ctx) {
        me = ctx.npc();
        long now = ctx.level().getGameTime();
        // Back from a player's screen or a cleric: somebody who came meanwhile took it for gone.
        if (arrived && now - lastTick > GONE_AFTER) join(now);
        lastTick = now;
        if (!library.isValid()) return Status.FAILED;
        // The stay counts from the first arrival and ends no earlier than the
        // personal leaving time; the brain keeps both.
        if (isStaged() ? lastTick >= stagedUntil : ctx.brain().libraryVisitOver(ctx, library)) return Status.DONE;
        if (full) return Status.FAILED;
        refreshClaims(ctx);
        if (chair != null && step != Step.TO_CHAIR && !me.isChairSeated()) return knockedOff(ctx);
        if (isSettled()) settledTicks++;

        return switch (step) {
            case TO_SHELF     -> tickToShelf(ctx);
            case AT_SHELF     -> tickAtShelf(ctx);
            case TO_CHAIR     -> tickToChair(ctx);
            case TURNING      -> tickTurning(ctx);
            case READING      -> tickReading(ctx);
            case SHUTTING     -> tickShutting(ctx);
            case TURNING_BACK -> tickTurningBack(ctx);
            case PUTTING      -> tickPutting(ctx);
            case OVER         -> tickOver(ctx);
        };
    }

    /** Until {@link #start} has run a fresh visit keeps the seat, so it can adopt it. */
    @Override
    public boolean keepsChairSeat() { return !begun || chair != null; }

    @Override
    public void stop(Context ctx) {
        noMove(ctx);
        partner = null;
        releaseAll(ctx);
        List<LibraryActivity> here = VISITS.get(library.getItemFrameId());
        if (here != null && here.remove(this) && here.isEmpty()) {
            VISITS.remove(library.getItemFrameId());
            ROOMS.remove(library.getItemFrameId());
        }
        ctx.model().stopMoving();
    }

    @Override
    public String name() {
        return switch (action) {
            case READ        -> "library_read";
            case BROWSE      -> "library_browse";
            case SIT_OBSERVE -> "library_sit";
        };
    }

    // =========================================================================
    // At the shelf
    // =========================================================================

    /** On its way to a free place at a shelf; false when there is none. */
    private boolean toShelf(Context ctx, @Nullable BlockPos avoid) {
        BlockPos next = freeSpot(ctx, avoid);
        if (next == null) return false;
        releaseSpot(ctx);
        spot = next;
        claimSpot(ctx.level(), next, me.getUUID());
        shelf = shelfBeside(ctx, next);
        step = Step.TO_SHELF;
        walked = 0;
        resetMove();
        return true;
    }

    private Status tickToShelf(Context ctx) {
        if (!moveTo(ctx, spot, VillagerModel.WALK_SPEED)) {
            keepCarrying();
            walked++;
            return Status.RUNNING;
        }
        if (moveFailed(ctx, spot)) {
            if (++walkFailures <= MAX_WALK_FAILURES && toShelf(ctx, spot)) return Status.RUNNING;
            noWay = true;
            return noShelf(ctx);
        }
        ctx.model().stopMoving();
        arrive(ctx);
        shelf = shelfBeside(ctx, spot);
        if (shelf == null) {                                    // somebody took it away meanwhile
            if (++walkFailures <= MAX_WALK_FAILURES && toShelf(ctx, spot)) return Status.RUNNING;
            return noShelf(ctx);
        }
        high = shelf.high() && (!shelf.low() || me.getRandom().nextBoolean());
        yaw = shelf.side().toYRot();
        if (hasBook) {
            // Back with the book, or knocked off its chair with it: it reads on here if there is time.
            if (!finished && left(ctx) > finishTicks() + LEAST_READING) return turnToTheRoom(ctx);
            step = Step.TURNING_BACK;
            play(LIB_CARRY, LibraryMoves.TURN);
            return Status.RUNNING;
        }
        step = Step.AT_SHELF;
        play(LIB_BROWSE);
        return Status.RUNNING;
    }

    /** No shelf it can get to. Whoever has read gives up its book; the others try a chair, else the evening goes on elsewhere. */
    private Status noShelf(Context ctx) {
        if (finished) return over(ctx);
        VillageChairs.Chair free = freeChair(ctx);
        if (free == null) return Status.FAILED;
        toChair(ctx, free);
        return Status.RUNNING;
    }

    private Status tickAtShelf(Context ctx) {
        if (!inFrontOfBooks(ctx)) {
            noMove(ctx);
            if (++walkFailures <= MAX_WALK_FAILURES && toShelf(ctx, spot)) return Status.RUNNING;
            return noShelf(ctx);
        }
        hold();
        if (goesOn()) return Status.RUNNING;
        if (move == LIB_BROWSE) {
            looksLeft--;
            // Hardly any time left (back from an interruption, a late arrival): no book any more.
            if (left(ctx) < LibraryMoves.BLEND + LibraryMoves.ticks(LIB_PULL_LOW, false) + finishTicks() + LEAST_READING) {
                lookOn();
                return Status.RUNNING;
            }
            int look = LibraryMoves.BLEND + LibraryMoves.ticks(LIB_BROWSE, false);
            if (looksLeft > 0 && spare(ctx) >= look) {
                // The next shelf, or this one again.
                if (spare(ctx) >= look + USUAL_WALK && spots.size() > 1) {
                    BlockPos here = spot;
                    if (toShelf(ctx, here)) {
                        noMove(ctx);
                        return Status.RUNNING;
                    }
                }
                lookOn();
                return Status.RUNNING;
            }
            if (wrongFirst && high && spare(ctx) >= LibraryMoves.BLEND + LibraryMoves.ticks(LIB_WRONG, false)) {
                wrongFirst = false;
                play(LIB_WRONG);
                return Status.RUNNING;
            }
            play(pull(ctx));
            return Status.RUNNING;
        }
        if (move == LIB_WRONG) {
            play(pull(ctx));
            return Status.RUNNING;
        }
        hasBook = true;
        VillageChairs.Chair free = freeChair(ctx);
        if (free == null || isTooFar(ctx, free)) return turnToTheRoom(ctx);
        toChair(ctx, free);
        return Status.RUNNING;
    }

    /** How the book comes out. Every fourth one at its feet sticks, and it falls over backwards with it: only where there is room and time. */
    private VillagerAnimationState pull(Context ctx) {
        if (high) return LIB_PULL_HIGH;
        int longer = LibraryMoves.ticks(LIB_PULL_STUCK, false) - LibraryMoves.ticks(LIB_PULL_LOW, false);
        return me.getRandom().nextInt(4) == 0 && spare(ctx) >= longer && isFreeBehind(ctx) ? LIB_PULL_STUCK : LIB_PULL_LOW;
    }

    /** Floor and air right behind it, and nobody there or on the way there. Asked once, when it takes a book. */
    private boolean isFreeBehind(Context ctx) {
        BlockPos behind = spot.relative(shelf.side().getOpposite());
        return isOpen(ctx, behind) && isOpen(ctx, behind.above()) && !isOpen(ctx, behind.below())
                && isSpotFreeFor(ctx.level(), behind, me.getUUID())
                && ctx.level().getEntitiesOfClass(LivingEntity.class, new AABB(behind).expandTowards(0, 1, 0), other -> other != me).isEmpty();
    }

    /** A long way there and back, so long that it would read too little: it reads on its feet. */
    private boolean isTooFar(Context ctx, VillageChairs.Chair to) {
        int walk = walkTo(to);
        return walk > FAR_WALK && !to.pos().equals(wanted) && !BookReader.hasTimeFor(left(ctx), walk, high);
    }

    /** Ticks there are for more looking about at the shelves, 0.5 intelligence and the way back already taken off. */
    private int spare(Context ctx) {
        return left(ctx) - LibraryMoves.BLEND - LibraryMoves.ticks(high ? LIB_PULL_HIGH : LIB_PULL_LOW, false)
                - USUAL_WALK - LibraryMoves.finishTicks(USUAL_WALK, true, high) - ENOUGH_READING;
    }

    private Status turnToTheRoom(Context ctx) {
        yaw = roomSide(ctx).toYRot();
        step = Step.TURNING;
        play(LIB_CARRY, LibraryMoves.TURN);
        return Status.RUNNING;
    }

    private Status tickTurning(Context ctx) {
        hold();
        if (!goesOn()) beginReading(ctx, false);
        return Status.RUNNING;
    }

    /** Away from the shelf; or along it, where something stands right behind: the open book reaches most of a block out. */
    private Direction roomSide(Context ctx) {
        Direction away = shelf.side().getOpposite();
        for (Direction d : new Direction[]{away, away.getClockWise(), away.getCounterClockWise()}) {
            BlockPos ahead = spot.relative(d);
            if (isOpen(ctx, ahead) && isOpen(ctx, ahead.above())) return d;
        }
        return away;
    }

    private static boolean isOpen(Context ctx, BlockPos pos) {
        return ctx.level().getBlockState(pos).getCollisionShape(ctx.level(), pos).isEmpty();
    }

    /** It stands on the place it chose, and did not only want to go there. */
    private boolean isOnItsSpot() {
        return spot != null && Math.abs(me.getX() - spot.getX() - 0.5) < 0.8 && Math.abs(me.getZ() - spot.getZ() - 0.5) < 0.8
                && Math.abs(me.getY() - spot.getY()) < 1.5;
    }

    /** The books it stands before are still there. */
    private boolean inFrontOfBooks(Context ctx) {
        return shelf != null && ctx.level().getBlockState(spot.relative(shelf.side()).above(high ? 1 : 0)).is(Blocks.BOOKSHELF);
    }

    // =========================================================================
    // Reading
    // =========================================================================

    private void toChair(Context ctx, VillageChairs.Chair to) {
        releaseSpot(ctx);
        takeChair(ctx, to);
        step = Step.TO_CHAIR;
        walked = 0;
        resetMove();
    }

    private void takeChair(Context ctx, VillageChairs.Chair to) {
        chair = to;
        VillageChairs.claim(ctx.level(), to.pos(), me.getUUID());
    }

    private Status tickToChair(Context ctx) {
        // Sitting down, its book under the arm; it opens it once it sits.
        boolean sat = chair.pos().equals(ctx.npc().seatedChairPos());
        if (sat && ctx.npc().isSittingDown()) {
            keepCarrying();
            return Status.RUNNING;
        }
        if (!sat && !moveTo(ctx, chair.approach(), VillagerModel.WALK_SPEED)) {
            keepCarrying();
            walked++;
            return Status.RUNNING;
        }
        if (!sat && (moveFailed(ctx, chair.approach()) || !sitDown(ctx))) {
            BlockPos not = chair.pos();
            releaseAll(ctx);
            VillageChairs.Chair other = ++walkFailures <= MAX_WALK_FAILURES ? freeChair(ctx) : null;
            if (other != null && !other.pos().equals(not)) {
                toChair(ctx, other);
                return Status.RUNNING;
            }
            // No chair after all: it reads standing at a shelf, and takes a book there if it has none.
            if (walkFailures <= MAX_WALK_FAILURES + 1 && toShelf(ctx, null)) return Status.RUNNING;
            full = !arrived;
            return Status.FAILED;
        }
        ctx.model().stopMoving();
        if (!sat && ctx.npc().isSittingDown()) {
            keepCarrying();     // in this very tick: stopping cleared the pose, and the book was gone for half a second
            return Status.RUNNING;
        }
        if (arrived) walkTicks = Mth.clamp(walked + 10, 20, 400);
        arrive(ctx);
        beginReading(ctx, true);
        return Status.RUNNING;
    }

    private void beginReading(Context ctx, boolean seated) {
        hasBook = true;
        step = Step.READING;
        if (seated) yaw = chair.front().toYRot();
        reader = new BookReader(me.getRandom().nextLong(), kind, seated);
        VillagerBrain brain = ctx.brain();
        if (!isStaged() && brain.libraryMomentDay == EveningSchedule.dayIndex(ctx.level().getDayTime())) hadItsMoment = true;
        reader.paces(new BookReader.Pace() {
            @Override public boolean mayReact() { return LibraryActivity.this.mayReact(brain); }
            @Override public boolean mayBegin(VillagerAnimationState next, int pages) {
                return room().mayBegin(next, pages, lastTick, me.getRandom().nextDouble());
            }
        });
        if (action == LibraryPlan.Action.SIT_OBSERVE) reader.beginsAtEase();
        reader.begin(true);
        move = null;
        tickReading(ctx);
    }

    /** Ticks it can still read before it has to take the book back. */
    private int readingLeft(Context ctx) {
        return left(ctx) - finishTicks();
    }

    private int finishTicks() {
        boolean seated = chair != null;
        return LibraryMoves.finishTicks(seated ? walkTicks : 0, seated, high);
    }

    private Status tickReading(Context ctx) {
        int left = readingLeft = readingLeft(ctx);
        if (!me.isPassenger()) hold();
        else straightAhead();
        if (left <= 0 && !midMove()) {
            step = Step.SHUTTING;
            finished = true;
            play(LIB_DONE);
            return Status.RUNNING;
        }
        // Something else had its body meanwhile (a player's screen, a cleric): it finds its place in the book again.
        if (move != null && me.getAnimation() != move) reader.begin(false);
        if (partner != null && (!isSharing() || partnerLeft())) {
            if (isSharing()) reader.leftAlone();
            partner = null;
        }
        VillagerAnimationState now = reader.tick(Math.max(0, left));
        if (now != null) play(now, 0);
        if (now != null && now != LIB_SETTLE && !LibraryMoves.isCalm(now)) {
            room().begins(now, reader.left(), lastTick, me.getRandom().nextDouble());
            if (now == kind.act()) {
                room().reacted(isLoud(now), lastTick);
                hadItsMoment = true;
            }
        }
        if (now == LIB_FUNNY) {
            if (isStaged()) nextLaughAt = lastTick + LAUGH_AGAIN;
            else ctx.brain().nextLaughAt = lastTick + LAUGH_AGAIN;
        }
        if (LibraryMoves.isCalm(move)) lookTogether(ctx);
        else if (move != null && reader.inClip() == LibraryCues.loudAt(move, chair != null)) somebodySaysShh(ctx);
        if (!me.getAnimation().isReadingPose()) return Status.RUNNING;
        paidTicks++;
        if (!isStaged()) {
            ctx.brain().onLibraryReadingTick(ctx);
            if (hadItsMoment) ctx.brain().libraryMomentDay = EveningSchedule.dayIndex(ctx.level().getDayTime());
            // Also a book that had no moment of its own, once it has read for a while; but not of a laugh nobody heard.
            if (!bookNoted && (hadItsMoment || kind != LibraryMoves.Kind.FUNNY && paidTicks >= ENOUGH_READING / 2)) {
                bookNoted = true;
                ctx.brain().onLibraryBook(ctx, kind);
            }
        }
        return Status.RUNNING;
    }

    /** In a move that is soon over: it is not cut short for the way back (which has a little time to spare). */
    private boolean midMove() {
        return move != null && !LibraryMoves.isCalm(move) && me.getAnimation() == move && reader.left() <= LibraryMoves.BLEND;
    }

    private Status tickShutting(Context ctx) {
        if (!me.isPassenger()) hold();
        else straightAhead();
        if (goesOn()) return Status.RUNNING;
        if (chair == null) {
            // It read where it took the book.
            yaw = shelf.side().toYRot();
            step = Step.TURNING_BACK;
            play(LIB_CARRY, LibraryMoves.TURN);
            return Status.RUNNING;
        }
        releaseAll(ctx);
        me.standUpFromChair();
        if (toShelf(ctx, null)) {
            keepCarrying();
            return Status.RUNNING;
        }
        return over(ctx);
    }

    private Status tickTurningBack(Context ctx) {
        if (!inFrontOfBooks(ctx)) return over(ctx);
        hold();
        if (goesOn()) return Status.RUNNING;
        step = Step.PUTTING;
        play(high ? LIB_PUT_HIGH : LIB_PUT_LOW);
        return Status.RUNNING;
    }

    private Status tickPutting(Context ctx) {
        if (!inFrontOfBooks(ctx)) return over(ctx);
        hold();
        return goesOn() ? Status.RUNNING : over(ctx);
    }

    /** The book is back, or simply gone: it leaves, unless the evening is far from over. */
    private Status over(Context ctx) {
        hasBook = finished = false;
        noMove(ctx);
        step = Step.OVER;
        return tickOver(ctx);
    }

    private Status tickOver(Context ctx) {
        int left = left(ctx);
        // Somebody set the clock back: time for another one.
        if (!noWay && lastTick % LOOK_EVERY == 0
                && left > LibraryMoves.fetchTicks(1, false, false) + USUAL_WALK + finishTicks() + ENOUGH_READING) {
            looksLeft = 1;
            walkFailures = 0;
            if (toShelf(ctx, null)) return Status.RUNNING;
        }
        if (move == LIB_BROWSE) {
            hold();
            if (goesOn()) return Status.RUNNING;
        }
        if (left <= GOING_SOON) return Status.DONE;
        if (move == LIB_BROWSE) lookOn();
        else if (isOnItsSpot() && shelf != null && inFrontOfBooks(ctx)) play(LIB_BROWSE);
        return Status.RUNNING;
    }

    /** Off the chair in the middle of it (broken, or pushed): it goes on at a shelf with the book it has. */
    private Status knockedOff(Context ctx) {
        releaseAll(ctx);
        noMove(ctx);
        reader = null;
        if (!toShelf(ctx, null)) return noShelf(ctx);
        keepCarrying();
        return Status.RUNNING;
    }

    // =========================================================================
    // Two readers
    // =========================================================================

    /** The visits going on, by library; each looks after its own place in it. */
    private static final Map<UUID, List<LibraryActivity>> VISITS = new HashMap<>();
    /** ... and what goes on in it, as long as anybody is there. */
    private static final Map<UUID, LibraryRoom> ROOMS = new HashMap<>();
    private static final int LOOK_EVERY = 20, LOOK_CHANCE = 4, SHARE_AGAIN = 1_200;
    /** Percent: how often it takes a chair beside somebody who reads, and one of an empty couple of chairs, instead of just a near one. */
    private static final int BESIDE_READER = 75, EMPTY_COUPLE = 50;
    /** A couple of chairs is looked for this far from its shelf, on the same floor. */
    private static final int COUPLE_FAR_SQ = 256, SAME_FLOOR = 2;
    /** Ticks without a word after which a visit counts as gone (unloaded), and after which a shared page is over. */
    private static final int GONE_AFTER = 100, PARTNER_GONE_AFTER = 5;

    /** Game time from which it may look into one book with somebody again: a new visit may at once. */
    private long nextShareAt;
    /** The one it looks into one book with, while that lasts. */
    @Nullable private LibraryActivity partner;

    /** The server has stopped: the visits know their villagers, and those their world. */
    public static void forgetVisits() {
        VISITS.clear();
        ROOMS.clear();
    }

    private LibraryRoom room() { return ROOMS.computeIfAbsent(library.getItemFrameId(), id -> new LibraryRoom()); }

    private void arrive(Context ctx) {
        if (arrived) return;
        arrived = true;
        lastTick = ctx.level().getGameTime();
        join(lastTick);
        if (!isStaged()) ctx.brain().onEveningArrived(ctx, library);
    }

    private void join(long now) {
        List<LibraryActivity> here = VISITS.computeIfAbsent(library.getItemFrameId(), id -> new ArrayList<>());
        here.removeIf(visit -> visit != this && now - visit.lastTick > GONE_AFTER);
        if (!here.contains(this)) here.add(this);
    }

    /** In its half of a shared page. */
    private boolean isSharing() {
        return move == LIB_SHOW_L || move == LIB_SHOW_R || move == LIB_LEAN_L || move == LIB_LEAN_R;
    }

    /** The other one is no longer in his half. He is ticked before or after this one, so he may be a tick behind or done a tick sooner. */
    private boolean partnerLeft() {
        return partner.partner != this || partner.step != Step.READING || !partner.isSharing()
                || partner.me.getAnimation() != partner.move || lastTick - partner.lastTick > PARTNER_GONE_AFTER;
    }

    /** Reading calmly this moment, with time for {@code ticks} of something else. */
    private boolean canSpare(Context ctx, VillagerAnimationState other) {
        return step == Step.READING && reader != null && LibraryMoves.isCalm(move) && me.getAnimation() == move
                && ctx.level().getGameTime() - lastTick <= 1
                && reader.canSpare(LibraryMoves.BLEND + LibraryMoves.ticks(other, chair != null), readingLeft);
    }

    /** Now and then it shows a funny page to the one on the next chair, who leans over. Both begin on the same tick, in a room that is quiet. */
    private void lookTogether(Context ctx) {
        if (chair == null || showsLeft <= 0 || lastTick < nextShareAt || Math.floorMod(ctx.level().getGameTime() + me.getId(), LOOK_EVERY) != 0
                || wanted == null && me.getRandom().nextInt(LOOK_CHANCE) != 0 || !canSpare(ctx, LIB_SHOW_L)
                || reader.pagesRead() == 0 || !room().isQuiet(lastTick) || wanted == null && !room().mayReact(true, lastTick)) return;
        boolean leftFirst = me.getRandom().nextBoolean();
        if (!showTo(ctx, leftFirst)) showTo(ctx, !leftFirst);
    }

    /** The place beside its chair, on its own left or right. */
    private BlockPos beside(boolean left) {
        return chair.pos().relative(left ? chair.front().getCounterClockWise() : chair.front().getClockWise());
    }

    /** Nobody sits there or is on the way: whoever shows its page needs that side for its arm. */
    private boolean isFreeBeside(Context ctx, boolean left) {
        return VillageChairs.isFreeFor(ctx.level(), beside(left), me.getUUID());
    }

    /**
     * {@code left}: with the one on the chair on its own left. The one that shows has a funny book it has not laughed over yet, and
     * nobody on its other side: this one, or else the neighbour. False when nobody there can look now, or neither has both.
     */
    private boolean showTo(Context ctx, boolean left) {
        BlockPos next = beside(left);
        VillagerAnimationState show = left ? LIB_SHOW_L : LIB_SHOW_R;
        for (LibraryActivity other : VISITS.getOrDefault(library.getItemFrameId(), List.of())) {
            if (other == this || other.chair == null || !other.chair.pos().equals(next) || other.chair.front() != chair.front()) continue;
            if (other.me.level() != me.level()) continue;
            if (other.showsLeft <= 0 || lastTick < other.nextShareAt || !other.canSpare(ctx, show) || other.reader.pagesRead() == 0) return false;
            boolean shows = hasAJoke() && isFreeBeside(ctx, !left);
            if (!shows && !(other.hasAJoke() && other.isFreeBeside(ctx, left))) return false;
            showsLeft--;
            other.showsLeft--;
            nextShareAt = other.nextShareAt = lastTick + SHARE_AGAIN;
            if (shows) {
                answer(show);
                other.answer(LibraryMoves.leanFor(show));
            } else {
                VillagerAnimationState his = left ? LIB_SHOW_R : LIB_SHOW_L;     // this one is on his other hand
                other.answer(his);
                answer(LibraryMoves.leanFor(his));
            }
            partner = other;
            other.partner = this;
            (shows ? this : other).reader.reacted();
            (shows ? this : other).hadItsMoment = true;
            room().begins(show, reader.left(), lastTick, me.getRandom().nextDouble());
            room().reacted(true, lastTick);
            return true;
        }
        return false;
    }

    /** It laughed out loud, yelped or banged its book ({@link LibraryCues#loudAt}): one of the others may shush it. */
    private void somebodySaysShh(Context ctx) {
        if (me.getRandom().nextBoolean() || !room().mayAnswer(lastTick)) return;
        for (LibraryActivity other : VISITS.getOrDefault(library.getItemFrameId(), List.of())) {
            if (other == this || other.shhLeft <= 0 || other.me == null || other.me.level() != me.level()
                    || other.me.distanceToSqr(me) > SHH_RANGE_SQ || !other.canSpare(ctx, LIB_SHH_L) || !other.me.hasLineOfSight(me)) continue;
            other.shhLeft--;
            other.answer(LibraryMoves.isOnTheLeft(other.yaw, me.getX() - other.me.getX(), me.getZ() - other.me.getZ()) ? LIB_SHH_L : LIB_SHH_R);
            room().begins(other.move, other.reader.left(), lastTick, me.getRandom().nextDouble());
            return;
        }
    }

    /** Whether its book may get to it now: not where another one's just did, and hardly ever out loud. */
    private boolean mayReact(VillagerBrain brain) {
        if (wanted != null || hadItsMoment) return false;       // a test of the shared page: the joke is kept for that
        if (kind == LibraryMoves.Kind.FUNNY && lastTick < (isStaged() ? nextLaughAt : brain.nextLaughAt)) return false;
        return room().mayReact(isLoud(kind.act()), lastTick);
    }

    /** Heard all over the room. */
    private boolean isLoud(VillagerAnimationState now) { return LibraryCues.loudAt(now, chair != null) > 0; }

    /** Something to show: a funny book that it has not laughed over yet. */
    private boolean hasAJoke() { return kind == LibraryMoves.Kind.FUNNY && reader.acts() == 0 && !hadItsMoment; }

    /** Leaves its page for a move between two readers. */
    private void answer(VillagerAnimationState other) {
        reader.play(other);
        play(other, 0);
    }

    /** For {@code /vtest library pair}: it takes this chair, and looks into one book with its neighbour as soon as both can. */
    public void pairsUpOn(BlockPos pos) { wanted = pos; }

    @Nullable private BlockPos wanted;

    // =========================================================================
    // Moves
    // =========================================================================

    /** Begins {@code now} from its first frame. */
    private void play(VillagerAnimationState now) {
        play(now, LibraryMoves.BLEND + LibraryMoves.ticks(now, chair != null));
    }

    private void play(VillagerAnimationState now, int lasts) {
        move = now;
        moveLasts = lasts;
        moveTicks = 0;
        me.startWorkAnimation(now, 1f);
    }

    /** Counts the move on; false once it is over. One that something else broke off (a player's screen) begins again. */
    private boolean goesOn() {
        if (move == null) return false;
        if (me.getAnimation() != move) {
            play(move, moveLasts);
            return true;
        }
        return ++moveTicks < moveLasts;
    }

    /** Once more along the shelf: the clip loops. */
    private void lookOn() {
        moveLasts += LibraryMoves.ticks(LIB_BROWSE, false);
    }

    /** No move any more, and no book in its hand. */
    private void noMove(Context ctx) {
        move = null;
        NpcEntity npc = ctx.npc();
        if (npc.getAnimation().isLibraryMove() || npc.getAnimation() == READ)
            npc.setAnimation(npc.isChairSeated() ? CHAIR_SIT : IDLE);
    }

    /** Walks with the book in its hand; the walk sets the pose to plain standing where it ends. */
    private void keepCarrying() {
        if (!hasBook || me.getAnimation() == LIB_CARRY) return;
        if (move != LIB_CARRY) play(LIB_CARRY, 0);
        else me.setAnimation(LIB_CARRY);
    }

    /** In the middle of its tile and turned to {@link #yaw}; clients turn it there smoothly (NpcEntity.createBodyControl). */
    private void hold() {
        Vec3 off = new Vec3(spot.getX() + 0.5 - me.getX(), 0, spot.getZ() + 0.5 - me.getZ());
        double far = off.length();
        if (far > 0.01 && far < CENTRE_RANGE) me.move(MoverType.SELF, far <= CENTRE_SPEED ? off : off.scale(CENTRE_SPEED / far));
        me.setYRot(Mth.approachDegrees(me.getYRot(), yaw, TURN_SPEED));
        me.setYBodyRot(me.getYRot());
        straightAhead();
    }

    /** The clip alone moves the head. */
    private void straightAhead() {
        me.setYHeadRot(me.getYRot());
        me.setXRot(0f);
    }

    /** Ticks until this visit is over. */
    private int left(Context ctx) {
        long left = isStaged() ? stagedUntil - ctx.level().getGameTime() : ctx.brain().libraryTicksLeft(ctx, library);
        return (int) Mth.clamp(left, 0L, 24_000L);
    }

    // =========================================================================
    // Places
    // =========================================================================

    /**
     * A near one, by a roll. But most times the one beside another reader, and often one that has an empty one beside it, or
     * nobody would ever share a page: where there is such a one, it can get there, and the walk leaves time enough.
     */
    @Nullable
    private VillageChairs.Chair freeChair(Context ctx) {
        VillageChairs.Chair best = null, beside = null, couple = null;
        double bestDist = Double.MAX_VALUE, besideDist = Double.MAX_VALUE, coupleDist = Double.MAX_VALUE;
        // After a chair it could not get to: just a near one.
        boolean joins = walkFailures == 0 && me.getRandom().nextInt(100) < BESIDE_READER;
        boolean begins = walkFailures == 0 && me.getRandom().nextInt(100) < EMPTY_COUPLE;
        for (VillageChairs.Chair c : chairs) {
            if (!VillageChairs.isFreeFor(ctx.level(), c.pos(), me.getUUID())) continue;
            if (c.pos().equals(wanted)) return c;
            double far = c.pos().distSqr(me.blockPosition()), d = far * (0.5 + me.getRandom().nextFloat());
            if (d < bestDist) { bestDist = d; best = c; }
            if (joins && d < besideDist && isBesideReader(ctx, c) && isWorthTheWalk(ctx, c)) { besideDist = d; beside = c; }
            if (begins && d < coupleDist && far <= COUPLE_FAR_SQ && Math.abs(c.pos().getY() - me.getBlockY()) <= SAME_FLOOR
                    && hasFreePartner(ctx, c) && isWorthTheWalk(ctx, c)) { coupleDist = d; couple = c; }
        }
        return beside != null ? beside : couple != null ? couple : best;
    }

    /** It can get there, and reads long enough all the same. */
    private boolean isWorthTheWalk(Context ctx, VillageChairs.Chair c) {
        return BookReader.hasTimeFor(left(ctx), walkTo(c), high) && ctx.model().canReach(ctx.mgr().getGraph(), c.approach());
    }

    /** Ticks to that chair, rather too many than too few. A way between two floors is much longer than it looks. */
    private int walkTo(VillageChairs.Chair c) {
        BlockPos to = c.approach(), here = me.blockPosition();
        int blocks = to.distManhattan(here);
        return (int) VisitRules.walkTicks(Math.abs(to.getY() - here.getY()) > SAME_FLOOR ? 2 * blocks : blocks);
    }

    /** Right next to it stands another chair for readers that faces the same way, and nobody has it. */
    private boolean hasFreePartner(Context ctx, VillageChairs.Chair c) {
        for (VillageChairs.Chair other : chairs)
            if (areCouple(c, other) && VillageChairs.isFreeFor(ctx.level(), other.pos(), me.getUUID())) return true;
        return false;
    }

    private static boolean areCouple(VillageChairs.Chair a, VillageChairs.Chair b) {
        return a.front() == b.front() && (b.pos().equals(a.pos().relative(a.front().getClockWise())) || b.pos().equals(a.pos().relative(a.front().getCounterClockWise())));
    }

    /** Somebody of this library reads on the chair right next to it, facing the same way, or is on the way there. */
    private boolean isBesideReader(Context ctx, VillageChairs.Chair c) {
        for (LibraryActivity other : VISITS.getOrDefault(library.getItemFrameId(), List.of())) {
            if (other == this || other.chair == null || other.finished || other.me.level() != ctx.level()
                    || lastTick - other.lastTick > GONE_AFTER) continue;
            if (areCouple(c, other.chair)) return true;
        }
        return false;
    }

    /** A free place at a shelf: any for the first book, the nearest with a book to put back. */
    @Nullable
    private BlockPos freeSpot(Context ctx, @Nullable BlockPos avoid) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos s : spots) {
            if (s.equals(avoid) || !isSpotFreeFor(ctx.level(), s, me.getUUID()) || shelfBeside(ctx, s) == null || standingOn(ctx, s)) continue;
            double d = hasBook ? s.distSqr(me.blockPosition()) : me.getRandom().nextDouble();
            if (d < bestDist) { bestDist = d; best = s; }
        }
        return best;
    }

    private static boolean standingOn(Context ctx, BlockPos tile) {
        for (VillagerModel m : ctx.mgr().getVillagers()) {
            NpcEntity other = m.puppet();
            if (other != null && other != ctx.npc() && other.isAlive()
                    && other.blockPosition().equals(tile)) return true;
        }
        return false;
    }

    private void refreshClaims(Context ctx) {
        if (chair != null) VillageChairs.claim(ctx.level(), chair.pos(), ctx.npc().getUUID());
        if (spot != null) claimSpot(ctx.level(), spot, ctx.npc().getUUID());
    }

    private void releaseAll(Context ctx) {
        if (chair != null) {
            VillageChairs.release(ctx.level(), chair.pos(), ctx.npc().getUUID());
            chair = null;
        }
        releaseSpot(ctx);
    }

    private void releaseSpot(Context ctx) {
        if (spot == null) return;
        releaseSpotClaim(ctx.level(), spot, ctx.npc().getUUID());
        spot = null;
    }

    private boolean sitDown(Context ctx) {
        if (ctx.npc().distanceToSqr(chair.pos().getCenter()) > SIT_REACH_SQ) return false;
        if (!chair.pos().equals(ctx.npc().seatedChairPos())
                && !VillageChairs.isFreeFor(ctx.level(), chair.pos(), ctx.npc().getUUID())) return false;
        return ctx.npc().sitOnChair(chair.pos());
    }

    /** The bookshelf beside this tile, or null; one with books at its feet and its head before one with only either. */
    @Nullable
    private static Shelf shelfBeside(Context ctx, BlockPos tile) {
        Shelf best = null;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            boolean low = ctx.level().getBlockState(tile.relative(d)).is(Blocks.BOOKSHELF);
            boolean high = ctx.level().getBlockState(tile.relative(d).above()).is(Blocks.BOOKSHELF);
            if (low && high) return new Shelf(d, true, true);
            if (best == null && (low || high)) best = new Shelf(d, low, high);
        }
        return best;
    }

    // =========================================================================
    // Library survey, shared with the brain's capacity check
    // =========================================================================

    /**
     * Chairs a reader can use: with a tile of the library's floor on any side, not facing straight into a
     * wall, with a bookshelf within reach of the seated head's turn.
     */
    static List<VillageChairs.Chair> suitableChairs(Context ctx, LibraryBuilding library) {
        return suitableChairs(ctx.level(), ctx.mgr().getGraph(), library);
    }

    /** The same, for the Library window too. */
    public static List<VillageChairs.Chair> suitableChairs(ServerLevel level, NavGraph graph, LibraryBuilding library) {
        List<VillageChairs.Chair> out = new ArrayList<>();
        for (VillageChairs.Chair c : VillageChairs.onFloor(level, graph, library.getNavMeshBlocks())) {
            BlockPos facing = c.pos().relative(c.front());
            BlockState ahead = level.getBlockState(facing);
            boolean wall = !ahead.is(Blocks.BOOKSHELF) && ahead.isSolidRender(level, facing)
                    && level.getBlockState(facing.above()).isSolidRender(level, facing.above());
            if (wall) continue;
            boolean shelf = false;
            for (BlockPos s : library.getFunctionalBlocks()) {
                if (inView(c, s)) { shelf = true; break; }
            }
            if (shelf) out.add(c);
        }
        return out;
    }

    private static boolean inView(VillageChairs.Chair c, BlockPos shelf) {
        double dx = shelf.getX() - c.pos().getX();
        double dz = shelf.getZ() - c.pos().getZ();
        double flat = dx * dx + dz * dz;
        if (flat < 0.5 || flat > SHELF_VIEW_RADIUS_SQ) return false;
        double len = Math.sqrt(flat);
        double dot = (dx * c.front().getStepX() + dz * c.front().getStepZ()) / len;
        return dot >= SHELF_VIEW_MIN_DOT;
    }

    /** Library floor tiles with a bookshelf right beside them, at foot or head height. */
    static List<BlockPos> standingSpots(Context ctx, LibraryBuilding library) {
        return standingSpots(ctx.mgr().getGraph(), library);
    }

    /** The same, for the Library window too. */
    public static List<BlockPos> standingSpots(@Nullable NavGraph graph, LibraryBuilding library) {
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos tile : library.getNavMeshBlocks()) {
            NavNode node = graph != null ? graph.nodeAt(tile.getX(), tile.getY(), tile.getZ()) : null;
            if (node == null || !node.isRoutable() || node.climb) continue;
            boolean besideShelf = false;
            for (Direction d : Direction.Plane.HORIZONTAL) {
                BlockPos n = tile.relative(d);
                if (library.getFunctionalBlocks().contains(n)
                        || library.getFunctionalBlocks().contains(n.above())) { besideShelf = true; break; }
            }
            if (besideShelf) out.add(tile);
        }
        return out;
    }

    private record Capacity(long day, int spots) {}
    private static final Map<UUID, Capacity> CAPACITY = new HashMap<>();

    /**
     * How many villagers the library can take at once tonight: its usable
     * chairs plus its standing spots by the shelves. Surveyed once per
     * library per day and shared by every villager asking.
     */
    static int capacity(Context ctx, LibraryBuilding library, long day) {
        Capacity cached = CAPACITY.get(library.getItemFrameId());
        if (cached != null && cached.day() == day) return cached.spots();
        java.util.Set<BlockPos> places = new java.util.HashSet<>(standingSpots(ctx, library));
        for (VillageChairs.Chair c : suitableChairs(ctx, library)) places.add(c.pos());
        int spots = places.size();
        CAPACITY.put(library.getItemFrameId(), new Capacity(day, spots));
        return spots;
    }

    // =========================================================================
    // Standing-spot claims (chairs use VillageChairs)
    // =========================================================================

    private record SpotClaim(UUID owner, long refreshedAt) {}
    private static final Map<ServerLevel, Map<BlockPos, SpotClaim>> SPOT_CLAIMS = new WeakHashMap<>();

    private static Map<BlockPos, SpotClaim> spotClaims(ServerLevel level) {
        return SPOT_CLAIMS.computeIfAbsent(level, l -> new HashMap<>());
    }

    static boolean isSpotFreeFor(ServerLevel level, BlockPos spot, UUID who) {
        SpotClaim claim = spotClaims(level).get(spot);
        return claim == null || claim.owner().equals(who)
                || VillagerPause.stale(claim.owner(), claim.refreshedAt(), SPOT_CLAIM_TIMEOUT_TICKS, level.getGameTime());
    }

    private static void claimSpot(ServerLevel level, BlockPos spot, UUID who) {
        spotClaims(level).put(spot.immutable(), new SpotClaim(who, level.getGameTime()));
    }

    private static void releaseSpotClaim(ServerLevel level, BlockPos spot, UUID who) {
        Map<BlockPos, SpotClaim> claims = spotClaims(level);
        SpotClaim claim = claims.get(spot);
        if (claim != null && claim.owner().equals(who)) claims.remove(spot);
    }
}
