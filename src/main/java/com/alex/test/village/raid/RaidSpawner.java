package com.alex.test.village.raid;

import com.alex.test.util.Legacy;

import com.alex.test.util.LegacyNbt;

import net.minecraft.world.entity.EntityTypes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.raid.Raid;
import net.minecraft.world.entity.raid.Raider;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.neoforge.event.EventHooks;

import javax.annotation.Nullable;
import java.util.List;
import java.util.UUID;

/**
 * Turns {@link RaiderKind}s into vanilla raiders at a camp and tags them with
 * the raid they belong to, so a raider loaded back from its chunk can be
 * matched to its raid (or sent away when the raid is over).
 */
public final class RaidSpawner {

    /** The tag on a raider's persistent data. */
    public static final String TAG = "dynamicvillages_raid";
    private static final String TAG_VILLAGE = "village";
    private static final String TAG_RAID = "raid";
    private static final String TAG_GENERATION = "generation";
    private static final String TAG_KIND = "kind";
    private static final String TAG_LOOTER = "looter";
    /** Set by {@link #create} only: one of our own raids', not a Bad Omen raider tagged on the way in. */
    private static final String TAG_OWN = "own";
    /** Spots tried around one place for the Warlord, whose body needs more room than one block. */
    private static final int BOSS_SPOT_TRIES = 12;

    private RaidSpawner() {}

    public static EntityType<? extends PathfinderMob> typeOf(RaiderKind kind) {
        return switch (kind) {
            case PILLAGER -> EntityTypes.PILLAGER;
            case VINDICATOR -> EntityTypes.VINDICATOR;
            case WITCH -> EntityTypes.WITCH;
            case EVOKER -> EntityTypes.EVOKER;
            case RAVAGER -> EntityTypes.RAVAGER;
            case ZOMBIE, BABY_ZOMBIE, BRUTE -> EntityTypes.ZOMBIE;
            case HUSK -> EntityTypes.HUSK;
            case DROWNED -> EntityTypes.DROWNED;
            case ZOMBIE_VILLAGER -> EntityTypes.ZOMBIE_VILLAGER;
            case SKELETON_RIDER, SKELETON -> EntityTypes.SKELETON;
            case STRAY_RIDER -> EntityTypes.STRAY;
            case BOGGED_RIDER -> EntityTypes.BOGGED;
            case WARLORD -> com.alex.test.DynamicVillages.RAID_WARLORD.get();
            case THIEF -> com.alex.test.DynamicVillages.RAIDING_THIEF.get();
        };
    }

    /** Marks a skeleton horse a raider rode in on, so it leaves with its rider. */
    private static final String HORSE_TAG = "dynamicvillages_raid_horse";

    /**
     * Puts a created raider into the world, with the horse it rides if it
     * rides one. False when the world refused it.
     */
    public static boolean addToWorld(ServerLevel level, Mob raider) {
        return level.tryAddFreshEntityWithPassengers(raider.getRootVehicle());
    }

    /**
     * Sends a raider away (it got home, or the raid is over), with the horse it
     * rode in on. A rider killed in the fight leaves its horse behind instead:
     * a skeleton horse the player can take.
     */
    /** A horse the riders brought: not one of the village's animals. */
    public static boolean isRaidHorse(Entity entity) {
        return entity.getPersistentData().getBooleanOr(HORSE_TAG, false);
    }

    public static void discardWithMount(Entity raider) {
        Entity vehicle = raider.getVehicle();
        raider.discard();
        if (vehicle != null && vehicle.getPersistentData().getBooleanOr(HORSE_TAG, false)) vehicle.discard();
    }

    /** A skeleton horse for a rider: tame (no owner), kept, and marked as a raid horse. */
    @Nullable
    private static net.minecraft.world.entity.animal.equine.SkeletonHorse horseFor(ServerLevel level, BlockPos at) {
        net.minecraft.world.entity.animal.equine.SkeletonHorse horse = Legacy.create(EntityTypes.SKELETON_HORSE, level);
        if (horse == null) return null;
        horse.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
        EventHooks.finalizeMobSpawn(horse, level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
        horse.setTamed(true);
        horse.setAge(0);
        horse.setPersistenceRequired();
        horse.getPersistentData().putBoolean(HORSE_TAG, true);
        return horse;
    }

    /** Extra health for a brute, on top of a zombie's 20. */
    private static final double BRUTE_EXTRA_HEALTH = 20.0;
    // Saved on the raider: keeps the old prefix (LegacyModId.SAVE_PREFIX) so old brutes keep one bonus.
    private static final net.minecraft.resources.Identifier BRUTE_HEALTH = net.minecraft.resources.Identifier
            .fromNamespaceAndPath(com.alex.test.LegacyModId.SAVE_PREFIX, "raid_brute_health");

    /**
     * A raider of {@code kind} placed near {@code around}, tagged, equipped
     * and kept from despawning, but not yet in the world: the raid notes it
     * first, so it expects it when the join event arrives, then adds it.
     * Null when there was nowhere to put it.
     */
    @Nullable
    public static PathfinderMob create(ServerLevel level, RaiderKind kind, BlockPos around, UUID villageId,
                                       UUID raidId, int generation, boolean leader, boolean looter) {
        return create(level, kind, around, List.of(), villageId, raidId, generation, leader, looter);
    }

    /**
     * {@link #create}, on one of the places in {@code ground} when it fits on one (ground it can walk in
     * from: raiders reach the village, 12-21), else anywhere near {@code around} as before.
     */
    @Nullable
    static PathfinderMob create(ServerLevel level, RaiderKind kind, BlockPos around, List<BlockPos> ground, UUID villageId,
                                UUID raidId, int generation, boolean leader, boolean looter) {
        PathfinderMob raider = Legacy.create(typeOf(kind), level);
        if (raider == null) return null;
        BlockPos at = placeOn(level, kind, ground);
        if (at != null) {
            raider.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
        }
        // The Warlord is big: a spot only counts where its whole body fits.
        for (int attempt = 0; attempt < (kind.boss() ? BOSS_SPOT_TRIES : 1) && at == null; attempt++) {
            BlockPos spot = standingSpot(level, around);
            if (spot == null) continue;
            raider.snapTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, level.getRandom().nextFloat() * 360.0F, 0.0F);
            if (!kind.boss() || level.noCollision(raider)) at = spot;
        }
        if (at == null) return null;
        EventHooks.finalizeMobSpawn(raider, level, level.getCurrentDifficultyAt(at), EntitySpawnReason.EVENT, null);
        // Picked-up drops (spoils, villagers' things) would vanish with it at sunrise.
        raider.setCanPickUpLoot(false);
        if (leader && raider instanceof Raider illager) {
            illager.setPatrolLeader(true);
            illager.setItemSlot(EquipmentSlot.HEAD,
                    Raid.getOminousBannerInstance(level.registryAccess().lookupOrThrow(Registries.BANNER_PATTERN)));
            illager.setDropChance(EquipmentSlot.HEAD, 2.0F);
        }
        if (raider instanceof net.minecraft.world.entity.monster.zombie.Zombie zombie) {
            // finalizeSpawn may have made a baby or a chicken jockey: the plan decides instead.
            zombie.setBaby(kind == RaiderKind.BABY_ZOMBIE);
            if (zombie.getVehicle() != null) zombie.stopRiding();
            // No door bashing: a broken door takes its building off the village's books at once.
            zombie.setCanBreakDoors(false);
            if (kind == RaiderKind.BRUTE) makeBrute(zombie);
        }
        if (raider instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton) {
            // A helmet, so the sun does not burn it: riders strike at dawn.
            if (raider.getItemBySlot(EquipmentSlot.HEAD).isEmpty()) {
                raider.setItemSlot(EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
                raider.setDropChance(EquipmentSlot.HEAD, 0.0F);
            }
            if (kind.mounted()) {
                var horse = horseFor(level, at);
                if (horse == null) return null;
                raider.startRiding(horse, true, true); // 1.21.1's startRiding(horse, true) also fired the mount event
            }
        }
        raider.setPersistenceRequired();
        CompoundTag tag = new CompoundTag();
        LegacyNbt.putUUID(tag, TAG_VILLAGE, villageId);
        LegacyNbt.putUUID(tag, TAG_RAID, raidId);
        tag.putInt(TAG_GENERATION, generation);
        tag.putString(TAG_KIND, kind.name());
        tag.putBoolean(TAG_LOOTER, looter);
        tag.putBoolean(TAG_OWN, true);
        raider.getPersistentData().put(TAG, tag);
        return raider;
    }

    /**
     * The "Elite gear" twist: the raider's weapon is enchanted (as at an
     * enchanting table, level 20) and it wears an iron chestplate it never
     * drops. A ravager or witch has no weapon: only the armour.
     */
    public static void makeElite(ServerLevel level, PathfinderMob raider) {
        ItemStack weapon = raider.getMainHandItem();
        if (!weapon.isEmpty() && !weapon.isEnchanted()) {
            raider.setItemSlot(EquipmentSlot.MAINHAND, net.minecraft.world.item.enchantment.EnchantmentHelper.enchantItem(
                    level.getRandom(), weapon.copy(), 20, level.registryAccess(), java.util.Optional.empty()));
        }
        if (raider.getItemBySlot(EquipmentSlot.CHEST).isEmpty()) {
            raider.setItemSlot(EquipmentSlot.CHEST, new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
            raider.setDropChance(EquipmentSlot.CHEST, 0.0F);
        }
    }

    /** Iron armour (kept, never dropped) and a second health bar's worth of health. */
    private static void makeBrute(net.minecraft.world.entity.monster.zombie.Zombie zombie) {
        zombie.setItemSlot(EquipmentSlot.HEAD, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
        zombie.setItemSlot(EquipmentSlot.CHEST, new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
        zombie.setDropChance(EquipmentSlot.HEAD, 0.0F);
        zombie.setDropChance(EquipmentSlot.CHEST, 0.0F);
        var health = zombie.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        if (health != null && !health.hasModifier(BRUTE_HEALTH)) {
            health.addPermanentModifier(new net.minecraft.world.entity.ai.attributes.AttributeModifier(BRUTE_HEALTH,
                    BRUTE_EXTRA_HEALTH, net.minecraft.world.entity.ai.attributes.AttributeModifier.Operation.ADD_VALUE));
            zombie.setHealth(zombie.getMaxHealth());
        }
        zombie.setCustomName(net.minecraft.network.chat.Component.literal("Brute"));
    }

    /** The raid a mob was spawned for, or null for any other mob. */
    @Nullable
    public static Tagged tagOf(Entity entity) {
        if (!(entity instanceof Mob mob)) return null;
        CompoundTag data = mob.getPersistentData();
        if (!LegacyNbt.contains(data, TAG, net.minecraft.nbt.Tag.TAG_COMPOUND)) return null;
        CompoundTag tag = data.getCompoundOrEmpty(TAG);
        if (!LegacyNbt.hasUUID(tag, TAG_VILLAGE) || !LegacyNbt.hasUUID(tag, TAG_RAID)) return null;
        return new Tagged(LegacyNbt.getUUID(tag, TAG_VILLAGE), LegacyNbt.getUUID(tag, TAG_RAID), tag.getIntOr(TAG_GENERATION, 0),
                RaiderKind.byName(tag.getStringOr(TAG_KIND, "")), tag.getBooleanOr(TAG_LOOTER, false));
    }

    /**
     * Tags a raider that came some other way (Minecraft's own Bad Omen raid)
     * so the raid's bookkeeping and the guards treat it like one of ours.
     */
    public static void tag(Mob mob, UUID villageId, UUID raidId, int generation, RaiderKind kind, boolean looter) {
        CompoundTag tag = new CompoundTag();
        LegacyNbt.putUUID(tag, TAG_VILLAGE, villageId);
        LegacyNbt.putUUID(tag, TAG_RAID, raidId);
        tag.putInt(TAG_GENERATION, generation);
        tag.putString(TAG_KIND, kind.name());
        tag.putBoolean(TAG_LOOTER, looter);
        mob.getPersistentData().put(TAG, tag);
    }

    /** The raider kind closest to a vanilla raider's type (an illusioner counts as a vindicator). */
    public static RaiderKind kindOf(Entity entity) {
        EntityType<?> type = entity.getType();
        if (type == EntityTypes.PILLAGER) return RaiderKind.PILLAGER;
        if (type == EntityTypes.WITCH) return RaiderKind.WITCH;
        if (type == EntityTypes.EVOKER) return RaiderKind.EVOKER;
        if (type == EntityTypes.RAVAGER) return RaiderKind.RAVAGER;
        if (entity instanceof RaidThief) return RaiderKind.THIEF;
        return RaiderKind.VINDICATOR;
    }

    /** Spawned by one of our own raids ({@link #create}), not a Bad Omen raider tagged later. */
    public static boolean isOwnRaider(Entity entity) {
        if (!(entity instanceof Mob mob)) return false;
        CompoundTag data = mob.getPersistentData();
        return LegacyNbt.contains(data, TAG, net.minecraft.nbt.Tag.TAG_COMPOUND) && data.getCompoundOrEmpty(TAG).getBooleanOr(TAG_OWN, false);
    }

    /** A raider sent to loot the village's storage; the Raiding Thief once somebody has noticed it, not while it waits at the camp. */
    public static boolean isLooter(Entity entity) {
        if (entity instanceof RaidThief thief) return !thief.isUnseen() && thief.mood() != ThiefMood.WAITING;
        Tagged tag = tagOf(entity);
        return tag != null && tag.looter();
    }

    /** A looter with nothing left to take becomes an ordinary raider. */
    public static void stopLooting(Mob mob) {
        CompoundTag data = mob.getPersistentData();
        if (LegacyNbt.contains(data, TAG, net.minecraft.nbt.Tag.TAG_COMPOUND)) data.getCompoundOrEmpty(TAG).putBoolean(TAG_LOOTER, false);
    }

    public record Tagged(UUID villageId, UUID raidId, int generation, @Nullable RaiderKind kind, boolean looter) {}

    /**
     * A free spot on the surface within a few blocks of {@code around}: room
     * for feet and head, something solid underfoot, no water. Tries a ring of
     * spots, then the centre itself.
     */
    @Nullable
    public static BlockPos standingSpot(ServerLevel level, BlockPos around) {
        for (int attempt = 0; attempt < 12; attempt++) {
            int dx = level.getRandom().nextInt(9) - 4;
            int dz = level.getRandom().nextInt(9) - 4;
            BlockPos spot = surface(level, around.getX() + dx, around.getZ() + dz);
            // Not on a tent roof or up a tree: about the camp's own height.
            if (spot != null && Math.abs(dx) + Math.abs(dz) >= 2 && Math.abs(spot.getY() - around.getY()) <= 2) {
                return spot;
            }
        }
        return surface(level, around.getX(), around.getZ());
    }

    @Nullable
    private static BlockPos surface(ServerLevel level, int x, int z) {
        if (!level.hasChunk(x >> 4, z >> 4)) return null;
        BlockPos feet = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
        return standsFree(level, feet) ? feet : null;
    }

    /** Room for feet and head at {@code feet}, something solid underfoot, no water. Its chunk must be loaded. */
    static boolean standsFree(ServerLevel level, BlockPos feet) {
        return level.getFluidState(feet).isEmpty() && level.getFluidState(feet.below()).isEmpty()
                && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty()
                && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), net.minecraft.core.Direction.UP);
    }

    /** One of {@code ground}, at random, where the raider (a rider: its horse) stands free with its whole body; else null. */
    @Nullable
    private static BlockPos placeOn(ServerLevel level, RaiderKind kind, List<BlockPos> ground) {
        if (ground.isEmpty()) return null;
        EntityType<?> body = kind.mounted() ? EntityTypes.SKELETON_HORSE : typeOf(kind);
        int first = level.getRandom().nextInt(ground.size());
        for (int i = 0; i < ground.size(); i++) {
            BlockPos feet = ground.get((first + i) % ground.size());
            if (level.hasChunkAt(feet) && standsFree(level, feet)
                    && level.noCollision(body.getSpawnAABB(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5))) return feet;
        }
        return null;
    }
}
