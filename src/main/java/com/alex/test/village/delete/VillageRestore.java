package com.alex.test.village.delete;

import com.alex.test.village.VillageManagerRegistry;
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
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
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

    private record Entry(CompoundTag tag, BlockPos at, boolean frame) {}

    @Nullable private static VillageRestore running;

    private final CommandSourceStack source;
    private final ServerLevel level;
    private final CompoundTag backup;
    private final List<Entry> waiting = new ArrayList<>();
    private final List<BlockPos> framesBack = new ArrayList<>();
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
        if (!VillageBackup.names(server).contains(folder)) {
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
            if (registry.overlapsActiveVillage(level, BlockPos.of(backup.getLong("bell")), backup.getInt("radius"))) {
                return DeleteChat.fail(source,
                        "Another village is in its place, or too close. It can't come back while that one is there.");
            }
            VillageRestore restore = new VillageRestore(source, level, backup);
            Set<UUID> seen = new HashSet<>();
            for (Tag frame : backup.getList("frames", Tag.TAG_COMPOUND)) restore.queue((CompoundTag) frame, seen);
            for (Tag person : backup.getList("people", Tag.TAG_COMPOUND)) restore.queue((CompoundTag) person, seen);
            for (CompoundTag late : VillageBackup.readLate(server, folder)) restore.queue(late, seen);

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

    private void queue(CompoundTag tag, Set<UUID> seen) {
        if (!tag.hasUUID("UUID") || !seen.add(tag.getUUID("UUID"))) return;
        ListTag pos = tag.getList("Pos", Tag.TAG_DOUBLE);
        boolean frame = EntityType.by(tag)
                .map(type -> type == EntityType.ITEM_FRAME || type == EntityType.GLOW_ITEM_FRAME).orElse(false);
        waiting.add(new Entry(tag, BlockPos.containing(pos.getDouble(0), pos.getDouble(1), pos.getDouble(2)), frame));
    }

    static void tick() {
        if (running != null && running.step()) running = null;
    }

    /** True once everything is back. */
    private boolean step() {
        ticks++;
        boolean framesLeft = waiting.stream().anyMatch(Entry::frame);
        if (!framesLeft && !entryBack) {
            entryBack = true;
            ticks = 0; // The people get their own wait.
            VillageManagerRegistry registry = VillageManagerRegistry.get(level.getServer());
            registry.restoreVillage(level, backup.getCompound("registry"));
            for (BlockPos frame : framesBack) registry.onFrameTokenLeaving(level, frame); // Every token is looked at again.
            return false;
        }
        for (Iterator<Entry> entries = waiting.iterator(); entries.hasNext(); ) {
            Entry entry = entries.next();
            if (framesLeft && !entry.frame()) continue;
            if (ticks % 20 == 1) hold(level, entry.at());
            if (!level.areEntitiesLoaded(ChunkPos.asLong(entry.at()))) {
                if (ticks > WAIT_TICKS) {
                    entries.remove();
                    failed++;
                }
                continue;
            }
            entries.remove();
            boolean back = false;
            try {
                back = put(entry);
            } catch (RuntimeException e) {
                LOGGER.warn("[Village delete] Could not put one back at {}: {}", entry.at().toShortString(), e.toString());
            }
            if (!back) failed++;
            else {
                returned++;
                if (entry.frame()) framesBack.add(entry.at());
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

    private boolean put(Entry entry) {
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
