package com.alex.test.ui;

import com.alex.test.DynamicVillages;
import com.alex.test.entity.peddler.NightPeddlerEntity;
import com.alex.test.entity.peddler.PeddlerWares;
import com.alex.test.village.visitors.PeddlerShop;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import com.alex.test.util.Legacy;

/**
 * The Night Peddler's screen (docs/features/visitors/2026-12-19-night-peddler.plan.md R3-R4): his wares, what he buys
 * and how many of each the player carries, his purse. Clicks go to the server ({@code network.PeddlerPayloads}).
 */
public final class PeddlerMenu extends AbstractContainerMenu {

    private final NightPeddlerEntity peddler;
    private final int peddlerId;
    private final List<ItemStack> lots;
    private final List<Integer> prices;
    private List<Integer> left;
    private List<Integer> carried;
    private int purse;
    private String status = "";

    public PeddlerMenu(int id, Inventory inventory, NightPeddlerEntity peddler) {
        super(DynamicVillages.PEDDLER_MENU.get(), id);
        this.peddler = peddler;
        this.peddlerId = peddler.getId();
        lots = peddler.wares().stream().map(w -> w.lot.copy()).toList();
        prices = peddler.wares().stream().map(w -> w.price).toList();
        left = peddler.wares().stream().map(w -> w.left).toList();
        carried = carriedBy(inventory.player);
        purse = peddler.purse();
    }

    public PeddlerMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        super(DynamicVillages.PEDDLER_MENU.get(), id);
        peddler = null;
        if (buffer == null) {                                   // opened without data: an empty screen that closes
            peddlerId = -1;
            lots = List.of();
            prices = List.of();
            left = List.of();
            carried = List.of();
            return;
        }
        peddlerId = buffer.readVarInt();
        lots = List.copyOf(Legacy.readList(buffer, b -> ItemStack.STREAM_CODEC.decode((RegistryFriendlyByteBuf) b)));
        prices = List.copyOf(Legacy.readList(buffer, FriendlyByteBuf::readVarInt));
        left = List.copyOf(Legacy.readList(buffer, FriendlyByteBuf::readVarInt));
        carried = List.copyOf(Legacy.readList(buffer, FriendlyByteBuf::readVarInt));
        purse = buffer.readVarInt();
    }

    public static void writeOpeningData(RegistryFriendlyByteBuf buffer, NightPeddlerEntity peddler, ServerPlayer player) {
        buffer.writeVarInt(peddler.getId());
        var wares = peddler.wares();
        Legacy.writeCollection(buffer, wares, (b, w) -> ItemStack.STREAM_CODEC.encode((RegistryFriendlyByteBuf) b, w.lot));
        Legacy.writeCollection(buffer, wares, (b, w) -> b.writeVarInt(w.price));
        Legacy.writeCollection(buffer, wares, (b, w) -> b.writeVarInt(w.left));
        Legacy.writeCollection(buffer, carriedBy(player), FriendlyByteBuf::writeVarInt);
        buffer.writeVarInt(peddler.purse());
    }

    /** How many of each thing he buys the player carries (server only: the client asks the server). */
    public static List<Integer> carriedBy(Player player) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < PeddlerWares.BUYS.size(); i++)
            out.add(player instanceof ServerPlayer sp ? PeddlerShop.carried(sp, i) : 0);
        return out;
    }

    public int peddlerId() { return peddlerId; }
    public int wareCount() { return lots.size(); }
    public ItemStack lot(int i) { return lots.get(i); }
    public int price(int i) { return prices.get(i); }
    public int left(int i) { return i < left.size() ? left.get(i) : 0; }
    public int carried(int i) { return i < carried.size() ? carried.get(i) : 0; }
    public int purse() { return purse; }
    public String status() { return status; }

    /** The server's answer to a click. */
    public void apply(Component message, List<Integer> newLeft, List<Integer> newCarried, int newPurse) {
        status = message.getString();
        if (newLeft.size() == lots.size()) left = List.copyOf(newLeft);
        carried = List.copyOf(newCarried);
        purse = newPurse;
    }

    /** Whether this menu is for {@code p} (server side). */
    public boolean isFor(NightPeddlerEntity p) { return peddler == p; }

    @Override
    public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

    @Override
    public boolean stillValid(Player player) {
        return peddler == null || (peddler.open() && player.distanceToSqr(peddler) < 64);
    }
}
