package com.alex.test.entity.merchant.stall;

import com.alex.test.entity.merchant.StallRoutine;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class StallDisplayLifeTest {

    @Test
    void goesWithItsOwner() {
        assertTrue(StallDisplayLife.shouldStay(true, StallRoutine.Phase.TRADING));
        assertTrue(StallDisplayLife.shouldStay(true, StallRoutine.Phase.WANDER));
        assertTrue(StallDisplayLife.shouldStay(true, StallRoutine.Phase.CLOSING));
        assertFalse(StallDisplayLife.shouldStay(false, StallRoutine.Phase.TRADING), "owner gone");
        assertFalse(StallDisplayLife.shouldStay(true, StallRoutine.Phase.PACK_UP), "he holds the pieces again");
        assertFalse(StallDisplayLife.shouldStay(true, StallRoutine.Phase.WALK_OFF));
        assertFalse(StallDisplayLife.shouldStay(true, StallRoutine.Phase.NONE), "reloaded: packed");
    }

    @Test
    void signHangsFromSignUpToSignDown() {
        assertTrue(StallDisplayLife.signShouldStay(true, StallRoutine.Phase.SIGN_UP));
        assertTrue(StallDisplayLife.signShouldStay(true, StallRoutine.Phase.TRADING));
        assertTrue(StallDisplayLife.signShouldStay(true, StallRoutine.Phase.WALK_OFF) == false, "down before he walks off");
        assertTrue(StallDisplayLife.signShouldStay(true, StallRoutine.Phase.SIGN_DOWN));
        assertFalse(StallDisplayLife.signShouldStay(true, StallRoutine.Phase.TO_SIGN), "not before he hangs it");
        assertFalse(StallDisplayLife.signShouldStay(false, StallRoutine.Phase.TRADING), "owner gone");
        assertFalse(StallDisplayLife.signShouldStay(true, StallRoutine.Phase.NONE), "reloaded");
    }

    @Test
    void signShowsFromHisTouchToHisTouch() {
        assertFalse(StallDisplayLife.signOnWall(StallRoutine.Phase.TO_SIGN, 0, 19), "not before he hangs it");
        assertFalse(StallDisplayLife.signOnWall(StallRoutine.Phase.SIGN_UP, 18, 19), "his hand not at the wall yet");
        assertTrue(StallDisplayLife.signOnWall(StallRoutine.Phase.SIGN_UP, 19, 19));
        assertTrue(StallDisplayLife.signOnWall(StallRoutine.Phase.TRADING, 0, 19));
        assertTrue(StallDisplayLife.signOnWall(StallRoutine.Phase.TO_SIGN_DOWN, 0, 19));
        assertTrue(StallDisplayLife.signOnWall(StallRoutine.Phase.SIGN_DOWN, 18, 19), "his hand not there yet");
        assertFalse(StallDisplayLife.signOnWall(StallRoutine.Phase.SIGN_DOWN, 19, 19));
        assertFalse(StallDisplayLife.signOnWall(StallRoutine.Phase.WALK_OFF, 0, 19), "lingering, unseen");
    }
}
