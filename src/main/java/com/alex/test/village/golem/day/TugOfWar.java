package com.alex.test.village.golem.day;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.network.TugRopePayload;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.golem.GolemMove;
import com.alex.test.village.golem.VillageGolem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;

/**
 * A golem on one end of a rope, four to six villagers on the other. Everybody has a fixed place on the {@link GameStrip} and goes by one clock
 * ({@link TugPull}); the rope is drawn between them by the clients. Whoever leaves lets go and it goes on; below {@link #FEWEST_GO_ON} nobody wins.
 */
public final class TugOfWar extends GolemGame {

    static final int FEWEST = 4, MOST = 6, FEWEST_GO_ON = 3;
    /** How long they are waited for, and how much earlier than the clock says a villager's move is begun: that long it blends in. */
    private static final int GATHER_TICKS = 1300, SETS_OFF_WITHIN = 240, BLEND = VillagerAnimationState.WORK_BLEND_TICKS, START_DELAY = 4;
    /** After it is decided: the last of their moves, and a moment more. */
    private static final int AFTER = 104, SAYS_EVERY = 40;
    /** On the strip: the golem, the first villager from it, from one to the next, and how far beside the rope they stand (TugClips.OFF). Blocks. */
    static final double GOLEM_AT = GameStrip.GOLEM_AT, FIRST = 2.2, APART = 0.72, BESIDE = 5.4 / 16;
    /** How far a villager is turned from looking at the golem (TugClips.TURNED). */
    static final float TURNED = 52;
    /** The moments of the golem's last move: its fists on its chest, or on the ground (tools/golem, GolemTug). */
    private static final int[] THUMPS = {47, 54, 58, 63};
    private static final int FALLS = 15;

    /** One of them. {@code side}: 1 with the golem to its left, -1 to its right. */
    static final class Place {
        final NpcEntity npc;
        final int nth, side;
        boolean there, gone;
        long seen;

        Place(NpcEntity npc, int nth, long now) {
            this.npc = npc;
            this.nth = nth;
            side = nth % 2 == 0 ? 1 : -1;
            seen = now;
        }
    }

    /** What to play from when on, ticks of the clock. */
    record Turn(VillagerAnimationState move, int from) {}

    private final IronGolem golem;
    private final List<Place> places = new ArrayList<>();
    private final long seed;
    private boolean golemThere;
    private long startAt = -1, golemSeen;
    @Nullable private TugPull pull;
    /** Which way each pulls in each round. */
    private boolean[][] digs = new boolean[0][];
    /** Decided in a test before it begins; null: by the dice. */
    @Nullable private Boolean fixed;

    TugOfWar(ServerLevel level, UUID village, GameStrip strip, IronGolem golem, List<NpcEntity> pullers) {
        super(level, village, strip);
        this.golem = golem;
        golemSeen = since;
        for (NpcEntity npc : pullers) places.add(new Place(npc, places.size(), since));
        seed = level.random.nextLong();
    }

    public void decide(boolean villagersWin) { fixed = villagersWin; }

    /** The one this golem is wanted at, or null. */
    @Nullable
    public static TugOfWar of(IronGolem golem) {
        for (GolemGame game : all()) if (game instanceof TugOfWar tug && tug.golem == golem) return tug;
        return null;
    }

    IronGolem golem() { return golem; }
    List<Place> places() { return places; }

    // =========================================================================
    // Where everybody is
    // =========================================================================

    /** Ticks since the hands go down for the rope; less than 0 before that, a lot less while they gather. */
    public int clock() { return startAt < 0 ? -1000 : (int) (level.getGameTime() - startAt); }

    double shift() { return pull == null ? 0 : pull.at(clock()); }

    /** Where the golem has to stand now. */
    public Vec3 golemSpot() { return strip.at(GOLEM_AT + shift(), 0); }

    public float golemYaw() { return strip.along().toYRot(); }

    Vec3 spotOf(Place place) {
        double ahead = GOLEM_AT + FIRST + APART * place.nth + shift();
        // Looking at the golem its left is the strip's right.
        return strip.at(ahead, -BESIDE * place.side);
    }

    /** The tile beside the rope from which the place is only a step to the side. */
    BlockPos tileOf(Place place) {
        return strip.tile((int) Math.round(GOLEM_AT + FIRST + APART * place.nth), -place.side);
    }

    float yawOf(Place place) { return strip.along().getOpposite().toYRot() + TURNED * place.side; }

    // =========================================================================
    // Who does what when
    // =========================================================================

    /** Whether a loop of that turn starts again right now: the moment to join in without being out of time. */
    boolean isRoundStart(Turn turn) { return (clock() + BLEND - turn.from) % TugPull.ROUND == 0; }

    /** The move this one is in now, or null: none yet, or none any more. */
    @Nullable
    Turn turnOf(Place place) {
        int clock = clock() + BLEND;
        if (pull == null || clock < 0) return null;
        int end = pull.end();
        if (clock >= end) return clock >= end + BLEND + 96 ? null : of(place, pull.villagersWin ? VillagerAnimationState.TUG_WIN : VillagerAnimationState.TUG_LOSE, end);
        int round = TugPull.roundAt(clock);
        if (round < 0) return of(place, VillagerAnimationState.TUG_TAKE, 0);
        if (pull.slips(round) == place.nth) return of(place, VillagerAnimationState.TUG_SLIP, TugPull.TAKE + round * TugPull.ROUND);
        boolean dig = digs[place.nth][round];
        // The same way again is one loop that goes on.
        int from = round;
        while (from > 0 && digs[place.nth][from - 1] == dig && pull.slips(from - 1) != place.nth) from--;
        return of(place, dig ? VillagerAnimationState.TUG_DIG : VillagerAnimationState.TUG_HEAVE, TugPull.TAKE + from * TugPull.ROUND);
    }

    private static Turn of(Place place, VillagerAnimationState move, int from) {
        return new Turn(place.side > 0 ? move : move.mirroredOnTheRope(), from);
    }

    @Nullable
    Place placeOf(NpcEntity npc) {
        for (Place place : places) if (place.npc == npc && !place.gone) return place;
        return null;
    }

    /** From the golem's goal, every tick it is at it. */
    public void golemIsThere(boolean onItsSpot) {
        golemSeen = level.getGameTime();
        golemThere |= onItsSpot;
    }

    public void golemLeaves(String why) {
        if (isOver() || playedOut()) return;
        if (!golemThere) GolemDay.didNotCome(village, golem);
        end("the golem " + why);
    }

    /** Once it is decided it counts as played, whatever calls the golem away while they still cheer. True: then it is over now. */
    private boolean playedOut() {
        if (pull == null || clock() < pull.end()) return false;
        for (Place place : places) if (!place.gone) thank(place.npc, com.alex.test.village.brain.DiaryMoments.What.TUG);
        finish(pull.villagersWin ? "the villagers won" : "the golem won");
        return true;
    }

    void leave(Place place) {
        if (place.gone) return;
        place.gone = true;
        if (!isOver()) enough();
    }

    private int left() {
        int left = 0;
        for (Place place : places) if (!place.gone) left++;
        return left;
    }

    /** False when too few are left; then it is over and nobody has won. Once it is decided nobody is needed any more. */
    private boolean enough() {
        if (pull != null && clock() >= pull.end()) return true;
        if (left() >= (pull == null ? FEWEST : FEWEST_GO_ON)) return true;
        end("too few are left on the rope");
        return false;
    }

    // =========================================================================
    // While it lasts
    // =========================================================================

    @Override
    void tick() {
        long now = level.getGameTime();
        if (now % 10 == 0) {
            holdStrip();
            for (Place place : places) if (!place.gone) StandClaims.claim(level, tileOf(place), place.npc.getUUID());
        }
        if (!golem.isAlive() || golem.isRemoved() || now - golemSeen > (pull == null ? SETS_OFF_WITHIN : 20)) {
            if (playedOut()) return;
            GolemDay.didNotCome(village, golem);
            end("the golem is gone or busy");
            return;
        }
        for (Place place : places) if (!place.gone && hasLeft(place.npc, place.seen, pull == null)) place.gone = true;
        if (!enough()) return;
        if (pull == null) {
            gather(now);
            return;
        }
        int clock = clock();
        if (now % SAYS_EVERY == 0) say();
        if (clock < 0) return;
        VillageGolem own = VillageGolem.of(golem);
        int end = pull.end();
        if (clock == 0) own.play(GolemMove.TUG);
        else if (clock == end) {
            own.play(pull.villagersWin ? GolemMove.TUG_LOSE : GolemMove.TUG_WIN);
            cheer();
            say();
        }
        if (clock > end) after(clock - end);
        else during(clock);
        if (clock >= end + AFTER) playedOut();
    }

    private void gather(long now) {
        if (now % SAYS_EVERY == 0) say();
        boolean all = golemThere;
        int there = 0;
        for (Place place : places) {
            if (place.gone) continue;
            if (place.there && !isAway(place.seen)) there++;
            else all = false;
        }
        boolean late = isLate(GATHER_TICKS);
        if (!all && !(late && golemThere && there >= FEWEST)) {
            if (late && !golemThere) GolemDay.didNotCome(village, golem);
            if (late) end("somebody never came");
            return;
        }
        // Whoever is still on the way looks for something else to do.
        for (Place place : places) if (!place.there || isAway(place.seen)) place.gone = true;
        begin(now, there);
    }

    private void begin(long now, int pullers) {
        boolean win = fixed != null ? fixed : TugPull.villagersWin(pullers, level.random.nextDouble());
        pull = new TugPull(seed, places.size(), win);
        Random dice = new Random(seed ^ 0x5DEECE66DL);
        digs = new boolean[places.size()][pull.rounds];
        for (boolean[] one : digs) for (int r = 0; r < one.length; r++) one[r] = dice.nextInt(5) < 2;
        startAt = now + START_DELAY + BLEND;
        say();
    }

    /** What there is to see and hear of the pulling. */
    private void during(int clock) {
        if (clock == 17) sound(golem.position(), SoundEvents.LEASH_KNOT_PLACE, 0.8F, 0.8F);
        if (pull.isHeave(clock)) {
            Vec3 feet = golem.position();
            BlockState ground = level.getBlockState(BlockPos.containing(feet.x, feet.y - 0.2, feet.z));
            sound(feet, ground.getSoundType(level, BlockPos.containing(feet.x, feet.y - 0.2, feet.z), golem).getStepSound(), 0.8F, 0.6F);
            sound(strip.middle(), SoundEvents.LEASH_KNOT_BREAK, 0.35F, 0.55F + level.random.nextFloat() * 0.1F);
        }
        int into = clock < TugPull.TAKE ? -1 : (clock - TugPull.TAKE) % TugPull.ROUND, heave = into >= TugPull.HEAVES[1] ? into - TugPull.HEAVES[1] : into - TugPull.HEAVES[0];
        if (into >= 0 && heave >= 0 && heave < TugPull.HEAVE && heave % 4 == 0) {
            dust(golem.position(), 4, 0.35);
            for (Place place : places) if (!place.gone && level.random.nextInt(3) == 0) dust(place.npc.position(), 2, 0.15);
        }
        int round = TugPull.roundAt(clock), who = pull.slips(round);
        if (who >= 0 && !places.get(who).gone && into == 27) {
            Vec3 at = places.get(who).npc.position();
            dust(at, 8, 0.25);
            BlockPos under = BlockPos.containing(at.x, at.y - 0.2, at.z);
            sound(at, level.getBlockState(under).getSoundType(level, under, golem).getFallSound(), 0.8F, 1);
            cheer();
        }
    }

    private void after(int since) {
        Vec3 at = golem.position();
        if (pull.villagersWin) {
            if (since == FALLS) {
                BlockPos under = BlockPos.containing(at.x, at.y - 0.2, at.z);
                sound(at, level.getBlockState(under).getSoundType(level, under, golem).getFallSound(), 1, 0.5F);
                sound(at, SoundEvents.IRON_GOLEM_STEP, 1, 0.6F);
                Vec3 fists = at.add(Vec3.directionFromRotation(0, golem.getYRot()).scale(1.4));
                dust(fists, 14, 0.7);
            }
            if (since == 10 || since == 24) for (Place place : places) if (!place.gone && level.random.nextBoolean()) sound(place.npc.position(), SoundEvents.VILLAGER_CELEBRATE, 0.5F, 0.9F + level.random.nextFloat() * 0.3F);
        } else for (int thump : THUMPS) if (since == thump) sound(at, SoundEvents.IRON_GOLEM_REPAIR, 0.45F, 0.6F + level.random.nextFloat() * 0.08F);
    }

    private void dust(Vec3 at, int many, double wide) {
        BlockState ground = level.getBlockState(BlockPos.containing(at.x, at.y - 0.2, at.z));
        if (!ground.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.08, at.z, many, wide, 0.02, wide, 0.02);
    }

    private void sound(Vec3 at, SoundEvent what, float loud, float pitch) {
        level.playSound(null, at.x, at.y, at.z, what, SoundSource.NEUTRAL, loud, pitch);
    }

    /** Where the rope is and how far they are, for the players near by. Said again and again: whoever comes by late sees it too. */
    private void say() {
        Vec3 from = strip.at(GOLEM_AT, 0);
        double last = FIRST;
        for (Place place : places) if (!place.gone) last = FIRST + APART * place.nth;
        PacketDistributor.sendToPlayersNear(level, null, from.x, from.y, from.z, 96, new TugRopePayload(id, golem.getId(), from, golemYaw(), (float) last, clock(),
                pull == null ? -1 : clock() >= pull.end() ? clock() - pull.end() : isOver() ? 0 : -1, isOver()));
    }

    @Override
    void closed() {
        VillageGolem own = VillageGolem.of(golem);
        if (own.move() == GolemMove.TUG) own.release();
        freeStrip();
        for (Place place : places) StandClaims.release(level, tileOf(place), place.npc.getUUID());
        say();
    }

    @Override
    boolean isOn() { return pull != null; }

    @Override
    Vec3 lookAt() { return strip.at(GOLEM_AT + 1.6 + shift(), 0); }

    @Override
    List<NpcEntity> players() { return places.stream().filter(place -> !place.gone).map(place -> place.npc).toList(); }

    boolean villagersWon() { return pull != null && pull.villagersWin; }

    /** For a test. */
    public String describe() {
        return "tug clock " + clock() + ", golem there " + golemThere + ", left " + left() + " of " + places.size() + ", there " + places.stream().filter(p -> p.there && !p.gone).count()
                + (pull == null ? ", not begun" : ", ends at " + pull.end() + (pull.villagersWin ? ", villagers win" : ", golem wins") + String.format(java.util.Locale.ROOT, ", rope %.2f", shift()))
                + ", watching " + watchers() + (isOver() ? ", over: " + why() : "");
    }
}
