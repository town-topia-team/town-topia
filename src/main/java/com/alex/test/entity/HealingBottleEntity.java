package com.alex.test.entity;

import com.alex.test.DynamicVillages;
import com.alex.test.village.villagers.cleric.BottleThrow;
import com.alex.test.village.villagers.cleric.PatientPace;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ItemSupplier;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The cleric's healing bottle in the air, or its bottle of weakness for a monster: Minecraft's own splash potion, lobbed
 * so that it comes down on somebody who may be running ({@link BottleThrow}).
 *
 * <p>It flies past everybody but its patient, so a guard in front does not
 * catch what was meant for the one behind. It breaks on the patient, on a
 * block, or on the ground when he got away from it, and heals everyone the
 * cleric may heal within its reach, monsters and strangers never. It is not
 * saved: a bottle in the air when its ground unloads is gone.
 */
public final class HealingBottleEntity extends Projectile implements ItemSupplier {

    /** Breaks this close to the patient's body. */
    private static final double HIT_MARGIN = 0.25;
    /** A bottle that has met nothing by now (thrown over a cliff) is gone. */
    private static final int MAX_LIFE_TICKS = 120;
    /** Minecraft's own burst for a potion that works at once: glass, sound and swirls in the potion's colour. */
    private static final int BURST_EVENT = 2007;
    private static final int HEALING_RED = 0xF82423, WEAKNESS_GREY = 0x484D48;
    private static final EntityDataAccessor<Boolean> WEAKENS = SynchedEntityData.defineId(HealingBottleEntity.class, EntityDataSerializers.BOOLEAN);

    /** What is in the bottle, by the cleric's skill when it was thrown. */
    public record Potion(float heal, boolean cleanse, int renewTicks, double radius, int weakenTicks) {
        public Potion(float heal, boolean cleanse, int renewTicks, double radius) {
            this(heal, cleanse, renewTicks, radius, 0);
        }

        /** Heals nobody: whoever it reaches hits less hard for so long. */
        public static Potion weakness(int ticks, double radius) {
            return new Potion(0f, false, 0, radius, ticks);
        }
    }

    /** One it reached, and the health that one gained. */
    public record Healed(LivingEntity who, float health) {}

    /** Where it broke and everyone it reached, the patient first if he is among them. */
    public record Landing(Vec3 at, List<Healed> reached, @Nullable LivingEntity patient) {
        public float health() {
            float sum = 0f;
            for (Healed one : reached) sum += one.health();
            return sum;
        }
    }

    @Nullable private static ItemStack look, weakLook;

    @Nullable private UUID patientId;
    @Nullable private Potion potion;
    @Nullable private Predicate<LivingEntity> who;
    @Nullable private Consumer<Landing> onLanded;
    private PatientPace pace = new PatientPace();
    private int left;

    public HealingBottleEntity(EntityType<? extends HealingBottleEntity> type, Level level) {
        super(type, level);
    }

    /**
     * Throws a bottle from {@code from} so that it comes down on {@code patient}.
     *
     * @param pace     how the patient has been moving
     * @param who      whom it may heal
     * @param onLanded told what it did when it broke
     */
    public static HealingBottleEntity throwAt(ServerLevel level, LivingEntity cleric, Vec3 from, LivingEntity patient,
                                              PatientPace pace, Potion potion, Predicate<LivingEntity> who,
                                              Consumer<Landing> onLanded) {
        HealingBottleEntity bottle = new HealingBottleEntity(DynamicVillages.HEALING_BOTTLE.get(), level);
        bottle.setOwner(cleric);
        bottle.setPos(from.x, from.y, from.z);
        bottle.patientId = patient.getUUID();
        bottle.pace = pace;
        bottle.potion = potion;
        bottle.entityData.set(WEAKENS, potion.weakenTicks() > 0);
        bottle.who = who;
        bottle.onLanded = onLanded;
        BottleThrow.Launch launch = aim(from, patient, pace, clearArc(level, cleric, from, patient, 1.0));
        bottle.left = launch.ticks();
        bottle.setDeltaMovement(launch.vx(), launch.vy(), launch.vz());
        level.addFreshEntity(bottle);
        level.playSound(null, from.x, from.y, from.z, SoundEvents.SPLASH_POTION_THROW, SoundSource.NEUTRAL,
                0.5f, 0.4f / (level.getRandom().nextFloat() * 0.4f + 0.8f));
        return bottle;
    }

    private static BottleThrow.Launch aim(Vec3 from, LivingEntity patient, PatientPace pace, double arc) {
        Vec3 to = aimPoint(patient);
        return BottleThrow.aim(from.x, from.y, from.z, to.x, to.y, to.z, pace.x(), pace.z(), arc);
    }

    /**
     * At his feet, as players throw them: coming down on him it meets his body on the way, and one he got away from
     * breaks on the ground right there. Aimed at his chest it flew on past a guard who dodged (87 in 100 reached him from 12 blocks and more, against 93; ThrowSim).
     */
    private static Vec3 aimPoint(LivingEntity patient) {
        return patient.position().add(0, 0.15, 0);
    }

    /** Whether one of the arcs from {@code from} to {@code patient} as he stands now has nothing solid in its way. */
    public static boolean isClear(Level level, Entity thrower, Vec3 from, LivingEntity patient) {
        return clearArc(level, thrower, from, patient, 0) > 0;
    }

    /**
     * Nothing solid between the two, and no doorway either: open now, the door is often shut again
     * before the bottle gets there (4 in 10 thrown into a house broke on it, measured 12-26).
     */
    public static boolean isFree(Level level, Entity thrower, Vec3 at, Vec3 to) {
        if (level.clip(new ClipContext(at, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, thrower)).getType() != HitResult.Type.MISS) return false;
        int steps = Mth.ceil(at.distanceTo(to) * 2);
        for (int i = 1; i <= steps; i++) {
            if (level.getBlockState(BlockPos.containing(at.lerp(to, i / (double) steps))).getBlock() instanceof net.minecraft.world.level.block.DoorBlock) return false;
        }
        return true;
    }

    /** The first of {@link BottleThrow#arcs()} with nothing solid in its way, or {@code none}. */
    private static double clearArc(Level level, Entity thrower, Vec3 from, LivingEntity patient, double none) {
        for (double arc : BottleThrow.arcs()) {
            if (isClear(level, thrower, from, aim(from, patient, new PatientPace(), arc))) return arc;
        }
        return none;
    }

    private static boolean isClear(Level level, Entity thrower, Vec3 from, BottleThrow.Launch launch) {
        Vec3 at = from;
        double vy = launch.vy();
        // Two ticks of flight to a ray: under a block and a half of arc, as good as straight.
        for (int tick = 0; tick < launch.ticks(); tick += 2) {
            int step = Math.min(2, launch.ticks() - tick);
            Vec3 to = at;
            for (int i = 0; i < step; i++) {
                to = to.add(launch.vx(), vy, launch.vz());
                vy -= BottleThrow.GRAVITY;
            }
            if (!isFree(level, thrower, at, to)) return false;
            at = to;
        }
        return true;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder builder) {
        builder.define(WEAKENS, false);
    }

    @Override
    public ItemStack getItem() {
        if (entityData.get(WEAKENS)) {
            if (weakLook == null) weakLook = PotionContents.createItemStack(Items.SPLASH_POTION, Potions.WEAKNESS);
            return weakLook;
        }
        if (look == null) look = PotionContents.createItemStack(Items.SPLASH_POTION, Potions.HEALING);
        return look;
    }

    @Override
    public void tick() {
        super.tick();
        Vec3 from = position(), v = getDeltaMovement(), to = from.add(v);
        if (level().isClientSide) {
            // On along its arc until the server's next place comes in.
            setPos(to.x, to.y, to.z);
            setDeltaMovement(v.x, v.y - BottleThrow.GRAVITY, v.z);
            return;
        }
        ServerLevel level = (ServerLevel) level();
        if (potion == null || patientId == null || tickCount > MAX_LIFE_TICKS || getY() < level.getMinBuildHeight()) {
            discard();
            return;
        }
        HitResult wall = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        boolean hitsWall = wall.getType() != HitResult.Type.MISS;
        if (hitsWall) to = wall.getLocation();
        LivingEntity patient = level.getEntity(patientId) instanceof LivingEntity one && one.isAlive() && !one.isRemoved() ? one : null;
        if (patient != null) {
            AABB body = patient.getBoundingBox().inflate(HIT_MARGIN);
            Vec3 touch = body.contains(from) ? from : body.clip(from, to).orElse(null);
            if (touch != null) {
                burst(level, touch, patient);
                return;
            }
        }
        if (hitsWall) {
            burst(level, to, patient);
            return;
        }
        setPos(to.x, to.y, to.z);
        v = v.add(0, -BottleThrow.GRAVITY, 0);
        left--;
        if (patient != null) {
            pace.see(patient.getX(), patient.getZ());
            Vec3 aim = aimPoint(patient);
            BottleThrow.Velocity next = BottleThrow.steer(to.x, to.y, to.z, v.x, v.y, v.z, left,
                    aim.x, aim.y, aim.z, pace.x(), pace.z());
            v = new Vec3(next.x(), next.y(), next.z());
        }
        setDeltaMovement(v);
    }

    /** Somebody struck down while it flew gets nothing: on the ground no bottle helps. */
    private void burst(ServerLevel level, Vec3 at, @Nullable LivingEntity patient) {
        Potion p = potion;
        List<Healed> reached = new ArrayList<>();
        double r = p.radius();
        for (LivingEntity one : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(at, r * 2, r * 2, r * 2),
                e -> e.isAlive() && !(e instanceof NpcEntity npc && npc.knockedDown() != null) && (e == patient || who != null && who.test(e)) && distance(at, e.getBoundingBox()) <= r)) {
            Healed healed = new Healed(one, give(one, p));
            if (one == patient) reached.addFirst(healed);
            else reached.add(healed);
            if (p.weakenTicks() <= 0) level.sendParticles(ParticleTypes.HEART, one.getX(), one.getY(1.0), one.getZ(),
                    one == patient ? 4 : 2, 0.3, 0.25, 0.3, 0.0);
        }
        level.levelEvent(BURST_EVENT, BlockPos.containing(at), p.weakenTicks() > 0 ? WEAKNESS_GREY : HEALING_RED);
        if (onLanded != null) onLanded.accept(new Landing(at, reached, patient));
        discard();
    }

    private static double distance(Vec3 at, AABB body) {
        double x = at.x - Mth.clamp(at.x, body.minX, body.maxX);
        double y = at.y - Mth.clamp(at.y, body.minY, body.maxY);
        double z = at.z - Mth.clamp(at.z, body.minZ, body.maxZ);
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** Heals one creature as a bottle (or a bandage) does; returns the health it gained. */
    public static float give(LivingEntity one, Potion p) {
        float before = one.getHealth();
        if (p.weakenTicks() > 0) {
            one.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, p.weakenTicks(), 0));
            return 0f;
        }
        one.heal(p.heal());
        if (p.cleanse()) cleanse(one);
        if (p.renewTicks() > 0) one.addEffect(new MobEffectInstance(MobEffects.REGENERATION, p.renewTicks(), com.alex.test.village.villagers.cleric.ClericBalance.RENEWAL_POWER));
        return Math.max(0f, one.getHealth() - before);
    }

    /** Takes away what harms it and puts out its fire; a potion a player gave it stays. */
    public static void cleanse(LivingEntity one) {
        List<MobEffectInstance> harmful = new ArrayList<>();
        for (MobEffectInstance effect : one.getActiveEffects()) {
            if (effect.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) harmful.add(effect);
        }
        for (MobEffectInstance effect : harmful) one.removeEffect(effect.getEffect());
        one.clearFire();
    }

    @Override
    public boolean shouldBeSaved() {
        return false;
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    public boolean canBeHitByProjectile() {
        return false;
    }
}
