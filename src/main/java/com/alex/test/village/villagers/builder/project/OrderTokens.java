package com.alex.test.village.villagers.builder.project;

import com.alex.test.Tr;
import com.alex.test.network.BuildOrderPayloads;
import com.alex.test.ui.BuilderDeskMenu;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.building.Building;
import com.alex.test.village.tokens.ItemFrameTokenRegistry;
import com.alex.test.village.tokens.ItemFrameTokenRegistry.TokenType;
import com.alex.test.village.tokens.VillageTokenBinding;
import com.alex.test.village.villagers.guard.behavior.GuardPostRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import javax.annotation.Nullable;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * The building token of an order ({@link OrderToken}) on the server: into the slot, out of it, back to its player, and
 * what the finished building still lacks. Server thread only.
 */
public final class OrderTokens {
    /** How often the desks are looked at for news, and the players for room for a token of theirs. */
    private static final int DESK_TICKS = 40, BACK_TICKS = 100;
    /** Just hung, the village needs a moment to look the room over: so long nothing is said. */
    private static final int SETTLE_TICKS = 200;

    /** Players who were told that there is no room for their token. */
    private static final Set<UUID> TOLD_FULL = new HashSet<>();

    private OrderTokens() {}

    // =========================================================================
    // What the building still lacks
    // =========================================================================

    /**
     * What this order's building still lacks to be one of the village's. While nobody is near, as it was last seen:
     * the village reads its saved buildings again only once their ground is loaded.
     */
    public static OrderToken.Hint hint(MinecraftServer server, BuildProjects.Project project) {
        OrderToken token = project.token;
        if (!token.hasPlace()) return OrderToken.Hint.NONE;
        VillageManager village = VillageManagerRegistry.get(server).get(project.villageId);
        ServerLevel level = village == null ? null : village.getLevel();
        if (level == null || !level.dimension().location().toString().equals(project.dimension)) return OrderToken.Hint.NONE;
        if (!level.isLoaded(project.origin) || !level.isLoaded(project.max())) return token.last;
        return token.last = look(level, village, project);
    }

    private static OrderToken.Hint look(ServerLevel level, VillageManager village, BuildProjects.Project project) {
        OrderToken token = project.token;
        if (token.kind() == TokenType.GUARD_POST) {
            for (BlockPos post : GuardPostRegistry.get(level).postPositionsInside(level, village)) {
                if (within(project, post, 1)) return OrderToken.Hint.NONE;
            }
        }
        Building broken = building(village, project);
        if (broken != null && broken.isValid()) return OrderToken.Hint.NONE;
        if (token.hungAt != null && level.getGameTime() < token.settledAt) return OrderToken.Hint.NONE;
        if (broken != null) {
            token.hungAt = broken.getItemFramePos();
            return OrderToken.Hint.HUNG;
        }
        if (token.hungAt != null) {
            ItemFrame frame = ItemFrameTokenRegistry.findExactFrameAt(level, token.hungAt);
            if (frame != null && ItemFrameTokenRegistry.isToken(frame.getItem())) return OrderToken.Hint.HUNG;
        }
        return OrderToken.Hint.HANG;
    }

    /**
     * The village's building that this order became: its door is one of the order's (what hangs elsewhere: its frame), and
     * it was not there before. One that counts goes before one that doesn't.
     */
    @Nullable
    public static Building building(VillageManager village, BuildProjects.Project project) {
        Building broken = null;
        TokenType kind = project.token.kind();
        for (Building building : village.getBuildings()) {
            if (project.older.contains(building.getItemFrameId())) continue;
            BlockPos door = building.getDoorPos(), frame = building.getItemFramePos();
            boolean here = door != null && within(project, door, 0)
                    || kind != null && !OrderToken.byDoor(kind) && frame != null && within(project, frame, 1);
            if (!here) continue;
            if (building.isValid()) return building;
            broken = building;
        }
        return broken;
    }

    /** Why this order's building can't be taken down now: the village uses it, or can't say yet. Null: it can. */
    @Nullable
    static Component inUse(MinecraftServer server, BuildProjects.Project project) {
        VillageManager village = VillageManagerRegistry.get(server).get(project.villageId);
        ServerLevel level = village == null ? null : village.getLevel();
        if (level == null || !level.dimension().location().toString().equals(project.dimension)) return null;
        if (building(village, project) != null) {
            return Tr.c("chat.dynamicvillages.builder.in_use_building", "%s is one of the village's buildings. Take its token out of the item frame first.", project.name);
        }
        for (BlockPos post : GuardPostRegistry.get(level).postPositionsInside(level, village)) {
            if (within(project, post, 1)) {
                return Tr.c("chat.dynamicvillages.builder.in_use_post", "A guard post hangs on %s. Take its token out of the item frame first.", project.name);
            }
        }
        BlockPos hung = project.token.hungAt;
        ItemFrame frame = hung == null || !level.hasChunkAt(hung) ? null : ItemFrameTokenRegistry.findExactFrameAt(level, hung);
        if (frame != null && ItemFrameTokenRegistry.isToken(frame.getItem())) {
            return Tr.c("chat.dynamicvillages.builder.in_use_token", "A token hangs on %s. Take its token out of the item frame first.", project.name);
        }
        BlockPos low = project.origin, high = project.max();
        for (VillageManager.Shell shell : village.waitingBuildingShells()) {
            if (shell.minX() <= high.getX() && shell.maxX() >= low.getX() && shell.minZ() <= high.getZ() && shell.maxZ() >= low.getZ()) {
                return Tr.c("chat.dynamicvillages.builder.not_looked", "The village has not looked at its buildings there yet. Go there once, then try again.");
            }
        }
        return null;
    }

    private static boolean within(BuildProjects.Project project, BlockPos pos, int more) {
        BlockPos low = project.origin, high = project.max();
        return pos.getX() >= low.getX() - more && pos.getX() <= high.getX() + more
                && pos.getY() >= low.getY() - more && pos.getY() <= high.getY() + more
                && pos.getZ() >= low.getZ() - more && pos.getZ() <= high.getZ() + more;
    }

    /** "Hang a Kitchen Token in an item frame next to the door to make it count.", or null when there is nothing to say. */
    @Nullable
    static Component line(MinecraftServer server, BuildProjects.Project project) {
        OrderToken token = project.token;
        return token.kind() == null ? null : OrderToken.words(hint(server, project), token.kind(), token.sure(), token.hungAt);
    }

    // =========================================================================
    // On the desk
    // =========================================================================

    /** This order takes a token now: it is still open, its token hangs by a door, and no building came of it yet. */
    private static boolean slot(BuildProjects.Project project, OrderToken.Hint hint, boolean finished) {
        return !finished && project.token.hangable() && (project.token.held() || hint == OrderToken.Hint.HANG);
    }

    /** What the desk shows of it to {@code player}. */
    static BuildOrderPayloads.TokenRow row(ServerPlayer player, BuildProjects.Project project, boolean finished) {
        OrderToken token = project.token;
        OrderToken.Hint hint = hint(player.server, project);
        token.shown = stamp(project, hint, finished);
        TokenType in = ItemFrameTokenRegistry.tokenType(token.stack());
        return new BuildOrderPayloads.TokenRow(token.kind(), token.sure(), slot(project, hint, finished), in,
                player.getUUID().equals(token.giver()), hint, token.hungAt);
    }

    private static int stamp(BuildProjects.Project project, OrderToken.Hint hint, boolean finished) {
        OrderToken token = project.token;
        int stamp = java.util.Objects.hash(token.kind(), token.held(), hint.ordinal(), token.hungAt,
                slot(project, hint, finished));
        return stamp == -1 ? 0 : stamp;
    }

    /** A building was registered, or a frame taken down: the open desks hear of it. */
    private static void refreshDesks(MinecraftServer server) {
        Set<UUID> seen = new HashSet<>();
        BuildProjects projects = BuildProjects.get(server);
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) {
            if (!(player.containerMenu instanceof BuilderDeskMenu desk)) continue;
            UUID village = desk.snapshot().villageId();
            if (village == null || !seen.add(village)) continue;
            boolean news = false;
            for (BuildProjects.Project project : projects.forVillage(village)) news |= changed(server, project, false);
            for (BuildProjects.Project project : projects.finishedOf(village)) news |= changed(server, project, true);
            if (news) BuildOrders.changed(server, village);
        }
    }

    /** Never shown yet: no news, whoever opens a desk is sent all of it. */
    private static boolean changed(MinecraftServer server, BuildProjects.Project project, boolean finished) {
        OrderToken token = project.token;
        return token.shown != -1 && token.shown != stamp(project, hint(server, project), finished);
    }

    // =========================================================================
    // Into the slot and out of it
    // =========================================================================

    /** The slot was clicked, empty: the token of the player's that fits best goes in. */
    static void putIn(ServerPlayer player, BuildProjects.Project project) {
        VillageManager village = VillageManagerRegistry.get(player.server).get(project.villageId);
        OrderToken token = project.token;
        if (village == null || token.kind() == null || token.held()) return;
        if (!slot(project, hint(player.server, project), false)) {
            BuildOrders.notice(player, false, Tr.c("chat.dynamicvillages.builder.has_token", "This building already has its token."));
            return;
        }
        Inventory pack = player.getInventory();
        int best = -1, bestFit = 0;
        boolean foreign = false, nobodys = false;
        for (int i = 0; i < pack.getContainerSize(); i++) {
            ItemStack stack = pack.getItem(i);
            int fit = token.fits(ItemFrameTokenRegistry.tokenType(stack));
            if (fit == 0) continue;
            if (!VillageTokenBinding.isBound(stack)) nobodys = true;
            else if (!VillageTokenBinding.matches(stack, village)) foreign = true;
            // Of two that fit as well, the one in hand.
            else if (fit > bestFit || fit == bestFit && i == pack.selected) {
                best = i;
                bestFit = fit;
            }
        }
        if (best < 0) {
            BuildOrders.notice(player, false, foreign ? Tr.c("chat.dynamicvillages.builder.token_foreign", "The token you carry belongs to another village.")
                    : nobodys ? Tr.c("chat.dynamicvillages.builder.token_nobodys", "The token you carry belongs to no village. Use one from this village's Mayor.")
                    : Tr.c("chat.dynamicvillages.builder.token_none", "You carry no %s. The Mayor sells them.", OrderToken.name(token.kind())));
            return;
        }
        List<ItemStack> before = BuildOrders.inventoryCopy(player);
        ItemStack one = ItemFrameTokenRegistry.withoutRegistrationGlint(pack.getItem(best).split(1));
        pack.setChanged();
        token.put(one, player.getUUID());
        project.lookAgain();
        BuildProjects.get(player.server).touched();
        BuildOrders.sendChangedSlots(player, before);
        TokenType in = ItemFrameTokenRegistry.tokenType(one);
        BuildOrders.notice(player, true, Tr.c("chat.dynamicvillages.builder.token_in", "The Builder hangs your %s when %s is done.", OrderToken.name(in == null ? token.kind() : in), project.name));
    }

    /** The slot was clicked with a token in it: back to whoever gave it, and to nobody else. */
    static void takeOut(ServerPlayer player, BuildProjects.Project project) {
        OrderToken token = project.token;
        if (!token.held()) return;
        if (token.giver() != null && !token.giver().equals(player.getUUID())) {
            String giver = BuildOrders.playerName(player.server, token.giver());
            BuildOrders.notice(player, false, Tr.c("chat.dynamicvillages.builder.token_not_yours", "Only %s can take this token back.", giver.equals(BuildOrders.SOMEONE) ? BuildOrders.someone() : giver));
            return;
        }
        if (!hasRoom(player, token.stack())) {
            BuildOrders.notice(player, false, BuildOrders.noRoom());
            return;
        }
        List<ItemStack> before = BuildOrders.inventoryCopy(player);
        Component name = name(token.stack());
        ItemStack stack = token.take();
        if (!player.getInventory().add(stack) || !stack.isEmpty()) {
            // Can't be, there was room. Whatever happens, it is not lost.
            token.put(stack, player.getUUID());
            BuildOrders.notice(player, false, BuildOrders.noRoom());
            return;
        }
        project.shortOf.remove(net.minecraft.world.item.Items.ITEM_FRAME);
        project.lookAgain();
        BuildProjects.get(player.server).touched();
        BuildOrders.sendChangedSlots(player, before);
        BuildOrders.notice(player, true, Tr.c("chat.dynamicvillages.builder.token_back", "Took back your %s", name));
    }

    private static Component name(ItemStack token) {
        TokenType type = ItemFrameTokenRegistry.tokenType(token);
        return type == null ? token.getHoverName() : OrderToken.name(type);
    }

    /** Asked before every hand over: with a full pack in Creative, Minecraft takes the item and throws it away. */
    static boolean hasRoom(ServerPlayer player, ItemStack stack) {
        Inventory pack = player.getInventory();
        return pack.getFreeSlot() >= 0 || pack.getSlotWithRemainingSpace(stack) >= 0;
    }

    // =========================================================================
    // Back to its player
    // =========================================================================

    /** The tokens that go back to this player, as many as there is room for; the others wait, saved with the world. */
    public static void handOver(ServerPlayer player) {
        BuildProjects projects = BuildProjects.get(player.server);
        List<ItemStack> owed = projects.owedTo(player.getUUID());
        if (owed.isEmpty() || !player.isAlive()) return;
        List<ItemStack> before = BuildOrders.inventoryCopy(player);
        Component given = null, kept = null;
        for (Iterator<ItemStack> each = owed.iterator(); each.hasNext(); ) {
            ItemStack token = each.next();
            Component name = name(token);
            ItemStack out = token.copy();
            if (!hasRoom(player, token) || !player.getInventory().add(out) || !out.isEmpty()) {
                kept = name;
                continue;
            }
            each.remove();
            given = name;
        }
        if (given != null) {
            projects.settled(player.getUUID());
            BuildOrders.sendChangedSlots(player, before);
            tell(player, true, Tr.c("chat.dynamicvillages.builder.token_given", "The Builder gave your %s back.", given));
        }
        if (kept == null) TOLD_FULL.remove(player.getUUID());
        else if (TOLD_FULL.add(player.getUUID())) {
            tell(player, false, Tr.c("chat.dynamicvillages.builder.token_kept", "Your inventory is full. The Builder keeps your %s until you have room.", kept));
        }
    }

    /** In the chat; with a desk open, there: the chat is behind it. */
    static void tell(ServerPlayer player, boolean ok, Component text) {
        if (player.containerMenu instanceof BuilderDeskMenu) BuildOrders.notice(player, ok, text);
        else player.displayClientMessage(text, false);
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        int now = server.getTickCount();
        if (now % DESK_TICKS == 0) {
            refreshDesks(server);
            OrderNews.tell(server);
        }
        if (now % BACK_TICKS == 0 && BuildProjects.get(server).owesAny()) {
            for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers())) handOver(player);
        }
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        TOLD_FULL.clear();
        OrderNews.forgetAll();
    }

    /** The Builder hung this order's token in this frame just now. */
    public static void hung(BuildProjects.Project project, BlockPos frame, long now) {
        project.token.hungAt = frame.immutable();
        project.token.settledAt = now + SETTLE_TICKS;
    }
}
