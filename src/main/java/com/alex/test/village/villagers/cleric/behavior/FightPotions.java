package com.alex.test.village.villagers.cleric.behavior;

import com.alex.test.entity.NpcEntity;
import com.alex.test.village.VillageManager;
import com.alex.test.village.VillagerModel;
import com.alex.test.village.brain.Activity;
import com.alex.test.village.villagers.tools.GetToolActivity;
import com.alex.test.village.brain.GoHomeActivity;
import com.alex.test.village.brain.SickBedActivity;
import com.alex.test.village.brain.VillagerBrain;
import com.alex.test.village.raid.RaidManager;
import com.alex.test.village.villagers.cleric.ClericBalance;
import com.alex.test.village.villagers.cleric.potions.PotionKind;
import com.alex.test.village.villagers.cleric.potions.PotionOrderRules;
import com.alex.test.village.villagers.core.Profession;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.CrossbowAttackMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.UUID;

/**
 * The two potions a cleric makes for a fight, kept as numbers in its satchel.
 *
 * <p><b>Strength</b>: brewed once a raid has announced itself, one for each guard and captain, handed over in a short
 * chat ({@link CareTalk}), or put down beside his bed if he is asleep; he keeps it on his belt and drinks it when the raiders come ({@link StrengthDrink}). For raids only.
 *
 * <p><b>Weakness</b>: a brew always ready, thrown at the hardest hitter near the guards ({@link ThrowWeakness}), at most
 * {@link ClericBalance#WEAKNESS_PER_FIGHT} in one fight.
 *
 * <p>Both are brewed as an order is ({@link OrderWork}), with {@link #OWN} in the order's place.
 */
public final class FightPotions {

    /**
     * Whether a cleric brews for fights at all. Off since 12-27: in raids on villages with half their guards the rescue
     * and these potions together saved 11.7 raids in 100 from being lost, over the limit of 10 set beforehand (378 raids
     * without, 432 with). Potions a player orders are not touched by it. Turning it on again is the user's decision.
     */
    public static boolean on = false;

    /** Stands in the brew's note where a player's order has its number. */
    static final UUID OWN = new UUID(0L, 0x46494748L);

    private static final String TAG_STRENGTH = "ClericStrength", TAG_WEAKNESS = "ClericWeakness";
    /** On a guard: he has a bottle of strength on his belt. */
    private static final String TAG_CARRIED = "StrengthPotion";
    private static final String TAG_FIGHT_AT = "ClericWeaknessAt", TAG_THROWN = "ClericWeaknessThrown";
    /** So long after its last bottle of weakness it is another fight. */
    private static final long NEXT_FIGHT_TICKS = 20L * 180L;
    private static final long BETWEEN_THROWS_TICKS = 20L * 8L;
    /** Only a monster this near to a guard, and that hits at least this hard: weakness takes 4 off a blow. */
    private static final double NEAR_GUARD = 6.0;
    private static final double HARD_HITTER = 7.0;

    private FightPotions() {}

    // =========================================================================
    // In the satchel
    // =========================================================================

    public static int strength(NpcEntity cleric) { return cleric.getBrainData().getInt(TAG_STRENGTH); }

    public static int weakness(NpcEntity cleric) { return cleric.getBrainData().getInt(TAG_WEAKNESS); }

    /** A brew of its own is done. */
    static void add(NpcEntity cleric, PotionKind kind, int bottles) {
        String tag = kind == PotionKind.STRENGTH ? TAG_STRENGTH : TAG_WEAKNESS;
        CompoundTag data = cleric.getBrainData();
        data.putInt(tag, data.getInt(tag) + bottles);
    }

    static boolean isOwn(@Nullable OrderWork.Job job) {
        return job != null && job.order().equals(OWN);
    }

    // =========================================================================
    // Strength
    // =========================================================================

    /** A raid is on its way: scouts were seen or the camp stands, and nobody has attacked yet. */
    static boolean isRaidComing(VillageManager village) {
        RaidManager.Stage stage = village.raids().stage();
        return stage == RaidManager.Stage.WARNING || stage == RaidManager.Stage.CAMP || village.raids().tollerVisits().isExpected();
    }

    static boolean drinksStrength(NpcEntity npc) {
        return npc.getProfession() == Profession.GUARD || npc.getProfession() == Profession.CAPTAIN;
    }

    public static boolean hasStrength(NpcEntity guard) {
        return guard.getBrainData().getBoolean(TAG_CARRIED);
    }

    /** One from the cleric's satchel onto the guard's belt. */
    static boolean handOver(NpcEntity cleric, NpcEntity guard) {
        int have = strength(cleric);
        if (have <= 0 || hasStrength(guard)) return false;
        cleric.getBrainData().putInt(TAG_STRENGTH, have - 1);
        guard.getBrainData().putBoolean(TAG_CARRIED, true);
        return true;
    }

    /** Puts one on a guard's belt, from nobody. For the trials. */
    public static void give(NpcEntity guard) {
        guard.getBrainData().putBoolean(TAG_CARRIED, true);
    }

    /** He has emptied it: Minecraft's own Strength, but for the first clash only ({@link ClericBalance#STRENGTH_TICKS}). */
    static void drink(NpcEntity guard) {
        guard.getBrainData().remove(TAG_CARRIED);
        guard.addEffect(new MobEffectInstance(MobEffects.DAMAGE_BOOST, ClericBalance.STRENGTH_TICKS, 0));
    }

    /** What a guard's blow gains from Strength: 3 a step, as for a player. His damage is worked out by hand, so the effect alone does nothing. */
    public static float strengthBonus(NpcEntity guard) {
        MobEffectInstance effect = guard.getEffect(MobEffects.DAMAGE_BOOST);
        return effect == null ? 0f : 3f * (effect.getAmplifier() + 1);
    }

    /** Guards and captains that still need one, less what the clerics carry or have on the fire. */
    private static int strengthMissing(VillageManager village, NpcEntity asking) {
        int missing = 0;
        for (VillagerModel model : village.getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive()) continue;
            if (drinksStrength(npc) && !hasStrength(npc)) missing++;
            if (npc.getProfession() != Profession.CLERIC) continue;
            missing -= strength(npc);
            OrderWork.Job job = OrderWork.of(npc);
            if (npc != asking && isOwn(job) && job.kind() == PotionKind.STRENGTH && !OrderWork.isStale(job, npc.level().getGameTime())) missing -= PotionOrderRules.BATCH;
        }
        return missing;
    }

    /** Asleep, in a bed or for want of one where he stands: not to be woken for a word. */
    static boolean isResting(NpcEntity guard, VillagerBrain brain) {
        return guard.isSleeping() || brain.currentActivity() instanceof GoHomeActivity home && home.isResting();
    }

    /**
     * The guard to bring one to, or null: the nearest that can stop for a word, else the nearest asleep. Most guards
     * sleep while a cleric works; that one finds it at his bed. One in a sick bed gets his when he is up.
     */
    @Nullable
    static NpcEntity guardToEquip(Activity.Context ctx) {
        NpcEntity cleric = ctx.npc();
        if (!on || strength(cleric) <= 0 || !isRaidComing(ctx.mgr())) return null;
        long now = ctx.level().getGameTime();
        NpcEntity awake = null, asleep = null;
        for (VillagerModel model : ctx.mgr().getVillagers()) {
            NpcEntity npc = model.puppet();
            if (npc == null || !npc.isAlive() || !drinksStrength(npc) || hasStrength(npc) || SickBedActivity.of(npc) != null
                    || !ClericCare.mayVisit(cleric, npc, now)) continue;
            VillagerBrain brain = model.brain();
            if (brain == null) continue;
            if (isResting(npc, brain)) {
                if (asleep == null || npc.distanceToSqr(cleric) < asleep.distanceToSqr(cleric)) asleep = npc;
            } else if (brain.isFreeToChat() && (awake == null || npc.distanceToSqr(cleric) < awake.distanceToSqr(cleric))) awake = npc;
        }
        return awake != null ? awake : asleep;
    }

    // =========================================================================
    // What to brew
    // =========================================================================

    /** Strength before a raid: comes before the players' orders. */
    static boolean wantsStrength(Activity.Context ctx, int level) {
        return on && level >= PotionKind.STRENGTH.level && isRaidComing(ctx.mgr()) && strengthMissing(ctx.mgr(), ctx.npc()) > 0
                && canFetch(ctx, PotionKind.STRENGTH);
    }

    /** Weakness, when there is nothing to brew for the players: for the next fight, or (also with that switched off) for one of the Cursed who waits for the cure. */
    static boolean wantsWeakness(Activity.Context ctx, int level) {
        return level >= PotionKind.WEAKNESS.level
                && (on && weakness(ctx.npc()) < ClericBalance.WEAKNESS_PER_FIGHT || weakness(ctx.npc()) <= 0 && com.alex.test.village.brain.CureCursedActivity.isAskedFor(ctx))
                && canFetch(ctx, PotionKind.WEAKNESS);
    }

    private static boolean canFetch(Activity.Context ctx, PotionKind kind) {
        return GetToolActivity.canAcquire(ctx, GetBrewingGoodsActivity.forOrder(kind));
    }

    // =========================================================================
    // Weakness
    // =========================================================================

    /** Whether it has a bottle of weakness left for this fight, and has not just thrown one. */
    static boolean mayWeaken(NpcEntity cleric, int level, long now) {
        if (!on || level < PotionKind.WEAKNESS.level || weakness(cleric) <= 0) return false;
        CompoundTag data = cleric.getBrainData();
        long since = data.contains(TAG_FIGHT_AT) ? now - data.getLong(TAG_FIGHT_AT) : NEXT_FIGHT_TICKS;
        return since < 0 || since >= NEXT_FIGHT_TICKS
                || since >= BETWEEN_THROWS_TICKS && data.getInt(TAG_THROWN) < ClericBalance.WEAKNESS_PER_FIGHT;
    }

    public static boolean takeWeakness(NpcEntity cleric, long now) {
        int have = weakness(cleric);
        if (have <= 0) return false;
        CompoundTag data = cleric.getBrainData();
        long since = data.contains(TAG_FIGHT_AT) ? now - data.getLong(TAG_FIGHT_AT) : NEXT_FIGHT_TICKS;
        data.putInt(TAG_THROWN, since < 0 || since >= NEXT_FIGHT_TICKS ? 1 : data.getInt(TAG_THROWN) + 1);
        data.putLong(TAG_FIGHT_AT, now);
        data.putInt(TAG_WEAKNESS, have - 1);
        return true;
    }

    /** The monster in reach of a throw that hits hardest, close to a guard or archer and not weak yet; null when none is worth a bottle. */
    @Nullable
    static Mob foeToWeaken(Activity.Context ctx) {
        NpcEntity cleric = ctx.npc();
        ServerLevel level = ctx.level();
        double range = ClericBalance.THROW_RANGE;
        Mob best = null;
        double hardest = 0;
        for (Mob mob : level.getEntitiesOfClass(Mob.class, cleric.getBoundingBox().inflate(range, 6.0, range), FightPotions::isWorthWeakening)) {
            double blow = mob.getAttributeValue(Attributes.ATTACK_DAMAGE);
            if (blow <= hardest || mob.distanceToSqr(cleric) > range * range || !isNearGuard(level, mob)) continue;
            if (!ThrowWeakness.canReach(level, cleric, mob)) continue;
            best = mob;
            hardest = blow;
        }
        return best;
    }

    static boolean isWorthWeakening(Mob mob) {
        return mob instanceof Enemy && mob.isAlive() && mob.getTarget() != null && !mob.hasEffect(MobEffects.WEAKNESS)
                && !(mob instanceof RangedAttackMob) && !(mob instanceof CrossbowAttackMob) && !(mob instanceof Creeper)
                && mob.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE) && mob.getAttributeValue(Attributes.ATTACK_DAMAGE) >= HARD_HITTER;
    }

    private static boolean isNearGuard(ServerLevel level, Mob mob) {
        return !level.getEntitiesOfClass(NpcEntity.class, mob.getBoundingBox().inflate(NEAR_GUARD, 3.0, NEAR_GUARD),
                npc -> npc.isAlive() && npc.getProfession().isDefender() && !npc.isSleeping()).isEmpty();
    }

    /** Whether a bottle of weakness that breaks near {@code one} weakens him: monsters only. */
    static boolean isFoe(net.minecraft.world.entity.LivingEntity one) {
        return one instanceof Mob mob && mob instanceof Enemy && !(one instanceof NpcEntity);
    }

    static Vec3 shoulder(NpcEntity cleric) {
        return cleric.position().add(0, 1.75, 0);
    }
}
