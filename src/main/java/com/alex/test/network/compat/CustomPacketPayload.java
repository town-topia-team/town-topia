package com.alex.test.network.compat;

import net.minecraft.resources.ResourceLocation;

/** 1.21's payload interface on 1.20.1: a message that names its own type. Sent through {@link Net}. */
public interface CustomPacketPayload {

    Type<? extends CustomPacketPayload> type();

    record Type<T extends CustomPacketPayload>(ResourceLocation id) {}
}
