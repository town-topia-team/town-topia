package com.alex.test.ui;

import com.alex.test.util.Legacy;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.visitor.VisitorEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.tokens.VillageTokenBinding;
import com.alex.test.village.visitors.MerchantCatalog;
import com.alex.test.village.visitors.MerchantOffer;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import javax.annotation.Nullable;
import java.util.List;

/** Slotless merchant menu; the server owns the catalog and all transactions. */
public final class MerchantMenu extends AbstractContainerMenu implements NpcUiMenu {
    @Nullable private final VisitorEntity merchant;
    private final int merchantId;
    private final VillageTokenBinding owner;
    private final List<MerchantOffer> offers;
    private List<Integer> counts;
    /** Today's price per offer in cents (300 = 3 emeralds a stack, always whole): the base moved by recent sales. */
    private List<Integer> prices;
    /** Emeralds the merchant can still pay today; -1 for no limit. */
    private int purse;
    /** The player's own saved change in this village, in cents, 0 to 99: added to their next sale. */
    private int change;
    private String status = "";
    private boolean statusSuccess;
    /** His own wares (project 2 R7): what one purchase gives, its price in emeralds, purchases left. */
    private final List<ItemStack> wareLots;
    private final List<Integer> warePrices;
    private List<Integer> wareLeft;
    /** Which of his wares is today's rare one (a gold card). */
    private final List<Boolean> wareRare;
    /** The Large's games: whether he has them, flips left, the coin's state and text, the auction view text. */
    private final boolean games;
    private int flipsLeft, coinStatus;
    private String coinText = "", auction = "";
    /** Ticks since the last games state arrived (time left counts down between). */
    private long auctionAt;
    private String buyStatus = "";
    /** Goods he pays half again for this visit (plan part D), item ids. */
    private final List<String> wanted;
    private boolean buySuccess;

    public MerchantMenu(int id, Inventory inventory, VisitorEntity merchant, VillageManager village) {
        super(DynamicVillages.MERCHANT_MENU.get(), id);
        this.merchant = merchant;
        merchantId = merchant.getId();
        owner = VillageTokenBinding.of(village);
        offers = merchant.getOffers();
        var level = (net.minecraft.server.level.ServerLevel) merchant.level();
        var storage = MerchantCatalog.containers(level, village);
        counts = MerchantCatalog.counts(offers, storage, village);
        prices = com.alex.test.village.visitors.MerchantPricing.liveCentsList(level, village, merchant);
        purse = merchant.purse();
        change = com.alex.test.village.visitors.MerchantPricing.playerChange(level, village, inventory.player.getUUID());
        var wares = merchant.wares();
        wareLots = wares.stream().map(w -> w.lot.copy()).toList();
        warePrices = wares.stream().map(w -> w.price).toList();
        wareLeft = wares.stream().map(w -> w.left).toList();
        wareRare = wares.stream().map(w -> w.rare).toList();
        wanted = List.copyOf(merchant.wanted());
        games = merchant.kind() == com.alex.test.entity.merchant.MerchantKind.LARGE;
        flipsLeft = merchant.games().flipsLeft();
        auction = merchant.games().view(level.getGameTime());
    }

    public MerchantMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.MERCHANT_MENU.get(), id);
        merchant = null;
        merchantId = buffer.readVarInt();
        owner = new VillageTokenBinding(buffer.readUUID(), buffer.readUtf());
        offers = List.copyOf(Legacy.readList(buffer, buf -> MerchantOffer.read((RegistryFriendlyByteBuf) buf)));
        counts = List.copyOf(Legacy.readList(buffer, net.minecraft.network.FriendlyByteBuf::readVarInt));
        prices = List.copyOf(Legacy.readList(buffer, net.minecraft.network.FriendlyByteBuf::readVarInt));
        purse = buffer.readInt();
        change = buffer.readInt();
        wareLots = List.copyOf(Legacy.readList(buffer, buf -> ItemStack.STREAM_CODEC.decode((RegistryFriendlyByteBuf) buf)));
        warePrices = List.copyOf(Legacy.readList(buffer, net.minecraft.network.FriendlyByteBuf::readVarInt));
        wareLeft = List.copyOf(Legacy.readList(buffer, net.minecraft.network.FriendlyByteBuf::readVarInt));
        wanted = List.copyOf(Legacy.readList(buffer, buf -> buf.readUtf(128)));
        wareRare = List.copyOf(Legacy.readList(buffer, net.minecraft.network.FriendlyByteBuf::readBoolean));
        games = buffer.readBoolean();
        flipsLeft = buffer.readVarInt();
        auction = buffer.readUtf(4000);
        auctionAt = System.currentTimeMillis();
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, VisitorEntity merchant,
                                        VillageManager village, Player player) {
        var level = (net.minecraft.server.level.ServerLevel) merchant.level();
        var storage = MerchantCatalog.containers(level, village);
        buffer.writeVarInt(merchant.getId());
        VillageTokenBinding owner = VillageTokenBinding.of(village);
        buffer.writeUUID(owner.townHallId());
        buffer.writeUtf(owner.dimension());
        Legacy.writeCollection(buffer, merchant.getOffers(), (buf, offer) -> offer.write((RegistryFriendlyByteBuf) buf));
        Legacy.writeCollection(buffer, MerchantCatalog.counts(merchant.getOffers(), storage, village),
                (buf, count) -> buf.writeVarInt(count));
        Legacy.writeCollection(buffer, com.alex.test.village.visitors.MerchantPricing.liveCentsList(level, village, merchant),
                (buf, price) -> buf.writeVarInt(price));
        buffer.writeInt(merchant.purse());
        buffer.writeInt(com.alex.test.village.visitors.MerchantPricing.playerChange(level, village, player.getUUID()));
        var wares = merchant.wares();
        Legacy.writeCollection(buffer, wares, (buf, w) -> ItemStack.STREAM_CODEC.encode((RegistryFriendlyByteBuf) buf, w.lot));
        Legacy.writeCollection(buffer, wares, (buf, w) -> buf.writeVarInt(w.price));
        Legacy.writeCollection(buffer, wares, (buf, w) -> buf.writeVarInt(w.left));
        Legacy.writeCollection(buffer, merchant.wanted(), (buf, id) -> buf.writeUtf(id, 128));
        Legacy.writeCollection(buffer, wares, (buf, w) -> buf.writeBoolean(w.rare));
        buffer.writeBoolean(merchant.kind() == com.alex.test.entity.merchant.MerchantKind.LARGE);
        buffer.writeVarInt(merchant.games().flipsLeft());
        buffer.writeUtf(merchant.games().view(level.getGameTime()), 4000);
    }

    /** The Large's coin flip and auction tab is shown. */
    public boolean hasGames() { return games; }
    public int flipsLeft() { return flipsLeft; }
    /** 0 nothing yet, 1 in the air, 2 you won, 3 you lost, 4 refused ({@link #coinText} says why). */
    public int coinStatus() { return coinStatus; }
    public String coinText() { return coinText; }
    /** The auction now (time left counted down since the last word from the server), or null. */
    public com.alex.test.entity.merchant.MerchantAuction.View auction() {
        var v = com.alex.test.entity.merchant.MerchantAuction.View.parse(auction);
        if (v == null) return null;
        long gone = (System.currentTimeMillis() - auctionAt) / 50;
        return new com.alex.test.entity.merchant.MerchantAuction.View(v.lotId(), v.minNext(), Math.max(0, v.left() - gone),
                v.closed(), v.lastBids());
    }

    /** The server's word on the games. */
    public void applyGames(int flips, int coin, String text, int updatedPurse, String auctionView) {
        flipsLeft = flips;
        coinStatus = coin;
        coinText = text;
        purse = updatedPurse;
        auction = auctionView;
        auctionAt = System.currentTimeMillis();
    }

    /** Whether he pays half again for this offer's good this visit. */
    public boolean wanted(MerchantOffer offer) { return wanted.contains(offer.itemId()); }

    /** His wares: how many, what a purchase of {@code i} gives, its price, purchases left. */
    public int wareCount() { return wareLots.size(); }
    public ItemStack wareLot(int i) { return wareLots.get(i); }
    public int warePrice(int i) { return warePrices.get(i); }
    public int wareLeft(int i) { return i < wareLeft.size() ? wareLeft.get(i) : 0; }
    public boolean wareRare(int i) { return i < wareRare.size() && wareRare.get(i); }
    public String buyStatus() { return buyStatus; }
    public boolean buySuccess() { return buySuccess; }

    /** The server's answer to a purchase: his stock left per ware and his purse. */
    public void applyBuyResult(boolean success, String message, List<Integer> left, int updatedPurse) {
        if (left.size() == wareLots.size()) wareLeft = List.copyOf(left);
        purse = updatedPurse;
        buyStatus = message;
        buySuccess = success;
    }

    public int merchantId() { return merchantId; }
    public VillageTokenBinding owner() { return owner; }
    public List<MerchantOffer> offers() { return offers; }
    public int count(int index) { return index < counts.size() ? counts.get(index) : 0; }
    /** Today's full-stack price of offer {@code index} in cents; its base when none was sent. */
    public int priceCents(int index) {
        return index < prices.size() ? prices.get(index) : offers.get(index).fullPrice() * 100;
    }
    public int purse() { return purse; }

    /**
     * Whole emeralds a sale worth {@code cents} pays right now: the player's
     * saved change plus the sale, rounded down.
     */
    public int payout(int cents) {
        return com.alex.test.village.economy.MarketMemory.payoutFor(change, cents);
    }

    /** The change a sale worth {@code cents} would leave saved, in cents. */
    public int changeAfter(int cents) {
        return com.alex.test.village.economy.MarketMemory.changeAfter(change, cents);
    }

    /** The player's saved change here right now, in cents. */
    public int change() { return change; }
    public String status() { return status; }
    public boolean statusSuccess() { return statusSuccess; }

    public void applyResult(boolean success, String message, List<Integer> updated, List<Integer> updatedPrices,
                            int updatedPurse, int updatedChange) {
        purse = updatedPurse;
        change = updatedChange;
        if (updated.size() == offers.size()) counts = List.copyOf(updated);
        if (updatedPrices.size() == offers.size()) prices = List.copyOf(updatedPrices);
        status = message;
        statusSuccess = success;
    }

    public boolean isFor(VisitorEntity visitor) { return merchant == visitor; }

    @Override public boolean isForNpc(NpcEntity npc) { return merchant == npc; }

    @Override public boolean stillValid(Player player) {
        // open while he walks off too (12-21): he stands still for it (AbstractTravelerEntity's walk home)
        return merchant == null || (merchant.isAlive() && player.distanceToSqr(merchant) < 64.0);
    }

    @Override public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }
}
