package com.alex.test.village.raid;

import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.StorageBuilding;
import com.alex.test.village.building.StorageContainers;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.function.Predicate;

/**
 * The Raiding Thieves of a village's raid (docs/features/raids/2026-12-22-raiding-thief.plan.md). Kept apart from its
 * fighters on purpose: a thief changes nothing about when the next wave comes, when the raid breaks or what its bar
 * counts. One is either in the world ({@link RaidThief}, steered by {@link ThiefGoal}) or at the camp without a body:
 * before the horn, and whenever the camp lies outside the running part of the world.
 */
final class RaidThieves implements ThiefMaster {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** At the camp, the moment it sets off not drawn yet. */
    private static final long UNDECIDED = -1;
    /** Seconds outside the running world (it stands frozen there) before it counts as gone home. */
    private static final int FROZEN_CHECKS = 5;
    /** Not found in the world for this long: no longer counted. */
    private static final int MISSING_TICKS = 60 * 20;
    /** No room for one at the camp: tried again after this. */
    private static final int RETRY_TICKS = 10 * 20;

    /** One at the camp without a body: the game time it sets off, or {@link #UNDECIDED}, and the trips it has made. */
    private record Resting(long until, int trips) {}

    private final RaidManager raid;
    /** Those in the world, with the seconds each has stood outside the running part of it. */
    private final Map<UUID, Integer> out = new LinkedHashMap<>();
    private final Map<UUID, Long> missingSince = new HashMap<>();
    private final List<Resting> atCamp = new ArrayList<>();
    /** The trips those in the world have made in this raid; none noted is none made. */
    private final Map<UUID, Integer> trips = new HashMap<>();
    /** Those out on a trip: set off, and not home yet. */
    private final Set<UUID> away = new HashSet<>();
    /** The piles taken from in this raid ({@link RaidLoot#pocket}): each is robbed once. */
    private final Set<String> robbed = new HashSet<>();
    private int caught;
    private boolean spottedTold;
    private long retryAt;

    RaidThieves(RaidManager raid) {
        this.raid = raid;
    }

    // -------------------------------------------------------------------------
    // The raid's side
    // -------------------------------------------------------------------------

    /** A new raid brings {@code count} of them. */
    void plan(int count) {
        clear();
        for (int i = 0; i < count; i++) atCamp.add(new Resting(UNDECIDED, 0));
    }

    void clear() {
        out.clear();
        missingSince.clear();
        atCamp.clear();
        trips.clear();
        away.clear();
        robbed.clear();
        caught = 0;
        spottedTold = false;
        retryAt = 0;
    }

    boolean has(Entity entity) {
        return out.containsKey(entity.getUUID());
    }

    /** The ids of those in the world. */
    List<UUID> ids() {
        return new ArrayList<>(out.keySet());
    }

    /** In the world now. */
    int count() {
        return out.size();
    }

    /** This raid has none, in the world or still to come. */
    boolean none() {
        return out.isEmpty() && atCamp.isEmpty();
    }

    int caught() {
        return caught;
    }

    /** One of them is away from the camp: on its way, in a storage room, fighting or running home. */
    boolean anyOut(ServerLevel level) {
        for (UUID id : out.keySet()) {
            if (level.getEntity(id) instanceof RaidThief thief && thief.isAlive() && thief.mood() != ThiefMood.WAITING) return true;
        }
        return false;
    }

    /** Once a second while the raid is fought. {@code attacking}: not yet running home; {@code near}: a player is about. */
    void tick(ServerLevel level, long now, boolean attacking, boolean near) {
        for (UUID id : ids()) {
            Entity entity = level.getEntity(id);
            if (entity == null) {
                if (now - missingSince.computeIfAbsent(id, k -> now) >= MISSING_TICKS) {
                    // Its body leaves by itself once that part of the world loads again; it comes anew from the camp.
                    if (attacking) rest(id, now + ThiefMath.restTicks(ThreadLocalRandom.current()));
                    else forget(id);
                }
                continue;
            }
            missingSince.remove(id);
            if (!(entity instanceof RaidThief thief) || !thief.isAlive() || thief.isRemoved()) {
                forget(id);
            } else if (level.isPositionEntityTicking(thief.blockPosition())) {
                out.put(id, 0);
            } else if (out.merge(id, 1, Integer::sum) >= FROZEN_CHECKS && thief.mood() != ThiefMood.STUFFING) {
                // Never out of a storage room with a full bag, though: that one waits until somebody is near again.
                slipHome(level, thief, now, attacking);
            }
        }
        if (attacking && near) sendOut(level, now);
    }

    /** Gives those at the camp a body: by the fire when it can be seen, else at the edge of the running world as they set off. */
    private void sendOut(ServerLevel level, long now) {
        if (atCamp.isEmpty()) return;
        for (int i = 0; i < atCamp.size(); i++) {
            if (atCamp.get(i).until() == UNDECIDED) {
                atCamp.set(i, new Resting(now + ThiefMath.setOffTicks(ThreadLocalRandom.current()), atCamp.get(i).trips()));
                raid.markDirty();
            }
        }
        if (now < retryAt) return;
        BlockPos camp = raid.campCentre();
        // A Bad Omen raid has no camp to wait at: each turns up only as it sets off, and only for something to steal.
        boolean seen = !raid.omenRaid() && camp != null && level.isPositionEntityTicking(camp);
        if (raid.omenRaid() && atCamp.stream().anyMatch(at -> now >= at.until()) && !anythingToRob(level)) {
            retryAt = now + RETRY_TICKS;
            return;
        }
        for (int i = atCamp.size() - 1; i >= 0; i--) {
            Resting next = atCamp.get(i);
            if (!seen && now < next.until()) continue;
            if (!spawn(level, next)) {
                retryAt = now + RETRY_TICKS;
                return;
            }
            atCamp.remove(i);
            raid.markDirty();
        }
    }

    private boolean spawn(ServerLevel level, Resting next) {
        RaidThief thief = raid.createThief(level);
        if (thief == null) return false;
        long setOffAt = next.until();
        thief.setOffAt(setOffAt);
        // Noted first: the raid is asked about it as it joins the world.
        out.put(thief.getUUID(), 0);
        if (RaidSpawner.addToWorld(level, thief)) {
            if (next.trips() > 0) trips.put(thief.getUUID(), next.trips());
            LOGGER.info("[RaidThief] a thief is at {}, sets off in {} s", thief.blockPosition().toShortString(),
                    Math.max(0, setOffAt - level.getGameTime()) / 20);
            return true;
        }
        out.remove(thief.getUUID());
        return false;
    }

    /** Test command: all of them set off now, one of them brought along if this raid has none. False: none does. */
    boolean sendAllNow(ServerLevel level) {
        long now = level.getGameTime();
        if (out.isEmpty() && atCamp.isEmpty()) atCamp.add(new Resting(now, 0));
        atCamp.replaceAll(at -> new Resting(now, 0));
        trips.clear();
        retryAt = 0;
        sendOut(level, now);
        for (UUID id : out.keySet()) {
            if (level.getEntity(id) instanceof RaidThief thief) thief.setOffAt(now);
        }
        return anyOut(level) || !out.isEmpty() && anythingToRob(level);
    }

    /** Out of the running world it stands frozen, unseen by anyone: it got home from there, and comes again from there. */
    private void slipHome(ServerLevel level, RaidThief thief, long now, boolean attacking) {
        boolean waited = thief.mood() == ThiefMood.WAITING;
        emptyBag(level, thief);
        if (attacking) {
            if (waited) rest(thief.getUUID(), Math.max(now, thief.setOffAt()));
            else rest(thief.getUUID(), now + ThiefMath.restTicks(ThreadLocalRandom.current()));
        } else {
            forget(thief.getUUID());
            if (!waited) raid.noteThiefAway();
        }
        thief.discard();
    }

    /** Nobody has been near for a while: all of them back to the camp, to come again with the next horn. */
    void backToCamp(ServerLevel level) {
        List<Resting> again = new ArrayList<>();
        for (Resting at : atCamp) again.add(new Resting(UNDECIDED, at.trips()));
        for (UUID id : ids()) {
            int made = tripsMade(id);
            if (made < ThiefMath.TRIPS) again.add(new Resting(UNDECIDED, made));
            // One in an unloaded part of the world counts too: that body is sent away once it is loaded again.
            if (level.getEntity(id) instanceof RaidThief thief && thief.isAlive()) {
                // One still at a chest never got out of the storage room with it.
                if (thief.mood() == ThiefMood.STUFFING) RaidLoot.giveBack(level, thief);
                else emptyBag(level, thief);
                thief.discard();
            }
        }
        out.clear();
        missingSince.clear();
        trips.clear();
        away.clear();
        atCamp.clear();
        atCamp.addAll(again);
    }

    /** The raid is over: they leave the world, with what is in their bags ({@code keepLoot}) or without. */
    void discardAll(ServerLevel level, boolean keepLoot) {
        for (UUID id : ids()) {
            if (!(level.getEntity(id) instanceof RaidThief thief) || !thief.isAlive()) continue;
            // One still at a chest never got out of the storage room with it.
            if (keepLoot && thief.mood() != ThiefMood.STUFFING) {
                double worth = RaidLoot.carriedValue(thief, level);
                raid.noteStolen(RaidLoot.stash(level, thief, raid.warChest()), worth);
            } else RaidLoot.giveBack(level, thief);
            thief.discard();
        }
        out.clear();
        missingSince.clear();
        trips.clear();
        away.clear();
        atCamp.clear();
    }

    /** With the one it is on now. */
    private int tripsMade(UUID id) {
        return trips.getOrDefault(id, 0) + (away.contains(id) ? 1 : 0);
    }

    /** Its body leaves the world: it comes again at {@code until}, if it has a trip left. */
    private void rest(UUID id, long until) {
        int done = tripsMade(id);
        forget(id);
        if (done < ThiefMath.TRIPS) atCamp.add(new Resting(until, done));
    }

    private void forget(UUID id) {
        trips.remove(id);
        away.remove(id);
        out.remove(id);
        missingSince.remove(id);
        raid.markDirty();
    }

    // -------------------------------------------------------------------------
    // The thief's side
    // -------------------------------------------------------------------------

    @Override
    public VillageManager village() {
        return raid.village();
    }

    @Override
    public boolean isRetreating() {
        return raid.isRetreating();
    }

    @Override
    @Nullable
    public BlockPos homeOf(RaidThief thief) {
        return raid.campCentre();
    }

    /** A Bad Omen raid. */
    @Override
    public boolean hasNoCamp() {
        return raid.omenRaid();
    }

    @Override
    public boolean isCarrying(RaidThief thief) {
        return RaidLoot.isCarrying(thief);
    }

    @Override
    public boolean isFull(RaidThief thief) {
        return RaidLoot.stacks(thief) >= ThiefMath.BAG_STACKS;
    }

    /**
     * It is back at the fire: the bag goes into the war chest. True: it is gone, for good when the raid is over; in a Bad
     * Omen raid, which has no camp to rest at, until its next trip. A trip counts here, once it is over.
     */
    @Override
    public boolean home(ServerLevel level, RaidThief thief) {
        emptyBag(level, thief);
        if (!raid.isRetreating()) {
            long again = level.getGameTime() + ThiefMath.restTicks(ThreadLocalRandom.current());
            if (raid.omenRaid()) {
                rest(thief.getUUID(), again);
                thief.discard();
                return true;
            }
            if (away.remove(thief.getUUID())) trips.merge(thief.getUUID(), 1, Integer::sum);
            raid.markDirty();
            thief.setOffAt(again);
            return false;
        }
        forget(thief.getUUID());
        raid.noteThiefAway();
        thief.discard();
        return true;
    }

    /** It leaves the camp on a trip (or is on one already). */
    @Override
    public void setsOff(RaidThief thief) {
        if (out.containsKey(thief.getUUID()) && away.add(thief.getUUID())) raid.markDirty();
    }

    /** It has made all its trips: it stays at the camp for the rest of the raid. */
    @Override
    public boolean isDone(RaidThief thief) {
        return trips.getOrDefault(thief.getUUID(), 0) >= ThiefMath.TRIPS;
    }

    /** The raid is over while it sat at the fire: it goes with the camp, and got away with nothing. */
    @Override
    public boolean leaveCamp(RaidThief thief) {
        forget(thief.getUUID());
        thief.discard();
        return true;
    }

    private void emptyBag(ServerLevel level, RaidThief thief) {
        if (!RaidLoot.isCarrying(thief)) return;
        Component what = RaidLoot.describeText(RaidLoot.carried(thief, level));
        double worth = RaidLoot.carriedValue(thief, level);
        int stacks = RaidLoot.stash(level, thief, raid.warChest());
        thief.setFullBag(false);
        raid.noteStolen(stacks, worth);
        RaidMessages.important(raid.village(), level, RaidMessages.MARK_WARNING, ChatFormatting.YELLOW,
                raid.omenRaid() ? Tr.c("chat.dynamicvillages.raid.thief_escaped_omen", "A raiding thief got away with %s", what)
                        : Tr.c("chat.dynamicvillages.raid.thief_escaped", "A raiding thief got away to the camp with %s", what),
                raid.omenRaid() ? thief.blockPosition() : raid.campCentre());
        LOGGER.info("[RaidThief] got home with {} stack(s)", stacks);
    }

    /** Found out on its way: the village hears of it. */
    @Override
    public void noteSpotted(ServerLevel level, RaidThief thief) {
        Component text = Tr.c("chat.dynamicvillages.raid.thief_spotted", "A raiding thief was spotted sneaking around!");
        if (spottedTold) {
            RaidMessages.detail(raid.village(), level, RaidMessages.MARK_ATTACK, ChatFormatting.RED, text, thief.blockPosition());
            return;
        }
        spottedTold = true;
        raid.markDirty();
        RaidMessages.important(raid.village(), level, RaidMessages.MARK_ATTACK, ChatFormatting.RED, text, thief.blockPosition());
    }

    /** Disturbed at a container with something in the bag already. */
    @Override
    public void noteRuns(ServerLevel level, RaidThief thief) {
        Component what = RaidLoot.describeText(RaidLoot.carried(thief, level));
        RaidMessages.important(raid.village(), level, RaidMessages.MARK_ATTACK, ChatFormatting.RED,
                raid.omenRaid() ? Tr.c("chat.dynamicvillages.raid.thief_runs_omen",
                        "A raiding thief is running off with %s! Stop the thief before it gets away.", what)
                        : Tr.c("chat.dynamicvillages.raid.thief_runs",
                        "A raiding thief is running off with %s! Stop the thief on the way to the camp.", what),
                thief.blockPosition());
    }

    /** One of them died: what it carried goes back where it was. False: not one of this raid's thieves. */
    boolean onDeath(ServerLevel level, Mob dead) {
        if (out.remove(dead.getUUID()) == null) return false;
        missingSince.remove(dead.getUUID());
        trips.remove(dead.getUUID());
        away.remove(dead.getUUID());
        caught++;
        int back = RaidLoot.isCarrying(dead) ? RaidLoot.giveBack(level, dead) : 0;
        Component text = back == 0 ? Tr.c("chat.dynamicvillages.raid.thief_beaten", "A raiding thief was beaten")
                : back == 1 ? Tr.c("chat.dynamicvillages.raid.thief_caught_one",
                        "A raiding thief was caught: %s stack went back to storage", back)
                : Tr.c("chat.dynamicvillages.raid.thief_caught",
                        "A raiding thief was caught: %s stacks went back to storage", back);
        RaidMessages.important(raid.village(), level, RaidMessages.MARK_WIN, ChatFormatting.GREEN, text, dead.blockPosition());
        raid.markDirty();
        return true;
    }

    /**
     * What {@code thief} should rob next: the nearest storage room with something worth taking (food only in a hungry raid), those with nobody inside first; in it the nearest container. Never one another thief is
     * after, or one {@code skip} says no to. Null when there is nothing.
     */
    @Override
    @Nullable
    public Aim pick(ServerLevel level, RaidThief thief, Predicate<BlockPos> skip) {
        if (hasEnough(level)) return null;
        record Room(Building building, boolean busy, double distance) {}
        List<Room> rooms = new ArrayList<>();
        for (Building building : raid.village().getBuildings()) {
            if (!building.isValid() || !(building instanceof StorageBuilding) || building.getDoorPos() == null || skip.test(building.getDoorPos())
                    || !level.isPositionEntityTicking(building.getDoorPos())) continue;
            boolean busy = !level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class, building.roomBox(),
                    ThiefGoal::couldNotice).isEmpty();
            rooms.add(new Room(building, busy, building.getDoorPos().distToCenterSqr(thief.position())));
        }
        rooms.sort(Comparator.comparing(Room::busy).thenComparingDouble(Room::distance));
        for (Room room : rooms) {
            Aim aim = pickIn(level, thief, room.building(), skip);
            if (aim != null) return aim;
        }
        return null;
    }

    /** The nearest container in {@code room} with something worth taking; null when there is none (left). */
    @Override
    @Nullable
    public Aim pickIn(ServerLevel level, RaidThief thief, Building room, Predicate<BlockPos> skip) {
        if (hasEnough(level)) return null;
        List<BlockPos> chests = new ArrayList<>(room.getFunctionalBlocks());
        chests.sort(Comparator.comparingDouble(pos -> pos.distToCenterSqr(thief.position())));
        for (BlockPos pos : chests) {
            if (!skip.test(pos) && !isTaken(level, thief, pos) && canStandBy(room, pos) && holdsLoot(level, pos)) {
                return new Aim(room, pos.immutable());
            }
        }
        return null;
    }

    /**
     * A floor tile of the room from which it gets a hand into the container: not one five high up a stack. The far half of
     * a double chest may lie two tiles off, or round a corner.
     */
    static boolean canStandBy(Building room, BlockPos chest) {
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int up = -3; up <= 2; up++) {
                    if (ThiefMath.reaches(dx, 0.5 - up, dz) && room.getNavMeshBlocks().contains(chest.offset(dx, up, dz))) return true;
                }
            }
        }
        return false;
    }

    /** Some storage room still holds something worth taking that no thief is after yet. */
    private boolean anythingToRob(ServerLevel level) {
        if (hasEnough(level)) return false;
        for (Building building : raid.village().getBuildings()) {
            if (!building.isValid() || !(building instanceof StorageBuilding) || building.getDoorPos() == null
                    || !level.isPositionEntityTicking(building.getDoorPos())) continue;
            for (BlockPos pos : building.getFunctionalBlocks()) {
                if (!isTaken(level, null, pos) && canStandBy(building, pos) && holdsLoot(level, pos)) return true;
            }
        }
        return false;
    }

    @Override
    public boolean worthRobbing(ServerLevel level, BlockPos pos) {
        return !hasEnough(level) && holdsLoot(level, pos);
    }

    private boolean holdsLoot(ServerLevel level, BlockPos pos) {
        return RaidLoot.hasPile(level, pos, raid.hungry(), robbed);
    }

    /** The next pile of the container at {@code pos} goes in {@code thief}'s bag. False: there was none for it. */
    @Override
    public boolean pocket(ServerLevel level, RaidThief thief, BlockPos pos) {
        double left = lootLeft(level);
        if (left <= 0 || !RaidLoot.pocket(level, thief, pos, raid.hungry(), left, robbed)) return false;
        raid.markDirty();
        return true;
    }

    /** The raid has carried off its share of the village's wealth, with what is in the bags now. */
    private boolean hasEnough(ServerLevel level) {
        return lootLeft(level) <= 0;
    }

    /** What is in a bag comes off only while it is there: a thief caught makes room for the next. */
    private double lootLeft(ServerLevel level) {
        double left = raid.lootLeft();
        for (UUID id : out.keySet()) {
            if (level.getEntity(id) instanceof RaidThief thief && thief.isAlive()) left -= RaidLoot.carriedValue(thief, level);
        }
        return left;
    }

    /** A thief other than {@code thief} is after the container at {@code pos}, or its other half. */
    private boolean isTaken(ServerLevel level, @Nullable RaidThief thief, BlockPos pos) {
        if (out.size() < (thief == null ? 1 : 2)) return false;
        BlockPos pair = StorageContainers.pairedChestPos(level, pos);
        for (UUID id : out.keySet()) {
            if (thief != null && id.equals(thief.getUUID()) || !(level.getEntity(id) instanceof RaidThief other)) continue;
            BlockPos theirs = other.aimedAt();
            if (theirs != null && (theirs.equals(pos) || theirs.equals(pair))) return true;
        }
        return false;
    }

    // -------------------------------------------------------------------------
    // Saving
    // -------------------------------------------------------------------------

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        ListTag ids = new ListTag();
        for (UUID id : out.keySet()) {
            CompoundTag entry = new CompoundTag();
            entry.putUUID("id", id);
            entry.putInt("trips", trips.getOrDefault(id, 0));
            entry.putBoolean("away", away.contains(id));
            ids.add(entry);
        }
        tag.put("out", ids);
        tag.putLongArray("atCamp", atCamp.stream().mapToLong(Resting::until).toArray());
        tag.putIntArray("atCampTrips", atCamp.stream().mapToInt(Resting::trips).toArray());
        ListTag piles = new ListTag();
        for (String pile : robbed) piles.add(StringTag.valueOf(pile));
        tag.put("robbed", piles);
        tag.putInt("caught", caught);
        tag.putBoolean("spottedTold", spottedTold);
        return tag;
    }

    void load(CompoundTag tag) {
        clear();
        ListTag ids = tag.getList("out", Tag.TAG_COMPOUND);
        for (int i = 0; i < ids.size(); i++) {
            if (!ids.getCompound(i).hasUUID("id")) continue;
            out.put(ids.getCompound(i).getUUID("id"), 0);
            trips.put(ids.getCompound(i).getUUID("id"), ids.getCompound(i).getInt("trips"));
            if (ids.getCompound(i).getBoolean("away")) away.add(ids.getCompound(i).getUUID("id"));
        }
        long[] until = tag.getLongArray("atCamp");
        int[] made = tag.getIntArray("atCampTrips");
        for (int i = 0; i < until.length; i++) atCamp.add(new Resting(until[i], i < made.length ? made[i] : 0));
        ListTag piles = tag.getList("robbed", Tag.TAG_STRING);
        for (int i = 0; i < piles.size(); i++) robbed.add(piles.getString(i));
        caught = tag.getInt("caught");
        spottedTold = tag.getBoolean("spottedTold");
    }

    /** For {@code /vtest raid status}. */
    String status(ServerLevel level) {
        StringBuilder text = new StringBuilder().append(out.size()).append(" out, ").append(atCamp.size()).append(" at camp, ")
                .append(caught).append(" caught");
        for (UUID id : out.keySet()) {
            if (level != null && level.getEntity(id) instanceof RaidThief thief) {
                text.append(" [").append(thief.mood()).append(" at ").append(thief.blockPosition().toShortString())
                        .append(", ").append(RaidLoot.stacks(thief)).append(" stacks, ").append(trips.getOrDefault(id, 0)).append(" trips made]");
            }
        }
        return text.toString();
    }
}
