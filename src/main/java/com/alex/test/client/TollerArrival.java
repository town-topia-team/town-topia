package com.alex.test.client;

import com.alex.test.ClientConfig;
import com.alex.test.DynamicVillages;
import com.alex.test.client.cinema.CameraPath;
import com.alex.test.client.cinema.CameraShot;
import com.alex.test.village.raid.toller.ArrivalPath;
import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerClip;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleFunction;

/** The film shots of him: his arrival (low at the crack, up with him, then back), his bell tearing off, his bell bursting, and how he goes when he has won. */
final class TollerArrival {

    /** Whose arrival this player sees from any distance, and when that was said (ns): he comes up right after. */
    private static int filmed = -1;
    private static long filmedAt;
    private static final long COMES_WITHIN = 10_000_000_000L;
    /** Whose arrival this player has seen, or will not see any more. */
    @Nullable private static UUID settled;
    /** So far into his climb (ticks) the film still begins, for somebody who could not see it before. */
    private static final double LATEST = 70;

    private TollerArrival() {}

    static void isFilmed(int toller) {
        filmed = toller;
        filmedAt = System.nanoTime();
    }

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
        begin(toller, time, TollerArrival::tearing, () -> toller.show().clip().isTear() || toller.show().clip().kin() == TollerClip.IDLE);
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
        begin(toller, time, TollerArrival::bursting, () -> toller.show().clip() == TollerClip.THIRD_SHATTER);
    }

    /** {@code time}: since his last toll rang. */
    static void leaves(Toller toller, double time) {
        // In act three he is gone sooner: the shot is over before he is.
        double share = toller.show().clip() == TollerClip.THIRD_WON ? 0.74 : 1;
        begin(toller, time, side -> leaving(side, share), () -> toller.show().clip().kin() == TollerClip.WON || toller.show().clip().isInGround());
    }

    /**
     * Every tick of his climb: his arrival is filmed for everybody in the village, however far off, and for whoever is near. Who cannot
     * see it yet (in the air, say) does as soon as they can. Without a shot one sees it with one's own eyes.
     */
    static void comes(Toller toller, double time) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || toller.getUUID().equals(settled)) return;
        boolean isFor = toller.getId() == filmed && System.nanoTime() - filmedAt < COMES_WITHIN;
        if (!isFor && mc.player.distanceTo(toller) > Toller.ARRIVAL_SEEN) return;
        if (ClientConfig.cameraShots() && mc.player.isAlive() && !mc.player.isSpectator()) shutsWindow(mc);
        String hinders = CameraShot.tries(sides(toller, time, ArrivalPath::from, () -> toller.show().clip() == TollerClip.CLIMB || toller.show().clip() == TollerClip.IDLE), true);
        if (hinders != null && !hinders.equals(CameraShot.NO_VIEW) && time < LATEST) return;
        settled = toller.getUUID();
        if (hinders != null) CameraShot.notShown(hinders);
        else DynamicVillages.LOGGER.info("[Film] his arrival, {} blocks off, from tick {}", (int) mc.player.distanceTo(toller), (int) time);
    }

    /** What would lie over the picture: chests and bags, and the mod's own windows. The chat, the pause or a book stays, and the film runs behind it. */
    private static void shutsWindow(Minecraft mc) {
        for (int i = 0; i < 3 && isInTheWay(mc.screen); i++) mc.screen.onClose();
        // One that leads back to another each time, or asks first.
        if (!isInTheWay(mc.screen)) return;
        if (mc.screen instanceof AbstractContainerScreen<?>) mc.player.closeContainer();
        else mc.setScreen(null);
    }

    private static boolean isInTheWay(@Nullable Screen screen) {
        return screen instanceof AbstractContainerScreen<?> || screen != null && screen.getClass().getName().startsWith("com.alex.test.");
    }

    /** The other shots: for whoever is near, at once or not at all. */
    private static void begin(Toller toller, double time, DoubleFunction<CameraPath> path, BooleanSupplier goesOn) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && mc.player.distanceTo(toller) <= Toller.ARRIVAL_SEEN) CameraShot.begin(sides(toller, time, path, goesOn));
    }

    /** The same shot from every side it may be taken from, the best first. {@code time}: how far into the move this screen is already. */
    private static List<CameraShot.Script> sides(Toller toller, double time, DoubleFunction<CameraPath> path, BooleanSupplier goesOn) {
        Minecraft mc = Minecraft.getInstance();
        double start = toller.tickCount - time;
        List<CameraPath> paths = new ArrayList<>();
        for (double side : ArrivalPath.SIDES) paths.add(path.apply(side));
        if (toller.show().clip() == TollerClip.CLIMB) {
            for (double side : ArrivalPath.LAST_SIDES) paths.add(path.apply(side));
            for (double side : ArrivalPath.SIDES) paths.add(ArrivalPath.above(side));
            for (double side : ArrivalPath.LAST_SIDES) paths.add(ArrivalPath.above(side));
        }
        List<CameraShot.Script> sides = new ArrayList<>();
        for (CameraPath one : paths) {
            sides.add(new CameraShot.Script(toller, one, toller.position(), toller.getYRot(),
                    () -> toller.tickCount + mc.getTimer().getGameTimeDeltaPartialTick(true) - start,
                    () -> !toller.isRemoved() && goesOn.getAsBoolean()));
        }
        return sides;
    }
}
