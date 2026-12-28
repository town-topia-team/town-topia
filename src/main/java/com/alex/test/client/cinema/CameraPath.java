package com.alex.test.client.cinema;

import java.util.List;

/** A camera's way round one spot: keys, and the pose between them. No Minecraft in here, so it is tested. */
public final class CameraPath {

    public enum Ease {
        SMOOTH, WHIP, CUT;

        double at(double u) {
            return switch (this) {
                case SMOOTH -> u * u * (3 - 2 * u);
                case WHIP -> u < 0.5 ? 16 * u * u * u * u * u : 1 - Math.pow(2 - 2 * u, 5) / 2;
                case CUT -> 0;
            };
        }
    }

    /**
     * At {@code tick} the camera stands {@code radius} off the spot on the side {@code yaw} (0: before the one filmed, positive to
     * its right), {@code height} over its ground, and looks at the point {@code look} over it. {@code ease}: the way here.
     */
    public record Key(double tick, double yaw, double radius, double height, double look, double fov, Ease ease) {}

    /** Offsets from the spot (blocks), the way it looks (degrees), the width of its view. */
    public record Pose(double x, double y, double z, double yaw, double pitch, double fov) {}

    private final List<Key> keys;

    public CameraPath(List<Key> keys) {
        this.keys = List.copyOf(keys);
    }

    public double length() {
        return keys.get(keys.size() - 1).tick;
    }

    /** {@code facing}: the way the one filmed looks (Minecraft degrees). */
    public Pose at(double tick, double facing) {
        Key a = keys.get(0), b = a;
        for (Key key : keys) {
            b = key;
            if (tick < key.tick) break;
            a = key;
        }
        double k = b.tick <= a.tick ? 0 : b.ease.at(Math.max(0, Math.min(1, (tick - a.tick) / (b.tick - a.tick))));
        double turn = Math.toRadians(facing + mix(a.yaw, b.yaw, k)), radius = mix(a.radius, b.radius, k);
        double x = -Math.sin(turn) * radius, y = mix(a.height, b.height, k), z = Math.cos(turn) * radius;
        double up = mix(a.look, b.look, k) - y;
        return new Pose(x, y, z, Math.toDegrees(Math.atan2(x, -z)), Math.toDegrees(Math.atan2(-up, Math.hypot(x, z))), mix(a.fov, b.fov, k));
    }

    private static double mix(double a, double b, double k) {
        return a + (b - a) * k;
    }
}
