package com.alex.test.compat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Java 21 library calls the mod used on 1.21.1, for 1.20.1's Java 17. Same results as the JDK 21 methods,
 * including {@code clamp} throwing when {@code min > max}.
 */
public final class J21 {

    private J21() {}

    /** {@code Math.clamp(long, int, int)}; an int argument lands here too, as on Java 21. */
    public static int clamp(long value, int min, int max) {
        if (min > max) throw new IllegalArgumentException(min + " > " + max);
        return (int) Math.min(max, Math.max(value, min));
    }

    public static long clamp(long value, long min, long max) {
        if (min > max) throw new IllegalArgumentException(min + " > " + max);
        return Math.min(max, Math.max(value, min));
    }

    public static double clamp(double value, double min, double max) {
        if (!(min < max)) {
            if (Double.isNaN(min)) throw new IllegalArgumentException("min is NaN");
            if (Double.isNaN(max)) throw new IllegalArgumentException("max is NaN");
            if (Double.compare(min, max) > 0) throw new IllegalArgumentException(min + " > " + max);
        }
        return Math.min(max, Math.max(value, min));
    }

    public static float clamp(float value, float min, float max) {
        if (!(min < max)) {
            if (Float.isNaN(min)) throw new IllegalArgumentException("min is NaN");
            if (Float.isNaN(max)) throw new IllegalArgumentException("max is NaN");
            if (Float.compare(min, max) > 0) throw new IllegalArgumentException(min + " > " + max);
        }
        return Math.min(max, Math.max(value, min));
    }

    /** {@code Math.ceilDiv} (Java 18). */
    public static int ceilDiv(int x, int y) {
        return -Math.floorDiv(-x, y);
    }

    public static long ceilDiv(long x, long y) {
        return -Math.floorDiv(-x, y);
    }

    /** {@code List.getFirst()}: throws on an empty list, as Java 21 does. */
    public static <T> T first(List<T> list) {
        if (list.isEmpty()) throw new java.util.NoSuchElementException();
        return list.get(0);
    }

    /** {@code List.getLast()}. */
    public static <T> T last(List<T> list) {
        if (list.isEmpty()) throw new java.util.NoSuchElementException();
        return list.get(list.size() - 1);
    }

    /** {@code List.removeFirst()}. */
    public static <T> T removeFirst(List<T> list) {
        if (list.isEmpty()) throw new java.util.NoSuchElementException();
        return list.remove(0);
    }

    /** {@code List.removeLast()}. */
    public static <T> T removeLast(List<T> list) {
        if (list.isEmpty()) throw new java.util.NoSuchElementException();
        return list.remove(list.size() - 1);
    }

    /** 1.21's {@code StringUtil.isValidPlayerName}: at most 16 characters, none a control or space character. */
    public static boolean isValidPlayerName(String name) {
        return name.length() <= 16 && name.chars().filter(c -> c <= 32 || c >= 127).findAny().isEmpty();
    }

    /** 1.21's {@code DyeColor.getTextureDiffuseColor()} (0xRRGGBB) from 1.20.1's float components. */
    public static int rgb(float[] components) {
        int r = Math.round(components[0] * 255f), g = Math.round(components[1] * 255f), b = Math.round(components[2] * 255f);
        return (r << 16) | (g << 8) | b;
    }

    /** {@code List.reversed()}, as a reversed copy (every caller here only reads it). */
    public static <T> List<T> reversed(List<T> list) {
        List<T> copy = new ArrayList<>(list);
        Collections.reverse(copy);
        return copy;
    }
}
