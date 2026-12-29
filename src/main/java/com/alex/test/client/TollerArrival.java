package com.alex.test.client;

import com.alex.test.client.cinema.CameraPath;
import com.alex.test.client.cinema.CameraShot;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerClip;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/** The film shots of him: his arrival (low at the crack, up with him, then back with his name), and his bell tearing off. */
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
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.distanceTo(toller) > Toller.ARRIVAL_SEEN) return;
        double start = toller.tickCount - time;
        List<CameraShot.Script> sides = new ArrayList<>();
        for (double side : SIDES) {
            sides.add(new CameraShot.Script(toller, tears ? tearing(side) : path(side), toller.position(), toller.getYRot(), toller.getType().getDescription(),
                    tears ? NO_NAME : NAME_FROM,
                    () -> toller.tickCount + mc.getTimer().getGameTimeDeltaPartialTick(true) - start,
                    () -> !toller.isRemoved() && (tears ? toller.show().clip().isTear() || toller.show().clip().kin() == TollerClip.IDLE
                            : toller.show().clip() == TollerClip.CLIMB || toller.show().clip() == TollerClip.IDLE)));
        }
        CameraShot.begin(sides);
    }
}
