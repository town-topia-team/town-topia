package com.alex.test.village.claims;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.mojang.logging.LogUtils;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.PlayerList;
import net.neoforged.neoforge.common.util.FakePlayer;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Server-side questions and actions about village claims (plan docs/plans/2026-10-24-village-claims.md). */
public final class VillageClaims {
    private static final Logger LOGGER = LogUtils.getLogger();

    private VillageClaims() {}

    public enum ClaimResult {
        /** The player owns the village now. */
        CLAIMED,
        /** The player already owned it (a second press of Claim): nothing changed. */
        ALREADY_YOURS,
        /** Someone else claimed it first. */
        TAKEN,
        /** Claims are off, or this is no registered village. */
        NOT_CLAIMABLE
    }

    /**
     * Whether the Mayor of this running village shows only its Claim page (round 2): claims on in this world,
     * a village of the registry (not the debug village), and nobody owns it.
     */
    public static boolean showsClaimPage(ServerLevel level, @Nullable VillageManager village) {
        if (village == null || level.getServer() == null) return false;
        VillageManagerRegistry registry = VillageManagerRegistry.get(level.getServer());
        return registry.claimsEnabled()
                && registry.get(village.getVillageId()) == village
                && !village.claim().hasOwner();
    }

    /** The player pressed Claim at the Mayor: the first press owns the village. */
    public static ClaimResult claim(ServerPlayer player, @Nullable VillageManager village) {
        if (player instanceof FakePlayer || !showsClaimPageOrOwned(player.serverLevel(), village)) {
            return ClaimResult.NOT_CLAIMABLE;
        }
        VillageClaim claim = village.claim();
        if (claim.isOwner(player.getUUID())) return ClaimResult.ALREADY_YOURS;
        if (claim.hasOwner()) return ClaimResult.TAKEN;
        // Realms: claiming one town claims every town of it. Never half a realm: an owner elsewhere in it refuses.
        List<VillageManager> towns = realmTowns(player.getServer(), village);
        for (VillageManager town : towns) {
            if (town.claim().hasOwner() && !town.claim().isOwner(player.getUUID())) return ClaimResult.TAKEN;
        }
        for (VillageManager town : towns) {
            if (town.claim().isOwner(player.getUUID())) continue;
            town.setClaimOwner(player.getUUID(), player.getGameProfile().getName());
            com.alex.test.village.names.VillageNames.noteFounded(town);
            town.markPersistentDataDirty();
            LOGGER.info("[Claims] Village {} claimed at the Mayor by {}{}.",
                    town.getVillageId().toString().substring(0, 8), player.getGameProfile().getName(),
                    town == village ? "" : " (with its realm)");
        }
        return ClaimResult.CLAIMED;
    }

    /**
     * Every town of this village's realm, this one first (plan docs/features/economy/2026-12-19-linked-villages.plan.md):
     * owner changes move them all, so a realm always has one owner. Just this village for a realm of one, and for
     * one the registry does not hold.
     */
    public static List<VillageManager> realmTowns(@Nullable MinecraftServer server, VillageManager village) {
        List<VillageManager> towns = new ArrayList<>();
        towns.add(village);
        if (server == null) return towns;
        for (VillageManager town : VillageManagerRegistry.get(server).realmTowns(village.realmId())) {
            if (town != village) towns.add(town);
        }
        return towns;
    }

    /**
     * Realms: the towns a Hand over or Give up of this village moves: this one first, then every other town of its
     * realm held by the same owner. The Land tab lists the same towns (LandView), so the screen and the server agree on
     * when the realm confirm is needed.
     */
    public static List<VillageManager> movingTowns(@Nullable MinecraftServer server, VillageManager village) {
        UUID owner = village.claim().ownerId();
        List<VillageManager> moving = new ArrayList<>();
        for (VillageManager town : realmTowns(server, village)) {
            if (town == village || owner != null && town.claim().isOwner(owner)) moving.add(town);
        }
        return moving;
    }

    /** The {@code name} of a Hand over or Give up packet when the screen's own "Sure? Click again" was clicked. */
    public static final String SCREEN_CONFIRMED = "confirmed";

    /**
     * Owner offline (plan docs/plans/2026-10-25-owner-offline-no-production.md): whether this owned village has its
     * owner or one of its Officers on the server, in any dimension (spectators too). While none is, it rests.
     */
    public static boolean ownerOrOfficerOnline(MinecraftServer server, VillageClaim claim) {
        PlayerList players = server.getPlayerList();
        UUID owner = claim.ownerId();
        if (owner != null && players.getPlayer(owner) != null) return true;
        for (Map.Entry<UUID, VillageClaim.Member> member : claim.members().entrySet()) {
            if (member.getValue().rank() == ClaimRank.OFFICER && players.getPlayer(member.getKey()) != null) return true;
        }
        return false;
    }

    /**
     * Whether this player hears the village's own news (the welcome-back lines): anyone while claims are off or
     * nobody owns it, else the owner, Officers and Friends; a Visitor walking through is not welcomed back.
     */
    public static boolean hearsNews(ServerPlayer player, VillageManager village) {
        return belongsTo(player, village);
    }

    /**
     * Whether this player is one of the village's own people: anyone while claims are off or nobody owns it, else the
     * owner, Officers and Friends. What only its own people may do to it (sell its fame to the Night Peddler, drive
     * him off so he tells raiders, start the rumour, hand its merchant a forged letter) asks this.
     */
    public static boolean belongsTo(ServerPlayer player, VillageManager village) {
        if (player.getServer() == null || !VillageManagerRegistry.get(player.getServer()).claimsEnabled()) return true;
        VillageClaim claim = village.claim();
        if (!claim.hasOwner()) return true;
        ClaimRank rank = claim.rankOf(player.getUUID());
        return rank == ClaimRank.OWNER || rank == ClaimRank.OFFICER || rank == ClaimRank.FRIEND;
    }

    /** As {@link #showsClaimPage}, but an owned village still counts: Claim pressed twice, or by two players at once. */
    private static boolean showsClaimPageOrOwned(ServerLevel level, @Nullable VillageManager village) {
        if (village == null || level.getServer() == null) return false;
        VillageManagerRegistry registry = VillageManagerRegistry.get(level.getServer());
        return registry.claimsEnabled() && registry.get(village.getVillageId()) == village;
    }

    // ---------------------------------------------------------------------
    // People (round 4): only the owner changes the list; nothing is locked by it yet
    // ---------------------------------------------------------------------

    /** What the People page asked for. */
    public enum PeopleAction {
        ADD_NAME, ADD_ONLINE, SET_RANK, REMOVE, HAND_OVER, GIVE_UP;

        @Nullable
        public static PeopleAction byIndex(int index) {
            PeopleAction[] all = values();
            return index >= 0 && index < all.length ? all[index] : null;
        }
    }

    /** How a People change went; the client words it (LandTab). */
    public enum PeopleReply {
        ADDED, RANK_SET, REMOVED, HANDED_OVER, GAVE_UP,
        ALREADY_LISTED, NOT_FOUND, IS_OWNER, FULL, NOT_OWNER, NOT_LISTED, HOSTILE_HEIR,
        /** Rights page (round 9): a switch saved; a switch of Owner or Hostile, which are fixed. */
        RIGHT_SET, RIGHT_FIXED,
        /** Protection page (round 10): a land guard switched. */
        GUARD_SET,
        /** Realms: a first press of Hand over or Give up that moves other towns too; it names them and waits for a second. */
        REALM_HAND_OVER_CONFIRM, REALM_GIVE_UP_CONFIRM;

        public boolean realmConfirm() {
            return this == REALM_HAND_OVER_CONFIRM || this == REALM_GIVE_UP_CONFIRM;
        }

        public boolean success() {
            return ordinal() <= GAVE_UP.ordinal() || this == RIGHT_SET || this == GUARD_SET;
        }

        public static PeopleReply byIndex(int index) {
            PeopleReply[] all = values();
            return index >= 0 && index < all.length ? all[index] : NOT_FOUND;
        }
    }

    /** Whether the player may change this village's people list: its owner only (an Officer may not, plan). */
    public static boolean managesPeople(ServerPlayer player, @Nullable VillageManager village) {
        if (player instanceof FakePlayer || village == null || player.getServer() == null) return false;
        VillageManagerRegistry registry = VillageManagerRegistry.get(player.getServer());
        return registry.get(village.getVillageId()) == village && village.claim().isOwner(player.getUUID());
    }

    /** Lists a player (found online or by name) with this rank; one already listed keeps theirs. */
    public static PeopleReply addPerson(ServerPlayer owner, VillageManager village, UUID id, String name, ClaimRank rank) {
        VillageClaim claim = village.claim();
        if (claim.isOwner(id)) return PeopleReply.IS_OWNER;
        if (claim.members().containsKey(id)) return PeopleReply.ALREADY_LISTED;
        if (claim.isFull()) return PeopleReply.FULL;
        if (!claim.setMember(id, name, rank.isListed() ? rank : ClaimRank.FRIEND)) return PeopleReply.NOT_FOUND;
        changed(owner, village, "listed " + name + " as " + claim.rankOf(id).saveName());
        return PeopleReply.ADDED;
    }

    public static PeopleReply setRank(ServerPlayer owner, VillageManager village, UUID id, ClaimRank rank) {
        VillageClaim claim = village.claim();
        VillageClaim.Member member = claim.members().get(id);
        if (member == null) return PeopleReply.NOT_LISTED;
        if (!rank.isListed()) return PeopleReply.NOT_FOUND;
        if (member.rank() == rank) return PeopleReply.RANK_SET;
        claim.setMember(id, member.name(), rank);
        changed(owner, village, "made " + member.name() + " " + rank.saveName());
        return PeopleReply.RANK_SET;
    }

    public static PeopleReply remove(ServerPlayer owner, VillageManager village, UUID id) {
        VillageClaim.Member member = village.claim().members().get(id);
        if (member == null || !village.claim().removeMember(id)) return PeopleReply.NOT_LISTED;
        changed(owner, village, "took " + member.name() + " off the list");
        return PeopleReply.REMOVED;
    }

    /**
     * The owner hands the village to a listed Officer or Friend; the old owner stays on as an Officer. Realms: every
     * other town this owner holds in the realm goes to the same heir (listed there or not, see
     * {@link VillageClaim#handOverWithRealm}), so the realm keeps one owner.
     */
    public static PeopleReply handOver(ServerPlayer owner, VillageManager village, UUID id) {
        VillageClaim.Member member = village.claim().members().get(id);
        if (member == null) return PeopleReply.NOT_LISTED;
        if (member.rank() == ClaimRank.HOSTILE) return PeopleReply.HOSTILE_HEIR;
        List<VillageManager> moving = movingTowns(owner.getServer(), village);
        if (!village.claim().handOver(id)) return PeopleReply.NOT_LISTED;
        changed(owner, village, "handed the village to " + member.name());
        for (VillageManager town : moving) {
            if (town == village) continue;
            town.claim().handOverWithRealm(id, member.name());
            changed(owner, town, "handed the village to " + member.name() + " with its realm");
        }
        return PeopleReply.HANDED_OVER;
    }

    /** Realms: how long a Hand over or Give up waits for its second press (15 s). */
    public static final int REALM_CONFIRM_TICKS = 300;

    /** A realm's Hand over or Give up pressed once: where, which, to whom, the towns it would move, and until when. */
    private record RealmConfirm(UUID village, PeopleAction action, @Nullable UUID heir, List<UUID> towns, int until) {}

    /** By owner; in memory only, so a restart asks again. */
    private static final Map<UUID, RealmConfirm> REALM_CONFIRMS = new HashMap<>();

    /** The server stopped: the next world counts its ticks from 0 again, so an old press would wait there for long. */
    static void forgetRealmConfirms() { REALM_CONFIRMS.clear(); }

    /**
     * Realms: whether this Hand over or Give up goes ahead now. Exactly one confirm comes first: the screen's own
     * "Sure? Click again" when only this town moves ({@code screenConfirmed}), else this one. With other towns going
     * with it, or a press the screen sent unconfirmed, the first press only names them and waits: the same press again
     * (same town, same heir, the same towns) within {@link #REALM_CONFIRM_TICKS} goes ahead. Null to go ahead; else
     * the names of the other towns that would go with it (none if only this one), and the press is remembered.
     */
    @Nullable
    public static List<String> realmConfirm(ServerPlayer owner, VillageManager village, PeopleAction action,
                                            @Nullable UUID heir, boolean screenConfirmed) {
        List<VillageManager> moving = movingTowns(owner.getServer(), village);
        UUID who = owner.getUUID();
        int now = owner.getServer() == null ? 0 : owner.getServer().getTickCount();
        REALM_CONFIRMS.values().removeIf(waiting -> now > waiting.until());
        List<UUID> ids = new ArrayList<>();
        for (VillageManager town : moving) ids.add(town.getVillageId());
        RealmConfirm armed = REALM_CONFIRMS.remove(who);
        boolean secondPress = armed != null && armed.village().equals(village.getVillageId()) && armed.action() == action
                && Objects.equals(armed.heir(), heir) && armed.towns().equals(ids);
        if (RealmConfirmRule.goesAhead(moving.size(), screenConfirmed, secondPress)) return null;
        REALM_CONFIRMS.put(who, new RealmConfirm(village.getVillageId(), action, heir, List.copyOf(ids),
                now + REALM_CONFIRM_TICKS));
        List<String> names = new ArrayList<>();
        for (VillageManager town : moving) {
            if (town != village) names.add(com.alex.test.village.names.VillageNames.plain(town,
                    com.alex.test.village.names.VillageNames.Form.TITLE));
        }
        return names;
    }

    /**
     * Nobody owns it any more, and nobody is listed: with claims on the Mayor shows the Claim page again. Realms:
     * every other town this owner holds in the realm is given up with it.
     */
    public static PeopleReply giveUp(ServerPlayer owner, VillageManager village) {
        for (VillageManager town : movingTowns(owner.getServer(), village)) {
            town.claim().clearOwner();
            changed(owner, town, town == village ? "gave the village up" : "gave the village up with its realm");
        }
        return PeopleReply.GAVE_UP;
    }

    /** One switch of the rights grid (round 9). Owner and Hostile are fixed; no change still counts as saved. */
    public static PeopleReply setRight(ServerPlayer owner, VillageManager village, ClaimRank rank, ClaimLock.Act act,
                                       boolean on) {
        if (!ClaimRights.switchable(rank, act)) return PeopleReply.RIGHT_FIXED;
        if (village.claim().setRight(rank, act, on)) {
            changed(owner, village, (on ? "let " : "stopped ") + rank.saveName() + " " + act.name().toLowerCase(java.util.Locale.ROOT));
        }
        return PeopleReply.RIGHT_SET;
    }

    /** One land guard on or off (round 10); no change still counts as saved. */
    public static PeopleReply setGuard(ServerPlayer owner, VillageManager village, LandGuard.Kind kind, boolean on) {
        if (village.claim().setGuard(kind, on)) {
            changed(owner, village, "turned the " + kind.saveName() + " guard " + (on ? "on" : "off"));
        }
        return PeopleReply.GUARD_SET;
    }

    private static void changed(ServerPlayer owner, VillageManager village, String what) {
        village.markPersistentDataDirty();
        LOGGER.info("[Claims] Village {}: {} {}.", village.getVillageId().toString().substring(0, 8),
                owner.getGameProfile().getName(), what);
    }
}
