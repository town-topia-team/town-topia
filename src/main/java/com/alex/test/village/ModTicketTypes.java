package com.alex.test.village;

import com.alex.test.DynamicVillages;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.TicketType;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * The mod's chunk tickets. 1.21.11 registers ticket types; 1.21.1 made them with {@code TicketType.create}.
 * None is saved with the world (no {@code FLAG_PERSIST}), as in 1.21.1, so their ids are free to follow the mod id.
 * Each is added with radius 0 (level 33: a full chunk, nothing ticking in it) and only loads, never simulates,
 * which is what a 1.21.1 region ticket at distance 0 did.
 */
public final class ModTicketTypes {
    public static final DeferredRegister<TicketType> TICKET_TYPES =
            DeferredRegister.create(Registries.TICKET_TYPE, DynamicVillages.MODID);

    /** {@link ChunkHold}: held until removed by hand. */
    public static final DeferredHolder<TicketType, TicketType> WAKE_UP =
            TICKET_TYPES.register("wake_up", () -> new TicketType(TicketType.NO_TIMEOUT, TicketType.FLAG_LOADING));

    /** {@link ChunkHold} for a short look: runs out {@code ChunkHold.LIFESPAN} ticks after it was last added. */
    public static final DeferredHolder<TicketType, TicketType> LOOK =
            TICKET_TYPES.register("look", () -> new TicketType(ChunkHold.LIFESPAN, TicketType.FLAG_LOADING));

    /** {@link ChunkPreloader}: one tick, like vanilla's blocking-read ticket. */
    public static final DeferredHolder<TicketType, TicketType> NAV_PRELOAD =
            TICKET_TYPES.register("nav_preload", () -> new TicketType(1L, TicketType.FLAG_LOADING));

    /** {@code FarHolds}: runs out after {@code FarAwake.HOLD_LIFESPAN} ticks unless added again. */
    public static final DeferredHolder<TicketType, TicketType> FAR_VILLAGER =
            TICKET_TYPES.register("far_villager", () -> new TicketType(
                    com.alex.test.village.farawake.FarAwake.HOLD_LIFESPAN, TicketType.FLAG_LOADING));

    private ModTicketTypes() {
    }

    public static void register(IEventBus modEventBus) {
        TICKET_TYPES.register(modEventBus);
    }
}
