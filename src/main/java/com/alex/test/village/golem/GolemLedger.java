package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.inventory.InventoryManager;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

/**
 * What was built into statues since the world was last saved. Blocks reach the disk within seconds, a villager's pack only
 * with the world: a server that died in between would have the iron twice, in the statue and in the pack. So every block
 * is written down with what its maker had left after paying, and settled once at the next start: nobody has more than that.
 */
final class GolemLedger {

    /** Saved by position: only ever add at the end. */
    private static final Item[] MATERIALS = {Items.IRON_BLOCK, Items.IRON_INGOT, Items.CARVED_PUMPKIN, Items.PUMPKIN, Items.SNOW_BLOCK, Items.COPPER_BLOCK, Items.COPPER_INGOT};

    /** One block set. {@code payer} null: it was a piece of a fallen golem, else {@code left} is what he kept. {@code woken}: it is a golem now. */
    private record Entry(GolemStatue statue, GolemPart part, @Nullable UUID payer, int[] left, boolean woken) {}

    private final List<Entry> entries = new ArrayList<>();
    /** What a maker may have at most, until he is back in the world. */
    private final Map<UUID, int[]> atMost = new HashMap<>();
    /** Those who are back and put right, but not saved so yet. */
    private final Set<UUID> putRight = new HashSet<>();

    void paid(GolemStatue statue, GolemPart part, NpcEntity maker) {
        int[] left = new int[MATERIALS.length];
        for (int i = 0; i < left.length; i++) left[i] = count(maker, MATERIALS[i]);
        entries.add(new Entry(statue, part, maker.getNpcId(), left, false));
    }

    void piece(GolemStatue statue, GolemPart part) {
        entries.add(new Entry(statue, part, null, new int[0], false));
    }

    /** The statue is a golem now: its blocks are gone because they were used. */
    void woken(UUID statue) {
        entries.replaceAll(entry -> entry.statue().id().equals(statue) ? new Entry(entry.statue(), entry.part(), entry.payer(), entry.left(), true) : entry);
    }

    /** The world is saved, packs and all. Whoever has not come back yet still has to be looked at. */
    void worldSaved() {
        entries.clear();
        atMost.keySet().removeAll(putRight);
        putRight.clear();
    }

    /** He left the world, saved as he is. */
    boolean saved(UUID maker) {
        boolean known = putRight.remove(maker) && atMost.remove(maker) != null;
        return entries.removeIf(entry -> maker.equals(entry.payer())) | known;
    }

    /**
     * After a crash, once.
     *
     * @param stands whether that block made it to the disk
     * @param giveBack told of every piece of a fallen golem that did not
     */
    void settle(BiPredicate<GolemStatue, GolemPart> stands, BiConsumer<GolemStatue, GolemPart> giveBack) {
        for (Entry entry : entries) {
            boolean there = entry.woken() || stands.test(entry.statue(), entry.part());
            if (entry.payer() == null) {
                if (!there) giveBack.accept(entry.statue(), entry.part());
            } else if (there) {
                atMost.put(entry.payer(), entry.left());              // the latest one counts
            }
        }
        entries.clear();
    }

    /** A maker is back in the world: what he has too much is in the statue already. */
    void cameBack(NpcEntity maker) {
        int[] most = atMost.get(maker.getNpcId());
        if (most == null || !putRight.add(maker.getNpcId())) return;
        InventoryManager pack = maker.getInventory();
        for (int i = 0; i < MATERIALS.length && i < most.length; i++) {
            int tooMany = count(maker, MATERIALS[i]) - most[i];
            for (int slot = 0; slot < InventoryManager.SIZE && tooMany > 0; slot++) {
                ItemStack stack = pack.getSlot(slot);
                if (!stack.is(MATERIALS[i])) continue;
                int some = Math.min(tooMany, stack.getCount());
                if (pack.reduceSlot(slot, some)) tooMany -= some;
            }
        }
    }

    private static int count(NpcEntity npc, Item item) {
        InventoryManager pack = npc.getInventory();
        int n = 0;
        for (int slot = 0; slot < InventoryManager.SIZE; slot++) if (pack.getSlot(slot).is(item)) n += pack.getSlot(slot).getCount();
        return n;
    }

    void save(CompoundTag tag) {
        ListTag set = new ListTag();
        for (Entry entry : entries) {
            CompoundTag one = entry.statue().save();
            one.putUUID("Village", entry.statue().village());
            one.putString("Part", entry.part().name());
            if (entry.payer() != null) one.putUUID("Payer", entry.payer());
            one.putIntArray("Left", entry.left());
            if (entry.woken()) one.putBoolean("Woken", true);
            set.add(one);
        }
        if (!set.isEmpty()) tag.put("JustSet", set);
        ListTag owing = new ListTag();
        atMost.forEach((maker, left) -> {
            CompoundTag one = new CompoundTag();
            one.putUUID("Maker", maker);
            one.putIntArray("Left", left);
            owing.add(one);
        });
        if (!owing.isEmpty()) tag.put("AtMost", owing);
    }

    void loadSet(CompoundTag one) {
        entries.add(new Entry(GolemStatue.load(one.getUUID("Village"), one), GolemPart.valueOf(one.getString("Part")),
                one.hasUUID("Payer") ? one.getUUID("Payer") : null, one.getIntArray("Left"), one.getBoolean("Woken")));
    }

    void loadAtMost(CompoundTag one) {
        atMost.put(one.getUUID("Maker"), one.getIntArray("Left"));
    }
}
