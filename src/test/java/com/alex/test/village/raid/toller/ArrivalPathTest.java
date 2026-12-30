package com.alex.test.village.raid.toller;

import com.alex.test.client.cinema.CameraPath;
import org.junit.jupiter.api.Test;

import java.util.stream.DoubleStream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArrivalPathTest {

    private static final double[] ALL = DoubleStream.concat(DoubleStream.of(ArrivalPath.SIDES), DoubleStream.of(ArrivalPath.LAST_SIDES)).toArray();

    @Test
    void theFilmEndsWhileHeStandsAndNobodyCanBeHurtYet() {
        for (double side : ALL) for (CameraPath path : new CameraPath[] {ArrivalPath.from(side), ArrivalPath.above(side)}) {
            assertTrue(path.length() >= TollerClip.CLIMB.lasts(), "he is all out of the ground");
            assertTrue(path.length() <= TollerClip.CLIMB.lasts() + TollerAct.ONE.beats(2), "before the guard ends");
        }
    }

    @Test
    void fromAboveTheCameraStaysOverHisHeadAndNearHim() {
        for (double side : ALL) for (double tick = 0; tick <= 130; tick += 5) {
            CameraPath.Pose pose = ArrivalPath.above(side).at(tick, 0);
            assertTrue(pose.y() > 4 && Math.hypot(pose.x(), pose.z()) < 2.6, tick + ": " + pose);
            assertTrue(pose.pitch() > 45 && pose.pitch() < 80, "looks down: " + pose.pitch());
        }
    }

    @Test
    void eachSideIsAnotherOne() {
        assertEquals(ALL.length, DoubleStream.of(ALL).map(side -> (side + 360) % 360).distinct().count());
    }
}
