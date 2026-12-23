package com.alex.test.testkit;

/**
 * Minecraft 1.20.1 has no {@code /tick sprint} (it came in 1.20.3), which the test harness uses to run game time
 * unpaced. {@code /vtest sprint <ticks>} sets this count; {@code mixin.MinecraftServerSprintMixin} lets that many
 * ticks run back to back, without the 50 ms wait between them. Server thread only.
 */
public final class TestSprint {

    private static int remaining;

    private TestSprint() {}

    public static void start(int ticks) {
        remaining = Math.max(remaining, ticks);
    }

    /** Called once per tick before the wait: true while ticks are left, and one is used. */
    public static boolean takeTick() {
        if (remaining <= 0) return false;
        remaining--;
        return true;
    }

    /** True while a sprint runs: the server then has no spare time (MinecraftServerSprintMixin). */
    public static boolean active() {
        return remaining > 0;
    }

    public static int remaining() {
        return remaining;
    }
}
