package com.alex.test.client.cinema;

import com.alex.test.ClientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ViewportEvent;

/**
 * Short kicks of the player's view: a shake and a zoom in, both gone within a second. The player's own look is not touched,
 * only the picture. How much of it there is is the player's choice ({@link ClientConfig#cameraShake}; 0 is none).
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class CameraKick {

    /** Degrees at full strength. */
    private static final double MOST = 2.6;

    private static double shake, shakeTicks, shakeFrom = -1, zoom, zoomTicks, zoomFrom = -1;

    private CameraKick() {}

    /** {@code strength} 0 to 1. A weaker one never cuts a stronger one short. */
    public static void shake(float strength, int ticks) {
        double now = now();
        if (strength <= left(shake, shakeFrom, shakeTicks, now)) return;
        shake = Math.min(1, strength);
        shakeTicks = ticks;
        shakeFrom = now;
    }

    /** {@code share} of the view cut off at the start, given back over {@code ticks}. */
    public static void zoom(float share, int ticks) {
        double now = now();
        if (share <= left(zoom, zoomFrom, zoomTicks, now)) return;
        zoom = Math.min(0.25, share);
        zoomTicks = ticks;
        zoomFrom = now;
    }

    private static double now() {
        Minecraft mc = Minecraft.getInstance();
        // Not the player's own age: that begins again at a respawn, and an old kick came back minutes later.
        return mc.player == null ? 0 : mc.gui.getGuiTicks() + mc.getTimer().getGameTimeDeltaPartialTick(true);
    }

    private static double left(double strength, double from, double ticks, double now) {
        double share = from < 0 || now < from - 1 ? 1 : Math.max(0, now - from) / ticks;
        return share >= 1 ? 0 : strength * (1 - share) * (1 - share);
    }

    @SubscribeEvent
    public static void onAngles(ViewportEvent.ComputeCameraAngles event) {
        double now = now(), strength = left(shake, shakeFrom, shakeTicks, now) * MOST * ClientConfig.cameraShake();
        if (strength <= 0) return;
        double t = now - shakeFrom;
        event.setPitch((float) (event.getPitch() + strength * Math.sin(t * 2.7 + 0.6)));
        event.setYaw((float) (event.getYaw() + strength * 0.7 * Math.sin(t * 3.3 + 2)));
        event.setRoll((float) (event.getRoll() + strength * 0.9 * Math.sin(t * 2.2)));
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        double share = left(zoom, zoomFrom, zoomTicks, now()) * ClientConfig.cameraShake();
        if (share > 0) event.setFOV(event.getFOV() * (1 - Mth.clamp(share, 0, 0.25)));
    }
}
