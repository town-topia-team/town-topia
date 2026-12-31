package com.alex.test.village.letters;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.FeastTable;
import com.alex.test.village.building.TavernBuilding;
import com.alex.test.village.log.VillageLog;
import com.alex.test.village.names.VillageNames;
import com.alex.test.village.visitors.TravelerLifecycleRules;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Every few seconds per village: a new letter in the morning, which wishes are met, and who walks in today. */
public final class LettersClock {

    private static final int EVERY_TICKS = 100;
    /** A letter that was missed in the morning (nobody near) still comes until noon. */
    private static final int LAST_LETTER_CLOCK = 6_000;
    /** The Mage comes in the dark. */
    private static final int NIGHT_FROM = 13_000;
    private static final int NIGHT_TO = 20_000;
    /** After this many tries without a free spot at the edge they stand by the Town Hall instead. */
    private static final int MOST_TRIES = 10;
    /** Players this near the bell hear the village's news. */
    private static final double NEWS_RADIUS = 128.0;

    /** Tries so far to bring today's newcomer in; gone after a restart, which only costs a few tries. */
    private static final Map<UUID, Integer> TRIES = new HashMap<>();

    private LettersClock() {}

    public static void tick(VillageManager village, ServerLevel level) {
        if ((level.getGameTime() + (village.getVillageId().hashCode() & 0xFF)) % EVERY_TICKS != 0) return;
        if (village == VillageManager.INSTANCE || village.isAwaitingInitialize() || village.isRestoringBuildings()) return;
        run(village, level);
    }

    /** One look, now. The test command calls it too. */
    static void run(VillageManager village, ServerLevel level) {
        LettersData data = LettersData.get(level.getServer());
        VillageLetters letters = data.of(village);
        long today = TravelerLifecycleRules.dayIndex(level.getDayTime());
        int clock = clock(level);

        boolean everybody = countWorkers(village, level, letters);
        grow(village, level, data, everybody);
        BuildingSale.lookAround(village, level);
        Set<Newcomer> known = data.knownTo(village);
        boolean board = VillageBoards.any(village, level);
        boolean letterDue = board && letters.letterDue(today) && (clock < LAST_LETTER_CLOCK || letters.neverWritten());
        if (letterDue || !letters.invited.isEmpty()) {
            VillageFacts facts = VillageLook.at(village, level, letterDue || letters.invited.containsKey(Newcomer.DRUID));
            // Houses that are not loaded: nobody can say whether a bed is free, so yesterday's answer stands.
            boolean bedsUnsure = village.isAnyBuildingOutOfSight();
            for (Newcomer who : List.copyOf(letters.invited.keySet())) {
                look(village, level, data, who, bedsUnsure ? facts.withFreeBed(hadBed(letters, who)) : facts,
                        known.contains(who), today);
            }
            if (letterDue) {
                Set<Newcomer> notSold = BuildingSale.notSold(village, level);
                Newcomer writer = letters.morning(today, facts, known);
                if (writer != null) {
                    data.setDirty();
                    VillageBoards.changed(village, level);
                    tell(village, level, OpenJobs.villageLine(Tr.c("chat.dynamicvillages.letters.new",
                            "A letter from %s hangs on the Village Board.", writer.fullName())));
                    if (notSold.contains(writer)) BuildingSale.tellNew(village, level, writer);
                }
            }
        }
        bringIn(village, level, data, today, clock);
    }

    private static int clock(ServerLevel level) {
        return (int) Math.floorMod(level.getDayTime(), TravelerLifecycleRules.DAY_TICKS);
    }

    /**
     * Somebody already does the job (an old world, a generated village, a grown child): it is open and they were met.
     * False while somebody is not loaded, so their job is not known.
     */
    private static boolean countWorkers(VillageManager village, ServerLevel level, VillageLetters letters) {
        boolean everybody = !village.getVillagers().isEmpty();
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            everybody &= npc != null;
            Newcomer who = npc == null || !npc.isAlive() ? null : Newcomer.forJob(npc.getProfession().name());
            if (who == null || letters.isOpen(who)) continue;
            OpenJobs.open(village, level, who, VillageLetters.Why.HAD);
        }
        return everybody;
    }

    /** A Hamlet that became a Town, a Town that became a City: the bell, a line, and cake in the tavern. Nothing opens or closes. */
    private static void grow(VillageManager village, ServerLevel level, LettersData data, boolean everybody) {
        VillageLetters letters = data.of(village);
        VillageSize before = letters.size();
        VillageSize now = letters.grow(village.getVillagers().size());
        if (letters.size() != before || everybody && !letters.sizeKnown) data.setDirty();
        if (everybody) letters.everybodyKnown();
        if (now == null) return;
        BlockPos bell = village.getBellPos();
        for (int i = 0; i < 3; i++) level.playSound(null, bell, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2F, 0.9F + 0.1F * i);
        Component name = VillageNames.get(village, VillageNames.Form.SENTENCE_START);
        tell(village, level, OpenJobs.villageLine(now == VillageSize.CITY
                ? Tr.c("chat.dynamicvillages.letters.city", "%s is a City now!", name)
                : Tr.c("chat.dynamicvillages.letters.town", "%s is a Town now!", name)));
        VillageLog.record(village, level, VillageLog.Kind.TOWN_HALL, now == VillageSize.CITY
                ? Tr.c("log.dynamicvillages.city", "The village became a City")
                : Tr.c("log.dynamicvillages.town", "The village became a Town"), null, bell);
        boolean tavern = village.getBuildings().stream().anyMatch(b -> b instanceof TavernBuilding && b.isValid());
        if (!tavern) return;
        // A cake for every seven, as after a won raid; they go to the tavern of an evening by themselves.
        int cakes = (village.getVillagers().size() + FeastTable.SLICES_PER_CAKE - 1) / FeastTable.SLICES_PER_CAKE;
        tell(village, level, FeastTable.addVictoryCakes(village, level, cakes)
                ? Tr.c("chat.dynamicvillages.letters.feast_tonight", "Tonight there is a feast in the tavern: cake for everyone!").withStyle(ChatFormatting.GREEN)
                : Tr.c("chat.dynamicvillages.letters.feast_tomorrow", "Tomorrow evening there is a feast in the tavern: cake for everyone!").withStyle(ChatFormatting.GREEN));
    }

    private static boolean hadBed(VillageLetters letters, Newcomer who) {
        return (letters.invitation(who).metBits() & 1 << who.wishes().size() - 1) != 0;
    }

    /** Ticks off what one of them asked for, and says so. Also called right after inviting somebody. */
    static void look(VillageManager village, ServerLevel level, LettersData data, Newcomer who, VillageFacts facts,
                     boolean known, long today) {
        VillageLetters letters = data.of(village);
        int before = letters.invitation(who).metBits();
        long comesBefore = letters.invitation(who).comesOn();
        int fresh = letters.look(who, facts, known);
        if (letters.invitation(who).metBits() != before) data.setDirty();
        if (letters.setOut(who, today)) {
            data.setDirty();
            tell(village, level, OpenJobs.villageLine(who == Newcomer.MAGE
                    ? Tr.c("chat.dynamicvillages.letters.tomorrow_night", "%s has everything they asked for and comes tomorrow night.", who.fullName())
                    : Tr.c("chat.dynamicvillages.letters.tomorrow", "%s has everything they asked for and comes tomorrow morning.", who.fullName())));
            return;
        }
        if (comesBefore >= 0 && letters.invitation(who).comesOn() < 0) {
            tell(village, level, OpenJobs.villageLine(Tr.c("chat.dynamicvillages.letters.no_bed",
                    "%s is waiting: there is no free bed any more.", who.fullName())));
        } else if (fresh != 0 && !letters.ready(who)) {
            tell(village, level, OpenJobs.villageLine(Tr.c("chat.dynamicvillages.letters.wish",
                    "One more thing %s asked for is here: %s of %s.", who.fullName(),
                    Integer.bitCount(letters.invitation(who).metBits()), who.wishes().size())));
        }
    }

    private static void bringIn(VillageManager village, ServerLevel level, LettersData data, long today, int clock) {
        VillageLetters letters = data.of(village);
        Newcomer who = letters.dueOn(today);
        if (who == null || village.raids().isBusy() || village.getGraph() == null) return;
        boolean itsTime = who == Newcomer.MAGE ? clock >= NIGHT_FROM && clock < NIGHT_TO
                : clock < TravelerLifecycleRules.ARRIVAL_CANCEL_CLOCK;
        if (!itsTime) return;
        int tries = TRIES.merge(village.getVillageId(), 1, Integer::sum);
        var npc = village.nomads().spawnNewcomer(level, who, tries > MOST_TRIES);
        if (npc == null) {
            if (tries == MOST_TRIES) DynamicVillages.LOGGER.warn("[Letters] No spot at the edge of village {} for {}.",
                    village.getVillageId(), who);
            return;
        }
        TRIES.remove(village.getVillageId());
        letters.arrived(who, npc.getUUID(), today);
        data.setDirty();
        tell(village, level, OpenJobs.villageLine(Tr.c("chat.dynamicvillages.letters.coming",
                "%s is on the road and will be here in a moment.", who.fullName())));
    }

    /** To everybody in the village or near its bell. */
    static void tell(VillageManager village, ServerLevel level, Component line) {
        BlockPos bell = village.getBellPos();
        for (ServerPlayer player : level.players()) {
            if (village.contains(player.blockPosition())
                    || player.distanceToSqr(bell.getX() + 0.5, bell.getY() + 0.5, bell.getZ() + 0.5) <= NEWS_RADIUS * NEWS_RADIUS) {
                player.sendSystemMessage(line);
            }
        }
    }

    /** The server stopped: nothing of this world may reach the next one. */
    public static void forgetAll() {
        TRIES.clear();
        VillageLook.forgetAll();
    }
}
