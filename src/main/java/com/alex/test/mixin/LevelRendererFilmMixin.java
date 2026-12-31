package com.alex.test.mixin;

import com.alex.test.client.cinema.CameraShot;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Minecraft draws the land round the player, not round the camera. In a camera shot far away it is moved as far towards the
 * camera as it has to be ({@link CameraShot#landX}). A mod that draws the land itself goes by the camera anyway: nothing to do then.
 * Such a mod replaces the whole method, and a hook into that stops the game, {@code require = 0} or not: left out beside Sodium and
 * Embeddium ({@link DynamicVillagesMixinPlugin}), and the high priority is for one we do not know (then it finds nothing to hook into).
 */
@Mixin(value = LevelRenderer.class, priority = 1500)
public abstract class LevelRendererFilmMixin {

    @ModifyExpressionValue(method = "setupRender", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getX()D"), require = 0)
    private double dv$filmX(double x) {
        return CameraShot.landX(x);
    }

    @ModifyExpressionValue(method = "setupRender", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getZ()D"), require = 0)
    private double dv$filmZ(double z) {
        return CameraShot.landZ(z);
    }
}
