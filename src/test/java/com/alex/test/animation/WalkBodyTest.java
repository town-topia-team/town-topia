package com.alex.test.animation;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static com.alex.test.animation.WalkBody.*;
import static org.junit.jupiter.api.Assertions.*;

class WalkBodyTest {

    private static Seen walking() {
        Seen s = new Seen();
        s.free = s.walks = s.arms = true;
        s.pace = 1f;
        s.dayTime = 6000;
        return s;
    }

    private static WalkBody after(Seen s, int ticks) {
        WalkBody b = new WalkBody();
        for (int i = 0; i < ticks; i++) b.tick(s);
        return b;
    }

    @Test
    void leansIntoAStartAndBackAtAStopAndNotInBetween() {
        WalkBody b = new WalkBody();
        Seen s = walking();
        s.pace = 0f;
        for (int i = 0; i < 5; i++) b.tick(s);
        s.pace = 1f;
        float most = 0f, least = 0f;
        for (int i = 0; i < 60; i++) { b.tick(s); most = Math.max(most, b.now[LEAN]); }
        assertTrue(most > 1f && most <= LEAN_ON, "start " + most);
        assertEquals(0f, b.now[LEAN], 0.1f);
        s.pace = 0f;
        s.walks = false;
        for (int i = 0; i < 60; i++) { b.tick(s); least = Math.min(least, b.now[LEAN]); }
        assertTrue(least < -1f && least >= -LEAN_BACK, "stop " + least);
        assertEquals(0f, b.now[LEAN], 0.1f);
    }

    /** Halting for two ticks at a door: the body does not jerk. */
    @Test
    void doesNotJerkWhenItHaltsForAMoment() {
        WalkBody b = new WalkBody();
        Seen s = walking();
        for (int i = 0; i < 40; i++) b.tick(s);
        float was = b.now[LEAN];
        for (int i = 0; i < 30; i++) {
            s.pace = i < 2 ? 0f : 1f;
            b.tick(s);
            assertTrue(Math.abs(b.now[LEAN] - was) < 1.4f, "tick " + i + ": " + (b.now[LEAN] - was));
            was = b.now[LEAN];
        }
    }

    /** At a corner it goes slower for a few ticks: neither a stop nor a start. */
    @Test
    void doesNotRockAtACorner() {
        WalkBody b = new WalkBody();
        Seen s = walking();
        for (int i = 0; i < 40; i++) b.tick(s);
        for (int i = 0; i < 40; i++) {
            s.pace = i % 20 < 6 ? 0.65f : 1f;
            b.tick(s);
            assertEquals(0f, b.now[LEAN], 0.8f, "tick " + i);
        }
    }

    @Test
    void freeAgainInTheMiddleOfAWalkIsNoStart() {
        Seen s = walking();
        WalkBody b = after(s, 40);
        s.free = false;
        for (int i = 0; i < 12; i++) b.tick(s);
        assertTrue(b.still());
        s.free = true;
        for (int i = 0; i < 30; i++) { b.tick(s); assertEquals(0f, b.now[LEAN], 0.2f); }
        // and seen for the first time in the evening it is tired already
        s.tires = true;
        s.dayTime = 14000;
        assertEquals(1f, after(s, 1).now[TIRED]);
    }

    @Test
    void theBodyGoesTheWayOfTheCurve() {
        Seen s = walking();
        s.turned = 8f;
        WalkBody b = after(s, 20);
        assertTrue(b.now[TILT] > 1.5f);
        s.turned = -8f;
        b = after(s, 20);
        assertTrue(b.now[TILT] < -1.5f);
        s.turned = 0.4f;
        b = after(s, 20);
        assertEquals(0f, b.now[TILT]);
    }

    /** 12-26: "the head seems wobbly, it looks weird or glitching". Who looks where is WalkLayer's; a clip keeps the head level (the old walk: 1, 2, 3 degrees). */
    @Test
    void theHeadStaysLevelInEveryWalk() throws Exception {
        String file = Files.readString(Path.of("src/main/resources/assets/towntopia", WalkStyle.FILE));
        for (WalkStyle style : WalkStyle.values()) {
            if (style == WalkStyle.PLAIN) continue;
            double[][] hips = turns(file, style.clip, "hips"), head = turns(file, style.clip, "head");
            double end = Math.max(hips[hips.length - 1][0], head[head.length - 1][0]);
            for (int c = 1; c <= 3; c++) {
                // in the room, and on its own shoulders: either one is seen
                double least = 999, most = -999, own = 999, ownMost = -999;
                for (int i = 0; i < 400; i++) {
                    double turned = at(head, c, end * i / 400), sum = at(hips, c, end * i / 400) + turned;
                    least = Math.min(least, sum);
                    most = Math.max(most, sum);
                    own = Math.min(own, turned);
                    ownMost = Math.max(ownMost, turned);
                }
                assertTrue(most - least < 2.6, style.clip + " head goes " + (most - least) + " degrees about axis " + c);
                assertTrue(ownMost - own < 2.6, style.clip + " head turns " + (ownMost - own) + " degrees on the shoulders about axis " + c);
            }
        }
    }

    private static double[][] turns(String file, String clip, String bone) {
        int at = file.indexOf("\"rotation\": {", file.indexOf("\"" + bone + "\": {", file.indexOf("\"" + clip + "\"")));
        Matcher key = Pattern.compile("\"([0-9.]+)\": \\[(-?[0-9.]+), *(-?[0-9.]+), *(-?[0-9.]+)").matcher(file.substring(at, file.indexOf("}", at)));
        java.util.List<double[]> keys = new java.util.ArrayList<>();
        while (key.find()) keys.add(new double[] {Double.parseDouble(key.group(1)), Double.parseDouble(key.group(2)), Double.parseDouble(key.group(3)), Double.parseDouble(key.group(4))});
        assertFalse(keys.isEmpty(), clip + " " + bone);
        return keys.toArray(new double[0][]);
    }

    private static double at(double[][] keys, int c, double time) {
        for (int i = 1; i < keys.length; i++) if (time <= keys[i][0]) {
            double span = keys[i][0] - keys[i - 1][0], x = span <= 0 ? 1 : Math.max(0, (time - keys[i - 1][0]) / span);
            return keys[i - 1][c] + (keys[i][c] - keys[i - 1][c]) * x;
        }
        return keys[keys.length - 1][c];
    }

    @Test
    void aLookOnTheWaySetsOffAndSettlesSoftly() {
        float before = 0f, now = 0f, last = 0f, most = 0f;
        for (int i = 0; i < 100; i++) {
            float next = HeadTurn.softly(before, now, i < 45 ? 50f : 0f), step = next - now;
            assertTrue(Math.abs(step - last) <= HeadTurn.SOFT_START + 0.01f, "jerk " + (step - last));
            assertTrue(Math.abs(step) <= HeadTurn.SOFT_PACE + 0.01f);
            assertTrue(next < 53f && next > -3f, "past it: " + next);
            most = Math.max(most, next);
            last = step;
            before = now;
            now = next;
        }
        assertTrue(most > 48f, "gets there: " + most);
        assertEquals(0f, now, 0.2f);
    }

    /** 12-26, review: a head on its way at the quick pace (a talk just over) swung up to 60 degrees past its goal as its villager set off. */
    @Test
    void settingOffWithTheHeadStillTurningDoesNotFlingIt() {
        for (float from = 15; from <= 60; from += 5) for (int quick = 1; quick <= 8; quick++) for (float to : new float[] {0f, 60f}) {
            float before = from, now = from;
            for (int i = 0; i < quick + 60; i++) {
                float next = i < quick ? HeadTurn.ease(now, to) : HeadTurn.softly(before, now, to);
                assertTrue(next > -3f && next < 63f, "from " + from + " to " + to + " after " + quick + ": " + next);
                before = now;
                now = next;
            }
            assertEquals(to, now, 1f);
        }
    }

    /** 12-26, review: tired in the evening the head dropped 9 degrees at every start and came up at every halt, in 5 ticks. */
    @Test
    void theEveningDroopComesAndGoesSlowly() {
        Seen s = walking();
        s.tires = true;
        s.dayTime = 14000;
        WalkBody b = after(s, 40);
        assertEquals(1f, smooth(b.now[BEARING]));
        float was = 1f;
        for (int i = 0; i < 120; i++) {
            s.walks = i >= 60;
            s.pace = s.walks ? 1f : 0f;
            b.tick(s);
            float is = smooth(b.now[BEARING]);
            assertTrue(9f * Math.abs(is - was) < 0.6f, "tick " + i + ": " + 9f * (is - was));
            if (i == 3) assertTrue(is > 0.9f, "a short halt is not seen: " + is);
            if (i == 59) assertEquals(0f, is);
            was = is;
        }
        assertEquals(1f, was);
    }

    /** Another walk begins in the middle of a walk (a worry): the middle of the arms' swing goes over with the clip. */
    @Test
    void theArmsGoOverIntoAnotherWalk() {
        Seen s = walking();
        s.middle = WalkStyle.PLAIN.arms;
        WalkBody b = after(s, 3);
        assertArrayEquals(WalkStyle.PLAIN.arms, b.middle);
        s.middle = WalkStyle.WORRIER.arms;
        for (int i = 0; i < 30; i++) {
            b.tick(s);
            for (int a = 0; a < 4; a++) assertTrue(Math.abs(b.middle[a] - b.middleBefore[a])
                    <= 0.26f * Math.abs(WalkStyle.WORRIER.arms[a] - WalkStyle.PLAIN.arms[a]) + 0.01f);
        }
        assertArrayEquals(WalkStyle.WORRIER.arms, b.middle, 0.1f);
    }

    @Test
    void stairsUpAndDownNeverBoth() {
        Seen s = walking();
        s.rise = 0.15f;
        WalkBody b = after(s, 30);
        assertTrue(b.now[UP] > 0.9f);
        assertEquals(0f, b.now[DOWN]);
        s.rise = -0.15f;
        for (int i = 0; i < 40; i++) b.tick(s);
        assertTrue(b.now[DOWN] > 0.9f);
        assertEquals(0f, b.now[UP]);
    }

    @Test
    void kneesGiveOnceAndComeUpAgain() {
        Seen s = walking();
        WalkBody b = after(s, 20);
        assertEquals(0f, b.now[GIVE]);
        s.landed = 0.22f;                      // down a stair
        b.tick(s);
        assertEquals(0f, b.now[GIVE]);
        s.landed = 0.45f;                      // three blocks
        b.tick(s);
        s.landed = 0f;
        float most = b.now[GIVE];
        for (int i = 0; i < 25; i++) { b.tick(s); most = Math.max(most, b.now[GIVE]); }
        assertTrue(most > 0.25f && most <= 1f, "give " + most);
        assertEquals(0f, b.now[GIVE]);
    }

    @Test
    void workTakesTheBodyBackWithNothingLeft() {
        Seen s = walking();
        s.turned = 8f;
        s.passing = 1f;
        s.rise = 0.15f;
        WalkBody b = after(s, 30);
        s.free = false;
        float was = b.now[FREE];
        for (int i = 0; i < 5; i++) { b.tick(s); assertTrue(b.now[FREE] < was); was = b.now[FREE]; }
        b.tick(s);
        b.tick(s);
        assertTrue(b.still());
    }

    @Test
    void theShoulderSetsOffSoftly() {
        Seen s = walking();
        WalkBody b = after(s, 10);
        float was = 0f, step = 0f;
        for (int i = 0; i < 40; i++) {
            s.passing = i < 20 ? 1f : -1f;
            b.tick(s);
            assertTrue(Math.abs(b.now[PASS] - was - step) < 6f, "jolt at " + i);
            step = b.now[PASS] - was;
            was = b.now[PASS];
        }
        assertEquals(-PASS_MOST, was, 0.5f);
    }

    @Test
    void tiredInTheEveningOnly() {
        assertEquals(0f, evening(6000));
        assertEquals(1f, evening(14000));
        assertEquals(1f, evening(22000));
        assertEquals(0f, evening(23500));
        assertTrue(evening(12250) > 0.3f && evening(12250) < 0.7f);
    }

    @Test
    void anArmNeverStopsNorWhirls() {
        for (float own : new float[] {0.88f, 1.12f}) for (float t : new float[] {0, 1}) for (float h : new float[] {0, 1})
            for (float tool : new float[] {0, 1}) {
                float share = WalkBody.swing(own, t, h, tool);
                assertTrue(share >= 0.3f && share <= 1.25f, "share " + share);
            }
        assertTrue(WalkBody.swing(1f, 0f, 0f, 1f) < WalkBody.swing(1f, 0f, 0f, 0f));
    }

    @Test
    void aKneeHasOnlySoMuchRoom() {
        assertEquals(22f, WalkBody.knee(60f, 22f));
        assertEquals(10f, WalkBody.knee(75f, 22f));
        assertEquals(0f, WalkBody.knee(95f, 22f));
        assertEquals(12f, WalkBody.reach(0f, 0f), 1e-4);
        assertEquals(12 * Math.cos(0.4), WalkBody.reach(0.4f, 0.8f), 1e-4);
    }

    /** 12-26: the march's knees came up to about 100 degrees and pulled the texture on them out of shape. */
    @Test
    void noKneeIsBentOutOfShape() throws Exception {
        String file = Files.readString(Path.of("src/main/resources/assets/towntopia", WalkStyle.FILE));
        for (WalkStyle style : WalkStyle.values()) {
            if (style == WalkStyle.PLAIN) continue;
            int from = file.indexOf("\"" + style.clip + "\"");
            for (String bone : new String[] {"left_shin", "right_shin"}) {
                int at = file.indexOf("\"rotation\": {", file.indexOf("\"" + bone + "\": {", from));
                Matcher key = Pattern.compile("\"([0-9.]+)\": \\[(-?[0-9.]+),").matcher(file.substring(at, file.indexOf("}", at)));
                int keys = 0;
                for (; key.find(); keys++) assertTrue(Math.abs(Double.parseDouble(key.group(2))) <= 76, style.clip + " " + bone + " " + key.group(2));
                assertTrue(keys > 4, style.clip + " " + bone);
            }
        }
    }

    /** 10-17 and 12-26: legs that hurry were turned down. No walk but the skip moves a leg quicker than a run does (17 a tick, the shin 27). */
    @Test
    void noWalkHurriesItsLegs() throws Exception {
        String file = Files.readString(Path.of("src/main/resources/assets/towntopia", WalkStyle.FILE));
        for (WalkStyle style : WalkStyle.values()) {
            if (style == WalkStyle.PLAIN || style == WalkStyle.SKIP) continue;
            int from = file.indexOf("\"" + style.clip + "\"");
            for (String bone : new String[] {"left_leg", "right_leg", "left_shin", "right_shin"}) {
                int at = file.indexOf("\"rotation\": {", file.indexOf("\"" + bone + "\": {", from));
                Matcher key = Pattern.compile("\"([0-9.]+)\": \\[(-?[0-9.]+),").matcher(file.substring(at, file.indexOf("}", at)));
                java.util.List<double[]> keys = new java.util.ArrayList<>();
                while (key.find()) keys.add(new double[] {Double.parseDouble(key.group(1)), Double.parseDouble(key.group(2))});
                for (int i = 1; i < keys.size(); i++) {
                    double quick = Math.abs(keys.get(i)[1] - keys.get(i - 1)[1]) / (keys.get(i)[0] - keys.get(i - 1)[0]) / 20;
                    assertTrue(quick < (bone.endsWith("leg") ? 18 : 25), style.clip + " " + bone + " " + quick + " degrees a tick at " + keys.get(i)[0]);
                }
            }
        }
    }

    @Test
    void oneFootIsUpAtATime() {
        for (int i = 0; i < 100; i++) {
            double at = i / 100.0;
            assertTrue(Math.min(inAir(at, true), inAir(at, false)) < 0.05f, "both at " + at);
        }
        assertTrue(inAir(0.1, true) > 0.5f && inAir(0.1, false) == 0f);
        assertTrue(inAir(0.6, false) > 0.5f && inAir(0.6, true) == 0f);
    }

    /** The middles in WalkStyle's table are those of the clips. */
    @Test
    void theArmsSwingAboutTheirMiddle() throws Exception {
        String file = Files.readString(Path.of("src/main/resources/assets/towntopia", WalkStyle.FILE));
        String[] bones = {"left_arm", "bone", "right_arm", "bone2"};
        for (WalkStyle style : WalkStyle.values()) {
            assertEquals(4, style.arms.length, style.clip);
            if (style == WalkStyle.PLAIN) continue;
            int from = file.indexOf("\"" + style.clip + "\"");
            for (int i = 0; i < 4; i++) {
                int at = file.indexOf("\"rotation\": {", file.indexOf("\"" + bones[i] + "\": {", from));
                Matcher key = Pattern.compile("\"([0-9.]+)\": \\[(-?[0-9.]+),").matcher(file.substring(at, file.indexOf("}", at)));
                double sum = 0, lastAt = -1, last = 0;
                while (key.find()) {
                    double t = Double.parseDouble(key.group(1)), x = Double.parseDouble(key.group(2));
                    if (lastAt >= 0) sum += (t - lastAt) * (x + last) / 2;
                    lastAt = t;
                    last = x;
                }
                assertEquals(sum / lastAt, style.arms[i], 1.0, style.clip + " " + bones[i]);
            }
        }
    }
}
