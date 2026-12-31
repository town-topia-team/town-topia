package com.alex.test.client;

import com.alex.test.ClientConfig;
import com.alex.test.animation.Glance;
import com.alex.test.animation.GlancePace;
import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.brain.LibraryMoves;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;

import javax.annotation.Nullable;

/**
 * Client only: somebody with nothing in particular to do may look up at you as you pass: one in a few, for about a second, and
 * one at a time ({@link GlancePace}); the others go on as if you were nobody special. Only the head turns ({@link TalkGaze}), not all
 * the way, and it does not follow you round. One who reads quietly looks up from the book. And those at a table look up
 * when another sits down with them ({@link #sitsDown}).
 */
public final class PlayerGlance {

    /** At the player: no further round from its front than so many degrees, and it lets them go past so many. At others it is not so shy. */
    private static final float FRONT = 50f, KEEPS = 60f, FRONT_OTHERS = 80f, KEEPS_OTHERS = 95f;
    /** How much of the way to the player the head turns. */
    static final float SHARE = 0.7f;
    /** How long the head goes there, in ticks: it needs about ten to get there. From a book it is further. */
    private static final int LOOK_MIN = 16, LOOK_MAX = 26, READER_MIN = 22, READER_MAX = 34;
    /** At somebody sitting down with them: from how far, and for how long. */
    private static final double TABLE = 3.2;

    private static final GlancePace.Quiet QUIET = new GlancePace.Quiet();

    private PlayerGlance() {}

    /** It has just greeted somebody: no look up at them right after. */
    static void rests(NpcEntity npc) {
        npc.glance().at = null;
        npc.glance().pace.rests(npc.level().getGameTime());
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
        long now = npc.level().getGameTime();
        // Asked every tick, whatever it does: who they meet is settled as they come near.
        boolean wants = look.pace.wants(npc.distanceToSqr(player), now, npc.getRandom()::nextInt);
        VillagerAnimationState does = npc.getAnimation();
        boolean reads = LibraryMoves.isCalm(does);
        boolean free = (reads || does == VillagerAnimationState.IDLE || does == VillagerAnimationState.WALK || does == VillagerAnimationState.CHAIR_SIT)
                && !npc.isSleeping() && !npc.isCombatReady() && !npc.isRunning() && npc.shortMove() == null && npc.seatWorkShown() == null;
        if (look.at != null) {
            if (!free || tick >= look.until || look.at.isRemoved() || Math.abs(off(npc, look.at)) > (look.at == player ? KEEPS : KEEPS_OTHERS)) look.at = null;
        } else if (free && wants && QUIET.may(now) && !player.isSpectator() && !player.isInvisible() && ClientConfig.villagersNotice()
                && Math.abs(off(npc, player)) < FRONT && npc.hasLineOfSight(player)) {
            int lasts = reads ? Mth.nextInt(npc.getRandom(), READER_MIN, READER_MAX) : Mth.nextInt(npc.getRandom(), LOOK_MIN, LOOK_MAX);
            look.at = player;
            look.until = tick + lasts;
            look.pace.rests(now);
            QUIET.looks(now, lasts, npc.getRandom()::nextInt);
        }
        return look.at;
    }

    /** Somebody sat down on a chair: those who sit near look up at them. */
    public static void sitsDown(NpcEntity who) {
        for (NpcEntity other : who.level().getEntitiesOfClass(NpcEntity.class, who.getBoundingBox().inflate(TABLE, 1, TABLE))) {
            if (other == who || !other.isChairSeated() || other.glance().at != null || Math.abs(off(other, who)) > FRONT_OTHERS) continue;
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
