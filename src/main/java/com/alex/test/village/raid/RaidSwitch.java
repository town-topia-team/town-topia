package com.alex.test.village.raid;

import com.alex.test.Config;
import com.alex.test.DynamicVillages;
import com.alex.test.Tr;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import java.util.HashMap;
import java.util.Map;

/**
 * {@code /villager raids}: only an operator can turn the Toller off, asked twice, for the whole server. While he is off everybody is
 * reminded three times, a week of the game apart, and then never again.
 */
@EventBusSubscriber(modid = DynamicVillages.MODID)
public final class RaidSwitch {

    private static final int CONFIRM = 15 * 20, LOOKS_EVERY = 200, REMINDERS = 3;
    private static final long WEEK = 7 * 24000L;
    /** Who has asked to turn them off, until when (server ticks). */
    private static final Map<String, Integer> ASKED = new HashMap<>();

    private RaidSwitch() {}

    public static LiteralArgumentBuilder<CommandSourceStack> commandTree() {
        return Commands.literal("raids").requires(source -> source.hasPermission(2) || source.getPlayer() != null && source.getServer().isSingleplayerOwner(source.getPlayer().getGameProfile()))
                .executes(ctx -> {
                    ctx.getSource().sendSuccess(() -> Config.raidsEnabled()
                            ? Tr.c("command.dynamicvillages.raids.are_on", "Raids are on: the Toller comes to villages every 10 to 15 days.")
                            : Tr.c("command.dynamicvillages.raids.are_off", "Raids are off on this server."), false);
                    return Config.raidsEnabled() ? 1 : 0;
                })
                .then(Commands.literal("on").executes(ctx -> on(ctx.getSource())))
                .then(Commands.literal("off").executes(ctx -> off(ctx.getSource())));
    }

    private static int on(CommandSourceStack source) {
        ASKED.clear();
        Config.setRaidsEnabled(true);
        Reminders.of(source.getServer()).starts(source.getServer(), 0);
        source.sendSuccess(() -> Tr.c("command.dynamicvillages.raids.on", "Raids are on again: the Toller comes to villages every 10 to 15 days."), true);
        return 1;
    }

    private static int off(CommandSourceStack source) {
        if (!Config.raidsEnabled()) {
            source.sendSuccess(() -> Tr.c("command.dynamicvillages.raids.are_off", "Raids are off on this server."), false);
            return 0;
        }
        String who = source.getEntity() != null ? source.getEntity().getStringUUID() : source.getTextName();
        int now = source.getServer().getTickCount();
        Integer until = ASKED.remove(who);
        if (until == null || now > until || until - now > CONFIRM) {
            ASKED.put(who, now + CONFIRM);
            source.sendSuccess(() -> Tr.c("command.dynamicvillages.raids.sure", "The Toller is a big part of TownTopia: without him nobody needs defenders, and his rewards are gone. "
                    + "Run the same command again within 15 seconds to turn raids off for the whole server.").withStyle(ChatFormatting.YELLOW), false);
            return 0;
        }
        Config.setRaidsEnabled(false);
        Reminders.of(source.getServer()).starts(source.getServer(), REMINDERS);
        source.sendSuccess(() -> Tr.c("command.dynamicvillages.raids.off", "Raids are off on this server. Whoever the Toller took comes home. Turn them on again with /villager raids on."), true);
        return 1;
    }

    @SubscribeEvent
    public static void onTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.getTickCount() % LOOKS_EVERY != 0 || Config.raidsEnabled() || server.getPlayerList().getPlayerCount() == 0) return;
        Reminders reminders = Reminders.of(server);
        // Off by the settings file, or in another world of this computer: this world has not been told yet.
        if (!reminders.begun) reminders.starts(server, REMINDERS);
        if (reminders.left <= 0 || server.overworld().getGameTime() < reminders.next) return;
        reminders.left--;
        reminders.next = server.overworld().getGameTime() + WEEK;
        reminders.setDirty();
        Component words = Tr.c("chat.dynamicvillages.raids.reminder", "Raids are off here. The Toller is a big part of TownTopia: an operator can bring him back with /villager raids on.").withStyle(ChatFormatting.GRAY);
        server.getPlayerList().broadcastSystemMessage(words, false);
    }

    private static final class Reminders extends SavedData {
        private static final SavedData.Factory<Reminders> FACTORY = new SavedData.Factory<>(Reminders::new, Reminders::load, null);
        private boolean begun;
        private int left;
        private long next;

        static Reminders of(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, "towntopia_raid_reminders");
        }

        void starts(MinecraftServer server, int times) {
            begun = times > 0;
            left = times;
            next = server.overworld().getGameTime() + WEEK;
            setDirty();
        }

        private static Reminders load(CompoundTag tag, HolderLookup.Provider registries) {
            Reminders one = new Reminders();
            one.begun = tag.getBoolean("begun");
            one.left = tag.getInt("left");
            one.next = tag.getLong("next");
            return one;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            tag.putBoolean("begun", begun);
            tag.putInt("left", left);
            tag.putLong("next", next);
            return tag;
        }
    }
}
