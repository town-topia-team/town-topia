package com.alex.test.village.delete;

import com.alex.test.Config;
import com.alex.test.Tr;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.claims.ClaimRank;
import com.alex.test.village.claims.VillageClaim;
import com.alex.test.village.names.VillageNames;
import com.alex.test.village.raid.RaidManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * {@code /village delete}: removes a village for good. Taking the Town Hall's token out only pauses a village, so its
 * land, border and map marker stay. For operators (permission level 3), in steps:
 * <ol>
 *   <li>{@code /village delete}: what would go, with a code. Nothing happens yet.</li>
 *   <li>{@code /village delete confirm <code>}, within a minute and still standing in it: a 15 second countdown that
 *   everyone concerned sees.</li>
 *   <li>{@code /village delete cancel}, or whoever started it leaving the village, stops it.</li>
 *   <li>A backup is written ({@link VillageBackup}), its files copied in the background while the village stays as it
 *   is, and only when that worked the village goes: its saved entry,
 *   villagers, Mayor, visitors, Town Hall frame and hung tokens. Blocks, chests, animals and golems stay. People and
 *   tokens in unloaded chunks go when they load ({@link DeletedVillages}).</li>
 *   <li>{@code /village delete restore <backup>} puts it back ({@link VillageRestore}).</li>
 * </ol>
 */
public final class VillageDelete {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int PERMISSION = 3;
    private static final int COUNTDOWN_SECONDS = 15;
    private static final int CODE_TICKS = 60 * 20;
    /** A backup still not copied after this long fails, and nothing is deleted. */
    private static final int BACKUP_TIMEOUT_TICKS = 5 * 60 * 20;
    /** Operators this close to a paused village's Town Hall hear that it is not deleted. */
    private static final int HINT_RANGE = 128;
    /** One village repeats that line at most this often. */
    private static final int HINT_REST_TICKS = 10 * 60 * 20;
    private static final String CODE_LETTERS = "ABCDEFGHJKLMNPQRSTUVWXYZ";
    private static final String BUSY = "A village is being deleted right now. /village delete cancel stops it.";
    private static final String RAIDED = "There's a raid on this village. Wait until it's over.";
    /** Stands for the server console, which has no id. */
    private static final UUID CONSOLE = new UUID(0, 0);

    private record Request(UUID village, String code, int atTick) {}

    private static final class Countdown {
        private final CommandSourceStack source;
        private final UUID by;
        private final String byName;
        private final UUID village;
        private int ticks;
        /** Once the countdown is over: the backup being copied. The village goes when it is done. */
        @Nullable private VillageBackup.Job backup;

        private Countdown(CommandSourceStack source, UUID village) {
            this.source = source;
            this.by = id(source);
            this.byName = source.getTextName();
            this.village = village;
        }
    }

    private static final Map<UUID, Request> REQUESTS = new HashMap<>();
    private static final Map<UUID, Integer> HINTED_AT = new HashMap<>();
    @Nullable private static Countdown running;

    private VillageDelete() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("village").then(Commands.literal("delete")
                .requires(source -> source.hasPermission(PERMISSION) && Config.villageDelete())
                .executes(ctx -> ask(ctx.getSource()))
                .then(Commands.literal("confirm")
                        .then(Commands.argument("code", StringArgumentType.word())
                                .executes(ctx -> confirm(ctx.getSource(), StringArgumentType.getString(ctx, "code")))))
                .then(Commands.literal("cancel").executes(ctx -> cancel(ctx.getSource())))
                .then(Commands.literal("restore")
                        .executes(ctx -> listBackups(ctx.getSource()))
                        .then(Commands.argument("backup", StringArgumentType.greedyString())
                                .suggests((ctx, builder) -> SharedSuggestionProvider.suggest(
                                        VillageBackup.names(ctx.getSource().getServer()), builder))
                                .executes(ctx -> VillageRestore.start(ctx.getSource(),
                                        StringArgumentType.getString(ctx, "backup")))))));
    }

    // =========================================================================
    // A paused village is not a deleted one
    // =========================================================================

    /** The village just paused because its Town Hall is gone: operators near it hear how to delete it. */
    public static void onPaused(ServerLevel level, VillageManager village) {
        if (!Config.villageDelete()) return;
        int now = level.getServer().getTickCount();
        Integer last = HINTED_AT.get(village.getVillageId());
        if (last != null && now - last < HINT_REST_TICKS) return;
        HINTED_AT.put(village.getVillageId(), now);
        Component line = Tr.c("chat.dynamicvillages.delete.paused",
                "%s is only paused, not deleted: its villagers, land and border stay until its Town Hall works again.",
                VillageNames.get(village, VillageNames.Form.SENTENCE_START)).withStyle(ChatFormatting.GRAY)
                .append(" ")
                .append(DeleteChat.suggest(Tr.c("chat.dynamicvillages.delete.paused.button", "[Delete it for good]"),
                        "/village delete", Tr.c("chat.dynamicvillages.delete.paused.button.tooltip",
                                "Stand on its land. It shows what would go and asks first.")));
        BlockPos bell = village.getBellPos();
        for (ServerPlayer player : level.players()) {
            if (player.hasPermissions(PERMISSION) && (village.contains(player.blockPosition())
                    || bell != null && player.blockPosition().closerThan(bell, HINT_RANGE))) {
                player.sendSystemMessage(line);
            }
        }
    }

    // =========================================================================
    // The warning and its code
    // =========================================================================

    private static int ask(CommandSourceStack source) {
        VillageManager village = villageAt(source);
        if (village == null) {
            return DeleteChat.fail(source, "You're not standing in a village. Stand on the land of the one to delete "
                    + "(a paused village counts too).");
        }
        if (running != null) return DeleteChat.fail(source, BUSY);
        if (isRaided(village)) return DeleteChat.fail(source, RAIDED);
        StringBuilder code = new StringBuilder();
        for (int i = 0; i < 4; i++) {
            code.append(CODE_LETTERS.charAt(source.getLevel().getRandom().nextInt(CODE_LETTERS.length())));
        }
        REQUESTS.put(id(source), new Request(village.getVillageId(), code.toString(), source.getServer().getTickCount()));

        VillageClaim claim = village.claim();
        boolean paused = VillageManagerRegistry.get(source.getServer()).isVillageInactive(village.getVillageId());
        List<String> inside = new ArrayList<>();
        for (ServerPlayer player : source.getLevel().players()) {
            if (village.contains(player.blockPosition())) inside.add(player.getGameProfile().getName());
        }
        DeleteChat.line(source, DeleteChat.text("WARNING: DELETING A VILLAGE", ChatFormatting.RED)
                .withStyle(ChatFormatting.BOLD));
        DeleteChat.line(source, white("Village: ")
                .append(DeleteChat.text(VillageNames.plain(village, VillageNames.Form.TITLE), ChatFormatting.GOLD))
                .append(white(paused ? " (paused)" : "")));
        DeleteChat.line(source, white("Town Hall: " + village.getBellPos().toShortString() + "   Owner: ")
                .append(DeleteChat.text(claim.hasOwner() ? claim.ownerName() : "nobody", ChatFormatting.GOLD)));
        if (claim.hasOwner() && !claim.isOwner(id(source))) {
            DeleteChat.line(source, DeleteChat.text("This is " + claim.ownerName()
                    + "'s village, NOT yours. Make sure they know.", ChatFormatting.RED).withStyle(ChatFormatting.BOLD));
        }
        if (!inside.isEmpty()) DeleteChat.line(source, white("In it right now: " + String.join(", ", inside)));
        DeleteChat.line(source, DeleteChat.text("Deleted:", ChatFormatting.RED));
        DeleteChat.line(source, white(" - " + DeleteChat.count(village.getVillagerIds().size(), "villager")
                + " with everything they carry, the Mayor and visitors"));
        DeleteChat.line(source, white(" - the claim, its land and border, officers and friends, rules and settings"));
        DeleteChat.line(source, white(" - " + DeleteChat.count(buildings(source.getServer(), village), "building")
                + " on its list, and every token of the village hanging in a frame on its land"));
        DeleteChat.line(source, DeleteChat.text("Kept: ", ChatFormatting.GREEN)
                .append(white("all blocks and chests, animals and golems. Nothing protects them any more.")));
        DeleteChat.line(source, white("A backup is written first, in the background. /village delete restore puts "
                + "the village back, unless another one is in its place by then."));
        String command = "/village delete confirm " + code;
        DeleteChat.line(source, white("To go on, stay here and type within 60 seconds: ")
                .append(DeleteChat.suggest(Component.literal(command), command,
                        Component.literal("Puts the command in your chat box. Nothing happens until you send it."))));
        return 1;
    }

    private static int confirm(CommandSourceStack source, String typed) {
        Request request = REQUESTS.get(id(source));
        if (request == null) return DeleteChat.fail(source, "Type /village delete first and read what it says.");
        if (source.getServer().getTickCount() - request.atTick() > CODE_TICKS) {
            REQUESTS.remove(id(source));
            return DeleteChat.fail(source, "That code has run out (60 seconds). Type /village delete again.");
        }
        if (!request.code().equals(typed.toUpperCase(Locale.ROOT))) {
            return DeleteChat.fail(source, "That's not the code. Nothing was deleted.");
        }
        VillageManager village = VillageManagerRegistry.get(source.getServer()).get(request.village());
        if (village == null) return DeleteChat.fail(source, "That village is gone already.");
        if (villageAt(source) != village) {
            return DeleteChat.fail(source, "You've left the village. Nothing was deleted.");
        }
        if (isRaided(village)) return DeleteChat.fail(source, RAIDED);
        if (running != null) return DeleteChat.fail(source, BUSY);
        REQUESTS.remove(id(source));
        running = new Countdown(source, request.village());
        LOGGER.info("[Village delete] {} started deleting {} ({}).", running.byName,
                VillageNames.plain(village, VillageNames.Form.TITLE), request.village());
        return 1;
    }

    private static int cancel(CommandSourceStack source) {
        if (running != null) {
            stop(source.getServer(), source.getTextName() + " cancelled it");
            return 1;
        }
        if (REQUESTS.remove(id(source)) == null) return DeleteChat.fail(source, "No village is being deleted.");
        DeleteChat.line(source, DeleteChat.text("Cancelled. Nothing was deleted.", ChatFormatting.GREEN));
        return 1;
    }

    private static int listBackups(CommandSourceStack source) {
        List<String> names = VillageBackup.names(source.getServer());
        if (names.isEmpty()) return DeleteChat.fail(source, "No backups of deleted villages.");
        int older = VillageBackup.allNames(source.getServer()).size() - names.size();
        if (older > 0) {
            DeleteChat.line(source, white(DeleteChat.count(older, "older backup") + " not listed. Restore takes any "
                    + "folder name in deleted-villages: /village delete restore <folder>"));
        }
        DeleteChat.line(source, white("Backups of deleted villages (click to put the command in your chat box):"));
        for (String name : names) {
            DeleteChat.line(source, white(" - ").append(DeleteChat.suggest(Component.literal(name),
                    "/village delete restore " + name,
                    Component.literal("Brings back the village, its villagers and tokens."))));
        }
        return names.size();
    }

    // =========================================================================
    // The countdown
    // =========================================================================

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event) {
        VillageRestore.tick();
        Countdown countdown = running;
        if (countdown == null) return;
        boolean copied = countdown.backup != null && countdown.backup.done();
        if (countdown.ticks++ % 20 != 0 && !copied) return;
        MinecraftServer server = event.getServer();
        VillageManager village = VillageManagerRegistry.get(server).get(countdown.village);
        String stopped = whyStop(server, village, countdown);
        if (stopped != null) {
            stop(server, stopped);
            return;
        }
        VillageRestore.hold(village.getLevel(), hallFramePos(server, village)); // Loaded when its frame has to go.
        if (countdown.backup != null) {
            backupTick(server, village, countdown);
            return;
        }
        int left = COUNTDOWN_SECONDS - countdown.ticks / 20;
        if (left <= 0) {
            startBackup(server, village, countdown);
            return;
        }
        Component name = VillageNames.get(village, VillageNames.Form.IN_SENTENCE);
        Component title = Tr.c("chat.dynamicvillages.delete.title", "DELETING %s", name)
                .withStyle(ChatFormatting.RED, ChatFormatting.BOLD);
        Component subtitle = Component.literal(String.valueOf(left)).withStyle(ChatFormatting.GOLD);
        Component line = Tr.c("chat.dynamicvillages.delete.countdown", "%1$s is DELETING %2$s. Seconds left: %3$s",
                countdown.byName, name, left).withStyle(ChatFormatting.RED);
        Component lineWithCancel = line.copy().append(" ").append(DeleteChat.run(
                Tr.c("chat.dynamicvillages.delete.cancel", "[Cancel]"), "/village delete cancel",
                Tr.c("chat.dynamicvillages.delete.cancel.tooltip", "Stops it: nothing is deleted.")));
        boolean say = left == COUNTDOWN_SECONDS || left == 10 || left <= 5;
        for (ServerPlayer player : concerned(server, village, countdown)) {
            showTitle(player, title, subtitle);
            player.playNotifySound(SoundEvents.NOTE_BLOCK_BASS.value(), SoundSource.MASTER, 1f, left <= 5 ? 1.4f : 0.8f);
            if (say) player.sendSystemMessage(player.hasPermissions(PERMISSION) ? lineWithCancel : line);
        }
        if (say && countdown.by.equals(CONSOLE)) countdown.source.sendSystemMessage(line);
    }

    /** Why the countdown has to stop, or null to go on. */
    @Nullable
    private static String whyStop(MinecraftServer server, @Nullable VillageManager village, Countdown countdown) {
        if (village == null || village.getLevel() == null) return "it's gone";
        if (isRaided(village)) return "a raid has started";
        if (countdown.by.equals(CONSOLE)) return null;
        ServerPlayer player = server.getPlayerList().getPlayer(countdown.by);
        if (player == null) return countdown.byName + " left the game";
        if (player.level() != village.getLevel() || !village.contains(player.blockPosition())) {
            return countdown.byName + " left the village";
        }
        return player.hasPermissions(PERMISSION) ? null : countdown.byName + " isn't an operator any more";
    }

    private static void stop(MinecraftServer server, String why) {
        Countdown countdown = running;
        running = null;
        if (countdown == null) return;
        if (countdown.backup != null) VillageBackup.discard(countdown.backup);
        VillageManager village = VillageManagerRegistry.get(server).get(countdown.village);
        Component line = Tr.c("chat.dynamicvillages.delete.stopped",
                "Deleting the village was stopped (%s). Nothing was deleted.", why).withStyle(ChatFormatting.GREEN);
        for (ServerPlayer player : concerned(server, village, countdown)) {
            showTitle(player, Component.empty(), Component.empty());
            player.sendSystemMessage(line);
        }
        if (countdown.by.equals(CONSOLE)) countdown.source.sendSystemMessage(line);
        LOGGER.info("[Village delete] Stopped: {}.", why);
    }

    // =========================================================================
    // Backup, then gone
    // =========================================================================

    /**
     * The countdown is over: the world is saved and its files are copied in the background. The village stays as it
     * is until that is done ({@link #backupTick}), so the copied files hold it as it was before it was deleted.
     */
    private static void startBackup(MinecraftServer server, VillageManager village, Countdown countdown) {
        String name = VillageNames.plain(village, VillageNames.Form.TITLE);
        try {
            // Saved before the village's people and frames are looked for (in delete): saving can load waiting
            // chunks, and anyone who came in with them after the look would be missed by both the backup and the delete.
            // Brought back days later it must not be raided at once by somebody who was on his way then.
            if (village.getLevel() != null) village.raids().onVillageInactive(village.getLevel());
            countdown.backup = VillageBackup.start(server, village, name);
        } catch (IOException | RuntimeException e) {
            running = null; // Or it would count as still going, and try again every second.
            backupFailed(server, village, countdown, name, e);
            return;
        }
        Component line = Tr.c("chat.dynamicvillages.delete.backup_writing",
                "Writing the backup of %s in the background. The village is deleted as soon as it is done.",
                VillageNames.get(village, VillageNames.Form.IN_SENTENCE)).withStyle(ChatFormatting.GRAY);
        for (ServerPlayer player : concerned(server, village, countdown)) {
            if (player.hasPermissions(PERMISSION) || player.getUUID().equals(countdown.by)) {
                player.sendSystemMessage(line);
            }
        }
        if (countdown.by.equals(CONSOLE)) countdown.source.sendSystemMessage(line);
    }

    /** While the backup is copied: the village goes once it is done, or stays when it failed or took too long. */
    private static void backupTick(MinecraftServer server, VillageManager village, Countdown countdown) {
        VillageBackup.Job job = countdown.backup;
        String name = VillageNames.plain(village, VillageNames.Form.TITLE);
        if (!job.done()) {
            if (server.getTickCount() - job.startTick() < BACKUP_TIMEOUT_TICKS) return;
            running = null;
            VillageBackup.discard(job);
            backupFailed(server, village, countdown, name,
                    new IOException("the files were still not saved after 5 minutes"));
            return;
        }
        running = null;
        Throwable failure = job.failure();
        if (failure != null) {
            VillageBackup.discard(job);
            backupFailed(server, village, countdown, name, failure);
            return;
        }
        delete(server, village, countdown, job);
    }

    private static void backupFailed(MinecraftServer server, VillageManager village, Countdown countdown, String name,
                                     Throwable e) {
        LOGGER.error("[Village delete] The backup of {} failed, so nothing was deleted.", name, e);
        Component line = Tr.c("chat.dynamicvillages.delete.backup_failed",
                "The backup failed (%1$s), so %2$s was NOT deleted.", String.valueOf(e.getMessage()), name)
                .withStyle(ChatFormatting.RED);
        for (ServerPlayer player : concerned(server, village, countdown)) player.sendSystemMessage(line);
        if (countdown.by.equals(CONSOLE)) countdown.source.sendSystemMessage(line);
    }

    private static void delete(MinecraftServer server, VillageManager village, Countdown countdown,
                               VillageBackup.Job job) {
        UUID id = village.getVillageId();
        String name = VillageNames.plain(village, VillageNames.Form.TITLE);
        Component shownName = VillageNames.get(village, VillageNames.Form.SENTENCE_START);
        List<ServerPlayer> audience = concerned(server, village, countdown);
        VillageManagerRegistry registry = VillageManagerRegistry.get(server);
        // The frame the Town Hall token hangs in now, and the one the village was founded in (its id is that frame's
        // id). A moved token leaves the first one on the wall: a new token in it would found this village again.
        Set<UUID> hallFrames = new HashSet<>();
        hallFrames.add(id);
        UUID hallFrame = registry.getTownHallFrameId(id);
        if (hallFrame != null) hallFrames.add(hallFrame);

        // Emeralds paid for a bigger border that never came, and the posts at the edge. Only now that the copy has
        // worked, and still before village.nbt, so a village put back does not pay a second time.
        com.alex.test.village.cartography.BorderPosts.villageEnds(village, village.getLevel());
        List<Entity> people = new ArrayList<>();
        List<ItemFrame> frames = new ArrayList<>();
        // The Night Peddler is no villager and in no backup: he only packs up with the village he came to.
        List<Entity> peddlers = new ArrayList<>();
        DeletedVillages.Land land = DeletedVillages.Land.of(village);
        for (ServerLevel level : server.getAllLevels()) {
            for (Entity entity : level.getAllEntities()) {
                if (entity instanceof NpcEntity && id.equals(DeletedVillages.villageOf(entity))) {
                    people.add(entity);
                } else if (entity instanceof ItemFrame frame && (hallFrames.contains(frame.getUUID())
                        || DeletedVillages.isTokenOf(frame, level, id, land))) {
                    frames.add(frame);
                } else if (entity instanceof com.alex.test.entity.peddler.NightPeddlerEntity peddler
                        && id.equals(peddler.villageId())) {
                    peddlers.add(entity);
                }
            }
        }

        String folder;
        try {
            folder = VillageBackup.finish(server, job, village, name, countdown.byName, people, frames);
        } catch (IOException | RuntimeException e) {
            VillageBackup.discard(job);
            backupFailed(server, village, countdown, name, e);
            return;
        }

        // First of all: anyone and anything in unloaded chunks goes when it loads.
        DeletedVillages.get(server).add(id, folder, hallFrames, land);
        // A raid warning or a Bad Omen countdown may still have its bar up; nothing would take it down after this.
        village.raids().clearBar();
        // Its open building orders, while it still stands: their outlines and the tokens lying in them.
        com.alex.test.village.villagers.builder.project.BuildOrders.villageEnds(server, id);
        registry.deleteVillage(id);
        // Its storage limits are in the backup (VillageBackup.finish) and come back with a restore.
        com.alex.test.village.building.StorageLimits.get(server).forget(id);
        for (Entity person : people) {
            if (person instanceof LivingEntity living && living.isSleeping()) living.stopSleeping(); // Frees the bed.
            person.discard();
        }
        for (Entity peddler : peddlers) peddler.discard();
        for (ItemFrame frame : frames) {
            // A village takes its id from its Town Hall's frame: a new token in it would be the same village again.
            if (hallFrames.contains(frame.getUUID())) frame.discard();
            else frame.setItem(ItemStack.EMPTY, false);
        }
        // The village list and the deleted list go to disk now, not at the next autosave. Otherwise a crash before it,
        // after a chunk had already saved its villagers as gone, would bring the village back empty, and a village
        // that exists can't be restored from its backup.
        try {
            com.alex.test.village.golem.GolemBook.get(server).whileSavedAlone(() -> server.overworld().getDataStorage().save());
        } catch (RuntimeException e) {
            LOGGER.warn("[Village delete] Could not save the village list right away: {}", e.toString());
        }

        LOGGER.info("[Village delete] {} deleted {} ({}): {} people, {} token frames. Backup: {}", countdown.byName,
                name, id, people.size(), frames.size(), folder);
        Component line = Tr.c("chat.dynamicvillages.delete.done",
                "%s has been deleted. Its villagers and tokens in unloaded chunks go when they load.", shownName)
                .withStyle(ChatFormatting.GOLD);
        Component undo = Tr.c("chat.dynamicvillages.delete.backup", "Backup written: %s", "deleted-villages/" + folder)
                .withStyle(ChatFormatting.GRAY).append(" ")
                .append(DeleteChat.suggest(Tr.c("chat.dynamicvillages.delete.backup.button", "[Put it back]"),
                        "/village delete restore " + folder,
                        Tr.c("chat.dynamicvillages.delete.backup.button.tooltip",
                                "Puts the restore command in your chat box.")));
        for (ServerPlayer player : audience) {
            showTitle(player, Component.empty(), Component.empty());
            player.sendSystemMessage(line);
            if (player.hasPermissions(PERMISSION)) player.sendSystemMessage(undo);
        }
        if (countdown.by.equals(CONSOLE)) {
            countdown.source.sendSystemMessage(line);
            countdown.source.sendSystemMessage(undo);
        }
        pruneBackups(server, countdown, folder);
    }

    /** With a number set (deletedVillageBackups) only that many stay; operators hear when older ones went. */
    private static void pruneBackups(MinecraftServer server, Countdown countdown, String justWritten) {
        int keep = Config.deletedVillageBackups();
        VillageBackup.prune(server, keep, justWritten).whenCompleteAsync((removed, failed) -> {
            if (failed != null) {
                LOGGER.warn("[Village delete] Could not remove old backups: {}", failed.toString());
                return;
            }
            if (removed == null || removed == 0) return;
            Component line = Tr.c("chat.dynamicvillages.delete.pruned",
                    "Removed %1$s older backups of deleted villages. The newest %2$s stay (deletedVillageBackups in "
                            + "the common settings).", removed, keep).withStyle(ChatFormatting.GRAY);
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                if (player.hasPermissions(PERMISSION)) player.sendSystemMessage(line);
            }
            if (countdown.by.equals(CONSOLE)) countdown.source.sendSystemMessage(line);
        }, server);
    }

    /** Nothing half done carries over into the next world opened in the same game. */
    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        if (running != null && running.backup != null) VillageBackup.discard(running.backup);
        running = null;
        REQUESTS.clear();
        HINTED_AT.clear();
        VillageRestore.reset();
    }

    // =========================================================================
    // Lookups
    // =========================================================================

    /** The village on whose land the command is run: a running one before a paused one. */
    @Nullable
    private static VillageManager villageAt(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        BlockPos pos = BlockPos.containing(source.getPosition());
        VillageManagerRegistry registry = VillageManagerRegistry.get(source.getServer());
        VillageManager best = registry.findVillageAt(level, pos);
        if (best != null) return best;
        for (VillageManager village : registry.all()) {
            if (village.getLevel() != level || village.getBellPos() == null || !village.contains(pos)) continue;
            if (best == null || village.getBellPos().distSqr(pos) < best.getBellPos().distSqr(pos)) best = village;
        }
        return best;
    }

    /** A dormant village has no running buildings, so its saved ones count too. */
    private static int buildings(MinecraftServer server, VillageManager village) {
        CompoundTag saved = VillageManagerRegistry.get(server).saveVillage(village.getVillageId());
        int stored = saved == null ? 0 : saved.getList("entries", Tag.TAG_COMPOUND).getCompound(0)
                .getList("buildings", Tag.TAG_COMPOUND).size();
        return Math.max(stored, village.getBuildings().size());
    }

    private static boolean isRaided(VillageManager village) {
        RaidManager.Stage stage = village.raids().stage();
        // A paused village does not tick: a raid that only waits to go on there would forbid it for good.
        boolean paused = village.getLevel() != null && VillageManagerRegistry.get(village.getLevel().getServer()).isVillageInactive(village.getVillageId());
        return stage != RaidManager.Stage.IDLE && stage != RaidManager.Stage.WARNING
                || (paused ? com.alex.test.village.raid.TollerRaid.isFought(village) : com.alex.test.village.raid.TollerRaid.isOn(village));
    }

    private static BlockPos hallFramePos(MinecraftServer server, VillageManager village) {
        UUID frame = VillageManagerRegistry.get(server).getTownHallFrameId(village.getVillageId());
        BlockPos pos = frame == null ? null : village.getTownHallFramePos(frame);
        return pos != null ? pos : village.getBellPos();
    }

    /** Whoever started it, operators, everyone in the village, and its owner, officers and friends. */
    private static List<ServerPlayer> concerned(MinecraftServer server, @Nullable VillageManager village,
                                                Countdown countdown) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            boolean inVillage = village != null && (belongs(village.claim(), player.getUUID())
                    || player.level() == village.getLevel() && village.contains(player.blockPosition()));
            if (inVillage || player.getUUID().equals(countdown.by) || player.hasPermissions(PERMISSION)) out.add(player);
        }
        return out;
    }

    private static boolean belongs(VillageClaim claim, UUID player) {
        if (!claim.hasOwner()) return false;
        ClaimRank rank = claim.rankOf(player);
        return rank == ClaimRank.OWNER || rank == ClaimRank.OFFICER || rank == ClaimRank.FRIEND;
    }

    private static void showTitle(ServerPlayer player, Component title, Component subtitle) {
        player.connection.send(new ClientboundSetTitlesAnimationPacket(0, 30, 5));
        player.connection.send(new ClientboundSetSubtitleTextPacket(subtitle));
        player.connection.send(new ClientboundSetTitleTextPacket(title));
    }

    private static UUID id(CommandSourceStack source) {
        return source.getEntity() instanceof ServerPlayer player ? player.getUUID() : CONSOLE;
    }

    private static MutableComponent white(String text) {
        return DeleteChat.text(text, ChatFormatting.WHITE);
    }
}
