package com.alex.test.village.delete;

import com.alex.test.entity.NpcEntity;
import com.alex.test.entity.mayor.MayorEntity;
import com.alex.test.entity.visitor.AbstractTravelerEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.tokens.ItemFrameTokenRegistry;
import com.alex.test.village.tokens.VillageTokenBinding;
import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import com.alex.test.util.LegacyNbt;
import com.alex.test.util.LegacySavedData;

/**
 * The villages deleted with {@code /village delete}, saved with the world. Villagers and token frames in chunks that
 * were not loaded at the time are removed when they load, and added to the village's backup.
 */
public final class DeletedVillages extends SavedData {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String DATA_NAME = "dynamicvillages_deleted";
    private static final SavedDataType<DeletedVillages> FACTORY =
            LegacySavedData.type(DATA_NAME, DeletedVillages::new, DeletedVillages::load, DeletedVillages::save);

    /**
     * The ground a village had, to tell its building tokens from those of the other towns of its realm: all of a
     * realm's towns stamp them with the same id, the first town's (realms, 12-19).
     *
     * @param realm  the id on its building tokens ({@code VillageManager.realmId})
     * @param chunks its land then, {minX, minZ, maxX, maxZ} in chunks
     */
    record Land(UUID realm, String dimension, int[] chunks) {
        boolean holds(Level level, BlockPos at) {
            int x = at.getX() >> 4;
            int z = at.getZ() >> 4;
            return dimension.equals(level.dimension().identifier().toString())
                    && x >= chunks[0] && z >= chunks[1] && x <= chunks[2] && z <= chunks[3];
        }

        /** The land {@code village} has now; null with no Town Hall to measure from. */
        @Nullable
        static Land of(VillageManager village) {
            int[] chunks = village.landChunks();
            return chunks == null || village.getLevel() == null ? null
                    : new Land(village.realmId(), village.getLevel().dimension().identifier().toString(), chunks);
        }
    }

    /** Village id to the folder of its backup. */
    private final Map<UUID, String> villages = new HashMap<>();
    /** Village id to the land it had; none for a village deleted before realms (12-21). */
    private final Map<UUID, Land> lands = new HashMap<>();
    /**
     * Town Hall frame id to its village: a village takes its id from the frame it was founded in, and a frame a
     * moved token was hung in after that is its Town Hall too. A new token in either would be the village again.
     */
    private final Map<UUID, UUID> hallFrames = new HashMap<>();

    static DeletedVillages get(MinecraftServer server) {
        return LegacySavedData.get(server.overworld(), FACTORY);
    }

    void add(UUID village, String folder, Collection<UUID> villageHallFrames, @Nullable Land land) {
        villages.put(village, folder);
        if (land != null) lands.put(village, land);
        for (UUID frame : villageHallFrames) hallFrames.put(frame, village);
        setDirty();
    }

    /** The village is coming back. */
    void remove(UUID village) {
        villages.remove(village);
        lands.remove(village);
        hallFrames.values().removeIf(village::equals);
        setDirty();
    }

    private static DeletedVillages load(CompoundTag tag, HolderLookup.Provider registries) {
        DeletedVillages out = new DeletedVillages();
        for (Tag entry : LegacyNbt.list(tag, "villages", Tag.TAG_COMPOUND)) {
            CompoundTag village = (CompoundTag) entry;
            if (!LegacyNbt.hasUUID(village, "id")) continue;
            out.villages.put(LegacyNbt.getUUID(village, "id"), village.getStringOr("folder", ""));
            int[] chunks = village.getIntArray("land").orElse(new int[0]);
            if (chunks.length == 4 && LegacyNbt.hasUUID(village, "realm")) {
                out.lands.put(LegacyNbt.getUUID(village, "id"),
                        new Land(LegacyNbt.getUUID(village, "realm"), village.getStringOr("dimension", ""), chunks));
            }
            if (LegacyNbt.hasUUID(village, "frame")) out.hallFrames.put(LegacyNbt.getUUID(village, "frame"), LegacyNbt.getUUID(village, "id"));
            for (Tag frame : LegacyNbt.list(village, "frames", Tag.TAG_INT_ARRAY)) {
                out.hallFrames.put(LegacyNbt.loadUUID(frame), LegacyNbt.getUUID(village, "id"));
            }
        }
        return out;
    }

    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        ListTag list = new ListTag();
        villages.forEach((id, folder) -> {
            CompoundTag village = new CompoundTag();
            LegacyNbt.putUUID(village, "id", id);
            village.putString("folder", folder);
            Land land = lands.get(id);
            if (land != null) {
                LegacyNbt.putUUID(village, "realm", land.realm());
                village.putString("dimension", land.dimension());
                village.putIntArray("land", land.chunks());
            }
            ListTag frames = new ListTag();
            hallFrames.forEach((frame, of) -> {
                if (of.equals(id)) frames.add(LegacyNbt.createUUID(frame));
            });
            village.put("frames", frames);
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
                : entity instanceof ItemFrame frame ? deleted.ownerOf(frame, level) : villageOf(entity);
        String folder = of == null ? null : deleted.villages.get(of);
        if (folder == null) return;
        VillageBackup.addLate(level.getServer(), folder, entity);
        if (entity instanceof ItemFrame frame && hallOf == null) {
            frame.setItem(ItemStack.EMPTY, false);
            return;
        }
        // Off its boat or cart first: else the vehicle keeps it and saves it again, to be cancelled on every load,
        // and after a restore the boat's copy would come back as a second villager with the same id.
        entity.stopRiding();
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

    /** The deleted village whose token hangs in this frame; null for none. */
    @Nullable
    private UUID ownerOf(ItemFrame frame, ServerLevel level) {
        if (tokenStamp(frame.getItem()) == null) return null;
        for (UUID village : villages.keySet()) {
            if (isTokenOf(frame, level, village, lands.get(village))) return village;
        }
        return null;
    }

    /**
     * Whether the token in this frame is {@code village}'s. A Town Hall token names its own village. Any other
     * names the realm, so it must hang on the village's own land too: else deleting a realm's first town emptied
     * the frames of every other town (12-21). With no land known, only when no town of that realm is left.
     */
    static boolean isTokenOf(ItemFrame frame, ServerLevel level, UUID village, @Nullable Land land) {
        UUID stamp = tokenStamp(frame.getItem());
        if (stamp == null) return false;
        if (VillageTokenBinding.isTownHallToken(frame.getItem())) return stamp.equals(village);
        if (land != null) return stamp.equals(land.realm()) && land.holds(level, frame.blockPosition());
        return stamp.equals(village)
                && VillageManagerRegistry.get(level.getServer()).realmTowns(village).isEmpty();
    }

    /** The id a token is bound to; null for anything else, so other village items on display stay. */
    @Nullable
    private static UUID tokenStamp(ItemStack stack) {
        if (stack.isEmpty() || !ItemFrameTokenRegistry.isToken(stack) || !VillageTokenBinding.isBound(stack)) return null;
        VillageTokenBinding binding = VillageTokenBinding.read(stack);
        return binding == null ? null : binding.townHallId();
    }
}
