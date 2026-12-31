package com.alex.test.village.golem.day;

import com.alex.test.entity.NpcEntity;
import com.alex.test.Tr;
import com.alex.test.village.VillageDays;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.WalkFeel;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.chat.TokenFeedback;
import com.alex.test.village.golem.GolemBook;
import com.alex.test.village.golem.GolemCount;
import com.alex.test.village.golem.GolemKind;
import com.alex.test.village.golem.SnowGameGoal;
import com.alex.test.village.golem.TugGoal;
import com.alex.test.village.golem.VillageGolem;
import com.alex.test.village.golem.VillageSnowGolem;
import com.alex.test.village.golem.waking.GolemWaking;
import com.alex.test.village.villagers.bard.settings.BardSettingsSchema;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.village.villagers.guard.behavior.GuardAlertSystem;
import com.alex.test.village.villagers.settings.ProfessionSettings;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

/**
 * Every ten village days there is a game with a golem in the late afternoon: a tug of war with an iron golem or a snowball contest with a snow golem,
 * in turn where both can be. At noon the Mayor says so; when the work is nearly done those
 * who have a moment are asked over. {@link GolemCalendar} knows the days, {@link GolemGame} is the game while it lasts.
 */
public final class GolemDay {

    private static final int LOOKS_EVERY = 40, NOON = 6000, FROM = 9_800, UNTIL = 10_700, AGAIN_AFTER = 400, MOST_WATCH = 8;

    /**
     * Whoever is not there by then is not waited for. The longest game takes 1,350 ticks from here, so it is over when the last ones stop working
     * (EveningSchedule.END_WORK_MAX) and nobody misses their evening.
     */
    private static final int STARTS_BY = 11_100;

    /** Where it will be, found once a day. {@code strip} null: there is no room. */
    private record Plan(long day, GolemCalendar.Game game, @Nullable GameStrip strip) {}

    private static final Map<UUID, Plan> PLANS = new HashMap<>();
    /** By village: looking for the place, a little every tick. */
    private static final Map<UUID, Looking> SEARCHES = new HashMap<>();

    private record Looking(ServerLevel level, VillageManager village, long day, GolemCalendar.Game game, PathfinderMob golem, GameStrip.Search search) {

        /** True when it is over. */
        boolean step() {
            if (!golem.isAlive() || golem.isRemoved()) return true;
            if (!search.step(level, village, golem)) return false;
            UUID id = village.getVillageId();
            // It may only be in a corner just now: asked again a little later, a few times, and another golem first.
            if (search.isOutOfReach()) didNotCome(id, golem);
            if (search.isOutOfReach() && OUT_OF_REACH.merge(id, 1, Integer::sum) < 6) NOT_BEFORE.put(id, level.getGameTime() + 300);
            else {
                OUT_OF_REACH.remove(id);
                PLANS.put(id, new Plan(day, game, search.found()));
            }
            return true;
        }
    }
    /** By village: how often the golem got to no strip, one after the other. */
    private static final Map<UUID, Integer> OUT_OF_REACH = new HashMap<>();
    /** By village: how often a golem did not come, or had no way there, since the last game. */
    private static final Map<UUID, Map<UUID, Integer>> KEPT_AWAY = new HashMap<>();
    /** By village: not again before that game time. */
    private static final Map<UUID, Long> NOT_BEFORE = new HashMap<>();
    /** By village: what its clock said at the last look. */
    private static final Map<UUID, Long> CLOCKS = new HashMap<>();

    private GolemDay() {}

    // =========================================================================
    // The clock
    // =========================================================================

    public static void tick(MinecraftServer server) {
        for (GolemGame game : GolemGame.all()) {
            game.tickOnce();
            if (server.getTickCount() % LOOKS_EVERY == 0 && game.wantsMusic()) askABard(game);
        }
        SEARCHES.values().removeIf(Looking::step);
        if (server.getTickCount() % LOOKS_EVERY != 0) return;
        GolemBook book = GolemBook.get(server);
        for (VillageManager village : VillageManagerRegistry.get(server).all()) {
            ServerLevel level = village.getLevel();
            if (level != null && !village.isDormantOrReconciling()) look(server, level, village, book);
        }
    }

    public static void forgetAll() {
        GolemGame.forgetAll();
        PLANS.clear();
        SEARCHES.clear();
        KEPT_AWAY.clear();
        OUT_OF_REACH.clear();
        NOT_BEFORE.clear();
        CLOCKS.clear();
    }

    private static long day(ServerLevel level) { return Math.floorDiv(VillageDays.villageTime(level.getDayTime()), VillageDays.DAY_TICKS); }

    private static void look(MinecraftServer server, ServerLevel level, VillageManager village, GolemBook book) {
        UUID id = village.getVillageId();
        GolemCalendar days = book.calendar(id);
        long day = day(level);
        Long before = CLOCKS.put(id, level.getDayTime());
        // With the time of day stopped it never gets late enough to play: then nothing is promised.
        boolean stopped = before == null || before == level.getDayTime();
        if (village.raids().isActive() && days.sawRaid(day)) book.setDirty();
        if (!days.isBegun()) {
            if (server.getTickCount() % (LOOKS_EVERY * 30) == 0 && hasGolem(level, village)) {
                days.begin(day);
                book.setDirty();
            }
            return;
        }
        if (!days.isDue(day) || GolemGame.in(id) != null) return;
        int hour = (int) Math.floorMod(level.getDayTime(), 24_000L);
        if (hour < NOON) return;
        if (hour > UNTIL) {
            if (!days.isAnnouncedFor(day)) return;
            days.putOff();
            book.setDirty();
            say(level, village, Tr.c("chat.dynamicvillages.golem_day.put_off", "The golem game is put off until the next good day."));
            return;
        }
        if (!WalkFeel.golemDay || !isQuiet(level, village, days, day)) return;
        boolean told = days.isAnnouncedFor(day);
        // Not told at noon, for the rain or the raiders: then nobody knows of it, and it is for tomorrow.
        if (!told && (stopped || hour >= FROM - 400)) return;
        Plan plan = plan(level, village, days, day);
        if (plan == null) return;
        if (plan.strip == null) {
            if (days.tellNoRoom()) {
                book.setDirty();
                say(level, village, Tr.c("chat.dynamicvillages.golem_day.no_room",
                        "No golem game today. It needs a flat, open strip of 9 by 3 blocks inside the village border that the golem can walk to."));
            }
            return;
        }
        if (!told) {
            days.announce(day, plan.game);
            book.setDirty();
            BlockPos at = BlockPos.containing(plan.strip.middle());
            say(level, village, plan.game == GolemCalendar.Game.TUG ? Tr.c("chat.dynamicvillages.golem_day.tug_today",
                    "Golem day! Late this afternoon the villagers pull a rope against the iron golem, at %1$s, %2$s. Come and watch!", at.getX(), at.getZ())
                    : Tr.c("chat.dynamicvillages.golem_day.snow_today",
                    "Golem day! Late this afternoon two children have a snowball contest with the snow golem, at %1$s, %2$s. Come and watch!", at.getX(), at.getZ()));
            return;
        }
        if (hour < FROM || level.getGameTime() < NOT_BEFORE.getOrDefault(id, Long.MIN_VALUE)) return;
        String trouble = begin(level, village, plan, null);
        if (trouble != null) NOT_BEFORE.put(id, level.getGameTime() + 100);
        else if (GolemGame.in(id) != null) GolemGame.in(id).startsBy(level.getGameTime() + STARTS_BY - hour);
    }

    /** The old one counts here too: it is only on top of the limit. */
    private static boolean hasGolem(ServerLevel level, VillageManager village) {
        return GolemBook.get(level.getServer()).records(village.getVillageId()).stream().anyMatch(one -> one.isAncient() && one.state() == com.alex.test.village.golem.GolemRecord.State.ALIVE && !one.isAway())
                || GolemCount.living(level, village, GolemKind.IRON) > 0 || GolemCount.living(level, village, GolemKind.SNOW) > 0;
    }

    /** No raiders here, none due today and none yesterday, no alarm, no bad weather. The one place that knows what gets in the way of a golem day. */
    static boolean isQuiet(ServerLevel level, VillageManager village, GolemCalendar days, long day) {
        return !level.isRaining() && !level.isThundering() && !days.isTiredOfRaiders(day) && !village.raids().isActive() && !village.raids().isChallengeActive()
                && !village.raids().isExpectedToday(level) && !GuardAlertSystem.isVillageAlarmed(village, level);
    }

    private static void say(ServerLevel level, VillageManager village, Component what) {
        TokenFeedback.announce(level, village.getBellPos(), what);
    }

    // =========================================================================
    // Getting one going
    // =========================================================================

    /** Null: nobody to play with today, or still looking for the place. That is done once a day, and again when somebody has built on it. */
    @Nullable
    private static Plan plan(ServerLevel level, VillageManager village, GolemCalendar days, long day) {
        UUID id = village.getVillageId();
        if (SEARCHES.containsKey(id)) return null;
        Plan plan = PLANS.get(id);
        boolean good = plan != null && plan.day == day && (plan.strip == null || plan.strip.isStillGood(level, village));
        // Once it is announced only the game itself is asked whether everybody has time.
        if (good && days.isAnnouncedFor(day) && plan.game == days.last()) return plan;
        List<IronGolem> iron = golems(level, village);
        List<SnowGolem> snow = snowGolems(level, village);
        GolemCalendar.Game game = days.choose(day, !iron.isEmpty() && pullers(village) >= TugOfWar.FEWEST, !snow.isEmpty() && children(village) >= SnowContest.CHILDREN);
        if (game == null) return null;
        if (good && plan.game == game) return plan;
        if (OUT_OF_REACH.containsKey(id) && level.getGameTime() < NOT_BEFORE.getOrDefault(id, Long.MIN_VALUE)) return null;
        search(level, village, day, game, game == GolemCalendar.Game.TUG ? iron.get(0) : snow.get(0));
        return null;
    }

    private static void search(ServerLevel level, VillageManager village, long day, GolemCalendar.Game game, PathfinderMob golem) {
        SEARCHES.put(village.getVillageId(), new Looking(level, village, day, game, golem, new GameStrip.Search(village, golem)));
    }

    private static int children(VillageManager village) {
        int many = 0;
        for (VillagerModel model : village.getVillagers()) if (model.brain().profession() == Profession.CHILD && model.puppet() != null) many++;
        return many;
    }

    /** Who lives here and could pull, whether they have a moment or not. */
    private static int pullers(VillageManager village) {
        int many = 0;
        for (VillagerModel model : village.getVillagers()) if (model.puppet() != null && mayPull(model)) many++;
        return many;
    }

    static void didNotCome(UUID village, PathfinderMob golem) { KEPT_AWAY.computeIfAbsent(village, id -> new HashMap<>()).merge(golem.getUUID(), 1, Integer::sum); }

    /** The iron golems that could pull a rope now, the healthiest first; last the ones that did not come when they were asked before. */
    private static List<IronGolem> golems(ServerLevel level, VillageManager village) {
        List<IronGolem> out = new ArrayList<>(level.getEntities(EntityType.IRON_GOLEM, golem -> golem.isAlive() && village.contains(golem.blockPosition())
                && VillageGolem.of(golem).village() == village && TugGoal.isFit(golem, VillageGolem.of(golem))));
        return inOrder(village, out);
    }

    /** The same of the snow golems for a snowball contest. */
    private static List<SnowGolem> snowGolems(ServerLevel level, VillageManager village) {
        return inOrder(village, new ArrayList<>(level.getEntities(EntityType.SNOW_GOLEM, golem -> golem.isAlive() && VillageSnowGolem.isOurs(golem) && village.contains(golem.blockPosition())
                && VillageSnowGolem.of(golem).village() == village && SnowGameGoal.isFit(golem, VillageSnowGolem.of(golem)))));
    }

    private static <T extends PathfinderMob> List<T> inOrder(VillageManager village, List<T> golems) {
        Map<UUID, Integer> away = KEPT_AWAY.getOrDefault(village.getVillageId(), Map.of());
        golems.sort(Comparator.comparingDouble(golem -> away.getOrDefault(golem.getUUID(), 0) * 2 - golem.getHealth() / golem.getMaxHealth()));
        return golems;
    }

    /** Null when it has begun, else what is missing. */
    @Nullable
    private static String begin(ServerLevel level, VillageManager village, Plan plan, @Nullable Boolean villagersWin) {
        if (plan.strip == null) return "no room";
        List<VillagerModel> free = free(level, village, plan.strip);
        return plan.game == GolemCalendar.Game.TUG ? tug(level, village, plan.strip, free, villagersWin) : snowballs(level, village, plan.strip, free);
    }

    @Nullable
    private static String snowballs(ServerLevel level, VillageManager village, GameStrip strip, List<VillagerModel> free) {
        List<SnowGolem> golems = snowGolems(level, village);
        if (golems.isEmpty()) return "no snow golem has time";
        List<VillagerModel> children = new ArrayList<>(free.stream().filter(model -> model.brain().profession() == Profession.CHILD).toList());
        if (children.size() < SnowContest.CHILDREN) return "only " + children.size() + " children have a moment";
        // The near ones, but not the same ones every time.
        children = new ArrayList<>(children.subList(0, Math.min(children.size(), SnowContest.CHILDREN * 2)));
        Collections.shuffle(children, new Random(level.random.nextLong()));
        List<VillagerModel> play = List.copyOf(children.subList(0, SnowContest.CHILDREN));
        SnowballContest game = new SnowballContest(level, village.getVillageId(), strip, golems.get(0), play.stream().map(VillagerModel::puppet).toList());
        game.open();
        for (int i = 0; i < play.size(); i++) play.get(i).brain().forceActivity(new SnowballActivity(game, game.kids().get(i)));
        free.removeAll(play);
        others(level, village, game, free);
        return null;
    }

    @Nullable
    private static String tug(ServerLevel level, VillageManager village, GameStrip strip, List<VillagerModel> free, @Nullable Boolean villagersWin) {
        List<IronGolem> golems = golems(level, village);
        if (golems.isEmpty()) return "no iron golem has time";
        List<VillagerModel> grown = new ArrayList<>(free.stream().filter(GolemDay::mayPull).toList());
        if (grown.size() < TugOfWar.FEWEST) return "only " + grown.size() + " grown-ups have a moment";
        int many = Math.min(TugOfWar.MOST, Math.max(TugOfWar.FEWEST, 4 + level.random.nextInt(3)));
        // The near ones, but not the same ones every time.
        List<VillagerModel> near = new ArrayList<>(grown.subList(0, Math.min(grown.size(), many * 2)));
        Collections.shuffle(near, new Random(level.random.nextLong()));
        List<VillagerModel> pull = near.subList(0, Math.min(many, near.size()));
        TugOfWar game = new TugOfWar(level, village.getVillageId(), strip, golems.get(0), pull.stream().map(VillagerModel::puppet).toList());
        if (villagersWin != null) game.decide(villagersWin);
        game.open();
        for (int i = 0; i < pull.size(); i++) pull.get(i).brain().forceActivity(new TugActivity(game, game.places().get(i)));
        free.removeAll(pull);
        others(level, village, game, free);
        return null;
    }

    /** A Bard for the music, the rest look on. */
    private static void others(ServerLevel level, VillageManager village, GolemGame game, List<VillagerModel> free) {
        askABard(game);
        List<BlockPos> rows = game.strip.rows(level, village, Math.min(MOST_WATCH, free.size()), game);
        for (int i = 0; i < rows.size(); i++) {
            NpcEntity npc = free.get(i).puppet();
            StandClaims.claim(level, rows.get(i), game.id);
            game.watches(npc, rows.get(i));
            free.get(i).brain().forceActivity(new WatchGameActivity(game, rows.get(i)));
        }
    }

    /** One that is not in the middle of a track. None: no music, for now. */
    private static void askABard(GolemGame game) {
        VillageManager village = VillageManagerRegistry.get(game.level.getServer()).get(game.village);
        if (village == null) return;
        for (VillagerModel model : village.getVillagers()) {
            if (model.brain().profession() != Profession.BARD || !GolemWaking.hasAMoment(village, game.level, model) || model.brain().currentActivity() instanceof GolemGameActivity
                    || !ProfessionSettings.of(model.puppet(), BardSettingsSchema.SCHEMA).getBool(BardSettingsSchema.WORK_ENABLED)) continue;
            List<BlockPos> rows = game.strip.rows(game.level, village, 1, game);
            if (rows.isEmpty()) return;
            StandClaims.claim(game.level, rows.get(0), game.id);
            game.withMusic();
            game.watches(model.puppet(), rows.get(0));
            model.brain().forceActivity(new GameMusicActivity(game, rows.get(0)));
            return;
        }
    }

    private static boolean mayPull(VillagerModel model) {
        Profession job = model.brain().profession();
        return job != Profession.CHILD && !job.isDefender() && job != Profession.BARD && !model.puppet().isBaby();
    }

    /** Who has a moment, the nearest first; not the Bards, they are asked for the music. */
    private static List<VillagerModel> free(ServerLevel level, VillageManager village, GameStrip strip) {
        List<VillagerModel> out = new ArrayList<>();
        for (VillagerModel model : village.getVillagers())
            if (!model.brain().profession().isDefender() && model.brain().profession() != Profession.BARD && GolemWaking.hasAMoment(village, level, model) && !(model.brain().currentActivity() instanceof GolemGameActivity)) out.add(model);
        out.sort(Comparator.comparingDouble(model -> model.puppet().distanceToSqr(strip.middle())));
        return out;
    }

    // =========================================================================
    // Its end
    // =========================================================================

    static void held(GolemGame game) {
        MinecraftServer server = game.level.getServer();
        GolemBook book = GolemBook.get(server);
        KEPT_AWAY.remove(game.village);
        book.calendar(game.village).held(day(game.level));
        book.setDirty();
        VillageManager village = VillageManagerRegistry.get(server).get(game.village);
        if (village == null) return;
        if (game instanceof SnowballContest snow) {
            NpcEntity child = snow.winner();
            say(game.level, village, child != null ? Tr.c("chat.dynamicvillages.golem_day.snow_child", "%1$s beat the snow golem in the snowball contest!", child.getDisplayName())
                    : snow.golemWon() ? Tr.c("chat.dynamicvillages.golem_day.snow_golem", "The snow golem won the snowball contest!")
                    : Tr.c("chat.dynamicvillages.golem_day.snow_draw", "Nobody lost: the snowball contest was a draw!"));
        } else if (game instanceof TugOfWar tug) say(game.level, village, tug.villagersWon()
                ? Tr.c("chat.dynamicvillages.golem_day.tug_villagers", "The villagers won the tug of war against the iron golem!")
                : Tr.c("chat.dynamicvillages.golem_day.tug_golem", "The iron golem won the tug of war!"));
    }

    static void calledOff(GolemGame game) { NOT_BEFORE.put(game.village, game.level.getGameTime() + AGAIN_AFTER); }

    // =========================================================================
    // For tests
    // =========================================================================

    /** Begins one now, whatever the day and the hour; what is in the way, or null. */
    @Nullable
    public static String startNow(ServerLevel level, VillageManager village, GolemCalendar.Game game, @Nullable Boolean villagersWin) {
        if (GolemGame.in(village.getVillageId()) != null) return "one is on already";
        UUID id = village.getVillageId();
        PLANS.remove(id);
        SEARCHES.remove(id);
        List<? extends PathfinderMob> golems = game == GolemCalendar.Game.TUG ? golems(level, village) : snowGolems(level, village);
        if (golems.isEmpty()) return "no " + (game == GolemCalendar.Game.TUG ? "iron" : "snow") + " golem has time";
        search(level, village, day(level), game, golems.get(0));
        Looking looking = SEARCHES.remove(id);
        while (!looking.step());
        return PLANS.get(id) == null ? "the golem gets to no place for it" : begin(level, village, PLANS.get(id), villagersWin);
    }

    @Nullable
    public static SnowballContest snowIn(UUID village) { return GolemGame.in(village) instanceof SnowballContest snow ? snow : null; }

    @Nullable
    public static TugOfWar tugIn(UUID village) { return GolemGame.in(village) instanceof TugOfWar tug ? tug : null; }
}
