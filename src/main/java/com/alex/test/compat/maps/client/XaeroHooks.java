package com.alex.test.compat.maps.client;

import com.alex.test.DynamicVillages;

/**
 * Called from the Xaero mixins. Each map has its own small class, so having only one of Xaero's mods installed is fine:
 * the other one's classes are never loaded.
 */
public final class XaeroHooks {

    private XaeroHooks() {}

    public static void worldMap(Object registry) {
        try {
            XaeroWorldMapHighlighter.register(registry);
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError error) throw error;
            DynamicVillages.LOGGER.warn("[Maps] Could not add village borders to Xaero's World Map", t);
        }
    }

    public static void minimap(Object registry) {
        try {
            XaeroMinimapHighlighter.register(registry);
        } catch (Throwable t) {
            if (t instanceof VirtualMachineError error) throw error;
            DynamicVillages.LOGGER.warn("[Maps] Could not add village borders to Xaero's Minimap", t);
        }
    }
}
