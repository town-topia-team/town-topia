package com.alex.test.village.raid.toller;

import com.alex.test.DynamicVillages;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.List;

/**
 * {@code /vtest risen ...}, for trying them out beside the nearest Toller (first {@code /vtest toller here} or {@code raid here}):
 * <ul>
 * <li>{@code band <n>}: so many climb out beside him; {@code count}: as many as the village would get</li>
 * <li>{@code thrown}: a perfect CLANG; {@code collapse}, {@code leave}: both ends; {@code again}: saved, put away and loaded</li>
 * <li>{@code how}: what each of them does</li>
 * <li>{@code pose <move> <axe|bow> <skin> <drag|lurch>}: one that only plays that move, where you stand</li>
 * <li>{@code gone}: takes all of them away</li>
 * </ul>
 */
@EventBusSubscriber(modid = DynamicVillages.MODID)
public final class RisenCommands {

    @Nullable private static RisenBand band;
    @Nullable private static Toller toller;

    private RisenCommands() {}

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("vtest").requires(source -> source.hasPermission(2)).then(Commands.literal("risen")
                .then(Commands.literal("band").then(Commands.argument("n", IntegerArgumentType.integer(1, 20)).executes(ctx -> begins(ctx, IntegerArgumentType.getInteger(ctx, "n")))))
                .then(Commands.literal("count").executes(ctx -> begins(ctx, -1)))
                .then(Commands.literal("thrown").executes(ctx -> {
                    if (band == null || toller == null) return say(ctx, "ERR no band");
                    band.thrownDown(toller.position(), 8);
                    return say(ctx, "OK");
                }))
                .then(Commands.literal("collapse").executes(ctx -> {
                    if (band != null) band.collapse();
                    return say(ctx, "OK");
                }))
                .then(Commands.literal("leave").executes(ctx -> {
                    if (band != null) band.leave();
                    return say(ctx, "OK");
                }))
                .then(Commands.literal("again").executes(RisenCommands::again))
                .then(Commands.literal("how").executes(RisenCommands::how))
                .then(Commands.literal("pose").then(Commands.argument("what", StringArgumentType.greedyString()).executes(RisenCommands::pose)))
                .then(Commands.literal("gone").executes(ctx -> {
                    if (band != null) band.putAway();
                    band = null;
                    for (Risen one : near(ctx)) one.discard();
                    return say(ctx, "OK");
                }))));
    }

    @SubscribeEvent
    public static void tick(LevelTickEvent.Post event) {
        if (band == null || toller == null || event.getLevel() != toller.level()) return;
        if (toller.isRemoved()) band = null;
        else band.tick(toller);
    }

    private static List<Risen> near(CommandContext<CommandSourceStack> ctx) {
        return ctx.getSource().getLevel().getEntitiesOfClass(Risen.class, new AABB(ctx.getSource().getPosition(), ctx.getSource().getPosition()).inflate(200));
    }

    private static int begins(CommandContext<CommandSourceStack> ctx, int count) {
        ServerLevel level = ctx.getSource().getLevel();
        Vec3 at = ctx.getSource().getPosition();
        Toller him = level.getEntitiesOfClass(Toller.class, new AABB(at, at).inflate(200)).stream().min(Comparator.comparingDouble(one -> one.distanceToSqr(at))).orElse(null);
        VillageManager village = VillageManagerRegistry.get(level.getServer()).all().stream().filter(one -> one.getBellPos() != null)
                .min(Comparator.comparingDouble(one -> one.getBellPos().distToCenterSqr(at))).orElse(null);
        if (him == null || village == null) return say(ctx, "ERR no Toller or no village near");
        if (band != null) band.putAway();
        toller = him;
        int many = count > 0 ? count : RisenBand.count(village, false, 0);
        band = new RisenBand(level, village, many);
        return say(ctx, "OK " + many + " come");
    }

    private static int again(CommandContext<CommandSourceStack> ctx) {
        if (band == null) return say(ctx, "ERR no band");
        CompoundTag was = band.save();
        VillageManager village = band.village();
        band.putAway();
        band = RisenBand.load(ctx.getSource().getLevel(), village, was);
        return say(ctx, "OK " + was);
    }

    private static int how(CommandContext<CommandSourceStack> ctx) {
        StringBuilder all = new StringBuilder("OK band " + (band == null ? "none" : String.valueOf(band.size())));
        for (Risen one : near(ctx)) {
            all.append(" | ").append(one.number).append(one.hasBow() ? " bow " : " axe ").append(one.clip()).append(' ').append(Math.round(one.getHealth()))
                    .append(" at ").append(one.blockPosition().toShortString()).append(one.foe() == null ? "" : " after " + one.foe().getName().getString());
        }
        return say(ctx, all.toString());
    }

    private static int pose(CommandContext<CommandSourceStack> ctx) {
        String[] what = StringArgumentType.getString(ctx, "what").split(" ");
        ServerLevel level = ctx.getSource().getLevel();
        Risen one = DynamicVillages.RISEN.get().create(level);
        if (one == null) return 0;
        one.becomes(null, 0, what.length > 1 && what[1].equals("bow"), what.length > 2 ? Integer.parseInt(what[2]) : 0, what.length > 3 && what[3].equals("drag"));
        Vec3 at = ctx.getSource().getPosition();
        float yaw = ctx.getSource().getRotation().y;
        one.moveTo(at.x, at.y, at.z, yaw, 0);
        one.setYHeadRot(yaw);
        one.setYBodyRot(yaw);
        one.pose(RisenClip.byName(what[0].toUpperCase(java.util.Locale.ROOT)));
        level.addFreshEntity(one);
        return say(ctx, "OK");
    }

    private static int say(CommandContext<CommandSourceStack> ctx, String text) {
        ctx.getSource().sendSuccess(() -> Component.literal(text), false);
        return text.startsWith("OK") ? 1 : 0;
    }
}
