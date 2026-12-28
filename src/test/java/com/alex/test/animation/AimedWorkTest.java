package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import java.util.EnumSet;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which clips the drawn body turns for at once, and where a tavern guest's head follows his eyes (12-26). */
class AimedWorkTest {

    @Test
    void workAtOneThingTurnsTheBodyAtOnce() {
        for (VillagerAnimationState s : EnumSet.of(VillagerAnimationState.CRAFT_TABLE, VillagerAnimationState.CRAFTING,
                VillagerAnimationState.COOK_STEW_CHOP, VillagerAnimationState.SMITH_MAKE_3, VillagerAnimationState.SMITH_BOOK,
                VillagerAnimationState.CARTO_DRAW, VillagerAnimationState.LUMBER_CHOP, VillagerAnimationState.AIM,
                VillagerAnimationState.MAGE_BOLT, VillagerAnimationState.ATTACK, VillagerAnimationState.SALUTE))
            assertTrue(s.isAimedWork(), s.name());
    }

    /** Whoever stands about, sleeps, talks, makes music or sits is turned by other rules. */
    @Test
    void nothingElseDoes() {
        for (VillagerAnimationState s : VillagerAnimationState.values()) {
            if (s == VillagerAnimationState.IDLE || s == VillagerAnimationState.WALK || s == VillagerAnimationState.CHAIR_SIT || s.isTalk()
                    || s.isInBed() || s.isBass() || s.isViolin() || s.isFlute() || s.isGuitar() || s.isBongos() || s.isLibraryMove()
                    || s == VillagerAnimationState.LOOK_AROUND || s == VillagerAnimationState.COOK_CAMP_WAIT)
                assertFalse(s.isAimedWork(), s.name());
        }
    }

    @Test
    void aDrinkOrADozeKeepsItsOwnHead() {
        assertEquals(1f, VillagerAnimationState.CHAIR_SIT.tavernLook());
        assertTrue(VillagerAnimationState.TAVERN_STORY.tavernLook() > 0.5f);
        for (VillagerAnimationState s : EnumSet.of(VillagerAnimationState.TAVERN_SIP, VillagerAnimationState.TAVERN_DOZE,
                VillagerAnimationState.TAVERN_WRESTLE, VillagerAnimationState.TAVERN_DICE_THROW, VillagerAnimationState.EAT))
            assertEquals(0f, s.tavernLook(), s.name());
    }
}
