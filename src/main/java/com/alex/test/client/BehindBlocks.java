package com.alex.test.client;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;

import java.util.Arrays;

/**
 * Villagers nobody can see are not posed and not drawn: those standing wholly behind blocks. Minecraft draws every
 * mob in the direction of view, walls or not; in a town that was 7 in 10 of the villagers drawn (measured
 * 2026-12-24, docs/features/performance/2026-12-24-400-villagers-fps.md).
 *
 * <p>A few lines run from points on the villager, and a bit around him, to the camera ({@link SightLine}). One free
 * line and he is drawn. Only blocks that fill their whole cell and cannot be seen through stop a line: doors, glass,
 * stairs, slabs, fences and leaves never hide anybody, so a mistake costs a little time and not a missing villager.
 *
 * <p>A hidden one is looked at again many times a second, also from where the camera is heading, so that he is there
 * when the camera comes round the corner. One who was seen stays drawn {@link #LINGER} ms longer. Always drawn: the
 * near ones, those with an outline (it shows through walls on purpose), the one on a lead, and everybody while
 * {@code /villagerstatus} shows names. Never asked in the shader packs' sun pass, where shadows are drawn.
 *
 * <p>{@code /villagerfps unseen on|off}. Render thread only.
 */
final class BehindBlocks {

    /** {@code /villagerfps unseen}. */
    static volatile boolean enabled = true;

    /** Nearer than this (blocks) a villager is always drawn. */
    private static final double NEAR = 8;
    /** Blocks around his body that count as him: raised arms, hats, things in his hands, and a head start at corners. */
    private static final double MARGIN = 0.5;
    /** Above his head while a thought bubble shows (ThoughtBubbleRenderer draws it that far up). */
    private static final double BUBBLE = 1.2;
    /** Farthest apart, in blocks, two lines leave his body: no gap of a block's width goes unnoticed. */
    private static final double APART = 0.45;
    /** Bigger than this (blocks) his box holds something he threw far (the Builder): always drawn. */
    private static final double BIG = 3.2;
    /** ms a villager stays drawn after the last free line: who steps behind a post and out again was never gone. */
    private static final long LINGER = 1000;
    /** ms until one who was seen is asked again. */
    private static final int SEEN_AGAIN = 150;
    /** How far ahead (seconds, and at most blocks) the camera's own movement is looked along. */
    private static final double AHEAD = 0.15, AHEAD_MOST = 1.5;
    /** Most blocks looked at per ms of frame (under a tenth of its time), and at least and at most in one frame. */
    private static final int STEPS_PER_MS = 3600, FEWEST_STEPS = 10_000, MOST_STEPS = 120_000;
    /** A frame out of steps believes an old "hidden" only this long (ms), and only this near (blocks) to where it was found. */
    private static final long STALE = 200;
    private static final double STALE_NEAR = 0.3;
    /** Blocks the camera moves until everybody is asked again at once, and in one frame until all answers are void (a teleport, F5). */
    private static final double MOVED = 1, JUMPED = 2;

    private static final class Sight {
        boolean hidden;
        long seenAt = Long.MIN_VALUE / 2, askedAt = Long.MIN_VALUE / 2, askAgain = Long.MIN_VALUE / 2;
        /** Where on the villager the last free line left, -1 to 1 across and up. */
        double across, up;
        int part, round;
        /** Due, but the steps of the frame were used up. */
        boolean waits;
        /** {@link #keepsUp}: his tick when last posed, the changes the server had sent by then, and until when he is posed at every tick. */
        int posedTick = Integer.MIN_VALUE, changes, busyUntil = Integer.MIN_VALUE;
        boolean walked;
        /** Where the camera was when last asked. */
        double fromX, fromY, fromZ;

        /** Whether the camera has gone farther than this since. */
        boolean cameraLeft(double blocks) {
            double dx = eyeX - fromX, dy = eyeY - fromY, dz = eyeZ - fromZ;
            return dx * dx + dy * dy + dz * dz > blocks * blocks;
        }
    }

    private static final Int2ObjectOpenHashMap<Sight> SIGHTS = new Int2ObjectOpenHashMap<>();
    private static ClientLevel level;
    private static int frame = -1;
    private static long now, trailAt;
    private static double eyeX, eyeY, eyeZ, trailX, trailY, trailZ, aheadX, aheadY, aheadZ;
    private static boolean moving, eyeInBlock;
    /** Somebody was left waiting in this frame, and in the one before. */
    private static boolean waiting, waitedLast;
    private static int hiding, lastHiding, lastSteps, mostSteps = FEWEST_STEPS;
    /** Over 1 while frames run out of steps: hidden ones are asked again that much later, so that all get a turn (60 ms at most). */
    private static double patience = 1;

    private static final BlockPos.MutableBlockPos CELL = new BlockPos.MutableBlockPos();
    /**
     * The 16-block cubes looked into this frame, by a number made of their place: finding a block's cube through the world
     * was most of the cost of a line. Only for one frame, so a cube loaded or dropped since is never missed.
     */
    private static final int CUBES = 512;
    private static final long[] CUBE_AT = new long[CUBES];
    private static final int[] CUBE_FRAME = new int[CUBES];
    private static final LevelChunkSection[] CUBE = new LevelChunkSection[CUBES];
    private static final SightLine.Solid SOLID = (x, y, z) -> {
        LevelChunkSection cube = cube(x >> 4, y >> 4, z >> 4);
        if (cube == null) return false;
        BlockState state = cube.getBlockState(x & 15, y & 15, z & 15);
        return !state.isAir() && state.isSolidRender(level, CELL.set(x, y, z));
    };

    /** The cube at these cube coordinates; null: nothing but air, not loaded, or above or below the world. */
    private static LevelChunkSection cube(int x, int y, int z) {
        long at = SectionPos.asLong(x, y, z);
        int slot = (x * 31 + z) * 31 + y & CUBES - 1;
        if (CUBE_FRAME[slot] == cubesFrame && CUBE_AT[slot] == at) return CUBE[slot];
        LevelChunkSection cube = null;
        if (y >= level.getMinSection() && y < level.getMaxSection()) {
            cube = level.getChunk(x, z).getSection(level.getSectionIndexFromSectionY(y));
            if (cube.hasOnlyAir()) cube = null;
        }
        CUBE_FRAME[slot] = cubesFrame;
        CUBE_AT[slot] = at;
        CUBE[slot] = cube;
        return cube;
    }

    /** Goes up every frame; the cubes of earlier frames do not count. */
    private static int cubesFrame = 1;

    private BehindBlocks() {}

    /** The world is left: nothing of it is kept (KeptAnimals). */
    static void forget() {
        SIGHTS.clear();
        level = null;
        Arrays.fill(CUBE, null);
        cubesFrame++;
    }

    /** Whether {@code villager}, already known to stand in the direction of view, need not be drawn. */
    static boolean hides(NpcEntity villager, double cameraX, double cameraY, double cameraZ) {
        if (!enabled || IrisShadowPass.active()) return false;
        ClientLevel world = Minecraft.getInstance().level;
        if (world == null || villager.level() != world) return false;
        if (frame != VillagerFrameStats.frame() || level != world) newFrame(world, cameraX, cameraY, cameraZ);
        // A second camera in the same frame (another mod's mirror or map): not the one asked for here.
        if (cameraX != eyeX || cameraY != eyeY || cameraZ != eyeZ || eyeInBlock) return false;
        if (mustShow(villager)) return false;

        Sight sight = SIGHTS.get(villager.getId());
        if (sight == null) SIGHTS.put(villager.getId(), sight = new Sight());
        if (now >= sight.askAgain || sight.cameraLeft(MOVED)) {
            // Whoever got no turn in an earlier frame has half of the steps for himself: nobody at the end of the line is left waiting.
            if (SightLine.steps < (sight.waits || !waitedLast ? mostSteps : mostSteps / 2)) ask(villager, sight);
            else {
                sight.waits = waiting = true;
                if (now - sight.askedAt > STALE || sight.cameraLeft(STALE_NEAR)) return false;
            }
        }
        if (sight.hidden) hiding++;
        return sight.hidden;
    }

    /** {@code /villagerfps unseen pose on|off}: hidden villagers go on with their moves. */
    static volatile boolean keepUp = true;
    /** Ticks a hidden villager is posed at every tick after something changed: the longest ease from one move to the next, and a bit. */
    private static final int BUSY = 15;
    /** ... and else once in so many ticks. */
    private static final int IDLE = 4;
    private static int posed, lastPosed;

    /**
     * Whether {@code villager}, hidden now, is to be posed all the same, without being drawn. Never posed, he would begin a move
     * that started behind the wall (sitting down, a meal, walking) only when he comes into view, and be seen easing into it.
     */
    static boolean keepsUp(NpcEntity villager) {
        if (!keepUp) return false;
        Sight sight = SIGHTS.get(villager.getId());
        int tick = villager.tickCount;
        if (sight == null || sight.posedTick == tick) return false;
        boolean walks = villager.walkAnimation.speed() > 0.1f;
        if (villager.changesSeen != sight.changes || walks != sight.walked) sight.busyUntil = tick + BUSY;
        sight.changes = villager.changesSeen;
        sight.walked = walks;
        if (tick >= sight.busyUntil && Math.floorMod(tick + villager.getId(), IDLE) != 0) return false;
        sight.posedTick = tick;
        posed++;
        return true;
    }

    private static boolean mustShow(NpcEntity villager) {
        double dx = villager.getX() - eyeX, dy = villager.getY() - eyeY, dz = villager.getZ() - eyeZ;
        return dx * dx + dy * dy + dz * dz < NEAR * NEAR
                || VillageAlertOutline.isActive(villager)
                || Minecraft.getInstance().shouldEntityAppearGlowing(villager)
                || villager.getLeashHolder() != null           // isLeashed() is only right once this was asked
                // The Builder: his box reaches to the cell his block or tool goes to, which says nothing about him.
                || villager.getBuildCell() != null || villager.landedBuildCell() != null
                // Getting into or out of bed he is drawn up to 2.6 blocks from his body (BedCarry).
                || climbsBed(villager.getAnimation())
                // Sitting down on a chair or getting up from it: drawn up to a block away from where he is.
                || villager.isChairSeated() && villager.chairArrival().slides(villager.tickCount)
                || villager.chairRise().slides(villager.tickCount)
                || VillagerLabels.statusShown()
                || villager.isCustomNameVisible();
    }

    private static boolean climbsBed(VillagerAnimationState state) {
        return state.isBedOn() || state.isBedUp() || state == VillagerAnimationState.BED_IN || state == VillagerAnimationState.BED_BOUNCE;
    }

    private static void newFrame(ClientLevel world, double cameraX, double cameraY, double cameraZ) {
        frame = VillagerFrameStats.frame();
        cubesFrame++;
        lastHiding = hiding;
        lastPosed = posed;
        posed = 0;
        lastSteps = SightLine.steps;
        hiding = SightLine.steps = 0;
        waitedLast = waiting;
        waiting = false;
        long before = now;
        now = Util.getMillis();
        patience = lastSteps >= mostSteps ? Math.min(3, patience * 1.2) : Math.max(1, patience * 0.99);
        mostSteps = (int) Math.max(FEWEST_STEPS, Math.min(MOST_STEPS, (now - before) * STEPS_PER_MS));
        double jumpX = cameraX - eyeX, jumpY = cameraY - eyeY, jumpZ = cameraZ - eyeZ;
        if (level != world) {
            SIGHTS.clear();
            level = world;
            trailAt = 0;
        } else if (jumpX * jumpX + jumpY * jumpY + jumpZ * jumpZ > JUMPED * JUMPED
                || SIGHTS.size() > 2 * world.getEntityCount() + 64) {
            SIGHTS.clear();                                      // seen from elsewhere, or ids of villagers long gone
        }
        eyeX = cameraX;
        eyeY = cameraY;
        eyeZ = cameraZ;
        // The camera's pace over the last tenth of a second or so.
        long since = now - trailAt;
        if (since >= 100) {
            double dx = (eyeX - trailX) * 1000 / since, dy = (eyeY - trailY) * 1000 / since,
                    dz = (eyeZ - trailZ) * 1000 / since;
            double pace = Math.sqrt(dx * dx + dy * dy + dz * dz);
            moving = trailAt != 0 && since < 1000 && pace > 0.5 && pace < 60;   // faster: a teleport
            double far = moving ? Math.min(AHEAD, AHEAD_MOST / pace) : 0;
            aheadX = dx * far;
            aheadY = dy * far;
            aheadZ = dz * far;
            trailX = eyeX;
            trailY = eyeY;
            trailZ = eyeZ;
            trailAt = now;
        }
        // Looking out of a solid block (spectator): Minecraft shows everything from in there.
        eyeInBlock = SOLID.at(SightLine.floor(eyeX), SightLine.floor(eyeY), SightLine.floor(eyeZ));
    }

    private static void ask(NpcEntity villager, Sight sight) {
        sight.askedAt = now;
        sight.waits = false;
        sight.fromX = eyeX;
        sight.fromY = eyeY;
        sight.fromZ = eyeZ;
        sight.round++;
        double far = Math.sqrt(villager.distanceToSqr(eyeX, eyeY, eyeZ));
        if (seen(villager, sight)) {
            sight.hidden = false;
            sight.seenAt = now;
            sight.askAgain = now + SEEN_AGAIN + (villager.getId() & 31);    // not all in one frame
        } else if (now - sight.seenAt < LINGER) {
            sight.hidden = false;
            sight.askAgain = now + 50;
        } else {
            sight.hidden = true;
            sight.askAgain = now + (long) Math.min(60, (far < 32 ? 6 : far < 64 ? 12 : 24) * patience) + (villager.getId() & 3);
        }
    }

    /** Whether one of the lines from around his body reaches the camera, or the spot it is heading for. */
    private static boolean seen(NpcEntity villager, Sight sight) {
        if (villager.isSleeping()) {
            // Minecraft makes a sleeper's box a fifth of a block; the body lies from the pillow to the bed's foot.
            Direction head = villager.getBedOrientation();
            if (head == null) return true;
            double x = villager.getX(), y = villager.getY(), z = villager.getZ();
            return shield(sight, 0, x, y - 0.3, z, 1, 1.2, 1)
                    || shield(sight, 1, x - head.getStepX(), y - 0.3, z - head.getStepZ(), 1, 1.2, 1);
        }
        AABB box = villager.getBoundingBoxForCulling();
        double sizeX = box.getXsize(), sizeY = box.getYsize(), sizeZ = box.getZsize();
        if (box.hasNaN() || Math.max(Math.max(sizeX, sizeY), sizeZ) > BIG) return true;
        // The icon itself stays set for ever once there was one.
        if (villager.bubbleShowing() || villager.tickCount - villager.bubbleChangedAtTick() < 6) sizeY += BUBBLE;
        return shield(sight, 0, (box.minX + box.maxX) / 2, box.minY, (box.minZ + box.maxZ) / 2, sizeX, sizeY, sizeZ);
    }

    /**
     * Lines from a flat shield through the middle of a box, turned to the camera and as big as the box looks from
     * there, with {@link #MARGIN} around it. The last free line is tried first.
     */
    private static boolean shield(Sight sight, int part, double x, double bottom, double z,
                                  double sizeX, double sizeY, double sizeZ) {
        double y = bottom + sizeY / 2, tx = x - eyeX, ty = y - eyeY, tz = z - eyeZ;
        double flat = Math.sqrt(tx * tx + tz * tz), length = Math.sqrt(flat * flat + ty * ty);
        double onX = flat < 1e-4 ? 0 : tx / flat, onZ = flat < 1e-4 ? 1 : tz / flat;    // the way on over the ground
        double level = flat < 1e-4 ? 0 : flat / length, steep = flat < 1e-4 ? Math.signum(ty) : ty / length;
        double halfWide = (Math.abs(onZ) * sizeX + Math.abs(onX) * sizeZ) / 2 + MARGIN;
        double halfHigh = (sizeY * level + Math.abs(steep) * (Math.abs(onX) * sizeX + Math.abs(onZ) * sizeZ)) / 2 + MARGIN;
        SHIELD.set(x, y, z, onZ * halfWide, -onX * halfWide, -steep * onX * halfHigh, level * halfHigh, -steep * onZ * halfHigh);

        if (sight.part == part && line(sight.across, sight.up)) return true;
        int columns = (int) Math.ceil(2 * halfWide / APART) + 1, rows = (int) Math.ceil(2 * halfHigh / APART) + 1;
        // The lines inside move a little each time, so that a narrow gap is found sooner or later. The border stays.
        double shift = ((sight.round * 0.618) % 1.0 - 0.5) * 0.9;
        for (int r = 0; r < rows; r++) {
            double up = r == 0 || r == rows - 1 ? 2.0 * r / (rows - 1) - 1 : 2.0 * (r + shift) / (rows - 1) - 1;
            for (int c = 0; c < columns; c++) {
                double across = c == 0 || c == columns - 1 ? 2.0 * c / (columns - 1) - 1
                        : 2.0 * (c + shift) / (columns - 1) - 1;
                if (!line(across, up)) continue;
                sight.part = part;
                sight.across = across;
                sight.up = up;
                return true;
            }
        }
        return false;
    }

    /** The shield {@link #line} works on: its middle, and the way from there to its right and upper edge. */
    private static final class Shield {
        double x, y, z, rightX, rightZ, upX, upY, upZ;

        void set(double x, double y, double z, double rightX, double rightZ, double upX, double upY, double upZ) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.rightX = rightX;
            this.rightZ = rightZ;
            this.upX = upX;
            this.upY = upY;
            this.upZ = upZ;
        }
    }

    private static final Shield SHIELD = new Shield();

    private static boolean line(double across, double up) {
        double x = SHIELD.x + SHIELD.rightX * across + SHIELD.upX * up, y = SHIELD.y + SHIELD.upY * up,
                z = SHIELD.z + SHIELD.rightZ * across + SHIELD.upZ * up;
        return SightLine.free(x, y, z, eyeX, eyeY, eyeZ, SOLID)
                || moving && SightLine.free(x, y, z, eyeX + aheadX, eyeY + aheadY, eyeZ + aheadZ, SOLID);
    }

    /** For {@code /villagerfps}. */
    static String report() {
        return enabled
                ? "Villagers wholly behind blocks: not drawn, " + lastHiding + " last frame (" + lastSteps
                        + " blocks looked at; /villagerfps unseen off to draw them); their moves "
                        + (keepUp ? "go on, " + lastPosed + " posed" : "wait until they are seen (/villagerfps unseen pose on)")
                : "Villagers wholly behind blocks: drawn (/villagerfps unseen on to leave them out)";
    }

    /** The same on one line, for the {@code [ClientCost]} log. */
    static String compact() {
        return enabled ? "behind blocks, not drawn " + lastHiding + " (" + lastSteps + " blocks looked at, " + lastPosed + " posed)"
                : "behind blocks: drawn";
    }
}
