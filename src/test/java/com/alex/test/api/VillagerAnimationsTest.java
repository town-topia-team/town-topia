package com.alex.test.api;

import com.alex.test.animation.VillagerAnimationState;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Add-on moves get ids above every one of TownTopia's own, so the two never meet in the synced state. */
class VillagerAnimationsTest {

    @Test
    void everyTownTopiaStateIsBelowTheAddOnIds() {
        for (VillagerAnimationState state : VillagerAnimationState.values())
            assertTrue(state.getId() >= 0 && state.getId() < VillagerAnimations.FIRST_ID, state.name());
    }
}
