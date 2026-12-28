package com.alex.test.village.golem;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageDays;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillageManagerRegistry;
import com.alex.test.DynamicVillages;
import com.alex.test.village.golem.copper.CopperGolemEntity;
import com.alex.test.village.building.GolemWorkshopBuilding;
import com.mojang.logging.LogUtils;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.AbstractGolem;
import net.minecraft.world.entity.animal.IronGolem;
import net.minecraft.world.entity.animal.SnowGolem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CarvedPumpkinBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/** Building a golem statue block by block, and waking a finished one. Each call is one whole step on the server. */
public final class GolemStatues {

    private static final Logger LOGGER = LogUtils.getLogger();

    /** What {@link #buildBlock} did. Only PLACED and FINISHED used up a block. */
    public enum Built {
        /** One more block stands. */
        PLACED,
        /** That was the last block: the statue is whole. */
        FINISHED,
        /** Not what was asked for any more: another block is missing now, or it is another statue. Look again. */
        CHANGED,
        /** It was whole already. */
        WHOLE_BEFORE,
        /** Not now: something or somebody is in the way, another statue has the spot, or the chunk is not loaded. */
        BLOCKED
    }

    private GolemStatues() {}

    /** The block {@link #buildBlock} would put down next on these legs, or null when all of them are there. */
    @Nullable
    public static GolemPart nextPart(ServerLevel level, GolemKind kind, BlockPos base, Direction front) {
        GolemStatue here = GolemBook.get(level.getServer()).statueAt(level, base);
        boolean same = here != null && here.base().equals(base);
        return GolemStatue.missing(level, same ? here.kind() : kind, base, same ? here.front() : front);
    }

    /**
     * Puts down the next block of the statue with its legs at {@code base}, and remembers the statue from its first
     * block on. Blocks that stand there already count, so it goes on where it was left off. Makes no sound and takes no
     * item: that is the Sculptor's part. An unfinished statue keeps the front it was begun with.
     *
     * @param kind     what a new one is to be made of; one that stands stays what it is
     * @param statueId the statue as the caller knows it, or null when he is about to begin one
     * @param wanted   the block he has ready for it
     * @param core the fallen golem a new statue is made from again, or null
     * @param free this block is one of the fallen golem's own pieces
     */
    public static Built buildBlock(ServerLevel level, VillageManager village, GolemKind kind, BlockPos base, Direction front, @Nullable UUID maker,
                                   @Nullable UUID statueId, GolemPart wanted, @Nullable UUID core, boolean free) {
        GolemBook book = GolemBook.get(level.getServer());
        GolemStatue known = book.statueAt(level, base);
        if (known != null && !known.base().equals(base)) return Built.BLOCKED;
        if (!java.util.Objects.equals(known == null ? null : known.id(), statueId)) return Built.CHANGED;
        // Two Sculptors with the same fallen golem in mind: the first one has it.
        if (known == null && core != null && book.isBeingMade(core)) return Built.CHANGED;
        // The choice for the next golem is for a new one: one that fell comes back as what it was.
        GolemStatue statue = known != null ? known
                : new GolemStatue(UUID.randomUUID(), village.getVillageId(), level.dimension(), base.immutable(), front, maker, false, 0, kind).from(core)
                        .askedFor(core == null && kind == GolemKind.IRON ? book.nextHelper(village.getVillageId()) : GolemHelper.NONE);
        if (!statue.isLoaded(level) || known == null && book.isTaken(statue)) return Built.BLOCKED;

        GolemPart part = statue.missing(level);
        if (part == null) {
            if (!statue.finished() || known == null) book.put(statue.asFinished());
            if (known == null && core == null && kind == GolemKind.IRON) book.setNextHelper(village.getVillageId(), GolemHelper.NONE);
            return Built.WHOLE_BEFORE;
        }
        if (part != wanted) return Built.CHANGED;
        GolemRecord fallen = free && statue.core() != null ? book.record(statue.village(), statue.core()) : null;
        if (free && (fallen == null || !fallen.hasPiece(statueId, part))) return Built.CHANGED;
        BlockPos pos = statue.at(part);
        if (!level.getBlockState(pos).canBeReplaced()
                || !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty()) return Built.BLOCKED;

        statue = statue.carvedTo(GolemCarving.afterSetting(statue.kind(), part, statue.shaped()));
        BlockState block = blockOf(statue.kind(), part, statue.front());
        // In the book first: the pumpkin asks it whether this shape is a statue the moment it is put down (GolemRule).
        book.put(part.isHead() ? statue.asFinished() : statue);
        if (!level.setBlock(pos, block, Block.UPDATE_ALL)) {
            if (known == null) book.forgetStatue(statue.id());
            else book.put(known);
            return Built.BLOCKED;
        }
        village.noteBlockChanged(pos);
        if (known == null && core == null && kind == GolemKind.IRON) book.setNextHelper(village.getVillageId(), GolemHelper.NONE);
        if (free) {
            fallen.usePiece(statue.id(), part);
            book.piece(statue, part);
        }
        // Not only the pumpkin can be the last: somebody may have put one on before the arms were there.
        if (statue.missing(level) != null) return Built.PLACED;
        book.put(statue.asFinished());
        return Built.FINISHED;
    }

    /** Every block is there: it is a whole statue, whoever set the last one. */
    public static void noteWhole(ServerLevel level, GolemStatue statue) {
        if (!statue.finished() && statue.missing(level) == null) GolemBook.get(level.getServer()).put(statue.asFinished());
    }

    /**
     * Turns a finished and carved statue into its golem, all in this one call: the golem comes first, and only once the world has
     * taken it do the blocks go (nothing drops). Refused by the world, everything is as it was. Nothing saves in between.
     *
     * @param madeBy the names of those who made and woke it, for its life story
     * @return the golem, or null when there is no such finished statue any more or it could not come into the world
     */
    @Nullable
    public static AbstractGolem wake(ServerLevel level, GolemStatue statue, GolemWaker waker, List<String> madeBy) {
        GolemBook book = GolemBook.get(level.getServer());
        // Looked up again: the caller's copy may be older than the blocks.
        GolemStatue now = book.statue(statue.id());
        if (now == null || !now.isReady() || !now.dimension().equals(level.dimension()) || !now.isLoaded(level)) return null;
        GolemRecord fallen = now.core() == null ? null : book.record(now.village(), now.core());
        if (fallen != null && fallen.state() != GolemRecord.State.CORE) fallen = null;
        // Its old body is still falling over.
        if (fallen != null && level.getEntity(fallen.golem()) != null) return null;
        String name = !now.name().isEmpty() ? now.name() : fallen != null ? fallen.name() : "";
        // Put together again without a new helper it stays what it was.
        GolemHelper was = fallen == null ? GolemHelper.NONE : fallen.helper();
        GolemHelper helper = now.takesAfter() != GolemHelper.NONE ? now.takesAfter() : was;
        AbstractGolem golem = golemOf(level, now, waker, helper, name, fallen, fallen == null ? 0 : fallen.seams() + 1);
        if (golem == null) return null;
        GolemWaker before = fallen == null ? waker : fallen.waker();
        // Before it joins, so whoever greets it on the way in finds its record.
        if (fallen != null) {
            fallen.rise(waker);
            if (!name.equals(fallen.name())) fallen.setName(name);
            fallen.setHelper(helper);
        } else {
            GolemRecord record = new GolemRecord(golem.getUUID(), name, waker, madeBy, VillageDays.dayIndex(level.getDayTime()), now.kind());
            record.setHelper(helper);
            book.addRecord(now.village(), record);
        }
        boolean joined = false;
        try {
            joined = level.addFreshEntity(golem);
        } finally {
            if (!joined && fallen != null) {
                fallen.fallAgain(before);
                fallen.setHelper(was);
            }
            else if (!joined) book.removeRecord(now.village(), golem.getUUID());
        }
        if (!joined) {
            LOGGER.warn("[Golem] The statue at {} could not wake: another mod kept its golem out.", now.base().toShortString());
            return null;
        }
        takeAway(level, now);
        book.woken(now, golem.getUUID());
        VillageManager village = VillageManagerRegistry.get(level.getServer()).get(now.village());
        if (village != null && golem instanceof IronGolem iron) VillageGolem.of(iron).wokeUp(level, village);
        for (ServerPlayer near : level.getEntitiesOfClass(ServerPlayer.class, golem.getBoundingBox().inflate(5.0))) {
            CriteriaTriggers.SUMMONED_ENTITY.trigger(near, golem);
        }
        return golem;
    }

    /** Whether a golem that wakes in this building gets out of it: always from a yard, from a hall by a door it fits through. */
    public static boolean canLeave(ServerLevel level, GolemWorkshopBuilding workshop) {
        return workshop.isYard() || GolemDoorWay.into(level, workshop) != null;
    }

    /** The block that goes there. */
    public static BlockState blockOf(GolemKind kind, GolemPart part, Direction front) {
        return part.isHead() ? Blocks.CARVED_PUMPKIN.defaultBlockState().setValue(CarvedPumpkinBlock.FACING, front)
                : (switch (kind) {
                    case IRON -> Blocks.IRON_BLOCK;
                    case SNOW -> Blocks.SNOW_BLOCK;
                    case COPPER -> Blocks.COPPER_BLOCK;
                }).defaultBlockState();
    }

    /** The Sculptor carved on: how far the statue is now. Nothing when it is gone. */
    public static void carve(ServerLevel level, UUID statue, int shaped) {
        GolemBook book = GolemBook.get(level.getServer());
        GolemStatue now = book.statue(statue);
        if (now != null) book.carved(now.carvedTo(Math.max(0, Math.min(GolemCarving.WHOLE, shaped))));
    }

    /** The golem that stands where the statue stood, not yet in the world. */
    @Nullable
    private static AbstractGolem golemOf(ServerLevel level, GolemStatue statue, GolemWaker waker, GolemHelper helper, String name,
                                     @Nullable GolemRecord fallen, int seams) {
        AbstractGolem golem = (switch (statue.kind()) {
            case IRON -> EntityType.IRON_GOLEM;
            case SNOW -> EntityType.SNOW_GOLEM;
            case COPPER -> DynamicVillages.COPPER_GOLEM.get();
        }).create(level);
        if (golem == null) return null;
        BlockPos feet = statue.base();
        float yaw = statue.front().toYRot();
        if (golem instanceof IronGolem iron) iron.setPlayerCreated(true);
        golem.moveTo(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, yaw, 0.0F);
        golem.setYHeadRot(yaw);
        golem.setYBodyRot(yaw);
        if (!name.isBlank()) golem.setCustomName(Component.literal(name));
        if (fallen != null) golem.setUUID(fallen.golem());
        if (golem instanceof IronGolem iron) {
            if (fallen != null) VillageGolem.of(iron).remember(level, fallen.friend(), fallen.flower());
            VillageGolem.of(iron).setMaking(waker, helper, seams);
        } else if (golem instanceof SnowGolem snow) {
            VillageSnowGolem.of(snow).setMaking(waker, seams);
            snow.setPersistenceRequired();
            SnowGolemEvents.setUp(snow);
        } else if (golem instanceof CopperGolemEntity copper) {
            copper.setMaking(waker, seams, level.getBlockState(statue.base()));
        }
        golem.setHealth(golem.getMaxHealth());
        return golem;
    }

    /**
     * The server died after a golem woke and before the world was saved (see {@link GolemBook}). Its blocks still there:
     * it is a statue again. Its blocks gone: the golem comes back where it woke. Either way there is one of them.
     */
    static void afterCrash(MinecraftServer server) {
        GolemBook book = GolemBook.get(server);
        book.ledger().settle((statue, part) -> {
            ServerLevel level = server.getLevel(statue.dimension());
            return level != null && GolemStatue.fits(level, statue.kind(), statue.at(part), part);
        }, (statue, part) -> {
            GolemRecord fallen = statue.core() == null ? null : book.record(statue.village(), statue.core());
            if (fallen != null) fallen.takeBackPiece(part);
        });
        // Those who were quicker than this.
        for (ServerLevel level : server.getAllLevels())
            for (NpcEntity maker : level.getEntities(EntityTypeTest.forClass(NpcEntity.class), npc -> true)) book.ledger().cameBack(maker);
        book.setDirty();
        book.takeJustWoken().forEach((id, statue) -> {
            ServerLevel level = server.getLevel(statue.dimension());
            GolemRecord record = book.record(statue.village(), id);
            if (level == null || record == null) return;
            if (statue.missing(level) == null) {
                if (id.equals(statue.core())) record.fallAgain(record.waker());
                else book.removeRecord(statue.village(), id);
                book.put(statue);
                LOGGER.info("[Golem] The server had stopped without saving: the golem at {} is a statue again.", statue.base().toShortString());
                return;
            }
            AbstractGolem golem = golemOf(level, statue, record.waker(), record.helper(), record.name(),
                    id.equals(statue.core()) ? record : null, record.seams());
            if (golem == null) return;
            golem.setUUID(id);
            if (!level.addFreshEntity(golem)) return;
            // On the edge of two chunks one half of the blocks may have been written and the other not.
            for (GolemPart part : statue.kind().parts) {
                BlockPos pos = statue.at(part);
                if (GolemStatue.fits(level, statue.kind(), pos, part)) level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            // Until the world is saved it could happen again.
            book.woken(statue, id);
            LOGGER.info("[Golem] The server had stopped without saving: the golem at {} is back.", statue.base().toShortString());
        });
    }

    /** As Minecraft does it for its own golems: every block bursts and is gone, then the neighbours are told. */
    private static void takeAway(ServerLevel level, GolemStatue statue) {
        for (BlockPos pos : statue.blocks()) {
            BlockState was = level.getBlockState(pos);
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(was));
        }
        VillageManager village = VillageManagerRegistry.get(level.getServer()).get(statue.village());
        for (BlockPos pos : statue.blocks()) {
            level.blockUpdated(pos, Blocks.AIR);
            if (village != null) village.noteBlockChanged(pos);
        }
    }
}
