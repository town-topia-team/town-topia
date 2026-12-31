package com.alex.test.village.golem;

import com.alex.test.animation.VillagerAnimationState;
import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.brain.DiaryMoments;
import com.alex.test.village.brain.MoveActivity;
import com.alex.test.village.brain.StandClaims;
import com.alex.test.village.brain.VillagerDiary;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * Lends the Golem Sculptor a hand with a statue ({@link GolemHelping}): walks up, does its own craft on it for some ten
 * seconds and goes back to its day. Food, danger and the night come first as always; broken off, it does not count.
 */
public final class GolemHelpActivity extends Activity {

    private static final int BLEND = VillagerAnimationState.WORK_BLEND_TICKS, WORKS = BLEND + 2 * GolemHelpTimes.ROUND, STEP_IN = 30;
    private static final float TURN = 14f;

    private final UUID statue;
    private final GolemHelper helper;
    private final BlockPos base, spot, before;
    @Nullable private MoveActivity move;
    private int ticks, again;
    private boolean there, done, unwanted;

    GolemHelpActivity(GolemStatue statue, BlockPos spot) {
        this.statue = statue.id();
        this.helper = statue.helper();
        this.base = statue.base();
        this.spot = spot;
        this.before = GolemHelping.facing(statue, spot);
    }

    @Override
    public String name() { return "golem_helping"; }

    @Override
    protected void start(Context ctx) {
        NpcEntity npc = ctx.npc();
        if (npc.isChairSeated()) npc.standUpFromChair();
        npc.setActivityLabel("help with golem");
        move = new MoveActivity(spot, VillagerModel.WALK_SPEED, true, true);
        ctx.brain().diary().log(VillagerDiary.ts(ctx.level()) + " GOLEM off to lend a hand with the statue at " + base.toShortString());
    }

    private boolean isWanted(ServerLevel level) {
        GolemStatue now = GolemBook.get(level.getServer()).statue(statue);
        return now != null && now.helper() == helper;
    }

    @Override
    protected Status tick(Context ctx) {
        NpcEntity npc = ctx.npc();
        ServerLevel level = ctx.level();
        StandClaims.claim(level, spot, npc.getUUID());
        GolemHelping.coming(level, statue);
        if (ticks % 20 == 0 && !isWanted(level)) {
            unwanted = true;
            return Status.DONE;
        }
        ticks++;
        if (move != null) {
            Status status = move.tickOuter(ctx);
            if (status == Status.RUNNING) return Status.RUNNING;
            move.stop(ctx);
            move = null;
            if (status == Status.FAILED) return Status.FAILED;
            ctx.model().stopMoving();
            ticks = 0;
            return Status.RUNNING;
        }
        if (!there) {
            // The last bit onto the middle of the tile: its hands only meet the statue from there.
            double dx = spot.getX() + 0.5 - npc.getX(), dz = spot.getZ() + 0.5 - npc.getZ();
            if (dx * dx + dz * dz > 0.01 && ticks < STEP_IN) {
                npc.getMoveControl().setWantedPosition(spot.getX() + 0.5, npc.getY(), spot.getZ() + 0.5, 0.45);
                return Status.RUNNING;
            }
            npc.getNavigation().stop();
            npc.startWorkAnimation(moves(helper), 1f);
            there = true;
            ticks = 0;
        } else if (npc.getAnimation() != moves(helper)) {
            // A talk with a player stopped its hands: from the start again, so that the sounds stay on the blows.
            if (++again > 5) return Status.FAILED;
            npc.startWorkAnimation(moves(helper), 1f);
            ticks = 0;
        }
        npc.holdStillForAnimation();
        float yaw = Mth.approachDegrees(npc.getYRot(), (float) Math.toDegrees(Math.atan2(-(facing().x - npc.getX()), facing().z - npc.getZ())), TURN);
        npc.setYRot(yaw);
        npc.setYBodyRot(yaw);
        npc.setYHeadRot(yaw);
        show(level);
        if (ticks < WORKS) return Status.RUNNING;
        done = GolemBook.get(level.getServer()).helped(statue, helper);
        if (done) {
            ctx.brain().diary().log(VillagerDiary.ts(level) + " GOLEM lent a hand with the statue at " + base.toShortString());
            DiaryMoments.did(npc, DiaryMoments.What.GOLEM_HELP, null);
        }
        return Status.DONE;
    }

    private Vec3 facing() {
        return before.getBottomCenter();
    }

    static VillagerAnimationState moves(GolemHelper helper) {
        return switch (helper) {
            case BLACKSMITH -> VillagerAnimationState.HELP_SMITH;
            case ENCHANTER -> VillagerAnimationState.HELP_RUNE;
            case CLERIC -> VillagerAnimationState.HELP_BLESS;
            default -> VillagerAnimationState.HELP_HUM;
        };
    }

    /** What there is to hear and see of it, on the clips' own moments. */
    private void show(ServerLevel level) {
        int at = ticks - BLEND, now = Math.floorMod(at, GolemHelpTimes.ROUND);
        if (at < 0) return;
        show(level, moves(helper), facing().add(spot.getBottomCenter()).scale(0.5).add(0, 1.4, 0), now);
    }

    /** One tick of such a clip, for whoever plays it; {@code iron}: where the hands are. */
    public static void show(ServerLevel level, VillagerAnimationState moves, Vec3 iron, int clock) {
        int now = Math.floorMod(clock, GolemHelpTimes.ROUND);
        switch (moves) {
            case HELP_SMITH -> {
                if (!GolemHelpTimes.isHit(GolemHelpTimes.SMITH_HITS, now)) return;
                sound(level, iron, SoundEvents.ANVIL_PLACE, 0.1f, 1.5f + level.random.nextFloat() * 0.25f);
                level.sendParticles(ParticleTypes.CRIT, iron.x, iron.y, iron.z, 3, 0.05, 0.05, 0.05, 0.12);
            }
            case HELP_RUNE -> {
                if (now < 54 && now % 3 == 0) level.sendParticles(ParticleTypes.ENCHANT, iron.x, iron.y, iron.z, 2, 0.15, 0.15, 0.15, 0.4);
                if (now == GolemHelpTimes.RUNE_IN) {
                    sound(level, iron, SoundEvents.ENCHANTMENT_TABLE_USE, 0.5f, 1.2f);
                    level.sendParticles(ParticleTypes.WITCH, iron.x, iron.y, iron.z, 8, 0.2, 0.2, 0.2, 0);
                }
            }
            case HELP_BLESS -> {
                if (now == GolemHelpTimes.HANDS_ON) sound(level, iron, SoundEvents.AMETHYST_BLOCK_CHIME, 0.7f, 1.0f);
                if (now >= GolemHelpTimes.HANDS_ON && now < GolemHelpTimes.RUNE_IN && now % 6 == 0) level.sendParticles(ParticleTypes.HAPPY_VILLAGER, iron.x, iron.y, iron.z, 2, 0.3, 0.3, 0.3, 0);
            }
            case HELP_STRAP -> {
                if (GolemHelpTimes.isHit(GolemHelpTimes.STRAP_PULLS, now)) sound(level, iron, SoundEvents.ARMOR_EQUIP_LEATHER.value(), 0.6f, 0.8f + level.random.nextFloat() * 0.2f);
            }
            case HELP_PEG -> {
                if (!GolemHelpTimes.isHit(GolemHelpTimes.PEG_HITS, now)) return;
                sound(level, iron, SoundEvents.WOOD_HIT, 0.7f, 0.9f + level.random.nextFloat() * 0.2f);
                level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, net.minecraft.world.level.block.Blocks.OAK_PLANKS.defaultBlockState()), iron.x, iron.y, iron.z, 3, 0.05, 0.05, 0.05, 0);
            }
            case HELP_PLANT -> {
                if (!GolemHelpTimes.isHit(GolemHelpTimes.PLANT_PATS, now)) return;
                sound(level, iron, SoundEvents.MOSS_HIT, 0.6f, 0.9f + level.random.nextFloat() * 0.2f);
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, iron.x, iron.y, iron.z, 1, 0.2, 0.1, 0.2, 0);
            }
            default -> {
                int nth = java.util.Arrays.binarySearch(GolemHelpTimes.HUM_HITS, now);
                if (nth < 0) return;
                sound(level, iron, SoundEvents.NOTE_BLOCK_IRON_XYLOPHONE.value(), 0.35f, HUM[nth % HUM.length]);
                if (nth % 3 == 0) level.sendParticles(ParticleTypes.NOTE, iron.x, iron.y + 0.6, iron.z, 1, 0.2, 0.1, 0.2, 1);
            }
        }
    }

    private static void sound(ServerLevel level, Vec3 at, SoundEvent sound, float loud, float pitch) {
        level.playSound(null, at.x, at.y, at.z, sound, SoundSource.NEUTRAL, loud, pitch);
    }

    /** A small tune, as pitches of a note block. */
    static final float[] HUM = {0.75f, 0.94f, 1.12f, 0.94f, 0.84f, 1.0f, 0.75f, 0.56f};

    @Override
    public void stop(Context ctx) {
        if (move != null) {
            move.stop(ctx);
            move = null;
        }
        GolemHelping.ended(ctx.level(), statue, done, unwanted);
        StandClaims.release(ctx.level(), spot, ctx.npc().getUUID());
        if (there) ctx.npc().setAnimation(VillagerAnimationState.IDLE);
        ctx.model().stopMoving();
    }
}
