package com.alex.test.compat.maps.mixin;

import com.alex.test.compat.maps.client.ClaimsMapHook;
import io.github.dioramaaddons.claims.network.StatePayload;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Diorama Claims add-on: adds villages to the claim map it receives. Checked against Diorama Claims 0.3.0.
 * <p>
 * The add-on has no build for Minecraft 26.3 yet (0.3.0 is for 1.21.1). Without it this does nothing and cannot stop
 * the game: its class is never looked for ({@link MapMixinPlugin} asks for the mod first), and should a later build
 * work differently, the hook is skipped ({@code require = 0}, in a config that is not required).
 */
@Pseudo
@Mixin(targets = "io.github.dioramaaddons.claims.client.ClientPayloads", remap = false)
abstract class DioramaClaimsMixin {

    // PORT-CHECK: when the add-on has a 26.3 build, javap io.github.dioramaaddons.claims.client.ClientPayloads
    // state(Lio/github/dioramaaddons/claims/network/StatePayload;)V (static), and StatePayload's 15 parts (ClaimsMapHook).
    @ModifyVariable(method = "state", at = @At("HEAD"), argsOnly = true, remap = false, require = 0)
    private static StatePayload towntopia$addVillages(StatePayload state) {
        try {
            return ClaimsMapHook.withVillages(state);
        } catch (RuntimeException | LinkageError e) {
            return state;
        }
    }
}
