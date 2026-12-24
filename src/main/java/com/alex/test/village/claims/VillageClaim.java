package com.alex.test.village.claims;

import com.alex.test.util.LegacyNbt;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import javax.annotation.Nullable;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Who owns a village (village claims, docs/plans/2026-10-24-village-claims.md). The player who hung the Town Hall
 * token that founded it, or one an operator named; none for a village that founded itself (vanilla takeover) or
 * one from before claims. Saved with the village, so it stays when the token moves or the village pauses.
 * Round 4 adds the people the owner listed (Officer, Friend, Hostile). Round 5 locks the land by it ({@link ClaimLock}):
 * every change here tells the games again ({@code ClaimLock.markDirty}).
 * Round 9 adds the rights grid ({@link ClaimRights}): which ranks may do what here, switched by the owner.
 * Round 10 adds the land guards ({@link LandGuard}): explosions, fire, endermen, each on unless the owner says no.
 */
public final class VillageClaim {

    private static final String TAG_OWNER = "owner";
    private static final String TAG_OWNER_NAME = "ownerName";
    private static final String TAG_MEMBERS = "members";
    private static final String TAG_ID = "id";
    private static final String TAG_NAME = "name";
    private static final String TAG_RANK = "rank";
    private static final String TAG_RIGHTS = "rights";
    private static final String TAG_GUARDS_OFF = "guardsOff";
    /** The realm this village was founded into with a Charter; absent = a realm of one (its own ID). */
    private static final String TAG_REALM = "realm";
    private static final String TAG_LOCK_RADIUS = "lockRadius";
    /** A list longer than this is refused, so the Mayor's opening data stays small. */
    public static final int MAX_MEMBERS = 64;

    /** A listed player: their name when last seen and the rank the owner gave them. */
    public record Member(String name, ClaimRank rank) {}

    @Nullable private UUID ownerId;
    /** The owner's name when last seen, so screens can name an owner who is offline. */
    private String ownerName = "";
    /** Listed players in the order they were added; never the owner, never a Visitor or Owner rank. */
    private final Map<UUID, Member> members = new LinkedHashMap<>();
    /** Which ranks may do what here (round 9); back to the defaults when nobody owns the village. */
    private ClaimRights rights = ClaimRights.defaults();
    /** The land guards the owner switched off (bit = {@link LandGuard.Kind} ordinal, round 10); 0 = all on. */
    private int guardsOff;
    /**
     * The realm (plan docs/features/economy/2026-12-19-linked-villages.plan.md): set once, when a Charter founds
     * the village, and never changed after, since every stamped item in the village carries it. Null = the
     * village's own ID. Not an owner fact: {@link #clearOwner} keeps it, and it is saved with or without an owner.
     */
    @Nullable private UUID realmId;

    /** The realm this village was founded into; null for a realm of one (use {@code VillageManager.realmId()}). */
    @Nullable
    public UUID foundedRealm() {
        return realmId;
    }

    /** Only at founding, before anything is stamped: a realm ID never changes on a village that has stock. */
    public void setFoundedRealm(@Nullable UUID realm) {
        realmId = realm;
    }

    /**
     * How many chunks each way round the Town Hall the lock reaches, fixed when the village first got an owner and
     * only ever lowered after (a smaller border, a later owner); -1 = not fixed yet (older saves, a village never
     * owned): the border, at most the standard size. Growing the border never widens the lock, so a neighbour's house
     * in the new ring stays theirs. Kept when the owner gives the village up: else giving up and claiming again
     * would widen it.
     */
    private int lockRadius = -1;

    public boolean hasOwner() {
        return ownerId != null;
    }

    @Nullable
    public UUID ownerId() {
        return ownerId;
    }

    public String ownerName() {
        return ownerName;
    }

    public boolean isOwner(UUID playerId) {
        return playerId.equals(ownerId);
    }

    /** See {@link #lockRadius}; -1 when not fixed yet. */
    public int lockRadius() {
        return lockRadius;
    }

    public void setLockRadius(int chunks) {
        if (chunks == lockRadius) return;
        lockRadius = chunks;
        ClaimLock.markDirty();
    }

    public void setOwner(UUID playerId, String name) {
        ownerId = playerId;
        ownerName = name == null ? "" : name;
        members.remove(playerId);
        ClaimLock.markDirty();
    }

    /**
     * No owner, and so nobody listed either: whoever claims it next starts with an empty list. The lock's size stays
     * ({@link #lockRadius}).
     */
    public void clearOwner() {
        ownerId = null;
        ownerName = "";
        members.clear();
        rights = ClaimRights.defaults();
        guardsOff = 0;
        ClaimLock.markDirty();
    }

    /** The player's rank here: Owner, their listed rank, or Visitor. */
    public ClaimRank rankOf(UUID playerId) {
        if (isOwner(playerId)) return ClaimRank.OWNER;
        Member member = members.get(playerId);
        return member != null ? member.rank() : ClaimRank.VISITOR;
    }

    public Map<UUID, Member> members() {
        return Collections.unmodifiableMap(members);
    }

    /** Whether this player may do this here, by their rank and this village's rights grid (round 9). */
    public boolean allows(UUID playerId, ClaimLock.Act act) {
        return rights.allows(rankOf(playerId), act);
    }

    /** Everything this player may not do here, as a mask over act ordinals. */
    public int refusedActs(UUID playerId) {
        return rights.refusedActs(rankOf(playerId));
    }

    /** A copy of the grid, for the Land tab. */
    public ClaimRights rights() {
        return rights.copy();
    }

    /** Whether this land guard is on here (round 10): on unless the owner switched it off. */
    public boolean guards(LandGuard.Kind kind) {
        return (guardsOff & 1 << kind.ordinal()) == 0;
    }

    /** The guards switched off, for the Land tab (bit = kind ordinal). */
    public int guardsOff() {
        return guardsOff;
    }

    /** Switches one land guard; false when nobody owns the village or nothing changes. */
    public boolean setGuard(LandGuard.Kind kind, boolean on) {
        if (ownerId == null || guards(kind) == on) return false;
        guardsOff ^= 1 << kind.ordinal();
        return true;
    }

    /** Switches one cell of the grid; false for a fixed rank (Owner, Hostile) or no change. */
    public boolean setRight(ClaimRank rank, ClaimLock.Act act, boolean on) {
        if (ownerId == null || !rights.set(rank, act, on)) return false;
        ClaimLock.markDirty();
        return true;
    }

    public boolean isFull() {
        return members.size() >= MAX_MEMBERS;
    }

    /**
     * Lists the player with this rank, or changes the rank of one already listed. Refused (false) for the owner,
     * a rank no one can be given (Owner, Visitor), a new name on a full list, or when nothing would change.
     */
    public boolean setMember(UUID playerId, String name, ClaimRank rank) {
        if (ownerId == null || isOwner(playerId) || !rank.isListed()) return false;
        Member old = members.get(playerId);
        if (old == null && isFull()) return false;
        String keptName = name == null || name.isEmpty() ? old != null ? old.name() : "" : name;
        if (old != null && old.rank() == rank && old.name().equals(keptName)) return false;
        members.put(playerId, new Member(keptName, rank));
        ClaimLock.markDirty();
        return true;
    }

    public boolean removeMember(UUID playerId) {
        if (members.remove(playerId) == null) return false;
        ClaimLock.markDirty();
        return true;
    }

    /**
     * The owner hands the village to a listed Officer or Friend: they become the owner, the old owner an Officer.
     * False when that player is not listed, or is Hostile.
     */
    public boolean handOver(UUID newOwnerId) {
        Member member = members.get(newOwnerId);
        if (ownerId == null || member == null || member.rank() == ClaimRank.HOSTILE) return false;
        UUID oldOwner = ownerId;
        String oldName = ownerName;
        members.remove(newOwnerId);
        ownerId = newOwnerId;
        ownerName = member.name();
        members.put(oldOwner, new Member(oldName, ClaimRank.OFFICER));
        ClaimLock.markDirty();
        return true;
    }

    /**
     * Realms: this town moves to {@code newOwnerId} along with the town where the hand-over was pressed, so the
     * heir need not be listed here (a Hostile listing here is dropped: they own it now). The old owner stays on as
     * an Officer when the list has room; the town moves even when it has none.
     */
    public void handOverWithRealm(UUID newOwnerId, String newOwnerName) {
        UUID oldOwner = ownerId;
        String oldName = ownerName;
        members.remove(newOwnerId);
        ownerId = newOwnerId;
        ownerName = newOwnerName == null ? "" : newOwnerName;
        if (oldOwner != null && !oldOwner.equals(newOwnerId) && (members.containsKey(oldOwner) || !isFull())) {
            members.put(oldOwner, new Member(oldName, ClaimRank.OFFICER));
        }
        ClaimLock.markDirty();
    }

    /** The player played under another name: true when a saved name (owner or listed) changed. */
    public boolean renamePlayer(UUID playerId, String name) {
        if (name == null) return false;
        boolean changed = false;
        if (isOwner(playerId) && !name.equals(ownerName)) {
            ownerName = name;
            changed = true;
        }
        Member member = members.get(playerId);
        if (member != null && !name.equals(member.name())) {
            members.put(playerId, new Member(name, member.rank()));
            changed = true;
        }
        if (changed) ClaimLock.markDirty();
        return changed;
    }

    /**
     * A saved claim (an older save) of an owned village whose lock has no size yet gets this one, before its border
     * is grown at load (the old generated villages, 6 to 9 chunks): the ring it grows into stays unlocked.
     */
    public static void fixLockInSave(CompoundTag tag, int chunks) {
        if (LegacyNbt.hasUUID(tag, TAG_OWNER) && !LegacyNbt.contains(tag, TAG_LOCK_RADIUS, Tag.TAG_INT)) tag.putInt(TAG_LOCK_RADIUS, chunks);
    }

    /** Empty when nobody owns the village and it is a realm of one, so older saves and unowned villages write nothing (but a lock size, once fixed). */
    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        // The realm stays when nobody owns the village (given up): its stock still carries it.
        if (realmId != null) LegacyNbt.putUUID(tag, TAG_REALM, realmId);
        if (ownerId != null) {
            LegacyNbt.putUUID(tag, TAG_OWNER, ownerId);
            tag.putString(TAG_OWNER_NAME, ownerName);
            if (!members.isEmpty()) {
                ListTag list = new ListTag();
                for (Map.Entry<UUID, Member> entry : members.entrySet()) {
                    CompoundTag one = new CompoundTag();
                    LegacyNbt.putUUID(one, TAG_ID, entry.getKey());
                    one.putString(TAG_NAME, entry.getValue().name());
                    one.putString(TAG_RANK, entry.getValue().rank().saveName());
                    list.add(one);
                }
                tag.put(TAG_MEMBERS, list);
            }
            if (!rights.isDefault()) tag.put(TAG_RIGHTS, rights.save());
            if (guardsOff != 0) {
                ListTag off = new ListTag();
                for (LandGuard.Kind kind : LandGuard.Kind.values()) {
                    if (!guards(kind)) off.add(net.minecraft.nbt.StringTag.valueOf(kind.saveName()));
                }
                tag.put(TAG_GUARDS_OFF, off);
            }
        }
        // Also with nobody owning it: a village given up keeps its lock's size for whoever claims it next.
        if (lockRadius >= 0) tag.putInt(TAG_LOCK_RADIUS, lockRadius);
        return tag;
    }

    public void load(@Nullable CompoundTag tag) {
        clearOwner();
        realmId = tag != null && LegacyNbt.hasUUID(tag, TAG_REALM) ? LegacyNbt.getUUID(tag, TAG_REALM) : null;
        lockRadius = -1;
        if (tag != null && LegacyNbt.contains(tag, TAG_LOCK_RADIUS, Tag.TAG_INT)) lockRadius = Math.max(0, tag.getIntOr(TAG_LOCK_RADIUS, 0));
        if (tag == null || !LegacyNbt.hasUUID(tag, TAG_OWNER)) return;
        setOwner(LegacyNbt.getUUID(tag, TAG_OWNER), tag.getStringOr(TAG_OWNER_NAME, ""));
        ListTag list = LegacyNbt.list(tag, TAG_MEMBERS, Tag.TAG_COMPOUND);
        for (int i = 0; i < list.size() && members.size() < MAX_MEMBERS; i++) {
            CompoundTag one = list.getCompoundOrEmpty(i);
            if (!LegacyNbt.hasUUID(one, TAG_ID)) continue;
            UUID id = LegacyNbt.getUUID(one, TAG_ID);
            ClaimRank rank = ClaimRank.bySaveName(one.getStringOr(TAG_RANK, ""));
            if (isOwner(id) || !rank.isListed()) continue;
            members.put(id, new Member(one.getStringOr(TAG_NAME, ""), rank));
        }
        if (LegacyNbt.contains(tag, TAG_RIGHTS, Tag.TAG_COMPOUND)) rights = ClaimRights.load(tag.getCompoundOrEmpty(TAG_RIGHTS));
        ListTag off = LegacyNbt.list(tag, TAG_GUARDS_OFF, Tag.TAG_STRING);
        for (int i = 0; i < off.size(); i++) {
            for (LandGuard.Kind kind : LandGuard.Kind.values()) {
                if (kind.saveName().equals(off.getStringOr(i, ""))) guardsOff |= 1 << kind.ordinal();
            }
        }
    }
}
