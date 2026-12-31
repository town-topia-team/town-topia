package com.alex.test.village.letters;

import com.alex.test.Tr;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.visitor.NomadEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.log.VillageLog;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.visitors.NewcomerWalk;
import com.alex.test.village.visitors.TravelerGatheringSpots;
import com.alex.test.village.visitors.TravelerLifecycleRules;
import com.alex.test.village.visitors.TravelerNight;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import javax.annotation.Nullable;

/**
 * The first day of somebody who wrote a letter: walks to the Town Hall, is greeted, takes their letter down, goes to the
 * place they asked for, waits for a player, shows the job once and so opens it. After that they are a guest like any nomad
 * for three days ({@link #tick} answers false and the nomads' own code takes over), to be hired with the job's token.
 */
public final class NewcomerVisit {

    /** Saved by name. */
    private enum Phase { ARRIVING, GREETING, LETTER, TO_WORK, WAITING, SHOWING, DONE }

    private static final int GREETING_TICKS = 90;
    private static final int LETTER_TICKS = 50;
    private static final int MOST_GREETERS = 3;
    /** A player this near is watching. */
    private static final double WATCHING_SQR = 14 * 14;
    /** A player in the village who does not come over: they start without them after this long. */
    private static final int PATIENCE_TICKS = 2_400;
    private static final int DAYS_AS_GUEST = 3;
    /** Longer without a tick (a flight, a swim, a trade window): a scene begins again. */
    private static final int BROKEN_OFF_TICKS = 5;

    private final NomadEntity npc;
    private Phase phase = Phase.ARRIVING;
    private int phaseTicks;
    private int beat;
    private int beatTicks;
    private long lastTick = -1L;
    private boolean toldWhere;
    @Nullable private VisitScene.Spot spot;
    @Nullable private BlockPos board;

    public NewcomerVisit(NomadEntity npc) { this.npc = npc; }

    /** They have shown what they can do: a guest now. */
    public boolean isDone() { return phase == Phase.DONE; }

    /** For the test command. */
    public String state() { return phase + " " + phaseTicks + " beat " + beat; }

    /** One tick of the visit; false when the ordinary nomad life goes on instead. */
    public boolean tick(ServerLevel level) {
        Newcomer who = npc.newcomer();
        VillageManager village = village(level);
        if (who == null || village == null || phase == Phase.DONE || village.getGraph() == null) return false;
        long now = level.getGameTime();
        boolean brokenOff = lastTick >= 0 && now - lastTick > BROKEN_OFF_TICKS;
        lastTick = now;
        if (village.raids().isBusy()) {
            if (phase == Phase.SHOWING) go(Phase.TO_WORK);
            return false;
        }
        if (brokenOff && (phase == Phase.SHOWING || phase == Phase.WAITING)) go(Phase.TO_WORK);
        phaseTicks++;
        switch (phase) {
            case ARRIVING -> {
                if (NewcomerWalk.tick(npc, level, village, TravelerGatheringSpots.claimAtTownHall(npc, level, village))) go(Phase.GREETING);
            }
            case GREETING -> greet(village);
            case LETTER -> takeLetter(who, level, village);
            case TO_WORK -> {
                if (spot == null) spot = where(who, level, village);
                if (NewcomerWalk.tick(npc, level, village, spot.stand())) go(Phase.WAITING);
            }
            case WAITING -> { return await(who, level, village); }
            case SHOWING -> show(who, level, village);
            case DONE -> { return false; }
        }
        return true;
    }

    private void go(Phase next) {
        if (phase == Phase.SHOWING) dropProps();
        phase = next;
        phaseTicks = 0;
        beat = 0;
        beatTicks = 0;
        if (next == Phase.TO_WORK) spot = null;
        npc.setActivityLabel(switch (next) {
            case ARRIVING -> "arriving";
            case GREETING, LETTER -> "saying hello";
            case TO_WORK -> "looking at their workplace";
            case WAITING -> "waiting for you to watch";
            case SHOWING -> "showing their work";
            case DONE -> "hoping to stay";
        });
    }

    /** Up to three villagers standing near look round and say hello. */
    private void greet(VillageManager village) {
        npc.holdStillForAnimation();
        if (phaseTicks == 5) {
            npc.setAnimation(VillagerAnimationState.TALK_HELLO);
            npc.showBubble(ThoughtIcon.EMOTE_GREETING, true, 60);
            int greeters = 0;
            for (VillagerModel model : village.getVillagers()) {
                NpcEntity villager = model.puppet();
                if (villager == null || villager.isSleeping() || villager.distanceToSqr(npc) > 144) continue;
                villager.getLookControl().setLookAt(npc, 30F, 30F);
                villager.showBubble(ThoughtIcon.EMOTE_GREETING, true, 60);
                // Only somebody standing about waves; whoever works or walks keeps at it.
                if (villager.getAnimation() == VillagerAnimationState.IDLE && villager.getNavigation().isDone()) {
                    villager.setAnimation(VillagerAnimationState.TALK_HELLO);
                }
                if (++greeters >= MOST_GREETERS) break;
            }
        }
        if (phaseTicks >= GREETING_TICKS) {
            npc.setAnimation(VillagerAnimationState.IDLE);
            go(Phase.LETTER);
        }
    }

    /** Their letter comes off the board; without one hanging, or without a board, straight on to work. */
    private void takeLetter(Newcomer who, ServerLevel level, VillageManager village) {
        LettersData data = LettersData.get(level.getServer());
        if (phaseTicks == 1) {
            board = data.of(village).letters().contains(who) ? VillageBoards.standBefore(village, level, npc.blockPosition()) : null;
        }
        if (board == null) {
            go(Phase.TO_WORK);
            return;
        }
        if (beatTicks == 0) {
            if (!NewcomerWalk.tick(npc, level, village, board)) return;
            BlockPos hangs = VillageBoards.nearest(village, level, board);
            if (hangs != null) face(Vec3.atCenterOf(hangs));
            npc.setAnimation(VillagerAnimationState.IDLE);
            npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
        }
        npc.holdStillForAnimation();
        if (++beatTicks == 10) {
            data.of(village).letterTakenDown(who, TravelerLifecycleRules.dayIndex(level.getDayTime()));
            data.setDirty();
            VillageBoards.changed(village, level);
            npc.holdDisplayItem(new ItemStack(net.minecraft.world.item.Items.PAPER), level.getGameTime() + LETTER_TICKS - 10);
            level.playSound(null, npc, SoundEvents.BOOK_PAGE_TURN, SoundSource.NEUTRAL, 1F, 1F);
        }
        if (beatTicks >= LETTER_TICKS) go(Phase.TO_WORK);
    }

    private VisitScene.Spot where(Newcomer who, ServerLevel level, VillageManager village) {
        VisitScene.Spot there = VisitScene.spot(who, village, level, npc);
        return there != null ? there : new VisitScene.Spot(TravelerGatheringSpots.claimAtTownHall(npc, level, village), null);
    }

    /** Until somebody is there to see it. At night, with nobody around, they camp like any guest and come back. */
    private boolean await(Newcomer who, ServerLevel level, VillageManager village) {
        boolean inVillage = false, watching = false;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            double far = player.distanceToSqr(npc);
            watching |= far <= WATCHING_SQR;
            inVillage |= far <= WATCHING_SQR || village.contains(player.blockPosition());
        }
        if (!inVillage && TravelerNight.takesOver(npc, level)) {
            phaseTicks = 0;
            return false;
        }
        npc.holdStillForAnimation();
        turn();
        if (!inVillage) {
            phaseTicks = 0;
            return true;
        }
        if (!toldWhere) {
            toldWhere = true;
            Building at = VisitScene.workplace(who, village, npc.blockPosition());
            LettersClock.tell(village, level, OpenJobs.villageLine(at != null
                    ? Tr.c("chat.dynamicvillages.letters.watch_at", "%s is at the %s and wants to show you something. Go and have a look!",
                            who.fullName(), at.getDisplayName())
                    : who == Newcomer.DRUID && spot != null && spot.face() != null
                    ? Tr.c("chat.dynamicvillages.letters.watch_flowers", "%s is at your flowers and wants to show you something. Go and have a look!", who.fullName())
                    : Tr.c("chat.dynamicvillages.letters.watch_hall", "%s is at the Town Hall and wants to show you something. Go and have a look!", who.fullName())));
        }
        if (phaseTicks % 200 == 60) npc.showBubble(ThoughtIcon.EMOTE_GREETING, true, 60);
        if (watching && phaseTicks >= 30 || phaseTicks >= PATIENCE_TICKS) go(Phase.SHOWING);
        return true;
    }

    private void show(Newcomer who, ServerLevel level, VillageManager village) {
        List<VisitScene.Beat> beats = VisitScene.beats(who);
        npc.holdStillForAnimation();
        turn();
        VisitScene.Beat now = beats.get(beat);
        if (beatTicks == 0) {
            npc.clearDisplayItem();
            if (!now.hand().isEmpty()) npc.holdDisplayItem(now.hand(), level.getGameTime() + now.ticks() + 20);
            npc.setCookProp(NpcEntity.previewCookProp(now.clip()));
            npc.startWorkAnimation(now.clip(), 1F);
        }
        VisitScene.tick(who, npc, level, village, now, beat, beatTicks);
        if (++beatTicks < now.ticks()) return;
        beatTicks = 0;
        if (++beat < beats.size()) return;
        ItemStack left = VisitScene.leaveBehind(who, npc, level, village);
        go(Phase.DONE);
        npc.setAnimation(VillagerAnimationState.IDLE);
        opened(who, level, village, left);
    }

    private void dropProps() {
        npc.clearDisplayItem();
        npc.setCookProp(ItemStack.EMPTY);
    }

    /** The job is open: the bell, what it means, and whom they know. */
    private void opened(Newcomer who, ServerLevel level, VillageManager village, ItemStack left) {
        LettersData data = LettersData.get(level.getServer());
        long today = TravelerLifecycleRules.dayIndex(level.getDayTime());
        boolean first = !data.of(village).isOpen(who);
        data.of(village).met(who, today);
        data.rememberFor(village, who);
        data.setDirty();
        VillageBoards.changed(village, level);
        village.nomads().stayUntil(npc.getUUID(), leaveTime(level));

        BlockPos bell = village.getBellPos();
        level.playSound(null, bell, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2F, 1F);
        Component job = OpenJobs.jobName(who);
        if (!left.isEmpty()) {
            LettersClock.tell(village, level, OpenJobs.villageLine(Tr.c("chat.dynamicvillages.letters.left",
                    "%s left something in your Storage: %s.", who.fullName(), left.getHoverName())));
        }
        LettersClock.tell(village, level, OpenJobs.villageLine(first
                ? Tr.c("chat.dynamicvillages.letters.opened", "New job: %s! The Mayor sells its token from now on.", job)
                : Tr.c("chat.dynamicvillages.letters.met", "You have met %s, the %s.", who.fullName(), job)));
        LettersClock.tell(village, level, Tr.c("chat.dynamicvillages.letters.hire",
                "Use the %s token on %s to hire them. They stay as a guest for %s days.", job, who.fullName(), DAYS_AS_GUEST)
                .withStyle(ChatFormatting.GRAY));
        Newcomer friend = data.of(village).nextToMeet(VillageLook.at(village, level, false), data.knownTo(village));
        if (friend != null) {
            LettersClock.tell(village, level, Tr.c("chat.dynamicvillages.letters.knows",
                    "%s knows somebody else for you: %s (%s).", who.fullName(), friend.fullName(), OpenJobs.jobName(friend))
                    .withStyle(ChatFormatting.GRAY));
        }
        VillageLog.record(village, level, VillageLog.Kind.JOB,
                Tr.c("log.dynamicvillages.job_opened", "%s showed the village the job of %s", who.fullName(), job),
                Tr.c("log.dynamicvillages.job_opened.detail", "Its token is on sale at the Mayor."), npc.blockPosition());
    }

    /** The evening of the third day from now. */
    private static long leaveTime(ServerLevel level) {
        long clock = Math.floorMod(level.getDayTime(), TravelerLifecycleRules.DAY_TICKS);
        return level.getGameTime() + DAYS_AS_GUEST * TravelerLifecycleRules.DAY_TICKS
                + TravelerLifecycleRules.DEPARTURE_WINDOW_START - clock;
    }

    /** Setting off home, not hired. */
    public void setsOff(ServerLevel level) {
        VillageManager village = village(level);
        Newcomer who = npc.newcomer();
        if (village == null || who == null || phase != Phase.DONE) return;
        LettersClock.tell(village, level, OpenJobs.villageLine(Tr.c("chat.dynamicvillages.letters.moves_on",
                "%s moves on. The job of %s stays open.", who.fullName(), OpenJobs.jobName(who))));
    }

    public void died(ServerLevel level) {
        VillageManager village = village(level);
        Newcomer who = npc.newcomer();
        if (village == null || who == null) return;
        LettersData data = LettersData.get(level.getServer());
        boolean open = data.of(village).hasMet(who);
        data.of(village).visitEnded(npc.getUUID(), TravelerLifecycleRules.dayIndex(level.getDayTime()), true);
        data.setDirty();
        VillageBoards.changed(village, level);
        village.nomads().finishNomad(npc.getUUID(), level.getGameTime(), "died");
        LettersClock.tell(village, level, OpenJobs.villageLine(open
                ? Tr.c("chat.dynamicvillages.letters.died_open", "%s has died. The job of %s stays open.", who.fullName(), OpenJobs.jobName(who))
                : Tr.c("chat.dynamicvillages.letters.died", "%s died before they could show you their work. Another letter will come in a few days.",
                        who.fullName())));
    }

    /** Gone from the world alive: hired, moved on, or lost far away. */
    public void ended(ServerLevel level) {
        VillageManager village = village(level);
        if (village == null) return;
        LettersData data = LettersData.get(level.getServer());
        data.of(village).visitEnded(npc.getUUID(), TravelerLifecycleRules.dayIndex(level.getDayTime()), false);
        data.setDirty();
    }

    private void turn() {
        if (spot != null && spot.face() != null) face(spot.face());
    }

    private void face(Vec3 at) {
        double dx = at.x - npc.getX(), dz = at.z - npc.getZ();
        if (dx * dx + dz * dz < 0.01) return;
        float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        npc.getLookControl().setLookAt(at.x, npc.getEyeY() - 0.4, at.z);
    }

    @Nullable
    private VillageManager village(ServerLevel level) {
        return npc.getVillageId() == null ? null : VillageManagerRegistry.get(level.getServer()).get(npc.getVillageId());
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("phase", phase.name());
        tag.putBoolean("told", toldWhere);
        return tag;
    }

    /** A scene cut off by leaving the game begins again from the walk to it. */
    public void load(CompoundTag tag) {
        for (Phase each : Phase.values()) if (each.name().equals(tag.getString("phase"))) phase = each;
        if (phase == Phase.WAITING || phase == Phase.SHOWING) phase = Phase.TO_WORK;
        toldWhere = tag.getBoolean("told");
    }
}
