package com.alex.test.compat.waystones;

import com.alex.test.DynamicVillages;
import com.alex.test.village.VillageManager;
import com.alex.test.village.names.VillageRenamedEvent;
import com.mojang.brigadier.CommandDispatcher;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.fml.ModList;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.TickEvent;

import javax.annotation.Nullable;

/**
 * The one door to the Waystones support. Waystones is optional: this class touches no Waystones class, and only
 * calls into {@link VillageWaystones} and {@link WaystonePermissions} (which do) once Waystones is known to be
 * loaded, so without it they are never loaded at all.
 */
public final class WaystonesCompat {

    public static final String MOD_ID = "waystones";
    /** Ticks between two looks at every village's waystone (placing, linking, name and owner, unlocking). */
    private static final int TICK_EVERY = 100;
    /** Ticks between two clean-ups of what is remembered about villages that are gone. */
    private static final int CLEAN_EVERY = 6000;

    private static boolean loaded;
    private static int ticks;

    private WaystonesCompat() {}

    /** Whether Waystones is installed. */
    public static boolean loaded() {
        return loaded;
    }

    /** From the mod's constructor: hooks up the waystones when Waystones is installed, else does nothing. */
    public static void init() {
        loaded = ModList.get() != null && ModList.get().isLoaded(MOD_ID);
        if (!loaded) return;
        try {
            MinecraftForge.EVENT_BUS.addListener(EventPriority.HIGH, VillageWaystones::onUse);
            MinecraftForge.EVENT_BUS.addListener(WaystonesCompat::onServerTick);
            MinecraftForge.EVENT_BUS.addListener(WaystonesCompat::onVillageRenamed);
            WaystonePermissions.init();
            DynamicVillages.LOGGER.info("[Waystones] Waystones found: villages get their own waystone");
        } catch (RuntimeException | LinkageError e) {
            loaded = false;
            DynamicVillages.LOGGER.warn("[Waystones] Could not hook up Waystones: {}", e.toString());
        }
    }

    /** {@code /village waystone}, when Waystones is installed. */
    public static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        if (loaded) VillageWaystones.register(dispatcher);
    }

    /**
     * From {@code ClaimLock.lockedFor}, for {@code USE} on a village's land: whether this player may right-click the
     * waystone at this spot. Null when it is not a waystone, or the village's own Use permission decides.
     */
    @Nullable
    public static Boolean mayUse(ServerPlayer player, ServerLevel level, BlockPos pos, VillageManager village) {
        if (!loaded) return null;
        try {
            return WaystonePermissions.mayUse(player, level, pos, village);
        } catch (RuntimeException | LinkageError e) {
            return null;
        }
    }

    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END) return;
        if (++ticks % TICK_EVERY != 0) return;
        try {
            VillageWaystones.tick(event.getServer());
            if (ticks % CLEAN_EVERY == 0) VillageWaystones.forgetGoneVillages(event.getServer());
        } catch (RuntimeException | LinkageError e) {
            DynamicVillages.LOGGER.warn("[Waystones] Village waystones update failed", e);
        }
    }

    /** A renamed village's waystone takes the new name straight away. */
    private static void onVillageRenamed(VillageRenamedEvent event) {
        try {
            VillageWaystones.rename(event.village());
        } catch (RuntimeException | LinkageError e) {
            DynamicVillages.LOGGER.warn("[Waystones] Could not rename a village's waystone: {}", e.toString());
        }
    }
}
