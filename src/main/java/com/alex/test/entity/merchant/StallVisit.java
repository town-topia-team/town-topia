package com.alex.test.entity.merchant;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.merchant.stall.SignSpot;
import com.alex.test.entity.merchant.stall.StallFrame.Dir;
import com.alex.test.entity.merchant.stall.StallLayout;
import com.alex.test.entity.merchant.stall.StallLayouts;
import com.alex.test.entity.merchant.stall.StallPlan;
import com.alex.test.entity.merchant.stall.StallSpace;
import com.alex.test.entity.merchant.stall.StallWander;
import com.alex.test.entity.merchant.stall.Tile;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import com.alex.test.util.Legacy;

/**
 * One merchant's visit to a stall, run on the server (docs/features/visitors/2026-12-07-merchant-stall-layouts.plan.md):
 * at a room stall he hangs his sign by the door first; he walks to his stand behind the counter and unpacks in the
 * layout that fits; his goods then stand on their own display ({@link StallDisplayEntity}) and he trades. With nobody
 * near for 5 s he strolls near his stall (in a room peeking out of the door now and then), back as soon as someone
 * comes near. Told to close: back to his stand, settle on it, pack up, sign down, off.
 *
 * <p>Moved out of the test figure on 12-19 (project 2 R1, docs/features/visitors/2026-12-19-real-merchant-on-stall.plan.md)
 * so the real merchant runs the same routine. The merchant is a {@link Body}: he keeps his own look, clips and walking.
 * His walker reads {@link #walkTarget} (long walks: sign, stand, off) and {@link #stepTarget} (steps inside the stall).
 * Not saved: a merchant loaded from a save starts packed.
 */
public final class StallVisit {

    /** The merchant as the visit drives him. */
    public interface Body extends StallMerchant {

        PathfinderMob mob();

        /** Syncs his stall step to the client. */
        void showPhase(StallRoutine.Phase phase);

        /** Syncs his layout (and variant, or null) and that he is at a stall. */
        void showLayout(StallLayout layout, String variant);

        /** Off the stall again: standing, no layout. */
        void showStanding();

        /** Stops any beat playing (a walking stumble, a trading wave). */
        void stopBeats();

        /** Stops a clip the server played on his body (a trading beat), so it cannot hold back the pack-up. */
        void stopBodyClip();

        /** Plays a trading beat on his body. */
        void playTradeBeat(String beat);

        /** Talking business with a seller: at his counter he then keeps turned to them (they may stand at its corner). */
        default boolean facesSeller() { return false; }

        /** Where his customers stand (x, z): everyone whose coming brings him back to his counter. */
        default List<double[]> customersAt() {
            List<double[]> at = new ArrayList<>();
            for (Player p : mob().level().players()) if (!p.isSpectator()) at.add(new double[] {p.getX(), p.getZ()});
            return at;
        }
    }

    /** Arrived: this close to a spot he walks to, or a tile of a stroll, in blocks. */
    public static final double ARRIVED = 0.4;
    /** Back at his stand: this close (his goods' display stands where he unpacked, so he packs up right there). */
    public static final double AT_STAND = 0.15;
    /** Someone this near his stand (blocks) brings him back to trade. */
    public static final double SOMEONE_NEAR = 6.0;
    /** Ticks he stands set on his spot before packing up: his client glides him there (3 ticks) and finishes his turn. */
    public static final int SETTLE_TICKS = 4;
    /** His hand is at the wall this many ticks into the sign move's clip: the sign shows (or goes) then. */
    public static final int SIGN_TOUCH = 15;
    /** A peek out of the door lasts this long. */
    private static final int PEEK_TICKS = 40;
    /** Fallback clip length when the animation file could not be read. */
    private static final int CLIP_FALLBACK = 100;

    private static boolean clipLengthsRead;

    private final Body body;
    private final StallRoutine routine = new StallRoutine();
    private MerchantBeats tradeBeats;
    private boolean running;
    private float stallYaw;
    /** Which way he faces while trading: toward a room stall's door, at most a quarter turn off {@link #stallYaw}. */
    private float tradeYaw;
    /** Live switch (user 12-19: "facing the door"): {@code /villager merchant facedoor on|off}. */
    public static boolean faceDoor = true;
    /** Degrees a tick he turns between his stall's facing and the door's. */
    private static final float TURN_STEP = 12f;
    private StallSpace space;
    private StallPlan plan;
    private SignSpot.Placed sign;
    private StallWander wander;
    private int floorY, doorY;
    private Dir doorOut;
    private Vec3 standPoint, signStand, offSpot, peekAt;
    private StallRoutine.Phase lastPhase = StallRoutine.Phase.NONE;
    private final ArrayDeque<Tile> stroll = new ArrayDeque<>();
    private int pause, peekTicks, settleTicks;
    private boolean peekNext;
    private StallDisplayEntity display;
    private StallSignEntity signEntity;

    public StallVisit(Body body) {
        this.body = body;
    }

    private PathfinderMob mob() { return body.mob(); }

    /**
     * Starts the visit: {@code space} as read from the world, {@code plan} the stand and layout fitted to it,
     * {@code sign} where his sign hangs (a room stall with a wall beside the door), {@code floorY} the stall's floor,
     * {@code doorY} the floor at its door (his sign and his way out; a step off the stall's floor at some doors).
     */
    public void start(StallSpace space, StallPlan plan, Optional<SignSpot.Placed> sign, int floorY, int doorY) {
        readClipLengths();
        this.space = space;
        this.plan = plan;
        this.sign = sign.orElse(null);
        this.floorY = floorY;
        this.doorY = doorY;
        Tile stand = plan.frame().stand();
        standPoint = new Vec3(stand.x() + 0.5, floorY, stand.z() + 0.5);
        stallYaw = yawOf(plan.frame().forward());
        tradeYaw = tradeYaw(space, plan);
        doorOut = doorOut(space);
        Tile below = this.sign == null ? null : this.sign.wall().plus(this.sign.facing().dx(), this.sign.facing().dz());
        signStand = below == null ? null : new Vec3(below.x() + 0.5, doorY, below.z() + 0.5);
        wander = new StallWander(plan, space.floor(), space.doorInside(), mob().getUUID().getLeastSignificantBits());
        stroll.clear();
        running = true;
        body.showLayout(plan.layout(), plan.variant());
        routine.start(this.sign != null, seated(plan.layout()));
        lastPhase = StallRoutine.Phase.NONE;
        enter(StallRoutine.Phase.NONE, routine.phase());
    }

    /** He trades sitting (the Mini on his box): every real layout of a merchant who has a seat, never the fallback. */
    private boolean seated(StallLayout l) {
        return body.kind().riseTicks() > 0 && l != null && l != StallLayouts.FALLBACK;
    }

    /** Close up if his goods are out; he then packs up, takes his sign down and walks off. False: nothing changes. */
    public boolean close() {
        if (!running || !routine.command()) return false;
        if (!beatsHeld()) body.stopBodyClip();                       // a game's clip (coin flip) plays to its end
        tidyTicks = 0;
        if (routine.phase() != lastPhase) enter(lastPhase, routine.phase());
        return true;
    }

    /**
     * Ends the visit at once, wherever it is: his goods and sign go, he stands packed (the real merchant fleeing, or
     * made to leave before he could pack up). Next {@link #start} begins afresh.
     */
    public void abort() {
        if (!running) return;
        takeDownAll();
        running = false;
        stroll.clear();
        peekTicks = 0;
        peekAt = null;
        lastPhase = StallRoutine.Phase.NONE;
        body.showPhase(StallRoutine.Phase.NONE);
        body.showStanding();
    }

    /**
     * Where a villager selling to him stands (project 2 R5): the customer's side of his counter, its middle first
     * (frame tiles (0,2), (1,2), (-1,2)), on the stall's floor. Empty when he is not at a stall.
     */
    public List<net.minecraft.core.BlockPos> customerSpots() {
        List<net.minecraft.core.BlockPos> out = new ArrayList<>();
        if (!running || plan == null) return out;
        Tile s = plan.frame().stand();
        Dir f = plan.frame().forward(), r = f.clockwise();
        for (int side : new int[] {0, 1, -1})
            out.add(new net.minecraft.core.BlockPos(s.x() + f.dx() * 2 + r.dx() * side, floorY,
                    s.z() + f.dz() * 2 + r.dz() * side));
        return out;
    }

    /** His step of the routine (server side): {@link StallRoutine.Phase#NONE} when not at a stall. */
    public StallRoutine.Phase phase() { return running ? routine.phase() : StallRoutine.Phase.NONE; }

    /** At a stall: from the start until he has walked off. */
    public boolean running() { return running; }

    /** He is closing up his stall for good: getting up to it, packing, taking his sign down, walking off. */
    public boolean closing() { return running && routine.closing(); }

    /** His goods are out (server side). */
    public boolean goodsOut() { return running && routine.goodsOut(); }

    /** The plan he works to, or null when he is not at a stall. */
    public StallPlan plan() { return running ? plan : null; }

    /** Whether the block column x, z is one he never walks on or over (his barrel while he is at his stall). */
    public boolean offLimits(int x, int z) {
        return running && space != null && space.offLimits().contains(new Tile(x, z));
    }

    /** Where his walker takes him next on a long walk (to the stall, the sign, off), or null. */
    public Vec3 walkTarget() {
        if (!running) return null;
        return switch (routine.phase()) {
            case TO_SIGN, TO_SIGN_DOWN -> signStand;
            case WALK_IN -> standPoint;
            case WALK_OFF -> offSpot;
            default -> null;
        };
    }

    /** Where he steps next inside his stall (a stroll's tile, or his stand), or null. */
    public Vec3 stepTarget() {
        if (!running || peekTicks > 0) return null;
        StallRoutine.Phase p = routine.phase();
        if (p != StallRoutine.Phase.WANDER && p != StallRoutine.Phase.RETURN && p != StallRoutine.Phase.CLOSING) return null;
        if (!stroll.isEmpty()) return middle(stroll.peek());
        return p != StallRoutine.Phase.WANDER && flatDistance(standPoint) > AT_STAND ? standPoint : null;
    }

    /** A stroll he cannot finish is given up where he is. */
    public void dropStroll() { stroll.clear(); }

    /** Where he looks out of the door during a peek (it wins over his look goals), or null. */
    public Vec3 peekAt() { return peekAt; }

    /** Once a server tick while {@link #running}. */
    public void tick() {
        if (!running) return;
        if (tradeBeats == null) tradeBeats = new MerchantBeats(mob().getUUID().getMostSignificantBits());
        while (!stroll.isEmpty() && flatDistance(middle(stroll.peek())) < ARRIVED) stroll.poll();
        StallRoutine.Phase p = routine.phase();
        if (waitsForTalk()) return;
        boolean arrived = switch (p) {
            case TO_SIGN, TO_SIGN_DOWN -> flatDistance(signStand) < ARRIVED;
            case WALK_IN -> flatDistance(standPoint) < AT_STAND;
            case WALK_OFF -> flatDistance(offSpot) < ARRIVED;
            case RETURN -> stroll.isEmpty() && flatDistance(standPoint) < AT_STAND;
            // a coin flip in his hand ends before he packs; a talk even before he turns to his goods
            case CLOSING -> !talkHeld() && settledAtStand() && !beatsHeld();
            default -> false;
        };
        // a tidy, a game's clip or a talk at the counter is not cut by his stroll (he goes once it ends)
        routine.setBusy(p == StallRoutine.Phase.TRADING && (tidyTicks > 0 || beatsHeld()));
        boolean someoneNear = StallWander.someoneNear(plan.frame().stand(), body.customersAt(), SOMEONE_NEAR);
        StallLayout l = plan.layout();
        MerchantKind kind = body.kind();
        routine.tick(arrived, someoneNear, kind,
                // his client starts the unpack after its blend in: the display takes over once it has really ended
                MerchantClipLengths.ticks(kind, StallLayouts.unpackClip(l, plan.variant()), CLIP_FALLBACK)
                        + MerchantAnimator.BLEND_TICKS,
                MerchantClipLengths.ticks(kind, StallLayouts.packClip(l, plan.variant()), CLIP_FALLBACK));
        if (routine.phase() != lastPhase) enter(lastPhase, routine.phase());
        if (running) during(routine.phase());
    }

    /** A step of the routine begins. */
    private void enter(StallRoutine.Phase from, StallRoutine.Phase to) {
        lastPhase = to;
        tidyTicks = 0;
        soonTidy = -1;
        wasAlone = false;
        body.showPhase(to);
        mob().getNavigation().stop();
        if (StallRoutine.clearsBeats(to)) body.stopBeats();
        switch (to) {
            case SIGN_UP, SIGN_DOWN -> {
                if (signStand != null && flatDistance(signStand) > 1.0) {    // a long walk timed out: he hangs it from where it hangs
                    mob().snapTo(signStand.x, signStand.y, signStand.z, mob().getYRot(), 0f);
                    mob().getNavigation().stop();
                }
                // up now but unseen: the client shows it when his hand reaches the wall in the clip it plays
                // (StallSignClock); on the way down it lingers, unseen once his hand has taken it
                if (to == StallRoutine.Phase.SIGN_UP) hangSign();
            }
            case UNPACK -> {
                if (flatDistance(standPoint) > 0.3) {                 // he could not get there in time: put him there
                    mob().snapTo(standPoint.x, standPoint.y, standPoint.z, stallYaw, 0f);
                    mob().getNavigation().stop();
                }
                holdStill();                                         // no slide on from his walk while he lays them out
                standPoint = feet();
            }
            case TRADING -> {
                if (from == StallRoutine.Phase.UNPACK) {
                    standPoint = feet();                             // his goods' display stands exactly where he drew them
                    setUpDisplay();
                }
            }
            case WANDER -> {
                stroll.clear();
                pause = 20;
                peekNext = false;
            }
            case RETURN, CLOSING -> {
                stroll.clear();
                stroll.addAll(wander.pathHome(tileAt()));
                peekTicks = 0;
                peekAt = null;
                settleTicks = 0;
            }
            // let go, not removed: it lingers a few ticks (unseen once his client sees PACK_UP), so the goods never blink
            // out between its removal and his phase reaching the client a tick later
            case PACK_UP -> {
                display = null;
                if (flatDistance(standPoint) > 0.01) {                // timed out before he settled: put him on it
                    mob().snapTo(standPoint.x, standPoint.y, standPoint.z, stallYaw, 0f);
                }
                holdStill();
            }
            case WALK_OFF -> {
                offSpot = offSpot();
                signEntity = null;                                  // let go: it removes itself a few ticks on
            }
            case NONE -> {
                takeDownAll();
                running = false;
                body.showStanding();
            }
            default -> { }
        }
    }

    /** Every tick of a step. */
    private void during(StallRoutine.Phase now) {
        switch (now) {
            case SIGN_UP, SIGN_DOWN -> face(yawOf(sign.facing().opposite()));
            case UNPACK, PACK_UP, RISE -> face(stallYaw);
            case TRADING -> {
                if (!body.facesSeller()) turnToward(faceDoor ? tradeYaw : stallYaw);
                if (beatsHeld()) break;                             // a game's clip or a talk has his body: no beat, no tidy
                MerchantKind kind = body.kind();
                // left alone: a tidy soon (his stroll comes after IDLE_BEFORE_WANDER, his beats only every 20-40 s)
                boolean alone = !StallWander.someoneNear(plan.frame().stand(), body.customersAt(), SOMEONE_NEAR);
                if (alone && !wasAlone) soonTidy = SOON_TIDY_MIN + mob().getRandom().nextInt(SOON_TIDY_SPREAD + 1);
                if (!alone) soonTidy = -1;
                wasAlone = alone;
                if (tidyTicks > 0) {                                // tidying: anyone walking up stops it
                    tidyTicks--;
                    if (StallWander.someoneNear(plan.frame().stand(), body.customersAt(), TIDY_STOP)) {
                        body.stopBodyClip();
                        tidyTicks = 0;
                    }
                } else {
                    boolean due = tradeBeats.tickWalking(true);
                    boolean soon = soonTidy > 0 && --soonTidy == 0;
                    String beat = soon || due ? nextTradeBeat(kind, soon && !due) : null;
                    if (beat != null) {
                        body.playTradeBeat(beat);
                        if (!kind.tradeBeats().contains(beat)) tidyTicks = MerchantClipLengths.ticks(kind, beat, 60);
                    }
                }
            }
            case WANDER -> stroll();
            default -> { }
        }
    }

    /** Someone this near his stand (blocks) stops his tidying: he turns back to trade. */
    static final double TIDY_STOP = 4.0;
    /** Ticks left of the tidying clip playing (0: none). */
    private int tidyTicks;
    /** Left alone at his counter, he tidies after 1 to 2 s (before his stroll at {@link StallRoutine#IDLE_BEFORE_WANDER}). */
    static final int SOON_TIDY_MIN = 20, SOON_TIDY_SPREAD = 20;
    /** Ticks to the tidy he does soon after being left alone (-1: none due). */
    private int soonTidy = -1;
    /** Nobody was near last tick (TRADING only). */
    private boolean wasAlone;
    /** Game time until which a game's clip plays on his body (the coin flip): no beat, no tidy, no stroll, no pack-up. */
    private long heldUntil;
    /** The same for a talk with a seller, who renews it every tick. */
    private long talkHeldUntil;

    /**
     * A game's clip (the Large's coin flip) plays on his body for {@code ticks}: his trading beats and tidying wait, a tidy
     * playing is let go (not stopped: the game's clip has taken its place), and he neither strolls off nor starts packing
     * up till it ends. Call it as the clip is triggered.
     */
    public void holdBeatsFor(int ticks) {
        if (ticks <= 0) return;
        heldUntil = Math.max(heldUntil, mob().level().getGameTime() + ticks);
        tidyTicks = 0;
        soonTidy = -1;
    }

    /** A villager has a move at his counter's barrel: a tidy playing stops, as when a customer walks up, and none begins for {@code ticks}. */
    public void keepBarrelClear(int ticks) {
        if (tidyTicks > 0) body.stopBodyClip();
        holdBeatsFor(ticks);
    }

    /**
     * A seller talks to him: like {@link #holdBeatsFor}, and on his way to his stand he stays where he is. A gesture
     * playing as the talk begins stops, but never a game's clip. Call it every tick of the talk, for a few ticks each:
     * so a talk that broke off lets him go at once.
     */
    public void holdForTalk(int ticks) {
        if (!beatsHeld()) body.stopBeats();
        talkHeldUntil = Math.max(talkHeldUntil, mob().level().getGameTime() + ticks);
        tidyTicks = 0;
        soonTidy = -1;
    }

    private boolean talkHeld() { return mob().level().getGameTime() < talkHeldUntil; }

    /** Held by a talk on his way to his stand or his sign: the walk and its time limit (which puts him there) wait. */
    public boolean waitsForTalk() {
        return running && talkHeld() && StallRoutine.waitsForTalk(routine.phase());
    }

    private boolean beatsHeld() { return mob().level().getGameTime() < heldUntil || talkHeld(); }

    /**
     * His next gesture at the counter (plan 2026-12-19-merchant-rare-item-tidy B2): with nobody within
     * {@link #SOMEONE_NEAR}, one time in two he tidies (wipes a free barrel top, brushes his coat, straightens one of his
     * laid-out goods); else his trading beat, if he has any. {@code tidyOnly}: the tidy soon after he is left alone, a
     * tidy or nothing. Null: nothing this time.
     */
    private String nextTradeBeat(MerchantKind kind, boolean tidyOnly) {
        java.util.List<String> tidy = new java.util.ArrayList<>();
        boolean alone = !StallWander.someoneNear(plan.frame().stand(), body.customersAt(), SOMEONE_NEAR);
        if (alone) {
            boolean seated = seated(plan.layout());
            // the wipe and nudges reach for his barrel and goods: only when he faces his stall, not a door
            boolean facesStall = !faceDoor || Math.abs(net.minecraft.util.Mth.wrapDegrees(tradeYaw - stallYaw)) < 10f;
            for (String b : kind.tidyBeats()) {
                // wiping: only a real barrel with nothing set on it, standing at it
                if (b.equals(MerchantKind.TIDY_WIPE) && (seated || !facesStall || space == null || !space.hasBarrel() || plan.layout().needsBarrel()))
                    continue;
                tidy.add(b);
            }
            String nudge = StallLayouts.tidyNudgeClip(plan.layout(), plan.variant());
            if (nudge != null && facesStall) tidy.add(nudge);
            tidy.removeIf(c -> MerchantClipLengths.ticks(kind, c, -1) <= 0);   // not in his animation file (yet)
        }
        if (tidyOnly) return tidy.isEmpty() ? null : tradeBeats.pick(tidy);
        boolean tidyNow = !tidy.isEmpty() && (kind.tradeBeats().isEmpty() || "tidy".equals(tradeBeats.pick(java.util.List.of("tidy", "trade"))));
        if (tidyNow) return tradeBeats.pick(tidy);
        return kind.tradeBeats().isEmpty() ? null : tradeBeats.pick(kind.tradeBeats());
    }

    /** Wandering: a pause, a stroll, a pause; a stroll to the door ends in a look out. */
    private void stroll() {
        if (peekTicks > 0) {
            if (--peekTicks == 0) peekAt = null;
            return;
        }
        if (!stroll.isEmpty()) return;
        if (peekNext) {
            peekNext = false;
            if (doorOut != null) {
                peekTicks = PEEK_TICKS;
                Tile d = space.doorInside();
                peekAt = new Vec3(d.x() + 0.5 + doorOut.dx() * 4, mob().getEyeY(), d.z() + 0.5 + doorOut.dz() * 4);
                return;
            }
        }
        if (pause > 0) {
            pause--;
            return;
        }
        StallWander.Stroll next = wander.next();
        stroll.addAll(next.path());
        pause = next.pauseTicks();
        peekNext = next.peek();
    }

    /**
     * Back at his stand to close (CLOSING): once near, he is set exactly on the spot his goods lie at, stopped and
     * turned to his counter, and given {@link #SETTLE_TICKS} for his client to glide him there before he packs up. He
     * picks the goods up from where he draws them, so any gap left (up to {@link #AT_STAND}) or a turn still under
     * way would make them jump or swing as the display hands them back.
     */
    private boolean settledAtStand() {
        if (!stroll.isEmpty() || flatDistance(standPoint) >= AT_STAND) {
            settleTicks = 0;
            return false;
        }
        if (settleTicks == 0) {
            mob().snapTo(standPoint.x, standPoint.y, standPoint.z, mob().getYRot(), 0f);
            holdStill();
        }
        // turned back from the door before the goods are handed back to him (they are laid out on his stall's facing)
        if (!turnToward(stallYaw)) return false;
        return ++settleTicks > SETTLE_TICKS;
    }

    /** Stops him where he is: no path, no step left in his move control, no slide from his walking speed. */
    private void holdStill() {
        PathfinderMob m = mob();
        m.getNavigation().stop();
        m.getMoveControl().setWantedPosition(m.getX(), m.getY(), m.getZ(), 0);
        m.setZza(0);
        m.setXxa(0);
        m.setDeltaMovement(0, m.getDeltaMovement().y, 0);
    }

    /** Where his feet are: on the ground his own height (a carpet, a slab), else the stall's floor. */
    private Vec3 feet() {
        PathfinderMob m = mob();
        return new Vec3(m.getX(), m.onGround() ? m.getY() : floorY, m.getZ());
    }

    private void setUpDisplay() {
        if (plan.layout() == StallLayouts.FALLBACK) return;          // his pack stays on him: nothing is laid out
        StallDisplayEntity d = Legacy.create(DynamicVillages.STALL_DISPLAY.get(), mob().level());
        if (d == null) return;
        d.snapTo(standPoint.x, standPoint.y, standPoint.z, stallYaw, 0f);
        d.setOwner(mob(), body.kind());
        d.setLayout(plan.layout(), plan.variant());
        if (mob().level().addFreshEntity(d)) display = d;
    }

    private void hangSign() {
        StallSignEntity s = Legacy.create(DynamicVillages.STALL_SIGN.get(), mob().level());
        if (s == null) return;
        Tile w = sign.wall();
        Dir out = sign.facing();
        float yaw = yawOf(out);
        s.snapTo(w.x() + 0.5 + out.dx() * 0.52, doorY + 0.5, w.z() + 0.5 + out.dz() * 0.52, yaw, 0f);
        s.setOwner(mob(), body.kind());
        if (mob().level().addFreshEntity(s)) signEntity = s;
    }

    /** Removes his goods' display and his sign now (he is going, or the visit ended). */
    public void takeDownAll() {
        if (display != null) display.discard();
        display = null;
        if (signEntity != null) signEntity.discard();
        signEntity = null;
    }

    /** Off he goes: out of a room's door and 7 blocks on, else 8 blocks to his right. */
    private Vec3 offSpot() {
        if (doorOut != null) {
            Tile d = space.doorInside();
            return new Vec3(d.x() + 0.5 + doorOut.dx() * 7, doorY, d.z() + 0.5 + doorOut.dz() * 7);
        }
        return mob().position().add(Vec3.directionFromRotation(0, stallYaw + 90f).scale(8));
    }

    /** The way out of a room through its door (the door's inside tile's neighbour that is neither floor nor wall). */
    private static Dir doorOut(StallSpace s) {
        if (s.doorInside() == null) return null;
        for (Dir d : Dir.values()) {
            Tile n = s.doorInside().plus(d.dx(), d.dz());
            if (!s.floor().contains(n) && !s.walls().contains(n)) return d;
        }
        return null;
    }

    /**
     * The way he faces while he trades: toward the door's inside tile of a room stall, turned at most a quarter from
     * the stall's facing (never his back to the barrel). Open stalls and seated merchants keep the stall's facing.
     */
    private float tradeYaw(StallSpace s, StallPlan p) {
        float base = yawOf(p.frame().forward());
        if (!s.room() || s.doorInside() == null || seated(p.layout())) return base;
        Tile stand = p.frame().stand(), door = s.doorInside();
        int dx = door.x() - stand.x(), dz = door.z() - stand.z();
        if (dx == 0 && dz == 0) return base;
        float toDoor = (float) Math.toDegrees(Math.atan2(-dx, dz));
        float off = net.minecraft.util.Mth.clamp(net.minecraft.util.Mth.wrapDegrees(toDoor - base), -90f, 90f);
        return base + off;
    }

    /** Turns him a step toward {@code yaw}; true once he faces it. Smooth: the body's last turn is left for drawing. */
    private boolean turnToward(float yaw) {
        PathfinderMob m = mob();
        float diff = net.minecraft.util.Mth.wrapDegrees(yaw - m.getYRot());
        boolean there = Math.abs(diff) <= TURN_STEP;
        float next = there ? yaw : m.getYRot() + Math.signum(diff) * TURN_STEP;
        m.setYRot(next);
        m.setYBodyRot(next);
        return there;
    }

    private void face(float yaw) {
        PathfinderMob m = mob();
        m.setYRot(yaw);
        m.setYBodyRot(yaw);
        m.yBodyRotO = yaw;
    }

    /** Minecraft's yaw for a facing (south 0, west 90, north 180, east -90). */
    public static float yawOf(Dir d) {
        return (float) Math.toDegrees(Math.atan2(-d.dx(), d.dz()));
    }

    private Tile tileAt() { return new Tile((int) Math.floor(mob().getX()), (int) Math.floor(mob().getZ())); }

    private Vec3 middle(Tile t) { return new Vec3(t.x() + 0.5, floorY, t.z() + 0.5); }

    private double flatDistance(Vec3 to) {
        if (to == null) return Double.MAX_VALUE;
        double dx = to.x - mob().getX(), dz = to.z - mob().getZ();
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** His clips' lengths, from the animation files in this mod's jar (a server has no client assets to ask). */
    private static synchronized void readClipLengths() {
        if (clipLengthsRead) return;
        clipLengthsRead = true;
        MerchantClipLengths.load(model -> {
            try (InputStream in = StallVisit.class.getResourceAsStream(
                    "/assets/" + DynamicVillages.MODID + "/animations/entity/" + model + ".animation.json")) {
                return in == null ? null : new String(in.readAllBytes(), StandardCharsets.UTF_8);
            } catch (IOException e) {
                return null;
            }
        });
    }
}
