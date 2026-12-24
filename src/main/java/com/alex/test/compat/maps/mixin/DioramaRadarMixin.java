package com.alex.test.compat.maps.mixin;

import com.alex.test.compat.maps.client.DioramaOverlay;
import com.alex.test.compat.maps.client.HoverInfo;
import dev.diorama.render.MapViewport;
import dev.diorama.render.Radar;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.List;

/**
 * Diorama: villager hover text, plus village borders and village / building icons drawn under the radar icons, with
 * their hover boxes. Checked against Diorama 0.10.1 and 0.11.0.
 * <p>
 * Never crashes the game when Diorama changes: every handler also catches LinkageError, and Radar.under is looked up
 * by name in both its forms, (blips, x, y) up to Diorama 0.10.x and (view, blips, x, y) from 0.11.0. If it is gone or
 * changed again, only the hover box over our icons is skipped.
 */
@Pseudo
@Mixin(targets = "dev.diorama.render.Radar", remap = false)
abstract class DioramaRadarMixin {

    @Unique private static Method towntopia$under;
    /** Diorama 0.11.0 and later: under(view, blips, x, y) */
    @Unique private static boolean towntopia$underTakesView;
    @Unique private static boolean towntopia$underMissing;

    // PORT-CHECK: javap Diorama 0.15.1 (26.3), read from 0.10.1 so far: dev.diorama.render.Radar, both static:
    // describe(Ldev/diorama/render/Radar$Blip;Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/network/chat/Component;
    // draw(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Ldev/diorama/render/MapViewport$View;Ljava/util/List;ZZ)V
    @Inject(method = "describe", at = @At("RETURN"), cancellable = true, remap = false, require = 0)
    private static void towntopia$describe(@Coerce Object blip, Entity entity, CallbackInfoReturnable<Component> cir) {
        try {
            Component line = HoverInfo.line(entity);
            if (line != null) cir.setReturnValue(line);
        } catch (RuntimeException | LinkageError ignored) {
            // Diorama's own text
        }
    }

    @Inject(method = "draw", at = @At("HEAD"), remap = false, require = 0)
    private static void towntopia$drawUnder(GuiGraphicsExtractor g, MapViewport.View view, List<Radar.Blip> blips, boolean a, boolean b, CallbackInfo ci) {
        try {
            DioramaOverlay.draw(g, view);
        } catch (RuntimeException | LinkageError ignored) {
            // no village overlay this frame
        }
    }

    @Inject(method = "draw", at = @At("TAIL"), remap = false, require = 0)
    private static void towntopia$hover(GuiGraphicsExtractor g, MapViewport.View view, List<Radar.Blip> blips, boolean a, boolean b, CallbackInfo ci) {
        try {
            var mc = Minecraft.getInstance();
            double mx = mc.mouseHandler.xpos() * mc.getWindow().getGuiScaledWidth() / mc.getWindow().getScreenWidth();
            double my = mc.mouseHandler.ypos() * mc.getWindow().getGuiScaledHeight() / mc.getWindow().getScreenHeight();
            DioramaOverlay.tooltip(g, towntopia$overIcon(view, blips, mx, my));
        } catch (RuntimeException | LinkageError ignored) {
            // no hover box this frame
        }
    }

    /** The mouse is over one of Diorama's own radar icons (Radar.under), found by name so a Diorama update cannot crash the game. */
    @Unique
    private static boolean towntopia$overIcon(Object view, List<?> blips, double mx, double my) {
        if (towntopia$underMissing) return false;
        try {
            if (towntopia$under == null) {
                for (Method m : Class.forName("dev.diorama.render.Radar").getDeclaredMethods()) {
                    Class<?>[] p = m.getParameterTypes();
                    if (!m.getName().equals("under") || !Modifier.isStatic(m.getModifiers())) continue;
                    if (p.length == 3 && p[0].isAssignableFrom(List.class) && p[1] == double.class && p[2] == double.class) {
                        towntopia$under = m;
                        towntopia$underTakesView = false;
                        break;
                    }
                    if (p.length == 4 && p[0].isInstance(view) && p[1].isAssignableFrom(List.class) && p[2] == double.class && p[3] == double.class) {
                        towntopia$under = m;
                        towntopia$underTakesView = true;
                        break;
                    }
                }
                if (towntopia$under == null) {
                    towntopia$underMissing = true;
                    return false;
                }
                towntopia$under.setAccessible(true);
            }
            Object hit = towntopia$underTakesView ? towntopia$under.invoke(null, view, blips, mx, my) : towntopia$under.invoke(null, blips, mx, my);
            return hit != null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError e) {
            towntopia$underMissing = true; // this Diorama works differently: no hover box over its icons, but no crash
            return false;
        }
    }
}
