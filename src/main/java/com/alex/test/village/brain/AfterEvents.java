package com.alex.test.village.brain;

import com.alex.test.animation.ShortMove;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.Mob;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What a village does once something is over: a raid won (arms up, clapping, down on one knee), a neighbour dead (heads
 * bowed; that evening one of the house sits alone at the table). Each moment waits until the villager is free and nothing
 * dangerous is near, and is forgotten when that takes too long. In memory only; nobody is sent anywhere.
 */
public final class AfterEvents {

    /** Blocks from a fighter, and from the one who died. */
    private static final double BY_A_FIGHTER = 24, BY_THE_DEAD = 12, DANGER = 16;
    /** Nobody at the same tick as the others: up to so many ticks apart. */
    private static final int APART = 60;
    /** It waits so long for its moment, in ticks. */
    private static final int WON_WAITS = 300, MOURN_WAITS = 1200;
    private static final long A_DAY = 24_000;
    private static final int EVERY = 5;
    /** With an enemy near, it looks again after so many ticks. */
    private static final int LOOKS_AGAIN = 20;

    /**
     * @param won the raid is over: the village's alarm, which runs on for a while after it, does not count
     * @param dead whom it mourns, for its diary; null after a raid
     */
    private record Due(ShortMove move, long at, long until, boolean won, @Nullable String dead) {}

    private final Map<UUID, Due> due = new HashMap<>();
    /** House -> when somebody of it died. */
    private final Map<UUID, Long> bereaved = new HashMap<>();
    /** House -> the name of the last one of it who died, for the diary of who sits there alone. */
    private final Map<UUID, String> missing = new HashMap<>();
    /** Houses where somebody has sat alone at the table for it. */
    private final java.util.Set<UUID> satAlone = new java.util.HashSet<>();

    /** A raid is beaten. {@code costly}: somebody died or much was lost: heads are bowed instead. Before the fighters are forgotten. */
    public void raidWon(VillageManager village, ServerLevel level, Set<UUID> fighters, boolean costly) {
        List<NpcEntity> fought = new ArrayList<>(), all = new ArrayList<>();
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.isRemoved() || npc.isSleeping()) continue;
            all.add(npc);
            if (fighters.contains(npc.getNpcId())) fought.add(npc);
        }
        long now = level.getGameTime();
        for (NpcEntity npc : all) {
            boolean fighter = fought.contains(npc);
            if (!fighter && fought.stream().noneMatch(f -> f.distanceToSqr(npc) < BY_A_FIGHTER * BY_A_FIGHTER)) continue;
            boolean empty = npc.getMainHandItem().isEmpty() && !npc.showsShieldOnArm();
            int roll = npc.getRandom().nextInt(2);
            // The knee is for who fought; who only watched claps, or lifts its arms as well.
            ShortMove move = costly ? ShortMove.MOURN : roll == 0 ? ShortMove.WON_ARMS
                    : fighter ? ShortMove.WON_KNEEL : empty ? ShortMove.CLAP : ShortMove.WON_ARMS;
            long at = now + npc.getRandom().nextInt(APART);
            due.putIfAbsent(npc.getNpcId(), new Due(move, at, at + WON_WAITS, true, null));
        }
    }

    /**
     * {@code dead} has died; its bed is still its own. Its housemates near, and whoever is close by, bow their heads.
     *
     * @param killer the player who did it with their own hand or shot: those here turn away from them for the day
     */
    public void died(VillageManager village, ServerLevel level, NpcEntity dead, @Nullable UUID killer) {
        DiaryNews.dies(village, level, dead);
        Building house = village.getAssignedBedBuilding(dead.getNpcId());
        long now = level.getGameTime();
        String name = dead.givenName();
        if (house != null) {
            if (name != null) missing.put(house.getItemFrameId(), name);
            bereaved.put(house.getItemFrameId(), now);
            satAlone.remove(house.getItemFrameId());
        }
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || npc == dead || !npc.isAlive() || npc.isRemoved() || npc.level() != level) continue;
            Building theirs = house == null ? null : village.getAssignedBedBuilding(model.npcId);
            boolean housemate = theirs != null && theirs.getItemFrameId().equals(house.getItemFrameId());
            if (!housemate && npc.distanceToSqr(dead) > BY_THE_DEAD * BY_THE_DEAD) continue;
            long at = now + 40 + npc.getRandom().nextInt(APART);
            due.put(npc.getNpcId(), new Due(ShortMove.MOURN, at, at + MOURN_WAITS, false, name));
            if (killer != null) village.noticePlayers().hit(npc, killer, level);
        }
        bereaved.values().removeIf(when -> now - when >= A_DAY);
        missing.keySet().retainAll(bereaved.keySet());
    }

    /** Whether somebody of this villager's house died less than a day ago. */
    public boolean grieves(VillageManager village, UUID villager, long now) {
        if (bereaved.isEmpty()) return false;
        Building house = village.getAssignedBedBuilding(villager);
        return house != null && mourns(house.getItemFrameId(), now);
    }

    /** Whether somebody of {@code house} died less than a day ago: no story is told there. */
    public boolean mourns(@Nullable UUID house, long now) {
        Long when = house == null ? null : bereaved.get(house);
        return when != null && now - when < A_DAY;
    }

    /** Whether somebody of that house is to sit alone at the table this evening; true once, for the first who asks. */
    public boolean takeAlone(@Nullable UUID house, long now) {
        return mourns(house, now) && satAlone.add(house);
    }

    /** Who of {@code house} died, for as long as it is mourned there. */
    @Nullable
    public String missingAt(UUID house) {
        return missing.get(house);
    }

    /** Every tick of a village. */
    public void tick(VillageManager village, ServerLevel level) {
        long now = level.getGameTime();
        if (due.isEmpty() || now % EVERY != 0) return;
        boolean alarm = GuardAlertSystem.isVillageAlarmed(village, level);
        for (Iterator<Map.Entry<UUID, Due>> all = due.entrySet().iterator(); all.hasNext(); ) {
            Map.Entry<UUID, Due> next = all.next();
            Due moment = next.getValue();
            if (now > moment.until) {
                all.remove();
                continue;
            }
            if (alarm && !moment.won || now < moment.at) continue;
            VillagerModel model = village.getModel(next.getKey());
            NpcEntity npc = model == null ? null : model.puppet();
            if (npc == null || !npc.isAlive() || npc.isRemoved()) {
                all.remove();
                continue;
            }
            // Raiders on their way out do not count after a win: they are beaten.
            if (!npc.canStopForShort()) continue;
            if (moment.move == ShortMove.MOURN && danger(level, npc)) {
                next.setValue(new Due(moment.move, now + LOOKS_AGAIN, moment.until, moment.won, moment.dead));
                continue;
            }
            if (!moment.move.fits(false, !npc.getMainHandItem().isEmpty(), npc.showsShieldOnArm())) {
                all.remove();
                continue;
            }
            all.remove();
            npc.playShort(moment.move);
            if (moment.move == ShortMove.MOURN) DiaryMoments.did(npc, DiaryMoments.What.MOURN, moment.dead);
        }
    }

    private static boolean danger(ServerLevel level, NpcEntity npc) {
        return !level.getEntitiesOfClass(Mob.class, npc.getBoundingBox().inflate(DANGER, 6, DANGER), mob -> mob instanceof Enemy && mob.isAlive()).isEmpty();
    }
}
