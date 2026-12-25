package com.alex.test.village.delete;

import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.chat.TokenFeedback;
import com.alex.test.village.tokens.ItemFrameTokenRegistry;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * Puts a deleted village back from its backup, over a few ticks: its token frames first, then its saved entry (so it
 * finds its Town Hall and buildings), then its people. Each waits until the entities of its chunk are loaded, so
 * nothing is put there twice.
 */
final class VillageRestore {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** How long one villager or frame waits for its chunk before it is left in the backup. */
    private static final int WAIT_TICKS = 1200;
    /** How long the chat of a token put back is held, renewed every second while the restore runs. */
    private static final int QUIET_TICKS = 100;

    /** One villager or frame to put back, in the dimension it was saved in. */
    private record Entry(CompoundTag tag, ServerLevel level, BlockPos at, boolean frame) {}

    private record FrameBack(ServerLevel level, BlockPos at, boolean townHall) {
        /**
         * The restore tells how it went in one line, so its tokens don't each say "registered". The Town Hall's is
         * silent altogether: it hangs before its village is back, and would be refused for that.
         */
        void hush() {
            BoundingBox here = new BoundingBox(at);
            if (townHall) TokenFeedback.quiet(level, here, QUIET_TICKS);
            else TokenFeedback.quietSuccess(level, here, QUIET_TICKS);
        }
    }

    @Nullable private static VillageRestore running;

    private final CommandSourceStack source;
    private final ServerLevel level;
    private final CompoundTag backup;
    private final List<Entry> waiting = new ArrayList<>();
    private final List<FrameBack> framesBack = new ArrayList<>();
    private boolean entryBack;
    private int ticks;
    private int returned;
    private int failed;

    private VillageRestore(CommandSourceStack source, ServerLevel level, CompoundTag backup) {
        this.source = source;
        this.level = level;
        this.backup = backup;
    }

    static void reset() {
        running = null;
    }

    static int start(CommandSourceStack source, String folder) {
        MinecraftServer server = source.getServer();
        if (!VillageBackup.exists(server, folder)) {
            return DeleteChat.fail(source, "No backup called that. /village delete restore lists them.");
        }
        if (running != null) {
            return DeleteChat.fail(source, "A village is being put back right now. Try again in a minute.");
        }
        try {
            CompoundTag backup = VillageBackup.read(server, folder);
            UUID id = backup.getUUID("village");
            VillageManagerRegistry registry = VillageManagerRegistry.get(server);
            if (registry.get(id) != null) {
                return DeleteChat.fail(source, "That village exists: it doesn't need putting back.");
            }
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION,
                    ResourceLocation.parse(backup.getString("dimension"))));
            if (level == null) {
                return DeleteChat.fail(source, "Its dimension (" + backup.getString("dimension") + ") doesn't exist any more.");
            }
            // A village made smaller (/village size) still holds its reserved square: that must be free too.
            int radius = Math.max(backup.getInt("radius"), backup.getCompound("registry")
                    .getList("entries", Tag.TAG_COMPOUND).getCompound(0).getInt("reserved_radius"));
            if (registry.overlapsActiveVillage(level, BlockPos.of(backup.getLong("bell")), radius)) {
                return DeleteChat.fail(source,
                        "Another village is in its place, or too close. It can't come back while that one is there.");
            }
            VillageRestore restore = new VillageRestore(source, level, backup);
            Set<UUID> seen = new HashSet<>();
            for (Tag frame : backup.getList("frames", Tag.TAG_COMPOUND)) restore.queue(server, (CompoundTag) frame, seen);
            for (Tag person : backup.getList("people", Tag.TAG_COMPOUND)) restore.queue(server, (CompoundTag) person, seen);
            for (CompoundTag late : VillageBackup.readLate(server, folder)) restore.queue(server, late, seen);

            DeletedVillages.get(server).remove(id);
            running = restore;
            int frames = (int) restore.waiting.stream().filter(Entry::frame).count();
            LOGGER.info("[Village delete] {} is putting {} ({}) back from {}.", source.getTextName(),
                    backup.getString("name"), id, folder);
            DeleteChat.line(source, DeleteChat.text("Putting " + backup.getString("name") + " back: "
                    + DeleteChat.count(restore.waiting.size() - frames, "villager") + " and "
                    + DeleteChat.count(frames, "token") + ". Give it a moment.", ChatFormatting.GOLD));
            return 1;
        } catch (IOException | RuntimeException e) {
            LOGGER.error("[Village delete] Restoring {} failed.", folder, e);
            return DeleteChat.fail(source, "Couldn't restore it: " + e.getMessage());
        }
    }

    /**
     * Queues one saved villager or frame for the dimension it was in ({@link VillageBackup#DIMENSION}; the village's
     * own for a backup from before that was written down). One whose dimension is gone counts as not put back.
     */
    private void queue(MinecraftServer server, CompoundTag saved, Set<UUID> seen) {
        if (!saved.hasUUID("UUID") || !seen.add(saved.getUUID("UUID"))) return;
        CompoundTag tag = saved.copy();
        ServerLevel in = level;
        if (tag.contains(VillageBackup.DIMENSION, Tag.TAG_STRING)) {
            ResourceLocation dimension = ResourceLocation.tryParse(tag.getString(VillageBackup.DIMENSION));
            tag.remove(VillageBackup.DIMENSION);
            in = dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        }
        if (in == null) {
            failed++;
            return;
        }
        ListTag pos = tag.getList("Pos", Tag.TAG_DOUBLE);
        boolean frame = EntityType.by(tag)
                .map(type -> type == EntityType.ITEM_FRAME || type == EntityType.GLOW_ITEM_FRAME).orElse(false);
        waiting.add(new Entry(tag, in, BlockPos.containing(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2)), frame));
    }

    static void tick() {
        if (running == null) return;
        VillageRestore restore = running;
        try {
            if (restore.step()) running = null;
        } catch (RuntimeException e) {
            // A damaged backup (a saved entry that doesn't read) stops the restore here instead of crashing the server.
            running = null;
            LOGGER.error("[Village delete] Restoring {} stopped partway.", restore.backup.getString("name"), e);
            restore.source.sendSystemMessage(DeleteChat.text("Putting the village back stopped partway ("
                    + e.getMessage() + "). " + restore.returned + " villagers and tokens are back; the rest are still "
                    + "in the backup. See the server log.", ChatFormatting.RED));
        }
    }

    /** True once everything is back. */
    private boolean step() {
        ticks++;
        if (ticks % 20 == 1) framesBack.forEach(FrameBack::hush);
        boolean framesLeft = waiting.stream().anyMatch(Entry::frame);
        if (!framesLeft && !entryBack) {
            entryBack = true;
            ticks = 0; // The people get their own wait.
            VillageManagerRegistry registry = VillageManagerRegistry.get(level.getServer());
            registry.restoreVillage(level, backup.getCompound("registry"));
            if (backup.contains(VillageBackup.STORAGE_LIMITS, Tag.TAG_COMPOUND)) {
                com.alex.test.village.building.StorageLimits.get(level.getServer())
                        .restoreVillage(backup.getCompound(VillageBackup.STORAGE_LIMITS));
            }
            joinRealmOwner(registry, registry.get(backup.getUUID("village")));
            for (FrameBack frame : framesBack) registry.onFrameTokenLeaving(frame.level(), frame.at()); // Every token is looked at again.
            return false;
        }
        for (Iterator<Entry> entries = waiting.iterator(); entries.hasNext(); ) {
            Entry entry = entries.next();
            if (framesLeft && !entry.frame()) continue;
            if (ticks % 20 == 1) hold(entry.level(), entry.at());
            if (!entry.level().areEntitiesLoaded(ChunkPos.asLong(entry.at()))) {
                if (ticks > WAIT_TICKS) {
                    entries.remove();
                    failed++;
                }
                continue;
            }
            entries.remove();
            boolean back = false;
            FrameBack frame = entry.frame() ? new FrameBack(entry.level(), entry.at(), isTownHall(entry)) : null;
            if (frame != null) frame.hush();
            try {
                back = put(entry);
            } catch (RuntimeException e) {
                LOGGER.warn("[Village delete] Could not put one back at {}: {}", entry.at().toShortString(), e.toString());
            }
            if (!back) failed++;
            else {
                returned++;
                if (frame != null) framesBack.add(frame);
            }
        }
        if (!entryBack || !waiting.isEmpty()) return false;
        LOGGER.info("[Village delete] Restore finished: {} back, {} not.", returned, failed);
        Component done = DeleteChat.text("The village is back: " + returned + " villagers and tokens returned"
                + (failed > 0 ? ", " + failed + " couldn't be (a missing wall or chunk; they are still in the backup)" : "")
                + ".", ChatFormatting.GREEN);
        source.sendSystemMessage(done);
        return true;
    }

    /**
     * A realm has one owner. If the other towns of this one's realm were handed on or given up while it was gone,
     * it follows them; with its old owner back in its claim the realm would have two, and then none counts.
     */
    private static void joinRealmOwner(VillageManagerRegistry registry, @Nullable VillageManager village) {
        if (village == null) return;
        VillageManager other = null;
        for (VillageManager town : registry.realmTowns(village.realmId())) {
            if (town != village) other = town;
        }
        if (other == null || Objects.equals(other.claim().ownerId(), village.claim().ownerId())) return;
        if (other.claim().hasOwner()) village.setClaimOwner(other.claim().ownerId(), other.claim().ownerName());
        else village.claim().clearOwner();
        registry.setDirty();
        LOGGER.info("[Village delete] The village put back now has its realm's owner: {}.",
                village.claim().hasOwner() ? village.claim().ownerName() : "nobody");
    }

    private static boolean isTownHall(Entry entry) {
        return ItemFrameTokenRegistry.tokenType(ItemStack.parseOptional(entry.level().registryAccess(),
                entry.tag().getCompound("Item"))) == ItemFrameTokenRegistry.TokenType.TOWN_HALL;
    }

    private boolean put(Entry entry) {
        ServerLevel level = entry.level();
        Entity there = level.getEntity(entry.tag().getUUID("UUID"));
        if (entry.frame() && there instanceof ItemFrame frame) {
            if (!frame.getItem().isEmpty()) return false; // Somebody put something else in it.
            frame.setItem(ItemStack.parseOptional(level.registryAccess(), entry.tag().getCompound("Item")), true);
            return true;
        }
        if (there != null) return false;
        Entity entity = EntityType.loadEntityRecursive(entry.tag(), level, loaded -> loaded);
        return entity != null && level.tryAddFreshEntityWithPassengers(entity);
    }

    /** Keeps a chunk and its entities loaded for 15 seconds. */
    static void hold(ServerLevel level, @Nullable BlockPos at) {
        if (at != null) level.getChunkSource().addRegionTicket(TicketType.PORTAL, new ChunkPos(at), 2, at);
    }
}
