package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.town.MayorStatsSnapshot;
import com.alex.test.town.TradeOfferEntry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * Server-backed menu for the Mayor's town ledger and shop.
 *
 * <p>The ledger half is read-only. The shop half holds no slots either — a
 * purchase is a payload, not a slot drag — but its rows do change while the
 * screen is open, so {@link #snapshot} is replaced wholesale when the server
 * answers a purchase with a re-priced catalogue.
 */
public final class MayorStatsMenu extends AbstractContainerMenu implements NpcUiMenu {

    @Nullable
    private final MayorEntity mayor;
    /** Entity id of the mayor, valid on both sides — the shop addresses it by id. */
    private final int mayorId;
    private MayorStatsSnapshot snapshot;
    /**
     * The village while it is paused without its Town Hall token; null while
     * it runs. The screen then shows only the paused page, with the
     * replacement token for sale.
     */
    @Nullable
    private final PausedVillage paused;

    /**
     * The viewing player's own town alerts ({@code TownAlertLevel} index):
     * theirs, not the village's, so it travels beside the snapshot.
     */
    private int townAlerts;
    /** The viewing player's own "every villager injury" switch, beside {@link #townAlerts}. */
    private boolean everyInjury;
    /** The running village's ID, so the shop counts only its emeralds, as the server does. */
    @Nullable
    private final UUID villageId;
    /**
     * The stamp the shop and the new Town Hall token take payment in: the running (or paused) village's realm ID,
     * its own ID unless a Charter founded it (plan docs/features/economy/2026-12-19-linked-villages.plan.md).
     */
    @Nullable
    private final UUID realmId;
    /**
     * The running village has no owner and claims are on: the screen shows only the Claim page
     * ({@code VillageClaims.showsClaimPage}). Never with {@link #paused}, whose page comes first.
     */
    private final boolean unclaimed;
    /** Claim was pressed and the server has not answered yet (client only): the button waits. */
    private boolean claimSent;
    /**
     * The Land tab's owner, square, neighbours and people; null for a village with no Town Hall (then no Land tab).
     * Replaced on the client by a People change's answer ({@link #applyPeopleResult}).
     */
    @Nullable
    private com.alex.test.village.claims.LandView land;
    /** Counts {@link #land} replacements (client), so the screen sees its tabs may have changed. */
    private int landChanges;
    /** The last People answer ({@code VillageClaims.PeopleReply} index, -1 none) and the name it is about (client). */
    private int peopleReply = -1;
    private String peopleReplyName = "";

    /** A paused village: its ID, so payment is counted as the server counts it, and where its token goes. */
    public record PausedVillage(UUID villageId, BlockPos townHall) {}

    /** This player and the Mayor's Book: whether it opened this window, and whether they had one before. */
    private MayorBookInfo book;
    /** A book was asked for in this window (client): the button stops glowing. */
    private boolean bookAsked;
    private boolean boardAsked;

    /** Last purchase outcome, rendered on the shop tab. Client-side only. */
    private String status = "";
    private boolean statusSuccess;

    public MayorStatsMenu(int id, Inventory inventory, MayorEntity mayor,
                          MayorStatsSnapshot snapshot, @Nullable PausedVillage paused, int townAlerts,
                          boolean everyInjury, @Nullable UUID villageId, boolean unclaimed,
                          @Nullable com.alex.test.village.claims.LandView land, @Nullable UUID realmId,
                          MayorBookInfo book) {
        super(DynamicVillages.MAYOR_STATS_MENU.get(), id);
        this.mayor = mayor;
        this.mayorId = mayor.getId();
        this.snapshot = snapshot;
        this.paused = paused;
        this.townAlerts = townAlerts;
        this.everyInjury = everyInjury;
        this.villageId = villageId;
        this.unclaimed = unclaimed && paused == null;
        this.land = land;
        this.realmId = realmId;
        this.book = book;
    }

    public MayorStatsMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.MAYOR_STATS_MENU.get(), id);
        this.mayor = null;
        this.mayorId = buffer.readVarInt();
        this.snapshot = MayorStatsSnapshot.read(buffer);
        this.paused = buffer.readBoolean()
                ? new PausedVillage(buffer.readUUID(), buffer.readBlockPos()) : null;
        this.townAlerts = buffer.readVarInt();
        this.everyInjury = buffer.readBoolean();
        this.villageId = buffer.readBoolean() ? buffer.readUUID() : null;
        this.unclaimed = buffer.readBoolean();
        this.land = buffer.readBoolean() ? com.alex.test.village.claims.LandView.read(buffer) : null;
        this.realmId = buffer.readBoolean() ? buffer.readUUID() : null;
        this.book = MayorBookInfo.read(buffer);
    }

    public void writeClientData(RegistryFriendlyByteBuf buffer) {
        buffer.writeVarInt(mayorId);
        snapshot.write(buffer);
        buffer.writeBoolean(paused != null);
        if (paused != null) {
            buffer.writeUUID(paused.villageId());
            buffer.writeBlockPos(paused.townHall());
        }
        buffer.writeVarInt(townAlerts);
        buffer.writeBoolean(everyInjury);
        buffer.writeBoolean(villageId != null);
        if (villageId != null) buffer.writeUUID(villageId);
        buffer.writeBoolean(unclaimed);
        buffer.writeBoolean(land != null);
        if (land != null) land.write(buffer);
        buffer.writeBoolean(realmId != null);
        if (realmId != null) buffer.writeUUID(realmId);
        book.write(buffer);
    }

    /** The keys of the problems this window's Overview was sent with ({@code VillageProblems}); server only. */
    private java.util.Set<String> problemsListed = java.util.Set.of();

    public java.util.Set<String> problemsListed() {
        return problemsListed;
    }

    public void setProblemsListed(java.util.Set<String> keys) {
        problemsListed = java.util.Set.copyOf(keys);
    }

    /** Opened by the Mayor's Book: nothing is sold here and no room opens from it. */
    public boolean byBook() {
        return book.byBook();
    }

    /** How this window was opened, with what the book told it. */
    public MayorBookInfo book() {
        return book;
    }

    /** Opened away from the Mayor, by its book or by the button in the Town Hall. */
    public boolean remote() {
        return book.remote();
    }

    /** This player has had a Mayor's Book, or just asked for one here. */
    public boolean bookTaken() {
        return book.taken() || bookAsked;
    }

    /** The first steps the village had done when this window opened ({@code FirstStep} bits). */
    public int stepsDone() {
        return book.stepsDone();
    }

    /** The ones finished since this player last read the list. */
    public int stepsNew() {
        return book.stepsNew();
    }

    /** The ones that cannot be done here as things are set now, so the list leaves them out. */
    public int stepsOff() {
        return book.stepsOff();
    }

    /** A step was finished while the window stood open: told to both sides' copies. */
    public void applySteps(int done, int fresh) {
        book = book.withSteps(done, fresh);
    }

    /** This player put the first steps away; on the client's copy as with births. */
    public boolean stepsHidden() {
        return book.stepsHidden();
    }

    public void setStepsHiddenLocally(boolean hidden) {
        book = book.withHidden(hidden);
    }

    /** The world's day time when this player last looked at this Overview, before this window opened; -1 never. */
    public long lastLook() {
        return book.lastLook();
    }

    public void markBookAsked() {
        bookAsked = true;
    }

    /** The village's one free Village Board is still to be had. */
    public boolean boardWaiting() {
        return book.boardWaiting() && !boardAsked;
    }

    /** A Village Board stood in the village when this window opened. */
    public boolean boardStands() {
        return book.boardStands();
    }

    /** Everybody who lives here was loaded once: no job is missing from the shop that somebody already does. */
    public boolean allSeen() {
        return book.allSeen();
    }

    public void markBoardAsked() {
        boardAsked = true;
    }

    /** The running village has no owner yet: the screen shows only the Claim page. */
    public boolean unclaimed() {
        return unclaimed;
    }

    /** The Land tab's facts; null when the village has no Town Hall (the tab is then left out). */
    @Nullable
    public com.alex.test.village.claims.LandView land() {
        return land;
    }

    public int landChanges() {
        return landChanges;
    }

    public int peopleReply() {
        return peopleReply;
    }

    public String peopleReplyName() {
        return peopleReplyName;
    }

    /** The last rename answer (client): counts up with each, so the rename panel sees a new one. */
    private int renameReplies;
    private boolean renameDone;
    private net.minecraft.network.chat.Component renameMessage = net.minecraft.network.chat.Component.empty();

    public int renameReplies() {
        return renameReplies;
    }

    public boolean renameDone() {
        return renameDone;
    }

    public net.minecraft.network.chat.Component renameMessage() {
        return renameMessage;
    }

    /** The server answered a rename: done or not, and the line to show. */
    public void applyRenameReply(boolean done, net.minecraft.network.chat.Component message) {
        renameDone = done;
        renameMessage = message;
        renameReplies++;
    }

    /** The server answered a People change: the line to show, and the land and people as they are now. */
    public void applyPeopleResult(int reply, String name,
                                  @Nullable com.alex.test.village.claims.LandView land) {
        this.peopleReply = reply;
        this.peopleReplyName = name == null ? "" : name;
        this.land = land;
        landChanges++;
    }

    public boolean claimSent() {
        return claimSent;
    }

    public void markClaimSent() {
        claimSent = true;
    }

    /** The running village's ID; null when the Mayor has none. */
    @Nullable
    public UUID villageId() {
        return villageId;
    }

    /** The stamp payment is counted in (the village's realm ID); null when the Mayor has no village. */
    @Nullable
    public UUID realmId() {
        return realmId;
    }

    /** Where the paused village's token goes; null while the village runs. */
    @Nullable
    public BlockPos pausedTownHall() {
        return paused != null ? paused.townHall() : null;
    }

    @Nullable
    public UUID pausedVillageId() {
        return paused != null ? paused.villageId() : null;
    }

    public MayorStatsSnapshot snapshot() {
        return snapshot;
    }

    public int townAlerts() {
        return townAlerts;
    }

    /** The player's own alert level, on the client's copy, as with births. */
    public void setTownAlertsLocally(int level) {
        this.townAlerts = level;
    }

    public boolean everyInjury() {
        return everyInjury;
    }

    public void setEveryInjuryLocally(boolean on) {
        this.everyInjury = on;
    }

    public int mayorId() {
        return mayorId;
    }

    /**
     * Flips the births flag on the client's copy of the snapshot.
     *
     * <p>The screen is a rendering of a server snapshot that is only re-sent
     * when the menu is opened or a trade lands, so without this the label would
     * keep saying "on" until the player closed and reopened the ledger, and the
     * click would look like it had done nothing. The server is still the
     * authority: the next real snapshot overwrites this.
     */
    public void setBirthsEnabledLocally(boolean enabled) {
        this.snapshot = new MayorStatsSnapshot(
                snapshot.buildingCount(), snapshot.buildings(), snapshot.buildingInstances(),
                snapshot.villagerCount(), snapshot.villagers(),
                snapshot.villageSize(), snapshot.offers(), enabled,
                snapshot.minerSideBranchDistance(), snapshot.playerHurtBell(),
                snapshot.towerAlarmEndsWhenClear(), snapshot.defenderTeams(), snapshot.overview());
    }

    public void setMinerSideBranchDistanceLocally(int distance) {
        this.snapshot = new MayorStatsSnapshot(
                snapshot.buildingCount(), snapshot.buildings(), snapshot.buildingInstances(),
                snapshot.villagerCount(), snapshot.villagers(),
                snapshot.villageSize(), snapshot.offers(),
                snapshot.birthsEnabled(), distance, snapshot.playerHurtBell(),
                snapshot.towerAlarmEndsWhenClear(), snapshot.defenderTeams(), snapshot.overview());
    }

    /** The two watchtower bell rules, on the client's copy, as with births. */
    public void setBellRulesLocally(int playerHurtBell, boolean towerAlarmEndsWhenClear) {
        this.snapshot = new MayorStatsSnapshot(
                snapshot.buildingCount(), snapshot.buildings(), snapshot.buildingInstances(),
                snapshot.villagerCount(), snapshot.villagers(),
                snapshot.villageSize(), snapshot.offers(),
                snapshot.birthsEnabled(), snapshot.minerSideBranchDistance(), playerHurtBell,
                towerAlarmEndsWhenClear, snapshot.defenderTeams(), snapshot.overview());
    }

    /** The defender team rules, on the client's copy, as with births. */
    public void setDefenderTeamsLocally(com.alex.test.village.DefenderTeamRules rules) {
        this.snapshot = new MayorStatsSnapshot(
                snapshot.buildingCount(), snapshot.buildings(), snapshot.buildingInstances(),
                snapshot.villagerCount(), snapshot.villagers(),
                snapshot.villageSize(), snapshot.offers(),
                snapshot.birthsEnabled(), snapshot.minerSideBranchDistance(), snapshot.playerHurtBell(),
                snapshot.towerAlarmEndsWhenClear(), rules, snapshot.overview());
    }

    /** Applies a purchase reply: new prices, new size, and a line to show. */
    public void applyTradeResult(boolean success, String message, int villageSize,
                                 List<TradeOfferEntry> offers) {
        this.snapshot = new MayorStatsSnapshot(
                snapshot.buildingCount(), snapshot.buildings(), snapshot.buildingInstances(),
                snapshot.villagerCount(), snapshot.villagers(),
                villageSize, offers, snapshot.birthsEnabled(),
                snapshot.minerSideBranchDistance(), snapshot.playerHurtBell(),
                snapshot.towerAlarmEndsWhenClear(), snapshot.defenderTeams(), snapshot.overview());
        this.status = message;
        this.statusSuccess = success;
    }

    public String status() {
        return status;
    }

    public boolean statusSuccess() {
        return statusSuccess;
    }

    /** Server-side ownership check used by the Mayor's lightweight UI movement lock. */
    public boolean isForMayor(MayorEntity mayor) {
        return this.mayor == mayor;
    }

    @Override
    public boolean stillValid(Player player) {
        return mayor == null || com.alex.test.town.MayorBook.reaches(player, mayor, book);
    }

    @Override
    public boolean isForNpc(NpcEntity npc) {
        // By book or from the Town Hall the Mayor is not being talked to: it walks on and does not turn its head.
        return mayor == npc && !book.remote();
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        return ItemStack.EMPTY;
    }
}
