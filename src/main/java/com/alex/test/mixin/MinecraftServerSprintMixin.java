package com.alex.test.mixin;

import com.alex.test.testkit.TestSprint;
import net.minecraft.Util;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * The test kit's sprint ({@link TestSprint}, 1.21's {@code /tick sprint}), done the way 1.21 does it: while ticks
 * are left the server has no spare time. So the wait after a tick returns at once (queued tasks such as RCON
 * commands still run), and the tick itself skips the work it only does with time to spare (walking every loaded
 * chunk for saves), which 1.21's sprint skips too. The next tick is kept due now, so nothing piles up to catch up
 * on afterwards. HEAD, require 0: a test aid must never stop the game.
 */
@Mixin(MinecraftServer.class)
public abstract class MinecraftServerSprintMixin {

    @Shadow protected long nextTickTime;
    @Shadow private long delayedTasksMaxNextTickTime;

    @Inject(method = "haveTime", at = @At("HEAD"), cancellable = true, require = 0)
    private void towntopia$noSpareTime(CallbackInfoReturnable<Boolean> cir) {
        if (TestSprint.active()) cir.setReturnValue(false);
    }

    @Inject(method = "waitUntilNextTick", at = @At("HEAD"), require = 0)
    private void towntopia$sprint(CallbackInfo ci) {
        if (!TestSprint.takeTick()) return;
        long now = Util.getMillis();
        this.nextTickTime = now;
        this.delayedTasksMaxNextTickTime = now;
    }
}
