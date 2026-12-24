package com.alex.test.village.villagers.butcher.behavior;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.NavGraph;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.building.ButcheryBuilding;
import com.alex.test.village.villagers.butcher.lead.LeadWalk;
import com.alex.test.village.villagers.butcher.lead.LedAnimals;
import com.alex.test.village.villagers.rancher.RanchStepUp;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.animal.pig.Pig;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.GrindstoneBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;

/**
 * The butcher's moves (tools/butcher/CONTRACT.md): which clip fits what it is doing, how it and the animal stand for it,
 * and the sounds of the clips. {@link ButcherActivity} decides what is done and when; nothing here takes, gives or kills.
 */
public final class ButcherMoves {

    private ButcherMoves() {}

    // =========================================================================
    // Which clip
    // =========================================================================

    /** One blow at this animal; {@code clean}: a level 50 butcher's single stroke. */
    public static VillagerAnimationState blow(Animal animal, boolean clean) {
        if (animal instanceof Chicken) return clean ? VillagerAnimationState.BUTCHER_CLEAN_CHICKEN : VillagerAnimationState.BUTCHER_BLOW_CHICKEN;
        if (animal instanceof Pig) return clean ? VillagerAnimationState.BUTCHER_CLEAN_PIG : VillagerAnimationState.BUTCHER_BLOW_PIG;
        if (animal instanceof Sheep) return clean ? VillagerAnimationState.BUTCHER_CLEAN_SHEEP : VillagerAnimationState.BUTCHER_BLOW_SHEEP;
        return clean ? VillagerAnimationState.BUTCHER_CLEAN_COW : VillagerAnimationState.BUTCHER_BLOW_TALL;
    }

    /** Cutting this meat up on the chopping block; null when it is not meat. */
    @Nullable
    public static VillagerAnimationState cut(ItemStack meat) {
        if (meat.is(Items.CHICKEN) || meat.is(Items.COOKED_CHICKEN)) return VillagerAnimationState.BUTCHER_CUT_CHICKEN;
        return meat.is(Items.BEEF) || meat.is(Items.COOKED_BEEF) || meat.is(Items.PORKCHOP) || meat.is(Items.COOKED_PORKCHOP)
                || meat.is(Items.MUTTON) || meat.is(Items.COOKED_MUTTON) ? VillagerAnimationState.BUTCHER_CUT_BIG : null;
    }

    // =========================================================================
    // Sounds
    // =========================================================================

    /** Ticks into the grindstone clip with the blade on the stone: each a scrape and a few sparks. */
    private static final int[] SCRAPES = {13, 21, 28, 39, 47, 55};

    /** The sounds (and sparks) of a clip's tick {@code tick}, counted from its start, blend in included. */
    public static void effects(ServerLevel level, BlockPos block, NpcEntity butcher, VillagerAnimationState clip, int tick) {
        switch (clip) {
            case BUTCHER_GRIND -> {
                for (int scrape : SCRAPES) if (tick == scrape) ButcherActivity.grindstoneEffects(level, block);
                if (tick == at(3.17f)) {   // it blows the dust off the blade
                    Vec3 blade = butcher.position().add(Vec3.directionFromRotation(0f, butcher.yBodyRot).scale(0.85)).add(0.0, 1.25, 0.0);
                    level.sendParticles(ParticleTypes.WHITE_SMOKE, blade.x, blade.y, blade.z, 3, 0.08, 0.03, 0.08, 0.01);
                }
            }
            case BUTCHER_STEEL -> {   // the cleaver along the steel: two short strokes and a long one
                if (tick == at(0.14f) || tick == at(0.49f)) play(level, butcher, SoundEvents.AXE_SCRAPE.value(), 0.3f, 1.6f);
                else if (tick == at(0.875f)) play(level, butcher, SoundEvents.AXE_SCRAPE.value(), 0.4f, 1.4f);
            }
            case BUTCHER_CUT_BIG -> {
                if (tick == at(0.52f)) play(level, butcher, SoundEvents.SLIME_BLOCK_FALL, 0.6f, 0.8f);
                else if (tick == at(1.42f)) chop(level, butcher, 0.6f);
                else if (tick == at(1.92f)) chop(level, butcher, 0.6f);
                else if (tick == at(2.62f)) chop(level, butcher, 0.9f);
                else if (tick == at(3.02f)) play(level, butcher, SoundEvents.HONEY_BLOCK_SLIDE, 0.25f, 1.1f);
                else if (tick == at(3.86f)) onBelt(level, butcher);
            }
            case BUTCHER_CUT_CHICKEN -> {
                if (tick == at(0.42f)) play(level, butcher, SoundEvents.SLIME_BLOCK_FALL, 0.4f, 1.1f);
                else if (tick == at(1.02f)) chop(level, butcher, 0.8f);
                else if (tick == at(1.5f) || tick == at(1.74f)) chop(level, butcher, 0.5f);
                else if (tick == at(1.96f)) play(level, butcher, SoundEvents.HONEY_BLOCK_SLIDE, 0.2f, 1.3f);
                else if (tick == at(2.72f)) onBelt(level, butcher);
            }
            case BUTCHER_FINISH -> {   // the cleaver into the block, hands wiped twice on the apron, the cleaver worked loose
                if (tick == at(0.475f)) chop(level, butcher, 0.8f);
                else if (tick == at(0.95f) || tick == at(1.42f)) play(level, butcher, SoundEvents.WOOL_HIT, 0.4f, 0.9f);
                else if (tick == at(2.775f)) play(level, butcher, SoundEvents.WOOD_HIT, 0.5f, 1.3f);
                else if (tick == at(3.25f)) onBelt(level, butcher);
            }
            case BUTCHER_LEAD_PULL -> {   // a loop: its feet slip and stamp, by the ground they stand on
                int into = tick <= 8 ? tick : (tick - 9) % 32 + 9;
                if (into == at(0.88f)) step(level, butcher, 0.55f);
                else if (into == at(1.37f)) step(level, butcher, 0.35f);
            }
            case BUTCHER_CHECK_EDGE -> {
                if (tick == at(0.75f)) play(level, butcher, SoundEvents.VILLAGER_NO, 0.35f, 1.25f);   // sharp enough: ouch
            }
            default -> {}
        }
    }

    /** The cleaver through the meat into the block. */
    private static void chop(ServerLevel level, NpcEntity butcher, float volume) {
        play(level, butcher, SoundEvents.WOOD_PLACE, volume, 0.85f);
    }

    /** The cleaver back on his belt. */
    private static void onBelt(ServerLevel level, NpcEntity butcher) {
        play(level, butcher, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.35f, 1.1f);
    }

    private static void step(ServerLevel level, NpcEntity butcher, float volume) {
        BlockPos under = butcher.getOnPos();
        net.minecraft.world.level.block.SoundType ground = level.getBlockState(under).getSoundType(level, under, butcher);
        play(level, butcher, ground.getStepSound(), volume, ground.getPitch() * 0.85f);
    }

    /** The tick of a moment in a clip (its own seconds): the clip starts once the pose has eased in, 8 ticks. */
    private static int at(float seconds) {
        return Math.round(seconds * 20f) + 8;
    }

    private static void play(ServerLevel level, NpcEntity butcher, SoundEvent sound, float volume, float pitch) {
        level.playSound(null, butcher.blockPosition(), sound, SoundSource.NEUTRAL, volume,
                pitch * (0.95f + butcher.getRandom().nextFloat() * 0.1f));
    }

    // =========================================================================
    // Standing right
    // =========================================================================

    /** Degrees a tick the butcher turns to its work. */
    private static final float TURN = 25f;
    /** Turned to it already, it only turns after it once it is this far off. */
    private static final float TURN_AFTER = 5f;

    /** Turns body and head toward a point, at most {@link #TURN} degrees a tick; true once it faces it. */
    public static boolean face(NpcEntity npc, double x, double z) {
        double dx = x - npc.getX(), dz = z - npc.getZ();
        if (dx * dx + dz * dz < 0.04) return true;   // on top of it: any way round will do
        return faceYaw(npc, yaw(dx, dz));
    }

    /** From the body, not the yaw: standing still the body is what is drawn, and it may have followed the head. */
    static boolean faceYaw(NpcEntity npc, float wanted) {
        float yaw = Mth.approachDegrees(npc.yBodyRot, wanted, TURN);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        return Math.abs(Mth.wrapDegrees(yaw - wanted)) <= TURN_AFTER;
    }

    private static float yaw(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(-dx, dz));
    }

    /**
     * Where to stand at a grindstone: in line with its wheel, as the clip is made, if it can get there; else any tile
     * beside it, else as near as there is room. Null when there is no way to stand at it.
     */
    @Nullable
    static BlockPos standAt(Activity.Context ctx, ButcheryBuilding room, NavGraph graph, BlockPos grindstone) {
        BlockPos from = ctx.npc().blockPosition();
        BlockState state = ctx.level().getBlockState(grindstone);
        if (state.getBlock() instanceof GrindstoneBlock && state.getValue(GrindstoneBlock.FACE) != AttachFace.WALL) {
            Direction along = state.getValue(GrindstoneBlock.FACING);
            BlockPos best = null;
            for (BlockPos tile : new BlockPos[]{grindstone.relative(along), grindstone.relative(along.getOpposite())}) {
                if (!room.getNavMeshBlocks().contains(tile) || !ctx.model().canReach(graph, tile)) continue;
                if (best == null || tile.distSqr(from) < best.distSqr(from)) best = tile;
            }
            if (best != null) return best;
        }
        return room.getWalkTargetNear(grindstone, graph, from, 2);
    }

    /** A chopping block with nothing standing on it. */
    static boolean isClear(Level level, BlockPos block) {
        return ButcheryBuilding.isChoppingBlock(level.getBlockState(block))
                && level.getBlockState(block.above()).getCollisionShape(level, block.above()).isEmpty();
    }

    /** {@link #isClear}, and level with the butcher where it stands now (not on a slab or a stair): the clips are made so. */
    static boolean canWorkOn(Level level, NpcEntity npc, BlockPos block) {
        return Math.abs(npc.getY() - block.getY()) <= 0.13 && isClear(level, block);
    }

    // =========================================================================
    // The kill: the animal across in front of it
    // =========================================================================

    /**
     * Butcher and animal as the blow clips are made: it faces the animal, which stands across in front of it at
     * {@link LeadWalk#keepOff}, its head to the butcher's right (or its left, where a wall is on the right). The animal is
     * slid and turned there gently and then held, so a blow does not push it away from the next one.
     */
    static final class Stance {
        /** Trying longer than this (1.5 s), the butcher strikes from how they stand. */
        private static final int LIMIT = 30;
        private static final double SLIDE = 0.08;
        private static final float ANIMAL_TURN = 15f;

        private final Animal animal;
        private int ticks;
        private float aim;
        private float across;

        Stance(NpcEntity npc, Animal animal) {
            this.animal = animal;
            double dx = animal.getX() - npc.getX(), dz = animal.getZ() - npc.getZ();
            aim = dx * dx + dz * dz < 0.04 ? npc.yBodyRot : yaw(dx, dz);
            // The two tiles lie side by side: square on when that is about how they stand.
            float square = Math.round(aim / 90f) * 90f;
            if (Math.abs(Mth.wrapDegrees(aim - square)) <= 30f) aim = square;
            across = aim + acrossTurn(npc);
        }

        /** Its head goes 6 px into the next tile: right, else left, else (a walled-in spot) it stands along the way he looks. */
        private float acrossTurn(NpcEntity npc) {
            if (animal instanceof Chicken) return 90f;
            Vec3 spot = spot(npc);
            for (float turn : new float[]{90f, -90f}) {
                Vec3 head = spot.add(Vec3.directionFromRotation(0f, aim + turn).scale(0.85));
                BlockPos at = BlockPos.containing(head.x, animal.getY() + animal.getBbHeight() * 0.85, head.z);
                if (animal.level().getBlockState(at).getCollisionShape(animal.level(), at).isEmpty()) return turn;
            }
            return 0f;
        }

        private Vec3 spot(NpcEntity npc) {
            return npc.position().add(Vec3.directionFromRotation(0f, aim).scale(LeadWalk.keepOff(npc, animal)));
        }

        /** Every tick of the kill, before the blow of that tick; true once both stand right (or it took too long). */
        boolean tick(NpcEntity npc) {
            ticks++;
            boolean faces = faceYaw(npc, aim);
            Vec3 spot = spot(npc);
            double dx = spot.x - animal.getX(), dz = spot.z - animal.getZ();
            double off = Math.sqrt(dx * dx + dz * dz);
            double step = off < 0.02 ? 0 : Math.min(SLIDE, off) / off;
            // Its own tick moves it that far; what a blow pushed it with is gone.
            animal.setDeltaMovement(dx * step, animal.getDeltaMovement().y, dz * step);
            float turned = Mth.approachDegrees(animal.yBodyRot, across, ANIMAL_TURN);
            hold(animal, turned);
            boolean stands = off <= 0.1 && Math.abs(Mth.wrapDegrees(turned - across)) <= 5f;
            return faces && stands || ticks >= LIMIT;
        }
    }

    /** Turned this way, looking straight ahead, its own mind about walking and looking round off for the moment. */
    private static void hold(Animal animal, float yaw) {
        animal.goalSelector.disableControlFlag(Goal.Flag.LOOK);   // Minecraft turns it back on by itself
        animal.setYRot(yaw);
        animal.setYBodyRot(yaw);
        animal.setYHeadRot(yaw);
        Vec3 ahead = animal.getEyePosition().add(Vec3.directionFromRotation(0f, yaw).scale(4.0));
        animal.getLookControl().setLookAt(ahead.x, ahead.y, ahead.z, 30f, 30f);
    }

    // =========================================================================
    // The lead
    // =========================================================================

    /**
     * Putting the lead on, one move: the butcher steps up before the animal's face while it is held still, then the clip.
     * The caller puts the real rope on at {@link Step#ROPE} and walks off at {@link Step#DONE}. For a butcher's cull, and for an
     * animal a butcher or a rancher brings home.
     */
    public static final class LeadOn {
        public enum Step { BUSY, ROPE, DONE }

        private final Animal animal;
        private final RanchStepUp stand;
        private final VillagerAnimationState clip;
        /** Ticks into the clip; -1 before it. */
        private int ticks = -1;
        private boolean roped;

        public LeadOn(Animal animal) {
            this.animal = animal;
            this.stand = new RanchStepUp(animal, true);
            this.clip = animal instanceof Chicken || animal instanceof Pig || animal.getBbHeight() < 1f
                    ? VillagerAnimationState.BUTCHER_LEAD_ON_LOW : VillagerAnimationState.BUTCHER_LEAD_ON;
        }

        public Step tick(NpcEntity npc) {
            if (holdStill(animal)) stand.hold(npc);
            if (ticks < 0) {
                if (!stand.step(npc)) return Step.BUSY;
                npc.startWorkAnimation(clip, 1f);
                ticks = 0;
                return Step.BUSY;
            }
            stand.face(npc);
            // Stood still for a player meanwhile (VillagerBrain put the clip away): once more, or on, if the rope is on.
            if (npc.getAnimation() != clip) {
                if (roped) return Step.DONE;
                npc.startWorkAnimation(clip, 1f);
                ticks = 0;
                return Step.BUSY;
            }
            ticks++;
            if (!roped && ticks >= VillagerAnimationState.BUTCHER_LEAD_ON_ROPE) {
                roped = true;
                return Step.ROPE;
            }
            return ticks >= VillagerAnimationState.BUTCHER_LEAD_ON_TICKS ? Step.DONE : Step.BUSY;
        }

        /** As the rancher holds the animal it works on: not one that is hurt or runs, that one goes its way. */
        private static boolean holdStill(Animal animal) {
            if (animal.hurtTime > 0 || animal.getLastHurtByMob() != null || animal.isOnFire() || animal.isFreezing()) return false;
            if (LedAnimals.isLed(animal)) return true;   // LedAnimals holds it
            animal.goalSelector.disableControlFlag(Goal.Flag.MOVE);
            animal.getNavigation().stop();
            animal.setSpeed(0f);
            animal.xxa = 0f;
            animal.zza = 0f;
            animal.setDeltaMovement(0.0, animal.getDeltaMovement().y, 0.0);
            return true;
        }
    }

    /** Waiting this long for the animal, the butcher turns round and hauls on the rope. */
    private static final int PULL_AFTER_TICKS = 10;
    /** Nearer than this the rope hangs slack: nothing to haul on. */
    private static final double PULL_FROM = 1.9;
    /** How long each had waited when it began to haul: its stamps are heard on its clip's steps. Server thread only. */
    private static final java.util.Map<NpcEntity, Integer> HAULS_FROM = new java.util.WeakHashMap<>();

    /**
     * Every tick a butcher or a rancher has an animal on the lead: rope arm back while it walks, heels in and hauling once it has waited
     * a moment for an animal that lags or will not come in.
     *
     * @param waited ticks it has stood waiting for the animal, 0 while it walks
     */
    public static void leading(NpcEntity npc, Animal animal, int waited) {
        double dx = animal.getX() - npc.getX(), dz = animal.getZ() - npc.getZ();
        boolean hauling = npc.getAnimation() == VillagerAnimationState.BUTCHER_LEAD_PULL;
        double from = hauling ? PULL_FROM - 0.3 : PULL_FROM;
        if (waited > PULL_AFTER_TICKS && dx * dx + dz * dz >= from * from) {
            face(npc, animal.getX(), animal.getZ());
            if (!hauling) {
                npc.startWorkAnimation(VillagerAnimationState.BUTCHER_LEAD_PULL, 1f);
                HAULS_FROM.put(npc, waited);
            }
            if (npc.level() instanceof ServerLevel level) effects(level, npc.blockPosition(), npc,
                    VillagerAnimationState.BUTCHER_LEAD_PULL, waited - HAULS_FROM.getOrDefault(npc, PULL_AFTER_TICKS + 1));
        } else if (npc.getAnimation() != VillagerAnimationState.BUTCHER_LEAD_WALK) {
            npc.setAnimation(VillagerAnimationState.BUTCHER_LEAD_WALK);
        }
    }

    /** Out of any of its clips, whatever ended the work; another animation is left alone. */
    public static void stop(NpcEntity npc) {
        npc.setCookProp(ItemStack.EMPTY);
        if (npc.getAnimation().isButcherWork()) npc.setAnimation(VillagerAnimationState.IDLE);
    }
}
