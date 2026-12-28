package com.alex.test.village.brain;

import com.alex.test.animation.ShortMove;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Villagers notice a player who comes by: once when they first see them that day, and again after some minutes apart
 * ({@link #APART}). Somebody who stands or sits about with nothing to do, or is on its way somewhere: that one mostly
 * greets in passing and now and then stops for it. One at a time in a village, and in a crowd only one now and then
 * ({@link GreetPace}). How much time there is, both going on as they
 * do: {@link Passage}; which way: {@link NoticeChoice}; in which order: animation/Greeting. The looks in between are each
 * player's own game's (client/PlayerGlance).
 */
public final class NoticePlayers {

    private static final int EVERY = 5;
    /** Near: the two are together. Further off than {@link #GREETS}, only the hand over the eyes. All in blocks. */
    private static final double NEAR = 24, SEES = 18, GREETS = 11, CLOSE = 3.5;
    /**
     * So many ticks they still have each other: enough for a whole greeting on the way (which ones: {@link NoticeChoice.Meeting#ticks})
     * and on the spot, enough for a quick one. On the spot it first turns to them, so many degrees a tick.
     */
    private static final int WHOLE = 32, WHOLE_STANDING = 40, QUICK = 20, TURNS = 9;
    /** Less than that: only a look, for so long, and not again for a while. It still owes a greeting then. */
    private static final int LOOKS = 30, LOOKS_AGAIN = 200;
    /** So long apart, in ticks, and it is a new meeting. */
    private static final long APART = 6000;
    /** At most one in a village in so many ticks. */
    private static final int GAP = 85;       // no even number of looks (5 ticks each), or the same player is first again every time
    /** It has stood or sat about doing nothing for so long. */
    private static final int IDLE_FOR = 15;
    /** One far off meeting in so many is waved at from there; the rest wait until the player is near. */
    private static final int FAR_ONE_IN = 4;
    /** Behind its back from so many degrees off its front; and a seated one turns its head no further than this. */
    private static final float BEHIND = 125f, SEATED_TURN = 85f;
    /** Seated, from so many degrees to its side only the head and the face greet. */
    private static final float ASIDE = 50f;
    /** On its way: ahead of it, beside it (they walk together, or it greets sideways), and further round they are past. */
    private static final float AHEAD = 55f, BESIDE = 100f;
    /** Nearer than this on its way they would bump into each other; past, it turns round after them no further off than this. */
    private static final double PASSES = 1.2, AFTER = 7;
    /** They have just gone by: so many ticks ago they were still ahead of it or beside it. Who follows it never was. */
    private static final int GONE_BY = 40;
    /** Further round than this its head does not go for only a look. */
    private static final float LOOKS_ROUND = 105f;
    /** One in so many on their way stops for a greeting, the others walk on. */
    private static final int STOPS_ONE_IN = 5;
    /** In the player's view: a greeting nobody sees is none. */
    private static final double IN_VIEW = 0.45;

    /** One villager and one player. */
    private static final class Pair {
        long lastNear = Long.MIN_VALUE / 2, day = Long.MIN_VALUE, hitDay = Long.MIN_VALUE, hitAt = Long.MIN_VALUE / 2;
        boolean owes, farRolled, missed;
        /** Near again on this day, after so many days: for its diary. */
        long backOn = Long.MIN_VALUE, away;
        /** Where the player was from it, when last looked at. */
        double x, z;
        long seenAt = Long.MIN_VALUE / 2, lookedAt = Long.MIN_VALUE / 2, frontAt = Long.MIN_VALUE / 2;
        final GreetPace.Nod nod = new GreetPace.Nod();

        /** That player hit it, or killed somebody of its own, today or a moment ago. */
        boolean hurt(long day, long now) {
            return hitDay == day || now - hitAt < HURT_FOR;
        }
    }

    /** A blow is not forgotten sooner, though a new day has begun. */
    private static final int HURT_FOR = 6000;

    /** What there is time for. */
    private enum Time { WHOLE, HURRIED, LOOK }

    /** A meeting about to happen. {@code past}: it is on its way and they have just gone by. {@code ticks}: they have each other for so long. */
    private record Chance(NpcEntity npc, VillagerModel model, Pair pair, double far, boolean walks, boolean past, boolean afar, boolean right, Time time, int ticks) {}

    /** The day greetings go by: it begins when the village gets up, or who was greeted at dawn would be greeted again at sunrise. */
    private static long today(ServerLevel level) {
        return EveningSchedule.dayIndex(NoticeChoice.greetingTime(level.getDayTime()));
    }

    /** Out of spirits, or somebody of its house died less than a day ago. */
    private static boolean sad(VillageManager village, VillagerModel model, NpcEntity npc, long now) {
        return npc.isSad() || village.afterEvents().grieves(village, model.npcId, now);
    }

    private final Map<UUID, Map<UUID, Pair>> pairs = new HashMap<>();
    private final NoticeChoice choice = NoticeChoice.create();
    private long nextAt;
    /** Per player: not one greeting after the other in a crowd. */
    private final Map<UUID, GreetPace> paces = new HashMap<>();

    /** The players that switched it off ("Villagers notice you"); each tells the server when it joins. */
    private static final java.util.Set<UUID> LEFT_ALONE = new java.util.HashSet<>();

    /** Server thread: whether {@code player} wants to be greeted. */
    public static void greets(UUID player, boolean on) {
        if (on) LEFT_ALONE.remove(player);
        else LEFT_ALONE.add(player);
    }

    /** One wait in so many ends with a nod, but the same villager nods only now and then ({@link GreetPace.Nod}), and not on top of a greeting. */
    private static final int NODS_ONE_IN = 3;

    /** On its way it lets {@code player} go first ({@code follow/StandBack}): it looks at them meanwhile. */
    public static void waitsFor(NpcEntity npc, ServerPlayer player, int ticks) {
        if (!player.isInvisible() && !LEFT_ALONE.contains(player.getUUID())) npc.looksTo(player, ticks);
    }

    /** It goes on after such a wait: now and then with a small nod to them, over the walk. */
    public static void waitedFor(NpcEntity npc, ServerPlayer player) {
        npc.stopLooking();
        if (player.isInvisible() || LEFT_ALONE.contains(player.getUUID()) || npc.getRandom().nextInt(NODS_ONE_IN) != 0 || !npc.canGreetOnWay()) return;
        // Not somebody sad or worn out, nor to who hit it today.
        VillageManager village = npc.resolveVillageManager(player.serverLevel());
        long now = player.serverLevel().getGameTime();
        if (village == null || npc.isSad() || npc.isWeary() || village.afterEvents().grieves(village, npc.getNpcId(), now) || unwelcome(village, player)) return;
        NoticePlayers notices = village.noticePlayers();
        Pair pair = notices.pair(npc.getNpcId(), player.getUUID());
        if (pair.hurt(today(player.serverLevel()), now)
                || !pair.nod.may(now) || now < notices.nextAt || !notices.pace(player).may(now)) return;
        pair.nod.nodded(now);
        notices.greeted(player, now);
        npc.greet(player, npc.getRandom().nextBoolean() ? com.alex.test.animation.ShortMove.PASS_NOD : com.alex.test.animation.ShortMove.PASS_CHIN, true, true);
    }

    /** Listed as Hostile by the village's owner: everybody runs from them, nobody waves. */
    private static boolean unwelcome(VillageManager village, ServerPlayer player) {
        return village.claim().rankOf(player.getUUID()) == com.alex.test.village.claims.ClaimRank.HOSTILE;
    }

    /** The world is closed. */
    public static void forgetAll() {
        LEFT_ALONE.clear();
    }

    /** Every tick of a village. */
    public void tick(VillageManager village, ServerLevel level) {
        long now = level.getGameTime();
        if (now % EVERY != 0 || level.players().isEmpty()) return;
        // Nobody stops to nod while there is something to run from or to fight.
        if (com.alex.test.village.villagers.guard.behavior.GuardAlertSystem.isVillageAlarmed(village, level)) return;
        long day = today(level);
        // Another player first each time: with the same order always, the last of many would never get one.
        int players = level.players().size(), first = (int) Math.floorMod(now / EVERY, (long) players);
        for (int i = 0; i < players; i++) {
            ServerPlayer player = level.players().get((first + i) % players);
            if (player.isSpectator() || player.isInvisible() || !player.isAlive() || LEFT_ALONE.contains(player.getUUID())
                    || unwelcome(village, player)) continue;
            Chance best = null;
            double bestFar = SEES * SEES;
            boolean may = pace(player).may(now);
            for (VillagerModel model : village.getVillagers()) {
                NpcEntity npc = model.puppet();
                if (npc == null || npc.isRemoved() || !npc.isAlive()) continue;
                double far = npc.distanceToSqr(player);
                if (far > NEAR * NEAR) continue;
                Pair pair = pair(npc.getNpcId(), player.getUUID());
                if (pair.day != day || now - pair.lastNear > APART) {
                    pair.owes = true;
                    pair.farRolled = false;
                    pair.day = day;
                    Acquaintances.Days was = npc.acquaintances().all().get(player.getUUID());
                    if (npc.acquaintances().near(player.getUUID(), day)) {
                        pair.missed = true;
                        pair.backOn = day;
                        pair.away = day - was.last();
                    }
                }
                pair.lastNear = now;
                double x = player.getX() - npc.getX(), z = player.getZ() - npc.getZ();
                boolean follows = now - pair.seenAt <= EVERY;
                double dx = follows ? (x - pair.x) / (now - pair.seenAt) : 0, dz = follows ? (z - pair.z) / (now - pair.seenAt) : 0;
                pair.x = x;
                pair.z = z;
                pair.seenAt = now;
                if (far <= AFTER * AFTER && Math.abs(Passage.round(x, z, npc.yBodyRot)) <= BESIDE) pair.frontAt = now;
                if (!pair.owes || now < nextAt || far >= bestFar) continue;
                // Somebody has its screen open: they talk already, and it looks at them. A Cleric's patient waits as well.
                ServerPlayer talks = npc.uiInteraction().menuPlayer(npc, level);
                if (talks == player) {
                    met(npc, player, pair, day);
                    pair.owes = pair.missed = false;
                    npc.meets(player.getUUID());
                }
                if (talks != null || model.brain().careHoldActive()) continue;
                // Whoever they hit does not wait for its turn in the crowd; and only a look is no greeting.
                boolean turn = may || pair.hurt(day, now);
                Chance chance = chance(npc, model, pair, player, Math.sqrt(far), dx, dz, now, day, turn, sad(village, model, npc, now));
                if (chance == null || !turn && chance.time != Time.LOOK) continue;
                best = chance;
                bestFar = far;
            }
            if (best != null) notice(best, player, now, day, sad(village, best.model, best.npc, now));
        }
    }

    /**
     * Whether the two could greet now, the player being at {@code pair} from it and moving so from where it is; else null.
     * Not its {@code turn} in the crowd: its one wave from far off is kept for later.
     */
    @javax.annotation.Nullable
    private static Chance chance(NpcEntity npc, VillagerModel model, Pair pair, ServerPlayer player, double far, double dx, double dz, long now, long day, boolean turn, boolean sad) {
        boolean walks = !isFree(npc, model);
        if (!walks) {
            Passage passage = Passage.standing(pair.x, pair.z, dx, dz, GREETS + 3);
            if (far > Passage.reach(passage.closing(), GREETS, SEES)) {
                if (!turn || pair.farRolled || npc.isChairSeated() || !sees(npc, player)) return null;
                pair.farRolled = true;
                return npc.getRandom().nextInt(FAR_ONE_IN) != 0 ? null
                        : new Chance(npc, model, pair, far, false, false, true, off(npc, player) > 0, Time.WHOLE, passage.ticks());
            }
            float round = Math.abs(off(npc, player));
            Time time = time(passage.ticks() - (npc.isChairSeated() ? 0 : (int) (round / TURNS)), WHOLE_STANDING);
            return !sees(npc, player) || time == Time.LOOK && (round > LOOKS_ROUND || now - pair.lookedAt < LOOKS_AGAIN) || waits(time, far) ? null
                    : new Chance(npc, model, pair, far, false, false, false, off(npc, player) > 0, time, passage.ticks());
        }
        if (pair.hurt(day, now) || far < PASSES || sad || !onItsWay(npc, model)) return null;
        float off = off(npc, player);
        if (Math.abs(off) > BESIDE) {
            // Gone by just now, and looking round at it: it looks round too. (Not at one who only walks behind it.)
            return far > AFTER || now - pair.frontAt > GONE_BY || npc.getBuildLoad() != null || !sees(npc, player) ? null
                    : new Chance(npc, model, pair, far, true, true, false, off > 0, Time.WHOLE, Passage.AHEAD);
        }
        Passage passage = Passage.of(pair.x, pair.z, dx, dz, npc.yBodyRot, BESIDE, GREETS + 3);
        if (far > Passage.reach(passage.closing(), GREETS, SEES)) return null;
        Time time = time(passage.ticks(), WHOLE);
        // Beside it, and out of its sight in a moment: nothing any more.
        if (time == Time.LOOK && (Math.abs(off) > AHEAD || now - pair.lookedAt < LOOKS_AGAIN) || waits(time, far) || !sees(npc, player)) return null;
        return new Chance(npc, model, pair, far, true, false, false, passage.right(), time, passage.ticks());
    }

    /** A quick nod from far off nobody sees: it waits until they are nearer. */
    private static boolean waits(Time time, double far) {
        return time == Time.HURRIED && far > GREETS;
    }

    private static Time time(int ticks, int whole) {
        return ticks >= whole ? Time.WHOLE : ticks >= QUICK ? Time.HURRIED : Time.LOOK;
    }

    private GreetPace pace(ServerPlayer player) {
        return paces.computeIfAbsent(player.getUUID(), id -> new GreetPace());
    }

    /** Somebody greets {@code player} now: the next one waits. */
    private void greeted(ServerPlayer player, long now) {
        nextAt = now + GAP;
        pace(player).greeted(now);
    }

    private Pair pair(UUID villager, UUID player) {
        return pairs.computeIfAbsent(villager, id -> new HashMap<>()).computeIfAbsent(player, id -> new Pair());
    }

    /** A villager was hit by a player, or saw one kill a neighbour. */
    public void hit(NpcEntity npc, UUID player, ServerLevel level) {
        Pair pair = pair(npc.getNpcId(), player);
        pair.hitDay = today(level);
        pair.hitAt = level.getGameTime();
        pair.owes = true;
    }

    /** A villager is gone for good. */
    public void forget(UUID villager) {
        pairs.remove(villager);
    }

    private static boolean isFree(NpcEntity npc, VillagerModel model) {
        return npc.idleFor() >= IDLE_FOR && !model.isMoving() && npc.canPlayShort();
    }

    /** On its way, in good spirits, in no hurry, and its legs already going: it can greet in passing. */
    private static boolean onItsWay(NpcEntity npc, VillagerModel model) {
        return model.isMoving() && npc.isInStride() && !npc.isSad() && !npc.isWeary() && !npc.isRunning() && !npc.isInWater() && npc.canGreetOnWay();
    }

    private static boolean sees(NpcEntity npc, ServerPlayer player) {
        if (npc.isChairSeated() && Math.abs(off(npc, player)) > SEATED_TURN) return false;
        Vec3 there = npc.position().subtract(player.position()).multiply(1, 0, 1).normalize();
        Vec3 looks = Vec3.directionFromRotation(0f, player.getYHeadRot());
        return there.dot(looks) > IN_VIEW && Math.abs(npc.getY() - player.getY()) < 5 && npc.hasLineOfSight(player);
    }

    /** How far round from its front the player is, in degrees. */
    private static float off(NpcEntity npc, ServerPlayer player) {
        return Mth.wrapDegrees(EveningActivity.yawTo(npc, player) - npc.yBodyRot);
    }

    /** It has a door or gate open that it is still to shut. */
    private static boolean holdsDoor(VillagerModel model) {
        return model.activeMove() != null && model.activeMove().holdsDoor();
    }

    /** A Cleric somebody waits for: it greets as it goes by, but does not stop for it. */
    private static boolean isAwaited(NpcEntity npc, long now) {
        return npc.getProfession() == Profession.CLERIC && com.alex.test.village.villagers.cleric.behavior.ClericCare.hasPatient(npc, now);
    }

    private void notice(Chance chance, ServerPlayer player, long now, long day, boolean sad) {
        NpcEntity npc = chance.npc;
        Pair pair = chance.pair;
        if (chance.time == Time.LOOK) {
            pair.lookedAt = now;
            npc.lookAfter(player, LOOKS);
            return;
        }
        // Nobody stops for one who has gone by or is gone in a moment, nor with its arms full or in a doorway, nor with a gate
        // open behind it: others want through, or out.
        boolean walks = chance.walks && (chance.past || chance.time != Time.WHOLE || npc.getBuildLoad() != null
                || Math.abs(off(npc, player)) > AHEAD || npc.getRandom().nextInt(STOPS_ONE_IN) != 0
                || holdsDoor(chance.model) || isAwaited(npc, now)
                || npc.getInBlockState().getBlock() instanceof net.minecraft.world.level.block.DoorBlock);
        NoticeChoice.Meeting meeting = meeting(chance, walks, player, day, now, sad);
        NoticeChoice.Way way = choice.choose(player.getUUID(), meeting, npc.getRandom()::nextInt);
        // Nothing it could do from afar (a shield on its arm) or in passing: it still owes one. Near and nothing: that was it.
        pair.owes = way == null && (walks || chance.afar);
        if (way == null) return;
        met(npc, player, pair, day);
        // A quick nod, or a tired one, is not the big one that who is new, or was long away, has coming.
        if (chance.time == Time.WHOLE && NoticeChoice.takesABigOne(meeting)) {
            npc.meets(player.getUUID());
            pair.missed = false;
        }
        greeted(player, now);
        npc.greet(player, way.move(), NoticeChoice.right(way, meeting, npc.getRandom()::nextInt), chance.time == Time.HURRIED || chance.past);
    }

    /** It greets the player, or talks to them: only then its diary may say that they came by. */
    private static void met(NpcEntity npc, ServerPlayer player, Pair pair, long day) {
        if (pair.backOn == day) DiaryPlayer.back(npc, player, pair.away);
        DiaryPlayer.met(npc, player);
    }

    private static NoticeChoice.Meeting meeting(Chance chance, boolean walks, ServerPlayer player, long day, long now, boolean sad) {
        NpcEntity npc = chance.npc;
        Set<NoticeChoice.Is> is = EnumSet.noneOf(NoticeChoice.Is.class);
        float off = Math.abs(off(npc, player));
        long time = EveningSchedule.timeOfDay(npc.level().getDayTime());
        boolean seated = npc.isChairSeated(), child = npc.getProfession() == Profession.CHILD;
        ItemStack holds = npc.getMainHandItem();
        BlockPos head = BlockPos.containing(npc.getX(), npc.getBoundingBox().maxY, npc.getZ());
        if (child) is.add(NoticeChoice.Is.CHILD);
        if (seated) is.add(NoticeChoice.Is.SEATED);
        if (seated && npc.tableInFront() == com.alex.test.animation.StandStyle.Table.HIGH) is.add(NoticeChoice.Is.TABLE);
        if (!holds.isEmpty()) is.add(NoticeChoice.Is.TOOL);
        if (holds.getItem() instanceof net.minecraft.world.item.SwordItem) is.add(NoticeChoice.Is.SWORD);
        if (TavernLife.isTankard(holds)) is.add(NoticeChoice.Is.DRINK);
        if (npc.showsShieldOnArm()) is.add(NoticeChoice.Is.SHIELD);
        if (npc.getBuildLoad() != null) is.add(NoticeChoice.Is.LOADED);
        if (sad) is.add(NoticeChoice.Is.SAD);
        if (npc.isWeary() || !walks && !Breakfast.isMorning(time) && !(chance.model.brain().currentActivity() instanceof WorkActivity)
                && NoticeChoice.isLate(time, TavernLife.isTankard(holds))) is.add(NoticeChoice.Is.WEARY);
        if (chance.pair.hurt(day, now)) is.add(NoticeChoice.Is.HIT);
        if (!npc.knows(player.getUUID())) is.add(NoticeChoice.Is.FIRST);
        if (npc.acquaintances().friend(player.getUUID())) is.add(NoticeChoice.Is.FRIEND);
        if (chance.pair.missed) is.add(NoticeChoice.Is.MISSED);
        if (chance.afar) is.add(NoticeChoice.Is.FAR);
        if (!seated && !walks && off > BEHIND) is.add(NoticeChoice.Is.BEHIND);
        if (chance.far < CLOSE) is.add(NoticeChoice.Is.CLOSE);
        if (seated ? off > ASIDE : walks && !chance.past && off > AHEAD) is.add(NoticeChoice.Is.ASIDE);
        if (chance.right) is.add(NoticeChoice.Is.RIGHT);
        if (walks) is.add(NoticeChoice.Is.WALKS);
        if (chance.past) is.add(NoticeChoice.Is.PAST);
        if (chance.time == Time.HURRIED) is.add(NoticeChoice.Is.HURRIED);
        if (Breakfast.isMorning(time)) is.add(NoticeChoice.Is.MORNING);
        if (npc.level().isRainingAt(head)) is.add(NoticeChoice.Is.WET);
        else if (npc.level().canSeeSky(head) && npc.level().getBiome(head).value().coldEnoughToSnow(head)) is.add(NoticeChoice.Is.COLD);
        return new NoticeChoice.Meeting(is, child ? null : JOBS.get(npc.getProfession()), chance.ticks);
    }


    /** The greeting only its job has. */
    private static final Map<Profession, ShortMove> JOBS = new java.util.EnumMap<>(Map.ofEntries(
            Map.entry(Profession.FARMER, ShortMove.JOB_FARMER), Map.entry(Profession.MINER, ShortMove.JOB_MINER),
            Map.entry(Profession.LUMBERJACK, ShortMove.JOB_LUMBERJACK), Map.entry(Profession.BLACKSMITH, ShortMove.JOB_SMITH),
            Map.entry(Profession.COOK, ShortMove.JOB_COOK), Map.entry(Profession.BUTCHER, ShortMove.JOB_BUTCHER),
            Map.entry(Profession.RANCHER, ShortMove.JOB_RANCHER), Map.entry(Profession.BUILDER, ShortMove.JOB_BUILDER),
            Map.entry(Profession.GUARD, ShortMove.JOB_GUARD), Map.entry(Profession.CAPTAIN, ShortMove.JOB_GUARD),
            Map.entry(Profession.ARCHER, ShortMove.JOB_ARCHER), Map.entry(Profession.CLERIC, ShortMove.JOB_CLERIC),
            Map.entry(Profession.TEACHER, ShortMove.JOB_TEACHER), Map.entry(Profession.ENCHANTER, ShortMove.JOB_ENCHANTER),
            Map.entry(Profession.MAGE, ShortMove.JOB_ENCHANTER), Map.entry(Profession.DRUID, ShortMove.JOB_DRUID),
            Map.entry(Profession.BARD, ShortMove.JOB_BARD), Map.entry(Profession.RELIC_HUNTER, ShortMove.JOB_DELVER),
            Map.entry(Profession.TRADESMAN, ShortMove.JOB_TRADESMAN)));
}
