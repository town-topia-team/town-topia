package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.chat.VillageDamageAlerts;
import com.alex.test.village.log.VillageLog;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What happened in the village, in the diary books of the villagers who were there
 * (docs/features/village-life/2026-12-04-diary-daily-life.plan.md round 5). Hears the village log
 * ({@link VillageLog#record}) and the merchant setting up shop. Only loaded villagers of that village
 * get the line; for anything but a raid, only those within {@link #NEAR} blocks. Never changes what a
 * villager does, and a failure writes nothing.
 *
 * <p>Book line: {@code EVENT kind who names...}. {@code who} is {@code SELF} when the news is about this
 * villager, else {@code -}. For raids it is what the villager is doing at that moment ({@link #inRaid}); books from before
 * 12-28 say {@code FIGHT} for every defender there and {@code HIDE} for everybody else, whatever they did.
 * Names are saved as the component's JSON, so each player reads job words in their own language.
 *
 * <p>Honest diary round 4 (2026-12-28): {@code who} is {@code CHILD}, {@code PARENT}, {@code HOUSEMATE} or {@code FRIEND} when the news is about
 * somebody close ({@link DiaryFamily}); then the name is its given name alone. News that comes while a villager sleeps waits
 * until it wakes ({@link DiaryHeard}), all but a raid's own lines, which say that it slept.
 */
public final class DiaryNews {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** Blocks (sideways) a villager may be from the news and still have seen it. */
    private static final int NEAR = 96;
    /** One merchant line per village per day: a merchant can open its stall again after moving. */
    private static final Map<UUID, Long> MERCHANT_DAY = new ConcurrentHashMap<>();
    /** Village, door and name of every building there was a log line about since the server started. */
    private static final java.util.Set<String> BUILDINGS_HEARD_OF = ConcurrentHashMap.newKeySet();
    /** BrainData key: news it has not heard yet, because it sleeps ({@link DiaryHeard}). */
    private static final String TAG_HEARD = "DiaryHeard";

    /** Somebody who is dying: by the time the village log hears of it, it is out of the village's list and its bed is given up. */
    private record Lost(String name, Map<UUID, String> close, boolean captive, long at) {}
    /** The baby the next birth in the log is about. */
    private record Newborn(NpcEntity child, long at) {}

    @Nullable private static Lost lost;
    @Nullable private static Newborn newborn;

    private DiaryNews() {}

    /** {@code dead} has just died and is still one of the village: who was close to it is noted for the news. */
    static void dies(VillageManager village, ServerLevel level, NpcEntity dead) {
        try {
            lost = null;
            if (dead.givenName() == null) return;
            Map<UUID, String> close = new HashMap<>();
            for (VillagerModel member : village.getVillagers()) {
                NpcEntity npc = member.puppet();
                if (npc != null && npc != dead) close.put(member.npcId, DiaryFamily.closeness(village, npc, dead.getNpcId()));
            }
            lost = new Lost(dead.givenName(), close, com.alex.test.village.raid.RaidKidnap.isCaptive(dead), level.getGameTime());
        } catch (RuntimeException failed) {
            LOGGER.debug("[DiaryNews] could not note who was close to the dead: {}", failed.toString());
        }
    }

    /** A child was born; the village log tells the others right after this. */
    public static void born(ServerLevel level, NpcEntity child, List<NpcEntity> parents) {
        try {
            // It gets its name now instead of on its first tick: its parents write it down.
            child.ensureProfessionSkillsInitialized();
            DiaryFamily.born(child, parents);
            newborn = new Newborn(child, level.getGameTime());
        } catch (RuntimeException failed) {
            LOGGER.debug("[DiaryNews] could not note a birth: {}", failed.toString());
        }
    }

    /**
     * Kidnappers caught {@code who} ({@code free} false), or it got away from them. Everybody loaded hears of it, as of a raid.
     *
     * @param saver the player who freed it: the captive's own book has that already ({@link DiaryPlayer#freed})
     */
    public static void onCaptive(VillageManager village, ServerLevel level, VillagerModel who, boolean free, @Nullable String saver) {
        try {
            NpcEntity body = who.puppet();
            if (who.name() == null || body != null && !body.isAlive()) return;
            Component plain = Component.literal(who.name()), full = body == null ? plain : VillageDamageAlerts.jobAndName(body);
            for (VillagerModel member : List.copyOf(village.getVillagers())) {
                NpcEntity npc = member.puppet();
                if (npc == null || member == who || !npc.isAlive() || npc.level() != level) continue;
                String close = DiaryFamily.closeness(village, npc, who.npcId);
                List<Component> names = new ArrayList<>();
                names.add(close.equals(DiaryFamily.NOBODY) ? full : plain);
                if (saver != null) names.add(Component.literal(saver));
                write(npc, level, free ? "FREED" : "CAUGHT", close, names);
            }
            // While it is led away it writes nothing.
            if (free && saver == null && body != null) write(body, level, "FREED", "SELF", List.of());
        } catch (RuntimeException failed) {
            LOGGER.debug("[DiaryNews] skipped a captive line: {}", failed.toString());
        }
    }

    /** From {@link VillageLog#record}: {@code line} is the log's own words (already without styles). */
    public static void onVillageLog(VillageManager village, ServerLevel level, VillageLog.Kind kind,
                                    Component line, BlockPos pos) {
        try {
            String code = codeOf(kind, line);
            // A building whose token or door was out for a while registers anew, but it is no new one.
            boolean stoodBefore = (kind == VillageLog.Kind.BUILDING || kind == VillageLog.Kind.BUILDING_LOST)
                    && !BUILDINGS_HEARD_OF.add(village.getVillageId() + " " + pos.asLong() + " " + namesOf(line).stream().map(Component::getString).toList());
            if (code == null) return;
            List<Component> names = namesOf(line);
            boolean raid = kind == VillageLog.Kind.RAID || kind == VillageLog.Kind.RAID_WON
                    || kind == VillageLog.Kind.RAID_LOST || kind == VillageLog.Kind.RAID_LEFT;
            // A raid line names the foe, not a villager.
            if (raid) names = List.of();
            boolean birth = kind == VillageLog.Kind.BIRTH, person = kind == VillageLog.Kind.DEATH || kind == VillageLog.Kind.TAKEN
                    || kind == VillageLog.Kind.GREW_UP;
            // Everybody's name, so that the news about "Kel Ashford" is not about "Kel" too. The dead one is no longer listed.
            List<String> everybody = new ArrayList<>();
            for (VillagerModel member : village.getVillagers()) if (member.name() != null) everybody.add(member.name());
            if (lost != null && lost.at == level.getGameTime()) everybody.add(lost.name);
            Lost dead = kind == VillageLog.Kind.DEATH && lost != null && lost.at == level.getGameTime() && isAbout(lost.name, names, everybody) ? lost : null;
            NpcEntity baby = birth && newborn != null && newborn.at == level.getGameTime() ? newborn.child : null;
            if (birth) newborn = null;
            if (dead != null) lost = null;
            // Else ready for use: for the first time, or again after a fault.
            boolean newBuilding = code.equals("BUILDING") && !stoodBefore && line.getContents() instanceof TranslatableContents t && t.getKey().endsWith(".registered");
            // Whom the news is about, while the village still lists it.
            VillagerModel about = null;
            if (person && dead == null) {
                for (VillagerModel member : village.getVillagers()) if (isAbout(member.name(), names, everybody)) about = member;
            }
            for (VillagerModel member : List.copyOf(village.getVillagers())) {
                NpcEntity npc = member.puppet();
                if (npc == null || !npc.isAlive() || npc.level() != level) continue;
                boolean self = kind != VillageLog.Kind.BUILDING && isAbout(member.name(), names, everybody);
                // The one who died, or the one carried off, keeps no line about it.
                if (self && kind == VillageLog.Kind.DEATH) continue;
                String close = self ? "-" : dead != null ? dead.close.getOrDefault(member.npcId, "-")
                        : about != null ? DiaryFamily.closeness(village, npc, about.npcId) : "-";
                // The kidnappers' camp is far out: who was carried off is known to everybody, like the raid itself. So is the
                // death of a captive: everybody heard that it was caught.
                boolean known = raid || kind == VillageLog.Kind.TAKEN || dead != null && dead.captive;
                if (!known && close.equals("-") && !near(npc, pos)) continue;
                List<Component> told = names;
                // Somebody close is no "Farmer Kel".
                String name = close.equals("-") ? null : dead != null ? dead.name : about.name();
                if (name != null) told = List.of(Component.literal(name));
                // The newborn is one of the village already: it does not congratulate its parents on itself.
                if (npc == baby) {
                    write(npc, level, code, "BABY", names);
                    continue;
                }
                if (birth && self && baby != null && baby.givenName() != null) {
                    told = new ArrayList<>(names);
                    told.add(Component.literal(baby.givenName()));
                }
                write(npc, level, code, raid ? inRaid(member.brain(), npc) : self ? "SELF" : newBuilding ? "NEW" : close, told);
            }
        } catch (RuntimeException failed) {
            LOGGER.debug("[DiaryNews] skipped a {} line: {}", kind, failed.toString());
        }
    }

    /** What it does right now, for a raid's news: ASLEEP, HIDING (inside, or running there), FIGHTING, or "-" for anything else. */
    private static String inRaid(VillagerBrain brain, NpcEntity npc) {
        if (sleeps(npc)) return "ASLEEP";
        Activity now = brain.currentActivity();
        if (now instanceof ShelterActivity || now instanceof FleeActivity) return "HIDING";
        return brain.isDefender() && (npc.isCombatReady() || GuardAlertSystem.isOnAlert(npc)
                || now instanceof com.alex.test.village.villagers.guard.behavior.GuardActivity guard && guard.isThreatResponseActive()
                || now instanceof com.alex.test.village.villagers.archer.behavior.ArcherActivity archer && archer.isThreatResponseActive()
                || now instanceof com.alex.test.village.villagers.mage.behavior.MageActivity mage && mage.isThreatResponseActive())
                ? "FIGHTING" : "-";
    }

    /** A merchant opened its stall near {@code at}. */
    public static void onMerchant(VillageManager village, ServerLevel level, BlockPos at) {
        try {
            long day = EveningSchedule.dayIndex(level.getDayTime());
            Long last = MERCHANT_DAY.put(village.getVillageId(), day);
            if (last != null && last == day) return;
            for (VillagerModel member : List.copyOf(village.getVillagers())) {
                NpcEntity npc = member.puppet();
                // Who sleeps by day finds no merchant there any more when it wakes.
                if (npc == null || !npc.isAlive() || npc.level() != level || !near(npc, at) || sleeps(npc)) continue;
                write(npc, level, "MERCHANT", "-", List.of());
            }
        } catch (RuntimeException failed) {
            LOGGER.debug("[DiaryNews] skipped a merchant line: {}", failed.toString());
        }
    }

    /**
     * The Night Peddler left near {@code at} (plan 2026-12-19-night-peddler R8): villagers awake then and near (guards
     * on watch, night owls) write it down: {@code code} is PEDDLER_SEEN, PEDDLER_CHASED or PEDDLER_TRADED.
     */
    public static void onPeddler(VillageManager village, ServerLevel level, BlockPos at, String code) {
        try {
            for (VillagerModel member : List.copyOf(village.getVillagers())) {
                NpcEntity npc = member.puppet();
                if (npc == null || !npc.isAlive() || npc.isSleeping() || npc.level() != level || !near(npc, at)) continue;
                write(npc, level, code, member.brain().isDefender() ? "FIGHT" : "-", List.of());
            }
        } catch (RuntimeException failed) {
            LOGGER.debug("[DiaryNews] skipped a peddler line: {}", failed.toString());
        }
    }

    /** The book's word for a log kind, or null when it is no news for a villager's diary. */
    @Nullable
    private static String codeOf(VillageLog.Kind kind, Component line) {
        return switch (kind) {
            case DEATH, BIRTH, GREW_UP, JOINED, TAKEN, RAID, RAID_WON, RAID_LOST, RAID_LEFT -> kind.name();
            // Only a new building or one ready to use: not "can be reached again" or one that stopped.
            case BUILDING -> {
                String key = line.getContents() instanceof TranslatableContents t ? t.getKey() : "";
                // Storage plan 12-21 round 10: the storage rooms are nearly full and the village has no Discard Bin.
                if (key.endsWith(".storage_full")) yield "STORAGE_FULL";
                yield key.endsWith(".registered") || key.endsWith(".ready") ? "BUILDING" : null;
            }
            default -> null;
        };
    }

    /** The names in the line: its translation's arguments (the villagers, or the building). */
    private static List<Component> namesOf(Component line) {
        List<Component> out = new ArrayList<>();
        if (line.getContents() instanceof TranslatableContents t) {
            for (Object arg : t.getArgs()) {
                out.add(arg instanceof Component c ? c : Component.literal(String.valueOf(arg)));
            }
        }
        return out;
    }

    /** True when one of the names is this villager ("Farmer Kel" for Kel). */
    private static boolean isAbout(@Nullable String name, List<Component> names, List<String> everybody) {
        for (Component named : names) if (DiaryPast.isAbout(named.getString(), name, everybody)) return true;
        return false;
    }

    /** The server stops. */
    public static void forgetAll() {
        MERCHANT_DAY.clear();
        BUILDINGS_HEARD_OF.clear();
        lost = null;
        newborn = null;
    }

    private static boolean near(NpcEntity npc, BlockPos pos) {
        double dx = npc.getX() - (pos.getX() + 0.5D);
        double dz = npc.getZ() - (pos.getZ() + 0.5D);
        return dx * dx + dz * dz <= (double) NEAR * NEAR;
    }

    private static void write(NpcEntity npc, ServerLevel level, String code, String who, List<Component> names) {
        String[] args = new String[2 + names.size()];
        args[0] = code;
        args[1] = who;
        for (int i = 0; i < names.size(); i++) args[2 + i] = json(names.get(i)).replace('\t', ' ');
        // A raid's own lines know that it slept; the peddler is written by who is up.
        if (sleeps(npc) && !code.startsWith("RAID") && !code.startsWith("PEDDLER")) {
            hearLater(npc, String.join("\t", args));
            return;
        }
        DiaryBook.add(npc, level.getDayTime(), "EVENT", args);
    }

    private static boolean sleeps(NpcEntity npc) {
        return npc.isSleeping() || DiaryBook.rest(npc) != DiaryTrouble.Rest.AWAKE;
    }

    private static void hearLater(NpcEntity npc, String news) {
        ListTag waiting = new ListTag();
        for (String each : DiaryHeard.with(waiting(npc), news)) waiting.add(StringTag.valueOf(each));
        npc.getBrainData().put(TAG_HEARD, waiting);
    }

    private static List<String> waiting(NpcEntity npc) {
        List<String> waiting = new ArrayList<>();
        for (Tag each : npc.getBrainData().getList(TAG_HEARD, Tag.TAG_STRING)) waiting.add(each.getAsString());
        return waiting;
    }

    /** It is awake again (its waking line is written): what happened meanwhile. */
    static void wokeUp(NpcEntity npc, long dayTime) {
        if (!npc.getBrainData().contains(TAG_HEARD)) return;
        List<String> waiting = waiting(npc);
        npc.getBrainData().remove(TAG_HEARD);
        for (String news : waiting) DiaryBook.add(npc, dayTime, "EVENT", news.split("\t", -1));
    }

    private static String json(Component name) {
        return ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, name).result()
                .map(Object::toString).orElse("\"" + name.getString().replace("\"", "'") + "\"");
    }
}
