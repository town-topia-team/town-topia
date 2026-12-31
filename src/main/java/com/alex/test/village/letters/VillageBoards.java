package com.alex.test.village.letters;

import com.alex.test.Tr;
import com.alex.test.block.VillageBoardBlock;
import com.alex.test.block.VillageBoardBlockEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

import java.util.ArrayList;
import java.util.List;
import javax.annotation.Nullable;

/** The Village Boards that stand in a village: where they are, what they show, and opening one. */
public final class VillageBoards {

    private VillageBoards() {}

    public static void placed(ServerLevel level, BlockPos pos, @Nullable LivingEntity by) {
        VillageManager village = VillageManagerRegistry.get(level.getServer()).findVillageAt(level, pos);
        if (village == null) {
            if (by instanceof ServerPlayer player) {
                player.displayClientMessage(Tr.c("chat.dynamicvillages.board.no_village",
                        "This board stands outside every village. Put it inside one to get letters.").withStyle(ChatFormatting.YELLOW), true);
            }
            return;
        }
        remember(village, level, pos);
    }

    /** A board whose chunk came in: known to its village again, and showing what hangs there today. */
    public static void loaded(ServerLevel level, VillageBoardBlockEntity board) {
        // The villages are read before the chunks around players, but a board may load while its village still starts.
        VillageManager village = VillageManagerRegistry.get(level.getServer()).findVillageAt(level, board.getBlockPos());
        if (village == null) return;
        LettersData data = LettersData.get(level.getServer());
        if (data.of(village).boards.add(board.getBlockPos().asLong())) data.setDirty();
        fill(data.of(village), board);
    }

    private static void remember(VillageManager village, ServerLevel level, BlockPos pos) {
        LettersData data = LettersData.get(level.getServer());
        if (data.of(village).boards.add(pos.asLong())) data.setDirty();
        if (level.getBlockEntity(pos) instanceof VillageBoardBlockEntity board) fill(data.of(village), board);
    }

    private static void fill(VillageLetters letters, VillageBoardBlockEntity board) {
        List<String> names = new ArrayList<>();
        for (Newcomer who : letters.letters) names.add(who.name());
        board.show(names, letters.wanted());
    }

    /** Something hangs there or no longer does: every board that is loaded shows it. Forgets boards that are gone. */
    public static void changed(VillageManager village, ServerLevel level) {
        LettersData data = LettersData.get(level.getServer());
        VillageLetters letters = data.of(village);
        for (BlockPos pos : standing(village, level)) {
            if (level.getBlockEntity(pos) instanceof VillageBoardBlockEntity board) fill(letters, board);
        }
    }

    /** The loaded ones. */
    static List<BlockPos> standing(VillageManager village, ServerLevel level) {
        LettersData data = LettersData.get(level.getServer());
        List<BlockPos> out = new ArrayList<>();
        boolean gone = data.of(village).boards.removeIf(packed -> {
            BlockPos pos = BlockPos.of(packed);
            if (!level.isLoaded(pos)) return false;
            boolean there = VillageBoardBlock.isMain(level.getBlockState(pos));
            if (there) out.add(pos);
            return !there;
        });
        if (gone) data.setDirty();
        return out;
    }

    /** The village's one free board was handed out: in its gift chest or by the Mayor. */
    public static boolean taken(VillageManager village) {
        return !(village.getLevel() instanceof ServerLevel level) || LettersData.get(level.getServer()).of(village).boardTaken;
    }

    public static void markTaken(VillageManager village) {
        if (!(village.getLevel() instanceof ServerLevel level)) return;
        LettersData data = LettersData.get(level.getServer());
        data.of(village).boardTaken = true;
        data.setDirty();
    }

    /** {@link #any} for callers without the level. */
    public static boolean stands(VillageManager village) {
        return village.getLevel() instanceof ServerLevel level && any(village, level);
    }

    /** Whether everybody who lives here was loaded at the same time once, so that every job somebody does is known. */
    public static boolean everybodySeen(VillageManager village) {
        return village.getVillagers().isEmpty() || !(village.getLevel() instanceof ServerLevel level)
                || LettersData.get(level.getServer()).of(village).sizeKnown;
    }

    /** Whether a board of this village stands somewhere, as far as anybody knows. */
    public static boolean any(VillageManager village, ServerLevel level) {
        standing(village, level);
        return !LettersData.get(level.getServer()).of(village).boards.isEmpty();
    }

    @Nullable
    static BlockPos nearest(VillageManager village, ServerLevel level, BlockPos from) {
        BlockPos best = null;
        for (BlockPos pos : standing(village, level)) {
            if (best == null || pos.distSqr(from) < best.distSqr(from)) best = pos;
        }
        return best;
    }

    /** The tile in front of the nearest board that a walk can end on; null without a board or a way to it. */
    @Nullable
    static BlockPos standBefore(VillageManager village, ServerLevel level, BlockPos from) {
        BlockPos board = nearest(village, level, from);
        if (board == null || village.getGraph() == null) return null;
        BlockPos front = board.relative(level.getBlockState(board).getValue(VillageBoardBlock.FACING));
        var node = village.getGraph().nearestRoutable(front, 1, 2);
        return node == null ? null : node.feetPos();
    }

    /** A player reads it: the window of the village it stands in. */
    public static void open(ServerPlayer player, BlockPos pos) {
        VillageManager village = VillageManagerRegistry.get(player.serverLevel().getServer()).findVillageAt(player.serverLevel(), pos);
        if (village == null || !(village.getLevel() instanceof ServerLevel level)) {
            player.displayClientMessage(Tr.c("chat.dynamicvillages.board.no_village",
                    "This board stands outside every village. Put it inside one to get letters.").withStyle(ChatFormatting.YELLOW), true);
            return;
        }
        remember(village, level, pos);
        BoardDesk.open(player, village, pos);
    }
}
