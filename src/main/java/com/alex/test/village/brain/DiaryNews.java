package com.alex.test.village.brain;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.log.VillageLog;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.JsonOps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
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
 * villager, {@code FIGHT} / {@code HIDE} for raids (a defender fights, the rest hide), else {@code -}.
 * Names are saved as the component's JSON, so each player reads job words in their own language.
 */
public final class DiaryNews {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** Blocks (sideways) a villager may be from the news and still have seen it. */
    private static final int NEAR = 96;
    /** One merchant line per village per day: a merchant can open its stall again after moving. */
    private static final Map<UUID, Long> MERCHANT_DAY = new ConcurrentHashMap<>();

    private DiaryNews() {}

    /** From {@link VillageLog#record}: {@code line} is the log's own words (already without styles). */
    public static void onVillageLog(VillageManager village, ServerLevel level, VillageLog.Kind kind,
                                    Component line, BlockPos pos) {
        try {
            String code = codeOf(kind, line);
            if (code == null) return;
            List<Component> names = namesOf(line);
            boolean raid = kind == VillageLog.Kind.RAID || kind == VillageLog.Kind.RAID_WON
                    || kind == VillageLog.Kind.RAID_LOST || kind == VillageLog.Kind.RAID_LEFT;
            // A raid line names the foe, not a villager.
            if (raid) names = List.of();
            for (VillagerModel member : List.copyOf(village.getVillagers())) {
                NpcEntity npc = member.puppet();
                if (npc == null || !npc.isAlive() || npc.level() != level) continue;
                if (!raid && !near(npc, pos)) continue;
                boolean self = isAbout(member.name(), names);
                // The one who died, or the one carried off, keeps no line about it.
                if (self && kind == VillageLog.Kind.DEATH) continue;
                String who = raid ? (member.brain().isDefender() ? "FIGHT" : "HIDE") : self ? "SELF" : "-";
                write(npc, level, code, who, names);
            }
        } catch (RuntimeException failed) {
            LOGGER.debug("[DiaryNews] skipped a {} line: {}", kind, failed.toString());
        }
    }

    /** A merchant opened its stall near {@code at}. */
    public static void onMerchant(VillageManager village, ServerLevel level, BlockPos at) {
        try {
            long day = EveningSchedule.dayIndex(level.getOverworldClockTime());
            Long last = MERCHANT_DAY.put(village.getVillageId(), day);
            if (last != null && last == day) return;
            for (VillagerModel member : List.copyOf(village.getVillagers())) {
                NpcEntity npc = member.puppet();
                if (npc == null || !npc.isAlive() || npc.level() != level || !near(npc, at)) continue;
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
    private static boolean isAbout(@Nullable String name, List<Component> names) {
        if (name == null || name.isBlank()) return false;
        for (Component named : names) {
            if ((" " + named.getString() + " ").contains(" " + name + " ")) return true;
        }
        return false;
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
        for (int i = 0; i < names.size(); i++) args[2 + i] = json(names.get(i));
        DiaryBook.add(npc, level.getOverworldClockTime(), "EVENT", args);
    }

    private static String json(Component name) {
        return ComponentSerialization.CODEC.encodeStart(JsonOps.INSTANCE, name).result()
                .map(Object::toString).orElse("\"" + name.getString().replace("\"", "'") + "\"");
    }
}
