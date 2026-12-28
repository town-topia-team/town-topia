package com.alex.test.client;

import com.alex.test.client.cinema.CameraPath;
import com.alex.test.client.cinema.CameraShot;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerClip;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.List;

/** The film shot of his arrival: low at the crack, up with him, then back with his name. */
final class TollerArrival {

    /** Which side of him it is taken from: the first with a clear view (degrees from straight before him). His left first: on the other the bell hangs before his face. */
    private static final double[] SIDES = {-34, 28, -78};
    private static final double NAME_FROM = 94;

    private TollerArrival() {}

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
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.distanceTo(toller) > Toller.ARRIVAL_SEEN) return;
        double start = toller.tickCount - time;
        List<CameraShot.Script> sides = new ArrayList<>();
        for (double side : SIDES) {
            sides.add(new CameraShot.Script(toller, path(side), toller.position(), toller.getYRot(), toller.getType().getDescription(), NAME_FROM,
                    () -> toller.tickCount + mc.getTimer().getGameTimeDeltaPartialTick(true) - start,
                    () -> !toller.isRemoved() && (toller.show().clip() == TollerClip.CLIMB || toller.show().clip() == TollerClip.IDLE)));
        }
        CameraShot.begin(sides);
    }
}
