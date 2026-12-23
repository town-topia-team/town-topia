package com.alex.test.compat;

import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * NeoForge's EntityTickEvent.Pre/Post, which Forge 1.20.1 lacks, for the cost logs only: one listener per side,
 * called by {@code mixin.ServerEntityTickMixin} / {@code ClientEntityTickMixin} around each top-level entity tick.
 * Null (the normal state) costs one field read per entity tick.
 */
public final class EntityTicks {

    public interface Listener {
        void start(Entity entity);

        void end(Entity entity);
    }

    @Nullable public static volatile Listener server;
    @Nullable public static volatile Listener client;

    private EntityTicks() {}
}
