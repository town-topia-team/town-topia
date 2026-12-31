package com.alex.test.village.raid;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.village.VillageDays;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.building.Building;
import com.alex.test.village.chat.TownAlertPrefs;
import com.alex.test.village.log.VillageLog;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import com.mojang.logging.LogUtils;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.random.RandomGenerator;

/**
 * One village's raids: the Toller's results, his loot and his days ({@link TollerVisits}; the fight itself is {@link TollerRaid}), the
 * village's fame, trophies and past raids, and a Bad Omen that calls him.
 *
 * <p>The raids there were before him (warband, horde, riders, kidnappers, our Bad Omen raid) do not come any more. One out of an old save
 * is called off on the first look ({@link #endsOldRaid}); what is kept here of their stages is for reading that save and ending it cleanly.
 * Saved with the village rules ({@link #save}, {@link #load}).
 */
public final class RaidManager {

    private static final Logger LOGGER = LogUtils.getLogger();

    public enum Stage { IDLE, WARNING, CAMP, ASSAULT, RETREAT }

    /** What a tagged raider joining the world is to this raid. */
    public enum Adoption { ADOPTED, STALE, UNKNOWN }

    /** Ticks between stage checks. */
    public static final int CHECK_INTERVAL = 20;
    /** Grown villagers a village needs before raids come. */
    public static final int MIN_VILLAGERS = 6;
    /** A raider the village hit this recently still pays if a fall or fire finishes it (5 s, like Minecraft's player loot). */
    private static final int KILL_CREDIT_TICKS = 5 * 20;
    /** Past raids kept for the Mayor. */
    private static final int RECORD_SIZE = 10;
    /** Share of the storage's worth looters may carry off in one raid. */
    public static final double LOOT_SHARE = 0.15;
    /** Factions remembered so the same one never comes three times running. */
    private static final int RECENT_FACTIONS = 2;

    /** The Bad Omen raid: the countdown before the horn (30 s), and how long its Raid Omen effect shows. */
    private static final int OMEN_COUNTDOWN_TICKS = 600;

    /** {@code omenLevel} is the Bad Omen level of a Bad Omen raid, else 0. */
    public record Record(long day, RaidFaction faction, RaidResult result, int beaten, int deaths, int escaped,
                         int stacksLost, int omenLevel) {}

    private final VillageManager village;
    /** Where raiders came in and villagers fell, for the village map (Cartographer round 6). */
    private final RaidTrace trace = new RaidTrace();
    private boolean loaded;
    private int timer;
    private int checks;

    // Lasting state.
    private final RaidSchedule schedule = new RaidSchedule();
    private long lastSeenDay = Long.MIN_VALUE;
    private boolean mayorUsed;
    private int fame;
    private int raidsSeen;
    private int raidsWon;
    private int generation;
    private final List<Record> record = new ArrayList<>();
    private final List<RaidCamp.Placed> campBlocks = new ArrayList<>();
    private long packUpDay = Long.MIN_VALUE;
    /** The last factions to raid, most recent first. */
    private final List<RaidFaction> recentFactions = new ArrayList<>();

    // The raid in progress.
    private Stage stage = Stage.IDLE;
    private RaidFaction faction = RaidFaction.WARBAND;
    /** Where the horde's groups come from (the warband's camp is {@link #camp}). */
    private final List<BlockPos> sides = new ArrayList<>();
    @Nullable private UUID raidId;
    private long attackDay;
    private int budget;
    private int tier = 1;
    private double defense;
    private int villagersAtStart;
    /** Guards, archers and captains when the Bad Omen raid was planned (with the villagers: its loss limit). */
    private int defendersAtStart;
    private double campAngle;
    private String sizeWord = "";
    private List<List<RaiderKind>> waves = new ArrayList<>();
    private int wavesSent;
    private int totalPlanned;
    private int lastWaveSize;
    private int beaten;
    private int deaths;
    private int escaped;
    @Nullable private UUID leaderId;
    private boolean leaderDown;
    /** The Bad Omen raid's Warlord, once its last wave brought it (kept after it falls: never a second). */
    @Nullable private UUID warlordId;
    /** The Warlord fell: the raid is won, and the raiders who run are not "got away". */
    private boolean warlordDown;
    private boolean pulledBack;
    private boolean retreatBeaten;
    @Nullable private BlockPos camp;
    private long campBuiltAt;
    private long hornAt;
    private long lastWaveAt;
    private long retreatSince;
    private final Map<UUID, RaiderKind> alive = new LinkedHashMap<>();
    /** A warband's Raiding Thieves (12-22): never in {@link #alive}, so they change nothing about its waves or its breaking. */
    private final RaidThieves thieves = new RaidThieves(this);
    /** Emeralds' worth looters may carry off in this raid, and what they have taken so far. */
    private double lootCap;
    private double stolenValue;
    /** Stacks carried off to the camp for good. */
    private int stacksLost;
    private boolean lootAlarmSent;
    /** The warband's scout during the warning day, where it stands, and whether it was beaten in time. */
    @Nullable private UUID scoutId;
    @Nullable private BlockPos scoutPost;
    private boolean scoutDown;
    /** This raid's twists, whether players were told of them, and whether the curfew was called. */
    private final List<RaidTwist> twists = new ArrayList<>();
    private boolean twistsRevealed;
    private boolean curfewSent;
    /**
     * A Bad Omen raid is the player's secret: the village only knows of it
     * once a bell is rung (by a player, a lookout or a guard). Until then
     * villagers go about their day and only run from raiders they see.
     */
    private boolean omenBellRung;
    /** Raiders spawned so far this raid (for elite gear: every third). */
    private int totalSpawned;
    /** What skeleton riders did to the outskirts: farm animals killed, crops ridden down. */
    private int animalsKilled;
    private int cropsLost;
    /** Defenders (npc ids) who beat a raider or were hurt by one: they share the raid's experience. */
    private final Set<UUID> fighters = new HashSet<>();
    /** The day fame last faded (a point every {@link #FAME_FADE_DAYS} days). */
    private long fameDecayDay = Long.MIN_VALUE;
    public static final int FAME_FADE_DAYS = 5;
    /** Cakes on the house at the tavern after a clean or plain win. */
    private static final int FEAST_CAKES = 3;
    /** Smallest warband budget the siege beast twist may bring a ravager into. */
    private static final int SIEGE_BEAST_MIN_BUDGET = 12;

    // The Bad Omen raid (faction CHALLENGE in the stage machine above): its level, when the horn sounds,
    // the players whose omens started it, and when the wave in the field was beaten.
    private int omenLevel;
    private long omenHornAt;
    private final List<UUID> omenPlayers = new ArrayList<>();
    private long waveClearedAt = -1;
    /** The strongest Bad Omen raid beaten here (0 = none yet). */
    private int bestOmenWon;
    /** The village day the last Bad Omen spoils were delivered (MIN_VALUE = never). */
    private long lastOmenSpoilsDay = Long.MIN_VALUE;
    /** This Bad Omen raid started too soon after the last spoils: it leaves none. */
    private boolean omenSpoilsHeld;

    // Minecraft's own raid (Bad Omen) on this village, steered as a challenge.
    private boolean challengeActive;
    private int challengeVanillaId = -1;
    /** Stands for this challenge in the tags of its raiders. */
    @Nullable private UUID challengeTag;
    /** Where the first of its raiders turned up: looters run back there. */
    @Nullable private BlockPos challengeCamp;
    /** Its raiders this session (not saved: they join again when their chunks load). */
    private final Set<UUID> challengeRaiders = new HashSet<>();
    /** Wins against each kind of raid (a trophy for the first and every fifth). */
    private final Map<RaidFaction, Integer> factionWins = new java.util.EnumMap<>(RaidFaction.class);
    /** The trophy kinds hanging in the Town Hall: their fame is a bonus of its own on top of {@link #fame}. */
    private final TrophyFame trophyFame = new TrophyFame();
    /** Checks between looks at the Town Hall's walls for trophies (once a minute). */
    private static final int TROPHY_CHECK_EVERY = 60;

    // Kidnappers: the snatcher, the villager it took (npc id), and how it ends.
    @Nullable private UUID snatcherId;
    @Nullable private UUID captiveId;
    private boolean captiveAtCamp;
    private long capturedAt;
    private int taken;
    private boolean rescued;
    /** The captive got away (rescued, or its captor fell): the kidnappers have failed. */
    private boolean captiveFreed;
    /** The player who is just now freeing the captive, for the villagers' diaries. Not saved. */
    @Nullable private String captiveSaver;
    /** No kidnapper within this of the captive: a player may untie it (8 blocks). */
    private static final double RESCUE_CLEAR_SQ = 8.0 * 8.0;

    // Not saved.
    /** Players told why their Bad Omen was refused, until this raid ends (no chat spam every second). */
    private final Set<UUID> omenTold = new HashSet<>();
    private final List<BlockPos> lootChests = new ArrayList<>();
    private final Map<UUID, Long> missingSince = new HashMap<>();
    @Nullable private ServerBossEvent bar;
    // Raiders reach the village (12-21): the walk-in maps, and where a wave comes from while its camp
    // (or every side) is outside the running world, with the time that was last looked for.
    private final RaidWays ways;
    @Nullable private BlockPos edgeSpot;
    /** Where the last wave came from, and whether that was the edge in place of its camp or sides. Not saved: for chat. */
    @Nullable private BlockPos waveOrigin;
    private boolean waveAtEdge;
    private long edgeLookedAt = Long.MIN_VALUE / 2;

    public RaidManager(VillageManager village) {
        this.village = village;
        this.ways = new RaidWays(village);
        this.tollerVisits = new TollerVisits(village);
    }

    // =========================================================================
    // Queries
    // =========================================================================

    /** An assault (or the retreat after it) is in progress: raiders are about. */
    public boolean isActive() {
        return stage == Stage.ASSAULT || stage == Stage.RETREAT;
    }

    public boolean isLoaded() { return loaded; }

    public Stage stage() { return stage; }

    /** The village's fame: from raids (fading) plus the trophy bonus (see {@link TrophyFame}). */
    public int fame() { return RaidMath.totalFame(fame, trophyFame.bonus()); }

    /** Raids this village has won over its whole life (the Overview's Raids card). */
    public int raidsWon() {
        ensureLoaded();
        return raidsWon;
    }

    /** Raids this village has lost over its whole life. */
    public int raidsLost() {
        ensureLoaded();
        return raidsSeen - raidsWon;
    }

    /** Fame draws visitors: fame/4 percent more chance of nomads each morning. */
    public double fameNomadBonus() {
        ensureLoaded();
        return fame() / 400.0;
    }

    /** From 50 fame, nomad groups can be one bigger. */
    public int fameGroupBonus() {
        ensureLoaded();
        return fame() >= 50 ? 1 : 0;
    }

    /** The raid bar is up: the fight bar stays hidden meanwhile. */
    public boolean barShowing() { return isActive() || omenCountdown() || TollerRaid.isOn(village); }

    boolean isRetreating() { return stage == Stage.RETREAT; }

    /** The village this raid is on (its map, its buildings). */
    VillageManager village() { return village; }

    @Nullable BlockPos campCentre() {
        // In a challenge, never the last raid's camp still standing until sunrise.
        return challengeActive ? challengeCamp : camp;
    }

    /** Whether {@code entity} is one of this village's raiders right now. */
    public boolean isRaider(net.minecraft.world.entity.Entity entity) {
        return entity instanceof PathfinderMob raider && isTracking(raider);
    }

    /** The ids of this village's raiders right now (as {@link #isRaider}): look each up, no entity scan. */
    public java.util.List<UUID> raiderIds() {
        java.util.List<UUID> out = new ArrayList<>();
        if (isActive()) out.addAll(alive.keySet());
        if (isActive()) out.addAll(thieves.ids());
        if (challengeActive) out.addAll(challengeRaiders);
        return out;
    }

    boolean isTracking(PathfinderMob raider) {
        return (isActive() && (alive.containsKey(raider.getUUID()) || thieves.has(raider)))
                || (challengeActive && challengeRaiders.contains(raider.getUUID()));
    }

    /** This raid's Raiding Thieves. */
    RaidThieves thieves() {
        return thieves;
    }

    /** Whether this village has ever heard the Toller's bell and been told what to do about it. */
    private boolean heardToller;
    /** The villagers the Toller took along, and the goods. */
    private com.alex.test.village.raid.toller.HeldList tollerHeld = new com.alex.test.village.raid.toller.HeldList();
    private final com.alex.test.village.raid.toller.TollerLoot tollerLoot = new com.alex.test.village.raid.toller.TollerLoot();

    public com.alex.test.village.raid.toller.HeldList tollerHeld() {
        ensureLoaded();
        return tollerHeld;
    }

    /** Raids of his that were decided here, and where he was beaten while his goods are still on their way back. */
    private int tollerRaids;
    @Nullable private net.minecraft.core.BlockPos tollerGivesAt;

    /** The days he comes by himself, and how hard he is here. */
    private final TollerVisits tollerVisits;
    /** When the first of the old raids was due. They do not come any more; a village keeps count of its days all the same. */
    private static final int OLD_FIRST_DAYS = 8;
    /** Saved before the Toller came into the mod. */
    private boolean beforeToller;
    /** Old raids had come to this village, or one was due, when the Toller took their place: it is told once. */
    private boolean oldRaidsDue;

    public TollerVisits tollerVisits() {
        ensureLoaded();
        return tollerVisits;
    }

    /** His raid is won or lost: mood, fame, the log, the raids page, and what a win brings. {@code broken}: his bell is, not only cracked. */
    void tollerDecided(ServerLevel level, boolean won, int step, int cursed, int died, boolean broken) {
        ensureLoaded();
        long day = currentDay(level);
        boolean omen = tollerVisits.isByOmen();
        RaidResult result = !won ? RaidResult.DEFEAT : cursed == 0 && died == 0 ? RaidResult.FLAWLESS : died <= 1 ? RaidResult.VICTORY : RaidResult.COSTLY;
        for (VillagerModel model : village.getVillagers()) {
            if (model.brain() == null) continue;
            model.brain().needs().addWellbeing(result.moodChange());
            if (model.brain().profession().isDefender()) fighters.add(model.npcId);
        }
        if (won) village.afterEvents().raidWon(village, level, fighters, result == RaidResult.COSTLY);
        payFighters(result, 0);
        fame = Math.max(0, Math.min(RaidMath.MAX_FAME, fame + result.fameChange()));
        raidsSeen++;
        if (won) raidsWon++;
        if (won && omen) bestOmenWon = Math.max(bestOmenWon, tollerVisits.omenCame());
        record.add(0, new Record(day, RaidFaction.TOLLER, result, 0, died, 0, 0, 0));
        while (record.size() > RECORD_SIZE) record.remove(record.size() - 1);
        List<Component> parts = new ArrayList<>();
        parts.add(cursed == 1 ? Tr.c("chat.dynamicvillages.toller.over.cursed_one", "%s villager cursed", cursed)
                : Tr.c("chat.dynamicvillages.toller.over.cursed", "%s villagers cursed", cursed));
        parts.add(died(died));
        parts.add(Tr.c("chat.dynamicvillages.raid.over.fame", "fame %s", fame()));
        logOver(level, RaidFaction.TOLLER, result, RaidMessages.joined(parts, " \u00b7 "));
        if (won) {
            holdFeast(level);
            tollerVisits.rewards(level, day, step, cursed == 0, omen, broken, factionWins.merge(RaidFaction.TOLLER, 1, Integer::sum));
        }
        LOGGER.info("[Raid {}] Toller step {}: {}, {} cursed, {} died, fame {}", shortId(), step, result.label(), cursed, died, fame());
        omenTold.clear();
        tollerVisits.decided(level, day, won, grownVillagers());
        dirty();
    }

    /** Raids of the kinds there were before the Toller have come here, or were due. */
    boolean hadOldRaids() {
        return oldRaidsDue;
    }

    int tollerWins() {
        return factionWins.getOrDefault(RaidFaction.TOLLER, 0);
    }

    void tollerCalledOff(ServerLevel level) {
        ensureLoaded();
        tollerVisits.calledOff(level, currentDay(level));
    }

    public int tollerRaids() {
        ensureLoaded();
        return tollerRaids;
    }

    public void tollerRaidDecided() {
        ensureLoaded();
        tollerRaids++;
        dirty();
    }

    @Nullable
    public net.minecraft.core.BlockPos tollerGivesAt() {
        ensureLoaded();
        return tollerGivesAt;
    }

    /** His raid is decided and the ground has not taken them yet. 1: only those who came with him go, 2: every cursed one. */
    int tollerTakes;
    /** Who lies struck down as he wins, and stays: whatever happens before the ground has taken the others. */
    final java.util.Set<java.util.UUID> tollerStays = new java.util.HashSet<>();

    public void tollerGives(@Nullable net.minecraft.core.BlockPos at) {
        ensureLoaded();
        tollerGivesAt = at;
        dirty();
    }

    public com.alex.test.village.raid.toller.TollerLoot tollerLoot() {
        ensureLoaded();
        return tollerLoot;
    }


    boolean hasHeardToller() {
        return heardToller;
    }

    void hearsToller() {
        heardToller = true;
        markDirty();
    }

    /** The thieves' numbers are saved with the raid's. */
    void markDirty() {
        dirty();
    }

    /** Stacks a thief brought to the camp: gone for good, like a looter's. */
    void noteStolen(int stacks, double worth) {
        stacksLost += stacks;
        stolenValue += worth;
        dirty();
    }

    /** Emeralds' worth this raid may still carry off ({@link #LOOT_SHARE}); what is in a thief's bag now is not yet taken off it. */
    double lootLeft() {
        return lootCap - stolenValue;
    }

    /** A thief left with the retreat. */
    void noteThiefAway() {
        // Running from a fallen Warlord is a rout, not a getaway.
        if (!warlordDown) escaped++;
        dirty();
    }

    /**
     * A Raiding Thief of this raid, not yet in the world: by the camp's fire, or where the waves come in while the
     * camp is outside the running world. Null: no room for it now.
     */
    @Nullable
    RaidThief createThief(ServerLevel level) {
        if (raidId == null) return null;
        // In a Bad Omen raid from the side it will run back to, not from the next wave's.
        BlockPos origin = omenRaid() && camp != null && level.isPositionEntityTicking(camp) ? camp : spawnOrigin(level);
        if (origin == null) return null;
        List<BlockPos> ground = groundFor(RaiderKind.THIEF, origin);
        if (origin.equals(camp)) {
            List<BlockPos> byTheFire = ground.stream().filter(at -> at.distSqr(origin) <= 20).toList();
            if (!byTheFire.isEmpty()) ground = byTheFire;
        }
        return RaidSpawner.create(level, RaiderKind.THIEF, origin, ground, village.getVillageId(), raidId, generation,
                false, false) instanceof RaidThief thief ? thief : null;
    }

    /** A raid of ours or a challenge raid is being fought here now. */
    private boolean fighting() {
        return isActive() || challengeActive;
    }

    /** The Bad Omen raid's 30 seconds before the horn. */
    private boolean omenCountdown() {
        return stage == Stage.WARNING && faction == RaidFaction.CHALLENGE;
    }

    /** The horde and the Bad Omen raid come from sides around the village rather than from one camp. */
    private boolean usesSides() {
        return faction == RaidFaction.HORDE || faction == RaidFaction.CHALLENGE;
    }

    /** A raid of any kind is on, or the Toller is on his way since noon: no time for visitors and traders. */
    public boolean isBusy() {
        ensureLoaded();
        return isActive() || TollerRaid.isOn(village) || tollerVisits.isExpected();
    }

    /**
     * Raiders are attacking now (our own raid's assault or retreat, or a vanilla
     * challenge raid), or a Bad Omen raid is about to, or the Toller is here: the village must not sleep.
     */
    public boolean inProgress() {
        // Asked before the village's first tick too: whether it may fall asleep hangs on it.
        ensureLoaded();
        return fighting() || omenCountdown() || TollerRaid.isOn(village);
    }

    /**
     * The village alarm holds through this raid's whole attack: a warband's,
     * the riders' or kidnappers' still hunting, each a few minutes at most.
     * Not the horde or a captive held at camp, which last until sunrise:
     * sheltering villagers never go to bed, so a night-long alarm would keep
     * the whole village up.
     */
    public boolean holdsAlarm() {
        // Not kidnappers: with everyone sheltering the whole attack they never found
        // anyone; the curfew bell before it is the warning.
        if (TollerRaid.holdsAlarm(village)) return true;
        if (stage != Stage.ASSAULT) return false;
        // A Bad Omen raid holds the alarm only once someone has rung a bell for it.
        if (faction == RaidFaction.CHALLENGE) return omenBellRung;
        return faction == RaidFaction.WARBAND || faction == RaidFaction.RIDERS;
    }

    /**
     * A Bad Omen raid's raiders are here and nobody has rung a bell for them
     * yet, or for the Toller: the village does not know. A lookout or a guard who sees them
     * should go and ring one. (Not in the countdown: nobody can see it coming.)
     */
    public boolean needsWarningBell() {
        return faction == RaidFaction.CHALLENGE && stage == Stage.ASSAULT && !omenBellRung || TollerRaid.needsBell(village);
    }

    /** A bell was rung in this village (see GuardAlertSystem.soundAlarm): a Bad Omen raid is now known. */
    public void onAlarmSounded() {
        TollerRaid.bellRung(village);
        if (faction != RaidFaction.CHALLENGE || !(stage == Stage.ASSAULT || omenCountdown())) return;
        if (!omenBellRung) LOGGER.info("[Raid {}] Bad Omen raid: the bell was rung, the village knows", shortId());
        omenBellRung = true;
    }

    /**
     * The village stopped (its Town Hall is gone) and will not tick: a raid of
     * ours is called off and its bar comes down, else it would stand frozen,
     * bar on screen, until the village is restored. A Bad Omen raid is
     * vanilla's and goes on.
     */
    public void onVillageInactive(ServerLevel level) {
        if (!loaded) return;
        tollerVisits.villageStopped();
        if (stage != Stage.IDLE) {
            cancel(level, currentDay(level), Tr.c("chat.dynamicvillages.raid.no_town_hall",
                    "Without a Town Hall the village is no prize: the raiders left."));
        }
        if (bar != null) {
            bar.removeAllPlayers();
            bar = null;
        }
    }

    /** Nobody may sleep at this village now: a raid is on, or the Toller is on his way since noon (sleeping would skip him). */
    public boolean blocksSleep(ServerLevel level) {
        ensureLoaded();
        return inProgress() || tollerVisits.isExpected();
    }

    /** Minecraft's own raid (Bad Omen) is on in this village, steered by us. */
    public boolean isChallengeActive() {
        return challengeActive;
    }

    /** The Mayor's old setting counts no more: raids are off only by an operator ({@link RaidSwitch}). */
    private RaidFrequency frequency() {
        return com.alex.test.Config.raidsEnabled() ? RaidFrequency.NORMAL : RaidFrequency.OFF;
    }

    /** Whether the Toller is to come today, as far as the calendar knows; not when raids are off. */
    public boolean isExpectedToday(ServerLevel level) {
        if (frequency() == RaidFrequency.OFF) return false;
        long next = tollerVisits.calendar().nextDay();
        return isBusy() || next >= 0 && next <= currentDay(level);
    }

    // =========================================================================
    // Ticking
    // =========================================================================

    public void tick(ServerLevel level) {
        if (DynamicVillages.isServerStopping()) return;
        // A dormant village is skipped before this is called; this keeps it
        // safe if it is ever ticked from somewhere else.
        if (village.isDormantOrReconciling()) return;
        ensureLoaded();
        TollerRaid.tick(level, village);
        if (++timer < CHECK_INTERVAL) return;
        timer = 0;
        checks++;

        long villageTime = VillageDays.villageTime(level.getDayTime());
        long day = Math.floorDiv(villageTime, VillageDays.DAY_TICKS);
        long clock = Math.floorMod(villageTime, VillageDays.DAY_TICKS);

        if (beforeToller) {
            beforeToller = false;
            oldRaidsDue = raidsSeen > 0;
            dirty();
        }
        // Not before its storage rooms are known again after a start: what was stolen goes back into them.
        if (stage != Stage.IDLE && !village.isRestoringBuildings()) endsOldRaid(level, day);
        tollerVisits.ask(level, day, clock, grownVillagers(), mayorUsed && RaidCamp.builtCentre(village) != null, stage == Stage.IDLE && !challengeActive);
        if (day != lastSeenDay) {
            lastSeenDay = day;
            schedule.observe(day, OLD_FIRST_DAYS);
            fadeFame(day);
            dirty();
        }
        if (stage == Stage.IDLE && !campBlocks.isEmpty() && day >= packUpDay) {
            RaidCamp.takeDown(level, campBlocks);
            if (campBlocks.isEmpty()) camp = null;
            dirty();
        }

        ways.forgetUnused(level.getGameTime());
        if (challengeActive) tickChallenge(level, day);
        if (com.alex.test.village.villagers.cartographer.CartographerSwitch.ON && fighting()) {
            int[] doors = RaidCamp.builtBox(village);
            boolean found = doors != null && trace.watch(level, doors, alive.keySet());
            if (doors != null && challengeActive) found |= trace.watch(level, doors, challengeRaiders);
            if (found) dirty();
        }
        if (checks % TROPHY_CHECK_EVERY == 0) checkTrophyWall(level);
        updateBar(level);
    }

    /**
     * A raid of those there were before the Toller, out of an old save: its raiders have no orders any more, so it is over, and whoever and
     * whatever it took comes back. One that had not begun yet goes without a word, and a Bad Omen given for it calls the Toller.
     */
    private void endsOldRaid(ServerLevel level, long day) {
        boolean begun = isActive() || pulledBack;
        int omen = !begun && faction == RaidFaction.CHALLENGE ? omenLevel : 0;
        // Only the size is asked: its houses may not be loaded yet, and the rest he looks at himself when he comes (TollerVisits.omenRises).
        boolean calls = omen > 0 && grownVillagers() >= com.alex.test.village.raid.toller.TollerSchedule.GROWN;
        cancel(level, day, begun ? Tr.c("chat.dynamicvillages.raid.old_over", "The old raid is over. The raiders left, and what they stole is back in the village.")
                : omen > 0 && !calls ? Tr.c("chat.dynamicvillages.toller.omen.fades", "The Bad Omen fades: the Toller does not come.") : null);
        if (calls) tollerVisits.omen(level, omen, OMEN_COUNTDOWN_TICKS);
    }

    /** What was stolen and lies in the camp's war chest goes back into the village's storage (this loads the chest's chunk, once). */
    private void emptiesWarChest(ServerLevel level) {
        BlockPos chest = RaidCamp.warChest(campBlocks);
        // Still the camp's own chest, not something of a player's put there since.
        if (chest == null || !level.getBlockState(chest).is(net.minecraft.world.level.block.Blocks.CHEST)
                || !(level.getBlockEntity(chest) instanceof net.minecraft.world.Container box)) return;
        List<ItemStack> stolen = new ArrayList<>();
        for (int i = 0; i < box.getContainerSize(); i++) {
            ItemStack stack = box.removeItemNoUpdate(i);
            if (!stack.isEmpty()) stolen.add(stack);
        }
        box.setChanged();
        for (ItemStack stack : stolen) {
            if (RaidTrophies.deliver(village, level, List.of(stack)) == null) net.minecraft.world.level.block.Block.popResource(level, chest.above(), stack);
        }
    }

    /**
     * After the away catch-up: raids stand still while nobody is there, the
     * days the catch-up lives through included, so the time away neither
     * brings the next raid closer, fades fame, takes a camp down nor runs out
     * a waiting raid's patience (a camp that pulled back is still there, and
     * attacks again once someone is near). Every day mark moves {@code days}
     * later. The Bad Omen spoils wait ({@code lastOmenSpoilsDay}) is the
     * player's own and still runs.
     */
    public void skipDaysAway(long days) {
        if (days <= 0L) return;
        ensureLoaded();
        schedule.shiftBy(days);
        tollerVisits.shift(days);
        if (fameDecayDay != Long.MIN_VALUE) fameDecayDay += days;
        if (packUpDay != Long.MIN_VALUE) packUpDay += days;
        if (stage == Stage.WARNING || stage == Stage.CAMP) attackDay += days;
        dirty();
    }

    /** Fame fades a point every {@link #FAME_FADE_DAYS} village days. */
    private void fadeFame(long day) {
        if (fameDecayDay == Long.MIN_VALUE || day < fameDecayDay) {
            fameDecayDay = day;
            return;
        }
        long steps = (day - fameDecayDay) / FAME_FADE_DAYS;
        if (steps <= 0) return;
        fame = RaidMath.fade(fame, steps);
        fameDecayDay += steps * FAME_FADE_DAYS;
    }

    // =========================================================================
    // Where raids come from (raiders reach the village, 12-21)
    // =========================================================================

    /** A wave's spot outside its camp is looked for this often. */
    private static final long EDGE_LOOK_TICKS = 100L;

    /** Round 1 ({@code raidwayin}): the walk-in maps are being made: wait a check, then choose. */
    private boolean waysPending(ServerLevel level) {
        return com.alex.test.village.WalkFeel.raidWayIn && ways.fresh(level, false) == RaidWays.State.WAIT;
    }

    /**
     * Round 1: the walk-in map this raid's spots are picked on: that of its own raiders, or when it has no
     * ground outside (a walled village and the dead, who open no gate) the other kind's: they then come up to
     * the wall at the gate. Null: none at all (no village map, or sealed off): spots are found the old way.
     */
    @Nullable
    private WayIn spotWay() {
        if (!com.alex.test.village.WalkFeel.raidWayIn) return null;
        boolean opensDoors = faction != RaidFaction.HORDE && faction != RaidFaction.RIDERS;
        WayIn own = ways.of(opensDoors);
        if (own != null && !own.places().isEmpty()) return own;
        WayIn other = ways.of(!opensDoors);
        return other != null && !other.places().isEmpty() ? other : null;
    }

    /**
     * Round 1: the best spot to come from towards {@code angle} ({@link RaidSpots}); null when there is none now.
     * {@code anywhere}: among the houses too, rather than none.
     */
    @Nullable
    private RaidCamp.Spot waySpot(ServerLevel level, double angle, boolean forCamp, List<BlockPos> apart,
                                  @Nullable BlockPos nearest, boolean anywhere) {
        WayIn way = spotWay();
        return way == null ? null : RaidSpots.pick(level, village, way, angle, forCamp, apart, nearest, anywhere);
    }

    /**
     * Round 1: the camp, or every side, is outside the running world (the player is at the far end of a big
     * village, or it runs a short way only): the wave comes in at the edge nearest it, instead of waiting for
     * somebody to come nearer. Not saved. Null when there is no such place either, or the switch is off.
     */
    @Nullable
    private BlockPos edgeOrigin(ServerLevel level) {
        if (!com.alex.test.village.WalkFeel.raidWayIn) return null;
        BlockPos usual = usesSides() ? (sides.isEmpty() ? null : sides.get(wavesSent % sides.size())) : camp;
        if (usual == null) return null;
        long now = level.getGameTime();
        if (now >= edgeLookedAt && now - edgeLookedAt < EDGE_LOOK_TICKS) {
            return edgeSpot != null && level.isPositionEntityTicking(edgeSpot) ? edgeSpot : null;
        }
        if (waysPending(level)) return null;
        edgeLookedAt = now;
        RaidCamp.Spot spot = waySpot(level, 0, false, List.of(), usual, true);
        edgeSpot = spot == null ? null : spot.pos();
        return edgeSpot;
    }

    /** The walk-in map of {@code raider}'s kind, as last made; null when there is none (yet). */
    @Nullable
    WayIn wayOf(PathfinderMob raider) {
        return ways.of(opensDoors(raider));
    }

    /** Illagers and witches open doors and gates, but not the big ones; the dead and riders open nothing. */
    private static boolean opensDoors(PathfinderMob raider) {
        return raider instanceof Raider && !(raider instanceof net.minecraft.world.entity.monster.Ravager)
                && !(raider instanceof com.alex.test.village.raid.warlord.RaidWarlord);
    }

    /** As {@link #opensDoors(PathfinderMob)}, before there is one. */
    private static boolean opensDoors(RaiderKind kind) {
        return switch (kind) {
            case PILLAGER, VINDICATOR, WITCH, EVOKER, THIEF -> true;
            default -> false;
        };
    }

    /** The ground round {@code origin} a raider of {@code kind} can walk in from; empty with the switch off or no map. */
    private List<BlockPos> groundFor(RaiderKind kind, BlockPos origin) {
        if (!com.alex.test.village.WalkFeel.raidWayIn) return List.of();
        WayIn way = ways.of(opensDoors(kind));
        // The dead or a ravager outside a wall: their own map ends inside it, the others' goes on out here.
        if (way == null || way.distance(origin) < 0) way = ways.of(!opensDoors(kind));
        return way == null ? List.of() : way.groundNear(origin, GROUND_XZ, GROUND_Y);
    }

    private static final int GROUND_XZ = 6;
    private static final int GROUND_Y = 3;

    private int grownVillagers() {
        int count = 0;
        for (VillagerModel model : village.getVillagers()) {
            if (tollerHeld().isAway(model.npcId)) continue;
            if (model.brain() != null && model.brain().profession() != Profession.CHILD) count++;
        }
        return count;
    }

    /** The warband's waves for the current budget and tier, with the siege beast twist applied. */
    private List<List<RaiderKind>> planWarband(RandomGenerator rng) {
        List<List<RaiderKind>> planned = RaidPlanner.plan(budget, tier, com.alex.test.Config.maxRaidersAlive(), rng);
        // A small raid (a village with few or no defenders) never gets the ravager: it costs
        // more than the whole capped budget (spec 5.3).
        if (twists.contains(RaidTwist.SIEGE_BEAST)) {
            if (budget >= SIEGE_BEAST_MIN_BUDGET) planned = RaidTwist.withSiegeBeast(planned);
            else twists.remove(RaidTwist.SIEGE_BEAST);
        }
        return new ArrayList<>(planned);
    }

    /** The "Hungry" twist: looters take only food, from storage rooms and kitchens. */
    boolean hungry() {
        return twists.contains(RaidTwist.HUNGRY);
    }

    /** "at dusk", "after dark" for a night attack, or "at dawn" for riders, in each player's language. */
    private Component attackWhenText() {
        if (faction == RaidFaction.RIDERS) return Tr.c("chat.dynamicvillages.raid.when.dawn", "at dawn");
        return twists.contains(RaidTwist.NIGHT_ATTACK) ? Tr.c("chat.dynamicvillages.raid.when.dark", "after dark")
                : Tr.c("chat.dynamicvillages.raid.when.dusk", "at dusk");
    }

    /** The scout was beaten: before the camp is up, the warband loses a fifth of its strength. */
    private void onScoutDown(ServerLevel level) {
        scoutId = null;
        if (stage != Stage.WARNING || scoutDown) return;
        scoutDown = true;
        budget = Math.max(RaidMath.MIN_BUDGET, (int) Math.round(budget * 0.8));
        waves = planWarband(ThreadLocalRandom.current());
        totalPlanned = 0;
        for (List<RaiderKind> wave : waves) totalPlanned += wave.size();
        RaidMessages.important(village, level, RaidMessages.MARK_WIN, ChatFormatting.GREEN,
                Tr.c("chat.dynamicvillages.raid.scout_down", "The scout is down! The warband will be smaller: %1$s in %2$s.",
                        raiders(totalPlanned), wavesText(waves.size())), null);
        LOGGER.info("[Raid {}] scout beaten: budget {} -> {} raiders", shortId(), budget, totalPlanned);
        dirty();
    }

    /** The scout goes back to its band (camp up, raid over or called off). */
    private void recallScout(ServerLevel level) {
        if (scoutId == null) return;
        Entity scout = level.getEntity(scoutId);
        if (scout != null && scout.isAlive()) scout.discard();
        scoutId = null;
    }

    /** Where the camp is, or will be, seen from the village: one way, or two for a raid from several sides. */
    private List<RaidMessages.Compass> bearings() {
        BlockPos centre = RaidCamp.builtCentre(village);
        if (centre == null) return List.of(RaidMessages.Compass.EDGE);
        if (usesSides() && sides.size() > 1) {
            RaidMessages.Compass first = RaidMessages.compass(centre, sides.get(0));
            RaidMessages.Compass second = RaidMessages.compass(centre, sides.get(1));
            return first == second ? List.of(first) : List.of(first, second);
        }
        if (camp != null) return List.of(RaidMessages.compass(centre, camp));
        BlockPos ahead = centre.offset((int) Math.round(Math.cos(campAngle) * 10), 0,
                (int) Math.round(Math.sin(campAngle) * 10));
        return List.of(RaidMessages.compass(centre, ahead));
    }

    /** "to the north", "to the north and to the east": where the camp is, for chat. */
    private Component toward() {
        List<RaidMessages.Compass> ways = bearings();
        if (ways.size() == 1) return RaidMessages.toward(ways.get(0));
        return Tr.c("chat.dynamicvillages.raid.two_ways", "%1$s and %2$s",
                RaidMessages.toward(ways.get(0)), RaidMessages.toward(ways.get(1)));
    }

    /** "from the north", "from the north and from the east": where the raiders come from, for chat. */
    private Component from() {
        BlockPos centre = waveAtEdge && waveOrigin != null ? RaidCamp.builtCentre(village) : null;
        if (centre != null) return RaidMessages.from(RaidMessages.compass(centre, waveOrigin));
        List<RaidMessages.Compass> ways = bearings();
        if (ways.size() == 1) return RaidMessages.from(ways.get(0));
        return Tr.c("chat.dynamicvillages.raid.two_ways", "%1$s and %2$s",
                RaidMessages.from(ways.get(0)), RaidMessages.from(ways.get(1)));
    }

    /**
     * Where the next wave comes from, if that is in the running part of the
     * world: the warband's camp, or the next of the horde's sides that is; else
     * the edge of the running world nearest them ({@link #edgeOrigin}).
     */
    @Nullable
    private BlockPos spawnOrigin(ServerLevel level) {
        if (!usesSides()) {
            return camp != null && level.isPositionEntityTicking(camp) ? camp : edgeOrigin(level);
        }
        for (int i = 0; i < sides.size(); i++) {
            BlockPos side = sides.get((wavesSent + i) % sides.size());
            if (level.isPositionEntityTicking(side)) return side;
        }
        return edgeOrigin(level);
    }

    // =========================================================================
    // The Bad Omen raid
    // =========================================================================

    /** The Bad Omen raid is on (counting down or fighting). */
    boolean omenRaid() {
        return stage != Stage.IDLE && faction == RaidFaction.CHALLENGE;
    }

    /**
     * A player with Bad Omen stands in or near this village: it calls the Toller, or adds to an omen that already does. True when the omen was
     * used; false when it was refused and the player keeps it (a line says why, once).
     *
     * <p>The Mayor's raid setting does not matter here: it is the player's
     * choice. Only the server's raid switch, Peaceful and the disableRaids rule do.
     *
     * @param omen the player's omen level, the Bad Omen amplifier plus one (1 to 5)
     */
    public boolean onBadOmen(ServerLevel level, ServerPlayer player, int omen) {
        ensureLoaded();
        // A raid of Minecraft's own is on here (never two at once), or an old one out of a save is just being called off: the omen waits.
        if (stage != Stage.IDLE || challengeActive) return refuseOmen(player, null);
        return tollerOmen(level, player, RaidOmenMath.clampLevel(omen));
    }

    /** A Bad Omen could call him here, today or another day. */
    boolean canTakeOmen(ServerLevel level) {
        ensureLoaded();
        return com.alex.test.Config.raidsEnabled() && level.getDifficulty() != Difficulty.PEACEFUL && !level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DISABLE_RAIDS)
                && RaidCamp.builtCentre(village) != null && grownVillagers() >= com.alex.test.village.raid.toller.TollerSchedule.GROWN;
    }

    /** The Toller comes for it, whatever his own day is. */
    private boolean tollerOmen(ServerLevel level, ServerPlayer player, int omen) {
        if (!com.alex.test.Config.raidsEnabled()) return refuseOmen(player, Tr.c("chat.dynamicvillages.raid.omen_refused.server_off",
                "Raids are turned off on this server."));
        if (level.getDifficulty() == Difficulty.PEACEFUL || level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_DISABLE_RAIDS)) return refuseOmen(player, null);
        if (RaidCamp.builtCentre(village) == null || grownVillagers() < com.alex.test.village.raid.toller.TollerSchedule.GROWN) {
            return refuseOmen(player, Tr.c("chat.dynamicvillages.raid.omen_refused.too_small", "There is nothing here worth raiding yet."));
        }
        if (TollerRaid.isOn(village)) return refuseOmen(player, Tr.c("chat.dynamicvillages.toller.omen.here", "The Toller is already here. Your Bad Omen waits for the next time."));
        if (tollerVisits.calendar().isTolling()) return refuseOmen(player, Tr.c("chat.dynamicvillages.toller.omen.today", "The far bell already tolls for this village today. Your Bad Omen waits."));
        if (!tollerVisits.isFree(level)) return refuseOmen(player, Tr.c("chat.dynamicvillages.toller.omen.elsewhere", "The Toller is at another village. Your Bad Omen waits."));
        int before = tollerVisits.omenLevel();
        if (before >= RaidOmenMath.MAX_LEVEL) return refuseOmen(player, Tr.c("chat.dynamicvillages.raid.omen_refused.max",
                "The omen cannot grow any stronger. Your Bad Omen waits."));
        omenTold.clear();
        int all = tollerVisits.omen(level, omen, OMEN_COUNTDOWN_TICKS);
        useOmen(player, all, tollerVisits.omenTicksLeft(level) + 40);
        RaidMessages.important(village, level, RaidMessages.MARK_ATTACK, ChatFormatting.RED, before == 0
                ? Tr.c("chat.dynamicvillages.toller.omen.start", "A Bad Omen falls on the village! The Toller comes in 30 seconds, harder than usual. The villagers don't know: ring the bell to warn them.")
                : Tr.c("chat.dynamicvillages.toller.omen.grows", "Another omen joins: the Toller will be harder still (Bad Omen %s).", RaidOmenMath.roman(all)), RaidCamp.builtCentre(village));
        dirty();
        return true;
    }

    /** Says why a Bad Omen was refused (once per player until the raid ends); always false. */
    private boolean refuseOmen(ServerPlayer player, @Nullable Component line) {
        if (line != null && omenTold.add(player.getUUID())) {
            RaidMessages.tell(player, RaidMessages.MARK_WARNING, ChatFormatting.YELLOW, line);
        }
        return false;
    }

    /** The Bad Omen is used up; the player shows the Raid Omen for the rest of the countdown instead. */
    private static void useOmen(ServerPlayer player, int level, int ticks) {
        player.removeEffect(MobEffects.BAD_OMEN);
        player.removeEffect(MobEffects.RAID_OMEN);
        // No raid omen position: Minecraft's own raid must not start from this effect.
        player.clearRaidOmenPosition();
        player.addEffect(new MobEffectInstance(MobEffects.RAID_OMEN, ticks, level - 1));
    }

    private void beginRetreat(ServerLevel level, long now, boolean broke) {
        boolean chase = broke && alive.isEmpty() && thieves.anyOut(level);
        stage = Stage.RETREAT;
        retreatSince = now;
        retreatBeaten = broke;
        Component text;
        if (faction == RaidFaction.RIDERS) {
            text = broke ? Tr.c("chat.dynamicvillages.raid.retreat.riders_broke", "The riders are fleeing back to their camp!")
                    : Tr.c("chat.dynamicvillages.raid.retreat.riders", "The riders have had their fun and ride off.");
        } else if (faction == RaidFaction.KIDNAPPERS) {
            text = broke ? Tr.c("chat.dynamicvillages.raid.retreat.kidnappers_broke",
                            "The kidnappers have failed and run back to their camp.")
                    : Tr.c("chat.dynamicvillages.raid.retreat.kidnappers", "The kidnappers give up and slink back to their camp.");
        } else if (chase) {
            text = faction == RaidFaction.CHALLENGE
                    ? Tr.c("chat.dynamicvillages.raid.retreat.thief_omen",
                            "The raiders are beaten, but a raiding thief is still about and runs for it!")
                    : Tr.c("chat.dynamicvillages.raid.retreat.thief",
                            "The warband is beaten, but a raiding thief is still about and runs for the camp!");
        } else {
            text = broke ? Tr.c("chat.dynamicvillages.raid.retreat.warband_broke",
                            "The warband is breaking! The raiders are running back to their camp.")
                    : Tr.c("chat.dynamicvillages.raid.retreat.warband", "The warband gives up and pulls back to its camp.");
        }
        // A Bad Omen raid only retreats when its Warlord falls, which has its own line, or for the last thief.
        if (faction != RaidFaction.CHALLENGE || chase) {
            RaidMessages.important(village, level, RaidMessages.MARK_WIN, ChatFormatting.GREEN, text, null);
        }
        LOGGER.info("[Raid {}] retreat ({}): {} beaten, {} left", shortId(), broke ? "broke" : "time up",
                beaten, alive.size());
        dirty();
    }

    /**
     * Every defender who fought gets practice for it: two working days for a
     * flawless win, one for a win, half for a defeat (they still learned).
     * A Bad Omen raid's level ({@code omen}, else 0) makes it worth more.
     */
    private void payFighters(RaidResult result, int omen) {
        float days = switch (result) {
            case FLAWLESS -> 2f;
            case VICTORY, COSTLY -> 1f;
            case DEFEAT -> 0.5f;
        };
        if (omen > 0) days = RaidOmenMath.practiceDays(days, omen);
        for (UUID id : fighters) {
            VillagerModel model = village.getModel(id);
            if (model == null || model.brain() == null || model.puppet() == null) continue;
            model.brain().onRaidVictoryExperience(model.puppet(), days);
        }
        if (!fighters.isEmpty()) LOGGER.info("[Raid {}] {} defender(s) got {} days' practice", shortId(), fighters.size(), days);
        fighters.clear();
    }

    /** A win: tonight the tavern feasts on the spoils (free cakes), if the village has a tavern. */
    private void holdFeast(ServerLevel level) {
        boolean tavern = false;
        for (Building building : village.getBuildings()) {
            if (building instanceof com.alex.test.village.building.TavernBuilding && building.isValid()) tavern = true;
        }
        if (!tavern) return;
        boolean tonight = com.alex.test.village.brain.FeastTable.addVictoryCakes(village, level, FEAST_CAKES);
        RaidMessages.important(village, level, RaidMessages.MARK_WIN, ChatFormatting.GREEN,
                tonight ? Tr.c("chat.dynamicvillages.raid.feast_tonight", "Tonight the tavern feasts on the spoils: cake for everyone!")
                        : Tr.c("chat.dynamicvillages.raid.feast_tomorrow",
                                "Tomorrow evening the tavern feasts on the spoils: cake for everyone!"), null);
    }

    /** A defender was hurt by a raider of this raid: it fought. */
    public void onDefenderHurt(com.alex.test.entity.NpcEntity defender) {
        if (!fighting()) return;
        if (fighters.add(defender.getNpcId())) dirty();
    }

    /**
     * Calls the raid off without a result (an old one out of a save, or no
     * Town Hall any more). The camp comes down at once.
     */
    private void cancel(ServerLevel level, long day, @Nullable Component message) {
        // A raid that attacked has an "attacked" row in the village log.
        boolean attacked = stage == Stage.ASSAULT || stage == Stage.RETREAT || pulledBack;
        freeCaptive(level, false, null);
        recallScout(level);
        discardTracked(level);
        thieves.discardAll(level, false);
        if (message != null) {
            RaidMessages.important(village, level, RaidMessages.MARK_WARNING, ChatFormatting.YELLOW, message, null);
        }
        if (attacked) logLeft(level, faction, message);
        LOGGER.info("[Raid {}] called off at stage {}", shortId(), stage);
        if (faction == RaidFaction.CHALLENGE) {
            // The Bad Omen raid was the player's: the schedule keeps its gap, and only waits two days.
            schedule.postponeTo(day + 2);
        } else {
            schedule.scheduleAfter(day, frequency(), tier, false, ThreadLocalRandom.current());
        }
        endRaid(day);
        // Taking the camp down empties its chest: what was stolen goes home first.
        emptiesWarChest(level);
        RaidCamp.takeDown(level, campBlocks);
        if (campBlocks.isEmpty()) camp = null;
    }

    private void endRaid(long packUp) {
        stage = Stage.IDLE;
        generation++;
        alive.clear();
        missingSince.clear();
        thieves.clear();
        waves = new ArrayList<>();
        wavesSent = 0;
        leaderId = null;
        pulledBack = false;
        raidId = null;
        sides.clear();
        omenLevel = 0;
        omenPlayers.clear();
        omenTold.clear();
        waveClearedAt = -1;
        // The horde's "camp" was only where it came from: nothing to pack up.
        if (campBlocks.isEmpty()) camp = null;
        packUpDay = packUp;
        dirty();
    }

    /** Every raider of this raid still in the world leaves it. What looters carry goes back where it came from. */
    private void discardTracked(ServerLevel level) {
        for (UUID id : alive.keySet()) {
            Entity entity = level.getEntity(id);
            if (entity == null || !entity.isAlive()) continue;
            if (entity instanceof PathfinderMob raider && RaidLoot.isCarrying(raider)) RaidLoot.giveBack(level, raider);
            RaidSpawner.discardWithMount(entity);
        }
        alive.clear();
        missingSince.clear();
    }

    // =========================================================================
    // Raider orders and events
    // =========================================================================

    /**
     * Where looters bring what they took. The Bad Omen raid has no camp and no
     * chest: its looters drop the goods where they get away (null).
     */
    @Nullable
    BlockPos warChest() {
        return omenRaid() ? null : RaidCamp.warChest(campBlocks);
    }

    /** A raider of this raid died; a looter's goods go back to storage. */
    public void onRaiderDeath(ServerLevel level, net.minecraft.world.entity.Mob raider, @Nullable Entity killer) {
        UUID raiderId = raider.getUUID();
        if (raiderId.equals(scoutId)) {
            // Beaten only by the village (a player or a defender), not by a fall or a river.
            if (killer instanceof net.minecraft.world.entity.player.Player
                    || killer instanceof com.alex.test.entity.NpcEntity) {
                onScoutDown(level);
            } else {
                scoutId = null;
            }
            return;
        }
        // A thief is no fighter: it brings the warband no nearer to breaking.
        if (thieves.onDeath(level, raider)) {
            if (killer instanceof com.alex.test.entity.NpcEntity npc && npc.getProfession().isDefender()) {
                fighters.add(npc.getNpcId());
            }
            return;
        }
        RaiderKind kind = alive.remove(raiderId);
        boolean challenge = kind == null && challengeRaiders.remove(raiderId);
        if (challenge) kind = RaidSpawner.kindOf(raider);
        if (kind == null) return;
        beaten++;
        if (kind == RaiderKind.WARLORD) onWarlordDown(level, raider);
        // With this one down their captive is free: the one who drags it off, or the last of them at the camp.
        if (faction == RaidFaction.KIDNAPPERS && captiveId != null && killer instanceof net.minecraft.server.level.ServerPlayer saver
                && (raiderId.equals(snatcherId) && !captiveAtCamp || alive.isEmpty())) {
            VillagerModel held = village.getModel(captiveId);
            if (held != null) com.alex.test.village.brain.DiaryPlayer.freed(held.puppet(), saver);
            captiveSaver = saver.getGameProfile().getName();
        }
        if (raiderId.equals(snatcherId)) {
            RaidKidnap.markCaptor(raider, false);
            if (captiveId != null && !captiveAtCamp) {
                freeCaptive(level, false, Tr.c("chat.dynamicvillages.raid.captive.kidnapper_fell",
                        "%s got free when the kidnapper fell, and runs home!", captiveNameAtStart()));
            } else if (captiveId == null && !captiveFreed) {
                // Not caught yet: another of the team tries.
                snatcherId = alive.isEmpty() ? null : alive.keySet().iterator().next();
            }
        }
        if (killer instanceof com.alex.test.entity.NpcEntity npc && npc.getProfession().isDefender()) {
            fighters.add(npc.getNpcId());
        }
        // Part of the raid's spoils come from the raiders themselves (the war chest holds the rest),
        // but only from those the village beat: none from a fall, lava, drowning or the sun alone.
        // A quarter of a raider's cost on average (a zombie 1 in 4, a ravager 2); the Warlord costs nothing and drops 1.
        if (beatenByVillage(raider, killer)) {
            double worth = kind == RaiderKind.WARLORD ? 1.0
                    : RaidMath.dropWorth(kind.cost(), twists.contains(RaidTwist.ELITE_GEAR), challenge);
            int dropped = RaidMath.rollDrop(worth, raider.getRandom().nextDouble());
            for (ItemStack emeralds : RaidEmeralds.make(village, dropped)) raider.spawnAtLocation(emeralds, 0.5F);
        }
        missingSince.remove(raiderId);
        if (RaidLoot.isCarrying(raider)) {
            int back = RaidLoot.giveBack(level, raider);
            RaidMessages.detail(village, level, RaidMessages.MARK_WIN, ChatFormatting.GREEN,
                    back == 1 ? Tr.c("chat.dynamicvillages.raid.looter_beaten_one", "A looter was beaten: %s stack went back to storage", back)
                            : Tr.c("chat.dynamicvillages.raid.looter_beaten", "A looter was beaten: %s stacks went back to storage", back),
                    raider.blockPosition());
        }
        if (raiderId.equals(leaderId)) {
            leaderDown = true;
            RaidMessages.important(village, level, RaidMessages.MARK_WIN, ChatFormatting.GREEN,
                    faction == RaidFaction.CHALLENGE ? Tr.c("chat.dynamicvillages.raid.banner_down_omen", "The banner carrier has fallen!")
                            : Tr.c("chat.dynamicvillages.raid.banner_down", "The warband's banner carrier has fallen!"), null);
        }
        dirty();
    }

    /**
     * The village beat this raider: someone of the village killed it, or hit it
     * in the last few seconds before a fall, fire or the sun finished it.
     */
    private static boolean beatenByVillage(net.minecraft.world.entity.Mob raider, @Nullable Entity killer) {
        if (fightsForVillage(killer)) return true;
        LivingEntity lastHit = raider.getLastHurtByMob();
        return lastHit != null && raider.tickCount - raider.getLastHurtByMobTimestamp() <= KILL_CREDIT_TICKS
                && fightsForVillage(lastHit);
    }

    /** A player (their arrows count as them), a player's tamed animal, one of our villagers or an iron golem. */
    private static boolean fightsForVillage(@Nullable Entity entity) {
        if (entity instanceof net.minecraft.world.entity.OwnableEntity pet
                && pet.getOwner() instanceof net.minecraft.world.entity.player.Player) {
            return true;
        }
        return entity instanceof net.minecraft.world.entity.player.Player
                || entity instanceof com.alex.test.entity.NpcEntity
                || entity instanceof net.minecraft.world.entity.animal.IronGolem
                || com.alex.test.village.golem.SmallGolem.of(entity) != null;
    }

    /**
     * The Warlord fell: its Helm where it lies (or in storage, if it fell in lava
     * or out of the world), and the raiders still about lose heart and run. The
     * raid ends as a win once they are gone.
     */
    private void onWarlordDown(ServerLevel level, net.minecraft.world.entity.Mob warlord) {
        warlordDown = true;
        RaidMessages.important(village, level, RaidMessages.MARK_WIN, ChatFormatting.GREEN,
                Tr.c("chat.dynamicvillages.raid.warlord_fallen", "The Warlord has fallen! The raiders flee."), warlord.blockPosition());
        RaidTrophies.dropOrDeliver(village, level, warlord, new ItemStack(com.alex.test.ModItems.WARLORD_HELM.get()));
        LOGGER.info("[Raid {}] Warlord down: {} raider(s) flee", shortId(), alive.size());
        if (stage == Stage.ASSAULT) beginRetreat(level, level.getGameTime(), true);
    }

    /** The Warlord fighting this village's raid fell below half its health. */
    public void onWarlordEnraged(ServerLevel level, Entity warlord) {
        if (!isActive()) return;
        RaidMessages.important(village, level, RaidMessages.MARK_ATTACK, ChatFormatting.RED,
                Tr.c("chat.dynamicvillages.raid.warlord_enraged", "The Warlord is enraged!"), warlord.blockPosition());
    }

    /** A villager died: counted when it belongs here and a raid is on. */
    public void onVillagerDeath(UUID npcId, BlockPos where) {
        if (village.getModel(npcId) == null) return;
        TollerRaid.villagerDied(village);
        if (!fighting()) return;
        deaths++;
        trace.fell(where);
        dirty();
    }

    /** A tagged raider is joining the world: one of an old raid that is just being called off, or it belongs to no raid any more. */
    public Adoption adopt(PathfinderMob raider, RaidSpawner.Tagged tag) {
        ensureLoaded();
        if (!tag.raidId().equals(raidId) || tag.generation() != generation) return Adoption.STALE;
        if (raider.getUUID().equals(scoutId) && stage == Stage.WARNING) return Adoption.ADOPTED;
        return isActive() && (thieves.has(raider) || alive.containsKey(raider.getUUID())) ? Adoption.ADOPTED : Adoption.STALE;
    }

    // =========================================================================
    // Kidnappers
    // =========================================================================

    /** This villager is held by the kidnappers right now. */
    public boolean isCaptive(com.alex.test.entity.NpcEntity npc) {
        ensureLoaded();
        return captiveId != null && captiveId.equals(npc.getNpcId());
    }

    /** {@link #captiveName} at the start of a sentence: "A villager", not "a villager", while its body is not loaded. */
    private Component captiveNameAtStart() {
        VillagerModel model = captiveId == null ? null : village.getModel(captiveId);
        com.alex.test.entity.NpcEntity npc = model == null ? null : model.puppet();
        return npc == null ? Tr.c("chat.dynamicvillages.raid.captive.someone_start", "A villager") : npc.getDisplayName();
    }

    private Component captiveName() {
        VillagerModel model = captiveId == null ? null : village.getModel(captiveId);
        com.alex.test.entity.NpcEntity npc = model == null ? null : model.puppet();
        return npc == null ? Tr.c("chat.dynamicvillages.raid.captive.someone", "a villager") : npc.getDisplayName();
    }

    /** The captive goes free and walks home. */
    private void freeCaptive(ServerLevel level, boolean byRescue, @Nullable Component message) {
        if (captiveId == null) return;
        VillagerModel model = village.getModel(captiveId);
        if (model != null) {
            model.setBrainSuspended(false);
            com.alex.test.entity.NpcEntity npc = model.puppet();
            if (npc != null) {
                npc.getNavigation().stop();
                npc.setActivityLabel(byRescue ? "rescued" : "free");
                if (byRescue && model.brain() != null) model.brain().needs().addWellbeing(20f);
            }
            com.alex.test.village.brain.DiaryNews.onCaptive(village, level, model, true, captiveSaver);
        }
        captiveSaver = null;
        if (snatcherId != null) {
            Entity snatcher = level.getEntity(snatcherId);
            if (snatcher != null) RaidKidnap.markCaptor(snatcher, false);
        }
        if (byRescue) rescued = true;
        captiveFreed = true;
        RaidKidnap.markCaptive(captiveId, false);
        captiveId = null;
        captiveAtCamp = false;
        if (message != null) {
            RaidMessages.important(village, level, RaidMessages.MARK_WIN, ChatFormatting.GREEN, message, null);
        }
        dirty();
    }

    /**
     * A player right clicked a villager. When it is the captive and no
     * kidnapper is near it, it is untied: a rescue. True when the click was
     * about the captive (handled, even if the guards were still there).
     */
    public boolean tryRescue(ServerLevel level, net.minecraft.server.level.ServerPlayer player,
                             com.alex.test.entity.NpcEntity npc) {
        ensureLoaded();
        if (captiveId == null || !captiveId.equals(npc.getNpcId())) return false;
        for (UUID id : alive.keySet()) {
            Entity raider = level.getEntity(id);
            if (raider != null && raider.isAlive() && raider.distanceToSqr(npc) <= RESCUE_CLEAR_SQ) {
                player.displayClientMessage(Tr.c("chat.dynamicvillages.raid.captive.guarded",
                        "Beat the kidnappers guarding %s first.", npc.getDisplayName()), true);
                return true;
            }
        }
        captiveSaver = player.getGameProfile().getName();
        freeCaptive(level, true, Tr.c("chat.dynamicvillages.raid.captive.rescued",
                "%1$s freed %2$s! The kidnappers have lost their prize.", player.getName(), npc.getDisplayName()));
        com.alex.test.village.brain.DiaryPlayer.freed(npc, player);
        return true;
    }

    // =========================================================================
    // Skeleton riders on the outskirts
    // =========================================================================

    /** A rider killed a farm animal of the village. */
    public void onAnimalKilled() {
        if (!isActive()) return;
        animalsKilled++;
        dirty();
    }

    // =========================================================================
    // Trophies
    // =========================================================================

    /** A win: a trophy for the first against this kind of raid, and every fifth after. */
    private void awardTrophy(ServerLevel level, RaidFaction kind) {
        int wins = factionWins.merge(kind, 1, Integer::sum);
        dirty();
        if (wins != 1 && wins % 5 != 0) return;
        BlockPos at = RaidTrophies.give(village, level, kind);
        if (at == null) return;
        Component name = RaidTrophies.itemFor(kind).getDescription();
        RaidMessages.important(village, level, RaidMessages.MARK_WIN, ChatFormatting.GOLD,
                Tr.c("chat.dynamicvillages.raid.trophy", "A trophy for the Town Hall: the %s is waiting for you. "
                        + "Hang it in an item frame there.", name), at);
    }

    /** Each different trophy hung in the Town Hall adds fame, once. */
    private void checkTrophyWall(ServerLevel level) {
        // While it hangs: a bonus of its own (TrophyFame) that never fades, counted again from what hangs now, so
        // taking a trophy down and hanging it again gains nothing. Nothing changes while the wall cannot be looked at.
        Set<RaidFaction> hung = RaidTrophies.hungInTownHall(village, level);
        if (hung == null) return;
        if (hung.contains(RaidFaction.TOLLER) && tollerWins() > 0) RaidTrophies.crackHanging(village, level, com.alex.test.village.raid.toller.TollerRewards.cracks(tollerWins()));
        TrophyFame.Change change = trophyFame.update(hung);
        if (change.none()) return;
        dirty();
        for (RaidFaction kind : change.added()) {
            RaidMessages.important(village, level, RaidMessages.MARK_WIN, ChatFormatting.GOLD,
                    Tr.c("chat.dynamicvillages.raid.trophy_hung", "The %s hangs in the Town Hall. The village is prouder: +2 fame.",
                            RaidTrophies.itemFor(kind).getDescription()), null);
        }
        // Only in the Village Log, not in chat.
        for (RaidFaction kind : change.removed()) {
            VillageLog.record(village, level, VillageLog.Kind.TOWN_HALL,
                    Tr.c("log.dynamicvillages.trophy_gone", "The %s no longer hangs in the Town Hall: -2 fame.",
                            RaidTrophies.itemFor(kind).getDescription()), null, village.getBellPos());
        }
    }

    // =========================================================================
    // Challenge raids: Minecraft's own raid (Bad Omen) on this village
    // =========================================================================

    /**
     * A raider of Minecraft's own raid joined the world with this village as
     * its target: one out of an old save, for none begins on a village of ours any more
     * ({@link OmenRights#under}). It is Minecraft's with all its raiders do;
     * the village's response and rewards are ours.
     */
    public void adoptChallenge(ServerLevel level, net.minecraft.world.entity.raid.Raider raider) {
        ensureLoaded();
        net.minecraft.world.entity.raid.Raid raid = raider.getCurrentRaid();
        // A raid already over (celebrating, or reloaded within its last 30 s) was scored already.
        if (raid == null || raid.isOver() || raid.isStopped()) return;
        if (!challengeActive || challengeVanillaId != raid.getId()) startChallenge(level, raid);
        UUID id = raider.getUUID();
        if (challengeRaiders.add(id)) {
            RaidSpawner.Tagged tag = RaidSpawner.tagOf(raider);
            // Nobody steals in this one any more; one tagged before the Raiding Thief came stays a looter.
            boolean looter = tag != null && challengeTag != null && challengeTag.equals(tag.raidId()) && tag.looter();
            RaidSpawner.tag(raider, village.getVillageId(), challengeTag, generation, RaidSpawner.kindOf(raider), looter);
            if (challengeCamp == null) challengeCamp = raider.blockPosition().immutable();
            dirty();
        }
    }

    private void startChallenge(ServerLevel level, net.minecraft.world.entity.raid.Raid raid) {
        long day = currentDay(level);
        // One raid at a time: ours, if any, makes way quietly and comes later.
        if (stage != Stage.IDLE) cancel(level, day, null);
        schedule.postponeTo(day + 2);
        challengeActive = true;
        challengeVanillaId = raid.getId();
        challengeTag = UUID.randomUUID();
        challengeCamp = null;
        challengeRaiders.clear();
        trace.clear();
        RaidCensus census = RaidCensus.of(village, level);
        villagersAtStart = census.villagers();
        lootCap = Math.max(1.0, census.wealth() * LOOT_SHARE);
        stolenValue = 0;
        stacksLost = 0;
        beaten = 0;
        deaths = 0;
        escaped = 0;
        lootAlarmSent = false;
        fighters.clear();
        twists.clear();
        lootChests.clear();
        GuardAlertSystem.soundAlarm(village, level);
        RaidMessages.important(village, level, RaidMessages.MARK_ATTACK, ChatFormatting.RED,
                Tr.c("chat.dynamicvillages.raid.challenge_start",
                        "The Bad Omen brought a raid to the village! Win it for double fame and spoils."), raid.getCenter());
        VillageLog.record(village, level, VillageLog.Kind.RAID, omenBegan(), null, raid.getCenter());
        LOGGER.info("[Raid {}] challenge: vanilla raid {} adopted", shortId(), challengeVanillaId);
        dirty();
    }

    /** Once a second while a challenge is on: who of its raiders is left, and its end. */
    private void tickChallenge(ServerLevel level, long day) {
        net.minecraft.world.entity.raid.Raid raid = level.getRaids().get(challengeVanillaId);
        if (raid == null || raid.isStopped() && !raid.isOver()) {
            finishChallenge(level, day, false, true);
            return;
        }
        if (raid.isOver()) {
            finishChallenge(level, day, raid.isVictory(), false);
            return;
        }
        challengeRaiders.removeIf(id -> {
            Entity entity = level.getEntity(id);
            return entity != null && !entity.isAlive();
        });
    }

    /**
     * The challenge is over. Won: graded like any raid, with double fame;
     * lost: a defeat; stopped without a result (the raid gave up): nothing.
     */
    private void finishChallenge(ServerLevel level, long day, boolean won, boolean noResult) {
        challengeActive = false;
        for (UUID id : challengeRaiders) {
            Entity entity = level.getEntity(id);
            if (entity instanceof PathfinderMob raider && RaidLoot.isCarrying(raider)) RaidLoot.giveBack(level, raider);
        }
        challengeRaiders.clear();
        challengeCamp = null;
        challengeTag = null;
        challengeVanillaId = -1;
        if (noResult) {
            logLeft(level, RaidFaction.CHALLENGE, Tr.c("log.dynamicvillages.raid.left.no_result",
                    "It stopped without a winner."));
            LOGGER.info("[Raid {}] challenge ended without a result", shortId());
            dirty();
            return;
        }
        RaidResult result = won ? RaidResult.grade(true, deaths, stacksLost, 0, villagersAtStart) : RaidResult.DEFEAT;
        for (VillagerModel model : village.getVillagers()) {
            if (model.brain() != null) model.brain().needs().addWellbeing(result.moodChange());
        }
        if (result.isWin()) village.afterEvents().raidWon(village, level, fighters, deaths > 0 || result == RaidResult.COSTLY);
        payFighters(result, 0);
        if (result == RaidResult.FLAWLESS || result == RaidResult.VICTORY) holdFeast(level);
        fame = Math.max(0, Math.min(RaidMath.MAX_FAME, fame + 2 * result.fameChange()));
        raidsSeen++;
        if (result.isWin()) raidsWon++;
        record.add(0, new Record(day, RaidFaction.CHALLENGE, result, beaten, deaths, escaped, stacksLost, 0));
        trace.close(day);
        while (record.size() > RECORD_SIZE) record.remove(record.size() - 1);
        List<Component> parts = new ArrayList<>();
        parts.add(raidersBeaten(beaten));
        if (stacksLost > 0) parts.add(stacksStolen(stacksLost));
        parts.add(died(deaths));
        parts.add(Tr.c("chat.dynamicvillages.raid.over.fame", "fame %s", fame()));
        Component facts = RaidMessages.joined(parts, " · ");
        RaidMessages.result(village, level, result.isWin() ? RaidMessages.MARK_WIN : RaidMessages.MARK_DEATH,
                result.isWin() ? ChatFormatting.GREEN : ChatFormatting.RED,
                Tr.c("chat.dynamicvillages.raid.over.challenge", "Challenge over: %1$s · %2$s",
                        resultName(result), facts));
        logOver(level, RaidFaction.CHALLENGE, result, facts);
        if (result.isWin()) awardTrophy(level, RaidFaction.CHALLENGE);
        LOGGER.info("[Raid {}] challenge over: {} ({} beaten, {} deaths), fame {}", shortId(), result.label(),
                beaten, deaths, fame());
        dirty();
    }

    /** Someone opened this village's Mayor: raids may come from now on. */
    public void markMayorUsed() {
        ensureLoaded();
        if (mayorUsed) return;
        mayorUsed = true;
        dirty();
    }

    // =========================================================================
    // The raid bar
    // =========================================================================

    private void updateBar(ServerLevel level) {
        if (!isActive() && !omenCountdown()) {
            if (bar != null) {
                bar.removeAllPlayers();
                bar = null;
            }
            return;
        }
        if (bar == null) {
            bar = new ServerBossEvent(Component.empty(), BossEvent.BossBarColor.RED,
                    BossEvent.BossBarOverlay.PROGRESS);
        }
        int unsent = 0;
        for (int i = wavesSent; i < waves.size(); i++) unsent += waves.get(i).size();
        int left = alive.size() + unsent;
        String mark;
        Component text;
        float progress = totalPlanned <= 0 ? 0.0F : Math.min(1.0F, left / (float) totalPlanned);
        int wave = Math.max(1, wavesSent);
        if (omenCountdown()) {
            long ticksLeft = Math.max(0, omenHornAt - level.getGameTime());
            mark = "☠ ";
            text = Tr.c("chat.dynamicvillages.raid.bar.omen_countdown", "Bad Omen %1$s · the raid comes in %2$s s",
                    RaidOmenMath.roman(omenLevel), (ticksLeft + 19) / 20);
            progress = Math.min(1.0F, ticksLeft / (float) OMEN_COUNTDOWN_TICKS);
        } else if (faction == RaidFaction.CHALLENGE) {
            mark = "⚔ ";
            if (stage == Stage.RETREAT) {
                // Whoever has not come yet never will; a thief still out there counts.
                left = alive.size() + thieves.count();
                progress = totalPlanned <= 0 ? 0.0F : Math.min(1.0F, left / (float) totalPlanned);
            }
            text = Tr.c("chat.dynamicvillages.raid.bar.omen", "Bad Omen %1$s · wave %2$s of %3$s · %4$s left",
                    RaidOmenMath.roman(omenLevel), wave, waves.size(), left);
        } else if (faction == RaidFaction.HORDE) {
            mark = "☠ ";
            text = Tr.c("chat.dynamicvillages.raid.bar.horde", "Night horde · until sunrise · %1$s beaten · %2$s about",
                    beaten, alive.size());
        } else if (faction == RaidFaction.RIDERS) {
            mark = "⚔ ";
            text = stage == Stage.RETREAT
                    ? Tr.c("chat.dynamicvillages.raid.bar.riders_fleeing", "Skeleton riders · %s left · fleeing", left)
                    : Tr.c("chat.dynamicvillages.raid.bar.riders", "Skeleton riders · %s left", left);
        } else if (faction == RaidFaction.KIDNAPPERS) {
            if (captiveId != null) {
                mark = "⚠ ";
                text = captiveAtCamp
                        ? Tr.c("chat.dynamicvillages.raid.bar.captive_at_camp", "Kidnappers took %s · tied up at their camp",
                                captiveName())
                        : Tr.c("chat.dynamicvillages.raid.bar.captive", "Kidnappers took %s · stop them!", captiveName());
            } else {
                mark = "⚔ ";
                text = stage == Stage.RETREAT
                        ? Tr.c("chat.dynamicvillages.raid.bar.kidnappers_running", "Kidnappers · %s left · running off", left)
                        : Tr.c("chat.dynamicvillages.raid.bar.kidnappers", "Kidnappers · %s left", left);
            }
        } else if (stage == Stage.RETREAT) {
            mark = "⚔ ";
            int running = alive.size() + thieves.count();
            text = Tr.c("chat.dynamicvillages.raid.bar.warband_retreat", "Illager warband · running back to camp · %s left", running);
            progress = totalPlanned <= 0 ? 0.0F : Math.min(1.0F, running / (float) totalPlanned);
        } else {
            mark = "⚔ ";
            text = Tr.c("chat.dynamicvillages.raid.bar.warband", "Illager warband · wave %1$s of %2$s · %3$s left",
                    wave, waves.size(), left);
        }
        bar.setName(Component.literal(mark).append(text));
        bar.setProgress(progress);
        Set<ServerPlayer> wanted = new HashSet<>();
        for (ServerPlayer player : RaidMessages.audience(village, level)) {
            if (TownAlertPrefs.of(player).seesFight()) wanted.add(player);
        }
        for (ServerPlayer player : new ArrayList<>(bar.getPlayers())) {
            if (!wanted.contains(player)) bar.removePlayer(player);
        }
        for (ServerPlayer player : wanted) bar.addPlayer(player);
    }

    /** Takes the raid bar off every screen (server stopping, village removed). */
    public void clearBar() {
        if (bar != null) {
            bar.removeAllPlayers();
            bar = null;
        }
    }

    // =========================================================================
    // Commands and the Mayor
    // =========================================================================

    public String status() {
        ensureLoaded();
        StringBuilder out = new StringBuilder();
        out.append("stage=").append(stage)
                .append(" frequency=").append(frequency())
                .append(" nextRaidDay=").append(schedule.nextRaidDay())
                .append(" firstDay=").append(schedule.firstDay())
                .append(" mayorUsed=").append(mayorUsed)
                .append(" fame=").append(fame()).append(" trophyFame=").append(trophyFame.bonus())
                .append(" raids=").append(raidsSeen);
        if (stage != Stage.IDLE) {
            out.append(" budget=").append(budget).append(" tier=").append(tier)
                    .append(" attackDay=").append(attackDay)
                    .append(" waves=").append(wavesSent).append('/').append(waves.size())
                    .append(" alive=").append(alive.size())
                    .append(" beaten=").append(beaten)
                    .append(" escaped=").append(escaped)
                    .append(" deaths=").append(deaths)
                    .append(" faction=").append(faction)
                    .append(" twists=").append(twists)
                    .append(" scout=").append(scoutId == null ? (scoutDown ? "beaten" : "none") : "out")
                    .append(" stolen=").append(String.format("%.1f/%.1f", stolenValue, lootCap))
                    .append(" stacksLost=").append(stacksLost)
                    .append(" thieves=").append(thieves.status(village.getLevel()))
                    .append(" leaderDown=").append(leaderDown)
                    .append(" warlord=").append(warlordDown ? "down" : warlordId != null ? "up" : "none")
                    .append(" camp=").append(camp == null ? "none" : camp.toShortString());
            if (faction == RaidFaction.CHALLENGE) {
                out.append(" omen=").append(omenLevel).append(" omenPlayers=").append(omenPlayers.size())
                        .append(" deathLimit=").append(RaidOmenMath.deathLimit(villagersAtStart))
                        .append(" defenders=").append(RaidCensus.defendersAlive(village)).append("/").append(defendersAtStart);
            }
            WayIn way = spotWay();
            out.append(" wayIn=").append(way == null ? "none" : way.size() + " tiles, " + way.places().size() + " places");
        }
        if (bestOmenWon > 0) out.append(" bestOmenWon=").append(bestOmenWon);
        if (!campBlocks.isEmpty()) out.append(" campBlocks=").append(campBlocks.size()).append(" packUpDay=").append(packUpDay);
        return out.toString();
    }

    /** Threat, defense and budget for the village as it is now. */
    public String threatReport(ServerLevel level) {
        RaidCensus census = RaidCensus.of(village, level);
        int threat = RaidMath.threat(census.villagers(), census.wealth(), fame());
        int raidBudget = RaidMath.budget(threat, census.defense(), RaidCensus.difficultyScale(level.getDifficulty()));
        return String.format("villagers=%d wealth=%.0f fame=%d threat=%d defense=%.1f defenders=%d budget=%d tier=%d size='%s'",
                census.villagers(), census.wealth(), fame(), threat, census.defense(), census.defenders(),
                raidBudget, RaidMath.tier(threat), RaidMath.sizeWord(raidBudget, census.defense()));
    }

    /**
     * The Mayor's Raids page: one line per past raid (the last ten), newest first. Like {@link #totalsLine} and
     * {@link #statusLine}, sent as keys with their English, so each player reads it in their own language.
     */
    public List<Component> historyLines() {
        ensureLoaded();
        List<Component> lines = new ArrayList<>();
        for (Record past : record) {
            List<Component> parts = new ArrayList<>();
            parts.add(Tr.c("screen.dynamicvillages.mayor.raids.day", "Day %s", past.day()));
            parts.add(past.omenLevel() > 0
                    ? Tr.c("screen.dynamicvillages.mayor.raids.omen_raid", "Bad Omen raid %s", RaidOmenMath.roman(past.omenLevel()))
                    : factionTitle(past.faction()));
            parts.add(resultName(past.result()));
            parts.add(Tr.c("screen.dynamicvillages.mayor.raids.beaten", "%s beaten", past.beaten()));
            if (past.stacksLost() > 0) parts.add(stacksStolen(past.stacksLost()));
            parts.add(died(past.deaths()));
            lines.add(RaidMessages.joined(parts, " · "));
        }
        return lines;
    }

    /**
     * What the village map may show. Never more than the village was told: a warned side, but not of a night horde
     * (nobody says from where) nor of quiet scouts, and the camp once it stands. Nothing while raiders are about, and
     * nothing of a Bad Omen raid before it.
     */
    public com.alex.test.village.cartography.MapRaids forMap(List<com.alex.test.village.cartography.MapRaids.Spot> posts) {
        ensureLoaded();
        int from = -1;
        List<com.alex.test.village.cartography.MapRaids.Spot> campSpot = List.of();
        boolean ours = faction != RaidFaction.CHALLENGE && faction != RaidFaction.HORDE;
        if (ours && stage == Stage.CAMP && camp != null) {
            campSpot = com.alex.test.village.cartography.MapRaids.Spot.of(List.of(camp));
        } else if (ours && stage == Stage.WARNING && !twists.contains(RaidTwist.QUIET_SCOUTS)) {
            RaidMessages.Compass side = bearings().get(0);
            if (side != RaidMessages.Compass.EDGE && side != RaidMessages.Compass.NEARBY) {
                from = side.ordinal() - RaidMessages.Compass.NORTH.ordinal();
            }
        }
        List<Component> history = trace.hasPast() ? historyLines() : List.of();
        return new com.alex.test.village.cartography.MapRaids(from, campSpot, fighting(),
                history.isEmpty() ? Component.empty() : history.get(0),
                com.alex.test.village.cartography.MapRaids.Spot.of(trace.pastWays()),
                com.alex.test.village.cartography.MapRaids.Spot.of(trace.pastFallen()), posts);
    }

    /** "3 raids won, 1 lost" over the village's whole life. */
    public Component totalsLine() {
        ensureLoaded();
        if (raidsSeen == 0) return Tr.c("screen.dynamicvillages.mayor.raids.no_raids", "No raids yet.");
        int lost = raidsSeen - raidsWon;
        return raidsWon == 1
                ? Tr.c("screen.dynamicvillages.mayor.raids.totals_one", "%1$s raid won, %2$s lost", raidsWon, lost)
                : Tr.c("screen.dynamicvillages.mayor.raids.totals", "%1$s raids won, %2$s lost", raidsWon, lost);
    }

    /** "Illager warband": a raid's name at the start of a Raids page line ({@link RaidFaction#label} is the English). */
    private static Component factionTitle(RaidFaction kind) {
        return switch (kind) {
            case WARBAND -> Tr.c("screen.dynamicvillages.mayor.raids.faction.warband", "Illager warband");
            case HORDE -> Tr.c("screen.dynamicvillages.mayor.raids.faction.horde", "Night horde");
            case RIDERS -> Tr.c("screen.dynamicvillages.mayor.raids.faction.riders", "Skeleton riders");
            case KIDNAPPERS -> Tr.c("screen.dynamicvillages.mayor.raids.faction.kidnappers", "Kidnappers");
            case CHALLENGE -> Tr.c("screen.dynamicvillages.mayor.raids.faction.omen", "Bad Omen raid");
            case TOLLER -> Tr.c("screen.dynamicvillages.mayor.raids.faction.toller", "The Toller");
        };
    }

    /** The strongest Bad Omen raid won here (1 to 5), or 0. */
    public int bestOmenWon() {
        ensureLoaded();
        return bestOmenWon;
    }

    /** The raid now or on its way in a few words, for the Overview; null while all is quiet. {@link #statusLine} says more. */
    @Nullable
    public Component alertLine() {
        ensureLoaded();
        if (challengeActive) return Tr.c("screen.dynamicvillages.mayor.overview.raid.now", "Raid now: %s", factionTitle(RaidFaction.CHALLENGE));
        if (TollerRaid.isOn(village)) return Tr.c("screen.dynamicvillages.mayor.overview.raid.now", "Raid now: %s", factionTitle(RaidFaction.TOLLER));
        if (tollerVisits.isExpected()) return Tr.c("screen.dynamicvillages.mayor.overview.raid.toller", "The Toller is on his way");
        if (stage == Stage.IDLE || faction == null) return null;
        Component who = factionTitle(faction);
        return switch (stage) {
            case WARNING -> faction == RaidFaction.CHALLENGE
                    ? Tr.c("screen.dynamicvillages.mayor.overview.raid.soon", "Raid any moment: %s", who)
                    : Tr.c("screen.dynamicvillages.mayor.overview.raid.tomorrow", "Raid tomorrow: %s", who);
            case CAMP -> Tr.c("screen.dynamicvillages.mayor.overview.raid.camp", "Raiders camp nearby: %s", who);
            case RETREAT -> Tr.c("screen.dynamicvillages.mayor.overview.raid.retreat", "Raiders on the run: %s", who);
            default -> Tr.c("screen.dynamicvillages.mayor.overview.raid.now", "Raid now: %s", who);
        };
    }

    /**
     * One line for the Mayor's Village rules page and the top of the Raids page. Where the raiders are comes from
     * {@link #toward} ("to the north", "nearby"), so a camp next to the village no longer reads "seen to the nearby".
     */
    public Component statusLine() {
        ensureLoaded();
        if (challengeActive) {
            return Tr.c("screen.dynamicvillages.mayor.raids.status.omen_on", "A Bad Omen raid is on! Win it for extra fame and spoils.");
        }
        if (TollerRaid.isOn(village)) return Tr.c("screen.dynamicvillages.mayor.raids.status.toller_here", "The Toller is here! Strike his bell while it hangs open.");
        if (stage == Stage.IDLE && frequency() != RaidFrequency.OFF && tollerVisits.isExpected()) {
            return Tr.c("screen.dynamicvillages.mayor.raids.status.toller_comes", "A bell tolls, far away. The Toller is on his way.");
        }
        Component now = switch (stage) {
            case IDLE -> frequency() == RaidFrequency.OFF ? Tr.c("screen.dynamicvillages.mayor.raids.status.off", "Raids are off.")
                    : raidsSeen == 0 ? Tr.c("screen.dynamicvillages.mayor.raids.status.none_yet",
                            "No raiders yet. They come once the village has grown.")
                    : Tr.c("screen.dynamicvillages.mayor.raids.status.quiet", "Quiet for now.");
            case WARNING -> byFaction(
                    Tr.c("screen.dynamicvillages.mayor.raids.status.warning.warband",
                            "A warband is gathering %1$s. Expect it tomorrow %2$s.", toward(), attackWhenText()),
                    Tr.c("screen.dynamicvillages.mayor.raids.status.warning.horde",
                            "The dead are restless. A night horde comes tomorrow night."),
                    Tr.c("screen.dynamicvillages.mayor.raids.status.warning.riders",
                            "Skeleton riders were seen %s. They strike the fields at dawn.", toward()),
                    Tr.c("screen.dynamicvillages.mayor.raids.status.warning.kidnappers",
                            "Kidnappers were seen %s. They come tomorrow at dusk.", toward()),
                    Tr.c("screen.dynamicvillages.mayor.raids.status.warning.omen",
                            "A Bad Omen hangs over the village. Raiders come any moment!"));
            case CAMP -> faction == RaidFaction.HORDE
                    ? Tr.c("screen.dynamicvillages.mayor.raids.status.camp.horde", "The night horde is waiting in the dark.")
                    : faction == RaidFaction.RIDERS
                    ? Tr.c("screen.dynamicvillages.mayor.raids.status.camp.riders", "Skeleton riders are camped %s. They strike at dawn.", toward())
                    : faction == RaidFaction.KIDNAPPERS
                    ? Tr.c("screen.dynamicvillages.mayor.raids.status.camp.kidnappers", "Kidnappers are camped %s. Keep everyone in at dusk.", toward())
                    : Tr.c("screen.dynamicvillages.mayor.raids.status.camp.warband", "A warband is camped %1$s. It attacks %2$s.",
                            toward(), attackWhenText());
            case ASSAULT -> faction == RaidFaction.CHALLENGE
                    ? Tr.c("screen.dynamicvillages.mayor.raids.status.assault.omen", "Bad Omen raid! Wave %1$s of %2$s.",
                            Math.max(1, wavesSent), waves.size())
                    : faction == RaidFaction.HORDE
                    ? Tr.c("screen.dynamicvillages.mayor.raids.status.assault.horde", "The night horde is here! Hold out until sunrise.")
                    : faction == RaidFaction.RIDERS
                    ? Tr.c("screen.dynamicvillages.mayor.raids.status.assault.riders", "Skeleton riders are on the outskirts!")
                    : faction == RaidFaction.KIDNAPPERS
                    ? (captiveId != null
                            ? Tr.c("screen.dynamicvillages.mayor.raids.status.assault.taken", "%s has been taken to the kidnappers' camp!", captiveNameAtStart())
                            : Tr.c("screen.dynamicvillages.mayor.raids.status.assault.kidnappers", "Kidnappers are in the village!"))
                    : Tr.c("screen.dynamicvillages.mayor.raids.status.assault.warband", "Under attack!");
            case RETREAT -> faction == RaidFaction.CHALLENGE
                    ? Tr.c("screen.dynamicvillages.mayor.raids.status.retreat.omen", "The last of the raiders are running away.")
                    : Tr.c("screen.dynamicvillages.mayor.raids.status.retreat", "The raiders are running back to their camp.");
        };
        if (record.isEmpty()) return now;
        return Tr.c("screen.dynamicvillages.mayor.raids.status.last_raid", "%1$s Last raid: %2$s.", now,
                resultName(record.get(0).result()));
    }

    // =========================================================================
    // Saving
    // =========================================================================

    void ensureLoaded() {
        if (!loaded) load(village.rules().raidState());
    }

    private void dirty() {
        village.markPersistentDataDirty();
    }

    static long currentDay(ServerLevel level) {
        return Math.floorDiv(VillageDays.villageTime(level.getDayTime()), VillageDays.DAY_TICKS);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("firstDay", schedule.firstDay());
        tag.putLong("nextRaidDay", schedule.nextRaidDay());
        tag.putLong("lastSeenDay", lastSeenDay);
        tag.putBoolean("mayorUsed", mayorUsed);
        tag.putBoolean("heardToller", heardToller);
        if (!tollerLoot.isEmpty()) tag.put("tollerLoot", tollerLoot.save());
        tag.putInt("tollerRaids", tollerRaids);
        tag.putInt("tollerTakes", tollerTakes);
        if (tollerTakes > 0 && !tollerStays.isEmpty()) {
            net.minecraft.nbt.ListTag stays = new net.minecraft.nbt.ListTag();
            for (java.util.UUID one : tollerStays) stays.add(net.minecraft.nbt.NbtUtils.createUUID(one));
            tag.put("tollerStays", stays);
        }
        if (tollerGivesAt != null) tag.putLong("tollerGivesAt", tollerGivesAt.asLong());
        if (tollerHeld.size() > 0) {
            ListTag held = new ListTag();
            for (String line : tollerHeld.save()) held.add(net.minecraft.nbt.StringTag.valueOf(line));
            tag.put("tollerHeld", held);
        }
        CompoundTag toller = TollerRaid.save(village);
        if (toller != null) tag.put("toller", toller);
        // Not before this village has ticked once: until then what is left of the old raids is not cleared away.
        if (!beforeToller) tag.put("tollerVisits", tollerVisits.save());
        tag.putBoolean("oldRaidsDue", oldRaidsDue);
        tag.putInt("fame", fame);
        tag.putLong("fameDecayDay", fameDecayDay);
        CompoundTag wins = new CompoundTag();
        for (Map.Entry<RaidFaction, Integer> entry : factionWins.entrySet()) wins.putInt(entry.getKey().name(), entry.getValue());
        tag.put("factionWins", wins);
        ListTag hung = new ListTag();
        for (RaidFaction kind : trophyFame.hanging()) hung.add(StringTag.valueOf(kind.name()));
        tag.put("trophiesHanging", hung);
        tag.putBoolean("challengeActive", challengeActive);
        tag.putInt("challengeVanillaId", challengeVanillaId);
        if (challengeTag != null) tag.putUUID("challengeTag", challengeTag);
        if (challengeCamp != null) tag.putLong("challengeCamp", challengeCamp.asLong());
        if (challengeActive) {
            tag.putInt("villagersAtStart", villagersAtStart);
            tag.putDouble("lootCap", lootCap);
            tag.putDouble("stolenValue", stolenValue);
            tag.putInt("stacksLost", stacksLost);
            tag.putInt("beaten", beaten);
            tag.putInt("deaths", deaths);
            tag.putInt("escaped", escaped);
        }
        tag.putInt("raidsSeen", raidsSeen);
        tag.putInt("raidsWon", raidsWon);
        tag.putInt("bestOmenWon", bestOmenWon);
        if (lastOmenSpoilsDay != Long.MIN_VALUE) tag.putLong("lastOmenSpoilsDay", lastOmenSpoilsDay);
        tag.putInt("generation", generation);
        tag.putString("stage", stage.name());
        tag.putString("faction", faction.name());
        ListTag recent = new ListTag();
        for (RaidFaction past : recentFactions) recent.add(StringTag.valueOf(past.name()));
        tag.put("recentFactions", recent);
        ListTag sideList = new ListTag();
        for (BlockPos side : sides) sideList.add(net.minecraft.nbt.LongTag.valueOf(side.asLong()));
        tag.put("sides", sideList);
        tag.put("campBlocks", RaidCamp.save(campBlocks));
        CompoundTag marks = trace.save();
        if (!marks.isEmpty()) tag.put("trace", marks);
        tag.putLong("packUpDay", packUpDay);
        if (camp != null) tag.putLong("camp", camp.asLong());
        ListTag records = new ListTag();
        for (Record past : record) {
            CompoundTag entry = new CompoundTag();
            entry.putLong("day", past.day());
            entry.putString("result", past.result().name());
            entry.putInt("beaten", past.beaten());
            entry.putInt("deaths", past.deaths());
            entry.putInt("escaped", past.escaped());
            entry.putString("faction", past.faction().name());
            entry.putInt("stacksLost", past.stacksLost());
            entry.putInt("omenLevel", past.omenLevel());
            records.add(entry);
        }
        tag.put("record", records);
        if (stage == Stage.IDLE || raidId == null) return tag;

        tag.putUUID("raidId", raidId);
        tag.putLong("attackDay", attackDay);
        tag.putInt("budget", budget);
        tag.putInt("tier", tier);
        tag.putDouble("defense", defense);
        tag.putInt("villagersAtStart", villagersAtStart);
        tag.putInt("defendersAtStart", defendersAtStart);
        tag.putDouble("campAngle", campAngle);
        tag.putString("sizeWord", sizeWord);
        ListTag waveList = new ListTag();
        for (List<RaiderKind> wave : waves) {
            List<String> names = new ArrayList<>();
            for (RaiderKind kind : wave) names.add(kind.name());
            waveList.add(StringTag.valueOf(String.join(",", names)));
        }
        tag.put("waves", waveList);
        tag.putInt("wavesSent", wavesSent);
        tag.putInt("totalPlanned", totalPlanned);
        tag.putInt("lastWaveSize", lastWaveSize);
        tag.putInt("beaten", beaten);
        tag.putInt("deaths", deaths);
        tag.putInt("escaped", escaped);
        if (leaderId != null) tag.putUUID("leader", leaderId);
        tag.putBoolean("leaderDown", leaderDown);
        if (warlordId != null) tag.putUUID("warlord", warlordId);
        tag.putBoolean("warlordDown", warlordDown);
        tag.putBoolean("pulledBack", pulledBack);
        tag.putBoolean("retreatBeaten", retreatBeaten);
        tag.putLong("campBuiltAt", campBuiltAt);
        tag.putLong("hornAt", hornAt);
        tag.putLong("lastWaveAt", lastWaveAt);
        tag.putLong("retreatSince", retreatSince);
        tag.putDouble("lootCap", lootCap);
        tag.putDouble("stolenValue", stolenValue);
        tag.putInt("stacksLost", stacksLost);
        tag.putBoolean("lootAlarmSent", lootAlarmSent);
        if (scoutId != null) tag.putUUID("scout", scoutId);
        if (scoutPost != null) tag.putLong("scoutPost", scoutPost.asLong());
        tag.putBoolean("scoutDown", scoutDown);
        ListTag twistList = new ListTag();
        for (RaidTwist twist : twists) twistList.add(StringTag.valueOf(twist.name()));
        tag.put("twists", twistList);
        tag.putBoolean("twistsRevealed", twistsRevealed);
        tag.putBoolean("curfewSent", curfewSent);
        tag.putInt("totalSpawned", totalSpawned);
        tag.putInt("animalsKilled", animalsKilled);
        tag.putInt("cropsLost", cropsLost);
        if (snatcherId != null) tag.putUUID("snatcher", snatcherId);
        if (captiveId != null) tag.putUUID("captive", captiveId);
        tag.putBoolean("captiveAtCamp", captiveAtCamp);
        tag.putLong("capturedAt", capturedAt);
        tag.putInt("taken", taken);
        tag.putBoolean("rescued", rescued);
        tag.putBoolean("captiveFreed", captiveFreed);
        tag.putInt("omenLevel", omenLevel);
        tag.putBoolean("omenSpoilsHeld", omenSpoilsHeld);
        tag.putLong("omenHornAt", omenHornAt);
        tag.putLong("waveClearedAt", waveClearedAt);
        ListTag omenList = new ListTag();
        for (UUID id : omenPlayers) omenList.add(net.minecraft.nbt.NbtUtils.createUUID(id));
        tag.put("omenPlayers", omenList);
        ListTag fighterList = new ListTag();
        for (UUID id : fighters) fighterList.add(net.minecraft.nbt.NbtUtils.createUUID(id));
        tag.put("fighters", fighterList);
        ListTag raiders = new ListTag();
        for (Map.Entry<UUID, RaiderKind> entry : alive.entrySet()) {
            CompoundTag raider = new CompoundTag();
            raider.putUUID("id", entry.getKey());
            raider.putString("kind", entry.getValue().name());
            raiders.add(raider);
        }
        tag.put("alive", raiders);
        tag.put("thieves", thieves.save());
        return tag;
    }

    public void load(@Nullable CompoundTag tag) {
        loaded = true;
        if (tag == null || tag.isEmpty()) return;
        schedule.restore(tag.contains("firstDay") ? tag.getLong("firstDay") : -1,
                tag.contains("nextRaidDay") ? tag.getLong("nextRaidDay") : -1);
        lastSeenDay = tag.contains("lastSeenDay") ? tag.getLong("lastSeenDay") : Long.MIN_VALUE;
        mayorUsed = tag.getBoolean("mayorUsed");
        heardToller = tag.getBoolean("heardToller");
        tollerLoot.load(tag.getCompound("tollerLoot"));
        tollerRaids = tag.getInt("tollerRaids");
        tollerTakes = tag.getInt("tollerTakes");
        tollerStays.clear();
        for (net.minecraft.nbt.Tag one : tag.getList("tollerStays", net.minecraft.nbt.Tag.TAG_INT_ARRAY)) tollerStays.add(net.minecraft.nbt.NbtUtils.loadUUID(one));
        tollerGivesAt = tag.contains("tollerGivesAt") ? net.minecraft.core.BlockPos.of(tag.getLong("tollerGivesAt")) : null;
        List<String> held = new ArrayList<>();
        for (Tag line : tag.getList("tollerHeld", Tag.TAG_STRING)) held.add(line.getAsString());
        tollerHeld = com.alex.test.village.raid.toller.HeldList.load(held);
        TollerRaid.load(village, tag.getCompound("toller"));
        beforeToller = !tag.contains("tollerVisits");
        oldRaidsDue = tag.getBoolean("oldRaidsDue");
        tollerVisits.load(tag.getCompound("tollerVisits"));
        fame = tag.getInt("fame");
        fameDecayDay = tag.contains("fameDecayDay") ? tag.getLong("fameDecayDay") : Long.MIN_VALUE;
        factionWins.clear();
        CompoundTag wins = tag.getCompound("factionWins");
        for (String key : wins.getAllKeys()) factionWins.put(RaidFaction.byName(key), wins.getInt(key));
        boolean oldTrophies = !tag.contains("trophiesHanging", Tag.TAG_LIST);
        ListTag hung = tag.getList(oldTrophies ? "trophiesHung" : "trophiesHanging", Tag.TAG_STRING);
        Set<RaidFaction> kinds = java.util.EnumSet.noneOf(RaidFaction.class);
        for (int i = 0; i < hung.size(); i++) kinds.add(RaidFaction.byName(hung.getString(i)));
        trophyFame.set(kinds);
        // An older save added each kind's 2 into fame for good: move it into the trophy bonus. The next look at the
        // wall (once a minute) takes it away for any kind no longer hanging.
        if (oldTrophies) fame = Math.max(0, fame - TrophyFame.bonusFor(kinds.size()));
        challengeActive = tag.getBoolean("challengeActive");
        challengeVanillaId = tag.contains("challengeVanillaId") ? tag.getInt("challengeVanillaId") : -1;
        challengeTag = tag.hasUUID("challengeTag") ? tag.getUUID("challengeTag") : null;
        challengeCamp = tag.contains("challengeCamp") ? BlockPos.of(tag.getLong("challengeCamp")) : null;
        if (challengeActive) {
            villagersAtStart = tag.getInt("villagersAtStart");
            lootCap = tag.getDouble("lootCap");
            stolenValue = tag.getDouble("stolenValue");
            stacksLost = tag.getInt("stacksLost");
            beaten = tag.getInt("beaten");
            deaths = tag.getInt("deaths");
            escaped = tag.getInt("escaped");
        }
        raidsSeen = tag.getInt("raidsSeen");
        raidsWon = tag.getInt("raidsWon");
        bestOmenWon = tag.getInt("bestOmenWon");
        lastOmenSpoilsDay = tag.contains("lastOmenSpoilsDay") ? tag.getLong("lastOmenSpoilsDay") : Long.MIN_VALUE;
        generation = tag.getInt("generation");
        campBlocks.clear();
        campBlocks.addAll(RaidCamp.load(tag, "campBlocks"));
        trace.load(tag.getCompound("trace"));
        packUpDay = tag.contains("packUpDay") ? tag.getLong("packUpDay") : Long.MIN_VALUE;
        camp = tag.contains("camp") ? BlockPos.of(tag.getLong("camp")) : null;
        record.clear();
        ListTag records = tag.getList("record", Tag.TAG_COMPOUND);
        for (int i = 0; i < records.size(); i++) {
            CompoundTag entry = records.getCompound(i);
            RaidResult result = RaidResult.byName(entry.getString("result"));
            if (result == null) continue;
            record.add(new Record(entry.getLong("day"), RaidFaction.byName(entry.getString("faction")), result,
                    entry.getInt("beaten"), entry.getInt("deaths"), entry.getInt("escaped"), entry.getInt("stacksLost"),
                    entry.getInt("omenLevel")));
        }
        faction = RaidFaction.byName(tag.getString("faction"));
        omenLevel = 0;
        omenHornAt = 0;
        waveClearedAt = -1;
        omenPlayers.clear();
        recentFactions.clear();
        ListTag recent = tag.getList("recentFactions", Tag.TAG_STRING);
        for (int i = 0; i < recent.size() && i < RECENT_FACTIONS; i++) {
            recentFactions.add(RaidFaction.byName(recent.getString(i)));
        }
        sides.clear();
        ListTag sideList = tag.getList("sides", Tag.TAG_LONG);
        for (int i = 0; i < sideList.size(); i++) {
            if (sideList.get(i) instanceof net.minecraft.nbt.LongTag side) sides.add(BlockPos.of(side.getAsLong()));
        }

        Stage saved;
        try {
            saved = Stage.valueOf(tag.getString("stage"));
        } catch (IllegalArgumentException e) {
            saved = Stage.IDLE;
        }
        if (saved == Stage.IDLE || !tag.hasUUID("raidId")) {
            stage = Stage.IDLE;
            return;
        }
        stage = saved;
        raidId = tag.getUUID("raidId");
        attackDay = tag.getLong("attackDay");
        budget = tag.getInt("budget");
        tier = Math.max(1, tag.getInt("tier"));
        defense = tag.getDouble("defense");
        villagersAtStart = tag.getInt("villagersAtStart");
        defendersAtStart = tag.getInt("defendersAtStart");
        campAngle = tag.getDouble("campAngle");
        sizeWord = tag.getString("sizeWord");
        waves = new ArrayList<>();
        ListTag waveList = tag.getList("waves", Tag.TAG_STRING);
        for (int i = 0; i < waveList.size(); i++) {
            List<RaiderKind> wave = new ArrayList<>();
            for (String name : waveList.getString(i).split(",")) {
                RaiderKind kind = RaiderKind.byName(name);
                if (kind != null) wave.add(kind);
            }
            if (!wave.isEmpty()) waves.add(wave);
        }
        wavesSent = Math.min(tag.getInt("wavesSent"), waves.size());
        totalPlanned = tag.getInt("totalPlanned");
        lastWaveSize = tag.getInt("lastWaveSize");
        beaten = tag.getInt("beaten");
        deaths = tag.getInt("deaths");
        escaped = tag.getInt("escaped");
        leaderId = tag.hasUUID("leader") ? tag.getUUID("leader") : null;
        leaderDown = tag.getBoolean("leaderDown");
        warlordId = tag.hasUUID("warlord") ? tag.getUUID("warlord") : null;
        warlordDown = tag.getBoolean("warlordDown");
        pulledBack = tag.getBoolean("pulledBack");
        retreatBeaten = tag.getBoolean("retreatBeaten");
        campBuiltAt = tag.getLong("campBuiltAt");
        hornAt = tag.getLong("hornAt");
        lastWaveAt = tag.getLong("lastWaveAt");
        retreatSince = tag.getLong("retreatSince");
        lootCap = tag.getDouble("lootCap");
        stolenValue = tag.getDouble("stolenValue");
        stacksLost = tag.getInt("stacksLost");
        lootAlarmSent = tag.getBoolean("lootAlarmSent");
        scoutId = tag.hasUUID("scout") ? tag.getUUID("scout") : null;
        scoutPost = tag.contains("scoutPost") ? BlockPos.of(tag.getLong("scoutPost")) : null;
        scoutDown = tag.getBoolean("scoutDown");
        twists.clear();
        ListTag twistList = tag.getList("twists", Tag.TAG_STRING);
        for (int i = 0; i < twistList.size(); i++) {
            RaidTwist twist = RaidTwist.byName(twistList.getString(i));
            if (twist != null && !twists.contains(twist)) twists.add(twist);
        }
        twistsRevealed = tag.getBoolean("twistsRevealed");
        curfewSent = tag.getBoolean("curfewSent");
        totalSpawned = tag.getInt("totalSpawned");
        animalsKilled = tag.getInt("animalsKilled");
        cropsLost = tag.getInt("cropsLost");
        snatcherId = tag.hasUUID("snatcher") ? tag.getUUID("snatcher") : null;
        captiveId = tag.hasUUID("captive") ? tag.getUUID("captive") : null;
        captiveAtCamp = tag.getBoolean("captiveAtCamp");
        capturedAt = tag.getLong("capturedAt");
        taken = tag.getInt("taken");
        rescued = tag.getBoolean("rescued");
        captiveFreed = tag.getBoolean("captiveFreed");
        omenLevel = tag.getInt("omenLevel");
        omenSpoilsHeld = tag.getBoolean("omenSpoilsHeld");
        omenHornAt = tag.getLong("omenHornAt");
        waveClearedAt = tag.contains("waveClearedAt") ? tag.getLong("waveClearedAt") : -1;
        ListTag omenList = tag.getList("omenPlayers", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < omenList.size(); i++) omenPlayers.add(net.minecraft.nbt.NbtUtils.loadUUID(omenList.get(i)));
        fighters.clear();
        ListTag fighterList = tag.getList("fighters", Tag.TAG_INT_ARRAY);
        for (int i = 0; i < fighterList.size(); i++) fighters.add(net.minecraft.nbt.NbtUtils.loadUUID(fighterList.get(i)));
        alive.clear();
        ListTag raiders = tag.getList("alive", Tag.TAG_COMPOUND);
        for (int i = 0; i < raiders.size(); i++) {
            CompoundTag raider = raiders.getCompound(i);
            RaiderKind kind = RaiderKind.byName(raider.getString("kind"));
            if (raider.hasUUID("id") && kind != null) alive.put(raider.getUUID("id"), kind);
        }
        thieves.load(tag.getCompound("thieves"));
        // Announced before the Raiding Thief came, when looters were the hungry ones: nobody in this raid steals.
        if ((stage == Stage.WARNING || stage == Stage.CAMP) && thieves.none()) twists.remove(RaidTwist.HUNGRY);
        // A camp-stage raid without a camp (lost to an old save) goes back to its warning.
        if ((stage == Stage.CAMP || isActive()) && camp == null) stage = Stage.WARNING;
    }

    // =========================================================================

    private static Component raiders(int n) {
        return n == 1 ? Tr.c("chat.dynamicvillages.raid.raiders_one", "%s raider", n)
                : Tr.c("chat.dynamicvillages.raid.raiders", "%s raiders", n);
    }

    private static Component wavesText(int n) {
        return n == 1 ? Tr.c("chat.dynamicvillages.raid.waves_one", "%s wave", n)
                : Tr.c("chat.dynamicvillages.raid.waves", "%s waves", n);
    }

    private static Component raidersBeaten(int n) {
        return n == 1 ? Tr.c("chat.dynamicvillages.raid.over.raiders_beaten_one", "%s raider beaten", n)
                : Tr.c("chat.dynamicvillages.raid.over.raiders_beaten", "%s raiders beaten", n);
    }

    private static Component stacksStolen(int n) {
        return n == 1 ? Tr.c("chat.dynamicvillages.raid.over.stacks_stolen_one", "%s stack stolen", n)
                : Tr.c("chat.dynamicvillages.raid.over.stacks_stolen", "%s stacks stolen", n);
    }

    private static Component died(int deaths) {
        if (deaths == 0) return Tr.c("chat.dynamicvillages.raid.over.nobody_died", "nobody died");
        return deaths == 1 ? Tr.c("chat.dynamicvillages.raid.over.died_one", "%s villager died", deaths)
                : Tr.c("chat.dynamicvillages.raid.over.died", "%s villagers died", deaths);
    }

    /** The raid's grade in each player's language ({@link RaidResult#label} is the English). */
    private static Component resultName(RaidResult result) {
        return switch (result) {
            case FLAWLESS -> Tr.c("chat.dynamicvillages.raid.result.flawless", "Flawless");
            case VICTORY -> Tr.c("chat.dynamicvillages.raid.result.victory", "Victory");
            case COSTLY -> Tr.c("chat.dynamicvillages.raid.result.costly", "Costly win");
            case DEFEAT -> Tr.c("chat.dynamicvillages.raid.result.defeat", "Defeat");
        };
    }

    // =========================================================================
    // The village log (Mayor > Village Log)
    // =========================================================================

    private static Component omenBegan() {
        return Tr.c("log.dynamicvillages.raid.began.omen", "The Bad Omen raid began");
    }

    /** "Victory against the night horde" or "Lost to the night horde", with the result line's facts on hover. */
    private void logOver(ServerLevel level, RaidFaction foe, RaidResult result, Component facts) {
        Component who = foeName(foe);
        Component line = switch (result) {
            case FLAWLESS -> Tr.c("log.dynamicvillages.raid.over", "%1$s against the %2$s",
                    Tr.c("log.dynamicvillages.raid.result.flawless", "Flawless win"), who);
            case VICTORY -> Tr.c("log.dynamicvillages.raid.over", "%1$s against the %2$s",
                    Tr.c("log.dynamicvillages.raid.result.victory", "Victory"), who);
            case COSTLY -> Tr.c("log.dynamicvillages.raid.over", "%1$s against the %2$s",
                    Tr.c("log.dynamicvillages.raid.result.costly", "Costly win"), who);
            case DEFEAT -> Tr.c("log.dynamicvillages.raid.lost", "Lost to the %s", who);
        };
        VillageLog.record(village, level, result.isWin() ? VillageLog.Kind.RAID_WON : VillageLog.Kind.RAID_LOST,
                line, facts, village.getBellPos());
    }

    /** "The night horde left": a raid that attacked, then ended with no win or loss (sunrise, Peaceful, called off). */
    private void logLeft(ServerLevel level, RaidFaction foe, @Nullable Component why) {
        VillageLog.record(village, level, VillageLog.Kind.RAID_LEFT,
                foe == RaidFaction.CHALLENGE
                        ? Tr.c("log.dynamicvillages.raid.left.omen", "The Bad Omen raid ended")
                        : Tr.c("log.dynamicvillages.raid.left", "The %s left", foeName(foe)),
                why, village.getBellPos());
    }

    private static Component foeName(RaidFaction foe) {
        return switch (foe) {
            case WARBAND -> Tr.c("log.dynamicvillages.raid.foe.warband", "illager warband");
            case HORDE -> Tr.c("log.dynamicvillages.raid.foe.horde", "night horde");
            case RIDERS -> Tr.c("log.dynamicvillages.raid.foe.riders", "skeleton riders");
            case KIDNAPPERS -> Tr.c("log.dynamicvillages.raid.foe.kidnappers", "kidnappers");
            case CHALLENGE -> Tr.c("log.dynamicvillages.raid.foe.omen", "Bad Omen raid");
            case TOLLER -> Tr.c("log.dynamicvillages.raid.foe.toller", "Toller");
        };
    }

    /** The same sentence for each kind of raid, each written whole for its own subject. */
    private Component byFaction(Component warband, Component horde, Component riders, Component kidnappers,
                                Component raid) {
        return switch (faction) {
            case WARBAND -> warband;
            case HORDE -> horde;
            case RIDERS -> riders;
            case KIDNAPPERS -> kidnappers;
            case CHALLENGE, TOLLER -> raid;
        };
    }

    private String shortId() {
        return village.getVillageId().toString().substring(0, 8);
    }
}
