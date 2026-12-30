package com.alex.test.client;

import com.alex.test.village.raid.toller.Toller;
import com.alex.test.village.raid.toller.TollerAct;
import com.alex.test.village.raid.toller.TollerClip;

/**
 * What of him is to be seen that far into a move: the staff with the bell on it, or the bell torn off and its chain.
 * The same rules as in tools/toller (TollerBroken.hidden), which draws the pictures.
 */
record TollerBody(TollerClip clip, boolean staff, boolean crookEnd, boolean bellOnStaff, boolean bellOnChain, boolean chain) {

    static TollerBody of(Toller toller, float partialTick) {
        TollerClip clip = toller.show().clip();
        if (clip.act() == TollerAct.ONE) return new TollerBody(clip, true, true, true, false, false);
        double time = toller.show().clipTime(toller.tickCount + partialTick);
        boolean burst = clip == TollerClip.THIRD_SHATTER && time >= TollerClip.BURSTS;
        if (burst) return new TollerBody(clip, false, false, false, false, false);
        if (!clip.isTear()) return new TollerBody(clip, false, false, false, clip.kin() != TollerClip.BEATEN, true);
        boolean staff = time < TollerClip.STAFF_LEFT, struck = clip == TollerClip.TEAR;
        // Struck, the crook splits and the bell is gone with it; else he takes it off its hook and the crook splits as it comes down.
        boolean off = struck ? time >= clip.splits() : time >= TollerClip.STAFF_LEFT;
        return new TollerBody(clip, staff, staff && !(struck && off), !off, off, time >= clip.splits());
    }
}
