package com.alex.test.command;

import com.alex.test.Config;
import com.alex.test.Tr;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.village.building.Building;
import com.alex.test.village.log.VillageLog;
import com.alex.test.village.names.VillageNames;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.slf4j.Logger;

import javax.annotation.Nullable;

/**
 * {@code /village size} tells the border of the village you stand in; {@code /village size <chunks>} lets its owner
 * (or an operator) make the border bigger or smaller, in chunks each way from the Town Hall, within the server's
 * limits. A bigger border never reaches into another village's land. A smaller one still keeps the standard square
 * free of other villages, so the village can always grow back, and never leaves a building outside.
 */
public final class VillageSizeCommands {

    private static final Logger LOGGER = LogUtils.getLogger();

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
                VillageNames.get(village, VillageNames.Form.TITLE), r, blocks(r)), false);
        if (village.getReservedChunkRadius() > r) {
            int kept = village.getReservedChunkRadius();
            source.sendSuccess(() -> Tr.c("chat.dynamicvillages.size.reserved",
                    "Other villages still keep %s chunks away, so it can grow back.", kept), false);
        }
        source.sendSuccess(() -> Tr.c("chat.dynamicvillages.size.limits",
                "The owner can pick %1$s to %2$s with /village size <chunks>.",
                Config.villageSizeMin(), Config.villageSizeMax()), false);
        return 1;
    }

    private static int resize(CommandSourceStack source, int chunks) {
        VillageManager village = villageAt(source);
        if (village == null) {
            source.sendFailure(Tr.c("chat.dynamicvillages.name.not_inside", "You're not inside a village."));
            return 0;
        }
        ServerPlayer player = source.getPlayer();
        if (player != null && !player.hasPermissions(2)
                && !(village.claim().hasOwner() && village.claim().isOwner(player.getUUID()))) {
            source.sendFailure(village.claim().hasOwner()
                    ? Tr.c("chat.dynamicvillages.size.owner_only",
                            "Only %s, the owner, or an operator can change the village's size.",
                            village.claim().ownerName())
                    : Tr.c("chat.dynamicvillages.size.op_only",
                            "Only an operator can change the size of a village nobody owns."));
            return 0;
        }
        int min = Config.villageSizeMin();
        int max = Config.villageSizeMax();
        if (chunks < min || chunks > max) {
            source.sendFailure(Tr.c("chat.dynamicvillages.size.range",
                    "Pick a size from %1$s to %2$s chunks each way.", min, max));
            return 0;
        }
        int old = village.getGraphChunkRadius();
        if (chunks == old) {
            source.sendFailure(Tr.c("chat.dynamicvillages.size.same",
                    "The border is already %s chunks each way.", chunks));
            return 0;
        }
        if (chunks < old) {
            int needed = chunksNeeded(village);
            if (chunks < needed) {
                source.sendFailure(Tr.c("chat.dynamicvillages.size.buildings_outside",
                        "That would leave buildings outside the border. The smallest it can be is %s.", needed));
                return 0;
            }
        }
        VillageManager blocker = VillageManagerRegistry.get(source.getServer()).resizeBlockedBy(village, chunks);
        if (blocker != null) {
            source.sendFailure(Tr.c("chat.dynamicvillages.size.overlap",
                    "That border would reach into %s's land.", VillageNames.get(blocker, VillageNames.Form.TITLE)));
            return 0;
        }
        village.resize(chunks);

        String who = player == null ? "The server" : player.getGameProfile().getName();
        LOGGER.info("[Village size] {} changed village {} at {} from {} to {} chunks each way", who,
                village.getVillageId(), village.getBellPos(), old, chunks);
        Component line = Tr.c(chunks > old ? "chat.dynamicvillages.size.grown_line" : "chat.dynamicvillages.size.shrunk_line",
                chunks > old ? "%1$s made the village bigger: %2$s chunks each way (%3$s x %3$s blocks)."
                        : "%1$s made the village smaller: %2$s chunks each way (%3$s x %3$s blocks).",
                who, chunks, blocks(chunks));
        if (village.getLevel() instanceof ServerLevel level) {
            BlockPos at = village.getBellPos() != null ? village.getBellPos() : BlockPos.ZERO;
            VillageLog.record(village, level, VillageLog.Kind.TOWN_HALL, line, null, at);
        }
        source.sendSuccess(() -> line, true);
        return 1;
    }

    /** The smallest border, in chunks each way, that still holds every building of the village. */
    private static int chunksNeeded(VillageManager village) {
        BlockPos center = village.getBellPos();
        int cx = center.getX() >> 4;
        int cz = center.getZ() >> 4;
        int needed = 0;
        for (Building building : village.getBuildings()) {
            needed = Math.max(needed, reach(building.getItemFramePos(), cx, cz));
            needed = Math.max(needed, reach(building.shellMin(), cx, cz));
            needed = Math.max(needed, reach(building.shellMax(), cx, cz));
        }
        return needed;
    }

    private static int reach(@Nullable BlockPos pos, int cx, int cz) {
        if (pos == null) return 0;
        return Math.max(Math.abs((pos.getX() >> 4) - cx), Math.abs((pos.getZ() >> 4) - cz));
    }

    private static int blocks(int chunks) {
        return (chunks * 2 + 1) * 16;
    }

    /** The village whose border holds the command's spot, running or paused; null for none. */
    @Nullable
    private static VillageManager villageAt(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        BlockPos pos = BlockPos.containing(source.getPosition());
        for (VillageManager village : VillageManagerRegistry.get(source.getServer()).all()) {
            if (village.getLevel() != level || village.getBellPos() == null) continue;
            if (village.contains(pos)) return village;
        }
        return null;
    }
}
