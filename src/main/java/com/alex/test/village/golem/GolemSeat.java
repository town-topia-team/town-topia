package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * The seat on the golem's right shoulder: who is on the way to it, who sits on it, and where that is. The Archer says every tick
 * that he still wants it ({@link #hold}); nobody else keeps him up there, so a reloaded world, another errand or a night's sleep
 * brings him down by itself.
 */
public final class GolemSeat {

    /** Where he sits, blocks: to the golem's right, up, ahead of its middle. His feet are lower than his seat, this is where the game has them. */
    public static final double RIGHT = 12.5 / 16.0, UP = 2.0, AHEAD = 0;
    /** What he can turn to up there, degrees from where the golem looks, to its left and to its right: its head is beside him. */
    private static final float LEFT_MOST = 65, RIGHT_MOST = 140;
    /** From how near he is let up, and how long a request or a seat lasts without a word from him. */
    public static final double CLIMBS_FROM = 2.6;
    private static final int LASTS = 5;
    private static final double SWORD_NEAR = 3.5;

    private record Claim(NpcEntity who, long at) {}
    private static final Map<IronGolem, Claim> COMING = new WeakHashMap<>(), SITTING = new WeakHashMap<>();

    private GolemSeat() {}

    /** The server stopped. */
    static void forgetAll() {
        COMING.clear();
        SITTING.clear();
    }

    /** The nearest golem of the village with a free seat that can take somebody up now. */
    @Nullable
    public static IronGolem free(ServerLevel level, VillageManager village, NpcEntity npc, double far) {
        IronGolem best = null;
        for (IronGolem golem : level.getEntitiesOfClass(IronGolem.class, npc.getBoundingBox().inflate(far, 6, far), VillageGolem::isIronGolem)) {
            if (VillageGolem.of(golem).village() != village || !mayTake(golem) || isBusy(golem) || comer(golem) != null && comer(golem) != npc) continue;
            if (best == null || golem.distanceToSqr(npc) < best.distanceToSqr(npc)) best = golem;
        }
        return best;
    }

    /** Out in the open, on its feet, with room above its shoulder, and not on its way to be mended. */
    private static boolean mayCarry(IronGolem golem) {
        VillageGolem own = VillageGolem.of(golem);
        return golem.isAlive() && own.has(GolemUpgrade.SEAT) && !golem.isPassenger() && !golem.isLeashed() && !golem.isInWater() && own.mendPlace() == null
                && own.indoors() == null && !VillageGolem.isInDoorway(golem) && golem.level().noBlockCollision(golem, roomAt(golem));
    }

    private static boolean mayTake(IronGolem golem) {
        return mayCarry(golem) && !golem.isVehicle();
    }

    private static AABB roomAt(IronGolem golem) {
        Vec3 at = place(golem);
        return new AABB(at.x - 0.3, at.y + 0.8, at.z - 0.3, at.x + 0.3, at.y + 1.9, at.z + 0.3);
    }

    /** Somebody with a sword is at it: it does not kneel down now. */
    private static boolean isBusy(IronGolem golem) {
        VillageGolem own = VillageGolem.of(golem);
        return own.move() != null && own.move() != GolemMove.BOOST || !golem.level().getEntitiesOfClass(LivingEntity.class, golem.getBoundingBox().inflate(SWORD_NEAR, 1, SWORD_NEAR),
                one -> one instanceof Enemy && one.isAlive()).isEmpty();
    }

    /** He is on his way to it; every tick. Whether he still may. */
    public static boolean come(IronGolem golem, NpcEntity npc) {
        NpcEntity other = comer(golem);
        if (!mayTake(golem) || isBusy(golem) || other != null && other != npc) return false;
        COMING.put(golem, new Claim(npc, golem.level().getGameTime()));
        return true;
    }

    /** Who is on his way up to it now, or null. */
    @Nullable
    static NpcEntity comer(IronGolem golem) {
        return alive(COMING.get(golem), golem);
    }

    @Nullable
    private static NpcEntity alive(@Nullable Claim claim, IronGolem golem) {
        long age = claim == null ? 0 : golem.level().getGameTime() - claim.at;
        return claim == null || age > LASTS || age < 0 || !claim.who.isAlive() ? null : claim.who;
    }

    /** It kneels with its hand low: up he goes. */
    public static boolean climb(IronGolem golem, NpcEntity npc) {
        VillageGolem own = VillageGolem.of(golem);
        if (own.move() != GolemMove.BOOST || own.moveAge() < GolemMove.BOOST_UP || !mayTake(golem)) return false;
        COMING.remove(golem);
        npc.getNavigation().stop();
        SITTING.put(golem, new Claim(npc, golem.level().getGameTime()));
        if (!npc.startRiding(golem, true)) return false;
        npc.playSound(SoundEvents.WOOD_STEP, 0.8F, 1.1F);
        return true;
    }

    /** The golem he sits on, or null. */
    @Nullable
    public static IronGolem under(NpcEntity npc) {
        return npc.getVehicle() instanceof IronGolem golem ? golem : null;
    }

    /** He stays up there; every tick. False when it cannot carry him any longer. */
    public static boolean hold(IronGolem golem, NpcEntity npc) {
        SITTING.put(golem, new Claim(npc, golem.level().getGameTime()));
        return mayCarry(golem);
    }

    /** Down beside it, where there is room. */
    public static void down(NpcEntity npc) {
        IronGolem golem = under(npc);
        if (golem == null) return;
        SITTING.remove(golem);
        npc.stopRiding();
        for (int turn : new int[]{90, 45, 135, 0, 180, -90, -45, -135}) {
            Vec3 out = Vec3.directionFromRotation(0, golem.yBodyRot + turn).scale(1.35);
            for (double up : new double[]{0, 1, -1}) {
                Vec3 at = golem.position().add(out.x, up, out.z);
                AABB box = npc.getDimensions(net.minecraft.world.entity.Pose.STANDING).makeBoundingBox(at);
                if (!npc.level().noCollision(npc, box) || npc.level().noCollision(npc, box.move(0, -0.6, 0))) continue;
                npc.teleportTo(at.x, at.y, at.z);
                npc.level().playSound(null, at.x, at.y, at.z, SoundEvents.WOOD_STEP, SoundSource.NEUTRAL, 0.7F, 0.9F);
                return;
            }
        }
    }

    /** Whoever sits there without wanting it any more (read back from a save, called away) comes down. Every tick of a golem with somebody on it. */
    static void tick(IronGolem golem) {
        if (golem.getFirstPassenger() instanceof NpcEntity npc && alive(SITTING.get(golem), golem) != npc) down(npc);
    }

    /** Where he is while he sits there. */
    public static Vec3 place(Entity golem) {
        float turn = (golem instanceof LivingEntity one ? one.yBodyRot : golem.getYRot()) * Mth.DEG_TO_RAD;
        double scale = golem instanceof LivingEntity one ? one.getScale() : 1;
        // Its right hand side: a quarter turn on from where it looks.
        double x = -Mth.cos(turn) * RIGHT - Mth.sin(turn) * AHEAD, z = -Mth.sin(turn) * RIGHT + Mth.cos(turn) * AHEAD;
        return golem.position().add(x * scale, UP * scale, z * scale);
    }

    /** Whether he can turn to it from up there. */
    public static boolean isInHisArc(IronGolem golem, LivingEntity foe) {
        float want = (float) (Mth.atan2(foe.getZ() - golem.getZ(), foe.getX() - golem.getX()) * Mth.RAD_TO_DEG) - 90, turn = Mth.wrapDegrees(want - golem.yBodyRot);
        return turn > -LEFT_MOST && turn < RIGHT_MOST;
    }
}
