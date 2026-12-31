package com.alex.test.village.raid;

import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.testkit.TestKit;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.brain.CalledActivity;
import com.alex.test.village.brain.WorkActivity;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerAct;
import com.alex.test.village.raid.toller.TollerClip;
import com.alex.test.village.raid.toller.TollerMemory;
import com.alex.test.village.raid.toller.TollerMath;
import com.alex.test.village.raid.toller.TollerRules;
import com.alex.test.village.raid.toller.CurseRules;
import com.alex.test.village.raid.toller.HeldList;
import com.alex.test.village.raid.toller.RisenBand;
import com.alex.test.village.raid.toller.TollerTaken;
import com.alex.test.village.raid.toller.TollerLoot;
import com.alex.test.village.raid.toller.TollerThief;
import com.alex.test.village.social.ThoughtIcon;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One coming of the Toller, from his rising to his end (docs/features/raids/2026-12-28-toller-piece-2.plan.md, act one). Four
 * wrong notes: he is beaten. Half the way to the bell walked: he has won. The bar at the top and the chat lines are made here.
 * Saved in the village's own data (RaidManager), him with it: he is never saved as a creature of the land, so there is always one of him.
 * While he is here the land round him and his village stay awake, whether anybody is near or not. After the world was closed he
 * is back where he was once a player is in it. Server only.
 */
public final class TollerRaid {

    /** The bar's name; the client knows it by this and draws the bell with its cracks (client/TollerBar). */
    public static final String BAR_KEY = "entity.towntopia.toller";
    private static final int LOOK_FOR_PLAYERS = 20;
    /** How long the rain lasts that comes with him (ticks). */
    private static final int RAINS = 20 * 60 * 7;
    /** The first toll is explained by somebody this near to a player (blocks). */
    private static final double SHOUTED_FROM = 40;

    /** Village id -> the Toller marching on it. */
    private static final Map<UUID, Toller> NOW = new HashMap<>();

    /** Village id -> its raid as it was saved, until he is back in the world. */
    private static final Map<UUID, CompoundTag> WAITS = new HashMap<>();
    /** The land round him is awake: so many chunks each way, asked for so often, and for so long. */
    private static final int AWAKE = 3, AWAKE_EVERY = 20;
    private static final TicketType<ChunkPos> LAND = TicketType.create("towntopia_toller", Comparator.comparingLong(ChunkPos::toLong), 5 * AWAKE_EVERY);
    /** A player has been in the world for so long (ticks) before he goes on: not while they still look at a loading screen. */
    private static final int LOOKS_ROUND = 40;
    /** His land has not come in for so long: he is given up. */
    private static final int COMES_BACK_WITHIN = 20 * 60;
    /** Whom he had called is looked for so long after he is back. */
    private static final int REMEMBERS = 20 * 30;
    /** He goes when the Town Hall has been gone for so long (looks). */
    private static final int NO_HALL_MOST = 10;

    private final VillageManager village;
    private final double way, toWin;
    private final long begun;
    private final ServerBossEvent bar = new ServerBossEvent(Component.translatable(BAR_KEY), BossEvent.BossBarColor.GREEN, BossEvent.BossBarOverlay.NOTCHED_6);
    /** Who stands with him, or stood with him when he went on: they would go with him. */
    private final Map<UUID, String> taken = new LinkedHashMap<>();
    private final Set<UUID> curedNow = new HashSet<>();
    /** Cursed workers bring him goods: so many at once, so many things each, and all together at most this share of the storage. */
    private static final int BEARERS = 3, BEARS = 16;
    private static final double BEAR_SHARE = 0.10;
    private final Map<UUID, TollerLoot.Burden> burdens = new HashMap<>();
    private final Set<UUID> bearers = new HashSet<>();
    private double borne, bearMost = -1;
    /** Cursed ones that lay struck down as he won. */
    /** How many of those he took before have come up with him. */
    private int brought;
    /** Whom he had called when the world was closed, until they are here again themselves. */
    private final Map<UUID, CompoundTag> calledThen = new HashMap<>();
    private long backAt = Long.MIN_VALUE / 2;
    private double walked;
    /** How far this raid may go: 1: act one is all of it, 2 and more: his bell tears off at its end. */
    private final int stage;
    /** Act two: ticks since he set off with the bell on its chain, and how fast he goes (blocks a beat). */
    private int secondFor;
    /** Act three: ticks he has stood at the village's bell; and those since he went down on his knees. */
    private int cursedOnBar;
    private int thirdFor, kneltFor;
    /** Who was sent to the bell while he kneels, each only once. Not saved: a world loaded again asks them anew. */
    private final Set<UUID> sentToRing = new HashSet<>();
    private double secondStep = TollerRules.secondStep(0);
    private boolean over, lost;
    /** His servant, from the second step on. */
    @Nullable private final TollerThief thief;
    /** The dead who climb out with him; on the first step only a few, for the defenders of a village that has many. */
    private final RisenBand risen;
    private static final int RISEN_FROM_STAGE = 2;
    /** A perfect CLANG throws down those of them this near to him. */
    private static final double THROWN_DOWN = 7;
    /** Times in a row (each LOOK_FOR_PLAYERS ticks) his village had no Town Hall. A hall moved to another frame has none for a moment. */
    private int noHall;
    /** Somebody has rung a bell because of him: the village is indoors until he is gone. */
    private boolean bellRung, tolledBefore;

    /** Villagers who died while he was here. */
    private int died;

    static void villagerDied(VillageManager village) {
        Toller toller = tollerOf(village);
        if (toller != null) toller.raid().died++;
    }

    /** Villagers the bell has taken while he was here; cured in the middle of it counts too. */
    private int cursed;


    /** Whose village he marches on. */
    public VillageManager village() {
        return village;
    }

    private TollerRaid(ServerLevel level, VillageManager village, double way, int stage) {
        this.village = village;
        this.stage = stage;
        this.way = way;
        this.toWin = TollerRules.toWin(way);
        this.begun = level.getGameTime();
        this.thief = stage >= TollerThief.FROM_STAGE ? new TollerThief(level, village) : null;
        int marching = Math.min(CurseRules.MARCH_MOST, village.raids().tollerHeld().next().size());
        this.risen = new RisenBand(level, village, stage < RISEN_FROM_STAGE ? RisenBand.countOnFirstVisit(village) : RisenBand.count(village, village.raids().tollerVisits().isByOmen(), marching));
        bar.setProgress(0);
    }

    /** The raid as it was saved. */
    private TollerRaid(ServerLevel level, VillageManager village, CompoundTag was) {
        this.village = village;
        this.stage = Math.max(1, was.getInt("stage"));
        this.secondFor = was.getInt("secondFor");
        this.thirdFor = was.getInt("thirdFor");
        this.kneltFor = was.getInt("kneltFor");
        this.died = was.getInt("died");

        if (was.contains("secondStep")) this.secondStep = was.getDouble("secondStep");
        this.way = was.getDouble("way");
        this.toWin = TollerRules.toWin(way);
        this.begun = level.getGameTime() - was.getLong("age");
        this.backAt = level.getGameTime();
        this.thief = TollerThief.load(level, village, was.getCompound("thief"));
        this.risen = RisenBand.load(level, village, was.getCompound("risen"));
        walked = was.getDouble("walked");
        bellRung = was.getBoolean("bellRung");
        tolledBefore = was.getBoolean("tolledBefore");
        borne = was.getDouble("borne");
        brought = was.getInt("brought");
        if (was.contains("bearMost")) bearMost = was.getDouble("bearMost");
        for (Tag one : was.getList("curedNow", Tag.TAG_INT_ARRAY)) curedNow.add(net.minecraft.nbt.NbtUtils.loadUUID(one));
        for (Tag one : was.getList("taken", Tag.TAG_COMPOUND)) taken.put(((CompoundTag) one).getUUID("id"), ((CompoundTag) one).getString("name"));
        this.cursed = was.contains("cursed") ? was.getInt("cursed") : taken.size();
        for (Tag one : was.getList("called", Tag.TAG_COMPOUND)) calledThen.put(((CompoundTag) one).getUUID("npc"), (CompoundTag) one);
    }

    /** He rises far enough out of the village and sets off; null: there is no way for him to its bell. */
    @Nullable
    public static Toller begin(ServerLevel level, VillageManager village) {
        return begin(level, village, 1);
    }

    /** The same for one of a village's later raids ({@link #stage}). */
    @Nullable
    public static Toller begin(ServerLevel level, VillageManager village, int stage) {
        if (isOn(village)) return null;
        Toller toller = DynamicVillages.TOLLER.get().create(level);
        if (toller == null) return null;
        TollerWalk walk = new TollerWalk(toller, village);
        TollerWalk.Start start = walk.start(level, village.raids().tollerVisits().side(level));
        BlockPos to = walk.goal(level);
        if (start == null || to == null) return null;
        BlockPos at = start.at();
        float yaw = TollerWalk.facing(at, to);
        toller.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, yaw, 0);
        toller.setYHeadRot(yaw);
        toller.setYBodyRot(yaw);
        return begin(level, village, toller, start.way(), to, stage) ? toller : null;
    }

    /** That player's ears ring by a blow of his ({@link com.alex.test.village.raid.toller.RingingEars}). */
    public static boolean makesRing(net.minecraft.world.entity.player.Player player) {
        for (Toller toller : NOW.values()) if (toller.makesRing(player)) return true;
        return false;
    }

    /** His arrival is filmed for that player just now, however far off. */
    public static boolean isSeenArrivingBy(net.minecraft.world.entity.player.Player player) {
        for (Toller toller : NOW.values()) if (toller.level() == player.level() && toller.isSeenArrivingBy(player)) return true;
        return false;
    }

    /** The same with one who stands where he is to rise already. */
    public static boolean beginHere(ServerLevel level, VillageManager village, Toller toller, int stage) {
        TollerWalk walk = new TollerWalk(toller, village);
        BlockPos to = walk.goal(level);
        if (to == null) return false;
        double way = walk.length(level, toller.blockPosition());
        return begin(level, village, toller, way > 0 ? way : 1.2 * Math.sqrt(toller.blockPosition().distSqr(to)), to, stage);
    }

    private static boolean begin(ServerLevel level, VillageManager village, Toller toller, double way, BlockPos to, int stage) {
        if (isOn(village)) return false;
        TollerRaid raid = new TollerRaid(level, village, way, stage);
        TollerMemory memory = village.raids().tollerVisits().memory();
        TollerMemory.Line says = memory.line(village.raids().tollerHeld().next().size());
        var random = level.random;
        memory.calledOff();
        TollerClip opens = memory.opens(stage, random.nextDouble());
        toller.remembers(memory.rises(Math.toDegrees(Math.atan2(toller.getX() - to.getX(), toller.getZ() - to.getZ())), random.nextDouble()), memory.torn(), opens);
        toller.play(village, raid);
        toller.isSeenBy(RaidMessages.playersNear(village, level));
        if (!level.addFreshEntity(toller)) {
            toller.filmIsOver(level);
            return false;
        }
        rains(level, memory.brings(stage, random.nextDouble()));
        NOW.put(village.getVillageId(), toller);
        village.raids().tollerTakes = 0;
        raid.watch(level);
        RaidMessages.important(village, level, RaidMessages.MARK_ATTACK, ChatFormatting.RED,
                Tr.c("chat.dynamicvillages.toller.comes", "The Toller has risen %s. Strike his bell while it hangs open!",
                        RaidMessages.toward(RaidMessages.compass(to, toller.blockPosition()))), null);
        raid.speaks(level, says, memory.hand());
        DynamicVillages.LOGGER.info("[Toller] rises at {}: {} blocks to the bell, wins after {}, {} a step", toller.blockPosition().toShortString(),
                number(way), number(raid.toWin), String.format(Locale.ROOT, "%.2f", raid.step()));
        return true;
    }

    /** Rain comes up with him, for as long as he may be here. Never a thunderstorm: its lightning would do the village harm. */
    private static void rains(ServerLevel level, boolean comes) {
        if (!comes || level.dimension() != net.minecraft.world.level.Level.OVERWORLD || level.isRaining() || !level.getGameRules().getBoolean(net.minecraft.world.level.GameRules.RULE_WEATHER_CYCLE)) return;
        // Rain only: neither a sky somebody has cleared for long is touched, nor the clock of the thunder.
        if (!(level.getLevelData() instanceof net.minecraft.world.level.storage.ServerLevelData weather) || weather.getClearWeatherTime() > 0) return;
        weather.setRainTime(RAINS);
        weather.setRaining(true);
    }

    /** What he says to the village as he rises: one line, by how it ended last time. */
    private void speaks(ServerLevel level, TollerMemory.Line line, String hand) {
        Component words = switch (line) {
            case FIRST -> Tr.c("chat.dynamicvillages.toller.says.first", "Where a bell hangs, I am called.");
            case KNOWS_HAND -> Tr.c("chat.dynamicvillages.toller.says.hand", "%s. I know the hand that broke my bell.", hand);
            case BEATEN -> Tr.c("chat.dynamicvillages.toller.says.beaten", "You cracked my bell. Hear how it sings now.");
            case BEATEN_OFTEN -> Tr.c("chat.dynamicvillages.toller.says.often", "My robe is torn, my bell is cracked, and still I come.");
            case HAS_ONE -> Tr.c("chat.dynamicvillages.toller.says.has_one", "%s walks with me now. Who is next?", village.raids().tollerHeld().next().get(0).name());
            case WON -> Tr.c("chat.dynamicvillages.toller.says.won", "You let me in once. The door is still open.");
        };
        for (ServerPlayer player : RaidMessages.playersNear(village, level)) {
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.toller.says", "The Toller: %s", words).withStyle(ChatFormatting.DARK_GREEN, ChatFormatting.ITALIC));
        }
    }

    /** Whether it is the toll this village stopped most the last time: that one he feigns most. */
    public boolean isFeared(TollerClip kind) {
        return kind.kin() == village.raids().tollerVisits().memory().feared();
    }

    /** That toll of his was stopped, by a player (name) or by one of the village (null). */
    public void stopped(TollerClip kind, @Nullable String by) {
        village.raids().tollerVisits().memory().stopped(kind, by);
    }

    /** The Toller marching on {@code village}, until one side has won; else null. */
    @Nullable
    public static Toller tollerOf(VillageManager village) {
        if (NOW.isEmpty()) return null;
        Toller toller = NOW.get(village.getVillageId());
        return toller != null && toller.isAlive() && !toller.raid().over ? toller : null;
    }

    /** He is here and nobody has rung a bell for him yet. */
    static boolean needsBell(VillageManager village) {
        Toller toller = tollerOf(village);
        return toller != null && !toller.raid().bellRung;
    }

    static boolean holdsAlarm(VillageManager village) {
        Toller toller = tollerOf(village);
        // Also in the moment before he is back.
        CompoundTag was = toller == null ? WAITS.get(village.getVillageId()) : null;
        return toller != null ? toller.raid().bellRung : was != null && was.getBoolean("bellRung");
    }

    static void bellRung(VillageManager village) {
        Toller toller = tollerOf(village);
        if (toller != null) toller.raid().bellRung = true;
    }

    static void clearAll() {
        NOW.clear();
        TollerVisits.COMING.clear();
        WAITS.clear();
        com.alex.test.village.raid.toller.TollerTaken.clearAll();
    }

    /** His raid on {@code village} is not decided yet, he himself in the world or not. */
    public static boolean isOn(VillageManager village) {
        return tollerOf(village) != null || WAITS.containsKey(village.getVillageId());
    }

    /** He is in the world, not only waiting to come back. */
    public static boolean isFought(VillageManager village) {
        return NOW.containsKey(village.getVillageId());
    }

    /** He is in the world: his village goes on, with nobody on the server too. */
    public static boolean goesOnAlone(VillageManager village) {
        return NOW.containsKey(village.getVillageId()) || TollerVisits.COMING.containsKey(village.getVillageId());
    }

    public static boolean goesOnAlone(ServerLevel level) {
        for (Toller toller : NOW.values()) if (toller.level() == level) return true;
        return TollerVisits.COMING.containsValue(level.dimension());
    }

    // -------------------------------------------------------------------------
    // Saved with the village
    // -------------------------------------------------------------------------

    /** This village's raid as it stands; null: none, or it is decided. */
    @Nullable
    static CompoundTag save(VillageManager village) {
        Toller toller = NOW.get(village.getVillageId());
        if (toller != null) return toller.raid().over ? null : toller.raid().save(toller);
        return WAITS.get(village.getVillageId());
    }

    static void load(VillageManager village, CompoundTag was) {
        if (!was.isEmpty() && !NOW.containsKey(village.getVillageId())) WAITS.put(village.getVillageId(), was);
    }

    private CompoundTag save(Toller toller) {
        CompoundTag tag = new CompoundTag();
        long now = toller.level().getGameTime();
        tag.putDouble("way", way);
        tag.putLong("age", now - begun);
        tag.putDouble("walked", walked);
        tag.putInt("stage", stage);
        tag.putInt("secondFor", secondFor);
        tag.putInt("thirdFor", thirdFor);
        tag.putInt("kneltFor", kneltFor);
        tag.putInt("died", died);
        tag.putInt("cursed", cursed);
        tag.putDouble("secondStep", secondStep);
        tag.putBoolean("bellRung", bellRung);
        tag.putBoolean("tolledBefore", tolledBefore);
        tag.putDouble("borne", borne);
        tag.putInt("brought", brought);
        tag.putDouble("bearMost", bearMost);
        ListTag cured = new ListTag();
        for (UUID one : curedNow) cured.add(net.minecraft.nbt.NbtUtils.createUUID(one));
        tag.put("curedNow", cured);
        ListTag with = new ListTag(), called = new ListTag();
        taken.forEach((id, name) -> {
            CompoundTag one = new CompoundTag();
            one.putUUID("id", id);
            one.putString("name", name);
            with.add(one);
        });
        Map<UUID, CompoundTag> all = new HashMap<>(calledThen);
        for (var model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            CalledActivity one = npc == null || model.brain() == null ? null : model.brain().called();
            if (one != null && one.isCalledBy(toller)) all.put(npc.getUUID(), one.save(now));
        }
        all.forEach((id, one) -> {
            one.putUUID("npc", id);
            called.add(one);
        });
        tag.put("taken", with);
        tag.put("called", called);
        tag.put("toller", toller.saveForRaid());
        if (thief != null) tag.put("thief", thief.save());
        tag.put("risen", risen.save());
        return tag;
    }

    /** What that one was at, whom he had called when the world was closed; null: nothing. */
    @Nullable
    public static CompoundTag calledBefore(VillageManager village, UUID npc) {
        village.raids().ensureLoaded();
        CompoundTag was = WAITS.get(village.getVillageId());
        if (was != null) {
            for (Tag one : was.getList("called", Tag.TAG_COMPOUND)) if (((CompoundTag) one).getUUID("npc").equals(npc)) return (CompoundTag) one;
            return null;
        }
        Toller toller = NOW.get(village.getVillageId());
        return toller == null ? null : toller.raid().calledThen.remove(npc);
    }

    /** He belongs to a raid that was saved and will be back in a moment: whom he had called wait for him. */
    public static boolean isComingBack(VillageManager village, UUID toller) {
        CompoundTag was = WAITS.get(village.getVillageId());
        return was != null && was.getCompound("toller").hasUUID("id") && was.getCompound("toller").getUUID("id").equals(toller);
    }

    /** Every tick of his village. */
    static void tick(ServerLevel level, VillageManager village) {
        UUID id = village.getVillageId();
        // The world was closed or broke down between his win and the ground closing over him: they go now, as their bodies are loaded.
        int takes = village.raids().tollerTakes;
        if (takes > 0 && !NOW.containsKey(id) && level.getGameTime() % 20 == 0) {
            takesPeople(level, village, takes == 2, village.raids().tollerStays);
            if (!village.hasMissingPuppets()) {
                village.raids().tollerHeld().won();
                village.raids().tollerTakes = 0;
                village.markPersistentDataDirty();
            }
        }
        givesBack(level, village);
        if (NOW.isEmpty() && WAITS.isEmpty()) return;
        if (NOW.containsKey(id)) {
            if (level.getGameTime() % LOOK_FOR_PLAYERS == 0) {
                village.markPersistentDataDirty();
                // Asked for from here too: he himself cannot, once the land under him sleeps.
                level.resetEmptyTime();
                keepAwake(level, NOW.get(id).chunkPosition());
            }
            return;
        }
        CompoundTag was = WAITS.get(id);
        if (was == null) return;
        if (!TestKit.headless() && level.getServer().getPlayerList().getPlayers().stream().noneMatch(player -> player.tickCount >= LOOKS_ROUND)) return;
        CompoundTag his = was.getCompound("toller");
        BlockPos at = BlockPos.containing(his.getDouble("x"), his.getDouble("y"), his.getDouble("z"));
        ChunkPos chunk = new ChunkPos(at);
        int waited = was.getInt("waited");
        was.putInt("waited", waited + 1);
        if (waited % AWAKE_EVERY == 0) keepAwake(level, chunk);
        if (waited < COMES_BACK_WITHIN && !(level.isPositionEntityTicking(at) && level.areEntitiesLoaded(chunk.toLong()) && waited >= was.getInt("notBefore"))) return;
        Toller toller = waited < COMES_BACK_WITHIN && his.hasUUID("id") ? DynamicVillages.TOLLER.get().create(level) : null;
        if (toller == null) {
            TollerThief lost = TollerThief.load(level, village, was.getCompound("thief"));
            if (lost != null) lost.calledOff();
            WAITS.remove(id);
            village.raids().tollerTakes = 1;
            givesUpCarried(village, at);
            village.markPersistentDataDirty();
            DynamicVillages.LOGGER.warn("[Toller] could not come back to {}: his raid is called off", at.toShortString());
            return;
        }
        TollerRaid raid = new TollerRaid(level, village, was);
        toller.goOn(village, raid, his);
        // The one from before may still be on its way out of the world: tried again now and then until the time is up.
        if (!level.addFreshEntity(toller)) {
            was.putInt("notBefore", waited + 20);
            return;
        }
        WAITS.remove(id);
        village.markPersistentDataDirty();
        NOW.put(id, toller);
        raid.watch(level);
        DynamicVillages.LOGGER.info("[Toller] goes on at {}: {}", at.toShortString(), raid.tell(level));
    }

    /** Creatures move there too, unlike under the village's own holds (farawake). */
    public static void keepAwake(ServerLevel level, ChunkPos at) {
        level.getChunkSource().addRegionTicket(LAND, at, AWAKE + 2, at);
    }

    /** Ticks since he rose. */
    public long age(ServerLevel level) {
        return level.getGameTime() - begun;
    }

    /** His bell swings. The first time this village ever hears it, somebody tells the players what to do about it. */
    public void tolled(ServerLevel level) {
        wakesDefenders(level);
        if (village.raids().hasHeardToller()) return;
        NpcEntity best = null;
        double near = SHOUTED_FROM * SHOUTED_FROM;
        for (var model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.level() != level || npc.isSleeping() || npc.called() != NpcEntity.NOT_CALLED || npc.knockedDown() != null) continue;
            var player = level.getNearestPlayer(npc, SHOUTED_FROM);
            if (player == null || player.distanceToSqr(npc) >= near) continue;
            near = player.distanceToSqr(npc);
            best = npc;
        }
        // Nobody near a player to shout: at the next toll.
        if (best == null) return;
        village.raids().hearsToller();
        best.showBubble(ThoughtIcon.EMOTE_WARNING, true, 60);
        level.playSound(null, best.getX(), best.getY(), best.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 2.0F, 1.25F);
        RaidMessages.important(village, level, RaidMessages.MARK_WARNING, ChatFormatting.GOLD,
                Tr.c("chat.dynamicvillages.toller.hit_the_bell", "%s shouts: Hit the bell!", best.getName()), null);
    }

    /** His bell has called them: somebody of the same house, near a player, shouts the name. One shout a toll. */
    public void cries(ServerLevel level, java.util.List<NpcEntity> called) {
        for (NpcEntity gone : called) {
            var house = village.getAssignedBedBuilding(gone.getNpcId());
            if (house == null) continue;
            NpcEntity best = null;
            double near = SHOUTED_FROM * SHOUTED_FROM;
            for (var model : village.getVillagers()) {
                NpcEntity npc = model.puppet();
                if (npc == null || npc == gone || !npc.isAlive() || npc.level() != level || npc.isSleeping() || npc.called() != NpcEntity.NOT_CALLED || npc.isCursed()
                        || npc.knockedDown() != null || npc.isHushed()) continue;
                var theirs = village.getAssignedBedBuilding(npc.getNpcId());
                if (theirs == null || !theirs.getItemFrameId().equals(house.getItemFrameId())) continue;
                var player = level.getNearestPlayer(npc, SHOUTED_FROM);
                if (player == null || player.distanceToSqr(npc) >= near) continue;
                near = player.distanceToSqr(npc);
                best = npc;
            }
            if (best == null) continue;
            best.showBubble(ThoughtIcon.EMOTE_WARNING, true, 60);
            best.getLookControl().setLookAt(gone, 30, 30);
            level.playSound(null, best.getX(), best.getY(), best.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 2.0F, best.isBaby() ? 1.6F : 1.1F);
            RaidMessages.important(village, level, RaidMessages.MARK_WARNING, ChatFormatting.GOLD,
                    Tr.c("chat.dynamicvillages.toller.family_shouts", "%1$s shouts: %2$s! Come back!", best.getName(), gone.getName()), null);
            return;
        }
    }

    /** One of the last three tolls has rung: the villager nearest a player calls out how many are left. */
    public void despairs(ServerLevel level, int left) {
        List<NpcEntity> near = left <= 0 || over ? List.of() : whoDespairs(level, 1);
        if (near.isEmpty()) return;
        NpcEntity best = near.get(0);
        best.showBubble(ThoughtIcon.EMOTE_WARNING, true, 60);
        level.playSound(null, best.getX(), best.getY(), best.getZ(), SoundEvents.VILLAGER_NO, SoundSource.NEUTRAL, 2.0F, 1.3F);
        RaidMessages.important(village, level, RaidMessages.MARK_WARNING, ChatFormatting.RED, left == 1
                ? Tr.c("chat.dynamicvillages.toller.last_toll", "%s shouts: One more toll and we are lost!", best.getName())
                : Tr.c("chat.dynamicvillages.toller.tolls_left", "%1$s shouts: %2$s more tolls and we are lost!", best.getName(), left), null);
    }

    /** And they bang on whatever they have, to drown his bell. */
    private void bangsPots(ServerLevel level) {
        for (NpcEntity npc : whoDespairs(level, POTS)) {
            var random = npc.getRandom();
            if (random.nextInt(4) == 0) continue;
            npc.swing(net.minecraft.world.InteractionHand.MAIN_HAND);
            level.playSound(null, npc.getX(), npc.getY() + 1, npc.getZ(), random.nextBoolean() ? SoundEvents.COPPER_HIT : SoundEvents.LANTERN_HIT, SoundSource.NEUTRAL, 1.6F, 0.7F + 0.5F * random.nextFloat());
        }
    }

    private static final int POTS = 5;

    /** Villagers who hide and watch, nearest to a player first: no defender, nobody called, cursed, struck down or asleep. */
    private List<NpcEntity> whoDespairs(ServerLevel level, int most) {
        List<NpcEntity> all = new java.util.ArrayList<>();
        java.util.Map<NpcEntity, Double> far = new java.util.IdentityHashMap<>();
        for (var model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.level() != level || npc.getProfession().isDefender() || npc.isSleeping() || npc.called() != NpcEntity.NOT_CALLED
                    || npc.isCursed() || npc.knockedDown() != null || npc.isHushed() || npc.isOnTrip()) continue;
            var player = level.getNearestPlayer(npc, SHOUTED_FROM);
            if (player == null) continue;
            all.add(npc);
            far.put(npc, player.distanceToSqr(npc));
        }
        all.sort(Comparator.comparingDouble(far::get));
        return all.size() > most ? all.subList(0, most) : all;
    }

    /** With no defender on duty to run to the village's bell, his own is the alarm; from the second toll on in any case. Nobody sleeps through that. */
    private void wakesDefenders(ServerLevel level) {
        if (bellRung) return;
        boolean first = !tolledBefore, any = false;
        tolledBefore = true;
        for (var model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || npc.level() != level || !npc.getProfession().isDefender()) continue;
            if (first && npc.knockedDown() == null && model.brain() != null && model.brain().currentActivity() instanceof WorkActivity) return;
            any = true;
        }
        if (any || !first) GuardAlertSystem.soundAlarm(village, level);
    }

    /** Blocks he walks in a beat. */
    public double step() {
        return TollerRules.step(toWin);
    }

    /** The same for the act he is in, in blocks a second: each has a beat of its own. */
    public double pace(TollerAct act) {
        return (act.isChained() ? secondStep : step()) * 20.0 / act.beat();
    }

    /** He sets off with the bell on its chain, so many blocks from the village's bell. */
    public void secondWay(double left) {
        secondStep = TollerRules.secondStep(left);
    }

    /** The village's first raid by him is 1. */
    public int whichRaid() {
        return stage;
    }

    /** Act one is not the end of it. */
    public boolean goesFurther() {
        return stage >= 2;
    }

    /** That act is his: half the way walked, or the time of the second or third one up. */
    public boolean isDue(TollerAct act) {
        if (act == TollerAct.THREE) return thirdFor >= com.alex.test.village.raid.toller.ThirdRules.LASTS;
        return act == TollerAct.TWO ? secondFor >= TollerRules.SECOND_LASTS : isHalfway();
    }

    public void tick(ServerLevel level, Toller toller) {
        // Taken out of the world in this very tick: the bar is down and must not come up again.
        if (NOW.get(village.getVillageId()) != toller) return;
        if (thief != null) {
            thief.tick(toller);
            if (thief.goodsMoved() && toller.level() instanceof ServerLevel land) village.raids().tollerLoot().writeSoon(village, land);
        }
        if (!over) risen.tick(toller);
        if (toller.act() == TollerAct.THREE) {
            bar.setOverlay(BossEvent.BossBarOverlay.NOTCHED_20);
            bar.setProgress(TollerRules.barOfTolls(toller.tolls(), toller.clip().isKnelt() ? 0 : toller.getHealth() / toller.getMaxHealth()));
        } else if (goesFurther()) {
            bar.setOverlay(toller.act() == TollerAct.TWO ? BossEvent.BossBarOverlay.NOTCHED_12 : BossEvent.BossBarOverlay.NOTCHED_10);
            bar.setProgress(TollerRules.barOf(toller.notes(), toller.getHealth() / toller.getMaxHealth()));
        } else bar.setProgress((float) toller.cracks() / TollerMath.CLANGS);
        if (!over && toller.act() == TollerAct.TWO && !toller.clip().isTear()) secondFor++;
        if (!over && toller.act() == TollerAct.THREE && !toller.clip().isInGround()) {
            if (toller.clip().isKnelt()) {
                kneltFor++;
                if (kneltFor >= com.alex.test.village.raid.toller.ThirdRules.HELP_AFTER && kneltFor % 20 == 0 && toller.clip() == com.alex.test.village.raid.toller.TollerClip.THIRD_KNELT) helpRings(level, toller);
            }
            else thirdFor++;
        }
        if (!over && toller.act() == TollerAct.THREE && !toller.clip().isKnelt() && !toller.clip().isInGround()
                && com.alex.test.village.raid.toller.ThirdRules.isLate(toller.tolls()) && level.getGameTime() % (2 * TollerAct.THREE.beat()) == 0) bangsPots(level);
        // Without a player Minecraft lets every creature stand still after a while.
        level.resetEmptyTime();
        if (toller.tickCount % AWAKE_EVERY == 1) keepAwake(level, toller.chunkPosition());
        if (!calledThen.isEmpty()) callsAgain(level);
        if (level.getGameTime() % LOOK_FOR_PLAYERS != 0) return;
        watch(level);
        int cursed = 0;
        for (var model : village.getVillagers()) if (model.puppet() != null && model.puppet().isAlive() && model.puppet().isCursed()) cursed++;
        if (cursed != cursedOnBar) {
            cursedOnBar = cursed;
            bar.setName(Component.translatable(BAR_KEY, cursed));
        }
        if (!over && !toller.clip().isInGround() && !toller.clip().isKnelt()) bringsPeople(level, toller);
        // Nobody on duty remembers the bell in a world loaded again, and the last bodies come in late.
        if (bellRung && !over && level.getGameTime() - backAt <= 200) GuardAlertSystem.soundAlarm(village, level);
        if (over) return;
        // As the raids before him: called off, and no win for nothing. What he holds comes home (TollerVisits).
        if (level.getDifficulty() == net.minecraft.world.Difficulty.PEACEFUL || !com.alex.test.Config.raidsEnabled()) {
            ends(level, "Peaceful, or raids are off", Tr.c("chat.dynamicvillages.toller.called_off", "The bell falls silent, and the Toller sinks into the ground. This raid is off."));
            toller.leave();
            return;
        }
        VillageManagerRegistry villages = VillageManagerRegistry.get(level.getServer());
        noHall = villages.isVillageInactive(village.getVillageId()) ? noHall + 1 : 0;
        // The village was deleted, or has no Town Hall any more.
        if (villages.get(village.getVillageId()) != village) toller.giveUp(level);
        else if (noHall >= NO_HALL_MOST) {
            ends(level, "no Town Hall", Tr.c("chat.dynamicvillages.toller.no_hall", "Without a Town Hall there is nothing here for the Toller. He is gone."));
            toller.leave();
        }
    }

    /** A world loaded again: whoever he had called and who does not know it any more (called in the very tick it was saved) is his again. */
    private void callsAgain(ServerLevel level) {
        for (var model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || model.brain() == null || model.isBrainSuspended()) continue;
            CompoundTag was = calledThen.remove(npc.getUUID());
            if (was != null && model.brain().called() == null && !over) CalledActivity.callAgain(model.brain(), was);
        }
        if (level.getGameTime() - backAt > REMEMBERS) calledThen.clear();
    }

    private void watch(ServerLevel level) {
        List<ServerPlayer> now = RaidMessages.audience(village, level);
        Set<ServerPlayer> gone = new HashSet<>(bar.getPlayers());
        now.forEach(gone::remove);
        gone.forEach(bar::removePlayer);
        now.forEach(bar::addPlayer);
    }

    /** He has got on by so many blocks. */
    public void walked(double blocks) {
        walked += blocks;
    }

    public boolean isHalfway() {
        return walked >= toWin;
    }

    /** He is beaten, has won or gave it up: nothing can change that any more. */
    public boolean isOver() {
        return over;
    }

    /** That one has reached him and stands bowed. */
    public void reached(NpcEntity npc) {
        if (over) return;
        if (taken.put(npc.getUUID(), npc.getName().getString()) == null) cursed++;
        if (npc.level() instanceof ServerLevel level) RaidMessages.important(village, level, RaidMessages.MARK_DEATH, ChatFormatting.RED,
                Tr.c("chat.dynamicvillages.toller.has_taken", "The bell has taken %s.", npc.getName()), null);
    }

    /** Whom the bell may have: a grown villager of this village that is not cursed already and not safe from an earlier cure. */
    public static boolean mayBeCursed(VillageManager village, NpcEntity npc) {
        return tollerOf(village) != null && !(npc instanceof com.alex.test.entity.mayor.MayorEntity) && CurseRules.mayBeCursed(npc.getProfession() == com.alex.test.village.villagers.core.Profession.CHILD,
                village.getModel(npc.getNpcId()) != null, npc.isCursed(), npc.curse().safeRaids());
    }

    /** Struck down by him and helped by nobody: the bell has that one too, while he is here. */
    public static void leftLying(VillageManager village, NpcEntity npc) {
        Toller toller = tollerOf(village);
        if (toller == null || toller.level() != npc.level() || !mayBeCursed(village, npc) || !npc.curse().curse()) return;
        npc.showCurse();
        toller.raid().reached(npc);
    }

    /** That one was woken. */
    public void freed(NpcEntity npc) {
        if (!over) taken.remove(npc.getUUID());
    }

    /** At no health he is down on his knees: the dead fall, and one true note of the village's bell ends him. Not decided yet, so it is saved. */
    public void kneels(ServerLevel level) {
        if (over) return;
        kneltFor = 0;
        sentToRing.clear();
        risen.collapse();
        RaidMessages.important(village, level, RaidMessages.MARK_WARNING, ChatFormatting.GOLD,
                TollerWalk.bellOf(level, village) == null
                        ? Tr.c("chat.dynamicvillages.toller.kneels.mayor", "The Toller is on his knees. Right-click the Mayor to ring the bell and break his!")
                        : Tr.c("chat.dynamicvillages.toller.kneels", "The Toller is on his knees. Ring the village bell and break his!"), null);
        DynamicVillages.LOGGER.info("[Toller] kneels after {} s of act three", thirdFor / 20);
    }

    /** No player has rung: a villager runs there and does it, without a bell the Mayor. Can nobody, his bell bursts by itself. */
    private void helpRings(ServerLevel level, Toller toller) {
        BlockPos bell = TollerWalk.bellOf(level, village);
        if (bell == null) {
            com.alex.test.entity.mayor.MayorEntity mayor = com.alex.test.ui.HouseRoomMenu.mayorOf(level, village);
            // On the way to the door still: asked again in a second.
            if (mayor != null && (mayor.ringsHandBell(level, null) || mayor.hasBellDuty())) return;
            DynamicVillages.LOGGER.info("[Toller] no bell and no Mayor: his bursts by itself");
            toller.hearsBell();
            return;
        }
        if (!level.isLoaded(bell) || com.alex.test.village.brain.RingOutActivity.isSomebodyGoing(village)) return;
        NpcEntity goes = com.alex.test.village.brain.RingOutActivity.send(level, village, bell, sentToRing);
        if (goes == null) return;
        sentToRing.add(goes.getUUID());
        DynamicVillages.LOGGER.info("[Toller] {} runs to ring the village bell", goes.getName().getString());
    }

    /** He is here and the village has no bell: the Mayor has to be it. */
    public static boolean needsHandBell(ServerLevel level, VillageManager village) {
        Toller toller = tollerOf(village);
        return toller != null && toller.raid() != null && !toller.raid().isOver() && TollerWalk.bellOf(level, village) == null;
    }

    public static void tellsOfHandBell(ServerLevel level, VillageManager village) {
        RaidMessages.important(village, level, RaidMessages.MARK_WARNING, ChatFormatting.GOLD,
                Tr.c("chat.dynamicvillages.toller.mayor_bell", "The village has no bell. The Mayor waits at the Town Hall door with one. Right-click the Mayor to ring it."), null);
    }

    /** Nobody has rung for so long that his bell bursts by itself. */
    public boolean hasKneltLong() {
        return kneltFor >= com.alex.test.village.raid.toller.ThirdRules.BURSTS_AFTER;
    }

    /** The fourth wrong note, or the end of act three. */
    public void beaten(ServerLevel level) {
        if (over) return;
        over = true;
        village.raids().tollerRaidDecided();
        village.raids().tollerDecided(level, true, stage, cursed, died, goesFurther());
        // Whoever walked with him is the village's again, dazed until somebody cures it.
        village.raids().tollerHeld().won();
        usesUpSafety(level);
        if (thief != null) thief.beaten();
        risen.collapse();
        Toller toller = NOW.get(village.getVillageId());
        if (!village.raids().tollerLoot().isEmpty() && toller != null) village.raids().tollerGives(toller.blockPosition());
        RaidMessages.result(village, level, RaidMessages.MARK_WIN, ChatFormatting.GREEN,
                goesFurther() ? Tr.c("chat.dynamicvillages.toller.bell_broken", "The Toller is beaten. His bell is broken and the ground takes him back.")
                : Tr.c("chat.dynamicvillages.toller.beaten", "The Toller is beaten. His bell is cracked and the ground takes him back."));
        village.raids().tollerLoot().carriedSettled();
        log(level, "beaten");
    }

    /** Half the way is his. */
    public void won(ServerLevel level) {
        if (over) return;
        over = true;
        lost = true;
        village.raids().tollerTakes = 2;
        village.raids().tollerStays.clear();
        village.raids().tollerDecided(level, false, stage, cursed, died, false);
        // Also who was cursed in an earlier raid and never cured: they go with him too.
        for (var model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || !npc.isCursed()) continue;
            if (npc.knockedDown() == null) taken.putIfAbsent(npc.getUUID(), npc.getName().getString());
            else {
                // Lies struck down: the ground does not get it, and nobody says it did.
                taken.remove(npc.getUUID());
                village.raids().tollerStays.add(npc.getUUID());
            }
        }
        risen.leave();
        // What was still on its way back from an earlier defeat of his stays his now.
        village.raids().tollerGives(null);
        takesGoods(level);
        RaidMessages.result(village, level, RaidMessages.MARK_DEATH, ChatFormatting.RED, taken.isEmpty()
                ? Tr.c("chat.dynamicvillages.toller.won.nobody", "The Toller has won, but nobody stood with him. He took no one.")
                : Tr.c("chat.dynamicvillages.toller.won", "The Toller has won. He took %s: %s", taken.size(), String.join(", ", taken.values())));
        log(level, "won, took " + taken.size());
    }

    /** The ground has him. Lost: every cursed one goes with him. Else only those he had brought and nobody won back. */
    private static void takesPeople(ServerLevel level, VillageManager village, boolean lost, Set<UUID> stays) {
        for (var model : List.copyOf(village.getVillagers())) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || !npc.isCursed()) continue;
            HeldList.Held held = village.raids().tollerHeld().get(npc.getNpcId());
            if (!lost && (held == null || !held.marches())) continue;
            // Struck down at that moment: it stays behind, dazed, and he holds it no more.
            if ((stays.contains(npc.getUUID()) || !TollerTaken.take(village, level, npc)) && held != null) village.raids().tollerHeld().free(held.who);
        }
    }

    /** Those he took before walk with him again, ten at most. Their bodies come up beside him. */
    private void bringsPeople(ServerLevel level, Toller toller) {
        for (HeldList.Held held : village.raids().tollerHeld().next()) {
            // Ten a raid, not ten at a time: for one that is cured nobody else comes up.
            if (brought >= CurseRules.MARCH_MOST) return;
            BlockPos at = null;
            for (int look = 0; look < 12 && at == null; look++) {
                BlockPos cell = toller.blockPosition().offset(level.random.nextInt(9) - 4, 0, level.random.nextInt(9) - 4);
                for (int up = 1; up >= -1 && at == null; up--) if (RaidSpawner.standsFree(level, cell.above(up))) at = cell.above(up);
            }
            if (at != null && TollerTaken.bringUp(village, level, held.who, at, true) == TollerTaken.Coming.UP) brought++;
        }
    }

    private void usesUpSafety(ServerLevel level) {
        for (var model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc != null) npc.curse().raidOver(curedNow.contains(npc.getUUID()));
        }
    }

    // -------------------------------------------------------------------------
    // Goods the cursed bring him
    // -------------------------------------------------------------------------

    /** Whether that one may set off for the storage now; if so it counts as on its way until {@link #bearerDone}. */
    public boolean sendsForGoods(ServerLevel level, NpcEntity npc) {
        if (over || npc.getProfession().isDefender()) return false;
        // Whoever asks has no errand; and one that is dead or unloaded has none any more.
        bearerDone(npc);
        bearers.removeIf(id -> !(level.getEntity(id) instanceof NpcEntity one) || !one.isAlive());
        burdens.keySet().retainAll(bearers);
        if (bearers.size() >= BEARERS) return false;
        if (bearMost < 0) bearMost = BEAR_SHARE * TollerLoot.worthInStorage(village, level);
        return borne < bearMost && bearers.add(npc.getUUID());
    }

    /** It has its arms full; null: there was nothing. */
    @Nullable
    public ItemStack bears(ServerLevel level, NpcEntity npc, BlockPos chest) {
        TollerLoot.Burden burden = over ? null : village.raids().tollerLoot().carry(village, level, chest, BEARS, bearMost - borne);
        if (burden == null) return null;
        borne += burden.worth();
        burdens.put(npc.getUUID(), burden);
        village.raids().tollerLoot().writeSoon(village, level);
        DynamicVillages.LOGGER.info("[Toller] {} carries {} out of the storage for him", npc.getName().getString(), burden.stack());
        return burden.stack();
    }

    /** It has brought it to him, or found no way: another may go. */
    public void bearerDone(NpcEntity npc) {
        if (burdens.remove(npc.getUUID()) != null) DynamicVillages.LOGGER.info("[Toller] {} is done carrying", npc.getName().getString());
        bearers.remove(npc.getUUID());
    }

    /** Struck down or cured on its way: what it carried lies on the ground and is the village's again. */
    public static void dropsBurden(VillageManager village, NpcEntity npc) {
        Toller toller = tollerOf(village);
        if (toller == null || !(npc.level() instanceof ServerLevel level)) return;
        TollerRaid raid = toller.raid();
        TollerLoot.Burden burden = raid.burdens.get(npc.getUUID());
        raid.bearerDone(npc);
        if (burden == null) return;
        npc.clearDisplayItem();
        ItemStack stack = village.raids().tollerLoot().letsFall(level, burden);
        if (stack.isEmpty()) return;
        raid.borne = Math.max(0, raid.borne - burden.worth());
        DynamicVillages.LOGGER.info("[Toller] {} lets {} fall", npc.getName().getString(), stack);
        ItemEntity item = npc.spawnAtLocation(stack);
        if (item == null) return;
        item.setUnlimitedLifetime();
        com.alex.test.village.villagers.archer.behavior.FieldPickup.mark(item, village.getVillageId());
    }

    /** That one is dead for good: he takes nobody who is no more. */
    public static void died(VillageManager village, NpcEntity npc) {
        Toller toller = tollerOf(village);
        if (toller != null && !toller.raid().over) toller.raid().taken.remove(npc.getUUID());
    }

    /** A perfect CLANG: the dead beside him go down with him. */
    public void clangsPerfectly(Toller toller) {
        risen.thrownDown(toller.position(), THROWN_DOWN);
    }

    /** That one was cured while he is here. */
    public void cured(NpcEntity npc) {
        dropsBurden(village, npc);
        freed(npc);
        curedNow.add(npc.getUUID());
    }

    /** A lost raid: his share of the storage, what the thief brought him counted in. The village's very first one costs less. */
    private void takesGoods(ServerLevel level) {
        TollerLoot loot = village.raids().tollerLoot();
        double had = borne + (thief == null ? 0 : thief.holds());
        TollerLoot.Taken goods = loot.take(village, level, TollerTaken.grownAtHome(village), taken.size(), village.raids().tollerRaids() == 0, had);
        if (thief != null) loot.add(thief.won(), level, village.getBellPos() == null ? BlockPos.ZERO : village.getBellPos());
        village.raids().tollerRaidDecided();
        usesUpSafety(level);
        loot.writeNow(village, level);
        DynamicVillages.LOGGER.info("[Toller] took {} things worth {} out of storage, the thief and the cursed had {}; {} chests out of sight", goods.things(), number(goods.worth()), number(had), goods.unseen());
    }

    /** He was beaten: what he held goes back, a part each second, also after the world was closed in between. */
    private static void givesBack(ServerLevel level, VillageManager village) {
        BlockPos at = village.raids().tollerGivesAt();
        // Once a second: a full storage, or one whose land is away, costs next to nothing that way.
        if (at == null || level.getGameTime() % 20 != 0 || isOn(village)) return;
        TollerLoot loot = village.raids().tollerLoot();
        // Nothing could be put anywhere last time: not every second.
        if (loot.isStuck() && level.getGameTime() % 200 != 0) return;
        TollerLoot.Given given = loot.giveBack(village, level, at.getCenter());
        if (given.stored() + given.dropped() > 0) loot.writeNow(village, level);
        if (given.done()) village.raids().tollerGives(null);
    }

    /** Nobody has won: what the cursed carried to him in this raid goes back, what he held before stays his. */
    private static void givesUpCarried(VillageManager village, BlockPos at) {
        // Something from a defeat is on its way back anyway, and this with it.
        if (village.raids().tollerGivesAt() != null || !village.raids().tollerLoot().onlyCarried()) return;
        village.raids().tollerGives(at);
    }

    /** No way to the bell at all. */
    public void givenUp(ServerLevel level) {
        ends(level, "gave up", Tr.c("chat.dynamicvillages.toller.gave_up", "The Toller found no way into the village and is gone."));
    }

    /** Neither side has won. */
    private void ends(ServerLevel level, String how, Component words) {
        if (over) return;
        over = true;
        if (thief != null) thief.calledOff();
        risen.collapse();
        village.raids().tollerCalledOff(level);
        village.raids().tollerTakes = 1;
        Toller toller = NOW.get(village.getVillageId());
        BlockPos at = toller != null ? toller.blockPosition() : village.getBellPos();
        if (at != null) givesUpCarried(village, at);
        RaidMessages.result(village, level, RaidMessages.MARK_WARNING, ChatFormatting.YELLOW, words);
        log(level, how);
    }

    /** He is gone from the world, whichever way. {@code withTheLand}: only because it was unloaded, he comes back. */
    public void close(Toller toller, boolean withTheLand) {
        if (NOW.get(village.getVillageId()) == toller) {
            if (!over && !withTheLand && toller.level() instanceof ServerLevel level) ends(level, "taken out of the world", Tr.c("chat.dynamicvillages.toller.gone", "The Toller is gone."));
            NOW.remove(village.getVillageId(), toller);
            // With the land or the whole world: the bodies may be going too, so it waits until they are back (see tick).
            if (over && !withTheLand && toller.level() instanceof ServerLevel level) {
                takesPeople(level, village, lost, lost ? village.raids().tollerStays : Set.of());
                // Those whose land is away stay behind.
                village.raids().tollerHeld().won();
                village.raids().tollerTakes = 0;
            } else if (!over) {
                WAITS.put(village.getVillageId(), save(toller));
                if (thief != null) thief.putAway();
                risen.putAway();
            }
            village.markPersistentDataDirty();
        }
        bar.removeAllPlayers();
    }

    private void log(ServerLevel level, String how) {
        DynamicVillages.LOGGER.info("[Toller] {} after {} s, {} of {} blocks walked", how, (level.getGameTime() - begun) / 20, number(walked), number(toWin));
    }

    /** For the test command. */
    public String tell(ServerLevel level) {
        return (level.getGameTime() - begun) / 20 + " s, " + number(walked) + " of " + number(toWin) + " blocks walked (his way: " + number(way) + "), " + (stage > 1 ? "step " + stage + ", " : "") + (secondFor > 0 ? "act two for " + secondFor / 20 + " s, " : "") + (thirdFor > 0 ? "act three for " + thirdFor / 20 + " s, " : "") + (kneltFor > 0 ? "on his knees for " + kneltFor / 20 + " s, " : "")
                + (taken.isEmpty() ? "nobody with him" : "with him: " + String.join(", ", taken.values())) + (over ? ", over" : "");
    }

    private static String number(double value) {
        return String.format(Locale.ROOT, "%.0f", value);
    }
}
