package com.alex.test.village.raid.toller;

import com.alex.test.client.cinema.CameraPath;

import java.util.List;

/** How his arrival is filmed: low at the crack in the ground, up with him, then back with his name. The server knows it too: he rises where it can be seen. No Minecraft in here. */
public final class ArrivalPath {

    /** Which side of him it is taken from (degrees from straight before him). His left first: on the other the bell hangs before his face. */
    public static final double[] SIDES = {-34, 28, -78};
    /** Where none of those has a clear view: rather from aside or behind than not at all. */
    public static final double[] LAST_SIDES = {62, -112, 100, -146, 140, 180};

    private ArrivalPath() {}

    /** With walls close round him: from above, where he always has the sky. */
    public static CameraPath above(double side) {
        double turn = -Math.signum(side);
        return new CameraPath(List.of(
                new CameraPath.Key(0, side, 2.0, 4.6, 0.2, 58, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(38, side + 6 * turn, 1.9, 4.2, 0.3, 54, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(84, side + 14 * turn, 2.0, 4.6, 0.9, 54, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(130, side + 24 * turn, 2.3, 5.4, 1.3, 58, CameraPath.Ease.SMOOTH)));
    }

    public static CameraPath from(double side) {
        double turn = -Math.signum(side);
        return new CameraPath(List.of(
                new CameraPath.Key(0, side, 3.5, 0.5, 0.25, 50, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(38, side + 3 * turn, 3, 0.42, 0.35, 48, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(58, side + 6 * turn, 3.5, 0.45, 0.65, 50, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(84, side + 10 * turn, 3.3, 0.6, 0.85, 48, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(108, side + 16 * turn, 3.9, 1.1, 1.4, 48, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(130, side + 20 * turn, 6.2, 2.3, 1.35, 52, CameraPath.Ease.SMOOTH)));
    }
}
