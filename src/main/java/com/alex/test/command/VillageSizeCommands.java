package com.alex.test.command;

import com.alex.test.Config;
import com.alex.test.Tr;
import com.alex.test.village.VillageBorder;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.cartography.BorderPosts;
import com.alex.test.village.names.VillageNames;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import javax.annotation.Nullable;
import com.alex.test.util.Legacy;

/**
 * {@code /village size} tells the border of the village you stand in; {@code /village size <chunks>} lets its owner
 * (or an operator) make the border bigger or smaller, in chunks each way from the Town Hall, within the server's
 * limits. Past the standard size only an operator grows it here: an owner orders that from the Cartographer
 * ({@link BorderPosts}). A bigger border never reaches into another village's land. A smaller one still keeps the standard square
 * free of other villages, so the village can always grow back, and never leaves a building outside.
 */
public final class VillageSizeCommands {

    private VillageSizeCommands() {}

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("village")
                .then(Commands.literal("size")
                        .executes(ctx -> show(ctx.getSource()))
                        .then(Commands.argument("chunks", IntegerArgumentType.integer(1, 64))
                                .executes(ctx -> resize(ctx.getSource(),
                                        IntegerArgumentType.getInteger(ctx, "chunks"))))));
    }

    /** "Oakvale's border reaches 9 chunks each way from its Town Hall (304 x 304 blocks)." */
    private static int show(CommandSourceStack source) {
        VillageManager village = villageAt(source);
        if (village == null) {
            source.sendFailure(Tr.c("chat.dynamicvillages.name.not_inside", "You're not inside a village."));
            return 0;
        }
        int r = village.getGraphChunkRadius();
        source.sendSuccess(() -> Tr.c("chat.dynamicvillages.size.show",
                "%1$s's border reaches %2$s chunks each way from its Town Hall (%3$s x %3$s blocks).",
                VillageNames.get(village, VillageNames.Form.TITLE), r, VillageBorder.blocks(r)), false);
        if (village.getReservedChunkRadius() > r) {
            int kept = village.getReservedChunkRadius();
            source.sendSuccess(() -> Tr.c("chat.dynamicvillages.size.reserved",
                    "Other villages still keep %s chunks away, so it can grow back.", kept), false);
        }
        Component lockLine = unprotected(village);
        if (lockLine != null) source.sendSuccess(() -> lockLine, false);
        source.sendSuccess(() -> Tr.c("chat.dynamicvillages.size.limits",
                "The owner can pick %1$s to %2$s with /village size <chunks>.",
                Config.villageSizeMin(), BorderPosts.freeUpTo(village)), false);
        if (Config.villageSizeMax() > BorderPosts.freeUpTo(village)) {
            source.sendSuccess(() -> Tr.c("chat.dynamicvillages.size.limits_cartographer",
                    "Bigger, up to %s, it grows through its Cartographer.", Config.villageSizeMax()), false);
        }
        return 1;
    }

    private static int resize(CommandSourceStack source, int chunks) {
        VillageManager village = villageAt(source);
        if (village == null) {
            source.sendFailure(Tr.c("chat.dynamicvillages.name.not_inside", "You're not inside a village."));
            return 0;
        }
        ServerPlayer player = source.getPlayer();
        if (player != null && !Legacy.hasPermission(player, 2)
                && !(village.claim().hasOwner() && village.claim().isOwner(player.getUUID()))) {
            source.sendFailure(village.claim().hasOwner()
                    ? Tr.c("chat.dynamicvillages.size.owner_only",
                            "Only %s, the owner, or an operator can change the village's size.",
                            village.claim().ownerName())
                    : Tr.c("chat.dynamicvillages.size.op_only",
                            "Only an operator can change the size of a village nobody owns."));
            return 0;
        }
        Component refused = VillageBorder.refusal(village, chunks);
        if (refused != null) {
            source.sendFailure(refused);
            return 0;
        }
        // Past the standard size the village grows through its Cartographer; an operator still says so here.
        if (player != null && !Legacy.hasPermission(player, 2) && chunks > village.getGraphChunkRadius()
                && chunks > BorderPosts.freeUpTo(village)) {
            source.sendFailure(Tr.c("chat.dynamicvillages.size.cartographer",
                    "Past %s chunks each way the village grows through its Cartographer: open the map in the Map Room and pick Border.",
                    BorderPosts.freeUpTo(village)));
            return 0;
        }
        Component line = VillageBorder.change(village, chunks, player == null ? "The server" : player.getGameProfile().name());
        source.sendSuccess(() -> line, true);
        Component lockLine = unprotected(village);
        if (lockLine != null) source.sendSuccess(() -> lockLine, false);
        return 1;
    }

    /**
     * An owned village whose border reaches past its lock (VillageManager.lockedLandChunks): the outer ring is
     * worked, not locked, except its own buildings. Null when the lock covers the whole border, or nobody owns it.
     * From the sizes, not the map: just after a resize the old map is still in use.
     */
    @Nullable
    private static Component unprotected(VillageManager village) {
        if (!village.hasWorkedRing()) return null;
        return Tr.c("chat.dynamicvillages.size.unprotected",
                "The claim protects %s chunks each way. Past that the land is the villagers' to work: only their own buildings there stay locked.",
                village.lockReachChunks()).withStyle(ChatFormatting.GRAY);
    }

    /**
     * The village whose border holds the command's spot, running or paused; a running one first, since a paused
     * village's land can overlap a running one's.
     */
    @Nullable
    private static VillageManager villageAt(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        BlockPos pos = BlockPos.containing(source.getPosition());
        VillageManagerRegistry registry = VillageManagerRegistry.get(source.getServer());
        VillageManager paused = null;
        for (VillageManager village : registry.all()) {
            if (village.getLevel() != level || village.getBellPos() == null || !village.contains(pos)) continue;
            if (!registry.isVillageInactive(village.getVillageId())) return village;
            if (paused == null) paused = village;
        }
        return paused;
    }
}
