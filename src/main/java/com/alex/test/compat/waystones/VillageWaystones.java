package com.alex.test.compat.waystones;

import com.alex.test.Config;
import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.building.Building;
import com.alex.test.village.building.TownHallBuilding;
import com.alex.test.village.claims.ClaimRank;
import com.alex.test.village.claims.VillageClaim;
import com.alex.test.village.names.VillageNames;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import net.blay09.mods.waystones.api.IMutableWaystone;
import net.blay09.mods.waystones.api.IWaystone;
import net.blay09.mods.waystones.api.WaystoneStyles;
import net.blay09.mods.waystones.api.WaystonesAPI;
import net.blay09.mods.waystones.core.PlayerWaystoneManager;
import net.blay09.mods.waystones.core.WaystoneManager;
import net.blay09.mods.waystones.core.WaystoneSyncManager;
import net.blay09.mods.waystones.core.WaystoneTypes;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * A waystone for each village, when Waystones is installed ({@link WaystonesCompat}). Once the Town Hall is built,
 * a waystone named after the village is placed next to its bell and unlocked for its owner, officers and friends.
 * With {@link Config#waystoneShowsOwner()} the name ends with the owner's: "Village of Everton (Alex)". The name and
 * owner follow the village: a rename, a new owner, or the owner playing under a new name.
 *
 * <p>A broken waystone is not put back. Instead the next waystone one of the village's people (owner, officer or
 * friend) places on its land becomes the village's (a visitor's or anyone else's is never touched): renamed, owned by
 * the village's owner, and the placer is told so in chat. A placer who would rather keep it can give it back:
 * sneak-right-click it with an empty hand (or {@code /village waystone}) and pick "Give it back". It gets its own
 * name and owner again, is never linked again, and the village waits for its next waystone. Only the village's own
 * waystone is ever changed.
 */
final class VillageWaystones {

    /** How far {@code /village waystone} looks for a village. */
    private static final int INFO_RANGE = 256;

    private VillageWaystones() {}

    // ---------------------------------------------------------------------
    // Every few seconds
    // ---------------------------------------------------------------------

    static void tick(MinecraftServer server) {
        if (!Config.villageWaystones()) return;
        WaystoneData data = WaystoneData.get(server);
        for (VillageManager village : VillageManagerRegistry.get(server).all()) {
            ServerLevel level = village.getLevel();
            BlockPos bell = village.getBellPos();
            if (level == null || BlockPos.ZERO.equals(bell) || !level.isLoaded(bell)) continue;
            UUID placed = data.waystones.get(village.getVillageId());
            if (placed == null) {
                if (hasTownHall(village)) place(server, village, level, bell, data);
                continue;
            }
            IWaystone waystone = WaystonesAPI.getWaystone(server, placed).orElse(null);
            // Broken (never put back) or given back by its placer: wait for the next one.
            if (waystone == null || !waystone.isValid() || data.released.contains(placed)) {
                replacement(server, village, level, data);
                continue;
            }
            keepUp(server, village, waystone);
        }
    }

    /** Forgets villages that are gone. */
    static void forgetGoneVillages(MinecraftServer server) {
        Set<UUID> ids = new HashSet<>();
        for (VillageManager village : VillageManagerRegistry.get(server).all()) ids.add(village.getVillageId());
        WaystoneData.get(server).keepOnly(ids);
    }

    /** The village was renamed: its waystone takes the new name now. */
    static void rename(VillageManager village) {
        ServerLevel level = village.getLevel();
        if (!Config.villageWaystones() || level == null) return;
        IWaystone waystone = linked(level.getServer(), village, WaystoneData.get(level.getServer()));
        if (waystone instanceof IMutableWaystone mutable && setName(mutable, waystone, waystoneName(village))) changed(level.getServer(), waystone);
    }

    private static void place(MinecraftServer server, VillageManager village, ServerLevel level, BlockPos bell, WaystoneData data) {
        BlockPos spot = findSpot(village, level, bell);
        if (spot == null) return;
        try {
            IWaystone waystone = WaystonesAPI.placeWaystone(level, spot, WaystoneStyles.DEFAULT).orElse(null);
            if (waystone == null) return;
            data.waystones.put(village.getVillageId(), waystone.getWaystoneUid());
            data.originals.remove(village.getVillageId()); // the village's own: nothing to give back
            data.setDirty();
            keepUp(server, village, waystone);
            DynamicVillages.LOGGER.info("[Waystones] Placed a waystone for {} at {}",
                    VillageNames.plain(village, VillageNames.Form.TITLE), spot.toShortString());
        } catch (RuntimeException e) {
            DynamicVillages.LOGGER.warn("[Waystones] Could not place a waystone for {}",
                    VillageNames.plain(village, VillageNames.Form.TITLE), e);
        }
    }

    /**
     * The village has no waystone (broken, or given back). The first time, notes the waystones already on its land;
     * after that, the first waystone placed on its land by one of the village's people becomes the village's.
     * Anyone else's is noted too, so it is never linked later.
     */
    private static void replacement(MinecraftServer server, VillageManager village, ServerLevel level, WaystoneData data) {
        UUID villageId = village.getVillageId();
        Set<UUID> before = data.before.get(villageId);
        List<IWaystone> onLand = onLand(server, village, level);
        if (before == null) {
            Set<UUID> ids = new HashSet<>();
            for (IWaystone waystone : onLand) ids.add(waystone.getWaystoneUid());
            data.before.put(villageId, ids);
            data.setDirty();
            return;
        }
        Set<UUID> taken = new HashSet<>(data.waystones.values());
        for (IWaystone waystone : onLand) {
            UUID id = waystone.getWaystoneUid();
            if (before.contains(id) || data.released.contains(id)) continue;
            if (taken.contains(id) && !id.equals(data.waystones.get(villageId))) continue; // another village's
            UUID placer = waystone.getOwnerUid();
            if (placer == null || !belongs(village.claim(), placer)) {
                before.add(id); // not placed by one of the village's people: left alone for good
                data.setDirty();
                continue;
            }
            String oldName = waystone.getName() == null ? "" : waystone.getName();
            data.waystones.put(villageId, id);
            data.originals.put(villageId, new WaystoneData.Original(id, oldName, placer));
            data.before.remove(villageId);
            data.setDirty();
            keepUp(server, village, waystone);
            announceLinked(server, village, waystone, placer);
            DynamicVillages.LOGGER.info("[Waystones] {} has a new waystone at {} (placed by {})",
                    VillageNames.plain(village, VillageNames.Form.TITLE), waystone.getPos().toShortString(), nameOf(server, placer));
            return;
        }
    }

    /** The placer (and the village's people) are told it is the village's waystone now, and how to give it back. */
    private static void announceLinked(MinecraftServer server, VillageManager village, IWaystone waystone, UUID placer) {
        String where = waystone.getPos().toShortString();
        Component name = VillageNames.get(village, VillageNames.Form.IN_SENTENCE);
        ServerPlayer player = server.getPlayerList().getPlayer(placer);
        if (player != null) {
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.waystone.linked",
                            "Your waystone at %1$s is now the waystone of %2$s, as it is on the village's land. "
                                    + "To keep it as your own, give it back.", where, name)
                    .withStyle(ChatFormatting.AQUA)
                    .append(button(Tr.c("chat.dynamicvillages.waystone.give_back", " [Give it back]"),
                            Tr.c("chat.dynamicvillages.waystone.give_back.hover",
                                    "Keep it as your own waystone instead (you can also sneak-right-click it)"),
                            village)));
        }
        for (ServerPlayer member : members(server, village)) {
            if (member.getUUID().equals(placer)) continue;
            member.sendSystemMessage(Tr.c("chat.dynamicvillages.waystone.linked_others",
                    "The waystone %1$s placed at %2$s is now the waystone of %3$s.",
                    nameOf(server, placer), where, name).withStyle(ChatFormatting.AQUA));
        }
    }

    // ---------------------------------------------------------------------
    // Giving it back
    // ---------------------------------------------------------------------

    /** Sneak + right-click (empty hand) on a village's waystone: what it is, and "Give it back" for those who may. */
    static void onUse(PlayerInteractEvent.RightClickBlock event) {
        try {
            if (!Config.villageWaystones() || !(event.getEntity() instanceof ServerPlayer player)
                    || !(event.getLevel() instanceof ServerLevel level)) return;
            if (event.getHand() != InteractionHand.MAIN_HAND || !player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()) return;
            BlockPos pos = event.getPos();
            WaystoneData data = WaystoneData.get(level.getServer());
            for (VillageManager village : VillageManagerRegistry.get(level.getServer()).all()) {
                IWaystone waystone = linked(level.getServer(), village, data);
                if (waystone == null || !level.dimension().equals(waystone.getDimension())) continue;
                BlockPos at = waystone.getPos();
                if (!pos.equals(at) && !pos.equals(at.above()) && !pos.equals(at.below())) continue;
                if (!mayGiveBack(player, village, data)) return; // not theirs to change: the waystone's own screen as usual
                panel(player, village, data);
                event.setCanceled(true);
                event.setCancellationResult(InteractionResult.SUCCESS);
                return;
            }
        } catch (RuntimeException | LinkageError e) {
            DynamicVillages.LOGGER.warn("[Waystones] Sneak-click on a waystone failed", e);
        }
    }

    /** The player who placed it, the village's owner or an officer, or an operator. */
    private static boolean mayGiveBack(ServerPlayer player, VillageManager village, WaystoneData data) {
        if (player.hasPermissions(2)) return true;
        WaystoneData.Original original = data.originals.get(village.getVillageId());
        if (original != null && player.getUUID().equals(original.owner())) return true;
        if (!village.claim().hasOwner()) return false;
        ClaimRank rank = village.claim().rankOf(player.getUUID());
        return rank == ClaimRank.OWNER || rank == ClaimRank.OFFICER;
    }

    private static void panel(ServerPlayer player, VillageManager village, WaystoneData data) {
        WaystoneData.Original original = data.originals.get(village.getVillageId());
        Component name = VillageNames.get(village, VillageNames.Form.IN_SENTENCE);
        if (original == null) {
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.waystone.own",
                    "This is the waystone of %s, placed when its Town Hall was built.", name).withStyle(ChatFormatting.AQUA));
            return;
        }
        String who = nameOf(player.server, original.owner());
        player.sendSystemMessage(Tr.c("chat.dynamicvillages.waystone.placed_by",
                        "This is the waystone of %1$s, placed by %2$s.", name, who)
                .withStyle(ChatFormatting.AQUA)
                .append(button(Tr.c("chat.dynamicvillages.waystone.give_back_to", " [Give it back to %s]", who),
                        Tr.c("chat.dynamicvillages.waystone.give_back_to.hover",
                                "It gets its own name and owner back and stops being the village's waystone.\n"
                                        + "The next waystone the village's owner, an officer or a friend places becomes the village's."),
                        village)));
    }

    private static MutableComponent button(MutableComponent text, Component hover, VillageManager village) {
        return text.withStyle(style -> style.withColor(ChatFormatting.YELLOW).withUnderlined(true)
                .withClickEvent(new ClickEvent(ClickEvent.Action.RUN_COMMAND, "/village waystone giveback " + village.getVillageId()))
                .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, hover)));
    }

    /** {@code /village waystone giveback <village>}: the linked waystone goes back to its placer, with its old name. */
    private static int giveBack(ServerPlayer player, String villageId) {
        VillageManager village;
        try {
            village = VillageManagerRegistry.get(player.server).get(UUID.fromString(villageId));
        } catch (IllegalArgumentException e) {
            village = null;
        }
        if (village == null) {
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.waystone.unknown_village", "Unknown village.").withStyle(ChatFormatting.RED));
            return 0;
        }
        WaystoneData data = WaystoneData.get(player.server);
        UUID id = data.waystones.get(village.getVillageId());
        WaystoneData.Original original = data.originals.get(village.getVillageId());
        if (id == null || original == null || !id.equals(original.waystone()) || data.released.contains(id)) {
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.waystone.nothing_to_give_back",
                    "%s has no waystone a player placed to give back.",
                    VillageNames.get(village, VillageNames.Form.SENTENCE_START)).withStyle(ChatFormatting.RED));
            return 0;
        }
        if (!mayGiveBack(player, village, data)) {
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.waystone.give_back_refused",
                    "Only the player who placed it, or the village's owner or officers, can give it back.").withStyle(ChatFormatting.RED));
            return 0;
        }
        String who = nameOf(player.server, original.owner());
        IWaystone waystone = WaystonesAPI.getWaystone(player.server, id).orElse(null);
        if (waystone instanceof IMutableWaystone mutable && waystone.isValid()) {
            mutable.setName(original.name() == null || original.name().isBlank() ? who + "'s Waystone" : original.name());
            if (original.owner() != null) {
                mutable.setOwnerUid(original.owner());
            }
            changed(player.server, waystone);
        }
        data.released.add(id);
        data.originals.remove(village.getVillageId());
        // What is on its land now (this one too) is never linked: the village waits for its next waystone.
        Set<UUID> ids = new HashSet<>();
        if (village.getLevel() != null) {
            for (IWaystone other : onLand(player.server, village, village.getLevel())) ids.add(other.getWaystoneUid());
        }
        ids.add(id);
        data.before.put(village.getVillageId(), ids);
        data.setDirty();
        Component line = Tr.c("chat.dynamicvillages.waystone.given_back",
                "The waystone at %1$s is %2$s's own again. The next waystone the owner, an officer or a friend "
                        + "places on the land of %3$s becomes the village's.",
                waystone == null ? "?" : waystone.getPos().toShortString(), who,
                VillageNames.get(village, VillageNames.Form.IN_SENTENCE)).withStyle(ChatFormatting.AQUA);
        player.sendSystemMessage(line);
        for (ServerPlayer member : members(player.server, village)) {
            if (!member.getUUID().equals(player.getUUID())) member.sendSystemMessage(line);
        }
        DynamicVillages.LOGGER.info("[Waystones] {} gave the waystone of {} back to {}", player.getGameProfile().getName(),
                VillageNames.plain(village, VillageNames.Form.TITLE), who);
        return 1;
    }

    /** {@code /village waystone}: where the nearest village's waystone is, with "Give it back" for those who may. */
    private static int info(ServerPlayer player) {
        VillageManager village = VillageManagerRegistry.get(player.server)
                .findNearestVillage(player.serverLevel(), player.blockPosition(), INFO_RANGE);
        if (village == null) {
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.waystone.no_village", "You're not near a village.").withStyle(ChatFormatting.RED));
            return 0;
        }
        WaystoneData data = WaystoneData.get(player.server);
        IWaystone waystone = linked(player.server, village, data);
        if (waystone == null) {
            player.sendSystemMessage(Tr.c("chat.dynamicvillages.waystone.none",
                    "%s has no waystone right now: the next one its owner, an officer or a friend places on its land becomes the village's.",
                    VillageNames.get(village, VillageNames.Form.SENTENCE_START)).withStyle(ChatFormatting.GRAY));
            return 1;
        }
        player.sendSystemMessage(Tr.c("chat.dynamicvillages.waystone.at", "The waystone of %1$s is at %2$s.",
                VillageNames.get(village, VillageNames.Form.IN_SENTENCE), waystone.getPos().toShortString()).withStyle(ChatFormatting.AQUA));
        if (mayGiveBack(player, village, data)) panel(player, village, data);
        return 1;
    }

    static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("village")
                .then(Commands.literal("waystone")
                        .requires(source -> Config.villageWaystones())
                        .executes(ctx -> info(ctx.getSource().getPlayerOrException()))
                        .then(Commands.literal("giveback")
                                .then(Commands.argument("village", StringArgumentType.word())
                                        .executes(ctx -> giveBack(ctx.getSource().getPlayerOrException(),
                                                StringArgumentType.getString(ctx, "village")))))));
    }

    // ---------------------------------------------------------------------
    // Name, owner and unlocking
    // ---------------------------------------------------------------------

    /** "Village of Everton", or "Village of Everton (Alex)" with the owner shown; no brackets when nobody owns it. */
    static String waystoneName(VillageManager village) {
        String name = VillageNames.plain(village, VillageNames.Form.TITLE);
        VillageClaim claim = village.claim();
        if (Config.waystoneShowsOwner() && claim.hasOwner() && claim.ownerName() != null && !claim.ownerName().isBlank()) {
            return name + " (" + claim.ownerName() + ")";
        }
        return name;
    }

    /** Keeps the name and owner up to date, and unlocks it for the owner, officers and friends who are online. */
    private static void keepUp(MinecraftServer server, VillageManager village, IWaystone waystone) {
        if (waystone instanceof IMutableWaystone mutable) {
            boolean changed = setName(mutable, waystone, waystoneName(village));
            VillageClaim claim = village.claim();
            if (claim.hasOwner() && !claim.ownerId().equals(waystone.getOwnerUid())) {
                mutable.setOwnerUid(claim.ownerId());
                changed = true;
            }
            if (changed) changed(server, waystone);
        }
        for (ServerPlayer player : members(server, village)) {
            if (!WaystonesAPI.isWaystoneActivated(player, waystone)) {
                PlayerWaystoneManager.activateWaystone(player, waystone);
                WaystoneSyncManager.sendActivatedWaystones(player);
            }
        }
    }

    /** Whether the name was a new one. */
    private static boolean setName(IMutableWaystone mutable, IWaystone waystone, String name) {
        if (name.equals(waystone.getName())) return false;
        mutable.setName(name);
        return true;
    }

    /** Waystones 14 neither saves nor sends a changed name or owner by itself: do both. */
    private static void changed(MinecraftServer server, IWaystone waystone) {
        WaystoneManager.get(server).setDirty();
        WaystoneSyncManager.sendWaystoneUpdateToAll(server, waystone);
    }

    // ---------------------------------------------------------------------
    // Lookups
    // ---------------------------------------------------------------------

    /** The village's own waystone, standing and not given back; null for none. */
    @Nullable
    private static IWaystone linked(MinecraftServer server, VillageManager village, WaystoneData data) {
        UUID id = data.waystones.get(village.getVillageId());
        if (id == null || data.released.contains(id)) return null;
        return WaystonesAPI.getWaystone(server, id).filter(IWaystone::isValid).orElse(null);
    }

    private static boolean belongs(VillageClaim claim, UUID player) {
        if (!claim.hasOwner()) return false;
        ClaimRank rank = claim.rankOf(player);
        return rank == ClaimRank.OWNER || rank == ClaimRank.OFFICER || rank == ClaimRank.FRIEND;
    }

    /** The village's owner, officers and friends who are online. */
    private static List<ServerPlayer> members(MinecraftServer server, VillageManager village) {
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (belongs(village.claim(), player.getUUID())) out.add(player);
        }
        return out;
    }

    private static boolean hasTownHall(VillageManager village) {
        try {
            for (Building building : village.getBuildings()) {
                if (building instanceof TownHallBuilding && building.isValid()) return true;
            }
        } catch (RuntimeException ignored) {
            // Buildings changing under us: try again next time.
        }
        return false;
    }

    private static String nameOf(MinecraftServer server, @Nullable UUID player) {
        if (player == null) return "someone";
        ServerPlayer online = server.getPlayerList().getPlayer(player);
        if (online != null) return online.getGameProfile().getName();
        var cache = server.getProfileCache();
        if (cache != null) {
            var profile = cache.get(player);
            if (profile.isPresent()) return profile.get().getName();
        }
        return "its placer";
    }

    /** The village's land in chunks: {minX, minZ, maxX, maxZ}, or the bell's chunk when it has not been mapped yet. */
    private static int[] land(VillageManager village) {
        int[] chunks = village.landChunks();
        if (chunks != null && chunks.length == 4) return chunks;
        BlockPos bell = village.getBellPos();
        return new int[] {bell.getX() >> 4, bell.getZ() >> 4, bell.getX() >> 4, bell.getZ() >> 4};
    }

    /** Working waystones (not sharestones, warp plates and so on) on the village's land. */
    private static List<IWaystone> onLand(MinecraftServer server, VillageManager village, ServerLevel level) {
        int[] land = land(village);
        List<IWaystone> out = new ArrayList<>();
        WaystonesAPI.getWaystonesByType(server, WaystoneTypes.WAYSTONE).forEach(waystone -> {
            if (!waystone.isValid() || !level.dimension().equals(waystone.getDimension())) return;
            int chunkX = waystone.getPos().getX() >> 4;
            int chunkZ = waystone.getPos().getZ() >> 4;
            if (chunkX >= land[0] && chunkX <= land[2] && chunkZ >= land[1] && chunkZ <= land[3]) out.add(waystone);
        });
        return out;
    }

    /** An open spot near the bell: two blocks of air on solid ground, outside every building and not on the bell. */
    @Nullable
    private static BlockPos findSpot(VillageManager village, ServerLevel level, BlockPos bell) {
        for (int r = 2; r <= 8; r++) {
            for (int dx = -r; dx <= r; dx++) {
                for (int dz = -r; dz <= r; dz++) {
                    if (Math.max(Math.abs(dx), Math.abs(dz)) != r) continue;
                    for (int dy : new int[] {0, -1, 1, -2, 2}) {
                        BlockPos pos = bell.offset(dx, dy, dz);
                        if (fits(village, level, pos)) return pos;
                    }
                }
            }
        }
        return null;
    }

    private static boolean fits(VillageManager village, ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos)) return false;
        if (!level.getBlockState(pos).canBeReplaced() || !level.getFluidState(pos).isEmpty()) return false;
        if (!level.getBlockState(pos.above()).canBeReplaced() || !level.getFluidState(pos.above()).isEmpty()) return false;
        if (!level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) return false;
        if (village.isProtectedRoomBlock(pos) || village.isProtectedRoomBlock(pos.above())) return false;
        for (Building building : village.getBuildings()) {
            if (building.isInRoom(pos) || building.isNearRoom(pos)) return false;
        }
        return true;
    }
}
