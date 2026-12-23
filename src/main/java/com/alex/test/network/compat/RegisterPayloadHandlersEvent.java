package com.alex.test.network.compat;

/**
 * Stands in for NeoForge's registration event, which 1.20.1 does not have: {@code DynamicVillages} makes one in its
 * constructor and hands it to {@code ModPayloads.register}. The version is the channel's protocol version.
 */
public final class RegisterPayloadHandlersEvent {

    public PayloadRegistrar registrar(String version) {
        Net.open(version);
        return new PayloadRegistrar();
    }
}
