package com.alex.test.client;

import com.alex.test.client.cinema.CameraPath;
import com.alex.test.client.cinema.CameraShot;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerClip;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleFunction;

/** The film shots of him: his arrival (low at the crack, up with him, then back with his name), his bell tearing off, his bell bursting, and how he goes when he has won. */
final class TollerArrival {

    /** Which side of him it is taken from: the first with a clear view (degrees from straight before him). His left first: on the other the bell hangs before his face. */
    private static final double[] SIDES = {-34, 28, -78};
    private static final double NAME_FROM = 94;

    private TollerArrival() {}

    /** After the shot of the bell tearing off no name is shown: it is known by then. */
    private static final double NO_NAME = 1.0e9;

    /** Near and low while the staff stands and the bell falls, down with his hauling hands, then back and up with him as he straightens. */
    private static CameraPath tearing(double side) {
        double turn = -Math.signum(side);
        return new CameraPath(List.of(
                new CameraPath.Key(0, side, 4.2, 1.3, 1.5, 54, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(16, side + 3 * turn, 4.0, 1.1, 1.3, 52, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(32, side + 7 * turn, 3.9, 0.7, 0.95, 50, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(46, side + 11 * turn, 4.2, 0.55, 1.15, 52, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(60, side + 15 * turn, 5.4, 0.6, 1.55, 54, CameraPath.Ease.SMOOTH)));
    }

    static void tears(Toller toller, double time) {
        begin(toller, time, true);
    }

    /** Six seconds: near the bell that hangs from his hand as the note reaches it, off it when it bursts, and he falls to pieces before the village. */
    private static CameraPath bursting(double side) {
        double turn = -Math.signum(side);
        return new CameraPath(List.of(
                new CameraPath.Key(0, side, 4.4, 1.5, 1.1, 54, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(26, side + 5 * turn, 3.7, 1.1, 0.95, 48, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(46, side + 8 * turn, 3.5, 0.95, 0.9, 44, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(58, side + 10 * turn, 4.6, 1.0, 1.1, 54, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(BURST_LASTS, side + 24 * turn, 6.4, 2.0, 1.0, 54, CameraPath.Ease.SMOOTH)));
    }

    /** Five seconds, low, so that he stands over it: he laughs, and the ground takes him. */
    private static CameraPath leaving(double side, double share) {
        double turn = -Math.signum(side);
        return new CameraPath(List.of(
                new CameraPath.Key(0, side, 5.2, 0.6, 1.5, 54, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(45 * share, side + 8 * turn, 4.2, 0.5, 1.6, 48, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(LEAVES_LASTS * share, side + 20 * turn, 6.6, 1.9, 0.9, 54, CameraPath.Ease.SMOOTH)));
    }

    private static final int BURST_LASTS = 118, LEAVES_LASTS = 100;

    static void bursts(Toller toller, double time) {
        begin(toller, time, TollerArrival::bursting, NO_NAME, () -> toller.show().clip() == TollerClip.THIRD_SHATTER);
    }

    /** {@code time}: since his last toll rang. */
    static void leaves(Toller toller, double time) {
        // In act three he is gone sooner: the shot is over before he is.
        double share = toller.show().clip() == TollerClip.THIRD_WON ? 0.74 : 1;
        begin(toller, time, side -> leaving(side, share), NO_NAME, () -> toller.show().clip().kin() == TollerClip.WON || toller.show().clip().isInGround());
    }

    private static CameraPath path(double side) {
        double turn = -Math.signum(side);
        return new CameraPath(List.of(
                new CameraPath.Key(0, side, 3.5, 0.5, 0.25, 50, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(38, side + 3 * turn, 3, 0.42, 0.35, 48, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(58, side + 6 * turn, 3.5, 0.45, 0.65, 50, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(84, side + 10 * turn, 3.3, 0.6, 0.85, 48, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(108, side + 16 * turn, 3.9, 1.1, 1.4, 48, CameraPath.Ease.SMOOTH),
                new CameraPath.Key(130, side + 20 * turn, 6.2, 2.3, 1.35, 52, CameraPath.Ease.SMOOTH)));
    }

    /** {@code time}: how far into his climb this screen is already. Without a shot one sees it with one's own eyes. */
    static void begin(Toller toller, double time) {
        begin(toller, time, false);
    }

    private static void begin(Toller toller, double time, boolean tears) {
        begin(toller, time, tears ? TollerArrival::tearing : TollerArrival::path, tears ? NO_NAME : NAME_FROM,
                () -> tears ? toller.show().clip().isTear() || toller.show().clip().kin() == TollerClip.IDLE
                        : toller.show().clip() == TollerClip.CLIMB || toller.show().clip() == TollerClip.IDLE);
    }

    private static void begin(Toller toller, double time, DoubleFunction<CameraPath> path, double nameFrom, BooleanSupplier goesOn) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.distanceTo(toller) > Toller.ARRIVAL_SEEN) return;
        double start = toller.tickCount - time;
        List<CameraShot.Script> sides = new ArrayList<>();
        for (double side : SIDES) {
            sides.add(new CameraShot.Script(toller, path.apply(side), toller.position(), toller.getYRot(), toller.getType().getDescription(), nameFrom,
                    () -> toller.tickCount + mc.getTimer().getGameTimeDeltaPartialTick(true) - start,
                    () -> !toller.isRemoved() && goesOn.getAsBoolean()));
        }
        CameraShot.begin(sides);
    }
}
