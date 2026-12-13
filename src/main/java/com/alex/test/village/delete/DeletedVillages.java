package com.alex.test.village.delete;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.entity.visitor.AbstractTravelerEntity;
import com.alex.test.village.tokens.ItemFrameTokenRegistry;
import com.alex.test.village.tokens.VillageTokenBinding;
import com.mojang.logging.LogUtils;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The villages deleted with {@code /village delete}, saved with the world. Villagers and token frames in chunks that
 * were not loaded at the time are removed when they load, and added to the village's backup.
 */
public final class DeletedVillages extends SavedData {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DATA_NAME = "dynamicvillages_deleted";

    /** Village id to the folder of its backup. */
    private final Map<UUID, String> villages = new HashMap<>();
    /** Town Hall frame id to its village: a village takes its id from that frame. */
    private final Map<UUID, UUID> hallFrames = new HashMap<>();

    static DeletedVillages get(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(
                new SavedData.Factory<>(DeletedVillages::new, DeletedVillages::load, null), DATA_NAME);
    }

    void add(UUID village, String folder, @Nullable UUID hallFrame) {
        villages.put(village, folder);
        if (hallFrame != null) hallFrames.put(hallFrame, village);
        setDirty();
    }

    /** The village is coming back. */
    void remove(UUID village) {
        villages.remove(village);
        hallFrames.values().removeIf(village::equals);
        setDirty();
    }

    private static DeletedVillages load(CompoundTag tag, HolderLookup.Provider registries) {
        DeletedVillages out = new DeletedVillages();
        for (Tag entry : tag.getList("villages", Tag.TAG_COMPOUND)) {
            CompoundTag village = (CompoundTag) entry;
            if (!village.hasUUID("id")) continue;
            out.villages.put(village.getUUID("id"), village.getString("folder"));
            if (village.hasUUID("frame")) out.hallFrames.put(village.getUUID("frame"), village.getUUID("id"));
        }
        return out;
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        villages.forEach((id, folder) -> {
            CompoundTag village = new CompoundTag();
            village.putUUID("id", id);
            village.putString("folder", folder);
            hallFrames.forEach((frame, of) -> {
                if (of.equals(id)) village.putUUID("frame", frame);
            });
            list.add(village);
        });
        tag.put("villages", list);
        return tag;
    }

    /** Before the registry hears of it: one of a deleted village's people or frames is loading. */
    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void onEntityJoin(EntityJoinLevelEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || level.getServer() == null) return;
        Entity entity = event.getEntity();
        if (!(entity instanceof ItemFrame) && !(entity instanceof NpcEntity)) return;
        DeletedVillages deleted = get(level.getServer());
        if (deleted.villages.isEmpty()) return;

        UUID hallOf = entity instanceof ItemFrame ? deleted.hallFrames.get(entity.getUUID()) : null;
        UUID of = hallOf != null ? hallOf
                : entity instanceof ItemFrame frame ? tokenVillage(frame.getItem()) : villageOf(entity);
        String folder = of == null ? null : deleted.villages.get(of);
        if (folder == null) return;
        VillageBackup.addLate(level.getServer(), folder, entity);
        if (entity instanceof ItemFrame frame && hallOf == null) {
            frame.setItem(ItemStack.EMPTY, false);
            return;
        }
        event.setCanceled(true);
        LOGGER.info("[Village delete] Removed {} of a deleted village as it loaded at {}.",
                entity.getName().getString(), entity.blockPosition().toShortString());
    }

    /** The village a villager, Mayor or visitor belongs to; null for none. */
    @Nullable
    static UUID villageOf(Entity entity) {
        if (entity instanceof MayorEntity mayor) {
            return mayor.getTownHallLink() == null ? null : mayor.getTownHallLink().villageId();
        }
        if (entity instanceof AbstractTravelerEntity traveler) return traveler.getVillageId();
        if (entity instanceof NpcEntity npc) {
            return npc.getVillageLink() == null ? null : npc.getVillageLink().villageId();
        }
        return null;
    }

    /** The village a token is bound to; null for anything else, so other village items on display stay. */
    @Nullable
    static UUID tokenVillage(ItemStack stack) {
        if (stack.isEmpty() || !ItemFrameTokenRegistry.isToken(stack) || !VillageTokenBinding.isBound(stack)) return null;
        VillageTokenBinding binding = VillageTokenBinding.read(stack);
        return binding == null ? null : binding.townHallId();
    }
}
