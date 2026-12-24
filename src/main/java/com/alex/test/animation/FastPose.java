package com.alex.test.animation;

import java.nio.file.Path;
import java.util.List;
import java.util.Set;

/**
 * The switch for faster villager posing, as it stands on 1.21.11: always GeckoLib's own.
 *
 * <p>On 1.21.1 (GeckoLib 4.8.4) {@code FastController} and the client's {@code FastAnimationProcessor} carried
 * copies of GeckoLib's posing with shortcuts, and this class compared GeckoLib's loaded code with stored
 * fingerprints to pick FULL, SAFE or GECKO. GeckoLib 5 poses from render states with entirely new code, so the
 * copies were not ported (see {@code FastController}) and every mode is GECKO. The commands
 * ({@code /villagerfps anim ...}) still answer, with that. Re-doing the fast path for GeckoLib 5 is its own job:
 * measure first, GeckoLib 5 already skips much of the waste 4.8.4 had.
 */
public final class FastPose {

    /** The three speeds of 1.21.1; only GECKO exists on 1.21.11. */
    public enum Mode {
        FULL,
        SAFE,
        GECKO
    }

    private FastPose() {}

    public static Mode mode() {
        return Mode.GECKO;
    }

    public static boolean on() {
        return false;
    }

    /** Ignored: GeckoLib 5 has no fast path to choose. */
    public static void choose(Mode mode) {
    }

    public static String geckoVersion() {
        return "GeckoLib 5";
    }

    public static List<String> fingerprintReport() {
        return List.of("Fast posing copies GeckoLib 4.8.4 code; this is GeckoLib 5, so it is off (GeckoLib's own posing).");
    }

    public static String writeFingerprint(Path directory) {
        return "Not on GeckoLib 5: there is no fast posing to fingerprint.";
    }

    public static void broken(Throwable cause) {
    }

    public static boolean failed() {
        return false;
    }

    /** Every bone may be keyed: GeckoLib 5 poses only the bones its clips key anyway. */
    public static Set<String> keyedBones() {
        return Set.of();
    }

    public static String report() {
        return "Posing: GeckoLib 5's own (the 1.21.1 fast path was for GeckoLib 4.8.4).";
    }

    public static void startCheck(int seconds) {
    }

    public static boolean checking() {
        return false;
    }

    public static void checkedRest(double difference) {
    }

    public static String checkReport() {
        return "No same-pose check: fast posing is off on GeckoLib 5.";
    }
}
