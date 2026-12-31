package com.alex.test.client;

import com.alex.test.DynamicVillages;
import com.alex.test.ModSounds;
import com.alex.test.village.raid.toller.Toller;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.options.OptionsScreen;
import net.minecraft.client.gui.screens.options.OptionsSubScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.FogType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;

import javax.annotation.Nullable;

/**
 * The Hush on this player's own screen: all sound sinks to a small rest and comes back, and for those who hear nothing anyway the
 * edges of the picture darken and the air loses its colour. The player's options are never touched: only how loud the game's ear
 * is turned ({@code SoundManager.updateSourceVolume}), and that is given back on every way out. Kept by the real clock, so that
 * a game that stands still cannot keep it.
 */
@EventBusSubscriber(value = Dist.CLIENT)
public final class TollerHush {

    /** What is left of the sound: never nothing, or one thinks the game is broken. */
    static final float REST = 0.08F;
    /** Seconds: down, back, and the longest there is, all in all. */
    private static final double DOWN = 0.5, BACK = 1.0, LONGEST = 11;
    /** Nobody who hushes in sight for so many ticks: over. */
    private static final int GONE = 20;
    private static final ResourceLocation EDGES = ResourceLocation.withDefaultNamespace("textures/misc/vignette.png");
    private static final float DARK = 0.62F, DRAINED = 0.65F;

    private static boolean on, back;
    /** 0: all sound; 1: hushed. {@code from}: where it was when it last changed its way. */
    private static float share, from;
    private static long began, turned, ends;
    private static int alone;
    /** What was last told to the game's ear; less than 0: it is the player's own. */
    private static float told = -1;
    @Nullable private static LocalPlayer whose;
    @Nullable private static ClientLevel where;

    private TollerHush() {}

    /** So long (ticks) from now, the sinking and the coming back in it. Again while it lasts: longer, but never over the longest. */
    public static void begin(int ticks) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || !mc.player.isAlive()) return;
        long now = System.nanoTime();
        if (!on) began = now;
        long wanted = now + (long) (Math.max(DOWN + BACK, ticks / 20.0) * 1e9) - (long) (BACK * 1e9), last = began + (long) ((LONGEST - BACK) * 1e9);
        ends = Math.min(wanted, last);
        if (on && !back) return;
        if (!on) share = 0;
        on = true;
        back = false;
        from = share;
        turned = now;
        alone = 0;
        whose = mc.player;
        where = mc.level;
        play(ModSounds.TOLLER_HUSH_FALLS.get());
    }

    /** Before its time (a bell was rung, or he was stopped): the sound comes back over a second. */
    public static void end() {
        if (!on || back) return;
        back = true;
        from = share;
        turned = System.nanoTime();
        play(ModSounds.TOLLER_HUSH_BACK.get());
    }

    /** Whose Hush was heard last (0: nobody's); so one is begun once and ended once. */
    private static int by;

    /** Every tick of every Toller in sight: his Hush as the server has it. */
    public static void follow(Toller toller) {
        if (toller.isHushOn() && by == 0) {
            by = toller.getId();
            begin(com.alex.test.village.raid.toller.HushRules.LASTS);
        } else if (!toller.isHushOn() && by == toller.getId()) {
            by = 0;
            end();
        }
    }

    /** At once and without a sound. */
    public static void stop() {
        on = back = false;
        share = from = 0;
        whose = null;
        where = null;
        giveBack();
    }

    /** How deep it is right now, 0 to 1. */
    public static float share() {
        return share;
    }

    /** At the player's ear, wherever he is. */
    private static void play(SoundEvent sound) {
        Minecraft.getInstance().getSoundManager().play(new SimpleSoundInstance(sound.getLocation(), SoundSource.HOSTILE, 0.8F, 1,
                RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
    }

    @SubscribeEvent
    public static void onTick(ClientTickEvent.Post event) {
        if (by != 0 && (Minecraft.getInstance().level == null || !(Minecraft.getInstance().level.getEntity(by) instanceof Toller))) {
            by = 0;
            // Another village's Toller in sight must not keep this one's Hush going.
            end();
        }
        if (!on) return;
        Minecraft mc = Minecraft.getInstance();
        // Another body (respawn, another world) or a dead one: it was not meant for that one.
        if (mc.level == null || mc.level != where || mc.player == null || mc.player != whose || !mc.player.isAlive()) {
            stop();
            return;
        }
        if (mc.isPaused()) return;
        alone = isHeNear(mc.level) ? 0 : alone + 1;
        if (alone >= GONE) end();
    }

    private static boolean isHeNear(ClientLevel level) {
        for (Entity one : level.entitiesForRendering()) if (one instanceof Toller && !one.isRemoved()) return true;
        return false;
    }

    /** Every picture, and also while the game is paused or a menu is open. */
    @SubscribeEvent
    public static void onFrame(RenderFrameEvent.Pre event) {
        if (on) sinks();
        // Ringing ears take some of the sound as well ({@link TollerEars}): whichever of the two leaves less, never one on top of the other.
        float left = Math.min(1 - (1 - REST) * share, TollerEars.heard());
        // In a menu the sound is the player's own: the sliders there must do what they say.
        Minecraft mc = Minecraft.getInstance();
        if (left >= 1 || mc.level == null || mc.isPaused() || isMenu(mc.screen)) giveBack();
        else tell(own(mc) * left);
    }

    private static void sinks() {
        long now = System.nanoTime();
        if (!back && now >= ends) end();
        double gone = (now - turned) / 1e9;
        if (back) {
            share = from * (1 - soft(gone / BACK));
            if (gone >= BACK || now - began > LONGEST * 1e9) stop();
        } else share = from + (1 - from) * soft(gone / DOWN);
    }

    private static boolean isMenu(@Nullable Screen screen) {
        return screen instanceof PauseScreen || screen instanceof OptionsScreen || screen instanceof OptionsSubScreen;
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        stop();
    }

    @SubscribeEvent
    public static void onNewBody(ClientPlayerNetworkEvent.Clone event) {
        stop();
    }

    private static float own(Minecraft mc) {
        return mc.options.getSoundSourceVolume(SoundSource.MASTER);
    }

    private static void tell(float loud) {
        if (Math.abs(loud - told) < 0.002F) return;
        told = loud;
        Minecraft.getInstance().getSoundManager().updateSourceVolume(SoundSource.MASTER, loud);
    }

    private static void giveBack() {
        if (told < 0) return;
        told = -1;
        Minecraft mc = Minecraft.getInstance();
        mc.getSoundManager().updateSourceVolume(SoundSource.MASTER, own(mc));
    }

    private static float soft(double k) {
        k = Mth.clamp(k, 0, 1);
        return (float) (k * k * (3 - 2 * k));
    }

    // -------------------------------------------------------------------------
    // For the eyes
    // -------------------------------------------------------------------------

    /** The edges darken as at Minecraft's own world border, only black; under the hotbar and the hearts. */
    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Pre event) {
        if (share <= 0.01F) return;
        GuiGraphics graphics = event.getGuiGraphics();
        float dark = DARK * share;
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ZERO, GlStateManager.DestFactor.ONE_MINUS_SRC_COLOR, GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ZERO);
        graphics.setColor(dark, dark, dark, 1);
        graphics.blit(EDGES, 0, 0, -90, 0, 0, graphics.guiWidth(), graphics.guiHeight(), graphics.guiWidth(), graphics.guiHeight());
        graphics.setColor(1, 1, 1, 1);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
    }

    /** After {@link TollerFog} has mixed its own: the same air, only greyer. How far one sees is not changed. */
    @SubscribeEvent(priority = EventPriority.LOW)
    public static void onColour(ViewportEvent.ComputeFogColor event) {
        if (share <= 0.01F || event.getCamera().getFluidInCamera() != FogType.NONE) return;
        float grey = 0.3F * event.getRed() + 0.59F * event.getGreen() + 0.11F * event.getBlue(), k = DRAINED * share;
        event.setRed(Mth.lerp(k, event.getRed(), grey));
        event.setGreen(Mth.lerp(k, event.getGreen(), grey));
        event.setBlue(Mth.lerp(k, event.getBlue(), grey));
    }
}
