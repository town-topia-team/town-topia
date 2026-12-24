package com.alex.test.village.delete;

import com.alex.test.village.VillageManager;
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
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntitySpawnRequest;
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
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import com.alex.test.util.Legacy;
import com.alex.test.util.LegacyEntityFix;
import com.alex.test.util.LegacyNbt;
import net.minecraft.world.entity.EntityTypes;

/**
 * Puts a deleted village back from its backup, over a few ticks: its token frames first, then its saved entry (so it
 * finds its Town Hall and buildings), then its people. Each waits until the entities of its chunk are loaded, so
 * nothing is put there twice.
 */
final class VillageRestore {

    private static final Logger LOGGER = LogUtils.getLogger();
    /** How long one villager or frame waits for its chunk before it is left in the backup. */
    private static final int WAIT_TICKS = 1200;

    /** One villager or frame to put back, in the dimension it was saved in. */
    private record Entry(CompoundTag tag, ServerLevel level, BlockPos at, boolean frame) {}

    private record FrameBack(ServerLevel level, BlockPos at) {}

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
            UUID id = LegacyNbt.getUUID(backup, "village");
            VillageManagerRegistry registry = VillageManagerRegistry.get(server);
            if (registry.get(id) != null) {
                return DeleteChat.fail(source, "That village exists: it doesn't need putting back.");
            }
            ServerLevel level = server.getLevel(ResourceKey.create(Registries.DIMENSION,
                    Identifier.parse(backup.getStringOr("dimension", ""))));
            if (level == null) {
                return DeleteChat.fail(source, "Its dimension (" + backup.getStringOr("dimension", "") + ") doesn't exist any more.");
            }
            // A village made smaller (/village size) still holds its reserved square: that must be free too.
            int radius = Math.max(backup.getIntOr("radius", 0),
                    LegacyNbt.list(backup.getCompoundOrEmpty("registry"), "entries", Tag.TAG_COMPOUND)
                            .getCompoundOrEmpty(0).getIntOr("reserved_radius", 0));
            if (registry.overlapsActiveVillage(level, BlockPos.of(backup.getLongOr("bell", 0L)), radius)) {
                return DeleteChat.fail(source,
                        "Another village is in its place, or too close. It can't come back while that one is there.");
            }
            VillageRestore restore = new VillageRestore(source, level, backup);
            Set<UUID> seen = new HashSet<>();
            for (Tag frame : LegacyNbt.list(backup, "frames", Tag.TAG_COMPOUND)) restore.queue(server, (CompoundTag) frame, seen);
            for (Tag person : LegacyNbt.list(backup, "people", Tag.TAG_COMPOUND)) restore.queue(server, (CompoundTag) person, seen);
            for (CompoundTag late : VillageBackup.readLate(server, folder)) restore.queue(server, late, seen);

            DeletedVillages.get(server).remove(id);
            running = restore;
            int frames = (int) restore.waiting.stream().filter(Entry::frame).count();
            LOGGER.info("[Village delete] {} is putting {} ({}) back from {}.", source.getTextName(),
                    backup.getStringOr("name", ""), id, folder);
            DeleteChat.line(source, DeleteChat.text("Putting " + backup.getStringOr("name", "") + " back: "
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
        if (!LegacyNbt.hasUUID(saved, "UUID") || !seen.add(LegacyNbt.getUUID(saved, "UUID"))) return;
        CompoundTag tag = upgraded(saved.copy());
        ServerLevel in = level;
        if (LegacyNbt.contains(tag, VillageBackup.DIMENSION, Tag.TAG_STRING)) {
            Identifier dimension = Identifier.tryParse(tag.getStringOr(VillageBackup.DIMENSION, ""));
            tag.remove(VillageBackup.DIMENSION);
            in = dimension == null ? null : server.getLevel(ResourceKey.create(Registries.DIMENSION, dimension));
        }
        if (in == null) {
            failed++;
            return;
        }
        ListTag pos = LegacyNbt.list(tag, "Pos", Tag.TAG_DOUBLE);
        boolean frame = Legacy.entityType(tag.getStringOr("id", ""))
                .map(type -> type == EntityTypes.ITEM_FRAME || type == EntityTypes.GLOW_ITEM_FRAME).orElse(false);
        waiting.add(new Entry(tag, in, BlockPos.containing(pos.getDoubleOr(0, 0d), pos.getDoubleOr(1, 0d), pos.getDoubleOr(2, 0d)), frame));
    }

    /**
     * A backup made on 1.21.1 holds its villagers and frames as that version saved them. They are upgraded the way
     * an old entity chunk is ({@link LegacyEntityFix}); as they are, a frame would come back off its wall and a
     * villager without what it wears and holds. Saves made on 26.3 pass through untouched.
     */
    // Tried on 12-24, all as before: put back on 26.3 a village deleted on 1.21.1: its frames sit on their walls, its villagers keep their gear
    private static CompoundTag upgraded(CompoundTag saved) {
        // 1.21.1 saved every entity's "FallDistance"; 26.3 saves "fall_distance"
        if (!saved.contains("FallDistance") || saved.contains("fall_distance")) return saved;
        try {
            ListTag entities = new ListTag();
            entities.add(saved.copy());
            CompoundTag chunk = new CompoundTag();
            chunk.put("Entities", entities);
            LegacyEntityFix.disguise(chunk);
            CompoundTag fixed = DataFixTypes.ENTITY_CHUNK.updateToCurrentVersion(DataFixers.getDataFixer(), chunk,
                    LegacyNbt.DATA_VERSION_1_21_1);
            LegacyEntityFix.restore(fixed);
            ListTag out = LegacyNbt.list(fixed, "Entities", Tag.TAG_COMPOUND);
            return out.isEmpty() ? saved : out.getCompoundOrEmpty(0);
        } catch (RuntimeException e) {
            LOGGER.warn("[Village delete] Could not upgrade one saved by an older version; put back as it was saved: {}",
                    e.toString());
            return saved;
        }
    }

    static void tick() {
        if (running == null) return;
        VillageRestore restore = running;
        try {
            if (restore.step()) running = null;
        } catch (RuntimeException e) {
            // A damaged backup (a saved entry that doesn't read) stops the restore here instead of crashing the server.
            running = null;
            LOGGER.error("[Village delete] Restoring {} stopped partway.", restore.backup.getStringOr("name", ""), e);
            restore.source.sendSystemMessage(DeleteChat.text("Putting the village back stopped partway ("
                    + e.getMessage() + "). " + restore.returned + " villagers and tokens are back; the rest are still "
                    + "in the backup. See the server log.", ChatFormatting.RED));
        }
    }

    /** True once everything is back. */
    private boolean step() {
        ticks++;
        boolean framesLeft = waiting.stream().anyMatch(Entry::frame);
        if (!framesLeft && !entryBack) {
            entryBack = true;
            ticks = 0; // The people get their own wait.
            VillageManagerRegistry registry = VillageManagerRegistry.get(level.getServer());
            registry.restoreVillage(level, backup.getCompoundOrEmpty("registry"));
            joinRealmOwner(registry, registry.get(LegacyNbt.getUUID(backup, "village")));
            for (FrameBack frame : framesBack) registry.onFrameTokenLeaving(frame.level(), frame.at()); // Every token is looked at again.
            return false;
        }
        for (Iterator<Entry> entries = waiting.iterator(); entries.hasNext(); ) {
            Entry entry = entries.next();
            if (framesLeft && !entry.frame()) continue;
            if (ticks % 20 == 1) hold(entry.level(), entry.at());
            if (!entry.level().areEntitiesLoaded(ChunkPos.pack(entry.at()))) {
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
                if (entry.frame()) framesBack.add(new FrameBack(entry.level(), entry.at()));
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

    private boolean put(Entry entry) {
        ServerLevel level = entry.level();
        Entity there = level.getEntity(LegacyNbt.getUUID(entry.tag(), "UUID"));
        if (entry.frame() && there instanceof ItemFrame frame) {
            if (!frame.getItem().isEmpty()) return false; // Somebody put something else in it.
            // Minecraft wrote this item, and upgraded() brought an old frame up to date: read as this version's,
            // or from 1.21.1's version in the rare case that upgrade failed and the frame is still as it was saved.
            int savedWith = entry.tag().contains("fall_distance") ? LegacyNbt.dataVersion() : LegacyNbt.DATA_VERSION_1_21_1;
            frame.setItem(LegacyNbt.parseItemOptional(level.registryAccess(), entry.tag().getCompoundOrEmpty("Item"), savedWith), true);
            return true;
        }
        if (there != null) return false;
        // The checks are skipped as 1.21.1 had none here: Peaceful must not keep anyone in the backup.
        Entity entity = EntityType.loadEntityRecursive(entry.tag(), level,
                new EntitySpawnRequest(EntitySpawnReason.LOAD, true), loaded -> loaded);
        return entity != null && level.tryAddFreshEntityWithPassengers(entity);
    }

    /** Keeps a chunk and its entities loaded for 15 seconds. */
    static void hold(ServerLevel level, @Nullable BlockPos at) {
        if (at != null) level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, ChunkPos.containing(at), 2);
    }
}
