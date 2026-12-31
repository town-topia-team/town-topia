package com.alex.test.village.raid;

import com.alex.test.Config;
import com.alex.test.DynamicVillages;
import com.alex.test.ModSounds;
import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.raid.toller.TollerCalendar;
import com.alex.test.village.raid.toller.TollerMemory;
import com.alex.test.village.raid.toller.TollerSchedule;
import com.alex.test.village.raid.toller.TollerRewards;
import com.alex.test.village.raid.toller.TollerSteps;
import com.alex.test.village.raid.toller.TollerTaken;
import com.alex.test.village.villagers.core.Profession;
import com.alex.test.town.MayorShop;
import com.alex.test.ModItems;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

/**
 * When the Toller comes to one village by himself: noon, a player is there, one far toll, one more each hour and nearer each time, and
 * at dusk he climbs out. The days and steps are {@link TollerCalendar}'s; here they meet the world. Asked by {@link RaidManager} once a second.
 */
public final class TollerVisits {

    /** So long (asks, one a second) he looks for a place to climb out before he gives this evening up. */
    private static final int LOOKS_FOR_WAY = 90;
    /** How loud the first and the last toll from far off are, and from how far off they seem to come. */
    private static final float FAR_LOUD = 0.35F, NEAR_LOUD = 1.0F;
    private static final double SEEMS_OFF = 10;
    /** What a Guard's token costs before the village's size is counted (MayorShop). */
    private static final int DEFENDER = 5;

    /** Villages he tolls for since noon: they go on until dusk, with nobody on the server too. */
    static final Map<UUID, ResourceKey<Level>> COMING = new HashMap<>();

    private final VillageManager village;
    private final TollerCalendar calendar = new TollerCalendar();
    private final TollerMemory memory = new TollerMemory();
    /** The raid that is on was called by a Bad Omen: it leaves his own day and step as they are. */
    private boolean byOmen;
    /** Where the tolls of this afternoon seem to come from, and where he then rises if there is ground for it (degrees). Not saved: a new side after a break does no harm. */
    private float side = Float.NaN;
    private int looked;
    /** A Bad Omen's countdown: the game time he comes, and its level; 0 for none. */
    private long omenAt;
    private int omenLevel, omenCame;
    /** It lost its Town Hall while he was expected, and has not looked again since. */
    private boolean paused;
    /** So long after its hour an omen still counts in a village that had stopped (ticks). */
    private static final long PAUSE_MOST = 2 * 60 * 20;
    /** He could come here at the last look, but for the day and the place: only then others wait for this village. Not saved. */
    private boolean mayCome;
    /** Grown villagers at the last look. Not saved. */
    private int grownNow;
    /** Nobody here is less than happy before this day. */
    private long spiritsUntil = Long.MIN_VALUE;
    private long omenPaid = Long.MIN_VALUE;
    private boolean handBellGiven, bellGiven;

    TollerVisits(VillageManager village) {
        this.village = village;
    }

    public TollerCalendar calendar() {
        return calendar;
    }

    public TollerMemory memory() {
        return memory;
    }

    /** The side he comes from this time. */
    float side(ServerLevel level) {
        if (Float.isNaN(side)) side = (float) memory.side(level.random.nextDouble());
        return side;
    }

    /** From his first toll at noon until it is decided. */
    public boolean isExpected() {
        return calendar.isTolling() || omenLevel > 0;
    }

    public boolean isByOmen() {
        return byOmen;
    }

    public int omenLevel() {
        return omenLevel;
    }

    int omenTicksLeft(ServerLevel level) {
        return (int) Math.max(0, omenAt - level.getGameTime());
    }

    /** Another omen, or the first; the level of both. */
    int omen(ServerLevel level, int added, int countdown) {
        if (omenLevel == 0) omenAt = level.getGameTime() + countdown;
        omenLevel = Math.min(RaidOmenMath.MAX_LEVEL, omenLevel + added);
        COMING.put(village.getVillageId(), level.dimension());
        dirty();
        return omenLevel;
    }

    public void comesToday(ServerLevel level) {
        calendar.comesOn(village.raids().currentDay(level));
        dirty();
    }

    /** For trying it out: he comes at once, as on a day of his own (his step, his side, the days after it). Null, or why he cannot. */
    @Nullable
    public String comesNow(ServerLevel level) {
        if (!Config.raidsEnabled()) return "raids are switched off: /villager raids on";
        if (level.getDifficulty() == Difficulty.PEACEFUL) return "not on Peaceful";
        if (village.getBellPos() == null || isAsleep(level, village) || village.isDormantOrReconciling()) return "this village has no Town Hall, or is asleep";
        if (TollerRaid.isOn(village)) return "he is here already";
        if (omenLevel > 0) return "a Bad Omen is bringing him already";
        if (village.raids().stage() != RaidManager.Stage.IDLE || village.raids().isChallengeActive()) return "another raid is on in this village, or on its way";
        if (!isFree(level)) return "he is at another village, or on his way to one";
        village.raids().markMayorUsed();
        looked = 0;
        calendar.comesNow(village.raids().currentDay(level));
        dirty();
        return null;
    }

    /** How hard he comes to this village now, by himself. */
    public int stepNow() {
        return calendar.step(grownNow);
    }

    public int grownNow() {
        return grownNow;
    }

    /** A village that is no more. */
    public static void forget(UUID village) {
        COMING.remove(village);
    }

    /** The level of the Bad Omen that brought the raid now on. */
    int omenCame() {
        return omenCame;
    }

    /** The village has no Town Hall any more and stops: he stands in no other village's way ({@link #isAsleep}). */
    void villageStopped() {
        COMING.remove(village.getVillageId());
        if (!isExpected()) return;
        paused = true;
        dirty();
    }

    /** It goes on. Taking the token down for a moment does not send him away; much later, or with him at another village by now, he is not expected any more. */
    private void goesOn(ServerLevel level, long day) {
        paused = false;
        looked = 0;
        boolean free = isFree(level);
        if (calendar.isTolling() && (!free || day > calendar.tollDay() + 1)) {
            calendar.waitsADay(day);
            say(level, ChatFormatting.YELLOW, Tr.c("chat.dynamicvillages.toller.stays_away", "The far bell falls silent. The Toller does not come today."));
        }
        if (omenLevel > 0 && (!free || level.getGameTime() > omenAt + PAUSE_MOST)) {
            omenLevel = 0;
            say(level, ChatFormatting.YELLOW, Tr.c("chat.dynamicvillages.toller.omen.fades", "The Bad Omen fades: the Toller does not come."));
        }
        dirty();
    }

    /** Days nobody lived through. */
    void shift(long days) {
        calendar.shift(days);
        if (spiritsUntil != Long.MIN_VALUE) spiritsUntil += days;
    }

    /** He is at no other village, and on his way to none. */
    boolean isFree(ServerLevel level) {
        for (VillageManager other : VillageManagerRegistry.get(level.getServer()).all()) {
            if (other != village && !isAsleep(level, other) && (TollerRaid.isOn(other) || other.raids().tollerVisits().isExpected())) return false;
        }
        return true;
    }

    /** It has no Town Hall now and does not tick: whatever it waited for, nobody waits for it. */
    private static boolean isAsleep(ServerLevel level, VillageManager other) {
        return VillageManagerRegistry.get(level.getServer()).isVillageInactive(other.getVillageId());
    }

    private void omenRises(ServerLevel level, long day, int grown) {
        if (level.getGameTime() < omenAt || village.isRestoringBuildings()) return;
        // Two omens at once, or one from before he came into the mod: one after the other.
        for (VillageManager other : VillageManagerRegistry.get(level.getServer()).all()) if (other != village && !isAsleep(level, other) && TollerRaid.isOn(other)) return;
        if (level.getDifficulty() == Difficulty.PEACEFUL || !Config.raidsEnabled()) {
            omenLevel = 0;
            say(level, ChatFormatting.YELLOW, Tr.c("chat.dynamicvillages.toller.omen.fades", "The Bad Omen fades: the Toller does not come."));
            dirty();
            return;
        }
        BlockPos bell = village.getBellPos();
        if (looked % 5 == 0 && bell != null) TollerRaid.keepAwake(level, new ChunkPos(bell));
        int step = TollerSteps.omen(calendar.step(grown), omenLevel);
        byOmen = true;
        if (TollerRaid.begin(level, village, step) != null) {
            began(true);
            DynamicVillages.LOGGER.info("[Toller] called by a Bad Omen {}, step {}", omenLevel, step);
            omenCame = omenLevel;
            omenLevel = 0;
            return;
        }
        byOmen = false;
        if (++looked < LOOKS_FOR_WAY) return;
        looked = 0;
        omenLevel = 0;
        say(level, ChatFormatting.YELLOW, Tr.c("chat.dynamicvillages.toller.gave_up", "The Toller found no way into the village and is gone."));
        dirty();
    }

    /** What a win brings into the storage, and three days of high spirits. */
    void rewards(ServerLevel level, long day, int step, boolean nobodyCursed, boolean omen, boolean broken, int wins) {
        boolean inFull = !omen || TollerRewards.omenInFull(omenPaid, day);
        if (omen && inFull) omenPaid = day;
        int size = village.getVillagers().size() + village.getBuildings().size(), guards = 0;
        for (var model : village.getVillagers()) if (model.brain() != null && model.brain().profession() == Profession.GUARD) guards++;
        List<ItemStack> goods = new ArrayList<>(RaidEmeralds.make(village, TollerRewards.emeralds(MayorShop.priceAt(DEFENDER, size, guards), nobodyCursed, inFull)));
        int emeralds = goods.stream().mapToInt(ItemStack::getCount).sum(), apples = TollerRewards.apples(step, inFull);
        if (apples > 0) goods.add(RaidEmeralds.stamp(new ItemStack(Items.GOLDEN_APPLE, apples), village));
        BlockPos at = RaidTrophies.deliver(village, level, goods);
        say(level, ChatFormatting.GREEN, apples == 0 ? Tr.c("chat.dynamicvillages.toller.reward.little", "He left %s emeralds behind. Look in the storage, or at the Town Hall door.", emeralds)
                : apples == 1 ? Tr.c("chat.dynamicvillages.toller.reward.one", "He left %1$s emeralds and a golden apple behind. Look in the storage, or at the Town Hall door.", emeralds)
                : Tr.c("chat.dynamicvillages.toller.reward", "He left %1$s emeralds and %2$s golden apples behind. Look in the storage, or at the Town Hall door.", emeralds, apples), at);
        spiritsUntil = day + TollerRewards.SPIRITS_DAYS + 1;
        say(level, ChatFormatting.GREEN, Tr.c("chat.dynamicvillages.toller.spirits", "The village is in high spirits: everybody stays happy for %s days.", TollerRewards.SPIRITS_DAYS), null);
        if (wins == 1) {
            BlockPos hangs = RaidTrophies.deliver(village, level, List.of(RaidTrophies.tollerBell(1)));
            say(level, ChatFormatting.GOLD, Tr.c("chat.dynamicvillages.raid.trophy", "A trophy for the Town Hall: the %s is waiting for you. Hang it in an item frame there.",
                    ModItems.TOLLER_TROPHY.get().getDescription()), hangs);
        }
        if (broken && !handBellGiven) {
            handBellGiven = true;
            BlockPos lies = RaidTrophies.deliver(village, level, List.of(new ItemStack(ModItems.HAND_BELL.get())));
            say(level, ChatFormatting.GOLD, Tr.c("chat.dynamicvillages.toller.hand_bell", "The village gives you a hand bell. Ring it here and every defender runs to you."), lies);
        }
        dirty();
    }

    /** Raids are off, or the world is Peaceful: he can never be beaten. Whoever he holds comes home, one a second, up out of the ground before the Town Hall, and all he took goes back into storage. */
    private void bringsHome(ServerLevel level) {
        var held = village.raids().tollerHeld();
        BlockPos hall = village.getBellPos();
        if (hall == null || TollerRaid.isOn(village) || !level.isLoaded(hall)) return;
        if (village.raids().tollerGivesAt() == null && village.raids().tollerLoot().canGiveBack(level)) {
            village.raids().tollerGives(hall);
            say(level, ChatFormatting.GREEN, Tr.c("chat.dynamicvillages.toller.goods_home", "The Toller will not come any more. What he took goes back into storage."), hall);
        }
        if (held.size() == 0) return;
        for (var one : List.copyOf(held.all())) {
            for (int look = 0; look < 24; look++) {
                BlockPos at = hall.offset(level.random.nextInt(13) - 6, level.random.nextInt(4) - 2, level.random.nextInt(13) - 6);
                if (!RaidSpawner.standsFree(level, at)) continue;
                if (TollerTaken.bringUp(village, level, one.who, at, false) == TollerTaken.Coming.UP) return;
                break;
            }
        }
    }

    /** Once a village: who meets the Mayor of one without a bell gets one from the Mayor. Not placed, the Mayor is the bell ({@code MayorBellDuty}). */
    public void givesBell(ServerPlayer player) {
        if (bellGiven || !Config.raidsEnabled() || !(village.getLevel() instanceof ServerLevel level) || village.getBellPos() == null) return;
        if (TollerWalk.bellOf(level, village) != null) return;
        bellGiven = true;
        ItemStack bell = RaidEmeralds.stamp(new ItemStack(Items.BELL), village);
        if (!player.getInventory().add(bell)) player.drop(bell, false);
        player.inventoryMenu.broadcastFullState();
        RaidMessages.tell(player, RaidMessages.MARK_WARNING, ChatFormatting.GOLD, Tr.c("chat.dynamicvillages.toller.bell_gift",
                "The Mayor gives you a bell. Hang it in the village: only the village's own bell can finish the Toller."));
        dirty();
    }

    private void keepsSpirits(long day) {
        if (day >= spiritsUntil) return;
        for (var model : village.getVillagers()) {
            if (model.brain() == null || model.puppet() == null || model.puppet().isCursed()) continue;
            if (model.brain().needs().wellbeing < TollerRewards.HAPPY) model.brain().needs().setWellbeing(TollerRewards.HAPPY);
        }
    }

    void ask(ServerLevel level, long day, long clock, int grown, boolean mayComeHere, boolean quiet) {
        grownNow = grown;
        asked(level, day, clock, grown, mayComeHere, quiet);
        if (isExpected()) COMING.put(village.getVillageId(), level.dimension());
        else COMING.remove(village.getVillageId());
    }

    private void asked(ServerLevel level, long day, long clock, int grown, boolean mayComeHere, boolean quiet) {
        if (paused) goesOn(level, day);
        keepsSpirits(day);
        if (!Config.raidsEnabled() || level.getDifficulty() == Difficulty.PEACEFUL) bringsHome(level);
        if (omenLevel > 0) {
            omenRises(level, day, grown);
            return;
        }
        if (calendar.isAwaiting() && !TollerRaid.isOn(village)) {
            // He was here, and is gone without an end (an old save, an error): the usual gap.
            calendar.calledOff(day, level.random.nextDouble());
            dirty();
        }
        // Once he is on his way only Peaceful and the switch call him off: just after loading the village does not know its own hall yet.
        boolean allowed = (mayComeHere || calendar.isTolling()) && Config.raidsEnabled() && level.getDifficulty() != Difficulty.PEACEFUL;
        mayCome = allowed && grown > 0;
        long before = calendar.nextDay();
        boolean raidedBefore = before < 0 && village.raids().hadOldRaids();
        boolean tolling = calendar.isTolling();
        var now = new TollerCalendar.Now(day, clock, isPlayerInside(level), grown, allowed, quiet && !TollerRaid.isOn(village) && isMyTurn(level));
        switch (calendar.ask(now, level.random::nextDouble)) {
            case TOLL -> {
                tollsFarOff(level);
                dirty();
            }
            case RISE -> rises(level, day, grown);
            case NOTHING -> {
                if (tolling && !calendar.isTolling()) say(level, ChatFormatting.YELLOW, Tr.c("chat.dynamicvillages.toller.stays_away", "The far bell falls silent. The Toller does not come today."));
                if (before != calendar.nextDay()) dirty();
                if (raidedBefore && calendar.nextDay() >= 0) {
                    say(level, ChatFormatting.YELLOW, Tr.c("chat.dynamicvillages.toller.instead", "The old raiders come no more. Something worse has heard of this village: listen for a bell, far away, at noon."));
                }
            }
        }
    }

    /** One of him on the whole server. Two villages at the same noon: the one that has waited longer. */
    private boolean isMyTurn(ServerLevel level) {
        for (VillageManager other : VillageManagerRegistry.get(level.getServer()).all()) {
            if (other == village || isAsleep(level, other)) continue;
            if (TollerRaid.isOn(other) || other.raids().tollerVisits().isExpected()) return false;
            if (calendar.isTolling() || !(other.getLevel() instanceof ServerLevel there)) continue;
            TollerVisits its = other.raids().tollerVisits();
            if (!its.mayCome || !its.calendar.isDue()) continue;
            if (TollerSchedule.first(true, calendar.due(), its.isPlayerInside(there), its.calendar.due()) > 0) return false;
        }
        return true;
    }

    /** Inside its border, and not only looking on. */
    private boolean isPlayerInside(ServerLevel level) {
        AABB border = village.borderBounds();
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator() || !player.isAlive()) continue;
            if (border == null ? village.contains(player.blockPosition()) : border.contains(player.getX(), border.minY + 1, player.getZ())) return true;
        }
        return false;
    }

    private void tollsFarOff(ServerLevel level) {
        float side = side(level);
        double near = TollerSchedule.near(calendar.tolled());
        float loud = (float) Mth.lerp(near, FAR_LOUD, NEAR_LOUD);
        for (ServerPlayer player : RaidMessages.playersNear(village, level)) {
            double x = player.getX() + SEEMS_OFF * Mth.sin(side * Mth.DEG_TO_RAD), z = player.getZ() + SEEMS_OFF * Mth.cos(side * Mth.DEG_TO_RAD);
            player.connection.send(new ClientboundSoundPacket(ModSounds.TOLLER_TOLL, SoundSource.HOSTILE, x, player.getEyeY() + 3, z, loud, 0.8F, level.random.nextLong()));
        }
        DynamicVillages.LOGGER.info("[Toller] toll {} from far off", calendar.tolled());
        if (calendar.tolled() == 1) {
            say(level, ChatFormatting.GOLD, calendar.wins() + calendar.losses() == 0
                    ? Tr.c("chat.dynamicvillages.toller.far_toll_first", "A bell tolls, far away. Something is coming to the village, and it will be here at dusk.")
                    : Tr.c("chat.dynamicvillages.toller.far_toll", "A bell tolls, far away. The Toller will be here at dusk."));
        }
    }

    private void rises(ServerLevel level, long day, int grown) {
        if (village.isRestoringBuildings()) return;
        // Everybody may have left since noon: he comes all the same, so his land has to be there.
        BlockPos bell = village.getBellPos();
        if (looked % 5 == 0 && bell != null) TollerRaid.keepAwake(level, new ChunkPos(bell));
        int step = calendar.step(grown);
        byOmen = false;
        if (TollerRaid.begin(level, village, step) != null) {
            began(false);
            DynamicVillages.LOGGER.info("[Toller] comes by himself, step {}", step);
            return;
        }
        if (++looked < LOOKS_FOR_WAY) return;
        looked = 0;
        side = Float.NaN;
        if (RaidMessages.playersNear(village, level).isEmpty()) calendar.waitsADay(day);
        else {
            calendar.calledOff(day, level.random.nextDouble());
            say(level, ChatFormatting.YELLOW, Tr.c("chat.dynamicvillages.toller.gave_up", "The Toller found no way into the village and is gone."));
        }
        DynamicVillages.LOGGER.info("[Toller] found no way into the village, next on day {}", calendar.nextDay());
        dirty();
    }

    /** A raid of his that a Bad Omen or himself brought is on. */
    void began(boolean byOmen) {
        this.byOmen = byOmen;
        if (!byOmen) calendar.risen();
        side = Float.NaN;
        looked = 0;
        dirty();
    }

    /** Won or lost. */
    void decided(ServerLevel level, long day, boolean won, int grown) {
        memory.ends(won);
        calendar.decided(day, won, grown, isHis(), level.random.nextDouble());
        byOmen = false;
        dirty();
    }

    /** Over without either. */
    void calledOff(ServerLevel level, long day) {
        memory.calledOff();
        if (isHis()) calendar.calledOff(day, level.random.nextDouble());
        byOmen = false;
        dirty();
    }

    /** Not a Bad Omen's, and not one of the test command's while his own day is still to come. */
    private boolean isHis() {
        return !byOmen && calendar.isAwaiting();
    }

    private void say(ServerLevel level, ChatFormatting colour, net.minecraft.network.chat.Component words) {
        RaidMessages.important(village, level, RaidMessages.MARK_WARNING, colour, words, null);
    }

    private void say(ServerLevel level, ChatFormatting colour, net.minecraft.network.chat.Component words, BlockPos at) {
        RaidMessages.important(village, level, RaidMessages.MARK_WIN, colour, words, at);
    }

    private void dirty() {
        village.markPersistentDataDirty();
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLongArray("days", calendar.save());
        tag.putIntArray("memory", memory.save());
        tag.putString("hands", memory.saveHands());
        tag.putBoolean("byOmen", byOmen);
        tag.putLong("omenAt", omenAt);
        tag.putInt("omenLevel", omenLevel);
        tag.putInt("omenCame", omenCame);
        tag.putBoolean("paused", paused);
        tag.putLong("spiritsUntil", spiritsUntil);
        tag.putLong("omenPaid", omenPaid);
        tag.putBoolean("handBell", handBellGiven);
        tag.putBoolean("bell", bellGiven);
        return tag;
    }

    void load(CompoundTag tag) {
        calendar.load(tag.getLongArray("days"));
        memory.load(tag.getIntArray("memory"), tag.getString("hands"));
        byOmen = tag.getBoolean("byOmen");
        omenAt = tag.getLong("omenAt");
        omenLevel = tag.getInt("omenLevel");
        omenCame = tag.getInt("omenCame");
        paused = tag.getBoolean("paused");
        if (tag.contains("spiritsUntil")) spiritsUntil = tag.getLong("spiritsUntil");
        if (tag.contains("omenPaid")) omenPaid = tag.getLong("omenPaid");
        handBellGiven = tag.getBoolean("handBell");
        bellGiven = tag.getBoolean("bell");
    }
}
