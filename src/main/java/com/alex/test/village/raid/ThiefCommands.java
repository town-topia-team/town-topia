package com.alex.test.village.raid;

import com.alex.test.DynamicVillages;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.EventHooks;

import javax.annotation.Nullable;

/**
 * {@code /vtest raid thief ...}:
 * <ul>
 * <li>{@code thief go}: the thief of this village's raid sets off now (starts a warband raid when none is on)</li>
 * <li>{@code thief}: a Raiding Thief 3 blocks in front of you, in no raid (works anywhere)</li>
 * <li>{@code thief <clip>}: one that only stands and plays that clip</li>
 * </ul>
 */
final class ThiefCommands {

    private ThiefCommands() {}

    static LiteralArgumentBuilder<CommandSourceStack> node() {
        LiteralArgumentBuilder<CommandSourceStack> thief = Commands.literal("thief").executes(ctx -> spawn(ctx, null));
        thief.then(Commands.literal("go").executes(ctx -> RaidCommands.act(ctx,
                (village, level) -> village.raids().thiefNow(level), "the thief sets off")));
        for (ThiefClip clip : ThiefClip.values()) {
            thief.then(Commands.literal(clip.id()).executes(ctx -> spawn(ctx, clip)));
        }
        return thief;
    }

    private static int spawn(CommandContext<CommandSourceStack> ctx, @Nullable ThiefClip pose) {
        ServerPlayer player = ctx.getSource().getPlayer();
        if (player == null) {
            ctx.getSource().sendFailure(Component.literal("raid: thief needs a player to run it"));
            return 0;
        }
        ServerLevel level = ctx.getSource().getLevel();
        RaidThief thief = com.alex.test.util.Legacy.create(DynamicVillages.RAIDING_THIEF.get(), level);
        if (thief == null) return 0;
        Vec3 look = player.getLookAngle().multiply(1, 0, 1);
        Vec3 ahead = (look.lengthSqr() < 1.0e-6 ? new Vec3(0, 0, 1) : look.normalize()).scale(3);
        thief.snapTo(player.getX() + ahead.x, player.getY(), player.getZ() + ahead.z, player.getYRot() + 180.0F, 0.0F);
        thief.setYHeadRot(thief.getYRot());
        thief.setYBodyRot(thief.getYRot());
        EventHooks.finalizeMobSpawn(thief, level, level.getCurrentDifficultyAt(thief.blockPosition()), EntitySpawnReason.COMMAND, null);
        thief.setPersistenceRequired();
        if (pose != null) thief.pose(pose);
        level.addFreshEntity(thief);
        ctx.getSource().sendSuccess(() -> Component.literal(pose == null
                ? "Raiding Thief spawned (" + (int) thief.getMaxHealth() + " health)"
                : "Raiding Thief playing " + pose.id()), false);
        return 1;
    }
}
