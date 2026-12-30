package com.alex.test.village.raid.toller;

import com.alex.test.ModSounds;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.AStarPathfinder;
import com.alex.test.village.NavGraph;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.CalledActivity;
import com.alex.test.village.raid.RaidKidnap;
import com.alex.test.village.social.MemoryTopic;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.core.ProfessionSkill;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Whom his toll calls (docs/features/raids/2026-12-27-toller-raid.plan.md): some who can walk to him, the best known first. Server only. */
final class TollerCalling {

    /** So many ways are looked for at one toll at most, and nobody further off than this (blocks) is thought of. */
    private static final int WAYS = 14;
    private static final double FAR = 30;
    /** He calls a defender only where at least so many others are on their feet. */
    private static final int DEFENDERS_LEFT = 2;

    private record Choice(VillagerModel model, int known, double off, float luck) {}

    private final Toller toller;

    TollerCalling(Toller toller) {
        this.toller = toller;
    }

    /** His toll has rung: whom he called. Nobody while someone is still on the way to him. */
    List<NpcEntity> ring(ServerLevel level, VillageManager village) {
        List<NpcEntity> called = new ArrayList<>();
        for (CalledActivity one : heldNow(village)) if (one.isOnItsWay()) return called;
        int most = TollerHarder.called(CallRules.howMany(TollerTaken.atHome(village)), toller.step());
        boolean defender = false;
        for (Choice choice : choices(level, village)) {
            if (called.size() >= most) break;
            // One defender at most: somebody has to be left to hold it back.
            if (choice.model.puppet().getProfession().isDefender()) {
                if (defender) continue;
                defender = true;
            }
            called.add(call(level, choice.model));
        }
        return called;
    }

    /** That one, however far: null when it cannot be called or has no way to him. */
    @Nullable
    NpcEntity callByName(ServerLevel level, VillageManager village, String name) {
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.getName().getString().toLowerCase(java.util.Locale.ROOT).contains(name.toLowerCase(java.util.Locale.ROOT))) continue;
            if (mayBeCalled(level, model, true) && way(village, npc) >= 0) return call(level, model);
        }
        return null;
    }

    private NpcEntity call(ServerLevel level, VillagerModel model) {
        NpcEntity npc = model.puppet();
        model.brain().forceActivity(new CalledActivity(toller));
        level.playSound(null, npc.getX(), npc.getEyeY(), npc.getZ(), ModSounds.TOLLER_CALLING.get(), SoundSource.HOSTILE, 1.6F, 1);
        return npc;
    }

    boolean isSomebodyOnTheWay(VillageManager village) {
        return heldNow(village).stream().anyMatch(CalledActivity::isOnItsWay);
    }

    void wakeAll(VillageManager village) {
        heldNow(village).forEach(CalledActivity::wake);
    }

    private List<CalledActivity> heldNow(VillageManager village) {
        List<CalledActivity> held = new ArrayList<>();
        for (VillagerModel model : village.getVillagers()) {
            CalledActivity called = model.brain() == null ? null : model.brain().called();
            if (called != null && called.isCalledBy(toller)) held.add(called);
        }
        return held;
    }

    /** Those who can come, in the order he likes them: the right way off, then the best known, then by chance. */
    private List<Choice> choices(ServerLevel level, VillageManager village) {
        Map<Profession, Integer> best = new EnumMap<>(Profession.class);
        List<VillagerModel> may = new ArrayList<>();
        boolean defenders = toller.step() >= TollerHarder.DEFENDERS_FROM && village.getVillagers().stream().filter(model -> model.puppet() != null && !model.isBrainSuspended()
                && model.puppet().getProfession().isDefender() && model.brain() != null && model.brain().called() == null).count() >= DEFENDERS_LEFT + 1;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null) continue;
            best.merge(npc.getProfession(), level(npc), Math::max);
            if (npc.distanceToSqr(toller) <= FAR * FAR && mayBeCalled(level, model, defenders)) may.add(model);
        }
        // As the crow flies first: only the likeliest are worth looking for a way.
        double middle = CallRules.PACE * (CallRules.SOONEST + CallRules.LATEST) / 2 * 0.85;
        may.sort(Comparator.comparingDouble(model -> Math.abs(model.puppet().distanceTo(toller) - middle)));
        List<Choice> all = new ArrayList<>();
        for (VillagerModel model : may.subList(0, Math.min(WAYS, may.size()))) {
            NpcEntity npc = model.puppet();
            double blocks = way(village, npc);
            if (blocks < 0) continue;
            boolean family = model.brain().memory().freshness(MemoryTopic.FAMILY, level.getGameTime()) > 0;
            all.add(new Choice(model, CallRules.known(level(npc), best.get(npc.getProfession()), family), CallRules.offBy(blocks), level.random.nextFloat()));
        }
        all.sort(Comparator.comparingDouble(Choice::off).thenComparing(Comparator.comparingInt(Choice::known).reversed()).thenComparingDouble(Choice::luck));
        return all;
    }

    private static int level(NpcEntity npc) {
        for (ProfessionSkill skill : npc.getProfessionSkills()) if (skill.profession() == npc.getProfession()) return skill.level();
        return 0;
    }

    /** Never a child, a defender ({@code defenders}: them too, but none that has its arms round somebody), somebody on a trip or held by others already. (The Mayor is none of the village's villagers.) */
    private boolean mayBeCalled(ServerLevel level, VillagerModel model, boolean defenders) {
        NpcEntity npc = model.puppet();
        if (npc == null || !npc.isAlive() || npc.level() != level || model.brain() == null || model.isBrainSuspended() || model.brain().called() != null) return false;
        Profession job = npc.getProfession();
        return job != Profession.CHILD && (!job.isDefender() || defenders && !toller.guards().isHolding(npc)) && !npc.isOnTrip() && !npc.isCursed() && npc.curse().safeRaids() == 0 && !RaidKidnap.isCaptive(npc) && !npc.isPreviewingAnimation()
                && !npc.hasPendingProfessionChange() && !npc.isPassenger() && !npc.isLeashed() && !model.isEscapingWater();
    }

    /** How long its way to him is (blocks), less than 0: none. */
    private double way(VillageManager village, NpcEntity npc) {
        NavGraph graph = village.getGraph();
        if (graph == null) return -1;
        BlockPos from = NavGraph.feetCell(npc), to = toller.blockPosition();
        var model = village.getModel(npc.getNpcId());
        if (model == null || !model.canReach(graph, to)) return -1;
        List<BlockPos> path = AStarPathfinder.findPath(graph, from, to);
        if (path == null) return -1;
        double blocks = 0;
        BlockPos last = from;
        for (BlockPos step : path) {
            blocks += Math.sqrt(last.distSqr(step));
            last = step;
        }
        return blocks;
    }
}
