package com.alex.test.client;

import com.alex.test.animation.BuilderMove;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import com.geckolib.cache.model.GeoBone;
import com.geckolib.renderer.base.BoneSnapshots;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.Function;

/**
 * What the Builder throws far (12-22, WalkFeel.buildFar): a block to a cell his hands get nowhere near, or his tool at a
 * block to break, which then flies back to him. The clip only covers the first 0.4 s of a flight; from the moment it leaves
 * his hands the thing follows an arc of its own here, as long as the server waits with the real block
 * ({@link BuilderMove#flightExtra}). His head follows it, and his right arm goes up for the tool. Render thread only.
 *
 * <p>Times are game ticks from the clip's first frame; places are blocks in his own frame (his right x, up y, his front -z).
 */
final class BuilderThrow {
    /** When the clips let go, and when their block is in its cell (tools/builder, Heave and Toss), in clip ticks. */
    private static final float RELEASE = 9.5f, LAND = 18f;
    /** The tool stays in the block this long; if the block never breaks he has it back after WAITS all the same. */
    private static final float STICKS = 1.5f, WAITS = 16f;
    /** Where the raised right fist catches it, and how far up the arm goes for that (radians). */
    private static final Vector3f CATCH = new Vector3f(6f / 16, 20.5f / 16, -8.5f / 16);
    private static final float ARM_UP = 1.4f;
    /** The tool stops this far short of the middle of the block it hits. */
    private static final float SHORT = 0.6f;

    private static final class State {
        /** Where it left his hands. */
        final Vector3f from = new Vector3f(0f, 26f / 16, -10f / 16);
        float last = Float.MAX_VALUE;
        /** When the block broke and the tool started back; -1 while it has not. */
        float back = -1;
        @Nullable BlockState stood;
    }

    private static final Map<NpcEntity, State> STATES = new WeakHashMap<>();

    /** One throw at one moment. {@code tool}: it is his tool, not a block. */
    record Now(boolean tool, BlockPos cell, float time, float release, float hit, float back, float caught) {
        boolean inHands() { return time < release; }
        /** The way out, 0 to 1. */
        float out() { return Mth.clamp((time - release) / (hit - release), 0f, 1f); }
        /** The way back, 0 to 1. */
        float home() { return back < 0 ? 0f : Mth.clamp((time - back) / (caught - back), 0f, 1f); }
    }

    private BuilderThrow() {}

    /** The throw he is at, or null: no throw, or a block near enough for the clip's own flight. */
    @Nullable
    static Now of(NpcEntity builder, float partialTick) {
        BlockPos cell = builder.getBuildCell();
        if (cell == null || builder.isProfessionAnimationPreview()) return null;
        BuilderMove move = BuilderMove.of(builder.getAnimation());
        if (move == null || !move.isThrow()) return null;
        boolean tool = builder.getBuildLoad() == null;
        if (tool && builder.getMainHandItem().isEmpty()) return null;
        BlockPos feet = NavGraph.feetCell(builder);
        int extra = BuilderMove.flightExtra(cell.getX() - feet.getX(), cell.getY() - feet.getY(), cell.getZ() - feet.getZ());
        if (!tool && extra == 0) return null;
        float speed = (float) Math.max(0.1, builder.workClipSpeed());
        float time = builder.builderClipTicks(partialTick) / speed, hit = LAND / speed + extra;
        State state = STATES.computeIfAbsent(builder, b -> new State());
        if (time < state.last - 5f) {               // a new throw
            state.back = -1;
            state.stood = null;
        }
        state.last = time;
        if (tool && state.back < 0) {
            BlockState there = builder.level().getBlockState(cell);
            if (state.stood == null) state.stood = there;
            // The server says when it breaks: a sad Builder works slower than his clip.
            if (time >= hit && there != state.stood || time >= hit + WAITS) state.back = Math.max(time, hit + STICKS);
        }
        float caught = state.back < 0 ? Float.MAX_VALUE : state.back + BuilderMove.backTicks(extra);
        return new Now(tool, cell, time, RELEASE / speed, hit, state.back, caught);
    }

    /** Still in his hands: where it is now, so it leaves from there. */
    static void holds(NpcEntity builder, Vector3f at) {
        State state = STATES.get(builder);
        if (state != null) state.from.set(at);
    }

    /** The tool is back in his fist, drawn as he always holds it from here on. */
    static boolean caught(NpcEntity builder) {
        Now now = of(builder, 0f);
        return now != null && now.tool() && now.time() >= now.caught();
    }

    /** Where it is on its way, into {@code out}; {@code heart} is the middle of the block in its cell. */
    static void at(NpcEntity builder, Now now, Vec3 heart, float partialTick, Vector3f out) {
        State state = STATES.get(builder);
        Vec3 his = builder.getPosition(partialTick);
        float yaw = Mth.rotLerp(partialTick, builder.yBodyRotO, builder.yBodyRot);
        Vector3f cell = new Vector3f((float) (now.cell().getX() + heart.x - his.x), (float) (now.cell().getY() + heart.y - his.y),
                (float) (now.cell().getZ() + heart.z - his.z));
        new Quaternionf().rotateY((float) Math.toRadians(yaw - 180f)).transform(cell);
        Vector3f from = state == null ? CATCH : state.from;
        if (now.tool()) {
            Vector3f short_ = new Vector3f(cell).sub(from);
            float length = short_.length();
            if (length > 1f) cell.sub(short_.mul(SHORT / length));
        }
        if (now.back() >= 0) arc(cell, CATCH, now.home(), out);
        else arc(from, cell, now.out(), out);
    }

    /** Like a real throw: upward it slows down, level it goes over a low arc that stays under most ceilings. */
    private static void arc(Vector3f a, Vector3f b, float t, Vector3f out) {
        float side = (float) Math.hypot(b.x - a.x, b.z - a.z);
        float high = 0.2f * Math.abs(b.y - a.y) + 0.06f * side + 0.25f;
        a.lerp(b, t, out);
        out.y += high * 4f * t * (1f - t);
    }

    /**
     * After his bones are posed: his head follows what he threw, and the right arm goes up to catch the tool. The pose of this
     * draw is in {@code snapshots} (26.3: the bones themselves never change); a snapshot holds what is added to the bone's own
     * rest turn, so the whole turn is blended and the added part written back. It is this draw's alone: nothing to take back.
     */
    static void pose(NpcEntity builder, Function<String, GeoBone> bones, BoneSnapshots snapshots, float partialTick) {
        if (builder.getBuildCell() == null) return;
        Now now = of(builder, partialTick);
        if (now == null || now.inHands()) return;
        float end = now.tool() ? now.caught() + 4f : now.hit() + 1.5f;
        float look = smooth((now.time() - now.release() - 2f) / 4f) * smooth((end - now.time()) / 4f);
        GeoBone head = bones.apply("head");
        if (head != null && look > 0.001f) {
            Vector3f at = new Vector3f();
            at(builder, now, new Vec3(0.5, 0.5, 0.5), partialTick, at);
            float up = (float) Math.atan2(at.y - 26f / 16, Math.max(0.3, Math.hypot(at.x, at.z)));
            // PORT-CHECK: taken that the snapshots already hold the clips' turns when the renderer asks for changes
            // (adjustModelBonesForRender); the 26.3 code so far only wrote to them there and never read them.
            var headPose = snapshots.get(head);
            headPose.setRotX(Mth.lerp(look, head.baseRotX() + headPose.getRotX(), Mth.clamp(up, -0.9f, 1.05f))
                    - head.baseRotX());
        }
        if (!now.tool() || now.back() < 0) return;
        float arm = smooth((now.time() - now.caught() + 5f) / 4.5f) * smooth((now.caught() + 6f - now.time()) / 4.5f);
        GeoBone right = bones.apply("right_arm");
        if (right == null || arm <= 0.001f) return;
        var armPose = snapshots.get(right);
        armPose.setRotX(Mth.lerp(arm, right.baseRotX() + armPose.getRotX(), ARM_UP) - right.baseRotX())
                .setRotY(Mth.lerp(arm, right.baseRotY() + armPose.getRotY(), 0f) - right.baseRotY());
        // PORT-CHECK: setRotZ is taken to exist beside setRotX and setRotY; only those two, and getRotZ, were seen in use.
        armPose.setRotZ(Mth.lerp(arm, right.baseRotZ() + armPose.getRotZ(), 0f) - right.baseRotZ());
    }

    private static float smooth(float x) {
        x = Mth.clamp(x, 0f, 1f);
        return x * x * (3f - 2f * x);
    }
}
