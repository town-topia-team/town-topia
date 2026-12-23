package com.alex.test.client;

/**
 * GeckoLib 1.21 hands render colour along as one ARGB int; its 1.20.1 build as four floats. The mod's own
 * drawing keeps the int, packed here where a 1.20.1 GeckoLib method hands floats in, unpacked where one is called.
 */
public final class GeoColour {

    private GeoColour() {}

    public static int pack(float red, float green, float blue, float alpha) {
        return (channel(alpha) << 24) | (channel(red) << 16) | (channel(green) << 8) | channel(blue);
    }

    private static int channel(float value) {
        return Math.round(Math.max(0f, Math.min(1f, value)) * 255f);
    }

    public static float r(int colour) {
        return ((colour >> 16) & 0xFF) / 255f;
    }

    public static float g(int colour) {
        return ((colour >> 8) & 0xFF) / 255f;
    }

    public static float b(int colour) {
        return (colour & 0xFF) / 255f;
    }

    public static float a(int colour) {
        return ((colour >>> 24) & 0xFF) / 255f;
    }
}
