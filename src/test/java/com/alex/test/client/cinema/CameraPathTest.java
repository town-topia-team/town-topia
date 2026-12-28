package com.alex.test.client.cinema;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CameraPathTest {

    private static CameraPath.Key key(double tick, double yaw, double radius, double height, double look, CameraPath.Ease ease) {
        return new CameraPath.Key(tick, yaw, radius, height, look, 50, ease);
    }

    @Test
    void standsBeforeHimAndLooksAtHim() {
        // He looks south (0): the camera stands south of him and looks north.
        CameraPath.Pose pose = new CameraPath(List.of(key(0, 0, 4, 1, 1, CameraPath.Ease.SMOOTH))).at(0, 0);
        assertEquals(0, pose.x(), 1e-9);
        assertEquals(4, pose.z(), 1e-9);
        assertEquals(180, Math.abs(pose.yaw()), 1e-9);
        assertEquals(0, pose.pitch(), 1e-9);
    }

    @Test
    void alwaysLooksAtTheMiddle() {
        CameraPath path = new CameraPath(List.of(key(0, 30, 3, 0.4, 0.4, CameraPath.Ease.SMOOTH), key(60, -20, 6, 3, 1.5, CameraPath.Ease.SMOOTH)));
        for (double tick = 0; tick <= 60; tick += 5) for (double facing = -180; facing < 180; facing += 45) {
            CameraPath.Pose pose = path.at(tick, facing);
            double turn = Math.toRadians(pose.yaw()), flat = Math.hypot(pose.x(), pose.z());
            assertEquals(0, pose.x() - Math.sin(turn) * flat, 1e-6);
            assertEquals(0, pose.z() + Math.cos(turn) * flat, 1e-6);
        }
    }

    @Test
    void looksDownFromAbove() {
        assertTrue(new CameraPath(List.of(key(0, 0, 4, 5, 1, CameraPath.Ease.SMOOTH))).at(0, 0).pitch() > 40);
    }

    @Test
    void reachesEveryKeyAndHoldsTheLast() {
        CameraPath path = new CameraPath(List.of(key(0, 0, 3, 1, 1, CameraPath.Ease.SMOOTH), key(20, 0, 5, 1, 1, CameraPath.Ease.WHIP), key(40, 0, 2, 1, 1, CameraPath.Ease.CUT)));
        assertEquals(3, path.at(0, 0).z(), 1e-9);
        assertEquals(4, path.at(10, 0).z(), 1e-9);
        assertEquals(5, path.at(20, 0).z(), 1e-9);
        assertEquals(5, path.at(39.9, 0).z(), 1e-9);
        assertEquals(2, path.at(40, 0).z(), 1e-9);
        assertEquals(2, path.at(400, 0).z(), 1e-9);
        assertEquals(40, path.length());
    }

    @Test
    void neverJumpsWithinAMove() {
        CameraPath path = new CameraPath(List.of(key(0, 28, 3.5, 0.5, 0.25, CameraPath.Ease.SMOOTH), key(38, 25, 2.9, 0.42, 0.35, CameraPath.Ease.SMOOTH),
                key(130, 8, 6.2, 2.7, 1.5, CameraPath.Ease.SMOOTH)));
        CameraPath.Pose last = path.at(0, 77);
        for (double tick = 0.5; tick <= 130; tick += 0.5) {
            CameraPath.Pose pose = path.at(tick, 77);
            assertTrue(Math.hypot(Math.hypot(pose.x() - last.x(), pose.y() - last.y()), pose.z() - last.z()) < 0.06);
            last = pose;
        }
    }
}
