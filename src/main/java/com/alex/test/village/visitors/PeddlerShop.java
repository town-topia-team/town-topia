package com.alex.test.village.visitors;

import com.alex.test.Tr;
import com.alex.test.entity.peddler.PeddlerWares;
import com.alex.test.village.raid.RaidTrophyItem;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.enchantment.ItemEnchantments;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import com.alex.test.util.LegacyNbt;
import com.alex.test.util.Legacy;

/**
 * The Night Peddler's goods as real items, and players buying and selling with him
 * (docs/features/visitors/2026-12-19-night-peddler.plan.md R3-R4). Picking and prices are in {@link PeddlerWares}.
 * The server checks every click: his stock, the player's emeralds and goods, his purse.
 */
public final class PeddlerShop {

    private PeddlerShop() {}

    /** One ware: what a purchase gives, its price, purchases left. */
    public static final class Ware {
        public final ItemStack lot;
        public final int price;
        public int left;

        public Ware(ItemStack lot, int price, int left) {
            this.lot = lot;
            this.price = price;
            this.left = left;
        }
    }

    /** {@code paid}: emeralds the player really handed over (0 for a creative player's free lot). */
    public record Outcome(boolean success, Component message, int paid) {}

    /** Tonight's wares. */
    public static List<Ware> roll(ServerLevel level, RandomSource random) {
        List<Ware> out = new ArrayList<>();
        for (int[] pick : PeddlerWares.pick(random::nextInt)) {
            PeddlerWares.Ware w = PeddlerWares.SELLS.get(pick[0]);
            ItemStack lot = make(w.id(), level, random);
            if (!lot.isEmpty()) out.add(new Ware(lot, w.price(), pick[1]));
        }
        return out;
    }

    private static final List<Holder<MobEffect>> GOOD = List.of(MobEffects.STRENGTH, MobEffects.SPEED,
            MobEffects.REGENERATION, MobEffects.INVISIBILITY);
    private static final List<Holder<MobEffect>> BAD = List.of(MobEffects.POISON, MobEffects.WEAKNESS,
            MobEffects.SLOWNESS, MobEffects.NAUSEA);
    /**
     * Strong enchantments for a cursed bargain book, with their level and whether they go on armour only. Curse of
     * Binding fits armour alone (an anvil would drop it from a sword or pickaxe book), so only armour books may carry it.
     */
    private static final List<Object[]> STRONG = List.of(new Object[] {Enchantments.SHARPNESS, 5, false},
            new Object[] {Enchantments.EFFICIENCY, 5, false}, new Object[] {Enchantments.PROTECTION, 4, true},
            new Object[] {Enchantments.POWER, 5, false}, new Object[] {Enchantments.UNBREAKING, 3, false},
            new Object[] {Enchantments.FORTUNE, 3, false}, new Object[] {Enchantments.LOOTING, 3, false},
            new Object[] {Enchantments.FEATHER_FALLING, 4, true}, new Object[] {Enchantments.RESPIRATION, 3, true});
    /** Every unmarked potion looks the same murky violet. */
    private static final int MURKY = 0x4B3B5A;

    /** A ware as a real item. */
    static ItemStack make(String id, ServerLevel level, RandomSource random) {
        HolderLookup.Provider regs = level.registryAccess();
        switch (id) {
            case PeddlerWares.BANNER -> {
                return net.minecraft.world.entity.raid.Raid.getOminousBannerInstance(regs.lookupOrThrow(Registries.BANNER_PATTERN));
            }
            case PeddlerWares.UNMARKED_POTION -> {
                boolean good = PeddlerWares.goodPotion(random::nextInt);
                List<Holder<MobEffect>> pool = good ? GOOD : BAD;
                Holder<MobEffect> effect = pool.get(random.nextInt(pool.size()));
                int ticks = good ? 20 * 90 : 20 * 30;
                ItemStack potion = new ItemStack(Items.POTION);
                potion.set(DataComponents.POTION_CONTENTS, new PotionContents(Optional.empty(), Optional.of(MURKY),
                        List.of(new MobEffectInstance(effect, ticks, 0)), Optional.empty()));
                potion.set(DataComponents.ITEM_NAME, Component.translatableWithFallback(
                        "item.dynamicvillages.unmarked_potion", "Unmarked Potion"));
                // 1.21.11: the effect lines are the potion contents' own tooltip, hidden by naming that part.
                potion.set(DataComponents.TOOLTIP_DISPLAY, net.minecraft.world.item.component.TooltipDisplay.DEFAULT
                        .withHidden(DataComponents.POTION_CONTENTS, true));
                return potion;
            }
            case PeddlerWares.CURSED_BOOK -> {
                var enchants = regs.lookupOrThrow(Registries.ENCHANTMENT);
                Object[] strong = STRONG.get(random.nextInt(STRONG.size()));
                @SuppressWarnings("unchecked") ResourceKey<Enchantment> key = (ResourceKey<Enchantment>) strong[0];
                ResourceKey<Enchantment> curse = (Boolean) strong[2] && random.nextBoolean()
                        ? Enchantments.BINDING_CURSE : Enchantments.VANISHING_CURSE;
                var a = enchants.get(key);
                var c = enchants.get(curse);
                if (a.isEmpty() || c.isEmpty()) return ItemStack.EMPTY;
                ItemEnchantments.Mutable m = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
                m.set(a.get(), (Integer) strong[1]);
                m.set(c.get(), 1);
                ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
                book.set(DataComponents.STORED_ENCHANTMENTS, m.toImmutable());
                return book;
            }
            case PeddlerWares.GOAT_HORN -> {
                var horns = regs.lookupOrThrow(Registries.INSTRUMENT)
                        .get(net.minecraft.tags.InstrumentTags.GOAT_HORNS);
                if (horns.isEmpty() || horns.get().size() == 0) return new ItemStack(Items.GOAT_HORN);
                var holder = horns.get().get(random.nextInt(horns.get().size()));
                return net.minecraft.world.item.InstrumentItem.create(Items.GOAT_HORN, holder);
            }
            case PeddlerWares.FORGED_LETTER -> {
                return new ItemStack(com.alex.test.ModItems.FORGED_LETTER.get());
            }
            default -> {
                Item item = BuiltInRegistries.ITEM.getValue(Identifier.parse(id));
                if (item == Items.AIR) return ItemStack.EMPTY;
                ItemStack stack = new ItemStack(item);
                if (item == Items.OMINOUS_BOTTLE)                 // a strong omen: level II to IV
                    stack.set(DataComponents.OMINOUS_BOTTLE_AMPLIFIER,
                            new net.minecraft.world.item.component.OminousBottleAmplifier(1 + random.nextInt(3)));
                return stack;
            }
        }
    }

    /** What he buys at line {@code i}: the item shown on his screen. */
    public static ItemStack buyIcon(int i) {
        PeddlerWares.Buy b = PeddlerWares.BUYS.get(i);
        if (PeddlerWares.TROPHY.equals(b.id())) {
            for (Item item : BuiltInRegistries.ITEM) if (item instanceof RaidTrophyItem) return new ItemStack(item);
            return new ItemStack(Items.GOLD_INGOT);
        }
        return new ItemStack(BuiltInRegistries.ITEM.getValue(Identifier.parse(b.id())), b.count());
    }

    private static boolean matches(PeddlerWares.Buy b, ItemStack s) {
        if (s.isEmpty()) return false;
        if (PeddlerWares.TROPHY.equals(b.id())) return s.getItem() instanceof RaidTrophyItem;
        return BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(b.id());
    }

    /** How many of line {@code i}'s goods {@code player} carries. */
    public static int carried(ServerPlayer player, int i) {
        PeddlerWares.Buy b = PeddlerWares.BUYS.get(i);
        int n = 0;
        for (ItemStack s : player.getInventory().getNonEquipmentItems()) if (matches(b, s)) n += s.getCount();
        return n;
    }

    /** The player buys one lot of ware {@code index}. */
    public static Outcome buy(ServerPlayer player, List<Ware> wares, int index) {
        if (index < 0 || index >= wares.size()) return new Outcome(false,
                Tr.c("screen.dynamicvillages.peddler.reply.not_sold", "He doesn't sell that."), 0);
        Ware w = wares.get(index);
        if (w.left <= 0) return new Outcome(false,
                Tr.c("screen.dynamicvillages.peddler.reply.gone", "\"All gone, friend.\""), 0);
        var inv = player.getInventory();
        boolean free = player.getAbilities().instabuild;
        if (!free && inv.countItem(Items.EMERALD) < w.price) return new Outcome(false,
                Tr.c("screen.dynamicvillages.merchant.no_emeralds", "You don't have enough emeralds."), 0);
        if (!free) {
            int owed = w.price;
            for (int i = 0; i < inv.getContainerSize() && owed > 0; i++) {
                ItemStack s = inv.getItem(i);
                if (!s.is(Items.EMERALD)) continue;
                int take = Math.min(owed, s.getCount());
                s.shrink(take);
                owed -= take;
            }
        }
        ItemStack bought = w.lot.copy();
        if (!inv.add(bought)) Legacy.drop(player, bought, false);
        w.left--;
        player.inventoryMenu.sendAllDataToRemote();          // his screen has no slots: send the inventory itself
        return new Outcome(true, Tr.c("screen.dynamicvillages.peddler.reply.bought",
                "\"A fine choice. No questions.\""), free ? 0 : w.price);
    }

    /** The player sells him one lot of buy line {@code i}; {@code purse} his emeralds left. Result: emeralds paid (0: no sale). */
    public static int sell(ServerPlayer player, int i, int purse) {
        if (i < 0 || i >= PeddlerWares.BUYS.size()) return 0;
        PeddlerWares.Buy b = PeddlerWares.BUYS.get(i);
        if (purse < b.emeralds() || carried(player, i) < b.count()) return 0;
        int owed = b.count();
        for (ItemStack s : player.getInventory().getNonEquipmentItems()) {
            if (owed <= 0) break;
            if (!matches(b, s)) continue;
            int take = Math.min(owed, s.getCount());
            s.shrink(take);
            owed -= take;
        }
        ItemStack pay = new ItemStack(Items.EMERALD, b.emeralds());
        if (!player.getInventory().add(pay)) Legacy.drop(player, pay, false);
        player.inventoryMenu.sendAllDataToRemote();          // his screen has no slots: send the inventory itself
        return b.emeralds();
    }

    public static ListTag save(List<Ware> wares, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        for (Ware w : wares) {
            CompoundTag t = new CompoundTag();
            t.put("Item", LegacyNbt.saveItem(w.lot, registries));
            t.putInt("Price", w.price);
            t.putInt("Left", w.left);
            list.add(t);
        }
        return list;
    }

    public static List<Ware> load(ListTag list, HolderLookup.Provider registries) {
        List<Ware> out = new ArrayList<>();
        for (Tag tag : list) {
            CompoundTag t = (CompoundTag) tag;
            ItemStack lot = LegacyNbt.parseItemOptional(registries, t.getCompoundOrEmpty("Item"));
            if (!lot.isEmpty()) out.add(new Ware(lot, t.getIntOr("Price", 0), Math.max(0, t.getIntOr("Left", 0))));
        }
        return out;
    }
}
