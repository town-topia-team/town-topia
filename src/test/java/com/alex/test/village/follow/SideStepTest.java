package com.alex.test.village.follow;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** A villager that walks as the game moves it (turns, slides a little), a map of open tiles, and people in its way. */
class SideStepTest {

    /** Blocks a tick at a walk. */
    static final double PACE = 0.163;

    interface Map { boolean open(int x, int z); }

    /** Somebody by the clock: where they are at tick t. */
    record Person(DoubleUnaryOperator x, DoubleUnaryOperator z) {
        static Person still(double x, double z) { return new Person(t -> x, t -> z); }
        static Person going(double x, double z, double vx, double vz) { return new Person(t -> x + vx * t, t -> z + vz * t); }
    }

    static final class Walk {
        double nearest = Double.POSITIVE_INFINITY, furthestOff, sharpest;
        int ticks, rounds, noRoom, flips, farOff, longestFarOff;
        boolean arrived, ranIntoWall;
        final StringBuilder path = new StringBuilder();
    }

    static List<RouteTile> tiles(int[]... at) {
        List<RouteTile> route = new ArrayList<>();
        Step walk = new Step(StepKind.WALK, 0.0, 0.0);
        for (int[] a : at) route.add(new RouteTile(a[0], a[1], 64.0, a.length > 2, walk));
        return route;
    }

    static List<RouteTile> straight(int length) {
        int[][] at = new int[length + 1][];
        for (int x = 0; x <= length; x++) at[x] = new int[]{x, 0};
        return tiles(at);
    }

    static Walk walk(List<RouteTile> route, Map map, double limit, Person... people) {
        RouteLine line = RouteLine.build(route, (x, z, stand) -> map.open(x, z));
        LinePursuit pursuit = new LinePursuit(line);
        SideStep aside = new SideStep();
        SideStep.Ground ground = (ax, az, bx, bz) -> RouteLine.sweepClear(ax, az, bx, bz, 0.35, map::open);
        double x = line.x(0), z = line.z(0), vx = 0, vz = 0;
        double yaw = Math.atan2(line.z(1) - line.z(0), line.x(1) - line.x(0));
        Walk w = new Walk();
        int lastSide = 0;
        for (int t = 0; t < 900; t++) {
            pursuit.beside(aside.until());
            pursuit.update(x, z);
            w.furthestOff = Math.max(w.furthestOff, pursuit.offLine());
            // FollowWalk's rule: 10 ticks more than 1.5 off its line is stuck.
            w.farOff = pursuit.offLine() > 1.5 ? w.farOff + 1 : 0;
            w.longestFarOff = Math.max(w.longestFarOff, w.farOff);
            if (pursuit.done()) { w.arrived = true; break; }
            List<SideStep.Other> others = new ArrayList<>();
            for (int i = 0; i < people.length; i++) {
                double ox = people[i].x.applyAsDouble(t), oz = people[i].z.applyAsDouble(t);
                others.add(new SideStep.Other(i, ox, oz, ox - people[i].x.applyAsDouble(t - 1), oz - people[i].z.applyAsDouble(t - 1)));
                w.nearest = Math.min(w.nearest, Math.hypot(ox - x, oz - z));
            }
            SideStep.Doing doing = aside.update(x, z, PACE, line, pursuit.progress(), limit, others, ground);
            if (doing == SideStep.Doing.NO_ROOM) w.noRoom++;
            double ax = pursuit.aimX(), az = pursuit.aimZ();
            if (doing == SideStep.Doing.ROUND) { ax = aside.aimX(); az = aside.aimZ(); }
            double want = Math.atan2(az - z, ax - x), turn = wrap(want - yaw);
            w.sharpest = Math.max(w.sharpest, t < 3 ? 0 : Math.abs(turn));
            int s = Math.abs(turn) < 0.12 ? 0 : (int) Math.signum(turn);
            if (s != 0 && s != lastSide) { w.flips++; lastSide = s; }
            yaw += Math.max(-Math.PI / 2, Math.min(Math.PI / 2, turn));
            // Minecraft: the ground keeps 0.546 of the pace, the legs add the rest.
            vx = vx * 0.546 + Math.cos(yaw) * PACE * 0.454;
            vz = vz * 0.546 + Math.sin(yaw) * PACE * 0.454;
            x += vx;
            z += vz;
            if (!RouteLine.sweepClear(x, z, x, z, 0.29, map::open)) w.ranIntoWall = true;
            w.path.append(String.format(java.util.Locale.ROOT, "%d %.2f %.2f %s%n", t, x, z, doing));
            w.ticks = t;
        }
        w.rounds = aside.rounds();
        return w;
    }

    static double wrap(double a) {
        while (a > Math.PI) a -= 2 * Math.PI;
        while (a < -Math.PI) a += 2 * Math.PI;
        return a;
    }

    private static final Map FIELD = (x, z) -> true;
    private static final double FREE = Double.POSITIVE_INFINITY;

    private static void roundThem(Walk w, String what) {
        assertTrue(w.arrived, what + ": arrived\n" + w.path);
        assertFalse(w.ranIntoWall, what + ": kept off the walls\n" + w.path);
        assertTrue(w.nearest >= 0.6, what + ": kept off them, nearest " + w.nearest + "\n" + w.path);
        assertTrue(w.furthestOff <= 1.25, what + ": off the line by " + w.furthestOff);
    }

    @Test
    void aFreeRoadIsWalkedAsBefore() {
        Walk alone = walk(straight(14), FIELD, FREE);
        Walk beside = walk(straight(14), FIELD, FREE, Person.still(7.5, 1.6));
        assertEquals(alone.path.toString(), beside.path.toString());
        assertEquals(0, beside.rounds);
    }

    @Test
    void roundSomebodyWhoStandsThere() {
        Walk alone = walk(straight(14), FIELD, FREE);
        for (double off = -0.6; off <= 0.61; off += 0.1) {
            for (double at = 4.0; at <= 11.0; at += 0.7) {
                Walk w = walk(straight(14), FIELD, FREE, Person.still(at, 0.5 + off));
                roundThem(w, "at " + at + ", " + off + " beside");
                assertEquals(1, w.rounds, "one way round\n" + w.path);
                assertTrue(w.flips <= 4, "out, back and straight on, no dithering: " + w.flips + "\n" + w.path);
                assertTrue(w.sharpest < Math.toRadians(50), "no sharp turn: " + Math.toDegrees(w.sharpest));
                assertTrue(w.ticks - alone.ticks <= 8, "hardly longer: " + (w.ticks - alone.ticks));
            }
        }
    }

    @Test
    void theShorterSideIsTaken() {
        assertTrue(walk(straight(14), FIELD, FREE, Person.still(7.5, 0.8)).path.toString().contains(" 0.1"));
        Walk left = walk(straight(14), FIELD, FREE, Person.still(7.5, 0.9)), right = walk(straight(14), FIELD, FREE, Person.still(7.5, 0.1));
        assertTrue(least(left) < 0.2 && most(left) < 0.62, "away from them: " + left.path);
        assertTrue(most(right) > 0.8 && least(right) > 0.38, "away from them: " + right.path);
    }

    private static double least(Walk w) { return w.path.toString().lines().mapToDouble(l -> Double.parseDouble(l.split(" ")[2])).min().orElseThrow(); }

    private static double most(Walk w) { return w.path.toString().lines().mapToDouble(l -> Double.parseDouble(l.split(" ")[2])).max().orElseThrow(); }

    @Test
    void theSideWithRoomIsTaken() {
        // A wall on the side that would be shorter.
        Map wall = (x, z) -> z >= 0;
        roundThem(walk(straight(14), wall, FREE, Person.still(7.5, 0.7)), "wall to the left");
        roundThem(walk(straight(14), (x, z) -> z <= 0, FREE, Person.still(7.5, 0.3)), "wall to the right");
    }

    @Test
    void aStreetThreeWide() {
        roundThem(walk(straight(14), (x, z) -> z >= -1 && z <= 1, FREE, Person.still(7.5, 0.5)), "middle of three");
    }

    @Test
    void noRoomNoWay() {
        Walk w = walk(straight(14), (x, z) -> z == 0, FREE, Person.still(7.5, 0.5));
        assertEquals(0, w.rounds);
        assertTrue(w.noRoom > 5, "says there is no room");
        assertTrue(w.arrived && !w.ranIntoWall);
    }

    @Test
    void notPastTheEndOfPlainGround() {
        Walk w = walk(straight(14), FIELD, 7.6, Person.still(7.5, 0.5));
        assertEquals(0, w.rounds, "the line steps up right behind them");
    }

    @Test
    void somebodyWhereItIsGoing() {
        Walk w = walk(straight(8), FIELD, FREE, Person.still(8.5, 0.5));
        assertEquals(0, w.rounds, "goes to them, not round them");
        assertTrue(w.arrived);
    }

    @Test
    void roundACorner() {
        List<RouteTile> route = tiles(new int[]{0, 0}, new int[]{1, 0}, new int[]{2, 0}, new int[]{3, 0}, new int[]{4, 0}, new int[]{5, 0},
                new int[]{6, 0, 1}, new int[]{6, 1}, new int[]{6, 2}, new int[]{6, 3}, new int[]{6, 4}, new int[]{6, 5}, new int[]{6, 6});
        for (double dx = -1.5; dx <= 1.01; dx += 0.25) for (double dz = -1.0; dz <= 1.51; dz += 0.25) {
            Walk w = walk(route, FIELD, FREE, Person.still(6.5 + dx, 0.5 + dz));
            assertTrue(w.arrived, dx + ", " + dz + "\n" + w.path);
            assertTrue(w.nearest >= 0.55, dx + ", " + dz + ": nearest " + w.nearest + "\n" + w.path);
        }
    }

    /** Bend after bend, a step apart: going round somebody there it is past several of them before it is back on its line. */
    @Test
    void alongAWindingWay() {
        java.util.Random random = new java.util.Random(4);
        int rounds = 0, lost = 0, far = 0, walls = 0;
        for (int n = 0; n < 3000; n++) {
            List<int[]> at = new ArrayList<>();
            java.util.Set<Long> open = new java.util.HashSet<>();
            int x = 0, z = 0, heading = random.nextInt(3) - 1;
            while (at.size() < 26) {
                at.add(new int[]{x, z});
                for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) open.add((long) (x + dx) << 32 ^ (z + dz) & 0xFFFFFFFFL);
                if (random.nextInt(2) == 0) heading = random.nextInt(3) - 1;
                boolean down = random.nextInt(3) == 0;
                x += down ? 0 : 1;
                z += down ? (heading == 0 ? 1 : heading) : heading;
            }
            int[] there = at.get(8 + random.nextInt(8));
            Person who = Person.still(there[0] + random.nextDouble(), there[1] + random.nextDouble());
            Walk w = walk(tiles(at.toArray(new int[0][])), (tx, tz) -> open.contains((long) tx << 32 ^ tz & 0xFFFFFFFFL), FREE, who);
            rounds += w.rounds;
            if (!w.arrived) lost++;
            if (w.longestFarOff >= 10) far++;
            if (w.ranIntoWall) walls++;
        }
        System.out.println("winding ways: ways round " + rounds + ", never there " + lost + ", taken for stuck " + far + ", into a wall " + walls);
        assertTrue(rounds > 500, "ways round " + rounds);
        assertEquals(0, lost, "never there");
        assertEquals(0, far, "taken for stuck");
        assertEquals(0, walls, "into a wall");
    }

    @Test
    void somebodyWhoWalks() {
        for (double v : new double[]{0.065, 0.12, 0.216, 0.28}) {
            for (double off = -0.5; off <= 0.51; off += 0.25) {
                roundThem(walk(straight(20), FIELD, FREE, Person.going(16.5, 0.5 + off, -v, 0)), "towards it at " + v + ", " + off + " beside");
                Walk across = walk(straight(20), FIELD, FREE, Person.going(9.5, 0.5 + off - 40 * v, 0, v));
                assertTrue(across.arrived && across.nearest >= 0.5, "across at " + v + ", " + off + ": " + across.nearest + "\n" + across.path);
            }
        }
        roundThem(walk(straight(30), FIELD, FREE, Person.going(4.5, 0.5, 0.065, 0)), "overtaking a sneaker");
        Walk with = walk(straight(20), FIELD, FREE, Person.going(2.5, 0.5, 0.216, 0));
        assertEquals(0, with.rounds, "one who walks off faster is not in the way");
    }

    @Test
    void somebodyWhoStepsAsideTheSameWayOrStops() {
        // Walks up, then to the side the villager goes, then stands.
        for (int turn = 5; turn < 40; turn += 5) for (int way = -1; way <= 1; way += 2) {
            int at = turn, s = way;
            Person p = new Person(t -> 12.5 - 0.2 * Math.min(t, at), t -> 0.5 + s * 0.15 * Math.max(0, Math.min(5, t - at)));
            Walk w = walk(straight(20), FIELD, FREE, p);
            assertTrue(w.arrived, "turn " + turn + " " + way);
            assertTrue(w.flips <= 8, "no dithering: " + w.flips + "\n" + w.path);
        }
    }

    @Test
    void two() {
        roundThem(walk(straight(20), FIELD, FREE, Person.still(7.5, 0.5), Person.still(12.5, 0.4)), "one after the other");
        roundThem(walk(straight(20), FIELD, FREE, Person.still(7.5, 0.5), Person.still(7.5, 1.4)), "side by side");
        Walk gate = walk(straight(20), FIELD, FREE, Person.still(7.5, -0.4), Person.still(7.5, 0.5), Person.still(7.5, 1.4));
        assertTrue(gate.arrived, "three abreast: through as before\n" + gate.path);
        assertEquals(0, gate.rounds, "no way through between them is tried");
    }

    /** It stands a step before somebody who stays there; from there it goes round them, the map allowing. */
    private static Walk fromAStand(Map map, double ahead, double aside) {
        RouteLine line = RouteLine.build(straight(14), (x, z, stand) -> map.open(x, z));
        LinePursuit pursuit = new LinePursuit(line);
        SideStep step = new SideStep();
        SideStep.Ground ground = (ax, az, bx, bz) -> RouteLine.sweepClear(ax, az, bx, bz, 0.35, map::open);
        double x = line.x(0), z = line.z(0), vx = 0, vz = 0;
        Walk w = new Walk();
        for (double on = 0; on <= 5.0; on += 0.1) pursuit.update(x = line.x(0) + on, z);
        SideStep.Other o = new SideStep.Other(1, x + ahead, z + aside, 0, 0);
        for (int t = 0; t < 300; t++) {
            pursuit.beside(step.until());
            pursuit.update(x, z);
            if (pursuit.done()) { w.arrived = true; break; }
            w.nearest = Math.min(w.nearest, Math.hypot(o.x() - x, o.z() - z));
            w.furthestOff = Math.max(w.furthestOff, pursuit.offLine());
            SideStep.Doing doing = step.update(x, z, PACE, line, pursuit.progress(), FREE, List.of(o), ground, !step.active() && w.rounds == 0);
            if (doing == SideStep.Doing.NO_ROOM) { w.noRoom++; break; }
            w.rounds = step.rounds();
            double ax = doing == SideStep.Doing.ROUND ? step.aimX() : pursuit.aimX(), az = doing == SideStep.Doing.ROUND ? step.aimZ() : pursuit.aimZ();
            double yaw = Math.atan2(az - z, ax - x);
            vx = vx * 0.546 + Math.cos(yaw) * PACE * 0.454;
            vz = vz * 0.546 + Math.sin(yaw) * PACE * 0.454;
            x += vx;
            z += vz;
            if (!RouteLine.sweepClear(x, z, x, z, 0.29, map::open)) w.ranIntoWall = true;
            w.path.append(String.format(java.util.Locale.ROOT, "%d %.2f %.2f %s%n", t, x, z, doing));
        }
        return w;
    }

    @Test
    void fromAStandItStepsRoundWhoeverStays() {
        for (double ahead = 0.7; ahead <= 1.4; ahead += 0.1) {
            for (double aside = -0.4; aside <= 0.41; aside += 0.2) {
                Walk w = fromAStand(FIELD, ahead, aside);
                String what = ahead + " ahead, " + aside + " aside, nearest " + w.nearest + "\n" + w.path;
                assertTrue(w.arrived, what);
                assertEquals(1, w.rounds, what);
                assertTrue(w.nearest >= 0.55, what);
                assertTrue(w.furthestOff <= 1.3, what);
            }
        }
    }

    /** Out, and straight back past the same people: the way out and the way back lie on each other. It must not spin between them. */
    @Test
    void aRouteThatTurnsBackOnItself() {
        List<int[]> at = new ArrayList<>();
        for (int x = 0; x <= 7; x++) at.add(new int[]{x, 0});
        at.add(new int[]{7, 1});
        at.add(new int[]{7, 2});
        for (int x = 6; x >= 1; x--) at.add(new int[]{x, 2});
        List<RouteTile> route = tiles(at.toArray(new int[0][]));
        java.util.Set<List<Integer>> open = new java.util.HashSet<>();
        for (int[] t : at) for (int dx = 0; dx <= 1; dx++) for (int dz = -1; dz <= 0; dz++) open.add(List.of(t[0] + dx, t[1] + dz));
        Walk w = walk(route, (x, z) -> open.contains(List.of(x, z)), FREE, Person.still(7.29, 0.32), Person.still(6.76, 0.73));
        assertTrue(w.arrived, w.path.toString());
        assertTrue(w.ticks < 130, "took " + w.ticks);
    }

    @Test
    void fromAStandWithWallsBesideThereIsNoWay() {
        Walk w = fromAStand((x, z) -> z == 0, 1.1, 0);
        assertEquals(1, w.noRoom);
        assertEquals(0, w.rounds);
        // One side only: that one is taken, and never into the wall.
        Walk one = fromAStand((x, z) -> z >= 0, 1.1, 0);
        assertTrue(one.arrived && !one.ranIntoWall, one.path.toString());
        assertTrue(one.nearest >= 0.55, "nearest " + one.nearest);
    }

    @Test
    void neverIntoAWallWhateverStandsAbout() {
        java.util.Random r = new java.util.Random(7);
        int rounds = 0, touched = 0, met = 0;
        for (int n = 0; n < 4000; n++) {
            java.util.Set<Long> walls = new java.util.HashSet<>();
            for (int i = 0; i < 14; i++) {
                int wx = r.nextInt(16), wz = r.nextInt(7) - 3;
                if (wz != 0) walls.add(((long) wx << 32) ^ (wz & 0xFFFFFFFFL));
            }
            Map map = (x, z) -> !walls.contains(((long) x << 32) ^ (z & 0xFFFFFFFFL));
            double still = r.nextBoolean() ? 0 : 1;
            Person p = Person.going(4 + r.nextDouble() * 8, -0.3 + r.nextDouble() * 1.6, still * (r.nextDouble() - 0.6) * 0.3, still * (r.nextDouble() - 0.5) * 0.05);
            Walk w = walk(straight(15), map, FREE, p);
            assertTrue(w.arrived, "walk " + n + "\n" + w.path);
            assertFalse(w.ranIntoWall, "walk " + n + " into a wall\n" + w.path);
            if (w.rounds > 0) { rounds++; if (w.nearest < 0.55) touched++; }
        }
        assertTrue(rounds > 1500, "ways round: " + rounds);
        assertTrue(touched < rounds / 50, touched + " of " + rounds + " touched");
        System.out.println("random walks: " + rounds + " ways round, " + touched + " touched");
    }
}
