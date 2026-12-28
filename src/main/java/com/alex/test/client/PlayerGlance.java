package com.alex.test.client;

import com.alex.test.ClientConfig;
import com.alex.test.animation.Glance;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.LibraryMoves;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Client only: somebody with nothing in particular to do looks up at you as you pass, for a few seconds, then not again
 * for a while. Only the head turns ({@link TalkGaze}); it goes on standing, sitting or walking. One who reads quietly looks up from
 * the book, more briefly, and never two of them at once. And those at a table look up
 * when another sits down with them ({@link #sitsDown}).
 */
public final class PlayerGlance {

    /** Within so many blocks, and no further round from its front than so many degrees. */
    private static final double NEAR = 6;
    private static final float FRONT = 80f, KEEPS = 95f;
    /** How long a look lasts, how long until the next, and how many look at once at most. */
    private static final int LOOK_MIN = 40, LOOK_MAX = 80, REST = 400, AT_ONCE = 3;
    /** The same for somebody with a book. */
    private static final int READER_MIN = 36, READER_MAX = 60, READER_REST = 900;
    /** Not everybody the moment you come near: each begins somewhere in this many ticks. */
    private static final int SPREAD = 60;
    /** At somebody sitting down with them: from how far, and for how long. */
    private static final double TABLE = 3.2;

    private static int looking;
    private static long lookingTick = Long.MIN_VALUE;
    private static int lookingBefore;

    private PlayerGlance() {}

    /** It has just greeted somebody: no look up at them right after. */
    static void rests(NpcEntity npc) {
        npc.glance().at = null;
        npc.glance().next = Math.max(npc.glance().next, npc.tickCount + REST);
    }

    /** Joining a world, and when the setting changes: the server is told, for greeting a player is the server's doing. */
    static void tellServer() {
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null || !connection.hasChannel(com.alex.test.network.NoticeSettingPayload.TYPE)) return;
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(
                new com.alex.test.network.NoticeSettingPayload(ClientConfig.villagersNotice()));
    }

    /** Every tick of every villager: whom it looks at now, or null. */
    @Nullable
    static Entity target(NpcEntity npc) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return null;
        Glance look = npc.glance();
        int tick = npc.tickCount;
        if (!look.started) {
            look.started = true;
            look.next = tick + npc.getRandom().nextInt(SPREAD);
        }
        VillagerAnimationState does = npc.getAnimation();
        boolean reads = LibraryMoves.isCalm(does);
        boolean free = (reads || does == VillagerAnimationState.IDLE || does == VillagerAnimationState.WALK || does == VillagerAnimationState.CHAIR_SIT)
                && !npc.isSleeping() && !npc.isCombatReady() && !npc.isRunning() && npc.shortMove() == null && npc.seatWorkShown() == null;
        if (look.at != null) {
            if (!free || tick >= look.until || look.at.isRemoved() || Math.abs(off(npc, look.at)) > KEEPS) {
                if (look.at == player) look.next = tick + (look.overBook ? READER_REST : REST);
                look.at = null;
            }
        } else if (free && tick >= look.next && !player.isSpectator() && !player.isInvisible() && ClientConfig.villagersNotice()
                && npc.distanceToSqr(player) < NEAR * NEAR) {
            look.next = tick + 10;
            if (busy() < (reads ? 1 : AT_ONCE) && Math.abs(off(npc, player)) < FRONT && npc.hasLineOfSight(player)) {
                look.at = player;
                look.until = tick + (reads ? Mth.nextInt(npc.getRandom(), READER_MIN, READER_MAX) : Mth.nextInt(npc.getRandom(), LOOK_MIN, LOOK_MAX));
            }
        }
        if (look.at == player) count();
        return look.at;
    }

    /** How many looked at the player in the tick before, and those of this one so far if there are more. */
    private static int busy() {
        roll();
        return Math.max(looking, lookingBefore);
    }

    private static void count() {
        roll();
        looking++;
    }

    private static void roll() {
        long now = Minecraft.getInstance().level == null ? 0 : Minecraft.getInstance().level.getGameTime();
        if (now == lookingTick) return;
        lookingBefore = now == lookingTick + 1 ? looking : 0;
        looking = 0;
        lookingTick = now;
    }

    /** Somebody sat down on a chair: those who sit near look up at them. */
    public static void sitsDown(NpcEntity who) {
        for (NpcEntity other : who.level().getEntitiesOfClass(NpcEntity.class, who.getBoundingBox().inflate(TABLE, 1, TABLE))) {
            if (other == who || !other.isChairSeated() || other.glance().at != null || Math.abs(off(other, who)) > FRONT) continue;
            other.glance().at = who;
            other.glance().until = other.tickCount + 26 + other.getRandom().nextInt(20);
            if (!other.isSad() && other.getRandom().nextInt(3) == 0) other.playShortHere(com.alex.test.animation.ShortMove.NOD);
        }
    }

    /** How far round from its front {@code at} is, in degrees to its right. */
    public static float off(NpcEntity npc, Entity at) {
        float to = (float) Math.toDegrees(Math.atan2(at.getZ() - npc.getZ(), at.getX() - npc.getX())) - 90f;
        return Mth.wrapDegrees(to - (npc.isChairSeated() ? npc.yBodyRotO : npc.yBodyRot));
    }

    /** How far up it has to look to see {@code at}'s eyes. */
    static float up(NpcEntity npc, Entity at) {
        return up(npc, at, npc.getEyeY());
    }

    /** The same from a height of its own body: the shoulder's, for an arm. */
    static float up(NpcEntity npc, Entity at, double from) {
        double dx = at.getX() - npc.getX(), dz = at.getZ() - npc.getZ();
        return (float) Math.toDegrees(Math.atan2(at.getEyeY() - from, Math.max(0.5, Math.sqrt(dx * dx + dz * dz))));
    }
}
